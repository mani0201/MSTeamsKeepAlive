package com.teamskeepalive

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/** Preference keys used by res/xml/preferences.xml and by code. */
object K {
    const val SERVICE_ENABLED = "service_enabled"
    const val INTERVAL = "interval_minutes"
    const val SCHEDULE_ENABLED = "schedule_enabled"
    const val START_TIME = "start_time"
    const val END_TIME = "end_time"
    const val ACTIVE_DAYS = "active_days"
    const val HOLD_WAKELOCK = "hold_wakelock"

    const val CLIENT_ID = "client_id"
    const val TENANT = "tenant"
    const val GRAPH_SIGNIN = "graph_signin"
    const val PRESENCE_ENABLED = "presence_enabled"
    const val PRESENCE_AVAIL = "presence_availability"

    const val ALERTS_ENABLED = "alerts_enabled"
    const val ALERT_SOURCE = "alert_source"
    const val ALERT_ALL = "alert_all"
    const val VIB_ALL_COUNT = "vibrate_all_count"
    const val ALERT_ADDRESSED = "alert_addressed"
    const val VIB_ADDR_COUNT = "vibrate_addressed_count"
    const val VIB_PULSE = "vibrate_pulse_ms"
    const val VIB_STRONG = "vibrate_strong"
    const val POPUP_MODE = "popup_mode"
    const val KEYWORDS = "keywords"
    const val INSISTENT = "alert_insistent"
    const val ALERTS_FOLLOW_SCHEDULE = "alerts_follow_schedule"
    const val ALERT_SOUND = "alert_sound"
    const val TEST_ALL = "test_all"
    const val TEST_ADDRESSED = "test_addressed"

    const val NUDGE_TEAMS = "nudge_teams"

    const val PERM_NOTIFICATIONS = "perm_notifications"
    const val PERM_BATTERY = "perm_battery"
    const val PERM_EXACT_ALARM = "perm_exact_alarm"
    const val PERM_LISTENER = "perm_listener"
    const val PERM_OVERLAY = "perm_overlay"
    const val APP_SETTINGS = "app_settings"
    const val TEAMS_SETTINGS = "teams_settings"
}

/** User-editable settings (written by the settings screen). */
class Prefs(context: Context) {
    private val ctx = context.applicationContext
    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(ctx)
    val state = State(ctx)

    var serviceEnabled: Boolean
        get() = sp.getBoolean(K.SERVICE_ENABLED, false)
        set(v) = sp.edit { putBoolean(K.SERVICE_ENABLED, v) }

    val intervalMinutes: Int get() = sp.getString(K.INTERVAL, "3")?.toIntOrNull()?.coerceAtLeast(1) ?: 3
    val scheduleEnabled: Boolean get() = sp.getBoolean(K.SCHEDULE_ENABLED, false)
    val startTime: String get() = sp.getString(K.START_TIME, "09:00") ?: "09:00"
    val endTime: String get() = sp.getString(K.END_TIME, "18:00") ?: "18:00"
    val activeDays: Set<String> get() = sp.getStringSet(K.ACTIVE_DAYS, DEFAULT_DAYS) ?: DEFAULT_DAYS
    val holdWakeLock: Boolean get() = sp.getBoolean(K.HOLD_WAKELOCK, false)

    val clientId: String get() = sp.getString(K.CLIENT_ID, "")?.trim().orEmpty()
    val tenant: String get() = sp.getString(K.TENANT, "")?.trim().orEmpty().ifEmpty { "organizations" }
    val presenceEnabled: Boolean get() = sp.getBoolean(K.PRESENCE_ENABLED, true)
    val presenceAvailability: String get() = sp.getString(K.PRESENCE_AVAIL, "Available") ?: "Available"

    val alertsEnabled: Boolean get() = sp.getBoolean(K.ALERTS_ENABLED, true)
    /** "device", "graph" or "both" */
    val alertSource: String get() = sp.getString(K.ALERT_SOURCE, "device") ?: "device"
    /** Alert (vibrate) on every new Teams message. */
    val alertAll: Boolean get() = sp.getBoolean(K.ALERT_ALL, true)
    val vibrateAllCount: Int get() = sp.getString(K.VIB_ALL_COUNT, "3")?.toIntOrNull() ?: 3
    /** Alert (vibrate) when a message is for the user: 1:1, @mention or keyword. */
    val alertAddressed: Boolean get() = sp.getBoolean(K.ALERT_ADDRESSED, true)
    val vibrateAddressedCount: Int get() = sp.getString(K.VIB_ADDR_COUNT, "5")?.toIntOrNull() ?: 5
    val vibratePulseMs: Long get() = sp.getString(K.VIB_PULSE, "450")?.toLongOrNull() ?: 450L
    /** Use alarm-class vibration so it also buzzes on silent / Do Not Disturb. */
    val vibrateStrong: Boolean get() = sp.getBoolean(K.VIB_STRONG, false)
    /** "addressed", "all" or "never" */
    val popupMode: String get() = sp.getString(K.POPUP_MODE, "addressed") ?: "addressed"
    val keywords: List<String>
        get() = sp.getString(K.KEYWORDS, "").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val insistent: Boolean get() = sp.getBoolean(K.INSISTENT, false)
    val alertsFollowSchedule: Boolean get() = sp.getBoolean(K.ALERTS_FOLLOW_SCHEDULE, false)

    val nudgeTeams: Boolean get() = sp.getBoolean(K.NUDGE_TEAMS, false)

    /** Teams notifications on this phone are read (also counted in metrics when alerts are off). */
    val deviceSource: Boolean get() = alertSource == "device" || alertSource == "both"
    val graphAlerts: Boolean get() = alertsEnabled && (alertSource == "graph" || alertSource == "both")

    companion object {
        /** ISO day numbers: 1 = Monday … 7 = Sunday. */
        val DEFAULT_DAYS = setOf("1", "2", "3", "4", "5")
    }
}

/** Internal runtime state and tokens, kept apart from the settings and never backed up. */
class State(context: Context) {
    val sp: SharedPreferences = context.getSharedPreferences("state", Context.MODE_PRIVATE)

    var accessToken: String?
        get() = sp.getString("access_token", null)
        set(v) = sp.edit { putString("access_token", v) }
    var accessTokenExpiry: Long
        get() = sp.getLong("access_token_expiry", 0)
        set(v) = sp.edit { putLong("access_token_expiry", v) }
    var refreshToken: String?
        get() = sp.getString("refresh_token", null)
        set(v) = sp.edit { putString("refresh_token", v) }
    var userId: String?
        get() = sp.getString("user_id", null)
        set(v) = sp.edit { putString("user_id", v) }
    var userName: String?
        get() = sp.getString("user_name", null)
        set(v) = sp.edit { putString("user_name", v) }

    var presenceWasSet: Boolean
        get() = sp.getBoolean("presence_was_set", false)
        set(v) = sp.edit { putBoolean("presence_was_set", v) }
    var messageWatermark: Long
        get() = sp.getLong("message_watermark", 0)
        set(v) = sp.edit { putLong("message_watermark", v) }
    var lastTick: Long
        get() = sp.getLong("last_tick", 0)
        set(v) = sp.edit { putLong("last_tick", v) }
    var nextTick: Long
        get() = sp.getLong("next_tick", 0)
        set(v) = sp.edit { putLong("next_tick", v) }
    var lastStatus: String
        get() = sp.getString("last_status", "") ?: ""
        set(v) = sp.edit { putString("last_status", v) }

    fun clearAccount() = sp.edit {
        remove("access_token"); remove("access_token_expiry"); remove("refresh_token")
        remove("user_id"); remove("user_name"); remove("message_watermark"); remove("presence_was_set")
    }
}
