package com.frts.mps.client.ui

import com.frts.mps.core.data.str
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.core.ui.localStamp
import com.frts.mps.core.ui.deliveryDate
import com.frts.mps.core.ui.speedWords
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.StatusChip
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.Value
import com.frts.mps.core.ui.money
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.data.SaveImage
import com.frts.mps.client.PromoCard
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private fun kindLabel(kind: String, arabic: Boolean): String = when (kind) {
    "mix" -> Str.mixTitle.of(arabic)
    "package" -> Str.packageTitle.of(arabic)
    "track" -> Str.serviceTracks.of(arabic)
    "beat" -> Str.buyBeatTitle.of(arabic)
    else -> Str.customTitle.of(arabic)
}

@Composable
fun MyOrdersScreen(state: AppState, arabic: Boolean, onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val scope = rememberCoroutineScope()
    // The studio's decision arrives on the live channel; the pull is the fallback.
    val live = remember {
        com.frts.mps.core.data.Realtime(
            state.api.realtimeBase(), state.api.anonKey(), "frts:device:${state.deviceKey}"
        ) {
            scope.launch { runCatching { state.refresh() } }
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
            if (!live.connected || tick % 4 == 0) runCatching { state.refresh() }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(Str.myOrders.of(arabic), action = {
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, null) }
        })
        val list = state.orders
        if (list.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.frts.mps.core.ui.EmptyState(
                    Str.empty.of(arabic), Str.serviceTracksDesc.of(arabic)
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items((0 until list.length()).map { list.getJSONObject(it) }) { o ->
                    OrderRow(o, arabic) { onOpen(o.str("id")) }
                }
            }
        }
    }
}

@Composable
private fun OrderRow(o: JSONObject, arabic: Boolean, onClick: () -> Unit) {
    CardBox(Modifier.clickable { onClick() }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kindLabel(o.str("kind"), arabic), style = MaterialTheme.typography.titleMedium)
                val tracks = o.optJSONArray("tracks") ?: JSONArray()
                val beat = o.optJSONObject("beat")
                val custom = o.optJSONObject("custom")
                val line = when {
                    tracks.length() > 0 -> tracks.getJSONObject(0).str("track_name") +
                        if (tracks.length() > 1) "  +${tracks.length() - 1}" else ""
                    beat != null -> beat.str("title")
                    custom != null -> custom.str("name")
                    else -> ""
                }
                Text(line, style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft)
                Text(o.str("created_at").take(10), fontSize = 12.sp, color = Palette.InkSoft)
                if (o.optBoolean("is_album")) {
                    Text(Str.albumBadge.of(arabic), fontSize = 11.sp, color = Palette.Blue)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusChip(o.str("status"), arabic)
                Spacer(Modifier.height(6.dp))
                Text(money(o.optInt("total"), arabic), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun OrderDetailScreen(state: AppState, arabic: Boolean, orderId: String, onBack: () -> Unit) {
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var cardNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val uri = LocalUriHandler.current

    LaunchedEffect(orderId) {
        runCatching { state.order(orderId) }
            .onSuccess { detail = it }
            .onFailure { error = state.messageOf(it) }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.orderDetails.of(arabic), onBack = onBack)
        val d = detail
        if (d == null) {
            if (error != null) com.frts.mps.core.ui.CenteredBox(false, error, arabic = arabic, onRetry = { })
            else com.frts.mps.core.ui.CenteredBox(true, null, arabic = arabic)
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(kindLabel(d.str("kind"), arabic), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                StatusChip(d.str("status"), arabic)
            }
            Spacer(Modifier.height(6.dp))
            Text("${Str.sentAt.of(arabic)}: ${d.str("created_at").take(16).replace('T', ' ')}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft)
            if (d.optBoolean("is_album")) {
                val ad = d.str("album_date")
                Text(
                    Str.albumBadge.of(arabic) + if (ad.isNotBlank()) " · ${Str.albumDate.of(arabic)}: $ad" else "",
                    fontSize = 12.sp, color = Palette.Blue
                )
            }
            val timing = d.str("timing_note")
            if (timing.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                CardBox {
                    Label(Str.timingLabel.of(arabic))
                    Text(timing)
                }
            }
            if (d.str("reject_reason").isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                CardBox {
                    Label(Str.rejectionReason.of(arabic))
                    Text(d.str("reject_reason"), color = Palette.Red)
                }
            }

            val tracks = d.optJSONArray("tracks") ?: JSONArray()
            for (i in 0 until tracks.length()) {
                val t = tracks.getJSONObject(i)
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.str("track_name"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(t.str("status"), arabic)
                    }
                    Text(t.str("artist_name"), color = Palette.InkSoft)
                    Spacer(Modifier.height(8.dp))
                    val plats = t.optJSONArray("platforms")
                    val platText = if (plats == null) "" else (0 until plats.length()).joinToString(", ") { plats.getString(it) }
                    RowItem(Str.platforms.of(arabic), value = platText)
                    RowItem(
                        Str.releaseDate.of(arabic),
                        value = t.str("due_date").ifBlank { Str.dateAfterAcceptance.of(arabic) }
                    )
                    RowItem(Str.genre.of(arabic), value = t.str("genre"))
                    // What he paid for, in words, and the day it lands on.
                    RowItem(
                        Str.speedLine.of(arabic),
                        value = listOf(
                            speedWords(t.str("speed"), arabic),
                            deliveryDate(t.str("speed"), d.str("decided_at"), t.str("release_date").ifBlank { t.str("due_date") })
                        ).filter { it.isNotBlank() }.joinToString(" · ")
                    )
                    if (t.optBoolean("explicit")) RowItem("Explicit", value = "✔")
                    RowItem(Str.total.of(arabic), value = money(t.optInt("price"), arabic))
                    if (t.optInt("discount_amount") > 0) {
                        RowItem(
                            "${Str.discount.of(arabic)} (${t.optInt("discount_pct")}%)",
                            value = "-" + money(t.optInt("discount_amount"), arabic),
                            valueColor = Palette.GreenDeep
                        )
                    }
                    val code = t.str("spotify_confirm_code")
                    if (code.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Label(Str.spotifyCode.of(arabic))
                        Text(
                            code,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                        val exp = t.str("spotify_confirm_expires_at")
                        if (exp.isNotBlank()) {
                            Text(
                                "${Str.codeExpires.of(arabic)}: ${localStamp(exp)}",
                                fontSize = 12.sp,
                                color = Palette.InkSoft
                            )
                        }
                        Text(Str.codeWhere.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    }
                    if (t.str("isrc").isNotBlank()) RowItem("ISRC", value = t.str("isrc"))
                    if (t.str("upc").isNotBlank()) RowItem("UPC", value = t.str("upc"))

                    val links = t.optJSONObject("store_links")
                    Spacer(Modifier.height(8.dp))
                    if (links != null && links.length() > 0) {
                        Label(Str.storeLinks.of(arabic))
                        for (key in links.keys()) {
                            val url = links.optString(key)
                            if (url.isNotBlank()) {
                                Text(
                                    key,
                                    color = Palette.Blue,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { runCatching { uri.openUri(url) } }
                                        .padding(vertical = 6.dp)
                                )
                            }
                        }
                        if (t.str("live_at").isNotBlank()) {
                            Text("${Str.stReleased.of(arabic)}: ${t.str("live_at").take(16).replace('T', ' ')}",
                                fontSize = 12.sp, color = Palette.InkSoft)
                        }
                    } else {
                        Text(Str.notReleasedYet.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    }

                    val st = t.str("status")
                    if (st == "approved" || st == "released") {
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            if (st == "released") Str.promoPost.of(arabic) else Str.promoPre.of(arabic)
                        ) {
                            cardNote = null
                            scope.launch {
                                runCatching {
                                    val stores = mutableListOf<String>()
                                    if (links != null) for (k in links.keys()) stores.add(k)
                                    val coverUrl = t.str("cover_path").takeIf { it.isNotBlank() }?.let {
                                        withContext(Dispatchers.IO) {
                                            state.api.sign(it, deviceKey = state.deviceKey)
                                        }
                                    }
                                    val cover = coverUrl?.let { withContext(Dispatchers.IO) { PromoCard.fetch(it) } }
                                    val bmp = withContext(Dispatchers.IO) {
                                        PromoCard.appContext = ctx
                                        PromoCard.render(
                                            cover,
                                            t.str("track_name"),
                                            t.str("artist_name"),
                                            t.str("due_date"),
                                            stores,
                                            st == "released",
                                            arabic
                                        )
                                    }
                                    val name = (t.str("track_name").ifBlank { "frts" }) +
                                        if (st == "released") "-release.png" else "-coming.png"
                                    withContext(Dispatchers.IO) { SaveImage.save(ctx, bmp, name) }
                                    cardNote = Str.cardSaved.of(arabic)
                                }.onFailure { cardNote = state.messageOf(it) }
                            }
                        }
                        if (cardNote != null) {
                            Text(cardNote!!, fontSize = 12.sp, color = Palette.GreenDeep)
                        }
                    }
                }
            }

            val beat = d.optJSONObject("beat")
            if (beat != null) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Text(beat.str("title"), style = MaterialTheme.typography.titleMedium)
                    RowItem(Str.bpm.of(arabic), value = beat.optInt("bpm").toString())
                    RowItem(Str.musicKey.of(arabic), value = beat.str("music_key"))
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
                    if (d.optInt("total") > 0) {
                        RowItem(Str.mixPrice.of(arabic), value = money(d.optInt("total"), arabic))
                    } else {
                        Text(Str.mixPriceAfterReview.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    }
                }
            }

            val pkg = d.optJSONArray("package") ?: JSONArray()
            if (pkg.length() > 0) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    Label(Str.packageTitle.of(arabic))
                    for (i in 0 until pkg.length()) {
                        val key = pkg.getJSONObject(i).str("key")
                        val name = when (key) {
                            "beat" -> Str.pkgBeat.of(arabic)
                            "recording" -> Str.pkgRecording.of(arabic)
                            "mix" -> Str.pkgMix.of(arabic)
                            "poster" -> Str.pkgPoster.of(arabic)
                            else -> Str.pkgPlatform.of(arabic)
                        }
                        RowItem(name)
                    }
                    val pr = d.optJSONObject("package_request")
                    if (pr != null) {
                        RowItem(Str.yourName.of(arabic), value = pr.str("name"))
                        RowItem(Str.whatsapp.of(arabic), value = pr.str("whatsapp"))
                    }
                    RowItem(Str.packageTotal.of(arabic), value = money(d.optInt("total"), arabic))
                }
            }

            val custom = d.optJSONObject("custom")
            if (custom != null) {
                Spacer(Modifier.height(12.dp))
                CardBox {
                    RowItem(Str.yourName.of(arabic), value = custom.str("name"))
                    RowItem(Str.whatsapp.of(arabic), value = custom.str("whatsapp"))
                    RowItem(Str.customPrice.of(arabic), value = money(d.optInt("total"), arabic))
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(money(d.optInt("total"), arabic), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
        }
    }
}
