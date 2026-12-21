package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminSectionPolicyTest {

    @Test
    fun normalizeOrderPreservesSavedOrderDropsUnknownAndAppendsNewSections() {
        val saved = listOf(
            AdminSectionPolicy.SECTION_LOCKS,
            "unknown_legacy_card",
            AdminSectionPolicy.SECTION_SECURITY,
            AdminSectionPolicy.SECTION_LOCKS
        )
        val normalized = AdminSectionPolicy.normalizeOrder(saved)
        assertEquals(AdminSectionPolicy.SECTION_LOCKS, normalized[0])
        assertEquals(AdminSectionPolicy.SECTION_SECURITY, normalized[1])
        assertEquals(AdminSectionPolicy.DEFAULT_ORDER.size, normalized.size)
        assertTrue(AdminSectionPolicy.SECTION_DIGITAL_DETOX in normalized)
    }

    @Test
    fun moveSectionSwapsWithinBounds() {
        val movedUp = AdminSectionPolicy.moveSection(
            AdminSectionPolicy.DEFAULT_ORDER,
            AdminSectionPolicy.SECTION_STRONG_RESTRICTIONS,
            -1
        )
        assertEquals(AdminSectionPolicy.SECTION_STRONG_RESTRICTIONS, movedUp[0])
        assertEquals(AdminSectionPolicy.SECTION_SECURITY, movedUp[1])

        val clampedTop = AdminSectionPolicy.moveSection(
            movedUp,
            AdminSectionPolicy.SECTION_STRONG_RESTRICTIONS,
            -5
        )
        assertEquals(AdminSectionPolicy.SECTION_STRONG_RESTRICTIONS, clampedTop[0])
    }

    @Test
    fun normalizeHiddenFiltersUnknownIds() {
        val hidden = AdminSectionPolicy.normalizeHidden(
            setOf(AdminSectionPolicy.SECTION_UPDATE, "does_not_exist")
        )
        assertEquals(setOf(AdminSectionPolicy.SECTION_UPDATE), hidden)
    }

    @Test
    fun fiveCategoriesCoverAllSectionsCleanly() {
        assertEquals(5, AdminSectionPolicy.AdminCategory.entries.size)
        val flattened = AdminSectionPolicy.CATEGORY_SECTIONS.values.flatten()
        assertEquals(flattened.distinct().size, flattened.size)
        assertEquals(AdminSectionPolicy.DEFAULT_ORDER, flattened)
        assertEquals(
            AdminSectionPolicy.AdminCategory.NETWORK_SYSTEM,
            AdminSectionPolicy.categoryForSection(AdminSectionPolicy.SECTION_NETWORK_SYSTEM)
        )
        assertEquals(
            AdminSectionPolicy.AdminCategory.OWNER_MAINTENANCE,
            AdminSectionPolicy.categoryForSection(AdminSectionPolicy.SECTION_RESET_DATA)
        )
        assertEquals(
            AdminSectionPolicy.AdminCategory.OWNER_MAINTENANCE,
            AdminSectionPolicy.categoryForSection(AdminSectionPolicy.SECTION_CLOUD_SYNC)
        )
    }
}
