package com.frts.mps.client

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.frts.mps.client.ui.BeatsScreen
import com.frts.mps.client.ui.HomeScreen
import com.frts.mps.client.ui.PackageScreen
import com.frts.mps.client.ui.UploadScreen
import com.frts.mps.client.ui.MessagesScreen
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.ChatInputBar
import com.frts.mps.core.ui.ChatMessage
import com.frts.mps.core.ui.ChatThread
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

/**
 * The real screens, rendered on the JVM, so the owner can see what the app looks
 * like without breaking the capture block on his own phone. Nothing here is a
 * mockup: these are the shipped composables with data in them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private fun state(): AppState {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val s = AppState(ctx)
        s.config = JSONObject(
            """
            {
              "prices": {
                "beat_ready": 400, "custom_beat": 700, "mix_master_song": 700,
                "pkg_beat": 350, "pkg_recording": 300, "pkg_mix": 350,
                "pkg_poster": 100, "pkg_platform": 100,
                "speed_asap": 200, "speed_3d": 150, "speed_4d": 100, "speed_5d": 50
              },
              "platforms": [
                {"name": "Spotify"}, {"name": "Amazon Music"}, {"name": "Deezer"},
                {"name": "Meta"}, {"name": "SoundCloud"}, {"name": "RX Music"},
                {"name": "Anghami"}
              ],
              "settings": {"transfer_phone": "01000000000"}
            }
            """.trimIndent()
        )
        s.beats = JSONArray(
            """
            [
              {"id":"b1","title":"بيت تراب","bpm":140,"music_key":"Fm","genre":"Trap",
               "sample_path":"frts-beats/b1/sample.mp3","price":400,"sold":false,"active":true},
              {"id":"b2","title":"بيت آر اند بي","bpm":92,"music_key":"Cm","genre":"R&B",
               "sample_path":"frts-beats/b2/sample.mp3","price":450,"sold":false,"active":true},
              {"id":"b3","title":"بيت دريل","bpm":144,"music_key":"Gm","genre":"Drill",
               "sample_path":"frts-beats/b3/sample.mp3","price":500,"sold":true,"active":true}
            ]
            """.trimIndent()
        )
        s.ready = true
        s.arabic = true
        return s
    }

    /** The app sets the company lockup at start; the render does the same. */
    @androidx.compose.runtime.Composable
    private fun brand() {
        com.frts.mps.core.ui.Brand.mark =
            androidx.compose.ui.res.painterResource(id = com.frts.mps.client.R.drawable.brand_lockup)
        com.frts.mps.core.ui.Brand.wordmark = "FRTS Media Production"
        com.frts.mps.core.ui.Brand.line = "Services"
    }

    private fun shot(name: String, dark: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            brand()
            FrtsTheme(dark = dark, arabic = true) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) { content() }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test
    fun homeLight() = shot("home-ar-light") {
        HomeScreen(state(), true, onSettings = {}, onUpload = {}, onBeats = {}, onMix = {}, onPackage = {})
    }

    @Test
    fun beatsLight() = shot("beats-ar-light") {
        BeatsScreen(state(), true, onSettings = {})
    }

    /** The same screen with the prices left out, for a store page. */
    @Test
    fun beatsNoPrices() {
        com.frts.mps.core.ui.PriceDisplay.hidden = true
        try {
            shot("beats-no-prices-ar-light") {
                BeatsScreen(state(), true, onSettings = {})
            }
        } finally {
            com.frts.mps.core.ui.PriceDisplay.hidden = false
        }
    }

    @Test
    fun uploadLight() = shot("upload-ar-light") {
        UploadScreen(state(), true, onBack = {})
    }

    @Test
    fun packageLight() = shot("package-ar-light") {
        PackageScreen(state(), true, onBack = {}, onSent = {})
    }

    /** The delivery-speed step, with the ladder the app actually shows. */
    @Test
    fun uploadSpeedLight() {
        compose.setContent {
            FrtsTheme(dark = false, arabic = true) {
                androidx.compose.material3.Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) { UploadScreen(state(), true, onBack = {}) }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(Str.oneTrack.of(true)).performClick()
        compose.waitForIdle()
        // Scroll so the whole ladder, including «تاريخ معين», sits in the frame.
        compose.onNodeWithText(Str.speedByDate.of(true)).performScrollTo()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/upload-speed-ar-light.png")
    }

    /** The conversation, drawn by the same composables the screen uses. */
    @Test
    fun chatLight() {
        val messages = listOf(
            ChatMessage(
                id = "m1", body = "وصلنا طلبك، وشكراً لثقتك. بنراجعه وهنرد عليك خلال ساعة.",
                mine = false, system = true, at = "2026-12-16T10:02:00"
            ),
            ChatMessage(
                id = "m2", body = "مساء الخير، عايز أعرف البيت المخصوص هياخد قد إيه؟",
                mine = true, system = false, at = "2026-12-16T10:14:00", sender = Str.you.of(true)
            ),
            ChatMessage(
                id = "m3", body = "مساء النور. البيت المخصوص خلال يومين، وهبعتلك عيّنة أول ما نخلص التوزيع.",
                mine = false, system = false, at = "2026-12-16T10:16:00", sender = Str.admin.of(true)
            ),
            ChatMessage(
                id = "m4", body = "", mine = false, system = false, at = "2026-12-16T10:17:00",
                path = "frts-chat/demo/voice.m4a", name = "voice.m4a", mime = "audio/mp4",
                durationMs = 14000, sender = Str.admin.of(true)
            ),
            ChatMessage(
                id = "m5", body = "وصلت، شكراً. هستنى العيّنة.", mine = true, system = false,
                at = "2026-12-16T10:19:00", sender = Str.you.of(true)
            )
        )
        shot("chat-ar-light") {
            // The phone lays the Arabic app out rtl, so the render does too.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl
            ) {
            Column(Modifier.fillMaxSize()) {
                ChatThread(
                    messages = messages,
                    arabic = true,
                    modifier = Modifier.weight(1f),
                    sign = { "" },
                    onSaveFile = {},
                    onDelete = {}
                )
                ChatInputBar(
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

    @Test
    fun mixLight() = shot("mix-ar-light") {
        com.frts.mps.client.ui.MixScreen(state(), true, onBack = {}, onSent = {})
    }

    @Test
    fun homeDark() = shot("home-ar-dark", dark = true) {
        HomeScreen(state(), true, onSettings = {}, onUpload = {}, onBeats = {}, onMix = {}, onPackage = {})
    }

    @Test
    fun packageDark() = shot("package-ar-dark", dark = true) {
        PackageScreen(state(), true, onBack = {}, onSent = {})
    }


}
