package com.teamskeepalive

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/**
 * Applies setting changes wherever they come from (dashboard switches or the Settings screen):
 * starts/stops the service and runs a fresh tick when something relevant changes.
 */
class App : Application(), SharedPreferences.OnSharedPreferenceChangeListener {

    override fun onCreate() {
        super.onCreate()
        PreferenceManager.setDefaultValues(this, R.xml.preferences, false)
        Notifs.ensureChannels(this)
        // The Application lives as long as the process, so it holds the listener strongly.
        Prefs(this).sp.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        val p = Prefs(this)
        when (key) {
            K.SERVICE_ENABLED ->
                if (p.serviceEnabled) KeepAliveService.start(this) else KeepAliveService.stop(this)
            // Restarting re-reads the interval / wake-lock setting and runs a tick at once.
            K.INTERVAL, K.HOLD_WAKELOCK -> if (p.serviceEnabled) KeepAliveService.start(this)
            K.PRESENCE_ENABLED, K.PRESENCE_AVAIL, K.SCHEDULE_ENABLED, K.START_TIME, K.END_TIME,
            K.ACTIVE_DAYS, K.NUDGE_TEAMS, K.ALERT_SOURCE, K.ALERTS_ENABLED ->
                if (p.serviceEnabled) KeepAliveWorker.trigger(this)
        }
    }
}
