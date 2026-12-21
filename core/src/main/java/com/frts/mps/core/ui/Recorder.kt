package com.frts.mps.core.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.frts.mps.core.i18n.Str
import java.io.File
import java.util.UUID

/**
 * Record a voice note with the phone's microphone and hand back the file.
 * Tapping once starts, tapping again stops and gives you the recording.
 */
@Composable
fun VoiceRecordButton(
    arabic: Boolean,
    enabled: Boolean = true,
    onRecorded: (File, Int) -> Unit,
) {
    val ctx = LocalContext.current
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var target by remember { mutableStateOf<File?>(null) }
    var recording by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    var elapsed by remember { mutableStateOf(0) }

    fun start() {
        val f = File(ctx.cacheDir, "voice-${UUID.randomUUID().toString().take(8)}.m4a")
        val rec = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
        runCatching {
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128_000)
            rec.setAudioSamplingRate(44_100)
            rec.setOutputFile(f.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            target = f
            recording = true
            denied = false
            startedAt = System.currentTimeMillis()
            elapsed = 0
        }.onFailure {
            runCatching { rec.release() }
            denied = true
        }
    }

    fun stop() {
        val rec = recorder
        recorder = null
        recording = false
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        val f = target
        target = null
        val ms = if (startedAt > 0L) (System.currentTimeMillis() - startedAt).toInt() else 0
        startedAt = 0L
        if (f != null && f.exists() && f.length() > 0L) onRecorded(f, ms) else f?.delete()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start() else denied = true
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    // A messenger keeps the clock in front of you while it records.
    androidx.compose.runtime.LaunchedEffect(recording) {
        while (recording) {
            if (startedAt > 0L) elapsed = (System.currentTimeMillis() - startedAt).toInt()
            kotlinx.coroutines.delay(200)
        }
    }
    if (recording) {
        Text(
            "${if (arabic) "بيسجل" else "Recording"} ${clockOf(elapsed)}",
            fontSize = 13.sp,
            color = Palette.Red
        )
    }
    SecondaryButton(
        text = if (recording) Str.stopRecording.of(arabic) else Str.recordVoice.of(arabic),
        enabled = enabled,
        onClick = {
            if (recording) {
                stop()
            } else {
                val granted = ContextCompat.checkSelfPermission(
                    ctx, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) start() else permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    )
    if (denied) {
        Text(Str.micDenied.of(arabic), fontSize = 12.sp, color = Palette.Red)
    }
}

/** 0:07, 1:23: the way a voice note shows its length. */
fun clockOf(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val sec = total % 60
    return if (m >= 60) {
        val h = m / 60
        String.format("%d:%02d:%02d", h, m % 60, sec)
    } else {
        String.format("%d:%02d", m, sec)
    }
}
