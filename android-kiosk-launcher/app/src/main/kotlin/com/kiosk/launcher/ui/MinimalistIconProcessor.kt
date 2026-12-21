package com.kiosk.launcher.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin pixel processor that converts legacy or adaptive foreground app icons into crisp
 * single-ink minimalist silhouettes instead of rendering opaque badges as solid plated blobs.
 *
 * Kept free of Android framework dependencies so every extraction path is unit-testable on JVM.
 */
object MinimalistIconProcessor {

    /**
     * Converts an ARGB pixel buffer of size [width] x [height] into a single-ink glyph tinted to
     * [inkColor]. When [monochromeSource] is true (e.g. API 33+ `AdaptiveIconDrawable.monochrome`),
     * alpha is preserved directly without background carving.
     */
    fun extractSilhouettePixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        inkColor: Int,
        monochromeSource: Boolean = false
    ): IntArray {
        val total = width * height
        if (width <= 0 || height <= 0 || pixels.size < total) {
            return IntArray(0)
        }

        val inkR = red(inkColor)
        val inkG = green(inkColor)
        val inkB = blue(inkColor)

        if (monochromeSource) {
            return tintAlphaOnly(pixels, total, inkR, inkG, inkB)
        }

        var opaqueCount = 0
        for (i in 0 until total) {
            if (alpha(pixels[i]) > 24) {
                opaqueCount++
            }
        }
        if (opaqueCount == 0) {
            return IntArray(total)
        }

        val coverage = opaqueCount.toFloat() / total.toFloat()
        if (coverage < 0.40f) {
            return tintAlphaOnly(pixels, total, inkR, inkG, inkB)
        }

        val boundarySamples = collectBoundaryOpaquePixels(pixels, width, height)
        if (boundarySamples.isEmpty()) {
            return tintAlphaOnly(pixels, total, inkR, inkG, inkB)
        }

        val dominant = findDominantColor(boundarySamples)
        if (dominant.ratio >= 0.45f) {
            val bgR = dominant.r
            val bgG = dominant.g
            val bgB = dominant.b
            val bgLuma = luma(bgR, bgG, bgB)

            var contrastCount = 0
            val out = IntArray(total)
            for (i in 0 until total) {
                val px = pixels[i]
                val a = alpha(px)
                if (a <= 16) continue
                val r = red(px)
                val g = green(px)
                val b = blue(px)
                val dist = colorDistance(r, g, b, bgR, bgG, bgB)
                val lumaDelta = abs(luma(r, g, b) - bgLuma)
                val combined = max(dist, lumaDelta * 1.25)
                if (combined >= 42.0) {
                    contrastCount++
                }
                val outAlpha = smoothStepAlpha(combined, 26.0, 84.0, a)
                if (outAlpha > 0) {
                    out[i] = argb(outAlpha, inkR, inkG, inkB)
                }
            }

            val contrastRatio = contrastCount.toFloat() / opaqueCount.toFloat()
            return if (contrastRatio in 0.025f..0.82f) {
                out
            } else {
                tintAlphaOnly(pixels, total, inkR, inkG, inkB)
            }
        }

        // Secondary path for gradient-filled badges (e.g. social icons with bright inner symbols).
        var borderLumaSum = 0.0
        var borderSatSum = 0.0
        for (px in boundarySamples) {
            val r = red(px)
            val g = green(px)
            val b = blue(px)
            borderLumaSum += luma(r, g, b)
            borderSatSum += saturation(r, g, b)
        }
        val borderMeanLuma = borderLumaSum / boundarySamples.size
        val borderMeanSat = borderSatSum / boundarySamples.size

        if (coverage >= 0.48f && borderMeanLuma < 190.0 && borderMeanSat >= 0.22) {
            var brightCount = 0
            val out = IntArray(total)
            for (i in 0 until total) {
                val px = pixels[i]
                val a = alpha(px)
                if (a <= 16) continue
                val r = red(px)
                val g = green(px)
                val b = blue(px)
                val l = luma(r, g, b)
                val sat = saturation(r, g, b)
                if (l > 195.0 && sat < 0.28) {
                    val lumFactor = ((l - 175.0) / 65.0).coerceIn(0.0, 1.0)
                    val satFactor = ((0.32 - sat) / 0.22).coerceIn(0.0, 1.0)
                    val outAlpha = (lumFactor * satFactor * a).toInt().coerceIn(0, 255)
                    if (outAlpha > 0) {
                        out[i] = argb(outAlpha, inkR, inkG, inkB)
                        if (outAlpha > 40) brightCount++
                    }
                }
            }
            val brightRatio = brightCount.toFloat() / opaqueCount.toFloat()
            if (brightRatio in 0.025f..0.70f) {
                return out
            }
        }

        return tintAlphaOnly(pixels, total, inkR, inkG, inkB)
    }

    /**
     * Collects opaque pixels around the outer perimeter of the icon. For circular/rounded icons
     * with transparent corners, scans inward from all four sides to sample the badge edge itself.
     */
    private fun collectBoundaryOpaquePixels(pixels: IntArray, width: Int, height: Int): IntArray {
        val samples = ArrayList<Int>(width * 2 + height * 2)
        for (x in 0 until width) {
            // Top scan
            for (y in 0 until height / 3) {
                val px = pixels[y * width + x]
                if (alpha(px) > 180) {
                    samples.add(px)
                    break
                }
            }
            // Bottom scan
            for (y in height - 1 downTo (height * 2) / 3) {
                val px = pixels[y * width + x]
                if (alpha(px) > 180) {
                    samples.add(px)
                    break
                }
            }
        }
        for (y in 0 until height) {
            // Left scan
            for (x in 0 until width / 3) {
                val px = pixels[y * width + x]
                if (alpha(px) > 180) {
                    samples.add(px)
                    break
                }
            }
            // Right scan
            for (x in width - 1 downTo (width * 2) / 3) {
                val px = pixels[y * width + x]
                if (alpha(px) > 180) {
                    samples.add(px)
                    break
                }
            }
        }
        return samples.toIntArray()
    }

    private data class DominantColor(val r: Int, val g: Int, val b: Int, val ratio: Float)

    private fun findDominantColor(samples: IntArray): DominantColor {
        val counts = HashMap<Int, Int>()
        val sumR = HashMap<Int, Long>()
        val sumG = HashMap<Int, Long>()
        val sumB = HashMap<Int, Long>()

        var bestKey = 0
        var bestCount = 0
        for (px in samples) {
            val r = red(px)
            val g = green(px)
            val b = blue(px)
            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            val nextCount = (counts[key] ?: 0) + 1
            counts[key] = nextCount
            sumR[key] = (sumR[key] ?: 0L) + r
            sumG[key] = (sumG[key] ?: 0L) + g
            sumB[key] = (sumB[key] ?: 0L) + b
            if (nextCount > bestCount) {
                bestCount = nextCount
                bestKey = key
            }
        }
        if (bestCount == 0) return DominantColor(0, 0, 0, 0f)
        val c = bestCount.toLong()
        return DominantColor(
            r = ((sumR[bestKey] ?: 0L) / c).toInt().coerceIn(0, 255),
            g = ((sumG[bestKey] ?: 0L) / c).toInt().coerceIn(0, 255),
            b = ((sumB[bestKey] ?: 0L) / c).toInt().coerceIn(0, 255),
            ratio = bestCount.toFloat() / samples.size.toFloat()
        )
    }

    private fun tintAlphaOnly(
        pixels: IntArray,
        total: Int,
        inkR: Int,
        inkG: Int,
        inkB: Int
    ): IntArray {
        val out = IntArray(total)
        for (i in 0 until total) {
            val a = alpha(pixels[i])
            if (a > 12) {
                out[i] = argb(a, inkR, inkG, inkB)
            }
        }
        return out
    }

    private fun smoothStepAlpha(value: Double, low: Double, high: Double, sourceAlpha: Int): Int {
        if (value <= low) return 0
        if (value >= high) return sourceAlpha.coerceIn(0, 255)
        val t = (value - low) / (high - low)
        return (t * sourceAlpha).toInt().coerceIn(0, 255)
    }

    private fun colorDistance(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Double {
        val dr = (r1 - r2).toDouble()
        val dg = (g1 - g2).toDouble()
        val db = (b1 - b2).toDouble()
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun luma(r: Int, g: Int, b: Int): Double = 0.299 * r + 0.587 * g + 0.114 * b

    private fun saturation(r: Int, g: Int, b: Int): Double {
        val hi = max(r, max(g, b)).toDouble()
        val lo = min(r, min(g, b)).toDouble()
        if (hi <= 0.0) return 0.0
        return (hi - lo) / hi
    }

    private fun alpha(px: Int): Int = (px ushr 24) and 0xFF
    private fun red(px: Int): Int = (px ushr 16) and 0xFF
    private fun green(px: Int): Int = (px ushr 8) and 0xFF
    private fun blue(px: Int): Int = px and 0xFF

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or
            ((r and 0xFF) shl 16) or
            ((g and 0xFF) shl 8) or
            (b and 0xFF)
}
