package com.frts.mps.core.data

import org.json.JSONObject

/**
 * A string field that is never the word "null" and never blank when the value
 * is missing. org.json turns a JSON null into the text "null", which is how a
 * null ends up on screen if you ask it directly.
 */
fun JSONObject.str(key: String): String {
    val v = opt(key) ?: return ""
    if (v === JSONObject.NULL) return ""
    val s = v.toString().trim()
    return if (s.equals("null", ignoreCase = true)) "" else s
}
