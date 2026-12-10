package com.adamfoerster.meshsync.desktop.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.adamfoerster.meshsync.core.designsystem.components.NgButton
import com.adamfoerster.meshsync.core.designsystem.components.NgButtonStyle
import com.adamfoerster.meshsync.core.designsystem.theme.NgShapes
import com.adamfoerster.meshsync.core.designsystem.theme.NgTheme
import com.adamfoerster.meshsync.desktop.resources.Res
import com.adamfoerster.meshsync.desktop.resources.update_available_body
import com.adamfoerster.meshsync.desktop.resources.update_available_dismiss
import com.adamfoerster.meshsync.desktop.resources.update_available_download
import com.adamfoerster.meshsync.desktop.resources.update_available_installed
import com.adamfoerster.meshsync.desktop.resources.update_available_title
import org.jetbrains.compose.resources.stringResource

/**
 * "A new version is available" notice; must sit inside `SyncthingTheme`. [onDownload] opens the download page,
 * [onDismiss] ("Later", or clicking outside) hides it until the next launch.
 */
@Composable
fun UpdateAvailableDialog(latest: String, current: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val c = NgTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = NgShapes.panel,
        containerColor = c.panel,
        title = { Text(stringResource(Res.string.update_available_title, latest), style = NgTheme.type.h2) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.update_available_installed, current), style = NgTheme.type.monoSmall, color = c.text2)
                Text(stringResource(Res.string.update_available_body), style = NgTheme.type.body)
            }
        },
        confirmButton = { NgButton(stringResource(Res.string.update_available_download), onDownload, style = NgButtonStyle.Primary) },
        dismissButton = { NgButton(stringResource(Res.string.update_available_dismiss), onDismiss) },
    )
}
