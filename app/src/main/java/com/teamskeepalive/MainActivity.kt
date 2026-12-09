package com.teamskeepalive

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.DateFormat
import java.time.LocalTime
import java.util.Date

/** Dashboard: big ON/OFF, presence, today's metrics, quick switches, permissions, tests, activity log. */
class MainActivity : AppCompatActivity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: Prefs

    private lateinit var statusBig: TextView
    private lateinit var statusDetail: TextView
    private lateinit var statusLast: TextView
    private lateinit var switchService: MaterialSwitch
    private lateinit var presenceValue: TextView
    private lateinit var accountValue: TextView
    private lateinit var btnAccount: MaterialButton
    private lateinit var hourly: HourlyBarsView
    private lateinit var lastMessage: TextView
    private lateinit var testSummary: TextView
    private lateinit var activityList: LinearLayout
    private lateinit var permTitle: TextView

    private class Tile(val value: TextView, val sub: TextView)
    private val tiles = mutableMapOf<String, Tile>()

    private class ToggleRow(val key: String, val default: Boolean, val state: TextView, val switch: MaterialSwitch)
    private val toggles = mutableListOf<ToggleRow>()

    private class PermRow(val item: Permissions.Item, val status: TextView, val button: MaterialButton)
    private val permRows = mutableListOf<PermRow>()

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 20_000)
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) openSafely(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
            )
            refresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        statusBig = findViewById(R.id.statusBig)
        statusDetail = findViewById(R.id.statusDetail)
        statusLast = findViewById(R.id.statusLast)
        switchService = findViewById(R.id.switchService)
        presenceValue = findViewById(R.id.presenceValue)
        accountValue = findViewById(R.id.accountValue)
        btnAccount = findViewById(R.id.btnAccount)
        hourly = findViewById(R.id.hourly)
        lastMessage = findViewById(R.id.lastMessage)
        testSummary = findViewById(R.id.testSummary)
        activityList = findViewById(R.id.activityList)
        permTitle = findViewById(R.id.permTitle)

        switchService.setOnCheckedChangeListener { _, on ->
            if (on == prefs.serviceEnabled) return@setOnCheckedChangeListener
            if (on && !Notifs.canPost(this)) requestNotifications()
            prefs.serviceEnabled = on // App reacts: starts / stops the service
        }
        btnAccount.setOnClickListener { openSettings() }
        findViewById<MaterialButton>(R.id.btnTestAll).setOnClickListener { AlertManager.test(this, addressed = false) }
        findViewById<MaterialButton>(R.id.btnTestMe).setOnClickListener { AlertManager.test(this, addressed = true) }

        buildTiles()
        buildToggles()
        buildPermissions()
    }

    override fun onResume() {
        super.onResume()
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        prefs.state.sp.registerOnSharedPreferenceChangeListener(this)
        Metrics.sp(this).registerOnSharedPreferenceChangeListener(this)
        handler.post(ticker)
    }

    override fun onPause() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        prefs.state.sp.unregisterOnSharedPreferenceChangeListener(this)
        Metrics.sp(this).unregisterOnSharedPreferenceChangeListener(this)
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        // Several keys change together; coalesce into one refresh.
        handler.removeCallbacks(refreshSoon)
        handler.postDelayed(refreshSoon, 150)
    }

    private val refreshSoon = Runnable { refresh() }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.dashboard, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_settings -> { openSettings(); true }
        R.id.action_reset -> {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.menu_reset_metrics)
                .setMessage(R.string.reset_metrics_confirm)
                .setPositiveButton(R.string.reset) { _, _ -> Metrics.reset(this); refresh() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    // ---- Build once --------------------------------------------------------------------------

    private fun buildTiles() {
        val grid = findViewById<GridLayout>(R.id.metricsGrid)
        val gap = (6 * resources.displayMetrics.density).toInt()
        listOf(
            "checks" to R.string.m_checks,
            "presence" to R.string.m_presence,
            "messages" to R.string.m_messages,
            "addressed" to R.string.m_addressed,
            "alerts" to R.string.m_alerts,
            "uptime" to R.string.m_uptime,
        ).forEach { (key, label) ->
            val v = layoutInflater.inflate(R.layout.item_metric, grid, false)
            v.findViewById<TextView>(R.id.metricLabel).setText(label)
            v.layoutParams = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply { width = 0; setMargins(gap, gap, gap, gap) }
            grid.addView(v)
            tiles[key] = Tile(v.findViewById(R.id.metricValue), v.findViewById(R.id.metricSub))
        }
    }

    private fun buildToggles() {
        val box = findViewById<LinearLayout>(R.id.quickControls)
        listOf(
            Triple(K.PRESENCE_ENABLED, R.string.presence_enabled, R.string.t_presence) to true,
            Triple(K.ALERTS_ENABLED, R.string.alerts_enabled, R.string.t_alerts) to true,
            Triple(K.ALERT_ALL, R.string.alert_all, R.string.t_alert_all) to true,
            Triple(K.ALERT_ADDRESSED, R.string.alert_addressed, R.string.t_alert_addressed) to true,
            Triple(K.VIB_STRONG, R.string.vibrate_strong, R.string.t_vibrate_strong) to false,
            Triple(K.SCHEDULE_ENABLED, R.string.schedule_enabled, R.string.t_schedule) to false,
            Triple(K.INSISTENT, R.string.insistent, R.string.t_insistent) to false,
            Triple(K.NUDGE_TEAMS, R.string.nudge, R.string.t_nudge) to false,
        ).forEach { (spec, default) ->
            val (key, title, summary) = spec
            val v = layoutInflater.inflate(R.layout.item_toggle, box, false)
            v.findViewById<TextView>(R.id.toggleTitle).setText(title)
            v.findViewById<TextView>(R.id.toggleSummary).setText(summary)
            val sw = v.findViewById<MaterialSwitch>(R.id.toggleSwitch)
            val row = ToggleRow(key, default, v.findViewById(R.id.toggleState), sw)
            sw.setOnCheckedChangeListener { _, on ->
                if (on != prefs.sp.getBoolean(key, default)) prefs.sp.edit { putBoolean(key, on) }
            }
            v.setOnClickListener { sw.toggle() }
            box.addView(v)
            toggles += row
        }
    }

    private fun buildPermissions() {
        val box = findViewById<LinearLayout>(R.id.permissionList)
        Permissions.items(this).forEach { item ->
            val v = layoutInflater.inflate(R.layout.item_permission, box, false)
            v.findViewById<TextView>(R.id.permName).setText(item.title)
            v.findViewById<TextView>(R.id.permDesc).setText(item.description)
            val row = PermRow(item, v.findViewById(R.id.permStatus), v.findViewById(R.id.permButton))
            row.button.setOnClickListener { openPermission(item) }
            box.addView(v)
            permRows += row
        }
    }

    // ---- Refresh -----------------------------------------------------------------------------

    private fun refresh() {
        val st = prefs.state
        val m = Metrics.snapshot(this)
        val on = prefs.serviceEnabled && KeepAliveService.running
        val onColor = ContextCompat.getColor(this, R.color.status_on)
        val offColor = ContextCompat.getColor(this, R.color.status_off)
        val unknownColor = ContextCompat.getColor(this, R.color.status_unknown)

        // Hero
        if (switchService.isChecked != prefs.serviceEnabled) switchService.isChecked = prefs.serviceEnabled
        statusBig.setText(if (on) R.string.on else R.string.off)
        statusBig.setTextColor(if (on) onColor else offColor)
        statusDetail.text = when {
            !prefs.serviceEnabled -> getString(R.string.d_stopped)
            !on -> getString(R.string.d_starting)
            !Schedule.isActiveNow(prefs) -> getString(R.string.d_paused, prefs.startTime, prefs.endTime)
            else -> getString(R.string.d_running, prefs.intervalMinutes)
        }
        statusLast.text = buildString {
            append(getString(R.string.d_last_check, time(st.lastTick)))
            if (on && st.nextTick > 0) {
                val mins = ((st.nextTick - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
                append(" · ").append(if (mins == 0L) getString(R.string.d_next_now) else getString(R.string.d_next_in, mins))
            }
            if (st.lastStatus.isNotEmpty()) append("\n").append(st.lastStatus)
        }

        // Presence
        val signedIn = GraphClient(this).isSignedIn
        presenceValue.text = when {
            !signedIn -> getString(R.string.p_not_connected)
            !prefs.presenceEnabled -> getString(R.string.p_off)
            st.presenceWasSet -> presenceLabel(prefs.presenceAvailability)
            else -> getString(R.string.p_waiting)
        }
        presenceValue.setTextColor(if (signedIn && st.presenceWasSet) onColor else unknownColor)
        accountValue.text = if (signedIn) getString(R.string.signed_in_as, st.userName ?: "") else getString(R.string.p_sign_in_hint)
        btnAccount.setText(if (signedIn) R.string.account else R.string.sign_in_short)

        // Tiles
        tiles["checks"]?.set(m.checks, getString(R.string.m_total, m.checksTotal))
        tiles["presence"]?.set(m.presenceOk, getString(R.string.m_errors, m.errors))
        tiles["messages"]?.set(m.messages, getString(R.string.m_total, m.messagesTotal))
        tiles["addressed"]?.set(m.addressed, getString(R.string.m_total, m.addressedTotal))
        tiles["alerts"]?.set(m.alerts, getString(R.string.m_vibrations, prefs.vibrateAllCount, prefs.vibrateAddressedCount))
        tiles["uptime"]?.let {
            if (m.startedAt > 0 && on) {
                it.value.text = duration(System.currentTimeMillis() - m.startedAt)
                it.sub.text = getString(R.string.m_since, time(m.startedAt))
            } else {
                it.value.text = "–"; it.sub.text = getString(R.string.d_stopped_short)
            }
        }

        // Chart
        hourly.values = m.hourly
        hourly.currentHour = LocalTime.now().hour
        lastMessage.text = if (m.lastMessageAt > 0)
            getString(R.string.last_message, m.lastMessageFrom ?: "?", time(m.lastMessageAt))
        else getString(R.string.no_messages_yet)

        // Toggles
        toggles.forEach { r ->
            val value = prefs.sp.getBoolean(r.key, r.default)
            if (r.switch.isChecked != value) r.switch.isChecked = value
            r.state.setText(if (value) R.string.on else R.string.off)
            r.state.setTextColor(if (value) onColor else offColor)
        }

        // Permissions
        var missing = 0
        permRows.forEach { r ->
            val g = r.item.granted(this)
            when (g) {
                true -> { r.status.setText(R.string.allowed); r.status.setTextColor(onColor); r.button.setText(R.string.open) }
                false -> { r.status.setText(R.string.not_allowed); r.status.setTextColor(offColor); r.button.setText(R.string.allow); missing++ }
                null -> { r.status.setText(R.string.check_manually); r.status.setTextColor(unknownColor); r.button.setText(R.string.open) }
            }
        }
        permTitle.text = if (missing == 0) getString(R.string.dash_permissions_ok)
        else getString(R.string.dash_permissions_missing, missing)

        // Tests
        testSummary.text = getString(R.string.test_summary, prefs.vibrateAllCount, prefs.vibrateAddressedCount)

        // Activity
        while (activityList.childCount > 1) activityList.removeViewAt(1)
        if (m.events.isEmpty()) {
            activityList.addView(activityRow(getString(R.string.no_activity), null))
        } else {
            m.events.take(15).forEach { e ->
                val color = when (e.kind) {
                    "error" -> offColor
                    "addressed" -> onColor
                    else -> null
                }
                activityList.addView(activityRow("${time(e.time)}  ${e.text}", color))
            }
        }
    }

    private fun Tile.set(value: Int, subText: String) {
        this.value.text = value.toString()
        this.sub.text = subText
    }

    private fun activityRow(text: String, color: Int?): View = TextView(this).apply {
        this.text = text
        setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
        if (color != null) setTextColor(color)
        setPadding(0, (4 * resources.displayMetrics.density).toInt(), 0, 0)
    }

    private fun presenceLabel(v: String): String {
        val values = resources.getStringArray(R.array.presence_values)
        val names = resources.getStringArray(R.array.presence_entries)
        return names.getOrNull(values.indexOf(v)) ?: v
    }

    // ---- Actions -----------------------------------------------------------------------------

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun openPermission(item: Permissions.Item) {
        val intent = item.intent(this)
        if (intent == null) requestNotifications() else openSafely(intent)
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun openSafely(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.cannot_open_settings, Toast.LENGTH_LONG).show()
        }
    }

    // ---- Formatting --------------------------------------------------------------------------

    private fun time(ms: Long): String =
        if (ms == 0L) getString(R.string.never) else DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

    private fun duration(ms: Long): String {
        val mins = ms / 60_000
        val h = mins / 60
        val d = h / 24
        return when {
            d > 0 -> "${d}d ${h % 24}h"
            h > 0 -> "${h}h ${mins % 60}m"
            else -> "${mins}m"
        }
    }
}
