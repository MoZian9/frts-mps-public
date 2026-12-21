package com.frts.mps.admin

import com.frts.mps.core.data.str
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.frts.mps.core.data.Api
import com.frts.mps.core.data.ApiException
import com.frts.mps.core.data.Picker
import com.frts.mps.core.data.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class AdminState(val ctx: Context) {
    val api = Api()
    val session = Session(ctx)

    var arabic by mutableStateOf(session.arabic)
    var dark by mutableStateOf(session.darkTheme)
    var token by mutableStateOf(session.adminToken)
    var name by mutableStateOf(session.adminName.orEmpty())
    // Live only: never restored from disk, so a stale name cannot show.
    var others by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    var stats by mutableStateOf(JSONObject())
    var orders by mutableStateOf(JSONArray())
    var queue by mutableStateOf(JSONArray())
    var beats by mutableStateOf(JSONArray())
    var prices by mutableStateOf(JSONObject())
    var platforms by mutableStateOf(JSONArray())
    var clients by mutableStateOf(JSONArray())
    var genres by mutableStateOf(JSONArray())
    var thread by mutableStateOf(JSONArray())
    var threads by mutableStateOf(JSONArray())
    var mixes by mutableStateOf(JSONArray())
    var notices by mutableStateOf(JSONArray())
    var people by mutableStateOf(JSONObject())
    var downloads by mutableStateOf(JSONObject())

    val signedIn: Boolean get() = !token.isNullOrBlank()

    fun useTheme(d: Boolean) {
        dark = d
        session.darkTheme = d
    }

    fun useLanguage(v: Boolean) {
        arabic = v
        session.arabic = v
    }

    suspend fun login(email: String, password: String) = io {
        val res = api.rpc(
            "frts_admin_login",
            JSONObject().put("p_email", email).put("p_password", password)
        )
        token = res.str("token")
        name = res.str("name")
        others = cleanName(res.opt("others"))
        session.adminToken = token
        session.adminName = name
        refreshAll()
    }

    suspend fun signOut() = io {
        val t = token
        if (!t.isNullOrBlank()) runCatching { api.rpc("frts_admin_logout", JSONObject().put("p_token", t)) }
        token = null
        name = ""
        session.adminToken = null
        session.adminName = null
    }

    suspend fun refreshAll() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        stats = api.rpc("frts_admin_stats", JSONObject().put("p_token", t))
        orders = api.rpcArray("frts_admin_orders", JSONObject().put("p_token", t))
        queue = api.rpcArray("frts_admin_queue", JSONObject().put("p_token", t))
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", t))
        prices = api.rpc("frts_admin_prices", JSONObject().put("p_token", t))
        platforms = api.rpcArray("frts_admin_platforms", JSONObject().put("p_token", t))
        clients = api.rpcArray("frts_admin_clients", JSONObject().put("p_token", t))
        genres = api.rpcArray("frts_admin_genres", JSONObject().put("p_token", t))
        others = readOthers(t)
        threads = api.rpcArray("frts_admin_threads", JSONObject().put("p_token", t))
        mixes = runCatching { api.rpcArray("frts_admin_mixes", JSONObject().put("p_token", t)) }
            .getOrDefault(JSONArray())
        notices = runCatching { api.rpcArray("frts_admin_notices", JSONObject().put("p_token", t)) }
            .getOrDefault(JSONArray())
        people = runCatching { api.rpc("frts_admin_people", JSONObject().put("p_token", t)) }
            .getOrDefault(JSONObject())
        downloads = runCatching { api.rpc("frts_admin_downloads", JSONObject().put("p_token", t)) }
            .getOrDefault(JSONObject())
    }

    /** Whichever admin is already signed in, by name. Null when nobody else is. */
    private fun readOthers(t: String): String? = runCatching {
        cleanName(api.rpc("frts_admin_others", JSONObject().put("p_token", t)).opt("others"))
    }.getOrNull()

    private fun cleanName(v: Any?): String? {
        if (v == null || v === JSONObject.NULL) return null
        val s = v.toString().trim()
        return if (s.isBlank() || s.equals("null", ignoreCase = true)) null else s
    }

    /** Only the order list, for the screen that keeps itself current. */
    /** The studio's live channel: signed in, bound to this admin, private. */
    suspend fun openLive(topic: String, onEvent: () -> Unit): com.frts.mps.core.data.Realtime? = io {
        val t = token ?: return@io null
        val auth = com.frts.mps.core.data.DeviceAuth.token(ctx, api) ?: return@io null
        runCatching {
            api.rpcAs("frts_admin_bind", JSONObject().put("p_token", t), auth)
        }
        com.frts.mps.core.data.Realtime(api.realtimeBase(), api.anonKey(), topic, auth, onEvent)
            .also { it.start() }
    }

    /** A six-digit code for the next client to link with, good for ten minutes. */
    suspend fun refreshOrders() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        orders = api.rpcArray("frts_admin_orders", JSONObject().put("p_token", t))
    }

    suspend fun refreshQueue(): Int = io {
        val t = token ?: return@io 0
        queue = api.rpcArray("frts_admin_queue", JSONObject().put("p_token", t))
        stats = api.rpc("frts_admin_stats", JSONObject().put("p_token", t))
        others = readOthers(t)
        queue.length()
    }

    suspend fun order(id: String): JSONObject = io {
        api.rpc("frts_admin_order", JSONObject().put("p_token", token).put("p_id", id))
    }

    /**
     * The Spotify confirmation code only exists on the distributor's order page,
     * so the app asks for it and shows the answer when it lands. A code still
     * alive for the same artist comes back instead of a new request.
     */
    suspend fun requestSpotifyCode(link: String): JSONObject = io {
        api.rpc(
            "frts_admin_spotify_request",
            JSONObject().put("p_token", token).put("p_link", link)
        )
    }

    /** The order's «تأكيد الأرتيست» button: the watcher reads this press. */
    suspend fun confirmArtist(itemId: String) = io {
        api.rpc(
            "frts_admin_confirm_artist",
            JSONObject().put("p_token", token).put("p_item_id", itemId)
        )
    }

    suspend fun spotifyRequests(): org.json.JSONArray = io {
        api.rpcArray("frts_admin_spotify_requests", JSONObject().put("p_token", token))
    }

    /** The delivery date and the price of a platform order, on the order's own row. */
    suspend fun updateTrackOrder(orderId: String, itemId: String, dueDate: String?, price: Int?): JSONObject = io {
        api.rpc(
            "frts_admin_track_update",
            JSONObject().put("p_token", token).put("p_order_id", orderId).put(
                "p_tracks",
                org.json.JSONArray().put(
                    JSONObject().put("id", itemId)
                        .put("due_date", dueDate ?: JSONObject.NULL)
                        .put("price", price ?: JSONObject.NULL)
                )
            )
        )
    }

    suspend fun editItem(itemId: String, patch: JSONObject) = io {
        api.rpc(
            "frts_admin_item_edit",
            JSONObject().put("p_token", token).put("p_item_id", itemId).put("p_patch", patch)
        )
    }

    /** Approving carries the timing line the client then sees on the order. */
    suspend fun decide(orderId: String, approve: Boolean, reason: String?, timing: String? = null) = io {
        val args = JSONObject().put("p_token", token).put("p_order_id", orderId)
            .put("p_decision", if (approve) "approve" else "reject")
        if (!approve) args.put("p_reason", reason ?: "")
        if (approve && !timing.isNullOrBlank()) args.put("p_timing", timing.trim())
        api.rpc("frts_admin_decide", args)
        refreshAll()
    }

    /**
     * Prices a service request (mix and master) after the studio reviews it. The
     * client sees the number on his order, and a note lands in the thread.
     */
    suspend fun setServicePrice(orderId: String, amount: Int) = io {
        api.rpc(
            "frts_admin_set_total",
            JSONObject().put("p_token", token).put("p_order_id", orderId).put("p_total", amount)
        )
        refreshAll()
    }

    /** The admin can correct the timing later; the client only ever reads it. */
    suspend fun setTiming(orderId: String, timing: String) = io {
        api.rpc(
            "frts_admin_set_timing",
            JSONObject().put("p_token", token).put("p_order_id", orderId).put("p_timing", timing.trim())
        )
    }

    suspend fun writeBack(itemId: String, state: String, isrc: String?, upc: String?,
                          links: JSONObject?, note: String? = null) = io {
        val args = JSONObject().put("p_token", token).put("p_item_id", itemId).put("p_state", state)
        if (!isrc.isNullOrBlank()) args.put("p_isrc", isrc)
        if (!upc.isNullOrBlank()) args.put("p_upc", upc)
        if (links != null) args.put("p_links", links)
        if (!note.isNullOrBlank()) args.put("p_note", note)
        api.rpc("frts_admin_writeback", args)
        refreshAll()
    }

    /** Every client that has a conversation, newest first, with what is unread. */
    suspend fun refreshThreads() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        threads = api.rpcArray("frts_admin_threads", JSONObject().put("p_token", t))
        threads.length()
    }

    /** Everything the client sent this admin is now read. */
    suspend fun markThreadRead(deviceId: String) = io {
        val t = token ?: return@io
        runCatching {
            api.rpc("frts_admin_mark_read", JSONObject().put("p_token", t).put("p_device_id", deviceId))
        }
        threads = api.rpcArray("frts_admin_threads", JSONObject().put("p_token", t))
    }

    /**
     * Hands one beat to one client and marks it bought. This is what unlocks the
     * full WAV and the stems for that client; nothing else does.
     */
    suspend fun sellBeat(deviceId: String, beatId: String): JSONObject = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val res = api.rpc(
            "frts_admin_sell_beat",
            JSONObject().put("p_token", t).put("p_device_id", deviceId).put("p_beat_id", beatId)
        )
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", t))
        res
    }

    /**
     * Uploads a beat from this device and hands it to one client in one go:
     * the files land in frts-beats, the beat is created, and the client's
     * purchase is opened so the WAV and stems download for them.
     */
    suspend fun uploadAndSellBeat(
        deviceId: String, title: String, bpm: String, key: String, genre: String,
        sample: Uri?, wav: Uri?, stems: Uri?,
    ): JSONObject = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val beat = JSONObject().put("title", title)
        if (bpm.isNotBlank()) beat.put("bpm", bpm)
        if (key.isNotBlank()) beat.put("music_key", key)
        if (genre.isNotBlank()) beat.put("genre", genre)
        val created = api.rpc("frts_admin_beat_save", JSONObject().put("p_token", t).put("p_beat", beat))
        val id = created.str("id")
        if (id.isBlank()) throw ApiException(0, "beat_not_created")

        val paths = JSONObject().put("id", id).put("title", title)
        suspend fun put(uri: Uri, objectName: String, mime: String, field: String) {
            val staged = Picker.stage(ctx, uri, "beat")
            try {
                api.uploadFile("frts-beats", objectName, staged, mime, token = t)
                paths.put(field, "frts-beats/$objectName")
            } finally {
                staged.delete()
            }
        }
        withContext(Dispatchers.IO) {
            if (sample != null) put(sample, "$id/sample.mp3", "audio/mpeg", "sample_path")
            if (wav != null) put(wav, "$id/full.wav", "audio/wav", "wav_path")
            if (stems != null) put(stems, "$id/stems.zip", "application/zip", "stems_path")
        }
        api.rpc("frts_admin_beat_save", JSONObject().put("p_token", t).put("p_beat", paths))
        sellBeat(deviceId, id)
    }

    /** Clears a conversation from the admin's side only; the client keeps it all. */
    /** Deletes one of the studio's own messages for both sides: the row goes. */
    suspend fun deleteMessage(deviceId: String, id: String) = io {
        val t = token ?: throw IllegalStateException("signed_out")
        api.rpc("frts_admin_delete_message", JSONObject().put("p_token", t).put("p_id", id))
        thread = api.rpcArray(
            "frts_admin_thread",
            JSONObject().put("p_token", t).put("p_device_id", deviceId)
        )
    }

    suspend fun clearThread(deviceId: String) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        api.rpc("frts_admin_delete_thread", JSONObject().put("p_token", t).put("p_device_id", deviceId))
        thread = api.rpcArray("frts_admin_thread", JSONObject().put("p_token", t).put("p_device_id", deviceId))
        threads = api.rpcArray("frts_admin_threads", JSONObject().put("p_token", t))
    }

    /** Deletes a beat and the files that belong to it. */
    suspend fun deleteBeat(id: String, paths: List<String>) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        paths.filter { it.isNotBlank() }.forEach { path ->
            runCatching { api.deleteFile(path, token = t) }
        }
        api.rpc("frts_admin_beat_delete", JSONObject().put("p_token", t).put("p_id", id))
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", t))
    }

    /** One client's whole conversation, newest last. */
    suspend fun openThread(deviceId: String) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        thread = api.rpcArray(
            "frts_admin_thread",
            JSONObject().put("p_token", t).put("p_device_id", deviceId)
        )
        thread.length()
    }

    /** Uploads one file for a message and returns what the message needs to keep. */
    suspend fun uploadChatFile(uri: Uri): JSONObject = withContext(Dispatchers.IO) {
        val name = Picker.displayName(ctx, uri)
        val mime = Picker.mime(ctx, uri)
        val bytes = Picker.size(ctx, uri)
        val objectName = "admin/" + UUID.randomUUID().toString() + "-" + Picker.safeName(name)
        val staged = Picker.stage(ctx, uri, "chat")
        try {
            api.uploadFile("frts-chat", objectName, staged, mime, token = token)
        } finally {
            staged.delete()
        }
        JSONObject()
            .put("path", "frts-chat/$objectName")
            .put("name", name)
            .put("mime", mime)
            .put("bytes", bytes)
    }

    /** Uploads a voice note recorded in the app. */
    suspend fun uploadChatFile(file: java.io.File, name: String, mime: String): JSONObject =
        withContext(Dispatchers.IO) {
            val t = token ?: throw ApiException(401, "not_authenticated")
            val bytes = file.length()
            val objectName = "admin/" + UUID.randomUUID().toString() + "-" + Picker.safeName(name)
            try {
                api.uploadFile("frts-chat", objectName, file, mime, token = t)
            } finally {
                file.delete()
            }
            JSONObject()
                .put("path", "frts-chat/$objectName")
                .put("name", name)
                .put("mime", mime)
                .put("bytes", bytes)
        }

    /** Sends a message, with a file attached when one was picked. */
    suspend fun sendMessage(deviceId: String, body: String, att: JSONObject? = null, durationMs: Int = 0) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val args = JSONObject().put("p_token", t).put("p_device_id", deviceId).put("p_body", body)
        if (att != null) {
            args.put("p_attachment_path", att.str("path"))
            args.put("p_attachment_name", att.str("name"))
            args.put("p_attachment_mime", att.str("mime"))
            if (att.optLong("bytes", 0L) > 0L) args.put("p_attachment_bytes", att.optLong("bytes"))
            if (durationMs > 0) args.put("p_attachment_duration_ms", durationMs)
        }
        api.rpc("frts_admin_message", args)
        thread = api.rpcArray(
            "frts_admin_thread",
            JSONObject().put("p_token", t).put("p_device_id", deviceId)
        )
    }

    /** Sends one file of a beat (sample, full WAV or stems) to a client. */
    suspend fun sendBeatFile(deviceId: String, beat: JSONObject, path: String, label: String) = io {
        val title = beat.str("title")
        val att = JSONObject()
            .put("path", path)
            .put("name", Picker.safeName(title) + "-" + Picker.safeName(path))
            .put("mime", if (path.endsWith(".zip")) "application/zip" else "audio/mpeg")
        sendMessage(deviceId, "$title — $label", att)
    }

    suspend fun message(deviceId: String, body: String, orderId: String? = null) = io {
        val args = JSONObject().put("p_token", token).put("p_device_id", deviceId).put("p_body", body)
        if (orderId != null) args.put("p_order_id", orderId)
        api.rpc("frts_admin_message", args)
    }

    suspend fun saveBeat(beat: JSONObject) = io {
        api.rpc("frts_admin_beat_save", JSONObject().put("p_token", token).put("p_beat", beat))
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", token))
    }

    suspend fun reloadBeats() = io {
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", token))
    }

    suspend fun setBeatSold(id: String, sold: Boolean) = io {
        api.rpc(
            "frts_admin_beat_sold",
            JSONObject().put("p_token", token).put("p_id", id).put("p_sold", sold)
        )
        beats = api.rpcArray("frts_admin_beats", JSONObject().put("p_token", token))
    }

    suspend fun setPrice(key: String, amount: Int) = io {
        api.rpc(
            "frts_admin_price_set",
            JSONObject().put("p_token", token).put("p_key", key).put("p_amount", amount)
        )
        prices = api.rpc("frts_admin_prices", JSONObject().put("p_token", token))
    }

    /** Removes a platform, or only switches it off when an order already used it. */
    suspend fun deletePlatform(id: Int): Boolean = io {
        val res = api.rpc(
            "frts_admin_platform_delete",
            JSONObject().put("p_token", token).put("p_id", id)
        )
        platforms = api.rpcArray("frts_admin_platforms", JSONObject().put("p_token", token))
        res.optBoolean("deleted")
    }

    suspend fun saveClient(deviceId: String, name: String, phone: String) = io {
        api.rpc(
            "frts_admin_client_save",
            JSONObject().put("p_token", token).put("p_device_id", deviceId)
                .put("p_name", name).put("p_phone", phone)
        )
        clients = api.rpcArray("frts_admin_clients", JSONObject().put("p_token", token))
    }

    /**
     * Removes the client and everything they own: the stored files first, then
     * the rows, so nothing is left behind in the buckets.
     */
    suspend fun deleteClient(deviceId: String) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val paths = runCatching {
            api.rpcArray("frts_admin_client_files", JSONObject().put("p_token", t).put("p_device_id", deviceId))
        }.getOrNull()
        if (paths != null) {
            for (i in 0 until paths.length()) {
                val path = paths.optString(i)
                if (path.isNotBlank()) runCatching { api.deleteFile(path, t) }
            }
        }
        api.rpc("frts_admin_client_delete", JSONObject().put("p_token", t).put("p_device_id", deviceId))
        refreshAll()
    }

    suspend fun savePlatform(id: Int, name: String, active: Boolean, sort: Int = 0) = io {
        api.rpc(
            "frts_admin_platform_save",
            JSONObject().put("p_token", token).put("p_id", id).put("p_name", name)
                .put("p_active", active).put("p_sort", sort)
        )
        platforms = api.rpcArray("frts_admin_platforms", JSONObject().put("p_token", token))
    }

    // ---------------------------------------------------------------- update
    var pendingRelease by mutableStateOf<com.frts.mps.core.data.Updater.Release?>(null)

    /** 0 idle, 1 checking, 2 this build is the newest, 3 the check failed. */
    var updateCheck by mutableStateOf(0)

    private val updater by lazy { com.frts.mps.core.data.Updater(ctx, api, "admin") }

    suspend fun checkUpdate() {
        updateCheck = 1
        val code = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 28)
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
            else ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
        }.getOrDefault(1)
        runCatching { withContext(Dispatchers.IO) { updater.check(code) } }
            .onSuccess { r ->
                pendingRelease = r
                updateCheck = if (r == null) 2 else 0
            }
            .onFailure { updateCheck = 3 }
    }

    fun messageOf(e: Throwable): String {
        val s = com.frts.mps.core.i18n.Str
        // Only a request that never reached the server is a network problem. Every
        // other failure names its own cause instead of blaming the connection.
        if (e is java.io.IOException) return s.noInternet.of(arabic)
        val key = (e as? ApiException)?.key.orEmpty()
        return when {
            key.contains("bad_credentials") -> s.badCredentials.of(arabic)
            key.contains("already_handled") -> s.alreadyHandled.of(arabic)
            key.contains("not_authenticated") -> s.badCredentials.of(arabic)
            key.contains("not_configured") -> s.notConfigured.of(arabic)
            key.contains("missing_sha256") -> s.updateNoChecksum.of(arabic)
            key.contains("checksum") || key.contains("sha256") -> s.fileNotVerified.of(arabic)
            key.contains("download") || key == "no_body" || key == "short_body" -> s.downloadStopped.of(arabic)
            key.isNotBlank() -> s.serverSaid.of(arabic)
            else -> s.somethingWrong.of(arabic)
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        loading = true
        error = null
        try {
            block()
        } catch (e: Throwable) {
            error = messageOf(e)
            throw e
        } finally {
            loading = false
        }
    }

    // ---- the studio side of 1.1: mixes, notices, people, blocking, sending a track ----

    suspend fun refreshClients() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        clients = api.rpcArray("frts_admin_clients", JSONObject().put("p_token", t))
    }

    /** حظر or فك الحظر: one customer's whole account, all of its devices. */
    suspend fun setBlocked(deviceId: String, blocked: Boolean) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        api.rpc(
            "frts_admin_client_block",
            JSONObject().put("p_token", t).put("p_device_id", deviceId).put("p_blocked", blocked)
        )
        clients = api.rpcArray("frts_admin_clients", JSONObject().put("p_token", t))
        stats = api.rpc("frts_admin_stats", JSONObject().put("p_token", t))
    }

    suspend fun refreshMixes() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        mixes = api.rpcArray("frts_admin_mixes", JSONObject().put("p_token", t))
    }

    /** Publishes one mixed and mastered track on the public list. */
    suspend fun publishMix(
        title: String, artist: String, audio: Uri, cover: Uri?,
    ): JSONObject = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val slug = UUID.randomUUID().toString()
        val ext = Picker.displayName(ctx, audio).substringAfterLast('.', "wav").lowercase()
        val stagedAudio = Picker.stage(ctx, audio, "mix")
        val audioPath = "frts-beats/mixes-$slug/sample.$ext"
        try {
            api.uploadFile("frts-beats", "mixes-$slug/sample.$ext", stagedAudio, "audio/$ext", token = t)
        } finally {
            stagedAudio.delete()
        }
        var coverPath: String? = null
        if (cover != null) {
            val cext = Picker.displayName(ctx, cover).substringAfterLast('.', "jpg").lowercase()
            val stagedCover = Picker.stage(ctx, cover, "mix")
            try {
                api.uploadFile(
                    "frts-beats", "mixes-$slug/sample-cover.$cext", stagedCover, "image/$cext", token = t
                )
                coverPath = "frts-beats/mixes-$slug/sample-cover.$cext"
            } finally {
                stagedCover.delete()
            }
        }
        val mix = JSONObject().put("title", title).put("audio_path", audioPath).put("active", true)
        if (artist.isNotBlank()) mix.put("artist", artist)
        if (coverPath != null) mix.put("cover_path", coverPath)
        val res = api.rpc("frts_admin_mix_save", JSONObject().put("p_token", t).put("p_mix", mix))
        mixes = api.rpcArray("frts_admin_mixes", JSONObject().put("p_token", t))
        res
    }

    suspend fun deleteMix(id: String) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        api.rpc("frts_admin_mix_delete", JSONObject().put("p_token", t).put("p_id", id))
        mixes = api.rpcArray("frts_admin_mixes", JSONObject().put("p_token", t))
    }

    /**
     * Changes a published mix in place. A new audio or cover file overwrites the
     * object the row already points at, so the path string never moves and every
     * place that serves the track serves the new bytes.
     */
    suspend fun editMix(id: String, title: String, artist: String, audio: Uri?, cover: Uri?) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val current = (0 until mixes.length()).map { mixes.getJSONObject(it) }
            .firstOrNull { it.str("id") == id } ?: throw ApiException(0, "mix_not_found")
        fun within(full: String): String =
            if (full.startsWith("frts-beats/")) full.removePrefix("frts-beats/") else full
        val audioPath = current.str("audio_path")
        val coverPath = current.str("cover_path")
        var sha: String? = current.str("audio_sha256").ifBlank { null }
        if (audio != null) {
            val target = within(audioPath).ifBlank { "mixes-$id/sample.wav" }
            val ext = target.substringAfterLast('.', "wav").ifBlank { "wav" }
            val mime = when (ext.lowercase()) {
                "mp3" -> "audio/mpeg"
                "m4a" -> "audio/mp4"
                "flac" -> "audio/flac"
                else -> "audio/wav"
            }
            val staged = Picker.stage(ctx, audio, "mix")
            try {
                sha = sha256Of(staged)
                api.uploadFile("frts-beats", target, staged, mime, token = t)
            } finally {
                staged.delete()
            }
        }
        if (cover != null && coverPath.isNotBlank()) {
            val target = within(coverPath)
            val ext = target.substringAfterLast('.', "jpg").ifBlank { "jpg" }
            val staged = Picker.stage(ctx, cover, "mix")
            try {
                api.uploadFile("frts-beats", target, staged, "image/$ext", token = t)
            } finally {
                staged.delete()
            }
        }
        val mix = JSONObject().put("id", id).put("title", title)
        if (artist.isNotBlank()) mix.put("artist", artist)
        if (audioPath.isNotBlank()) mix.put("audio_path", audioPath)
        if (coverPath.isNotBlank()) mix.put("cover_path", coverPath)
        if (!sha.isNullOrBlank()) mix.put("audio_sha256", sha)
        api.rpc("frts_admin_mix_save", JSONObject().put("p_token", t).put("p_mix", mix))
        mixes = api.rpcArray("frts_admin_mixes", JSONObject().put("p_token", t))
    }

    /** Everything the studio sent one customer, newest first. */
    suspend fun purchases(deviceId: String): JSONArray = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        api.rpcArray("frts_admin_purchases", JSONObject().put("p_token", t).put("p_device_id", deviceId))
    }

    /**
     * Changes one sent item: its title, its note, and the files behind the paths
     * it already carries. The customer keeps the same row, so nothing he already
     * opened goes missing.
     */
    suspend fun updatePurchase(
        id: String, title: String, note: String, filePath: String?, coverPath: String?,
        audio: Uri?, cover: Uri?,
    ) = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        fun within(full: String): String =
            if (full.startsWith("frts-beats/")) full.removePrefix("frts-beats/") else full
        if (audio != null && !filePath.isNullOrBlank()) {
            val target = within(filePath)
            val ext = target.substringAfterLast('.', "mp3").ifBlank { "mp3" }
            val mime = when (ext.lowercase()) {
                "wav" -> "audio/wav"
                "m4a" -> "audio/mp4"
                "flac" -> "audio/flac"
                else -> "audio/mpeg"
            }
            val staged = Picker.stage(ctx, audio, "purchase")
            try {
                api.uploadFile("frts-beats", target, staged, mime, token = t)
            } finally {
                staged.delete()
            }
        }
        if (cover != null && !coverPath.isNullOrBlank()) {
            val target = within(coverPath)
            val ext = target.substringAfterLast('.', "jpg").ifBlank { "jpg" }
            val staged = Picker.stage(ctx, cover, "purchase")
            try {
                api.uploadFile("frts-beats", target, staged, "image/$ext", token = t)
            } finally {
                staged.delete()
            }
        }
        api.rpc(
            "frts_admin_purchase_update",
            JSONObject().put("p_token", t).put("p_id", id)
                .put("p_title", title.ifBlank { JSONObject.NULL })
                .put("p_note", note.ifBlank { JSONObject.NULL })
                .put("p_path", filePath ?: JSONObject.NULL)
                .put("p_cover_path", coverPath ?: JSONObject.NULL)
        )
    }

    private fun sha256Of(f: java.io.File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun refreshNotices() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        notices = api.rpcArray("frts_admin_notices", JSONObject().put("p_token", t))
    }

    suspend fun sendNotice(target: String, deviceId: String?, title: String, body: String): JSONObject = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val args = JSONObject().put("p_token", t).put("p_target", target)
            .put("p_title", title).put("p_body", body)
        if (!deviceId.isNullOrBlank()) args.put("p_device_id", deviceId)
        val res = api.rpc("frts_admin_notice", args)
        notices = api.rpcArray("frts_admin_notices", JSONObject().put("p_token", t))
        res
    }

    suspend fun refreshPeople() = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        people = api.rpc("frts_admin_people", JSONObject().put("p_token", t))
        downloads = runCatching { api.rpc("frts_admin_downloads", JSONObject().put("p_token", t)) }
            .getOrDefault(JSONObject())
    }

    /**
     * One finished mix and master for one customer: the file lands in his own
     * private purchases, and he is told it is there.
     */
    suspend fun sendTrack(
        deviceId: String, title: String, audio: Uri, note: String?, notify: Boolean,
    ): JSONObject = io {
        val t = token ?: throw ApiException(401, "not_authenticated")
        val ext = Picker.displayName(ctx, audio).substringAfterLast('.', "wav").lowercase()
        val objectName = "$deviceId/mix-" + UUID.randomUUID().toString() + "." + ext
        val staged = Picker.stage(ctx, audio, "send")
        try {
            api.uploadFile("frts-audio", objectName, staged, "audio/$ext", token = t)
        } finally {
            staged.delete()
        }
        val args = JSONObject().put("p_token", t).put("p_device_id", deviceId)
            .put("p_title", title).put("p_path", "frts-audio/$objectName").put("p_notify", notify)
        if (!note.isNullOrBlank()) args.put("p_note", note)
        api.rpc("frts_admin_send_track", args)
    }
}
