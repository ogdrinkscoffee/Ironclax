package com.kiosk.launcher.ui

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.VpnService
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppPasswordPolicy
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.admin.CooldownEngine
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.InAppBrowserPolicy
import com.kiosk.launcher.admin.KioskAppDataResetter
import com.kiosk.launcher.admin.KioskConfigBackup
import com.kiosk.launcher.admin.KioskDeviceAdminReceiver
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.admin.LockUnlockPolicy
import com.kiosk.launcher.admin.PowerModeManager
import com.kiosk.launcher.admin.ReleaseFrictionPolicy
import com.kiosk.launcher.service.KioskDnsVpnService
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskFolder
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockClockStyle
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetType
import com.kiosk.launcher.data.LockScreenShortcuts
import com.kiosk.launcher.schedule.KioskSchedule
import com.kiosk.launcher.schedule.ScheduleController
import com.kiosk.launcher.schedule.ScheduleParse
import com.kiosk.launcher.service.KioskGuardAccessibilityService
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.sync.CloudSyncManager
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
    private lateinit var adminBottomNav: View

    private data class AdminNavTab(
        val tab: View,
        val icon: ImageView,
        val label: TextView,
        val section: View,
        val entranceCards: List<View>
    )

    private lateinit var navTabs: List<AdminNavTab>
    private var activeSectionIndex: Int = INDEX_SECURITY

    // Section cards
    private lateinit var cardOwner: View
    private lateinit var cardCloudSync: View
    private lateinit var cardBackupRestore: View
    private lateinit var cardResetData: View
    private lateinit var cardDigitalDetox: View
    private lateinit var cardSecurity: View
    private lateinit var cardAdminWindow: View
    private lateinit var cardGuardPermissions: View
    private lateinit var cardHomeLayout: View
    private lateinit var cardUpdate: View
    private lateinit var cardMode: View
    private lateinit var cardBrowser: View
    private lateinit var cardCustomLockScreen: View
    private lateinit var cardDisplay: View
    private lateinit var cardNetworkSystem: View
    private lateinit var cardAllowlist: View
    private lateinit var cardSchedule: View
    private lateinit var cardStrongRestrictions: View
    private lateinit var cardLocks: View

    // Digital Detox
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

    // Temporary Admin Window
    private lateinit var adminWindowStatus: TextView
    private lateinit var adminWindowMinusButton: MaterialButton
    private lateinit var adminWindowDurationText: TextView
    private lateinit var adminWindowPlusButton: MaterialButton
    private lateinit var openSystemSettingsButton: MaterialButton
    private lateinit var relockSystemAccessButton: MaterialButton

    // Permissions & Folders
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

    // Restrictions, Display & Network/System
    private lateinit var strongRestrictionsContainer: LinearLayout
    private lateinit var locksContainer: LinearLayout
    private lateinit var displayTogglesContainer: LinearLayout
    private lateinit var globalThemeContainer: LinearLayout
    private lateinit var globalAccentContainer: LinearLayout
    private lateinit var timeoutGroup: MaterialButtonToggleGroup
    private lateinit var openDisplaySettingsButton: MaterialButton
    private lateinit var networkSystemTogglesContainer: LinearLayout
    private lateinit var dnsFilterSwitch: SwitchMaterial
    private lateinit var dnsModeGroup: MaterialButtonToggleGroup
    private lateinit var dnsStatusText: TextView
    private lateinit var dnsHostInputLayout: TextInputLayout
    private lateinit var dnsHostInput: TextInputEditText
    private lateinit var dnsApplyButton: MaterialButton

    // Browser
    private lateinit var browserTogglesContainer: LinearLayout
    private lateinit var domainsInput: TextInputEditText
    private lateinit var blockedKeywordsInput: TextInputEditText

    // Custom Lock Screen + Inline Clock Selector
    private lateinit var customLockContainer: LinearLayout
    private lateinit var customLockStatus: TextView
    private lateinit var customLockSummary: TextView
    private lateinit var adminLockClockPreviewCard: LinearLayout
    private lateinit var adminLockClockPreviewBadge: TextView
    private lateinit var adminLockClockPreviewTime: TextView
    private lateinit var adminLockClockPreviewStacked: View
    private lateinit var adminLockClockPreviewHours: TextView
    private lateinit var adminLockClockPreviewMinutes: TextView
    private lateinit var adminLockClockPreviewDate: TextView
    private lateinit var inlineClockButtons: Map<LockClockStyle, MaterialButton>
    private lateinit var adminLockSecurityGroup: MaterialButtonToggleGroup
    private lateinit var adminLockPassStatus: TextView
    private lateinit var adminLockPassButton: MaterialButton
    private lateinit var adminLockGlobalSizeGroup: MaterialButtonToggleGroup
    private lateinit var lockCustomizeSheetButton: MaterialButton
    private lateinit var lockNoteInput: TextInputEditText
    private lateinit var lockQuickAppsButton: MaterialButton

    // Allowlist & Schedule
    private lateinit var appPinStatus: TextView
    private lateinit var appsSearchInput: TextInputEditText
    private lateinit var appsSummaryHint: TextView
    private lateinit var appsContainer: LinearLayout
    private lateinit var allowAllSwitch: SwitchMaterial
    private lateinit var holdToRemoveSwitch: SwitchMaterial
    private lateinit var allowListDayGroup: MaterialButtonToggleGroup
    private lateinit var allowListScopeHint: TextView
    private lateinit var scheduleSwitch: SwitchMaterial
    private lateinit var scheduleWindowsInput: TextInputEditText
    private lateinit var scheduleHint: TextView

    // Mode, Security & Owner
    private lateinit var masterKioskSwitch: SwitchMaterial
    private lateinit var masterKioskStatus: TextView
    private lateinit var releaseFrictionResetBanner: View
    private lateinit var releaseFrictionResetDismissButton: MaterialButton
    private lateinit var releaseModeStatusText: TextView
    private lateinit var modeGroup: MaterialButtonToggleGroup
    private lateinit var modeHint: TextView
    private lateinit var clearPanicButton: View
    private lateinit var pendingCooldownBanner: View
    private lateinit var pendingCooldownText: TextView
    private lateinit var pendingCooldownCancelButton: MaterialButton
    private lateinit var releaseModeGroup: MaterialButtonToggleGroup
    private lateinit var releaseModeDetail: TextView
    private lateinit var coolOffDelayLabel: TextView
    private lateinit var coolOffDelayGroup: MaterialButtonToggleGroup
    private lateinit var partnerCoSignButton: MaterialButton
    private lateinit var trustedWifiLayout: View
    private lateinit var trustedWifiInput: TextInputEditText
    private lateinit var trustedWifiSaveButton: MaterialButton
        private lateinit var openSetupChecklistButton: MaterialButton
    private lateinit var securityOwnerStatusTitle: TextView
    private lateinit var securityOwnerStatusDetail: TextView
    private lateinit var securitySetupOwnerButton: MaterialButton
    private lateinit var securityUnlockSettingsButton: MaterialButton
    private lateinit var securityOwnerActionButton: MaterialButton
    private lateinit var defaultLauncherSwitch: SwitchMaterial
    private lateinit var ownerStatusTitle: TextView
    private lateinit var ownerStatusDetail: TextView
    private lateinit var ownerPendingCooldownBanner: View
    private lateinit var ownerPendingCooldownText: TextView
    private lateinit var ownerPendingCooldownCancelButton: MaterialButton
    private lateinit var activateAdminButton: MaterialButton
    private lateinit var releaseOwnerButton: MaterialButton
    private lateinit var cloudSyncStatusTitle: TextView
    private lateinit var cloudSyncStatusDetail: TextView
    private lateinit var cloudGoogleSignInButton: MaterialButton
    private lateinit var cloudEmailSignInButton: MaterialButton
    private lateinit var cloudSignedInActionsRow: View
    private lateinit var cloudSyncNowButton: MaterialButton
    private lateinit var cloudSignOutButton: MaterialButton
    private lateinit var backupExportButton: MaterialButton
    private lateinit var backupImportButton: MaterialButton
    private lateinit var resetAppDataButton: MaterialButton
    private lateinit var privacyTermsButton: MaterialButton

    // In-App Updates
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
    private var updateCheckInFlight = false
    private var shownUpdateDialogVersionCode = 0

    /** Guards listeners while syncing UI widgets with stored state. */
    private var syncingLauncherSwitch = false
    private var syncingMasterKioskSwitch = false
    private var syncingHoldToRemoveSwitch = false
    private var syncingScheduleSwitch = false
    private var syncingDetoxUi = false
    private var syncingDisplayTimeout = false
    private var syncingDnsUi = false
    private var syncingAdminLockSize = false
    private var syncingAdminLockSecurity = false
    private var syncingReleaseModeUi = false

    /** The system Home picker is open and its answer is not in yet. */
    private var pendingHomeRequest = false

    /** Bumped per scan so a slow, stale result can't repaint the list. */
    private var allowListRequest = 0
    private var loadedApps: List<AppEntry> = emptyList()
    private var appSearchQuery: String = ""
    private var editingWeekendAllowlist = false

    private val homeRoleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            reconcileDefaultLauncherResult()
        }

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                prefs.vpnDnsEnabled = true
                runCatching { startService(Intent(this, KioskDnsVpnService::class.java)) }
                applyLocks()
                toast(getString(R.string.dns_saved_toast))
            } else {
                prefs.vpnDnsEnabled = false
            }
            renderNetworkSystem()
        }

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

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        if (prefs.isKioskActiveNow() && prefs.isDigitalDetoxActive()) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            toast(getString(R.string.detox_admin_locked_toast_fmt, remaining))
            finish()
            return
        }
        setContentView(R.layout.activity_admin_settings)

        policy = DevicePolicyHelper(this)
        releaseStalePinningIfNeeded()
        appRepo = InstalledAppsRepository(this)
        updates = UpdateManager(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.actionOpenSystemSettings -> {
                    openSystemSettings(Intent(Settings.ACTION_SETTINGS), fallbackIntent = null)
                    true
                }
                else -> false
            }
        }

        adminScroll = findViewById(R.id.adminScroll)
        adminContent = findViewById(R.id.adminContent)
        adminBottomNav = findViewById(R.id.adminBottomNav)
        applyEdgeToEdge(toolbar, adminBottomNav)
        applyResponsiveWidth()

        val sectionSecurity = findViewById<View>(R.id.sectionSecurity)
        val sectionApps = findViewById<View>(R.id.sectionApps)
        val sectionDisplay = findViewById<View>(R.id.sectionDisplay)
        val sectionNetwork = findViewById<View>(R.id.sectionNetwork)
        val sectionSystem = findViewById<View>(R.id.sectionSystem)

        cardOwner = findViewById(R.id.cardOwner)
        cardCloudSync = findViewById(R.id.cardCloudSync)
        cardBackupRestore = findViewById(R.id.cardBackupRestore)
        cardResetData = findViewById(R.id.cardResetData)
        cardDigitalDetox = findViewById(R.id.cardDigitalDetox)
        cardSecurity = findViewById(R.id.cardSecurity)
        cardAdminWindow = findViewById(R.id.cardAdminWindow)
        cardGuardPermissions = findViewById(R.id.cardGuardPermissions)
        cardHomeLayout = findViewById(R.id.cardHomeLayout)
        cardUpdate = findViewById(R.id.cardUpdate)
        cardMode = findViewById(R.id.cardMode)
        cardBrowser = findViewById(R.id.cardBrowser)
        cardCustomLockScreen = findViewById(R.id.cardCustomLockScreen)
        cardDisplay = findViewById(R.id.cardDisplay)
        cardNetworkSystem = findViewById(R.id.cardNetworkSystem)
        cardAllowlist = findViewById(R.id.cardAllowlist)
        cardSchedule = findViewById(R.id.cardSchedule)
        cardStrongRestrictions = findViewById(R.id.cardStrongRestrictions)
        cardLocks = findViewById(R.id.cardLocks)

        navTabs = listOf(
            AdminNavTab(
                tab = findViewById(R.id.navTabSecurity),
                icon = findViewById(R.id.navIconSecurity),
                label = findViewById(R.id.navLabelSecurity),
                section = sectionSecurity,
                entranceCards = listOf(cardSecurity, cardStrongRestrictions, cardLocks, cardDigitalDetox)
            ),
            AdminNavTab(
                tab = findViewById(R.id.navTabApps),
                icon = findViewById(R.id.navIconApps),
                label = findViewById(R.id.navLabelApps),
                section = sectionApps,
                entranceCards = listOf(cardMode, cardAllowlist, cardSchedule, cardHomeLayout)
            ),
            AdminNavTab(
                tab = findViewById(R.id.navTabDisplay),
                icon = findViewById(R.id.navIconDisplay),
                label = findViewById(R.id.navLabelDisplay),
                section = sectionDisplay,
                entranceCards = listOf(cardCustomLockScreen, cardDisplay)
            ),
            AdminNavTab(
                tab = findViewById(R.id.navTabNetwork),
                icon = findViewById(R.id.navIconNetwork),
                label = findViewById(R.id.navLabelNetwork),
                section = sectionNetwork,
                entranceCards = listOf(cardNetworkSystem, cardBrowser)
            ),
            AdminNavTab(
                tab = findViewById(R.id.navTabSystem),
                icon = findViewById(R.id.navIconSystem),
                label = findViewById(R.id.navLabelSystem),
                section = sectionSystem,
                entranceCards = listOf(cardOwner, cardCloudSync, cardBackupRestore, cardResetData, cardGuardPermissions, cardAdminWindow, cardUpdate)
            )
        )
        activeSectionIndex = (savedInstanceState?.getInt(STATE_ACTIVE_SECTION, INDEX_SECURITY) ?: INDEX_SECURITY)
            .coerceIn(0, navTabs.lastIndex)
        setupBottomNavigation(animateInitial = savedInstanceState == null)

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
        displayTogglesContainer = findViewById(R.id.displayTogglesContainer)
        globalThemeContainer = findViewById(R.id.globalThemeContainer)
        globalAccentContainer = findViewById(R.id.globalAccentContainer)
        timeoutGroup = findViewById(R.id.timeoutGroup)
        openDisplaySettingsButton = findViewById(R.id.openDisplaySettingsButton)

        networkSystemTogglesContainer = findViewById(R.id.networkSystemTogglesContainer)
        dnsFilterSwitch = findViewById(R.id.dnsFilterSwitch)
        dnsModeGroup = findViewById(R.id.dnsModeGroup)
        dnsStatusText = findViewById(R.id.dnsStatusText)
        dnsHostInputLayout = findViewById(R.id.dnsHostInputLayout)
        dnsHostInput = findViewById(R.id.dnsHostInput)
        dnsApplyButton = findViewById(R.id.dnsApplyButton)

        browserTogglesContainer = findViewById(R.id.browserTogglesContainer)
        customLockContainer = findViewById(R.id.customLockContainer)
        customLockStatus = findViewById(R.id.customLockStatus)
        customLockSummary = findViewById(R.id.customLockSummary)
        adminLockClockPreviewCard = findViewById(R.id.adminLockClockPreviewCard)
        adminLockClockPreviewBadge = findViewById(R.id.adminLockClockPreviewBadge)
        adminLockClockPreviewTime = findViewById(R.id.adminLockClockPreviewTime)
        adminLockClockPreviewStacked = findViewById(R.id.adminLockClockPreviewStacked)
        adminLockClockPreviewHours = findViewById(R.id.adminLockClockPreviewHours)
        adminLockClockPreviewMinutes = findViewById(R.id.adminLockClockPreviewMinutes)
        adminLockClockPreviewDate = findViewById(R.id.adminLockClockPreviewDate)
        inlineClockButtons = linkedMapOf(
            LockClockStyle.EDITORIAL to findViewById(R.id.adminLockClockEditorial),
            LockClockStyle.GEOMETRIC to findViewById(R.id.adminLockClockGeometric),
            LockClockStyle.BOLD to findViewById(R.id.adminLockClockBold),
            LockClockStyle.STACKED to findViewById(R.id.adminLockClockStacked),
            LockClockStyle.RETRO to findViewById(R.id.adminLockClockRetro),
            LockClockStyle.SERIF to findViewById(R.id.adminLockClockSerif),
            LockClockStyle.TECH_MONO to findViewById(R.id.adminLockClockTechMono),
            LockClockStyle.COMPACT to findViewById(R.id.adminLockClockCompact)
        )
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
        holdToRemoveSwitch = findViewById(R.id.holdToRemoveSwitch)
        allowListDayGroup = findViewById(R.id.allowListDayGroup)
        allowListScopeHint = findViewById(R.id.allowListScopeHint)
        scheduleSwitch = findViewById(R.id.scheduleSwitch)
        scheduleWindowsInput = findViewById(R.id.scheduleWindowsInput)
        scheduleHint = findViewById(R.id.scheduleHint)
        modeGroup = findViewById(R.id.modeGroup)
        domainsInput = findViewById(R.id.domainsInput)
        blockedKeywordsInput = findViewById(R.id.blockedKeywordsInput)
        clearPanicButton = findViewById(R.id.clearPanicButton)
        pendingCooldownBanner = findViewById(R.id.pendingCooldownBanner)
        pendingCooldownText = findViewById(R.id.pendingCooldownText)
        pendingCooldownCancelButton = findViewById(R.id.pendingCooldownCancelButton)
        masterKioskSwitch = findViewById(R.id.masterKioskSwitch)
        masterKioskStatus = findViewById(R.id.masterKioskStatus)
        releaseFrictionResetBanner = findViewById(R.id.releaseFrictionResetBanner)
        releaseFrictionResetDismissButton = findViewById(R.id.releaseFrictionResetDismissButton)
        releaseModeStatusText = findViewById(R.id.releaseModeStatusText)
        releaseModeGroup = findViewById(R.id.releaseModeGroup)
        releaseModeDetail = findViewById(R.id.releaseModeDetail)
        coolOffDelayLabel = findViewById(R.id.coolOffDelayLabel)
        coolOffDelayGroup = findViewById(R.id.coolOffDelayGroup)
        partnerCoSignButton = findViewById(R.id.partnerCoSignButton)
        trustedWifiLayout = findViewById(R.id.trustedWifiLayout)
        trustedWifiInput = findViewById(R.id.trustedWifiInput)
        trustedWifiSaveButton = findViewById(R.id.trustedWifiSaveButton)
        openSetupChecklistButton = findViewById(R.id.openSetupChecklistButton)
        securityOwnerStatusTitle = findViewById(R.id.securityOwnerStatusTitle)
        securityOwnerStatusDetail = findViewById(R.id.securityOwnerStatusDetail)
        securitySetupOwnerButton = findViewById(R.id.securitySetupOwnerButton)
        securityUnlockSettingsButton = findViewById(R.id.securityUnlockSettingsButton)
        securityOwnerActionButton = findViewById(R.id.securityOwnerActionButton)
        modeHint = findViewById(R.id.modeHint)
        defaultLauncherSwitch = findViewById(R.id.defaultLauncherSwitch)
        ownerStatusTitle = findViewById(R.id.ownerStatusTitle)
        ownerStatusDetail = findViewById(R.id.ownerStatusDetail)
        ownerPendingCooldownBanner = findViewById(R.id.ownerPendingCooldownBanner)
        ownerPendingCooldownText = findViewById(R.id.ownerPendingCooldownText)
        ownerPendingCooldownCancelButton = findViewById(R.id.ownerPendingCooldownCancelButton)
        activateAdminButton = findViewById(R.id.activateAdminButton)
        releaseOwnerButton = findViewById(R.id.releaseOwnerButton)
        securitySetupOwnerButton.setOnClickListener { openDeviceOwnerSetupSheet() }
        securityUnlockSettingsButton.setOnClickListener {
            openSystemSettings(Intent(Settings.ACTION_SETTINGS), fallbackIntent = null)
        }
        securityOwnerActionButton.setOnClickListener { handleOwnerActionClick() }
        releaseOwnerButton.setOnClickListener { handleOwnerActionClick() }
        setupReleaseFrictionUi()

        cloudSyncStatusTitle = findViewById(R.id.cloudSyncStatusTitle)
        cloudSyncStatusDetail = findViewById(R.id.cloudSyncStatusDetail)
        cloudGoogleSignInButton = findViewById(R.id.cloudGoogleSignInButton)
        cloudEmailSignInButton = findViewById(R.id.cloudEmailSignInButton)
        cloudSignedInActionsRow = findViewById(R.id.cloudSignedInActionsRow)
        cloudSyncNowButton = findViewById(R.id.cloudSyncNowButton)
        cloudSignOutButton = findViewById(R.id.cloudSignOutButton)
        setupCloudSyncUi()

        backupExportButton = findViewById(R.id.backupExportButton)
        backupImportButton = findViewById(R.id.backupImportButton)
        resetAppDataButton = findViewById(R.id.resetAppDataButton)
        privacyTermsButton = findViewById(R.id.privacyTermsButton)
        setupBackupRestoreUi()
        resetAppDataButton.setOnClickListener { confirmResetAllData() }
        privacyTermsButton.setOnClickListener {
            it.hapticLightTap()
            showPrivacyPolicyDialog()
        }

        setupAdminWindowUi()
        setupGuardPermissionsUi()
        setupHomeLayoutUi()
        setupDigitalDetoxUi()
        setupDisplayUi()
        setupNetworkSystemUi()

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
        findViewById<View>(R.id.holdToRemoveRow).setOnClickListener { holdToRemoveSwitch.toggle() }
        findViewById<View>(R.id.scheduleSwitchRow).setOnClickListener { scheduleSwitch.toggle() }

        findViewById<View>(R.id.changePinButton).setOnClickListener { changePin() }
        findViewById<View>(R.id.appPinButton).setOnClickListener { changeAppAccessPin() }
        findViewById<View>(R.id.lockNoteSave).setOnClickListener { saveLockNote() }
        lockQuickAppsButton.setOnClickListener { editQuickLaunchApps() }
        lockCustomizeSheetButton.setOnClickListener {
            LockScreenCustomizerSheet(
                context = this,
                prefs = prefs,
                onChanged = {
                    applyGlobalAppearanceImmediate()
                }
            ).show()
        }
        findViewById<View>(R.id.lockPreviewButton).setOnClickListener {
            KioskLockScreenActivity.launch(this, preview = true)
        }
        findViewById<View>(R.id.copyCommandButton).setOnClickListener { openDeviceOwnerSetupSheet() }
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

        editingWeekendAllowlist = KioskSchedule.isWeekend(System.currentTimeMillis())

        renderAllSections()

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

        holdToRemoveSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingHoldToRemoveSwitch) return@setOnCheckedChangeListener
            prefs.holdToRemoveApps = checked
            prefs.logPolicy(
                getString(
                    if (checked) R.string.log_hold_remove_enabled else R.string.log_hold_remove_disabled
                )
            )
            renderPolicyLog()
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
        outState.putInt(STATE_ACTIVE_SECTION, activeSectionIndex)
    }

    private fun renderAllSections() {
        domainsInput.setText(prefs.domains().sorted().joinToString("\n"))
        blockedKeywordsInput.setText(prefs.blockedKeywords().sorted().joinToString("\n"))
        scheduleWindowsInput.setText(prefs.scheduleWindows)

        renderOwner()
        renderCloudSync()
        renderDigitalDetox()
        renderDefaultLauncher()
        renderRecoveryState()
        renderReleaseFriction()
        renderAdminWindow()
        renderUpdate()
        renderMode()
        renderBrowserToggles()
        renderStrongRestrictions()
        renderLocks()
        renderDisplay()
        renderNetworkSystem()
        renderCustomLockScreen()
        renderAppAccessPin()
        renderSchedule()
        renderAllowList()
        renderPolicyLog()
        renderHomeLayoutSection()
        AppearanceController.applyGlobalTheme(this, prefs)
    }

    override fun onResume() {
        super.onResume()
        releaseStalePinningIfNeeded()
        syncSystemBarAppearance(prefs)
        AppearanceController.applyGlobalTheme(this, prefs)
        selectSection(activeSectionIndex, animate = false)
        renderGlobalThemeAndAccentSelectors()
        if (prefs.isKioskActiveNow() && prefs.isDigitalDetoxActive()) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            toast(getString(R.string.detox_admin_locked_toast_fmt, remaining))
            finish()
            return
        }
        if (pendingHomeRequest) {
            reconcileDefaultLauncherResult()
            updateGuardPermissionsStatus()
        } else {
            policy.applyPolicy()
            ScreenLockService.sync(this)
            renderOwner()
            renderCloudSync()
            renderDigitalDetox()
            renderDefaultLauncher()
            renderCustomLockScreenStatus()
            renderCustomLockScreenSummary()
            renderInlineClockSelector()
            renderLockSecurityState()
            renderDisplayTimeoutState()
            renderDnsState()
            renderRecoveryState()
            renderReleaseFriction()
            renderAdminWindow()
            scheduleAdminWindowTick()
            updateGuardPermissionsStatus()
            renderPolicyLog()
        }
        // Jumped here from the launcher's update banner: switch to System tab and scroll to cardUpdate.
        if (intent?.getIntExtra(EXTRA_UPDATE_VERSION, 0)?.let { it > 0 } == true) {
            intent?.removeExtra(EXTRA_UPDATE_VERSION)
            selectSection(INDEX_SYSTEM, animate = false)
            adminScroll.post {
                val offsetTop = (cardUpdate.top - dp(10)).coerceAtLeast(0)
                adminScroll.smoothScrollTo(0, offsetTop)
            }
            if (availableUpdate == null) checkForUpdates(manual = true)
        } else {
            // Silently check for updates on every Admin open, bypassing the launcher 24h cooldown.
            checkForUpdates(manual = false)
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(adminWindowTick)
        CloudSyncManager.syncIfSignedInBackground(this, "admin_pause")
    }

    private fun applyResponsiveWidth() {
        applyResponsiveMaxWidth(findViewById(R.id.adminContent), R.dimen.si_max_content_width)
        applyResponsiveMaxWidth(findViewById(R.id.adminBottomNavRow), R.dimen.si_max_content_width)
    }

    // --------------------------------------------------- 5-section bottom navigation
    private fun setupBottomNavigation(animateInitial: Boolean) {
        navTabs.forEachIndexed { index, navTab ->
            navTab.tab.enable3DPressPhysics(0.95f, 0f)
            navTab.tab.setOnClickListener {
                if (activeSectionIndex != index) {
                    selectSection(index, animate = true)
                } else {
                    adminScroll.smoothScrollTo(0, 0)
                }
            }
        }
        selectSection(activeSectionIndex, animate = animateInitial)
    }

    private fun selectSection(index: Int, animate: Boolean) {
        val targetIndex = index.coerceIn(0, navTabs.lastIndex)
        activeSectionIndex = targetIndex
        val palette = AppearanceController.palette(this, prefs)
        val activeColor = palette.uiAccent
        val inactiveColor = palette.secondaryText
        val selectedPillStroke = AppThemePalette.withAlpha(palette.uiAccent, 0x38)

        navTabs.forEachIndexed { i, navTab ->
            val selected = i == targetIndex
            navTab.section.visibility = if (selected) View.VISIBLE else View.GONE
            navTab.tab.isSelected = selected
            navTab.tab.background = if (selected) {
                GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(palette.accentSoft)
                    setStroke(dp(1), selectedPillStroke)
                }
            } else {
                null
            }
            navTab.icon.imageTintList = ColorStateList.valueOf(if (selected) activeColor else inactiveColor)
            navTab.label.setTextColor(if (selected) activeColor else inactiveColor)
            navTab.label.typeface = if (selected) UiTypography.DISPLAY else UiTypography.BODY
        }

        adminScroll.scrollTo(0, 0)
        val activeCards = navTabs[targetIndex].entranceCards
        if (animate) {
            animateEntrance3D(activeCards, baseDelayMs = 20L)
        } else {
            activeCards.forEach { card ->
                card.animate().cancel()
                card.alpha = 1f
                card.translationY = 0f
                card.scaleX = 1f
                card.scaleY = 1f
            }
        }
    }

    // --------------------------------------------------- display & brightness
    private fun setupDisplayUi() {
        timeoutGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingDisplayTimeout || !isChecked) return@addOnButtonCheckedListener
            val timeoutMs = when (checkedId) {
                R.id.timeout30s -> 30_000L
                R.id.timeout1m -> 60_000L
                R.id.timeout2m -> 120_000L
                R.id.timeout5m -> 300_000L
                R.id.timeout10m -> 600_000L
                else -> 60_000L
            }
            prefs.screenTimeoutMs = timeoutMs
            val label = timeoutLabel(timeoutMs)
            prefs.logPolicy(getString(R.string.log_display_timeout_fmt, label))
            applyLocks()
            toast(getString(R.string.display_timeout_saved_fmt, label))
        }

        openDisplaySettingsButton.setOnClickListener {
            openSystemSettings(
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                fallbackIntent = Intent(Settings.ACTION_SETTINGS)
            )
        }
    }

    private fun renderDisplay() {
        displayTogglesContainer.removeAllViews()
        val systemIsNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val isDark = AppearancePolicy.isEffectiveDark(prefs.themeMode, systemIsNight)
        addToggle(
            displayTogglesContainer,
            getString(R.string.display_light_mode_title),
            getString(R.string.display_light_mode_desc),
            !isDark
        ) { enableLight ->
            val nextTheme = if (enableLight) AppearancePolicy.THEME_LIGHT else AppearancePolicy.THEME_DARK
            prefs.themeMode = nextTheme
            prefs.logPolicy(
                getString(
                    if (enableLight) R.string.log_theme_light else R.string.log_theme_dark
                )
            )
            AppearanceController.applyTheme(nextTheme)
        }
        addLanguageSelectorRow(displayTogglesContainer)
        addToggle(
            displayTogglesContainer,
            getString(R.string.monochrome_launcher_title),
            getString(R.string.monochrome_launcher_desc),
            prefs.monochromeLauncher
        ) { enabled ->
            prefs.monochromeLauncher = enabled
            AppIconRenderer.clearCache()
            if (loadedApps.isNotEmpty()) renderAllowListRows(loadedApps)
        }
        addToggle(
            displayTogglesContainer,
            getString(R.string.lock_stay_awake),
            getString(R.string.lock_stay_awake_desc),
            prefs.stayAwake
        ) {
            prefs.stayAwake = it
            applyLocks()
        }
        val isLowPower = PowerModeManager.getPreference(this) == PowerModeManager.MODE_ON
        addToggle(
            displayTogglesContainer,
            getString(R.string.power_mode_title),
            getString(R.string.power_mode_desc),
            isLowPower
        ) { forceOn ->
            val nextMode = if (forceOn) PowerModeManager.MODE_ON else PowerModeManager.MODE_AUTO
            PowerModeManager.setPreference(this, nextMode)
            prefs.logPolicy(
                getString(
                    if (forceOn) R.string.log_power_mode_on else R.string.log_power_mode_auto
                )
            )
        }
        renderGlobalThemeAndAccentSelectors()
        renderDisplayTimeoutState()
    }

    private fun renderGlobalThemeAndAccentSelectors() {
        val palette = AppearanceController.palette(this, prefs)
        val selectedThemeId = prefs.lockTheme
        val selectedAccentId = prefs.lockAccent

        globalThemeContainer.removeAllViews()
        LockTheme.entries.chunked(3).forEachIndexed { rowIdx, rowThemes ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (rowIdx > 0) topMargin = dp(10)
                }
            }
            for (colIdx in 0 until 3) {
                val theme = rowThemes.getOrNull(colIdx)
                if (theme == null) {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                            if (colIdx < 2) marginEnd = dp(6)
                        }
                    })
                    continue
                }
                val isSelected = theme.id == selectedThemeId
                val wrapper = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(2), dp(4), dp(2))
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        if (colIdx < 2) marginEnd = dp(6)
                    }
                    isClickable = true
                    isFocusable = true
                }
                val swatch = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(36)
                    )
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
                    ).apply {
                        cornerRadius = dp(10).toFloat()
                        setStroke(
                            dp(if (isSelected) 2 else 1),
                            if (isSelected) palette.uiAccent else palette.cardStroke
                        )
                    }
                }
                val label = TextView(this).apply {
                    text = getString(LockScreenCustomizerSheet.themeLabelRes(theme))
                    textSize = 10.5f
                    setTextColor(if (isSelected) palette.uiAccent else palette.secondaryText)
                    setPadding(0, dp(4), 0, 0)
                }
                wrapper.addView(swatch)
                wrapper.addView(label)
                wrapper.setOnClickListener {
                    prefs.lockTheme = theme.id
                    applyGlobalAppearanceImmediate()
                }
                row.addView(wrapper)
            }
            globalThemeContainer.addView(row)
        }

        globalAccentContainer.removeAllViews()
        LockAccent.entries.chunked(4).forEachIndexed { rowIdx, rowAccents ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (rowIdx > 0) topMargin = dp(10)
                }
            }
            for (colIdx in 0 until 4) {
                val accent = rowAccents.getOrNull(colIdx)
                if (accent == null) {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                    continue
                }
                val isSelected = accent.id == selectedAccentId
                val wrapper = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(2), dp(4), dp(2))
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                    isClickable = true
                    isFocusable = true
                }
                val dot = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(accent.colorArgb)
                        setStroke(
                            dp(if (isSelected) 3 else 1),
                            if (isSelected) palette.primaryText else palette.cardStroke
                        )
                    }
                }
                val label = TextView(this).apply {
                    text = getString(LockScreenCustomizerSheet.accentLabelRes(accent))
                    textSize = 10f
                    setTextColor(if (isSelected) palette.primaryText else palette.secondaryText)
                    setPadding(0, dp(4), 0, 0)
                }
                wrapper.addView(dot)
                wrapper.addView(label)
                wrapper.setOnClickListener {
                    prefs.lockAccent = accent.id
                    applyGlobalAppearanceImmediate()
                }
                row.addView(wrapper)
            }
            globalAccentContainer.addView(row)
        }

        HomeLayoutAdminSectionBuilder.renderMaterialYouSection(
            activity = this,
            prefs = prefs,
            containerAfter = globalThemeContainer,
            onChanged = { applyGlobalAppearanceImmediate() }
        )
    }

    private fun renderHomeLayoutSection() {
        HomeLayoutAdminSectionBuilder.renderHomeLayoutSection(
            activity = this,
            prefs = prefs,
            anchorButtonInCard = reorderHomeIconsButton,
            loadedAppsProvider = { loadedApps },
            onApplyScale = { recreate() },
            onReRender = { renderHomeLayoutSection() }
        )
    }

    private fun applyGlobalAppearanceImmediate() {
        AppIconRenderer.clearCache()
        AppearanceController.applyGlobalTheme(this, prefs, force = true)
        selectSection(activeSectionIndex, animate = false)
        renderGlobalThemeAndAccentSelectors()
        renderHomeLayoutSection()
        renderCustomLockScreenSummary()
        renderCustomLockScreenStatus()
        renderInlineClockSelector()
        renderLockSecurityState()
        renderDigitalDetox()
        renderReleaseFriction()
        renderOwner()
        renderAdminWindow()
        updateGuardPermissionsStatus()
        renderStrongRestrictions()
        renderLocks()
        renderNetworkSystem()
        renderBrowserToggles()
        renderPolicyLog()
        if (loadedApps.isNotEmpty()) renderAllowListRows(loadedApps)
    }

    private fun renderDisplayTimeoutState() {
        val current = KioskNetworkPolicy.clampScreenTimeoutMs(prefs.screenTimeoutMs)
        syncingDisplayTimeout = true
        timeoutGroup.check(
            when (current) {
                30_000L -> R.id.timeout30s
                120_000L -> R.id.timeout2m
                300_000L -> R.id.timeout5m
                600_000L -> R.id.timeout10m
                else -> R.id.timeout1m
            }
        )
        syncingDisplayTimeout = false
    }

    private fun timeoutLabel(timeoutMs: Long): String = when (timeoutMs) {
        30_000L -> getString(R.string.timeout_30s)
        120_000L -> getString(R.string.timeout_2m)
        300_000L -> getString(R.string.timeout_5m)
        600_000L -> getString(R.string.timeout_10m)
        else -> getString(R.string.timeout_1m)
    }

    // --------------------------------------------------- network & system controls
    private fun setupNetworkSystemUi() {
        findViewById<View>(R.id.dnsToggleRow).setOnClickListener { dnsFilterSwitch.toggle() }
        dnsFilterSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingDnsUi) return@setOnCheckedChangeListener
            if (!checked) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_DISABLE_DNS,
                    label = getString(R.string.dns_toggle_title),
                    onRevertUi = { renderDnsState() }
                ) {
                    prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_AUTO
                    prefs.logPolicy(getString(R.string.log_dns_disabled))
                    applyLocks()
                    toast(getString(R.string.dns_saved_toast))
                    renderDnsState()
                }
                return@setOnCheckedChangeListener
            }

            val targetMode = prefs.privateDnsLastPreset
            val customInvalid = targetMode == KioskNetworkPolicy.DNS_MODE_CUSTOM &&
                KioskNetworkPolicy.normalizeDnsHost(prefs.privateDnsHost) == null
            val resolvedMode = if (customInvalid) {
                KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
            } else {
                targetMode
            }
            prefs.privateDnsMode = resolvedMode
            val hostLabel = KioskNetworkPolicy.resolvedDnsHost(resolvedMode, prefs.privateDnsHost)
                ?: KioskNetworkPolicy.CLEANBROWSING_FAMILY_HOST
            prefs.logPolicy(getString(R.string.log_dns_updated_fmt, hostLabel))
            applyLocks()
            toast(getString(R.string.dns_saved_toast))
            renderDnsState()
        }

        dnsModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingDnsUi || !isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.dnsModeCloudflare -> KioskNetworkPolicy.DNS_MODE_CLOUDFLARE
                R.id.dnsModeCustom -> KioskNetworkPolicy.DNS_MODE_CUSTOM
                else -> KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
            }
            prefs.privateDnsMode = mode
            if (mode != KioskNetworkPolicy.DNS_MODE_CUSTOM) {
                val hostLabel = KioskNetworkPolicy.resolvedDnsHost(mode, prefs.privateDnsHost) ?: mode
                prefs.logPolicy(getString(R.string.log_dns_updated_fmt, hostLabel))
                applyLocks()
                toast(getString(R.string.dns_saved_toast))
            }
            renderDnsState()
        }

        dnsApplyButton.setOnClickListener {
            val cleaned = KioskNetworkPolicy.normalizeDnsHost(dnsHostInput.text?.toString())
            if (cleaned == null) {
                toast(getString(R.string.dns_invalid_host))
                dnsHostInput.requestFocus()
                return@setOnClickListener
            }
            prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CUSTOM
            prefs.privateDnsHost = cleaned
            dnsHostInput.setText(cleaned)
            prefs.logPolicy(getString(R.string.log_dns_updated_fmt, cleaned))
            applyLocks()
            renderDnsState()
            toast(getString(R.string.dns_saved_toast))
        }
    }

    private fun renderNetworkSystem() {
        networkSystemTogglesContainer.removeAllViews()
        addToggle(
            networkSystemTogglesContainer,
            getString(R.string.lock_wifi_title),
            getString(R.string.lock_wifi_desc),
            prefs.wifiLocked
        ) {
            prefs.wifiLocked = it
            applyLocks()
        }
        addToggle(
            networkSystemTogglesContainer,
            getString(R.string.lock_bluetooth_title),
            getString(R.string.lock_bluetooth_desc),
            prefs.bluetoothLocked
        ) {
            prefs.bluetoothLocked = it
            applyLocks()
        }
        addToggle(
            networkSystemTogglesContainer,
            getString(R.string.lock_usb),
            getString(R.string.lock_usb_desc),
            prefs.usbLocked
        ) {
            prefs.usbLocked = it
            applyLocks()
        }
        addToggle(
            networkSystemTogglesContainer,
            getString(R.string.lock_adb_title),
            getString(R.string.lock_adb_desc),
            prefs.adbLocked
        ) {
            prefs.adbLocked = it
            applyLocks()
        }
        addToggle(
            networkSystemTogglesContainer,
            getString(R.string.vpn_dns_title),
            getString(R.string.vpn_dns_desc),
            prefs.vpnDnsEnabled
        ) { enabled ->
            if (enabled) {
                val prepareIntent = if (!policy.isDeviceOwner) {
                    runCatching { VpnService.prepare(this) }.getOrNull()
                } else null
                if (prepareIntent != null) {
                    vpnPermissionLauncher.launch(prepareIntent)
                } else {
                    prefs.vpnDnsEnabled = true
                    applyLocks()
                }
            } else {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_DISABLE_DNS,
                    label = getString(R.string.vpn_dns_title),
                    onRevertUi = { renderNetworkSystem() }
                ) {
                    prefs.vpnDnsEnabled = false
                    applyLocks()
                }
            }
        }
        renderDnsState()
    }

    private fun renderDnsState() {
        val mode = KioskNetworkPolicy.normalizeDnsMode(prefs.privateDnsMode)
        val enabled = mode != KioskNetworkPolicy.DNS_MODE_AUTO
        val presetMode = if (enabled) mode else prefs.privateDnsLastPreset

        syncingDnsUi = true
        dnsFilterSwitch.isChecked = enabled
        dnsModeGroup.check(
            when (presetMode) {
                KioskNetworkPolicy.DNS_MODE_CLOUDFLARE -> R.id.dnsModeCloudflare
                KioskNetworkPolicy.DNS_MODE_CUSTOM -> R.id.dnsModeCustom
                else -> R.id.dnsModeCleanBrowsing
            }
        )
        if (dnsHostInput.text.isNullOrBlank() && prefs.privateDnsHost.isNotBlank()) {
            dnsHostInput.setText(prefs.privateDnsHost)
        }
        syncingDnsUi = false

        dnsModeGroup.visibility = if (enabled) View.VISIBLE else View.GONE
        val isCustom = enabled && presetMode == KioskNetworkPolicy.DNS_MODE_CUSTOM
        dnsHostInputLayout.visibility = if (isCustom) View.VISIBLE else View.GONE
        dnsApplyButton.visibility = if (isCustom) View.VISIBLE else View.GONE

        val baseStatus = when (mode) {
            KioskNetworkPolicy.DNS_MODE_CLEANBROWSING -> getString(R.string.dns_status_cleanbrowsing)
            KioskNetworkPolicy.DNS_MODE_CLOUDFLARE -> getString(R.string.dns_status_cloudflare)
            KioskNetworkPolicy.DNS_MODE_CUSTOM -> {
                val resolved = KioskNetworkPolicy.normalizeDnsHost(prefs.privateDnsHost)
                if (resolved != null) getString(R.string.dns_status_custom_fmt, resolved)
                else getString(R.string.dns_invalid_host)
            }
            else -> getString(R.string.dns_status_auto)
        }

        dnsStatusText.text = when {
            !enabled -> baseStatus
            !policy.isDeviceOwner -> getString(R.string.dns_status_preview_fmt, baseStatus)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ->
                getString(R.string.dns_status_sdk_note_fmt, baseStatus)
            prefs.privateDnsLastApplyResult > DevicePolicyManager.PRIVATE_DNS_SET_NO_ERROR ->
                getString(R.string.dns_status_retry_note_fmt, baseStatus)
            else -> baseStatus
        }
    }

    // --------------------------------------------------- optional cloud sync
    private fun setupCloudSyncUi() {
        cloudGoogleSignInButton.setOnClickListener {
            if (!CloudSyncManager.isConfigured(this)) {
                toast(getString(R.string.cloud_err_api_key_missing))
                return@setOnClickListener
            }
            cloudSyncStatusDetail.text = getString(R.string.cloud_syncing_progress)
            CloudSyncManager.signInWithGoogle(this) { res ->
                renderCloudSync()
                if (res.pulledRemotePolicy) renderAllSections()
                toast(res.message)
            }
        }
        cloudEmailSignInButton.setOnClickListener { showEmailSignInDialog() }
        cloudSyncNowButton.setOnClickListener {
            cloudSyncStatusDetail.text = getString(R.string.cloud_syncing_progress)
            CloudSyncManager.syncAllNow(this, reason = "manual") { res ->
                renderCloudSync()
                if (res.pulledRemotePolicy) renderAllSections()
                toast(res.message)
            }
        }
        cloudSignOutButton.setOnClickListener {
            CloudSyncManager.signOut(this) {
                renderCloudSync()
                toast(getString(R.string.cloud_signed_out_toast))
            }
        }
    }

    private fun renderCloudSync() {
        val configured = CloudSyncManager.isConfigured(this)
        val user = if (configured) CloudSyncManager.currentUser(this) else null
        val deviceId = prefs.cloudDeviceId

        if (!configured) {
            cloudSyncStatusTitle.text = getString(R.string.cloud_status_offline_unconfigured)
            cloudSyncStatusDetail.text = getString(R.string.cloud_status_offline_unconfigured_desc)
            cloudGoogleSignInButton.visibility = View.VISIBLE
            cloudEmailSignInButton.visibility = View.VISIBLE
            cloudSignedInActionsRow.visibility = View.GONE
            return
        }

        if (user == null) {
            cloudSyncStatusTitle.text = getString(R.string.cloud_status_signed_out)
            val err = prefs.cloudLastError
            cloudSyncStatusDetail.text = if (err.isNotBlank()) {
                getString(R.string.cloud_status_last_error_fmt, deviceId, err)
            } else {
                getString(R.string.cloud_status_signed_out_desc)
            }
            cloudGoogleSignInButton.visibility = View.VISIBLE
            cloudEmailSignInButton.visibility = View.VISIBLE
            cloudSignedInActionsRow.visibility = View.GONE
            return
        }

        val email = (user.email ?: prefs.cloudAccountEmail).ifBlank { user.uid }
        cloudSyncStatusTitle.text = getString(R.string.cloud_status_signed_in_fmt, email)
        val lastSynced = prefs.cloudLastSyncedAtMs
        val lastLabel = if (lastSynced > 0L) {
            SimpleDateFormat("MMM d, HH:mm", AppearanceController.currentLocale(this)).format(Date(lastSynced))
        } else {
            getString(R.string.cloud_status_never_synced)
        }
        val err = prefs.cloudLastError
        cloudSyncStatusDetail.text = if (err.isNotBlank()) {
            getString(R.string.cloud_status_last_error_fmt, deviceId, err)
        } else {
            getString(R.string.cloud_status_synced_detail_fmt, deviceId, lastLabel)
        }
        cloudGoogleSignInButton.visibility = View.GONE
        cloudEmailSignInButton.visibility = View.GONE
        cloudSignedInActionsRow.visibility = View.VISIBLE
    }

    private fun showEmailSignInDialog() {
        if (!CloudSyncManager.isConfigured(this)) {
            toast(getString(R.string.cloud_err_api_key_missing))
            return
        }
        val palette = AppearanceController.palette(this, prefs)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val emailInput = EditText(this).apply {
            hint = getString(R.string.cloud_email_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(prefs.cloudAccountEmail)
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            minHeight = dp(48)
        }
        val passwordInput = EditText(this).apply {
            hint = getString(R.string.cloud_password_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            minHeight = dp(48)
        }
        container.addView(emailInput)
        container.addView(passwordInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.cloud_email_dialog_title)
            .setView(container)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.cloud_email_create_action) { _, _ ->
                val email = emailInput.text?.toString().orEmpty().trim()
                val pass = passwordInput.text?.toString().orEmpty()
                cloudSyncStatusDetail.text = getString(R.string.cloud_syncing_progress)
                CloudSyncManager.signInWithEmail(this, email, pass, createAccount = true) { res ->
                    renderCloudSync()
                    if (res.pulledRemotePolicy) renderAllSections()
                    toast(res.message)
                }
            }
            .setPositiveButton(R.string.cloud_email_login_action) { _, _ ->
                val email = emailInput.text?.toString().orEmpty().trim()
                val pass = passwordInput.text?.toString().orEmpty()
                cloudSyncStatusDetail.text = getString(R.string.cloud_syncing_progress)
                CloudSyncManager.signInWithEmail(this, email, pass, createAccount = false) { res ->
                    renderCloudSync()
                    if (res.pulledRemotePolicy) renderAllSections()
                    toast(res.message)
                }
            }
            .showThemed()
    }

    // --------------------------------------------------- backup & restore config
    private fun setupBackupRestoreUi() {
        backupExportButton.setOnClickListener {
            val json = KioskConfigBackup.exportJson(prefs)
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Ironclax Config JSON", json))
            prefs.logPolicy(getString(R.string.log_backup_exported))
            renderPolicyLog()
            toast(getString(R.string.backup_copied_toast))
        }
        backupImportButton.setOnClickListener { showImportConfigDialog() }
    }

    private fun confirmResetAllData() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.reset_app_data_confirm_title)
            .setMessage(R.string.reset_app_data_confirm_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.reset_app_data_confirm_action) { _, _ ->
                KioskAppDataResetter.resetAllPreservingDeviceOwner(
                    context = this,
                    prefs = prefs,
                    policy = policy
                )
                toast(getString(R.string.reset_app_data_done))
                val restart = Intent(this, KioskLauncherActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(restart)
                finish()
            }
            .showThemed()
    }

    private fun showImportConfigDialog() {
        val palette = AppearanceController.palette(this, prefs)
        val input = EditText(this).apply {
            hint = getString(R.string.backup_import_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            maxLines = 10
            gravity = Gravity.TOP or Gravity.START
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            textSize = 12f
            applyMonoTypography(false)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.backup_import_title)
            .setView(input)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.backup_import_apply) { _, _ ->
                when (val result = KioskConfigBackup.importJson(input.text?.toString(), prefs)) {
                    is KioskConfigBackup.ImportResult.Success -> {
                        AppearanceController.applyAll(prefs)
                        ScheduleController.refresh(this)
                        policy.applyPolicy()
                        ScreenLockService.sync(this)
                        prefs.logPolicy(getString(R.string.log_backup_imported_fmt, result.appliedFields))
                        renderAllSections()
                        toast(getString(R.string.backup_import_success_fmt, result.appliedFields))
                    }
                    is KioskConfigBackup.ImportResult.Invalid -> {
                        toast(getString(R.string.backup_import_error_fmt, result.reason))
                    }
                }
            }
            .showThemed()
    }

    // --------------------------------------------------------- privacy & security
    private fun showPrivacyPolicyDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.privacy_policy_title)
            .setMessage(R.string.privacy_policy_body)
            .setPositiveButton(R.string.done) { d, _ -> d.dismiss() }
            .showThemed()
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
        val palette = AppearanceController.palette(this, prefs)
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
            detoxStatusText.setTextColor(palette.primaryText)
        }

        val presets = listOf(
            detoxPreset1h to 60,
            detoxPreset6h to 6 * 60,
            detoxPreset1d to DigitalDetoxPolicy.MINUTES_PER_DAY,
            detoxPreset7d to 7 * DigitalDetoxPolicy.MINUTES_PER_DAY,
            detoxPreset30d to 30 * DigitalDetoxPolicy.MINUTES_PER_DAY,
            detoxPreset90d to 90 * DigitalDetoxPolicy.MINUTES_PER_DAY
        )
        presets.forEach { (btn, presetMins) ->
            val selected = mins == presetMins
            btn.backgroundTintList = ColorStateList.valueOf(
                if (selected) palette.uiAccent else palette.surfaceAlt
            )
            btn.setTextColor(if (selected) palette.onAccent else palette.primaryText)
            btn.strokeWidth = dp(1)
            btn.strokeColor = ColorStateList.valueOf(
                if (selected) palette.uiAccent else palette.cardStroke
            )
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
            .showThemed()
    }

    // ---------------------------------------------------------------- provisioning
    private fun openDeviceOwnerSetupSheet() {
        DeviceOwnerSetupSheet(this, prefs, policy) {
            renderOwner()
            renderDefaultLauncher()
            renderCustomLockScreenStatus()
            renderRecoveryState()
        }.show()
    }

    private fun renderOwner() {
        val isOwner = policy.isDeviceOwner
        val adminActive = policy.isAdminActive
        val palette = AppearanceController.palette(this, prefs)

        activateAdminButton.setText(
            if (adminActive) R.string.admin_active_badge else R.string.activate_admin
        )
        activateAdminButton.alpha = if (adminActive) 0.7f else 1f

        when {
            isOwner -> {
                ownerStatusTitle.setText(R.string.do_status_owner_active_title)
                ownerStatusTitle.setTextColor(palette.uiAccent)
                ownerStatusDetail.setText(R.string.do_status_owner_active_desc)

                securityOwnerStatusTitle.setText(R.string.do_status_owner_active_title)
                securityOwnerStatusTitle.setTextColor(palette.uiAccent)
                securityOwnerStatusDetail.setText(R.string.do_status_owner_active_desc)

                releaseOwnerButton.visibility = View.VISIBLE
                releaseOwnerButton.setText(R.string.release_owner_button)
                securityOwnerActionButton.visibility = View.VISIBLE
                securityOwnerActionButton.setText(R.string.release_owner_button)
            }
            adminActive -> {
                ownerStatusTitle.setText(R.string.do_status_admin_only_title)
                ownerStatusTitle.setTextColor(palette.primaryText)
                ownerStatusDetail.setText(R.string.do_status_admin_only_desc)

                securityOwnerStatusTitle.setText(R.string.do_status_admin_only_title)
                securityOwnerStatusTitle.setTextColor(palette.primaryText)
                securityOwnerStatusDetail.setText(R.string.do_status_admin_only_desc)

                releaseOwnerButton.visibility = View.VISIBLE
                releaseOwnerButton.setText(R.string.do_admin_remove_button)
                securityOwnerActionButton.visibility = View.VISIBLE
                securityOwnerActionButton.setText(R.string.do_admin_remove_button)
            }
            else -> {
                ownerStatusTitle.setText(R.string.do_status_preview_title)
                ownerStatusTitle.setTextColor(palette.primaryText)
                ownerStatusDetail.setText(R.string.do_status_preview_desc)

                securityOwnerStatusTitle.setText(R.string.do_status_preview_title)
                securityOwnerStatusTitle.setTextColor(palette.primaryText)
                securityOwnerStatusDetail.setText(R.string.do_status_preview_desc)

                releaseOwnerButton.visibility = View.GONE
                securityOwnerActionButton.visibility = View.GONE
            }
        }
    }

    private fun handleOwnerActionClick() {
        when {
            policy.isDeviceOwner -> confirmReleaseOwner()
            policy.isAdminActive -> confirmRemoveBasicAdmin()
            else -> openDeviceOwnerSetupSheet()
        }
    }

    private fun confirmRemoveBasicAdmin() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.do_admin_remove_confirm_title)
            .setMessage(R.string.do_admin_remove_confirm_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.do_admin_remove_button) { _, _ ->
                if (policy.removeBasicDeviceAdmin()) {
                    renderOwner()
                    renderDefaultLauncher()
                    renderCustomLockScreenStatus()
                    renderRecoveryState()
                    toast(getString(R.string.do_admin_remove_done))
                } else {
                    openSystemSettings(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    toast(getString(R.string.do_admin_remove_manual))
                }
            }
            .showThemed()
    }

    private fun confirmReleaseOwner() {
        runProtectedReleaseAction(
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = getString(R.string.release_owner_confirm_action)
        ) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.release_owner_confirm_title)
                .setMessage(R.string.release_owner_confirm_body)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.release_owner_confirm_action) { _, _ -> releaseOwner() }
                .showThemed()
        }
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
                    .showThemed()
        }
    }

    private fun showReleasedDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.release_owner_done_title)
            .setMessage(R.string.release_owner_done_body)
            .setNegativeButton(R.string.release_owner_later, null)
            .setPositiveButton(R.string.release_owner_uninstall) { _, _ -> openUninstaller() }
            .showThemed()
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
        runProtectedReleaseAction(
            actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
            label = getString(R.string.default_launcher_title),
            onRevertUi = { renderDefaultLauncher() }
        ) {
            prefs.kioskEnabled = false
            pendingHomeRequest = false
            com.kiosk.launcher.receiver.LockScreenController.clearPending(this)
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
                return@runProtectedReleaseAction
            }
            openDefaultLauncherSettings(Intent(Settings.ACTION_HOME_SETTINGS))
            toast(getString(R.string.default_launcher_manual_off))
        }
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

    // ------------------------------------------- release friction & checklist
    private fun renderMasterKioskSwitch() {
        val enabled = prefs.kioskEnabled == true
        val activeNow = prefs.isKioskActiveNow()
        syncingMasterKioskSwitch = true
        masterKioskSwitch.isChecked = enabled
        syncingMasterKioskSwitch = false
        masterKioskStatus.setText(
            when {
                !enabled -> R.string.master_kiosk_status_off
                activeNow -> R.string.master_kiosk_status_on
                else -> R.string.master_kiosk_status_scheduled_off
            }
        )
    }

    private fun setupMasterKioskSwitch() {
        renderMasterKioskSwitch()
        masterKioskSwitch.setOnCheckedChangeListener { _, checked ->
            if (syncingMasterKioskSwitch) return@setOnCheckedChangeListener
            if (checked) {
                prefs.kioskEnabled = true
                policy.applyPolicy()
                ScreenLockService.sync(this)
                prefs.logPolicy(getString(R.string.master_kiosk_log_on))
                toast(getString(R.string.master_kiosk_toast_on))
                renderMasterKioskSwitch()
                renderOwner()
                renderDefaultLauncher()
                renderCustomLockScreenStatus()
                renderReleaseFriction()
                renderPolicyLog()
            } else {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_DISABLE_DEVICE_OWNER,
                    label = getString(R.string.master_kiosk_title),
                    onRevertUi = { renderMasterKioskSwitch() }
                ) {
                    prefs.kioskEnabled = false
                    com.kiosk.launcher.receiver.LockScreenController.clearPending(this)
                    if (policy.isInLockTaskMode()) policy.stopKiosk(this)
                    policy.applyPolicy()
                    ScreenLockService.sync(this)
                    prefs.logPolicy(getString(R.string.master_kiosk_log_off))
                    toast(getString(R.string.master_kiosk_toast_off))
                    renderMasterKioskSwitch()
                    renderOwner()
                    renderDefaultLauncher()
                    renderCustomLockScreenStatus()
                    renderReleaseFriction()
                    renderPolicyLog()
                }
            }
        }
    }

    private fun setupReleaseFrictionUi() {
        setupMasterKioskSwitch()

        releaseFrictionResetDismissButton.setOnClickListener {
            prefs.releaseFrictionResetNoticeDismissed = true
            releaseFrictionResetBanner.visibility = View.GONE
        }

        val cancelCooldownClick = View.OnClickListener {
            CooldownEngine.cancelPending(prefs)
            renderReleaseFriction()
            renderPolicyLog()
            toast(getString(R.string.pending_cooldown_cancelled_toast))
        }
        pendingCooldownCancelButton.setOnClickListener(cancelCooldownClick)
        ownerPendingCooldownCancelButton.setOnClickListener(cancelCooldownClick)

        releaseModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingReleaseModeUi || !isChecked) return@addOnButtonCheckedListener
            val targetMode = when (checkedId) {
                R.id.releaseModeIronclad -> KioskPreferences.RELEASE_MODE_IRONCLAD
                R.id.releaseModePartner -> KioskPreferences.RELEASE_MODE_PARTNER_COSIGN
                R.id.releaseModeScheduleWifi -> KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI
                else -> KioskPreferences.RELEASE_MODE_COOLDOWN
            }
            val currentMode = prefs.releaseMode
            if (targetMode == currentMode) return@addOnButtonCheckedListener

            val applyMode = {
                prefs.releaseMode = targetMode
                prefs.logPolicy("Release mode -> $targetMode")
                renderReleaseFriction()
                renderPolicyLog()
            }

            when (
                val decision = ReleaseFrictionPolicy.decideModeTransition(
                    currentMode = currentMode,
                    targetMode = targetMode,
                    hasPartnerCode = prefs.hasPartnerCoSignCode(),
                    isDeviceOwner = policy.isDeviceOwner,
                    kioskActive = prefs.isKioskActiveNow()
                )
            ) {
                is ReleaseFrictionPolicy.ModeTransition.ApplyNow -> applyMode()
                is ReleaseFrictionPolicy.ModeTransition.RequirePartnerCodeFirst -> {
                    renderReleaseFriction()
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.partner_require_code_title)
                        .setMessage(R.string.partner_require_code_body)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.partner_cosign_button_set) { _, _ ->
                            promptSetPartnerCoSign(activatePartnerModeAfterSave = true)
                        }
                        .showThemed()
                }
                is ReleaseFrictionPolicy.ModeTransition.ConfirmEnableHighFriction -> {
                    val (titleRes, bodyRes) = when (decision.targetMode) {
                        KioskPreferences.RELEASE_MODE_IRONCLAD ->
                            R.string.release_warn_ironclad_title to R.string.release_warn_ironclad_body
                        KioskPreferences.RELEASE_MODE_PARTNER_COSIGN ->
                            R.string.release_warn_partner_title to R.string.release_warn_partner_body
                        else ->
                            R.string.release_warn_schedule_title to R.string.release_warn_schedule_body
                    }
                    MaterialAlertDialogBuilder(this)
                        .setTitle(titleRes)
                        .setMessage(bodyRes)
                        .setNegativeButton(R.string.cancel) { _, _ -> renderReleaseFriction() }
                        .setOnCancelListener { renderReleaseFriction() }
                        .setPositiveButton(R.string.release_warn_confirm_enable) { _, _ -> applyMode() }
                        .showThemed()
                }
                is ReleaseFrictionPolicy.ModeTransition.RequireReleaseGate -> {
                    runProtectedReleaseAction(
                        actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                        label = getString(R.string.release_mode_label),
                        onRevertUi = { renderReleaseFriction() },
                        onAllowed = applyMode
                    )
                }
            }
        }

        coolOffDelayGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (syncingReleaseModeUi || !isChecked) return@addOnButtonCheckedListener
            val nextDelay = when (checkedId) {
                R.id.coolOff0m -> 0
                R.id.coolOff12h -> 720
                R.id.coolOff24h -> 1440
                R.id.coolOff3d -> 4320
                R.id.coolOff7d -> 10080
                R.id.coolOff30d -> 43200
                else -> 0
            }
            val curDelay = prefs.coolOffDelayMinutes
            if (nextDelay == curDelay) return@addOnButtonCheckedListener
            val applyDelay = {
                prefs.coolOffDelayMinutes = nextDelay
                prefs.logPolicy("Cooldown delay -> ${nextDelay}m")
                renderReleaseFriction()
                renderPolicyLog()
            }
            when (
                val decision = ReleaseFrictionPolicy.decideDelayTransition(
                    currentMinutes = curDelay,
                    targetMinutes = nextDelay,
                    isDeviceOwner = policy.isDeviceOwner,
                    kioskActive = prefs.isKioskActiveNow()
                )
            ) {
                is ReleaseFrictionPolicy.DelayTransition.ApplyNow -> applyDelay()
                is ReleaseFrictionPolicy.DelayTransition.ConfirmNonZeroDelay -> {
                    val human = CooldownEngine.formatRemaining(decision.minutes * 60_000L)
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.release_warn_timer_title)
                        .setMessage(getString(R.string.release_warn_timer_body_fmt, human))
                        .setNegativeButton(R.string.cancel) { _, _ -> renderReleaseFriction() }
                        .setOnCancelListener { renderReleaseFriction() }
                        .setPositiveButton(R.string.release_warn_confirm_enable) { _, _ -> applyDelay() }
                        .showThemed()
                }
                is ReleaseFrictionPolicy.DelayTransition.RequireReleaseGate -> {
                    runProtectedReleaseAction(
                        actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                        label = getString(R.string.cooloff_delay_label),
                        onRevertUi = { renderReleaseFriction() },
                        onAllowed = applyDelay
                    )
                }
            }
        }

        partnerCoSignButton.setOnClickListener { promptSetPartnerCoSign() }

        trustedWifiSaveButton.setOnClickListener {
            val raw = trustedWifiInput.text?.toString().orEmpty()
            val ssids = ReleaseFrictionPolicy.sanitizeTrustedSsids(raw)
            prefs.setTrustedWifiSsids(ssids)
            trustedWifiInput.setText(ssids.sorted().joinToString(", "))
            toast(getString(R.string.trusted_wifi_saved_fmt, ssids.size))
        }

        openSetupChecklistButton.setOnClickListener {
            startActivity(Intent(this, OnboardingChecklistActivity::class.java))
        }
    }

    private fun renderReleaseFriction() {
        syncingReleaseModeUi = true
        renderMasterKioskSwitch()
        releaseFrictionResetBanner.visibility =
            if (!prefs.releaseFrictionResetNoticeDismissed) View.VISIBLE else View.GONE

        val mode = prefs.releaseMode
        releaseModeGroup.check(
            when (mode) {
                KioskPreferences.RELEASE_MODE_IRONCLAD -> R.id.releaseModeIronclad
                KioskPreferences.RELEASE_MODE_PARTNER_COSIGN -> R.id.releaseModePartner
                KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI -> R.id.releaseModeScheduleWifi
                else -> R.id.releaseModeCooldown
            }
        )
        releaseModeStatusText.text = when (mode) {
            KioskPreferences.RELEASE_MODE_IRONCLAD -> getString(R.string.release_status_ironclad)
            KioskPreferences.RELEASE_MODE_PARTNER_COSIGN -> getString(
                if (prefs.hasPartnerCoSignCode()) R.string.release_status_partner_ready
                else R.string.release_status_partner_missing
            )
            KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI -> getString(
                R.string.release_status_schedule_fmt,
                prefs.trustedWifiSsids().size
            )
            else -> if (prefs.coolOffDelayMinutes <= 0) {
                getString(R.string.release_status_timer_off)
            } else {
                getString(
                    R.string.release_status_timer_on_fmt,
                    CooldownEngine.formatRemaining(prefs.coolOffDelayMinutes * 60_000L)
                )
            }
        }
        releaseModeDetail.setText(
            when (mode) {
                KioskPreferences.RELEASE_MODE_IRONCLAD -> R.string.release_mode_desc_ironclad
                KioskPreferences.RELEASE_MODE_PARTNER_COSIGN -> R.string.release_mode_desc_partner
                KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI -> R.string.release_mode_desc_schedule_wifi
                else -> R.string.release_mode_desc_cooldown
            }
        )

        val isCooldownMode = mode == KioskPreferences.RELEASE_MODE_COOLDOWN
        coolOffDelayLabel.visibility = if (isCooldownMode) View.VISIBLE else View.GONE
        coolOffDelayGroup.visibility = if (isCooldownMode) View.VISIBLE else View.GONE
        coolOffDelayGroup.check(
            when (prefs.coolOffDelayMinutes) {
                0 -> R.id.coolOff0m
                720 -> R.id.coolOff12h
                1440 -> R.id.coolOff24h
                4320 -> R.id.coolOff3d
                10080 -> R.id.coolOff7d
                43200 -> R.id.coolOff30d
                else -> R.id.coolOff0m
            }
        )

        partnerCoSignButton.visibility =
            if (mode == KioskPreferences.RELEASE_MODE_PARTNER_COSIGN) View.VISIBLE else View.GONE
        partnerCoSignButton.setText(
            if (prefs.hasPartnerCoSignCode()) R.string.partner_cosign_button_active
            else R.string.partner_cosign_button_set
        )

        trustedWifiLayout.visibility =
            if (mode == KioskPreferences.RELEASE_MODE_SCHEDULE_WIFI) View.VISIBLE else View.GONE
        if (!trustedWifiInput.hasFocus()) {
            trustedWifiInput.setText(prefs.trustedWifiSsids().sorted().joinToString(", "))
        }

        val pending = CooldownEngine.currentPending(prefs)
        if (pending != null) {
            val remaining = CooldownEngine.remainingCooldownMs(pending)
            val bannerText = if (remaining > 0L) {
                getString(
                    R.string.pending_cooldown_banner_fmt,
                    pending.label,
                    CooldownEngine.formatRemaining(remaining)
                )
            } else {
                getString(R.string.cooldown_ready_toast)
            }
            pendingCooldownBanner.visibility = View.VISIBLE
            pendingCooldownText.text = bannerText
            ownerPendingCooldownBanner.visibility = View.VISIBLE
            ownerPendingCooldownText.text = bannerText
        } else {
            pendingCooldownBanner.visibility = View.GONE
            ownerPendingCooldownBanner.visibility = View.GONE
        }
        syncingReleaseModeUi = false
    }

    private fun runProtectedReleaseAction(
        actionType: String,
        label: String,
        onRevertUi: () -> Unit = {},
        onAllowed: () -> Unit
    ) {
        when (
            val outcome = CooldownEngine.evaluateOrStartRelease(
                prefs = prefs,
                actionType = actionType,
                label = label,
                currentWifiSsid = currentWifiSsidOrNull(),
                isDeviceOwner = policy.isDeviceOwner
            )
        ) {
            is CooldownEngine.GateOutcome.Allowed -> {
                renderReleaseFriction()
                onAllowed()
            }
            is CooldownEngine.GateOutcome.PendingCooldown -> {
                onRevertUi()
                renderReleaseFriction()
                renderPolicyLog()
                val formatted = CooldownEngine.formatRemaining(outcome.remainingMs)
                toast(getString(R.string.cooldown_started_toast_fmt, formatted))
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.cooldown_started_dialog_title)
                    .setMessage(getString(R.string.cooldown_started_dialog_body_fmt, label, formatted))
                    .setPositiveButton(android.R.string.ok, null)
                    .showThemed()
            }
            is CooldownEngine.GateOutcome.BlockedIronclad -> {
                onRevertUi()
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.release_mode_ironclad)
                    .setMessage(outcome.reason)
                    .setPositiveButton(android.R.string.ok, null)
                    .showThemed()
            }
            is CooldownEngine.GateOutcome.BlockedOutsideScheduleOrWifi -> {
                onRevertUi()
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.release_mode_schedule_wifi)
                    .setMessage(outcome.reason)
                    .setPositiveButton(android.R.string.ok, null)
                    .showThemed()
            }
            is CooldownEngine.GateOutcome.RequiresPartnerCoSign -> {
                onRevertUi()
                promptVerifyPartnerCoSign(actionType, label, onAllowed)
            }
        }
    }

    private fun promptSetPartnerCoSign(activatePartnerModeAfterSave: Boolean = false) {
        PinGate.promptSetSecret(
            context = this,
            title = getString(R.string.partner_cosign_dialog_title),
            fieldLabel = getString(R.string.release_mode_partner),
            hint = getString(R.string.partner_cosign_dialog_hint),
            helperText = getString(R.string.partner_cosign_setup_warning),
            numericOnly = false,
            validationError = getString(R.string.passcode_length_error),
            onSave = { code ->
                prefs.setPartnerCoSignCode(code)
                if (activatePartnerModeAfterSave) {
                    prefs.releaseMode = KioskPreferences.RELEASE_MODE_PARTNER_COSIGN
                    prefs.logPolicy("Release mode -> partner_cosign (code set)")
                } else {
                    prefs.logPolicy("Partner co-sign code updated")
                }
                renderReleaseFriction()
                renderPolicyLog()
                toast(getString(R.string.partner_cosign_saved))
            }
        )
    }

    private fun promptVerifyPartnerCoSign(
        actionType: String,
        label: String,
        onAllowed: () -> Unit
    ) {
        if (!prefs.hasPartnerCoSignCode()) {
            prefs.releaseMode = KioskPreferences.RELEASE_MODE_COOLDOWN
            renderReleaseFriction()
            onAllowed()
            return
        }
        PinGate.promptCustomSecret(
            activity = this,
            title = getString(R.string.partner_cosign_verify_title),
            helperText = label,
            hint = getString(R.string.partner_cosign_verify_hint),
            invalidError = getString(R.string.partner_cosign_invalid),
            verify = { entered ->
                val outcome = CooldownEngine.evaluateOrStartRelease(
                    prefs = prefs,
                    actionType = actionType,
                    label = label,
                    partnerCode = entered,
                    currentWifiSsid = currentWifiSsidOrNull(),
                    isDeviceOwner = policy.isDeviceOwner
                )
                outcome is CooldownEngine.GateOutcome.Allowed
            },
            onSuccess = {
                renderReleaseFriction()
                renderPolicyLog()
                onAllowed()
            }
        )
    }

    private fun currentWifiSsidOrNull(): String? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val active = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(active) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val info = caps.transportInfo as? WifiInfo
            val ssid = info?.ssid?.trim()?.trim('"')
            if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") return ssid
        }
        @Suppress("DEPRECATION")
        val wm = applicationContext.getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION")
        val legacySsid = wm?.connectionInfo?.ssid?.trim()?.trim('"')
        return legacySsid?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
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

    private fun releaseStalePinningIfNeeded() {
        val mode = policy.lockTaskModeState()
        if (mode == android.app.ActivityManager.LOCK_TASK_MODE_NONE) return
        if (mode == android.app.ActivityManager.LOCK_TASK_MODE_PINNED ||
            !prefs.isKioskActiveNow() ||
            !policy.isDeviceOwner ||
            !policy.isDefaultLauncher ||
            prefs.isAdminTemporarilyUnlocked()
        ) {
            policy.stopKiosk(this)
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
        val palette = AppearanceController.palette(this, prefs)
        val okColor = palette.uiAccent
        val missingColor = colorOf(R.color.danger)

        val hasOverlay = Settings.canDrawOverlays(this)
        permOverlayStatus.text = getString(if (hasOverlay) R.string.perm_status_granted else R.string.perm_status_missing)
        permOverlayStatus.setTextColor(if (hasOverlay) okColor else missingColor)

        val hasAccess = isAccessibilityServiceEnabled()
        permAccessibilityStatus.text = getString(if (hasAccess) R.string.perm_status_granted else R.string.perm_status_missing)
        permAccessibilityStatus.setTextColor(if (hasAccess) okColor else missingColor)

        val hasUsage = isUsageStatsGranted()
        permUsageStatus.text = getString(if (hasUsage) R.string.perm_status_granted else R.string.perm_status_missing)
        permUsageStatus.setTextColor(if (hasUsage) okColor else missingColor)

        val powerManager = getSystemService(PowerManager::class.java)
        val hasBattery = powerManager != null && powerManager.isIgnoringBatteryOptimizations(packageName)
        permBatteryStatus.text = getString(if (hasBattery) R.string.perm_status_granted else R.string.perm_status_missing)
        permBatteryStatus.setTextColor(if (hasBattery) okColor else missingColor)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (!enabled) return false
        val services = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val expectedComponent = ComponentName(this, KioskGuardAccessibilityService::class.java)
        return services
            .split(':')
            .mapNotNull { ComponentName.unflattenFromString(it.trim()) }
            .any { it == expectedComponent }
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
            HomeItemsReorderDialog.showFromRepo(
                context = this,
                prefs = prefs,
                appsRepo = appRepo,
                isStillAlive = { !isFinishing && !isDestroyed },
                onChanged = {
                    prefs.logPolicy(getString(R.string.log_home_icons_reordered))
                    renderPolicyLog()
                }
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
            .showThemed()
    }

    private fun showEditFolderDialog(folder: KioskFolder?) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_folder, null)
        val nameInput = dialogView.findViewById<EditText>(R.id.folderNameInput)
        val nameError = dialogView.findViewById<TextView>(R.id.folderNameError)
        val appsEmpty = dialogView.findViewById<TextView>(R.id.folderAppsEmpty)
        val appsScroll = dialogView.findViewById<View>(R.id.folderAppsScroll)
        val appsContainer = dialogView.findViewById<LinearLayout>(R.id.folderAppsContainer)
        appsScroll.layoutParams = appsScroll.layoutParams.apply {
            height = minOf(dp(260), (resources.displayMetrics.heightPixels * 0.36f).toInt())
        }

        val lockCheckbox = dialogView.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.folderLockCheckbox)
        lockCheckbox.isChecked = folder?.isLocked == true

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

                    icon.setImageDrawable(AppIconRenderer.renderAppIcon(this, prefs, entry, dp(32)))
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
                AppearanceController.applyToDialog(dialog, prefs)
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                    val name = nameInput.text?.toString().orEmpty().trim()
                    if (name.isEmpty()) {
                        nameError.setText(R.string.folder_name_required)
                        nameError.visibility = View.VISIBLE
                        nameInput.requestFocus()
                        return@setOnClickListener
                    }
                    val isLocked = lockCheckbox.isChecked
                    val finalPkgs = eligibleApps
                        .map { it.packageName }
                        .filter { selectedPackages.contains(it) }
                    if (folder == null) {
                        prefs.createFolder(name, finalPkgs, isLocked)
                        toast(getString(R.string.folder_created_toast))
                    } else {
                        prefs.updateFolder(folder.id, name, finalPkgs, isLocked)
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
        if (updateInProgress || updateCheckInFlight) return
        if (!updates.hasFeed()) return
        if (manual) {
            updateStatus.setText(R.string.update_checking)
            updateDetail.text = ""
            updateCheckButton.isEnabled = false
        }
        updateCheckInFlight = true
        updates.checkDetailed { outcome ->
            updateCheckInFlight = false
            if (isFinishing || isDestroyed) return@checkDetailed
            when (outcome) {
                is UpdateManager.CheckOutcome.Success -> {
                    availableUpdate = outcome.manifest
                    availableUpdateFeedUrl = outcome.resolvedFeedUrl
                    renderUpdate()
                    val isNewer = updates.isUpdateAvailable(outcome.manifest)
                    val shouldPopup = isNewer && (
                        manual || (
                            !updates.isSkipped(outcome.manifest) &&
                                shownUpdateDialogVersionCode != outcome.manifest.versionCode
                            )
                        )
                    if (shouldPopup) {
                        if (manual) prefs.skippedUpdateVersionCode = 0
                        installAvailableUpdate()
                    }
                }
                is UpdateManager.CheckOutcome.Error -> {
                    availableUpdate = null
                    availableUpdateFeedUrl = null
                    renderUpdate()
                    if (manual) {
                        val installed = getString(
                            R.string.update_installed_fmt,
                            updates.installedVersionName(),
                            updates.installedVersionCode()
                        )
                        updateStatus.setText(R.string.update_check_failed)
                        updateDetail.text = if (outcome.reason == "http_404") {
                            getString(R.string.update_check_failed_404_detail_fmt, installed)
                        } else {
                            getString(
                                R.string.update_check_failed_detail_fmt,
                                outcome.reason,
                                installed
                            )
                        }
                    }
                }
            }
        }
    }

    private fun installAvailableUpdate() {
        val manifest = availableUpdate ?: return
        if (!updates.isUpdateAvailable(manifest)) return

        shownUpdateDialogVersionCode = manifest.versionCode
        updateInProgress = true
        updateCheckButton.isEnabled = false
        UpdateDialogHelper.show(
            activity = this,
            prefs = prefs,
            updateManager = updates,
            manifest = manifest,
            resolvedFeedUrl = availableUpdateFeedUrl,
            onLater = {
                updateInProgress = false
                availableUpdate = null
                renderUpdate()
            },
            onEventForwarded = { event ->
                if (isFinishing || isDestroyed) return@show
                when (event) {
                    is UpdateInstaller.Event.Progress -> {
                        updateInProgress = true
                        updateProgress.visibility = View.VISIBLE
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
                        updateInProgress = true
                        updateProgress.visibility = View.VISIBLE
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
        )
    }

    private fun saveUpdateFeed() {
        val raw = updateFeedInput.text?.toString().orEmpty().trim()
        prefs.updateFeedUrl = raw
        prefs.lastUpdateCheckMs = 0L
        prefs.skippedUpdateVersionCode = 0
        shownUpdateDialogVersionCode = 0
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
            getString(R.string.utility_exemptions_title),
            getString(R.string.utility_exemptions_desc),
            prefs.essentialUtilityExemptions
        ) {
            prefs.essentialUtilityExemptions = it
        }
        addToggle(
            browserTogglesContainer,
            getString(R.string.lock_unsupported_browsers),
            getString(R.string.lock_unsupported_browsers_desc),
            prefs.blockUnsupportedBrowsers
        ) { enabled ->
            if (!enabled && policy.isDeviceOwner && prefs.kioskEnabled == true) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                    label = getString(R.string.lock_unsupported_browsers),
                    onRevertUi = { renderBrowserToggles() }
                ) {
                    prefs.blockUnsupportedBrowsers = false
                    applyLocks()
                }
            } else {
                prefs.blockUnsupportedBrowsers = enabled
                applyLocks()
            }
        }
        addToggle(
            browserTogglesContainer,
            getString(R.string.lock_all_in_app_browsers),
            getString(R.string.lock_all_in_app_browsers_desc),
            prefs.blockAllInAppBrowsers
        ) { enabled ->
            val applyBrowserState = { next: Boolean ->
                prefs.blockAllInAppBrowsers = next
                prefs.logPolicy(
                    getString(
                        if (next) R.string.log_all_in_app_browsers_on
                        else R.string.log_all_in_app_browsers_off
                    )
                )
                applyLocks()
                if (next && !isAccessibilityServiceEnabled()) {
                    openSystemSettings(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                        showUnlockedToast = false
                    )
                    toast(getString(R.string.in_app_browser_accessibility_toast))
                }
            }
            if (!enabled && policy.isDeviceOwner && prefs.kioskEnabled == true) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                    label = getString(R.string.lock_all_in_app_browsers),
                    onRevertUi = { renderBrowserToggles() }
                ) { applyBrowserState(false) }
            } else {
                applyBrowserState(enabled)
            }
        }
        addInAppBrowserWhitelistRow(browserTogglesContainer)
        addToggle(
            browserTogglesContainer,
            getString(R.string.lock_short_feeds),
            getString(R.string.lock_short_feeds_desc),
            prefs.blockShortFormFeeds
        ) { enabled ->
            if (!enabled && policy.isDeviceOwner && prefs.kioskEnabled == true) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                    label = getString(R.string.lock_short_feeds),
                    onRevertUi = { renderBrowserToggles() }
                ) {
                    prefs.blockShortFormFeeds = false
                    applyLocks()
                }
            } else {
                prefs.blockShortFormFeeds = enabled
                applyLocks()
            }
        }
    }

    private fun addInAppBrowserWhitelistRow(target: LinearLayout) {
        val outValue = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)

        val count = prefs.inAppBrowserWhitelist().size
        val subtitleText = when (count) {
            0 -> getString(R.string.in_app_browser_whitelist_desc_zero)
            1 -> getString(R.string.in_app_browser_whitelist_desc_one)
            else -> getString(R.string.in_app_browser_whitelist_desc_many, count)
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(12), dp(8), dp(4), dp(10))
            if (outValue.resourceId != 0) {
                setBackgroundResource(outValue.resourceId)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { openInAppBrowserWhitelistPicker() }
        }

        val palette = AppearanceController.palette(this, prefs)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPaddingRelative(0, 0, dp(10), 0)
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.in_app_browser_whitelist_title)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            setTextColor(palette.primaryText)
            textSize = 13.5f
        })
        column.addView(TextView(this).apply {
            text = subtitleText
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 11.5f
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        val manageButton = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = getString(R.string.in_app_browser_whitelist_manage_btn, count)
            textSize = 11.5f
            isAllCaps = false
            cornerRadius = dp(10)
            backgroundTintList = ColorStateList.valueOf(palette.secondaryButtonBg)
            setTextColor(palette.uiAccent)
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(palette.cardStroke)
            setOnClickListener { openInAppBrowserWhitelistPicker() }
        }

        row.addView(column)
        row.addView(manageButton)
        target.addView(row)
    }

    private fun openInAppBrowserWhitelistPicker() {
        if (loadedApps.isNotEmpty()) {
            showInAppBrowserWhitelistDialog(loadedApps)
            return
        }
        appRepo.launchableAsync { installed ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                loadedApps = installed
                showInAppBrowserWhitelistDialog(installed)
            }
        }
    }

    private fun showInAppBrowserWhitelistDialog(installed: List<AppEntry>) {
        if (isFinishing || isDestroyed) return

        val palette = AppearanceController.palette(this, prefs)
        val currentWhitelist = prefs.inAppBrowserWhitelist()
        val selected = LinkedHashSet<String>(currentWhitelist)
        val installedByLower = installed.associateBy { it.packageName.trim().lowercase() }

        // Keep any already-whitelisted package IDs visible even if not currently launchable
        // (for example, synced from web console or non-launcher utility packages).
        data class WhitelistCandidate(val packageName: String, val label: String, val entry: AppEntry?)
        val allCandidates = ArrayList<WhitelistCandidate>(installed.size + currentWhitelist.size)
        installed.forEach { app ->
            allCandidates.add(WhitelistCandidate(app.packageName, app.label, app))
        }
        for (pkg in currentWhitelist) {
            if (pkg.trim().lowercase() !in installedByLower) {
                allCandidates.add(WhitelistCandidate(pkg, pkg, null))
            }
        }
        allCandidates.sortWith(
            compareByDescending<WhitelistCandidate> {
                InAppBrowserPolicy.isWhitelistedPackage(it.packageName, selected)
            }.thenBy { it.label.lowercase() }
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }

        container.addView(TextView(this).apply {
            text = getString(R.string.in_app_browser_whitelist_dialog_desc)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 12.5f
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        val searchInput = EditText(this).apply {
            hint = getString(R.string.in_app_browser_whitelist_search_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(palette.primaryText)
            setHintTextColor(palette.secondaryText)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }
        container.addView(searchInput)

        val countLabel = TextView(this).apply {
            text = getString(
                R.string.in_app_browser_whitelist_selected_fmt,
                selected.size,
                InAppBrowserPolicy.MAX_WHITELIST_PACKAGES
            )
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(6)
            }
        }
        container.addView(countLabel)

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val emptyView = TextView(this).apply {
            text = getString(R.string.in_app_browser_whitelist_empty)
            gravity = Gravity.CENTER
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 13f
            setPadding(0, dp(24), 0, dp(24))
            visibility = View.GONE
        }

        val scrollWrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(listContainer)
            addView(emptyView)
        }
        val scroll = NestedScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(280)
            )
            addView(scrollWrapper)
        }
        container.addView(scroll)

        fun updateCountLabel() {
            countLabel.text = getString(
                R.string.in_app_browser_whitelist_selected_fmt,
                selected.size,
                InAppBrowserPolicy.MAX_WHITELIST_PACKAGES
            )
        }

        fun renderRows(query: String) {
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) {
                allCandidates
            } else {
                allCandidates.filter {
                    it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
                }
            }
            listContainer.removeAllViews()
            if (filtered.isEmpty()) {
                emptyView.visibility = View.VISIBLE
                return
            }
            emptyView.visibility = View.GONE
            filtered.forEach { candidate ->
                val row = layoutInflater.inflate(R.layout.item_folder_app_choice, listContainer, false)
                val icon = row.findViewById<ImageView>(R.id.folderAppIcon)
                val label = row.findViewById<TextView>(R.id.folderAppLabel)
                val check = row.findViewById<MaterialCheckBox>(R.id.folderAppCheck)

                val appEntry = candidate.entry
                if (appEntry != null) {
                    icon.setImageDrawable(AppIconRenderer.renderAppIcon(this, prefs, appEntry, dp(32)))
                } else {
                    icon.setImageResource(android.R.drawable.sym_def_app_icon)
                }
                label.text = if (candidate.label == candidate.packageName) {
                    candidate.packageName
                } else {
                    "${candidate.label} (${candidate.packageName})"
                }
                check.setOnCheckedChangeListener(null)
                check.isChecked = InAppBrowserPolicy.isWhitelistedPackage(candidate.packageName, selected)
                check.setOnCheckedChangeListener { _, isChecked ->
                    val pkgLower = candidate.packageName.trim().lowercase()
                    if (isChecked) {
                        if (!InAppBrowserPolicy.isWhitelistedPackage(candidate.packageName, selected)) {
                            if (selected.size >= InAppBrowserPolicy.MAX_WHITELIST_PACKAGES) {
                                check.isChecked = false
                                toast(
                                    getString(
                                        R.string.in_app_browser_whitelist_max_toast,
                                        InAppBrowserPolicy.MAX_WHITELIST_PACKAGES
                                    )
                                )
                                return@setOnCheckedChangeListener
                            }
                            selected.add(candidate.packageName.trim())
                        }
                    } else {
                        selected.removeAll { it.trim().lowercase() == pkgLower }
                    }
                    updateCountLabel()
                }
                row.setOnClickListener { check.toggle() }
                listContainer.addView(row)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                renderRows(s?.toString().orEmpty())
            }
        })
        renderRows("")

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.in_app_browser_whitelist_title)
            .setView(container)
            .setNeutralButton(R.string.in_app_browser_whitelist_clear, null)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                prefs.setInAppBrowserWhitelist(selected)
                val savedCount = prefs.inAppBrowserWhitelist().size
                prefs.logPolicy(getString(R.string.log_in_app_browser_whitelist_saved_fmt, savedCount))
                renderBrowserToggles()
                renderPolicyLog()
                toast(getString(R.string.in_app_browser_whitelist_saved_toast, savedCount))
            }
            .create()
        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, prefs)
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                selected.clear()
                updateCountLabel()
                renderRows(searchInput.text?.toString().orEmpty())
            }
        }
        dialog.show()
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
            getString(R.string.unknown_sources_title),
            getString(R.string.unknown_sources_desc),
            prefs.unknownSourcesLocked
        ) { enabled ->
            if (!enabled && policy.isDeviceOwner && prefs.kioskEnabled == true) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                    label = getString(R.string.unknown_sources_title),
                    onRevertUi = { renderStrongRestrictions() }
                ) {
                    prefs.unknownSourcesLocked = false
                    applyLocks()
                }
            } else {
                prefs.unknownSourcesLocked = enabled
                applyLocks()
            }
        }
        addToggle(
            strongRestrictionsContainer,
            getString(R.string.restriction_apps_control),
            getString(R.string.restriction_apps_control_desc),
            prefs.disallowAppsControl
        ) { enabled ->
            if (!enabled && policy.isDeviceOwner && prefs.kioskEnabled == true) {
                runProtectedReleaseAction(
                    actionType = CooldownEngine.ACTION_WEAKEN_SHIELD,
                    label = getString(R.string.restriction_apps_control),
                    onRevertUi = { renderStrongRestrictions() }
                ) {
                    prefs.disallowAppsControl = false
                    applyLocks()
                    policy.forceReleaseAppControl()
                }
            } else {
                prefs.disallowAppsControl = enabled
                applyLocks()
                if (!enabled) policy.forceReleaseAppControl()
            }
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
            getString(R.string.allow_password_clipboard_title),
            getString(R.string.allow_password_clipboard_desc),
            !prefs.blockPasswordClipboard
        ) { allowed ->
            prefs.blockPasswordClipboard = !allowed
            prefs.logPolicy(
                getString(
                    if (allowed) R.string.log_password_clipboard_allowed
                    else R.string.log_password_clipboard_blocked
                )
            )
            renderPolicyLog()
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

    private fun addLanguageSelectorRow(target: LinearLayout) {
        val outValue = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)

        val currentNormalized = AppearancePolicy.normalizeLocale(prefs.appLocale)
        val currentLabel = if (currentNormalized == AppearancePolicy.LOCALE_SYSTEM) {
            getString(R.string.locale_system_default)
        } else {
            AppearancePolicy.nativeDisplayName(currentNormalized)
        }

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

        val palette = AppearanceController.palette(this, prefs)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPaddingRelative(0, 0, dp(10), 0)
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.display_language_title)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            setTextColor(palette.primaryText)
            textSize = 14f
        })
        column.addView(TextView(this).apply {
            text = getString(R.string.display_language_desc)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 11.5f
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        val openPicker = {
            AppearanceController.showLanguagePickerDialog(this, prefs) { _, chosenLabel ->
                toast(getString(R.string.language_changed_toast_fmt, chosenLabel))
                renderDisplay()
                renderPolicyLog()
            }
        }
        val selectorButton = MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = currentLabel
            textSize = 12f
            isAllCaps = false
            cornerRadius = dp(10)
            backgroundTintList = ColorStateList.valueOf(palette.secondaryButtonBg)
            setTextColor(palette.uiAccent)
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(palette.cardStroke)
            setOnClickListener { openPicker() }
        }

        row.setOnClickListener { openPicker() }
        row.addView(column)
        row.addView(selectorButton)
        target.addView(row)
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
        val palette = AppearanceController.palette(this, prefs)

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
            setPaddingRelative(0, 0, dp(10), 0)
        }
        column.addView(TextView(this).apply {
            text = title
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_PRIMARY
            setTextColor(palette.primaryText)
            textSize = 14f
        })
        column.addView(TextView(this).apply {
            text = subtitle
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            tag = AppearanceController.ROLE_TEXT_SECONDARY
            setTextColor(palette.secondaryText)
            textSize = 11.5f
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        val switch = SwitchMaterial(this).apply {
            isChecked = initial
            AppearanceController.applySwitchPalette(this, palette)
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }

        row.setOnClickListener { switch.toggle() }
        row.addView(column)
        row.addView(switch)
        target.addView(row)
    }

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

        inlineClockButtons.forEach { (style, btn) ->
            btn.enable3DPressPhysics(0.96f, 0f)
            btn.setOnClickListener {
                prefs.lockClockStyle = style.id
                renderInlineClockSelector()
                renderCustomLockScreenSummary()
            }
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
                R.id.adminLockSizeMedium -> LockScreenConfig.LockWidgetSize.MEDIUM
                R.id.adminLockSizeLarge -> LockScreenConfig.LockWidgetSize.LARGE
                else -> LockScreenConfig.LockWidgetSize.SMALL
            }
            val updated = LockScreenConfig.applyGlobalSize(
                prefs.lockWidgetSlots(),
                targetSize
            )
            prefs.setLockWidgetSlots(updated)
            renderCustomLockScreenSummary()
        }

        lockNoteInput.setText(prefs.lockScreenNote)
        renderCustomLockScreenStatus()
        renderCustomLockScreenSummary()
        renderInlineClockSelector()
        renderLockSecurityState()
        updateQuickAppsButtonLabel()
    }

    private fun renderInlineClockSelector() {
        val theme = LockTheme.fromId(prefs.lockTheme)
        val accent = LockAccent.fromId(prefs.lockAccent)
        val activeStyle = LockClockStyle.fromId(prefs.lockClockStyle)
        val accentInt = accent.colorArgb
        val now = Date()

        adminLockClockPreviewCard.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
        ).apply {
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), LockScreenCustomizerSheet.withAlpha(accentInt, 0x66))
        }

        adminLockClockPreviewBadge.text = getString(LockScreenCustomizerSheet.clockStyleLabelRes(activeStyle))
        adminLockClockPreviewBadge.setTextColor(accentInt)
        adminLockClockPreviewBadge.background = GradientDrawable().apply {
            cornerRadius = dp(999).toFloat()
            setColor(LockScreenCustomizerSheet.withAlpha(accentInt, 0x26))
            setStroke(dp(1), LockScreenCustomizerSheet.withAlpha(accentInt, 0x66))
        }

        val secStr = if (prefs.lockShowSeconds) SimpleDateFormat(":ss", Locale.getDefault()).format(now) else ""
        val timePattern = if (prefs.lockClock24Hour) "HH:mm" else "h:mm a"
        val formattedTime = SimpleDateFormat(timePattern, Locale.getDefault()).format(now) + secStr

        if (activeStyle == LockClockStyle.STACKED) {
            adminLockClockPreviewTime.visibility = View.GONE
            adminLockClockPreviewStacked.visibility = View.VISIBLE
            adminLockClockPreviewHours.text =
                SimpleDateFormat(if (prefs.lockClock24Hour) "HH" else "hh", Locale.getDefault()).format(now)
            adminLockClockPreviewMinutes.text = SimpleDateFormat("mm", Locale.getDefault()).format(now)
            UiTypography.applyClockStyle(adminLockClockPreviewHours, LockClockStyle.STACKED)
            UiTypography.applyClockStyle(adminLockClockPreviewMinutes, LockClockStyle.STACKED)
            adminLockClockPreviewMinutes.setTextColor(accentInt)
        } else {
            adminLockClockPreviewStacked.visibility = View.GONE
            adminLockClockPreviewTime.visibility = View.VISIBLE
            UiTypography.applyClockStyle(adminLockClockPreviewTime, activeStyle)
            adminLockClockPreviewTime.text =
                if (activeStyle == LockClockStyle.TECH_MONO) "[$formattedTime]" else formattedTime
            adminLockClockPreviewTime.setTextColor(
                if (activeStyle == LockClockStyle.RETRO) accentInt else Color.WHITE
            )
        }
        adminLockClockPreviewDate.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)

        val palette = AppearanceController.palette(this, prefs)
        inlineClockButtons.forEach { (style, btn) ->
            val selected = style == activeStyle
            UiTypography.applyClockStyleForChip(btn, style)
            btn.strokeWidth = dp(1)
            btn.strokeColor = ColorStateList.valueOf(
                if (selected) palette.uiAccent else palette.cardStroke
            )
            btn.backgroundTintList = ColorStateList.valueOf(
                if (selected) palette.uiAccent else palette.surfaceAlt
            )
            btn.setTextColor(if (selected) palette.onAccent else palette.primaryText)
        }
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
        val uniform = LockScreenConfig.uniformSizeOrNull(slots)
        syncingAdminLockSize = true
        when (uniform) {
            LockScreenConfig.LockWidgetSize.SMALL ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeSmall)
            LockScreenConfig.LockWidgetSize.MEDIUM ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeMedium)
            LockScreenConfig.LockWidgetSize.LARGE ->
                adminLockGlobalSizeGroup.check(R.id.adminLockSizeLarge)
            null -> adminLockGlobalSizeGroup.clearChecked()
        }
        syncingAdminLockSize = false

        val theme = LockTheme.fromId(prefs.lockTheme)
        val themeName = getString(LockScreenCustomizerSheet.themeLabelRes(theme))
        val sizeLabel = getString(
            when (uniform) {
                LockScreenConfig.LockWidgetSize.SMALL -> R.string.lock_size_mode_small
                LockScreenConfig.LockWidgetSize.MEDIUM -> R.string.lock_size_mode_medium
                LockScreenConfig.LockWidgetSize.LARGE -> R.string.lock_size_mode_large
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
        val palette = AppearanceController.palette(this, prefs)
        customLockStatus.setTextColor(
            if (statusRes == R.string.custom_lock_status_armed) palette.uiAccent
            else palette.secondaryText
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
            .showThemed()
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
        syncingHoldToRemoveSwitch = true
        holdToRemoveSwitch.isChecked = prefs.holdToRemoveApps
        syncingHoldToRemoveSwitch = false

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

        val palette = AppearanceController.palette(this, prefs)
        if (installed.isEmpty()) {
            appsContainer.addView(TextView(this).apply {
                setText(R.string.no_launchable_apps_short)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                tag = AppearanceController.ROLE_TEXT_SECONDARY
                setTextColor(palette.secondaryText)
                textSize = 13f
                setPadding(0, dp(10), 0, dp(10))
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
                tag = AppearanceController.ROLE_TEXT_SECONDARY
                setTextColor(palette.secondaryText)
                textSize = 13f
                setPadding(0, dp(10), 0, dp(10))
            })
            return
        }
        val checkStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val checkTint = ColorStateList(checkStates, intArrayOf(palette.uiAccent, palette.secondaryText))

        filtered.forEach { entry ->
            val row = layoutInflater.inflate(R.layout.item_admin_app_toggle, appsContainer, false)
            val toggleIcon = row.findViewById<ImageView>(R.id.toggleIcon)
            toggleIcon.setImageDrawable(AppIconRenderer.renderAppIcon(this, prefs, entry, dp(36)))
            row.findViewById<TextView>(R.id.toggleLabel).text = entry.label

            val allowedForRow = isRowAllowed(entry.packageName)
            val passwordCheck = row.findViewById<MaterialCheckBox>(R.id.requirePasswordCheck)
            val editIconButton = row.findViewById<MaterialButton>(R.id.editAppIconButton)
            val mindfulPauseButton = row.findViewById<MaterialButton>(R.id.mindfulPauseButton)

            val openIconPicker = {
                AppIconPickerDialog.show(this, prefs, entry) {
                    renderAllowListRows(loadedApps)
                    updateAppsSummaryHint(loadedApps)
                }
            }
            toggleIcon.setOnClickListener {
                it.hapticTick()
                openIconPicker()
            }
            editIconButton.setTextColor(palette.uiAccent)
            editIconButton.iconTint = ColorStateList.valueOf(palette.uiAccent)
            editIconButton.setOnClickListener {
                it.hapticTick()
                openIconPicker()
            }

            fun updateMindfulPauseText() {
                val secs = prefs.mindfulPauseSeconds(entry.packageName)
                mindfulPauseButton.text = if (secs > 0) {
                    getString(R.string.mindful_pause_chip_fmt, secs)
                } else {
                    getString(R.string.mindful_pause_chip_off)
                }
            }
            updateMindfulPauseText()
            mindfulPauseButton.setTextColor(palette.uiAccent)
            mindfulPauseButton.iconTint = ColorStateList.valueOf(palette.uiAccent)
            val pauseVisible = prefs.allowAllApps || allowedForRow
            mindfulPauseButton.visibility = if (pauseVisible) View.VISIBLE else View.GONE
            mindfulPauseButton.setOnClickListener {
                it.hapticTick()
                val currentSecs = prefs.mindfulPauseSeconds(entry.packageName)
                val nextSecs = com.kiosk.launcher.admin.MindfulPausePolicy.cycleNext(currentSecs)
                prefs.setMindfulPauseSeconds(entry.packageName, nextSecs)
                updateMindfulPauseText()
            }

            passwordCheck.buttonTintList = checkTint
            passwordCheck.setOnCheckedChangeListener(null)
            passwordCheck.isChecked = prefs.isAppPasswordRequired(entry.packageName)
            val passwordEnabled = prefs.allowAllApps || prefs.isAllowlistedAnywhere(entry.packageName)
            passwordCheck.isEnabled = passwordEnabled
            passwordCheck.alpha = if (passwordEnabled) 1f else 0.45f
            passwordCheck.setOnCheckedChangeListener { _, checked ->
                prefs.setAppPasswordRequired(entry.packageName, checked)
            }

            val switch = row.findViewById<SwitchMaterial>(R.id.toggleSwitch)
            AppearanceController.applySwitchPalette(switch, palette)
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
                val nextPauseVisible = prefs.allowAllApps || isRowAllowed(entry.packageName)
                mindfulPauseButton.visibility = if (nextPauseVisible) View.VISIBLE else View.GONE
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
        val fmt = SimpleDateFormat("HH:mm", AppearanceController.currentLocale(this))
        policyLog.text = if (events.isEmpty()) {
            getString(R.string.no_policy_events)
        } else {
            events.joinToString("\n") { "${fmt.format(Date(it.time))}  ${it.label}" }
        }
    }

    private fun MaterialAlertDialogBuilder.showThemed(): AlertDialog {
        val dlg = create()
        dlg.setOnShowListener { AppearanceController.applyToDialog(dlg, prefs) }
        dlg.show()
        return dlg
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_UPDATE_VERSION = "update_version_code"
        private const val STATE_ACTIVE_SECTION = "active_section_index"
        private const val INDEX_SECURITY = 0
        private const val INDEX_SYSTEM = 4
    }
}
