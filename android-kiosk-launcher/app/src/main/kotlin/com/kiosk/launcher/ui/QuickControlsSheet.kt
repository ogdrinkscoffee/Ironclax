package com.kiosk.launcher.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.QuickControlsPolicy
import com.kiosk.launcher.admin.QuickControlsPolicy.ActionKind
import com.kiosk.launcher.admin.RamCleanerPolicy
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences

/**
 * In-kiosk Quick Controls bottom sheet inspired by One UI Quick Settings.
 *
 * Reads live OS/hardware state, toggles supported controls directly inside the kiosk
 * (Flashlight, Brightness/Auto, Volume/Mute, Rotation, DND, Location when Device Owner),
 * and opens compact floating system panels where modern Android restricts direct switching —
 * while honoring every active Admin lock and lock-task boundary.
 */
class QuickControlsSheet(
    private val activity: Activity,
    private val prefs: KioskPreferences,
    private val policy: DevicePolicyHelper,
    private val onRequestBluetoothPermission: () -> Unit,
    private val onDismissed: () -> Unit = {},
    private val onClearRam: (() -> Unit)? = null,
    private val onLockScreenNow: (() -> Unit)? = null,
    private val onPickWallpaper: (() -> Unit)? = null,
    private val onClearWallpaper: (() -> Unit)? = null
) {

    private val appContext = activity.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val bluetoothManager =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private var dialog: BottomSheetDialog? = null
    private var stateReceiver: BroadcastReceiver? = null
    private var torchCallback: CameraManager.TorchCallback? = null
    private var torchCameraId: String? = null
    private var torchOn: Boolean = false
    private var brightnessHintShown = false
    private var isSyncingSliders = false
    private var lastNonZeroVolume = 0

    private lateinit var palette: AppThemePalette.ResolvedPalette

    // Views
    private lateinit var wifiCard: LinearLayout
    private lateinit var wifiIconBg: FrameLayout
    private lateinit var wifiIcon: ImageView
    private lateinit var wifiTitle: TextView
    private lateinit var wifiSubtitle: TextView

    private lateinit var bluetoothCard: LinearLayout
    private lateinit var bluetoothIconBg: FrameLayout
    private lateinit var bluetoothIcon: ImageView
    private lateinit var bluetoothTitle: TextView
    private lateinit var bluetoothSubtitle: TextView

    private lateinit var rotationTile: TileViews
    private lateinit var airplaneTile: TileViews
    private lateinit var flashlightTile: TileViews
    private lateinit var mobileDataTile: TileViews
    private lateinit var hotspotTile: TileViews
    private lateinit var powerSaveTile: TileViews
    private lateinit var locationTile: TileViews
    private lateinit var dndTile: TileViews

    private lateinit var brightnessIcon: ImageView
    private lateinit var brightnessSeek: SeekBar
    private lateinit var autoBrightnessBtn: FrameLayout
    private lateinit var autoBrightnessIcon: ImageView

    private lateinit var volumeIcon: ImageView
    private lateinit var volumeSeek: SeekBar
    private lateinit var muteBtn: FrameLayout
    private lateinit var muteIcon: ImageView

    private lateinit var ramCard: View
    private lateinit var ramTitle: TextView
    private lateinit var ramValue: TextView
    private lateinit var ramProgress: ProgressBar
    private lateinit var ramClearBtn: MaterialButton
    private lateinit var lockScreenBtn: MaterialButton
    private lateinit var wallpaperBtn: MaterialButton
    private lateinit var wallpaperClearBtn: MaterialButton

    private data class TileViews(
        val container: LinearLayout,
        val iconBg: FrameLayout,
        val icon: ImageView,
        val label: TextView
    )

    fun show() {
        palette = AppearanceController.palette(activity, prefs)
        torchCameraId = findTorchCameraId()

        val sheetDialog = BottomSheetDialog(activity)
        val root = LayoutInflater.from(activity).inflate(R.layout.dialog_quick_controls, null)
        sheetDialog.setContentView(root)
        dialog = sheetDialog

        bindViews(root)
        applyBasePalette(root)
        wireActions(root)
        setupInsetsAndBehavior(sheetDialog, root)
        registerLiveListeners()

        sheetDialog.setOnDismissListener {
            unregisterLiveListeners()
            dialog = null
            onDismissed()
        }

        refreshState()
        sheetDialog.show()
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    private fun bindViews(root: View) {
        wifiCard = root.findViewById(R.id.qcWifiCard)
        wifiIconBg = root.findViewById(R.id.qcWifiIconBg)
        wifiIcon = root.findViewById(R.id.qcWifiIcon)
        wifiTitle = root.findViewById(R.id.qcWifiTitle)
        wifiSubtitle = root.findViewById(R.id.qcWifiSubtitle)

        bluetoothCard = root.findViewById(R.id.qcBluetoothCard)
        bluetoothIconBg = root.findViewById(R.id.qcBluetoothIconBg)
        bluetoothIcon = root.findViewById(R.id.qcBluetoothIcon)
        bluetoothTitle = root.findViewById(R.id.qcBluetoothTitle)
        bluetoothSubtitle = root.findViewById(R.id.qcBluetoothSubtitle)

        rotationTile = TileViews(
            root.findViewById(R.id.qcTileRotation),
            root.findViewById(R.id.qcRotationIconBg),
            root.findViewById(R.id.qcRotationIcon),
            root.findViewById(R.id.qcRotationLabel)
        )
        airplaneTile = TileViews(
            root.findViewById(R.id.qcTileAirplane),
            root.findViewById(R.id.qcAirplaneIconBg),
            root.findViewById(R.id.qcAirplaneIcon),
            root.findViewById(R.id.qcAirplaneLabel)
        )
        flashlightTile = TileViews(
            root.findViewById(R.id.qcTileFlashlight),
            root.findViewById(R.id.qcFlashlightIconBg),
            root.findViewById(R.id.qcFlashlightIcon),
            root.findViewById(R.id.qcFlashlightLabel)
        )
        mobileDataTile = TileViews(
            root.findViewById(R.id.qcTileMobileData),
            root.findViewById(R.id.qcMobileDataIconBg),
            root.findViewById(R.id.qcMobileDataIcon),
            root.findViewById(R.id.qcMobileDataLabel)
        )
        hotspotTile = TileViews(
            root.findViewById(R.id.qcTileHotspot),
            root.findViewById(R.id.qcHotspotIconBg),
            root.findViewById(R.id.qcHotspotIcon),
            root.findViewById(R.id.qcHotspotLabel)
        )
        powerSaveTile = TileViews(
            root.findViewById(R.id.qcTilePowerSave),
            root.findViewById(R.id.qcPowerSaveIconBg),
            root.findViewById(R.id.qcPowerSaveIcon),
            root.findViewById(R.id.qcPowerSaveLabel)
        )
        locationTile = TileViews(
            root.findViewById(R.id.qcTileLocation),
            root.findViewById(R.id.qcLocationIconBg),
            root.findViewById(R.id.qcLocationIcon),
            root.findViewById(R.id.qcLocationLabel)
        )
        dndTile = TileViews(
            root.findViewById(R.id.qcTileDnd),
            root.findViewById(R.id.qcDndIconBg),
            root.findViewById(R.id.qcDndIcon),
            root.findViewById(R.id.qcDndLabel)
        )

        brightnessIcon = root.findViewById(R.id.qcBrightnessIcon)
        brightnessSeek = root.findViewById(R.id.qcBrightnessSeek)
        autoBrightnessBtn = root.findViewById(R.id.qcAutoBrightnessBtn)
        autoBrightnessIcon = root.findViewById(R.id.qcAutoBrightnessIcon)

        volumeIcon = root.findViewById(R.id.qcVolumeIcon)
        volumeSeek = root.findViewById(R.id.qcVolumeSeek)
        muteBtn = root.findViewById(R.id.qcMuteBtn)
        muteIcon = root.findViewById(R.id.qcMuteIcon)

        ramCard = root.findViewById(R.id.qcRamCard)
        ramTitle = root.findViewById(R.id.qcRamTitle)
        ramValue = root.findViewById(R.id.qcRamValue)
        ramProgress = root.findViewById(R.id.qcRamProgress)
        ramClearBtn = root.findViewById(R.id.qcRamClearBtn)
        lockScreenBtn = root.findViewById(R.id.qcLockScreenBtn)
        wallpaperBtn = root.findViewById(R.id.qcWallpaperBtn)
        wallpaperClearBtn = root.findViewById(R.id.qcWallpaperClearBtn)
    }

    private fun applyBasePalette(root: View) {
        val p = palette
        val sheetBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(p.surfaceBg)
            val topR = activity.dp(26).toFloat()
            cornerRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
            setStroke(activity.dp(1), p.cardStroke)
        }
        root.background = sheetBg

        root.findViewById<View>(R.id.qcDragHandle).background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = activity.dp(4).toFloat()
            setColor(p.divider)
        }

        root.findViewById<TextView>(R.id.qcSheetTitle).setTextColor(p.primaryText)
        root.findViewById<ImageButton>(R.id.qcCloseButton).imageTintList =
            ColorStateList.valueOf(p.secondaryText)

        val gridCard = root.findViewById<View>(R.id.qcGridCard)
        val brightnessCard = root.findViewById<View>(R.id.qcBrightnessCard)
        val volumeCard = root.findViewById<View>(R.id.qcVolumeCard)

        gridCard.background = roundedCardDrawable(p.cardBg, p.cardStroke, radiusDp = 24)
        brightnessCard.background = roundedCardDrawable(p.cardBg, p.cardStroke, radiusDp = 26)
        volumeCard.background = roundedCardDrawable(p.cardBg, p.cardStroke, radiusDp = 26)
        ramCard.background = roundedCardDrawable(p.cardBg, p.cardStroke, radiusDp = 24)

        ramTitle.setTextColor(p.primaryText)
        ramValue.setTextColor(p.secondaryText)
        val accentTint = ColorStateList.valueOf(p.uiAccent)
        val trackTint = ColorStateList.valueOf(p.divider)
        ramProgress.progressTintList = accentTint
        ramProgress.progressBackgroundTintList = trackTint
        ramClearBtn.setTextColor(p.primaryText)
        ramClearBtn.strokeColor = ColorStateList.valueOf(p.cardStroke)
        lockScreenBtn.setTextColor(p.primaryText)
        lockScreenBtn.iconTint = ColorStateList.valueOf(p.primaryText)
        lockScreenBtn.strokeColor = ColorStateList.valueOf(p.cardStroke)
        wallpaperBtn.setTextColor(p.primaryText)
        wallpaperBtn.iconTint = ColorStateList.valueOf(p.primaryText)
        wallpaperBtn.strokeColor = ColorStateList.valueOf(p.cardStroke)
        wallpaperClearBtn.setTextColor(p.secondaryText)

        brightnessIcon.imageTintList = ColorStateList.valueOf(p.primaryText)
        volumeIcon.imageTintList = ColorStateList.valueOf(p.primaryText)

        brightnessSeek.progressTintList = accentTint
        brightnessSeek.thumbTintList = accentTint
        brightnessSeek.progressBackgroundTintList = trackTint
        volumeSeek.progressTintList = accentTint
        volumeSeek.thumbTintList = accentTint
        volumeSeek.progressBackgroundTintList = trackTint

        val maxMusicVol = runCatching {
            audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        }.getOrDefault(15)
        volumeSeek.max = maxMusicVol.coerceAtLeast(1)
    }

    private fun setupInsetsAndBehavior(sheetDialog: BottomSheetDialog, root: View) {
        val scrollContent = root.findViewById<View>(R.id.qcScrollContent)
        val baseScrollBottom = scrollContent.paddingBottom

        sheetDialog.setOnShowListener {
            sheetDialog.window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                WindowInsetsControllerCompat(win, win.decorView).apply {
                    isAppearanceLightStatusBars = !palette.isDark
                    isAppearanceLightNavigationBars = !palette.isDark
                }
            }
            val sheet =
                sheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT)
                val maxSheetWidth =
                    activity.resources.getDimensionPixelSize(R.dimen.launcher_max_content_width)
                val screenWidth = activity.resources.displayMetrics.widthPixels
                val lp = sheet.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val targetWidth =
                        if (screenWidth > maxSheetWidth) maxSheetWidth else ViewGroup.LayoutParams.MATCH_PARENT
                    if (lp.width != targetWidth) lp.width = targetWidth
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
                    val desiredTop = statusCutout.top + activity.dp(8)
                    if (mlp != null && mlp.topMargin != desiredTop) {
                        mlp.topMargin = desiredTop
                        v.layoutParams = mlp
                    }
                    scrollContent.setPaddingRelative(
                        scrollContent.paddingStart,
                        scrollContent.paddingTop,
                        scrollContent.paddingEnd,
                        baseScrollBottom + bottomBars.bottom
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
    }

    private fun wireActions(root: View) {
        root.findViewById<View>(R.id.qcCloseButton).setOnClickListener { dismiss() }

        wifiCard.setOnClickListener { onWifiClicked() }
        bluetoothCard.setOnClickListener { onBluetoothClicked() }
        rotationTile.container.setOnClickListener { onRotationClicked() }
        airplaneTile.container.setOnClickListener { onAirplaneClicked() }
        flashlightTile.container.setOnClickListener { onFlashlightClicked() }
        mobileDataTile.container.setOnClickListener { onMobileDataClicked() }
        hotspotTile.container.setOnClickListener { onHotspotClicked() }
        powerSaveTile.container.setOnClickListener { onPowerSaveClicked() }
        locationTile.container.setOnClickListener { onLocationClicked() }
        dndTile.container.setOnClickListener { onDndClicked() }

        brightnessSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || isSyncingSliders) return
                applyBrightnessProgress(progress, writeSystemIfAllowed = true)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (!canWriteSystemSettings() && !brightnessHintShown) {
                    brightnessHintShown = true
                    toast(activity.getString(R.string.qc_err_brightness_window_only))
                }
            }
        })

        autoBrightnessBtn.setOnClickListener { onAutoBrightnessClicked() }

        volumeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser || isSyncingSliders) return
                applyMusicVolume(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        muteBtn.setOnClickListener { onMuteClicked() }
        ramClearBtn.setOnClickListener {
            onClearRam?.invoke()
            mainHandler.postDelayed({ refreshState() }, 300L)
        }
        lockScreenBtn.setOnClickListener {
            dismiss()
            onLockScreenNow?.invoke()
        }
        wallpaperBtn.setOnClickListener {
            onPickWallpaper?.invoke()
        }
        wallpaperClearBtn.setOnClickListener {
            onClearWallpaper?.invoke()
            refreshState()
        }
    }

    private fun registerLiveListeners() {
        if (stateReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    refreshState()
                }
            }
            val filter = IntentFilter().apply {
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
                addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
                addAction("android.media.VOLUME_CHANGED_ACTION")
            }
            runCatching {
                ContextCompat.registerReceiver(
                    activity,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_EXPORTED
                )
                stateReceiver = receiver
            }
        }

        val camId = torchCameraId
        val cm = cameraManager
        if (torchCallback == null && camId != null && cm != null) {
            val cb = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == camId) {
                        torchOn = enabled
                        renderFlashlightTile()
                    }
                }

                override fun onTorchModeUnavailable(cameraId: String) {
                    if (cameraId == camId) {
                        torchOn = false
                        renderFlashlightTile()
                    }
                }
            }
            runCatching {
                cm.registerTorchCallback(cb, mainHandler)
                torchCallback = cb
            }
        }
    }

    private fun unregisterLiveListeners() {
        stateReceiver?.let { r ->
            runCatching { activity.unregisterReceiver(r) }
        }
        stateReceiver = null

        torchCallback?.let { cb ->
            runCatching { cameraManager?.unregisterTorchCallback(cb) }
        }
        torchCallback = null
    }

    /** Re-reads live device state across every tile and slider. */
    fun refreshState() {
        if (dialog == null) return
        renderWifiCard()
        renderBluetoothCard()
        renderRotationTile()
        renderAirplaneTile()
        renderFlashlightTile()
        renderMobileDataTile()
        renderHotspotTile()
        renderPowerSaveTile()
        renderLocationTile()
        renderDndTile()
        renderBrightnessControls()
        renderVolumeControls()
        renderRamCard()
        wallpaperClearBtn.visibility = if (prefs.homeWallpaperPath.isNotBlank()) View.VISIBLE else View.GONE
    }

    private fun renderRamCard() {
        val snap = RamCleaner.readMemorySnapshot(appContext)
        val usedGb = RamCleanerPolicy.bytesToGb(snap.usedBytes)
        val totalGb = RamCleanerPolicy.bytesToGb(snap.totalBytes)
        ramValue.text = activity.getString(R.string.qc_ram_value_fmt, usedGb, totalGb)
        ramProgress.progress = snap.usedPercent
    }

    private fun renderWifiCard() {
        val unlocked = prefs.isAdminTemporarilyUnlocked()
        val locked = QuickControlsPolicy.isLockActive(prefs.wifiLocked, unlocked)
        val enabled = isWifiEnabled()
        val connected = isWifiConnected()
        val ssid = if (connected) readWifiSsid() else null

        val subtitle = when {
            locked -> activity.getString(R.string.qc_state_locked)
            connected && ssid != null -> ssid
            connected -> activity.getString(R.string.qc_state_connected)
            enabled -> activity.getString(R.string.qc_state_on)
            else -> activity.getString(R.string.qc_state_off)
        }
        styleHeroPill(
            card = wifiCard,
            iconBg = wifiIconBg,
            icon = wifiIcon,
            title = wifiTitle,
            subtitleView = wifiSubtitle,
            subtitleText = subtitle,
            active = enabled && !locked,
            locked = locked
        )
    }

    private fun renderBluetoothCard() {
        val unlocked = prefs.isAdminTemporarilyUnlocked()
        val locked = QuickControlsPolicy.isLockActive(prefs.bluetoothLocked, unlocked)
        val hasPerm = hasBluetoothConnectPermission()
        val enabled = if (hasPerm) isBluetoothEnabled() else false

        val subtitle = when {
            locked -> activity.getString(R.string.qc_state_locked)
            !hasPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                activity.getString(R.string.qc_state_permission_needed)
            enabled -> activity.getString(R.string.qc_state_on)
            else -> activity.getString(R.string.qc_state_off)
        }
        styleHeroPill(
            card = bluetoothCard,
            iconBg = bluetoothIconBg,
            icon = bluetoothIcon,
            title = bluetoothTitle,
            subtitleView = bluetoothSubtitle,
            subtitleText = subtitle,
            active = enabled && !locked,
            locked = locked
        )
    }

    private fun renderRotationTile() {
        val autoRotate = isAutoRotateEnabled()
        rotationTile.label.setText(
            if (autoRotate) R.string.qc_rotation_auto else R.string.qc_rotation_portrait
        )
        styleGridTile(rotationTile, active = !autoRotate, disabled = false)
    }

    private fun renderAirplaneTile() {
        styleGridTile(airplaneTile, active = isAirplaneModeOn(), disabled = false)
    }

    private fun renderFlashlightTile() {
        val unlocked = prefs.isAdminTemporarilyUnlocked()
        val blocked = QuickControlsPolicy.isLockActive(prefs.cameraDisabled, unlocked)
        val unavailable = torchCameraId == null
        styleGridTile(
            flashlightTile,
            active = torchOn && !blocked && !unavailable,
            disabled = blocked || unavailable
        )
    }

    private fun renderMobileDataTile() {
        styleGridTile(mobileDataTile, active = isMobileDataEnabled(), disabled = false)
    }

    private fun renderHotspotTile() {
        styleGridTile(hotspotTile, active = isHotspotEnabled() == true, disabled = false)
    }

    private fun renderPowerSaveTile() {
        styleGridTile(powerSaveTile, active = isPowerSaveModeOn(), disabled = false)
    }

    private fun renderLocationTile() {
        styleGridTile(locationTile, active = isLocationEnabled(), disabled = false)
    }

    private fun renderDndTile() {
        val hasAccess = hasNotificationPolicyAccess()
        val dndActive = hasAccess && isDndEnabled()
        styleGridTile(dndTile, active = dndActive, disabled = false)
    }

    private fun renderBrightnessControls() {
        val autoMode = isAutoBrightnessEnabled()
        val progress = readCurrentBrightnessProgress()
        isSyncingSliders = true
        brightnessSeek.progress = progress
        isSyncingSliders = false
        styleCircleToggle(autoBrightnessBtn, autoBrightnessIcon, active = autoMode)
    }

    private fun renderVolumeControls() {
        val current = runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        }.getOrDefault(0)
        if (current > 0) lastNonZeroVolume = current

        isSyncingSliders = true
        volumeSeek.progress = current.coerceIn(0, volumeSeek.max)
        isSyncingSliders = false

        val isMuted = current == 0
        volumeIcon.setImageResource(if (isMuted) R.drawable.ic_qc_mute else R.drawable.ic_qc_volume)
        styleCircleToggle(muteBtn, muteIcon, active = isMuted)
    }

    // --- Actions ---

    private fun onWifiClicked() {
        val panelIntent = wifiPanelIntent()
        val resolvedPkg = resolvePackage(panelIntent)
        val action = QuickControlsPolicy.decideWifiAction(
            wifiLocked = prefs.wifiLocked,
            adminTemporarilyUnlocked = prefs.isAdminTemporarilyUnlocked(),
            sdkInt = Build.VERSION.SDK_INT,
            inLockTask = isStrictlyInLockTask(),
            panelAllowedInLockTask = isPackageAllowedInLockTask(resolvedPkg)
        )
        when (action) {
            ActionKind.BLOCKED_ADMIN_LOCK ->
                toast(activity.getString(R.string.qc_err_admin_locked_fmt, activity.getString(R.string.qc_wifi_label)))
            ActionKind.TOGGLE_DIRECT -> {
                @Suppress("DEPRECATION")
                val ok = runCatching {
                    val wm = wifiManager ?: return@runCatching false
                    wm.setWifiEnabled(!wm.isWifiEnabled)
                }.getOrDefault(false)
                if (!ok) openPanelIntent(panelIntent)
                else mainHandler.postDelayed({ refreshState() }, 250L)
            }
            ActionKind.BLOCKED_LOCK_TASK ->
                showLockTaskBlockedNotice()
            ActionKind.OPEN_PANEL -> openPanelIntent(panelIntent)
            else -> Unit
        }
    }

    private fun onBluetoothClicked() {
        val panelIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        val resolvedPkg = resolvePackage(panelIntent)
        val action = QuickControlsPolicy.decideBluetoothAction(
            bluetoothLocked = prefs.bluetoothLocked,
            adminTemporarilyUnlocked = prefs.isAdminTemporarilyUnlocked(),
            sdkInt = Build.VERSION.SDK_INT,
            hasConnectPermission = hasBluetoothConnectPermission(),
            inLockTask = isStrictlyInLockTask(),
            panelAllowedInLockTask = isPackageAllowedInLockTask(resolvedPkg)
        )
        when (action) {
            ActionKind.BLOCKED_ADMIN_LOCK ->
                toast(activity.getString(R.string.qc_err_admin_locked_fmt, activity.getString(R.string.qc_bluetooth_label)))
            ActionKind.REQUEST_PERMISSION -> {
                toast(activity.getString(R.string.qc_err_bluetooth_permission_needed))
                onRequestBluetoothPermission()
            }
            ActionKind.TOGGLE_DIRECT -> {
                val adapter = bluetoothManager?.adapter
                if (adapter == null) {
                    toast(activity.getString(R.string.qc_state_unavailable))
                    return
                }
                @Suppress("DEPRECATION", "MissingPermission")
                val ok = runCatching {
                    if (adapter.isEnabled) adapter.disable() else adapter.enable()
                }.getOrDefault(false)
                if (!ok) openPanelIntent(panelIntent)
                else mainHandler.postDelayed({ refreshState() }, 300L)
            }
            ActionKind.BLOCKED_LOCK_TASK ->
                showLockTaskBlockedNotice()
            ActionKind.OPEN_PANEL -> openPanelIntent(panelIntent)
            else -> Unit
        }
    }

    private fun onRotationClicked() {
        when (QuickControlsPolicy.decideRotationAction(canWriteSystemSettings())) {
            ActionKind.REQUEST_PERMISSION -> requestWriteSettingsPermission()
            ActionKind.TOGGLE_DIRECT -> {
                val next = if (isAutoRotateEnabled()) 0 else 1
                val ok = runCatching {
                    Settings.System.putInt(
                        activity.contentResolver,
                        Settings.System.ACCELEROMETER_ROTATION,
                        next
                    )
                }.getOrDefault(false)
                if (!ok) toast(activity.getString(R.string.qc_err_write_settings_needed))
                renderRotationTile()
            }
            else -> Unit
        }
    }

    private fun onAirplaneClicked() {
        val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        launchPanelGuarded(intent)
    }

    private fun onFlashlightClicked() {
        val action = QuickControlsPolicy.decideFlashlightAction(
            hasFlash = torchCameraId != null,
            cameraDisabled = prefs.cameraDisabled,
            adminTemporarilyUnlocked = prefs.isAdminTemporarilyUnlocked()
        )
        when (action) {
            ActionKind.UNAVAILABLE -> toast(activity.getString(R.string.qc_err_torch_unavailable))
            ActionKind.BLOCKED_ADMIN_LOCK -> toast(activity.getString(R.string.qc_err_torch_camera_blocked))
            ActionKind.TOGGLE_DIRECT -> {
                val camId = torchCameraId ?: return
                val target = !torchOn
                val ok = runCatching {
                    cameraManager?.setTorchMode(camId, target)
                    true
                }.getOrDefault(false)
                if (ok) {
                    torchOn = target
                    renderFlashlightTile()
                } else {
                    toast(activity.getString(R.string.qc_err_torch_failed))
                }
            }
            else -> Unit
        }
    }

    private fun onMobileDataClicked() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else {
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
        }
        launchPanelGuarded(intent, fallback = Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    private fun onHotspotClicked() {
        val tetherIntent = Intent().setComponent(
            ComponentName("com.android.settings", "com.android.settings.TetherSettings")
        )
        launchPanelGuarded(tetherIntent, fallback = Intent(Settings.ACTION_WIRELESS_SETTINGS))
    }

    private fun onPowerSaveClicked() {
        val primary = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
        launchPanelGuarded(primary, fallback = Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
    }

    private fun onLocationClicked() {
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        val resolvedPkg = resolvePackage(intent)
        val action = QuickControlsPolicy.decideLocationAction(
            isDeviceOwner = policy.isDeviceOwner,
            sdkInt = Build.VERSION.SDK_INT,
            inLockTask = isStrictlyInLockTask(),
            panelAllowedInLockTask = isPackageAllowedInLockTask(resolvedPkg)
        )
        when (action) {
            ActionKind.TOGGLE_DIRECT -> {
                val next = !isLocationEnabled()
                if (policy.setLocationEnabled(next)) {
                    renderLocationTile()
                } else {
                    launchPanelGuarded(intent)
                }
            }
            ActionKind.BLOCKED_LOCK_TASK ->
                showLockTaskBlockedNotice()
            ActionKind.OPEN_PANEL -> launchPanelGuarded(intent)
            else -> Unit
        }
    }

    private fun onDndClicked() {
        when (QuickControlsPolicy.decideDndAction(hasNotificationPolicyAccess())) {
            ActionKind.REQUEST_PERMISSION -> {
                toast(activity.getString(R.string.qc_err_dnd_permission_needed))
                launchPanelGuarded(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            ActionKind.TOGGLE_DIRECT -> {
                val nextFilter = if (isDndEnabled()) {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                } else {
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY
                }
                runCatching {
                    notificationManager?.setInterruptionFilter(nextFilter)
                }.onFailure {
                    toast(activity.getString(R.string.qc_err_dnd_permission_needed))
                }
                renderDndTile()
            }
            else -> Unit
        }
    }

    private fun onAutoBrightnessClicked() {
        if (!canWriteSystemSettings()) {
            requestWriteSettingsPermission()
            return
        }
        val nextAuto = !isAutoBrightnessEnabled()
        val mode = if (nextAuto) {
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } else {
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        }
        val ok = runCatching {
            Settings.System.putInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                mode
            )
        }.getOrDefault(false)
        if (ok) {
            activity.window.attributes = activity.window.attributes.apply {
                screenBrightness = if (nextAuto) {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                } else {
                    QuickControlsPolicy.brightnessProgressToWindowFloat(brightnessSeek.progress)
                }
            }
            renderBrightnessControls()
        } else {
            toast(activity.getString(R.string.qc_err_write_settings_needed))
        }
    }

    private fun applyBrightnessProgress(progress: Int, writeSystemIfAllowed: Boolean) {
        val clamped = progress.coerceIn(0, QuickControlsPolicy.MAX_BRIGHTNESS)
        activity.window.attributes = activity.window.attributes.apply {
            screenBrightness = QuickControlsPolicy.brightnessProgressToWindowFloat(clamped)
        }
        if (writeSystemIfAllowed && canWriteSystemSettings()) {
            runCatching {
                Settings.System.putInt(
                    activity.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                Settings.System.putInt(
                    activity.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    clamped
                )
            }
            styleCircleToggle(autoBrightnessBtn, autoBrightnessIcon, active = false)
        }
    }

    private fun applyMusicVolume(target: Int) {
        val am = audioManager ?: return
        val maxVol = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
        val clamped = QuickControlsPolicy.clampVolume(target, maxVol)
        val ok = runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
            true
        }.getOrDefault(false)
        if (!ok) {
            toast(activity.getString(R.string.qc_err_volume_blocked))
            return
        }
        if (clamped > 0) lastNonZeroVolume = clamped
        val isMuted = clamped == 0
        volumeIcon.setImageResource(if (isMuted) R.drawable.ic_qc_mute else R.drawable.ic_qc_volume)
        styleCircleToggle(muteBtn, muteIcon, active = isMuted)
    }

    private fun onMuteClicked() {
        val am = audioManager ?: return
        val maxVol = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(15)
        val current = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0)
        val target = if (current > 0) {
            lastNonZeroVolume = current
            0
        } else {
            val fallback = (maxVol * 0.4f).toInt().coerceAtLeast(1)
            QuickControlsPolicy.clampVolume(
                if (lastNonZeroVolume > 0) lastNonZeroVolume else fallback,
                maxVol
            )
        }
        applyMusicVolume(target)
        isSyncingSliders = true
        volumeSeek.progress = target
        isSyncingSliders = false
    }

    // --- State readers ---

    private fun isWifiEnabled(): Boolean = runCatching {
        wifiManager?.isWifiEnabled == true
    }.getOrDefault(false)

    private fun isWifiConnected(): Boolean = runCatching {
        val cm = connectivityManager ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun readWifiSsid(): String? = runCatching {
        QuickControlsPolicy.sanitizeSsid(wifiManager?.connectionInfo?.ssid)
    }.getOrNull()

    private fun hasBluetoothConnectPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    @Suppress("MissingPermission")
    private fun isBluetoothEnabled(): Boolean = runCatching {
        bluetoothManager?.adapter?.isEnabled == true
    }.getOrDefault(false)

    private fun isAutoRotateEnabled(): Boolean = runCatching {
        Settings.System.getInt(
            activity.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            0
        ) == 1
    }.getOrDefault(false)

    private fun isAirplaneModeOn(): Boolean = runCatching {
        Settings.Global.getInt(
            activity.contentResolver,
            Settings.Global.AIRPLANE_MODE_ON,
            0
        ) == 1
    }.getOrDefault(false)

    private fun isMobileDataEnabled(): Boolean {
        val tmState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { telephonyManager?.isDataEnabled }.getOrNull()
        } else {
            null
        }
        if (tmState != null) return tmState
        return runCatching {
            val cm = connectivityManager ?: return@runCatching false
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        }.getOrDefault(false)
    }

    private fun isHotspotEnabled(): Boolean? = runCatching {
        val wm = wifiManager ?: return@runCatching null
        val method = wm.javaClass.getMethod("getWifiApState")
        val state = method.invoke(wm) as? Int ?: return@runCatching null
        state == 13 // WIFI_AP_STATE_ENABLED
    }.getOrNull()

    private fun isPowerSaveModeOn(): Boolean = runCatching {
        powerManager?.isPowerSaveMode == true
    }.getOrDefault(false)

    private fun isLocationEnabled(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            locationManager?.isLocationEnabled == true
        } else {
            @Suppress("DEPRECATION")
            Settings.Secure.getInt(
                activity.contentResolver,
                Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF
            ) != Settings.Secure.LOCATION_MODE_OFF
        }
    }.getOrDefault(false)

    private fun hasNotificationPolicyAccess(): Boolean = runCatching {
        notificationManager?.isNotificationPolicyAccessGranted == true
    }.getOrDefault(false)

    private fun isDndEnabled(): Boolean = runCatching {
        val filter = notificationManager?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL
        filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }.getOrDefault(false)

    private fun canWriteSystemSettings(): Boolean = runCatching {
        Settings.System.canWrite(activity)
    }.getOrDefault(false)

    private fun isAutoBrightnessEnabled(): Boolean = runCatching {
        Settings.System.getInt(
            activity.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    }.getOrDefault(false)

    private fun readCurrentBrightnessProgress(): Int {
        val windowVal = activity.window.attributes.screenBrightness
        if (windowVal >= 0f && windowVal <= 1f) {
            return QuickControlsPolicy.windowFloatToBrightnessProgress(windowVal)
        }
        return runCatching {
            Settings.System.getInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                128
            ).coerceIn(0, QuickControlsPolicy.MAX_BRIGHTNESS)
        }.getOrDefault(128)
    }

    private fun findTorchCameraId(): String? = runCatching {
        val cm = cameraManager ?: return@runCatching null
        val ids = cm.cameraIdList
        var fallbackId: String? = null
        for (id in ids) {
            val chars = cm.getCameraCharacteristics(id)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            if (!hasFlash) continue
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            if (facing == CameraCharacteristics.LENS_FACING_BACK) return@runCatching id
            if (fallbackId == null) fallbackId = id
        }
        fallbackId
    }.getOrNull()

    // --- System Panel Launching ---

    private fun wifiPanelIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }

    private fun requestWriteSettingsPermission() {
        toast(activity.getString(R.string.qc_err_write_settings_needed))
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${activity.packageName}")
        )
        launchPanelGuarded(intent)
    }

    private fun launchPanelGuarded(primary: Intent, fallback: Intent? = null) {
        val primaryPkg = resolvePackage(primary)
        val chosenIntent = when {
            primaryPkg != null -> primary
            fallback != null && resolvePackage(fallback) != null -> fallback
            else -> null
        }
        val chosenPkg = chosenIntent?.let { resolvePackage(it) }
        val action = QuickControlsPolicy.decidePanelAction(
            inLockTask = isStrictlyInLockTask(),
            panelResolved = chosenIntent != null,
            panelAllowedInLockTask = isPackageAllowedInLockTask(chosenPkg)
        )
        when (action) {
            ActionKind.UNAVAILABLE -> toast(activity.getString(R.string.qc_err_no_panel))
            ActionKind.BLOCKED_LOCK_TASK -> showLockTaskBlockedNotice()
            ActionKind.OPEN_PANEL -> chosenIntent?.let { openPanelIntent(it) }
            else -> Unit
        }
    }

    private fun openPanelIntent(intent: Intent) {
        runCatching {
            activity.startActivity(intent)
        }.onFailure {
            toast(activity.getString(R.string.qc_err_no_panel))
        }
    }

    private fun resolvePackage(intent: Intent): String? = runCatching {
        intent.resolveActivity(activity.packageManager)?.packageName
    }.getOrNull()

    private fun isStrictlyInLockTask(): Boolean =
        prefs.isKioskActiveNow() && policy.isInLockTaskMode() && !prefs.isAdminTemporarilyUnlocked()

    private fun showLockTaskBlockedNotice() {
        val d = com.google.android.material.dialog.MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.qc_blocked_title)
            .setMessage(R.string.qc_err_lock_task_panel)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.qc_open_admin_action) { _, _ ->
                runCatching {
                    policy.prepareForAdminActivity(activity)
                    dialog?.dismiss()
                    activity.startActivity(Intent(activity, AdminSettingsActivity::class.java))
                }
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun isPackageAllowedInLockTask(pkg: String?): Boolean {
        if (!isStrictlyInLockTask()) return true
        if (pkg == null) return false
        return pkg in DevicePolicyHelper.ESSENTIAL_SYSTEM_PACKAGES
    }

    // --- Styling helpers ---

    private fun styleHeroPill(
        card: LinearLayout,
        iconBg: FrameLayout,
        icon: ImageView,
        title: TextView,
        subtitleView: TextView,
        subtitleText: String,
        active: Boolean,
        locked: Boolean
    ) {
        val p = palette
        val bgColor = if (active) p.accentSoft else p.cardBg
        val strokeColor = if (active) p.accentStroke else p.cardStroke
        card.background = roundedCardDrawable(bgColor, strokeColor, radiusDp = 28)
        card.alpha = if (locked) 0.7f else 1f

        iconBg.background = circleDrawable(if (active) p.uiAccent else p.surfaceAlt)
        icon.imageTintList = ColorStateList.valueOf(if (active) p.onAccent else p.secondaryText)
        title.setTextColor(p.primaryText)
        subtitleView.text = subtitleText
        subtitleView.setTextColor(if (active) p.uiAccent else p.secondaryText)
    }

    private fun styleGridTile(tile: TileViews, active: Boolean, disabled: Boolean) {
        val p = palette
        tile.container.alpha = if (disabled) 0.45f else 1f
        tile.iconBg.background = circleDrawable(if (active) p.uiAccent else p.surfaceAlt)
        tile.icon.imageTintList = ColorStateList.valueOf(if (active) p.onAccent else p.secondaryText)
        tile.label.setTextColor(if (active) p.primaryText else p.secondaryText)
    }

    private fun styleCircleToggle(bg: FrameLayout, icon: ImageView, active: Boolean) {
        val p = palette
        bg.background = circleDrawable(if (active) p.uiAccent else p.surfaceAlt)
        icon.imageTintList = ColorStateList.valueOf(if (active) p.onAccent else p.secondaryText)
    }

    private fun roundedCardDrawable(fillColor: Int, strokeColor: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = activity.dp(radiusDp).toFloat()
            setColor(fillColor)
            setStroke(activity.dp(1), strokeColor)
        }

    private fun circleDrawable(fillColor: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
        }

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }
}
