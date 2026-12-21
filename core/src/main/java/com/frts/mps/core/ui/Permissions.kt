package com.frts.mps.core.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.frts.mps.core.i18n.Str

private class PermRow(val label: String, val why: String, val names: List<String>, val runtime: Boolean = true)

/**
 * Every permission this app can need, with what the phone currently says about
 * it and one button that either asks again or opens this app's own page in the
 * system settings. Nothing is ever silently missing: if something was declined
 * at first launch or switched off later in the phone settings, it is switched
 * back on from here.
 */
@Composable
fun PermissionsCard(arabic: Boolean) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var refresh by remember { mutableIntStateOf(0) }

    val storage = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val images = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
    else Manifest.permission.READ_EXTERNAL_STORAGE

    val rows = buildList {
        add(PermRow(Str.permMic.of(arabic), Str.permMicWhy.of(arabic), listOf(Manifest.permission.RECORD_AUDIO)))
        add(PermRow(Str.permAudio.of(arabic), Str.permAudioWhy.of(arabic), listOf(storage)))
        add(PermRow(Str.permImages.of(arabic), Str.permImagesWhy.of(arabic), listOf(images)))
        if (Build.VERSION.SDK_INT >= 33) {
            add(PermRow(Str.permNotif.of(arabic), Str.permNotifWhy.of(arabic), listOf(Manifest.permission.POST_NOTIFICATIONS)))
        }
        // Installing an update is a system switch, not a runtime prompt.
        add(PermRow(Str.permInstall.of(arabic), Str.permInstallWhy.of(arabic), emptyList(), runtime = false))
    }

    val asker = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refresh++ }

    fun stateOf(row: PermRow): Int {
        refresh // read so the row recomposes after an answer
        if (!row.runtime) return 1 // the system page decides; it is always offered
        val all = row.names.all {
            ActivityCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }
        if (all) return 2
        val asked = activity != null && row.names.any {
            ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
        }
        return if (asked) 1 else 0
    }

    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    CardBox {
        Label(Str.permissions.of(arabic))
        Text(Str.permissionsHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
        for (row in rows) {
            val state = stateOf(row)
            Spacer(Modifier.height(12.dp))
            Text(row.label, style = MaterialTheme.typography.titleSmall)
            Text(row.why, fontSize = 12.sp, color = Palette.InkSoft)
            Text(
                when (state) {
                    2 -> Str.permAllowed.of(arabic)
                    1 -> Str.permDenied.of(arabic)
                    else -> Str.permNotAsked.of(arabic)
                },
                fontSize = 12.sp,
                color = when (state) {
                    2 -> Palette.GreenDeep
                    1 -> Palette.Red
                    else -> Palette.InkSoft
                }
            )
            Spacer(Modifier.height(6.dp))
            if (state != 2) {
                SecondaryButton(Str.permEnable.of(arabic)) {
                    if (row.runtime) asker.launch(row.names.toTypedArray()) else openAppSettings()
                }
                Spacer(Modifier.height(6.dp))
            }
            SecondaryButton(Str.permAppSettings.of(arabic)) { openAppSettings() }
        }
    }
}
