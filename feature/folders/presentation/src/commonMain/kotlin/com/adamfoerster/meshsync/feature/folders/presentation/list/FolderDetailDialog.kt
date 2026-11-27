package com.adamfoerster.meshsync.feature.folders.presentation.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.adamfoerster.meshsync.core.designsystem.components.NgButton
import com.adamfoerster.meshsync.core.designsystem.components.NgButtonStyle
import com.adamfoerster.meshsync.core.designsystem.components.NgCallout
import com.adamfoerster.meshsync.core.designsystem.components.PanelTone
import com.adamfoerster.meshsync.core.designsystem.components.Tone
import com.adamfoerster.meshsync.core.designsystem.icons.NgIcons
import com.adamfoerster.meshsync.core.designsystem.theme.NgShapes
import com.adamfoerster.meshsync.core.designsystem.theme.NgTheme
import com.adamfoerster.meshsync.core.designsystem.theme.SyncthingTheme
import com.adamfoerster.meshsync.core.domain.repository.SyncthingRepository
import com.adamfoerster.meshsync.core.presentation.UiText
import com.adamfoerster.meshsync.feature.folders.presentation.resources.Res
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_close
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_conflicts
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_devices_label
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_error_title
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_errors_hint
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_errors_limit
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_errors_loading
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_errors_none
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_errors_title
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_path_label
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_refresh
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folder_detail_sharing
import com.adamfoerster.meshsync.feature.folders.presentation.resources.folders_progress
import org.jetbrains.compose.resources.stringResource

/**
 * What a tap on a folder shows: its status, why it is failing (the core's own error text, per file), where it
 * lives and who it is shared with. The sharing map and the conflict list stay one tap away.
 */
@Composable
internal fun FolderDetailDialog(detail: FolderDetailUi, onAction: (FolderListAction) -> Unit) {
    val c = NgTheme.colors
    val folder = detail.folder
    AlertDialog(
        onDismissRequest = { onAction(FolderListAction.OnDismissDetail) },
        shape = NgShapes.panel,
        containerColor = c.panel,
        title = { Text(folder.label, style = NgTheme.type.h2) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FolderBadgeView(folder.badge)
                    Text(folder.size, style = NgTheme.type.monoSmall, color = c.text2)
                }
                if (folder.progress != null) {
                    Text(
                        stringResource(Res.string.folders_progress, folder.percentText.orEmpty(), folder.remainingText.orEmpty()),
                        style = NgTheme.type.monoSmall,
                        color = c.text2,
                    )
                }

                folder.error?.let { message ->
                    NgCallout(title = stringResource(Res.string.folder_detail_error_title), body = message, tone = PanelTone.Warn)
                }
                ErrorsSection(detail)

                Detail(stringResource(Res.string.folder_detail_path_label), folder.path)
                if (folder.deviceNames.isNotEmpty()) {
                    Detail(stringResource(Res.string.folder_detail_devices_label), folder.deviceNames.joinToString(", "))
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NgButton(
                        stringResource(Res.string.folder_detail_refresh),
                        onClick = { onAction(FolderListAction.OnRefreshDetail) },
                        icon = NgIcons.Restart,
                        minHeight = 40.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (folder.conflicts > 0) {
                        NgButton(
                            stringResource(Res.string.folder_detail_conflicts),
                            onClick = { onAction(FolderListAction.OnOpenConflictsClick) },
                            icon = NgIcons.Warning,
                            minHeight = 40.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    NgButton(
                        stringResource(Res.string.folder_detail_sharing),
                        onClick = { onAction(FolderListAction.OnOpenSharingClick) },
                        icon = NgIcons.ShareMap,
                        minHeight = 40.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            NgButton(stringResource(Res.string.folder_detail_close), { onAction(FolderListAction.OnDismissDetail) }, style = NgButtonStyle.Tertiary)
        },
    )
}

@Composable
private fun ErrorsSection(detail: FolderDetailUi) {
    val c = NgTheme.colors
    val inError = detail.folder.badge.kind == FolderBadgeKind.ERROR
    when {
        detail.isLoadingErrors -> if (inError) {
            Text(stringResource(Res.string.folder_detail_errors_loading), style = NgTheme.type.sub, color = c.text2)
        }
        detail.loadError != null -> NgCallout(body = detail.loadError.asString(), tone = PanelTone.Warn)
        detail.errors.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.folder_detail_errors_title), style = NgTheme.type.h3, color = c.text)
            detail.errors.forEach { error ->
                Column {
                    Text(error.path, style = NgTheme.type.body, color = c.text)
                    Text(error.message, style = NgTheme.type.monoSmall, color = c.err)
                }
            }
            if (detail.errorsTruncated) {
                Text(
                    stringResource(Res.string.folder_detail_errors_limit, SyncthingRepository.FOLDER_ERRORS_LIMIT),
                    style = NgTheme.type.sub,
                    color = c.text2,
                )
            }
            Text(stringResource(Res.string.folder_detail_errors_hint), style = NgTheme.type.sub, color = c.text2)
        }
        detail.hasNoDetails -> Text(stringResource(Res.string.folder_detail_errors_none), style = NgTheme.type.sub, color = c.text2)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    val c = NgTheme.colors
    Column {
        Text(label, style = NgTheme.type.sub, color = c.text2)
        Text(value, style = NgTheme.type.body, color = c.text)
    }
}

@Preview
@Composable
private fun FolderDetailDialogPreview() {
    SyncthingTheme {
        FolderDetailDialog(
            FolderDetailUi(
                folder = FolderUi(
                    "docs", "Life Vault", "631 MB", FolderBadge(FolderBadgeKind.ERROR, Tone.Error), 0.99f, "99%", "12.7 KB",
                    listOf("N", "A"), UiText.DynamicString("Com 2 aparelhos"), 0,
                    path = "/storage/emulated/0/Life Vault", deviceNames = listOf("nucbox", "Adam’s Macbook"),
                ),
                isLoadingErrors = false,
                errors = listOf(FolderErrorUi(".obsidian/workspace.json", "permission denied")),
            ),
            onAction = {},
        )
    }
}
