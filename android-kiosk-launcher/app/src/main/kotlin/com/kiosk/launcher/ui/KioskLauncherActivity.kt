package com.kiosk.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.res.Configuration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.HoldToRemovePolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.receiver.LockScreenController
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.update.UpdateManager
import com.kiosk.launcher.update.UpdateManifest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

class KioskLauncherActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper
    private lateinit var apps: InstalledAppsRepository
    private lateinit var focus: SelfImprovementRepository
    private val adapter = KioskAppAdapter(
        isProtected = { pkg -> prefs.isAppPasswordRequired(pkg) },
        onAppClick = { open(it) },
        onFolderClick = { openFolder(it) }
    )

    private lateinit var clock: TextView
    private lateinit var dateLabel: TextView
    private lateinit var themeToggleButton: MaterialButton
    private lateinit var localeToggleButton: MaterialButton
    private lateinit var buttonStyleToggleButton: MaterialButton
    private lateinit var batteryLabel: TextView
    private lateinit var ownerPill: TextView
    private lateinit var panicBanner: TextView
    private lateinit var modeBannerRow: View
    private lateinit var modeBannerText: TextView
    private lateinit var modeActionButton: Button
    private lateinit var detoxBanner: View
    private lateinit var detoxBannerTitle: TextView
    private lateinit var detoxBannerCountdown: TextView
    private lateinit var detoxPreviewDismiss: Button
    private lateinit var streakValue: TextView
    private lateinit var streakMeta: TextView
    private lateinit var appCount: TextView
    private lateinit var openBrowserHomeButton: View
    private lateinit var appsHeaderRow: View
    private lateinit var holdRemoveBanner: View
    private lateinit var holdRemoveText: TextView
    private lateinit var holdRemoveProgress: LinearProgressIndicator
    private lateinit var emptyApps: TextView
    private lateinit var grid: RecyclerView

    /** Bumped per scan so a slow, stale result can't overwrite a newer one. */
    private var appsRequest = 0
    private var lastLoadedApps: List<AppEntry> = emptyList()
    private var hasAutoLaunchedMode = false
    private var previewDetoxMode = false

    // 10-second steady hold-to-remove tracking for the main kiosk grid
    private var holdDownX = 0f
    private var holdDownY = 0f
    private var holdDownTimeMs = 0L
    private var holdCandidate: HomeItem.App? = null
    private var holdActiveEntry: AppEntry? = null
    private var holdRemovedThisGesture = false
    private var activeFolderHoldCancel: (() -> Unit)? = null

    private lateinit var updateManager: UpdateManager
    private var pendingUpdate: UpdateManifest? = null
    private var updateCheckInFlight = false

    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            renderClock()
            renderPanicBanner()
            renderDetoxBanner()
            handler.postDelayed(this, 20_000L)
        }
    }
    private var batteryReceiver: BroadcastReceiver? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAutoLaunchedMode = savedInstanceState?.getBoolean(STATE_AUTO_LAUNCHED_MODE, false) ?: false
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
        apps = InstalledAppsRepository(this)
        focus = SelfImprovementRepository(this)
        updateManager = UpdateManager(this)

        setContentView(R.layout.activity_kiosk_launcher)
        hideSystemBars()

        clock = findViewById<TextView>(R.id.clock).apply { applyMonoTypography(bold = true) }
        dateLabel = findViewById(R.id.dateLabel)
        themeToggleButton = findViewById(R.id.themeToggleButton)
        localeToggleButton = findViewById(R.id.localeToggleButton)
        buttonStyleToggleButton = findViewById(R.id.buttonStyleToggleButton)
        batteryLabel = findViewById<TextView>(R.id.batteryLabel).apply { applyMonoTypography() }
        ownerPill = findViewById<TextView>(R.id.ownerPill).apply { applyMonoTypography(bold = true) }
        panicBanner = findViewById(R.id.panicBanner)
        modeBannerRow = findViewById(R.id.modeBannerRow)
        modeBannerText = findViewById(R.id.modeBannerText)
        modeActionButton = findViewById(R.id.modeActionButton)
        detoxBanner = findViewById(R.id.detoxBanner)
        detoxBannerTitle = findViewById(R.id.detoxBannerTitle)
        detoxBannerCountdown = findViewById(R.id.detoxBannerCountdown)
        detoxPreviewDismiss = findViewById(R.id.detoxPreviewDismiss)
        previewDetoxMode = intent?.getBooleanExtra(EXTRA_PREVIEW_DETOX, false) == true
        detoxPreviewDismiss.setOnClickListener {
            previewDetoxMode = false
            intent?.removeExtra(EXTRA_PREVIEW_DETOX)
            renderDetoxBanner()
            startActivity(Intent(this, AdminSettingsActivity::class.java))
        }
        streakValue = findViewById<TextView>(R.id.streakValue).apply { applyDisplayTypography(condensed = true) }
        streakMeta = findViewById(R.id.streakMeta)
        appCount = findViewById<TextView>(R.id.appCount).apply { applyMonoTypography() }
        openBrowserHomeButton = findViewById(R.id.openBrowserHomeButton)
        appsHeaderRow = findViewById(R.id.appsHeaderRow)
        holdRemoveBanner = findViewById(R.id.holdRemoveBanner)
        holdRemoveText = findViewById(R.id.holdRemoveText)
        holdRemoveProgress = findViewById(R.id.holdRemoveProgress)
        emptyApps = findViewById(R.id.emptyApps)

        grid = findViewById(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, gridColumns())
        grid.adapter = adapter
        grid.addItemDecoration(GridSpacing(this))

        val maxHoldDriftPx = HoldToRemovePolicy.MAX_DRAG_DRIFT_DP * resources.displayMetrics.density
        grid.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelHoldToRemove()
                        holdRemovedThisGesture = false
                        if (prefs.holdToRemoveApps) {
                            val child = rv.findChildViewUnder(e.x, e.y)
                            val pos = child?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
                            val item = adapter.getItem(pos) as? HomeItem.App
                            if (item != null) {
                                holdCandidate = item
                                holdDownX = e.x
                                holdDownY = e.y
                                holdDownTimeMs = SystemClock.uptimeMillis()
                            }
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (holdCandidate != null && HoldToRemovePolicy.shouldCancelForMovement(
                                e.x - holdDownX,
                                e.y - holdDownY,
                                maxHoldDriftPx
                            )
                        ) {
                            holdCandidate = null
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        holdCandidate = null
                    }
                }
                return false
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = Unit
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        })

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            private var hoveredMergeTargetPos = RecyclerView.NO_POSITION

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    viewHolder.itemView.animate().scaleX(1.08f).scaleY(1.08f).alpha(0.92f).setDuration(90L).start()
                    val pos = viewHolder.bindingAdapterPosition
                    val dragged = adapter.getItem(pos) as? HomeItem.App
                    val candidate = holdCandidate
                    if (prefs.holdToRemoveApps && dragged != null && candidate != null && dragged.id == candidate.id) {
                        beginHoldToRemove(dragged.entry)
                    } else {
                        cancelHoldToRemove()
                    }
                } else if (actionState == ItemTouchHelper.ACTION_STATE_IDLE) {
                    cancelHoldToRemove()
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || !isCurrentlyActive) return
                if (holdRemovedThisGesture) return

                if (HoldToRemovePolicy.shouldCancelForMovement(dX, dY, maxHoldDriftPx)) {
                    cancelHoldToRemove()
                }

                val fromPos = viewHolder.bindingAdapterPosition
                val dragged = adapter.getItem(fromPos)
                if (dragged !is HomeItem.App) {
                    hoveredMergeTargetPos = RecyclerView.NO_POSITION
                    adapter.setMergeTarget(RecyclerView.NO_POSITION)
                    return
                }

                val draggedCx = viewHolder.itemView.left + viewHolder.itemView.translationX + viewHolder.itemView.width / 2f
                val draggedCy = viewHolder.itemView.top + viewHolder.itemView.translationY + viewHolder.itemView.height / 2f

                var bestTargetPos = RecyclerView.NO_POSITION
                var bestDist = Float.MAX_VALUE
                for (i in 0 until recyclerView.childCount) {
                    val child = recyclerView.getChildAt(i)
                    val vh = recyclerView.getChildViewHolder(child)
                    if (vh === viewHolder) continue
                    val targetPos = vh.bindingAdapterPosition
                    if (targetPos == RecyclerView.NO_POSITION) continue
                    val targetItem = adapter.getItem(targetPos)
                    if (targetItem !is HomeItem.App && targetItem !is HomeItem.Folder) continue

                    val targetCx = child.left + child.width / 2f
                    val targetCy = child.top + child.height / 2f
                    val dist = hypot(draggedCx - targetCx, draggedCy - targetCy)
                    val threshold = child.width * 0.38f
                    if (dist <= threshold && dist < bestDist) {
                        bestDist = dist
                        bestTargetPos = targetPos
                    }
                }
                hoveredMergeTargetPos = bestTargetPos
                if (bestTargetPos != RecyclerView.NO_POSITION) {
                    cancelHoldToRemove()
                }
                adapter.setMergeTarget(bestTargetPos)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                if (holdRemovedThisGesture) return false
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos == RecyclerView.NO_POSITION || toPos == RecyclerView.NO_POSITION) return false

                val dragged = adapter.getItem(fromPos)
                val targetItem = adapter.getItem(toPos)
                if (dragged is HomeItem.App && (targetItem is HomeItem.App || targetItem is HomeItem.Folder)) {
                    val draggedCx = viewHolder.itemView.left + viewHolder.itemView.translationX + viewHolder.itemView.width / 2f
                    val draggedCy = viewHolder.itemView.top + viewHolder.itemView.translationY + viewHolder.itemView.height / 2f
                    val targetCx = target.itemView.left + target.itemView.width / 2f
                    val targetCy = target.itemView.top + target.itemView.height / 2f
                    val dist = hypot(draggedCx - targetCx, draggedCy - targetCy)
                    if (dist <= target.itemView.width * 0.42f || hoveredMergeTargetPos == toPos) {
                        hoveredMergeTargetPos = toPos
                        adapter.setMergeTarget(toPos)
                        cancelHoldToRemove()
                        return false
                    }
                }

                hoveredMergeTargetPos = RecyclerView.NO_POSITION
                adapter.setMergeTarget(RecyclerView.NO_POSITION)
                cancelHoldToRemove()
                adapter.moveItem(fromPos, toPos)
                prefs.homeItemsOrder = adapter.getCurrentItemIds()
                return true
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(90L).start()
                cancelHoldToRemove()

                if (holdRemovedThisGesture) {
                    holdRemovedThisGesture = false
                    hoveredMergeTargetPos = RecyclerView.NO_POSITION
                    adapter.setMergeTarget(RecyclerView.NO_POSITION)
                    return
                }

                val mergePos = hoveredMergeTargetPos
                val fromPos = viewHolder.bindingAdapterPosition
                hoveredMergeTargetPos = RecyclerView.NO_POSITION
                adapter.setMergeTarget(RecyclerView.NO_POSITION)

                if (mergePos != RecyclerView.NO_POSITION && mergePos != fromPos && fromPos != RecyclerView.NO_POSITION) {
                    val dragged = adapter.getItem(fromPos) as? HomeItem.App
                    val target = adapter.getItem(mergePos)
                    if (dragged != null && target != null) {
                        val currentOrder = adapter.getCurrentItemIds().toMutableList()
                        when (target) {
                            is HomeItem.App -> {
                                val created = prefs.createFolder(
                                    getString(R.string.folder_default_name),
                                    listOf(target.entry.packageName, dragged.entry.packageName)
                                )
                                val targetIndex = currentOrder.indexOf(target.id)
                                if (targetIndex >= 0) {
                                    currentOrder[targetIndex] = "folder:${created.id}"
                                }
                                currentOrder.remove(dragged.id)
                                prefs.homeItemsOrder = currentOrder
                                toast(getString(R.string.folder_created_toast))
                                renderAppGrid(lastLoadedApps)
                                return
                            }
                            is HomeItem.Folder -> {
                                val mergedPkgs = (target.folder.packageNames + dragged.entry.packageName).distinct()
                                prefs.updateFolder(target.folder.id, target.folder.name, mergedPkgs)
                                currentOrder.remove(dragged.id)
                                prefs.homeItemsOrder = currentOrder
                                toast(
                                    getString(
                                        R.string.folder_app_added_fmt,
                                        dragged.entry.label,
                                        target.folder.name
                                    )
                                )
                                renderAppGrid(lastLoadedApps)
                                return
                            }
                        }
                    }
                }
                prefs.homeItemsOrder = adapter.getCurrentItemIds()
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        touchHelper.attachToRecyclerView(grid)

        openBrowserHomeButton.setOnClickListener {
            startActivity(Intent(this, KioskBrowserActivity::class.java))
        }
        themeToggleButton.setOnClickListener { toggleThemeMode() }
        localeToggleButton.setOnClickListener { toggleLocaleMode() }
        buttonStyleToggleButton.setOnClickListener { toggleButtonStyle() }
        findViewById<View>(R.id.markCleanDay).setOnClickListener {
            val logged = prefs.markTodayClean()
            toast(getString(if (logged) R.string.streak_logged_today else R.string.streak_already_logged))
            renderStreak()
        }
        findViewById<View>(R.id.focusButton).setOnClickListener {
            startActivity(Intent(this, SelfImprovementActivity::class.java))
        }
        findViewById<View>(R.id.adminButton).setOnClickListener {
            if (showDigitalDetoxLockIfActive()) return@setOnClickListener
            PinGate.prompt(this, getString(R.string.pin_title_admin)) {
                startActivity(Intent(this, AdminSettingsActivity::class.java))
            }
        }
        // True 1-tap Emergency Panic Button: wipes clipboard, closes/locks apps, pins dashboard
        findViewById<View>(R.id.panicButton).setOnClickListener {
            panic()
        }
        // Dismissing a new-build prompt keeps the launcher quiet about that version.
        findViewById<View>(R.id.updateButton).setOnClickListener {
            if (showDigitalDetoxLockIfActive()) return@setOnClickListener
            pendingUpdate?.let { manifest ->
                startActivity(
                    Intent(this, AdminSettingsActivity::class.java)
                        .putExtra(AdminSettingsActivity.EXTRA_UPDATE_VERSION, manifest.versionCode)
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_AUTO_LAUNCHED_MODE, hasAutoLaunchedMode)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // A Home press must always reach the grid rather than bouncing straight back into the pinned app.
        hasAutoLaunchedMode = true
        previewDetoxMode = intent.getBooleanExtra(EXTRA_PREVIEW_DETOX, false)
    }

    override fun onResume() {
        super.onResume()
        // Returning to Kiosk Home always ends any temporary System Settings admin unlock window.
        if (prefs.isAdminTemporarilyUnlocked()) {
            prefs.endTemporaryAdminWindow()
            policy.applyPolicy()
        }
        syncSystemBars()
        ScreenLockService.sync(this)
        renderAll()
        LockScreenController.onKioskVisible(this)
        // Idempotent: only enters when this is a device owner kiosk with no admin
        // unlock window open, and does nothing while lock task is already held.
        policy.enterLockTask(this)
        policy.syncPrivateDnsIfNeeded()
        // The window must close on its own even if the admin never returns to Home, so a
        // "5 minute" unlock cannot silently stay open for the rest of the session.
        scheduleUnlockExpiry()
        checkForUpdate()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            syncSystemBars()
            LockScreenController.onKioskVisible(this)
        }
    }

    /** Re-applies policy when the admin unlock window runs out while the kiosk is open. */
    private fun scheduleUnlockExpiry() {
        handler.removeCallbacks(unlockExpiryTick)
        if (prefs.isAdminTemporarilyUnlocked()) {
            handler.post(unlockExpiryTick)
        }
    }

    private val unlockExpiryTick = object : Runnable {
        override fun run() {
            if (!prefs.isAdminTemporarilyUnlocked()) {
                prefs.endTemporaryAdminWindow()
                policy.applyPolicy()
                renderOwnerPill()
                renderModeBanner(lastLoadedApps.filter { prefs.isAllowed(it.packageName) })
                toast(getString(R.string.admin_window_closed))
                return
            }
            // Coarse polling is enough for a policy re-apply and keeps the device idle.
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onStart() {
        super.onStart()
        registerBattery()
        handler.post(clockTick)
    }

    override fun onPause() {
        super.onPause()
        cancelHoldToRemove()
        activeFolderHoldCancel?.invoke()
    }

    override fun onStop() {
        super.onStop()
        val power = getSystemService(PowerManager::class.java)
        if (power != null && !power.isInteractive) {
            LockScreenController.onScreenOff(this)
        }
        cancelHoldToRemove()
        activeFolderHoldCancel?.invoke()
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(unlockExpiryTick)
        batteryReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        batteryReceiver = null
    }

    // -------------------------------------------------------------------- render
    private fun renderAll() {
        renderClock()
        renderAppearanceToggles()
        renderOwnerPill()
        renderPanicBanner()
        renderDetoxBanner()
        renderStreak()
        renderApps()
        renderUpdateBanner()
        AppearanceController.applyButtonStyle(findViewById(R.id.root), prefs.buttonStyle)
    }

    private fun renderDetoxBanner() {
        val now = System.currentTimeMillis()
        val active = prefs.isDigitalDetoxActive(now)
        when {
            active && prefs.digitalDetoxShowOnHome -> {
                val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs(now))
                detoxBanner.visibility = View.VISIBLE
                detoxBannerTitle.setText(R.string.detox_home_title)
                detoxBannerCountdown.text = getString(R.string.detox_home_countdown_fmt, remaining)
                detoxPreviewDismiss.visibility = View.GONE
            }
            previewDetoxMode -> {
                val duration = DigitalDetoxPolicy.formatDurationShort(prefs.digitalDetoxDurationMinutes)
                detoxBanner.visibility = View.VISIBLE
                detoxBannerTitle.setText(R.string.detox_home_preview_title)
                detoxBannerCountdown.text = getString(R.string.detox_home_preview_fmt, duration)
                detoxPreviewDismiss.visibility = View.VISIBLE
            }
            else -> {
                detoxBanner.visibility = View.GONE
            }
        }
    }

    private fun showDigitalDetoxLockIfActive(): Boolean {
        val now = System.currentTimeMillis()
        if (!prefs.isDigitalDetoxActive(now)) return false
        val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs(now))
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.detox_admin_locked_title)
            .setMessage(getString(R.string.detox_admin_locked_body_fmt, remaining))
            .setPositiveButton(android.R.string.ok, null)
            .show()
        return true
    }

    /**
     * Checks at most once a day in the background. Failures are silent: an offline kiosk
     * must look exactly like an up-to-date one, and Admin still has a manual check.
     */
    private fun checkForUpdate() {
        if (updateCheckInFlight || pendingUpdate != null) return
        if (!updateManager.hasFeed()) return
        val sinceLast = System.currentTimeMillis() - prefs.lastUpdateCheckMs
        if (prefs.lastUpdateCheckMs > 0L && sinceLast < UPDATE_CHECK_INTERVAL_MS) return

        updateCheckInFlight = true
        updateManager.check { manifest ->
            updateCheckInFlight = false
            if (isFinishing || isDestroyed) return@check
            if (updateManager.isUpdateAvailable(manifest) && !updateManager.isSkipped(manifest)) {
                pendingUpdate = manifest
                renderUpdateBanner()
            }
        }
    }

    private fun renderUpdateBanner() {
        val banner = findViewById<View>(R.id.updateBanner)
        val label = findViewById<TextView>(R.id.updateBannerText)
        val manifest = pendingUpdate
        if (manifest == null) {
            banner.visibility = View.GONE
            return
        }
        banner.visibility = View.VISIBLE
        label.text = getString(R.string.update_available_fmt, manifest.versionName)
        findViewById<TextView>(R.id.updateButton).setText(R.string.update_action)
    }

    private fun renderClock() {
        val now = Date()
        val locale = AppearanceController.currentLocale(this)
        clock.text = SimpleDateFormat("HH:mm", locale).format(now)
        dateLabel.text = SimpleDateFormat("EEE, d MMM", locale).format(now)
    }

    private fun renderAppearanceToggles() {
        val isDark = AppearanceController.isEffectiveDark(this, prefs)
        if (isDark) {
            themeToggleButton.setText(R.string.theme_switch_to_light)
            themeToggleButton.setIconResource(R.drawable.ic_theme_light)
            themeToggleButton.contentDescription = getString(R.string.theme_switch_to_light_desc)
        } else {
            themeToggleButton.setText(R.string.theme_switch_to_dark)
            themeToggleButton.setIconResource(R.drawable.ic_theme_dark)
            themeToggleButton.contentDescription = getString(R.string.theme_switch_to_dark_desc)
        }

        val isArabic = AppearanceController.isEffectiveArabic(this, prefs)
        if (isArabic) {
            localeToggleButton.setText(R.string.locale_switch_to_english)
            localeToggleButton.contentDescription = getString(R.string.locale_switch_to_english_desc)
        } else {
            localeToggleButton.setText(R.string.locale_switch_to_arabic)
            localeToggleButton.contentDescription = getString(R.string.locale_switch_to_arabic_desc)
        }

        val is3D = AppearancePolicy.is3D(prefs.buttonStyle)
        if (is3D) {
            buttonStyleToggleButton.setText(R.string.button_style_3d)
            buttonStyleToggleButton.setIconResource(R.drawable.ic_button_style_3d)
            buttonStyleToggleButton.contentDescription = getString(R.string.button_style_switch_to_2d)
        } else {
            buttonStyleToggleButton.setText(R.string.button_style_2d)
            buttonStyleToggleButton.setIconResource(R.drawable.ic_button_style_2d)
            buttonStyleToggleButton.contentDescription = getString(R.string.button_style_switch_to_3d)
        }
    }

    private fun toggleButtonStyle() {
        val next = AppearancePolicy.nextToggledButtonStyle(prefs.buttonStyle)
        prefs.buttonStyle = next
        renderAppearanceToggles()
        AppearanceController.applyButtonStyle(findViewById(R.id.root), next)
    }

    private fun toggleThemeMode() {
        val systemIsNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val next = AppearancePolicy.nextToggledTheme(prefs.themeMode, systemIsNight)
        prefs.themeMode = next
        prefs.logPolicy(
            getString(
                if (next == AppearancePolicy.THEME_LIGHT) R.string.log_theme_light else R.string.log_theme_dark
            )
        )
        hasAutoLaunchedMode = true
        AppearanceController.applyTheme(next)
    }

    private fun toggleLocaleMode() {
        val currentLang = AppearanceController.currentLocale(this).language
        val next = AppearancePolicy.nextToggledLocale(prefs.appLocale, currentLang)
        prefs.appLocale = next
        prefs.logPolicy(
            getString(
                if (next == AppearancePolicy.LOCALE_AR) R.string.log_locale_arabic else R.string.log_locale_english
            )
        )
        hasAutoLaunchedMode = true
        AppearanceController.applyLocale(next)
    }

    private fun renderOwnerPill() {
        val isOwner = policy.isDeviceOwner
        ownerPill.setText(if (isOwner) R.string.pill_device_owner else R.string.pill_preview)
    }

    private fun renderPanicBanner() {
        val mins = prefs.panicRemainingMinutes()
        if (mins > 0) {
            panicBanner.visibility = View.VISIBLE
            panicBanner.text = getString(R.string.panic_banner_fmt, mins)
        } else {
            panicBanner.visibility = View.GONE
        }
    }

    private fun renderModeBanner(visibleApps: List<AppEntry>) {
        val panicLocked = prefs.isPanicLocked()
        openBrowserHomeButton.visibility = if (
            !panicLocked &&
            prefs.showBrowserOnHome &&
            prefs.kioskMode == KioskPreferences.MODE_MULTI
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (panicLocked) {
            modeBannerRow.visibility = View.GONE
            return
        }
        when (prefs.kioskMode) {
            KioskPreferences.MODE_BROWSER -> {
                modeBannerRow.visibility = View.VISIBLE
                modeBannerText.setText(R.string.mode_browser_banner)
                modeActionButton.setText(R.string.open_kiosk_browser)
                modeActionButton.setOnClickListener {
                    startActivity(Intent(this, KioskBrowserActivity::class.java))
                }
                if (!hasAutoLaunchedMode) {
                    hasAutoLaunchedMode = true
                    startActivity(Intent(this, KioskBrowserActivity::class.java))
                }
            }
            KioskPreferences.MODE_SINGLE -> {
                val pinned = visibleApps.firstOrNull()
                if (pinned != null) {
                    modeBannerRow.visibility = View.VISIBLE
                    modeBannerText.text = getString(R.string.mode_single_banner_fmt, pinned.label)
                    modeActionButton.setText(R.string.open_single_app)
                    modeActionButton.setOnClickListener { open(pinned) }
                    if (!hasAutoLaunchedMode) {
                        hasAutoLaunchedMode = true
                        open(pinned)
                    }
                } else {
                    modeBannerRow.visibility = View.GONE
                }
            }
            else -> {
                modeBannerRow.visibility = View.GONE
                hasAutoLaunchedMode = false
            }
        }
    }

    private fun renderStreak() {
        streakValue.text = prefs.streak.toString()
        val progress = focus.todayHabitProgress()
        streakMeta.text = getString(
            R.string.streak_meta_fmt,
            prefs.bestStreak,
            progress.completed,
            progress.total
        )
    }

    private fun renderApps() {
        val request = ++appsRequest
        apps.launchableAsync { all ->
            if (request != appsRequest || isFinishing || isDestroyed) return@launchableAsync
            lastLoadedApps = all
            renderAppGrid(all)
        }
    }

    private fun renderAppGrid(all: List<AppEntry>) {
        val visible = all.filter { prefs.isAllowed(it.packageName) }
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

        val allItemsMap = (folderItems + standaloneApps).associateBy { it.id }
        val order = prefs.homeItemsOrder
        val orderedItems = mutableListOf<HomeItem>()

        for (id in order) {
            allItemsMap[id]?.let {
                orderedItems.add(it)
            }
        }
        for (item in (folderItems + standaloneApps)) {
            if (item !in orderedItems) {
                orderedItems.add(item)
            }
        }

        adapter.submitItems(orderedItems)
        appCount.text = if (prefs.allowAllApps) {
            getString(R.string.apps_count_all_fmt, visible.size)
        } else {
            getString(R.string.apps_count_allowed_fmt, visible.size, all.size)
        }

        val orderedApps = orderedItems.flatMap { item ->
            when (item) {
                is HomeItem.App -> listOf(item.entry)
                is HomeItem.Folder -> item.entries
            }
        }
        renderModeBanner(orderedApps)

        val empty = orderedItems.isEmpty()
        grid.visibility = if (empty) View.GONE else View.VISIBLE
        emptyApps.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            emptyApps.setText(
                if (all.isEmpty()) R.string.no_launchable_apps else R.string.no_allowlisted_apps
            )
        }
    }

    private fun beginHoldToRemove(entry: AppEntry) {
        handler.removeCallbacks(holdProgressTick)
        holdActiveEntry = entry
        if (holdDownTimeMs == 0L) {
            holdDownTimeMs = SystemClock.uptimeMillis()
        }
        handler.post(holdProgressTick)
    }

    private fun cancelHoldToRemove() {
        handler.removeCallbacks(holdProgressTick)
        holdCandidate = null
        holdActiveEntry = null
        if (::holdRemoveBanner.isInitialized) {
            holdRemoveBanner.visibility = View.GONE
            holdRemoveProgress.progress = 0
        }
        if (::appsHeaderRow.isInitialized) {
            appsHeaderRow.visibility = View.VISIBLE
        }
    }

    private val holdProgressTick = object : Runnable {
        override fun run() {
            val entry = holdActiveEntry ?: return
            if (!prefs.holdToRemoveApps || isFinishing || isDestroyed) {
                cancelHoldToRemove()
                return
            }
            val elapsed = (SystemClock.uptimeMillis() - holdDownTimeMs).coerceAtLeast(0L)
            if (HoldToRemovePolicy.isHoldComplete(prefs.holdToRemoveApps, elapsed)) {
                holdRemovedThisGesture = true
                grid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val now = SystemClock.uptimeMillis()
                val cancelTouch = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
                try {
                    grid.dispatchTouchEvent(cancelTouch)
                } finally {
                    cancelTouch.recycle()
                }
                cancelHoldToRemove()
                removeAppByHold(entry)
                return
            }
            if (HoldToRemovePolicy.shouldRevealCountdown(prefs.holdToRemoveApps, elapsed)) {
                val remaining = HoldToRemovePolicy.remainingSeconds(elapsed)
                val progress = HoldToRemovePolicy.progressPercent(elapsed)
                appsHeaderRow.visibility = View.INVISIBLE
                holdRemoveBanner.visibility = View.VISIBLE
                holdRemoveText.text = getString(R.string.hold_remove_countdown_fmt, entry.label, remaining)
                holdRemoveProgress.progress = progress
            }
            handler.postDelayed(this, HOLD_TICK_MS)
        }
    }

    private fun removeAppByHold(entry: AppEntry) {
        val visibleSnapshot = lastLoadedApps
            .filter { prefs.isAllowed(it.packageName) }
            .map { it.packageName }
        if (!prefs.removeAppFromKioskScreen(entry.packageName, visibleSnapshot)) return
        prefs.logPolicy(getString(R.string.log_app_removed_hold_fmt, entry.label))
        policy.applyPolicy()
        toast(getString(R.string.app_removed_hold_toast_fmt, entry.label))
        renderAppGrid(lastLoadedApps)
    }

    private fun openFolder(folderItem: HomeItem.Folder) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_folder_contents, null)
        val titleView = dialogView.findViewById<TextView>(R.id.folderTitle)
        val folderHoldBanner = dialogView.findViewById<View>(R.id.folderHoldRemoveBanner)
        val folderHoldText = dialogView.findViewById<TextView>(R.id.folderHoldRemoveText)
        val folderHoldProgress = dialogView.findViewById<LinearProgressIndicator>(R.id.folderHoldRemoveProgress)
        val gridView = dialogView.findViewById<RecyclerView>(R.id.folderAppGrid)
        titleView.text = folderItem.folder.name
        val folderDialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton(R.string.done, null)
            .create()

        var folderHoldDownX = 0f
        var folderHoldDownY = 0f
        var folderHoldDownTimeMs = 0L
        var folderHoldTarget: AppEntry? = null
        var folderHoldTargetView: View? = null
        var folderHoldIntercepted = false
        val maxHoldDriftPx = HoldToRemovePolicy.MAX_DRAG_DRIFT_DP * resources.displayMetrics.density

        lateinit var folderAdapter: KioskAppAdapter
        var folderTick: Runnable? = null

        val cancelFolderHold = {
            folderTick?.let { handler.removeCallbacks(it) }
            folderHoldTargetView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(80L)?.start()
            folderHoldTarget = null
            folderHoldTargetView = null
            folderHoldIntercepted = false
            folderHoldBanner.visibility = View.GONE
            folderHoldProgress.progress = 0
            titleView.visibility = View.VISIBLE
        }
        activeFolderHoldCancel = cancelFolderHold

        folderTick = object : Runnable {
            override fun run() {
                val target = folderHoldTarget ?: return
                if (!prefs.holdToRemoveApps || !folderDialog.isShowing || isFinishing || isDestroyed) {
                    cancelFolderHold()
                    return
                }
                val elapsed = (SystemClock.uptimeMillis() - folderHoldDownTimeMs).coerceAtLeast(0L)
                if (HoldToRemovePolicy.isHoldComplete(prefs.holdToRemoveApps, elapsed)) {
                    gridView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    cancelFolderHold()
                    removeAppByHold(target)
                    val remainingFolder = prefs.homeFolders().firstOrNull { it.id == folderItem.folder.id }
                    val remainingApps = remainingFolder?.packageNames
                        ?.mapNotNull { pkg -> lastLoadedApps.firstOrNull { it.packageName == pkg } }
                        .orEmpty()
                    if (remainingApps.isEmpty()) {
                        folderDialog.dismiss()
                    } else {
                        folderAdapter.submit(remainingApps)
                    }
                    return
                }
                if (HoldToRemovePolicy.shouldRevealCountdown(prefs.holdToRemoveApps, elapsed)) {
                    if (!folderHoldIntercepted) {
                        folderHoldIntercepted = true
                        folderHoldTargetView?.animate()?.scaleX(1.06f)?.scaleY(1.06f)?.setDuration(90L)?.start()
                    }
                    val remaining = HoldToRemovePolicy.remainingSeconds(elapsed)
                    val progress = HoldToRemovePolicy.progressPercent(elapsed)
                    titleView.visibility = View.INVISIBLE
                    folderHoldBanner.visibility = View.VISIBLE
                    folderHoldText.text = getString(R.string.hold_remove_countdown_fmt, target.label, remaining)
                    folderHoldProgress.progress = progress
                }
                handler.postDelayed(this, HOLD_TICK_MS)
            }
        }

        folderAdapter = KioskAppAdapter(
            isProtected = { pkg -> prefs.isAppPasswordRequired(pkg) },
            onAppClick = { app ->
                if (folderHoldIntercepted) return@KioskAppAdapter
                cancelFolderHold()
                folderDialog.dismiss()
                open(app)
            }
        )
        gridView.layoutManager = GridLayoutManager(this, gridColumns())
        gridView.adapter = folderAdapter
        folderAdapter.submit(folderItem.entries)

        gridView.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelFolderHold()
                        if (prefs.holdToRemoveApps) {
                            val child = rv.findChildViewUnder(e.x, e.y)
                            val pos = child?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
                            val item = folderAdapter.getItem(pos) as? HomeItem.App
                            if (item != null) {
                                folderHoldTarget = item.entry
                                folderHoldTargetView = child
                                folderHoldDownX = e.x
                                folderHoldDownY = e.y
                                folderHoldDownTimeMs = SystemClock.uptimeMillis()
                                folderTick?.let { handler.postDelayed(it, HOLD_TICK_MS) }
                            }
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (folderHoldTarget != null && HoldToRemovePolicy.shouldCancelForMovement(
                                e.x - folderHoldDownX,
                                e.y - folderHoldDownY,
                                maxHoldDriftPx
                            )
                        ) {
                            cancelFolderHold()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val wasIntercepted = folderHoldIntercepted
                        cancelFolderHold()
                        if (wasIntercepted) return true
                    }
                }
                return folderHoldIntercepted
            }

            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
                if (e.actionMasked == MotionEvent.ACTION_MOVE && folderHoldTarget != null) {
                    if (HoldToRemovePolicy.shouldCancelForMovement(
                            e.x - folderHoldDownX,
                            e.y - folderHoldDownY,
                            maxHoldDriftPx
                        )
                    ) {
                        cancelFolderHold()
                    }
                } else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    cancelFolderHold()
                }
            }

            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
        })

        folderDialog.setOnDismissListener {
            cancelFolderHold()
            if (activeFolderHoldCancel === cancelFolderHold) {
                activeFolderHoldCancel = null
            }
        }
        folderDialog.show()
    }

    // ------------------------------------------------------------------- actions
    private fun open(entry: AppEntry) {
        if (prefs.isPanicLocked()) {
            toast(getString(R.string.panic_app_blocked))
            return
        }
        if (!prefs.isAllowed(entry.packageName)) {
            toast(getString(R.string.app_not_allowed_fmt, entry.label))
            return
        }
        if (prefs.isAppPasswordRequired(entry.packageName)) {
            PinGate.promptAppPassword(this, entry.label) { launchAllowedApp(entry) }
            return
        }
        launchAllowedApp(entry)
    }

    private fun launchAllowedApp(entry: AppEntry) {
        if (!apps.launch(entry.packageName)) {
            toast(getString(R.string.cannot_open_app_fmt, entry.label))
        }
    }

    private fun panic() {
        policy.wipeClipboard()
        prefs.triggerPanicLockdown()
        policy.applyPolicy()
        renderPanicBanner()
        renderModeBanner(lastLoadedApps.filter { prefs.isAllowed(it.packageName) })
        toast(getString(R.string.panic_toast))
    }

    // -------------------------------------------------------------------- chrome
    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        syncSystemBars()

        val root = findViewById<View>(R.id.root)
        val base = dp(20)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                bars.left + base,
                bars.top + base,
                bars.right + base,
                bars.bottom + base
            )
            insets
        }
    }

    private fun syncSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        syncSystemBarAppearance(prefs)
        // Never hide the navigation bar: under lock task it is the Home button SystemUI offers.
        controller.show(WindowInsetsCompat.Type.navigationBars())
        if (!prefs.statusBarLocked || prefs.isAdminTemporarilyUnlocked()) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun registerBattery() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) batteryLabel.text = "${level * 100 / scale}%"
            }
        }
        batteryReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    private fun gridColumns(): Int =
        (resources.configuration.screenWidthDp / 104).coerceIn(3, 6)

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_PREVIEW_DETOX = "preview_detox"
        private const val STATE_AUTO_LAUNCHED_MODE = "auto_launched_mode"

        /** Launcher-side update check is quiet and rate-limited; Admin can force one. */
        private const val UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        private const val HOLD_TICK_MS = 100L
    }

    private class GridSpacing(context: Context) : RecyclerView.ItemDecoration() {
        private val gap = (6 * context.resources.displayMetrics.density).toInt()

        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State
        ) {
            outRect.set(gap, gap, gap, gap)
        }
    }
}
