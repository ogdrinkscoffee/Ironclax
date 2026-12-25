package com.kiosk.launcher.ui

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateDialogHelperTest {

    @After
    fun tearDown() {
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun `updating state hides both dialog buttons collapses button container and restores on retry`() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().get()
        activity.setTheme(R.style.Theme_IronclaxOS)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 12, 24, 8)
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_dialog_title)
            .setView(container)
            .setNegativeButton(R.string.update_later, null)
            .setPositiveButton(R.string.update_action, null)
            .create()

        dialog.show()
        ShadowLooper.idleMainLooper()

        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val buttonContainer = UpdateDialogHelper.findDialogButtonContainer(container, positive)

        assertNotNull(positive)
        assertNotNull(negative)
        assertNotNull(buttonContainer)
        assertNotSame(container, buttonContainer)
        assertEquals(View.VISIBLE, positive.visibility)
        assertEquals(View.VISIBLE, negative.visibility)
        assertEquals(View.VISIBLE, buttonContainer!!.visibility)
        assertEquals(8, container.paddingBottom)

        UpdateDialogHelper.applyUpdatingChromeState(
            dialog = dialog,
            container = container,
            updating = true,
            idleBottomPaddingPx = 8,
            updatingBottomPaddingPx = 18
        )

        assertEquals(View.GONE, positive.visibility)
        assertEquals(View.GONE, negative.visibility)
        assertFalse(positive.isEnabled)
        assertFalse(negative.isEnabled)
        assertEquals(View.GONE, buttonContainer.visibility)
        assertEquals(18, container.paddingBottom)

        UpdateDialogHelper.applyUpdatingChromeState(
            dialog = dialog,
            container = container,
            updating = false,
            idleBottomPaddingPx = 8,
            updatingBottomPaddingPx = 18
        )

        assertEquals(View.VISIBLE, positive.visibility)
        assertEquals(View.VISIBLE, negative.visibility)
        assertTrue(positive.isEnabled)
        assertTrue(negative.isEnabled)
        assertEquals(View.VISIBLE, buttonContainer.visibility)
        assertEquals(8, container.paddingBottom)

        dialog.dismiss()
    }
}
