package com.frts.mps.admin.ui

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
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.str
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.EmptyState
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.PickerDialog
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Hand a beat to one client: pick the client, pick the beat, mark it bought.
 * The client's own «مشترياتي» then has the full WAV and the stems, and the
 * server lets that client download them. Nothing unlocks before this.
 */
@Composable
fun AdminSellBeatScreen(state: AdminState, arabic: Boolean, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var client by remember { mutableStateOf<JSONObject?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { state.refreshAll() } }
    }

    fun send(beat: JSONObject) {
        val c = client ?: return
        busy = true
        error = null
        done = null
        scope.launch {
            runCatching {
                val res = withContext(Dispatchers.IO) {
                    state.sellBeat(c.str("device_id"), beat.str("id"))
                }
                // the files go into the conversation with that client
                val wav = res.str("wav_path")
                val stems = res.str("stems_path")
                val title = res.str("title")
                withContext(Dispatchers.IO) {
                    if (wav.isNotBlank()) {
                        state.sendMessage(c.str("device_id"), "$title — ${Str.wavFile.of(arabic)}",
                            JSONObject().put("path", wav)
                                .put("name", title + ".wav")
                                .put("mime", "audio/wav"))
                    }
                    if (stems.isNotBlank()) {
                        state.sendMessage(c.str("device_id"), "$title — ${Str.stemsFile.of(arabic)}",
                            JSONObject().put("path", stems)
                                .put("name", title + "-stems.zip")
                                .put("mime", "application/zip"))
                    }
                }
                done = title
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.sellBeat.of(arabic), onBack = onBack)

        val chosen = client
        if (chosen == null) {
            Text(
                Str.pickClientFirst.of(arabic),
                fontSize = 13.sp,
                color = Palette.InkSoft,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            val clients = state.clients
            if (clients.length() == 0) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(Str.noClients.of(arabic), Str.pickClientFirst.of(arabic))
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items((0 until clients.length()).map { clients.getJSONObject(it) }) { c ->
                        CardBox {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        c.str("name").ifBlank { c.str("phone") }.ifBlank { c.str("key") },
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        "${Str.clientOrders.of(arabic)}: ${c.optInt("orders")} · " +
                                            "${Str.purchasesTab.of(arabic)}: ${c.optInt("purchases")}",
                                        fontSize = 11.sp, color = Palette.InkSoft
                                    )
                                }
                                TextButton(onClick = { client = c }) { Text(Str.choose.of(arabic)) }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(Str.client.of(arabic), fontSize = 11.sp, color = Palette.InkSoft)
                            Text(
                                chosen.str("name").ifBlank { chosen.str("phone") }.ifBlank { chosen.str("key") },
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        TextButton(onClick = { client = null }) { Text(Str.change.of(arabic)) }
                    }
                }
                if (done != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${Str.beatDelivered.of(arabic)}: $done",
                        color = Palette.GreenDeep,
                        fontSize = 13.sp
                    )
                }
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, color = Palette.Red, fontSize = 13.sp)
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SecondaryButton(Str.uploadBeatForClient.of(arabic), enabled = !busy) { uploading = true }
                Spacer(Modifier.height(6.dp))
                Text(Str.orPickFromLibrary.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }
            val beats = state.beats
            if (beats.length() == 0) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(Str.empty.of(arabic))
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items((0 until beats.length()).map { beats.getJSONObject(it) }) { b ->
                        val wav = b.str("wav_path")
                        val stems = b.str("stems_path")
                        CardBox {
                            Text(b.str("title"), style = MaterialTheme.typography.titleMedium)
                            val bits = buildList {
                                if (b.optInt("bpm") > 0) add("${b.optInt("bpm")} BPM")
                                if (b.str("music_key").isNotBlank()) add(b.str("music_key"))
                            }.joinToString(" · ")
                            if (bits.isNotBlank()) Text(bits, fontSize = 12.sp, color = Palette.InkSoft)
                            Text(
                                buildList {
                                    add(if (wav.isNotBlank()) Str.wavFile.of(arabic) else "—")
                                    add(if (stems.isNotBlank()) Str.stemsFile.of(arabic) else "—")
                                }.joinToString(" · "),
                                fontSize = 11.sp,
                                color = Palette.InkSoft
                            )
                            if (b.optBoolean("sold")) {
                                Text(Str.sold.of(arabic), fontSize = 12.sp, color = Palette.Red)
                            }
                            Spacer(Modifier.height(8.dp))
                            PrimaryButton(
                                text = Str.markBoughtAndSend.of(arabic),
                                enabled = !busy,
                                busy = busy
                            ) { send(b) }
                        }
                    }
                }
            }
        }
    }

    val target = client
    if (uploading && target != null) {
        UploadBeatDialog(state, arabic, onClose = { uploading = false }) { title, bpm, key, genre, sample, wav, stems ->
            uploading = false
            busy = true
            error = null
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        state.uploadAndSellBeat(target.str("device_id"), title, bpm, key, genre, sample, wav, stems)
                    }
                    done = title
                }.onFailure { error = state.messageOf(it) }
                busy = false
            }
        }
    }
}

/** A beat that only exists on his phone: name it, attach the files, hand it over. */
@Composable
private fun UploadBeatDialog(
    state: AdminState,
    arabic: Boolean,
    onClose: () -> Unit,
    onConfirm: (String, String, String, String, Uri?, Uri?, Uri?) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var bpm by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var sample by remember { mutableStateOf<Uri?>(null) }
    var wav by remember { mutableStateOf<Uri?>(null) }
    var stems by remember { mutableStateOf<Uri?>(null) }
    var pickingGenre by remember { mutableStateOf(false) }

    val pickSample = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { sample = it }
    val pickWav = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { wav = it }
    val pickStems = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { stems = it }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(Str.uploadBeatForClient.of(arabic), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field(Str.beatTitle.of(arabic), title, { title = it })
                Field(Str.bpm.of(arabic), bpm, { bpm = it }, numeric = true)
                Field(Str.musicKey.of(arabic), key, { key = it })
                Label(Str.genre.of(arabic))
                SecondaryButton(genre.ifBlank { Str.chooseGenre.of(arabic) }) { pickingGenre = true }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(if (sample == null) Str.sampleFile.of(arabic) else Str.ok.of(arabic)) {
                    pickSample.launch("audio/*")
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(if (wav == null) Str.wavFile.of(arabic) else Str.ok.of(arabic)) {
                    pickWav.launch("audio/*")
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(if (stems == null) Str.stemsFile.of(arabic) else Str.ok.of(arabic)) {
                    pickStems.launch("*/*")
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title.trim(), bpm, key, genre, sample, wav, stems) }
            ) { Text(Str.uploadAndSell.of(arabic)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(Str.cancel.of(arabic)) } }
    )

    if (pickingGenre) {
        val options = (0 until state.genres.length()).map { state.genres.getJSONObject(it).str("name") }
        PickerDialog(
            title = Str.genre.of(arabic),
            options = options,
            selected = genre.ifBlank { null },
            arabic = arabic,
            onPick = {
                if (it != null) genre = it
                pickingGenre = false
            },
            onClose = { pickingGenre = false }
        )
    }
}
