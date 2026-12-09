package com.teamskeepalive

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** The configuration menu. Changes are applied by [App] (service start/stop, fresh tick). */
class SettingsFragment : PreferenceFragmentCompat(), SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var prefs: Prefs
    private var signInDialog: AlertDialog? = null
    private var signInCancel: AtomicBoolean? = null

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshAll() }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.preferences, rootKey)
        prefs = Prefs(requireContext())

        listOf(K.START_TIME, K.END_TIME).forEach { key ->
            findPreference<Preference>(key)?.setOnPreferenceChangeListener { _, v ->
                (Schedule.parseTime(v as String) != null).also { ok ->
                    if (!ok) toast(getString(R.string.bad_time))
                }
            }
        }
        findPreference<SwitchPreferenceCompat>(K.SERVICE_ENABLED)?.setOnPreferenceChangeListener { _, v ->
            if (v == true && !Notifs.canPost(requireContext())) requestNotifications()
            true
        }

        click(K.GRAPH_SIGNIN) { if (GraphClient(requireContext()).isSignedIn) confirmSignOut() else signIn() }
        click(K.TEST_ALL) { AlertManager.test(requireContext(), addressed = false) }
        click(K.TEST_ADDRESSED) { AlertManager.test(requireContext(), addressed = true) }
        click(K.ALERT_SOUND) {
            open(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Notifs.CH_ALERTS)
            )
        }
        Permissions.items(requireContext()).forEach { item ->
            click(item.key) {
                val intent = item.intent(requireContext())
                if (intent == null) requestNotifications() else open(intent)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        prefs.state.sp.registerOnSharedPreferenceChangeListener(this)
        refreshAll()
    }

    override fun onPause() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        prefs.state.sp.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    override fun onDestroy() {
        signInCancel?.set(true)
        signInDialog?.dismiss()
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == K.SERVICE_ENABLED) {
            findPreference<SwitchPreferenceCompat>(K.SERVICE_ENABLED)?.let {
                if (it.isChecked != prefs.serviceEnabled) it.isChecked = prefs.serviceEnabled
            }
        }
        refreshAll()
    }

    // ---- Summaries ---------------------------------------------------------------------------

    private fun refreshAll() {
        val ctx = context ?: return

        findPreference<Preference>(K.GRAPH_SIGNIN)?.apply {
            if (GraphClient(ctx).isSignedIn) {
                title = getString(R.string.sign_out)
                summary = getString(R.string.signed_in_as, prefs.state.userName ?: "Microsoft 365 user")
            } else {
                title = getString(R.string.sign_in)
                summary = getString(
                    if (prefs.clientId.isEmpty()) R.string.sign_in_need_client else R.string.sign_in_summary
                )
            }
        }

        Permissions.items(ctx).forEach { item ->
            findPreference<Preference>(item.key)?.summary = getString(item.description) + "\n" + getString(
                when (item.granted(ctx)) {
                    true -> R.string.allowed
                    false -> R.string.not_allowed_tap
                    null -> R.string.check_manually
                }
            )
        }
        findPreference<Preference>(K.PERM_EXACT_ALARM)?.isVisible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        val overlay = Settings.canDrawOverlays(ctx)
        findPreference<SwitchPreferenceCompat>(K.NUDGE_TEAMS)?.apply {
            isEnabled = overlay || isChecked
            summary = getString(if (overlay) R.string.nudge_summary else R.string.nudge_needs_overlay)
        }
        findPreference<Preference>(K.TEST_ALL)?.summary =
            getString(R.string.test_all_summary, prefs.vibrateAllCount)
        findPreference<Preference>(K.TEST_ADDRESSED)?.summary =
            getString(R.string.test_addressed_summary, prefs.vibrateAddressedCount)
    }

    // ---- Microsoft 365 sign-in (FR-4) ----------------------------------------------------------

    private fun signIn() {
        val ctx = requireContext().applicationContext
        if (prefs.clientId.isEmpty()) {
            toast(getString(R.string.sign_in_need_client)); return
        }
        val cancel = AtomicBoolean(false).also { signInCancel = it }
        thread(name = "device-code") {
            val graph = GraphClient(ctx)
            try {
                val dc = graph.startDeviceCode()
                ui { showCodeDialog(dc, cancel) }
                graph.pollForToken(dc, cancel)
                ui {
                    signInDialog?.dismiss()
                    toast(getString(R.string.signed_in_as, prefs.state.userName ?: ""))
                    if (prefs.serviceEnabled) KeepAliveWorker.trigger(ctx)
                    refreshAll()
                }
            } catch (e: Exception) {
                ui {
                    signInDialog?.dismiss()
                    if (!cancel.get()) {
                        MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.sign_in_failed)
                            .setMessage(e.message ?: e.javaClass.simpleName)
                            .setPositiveButton(android.R.string.ok, null)
                            .show()
                    }
                }
            }
        }
    }

    private fun showCodeDialog(dc: GraphClient.DeviceCode, cancel: AtomicBoolean) {
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sign_in_title)
            .setMessage(getString(R.string.sign_in_steps, dc.verificationUri, dc.userCode))
            .setPositiveButton(R.string.copy_and_open, null)
            .setNegativeButton(android.R.string.cancel) { _, _ -> cancel.set(true) }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val cm = requireContext().getSystemService(ClipboardManager::class.java)
                cm.setPrimaryClip(ClipData.newPlainText("Microsoft sign-in code", dc.userCode))
                open(Intent(Intent.ACTION_VIEW, Uri.parse(dc.verificationUri)))
            }
        }
        signInDialog = dialog
        dialog.show()
    }

    private fun confirmSignOut() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.sign_out)
            .setMessage(R.string.sign_out_confirm)
            .setPositiveButton(R.string.sign_out) { _, _ ->
                val ctx = requireContext().applicationContext
                KeepAliveWorker.runOnWorker {
                    GraphClient(ctx).signOut()
                    Metrics.event(ctx, "Signed out")
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ---- Helpers -----------------------------------------------------------------------------

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifs.canPost(requireContext())) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            open(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
            )
        }
    }

    private fun click(key: String, action: () -> Unit) {
        findPreference<Preference>(key)?.setOnPreferenceClickListener { action(); true }
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            toast(getString(R.string.cannot_open_settings))
        }
    }

    private fun ui(block: () -> Unit) {
        activity?.runOnUiThread { if (isAdded) block() }
    }

    private fun toast(msg: String) = Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show()
}
