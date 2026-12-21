package com.frts.mps.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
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

/**
 * Mix and master is a service request, exactly like the custom beat request: he
 * fills the form and sends it, and the studio contacts him and takes the files.
 * Nothing is uploaded here and nothing is charged on a guess.
 */
@Composable
fun MixScreen(state: AppState, arabic: Boolean, onBack: () -> Unit, onSent: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var songs by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { state.loadProfile() }
        if (name.isBlank()) name = state.profileName
        if (whatsapp.isBlank()) whatsapp = state.profilePhone
    }

    val count = songs.trim().toIntOrNull() ?: 0
    val ready = name.isNotBlank() && whatsapp.isNotBlank() && count > 0 && !busy

    fun send() {
        if (!ready) return
        busy = true
        error = null
        scope.launch {
            runCatching {
                val items = JSONArray().put(
                    JSONObject()
                        .put("name", name.trim())
                        .put("whatsapp", whatsapp.trim())
                        .put("song_count", count)
                )
                withContext(Dispatchers.IO) {
                    state.createOrder("mix", items, null, note = notes.trim().ifBlank { null })
                }
                sent = true
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.mixTitle.of(arabic), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CardBox {
                Text(Str.mixRequestDesc.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Field(Str.yourName.of(arabic), name, { name = it })
                Spacer(Modifier.height(8.dp))
                Field(Str.whatsapp.of(arabic), whatsapp, { whatsapp = it }, numeric = true)
                Spacer(Modifier.height(8.dp))
                Field(Str.mixHowMany.of(arabic), songs, { songs = it.filter { c -> c.isDigit() } }, numeric = true)
                Text(Str.mixHowManyHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.mixNotes.of(arabic))
                Spacer(Modifier.height(6.dp))
                Field(Str.mixNotes.of(arabic), notes, { notes = it }, singleLine = false)
                Text(Str.mixNotesHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.mixPrice.of(arabic))
                val each = state.price("mix_master_song")
                if (each > 0) {
                    // Price per song times how many, then the total on its own line.
                    Text(
                        "${com.frts.mps.core.ui.money(each, arabic)} ${Str.mixPerSong.of(arabic)}" +
                            (if (count > 0) " × $count" else ""),
                        fontSize = 13.sp
                    )
                    if (count > 0) {
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth()) {
                            Text(Str.packageTotal.of(arabic), fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text(
                                com.frts.mps.core.ui.money(each * count, arabic),
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                } else {
                    Text(Str.mixPriceAfterReview.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
                }
            }

            Spacer(Modifier.height(16.dp))
            if (sent) {
                Text(Str.mixSent.of(arabic), color = Palette.GreenDeep, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.ok.of(arabic)) { onSent() }
            } else {
                PrimaryButton(
                    text = if (busy) Str.sending.of(arabic) else Str.mixSend.of(arabic),
                    enabled = ready,
                    busy = busy
                ) { send() }
            }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = Palette.Red, fontSize = 13.sp)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
