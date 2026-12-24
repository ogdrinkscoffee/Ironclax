package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutPolicyTest {

    @Test
    fun `layout mode and density normalization handles casing and unknowns`() {
        assertEquals(HomeLayoutPolicy.LAYOUT_LIST, HomeLayoutPolicy.normalizeLayoutMode(" LIST "))
        assertTrue(HomeLayoutPolicy.isListMode("list"))
        assertEquals(HomeLayoutPolicy.LAYOUT_GRID, HomeLayoutPolicy.normalizeLayoutMode("unknown"))
        assertFalse(HomeLayoutPolicy.isListMode(null))

        assertEquals(HomeLayoutPolicy.DENSITY_COMPACT, HomeLayoutPolicy.normalizeDensity("compact"))
        assertEquals(HomeLayoutPolicy.DENSITY_SPACIOUS, HomeLayoutPolicy.normalizeDensity("SPACIOUS"))
        assertEquals(HomeLayoutPolicy.DENSITY_BALANCED, HomeLayoutPolicy.normalizeDensity("weird"))
    }

    @Test
    fun `icon size, columns, rows, and scale clamp safely`() {
        assertEquals(HomeLayoutPolicy.MIN_ICON_SIZE_DP, HomeLayoutPolicy.clampIconSizeDp(12))
        assertEquals(HomeLayoutPolicy.MAX_ICON_SIZE_DP, HomeLayoutPolicy.clampIconSizeDp(120))
        assertEquals(54, HomeLayoutPolicy.clampIconSizeDp(54))

        assertEquals(HomeLayoutPolicy.AUTO_COLUMNS, HomeLayoutPolicy.clampColumns(-3))
        assertEquals(HomeLayoutPolicy.AUTO_COLUMNS, HomeLayoutPolicy.clampColumns(0))
        assertEquals(HomeLayoutPolicy.MIN_COLUMNS, HomeLayoutPolicy.clampColumns(1))
        assertEquals(HomeLayoutPolicy.MAX_COLUMNS, HomeLayoutPolicy.clampColumns(12))
        assertEquals(4, HomeLayoutPolicy.resolveColumns(HomeLayoutPolicy.AUTO_COLUMNS, 4))
        assertEquals(5, HomeLayoutPolicy.resolveColumns(5, 3))

        assertEquals(HomeLayoutPolicy.AUTO_ROWS, HomeLayoutPolicy.clampVisibleRows(0))
        assertEquals(HomeLayoutPolicy.MIN_VISIBLE_ROWS, HomeLayoutPolicy.clampVisibleRows(1))
        assertEquals(HomeLayoutPolicy.MAX_VISIBLE_ROWS, HomeLayoutPolicy.clampVisibleRows(99))

        assertEquals(HomeLayoutPolicy.DEFAULT_APP_SCALE, HomeLayoutPolicy.clampAppScale(Float.NaN), 0.001f)
        assertEquals(HomeLayoutPolicy.MIN_APP_SCALE, HomeLayoutPolicy.clampAppScale(0.4f), 0.001f)
        assertEquals(HomeLayoutPolicy.MAX_APP_SCALE, HomeLayoutPolicy.clampAppScale(2.5f), 0.001f)
        assertEquals(115, HomeLayoutPolicy.scalePercent(1.14f))
    }

    @Test
    fun `derived frame, badge, padding, and label sizing remain proportional`() {
        assertEquals(58, HomeLayoutPolicy.iconFrameSizeDp(50))
        assertTrue(HomeLayoutPolicy.lockBadgeSizeDp(36) in 14..24)
        assertTrue(HomeLayoutPolicy.lockBadgeSizeDp(76) in 14..24)
        assertTrue(HomeLayoutPolicy.listIconSizeDp(50) < 50)
        assertTrue(
            HomeLayoutPolicy.gridVerticalPaddingDp(HomeLayoutPolicy.DENSITY_COMPACT) <
                HomeLayoutPolicy.gridVerticalPaddingDp(HomeLayoutPolicy.DENSITY_BALANCED)
        )
        assertTrue(
            HomeLayoutPolicy.gridVerticalPaddingDp(HomeLayoutPolicy.DENSITY_BALANCED) <
                HomeLayoutPolicy.gridVerticalPaddingDp(HomeLayoutPolicy.DENSITY_SPACIOUS)
        )
        assertEquals(10.5f, HomeLayoutPolicy.labelTextSizeSp(36), 0.01f)
        assertEquals(11.5f, HomeLayoutPolicy.labelTextSizeSp(50), 0.01f)
        assertEquals(12.5f, HomeLayoutPolicy.labelTextSizeSp(70), 0.01f)
    }
}
