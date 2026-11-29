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
}
