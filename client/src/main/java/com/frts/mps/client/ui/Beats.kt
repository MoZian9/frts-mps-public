package com.frts.mps.client.ui

import com.frts.mps.core.data.str
import android.app.Activity
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.money
import com.frts.mps.core.ui.PriceDisplay
import com.frts.mps.core.ui.priceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

@Composable
fun BeatsScreen(state: AppState, arabic: Boolean, onSettings: () -> Unit) {
    var playing by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var buyBeat by remember { mutableStateOf<JSONObject?>(null) }
    var custom by remember { mutableStateOf(false) }
    var seg by remember { mutableStateOf(0) }
    val activity = LocalContext.current as? Activity
    val scope = rememberCoroutineScope()

    // The whole app is screen-protected from its main activity, so nothing here
    // adds or clears the flag. Beats are streamed from a short-lived link and
    // never written to the device.

    fun stop() {
        runCatching { player?.stop(); player?.release() }
        player = null
        playing = null
    }

    fun playItem(id: String, samplePath: String) {
        stop()
        val display = activity?.display
        if (display != null && display.displayId != android.view.Display.DEFAULT_DISPLAY) {
            return
        }
        val path = samplePath
        if (path.isBlank()) return
        scope.launch {
            runCatching {
                val url = withContext(Dispatchers.IO) { state.api.sign(path, deviceKey = state.deviceKey, ttl = 120) }
                val mp = MediaPlayer()
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    mp.setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setAllowedCapturePolicy(android.media.AudioAttributes.ALLOW_CAPTURE_BY_NONE)
                            .build()
                    )
                }
                // setDataSource(url) + prepare() pull bytes over the network, so
                // they must not run on the main thread.
                withContext(Dispatchers.IO) {
                    mp.setDataSource(url)
                    mp.prepare()
                }
                mp.start()
                mp.setOnCompletionListener { stop() }
                player = mp
                playing = id
            }
        }
    }

    DisposableEffect(Unit) { onDispose { stop() } }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.beatsTab.of(arabic), action = {
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, null) }
        })
        LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface),
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    listOf(Str.beatsTab.of(arabic) to 0, Str.mixesTab.of(arabic) to 1).forEach { (label, idx) ->
                        val on = seg == idx
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (on) Palette.Green else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { seg = idx; stop() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                fontWeight = FontWeight.SemiBold,
                                color = if (on) androidx.compose.ui.graphics.Color.White else Palette.InkSoft
                            )
                        }
                    }
                }
            }
            if (seg == 0) item {
                CardBox {
                    Text(Str.serviceCustom.of(arabic), style = MaterialTheme.typography.titleMedium)
                    Text(Str.customPrice.of(arabic) + ": " + money(state.price("custom_beat"), arabic),
                        color = Palette.InkSoft, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(Str.customTitle.of(arabic)) { custom = true }
                }
            }
            if (seg == 1) {
                val mx = state.mixes
                item {
                    Text(Str.libraryNote.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                }
                if (mx.length() == 0) {
                    item { Text(Str.noMixes.of(arabic), color = Palette.InkSoft) }
                }
                items((0 until mx.length()).map { mx.getJSONObject(it) }) { mix ->
                    CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(mix.str("title"), style = MaterialTheme.typography.titleMedium)
                                Text(Str.mixedMastered.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                                if (mix.str("note").isNotBlank()) {
                                    Text(mix.str("note"), fontSize = 12.sp, color = Palette.InkSoft)
                                }
                            }
                            IconButton(onClick = {
                                if (playing == mix.str("id")) stop() else playItem(mix.str("id"), mix.str("audio_path"))
                            }) {
                                Icon(
                                    if (playing == mix.str("id")) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = Palette.Green
                                )
                            }
                        }
                    }
                }
            }
            val list = state.beats
            if (seg == 0 && list.length() == 0) {
                item { Text(Str.empty.of(arabic), color = Palette.InkSoft) }
            }
            if (seg == 0) items((0 until list.length()).map { list.getJSONObject(it) }) { beat ->
                val sold = beat.optBoolean("sold")
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                beat.str("title"),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (sold) Palette.InkSoft else MaterialTheme.colorScheme.onSurface
                            )
                            val bits = buildList {
                                if (beat.optInt("bpm") > 0) add("${beat.optInt("bpm")} BPM")
                                if (beat.str("music_key").isNotBlank()) add(beat.str("music_key"))
                                if (beat.str("genre").isNotBlank()) add(beat.str("genre"))
                            }
                            Text(bits.joinToString(" · "), fontSize = 12.sp, color = Palette.InkSoft)
                            val priceLine =
                                if (sold) Str.sold.of(arabic) else priceOf(beat.optInt("price"), arabic)
                            if (priceLine.isNotBlank()) {
                                Text(
                                    priceLine,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (sold) Palette.Red else Palette.GreenDeep
                                )
                            }
                        }
                        IconButton(onClick = { if (playing == beat.str("id")) stop() else playItem(beat.str("id"), beat.str("sample_path").ifBlank { beat.str("wav_path") }) }) {
                            Icon(
                                if (playing == beat.str("id")) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = Palette.Green
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (!sold) {
                        PrimaryButton(Str.buy.of(arabic)) { buyBeat = beat }
                    }
                }
            }
        }
    }

    val beat = buyBeat
    if (beat != null) {
        BuyBeatDialog(state, arabic, beat, onClose = { buyBeat = null })
    }
    if (custom) {
        CustomBeatDialog(state, arabic, onClose = { custom = false })
    }
}

@Composable
private fun BuyBeatDialog(state: AppState, arabic: Boolean, beat: JSONObject, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var shot by remember { mutableStateOf<Uri?>(null) }
    var shotName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            shot = uri
            runCatching {
                ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) shotName = c.getString(i).orEmpty()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(Str.buyBeatTitle.of(arabic), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(beat.str("title"), style = MaterialTheme.typography.titleMedium)
                val buyLine = priceOf(beat.optInt("price"), arabic)
                if (buyLine.isNotBlank()) {
                    Text(buyLine, fontWeight = FontWeight.SemiBold, color = Palette.GreenDeep)
                }
                Spacer(Modifier.height(10.dp))
                Text(Str.payByNotice.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                Spacer(Modifier.height(6.dp))
                Text(Str.replyHour.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                if (error != null) Text(error!!, color = Palette.Red)
                if (sent) Text(Str.replyHour.of(arabic), color = Palette.GreenDeep)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val items = org.json.JSONArray().put(
                                JSONObject().put("beat_id", beat.str("id"))
                            )
                            withContext(Dispatchers.IO) { state.createOrder("beat", items, null) }
                            sent = true
                            onClose()
                        } catch (e: Throwable) {
                            error = state.messageOf(e)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(Str.send.of(arabic)) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(Str.cancel.of(arabic)) } }
    )
}

@Composable
private fun CustomBeatDialog(state: AppState, arabic: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(Str.customTitle.of(arabic), fontWeight = FontWeight.Bold) },
        text = {
            Column {
                val customLine = if (PriceDisplay.hidden) ""
                                 else "${Str.customPrice.of(arabic)}: ${money(state.price("custom_beat"), arabic)}"
                if (customLine.isNotBlank()) {
                    Text(customLine, fontWeight = FontWeight.SemiBold)
                }
                Text(Str.customNoPay.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                Field(Str.yourName.of(arabic), name, { name = it })
                Field(Str.whatsapp.of(arabic), whatsapp, { whatsapp = it }, numeric = true)
                if (error != null) Text(error!!, color = Palette.Red)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank() && whatsapp.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val items = org.json.JSONArray().put(
                                JSONObject().put("name", name).put("whatsapp", whatsapp)
                            )
                            withContext(Dispatchers.IO) { state.createOrder("custom", items, null) }
                            onClose()
                        } catch (e: Throwable) {
                            error = state.messageOf(e)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(Str.send.of(arabic)) }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !busy) { Text(Str.cancel.of(arabic)) } }
    )
}
