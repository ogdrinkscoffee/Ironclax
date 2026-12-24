package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.kiosk.launcher.admin.PowerModeManager
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig.LockClockStyle
import kotlin.math.roundToInt

private val WELCOME_EASE_SETTLE = PathInterpolator(0.16f, 1f, 0.3f, 1f)

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun Context.colorOf(resId: Int): Int = ContextCompat.getColor(this, resId)

/**
 * Returns true when the OS animator duration scale is set to zero (reduced motion).
 */
internal fun Context.isReducedMotionEnabled(): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return scale <= 0f
}

/**
 * Contextual native haptic cues that gracefully degrade to supported constants on older APIs.
 */
internal fun View.hapticConfirm() {
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.VIRTUAL_KEY
    }
    performHapticFeedback(code)
}

internal fun View.hapticReject() {
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.REJECT
    } else {
        HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(code)
}

internal fun View.hapticTick() {
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
        HapticFeedbackConstants.CLOCK_TICK
    } else {
        HapticFeedbackConstants.KEYBOARD_TAP
    }
    performHapticFeedback(code)
}

internal fun View.hapticLightTap() {
    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
}

/**
 * Modern Android 14+ close transition honoring system reduced-motion settings.
 */
@Suppress("DEPRECATION")
internal fun Activity.finishWithFadeTransition() {
    finish()
    if (isReducedMotionEnabled()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            android.R.anim.fade_in,
            android.R.anim.fade_out
        )
    } else {
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}

/**
 * Typography and 60/120fps spatial motion system for Ironclax OS.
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

    /**
     * Variant of [applyClockStyle] tuned for compact chip/segmented buttons: swaps hairline
     * `sans-serif-thin` for `sans-serif-light` so `Editorial` remains crisp at 11sp.
     */
    fun applyClockStyleForChip(view: TextView, style: LockClockStyle) {
        applyClockStyle(view, style)
        if (style == LockClockStyle.EDITORIAL) {
            view.typeface = LIGHT
            view.letterSpacing = -0.02f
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
 * Hardware-accelerated compositor-only tactile press reaction (`scaleX`/`scaleY`/`translationZ`)
 * honoring system reduced-motion preferences.
 */
internal fun View.enable3DPressPhysics(
    pressedScale: Float = 0.97f,
    restingTranslationZ: Float = 0f
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && restingTranslationZ != 0f) {
        translationZ = context.dp(restingTranslationZ.roundToInt()).toFloat()
    }
    setOnTouchListener { v, event ->
        if (v.context.isReducedMotionEnabled()) {
            return@setOnTouchListener false
        }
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
 * across visible cards or section containers, skipped immediately under reduced motion.
 */
internal fun Context.animateEntrance3D(views: List<View>, baseDelayMs: Long = 32L) {
    if (isReducedMotionEnabled() || PowerModeManager.isLowPower(this)) {
        views.forEach { view ->
            view.animate().cancel()
            if (view.visibility == View.VISIBLE) {
                view.alpha = 1f
                view.translationY = 0f
                view.scaleX = 1f
                view.scaleY = 1f
            }
        }
        return
    }

    val offset = dp(16).toFloat()
    var staggerIdx = 0
    views.forEach { view ->
        view.animate().cancel()
        if (view.visibility != View.VISIBLE) return@forEach
        view.alpha = 0f
        view.translationY = offset
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay((staggerIdx * baseDelayMs).coerceAtMost(240L))
            .setDuration(380L)
            .setInterpolator(WELCOME_EASE_SETTLE)
            .withLayer()
            .start()
        staggerIdx += 1
    }
}

/**
 * Staggers the welcome-page settle entrance across visible direct children of [container].
 */
internal fun Context.animateChildrenEntrance(container: ViewGroup, baseDelayMs: Long = 32L) {
    val children = ArrayList<View>(container.childCount)
    for (i in 0 until container.childCount) {
        children.add(container.getChildAt(i))
    }
    animateEntrance3D(children, baseDelayMs = baseDelayMs)
}

internal fun applyTypographyHierarchy(root: View) {
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            applyTypographyHierarchy(root.getChildAt(i))
        }
    }
}

/**
 * Enables API 35/36 edge-to-edge display while keeping the top bar clear of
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
        val safeLeft = maxOf(topBars.left, bottomBars.left)
        val safeRight = maxOf(topBars.right, bottomBars.right)
        if (bottomView === topView) {
            bottomView.setPadding(
                topBaseLeft + safeLeft,
                topBaseTop + topBars.top,
                topBaseRight + safeRight,
                bottomBaseBottom + bottomBars.bottom
            )
        } else {
            topView.setPadding(
                topBaseLeft + safeLeft,
                topBaseTop + topBars.top,
                topBaseRight + safeRight,
                topBaseBottom
            )
            bottomView.setPadding(
                bottomBaseLeft + safeLeft,
                bottomBaseTop,
                bottomBaseRight + safeRight,
                bottomBaseBottom + bottomBars.bottom
            )
        }
        insets
    }
}

/**
 * Caps a container's width at [maxWidthDimen] while fitting narrower/split-screen windows cleanly
 * and reacting dynamically to visibility changes, rotation, and window resizes.
 */
internal fun AppCompatActivity.applyResponsiveMaxWidth(view: View, maxWidthDimen: Int) {
    val maxPx = resources.getDimensionPixelSize(maxWidthDimen)
    val updateWidth = {
        val parent = view.parent as? View
        if (parent != null) {
            val available = parent.width - parent.paddingLeft - parent.paddingRight
            if (available > 0) {
                val target = minOf(maxPx, available)
                val params = view.layoutParams
                if (params != null && params.width != target) {
                    params.width = target
                    view.layoutParams = params
                }
            }
        }
    }

    view.post(updateWidth)
    val parent = view.parent as? View ?: return
    parent.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
        val newWidth = right - left
        val oldWidth = oldRight - oldLeft
        if (newWidth > 0 && newWidth != oldWidth) {
            parent.post(updateWidth)
        }
    }
}

