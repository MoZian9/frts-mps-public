package com.frts.mps.desk

import org.json.JSONObject
import java.io.File

/** Small local state per app: the studio token, the device key, the language. */
class Store(app: String) {
    private val dir = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "FRTS MPS")
    private val file = File(dir, "$app.json")
    private var data: JSONObject = runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() }

    fun get(key: String): String = if (data.isNull(key)) "" else data.optString(key, "")

    fun put(key: String, value: String) {
        data.put(key, value)
        dir.mkdirs()
        file.writeText(data.toString())
    }
}
