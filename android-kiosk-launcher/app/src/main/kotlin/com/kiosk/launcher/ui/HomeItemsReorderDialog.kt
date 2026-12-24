package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskPreferences
import java.util.Collections

/**
 * WCAG 2.5.7 single-tap alternative to drag-and-drop home icon reordering.
 * Lets users move apps and folders earlier or later with explicit Up/Down buttons
 * from both the main kiosk home header and Admin Settings -> Home Layout.
 */
object HomeItemsReorderDialog {

    fun buildOrderedItems(
        prefs: KioskPreferences,
        allApps: List<AppEntry>,
        respectKioskActiveState: Boolean = true
    ): MutableList<HomeItem> {
        val visible = if (respectKioskActiveState && !prefs.isKioskActiveNow()) {
            allApps
        } else {
            allApps.filter { prefs.isAllowed(it.packageName) }
        }
        val appMap = visible.associateBy { it.packageName }
        val folders = prefs.homeFolders()
        val folderItems = mutableListOf<HomeItem>()
        val folderedPackages = mutableSetOf<String>()

        for (folder in folders) {
            val entries = folder.packageNames.mapNotNull { appMap[it] }
            if (entries.isNotEmpty()) {
                folderItems.add(HomeItem.Folder(folder, entries))
                folderedPackages.addAll(folder.packageNames)
            }
        }

        val standaloneApps = visible
            .filter { it.packageName !in folderedPackages }
            .map { HomeItem.App(it) }

        val allItems = folderItems + standaloneApps
        val allItemsMap = allItems.associateBy { it.id }
        val ordered = mutableListOf<HomeItem>()
        for (id in prefs.homeItemsOrder) {
            allItemsMap[id]?.let { ordered.add(it) }
        }
        for (item in allItems) {
            if (item !in ordered) {
                ordered.add(item)
            }
        }
        return ordered
    }

    fun showFromLoadedApps(
        context: Context,
        prefs: KioskPreferences,
        allApps: List<AppEntry>,
        onChanged: () -> Unit
    ) {
        val items = buildOrderedItems(prefs, allApps)
        showDialog(context, prefs, items, onChanged)
    }

    fun showFromRepo(
        context: Context,
        prefs: KioskPreferences,
        appsRepo: InstalledAppsRepository,
        isStillAlive: () -> Boolean,
        onChanged: () -> Unit
    ) {
        appsRepo.launchableAsync { allApps ->
            if (!isStillAlive()) return@launchableAsync
            val items = buildOrderedItems(prefs, allApps)
            showDialog(context, prefs, items, onChanged)
        }
    }

    private fun showDialog(
        context: Context,
        prefs: KioskPreferences,
        items: MutableList<HomeItem>,
        onChanged: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(context)
            .inflate(R.layout.dialog_reorder_home_items, null)
        val list = dialogView.findViewById<RecyclerView>(R.id.reorderList)
        val emptyText = dialogView.findViewById<TextView>(R.id.reorderEmptyText)

        if (items.isEmpty()) {
            list.visibility = View.GONE
            emptyText.visibility = View.VISIBLE
        } else {
            emptyText.visibility = View.GONE
            list.visibility = View.VISIBLE
            list.layoutManager = LinearLayoutManager(context)
            val reorderAdapter = ReorderAdapter(prefs, items) {
                prefs.homeItemsOrder = items.map { it.id }
                onChanged()
            }
            list.adapter = reorderAdapter
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(dialogView)
            .setPositiveButton(R.string.done, null)
            .create()

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
        }
        dialog.show()
    }

    private class ReorderAdapter(
        private val prefs: KioskPreferences,
        private val items: MutableList<HomeItem>,
        private val onOrderUpdated: () -> Unit
    ) : RecyclerView.Adapter<ReorderAdapter.RowViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_reorder_home_item, parent, false)
            return RowViewHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
            val item = items[position]
            val ctx = holder.itemView.context
            val p = AppearanceController.palette(ctx, prefs)

            holder.title.setTextColor(p.primaryText)
            holder.subtitle.setTextColor(p.secondaryText)
            holder.moveUp.setColorFilter(p.primaryText)
            holder.moveDown.setColorFilter(p.primaryText)
            holder.itemView.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = ctx.dp(14).toFloat()
                setColor(p.pillBg)
                setStroke(ctx.dp(1), p.cardStroke)
            }

            when (item) {
                is HomeItem.App -> {
                    holder.icon.setImageDrawable(AppIconRenderer.renderAppIcon(ctx, prefs, item.entry, ctx.dp(36)))
                    holder.title.text = item.entry.label
                    holder.subtitle.visibility = View.GONE
                }
                is HomeItem.Folder -> {
                    holder.icon.setImageDrawable(
                        AppIconRenderer.renderFolderIcon(
                            ctx,
                            prefs,
                            item.entries.size,
                            ctx.dp(36),
                            isLocked = item.folder.isLocked,
                            folderId = item.folder.id
                        )
                    )
                    holder.title.text = item.folder.name
                    holder.subtitle.text = ctx.getString(R.string.reorder_folder_count_fmt, item.entries.size)
                    holder.subtitle.visibility = View.VISIBLE
                }
            }

            val canMoveUp = position > 0
            val canMoveDown = position < items.lastIndex

            holder.moveUp.isEnabled = canMoveUp
            holder.moveUp.alpha = if (canMoveUp) 1f else 0.35f
            holder.moveUp.contentDescription =
                "${ctx.getString(R.string.reorder_move_earlier)}: ${item.label}"

            holder.moveDown.isEnabled = canMoveDown
            holder.moveDown.alpha = if (canMoveDown) 1f else 0.35f
            holder.moveDown.contentDescription =
                "${ctx.getString(R.string.reorder_move_later)}: ${item.label}"

            holder.moveUp.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos > 0 && pos < items.size) {
                    swapItems(pos, pos - 1)
                }
            }

            holder.moveDown.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos >= 0 && pos < items.lastIndex) {
                    swapItems(pos, pos + 1)
                }
            }
        }

        private fun swapItems(from: Int, to: Int) {
            if (from == to || from < 0 || to < 0 || from >= items.size || to >= items.size) return
            Collections.swap(items, from, to)
            notifyItemMoved(from, to)
            val start = minOf(from, to)
            val end = maxOf(from, to)
            notifyItemRangeChanged(start, (end - start) + 1)
            onOrderUpdated()
        }

        class RowViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.reorderItemIcon)
            val title: TextView = view.findViewById(R.id.reorderItemTitle)
            val subtitle: TextView = view.findViewById(R.id.reorderItemSubtitle)
            val moveUp: ImageButton = view.findViewById(R.id.reorderMoveUpButton)
            val moveDown: ImageButton = view.findViewById(R.id.reorderMoveDownButton)
        }
    }
}
