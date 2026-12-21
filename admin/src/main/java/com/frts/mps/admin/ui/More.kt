package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.BuildConfig
import com.frts.mps.admin.AdminState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Chip
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.SecondaryButton
import com.frts.mps.core.ui.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val PRICE_LABELS = listOf(
    "speed_asap" to Pair("خلال يومين", "Within two days"),
    "speed_3d" to Pair("خلال 3 أيام", "Within 3 days"),
    "speed_4d" to Pair("خلال 4 أيام", "Within 4 days"),
    "speed_5d" to Pair("5 أيام أو أكتر", "5 days or more"),
    "beat_ready" to Pair("البيت الجاهز", "Ready beat"),
    "custom_beat" to Pair("البيت المخصوص", "Custom beat"),
    "mix_master_song" to Pair("الميكس والماستر (للأغنية)", "Mix and master (per song)"),
    "pkg_pair" to Pair("الباقة", "The bundle"),
    "pkg_beat" to Pair("البيت داخل الباقة", "Beat in the bundle"),
    "pkg_mix" to Pair("الميكس داخل الباقة", "Mix in the bundle")
)

@Composable
fun MoreScreen(
    state: AdminState,
    arabic: Boolean,
    onOpenChat: (String, String) -> Unit = { _, _ -> },
    onSpotifyCode: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var newPlatform by remember { mutableStateOf("") }
    var pairCode by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var deletePlatformId by remember { mutableStateOf<Int?>(null) }
    var editClient by remember { mutableStateOf<JSONObject?>(null) }
    var deleteClient by remember { mutableStateOf<JSONObject?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.settings.of(arabic))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            com.frts.mps.core.ui.BrandTitle()
            Spacer(Modifier.height(16.dp))
            CardBox {
                RowItem(state.name, detail = Str.account.of(arabic))
                val othersName = state.others?.trim().orEmpty()
                if (othersName.isNotEmpty()) {
                    val suffix = if (othersName.contains(",")) Str.openNowSuffixMany else Str.openNowSuffix
                    Text("$othersName ${suffix.of(arabic)}", color = Palette.Amber, fontSize = 13.sp)
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.signOut.of(arabic)) {
                    scope.launch { runCatching { withContext(Dispatchers.IO) { state.signOut() } } }
                }
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.language.of(arabic))
                Row(Modifier.padding(top = 8.dp)) {
                    Chip(Str.arabic.of(arabic), arabic) { state.useLanguage(true) }
                    Chip(Str.english.of(arabic), !arabic) { state.useLanguage(false) }
                }
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.spotifyCode.of(arabic))
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.codeRequest.of(arabic)) { onSpotifyCode() }
            }

            Spacer(Modifier.height(12.dp))
            com.frts.mps.core.ui.PermissionsCard(arabic)

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.theme.of(arabic))
                Row(Modifier.padding(top = 8.dp)) {
                    Chip(Str.lightTheme.of(arabic), !state.dark) { state.useTheme(false) }
                    Chip(Str.darkTheme.of(arabic), state.dark) { state.useTheme(true) }
                }
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.prices.of(arabic))
                PRICE_LABELS.forEach { (key, labels) ->
                    var value by remember(key, state.prices) {
                        mutableStateOf(state.prices.optInt(key, 0).toString())
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (arabic) labels.first else labels.second,
                                fontSize = 14.sp
                            )
                            // The amount in the same words the client uses.
                            Text(
                                com.frts.mps.core.ui.money(value.toIntOrNull() ?: 0, arabic),
                                fontSize = 12.sp, color = Palette.InkSoft
                            )
                        }
                        androidx.compose.material3.OutlinedTextField(
                            value = value,
                            onValueChange = { value = it.filter { c -> c.isDigit() } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(0.42f)
                        )
                        TextButton(onClick = {
                            val amount = value.toIntOrNull() ?: return@TextButton
                            scope.launch {
                                runCatching {
                                    withContext(Dispatchers.IO) { state.setPrice(key, amount) }
                                }
                            }
                        }) { Text(Str.save.of(arabic)) }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.platformList.of(arabic))
                val plats = state.platforms
                for (i in 0 until plats.length()) {
                    val p = plats.getJSONObject(i)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.str("name"), modifier = Modifier.weight(1f))
                        androidx.compose.material3.Switch(
                            checked = p.optBoolean("active"),
                            onCheckedChange = { on ->
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            state.savePlatform(
                                                p.optInt("id"), p.str("name"), on, p.optInt("sort")
                                            )
                                        }
                                    }
                                }
                            }
                        )
                        TextButton(onClick = { deletePlatformId = p.optInt("id") }) {
                            Text(Str.delete.of(arabic))
                        }
                    }
                }
                Field(Str.addPlatform.of(arabic), newPlatform, { newPlatform = it })
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.addPlatform.of(arabic), enabled = newPlatform.isNotBlank()) {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.savePlatform(0, newPlatform, true) }
                            newPlatform = ""
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            if (note != null) {
                Spacer(Modifier.height(10.dp))
                Text(note!!, color = Palette.GreenDeep, fontSize = 12.sp)
            }

            Spacer(Modifier.height(12.dp))
            CardBox {
                Label(Str.checkUpdate.of(arabic))
                Spacer(Modifier.height(8.dp))
                SecondaryButton(Str.checkUpdate.of(arabic)) {
                    scope.launch { runCatching { withContext(Dispatchers.IO) { state.checkUpdate() } } }
                }
                when (state.updateCheck) {
                    1 -> Text(Str.checkingUpdate.of(arabic), fontSize = 12.sp, color = Palette.InkSoft)
                    2 -> Text(Str.upToDate.of(arabic), fontSize = 12.sp, color = Palette.GreenDeep)
                    3 -> Text(Str.checkFailed.of(arabic), fontSize = 12.sp, color = Palette.Red)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("${Str.version.of(arabic)} ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = Palette.InkSoft)
            Spacer(Modifier.height(24.dp))
        }
    }

    val delPlat = deletePlatformId
    if (delPlat != null) {
        AlertDialog(
            onDismissRequest = { deletePlatformId = null },
            title = { Text(Str.deletePlatform.of(arabic)) },
            text = { Text(Str.deletePlatformHint.of(arabic)) },
            confirmButton = {
                TextButton(onClick = {
                    deletePlatformId = null
                    scope.launch {
                        runCatching {
                            val gone = withContext(Dispatchers.IO) { state.deletePlatform(delPlat) }
                            note = if (gone) Str.platformDeleted.of(arabic) else Str.platformOff.of(arabic)
                        }.onFailure { note = state.messageOf(it) }
                    }
                }) { Text(Str.delete.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { deletePlatformId = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }

    val editing = editClient
    if (editing != null) {
        var name by remember(editing) { mutableStateOf(editing.str("name")) }
        var phone by remember(editing) { mutableStateOf(editing.str("phone")) }
        AlertDialog(
            onDismissRequest = { editClient = null },
            title = { Text(Str.editClient.of(arabic)) },
            text = {
                Column {
                    Field(Str.yourName.of(arabic), name, { name = it })
                    Field(Str.yourNumber.of(arabic), phone, { phone = it }, numeric = true)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() || phone.isNotBlank(), onClick = {
                    val id = editing.str("device_id")
                    editClient = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.saveClient(id, name, phone) }
                            note = Str.clientSaved.of(arabic)
                        }.onFailure { note = state.messageOf(it) }
                    }
                }) { Text(Str.save.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { editClient = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }

    val doomed = deleteClient
    if (doomed != null) {
        AlertDialog(
            onDismissRequest = { deleteClient = null },
            title = { Text(Str.deleteClient.of(arabic)) },
            text = {
                Column {
                    Text(doomed.str("name").ifBlank { doomed.str("phone") }.ifBlank { doomed.str("key") })
                    Spacer(Modifier.height(8.dp))
                    Text(Str.deleteClientHint.of(arabic))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = doomed.str("device_id")
                    deleteClient = null
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { state.deleteClient(id) }
                            note = Str.clientDeleted.of(arabic)
                        }.onFailure { note = state.messageOf(it) }
                    }
                }) { Text(Str.delete.of(arabic)) }
            },
            dismissButton = { TextButton(onClick = { deleteClient = null }) { Text(Str.cancel.of(arabic)) } }
        )
    }
}
