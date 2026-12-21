package com.frts.mps.admin

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.frts.mps.core.data.Api
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Pulling a client's files down so they can be uploaded elsewhere, and keeping a copy. */
object AdminFiles {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .build()

    /** The stored path is "bucket/object"; a multi-part upload is stored as a base plus a count. */
    fun partPaths(base: String, parts: Int): List<String> =
        if (parts <= 1) listOf(base) else (0 until parts).map { "$base.p$it" }

    fun download(api: Api, token: String, path: String, dest: File) {
        val url = api.sign(path, token = token)
        val req = Request.Builder().url(url).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw com.frts.mps.core.data.ApiException(res.code, "download_failed")
            val body = res.body ?: throw com.frts.mps.core.data.ApiException(0, "no_body")
            dest.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
    }

    /** Joins the parts of one track into the single file the upload needs. */
    fun downloadTrack(api: Api, token: String, base: String, parts: Int, dest: File,
                      onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val list = partPaths(base, parts)
        val tmpDir = File(dest.parentFile, "parts-${dest.nameWithoutExtension}").apply { mkdirs() }
        dest.outputStream().use { out ->
            list.forEachIndexed { i, p ->
                val part = File(tmpDir, "p$i")
                download(api, token, p, part)
                part.inputStream().use { it.copyTo(out) }
                part.delete()
                onProgress(i + 1, list.size)
            }
        }
        tmpDir.delete()
    }

    /** Hands a finished file to the phone's Downloads folder. */
    fun saveToDownloads(ctx: Context, file: File, name: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, guessMime(name))
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return
            ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            ctx.contentResolver.update(uri, values, null, null)
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "")
            dir.mkdirs()
            val target = File(dir, name)
            file.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "wav" -> "audio/wav"
        "mp3" -> "audio/mpeg"
        "zip" -> "application/zip"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }

    fun openUrl(ctx: Context, url: String) {
        runCatching {
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
