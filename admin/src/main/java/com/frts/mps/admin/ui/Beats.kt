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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.Downloads
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.AudioPlayButton
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.PickerDialog
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

@Composable
fun AdminBeatsScreen(state: AdminState, arabic: Boolean, onSell: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<JSONObject?>(null) }
    var creating by remember { mutableStateOf(false) }

    // The editor is a page of its own: save or cancel both come back here, and
    // the list is still in memory behind it.
    if (editing != null || creating) {
        BeatDialog(state, arabic, editing) { editing = null; creating = false }
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.beatsAdmin.of(arabic), action = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    scope.launch { runCatching { withContext(Dispatchers.IO) { state.reloadBeats() } } }
                }) { Icon(Icons.Filled.Refresh, null) }
                IconButton(onClick = onSell) { Icon(Icons.Filled.ShoppingCart, null) }
                IconButton(onClick = { creating = true }) { Icon(Icons.Filled.Add, null) }
            }
        })
        val list = state.beats
        if (list.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(Str.empty.of(arabic), color = Palette.InkSoft)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items((0 until list.length()).map { list.getJSONObject(it) }) { b ->
                    CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(b.str("title"), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    buildList {
                                        if (b.optInt("bpm") > 0) add("${b.optInt("bpm")} BPM")
                                        if (b.str("music_key").isNotBlank()) add(b.str("music_key"))
                                    }.joinToString(" · "),
                                    fontSize = 12.sp, color = Palette.InkSoft
                                )
                                if (b.optBoolean("sold")) Text(Str.sold.of(arabic), color = Palette.Red, fontSize = 12.sp)
                            }
                            SecondaryButton(Str.edit.of(arabic)) { editing = b }
                        }
                        val sample = b.str("sample_path")
                        val full = b.str("wav_path")
                        if (sample.isNotBlank()) {
                            AudioPlayButton(path = sample, arabic = arabic, label = Str.sampleFile.of(arabic)) {
                                state.api.sign(sample, token = state.token, ttl = 300)
                            }
                        }
                        if (full.isNotBlank()) {
                            AudioPlayButton(path = full, arabic = arabic, label = Str.wavFile.of(arabic)) {
                                state.api.sign(full, token = state.token, ttl = 300)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (full.isNotBlank()) {
                                SecondaryButton(Str.downloadWav.of(arabic)) {
                                    scope.launch {
                                        runCatching {
                                            val url = withContext(Dispatchers.IO) {
                                                state.api.sign(full, token = state.token, ttl = 300)
                                            }
                                            Downloads.start(
                                                ctx, url,
                                                b.str("title") + "." + full.substringAfterLast('.'),
                                                b.str("title")
                                            )
                                        }
                                    }
                                }
                            }
                            if (b.str("stems_path").isNotBlank()) {
                                SecondaryButton(Str.downloadStems.of(arabic)) {
                                    scope.launch {
                                        runCatching {
                                            val path = b.str("stems_path")
                                            val url = withContext(Dispatchers.IO) {
                                                state.api.sign(path, token = state.token, ttl = 300)
                                            }
                                            Downloads.start(
                                                ctx, url,
                                                b.str("title") + "-stems." + path.substringAfterLast('.'),
                                                b.str("title")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            if (b.optBoolean("sold")) Str.markAvailable.of(arabic) else Str.markSold.of(arabic)
                        ) {
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        state.setBeatSold(b.str("id"), !b.optBoolean("sold"))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun BeatDialog(state: AdminState, arabic: Boolean, existing: JSONObject?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(existing?.str("title") ?: "") }
    var bpm by remember { mutableStateOf(existing?.optInt("bpm")?.takeIf { it > 0 }?.toString() ?: "") }
    var key by remember { mutableStateOf(existing?.str("music_key") ?: "") }
    var genre by remember { mutableStateOf(existing?.str("genre") ?: "") }
    var sample by remember { mutableStateOf<Uri?>(null) }
    var wav by remember { mutableStateOf<Uri?>(null) }
    var stems by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickingGenre by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    val pickSample = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) sample = it }
    val pickWav = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) wav = it }
    val pickStems = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) stems = it }

    fun sha256Of(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun stage(uri: Uri, name: String): File {
        val f = File(ctx.cacheDir, name)
        ctx.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return f
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            if (existing == null) Str.addBeat.of(arabic) else Str.edit.of(arabic),
            onBack = { if (!busy) onClose() }
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Field(Str.beatTitle.of(arabic), title, { title = it })
                Field(Str.bpm.of(arabic), bpm, { bpm = it }, numeric = true)
                Field(Str.musicKey.of(arabic), key, { key = it })
                Label(Str.genre.of(arabic))
                SecondaryButton(genre.ifBlank { Str.chooseGenre.of(arabic) }) { pickingGenre = true }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(if (sample == null) Str.sampleFile.of(arabic) else Str.ok.of(arabic)) { pickSample.launch("audio/*") }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(if (wav == null) Str.wavFile.of(arabic) else Str.ok.of(arabic)) { pickWav.launch("audio/*") }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(if (stems == null) Str.stemsFile.of(arabic) else Str.ok.of(arabic)) { pickStems.launch("*/*") }
                if (existing != null && existing.optBoolean("sold") && wav != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(Str.soldReplaceNote.of(arabic), color = Palette.Red, fontSize = 12.sp)
                }
                if (error != null) Text(error!!, color = Palette.Red, fontSize = 12.sp)
                if (existing != null) {
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(Str.deleteBeat.of(arabic), enabled = !busy) { confirmingDelete = true }
                }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(Str.save.of(arabic), enabled = !busy && title.isNotBlank(), busy = busy) {
                busy = true
                error = null
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val beat = JSONObject()
                            if (existing != null) beat.put("id", existing.str("id"))
                            beat.put("title", title)
                            if (bpm.isNotBlank()) beat.put("bpm", bpm)
                            beat.put("music_key", key)
                            beat.put("genre", genre)
                            val res = state.api.rpc(
                                "frts_admin_beat_save",
                                JSONObject().put("p_token", state.token).put("p_beat", beat)
                            )
                            val id = res.str("id")
                            if (sample != null) {
                                val f = stage(sample!!, "sample-$id")
                                state.api.uploadFile("frts-beats", "$id/sample.mp3", f, "audio/mpeg", token = state.token)
                                f.delete()
                                beat.put("sample_path", "frts-beats/$id/sample.mp3")
                            }
                            if (wav != null) {
                                // A replacement overwrites the object the row already
                                // points at: no second copy, and every download of it
                                // serves the new bytes. A new beat gets a path of its own.
                                val existingPath = existing?.str("wav_path").orEmpty()
                                val within = if (existingPath.startsWith("frts-beats/")) existingPath.removePrefix("frts-beats/") else ""
                                val ext = within.substringAfterLast('.', "wav").ifBlank { "wav" }
                                val target = within.ifBlank { "$id/full.$ext" }
                                val mime = when (ext.lowercase()) {
                                    "mp3" -> "audio/mpeg"
                                    "m4a" -> "audio/mp4"
                                    "flac" -> "audio/flac"
                                    else -> "audio/wav"
                                }
                                val f = stage(wav!!, "wav-$id")
                                state.api.uploadFile("frts-beats", target, f, mime, token = state.token)
                                beat.put("audio_sha256", sha256Of(f))
                                f.delete()
                                beat.put("wav_path", "frts-beats/$target")
                            }
                            if (stems != null) {
                                val f = stage(stems!!, "stems-$id.zip")
                                state.api.uploadFile("frts-beats", "$id/stems.zip", f, "application/zip", token = state.token)
                                f.delete()
                                beat.put("stems_path", "frts-beats/$id/stems.zip")
                            }
                            if (sample != null || wav != null || stems != null) {
                                state.api.rpc(
                                    "frts_admin_beat_save",
                                    JSONObject().put("p_token", state.token).put("p_beat", beat)
                                )
                            }
                            state.reloadBeats()
                        }
                        onClose()
                    } catch (e: Throwable) {
                        error = state.messageOf(e)
                    }
                    busy = false
                }
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(Str.cancel.of(arabic), enabled = !busy) { onClose() }
        }
    }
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

    if (confirmingDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmingDelete = false },
            title = { Text(Str.deleteBeat.of(arabic)) },
            text = { Text(Str.deleteBeatHint.of(arabic)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    confirmingDelete = false
                    busy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                state.deleteBeat(
                                    existing.str("id"),
                                    listOf(
                                        existing.str("sample_path"),
                                        existing.str("wav_path"),
                                        existing.str("stems_path")
                                    )
                                )
                            }
                            onClose()
                        }.onFailure { error = state.messageOf(it) }
                        busy = false
                    }
                }) { Text(Str.deleteBeat.of(arabic)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDelete = false }) { Text(Str.cancel.of(arabic)) }
            }
        )
    }
}
