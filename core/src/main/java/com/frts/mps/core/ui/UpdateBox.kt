package com.frts.mps.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frts.mps.core.i18n.Str

/** The update box both apps show when the server has a newer build. */
@Composable
fun UpdateBox(
    arabic: Boolean,
    versionName: String,
    busy: Boolean,
    progress: Float,
    needPermission: Boolean,
    error: String?,
    onInstall: () -> Unit,
    onSettings: () -> Unit,
    onLater: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { },
        title = { Text(Str.newVersion.of(arabic), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("${Str.version.of(arabic)} $versionName")
                Spacer(Modifier.height(10.dp))
                if (busy) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }
                if (needPermission) Text(Str.installPermission.of(arabic))
                if (error != null) Text(error, color = Palette.Red)
            }
        },
        confirmButton = {
            if (needPermission) {
                TextButton(onClick = onSettings) { Text(Str.openSettings.of(arabic)) }
            } else {
                TextButton(onClick = onInstall, enabled = !busy) { Text(Str.updateNow.of(arabic)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onLater, enabled = !busy) { Text(Str.later.of(arabic)) }
        }
    )
}
