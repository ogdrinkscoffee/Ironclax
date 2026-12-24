package com.kiosk.launcher.ui

import android.content.Context
import android.content.res.Configuration
import com.kiosk.launcher.admin.HomeLayoutPolicy
import com.kiosk.launcher.data.KioskPreferences
import kotlin.math.roundToInt

/**
 * Applies proportional whole-app display scaling (`densityDpi` + `fontScale`) via a configuration
 * context override so typography, cards, paddings, icons, and buttons scale cohesively together.
 */
object AppScaleContextWrapper {

    fun wrap(base: Context): Context {
        val scale = readScale(base)
        if (scale == HomeLayoutPolicy.DEFAULT_APP_SCALE) return base
        val config = Configuration(base.resources.configuration)
        val baseDpi = config.densityDpi.takeIf { it > 0 } ?: base.resources.displayMetrics.densityDpi
        config.densityDpi = (baseDpi * scale).roundToInt().coerceAtLeast(120)
        config.fontScale = (config.fontScale * scale).coerceIn(0.75f, 1.60f)
        return base.createConfigurationContext(config)
    }

    fun readScale(context: Context): Float = try {
        HomeLayoutPolicy.clampAppScale(KioskPreferences(context).appScaleFactor)
    } catch (_: Exception) {
        HomeLayoutPolicy.DEFAULT_APP_SCALE
    }
}
