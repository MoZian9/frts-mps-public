package com.frts.mps.admin

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.frts.mps.admin.ui.AdminChatsScreen
import com.frts.mps.admin.ui.AdminOrdersScreen
import com.frts.mps.core.ui.Brand
import com.frts.mps.core.ui.FrtsTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The studio's own screens, rendered from the same composables it runs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AdminScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private fun state(): AdminState {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val s = AdminState(ctx)
        s.token = "render"
        s.name = "زيان"
        // The shapes the server returns now: the client's name on the row, and
        // what he asked for as values, never raw json.
        s.orders = JSONArray(
            """
            [
              {"id":"o1","kind":"track","status":"pending_review","total":200,"created_at":"2026-12-16T18:05:00",
               "name":"محمد زيان","phone":"0100 000 0000","device_key":"8f3cd7a8",
               "tracks":[{"track_name":"نظرة","artist_name":"محمد زيان","speed":"speed_3d","price":200}]},
              {"id":"o2","kind":"custom","status":"pending_review","total":700,"created_at":"2026-12-16T17:40:00",
               "name":"سارة","phone":"0122 000 0000","device_key":"6b43017e",
               "custom":{"name":"سارة","whatsapp":"0122 000 0000"}},
              {"id":"o3","kind":"package","status":"approved","total":800,"created_at":"2026-12-16T16:10:00",
               "name":"كريم","phone":"","device_key":"ce010b2d",
               "package":[{"key":"pkg_beat","price":350},{"key":"pkg_recording","price":300},
                          {"key":"pkg_mix","price":350},{"key":"pkg_poster","price":100},
                          {"key":"pkg_platform","price":100}]}
            ]
            """.trimIndent()
        )
        s.threads = JSONArray(
            """
            [
              {"device_id":"d1","name":"محمد زيان","phone":"0100 000 0000","key":"8f3cd7a8",
               "last_body":"تمام، هستلم الميكس بكرة","last_at":"2026-12-16T19:58:00","unread":2,"last_attachment":""},
              {"device_id":"d2","name":"سارة","phone":"0122 000 0000","key":"6b43017e","last_body":"",
               "last_at":"2026-12-16T18:20:00","unread":0,"last_attachment":"frts-chat/x/voice.m4a"},
              {"device_id":"d3","name":"كريم","phone":"","key":"ce010b2d","last_body":"استلمت البيت، شكراً",
               "last_at":"2026-12-15T21:05:00","unread":0,"last_attachment":""}
            ]
            """.trimIndent()
        )
        return s
    }

    /** One order, as the detail screen receives it. */
    private fun orderDetail(): JSONObject = JSONObject(
        """
        {
          "id":"o1","kind":"track","status":"pending_review","total":200,
          "created_at":"2026-12-16T18:05:00","note":"",
          "device":{"phone":"0100 000 0000","key":"8f3cd7a8","key_full":"8f3cd7a8-0000-0000-0000-000000000000"},
          "tracks":[
            {"id":"t1","position":1,"track_name":"نظرة","artist_name":"محمد زيان","explicit":false,
             "genre":"Trap","platforms":["Spotify","Anghami"],"speed":"speed_3d",
             "due_date":"2026-12-19","price":200,"status":"pending_review","upload_state":"waiting",
             "cover_path":"","store_links":[],"isrc":"","upc":"","meta_note":""}
          ],
          "messages":[]
        }
        """.trimIndent()
    )

    @androidx.compose.runtime.Composable
    private fun brand() {
        Brand.mark = androidx.compose.ui.res.painterResource(id = com.frts.mps.admin.R.drawable.brand_lockup)
        Brand.wordmark = "FRTS Media Production"
        Brand.line = ""
        Brand.badge = "ADMIN"
        Brand.role = "Admin Panel"
    }

    @Test
    fun ordersLight() {
        compose.setContent {
            brand()
            FrtsTheme(dark = false, arabic = true) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) { AdminOrdersScreen(state(), true, onOpen = {}) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/admin-orders-ar-light.png")
    }

    @Test
    fun chatsLight() {
        compose.setContent {
            brand()
            FrtsTheme(dark = false, arabic = true) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) { AdminChatsScreen(state(), true, onOpen = { _, _ -> }) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/admin-chats-ar-light.png")
    }

    /** The conversation as the admin sees it: the client by the name he wrote, and
     *  the studio's own side «انت», above every bubble on both sides. */
    @Test
    fun chatLight() {
        val client = "محمد زيان"
        val messages = listOf(
            com.frts.mps.core.ui.ChatMessage(
                id = "a1", body = "مساء الخير، عايز أعرف البيت المخصوص هياخد قد إيه؟",
                mine = false, system = false, at = "2026-12-16T19:40:00", sender = client
            ),
            com.frts.mps.core.ui.ChatMessage(
                id = "a2", body = "مساء النور. البيت المخصوص خلال يومين، وهبعتلك عيّنة أول ما نخلص التوزيع.",
                mine = true, system = false, at = "2026-12-16T19:52:00",
                sender = com.frts.mps.core.i18n.Str.you.of(true)
            ),
            com.frts.mps.core.ui.ChatMessage(
                id = "a3", body = "", mine = true, system = false, at = "2026-12-16T19:53:00",
                path = "frts-chat/demo/voice.m4a", name = "voice.m4a", mime = "audio/mp4",
                durationMs = 9000, sender = com.frts.mps.core.i18n.Str.you.of(true)
            ),
            com.frts.mps.core.ui.ChatMessage(
                id = "a4", body = "تمام، هستلم الميكس بكرة",
                mine = false, system = false, at = "2026-12-16T19:58:00", sender = client
            )
        )
        compose.setContent {
            brand()
            FrtsTheme(dark = false, arabic = true) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) {
                    // The phone lays the Arabic app out rtl, so the render does too.
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
                    ) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                        com.frts.mps.core.ui.ChatThread(
                            messages = messages,
                            arabic = true,
                            modifier = Modifier.weight(1f),
                            sign = { "" },
                            onSaveFile = {},
                            onDelete = {}
                        )
                        com.frts.mps.core.ui.ChatInputBar(
                            arabic = true,
                            busy = false,
                            onSendText = {},
                            onSendVoice = { _, _ -> },
                            onAttach = {}
                        )
                    }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/admin-chat-ar-light.png")
    }
}
