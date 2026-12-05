package com.kiosk.launcher.admin

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ClipboardGuardPolicyTest {

    @Test
    fun allowsClipboardByDefaultAndRestrictsUnlockOnlyWhenToggleEnabled() {
        // Toggle OFF (default): clipboard & selection allowed everywhere
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.SETUP_SECRET))
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_ADMIN))
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_APP))
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_LOCK_SCREEN))

        // Toggle ON: setup keeps clipboard convenience, unlock prompts block it
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.SETUP_SECRET, blockUnlockClipboard = true))
        assertFalse(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_ADMIN, blockUnlockClipboard = true))
        assertFalse(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_APP, blockUnlockClipboard = true))
        assertFalse(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_LOCK_SCREEN, blockUnlockClipboard = true))
    }

    @Test
    fun blocksAllClipboardAndSelectionMenuActions() {
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.copy))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.cut))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.paste))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.pasteAsPlainText))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.selectAll))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.shareText))
        assertTrue(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.autofill))
        assertFalse(ClipboardGuardPolicy.isBlockedTextContextMenuAction(android.R.id.edit))
    }

    @Test
    fun blocksKeyboardClipboardShortcuts() {
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_V, isCtrlPressed = true, isShiftPressed = false))
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_C, isCtrlPressed = true, isShiftPressed = false))
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_X, isCtrlPressed = true, isShiftPressed = false))
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_A, isCtrlPressed = true, isShiftPressed = false))
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_INSERT, isCtrlPressed = false, isShiftPressed = true))
        assertTrue(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_PASTE, isCtrlPressed = false, isShiftPressed = false))
        assertFalse(ClipboardGuardPolicy.isBlockedClipboardShortcut(KeyEvent.KEYCODE_V, isCtrlPressed = false, isShiftPressed = false))
    }

    @Test
    fun rejectsBulkPasteWhilePreservingSingleKeyTypingAndComposition() {
        // Normal single-character typing
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("a", 0, 1, "", "secret123"))
        // Deletion
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("", 0, 0, "a", "secret123"))
        // Surrogate-pair single character
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("\uD83D\uDD12", 0, 2, "", "secret123"))
        // IME composing extension of existing text by 1 char
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("abcd", 0, 4, "abc", "secret123"))
        // IME Backspace inside a long 49-character composing token
        val fortyEight = "a".repeat(48)
        val fortyNine = "a".repeat(49)
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste(fortyEight, 0, 48, fortyNine, "secret123"))
        // IME mid-token backspace and 1-char mid-token insertion
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("12346789", 0, 8, "123456789", null))
        assertFalse(ClipboardGuardPolicy.shouldRejectBulkPaste("1234X56789", 0, 10, "123456789", null))
        // Multi-character clipboard paste into empty field (including 50-char secret)
        val fifty = "K".repeat(50)
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("secret123", 0, 9, "", "secret123"))
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste(fifty, 0, 50, "", fifty))
        // Multi-character bulk commit from keyboard clipboard strip even without exact clip match
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("pasted", 0, 6, "", null))
        // Replacing existing slice with clipboard content
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("secret123", 0, 9, "secret12", "secret123"))
    }
}
