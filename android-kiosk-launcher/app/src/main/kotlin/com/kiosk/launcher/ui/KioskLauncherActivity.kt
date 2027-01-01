package com.kiosk.launcher.ui

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.content.res.Configuration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.AppearancePolicy
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.DigitalDetoxPolicy
import com.kiosk.launcher.admin.HoldToRemovePolicy
import com.kiosk.launcher.admin.HomeLayoutPolicy
import com.kiosk.launcher.admin.LockScreenIdlePolicy
import com.kiosk.launcher.data.AppEntry
import com.kiosk.launcher.data.InstalledAppsRepository
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.receiver.LockScreenController
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.service.ScreenLockService
import com.kiosk.launcher.update.UpdateManager
import com.kiosk.launcher.update.UpdateManifest
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.hypot

class KioskLauncherActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper
    private lateinit var apps: InstalledAppsRepository
    private lateinit var focus: SelfImprovementRepository
    private val adapter = KioskAppAdapter(
        isProtected = { pkg -> prefs.isAppPasswordRequired(pkg) },
        isFolderProtected = { folderId -> prefs.isFolderProtected(folderId) },
        onAppClick = { open(it) },
        onFolderClick = { openFolder(it) },
        onMoveStep = { pos, delta -> moveHomeTileByStep(pos, delta) },
        appIconProvider = { entry -> AppIconRenderer.renderAppIconFastOrPlaceholder(this, prefs, entry, homeIconSizePx()) },
        folderIconProvider = { folderItem ->
            AppIconRenderer.renderFolderIcon(
                this,
                prefs,
                folderItem.entries.size,
                sizePx = homeIconSizePx(),
                isLocked = folderItem.folder.isLocked,
                folderId = folderItem.folder.id
            )
        }
    )

    private fun homeIconSizePx(): Int {
        val baseDp = HomeLayoutPolicy.clampIconSizeDp(prefs.homeIconSizeDp)
        val resolvedDp = if (HomeLayoutPolicy.isListMode(prefs.homeLayoutMode)) {
            HomeLayoutPolicy.listIconSizeDp(baseDp)
        } else {
            baseDp
        }
        return dp(resolvedDp)
    }

    private lateinit var clock: TextView
    private lateinit var dateLabel: TextView
    private lateinit var clearRamButton: ImageButton
    private lateinit var homeWallpaperImage: ImageView
    private lateinit var homeWallpaperScrim: View
    private lateinit var themeToggleButton: MaterialButton
    private lateinit var localeToggleButton: MaterialButton
    private lateinit var quickControlsButton: MaterialButton
    private var activeQuickControlsSheet: QuickControlsSheet? = null
    private var activeAppsSheet: ActiveAppsHelperSheet? = null
    private var ramCleanInFlight = false
    private var lastInteractionElapsedMs = 0L
    private val bluetoothPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            activeQuickControlsSheet?.refreshState()
        }
    private val wallpaperPickerLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                saveCustomWallpaper(uri)
            }
        }
    private lateinit var batteryLabel: TextView
    private lateinit var panicBanner: TextView
    private lateinit var modeBannerRow: View
    private lateinit var modeBannerText: TextView
    private lateinit var modeActionButton: Button
    private lateinit var detoxBanner: View
    private lateinit var detoxBannerTitle: TextView
    private lateinit var detoxBannerCountdown: TextView
    private lateinit var detoxPreviewDismiss: Button
    private lateinit var previewSetupBanner: View
    private lateinit var previewSetupActionButton: MaterialButton
    private lateinit var previewSetupDismissButton: MaterialButton
    private lateinit var streakValue: TextView
    private lateinit var streakMeta: TextView
    private lateinit var statusStripRow: View
    private lateinit var appTitleLabel: TextView
    private lateinit var dateUtilityRow: View
    private lateinit var streakCard: View
    private lateinit var appCount: TextView
    private lateinit var homeAppSearchRow: View
    private lateinit var homeAppSearchInput: EditText
    private lateinit var homeAppSearchClear: View
    private lateinit var hiddenAppsButton: MaterialButton
    private lateinit var reorderHomeButton: View
    private lateinit var openBrowserHomeButton: View
    private lateinit var appsHeaderRow: View
    private lateinit var holdRemoveBanner: View
    private lateinit var holdRemoveText: TextView
    private lateinit var holdRemoveProgress: LinearProgressIndicator
    private lateinit var emptyApps: TextView
    private lateinit var grid: RecyclerView
    private lateinit var focusButton: View
    private lateinit var adminButton: View
    private lateinit var panicButton: View
    private lateinit var kioskBottomDock: View
    private lateinit var kioskBottomDivider: View
    private var appliedLayoutMode: String = ""
    private var appliedGridColumns: Int = -1
    private var appliedScalePercent: Int = 100
    private var gridSpacingDecoration: GridSpacing? = null

    /** Bumped per scan so a slow, stale result can't overwrite a newer one. */
    private var appsRequest = 0
    private var lastLoadedApps: List<AppEntry> = emptyList()
    private var filterQuery: String = ""
    private var hasAutoLaunchedMode = false
    private var hasCheckedFirstRunOnboarding = false
    private var hasCheckedWorkspaceTutorial = false
    private var workspaceTutorialDialog: androidx.appcompat.app.AlertDialog? = null
    private var previewDetoxMode = false
    private var hasAnimatedEntrance = false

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
    private var pendingUpdateFeedUrl: String? = null
    private var shownUpdateDialogVersionCode: Int = -1
    private var updateCheckInFlight = false

    private var cachedWallpaperPath: String? = null
    private var cachedWallpaperMtime: Long = -1L
    private var cachedWallpaperBitmap: Bitmap? = null
    private var wallpaperLoadGeneration = 0
    private val wallpaperExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "kiosk-wallpaper").apply { isDaemon = true }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var timeTickReceiver: BroadcastReceiver? = null
    private var batteryReceiver: BroadcastReceiver? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAutoLaunchedMode = savedInstanceState?.getBoolean(STATE_AUTO_LAUNCHED_MODE, false) ?: false
        hasCheckedFirstRunOnboarding =
            savedInstanceState?.getBoolean(STATE_CHECKED_FIRST_RUN, false) ?: false
        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)
        apps = InstalledAppsRepository(this)
        focus = SelfImprovementRepository(this)
        updateManager = UpdateManager(this)
        appliedScalePercent = HomeLayoutPolicy.scalePercent(prefs.appScaleFactor)

        setContentView(R.layout.activity_kiosk_launcher)
        hideSystemBars()
        applyResponsiveMaxWidth(findViewById(R.id.launcherContent), R.dimen.launcher_max_content_width)
        applyResponsiveMaxWidth(findViewById(R.id.kioskBottomActions), R.dimen.launcher_max_content_width)

        clock = findViewById<TextView>(R.id.clock).apply { applyMonoTypography(bold = true) }
        dateLabel = findViewById(R.id.dateLabel)
        clearRamButton = findViewById(R.id.clearRamButton)
        homeWallpaperImage = findViewById(R.id.homeWallpaperImage)
        homeWallpaperScrim = findViewById(R.id.homeWallpaperScrim)
        clearRamButton.setOnClickListener { runClearRam() }
        themeToggleButton = findViewById(R.id.themeToggleButton)
        localeToggleButton = findViewById(R.id.localeToggleButton)
        quickControlsButton = findViewById(R.id.quickControlsButton)
        batteryLabel = findViewById<TextView>(R.id.batteryLabel).apply { applyMonoTypography() }
        panicBanner = findViewById(R.id.panicBanner)
        modeBannerRow = findViewById(R.id.modeBannerRow)
        modeBannerText = findViewById(R.id.modeBannerText)
        modeActionButton = findViewById(R.id.modeActionButton)
        detoxBanner = findViewById(R.id.detoxBanner)
        detoxBannerTitle = findViewById(R.id.detoxBannerTitle)
        detoxBannerCountdown = findViewById(R.id.detoxBannerCountdown)
        detoxPreviewDismiss = findViewById(R.id.detoxPreviewDismiss)
        previewSetupBanner = findViewById(R.id.previewSetupBanner)
        previewSetupActionButton = findViewById(R.id.previewSetupActionButton)
        previewSetupDismissButton = findViewById(R.id.previewSetupDismissButton)
        previewSetupActionButton.setOnClickListener {
            startActivity(Intent(this, OnboardingChecklistActivity::class.java))
        }
        previewSetupDismissButton.setOnClickListener {
            prefs.previewSetupBannerDismissed = true
            renderPreviewSetupBanner()
        }
        previewDetoxMode = intent?.getBooleanExtra(EXTRA_PREVIEW_DETOX, false) == true
        detoxPreviewDismiss.setOnClickListener {
            previewDetoxMode = false
            intent?.removeExtra(EXTRA_PREVIEW_DETOX)
            renderDetoxBanner()
            openAdminSettings()
        }
        statusStripRow = findViewById(R.id.statusStripRow)
        appTitleLabel = findViewById(R.id.appTitleLabel)
        dateUtilityRow = findViewById(R.id.dateUtilityRow)
        streakCard = findViewById(R.id.streakCard)
        streakValue = findViewById<TextView>(R.id.streakValue).apply { applyDisplayTypography(condensed = false) }
        streakMeta = findViewById(R.id.streakMeta)
        appCount = findViewById<TextView>(R.id.appCount).apply { applyMonoTypography() }
        homeAppSearchRow = findViewById(R.id.homeAppSearchRow)
        homeAppSearchInput = findViewById(R.id.homeAppSearchInput)
        homeAppSearchClear = findViewById(R.id.homeAppSearchClear)
        hiddenAppsButton = findViewById(R.id.hiddenAppsButton)
        reorderHomeButton = findViewById(R.id.reorderHomeButton)
        openBrowserHomeButton = findViewById(R.id.openBrowserHomeButton)
        appsHeaderRow = findViewById(R.id.appsHeaderRow)
        holdRemoveBanner = findViewById(R.id.holdRemoveBanner)
        holdRemoveText = findViewById(R.id.holdRemoveText)
        holdRemoveProgress = findViewById(R.id.holdRemoveProgress)
        emptyApps = findViewById(R.id.emptyApps)
        focusButton = findViewById(R.id.focusButton)
        adminButton = findViewById(R.id.adminButton)
        panicButton = findViewById(R.id.panicButton)
        kioskBottomDock = findViewById(R.id.kioskBottomDock)
        kioskBottomDivider = findViewById(R.id.kioskBottomDivider)

        grid = findViewById(R.id.appGrid)
        grid.setItemViewCacheSize(24)
        (grid.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        grid.adapter = adapter
        gridSpacingDecoration = GridSpacing(this).also { grid.addItemDecoration(it) }
        applyHomeLayoutManager()
        grid.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop && prefs.homeGridVisibleRows > 0) {
                applyAdapterLayoutConfig()
            }
        }

        val doubleTapDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                ScreenLockHelper.lockNow(this@KioskLauncherActivity, prefs, policy)
                return true
            }
        })
        findViewById<View>(R.id.launcherContent).setOnTouchListener { _, event ->
            doubleTapDetector.onTouchEvent(event)
            false
        }

        val maxHoldDriftPx = HoldToRemovePolicy.MAX_DRAG_DRIFT_DP * resources.displayMetrics.density
        grid.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (rv.findChildViewUnder(e.x, e.y) == null) {
                    doubleTapDetector.onTouchEvent(e)
                }
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelHoldToRemove()
                        holdRemovedThisGesture = false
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
            private var hoveredMergeTargetId: String? = null
            private var dragMoved = false
            private var dragStartTimeMs = 0L
            private var dragCandidate: HomeItem.App? = null

            override fun isLongPressDragEnabled(): Boolean = filterQuery.isBlank()

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    val pos = viewHolder.bindingAdapterPosition
                    if (pos == RecyclerView.NO_POSITION) return
                    if (!isReducedMotionEnabled()) {
                        viewHolder.itemView.animate().scaleX(1.08f).scaleY(1.08f).alpha(0.92f).setDuration(90L).start()
                    }
                    val dragged = adapter.getItem(pos) as? HomeItem.App
                    val candidate = holdCandidate
                    dragMoved = false
                    dragCandidate = dragged
                    dragStartTimeMs = if (holdDownTimeMs > 0L) holdDownTimeMs else SystemClock.uptimeMillis()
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
                    dragMoved = true
                    if (holdActiveEntry != null || holdCandidate != null) cancelHoldToRemove()
                }

                val fromPos = viewHolder.bindingAdapterPosition
                val dragged = if (fromPos != RecyclerView.NO_POSITION) adapter.getItem(fromPos) else null
                if (dragged !is HomeItem.App) {
                    hoveredMergeTargetPos = RecyclerView.NO_POSITION
                    hoveredMergeTargetId = null
                    adapter.setMergeTargetVisual(recyclerView, RecyclerView.NO_POSITION)
                    return
                }

                val draggedCx = viewHolder.itemView.left + viewHolder.itemView.translationX + viewHolder.itemView.width / 2f
                val draggedCy = viewHolder.itemView.top + viewHolder.itemView.translationY + viewHolder.itemView.height / 2f

                var bestTargetPos = RecyclerView.NO_POSITION
                var bestTargetId: String? = null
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
                        bestTargetId = targetItem.id
                    }
                }
                hoveredMergeTargetPos = bestTargetPos
                hoveredMergeTargetId = bestTargetId
                if (bestTargetPos != RecyclerView.NO_POSITION && (holdActiveEntry != null || holdCandidate != null)) {
                    cancelHoldToRemove()
                }
                adapter.setMergeTargetVisual(recyclerView, bestTargetPos)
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
                        hoveredMergeTargetId = targetItem.id
                        adapter.setMergeTargetVisual(recyclerView, toPos)
                        cancelHoldToRemove()
                        return false
                    }
                }

                dragMoved = true
                hoveredMergeTargetPos = RecyclerView.NO_POSITION
                hoveredMergeTargetId = null
                adapter.setMergeTargetVisual(recyclerView, RecyclerView.NO_POSITION)
                cancelHoldToRemove()
                adapter.moveItem(fromPos, toPos)
                prefs.homeItemsOrder = adapter.getCurrentItemIds()
                return true
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                if (isReducedMotionEnabled()) {
                    viewHolder.itemView.scaleX = 1f
                    viewHolder.itemView.scaleY = 1f
                    viewHolder.itemView.alpha = 1f
                } else {
                    viewHolder.itemView.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(90L).start()
                }
                cancelHoldToRemove()

                if (holdRemovedThisGesture) {
                    holdRemovedThisGesture = false
                    hoveredMergeTargetPos = RecyclerView.NO_POSITION
                    hoveredMergeTargetId = null
                    dragCandidate = null
                    adapter.setMergeTargetVisual(recyclerView, RecyclerView.NO_POSITION)
                    return
                }

                val mergeId = hoveredMergeTargetId
                val fallbackMergePos = hoveredMergeTargetPos
                val fromPos = viewHolder.bindingAdapterPosition
                val releasedApp = dragCandidate
                val releasedEntry = releasedApp?.entry
                val wasMoved = dragMoved
                val elapsedMs = (SystemClock.uptimeMillis() - dragStartTimeMs).coerceAtLeast(0L)
                dragCandidate = null
                dragMoved = false
                hoveredMergeTargetPos = RecyclerView.NO_POSITION
                hoveredMergeTargetId = null
                adapter.setMergeTargetVisual(recyclerView, RecyclerView.NO_POSITION)

                val resolvedFromPos = if (releasedApp != null) {
                    val byId = adapter.indexOfId(releasedApp.id)
                    if (byId != RecyclerView.NO_POSITION) byId else fromPos
                } else {
                    fromPos
                }
                val resolvedMergePos = if (mergeId != null) {
                    adapter.indexOfId(mergeId)
                } else {
                    fallbackMergePos
                }

                if (resolvedMergePos != RecyclerView.NO_POSITION &&
                    resolvedMergePos != resolvedFromPos &&
                    resolvedFromPos != RecyclerView.NO_POSITION
                ) {
                    val dragged = adapter.getItem(resolvedFromPos) as? HomeItem.App
                    val target = adapter.getItem(resolvedMergePos)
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
                                recyclerView.post {
                                    if (!isFinishing && !isDestroyed) renderAppGrid(lastLoadedApps)
                                }
                                return
                            }
                            is HomeItem.Folder -> {
                                val mergedPkgs = (target.folder.packageNames + dragged.entry.packageName).distinct()
                                prefs.updateFolder(
                                    target.folder.id,
                                    target.folder.name,
                                    mergedPkgs,
                                    target.folder.isLocked
                                )
                                currentOrder.remove(dragged.id)
                                prefs.homeItemsOrder = currentOrder
                                toast(
                                    getString(
                                        R.string.folder_app_added_fmt,
                                        dragged.entry.label,
                                        target.folder.name
                                    )
                                )
                                recyclerView.post {
                                    if (!isFinishing && !isDestroyed) renderAppGrid(lastLoadedApps)
                                }
                                return
                            }
                        }
                    }
                } else if (!wasMoved &&
                    releasedEntry != null &&
                    (!prefs.holdToRemoveApps || !HoldToRemovePolicy.shouldRevealCountdown(true, elapsedMs))
                ) {
                    recyclerView.post {
                        if (!isFinishing && !isDestroyed) showAppLongPressMenu(releasedEntry)
                    }
                    return
                }
                prefs.homeItemsOrder = adapter.getCurrentItemIds()
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        })
        touchHelper.attachToRecyclerView(grid)

        homeAppSearchInput.addTextChangedListener(object : SimpleTextWatcher() {
            override fun onTextChanged(text: String) {
                filterQuery = text.trim()
                homeAppSearchClear.visibility = if (filterQuery.isNotEmpty()) View.VISIBLE else View.GONE
                if (lastLoadedApps.isNotEmpty()) {
                    renderAppGrid(lastLoadedApps)
                }
            }
        })
        homeAppSearchClear.setOnClickListener {
            homeAppSearchInput.setText("")
        }
        hiddenAppsButton.setOnClickListener { openHiddenAppsDrawer() }
        reorderHomeButton.setOnClickListener {
            HomeItemsReorderDialog.showFromLoadedApps(this, prefs, lastLoadedApps) {
                renderAppGrid(lastLoadedApps)
            }
        }
        openBrowserHomeButton.setOnClickListener {
            startActivity(Intent(this, KioskBrowserActivity::class.java))
        }
        themeToggleButton.setOnClickListener { toggleThemeMode() }
        localeToggleButton.setOnClickListener { openLanguagePicker() }
        quickControlsButton.setOnClickListener { openQuickControls() }
        // Safety fallback: long-pressing the title always reaches Admin even if the dock Admin button is hidden.
        appTitleLabel.setOnLongClickListener {
            if (showDigitalDetoxLockIfActive()) return@setOnLongClickListener true
            PinGate.prompt(this, getString(R.string.pin_title_admin)) {
                openAdminSettings()
            }
            true
        }
        findViewById<View>(R.id.markCleanDay).setOnClickListener {
            val logged = prefs.markTodayClean()
            toast(getString(if (logged) R.string.streak_logged_today else R.string.streak_already_logged))
            renderStreak()
        }
        focusButton.setOnClickListener {
            startActivity(Intent(this, SelfImprovementActivity::class.java))
        }
        adminButton.setOnClickListener {
            if (showDigitalDetoxLockIfActive()) return@setOnClickListener
            PinGate.prompt(this, getString(R.string.pin_title_admin)) {
                openAdminSettings()
            }
        }
        // True 1-tap Emergency Panic Button: wipes clipboard, closes/locks apps, pins dashboard
        panicButton.setOnClickListener {
            panic()
        }
        // Dismissing a new-build prompt keeps the launcher quiet about that version.
        findViewById<View>(R.id.updateButton).setOnClickListener {
            if (showDigitalDetoxLockIfActive()) return@setOnClickListener
            pendingUpdate?.let { manifest ->
                UpdateDialogHelper.show(
                    activity = this,
                    prefs = prefs,
                    updateManager = updateManager,
                    manifest = manifest,
                    resolvedFeedUrl = pendingUpdateFeedUrl,
                    onLater = {
                        pendingUpdate = null
                        renderUpdateBanner()
                    }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_AUTO_LAUNCHED_MODE, hasAutoLaunchedMode)
        outState.putBoolean(STATE_CHECKED_FIRST_RUN, hasCheckedFirstRunOnboarding)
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
        val desiredScale = HomeLayoutPolicy.scalePercent(prefs.appScaleFactor)
        if (desiredScale != appliedScalePercent) {
            appliedScalePercent = desiredScale
            recreate()
            return
        }
        // Returning to Kiosk Home always ends any temporary System Settings admin unlock window.
        if (prefs.isAdminTemporarilyUnlocked()) {
            prefs.endTemporaryAdminWindow()
            policy.applyPolicy()
        }
        syncSystemBars()
        ScreenLockService.sync(this)
        renderAll()
        if (!hasAnimatedEntrance) {
            hasAnimatedEntrance = true
            val content = findViewById<android.view.ViewGroup>(R.id.launcherContent)
            content.post { animateChildrenEntrance(content, baseDelayMs = 36L) }
        }
        LockScreenController.onKioskVisible(this)
        // Auto-launch Welcome + 6-Step Checklist once for first-time Preview Mode users.
        if (!hasCheckedFirstRunOnboarding &&
            !prefs.hasCompletedOnboarding &&
            !policy.isDeviceOwner &&
            !prefs.isPanicLocked() &&
            !prefs.isDigitalDetoxActive()
        ) {
            hasCheckedFirstRunOnboarding = true
            prefs.hasCompletedOnboarding = true
            startActivity(Intent(this, OnboardingChecklistActivity::class.java))
            return
        }
        hasCheckedFirstRunOnboarding = true
        // Idempotent: only enters when this is a device owner kiosk with no admin
        // unlock window open, and does nothing while lock task is already held.
        policy.enterLockTask(this)
        policy.syncPrivateDnsIfNeeded()
        // The window must close on its own even if the admin never returns to Home, so a
        // "5 minute" unlock cannot silently stay open for the rest of the session.
        scheduleUnlockExpiry()
        lastInteractionElapsedMs = SystemClock.elapsedRealtime()
        scheduleIdleLockCheck()
        maybeShowOneTimeWorkspaceTutorial()
        checkForUpdate()
    }

    private fun maybeShowOneTimeWorkspaceTutorial() {
        if (hasCheckedWorkspaceTutorial || workspaceTutorialDialog?.isShowing == true) return
        val shouldShow = WorkspaceTutorialPolicy.shouldShowTutorial(
            alreadySeen = prefs.workspaceTutorialSeen,
            lockScreenShowing = KioskLockScreenActivity.isShowing,
            panicLocked = prefs.isPanicLocked(),
            detoxActive = prefs.isDigitalDetoxActive(),
            adminWindowUnlocked = prefs.isAdminTemporarilyUnlocked(),
            installingUpdate = prefs.isInstallingUpdate(),
            onboardingLaunchedThisResume = false
        )
        if (!shouldShow) return
        hasCheckedWorkspaceTutorial = true
        // Do not mark completed on open; WorkspaceTutorialDialog persists completion only on the final step.
        workspaceTutorialDialog = WorkspaceTutorialDialog.show(
            activity = this,
            prefs = prefs,
            onNavigate = { destination ->
                when (destination) {
                    WorkspaceTutorialPolicy.Destination.GROWTH ->
                        startActivity(Intent(this, SelfImprovementActivity::class.java))
                    WorkspaceTutorialPolicy.Destination.ADMIN ->
                        startActivity(Intent(this, AdminSettingsActivity::class.java))
                    WorkspaceTutorialPolicy.Destination.HOME -> Unit
                }
            },
            onDismissed = { workspaceTutorialDialog = null }
        )
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInteractionElapsedMs = SystemClock.elapsedRealtime()
    }

    private val idleLockTick = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            val shouldLock = LockScreenIdlePolicy.shouldAutoLock(
                lockScreenEnabled = prefs.customLockScreenEnabled,
                timeoutSeconds = prefs.lockIdleTimeoutSeconds,
                lastInteractionElapsedMs = lastInteractionElapsedMs,
                nowElapsedMs = SystemClock.elapsedRealtime()
            )
            if (shouldLock &&
                !prefs.isAdminTemporarilyUnlocked() &&
                !prefs.isInstallingUpdate() &&
                prefs.isKioskActiveNow() &&
                policy.isDefaultLauncher &&
                !KioskLockScreenActivity.isShowing
            ) {
                LockScreenController.onScreenOff(this@KioskLauncherActivity)
                LockScreenController.onKioskVisible(this@KioskLauncherActivity)
                return
            }
            if (prefs.isKioskActiveNow() && prefs.customLockScreenEnabled && prefs.lockIdleTimeoutSeconds > 0) {
                handler.postDelayed(this, 5_000L)
            }
        }
    }

    private fun scheduleIdleLockCheck() {
        handler.removeCallbacks(idleLockTick)
        if (prefs.isKioskActiveNow() && prefs.customLockScreenEnabled && prefs.lockIdleTimeoutSeconds > 0) {
            handler.postDelayed(idleLockTick, 5_000L)
        }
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
        registerTimeTick()
        renderClock()
        renderPanicBanner()
        renderDetoxBanner()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(idleLockTick)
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
        handler.removeCallbacks(unlockExpiryTick)
        timeTickReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
                .onFailure { Log.w(TAG, "Failed to unregister time tick receiver: ${it.message}") }
        }
        timeTickReceiver = null
        batteryReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
                .onFailure { Log.w(TAG, "Failed to unregister battery receiver: ${it.message}") }
        }
        batteryReceiver = null
    }

    override fun onDestroy() {
        wallpaperLoadGeneration++
        handler.removeCallbacksAndMessages(null)
        wallpaperExecutor.shutdownNow()
        activeQuickControlsSheet?.dismiss()
        activeQuickControlsSheet = null
        activeAppsSheet?.dismiss()
        activeAppsSheet = null
        workspaceTutorialDialog?.dismiss()
        workspaceTutorialDialog = null
        homeWallpaperImage.setImageDrawable(null)
        cachedWallpaperBitmap = null
        super.onDestroy()
    }

    private fun openQuickControls() {
        if (activeQuickControlsSheet != null) return
        val sheet = QuickControlsSheet(
            activity = this,
            prefs = prefs,
            policy = policy,
            onRequestBluetoothPermission = {
                bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            },
            onDismissed = {
                activeQuickControlsSheet = null
            },
            onClearRam = {
                runClearRam()
            },
            onOpenActiveApps = {
                openActiveAppsHelper()
            },
            onLockScreenNow = {
                ScreenLockHelper.lockNow(this, prefs, policy)
            },
            onPickWallpaper = {
                runCatching { wallpaperPickerLauncher.launch(arrayOf("image/*")) }.onFailure {
                    toast(getString(R.string.wallpaper_pick_failed))
                }
            },
            onClearWallpaper = {
                clearCustomWallpaper()
            }
        )
        activeQuickControlsSheet = sheet
        sheet.show()
    }

    private fun openActiveAppsHelper() {
        if (activeAppsSheet != null) return
        val sheet = ActiveAppsHelperSheet(
            activity = this,
            prefs = prefs,
            onDismissed = {
                activeAppsSheet = null
            },
            onOpenAdminSettings = {
                startActivity(Intent(this, AdminSettingsActivity::class.java))
            }
        )
        activeAppsSheet = sheet
        sheet.show()
    }

    private fun runClearRam() {
        if (ramCleanInFlight) return
        ramCleanInFlight = true
        if (!isReducedMotionEnabled()) {
            clearRamButton.animate().rotationBy(360f).setDuration(420L).start()
        }
        Thread {
            val summary = RamCleaner.cleanBackgroundApps(applicationContext)
            runOnUiThread {
                ramCleanInFlight = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                val freedMb = summary.freedMb
                val cacheMb = com.kiosk.launcher.admin.RamCleanerPolicy.formatCacheMb(summary.clearedCacheBytes)
                val message = when {
                    summary.clearedCacheBytes > 0L || freedMb > 0 || summary.clearedApps > 0 -> {
                        val base = getString(
                            R.string.clear_ram_cache_result_fmt,
                            summary.clearedApps,
                            cacheMb,
                            freedMb
                        )
                        if (summary.remainingActiveCount > 0) {
                            "$base • " + getString(
                                R.string.clear_ram_remaining_active_fmt,
                                summary.remainingActiveCount
                            )
                        } else {
                            base
                        }
                    }
                    summary.remainingActiveCount > 0 ->
                        getString(R.string.clear_ram_remaining_active_fmt, summary.remainingActiveCount)
                    else -> getString(R.string.clear_ram_already_clean)
                }
                toast(message)
                activeQuickControlsSheet?.refreshState()
                activeAppsSheet?.refresh()
            }
        }.start()
    }

    private fun saveCustomWallpaper(uri: Uri) {
        Thread {
            val savedPath = runCatching {
                val dest = File(filesDir, "home_wallpaper.jpg")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, bounds)
                }
                val maxDim = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
                    .coerceAtLeast(1080)
                var sample = 1
                while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val bitmap = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                } ?: return@runCatching ""
                dest.outputStream().use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
                }
                bitmap.recycle()
                dest.absolutePath
            }.getOrDefault("")
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (savedPath.isBlank()) {
                    toast(getString(R.string.wallpaper_pick_failed))
                    return@runOnUiThread
                }
                prefs.homeWallpaperPath = savedPath
                renderHomeWallpaper()
                activeQuickControlsSheet?.refreshState()
                toast(getString(R.string.wallpaper_saved))
            }
        }.start()
    }

    private fun clearCustomWallpaper() {
        val current = prefs.homeWallpaperPath
        if (current.isNotBlank()) {
            runCatching { File(current).delete() }
        }
        prefs.homeWallpaperPath = ""
        cachedWallpaperPath = null
        cachedWallpaperMtime = -1L
        cachedWallpaperBitmap = null
        wallpaperLoadGeneration++
        renderHomeWallpaper()
        toast(getString(R.string.wallpaper_cleared))
    }

    private fun renderHomeWallpaper() {
        val path = prefs.homeWallpaperPath
        val file = if (path.isNotBlank()) File(path) else null
        if (file == null || !file.exists()) {
            wallpaperLoadGeneration++
            cachedWallpaperPath = null
            cachedWallpaperMtime = -1L
            cachedWallpaperBitmap = null
            homeWallpaperImage.setImageDrawable(null)
            homeWallpaperImage.visibility = View.GONE
            homeWallpaperScrim.visibility = View.GONE
            return
        }

        val mtime = file.lastModified()
        val isDark = AppearanceController.palette(this, prefs).isDark
        val scrimColor = if (isDark) 0x80000000.toInt() else 0xB3FFFFFF.toInt()
        val cached = cachedWallpaperBitmap
        if (cached != null && !cached.isRecycled && cachedWallpaperPath == path && cachedWallpaperMtime == mtime) {
            homeWallpaperImage.setImageBitmap(cached)
            homeWallpaperImage.visibility = View.VISIBLE
            homeWallpaperScrim.setBackgroundColor(scrimColor)
            homeWallpaperScrim.visibility = View.VISIBLE
            return
        }

        val generation = ++wallpaperLoadGeneration
        val targetW = resources.displayMetrics.widthPixels.coerceAtLeast(720)
        val targetH = resources.displayMetrics.heightPixels.coerceAtLeast(1280)
        wallpaperExecutor.execute {
            val bitmap = try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > targetW * 2 || bounds.outHeight / sample > targetH * 2) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            } catch (e: Exception) {
                com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.recordError(
                    this@KioskLauncherActivity,
                    com.kiosk.launcher.diagnostics.AppFailure(
                        code = com.kiosk.launcher.diagnostics.ErrorCode.STORAGE_FAILURE,
                        tag = com.kiosk.launcher.diagnostics.DiagnosticRingBuffer.TAG_CORE,
                        message = "Home wallpaper decode failed",
                        causeName = e.javaClass.simpleName
                    )
                )
                null
            }
            runOnUiThread {
                if (generation != wallpaperLoadGeneration || isFinishing || isDestroyed) return@runOnUiThread
                if (bitmap != null) {
                    cachedWallpaperPath = path
                    cachedWallpaperMtime = mtime
                    cachedWallpaperBitmap = bitmap
                    homeWallpaperImage.setImageBitmap(bitmap)
                    homeWallpaperImage.visibility = View.VISIBLE
                    homeWallpaperScrim.setBackgroundColor(scrimColor)
                    homeWallpaperScrim.visibility = View.VISIBLE
                } else {
                    cachedWallpaperPath = null
                    cachedWallpaperMtime = -1L
                    cachedWallpaperBitmap = null
                    homeWallpaperImage.setImageDrawable(null)
                    homeWallpaperImage.visibility = View.GONE
                    homeWallpaperScrim.visibility = View.GONE
                }
            }
        }
    }

    // -------------------------------------------------------------------- render
    private fun renderAll() {
        applyHomeLayoutManager()
        applyHomeElementVisibility()
        renderClock()
        renderAppearanceToggles()
        renderPanicBanner()
        renderDetoxBanner()
        renderPreviewSetupBanner()
        renderStreak()
        renderApps()
        renderUpdateBanner()
        AppearanceController.applyGlobalTheme(this, prefs, findViewById(R.id.root))
        renderHomeWallpaper()
        val p = AppearanceController.palette(this, prefs)
        clearRamButton.imageTintList = android.content.res.ColorStateList.valueOf(p.secondaryText)
        activeQuickControlsSheet?.refreshState()
        activeAppsSheet?.refresh()
    }

    private fun applyHomeElementVisibility() {
        val showClock = prefs.showHomeClock
        val showBattery = prefs.showHomeBattery
        val showRam = prefs.showHomeRamCleaner
        clock.visibility = if (showClock) View.VISIBLE else View.GONE
        batteryLabel.visibility = if (showBattery) View.VISIBLE else View.GONE
        clearRamButton.visibility = if (showRam) View.VISIBLE else View.GONE
        statusStripRow.visibility = View.VISIBLE

        val showDate = prefs.showHomeDate
        val showTheme = prefs.showHomeThemeToggle
        val showLocale = prefs.showHomeLocaleToggle
        val showQuick = prefs.showHomeQuickControls
        dateLabel.visibility = if (showDate) View.VISIBLE else View.INVISIBLE
        themeToggleButton.visibility = if (showTheme) View.VISIBLE else View.GONE
        localeToggleButton.visibility = if (showLocale) View.VISIBLE else View.GONE
        quickControlsButton.visibility = if (showQuick) View.VISIBLE else View.GONE
        dateUtilityRow.visibility =
            if (showDate || showTheme || showLocale || showQuick) View.VISIBLE else View.GONE

        streakCard.visibility = if (prefs.showHomeRecoveryStreak) View.VISIBLE else View.GONE
        appCount.visibility = if (prefs.showHomeAppCount) View.VISIBLE else View.GONE

        val showFocus = prefs.showHomeFocusButton
        val showAdmin = prefs.showHomeAdminButton
        val showPanic = prefs.showHomePanicButton
        focusButton.visibility = if (showFocus) View.VISIBLE else View.GONE
        adminButton.visibility = if (showAdmin) View.VISIBLE else View.GONE
        panicButton.visibility = if (showPanic) View.VISIBLE else View.GONE
        val anyDock = showFocus || showAdmin || showPanic
        kioskBottomDock.visibility = if (anyDock) View.VISIBLE else View.GONE
        kioskBottomDivider.visibility = if (anyDock) View.VISIBLE else View.GONE
    }

    private fun applyHomeLayoutManager() {
        val mode = HomeLayoutPolicy.normalizeLayoutMode(prefs.homeLayoutMode)
        val cols = gridColumns()
        if (mode != appliedLayoutMode || cols != appliedGridColumns) {
            appliedLayoutMode = mode
            appliedGridColumns = cols
            grid.layoutManager = if (HomeLayoutPolicy.isListMode(mode)) {
                LinearLayoutManager(this)
            } else {
                GridLayoutManager(this, cols)
            }
            gridSpacingDecoration?.update(HomeLayoutPolicy.isListMode(mode), prefs.homeRowDensity)
            grid.invalidateItemDecorations()
        }
        applyAdapterLayoutConfig()
    }

    private fun applyAdapterLayoutConfig() {
        val mode = HomeLayoutPolicy.normalizeLayoutMode(prefs.homeLayoutMode)
        val isList = HomeLayoutPolicy.isListMode(mode)
        val visibleRows = HomeLayoutPolicy.clampVisibleRows(prefs.homeGridVisibleRows)
        val rowHeightPx = if (visibleRows > 0 && grid.height > 0) {
            val gapPx = dp(if (isList) 6 else 12)
            ((grid.height - gapPx * visibleRows) / visibleRows).coerceAtLeast(dp(48))
        } else {
            0
        }
        adapter.updateLayoutConfig(
            layoutMode = mode,
            iconSizeDp = prefs.homeIconSizeDp,
            rowDensity = prefs.homeRowDensity,
            targetRowHeightPx = rowHeightPx
        )
    }

    private fun renderPreviewSetupBanner() {
        val visible = !policy.isDeviceOwner &&
            !prefs.previewSetupBannerDismissed &&
            !prefs.isPanicLocked() &&
            !prefs.isDigitalDetoxActive()
        previewSetupBanner.visibility = if (visible) View.VISIBLE else View.GONE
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
        if (!prefs.isKioskActiveNow(now) || !prefs.isDigitalDetoxActive(now)) return false
        val remaining = DigitalDetoxPolicy.formatRemaining(prefs.digitalDetoxRemainingMs(now))
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.detox_admin_locked_title)
            .setMessage(getString(R.string.detox_admin_locked_body_fmt, remaining))
            .setPositiveButton(android.R.string.ok, null)
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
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
        updateManager.checkDetailed { outcome ->
            updateCheckInFlight = false
            if (isFinishing || isDestroyed) return@checkDetailed
            val success = outcome as? UpdateManager.CheckOutcome.Success ?: return@checkDetailed
            val manifest = success.manifest
            if (updateManager.isUpdateAvailable(manifest) && !updateManager.isSkipped(manifest)) {
                pendingUpdate = manifest
                pendingUpdateFeedUrl = success.resolvedFeedUrl
                renderUpdateBanner()
                if (shownUpdateDialogVersionCode != manifest.versionCode) {
                    shownUpdateDialogVersionCode = manifest.versionCode
                    UpdateDialogHelper.show(
                        activity = this,
                        prefs = prefs,
                        updateManager = updateManager,
                        manifest = manifest,
                        resolvedFeedUrl = success.resolvedFeedUrl,
                        onLater = {
                            pendingUpdate = null
                            renderUpdateBanner()
                        }
                    )
                }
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

        val activeLocale = AppearanceController.effectiveLocale(this, prefs)
        val shortLabelRes = when (activeLocale) {
            AppearancePolicy.LOCALE_AR -> R.string.locale_short_ar
            AppearancePolicy.LOCALE_ES -> R.string.locale_short_es
            AppearancePolicy.LOCALE_DE -> R.string.locale_short_de
            AppearancePolicy.LOCALE_FR -> R.string.locale_short_fr
            AppearancePolicy.LOCALE_IT -> R.string.locale_short_it
            AppearancePolicy.LOCALE_RU -> R.string.locale_short_ru
            else -> R.string.locale_short_en
        }
        localeToggleButton.setText(shortLabelRes)
        localeToggleButton.contentDescription = getString(
            R.string.locale_button_desc_fmt,
            AppearancePolicy.nativeDisplayName(activeLocale)
        )
    }

    private fun toggleThemeMode() {
        val systemIsNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val next = AppearancePolicy.nextToggledTheme(prefs.themeMode, systemIsNight)
        prefs.themeMode = next
        if (next == AppearancePolicy.THEME_LIGHT) {
            prefs.amoledEnabled = false
        }
        prefs.logPolicy(
            getString(
                if (next == AppearancePolicy.THEME_LIGHT) R.string.log_theme_light else R.string.log_theme_dark
            )
        )
        hasAutoLaunchedMode = true
        AppearanceController.applyTheme(next)
    }

    private fun openLanguagePicker() {
        AppearanceController.showLanguagePickerDialog(this, prefs) { _, _ ->
            hasAutoLaunchedMode = true
        }
    }

    private fun renderPanicBanner() {
        val active = prefs.isKioskActiveNow()
        val mins = if (active) prefs.panicRemainingMinutes() else 0
        if (mins > 0) {
            panicBanner.visibility = View.VISIBLE
            panicBanner.text = getString(R.string.panic_banner_fmt, mins)
        } else {
            panicBanner.visibility = View.GONE
        }
    }

    private fun renderModeBanner(visibleApps: List<AppEntry>) {
        val kioskActive = prefs.isKioskActiveNow()
        val panicLocked = kioskActive && prefs.isPanicLocked()
        openBrowserHomeButton.visibility = if (
            kioskActive &&
            !panicLocked &&
            prefs.showBrowserOnHome &&
            prefs.kioskMode == KioskPreferences.MODE_MULTI
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (!kioskActive || panicLocked) {
            modeBannerRow.visibility = View.GONE
            if (!kioskActive) hasAutoLaunchedMode = false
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
        val current = prefs.streak
        val previous = streakValue.text?.toString()?.toIntOrNull() ?: 0
        streakValue.animateCountUp(targetValue = current, fromValue = previous)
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
        val hiddenSet = prefs.hiddenHomePackages
        val allOrderedItems = HomeItemsReorderDialog.buildOrderedItems(prefs, all)
        // Filter hidden apps out of the main kiosk home grid/list and search results while keeping them allowed in LockTask.
        val visibleHomeItems = allOrderedItems.mapNotNull { item ->
            when (item) {
                is HomeItem.App -> if (item.entry.packageName in hiddenSet) null else item
                is HomeItem.Folder -> {
                    val visibleEntries = item.entries.filter { it.packageName !in hiddenSet }
                    if (visibleEntries.isEmpty()) null else HomeItem.Folder(item.folder, visibleEntries)
                }
            }
        }
        val allowedHiddenApps = all.filter {
            it.packageName in hiddenSet && prefs.isAllowed(it.packageName)
        }
        val needle = filterQuery.lowercase(Locale.getDefault())
        val displayedItems = if (needle.isEmpty()) {
            visibleHomeItems
        } else {
            visibleHomeItems.mapNotNull { item ->
                when (item) {
                    is HomeItem.App -> {
                        if (item.entry.label.lowercase(Locale.getDefault()).contains(needle) ||
                            item.entry.packageName.lowercase(Locale.getDefault()).contains(needle)
                        ) {
                            item
                        } else {
                            null
                        }
                    }
                    is HomeItem.Folder -> {
                        val folderMatch = item.folder.name.lowercase(Locale.getDefault()).contains(needle)
                        if (folderMatch) {
                            item
                        } else {
                            val matchingEntries = item.entries.filter {
                                it.label.lowercase(Locale.getDefault()).contains(needle) ||
                                    it.packageName.lowercase(Locale.getDefault()).contains(needle)
                            }
                            if (matchingEntries.isNotEmpty()) {
                                HomeItem.Folder(item.folder, matchingEntries)
                            } else {
                                null
                            }
                        }
                    }
                }
            }
        }
        val visibleCount = visibleHomeItems.sumOf { item ->
            when (item) {
                is HomeItem.App -> 1
                is HomeItem.Folder -> item.entries.size
            }
        }
        homeAppSearchRow.visibility =
            if (prefs.showHomeAppSearch && (visibleCount > 4 || filterQuery.isNotEmpty())) View.VISIBLE else View.GONE

        val kioskActive = prefs.isKioskActiveNow()
        val appearanceToken = AppIconRenderer.appearanceSignature(this, prefs)
        adapter.submitItems(displayedItems, appearanceToken)
        val iconPx = homeIconSizePx()
        AppIconRenderer.prewarmHomeIconsAsync(this, prefs, displayedItems, iconPx) { updatedIds ->
            if (!isFinishing && !isDestroyed) {
                adapter.notifyItemsIconsChanged(updatedIds)
            }
        }
        val showingAllApps = prefs.allowAllApps || (prefs.scheduleEnabled && !prefs.isWithinKioskHours())
        appCount.text = if (showingAllApps) {
            getString(R.string.apps_count_all_fmt, visibleCount)
        } else {
            getString(R.string.apps_count_allowed_fmt, visibleCount, all.size)
        }
        hiddenAppsButton.visibility =
            if (allowedHiddenApps.isNotEmpty() || prefs.alwaysShowHiddenAppsButton) View.VISIBLE else View.GONE
        reorderHomeButton.visibility =
            if (prefs.showHomeReorderButton &&
                (!kioskActive || !prefs.isPanicLocked()) &&
                filterQuery.isBlank() &&
                visibleHomeItems.size > 1
            ) View.VISIBLE else View.GONE

        val orderedApps = allOrderedItems.flatMap { item ->
            when (item) {
                is HomeItem.App -> listOf(item.entry)
                is HomeItem.Folder -> item.entries
            }
        }
        renderModeBanner(orderedApps)

        val empty = displayedItems.isEmpty()
        grid.visibility = if (empty) View.GONE else View.VISIBLE
        emptyApps.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            if (filterQuery.isNotEmpty() && visibleHomeItems.isNotEmpty()) {
                emptyApps.text = getString(R.string.home_search_empty_fmt, filterQuery)
            } else {
                emptyApps.setText(
                    if (all.isEmpty()) R.string.no_launchable_apps else R.string.no_allowlisted_apps
                )
            }
        }
    }

    private fun openHiddenAppsDrawer() {
        val allowedHiddenApps = lastLoadedApps.filter {
            it.packageName in prefs.hiddenHomePackages && prefs.isAllowed(it.packageName)
        }
        val showDrawer = {
            HiddenAppsSheet.show(
                context = this,
                prefs = prefs,
                hiddenApps = allowedHiddenApps,
                allowUnhide = prefs.isAdminTemporarilyUnlocked(),
                onLaunch = { entry -> open(entry) },
                onUnhidden = { renderAppGrid(lastLoadedApps) }
            )
        }
        if (prefs.hiddenAppsRequirePin) {
            AppAccessPinGate.prompt(this, getString(R.string.hidden_apps_sheet_title)) {
                showDrawer()
            }
        } else {
            showDrawer()
        }
    }

    private fun moveHomeTileByStep(position: Int, delta: Int) {
        val target = position + delta
        if (position < 0 || target < 0 || position >= adapter.itemCount || target >= adapter.itemCount) {
            return
        }
        adapter.moveItem(position, target)
        prefs.homeItemsOrder = adapter.getCurrentItemIds()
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
                if (::appsHeaderRow.isInitialized) appsHeaderRow.visibility = View.INVISIBLE
                if (::holdRemoveBanner.isInitialized) {
                    holdRemoveBanner.visibility = View.VISIBLE
                    holdRemoveText.text = getString(R.string.hold_remove_countdown_fmt, entry.label, remaining)
                    holdRemoveProgress.progress = progress
                }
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
        grid.post {
            if (!isFinishing && !isDestroyed) renderAppGrid(lastLoadedApps)
        }
    }

    private fun openFolder(folderItem: HomeItem.Folder) {
        if (prefs.isFolderProtected(folderItem.folder.id)) {
            AppAccessPinGate.prompt(this, folderItem.folder.name) {
                showFolderContentsDialog(folderItem)
            }
            return
        }
        showFolderContentsDialog(folderItem)
    }

    private fun showFolderContentsDialog(folderItem: HomeItem.Folder) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_folder_contents, null)
        val headerRow = dialogView.findViewById<View>(R.id.folderHeaderRow)
        val titleView = dialogView.findViewById<TextView>(R.id.folderTitle)
        val editIconButton = dialogView.findViewById<MaterialButton>(R.id.folderEditIconButton)
        val folderHoldBanner = dialogView.findViewById<View>(R.id.folderHoldRemoveBanner)
        val folderHoldText = dialogView.findViewById<TextView>(R.id.folderHoldRemoveText)
        val folderHoldProgress = dialogView.findViewById<LinearProgressIndicator>(R.id.folderHoldRemoveProgress)
        val gridView = dialogView.findViewById<RecyclerView>(R.id.folderAppGrid)
        titleView.text = folderItem.folder.name
        editIconButton.setOnClickListener {
            val latestFolder = prefs.homeFolders().firstOrNull { it.id == folderItem.folder.id }
                ?: folderItem.folder
            AppIconPickerDialog.showForFolder(this, prefs, latestFolder) {
                renderAppGrid(lastLoadedApps)
            }
        }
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
            if (isReducedMotionEnabled()) {
                folderHoldTargetView?.scaleX = 1f
                folderHoldTargetView?.scaleY = 1f
            } else {
                folderHoldTargetView?.animate()?.scaleX(1f)?.scaleY(1f)?.setDuration(80L)?.start()
            }
            folderHoldTarget = null
            folderHoldTargetView = null
            folderHoldIntercepted = false
            folderHoldBanner.visibility = View.GONE
            folderHoldProgress.progress = 0
            headerRow.visibility = View.VISIBLE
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
                        if (isReducedMotionEnabled()) {
                            folderHoldTargetView?.scaleX = 1.06f
                            folderHoldTargetView?.scaleY = 1.06f
                        } else {
                            folderHoldTargetView?.animate()?.scaleX(1.06f)?.scaleY(1.06f)?.setDuration(90L)?.start()
                        }
                    }
                    val remaining = HoldToRemovePolicy.remainingSeconds(elapsed)
                    val progress = HoldToRemovePolicy.progressPercent(elapsed)
                    headerRow.visibility = View.INVISIBLE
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
            },
            appIconProvider = { entry -> AppIconRenderer.renderAppIcon(this, prefs, entry, homeIconSizePx()) }
        )
        gridView.layoutManager = GridLayoutManager(this, gridColumns())
        gridView.adapter = folderAdapter
        folderAdapter.submit(folderItem.entries)

        fun refreshFolderGrid() {
            val remainingFolder = prefs.homeFolders().firstOrNull { it.id == folderItem.folder.id }
            val remainingApps = remainingFolder?.packageNames
                ?.mapNotNull { pkg -> lastLoadedApps.firstOrNull { it.packageName == pkg } }
                .orEmpty()
            if (remainingApps.isNotEmpty()) {
                folderAdapter.submit(remainingApps)
            }
            renderAppGrid(lastLoadedApps)
        }

        gridView.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        cancelFolderHold()
                        val child = rv.findChildViewUnder(e.x, e.y)
                        val pos = child?.let { rv.getChildAdapterPosition(it) } ?: RecyclerView.NO_POSITION
                        val item = folderAdapter.getItem(pos) as? HomeItem.App
                        if (item != null) {
                            folderHoldTarget = item.entry
                            folderHoldTargetView = child
                            folderHoldDownX = e.x
                            folderHoldDownY = e.y
                            folderHoldDownTimeMs = SystemClock.uptimeMillis()
                            if (prefs.holdToRemoveApps) {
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
                    MotionEvent.ACTION_UP -> {
                        val wasIntercepted = folderHoldIntercepted
                        val heldTarget = folderHoldTarget
                        val elapsed = (SystemClock.uptimeMillis() - folderHoldDownTimeMs).coerceAtLeast(0L)
                        cancelFolderHold()
                        if (wasIntercepted) return true
                        if (heldTarget != null &&
                            elapsed >= 400L &&
                            (!prefs.holdToRemoveApps || !HoldToRemovePolicy.shouldRevealCountdown(true, elapsed))
                        ) {
                            gridView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showAppLongPressMenu(heldTarget) { refreshFolderGrid() }
                            return true
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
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

        folderDialog.setOnShowListener {
            AppearanceController.applyToDialog(folderDialog, prefs)
        }
        folderDialog.setOnDismissListener {
            cancelFolderHold()
            if (activeFolderHoldCancel === cancelFolderHold) {
                activeFolderHoldCancel = null
            }
        }
        folderDialog.show()
    }

    private fun showAppLongPressMenu(
        entry: AppEntry,
        onEdited: (() -> Unit)? = null
    ) {
        if (isFinishing || isDestroyed) return
        val isHidden = entry.packageName in prefs.hiddenHomePackages
        val actions = arrayOf(
            getString(R.string.icon_picker_edit_action),
            getString(if (isHidden) R.string.hidden_apps_action_unhide else R.string.hidden_apps_action_hide),
            getString(R.string.icon_picker_open_action)
        )
        val menuDialog = MaterialAlertDialogBuilder(this)
            .setTitle(entry.label)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> AppIconPickerDialog.show(this, prefs, entry) {
                        renderAppGrid(lastLoadedApps)
                        onEdited?.invoke()
                    }
                    1 -> {
                        val nextHidden = !isHidden
                        prefs.setAppHiddenOnHome(entry.packageName, nextHidden)
                        toast(
                            getString(
                                if (nextHidden) R.string.hidden_apps_toast_hidden else R.string.hidden_apps_toast_shown
                            )
                        )
                        renderAppGrid(lastLoadedApps)
                        onEdited?.invoke()
                    }
                    2 -> open(entry)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .create()
        menuDialog.setOnShowListener {
            AppearanceController.applyToDialog(menuDialog, prefs)
        }
        menuDialog.show()
    }

    // ------------------------------------------------------------------- actions
    private fun openAdminSettings() {
        policy.prepareForAdminActivity(this)
        startActivity(Intent(this, AdminSettingsActivity::class.java))
    }

    private fun open(entry: AppEntry) {
        AppLaunchGate.open(this, entry, apps)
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

        val shell = findViewById<View>(R.id.launcherShell)
        val content = findViewById<View>(R.id.launcherContent)
        val dock = findViewById<View>(R.id.kioskBottomDock)
        val hBase = dp(20)
        val topBase = dp(12)
        val contentBottomBase = dp(8)
        val dockHBase = dp(16)
        val dockVBase = dp(10)
        ViewCompat.setOnApplyWindowInsetsListener(shell) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            content.setPadding(
                bars.left + hBase,
                bars.top + topBase,
                bars.right + hBase,
                contentBottomBase
            )
            dock.setPadding(
                bars.left + dockHBase,
                dockVBase,
                bars.right + dockHBase,
                bars.bottom + dockVBase
            )
            insets
        }
    }

    private fun syncSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        syncSystemBarAppearance(prefs)
        // Never hide the navigation bar: under lock task it is the Home button SystemUI offers.
        controller.show(WindowInsetsCompat.Type.navigationBars())
        if (!prefs.isKioskActiveNow() || !prefs.statusBarLocked || prefs.isAdminTemporarilyUnlocked()) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    private fun registerTimeTick() {
        if (timeTickReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                renderClock()
                renderPanicBanner()
                renderDetoxBanner()
            }
        }
        timeTickReceiver = receiver
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receiver,
                IntentFilter(Intent.ACTION_TIME_TICK),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.onFailure {
            Log.w(TAG, "Unable to register time tick receiver: ${it.message}")
            timeTickReceiver = null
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
        }.onFailure {
            Log.w(TAG, "Unable to register battery receiver: ${it.message}")
            batteryReceiver = null
        }
    }

    private fun gridColumns(): Int {
        val autoCols = (resources.configuration.screenWidthDp.coerceAtMost(960) / 104).coerceIn(3, 6)
        return HomeLayoutPolicy.resolveColumns(prefs.homeGridColumns, autoCols)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = "KioskLauncherActivity"
        const val EXTRA_PREVIEW_DETOX = "preview_detox"
        private const val STATE_AUTO_LAUNCHED_MODE = "auto_launched_mode"
        private const val STATE_CHECKED_FIRST_RUN = "checked_first_run_onboarding"

        /** Launcher-side update check is quiet and rate-limited; Admin can force one. */
        private const val UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
        private const val HOLD_TICK_MS = 100L
    }

    private class GridSpacing(context: Context) : RecyclerView.ItemDecoration() {
        private val density = context.resources.displayMetrics.density
        private var isListMode = false
        private var gap = (6 * density).toInt()
        private var listGap = (6 * density).toInt()

        fun update(listMode: Boolean, rowDensity: String) {
            isListMode = listMode
            val normalized = HomeLayoutPolicy.normalizeDensity(rowDensity)
            gap = when (normalized) {
                HomeLayoutPolicy.DENSITY_COMPACT -> (3 * density).toInt()
                HomeLayoutPolicy.DENSITY_SPACIOUS -> (10 * density).toInt()
                else -> (6 * density).toInt()
            }
            listGap = when (normalized) {
                HomeLayoutPolicy.DENSITY_COMPACT -> (4 * density).toInt()
                HomeLayoutPolicy.DENSITY_SPACIOUS -> (10 * density).toInt()
                else -> (6 * density).toInt()
            }
        }

        override fun getItemOffsets(
            outRect: Rect,
            view: View,
            parent: RecyclerView,
            state: RecyclerView.State
        ) {
            if (isListMode) {
                outRect.set(0, 0, 0, listGap)
            } else {
                outRect.set(gap, gap, gap, gap)
            }
        }
    }
}
