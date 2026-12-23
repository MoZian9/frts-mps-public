package com.frts.mps.client.ui

import com.frts.mps.core.data.str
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.BuildConfig
import com.frts.mps.client.AppState
import com.frts.mps.core.data.Downloads
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.AudioPlayButton
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.EmptyState
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.MessageText
import com.frts.mps.core.ui.PermissionsCard
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.ChatInputBar
import com.frts.mps.core.ui.ChatThread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun PurchasesScreen(state: AppState, arabic: Boolean, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    fun download(path: String, name: String, title: String) {
        if (path.isBlank()) return
        scope.launch {
            runCatching {
                val url = withContext(Dispatchers.IO) { state.api.sign(path, deviceKey = state.deviceKey) }
                Downloads.start(ctx, url, name, title)
            }.onFailure { error = state.messageOf(it) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.myPurchases.of(arabic), action = {
            androidx.compose.material3.IconButton(onClick = onSettings) {
                androidx.compose.material3.Icon(Icons.Filled.Settings, null)
            }
        })
        val all = state.purchases
        if (all.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Str.empty.of(arabic), Str.serviceBeatsDesc.of(arabic))
            }
            return@Column
        }
        val rows = (0 until all.length()).map { all.getJSONObject(it) }
        val isMix = { p: JSONObject -> p.str("kind").ifBlank { "beat" } == "mix" }
        val beats = rows.filter { !isMix(it) }
        val mixes = rows.filter { isMix(it) }
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (beats.isNotEmpty()) {
                item { Label(Str.beatsTab.of(arabic)) }
                items(beats) { p ->
                    CardBox {
                        Text(p.str("title"), style = MaterialTheme.typography.titleMedium)
                        val bits = buildList {
                            if (p.optInt("bpm") > 0) add("${p.optInt("bpm")} BPM")
                            if (p.str("music_key").isNotBlank()) add(p.str("music_key"))
                        }
                        if (bits.isNotEmpty()) Text(bits.joinToString(" · "), fontSize = 12.sp, color = Palette.InkSoft)
                        if (p.str("wav_path").isNotBlank()) {
                            AudioPlayButton(path = p.str("wav_path"), arabic = arabic, label = Str.listen.of(arabic)) {
                                state.api.sign(p.str("wav_path"), deviceKey = state.deviceKey, ttl = 300)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(Str.downloadWav.of(arabic)) {
                            download(p.str("wav_path"), "${p.str("title")}.wav", p.str("title"))
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(Str.downloadStems.of(arabic), enabled = p.str("stems_path").isNotBlank()) {
                            download(p.str("stems_path"), "${p.str("title")}-stems.zip", p.str("title"))
                        }
                        if (p.str("stems_path").isBlank()) {
                            Text(Str.noStems.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                        }
                    }
                }
            }
            if (mixes.isNotEmpty()) {
                item { Label(Str.mixedMastered.of(arabic)) }
                items(mixes) { p ->
                    CardBox {
                        Text(p.str("title"), style = MaterialTheme.typography.titleMedium)
                        val when_ = p.str("delivered_at").take(10)
                        Text(
                            listOf(Str.mixedMastered.of(arabic), when_).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 12.sp, color = Palette.InkSoft
                        )
                        if (p.str("note").isNotBlank()) {
                            Text(p.str("note"), fontSize = 12.sp, color = Palette.InkSoft)
                        }
                        val path = p.str("file_path")
                        if (path.isNotBlank()) {
                            AudioPlayButton(path = path, arabic = arabic, label = Str.listen.of(arabic)) {
                                state.api.sign(path, deviceKey = state.deviceKey, ttl = 300)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(Str.downloadTrack.of(arabic)) {
                            download(path, "${p.str("title")}.wav", p.str("title"))
                        }
                        val poster = p.str("cover_path")
                        if (poster.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            SecondaryButton(Str.downloadCover.of(arabic)) {
                                val ext = poster.substringAfterLast('.', "jpg").ifBlank { "jpg" }
                                download(poster, "${p.str("title")}-cover.$ext", p.str("title"))
                            }
                        }
                    }
                }
            }
            item {
                Text(Str.purchasesPrivate.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }
        }
        if (error != null) Text(error!!, color = Palette.Red, modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun MessagesScreen(state: AppState, arabic: Boolean, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var attachment by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmingClear by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { state.markMessagesRead() }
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

    // One send path for text, a file, or a voice note: the message goes in, the
    // other side is told to pull, and the thread is read back from the server.
    fun send(body: String, att: JSONObject?, voiceMs: Int) {
        if (body.isBlank() && att == null) return
        busy = true
        error = null
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    state.sendMessage(body.trim(), att, voiceMs)
                    com.frts.mps.core.data.RealtimePush.broadcast(
                        state.api.realtimeBase(), state.api.anonKey(), "frts:admin", "refresh"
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
                    state.sendMessage("", att, ms)
                    com.frts.mps.core.data.RealtimePush.broadcast(
                        state.api.realtimeBase(), state.api.anonKey(), "frts:admin", "refresh"
                    )
                }
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    // The studio's reply arrives on the live channel the moment it is sent. The
    // five-second pull stays only as the fallback for a dropped socket.
    var live by remember { mutableStateOf<com.frts.mps.core.data.Realtime?>(null) }
    LaunchedEffect(Unit) {
        live = state.openLive("frts:device:${state.deviceKey}") {
            scope.launch { runCatching { state.refreshMessages() } }
        }
    }
    DisposableEffect(Unit) { onDispose { live?.stop() } }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            kotlinx.coroutines.delay(5000)
            tick++
            // A missed broadcast must never leave the screen stale: while the
            // socket is down this pulls every five seconds, and while it is up it
            // still pulls once every twenty as a safety net.
            if (live?.connected != true || tick % 4 == 0) runCatching { state.refreshMessages() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.messages.of(arabic), action = {
            androidx.compose.material3.IconButton(onClick = { confirmingClear = true }) {
                androidx.compose.material3.Icon(Icons.Filled.Delete, null)
            }
            androidx.compose.material3.IconButton(onClick = onSettings) {
                androidx.compose.material3.Icon(Icons.Filled.Settings, null)
            }
        })
        val list: JSONArray = state.messages
        val chat = remember(list) {
            (0 until list.length()).map { i ->
                val o = list.getJSONObject(i)
                com.frts.mps.core.ui.chatMessageOf(
                    o,
                    mine = o.optBoolean("from_client"),
                    sender = when {
                        o.optBoolean("is_system") -> Str.fromStudio.of(arabic)
                        o.optBoolean("from_client") -> Str.you.of(arabic)
                        else -> Str.admin.of(arabic)
                    }
                )
            }
        }
        ChatThread(
            messages = chat,
            arabic = arabic,
            modifier = Modifier.weight(1f),
            sign = { m -> state.api.sign(m.path, deviceKey = state.deviceKey, ttl = 300) },
            onSaveFile = { m ->
                val path = m.path
                val name = m.name.ifBlank { path.substringAfterLast('/') }
                scope.launch {
                    runCatching {
                        val url = withContext(Dispatchers.IO) { state.api.sign(path, deviceKey = state.deviceKey) }
                        Downloads.start(ctx, url, name, name)
                    }.onFailure { error = state.messageOf(it) }
                }
            },
            onDelete = { m ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            state.deleteMessage(m.id)
                            com.frts.mps.core.data.RealtimePush.broadcast(
                                state.api.realtimeBase(), state.api.anonKey(), "frts:admin", "refresh"
                            )
                        }
                    }.onFailure { error = state.messageOf(it) }
                }
            },
            empty = { EmptyState(Str.noMessages.of(arabic), Str.chatEmpty.of(arabic)) }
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

    if (confirmingClear) {
        ClearChatDialog(
            arabic = arabic,
            onDismiss = { confirmingClear = false },
            onConfirm = {
                confirmingClear = false
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { state.deleteConversation() } }
                        .onFailure { error = state.messageOf(it) }
                }
            }
        )
    }
}

/* One short question and two buttons. No paragraph under it. */
@Composable
private fun ClearChatDialog(arabic: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Str.deleteConversation.of(arabic), fontWeight = FontWeight.Bold) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(Str.yes.of(arabic), color = Palette.GreenDeep, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(Str.cancel.of(arabic)) } }
    )
}

internal fun isAudioFile(path: String, mime: String): Boolean {
    if (mime.startsWith("audio/")) return true
    val lower = path.lowercase()
    return listOf(".mp3", ".wav", ".m4a", ".aac", ".flac", ".aiff", ".aif", ".ogg", ".wma")
        .any { lower.endsWith(it) }
}

@Composable
fun SettingsScreen(state: AppState, arabic: Boolean, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    // A code is on screen for two minutes and then it is gone. Pressing again
    // makes a new one, and that one gets its own two minutes.
    LaunchedEffect(state.pairCode) {
        if (state.pairCode != null) {
            kotlinx.coroutines.delay(120_000)
            state.pairCode = null
        }
    }
    var phone by remember { mutableStateOf(state.profilePhone) }
    var name by remember { mutableStateOf(state.profileName) }
    var saved by remember { mutableStateOf(false) }
    var pairCode by remember { mutableStateOf("") }
    var pairBusy by remember { mutableStateOf(false) }
    var pairError by remember { mutableStateOf<String?>(null) }
    var pairLinkedOk by remember { mutableStateOf(false) }
    var confirmingUnlink by remember { mutableStateOf(false) }
    var unlinked by remember { mutableStateOf(false) }
    var nameSaved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { state.loadPairStatus() }
        runCatching { state.loadProfile() }
        name = state.profileName
        phone = state.profilePhone
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.settings.of(arabic), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CardBox {
                Label(Str.language.of(arabic))
                Row(Modifier.padding(top = 8.dp)) {
                    Chip(Str.arabic.of(arabic), arabic) { state.useLanguage(true) }
                    Chip(Str.english.of(arabic), !arabic) { state.useLanguage(false) }
                }
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.theme.of(arabic))
                Row(Modifier.padding(top = 8.dp)) {
                    Chip(Str.lightTheme.of(arabic), !state.dark) { state.useTheme(false) }
                    Chip(Str.darkTheme.of(arabic), state.dark) { state.useTheme(true) }
                }
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Field(Str.yourName.of(arabic), name, {
                    name = it
                    nameSaved = false
                })
                Spacer(Modifier.height(8.dp))
                SecondaryButton(if (nameSaved) Str.ok.of(arabic) else Str.save.of(arabic)) {
                    scope.launch {
                        runCatching { state.saveName(name) }.onSuccess { nameSaved = true }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Field(Str.yourNumber.of(arabic), phone, {
                    phone = it
                    saved = false
                }, numeric = true)
                Spacer(Modifier.height(8.dp))
                SecondaryButton(if (saved) Str.ok.of(arabic) else Str.save.of(arabic)) {
                    scope.launch {
                        runCatching { state.savePhoneOnly(phone) }.onSuccess { saved = true }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.pairDeviceTitle.of(arabic))
                Text(
                    "${Str.pairDevicesCount.of(arabic)}: ${state.pairDevices}",
                    fontSize = 13.sp,
                    color = if (state.pairDevices > 1) Palette.GreenDeep else Palette.InkSoft
                )
                // Every device shows itself: its name, its own id, where it runs,
                // when it was last seen, and its own way out of the account.
                val devs = state.devices
                for (i in 0 until devs.length()) {
                    val dv = devs.getJSONObject(i)
                    val isThis = dv.optBoolean("current")
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text(
                            (dv.str("name").ifBlank { dv.str("key") }) + if (isThis) " · " + Str.thisDevice.of(arabic) else "",
                            fontSize = 13.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            listOf(dv.str("platform"), Str.deviceId.of(arabic) + ": " + dv.str("key"))
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 11.sp, color = Palette.InkSoft
                        )
                        Text(dv.str("last_seen_at").take(16).replace("T", " "), fontSize = 11.sp, color = Palette.InkSoft)
                        if (!isThis) {
                            SecondaryButton(Str.unlinkThisDevice.of(arabic)) {
                                scope.launch {
                                    runCatching { state.unlinkDeviceById(dv.str("id")) }
                                        .onFailure { pairError = state.messageOf(it) }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                SecondaryButton(Str.pairShowCode.of(arabic), enabled = !pairBusy) {
                    pairBusy = true
                    pairError = null
                    scope.launch {
                        runCatching { state.makePairCode() }.onFailure { pairError = state.messageOf(it) }
                        pairBusy = false
                    }
                }
                val mine = state.pairCode
                if (!mine.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            mine, style = MaterialTheme.typography.headlineSmall,
                            color = Palette.GreenDeep, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { clipboard.setText(AnnotatedString(mine)) }) {
                            Text(Str.copy.of(arabic))
                        }
                    }
                    Text(Str.pairMyCodeHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
                Spacer(Modifier.height(14.dp))
                Field(Str.pairOtherCode.of(arabic), pairCode, { pairCode = it }, numeric = true)
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    if (pairLinkedOk) Str.pairLinkedOk.of(arabic) else Str.pairLinkDevice.of(arabic),
                    enabled = pairCode.trim().length == 6 && !pairBusy
                ) {
                    pairBusy = true
                    pairError = null
                    pairLinkedOk = false
                    scope.launch {
                        runCatching { state.redeemPair(pairCode.trim()) }
                            .onSuccess { pairCode = ""; pairLinkedOk = true }
                            .onFailure {
                                val msg = it.message.orEmpty()
                                pairError = if (msg.contains("device_has_data")) Str.pairHasData.of(arabic)
                                else Str.pairBad.of(arabic)
                            }
                        pairBusy = false
                    }
                }
                if (pairError != null) Text(pairError!!, fontSize = 12.sp, color = Palette.Red)
                Spacer(Modifier.height(14.dp))
                Text(Str.pairUnlinkHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                Spacer(Modifier.height(6.dp))
                SecondaryButton(Str.pairUnlink.of(arabic), enabled = !pairBusy) {
                    confirmingUnlink = true
                }
                if (unlinked) {
                    Text(Str.pairUnlinked.of(arabic), fontSize = 12.sp, color = Palette.Red)
                }
            }
            Spacer(Modifier.height(12.dp))
            PermissionsCard(arabic)
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.about.of(arabic))
                Text(Str.aboutBody.of(arabic))
                Spacer(Modifier.height(6.dp))
                Text("${Str.version.of(arabic)} ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Palette.InkSoft)
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.checkUpdate.of(arabic))
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.checkUpdate.of(arabic)) {
                    scope.launch { runCatching { state.checkUpdate() } }
                }
                when (state.updateCheck) {
                    1 -> Text(Str.checkingUpdate.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    2 -> Text(Str.upToDate.of(arabic), fontSize = 12.sp, color = Palette.GreenDeep)
                    3 -> Text(Str.checkFailed.of(arabic), fontSize = 12.sp, color = Palette.Red)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmingUnlink) {
        AlertDialog(
            onDismissRequest = { confirmingUnlink = false },
            title = { Text(Str.pairUnlink.of(arabic)) },
            text = { Text(Str.pairUnlinkHint.of(arabic)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingUnlink = false
                    pairBusy = true
                    scope.launch {
                        runCatching { state.unlinkDevice() }
                            .onSuccess { unlinked = true }
                            .onFailure { pairError = state.messageOf(it) }
                        pairBusy = false
                    }
                }) { Text(Str.pairUnlink.of(arabic)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingUnlink = false }) { Text(Str.cancel.of(arabic)) }
            }
        )
    }
}
