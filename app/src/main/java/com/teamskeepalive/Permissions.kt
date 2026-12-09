package com.teamskeepalive

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** Every permission / system setting the app depends on, shared by the dashboard and Settings. */
object Permissions {

    class Item(
        val key: String,
        val title: Int,
        val description: Int,
        /** true = allowed, false = not allowed, null = cannot be detected (check by hand). */
        val granted: (Context) -> Boolean?,
        /** Settings page to open; null for the runtime notification permission on Android 13+. */
        val intent: (Context) -> Intent?,
    )

    private fun pkg(ctx: Context) = Uri.parse("package:${ctx.packageName}")

    fun items(ctx: Context): List<Item> = buildList {
        add(Item(
            K.PERM_NOTIFICATIONS, R.string.perm_notifications, R.string.perm_notifications_desc,
            { Notifs.canPost(it) },
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifs.canPost(it)) null
                else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, it.packageName)
            }
        ))
        add(Item(
            K.PERM_BATTERY, R.string.perm_battery, R.string.perm_battery_desc,
            { it.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(it.packageName) },
            {
                val pm = it.getSystemService(PowerManager::class.java)
                if (pm.isIgnoringBatteryOptimizations(it.packageName)) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg(it))
            }
        ))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Item(
                K.PERM_EXACT_ALARM, R.string.perm_exact_alarm, R.string.perm_exact_alarm_desc,
                { TickScheduler.canExact(it) },
                { Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg(it)) }
            ))
        }
        add(Item(
            K.PERM_LISTENER, R.string.perm_listener, R.string.perm_listener_desc,
            { NotificationManagerCompat.getEnabledListenerPackages(it).contains(it.packageName) },
            { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        ))
        add(Item(
            K.PERM_OVERLAY, R.string.perm_overlay, R.string.perm_overlay_desc,
            { Settings.canDrawOverlays(it) },
            { Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg(it)) }
        ))
        add(Item(
            K.TEAMS_SETTINGS, R.string.teams_settings, R.string.teams_settings_summary,
            { if (TeamsApp.isInstalled(it)) null else false },
            {
                if (TeamsApp.isInstalled(it))
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${TeamsApp.PACKAGE}"))
                else Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${TeamsApp.PACKAGE}"))
            }
        ))
        add(Item(
            K.APP_SETTINGS, R.string.app_settings, R.string.app_settings_summary,
            { null },
            { Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg(it)) }
        ))
    }
}
