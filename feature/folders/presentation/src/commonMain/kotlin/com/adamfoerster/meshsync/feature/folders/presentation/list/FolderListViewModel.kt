package com.adamfoerster.meshsync.feature.folders.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adamfoerster.meshsync.core.designsystem.components.Tone
import com.adamfoerster.meshsync.core.domain.model.DeviceId
import com.adamfoerster.meshsync.core.domain.model.DeviceStatus
import com.adamfoerster.meshsync.core.domain.model.Folder
import com.adamfoerster.meshsync.core.domain.model.FolderState
import com.adamfoerster.meshsync.core.domain.model.SyncOverview
import com.adamfoerster.meshsync.core.domain.repository.ConflictSummary
import com.adamfoerster.meshsync.core.domain.repository.SyncthingCore
import com.adamfoerster.meshsync.core.domain.repository.SyncthingRepository
import com.adamfoerster.meshsync.core.presentation.UiText
import com.adamfoerster.meshsync.core.presentation.formatBytes
import com.adamfoerster.meshsync.core.presentation.formatPercent
import com.adamfoerster.meshsync.core.presentation.initialOf
import com.adamfoerster.meshsync.feature.folders.presentation.resources.Res
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folders_device_offline
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folders_devices_offline
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folders_not_shared
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folders_with_devices
import com.adamfoerster.meshsync.core.domain.util.Result
import com.adamfoerster.meshsync.core.presentation.toUiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FolderListViewModel(
    private val repository: SyncthingRepository,
    private val core: SyncthingCore,
    conflicts: ConflictSummary,
) : ViewModel() {

    /** The open folder dialog: which folder, and what reading its errors returned so far. */
    private data class DetailLoad(
        val folderId: String,
        val isLoading: Boolean = true,
        val errors: List<FolderErrorUi> = emptyList(),
        val truncated: Boolean = false,
        val failure: UiText? = null,
    )

    private val detail = MutableStateFlow<DetailLoad?>(null)

    val state: StateFlow<FolderListState> = combine(core.state, repository.overview, conflicts.countsByFolder, detail) { coreState, overview, counts, load ->
        if (overview == null) return@combine FolderListState(coreState = coreState)
        val folders = overview.folders.sortedBy { it.label.lowercase() }.map { it.toUi(overview, counts[it.id] ?: 0) }
        FolderListState(
            coreState = coreState,
            isLoaded = true,
            folders = folders,
            detail = load?.let { l ->
                // The folder can vanish (removed on another screen) while the dialog is open.
                folders.firstOrNull { it.id == l.folderId }?.let { folder ->
                    FolderDetailUi(folder, l.isLoading, l.errors, l.truncated, l.failure)
                }
            },
            offers = overview.pendingFolders.map { FolderOfferUi(it.folderId, it.label, it.offeredBy.value, it.offeredByName) },
            declinedOffers = overview.declinedFolders.map { FolderOfferUi(it.folderId, it.label, it.offeredBy.value, it.offeredByName) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FolderListState())

    fun onAction(action: FolderListAction) {
        when (action) {
            is FolderListAction.OnFolderClick -> loadErrors(action.id)
            FolderListAction.OnRefreshDetail -> detail.value?.let { loadErrors(it.folderId) }
            FolderListAction.OnDismissDetail -> detail.value = null
            is FolderListAction.OnDismissOffer -> viewModelScope.launch {
                repository.declineFolderOffer(action.offer.folderId, action.offer.label, DeviceId(action.offer.deviceId))
            }
            // The Root opens the add flow; here the offer only leaves the declined list. If the user backs out
            // of that flow the device simply offers the folder again.
            is FolderListAction.OnAcceptDeclinedOffer -> viewModelScope.launch {
                repository.restoreDeclinedFolder(action.offer.folderId, DeviceId(action.offer.deviceId))
            }
            FolderListAction.OnStartCore -> core.start()
            else -> Unit
        }
    }

    private fun loadErrors(folderId: String) {
        detail.value = DetailLoad(folderId)
        viewModelScope.launch {
            val result = repository.folderErrors(folderId)
            val loaded = when (result) {
                is Result.Success -> DetailLoad(
                    folderId = folderId,
                    isLoading = false,
                    errors = result.data.sortedBy { it.path.lowercase() }.map { FolderErrorUi(it.path, it.message) },
                    truncated = result.data.size >= SyncthingRepository.FOLDER_ERRORS_LIMIT,
                )
                is Result.Failure -> DetailLoad(folderId, isLoading = false, failure = result.error.toUiText())
            }
            // The dialog may have been closed (or opened for another folder) meanwhile.
            detail.update { current -> if (current?.folderId == folderId) loaded else current }
        }
    }

    private fun Folder.toUi(overview: SyncOverview, conflictCount: Int): FolderUi {
        val members = overview.devices.filter { it.id in deviceIds }
        val online = members.filter { it.status == DeviceStatus.CONNECTED || it.status == DeviceStatus.SYNCING }
        val waiting = members.isNotEmpty() && online.isEmpty()
        val syncing = status.state == FolderState.SYNCING || (status.needBytes > 0 && !waiting)
        val badge = when {
            paused -> FolderBadge(FolderBadgeKind.PAUSED, Tone.Neutral)
            conflictCount > 0 -> FolderBadge(FolderBadgeKind.CONFLICTS, Tone.Warn, conflictCount)
            status.state == FolderState.ERROR -> FolderBadge(FolderBadgeKind.ERROR, Tone.Error)
            syncing -> FolderBadge(FolderBadgeKind.SYNCING, Tone.Info)
            status.state == FolderState.SCANNING -> FolderBadge(FolderBadgeKind.SCANNING, Tone.Info)
            waiting -> FolderBadge(FolderBadgeKind.WAITING, Tone.Warn)
            members.isEmpty() -> FolderBadge(FolderBadgeKind.LOCAL_ONLY, Tone.Neutral)
            else -> FolderBadge(FolderBadgeKind.UP_TO_DATE, Tone.Ok)
        }
        return FolderUi(
            id = id,
            label = label,
            size = formatBytes(status.globalBytes),
            badge = badge,
            progress = if (syncing) (status.completion / 100).toFloat() else null,
            percentText = if (syncing) formatPercent(status.completion) else null,
            remainingText = if (syncing) formatBytes(status.needBytes) else null,
            deviceInitials = members.map { initialOf(it.name) },
            devicesLine = when {
                members.isEmpty() -> UiText.Resource(Res.string.folders_not_shared)
                waiting && members.size == 1 -> UiText.Resource(Res.string.folders_device_offline, members.single().name)
                waiting -> UiText.Resource(Res.string.folders_devices_offline)
                else -> UiText.Plural(Res.plurals.folders_with_devices, members.size, members.size)
            },
            conflicts = conflictCount,
            path = path,
            deviceNames = members.map { it.name },
            error = status.error,
        )
    }
}
