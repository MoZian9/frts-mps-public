package com.frts.mps.core.data

import android.content.Context
import java.util.UUID

/** What the phone remembers about itself and about the admin who signed in. */
class Session(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("frts_session", Context.MODE_PRIVATE)

    /** The device key is the client's whole identity: no login, no account. */
    fun deviceKey(): String {
        val existing = prefs.getString("device_key", null)
        if (!existing.isNullOrBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString("device_key", fresh).apply()
        return fresh
    }

    var phone: String?
        get() = prefs.getString("phone", null)
        set(v) = prefs.edit().putString("phone", v).apply()

    var arabic: Boolean
        get() = prefs.getBoolean("arabic", true)
        set(v) = prefs.edit().putBoolean("arabic", v).apply()

    /** Light is the default; the dark scheme is the same palette on a dark ground. */
    var darkTheme: Boolean
        get() = prefs.getBoolean("dark_theme", false)
        set(v) = prefs.edit().putBoolean("dark_theme", v).apply()

    var adminToken: String?
        get() = prefs.getString("admin_token", null)
        set(v) = prefs.edit().putString("admin_token", v).apply()

    var adminName: String?
        get() = prefs.getString("admin_name", null)
        set(v) = prefs.edit().putString("admin_name", v).apply()

    /** Set when the other admin is signed in at the same time. */
    var otherAdmin: String?
        get() = prefs.getString("other_admin", null)
        set(v) = prefs.edit().putString("other_admin", v).apply()

    var notificationsAsked: Boolean
        get() = prefs.getBoolean("notifications_asked", false)
        set(v) = prefs.edit().putBoolean("notifications_asked", v).apply()
}
