package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.Downloads
import com.frts.mps.core.data.Picker
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.AudioPlayButton
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.MessageText
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.ChatInputBar
import com.frts.mps.core.ui.ChatThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val AUDIO_EXT = listOf(".mp3", ".wav", ".m4a", ".aac", ".flac", ".aiff", ".aif", ".ogg", ".wma")

internal fun isAudio(path: String, mime: String): Boolean {
    if (mime.startsWith("audio/")) return true
    val lower = path.lowercase()
    return AUDIO_EXT.any { lower.endsWith(it) }
}

/**
 * One client's conversation: everything sent either way, with the files, plus a
 * box to write back and attach audio or any other file.
 */
@Composable
fun AdminChatScreen(
    state: AdminState,
    arabic: Boolean,
    deviceId: String,
    title: String,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var attachment by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickBeat by remember { mutableStateOf(false) }
    var confirmingClear by remember { mutableStateOf(false) }

    var live by remember { mutableStateOf<com.frts.mps.core.data.Realtime?>(null) }
    LaunchedEffect(deviceId) {
        live = state.openLive("frts:admin") {
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { state.openThread(deviceId) } }
            }
        }
    }
    DisposableEffect(deviceId) { onDispose { live?.stop() } }
    LaunchedEffect(deviceId) {
        runCatching {
            withContext(Dispatchers.IO) {
                state.openThread(deviceId)
                state.markThreadRead(deviceId)
            }
        }
        // While the thread is open the client's message arrives live; the pull
        // stays as the fallback when the socket is down.
        var tick = 0
        while (true) {
            kotlinx.coroutines.delay(5000)
            tick++
            if (live?.connected != true || tick % 4 == 0) {
                runCatching { withContext(Dispatchers.IO) { state.openThread(deviceId) } }
            }
        }
    }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            error = null
            scope.launch {
                runCatching {
                    val att = withContext(Dispatchers.IO) { state.uploadChatFile(uri) }
                    if (att.optLong("bytes", 0L) > 100L * 1024 * 1024) {
                        error = Str.fileTooBig.of(arabic)
                    } else {
                        attachment = att
                    }
                }.onFailure { error = state.messageOf(it) }
                busy = false
            }
        }
    }

    fun send(body: String, att: JSONObject?, voiceMs: Int) {
        if (body.isBlank() && att == null) return
        busy = true
        error = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    state.sendMessage(deviceId, body.trim(), att, voiceMs)
                    com.frts.mps.core.data.RealtimePush.broadcast(
                        state.api.realtimeBase(), state.api.anonKey(), "frts:device:$deviceId", "refresh"
                    )
                }
                attachment = null
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    fun sendVoice(file: java.io.File, ms: Int) {
        busy = true
        error = null
        scope.launch {
            runCatching {
                val att = withContext(Dispatchers.IO) {
                    state.uploadChatFile(file, "voice.m4a", "audio/mp4")
                }
                withContext(Dispatchers.IO) {
                    state.sendMessage(deviceId, "", att, ms)
                    com.frts.mps.core.data.RealtimePush.broadcast(
                        state.api.realtimeBase(), state.api.anonKey(), "frts:device:$deviceId", "refresh"
                    )
                }
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("${Str.chatWith.of(arabic)} $title", onBack = onBack, action = {
            androidx.compose.material3.IconButton(onClick = { confirmingClear = true }) {
                androidx.compose.material3.Icon(Icons.Filled.Delete, null)
            }
        })
        val list = state.thread
        val chat = remember(list) {
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                com.frts.mps.core.ui.chatMessageOf(
                    o,
                    mine = !o.optBoolean("from_client"),
                    sender = when {
                        o.optBoolean("is_system") -> Str.fromStudio.of(arabic)
                        // The admin side is «انت»; the other side is the client by
                        // the name he wrote, and his number when he wrote none.
                        !o.optBoolean("from_client") -> Str.you.of(arabic)
                        else -> title
                    }
                )
            }
        }
        ChatThread(
            messages = chat,
            arabic = arabic,
            modifier = Modifier.weight(1f),
            sign = { m -> state.api.sign(m.path, token = state.token, ttl = 300) },
            onSaveFile = { m ->
                val path = m.path
                val name = m.name.ifBlank { path.substringAfterLast('/') }
                scope.launch {
                    runCatching {
                        val url = withContext(Dispatchers.IO) { state.api.sign(path, token = state.token, ttl = 300) }
                        Downloads.start(ctx, url, name, name)
                    }.onFailure { error = state.messageOf(it) }
                }
            },
            onDelete = { m ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            state.deleteMessage(deviceId, m.id)
                            com.frts.mps.core.data.RealtimePush.broadcast(
                                state.api.realtimeBase(), state.api.anonKey(), "frts:device:$deviceId", "refresh"
                            )
                        }
                    }.onFailure { error = state.messageOf(it) }
                }
            },
            empty = { Text(Str.chatEmpty.of(arabic), color = Palette.InkSoft) }
        )
        if (attachment != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${Str.attachment.of(arabic)}: ${attachment!!.str("name")}",
                    fontSize = 12.sp, color = Palette.GreenDeep,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { attachment = null }) { Text(Str.cancel.of(arabic)) }
                TextButton(onClick = { send("", attachment, 0) }, enabled = !busy) { Text(Str.send.of(arabic)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { pickBeat = true }, enabled = !busy) {
                Text(Str.sendBeat.of(arabic), fontSize = 12.sp)
            }
        }
        ChatInputBar(
            arabic = arabic,
            busy = busy,
            onSendText = { text -> send(text, attachment, 0) },
            onSendVoice = { file, ms -> sendVoice(file, ms) },
            onAttach = { pickAudio.launch("audio/*") }
        )
        if (error != null) {
            Text(
                error!!, color = Palette.Red, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
            )
        }
    }

    if (pickBeat) {
        BeatPickerDialog(state, arabic, onClose = { pickBeat = false }) { beat, path, label ->
            pickBeat = false
            busy = true
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { state.sendBeatFile(deviceId, beat, path, label) }
                }.onFailure { error = state.messageOf(it) }
                busy = false
            }
        }
    }

    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(Str.deleteConversation.of(arabic), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { state.clearThread(deviceId) } }
                            .onFailure { error = state.messageOf(it) }
                    }
                }) { Text(Str.yes.of(arabic), color = com.frts.mps.core.ui.Palette.GreenDeep, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClear = false }) { Text(Str.cancel.of(arabic)) }
            }
        )
    }
}

/** Pick a beat, then which of its files to send. */
@Composable
private fun BeatPickerDialog(
    state: AdminState,
    arabic: Boolean,
    onClose: () -> Unit,
    onPick: (JSONObject, String, String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(Str.chooseWhatToSend.of(arabic)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val beats = state.beats
                if (beats.length() == 0) {
                    Text(Str.empty.of(arabic), color = Palette.InkSoft)
                }
                for (i in 0 until beats.length()) {
                    val b = beats.getJSONObject(i)
                    val sample = jtext(b, "sample_path")
                    val wav = jtext(b, "wav_path")
                    val stems = jtext(b, "stems_path")
                    Text(jtext(b, "title"), style = MaterialTheme.typography.titleSmall)
                    if (sample.isBlank() && wav.isBlank() && stems.isBlank()) {
                        Text(Str.noFilesOnBeat.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    }
                    if (sample.isNotBlank()) {
                        SecondaryButton(Str.sampleFile.of(arabic)) { onPick(b, sample, Str.sampleFile.of(arabic)) }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (wav.isNotBlank()) {
                        SecondaryButton(Str.wavFile.of(arabic)) { onPick(b, wav, Str.wavFile.of(arabic)) }
                        Spacer(Modifier.height(6.dp))
                    }
                    if (stems.isNotBlank()) {
                        SecondaryButton(Str.stemsFile.of(arabic)) { onPick(b, stems, Str.stemsFile.of(arabic)) }
                        Spacer(Modifier.height(6.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(Str.cancel.of(arabic)) } }
    )

}
