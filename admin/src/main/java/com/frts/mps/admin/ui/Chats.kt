package com.frts.mps.admin.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.data.str
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.EmptyState
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.clockOfDate
import com.frts.mps.core.ui.dayLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Every conversation, drawn the way a messenger draws its list: one row per
 * client with his name (or his number, or his device key when he has neither),
 * the last message on one line, the time on the other side, and the whole row
 * opening the conversation.
 */
@Composable
fun AdminChatsScreen(state: AdminState, arabic: Boolean, onOpen: (String, String) -> Unit) {
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { state.refreshThreads() } }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.messages.of(arabic), action = {
            IconButton(onClick = {
                scope.launch { runCatching { withContext(Dispatchers.IO) { state.refreshThreads() } } }
            }) { Icon(Icons.Filled.Refresh, null) }
        })
        val list = state.threads
        if (list.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Str.chatEmpty.of(arabic))
            }
        } else {
            Surface(color = MaterialTheme.colorScheme.surface) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items((0 until list.length()).map { list.getJSONObject(it) }) { t ->
                        ThreadRow(t, arabic) {
                            onOpen(t.str("device_id"), whoOf(t, arabic))
                        }
                        HorizontalDivider(
                            color = Palette.Line,
                            thickness = 0.6.dp,
                            modifier = Modifier.padding(start = 74.dp)
                        )
                    }
                }
            }
        }
    }
}

/** His name, else his number, else the short device key: never a blank row. */
private fun whoOf(t: JSONObject, arabic: Boolean): String =
    t.str("name").ifBlank { t.str("phone") }.ifBlank {
        (if (arabic) "جهاز " else "Device ") + t.str("key")
    }

@Composable
private fun ThreadRow(t: JSONObject, arabic: Boolean, onOpen: () -> Unit) {
    val unread = t.optInt("unread", 0)
    val who = whoOf(t, arabic)
    val initial = who.trim().take(1).uppercase()
    val body = t.str("last_body")
    val hasFile = t.str("last_attachment").isNotBlank()
    val preview = when {
        body.isNotBlank() -> body.replace('\n', ' ')
        hasFile -> Str.attachment.of(arabic)
        else -> ""
    }
    val stamp = t.str("last_at")
    val time = when {
        stamp.isBlank() -> ""
        dayLabel(stamp, arabic) == Str.today.of(arabic) -> clockOfDate(stamp)
        else -> stamp.take(10).substringAfter('-').replace('-', '/') + "/" + stamp.take(4)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(48.dp)
                .background(Palette.Green.copy(alpha = 0.14f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (initial.isBlank()) {
                Icon(Icons.Filled.Person, null, tint = Palette.GreenDeep, modifier = Modifier.size(24.dp))
            } else {
                Text(initial, color = Palette.GreenDeep, fontWeight = FontWeight.SemiBold, fontSize = 19.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                who,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                preview,
                fontSize = 13.sp,
                color = if (unread > 0) MaterialTheme.colorScheme.onSurface else Palette.InkSoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                time,
                fontSize = 11.sp,
                color = if (unread > 0) Palette.GreenDeep else Palette.InkSoft
            )
            if (unread > 0) {
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .background(Palette.Green, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        unread.toString(),
                        fontSize = 11.sp,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
