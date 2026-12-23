package com.frts.mps.core.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.frts.mps.core.data.MediaFiles
import com.frts.mps.core.i18n.Str
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import android.media.MediaRecorder
import android.os.Build
import kotlin.math.abs

/**
 * The conversation, drawn the way a messenger draws one: bubbles that hug their
 * side, the clock inside the bubble, consecutive messages from one side grouped
 * under a single day pill, and a voice note that plays where it sits.
 */
data class ChatMessage(
    val id: String,
    val body: String,
    val mine: Boolean,
    val system: Boolean,
    val at: String,
    val path: String = "",
    val name: String = "",
    val mime: String = "",
    val durationMs: Int = 0,
    val sender: String = ""
)

fun chatMessageOf(o: JSONObject, mine: Boolean, sender: String): ChatMessage {
    fun text(k: String): String = if (o.isNull(k)) "" else o.optString(k, "")
    return ChatMessage(
        id = text("id"),
        body = text("body"),
        mine = mine,
        system = o.optBoolean("is_system"),
        at = text("created_at"),
        path = text("attachment_path"),
        name = text("attachment_name"),
        mime = text("attachment_mime"),
        durationMs = o.optInt("attachment_duration_ms", 0),
        sender = sender
    )
}

/** Anything with one of these endings is played, not saved. */
fun isVoicePath(path: String, mime: String): Boolean {
    if (mime.startsWith("audio/")) return true
    val lower = path.lowercase()
    return listOf(".mp3", ".wav", ".m4a", ".aac", ".flac", ".aiff", ".aif", ".ogg", ".wma", ".opus")
        .any { lower.endsWith(it) }
}

@Composable
fun ChatThread(
    messages: List<ChatMessage>,
    arabic: Boolean,
    modifier: Modifier = Modifier,
    sign: suspend (ChatMessage) -> String,
    onSaveFile: (ChatMessage) -> Unit,
    onDelete: (ChatMessage) -> Unit,
    canDelete: (ChatMessage) -> Boolean = { it.mine && !it.system },
    empty: @Composable () -> Unit = {}
) {
    val listState = rememberLazyListState()
    var pendingDelete by remember { mutableStateOf<ChatMessage?>(null) }
    // One player for the conversation, so a note keeps playing while he scrolls.
    val ctx = LocalContext.current
    val audioScope = rememberCoroutineScope()
    val audio = remember { ChatAudio(ctx, audioScope) }
    DisposableEffect(Unit) { onDispose { audio.stop() } }

    // A new message pulls the view to the end, the way a chat does.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Box(modifier.fillMaxSize()) {
        if (messages.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { empty() }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                itemsIndexed(messages) { index, m ->
                    val previous = messages.getOrNull(index - 1)
                    val next = messages.getOrNull(index + 1)
                    val newDay = previous == null || dayOf(previous.at) != dayOf(m.at)
                    val firstOfGroup = newDay || previous?.mine != m.mine ||
                        previous?.system != m.system || gapMinutes(previous.at, m.at) > 3
                    val lastOfGroup = next == null || next.mine != m.mine ||
                        next.system != m.system || dayOf(next.at) != dayOf(m.at) ||
                        gapMinutes(m.at, next.at) > 3

                    if (newDay) DayPill(dayLabel(m.at, arabic))
                    ChatBubble(
                        message = m,
                        audio = audio,
                        arabic = arabic,
                        firstOfGroup = firstOfGroup,
                        lastOfGroup = lastOfGroup,
                        sign = sign,
                        onSaveFile = { onSaveFile(m) },
                        onLongPress = { if (canDelete(m)) pendingDelete = m }
                    )
                    Spacer(Modifier.height(if (lastOfGroup) 8.dp else 2.dp))
                }
            }
        }
    }

    val doomed = pendingDelete
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(Str.deleteMessage.of(arabic)) },
            text = { Text(Str.deleteMessageHint.of(arabic)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    onDelete(doomed)
                }) { Text(Str.delete.of(arabic)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(Str.cancel.of(arabic)) }
            }
        )
    }
}

@Composable
private fun DayPill(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                label,
                fontSize = 11.sp,
                color = Palette.InkSoft,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatBubble(
    message: ChatMessage,
    arabic: Boolean,
    audio: ChatAudio,
    firstOfGroup: Boolean,
    lastOfGroup: Boolean,
    sign: suspend (ChatMessage) -> String,
    onSaveFile: () -> Unit,
    onLongPress: () -> Unit
) {
    val mine = message.mine
    val system = message.system
    val r = 14.dp
    val tail = 3.dp
    val shape = when {
        system -> RoundedCornerShape(10.dp)
        // The corner nearest the speaker is clipped on the last of a group, which
        // is what gives a messenger its stacked look.
        mine -> RoundedCornerShape(r, r, if (lastOfGroup) tail else r, r)
        else -> RoundedCornerShape(r, r, r, if (lastOfGroup) tail else r)
    }
    val bubbleColor = when {
        system -> MaterialTheme.colorScheme.surfaceVariant
        mine -> if (isDark()) Palette.GreenDeep.copy(alpha = 0.55f) else Color(0xFFDCF3D6)
        else -> MaterialTheme.colorScheme.surface
    }

    // His own messages sit on the right of the screen and the other side on the
    // left, whatever the reading direction is, the way a messenger does it.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(
        Modifier.fillMaxWidth().padding(top = if (firstOfGroup) 2.dp else 0.dp),
        horizontalArrangement = when {
            system -> Arrangement.Center
            mine == rtl -> Arrangement.Start
            else -> Arrangement.End
        }
    ) {
        Column(
            modifier = Modifier.widthIn(max = 320.dp),
            horizontalAlignment = when {
                system -> Alignment.CenterHorizontally
                mine == rtl -> Alignment.Start
                else -> Alignment.End
            }
        ) {
            // Who wrote it, on its own line above the bubble. A long name is cut
            // with an ellipsis instead of stretching the bubble or wrapping, and
            // the side it sits on still says which way the message went.
            if (!system && message.sender.isNotBlank()) {
                Text(
                    message.sender,
                    fontSize = 11.sp,
                    color = if (mine) Palette.GreenDeep else Palette.Blue,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp)
                )
            }
            Surface(
                modifier = Modifier.widthIn(max = 320.dp),
                shape = shape,
                color = bubbleColor,
                tonalElevation = if (mine || system) 0.dp else 1.dp
            ) {
                Column(
                    Modifier
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { onLongPress() }
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                ) {
                    if (system) {
                        Text(
                            Str.fromSystem.of(arabic),
                            fontSize = 11.sp,
                            color = Palette.GreenDeep,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (message.body.isNotBlank()) {
                        MessageText(message.body)
                    }
                    if (message.path.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        if (isVoicePath(message.path, message.mime)) {
                            // A file that arrived in a message can be played and kept,
                            // whether it is a voice note or a beat the studio sent.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                VoiceBubble(message = message, arabic = arabic, audio = audio, sign = sign)
                                IconButton(onClick = onSaveFile, modifier = Modifier.size(34.dp)) {
                                    Icon(
                                        Icons.Filled.Download,
                                        contentDescription = Str.saveFile.of(arabic),
                                        tint = Palette.InkSoft,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    message.name.ifBlank { message.path.substringAfterLast('/') },
                                    fontSize = 13.sp,
                                    color = Palette.InkSoft,
                                    modifier = Modifier.widthIn(max = 190.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                TextButton(onClick = onSaveFile) { Text(Str.saveFile.of(arabic), fontSize = 12.sp) }
                            }
                        }
                    }
                    // The clock sits inside the bubble, bottom corner, as a messenger
                    // does it, not on a line of its own underneath.
                    Row(
                        Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            clockOfDate(message.at),
                            fontSize = 10.sp,
                            color = if (mine && !isDark()) Palette.GreenDeep else Palette.InkSoft
                        )
                        if (mine && !system) {
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "✓✓",
                                fontSize = 10.sp,
                                color = if (message.mine) Palette.Blue else Palette.InkSoft
                            )
                            // A visible way to delete, so it does not depend on
                            // knowing that a long press exists.
                            IconButton(
                                onClick = { onLongPress() },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = Str.deleteMessage.of(arabic),
                                    tint = Palette.InkSoft,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One player for the whole conversation. It lives with the thread, not with the
 * bubble, so scrolling a note off the screen does not stop it: the bubble only
 * shows where the sound has got to. Pause keeps the place, and a tap on the bars
 * moves there, the way a voice note behaves in a messenger.
 */
@Stable
class ChatAudio(private val ctx: Context, private val scope: CoroutineScope) {
    var playingId by mutableStateOf<String?>(null); private set
    var busyId by mutableStateOf<String?>(null); private set
    var failedId by mutableStateOf<String?>(null); private set
    var positionMs by mutableStateOf(0); private set
    var durationMs by mutableStateOf(0); private set

    private var player: MediaPlayer? = null
    private var current: String? = null

    fun holds(id: String): Boolean = current == id

    private fun release() {
        runCatching { player?.stop(); player?.release() }
        player = null
        current = null
        playingId = null
        positionMs = 0
        durationMs = 0
    }

    /** Play, pause, or carry on from where it was paused. */
    fun toggle(message: ChatMessage, sign: suspend (ChatMessage) -> String) {
        val p = player
        if (p != null && current == message.id) {
            if (p.isPlaying) {
                p.pause()
                positionMs = runCatching { p.currentPosition }.getOrDefault(positionMs)
                playingId = null
            } else {
                p.start()
                playingId = message.id
            }
            return
        }
        release()
        busyId = message.id
        failedId = null
        scope.launch {
            runCatching {
                val url = withContext(Dispatchers.IO) { sign(message) }
                val name = MediaFiles.nameFor(message.path, message.mime)
                val file = withContext(Dispatchers.IO) {
                    MediaFiles.fetch(url, File(ctx.cacheDir, "voice"), name)
                }
                withContext(Dispatchers.Main) { start(message, file) }
            }.onFailure { failedId = message.id }
            busyId = null
        }
    }

    private fun start(message: ChatMessage, file: File) {
        release()
        val mp = MediaPlayer()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        mp.setDataSource(ctx, uri)
        val attrs = android.media.AudioAttributes.Builder()
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        if (Build.VERSION.SDK_INT >= 29) {
            attrs.setAllowedCapturePolicy(android.media.AudioAttributes.ALLOW_CAPTURE_BY_NONE)
        }
        mp.setAudioAttributes(attrs.build())
        mp.prepare()
        mp.start()
        mp.setOnCompletionListener {
            positionMs = 0
            playingId = null
        }
        player = mp
        current = message.id
        durationMs = runCatching { mp.duration }.getOrDefault(message.durationMs)
        playingId = message.id
    }

    /** A tap on the bars plays from that point. */
    fun seek(fraction: Float) {
        val p = player ?: return
        val total = runCatching { p.duration }.getOrDefault(0)
        if (total <= 0) return
        val to = (total * fraction.coerceIn(0f, 1f)).toInt()
        runCatching { p.seekTo(to) }
        positionMs = to
    }

    fun tick() {
        positionMs = runCatching { player?.currentPosition ?: 0 }.getOrDefault(positionMs)
    }

    fun stop() = release()
}

/**
 * A voice note where it was sent: play or pause, the bars, and how long it runs.
 * The bars are a stable pattern for the message, so the same note always looks
 * the same instead of flickering a different shape on every redraw.
 */
@Composable
private fun VoiceBubble(
    message: ChatMessage,
    arabic: Boolean,
    audio: ChatAudio,
    sign: suspend (ChatMessage) -> String
) {
    val playing = audio.playingId == message.id
    val busy = audio.busyId == message.id
    val failed = audio.failedId == message.id
    val held = audio.holds(message.id)
    val position = if (held) audio.positionMs else 0
    val total = if (held && audio.durationMs > 0) audio.durationMs
                else if (message.durationMs > 0) message.durationMs else 0
    val bars = remember(message.id) { barsFor(message.id) }

    // Only the visible bubble keeps reading the clock; the sound itself lives
    // with the thread.
    LaunchedEffect(playing) {
        while (playing) {
            audio.tick()
            delay(120)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = CircleShape,
            color = if (message.mine) Palette.Green else Palette.GreenDeep,
            modifier = Modifier.size(36.dp)
        ) {
            IconButton(onClick = { audio.toggle(message, sign) }) {
                Icon(
                    imageVector = when {
                        playing -> Icons.Filled.Pause
                        held && !playing -> Icons.Filled.PlayArrow
                        else -> Icons.Filled.PlayArrow
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .width(140.dp)
                .pointerInput(message.id) {
                    detectTapGestures { offset ->
                        if (size.width > 0) audio.seek(offset.x / size.width)
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val progress = if (total > 0) position.toFloat() / total.toFloat() else 0f
            bars.forEachIndexed { i, barHeight ->
                val played = bars.isNotEmpty() && i.toFloat() / bars.size <= progress
                Box(
                    Modifier
                        .width(2.dp)
                        .height(barHeight)
                        .background(
                            color = if (played) Palette.GreenDeep else Palette.InkSoft.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(2.dp)
                        )
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (busy) Str.loadingShort.of(arabic)
            else clockOf(if (held && position > 0) position else total),
            fontSize = 11.sp,
            color = Palette.InkSoft
        )
    }
    if (failed) {
        Text(Str.audioFailed.of(arabic), fontSize = 11.sp, color = Palette.Red)
    }
}

/** A stable bar pattern for a note, so the same note keeps the same shape. */
private fun barsFor(id: String): List<androidx.compose.ui.unit.Dp> {
    val seed = abs(id.hashCode())
    var x = seed
    val out = ArrayList<androidx.compose.ui.unit.Dp>(28)
    for (i in 0 until 28) {
        x = (x * 1103515245 + 12345) and 0x7fffffff
        val h = 6 + (x % 16)
        out.add(h.dp)
    }
    return out
}

/**
 * The bar at the bottom of a chat: it grows with the text, the mic turns into a
 * recorder with the clock running and a stop and a cancel, and sending is one
 * button.
 */
@Composable
fun ChatInputBar(
    arabic: Boolean,
    busy: Boolean,
    onSendText: (String) -> Unit,
    onSendVoice: (File, Int) -> Unit,
    onAttach: () -> Unit,
    attachEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var target by remember { mutableStateOf<File?>(null) }
    var startedAt by remember { mutableStateOf(0L) }
    var micDenied by remember { mutableStateOf(false) }

    fun cancelRecording() {
        val rec = recorder
        recorder = null
        recording = false
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        target?.delete()
        target = null
        startedAt = 0L
        elapsed = 0
    }

    fun finishRecording(send: Boolean) {
        val rec = recorder
        recorder = null
        recording = false
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        val f = target
        target = null
        val ms = if (startedAt > 0L) (System.currentTimeMillis() - startedAt).toInt() else 0
        startedAt = 0L
        elapsed = 0
        if (f != null && f.exists() && f.length() > 0L) {
            if (send) onSendVoice(f, ms) else f.delete()
        } else {
            f?.delete()
        }
    }

    fun startRecording() {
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
            startedAt = System.currentTimeMillis()
            elapsed = 0
            micDenied = false
        }.onFailure {
            runCatching { rec.release() }
            micDenied = true
            f.delete()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else micDenied = true
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            if (startedAt > 0L) elapsed = (System.currentTimeMillis() - startedAt).toInt()
            delay(200)
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Column {
            if (micDenied) {
                Text(
                    Str.micDenied.of(arabic),
                    fontSize = 11.sp,
                    color = Palette.Red,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(onClick = onAttach, enabled = attachEnabled && !recording && !busy) {
                    Icon(Icons.Filled.AttachFile, null, tint = Palette.InkSoft)
                }
                if (recording) {
                    IconButton(onClick = { cancelRecording() }) {
                        Icon(Icons.Filled.Close, null, tint = Palette.Red)
                    }
                    Row(
                        Modifier.weight(1f).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(10.dp).background(Palette.Red, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            clockOf(elapsed),
                            fontSize = 15.sp,
                            color = Palette.Red,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(Str.recordingHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    }
                    Surface(shape = CircleShape, color = Palette.Green, modifier = Modifier.size(44.dp)) {
                        IconButton(onClick = { finishRecording(true) }) {
                            Icon(Icons.Filled.Send, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.weight(1f)
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            maxLines = 6,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                            keyboardActions = KeyboardActions(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp, max = 140.dp)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            decorationBox = { inner ->
                                if (text.isEmpty()) {
                                    Text(
                                        Str.writeMessage.of(arabic),
                                        fontSize = 14.sp,
                                        color = Palette.InkSoft
                                    )
                                }
                                inner()
                            }
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    if (text.isBlank()) {
                        Surface(shape = CircleShape, color = Palette.Green, modifier = Modifier.size(44.dp)) {
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        ctx, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) startRecording() else permission.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            ) {
                                Icon(Icons.Filled.Mic, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    } else {
                        Surface(shape = CircleShape, color = Palette.Green, modifier = Modifier.size(44.dp)) {
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    val body = text.trim()
                                    if (body.isNotEmpty()) {
                                        text = ""
                                        onSendText(body)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.Send, null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The speed ladder in words, the same words on every screen. */
fun speedWords(key: String, arabic: Boolean): String = when (key) {
    "speed_asap" -> Str.speedAsap.of(arabic)
    "speed_3d" -> Str.speed3d.of(arabic)
    "speed_4d" -> Str.speed4d.of(arabic)
    "speed_5d" -> Str.speed5d.of(arabic)
    "speed_pick" -> Str.speedPick.of(arabic)
    else -> key
}

/**
 * The date the paid-for speed lands on. The ladder counts from the moment the
 * studio accepted, and a date the artist picked wins over the ladder. Before
 * acceptance there is no date to claim.
 */
fun deliveryDate(speed: String, decidedAt: String, chosen: String): String {
    val pick = chosen.take(10)
    if (speed == "speed_pick" && pick.isNotBlank()) return pick
    val days = when (speed) {
        "speed_asap" -> 2
        "speed_3d" -> 3
        "speed_4d" -> 4
        "speed_5d" -> 5
        else -> 0
    }
    val base = decidedAt.take(10)
    if (days == 0 || base.isBlank()) return pick
    return try {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(base) ?: return pick
        val c = Calendar.getInstance().apply { time = d; add(Calendar.DAY_OF_MONTH, days) }
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
    } catch (e: Throwable) {
        pick
    }
}

/**
 * An instant from the server on the phone's own clock. A code expiry read two
 * hours off is the one date that can cost the artist the release.
 */
fun localStamp(iso: String): String {
    if (iso.isBlank()) return ""
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss"
    )
    for (pat in patterns) {
        try {
            val d = SimpleDateFormat(pat, Locale.US).parse(iso) ?: continue
            return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(d)
        } catch (e: Throwable) {
        }
    }
    return iso.take(16).replace('T', ' ')
}

/** "14:32" from an ISO timestamp. */
fun clockOfDate(iso: String): String {
    if (iso.length < 16) return iso.take(16)
    return try {
        val date = iso.substring(0, 19).replace('T', ' ')
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val d = fmt.parse(date) ?: return iso.substring(11, 16)
        SimpleDateFormat("HH:mm", Locale.US).format(d)
    } catch (e: Throwable) {
        iso.substring(11, 16)
    }
}

private fun dayOf(iso: String): String = iso.take(10)

private fun gapMinutes(a: String, b: String): Long {
    if (a.length < 19 || b.length < 19) return 99
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        val da = fmt.parse(a.take(19)) ?: return 99
        val db = fmt.parse(b.take(19)) ?: return 99
        abs(db.time - da.time) / 60000
    } catch (e: Throwable) {
        99
    }
}

/** Today, yesterday, or the date, the way a chat names a day. */
fun dayLabel(iso: String, arabic: Boolean): String {
    if (iso.length < 10) return iso
    val day = iso.take(10)
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = Calendar.getInstance()
    val target = try {
        fmt.parse(day)
    } catch (e: Throwable) {
        null
    } ?: return day
    val a = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val t = Calendar.getInstance().apply {
        time = target
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val diff = ((a.timeInMillis - t.timeInMillis) / 86_400_000L).toInt()
    return when {
        diff == 0 -> Str.today.of(arabic)
        diff == 1 -> Str.yesterday.of(arabic)
        else -> SimpleDateFormat("d MMM yyyy", if (arabic) Locale("ar") else Locale.US).format(target)
    }
}

@Composable
private fun isDark(): Boolean = !MaterialTheme.colorScheme.background.luminanceHigh()

private fun Color.luminanceHigh(): Boolean {
    val v = (0.299 * red + 0.587 * green + 0.114 * blue)
    return v > 0.5
}

/** Kept for the screens that still want a labelled day. */
fun chatDayText(iso: String, arabic: Boolean): String = dayLabel(iso, arabic)

/** The delete action, exposed so a screen can offer it outside the bubble too. */
@Composable
fun DeleteMessageRow(arabic: Boolean, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, null, tint = Palette.Red, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(Str.deleteMessage.of(arabic), fontSize = 12.sp, color = Palette.Red, textAlign = TextAlign.End)
        }
    }
}
