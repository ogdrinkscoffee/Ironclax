package com.kiosk.launcher.ui

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskDeviceAdminReceiver
import com.kiosk.launcher.data.KioskPreferences

/**
 * Interactive setup guide explaining how to grant Device Owner authority either
 * completely on-phone (Split-Screen Wireless Debugging with LADB or Shizuku) or from a PC,
 * plus how basic Device Admin compares.
 */
class DeviceOwnerSetupSheet(
    private val context: Context,
    private val prefs: KioskPreferences,
    private val policy: DevicePolicyHelper,
    private val onUpdated: () -> Unit = {}
) {

    fun show() {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return
        val dialog = BottomSheetDialog(context)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_device_owner_setup, null)
        dialog.setContentView(root)

        val scrollContent = root.findViewById<View>(R.id.doSetupScrollContent)
        val baseBottom = scrollContent.paddingBottom
        val palette = AppearanceController.palette(context, prefs)
        val isDark = AppearanceController.isEffectiveDark(context, prefs)

        root.background = GradientDrawable().apply {
            setColor(palette.cardBg)
            cornerRadii = floatArrayOf(
                context.dp(24).toFloat(), context.dp(24).toFloat(),
                context.dp(24).toFloat(), context.dp(24).toFloat(),
                0f, 0f, 0f, 0f
            )
        }

        dialog.setOnShowListener {
            dialog.window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                WindowInsetsControllerCompat(win, win.decorView).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                sheet.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                val maxWidth = context.resources.getDimensionPixelSize(R.dimen.launcher_max_content_width)
                val screenWidth = context.resources.displayMetrics.widthPixels
                val lp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val target = if (screenWidth > maxWidth) maxWidth else ViewGroup.LayoutParams.MATCH_PARENT
                    if (lp.width != target) lp.width = target
                    sheet.layoutParams = lp
                }
                ViewCompat.setOnApplyWindowInsetsListener(sheet) { v, insets ->
                    val statusCutout = insets.getInsetsIgnoringVisibility(
                        WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
                    )
                    val bottomBars = insets.getInsets(
                        WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
                    )
                    val mlp = v.layoutParams as? ViewGroup.MarginLayoutParams
                    val desiredTop = statusCutout.top + context.dp(8)
                    if (mlp != null && mlp.topMargin != desiredTop) {
                        mlp.topMargin = desiredTop
                        v.layoutParams = mlp
                    }
                    scrollContent.setPaddingRelative(
                        scrollContent.paddingStart,
                        scrollContent.paddingTop,
                        scrollContent.paddingEnd,
                        baseBottom + bottomBars.bottom
                    )
                    insets
                }
                ViewCompat.requestApplyInsets(sheet)
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }

        val statusBanner = root.findViewById<View>(R.id.doSetupStatusBanner)
        val statusTitle = root.findViewById<TextView>(R.id.doSetupStatusTitle)
        val statusDetail = root.findViewById<TextView>(R.id.doSetupStatusDetail)
        val refreshStatusBtn = root.findViewById<MaterialButton>(R.id.doSetupRefreshStatusButton)
        val methodGroup = root.findViewById<MaterialButtonToggleGroup>(R.id.doSetupMethodGroup)
        val panelLadb = root.findViewById<View>(R.id.doSetupPanelLadb)
        val panelShizuku = root.findViewById<View>(R.id.doSetupPanelShizuku)
        val panelPc = root.findViewById<View>(R.id.doSetupPanelPc)
        val accountsButton = root.findViewById<MaterialButton>(R.id.doSetupAccountsButton)
        val devOptsButton = root.findViewById<MaterialButton>(R.id.doSetupDevOptsButton)
        val cmdLadbText = root.findViewById<TextView>(R.id.doSetupShellCmdTextLadb)
        val cmdShizukuText = root.findViewById<TextView>(R.id.doSetupShellCmdTextShizuku)
        val cmdPcText = root.findViewById<TextView>(R.id.doSetupPcCmdText)
        val copyLadbBtn = root.findViewById<MaterialButton>(R.id.doSetupCopyShellLadbButton)
        val copyShizukuBtn = root.findViewById<MaterialButton>(R.id.doSetupCopyShellShizukuButton)
        val copyPcBtn = root.findViewById<MaterialButton>(R.id.doSetupCopyPcButton)
        val basicAdminBtn = root.findViewById<MaterialButton>(R.id.doSetupBasicAdminButton)
        val doneBtn = root.findViewById<MaterialButton>(R.id.doSetupDoneButton)

        // Populate exact copyable commands
        cmdLadbText.text = DevicePolicyHelper.SHELL_PROVISION_COMMAND
        cmdShizukuText.text = DevicePolicyHelper.SHELL_PROVISION_COMMAND
        cmdPcText.text = DevicePolicyHelper.PROVISION_COMMAND

        val pillBg = AppearanceController.buildThemePillDrawable(context, palette, 14)
        statusBanner.background = pillBg
        cmdLadbText.background = AppearanceController.buildThemePillDrawable(context, palette, 12)
        cmdShizukuText.background = AppearanceController.buildThemePillDrawable(context, palette, 12)
        cmdPcText.background = AppearanceController.buildThemePillDrawable(context, palette, 12)

        fun styleCardHierarchy(view: View) {
            when (view) {
                is MaterialCardView -> {
                    view.setCardBackgroundColor(palette.surfaceBg)
                    view.strokeColor = palette.cardStroke
                    view.strokeWidth = context.dp(1)
                }
                is MaterialButtonToggleGroup -> AppearanceController.styleSegmentedGroup(view, palette)
                is MaterialButton -> {
                    when (view.id) {
                        R.id.doSetupDoneButton,
                        R.id.doSetupRefreshStatusButton -> view.setTextColor(palette.uiAccent)
                        R.id.doSetupCopyShellLadbButton,
                        R.id.doSetupCopyShellShizukuButton,
                        R.id.doSetupCopyPcButton -> {
                            view.backgroundTintList = ColorStateList.valueOf(palette.primaryButtonBg)
                            view.setTextColor(palette.primaryButtonFg)
                        }
                        else -> if (view.parent !is MaterialButtonToggleGroup) {
                            view.backgroundTintList = ColorStateList.valueOf(palette.secondaryButtonBg)
                            view.setTextColor(palette.secondaryButtonFg)
                            view.strokeWidth = context.dp(1)
                            view.strokeColor = ColorStateList.valueOf(palette.cardStroke)
                        }
                    }
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) styleCardHierarchy(view.getChildAt(i))
            }
        }
        styleCardHierarchy(root)

        var wasOwner = policy.isDeviceOwner

        fun renderStatus(notifyHost: Boolean = false) {
            val isOwnerNow = policy.isDeviceOwner
            when {
                isOwnerNow -> {
                    statusTitle.setText(R.string.do_status_owner_active_title)
                    statusTitle.setTextColor(palette.uiAccent)
                    statusDetail.setText(R.string.do_status_owner_active_desc)
                    basicAdminBtn.visibility = View.GONE
                    if (!wasOwner) {
                        wasOwner = true
                        policy.applyPolicy()
                        Toast.makeText(context, R.string.do_status_owner_active_title, Toast.LENGTH_SHORT).show()
                    }
                }
                policy.isAdminActive -> {
                    wasOwner = false
                    statusTitle.setText(R.string.do_status_admin_only_title)
                    statusTitle.setTextColor(palette.primaryText)
                    statusDetail.setText(R.string.do_status_admin_only_desc)
                    basicAdminBtn.visibility = View.VISIBLE
                }
                else -> {
                    wasOwner = false
                    statusTitle.setText(R.string.do_status_preview_title)
                    statusTitle.setTextColor(palette.primaryText)
                    statusDetail.setText(R.string.do_status_preview_desc)
                    basicAdminBtn.visibility = View.VISIBLE
                }
            }
            basicAdminBtn.setText(
                if (policy.isAdminActive) R.string.do_setup_manage_basic_admin
                else R.string.activate_admin
            )
            if (notifyHost) onUpdated()
        }
        renderStatus(notifyHost = false)

        refreshStatusBtn.setOnClickListener {
            if (policy.isDeviceOwner) {
                policy.applyPolicy()
            }
            renderStatus(notifyHost = true)
        }

        methodGroup.check(R.id.doSetupTabLadb)
        AppearanceController.styleSegmentedGroup(methodGroup, palette)
        methodGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            panelLadb.visibility = if (checkedId == R.id.doSetupTabLadb) View.VISIBLE else View.GONE
            panelShizuku.visibility = if (checkedId == R.id.doSetupTabShizuku) View.VISIBLE else View.GONE
            panelPc.visibility = if (checkedId == R.id.doSetupTabPc) View.VISIBLE else View.GONE
            AppearanceController.styleSegmentedGroup(methodGroup, palette)
        }

        fun copyCommand(cmd: String, toastRes: Int) {
            val cb = context.getSystemService(ClipboardManager::class.java)
            cb?.setPrimaryClip(ClipData.newPlainText("dpm", cmd))
            Toast.makeText(context, toastRes, Toast.LENGTH_SHORT).show()
        }

        copyLadbBtn.setOnClickListener {
            copyCommand(DevicePolicyHelper.SHELL_PROVISION_COMMAND, R.string.do_setup_shell_copied)
        }
        copyShizukuBtn.setOnClickListener {
            copyCommand(DevicePolicyHelper.SHELL_PROVISION_COMMAND, R.string.do_setup_shell_copied)
        }
        copyPcBtn.setOnClickListener {
            copyCommand(DevicePolicyHelper.PROVISION_COMMAND, R.string.provision_copied)
        }

        accountsButton.setOnClickListener {
            prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
            policy.applyPolicy()
            val opened = runCatching {
                context.startActivity(Intent(Settings.ACTION_SYNC_SETTINGS))
                true
            }.getOrDefault(false) || runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
                true
            }.getOrDefault(false)
            if (!opened) {
                Toast.makeText(context, R.string.do_setup_open_accounts_fallback, Toast.LENGTH_SHORT).show()
            }
        }

        devOptsButton.setOnClickListener {
            prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
            policy.applyPolicy()
            val openedDev = runCatching {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                true
            }.getOrDefault(false)
            if (!openedDev) {
                runCatching { context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                Toast.makeText(context, R.string.do_setup_dev_options_hint, Toast.LENGTH_LONG).show()
            }
        }

        basicAdminBtn.setOnClickListener {
            if (policy.isAdminActive) {
                prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
                policy.applyPolicy()
                val opened = runCatching {
                    context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    true
                }.getOrDefault(false)
                if (!opened) {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
            } else {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(
                        DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                        ComponentName(context, KioskDeviceAdminReceiver::class.java)
                    )
                    .putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        context.getString(R.string.admin_explanation)
                    )
                runCatching { context.startActivity(intent) }
            }
        }

        doneBtn.setOnClickListener {
            dialog.dismiss()
        }

        val lifecycleOwner = context as? LifecycleOwner
        val resumeObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && dialog.isShowing) {
                renderStatus(notifyHost = true)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(resumeObserver)

        dialog.setOnDismissListener {
            lifecycleOwner?.lifecycle?.removeObserver(resumeObserver)
            onUpdated()
        }

        AppearanceController.applyButtonStyle(root, prefs.buttonStyle)
        dialog.show()
    }
}
