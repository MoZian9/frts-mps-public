package com.frts.mps.core.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.frts.mps.core.BuildConfig
import com.frts.mps.core.R
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Notices that reach a closed app. Firebase is configured with the app's own
 * public values, so nothing secret is inside the package. If those values are
 * empty the app simply has no push and everything else keeps working.
 */
object Push {
    const val CHANNEL = "frts_news"

    val enabled: Boolean
        get() = BuildConfig.FIREBASE_APP_ID.isNotBlank() && BuildConfig.FIREBASE_API_KEY.isNotBlank()

    fun init(ctx: Context) {
        if (!enabled) return
        runCatching {
            if (FirebaseApp.getApps(ctx).isEmpty()) {
                FirebaseApp.initializeApp(
                    ctx,
                    FirebaseOptions.Builder()
                        .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                        .setApiKey(BuildConfig.FIREBASE_API_KEY)
                        .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                        .setGcmSenderId(BuildConfig.FIREBASE_SENDER_ID)
                        .build()
                )
            }
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val token = if (task.isSuccessful) task.result else null
                if (!token.isNullOrBlank()) register(ctx, token)
            }
        }
    }

    /** Hands the phone's token to the server so it can reach this device later. */
    fun register(ctx: Context, token: String) {
        Thread {
            runCatching {
                val api = Api()
                if (!api.configured) return@runCatching
                val key = Session(ctx).deviceKey()
                api.rpc("frts_register", org.json.JSONObject().put("p_key", key).put("p_push", token))
            }
        }.start()
    }

    /**
     * Every notice reads the same way: the company first, then what kind of
     * notice it is, then the notice itself.
     */
    fun show(ctx: Context, kind: String, body: String) {
        if (Build.VERSION.SDK_INT >= 26) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL, "تنبيهات FRTS MPS", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val pending = launch?.let {
            PendingIntent.getActivity(
                ctx, 2, it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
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
        val brand = com.frts.mps.core.i18n.Str.brandShort
        val line = if (kind.isBlank()) body else "$kind · $body"
        val builder = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(brand.ar + " · " + brand.en)
            .setSubText(kind)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setAutoCancel(true)
        if (large != null) builder.setLargeIcon(large)
        if (pending != null) builder.setContentIntent(pending)
        runCatching { NotificationManagerCompat.from(ctx).notify(9001, builder.build()) }
    }
}

class FrtsMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        Push.register(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.data["title"] ?: message.notification?.title ?: ""
        val body = message.data["body"] ?: message.notification?.body ?: return
        Push.show(applicationContext, title, body)
    }
}
