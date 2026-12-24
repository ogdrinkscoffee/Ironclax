package com.kiosk.launcher.ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.HomeLayoutPolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskFolder
import com.kiosk.launcher.data.KioskPreferences
import java.util.Collections

sealed class HomeItem {
    abstract val id: String
    abstract val label: String

    data class App(val entry: AppEntry) : HomeItem() {
        override val id: String get() = "app:${entry.packageName}"
        override val label: String get() = entry.label
    }

    data class Folder(val folder: KioskFolder, val entries: List<AppEntry>) : HomeItem() {
        override val id: String get() = "folder:${folder.id}"
        override val label: String get() = folder.name
    }
}

class KioskAppAdapter(
    private val isProtected: (String) -> Boolean = { false },
    private val isFolderProtected: (String) -> Boolean = { false },
    private val onAppClick: (AppEntry) -> Unit,
    private val onFolderClick: (HomeItem.Folder) -> Unit = {},
    private val onMoveStep: ((Int, Int) -> Unit)? = null,
    private val appIconProvider: (AppEntry) -> android.graphics.drawable.Drawable = { it.icon },
    private val folderIconProvider: ((HomeItem.Folder) -> android.graphics.drawable.Drawable)? = null
) : RecyclerView.Adapter<KioskAppAdapter.AppViewHolder>() {

    private val items = mutableListOf<HomeItem>()
    private val protectedSnapshot = HashMap<String, Boolean>()
    private val stableIds = HashMap<String, Long>()
    private var nextStableId = 1L
    private var appearanceToken: String = ""
    private var cachedPalette: AppThemePalette.ResolvedPalette? = null
    private var cachedPrefs: KioskPreferences? = null
    private var mergeTargetPosition: Int = RecyclerView.NO_POSITION
    private var layoutMode: String = HomeLayoutPolicy.DEFAULT_LAYOUT_MODE
    private var iconSizeDp: Int = HomeLayoutPolicy.DEFAULT_ICON_SIZE_DP
    private var rowDensity: String = HomeLayoutPolicy.DEFAULT_ROW_DENSITY
    private var targetRowHeightPx: Int = 0

    init {
        setHasStableIds(true)
    }

    fun updateLayoutConfig(
        layoutMode: String,
        iconSizeDp: Int,
        rowDensity: String,
        targetRowHeightPx: Int = 0
    ) {
        val nextMode = HomeLayoutPolicy.normalizeLayoutMode(layoutMode)
        val nextIcon = HomeLayoutPolicy.clampIconSizeDp(iconSizeDp)
        val nextDensity = HomeLayoutPolicy.normalizeDensity(rowDensity)
        val nextRowH = targetRowHeightPx.coerceAtLeast(0)
        if (this.layoutMode == nextMode &&
            this.iconSizeDp == nextIcon &&
            this.rowDensity == nextDensity &&
            this.targetRowHeightPx == nextRowH
        ) {
            return
        }
        this.layoutMode = nextMode
        this.iconSizeDp = nextIcon
        this.rowDensity = nextDensity
        this.targetRowHeightPx = nextRowH
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int =
        if (HomeLayoutPolicy.isListMode(layoutMode)) VIEW_TYPE_LIST else VIEW_TYPE_GRID

    override fun getItemId(position: Int): Long {
        val id = items.getOrNull(position)?.id ?: return RecyclerView.NO_ID
        return stableIds.getOrPut(id) { nextStableId++ }
    }

    fun submitItems(list: List<HomeItem>, appearanceToken: String = this.appearanceToken) {
        val oldList = items.toList()
        val oldProtected = HashMap(protectedSnapshot)
        val appearanceChanged = this.appearanceToken != appearanceToken
        if (appearanceChanged) {
            cachedPalette = null
        }
        val newProtected = HashMap<String, Boolean>(list.size)
        for (item in list) {
            newProtected[item.id] = when (item) {
                is HomeItem.App -> isProtected(item.entry.packageName)
                is HomeItem.Folder -> isFolderProtected(item.folder.id)
            }
        }

        mergeTargetPosition = RecyclerView.NO_POSITION
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldList.size
            override fun getNewListSize(): Int = list.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                oldList[oldItemPosition].id == list[newItemPosition].id

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                if (appearanceChanged) return false
                val oldItem = oldList[oldItemPosition]
                val newItem = list[newItemPosition]
                if (oldItem.label != newItem.label) return false
                if (oldProtected[oldItem.id] != newProtected[newItem.id]) return false
                if (oldItem is HomeItem.Folder && newItem is HomeItem.Folder) {
                    if (oldItem.entries.size != newItem.entries.size) return false
                    if (oldItem.folder.isLocked != newItem.folder.isLocked) return false
                }
                return true
            }
        })

        this.appearanceToken = appearanceToken
        items.clear()
        items.addAll(list)
        protectedSnapshot.clear()
        protectedSnapshot.putAll(newProtected)
        diff.dispatchUpdatesTo(this)
    }

    fun submit(list: List<AppEntry>) {
        submitItems(list.map { HomeItem.App(it) })
    }

    fun notifyItemsIconsChanged(itemIds: Set<String>) {
        if (itemIds.isEmpty()) return
        for (i in items.indices) {
            if (items[i].id in itemIds) {
                notifyItemChanged(i, PAYLOAD_ICON)
            }
        }
    }

    fun getItem(position: Int): HomeItem? = items.getOrNull(position)

    fun setMergeTarget(position: Int) {
        if (mergeTargetPosition == position) return
        val prev = mergeTargetPosition
        mergeTargetPosition = position
        if (prev != RecyclerView.NO_POSITION && prev < items.size) {
            notifyItemChanged(prev)
        }
        if (position != RecyclerView.NO_POSITION && position < items.size) {
            notifyItemChanged(position)
        }
    }

    /**
     * Updates the merge-target ring directly on visible ViewHolders so dragging never calls
     * notifyItemChanged() during RecyclerView layout/onChildDraw passes.
     */
    fun setMergeTargetVisual(recyclerView: RecyclerView, position: Int) {
        if (mergeTargetPosition == position) return
        val prev = mergeTargetPosition
        mergeTargetPosition = position
        if (prev != RecyclerView.NO_POSITION) {
            (recyclerView.findViewHolderForAdapterPosition(prev) as? AppViewHolder)?.let {
                applyMergeHighlight(it, false)
            }
        }
        if (position != RecyclerView.NO_POSITION && position < items.size) {
            (recyclerView.findViewHolderForAdapterPosition(position) as? AppViewHolder)?.let {
                applyMergeHighlight(it, true)
            }
        }
    }

    fun indexOfId(id: String?): Int =
        if (id == null) RecyclerView.NO_POSITION else items.indexOfFirst { it.id == id }

    fun moveItem(fromPos: Int, toPos: Int) {
        if (fromPos == toPos || fromPos < 0 || toPos < 0 || fromPos >= items.size || toPos >= items.size) return
        if (fromPos < toPos) {
            for (i in fromPos until toPos) {
                Collections.swap(items, i, i + 1)
            }
        } else {
            for (i in fromPos downTo toPos + 1) {
                Collections.swap(items, i, i - 1)
            }
        }
        notifyItemMoved(fromPos, toPos)
    }

    fun getCurrentItemIds(): List<String> = items.map { it.id }

    private fun resolvedPalette(ctx: android.content.Context): AppThemePalette.ResolvedPalette {
        cachedPalette?.let { return it }
        val prefs = cachedPrefs ?: KioskPreferences(ctx.applicationContext).also { cachedPrefs = it }
        return AppearanceController.palette(ctx, prefs).also { cachedPalette = it }
    }

    private fun applyMergeHighlight(holder: AppViewHolder, isMergeTarget: Boolean) {
        val ctx = holder.itemView.context
        holder.iconFrame.animate().cancel()
        if (isMergeTarget) {
            val p = resolvedPalette(ctx)
            holder.iconFrame.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = ctx.dp(18).toFloat()
                setColor(p.accentSoft)
                setStroke(ctx.dp(2), p.uiAccent)
            }
            if (ctx.isReducedMotionEnabled()) {
                holder.iconFrame.scaleX = 1.14f
                holder.iconFrame.scaleY = 1.14f
            } else {
                holder.iconFrame.animate().scaleX(1.14f).scaleY(1.14f).setDuration(100L).start()
            }
        } else {
            holder.iconFrame.background = null
            if (ctx.isReducedMotionEnabled()) {
                holder.iconFrame.scaleX = 1f
                holder.iconFrame.scaleY = 1f
            } else {
                holder.iconFrame.animate().scaleX(1f).scaleY(1f).setDuration(100L).start()
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val layoutRes = if (viewType == VIEW_TYPE_LIST) R.layout.item_kiosk_app_list else R.layout.item_kiosk_app
        val view = LayoutInflater.from(parent.context).inflate(layoutRes, parent, false)
        return AppViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: AppViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == PAYLOAD_ICON }) {
            val ctx = holder.itemView.context
            when (val item = items[position]) {
                is HomeItem.App -> holder.icon.setImageDrawable(appIconProvider(item.entry))
                is HomeItem.Folder -> holder.icon.setImageDrawable(
                    folderIconProvider?.invoke(item)
                        ?: ContextCompat.getDrawable(ctx, R.drawable.ic_folder)
                )
            }
            return
        }
        onBindViewHolder(holder, position)
    }

    private fun styleLockBadge(holder: AppViewHolder, p: AppThemePalette.ResolvedPalette) {
        val ctx = holder.itemView.context
        holder.lockBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(p.cardBg)
            setStroke(ctx.dp(1).coerceAtLeast(2), p.uiAccent)
        }
        holder.lockBadge.imageTintList = android.content.res.ColorStateList.valueOf(p.uiAccent)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.itemView.animate().cancel()
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        holder.itemView.alpha = 1f
        val ctx = holder.itemView.context
        val p = resolvedPalette(ctx)
        val isList = HomeLayoutPolicy.isListMode(layoutMode)

        // Apply dynamic icon size, frame, lock badge, spacing, and text sizing
        val resolvedIconDp = if (isList) {
            HomeLayoutPolicy.listIconSizeDp(iconSizeDp)
        } else {
            HomeLayoutPolicy.clampIconSizeDp(iconSizeDp)
        }
        val frameDp = if (isList) resolvedIconDp + 6 else HomeLayoutPolicy.iconFrameSizeDp(resolvedIconDp)
        val badgeDp = HomeLayoutPolicy.lockBadgeSizeDp(resolvedIconDp)
        holder.iconFrame.layoutParams = holder.iconFrame.layoutParams?.apply {
            width = ctx.dp(frameDp)
            height = ctx.dp(frameDp)
        }
        holder.icon.layoutParams = holder.icon.layoutParams?.apply {
            width = ctx.dp(resolvedIconDp)
            height = ctx.dp(resolvedIconDp)
        }
        holder.lockBadge.layoutParams = holder.lockBadge.layoutParams?.apply {
            width = ctx.dp(badgeDp)
            height = ctx.dp(badgeDp)
        }

        if (isList) {
            val vPad = ctx.dp(HomeLayoutPolicy.listVerticalPaddingDp(rowDensity))
            holder.itemView.setPadding(ctx.dp(12), vPad, ctx.dp(12), vPad)
            holder.itemView.minimumHeight = if (targetRowHeightPx > 0) targetRowHeightPx else 0
            holder.label.textSize = (HomeLayoutPolicy.labelTextSizeSp(iconSizeDp) + 2.5f).coerceIn(13f, 16f)
            holder.itemView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = ctx.dp(14).toFloat()
                setColor(p.cardBg)
                setStroke(ctx.dp(1), p.cardStroke)
            }
            holder.rowChevron?.imageTintList = android.content.res.ColorStateList.valueOf(p.secondaryText)
        } else {
            val vPad = ctx.dp(HomeLayoutPolicy.gridVerticalPaddingDp(rowDensity))
            holder.itemView.setPadding(ctx.dp(6), vPad, ctx.dp(6), vPad)
            holder.itemView.minimumHeight = if (targetRowHeightPx > 0) targetRowHeightPx else 0
            holder.label.textSize = HomeLayoutPolicy.labelTextSizeSp(iconSizeDp)
            val typed = android.util.TypedValue()
            if (ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, typed, true)) {
                holder.itemView.setBackgroundResource(typed.resourceId)
            }
        }

        applyMergeHighlight(holder, position == mergeTargetPosition)
        holder.label.setTextColor(p.primaryText)
        holder.subtitle?.setTextColor(p.secondaryText)

        when (val item = items[position]) {
            is HomeItem.App -> {
                holder.label.text = item.entry.label
                holder.subtitle?.visibility = View.GONE
                holder.icon.setImageDrawable(appIconProvider(item.entry))
                val protected = isProtected(item.entry.packageName)
                holder.lockBadge.visibility = if (protected) View.VISIBLE else View.GONE
                if (protected) styleLockBadge(holder, p)
                holder.itemView.setOnClickListener { onAppClick(item.entry) }
            }
            is HomeItem.Folder -> {
                holder.label.text = item.folder.name
                if (isList) {
                    holder.subtitle?.text = ctx.getString(R.string.home_list_folder_count_fmt, item.entries.size)
                    holder.subtitle?.visibility = View.VISIBLE
                } else {
                    holder.subtitle?.visibility = View.GONE
                }
                holder.icon.setImageDrawable(
                    folderIconProvider?.invoke(item)
                        ?: ContextCompat.getDrawable(ctx, R.drawable.ic_folder)
                )
                val protected = isFolderProtected(item.folder.id)
                holder.lockBadge.visibility = if (protected) View.VISIBLE else View.GONE
                if (protected) styleLockBadge(holder, p)
                holder.itemView.setOnClickListener { onFolderClick(item) }
            }
        }

        val moveCallback = onMoveStep
        if (moveCallback != null) {
            ViewCompat.setAccessibilityDelegate(
                holder.itemView,
                object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfoCompat
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        val pos = holder.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION) return
                        if (pos > 0) {
                            info.addAction(
                                AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                                    R.id.action_move_tile_earlier,
                                    ctx.getString(R.string.reorder_move_earlier)
                                )
                            )
                        }
                        if (pos < items.lastIndex) {
                            info.addAction(
                                AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                                    R.id.action_move_tile_later,
                                    ctx.getString(R.string.reorder_move_later)
                                )
                            )
                        }
                    }

                    override fun performAccessibilityAction(
                        host: View,
                        action: Int,
                        args: Bundle?
                    ): Boolean {
                        val pos = holder.bindingAdapterPosition
                        if (pos != RecyclerView.NO_POSITION) {
                            if (action == R.id.action_move_tile_earlier && pos > 0) {
                                moveCallback(pos, -1)
                                return true
                            }
                            if (action == R.id.action_move_tile_later && pos < items.lastIndex) {
                                moveCallback(pos, 1)
                                return true
                            }
                        }
                        return super.performAccessibilityAction(host, action, args)
                    }
                }
            )
        } else {
            ViewCompat.setAccessibilityDelegate(holder.itemView, null)
        }
    }

    class AppViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val iconFrame: View = view.findViewById(R.id.appIconFrame)
        val icon: ImageView = view.findViewById(R.id.appIcon)
        val lockBadge: ImageView = view.findViewById(R.id.appLockBadge)
        val label: TextView = view.findViewById(R.id.appLabel)
        val subtitle: TextView? = view.findViewById(R.id.appSubtitle)
        val rowChevron: ImageView? = view.findViewById(R.id.appRowChevron)
    }

    private companion object {
        const val PAYLOAD_ICON = "icon"
        const val VIEW_TYPE_GRID = 0
        const val VIEW_TYPE_LIST = 1
    }
}
