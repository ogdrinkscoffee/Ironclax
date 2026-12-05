package com.kiosk.launcher.admin

import android.view.KeyEvent

/**
 * Controls when clipboard and text-selection actions (copy, cut, paste, select all,
 * autofill, drag-and-drop) are permitted on PIN / password fields.
 *
 * Setup dialogs allow standard editing convenience (copy, paste, select all, clipboard),
 * while verification prompts to access Admin Settings or locked apps block them.
 */
object ClipboardGuardPolicy {

    enum class EntryPurpose {
        SETUP_SECRET,
        UNLOCK_ADMIN,
        UNLOCK_APP,
        UNLOCK_LOCK_SCREEN
    }

    private val BLOCKED_MENU_IDS: Set<Int> = setOf(
        android.R.id.cut,
        android.R.id.copy,
        android.R.id.paste,
        android.R.id.pasteAsPlainText,
        android.R.id.selectAll,
        android.R.id.shareText,
        android.R.id.autofill
    )

    /**
     * Setup dialogs always allow copy, paste, select-all, and the clipboard bar.
     * Unlock prompts allow them by default unless [blockUnlockClipboard] is enabled in Admin.
     */
    fun allowsClipboardAndSelection(
        purpose: EntryPurpose,
        blockUnlockClipboard: Boolean = false
    ): Boolean = purpose == EntryPurpose.SETUP_SECRET || !blockUnlockClipboard

    fun isBlockedTextContextMenuAction(menuItemId: Int): Boolean =
        menuItemId in BLOCKED_MENU_IDS

    fun isBlockedClipboardShortcut(
        keyCode: Int,
        isCtrlPressed: Boolean,
        isShiftPressed: Boolean
    ): Boolean {
        if (keyCode == KeyEvent.KEYCODE_COPY ||
            keyCode == KeyEvent.KEYCODE_CUT ||
            keyCode == KeyEvent.KEYCODE_PASTE
        ) {
            return true
        }
        if (isCtrlPressed && (
                keyCode == KeyEvent.KEYCODE_A ||
                    keyCode == KeyEvent.KEYCODE_C ||
                    keyCode == KeyEvent.KEYCODE_X ||
                    keyCode == KeyEvent.KEYCODE_V ||
                    keyCode == KeyEvent.KEYCODE_INSERT
                )
        ) {
            return true
        }
        if (isShiftPressed && (
                keyCode == KeyEvent.KEYCODE_INSERT ||
                    keyCode == KeyEvent.KEYCODE_FORWARD_DEL
                )
        ) {
            return true
        }
        return false
    }

    /**
     * Rejects multi-character clipboard/IME pastes while preserving single-character typing,
     * backspace deletions, and single-codepoint IME composition updates anywhere in a token.
     */
    fun shouldRejectBulkPaste(
        inserted: CharSequence,
        start: Int,
        end: Int,
        replacedSlice: CharSequence,
        clipboardText: CharSequence?
    ): Boolean {
        if (end <= start) return false
        val safeStart = start.coerceIn(0, inserted.length)
        val safeEnd = end.coerceIn(safeStart, inserted.length)
        if (safeEnd <= safeStart) return false

        val insertedSlice = inserted.subSequence(safeStart, safeEnd).toString()
        val replacedStr = replacedSlice.toString()
        if (insertedSlice == replacedStr) return false

        val insertedCodePoints = Character.codePointCount(insertedSlice, 0, insertedSlice.length)
        if (insertedCodePoints <= 1) return false

        if (!clipboardText.isNullOrEmpty() && insertedSlice == clipboardText.toString()) {
            return true
        }

        // Preserve IME composing updates (backspace inside a multi-char token, or 1-char edit at start/middle/end).
        if (replacedStr.isNotEmpty()) {
            val minLen = minOf(replacedStr.length, insertedSlice.length)
            var prefix = 0
            while (prefix < minLen && replacedStr[prefix] == insertedSlice[prefix]) {
                prefix++
            }
            if (prefix > 0 && Character.isHighSurrogate(insertedSlice[prefix - 1])) {
                prefix--
            }
            var suffix = 0
            val maxSuffix = minLen - prefix
            while (
                suffix < maxSuffix &&
                replacedStr[replacedStr.length - 1 - suffix] == insertedSlice[insertedSlice.length - 1 - suffix]
            ) {
                suffix++
            }
            if (suffix > 0 && Character.isLowSurrogate(insertedSlice[insertedSlice.length - suffix])) {
                suffix--
            }
            val insertedMidEnd = insertedSlice.length - suffix
            val deltaCodePoints = if (insertedMidEnd <= prefix) {
                0
            } else {
                Character.codePointCount(insertedSlice, prefix, insertedMidEnd)
            }
            if (deltaCodePoints <= 1) return false
        }

        return true
    }
}
