package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.AppIconPresets
import com.kiosk.launcher.data.AppIconPresets.AppIconOverride
import com.kiosk.launcher.data.AppIconPresets.IconShape
import com.kiosk.launcher.data.AppIconPresets.IconStyleMode
import com.kiosk.launcher.data.AppIconPresets.PresetCategory
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig

/**
 * Renders minimalist auto-adjusted app/folder tiles and any of the 50 separate custom presets.
 *
 * Minimalist auto-adjusted icons follow the 3-color palette:
 * - Light mode: `(white, black, themeColor)`
 * - Dark mode: `(black, white, themeColor)`
 */
object AppIconRenderer {

    private val cache = object : LruCache<String, Bitmap>(72) {}

    fun clearCache() {
        cache.evictAll()
    }

    fun renderAppIcon(
        context: Context,
        prefs: KioskPreferences,
        entry: AppEntry,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val override = prefs.appIconOverride(entry.packageName)
        if (override != null) {
            return renderOverride(context, prefs, override, sizePx)
        }
        if (!prefs.minimalistIconsEnabled) {
            if (!mono) return entry.icon
            val key = "raw_mono|${entry.packageName}|$sizePx"
            val cached = cache.get(key)
            if (cached != null) {
                return BitmapDrawable(context.resources, cached)
            }
            val bitmap = applyGrayscale(drawableToBitmap(entry.icon, sizePx))
            cache.put(key, bitmap)
            return BitmapDrawable(context.resources, bitmap)
        }
        val palette = AppearanceController.palette(context, prefs)
        val key = "auto|${entry.packageName}|${palette.isDark}|${palette.theme.id}|${palette.accent.id}|$mono|$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildMinimalistAppBitmap(context, entry.icon, palette, sizePx)
        val bitmap = if (mono) applyGrayscale(base) else base
        cache.put(key, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }

    fun renderOverride(
        context: Context,
        prefs: KioskPreferences,
        override: AppIconOverride,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val palette = AppearanceController.palette(context, prefs)
        val clean = override.normalized()
        val key = "preset|${clean.presetId}|${clean.styleMode.id}|${clean.shape.id}|" +
            "${clean.customAccentId.orEmpty()}|${palette.isDark}|${palette.theme.id}|${palette.accent.id}|$mono|$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildOverrideBitmap(context, palette, clean, sizePx)
        val bitmap = if (mono) applyGrayscale(base) else base
        cache.put(key, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }

    fun renderFolderIcon(
        context: Context,
        prefs: KioskPreferences,
        itemCount: Int = 0,
        sizePx: Int = context.dp(52),
        isLocked: Boolean = false
    ): Drawable {
        val mono = prefs.monochromeLauncher
        if (!prefs.minimalistIconsEnabled) {
            val baseDrawable = ContextCompat.getDrawable(context, R.drawable.ic_folder)
                ?: return BitmapDrawable(context.resources, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            val baseBmp = drawableToBitmap(baseDrawable, sizePx)
            val canvas = Canvas(baseBmp)
            if (isLocked) {
                val lockDrawable = ContextCompat.getDrawable(context, R.drawable.ic_lock_badge)?.mutate()
                if (lockDrawable != null) {
                    val badgeSize = (sizePx * 0.32f).toInt()
                    lockDrawable.setBounds(sizePx - badgeSize - context.dp(2), context.dp(2), sizePx - context.dp(2), badgeSize + context.dp(2))
                    lockDrawable.draw(canvas)
                }
            }
            val finalBmp = if (mono) applyGrayscale(baseBmp) else baseBmp
            return BitmapDrawable(context.resources, finalBmp)
        }
        val palette = AppearanceController.palette(context, prefs)
        val key = "folder|${palette.isDark}|${palette.theme.id}|${palette.accent.id}|$mono|${itemCount.coerceAtMost(4)}|$sizePx|$isLocked"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildMinimalistFolderBitmap(context, palette, itemCount, sizePx, isLocked)
        val bitmap = if (mono) applyGrayscale(base) else base
        cache.put(key, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }

    private fun drawableToBitmap(source: Drawable, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val copy = source.constantState?.newDrawable()?.mutate() ?: source.mutate()
        copy.setBounds(0, 0, size, size)
        copy.draw(canvas)
        return out
    }

    private fun applyGrayscale(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val matrix = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        source.recycle()
        return out
    }

    private fun buildMinimalistAppBitmap(
        context: Context,
        sourceDrawable: Drawable,
        palette: AppThemePalette.ResolvedPalette,
        sizePx: Int
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = IconShape.SQUIRCLE,
            bgColor = palette.iconTileBg,
            strokeColor = palette.iconTileStroke,
            accentColor = palette.iconTileAccent,
            drawAccentIndicator = true
        )

        val glyphSize = (size * 0.52f).toInt().coerceAtLeast(16)
        val glyphBmp = extractMonochromeGlyph(sourceDrawable, glyphSize, palette.iconTileInk)
        val left = (size - glyphSize) / 2f
        val top = (size - glyphSize) / 2f
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(glyphBmp, left, top, bmpPaint)
        glyphBmp.recycle()

        return out
    }

    private fun buildMinimalistFolderBitmap(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        itemCount: Int,
        sizePx: Int,
        isLocked: Boolean = false
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = IconShape.SQUIRCLE,
            bgColor = palette.iconTileBg,
            strokeColor = palette.iconTileStroke,
            accentColor = palette.iconTileAccent,
            drawAccentIndicator = true
        )

        val vector = ContextCompat.getDrawable(context, R.drawable.ic_preset_15_folder)?.mutate()
        if (vector != null) {
            val inset = (size * 0.24f).toInt()
            vector.setBounds(inset, inset, size - inset, size - inset)
            vector.colorFilter = PorterDuffColorFilter(palette.iconTileInk, PorterDuff.Mode.SRC_IN)
            vector.draw(canvas)
        }

        if (isLocked) {
            val lockDrawable = ContextCompat.getDrawable(context, R.drawable.ic_lock_badge)?.mutate()
            if (lockDrawable != null) {
                val badgeSize = (size * 0.32f).toInt()
                lockDrawable.setBounds(size - badgeSize - context.dp(2), context.dp(2), size - context.dp(2), badgeSize + context.dp(2))
                lockDrawable.draw(canvas)
            }
        } else if (itemCount > 0) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.iconTileAccent
                style = Paint.Style.FILL
            }
            val dotR = (size * 0.055f).coerceAtLeast(2f)
            val dots = itemCount.coerceIn(1, 3)
            val spacing = dotR * 2.8f
            val totalW = (dots - 1) * spacing
            val startX = (size / 2f) - (totalW / 2f)
            val cy = size * 0.62f
            for (i in 0 until dots) {
                canvas.drawCircle(startX + i * spacing, cy, dotR, badgePaint)
            }
        }
        return out
    }

    private fun buildOverrideBitmap(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        override: AppIconOverride,
        sizePx: Int
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val resolvedAccent = resolveOverrideAccent(palette, override.customAccentId)

        val bgColor: Int
        val glyphColor: Int
        val strokeColor: Int
        val showAccentIndicator: Boolean

        when (override.styleMode) {
            IconStyleMode.THEME_AUTO -> {
                bgColor = palette.iconTileBg
                glyphColor = palette.iconTileInk
                strokeColor = AppThemePalette.blend(palette.iconTileStroke, resolvedAccent, 0.35f)
                showAccentIndicator = true
            }
            IconStyleMode.MONOCHROME -> {
                bgColor = palette.iconTileBg
                glyphColor = palette.iconTileInk
                strokeColor = if (palette.isDark) 0xFF2D3A4E.toInt() else 0xFFCBD5E1.toInt()
                showAccentIndicator = false
            }
            IconStyleMode.ACCENT_SOLID -> {
                bgColor = resolvedAccent
                glyphColor = LockScreenConfig.contrastingInkFor(resolvedAccent)
                strokeColor = AppThemePalette.blend(resolvedAccent, glyphColor, 0.25f)
                showAccentIndicator = false
            }
            IconStyleMode.INVERTED -> {
                bgColor = palette.iconTileInk
                glyphColor = palette.iconTileBg
                strokeColor = AppThemePalette.blend(palette.iconTileInk, resolvedAccent, 0.45f)
                showAccentIndicator = true
            }
        }

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = override.shape,
            bgColor = bgColor,
            strokeColor = strokeColor,
            accentColor = resolvedAccent,
            drawAccentIndicator = showAccentIndicator
        )

        val vector = ContextCompat.getDrawable(context, presetDrawableRes(override.presetId))?.mutate()
        if (vector != null) {
            val inset = (size * 0.23f).toInt()
            vector.setBounds(inset, inset, size - inset, size - inset)
            vector.colorFilter = PorterDuffColorFilter(glyphColor, PorterDuff.Mode.SRC_IN)
            vector.draw(canvas)
        }

        return out
    }

    private fun resolveOverrideAccent(
        palette: AppThemePalette.ResolvedPalette,
        customAccentId: String?
    ): Int {
        if (customAccentId.isNullOrBlank()) return palette.iconTileAccent
        val accent = LockScreenConfig.LockAccent.fromId(customAccentId)
        return if (palette.isDark) {
            accent.colorArgb
        } else {
            AppThemePalette.lightReadableAccent(accent)
        }
    }

    private fun drawTileBase(
        canvas: Canvas,
        size: Int,
        shape: IconShape,
        bgColor: Int,
        strokeColor: Int,
        accentColor: Int,
        drawAccentIndicator: Boolean
    ) {
        val strokePx = (size * 0.025f).coerceIn(1.5f, 3.5f)
        val halfStroke = strokePx / 2f
        val rect = RectF(halfStroke, halfStroke, size - halfStroke, size - halfStroke)
        val path = buildShapePath(rect, shape)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColor
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)

        if (drawAccentIndicator) {
            canvas.save()
            canvas.clipPath(path)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.FILL
            }
            if (shape == IconShape.CIRCLE) {
                val r = (size * 0.06f).coerceAtLeast(2.5f)
                canvas.drawCircle(size / 2f, size * 0.855f, r, barPaint)
            } else {
                val barW = size * 0.28f
                val barH = (size * 0.055f).coerceAtLeast(2.5f)
                val barLeft = (size - barW) / 2f
                val barTop = size - strokePx - barH * 1.9f
                val barRect = RectF(barLeft, barTop, barLeft + barW, barTop + barH)
                canvas.drawRoundRect(barRect, barH / 2f, barH / 2f, barPaint)
            }
            canvas.restore()
        }
    }

    private fun buildShapePath(rect: RectF, shape: IconShape): Path {
        val path = Path()
        val radius = when (shape) {
            IconShape.SQUIRCLE -> rect.width() * 0.30f
            IconShape.ROUNDED -> rect.width() * 0.18f
            IconShape.CIRCLE -> rect.width() * 0.50f
        }
        path.addRoundRect(rect, radius, radius, Path.Direction.CW)
        return path
    }

    /**
     * Converts any launcher icon (transparent vector, adaptive foreground, or opaque square
     * bitmap) into a clean single-ink silhouette in [inkColor].
     */
    private fun extractMonochromeGlyph(source: Drawable, glyphSize: Int, inkColor: Int): Bitmap {
        val raw = Bitmap.createBitmap(glyphSize, glyphSize, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)
        val copy = source.constantState?.newDrawable()?.mutate() ?: source.mutate()
        copy.setBounds(0, 0, glyphSize, glyphSize)
        copy.draw(rawCanvas)

        val count = glyphSize * glyphSize
        val pixels = IntArray(count)
        raw.getPixels(pixels, 0, glyphSize, 0, 0, glyphSize, glyphSize)
        raw.recycle()

        var opaqueCount = 0
        var lumSum = 0.0
        for (px in pixels) {
            val a = Color.alpha(px)
            if (a > 24) {
                opaqueCount++
                val luma = 0.299 * Color.red(px) + 0.587 * Color.green(px) + 0.114 * Color.blue(px)
                lumSum += luma
            }
        }
        val coverage = opaqueCount.toFloat() / count.toFloat().coerceAtLeast(1f)
        val inkR = Color.red(inkColor)
        val inkG = Color.green(inkColor)
        val inkB = Color.blue(inkColor)

        if (coverage > 0.78f && opaqueCount > 0) {
            // Opaque square/rounded-rect legacy icon: keep higher-contrast foreground strokes as silhouette.
            val cornerPx = pixels[0]
            val cornerLuma = 0.299 * Color.red(cornerPx) + 0.587 * Color.green(cornerPx) + 0.114 * Color.blue(cornerPx)
            val cornerAlpha = Color.alpha(cornerPx)
            val cornerIsLight = cornerAlpha > 200 && cornerLuma > 185.0
            for (i in pixels.indices) {
                val px = pixels[i]
                val a = Color.alpha(px)
                if (a <= 20) {
                    pixels[i] = Color.TRANSPARENT
                    continue
                }
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                val outAlpha = if (cornerIsLight) {
                    ((240.0 - luma).coerceIn(0.0, 210.0) / 210.0 * a).toInt()
                } else {
                    val dist = kotlin.math.abs(luma - cornerLuma)
                    if (dist > 28.0) {
                        ((dist / 160.0).coerceIn(0.0, 1.0) * a).toInt()
                    } else {
                        0
                    }
                }
                pixels[i] = Color.argb(outAlpha.coerceIn(0, 255), inkR, inkG, inkB)
            }
        } else {
            for (i in pixels.indices) {
                val a = Color.alpha(pixels[i])
                pixels[i] = if (a <= 12) Color.TRANSPARENT else Color.argb(a, inkR, inkG, inkB)
            }
        }

        val out = Bitmap.createBitmap(glyphSize, glyphSize, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, glyphSize, 0, 0, glyphSize, glyphSize)
        return out
    }

    @DrawableRes
    fun presetDrawableRes(presetId: Int): Int = when (presetId) {
        1 -> R.drawable.ic_preset_01_phone
        2 -> R.drawable.ic_preset_02_message
        3 -> R.drawable.ic_preset_03_mail
        4 -> R.drawable.ic_preset_04_chat
        5 -> R.drawable.ic_preset_05_contacts
        6 -> R.drawable.ic_preset_06_video
        7 -> R.drawable.ic_preset_07_mic
        8 -> R.drawable.ic_preset_08_notes
        9 -> R.drawable.ic_preset_09_calendar
        10 -> R.drawable.ic_preset_10_tasks
        11 -> R.drawable.ic_preset_11_clock
        12 -> R.drawable.ic_preset_12_alarm
        13 -> R.drawable.ic_preset_13_calculator
        14 -> R.drawable.ic_preset_14_document
        15 -> R.drawable.ic_preset_15_folder
        16 -> R.drawable.ic_preset_16_camera
        17 -> R.drawable.ic_preset_17_gallery
        18 -> R.drawable.ic_preset_18_music
        19 -> R.drawable.ic_preset_19_play
        20 -> R.drawable.ic_preset_20_headphones
        21 -> R.drawable.ic_preset_21_book
        22 -> R.drawable.ic_preset_22_newspaper
        23 -> R.drawable.ic_preset_23_globe
        24 -> R.drawable.ic_preset_24_search
        25 -> R.drawable.ic_preset_25_map
        26 -> R.drawable.ic_preset_26_compass
        27 -> R.drawable.ic_preset_27_weather
        28 -> R.drawable.ic_preset_28_cloud
        29 -> R.drawable.ic_preset_29_download
        30 -> R.drawable.ic_preset_30_shield
        31 -> R.drawable.ic_preset_31_lock
        32 -> R.drawable.ic_preset_32_key
        33 -> R.drawable.ic_preset_33_settings
        34 -> R.drawable.ic_preset_34_terminal
        35 -> R.drawable.ic_preset_35_wifi
        36 -> R.drawable.ic_preset_36_battery
        37 -> R.drawable.ic_preset_37_timer
        38 -> R.drawable.ic_preset_38_flame
        39 -> R.drawable.ic_preset_39_heart
        40 -> R.drawable.ic_preset_40_leaf
        41 -> R.drawable.ic_preset_41_moon
        42 -> R.drawable.ic_preset_42_sun
        43 -> R.drawable.ic_preset_43_trophy
        44 -> R.drawable.ic_preset_44_briefcase
        45 -> R.drawable.ic_preset_45_graduation
        46 -> R.drawable.ic_preset_46_cart
        47 -> R.drawable.ic_preset_47_wallet
        48 -> R.drawable.ic_preset_48_star
        49 -> R.drawable.ic_preset_49_diamond
        50 -> R.drawable.ic_preset_50_bolt
        else -> R.drawable.ic_preset_01_phone
    }

    @StringRes
    fun categoryLabelRes(category: PresetCategory): Int = when (category) {
        PresetCategory.COMMUNICATION -> R.string.icon_cat_comm
        PresetCategory.PRODUCTIVITY -> R.string.icon_cat_prod
        PresetCategory.MEDIA -> R.string.icon_cat_media
        PresetCategory.WEB_TRAVEL -> R.string.icon_cat_web
        PresetCategory.SECURITY_SYSTEM -> R.string.icon_cat_security
        PresetCategory.FOCUS_LIFESTYLE -> R.string.icon_cat_focus
        PresetCategory.SYMBOLS_WORK -> R.string.icon_cat_symbols
    }

    fun buildPresetCatalogPreview(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        preset: AppIconPresets.AppIconPreset,
        styleMode: IconStyleMode,
        shape: IconShape,
        customAccentId: String?,
        sizePx: Int = context.dp(44)
    ): Drawable = BitmapDrawable(
        context.resources,
        buildOverrideBitmap(
            context = context,
            palette = palette,
            override = AppIconOverride(
                presetId = preset.id,
                styleMode = styleMode,
                shape = shape,
                customAccentId = customAccentId
            ),
            sizePx = sizePx
        )
    )
}
