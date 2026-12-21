package com.frts.mps.core.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.frts.mps.core.R
import com.frts.mps.core.i18n.Str
import java.util.concurrent.TimeUnit

/**
 * The notice outside the app when a newer build exists: the app's own icon, the
 * same words every time, and a tap that opens the app.
 */
object UpdateNotify {
    const val CHANNEL = "frts_updates"

    fun post(ctx: Context, arabic: Boolean, versionName: String, app: String) {
        if (Build.VERSION.SDK_INT >= 26) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL, "تحديثات التطبيق", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
        }
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val pending = launch?.let {
            PendingIntent.getActivity(
                ctx, 1, it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        val large = runCatching {
            val d = ctx.packageManager.getApplicationIcon(ctx.packageName)
            val bmp = android.graphics.Bitmap.createBitmap(
                d.intrinsicWidth.coerceAtLeast(1), d.intrinsicHeight.coerceAtLeast(1),
                android.graphics.Bitmap.Config.ARGB_8888
            )
            val canvas = android.graphics.Canvas(bmp)
            d.setBounds(0, 0, canvas.width, canvas.height)
            d.draw(canvas)
            bmp
        }.getOrNull()

        val kind = Str.kindUpdate.of(arabic)
        val builder = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle("FRTS MPS")
            .setSubText(kind)
            .setContentText("$kind · ${Str.newVersion.of(arabic)} — ${Str.version.of(arabic)} $versionName")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (large != null) builder.setLargeIcon(large)
        if (pending != null) builder.setContentIntent(pending)
        runCatching { NotificationManagerCompat.from(ctx).notify(app.hashCode() and 0xFFFF, builder.build()) }
    }
}

/** Checks the server for a newer build and leaves the notice; the app shows the box itself. */
class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = inputData.getString("app") ?: "client"
        val api = Api()
        if (!api.configured) return Result.success()
        val session = Session(applicationContext)
        val code = runCatching {
            val info = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
        }.getOrDefault(1)
        val release = runCatching { Updater(applicationContext, api, app).check(code) }.getOrNull()
            ?: return Result.success()
        UpdateNotify.post(applicationContext, session.arabic, release.versionName, app)
        return Result.success()
    }
}

object UpdateScheduler {
    fun start(ctx: Context, app: String) {
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(androidx.work.Data.Builder().putString("app", app).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "frts_update_$app", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }
}
