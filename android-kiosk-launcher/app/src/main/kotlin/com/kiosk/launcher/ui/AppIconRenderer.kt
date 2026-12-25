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
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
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
 * Renders minimalist auto-adjusted app/folder tiles and any of the 100 separate custom presets.
 *
 * Minimalist auto-adjusted icons follow the 3-color palette:
 * - Light mode: `(white, black, themeColor)`
 * - Dark mode: `(black, white, themeColor)`
 */
object AppIconRenderer {

    private val maxCacheBytes: Int = (Runtime.getRuntime().maxMemory() / 12L)
        .toInt()
        .coerceIn(4 * 1024 * 1024, 24 * 1024 * 1024)

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prewarmGeneration = AtomicInteger(0)
    private val prewarmExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "kiosk-icon-prewarm").apply { isDaemon = true }
    }

    private val grayscaleFilter: ColorMatrixColorFilter by lazy {
        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    }
    private val sharedBitmapPaint = ThreadLocal.withInitial {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    private val sharedShapePaint = ThreadLocal.withInitial {
        Paint(Paint.ANTI_ALIAS_FLAG)
    }

    fun clearCache() {
        prewarmGeneration.incrementAndGet()
        cache.evictAll()
    }

    fun trimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> clearCache()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                cache.trimToSize(maxCacheBytes / 4)
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                cache.trimToSize(maxCacheBytes / 2)
            }
        }
    }

    fun invalidatePackage(packageName: String?) {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return
        val marker = "|$pkg|"
        cache.snapshot().keys.forEach { key ->
            if (key.contains(marker)) {
                cache.remove(key)
            }
        }
    }

    private fun globalAutoOverride(prefs: KioskPreferences): AppIconOverride = AppIconOverride(
        presetId = 1,
        styleMode = prefs.globalIconStyle,
        shape = prefs.globalIconShape,
        customAccentId = prefs.globalIconAccent,
        autoMinimal = true
    ).normalized()

    fun appearanceSignature(context: Context, prefs: KioskPreferences): String {
        val palette = AppearanceController.palette(context, prefs)
        return "${prefs.minimalistIconsEnabled}|${prefs.monochromeLauncher}|" +
            "${prefs.globalIconStyle.id}|${prefs.globalIconShape.id}|${prefs.globalIconAccent.orEmpty()}|" +
            "${prefs.homeIconSizeDp}|${prefs.homeLayoutMode}|" +
            "${prefs.appIconOverrides().hashCode()}|${prefs.folderIconOverrides().hashCode()}|" +
            "${palette.isDark}|${palette.isAmoled}|${palette.theme.id}|${palette.accent.id}|" +
            "${palette.uiAccent}|${palette.iconTileBg}"
    }

    private fun paletteCacheToken(palette: AppThemePalette.ResolvedPalette): String =
        "${palette.isDark}|${palette.isAmoled}|${palette.theme.id}|${palette.accent.id}|" +
            "${palette.iconTileBg}|${palette.iconTileAccent}"

    fun renderAppIconFastOrPlaceholder(
        context: Context,
        prefs: KioskPreferences,
        entry: AppEntry,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val override = prefs.appIconOverride(entry.packageName)
        if (override != null) {
            if (!override.autoMinimal) {
                return renderOverride(context, prefs, override, sizePx)
            }
            val palette = AppearanceController.palette(context, prefs)
            val clean = override.normalized()
            val key = "auto_ov|${entry.packageName}|${clean.styleMode.id}|${clean.shape.id}|" +
                "${clean.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx"
            cache.get(key)?.let { return BitmapDrawable(context.resources, it) }
            return entry.icon
        }
        if (!prefs.minimalistIconsEnabled) {
            if (!mono) return entry.icon
            val key = "raw_mono|${entry.packageName}|$sizePx"
            cache.get(key)?.let { return BitmapDrawable(context.resources, it) }
            return entry.icon
        }
        val palette = AppearanceController.palette(context, prefs)
        val g = globalAutoOverride(prefs)
        val key = "auto|${entry.packageName}|${g.styleMode.id}|${g.shape.id}|" +
            "${g.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx"
        cache.get(key)?.let { return BitmapDrawable(context.resources, it) }
        return entry.icon
    }

    fun prewarmHomeIconsAsync(
        context: Context,
        prefs: KioskPreferences,
        items: List<HomeItem>,
        sizePx: Int = context.dp(52),
        onBatchReady: (Set<String>) -> Unit
    ) {
        val mono = prefs.monochromeLauncher
        val minimalist = prefs.minimalistIconsEnabled
        val palette = AppearanceController.palette(context, prefs)
        val paletteToken = paletteCacheToken(palette)
        val overrides = prefs.appIconOverrides()
        val g = globalAutoOverride(prefs)

        val pending = ArrayList<AppEntry>()
        for (item in items) {
            if (item !is HomeItem.App) continue
            val entry = item.entry
            val ov = overrides[entry.packageName]
            val key = when {
                ov != null && ov.autoMinimal -> {
                    val clean = ov.normalized()
                    "auto_ov|${entry.packageName}|${clean.styleMode.id}|${clean.shape.id}|" +
                        "${clean.customAccentId.orEmpty()}|$paletteToken|$mono|$sizePx"
                }
                ov != null -> {
                    val clean = ov.normalized()
                    "preset|${clean.presetId}|${clean.styleMode.id}|${clean.shape.id}|" +
                        "${clean.customAccentId.orEmpty()}|$paletteToken|$mono|$sizePx"
                }
                !minimalist && mono -> "raw_mono|${entry.packageName}|$sizePx"
                minimalist -> "auto|${entry.packageName}|${g.styleMode.id}|${g.shape.id}|" +
                    "${g.customAccentId.orEmpty()}|$paletteToken|$mono|$sizePx"
                else -> null
            } ?: continue
            if (cache.get(key) == null) {
                pending.add(entry)
            }
        }
        if (pending.isEmpty()) return

        val appCtx = context.applicationContext
        val generation = prewarmGeneration.incrementAndGet()
        prewarmExecutor.execute {
            val readyIds = LinkedHashSet<String>()
            for (entry in pending) {
                if (prewarmGeneration.get() != generation) return@execute
                runCatching { renderAppIconWithPalette(appCtx, prefs, palette, entry, sizePx) }
                readyIds.add("app:${entry.packageName}")
                if (readyIds.size >= 8) {
                    val batch = readyIds.toSet()
                    readyIds.clear()
                    mainHandler.post {
                        if (prewarmGeneration.get() == generation) {
                            onBatchReady(batch)
                        }
                    }
                }
            }
            if (readyIds.isNotEmpty() && prewarmGeneration.get() == generation) {
                val tail = readyIds.toSet()
                mainHandler.post {
                    if (prewarmGeneration.get() == generation) {
                        onBatchReady(tail)
                    }
                }
            }
        }
    }

    fun renderAppIcon(
        context: Context,
        prefs: KioskPreferences,
        entry: AppEntry,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val palette = AppearanceController.palette(context, prefs)
        return renderAppIconWithPalette(context, prefs, palette, entry, sizePx)
    }

    private fun renderAppIconWithPalette(
        context: Context,
        prefs: KioskPreferences,
        palette: AppThemePalette.ResolvedPalette,
        entry: AppEntry,
        sizePx: Int
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val override = prefs.appIconOverride(entry.packageName)
        if (override != null) {
            return if (override.autoMinimal) {
                renderAutoMinimalAppWithPalette(context, palette, mono, entry.packageName, entry.icon, override, sizePx)
            } else {
                renderOverrideWithPalette(context, palette, mono, override, sizePx)
            }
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
        val g = globalAutoOverride(prefs)
        val key = "auto|${entry.packageName}|${g.styleMode.id}|${g.shape.id}|" +
            "${g.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildStyledMinimalistAppBitmap(entry.icon, palette, g, sizePx)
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
        val palette = AppearanceController.palette(context, prefs)
        return renderOverrideWithPalette(context, palette, prefs.monochromeLauncher, override, sizePx)
    }

    private fun renderOverrideWithPalette(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        mono: Boolean,
        override: AppIconOverride,
        sizePx: Int
    ): Drawable {
        val clean = override.normalized()
        val key = "preset|${clean.presetId}|${clean.styleMode.id}|${clean.shape.id}|" +
            "${clean.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx"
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
        isLocked: Boolean = false,
        folderId: String? = null
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val override = folderId?.takeIf { it.isNotBlank() }?.let { prefs.folderIconOverride(it) }
        if (override != null) {
            if (override.autoMinimal) {
                return renderAutoMinimalFolder(context, prefs, override, itemCount, sizePx, isLocked)
            }
            val palette = AppearanceController.palette(context, prefs)
            val clean = override.normalized()
            val key = "folder_override|${clean.presetId}|${clean.styleMode.id}|${clean.shape.id}|" +
                "${clean.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx|$isLocked"
            val cached = cache.get(key)
            if (cached != null) {
                return BitmapDrawable(context.resources, cached)
            }
            val base = buildOverrideBitmap(context, palette, clean, sizePx)
            val bitmap = if (mono) applyGrayscale(base) else base
            cache.put(key, bitmap)
            return BitmapDrawable(context.resources, bitmap)
        }
        if (!prefs.minimalistIconsEnabled) {
            val baseDrawable = ContextCompat.getDrawable(context, R.drawable.ic_folder)
                ?: return BitmapDrawable(context.resources, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            val baseBmp = drawableToBitmap(baseDrawable, sizePx)
            val finalBmp = if (mono) applyGrayscale(baseBmp) else baseBmp
            return BitmapDrawable(context.resources, finalBmp)
        }
        val palette = AppearanceController.palette(context, prefs)
        val g = globalAutoOverride(prefs)
        val key = "folder|${g.styleMode.id}|${g.shape.id}|${g.customAccentId.orEmpty()}|" +
            "${paletteCacheToken(palette)}|$mono|${itemCount.coerceAtMost(4)}|$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildStyledMinimalistFolderBitmap(context, palette, g, itemCount, sizePx, isLocked)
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
        val paint = sharedBitmapPaint.get()!!.apply {
            colorFilter = grayscaleFilter
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        paint.colorFilter = null
        source.recycle()
        return out
    }

    fun renderGlobalPreviewApp(
        context: Context,
        prefs: KioskPreferences,
        styleMode: IconStyleMode,
        shape: IconShape,
        customAccentId: String?,
        minimalist: Boolean,
        monochrome: Boolean,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val palette = AppearanceController.palette(context, prefs)
        val clean = AppIconOverride(
            presetId = 23,
            styleMode = styleMode,
            shape = shape,
            customAccentId = customAccentId,
            autoMinimal = minimalist
        ).normalized()
        val base = if (minimalist) {
            buildOverrideBitmap(context, palette, clean, sizePx)
        } else {
            val sample = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
                ?: ContextCompat.getDrawable(context, R.drawable.ic_preset_23_globe)
            if (sample != null) {
                drawableToBitmap(sample, sizePx)
            } else {
                Bitmap.createBitmap(sizePx.coerceAtLeast(32), sizePx.coerceAtLeast(32), Bitmap.Config.ARGB_8888)
            }
        }
        val finalBmp = if (monochrome) applyGrayscale(base) else base
        return BitmapDrawable(context.resources, finalBmp)
    }

    fun renderGlobalPreviewFolder(
        context: Context,
        prefs: KioskPreferences,
        styleMode: IconStyleMode,
        shape: IconShape,
        customAccentId: String?,
        minimalist: Boolean,
        monochrome: Boolean,
        sizePx: Int = context.dp(52)
    ): Drawable {
        val palette = AppearanceController.palette(context, prefs)
        val clean = AppIconOverride(
            presetId = 15,
            styleMode = styleMode,
            shape = shape,
            customAccentId = customAccentId,
            autoMinimal = true
        ).normalized()
        val base = if (minimalist) {
            buildStyledMinimalistFolderBitmap(context, palette, clean, 3, sizePx, false)
        } else {
            val folderDrawable = ContextCompat.getDrawable(context, R.drawable.ic_folder)
            if (folderDrawable != null) {
                drawableToBitmap(folderDrawable, sizePx)
            } else {
                Bitmap.createBitmap(sizePx.coerceAtLeast(32), sizePx.coerceAtLeast(32), Bitmap.Config.ARGB_8888)
            }
        }
        val finalBmp = if (monochrome) applyGrayscale(base) else base
        return BitmapDrawable(context.resources, finalBmp)
    }

    private data class TileStyleColors(
        val bgColor: Int,
        val glyphColor: Int,
        val strokeColor: Int,
        val accentColor: Int,
        val showAccentIndicator: Boolean
    )

    private fun resolveTileStyleColors(
        palette: AppThemePalette.ResolvedPalette,
        styleMode: IconStyleMode,
        customAccentId: String?
    ): TileStyleColors {
        val resolvedAccent = resolveOverrideAccent(palette, customAccentId)
        return when (styleMode) {
            IconStyleMode.THEME_AUTO -> TileStyleColors(
                bgColor = palette.iconTileBg,
                glyphColor = palette.iconTileInk,
                strokeColor = AppThemePalette.blend(palette.iconTileStroke, resolvedAccent, 0.35f),
                accentColor = resolvedAccent,
                showAccentIndicator = true
            )
            IconStyleMode.MONOCHROME -> TileStyleColors(
                bgColor = palette.iconTileBg,
                glyphColor = palette.iconTileInk,
                strokeColor = palette.cardStroke,
                accentColor = resolvedAccent,
                showAccentIndicator = false
            )
            IconStyleMode.ACCENT_SOLID -> {
                val isBrightWhiteInDark = palette.isDark &&
                    LockScreenConfig.relativeLuminance(resolvedAccent) > 0.72
                val tileBg = if (isBrightWhiteInDark) {
                    AppThemePalette.blend(palette.surfaceAlt, resolvedAccent, 0.22f)
                } else {
                    resolvedAccent
                }
                val ink = LockScreenConfig.contrastingInkFor(tileBg)
                TileStyleColors(
                    bgColor = tileBg,
                    glyphColor = ink,
                    strokeColor = AppThemePalette.blend(tileBg, resolvedAccent, 0.45f),
                    accentColor = resolvedAccent,
                    showAccentIndicator = false
                )
            }
            IconStyleMode.INVERTED -> {
                val tonalBg = AppThemePalette.blend(palette.surfaceAlt, resolvedAccent, if (palette.isDark) 0.16f else 0.10f)
                TileStyleColors(
                    bgColor = tonalBg,
                    glyphColor = palette.iconTileInk,
                    strokeColor = AppThemePalette.blend(palette.cardStroke, resolvedAccent, 0.55f),
                    accentColor = resolvedAccent,
                    showAccentIndicator = true
                )
            }
        }
    }

    fun renderAutoMinimalPreview(
        context: Context,
        prefs: KioskPreferences,
        sourceDrawable: Drawable?,
        override: AppIconOverride,
        isFolder: Boolean,
        sizePx: Int = context.dp(56)
    ): Drawable {
        val palette = AppearanceController.palette(context, prefs)
        val clean = override.normalized()
        val bmp = if (isFolder || sourceDrawable == null) {
            buildStyledMinimalistFolderBitmap(context, palette, clean, 0, sizePx, false)
        } else {
            buildStyledMinimalistAppBitmap(sourceDrawable, palette, clean, sizePx)
        }
        val finalBmp = if (prefs.monochromeLauncher) applyGrayscale(bmp) else bmp
        return BitmapDrawable(context.resources, finalBmp)
    }

    private fun renderAutoMinimalAppWithPalette(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        mono: Boolean,
        packageName: String,
        sourceDrawable: Drawable,
        override: AppIconOverride,
        sizePx: Int
    ): Drawable {
        val clean = override.normalized()
        val key = "auto_ov|$packageName|${clean.styleMode.id}|${clean.shape.id}|" +
            "${clean.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|$mono|$sizePx"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildStyledMinimalistAppBitmap(sourceDrawable, palette, clean, sizePx)
        val bitmap = if (mono) applyGrayscale(base) else base
        cache.put(key, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }

    private fun renderAutoMinimalFolder(
        context: Context,
        prefs: KioskPreferences,
        override: AppIconOverride,
        itemCount: Int,
        sizePx: Int,
        isLocked: Boolean
    ): Drawable {
        val mono = prefs.monochromeLauncher
        val palette = AppearanceController.palette(context, prefs)
        val clean = override.normalized()
        val key = "folder_auto_ov|${clean.styleMode.id}|${clean.shape.id}|" +
            "${clean.customAccentId.orEmpty()}|${paletteCacheToken(palette)}|" +
            "$mono|${itemCount.coerceAtMost(4)}|$sizePx|$isLocked"
        val cached = cache.get(key)
        if (cached != null) {
            return BitmapDrawable(context.resources, cached)
        }
        val base = buildStyledMinimalistFolderBitmap(context, palette, clean, itemCount, sizePx, isLocked)
        val bitmap = if (mono) applyGrayscale(base) else base
        cache.put(key, bitmap)
        return BitmapDrawable(context.resources, bitmap)
    }

    private fun buildStyledMinimalistAppBitmap(
        sourceDrawable: Drawable,
        palette: AppThemePalette.ResolvedPalette,
        override: AppIconOverride,
        sizePx: Int
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val colors = resolveTileStyleColors(palette, override.styleMode, override.customAccentId)

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = override.shape,
            bgColor = colors.bgColor,
            strokeColor = colors.strokeColor,
            accentColor = colors.accentColor,
            drawAccentIndicator = colors.showAccentIndicator
        )

        val glyphSize = (size * 0.58f).toInt().coerceAtLeast(18)
        val glyphBmp = extractMonochromeGlyph(sourceDrawable, glyphSize, colors.glyphColor)
        val left = (size - glyphSize) / 2f
        val top = (size - glyphSize) / 2f
        val bmpPaint = sharedBitmapPaint.get()!!.apply { colorFilter = null }
        canvas.drawBitmap(glyphBmp, left, top, bmpPaint)
        glyphBmp.recycle()
        return out
    }

    private fun buildStyledMinimalistFolderBitmap(
        context: Context,
        palette: AppThemePalette.ResolvedPalette,
        override: AppIconOverride,
        itemCount: Int,
        sizePx: Int,
        isLocked: Boolean
    ): Bitmap {
        val size = sizePx.coerceAtLeast(32)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val colors = resolveTileStyleColors(palette, override.styleMode, override.customAccentId)

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = override.shape,
            bgColor = colors.bgColor,
            strokeColor = colors.strokeColor,
            accentColor = colors.accentColor,
            drawAccentIndicator = colors.showAccentIndicator
        )

        val vector = ContextCompat.getDrawable(context, R.drawable.ic_preset_15_folder)?.mutate()
        if (vector != null) {
            val inset = (size * 0.24f).toInt()
            vector.setBounds(inset, inset, size - inset, size - inset)
            vector.colorFilter = PorterDuffColorFilter(colors.glyphColor, PorterDuff.Mode.SRC_IN)
            vector.draw(canvas)
        }

        if (itemCount > 0) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.accentColor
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

        val colors = resolveTileStyleColors(palette, override.styleMode, override.customAccentId)

        drawTileBase(
            canvas = canvas,
            size = size,
            shape = override.shape,
            bgColor = colors.bgColor,
            strokeColor = colors.strokeColor,
            accentColor = colors.accentColor,
            drawAccentIndicator = colors.showAccentIndicator
        )

        val vector = ContextCompat.getDrawable(context, presetDrawableRes(override.presetId))?.mutate()
        if (vector != null) {
            val inset = (size * 0.23f).toInt()
            vector.setBounds(inset, inset, size - inset, size - inset)
            vector.colorFilter = PorterDuffColorFilter(colors.glyphColor, PorterDuff.Mode.SRC_IN)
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

        val fillPaint = sharedShapePaint.get()!!.apply {
            color = bgColor
            style = Paint.Style.FILL
            strokeWidth = 0f
        }
        canvas.drawPath(path, fillPaint)

        val strokePaint = sharedShapePaint.get()!!.apply {
            color = strokeColor
            style = Paint.Style.STROKE
            this.strokeWidth = strokePx
        }
        canvas.drawPath(path, strokePaint)

        if (drawAccentIndicator) {
            canvas.save()
            canvas.clipPath(path)
            val barPaint = sharedShapePaint.get()!!.apply {
                color = accentColor
                style = Paint.Style.FILL
                strokeWidth = 0f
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
     * Converts any launcher icon into a clean single-ink silhouette in [inkColor]:
     * 1. On API 33+, uses `AdaptiveIconDrawable.monochrome` directly when provided by the app.
     * 2. On API 26+, renders only `AdaptiveIconDrawable.foreground` (never its background plate)
     *    scaled to match the adaptive safe zone, then runs silhouette cleanup.
     * 3. For legacy drawables, samples outer/edge boundaries to carve away opaque square,
     *    circular, or gradient icon plates while preserving transparent vector glyphs.
     */
    private fun extractMonochromeGlyph(source: Drawable, glyphSize: Int, inkColor: Int): Bitmap {
        var layerToRender: Drawable = source
        var monochromeSource = false
        var adaptiveSafeZoneCrop = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source is AdaptiveIconDrawable) {
            val monoLayer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                source.monochrome
            } else {
                null
            }
            val fgLayer = source.foreground
            if (monoLayer != null) {
                layerToRender = monoLayer
                monochromeSource = true
                adaptiveSafeZoneCrop = true
            } else if (fgLayer != null) {
                layerToRender = fgLayer
                adaptiveSafeZoneCrop = true
            }
        }

        val raw = Bitmap.createBitmap(glyphSize, glyphSize, Bitmap.Config.ARGB_8888)
        val rawCanvas = Canvas(raw)
        val copy = layerToRender.constantState?.newDrawable()?.mutate() ?: layerToRender.mutate()
        if (adaptiveSafeZoneCrop) {
            // Adaptive icon layers span 108dp around a 72dp safe zone; expand bounds slightly so
            // the inner foreground vector fills the minimalist tile cleanly without clipping.
            val bleed = (glyphSize * 0.20f).toInt()
            copy.setBounds(-bleed, -bleed, glyphSize + bleed, glyphSize + bleed)
        } else {
            copy.setBounds(0, 0, glyphSize, glyphSize)
        }
        copy.draw(rawCanvas)

        val count = glyphSize * glyphSize
        val pixels = IntArray(count)
        raw.getPixels(pixels, 0, glyphSize, 0, 0, glyphSize, glyphSize)
        raw.recycle()

        val processed = MinimalistIconProcessor.extractSilhouettePixels(
            pixels = pixels,
            width = glyphSize,
            height = glyphSize,
            inkColor = inkColor,
            monochromeSource = monochromeSource
        )

        val out = Bitmap.createBitmap(glyphSize, glyphSize, Bitmap.Config.ARGB_8888)
        out.setPixels(processed, 0, glyphSize, 0, 0, glyphSize, glyphSize)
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
        51 -> R.drawable.ic_preset_51_group
        52 -> R.drawable.ic_preset_52_broadcast
        53 -> R.drawable.ic_preset_53_megaphone
        54 -> R.drawable.ic_preset_54_voicemail
        55 -> R.drawable.ic_preset_55_inbox
        56 -> R.drawable.ic_preset_56_send
        57 -> R.drawable.ic_preset_57_rss
        58 -> R.drawable.ic_preset_58_headset
        59 -> R.drawable.ic_preset_59_clipboard
        60 -> R.drawable.ic_preset_60_pin
        61 -> R.drawable.ic_preset_61_bookmark
        62 -> R.drawable.ic_preset_62_edit
        63 -> R.drawable.ic_preset_63_scissors
        64 -> R.drawable.ic_preset_64_archive
        65 -> R.drawable.ic_preset_65_printer
        66 -> R.drawable.ic_preset_66_qr
        67 -> R.drawable.ic_preset_67_film
        68 -> R.drawable.ic_preset_68_podcast
        69 -> R.drawable.ic_preset_69_radio
        70 -> R.drawable.ic_preset_70_palette
        71 -> R.drawable.ic_preset_71_image_stack
        72 -> R.drawable.ic_preset_72_mic_off
        73 -> R.drawable.ic_preset_73_library
        74 -> R.drawable.ic_preset_74_link
        75 -> R.drawable.ic_preset_75_wifi_off
        76 -> R.drawable.ic_preset_76_satellite
        77 -> R.drawable.ic_preset_77_car
        78 -> R.drawable.ic_preset_78_bus
        79 -> R.drawable.ic_preset_79_flight
        80 -> R.drawable.ic_preset_80_location_pin
        81 -> R.drawable.ic_preset_81_fingerprint
        82 -> R.drawable.ic_preset_82_eye
        83 -> R.drawable.ic_preset_83_firewall
        84 -> R.drawable.ic_preset_84_bug
        85 -> R.drawable.ic_preset_85_chip
        86 -> R.drawable.ic_preset_86_storage
        87 -> R.drawable.ic_preset_87_sliders
        88 -> R.drawable.ic_preset_88_dumbbell
        89 -> R.drawable.ic_preset_89_water
        90 -> R.drawable.ic_preset_90_bed
        91 -> R.drawable.ic_preset_91_meditation
        92 -> R.drawable.ic_preset_92_pulse
        93 -> R.drawable.ic_preset_93_nutrition
        94 -> R.drawable.ic_preset_94_hourglass
        95 -> R.drawable.ic_preset_95_bank
        96 -> R.drawable.ic_preset_96_receipt
        97 -> R.drawable.ic_preset_97_card
        98 -> R.drawable.ic_preset_98_package_box
        99 -> R.drawable.ic_preset_99_tag
        100 -> R.drawable.ic_preset_100_flag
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
