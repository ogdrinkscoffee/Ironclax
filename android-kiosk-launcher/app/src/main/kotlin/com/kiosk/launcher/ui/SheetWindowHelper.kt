package com.kiosk.launcher.ui

import android.graphics.Color
import android.os.Build
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences

/**
 * Single source of truth for edge-to-edge layout, keyboard (IME) inset handling,
 * status-bar clearance, tablet width capping, expanded behavior, and dynamic viewport
 * sizing across every Android BottomSheetDialog in Ironclax OS.
 *
 * Root-cause invariant:
 * - On API 30+, opt into edge-to-edge with SOFT_INPUT_ADJUST_NOTHING and disable
 *   fitsSystemWindows on Material's internal container/coordinator/design_bottom_sheet
 *   views so IME height is applied ONCE on the outer container (never double-padded).
 * - On API 24-29, let SOFT_INPUT_ADJUST_RESIZE shrink the window frame naturally and
 *   apply zero manual IME padding inside the sheet.
 * - Dynamic body max height is always derived from the real visible viewport minus
 *   status bar/cutout, IME, navigation bar (when IME is closed), header, and footer.
 */
object SheetWindowHelper {

    fun configure(
        dialog: BottomSheetDialog,
        prefs: KioskPreferences,
        scrollBody: View? = null,
        headerView: View? = null,
        footerView: View? = null,
        baseBottomPaddingPx: Int? = null,
        forceDarkBars: Boolean = false,
        applyAppearance: Boolean = true,
        onBeforeShow: (() -> Unit)? = null,
        onBodyMaxHeightChanged: ((Int) -> Unit)? = null
    ) {
        val context = dialog.context
        val isDark = if (forceDarkBars) true else AppearanceController.isEffectiveDark(context, prefs)
        val initialScrollBottom = baseBottomPaddingPx ?: scrollBody?.paddingBottom ?: 0
        val initialFooterBottom = footerView?.paddingBottom ?: 0

        dialog.setOnShowListener {
            onBeforeShow?.invoke()

            val win = dialog.window
            if (win != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowCompat.setDecorFitsSystemWindows(win, false)
                    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
                } else {
                    @Suppress("DEPRECATION")
                    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
                androidx.core.view.WindowInsetsControllerCompat(win, win.decorView).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }

            if (applyAppearance) {
                AppearanceController.applyToBottomSheet(dialog, prefs)
            }

            val container = dialog.findViewById<View>(com.google.android.material.R.id.container)
            val coordinator = dialog.findViewById<View>(com.google.android.material.R.id.coordinator)
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return@setOnShowListener

            if (!applyAppearance) {
                sheet.setBackgroundColor(Color.TRANSPARENT)
            }

            // Prevent Material's internal container/coordinator from double-applying system bar / IME insets.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                container?.fitsSystemWindows = false
                coordinator?.fitsSystemWindows = false
                sheet.fitsSystemWindows = false
            }

            // Cap width nicely on tablets/foldables while staying full-width on phones.
            val maxSheetWidth = context.resources.getDimensionPixelSize(R.dimen.launcher_max_content_width)
            val screenWidth = context.resources.displayMetrics.widthPixels
            (sheet.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val targetWidth = if (screenWidth > maxSheetWidth) maxSheetWidth else ViewGroup.LayoutParams.MATCH_PARENT
                if (lp.width != targetWidth || lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                    lp.width = targetWidth
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    sheet.layoutParams = lp
                }
            }

            val density = context.resources.displayMetrics.density
            fun dp(value: Int): Int = (value * density).toInt()

            val insetAnchor = container ?: sheet
            ViewCompat.setOnApplyWindowInsetsListener(insetAnchor) { view, insets ->
                val statusCutout = insets.getInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
                )
                val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                val ime = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    insets.getInsets(WindowInsetsCompat.Type.ime())
                } else {
                    androidx.core.graphics.Insets.NONE
                }

                // Keep the sheet drag handle safely below the status bar / display cutout.
                val mlp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                val desiredTop = statusCutout.top + dp(8)
                if (mlp != null && mlp.topMargin != desiredTop) {
                    mlp.topMargin = desiredTop
                    sheet.layoutParams = mlp
                }

                // Lift the coordinator container cleanly above the IME (exactly ONCE).
                val imeBottom = ime.bottom
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && container != null) {
                    if (container.paddingBottom != imeBottom) {
                        container.setPadding(
                            container.paddingLeft,
                            container.paddingTop,
                            container.paddingRight,
                            imeBottom
                        )
                    }
                } else if (view !== container && view.paddingBottom != 0) {
                    view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, 0)
                }

                // When the keyboard is closed, pad the bottom-most chrome for the gesture/nav bar
                // so the sheet surface extends seamlessly behind it. When the keyboard is open,
                // keep only base padding so there is zero blank gap above the keyboard.
                val navPad = if (imeBottom > 0) 0 else navBars.bottom
                if (footerView != null) {
                    val targetFooterBottom = initialFooterBottom + navPad
                    if (footerView.paddingBottom != targetFooterBottom) {
                        footerView.setPadding(
                            footerView.paddingLeft,
                            footerView.paddingTop,
                            footerView.paddingRight,
                            targetFooterBottom
                        )
                    }
                } else if (scrollBody != null) {
                    val targetScrollBottom = initialScrollBottom + navPad
                    if (scrollBody.paddingBottom != targetScrollBottom) {
                        scrollBody.setPaddingRelative(
                            scrollBody.paddingStart,
                            scrollBody.paddingTop,
                            scrollBody.paddingEnd,
                            targetScrollBottom
                        )
                    }
                }

                // Dynamically cap scrollable body height from real visible viewport height.
                if (onBodyMaxHeightChanged != null) {
                    val decorH = win?.decorView?.height?.takeIf { it > 0 }
                        ?: context.resources.displayMetrics.heightPixels
                    val usableH = (decorH - desiredTop - imeBottom - navPad).coerceAtLeast(dp(160))
                    val headerH = headerView?.let { if (it.measuredHeight > 0) it.measuredHeight else dp(56) } ?: 0
                    val footerH = footerView?.let { if (it.measuredHeight > 0) it.measuredHeight else dp(68) } ?: 0
                    val ratioCap = if (imeBottom > 0) 1.0f else if (footerView != null) 0.78f else 0.84f
                    val availableForBody = ((usableH - headerH - footerH - dp(8)) * ratioCap)
                        .toInt()
                        .coerceAtLeast(dp(96))
                    onBodyMaxHeightChanged(availableForBody)
                }

                // After IME height changes, ensure the currently focused input stays scrolled into view.
                val scroller = (scrollBody as? NestedScrollView) ?: (scrollBody?.parent as? NestedScrollView)
                if (imeBottom > 0 && scroller != null) {
                    val focused = dialog.currentFocus
                    if (focused is EditText && focused.isAttachedToWindow) {
                        scroller.post {
                            if (focused.isAttachedToWindow) {
                                val r = Rect(0, 0, focused.width, focused.height + dp(16))
                                focused.requestRectangleOnScreen(r, false)
                            }
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowInsetsCompat.CONSUMED
                } else {
                    insets
                }
            }
            ViewCompat.requestApplyInsets(insetAnchor)

            BottomSheetBehavior.from(sheet).apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }

    /**
     * Smoothly scrolls a NestedScrollView so the target input sits comfortably in view
     * without relying on brittle hardcoded timing races.
     */
    fun revealFocusedView(scroll: NestedScrollView, target: View) {
        val density = target.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        scroll.post {
            if (target.isAttachedToWindow) {
                val rect = Rect(0, 0, target.width, target.height + pad)
                target.requestRectangleOnScreen(rect, false)
            }
        }
        scroll.postDelayed({
            if (target.isAttachedToWindow && target.hasFocus()) {
                val rect = Rect(0, 0, target.width, target.height + pad)
                target.requestRectangleOnScreen(rect, false)
            }
        }, 260L)
    }
}
