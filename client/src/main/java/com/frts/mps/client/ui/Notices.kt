package com.frts.mps.client.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.client.AppState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.EmptyState
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The studio's official channel. A notice is not a message: it is where a transfer
 * amount arrives, where a discount code lives, and the only place a receipt is
 * handed over. Nothing here is ever deleted by hiding it: «امسح» removes the row.
 */
@Composable
fun NoticesScreen(state: AppState, arabic: Boolean, onSettings: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<JSONObject?>(null) }
    var confirmingAll by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf<Uri?>(null) }
    var promoInput by remember { mutableStateOf("") }
    var promoError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { runCatching { state.markAllNoticesRead() } }

    val pickShot = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) shot = uri
    }

    fun hide(id: String) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { state.hideNotice(id) } }
                .onFailure { error = state.messageOf(it) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.noticesTab.of(arabic), action = {
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, null) }
        })

        val all = state.notices
        if (all.length() == 0) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(Str.noNotices.of(arabic), Str.noticesHint.of(arabic))
            }
            return@Column
        }

        val rows = (0 until all.length()).map { all.getJSONObject(it) }

        LazyColumn(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.owed > 0) {
                item {
                    CardBox {
                        Text(
                            "${Str.owedNow.of(arabic)}: ${state.owed}",
                            style = MaterialTheme.typography.titleMedium, color = Palette.Red
                        )
                    }
                }
            }
            item {
                CardBox {
                    Text(Str.promoTitle.of(arabic), style = MaterialTheme.typography.titleMedium)
                    val p = state.promo
                    val code = p.str("code")
                    if (code.isNotBlank()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                listOf(code, Str.codeActive.of(arabic), "${p.optInt("pct")}%")
                                    .filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 13.sp, color = Palette.GreenDeep, fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { clipboard.setText(AnnotatedString(code)) }) {
                                Text(Str.copy.of(arabic))
                            }
                        }
                        if (p.optInt("uses_left", -1) >= 0) {
                            Text("${Str.usesLeft.of(arabic)}: ${p.optInt("uses_left")}", fontSize = 12.sp, color = Palette.InkSoft)
                        }
                        val ends = p.optString("expires_at").take(10)
                        if (ends.isNotBlank()) Text("${Str.expires.of(arabic)}: $ends", fontSize = 12.sp, color = Palette.InkSoft)
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(Str.removeCode.of(arabic)) {
                            scope.launch {
                                runCatching { withContext(Dispatchers.IO) { state.clearPromo() } }
                                    .onFailure { promoError = state.messageOf(it) }
                            }
                        }
                    } else {
                        Text(Str.noCodeYet.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                        Field(
                            label = Str.promoCode.of(arabic), value = promoInput,
                            onChange = { promoInput = it; promoError = null }, hint = Str.promoHint.of(arabic)
                        )
                        if (promoError != null) Text(promoError!!, fontSize = 12.sp, color = Palette.Red)
                        Spacer(Modifier.height(8.dp))
                        PrimaryButton(Str.activate.of(arabic), enabled = promoInput.isNotBlank(), busy = busy) {
                            busy = true
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) { state.activatePromo(promoInput.trim()) }
                                    promoInput = ""
                                }.onFailure { promoError = state.messageOf(it) }
                                busy = false
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { confirmingAll = true }) {
                        Text(Str.deleteAllNotices.of(arabic), color = Palette.Red, fontSize = 13.sp)
                    }
                }
            }
            items(rows) { n ->
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                n.str("title").ifBlank { Str.noticesTab.of(arabic) },
                                style = MaterialTheme.typography.titleMedium
                            )
                            val body = n.str("body")
                            if (body.isNotBlank()) Text(body, fontSize = 13.sp, color = Palette.InkSoft)
                            val when_ = n.str("created_at").take(10)
                            val tag = if (n.optString("read_at").isBlank()) Str.newTag.of(arabic) else Str.readTag.of(arabic)
                            Text(
                                listOf(tag, when_).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 11.sp,
                                color = if (tag == Str.newTag.of(arabic)) Palette.GreenDeep else Palette.InkSoft
                            )
                        }
                        TextButton(onClick = { hide(n.str("id")) }) {
                            Text(Str.deleteNotice.of(arabic), fontSize = 12.sp, color = Palette.Red)
                        }
                    }
                    if (n.str("kind") == "payment") {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${Str.payNow.of(arabic)}: ${n.optInt("pay_amount")}",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Palette.GreenDeep
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(Str.payNotice.of(arabic)) {
                        shot = null
                        open = n
                    }
                }
            }
            item { Text(Str.noticesHint.of(arabic), fontSize = 12.sp, color = Palette.InkSoft) }
        }

        if (error != null) Text(error!!, color = Palette.Red, modifier = Modifier.padding(16.dp))
    }

    val n = open
    if (n != null) {
        val confirmed = n.optString("confirmed_at").isNotBlank()
        val total = n.optInt("amount_total")
        val requested = n.optInt("amount_requested")
        val discount = n.optInt("discount")
        val pay = n.optInt("pay_amount")
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(n.str("title").ifBlank { Str.noticesTab.of(arabic) }) },
            text = {
                Column {
                    if (n.str("body").isNotBlank()) Text(n.str("body"))
                    if (total > 0) {
                        Text("${Str.beforeDiscount.of(arabic)}: $total", fontSize = 13.sp)
                        if (discount > 0) Text("${Str.discountLine.of(arabic)}: -$discount", fontSize = 13.sp, color = Palette.GreenDeep)
                        if (requested > 0 && requested != total) Text("${Str.owedNow.of(arabic)}: $requested", fontSize = 13.sp)
                        Text("${Str.payNow.of(arabic)}: $pay", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.GreenDeep)
                    }
                    if (confirmed) {
                        Text(Str.noticeLocked.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    } else if (pay <= 0) {
                        Text(Str.freeByCode.of(arabic), fontSize = 12.sp, color = Palette.GreenDeep)
                    } else {
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(Str.uploadReceipt.of(arabic)) { pickShot.launch("image/*") }
                        if (shot != null) Text(Str.receiptReady.of(arabic), fontSize = 12.sp, color = Palette.GreenDeep)
                    }
                }
            },
            confirmButton = {
                if (!confirmed) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                runCatching {
                                    val path = shot?.let { uri ->
                                        withContext(Dispatchers.IO) { state.uploadShot(uri) }
                                    }
                                    withContext(Dispatchers.IO) { state.confirmNotice(n.str("id"), path) }
                                    open = null
                                    shot = null
                                }.onFailure { error = state.messageOf(it) }
                                busy = false
                            }
                        }
                    ) { Text(Str.doneBtn.of(arabic)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { open = null; shot = null }) { Text(Str.close.of(arabic)) }
            }
        )
    }

    if (confirmingAll) {
        AlertDialog(
            onDismissRequest = { confirmingAll = false },
            title = { Text(Str.deleteAllNotices.of(arabic), fontWeight = FontWeight.Bold) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingAll = false
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { state.hideAllNotices() } }
                            .onFailure { error = state.messageOf(it) }
                    }
                }) { Text(Str.yes.of(arabic), color = Palette.GreenDeep, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingAll = false }) { Text(Str.cancel.of(arabic)) }
            }
        )
    }
}
