package com.frts.mps.core.data

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The live channel: the other side's app broadcasts the moment something
 * changes, and this listens for it on a topic only that conversation knows.
 *
 * A topic is the device key (a secret handed to one phone) or the studio's own
 * topic for the admin side. Nothing is read through it: the event carries an id,
 * and the app pulls the actual row through the same guarded call it always used.
 */
class Realtime(
    private val socketUrl: String,
    private val anonKey: String,
    private val topic: String,
    private val accessToken: String? = null,
    private val onEvent: () -> Unit,
) {
    private val http = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private var socket: WebSocket? = null
    private val ref = AtomicInteger(0)

    @Volatile
    var connected: Boolean = false
        private set

    private fun send(o: JSONObject) {
        runCatching { socket?.send(o.toString()) }
    }

    fun start() {
        if (socket != null) return
        val url = socketUrl.replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://") + "/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                ws.send(
                    JSONObject()
                        .put("topic", "realtime:$topic")
                        .put("event", "phx_join")
                        .put("ref", ref.incrementAndGet().toString())
                        .put(
                            "payload",
                            JSONObject()
                                .put("config", JSONObject()
                                    // Private: the server checks the token below
                                    // against the topic before it lets us listen.
                                    .put("private", true)
                                    .put("broadcast", JSONObject().put("self", false))
                                    .put("presence", JSONObject().put("key", ""))
                                    .put("postgres_changes", org.json.JSONArray()))
                                .put("access_token", accessToken ?: "")
                        ).toString()
                )
            }

            override fun onMessage(ws: WebSocket, text: String) {
                val o = runCatching { JSONObject(text) }.getOrNull() ?: return
                when (o.optString("event")) {
                    "phx_reply" -> {
                        val status = o.optJSONObject("payload")?.optString("status")
                        connected = status == "ok"
                    }
                    "phx_error", "phx_close" -> connected = false
                    else -> if (o.optString("topic").startsWith("realtime:$topic")) onEvent()
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                connected = false
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                connected = false
            }
        })
    }

    fun stop() {
        connected = false
        runCatching { socket?.close(1000, null) }
        socket = null
    }
}

/** Tells the other side something changed. Best effort: the app also refreshes. */
object RealtimePush {
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).build()

    fun broadcast(base: String, anonKey: String, topic: String, event: String, payload: JSONObject = JSONObject(), accessToken: String? = null) {
        // Two attempts: a single lost call would leave the other side waiting for
        // its safety-net pull.
        repeat(2) { attempt ->
        runCatching {
            val body = JSONObject()
                .put("messages", org.json.JSONArray().put(
                    JSONObject().put("topic", topic).put("event", event).put("payload", payload)
                ))
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url(base + "/realtime/v1/api/broadcast")
                .addHeader("apikey", anonKey)
                .addHeader("Authorization", "Bearer " + (accessToken ?: anonKey))
                .post(body)
                .build()
            http.newCall(req).execute().use { res ->
                if (res.isSuccessful) return
            }
        }
        if (attempt == 0) Thread.sleep(800)
        }
    }
}
