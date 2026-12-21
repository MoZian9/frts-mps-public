package com.frts.mps.admin

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.frts.mps.admin.ui.AdminBeatsScreen
import com.frts.mps.admin.ui.SpotifyCodeScreen
import com.frts.mps.admin.ui.AdminChatScreen
import com.frts.mps.admin.ui.AdminChatsScreen
import com.frts.mps.admin.ui.AdminSellBeatScreen
import com.frts.mps.admin.ui.ClientsScreen
import com.frts.mps.admin.ui.MixesScreen
import com.frts.mps.admin.ui.NoticesScreen
import com.frts.mps.admin.ui.DownloadsScreen
import com.frts.mps.admin.ui.SendTrackScreen
import com.frts.mps.admin.ui.AdminOrdersScreen
import com.frts.mps.admin.ui.AdminOrderDetail
import com.frts.mps.admin.ui.LoginScreen
import com.frts.mps.admin.ui.MoreScreen
import com.frts.mps.admin.ui.QueueScreen
import com.frts.mps.core.i18n.Str
import com.frts.mps.core.ui.Brand
import com.frts.mps.core.ui.FrtsTheme
import com.frts.mps.core.ui.Palette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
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
        val state = AdminState(applicationContext)
        com.frts.mps.core.data.Push.init(applicationContext)
        setContent {
            Brand.mark = androidx.compose.ui.res.painterResource(id = com.frts.mps.admin.R.drawable.brand_lockup)
            Brand.wordmark = "FRTS Media Production"
            Brand.line = ""
            Brand.badge = "ADMIN"
            Brand.role = Str.appRoleAdmin.of(state.arabic)
            FrtsTheme(dark = state.dark, arabic = state.arabic) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (state.arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    AdminRoot(state)
                }
            }
        }
    }
}

private enum class Tab { Orders, Queue, Beats, Clients, Messages, Mixes, Notices, People, More }

@Composable
private fun AdminRoot(state: AdminState) {
    val arabic = state.arabic
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(Tab.Orders) }
    // Non-null while the Spotify code section is open; the value is the artist
    // link to start from, empty when it was opened on its own.
    var spotifyFor by remember { mutableStateOf<String?>(null) }
    var orderId by remember { mutableStateOf<String?>(null) }
    var chatDevice by remember { mutableStateOf<String?>(null) }
    var chatTitle by remember { mutableStateOf("") }
    var selling by remember { mutableStateOf(false) }
    var sendingTo by remember { mutableStateOf<org.json.JSONObject?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        com.frts.mps.core.data.UpdateScheduler.start(state.ctx, "admin")
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        if (state.signedIn) {
            runCatching { withContext(Dispatchers.IO) { state.refreshAll() } }
                .onFailure {
                    if (!state.loading) runCatching { state.signOut() }
                }
        }
    }

    // Every ten minutes: is anything approved still waiting to be uploaded?
    LaunchedEffect(state.signedIn) {
        var lastSeen = -1
        while (state.signedIn) {
            runCatching {
                val count = withContext(Dispatchers.IO) { state.refreshQueue() }
                if (count > 0 && count != lastSeen) notifyQueue(ctx, arabic, count)
                lastSeen = count
                runCatching { withContext(Dispatchers.IO) { state.refreshThreads() } }
            }
            delay(10 * 60 * 1000L)
        }
    }

    // The same update box the client app shows, checked every ten minutes.
    val release = state.pendingRelease
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var needPermission by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }
    val updater = remember { com.frts.mps.core.data.Updater(ctx, state.api, "admin") }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching {
                val code = if (Build.VERSION.SDK_INT >= 28)
                    ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
                else ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
                withContext(Dispatchers.IO) { updater.check(code) }
            }.onSuccess { if (it != null) state.pendingRelease = it }
            delay(5 * 60 * 1000L)
        }
    }

    Surface(Modifier.fillMaxSize()) {
        if (!state.signedIn) {
            LoginScreen(state, arabic)
            return@Surface
        }
        if (selling) {
            AdminSellBeatScreen(state, arabic) { selling = false }
            return@Surface
        }
        if (chatDevice != null) {
            AdminChatScreen(state, arabic, chatDevice!!, chatTitle) { chatDevice = null }
            return@Surface
        }
        val spot = spotifyFor
        if (spot != null) {
            SpotifyCodeScreen(state, arabic, spot) { spotifyFor = null }
            return@Surface
        }
        if (orderId != null) {
            AdminOrderDetail(state, arabic, orderId!!, onRequestCode = { spotifyFor = it }) { orderId = null }
            return@Surface
        }
        val target = sendingTo
        if (target != null) {
            SendTrackScreen(state, arabic, target) { sendingTo = null }
            return@Surface
        }
        Scaffold(
            bottomBar = {
                val tabs = listOf(
                    Triple(Tab.Orders, Icons.Filled.List, Str.orders.of(arabic)),
                    Triple(Tab.Queue, Icons.Filled.Upload, Str.uploadQueue.of(arabic)),
                    Triple(Tab.Beats, Icons.Filled.MusicNote, Str.beatsAdmin.of(arabic)),
                    Triple(Tab.Clients, Icons.Filled.Person, Str.clientsSection.of(arabic)),
                    Triple(Tab.Messages, Icons.Filled.Mail, Str.messages.of(arabic)),
                    Triple(Tab.Mixes, Icons.Filled.PlayArrow, Str.mixesTab.of(arabic)),
                    Triple(Tab.Notices, Icons.Filled.Notifications, Str.notices.of(arabic)),
                    Triple(Tab.People, Icons.Filled.Face, Str.downloadsTab.of(arabic)),
                    Triple(Tab.More, Icons.Filled.MoreHoriz, Str.settings.of(arabic))
                )
                val unread = run {
                    var n = 0
                    for (i in 0 until state.threads.length()) n += state.threads.getJSONObject(i).optInt("unread", 0)
                    n
                }
                // Nine doors do not fit a fixed bar, so the bar scrolls and the
                // count rides on the label where it belongs.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    tabs.forEach { (t, icon, label) ->
                        val on = tab == t
                        val extra = when (t) {
                            Tab.Queue -> state.queue.length()
                            Tab.Messages -> unread
                            else -> 0
                        }
                        Column(
                            Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .clickable { tab = t }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(icon, null, tint = if (on) Palette.Green else Palette.InkSoft)
                            Text(
                                if (extra > 0) "$label $extra" else label,
                                fontSize = 11.sp,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (on) Palette.Green else Palette.InkSoft
                            )
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                when (tab) {
                    Tab.Orders -> AdminOrdersScreen(state, arabic, onOpen = { orderId = it })
                    Tab.Queue -> QueueScreen(state, arabic, onOpen = { orderId = it })
                    Tab.Beats -> AdminBeatsScreen(state, arabic, onSell = { selling = true })
                    Tab.Messages -> AdminChatsScreen(state, arabic) { id, name ->
                        chatDevice = id
                        chatTitle = name
                    }
                    Tab.Clients -> ClientsScreen(
                        state, arabic,
                        onOpenChat = { id, name ->
                            chatDevice = id
                            chatTitle = name
                        },
                        onSend = { sendingTo = it }
                    )
                    Tab.Mixes -> MixesScreen(state, arabic)
                    Tab.Notices -> NoticesScreen(state, arabic)
                    Tab.People -> DownloadsScreen(state, arabic)
                    Tab.More -> MoreScreen(
                        state, arabic,
                        onOpenChat = { id, name ->
                            chatDevice = id
                            chatTitle = name
                        },
                        onSpotifyCode = { spotifyFor = "" }
                    )
                }
            }
        }
    }

    val rel = release
    if (rel != null) {
        com.frts.mps.core.ui.UpdateBox(
            arabic = arabic,
            versionName = rel.versionName,
            busy = downloading,
            progress = progress,
            needPermission = needPermission,
            error = updateError,
            onInstall = {
                updateError = null
                if (!updater.canInstall()) needPermission = true else {
                    downloading = true
                    CoroutineScope(Dispatchers.Main).launch {
                        runCatching {
                            val file = withContext(Dispatchers.IO) {
                                updater.download(rel) { done, total ->
                                    if (total > 0) progress = done.toFloat() / total
                                }
                            }
                            ctx.startActivity(updater.installIntent(file))
                        }.onFailure { updateError = state.messageOf(it) }
                        downloading = false
                    }
                }
            },
            onSettings = { ctx.startActivity(updater.openInstallPermission()) },
            onLater = { state.pendingRelease = null }
        )
    }

    // The phone's back button steps back through whatever is open, and only
    // leaves the app from the first tab.
    BackHandler(enabled = orderId != null || chatDevice != null || selling || sendingTo != null || spotifyFor != null || tab != Tab.Orders) {
        when {
            spotifyFor != null -> spotifyFor = null
            orderId != null -> orderId = null
            chatDevice != null -> chatDevice = null
            sendingTo != null -> sendingTo = null
            selling -> selling = false
            tab != Tab.Orders -> tab = Tab.Orders
        }
    }
}

private fun notifyQueue(ctx: Context, arabic: Boolean, count: Int) {
    runCatching {
        if (Build.VERSION.SDK_INT >= 26) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel("frts_admin") == null) {
                mgr.createNotificationChannel(
                    NotificationChannel("frts_admin", "FRTS MPS Admin", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
        // Company first, then what kind of notice it is, then the notice.
        val kind = Str.kindOrder.of(arabic)
        val large = runCatching {
            val d = ctx.packageManager.getApplicationIcon(ctx.packageName)
            val bmp = android.graphics.Bitmap.createBitmap(
                d.intrinsicWidth.coerceAtLeast(1), d.intrinsicHeight.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val c = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, c.width, c.height)
            d.draw(c)
            bmp
        }.getOrNull()
        val builder = NotificationCompat.Builder(ctx, "frts_admin")
            .setSmallIcon(com.frts.mps.admin.R.drawable.ic_notif)
            .setContentTitle("FRTS MPS")
            .setSubText(kind)
            .setContentText("$kind · $count · " + Str.newQueueNotice.of(arabic))
            .setAutoCancel(true)
        if (large != null) builder.setLargeIcon(large)
        val n = builder.build()
        NotificationManagerCompat.from(ctx).notify(7001, n)
    }
}
