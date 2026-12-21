package com.frts.mps.client

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/**
 * The card he posts before and after a release, drawn in the company's own colours.
 * Same 1080 x 1350 frame both times; before it carries the date, after it carries
 * the stores the track landed on.
 */
object PromoCard {

    /** The cover, straight from its short-lived link. */
    fun fetch(url: String): Bitmap? = runCatching {
        val client = okhttp3.OkHttpClient()
        val req = okhttp3.Request.Builder().url(url).build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            res.body?.byteStream()?.use { android.graphics.BitmapFactory.decodeStream(it) }
        }
    }.getOrNull()

    private const val W = 1080
    private const val H = 1350
    private val green = Color.parseColor("#08A800")
    private val ink = Color.parseColor("#16181A")
    private val soft = Color.parseColor("#4A4F55")

    fun render(
        cover: Bitmap?,
        title: String,
        artist: String,
        date: String,
        stores: List<String>,
        released: Boolean,
        arabic: Boolean
    ): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        c.drawRect(RectF(0f, 0f, W.toFloat(), 150f), Paint().apply { color = green })
        c.drawText("FRTS MPS", 56f, 92f, Paint().apply {
            color = Color.WHITE
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        })
        c.drawText(
            "Media Production", 60f, 128f,
            Paint().apply { color = Color.WHITE; textSize = 26f; alpha = 235 }
        )

        // The cover sits in a square frame. Everything under it is laid out from
        // a fixed top so a long title or a long store list can never reach the
        // footer band.
        val box = RectF(110f, 180f, 970f, 930f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawRoundRect(box, 28f, 28f, Paint().apply { color = Color.parseColor("#F1F3F2") })
        if (cover != null) {
            val side = minOf(cover.width, cover.height)
            val src = android.graphics.Rect(
                (cover.width - side) / 2, (cover.height - side) / 2,
                (cover.width + side) / 2, (cover.height + side) / 2
            )
            val save = c.save()
            c.clipRect(box)
            c.drawBitmap(cover, src, box, paint)
            c.restoreToCount(save)
        }

        val pillText = if (released) (if (arabic) "نزل" else "LIVE") else (if (arabic) "قريباً" else "COMING SOON")
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (released) green else Color.parseColor("#E0A400")
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillW = pillTextPaint.measureText(pillText) + 56f
        val pill = RectF((W - pillW) / 2f, 944f, (W + pillW) / 2f, 1000f)
        c.drawRoundRect(pill, 28f, 28f, pillPaint)
        c.drawText(pillText, (W - pillTextPaint.measureText(pillText)) / 2f, 982f, pillTextPaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val titleLayout = StaticLayout.Builder
            .obtain(title, 0, title.length, titlePaint, W - 140)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        c.save()
        c.translate(70f, 1014f)
        titleLayout.draw(c)
        c.restore()

        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = soft
            textSize = 34f
            textAlign = Paint.Align.CENTER
        }
        val artistLayout = StaticLayout.Builder
            .obtain(artist, 0, artist.length, artistPaint, W - 140)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(1)
            .setEllipsize(android.text.TextUtils.TruncateAt.END)
            .build()
        val artistTop = 1014f + titleLayout.height + 18f
        c.save()
        c.translate(70f, artistTop)
        artistLayout.draw(c)
        c.restore()

        val linePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (released) green else soft
            textSize = 28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lineTop = artistTop + artistLayout.height + 16f
        if (released && stores.isNotEmpty()) {
            val prefix = if (arabic) "نزل على" else "Live on"
            // The store block is anchored to the bottom, above the footer band,
            // and the row shrinks if a two-line title leaves less room, so the
            // label, the marks and the footer can never touch each other.
            val artistBottom = artistTop + artistLayout.height
            val floor = H - 70f - 18f
            val room = floor - artistBottom - 18f
            val rowInk = if (room >= 92f) ROW_INK else maxOf(26f, (room - 34f).coerceAtLeast(26f))
            val rowBaseline = floor
            c.drawText(prefix, W / 2f, rowBaseline - rowInk - 18f, linePaint)
            drawStoreLogos(c, stores, rowBaseline, linePaint, rowInk)
        } else {
            val line = if (arabic) "ميعاد النزول: $date" else "Release date: $date"
            val lineLayout = StaticLayout.Builder
                .obtain(line, 0, line.length, linePaint, W - 160)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            c.save()
            c.translate(80f, lineTop)
            lineLayout.draw(c)
            c.restore()
        }

        c.drawRect(RectF(0f, H - 70f, W.toFloat(), H.toFloat()), Paint().apply { color = green })
        val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 26f
            textAlign = Paint.Align.CENTER
        }
        c.drawText("FRTS Media Production", W / 2f, H - 26f, footer)

        return bmp
    }

    /** Where a store has an official mark in the app, use it; otherwise set its name. */
    private fun logoOf(store: String): Int? {
        val k = store.lowercase()
        return when {
            k.contains("spotify") -> com.frts.mps.client.R.drawable.store_spotify
            k.contains("apple") -> com.frts.mps.client.R.drawable.store_apple
            k.contains("amazon") -> com.frts.mps.client.R.drawable.store_amazon
            k.contains("deezer") -> com.frts.mps.client.R.drawable.store_deezer
            k.contains("soundcloud") -> com.frts.mps.client.R.drawable.store_soundcloud
            k.contains("anghami") -> com.frts.mps.client.R.drawable.store_anghami
            k.contains("meta") || k.contains("facebook") || k.contains("instagram") ->
                com.frts.mps.client.R.drawable.store_meta
            k.contains("youtube") -> com.frts.mps.client.R.drawable.store_youtube
            k.contains("tiktok") -> com.frts.mps.client.R.drawable.store_tiktok
            else -> null
        }
    }

    /**
     * How much each mark is enlarged so the row reads as one weight. A mark whose
     * ink is mostly a symbol (Spotify's disc, Deezer's heart) needs more height
     * than a plain wordmark to carry the same presence; a wide, heavy wordmark
     * (SoundCloud) needs less. The assets are already trimmed to their ink, so
     * these numbers are the whole adjustment.
     */
    private fun opticalFactor(res: Int): Float = when (res) {
        com.frts.mps.client.R.drawable.store_spotify -> 1.05f
        com.frts.mps.client.R.drawable.store_amazon -> 1.02f
        com.frts.mps.client.R.drawable.store_deezer -> 1.02f
        com.frts.mps.client.R.drawable.store_anghami -> 1.15f
        com.frts.mps.client.R.drawable.store_soundcloud -> 0.60f
        com.frts.mps.client.R.drawable.store_apple -> 1.02f
        com.frts.mps.client.R.drawable.store_youtube -> 0.95f
        com.frts.mps.client.R.drawable.store_meta -> 1.00f
        com.frts.mps.client.R.drawable.store_tiktok -> 0.95f
        else -> 1.00f
    }

    private const val ROW_INK = 46f
    private const val ROW_GAP = 44f

    /**
     * One row: every mark at the same optical height, sharing one baseline, with
     * equal gaps, centred under the label and kept clear of the footer band at
     * any title length. A store with no mark is set as its name on the same
     * baseline.
     */
    private fun drawStoreLogos(c: Canvas, stores: List<String>, baseline: Float, paint: TextPaint, rowInk: Float) {
        val ctx = appContext ?: return
        data class Mark(val res: Int?, val name: String, val w: Float, val h: Float)
        val marks = stores.map { name ->
            val res = logoOf(name)
            if (res != null) {
                val d = androidx.core.content.ContextCompat.getDrawable(ctx, res)
                val iw = (d?.intrinsicWidth ?: 1).toFloat()
                val ih = (d?.intrinsicHeight ?: 1).toFloat()
                val h = rowInk * opticalFactor(res)
                Mark(res, name, iw / ih * h, h)
            } else {
                Mark(null, name, paint.measureText(name) + 6f, rowInk * 0.74f)
            }
        }
        val maxWidth = W - 140f
        val total = marks.sumOf { it.w.toDouble() }.toFloat() + ROW_GAP * (marks.size - 1).coerceAtLeast(0)
        val scale = if (total > maxWidth) maxWidth / total else 1f
        var x = (W - total * scale) / 2f
        for (m in marks) {
            val w = m.w * scale
            val h = m.h * scale
            val y = baseline - h
            if (m.res != null) {
                val d = androidx.core.content.ContextCompat.getDrawable(ctx, m.res)
                d?.setBounds(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt())
                d?.draw(c)
            } else {
                val old = paint.textAlign
                paint.textAlign = Paint.Align.LEFT
                c.drawText(m.name, x, baseline, paint)
                paint.textAlign = old
            }
            x += w + ROW_GAP * scale
        }
    }

    /** The app context, handed in once so the logos can be loaded. */
    var appContext: android.content.Context? = null
}
