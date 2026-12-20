package com.kiosk.launcher.admin

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PowerModeManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PowerModeManager.setPreference(context, PowerModeManager.MODE_AUTO)
    }

    @Test
    fun normalize_defaultsToAutoOnInvalidInput() {
        assertEquals(PowerModeManager.MODE_OFF, PowerModeManager.normalize(PowerModeManager.MODE_OFF))
        assertEquals(PowerModeManager.MODE_AUTO, PowerModeManager.normalize(PowerModeManager.MODE_AUTO))
        assertEquals(PowerModeManager.MODE_ON, PowerModeManager.normalize(PowerModeManager.MODE_ON))
        assertEquals(PowerModeManager.MODE_AUTO, PowerModeManager.normalize("invalid"))
        assertEquals(PowerModeManager.MODE_AUTO, PowerModeManager.normalize(null))
    }

    @Test
    fun getAndSetPreference_persistsMode() {
        PowerModeManager.setPreference(context, PowerModeManager.MODE_ON)
        assertEquals(PowerModeManager.MODE_ON, PowerModeManager.getPreference(context))

        PowerModeManager.setPreference(context, PowerModeManager.MODE_OFF)
        assertEquals(PowerModeManager.MODE_OFF, PowerModeManager.getPreference(context))

        PowerModeManager.setPreference(context, PowerModeManager.MODE_AUTO)
        assertEquals(PowerModeManager.MODE_AUTO, PowerModeManager.getPreference(context))
    }

    @Test
    fun isLowPower_forcedModesWin() {
        PowerModeManager.setPreference(context, PowerModeManager.MODE_ON)
        assertTrue(PowerModeManager.isLowPower(context))

        PowerModeManager.setPreference(context, PowerModeManager.MODE_OFF)
        assertFalse(PowerModeManager.isLowPower(context))
    }
}
