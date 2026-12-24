package com.kiosk.launcher.selfimprovement

import com.kiosk.launcher.data.KioskPreferences
import org.json.JSONObject
import java.util.Locale

/**
 * Pure, monotonic-clock backed state for an in-progress Focus session.
 * Persisted in [KioskPreferences] so switching apps, locking the screen, or
 * recreating an Activity never loses or freezes the countdown.
 */
data class ActiveFocusSession(
    val mode: String = FocusModes.PRESET,
    val phase: String = FocusPhases.FOCUS,
    val totalMs: Long = DEFAULT_PRESET_MS,
    val startElapsedMs: Long = 0L,
    val endElapsedMs: Long = 0L,
    val startWallMs: Long = 0L,
    val endWallMs: Long = 0L,
    val pausedRemainingMs: Long = DEFAULT_PRESET_MS,
    val elapsedBeforePauseMs: Long = 0L,
    val running: Boolean = false,
    val intention: String = "",
    val linkedTaskId: String = "",
    val lockApps: Boolean = false,
    val strictMode: Boolean = false,
    val ambientSound: String = AmbientSounds.OFF,
    val pomodoroCycle: Int = 1,
    val focusMinutesConfigured: Int = 25,
    val breakMinutesConfigured: Int = 5
) {
    val isFlowtime: Boolean get() = mode == FocusModes.FLOWTIME
    val isPomodoro: Boolean get() = mode == FocusModes.POMODORO

    fun remainingMs(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Long {
        if (isFlowtime) return 0L
        if (!running) return pausedRemainingMs.coerceAtLeast(0L)
        return if (startElapsedMs > 0L && nowElapsedMs >= startElapsedMs) {
            (endElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        } else {
            (endWallMs - nowWallMs).coerceAtLeast(0L)
        }
    }

    fun elapsedMs(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Long {
        if (isFlowtime) {
            if (!running) return elapsedBeforePauseMs.coerceAtLeast(0L)
            val delta = if (startElapsedMs > 0L && nowElapsedMs >= startElapsedMs) {
                (nowElapsedMs - startElapsedMs).coerceAtLeast(0L)
            } else {
                (nowWallMs - startWallMs).coerceAtLeast(0L)
            }
            return (elapsedBeforePauseMs + delta).coerceAtLeast(0L)
        }
        val rem = remainingMs(nowElapsedMs, nowWallMs)
        return (totalMs - rem).coerceIn(0L, totalMs)
    }

    fun progressFraction(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Float {
        if (isFlowtime) {
            // Smooth 60-minute visual lap for open-ended Flowtime sessions.
            val lapMs = 60L * 60_000L
            return ((elapsedMs(nowElapsedMs, nowWallMs) % lapMs).toFloat() / lapMs.toFloat())
                .coerceIn(0f, 1f)
        }
        if (totalMs <= 0L) return 0f
        return (elapsedMs(nowElapsedMs, nowWallMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }

    fun isFinished(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Boolean =
        !isFlowtime && running && remainingMs(nowElapsedMs, nowWallMs) <= 0L

    fun completedWholeMinutes(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Int {
        val elapsed = elapsedMs(nowElapsedMs, nowWallMs)
        return ((elapsed + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
    }

    fun paused(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): ActiveFocusSession {
        if (!running) return this
        return copy(
            running = false,
            pausedRemainingMs = remainingMs(nowElapsedMs, nowWallMs),
            elapsedBeforePauseMs = elapsedMs(nowElapsedMs, nowWallMs),
            startElapsedMs = 0L,
            endElapsedMs = 0L,
            startWallMs = 0L,
            endWallMs = 0L
        )
    }

    fun resumed(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): ActiveFocusSession {
        if (running) return this
        if (isFlowtime) {
            return copy(
                running = true,
                startElapsedMs = nowElapsedMs,
                endElapsedMs = 0L,
                startWallMs = nowWallMs,
                endWallMs = 0L
            )
        }
        val rem = pausedRemainingMs.coerceAtLeast(0L).let { if (it == 0L) totalMs else it }
        return copy(
            running = true,
            startElapsedMs = nowElapsedMs,
            endElapsedMs = nowElapsedMs + rem,
            startWallMs = nowWallMs,
            endWallMs = nowWallMs + rem
        )
    }

    fun advancePomodoroPhase(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): ActiveFocusSession {
        val nextPhase = if (phase == FocusPhases.FOCUS) FocusPhases.BREAK else FocusPhases.FOCUS
        val nextCycle = if (nextPhase == FocusPhases.FOCUS) pomodoroCycle + 1 else pomodoroCycle
        val nextDurationMs = (if (nextPhase == FocusPhases.FOCUS) focusMinutesConfigured else breakMinutesConfigured)
            .coerceAtLeast(1) * 60_000L
        return copy(
            phase = nextPhase,
            pomodoroCycle = nextCycle,
            totalMs = nextDurationMs,
            pausedRemainingMs = nextDurationMs,
            elapsedBeforePauseMs = 0L,
            startElapsedMs = nowElapsedMs,
            endElapsedMs = nowElapsedMs + nextDurationMs,
            startWallMs = nowWallMs,
            endWallMs = nowWallMs + nextDurationMs,
            running = true
        )
    }

    fun shouldRequireStrictExit(nowElapsedMs: Long, nowWallMs: Long = System.currentTimeMillis()): Boolean =
        strictMode && running && phase == FocusPhases.FOCUS && elapsedMs(nowElapsedMs, nowWallMs) > 60_000L

    fun toJson(): JSONObject = JSONObject()
        .put("mode", mode)
        .put("phase", phase)
        .put("totalMs", totalMs)
        .put("startElapsedMs", startElapsedMs)
        .put("endElapsedMs", endElapsedMs)
        .put("startWallMs", startWallMs)
        .put("endWallMs", endWallMs)
        .put("pausedRemainingMs", pausedRemainingMs)
        .put("elapsedBeforePauseMs", elapsedBeforePauseMs)
        .put("running", running)
        .put("intention", intention)
        .put("linkedTaskId", linkedTaskId)
        .put("lockApps", lockApps)
        .put("strictMode", strictMode)
        .put("ambientSound", ambientSound)
        .put("pomodoroCycle", pomodoroCycle)
        .put("focusMinutesConfigured", focusMinutesConfigured)
        .put("breakMinutesConfigured", breakMinutesConfigured)

    companion object {
        const val DEFAULT_PRESET_MS = 25L * 60_000L
        const val KEY_ACTIVE_FOCUS_SESSION = "active_focus_session_json"

        fun create(
            mode: String,
            focusMinutes: Int,
            breakMinutes: Int = 5,
            intention: String = "",
            linkedTaskId: String = "",
            lockApps: Boolean = false,
            strictMode: Boolean = false,
            ambientSound: String = AmbientSounds.OFF,
            nowElapsedMs: Long,
            nowWallMs: Long = System.currentTimeMillis(),
            startImmediately: Boolean = true
        ): ActiveFocusSession {
            val safeFocus = focusMinutes.coerceIn(1, 240)
            val safeBreak = breakMinutes.coerceIn(1, 60)
            val totalMs = if (mode == FocusModes.FLOWTIME) 0L else safeFocus * 60_000L
            return ActiveFocusSession(
                mode = mode,
                phase = FocusPhases.FOCUS,
                totalMs = totalMs,
                startElapsedMs = if (startImmediately) nowElapsedMs else 0L,
                endElapsedMs = if (startImmediately && mode != FocusModes.FLOWTIME) nowElapsedMs + totalMs else 0L,
                startWallMs = if (startImmediately) nowWallMs else 0L,
                endWallMs = if (startImmediately && mode != FocusModes.FLOWTIME) nowWallMs + totalMs else 0L,
                pausedRemainingMs = totalMs,
                elapsedBeforePauseMs = 0L,
                running = startImmediately,
                intention = intention.trim().take(120),
                linkedTaskId = linkedTaskId.trim().take(80),
                lockApps = lockApps,
                strictMode = strictMode,
                ambientSound = ambientSound,
                pomodoroCycle = 1,
                focusMinutesConfigured = safeFocus,
                breakMinutesConfigured = safeBreak
            )
        }

        fun fromJson(obj: JSONObject?): ActiveFocusSession? {
            if (obj == null) return null
            val mode = obj.optString("mode", FocusModes.PRESET)
            val total = obj.optLong("totalMs", DEFAULT_PRESET_MS).coerceAtLeast(0L)
            return ActiveFocusSession(
                mode = if (FocusModes.ALL.contains(mode)) mode else FocusModes.PRESET,
                phase = obj.optString("phase", FocusPhases.FOCUS).let {
                    if (it == FocusPhases.BREAK) FocusPhases.BREAK else FocusPhases.FOCUS
                },
                totalMs = total,
                startElapsedMs = obj.optLong("startElapsedMs", 0L),
                endElapsedMs = obj.optLong("endElapsedMs", 0L),
                startWallMs = obj.optLong("startWallMs", 0L),
                endWallMs = obj.optLong("endWallMs", 0L),
                pausedRemainingMs = obj.optLong("pausedRemainingMs", total).coerceAtLeast(0L),
                elapsedBeforePauseMs = obj.optLong("elapsedBeforePauseMs", 0L).coerceAtLeast(0L),
                running = obj.optBoolean("running", false),
                intention = obj.optString("intention", ""),
                linkedTaskId = obj.optString("linkedTaskId", ""),
                lockApps = obj.optBoolean("lockApps", false),
                strictMode = obj.optBoolean("strictMode", false),
                ambientSound = obj.optString("ambientSound", AmbientSounds.OFF).let {
                    if (AmbientSounds.ALL.contains(it)) it else AmbientSounds.OFF
                },
                pomodoroCycle = obj.optInt("pomodoroCycle", 1).coerceAtLeast(1),
                focusMinutesConfigured = obj.optInt("focusMinutesConfigured", 25).coerceIn(1, 240),
                breakMinutesConfigured = obj.optInt("breakMinutesConfigured", 5).coerceIn(1, 60)
            )
        }

        fun load(prefs: KioskPreferences): ActiveFocusSession? {
            val raw = prefs.raw(KEY_ACTIVE_FOCUS_SESSION) ?: return null
            return runCatching { fromJson(JSONObject(raw)) }.getOrNull()
        }

        fun save(prefs: KioskPreferences, session: ActiveFocusSession?) {
            if (session == null) {
                prefs.putRaw(KEY_ACTIVE_FOCUS_SESSION, "")
            } else {
                prefs.putRaw(KEY_ACTIVE_FOCUS_SESSION, session.toJson().toString())
            }
        }

        fun formatClock(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
