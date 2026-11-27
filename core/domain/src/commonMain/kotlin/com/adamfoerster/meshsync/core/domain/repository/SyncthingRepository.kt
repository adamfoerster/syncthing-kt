package com.adamfoerster.meshsync.core.domain.repository

import com.adamfoerster.meshsync.core.domain.model.DeviceId
import com.adamfoerster.meshsync.core.domain.model.FileInfo
import com.adamfoerster.meshsync.core.domain.model.FolderError
import com.adamfoerster.meshsync.core.domain.model.FolderType
import com.adamfoerster.meshsync.core.domain.model.PendingFile
import com.adamfoerster.meshsync.core.domain.model.SyncOverview
import com.adamfoerster.meshsync.core.domain.util.DataError
import com.adamfoerster.meshsync.core.domain.util.EmptyResult
import com.adamfoerster.meshsync.core.domain.util.Result
import kotlinx.coroutines.flow.StateFlow

interface SyncthingRepository {
    /** Live snapshot; null until the core answers for the first time. */
    val overview: StateFlow<SyncOverview?>

    suspend fun refresh()

    suspend fun addDevice(id: DeviceId, name: String): EmptyResult<DataError.Remote>
    suspend fun removeDevice(id: DeviceId): EmptyResult<DataError.Remote>
    suspend fun setDevicePaused(id: DeviceId, paused: Boolean): EmptyResult<DataError.Remote>

    /** Changes the display name of an already added device; a blank [name] is rejected by the caller, not here. */
    suspend fun renameDevice(id: DeviceId, name: String): EmptyResult<DataError.Remote>

    suspend fun dismissPendingDevice(id: DeviceId): EmptyResult<DataError.Remote>

    suspend fun addFolder(
        id: String,
        label: String,
        path: String,
        type: FolderType,
        devices: List<DeviceId>,
    ): EmptyResult<DataError.Remote>

    suspend fun setFolderDevices(folderId: String, devices: List<DeviceId>): EmptyResult<DataError.Remote>
    suspend fun setFolderPaused(folderId: String, paused: Boolean): EmptyResult<DataError.Remote>
    suspend fun dismissPendingFolder(folderId: String, device: DeviceId): EmptyResult<DataError.Remote>

    /**
     * Declines an offer for good: the core stops offering it, and it shows up in
     * [SyncOverview.declinedFolders] until [restoreDeclinedFolder] is called.
     */
    suspend fun declineFolderOffer(folderId: String, label: String, device: DeviceId): EmptyResult<DataError.Remote>

    /** Takes the offer off the declined list, so accepting it (or the device offering again) works as usual. */
    suspend fun restoreDeclinedFolder(folderId: String, device: DeviceId): EmptyResult<DataError.Remote>

    suspend fun setMyName(name: String): EmptyResult<DataError.Remote>

    /** Asks the core to rescan [subPath] (or the whole folder) right away. */
    suspend fun scan(folderId: String, subPath: String? = null): EmptyResult<DataError.Remote>

    /** The folder's ignore rules (its `.stignore`), one entry per line; empty when there are none. */
    suspend fun ignorePatterns(folderId: String): Result<List<String>, DataError.Remote>

    /** Replaces the folder's ignore rules; the core rescans on its own to apply them. */
    suspend fun setIgnorePatterns(folderId: String, lines: List<String>): EmptyResult<DataError.Remote>

    suspend fun fileInfo(folderId: String, path: String): Result<FileInfo, DataError.Remote>

    /**
     * Entries of [folderId] that [device] has not received yet (`/rest/db/remoteneed`). Capped at
     * [PENDING_FILES_LIMIT] entries; empty when the device is up to date or not connected.
     */
    suspend fun pendingFiles(device: DeviceId, folderId: String): Result<List<PendingFile>, DataError.Remote>

    /**
     * Files of [folderId] that failed to sync on this device, with the reason for each (`/rest/folder/errors`).
     * Capped at [FOLDER_ERRORS_LIMIT] entries; empty when nothing failed.
     */
    suspend fun folderErrors(folderId: String): Result<List<FolderError>, DataError.Remote>

    companion object {
        const val PENDING_FILES_LIMIT = 500
        const val FOLDER_ERRORS_LIMIT = 100
    }
}
