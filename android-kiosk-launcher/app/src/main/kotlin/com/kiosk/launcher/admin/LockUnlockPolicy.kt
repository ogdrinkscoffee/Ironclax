package com.kiosk.launcher.admin

/**
 * Pure rules for custom lock screen unlock security (Swipe, Numeric PIN, or Alphanumeric Password)
 * and 4+4 vertical quick-launch column distribution.
 */
object LockUnlockPolicy {

    const val MODE_SWIPE = "swipe"
    const val MODE_PIN = "pin"
    const val MODE_PASSWORD = "password"

    const val MIN_SECRET_LENGTH = 4
    const val MAX_SECRET_LENGTH = 50
    const val COLUMN_CAPACITY = 4

    fun normalizeMode(raw: String?): String = when (raw?.trim()?.lowercase()) {
        MODE_PIN -> MODE_PIN
        MODE_PASSWORD -> MODE_PASSWORD
        else -> MODE_SWIPE
    }

    fun requiresCredential(mode: String): Boolean = normalizeMode(mode) != MODE_SWIPE

    fun isValidSecret(mode: String, secret: String): Boolean {
        if (secret.length !in MIN_SECRET_LENGTH..MAX_SECRET_LENGTH) return false
        if (secret.isBlank()) return false
        return when (normalizeMode(mode)) {
            MODE_PIN -> secret.all { it.isDigit() }
            MODE_PASSWORD -> true
            else -> false
        }
    }

    fun <T> splitQuickLaunchColumns(items: List<T>): Pair<List<T>, List<T>> {
        val capped = items.take(COLUMN_CAPACITY * 2)
        val left = capped.take(COLUMN_CAPACITY)
        val right = capped.drop(COLUMN_CAPACITY).take(COLUMN_CAPACITY)
        return left to right
    }

    /**
     * Packs items horizontally left-to-right into rows that fit [maxRowWidthPx], and returns
     * the rows in top-to-bottom display order so overflow rows are stacked on TOP of earlier rows
     * without introducing any horizontal slider.
     */
    fun <T> packHorizontalRowsBottomUp(
        items: List<T>,
        itemWidthsPx: List<Int>,
        maxRowWidthPx: Int,
        spacingPx: Int
    ): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val effectiveMaxWidth = maxRowWidthPx.coerceAtLeast(1)
        val effectiveGap = spacingPx.coerceAtLeast(0)
        val bottomFirstRows = mutableListOf<MutableList<T>>()
        var currentRow = mutableListOf<T>()
        var currentWidth = 0

        items.forEachIndexed { index, item ->
            val rawWidth = itemWidthsPx.getOrElse(index) { effectiveMaxWidth }.coerceAtLeast(1)
            val widthWithGap = if (currentRow.isEmpty()) rawWidth else currentWidth + effectiveGap + rawWidth
            if (currentRow.isNotEmpty() && widthWithGap > effectiveMaxWidth) {
                bottomFirstRows += currentRow
                currentRow = mutableListOf(item)
                currentWidth = rawWidth
            } else {
                currentRow += item
                currentWidth = widthWithGap
            }
        }
        if (currentRow.isNotEmpty()) {
            bottomFirstRows += currentRow
        }
        return bottomFirstRows.asReversed()
    }
}
