package com.kiosk.launcher.admin

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.util.Log

/**
 * Adaptive Low Battery Mode evaluator for Android kiosk UI motion, skeleton shimmer,
 * and non-essential timers. Default preference is [MODE_AUTO].
 */
object PowerModeManager {

    const val MODE_OFF = "off"
    const val MODE_AUTO = "auto"
    const val MODE_ON = "on"

    private const val PREFS_NAME = "kiosk_power_mode"
    private const val KEY_MODE = "power_mode_pref"
    private const val LOW_BATTERY_THRESHOLD_PCT = 20
    private const val TAG = "PowerModeManager"

    fun normalize(raw: String?): String = when (raw) {
        MODE_OFF, MODE_AUTO, MODE_ON -> raw
        else -> MODE_AUTO
    }

    fun getPreference(context: Context): String = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODE, MODE_AUTO)
    }.onFailure {
        Log.w(TAG, "Unable to read power mode preference: ${it.message}")
    }.getOrNull().let(::normalize)

    fun setPreference(context: Context, mode: String) {
        val clean = normalize(mode)
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MODE, clean)
                .apply()
        }.onFailure {
            Log.w(TAG, "Unable to save power mode preference: ${it.message}")
        }
    }

    fun isLowPower(context: Context): Boolean {
        val pref = getPreference(context)
        if (pref == MODE_ON) return true
        if (pref == MODE_OFF) return false

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return true

        val batteryIntent = runCatching {
            context.applicationContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
        }.onFailure {
            Log.w(TAG, "Unable to query battery state: ${it.message}")
        }.getOrNull() ?: return false

        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        if (level < 0 || scale <= 0 || charging) return false

        val pct = (level * 100) / scale
        return pct <= LOW_BATTERY_THRESHOLD_PCT
    }
}
