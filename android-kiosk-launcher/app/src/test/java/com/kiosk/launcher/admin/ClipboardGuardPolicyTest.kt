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
    fun allowsClipboardOnlyDuringSecretSetup() {
        assertTrue(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.SETUP_SECRET))
        assertFalse(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_ADMIN))
        assertFalse(ClipboardGuardPolicy.allowsClipboardAndSelection(ClipboardGuardPolicy.EntryPurpose.UNLOCK_APP))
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
        // Multi-character clipboard paste into empty field
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("secret123", 0, 9, "", "secret123"))
        // Multi-character bulk commit from keyboard clipboard strip even without exact clip match
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("pasted", 0, 6, "", null))
        // Replacing existing slice with clipboard content
        assertTrue(ClipboardGuardPolicy.shouldRejectBulkPaste("secret123", 0, 9, "secret12", "secret123"))
    }
}
