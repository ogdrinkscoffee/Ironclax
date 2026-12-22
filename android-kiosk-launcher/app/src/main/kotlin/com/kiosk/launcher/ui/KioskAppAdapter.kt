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
import androidx.recyclerview.widget.RecyclerView
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskFolder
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
    private var mergeTargetPosition: Int = RecyclerView.NO_POSITION

    fun submitItems(list: List<HomeItem>) {
        mergeTargetPosition = RecyclerView.NO_POSITION
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun submit(list: List<AppEntry>) {
        submitItems(list.map { HomeItem.App(it) })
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

    private fun applyMergeHighlight(holder: AppViewHolder, isMergeTarget: Boolean) {
        val ctx = holder.itemView.context
        holder.iconFrame.animate().cancel()
        if (isMergeTarget) {
            val p = AppearanceController.palette(ctx, com.kiosk.launcher.data.KioskPreferences(ctx))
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
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_kiosk_app, parent, false)
        return AppViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.itemView.animate().cancel()
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        holder.itemView.alpha = 1f
        val ctx = holder.itemView.context
        applyMergeHighlight(holder, position == mergeTargetPosition)

        when (val item = items[position]) {
            is HomeItem.App -> {
                holder.label.text = item.entry.label
                holder.icon.setImageDrawable(appIconProvider(item.entry))
                holder.lockBadge.visibility =
                    if (isProtected(item.entry.packageName)) View.VISIBLE else View.GONE
                holder.itemView.setOnClickListener { onAppClick(item.entry) }
            }
            is HomeItem.Folder -> {
                holder.label.text = item.folder.name
                holder.icon.setImageDrawable(
                    folderIconProvider?.invoke(item)
                        ?: ContextCompat.getDrawable(ctx, R.drawable.ic_folder)
                )
                holder.lockBadge.visibility =
                    if (isFolderProtected(item.folder.id)) View.VISIBLE else View.GONE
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
    }
}
