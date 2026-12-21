package com.frts.mps.admin.ui

import com.frts.mps.core.data.str
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frts.mps.admin.AdminState
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.CardBox
import com.frts.mps.core.ui.Field
import com.frts.mps.core.ui.Label
import com.frts.mps.core.ui.Palette
import com.frts.mps.core.ui.PrimaryButton
import com.frts.mps.core.ui.RowItem
import com.frts.mps.core.ui.TopBar
import com.frts.mps.core.ui.localStamp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Spotify confirmation code, asked for from the admin app and answered from
 * the outside, because the code only exists on the distributor's order page.
 * While a request is waiting the screen asks again every five seconds, so the
 * answer lands without a reload.
 */
@Composable
fun SpotifyCodeScreen(state: AdminState, arabic: Boolean, initialLink: String = "", onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf(initialLink) }
    var answer by remember { mutableStateOf<JSONObject?>(null) }
    var queue by remember { mutableStateOf(JSONArray()) }
    var busy by remember { mutableStateOf(false) }

    suspend fun reload() {
        queue = runCatching { state.spotifyRequests() }.getOrDefault(JSONArray())
    }

    LaunchedEffect(Unit) { reload() }

    // A waiting request refreshes itself until the answer is there.
    val waiting = (0 until queue.length()).any { queue.optJSONObject(it)?.str("state") == "waiting" }
    LaunchedEffect(waiting) {
        while (waiting) {
            delay(5000)
            reload()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(Str.spotifyCode.of(arabic), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            CardBox {
                Field(Str.artistLink.of(arabic), link, { link = it })
                Spacer(Modifier.height(10.dp))
                PrimaryButton(Str.codeRequest.of(arabic), enabled = link.isNotBlank(), busy = busy) {
                    busy = true
                    scope.launch {
                        runCatching { state.requestSpotifyCode(link.trim()) }
                            .onSuccess { answer = it; reload() }
                            .onFailure {
                                val msg = state.messageOf(it)
                                answer = JSONObject().put("state", "failed").put(
                                    "error",
                                    if (msg.contains("artist_link_bad")) Str.codeLinkBad.of(arabic) else msg
                                )
                            }
                        busy = false
                    }
                }
            }

            val a = answer
            if (a != null) {
                Spacer(Modifier.height(12.dp))
                when (a.str("state")) {
                    "ready" -> CardBox {
                        Label(Str.spotifyCode.of(arabic))
                        Text(
                            a.str("code"),
                            fontSize = 27.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        RowItem(Str.codeExpires.of(arabic), value = localStamp(a.str("expires_at")))
                        val artist = a.str("artist_name").ifBlank { a.str("artist_uri") }
                        if (artist.isNotBlank()) RowItem(Str.artistName.of(arabic), value = artist)
                    }
                    "failed" -> CardBox {
                        Label(Str.codeFailed.of(arabic))
                        Text(a.str("error"), color = Palette.Red)
                    }
                    else -> CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Label(Str.artistLink.of(arabic))
                            Spacer(Modifier.weight(1f))
                            StateChip("waiting", arabic)
                        }
                        Text(a.str("artist_uri"), color = Palette.InkSoft, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Label(Str.codeRequests.of(arabic))
            Spacer(Modifier.height(8.dp))
            if (queue.length() == 0) {
                Text(Str.codeNoRequests.of(arabic), color = Palette.InkSoft)
            }
            for (i in 0 until queue.length()) {
                val q = queue.optJSONObject(i) ?: continue
                Spacer(Modifier.height(8.dp))
                CardBox {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                q.str("artist_name").ifBlank {
                                    q.str("artist_uri").ifBlank { q.str("artist_link") }
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                localStamp(q.str("requested_at")),
                                fontSize = 12.sp,
                                color = Palette.InkSoft
                            )
                            if (q.str("state") == "failed" && q.str("error").isNotBlank()) {
                                Text(q.str("error"), fontSize = 12.sp, color = Palette.Red)
                            }
                            if (q.str("state") == "ready" && q.str("code").isNotBlank()) {
                                Text(
                                    q.str("code") + " · " + localStamp(q.str("expires_at")),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        StateChip(q.str("state"), arabic)
                    }
                }
            }
        }
    }
}

@Composable
private fun StateChip(state: String, arabic: Boolean) {
    val (text, color) = when (state) {
        "ready" -> Str.codeReady.of(arabic) to Palette.Green
        "failed" -> Str.codeFailed.of(arabic) to Palette.Red
        else -> Str.codeWaiting.of(arabic) to Palette.InkSoft
    }
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier.padding(start = 8.dp)
    )
}
