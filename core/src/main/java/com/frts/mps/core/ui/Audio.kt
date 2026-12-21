package com.frts.mps.core.ui

import android.content.ActivityNotFoundException
import android.media.MediaPlayer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.frts.mps.core.data.MediaFiles
import com.frts.mps.core.i18n.Str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One play control for a file the user is allowed to hear.
 *
 * Tapping it pulls the file to this device first, then opens the phone's own
 * chooser so he picks any audio app, exactly as he would from a file manager.
 * The in-app player stays only as the fallback when no app on the phone claims
 * the file. Any failure says why in short words, so it can be reported instead
 * of failing silently.
 */
@Composable
fun AudioPlayButton(
    path: String,
    arabic: Boolean,
    label: String? = null,
    mime: String = "",
    sign: suspend () -> String,
) {
    var busy by remember(path) { mutableStateOf(false) }
    var playing by remember(path) { mutableStateOf(false) }
    var failure by remember(path) { mutableStateOf<String?>(null) }
    var player by remember(path) { mutableStateOf<MediaPlayer?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun stop() {
        runCatching { player?.stop(); player?.release() }
        player = null
        playing = false
    }

    DisposableEffect(path) { onDispose { stop() } }

    fun playInApp(file: File, type: String) {
        runCatching {
            val mp = MediaPlayer()
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
            mp.setDataSource(ctx, uri)
            val attrs = android.media.AudioAttributes.Builder()
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                attrs.setAllowedCapturePolicy(android.media.AudioAttributes.ALLOW_CAPTURE_BY_NONE)
            }
            mp.setAudioAttributes(attrs.build())
            mp.prepare()
            mp.start()
            mp.setOnCompletionListener { stop() }
            player = mp
            playing = true
        }.onFailure { failure = it.javaClass.simpleName + ": " + (it.message ?: "") }
    }

    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SecondaryButton(
            text = when {
                busy -> Str.downloadingFile.of(arabic)
                playing -> Str.stopAudio.of(arabic)
                else -> Str.playAudio.of(arabic)
            },
            enabled = path.isNotBlank() && !busy,
            onClick = {
                if (playing) {
                    stop()
                    return@SecondaryButton
                }
                busy = true
                failure = null
                scope.launch {
                    var opened = false
                    runCatching {
                        // sign() and the download are network work: never on the
                        // main thread, or the whole screen dies with a
                        // NetworkOnMainThreadException.
                        val url = withContext(Dispatchers.IO) { sign() }
                        val type = MediaFiles.mimeOf(MediaFiles.nameFor(path, mime), mime)
                        val file = withContext(Dispatchers.IO) {
                            MediaFiles.fetch(url, File(ctx.cacheDir, "audio"), MediaFiles.nameFor(path, mime))
                        }
                        withContext(Dispatchers.Main) {
                            try {
                                MediaFiles.openInAnyApp(ctx, file, type)
                                opened = true
                            } catch (e: ActivityNotFoundException) {
                                opened = false
                            }
                        }
                        if (!opened) {
                            withContext(Dispatchers.Main) { playInApp(file, type) }
                        }
                    }.onFailure { e -> failure = e.javaClass.simpleName + ": " + (e.message ?: "") }
                    busy = false
                }
            }
        )
    }
    if (label != null) {
        Text(label, fontSize = 12.sp, color = Palette.InkSoft)
    }
    if (failure != null) {
        Text(Str.cantPlay.of(arabic), fontSize = 12.sp, color = Palette.Red)
        Text(failure!!.take(120), fontSize = 11.sp, color = Palette.InkSoft)
    }
}
