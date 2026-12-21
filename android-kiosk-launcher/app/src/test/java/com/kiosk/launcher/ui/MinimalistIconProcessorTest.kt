package com.kiosk.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalistIconProcessorTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun alpha(px: Int): Int = (px ushr 24) and 0xFF

    private val blackInk = argb(255, 17, 17, 17)
    private val whiteInk = argb(255, 250, 250, 250)

    @Test
    fun `monochromeSource preserves alpha directly without carving`() {
        val w = 16
        val h = 16
        val pixels = IntArray(w * h)
        for (y in 4 until 12) {
            for (x in 4 until 12) {
                pixels[y * w + x] = argb(255, 120, 120, 120)
            }
        }
        val out = MinimalistIconProcessor.extractSilhouettePixels(
            pixels = pixels,
            width = w,
            height = h,
            inkColor = blackInk,
            monochromeSource = true
        )
        assertEquals(0, alpha(out[0]))
        assertEquals(blackInk, out[8 * w + 8])
    }

    @Test
    fun `opaque light square with dark glyph carves out background plate`() {
        val w = 24
        val h = 24
        val white = argb(255, 255, 255, 255)
        val dark = argb(255, 20, 24, 30)
        val pixels = IntArray(w * h) { white }
        for (y in 8 until 16) {
            for (x in 8 until 16) {
                pixels[y * w + x] = dark
            }
        }
        val out = MinimalistIconProcessor.extractSilhouettePixels(pixels, w, h, blackInk)
        assertEquals(0, alpha(out[0]))
        assertEquals(0, alpha(out[2 * w + 12]))
        assertEquals(blackInk, out[12 * w + 12])
    }

    @Test
    fun `colored circular badge with transparent corners carves circle and keeps inner white symbol`() {
        val w = 32
        val h = 32
        val green = argb(255, 37, 211, 102)
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(w * h)
        val cx = 15.5
        val cy = 15.5
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d2 = dx * dx + dy * dy
                if (d2 <= 14.5 * 14.5) {
                    pixels[y * w + x] = if (x in 12..19 && y in 12..19) white else green
                }
            }
        }
        val out = MinimalistIconProcessor.extractSilhouettePixels(pixels, w, h, whiteInk)
        assertEquals(0, alpha(out[0]))
        // Outer green badge ring must be carved out, not rendered as a solid disk
        assertEquals(0, alpha(out[16 * w + 4]))
        assertEquals(0, alpha(out[4 * w + 16]))
        // Inner white glyph must survive tinted to inkColor
        assertEquals(whiteInk, out[16 * w + 16])
    }

    @Test
    fun `gradient badge extracts bright low-saturation inner glyph`() {
        val w = 32
        val h = 32
        val white = argb(255, 255, 255, 255)
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = (180 + (x * 70) / w).coerceIn(0, 255)
                val g = (40 + (y * 120) / h).coerceIn(0, 255)
                val b = (220 - (x * 160) / w).coerceIn(0, 255)
                pixels[y * w + x] = if (x in 12..19 && y in 12..19) white else argb(255, r, g, b)
            }
        }
        val out = MinimalistIconProcessor.extractSilhouettePixels(pixels, w, h, whiteInk)
        assertEquals(0, alpha(out[2 * w + 2]))
        assertTrue(alpha(out[16 * w + 16]) > 200)
    }

    @Test
    fun `solid single-color icon falls back safely instead of becoming invisible`() {
        val w = 16
        val h = 16
        val solid = argb(255, 66, 133, 244)
        val pixels = IntArray(w * h) { solid }
        val out = MinimalistIconProcessor.extractSilhouettePixels(pixels, w, h, blackInk)
        assertEquals(blackInk, out[8 * w + 8])
    }
}
