package com.frts.mps.client

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import com.frts.mps.client.BuildConfig
import com.frts.mps.client.ui.BeatsScreen
import com.frts.mps.client.ui.HomeScreen
import com.frts.mps.client.ui.MixScreen
import com.frts.mps.client.ui.NoticesScreen
import com.frts.mps.client.ui.PackageScreen
import com.frts.mps.client.ui.MessagesScreen
import com.frts.mps.client.ui.MyOrdersScreen
import com.frts.mps.client.ui.OrderDetailScreen
import com.frts.mps.client.ui.PurchasesScreen
import com.frts.mps.client.ui.SettingsScreen
import com.frts.mps.client.ui.UploadScreen
import com.frts.mps.core.data.Updater
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.Brand
import com.frts.mps.core.ui.FrtsTheme
import com.frts.mps.core.ui.UpdateBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // Notifications are how an order's progress reaches him, so the phone is
    // asked once, on first launch, and only if it has not answered yet.
    private val notifications = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    // The microphone is asked for up front too: a voice note is a first-class
    // part of the app, and a prompt that only appears mid-recording is the kind
    // of thing that fails when it matters.
    private val mic = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    private fun askForMic() {
        val granted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) runCatching { mic.launch(android.Manifest.permission.RECORD_AUDIO) }
    }

    private fun askForNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            runCatching { notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        askForNotifications()
        askForMic()
        // Nothing in this app may be screenshotted or screen-recorded, and the
        // phone's own recorder gets silence from it: the audio is not captured
        // either. Beats are the owner's property and are never handed out.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }
        val state = AppState(applicationContext)
        com.frts.mps.core.data.Push.init(applicationContext)
        setContent {
            Brand.mark = androidx.compose.ui.res.painterResource(id = com.frts.mps.client.R.drawable.brand_lockup)
            Brand.wordmark = "FRTS Media Production"
            Brand.line = "Services"
            Brand.badge = null
            Brand.role = ""
            FrtsTheme(dark = state.dark, arabic = state.arabic) {
                val arabic = state.arabic
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    AppRoot(state, arabic)
                }
            }
        }
    }
}

private enum class Tab { Home, Orders, Beats, Purchases, Notices, Messages }

@Composable
private fun AppRoot(state: AppState, arabic: Boolean) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(Tab.Home) }
    var showSettings by remember { mutableStateOf(false) }
    var showUpload by remember { mutableStateOf(false) }
    var showMix by remember { mutableStateOf(false) }
    var showPackage by remember { mutableStateOf(false) }
    var orderId by remember { mutableStateOf<String?>(null) }

    var bootError by remember { mutableStateOf<String?>(null) }
    val notifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        com.frts.mps.core.data.UpdateScheduler.start(state.ctx, "client")
        try {
            state.boot()
        } catch (e: Throwable) {
            bootError = state.error
        }
    }

    // The update check both apps run, every five minutes.
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var needPermission by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }
    val updater = remember { Updater(state.ctx, state.api, "client") }
    val release = state.pendingRelease

    LaunchedEffect(Unit) {
        while (true) {
            runCatching { withContext(Dispatchers.IO) { updater.check(BuildConfig.VERSION_CODE) } }
                .onSuccess { if (it != null) state.pendingRelease = it }
            delay(5 * 60 * 1000L)
        }
    }

    // If the studio restricts the account while the conversation is open, the
    // app steps back to the home screen rather than leaving it on a dead door.
    LaunchedEffect(state.blocked) {
        if (state.blocked && tab == Tab.Messages) tab = Tab.Home
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    Surface(Modifier.fillMaxSize()) {
        when {
            bootError != null -> com.frts.mps.core.ui.CenteredBox(
                loading = false, error = bootError, arabic = arabic,
                onRetry = {
                    bootError = null
                    scope.launch { runCatching { state.boot() }.onFailure { bootError = state.error } }
                }
            )

            !state.ready -> com.frts.mps.core.ui.CenteredBox(loading = true, error = null, arabic = arabic)

            showSettings -> SettingsScreen(state, arabic) { showSettings = false }

            orderId != null -> OrderDetailScreen(state, arabic, orderId!!) { orderId = null }

            showUpload -> UploadScreen(state, arabic) { showUpload = false }

            showMix -> MixScreen(state, arabic, onBack = { showMix = false }) {
                showMix = false
                tab = Tab.Orders
            }

            showPackage -> PackageScreen(state, arabic, onBack = { showPackage = false }) {
                showPackage = false
                tab = Tab.Orders
            }

            else -> Scaffold(
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = tab == Tab.Home,
                            onClick = { tab = Tab.Home },
                            icon = { Icon(Icons.Filled.Home, null) },
                            label = { Text(Str.home.of(arabic)) }
                        )
                        NavigationBarItem(
                            selected = tab == Tab.Orders,
                            onClick = { tab = Tab.Orders },
                            icon = { Icon(Icons.Filled.Receipt, null) },
                            label = { Text(Str.myOrders.of(arabic)) }
                        )
                        NavigationBarItem(
                            selected = tab == Tab.Beats,
                            onClick = { tab = Tab.Beats },
                            icon = { Icon(Icons.Filled.MusicNote, null) },
                            label = { Text(Str.beatsTab.of(arabic)) }
                        )
                        NavigationBarItem(
                            selected = tab == Tab.Purchases,
                            onClick = { tab = Tab.Purchases },
                            icon = { Icon(Icons.Filled.ShoppingBag, null) },
                            label = { Text(Str.myPurchases.of(arabic)) }
                        )
                        NavigationBarItem(
                            selected = tab == Tab.Notices,
                            onClick = { tab = Tab.Notices },
                            icon = {
                                BadgedBox(badge = {
                                    val unread = (0 until state.notices.length())
                                        .count { state.notices.getJSONObject(it).optString("read_at").isBlank() }
                                    if (unread > 0) Badge { Text(unread.toString()) }
                                }) { Icon(Icons.Filled.Notifications, null) }
                            },
                            label = { Text(Str.noticesTab.of(arabic)) }
                        )
                        // A restricted account writes nothing to the studio, so the
                        // conversation is not offered at all: no door, no composer.
                        if (!state.blocked) {
                            NavigationBarItem(
                                selected = tab == Tab.Messages,
                                onClick = { tab = Tab.Messages },
                                icon = {
                                    BadgedBox(badge = {
                                        val unread = state.messages.length()
                                        if (unread > 0) Badge { Text(unread.toString()) }
                                    }) { Icon(Icons.Filled.Chat, null) }
                                },
                                label = { Text(Str.messages.of(arabic)) }
                            )
                        }
                    }
                }
            ) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    when (tab) {
                        Tab.Home -> HomeScreen(
                            state, arabic,
                            blocked = state.blocked,
                            onSettings = { showSettings = true },
                            onUpload = { showUpload = true },
                            onBeats = { tab = Tab.Beats },
                            onMix = { showMix = true },
                            onPackage = { showPackage = true }
                        )
                        Tab.Orders -> MyOrdersScreen(state, arabic, onOpen = { orderId = it }, onSettings = { showSettings = true })
                        Tab.Beats -> BeatsScreen(state, arabic, onSettings = { showSettings = true })
                        Tab.Purchases -> PurchasesScreen(state, arabic, onSettings = { showSettings = true })
                        Tab.Notices -> NoticesScreen(state, arabic, onSettings = { showSettings = true })
                        Tab.Messages -> MessagesScreen(state, arabic, onSettings = { showSettings = true })
                    }
                }
            }
        }

        val rel = release
        if (rel != null) {
            UpdateBox(
                arabic = arabic,
                versionName = rel.versionName,
                busy = downloading,
                progress = progress,
                needPermission = needPermission,
                error = updateError,
                onInstall = {
                    updateError = null
                    if (!updater.canInstall()) {
                        needPermission = true
                    } else {
                    downloading = true
                    scope.launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) {
                                updater.download(rel) { done, total ->
                                    if (total > 0) progress = done.toFloat() / total
                                }
                            }
                            context.startActivity(updater.installIntent(file))
                        }.onFailure { updateError = state.messageOf(it) }
                        downloading = false
                    }
                    }
                },
                onSettings = { context.startActivity(updater.openInstallPermission()) },
                onLater = { state.pendingRelease = null }
            )
        }
    }

    // The phone's own back button walks back the same way the arrow in the app
    // does, screen by screen, and only leaves the app from the home tab.
    BackHandler(
        enabled = showSettings || orderId != null || showUpload || showMix || showPackage || tab != Tab.Home
    ) {
        when {
            showSettings -> showSettings = false
            orderId != null -> orderId = null
            showUpload -> showUpload = false
            showMix -> showMix = false
            showPackage -> showPackage = false
            tab != Tab.Home -> tab = Tab.Home
        }
    }
}
