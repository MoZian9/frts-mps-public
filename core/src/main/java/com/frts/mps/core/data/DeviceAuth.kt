package com.frts.mps.core.data

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * A real Supabase identity for this install, so the server can decide what it is
 * allowed to listen to instead of trusting a topic name.
 *
 * The app signs in anonymously, keeps the token, and renews it before it expires.
 * Nothing about who the user is comes from the app: the identity is the one the
 * auth server issued, and the binding to a device or an admin account happens
 * server-side against that identity.
 */
object DeviceAuth {
    private const val PREFS = "frts_auth"
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun post(url: String, body: String, anon: String): JSONObject? = runCatching {
        val req = Request.Builder()
            .url(url)
            .addHeader("apikey", anon)
            .addHeader("Authorization", "Bearer $anon")
            .addHeader("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@runCatching null
            JSONObject(res.body?.string().orEmpty())
        }
    }.getOrNull()

    /** The token to use right now, signing in or renewing only when needed. */
    fun token(ctx: Context, api: Api): String? {
        val p = prefs(ctx)
        val access = p.getString("access", null)
        val expiresAt = p.getLong("expires_at", 0L)
        if (!access.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000L) return access

        val refresh = p.getString("refresh", null)
        if (!refresh.isNullOrBlank()) {
            val r = post(
                api.realtimeBase() + "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", refresh).toString(),
                api.anonKey()
            )
            if (r != null) return save(ctx, r)
        }
        val fresh = post(api.realtimeBase() + "/auth/v1/signup", "{}", api.anonKey()) ?: return null
        return save(ctx, fresh)
    }

    private fun save(ctx: Context, body: JSONObject): String? {
        val access = body.optString("access_token").ifBlank { return null }
        val expiresIn = body.optLong("expires_in", 3600L)
        prefs(ctx).edit()
            .putString("access", access)
            .putString("refresh", body.optString("refresh_token"))
            .putLong("expires_at", System.currentTimeMillis() + expiresIn * 1000L)
            .apply()
        return access
    }
}
