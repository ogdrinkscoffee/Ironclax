package com.kiosk.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.KeyEvent
import com.kiosk.launcher.admin.ClipboardGuardPolicy
import com.kiosk.launcher.admin.LockUnlockPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PinEditTextTest {

    @After
    fun tearDown() {
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun setupModeAllowsPastingFullFiftyCharacterSecret() {
        val context = RuntimeEnvironment.getApplication()
        val field = PinEditText(context)
        field.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))
        field.configureClipboardAndSelection(allowed = true)

        val fiftyCharSecret = "A1!b2@C3#d4\$E5%f6^G7&H8*I9(J0)K1_L2+M3=N4-O5~P6?Q7"
        assertEquals(50, fiftyCharSecret.length)

        field.setText(fiftyCharSecret)
        assertEquals(fiftyCharSecret, field.text?.toString())
        assertTrue(field.isLongClickable)
    }

    @Test
    fun unlockPromptsAllowCopyPasteAndPreserveLongClickAcrossInputTypeTogglesByDefault() {
        val context = RuntimeEnvironment.getApplication()
        val field = PinEditText(context)
        field.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))

        // First restrict, then switch back to default (blockUnlockClipboard = false)
        field.configureClipboardAndSelection(allowed = false)
        assertFalse(field.isLongClickable)

        val defaultAdminAllowed = ClipboardGuardPolicy.allowsClipboardAndSelection(
            ClipboardGuardPolicy.EntryPurpose.UNLOCK_ADMIN,
            blockUnlockClipboard = false
        )
        assertTrue(defaultAdminAllowed)
        field.configureClipboardAndSelection(defaultAdminAllowed)

        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertTrue(field.isLongClickable)
        assertNull(field.customSelectionActionModeCallback)

        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        assertTrue(field.isLongClickable)
        assertNull(field.customSelectionActionModeCallback)

        val fiftyCharSecret = "A1!b2@C3#d4\$E5%f6^G7&H8*I9(J0)K1_L2+M3=N4-O5~P6?Q7"
        field.text?.append(fiftyCharSecret)
        assertEquals(fiftyCharSecret, field.text?.toString())

        val ctrlV = KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, 0, KeyEvent.META_CTRL_ON)
        assertFalse(field.onKeyShortcut(KeyEvent.KEYCODE_V, ctrlV))
    }

    @Test
    fun unlockModeRejectsMultiCharPasteEvenAtFortyNineCharsWhileAllowingSingleTyping() {
        val context = RuntimeEnvironment.getApplication()
        val field = PinEditText(context)
        field.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))
        field.configureClipboardAndSelection(allowed = false)

        val fortyNine = "X".repeat(49)
        fortyNine.forEach { ch ->
            field.text?.append(ch)
        }
        assertEquals(49, field.text?.length)

        // Attempt to paste a multi-character payload into the remaining 1-char slot:
        // bulkPasteBlockingFilter must run BEFORE LengthFilter(50) so all pasted chars are blocked.
        field.text?.append("PASTE")
        assertEquals(49, field.text?.length)

        // Typing a single 50th character succeeds cleanly, and a 51st character is capped at 50.
        field.text?.append("Z")
        assertEquals(50, field.text?.length)
        field.text?.append("Q")
        assertEquals(50, field.text?.length)

        assertFalse(field.isLongClickable)
        assertFalse(field.onTextContextMenuItem(android.R.id.paste))
        assertFalse(field.onTextContextMenuItem(android.R.id.copy))
        assertFalse(field.onTextContextMenuItem(android.R.id.selectAll))
    }

    @Test
    fun unlockModeAllowsRealClipboardPasteWhenConfiguredAllowed() {
        val context = RuntimeEnvironment.getApplication()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("pin", "SecretPass!1234"))

        val field = PinEditText(context)
        field.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))
        field.configureClipboardAndSelection(allowed = true)
        field.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        assertTrue(field.onTextContextMenuItem(android.R.id.paste))
        assertEquals("SecretPass!1234", field.text?.toString())
    }
}
