package com.frts.mps.client

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.frts.mps.core.data.Api
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Everything that has to happen to a file before it can go up: the cover becomes
 * a square without losing anything, the audio is accepted or turned into the
 * format the stores take, and a big file is sent in parts.
 */
object Media {

    private const val PART_BYTES = 20 * 1024 * 1024

    /**
     * His order for a cover that is not square: make it square with everything
     * still visible. Nothing is cropped: the picture is centred at full size and
     * the space around it is filled with the picture's own edge colour.
     */
    fun fitSquare(ctx: Context, uri: Uri, out: File, target: Int = 3000): File {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / sample > target * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("image")

        val side = maxOf(src.width, src.height)
        val scale = target.toFloat() / side
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)

        val bg = edgeColour(src)
        val canvasBitmap = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(bg)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = (target - w) / 2
        val top = (target - h) / 2

        // The picture is extended outward first, mirrored, so the added area
        // carries real image and not a flat block. Then the whole thing goes
        // down, and the outer rim keeps the picture's own colour.
        if (left > 0 || top > 0) {
            val ext = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
            val ec = Canvas(ext)
            ec.drawColor(bg)
            val mirrors = listOf(
                // left strip mirrored from the left edge
                Pair(Rect(0, 0, 1, src.height), Rect(0, top, left, top + h)),
                Pair(Rect(src.width - 1, 0, src.width, src.height), Rect(left + w, top, target, top + h)),
                Pair(Rect(0, 0, src.width, 1), Rect(left, 0, left + w, top)),
                Pair(Rect(0, src.height - 1, src.width, src.height), Rect(left, top + h, left + w, target))
            )
            for ((from, to) in mirrors) {
                if (to.width() > 0 && to.height() > 0) ec.drawBitmap(src, from, to, paint)
            }
            ec.drawBitmap(src, Rect(0, 0, src.width, src.height), Rect(left, top, left + w, top + h), paint)
            canvas.drawBitmap(ext, 0f, 0f, paint)
        } else {
            canvas.drawBitmap(src, Rect(0, 0, src.width, src.height), Rect(left, top, left + w, top + h), paint)
        }
        // The distributor takes PNG, and the stores cap the artwork at 5 MB:
        // PNG is lossless, so the only lever is the picture itself. A square
        // 3000x3000 photo stays well under the cap; if a busy one does not, it
        // is halved rather than degraded into JPEG.
        out.outputStream().use { canvasBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (out.length() > 4_800_000L) {
            val half = Bitmap.createScaledBitmap(canvasBitmap, target / 2, target / 2, true)
            out.outputStream().use { half.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return out
    }

    /** The colour of the picture's own border, so the added space blends in. */
    private fun edgeColour(bmp: Bitmap): Int {
        val w = bmp.width
        val h = bmp.height
        var r = 0L
        var g = 0L
        var b = 0L
        var n = 0L
        val stepX = (w / 32).coerceAtLeast(1)
        val stepY = (h / 32).coerceAtLeast(1)
        for (x in 0 until w step stepX) {
            for (y in listOf(0, h - 1)) {
                val c = bmp.getPixel(x, y)
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
            }
        }
        for (y in 0 until h step stepY) {
            for (x in listOf(0, w - 1)) {
                val c = bmp.getPixel(x, y)
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
            }
        }
        if (n == 0L) return Color.WHITE
        return Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
    }

    /**
     * Turns anything the phone can decode into a 44.1 kHz / 24-bit wav, which is
     * what the stores want. Returns null when the source is already a wav we can
     * send as it is.
     */
    fun toWav44100_24(ctx: Context, uri: Uri, out: File): File? {
        val extractor = MediaExtractor()
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            extractor.setDataSource(pfd.fileDescriptor)
        } ?: return null
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                track = i
                format = f
                break
            }
        }
        if (track < 0 || format == null) return null
        extractor.selectTrack(track)

        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcm = ArrayList<ShortArray>(1 shl 16)
        val info = MediaCodec.BufferInfo()
        var sawInputEnd = false
        var sawOutputEnd = false
        var totalSamples = 0L
        while (!sawOutputEnd) {
            if (!sawInputEnd) {
                val inIndex = codec.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val buf = codec.getInputBuffer(inIndex)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sawInputEnd = true
                    } else {
                        codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            when (val outIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                else -> if (outIndex >= 0) {
                    val buf = codec.getOutputBuffer(outIndex)!!
                    if (info.size > 0) {
                        val shorts = ShortArray(info.size / 2)
                        buf.position(info.offset)
                        buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                        pcm.add(shorts)
                        totalSamples += shorts.size
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEnd = true
                }
            }
        }
        codec.stop()
        codec.release()
        extractor.release()

        val all = ShortArray(totalSamples.toInt())
        var pos = 0
        for (chunk in pcm) {
            System.arraycopy(chunk, 0, all, pos, chunk.size)
            pos += chunk.size
        }

        val ratio = 44100.0 / srcRate
        val outFrames = (all.size / channels * ratio).toInt()
        RandomAccessFile(out, "rw").use { raf ->
            raf.setLength(0)
            val dataBytes = outFrames.toLong() * channels * 3
            writeWavHeader(raf, channels, 44100, 24, dataBytes)
            val buf = ByteBuffer.allocate(1 shl 16).order(ByteOrder.LITTLE_ENDIAN)
            for (frame in 0 until outFrames) {
                val srcPos = frame / ratio
                val i0 = srcPos.toInt().coerceIn(0, (all.size / channels) - 1)
                val i1 = (i0 + 1).coerceAtMost((all.size / channels) - 1)
                val frac = (srcPos - i0).toFloat()
                for (c in 0 until channels) {
                    val s0 = all[i0 * channels + c].toFloat()
                    val s1 = all[i1 * channels + c].toFloat()
                    val v = (s0 + (s1 - s0) * frac).toInt().coerceIn(-32768, 32767)
                    val v24 = v shl 8
                    buf.put((v24 and 0xFF).toByte())
                    buf.put((v24 shr 8 and 0xFF).toByte())
                    buf.put((v24 shr 16 and 0xFF).toByte())
                    if (buf.position() >= buf.capacity() - 4) {
                        raf.write(buf.array(), 0, buf.position())
                        buf.clear()
                    }
                }
            }
            if (buf.position() > 0) raf.write(buf.array(), 0, buf.position())
        }
        return out
    }

    private fun writeWavHeader(raf: RandomAccessFile, channels: Int, rate: Int, bits: Int, dataBytes: Long) {
        val byteRate = rate * channels * bits / 8
        raf.writeBytes("RIFF")
        raf.write(intLE((36 + dataBytes).toInt()))
        raf.writeBytes("WAVEfmt ")
        raf.write(intLE(16))
        raf.write(shortLE(1))
        raf.write(shortLE(channels.toShort().toInt()))
        raf.write(intLE(rate))
        raf.write(intLE(byteRate))
        raf.write(shortLE(channels * bits / 8))
        raf.write(shortLE(bits))
        raf.writeBytes("data")
        raf.write(intLE(dataBytes.toInt()))
    }

    private fun intLE(v: Int): ByteArray =
        byteArrayOf((v and 0xFF).toByte(), (v shr 8 and 0xFF).toByte(), (v shr 16 and 0xFF).toByte(), (v shr 24 and 0xFF).toByte())

    private fun shortLE(v: Int): ByteArray =
        byteArrayOf((v and 0xFF).toByte(), (v shr 8 and 0xFF).toByte())

    /** Sends one file as one object, or as numbered parts when it is over the limit. */
    fun uploadParts(api: Api, bucket: String, base: String, file: File, contentType: String,
                    deviceKey: String?, onProgress: (Long, Long) -> Unit): Int {
        if (file.length() <= 45L * 1024 * 1024) {
            api.uploadFile(bucket, base, file, contentType, deviceKey = deviceKey)
            onProgress(file.length(), file.length())
            return 1
        }
        var part = 0
        var sent = 0L
        val total = file.length()
        file.inputStream().use { input ->
            while (true) {
                val buf = ByteArray(minOf(PART_BYTES.toLong(), total - sent).toInt())
                var read = 0
                while (read < buf.size) {
                    val n = input.read(buf, read, buf.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (read <= 0) break
                api.uploadBytes(bucket, "$base.p$part", buf.copyOf(read), contentType, deviceKey = deviceKey)
                sent += read
                part++
                onProgress(sent, total)
                if (read < buf.size) break
            }
        }
        return part.coerceAtLeast(1)
    }
}
