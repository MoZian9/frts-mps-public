package com.frts.mps.core.data

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Audio that has to be heard or handed to another player. The file is pulled to
 * this device first, so playback does not depend on a link staying alive and the
 * same file can be opened in any app the phone has.
 */
object MediaFiles {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .build()
    }

    fun mimeOf(name: String, given: String = ""): String {
        if (given.startsWith("audio/")) return given
        val ext = name.substringAfterLast('.', "").lowercase()
        val known = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (known != null && known.startsWith("audio/")) return known
        return when (ext) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "aiff", "aif" -> "audio/aiff"
            "ogg" -> "audio/ogg"
            "wma" -> "audio/x-ms-wma"
            else -> "audio/*"
        }
    }

    /** The extension the file must keep, so players and the chooser recognise it. */
    fun nameFor(path: String, mime: String): String {
        val raw = path.substringAfterLast('/').substringAfterLast(':')
        val safe = raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "audio" }
        if (safe.contains('.')) return safe
        val ext = when {
            mime.contains("mpeg") -> "mp3"
            mime.contains("wav") -> "wav"
            mime.contains("mp4") || mime.contains("m4a") -> "m4a"
            mime.contains("ogg") -> "ogg"
            mime.contains("aac") -> "aac"
            mime.contains("flac") -> "flac"
            else -> "mp3"
        }
        return "$safe.$ext"
    }

    /** Pulls the file down once and keeps it for the next play. */
    fun fetch(url: String, dir: File, name: String): File {
        dir.mkdirs()
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "audio" }
        val target = File(dir, safe)
        if (target.exists() && target.length() > 0L) return target
        val tmp = File(dir, "$safe.part")
        client.newCall(Request.Builder().url(url).build()).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("http_${res.code}")
            val type = res.header("Content-Type").orEmpty().lowercase()
            // A signed link that expired answers with an error page, not audio.
            // Saving that page as .mp3 is why a player then refuses the file.
            if (type.contains("json") || type.contains("xml") || type.startsWith("text/")) {
                throw IllegalStateException("not_audio_${type.substringBefore(';')}")
            }
            val body = res.body ?: throw IllegalStateException("empty_body")
            body.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
        }
        if (tmp.length() == 0L) throw IllegalStateException("empty_file")
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return target
    }

    /**
     * The phone's own chooser, exactly as if the file came from a file manager:
     * a content URI from this app's provider, the right audio mime type, and read
     * permission handed to whichever app he picks.
     */
    fun openInAnyApp(ctx: Context, file: File, mime: String, title: String? = null) {
        val authority = "${ctx.packageName}.updates"
        val uri = FileProvider.getUriForFile(ctx, authority, file)
        val type = if (mime.isBlank() || mime == "audio/*") mimeOf(file.name) else mime
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(chooser)
    }
}
