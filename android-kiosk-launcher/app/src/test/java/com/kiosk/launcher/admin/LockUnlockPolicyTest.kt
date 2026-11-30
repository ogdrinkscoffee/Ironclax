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

        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "Ironclax99!"))
        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "ab12"))
        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PIN, "9".repeat(50)))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PIN, "9".repeat(51)))
        assertTrue(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "K!9#".repeat(12) + "xy"))
        assertFalse(LockUnlockPolicy.isValidSecret(LockUnlockPolicy.MODE_PASSWORD, "K!9#".repeat(12) + "xyz"))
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

    @Test
    fun packHorizontalRowsBottomUpFillsHorizontalRowAndAddsOverflowRowsOnTop() {
        val items = listOf("A", "B", "C", "D", "E")
        val widths = listOf(100, 100, 100, 100, 100)
        // maxRowWidth = 220 with spacing = 10 fits 2 items per row (100 + 10 + 100 = 210 <= 220)
        // Bottom-first rows: [A, B], [C, D], [E] -> top-to-bottom order: [E], [C, D], [A, B]
        val rows = LockUnlockPolicy.packHorizontalRowsBottomUp(
            items = items,
            itemWidthsPx = widths,
            maxRowWidthPx = 220,
            spacingPx = 10
        )
        assertEquals(
            listOf(
                listOf("E"),
                listOf("C", "D"),
                listOf("A", "B")
            ),
            rows
        )
    }
}
