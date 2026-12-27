package com.kiosk.launcher.widget

import android.content.Context

/**
 * Coordinates refreshes for all Growth & Focus home screen widgets whenever
 * habits, focus minutes, or vacation pause settings change.
 */
object GrowthWidgets {
    fun refreshAll(context: Context) {
        StreakWidgetProvider.refreshAll(context)
        HabitChecklistWidgetProvider.refreshAll(context)
        HabitRingWidgetProvider.refreshAll(context)
    }
}
