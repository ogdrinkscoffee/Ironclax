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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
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
    private lateinit var emptyApps: TextView
    private lateinit var grid: RecyclerView

    /** Bumped per scan so a slow, stale result can't overwrite a newer one. */
    private var appsRequest = 0
    private var lastLoadedApps: List<AppEntry> = emptyList()
    private var hasAutoLaunchedMode = false
    private var previewDetoxMode = false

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

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, d MMM", Locale.getDefault())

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
        emptyApps = findViewById(R.id.emptyApps)

        grid = findViewById(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, gridColumns())
        grid.adapter = adapter
        grid.addItemDecoration(GridSpacing(this))

        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,
            0
        ) {
            private var hoveredMergeTargetPos = RecyclerView.NO_POSITION

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    viewHolder.itemView.animate().scaleX(1.08f).scaleY(1.08f).alpha(0.92f).setDuration(90L).start()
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
                adapter.setMergeTarget(bestTargetPos)
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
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
                        return false
                    }
                }

                hoveredMergeTargetPos = RecyclerView.NO_POSITION
                adapter.setMergeTarget(RecyclerView.NO_POSITION)
                adapter.moveItem(fromPos, toPos)
                prefs.homeItemsOrder = adapter.getCurrentItemIds()
                return true
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(90L).start()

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

    override fun onStop() {
        super.onStop()
        val power = getSystemService(PowerManager::class.java)
        if (power != null && !power.isInteractive) {
            LockScreenController.onScreenOff(this)
        }
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(unlockExpiryTick)
        batteryReceiver?.let { receiver -> runCatching { unregisterReceiver(receiver) } }
        batteryReceiver = null
    }

    // -------------------------------------------------------------------- render
    private fun renderAll() {
        renderClock()
        renderOwnerPill()
        renderPanicBanner()
        renderDetoxBanner()
        renderStreak()
        renderApps()
        renderUpdateBanner()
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
        clock.text = timeFormat.format(Date())
        dateLabel.text = dateFormat.format(Date())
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

    private fun openFolder(folderItem: HomeItem.Folder) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_folder_contents, null)
        val titleView = dialogView.findViewById<TextView>(R.id.folderTitle)
        val gridView = dialogView.findViewById<RecyclerView>(R.id.folderAppGrid)
        titleView.text = folderItem.folder.name
        val folderDialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton(R.string.done, null)
            .create()

        val folderAdapter = KioskAppAdapter(
            isProtected = { pkg -> prefs.isAppPasswordRequired(pkg) },
            onAppClick = { app ->
                folderDialog.dismiss()
                open(app)
            }
        )
        gridView.layoutManager = GridLayoutManager(this, gridColumns())
        gridView.adapter = folderAdapter
        folderAdapter.submit(folderItem.entries)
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
