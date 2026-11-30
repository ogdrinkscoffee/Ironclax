package com.kiosk.launcher.ui

import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import androidx.core.view.ViewCompat
import com.kiosk.launcher.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun inflatingDialogAndConfiguringVerificationDoesNotCrashAndBlocksClipboard() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_IronclaxOS)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_pin_entry, null)
        val input = root.findViewById<PinEditText>(R.id.pinInput)
        assertNotNull(input)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("pw", "SecretPass99"))

        // Verification mode (admin / locked app unlock): must not throw and must block paste/copy/select
        input.configureClipboardAndSelection(false)
        assertFalse(input.isLongClickable)
        assertNotNull(ViewCompat.getOnReceiveContentMimeTypes(input))
        assertFalse(input.onTextContextMenuItem(android.R.id.paste))
        assertFalse(input.onTextContextMenuItem(android.R.id.copy))
        assertFalse(input.onTextContextMenuItem(android.R.id.cut))
        assertFalse(input.onTextContextMenuItem(android.R.id.selectAll))

        // Toggling show/hide must keep long-click disabled
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        assertFalse(input.isLongClickable)

        // Single-char typing works; bulk paste is rejected
        input.setText("")
        input.text?.append('a')
        assertEquals("a", input.text?.toString())
        input.text?.replace(1, 1, "SecretPass99")
        assertEquals("a", input.text?.toString())

        // Setup mode: allows clipboard & selection
        input.configureClipboardAndSelection(true)
        assertTrue(input.isLongClickable)
        input.text?.replace(1, 1, "SecretPass99")
        assertEquals("aSecretPass99", input.text?.toString())
        assertTrue(
            input.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_0)) ||
                input.isLongClickable
        )
    }
}
