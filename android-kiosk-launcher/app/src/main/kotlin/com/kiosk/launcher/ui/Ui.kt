package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig.LockClockStyle
import kotlin.math.roundToInt

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.colorOf(resId: Int): Int = ContextCompat.getColor(this, resId)

/**
 * Typography and 60fps spatial motion system for Ironclax OS.
 */
internal object UiTypography {
    val DISPLAY: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    val GEOMETRIC: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val BODY: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val THIN: Typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    val LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val BLACK: Typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
    val CONDENSED_BOLD: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val SERIF_DISPLAY: Typeface = Typeface.create("serif", Typeface.NORMAL)
    val MONO: Typeface = Typeface.create("monospace", Typeface.NORMAL)
    val MONO_BOLD: Typeface = Typeface.create("monospace", Typeface.BOLD)

    fun applyClockStyle(view: TextView, style: LockClockStyle) {
        when (style) {
            LockClockStyle.EDITORIAL -> {
                view.typeface = THIN
                view.letterSpacing = -0.04f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.GEOMETRIC -> {
                view.typeface = GEOMETRIC
                view.letterSpacing = 0.03f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.BOLD -> {
                view.typeface = BLACK
                view.letterSpacing = -0.03f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.STACKED -> {
                view.typeface = CONDENSED_BOLD
                view.letterSpacing = -0.02f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.RETRO -> {
                view.typeface = Typeface.create("monospace", Typeface.BOLD_ITALIC)
                view.letterSpacing = 0.06f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.SERIF -> {
                view.typeface = SERIF_DISPLAY
                view.letterSpacing = -0.02f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.TECH_MONO -> {
                view.typeface = MONO
                view.letterSpacing = 0.04f
                view.fontFeatureSettings = "tnum"
            }
            LockClockStyle.COMPACT -> {
                view.typeface = LIGHT
                view.letterSpacing = -0.01f
                view.fontFeatureSettings = "tnum"
            }
        }
    }
}

internal fun TextView.applyDisplayTypography(condensed: Boolean = false) {
    typeface = if (condensed) UiTypography.CONDENSED_BOLD else UiTypography.DISPLAY
    letterSpacing = if (condensed) -0.01f else -0.015f
}

internal fun TextView.applyMonoTypography(bold: Boolean = false) {
    typeface = if (bold) UiTypography.MONO_BOLD else UiTypography.MONO
    fontFeatureSettings = "tnum"
}

/**
 * Hardware-accelerated 60fps tactile 3D press reaction (scaleX/scaleY/translationZ only)
 * for cards, tiles, and quick controls. Honors system animator scale.
 */
internal fun View.enable3DPressPhysics(
    pressedScale: Float = 0.97f,
    restingTranslationZ: Float = 0f
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && restingTranslationZ != 0f) {
        translationZ = context.dp(restingTranslationZ.roundToInt()).toFloat()
    }
    setOnTouchListener { v, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val anim = v.animate()
                    .scaleX(pressedScale)
                    .scaleY(pressedScale)
                    .setDuration(80L)
                    .withLayer()
                if (restingTranslationZ != 0f) anim.translationZ(0f)
                anim.start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val anim = v.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(190L)
                    .setInterpolator(OvershootInterpolator(1.35f))
                    .withLayer()
                if (restingTranslationZ != 0f) {
                    anim.translationZ(v.context.dp(restingTranslationZ.roundToInt()).toFloat())
                }
                anim.start()
            }
        }
        false
    }
}

/**
 * Staggers compositor-only entrance transitions (`alpha`, `translationY`, `scaleX/Y`)
 * across a list of visible 3D cards or section containers at 60fps.
 */
internal fun Context.animateEntrance3D(views: List<View>, baseDelayMs: Long = 24L) {
    val scale = runCatching {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    if (scale <= 0f) return

    val offset = dp(12).toFloat()
    views.forEachIndexed { idx, view ->
        if (view.visibility != View.VISIBLE) return@forEachIndexed
        view.alpha = 0f
        view.translationY = offset
        view.scaleX = 0.985f
        view.scaleY = 0.985f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay((idx * baseDelayMs).coerceAtMost(220L))
            .setDuration(240L)
            .setInterpolator(OvershootInterpolator(0.85f))
            .withLayer()
            .start()
    }
}

internal fun applyTypographyHierarchy(root: View) {
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            applyTypographyHierarchy(root.getChildAt(i))
        }
    }
}

/**
 * Enables Android 15 (API 35) edge-to-edge display while keeping the top bar clear of
 * the status bar/display cutout and the bottom scrollable/content view clear of the
 * navigation bar and IME.
 */
internal fun AppCompatActivity.syncSystemBarAppearance(prefs: KioskPreferences = KioskPreferences(this)) {
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    val isDark = AppearanceController.isEffectiveDark(this, prefs)
    controller.isAppearanceLightStatusBars = !isDark
    controller.isAppearanceLightNavigationBars = !isDark
}

internal fun AppCompatActivity.applyEdgeToEdge(topView: View, bottomView: View) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    syncSystemBarAppearance()
    val topBaseLeft = topView.paddingLeft
    val topBaseTop = topView.paddingTop
    val topBaseRight = topView.paddingRight
    val topBaseBottom = topView.paddingBottom

    val bottomBaseLeft = bottomView.paddingLeft
    val bottomBaseTop = bottomView.paddingTop
    val bottomBaseRight = bottomView.paddingRight
    val bottomBaseBottom = bottomView.paddingBottom

    ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
        val topBars = insets.getInsets(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val bottomBars = insets.getInsets(
            WindowInsetsCompat.Type.navigationBars() or
                WindowInsetsCompat.Type.ime() or
                WindowInsetsCompat.Type.displayCutout()
        )
        topView.setPadding(
            topBaseLeft + topBars.left,
            topBaseTop + topBars.top,
            topBaseRight + topBars.right,
            topBaseBottom
        )
        if (bottomView === topView) {
            bottomView.setPadding(
                topBaseLeft + maxOf(topBars.left, bottomBars.left),
                topBaseTop + topBars.top,
                topBaseRight + maxOf(topBars.right, bottomBars.right),
                bottomBaseBottom + bottomBars.bottom
            )
        } else {
            bottomView.setPadding(
                bottomBaseLeft + bottomBars.left,
                bottomBaseTop,
                bottomBaseRight + bottomBars.right,
                bottomBaseBottom + bottomBars.bottom
            )
        }
        insets
    }
}
