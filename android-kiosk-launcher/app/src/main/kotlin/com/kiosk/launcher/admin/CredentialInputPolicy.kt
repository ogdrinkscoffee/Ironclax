package com.kiosk.launcher.admin

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo

/**
 * Pure input-handling helpers for PIN, password, and partner co-sign prompts.
 *
 * Ensures auto-unlock on exact match never penalizes partial typing and broadens
 * soft-keyboard submit recognition (Done, Go, Next, Send, Enter, Numpad Enter).
 */
object CredentialInputPolicy {

    /**
     * Recognizes any standard soft-keyboard action or physical Enter key as an explicit submit.
     */
    fun isSubmitAction(actionId: Int, keyCode: Int?, keyAction: Int?): Boolean {
        val isImeAction = actionId == EditorInfo.IME_ACTION_DONE ||
            actionId == EditorInfo.IME_ACTION_GO ||
            actionId == EditorInfo.IME_ACTION_SEND ||
            actionId == EditorInfo.IME_ACTION_NEXT ||
            actionId == EditorInfo.IME_ACTION_SEARCH
        if (isImeAction) return true
        val isEnterKey = keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        return isEnterKey && (keyAction == null || keyAction == KeyEvent.ACTION_DOWN)
    }

    /**
     * Trims accidental leading/trailing whitespace added by keyboard autocorrect/swipe typing
     * during explicit submit, while never rejecting spaces inside a passphrase.
     */
    fun normalizeOnSubmit(raw: String?): String = raw.orEmpty().trim()

    /**
     * Checks whether [entered] should immediately unlock without requiring an OK tap.
     *
     * Never records failures and never reveals the stored secret's length: it simply
     * returns `true` only when unlocked (no lockout active), within valid length bounds,
     * and the verifier reports an exact match (or trimmed exact match when pasted with space).
     */
    fun shouldAutoUnlock(
        entered: String?,
        lockoutRemainingSeconds: Int,
        minLength: Int,
        maxLength: Int,
        verify: (String) -> Boolean
    ): Boolean {
        if (lockoutRemainingSeconds > 0) return false
        val raw = entered.orEmpty()
        if (raw.length < minLength || raw.length > maxLength || raw.isBlank()) return false
        if (verify(raw)) return true
        val trimmed = raw.trim()
        return trimmed != raw &&
            trimmed.length in minLength..maxLength &&
            verify(trimmed)
    }

    /**
     * Formats an accurate remaining-lockout countdown message without stale zeros.
     */
    fun clampedLockoutSeconds(remainingSeconds: Int): Int =
        remainingSeconds.coerceAtLeast(0)
}
