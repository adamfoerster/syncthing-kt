package com.adamfoerster.meshsync.feature.devices.presentation

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import com.adamfoerster.meshsync.core.domain.model.CoreState
import com.adamfoerster.meshsync.core.domain.model.Device
import com.adamfoerster.meshsync.core.domain.model.DeviceId
import com.adamfoerster.meshsync.core.domain.model.DeviceStatus
import com.adamfoerster.meshsync.core.domain.model.FileInfo
import com.adamfoerster.meshsync.core.domain.model.Folder
import com.adamfoerster.meshsync.core.domain.model.FolderStatus
import com.adamfoerster.meshsync.core.domain.model.FolderType
import com.adamfoerster.meshsync.core.domain.model.PendingFile
import com.adamfoerster.meshsync.core.domain.model.SyncOverview
import com.adamfoerster.meshsync.core.domain.repository.SyncthingCore
import com.adamfoerster.meshsync.core.domain.repository.SyncthingRepository
import com.adamfoerster.meshsync.core.domain.util.DataError
import com.adamfoerster.meshsync.core.domain.util.EmptyResult
import com.adamfoerster.meshsync.core.domain.util.Result
import com.adamfoerster.meshsync.feature.devices.presentation.list.DeviceListAction
import com.adamfoerster.meshsync.feature.devices.presentation.list.DeviceListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceListViewModelTest {

    private val laptop = DeviceId("AAAAAAA-AAAAAAA-AAAAAAA-AAAAAAA-AAAAAAA-AAAAAAA-AAAAAAA-AAAAAAA")
    private val repository = FakeRepository()
    private lateinit var viewModel: DeviceListViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = DeviceListViewModel(repository, FakeCore())
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.collect() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
    }

    private fun openRename() {
        viewModel.onAction(DeviceListAction.OnDeviceClick(viewModel.state.value.devices.single()))
        viewModel.onAction(DeviceListAction.OnRenameRequest(viewModel.state.value.devices.single()))
    }

    @Test
    fun renameDialogStartsWithTheCurrentName() = runTest {
        collect()
        openRename()
        assertThat(viewModel.state.value.rename?.input).isEqualTo("Notebook")
        assertThat(viewModel.state.value.menuFor).isNull()
    }

    @Test
    fun confirmingSendsTheTrimmedNameAndClosesTheDialog() = runTest {
        collect()
        openRename()
        viewModel.onAction(DeviceListAction.OnRenameInputChange("  Notebook da Ana "))
        viewModel.onAction(DeviceListAction.OnRenameConfirm)

        assertThat(repository.renamed).isEqualTo(laptop to "Notebook da Ana")
        assertThat(viewModel.state.value.rename).isNull()
        assertThat(viewModel.state.value.devices.single().name).isEqualTo("Notebook da Ana")
    }

    @Test
    fun aBlankNameCannotBeSaved() = runTest {
        collect()
        openRename()
        viewModel.onAction(DeviceListAction.OnRenameInputChange("   "))
        assertThat(viewModel.state.value.rename?.canSave).isEqualTo(false)

        viewModel.onAction(DeviceListAction.OnRenameConfirm)

        assertThat(repository.renamed).isNull()
        assertThat(viewModel.state.value.rename).isNotNull()
    }

    @Test
    fun keepingTheSameNameDoesNotCallTheCore() = runTest {
        collect()
        openRename()
        viewModel.onAction(DeviceListAction.OnRenameConfirm)

        assertThat(repository.renamed).isNull()
        assertThat(viewModel.state.value.rename).isNull()
    }

    @Test
    fun aFailureIsShownAndTheNameStaysTheSame() = runTest {
        collect()
        repository.renameFails = true
        openRename()
        viewModel.onAction(DeviceListAction.OnRenameInputChange("Outro"))
        viewModel.onAction(DeviceListAction.OnRenameConfirm)

        assertThat(viewModel.state.value.error).isNotNull()
        assertThat(viewModel.state.value.devices.single().name).isEqualTo("Notebook")
    }

    @Test
    fun cancellingClosesTheDialogWithoutSaving() = runTest {
        collect()
        openRename()
        viewModel.onAction(DeviceListAction.OnRenameInputChange("Outro"))
        viewModel.onAction(DeviceListAction.OnDismissMenu)

        assertThat(viewModel.state.value.rename).isNull()
        assertThat(repository.renamed).isNull()
    }

    @Test
    fun pendingFilesAreGroupedByFolderAndShowDeletions() = runTest {
        collect()
        repository.pending = mapOf(
            "docs" to listOf(
                PendingFile("b.txt", 2_048, isDirectory = false, isDeletion = false),
                PendingFile("old", 0, isDirectory = true, isDeletion = true),
            ),
            "photos" to emptyList(),
        )
        viewModel.onAction(DeviceListAction.OnDeviceClick(viewModel.state.value.devices.single()))
        viewModel.onAction(DeviceListAction.OnShowPendingFiles(viewModel.state.value.devices.single()))

        val pending = viewModel.state.value.pendingFiles
        assertThat(pending?.isLoading).isEqualTo(false)
        assertThat(pending?.folders?.map { it.label }).isEqualTo(listOf("Documentos"))
        assertThat(pending?.folders?.single()?.files?.map { it.path }).isEqualTo(listOf("b.txt", "old"))
        assertThat(pending?.folders?.single()?.files?.map { it.isDeletion }).isEqualTo(listOf(false, true))
        assertThat(viewModel.state.value.menuFor).isNull()
    }

    @Test
    fun nothingPendingShowsAnEmptyList() = runTest {
        collect()
        viewModel.onAction(DeviceListAction.OnShowPendingFiles(viewModel.state.value.devices.single()))

        assertThat(viewModel.state.value.pendingFiles?.isEmpty).isEqualTo(true)
    }

    @Test
    fun aFailureForEveryFolderIsReported() = runTest {
        collect()
        repository.pendingFails = true
        viewModel.onAction(DeviceListAction.OnShowPendingFiles(viewModel.state.value.devices.single()))

        assertThat(viewModel.state.value.pendingFiles?.error).isNotNull()
    }

    @Test
    fun dismissingClosesThePendingFilesDialog() = runTest {
        collect()
        viewModel.onAction(DeviceListAction.OnShowPendingFiles(viewModel.state.value.devices.single()))
        viewModel.onAction(DeviceListAction.OnDismissMenu)

        assertThat(viewModel.state.value.pendingFiles).isNull()
    }

    private fun folder(id: String, label: String) =
        Folder(id, label, "/$id", FolderType.SEND_RECEIVE, paused = false, deviceIds = listOf(laptop), status = FolderStatus.Unknown)

    private class FakeCore : SyncthingCore {
        override val state: StateFlow<CoreState> = MutableStateFlow(CoreState.Running)
        override fun start() = Unit
        override fun stop() = Unit
        override fun restart() = Unit
    }

    private inner class FakeRepository : SyncthingRepository {
        var renamed: Pair<DeviceId, String>? = null
        var renameFails = false
        var pending: Map<String, List<PendingFile>> = emptyMap()
        var pendingFails = false

        override val overview = MutableStateFlow<SyncOverview?>(
            SyncOverview(
                myId = DeviceId("BBBBBBB-BBBBBBB-BBBBBBB-BBBBBBB-BBBBBBB-BBBBBBB-BBBBBBB-BBBBBBB"),
                myName = "Phone",
                version = "v2",
                devices = listOf(Device(laptop, "Notebook", false, DeviceStatus.CONNECTED, null, null, listOf("docs", "photos"))),
                folders = listOf(folder("docs", "Documentos"), folder("photos", "Fotos")),
                pendingDevices = emptyList(),
                pendingFolders = emptyList(),
                lastSync = null,
            ),
        )

        override suspend fun renameDevice(id: DeviceId, name: String): EmptyResult<DataError.Remote> {
            if (renameFails) return Result.Failure(DataError.Remote.CORE_UNAVAILABLE)
            renamed = id to name
            overview.update { o -> o?.copy(devices = o.devices.map { if (it.id == id) it.copy(name = name) else it }) }
            return Result.Success(Unit)
        }

        override suspend fun folderErrors(folderId: String): Result<List<com.adamfoerster.meshsync.core.domain.model.FolderError>, DataError.Remote> = TODO()

        override suspend fun pendingFiles(device: DeviceId, folderId: String): Result<List<PendingFile>, DataError.Remote> =
            if (pendingFails) Result.Failure(DataError.Remote.CORE_UNAVAILABLE) else Result.Success(pending[folderId].orEmpty())

        override suspend fun refresh() = Unit
        override suspend fun addDevice(id: DeviceId, name: String): EmptyResult<DataError.Remote> = unused()
        override suspend fun removeDevice(id: DeviceId): EmptyResult<DataError.Remote> = unused()
        override suspend fun setDevicePaused(id: DeviceId, paused: Boolean): EmptyResult<DataError.Remote> = unused()
        override suspend fun dismissPendingDevice(id: DeviceId): EmptyResult<DataError.Remote> = unused()
        override suspend fun addFolder(id: String, label: String, path: String, type: FolderType, devices: List<DeviceId>): EmptyResult<DataError.Remote> = unused()
        override suspend fun setFolderDevices(folderId: String, devices: List<DeviceId>): EmptyResult<DataError.Remote> = unused()
        override suspend fun setFolderPaused(folderId: String, paused: Boolean): EmptyResult<DataError.Remote> = unused()
        override suspend fun dismissPendingFolder(folderId: String, device: DeviceId): EmptyResult<DataError.Remote> = unused()
        override suspend fun declineFolderOffer(folderId: String, label: String, device: DeviceId) = unused()
        override suspend fun restoreDeclinedFolder(folderId: String, device: DeviceId) = unused()
        override suspend fun setMyName(name: String): EmptyResult<DataError.Remote> = unused()
        override suspend fun scan(folderId: String, subPath: String?): EmptyResult<DataError.Remote> = unused()
        override suspend fun ignorePatterns(folderId: String): Result<List<String>, DataError.Remote> = unused()
        override suspend fun setIgnorePatterns(folderId: String, lines: List<String>): EmptyResult<DataError.Remote> = unused()
        override suspend fun fileInfo(folderId: String, path: String): Result<FileInfo, DataError.Remote> = unused()

        private fun unused(): Nothing = error("not used by these tests")
    }
}
