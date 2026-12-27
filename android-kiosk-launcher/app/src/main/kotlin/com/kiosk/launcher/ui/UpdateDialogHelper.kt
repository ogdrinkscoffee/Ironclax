package com.kiosk.launcher.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.update.UpdateInstaller
import com.kiosk.launcher.update.UpdateManager
import com.kiosk.launcher.update.UpdateManifest
import java.util.Locale

/**
 * Shared self-updater popup shown for both automatic launcher checks and manual Admin checks.
 * Displays version, size, release notes (with a theme-aware skeleton state while populating),
 * Update / Later actions, and transitions inline into a determinate download progress bar.
 */
object UpdateDialogHelper {

    fun show(
        activity: Activity,
        prefs: KioskPreferences,
        updateManager: UpdateManager,
        manifest: UpdateManifest,
        resolvedFeedUrl: String? = null,
        onLater: (() -> Unit)? = null,
        onEventForwarded: ((UpdateInstaller.Event) -> Unit)? = null
    ): AlertDialog? {
        if (activity.isFinishing || activity.isDestroyed) return null

        val density = activity.resources.displayMetrics.density
        val dp = { value: Int -> (value * density).toInt() }
        val sizeMb = String.format(Locale.US, "%.1f", manifest.sizeBytes / (1024.0 * 1024.0))
        val p = AppearanceController.palette(activity, prefs)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(8))
        }

        val metaView = TextView(activity).apply {
            text = activity.getString(
                R.string.update_dialog_meta_fmt,
                manifest.versionName,
                manifest.versionCode,
                sizeMb
            )
            textSize = 13f
            setTextColor(p.secondaryText)
        }
        container.addView(metaView)

        updateManager.findApplicablePatchAsync(manifest) { patch ->
            if (patch == null || activity.isFinishing || activity.isDestroyed) return@findApplicablePatchAsync
            val patchMb = String.format(Locale.US, "%.1f", patch.sizeBytes / (1024.0 * 1024.0))
            metaView.text = activity.getString(
                R.string.update_dialog_meta_patch_fmt,
                manifest.versionName,
                manifest.versionCode,
                patchMb,
                sizeMb
            )
        }

        val notesHeader = TextView(activity).apply {
            text = activity.getString(R.string.update_whats_new_title)
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(p.primaryText)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        container.addView(notesHeader)

        val notesSkeleton = SkeletonView.buildTextLines(activity, lineCount = 3).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        container.addView(notesSkeleton)

        val notesText = TextView(activity).apply {
            text = manifest.notes?.takeIf { it.isNotBlank() }
                ?: activity.getString(R.string.update_notes_default)
            textSize = 13f
            setTextColor(p.primaryText)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        container.addView(notesText)

        // Brief skeleton handoff so release-notes layout stays steady before text displays.
        notesSkeleton.postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed) {
                notesSkeleton.visibility = View.GONE
                notesText.visibility = View.VISIBLE
            }
        }, 120L)

        val progressBar = ProgressBar(
            activity,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            progressTintList = ColorStateList.valueOf(p.uiAccent)
            indeterminateTintList = ColorStateList.valueOf(p.uiAccent)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        container.addView(progressBar)

        val progressLabel = TextView(activity).apply {
            textSize = 12f
            setTextColor(p.secondaryText)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        container.addView(progressLabel)

        var downloadStarted = false
        var allowSkipOnDismiss = true
        var dismissed = false
        val handleDismissAsLater = {
            if (!dismissed && (!downloadStarted || !allowSkipOnDismiss)) {
                dismissed = true
                if (allowSkipOnDismiss) {
                    updateManager.skip(manifest)
                }
                onLater?.invoke()
            }
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.update_dialog_title)
            .setView(container)
            .setNegativeButton(R.string.update_later) { _, _ ->
                handleDismissAsLater()
            }
            .setPositiveButton(R.string.update_action, null)
            .setOnCancelListener {
                handleDismissAsLater()
            }
            .create()

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
            val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

            positive.setOnClickListener {
                downloadStarted = true
                applyUpdatingChromeState(
                    dialog = dialog,
                    container = container,
                    updating = true,
                    idleBottomPaddingPx = dp(8),
                    updatingBottomPaddingPx = dp(18)
                )
                dialog.setCancelable(false)
                progressBar.visibility = View.VISIBLE
                progressBar.isIndeterminate = true
                progressLabel.visibility = View.VISIBLE
                progressLabel.setText(R.string.update_downloading)

                updateManager.downloadAndInstall(
                    activity = activity,
                    manifest = manifest,
                    resolvedFeedUrl = resolvedFeedUrl
                ) { event ->
                    onEventForwarded?.invoke(event)
                    if (activity.isFinishing || activity.isDestroyed) return@downloadAndInstall
                    when (event) {
                        is UpdateInstaller.Event.Progress -> {
                            progressBar.isIndeterminate = false
                            progressBar.progress = event.percent
                            val dlMb = String.format(
                                Locale.US,
                                "%.1f",
                                event.bytesDownloaded / (1024.0 * 1024.0)
                            )
                            val totMb = String.format(
                                Locale.US,
                                "%.1f",
                                (if (event.totalBytes > 0L) event.totalBytes else manifest.sizeBytes) /
                                    (1024.0 * 1024.0)
                            )
                            progressLabel.text = activity.getString(
                                R.string.update_progress_bytes_fmt,
                                event.percent,
                                dlMb,
                                totMb
                            )
                        }
                        is UpdateInstaller.Event.ApplyingPatch -> {
                            progressBar.isIndeterminate = true
                            progressLabel.setText(R.string.update_applying_patch)
                        }
                        is UpdateInstaller.Event.FallingBackToFull -> {
                            progressBar.isIndeterminate = true
                            progressLabel.setText(R.string.update_fallback_full)
                        }
                        is UpdateInstaller.Event.ReadyToInstall -> {
                            progressBar.isIndeterminate = true
                            progressLabel.setText(R.string.update_installing)
                        }
                        is UpdateInstaller.Event.NeedsUserAction -> {
                            allowSkipOnDismiss = false
                            dialog.setCancelable(true)
                            applyUpdatingChromeState(
                                dialog = dialog,
                                container = container,
                                updating = false,
                                idleBottomPaddingPx = dp(8),
                                updatingBottomPaddingPx = dp(18)
                            )
                            progressBar.visibility = View.GONE
                            progressLabel.setText(R.string.update_needs_confirm_detail)
                        }
                        is UpdateInstaller.Event.Installed -> {
                            dismissed = true
                            dialog.dismiss()
                        }
                        is UpdateInstaller.Event.Failed -> {
                            allowSkipOnDismiss = false
                            dialog.setCancelable(true)
                            applyUpdatingChromeState(
                                dialog = dialog,
                                container = container,
                                updating = false,
                                idleBottomPaddingPx = dp(8),
                                updatingBottomPaddingPx = dp(18)
                            )
                            progressBar.visibility = View.GONE
                            progressLabel.text = activity.getString(
                                R.string.update_failed_detail_fmt,
                                event.reason
                            )
                        }
                    }
                }
            }
        }

        dialog.show()
        return dialog
    }

    /**
     * Hides the dialog's Update/Later buttons and collapses the AlertDialog button bar panel
     * while updating so no empty bottom gap remains; restores both if retry/confirmation is needed.
     */
    internal fun applyUpdatingChromeState(
        dialog: AlertDialog,
        container: View,
        updating: Boolean,
        idleBottomPaddingPx: Int,
        updatingBottomPaddingPx: Int
    ) {
        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        val buttonVisibility = if (updating) View.GONE else View.VISIBLE

        positive?.apply {
            isEnabled = !updating
            visibility = buttonVisibility
        }
        negative?.apply {
            isEnabled = !updating
            visibility = buttonVisibility
        }
        neutral?.apply {
            isEnabled = !updating
            if (updating) {
                visibility = View.GONE
            }
        }

        findDialogButtonContainer(container, positive ?: negative)?.visibility = buttonVisibility

        container.setPadding(
            container.paddingLeft,
            container.paddingTop,
            container.paddingRight,
            if (updating) updatingBottomPaddingPx else idleBottomPaddingPx
        )
        container.requestLayout()
        dialog.window?.decorView?.requestLayout()
    }

    internal fun findDialogButtonContainer(contentRoot: View, actionButton: View?): View? {
        actionButton ?: return null
        val contentAncestors = HashSet<View>()
        var contentCursor: View? = contentRoot
        while (contentCursor != null) {
            contentAncestors.add(contentCursor)
            contentCursor = contentCursor.parent as? View
        }

        var topButtonAncestor: View? = null
        var cursor: View? = actionButton.parent as? View
        while (cursor != null) {
            if (cursor in contentAncestors) {
                return topButtonAncestor
            }
            topButtonAncestor = cursor
            cursor = cursor.parent as? View
        }
        return null
    }
}
