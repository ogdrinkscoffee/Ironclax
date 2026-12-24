package com.kiosk.launcher.admin

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure configuration rules and clamping math for kiosk home screen layout,
 * icon sizing, grid rows/columns, density, and whole-app scaling.
 */
object HomeLayoutPolicy {

    const val LAYOUT_GRID = "grid"
    const val LAYOUT_LIST = "list"
    const val DEFAULT_LAYOUT_MODE = LAYOUT_GRID

    const val DENSITY_COMPACT = "compact"
    const val DENSITY_BALANCED = "balanced"
    const val DENSITY_SPACIOUS = "spacious"
    const val DEFAULT_ROW_DENSITY = DENSITY_BALANCED

    const val MIN_ICON_SIZE_DP = 36
    const val MAX_ICON_SIZE_DP = 76
    const val DEFAULT_ICON_SIZE_DP = 50

    const val AUTO_COLUMNS = 0
    const val MIN_COLUMNS = 2
    const val MAX_COLUMNS = 6
    const val DEFAULT_COLUMNS = AUTO_COLUMNS

    const val AUTO_ROWS = 0
    const val MIN_VISIBLE_ROWS = 2
    const val MAX_VISIBLE_ROWS = 8
    const val DEFAULT_VISIBLE_ROWS = AUTO_ROWS

    const val MIN_APP_SCALE = 0.85f
    const val MAX_APP_SCALE = 1.30f
    const val DEFAULT_APP_SCALE = 1.00f

    fun normalizeLayoutMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        LAYOUT_LIST -> LAYOUT_LIST
        else -> LAYOUT_GRID
    }

    fun isListMode(raw: String?): Boolean = normalizeLayoutMode(raw) == LAYOUT_LIST

    fun normalizeDensity(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        DENSITY_COMPACT -> DENSITY_COMPACT
        DENSITY_SPACIOUS -> DENSITY_SPACIOUS
        else -> DENSITY_BALANCED
    }

    fun clampIconSizeDp(value: Int): Int = value.coerceIn(MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP)

    fun clampColumns(value: Int): Int =
        if (value <= 0) AUTO_COLUMNS else value.coerceIn(MIN_COLUMNS, MAX_COLUMNS)

    fun clampVisibleRows(value: Int): Int =
        if (value <= 0) AUTO_ROWS else value.coerceIn(MIN_VISIBLE_ROWS, MAX_VISIBLE_ROWS)

    fun clampAppScale(value: Float): Float {
        if (!value.isFinite()) return DEFAULT_APP_SCALE
        val clamped = value.coerceIn(MIN_APP_SCALE, MAX_APP_SCALE)
        return (clamped * 20f).roundToInt() / 20f
    }

    fun scalePercent(value: Float): Int = (clampAppScale(value) * 100f).roundToInt()

    fun resolveColumns(configuredColumns: Int, autoColumns: Int): Int {
        val clamped = clampColumns(configuredColumns)
        return if (clamped == AUTO_COLUMNS) autoColumns.coerceIn(MIN_COLUMNS, MAX_COLUMNS) else clamped
    }

    fun iconFrameSizeDp(iconSizeDp: Int): Int = clampIconSizeDp(iconSizeDp) + 8

    fun lockBadgeSizeDp(iconSizeDp: Int): Int =
        (clampIconSizeDp(iconSizeDp) * 0.36f).roundToInt().coerceIn(14, 24)

    fun listIconSizeDp(iconSizeDp: Int): Int =
        (clampIconSizeDp(iconSizeDp) * 0.80f).roundToInt().coerceIn(30, 56)

    fun gridVerticalPaddingDp(density: String?): Int = when (normalizeDensity(density)) {
        DENSITY_COMPACT -> 4
        DENSITY_SPACIOUS -> 14
        else -> 8
    }

    fun listVerticalPaddingDp(density: String?): Int = when (normalizeDensity(density)) {
        DENSITY_COMPACT -> 6
        DENSITY_SPACIOUS -> 14
        else -> 10
    }

    fun labelTextSizeSp(iconSizeDp: Int): Float {
        val size = clampIconSizeDp(iconSizeDp)
        return when {
            size <= 40 -> 10.5f
            size >= 64 -> 12.5f
            else -> 11.5f
        }
    }
}
