package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockUnlockPolicyTest {

    @Test
    fun normalizeModeDefaultsToSwipe() {
        assertEquals(LockUnlockPolicy.MODE_SWIPE, LockUnlockPolicy.normalizeMode(null))
        assertEquals(LockUnlockPolicy.MODE_SWIPE, LockUnlockPolicy.normalizeMode(""))
        assertEquals(LockUnlockPolicy.MODE_SWIPE, LockUnlockPolicy.normalizeMode("pattern"))
        assertEquals(LockUnlockPolicy.MODE_PIN, LockUnlockPolicy.normalizeMode(" PIN "))
        assertEquals(LockUnlockPolicy.MODE_PASSWORD, LockUnlockPolicy.normalizeMode("Password"))
    }

    @Test
    fun requiresCredentialOnlyForPinOrPassword() {
        assertFalse(LockUnlockPolicy.requiresCredential(LockUnlockPolicy.MODE_SWIPE))
        assertTrue(LockUnlockPolicy.requiresCredential(LockUnlockPolicy.MODE_PIN))
        assertTrue(LockUnlockPolicy.requiresCredential(LockUnlockPolicy.MODE_PASSWORD))
    }

    @Test
    fun isValidSecretValidatesNumericPinVsAlphanumericPassword() {
        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PIN, "1234"))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PIN, "12a4"))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PIN, "123"))

        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "Ironclad99!"))
        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "ab12"))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "   "))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "abc"))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_SWIPE, "1234"))
    }

    @Test
    fun splitQuickLaunchColumnsPlacesFourLeftAndFourRight() {
        val five = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "b", "c", "d") to listOf("e"), LockUnlockPolicy.splitQuickLaunchColumns(five))

        val ten = (1..10).map { "app$it" }
        assertEquals(
            listOf("app1", "app2", "app3", "app4") to listOf("app5", "app6", "app7", "app8"),
            LockUnlockPolicy.splitQuickLaunchColumns(ten)
        )

        val two = listOf("a", "b")
        assertEquals(listOf("a", "b") to emptyList<String>(), LockUnlockPolicy.splitQuickLaunchColumns(two))
    }
}
