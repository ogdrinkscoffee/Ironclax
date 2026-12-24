package com.kiosk.launcher.ui

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.KioskPreferences

/**
 * Themed bottom sheet for launching apps hidden from the main kiosk home grid/list,
 * plus an Admin multi-choice picker to choose which allowed apps stay hidden.
 */
object HiddenAppsSheet {

    fun show(
        context: Context,
        prefs: KioskPreferences,
        hiddenApps: List<AppEntry>,
        allowUnhide: Boolean = false,
        onLaunch: (AppEntry) -> Unit,
        onUnhidden: () -> Unit = {}
    ) {
        val dialog = BottomSheetDialog(context)
        val p = AppearanceController.palette(context, prefs)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(20), context.dp(14), context.dp(20), context.dp(24))
        }

        // Drag handle
        root.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = context.dp(14)
            }
            background = GradientDrawable().apply {
                cornerRadius = context.dp(999).toFloat()
                setColor(p.divider)
            }
            tag = AppearanceController.ROLE_DRAG_HANDLE
        })

        // Header row
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = context.dp(12)
            }
        }
        header.addView(TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            text = context.getString(R.string.hidden_apps_sheet_title)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(p.primaryText)
            tag = AppearanceController.ROLE_TEXT_PRIMARY
        })
        header.addView(MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = context.getString(R.string.done)
            setTextColor(p.uiAccent)
            tag = AppearanceController.ROLE_BTN_TEXT
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(header)

        if (hiddenApps.isEmpty()) {
            root.addView(TextView(context).apply {
                text = context.getString(R.string.hidden_apps_sheet_empty)
                textSize = 13.5f
                gravity = Gravity.CENTER
                setTextColor(p.secondaryText)
                setPadding(context.dp(12), context.dp(28), context.dp(12), context.dp(28))
                tag = AppearanceController.ROLE_TEXT_SECONDARY
            })
        } else {
            val listContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            hiddenApps.sortedBy { it.label.lowercase() }.forEachIndexed { idx, entry ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(context.dp(12), context.dp(10), context.dp(10), context.dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx > 0) topMargin = context.dp(8)
                    }
                    background = GradientDrawable().apply {
                        cornerRadius = context.dp(14).toFloat()
                        setColor(p.pillBg)
                        setStroke(context.dp(1), p.cardStroke)
                    }
                    isClickable = true
                    isFocusable = true
                }

                row.addView(ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(context.dp(40), context.dp(40))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(AppIconRenderer.renderAppIcon(context, prefs, entry, context.dp(40)))
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })

                val labelCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = context.dp(12)
                    }
                }
                labelCol.addView(TextView(context).apply {
                    text = entry.label
                    textSize = 14f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setTextColor(p.primaryText)
                    maxLines = 1
                })
                if (prefs.isAppPasswordRequired(entry.packageName)) {
                    labelCol.addView(TextView(context).apply {
                        text = context.getString(R.string.require_password_short)
                        textSize = 11f
                        setTextColor(p.uiAccent)
                        maxLines = 1
                    })
                }
                row.addView(labelCol)

                if (allowUnhide) {
                    row.addView(
                        MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.borderlessButtonStyle
                        ).apply {
                            text = context.getString(R.string.hidden_apps_action_unhide)
                            textSize = 11.5f
                            setTextColor(p.uiAccent)
                            minWidth = 0
                            setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(4))
                            setOnClickListener {
                                prefs.setAppHiddenOnHome(entry.packageName, false)
                                Toast.makeText(
                                    context,
                                    R.string.hidden_apps_toast_shown,
                                    Toast.LENGTH_SHORT
                                ).show()
                                onUnhidden()
                                dialog.dismiss()
                            }
                        }
                    )
                }

                row.setOnClickListener {
                    dialog.dismiss()
                    onLaunch(entry)
                }
                listContainer.addView(row)
            }

            val scroll = ScrollView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                isFillViewport = false
                addView(listContainer)
            }
            root.addView(scroll)
        }

        dialog.setContentView(root)
        dialog.setOnShowListener {
            AppearanceController.applyToBottomSheet(dialog, prefs)
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
                val maxW = context.resources.getDimensionPixelSize(R.dimen.launcher_max_content_width)
                val lp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null && context.resources.displayMetrics.widthPixels > maxW) {
                    lp.width = maxW
                    sheet.layoutParams = lp
                }
            }
        }
        dialog.show()
    }

    fun showAdminHiddenAppsPicker(
        context: Context,
        prefs: KioskPreferences,
        allApps: List<AppEntry>,
        onChanged: () -> Unit
    ) {
        val allowed = allApps
            .filter { !prefs.isKioskActiveNow() || prefs.isAllowed(it.packageName) }
            .sortedBy { it.label.lowercase() }
        if (allowed.isEmpty()) {
            Toast.makeText(context, R.string.no_allowlisted_apps, Toast.LENGTH_SHORT).show()
            return
        }

        val currentHidden = prefs.hiddenHomePackages.toMutableSet()
        val labels = allowed.map { it.label }.toTypedArray()
        val checked = BooleanArray(allowed.size) { idx -> allowed[idx].packageName in currentHidden }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.hidden_apps_picker_title)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                val pkg = allowed[which].packageName
                if (isChecked) {
                    currentHidden.add(pkg)
                } else {
                    currentHidden.remove(pkg)
                }
            }
            .setPositiveButton(R.string.done) { _, _ ->
                prefs.hiddenHomePackages = currentHidden
                onChanged()
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
        }
        dialog.show()
    }
}
