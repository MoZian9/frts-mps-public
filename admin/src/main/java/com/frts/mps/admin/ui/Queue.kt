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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.EmptyState
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** A text field that is never the word "null" and never blank. */
internal fun jtext(o: JSONObject, key: String): String {
    val v = o.opt(key) ?: return ""
    if (v === JSONObject.NULL) return ""
    val s = v.toString().trim()
    return if (s.equals("null", ignoreCase = true)) "" else s
}

internal fun isWaiting(item: JSONObject): Boolean =
    jtext(item, "upload_state").let { it.isBlank() || it == "queued" || it == "failed" }

/**
 * The queue is a record, not a control panel. It shows what was approved and
 * what the uploader did with it. There is nothing here to press.
 */
@Composable
fun QueueScreen(state: AdminState, arabic: Boolean, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.queueWaiting.of(arabic), action = {
            IconButton(onClick = {
                scope.launch { runCatching { withContext(Dispatchers.IO) { state.refreshQueue() } } }
            }) { Icon(Icons.Filled.Refresh, null) }
        })
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(Str.queueHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
            Spacer(Modifier.height(4.dp))
            Text(Str.uploadStateReadOnly.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
        }
        val all = state.queue
        val waiting = ArrayList<JSONObject>()
        val done = ArrayList<JSONObject>()
        for (i in 0 until all.length()) {
            val item = all.getJSONObject(i)
            if (isWaiting(item)) waiting.add(item) else done.add(item)
        }
        if (waiting.isEmpty() && done.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Str.queueEmpty.of(arabic), Str.queueHint.of(arabic))
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (waiting.isNotEmpty()) {
                    item { SectionTitle(Str.queueWaiting.of(arabic), Palette.Amber) }
                    items(waiting) { item -> QueueCard(item, arabic, onOpen) }
                }
                if (done.isNotEmpty()) {
                    item { SectionTitle(Str.uploadSection.of(arabic), Palette.GreenDeep) }
                    items(done) { item -> QueueCard(item, arabic, onOpen) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = color)
}

@Composable
private fun QueueCard(item: JSONObject, arabic: Boolean, onOpen: (String) -> Unit) {
    CardBox {
        Text(jtext(item, "track_name"), style = MaterialTheme.typography.titleMedium)
        Text(jtext(item, "artist_name"), fontSize = 13.sp, color = Palette.InkSoft)
        val plats = item.optJSONArray("platforms")
        if (plats != null && plats.length() > 0) {
            Text(
                (0 until plats.length()).joinToString(", ") { plats.optString(it) },
                fontSize = 12.sp, color = Palette.InkSoft
            )
        }
        if (item.optBoolean("is_album")) {
            Text(
                "${Str.albumBadge.of(arabic)} ${item.optInt("album_position")}/${item.optInt("album_count")}",
                fontSize = 12.sp, color = Palette.Blue
            )
        }
        val timing = jtext(item, "timing_note")
        if (timing.isNotBlank()) {
            Text("${Str.timingLabel.of(arabic)}: $timing", fontSize = 12.sp)
        }
        val release = jtext(item, "release_date")
        if (release.isNotBlank()) {
            Text("${Str.releaseDate.of(arabic)}: $release", fontSize = 12.sp)
        }
        val language = jtext(item, "language")
        if (language.isNotBlank()) {
            Text("${Str.audioLanguage.of(arabic)}: $language", fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        UploadRecord(item, arabic)
        Spacer(Modifier.height(10.dp))
        SecondaryButton(Str.orderDetails.of(arabic)) { onOpen(jtext(item, "order_id")) }
    }
}

/** Read-only: where the track got to and what came back. Shared with the order screen. */
@Composable
internal fun UploadRecord(item: JSONObject, arabic: Boolean) {
    val state = jtext(item, "upload_state")
    val failed = state == "failed"
    val uploaded = jtext(item, "uploaded_at").isNotBlank() && !failed
    val label = when {
        failed -> Str.uploadFailed.of(arabic)
        uploaded -> Str.uploadedNow.of(arabic)
        else -> Str.queueWaiting.of(arabic)
    }
    val color = when {
        failed -> Palette.Red
        uploaded -> Palette.GreenDeep
        else -> Palette.Amber
    }
    Text(label, fontSize = 13.sp, color = color)

    val uploadedAt = jtext(item, "uploaded_at")
    if (uploadedAt.isNotBlank()) {
        RowItem(Str.uploadedAtLabel.of(arabic), value = uploadedAt.take(10))
    }
    val liveAt = jtext(item, "live_at")
    if (liveAt.isNotBlank()) {
        RowItem(Str.liveAtLabel.of(arabic), value = liveAt.take(10))
    }
    val isrc = jtext(item, "isrc")
    if (isrc.isNotBlank()) RowItem(Str.isrc.of(arabic), value = isrc)
    val upc = jtext(item, "upc")
    if (upc.isNotBlank()) RowItem(Str.upc.of(arabic), value = upc)

    val links = item.optJSONObject("store_links")
    var anyLink = false
    if (links != null) {
        val keys = links.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = jtext(links, k)
            if (v.isNotBlank()) {
                anyLink = true
                RowItem(k, value = v)
            }
        }
    }
    if (!anyLink && uploaded) {
        Text(Str.noStoreLinks.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
    }
    val err = jtext(item, "upload_error")
    if (err.isNotBlank()) {
        Text(err, fontSize = 12.sp, color = Palette.Red)
    }
    val note = jtext(item, "meta_note")
    if (note.isNotBlank()) {
        Text(note, fontSize = 12.sp, color = Palette.InkSoft)
    }
}
