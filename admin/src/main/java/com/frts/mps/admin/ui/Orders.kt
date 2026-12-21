package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.StatusChip
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.money
import org.json.JSONArray
import org.json.JSONObject

fun kindLabel(kind: String, arabic: Boolean): String = when (kind) {
    "track" -> Str.tracks.of(arabic)
    "beat" -> Str.beatsOrders.of(arabic)
    "mix" -> Str.mixTitle.of(arabic)
    "package" -> Str.packageTitle.of(arabic)
    else -> Str.customOrders.of(arabic)
}

@Composable
fun AdminOrdersScreen(state: AdminState, arabic: Boolean, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf<String?>(null) }
    val live = remember {
        com.frts.mps.core.data.Realtime(
            state.api.realtimeBase(), state.api.anonKey(), "frts:admin"
        ) {
            scope.launch { runCatching { withContext(Dispatchers.IO) { state.refreshOrders() } } }
        }
    }
    DisposableEffect(Unit) {
        live.start()
        onDispose { live.stop() }
    }
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            kotlinx.coroutines.delay(15000)
            tick++
            if (!live.connected || tick % 4 == 0) runCatching { withContext(Dispatchers.IO) { state.refreshOrders() } }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(Str.orders.of(arabic))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Chip(Str.all.of(arabic), filter == null) { filter = null }
            Chip(Str.tracks.of(arabic), filter == "track") { filter = "track" }
            Chip(Str.beatsOrders.of(arabic), filter == "beat") { filter = "beat" }
            Chip(Str.customOrders.of(arabic), filter == "custom") { filter = "custom" }
        }
        val all = state.orders
        val list = (0 until all.length()).map { all.getJSONObject(it) }
            .filter { filter == null || it.str("kind") == filter }
        if (list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(Str.empty.of(arabic), color = Palette.InkSoft)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list) { o -> OrderCard(o, arabic) { onOpen(o.str("id")) } }
            }
        }
    }
}

@Composable
private fun OrderCard(o: JSONObject, arabic: Boolean, onClick: () -> Unit) {
    CardBox(Modifier.clickable { onClick() }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kindLabel(o.str("kind"), arabic), style = MaterialTheme.typography.titleMedium)
                // Who it is, in that order: name, then number, then the key.
                val who = o.str("name").ifBlank { o.str("phone") }.ifBlank { o.str("device_key") }
                Text(who, fontSize = 12.sp, color = Palette.InkSoft)
                val tracks = o.optJSONArray("tracks") ?: JSONArray()
                when {
                    tracks.length() > 0 -> {
                        val names = (0 until minOf(tracks.length(), 2)).map { tracks.getJSONObject(it).str("track_name") }
                        Text(names.joinToString(" · "), fontSize = 13.sp)
                    }
                    // A beat, a custom beat, mix and master or a package: the
                    // row shows what the client asked for, never raw data.
                    o.optJSONObject("beat") != null -> {
                        val b = o.optJSONObject("beat")!!
                        Text(b.str("title"), fontSize = 13.sp)
                    }
                    o.optJSONObject("custom") != null -> {
                        val c = o.optJSONObject("custom")!!
                        Text(c.str("name") + " · " + c.str("whatsapp"), fontSize = 13.sp)
                    }
                    o.optJSONObject("service") != null -> {
                        val sr = o.optJSONObject("service")!!
                        Text(sr.str("name") + " · " + sr.str("whatsapp"), fontSize = 13.sp)
                    }
                    (o.optJSONArray("package")?.length() ?: 0) > 0 -> {
                        Text("${o.optJSONArray("package")!!.length()} " + Str.servicesCount.of(arabic), fontSize = 13.sp)
                    }
                    else -> {}
                }
                Text(o.str("created_at").take(16).replace('T', ' '), fontSize = 11.sp, color = Palette.InkSoft)
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusChip(o.str("status"), arabic)
                Spacer(Modifier.height(6.dp))
                Text(money(o.optInt("total"), arabic), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
