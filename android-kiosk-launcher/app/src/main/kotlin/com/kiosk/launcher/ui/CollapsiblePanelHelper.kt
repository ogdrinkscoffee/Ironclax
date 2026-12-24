package com.kiosk.launcher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import java.util.Locale
import java.util.WeakHashMap

/**
 * Adds a compact top-right collapse/expand chevron button to section panels and persists each
 * panel's collapsed state across visits in [KioskPreferences].
 *
 * Pre-collapse visibility of every body child is snapshotted so conditional rows (such as
 * disabled hints or schedule-only groups) stay hidden when a panel is expanded again.
 */
object CollapsiblePanelHelper {

    private const val TAG_TOGGLE_BTN = "collapsible_panel_toggle_btn"
    private val savedVisibility = WeakHashMap<View, Int>()
    private val panelKeys = WeakHashMap<LinearLayout, String>()

    /**
     * Walks [root] and attaches a top-right collapse arrow to every [MaterialCardView] whose
     * root child is a vertical [LinearLayout] with at least 2 children.
     */
    fun attachToCardsInTree(
        root: View,
        prefs: KioskPreferences,
        screenPrefix: String,
        skipViewIds: Set<Int> = emptySet()
    ) {
        val indexCounter = intArrayOf(0)
        walkAndAttach(root, prefs, screenPrefix, skipViewIds, indexCounter)
    }

    /**
     * Attaches a top-right collapse arrow explicitly to a tonal panel whose content container
     * is [contentContainer]. Safe to call repeatedly.
     */
    fun attachToPanel(
        panelView: View,
        contentContainer: LinearLayout,
        prefs: KioskPreferences,
        key: String
    ) {
        if (contentContainer.findViewWithTag<View>(TAG_TOGGLE_BTN) != null) {
            applyState(contentContainer, prefs.isPanelCollapsed(key), animate = false, prefs = prefs)
            return
        }
        if (contentContainer.orientation != LinearLayout.VERTICAL || contentContainer.childCount < 2) {
            return
        }

        val ctx = contentContainer.context
        val palette = AppearanceController.palette(ctx, prefs)
        val toggleBtn = createToggleButton(ctx, palette.secondaryText)
        val firstChild = contentContainer.getChildAt(0)

        if (firstChild is LinearLayout && firstChild.orientation == LinearLayout.HORIZONTAL) {
            val btnLp = LinearLayout.LayoutParams(ctx.dp(32), ctx.dp(32)).apply {
                marginStart = ctx.dp(6)
                gravity = Gravity.CENTER_VERTICAL
            }
            firstChild.addView(toggleBtn, btnLp)
        } else {
            val origLp = firstChild.layoutParams as? LinearLayout.LayoutParams
            contentContainer.removeViewAt(0)

            val headerRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (origLp != null) {
                        topMargin = origLp.topMargin
                        bottomMargin = origLp.bottomMargin
                        marginStart = origLp.marginStart
                        marginEnd = origLp.marginEnd
                    }
                }
            }

            val childLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = ctx.dp(6)
                gravity = Gravity.CENTER_VERTICAL
            }
            headerRow.addView(firstChild, childLp)
            headerRow.addView(
                toggleBtn,
                LinearLayout.LayoutParams(ctx.dp(32), ctx.dp(32)).apply {
                    gravity = Gravity.CENTER_VERTICAL
                }
            )
            contentContainer.addView(headerRow, 0)

            if (firstChild is TextView && !firstChild.hasOnClickListeners()) {
                firstChild.setOnClickListener { toggleBtn.performClick() }
            }
        }

        panelKeys[contentContainer] = key
        val initiallyCollapsed = prefs.isPanelCollapsed(key)
        applyState(contentContainer, initiallyCollapsed, animate = false, prefs = prefs)

        toggleBtn.setOnClickListener {
            it.hapticTick()
            val nextCollapsed = !prefs.isPanelCollapsed(key)
            prefs.setPanelCollapsed(key, nextCollapsed)
            applyState(contentContainer, nextCollapsed, animate = true, prefs = prefs)
        }
    }

    /**
     * Re-applies the stored collapsed state to [contentContainer] after dynamic views are added
     * inside a panel (for example after rebuilding a programmatic sub-section).
     */
    fun syncCollapsedState(
        contentContainer: LinearLayout,
        prefs: KioskPreferences,
        key: String? = panelKeys[contentContainer]
    ) {
        if (key.isNullOrEmpty()) return
        if (contentContainer.findViewWithTag<View>(TAG_TOGGLE_BTN) == null) return
        applyState(contentContainer, prefs.isPanelCollapsed(key), animate = false, prefs = prefs)
    }

    /**
     * Re-tints all collapse arrow buttons inside [root] to match the current global theme.
     */
    fun refreshTheme(root: View, prefs: KioskPreferences) {
        val palette = AppearanceController.palette(root.context, prefs)
        val tint = ColorStateList.valueOf(palette.secondaryText)
        refreshThemeWalk(root, tint)
    }

    private fun refreshThemeWalk(view: View, tint: ColorStateList) {
        if (view is ImageButton && view.tag == TAG_TOGGLE_BTN) {
            view.imageTintList = tint
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                refreshThemeWalk(view.getChildAt(i), tint)
            }
        }
    }

    private fun walkAndAttach(
        view: View,
        prefs: KioskPreferences,
        screenPrefix: String,
        skipViewIds: Set<Int>,
        indexCounter: IntArray
    ) {
        if (view.id != View.NO_ID && skipViewIds.contains(view.id)) return

        if (view is MaterialCardView) {
            val content = view.getChildAt(0) as? LinearLayout
            if (content != null && content.orientation == LinearLayout.VERTICAL && content.childCount >= 2) {
                val idx = indexCounter[0]++
                val key = buildKey(view, content, screenPrefix, idx)
                attachToPanel(view, content, prefs, key)
            }
            return
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walkAndAttach(view.getChildAt(i), prefs, screenPrefix, skipViewIds, indexCounter)
            }
        }
    }

    private fun buildKey(
        card: View,
        content: LinearLayout,
        screenPrefix: String,
        fallbackIndex: Int
    ): String {
        val ctx = card.context
        if (card.id != View.NO_ID) {
            val entryName = runCatching { ctx.resources.getResourceEntryName(card.id) }.getOrNull()
            if (!entryName.isNullOrBlank()) {
                return "${screenPrefix}_${entryName}"
            }
        }
        val titleText = findFirstText(content.getChildAt(0))
        if (!titleText.isNullOrBlank()) {
            val slug = titleText.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .take(40)
            if (slug.isNotEmpty()) {
                return "${screenPrefix}_${slug}"
            }
        }
        return "${screenPrefix}_card_$fallbackIndex"
    }

    private fun findFirstText(view: View?): String? {
        if (view == null) return null
        if (view is TextView) {
            val txt = view.text?.toString()?.trim()
            if (!txt.isNullOrEmpty()) return txt
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findFirstText(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun createToggleButton(ctx: Context, iconTintColor: Int): ImageButton {
        val outValue = TypedValue()
        ctx.theme.resolveAttribute(
            android.R.attr.selectableItemBackgroundBorderless,
            outValue,
            true
        )
        return ImageButton(ctx).apply {
            tag = TAG_TOGGLE_BTN
            setImageResource(R.drawable.ic_chevron_up)
            imageTintList = ColorStateList.valueOf(iconTintColor)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            if (outValue.resourceId != 0) {
                setBackgroundResource(outValue.resourceId)
            } else {
                background = null
            }
            val pad = ctx.dp(6)
            setPadding(pad, pad, pad, pad)
        }
    }

    private fun applyState(
        contentContainer: LinearLayout,
        collapsed: Boolean,
        animate: Boolean,
        prefs: KioskPreferences,
        key: String = ""
    ) {
        val ctx = contentContainer.context
        val btn = contentContainer.findViewWithTag<ImageButton>(TAG_TOGGLE_BTN)
        if (btn != null) {
            val targetRotation = if (collapsed) 180f else 0f
            btn.animate().cancel()
            if (animate && !ctx.isReducedMotionEnabled()) {
                btn.animate()
                    .rotation(targetRotation)
                    .setDuration(180L)
                    .start()
            } else {
                btn.rotation = targetRotation
            }
            btn.contentDescription = ctx.getString(
                if (collapsed) R.string.panel_expand_desc else R.string.panel_collapse_desc
            )
            btn.imageTintList = ColorStateList.valueOf(
                AppearanceController.palette(ctx, prefs).secondaryText
            )
        }

        for (i in 1 until contentContainer.childCount) {
            val child = contentContainer.getChildAt(i)
            if (collapsed) {
                if (child.visibility != View.GONE && !savedVisibility.containsKey(child)) {
                    savedVisibility[child] = child.visibility
                } else if (!savedVisibility.containsKey(child)) {
                    savedVisibility[child] = View.VISIBLE
                }
                child.visibility = View.GONE
            } else {
                val restore = savedVisibility.remove(child) ?: View.VISIBLE
                child.visibility = restore
            }
        }
    }
}
