package com.frts.mps.core.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID

/** Turns whatever the phone's file picker handed back into something uploadable. */
object Picker {

    fun displayName(ctx: Context, uri: Uri): String {
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) {
                    val n = c.getString(i)
                    if (!n.isNullOrBlank()) return n
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    fun size(ctx: Context, uri: Uri): Long {
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.SIZE)
                if (i >= 0 && c.moveToFirst() && !c.isNull(i)) return c.getLong(i)
            }
        }
        return -1L
    }

    fun mime(ctx: Context, uri: Uri): String =
        ctx.contentResolver.getType(uri) ?: "application/octet-stream"

    /** A safe file name: keeps the extension, drops anything odd. */
    fun safeName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
        return if (cleaned.isBlank()) "file" else cleaned
    }

    /** Copies the picked file into the app's cache so it can be streamed up. */
    fun stage(ctx: Context, uri: Uri, prefix: String): File {
        val name = safeName(displayName(ctx, uri))
        val f = File(ctx.cacheDir, "$prefix-${UUID.randomUUID().toString().take(8)}-$name")
        ctx.contentResolver.openInputStream(uri)!!.use { input ->
            f.outputStream().use { out -> input.copyTo(out) }
        }
        return f
    }
}
