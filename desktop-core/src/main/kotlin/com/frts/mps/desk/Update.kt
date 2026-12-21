package com.frts.mps.desk

import org.json.JSONObject

data class Release(val versionCode: Int, val versionName: String, val url: String, val sha256: String)

/** The update check is per platform: a phone build is never offered to a PC. */
object Update {
    const val PLATFORM = "windows"

    fun check(api: Api, app: String, currentVersionCode: Int): Release? {
        val o = api.rpc(
            "frts_latest_release",
            JSONObject().put("p_app", app).put("p_platform", PLATFORM)
        )
        val vc = o.optInt("version_code", 0)
        val url = o.optString("apk_url")
        if (vc <= 0 || url.isBlank() || vc <= currentVersionCode) return null
        return Release(vc, o.optString("version_name"), url, o.optString("sha256"))
    }
}
