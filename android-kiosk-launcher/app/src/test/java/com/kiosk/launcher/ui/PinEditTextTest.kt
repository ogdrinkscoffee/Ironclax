package com.kiosk.launcher.ui

import android.text.InputFilter
import com.kiosk.launcher.admin.LockUnlockPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PinEditTextTest {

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
}
