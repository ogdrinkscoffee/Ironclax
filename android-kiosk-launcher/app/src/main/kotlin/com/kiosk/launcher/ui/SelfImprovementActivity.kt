package com.kiosk.launcher.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.kiosk.launcher.sync.CloudSyncManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.kiosk.launcher.R
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.ActiveFocusSession
import com.kiosk.launcher.selfimprovement.AmbientSounds
import com.kiosk.launcher.selfimprovement.FocusAnalytics
import com.kiosk.launcher.selfimprovement.FocusModes
import com.kiosk.launcher.selfimprovement.FocusPhases
import com.kiosk.launcher.selfimprovement.FocusReminderScheduler
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalCategories
import com.kiosk.launcher.selfimprovement.GrowthEngines
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitAnalytics
import com.kiosk.launcher.selfimprovement.HabitCategories
import com.kiosk.launcher.selfimprovement.HabitLogStatus
import com.kiosk.launcher.selfimprovement.HabitScheduleTypes
import com.kiosk.launcher.selfimprovement.HabitTargetTypes
import com.kiosk.launcher.selfimprovement.Note
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.RecoveryMilestones
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.Task
import com.kiosk.launcher.selfimprovement.TaskCategories
import com.kiosk.launcher.selfimprovement.TaskPriorities
import com.kiosk.launcher.selfimprovement.TaskRecurrence
import com.kiosk.launcher.service.FocusTimerService
import com.kiosk.launcher.usage.DailyUsagePoint
import com.kiosk.launcher.usage.DailyUsageTracker
import com.kiosk.launcher.widget.GrowthWidgets
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/**
 * Upgraded Focus & Growth workspace organized into 5 calm Material 3 tabs:
 * Today, Habits, Tasks, Goals, and Notes.
 */
class SelfImprovementActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var repo: SelfImprovementRepository
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var scrollView: NestedScrollView
    private lateinit var swipeRefresh: SwipeRefreshLayout

    private lateinit var todaySection: View
    private lateinit var habitsSection: View
    private lateinit var tasksSection: View
    private lateinit var goalsSection: View
    private lateinit var notesSection: View

    // Today views
    private lateinit var activeBanner: View
    private lateinit var activeBannerTitle: TextView
    private lateinit var activeBannerClock: TextView
    private lateinit var scoreRing: FocusTimerRingView
    private lateinit var scoreValue: TextView
    private lateinit var streakLine: TextView
    private lateinit var todayHabitsLine: TextView
    private lateinit var todayFocusLine: TextView
    private lateinit var todayBestLine: TextView
    private lateinit var urgePanel: View
    private lateinit var urgeWhyPreview: TextView
    private lateinit var urgeCountdown: TextView
    private lateinit var kpiWeeklyFocus: TextView
    private lateinit var kpiUrges: TextView
    private lateinit var kpiOpenTasks: TextView
    private lateinit var peakHoursChart: PeakHoursBarView
    private lateinit var peakHourBadge: TextView
    private lateinit var peakHourHint: TextView
    private lateinit var usagePermissionBanner: View
    private lateinit var usageAnalyticsChart: UsageAnalyticsChartView
    private lateinit var usageSelectedDayReadout: TextView
    private lateinit var usageKpiTotalScreen: TextView
    private lateinit var usageKpiDailyAvg: TextView
    private lateinit var usageKpiTotalBlocks: TextView
    private lateinit var cleanChart: GrowthChartView
    private lateinit var habitChart: GrowthChartView
    private lateinit var milestonesRow: LinearLayout
    private lateinit var whyInput: EditText

    // Habits
    private lateinit var habitsSummary: TextView
    private lateinit var habitsSearchInput: EditText
    private lateinit var habitsSearchClearBtn: View
    private lateinit var habitsEmpty: View
    private lateinit var habitsContainer: LinearLayout
    private val expandedHabitIds = mutableSetOf<String>()

    // Tasks
    private lateinit var tasksSummary: TextView
    private lateinit var tasksSearchInput: EditText
    private lateinit var tasksSearchClearBtn: View
    private lateinit var tasksEmpty: View
    private lateinit var tasksTodayHeader: View
    private lateinit var tasksTodayContainer: LinearLayout
    private lateinit var tasksUpcomingHeader: View
    private lateinit var tasksUpcomingContainer: LinearLayout
    private lateinit var tasksCompletedToggle: MaterialButton
    private lateinit var tasksCompletedContainer: LinearLayout
    private var completedExpanded = false
    private val expandedTaskIds = mutableSetOf<String>()

    // Goals
    private lateinit var goalsSummary: TextView
    private lateinit var goalsSearchInput: EditText
    private lateinit var goalsSearchClearBtn: View
    private lateinit var goalsEmpty: View
    private lateinit var goalsContainer: LinearLayout

    // Notes
    private lateinit var notesSummary: TextView
    private lateinit var notesReminderBtn: MaterialButton
    private lateinit var notesSearchInput: EditText
    private lateinit var notesSearchClearBtn: View
    private lateinit var notesTagScroll: View
    private lateinit var notesTagGroup: ChipGroup
    private lateinit var notesEmpty: View
    private lateinit var notesContainer: LinearLayout
    private var selectedTagFilter: String = ""
    private var ignoreTagCallback = false

    private var urgeTimer: CountDownTimer? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional — timer still runs cleanly inside app */ }

    private val focusStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            renderActiveSessionBanner()
        }
    }

    private val bannerTicker = object : Runnable {
        override fun run() {
            renderActiveSessionBanner()
            if (ActiveFocusSession.load(prefs)?.running == true) {
                uiHandler.postDelayed(this, 1000L)
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_self_improvement)

        prefs = KioskPreferences(this)
        repo = SelfImprovementRepository(this)
        AppearanceController.applyGlobalTheme(this, prefs)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationIcon(R.drawable.ic_chevron_down)
        toolbar.setNavigationOnClickListener { finish() }

        bottomNav = findViewById(R.id.focusBottomNav)
        scrollView = findViewById(R.id.siScroll)
        swipeRefresh = findViewById(R.id.siSwipeRefresh)
        applyEdgeToEdge(toolbar, bottomNav)
        applyResponsiveMaxWidth(findViewById(R.id.siContent), R.dimen.si_max_content_width)

        bindViews()
        wireSwipeRefresh()
        enableCooperativeHorizontalScrolling(findViewById(R.id.siContent))
        wireToday()
        wireHabits()
        wireTasks()
        wireGoals()
        wireNotes()
        wireBottomNav()

        if (repo.autoRolloverOverdue) {
            repo.runAutoRolloverOverdue()
        }
        val initialTab = intent.getIntExtra(EXTRA_INITIAL_TAB, TAB_TODAY)
        selectTab(initialTab)
        refreshAll()

        val focusPanels = listOf(
            R.id.siPanelHero to "focus_hero",
            R.id.siPanelPeakHours to "focus_peak_hours",
            R.id.siPanelUsageAnalytics to "focus_usage_analytics",
            R.id.siPanelCharts to "focus_charts",
            R.id.siPanelMilestones to "focus_milestones"
        )
        focusPanels.forEach { (id, key) ->
            val panel = findViewById<LinearLayout>(id)
            if (panel != null) {
                CollapsiblePanelHelper.attachToPanel(panel, panel, prefs, key)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            focusStateReceiver,
            IntentFilter(FocusTimerService.ACTION_FOCUS_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        uiHandler.post(bannerTicker)
    }

    override fun onResume() {
        super.onResume()
        AppearanceController.applyGlobalTheme(this, prefs)
        CollapsiblePanelHelper.refreshTheme(findViewById(R.id.siContent), prefs)
        if (repo.autoRolloverOverdue) {
            repo.runAutoRolloverOverdue()
        }
        refreshAll()
    }

    override fun onStop() {
        runCatching { unregisterReceiver(focusStateReceiver) }
        uiHandler.removeCallbacks(bannerTicker)
        super.onStop()
    }

    override fun onDestroy() {
        urgeTimer?.cancel()
        urgeTimer = null
        super.onDestroy()
    }

    private fun bindViews() {
        todaySection = findViewById(R.id.todaySection)
        habitsSection = findViewById(R.id.habitsSection)
        tasksSection = findViewById(R.id.tasksSection)
        goalsSection = findViewById(R.id.goalsSection)
        notesSection = findViewById(R.id.notesSection)

        activeBanner = findViewById(R.id.siActiveSessionBanner)
        activeBannerTitle = findViewById(R.id.siActiveBannerTitle)
        activeBannerClock = findViewById(R.id.siActiveBannerClock)
        scoreRing = findViewById(R.id.siScoreRing)
        scoreValue = findViewById(R.id.siScoreValue)
        streakLine = findViewById(R.id.siStreakLine)
        todayHabitsLine = findViewById(R.id.siTodayHabitsLine)
        todayFocusLine = findViewById(R.id.siTodayFocusLine)
        todayBestLine = findViewById(R.id.siTodayBestLine)
        urgePanel = findViewById(R.id.siUrgePanel)
        urgeWhyPreview = findViewById(R.id.siUrgeWhyPreview)
        urgeCountdown = findViewById(R.id.siUrgeCountdown)
        kpiWeeklyFocus = findViewById(R.id.siKpiWeeklyFocus)
        kpiUrges = findViewById(R.id.siKpiUrges)
        kpiOpenTasks = findViewById(R.id.siKpiOpenTasks)
        peakHoursChart = findViewById(R.id.siPeakHoursChart)
        peakHourBadge = findViewById(R.id.siPeakHourBadge)
        peakHourHint = findViewById(R.id.siPeakHourHint)
        usagePermissionBanner = findViewById(R.id.usagePermissionBanner)
        usageAnalyticsChart = findViewById(R.id.usageAnalyticsChart)
        usageSelectedDayReadout = findViewById(R.id.usageSelectedDayReadout)
        usageKpiTotalScreen = findViewById(R.id.usageKpiTotalScreen)
        usageKpiDailyAvg = findViewById(R.id.usageKpiDailyAvg)
        usageKpiTotalBlocks = findViewById(R.id.usageKpiTotalBlocks)
        cleanChart = findViewById(R.id.cleanChart)
        habitChart = findViewById(R.id.habitChart)
        habitChart.barMode = true
        habitChart.fixedMax = 100f
        milestonesRow = findViewById(R.id.siMilestonesRow)
        whyInput = findViewById(R.id.siWhyInput)

        habitsSummary = findViewById(R.id.habitsSummarySubtitle)
        habitsSearchInput = findViewById(R.id.habitsSearchInput)
        habitsSearchClearBtn = findViewById(R.id.habitsSearchClearBtn)
        habitsEmpty = findViewById(R.id.habitsEmpty)
        habitsContainer = findViewById(R.id.habitsContainer)

        tasksSummary = findViewById(R.id.tasksSummarySubtitle)
        tasksSearchInput = findViewById(R.id.tasksSearchInput)
        tasksSearchClearBtn = findViewById(R.id.tasksSearchClearBtn)
        tasksEmpty = findViewById(R.id.tasksEmpty)
        tasksTodayHeader = findViewById(R.id.tasksTodayHeader)
        tasksTodayContainer = findViewById(R.id.tasksTodayContainer)
        tasksUpcomingHeader = findViewById(R.id.tasksUpcomingHeader)
        tasksUpcomingContainer = findViewById(R.id.tasksUpcomingContainer)
        tasksCompletedToggle = findViewById(R.id.tasksCompletedToggle)
        tasksCompletedContainer = findViewById(R.id.tasksCompletedContainer)

        goalsSummary = findViewById(R.id.goalsSummarySubtitle)
        goalsSearchInput = findViewById(R.id.goalsSearchInput)
        goalsSearchClearBtn = findViewById(R.id.goalsSearchClearBtn)
        goalsEmpty = findViewById(R.id.goalsEmpty)
        goalsContainer = findViewById(R.id.goalsContainer)

        notesSummary = findViewById(R.id.notesSummarySubtitle)
        notesReminderBtn = findViewById(R.id.notesReminderBtn)
        notesSearchInput = findViewById(R.id.notesSearchInput)
        notesSearchClearBtn = findViewById(R.id.notesSearchClearBtn)
        notesTagScroll = findViewById(R.id.notesTagScroll)
        notesTagGroup = findViewById(R.id.notesTagGroup)
        notesEmpty = findViewById(R.id.notesEmpty)
        notesContainer = findViewById(R.id.notesContainer)

        scoreRing.setStrokeDp(9)
        scoreRing.setRingColors(
            track = colorOf(R.color.surface_alt),
            active = colorOf(R.color.accent)
        )
    }

    private fun wireBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_today -> { showSection(todaySection); true }
                R.id.nav_habits -> { showSection(habitsSection); true }
                R.id.nav_tasks -> { showSection(tasksSection); true }
                R.id.nav_goals -> { showSection(goalsSection); true }
                R.id.nav_notes -> { showSection(notesSection); true }
                else -> false
            }
        }
    }

    private fun selectTab(tabIndex: Int) {
        val id = when (tabIndex) {
            TAB_HABITS -> R.id.nav_habits
            TAB_TASKS -> R.id.nav_tasks
            TAB_GOALS -> R.id.nav_goals
            TAB_NOTES -> R.id.nav_notes
            else -> R.id.nav_today
        }
        bottomNav.selectedItemId = id
        showSection(
            when (tabIndex) {
                TAB_HABITS -> habitsSection
                TAB_TASKS -> tasksSection
                TAB_GOALS -> goalsSection
                TAB_NOTES -> notesSection
                else -> todaySection
            }
        )
    }

    private fun showSection(target: View) {
        listOf(todaySection, habitsSection, tasksSection, goalsSection, notesSection).forEach { v ->
            v.visibility = if (v === target) View.VISIBLE else View.GONE
        }
        scrollView.scrollTo(0, 0)
    }

    // ------------------------------------------------------------------ TODAY
    private fun wireToday() {
        findViewById<View>(R.id.siActiveBannerOpenBtn).setOnClickListener {
            it.hapticLightTap()
            startActivity(Intent(this, FocusSessionActivity::class.java))
        }
        activeBanner.setOnClickListener {
            startActivity(Intent(this, FocusSessionActivity::class.java))
        }
        findViewById<View>(R.id.siStartFocusBtn).setOnClickListener {
            it.hapticConfirm()
            val existing = ActiveFocusSession.load(prefs)
            if (existing != null) {
                startActivity(Intent(this, FocusSessionActivity::class.java))
            } else {
                openFocusLauncherSheet(preselectedTask = null)
            }
        }
        findViewById<View>(R.id.siMarkCleanBtn).setOnClickListener { view ->
            val logged = repo.markCleanDay()
            if (logged) view.hapticConfirm() else view.hapticTick()
            toast(getString(if (logged) R.string.streak_logged_today else R.string.streak_already_logged))
            GrowthWidgets.refreshAll(this)
            refreshToday()
        }
        findViewById<View>(R.id.siSlipReflectBtn).setOnClickListener {
            it.hapticTick()
            openSlipReflectionDialog()
        }

        findViewById<View>(R.id.toolbarSosBtn).setOnClickListener {
            it.hapticTick()
            selectTab(TAB_TODAY)
            openUrgePanel()
        }
        findViewById<View>(R.id.siUrgeCloseBtn).setOnClickListener { closeUrgePanel() }
        findViewById<View>(R.id.siUrgeVictoryBtn).setOnClickListener {
            it.hapticConfirm()
            repo.logUrgeVictory()
            toast(getString(R.string.urge_logged))
            closeUrgePanel()
            refreshToday()
        }

        findViewById<View>(R.id.siWhySaveBtn).setOnClickListener {
            it.hapticConfirm()
            repo.whyIStarted = whyInput.text.toString()
            toast(getString(R.string.reminder_saved))
        }

        peakHoursChart.onSelectHour = { hour, mins ->
            peakHourHint.text = getString(R.string.focus_peak_hour_selected_fmt, hour, mins)
        }

        usageAnalyticsChart.onDaySelected = { pt -> updateUsageDayReadout(pt) }
        findViewById<View>(R.id.usagePermissionGrantButton).setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            }.onFailure {
                toast(getString(R.string.usage_permission_open_failed))
            }
        }
    }

    private fun openUrgePanel() {
        urgePanel.visibility = View.VISIBLE
        val why = repo.whyIStarted
        urgeWhyPreview.text = if (why.isNotBlank()) why else getString(R.string.focus_sos_default_why)
        urgeTimer?.cancel()
        urgeCountdown.text = "60"
        urgeTimer = object : CountDownTimer(60_000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                urgeCountdown.text = ((millisUntilFinished + 999L) / 1000L).toInt().toString()
            }

            override fun onFinish() {
                urgeCountdown.text = "0"
            }
        }.start()
        scrollView.smoothScrollTo(0, 0)
    }

    private fun closeUrgePanel() {
        urgeTimer?.cancel()
        urgeTimer = null
        urgePanel.visibility = View.GONE
    }

    private fun openSlipReflectionDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val triggerInput = EditText(this).apply {
            hint = getString(R.string.focus_slip_trigger_hint)
            setSingleLine(true)
        }
        val reflectInput = EditText(this).apply {
            hint = getString(R.string.focus_slip_reflection_hint)
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(triggerInput)
        box.addView(reflectInput)
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.focus_slip_dialog_title)
            .setMessage(R.string.focus_slip_dialog_body)
            .setView(box)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.focus_slip_confirm) { _, _ ->
                repo.recordSlipAndReflect(triggerInput.text.toString(), reflectInput.text.toString())
                toast(getString(R.string.focus_slip_saved))
                GrowthWidgets.refreshAll(this)
                refreshToday()
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun openFocusLauncherSheet(preselectedTask: Task?) {
        maybeRequestNotificationPermission()
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_focus_launcher, null)
        sheet.setContentView(view)

        val modeGroup = view.findViewById<ChipGroup>(R.id.flModeGroup)
        val durationScroll = view.findViewById<View>(R.id.flDurationScroll)
        val durationGroup = view.findViewById<ChipGroup>(R.id.flDurationGroup)
        val pomodoroGroup = view.findViewById<ChipGroup>(R.id.flPomodoroGroup)
        val intentionInput = view.findViewById<EditText>(R.id.flIntentionInput)
        val taskSpinner = view.findViewById<Spinner>(R.id.flTaskSpinner)
        val ambientGroup = view.findViewById<ChipGroup>(R.id.flAmbientGroup)
        val lockSwitch = view.findViewById<MaterialSwitch>(R.id.flLockAppsSwitch)
        val strictSwitch = view.findViewById<MaterialSwitch>(R.id.flStrictSwitch)

        val openTasks = repo.tasks().filter { !it.done }
        val spinnerItems = listOf(getString(R.string.focus_no_linked_task)) + openTasks.map { it.title }
        taskSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, spinnerItems)
        if (preselectedTask != null) {
            intentionInput.setText(preselectedTask.title)
            val idx = openTasks.indexOfFirst { it.id == preselectedTask.id }
            if (idx >= 0) taskSpinner.setSelection(idx + 1)
        }

        modeGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.flModePomodoro -> {
                    durationScroll.visibility = View.GONE
                    pomodoroGroup.visibility = View.VISIBLE
                }
                R.id.flModeFlowtime -> {
                    durationScroll.visibility = View.GONE
                    pomodoroGroup.visibility = View.GONE
                }
                else -> {
                    durationScroll.visibility = View.VISIBLE
                    pomodoroGroup.visibility = View.GONE
                }
            }
        }

        view.findViewById<View>(R.id.flStartBtn).setOnClickListener {
            val mode = when (modeGroup.checkedChipId) {
                R.id.flModePomodoro -> FocusModes.POMODORO
                R.id.flModeFlowtime -> FocusModes.FLOWTIME
                else -> FocusModes.PRESET
            }
            val focusMins: Int
            val breakMins: Int
            if (mode == FocusModes.POMODORO) {
                if (pomodoroGroup.checkedChipId == R.id.flPomo50) {
                    focusMins = 50; breakMins = 10
                } else {
                    focusMins = 25; breakMins = 5
                }
            } else {
                focusMins = when (durationGroup.checkedChipId) {
                    R.id.flDur15 -> 15
                    R.id.flDur45 -> 45
                    R.id.flDur60 -> 60
                    R.id.flDur90 -> 90
                    else -> 25
                }
                breakMins = 5
            }
            val sound = when (ambientGroup.checkedChipId) {
                R.id.flSoundRain -> AmbientSounds.RAIN
                R.id.flSoundBrown -> AmbientSounds.BROWN
                R.id.flSoundWhite -> AmbientSounds.WHITE
                else -> AmbientSounds.OFF
            }
            val selectedTask = openTasks.getOrNull(taskSpinner.selectedItemPosition - 1)
            val rawIntention = intentionInput.text?.toString()?.trim().orEmpty()
            val intention = rawIntention.ifBlank { selectedTask?.title.orEmpty() }

            val session = ActiveFocusSession.create(
                mode = mode,
                focusMinutes = focusMins,
                breakMinutes = breakMins,
                intention = intention,
                linkedTaskId = selectedTask?.id.orEmpty(),
                lockApps = lockSwitch.isChecked,
                strictMode = strictSwitch.isChecked,
                ambientSound = sound,
                nowElapsedMs = SystemClock.elapsedRealtime(),
                nowWallMs = System.currentTimeMillis()
            )
            it.hapticConfirm()
            FocusTimerService.startSession(this, session)
            sheet.dismiss()
            startActivity(Intent(this, FocusSessionActivity::class.java))
        }
        SheetWindowHelper.configure(
            dialog = sheet,
            prefs = prefs,
            scrollBody = view
        )
        sheet.show()
    }

    private fun maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun renderActiveSessionBanner() {
        val session = ActiveFocusSession.load(prefs)
        if (session == null) {
            activeBanner.visibility = View.GONE
            return
        }
        activeBanner.visibility = View.VISIBLE
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val ms = if (session.isFlowtime) session.elapsedMs(nowElapsed, nowWall)
        else session.remainingMs(nowElapsed, nowWall)
        activeBannerClock.text = ActiveFocusSession.formatClock(ms)
        activeBannerTitle.text = when {
            !session.running -> getString(R.string.focus_notif_paused)
            session.phase == FocusPhases.BREAK -> getString(R.string.focus_phase_break)
            session.intention.isNotBlank() -> session.intention
            else -> getString(R.string.focus_notif_focusing)
        }
    }

    private fun refreshToday() {
        renderActiveSessionBanner()
        val habitProg = repo.todayHabitProgress()
        val habitPct = if (habitProg.total == 0) 0 else Math.round(habitProg.completed * 100f / habitProg.total)
        val focusToday = repo.todayFocusMinutes()
        val score = FocusAnalytics.focusScore(
            streakDays = prefs.streak,
            habitPercentToday = habitPct,
            focusMinutesToday = focusToday,
            urgeVictories = repo.urgeVictories
        )

        scoreRing.setProgress(score / 100f)
        scoreValue.text = score.toString()
        streakLine.text = getString(R.string.focus_streak_line_fmt, prefs.streak.coerceAtLeast(0))
        todayHabitsLine.text = getString(R.string.focus_habits_ratio_fmt, habitProg.completed, habitProg.total)
        todayFocusLine.text = getString(R.string.focus_minutes_today_fmt, focusToday)
        todayBestLine.text = getString(R.string.focus_best_streak_fmt, maxOf(prefs.bestStreak, prefs.streak))

        kpiWeeklyFocus.text = getString(R.string.focus_minutes_short_fmt, repo.weeklyFocusMinutes())
        kpiUrges.text = repo.urgeVictories.toString()
        kpiOpenTasks.text = repo.openTasks().toString()

        val sessions = repo.focusSessions()
        val bins = FocusAnalytics.peakHourMinutes(sessions).toList()
        peakHoursChart.hourlyMinutes = bins
        val bestHour = FocusAnalytics.bestFocusHour(sessions)
        peakHourBadge.text = if (bestHour != null) {
            String.format(Locale.US, "%02d:00", bestHour)
        } else {
            getString(R.string.focus_peak_none)
        }

        val summary = DailyUsageTracker.buildWeeklySummary(this, prefs)
        usageKpiTotalScreen.text = DailyUsageTracker.formatDurationCompact(summary.totalScreenTimeSeconds)
        usageKpiDailyAvg.text = DailyUsageTracker.formatDurationCompact(summary.averageScreenTimeSeconds)
        usageKpiTotalBlocks.text = summary.totalBlockedEvents.toString()
        usageAnalyticsChart.points = summary.days
        updateUsageDayReadout(summary.days.getOrNull(usageAnalyticsChart.selectedIndex) ?: summary.days.lastOrNull())
        usagePermissionBanner.visibility = if (summary.hasUsagePermission) View.GONE else View.VISIBLE

        val days = repo.last30Days()
        val labels = days.map { dayShortLabel(it.day) }
        cleanChart.labels = labels
        cleanChart.values = days.map { it.cleanStreakDay.toFloat() }
        habitChart.labels = labels
        habitChart.values = days.map { it.habitPercent.toFloat() }
        findViewById<TextView>(R.id.cleanChartCaption).text = getString(R.string.chart_current_fmt, prefs.streak)
        findViewById<TextView>(R.id.habitChartCaption).text =
            getString(R.string.chart_avg_fmt, days.sumOf { it.habitPercent } / days.size.coerceAtLeast(1))

        val unlocked = repo.unlockedMilestones().toSet()
        milestonesRow.removeAllViews()
        RecoveryMilestones.ALL.forEach { day ->
            val earned = unlocked.contains(day)
            val badge = TextView(this).apply {
                text = getString(R.string.milestone_badge_fmt, day)
                textSize = 12.5f
                setTextColor(colorOf(if (earned) R.color.lock_accent_text else R.color.text_secondary))
                setBackgroundResource(R.drawable.bg_input_rounded)
                backgroundTintList = ContextCompat.getColorStateList(
                    this@SelfImprovementActivity,
                    if (earned) R.color.accent else R.color.surface_alt
                )
                setPadding(dp(12), dp(8), dp(12), dp(8))
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                layoutParams = lp
            }
            milestonesRow.addView(badge)
        }

        if (whyInput.text.isNullOrEmpty() && repo.whyIStarted.isNotBlank()) {
            whyInput.setText(repo.whyIStarted)
        }
    }

    private fun updateUsageDayReadout(point: DailyUsagePoint?) {
        usageSelectedDayReadout.text = if (point == null) "" else getString(
            R.string.usage_selected_day_fmt,
            point.date,
            DailyUsageTracker.formatDurationCompact(point.screenTimeSeconds),
            point.blockedEvents
        )
    }

    private fun wireSwipeRefresh() {
        swipeRefresh.setColorSchemeColors(colorOf(R.color.accent))
        swipeRefresh.setProgressBackgroundColorSchemeColor(colorOf(R.color.surface_elevated))
        swipeRefresh.setOnRefreshListener {
            if (CloudSyncManager.isSignedIn(this)) {
                CloudSyncManager.syncAllNow(this, "manual") { result ->
                    if (!isFinishing && !isDestroyed) {
                        swipeRefresh.isRefreshing = false
                        refreshAll()
                        GrowthWidgets.refreshAll(this)
                        if (!result.success && result.message.isNotBlank()) {
                            toast(result.message)
                        }
                    }
                }
            } else {
                refreshAll()
                GrowthWidgets.refreshAll(this)
                swipeRefresh.isRefreshing = false
                toast(getString(R.string.growth_refreshed_local))
            }
        }
    }

    private fun enableCooperativeHorizontalScrolling(root: View?) {
        if (root == null) return
        if (root is HorizontalScrollView) {
            val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
            var startX = 0f
            var startY = 0f
            root.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = event.x
                        startY = event.y
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = kotlin.math.abs(event.x - startX)
                        val dy = kotlin.math.abs(event.y - startY)
                        if (dx > touchSlop && dx > dy * 1.2f) {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                false
            }
        } else if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                enableCooperativeHorizontalScrolling(root.getChildAt(i))
            }
        }
    }

    private fun wireSearchBar(input: EditText, clearBtn: View, onQueryChanged: () -> Unit) {
        clearBtn.setOnClickListener {
            input.setText("")
            clearBtn.visibility = View.GONE
            onQueryChanged()
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                clearBtn.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                onQueryChanged()
            }
        })
    }

    private fun attachSwipeActions(
        target: View,
        onSwipeComplete: () -> Unit,
        onSwipeDelete: () -> Unit
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val threshold = dp(92).toFloat()
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        var downX = 0f
        var downY = 0f
        var draggingHorizontal = false
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    draggingHorizontal = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!draggingHorizontal && kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f) {
                        draggingHorizontal = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (draggingHorizontal) {
                        v.translationX = (dx * 0.65f).coerceIn(-threshold * 1.35f, threshold * 1.35f)
                        v.alpha = (1f - (kotlin.math.abs(v.translationX) / (threshold * 3.2f))).coerceAtLeast(0.62f)
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (draggingHorizontal) {
                        val dx = event.rawX - downX
                        val effectiveDx = if (isRtl) -dx else dx
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        v.animate().translationX(0f).alpha(1f).setDuration(160L).start()
                        draggingHorizontal = false
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            when {
                                effectiveDx >= threshold -> onSwipeComplete()
                                effectiveDx <= -threshold -> onSwipeDelete()
                            }
                        }
                        true
                    } else false
                }
                else -> false
            }
        }
    }

    private fun confirmDeleteItem(title: String, message: String, onConfirm: () -> Unit) {
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.confirm_delete_title, title))
            .setMessage(message)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ -> onConfirm() }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun deleteHabitSafely(habit: Habit) {
        val doDelete = {
            FocusReminderScheduler.cancelHabitReminder(this, habit.id)
            repo.removeHabit(habit.id)
            GrowthWidgets.refreshAll(this)
            refreshHabits()
            refreshToday()
            showUndoSnackbar(R.string.habit_deleted_toast) {
                repo.restoreHabit(habit)
                if (habit.reminderHour >= 0) {
                    FocusReminderScheduler.scheduleHabitReminder(this, habit)
                }
                GrowthWidgets.refreshAll(this)
                refreshHabits()
                refreshToday()
            }
        }
        if (habit.subHabits.isNotEmpty()) {
            confirmDeleteItem(
                habit.title,
                getString(R.string.confirm_delete_habit_children, habit.subHabits.size),
                doDelete
            )
        } else {
            doDelete()
        }
    }

    private fun deleteTaskSafely(task: Task) {
        val tree = repo.collectTaskTree(task.id)
        val childCount = (tree.size - 1).coerceAtLeast(0)
        val doDelete = {
            val removed = repo.removeTaskWithChildren(task.id)
            refreshTasks()
            refreshToday()
            showUndoSnackbar(R.string.task_deleted_toast) {
                repo.restoreTasks(removed)
                refreshTasks()
                refreshToday()
            }
        }
        if (childCount > 0) {
            confirmDeleteItem(
                task.title,
                getString(R.string.confirm_delete_task_children, childCount),
                doDelete
            )
        } else {
            doDelete()
        }
    }

    // ----------------------------------------------------------------- HABITS
    private fun wireHabits() {
        findViewById<View>(R.id.habitOpenSheetBtn).setOnClickListener {
            it.hapticLightTap()
            openHabitEditorSheet()
        }
        wireSearchBar(habitsSearchInput, habitsSearchClearBtn) { refreshHabits() }
    }

    private fun rootAnchor(): View =
        this@SelfImprovementActivity.findViewById<View>(R.id.siRoot) ?: window.decorView

    private fun showUndoSnackbar(messageRes: Int, onUndo: () -> Unit) {
        Snackbar.make(rootAnchor(), messageRes, Snackbar.LENGTH_LONG)
            .setAction(R.string.btn_undo) { onUndo() }
            .show()
    }

    private fun openHabitEditorSheet() {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_habit_editor, null)
        sheet.setContentView(view)

        val iconBtn = view.findViewById<MaterialButton>(R.id.heIconBtn)
        val titleInput = view.findViewById<EditText>(R.id.heTitleInput)
        val trackGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.heTrackGroup)
        val amountRow = view.findViewById<View>(R.id.heAmountRow)
        val amountValueInput = view.findViewById<EditText>(R.id.heAmountValueInput)
        val amountUnitInput = view.findViewById<EditText>(R.id.heAmountUnitInput)
        val cadenceGroup = view.findViewById<MaterialButtonToggleGroup>(R.id.heCadenceGroup)
        val cadenceHelper = view.findViewById<TextView>(R.id.heCadenceHelper)
        val weekdaysGroup = view.findViewById<ChipGroup>(R.id.heWeekdaysGroup)
        val targetSpinner = view.findViewById<Spinner>(R.id.heWeeklyTargetSpinner)
        val reminderSwitch = view.findViewById<MaterialSwitch>(R.id.heReminderSwitch)
        val reminderSubtitle = view.findViewById<TextView>(R.id.heReminderSubtitle)
        val reminderRow = view.findViewById<View>(R.id.heReminderRow)
        val catSpinner = view.findViewById<Spinner>(R.id.heCategorySpinner)

        val iconChoices = listOf("", "📖", "💪", "🧘", "💧", "✍️", "🎯", "🌙", "🚶", "🛡️")
        var iconIndex = 0
        iconBtn.setOnClickListener {
            it.hapticTick()
            iconIndex = (iconIndex + 1) % iconChoices.size
            val nextIcon = iconChoices[iconIndex]
            iconBtn.text = if (nextIcon.isEmpty()) "?" else nextIcon
        }

        catSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, HabitCategories.ALL)
        val targetCounts = (7 downTo 1).toList()
        val targets = targetCounts.map { count ->
            resources.getQuantityString(R.plurals.habit_weekly_target_item, count, count)
        }
        targetSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, targets)
        targetSpinner.setSelection(4) // 3 days per week default when switching to Weekly

        val dayRes = listOf(
            R.string.habit_day_sun,
            R.string.habit_day_mon,
            R.string.habit_day_tue,
            R.string.habit_day_wed,
            R.string.habit_day_thu,
            R.string.habit_day_fri,
            R.string.habit_day_sat
        )
        val selectedWeekdays = mutableSetOf(1, 2, 3, 4, 5)
        dayRes.forEachIndexed { idx, resId ->
            val chip = Chip(this).apply {
                text = getString(resId)
                isCheckable = true
                isChecked = selectedWeekdays.contains(idx)
                minHeight = dp(48)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedWeekdays.add(idx) else selectedWeekdays.remove(idx)
                }
            }
            weekdaysGroup.addView(chip)
        }

        trackGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            amountRow.visibility = if (checkedId == R.id.heTrackAmount) View.VISIBLE else View.GONE
        }

        fun updateCadenceHelper() {
            when (cadenceGroup.checkedButtonId) {
                R.id.heCadenceSomeDays -> {
                    weekdaysGroup.visibility = View.VISIBLE
                    targetSpinner.visibility = View.GONE
                    cadenceHelper.text = getString(R.string.habit_due_some_days)
                }
                R.id.heCadenceWeekly -> {
                    weekdaysGroup.visibility = View.GONE
                    targetSpinner.visibility = View.VISIBLE
                    val count = targetCounts.getOrElse(targetSpinner.selectedItemPosition) { 3 }
                    cadenceHelper.text = resources.getQuantityString(R.plurals.habit_due_weekly_hint, count, count)
                }
                else -> {
                    weekdaysGroup.visibility = View.GONE
                    targetSpinner.visibility = View.GONE
                    cadenceHelper.text = getString(R.string.habit_due_every_day)
                }
            }
        }
        cadenceGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) updateCadenceHelper()
        }
        targetSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateCadenceHelper()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        var remHour = 8
        var remMin = 0
        var reminderEnabled = false
        fun pickReminderTime(disableOnCancel: Boolean) {
            val picker = TimePickerDialog(
                this,
                { _, h, m ->
                    remHour = h
                    remMin = m
                    reminderEnabled = true
                    reminderSwitch.isChecked = true
                    reminderSubtitle.text = getString(R.string.habit_reminder_time_fmt, h, m)
                },
                remHour,
                remMin,
                false
            )
            if (disableOnCancel) {
                picker.setOnCancelListener {
                    reminderEnabled = false
                    reminderSwitch.isChecked = false
                    reminderSubtitle.text = getString(R.string.habit_reminder_subtitle)
                }
            }
            picker.show()
        }
        reminderSwitch.setOnCheckedChangeListener { _, checked ->
            if (checked && !reminderEnabled) {
                pickReminderTime(disableOnCancel = true)
            } else if (!checked) {
                reminderEnabled = false
                reminderSubtitle.text = getString(R.string.habit_reminder_subtitle)
            }
        }
        reminderRow.setOnClickListener {
            if (reminderSwitch.isChecked) {
                pickReminderTime(disableOnCancel = false)
            } else {
                reminderSwitch.isChecked = true
            }
        }

        view.findViewById<View>(R.id.heSaveBtn).setOnClickListener {
            val title = titleInput.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) {
                toast(getString(R.string.habit_title_required))
                return@setOnClickListener
            }
            val cat = HabitCategories.ALL.getOrElse(catSpinner.selectedItemPosition) { HabitCategories.RECOVERY }
            val isAmount = trackGroup.checkedButtonId == R.id.heTrackAmount
            val targetType = if (isAmount) HabitTargetTypes.NUMERIC else HabitTargetTypes.BOOLEAN
            val targetValue = if (isAmount) amountValueInput.text?.toString()?.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 1.0 else 1.0
            val targetUnit = if (isAmount) amountUnitInput.text?.toString()?.trim().orEmpty() else ""
            val (scheduleType, weeklyTarget, weekdays) = when (cadenceGroup.checkedButtonId) {
                R.id.heCadenceSomeDays -> {
                    val days = if (selectedWeekdays.isEmpty()) listOf(1, 2, 3, 4, 5) else selectedWeekdays.sorted()
                    Triple(HabitScheduleTypes.WEEKDAYS, days.size.coerceIn(1, 7), days)
                }
                R.id.heCadenceWeekly -> {
                    val count = targetCounts.getOrElse(targetSpinner.selectedItemPosition) { 3 }
                    Triple(HabitScheduleTypes.WEEKLY_COUNT, count, emptyList())
                }
                else -> Triple(HabitScheduleTypes.DAILY, 7, emptyList())
            }
            val newId = repo.addHabit(
                title = title,
                category = cat,
                weeklyTarget = weeklyTarget,
                reminderHour = if (reminderEnabled) remHour else -1,
                reminderMinute = if (reminderEnabled) remMin else 0,
                icon = iconChoices[iconIndex],
                targetType = targetType,
                targetValue = targetValue,
                targetUnit = targetUnit,
                scheduleType = scheduleType,
                scheduleWeekdays = weekdays
            )
            if (newId != null && reminderEnabled) {
                maybeRequestNotificationPermission()
                repo.habits().firstOrNull { it.id == newId }?.let {
                    FocusReminderScheduler.scheduleHabitReminder(this, it)
                }
            }
            it.hapticConfirm()
            sheet.dismiss()
            refreshHabits()
            refreshToday()
        }
        SheetWindowHelper.configure(
            dialog = sheet,
            prefs = prefs,
            scrollBody = view
        )
        sheet.show()
    }

    private fun refreshHabits() {
        val query = habitsSearchInput.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val allHabits = repo.habits().filter { h ->
            if (query.isEmpty()) true
            else h.title.lowercase(Locale.ROOT).contains(query) ||
                h.category.lowercase(Locale.ROOT).contains(query) ||
                h.tags.any { it.lowercase(Locale.ROOT).contains(query) } ||
                h.subHabits.any { sh ->
                    sh.title.lowercase(Locale.ROOT).contains(query) ||
                        sh.note.lowercase(Locale.ROOT).contains(query)
                }
        }
        val habits = allHabits.filter { !it.archived }
        val archivedCount = allHabits.count { it.archived }
        val today = repo.today()
        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val prog = repo.todayHabitProgress()
        val xp = GrowthEngines.computeHabitXpAndBadges(repo.habits(), prefs.streak, repo.focusSessions().size, settings, todayIso)
        val vacationSuffix = if (GrowthEngines.isDateInVacationPause(settings, todayIso)) {
            " (${getString(R.string.growth_vacation_paused_short)})"
        } else ""
        habitsSummary.text = getString(R.string.focus_habits_ratio_fmt, prog.completed, prog.total) +
            ", Lv.${xp.level}" + vacationSuffix
        habitsEmpty.visibility = if (habits.isEmpty() && archivedCount == 0) View.VISIBLE else View.GONE
        habitsContainer.removeAllViews()

        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        toolsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.growth_stacks_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openHabitsToolsSheet(this@SelfImprovementActivity, prefs, repo) {
                    GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                    refreshHabits()
                    refreshToday()
                }
            }
        })
        if (archivedCount > 0) {
            toolsRow.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            toolsRow.addView(TextView(this).apply {
                text = getString(R.string.habit_archived_count_fmt, archivedCount)
                textSize = 12f
                setTextColor(colorOf(R.color.text_secondary))
            })
        }
        habitsContainer.addView(toolsRow)

        allHabits.forEach { habit ->
            if (!habit.archived) {
                habitsContainer.addView(buildHabitCard(habit, today))
            }
        }
        if (archivedCount > 0) {
            allHabits.filter { it.archived }.forEach { habit ->
                habitsContainer.addView(buildHabitCard(habit, today))
            }
        }
    }

    private fun buildHabitCard(habit: Habit, today: Long): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_tonal_card)
            setPadding(dp(16), dp(16), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val todayIso = repo.todayIso()
        val settings = repo.habitSettings()
        val statusToday = GrowthEngines.getHabitDayStatus(habit, todayIso)
        val doneToday = statusToday == HabitLogStatus.FULL || statusToday == HabitLogStatus.MIN || habit.days.contains(today)
        val graceToday = habit.graceDayEpochDay == today || habit.freezeDays.contains(todayIso)
        val streak = GrowthEngines.computeHabitStreakWithPauses(habit, todayIso, settings)
        val strength = GrowthEngines.computeHabitStrength(habit, todayIso, settings)
        val weekCount = HabitAnalytics.completedThisWeek(habit, today)
        val rate30 = HabitAnalytics.completionRate30(habit, today)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titlePrefix = if (habit.icon.isNotBlank()) "${habit.icon} " else ""
        val archivedTag = if (habit.archived) " ${getString(R.string.habit_archived_badge)}" else ""
        titleCol.addView(TextView(this).apply {
            text = "$titlePrefix${habit.title}$archivedTag"
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(colorOf(if (habit.archived) R.color.text_secondary else R.color.text_primary))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        titleCol.addView(TextView(this).apply {
            text = getString(R.string.habit_card_meta_fmt, habit.category, streak, weekCount, habit.weeklyTarget, rate30) +
                ", ${strength}% strength, ${GrowthSheets.formatEnumLabel(habit.mode)}, ${GrowthSheets.formatEnumLabel(habit.timeOfDay)}"
            textSize = 12f
            setTextColor(colorOf(R.color.text_secondary))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        header.addView(titleCol)

        val toggleBtn = MaterialButton(this).apply {
            text = getString(
                when {
                    doneToday -> R.string.habit_done_today
                    graceToday -> R.string.habit_grace_active
                    else -> R.string.habit_mark_done
                }
            )
            isAllCaps = false
            minimumHeight = dp(42)
            cornerRadius = dp(12)
            setTextColor(colorOf(if (doneToday) R.color.lock_accent_text else R.color.text_primary))
            backgroundTintList = ContextCompat.getColorStateList(
                this@SelfImprovementActivity,
                if (doneToday) R.color.accent else if (graceToday) R.color.warning_soft else R.color.surface_alt
            )
            setOnClickListener {
                it.hapticConfirm()
                repo.toggleHabitDay(habit.id, today)
                GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                refreshHabits()
                refreshToday()
            }
        }
        header.addView(toggleBtn)
        card.addView(header)

        val heatmap = HabitHeatmapView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            cells = HabitAnalytics.cells30(habit, today)
            onToggleDay = { epochDay ->
                repo.toggleHabitDay(habit.id, epochDay)
                GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                refreshHabits()
                refreshToday()
            }
        }
        card.addView(heatmap)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        if (HabitAnalytics.canUseGraceToday(habit, today)) {
            actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.habit_use_grace)
                isAllCaps = false
                setTextColor(colorOf(R.color.warning))
                setOnClickListener {
                    if (repo.useHabitGraceDay(habit.id, today)) {
                        it.hapticConfirm()
                        toast(getString(R.string.habit_grace_saved))
                        refreshHabits()
                        refreshToday()
                    }
                }
            })
        }
        val remText = if (habit.reminderHour >= 0) {
            getString(R.string.habit_reminder_set_fmt, habit.reminderHour, habit.reminderMinute)
        } else {
            getString(R.string.habit_set_reminder)
        }
        actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = remText
            isAllCaps = false
            setTextColor(colorOf(R.color.text_secondary))
            setOnClickListener {
                TimePickerDialog(
                    this@SelfImprovementActivity,
                    { _, h, m ->
                        repo.updateHabitReminder(habit.id, h, m)
                        maybeRequestNotificationPermission()
                        repo.habits().firstOrNull { it.id == habit.id }?.let { updated ->
                            FocusReminderScheduler.scheduleHabitReminder(this@SelfImprovementActivity, updated)
                        }
                        refreshHabits()
                    },
                    if (habit.reminderHour >= 0) habit.reminderHour else 8,
                    habit.reminderMinute,
                    false
                ).show()
            }
        })
        actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.growth_more_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openHabitDetailSheet(this@SelfImprovementActivity, prefs, repo, habit) {
                    GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                    refreshHabits()
                    refreshToday()
                }
            }
        })
        // Expandable inline subhabits on card (auto-complete parent when all done!)
        val subs = habit.subHabits.sortedBy { it.sortOrder }
        if (subs.isNotEmpty()) {
            val doneSubs = subs.count { it.doneDates.contains(todayIso) }
            val isExpanded = expandedHabitIds.contains(habit.id)
            val expandBtn = MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = (if (isExpanded) "▾ " else "▸ ") + getString(R.string.subhabit_section_fmt, doneSubs, subs.size)
                isAllCaps = false
                minimumHeight = dp(40)
                setTextColor(colorOf(R.color.accent))
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener {
                    it.hapticTick()
                    if (expandedHabitIds.contains(habit.id)) expandedHabitIds.remove(habit.id)
                    else expandedHabitIds.add(habit.id)
                    refreshHabits()
                }
            }
            card.addView(expandBtn)
            if (isExpanded) {
                val subList = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(8), 0, 0, dp(4))
                }
                subs.forEach { sh ->
                    val checked = sh.doneDates.contains(todayIso)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    row.addView(CheckBox(this).apply {
                        isChecked = checked
                        minimumWidth = dp(42)
                        minimumHeight = dp(42)
                        setOnClickListener {
                            hapticConfirm()
                            val res = repo.toggleSubHabitOnDate(habit.id, sh.id, todayIso)
                            GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                            refreshHabits()
                            refreshToday()
                            if (res.autoCompletedParent) {
                                toast(getString(R.string.subhabit_parent_autocompleted))
                            }
                        }
                    })
                    val txtCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    txtCol.addView(TextView(this).apply {
                        text = sh.title
                        textSize = 13.5f
                        setTextColor(colorOf(if (checked) R.color.text_secondary else R.color.text_primary))
                        if (checked) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    })
                    if (sh.note.isNotBlank()) {
                        txtCol.addView(TextView(this).apply {
                            text = sh.note
                            textSize = 11.5f
                            setTextColor(colorOf(R.color.text_secondary))
                            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        })
                    }
                    row.addView(txtCol)
                    subList.addView(row)
                }
                card.addView(subList)
            }
        }

        actions.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.btn_delete)
            isAllCaps = false
            minimumHeight = dp(48)
            setTextColor(colorOf(R.color.danger))
            setOnClickListener {
                deleteHabitSafely(habit)
            }
        })
        card.addView(actions)
        attachSwipeActions(
            card,
            onSwipeComplete = {
                card.hapticConfirm()
                repo.toggleHabitDay(habit.id, today)
                GrowthWidgets.refreshAll(this@SelfImprovementActivity)
                refreshHabits()
                refreshToday()
            },
            onSwipeDelete = {
                card.hapticTick()
                deleteHabitSafely(habit)
            }
        )
        return card
    }

    // ------------------------------------------------------------------ TASKS
    private fun wireTasks() {
        findViewById<View>(R.id.taskOpenSheetBtn).setOnClickListener {
            it.hapticLightTap()
            openTaskEditorSheet()
        }
        wireSearchBar(tasksSearchInput, tasksSearchClearBtn) { refreshTasks() }
        tasksCompletedToggle.setOnClickListener {
            it.hapticTick()
            completedExpanded = !completedExpanded
            tasksCompletedContainer.visibility = if (completedExpanded) View.VISIBLE else View.GONE
            updateCompletedToggleLabel(repo.groupedTasks().completed.size)
        }
    }

    private fun openTaskEditorSheet() {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_task_editor, null)
        sheet.setContentView(view)

        val titleInput = view.findViewById<EditText>(R.id.teTitleInput)
        val quickDateGroup = view.findViewById<ChipGroup>(R.id.teQuickDateGroup)
        val dateBtn = view.findViewById<MaterialButton>(R.id.teDateBtn)
        val timeBtn = view.findViewById<MaterialButton>(R.id.teTimeBtn)
        val priorityBtn = view.findViewById<MaterialButton>(R.id.tePriorityChipBtn)
        val moreOptionsBtn = view.findViewById<MaterialButton>(R.id.teMoreOptionsBtn)

        val todayIso = repo.todayIso()
        val tomorrowIso = GrowthEngines.addDaysIso(todayIso, 1)
        var chosenDate = todayIso
        var chosenTime = ""
        var priorityIdx = 1 // Medium default
        priorityBtn.text = TaskPriorities.ALL[priorityIdx]

        quickDateGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.teChipNoDate -> {
                    chosenDate = ""
                    dateBtn.text = getString(R.string.task_pick_date)
                }
                R.id.teChipTomorrow -> {
                    chosenDate = tomorrowIso
                    dateBtn.text = getString(R.string.task_pick_date)
                }
                R.id.teChipToday -> {
                    chosenDate = todayIso
                    dateBtn.text = getString(R.string.task_pick_date)
                }
            }
        }

        dateBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(
                this,
                { _, y, m, d ->
                    chosenDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                    dateBtn.text = chosenDate
                    quickDateGroup.clearCheck()
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
        timeBtn.setOnClickListener {
            TimePickerDialog(
                this,
                { _, h, m ->
                    chosenTime = String.format(Locale.US, "%02d:%02d", h, m)
                    timeBtn.text = chosenTime
                },
                9,
                0,
                false
            ).show()
        }
        priorityBtn.setOnClickListener {
            it.hapticTick()
            priorityIdx = (priorityIdx + 1) % TaskPriorities.ALL.size
            priorityBtn.text = TaskPriorities.ALL[priorityIdx]
        }

        moreOptionsBtn.setOnClickListener {
            val draftTitle = titleInput.text?.toString()?.trim().orEmpty()
            val pri = TaskPriorities.ALL[priorityIdx]
            val draftTask = Task(
                id = UUID.randomUUID().toString(),
                title = draftTitle,
                priority = pri,
                dueTime = chosenTime,
                dueDate = chosenDate,
                done = false,
                category = TaskCategories.GENERAL,
                isInbox = chosenDate.isEmpty()
            )
            sheet.dismiss()
            GrowthSheets.openTaskDetailSheet(this, prefs, repo, draftTask) {
                refreshTasks()
                refreshToday()
                refreshGoals()
            }
        }

        view.findViewById<View>(R.id.teSaveBtn).setOnClickListener {
            val title = titleInput.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) {
                toast(getString(R.string.task_title_required))
                return@setOnClickListener
            }
            val pri = TaskPriorities.ALL[priorityIdx]
            val parsed = GrowthEngines.parseQuickAddTask(title, todayIso)
            val finalDate = if (parsed.dueDate.isNotEmpty()) parsed.dueDate else chosenDate
            val finalTime = if (parsed.dueTime.isNotEmpty()) parsed.dueTime else chosenTime
            val finalPriority = if (parsed.priority.isNotEmpty()) parsed.priority else pri
            val newTask = Task(
                id = UUID.randomUUID().toString(),
                title = parsed.title.ifEmpty { title },
                priority = finalPriority,
                dueTime = finalTime,
                dueDate = finalDate,
                done = false,
                category = parsed.tags.firstOrNull() ?: TaskCategories.GENERAL,
                tags = parsed.tags,
                contextTag = parsed.contextTag,
                estimatedMinutes = parsed.estimatedMinutes,
                energyLevel = parsed.energyLevel.ifEmpty { "none" },
                isInbox = finalDate.isEmpty() && parsed.tags.isEmpty() && finalTime.isEmpty()
            )
            repo.saveTask(newTask)
            it.hapticConfirm()
            sheet.dismiss()
            refreshTasks()
            refreshToday()
        }
        SheetWindowHelper.configure(
            dialog = sheet,
            prefs = prefs,
            scrollBody = view
        )
        sheet.show()
    }

    private fun refreshTasks() {
        val groupedRaw = repo.groupedTasks()
        val allTasks = repo.tasks()
        val query = tasksSearchInput.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        fun matchesTaskQuery(task: Task): Boolean {
            if (query.isEmpty()) return true
            if (task.title.lowercase(Locale.ROOT).contains(query)) return true
            if (task.category.lowercase(Locale.ROOT).contains(query)) return true
            if (task.tags.any { it.lowercase(Locale.ROOT).contains(query) }) return true
            return GrowthEngines.getChildTasks(allTasks, task.id).any { it.title.lowercase(Locale.ROOT).contains(query) }
        }
        val todayList = groupedRaw.today.filter(::matchesTaskQuery)
        val upcomingList = groupedRaw.upcoming.filter(::matchesTaskQuery)
        val completedList = groupedRaw.completed.filter(::matchesTaskQuery)
        val totalOpen = groupedRaw.today.size + groupedRaw.upcoming.size
        tasksSummary.text = getString(R.string.focus_tasks_summary_fmt, totalOpen, groupedRaw.completed.size)
        tasksEmpty.visibility = if (todayList.isEmpty() && upcomingList.isEmpty() && completedList.isEmpty()) View.VISIBLE else View.GONE

        tasksTodayHeader.visibility = if (todayList.isEmpty()) View.GONE else View.VISIBLE
        tasksTodayContainer.removeAllViews()
        val taskToolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        taskToolsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.tasks_quick_add_btn)
            isAllCaps = false
            minimumHeight = dp(48)
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                it.hapticTick()
                openTaskEditorSheet()
            }
        })
        taskToolsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.tasks_views_tools_btn)
            isAllCaps = false
            minimumHeight = dp(48)
            setTextColor(colorOf(R.color.text_secondary))
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openTaskToolsSheet(this@SelfImprovementActivity, prefs, repo) {
                    refreshTasks()
                    refreshToday()
                }
            }
        })
        tasksTodayContainer.addView(taskToolsRow)
        todayList.forEach { tasksTodayContainer.addView(buildTaskRow(it)) }

        tasksUpcomingHeader.visibility = if (upcomingList.isEmpty()) View.GONE else View.VISIBLE
        tasksUpcomingContainer.removeAllViews()
        upcomingList.forEach { tasksUpcomingContainer.addView(buildTaskRow(it)) }

        tasksCompletedToggle.visibility = if (completedList.isEmpty()) View.GONE else View.VISIBLE
        updateCompletedToggleLabel(completedList.size)
        tasksCompletedContainer.visibility = if (completedExpanded && completedList.isNotEmpty()) View.VISIBLE else View.GONE
        tasksCompletedContainer.removeAllViews()
        completedList.forEach { tasksCompletedContainer.addView(buildTaskRow(it)) }
    }

    private fun updateCompletedToggleLabel(count: Int) {
        tasksCompletedToggle.text = getString(
            if (completedExpanded) R.string.tasks_hide_completed_fmt else R.string.tasks_show_completed_fmt,
            count
        )
    }

    private fun buildTaskRow(task: Task): View {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_tonal_card)
            setPadding(dp(12), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val check = CheckBox(this).apply {
            isChecked = task.done
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setOnClickListener {
                hapticConfirm()
                val newDone = isChecked
                repo.setTaskDone(task.id, newDone)
                refreshTasks()
                refreshToday()
                if (newDone) {
                    showUndoSnackbar(R.string.task_completed_toast) {
                        repo.setTaskDone(task.id, false)
                        refreshTasks()
                        refreshToday()
                    }
                }
            }
        }
        row.addView(check)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
            }
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openTaskDetailSheet(this@SelfImprovementActivity, prefs, repo, task) {
                    refreshTasks()
                    refreshToday()
                    refreshGoals()
                }
            }
        }
        textCol.addView(TextView(this).apply {
            text = task.title
            textSize = 15f
            setTextColor(colorOf(if (task.done) R.color.text_secondary else R.color.text_primary))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            if (task.done) {
                paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            }
        })
        val allTasks = repo.tasks()
        val blockers = GrowthEngines.getUnresolvedBlockers(task, allTasks)
        val children = GrowthEngines.getChildTasks(allTasks, task.id).sortedBy { it.sortOrder }
        val subProg = GrowthEngines.getSubtaskProgress(allTasks, task.id)
        val metaParts = mutableListOf(GrowthSheets.formatEnumLabel(task.priority), task.category)
        if (task.dueDate.isNotBlank()) metaParts.add(task.dueDate)
        if (task.dueTime.isNotBlank()) metaParts.add(task.dueTime)
        if (task.recurrence != TaskRecurrence.NONE) metaParts.add(GrowthSheets.formatEnumLabel(task.recurrence))
        if (task.focusedMinutes > 0) metaParts.add(getString(R.string.focus_minutes_short_fmt, task.focusedMinutes))
        if (blockers.isNotEmpty()) metaParts.add(getString(R.string.task_blocked_fmt, blockers.size))
        textCol.addView(TextView(this).apply {
            text = metaParts.joinToString(", ")
            textSize = 11.5f
            setTextColor(
                colorOf(
                    when {
                        task.done -> R.color.text_secondary
                        blockers.isNotEmpty() -> R.color.warning
                        task.priority == TaskPriorities.HIGH -> R.color.danger
                        else -> R.color.text_secondary
                    }
                )
            )
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        row.addView(textCol)

        if (!task.done) {
            row.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = getString(R.string.task_focus_btn)
                isAllCaps = false
                minimumWidth = dp(48)
                setTextColor(colorOf(R.color.accent))
                setOnClickListener {
                    it.hapticTick()
                    openFocusLauncherSheet(preselectedTask = task)
                }
            })
        }
        row.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = "×"
            contentDescription = getString(R.string.task_delete_btn)
            textSize = 18f
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setTextColor(colorOf(R.color.text_secondary))
            setOnClickListener {
                deleteTaskSafely(task)
            }
        })
        wrapper.addView(row)

        // Expandable inline subtasks directly on task card
        if (children.isNotEmpty()) {
            val isExpanded = expandedTaskIds.contains(task.id)
            wrapper.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = (if (isExpanded) "▾ " else "▸ ") + getString(R.string.task_subtasks_fmt, subProg.done, subProg.total)
                isAllCaps = false
                minimumHeight = dp(38)
                setTextColor(colorOf(R.color.accent))
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener {
                    it.hapticTick()
                    if (expandedTaskIds.contains(task.id)) expandedTaskIds.remove(task.id)
                    else expandedTaskIds.add(task.id)
                    refreshTasks()
                }
            })
            if (isExpanded) {
                val subBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), 0, 0, dp(4))
                }
                children.forEach { child ->
                    subBox.addView(CheckBox(this).apply {
                        text = child.title
                        isChecked = child.done
                        textSize = 13.5f
                        minimumHeight = dp(40)
                        setTextColor(colorOf(if (child.done) R.color.text_secondary else R.color.text_primary))
                        if (child.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                        setOnClickListener {
                            hapticConfirm()
                            repo.setTaskDone(child.id, isChecked)
                            refreshTasks()
                            refreshToday()
                        }
                    })
                }
                val quickSub = EditText(this).apply {
                    hint = getString(R.string.subtask_add_hint)
                    setBackgroundResource(R.drawable.bg_input_rounded)
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                    textSize = 12.5f
                    setSingleLine(true)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(40)
                    ).apply { topMargin = dp(4) }
                }
                quickSub.setOnEditorActionListener { _, actionId, event ->
                    val done = actionId == EditorInfo.IME_ACTION_DONE ||
                        (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                    if (done) {
                        val t = quickSub.text?.toString()?.trim().orEmpty()
                        if (t.isNotEmpty()) {
                            repo.saveTask(
                                Task(
                                    id = UUID.randomUUID().toString(),
                                    title = t,
                                    priority = TaskPriorities.MEDIUM,
                                    dueTime = "",
                                    done = false,
                                    parentTaskId = task.id,
                                    category = task.category,
                                    sortOrder = children.size
                                )
                            )
                            quickSub.hapticConfirm()
                            refreshTasks()
                            refreshToday()
                        }
                        true
                    } else false
                }
                subBox.addView(quickSub)
                wrapper.addView(subBox)
            }
        }

        attachSwipeActions(
            wrapper,
            onSwipeComplete = {
                wrapper.hapticConfirm()
                val nextDone = !task.done
                repo.setTaskDone(task.id, nextDone)
                refreshTasks()
                refreshToday()
                if (nextDone) {
                    showUndoSnackbar(R.string.task_completed_toast) {
                        repo.setTaskDone(task.id, false)
                        refreshTasks()
                        refreshToday()
                    }
                }
            },
            onSwipeDelete = {
                wrapper.hapticTick()
                deleteTaskSafely(task)
            }
        )
        return wrapper
    }

    // ------------------------------------------------------------------ GOALS
    private fun wireGoals() {
        findViewById<View>(R.id.goalOpenSheetBtn).setOnClickListener {
            it.hapticLightTap()
            openGoalEditorSheet()
        }
        wireSearchBar(goalsSearchInput, goalsSearchClearBtn) { refreshGoals() }
    }

    private fun openGoalEditorSheet() {
        val sheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_goal_editor, null)
        sheet.setContentView(view)

        val titleInput = view.findViewById<EditText>(R.id.geTitleInput)
        val catSpinner = view.findViewById<Spinner>(R.id.geCategorySpinner)
        val dateBtn = view.findViewById<MaterialButton>(R.id.geTargetDateBtn)
        val whyInput = view.findViewById<EditText>(R.id.geWhyInput)
        val msInput = view.findViewById<EditText>(R.id.geMilestonesInput)

        catSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, GoalCategories.ALL)
        var targetDate = ""
        dateBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(
                this,
                { _, y, m, d ->
                    targetDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                    dateBtn.text = targetDate
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        view.findViewById<View>(R.id.geSaveBtn).setOnClickListener {
            val title = titleInput.text?.toString()?.trim().orEmpty()
            if (title.isEmpty()) {
                toast(getString(R.string.goal_title_required))
                return@setOnClickListener
            }
            val cat = GoalCategories.ALL.getOrElse(catSpinner.selectedItemPosition) { GoalCategories.RECOVERY }
            val ms = msInput.text?.toString().orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
            repo.addGoal(title, cat, targetDate, whyInput.text?.toString().orEmpty(), ms)
            it.hapticConfirm()
            sheet.dismiss()
            refreshGoals()
        }
        SheetWindowHelper.configure(
            dialog = sheet,
            prefs = prefs,
            scrollBody = view
        )
        sheet.show()
    }

    private fun refreshGoals() {
        val query = goalsSearchInput.text?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val allGoals = repo.goals()
        val goals = allGoals.filter { g ->
            if (query.isEmpty()) true
            else g.title.lowercase(Locale.ROOT).contains(query) ||
                g.category.lowercase(Locale.ROOT).contains(query) ||
                g.why.lowercase(Locale.ROOT).contains(query) ||
                g.milestones.any { it.title.lowercase(Locale.ROOT).contains(query) }
        }
        goalsSummary.text = getString(R.string.goals_summary_fmt, allGoals.size, repo.goalProgress())
        goalsEmpty.visibility = if (goals.isEmpty()) View.VISIBLE else View.GONE
        goalsContainer.removeAllViews()
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        toolsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.growth_blueprints_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openGoalBlueprintsSheet(this@SelfImprovementActivity, prefs, repo) {
                    refreshGoals()
                }
            }
        })
        toolsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.growth_export_json_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.text_secondary))
            setOnClickListener {
                it.hapticTick()
                val json = GrowthEngines.exportGoalsToJson(repo.goals())
                startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_TEXT, json)
                        },
                        getString(R.string.growth_export_json_btn)
                    )
                )
            }
        })
        goalsContainer.addView(toolsRow)
        goals.forEach { goalsContainer.addView(buildGoalCard(it)) }
    }

    private fun buildGoalCard(goal: Goal): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_tonal_card)
            setPadding(dp(18), dp(18), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }

        val todayIso = repo.todayIso()
        val composite = GrowthEngines.getGoalCompositeProgress(
            goal,
            repo.goals(),
            repo.habits(),
            repo.tasks(),
            repo.focusSessions(),
            todayIso,
            repo.habitSettings()
        )
        val pacing = GrowthEngines.computeGoalPacing(goal, composite.percent, todayIso)
        val isNorthStar = repo.northStarGoalIds().contains(goal.id)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val ringHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        }
        ringHolder.addView(FocusTimerRingView(this).apply {
            setStrokeDp(6)
            setRingColors(colorOf(R.color.surface_alt), colorOf(R.color.accent))
            setProgress(composite.percent / 100f)
        })
        ringHolder.addView(TextView(this).apply {
            text = "${composite.percent}%"
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(colorOf(R.color.text_primary))
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        })
        top.addView(ringHolder)

        val metaCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        }
        val starPrefix = if (isNorthStar) "★ " else ""
        metaCol.addView(TextView(this).apply {
            text = "$starPrefix${goal.title}"
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(colorOf(R.color.text_primary))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        val daysLeft = FocusAnalytics.daysUntilTarget(goal.targetDate, todayIso)
        val sub = if (daysLeft != null) {
            if (daysLeft >= 0) getString(R.string.goal_countdown_fmt, goal.category, daysLeft)
            else getString(R.string.goal_overdue_fmt, goal.category, -daysLeft)
        } else goal.category
        metaCol.addView(TextView(this).apply {
            text = "$sub, ${GrowthSheets.formatEnumLabel(goal.horizon)}, $pacing"
            textSize = 12.5f
            setTextColor(colorOf(R.color.accent))
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        })
        top.addView(metaCol)
        card.addView(top)

        if (goal.why.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = goal.why
                textSize = 13f
                setTextColor(colorOf(R.color.text_secondary))
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            })
        }

        goal.milestones.forEach { ms ->
            val msCheck = CheckBox(this).apply {
                text = ms.title
                isChecked = ms.done
                textSize = 14f
                setTextColor(colorOf(if (ms.done) R.color.text_secondary else R.color.text_primary))
                minimumHeight = dp(42)
                if (ms.done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                setOnClickListener {
                    hapticConfirm()
                    repo.toggleMilestone(goal.id, ms.id)
                    refreshGoals()
                }
            }
            card.addView(msCheck)
        }

        val addMsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val msInput = EditText(this).apply {
            hint = getString(R.string.goal_inline_ms_hint)
            setBackgroundResource(R.drawable.bg_input_rounded)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            textSize = 13f
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
        }
        addMsRow.addView(msInput)
        addMsRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.goal_add_ms_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                val txt = msInput.text?.toString()?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    repo.addMilestone(goal.id, txt)
                    refreshGoals()
                }
            }
        })
        card.addView(addMsRow)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        footer.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.goal_open_in_notes)
            isAllCaps = false
            setTextColor(colorOf(R.color.text_primary))
            setOnClickListener {
                val body = buildString {
                    if (goal.why.isNotBlank()) {
                        append("<h2>").append(RichNoteHtml.escapeHtml(getString(R.string.goal_why_heading))).append("</h2>")
                        append("<p>").append(RichNoteHtml.escapeHtml(goal.why)).append("</p>")
                    }
                    if (goal.milestones.isNotEmpty()) {
                        append("<h2>").append(RichNoteHtml.escapeHtml(getString(R.string.goal_milestones_heading))).append("</h2>")
                        goal.milestones.forEach { ms ->
                            val checkedAttr = if (ms.done) " checked" else ""
                            append("<p><input type=\"checkbox\"$checkedAttr> <span>")
                                .append(RichNoteHtml.escapeHtml(ms.title))
                                .append("</span></p>")
                        }
                    }
                }
                startActivity(
                    NoteEditorActivity.createIntent(
                        this@SelfImprovementActivity,
                        notebook = Notebooks.GOALS,
                        title = goal.title,
                        body = body,
                        tags = "goals"
                    )
                )
            }
        })
        footer.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.growth_more_btn)
            isAllCaps = false
            setTextColor(colorOf(R.color.accent))
            setOnClickListener {
                it.hapticTick()
                GrowthSheets.openGoalDetailSheet(this@SelfImprovementActivity, prefs, repo, goal) {
                    refreshGoals()
                }
            }
        })
        footer.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        footer.addView(MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.btn_delete)
            isAllCaps = false
            minimumHeight = dp(48)
            setTextColor(colorOf(R.color.danger))
            setOnClickListener {
                val doDelete = {
                    repo.removeGoal(goal.id)
                    refreshGoals()
                    showUndoSnackbar(R.string.goal_deleted_toast) {
                        repo.restoreGoal(goal)
                        refreshGoals()
                    }
                }
                if (goal.milestones.isNotEmpty()) {
                    confirmDeleteItem(
                        goal.title,
                        getString(R.string.confirm_delete_goal_children, goal.milestones.size),
                        doDelete
                    )
                } else {
                    doDelete()
                }
            }
        })
        card.addView(footer)
        return card
    }

    // ------------------------------------------------------------------ NOTES
    private fun wireNotes() {
        findViewById<View>(R.id.noteNewBtn).setOnClickListener {
            it.hapticLightTap()
            startActivity(
                NoteEditorActivity.createIntent(
                    this,
                    notebook = Notebooks.DIARY
                )
            )
        }
        findViewById<View>(R.id.notesQuickJournalBtn).setOnClickListener {
            startActivity(
                NoteEditorActivity.createIntent(
                    this,
                    notebook = Notebooks.DIARY,
                    title = getString(R.string.note_tpl_journal_title, repo.todayIso()),
                    body = getString(R.string.note_tpl_journal_body),
                    tags = "journal"
                )
            )
        }
        findViewById<View>(R.id.notesQuickGoalsBtn).setOnClickListener {
            startActivity(
                NoteEditorActivity.createIntent(
                    this,
                    notebook = Notebooks.GOALS,
                    title = getString(R.string.note_tpl_goals_title),
                    body = getString(R.string.note_tpl_goals_body),
                    tags = "goals"
                )
            )
        }
        findViewById<View>(R.id.notesQuickReflectionBtn).setOnClickListener {
            startActivity(
                NoteEditorActivity.createIntent(
                    this,
                    notebook = Notebooks.URGE,
                    title = getString(R.string.note_tpl_reflection_title, repo.todayIso()),
                    body = getString(R.string.note_tpl_reflection_body),
                    tags = "reflection"
                )
            )
        }
        notesReminderBtn.setOnClickListener {
            val enabled = FocusReminderScheduler.isJournalReminderEnabled(this)
            if (enabled) {
                FocusReminderScheduler.setJournalReminder(this, false)
                toast(getString(R.string.journal_reminder_disabled_toast))
                updateJournalReminderButton()
            } else {
                TimePickerDialog(
                    this,
                    { _, h, m ->
                        maybeRequestNotificationPermission()
                        FocusReminderScheduler.setJournalReminder(this, true, h, m)
                        toast(getString(R.string.journal_reminder_enabled_fmt, h, m))
                        updateJournalReminderButton()
                    },
                    FocusReminderScheduler.journalReminderHour(this),
                    FocusReminderScheduler.journalReminderMinute(this),
                    false
                ).show()
            }
        }
        wireSearchBar(notesSearchInput, notesSearchClearBtn) { renderNotesList() }

        updateJournalReminderButton()
    }

    private fun updateJournalReminderButton() {
        val enabled = FocusReminderScheduler.isJournalReminderEnabled(this)
        notesReminderBtn.text = if (enabled) {
            getString(
                R.string.journal_reminder_on_fmt,
                FocusReminderScheduler.journalReminderHour(this),
                FocusReminderScheduler.journalReminderMinute(this)
            )
        } else {
            getString(R.string.journal_reminder_off)
        }
    }

    private fun refreshNotes() {
        updateJournalReminderButton()
        val allNotes = repo.notes()
        val allTags = NoteHelpers.collectAllTags(allNotes)
        if (allTags.isEmpty()) {
            notesTagScroll.visibility = View.GONE
            selectedTagFilter = ""
        } else {
            notesTagScroll.visibility = View.VISIBLE
            ignoreTagCallback = true
            notesTagGroup.removeAllViews()
            allTags.forEach { t ->
                val chip = Chip(this).apply {
                    id = View.generateViewId()
                    isCheckable = true
                    text = "#$t"
                    tag = t
                    isChecked = t == selectedTagFilter
                    minHeight = dp(38)
                }
                notesTagGroup.addView(chip)
            }
            ignoreTagCallback = false
            notesTagGroup.setOnCheckedStateChangeListener { group, checkedIds ->
                if (ignoreTagCallback) return@setOnCheckedStateChangeListener
                val chip = checkedIds.firstOrNull()?.let { group.findViewById<Chip>(it) }
                selectedTagFilter = (chip?.tag as? String).orEmpty()
                renderNotesList()
            }
        }
        renderNotesList()
    }

    private fun renderNotesList() {
        val query = notesSearchInput.text?.toString().orEmpty()
        val filtered = repo.notes("", query, selectedTagFilter)
        notesSummary.text = getString(R.string.notes_summary_fmt, filtered.size)
        notesEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        notesContainer.removeAllViews()
        filtered.forEach { note -> notesContainer.addView(buildNoteCard(note)) }
    }

    private fun buildNoteCard(note: Note): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_tonal_card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            setOnClickListener {
                startActivity(NoteEditorActivity.createIntent(this@SelfImprovementActivity, noteId = note.id))
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = note.title
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(colorOf(R.color.text_primary))
            maxLines = 1
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (note.pinned) {
            header.addView(TextView(this).apply {
                text = getString(R.string.note_pinned_badge)
                textSize = 11f
                setTextColor(colorOf(R.color.accent))
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
        }
        card.addView(header)

        val snippet = RichNoteHtml.extractSnippet(note.body, maxLen = 180)
        if (snippet.isNotEmpty()) {
            card.addView(TextView(this).apply {
                text = snippet
                textSize = 13.5f
                maxLines = 3
                setTextColor(colorOf(R.color.text_secondary))
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }

        if (note.tags.isNotEmpty()) {
            card.addView(TextView(this).apply {
                text = note.tags.joinToString(" ") { "#$it" }
                textSize = 11.5f
                setTextColor(colorOf(R.color.accent))
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            })
        }
        return card
    }

    private fun refreshAll() {
        refreshToday()
        refreshHabits()
        refreshTasks()
        refreshGoals()
        refreshNotes()
    }

    private fun dayShortLabel(epochDay: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = epochDay * 86_400_000L
        }
        return cal.get(Calendar.DAY_OF_MONTH).toString()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "initial_tab"
        const val TAB_TODAY = 0
        const val TAB_HABITS = 1
        const val TAB_TASKS = 2
        const val TAB_GOALS = 3
        const val TAB_NOTES = 4
    }
}
