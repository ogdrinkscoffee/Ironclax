package com.kiosk.launcher.ui

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AdminSectionPolicy
import com.kiosk.launcher.admin.AppPasswordPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.KioskDeviceAdminReceiver
import com.kiosk.launcher.admin.LockUnlockPolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskFolder
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetType
import com.kiosk.launcher.data.LockScreenShortcuts
import com.kiosk.launcher.schedule.KioskSchedule
import com.kiosk.launcher.schedule.ScheduleController
import com.kiosk.launcher.schedule.ScheduleParse
import com.kiosk.launcher.service.KioskGuardAccessibilityService
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.update.UpdateInstaller
import com.kiosk.launcher.update.UpdateManager
import com.kiosk.launcher.update.UpdateManifest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

class AdminSettingsActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper
    private lateinit var appRepo: InstalledAppsRepository
    private lateinit var updates: UpdateManager

    private lateinit var adminScroll: NestedScrollView
    private lateinit var adminContent: LinearLayout
    private lateinit var sectionChips: ChipGroup
    private lateinit var organizeSectionsButton: MaterialButton
    private lateinit var toggleHiddenSectionsButton: MaterialButton
    private lateinit var adminHiddenEmptyText: TextView

    private lateinit var cardOwner: View
    private lateinit var cardDigitalDetox: View
    private lateinit var cardSecurity: View
    private lateinit var cardAdminWindow: View
    private lateinit var cardGuardPermissions: View
    private lateinit var cardHomeLayout: View
    private lateinit var cardUpdate: View
    private lateinit var cardMode: View
    private lateinit var cardBrowser: View
    private lateinit var cardCustomLockScreen: View
    private lateinit var cardAllowlist: View
    private lateinit var cardSchedule: View
    private lateinit var cardStrongRestrictions: View
    private lateinit var cardLocks: View

    private lateinit var detoxStatusText: TextView
    private lateinit var detoxDurationValue: TextView
    private lateinit var detoxMinusDayButton: MaterialButton
    private lateinit var detoxMinusHourButton: MaterialButton
    private lateinit var detoxPlusHourButton: MaterialButton
    private lateinit var detoxPlusDayButton: MaterialButton
    private lateinit var detoxPreset1h: MaterialButton
    private lateinit var detoxPreset6h: MaterialButton
    private lateinit var detoxPreset1d: MaterialButton
    private lateinit var detoxPreset7d: MaterialButton
    private lateinit var detoxPreset30d: MaterialButton
    private lateinit var detoxPreset90d: MaterialButton
    private lateinit var detoxShowHomeSwitch: SwitchMaterial
    private lateinit var detoxWidgetSwitch: SwitchMaterial
    private lateinit var detoxPreviewHomeButton: MaterialButton
    private lateinit var detoxEnableSwitch: SwitchMaterial

    private lateinit var adminWindowStatus: TextView
    private lateinit var adminWindowMinusButton: MaterialButton
    private lateinit var adminWindowDurationText: TextView
    private lateinit var adminWindowPlusButton: MaterialButton
    private lateinit var openSystemSettingsButton: MaterialButton
    private lateinit var relockSystemAccessButton: MaterialButton

    private lateinit var permOverlayStatus: TextView
    private lateinit var permOverlayButton: MaterialButton
    private lateinit var permAccessibilityStatus: TextView
    private lateinit var permAccessibilityButton: MaterialButton
    private lateinit var permUsageStatus: TextView
    private lateinit var permUsageButton: MaterialButton
    private lateinit var permBatteryStatus: TextView
    private lateinit var permBatteryButton: MaterialButton
    private lateinit var manageFoldersButton: MaterialButton
    private lateinit var reorderHomeIconsButton: MaterialButton

    private lateinit var strongRestrictionsContainer: LinearLayout
    private lateinit var locksContainer: LinearLayout
    private lateinit var browserTogglesContainer: LinearLayout
    private lateinit var customLockContainer: LinearLayout
    private lateinit var customLockStatus: TextView
    private lateinit var customLockSummary: TextView
    private lateinit var adminLockSecurityGroup: MaterialButtonToggleGroup
    private lateinit var adminLockPassStatus: TextView
    private lateinit var adminLockPassButton: MaterialButton
    private lateinit var adminLockGlobalSizeGroup: MaterialButtonToggleGroup
    private lateinit var lockCustomizeSheetButton: MaterialButton
    private lateinit var lockNoteInput: TextInputEditText
    private lateinit var lockQuickAppsButton: MaterialButton
    private lateinit var appPinStatus: TextView
    private lateinit var appsSearchInput: TextInputEditText
    private lateinit var appsSummaryHint: TextView
    private lateinit var appsContainer: LinearLayout
    private lateinit var allowAllSwitch: SwitchMaterial
    private lateinit var allowListDayGroup: MaterialButtonToggleGroup
    private lateinit var allowListScopeHint: TextView
    private lateinit var scheduleSwitch: SwitchMaterial
    private lateinit var scheduleWindowsInput: TextInputEditText
    private lateinit var scheduleHint: TextView
    private lateinit var modeGroup: MaterialButtonToggleGroup
    private lateinit var domainsInput: TextInputEditText
    private lateinit var blockedKeywordsInput: TextInputEditText
    private lateinit var clearPanicButton: View
    private lateinit var modeHint: TextView
    private lateinit var defaultLauncherSwitch: SwitchMaterial
    private lateinit var defaultLauncherDetail: TextView
    private lateinit var kioskStateDetail: TextView
    private lateinit var activateAdminButton: MaterialButton
    private lateinit var releaseOwnerButton: View
    private lateinit var updateStatus: TextView
    private lateinit var updateDetail: TextView
    private lateinit var updateProgress: LinearProgressIndicator
    private lateinit var updateCheckButton: View
    private lateinit var updateInstallButton: View
    private lateinit var updateFeedInput: TextInputEditText
    private lateinit var updateCustomSourceToggle: View
    private lateinit var updateCustomSourceContainer: View

    private var availableUpdate: UpdateManifest? = null
    private var availableUpdateFeedUrl: String? = null
    private var updateInProgress = false

    /** Guards the switch listener while it is being synced to the observed state. */
    private var syncingLauncherSwitch = false

    /** The system Home picker is open and its answer is not in yet. */
    private var pendingHomeRequest = false

    /** Bumped per scan so a slow, stale result can't repaint the list. */
    private var allowListRequest = 0
    private var loadedApps: List<AppEntry> = emptyList()
    private var appSearchQuery: String = ""
    private var editingWeekendAllowlist = false
    private var syncingScheduleSwitch = false
    private var syncingDetoxUi = false
    private var selectedSectionId: Int = R.id.chipAdminAll
    private var showHiddenSections = false
    private lateinit var sectionSpecs: List<AdminSectionSpec>

    private data class AdminSectionSpec(
        val id: String,
        val titleRes: Int,
        val categoryRes: Int,
        val card: View,
        val matchesChip: (Int) -> Boolean
    )

    private val homeRoleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            reconcileDefaultLauncherResult()
        }

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val handler = Handler(Looper.getMainLooper())
    private val adminWindowTick = object : Runnable {
        override fun run() {
            if (!prefs.isAdminTemporarilyUnlocked()) {
                if (prefs.adminUnlockedUntilMs > 0L) {
                    prefs.endTemporaryAdminWindow()
                    policy.applyPolicy()
                    renderPolicyLog()
                }
                renderAdminWindow()
                return
            }
            renderAdminWindow()
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        if (prefs.isDigitalDetoxActive()) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            toast(getString(R.string.detox_admin_locked_toast_fmt, remaining))
            finish()
            return
        }
        setContentView(R.layout.activity_admin_settings)

        policy = DevicePolicyHelper(this)
        appRepo = InstalledAppsRepository(this)
        updates = UpdateManager(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.actionOpenSystemSettings) {
                openSystemSettings(Intent(Settings.ACTION_SETTINGS), fallbackIntent = null)
                true
            } else {
                false
            }
        }

        adminScroll = findViewById(R.id.adminScroll)
        adminContent = findViewById(R.id.adminContent)
        applyEdgeToEdge(toolbar, adminScroll)
        applyResponsiveWidth()

        sectionChips = findViewById(R.id.adminSectionChips)
        organizeSectionsButton = findViewById(R.id.organizeSectionsButton)
        toggleHiddenSectionsButton = findViewById(R.id.toggleHiddenSectionsButton)
        adminHiddenEmptyText = findViewById(R.id.adminHiddenEmptyText)

        cardOwner = findViewById(R.id.cardOwner)
        cardDigitalDetox = findViewById(R.id.cardDigitalDetox)
        cardSecurity = findViewById(R.id.cardSecurity)
        cardAdminWindow = findViewById(R.id.cardAdminWindow)
        cardGuardPermissions = findViewById(R.id.cardGuardPermissions)
        cardHomeLayout = findViewById(R.id.cardHomeLayout)
        cardUpdate = findViewById(R.id.cardUpdate)
        cardMode = findViewById(R.id.cardMode)
        cardBrowser = findViewById(R.id.cardBrowser)
        cardCustomLockScreen = findViewById(R.id.cardCustomLockScreen)
        cardAllowlist = findViewById(R.id.cardAllowlist)
        cardSchedule = findViewById(R.id.cardSchedule)
        cardStrongRestrictions = findViewById(R.id.cardStrongRestrictions)
        cardLocks = findViewById(R.id.cardLocks)

        detoxStatusText = findViewById(R.id.detoxStatusText)
        detoxDurationValue = findViewById(R.id.detoxDurationValue)
        detoxMinusDayButton = findViewById(R.id.detoxMinusDayButton)
        detoxMinusHourButton = findViewById(R.id.detoxMinusHourButton)
        detoxPlusHourButton = findViewById(R.id.detoxPlusHourButton)
        detoxPlusDayButton = findViewById(R.id.detoxPlusDayButton)
        detoxPreset1h = findViewById(R.id.detoxPreset1h)
        detoxPreset6h = findViewById(R.id.detoxPreset6h)
        detoxPreset1d = findViewById(R.id.detoxPreset1d)
        detoxPreset7d = findViewById(R.id.detoxPreset7d)
        detoxPreset30d = findViewById(R.id.detoxPreset30d)
        detoxPreset90d = findViewById(R.id.detoxPreset90d)
        detoxShowHomeSwitch = findViewById(R.id.detoxShowHomeSwitch)
        detoxWidgetSwitch = findViewById(R.id.detoxWidgetSwitch)
        detoxPreviewHomeButton = findViewById(R.id.detoxPreviewHomeButton)
        detoxEnableSwitch = findViewById(R.id.detoxEnableSwitch)

        adminWindowStatus = findViewById(R.id.adminWindowStatus)
        adminWindowMinusButton = findViewById(R.id.adminWindowMinusButton)
        adminWindowDurationText = findViewById(R.id.adminWindowDurationText)
        adminWindowPlusButton = findViewById(R.id.adminWindowPlusButton)
        openSystemSettingsButton = findViewById(R.id.openSystemSettingsButton)
        relockSystemAccessButton = findViewById(R.id.relockSystemAccessButton)

        permOverlayStatus = findViewById(R.id.permOverlayStatus)
        permOverlayButton = findViewById(R.id.permOverlayButton)
        permAccessibilityStatus = findViewById(R.id.permAccessibilityStatus)
        permAccessibilityButton = findViewById(R.id.permAccessibilityButton)
        permUsageStatus = findViewById(R.id.permUsageStatus)
        permUsageButton = findViewById(R.id.permUsageButton)
        permBatteryStatus = findViewById(R.id.permBatteryStatus)
        permBatteryButton = findViewById(R.id.permBatteryButton)
        manageFoldersButton = findViewById(R.id.manageFoldersButton)
        reorderHomeIconsButton = findViewById(R.id.reorderHomeIconsButton)

        strongRestrictionsContainer = findViewById(R.id.strongRestrictionsContainer)
        locksContainer = findViewById(R.id.locksContainer)
        browserTogglesContainer = findViewById(R.id.browserTogglesContainer)
        customLockContainer = findViewById(R.id.customLockContainer)
        customLockStatus = findViewById(R.id.customLockStatus)
        customLockSummary = findViewById(R.id.customLockSummary)
        adminLockSecurityGroup = findViewById(R.id.adminLockSecurityGroup)
        adminLockPassStatus = findViewById(R.id.adminLockPassStatus)
        adminLockPassButton = findViewById(R.id.adminLockPassButton)
        adminLockGlobalSizeGroup = findViewById(R.id.adminLockGlobalSizeGroup)
        lockCustomizeSheetButton = findViewById(R.id.lockCustomizeSheetButton)
        lockNoteInput = findViewById(R.id.lockNoteInput)
        lockQuickAppsButton = findViewById(R.id.lockQuickAppsButton)
        appPinStatus = findViewById(R.id.appPinStatus)
        appsSearchInput = findViewById(R.id.appsSearchInput)
        appsSummaryHint = findViewById(R.id.appsSummaryHint)
        appsContainer = findViewById(R.id.appsContainer)
        allowAllSwitch = findViewById(R.id.allowAllSwitch)
        allowListDayGroup = findViewById(R.id.allowListDayGroup)
        allowListScopeHint = findViewById(R.id.allowListScopeHint)
        scheduleSwitch = findViewById(R.id.scheduleSwitch)
        scheduleWindowsInput = findViewById(R.id.scheduleWindowsInput)
        scheduleHint = findViewById(R.id.scheduleHint)
        modeGroup = findViewById(R.id.modeGroup)
        domainsInput = findViewById(R.id.domainsInput)
        blockedKeywordsInput = findViewById(R.id.blockedKeywordsInput)
        clearPanicButton = findViewById(R.id.clearPanicButton)
        modeHint = findViewById(R.id.modeHint)
        defaultLauncherSwitch = findViewById(R.id.defaultLauncherSwitch)
        defaultLauncherDetail = findViewById(R.id.defaultLauncherDetail)
        kioskStateDetail = findViewById(R.id.kioskStateDetail)
        activateAdminButton = findViewById(R.id.activateAdminButton)
        releaseOwnerButton = findViewById(R.id.releaseOwnerButton)
        releaseOwnerButton.setOnClickListener { confirmReleaseOwner() }

        setupAdminWindowUi()
        setupGuardPermissionsUi()
        setupHomeLayoutUi()
        setupDigitalDetoxUi()
        setupSectionOrganization()
        updateStatus = findViewById(R.id.updateStatus)
        updateDetail = findViewById(R.id.updateDetail)
        updateProgress = findViewById(R.id.updateProgress)
        updateCheckButton = findViewById(R.id.updateCheckButton)
        updateInstallButton = findViewById(R.id.updateInstallButton)
        updateFeedInput = findViewById(R.id.updateFeedInput)
        updateCustomSourceToggle = findViewById(R.id.updateCustomSourceToggle)
        updateCustomSourceContainer = findViewById(R.id.updateCustomSourceContainer)
        updateCustomSourceContainer.visibility =
            if (prefs.updateFeedUrl.isNotBlank()) View.VISIBLE else View.GONE
        updateCustomSourceToggle.setOnClickListener {
            updateCustomSourceContainer.visibility =
                if (updateCustomSourceContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        updateCheckButton.setOnClickListener { checkForUpdates(manual = true) }
        updateInstallButton.setOnClickListener { installAvailableUpdate() }
        findViewById<View>(R.id.updateFeedSave).setOnClickListener { saveUpdateFeed() }

        findViewById<View>(R.id.defaultLauncherRow).setOnClickListener { defaultLauncherSwitch.toggle() }
        defaultLauncherSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingLauncherSwitch) return@setOnCheckedChangeListener
            if (checked) requestDefaultLauncher() else dropDefaultLauncher()
        }

        findViewById<View>(R.id.allowAllRow).setOnClickListener { allowAllSwitch.toggle() }
        findViewById<View>(R.id.scheduleSwitchRow).setOnClickListener { scheduleSwitch.toggle() }

        findViewById<View>(R.id.changePinButton).setOnClickListener { changePin() }
        findViewById<View>(R.id.appPinButton).setOnClickListener { changeAppAccessPin() }
        findViewById<View>(R.id.lockNoteSave).setOnClickListener { saveLockNote() }
        lockQuickAppsButton.setOnClickListener { editQuickLaunchApps() }
        lockCustomizeSheetButton.setOnClickListener {
            LockScreenCustomizerSheet(this, prefs) {
                renderCustomLockScreenSummary()
                renderLockSecurityState()
                renderDigitalDetox()
                renderPolicyLog()
            }.show()
        }
        findViewById<View>(R.id.lockPreviewButton).setOnClickListener {
            KioskLockScreenActivity.launch(this, preview = true)
        }
        findViewById<View>(R.id.copyCommandButton).setOnClickListener { copyProvisionCommand() }
        activateAdminButton.setOnClickListener { activateDeviceAdmin() }
        clearPanicButton.setOnClickListener {
            prefs.clearPanicLockdown()
            policy.applyPolicy()
            renderRecoveryState()
            renderPolicyLog()
            toast(getString(R.string.panic_cleared))
        }
        findViewById<View>(R.id.openBrowserButton).setOnClickListener {
            startActivity(Intent(this, KioskBrowserActivity::class.java))
        }
        findViewById<View>(R.id.diagnosticsButton).setOnClickListener {
            startActivity(Intent(this, DiagnosticsActivity::class.java))
        }
        findViewById<View>(R.id.domainsSave).setOnClickListener { saveBrowserFilters() }
        findViewById<View>(R.id.scheduleSave).setOnClickListener { saveSchedule() }

        appsSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                appSearchQuery = s?.toString().orEmpty().trim()
                if (loadedApps.isNotEmpty()) renderAllowListRows(loadedApps)
            }
        })

        domainsInput.setText(prefs.domains().sorted().joinToString("\n"))
        blockedKeywordsInput.setText(prefs.blockedKeywords().sorted().joinToString("\n"))
        scheduleWindowsInput.setText(prefs.scheduleWindows)
        editingWeekendAllowlist = KioskSchedule.isWeekend(System.currentTimeMillis())

        if (savedInstanceState != null) {
            selectedSectionId = savedInstanceState.getInt(STATE_SECTION, R.id.chipAdminAll)
            showHiddenSections = savedInstanceState.getBoolean(STATE_SHOW_HIDDEN, false)
        }
        sectionChips.setOnCheckedStateChangeListener { _, checkedIds ->
            val chipId = checkedIds.firstOrNull() ?: R.id.chipAdminAll
            applySectionFilter(chipId, resetScroll = true)
        }
        val restoredChip = selectedSectionId
            .takeIf { sectionChips.findViewById<View>(it) != null }
            ?: R.id.chipAdminAll
        sectionChips.check(restoredChip)
        applySectionFilter(restoredChip, resetScroll = false)

        renderOwner()
        renderDigitalDetox()
        renderDefaultLauncher()
        renderRecoveryState()
        renderAdminWindow()
        renderUpdate()
        renderMode()
        renderBrowserToggles()
        renderStrongRestrictions()
        renderLocks()
        renderCustomLockScreen()
        renderAppAccessPin()
        renderSchedule()
        renderAllowList()

        modeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.kioskMode = when (checkedId) {
                R.id.modeSingle -> KioskPreferences.MODE_SINGLE
                R.id.modeBrowser -> KioskPreferences.MODE_BROWSER
                else -> KioskPreferences.MODE_MULTI
            }
            policy.applyPolicy()
            modeHint.text = modeDescription(prefs.kioskMode)
            if (loadedApps.isNotEmpty()) updateAppsSummaryHint(loadedApps)
        }

        allowAllSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.allowAllApps = checked
            policy.applyPolicy()
            if (loadedApps.isEmpty()) renderAllowList() else renderAllowListRows(loadedApps)
        }

        allowListDayGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            editingWeekendAllowlist = checkedId == R.id.allowListWeekends
            if (loadedApps.isNotEmpty()) renderAllowListRows(loadedApps)
        }

        scheduleSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingScheduleSwitch) return@setOnCheckedChangeListener
            if (checked) prefs.seedDayListsFromLegacyAllowlist()
            prefs.scheduleEnabled = checked
            prefs.logPolicy(
                getString(if (checked) R.string.log_schedule_enabled else R.string.log_schedule_disabled)
            )
            ScheduleController.refresh(this)
            policy.applyPolicy()
            renderSchedule()
            renderCustomLockScreenStatus()
            if (loadedApps.isEmpty()) renderAllowList() else renderAllowListRows(loadedApps)
            renderPolicyLog()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SECTION, selectedSectionId)
        outState.putBoolean(STATE_SHOW_HIDDEN, showHiddenSections)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.isDigitalDetoxActive()) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            toast(getString(R.string.detox_admin_locked_toast_fmt, remaining))
            finish()
            return
        }
        // Adopt the opt-in only once Android really resolves Home to this app, so a
        // dismissed system prompt cannot leave an enabled kiosk that owns nothing.
        if (pendingHomeRequest) {
            reconcileDefaultLauncherResult()
            updateGuardPermissionsStatus()
        } else {
            // Coming back from the system Home picker can change which policy applies.
            policy.applyPolicy()
            ScreenLockService.sync(this)
            renderOwner()
            renderDigitalDetox()
            renderDefaultLauncher()
            renderCustomLockScreenStatus()
            renderCustomLockScreenSummary()
            renderLockSecurityState()
            renderRecoveryState()
            renderAdminWindow()
            scheduleAdminWindowTick()
            updateGuardPermissionsStatus()
            renderPolicyLog()
        }
        // Jumped here from the launcher's update banner: land on the Security/Update section.
        if (intent?.getIntExtra(EXTRA_UPDATE_VERSION, 0)?.let { it > 0 } == true) {
            intent?.removeExtra(EXTRA_UPDATE_VERSION)
            sectionChips.check(R.id.chipAdminSecurity)
            applySectionFilter(R.id.chipAdminSecurity, resetScroll = true)
            if (availableUpdate == null) checkForUpdates(manual = true)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(adminWindowTick)
    }

    private fun applyResponsiveWidth() {
        val content = findViewById<View>(R.id.adminContent)
        content.post {
            val maxPx = resources.getDimensionPixelSize(R.dimen.si_max_content_width)
            val widthPx = resources.displayMetrics.widthPixels
            val params = content.layoutParams
            val target = min(widthPx, maxPx)
            if (params.width != target) {
                params.width = target
                content.layoutParams = params
            }
        }
    }

    private fun setupSectionOrganization() {
        sectionSpecs = listOf(
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_OWNER,
                titleRes = R.string.eyebrow_device_owner,
                categoryRes = R.string.admin_cat_device,
                card = cardOwner,
                matchesChip = { it == R.id.chipAdminDevice }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_DIGITAL_DETOX,
                titleRes = R.string.eyebrow_digital_detox,
                categoryRes = R.string.admin_cat_security,
                card = cardDigitalDetox,
                matchesChip = { it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_SECURITY,
                titleRes = R.string.eyebrow_security,
                categoryRes = R.string.admin_cat_security,
                card = cardSecurity,
                matchesChip = { it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_ADMIN_WINDOW,
                titleRes = R.string.eyebrow_admin_window,
                categoryRes = R.string.admin_cat_device_security,
                card = cardAdminWindow,
                matchesChip = { it == R.id.chipAdminDevice || it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_GUARD_PERMISSIONS,
                titleRes = R.string.eyebrow_guard_permissions,
                categoryRes = R.string.admin_cat_security,
                card = cardGuardPermissions,
                matchesChip = { it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_HOME_LAYOUT,
                titleRes = R.string.eyebrow_home_layout,
                categoryRes = R.string.admin_cat_security,
                card = cardHomeLayout,
                matchesChip = { it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_UPDATE,
                titleRes = R.string.eyebrow_update,
                categoryRes = R.string.admin_cat_security,
                card = cardUpdate,
                matchesChip = { it == R.id.chipAdminSecurity }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_MODE,
                titleRes = R.string.eyebrow_kiosk_mode,
                categoryRes = R.string.admin_cat_browser,
                card = cardMode,
                matchesChip = { it == R.id.chipAdminBrowser }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_BROWSER,
                titleRes = R.string.eyebrow_kiosk_browser,
                categoryRes = R.string.admin_cat_browser,
                card = cardBrowser,
                matchesChip = { it == R.id.chipAdminBrowser }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_CUSTOM_LOCK,
                titleRes = R.string.eyebrow_custom_lock_screen,
                categoryRes = R.string.admin_cat_lock_screen,
                card = cardCustomLockScreen,
                matchesChip = { it == R.id.chipAdminLockScreen }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_ALLOWLIST,
                titleRes = R.string.eyebrow_allowed_apps,
                categoryRes = R.string.admin_cat_apps,
                card = cardAllowlist,
                matchesChip = { it == R.id.chipAdminApps }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_SCHEDULE,
                titleRes = R.string.eyebrow_schedule,
                categoryRes = R.string.admin_cat_apps,
                card = cardSchedule,
                matchesChip = { it == R.id.chipAdminApps }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_STRONG_RESTRICTIONS,
                titleRes = R.string.eyebrow_strong_restrictions,
                categoryRes = R.string.admin_cat_locks,
                card = cardStrongRestrictions,
                matchesChip = { it == R.id.chipAdminLocks }
            ),
            AdminSectionSpec(
                id = AdminSectionPolicy.SECTION_LOCKS,
                titleRes = R.string.eyebrow_device_locks,
                categoryRes = R.string.admin_cat_locks,
                card = cardLocks,
                matchesChip = { it == R.id.chipAdminLocks }
            )
        )

        organizeSectionsButton.setOnClickListener { showOrganizeSectionsDialog() }
        toggleHiddenSectionsButton.setOnClickListener {
            val hiddenCount = prefs.hiddenAdminSections().size
            if (hiddenCount == 0 && !showHiddenSections) {
                toast(getString(R.string.admin_no_hidden_toast))
                return@setOnClickListener
            }
            showHiddenSections = !showHiddenSections
            applySectionFilter(selectedSectionId, resetScroll = false)
        }
    }

    private fun applySectionFilter(chipId: Int, resetScroll: Boolean) {
        selectedSectionId = chipId
        val showAll = chipId == R.id.chipAdminAll
        val order = prefs.adminSectionOrder()
        val hidden = prefs.hiddenAdminSections()
        val specMap = sectionSpecs.associateBy { it.id }
        val orderedSpecs = order.mapNotNull { specMap[it] }

        val desiredChildren = orderedSpecs.map { it.card } + adminHiddenEmptyText
        val needsReorder = adminContent.childCount != desiredChildren.size ||
            desiredChildren.indices.any { adminContent.getChildAt(it) !== desiredChildren[it] }
        if (needsReorder) {
            adminContent.removeAllViews()
            orderedSpecs.forEach { adminContent.addView(it.card) }
            adminContent.addView(adminHiddenEmptyText)
        }

        if (hidden.isEmpty()) {
            showHiddenSections = false
        }

        var firstVisibleFound = false
        orderedSpecs.forEach { spec ->
            val isHidden = spec.id in hidden
            val matches = showAll || spec.matchesChip(chipId)
            val isVisible = matches && (!isHidden || showHiddenSections)

            spec.card.visibility = if (isVisible) View.VISIBLE else View.GONE
            syncCardHiddenBanner(spec, isHidden && showHiddenSections)

            if (isVisible) {
                (spec.card.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    val targetMargin = if (!firstVisibleFound) 0 else dp(14)
                    if (lp.topMargin != targetMargin) {
                        lp.topMargin = targetMargin
                        spec.card.layoutParams = lp
                    }
                }
                firstVisibleFound = true
            }
        }

        adminHiddenEmptyText.visibility = if (firstVisibleFound) View.GONE else View.VISIBLE
        updateHiddenSectionsButton(hidden.size)

        if (resetScroll) {
            adminScroll.scrollTo(0, 0)
        }
    }

    private fun updateHiddenSectionsButton(hiddenCount: Int) {
        toggleHiddenSectionsButton.text = when {
            hiddenCount == 0 -> getString(R.string.admin_hidden_none)
            showHiddenSections -> getString(R.string.admin_hide_hidden_fmt, hiddenCount)
            else -> getString(R.string.admin_show_hidden_fmt, hiddenCount)
        }
    }

    private fun syncCardHiddenBanner(spec: AdminSectionSpec, showBanner: Boolean) {
        val inner = (spec.card as? ViewGroup)?.getChildAt(0) as? LinearLayout ?: return
        var banner = inner.findViewWithTag<View>(TAG_HIDDEN_BANNER)
        if (showBanner) {
            if (banner == null) {
                val row = LinearLayout(this).apply {
                    tag = TAG_HIDDEN_BANNER
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(R.drawable.bg_pill)
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }
                val label = TextView(this).apply {
                    setText(R.string.admin_section_hidden_badge)
                    textSize = 11f
                    setTextColor(colorOf(R.color.text_secondary))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val unhideBtn = MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                    setText(R.string.admin_section_unhide)
                    textSize = 11f
                    minHeight = dp(32)
                    minimumHeight = dp(32)
                    setPadding(dp(8), 0, dp(8), 0)
                    setOnClickListener {
                        val updated = prefs.hiddenAdminSections().toMutableSet()
                        updated.remove(spec.id)
                        prefs.setHiddenAdminSections(updated)
                        applySectionFilter(selectedSectionId, resetScroll = false)
                    }
                }
                row.addView(label)
                row.addView(unhideBtn)
                inner.addView(row, 0)
                banner = row
            }
            banner.visibility = View.VISIBLE
            spec.card.alpha = 0.88f
        } else {
            banner?.visibility = View.GONE
            spec.card.alpha = 1f
        }
    }

    private fun showOrganizeSectionsDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_organize_sections, null)
        val container = dialogView.findViewById<LinearLayout>(R.id.organizeSectionsContainer)
        val specMap = sectionSpecs.associateBy { it.id }

        var workingOrder = prefs.adminSectionOrder().toMutableList()
        val workingHidden = prefs.hiddenAdminSections().toMutableSet()

        lateinit var renderRows: () -> Unit
        renderRows = {
            container.removeAllViews()
            workingOrder.forEachIndexed { index, id ->
                val spec = specMap[id] ?: return@forEachIndexed
                val row = layoutInflater.inflate(R.layout.item_organize_section, container, false)
                val titleView = row.findViewById<TextView>(R.id.orgSectionTitle)
                val categoryView = row.findViewById<TextView>(R.id.orgSectionCategory)
                val upBtn = row.findViewById<ImageButton>(R.id.orgSectionMoveUp)
                val downBtn = row.findViewById<ImageButton>(R.id.orgSectionMoveDown)
                val visibleSwitch = row.findViewById<SwitchMaterial>(R.id.orgSectionVisibleSwitch)

                titleView.setText(spec.titleRes)
                categoryView.setText(spec.categoryRes)

                upBtn.isEnabled = index > 0
                upBtn.alpha = if (index > 0) 1f else 0.3f
                upBtn.setOnClickListener {
                    workingOrder = AdminSectionPolicy.moveSection(workingOrder, id, -1).toMutableList()
                    renderRows()
                }

                downBtn.isEnabled = index < workingOrder.lastIndex
                downBtn.alpha = if (index < workingOrder.lastIndex) 1f else 0.3f
                downBtn.setOnClickListener {
                    workingOrder = AdminSectionPolicy.moveSection(workingOrder, id, +1).toMutableList()
                    renderRows()
                }

                visibleSwitch.setOnCheckedChangeListener(null)
                visibleSwitch.isChecked = id !in workingHidden
                visibleSwitch.setOnCheckedChangeListener { _, isVisible ->
                    if (isVisible) workingHidden.remove(id) else workingHidden.add(id)
                }

                container.addView(row)
            }
        }

        renderRows()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.admin_organize_sections)
            .setView(dialogView)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.admin_section_reset_default) { _, _ ->
                prefs.setAdminSectionOrder(AdminSectionPolicy.DEFAULT_ORDER)
                prefs.setHiddenAdminSections(emptySet())
                showHiddenSections = false
                applySectionFilter(selectedSectionId, resetScroll = false)
                toast(getString(R.string.admin_sections_reset_toast))
            }
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.setAdminSectionOrder(workingOrder)
                prefs.setHiddenAdminSections(workingHidden)
                if (workingHidden.isEmpty()) showHiddenSections = false
                applySectionFilter(selectedSectionId, resetScroll = false)
            }
            .show()
    }

    // --------------------------------------------------------------- digital detox
    private fun setupDigitalDetoxUi() {
        val adjustDuration: (Int) -> Unit = { deltaMinutes ->
            prefs.digitalDetoxDurationMinutes =
                DigitalDetoxPolicy.clampMinutes(prefs.digitalDetoxDurationMinutes + deltaMinutes)
            renderDigitalDetox()
        }
        val setDuration: (Int) -> Unit = { minutes ->
            prefs.digitalDetoxDurationMinutes = DigitalDetoxPolicy.clampMinutes(minutes)
            renderDigitalDetox()
        }

        detoxMinusDayButton.setOnClickListener { adjustDuration(-DigitalDetoxPolicy.MINUTES_PER_DAY) }
        detoxMinusHourButton.setOnClickListener { adjustDuration(-DigitalDetoxPolicy.MINUTES_PER_HOUR) }
        detoxPlusHourButton.setOnClickListener { adjustDuration(DigitalDetoxPolicy.MINUTES_PER_HOUR) }
        detoxPlusDayButton.setOnClickListener { adjustDuration(DigitalDetoxPolicy.MINUTES_PER_DAY) }

        detoxPreset1h.setOnClickListener { setDuration(60) }
        detoxPreset6h.setOnClickListener { setDuration(6 * 60) }
        detoxPreset1d.setOnClickListener { setDuration(DigitalDetoxPolicy.MINUTES_PER_DAY) }
        detoxPreset7d.setOnClickListener { setDuration(7 * DigitalDetoxPolicy.MINUTES_PER_DAY) }
        detoxPreset30d.setOnClickListener { setDuration(30 * DigitalDetoxPolicy.MINUTES_PER_DAY) }
        detoxPreset90d.setOnClickListener { setDuration(90 * DigitalDetoxPolicy.MINUTES_PER_DAY) }

        findViewById<View>(R.id.detoxShowHomeRow).setOnClickListener { detoxShowHomeSwitch.toggle() }
        detoxShowHomeSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingDetoxUi) return@setOnCheckedChangeListener
            prefs.digitalDetoxShowOnHome = checked
        }

        findViewById<View>(R.id.detoxWidgetRow).setOnClickListener { detoxWidgetSwitch.toggle() }
        detoxWidgetSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingDetoxUi) return@setOnCheckedChangeListener
            val updated = LockScreenConfig.setSlotEnabled(
                prefs.lockWidgetSlots(),
                LockWidgetType.DETOX,
                checked
            )
            prefs.setLockWidgetSlots(updated)
            renderCustomLockScreenSummary()
        }

        detoxPreviewHomeButton.setOnClickListener {
            startActivity(
                Intent(this, KioskLauncherActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(KioskLauncherActivity.EXTRA_PREVIEW_DETOX, true)
            )
        }

        findViewById<View>(R.id.detoxEnableRow).setOnClickListener { detoxEnableSwitch.toggle() }
        detoxEnableSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingDetoxUi || !checked) return@setOnCheckedChangeListener
            confirmStartDigitalDetox()
        }
    }

    private fun renderDigitalDetox() {
        syncingDetoxUi = true
        val mins = prefs.digitalDetoxDurationMinutes
        val formatted = DigitalDetoxPolicy.formatDurationShort(mins)
        detoxDurationValue.text = getString(R.string.detox_duration_fmt, formatted)
        detoxMinusDayButton.isEnabled = mins > DigitalDetoxPolicy.MIN_MINUTES
        detoxMinusHourButton.isEnabled = mins > DigitalDetoxPolicy.MIN_MINUTES
        detoxPlusHourButton.isEnabled = mins < DigitalDetoxPolicy.MAX_MINUTES
        detoxPlusDayButton.isEnabled = mins < DigitalDetoxPolicy.MAX_MINUTES

        val active = prefs.isDigitalDetoxActive()
        if (active) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            detoxStatusText.text = getString(R.string.detox_status_active_fmt, remaining)
            detoxStatusText.setTextColor(colorOf(R.color.danger))
        } else {
            detoxStatusText.setText(R.string.detox_status_off)
            detoxStatusText.setTextColor(colorOf(R.color.text_primary))
        }

        detoxShowHomeSwitch.isChecked = prefs.digitalDetoxShowOnHome
        detoxWidgetSwitch.isChecked =
            prefs.lockWidgetSlots().firstOrNull { it.type == LockWidgetType.DETOX }?.enabled == true
        detoxEnableSwitch.isChecked = active
        syncingDetoxUi = false
    }

    private fun confirmStartDigitalDetox() {
        val mins = prefs.digitalDetoxDurationMinutes
        val formatted = DigitalDetoxPolicy.formatDurationShort(mins)
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.detox_confirm_title_fmt, formatted))
            .setMessage(getString(R.string.detox_confirm_body_fmt, formatted))
            .setOnCancelListener {
                syncingDetoxUi = true
                detoxEnableSwitch.isChecked = false
                syncingDetoxUi = false
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                syncingDetoxUi = true
                detoxEnableSwitch.isChecked = false
                syncingDetoxUi = false
            }
            .setPositiveButton(R.string.detox_confirm_action) { _, _ ->
                prefs.startDigitalDetox(mins)
                prefs.logPolicy(getString(R.string.log_detox_started_fmt, formatted))
                toast(getString(R.string.detox_started_toast_fmt, formatted))
                finish()
            }
            .show()
    }

    // ---------------------------------------------------------------- provisioning
    private fun renderOwner() {
        val status = findViewById<TextView>(R.id.ownerStatus)
        val detail = findViewById<TextView>(R.id.ownerDetail)

        if (policy.isDeviceOwner) {
            status.setText(R.string.owner_active_title)
            detail.setText(R.string.owner_active_detail)
        } else {
            status.setText(R.string.owner_preview_title)
            detail.text = getString(R.string.owner_preview_detail_fmt, DevicePolicyHelper.PROVISION_COMMAND)
        }
        val adminActive = policy.isAdminActive
        activateAdminButton.setText(
            if (adminActive) R.string.admin_active_badge else R.string.activate_admin
        )
        activateAdminButton.alpha = if (adminActive) 0.7f else 1f
        // The way out only exists while this app really owns the device.
        releaseOwnerButton.visibility = if (policy.isDeviceOwner) View.VISIBLE else View.GONE
    }

    private fun confirmReleaseOwner() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.release_owner_confirm_title)
            .setMessage(R.string.release_owner_confirm_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.release_owner_confirm_action) { _, _ -> releaseOwner() }
            .show()
    }

    private fun releaseOwner() {
        if (policy.isInLockTaskMode()) policy.stopKiosk(this)
        val result = policy.relinquishDeviceOwner()
        ScreenLockService.sync(this)
        renderOwner()
        renderDefaultLauncher()
        renderCustomLockScreenStatus()
        renderRecoveryState()
        renderPolicyLog()

        when (result) {
            DevicePolicyHelper.OwnershipRelease.RELEASED -> showReleasedDialog()
            DevicePolicyHelper.OwnershipRelease.NOT_OWNER ->
                toast(getString(R.string.release_owner_not_owner))
            DevicePolicyHelper.OwnershipRelease.FAILED ->
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.release_owner_failed_title)
                    .setMessage(R.string.release_owner_failed_body)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
        }
    }

    private fun showReleasedDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.release_owner_done_title)
            .setMessage(R.string.release_owner_done_body)
            .setNegativeButton(R.string.release_owner_later, null)
            .setPositiveButton(R.string.release_owner_uninstall) { _, _ -> openUninstaller() }
            .show()
    }

    private fun openUninstaller() {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
        if (!runCatching { startActivity(intent); true }.getOrDefault(false)) {
            toast(getString(R.string.release_owner_uninstall_manual))
        }
    }

    // --------------------------------------------------------------- default home
    private fun renderDefaultLauncher() {
        val active = policy.isDefaultLauncher
        syncingLauncherSwitch = true
        defaultLauncherSwitch.isChecked = active
        syncingLauncherSwitch = false
        defaultLauncherDetail.text = getString(
            if (active) R.string.default_launcher_on else R.string.default_launcher_off
        )
        renderKioskState()
    }

    /** The explicit kiosk state, which survives a launcher change until Admin changes it. */
    private fun renderKioskState() {
        val enabled = prefs.kioskEnabled == true
        kioskStateDetail.setText(
            when {
                !enabled -> R.string.kiosk_state_off
                policy.isDefaultLauncher -> R.string.kiosk_state_on
                else -> R.string.kiosk_state_pending
            }
        )
    }

    private fun requestDefaultLauncher() {
        if (policy.pinAsHomeLauncher()) {
            prefs.kioskEnabled = true
            prefs.logPolicy(getString(R.string.log_default_launcher_on))
            toast(getString(R.string.default_launcher_set))
            policy.applyPolicy()
            ScreenLockService.sync(this)
            renderDefaultLauncher()
            renderCustomLockScreenStatus()
            renderPolicyLog()
            return
        }
        pendingHomeRequest = true
        if (!openDefaultLauncherPicker(policy.homePickerIntent())) {
            pendingHomeRequest = false
            toast(getString(R.string.default_launcher_manual))
            renderDefaultLauncher()
            return
        }
        toast(getString(R.string.default_launcher_confirm))
    }

    private fun dropDefaultLauncher() {
        prefs.kioskEnabled = false
        pendingHomeRequest = false
        if (policy.isInLockTaskMode()) policy.stopKiosk(this)
        val cleared = policy.clearHomeLauncher()
        policy.applyPolicy()
        ScreenLockService.sync(this)
        renderDefaultLauncher()
        renderCustomLockScreenStatus()
        renderPolicyLog()
        if (cleared && !policy.isDefaultLauncher) {
            prefs.logPolicy(getString(R.string.log_default_launcher_off))
            toast(getString(R.string.default_launcher_cleared))
            return
        }
        openDefaultLauncherSettings(Intent(Settings.ACTION_HOME_SETTINGS))
        toast(getString(R.string.default_launcher_manual_off))
    }

    private fun openDefaultLauncherPicker(intent: Intent): Boolean {
        prepareSystemSettingsUnlock(showUnlockedToast = false)
        if (runCatching { homeRoleLauncher.launch(intent); true }.getOrDefault(false)) {
            return true
        }
        return runCatching {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            true
        }.getOrDefault(false)
    }

    private fun openDefaultLauncherSettings(intent: Intent): Boolean =
        openSystemSettings(
            targetIntent = intent,
            fallbackIntent = Intent(Settings.ACTION_HOME_SETTINGS),
            showUnlockedToast = false
        )

    private fun reconcileDefaultLauncherResult() {
        val hadPending = pendingHomeRequest
        pendingHomeRequest = false
        if (policy.isDefaultLauncher) {
            if (prefs.kioskEnabled != true) {
                prefs.kioskEnabled = true
                prefs.logPolicy(getString(R.string.log_default_launcher_on))
            }
            if (hadPending) {
                toast(getString(R.string.default_launcher_set))
                if (prefs.isAdminTemporarilyUnlocked()) {
                    prefs.endTemporaryAdminWindow()
                }
            }
        }
        policy.applyPolicy()
        ScreenLockService.sync(this)
        renderOwner()
        renderDefaultLauncher()
        renderCustomLockScreenStatus()
        renderCustomLockScreenSummary()
        renderRecoveryState()
        renderAdminWindow()
        scheduleAdminWindowTick()
        renderPolicyLog()
    }

    private fun renderRecoveryState() {
        clearPanicButton.visibility = if (prefs.isPanicLocked()) View.VISIBLE else View.GONE
    }

    // ------------------------------------------- temporary system settings access
    private fun setupAdminWindowUi() {
        adminWindowMinusButton.setOnClickListener {
            val cur = prefs.adminUnlockMinutes
            val next = if (cur <= KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES) {
                KioskPreferences.MIN_ADMIN_UNLOCK_MINUTES
            } else {
                ((cur - 1) / KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES) *
                    KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES
            }
            prefs.adminUnlockMinutes = next
            renderAdminWindow()
        }
        adminWindowPlusButton.setOnClickListener {
            val cur = prefs.adminUnlockMinutes
            val next = if (cur < KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES) {
                KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES
            } else {
                cur + KioskPreferences.ADMIN_UNLOCK_STEP_MINUTES
            }
            prefs.adminUnlockMinutes = next
            renderAdminWindow()
        }
        openSystemSettingsButton.setOnClickListener {
            openSystemSettings(Intent(Settings.ACTION_SETTINGS), fallbackIntent = null)
        }
        relockSystemAccessButton.setOnClickListener {
            prefs.endTemporaryAdminWindow()
            policy.applyPolicy()
            renderAdminWindow()
            renderPolicyLog()
            toast(getString(R.string.admin_window_closed))
        }
    }

    private fun renderAdminWindow() {
        val minutes = prefs.adminUnlockMinutes
        adminWindowDurationText.text = getString(R.string.admin_window_value_fmt, minutes)
        adminWindowMinusButton.isEnabled = minutes > KioskPreferences.MIN_ADMIN_UNLOCK_MINUTES
        adminWindowPlusButton.isEnabled = minutes < KioskPreferences.MAX_ADMIN_UNLOCK_MINUTES

        val unlocked = prefs.isAdminTemporarilyUnlocked()
        if (unlocked) {
            val remainingMins = ((prefs.adminUnlockRemainingSeconds() + 59) / 60).coerceAtLeast(1)
            adminWindowStatus.visibility = View.VISIBLE
            adminWindowStatus.text = getString(R.string.admin_window_remaining_fmt, remainingMins)
            relockSystemAccessButton.visibility = View.VISIBLE
        } else {
            adminWindowStatus.visibility = View.GONE
            relockSystemAccessButton.visibility = View.GONE
        }
    }

    private fun scheduleAdminWindowTick() {
        handler.removeCallbacks(adminWindowTick)
        if (prefs.isAdminTemporarilyUnlocked()) {
            handler.postDelayed(adminWindowTick, 5_000L)
        }
    }

    private fun prepareSystemSettingsUnlock(showUnlockedToast: Boolean) {
        val minutes = prefs.adminUnlockMinutes
        val wasUnlocked = prefs.isAdminTemporarilyUnlocked()
        prefs.grantTemporaryAdminWindow(minutes)
        policy.applyPolicy()
        if (policy.isInLockTaskMode()) {
            policy.stopKiosk(this)
        }
        renderAdminWindow()
        scheduleAdminWindowTick()
        renderPolicyLog()
        if (showUnlockedToast && !wasUnlocked) {
            toast(getString(R.string.system_settings_unlocked_toast_fmt, minutes))
        }
    }

    /**
     * Opens an Android Settings screen cleanly while Admin Settings is open by granting the
     * configured temporary admin unlock window, releasing lock task mode, and re-applying policy.
     */
    private fun openSystemSettings(
        targetIntent: Intent,
        fallbackIntent: Intent? = Intent(Settings.ACTION_SETTINGS),
        showUnlockedToast: Boolean = true
    ): Boolean {
        prepareSystemSettingsUnlock(showUnlockedToast)
        val launched = runCatching { startActivity(targetIntent); true }.getOrDefault(false) ||
            (fallbackIntent != null && runCatching { startActivity(fallbackIntent); true }.getOrDefault(false))
        if (!launched) {
            toast(getString(R.string.system_settings_unavailable))
        }
        return launched
    }

    // --------------------------------------------------- guard permissions & folders
    private fun setupGuardPermissionsUi() {
        val openOverlay = {
            openSystemSettings(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
                fallbackIntent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName")
                )
            )
            Unit
        }
        findViewById<View>(R.id.permOverlayRow).setOnClickListener { openOverlay() }
        permOverlayButton.setOnClickListener { openOverlay() }

        val openAccessibility = {
            openSystemSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Unit
        }
        findViewById<View>(R.id.permAccessibilityRow).setOnClickListener { openAccessibility() }
        permAccessibilityButton.setOnClickListener { openAccessibility() }

        val openUsage = {
            openSystemSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Unit
        }
        findViewById<View>(R.id.permUsageRow).setOnClickListener { openUsage() }
        permUsageButton.setOnClickListener { openUsage() }

        val openBattery = {
            val powerManager = getSystemService(PowerManager::class.java)
            val primary = if (powerManager != null && !powerManager.isIgnoringBatteryOptimizations(packageName)) {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            } else {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            }
            openSystemSettings(
                primary,
                fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
            Unit
        }
        findViewById<View>(R.id.permBatteryRow).setOnClickListener { openBattery() }
        permBatteryButton.setOnClickListener { openBattery() }
    }

    private fun updateGuardPermissionsStatus() {
        val hasOverlay = Settings.canDrawOverlays(this)
        permOverlayStatus.text = getString(if (hasOverlay) R.string.perm_status_granted else R.string.perm_status_missing)
        permOverlayStatus.setTextColor(ContextCompat.getColor(this, if (hasOverlay) android.R.color.holo_green_dark else android.R.color.holo_red_dark))

        val hasAccess = isAccessibilityServiceEnabled()
        permAccessibilityStatus.text = getString(if (hasAccess) R.string.perm_status_granted else R.string.perm_status_missing)
        permAccessibilityStatus.setTextColor(ContextCompat.getColor(this, if (hasAccess) android.R.color.holo_green_dark else android.R.color.holo_red_dark))

        val hasUsage = isUsageStatsGranted()
        permUsageStatus.text = getString(if (hasUsage) R.string.perm_status_granted else R.string.perm_status_missing)
        permUsageStatus.setTextColor(ContextCompat.getColor(this, if (hasUsage) android.R.color.holo_green_dark else android.R.color.holo_red_dark))

        val powerManager = getSystemService(PowerManager::class.java)
        val hasBattery = powerManager != null && powerManager.isIgnoringBatteryOptimizations(packageName)
        permBatteryStatus.text = getString(if (hasBattery) R.string.perm_status_granted else R.string.perm_status_missing)
        permBatteryStatus.setTextColor(ContextCompat.getColor(this, if (hasBattery) android.R.color.holo_green_dark else android.R.color.holo_red_dark))
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (!enabled) return false
        val services = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val expectedComponent = ComponentName(this, KioskGuardAccessibilityService::class.java).flattenToString()
        return services.contains(expectedComponent, ignoreCase = true)
    }

    private fun isUsageStatsGranted(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun setupHomeLayoutUi() {
        manageFoldersButton.setOnClickListener { showManageFoldersDialog() }
        reorderHomeIconsButton.setOnClickListener {
            toast(getString(R.string.reorder_icons_hint))
            startActivity(
                Intent(this, KioskLauncherActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    private fun showManageFoldersDialog() {
        val folders = prefs.homeFolders()
        val items = mutableListOf<String>()
        folders.forEach { items.add("📁 ${it.name} (${it.packageNames.size} apps)") }
        items.add(getString(R.string.folder_create_new))

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.manage_folders_button)
            .setItems(items.toTypedArray()) { _, which ->
                if (which == folders.size) {
                    showEditFolderDialog(null)
                } else if (which in folders.indices) {
                    showEditFolderDialog(folders[which])
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showEditFolderDialog(folder: KioskFolder?) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_folder, null)
        val nameInput = dialogView.findViewById<EditText>(R.id.folderNameInput)
        val nameError = dialogView.findViewById<TextView>(R.id.folderNameError)
        val appsEmpty = dialogView.findViewById<TextView>(R.id.folderAppsEmpty)
        val appsScroll = dialogView.findViewById<View>(R.id.folderAppsScroll)
        val appsContainer = dialogView.findViewById<LinearLayout>(R.id.folderAppsContainer)

        nameInput.setText(folder?.name.orEmpty())
        nameInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!s.isNullOrBlank()) nameError.visibility = View.GONE
            }
        })

        val selectedPackages = linkedSetOf<String>().apply {
            folder?.packageNames?.let { addAll(it) }
        }
        var eligibleApps: List<AppEntry> = emptyList()

        val populateAppsList: (List<AppEntry>) -> Unit = { all ->
            eligibleApps = all.filter {
                prefs.allowAllApps || prefs.isAllowlistedAnywhere(it.packageName)
            }
            appsContainer.removeAllViews()
            if (eligibleApps.isEmpty()) {
                appsEmpty.visibility = View.VISIBLE
                appsScroll.visibility = View.GONE
            } else {
                appsEmpty.visibility = View.GONE
                appsScroll.visibility = View.VISIBLE
                eligibleApps.forEach { entry ->
                    val row = layoutInflater.inflate(R.layout.item_folder_app_choice, appsContainer, false)
                    val icon = row.findViewById<ImageView>(R.id.folderAppIcon)
                    val label = row.findViewById<TextView>(R.id.folderAppLabel)
                    val check = row.findViewById<MaterialCheckBox>(R.id.folderAppCheck)

                    icon.setImageDrawable(entry.icon)
                    label.text = entry.label
                    check.setOnCheckedChangeListener(null)
                    check.isChecked = selectedPackages.contains(entry.packageName)
                    check.setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) selectedPackages.add(entry.packageName)
                        else selectedPackages.remove(entry.packageName)
                    }
                    row.setOnClickListener { check.toggle() }
                    appsContainer.addView(row)
                }
            }
        }

        val presentDialog: () -> Unit = {
            val builder = MaterialAlertDialogBuilder(this)
                .setTitle(if (folder == null) R.string.create_folder_title else R.string.edit_folder_title)
                .setView(dialogView)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
            if (folder != null) {
                builder.setNeutralButton(R.string.folder_delete) { _, _ ->
                    prefs.deleteFolder(folder.id)
                    toast(getString(R.string.folder_deleted_toast))
                }
            }
            val dialog = builder.create()
            dialog.setOnShowListener {
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                    val name = nameInput.text?.toString().orEmpty().trim()
                    if (name.isEmpty()) {
                        nameError.setText(R.string.folder_name_required)
                        nameError.visibility = View.VISIBLE
                        nameInput.requestFocus()
                        return@setOnClickListener
                    }
                    val finalPkgs = eligibleApps
                        .map { it.packageName }
                        .filter { selectedPackages.contains(it) }
                    if (folder == null) {
                        prefs.createFolder(name, finalPkgs)
                        toast(getString(R.string.folder_created_toast))
                    } else {
                        prefs.updateFolder(folder.id, name, finalPkgs)
                        toast(getString(R.string.folder_updated_toast))
                    }
                    dialog.dismiss()
                }
            }
            dialog.show()
        }

        if (loadedApps.isNotEmpty()) {
            populateAppsList(loadedApps)
            presentDialog()
        } else {
            appRepo.launchableAsync { all ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    loadedApps = all
                    populateAppsList(all)
                    presentDialog()
                }
            }
        }
    }

    private fun copyProvisionCommand() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(
                getString(R.string.clipboard_label_provision),
                DevicePolicyHelper.PROVISION_COMMAND
            )
        )
        toast(getString(R.string.provision_copied))
    }

    private fun activateDeviceAdmin() {
        if (policy.isAdminActive) {
            toast(getString(R.string.admin_already_active))
            return
        }
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(
                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                ComponentName(this, KioskDeviceAdminReceiver::class.java)
            )
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                getString(R.string.admin_explanation)
            )
        runCatching { startActivity(intent) }
    }

    // ---------------------------------------------------------------- in-app update
    private fun renderUpdate() {
        val installed = getString(
            R.string.update_installed_fmt,
            updates.installedVersionName(),
            updates.installedVersionCode()
        )
        updateFeedInput.setText(prefs.updateFeedUrl)

        val available = availableUpdate
        when {
            updateInProgress -> Unit
            available != null && updates.isUpdateAvailable(available) -> {
                updateStatus.setText(R.string.update_available_title)
                updateDetail.text = getString(
                    R.string.update_available_detail_fmt,
                    available.versionName,
                    available.versionCode,
                    available.sizeBytes / (1024 * 1024)
                )
                updateInstallButton.visibility = View.VISIBLE
            }
            else -> {
                updateStatus.text = installed
                updateDetail.setText(R.string.update_up_to_date)
                updateInstallButton.visibility = View.GONE
            }
        }
        updateProgress.visibility = View.GONE
        updateCheckButton.isEnabled = !updateInProgress
    }

    private fun checkForUpdates(manual: Boolean) {
        if (updateInProgress) return
        if (manual) {
            updateStatus.setText(R.string.update_checking)
            updateDetail.text = ""
            updateCheckButton.isEnabled = false
        }
        updates.checkDetailed { outcome ->
            if (isFinishing || isDestroyed) return@checkDetailed
            when (outcome) {
                is UpdateManager.CheckOutcome.Success -> {
                    availableUpdate = outcome.manifest
                    availableUpdateFeedUrl = outcome.resolvedFeedUrl
                    renderUpdate()
                    if (manual && updates.isUpdateAvailable(outcome.manifest)) {
                        runInstall(outcome.manifest)
                    }
                }
                is UpdateManager.CheckOutcome.Error -> {
                    availableUpdate = null
                    availableUpdateFeedUrl = null
                    renderUpdate()
                    if (manual) {
                        updateStatus.setText(R.string.update_check_failed)
                        updateDetail.text = getString(R.string.update_check_failed_detail_fmt, outcome.reason)
                    }
                }
            }
        }
    }

    private fun installAvailableUpdate() {
        val manifest = availableUpdate ?: return
        if (!updates.isUpdateAvailable(manifest)) return

        val notes = getString(
            R.string.update_confirm_body_fmt,
            manifest.versionName,
            manifest.versionCode
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.update_confirm_title)
            .setMessage(notes)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.update_later) { _, _ ->
                updates.skip(manifest)
                availableUpdate = null
                renderUpdate()
            }
            .setPositiveButton(R.string.update_now) { _, _ -> runInstall(manifest) }
            .show()
    }

    private fun runInstall(manifest: UpdateManifest) {
        updateInProgress = true
        updateInstallButton.visibility = View.GONE
        updateCheckButton.isEnabled = false
        updateProgress.visibility = View.VISIBLE
        updateProgress.isIndeterminate = true
        updateStatus.setText(R.string.update_downloading)
        updateDetail.text = ""

        updates.downloadAndInstall(
            this,
            manifest,
            resolvedFeedUrl = availableUpdateFeedUrl
        ) { event ->
            if (isFinishing || isDestroyed) return@downloadAndInstall
            when (event) {
                is UpdateInstaller.Event.Progress -> {
                    updateProgress.isIndeterminate = false
                    updateProgress.progress = event.percent
                    updateDetail.text = getString(R.string.update_progress_fmt, event.percent)
                }
                is UpdateInstaller.Event.Failed -> {
                    updateInProgress = false
                    updateProgress.visibility = View.GONE
                    updateCheckButton.isEnabled = true
                    updateStatus.setText(R.string.update_failed)
                    updateDetail.text = event.reason
                }
                UpdateInstaller.Event.ReadyToInstall -> {
                    updateProgress.isIndeterminate = true
                    updateStatus.setText(R.string.update_installing)
                }
                is UpdateInstaller.Event.NeedsUserAction -> {
                    updateInProgress = false
                    updateProgress.visibility = View.GONE
                    updateStatus.setText(R.string.update_needs_confirm)
                    updateDetail.setText(R.string.update_needs_confirm_detail)
                    updateInstallButton.visibility = View.VISIBLE
                    updateCheckButton.isEnabled = true
                }
                UpdateInstaller.Event.Installed -> {
                    updateInProgress = false
                    updateProgress.visibility = View.GONE
                    updateStatus.setText(R.string.update_installed_again)
                    updateCheckButton.isEnabled = true
                }
            }
        }
    }

    private fun saveUpdateFeed() {
        val raw = updateFeedInput.text?.toString().orEmpty().trim()
        prefs.updateFeedUrl = raw
        prefs.lastUpdateCheckMs = 0L
        availableUpdate = null
        availableUpdateFeedUrl = null
        toast(getString(if (raw.isEmpty()) R.string.update_feed_cleared else R.string.update_feed_saved))
        renderUpdate()
    }

    // ----------------------------------------------------------------------- mode
    private fun renderMode() {
        val checked = when (prefs.kioskMode) {
            KioskPreferences.MODE_SINGLE -> R.id.modeSingle
            KioskPreferences.MODE_BROWSER -> R.id.modeBrowser
            else -> R.id.modeMulti
        }
        modeGroup.check(checked)
        modeHint.text = modeDescription(prefs.kioskMode)
    }

    private fun modeDescription(mode: String): String = when (mode) {
        KioskPreferences.MODE_SINGLE -> getString(R.string.mode_desc_single)
        KioskPreferences.MODE_BROWSER -> getString(R.string.mode_desc_browser)
        else -> getString(R.string.mode_desc_multi)
    }

    // --------------------------------------------------------- browser toggles
    private fun renderBrowserToggles() {
        browserTogglesContainer.removeAllViews()
        addToggle(
            browserTogglesContainer,
            getString(R.string.browser_show_on_home),
            getString(R.string.browser_show_on_home_desc),
            prefs.showBrowserOnHome
        ) {
            prefs.showBrowserOnHome = it
        }
        addToggle(
            browserTogglesContainer,
            getString(R.string.lock_unsupported_browsers),
            getString(R.string.lock_unsupported_browsers_desc),
            prefs.blockUnsupportedBrowsers
        ) {
            prefs.blockUnsupportedBrowsers = it
            applyLocks()
        }
        addToggle(
            browserTogglesContainer,
            getString(R.string.lock_short_feeds),
            getString(R.string.lock_short_feeds_desc),
            prefs.blockShortFormFeeds
        ) {
            prefs.blockShortFormFeeds = it
            applyLocks()
        }
    }

    // --------------------------------------------------------- strong restrictions
    private fun renderStrongRestrictions() {
        strongRestrictionsContainer.removeAllViews()
        addToggle(
            strongRestrictionsContainer,
            getString(R.string.restriction_safe_boot),
            getString(R.string.restriction_safe_boot_desc),
            prefs.disallowSafeBoot
        ) {
            prefs.disallowSafeBoot = it
            applyLocks()
        }
        addToggle(
            strongRestrictionsContainer,
            getString(R.string.restriction_factory_reset),
            getString(R.string.restriction_factory_reset_desc),
            prefs.disallowFactoryReset
        ) {
            prefs.disallowFactoryReset = it
            applyLocks()
        }
        addToggle(
            strongRestrictionsContainer,
            getString(R.string.restriction_add_user),
            getString(R.string.restriction_add_user_desc),
            prefs.disallowAddUser
        ) {
            prefs.disallowAddUser = it
            applyLocks()
        }
        addToggle(
            strongRestrictionsContainer,
            getString(R.string.restriction_apps_control),
            getString(R.string.restriction_apps_control_desc),
            prefs.disallowAppsControl
        ) {
            prefs.disallowAppsControl = it
            applyLocks()
            if (!it) policy.forceReleaseAppControl()
        }
    }

    // ---------------------------------------------------------------------- locks
    private fun renderLocks() {
        locksContainer.removeAllViews()
        addToggle(
            locksContainer,
            getString(R.string.lock_status_bar),
            getString(R.string.lock_status_bar_desc),
            prefs.statusBarLocked
        ) {
            prefs.statusBarLocked = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_keyguard),
            getString(R.string.lock_keyguard_desc),
            prefs.keyguardDisabled
        ) {
            prefs.keyguardDisabled = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_camera),
            getString(R.string.lock_camera_desc),
            prefs.cameraDisabled
        ) {
            prefs.cameraDisabled = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_screenshots),
            getString(R.string.lock_screenshots_desc),
            prefs.screenCaptureDisabled
        ) {
            prefs.screenCaptureDisabled = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_usb),
            getString(R.string.lock_usb_desc),
            prefs.usbLocked
        ) {
            prefs.usbLocked = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_date_time),
            getString(R.string.lock_date_time_desc),
            prefs.dateTimeLocked
        ) {
            prefs.dateTimeLocked = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_stay_awake),
            getString(R.string.lock_stay_awake_desc),
            prefs.stayAwake
        ) {
            prefs.stayAwake = it
            applyLocks()
        }
        addToggle(
            locksContainer,
            getString(R.string.lock_window_guard),
            getString(R.string.lock_window_guard_desc),
            prefs.guardEnabled
        ) { enabled ->
            prefs.guardEnabled = enabled
            prefs.logPolicy(getString(if (enabled) R.string.log_guard_enabled else R.string.log_guard_disabled))
            if (enabled) {
                openSystemSettings(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                    showUnlockedToast = false
                )
                toast(getString(R.string.accessibility_prompt_toast))
            }
            renderPolicyLog()
        }
    }

    private fun applyLocks() {
        policy.applyPolicy()
        renderPolicyLog()
    }

    private fun addToggle(
        target: LinearLayout,
        title: String,
        subtitle: String,
        initial: Boolean,
        onChange: (Boolean) -> Unit
    ) {
        val outValue = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            if (outValue.resourceId != 0) {
                setBackgroundResource(outValue.resourceId)
            }
            isClickable = true
            isFocusable = true
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPaddingRelative(0, 0, dp(12), 0)
        }
        column.addView(TextView(this).apply {
            text = title
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(colorOf(R.color.text_primary))
            textSize = 14f
        })
        column.addView(TextView(this).apply {
            text = subtitle
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(colorOf(R.color.text_secondary))
            textSize = 11f
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        val switch = SwitchMaterial(this).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }

        row.setOnClickListener { switch.toggle() }
        row.addView(column)
        row.addView(switch)
        target.addView(row)
    }

    private var syncingAdminLockSize = false
    private var syncingAdminLockSecurity = false

    // -------------------------------------------------------- custom lock screen
    private fun renderCustomLockScreen() {
        customLockContainer.removeAllViews()
        addToggle(
            customLockContainer,
            getString(R.string.custom_lock_enable),
            getString(R.string.custom_lock_enable_desc),
            prefs.customLockScreenEnabled
        ) { enabled ->
            prefs.customLockScreenEnabled = enabled
            prefs.logPolicy(
                getString(if (enabled) R.string.log_custom_lock_enabled else R.string.log_custom_lock_disabled)
            )
            policy.applyPolicy()
            ScreenLockService.sync(this)
            renderCustomLockScreenStatus()
            renderPolicyLog()
        }

        adminLockSecurityGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingAdminLockSecurity || !isChecked) return@addOnButtonCheckedListener
            val nextMode = when (checkedId) {
                R.id.adminLockSecurityPin -> LockUnlockPolicy.MODE_PIN
                R.id.adminLockSecurityPassword -> LockUnlockPolicy.MODE_PASSWORD
                else -> LockUnlockPolicy.MODE_SWIPE
            }
            prefs.lockUnlockMode = nextMode
            prefs.logPolicy(getString(R.string.log_lock_security_changed))
            renderLockSecurityState()
            renderPolicyLog()
            if (LockUnlockPolicy.requiresCredential(nextMode) && !prefs.hasLockPasscode()) {
                changeLockPasscode(nextMode)
            }
        }

        adminLockPassButton.setOnClickListener {
            val mode = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode)
            if (LockUnlockPolicy.requiresCredential(mode)) {
                changeLockPasscode(mode)
            }
        }

        adminLockGlobalSizeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingAdminLockSize || !isChecked) return@addOnButtonCheckedListener
            val targetSize = when (checkedId) {
                R.id.adminLockSizeMedium -> com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.MEDIUM
                R.id.adminLockSizeLarge -> com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.LARGE
                else -> com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.SMALL
            }
            val updated = com.kiosk.launcher.data.LockScreenConfig.applyGlobalSize(
                prefs.lockWidgetSlots(),
                targetSize
            )
            prefs.setLockWidgetSlots(updated)
            renderCustomLockScreenSummary()
        }

        lockNoteInput.setText(prefs.lockScreenNote)
        renderCustomLockScreenStatus()
        renderCustomLockScreenSummary()
        renderLockSecurityState()
        updateQuickAppsButtonLabel()
    }

    private fun renderLockSecurityState() {
        val mode = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode)
        syncingAdminLockSecurity = true
        adminLockSecurityGroup.check(
            when (mode) {
                LockUnlockPolicy.MODE_PIN -> R.id.adminLockSecurityPin
                LockUnlockPolicy.MODE_PASSWORD -> R.id.adminLockSecurityPassword
                else -> R.id.adminLockSecuritySwipe
            }
        )
        syncingAdminLockSecurity = false

        val hasCustom = prefs.hasLockPasscode()
        adminLockPassStatus.setText(
            when (mode) {
                LockUnlockPolicy.MODE_PIN ->
                    if (hasCustom) R.string.lock_security_status_pin_custom
                    else R.string.lock_security_status_pin_default
                LockUnlockPolicy.MODE_PASSWORD ->
                    if (hasCustom) R.string.lock_security_status_password_custom
                    else R.string.lock_security_status_password_default
                else -> R.string.lock_security_status_swipe
            }
        )
        adminLockPassButton.visibility =
            if (LockUnlockPolicy.requiresCredential(mode)) View.VISIBLE else View.GONE
    }

    private fun changeLockPasscode(mode: String) {
        val isPin = LockUnlockPolicy.normalizeMode(mode) == LockUnlockPolicy.MODE_PIN
        PinGate.promptSetSecret(
            context = this,
            title = getString(
                if (isPin) R.string.lock_security_dialog_pin_title else R.string.lock_security_dialog_password_title
            ),
            fieldLabel = getString(
                if (isPin) R.string.lock_security_pin else R.string.lock_security_password
            ),
            hint = getString(
                if (isPin) R.string.lock_security_pin_hint else R.string.lock_security_password_hint
            ),
            helperText = getString(
                if (isPin) R.string.lock_security_pin_helper else R.string.lock_security_password_helper
            ),
            numericOnly = isPin,
            validationError = getString(
                if (isPin) R.string.lock_security_pin_error else R.string.lock_security_password_error
            ),
            resetLabel = if (prefs.hasLockPasscode()) getString(R.string.lock_security_reset_default) else null,
            onReset = {
                prefs.clearLockPasscode()
                renderLockSecurityState()
                renderPolicyLog()
                toast(getString(R.string.lock_security_reset_done))
            },
            onSave = { secret ->
                prefs.setLockPasscode(secret)
                prefs.logPolicy(getString(R.string.log_lock_security_changed))
                renderLockSecurityState()
                renderPolicyLog()
                toast(getString(R.string.lock_security_saved))
            }
        )
    }

    private fun renderCustomLockScreenSummary() {
        val slots = prefs.lockWidgetSlots()
        val enabledCount = slots.count { it.enabled }
        val uniform = com.kiosk.launcher.data.LockScreenConfig.uniformSizeOrNull(slots)
        syncingAdminLockSize = true
        when (uniform) {
            com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.SMALL ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeSmall)
            com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.MEDIUM ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeMedium)
            com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.LARGE ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeLarge)
            null -> adminLockGlobalSizeGroup.clearChecked()
        }
        syncingAdminLockSize = false

        val theme = com.kiosk.launcher.data.LockScreenConfig.LockTheme.fromId(prefs.lockTheme)
        val themeName = getString(LockScreenCustomizerSheet.themeLabelRes(theme))
        val sizeLabel = getString(
            when (uniform) {
                com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.SMALL -> R.string.lock_size_mode_small
                com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.MEDIUM -> R.string.lock_size_mode_medium
                com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize.LARGE -> R.string.lock_size_mode_large
                null -> R.string.lock_size_mode_mixed
            }
        )
        customLockSummary.text = getString(
            R.string.lock_admin_summary_fmt,
            themeName,
            enabledCount,
            slots.size,
            sizeLabel
        )
    }

    private fun renderCustomLockScreenStatus() {
        val statusRes = when {
            !prefs.customLockScreenEnabled -> R.string.custom_lock_status_off
            prefs.kioskEnabled == true && policy.isDefaultLauncher -> R.string.custom_lock_status_armed
            else -> R.string.custom_lock_status_needs_kiosk
        }
        customLockStatus.setText(statusRes)
        customLockStatus.setTextColor(
            colorOf(
                if (statusRes == R.string.custom_lock_status_armed) R.color.accent
                else R.color.text_secondary
            )
        )
    }

    private fun updateQuickAppsButtonLabel() {
        val count = if (loadedApps.isNotEmpty()) {
            val installedPkgs = loadedApps.map { it.packageName }.toSet()
            LockScreenShortcuts.resolve(prefs.lockScreenQuickApps(), installedPkgs).size
        } else {
            prefs.lockScreenQuickApps().size
        }
        lockQuickAppsButton.text = getString(R.string.lock_quick_apps_button, count)
    }

    private fun saveLockNote() {
        prefs.lockScreenNote = lockNoteInput.text?.toString().orEmpty()
        toast(getString(R.string.lock_note_saved))
    }

    private fun editQuickLaunchApps() {
        if (loadedApps.isEmpty()) {
            appRepo.launchableAsync { installed ->
                if (isFinishing || isDestroyed) return@launchableAsync
                loadedApps = installed
                showQuickLaunchPicker(installed)
            }
            return
        }
        showQuickLaunchPicker(loadedApps)
    }

    private fun showQuickLaunchPicker(installed: List<AppEntry>) {
        val candidates = installed.filter {
            prefs.allowAllApps || prefs.isAllowlistedAnywhere(it.packageName)
        }
        if (candidates.isEmpty()) {
            toast(getString(R.string.lock_quick_apps_empty))
            return
        }
        val selected = prefs.lockScreenQuickApps().toMutableList()
        val labels = candidates.map { it.label }.toTypedArray()
        val checked = candidates.map { selected.contains(it.packageName) }.toBooleanArray()

        MaterialAlertDialogBuilder(this)
            .setTitle(
                getString(R.string.lock_quick_apps_title, AppPasswordPolicy.MAX_QUICK_LAUNCH_APPS)
            )
            .setMultiChoiceItems(labels, checked) { dialog, which, isChecked ->
                val pkg = candidates[which].packageName
                if (isChecked) {
                    if (!selected.contains(pkg)) {
                        if (selected.size >= AppPasswordPolicy.MAX_QUICK_LAUNCH_APPS) {
                            checked[which] = false
                            (dialog as? AlertDialog)?.listView?.setItemChecked(which, false)
                            toast(
                                getString(
                                    R.string.lock_quick_apps_max_toast,
                                    AppPasswordPolicy.MAX_QUICK_LAUNCH_APPS
                                )
                            )
                            return@setMultiChoiceItems
                        }
                        selected.add(pkg)
                    }
                } else {
                    selected.remove(pkg)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.setLockScreenQuickApps(selected)
                updateQuickAppsButtonLabel()
                toast(
                    getString(
                        R.string.lock_quick_apps_saved_fmt,
                        prefs.lockScreenQuickApps().size
                    )
                )
            }
            .show()
    }

    // ------------------------------------------------------------------ allowlist
    private fun renderAppAccessPin() {
        appPinStatus.setText(
            if (prefs.hasAppAccessPin()) R.string.app_pin_status_custom else R.string.app_pin_status_default
        )
    }

    private fun renderSchedule() {
        syncingScheduleSwitch = true
        scheduleSwitch.isChecked = prefs.scheduleEnabled
        syncingScheduleSwitch = false

        val showDayScope = prefs.scheduleEnabled
        allowListDayGroup.visibility = if (showDayScope) View.VISIBLE else View.GONE
        allowListScopeHint.visibility = if (showDayScope) View.VISIBLE else View.GONE
        if (showDayScope) {
            allowListDayGroup.check(
                if (editingWeekendAllowlist) R.id.allowListWeekends else R.id.allowListWeekdays
            )
        }

        scheduleHint.text = when {
            !prefs.scheduleEnabled -> getString(R.string.schedule_hint_default)
            else -> when (val parsed = prefs.scheduleWindowsParsed()) {
                is ScheduleParse.Invalid ->
                    getString(R.string.schedule_invalid_fmt, parsed.lineNumber, parsed.line)
                is ScheduleParse.Parsed -> {
                    if (prefs.isWithinKioskHours()) getString(R.string.schedule_active_now)
                    else getString(R.string.schedule_paused_now)
                }
            }
        }
    }

    private fun saveSchedule() {
        val text = scheduleWindowsInput.text?.toString().orEmpty()
        when (val parsed = KioskSchedule.parse(text)) {
            is ScheduleParse.Invalid -> {
                val msg = getString(R.string.schedule_invalid_fmt, parsed.lineNumber, parsed.line)
                scheduleHint.text = msg
                toast(msg)
            }
            is ScheduleParse.Parsed -> {
                prefs.scheduleWindows = text
                prefs.logPolicy(getString(R.string.log_schedule_saved))
                ScheduleController.refresh(this)
                policy.applyPolicy()
                renderSchedule()
                renderCustomLockScreenStatus()
                renderPolicyLog()
                toast(getString(R.string.schedule_saved))
            }
        }
    }

    private fun renderAllowList() {
        val request = ++allowListRequest
        appsContainer.removeAllViews()
        allowAllSwitch.isChecked = prefs.allowAllApps

        appRepo.launchableAsync { installed ->
            if (request != allowListRequest || isFinishing || isDestroyed) return@launchableAsync
            loadedApps = installed
            updateQuickAppsButtonLabel()
            renderAllowListRows(installed)
        }
    }

    private fun isRowAllowed(packageName: String): Boolean = when {
        prefs.allowAllApps -> true
        prefs.scheduleEnabled -> prefs.isDayAllowed(packageName, editingWeekendAllowlist)
        else -> prefs.allowedPackages().contains(packageName)
    }

    private fun updateAppsSummaryHint(installed: List<AppEntry>) {
        val allowed = installed.filter { isRowAllowed(it.packageName) }
        val countText = if (prefs.allowAllApps) {
            getString(R.string.apps_count_all_fmt, allowed.size)
        } else {
            getString(R.string.apps_count_allowed_fmt, allowed.size, installed.size)
        }
        appsSummaryHint.text = if (prefs.kioskMode == KioskPreferences.MODE_SINGLE) {
            val first = allowed.firstOrNull()
            val singleHint = if (first != null) {
                getString(R.string.apps_single_mode_note, first.label)
            } else {
                getString(R.string.apps_single_mode_none)
            }
            "$countText · $singleHint"
        } else {
            countText
        }
    }

    private fun renderAllowListRows(installed: List<AppEntry>) {
        appsContainer.removeAllViews()
        updateAppsSummaryHint(installed)

        if (installed.isEmpty()) {
            appsContainer.addView(TextView(this).apply {
                setText(R.string.no_launchable_apps_short)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setTextColor(colorOf(R.color.text_secondary))
                textSize = 13f
                setPadding(0, dp(8), 0, dp(8))
            })
            return
        }

        val query = appSearchQuery.lowercase(Locale.getDefault())
        val filtered = if (query.isEmpty()) {
            installed
        } else {
            installed.filter {
                it.label.lowercase(Locale.getDefault()).contains(query) ||
                    it.packageName.lowercase(Locale.getDefault()).contains(query)
            }
        }

        if (filtered.isEmpty()) {
            appsContainer.addView(TextView(this).apply {
                setText(R.string.apps_filter_empty)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setTextColor(colorOf(R.color.text_secondary))
                textSize = 13f
                setPadding(0, dp(8), 0, dp(8))
            })
            return
        }

        filtered.forEach { entry ->
            val row = layoutInflater.inflate(R.layout.item_admin_app_toggle, appsContainer, false)
            row.findViewById<ImageView>(R.id.toggleIcon).setImageDrawable(entry.icon)
            row.findViewById<TextView>(R.id.toggleLabel).text = entry.label

            val allowedForRow = isRowAllowed(entry.packageName)
            val passwordCheck = row.findViewById<MaterialCheckBox>(R.id.requirePasswordCheck)
            passwordCheck.setOnCheckedChangeListener(null)
            passwordCheck.isChecked = prefs.isAppPasswordRequired(entry.packageName)
            val passwordEnabled = prefs.allowAllApps || prefs.isAllowlistedAnywhere(entry.packageName)
            passwordCheck.isEnabled = passwordEnabled
            passwordCheck.alpha = if (passwordEnabled) 1f else 0.45f
            passwordCheck.setOnCheckedChangeListener { _, checked ->
                prefs.setAppPasswordRequired(entry.packageName, checked)
            }

            val switch = row.findViewById<SwitchMaterial>(R.id.toggleSwitch)
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = allowedForRow
            switch.isEnabled = !prefs.allowAllApps
            switch.alpha = if (prefs.allowAllApps) 0.5f else 1f
            switch.setOnCheckedChangeListener { _, checked ->
                if (prefs.scheduleEnabled) {
                    prefs.setDayAllowed(entry.packageName, checked, editingWeekendAllowlist)
                } else {
                    prefs.setAppAllowed(entry.packageName, checked)
                }
                val nextPasswordEnabled =
                    prefs.allowAllApps || prefs.isAllowlistedAnywhere(entry.packageName)
                passwordCheck.isEnabled = nextPasswordEnabled
                passwordCheck.alpha = if (nextPasswordEnabled) 1f else 0.45f
                updateAppsSummaryHint(installed)
                policy.applyPolicy()
            }

            row.setOnClickListener {
                if (switch.isEnabled) switch.toggle()
            }

            appsContainer.addView(row)
        }
    }

    // -------------------------------------------------------------------- browser
    private fun saveBrowserFilters() {
        val domains = (domainsInput.text?.toString() ?: "")
            .split('\n', ',', ' ')
            .map { raw ->
                raw.trim().lowercase()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .removePrefix("www.")
                    .trimEnd('/')
            }
            .filter { it.isNotEmpty() }
            .toSet()

        val keywords = (blockedKeywordsInput.text?.toString() ?: "")
            .split('\n', ',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        prefs.setDomains(domains)
        prefs.setBlockedKeywords(keywords)
        prefs.logPolicy(getString(R.string.log_browser_allowlist_fmt, domains.size, keywords.size))
        toast(getString(R.string.domains_saved_fmt, domains.size, keywords.size))
        renderPolicyLog()
    }

    // ------------------------------------------------------------------------ PIN
    private fun changePin() {
        PinGate.promptSetSecret(
            context = this,
            title = getString(R.string.change_passcode_title),
            fieldLabel = getString(R.string.pin_label_passcode),
            hint = getString(R.string.new_passcode_hint),
            helperText = getString(R.string.passcode_create_helper),
            numericOnly = false,
            validationError = getString(R.string.passcode_length_error),
            onSave = { pin ->
                prefs.setPin(pin)
                prefs.logPolicy(getString(R.string.log_passcode_changed))
                toast(getString(R.string.passcode_updated))
                renderPolicyLog()
            }
        )
    }

    private fun changeAppAccessPin() {
        PinGate.promptSetSecret(
            context = this,
            title = getString(R.string.app_pin_change_title),
            fieldLabel = getString(R.string.app_pin_label),
            hint = getString(R.string.new_passcode_hint),
            helperText = getString(R.string.app_pin_create_helper),
            numericOnly = false,
            validationError = getString(R.string.passcode_length_error),
            resetLabel = if (prefs.hasAppAccessPin()) getString(R.string.app_pin_reset_default) else null,
            onReset = {
                prefs.clearAppAccessPin()
                prefs.logPolicy(getString(R.string.log_app_pin_reset))
                toast(getString(R.string.app_pin_reset_done))
                renderAppAccessPin()
                renderPolicyLog()
            },
            onSave = { pin ->
                prefs.setAppAccessPin(pin)
                prefs.logPolicy(getString(R.string.log_app_pin_changed))
                toast(getString(R.string.app_pin_updated))
                renderAppAccessPin()
                renderPolicyLog()
            }
        )
    }

    // ----------------------------------------------------------------- policy log
    private fun renderPolicyLog() {
        val events = prefs.policyEvents().take(6)
        policyLog.text = if (events.isEmpty()) {
            getString(R.string.no_policy_events)
        } else {
            events.joinToString("\n") { "${timeFormat.format(Date(it.time))}  ${it.label}" }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_UPDATE_VERSION = "update_version_code"
        private const val STATE_SECTION = "admin_section_id"
        private const val STATE_SHOW_HIDDEN = "admin_show_hidden"
        private const val TAG_HIDDEN_BANNER = "hidden_section_banner"
    }
}
