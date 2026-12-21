package com.frts.mps.core.data

import com.frts.mps.core.BuildConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, val key: String) : Exception("$code $key")

/**
 * The whole server surface: PostgREST calls for the functions, storage uploads,
 * and the one edge function that hands out short-lived links to private files.
 * The app holds only the anon key. There is no service key anywhere in it.
 */
class Api(
    private val base: String = BuildConfig.SUPABASE_URL,
    private val anon: String = BuildConfig.SUPABASE_ANON_KEY,
) {
    val configured: Boolean get() = base.isNotBlank() && anon.isNotBlank()

    private val json = "application/json".toMediaType()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    /**
     * The artist name, read from Spotify's own page so it matches exactly what
     * they publish. Null when the page cannot be read right now.
     */
    fun spotifyArtistName(id: String): String? = runCatching {
        val link = "https://open.spotify.com/artist/" + id
        val url = "https://open.spotify.com/oembed?url=" +
            java.net.URLEncoder.encode(link, "UTF-8")
        val req = Request.Builder().url(url).get().build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@use null
            val body = r.body?.string().orEmpty()
            org.json.JSONObject(body).optString("title").ifBlank { null }
        }
    }.getOrNull()

    /** The live channel needs the same host and key the rest of the app uses. */
    fun realtimeBase(): String = base
    fun anonKey(): String = anon

    private val uploadClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(600, TimeUnit.SECONDS)
        .build()

    private fun request(path: String, body: RequestBody?): Request.Builder =
        Request.Builder()
            .url(base.trimEnd('/') + path)
            .header("apikey", anon)
            .header("Authorization", "Bearer $anon")

    /** Calls one of the server functions and returns its JSON answer. */
    /** The same call, carrying the signed-in identity the server checks. */
    fun rpcAs(name: String, args: JSONObject, accessToken: String): JSONObject {
        if (!configured) throw ApiException(0, "not_configured")
        val req = request("/rest/v1/rpc/$name", args.toString().toRequestBody(json))
            .addHeader("Authorization", "Bearer $accessToken")
            .post(args.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(text))
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    fun rpc(name: String, args: JSONObject): JSONObject {
        if (!configured) throw ApiException(0, "not_configured")
        val req = request("/rest/v1/rpc/$name", args.toString().toRequestBody(json))
            .post(args.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(text))
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    fun rpcArray(name: String, args: JSONObject): JSONArray {
        if (!configured) throw ApiException(0, "not_configured")
        val req = request("/rest/v1/rpc/$name", null)
            .post(args.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(text))
            return if (text.isBlank()) JSONArray() else JSONArray(text)
        }
    }

    private fun messageOf(text: String): String = try {
        JSONObject(text).optString("message", text.take(200))
    } catch (e: Exception) {
        text.take(200)
    }

    /** Streams a file straight from disk, so a 200 MB track never sits in memory. */
    /**
     * Uploads one file. The server hands back a signed slot for this exact
     * object, so nothing here depends on a bucket policy and no key is baked in.
     */
    fun uploadFile(
        bucket: String, path: String, file: File, contentType: String,
        deviceKey: String? = null, token: String? = null,
    ) {
        val url = signedUploadUrl(bucket, path, deviceKey, token)
        val req = Request.Builder()
            .url(url)
            .header("Content-Type", contentType)
            .header("x-upsert", "true")
            .put(file.asRequestBody(contentType.toMediaType()))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(res.body?.string().orEmpty()))
        }
    }

    fun uploadBytes(
        bucket: String, path: String, bytes: ByteArray, contentType: String,
        deviceKey: String? = null, token: String? = null,
    ) {
        val url = signedUploadUrl(bucket, path, deviceKey, token)
        val req = Request.Builder()
            .url(url)
            .header("Content-Type", contentType)
            .header("x-upsert", "true")
            .put(bytes.toRequestBody(contentType.toMediaType()))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(res.body?.string().orEmpty()))
        }
    }

    private fun signedUploadUrl(bucket: String, path: String, deviceKey: String?, token: String?): String {
        if (!configured) throw ApiException(0, "not_configured")
        val body = JSONObject().put("action", "upload").put("path", "$bucket/$path")
        if (deviceKey != null) body.put("key", deviceKey)
        if (token != null) body.put("token", token)
        val req = request("/functions/v1/frts-file", null)
            .post(body.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(text))
            val url = JSONObject(text).optString("url")
            if (url.isBlank()) throw ApiException(0, "no_upload_slot")
            return url
        }
    }

    /** Removes one private file. Only an admin session may do this. */
    fun deleteFile(path: String, token: String) {
        if (!configured) throw ApiException(0, "not_configured")
        val body = JSONObject().put("action", "delete").put("path", path).put("token", token)
        val req = request("/functions/v1/frts-file", null)
            .post(body.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(res.body?.string().orEmpty()))
        }
    }

    /** A short-lived link to one private file, or a refusal. */
    fun sign(path: String, deviceKey: String? = null, token: String? = null, ttl: Int = 300): String {
        if (!configured) throw ApiException(0, "not_configured")
        val body = JSONObject().put("path", path).put("ttl", ttl)
        if (deviceKey != null) body.put("key", deviceKey)
        if (token != null) body.put("token", token)
        val req = request("/functions/v1/frts-file", null)
            .post(body.toString().toRequestBody(json))
            .build()
        uploadClient.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ApiException(res.code, messageOf(text))
            return JSONObject(text).optString("url")
        }
    }
}
