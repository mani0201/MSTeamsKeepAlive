package com.teamskeepalive

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/** Helpers for the Microsoft Teams app itself (FR-7). */
object TeamsApp {
    const val PACKAGE = "com.microsoft.teams"

    fun launchIntent(ctx: Context): Intent? = ctx.packageManager.getLaunchIntentForPackage(PACKAGE)

    fun isInstalled(ctx: Context): Boolean = launchIntent(ctx) != null

    /**
     * Brings Teams to the foreground, but only when the screen is on and unlocked and the app may
     * draw over other apps (Android blocks background activity starts otherwise).
     */
    fun nudgeIfPossible(ctx: Context) {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        if (!pm.isInteractive || km.isKeyguardLocked) return
        if (!Settings.canDrawOverlays(ctx)) return
        val intent = launchIntent(ctx) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Teams nudge blocked", e)
        }
    }
}
