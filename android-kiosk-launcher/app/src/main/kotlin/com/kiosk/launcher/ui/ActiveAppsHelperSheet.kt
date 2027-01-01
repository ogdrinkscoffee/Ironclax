package com.kiosk.launcher.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.ForceStopHelperPolicy
import com.kiosk.launcher.admin.RamCleanerPolicy
import com.kiosk.launcher.admin.RamCleanerPolicy.ActiveAppEntry
import com.kiosk.launcher.admin.RamCleanerPolicy.ActiveSignal
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.ForceStopSessionController
import com.kiosk.launcher.service.KioskGuardAccessibilityService
import com.kiosk.launcher.usage.AppTimerEnforcer

/**
 * Bottom sheet that lists apps likely still active in Android Quick Settings Active Apps,
 * explains protected services kept alive, and launches either the bounded Accessibility Guard
 * force-stop helper or manual App Info fallback while respecting kiosk policy locks.
 */
class ActiveAppsHelperSheet(
    private val activity: Activity,
    private val prefs: KioskPreferences,
    private val onDismissed: () -> Unit = {},
    private val onOpenAdminSettings: (() -> Unit)? = null
) {

    private val appContext = activity.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dialog: BottomSheetDialog? = null
    private var loadGeneration = 0

    private lateinit var palette: AppThemePalette.ResolvedPalette
    private lateinit var contentContainer: LinearLayout
    private lateinit var loadingView: ProgressBar
    private lateinit var noticeCard: LinearLayout
    private lateinit var noticeText: TextView
    private lateinit var noticeActionBtn: MaterialButton
    private lateinit var progressCard: LinearLayout
    private lateinit var progressText: TextView
    private lateinit var cancelPassBtn: MaterialButton
    private lateinit var appsContainer: LinearLayout
    private lateinit var protectedText: TextView
    private lateinit var primaryBtn: MaterialButton

    private val selectedPackages = LinkedHashSet<String>()
    private var currentStoppable: List<ActiveAppEntry> = emptyList()
    private var currentProtected: List<ActiveAppEntry> = emptyList()
    private var isScanning = false

    fun show() {
        palette = AppearanceController.palette(activity, prefs)
        val sheetDialog = BottomSheetDialog(activity)
        val root = buildRootView()
        sheetDialog.setContentView(root)
        dialog = sheetDialog

        SheetWindowHelper.configure(
            dialog = sheetDialog,
            prefs = prefs,
            scrollBody = contentContainer,
            forceDarkBars = palette.isDark,
            applyAppearance = false
        )

        sheetDialog.setOnDismissListener {
            loadGeneration++
            mainHandler.removeCallbacksAndMessages(null)
            dialog = null
            onDismissed()
        }

        refresh()
        sheetDialog.show()
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    fun refresh() {
        if (dialog == null || activity.isFinishing || activity.isDestroyed) return
        val gen = ++loadGeneration
        isScanning = true
        loadingView.visibility = View.VISIBLE
        appsContainer.removeAllViews()
        protectedText.visibility = View.GONE
        updateGuardrailAndButtons()

        Thread {
            val entries = RamCleaner.collectActiveApps(appContext)
            mainHandler.post {
                if (dialog == null || gen != loadGeneration || activity.isFinishing || activity.isDestroyed) {
                    return@post
                }
                isScanning = false
                loadingView.visibility = View.GONE
                currentStoppable = entries.filter { !it.isProtected }
                currentProtected = entries.filter { it.isProtected }
                val validPkgs = currentStoppable.map { it.packageName }.toSet()
                selectedPackages.retainAll(validPkgs)
                if (selectedPackages.isEmpty() && currentStoppable.isNotEmpty()) {
                    currentStoppable.forEach { selectedPackages.add(it.packageName) }
                }
                renderAppsList()
                updateGuardrailAndButtons()
            }
        }.start()
    }

    private fun buildRootView(): View {
        val p = palette
        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(18), activity.dp(10), activity.dp(18), activity.dp(18))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(p.surfaceBg)
                val topR = activity.dp(26).toFloat()
                cornerRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
                setStroke(activity.dp(1), p.cardStroke)
            }
        }

        val handle = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(activity.dp(38), activity.dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = activity.dp(12)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = activity.dp(4).toFloat()
                setColor(p.divider)
            }
        }
        outer.addView(handle)

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            text = activity.getString(R.string.active_apps_sheet_title)
            textSize = 18f
            setTextColor(p.primaryText)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        val closeBtn = ImageButton(activity).apply {
            layoutParams = LinearLayout.LayoutParams(activity.dp(48), activity.dp(48))
            background = null
            contentDescription = activity.getString(R.string.btn_close)
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            imageTintList = ColorStateList.valueOf(p.secondaryText)
            setOnClickListener { dismiss() }
        }
        header.addView(title)
        header.addView(closeBtn)
        outer.addView(header)

        val subtitle = TextView(activity).apply {
            text = activity.getString(R.string.active_apps_sheet_desc)
            textSize = 12.5f
            setTextColor(p.secondaryText)
            setPadding(0, activity.dp(2), 0, activity.dp(12))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        outer.addView(subtitle)

        // Guardrail notice banner (shown when Accessibility is off or DISALLOW_APPS_CONTROL locks Settings)
        noticeCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(activity.dp(14), activity.dp(12), activity.dp(14), activity.dp(12))
            background = roundedCard(p.cardBg, p.cardStroke, 16)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = activity.dp(10) }
        }
        noticeText = TextView(activity).apply {
            textSize = 12.5f
            setTextColor(p.primaryText)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        noticeActionBtn = MaterialButton(
            activity,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(8) }
            minHeight = activity.dp(48)
            isAllCaps = false
            setTextColor(p.uiAccent)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
        }
        noticeCard.addView(noticeText)
        noticeCard.addView(noticeActionBtn)
        outer.addView(noticeCard)

        // Live force-stop session progress card
        progressCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(activity.dp(14), activity.dp(10), activity.dp(10), activity.dp(10))
            background = roundedCard(p.cardBg, p.uiAccent, 16)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = activity.dp(10) }
        }
        progressText = TextView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            textSize = 12.5f
            setTextColor(p.primaryText)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        cancelPassBtn = MaterialButton(
            activity,
            null,
            com.google.android.material.R.attr.borderlessButtonStyle
        ).apply {
            minHeight = activity.dp(48)
            isAllCaps = false
            text = activity.getString(R.string.btn_cancel)
            setTextColor(p.uiAccent)
            setOnClickListener {
                ForceStopSessionController.cancelSession(appContext)
                updateGuardrailAndButtons()
            }
        }
        progressCard.addView(progressText)
        progressCard.addView(cancelPassBtn)
        outer.addView(progressCard)

        val scroll = ScrollView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            isFillViewport = false
        }
        contentContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        loadingView = ProgressBar(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                activity.dp(32),
                activity.dp(32)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = activity.dp(16)
                bottomMargin = activity.dp(16)
            }
            indeterminateTintList = ColorStateList.valueOf(p.uiAccent)
        }
        appsContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        protectedText = TextView(activity).apply {
            textSize = 11.5f
            setTextColor(p.secondaryText)
            setPadding(activity.dp(4), activity.dp(10), activity.dp(4), activity.dp(4))
            visibility = View.GONE
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        contentContainer.addView(loadingView)
        contentContainer.addView(appsContainer)
        contentContainer.addView(protectedText)
        scroll.addView(contentContainer)
        outer.addView(scroll)

        // Footer actions
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dp(12) }
        }
        val refreshBtn = MaterialButton(
            activity,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = activity.dp(8) }
            minHeight = activity.dp(48)
            isAllCaps = false
            text = activity.getString(R.string.active_apps_refresh)
            setTextColor(p.primaryText)
            strokeColor = ColorStateList.valueOf(p.cardStroke)
            setOnClickListener { refresh() }
        }
        primaryBtn = MaterialButton(activity).apply {
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
            minHeight = activity.dp(48)
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(p.uiAccent)
            setTextColor(if (p.isDark) 0xFF0B0E14.toInt() else 0xFFFFFFFF.toInt())
            setOnClickListener { onPrimaryActionClicked() }
        }
        footer.addView(refreshBtn)
        footer.addView(primaryBtn)
        outer.addView(footer)

        return outer
    }

    private fun renderAppsList() {
        val p = palette
        appsContainer.removeAllViews()

        if (currentStoppable.isEmpty()) {
            val empty = TextView(activity).apply {
                text = activity.getString(R.string.active_apps_empty)
                textSize = 13.5f
                setTextColor(p.secondaryText)
                setPadding(activity.dp(14), activity.dp(18), activity.dp(14), activity.dp(18))
                background = roundedCard(p.cardBg, p.cardStroke, 16)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            }
            appsContainer.addView(empty)
        } else {
            for (entry in currentStoppable) {
                appsContainer.addView(buildAppRow(entry))
            }
        }

        if (currentProtected.isNotEmpty()) {
            val names = currentProtected.take(5).map { resolveLabel(it.packageName) }
            val suffix = if (currentProtected.size > 5) " (+${currentProtected.size - 5})" else ""
            protectedText.text = activity.getString(
                R.string.active_apps_protected_note_fmt,
                names.joinToString(", ") + suffix
            )
            protectedText.visibility = View.VISIBLE
        } else {
            protectedText.visibility = View.GONE
        }
    }

    private fun buildAppRow(entry: ActiveAppEntry): View {
        val p = palette
        val pm = appContext.packageManager
        val label = resolveLabel(entry.packageName)

        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = activity.dp(56)
            setPadding(activity.dp(10), activity.dp(8), activity.dp(6), activity.dp(8))
            background = roundedCard(p.cardBg, p.cardStroke, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = activity.dp(8) }
        }

        val check = CheckBox(activity).apply {
            isChecked = entry.packageName in selectedPackages
            buttonTintList = ColorStateList.valueOf(p.uiAccent)
            minimumWidth = activity.dp(48)
            minimumHeight = activity.dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked) selectedPackages.add(entry.packageName)
                else selectedPackages.remove(entry.packageName)
                updateGuardrailAndButtons()
            }
        }
        val icon = ImageView(activity).apply {
            layoutParams = LinearLayout.LayoutParams(activity.dp(34), activity.dp(34)).apply {
                marginEnd = activity.dp(10)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            val drawable = runCatching { pm.getApplicationIcon(entry.packageName) }.getOrNull()
            if (drawable != null) setImageDrawable(drawable)
        }
        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val nameTv = TextView(activity).apply {
            text = label
            textSize = 14f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(p.primaryText)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        val signalTv = TextView(activity).apply {
            text = signalLabel(entry.signal)
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(p.secondaryText)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        labels.addView(nameTv)
        labels.addView(signalTv)

        val appInfoBtn = MaterialButton(
            activity,
            null,
            com.google.android.material.R.attr.borderlessButtonStyle
        ).apply {
            minWidth = activity.dp(48)
            minHeight = activity.dp(48)
            isAllCaps = false
            textSize = 11.5f
            text = activity.getString(R.string.active_apps_open_info)
            setTextColor(p.uiAccent)
            setOnClickListener { openAppInfoManually(entry.packageName) }
        }

        row.addView(check)
        row.addView(icon)
        row.addView(labels)
        row.addView(appInfoBtn)
        row.setOnClickListener { check.isChecked = !check.isChecked }
        return row
    }

    private fun updateGuardrailAndButtons() {
        val controlsLocked = prefs.disallowAppsControl && !prefs.isAdminTemporarilyUnlocked()
        val a11yEnabled = AppTimerEnforcer.isAccessibilityGuardEnabled(activity)
        val a11yConnected = KioskGuardAccessibilityService.isConnected()
        val sessionSnap = ForceStopSessionController.snapshot()

        if (sessionSnap.active) {
            progressCard.visibility = View.VISIBLE
            val appName = sessionSnap.currentPackage?.let { resolveLabel(it) }.orEmpty()
            progressText.text = activity.getString(
                R.string.active_apps_progress_fmt,
                sessionSnap.currentIndex,
                sessionSnap.totalCount,
                appName
            )
        } else {
            progressCard.visibility = View.GONE
        }

        when {
            controlsLocked -> {
                noticeCard.visibility = View.VISIBLE
                noticeText.text = activity.getString(R.string.active_apps_locked_notice)
                noticeActionBtn.visibility = if (onOpenAdminSettings != null) View.VISIBLE else View.GONE
                noticeActionBtn.text = activity.getString(R.string.active_apps_unlock_admin_action)
                noticeActionBtn.setOnClickListener {
                    dismiss()
                    onOpenAdminSettings?.invoke()
                }
            }
            !a11yEnabled || !a11yConnected -> {
                noticeCard.visibility = View.VISIBLE
                noticeText.text = activity.getString(R.string.active_apps_a11y_needed)
                noticeActionBtn.visibility = View.VISIBLE
                noticeActionBtn.text = activity.getString(R.string.active_apps_enable_a11y_action)
                noticeActionBtn.setOnClickListener { openAccessibilitySettings() }
            }
            else -> {
                noticeCard.visibility = View.GONE
            }
        }

        val canAutoStop = !isScanning &&
            !sessionSnap.active &&
            !controlsLocked &&
            a11yEnabled &&
            a11yConnected &&
            selectedPackages.isNotEmpty()

        primaryBtn.text = if (selectedPackages.isEmpty()) {
            activity.getString(R.string.active_apps_force_stop_empty)
        } else {
            activity.getString(R.string.active_apps_force_stop_selected_fmt, selectedPackages.size)
        }
        primaryBtn.isEnabled = canAutoStop
        primaryBtn.alpha = if (canAutoStop) 1f else 0.5f
    }

    private fun onPrimaryActionClicked() {
        val targets = selectedPackages.toList()
        if (targets.isEmpty()) return
        val started = ForceStopSessionController.startSession(
            context = appContext,
            packages = targets,
            onProgress = {
                mainHandler.post { updateGuardrailAndButtons() }
            },
            onFinished = { result ->
                mainHandler.post {
                    if (!activity.isFinishing && !activity.isDestroyed) {
                        val msg = formatResultMessage(result)
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                        refresh()
                    }
                }
            }
        )
        if (!started) {
            Toast.makeText(activity, activity.getString(R.string.active_apps_nothing_selected), Toast.LENGTH_SHORT).show()
        } else {
            updateGuardrailAndButtons()
        }
    }

    private fun formatResultMessage(result: ForceStopHelperPolicy.SessionResult): String {
        return when {
            result.cancelled -> activity.getString(
                R.string.active_apps_result_cancelled_fmt,
                result.stoppedPackages.size
            )
            result.failedPackages.isNotEmpty() || result.skippedPackages.isNotEmpty() -> activity.getString(
                R.string.active_apps_result_partial_fmt,
                result.stoppedPackages.size,
                result.skippedPackages.size + result.failedPackages.size
            )
            else -> activity.getString(
                R.string.active_apps_result_done_fmt,
                result.stoppedPackages.size
            )
        }
    }

    private fun openAppInfoManually(packageName: String) {
        val launched = runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            Toast.makeText(activity, activity.getString(R.string.active_apps_open_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAccessibilitySettings() {
        val launched = runCatching {
            activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            true
        }.getOrDefault(false)
        if (!launched) {
            Toast.makeText(activity, activity.getString(R.string.active_apps_open_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveLabel(packageName: String): String {
        val pm = appContext.packageManager
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    private fun signalLabel(signal: ActiveSignal): String = when (signal) {
        ActiveSignal.ONGOING_NOTIFICATION -> activity.getString(R.string.active_apps_signal_fgs)
        ActiveSignal.MEDIA_SESSION -> activity.getString(R.string.active_apps_signal_media)
        ActiveSignal.RUNNING_PROCESS -> activity.getString(R.string.active_apps_signal_running)
        ActiveSignal.RECENT_FOREGROUND -> activity.getString(R.string.active_apps_signal_recent)
    }

    private fun roundedCard(fill: Int, stroke: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = activity.dp(radiusDp).toFloat()
            setStroke(activity.dp(1), stroke)
        }
}
