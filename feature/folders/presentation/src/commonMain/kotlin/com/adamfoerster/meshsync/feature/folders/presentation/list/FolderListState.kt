package com.adamfoerster.meshsync.feature.folders.presentation.list

import com.adamfoerster.meshsync.core.designsystem.components.Tone
import com.adamfoerster.meshsync.core.domain.model.CoreState
import com.adamfoerster.meshsync.core.presentation.UiText

data class FolderListState(
    val coreState: CoreState = CoreState.Starting,
    val isLoaded: Boolean = false,
    val folders: List<FolderUi> = emptyList(),
    val offers: List<FolderOfferUi> = emptyList(),
    /** Offers declined earlier; they can still be accepted from here. */
    val declinedOffers: List<FolderOfferUi> = emptyList(),
    /** The folder whose details dialog is open, if any. */
    val detail: FolderDetailUi? = null,
)

data class FolderUi(
    val id: String,
    val label: String,
    val size: String,
    val badge: FolderBadge,
    /** 0..1 while syncing. */
    val progress: Float?,
    val percentText: String?,
    val remainingText: String?,
    val deviceInitials: List<String>,
    val devicesLine: UiText,
    val conflicts: Int,
    /** Where the folder lives on this device. */
    val path: String = "",
    val deviceNames: List<String> = emptyList(),
    /** The folder-level error the core reported (for example a missing folder path), when there is one. */
    val error: String? = null,
)

/**
 * Everything the folder dialog shows. [folder] follows the live overview; the per-file [errors] are read
 * from the core when the dialog opens (and on "check again"), because they are not part of the overview.
 */
data class FolderDetailUi(
    val folder: FolderUi,
    val isLoadingErrors: Boolean = true,
    val errors: List<FolderErrorUi> = emptyList(),
    /** More files failed than were fetched. */
    val errorsTruncated: Boolean = false,
    /** The errors could not be read at all (the core did not answer). */
    val loadError: UiText? = null,
) {
    /** The folder is in error but neither the core's status nor the file list says why (yet). */
    val hasNoDetails: Boolean
        get() = folder.badge.kind == FolderBadgeKind.ERROR && !isLoadingErrors && loadError == null &&
            errors.isEmpty() && folder.error == null
}

data class FolderErrorUi(val path: String, val message: String)

enum class FolderBadgeKind { UP_TO_DATE, CONFLICTS, SYNCING, SCANNING, WAITING, ERROR, PAUSED, LOCAL_ONLY }

data class FolderBadge(val kind: FolderBadgeKind, val tone: Tone, val count: Int = 0)

data class FolderOfferUi(
    val folderId: String,
    val label: String,
    val deviceId: String,
    val deviceName: String,
)

sealed interface FolderListAction {
    /** Opens the folder's details dialog. */
    data class OnFolderClick(val id: String) : FolderListAction
    data object OnDismissDetail : FolderListAction
    /** Reads the folder's file errors again. */
    data object OnRefreshDetail : FolderListAction
    /** Handled by the Root because they navigate. */
    data object OnOpenConflictsClick : FolderListAction
    data object OnOpenSharingClick : FolderListAction
    data object OnAddClick : FolderListAction
    /** Opens the file manager; handled by the Root because it navigates. */
    data object OnBrowseFilesClick : FolderListAction
    data class OnIgnoreClick(val id: String) : FolderListAction
    data class OnAcceptOffer(val offer: FolderOfferUi) : FolderListAction
    data class OnDismissOffer(val offer: FolderOfferUi) : FolderListAction
    data class OnAcceptDeclinedOffer(val offer: FolderOfferUi) : FolderListAction
    data object OnStartCore : FolderListAction
}
