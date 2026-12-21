package com.frts.mps.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.PriceDisplay
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** البيت and الميكس والماستر ride in every package; he cannot take them out. */
private val PKG_FIXED = setOf("beat", "mix")

/** The five things a package can carry, in the order he named them. */
private val PACKAGE_SERVICES = listOf(
    "beat" to "pkg_beat",
    "recording" to "pkg_recording",
    "mix" to "pkg_mix",
    "poster" to "pkg_poster",
    "platform" to "pkg_platform"
)

@Composable
private fun serviceName(key: String, arabic: Boolean): String = when (key) {
    "beat" -> Str.pkgBeat.of(arabic)
    "recording" -> Str.pkgRecording.of(arabic)
    "mix" -> Str.pkgMix.of(arabic)
    "poster" -> Str.pkgPoster.of(arabic)
    else -> Str.pkgPlatform.of(arabic)
}

/**
 * A package: البيت and الميكس والماستر are always in it, and he adds at least one
 * more from the rest. The total grows as he ticks. The price of each line is
 * never shown, only the total, and sending it goes through the same order flow
 * with the same acknowledgement.
 */
@Composable
fun PackageScreen(state: AppState, arabic: Boolean, onBack: () -> Unit, onSent: () -> Unit) {
    val scope = rememberCoroutineScope()
    val picked = remember { mutableStateOf(PKG_FIXED) }
    var notes by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }

    val total = PACKAGE_SERVICES.filter { picked.value.contains(it.first) }
        .sumOf { state.price(it.second) }
    val extras = picked.value.count { it !in PKG_FIXED }
    val ready = extras >= 1 && name.isNotBlank() && whatsapp.isNotBlank() && !busy

    LaunchedEffect(Unit) {
        runCatching { state.loadProfile() }
        if (name.isBlank()) name = state.profileName
        if (whatsapp.isBlank()) whatsapp = state.profilePhone
    }

    fun toggle(key: String) {
        if (key in PKG_FIXED) return
        picked.value = if (picked.value.contains(key)) picked.value - key else picked.value + key
    }

    fun send() {
        if (!ready) return
        busy = true
        error = null
        scope.launch {
            runCatching {
                val services = JSONArray()
                for (key in picked.value) services.put(key)
                val items = JSONObject()
                    .put("services", services)
                    .put("name", name.trim())
                    .put("whatsapp", whatsapp.trim())
                withContext(Dispatchers.IO) {
                    state.createOrder("package", JSONArray().put(items), null, note = notes.trim().ifBlank { null })
                }
                sent = true
            }.onFailure { error = state.messageOf(it) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.packageTitle.of(arabic), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CardBox {
                Text(Str.packageDesc.of(arabic), fontSize = 13.sp, color = Palette.InkSoft)
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.packageTitle.of(arabic))
                for ((key, _) in PACKAGE_SERVICES) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = picked.value.contains(key) || key in PKG_FIXED,
                            onCheckedChange = { if (key !in PKG_FIXED) toggle(key) },
                            enabled = key !in PKG_FIXED && !busy && !sent
                        )
                        Text(serviceName(key, arabic), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Text(
                    if (extras < 1) Str.packageNeedTwo.of(arabic) else Str.packageHint.of(arabic),
                    fontSize = 12.sp,
                    color = if (extras < 1) Palette.Red else Palette.InkSoft
                )
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Field(Str.yourName.of(arabic), name, { name = it })
                Spacer(Modifier.height(8.dp))
                Field(Str.whatsapp.of(arabic), whatsapp, { whatsapp = it }, numeric = true)
            }
            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.mixNotes.of(arabic))
                Spacer(Modifier.height(6.dp))
                Field(Str.mixNotes.of(arabic), notes, { notes = it }, singleLine = false)
            }
            if (!PriceDisplay.hidden) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.packageTotal.of(arabic))
                    Text(
                        money(total, arabic),
                        style = MaterialTheme.typography.headlineSmall
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            if (sent) {
                Text(Str.packageSent.of(arabic), color = Palette.GreenDeep, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.ok.of(arabic)) { onSent() }
            } else {
                PrimaryButton(
                    text = if (busy) Str.sending.of(arabic) else Str.packageSend.of(arabic),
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
