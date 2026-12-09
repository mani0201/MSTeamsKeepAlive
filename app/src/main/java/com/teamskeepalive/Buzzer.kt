package com.teamskeepalive

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Vibrates the phone N times (pulse, pause, pulse …). */
object Buzzer {
    private const val GAP_MS = 300L

    fun vibrate(ctx: Context, times: Int, pulseMs: Long, strong: Boolean) {
        if (times <= 0) return
        val v = vibrator(ctx) ?: return
        if (!v.hasVibrator()) return

        // timings: [delay, on, off, on, off, on …]
        val timings = LongArray(times * 2) { i ->
            when {
                i == 0 -> 0L
                i % 2 == 1 -> pulseMs
                else -> GAP_MS
            }
        }
        val effect = if (v.hasAmplitudeControl()) {
            val amps = IntArray(timings.size) { i -> if (i % 2 == 1) 255 else 0 }
            VibrationEffect.createWaveform(timings, amps, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val usage = if (strong) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_COMMUNICATION_REQUEST
            v.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else {
            val usage = if (strong) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(usage).build())
        }
    }

    private fun vibrator(ctx: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
}
