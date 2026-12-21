package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.Downloads
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.AudioPlayButton
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/* ------------------------------------------------------------------ customers */

@Composable
fun ClientsScreen(
    state: AdminState,
    arabic: Boolean,
    onOpenChat: (String, String) -> Unit,
    onSend: (JSONObject) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var asking by remember { mutableStateOf<JSONObject?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var sentFor by remember { mutableStateOf<JSONObject?>(null) }

    val all = (0 until state.clients.length()).map { state.clients.getJSONObject(it) }
    val shown = all.filter { c ->
        query.isBlank() || listOf(c.str("name"), c.str("phone"), c.str("key"))
            .any { it.contains(query.trim(), ignoreCase = true) }
    }

    // What was sent to one customer is a page of its own, like every other edit.
    val sentClient = sentFor
    if (sentClient != null) {
        SentToPage(state, arabic, sentClient) { sentFor = null }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.clientsSection.of(arabic))
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Field(Str.searchCustomers.of(arabic), query, { query = it })
            }
            if (note != null) item { Text(note!!, color = Palette.GreenDeep, fontSize = 13.sp) }
            if (shown.isEmpty()) item { Text(Str.noClients.of(arabic), color = Palette.InkSoft) }
            items(shown) { c ->
                val name = c.str("name").ifBlank { c.str("phone") }.ifBlank { c.str("key") }
                val blocked = c.optBoolean("blocked")
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                            Text(
                                "${Str.clientOrders.of(arabic)}: ${c.optInt("orders")} · " +
                                    Str.myPurchases.of(arabic) + ": " + c.optInt("purchases") +
                                    " · " + c.str("last_seen_at").take(10),
                                fontSize = 11.sp, color = Palette.InkSoft
                            )
                        }
                        if (blocked) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Palette.Red.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(Str.blockedCustomer.of(arabic), color = Palette.Red, fontSize = 11.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { onOpenChat(c.str("device_id"), name) }) {
                            Text(Str.openChat.of(arabic), fontSize = 13.sp)
                        }
                        TextButton(onClick = { editing = c }) { Text(Str.edit.of(arabic), fontSize = 13.sp) }
                        TextButton(onClick = { sentFor = c }) { Text(Str.sentToThem.of(arabic), fontSize = 13.sp) }
                        TextButton(onClick = { asking = c }) {
                            Text(
                                if (blocked) Str.unblockCustomer.of(arabic) else Str.blockCustomer.of(arabic),
                                fontSize = 13.sp,
                                color = if (blocked) Palette.GreenDeep else Palette.Red
                            )
                        }
                    }
                }
            }
        }
    }

    val edit = editing
    if (edit != null) {
        var name by remember(edit) { mutableStateOf(edit.str("name")) }
        var phone by remember(edit) { mutableStateOf(edit.str("phone")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(Str.editClient.of(arabic)) },
            text = {
                Column {
                    Field(Str.yourName.of(arabic), name, { name = it })
                    Field(Str.yourNumber.of(arabic), phone, { phone = it }, numeric = true)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() || phone.isNotBlank(), onClick = {
                    val id = edit.str("device_id")
                    editing = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.saveClient(id, name, phone) }
                            note = Str.clientSaved.of(arabic)
                        }.onFailure { note = state.messageOf(it) }
                    }
                }) { Text(Str.save.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }

    val target = asking
    if (target != null) {
        val blocked = target.optBoolean("blocked")
        AlertDialog(
            onDismissRequest = { asking = null },
            title = {
                Text(if (blocked) Str.unblockCustomer.of(arabic) else Str.blockCustomer.of(arabic))
            },
            text = {
                Column {
                    Text(target.str("name").ifBlank { target.str("phone") }.ifBlank { target.str("key") })
                    Spacer(Modifier.height(8.dp))
                    Text(Str.blockHint.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.str("device_id")
                    asking = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.setBlocked(id, !blocked) }
                            note = if (blocked) Str.unblockCustomer.of(arabic) else Str.blockedCustomer.of(arabic)
                        }.onFailure { note = state.messageOf(it) }
                    }
                }) { Text(if (blocked) Str.unblockCustomer.of(arabic) else Str.blockCustomer.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }
}

/* ------------------------------------------------------------------ send a track */

@Composable
fun SendTrackScreen(state: AdminState, arabic: Boolean, client: JSONObject, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("mix") }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var notify by remember { mutableStateOf(true) }
    var audio by remember { mutableStateOf<Uri?>(null) }
    var audioName by remember { mutableStateOf("") }
    var beatId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    val who = client.str("name").ifBlank { client.str("phone") }.ifBlank { client.str("key") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            audio = uri
            audioName = com.frts.mps.core.data.Picker.displayName(state.ctx, uri)
        }
    }
    val beats = (0 until state.beats.length()).map { state.beats.getJSONObject(it) }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.sendTrack.of(arabic), onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CardBox {
                Label(Str.customerSees.of(arabic))
                Text(who, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(10.dp))
                Label(Str.whatSend.of(arabic))
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(Str.mixOption.of(arabic), kind == "mix") { kind = "mix" }
                    Chip(Str.beatOption.of(arabic), kind == "beat") { kind = "beat" }
                }
                if (kind == "mix") {
                    Spacer(Modifier.height(10.dp))
                    Field(Str.trackName.of(arabic), title, { title = it })
                    Field(Str.noticeBody.of(arabic), note, { note = it })
                    Spacer(Modifier.height(6.dp))
                    Text(Str.finalFileHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton(audioName.ifBlank { Str.finalFile.of(arabic) }) { pick.launch("audio/*") }
                } else {
                    Spacer(Modifier.height(10.dp))
                    Label(Str.beatOption.of(arabic))
                    Spacer(Modifier.height(6.dp))
                    if (beats.isEmpty()) {
                        Text(Str.empty.of(arabic), color = Palette.InkSoft, fontSize = 13.sp)
                    }
                    beats.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Chip(b.str("title"), b.str("id") == beatId) { beatId = b.str("id") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = notify, onCheckedChange = { notify = it })
                    Spacer(Modifier.height(0.dp))
                    Text(Str.sendNotify.of(arabic), fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    if (done) Str.sentOk.of(arabic) else Str.sendTrack.of(arabic),
                    enabled = !busy && (if (kind == "mix") title.isNotBlank() && audio != null else beatId.isNotBlank()),
                    busy = busy
                ) {
                    busy = true
                    error = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                if (kind == "mix") {
                                    state.sendTrack(client.str("device_id"), title.trim(), audio!!, note.trim(), notify)
                                } else {
                                    state.sellBeat(client.str("device_id"), beatId)
                                }
                            }
                            done = true
                        }.onFailure { error = state.messageOf(it) }
                        busy = false
                    }
                }
                if (error != null) Text(error!!, color = Palette.Red, fontSize = 13.sp)
            }
        }
    }
}

/* ------------------------------------------------------------------ public mixes */

@Composable
fun MixesScreen(state: AdminState, arabic: Boolean) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var audio by remember { mutableStateOf<Uri?>(null) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    var audioName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var doomed by remember { mutableStateOf<JSONObject?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            audio = uri
            audioName = com.frts.mps.core.data.Picker.displayName(state.ctx, uri)
        }
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { cover = it }
    val ctx = LocalContext.current

    // Editing one published mix opens its own page: save or cancel both come back here.
    val edited = editing
    if (edited != null) {
        MixEditPage(state, arabic, edited) { editing = null }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.mixesAdmin.of(arabic))
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                CardBox {
                    Field(Str.trackName.of(arabic), title, { title = it })
                    Field(Str.artistName.of(arabic), artist, { artist = it })
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton(audioName.ifBlank { Str.mixAudio.of(arabic) }) { pickAudio.launch("audio/*") }
                    Spacer(Modifier.height(6.dp))
                    SecondaryButton(if (cover == null) Str.mixCover.of(arabic) else Str.ok.of(arabic)) {
                        pickCover.launch("image/*")
                    }
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(Str.mixPublish.of(arabic), enabled = !busy && title.isNotBlank() && audio != null, busy = busy) {
                        busy = true
                        note = null
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { state.publishMix(title.trim(), artist.trim(), audio!!, cover) }
                                title = ""
                                artist = ""
                                audio = null
                                cover = null
                                audioName = ""
                                note = Str.mixPublished.of(arabic)
                            }.onFailure { note = state.messageOf(it) }
                            busy = false
                        }
                    }
                    if (note != null) Text(note!!, fontSize = 13.sp, color = Palette.GreenDeep)
                    Spacer(Modifier.height(6.dp))
                    Text(Str.libraryNote.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
            }
            val list = state.mixes
            if (list.length() == 0) item { Text(Str.noMixes.of(arabic), color = Palette.InkSoft) }
            items((0 until list.length()).map { list.getJSONObject(it) }) { m ->
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.str("title"), fontWeight = FontWeight.SemiBold)
                            Text(
                                listOf(m.str("artist"), m.str("created_at").take(10))
                                    .filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 11.sp, color = Palette.InkSoft
                            )
                        }
                        TextButton(onClick = { editing = m }) {
                            Text(Str.edit.of(arabic), fontSize = 13.sp)
                        }
                        TextButton(onClick = { doomed = m }) {
                            Text(Str.delete.of(arabic), color = Palette.Red, fontSize = 13.sp)
                        }
                    }
                    val path = m.str("audio_path")
                    if (path.isNotBlank()) {
                        AudioPlayButton(path = path, arabic = arabic, label = Str.listen.of(arabic)) {
                            state.api.sign(path, token = state.token, ttl = 300)
                        }
                        SecondaryButton(Str.downloadTrack.of(arabic)) {
                            scope.launch {
                                runCatching {
                                    val url = withContext(Dispatchers.IO) {
                                        state.api.sign(path, token = state.token, ttl = 300)
                                    }
                                    Downloads.start(
                                        ctx, url,
                                        m.str("title") + "." + path.substringAfterLast('.'),
                                        m.str("title")
                                    )
                                }.onFailure { note = state.messageOf(it) }
                            }
                        }
                    }
                }
            }
        }
    }

    val gone = doomed
    if (gone != null) {
        AlertDialog(
            onDismissRequest = { doomed = null },
            title = { Text(Str.delete.of(arabic)) },
            text = { Text(gone.str("title")) },
            confirmButton = {
                TextButton(onClick = {
                    val id = gone.str("id")
                    doomed = null
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { state.deleteMix(id) } }
                            .onFailure { note = state.messageOf(it) }
                    }
                }) { Text(Str.delete.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }
}

/* ------------------------------------------------------------------ notices */

@Composable
fun NoticesScreen(state: AdminState, arabic: Boolean) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var one by remember { mutableStateOf(false) }
    var deviceId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    val clients = (0 until state.clients.length()).map { state.clients.getJSONObject(it) }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.notices.of(arabic))
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                CardBox {
                    Field(Str.noticeTitle.of(arabic), title, { title = it })
                    Field(Str.noticeBody.of(arabic), body, { body = it })
                    Spacer(Modifier.height(8.dp))
                    Label(Str.sendNotice.of(arabic))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(Str.noticeAll.of(arabic), !one) { one = false; deviceId = "" }
                        Chip(Str.noticeOne.of(arabic), one) { one = true }
                    }
                    if (one) {
                        Spacer(Modifier.height(8.dp))
                        clients.forEach { c ->
                            val name = c.str("name").ifBlank { c.str("phone") }.ifBlank { c.str("key") }
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Chip(name, c.str("device_id") == deviceId) { deviceId = c.str("device_id") }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton(
                        Str.sendNotice.of(arabic),
                        enabled = !busy && title.isNotBlank() && body.isNotBlank() && (!one || deviceId.isNotBlank()),
                        busy = busy
                    ) {
                        busy = true
                        note = null
                        scope.launch {
                            runCatching {
                                val res = withContext(Dispatchers.IO) {
                                    state.sendNotice(if (one) "device" else "all", deviceId.ifBlank { null }, title.trim(), body.trim())
                                }
                                note = "${Str.reached.of(arabic)}: ${res.optInt("reached")}"
                                title = ""
                                body = ""
                            }.onFailure { note = state.messageOf(it) }
                            busy = false
                        }
                    }
                    if (note != null) Text(note!!, fontSize = 13.sp, color = Palette.GreenDeep)
                }
            }
            item { Label(Str.noticeHistory.of(arabic)) }
            val list = state.notices
            if (list.length() == 0) item { Text(Str.empty.of(arabic), color = Palette.InkSoft) }
            items((0 until list.length()).map { list.getJSONObject(it) }) { n ->
                CardBox {
                    Text(n.str("title"), fontWeight = FontWeight.SemiBold)
                    Text(n.str("body"), fontSize = 13.sp)
                    Text(
                        "${if (n.str("target") == "all") Str.noticeAll.of(arabic) else n.str("device_name")} · " +
                            "${Str.reached.of(arabic)}: ${n.optInt("reached")} · " + n.str("created_at").take(10),
                        fontSize = 11.sp, color = Palette.InkSoft
                    )
                }
            }
        }
    }
}

/* --------------------------------- downloads and installs, the slot «الناس» used to hold */

@Composable
fun DownloadsScreen(state: AdminState, arabic: Boolean) {
    val d = state.downloads
    val series = d.optJSONArray("series") ?: org.json.JSONArray()
    val days = (0 until series.length()).map { series.getJSONObject(it) }
    val max = days.maxOfOrNull { it.optInt("n") }?.coerceAtLeast(1) ?: 1

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.downloadsTab.of(arabic))
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                CardBox {
                    Text(Str.downloadsCount.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                    Text("${d.optInt("total")}", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Palette.GreenDeep)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Kpi(Str.installsAndroid.of(arabic), d.optInt("android"), Modifier.weight(1f))
                        Kpi(Str.installsWindows.of(arabic), d.optInt("windows"), Modifier.weight(1f))
                        Kpi(Str.installsWeb.of(arabic), d.optInt("web"), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Kpi(Str.last7.of(arabic), d.optInt("new7"), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(Str.installsNote.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
            }
            item {
                CardBox {
                    Label(Str.last7.of(arabic))
                    days.forEach { day ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(day.str("day").takeLast(5), fontSize = 11.sp, color = Palette.InkSoft, modifier = Modifier.padding(end = 8.dp))
                            Box(
                                Modifier
                                    .height(10.dp)
                                    .fillMaxWidth((day.optInt("n").toFloat() / max).coerceIn(0.02f, 1f))
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Palette.Green.copy(alpha = 0.55f))
                            )
                            Text(" ${day.optInt("n")}", fontSize = 11.sp, color = Palette.InkSoft)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Kpi(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.Green.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text("$value", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(label, fontSize = 11.sp, color = Palette.InkSoft)
    }
}

/* ------------------------------------------------------------------ editing a published mix */

@Composable
private fun MixEditPage(state: AdminState, arabic: Boolean, mix: JSONObject, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember(mix) { mutableStateOf(mix.str("title")) }
    var artist by remember(mix) { mutableStateOf(mix.str("artist")) }
    var audio by remember(mix) { mutableStateOf<Uri?>(null) }
    var cover by remember(mix) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) audio = it }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) cover = it }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.edit.of(arabic), onBack = { if (!busy) onClose() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Field(Str.trackName.of(arabic), title, { title = it })
            Field(Str.artistName.of(arabic), artist, { artist = it })
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                if (audio != null) Str.ok.of(arabic) else Str.replaceAudio.of(arabic),
                enabled = !busy
            ) { pickAudio.launch("audio/*") }
            Spacer(Modifier.height(6.dp))
            SecondaryButton(
                if (cover != null) Str.ok.of(arabic) else Str.replaceCover.of(arabic),
                enabled = !busy
            ) { pickCover.launch("image/*") }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = Palette.Red, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(Str.save.of(arabic), enabled = !busy && title.isNotBlank(), busy = busy) {
                busy = true
                error = null
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            state.editMix(mix.str("id"), title.trim(), artist.trim(), audio, cover)
                        }
                        onClose()
                    }.onFailure { error = state.messageOf(it) }
                    busy = false
                }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(Str.cancel.of(arabic), enabled = !busy) { onClose() }
        }
    }
}

/* ------------------------------------------------------------------ what was sent to one customer */

@Composable
private fun SentToPage(state: AdminState, arabic: Boolean, client: JSONObject, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceId = client.str("device_id")
    val name = client.str("name").ifBlank { client.str("phone") }.ifBlank { client.str("key") }
    var rows by remember { mutableStateOf<JSONArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<JSONObject?>(null) }

    fun reload() {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { state.purchases(deviceId) } }
                .onSuccess { rows = it }
                .onFailure { error = state.messageOf(it) }
        }
    }

    LaunchedEffect(deviceId) { reload() }

    val edited = editing
    if (edited != null) {
        PurchaseEditPage(state, arabic, edited) {
            editing = null
            reload()
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.sentToThem.of(arabic) + " · " + name, onBack = onBack)
        val list = rows
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error ?: Str.loading.of(arabic), color = Palette.InkSoft)
            }
        } else if (list.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(Str.sentEmpty.of(arabic), color = Palette.InkSoft)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items((0 until list.length()).map { list.getJSONObject(it) }) { p ->
                    CardBox {
                        Text(p.str("title"), fontWeight = FontWeight.SemiBold)
                        Text(
                            listOf(p.str("kind"), p.str("delivered_at").take(10), p.str("note"))
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 11.sp, color = Palette.InkSoft
                        )
                        val path = p.str("file_path").ifBlank { p.str("wav_path") }
                        if (path.isNotBlank()) {
                            AudioPlayButton(path = path, arabic = arabic, label = Str.listen.of(arabic)) {
                                state.api.sign(path, token = state.token, ttl = 300)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { editing = p }) {
                                Text(Str.edit.of(arabic), fontSize = 13.sp)
                            }
                            if (path.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        runCatching {
                                            val url = withContext(Dispatchers.IO) {
                                                state.api.sign(path, token = state.token, ttl = 300)
                                            }
                                            Downloads.start(
                                                ctx, url,
                                                p.str("title") + "." + path.substringAfterLast('.'),
                                                p.str("title")
                                            )
                                        }.onFailure { error = state.messageOf(it) }
                                    }
                                }) { Text(Str.saveFile.of(arabic), fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseEditPage(state: AdminState, arabic: Boolean, row: JSONObject, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember(row) { mutableStateOf(row.str("title")) }
    var note by remember(row) { mutableStateOf(row.str("note")) }
    var audio by remember(row) { mutableStateOf<Uri?>(null) }
    var cover by remember(row) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val filePath = row.str("file_path")
    val coverPath = row.str("cover_path")

    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) audio = it }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) cover = it }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.edit.of(arabic), onBack = { if (!busy) onClose() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Field(Str.trackName.of(arabic), title, { title = it })
            Field(Str.purchaseNote.of(arabic), note, { note = it })
            Spacer(Modifier.height(8.dp))
            if (filePath.isNotBlank()) {
                SecondaryButton(
                    if (audio != null) Str.ok.of(arabic) else Str.replaceAudio.of(arabic),
                    enabled = !busy
                ) { pickAudio.launch("audio/*") }
            } else {
                Text(Str.purchaseAudioFromBeat.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }
            if (coverPath.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    if (cover != null) Str.ok.of(arabic) else Str.replaceCover.of(arabic),
                    enabled = !busy
                ) { pickCover.launch("image/*") }
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = Palette.Red, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(Str.save.of(arabic), enabled = !busy && title.isNotBlank(), busy = busy) {
                busy = true
                error = null
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            state.updatePurchase(
                                row.str("id"), title.trim(), note.trim(), filePath, coverPath, audio, cover
                            )
                        }
                        onClose()
                    }.onFailure { error = state.messageOf(it) }
                    busy = false
                }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(Str.cancel.of(arabic), enabled = !busy) { onClose() }
        }
    }
}
