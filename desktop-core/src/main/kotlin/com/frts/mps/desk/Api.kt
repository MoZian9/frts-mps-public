package com.frts.mps.desk

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

/** The desktop side of the same backend the phones talk to. */
class Api {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()
    private val json = "application/json; charset=utf-8".toMediaType()

    val base: String = Config.SUPABASE_URL.trim().trimEnd('/')
    val configured: Boolean get() = base.isNotBlank() && Config.SUPABASE_ANON_KEY.isNotBlank()

    private fun build(path: String, body: String?, token: String?): Request {
        val b = Request.Builder()
            .url(base + path)
            .addHeader("apikey", Config.SUPABASE_ANON_KEY)
            .addHeader("Authorization", "Bearer " + (token ?: Config.SUPABASE_ANON_KEY))
            .addHeader("Content-Type", "application/json")
        return if (body == null) b.get().build() else b.post(body.toRequestBody(json)).build()
    }

    fun rpc(name: String, args: JSONObject, token: String? = null): JSONObject {
        if (!configured) throw ApiException(0, "not_configured")
        client.newCall(build("/rest/v1/rpc/$name", args.toString(), token)).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, text.take(300))
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }
}

fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key, "")
