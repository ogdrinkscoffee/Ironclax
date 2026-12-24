import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowUpRight,
  Award,
  BookOpen,
  Calendar,
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Flame,
  Maximize2,
  Minimize2,
  Pause,
  Play,
  Plus,
  RotateCcw,
  Shield,
  Smartphone,
  Target,
  Timer,
  Trash2,
  X,
} from 'lucide-react';
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { AnimatePresence, motion } from 'motion/react';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import {
  EASE_SETTLE,
  SPRING_MODAL,
  SPRING_SNAPPY,
  SvgProgressRing,
} from './MotionPrimitives';
import { AnimatedCountUp } from './AnimatedCountUp';
import {
  GoalItem,
  HabitItem,
  NoteNotebook,
  RECOVERY_MILESTONES,
  RichNote,
  SelfImprovementState,
  TaskPriority,
  buildLast30DaysProgress,
  buildLast7DaysFocusAndBlockedTrend,
  computeUnlockedMilestones,
  formatCountdown,
  formatIsoDate,
  getDailyHabitProgress,
  getGoalProgressPercent,
  getHabitStreak,
  getRecentDates,
  getTodayFocusSummary,
  groupTasksBySchedule,
} from '../utils/selfImprovementEngine';
import { useI18n } from '../i18n/LocaleProvider';
import {
  escapeHtml,
  goalFormSchema,
  habitFormSchema,
  milestoneFormSchema,
  taskFormSchema,
} from '../utils/validation';
import { DEFAULT_PAGE_SIZE, paginateItems } from '../utils/pagination';
import { LocalDeviceSnapshot } from '../utils/pinHash';
import { KioskState, createInitialKioskState } from '../utils/kioskEngine';
import { build7DayUsageAnalytics } from '../utils/usageAnalytics';
import { DailyUsageAnalyticsChart } from './DailyUsageAnalyticsChart';

interface SelfImprovementWorkspaceProps {
  state: SelfImprovementState;
  isDark?: boolean;
  blockedAttemptsToday?: number;
  localKioskState?: KioskState;
  remoteDevice?: LocalDeviceSnapshot | null;
  devicesLoading?: boolean;
  onOpenDeviceStatus?: () => void;
  onOpenPolicySimulator?: () => void;
  onOpenNoteInTab?: (noteId: string) => void;
  onLogCleanDay: () => void;
  onResetCleanStreak: () => void;
  onRecordSlipAndReflect?: (trigger: string, reflection: string) => void;
  onLogUrgeVictory: () => void;
  onUpdateWhyIStarted: (text: string) => void;
  onRecordFocusSession: (minutes: number, label: string) => void;
  onAddHabit: (title: string, category: HabitItem['category']) => void;
  onToggleHabitDate: (habitId: string, dateStr: string) => void;
  onDeleteHabit: (habitId: string) => void;
  onAddTask: (
    title: string,
    priority: TaskPriority,
    category: string,
    dueTime: string,
    dueDate?: string
  ) => void;
  onToggleTask: (taskId: string) => void;
  onDeleteTask: (taskId: string) => void;
  onAddGoal: (
    title: string,
    category: GoalItem['category'],
    targetDate: string,
    whyItMatters: string,
    milestones: string[]
  ) => void;
  onToggleGoalMilestone: (goalId: string, milestoneId: string) => void;
  onAddGoalMilestone: (goalId: string, title: string) => void;
  onDeleteGoal: (goalId: string) => void;
  onCreateNote: (
    notebook: NoteNotebook,
    title?: string,
    htmlContent?: string,
    tags?: string[]
  ) => string;
  onUpdateNote: (
    noteId: string,
    patch: Partial<
      Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned' | 'tags'>
    >
  ) => void;
  onDeleteNote: (noteId: string) => void;
}

type GrowthSubTab = 'overview' | 'habits' | 'tasks' | 'goals';

const FOCUS_PRESETS = [15, 25, 45, 60] as const;

export const SelfImprovementWorkspace: React.FC<SelfImprovementWorkspaceProps> = ({
  state,
  isDark = false,
  blockedAttemptsToday = 0,
  localKioskState,
  remoteDevice = null,
  devicesLoading = false,
  onOpenDeviceStatus,
  onOpenPolicySimulator,
  onOpenNoteInTab,
  onLogCleanDay,
  onResetCleanStreak,
  onRecordSlipAndReflect,
  onLogUrgeVictory,
  onUpdateWhyIStarted,
  onRecordFocusSession,
  onAddHabit,
  onToggleHabitDate,
  onDeleteHabit,
  onAddTask,
  onToggleTask,
  onDeleteTask,
  onAddGoal,
  onToggleGoalMilestone,
  onAddGoalMilestone,
  onDeleteGoal,
  onCreateNote,
}) => {
  const { tr, pluralDays, locale } = useI18n();
  const [subTab, setSubTab] = useState<GrowthSubTab>('overview');

  // Urge grounding & slip modal
  const [showUrgePause, setShowUrgePause] = useState(false);
  const [pauseSeconds, setPauseSeconds] = useState(60);
  const [slipModalOpen, setSlipModalOpen] = useState(false);
  const [slipTrigger, setSlipTrigger] = useState('');
  const [slipReflection, setSlipReflection] = useState('');
  const slipDialogRef = useRef<HTMLDivElement | null>(null);

  // Focus Mode Timer
  const [focusDurationMins, setFocusDurationMins] = useState(25);
  const [focusSecondsLeft, setFocusSecondsLeft] = useState(25 * 60);
  const [focusRunning, setFocusRunning] = useState(false);
  const [focusAmbientOpen, setFocusAmbientOpen] = useState(false);
  const [focusIntentionDirty, setFocusIntentionDirty] = useState(false);
  const [focusIntention, setFocusIntention] = useState(() =>
    tr('Deep work block (Zero distractions)')
  );
  const [focusFeedback, setFocusFeedback] = useState<string | null>(null);
  const focusDialogRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!focusIntentionDirty) {
      setFocusIntention(tr('Deep work block (Zero distractions)'));
    }
  }, [locale, focusIntentionDirty, tr]);

  // Habit form & heatmap tooltip
  const [newHabitTitle, setNewHabitTitle] = useState('');
  const [newHabitCat, setNewHabitCat] = useState<HabitItem['category']>('Recovery');
  const [habitFormError, setHabitFormError] = useState<string | null>(null);
  const [habitsPage, setHabitsPage] = useState(1);
  const [hoveredCell, setHoveredCell] = useState<{
    habitTitle: string;
    date: string;
    done: boolean;
  } | null>(null);

  // Task form & grouped lists
  const today = formatIsoDate();
  const [newTaskTitle, setNewTaskTitle] = useState('');
  const [newTaskPriority, setNewTaskPriority] = useState<TaskPriority>('High');
  const [newTaskCategory, setNewTaskCategory] = useState('Focus');
  const [newTaskDueDate, setNewTaskDueDate] = useState(today);
  const [newTaskTime, setNewTaskTime] = useState('09:00');
  const [taskFormError, setTaskFormError] = useState<string | null>(null);
  const [showCompletedTasks, setShowCompletedTasks] = useState(false);

  // Goal form
  const [showGoalForm, setShowGoalForm] = useState(false);
  const [newGoalTitle, setNewGoalTitle] = useState('');
  const [newGoalCat, setNewGoalCat] = useState<GoalItem['category']>('Recovery');
  const [newGoalTarget, setNewGoalTarget] = useState(() =>
    formatIsoDate(new Date(Date.now() + 30 * 86_400_000))
  );
  const [newGoalWhy, setNewGoalWhy] = useState('');
  const [newGoalMilestones, setNewGoalMilestones] = useState('');
  const [goalFormError, setGoalFormError] = useState<string | null>(null);
  const [milestoneInputs, setMilestoneInputs] = useState<Record<string, string>>({});
  const [milestoneErrors, setMilestoneErrors] = useState<Record<string, string | null>>({});

  const submitCooldownRef = useRef<Record<string, number>>({});

  useDialogFocusTrap(focusAmbientOpen, focusDialogRef, () => setFocusAmbientOpen(false));
  useDialogFocusTrap(slipModalOpen, slipDialogRef, () => setSlipModalOpen(false));

  const canRunSubmit = (key: string, cooldownMs = 350): boolean => {
    const now = Date.now();
    const last = submitCooldownRef.current[key] ?? 0;
    if (now - last < cooldownMs) return false;
    submitCooldownRef.current[key] = now;
    return true;
  };

  useEffect(() => {
    if (!showUrgePause) return;
    const timer = window.setInterval(() => {
      setPauseSeconds((s) => (s <= 1 ? 0 : s - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [showUrgePause]);

  useEffect(() => {
    if (!focusRunning) return;
    const timer = window.setInterval(() => {
      setFocusSecondsLeft((prev) => {
        if (prev <= 1) {
          setFocusRunning(false);
          onRecordFocusSession(focusDurationMins, focusIntention);
          setFocusFeedback(tr('Completed {m}m focus session.', { m: focusDurationMins }));
          return focusDurationMins * 60;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(timer);
  }, [focusRunning, focusDurationMins, focusIntention, onRecordFocusSession, tr]);

  const recent30Dates = useMemo(() => getRecentDates(30), []);
  const dailyProgress = getDailyHabitProgress(state.habits, today);
  const checkedInToday = state.lastCleanCheckInDate === today;
  const groupedTasks = useMemo(() => groupTasksBySchedule(state.tasks, today), [state.tasks, today]);
  const habitsPagination = useMemo(
    () => paginateItems(state.habits, habitsPage, DEFAULT_PAGE_SIZE),
    [state.habits, habitsPage]
  );
  const todayFocus = getTodayFocusSummary(state, today);
  const focusTotalSeconds = Math.max(60, focusDurationMins * 60);
  const focusProgressPct = Math.min(
    100,
    Math.max(0, Math.round(((focusTotalSeconds - focusSecondsLeft) / focusTotalSeconds) * 100))
  );
  const progress30Days = useMemo(() => buildLast30DaysProgress(state), [state]);
  const effectiveBlockedToday = remoteDevice?.blockedAttemptsToday ?? blockedAttemptsToday;
  const effectiveDeviceOwner = remoteDevice?.isDeviceOwner ?? localKioskState?.isDeviceOwner ?? false;
  const effectiveMode = remoteDevice?.kioskMode ?? localKioskState?.kioskMode ?? 'multi_app';
  const effectiveDeviceLabel =
    remoteDevice?.deviceLabel || localKioskState?.kioskTitle || tr('Local device simulator');

  const usageSummary = useMemo(
    () =>
      build7DayUsageAnalytics({
        remoteDevice,
        localKioskState: localKioskState ?? {
          ...createInitialKioskState(),
          blockedAttemptsToday: effectiveBlockedToday,
        },
        locale,
      }),
    [remoteDevice, localKioskState, effectiveBlockedToday, locale]
  );

  const weeklyTrend = useMemo(
    () => buildLast7DaysFocusAndBlockedTrend(state, effectiveBlockedToday),
    [state, effectiveBlockedToday]
  );
  const weeklyFocusMinutes = useMemo(
    () => weeklyTrend.reduce((acc, p) => acc + p.focusMinutes, 0),
    [weeklyTrend]
  );
  const average30DayHabitRate = useMemo(() => {
    if (progress30Days.length === 0) return 0;
    const sum = progress30Days.reduce((acc, p) => acc + p.habitCompletionRate, 0);
    return Math.round(sum / progress30Days.length);
  }, [progress30Days]);
  const unlockedMilestoneSet = useMemo(() => {
    const computed = computeUnlockedMilestones(
      Math.max(state.longestCleanStreakDays, state.cleanStreakDays)
    );
    return new Set([...(state.unlockedMilestones ?? []), ...computed]);
  }, [state.longestCleanStreakDays, state.cleanStreakDays, state.unlockedMilestones]);
  const recentSlipLogs = state.slipLogs ?? [];

  const handleSelectFocusPreset = (mins: number) => {
    setFocusRunning(false);
    setFocusDurationMins(mins);
    setFocusSecondsLeft(mins * 60);
    setFocusFeedback(null);
  };

  const handleCompleteFocusEarly = () => {
    if (!canRunSubmit('completeFocus', 500)) return;
    const elapsedSeconds = Math.max(60, focusTotalSeconds - focusSecondsLeft);
    const loggedMinutes = Math.max(1, Math.round(elapsedSeconds / 60));
    setFocusRunning(false);
    setFocusSecondsLeft(focusDurationMins * 60);
    onRecordFocusSession(loggedMinutes, focusIntention);
    setFocusFeedback(tr('Logged {m}m focus block.', { m: loggedMinutes }));
  };

  const handleOpenGoalInNotes = (goal: GoalItem) => {
    const html =
      `<h2>${escapeHtml(goal.title)}</h2>` +
      `<p><strong>${tr('Why It Matters')}:</strong> ${escapeHtml(goal.whyItMatters || tr('Personal growth and discipline.'))}</p>` +
      `<p><strong>${tr('Target Date')}:</strong> ${escapeHtml(goal.targetDate)}</p>` +
      `<table><thead><tr><th>${tr('Milestone')}</th><th>${tr('Status')}</th></tr></thead><tbody>` +
      goal.milestones
        .map(
          (m) =>
            `<tr><td>${escapeHtml(m.title)}</td><td>${m.done ? tr('Completed') : tr('In Progress')}</td></tr>`
        )
        .join('') +
      `</tbody></table>`;
    const createdId = onCreateNote(
      'Goals & Vision',
      `${tr('Goal Plan')}: ${goal.title}`,
      html,
      ['goals', goal.category.toLowerCase().replace(/\s+/g, '-')]
    );
    onOpenNoteInTab?.(createdId);
  };

  const handleAddHabitSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canRunSubmit('addHabit')) return;
    const parsed = habitFormSchema.safeParse({
      title: newHabitTitle,
      category: newHabitCat,
    });
    if (!parsed.success) {
      setHabitFormError(tr(parsed.error.issues[0]?.message ?? 'Enter a habit title.'));
      return;
    }
    setHabitFormError(null);
    onAddHabit(parsed.data.title, parsed.data.category);
    setNewHabitTitle('');
  };

  const handleAddTaskSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canRunSubmit('addTask')) return;
    const parsed = taskFormSchema.safeParse({
      title: newTaskTitle,
      priority: newTaskPriority,
      dueTime: newTaskTime,
    });
    if (!parsed.success) {
      setTaskFormError(tr(parsed.error.issues[0]?.message ?? 'Enter a task title.'));
      return;
    }
    setTaskFormError(null);
    onAddTask(
      parsed.data.title,
      parsed.data.priority,
      newTaskCategory.trim() || 'Focus',
      parsed.data.dueTime,
      newTaskDueDate
    );
    setNewTaskTitle('');
  };

  const handleAddGoalSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canRunSubmit('addGoal')) return;
    const parsed = goalFormSchema.safeParse({
      title: newGoalTitle,
      category: newGoalCat,
      targetDate: newGoalTarget,
      whyItMatters: newGoalWhy,
    });
    if (!parsed.success) {
      setGoalFormError(tr(parsed.error.issues[0]?.message ?? 'Enter a goal title.'));
      return;
    }
    setGoalFormError(null);
    const milestones = newGoalMilestones
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    onAddGoal(
      parsed.data.title,
      parsed.data.category,
      parsed.data.targetDate,
      parsed.data.whyItMatters,
      milestones
    );
    setNewGoalTitle('');
    setNewGoalWhy('');
    setNewGoalMilestones('');
    setShowGoalForm(false);
  };

  const handleAddMilestoneInline = (goalId: string) => {
    if (!canRunSubmit(`ms-${goalId}`)) return;
    const raw = milestoneInputs[goalId] ?? '';
    const parsed = milestoneFormSchema.safeParse({ title: raw });
    if (!parsed.success) {
      setMilestoneErrors((prev) => ({
        ...prev,
        [goalId]: tr(parsed.error.issues[0]?.message ?? 'Enter a milestone.'),
      }));
      return;
    }
    setMilestoneErrors((prev) => ({ ...prev, [goalId]: null }));
    onAddGoalMilestone(goalId, parsed.data.title);
    setMilestoneInputs((prev) => ({ ...prev, [goalId]: '' }));
  };

  const axisColor = isDark ? '#94a3b8' : '#64748b';
  const gridColor = isDark ? 'rgba(255,255,255,0.06)' : 'rgba(15,23,42,0.06)';
  const tooltipStyle = {
    backgroundColor: isDark ? '#0f172a' : '#ffffff',
    border: 'none',
    borderRadius: '14px',
    boxShadow: isDark
      ? '0 16px 32px -8px rgba(0,0,0,0.7)'
      : '0 12px 28px -8px rgba(15,23,42,0.16)',
    color: isDark ? '#f1f5f9' : '#0f172a',
    fontSize: '13px',
  } as const;

  const modeLabel =
    effectiveMode === 'single_app'
      ? tr('Single-app lock')
      : effectiveMode === 'kiosk_browser'
      ? tr('Browser kiosk')
      : tr('Multi-app kiosk');

  const priorityTone = (p: TaskPriority) =>
    p === 'High'
      ? 'text-red-700 dark:text-red-400'
      : p === 'Medium'
      ? 'text-amber-700 dark:text-amber-400'
      : 'text-slate-600 dark:text-slate-400';

  const renderTaskRow = (task: SelfImprovementState['tasks'][number]) => (
    <div
      key={task.id}
      className="group flex items-center gap-3.5 rounded-2xl bg-slate-50/80 px-4 py-3.5 transition-colors hover:bg-slate-100/90 dark:bg-white/[0.03] dark:hover:bg-white/[0.06]"
    >
      <button
        type="button"
        aria-label={task.completed ? tr('Mark task active') : tr('Complete task')}
        aria-pressed={task.completed}
        onClick={() => onToggleTask(task.id)}
        className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full transition-colors ${
          task.completed
            ? 'bg-emerald-600 text-white'
            : 'bg-white text-transparent shadow-xs hover:text-sky-500 dark:bg-white/10 dark:hover:text-sky-300'
        }`}
      >
        <Check className="h-4 w-4" aria-hidden="true" />
      </button>
      <div className="min-w-0 flex-1">
        <div
          className={`text-[15px] font-medium ${
            task.completed
              ? 'text-slate-400 line-through dark:text-slate-500'
              : 'text-slate-900 dark:text-slate-100'
          }`}
        >
          {task.title}
        </div>
        <div className="mt-0.5 flex flex-wrap items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
          <span className={`font-semibold ${priorityTone(task.priority)}`}>{tr(task.priority)}</span>
          <span aria-hidden="true">/</span>
          <span>{tr(task.category)}</span>
          {task.dueDate && (
            <>
              <span aria-hidden="true">/</span>
              <span dir="ltr" className="font-mono tabular-nums">
                {task.dueDate}
              </span>
            </>
          )}
          {task.dueTime && (
            <>
              <span aria-hidden="true">/</span>
              <span dir="ltr" className="font-mono tabular-nums">
                {task.dueTime}
              </span>
            </>
          )}
        </div>
      </div>
      <button
        type="button"
        aria-label={tr('Delete {title}', { title: task.title })}
        onClick={() => onDeleteTask(task.id)}
        className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-slate-400 transition-colors hover:bg-red-50 hover:text-red-600 dark:text-slate-500 dark:hover:bg-red-950/50 dark:hover:text-red-400"
      >
        <Trash2 className="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  );

  return (
    <div className="space-y-6">
      {/* Compact Device Status Summary Strip */}
      <div className="surface flex flex-wrap items-center justify-between gap-4 px-5 py-3.5 sm:px-6">
        <div className="flex min-w-0 flex-wrap items-center gap-x-4 gap-y-1 text-sm">
          <div className="inline-flex items-center gap-2 font-semibold text-slate-900 dark:text-white">
            <Smartphone className="h-4 w-4 shrink-0 text-sky-600 dark:text-sky-400" aria-hidden="true" />
            <span className="truncate">{effectiveDeviceLabel}</span>
          </div>
          <span className="text-slate-300 dark:text-white/15" aria-hidden="true">
            /
          </span>
          <span
            className={`text-xs font-semibold ${
              effectiveDeviceOwner
                ? 'text-emerald-700 dark:text-emerald-400'
                : 'text-amber-700 dark:text-amber-400'
            }`}
          >
            {effectiveDeviceOwner ? tr('Protected') : tr('Unlocked')}
          </span>
          <span className="text-xs text-slate-500 dark:text-slate-400">{modeLabel}</span>
          <span className="text-xs font-mono text-slate-600 tabular-nums dark:text-slate-300">
            {tr('{n} blocked today', { n: effectiveBlockedToday })}
          </span>
        </div>
        {onOpenDeviceStatus && (
          <button
            type="button"
            onClick={onOpenDeviceStatus}
            className="inline-flex items-center gap-1 whitespace-nowrap rounded-xl px-3 py-1.5 text-xs font-semibold text-sky-700 transition-colors hover:bg-sky-50 dark:text-sky-300 dark:hover:bg-sky-500/10"
          >
            <span>{tr('Full device status')}</span>
            <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />
          </button>
        )}
      </div>

      {/* Sub-navigation + Quick Jump to Notes */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div
          role="tablist"
          aria-label={tr('Growth sections')}
          className="surface-muted inline-flex max-w-full flex-wrap items-center gap-1 p-1.5"
        >
          {(
            [
              { id: 'overview', label: 'Overview' },
              { id: 'habits', label: 'Habits' },
              { id: 'tasks', label: 'Tasks' },
              { id: 'goals', label: 'Goals' },
            ] as const
          ).map((tab) => {
            const active = subTab === tab.id;
            return (
              <motion.button
                key={tab.id}
                type="button"
                role="tab"
                aria-selected={active}
                whileTap={{ scale: 0.97 }}
                transition={{ duration: 0.12, ease: EASE_SETTLE }}
                onClick={() => setSubTab(tab.id)}
                className={`relative min-h-10 rounded-lg px-4 py-2 text-sm font-semibold transition-colors whitespace-nowrap ${
                  active
                    ? 'text-slate-900 dark:text-white'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                }`}
              >
                {active && (
                  <motion.span
                    layoutId="growth-subtab-pill"
                    transition={SPRING_SNAPPY}
                    className="absolute inset-0 rounded-lg bg-white shadow-xs dark:bg-[#1a2538]"
                    aria-hidden="true"
                  />
                )}
                <span className="relative z-10">{tr(tab.label)}</span>
              </motion.button>
            );
          })}
        </div>

        <button
          type="button"
          onClick={() => {
            const id = onCreateNote(
              'Diary',
              tr('Daily Reflection ({date})', { date: today }),
              `<p>${tr('What went well today, and what deserves focus tomorrow?')}</p>`,
              ['journal']
            );
            onOpenNoteInTab?.(id);
          }}
          className="inline-flex min-h-10 items-center gap-2 rounded-xl bg-white px-4 py-2 text-sm font-semibold text-slate-700 shadow-xs transition-colors hover:bg-sky-50 hover:text-sky-700 dark:bg-[#111926] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
        >
          <BookOpen className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
          <span>{tr('Quick note')}</span>
        </button>
      </div>

      <AnimatePresence mode="wait" initial={false}>
        <motion.div
          key={subTab}
          initial={{ opacity: 0, y: 6 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: -4 }}
          transition={{ duration: 0.18, ease: EASE_SETTLE }}
          className="space-y-6"
        >
          {/* OVERVIEW */}
          {subTab === 'overview' && (
            <>
              {/* Big Visual KPI Banner */}
              <section className="surface-elevated p-6 sm:p-8">
                <div className="grid grid-cols-1 gap-8 xl:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)] xl:items-center">
                  <div className="space-y-6">
                    <div className="flex flex-wrap items-center gap-6">
                      <SvgProgressRing
                        progress={dailyProgress.percent / 100}
                        size={96}
                        strokeWidth={8}
                        trackClassName="stroke-slate-200 dark:stroke-slate-800"
                        progressClassName="stroke-sky-600 dark:stroke-sky-400"
                      >
                        <span className="font-mono text-lg font-bold text-slate-900 tabular-nums dark:text-white">
                          {dailyProgress.percent}%
                        </span>
                      </SvgProgressRing>
                      <div className="min-w-0 space-y-1">
                        <div className="flex items-center gap-2 text-sm font-semibold text-sky-700 dark:text-sky-400">
                          <Flame className="h-4 w-4" aria-hidden="true" />
                          <span>{tr('Clean Streak')}</span>
                        </div>
                        <div className="font-display text-5xl font-bold tracking-tight text-slate-900 tabular-nums sm:text-6xl dark:text-white">
                          <AnimatedCountUp value={state.cleanStreakDays} />{' '}
                          <span className="text-2xl font-semibold text-slate-500 dark:text-slate-400">
                            {tr('days')}
                          </span>
                        </div>
                        <p className="text-sm text-slate-500 dark:text-slate-400">
                          {tr('Best: {b} days', { b: state.longestCleanStreakDays })} ·{' '}
                          {tr('{n} urges resisted', { n: state.urgeVictories })} ·{' '}
                          {tr('{c}/{t} habits today', {
                            c: dailyProgress.completed,
                            t: dailyProgress.total,
                          })}
                        </p>
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center gap-3">
                      <button
                        type="button"
                        onClick={onLogCleanDay}
                        className="btn-primary min-h-11 px-5 text-sm"
                      >
                        <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                        <span>{checkedInToday ? tr('Checked in today') : tr('Check in clean day')}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          onLogUrgeVictory();
                          setPauseSeconds(60);
                          setShowUrgePause(true);
                        }}
                        className="inline-flex min-h-11 items-center gap-2 rounded-xl bg-emerald-50 px-5 py-2.5 text-sm font-semibold text-emerald-800 transition-colors hover:bg-emerald-100 dark:bg-emerald-500/15 dark:text-emerald-300 dark:hover:bg-emerald-500/25"
                      >
                        <Shield className="h-4 w-4" aria-hidden="true" />
                        <span>{tr('I resisted an urge')}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => setSlipModalOpen(true)}
                        className="inline-flex min-h-11 items-center rounded-xl px-4 py-2.5 text-sm font-medium text-slate-500 transition-colors hover:bg-slate-100 hover:text-slate-800 dark:text-slate-400 dark:hover:bg-white/[0.06] dark:hover:text-white"
                      >
                        {tr('Log a slip & reflect')}
                      </button>
                    </div>

                    {showUrgePause && (
                      <div className="surface-muted flex flex-wrap items-center justify-between gap-4 p-4">
                        <div className="space-y-0.5">
                          <div className="text-sm font-semibold text-slate-900 dark:text-white">
                            {tr('Urge grounding pause')}
                          </div>
                          <p className="text-xs text-slate-600 dark:text-slate-400">
                            {tr('Breathe slowly for a minute. The craving wave peaks and passes.')}
                          </p>
                        </div>
                        <div className="flex items-center gap-3">
                          <span className="font-mono text-2xl font-bold text-sky-700 tabular-nums dark:text-sky-300">
                            {formatCountdown(pauseSeconds)}
                          </span>
                          <button
                            type="button"
                            onClick={() => setShowUrgePause(false)}
                            aria-label={tr('Close')}
                            className="inline-flex h-9 w-9 items-center justify-center rounded-xl text-slate-500 hover:bg-white dark:hover:bg-white/10"
                          >
                            <X className="h-4 w-4" />
                          </button>
                        </div>
                      </div>
                    )}
                  </div>

                  {/* Secondary KPI Tiles + Why I Started */}
                  <div className="space-y-4">
                    <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-2">
                      <div className="surface-muted p-4">
                        <div className="text-xs font-medium text-slate-500 dark:text-slate-400">
                          {tr('Focus today')}
                        </div>
                        <div className="mt-1 font-mono text-2xl font-bold text-slate-900 tabular-nums dark:text-white">
                          {todayFocus.minutes}m
                        </div>
                        <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                          {tr('{n} sessions', { n: todayFocus.sessions })}
                        </div>
                      </div>
                      <div className="surface-muted p-4">
                        <div className="text-xs font-medium text-slate-500 dark:text-slate-400">
                          {tr('30-day habit avg')}
                        </div>
                        <div className="mt-1 font-mono text-2xl font-bold text-slate-900 tabular-nums dark:text-white">
                          {average30DayHabitRate}%
                        </div>
                        <div className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                          {tr('{n} weekly mins', { n: weeklyFocusMinutes })}
                        </div>
                      </div>
                    </div>

                    <div className="space-y-1.5">
                      <label
                        htmlFor="why-i-started-input"
                        className="block text-sm font-semibold text-slate-800 dark:text-slate-200"
                      >
                        {tr('Why I started')}
                      </label>
                      <textarea
                        id="why-i-started-input"
                        rows={3}
                        value={state.whyIStarted}
                        onChange={(e) => onUpdateWhyIStarted(e.target.value)}
                        placeholder={tr('Write a short reminder of what matters most to you.')}
                        className="w-full resize-none rounded-2xl bg-slate-100/90 px-4 py-3 text-sm leading-relaxed text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.045] dark:text-slate-100 dark:placeholder:text-slate-500"
                      />
                    </div>
                  </div>
                </div>
              </section>

              {/* Balanced 2-Column Grid: Focus Timer & Milestones */}
              <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
                {/* Prominent Focus Timer Card */}
                <section className="surface flex flex-col justify-between gap-6 p-6 sm:p-7">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <div className="flex items-center gap-2 text-sm font-semibold text-sky-700 dark:text-sky-400">
                        <Timer className="h-4 w-4" aria-hidden="true" />
                        <span>{tr('Focus Session')}</span>
                      </div>
                      <h2 className="font-display mt-1 text-xl font-bold text-slate-900 dark:text-white">
                        {tr('Deep work timer')}
                      </h2>
                    </div>
                    <button
                      type="button"
                      onClick={() => setFocusAmbientOpen(true)}
                      className="inline-flex min-h-10 items-center gap-1.5 rounded-xl bg-slate-100 px-3.5 py-2 text-xs font-semibold text-slate-700 transition-colors hover:bg-sky-50 hover:text-sky-700 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-sky-500/15 dark:hover:text-sky-300"
                    >
                      <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{tr('Ambient mode')}</span>
                    </button>
                  </div>

                  <div className="flex flex-col items-center gap-5 py-2 sm:flex-row sm:justify-around">
                    <SvgProgressRing
                      progress={focusProgressPct / 100}
                      size={176}
                      strokeWidth={10}
                      trackClassName="stroke-slate-200 dark:stroke-slate-800"
                      progressClassName="stroke-sky-600 dark:stroke-sky-400"
                    >
                      <div className="text-center">
                        <div className="font-mono text-4xl font-bold tracking-tight text-slate-900 tabular-nums dark:text-white">
                          {formatCountdown(focusSecondsLeft)}
                        </div>
                        <div className="mt-1 text-xs font-medium text-slate-500 dark:text-slate-400">
                          {focusRunning ? tr('Focusing') : tr('Ready')}
                        </div>
                      </div>
                    </SvgProgressRing>

                    <div className="w-full max-w-xs space-y-4">
                      <div className="flex flex-wrap gap-2">
                        {FOCUS_PRESETS.map((m) => (
                          <button
                            key={m}
                            type="button"
                            onClick={() => handleSelectFocusPreset(m)}
                            className={`min-h-10 flex-1 rounded-xl px-3 text-sm font-semibold tabular-nums transition-colors ${
                              focusDurationMins === m
                                ? 'bg-sky-600 text-white'
                                : 'bg-slate-100 text-slate-700 hover:bg-slate-200/80 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]'
                            }`}
                          >
                            {m}m
                          </button>
                        ))}
                      </div>

                      <input
                        type="text"
                        value={focusIntention}
                        onChange={(e) => {
                          setFocusIntentionDirty(true);
                          setFocusIntention(e.target.value);
                        }}
                        aria-label={tr('Focus intention')}
                        placeholder={tr('What are you focusing on?')}
                        className="w-full rounded-xl bg-slate-100 px-3.5 py-2.5 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100"
                      />

                      <div className="flex flex-wrap gap-2">
                        <button
                          type="button"
                          onClick={() => {
                            setFocusFeedback(null);
                            setFocusRunning((r) => !r);
                          }}
                          className="btn-primary min-h-11 flex-1 text-sm"
                        >
                          {focusRunning ? (
                            <Pause className="h-4 w-4" aria-hidden="true" />
                          ) : (
                            <Play className="h-4 w-4" aria-hidden="true" />
                          )}
                          <span>{focusRunning ? tr('Pause') : tr('Start')}</span>
                        </button>
                        <button
                          type="button"
                          aria-label={tr('Reset timer')}
                          onClick={() => {
                            setFocusRunning(false);
                            setFocusSecondsLeft(focusDurationMins * 60);
                          }}
                          className="inline-flex h-11 w-11 items-center justify-center rounded-xl bg-slate-100 text-slate-700 hover:bg-slate-200 dark:bg-white/[0.06] dark:text-slate-200 dark:hover:bg-white/[0.12]"
                        >
                          <RotateCcw className="h-4 w-4" aria-hidden="true" />
                        </button>
                        {focusSecondsLeft < focusTotalSeconds && (
                          <button
                            type="button"
                            onClick={handleCompleteFocusEarly}
                            className="inline-flex min-h-11 items-center rounded-xl bg-emerald-50 px-3.5 text-xs font-semibold text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-500/15 dark:text-emerald-300"
                          >
                            {tr('Log now')}
                          </button>
                        )}
                      </div>

                      {focusFeedback && (
                        <p className="text-xs font-semibold text-emerald-700 dark:text-emerald-400">
                          {focusFeedback}
                        </p>
                      )}
                    </div>
                  </div>
                </section>

                {/* Recovery Milestones & Reflection Log */}
                <section className="surface flex flex-col gap-5 p-6 sm:p-7">
                  <div className="flex items-center justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-2 text-sm font-semibold text-emerald-700 dark:text-emerald-400">
                        <Award className="h-4 w-4" aria-hidden="true" />
                        <span>{tr('Recovery Milestones')}</span>
                      </div>
                      <h2 className="font-display mt-1 text-xl font-bold text-slate-900 dark:text-white">
                        {tr('Streak checkpoints')}
                      </h2>
                    </div>
                    <span className="font-mono text-xs font-semibold text-slate-500 tabular-nums dark:text-slate-400">
                      {unlockedMilestoneSet.size}/{RECOVERY_MILESTONES.length}
                    </span>
                  </div>

                  <div className="grid grid-cols-3 gap-3 sm:grid-cols-6 xl:grid-cols-3">
                    {RECOVERY_MILESTONES.map((day) => {
                      const unlocked = unlockedMilestoneSet.has(day);
                      return (
                        <div
                          key={day}
                          className={`rounded-2xl p-4 text-center transition-colors ${
                            unlocked
                              ? 'bg-emerald-50 text-emerald-900 dark:bg-emerald-500/15 dark:text-emerald-200'
                              : 'bg-slate-100/80 text-slate-500 dark:bg-white/[0.04] dark:text-slate-400'
                          }`}
                        >
                          <div className="font-mono text-2xl font-bold tabular-nums">{day}d</div>
                          <div className="mt-1 text-xs font-medium">
                            {unlocked ? tr('Unlocked') : pluralDays(day)}
                          </div>
                        </div>
                      );
                    })}
                  </div>

                  <div className="space-y-2 border-t border-slate-100 pt-4 dark:border-white/[0.07]">
                    <div className="text-sm font-semibold text-slate-800 dark:text-slate-200">
                      {tr('Recent reflection logs')}
                    </div>
                    {recentSlipLogs.length === 0 ? (
                      <p className="text-sm text-slate-500 dark:text-slate-400">
                        {tr('No slips logged. Keep stacking clean days.')}
                      </p>
                    ) : (
                      <div className="space-y-2">
                        {recentSlipLogs.slice(0, 3).map((entry) => (
                          <div
                            key={entry.id}
                            className="rounded-xl bg-slate-50 px-4 py-3 text-sm dark:bg-white/[0.04]"
                          >
                            <div className="flex items-center justify-between gap-2">
                              <span className="font-semibold text-slate-800 dark:text-slate-200">
                                {entry.trigger}
                              </span>
                              <span className="font-mono text-xs text-slate-500 tabular-nums dark:text-slate-400">
                                {entry.date}
                              </span>
                            </div>
                            {entry.reflection && (
                              <p className="mt-1 text-xs text-slate-600 dark:text-slate-400">
                                {entry.reflection}
                              </p>
                            )}
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </section>
              </div>

              {/* Interactive Progress Charts */}
              <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
                <section className="surface min-w-0 p-6 sm:p-7">
                  <div className="mb-5 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                        {tr('30-day habit completion')}
                      </h2>
                      <p className="text-sm text-slate-500 dark:text-slate-400">
                        {tr('Daily percentage across all tracked habits')}
                      </p>
                    </div>
                    <span className="font-mono text-sm font-semibold text-emerald-700 tabular-nums dark:text-emerald-400">
                      {average30DayHabitRate}% {tr('avg')}
                    </span>
                  </div>
                  <div className="h-64 w-full" dir="ltr">
                    <ResponsiveContainer width="100%" height="100%">
                      <AreaChart data={progress30Days} margin={{ top: 8, right: 8, left: -16, bottom: 0 }}>
                        <defs>
                          <linearGradient id="growthHabitGrad" x1="0" y1="0" x2="0" y2="1">
                            <stop offset="5%" stopColor="#0284c7" stopOpacity={0.28} />
                            <stop offset="95%" stopColor="#0284c7" stopOpacity={0.02} />
                          </linearGradient>
                        </defs>
                        <CartesianGrid strokeDasharray="3 3" stroke={gridColor} vertical={false} />
                        <XAxis dataKey="label" tick={{ fill: axisColor, fontSize: 11 }} axisLine={false} tickLine={false} minTickGap={18} />
                        <YAxis domain={[0, 100]} tick={{ fill: axisColor, fontSize: 11 }} axisLine={false} tickLine={false} unit="%" />
                        <Tooltip
                          contentStyle={tooltipStyle}
                          formatter={(val) => [`${Array.isArray(val) ? val[0] : (val ?? 0)}%`, tr('Completion rate')]}
                        />
                        <Area
                          type="monotone"
                          dataKey="habitCompletionRate"
                          stroke="#0284c7"
                          strokeWidth={2.5}
                          fill="url(#growthHabitGrad)"
                        />
                      </AreaChart>
                    </ResponsiveContainer>
                  </div>
                </section>

                <section className="surface min-w-0 p-6 sm:p-7">
                  <div className="mb-5 flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                        {tr('7-day focus & blocks')}
                      </h2>
                      <p className="text-sm text-slate-500 dark:text-slate-400">
                        {tr('Focus minutes logged beside blocked distractions')}
                      </p>
                    </div>
                    <span className="font-mono text-sm font-semibold text-sky-700 tabular-nums dark:text-sky-400">
                      {weeklyFocusMinutes}m {tr('total')}
                    </span>
                  </div>
                  <div className="h-64 w-full" dir="ltr">
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={weeklyTrend} margin={{ top: 8, right: 8, left: -16, bottom: 0 }}>
                        <CartesianGrid strokeDasharray="3 3" stroke={gridColor} vertical={false} />
                        <XAxis dataKey="label" tick={{ fill: axisColor, fontSize: 11 }} axisLine={false} tickLine={false} />
                        <YAxis tick={{ fill: axisColor, fontSize: 11 }} axisLine={false} tickLine={false} />
                        <Tooltip contentStyle={tooltipStyle} />
                        <Bar
                          dataKey="focusMinutes"
                          name={tr('Focus minutes')}
                          fill="#0284c7"
                          radius={[8, 8, 0, 0]}
                        />
                        <Bar
                          dataKey="blockedAttempts"
                          name={tr('Blocked attempts')}
                          fill="#f59e0b"
                          radius={[8, 8, 0, 0]}
                        />
                      </BarChart>
                    </ResponsiveContainer>
                  </div>
                </section>
              </div>

              <DailyUsageAnalyticsChart
                summary={usageSummary}
                isDark={isDark}
                loading={devicesLoading}
                deviceLabel={effectiveDeviceLabel}
                onOpenPolicySimulator={onOpenPolicySimulator}
              />
            </>
          )}

          {/* HABITS: Interactive 30-Day Heatmap Grid + Roomy List */}
          {subTab === 'habits' && (
            <div className="space-y-6">
              <section className="surface p-6 sm:p-7">
                <form onSubmit={handleAddHabitSubmit} className="flex flex-wrap items-center gap-3">
                  <input
                    type="text"
                    value={newHabitTitle}
                    onChange={(e) => setNewHabitTitle(e.target.value)}
                    placeholder={tr('Add a daily habit (e.g. Morning walk, No phone in bed)')}
                    aria-label={tr('Habit title')}
                    className="min-h-12 min-w-0 flex-1 rounded-2xl bg-slate-100 px-4 text-[15px] text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100"
                  />
                  <select
                    value={newHabitCat}
                    onChange={(e) => setNewHabitCat(e.target.value as HabitItem['category'])}
                    aria-label={tr('Habit category')}
                    className="min-h-12 rounded-2xl bg-slate-100 px-4 text-sm font-medium text-slate-800 dark:bg-white/[0.06] dark:text-slate-100"
                  >
                    <option value="Recovery">{tr('Recovery')}</option>
                    <option value="Focus">{tr('Focus')}</option>
                    <option value="Health">{tr('Health')}</option>
                    <option value="Discipline">{tr('Discipline')}</option>
                  </select>
                  <button type="submit" className="btn-primary min-h-12 px-6 text-sm">
                    <Plus className="h-4 w-4" aria-hidden="true" />
                    <span>{tr('Add habit')}</span>
                  </button>
                </form>
                {habitFormError && (
                  <p className="mt-2.5 text-sm font-medium text-red-600 dark:text-red-400">
                    {habitFormError}
                  </p>
                )}
              </section>

              {/* 30-Day Interactive Heatmap */}
              <section className="surface space-y-5 p-6 sm:p-7">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                      {tr('30-day habit heatmap')}
                    </h2>
                    <p className="text-sm text-slate-500 dark:text-slate-400">
                      {tr('Click any square to mark or unmark that day.')}
                    </p>
                  </div>
                  <div className="text-xs font-medium text-slate-500 dark:text-slate-400">
                    {hoveredCell ? (
                      <span>
                        {hoveredCell.habitTitle} ·{' '}
                        <span dir="ltr" className="font-mono tabular-nums">
                          {hoveredCell.date}
                        </span>{' '}
                        · {hoveredCell.done ? tr('Done') : tr('Missed')}
                      </span>
                    ) : (
                      <span>{tr('Hover a square for details')}</span>
                    )}
                  </div>
                </div>

                {state.habits.length === 0 ? (
                  <div className="rounded-2xl bg-slate-50 p-10 text-center text-sm text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
                    {tr('Add your first habit above to unlock the 30-day heatmap.')}
                  </div>
                ) : (
                  <div className="space-y-4 overflow-x-auto pb-2">
                    {habitsPagination.items.map((habit) => {
                      const doneSet = new Set(habit.completedDates);
                      const streak = getHabitStreak(habit);
                      const doneCount30 = recent30Dates.filter((d) => doneSet.has(d)).length;
                      const rate30 = Math.round((doneCount30 / 30) * 100);
                      return (
                        <div key={habit.id} className="min-w-[680px] space-y-2">
                          <div className="flex items-center justify-between gap-4">
                            <div className="flex min-w-0 items-center gap-2.5">
                              <span className="truncate text-sm font-semibold text-slate-900 dark:text-white">
                                {habit.title}
                              </span>
                              <span className="text-xs text-slate-500 dark:text-slate-400">
                                {tr(habit.category)}
                              </span>
                            </div>
                            <span className="font-mono text-xs font-semibold text-slate-600 tabular-nums dark:text-slate-300">
                              {streak}d · {rate30}%
                            </span>
                          </div>
                          <div className="grid gap-1.5" style={{ gridTemplateColumns: 'repeat(30, minmax(0, 1fr))' }}>
                            {recent30Dates.map((dateIso) => {
                              const done = doneSet.has(dateIso);
                              const isToday = dateIso === today;
                              return (
                                <button
                                  key={dateIso}
                                  type="button"
                                  aria-label={`${habit.title} ${dateIso}: ${done ? tr('Done') : tr('Missed')}`}
                                  aria-pressed={done}
                                  onClick={() => onToggleHabitDate(habit.id, dateIso)}
                                  onMouseEnter={() =>
                                    setHoveredCell({ habitTitle: habit.title, date: dateIso, done })
                                  }
                                  onMouseLeave={() => setHoveredCell(null)}
                                  className={`aspect-square w-full rounded-[6px] transition-transform hover:scale-110 ${
                                    done
                                      ? 'bg-emerald-500 dark:bg-emerald-500'
                                      : 'bg-slate-200/80 hover:bg-slate-300 dark:bg-white/[0.08] dark:hover:bg-white/[0.16]'
                                  } ${isToday ? 'ring-2 ring-sky-500 ring-offset-1 dark:ring-offset-[#111926]' : ''}`}
                                />
                              );
                            })}
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </section>

              {/* Tap-friendly Daily Habit List */}
              <section className="surface space-y-4 p-6 sm:p-7">
                <div className="flex items-center justify-between gap-2">
                  <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                    {tr('Today check-off')}
                  </h2>
                  <span className="font-mono text-sm font-semibold text-slate-600 tabular-nums dark:text-slate-300">
                    {dailyProgress.completed}/{dailyProgress.total} ({dailyProgress.percent}%)
                  </span>
                </div>

                {habitsPagination.items.length === 0 ? (
                  <p className="text-sm text-slate-500 dark:text-slate-400">
                    {tr('No habits tracked yet.')}
                  </p>
                ) : (
                  <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
                    {habitsPagination.items.map((habit) => {
                      const doneToday = habit.completedDates.includes(today);
                      const streak = getHabitStreak(habit);
                      return (
                        <div
                          key={habit.id}
                          className="flex items-center gap-3.5 rounded-2xl bg-slate-50/90 p-4 dark:bg-white/[0.035]"
                        >
                          <button
                            type="button"
                            aria-pressed={doneToday}
                            aria-label={`${habit.title} ${today}`}
                            onClick={() => onToggleHabitDate(habit.id, today)}
                            className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-xl transition-colors ${
                              doneToday
                                ? 'bg-emerald-600 text-white'
                                : 'bg-white text-slate-400 shadow-xs hover:text-sky-600 dark:bg-white/10 dark:text-slate-500 dark:hover:text-sky-300'
                            }`}
                          >
                            <Check className="h-5 w-5" aria-hidden="true" />
                          </button>
                          <div className="min-w-0 flex-1">
                            <div className="truncate text-[15px] font-semibold text-slate-900 dark:text-white">
                              {habit.title}
                            </div>
                            <div className="text-xs text-slate-500 dark:text-slate-400">
                              {tr(habit.category)} · {tr('{n}-day streak', { n: streak })}
                            </div>
                          </div>
                          <button
                            type="button"
                            aria-label={tr('Delete {title}', { title: habit.title })}
                            onClick={() => onDeleteHabit(habit.id)}
                            className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-slate-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/50 dark:hover:text-red-400"
                          >
                            <Trash2 className="h-4 w-4" aria-hidden="true" />
                          </button>
                        </div>
                      );
                    })}
                  </div>
                )}

                {habitsPagination.totalPages > 1 && (
                  <div className="flex items-center justify-between pt-2 text-xs text-slate-600 dark:text-slate-400">
                    <button
                      type="button"
                      disabled={!habitsPagination.hasPrev}
                      onClick={() => setHabitsPage((p) => Math.max(1, p - 1))}
                      className="btn-quiet min-h-10 px-4 disabled:opacity-40"
                    >
                      {tr('Previous')}
                    </button>
                    <span className="tabular-nums">
                      {tr('Page {p} of {total}', {
                        p: habitsPagination.page,
                        total: habitsPagination.totalPages,
                      })}
                    </span>
                    <button
                      type="button"
                      disabled={!habitsPagination.hasNext}
                      onClick={() => setHabitsPage((p) => p + 1)}
                      className="btn-quiet min-h-10 px-4 disabled:opacity-40"
                    >
                      {tr('Next')}
                    </button>
                  </div>
                )}
              </section>
            </div>
          )}

          {/* TASKS: Quick-Add Bar + Grouped Today / Upcoming Lists */}
          {subTab === 'tasks' && (
            <div className="space-y-6">
              <section className="surface p-6 sm:p-7">
                <form onSubmit={handleAddTaskSubmit} className="space-y-3">
                  <div className="flex flex-wrap items-center gap-3">
                    <input
                      type="text"
                      value={newTaskTitle}
                      onChange={(e) => setNewTaskTitle(e.target.value)}
                      placeholder={tr('Quick-add a task...')}
                      aria-label={tr('Task title')}
                      className="min-h-12 min-w-0 flex-1 rounded-2xl bg-slate-100 px-4 text-[15px] text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100"
                    />
                    <button type="submit" className="btn-primary min-h-12 px-6 text-sm">
                      <Plus className="h-4 w-4" aria-hidden="true" />
                      <span>{tr('Add task')}</span>
                    </button>
                  </div>
                  <div className="flex flex-wrap items-center gap-2.5">
                    <select
                      value={newTaskPriority}
                      onChange={(e) => setNewTaskPriority(e.target.value as TaskPriority)}
                      aria-label={tr('Task priority')}
                      className="min-h-10 rounded-xl bg-slate-100 px-3 text-xs font-semibold text-slate-700 dark:bg-white/[0.06] dark:text-slate-200"
                    >
                      <option value="High">{tr('High')}</option>
                      <option value="Medium">{tr('Medium')}</option>
                      <option value="Low">{tr('Low')}</option>
                    </select>
                    <input
                      type="text"
                      value={newTaskCategory}
                      onChange={(e) => setNewTaskCategory(e.target.value)}
                      aria-label={tr('Task category')}
                      placeholder={tr('Category')}
                      className="min-h-10 w-32 rounded-xl bg-slate-100 px-3 text-xs text-slate-800 dark:bg-white/[0.06] dark:text-slate-100"
                    />
                    <label className="inline-flex items-center gap-1.5 rounded-xl bg-slate-100 px-3 py-2 text-xs text-slate-700 dark:bg-white/[0.06] dark:text-slate-200">
                      <Calendar className="h-3.5 w-3.5 text-slate-500" aria-hidden="true" />
                      <input
                        type="date"
                        value={newTaskDueDate}
                        onChange={(e) => setNewTaskDueDate(e.target.value)}
                        aria-label={tr('Due date')}
                        className="bg-transparent text-xs focus:outline-none"
                      />
                    </label>
                    <input
                      type="time"
                      value={newTaskTime}
                      onChange={(e) => setNewTaskTime(e.target.value)}
                      aria-label={tr('Due time')}
                      className="min-h-10 rounded-xl bg-slate-100 px-3 text-xs font-mono text-slate-800 tabular-nums dark:bg-white/[0.06] dark:text-slate-100"
                    />
                  </div>
                </form>
                {taskFormError && (
                  <p className="mt-2.5 text-sm font-medium text-red-600 dark:text-red-400">
                    {taskFormError}
                  </p>
                )}
              </section>

              <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
                <section className="surface space-y-4 p-6 sm:p-7">
                  <div className="flex items-center justify-between">
                    <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                      {tr('Today')}
                    </h2>
                    <span className="font-mono text-xs font-semibold text-slate-500 tabular-nums dark:text-slate-400">
                      {groupedTasks.today.length}
                    </span>
                  </div>
                  {groupedTasks.today.length === 0 ? (
                    <div className="rounded-2xl bg-slate-50 p-8 text-center text-sm text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
                      {tr('All clear for today. Add a task above.')}
                    </div>
                  ) : (
                    <div className="space-y-2.5">{groupedTasks.today.map(renderTaskRow)}</div>
                  )}
                </section>

                <section className="surface space-y-4 p-6 sm:p-7">
                  <div className="flex items-center justify-between">
                    <h2 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                      {tr('Upcoming')}
                    </h2>
                    <span className="font-mono text-xs font-semibold text-slate-500 tabular-nums dark:text-slate-400">
                      {groupedTasks.upcoming.length}
                    </span>
                  </div>
                  {groupedTasks.upcoming.length === 0 ? (
                    <div className="rounded-2xl bg-slate-50 p-8 text-center text-sm text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
                      {tr('Pick a future date in the quick-add bar to schedule upcoming tasks.')}
                    </div>
                  ) : (
                    <div className="space-y-2.5">{groupedTasks.upcoming.map(renderTaskRow)}</div>
                  )}
                </section>
              </div>

              {groupedTasks.completed.length > 0 && (
                <section className="surface p-6 sm:p-7">
                  <button
                    type="button"
                    onClick={() => setShowCompletedTasks((v) => !v)}
                    aria-expanded={showCompletedTasks}
                    className="flex w-full items-center justify-between text-start"
                  >
                    <span className="font-display text-base font-bold text-slate-700 dark:text-slate-300">
                      {tr('Completed ({n})', { n: groupedTasks.completed.length })}
                    </span>
                    {showCompletedTasks ? (
                      <ChevronUp className="h-4 w-4 text-slate-500" aria-hidden="true" />
                    ) : (
                      <ChevronDown className="h-4 w-4 text-slate-500" aria-hidden="true" />
                    )}
                  </button>
                  {showCompletedTasks && (
                    <div className="mt-4 space-y-2.5">
                      {groupedTasks.completed.map(renderTaskRow)}
                    </div>
                  )}
                </section>
              )}
            </div>
          )}

          {/* GOALS: Large Goal Cards with Visual Milestone Bars */}
          {subTab === 'goals' && (
            <div className="space-y-6">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="font-display text-2xl font-bold text-slate-900 dark:text-white">
                    {tr('Long-term goals')}
                  </h2>
                  <p className="text-sm text-slate-500 dark:text-slate-400">
                    {tr('Track milestones visually and open any goal as a structured note.')}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setShowGoalForm((v) => !v)}
                  className="btn-primary min-h-11 px-5 text-sm"
                >
                  <Plus className="h-4 w-4" aria-hidden="true" />
                  <span>{showGoalForm ? tr('Hide form') : tr('New goal')}</span>
                </button>
              </div>

              {showGoalForm && (
                <section className="surface p-6 sm:p-7">
                  <form onSubmit={handleAddGoalSubmit} className="space-y-4">
                    <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
                      <input
                        type="text"
                        value={newGoalTitle}
                        onChange={(e) => setNewGoalTitle(e.target.value)}
                        placeholder={tr('Goal title')}
                        aria-label={tr('Goal title')}
                        className="min-h-11 rounded-xl bg-slate-100 px-4 text-sm text-slate-900 focus:outline-2 focus:outline-sky-500 md:col-span-2 dark:bg-white/[0.05] dark:text-slate-100"
                      />
                      <select
                        value={newGoalCat}
                        onChange={(e) => setNewGoalCat(e.target.value as GoalItem['category'])}
                        aria-label={tr('Goal category')}
                        className="min-h-11 rounded-xl bg-slate-100 px-4 text-sm text-slate-800 dark:bg-white/[0.06] dark:text-slate-100"
                      >
                        <option value="Recovery">{tr('Recovery')}</option>
                        <option value="Fitness">{tr('Fitness')}</option>
                        <option value="Career & Study">{tr('Career & Study')}</option>
                        <option value="Mindset">{tr('Mindset')}</option>
                      </select>
                    </div>
                    <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
                      <input
                        type="date"
                        value={newGoalTarget}
                        onChange={(e) => setNewGoalTarget(e.target.value)}
                        aria-label={tr('Target date')}
                        className="min-h-11 rounded-xl bg-slate-100 px-4 text-sm text-slate-800 dark:bg-white/[0.06] dark:text-slate-100"
                      />
                      <input
                        type="text"
                        value={newGoalWhy}
                        onChange={(e) => setNewGoalWhy(e.target.value)}
                        placeholder={tr('Why it matters')}
                        aria-label={tr('Why it matters')}
                        className="min-h-11 rounded-xl bg-slate-100 px-4 text-sm text-slate-900 md:col-span-2 dark:bg-white/[0.05] dark:text-slate-100"
                      />
                    </div>
                    <input
                      type="text"
                      value={newGoalMilestones}
                      onChange={(e) => setNewGoalMilestones(e.target.value)}
                      placeholder={tr('Initial milestones separated by commas')}
                      aria-label={tr('Initial milestones')}
                      className="min-h-11 w-full rounded-xl bg-slate-100 px-4 text-sm text-slate-900 dark:bg-white/[0.05] dark:text-slate-100"
                    />
                    {goalFormError && (
                      <p className="text-sm font-medium text-red-600 dark:text-red-400">
                        {goalFormError}
                      </p>
                    )}
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => setShowGoalForm(false)}
                        className="btn-quiet min-h-10 px-4 text-sm"
                      >
                        {tr('Cancel')}
                      </button>
                      <button type="submit" className="btn-primary min-h-10 px-5 text-sm">
                        {tr('Save goal')}
                      </button>
                    </div>
                  </form>
                </section>
              )}

              {state.goals.length === 0 ? (
                <section className="surface p-12 text-center text-sm text-slate-500 dark:text-slate-400">
                  {tr('No goals yet. Create your first goal to track milestones visually.')}
                </section>
              ) : (
                <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
                  {state.goals.map((goal) => {
                    const pct = getGoalProgressPercent(goal);
                    return (
                      <article key={goal.id} className="surface flex flex-col gap-5 p-6 sm:p-7">
                        <div className="flex items-start justify-between gap-3">
                          <div className="min-w-0 space-y-1">
                            <div className="flex flex-wrap items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
                              <Target className="h-3.5 w-3.5 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                              <span className="font-semibold text-sky-700 dark:text-sky-400">
                                {tr(goal.category)}
                              </span>
                              <span aria-hidden="true">/</span>
                              <span dir="ltr" className="font-mono tabular-nums">
                                {goal.targetDate}
                              </span>
                            </div>
                            <h3 className="font-display text-xl font-bold text-slate-900 dark:text-white">
                              {goal.title}
                            </h3>
                            {goal.whyItMatters && (
                              <p className="text-sm text-slate-600 dark:text-slate-400">
                                {goal.whyItMatters}
                              </p>
                            )}
                          </div>
                          <button
                            type="button"
                            aria-label={tr('Delete {title}', { title: goal.title })}
                            onClick={() => onDeleteGoal(goal.id)}
                            className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-slate-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/50 dark:hover:text-red-400"
                          >
                            <Trash2 className="h-4 w-4" aria-hidden="true" />
                          </button>
                        </div>

                        {/* Visual Milestone Progress Bar */}
                        <div className="space-y-2">
                          <div className="flex items-center justify-between text-xs font-semibold">
                            <span className="text-slate-600 dark:text-slate-400">
                              {tr('{d} of {t} milestones complete', {
                                d: goal.milestones.filter((m) => m.done).length,
                                t: goal.milestones.length,
                              })}
                            </span>
                            <span className="font-mono text-sky-700 tabular-nums dark:text-sky-400">
                              {pct}%
                            </span>
                          </div>
                          <div className="h-3 w-full overflow-hidden rounded-full bg-slate-100 dark:bg-white/[0.07]">
                            <div
                              className="h-full rounded-full bg-sky-600 transition-all duration-300 dark:bg-sky-500"
                              style={{ width: `${pct}%` }}
                            />
                          </div>
                        </div>

                        <div className="space-y-2">
                          {goal.milestones.map((ms) => (
                            <button
                              key={ms.id}
                              type="button"
                              aria-pressed={ms.done}
                              onClick={() => onToggleGoalMilestone(goal.id, ms.id)}
                              className="flex w-full items-center gap-3 rounded-xl bg-slate-50/90 px-3.5 py-2.5 text-start text-sm transition-colors hover:bg-slate-100 dark:bg-white/[0.03] dark:hover:bg-white/[0.06]"
                            >
                              <span
                                className={`flex h-6 w-6 shrink-0 items-center justify-center rounded-full ${
                                  ms.done
                                    ? 'bg-emerald-600 text-white'
                                    : 'bg-white text-transparent shadow-xs dark:bg-white/10'
                                }`}
                              >
                                <Check className="h-3.5 w-3.5" aria-hidden="true" />
                              </span>
                              <span
                                className={
                                  ms.done
                                    ? 'text-slate-400 line-through dark:text-slate-500'
                                    : 'text-slate-800 dark:text-slate-200'
                                }
                              >
                                {ms.title}
                              </span>
                            </button>
                          ))}
                        </div>

                        <div className="mt-auto flex flex-wrap items-center gap-2 pt-2">
                          <input
                            type="text"
                            value={milestoneInputs[goal.id] ?? ''}
                            onChange={(e) =>
                              setMilestoneInputs((prev) => ({
                                ...prev,
                                [goal.id]: e.target.value,
                              }))
                            }
                            onKeyDown={(e) => {
                              if (e.key === 'Enter') {
                                e.preventDefault();
                                handleAddMilestoneInline(goal.id);
                              }
                            }}
                            placeholder={tr('Add milestone...')}
                            aria-label={tr('Add milestone')}
                            className="min-h-10 min-w-0 flex-1 rounded-xl bg-slate-100 px-3.5 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-500 dark:bg-white/[0.05] dark:text-slate-100"
                          />
                          <button
                            type="button"
                            onClick={() => handleAddMilestoneInline(goal.id)}
                            className="btn-quiet min-h-10 px-3.5 text-xs"
                          >
                            {tr('Add')}
                          </button>
                          <button
                            type="button"
                            onClick={() => handleOpenGoalInNotes(goal)}
                            className="inline-flex min-h-10 items-center gap-1.5 rounded-xl bg-sky-50 px-3.5 text-xs font-semibold text-sky-700 hover:bg-sky-100 dark:bg-sky-500/15 dark:text-sky-300 dark:hover:bg-sky-500/25"
                          >
                            <BookOpen className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>{tr('Open in Notes')}</span>
                          </button>
                        </div>
                        {milestoneErrors[goal.id] && (
                          <p className="text-xs font-medium text-red-600 dark:text-red-400">
                            {milestoneErrors[goal.id]}
                          </p>
                        )}
                      </article>
                    );
                  })}
                </div>
              )}
            </div>
          )}
        </motion.div>
      </AnimatePresence>

      {/* Ambient Focus Mode Fullscreen Overlay */}
      <AnimatePresence>
        {focusAmbientOpen && (
          <motion.div
            key="ambient-focus-overlay"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.2, ease: EASE_SETTLE }}
            className="fixed inset-0 z-50 flex flex-col items-center justify-center bg-[#070d16] p-6 text-white"
          >
            <div
              ref={focusDialogRef}
              tabIndex={-1}
              role="dialog"
              aria-modal="true"
              aria-label={tr('Ambient focus mode')}
              className="flex w-full max-w-lg flex-col items-center gap-8 text-center"
            >
              <button
                type="button"
                onClick={() => setFocusAmbientOpen(false)}
                className="inline-flex min-h-10 items-center gap-2 self-end rounded-xl bg-white/10 px-4 text-xs font-semibold text-white/90 hover:bg-white/20"
              >
                <Minimize2 className="h-4 w-4" aria-hidden="true" />
                <span>{tr('Exit ambient mode')}</span>
              </button>

              <p className="text-lg font-medium text-sky-200/90">{focusIntention}</p>

              <SvgProgressRing
                progress={focusProgressPct / 100}
                size={272}
                strokeWidth={12}
                trackClassName="stroke-white/15"
                progressClassName="stroke-sky-400"
              >
                <div className="font-mono text-6xl font-bold tracking-tight tabular-nums sm:text-7xl">
                  {formatCountdown(focusSecondsLeft)}
                </div>
              </SvgProgressRing>

              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={() => setFocusRunning((r) => !r)}
                  className="inline-flex min-h-12 items-center gap-2 rounded-2xl bg-sky-500 px-8 text-base font-semibold text-white transition-colors hover:bg-sky-400"
                >
                  {focusRunning ? <Pause className="h-5 w-5" /> : <Play className="h-5 w-5" />}
                  <span>{focusRunning ? tr('Pause') : tr('Start')}</span>
                </button>
                <button
                  type="button"
                  aria-label={tr('Reset timer')}
                  onClick={() => {
                    setFocusRunning(false);
                    setFocusSecondsLeft(focusDurationMins * 60);
                  }}
                  className="inline-flex h-12 w-12 items-center justify-center rounded-2xl bg-white/10 text-white hover:bg-white/20"
                >
                  <RotateCcw className="h-5 w-5" />
                </button>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Slip Reflection Modal */}
      <AnimatePresence>
        {slipModalOpen && (
          <motion.div
            key="slip-modal-backdrop"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.16, ease: EASE_SETTLE }}
            onClick={() => setSlipModalOpen(false)}
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm"
          >
            <motion.div
              ref={slipDialogRef}
              tabIndex={-1}
              role="dialog"
              aria-modal="true"
              aria-labelledby="slip-modal-title"
              initial={{ opacity: 0, scale: 0.96, y: 8 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={{ opacity: 0, scale: 0.96, y: 8 }}
              transition={SPRING_MODAL}
              onClick={(e) => e.stopPropagation()}
              className="surface w-full max-w-md space-y-4 p-6"
            >
              <div className="flex items-start justify-between gap-2">
                <div>
                  <h2
                    id="slip-modal-title"
                    className="font-display text-lg font-bold text-slate-900 dark:text-white"
                  >
                    {tr('Log a slip & reflect')}
                  </h2>
                  <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
                    {tr('Your best streak is preserved so you can learn and restart immediately.')}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setSlipModalOpen(false)}
                  aria-label={tr('Close')}
                  className="inline-flex h-9 w-9 items-center justify-center rounded-xl text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
              <input
                type="text"
                value={slipTrigger}
                onChange={(e) => setSlipTrigger(e.target.value)}
                placeholder={tr('What triggered it? (e.g. Late night boredom)')}
                className="w-full rounded-xl bg-slate-100 px-3.5 py-2.5 text-sm text-slate-900 dark:bg-white/[0.06] dark:text-slate-100"
              />
              <textarea
                rows={3}
                value={slipReflection}
                onChange={(e) => setSlipReflection(e.target.value)}
                placeholder={tr('What safeguard will help next time?')}
                className="w-full resize-none rounded-xl bg-slate-100 px-3.5 py-2.5 text-sm text-slate-900 dark:bg-white/[0.06] dark:text-slate-100"
              />
              <div className="flex justify-end gap-2 pt-1">
                <button
                  type="button"
                  onClick={() => setSlipModalOpen(false)}
                  className="btn-quiet min-h-10 px-4 text-xs"
                >
                  {tr('Cancel')}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    if (onRecordSlipAndReflect) {
                      onRecordSlipAndReflect(
                        slipTrigger.trim() || tr('Unplanned trigger'),
                        slipReflection.trim()
                      );
                    } else {
                      onResetCleanStreak();
                    }
                    setSlipTrigger('');
                    setSlipReflection('');
                    setSlipModalOpen(false);
                  }}
                  className="btn-primary min-h-10 px-4 text-xs"
                >
                  {tr('Save reflection & restart')}
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
