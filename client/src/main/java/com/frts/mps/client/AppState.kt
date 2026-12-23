package com.frts.mps.client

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

class AppState(val ctx: Context) {
    val api = Api()
    val session = Session(ctx)
    val deviceKey = session.deviceKey()

    var arabic by mutableStateOf(session.arabic)
    var dark by mutableStateOf(session.darkTheme)
    var ready by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    var config by mutableStateOf(JSONObject())
    var orders by mutableStateOf(JSONArray())
    var beats by mutableStateOf(JSONArray())
    var purchases by mutableStateOf(JSONArray())
    var messages by mutableStateOf(JSONArray())
    var artists by mutableStateOf(JSONArray())
    var mixes by mutableStateOf(JSONArray())
    var notices by mutableStateOf(JSONArray())
    var owed by mutableStateOf(0)
    var promo by mutableStateOf(JSONObject())
    var devices by mutableStateOf(JSONArray())
    var blocked by mutableStateOf(false)
    /** True once this install has written its device row, on its first real action. */
    var registered by mutableStateOf(false)
    var profileName by mutableStateOf("")
    var profilePhone by mutableStateOf("")

    val transferPhone: String
        get() = config.optJSONObject("settings")?.str("transfer_phone").orEmpty()

    /**
     * A price never drops to zero because the server was slow or one call failed:
     * the last prices we were told are kept on the device and used until the
     * server answers again.
     */
    fun price(key: String): Int {
        val live = config.optJSONObject("prices")?.optInt(key, 0) ?: 0
        if (live > 0) return live
        return runCatching {
            JSONObject(ctx.getSharedPreferences("frts", 0).getString("prices", "{}") ?: "{}")
                .optInt(key, 0)
        }.getOrDefault(0)
    }

    fun platforms(): List<String> {
        val arr = config.optJSONArray("platforms") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).str("name") }
    }

    fun genres(): List<String> {
        val arr = config.optJSONArray("genres") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).str("name") }
    }

    fun useTheme(d: Boolean) {
        dark = d
        session.darkTheme = d
    }

    fun useLanguage(v: Boolean) {
        arabic = v
        session.arabic = v
    }

    suspend fun boot() = io {
        // A visitor is not a client: opening the app writes nothing. The row is
        // written by the first real action, so a fresh install that is only
        // looked at never appears in the studio's list.
        ready = true
        refresh()
    }

    /** The first real action registers this install, once. */
    private suspend fun ensureRegistered() {
        if (registered) return
        runCatching {
            api.rpc("frts_register", JSONObject().put("p_key", deviceKey))
            api.rpc("frts_set_platform", JSONObject().put("p_key", deviceKey).put("p_platform", "android"))
            registered = true
        }
    }

    /** Only the conversation, for the chat that keeps itself current. */

    /**
     * The live channel for this device: signs this install in, binds that identity
     * to this device key on the server, and opens a private subscription. Null when
     * the phone is offline; the screens fall back to their pull.
     */
    suspend fun openLive(topic: String, onEvent: () -> Unit): com.frts.mps.core.data.Realtime? = io {
        val token = com.frts.mps.core.data.DeviceAuth.token(ctx, api) ?: return@io null
        runCatching {
            api.rpcAs("frts_device_bind", JSONObject().put("p_key", deviceKey), token)
        }
        com.frts.mps.core.data.Realtime(api.realtimeBase(), api.anonKey(), topic, token, onEvent)
            .also { it.start() }
    }

    var pairCode by mutableStateOf<String?>(null)
    var pairDevices by mutableStateOf(1)

    /** What this device's account looks like: how many devices, and my code. */
    suspend fun loadPairStatus() = io {
        val r = api.rpc("frts_client_pair_state", JSONObject().put("p_key", deviceKey))
        pairDevices = r.optInt("devices", 1)
        // The code is only ever shown right after it is made, never pulled back
        // onto the screen by a refresh.
        if (pairCode != null) pairCode = null
    }

    /** My own code, for my own other device. Ten minutes, one use. */
    suspend fun makePairCode(): String = io {
        val r = api.rpc("frts_client_pair_code", JSONObject().put("p_key", deviceKey))
        val code = r.str("code")
        pairCode = code.ifBlank { null }
        code
    }

    /** Types the other device's code: this device joins that account. */
    suspend fun redeemPair(code: String) = io {
        api.rpc("frts_client_pair_redeem", JSONObject().put("p_key", deviceKey).put("p_code", code))
        loadPairStatus()
    }

    /** Removes one other device from the account; that device comes back empty. */
    suspend fun unlinkDeviceById(id: String) = io {
        api.rpc("frts_client_unlink_device", JSONObject().put("p_key", deviceKey).put("p_device_id", id))
        devices = api.rpcArray("frts_client_devices", JSONObject().put("p_key", deviceKey))
        pairDevices = devices.length().coerceAtLeast(1)
    }

    /** Leaves the account: this device loses the client's data, the other keeps it. */
    suspend fun unlinkDevice() = io {
        api.rpc("frts_client_unlink", JSONObject().put("p_key", deviceKey))
        pairCode = null
        pairDevices = 1
        refresh()
    }

    suspend fun refreshMessages() = io {
        messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey))
    }

    suspend fun refresh() = io {
        // Each call stands on its own: one that fails leaves what was already
        // known in place instead of emptying the screen.
        val fresh = runCatching { api.rpc("frts_config", JSONObject().put("p_key", deviceKey)) }.getOrNull()
        if (fresh != null) {
            config = fresh
            fresh.optJSONObject("prices")?.let {
                runCatching {
                    ctx.getSharedPreferences("frts", 0).edit().putString("prices", it.toString()).apply()
                }
            }
        }
        runCatching { orders = api.rpcArray("frts_orders", JSONObject().put("p_key", deviceKey)) }
        runCatching { beats = api.rpcArray("frts_beats", JSONObject().put("p_key", deviceKey)) }
        runCatching { purchases = api.rpcArray("frts_purchases", JSONObject().put("p_key", deviceKey)) }
        runCatching { messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey)) }
        runCatching { artists = api.rpcArray("frts_artist_list", JSONObject().put("p_key", deviceKey)) }
        mixes = runCatching { api.rpcArray("frts_mixes", JSONObject().put("p_key", deviceKey)) }.getOrDefault(JSONArray())
        notices = runCatching { api.rpcArray("frts_client_notices", JSONObject().put("p_key", deviceKey)) }.getOrDefault(JSONArray())
        owed = runCatching { api.rpc("frts_balance_my", JSONObject().put("p_key", deviceKey)).optInt("owed", 0) }.getOrDefault(0)
        promo = runCatching { api.rpc("frts_promo_my", JSONObject().put("p_key", deviceKey)) }.getOrDefault(JSONObject())
        devices = runCatching { api.rpcArray("frts_client_devices", JSONObject().put("p_key", deviceKey)) }.getOrDefault(JSONArray())
        blocked = config.optBoolean("blocked", false)
    }

    suspend fun order(id: String): JSONObject = io {
        api.rpc("frts_order", JSONObject().put("p_key", deviceKey).put("p_id", id))
    }

    suspend fun createOrder(
        kind: String,
        items: JSONArray,
        shot: String?,
        note: String? = null,
        isAlbum: Boolean = false,
        albumDate: String? = null,
        albumSpeed: String? = null,
        albumName: String? = null,
        albumCover: String? = null,
        albumVersion: String? = null,
        albumVersionNote: String? = null,
        attested: Boolean = false
    ): JSONObject = io {
        ensureRegistered()
        val args = JSONObject()
            .put("p_key", deviceKey)
            .put("p_kind", kind)
            .put("p_items", items)
        if (shot != null) args.put("p_shot", shot)
        if (note != null) args.put("p_note", note)
        args.put("p_lang", if (arabic) "ar" else "en")
        if (attested) args.put("p_attested", true)
        if (isAlbum) {
            args.put("p_is_album", true)
            if (!albumDate.isNullOrBlank()) args.put("p_album_date", albumDate)
            if (!albumSpeed.isNullOrBlank()) args.put("p_album_speed", albumSpeed)
            if (!albumName.isNullOrBlank()) args.put("p_album_name", albumName)
            if (!albumCover.isNullOrBlank()) args.put("p_album_cover", albumCover)
            if (!albumVersion.isNullOrBlank()) args.put("p_album_version", albumVersion)
            if (!albumVersionNote.isNullOrBlank()) args.put("p_album_version_note", albumVersionNote)
        }
        val res = api.rpc("frts_order_create", args)
        com.frts.mps.core.data.RealtimePush.broadcast(
            api.realtimeBase(), api.anonKey(), "frts:admin", "order"
        )
        refresh()
        res
    }

    suspend fun saveArtist(name: String, spotify: String, apple: String) = io {
        api.rpc(
            "frts_artist_save",
            JSONObject().put("p_key", deviceKey).put("p_name", name)
                .put("p_spotify", spotify).put("p_apple", apple)
        )
        artists = api.rpcArray("frts_artist_list", JSONObject().put("p_key", deviceKey))
    }

    /** Reads the name and the number this device saved, each on its own. */
    suspend fun loadProfile() = io {
        val p = api.rpc("frts_client_profile", JSONObject().put("p_key", deviceKey))
        profileName = p.str("name")
        profilePhone = p.str("phone")
    }

    /** Saves only the name. The number is untouched. */
    suspend fun saveName(name: String) = io {
        ensureRegistered()
        val res = api.rpc("frts_set_name", JSONObject().put("p_key", deviceKey).put("p_name", name))
        profileName = res.str("name")
    }

    /** Saves only the number. The name is untouched. */
    suspend fun savePhoneOnly(phone: String) = io {
        ensureRegistered()
        val res = api.rpc("frts_set_phone", JSONObject().put("p_key", deviceKey).put("p_phone", phone))
        profilePhone = res.str("phone")
        session.phone = profilePhone
    }

    suspend fun savePhone(phone: String) = io {
        api.rpc("frts_register", JSONObject().put("p_key", deviceKey).put("p_phone", phone))
        session.phone = phone
    }

    /** Uploads one file the client wants to send with a message. */
    suspend fun uploadChatFile(uri: Uri): JSONObject = withContext(Dispatchers.IO) {
        val name = Picker.displayName(ctx, uri)
        val mime = Picker.mime(ctx, uri)
        val bytes = Picker.size(ctx, uri)
        val objectName = "$deviceKey/" + UUID.randomUUID().toString() + "-" + Picker.safeName(name)
        val staged = Picker.stage(ctx, uri, "chat")
        try {
            api.uploadFile("frts-chat", objectName, staged, mime, deviceKey = deviceKey)
        } finally {
            staged.delete()
        }
        JSONObject()
            .put("path", "frts-chat/$objectName")
            .put("name", name)
            .put("mime", mime)
            .put("bytes", bytes)
    }

    /** Uploads a voice note the client just recorded. */
    suspend fun uploadChatFile(file: java.io.File, name: String, mime: String): JSONObject =
        withContext(Dispatchers.IO) {
            val bytes = file.length()
            val objectName = "$deviceKey/" + UUID.randomUUID().toString() + "-" + Picker.safeName(name)
            try {
                api.uploadFile("frts-chat", objectName, file, mime, deviceKey = deviceKey)
            } finally {
                file.delete()
            }
            JSONObject()
                .put("path", "frts-chat/$objectName")
                .put("name", name)
                .put("mime", mime)
                .put("bytes", bytes)
        }

    /** Sends a message to the studio, with a file attached when one was picked. */
    suspend fun sendMessage(body: String, att: JSONObject? = null, durationMs: Int = 0) = io {
        ensureRegistered()
        val args = JSONObject().put("p_key", deviceKey).put("p_body", body)
        if (att != null) {
            args.put("p_attachment_path", att.str("path"))
            args.put("p_attachment_name", att.str("name"))
            args.put("p_attachment_mime", att.str("mime"))
            if (att.optLong("bytes", 0L) > 0L) args.put("p_attachment_bytes", att.optLong("bytes"))
            if (durationMs > 0) args.put("p_attachment_duration_ms", durationMs)
        }
        api.rpc("frts_client_message", args)
        messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey))
    }

    suspend fun markMessagesRead() = io {
        api.rpc("frts_messages_read", JSONObject().put("p_key", deviceKey))
        messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey))
    }

    /** Clears the conversation on this phone only; the studio keeps everything. */
    /** Deletes one of his own messages for both sides: the row goes. */
    suspend fun deleteMessage(id: String) = io {
        api.rpc("frts_delete_message", JSONObject().put("p_key", deviceKey).put("p_id", id))
        messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey))
    }

    /** The whole conversation goes, here and at the studio: the rows are deleted. */
    suspend fun deleteConversation() = io {
        api.rpc("frts_delete_thread", JSONObject().put("p_key", deviceKey))
        messages = api.rpcArray("frts_messages", JSONObject().put("p_key", deviceKey))
    }

    // ---------------------------------------------------------------- notices
    private suspend fun loadNotices() {
        notices = api.rpcArray("frts_client_notices", JSONObject().put("p_key", deviceKey))
    }

    suspend fun markNoticeRead(id: String) = io {
        api.rpc("frts_notice_read", JSONObject().put("p_key", deviceKey).put("p_id", id))
        loadNotices()
    }

    suspend fun markAllNoticesRead() = io {
        api.rpc("frts_notice_read_all", JSONObject().put("p_key", deviceKey))
        loadNotices()
    }

    suspend fun hideNotice(id: String) = io {
        api.rpc("frts_notice_hide", JSONObject().put("p_key", deviceKey).put("p_id", id))
        loadNotices()
    }

    suspend fun hideAllNotices() = io {
        api.rpc("frts_notice_hide_all", JSONObject().put("p_key", deviceKey))
        loadNotices()
    }

    /** Confirms a notice, with the transfer photo when one was picked. */
    suspend fun confirmNotice(id: String, shot: String?) = io {
        val args = JSONObject().put("p_key", deviceKey).put("p_notice_id", id)
        if (shot != null) args.put("p_shot", shot)
        api.rpc("frts_client_notice_confirm", args)
        refresh()
    }

    /** Stages the transfer photo and returns the object path the notice keeps. */
    suspend fun uploadShot(uri: Uri): String = withContext(Dispatchers.IO) {
        val name = Picker.displayName(ctx, uri)
        val mime = Picker.mime(ctx, uri)
        val objectName = "$deviceKey/" + UUID.randomUUID().toString() + ".jpg"
        val staged = Picker.stage(ctx, uri, "shot")
        try {
            api.uploadFile("frts-shots", objectName, staged, mime.ifBlank { "image/jpeg" }, deviceKey = deviceKey)
        } finally {
            staged.delete()
        }
        "frts-shots/$objectName"
    }

    suspend fun activatePromo(code: String) = io {
        api.rpc("frts_promo_activate", JSONObject().put("p_key", deviceKey).put("p_code", code))
        promo = runCatching { api.rpc("frts_promo_my", JSONObject().put("p_key", deviceKey)) }.getOrDefault(JSONObject())
    }

    suspend fun clearPromo() = io {
        api.rpc("frts_promo_clear", JSONObject().put("p_key", deviceKey))
        promo = JSONObject()
    }

    // ---------------------------------------------------------------- update
    var pendingRelease by mutableStateOf<com.frts.mps.core.data.Updater.Release?>(null)

    /** 0 idle, 1 checking, 2 this build is the newest, 3 the check failed. */
    var updateCheck by mutableStateOf(0)

    private val updater by lazy { com.frts.mps.core.data.Updater(ctx, api, "client") }

    /** The button in settings. It never guesses: no answer means no update. */
    suspend fun checkUpdate() {
        updateCheck = 1
        runCatching { withContext(Dispatchers.IO) { updater.check(BuildConfig.VERSION_CODE) } }
            .onSuccess { r ->
                pendingRelease = r
                updateCheck = if (r == null) 2 else 0
            }
            .onFailure { updateCheck = 3 }
    }

    /** One place for the error the screens show, in the user's language. */
    fun messageOf(e: Throwable): String {
        val s = com.frts.mps.core.i18n.Str
        // Only a request that never reached the server is a network problem.
        if (e is java.io.IOException) return s.noInternet.of(arabic)
        val key = (e as? ApiException)?.key.orEmpty()
        return when {
            key.contains("beat_sold") -> s.sold.of(arabic)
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
}
