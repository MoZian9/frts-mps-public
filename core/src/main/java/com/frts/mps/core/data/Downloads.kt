package com.frts.mps.core.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

/** Files the user keeps (a bought WAV, the stems, a track they uploaded) go to Downloads. */
object Downloads {
    fun start(ctx: Context, url: String, fileName: String, title: String): Long {
        val mgr = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        return mgr.enqueue(req)
    }
}
