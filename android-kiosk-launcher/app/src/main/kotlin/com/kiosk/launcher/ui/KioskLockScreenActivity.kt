package com.kiosk.launcher.ui

import android.animation.ObjectAnimator
import android.app.AlarmManager
import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.TextViewCompat
import com.google.android.material.button.MaterialButton
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppPasswordPolicy
import com.kiosk.launcher.admin.ClipboardGuardPolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.LockUnlockPolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.data.LockScreenConfig
import com.kiosk.launcher.data.LockScreenConfig.LockAccent
import com.kiosk.launcher.data.LockScreenConfig.LockCardStyle
import com.kiosk.launcher.data.LockScreenConfig.LockClockStyle
import com.kiosk.launcher.data.LockScreenConfig.LockCornerStyle
import com.kiosk.launcher.data.LockScreenConfig.LockTheme
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetSize
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetSlot
import com.kiosk.launcher.data.LockScreenConfig.LockWidgetType
import com.kiosk.launcher.data.LockScreenShortcuts
import com.kiosk.launcher.schedule.KioskSchedule
import com.kiosk.launcher.schedule.ScheduleParse
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.service.LockScreenNotificationService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class KioskLockScreenActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper
    private lateinit var apps: InstalledAppsRepository
    private lateinit var focus: SelfImprovementRepository

    private lateinit var lockRoot: View
    private lateinit var lockGlowTop: View
    private lateinit var lockGlowBottom: View
    private lateinit var lockContent: View
    private lateinit var lockStatusPillContainer: View
    private lateinit var lockStatusDot: View
    private lateinit var lockStatusPill: TextView
    private lateinit var lockNotificationBadge: TextView
    private lateinit var lockEmergencyButton: ImageButton
    private lateinit var lockFlashlightButton: ImageButton
    private lateinit var lockCustomizeButton: ImageButton
    private lateinit var lockClockSection: LinearLayout
    private var lockClockRow: View? = null
    private lateinit var lockClock: TextView
    private lateinit var lockClockStacked: View
    private lateinit var lockClockHours: TextView
    private lateinit var lockClockMinutes: TextView
    private lateinit var lockDate: TextView
    private lateinit var lockSecondsTag: TextView
    private var lockSecondsTagStacked: TextView? = null
    private lateinit var lockWidgetsScroll: ScrollView
    private lateinit var lockWidgetsContainer: LinearLayout
    private lateinit var quickDockSection: View
    private lateinit var quickAppsRowsContainer: LinearLayout
    private var lastQuickDockWidthPx = 0
    private lateinit var swipeUnlockHint: TextView
    private lateinit var unlockButton: MaterialButton
    private lateinit var lockPasswordOverlay: View
    private lateinit var lockPasswordBackdrop: View
    private lateinit var lockPasswordCard: View
    private lateinit var lockPasswordTitle: TextView
    private lateinit var lockPasswordHelper: TextView
    private lateinit var lockPasswordInputRow: View
    private lateinit var lockUnlockInput: PinEditText
    private lateinit var lockUnlockShowToggle: MaterialButton
    private lateinit var lockUnlockCharCount: TextView
    private lateinit var lockUnlockError: TextView
    private lateinit var lockUnlockCancel: MaterialButton
    private lateinit var lockUnlockSubmit: MaterialButton

    private var timeReceiver: BroadcastReceiver? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private var latestBatteryIntent: Intent? = null
    private var isPreviewMode = false
    private var unlocking = false
    private var passwordRevealed = false
    private var hasAnimatedLockEntrance = false

    private var swipeDownY = 0f
    private var swipeDownX = 0f
    private var swipeDragging = false
    private var swipeBlockedByWidgetScroll = false
    private var swipeThresholdPx = 0f
    private var swipeStartSlopPx = 0f

    private var torchEnabled = false
    private var torchCameraId: String? = null
    private var torchCallback: CameraManager.TorchCallback? = null
    private var pendingExternalSlotIndex = -1
    private var pendingExternalWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pendingExternalProvider: ComponentName? = null
    private var activeCustomizerSheet: LockScreenCustomizerSheet? = null

    private val notificationCountListener: (Int) -> Unit = { count ->
        runOnUiThread {
            if (!isFinishing && !isDestroyed && ::lockNotificationBadge.isInitialized) {
                renderNotificationBadge(count)
            }
        }
    }

    private val bindExternalWidgetLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val widgetId = pendingExternalWidgetId
            val slotIdx = pendingExternalSlotIndex
            val provider = pendingExternalProvider
            if (result.resultCode == RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && slotIdx in 0..1 && provider != null) {
                continueExternalWidgetConfigure(slotIdx, widgetId, provider)
            } else {
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    ExternalWidgetHostController.deleteWidgetId(this, widgetId)
                }
                clearPendingExternalWidget()
            }
        }

    private val configureExternalWidgetLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val widgetId = pendingExternalWidgetId
            val slotIdx = pendingExternalSlotIndex
            val provider = pendingExternalProvider
            if (result.resultCode == RESULT_OK && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID && slotIdx in 0..1 && provider != null) {
                commitExternalWidget(slotIdx, widgetId, provider)
            } else {
                if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    ExternalWidgetHostController.deleteWidgetId(this, widgetId)
                }
                clearPendingExternalWidget()
            }
        }

    private val handler = Handler(Looper.getMainLooper())
    private val secondTick = object : Runnable {
        override fun run() {
            if (!isShowing || !prefs.lockShowSeconds) return
            renderClock()
            handler.postDelayed(this, 1000L)
        }
    }

    private fun formatNow(pattern: String, date: Date): String =
        SimpleDateFormat(pattern, AppearanceController.currentLocale(this)).format(date)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
        apps = InstalledAppsRepository(this)
        focus = SelfImprovementRepository(this)
        isPreviewMode = intent?.getBooleanExtra(EXTRA_PREVIEW, false) == true

        if (!isPreviewMode && (!prefs.customLockScreenEnabled || prefs.isAdminTemporarilyUnlocked() || !prefs.isKioskActiveNow())) {
            finish()
            return
        }

        configureLockWindow()
        setContentView(R.layout.activity_kiosk_lock_screen)
        setupInsetsAndSystemBars()

        lockRoot = findViewById(R.id.lockRoot)
        lockGlowTop = findViewById(R.id.lockGlowTop)
        lockGlowBottom = findViewById(R.id.lockGlowBottom)
        lockContent = findViewById(R.id.lockContent)
        lockStatusPillContainer = findViewById(R.id.lockStatusPillContainer)
        lockStatusDot = findViewById(R.id.lockStatusDot)
        lockStatusPill = findViewById(R.id.lockStatusPill)
        lockNotificationBadge = findViewById(R.id.lockNotificationBadge)
        lockEmergencyButton = findViewById(R.id.lockEmergencyButton)
        lockFlashlightButton = findViewById(R.id.lockFlashlightButton)
        lockCustomizeButton = findViewById(R.id.lockCustomizeButton)
        lockClockSection = findViewById(R.id.lockClockSection)
        lockClockRow = findViewById(R.id.lockClockRow)
        lockClock = findViewById(R.id.lockClock)
        lockClockStacked = findViewById(R.id.lockClockStacked)
        lockClockHours = findViewById(R.id.lockClockHours)
        lockClockMinutes = findViewById(R.id.lockClockMinutes)
        lockDate = findViewById(R.id.lockDate)
        lockSecondsTag = findViewById(R.id.lockSecondsTag)
        lockSecondsTagStacked = findViewById(R.id.lockSecondsTagStacked)
        lockWidgetsScroll = findViewById(R.id.lockWidgetsScroll)
        lockWidgetsContainer = findViewById(R.id.lockWidgetsContainer)
        quickDockSection = findViewById(R.id.quickDockSection)
        quickAppsRowsContainer = findViewById(R.id.quickAppsRowsContainer)
        swipeUnlockHint = findViewById(R.id.swipeUnlockHint)
        unlockButton = findViewById(R.id.unlockButton)
        lockPasswordOverlay = findViewById(R.id.lockPasswordOverlay)
        lockPasswordBackdrop = findViewById(R.id.lockPasswordBackdrop)
        lockPasswordCard = findViewById(R.id.lockPasswordCard)
        lockPasswordTitle = findViewById(R.id.lockPasswordTitle)
        lockPasswordHelper = findViewById(R.id.lockPasswordHelper)
        lockPasswordInputRow = findViewById(R.id.lockPasswordInputRow)
        lockUnlockInput = findViewById(R.id.lockUnlockInput)
        lockUnlockShowToggle = findViewById(R.id.lockUnlockShowToggle)
        lockUnlockCharCount = findViewById(R.id.lockUnlockCharCount)
        lockUnlockError = findViewById(R.id.lockUnlockError)
        lockUnlockCancel = findViewById(R.id.lockUnlockCancel)
        lockUnlockSubmit = findViewById(R.id.lockUnlockSubmit)

        swipeThresholdPx = dp(76).toFloat()
        swipeStartSlopPx = dp(20).toFloat()

        applyResponsiveMaxWidth(lockContent, R.dimen.launcher_max_content_width)
        applyResponsiveMaxWidth(lockPasswordCard, R.dimen.lock_card_max_width)
        setupLockPasswordOverlay()

        unlockButton.setOnClickListener {
            unlockToLauncher()
        }

        lockEmergencyButton.setOnClickListener {
            openEmergencyDialer()
        }

        lockFlashlightButton.setOnClickListener {
            toggleFlashlight()
        }

        lockCustomizeButton.setOnClickListener {
            openCustomizer()
        }

        initFlashlight()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::lockPasswordOverlay.isInitialized && lockPasswordOverlay.visibility == View.VISIBLE) {
                    hideLockPasswordOverlay()
                    return
                }
                if (isPreviewMode) finish()
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isPreviewMode = intent.getBooleanExtra(EXTRA_PREVIEW, false)
        unlocking = false
    }

    override fun onStart() {
        super.onStart()
        isShowing = true
        registerReceivers()
        ExternalWidgetHostController.startListening(this)
        LockScreenNotificationService.addCountListener(notificationCountListener)
        if (::lockNotificationBadge.isInitialized) {
            renderNotificationBadge(LockScreenNotificationService.currentCount())
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isPreviewMode && (!prefs.customLockScreenEnabled || prefs.isAdminTemporarilyUnlocked() || !prefs.isKioskActiveNow())) {
            finish()
            return
        }
        unlocking = false
        isShowing = true
        syncSystemBars()
        AppearanceController.applyButtonStyle(findViewById(android.R.id.content), prefs.buttonStyle)
        if (!isPreviewMode) {
            policy.setTemporaryStatusBarDisabled(true)
        }
        latestBatteryIntent = runCatching {
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        renderLockScreen()
        if (!hasAnimatedLockEntrance) {
            hasAnimatedLockEntrance = true
            lockContent.post { playLockEntrance() }
        }
        restartSecondTicker()
    }

    private fun lockEntranceViews(): List<View> = listOf(
        lockStatusPillContainer,
        lockClockSection,
        lockWidgetsScroll,
        quickDockSection,
        swipeUnlockHint,
        unlockButton
    )

    private fun playLockEntrance() {
        animateEntrance3D(lockEntranceViews(), baseDelayMs = 38L)
    }

    private fun settleLockEntranceImmediately() {
        if (!::lockStatusPillContainer.isInitialized) return
        lockEntranceViews().forEach { v ->
            v.animate().cancel()
            v.alpha = 1f
            v.translationY = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) syncSystemBars()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(secondTick)
        settleLockEntranceImmediately()
        if (!isPreviewMode) {
            policy.setTemporaryStatusBarDisabled(false)
        }
    }

    override fun onStop() {
        super.onStop()
        isShowing = false
        hasAnimatedLockEntrance = false
        handler.removeCallbacks(secondTick)
        unregisterReceivers()
        LockScreenNotificationService.removeCountListener(notificationCountListener)
        ExternalWidgetHostController.stopListening(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && ::lockContent.isInitialized) {
            lockContent.setRenderEffect(null)
        }
        torchCallback?.let { cb ->
            runCatching { getSystemService(CameraManager::class.java)?.unregisterTorchCallback(cb) }
        }
        torchCallback = null
        activeCustomizerSheet = null
        isShowing = false
        handler.removeCallbacks(secondTick)
        unregisterReceivers()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!::lockContent.isInitialized || unlocking) {
            return super.dispatchTouchEvent(ev)
        }
        if (::lockPasswordOverlay.isInitialized && lockPasswordOverlay.visibility == View.VISIBLE) {
            return super.dispatchTouchEvent(ev)
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeDownY = ev.rawY
                swipeDownX = ev.rawX
                swipeDragging = false
                swipeBlockedByWidgetScroll = isTouchInsideScrollableWidgets(ev.rawX, ev.rawY)
            }
            MotionEvent.ACTION_MOVE -> {
                if (swipeBlockedByWidgetScroll) {
                    return super.dispatchTouchEvent(ev)
                }
                val dy = ev.rawY - swipeDownY
                val dx = ev.rawX - swipeDownX
                if (!swipeDragging && dy < -swipeStartSlopPx && abs(dy) > abs(dx) * 1.35f) {
                    swipeDragging = true
                    settleLockEntranceImmediately()
                }
                if (swipeDragging) {
                    lockContent.translationY = dy.coerceAtMost(0f)
                    lockContent.alpha = (1f - (abs(dy) / (swipeThresholdPx * 2.2f))).coerceIn(0.35f, 1f)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                swipeBlockedByWidgetScroll = false
                if (swipeDragging) {
                    val dy = ev.rawY - swipeDownY
                    swipeDragging = false
                    if (ev.actionMasked == MotionEvent.ACTION_UP && dy <= -swipeThresholdPx) {
                        lockContent.hapticConfirm()
                        unlockToLauncher()
                    } else {
                        if (isReducedMotionEnabled()) {
                            lockContent.translationY = 0f
                            lockContent.alpha = 1f
                        } else {
                            lockContent.animate()
                                .translationY(0f)
                                .alpha(1f)
                                .setDuration(180L)
                                .start()
                        }
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun isTouchInsideScrollableWidgets(rawX: Float, rawY: Float): Boolean {
        if (!::lockWidgetsScroll.isInitialized) return false
        val canScroll = lockWidgetsScroll.canScrollVertically(1) || lockWidgetsScroll.canScrollVertically(-1)
        if (!canScroll) return false
        val rect = Rect()
        lockWidgetsScroll.getGlobalVisibleRect(rect)
        return rect.contains(rawX.toInt(), rawY.toInt())
    }

    private fun openCustomizer() {
        val launchSheet = {
            val sheet = LockScreenCustomizerSheet(
                context = this,
                prefs = prefs,
                onChanged = {
                    renderLockScreen()
                    restartSecondTicker()
                },
                onPickExternalWidget = { slotIndex, provider ->
                    beginExternalWidgetBind(slotIndex, provider)
                }
            )
            activeCustomizerSheet = sheet
            sheet.show()
        }
        if (isPreviewMode) {
            launchSheet()
        } else if (prefs.isDigitalDetoxActive()) {
            val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs())
            Toast.makeText(
                this,
                getString(R.string.detox_admin_locked_toast_fmt, remaining),
                Toast.LENGTH_LONG
            ).show()
        } else {
            PinGate.prompt(this, getString(R.string.pin_title_admin)) {
                launchSheet()
            }
        }
    }

    private fun restartSecondTicker() {
        handler.removeCallbacks(secondTick)
        if (isShowing && prefs.lockShowSeconds) {
            handler.postDelayed(secondTick, 1000L)
        }
    }

    private fun configureLockWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        if (prefs.keyguardDisabled && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun setupInsetsAndSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        syncSystemBars()
        val root = findViewById<View>(R.id.lockRoot)
        val content = findViewById<View>(R.id.lockContent)
        val overlay = findViewById<View>(R.id.lockPasswordOverlay)
        val baseLeft = content.paddingLeft
        val baseTop = content.paddingTop
        val baseRight = content.paddingRight
        val baseBottom = content.paddingBottom
        val overlayPad = dp(20)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val status = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())
            val nav = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            content.setPadding(
                baseLeft + maxOf(cutout.left, nav.left),
                baseTop + maxOf(cutout.top, status.top),
                baseRight + maxOf(cutout.right, nav.right),
                baseBottom + maxOf(cutout.bottom, nav.bottom)
            )
            overlay.setPadding(
                overlayPad + maxOf(cutout.left, nav.left),
                overlayPad + maxOf(cutout.top, status.top),
                overlayPad + maxOf(cutout.right, nav.right),
                overlayPad + maxOf(cutout.bottom, maxOf(nav.bottom, ime.bottom))
            )
            insets
        }
    }

    private fun syncSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun renderLockScreen() {
        applyVisualTheme()
        renderClock()
        renderWidgets()
        renderQuickLaunchDock()
    }

    private fun applyVisualTheme() {
        val theme = LockTheme.fromId(prefs.lockTheme)
        val accent = LockAccent.fromId(prefs.lockAccent)
        val panicActive = prefs.isPanicLocked()

        val amoledLayer = prefs.amoledEnabled && AppearanceController.isEffectiveDark(this, prefs)
        lockRoot.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (amoledLayer) {
                intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF050505.toInt())
            } else {
                intArrayOf(theme.startArgb, theme.centerArgb, theme.endArgb)
            }
        )

        lockGlowTop.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(170).toFloat()
            colors = intArrayOf(if (amoledLayer) Color.TRANSPARENT else theme.glowTopArgb, Color.TRANSPARENT)
        }
        lockGlowBottom.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(160).toFloat()
            colors = intArrayOf(if (amoledLayer) Color.TRANSPARENT else theme.glowBottomArgb, Color.TRANSPARENT)
        }

        val dotColor = if (panicActive) 0xFFF87171.toInt() else accent.colorArgb
        lockStatusDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(dotColor)
        }
        lockStatusPill.setText(if (panicActive) R.string.lock_pill_panic else R.string.lock_pill_active)
        lockStatusPillContainer.background = GradientDrawable().apply {
            cornerRadius = dp(999).toFloat()
            setColor(0x1EFFFFFF)
            setStroke(dp(1), withAlpha(dotColor, 0x66))
        }

        lockEmergencyButton.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x1EFFFFFF)
            setStroke(dp(1), 0x45FCA5A5)
        }
        renderFlashlightButton()

        lockCustomizeButton.visibility =
            if (prefs.lockShowCustomizeButton || isPreviewMode) View.VISIBLE else View.GONE
        lockCustomizeButton.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0x1EFFFFFF)
            setStroke(dp(1), 0x3DFFFFFF)
        }
        renderNotificationBadge(LockScreenNotificationService.currentCount())

        val unlockBg = withAlpha(accent.colorArgb, 0x26)
        val unlockInk = LockScreenConfig.contrastingInkFor(
            LockScreenConfig.compositeOver(unlockBg, theme.endArgb)
        )
        unlockButton.backgroundTintList = ColorStateList.valueOf(unlockBg)
        unlockButton.strokeColor = ColorStateList.valueOf(withAlpha(accent.colorArgb, 0x70))
        unlockButton.setTextColor(unlockInk)
        unlockButton.iconTint = ColorStateList.valueOf(unlockInk)

        val unlockMode = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode)
        swipeUnlockHint.setText(
            when (unlockMode) {
                LockUnlockPolicy.MODE_PIN -> R.string.lock_swipe_unlock_pin_hint
                LockUnlockPolicy.MODE_PASSWORD -> R.string.lock_swipe_unlock_password_hint
                else -> R.string.lock_swipe_unlock_hint
            }
        )

        lockPasswordCard.background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setColor(0xEB0F172A.toInt())
            setStroke(dp(1), withAlpha(accent.colorArgb, 0x66))
        }
        lockPasswordInputRow.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0x1EFFFFFF)
            setStroke(dp(1), 0x45FFFFFF)
        }
        lockUnlockShowToggle.setTextColor(accent.colorArgb)
        val submitInk = LockScreenConfig.contrastingInkFor(accent.colorArgb)
        lockUnlockSubmit.backgroundTintList = ColorStateList.valueOf(accent.colorArgb)
        lockUnlockSubmit.setTextColor(submitInk)
        lockUnlockSubmit.iconTint = ColorStateList.valueOf(submitInk)
    }

    private fun renderClock() {
        val now = Date()
        val accent = LockAccent.fromId(prefs.lockAccent)
        val style = LockClockStyle.fromId(prefs.lockClockStyle)
        val use24 = prefs.lockClock24Hour
        val showSeconds = prefs.lockShowSeconds
        val timePattern = when {
            use24 && showSeconds -> "HH:mm:ss"
            use24 -> "HH:mm"
            showSeconds -> "hh:mm:ss"
            else -> "hh:mm"
        }

        // Always keep the small detached seconds tags hidden; seconds are rendered inline at matching size.
        lockSecondsTag.visibility = View.GONE
        lockSecondsTagStacked?.visibility = View.GONE

        if (style == LockClockStyle.STACKED) {
            lockClockSection.gravity = Gravity.CENTER_HORIZONTAL
            lockClockRow?.visibility = View.GONE
            lockClockStacked.visibility = View.VISIBLE
            UiTypography.applyClockStyle(lockClockHours, LockClockStyle.STACKED)
            UiTypography.applyClockStyle(lockClockMinutes, LockClockStyle.STACKED)
            lockClockHours.text = formatNow(if (use24) "HH" else "hh", now)
            lockClockMinutes.text = formatNow(if (showSeconds) "mm:ss" else "mm", now)
            lockClockMinutes.setTextColor(accent.colorArgb)
            applyClockAutoSize(lockClockHours, maxSp = 58)
            applyClockAutoSize(lockClockMinutes, maxSp = 58)
        } else {
            lockClockStacked.visibility = View.GONE
            lockClockRow?.visibility = View.VISIBLE
            lockClock.visibility = View.VISIBLE

            val baseTime = formatNow(timePattern, now)
            UiTypography.applyClockStyle(lockClock, style)
            if (style == LockClockStyle.COMPACT) {
                lockClockSection.gravity = Gravity.START
                (lockClockRow as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                lockClock.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                lockClock.setTextColor(Color.WHITE)
                lockClock.text = baseTime
                applyClockAutoSize(lockClock, maxSp = 46)
            } else {
                lockClockSection.gravity = Gravity.CENTER_HORIZONTAL
                (lockClockRow as? LinearLayout)?.gravity = Gravity.CENTER
                lockClock.gravity = Gravity.CENTER
                val maxSp = when (style) {
                    LockClockStyle.RETRO -> {
                        lockClock.setTextColor(accent.colorArgb)
                        lockClock.text = baseTime
                        56
                    }
                    LockClockStyle.TECH_MONO -> {
                        lockClock.setTextColor(Color.WHITE)
                        lockClock.text = "[$baseTime]"
                        54
                    }
                    LockClockStyle.SERIF, LockClockStyle.GEOMETRIC, LockClockStyle.BOLD -> {
                        lockClock.setTextColor(Color.WHITE)
                        lockClock.text = baseTime
                        62
                    }
                    else -> { // EDITORIAL
                        lockClock.setTextColor(Color.WHITE)
                        lockClock.text = baseTime
                        66
                    }
                }
                applyClockAutoSize(lockClock, maxSp = maxSp)
            }
        }

        lockDate.text = formatNow("EEEE, d MMMM", now)
    }

    private fun applyClockAutoSize(view: TextView, maxSp: Int) {
        view.maxLines = 1
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
            view,
            24,
            maxSp,
            2,
            TypedValue.COMPLEX_UNIT_SP
        )
    }

    private fun renderWidgets() {
        lockWidgetsContainer.removeAllViews()
        val slots = prefs.lockWidgetSlots()
        val rows = LockScreenConfig.buildWidgetRows(slots)
        if (rows.isEmpty()) return

        val accent = LockAccent.fromId(prefs.lockAccent)
        val inflater = LayoutInflater.from(this)

        rows.forEachIndexed { rowIndex, rowSlots ->
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = if (rowIndex == 0) 0 else dp(10)
                }
            }

            if (rowSlots.size == 2) {
                rowSlots.forEachIndexed { colIndex, slot ->
                    val card = inflater.inflate(R.layout.item_lock_widget_card, rowView, false)
                    card.layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    ).apply {
                        if (colIndex == 1) marginStart = dp(10)
                    }
                    bindWidgetCard(card, slot, accent)
                    rowView.addView(card)
                }
            } else {
                val slot = rowSlots.first()
                val card = inflater.inflate(R.layout.item_lock_widget_card, rowView, false)
                if (slot.size.spanColumns == 1) {
                    // Single Small widget preserves its exact 50% width so Small size stays consistent.
                    card.layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        1f
                    )
                    bindWidgetCard(card, slot, accent)
                    rowView.addView(card)
                    rowView.addView(Space(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            1f
                        ).apply { marginStart = dp(10) }
                    })
                } else {
                    card.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    bindWidgetCard(card, slot, accent)
                    rowView.addView(card)
                }
            }
            lockWidgetsContainer.addView(rowView)
        }
    }

    private fun bindWidgetCard(card: View, slot: LockWidgetSlot, accent: LockAccent) {
        val root = card.findViewById<LinearLayout>(R.id.widgetCardRoot)
        val icon = card.findViewById<ImageView>(R.id.widgetIcon)
        val title = card.findViewById<TextView>(R.id.widgetTitle)
        val badge = card.findViewById<TextView>(R.id.widgetBadge)
        val value = card.findViewById<TextView>(R.id.widgetValue)
        val detail = card.findViewById<TextView>(R.id.widgetDetail)
        val progress = card.findViewById<ProgressBar>(R.id.widgetProgress)
        val footer = card.findViewById<TextView>(R.id.widgetFooter)

        root.background = buildCardDrawable()
        root.minimumHeight = dp(slot.size.minHeightDp)
        val pad = dp(
            when (slot.size) {
                LockWidgetSize.SMALL -> 11
                LockWidgetSize.MEDIUM -> 14
                LockWidgetSize.LARGE -> 16
            }
        )
        root.setPadding(pad, pad, pad, pad)

        icon.setImageResource(LockScreenCustomizerSheet.widgetIconRes(slot.type))
        icon.imageTintList = ColorStateList.valueOf(accent.colorArgb)
        title.setText(LockScreenCustomizerSheet.widgetTitleRes(slot.type))
        title.textSize = if (slot.size == LockWidgetSize.SMALL) 9.5f else 10f
        title.maxLines = 2
        badge.textSize = if (slot.size == LockWidgetSize.SMALL) 9f else 9.5f

        value.textSize = when (slot.size) {
            LockWidgetSize.SMALL -> 14.5f
            LockWidgetSize.MEDIUM -> 18f
            LockWidgetSize.LARGE -> 21f
        }
        value.maxLines = when (slot.size) {
            LockWidgetSize.SMALL ->
                if (slot.type == LockWidgetType.NOTE || slot.type == LockWidgetType.GOALS) 4 else 2
            LockWidgetSize.MEDIUM -> if (slot.type == LockWidgetType.NOTE) 2 else 1
            LockWidgetSize.LARGE -> if (slot.type == LockWidgetType.NOTE) 4 else 2
        }
        detail.textSize = if (slot.size == LockWidgetSize.SMALL) 11f else 12f
        detail.maxLines = when (slot.size) {
            LockWidgetSize.SMALL -> if (slot.type == LockWidgetType.NOTE) 4 else 3
            LockWidgetSize.MEDIUM -> 2
            LockWidgetSize.LARGE -> 3
        }

        val mediaControls = card.findViewById<View>(R.id.widgetMediaControls)
        val mediaPrev = card.findViewById<ImageButton>(R.id.widgetMediaPrev)
        val mediaPlayPause = card.findViewById<ImageButton>(R.id.widgetMediaPlayPause)
        val mediaNext = card.findViewById<ImageButton>(R.id.widgetMediaNext)
        val externalContainer = card.findViewById<FrameLayout>(R.id.widgetExternalContainer)
        val bottomSpacer = card.findViewById<View>(R.id.widgetBottomSpacer)

        value.visibility = View.VISIBLE
        detail.visibility = View.VISIBLE
        mediaControls.visibility = View.GONE
        externalContainer.visibility = View.GONE
        externalContainer.removeAllViews()
        bottomSpacer.visibility = View.VISIBLE
        badge.visibility = View.GONE
        progress.visibility = View.GONE
        footer.visibility = View.GONE

        fun showBadge(text: String, color: Int = accent.colorArgb) {
            badge.visibility = View.VISIBLE
            badge.text = text
            badge.setTextColor(color)
            badge.background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(withAlpha(color, 0x26))
                setStroke(dp(1), withAlpha(color, 0x55))
            }
        }

        fun showProgress(percent: Int, color: Int = accent.colorArgb) {
            progress.visibility = View.VISIBLE
            progress.progress = percent.coerceIn(0, 100)
            styleProgressBar(progress, color)
        }

        fun showFooter(text: String) {
            if (text.isBlank()) return
            footer.visibility = View.VISIBLE
            footer.text = text
        }

        var customClickHandler: (() -> Unit)? = null

        when (slot.type) {
            LockWidgetType.BATTERY -> bindBatteryWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.STREAK -> bindStreakWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.HABITS -> bindHabitsWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.TASKS -> bindTasksWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.FOCUS -> bindFocusWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.GOALS -> bindGoalsWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.SCHEDULE -> bindScheduleWidget(slot.size, value, detail, ::showBadge, ::showFooter)
            LockWidgetType.SHIELD -> bindShieldWidget(slot.size, value, detail, ::showBadge, ::showFooter)
            LockWidgetType.NOTE -> bindNoteWidget(slot.size, value, detail, ::showFooter)
            LockWidgetType.DETOX -> bindDetoxWidget(slot.size, value, detail, ::showBadge, ::showProgress, ::showFooter)
            LockWidgetType.ALARM_SCHEDULE -> bindAlarmScheduleWidget(slot.size, value, detail, ::showBadge, ::showFooter)
            LockWidgetType.MEDIA -> {
                customClickHandler = bindMediaWidget(
                    value, detail, mediaControls, mediaPrev, mediaPlayPause, mediaNext, ::showBadge
                )
            }
            LockWidgetType.THIRD_PARTY_1 -> {
                customClickHandler = bindExternalWidget(
                    slotIndex = 0,
                    size = slot.size,
                    value = value,
                    detail = detail,
                    externalContainer = externalContainer,
                    bottomSpacer = bottomSpacer,
                    showBadge = ::showBadge
                )
            }
            LockWidgetType.THIRD_PARTY_2 -> {
                customClickHandler = bindExternalWidget(
                    slotIndex = 1,
                    size = slot.size,
                    value = value,
                    detail = detail,
                    externalContainer = externalContainer,
                    bottomSpacer = bottomSpacer,
                    showBadge = ::showBadge
                )
            }
        }

        root.setOnClickListener { view ->
            if (!isReducedMotionEnabled()) {
                view.animate()
                    .scaleX(0.97f)
                    .scaleY(0.97f)
                    .setDuration(75L)
                    .withEndAction {
                        view.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
                    }
                    .start()
            }
            val custom = customClickHandler
            if (custom != null) {
                custom()
            } else if (isPreviewMode) {
                openCustomizer()
            }
        }
    }

    private fun bindBatteryWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val info = readBatteryInfo(latestBatteryIntent)
        if (info.percent >= 0) {
            value.text = "${info.percent}%"
            detail.setText(if (info.charging) R.string.lock_battery_charging else R.string.lock_battery_discharging)
            showBadge(if (info.charging) getString(R.string.lock_badge_charging) else getString(R.string.lock_badge_ready))
            showProgress(info.percent)
            if (size == LockWidgetSize.LARGE) {
                val pluggedLabel = info.sourceLabel.ifBlank { getString(R.string.lock_battery_source_battery) }
                showFooter(getString(R.string.lock_battery_footer_fmt, pluggedLabel, info.tempC))
            }
        } else {
            value.setText(R.string.lock_battery_unknown)
            detail.setText(R.string.lock_battery_discharging)
        }
    }

    private fun bindStreakWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val streak = prefs.streak
        val best = prefs.bestStreak
        val loggedToday = prefs.lastCleanDay == prefs.today()
        val urges = focus.urgeVictories
        value.text = getString(R.string.lock_widget_streak_value_fmt, streak)
        detail.text = getString(R.string.lock_widget_streak_best_urges_fmt, best, urges)
        showBadge(getString(if (loggedToday) R.string.lock_badge_logged else R.string.lock_badge_today))
        val nextMilestone = when {
            streak < 7 -> 7
            streak < 30 -> 30
            streak < 90 -> 90
            else -> 365
        }
        val pct = ((streak * 100f) / nextMilestone).toInt().coerceIn(0, 100)
        if (size != LockWidgetSize.SMALL) {
            showProgress(pct)
        }
        if (size == LockWidgetSize.LARGE) {
            showFooter(getString(R.string.lock_streak_milestone_fmt, streak, nextMilestone))
        }
    }

    private fun bindHabitsWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val allHabits = focus.habits()
        val progress = focus.todayHabitProgress()
        val today = focus.today()
        val pct = if (progress.total > 0) (progress.completed * 100) / progress.total else 0

        if (progress.total == 0) {
            value.setText(R.string.lock_habits_none_value)
            detail.setText(R.string.lock_habits_none_detail)
            return
        }
        value.text = getString(R.string.lock_habits_value_fmt, progress.completed, progress.total)
        val pending = allHabits.filter { !it.days.contains(today) }
        detail.text = if (pending.isEmpty()) {
            getString(R.string.lock_habits_all_done)
        } else {
            getString(R.string.lock_habits_next_fmt, pending.first().title)
        }
        showBadge("$pct%")
        showProgress(pct)
        if (size == LockWidgetSize.LARGE && pending.size > 1) {
            showFooter(pending.drop(1).take(2).joinToString(" · ") { it.title })
        }
    }

    private fun bindTasksWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val all = focus.tasks()
        val active = all.filter { !it.done }
        val completed = all.size - active.size
        val pct = if (all.isNotEmpty()) (completed * 100) / all.size else 0

        if (all.isEmpty()) {
            value.setText(R.string.lock_tasks_none_value)
            detail.setText(R.string.lock_tasks_none_detail)
            return
        }
        value.text = getString(R.string.lock_tasks_open_fmt, active.size)
        val prioritized = active.sortedBy {
            when (it.priority) {
                TaskPriorities.HIGH -> 0
                TaskPriorities.MEDIUM -> 1
                else -> 2
            }
        }
        val topTask = prioritized.firstOrNull()
        detail.text = if (topTask == null) {
            getString(R.string.lock_tasks_all_done)
        } else if (topTask.dueTime.isNotBlank()) {
            "${topTask.title} · ${topTask.dueTime}"
        } else {
            topTask.title
        }
        val highCount = active.count { it.priority == TaskPriorities.HIGH }
        if (highCount > 0) {
            showBadge(getString(R.string.lock_tasks_high_badge_fmt, highCount))
        } else {
            showBadge("$completed/${all.size}")
        }
        if (size != LockWidgetSize.SMALL) showProgress(pct)
        if (size == LockWidgetSize.LARGE && prioritized.size > 1) {
            showFooter(prioritized.drop(1).take(2).joinToString(" · ") { it.title })
        }
    }

    private fun bindFocusWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val active = com.kiosk.launcher.selfimprovement.ActiveFocusSession.load(prefs)
        if (active != null) {
            val nowElapsed = android.os.SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val ms = if (active.isFlowtime) active.elapsedMs(nowElapsed, nowWall)
            else active.remainingMs(nowElapsed, nowWall)
            val pct = (active.progressFraction(nowElapsed, nowWall) * 100f).toInt().coerceIn(0, 100)
            value.text = com.kiosk.launcher.selfimprovement.ActiveFocusSession.formatClock(ms)
            detail.text = active.intention.ifBlank {
                getString(if (active.running) R.string.focus_notif_focusing else R.string.focus_notif_paused)
            }
            showBadge(getString(if (active.running) R.string.lock_focus_live_badge else R.string.focus_notif_paused))
            showProgress(pct)
            if (size == LockWidgetSize.LARGE) {
                showFooter(getString(R.string.focus_minutes_today_fmt, focus.todayFocusMinutes()))
            }
            return
        }

        val minutes = focus.todayFocusMinutes()
        val sessions = focus.todayFocusSessionsCount()
        val dailyTarget = 60
        val pct = ((minutes * 100f) / dailyTarget).toInt().coerceIn(0, 100)

        value.text = getString(R.string.lock_focus_minutes_fmt, minutes)
        detail.text = getString(R.string.lock_focus_sessions_fmt, sessions)
        showBadge("${pct}%")
        showProgress(pct)
        if (size == LockWidgetSize.LARGE) {
            showFooter(
                if (minutes >= dailyTarget) getString(R.string.lock_focus_goal_met)
                else getString(R.string.lock_focus_goal_remaining_fmt, dailyTarget - minutes)
            )
        }
    }

    private fun bindGoalsWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val goals = focus.goals()
        val avgProgress = focus.goalProgress()
        if (goals.isEmpty()) {
            value.setText(R.string.lock_goals_none_value)
            detail.setText(R.string.lock_goals_none_detail)
            return
        }
        val topGoal = goals.first()
        value.text = topGoal.title
        val doneMilestones = topGoal.milestones.count { it.done }
        detail.text = if (topGoal.milestones.isNotEmpty()) {
            getString(R.string.lock_goals_milestones_fmt, doneMilestones, topGoal.milestones.size)
        } else {
            getString(R.string.lock_goals_count_fmt, goals.size)
        }
        showBadge("${topGoal.progressPercent}%")
        showProgress(if (topGoal.milestones.isNotEmpty()) topGoal.progressPercent else avgProgress)
        if (size == LockWidgetSize.LARGE && topGoal.targetDate.isNotBlank()) {
            showFooter(getString(R.string.goal_target_fmt, topGoal.targetDate))
        }
    }

    private fun bindScheduleWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (!prefs.scheduleEnabled) {
            value.setText(R.string.lock_schedule_always_on)
            detail.text = getString(R.string.lock_schedule_apps_fmt, prefs.allowedPackagesNow(now).size)
            showBadge(getString(R.string.lock_badge_24_7))
            return
        }
        val active = prefs.isWithinKioskHours(now)
        value.setText(if (active) R.string.lock_schedule_kiosk_hours else R.string.lock_schedule_normal_hours)
        val parsed = prefs.scheduleWindowsParsed() as? ScheduleParse.Parsed
        val nextFlip = parsed?.let { KioskSchedule.nextChangeAt(it.windows, now) }
        detail.text = if (nextFlip != null) {
            val formatted = formatNow(if (prefs.lockClock24Hour) "HH:mm" else "h:mm a", Date(nextFlip))
            getString(R.string.lock_schedule_next_flip_fmt, formatted)
        } else {
            getString(R.string.lock_schedule_no_flip)
        }
        showBadge(getString(if (active) R.string.lock_badge_active else R.string.lock_badge_paused))
        if (size == LockWidgetSize.LARGE) {
            showFooter(getString(R.string.lock_schedule_apps_fmt, prefs.allowedPackagesNow(now).size))
        }
    }

    private fun bindShieldWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val owner = policy.isDeviceOwner
        val warnings = prefs.tamperWarningsCount
        val protectedCount = prefs.passwordProtectedPackages().size
        value.setText(if (owner) R.string.lock_shield_enforced else R.string.lock_shield_preview)
        detail.text = getString(R.string.lock_shield_detail_fmt, protectedCount, warnings)
        showBadge(getString(if (owner) R.string.lock_badge_owner else R.string.lock_badge_preview))
        if (size == LockWidgetSize.LARGE) {
            val guardState = getString(
                if (prefs.guardEnabled) R.string.lock_shield_guard_on else R.string.lock_shield_guard_off
            )
            val browserState = getString(
                if (prefs.blockShortFormFeeds) R.string.lock_shield_feeds_blocked else R.string.lock_shield_feeds_open
            )
            showFooter("$guardState · $browserState")
        }
    }

    private fun bindNoteWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showFooter: (String) -> Unit
    ) {
        val customNote = prefs.lockScreenNote
        val why = focus.whyIStarted
        val content = customNote.ifBlank { why }.ifBlank { getString(R.string.lock_widget_note_default) }
        if (size == LockWidgetSize.SMALL) {
            value.text = content
            detail.setText(if (customNote.isNotBlank()) R.string.lock_note_label else R.string.lock_widget_note_title_card)
        } else {
            value.setText(if (customNote.isNotBlank()) R.string.lock_note_label else R.string.lock_widget_note_title_card)
            detail.text = content
            if (size == LockWidgetSize.LARGE && customNote.isNotBlank() && why.isNotBlank() && why != customNote) {
                showFooter(why)
            }
        }
    }

    private fun bindDetoxWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showProgress: (Int) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        if (prefs.isDigitalDetoxActive(now)) {
            val remainingMs = prefs.digitalDetoxRemainingMs(now)
            value.text = DigitalDetoxPolicy.formatRemaining(remainingMs)
            detail.setText(R.string.lock_detox_active_detail)
            showBadge(getString(R.string.lock_badge_active))
            val startedMs = prefs.digitalDetoxStartedMs
            val untilMs = prefs.digitalDetoxUntilMs
            if (startedMs > 0L && untilMs > startedMs && size != LockWidgetSize.SMALL) {
                showProgress(DigitalDetoxPolicy.elapsedPercent(startedMs, untilMs, now))
            }
            if (size == LockWidgetSize.LARGE) {
                showFooter(
                    getString(
                        R.string.lock_detox_footer_fmt,
                        DigitalDetoxPolicy.formatDurationShort(prefs.digitalDetoxDurationMinutes)
                    )
                )
            }
        } else {
            val formattedDuration = DigitalDetoxPolicy.formatDurationShort(prefs.digitalDetoxDurationMinutes)
            value.text = formattedDuration
            detail.setText(R.string.lock_detox_ready_detail)
            showBadge(getString(R.string.lock_badge_ready))
            if (size == LockWidgetSize.LARGE) {
                showFooter(getString(R.string.lock_detox_footer_fmt, formattedDuration))
            }
        }
    }

    private fun bindAlarmScheduleWidget(
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        showBadge: (String) -> Unit,
        showFooter: (String) -> Unit
    ) {
        val now = System.currentTimeMillis()
        val alarmManager = getSystemService(AlarmManager::class.java)
        val nextAlarm = runCatching { alarmManager?.nextAlarmClock }.getOrNull()
        val pattern = if (prefs.lockClock24Hour) "EEE HH:mm" else "EEE h:mm a"

        if (nextAlarm != null && nextAlarm.triggerTime > now) {
            value.text = formatNow(pattern, Date(nextAlarm.triggerTime))
            val deltaMin = ((nextAlarm.triggerTime - now) / 60_000L).coerceAtLeast(1L)
            showBadge(formatCompactCountdown(deltaMin))
        } else {
            value.setText(R.string.lock_alarm_none_value)
            showBadge(getString(R.string.lock_badge_ready))
        }

        if (prefs.scheduleEnabled) {
            val parsed = prefs.scheduleWindowsParsed() as? ScheduleParse.Parsed
            val nextFlip = parsed?.let { KioskSchedule.nextChangeAt(it.windows, now) }
            if (nextFlip != null && nextFlip > now) {
                val flipMin = ((nextFlip - now) / 60_000L).coerceAtLeast(1L)
                val label = formatNow(if (prefs.lockClock24Hour) "HH:mm" else "h:mm a", Date(nextFlip))
                detail.text = getString(R.string.lock_alarm_schedule_flip_fmt, label, formatCompactCountdown(flipMin))
            } else {
                detail.setText(R.string.lock_schedule_no_flip)
            }
        } else {
            detail.setText(R.string.lock_schedule_always_on)
        }

        if (size == LockWidgetSize.LARGE && prefs.scheduleEnabled) {
            showFooter(getString(R.string.lock_schedule_apps_fmt, prefs.allowedPackagesNow(now).size))
        }
    }

    private fun formatCompactCountdown(totalMinutes: Long): String {
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val mins = totalMinutes % 60L
        return when {
            days > 0L -> getString(R.string.lock_countdown_d_h_fmt, days, hours)
            hours > 0L -> getString(R.string.lock_countdown_h_m_fmt, hours, mins)
            else -> getString(R.string.lock_countdown_m_fmt, mins)
        }
    }

    private fun bindMediaWidget(
        value: TextView,
        detail: TextView,
        controlsRow: View,
        prevBtn: ImageButton,
        playPauseBtn: ImageButton,
        nextBtn: ImageButton,
        showBadge: (String) -> Unit
    ): (() -> Unit)? {
        if (!LockScreenNotificationService.isAccessGranted(this)) {
            value.setText(R.string.lock_media_access_needed_title)
            detail.setText(R.string.lock_media_access_needed_desc)
            showBadge(getString(R.string.lock_media_badge_setup))
            return {
                runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            }
        }
        val controller = findActiveMediaController()
        if (controller == null) {
            value.setText(R.string.lock_media_idle_title)
            detail.setText(R.string.lock_media_idle_desc)
            showBadge(getString(R.string.lock_badge_ready))
            return null
        }

        val metadata = runCatching { controller.metadata }.getOrNull()
        val trackTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: getString(R.string.lock_media_playing_fallback)
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?.takeIf { it.isNotBlank() }
            ?: controller.packageName.substringAfterLast('.')
        val state = runCatching { controller.playbackState?.state }.getOrNull()
        val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

        value.text = trackTitle
        detail.text = artist
        showBadge(getString(if (isPlaying) R.string.lock_media_badge_playing else R.string.lock_badge_paused))
        controlsRow.visibility = View.VISIBLE
        playPauseBtn.setImageResource(if (isPlaying) R.drawable.ic_media_pause else R.drawable.ic_media_play)

        val transport = controller.transportControls
        prevBtn.setOnClickListener {
            runCatching { transport.skipToPrevious() }
            handler.postDelayed({ if (isShowing) renderWidgets() }, 250L)
        }
        playPauseBtn.setOnClickListener {
            runCatching {
                if (isPlaying) transport.pause() else transport.play()
            }
            handler.postDelayed({ if (isShowing) renderWidgets() }, 250L)
        }
        nextBtn.setOnClickListener {
            runCatching { transport.skipToNext() }
            handler.postDelayed({ if (isShowing) renderWidgets() }, 250L)
        }
        return null
    }

    private fun findActiveMediaController(): MediaController? {
        val msm = getSystemService(MediaSessionManager::class.java) ?: return null
        val list = runCatching {
            msm.getActiveSessions(LockScreenNotificationService.componentName(this))
        }.getOrDefault(emptyList())
        if (list.isEmpty()) return null
        return list.firstOrNull {
            val s = runCatching { it.playbackState?.state }.getOrNull()
            s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        } ?: list.first()
    }

    private fun bindExternalWidget(
        slotIndex: Int,
        size: LockWidgetSize,
        value: TextView,
        detail: TextView,
        externalContainer: FrameLayout,
        bottomSpacer: View,
        showBadge: (String) -> Unit
    ): (() -> Unit)? {
        val appWidgetId = prefs.externalWidgetId(slotIndex)
        val requireUnlock = prefs.externalWidgetRequireUnlock(slotIndex)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            value.setText(R.string.lock_ext_widget_empty_title)
            detail.setText(R.string.lock_ext_widget_empty_desc)
            showBadge(getString(R.string.lock_ext_widget_slot_fmt, slotIndex + 1))
            return { openCustomizer() }
        }

        val screenDpW = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val widthDp = if (size.spanColumns == 1) ((screenDpW - 50) / 2).coerceAtLeast(140) else (screenDpW - 40).coerceAtLeast(240)
        val heightDp = when (size) {
            LockWidgetSize.SMALL -> 112
            LockWidgetSize.MEDIUM -> 128
            LockWidgetSize.LARGE -> 196
        }

        val cornerPx = dp(18).toFloat()
        val result = ExternalWidgetHostController.createWidgetViewResult(
            activity = this,
            appWidgetId = appWidgetId,
            widthDp = widthDp,
            heightDp = heightDp,
            cornerRadiusPx = cornerPx
        )
        if (result !is ExternalWidgetHostController.WidgetCreateResult.Ready) {
            val isMissing = result is ExternalWidgetHostController.WidgetCreateResult.ProviderMissing
            value.visibility = View.GONE
            detail.visibility = View.GONE
            bottomSpacer.visibility = View.GONE
            externalContainer.visibility = View.VISIBLE
            externalContainer.removeAllViews()
            showBadge(getString(R.string.lock_ext_widget_slot_fmt, slotIndex + 1))

            val fallbackCard = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                addView(
                    TextView(this@KioskLockScreenActivity).apply {
                        setText(
                            if (isMissing) R.string.lock_ext_widget_unavailable_title
                            else R.string.lock_ext_widget_error_title
                        )
                        setTextColor(0xFFFFFFFF.toInt())
                        textSize = 13f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        gravity = android.view.Gravity.CENTER
                    }
                )
                addView(
                    TextView(this@KioskLockScreenActivity).apply {
                        text = if (isMissing) {
                            getString(R.string.lock_ext_widget_unavailable_desc)
                        } else {
                            val label = (result as ExternalWidgetHostController.WidgetCreateResult.InflateFailed).providerLabel
                            getString(R.string.lock_ext_widget_error_desc_fmt, label)
                        }
                        setTextColor(0xB3FFFFFF.toInt())
                        textSize = 11f
                        gravity = android.view.Gravity.CENTER
                        setPadding(0, dp(2), 0, dp(8))
                    }
                )
                val actions = android.widget.LinearLayout(this@KioskLockScreenActivity).apply {
                    orientation = android.widget.LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER
                    addView(
                        com.google.android.material.button.MaterialButton(this@KioskLockScreenActivity).apply {
                            text = getString(R.string.lock_ext_widget_retry)
                            textSize = 11f
                            minHeight = dp(36)
                            minWidth = 0
                            setPadding(dp(10), 0, dp(10), 0)
                            setOnClickListener {
                                ExternalWidgetHostController.startListening(this@KioskLockScreenActivity)
                                renderWidgets()
                            }
                        }
                    )
                    addView(
                        com.google.android.material.button.MaterialButton(this@KioskLockScreenActivity).apply {
                            text = getString(R.string.lock_ext_widget_rebind)
                            textSize = 11f
                            minHeight = dp(36)
                            minWidth = 0
                            setPadding(dp(10), 0, dp(10), 0)
                            layoutParams = android.widget.LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginStart = dp(6) }
                            setOnClickListener { openCustomizer() }
                        }
                    )
                    addView(
                        com.google.android.material.button.MaterialButton(this@KioskLockScreenActivity).apply {
                            text = getString(R.string.lock_ext_widget_remove)
                            textSize = 11f
                            minHeight = dp(36)
                            minWidth = 0
                            setPadding(dp(10), 0, dp(10), 0)
                            setTextColor(0xFFFCA5A5.toInt())
                            layoutParams = android.widget.LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginStart = dp(6) }
                            setOnClickListener {
                                ExternalWidgetHostController.deleteWidgetId(this@KioskLockScreenActivity, appWidgetId)
                                prefs.clearExternalWidget(slotIndex)
                                renderWidgets()
                            }
                        }
                    )
                }
                addView(actions)
            }
            externalContainer.addView(
                fallbackCard,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return null
        }

        val widgetView = result.view
        value.visibility = View.GONE
        detail.visibility = View.GONE
        bottomSpacer.visibility = View.GONE
        externalContainer.visibility = View.VISIBLE
        externalContainer.clipChildren = true
        externalContainer.clipToPadding = true
        if (requireUnlock) {
            showBadge(getString(R.string.lock_ext_widget_locked_badge))
        }

        externalContainer.addView(
            widgetView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(heightDp)
            )
        )
        if (requireUnlock) {
            val shieldOverlay = View(this).apply {
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.lock_ext_widget_unlock_to_interact)
                setOnClickListener {
                    Toast.makeText(
                        this@KioskLockScreenActivity,
                        R.string.lock_ext_widget_unlock_to_interact,
                        Toast.LENGTH_SHORT
                    ).show()
                    unlockToLauncher()
                }
            }
            externalContainer.addView(
                shieldOverlay,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        return null
    }

    private fun buildCardDrawable(): Drawable {
        val cardStyle = LockCardStyle.fromId(prefs.lockCardStyle)
        val cornerStyle = LockCornerStyle.fromId(prefs.lockCornerStyle)
        val accent = LockAccent.fromId(prefs.lockAccent)

        val fillColor = when (cardStyle) {
            LockCardStyle.TINTED -> withAlpha(accent.colorArgb, 0x24)
            LockCardStyle.SOLID -> 0xD4121A2A.toInt()
            LockCardStyle.OUTLINE -> 0x0CFFFFFF
            LockCardStyle.FROSTED -> 0x1EFFFFFF
        }
        val strokeColor = when (cardStyle) {
            LockCardStyle.TINTED -> withAlpha(accent.colorArgb, 0x6A)
            LockCardStyle.SOLID -> 0x33FFFFFF
            LockCardStyle.OUTLINE -> 0x5EFFFFFF
            LockCardStyle.FROSTED -> 0x3CFFFFFF
        }
        val radius = dp(cornerStyle.radiusDp).toFloat()

        // Layered 3D spatial bevel shadow + gradient card surface with specular rim
        val shadow = GradientDrawable().apply {
            cornerRadius = radius + dp(1)
            setColor(0x3D000000)
        }
        val surface = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                if (cardStyle == LockCardStyle.OUTLINE) fillColor else withAlpha(fillColor, 0x2B),
                fillColor
            )
        ).apply {
            cornerRadius = radius
            if (cardStyle == LockCardStyle.SOLID) {
                setColor(fillColor)
            }
            setStroke(dp(1), strokeColor)
        }
        return LayerDrawable(arrayOf(shadow, surface)).apply {
            setLayerInset(1, 0, 0, 0, dp(2))
        }
    }

    private fun styleProgressBar(bar: ProgressBar, accentColor: Int) {
        val radius = dp(999).toFloat()
        val track = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0x28FFFFFF)
        }
        val fill = GradientDrawable().apply {
            cornerRadius = radius
            setColor(accentColor)
        }
        val clip = ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL)
        val layers = LayerDrawable(arrayOf(track, clip)).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }
        bar.progressDrawable = layers
    }

    private data class BatteryInfo(
        val percent: Int,
        val charging: Boolean,
        val sourceLabel: String,
        val tempC: Int
    )

    private fun readBatteryInfo(intent: Intent?): BatteryInfo {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val sourceLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> getString(R.string.lock_battery_source_ac)
            BatteryManager.BATTERY_PLUGGED_USB -> getString(R.string.lock_battery_source_usb)
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> getString(R.string.lock_battery_source_wireless)
            else -> getString(R.string.lock_battery_source_battery)
        }
        val percent = if (level >= 0 && scale > 0) {
            level * 100 / scale
        } else {
            val bm = getSystemService(BatteryManager::class.java)
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }
        return BatteryInfo(
            percent = if (percent in 0..100) percent else -1,
            charging = charging,
            sourceLabel = sourceLabel,
            tempC = if (tempTenths > 0) tempTenths / 10 else 0
        )
    }

    private fun renderQuickLaunchDock() {
        val configured = prefs.lockScreenQuickApps()
        val filteredPackages = AppPasswordPolicy.filterQuickLaunchPackages(
            selectedPackages = configured,
            allowAllApps = prefs.allowAllApps,
            allowedPackages = prefs.allowedPackagesNow(),
            panicLocked = prefs.isPanicLocked(),
            callingPackages = policy.callingPackages()
        )
        if (filteredPackages.isEmpty()) {
            quickDockSection.visibility = View.GONE
            quickAppsRowsContainer.removeAllViews()
            return
        }
        apps.launchableAsync { installed ->
            if (isFinishing || isDestroyed) return@launchableAsync
            val byPkg = installed.associateBy { it.packageName }
            val resolvedPackages = LockScreenShortcuts.resolve(filteredPackages, byPkg.keys)
            val dockEntries = resolvedPackages.mapNotNull { byPkg[it] }
            quickAppsRowsContainer.removeAllViews()
            if (dockEntries.isEmpty()) {
                quickDockSection.visibility = View.GONE
                return@launchableAsync
            }
            quickDockSection.visibility = View.VISIBLE

            val availableWidth = quickAppsRowsContainer.width.takeIf { it > 0 }
                ?: (resources.displayMetrics.widthPixels - dp(40)).coerceAtLeast(dp(180))
            lastQuickDockWidthPx = availableWidth

            val protectedSet = prefs.passwordProtectedPackages()
            val inflater = LayoutInflater.from(this)
            val gapPx = dp(8)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(availableWidth, View.MeasureSpec.AT_MOST)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

            val tiles = dockEntries.map { entry ->
                createQuickAppTile(inflater, quickAppsRowsContainer, entry, protectedSet).also { tile ->
                    tile.measure(widthSpec, heightSpec)
                }
            }
            val widths = tiles.map { it.measuredWidth.coerceAtLeast(dp(44)) }
            val topToBottomRows = LockUnlockPolicy.packHorizontalRowsBottomUp(
                items = tiles,
                itemWidthsPx = widths,
                maxRowWidthPx = availableWidth,
                spacingPx = gapPx
            )

            topToBottomRows.forEachIndexed { rowIndex, rowTiles ->
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (rowIndex < topToBottomRows.lastIndex) {
                            bottomMargin = dp(6)
                        }
                    }
                }
                rowTiles.forEachIndexed { colIndex, tile ->
                    tile.layoutParams = LinearLayout.LayoutParams(
                        dp(44),
                        dp(44)
                    ).apply {
                        if (colIndex > 0) marginStart = gapPx
                    }
                    rowLayout.addView(tile)
                }
                quickAppsRowsContainer.addView(rowLayout)
            }

            if (quickAppsRowsContainer.width == 0) {
                quickAppsRowsContainer.post {
                    if (!isFinishing && !isDestroyed &&
                        quickAppsRowsContainer.width > 0 &&
                        quickAppsRowsContainer.width != lastQuickDockWidthPx
                    ) {
                        renderQuickLaunchDock()
                    }
                }
            }
        }
    }

    private fun createQuickAppTile(
        inflater: LayoutInflater,
        parent: LinearLayout,
        entry: AppEntry,
        protectedSet: Set<String>
    ): View {
        val tile = inflater.inflate(R.layout.item_lock_quick_app, parent, false)
        val icon = tile.findViewById<ImageView>(R.id.quickAppIcon)
        val lockBadge = tile.findViewById<ImageView>(R.id.quickLockBadge)
        val label = tile.findViewById<TextView>(R.id.quickAppLabel)

        tile.background = buildCardDrawable()
        icon.setImageDrawable(AppIconRenderer.renderAppIcon(this, prefs, entry, dp(26)))
        label.visibility = View.GONE
        val needsPassword = AppPasswordPolicy.requiresPassword(entry.packageName, protectedSet)
        lockBadge.visibility = if (needsPassword) View.VISIBLE else View.GONE
        tile.contentDescription = if (needsPassword) {
            getString(R.string.app_locked_content_desc_fmt, entry.label)
        } else {
            entry.label
        }
        tile.setOnClickListener { onQuickLaunchTap(entry) }
        return tile
    }

    private fun onQuickLaunchTap(entry: AppEntry) {
        if (prefs.isPanicLocked()) {
            prefs.recordBlockedEvent()
            Toast.makeText(this, R.string.panic_app_blocked, Toast.LENGTH_SHORT).show()
            return
        }
        if (!prefs.isAllowed(entry.packageName)) {
            prefs.recordBlockedEvent()
            Toast.makeText(this, getString(R.string.app_not_allowed_fmt, entry.label), Toast.LENGTH_SHORT).show()
            return
        }
        if (LockUnlockPolicy.requiresCredential(prefs.lockUnlockMode)) {
            if (lockPasswordOverlay.visibility != View.VISIBLE) {
                showLockPasswordOverlay()
            }
            Toast.makeText(this, R.string.lock_unlock_required_for_shortcut, Toast.LENGTH_SHORT).show()
            return
        }
        if (AppPasswordPolicy.requiresPassword(entry.packageName, prefs.passwordProtectedPackages())) {
            PinGate.promptAppPassword(this, entry.label) {
                checkMindfulPauseAndLaunch(entry)
            }
            return
        }
        checkMindfulPauseAndLaunch(entry)
    }

    private fun checkMindfulPauseAndLaunch(entry: AppEntry) {
        val pauseSeconds = prefs.mindfulPauseSeconds(entry.packageName)
        if (pauseSeconds > 0) {
            MindfulLaunchPauseDialog.prompt(this, entry, pauseSeconds) {
                unlockAndLaunch(entry)
            }
            return
        }
        unlockAndLaunch(entry)
    }

    private fun setupLockPasswordOverlay() {
        lockPasswordOverlay.setOnClickListener { hideLockPasswordOverlay() }
        lockPasswordBackdrop.setOnClickListener { hideLockPasswordOverlay() }
        lockPasswordCard.setOnClickListener { /* Keep clicks inside card from dismissing overlay */ }

        lockUnlockInput.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))
        lockUnlockInput.configureClipboardAndSelection(
            ClipboardGuardPolicy.allowsClipboardAndSelection(
                ClipboardGuardPolicy.EntryPurpose.UNLOCK_LOCK_SCREEN,
                prefs.blockPasswordClipboard && prefs.isKioskActiveNow()
            )
        )
        lockUnlockCharCount.applyMonoTypography()
        updateLockUnlockCharCount(lockUnlockInput.text?.length ?: 0)
        lockUnlockInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val entered = s?.toString().orEmpty()
                updateLockUnlockCharCount(entered.length)
                if (lockPasswordOverlay.visibility != View.VISIBLE || unlocking) return
                // Auto-unlock on exact match while typing — never increments failures.
                if (com.kiosk.launcher.admin.CredentialInputPolicy.shouldAutoUnlock(
                        entered = entered,
                        lockoutRemainingSeconds = prefs.lockPasscodeLockoutRemainingSeconds(),
                        minLength = LockUnlockPolicy.MIN_SECRET_LENGTH,
                        maxLength = LockUnlockPolicy.MAX_SECRET_LENGTH,
                        verify = { prefs.checkLockPasscode(it) }
                    )
                ) {
                    lockPasswordInputRow.hapticConfirm()
                    prefs.resetLockPasscodeFailures()
                    hideLockPasswordOverlay()
                    performUnlockToLauncher()
                }
            }
        })

        lockUnlockShowToggle.setOnClickListener {
            passwordRevealed = !passwordRevealed
            applyUnlockInputType()
            lockUnlockShowToggle.setText(if (passwordRevealed) R.string.hide else R.string.show)
        }
        lockUnlockCancel.setOnClickListener { hideLockPasswordOverlay() }
        lockUnlockSubmit.setOnClickListener { submitLockUnlockCredential() }
        lockUnlockInput.setOnEditorActionListener { _, actionId, event ->
            if (com.kiosk.launcher.admin.CredentialInputPolicy.isSubmitAction(
                    actionId,
                    event?.keyCode,
                    event?.action
                )
            ) {
                submitLockUnlockCredential()
                true
            } else {
                false
            }
        }
    }

    private fun updateLockUnlockCharCount(length: Int) {
        lockUnlockCharCount.text = getString(
            R.string.pin_char_count_fmt,
            length,
            LockUnlockPolicy.MAX_SECRET_LENGTH
        )
        lockUnlockCharCount.setTextColor(
            if (length >= LockUnlockPolicy.MAX_SECRET_LENGTH) 0xFF2DD4BF.toInt() else 0xFF94A3B8.toInt()
        )
    }

    private fun applyUnlockInputType() {
        val len = lockUnlockInput.text?.length ?: 0
        val cursor = (lockUnlockInput.selectionEnd.takeIf { it >= 0 } ?: len).coerceIn(0, len)
        val isPin = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode) == LockUnlockPolicy.MODE_PIN
        lockUnlockInput.inputType = when {
            isPin && passwordRevealed ->
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_NORMAL
            isPin ->
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            passwordRevealed ->
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else ->
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        lockUnlockInput.isSingleLine = true
        lockUnlockInput.setHorizontallyScrolling(true)
        lockUnlockInput.applyMonoTypography()
        lockUnlockInput.setSelection(cursor.coerceIn(0, lockUnlockInput.text?.length ?: 0))
    }

    private fun showLockPasswordOverlay() {
        lockContent.animate().cancel()
        lockContent.translationY = 0f
        lockContent.alpha = 1f

        val isPin = LockUnlockPolicy.normalizeMode(prefs.lockUnlockMode) == LockUnlockPolicy.MODE_PIN
        passwordRevealed = false
        lockUnlockShowToggle.setText(R.string.show)
        lockPasswordTitle.setText(
            if (isPin) R.string.lock_unlock_prompt_pin_title else R.string.lock_unlock_prompt_password_title
        )
        lockPasswordHelper.setText(
            if (isPin) R.string.lock_unlock_prompt_pin_helper else R.string.lock_unlock_prompt_password_helper
        )
        lockUnlockInput.setHint(if (isPin) R.string.lock_unlock_pin_hint else R.string.lock_unlock_password_hint)
        lockUnlockInput.configureClipboardAndSelection(
            ClipboardGuardPolicy.allowsClipboardAndSelection(
                ClipboardGuardPolicy.EntryPurpose.UNLOCK_LOCK_SCREEN,
                prefs.blockPasswordClipboard && prefs.isKioskActiveNow()
            )
        )
        lockUnlockInput.text?.clear()
        updateLockUnlockCharCount(0)
        applyUnlockInputType()

        val lockSecs = prefs.lockPasscodeLockoutRemainingSeconds()
        if (lockSecs > 0) {
            lockUnlockError.text = getString(R.string.pin_error_locked_fmt, lockSecs)
            lockUnlockError.visibility = View.VISIBLE
        } else {
            lockUnlockError.visibility = View.GONE
        }

        lockPasswordOverlay.visibility = View.VISIBLE
        AppearanceController.applyButtonStyle(lockPasswordCard, prefs.buttonStyle)
        lockPasswordCard.requestLayout()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            lockContent.setRenderEffect(
                RenderEffect.createBlurEffect(22f, 22f, Shader.TileMode.CLAMP)
            )
        }
        lockUnlockInput.requestFocus()
        lockUnlockInput.post {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(lockUnlockInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideLockPasswordOverlay() {
        hideSoftKeyboard()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            lockContent.setRenderEffect(null)
        }
        lockUnlockInput.text?.clear()
        lockUnlockError.visibility = View.GONE
        lockPasswordOverlay.visibility = View.GONE
    }

    private fun hideSoftKeyboard() {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(lockUnlockInput.windowToken, 0)
    }

    private fun submitLockUnlockCredential() {
        val lockSecs = prefs.lockPasscodeLockoutRemainingSeconds()
        if (lockSecs > 0) {
            lockUnlockError.text = getString(R.string.pin_error_locked_fmt, lockSecs)
            lockUnlockError.visibility = View.VISIBLE
            shakeUnlockRow()
            return
        }

        val rawSecret = lockUnlockInput.text?.toString().orEmpty()
        val trimmedSecret = com.kiosk.launcher.admin.CredentialInputPolicy.normalizeOnSubmit(rawSecret)
        if (trimmedSecret.length < LockUnlockPolicy.MIN_SECRET_LENGTH ||
            rawSecret.length > LockUnlockPolicy.MAX_SECRET_LENGTH ||
            trimmedSecret.isBlank()
        ) {
            lockUnlockError.setText(R.string.pin_error_length)
            lockUnlockError.visibility = View.VISIBLE
            shakeUnlockRow()
            lockUnlockInput.requestFocus()
            return
        }

        if (prefs.checkLockPasscode(rawSecret) || (trimmedSecret != rawSecret && prefs.checkLockPasscode(trimmedSecret))) {
            lockPasswordInputRow.hapticConfirm()
            prefs.resetLockPasscodeFailures()
            hideLockPasswordOverlay()
            performUnlockToLauncher()
        } else {
            val lockedFor = prefs.recordFailedLockPasscodeAttempt()
            lockUnlockError.text = if (lockedFor > 0) {
                getString(R.string.pin_error_locked_fmt, lockedFor)
            } else {
                getString(R.string.pin_error_incorrect)
            }
            lockUnlockError.visibility = View.VISIBLE
            shakeUnlockRow()
            lockUnlockInput.text?.clear()
            lockUnlockInput.requestFocus()
        }
    }

    private fun shakeUnlockRow() {
        lockPasswordInputRow.hapticReject()
        if (isReducedMotionEnabled()) return
        ObjectAnimator.ofFloat(
            lockPasswordInputRow,
            "translationX",
            0f, 18f, -18f, 14f, -14f, 8f, -8f, 0f
        ).apply {
            duration = 320L
            start()
        }
    }

    private fun unlockToLauncher() {
        if (unlocking) return
        if (LockUnlockPolicy.requiresCredential(prefs.lockUnlockMode)) {
            if (lockPasswordOverlay.visibility != View.VISIBLE) {
                showLockPasswordOverlay()
            }
            return
        }
        performUnlockToLauncher()
    }

    private fun performUnlockToLauncher() {
        if (unlocking) return
        unlocking = true
        prefs.lockScreenPending = false
        dismissSystemKeyguardIfPossible()
        if (!isPreviewMode) {
            policy.setTemporaryStatusBarDisabled(false)
            startActivity(
                Intent(this, KioskLauncherActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
        finishWithFadeTransition()
    }

    private fun unlockAndLaunch(entry: AppEntry) {
        if (unlocking) return
        unlocking = true
        // Keep lockScreenPending true so pressing Home inside a Quick Launch app returns to the lock screen.
        dismissSystemKeyguardIfPossible()
        if (!isPreviewMode) {
            policy.setTemporaryStatusBarDisabled(false)
        }
        if (!apps.launch(entry.packageName)) {
            unlocking = false
            Toast.makeText(this, getString(R.string.cannot_open_app_fmt, entry.label), Toast.LENGTH_SHORT).show()
            return
        }
        finishWithFadeTransition()
    }

    private fun dismissSystemKeyguardIfPossible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val km = getSystemService(KeyguardManager::class.java)
            if (km != null && km.isKeyguardLocked) {
                runCatching { km.requestDismissKeyguard(this, null) }
            }
        }
    }

    private fun registerReceivers() {
        if (timeReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    renderClock()
                    renderWidgets()
                }
            }
            timeReceiver = receiver
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    receiver,
                    IntentFilter(Intent.ACTION_TIME_TICK),
                    ContextCompat.RECEIVER_EXPORTED
                )
            }
        }

        if (batteryReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    latestBatteryIntent = intent
                    renderWidgets()
                }
            }
            batteryReceiver = receiver
            runCatching {
                ContextCompat.registerReceiver(
                    this,
                    receiver,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED
                )
            }
        }
    }

    private fun unregisterReceivers() {
        timeReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        timeReceiver = null
        batteryReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        batteryReceiver = null
    }

    private fun renderNotificationBadge(count: Int) {
        if (!prefs.shieldSuitePolicy().hideHomeBadges && count > 0 && LockScreenNotificationService.isAccessGranted(this)) {
            lockNotificationBadge.visibility = View.VISIBLE
            lockNotificationBadge.text = if (count > 99) "99+" else count.toString()
            lockNotificationBadge.contentDescription =
                getString(R.string.lock_notification_count_desc_fmt, count)
            val accent = LockAccent.fromId(prefs.lockAccent)
            lockNotificationBadge.background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(withAlpha(accent.colorArgb, 0x33))
                setStroke(dp(1), withAlpha(accent.colorArgb, 0x80))
            }
        } else {
            lockNotificationBadge.visibility = View.GONE
        }
    }

    private fun openEmergencyDialer() {
        val launched = runCatching {
            val emergencyIntent = Intent("com.android.phone.EmergencyDialer.DIAL")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(emergencyIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            val dialFallback = runCatching {
                startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (!dialFallback) {
                Toast.makeText(this, R.string.lock_emergency_call_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun initFlashlight() {
        val cm = getSystemService(CameraManager::class.java) ?: return
        torchCameraId = runCatching {
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()

        if (torchCameraId == null) {
            lockFlashlightButton.visibility = View.GONE
            return
        }
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == torchCameraId) {
                    torchEnabled = enabled
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) renderFlashlightButton()
                    }
                }
            }
        }
        torchCallback = callback
        runCatching { cm.registerTorchCallback(callback, handler) }
        renderFlashlightButton()
    }

    private fun toggleFlashlight() {
        val cm = getSystemService(CameraManager::class.java)
        val id = torchCameraId
        if (cm == null || id == null) {
            Toast.makeText(this, R.string.lock_flashlight_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val next = !torchEnabled
        val ok = runCatching {
            cm.setTorchMode(id, next)
            true
        }.getOrDefault(false)
        if (ok) {
            torchEnabled = next
            renderFlashlightButton()
            lockFlashlightButton.hapticConfirm()
        } else {
            Toast.makeText(this, R.string.lock_flashlight_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderFlashlightButton() {
        if (!::lockFlashlightButton.isInitialized) return
        val accent = LockAccent.fromId(prefs.lockAccent)
        lockFlashlightButton.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (torchEnabled) withAlpha(accent.colorArgb, 0x45) else 0x1EFFFFFF)
            setStroke(dp(1), if (torchEnabled) accent.colorArgb else 0x3DFFFFFF)
        }
        lockFlashlightButton.imageTintList =
            ColorStateList.valueOf(if (torchEnabled) Color.WHITE else 0xFFE2E8F0.toInt())
    }

    private fun beginExternalWidgetBind(slotIndex: Int, provider: ComponentName) {
        val oldId = prefs.externalWidgetId(slotIndex)
        val newId = ExternalWidgetHostController.allocateWidgetId(this)
        pendingExternalSlotIndex = slotIndex
        pendingExternalWidgetId = newId
        pendingExternalProvider = provider
        if (oldId != AppWidgetManager.INVALID_APPWIDGET_ID && oldId != newId) {
            ExternalWidgetHostController.deleteWidgetId(this, oldId)
        }
        val bindIntent = ExternalWidgetHostController.bindOrRequestIntent(this, newId, provider)
        if (bindIntent != null) {
            runCatching { bindExternalWidgetLauncher.launch(bindIntent) }.onFailure {
                ExternalWidgetHostController.deleteWidgetId(this, newId)
                clearPendingExternalWidget()
                Toast.makeText(this, R.string.lock_ext_widget_bind_failed, Toast.LENGTH_SHORT).show()
            }
        } else {
            continueExternalWidgetConfigure(slotIndex, newId, provider)
        }
    }

    private fun continueExternalWidgetConfigure(
        slotIndex: Int,
        appWidgetId: Int,
        provider: ComponentName
    ) {
        val configureIntent = ExternalWidgetHostController.configureIntentIfNeeded(this, appWidgetId)
        if (configureIntent != null) {
            runCatching { configureExternalWidgetLauncher.launch(configureIntent) }.onFailure {
                commitExternalWidget(slotIndex, appWidgetId, provider)
            }
        } else {
            commitExternalWidget(slotIndex, appWidgetId, provider)
        }
    }

    private fun commitExternalWidget(
        slotIndex: Int,
        appWidgetId: Int,
        provider: ComponentName
    ) {
        prefs.setExternalWidgetId(slotIndex, appWidgetId)
        prefs.setExternalWidgetProvider(slotIndex, provider.flattenToString())
        val targetType = if (slotIndex == 0) LockWidgetType.THIRD_PARTY_1 else LockWidgetType.THIRD_PARTY_2
        prefs.setLockWidgetSlots(LockScreenConfig.setSlotEnabled(prefs.lockWidgetSlots(), targetType, true))
        clearPendingExternalWidget()
        activeCustomizerSheet?.refreshWidgets()
        renderLockScreen()
        Toast.makeText(this, R.string.lock_ext_widget_added, Toast.LENGTH_SHORT).show()
    }

    private fun clearPendingExternalWidget() {
        pendingExternalSlotIndex = -1
        pendingExternalWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        pendingExternalProvider = null
    }

    private fun withAlpha(color: Int, alphaByte: Int): Int =
        (color and 0x00FFFFFF) or ((alphaByte and 0xFF) shl 24)

    companion object {
        const val EXTRA_PREVIEW = "preview"

        @Volatile
        var isShowing: Boolean = false
            private set

        fun launch(context: Context, preview: Boolean = false) {
            val intent = Intent(context, KioskLockScreenActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
                .putExtra(EXTRA_PREVIEW, preview)
            runCatching { context.startActivity(intent) }
        }
    }
}
