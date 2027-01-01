package com.kiosk.launcher.admin

import java.util.Locale

/**
 * Pure state machine and strict label-matching rules for the user-triggered
 * Accessibility Guard force-stop helper.
 * Kept free of Android framework dependencies so every rule is unit-testable.
 */
object ForceStopHelperPolicy {

    const val PER_APP_TIMEOUT_MS = 6_000L
    const val TOTAL_SETTLE_DELAY_MS = 350L
    const val SETTINGS_PACKAGE = "com.android.settings"

    enum class Phase {
        IDLE,
        OPENING_APP_INFO,
        TAPPING_FORCE_STOP,
        CONFIRMING_DIALOG
    }

    enum class Outcome {
        STOPPED,
        SKIPPED_DISABLED,
        SKIPPED_MISSING,
        FAILED_TIMEOUT,
        CANCELLED
    }

    data class SessionResult(
        val stoppedPackages: List<String>,
        val skippedPackages: List<String>,
        val failedPackages: List<String>,
        val cancelled: Boolean
    ) {
        val totalHandled: Int
            get() = stoppedPackages.size + skippedPackages.size + failedPackages.size
    }

    data class Snapshot(
        val active: Boolean,
        val phase: Phase,
        val currentPackage: String?,
        val currentIndex: Int,
        val totalCount: Int,
        val deadlineElapsedMs: Long
    )

    /**
     * Mutable non-persistent queue guarded by callers on a single lock.
     */
    class ForceStopQueue {
        private var queue: List<String> = emptyList()
        private var index: Int = 0
        private var phase: Phase = Phase.IDLE
        private var deadlineElapsedMs: Long = 0L
        private val stopped = ArrayList<String>()
        private val skipped = ArrayList<String>()
        private val failed = ArrayList<String>()

        fun start(
            packages: Collection<String>,
            ownPackage: String,
            nowElapsedMs: Long
        ): Boolean {
            val ownLower = ownPackage.trim().lowercase(Locale.ROOT)
            val cleaned = packages
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .filter { it.lowercase(Locale.ROOT) != ownLower }
                .filter { it.lowercase(Locale.ROOT) != SETTINGS_PACKAGE }
                .distinctBy { it.lowercase(Locale.ROOT) }
            if (cleaned.isEmpty()) {
                reset()
                return false
            }
            queue = cleaned
            index = 0
            stopped.clear()
            skipped.clear()
            failed.clear()
            phase = Phase.OPENING_APP_INFO
            deadlineElapsedMs = nowElapsedMs + PER_APP_TIMEOUT_MS
            return true
        }

        fun snapshot(): Snapshot = Snapshot(
            active = phase != Phase.IDLE && index < queue.size,
            phase = phase,
            currentPackage = if (phase != Phase.IDLE && index < queue.size) queue[index] else null,
            currentIndex = (index + 1).coerceAtMost(queue.size),
            totalCount = queue.size,
            deadlineElapsedMs = deadlineElapsedMs
        )

        fun isTimedOut(nowElapsedMs: Long): Boolean =
            phase != Phase.IDLE && nowElapsedMs >= deadlineElapsedMs

        fun markTappedForceStop(nowElapsedMs: Long) {
            if (phase == Phase.OPENING_APP_INFO || phase == Phase.TAPPING_FORCE_STOP) {
                phase = Phase.CONFIRMING_DIALOG
                deadlineElapsedMs = nowElapsedMs + PER_APP_TIMEOUT_MS
            }
        }

        fun markOutcomeAndAdvance(outcome: Outcome, nowElapsedMs: Long): SessionResult? {
            if (phase == Phase.IDLE || index >= queue.size) {
                return buildResult(cancelled = outcome == Outcome.CANCELLED).also { reset() }
            }
            val pkg = queue[index]
            when (outcome) {
                Outcome.STOPPED -> stopped.add(pkg)
                Outcome.SKIPPED_DISABLED, Outcome.SKIPPED_MISSING -> skipped.add(pkg)
                Outcome.FAILED_TIMEOUT -> failed.add(pkg)
                Outcome.CANCELLED -> {
                    val result = buildResult(cancelled = true)
                    reset()
                    return result
                }
            }
            index++
            return if (index >= queue.size) {
                val result = buildResult(cancelled = false)
                reset()
                result
            } else {
                phase = Phase.OPENING_APP_INFO
                deadlineElapsedMs = nowElapsedMs + PER_APP_TIMEOUT_MS
                null
            }
        }

        fun cancel(): SessionResult {
            val result = buildResult(cancelled = true)
            reset()
            return result
        }

        private fun buildResult(cancelled: Boolean): SessionResult = SessionResult(
            stoppedPackages = stopped.toList(),
            skippedPackages = skipped.toList(),
            failedPackages = failed.toList(),
            cancelled = cancelled
        )

        private fun reset() {
            queue = emptyList()
            index = 0
            phase = Phase.IDLE
            deadlineElapsedMs = 0L
            stopped.clear()
            skipped.clear()
            failed.clear()
        }
    }

    /**
     * Returns true strictly when a user-triggered force-stop pass is active, non-expired,
     * not under Panic Lock, and the foreground package is Android System Settings.
     */
    fun isSettingsAppInfoExempt(
        sessionActive: Boolean,
        panicLocked: Boolean,
        foregroundPackage: String?,
        nowElapsedMs: Long,
        deadlineElapsedMs: Long
    ): Boolean {
        if (!sessionActive || panicLocked) return false
        if (nowElapsedMs >= deadlineElapsedMs) return false
        return foregroundPackage?.trim()?.lowercase(Locale.ROOT) == SETTINGS_PACKAGE
    }

    /**
     * Matches localized "Force stop" button labels strictly.
     * Deliberately never matches Uninstall, Disable, Clear data, or Open labels.
     */
    fun isForceStopLabel(raw: String?): Boolean {
        val text = normalizeLabel(raw) ?: return false
        if (text in DISALLOWED_LABELS) return false
        return text in FORCE_STOP_LABELS
    }

    /**
     * Matches localized confirmation dialog labels ("OK" or "Force stop").
     */
    fun isConfirmButtonLabel(raw: String?): Boolean {
        val text = normalizeLabel(raw) ?: return false
        if (text in DISALLOWED_LABELS) return false
        return text in CONFIRM_LABELS
    }

    private fun normalizeLabel(raw: String?): String? {
        val trimmed = raw?.trim()?.replace('\u2019', '\'')?.replace(WHITESPACE_REGEX, " ")
            ?: return null
        if (trimmed.isEmpty()) return null
        return trimmed.lowercase(Locale.ROOT)
    }

    private val WHITESPACE_REGEX = Regex("\\s+")

    private val FORCE_STOP_LABELS: Set<String> = setOf(
        // English
        "force stop",
        // Arabic
        "فرض الإيقاف",
        "إيقاف إجباري",
        "ايقاف اجباري",
        "فرض الايقاف",
        // Spanish
        "forzar detención",
        "forzar detencion",
        // German
        "beenden erzwingen",
        // French
        "forcer l'arrêt",
        "forcer l'arret",
        // Italian
        "termina",
        "arresto forzato",
        // Russian
        "остановить"
    )

    private val CONFIRM_LABELS: Set<String> = FORCE_STOP_LABELS + setOf(
        "ok",
        "okay",
        "موافق",
        "حسناً",
        "حسنا",
        "aceptar",
        "d'accord",
        "ок"
    )

    private val DISALLOWED_LABELS: Set<String> = setOf(
        "uninstall",
        "disable",
        "delete",
        "clear data",
        "clear storage",
        "open",
        "cancel",
        "إلغاء التثبيت",
        "تعطيل",
        "حذف",
        "إلغاء",
        "desinstalar",
        "inhabilitar",
        "deinstallieren",
        "deaktivieren",
        "désinstaller",
        "désactiver",
        "disinstalla",
        "disattiva",
        "удалить",
        "отключить"
    )
}
