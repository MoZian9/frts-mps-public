package com.frts.mps.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** In-app update: the server names the current build, the app fetches it and installs it. */
class Updater(private val ctx: Context, private val api: Api, private val app: String) {

    data class Release(val versionCode: Int, val versionName: String, val url: String, val sha256: String)

    /** Null means this build is the newest one. Anything else is thrown, never guessed. */
    fun check(currentVersionCode: Int): Release? {
        // The check is per platform: a desktop release is never offered to a phone.
        val o = api.rpc("frts_latest_release", JSONObject().put("p_app", app).put("p_platform", "android"))
        val vc = o.optInt("version_code", 0)
        val url = o.optString("apk_url")
        if (vc <= 0 || url.isBlank()) return null
        if (vc <= currentVersionCode) return null
        return Release(vc, o.optString("version_name"), url, o.optString("sha256"))
    }

    fun canInstall(): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))

    fun installIntent(file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Streams the package to disk and reports how far it got. */
    fun download(release: Release, onProgress: (Long, Long) -> Unit): File {
        val dir = File(ctx.filesDir, "updates").apply { mkdirs() }
        val target = File(dir, "frts-$app-${release.versionCode}.apk")
        val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder().url(release.url).header("Accept-Encoding", "identity").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw ApiException(res.code, "download_failed")
            val body = res.body ?: throw ApiException(0, "no_body")
            val total = body.contentLength()
            var written = 0L
            target.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        written += n
                        onProgress(written, total)
                    }
                }
            }
            if (total > 0 && written < total) throw ApiException(0, "short_body")
        }
        // The server names a checksum, so it is checked: a file that does not
        // match is thrown away, never offered to the installer. No checksum at
        // all is treated the same way, because an unverified package is exactly
        // what this guard exists to stop.
        val want = release.sha256.trim().lowercase()
        if (want.isBlank()) {
            target.delete()
            throw ApiException(0, "missing_sha256")
        }
        val got = sha256Of(target)
        if (got != want) {
            target.delete()
            throw ApiException(0, "bad_checksum")
        }
        return target
    }

    private fun sha256Of(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
