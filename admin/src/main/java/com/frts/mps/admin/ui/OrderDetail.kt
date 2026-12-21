package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminFiles
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.Names
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.i18n.rightsRoleLabel
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.PickerDialog
import com.frts.mps.core.i18n.Languages
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.localStamp
import com.frts.mps.core.ui.speedWords
import com.frts.mps.core.ui.deliveryDate
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.StatusChip
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Composable
fun AdminOrderDetail(
    state: AdminState,
    arabic: Boolean,
    orderId: String,
    // Set only when a caller already holds the order, so the screen can be drawn
    // without a round trip. The app itself always leaves it null.
    preload: JSONObject? = null,
    // Opens the Spotify code section already pointed at a track's artist link.
    onRequestCode: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf(preload) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var rejectOpen by remember { mutableStateOf(false) }
    var approveOpen by remember { mutableStateOf(false) }
    var messageOpen by remember { mutableStateOf(false) }
    // The track being edited opens its own page, like every other edit.
    var editingTrack by remember { mutableStateOf<JSONObject?>(null) }

    // The client's channel key, kept where every action in this screen can reach it.
    var clientKey by remember { mutableStateOf("") }

    suspend fun reload() {
        runCatching { withContext(Dispatchers.IO) { state.order(orderId) } }
            .onSuccess {
                detail = it
                clientKey = it.optJSONObject("device")?.optString("key_full").orEmpty()
            }
            .onFailure { error = state.messageOf(it) }
    }

    LaunchedEffect(orderId) { if (preload == null) reload() }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.orderDetails.of(arabic), onBack = onBack)
        val d = detail
        if (d == null) {
            com.frts.mps.core.ui.CenteredBox(true, error, arabic = arabic, onRetry = { })
            return@Column
        }
        val editing = editingTrack
        if (editing != null) {
            TrackEditPage(state, arabic, d.str("id"), editing, d.str("decided_at"), d.str("status"), onRequestCode) {
                editingTrack = null
                scope.launch { reload() }
            }
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(kindLabel(d.str("kind"), arabic), style = MaterialTheme.typography.titleLarge)
                    Text(d.str("created_at").take(16).replace('T', ' '), fontSize = 12.sp, color = Palette.InkSoft)
                }
                StatusChip(d.str("status"), arabic)
            }

            val device = d.optJSONObject("device")
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.client.of(arabic))
                RowItem(Str.phone.of(arabic), value = device?.str("phone")?.ifBlank { "-" } ?: "-")
                RowItem(Str.device.of(arabic), value = device?.str("key") ?: "-")
                if (d.str("decided_by").isNotBlank()) {
                    RowItem(Str.client.of(arabic), value = d.str("decided_by"))
                }
                if (d.str("reject_reason").isNotBlank()) {
                    RowItem(Str.rejectionReason.of(arabic), value = d.str("reject_reason"), valueColor = Palette.Red)
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.messageClient.of(arabic)) { messageOpen = true }
            }

            Spacer(Modifier.height(12.dp))
            if (d.optBoolean("is_album")) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    RowItem(
                        Str.albumBadge.of(arabic),
                        value = jtext(d, "album_date").ifBlank { "-" }
                    )
                    Text(Str.albumDateHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
            }

            CardBox {
                Label(Str.timingLabel.of(arabic))
                Text(Str.timingHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                if (d.str("status") == "pending_review") {
                    Text(Str.timingRequired.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                } else {
                    var timing by remember(d.str("timing_note")) { mutableStateOf(d.str("timing_note")) }
                    Field(
                        Str.timingLabel.of(arabic), timing, { timing = it },
                        hint = Str.timingFieldHint.of(arabic), singleLine = false
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(Str.timingSave.of(arabic), enabled = timing.isNotBlank()) {
                        scope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) { state.setTiming(orderId, timing) }
                                withContext(Dispatchers.IO) { tellClientOrder(state.api, clientKey) }
                            }
                                .onSuccess { note = Str.timingSaved.of(arabic); reload() }
                                .onFailure { error = state.messageOf(it) }
                        }
                    }
                }
            }



            if (d.str("transfer_path").isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.transferShot.of(arabic))
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(Str.transferShot.of(arabic)) {
                        scope.launch {
                            runCatching {
                                val url = withContext(Dispatchers.IO) {
                                    state.api.sign(d.str("transfer_path"), token = state.token)
                                }
                                AdminFiles.openUrl(ctx, url)
                            }.onFailure { error = state.messageOf(it) }
                        }
                    }
                }
            }

            val tracks = d.optJSONArray("tracks") ?: JSONArray()
            for (i in 0 until tracks.length()) {
                val t = tracks.getJSONObject(i)
                Spacer(Modifier.height(12.dp))
                TrackEditor(state, arabic, t, d.str("decided_at"), onRequestCode,
                    onEdit = { editingTrack = it }) { reload() }
            }

            val beat = d.optJSONObject("beat")
            if (beat != null) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.buyBeatTitle.of(arabic))
                    Text(beat.str("title"), style = MaterialTheme.typography.titleMedium)
                    RowItem(Str.bpm.of(arabic), value = beat.optInt("bpm").toString())
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(Str.downloadAudio.of(arabic)) {
                        scope.launch {
                            runCatching {
                                val path = beat.str("wav_path")
                                if (path.isNotBlank()) {
                                    val f = withContext(Dispatchers.IO) {
                                        val tmp = File(ctx.cacheDir, "beat.wav")
                                        AdminFiles.download(state.api, state.token!!, path, tmp)
                                        tmp
                                    }
                                    withContext(Dispatchers.IO) {
                                        AdminFiles.saveToDownloads(ctx, f, "${beat.str("title")}.wav")
                                    }
                                    note = Str.savedTo.of(arabic)
                                }
                            }.onFailure { error = state.messageOf(it) }
                        }
                    }
                }
            }

            val custom = d.optJSONObject("custom")
            if (custom != null) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.customTitle.of(arabic))
                    RowItem(Str.yourName.of(arabic), value = custom.str("name"))
                    RowItem(Str.whatsapp.of(arabic), value = custom.str("whatsapp"))
                }
            }

            val pkg = d.optJSONArray("package") ?: JSONArray()
            if (pkg.length() > 0) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.packageTitle.of(arabic))
                    for (i in 0 until pkg.length()) {
                        val line = pkg.getJSONObject(i)
                        val key = line.str("key")
                        val name = when (key) {
                            "beat" -> Str.pkgBeat.of(arabic)
                            "recording" -> Str.pkgRecording.of(arabic)
                            "mix" -> Str.pkgMix.of(arabic)
                            "poster" -> Str.pkgPoster.of(arabic)
                            else -> Str.pkgPlatform.of(arabic)
                        }
                        RowItem(name, value = money(line.optInt("price"), arabic))
                    }
                    val pr = d.optJSONObject("package_request")
                    if (pr != null) {
                        RowItem(Str.yourName.of(arabic), value = pr.str("name"))
                        RowItem(Str.whatsapp.of(arabic), value = pr.str("whatsapp"))
                    }
                }
            }

            val service = d.optJSONObject("service")
            if (service != null) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.mixTitle.of(arabic))
                    RowItem(Str.yourName.of(arabic), value = service.str("name"))
                    RowItem(Str.whatsapp.of(arabic), value = service.str("whatsapp"))
                    RowItem(Str.mixHowMany.of(arabic), value = service.optInt("song_count").toString())
                    val serviceNote = service.str("notes")
                    if (serviceNote.isNotBlank()) RowItem(Str.mixNotes.of(arabic), value = serviceNote)
                    Spacer(Modifier.height(10.dp))
                    // The price follows the review, so the studio sets it here and
                    // the client sees the number on his order.
                    var priceText by remember(d.str("id"), d.optInt("total")) {
                        mutableStateOf(if (d.optInt("total") > 0) d.optInt("total").toString() else "")
                    }
                    var priceBusy by remember(d.str("id")) { mutableStateOf(false) }
                    Field(Str.mixPrice.of(arabic), priceText, { priceText = it.filter { c -> c.isDigit() } }, numeric = true)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        Str.save.of(arabic),
                        enabled = priceText.isNotBlank() && !priceBusy
                    ) {
                        priceBusy = true
                        error = null
                        scope.launch {
                            runCatching {
                                state.setServicePrice(d.str("id"), priceText.trim().toInt())
                                note = Str.savedTo.of(arabic)
                            }.onFailure { error = state.messageOf(it) }
                            priceBusy = false
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(money(d.optInt("total"), arabic), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

            if (d.str("status") == "pending_review") {
                Spacer(Modifier.height(16.dp))
                PrimaryButton(Str.approve.of(arabic)) { approveOpen = true }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.reject.of(arabic)) { rejectOpen = true }
            }

            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error!!, color = Palette.Red)
            }
            if (note != null) {
                Spacer(Modifier.height(10.dp))
                Text(note!!, color = Palette.GreenDeep)
            }

            val messages = d.optJSONArray("messages") ?: JSONArray()
            if (messages.length() > 0) {
                Spacer(Modifier.height(16.dp))
                CardBox {
                    Label(Str.messages.of(arabic))
                    for (i in 0 until messages.length()) {
                        val m = messages.getJSONObject(i)
                        RowItem(m.str("body"), detail = m.str("created_at").take(16).replace('T', ' '))
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (rejectOpen) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectOpen = false },
            title = { Text(Str.reject.of(arabic)) },
            text = {
                Column {
                    Field(Str.rejectionReason.of(arabic), reason, { reason = it },
                        hint = Str.rejectReasonHint.of(arabic), singleLine = false)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    rejectOpen = false
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.decide(orderId, false, reason.ifBlank { null }) }
                            withContext(Dispatchers.IO) { tellClientOrder(state.api, clientKey) }
                        }
                            .onSuccess { note = Str.rejectedNow.of(arabic); reload() }
                            .onFailure { error = state.messageOf(it) }
                    }
                }) { Text(Str.reject.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { rejectOpen = false }) { Text(Str.cancel.of(arabic)) } }
        )
    }

    if (approveOpen) {
        var timing by remember { mutableStateOf(detail?.str("timing_note") ?: "") }
        // Opening the calendar is state, not a click callback, so every tap opens
        // it. The window is the client's: sooner is fine, later is refused.
        var pickerOpen by remember { mutableStateOf(false) }
        val paidBy = run {
            val tr = detail?.optJSONArray("tracks")
            val f0 = if (tr != null && tr.length() > 0) tr.getJSONObject(0) else null
            deliveryDate(
                f0?.str("speed") ?: "",
                detail?.str("decided_at") ?: detail?.str("created_at") ?: "",
                (f0?.str("release_date") ?: "").ifBlank { f0?.str("due_date") ?: "" }
            )
        }
        if (pickerOpen) {
            val base = runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(timing.take(10))
            }.getOrNull()
            val cal = java.util.Calendar.getInstance().apply { if (base != null) time = base }
            val dlg = android.app.DatePickerDialog(
                ctx, { _, y, m, dd ->
                    timing = String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, dd)
                    pickerOpen = false
                },
                cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)
            )
            val today0 = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            }
            dlg.datePicker.minDate = today0.timeInMillis
            val cap = runCatching {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(paidBy)
            }.getOrNull()
            if (cap != null) dlg.datePicker.maxDate = cap.time
            dlg.setOnDismissListener { pickerOpen = false }
            dlg.show()
        }
        AlertDialog(
            onDismissRequest = { approveOpen = false },
            title = { Text(Str.approve.of(arabic)) },
            text = {
                Column {
                    Label(Str.timingLabel.of(arabic))
                    // The delivery date is picked on a calendar, not typed: the
                    // client is promised exactly this day.
                    SecondaryButton(if (timing.isBlank()) Str.pickDate.of(arabic) else timing) { pickerOpen = true }
                    if (timing.isBlank()) {
                        Text(Str.pickDate.of(arabic), fontSize = 12.sp, color = Palette.Red)
                    }
                    // The clock starts now, so show what the client will be promised.
                    val tracks = detail?.optJSONArray("tracks")
                    if (tracks != null && tracks.length() > 0) {
                        val first = tracks.getJSONObject(0)
                        val speed = first.str("speed")
                        val days = when (speed) {
                            "speed_asap", "speed_24h" -> 2
                            "speed_3d" -> 3
                            "speed_4d" -> 4
                            "speed_5d" -> 5
                            else -> 0
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (days > 0) {
                                "${Str.deliveryWillBe.of(arabic)}: " +
                                    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                                        .format(java.util.Date(System.currentTimeMillis() + days * 86_400_000L))
                            } else {
                                "${Str.deliveryWillBe.of(arabic)}: " + first.str("due_date")
                            },
                            fontSize = 13.sp,
                            color = Palette.GreenDeep
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = timing.isNotBlank() && (paidBy.isBlank() || timing <= paidBy), onClick = {
                    approveOpen = false
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.decide(orderId, true, null, timing) }
                            withContext(Dispatchers.IO) { tellClientOrder(state.api, clientKey) }
                        }
                            .onSuccess { note = Str.approvedNow.of(arabic); reload() }
                            .onFailure { error = state.messageOf(it) }
                    }
                }) { Text(Str.approve.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { approveOpen = false }) { Text(Str.cancel.of(arabic)) } }
        )
    }

    if (messageOpen) {
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { messageOpen = false },
            title = { Text(Str.messageClient.of(arabic)) },
            text = { Field(Str.messages.of(arabic), body, { body = it }, singleLine = false) },
            confirmButton = {
                TextButton(enabled = body.isNotBlank(), onClick = {
                    messageOpen = false
                    scope.launch {
                        runCatching {
                            val deviceId = detail?.optJSONObject("device")?.str("id") ?: ""
                            withContext(Dispatchers.IO) { state.message(deviceId, body, orderId) }
                        }.onSuccess { note = Str.messageSent.of(arabic); reload() }
                            .onFailure { error = state.messageOf(it) }
                    }
                }) { Text(Str.send.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { messageOpen = false }) { Text(Str.cancel.of(arabic)) } }
        )
    }
}

@Composable
private fun TrackEditPage(
    state: AdminState,
    arabic: Boolean,
    orderId: String,
    t: JSONObject,
    decidedAt: String = "",
    orderStatus: String = "",
    onRequestCode: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var trackName by remember { mutableStateOf(t.str("track_name")) }
    var artistName by remember { mutableStateOf(t.str("artist_name")) }
    var explicit by remember { mutableStateOf(t.optBoolean("explicit")) }
    var genre by remember { mutableStateOf(t.str("genre")) }
    var spotify by remember { mutableStateOf(t.str("spotify_url")) }
    var apple by remember { mutableStateOf(t.str("apple_url")) }
    var hasProfile by remember { mutableStateOf(t.optBoolean("has_profile")) }
    var releaseDate by remember { mutableStateOf(t.str("release_date")) }
    var language by remember { mutableStateOf(t.str("language")) }
    var secondaryGenre by remember { mutableStateOf(t.str("secondary_genre")) }
    var instrumental by remember { mutableStateOf(t.optBoolean("instrumental")) }
    var versionType by remember { mutableStateOf(t.str("version_type").ifBlank { "standard" }) }
    var versionNote by remember { mutableStateOf(t.str("version_note")) }
    var featured by remember { mutableStateOf(t.str("featured_artist")) }
    var songwriter by remember { mutableStateOf(t.str("songwriter").ifBlank { "original" }) }
    var dueDate by remember { mutableStateOf(t.str("due_date").take(10)) }
    var priceText by remember {
        mutableStateOf(if (t.has("price") && !t.isNull("price")) t.optInt("price").toString() else "")
    }
    val platforms = remember {
        val arr = t.optJSONArray("platforms") ?: JSONArray()
        mutableListOf<String>().also { l -> for (i in 0 until arr.length()) l.add(arr.getString(i)) }
    }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
    TopBar(Str.edit.of(arabic), onBack = onClose)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
    CardBox {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${Str.trackNo.of(arabic)} ${t.optInt("position")}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            StatusChip(t.str("status"), arabic)
        }
        if (t.optBoolean("edited")) {
            Text(Str.edited.of(arabic), fontSize = 11.sp, color = Palette.Blue)
        }
        if (jtext(t, "status") != "pending_review") {
            Spacer(Modifier.height(6.dp))
            UploadRecord(t, arabic)
        }
        RowItem(Str.releaseDate.of(arabic), value = t.str("release_date"))
        val paidDate = deliveryDate(t.str("speed"), decidedAt, t.str("release_date").ifBlank { t.str("due_date") })
        RowItem(
            Str.speedLine.of(arabic),
            value = listOf(speedWords(t.str("speed"), arabic), paidDate).filter { it.isNotBlank() }.joinToString(" · ")
        )
        RowItem(Str.total.of(arabic), value = money(t.optInt("price"), arabic))
        // What the client declared for this track: the credit holder and role,
        // and the featured artist's own profile answers.
        if (t.str("songwriter_name").isNotBlank() || t.str("songwriter_role").isNotBlank()) {
            // Whatever was stored, in its own words; an unknown role is shown as
            // it is rather than guessed into "composer".
            val role = t.str("songwriter_role").let { if (it.isBlank()) "" else rightsRoleLabel(it, arabic) }
            val who = t.str("songwriter_name").trim()
            RowItem(
                Str.songCredit.of(arabic),
                value = when {
                    who.isNotBlank() -> listOf(who, role).filter { it.isNotBlank() }.joinToString(" · ")
                    // The role is known and the person behind it is not: say so,
                    // so nobody approves a track believing the writer is recorded.
                    role.isNotBlank() -> "$role — ${Str.notRecorded.of(arabic)}"
                    else -> ""
                }
            )
        }
        // What the client declared for the artist: both profile links, and the
        // rights holders with their roles, exactly as he entered them.
        if (t.str("spotify_url").isNotBlank()) {
            RowItem(Str.artistLink.of(arabic), value = t.str("spotify_url"))
        }
        val accepted = listOf("approved", "in_review", "platforms_approved", "released", "delivered").contains(orderStatus)
        if (t.str("spotify_url").isNotBlank()) {
            val st0 = t.str("spotify_control_state")
            val words = when (st0) {
                "requested" -> Str.spotRequested.of(arabic)
                "held" -> Str.spotHeld.of(arabic)
                "code_placed" -> Str.spotCodePlaced.of(arabic)
                "confirmed" -> Str.spotConfirmed.of(arabic)
                "failed" -> Str.spotStateFailed.of(arabic)
                else -> Str.spotIdle.of(arabic)
            }
            if (t.optBoolean("has_profile") || t.str("spotify_url").isNotBlank()) {
                RowItem(Str.hasProfileRow.of(arabic), value = t.str("spotify_url"))
            }
            val when0 = if (st0.isBlank()) "" else localStamp(t.str("spotify_control_at"))
            RowItem(Str.spotPage.of(arabic), value = listOf(words, when0).filter { it.isNotBlank() }.joinToString(" · "))
            if (t.str("spotify_confirm_error").isNotBlank()) {
                Text(t.str("spotify_confirm_error"), fontSize = 12.sp, color = Palette.Red)
            }
            // An accepted order does not upload until the artist confirmation is
            // done, and the card says which of the two it is waiting on.
            // The whole chain, as states it walks through by itself.
            val at = listOf("requested", "held", "code_placed", "confirmed").indexOf(st0)
            val chain = listOf(
                Triple(Str.chainCode.of(arabic), t.str("spotify_confirm_code").isNotBlank(), 0),
                Triple(Str.chainClaim.of(arabic), at >= 0, 1),
                Triple(Str.chainHeld.of(arabic), at >= 1, 2),
                Triple(Str.chainPlaced.of(arabic), at >= 2, 3),
                Triple(Str.chainConfirmed.of(arabic), at >= 3, 4),
                Triple(Str.chainUploaded.of(arabic), t.str("status") == "released" || t.str("live_at").isNotBlank(), 5)
            )
            val nowAt = chain.indexOfFirst { !it.second }
            Spacer(Modifier.height(8.dp))
            Label(Str.chainTitle.of(arabic))
            chain.forEachIndexed { i, (words, done, _) ->
                val now = i == nowAt
                val colour = when {
                    done -> Palette.GreenDeep
                    now -> Palette.Ink
                    else -> Palette.InkSoft
                }
                Text(
                    (if (done) "✓ " else if (now) "● " else "○ ") + words + (if (now) "  " + Str.chainNow.of(arabic) else ""),
                    fontSize = 13.sp,
                    color = colour,
                    fontWeight = if (now) FontWeight.Bold else FontWeight.Normal
                )
            }
            if (accepted) {
                if (st0 == "confirmed") {
                    Text(
                        listOf(Str.uploadGoes.of(arabic), deliveryDate(t.str("speed"), decidedAt, t.str("release_date").ifBlank { t.str("due_date") }))
                            .filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 12.sp, color = Palette.GreenDeep
                    )
                } else {
                    Text(Str.uploadWaits.of(arabic), fontSize = 12.sp, color = Palette.Amber)
                }
            }
            if (st0 != "confirmed" && st0 != "not_applicable") {
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    if (t.str("spotify_confirm_pressed_at").isNotBlank()) Str.confirmSent.of(arabic)
                    else Str.spotOverride.of(arabic)
                ) {
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { state.confirmArtist(t.str("id")) } }
                            .onSuccess { onClose() }
                            .onFailure { error = state.messageOf(it) }
                    }
                }
            }
        } else {
            RowItem(Str.spotPage.of(arabic), value = Str.spotNoLink.of(arabic))
            if (accepted) Text(Str.nothingToConfirm.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
        }
        if (t.str("spotify_confirm_code").isNotBlank()) {
            RowItem(Str.spotifyCode.of(arabic), value = t.str("spotify_confirm_code"))
            val exp = t.str("spotify_confirm_expires_at")
            if (exp.isNotBlank()) RowItem(Str.codeExpires.of(arabic), value = localStamp(exp))
        } else if (t.str("spotify_url").isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            SecondaryButton(Str.codeRequest.of(arabic)) { onRequestCode(t.str("spotify_url")) }
        }
        if (t.str("apple_url").isNotBlank()) {
            RowItem(Str.appleLink.of(arabic), value = t.str("apple_url"))
        }
        val rights = t.optJSONArray("writers")
        if (rights != null && rights.length() > 0) {
            val line = (0 until rights.length()).joinToString(" · ") { k ->
                val w = rights.optJSONObject(k) ?: JSONObject()
                val nm = w.str("name").trim()
                val rl = if (w.str("role").isBlank()) "" else rightsRoleLabel(w.str("role"), arabic)
                when {
                    nm.isNotBlank() -> listOf(nm, rl).filter { it.isNotBlank() }.joinToString(" — ")
                    rl.isNotBlank() -> "$rl — ${Str.notRecorded.of(arabic)}"
                    else -> ""
                }
            }
            RowItem(Str.rightsTitle.of(arabic), value = line)
        }
        if (t.str("featured_artist").isNotBlank()) {
            val extra = if (t.optBoolean("featured_has_profile")) {
                listOf(t.str("featured_spotify_url"), t.str("featured_apple_url"))
                    .filter { it.isNotBlank() }.joinToString(" · ")
            } else {
                Str.needProfile.of(arabic)
            }
            RowItem(Str.featuredArtist.of(arabic), value = t.str("featured_artist"), detail = extra)
        }

        Spacer(Modifier.height(10.dp))
        Text(Str.adminEditsHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
        val titleIssue = if (trackName.isBlank()) null else Names.title(trackName)
        val artistIssue = if (artistName.isBlank()) null else Names.artist(artistName)
        Field(
            Str.trackName.of(arabic), trackName, { trackName = it },
            error = titleIssue?.let { Names.message(it, arabic) }
        )
        Field(
            Str.artistName.of(arabic), artistName, { artistName = it },
            error = artistIssue?.let { Names.message(it, arabic) }
        )
        Field(Str.releaseDate.of(arabic), releaseDate, { releaseDate = it })
        com.frts.mps.core.ui.PickerField(Str.genre.of(arabic), genre, Str.chooseGenre.of(arabic)) { picker = "genre" }
        com.frts.mps.core.ui.PickerField(Str.secondaryGenre.of(arabic), secondaryGenre, Str.none.of(arabic)) { picker = "genre2" }
        com.frts.mps.core.ui.PickerField(Str.audioLanguage.of(arabic), language, Str.choose.of(arabic)) { picker = "language" }
        Field(Str.featuredArtist.of(arabic), featured, { featured = it })
        Field(Str.versionNote.of(arabic), versionNote, { versionNote = it })

        Spacer(Modifier.height(8.dp))
        Row {
            Chip(Str.explicitNo.of(arabic), !explicit) { explicit = false }
            Chip(Str.explicitYes.of(arabic), explicit) { explicit = true }
        }
        Row {
            Chip(Str.withLyrics.of(arabic), !instrumental) { instrumental = false }
            Chip(Str.instrumentalOnly.of(arabic), instrumental) { instrumental = true }
        }
        Row {
            Chip(Str.versionStandard.of(arabic), versionType == "standard") { versionType = "standard" }
            Chip(Str.versionRadio.of(arabic), versionType == "radio") { versionType = "radio" }
            Chip(Str.versionOther.of(arabic), versionType == "other") { versionType = "other" }
        }
        Row {
            Chip(Str.songwriterOriginal.of(arabic), songwriter == "original") { songwriter = "original" }
            Chip(Str.songwriterCover.of(arabic), songwriter == "cover") { songwriter = "cover" }
        }
        Row {
            Chip(Str.haveProfile.of(arabic), hasProfile) { hasProfile = true }
            Chip(Str.needProfile.of(arabic), !hasProfile) { hasProfile = false }
        }
        if (hasProfile) {
            Field(Str.spotifyLink.of(arabic), spotify, { spotify = it })
            Field(Str.appleLink.of(arabic), apple, { apple = it })
        }

        Field(Str.deliveryDateWord.of(arabic), dueDate, { dueDate = it })
        Field(Str.total.of(arabic), priceText, { priceText = it.filter { c -> c.isDigit() } }, numeric = true)
        Spacer(Modifier.height(8.dp))
        Label(Str.platforms.of(arabic))
        Column(Modifier.padding(top = 6.dp)) {
            (0 until state.platforms.length()).map { state.platforms.getJSONObject(it) }.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { pj ->
                        val name = pj.str("name")
                        Chip(name, platforms.contains(name)) {
                            if (platforms.contains(name)) platforms.remove(name) else platforms.add(name)
                        }
                    }
                }
            }
            Text(Str.metaNote.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
        }

        Spacer(Modifier.height(10.dp))
        PrimaryButton(
            Str.save.of(arabic),
            enabled = trackName.isNotBlank() && artistName.isNotBlank() &&
                titleIssue == null && artistIssue == null,
            busy = busy
        ) {
            busy = true
            error = null
            scope.launch {
                runCatching {
                    val patch = JSONObject()
                        .put("track_name", trackName)
                        .put("artist_name", artistName)
                        .put("explicit", explicit)
                        .put("genre", genre)
                        .put("platforms", JSONArray(platforms.toList()))
                        .put("has_profile", hasProfile)
                        .put("spotify_url", spotify)
                        .put("apple_url", apple)
                        .put("release_date", releaseDate)
                        .put("language", language)
                        .put("secondary_genre", secondaryGenre)
                        .put("instrumental", instrumental)
                        .put("version_type", versionType)
                        .put("version_note", versionNote)
                        .put("featured_artist", featured)
                        .put("songwriter", songwriter)
                    withContext(Dispatchers.IO) { state.editItem(t.str("id"), patch) }
                    withContext(Dispatchers.IO) {
                        state.updateTrackOrder(orderId, t.str("id"), dueDate.ifBlank { null }, priceText.toIntOrNull())
                    }
                    onClose()
                }.onSuccess { note = Str.ok.of(arabic) }
                    .onFailure { error = state.messageOf(it) }
                busy = false
            }
        }

        Spacer(Modifier.height(8.dp))
        SecondaryButton(Str.downloadAudio.of(arabic)) {
            scope.launch {
                busy = true
                error = null
                runCatching {
                    val path = t.str("audio_path")
                    val name = (t.str("track_name").ifBlank { "track" }) + ".wav"
                    val file = File(ctx.cacheDir, "dl-${t.str("id")}.wav")
                    withContext(Dispatchers.IO) {
                        AdminFiles.downloadTrack(state.api, state.token!!, path, t.optInt("audio_parts", 1), file)
                        AdminFiles.saveToDownloads(ctx, file, name)
                    }
                    file.delete()
                }.onSuccess { note = Str.savedTo.of(arabic) }
                    .onFailure { error = state.messageOf(it) }
                busy = false
            }
        }
        Spacer(Modifier.height(8.dp))
        SecondaryButton(Str.downloadCover.of(arabic)) {
            scope.launch {
                runCatching {
                    val path = t.str("cover_path")
                    if (path.isNotBlank()) {
                        val file = File(ctx.cacheDir, "cover-${t.str("id")}.jpg")
                        withContext(Dispatchers.IO) {
                            AdminFiles.download(state.api, state.token!!, path, file)
                            AdminFiles.saveToDownloads(ctx, file, "${t.str("track_name")}-cover.jpg")
                        }
                        file.delete()
                        note = Str.savedTo.of(arabic)
                    }
                }.onFailure { error = state.messageOf(it) }
            }
        }

        if (note != null) Text(note!!, color = Palette.GreenDeep, fontSize = 12.sp)
        if (error != null) Text(error!!, color = Palette.Red, fontSize = 12.sp)
    }
    Spacer(Modifier.height(8.dp))
    SecondaryButton(Str.cancel.of(arabic)) { onClose() }
    }
    }

    val options = (0 until state.genres.length()).map { state.genres.getJSONObject(it).str("name") }
    when (picker) {
        "genre" -> PickerDialog(Str.genre.of(arabic), options, genre, arabic, false,
            { genre = it ?: "" }, { picker = null })
        "genre2" -> PickerDialog(Str.secondaryGenre.of(arabic), options, secondaryGenre, arabic, true,
            { secondaryGenre = it ?: "" }, { picker = null })
        "language" -> PickerDialog(Str.audioLanguage.of(arabic), Languages.all, language, arabic, false,
            { language = it ?: "" }, { picker = null })
    }
}


/** Whether this track can still change: the platforms are the boundary, not the acceptance. */
private fun trackEditable(t: JSONObject): Boolean {
    if (t.str("upload_state").ifBlank { "queued" } == "uploaded") return false
    return listOf("in_review", "platforms_approved", "released").none { it == t.str("status") }
}

@Composable
private fun TrackEditor(
    state: AdminState,
    arabic: Boolean,
    t: JSONObject,
    decidedAt: String = "",
    onRequestCode: (String) -> Unit = {},
    onEdit: (JSONObject) -> Unit = {},
    onSaved: suspend () -> Unit
) {
    val open = trackEditable(t)
    CardBox {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${Str.trackNo.of(arabic)} ${t.optInt("position")}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            StatusChip(t.str("status"), arabic)
        }
        RowItem(Str.trackName.of(arabic), value = t.str("track_name"))
        RowItem(Str.artistName.of(arabic), value = t.str("artist_name"))
        RowItem(Str.releaseDate.of(arabic), value = t.str("release_date"))
        RowItem(
            Str.speedLine.of(arabic),
            value = listOf(
                speedWords(t.str("speed"), arabic),
                deliveryDate(t.str("speed"), decidedAt, t.str("release_date").ifBlank { t.str("due_date") })
            ).filter { it.isNotBlank() }.joinToString(" · ")
        )
        RowItem(Str.total.of(arabic), value = money(t.optInt("price"), arabic))
        Spacer(Modifier.height(8.dp))
        Text(
            if (open) Str.openForEdit.of(arabic) else Str.lockedUploaded.of(arabic),
            fontSize = 12.sp,
            color = if (open) Palette.GreenDeep else Palette.InkSoft
        )
        if (open) {
            Spacer(Modifier.height(8.dp))
            SecondaryButton(Str.edit.of(arabic)) { onEdit(t) }
        }
    }
}

/** Tell that client's phone the order changed, so its status is there without a pull. */
private fun tellClientOrder(api: com.frts.mps.core.data.Api, key: String) {
    if (key.isBlank()) return
    com.frts.mps.core.data.RealtimePush.broadcast(
        api.realtimeBase(), api.anonKey(), "frts:device:$key", "order"
    )
}
