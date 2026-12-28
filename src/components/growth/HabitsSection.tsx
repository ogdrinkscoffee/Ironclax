import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Archive,
  Award,
  Bell,
  Check,
  ChevronDown,
  ChevronUp,
  Clock,
  Download,
  Flame,
  GripVertical,
  Layers,
  Minus,
  Pause,
  Plane,
  Play,
  Plus,
  RotateCcw,
  Search,
  Settings2,
  ShieldAlert,
  Snowflake,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import {
  HabitItem,
  HabitLogStatus,
  HabitMode,
  HabitMood,
  HabitScheduleType,
  HabitStack,
  HabitTargetType,
  HabitTimeOfDay,
  SelfImprovementState,
  formatCountdown,
  formatIsoDate,
  getRecentDates,
} from '../../utils/selfImprovementEngine';
import {
  ACCENT_SWATCHES,
  HABIT_TIME_GROUPS,
  MAX_SUB_HABITS,
  addSubHabitToState,
  computeHabitStrength,
  computeHabitStreakWithPauses,
  computeHabitXpAndBadges,
  exportHabitsToCsv,
  getHabitDayStatus,
  getHabitLogForDate,
  getSubHabitProgress,
  isDateInVacationPause,
  isHabitDueOnDate,
  isSubHabitDoneOn,
  logHabitRelapse,
  removeSubHabit,
  reorderHabits,
  reorderSubHabits,
  shouldSkipHabitReminder,
  toggleHabitFreezeDate,
  toggleSubHabitOnDate,
  updateSubHabit,
  upsertHabitLog,
} from '../../utils/growthEngines';
import { EASE_SETTLE, SPRING_MODAL } from '../MotionPrimitives';
import { useI18n } from '../../i18n/LocaleProvider';

interface HabitsSectionProps {
  state: SelfImprovementState;
  today: string;
  onUpdateState: (updater: (prev: SelfImprovementState) => SelfImprovementState) => void;
  onNotify: (message: string, undo?: () => void) => void;
}

type HabitViewMode = 'today' | 'all' | 'stacks' | 'archived';

const WEEKDAY_LABELS = ['Su', 'Mo', 'Tu', 'We', 'Th', 'Fr', 'Sa'] as const;
const MOOD_OPTIONS: HabitMood[] = ['great', 'good', 'okay', 'low', 'stressed'];

function downloadTextFile(filename: string, content: string, mime: string) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export const HabitsSection: React.FC<HabitsSectionProps> = ({
  state,
  today,
  onUpdateState,
  onNotify,
}) => {
  const { tr } = useI18n();
  const [viewMode, setViewMode] = useState<HabitViewMode>('today');
  const [newTitle, setNewTitle] = useState('');
  const [newIcon, setNewIcon] = useState('');
  const [newCat, setNewCat] = useState<HabitItem['category']>('Recovery');
  const [newMode, setNewMode] = useState<HabitMode>('build');
  const [newTimeOfDay, setNewTimeOfDay] = useState<HabitTimeOfDay>('morning');
  const [newTargetType, setNewTargetType] = useState<HabitTargetType>('boolean');
  const [newTargetValue, setNewTargetValue] = useState('20');
  const [newTargetUnit, setNewTargetUnit] = useState('pages');
  const [newScheduleType, setNewScheduleType] = useState<HabitScheduleType>('daily');
  const [newWeekdays, setNewWeekdays] = useState<number[]>([1, 2, 3, 4, 5]);
  const [newWeeklyTarget, setNewWeeklyTarget] = useState(4);
  const [newReminderEnabled, setNewReminderEnabled] = useState(false);
  const [newReminderTime, setNewReminderTime] = useState('08:00');
  const [showAddOptions, setShowAddOptions] = useState(false);
  const [showDrawerAdvanced, setShowDrawerAdvanced] = useState(false);

  const [selectedHabitId, setSelectedHabitId] = useState<string | null>(null);
  const [draggingId, setDraggingId] = useState<string | null>(null);
  const [habitSearch, setHabitSearch] = useState('');
  const [expandedHabitIds, setExpandedHabitIds] = useState<string[]>([]);
  const [newSubHabitTitle, setNewSubHabitTitle] = useState('');
  const [newSubHabitNote, setNewSubHabitNote] = useState('');
  const [editingSubHabitId, setEditingSubHabitId] = useState<string | null>(null);
  const [editingSubHabitTitle, setEditingSubHabitTitle] = useState('');
  const [editingSubHabitNote, setEditingSubHabitNote] = useState('');
  const [draggingSubHabitId, setDraggingSubHabitId] = useState<string | null>(null);
  const [pendingDeleteHabitId, setPendingDeleteHabitId] = useState<string | null>(null);
  const subHabitInputRef = useRef<HTMLInputElement | null>(null);
  const [hoveredCell, setHoveredCell] = useState<{
    habitTitle: string;
    date: string;
    status: string;
  } | null>(null);

  // Vacation pause panel
  const [showVacationPanel, setShowVacationPanel] = useState(false);

  // Relapse modal for quit habits
  const [relapseHabitId, setRelapseHabitId] = useState<string | null>(null);
  const [relapseTrigger, setRelapseTrigger] = useState('');
  const [relapseNote, setRelapseNote] = useState('');

  // Stack builder & guided runner
  const [newStackTitle, setNewStackTitle] = useState('');
  const [newStackTime, setNewStackTime] = useState<HabitTimeOfDay>('morning');
  const [newStackHabitIds, setNewStackHabitIds] = useState<string[]>([]);
  const [activeStack, setActiveStack] = useState<HabitStack | null>(null);
  const [stackStepIdx, setStackStepIdx] = useState(0);
  const [stackSecLeft, setStackSecLeft] = useState(0);
  const [stackRunning, setStackRunning] = useState(false);

  // Log draft inside detail drawer
  const [draftStatus, setDraftStatus] = useState<HabitLogStatus>('full');
  const [draftValue, setDraftValue] = useState('');
  const [draftNote, setDraftNote] = useState('');
  const [draftMood, setDraftMood] = useState<HabitMood | ''>('');
  const [draftTrigger, setDraftTrigger] = useState('');
  const [draftReminderTime, setDraftReminderTime] = useState('08:00');
  const [draftTags, setDraftTags] = useState('');

  const recent30Dates = useMemo(() => getRecentDates(30), []);
  const xpSummary = useMemo(() => computeHabitXpAndBadges(state), [state]);
  const inVacationToday = isDateInVacationPause(state.habitSettings, today);

  const sortedHabits = useMemo(() => {
    return [...state.habits].sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999));
  }, [state.habits]);

  const activeHabits = useMemo(() => {
    const base = sortedHabits.filter((h) => !h.archived);
    const q = habitSearch.trim().toLowerCase();
    if (!q) return base;
    return base.filter((h) => {
      const subText = (h.subHabits ?? []).map((s) => `${s.title} ${s.note ?? ''}`).join(' ');
      return `${h.title} ${h.category} ${(h.tags ?? []).join(' ')} ${subText}`.toLowerCase().includes(q);
    });
  }, [sortedHabits, habitSearch]);
  const archivedHabits = useMemo(() => {
    const base = sortedHabits.filter((h) => h.archived);
    const q = habitSearch.trim().toLowerCase();
    if (!q) return base;
    return base.filter((h) => `${h.title} ${h.category}`.toLowerCase().includes(q));
  }, [sortedHabits, habitSearch]);
  const selectedHabit = useMemo(
    () => state.habits.find((h) => h.id === selectedHabitId) ?? null,
    [state.habits, selectedHabitId]
  );

  // Sync detail drawer drafts when selection changes
  useEffect(() => {
    if (!selectedHabit) return;
    const log = getHabitLogForDate(selectedHabit, today);
    setDraftStatus(log?.status ?? 'full');
    setDraftValue(log?.value !== undefined ? String(log.value) : String(selectedHabit.targetValue ?? 1));
    setDraftNote(log?.note ?? '');
    setDraftMood(log?.mood ?? '');
    setDraftTrigger(log?.trigger ?? '');
    setDraftTags((selectedHabit.tags ?? []).join(', '));
  }, [selectedHabit?.id, today]);

  // Guided stack countdown timer
  const stackTimerRef = useRef<number | null>(null);
  useEffect(() => {
    if (!activeStack || !stackRunning) return;
    stackTimerRef.current = window.setInterval(() => {
      setStackSecLeft((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => {
      if (stackTimerRef.current !== null) window.clearInterval(stackTimerRef.current);
    };
  }, [activeStack, stackRunning]);

  const HABIT_ICONS = ['', 'R', 'W', 'M', 'F', 'S', 'D', 'P', 'J'];

  const getWeeklyDueHelper = (type: HabitScheduleType, days: number[], count: number) => {
    if (type === 'daily') return tr('Due every day.');
    if (type === 'weekdays') {
      const selected = Math.max(1, days.length);
      return selected === 1
        ? tr('Due 1 selected day per week.')
        : tr('Due {n} selected days per week.', { n: selected });
    }
    if (type === 'weekly_count') {
      return count === 1
        ? tr('Due 1 day per week.')
        : tr('Due {n} days per week.', { n: count });
    }
    return tr('Repeats on a fixed day interval.');
  };

  const handleCreateHabit = (e: React.FormEvent) => {
    e.preventDefault();
    const title = newTitle.trim();
    if (!title) return;
    const parsedTarget = Math.max(1, Number(newTargetValue) || 1);
    const created: HabitItem = {
      id: `hab-${Date.now()}-${state.habits.length}`,
      title: title.slice(0, 120),
      ...(newIcon ? { icon: newIcon } : {}),
      category: newCat,
      completedDates: [],
      mode: newMode,
      timeOfDay: newTimeOfDay,
      targetType: newTargetType,
      ...(newTargetType !== 'boolean'
        ? {
            targetValue: parsedTarget,
            minTargetValue: Math.max(1, Math.round(parsedTarget * 0.5)),
            targetUnit: newTargetUnit.trim().slice(0, 20) || (newTargetType === 'timer' ? 'min' : 'units'),
          }
        : {}),
      scheduleType: newScheduleType,
      ...(newScheduleType === 'weekdays' ? { scheduleWeekdays: newWeekdays.length > 0 ? newWeekdays : [1, 2, 3, 4, 5] } : {}),
      ...(newScheduleType === 'weekly_count' ? { weeklyTarget: Math.max(1, Math.min(7, newWeeklyTarget)) } : {}),
      ...(newScheduleType === 'interval' ? { intervalDays: 2 } : {}),
      ...(newReminderEnabled && newReminderTime ? { reminderTimes: [newReminderTime] } : {}),
      sortOrder: state.habits.length,
    };
    onUpdateState((prev) => ({ ...prev, habits: [...prev.habits, created] }));
    setNewTitle('');
    setNewIcon('');
    setNewReminderEnabled(false);
    onNotify(tr('Habit added.'));
  };

  const handleCycleStatus = (habit: HabitItem) => {
    const cur = getHabitDayStatus(habit, today);
    const next: HabitLogStatus = cur === 'none' || cur === 'missed' ? 'full' : cur === 'full' ? 'min' : 'missed';
    onUpdateState((prev) =>
      upsertHabitLog(prev, habit.id, {
        date: today,
        status: next,
        ...(habit.targetType && habit.targetType !== 'boolean'
          ? { value: next === 'full' ? habit.targetValue ?? 1 : next === 'min' ? habit.minTargetValue ?? 1 : 0 }
          : {}),
      })
    );
  };

  const handleDropReorder = (targetId: string) => {
    if (!draggingId || draggingId === targetId) return;
    const ids = activeHabits.map((h) => h.id);
    const fromIdx = ids.indexOf(draggingId);
    const toIdx = ids.indexOf(targetId);
    if (fromIdx < 0 || toIdx < 0) return;
    ids.splice(fromIdx, 1);
    ids.splice(toIdx, 0, draggingId);
    onUpdateState((prev) => reorderHabits(prev, ids));
    setDraggingId(null);
  };

  const handleCreateStack = (e: React.FormEvent) => {
    e.preventDefault();
    const title = newStackTitle.trim();
    if (!title || newStackHabitIds.length === 0) return;
    const stack: HabitStack = {
      id: `stack-${Date.now()}`,
      title: title.slice(0, 80),
      timeOfDay: newStackTime,
      steps: newStackHabitIds.map((habitId, idx) => ({
        habitId,
        durationSeconds: 180,
        order: idx,
      })),
    };
    onUpdateState((prev) => ({
      ...prev,
      habitStacks: [...(prev.habitStacks ?? []), stack],
    }));
    setNewStackTitle('');
    setNewStackHabitIds([]);
    onNotify(tr('Habit stack saved.'));
  };

  const startGuidedStack = (stack: HabitStack) => {
    if (stack.steps.length === 0) return;
    setActiveStack(stack);
    setStackStepIdx(0);
    setStackSecLeft(stack.steps[0].durationSeconds);
    setStackRunning(true);
  };

  const completeStackStepAndAdvance = () => {
    if (!activeStack) return;
    const step = activeStack.steps[stackStepIdx];
    if (step) {
      onUpdateState((prev) => upsertHabitLog(prev, step.habitId, { date: today, status: 'full' }));
    }
    if (stackStepIdx + 1 < activeStack.steps.length) {
      const nextIdx = stackStepIdx + 1;
      setStackStepIdx(nextIdx);
      setStackSecLeft(activeStack.steps[nextIdx].durationSeconds);
      setStackRunning(true);
    } else {
      setStackRunning(false);
      setActiveStack(null);
      onNotify(tr('Habit stack complete!'));
    }
  };

  const updateSelectedHabit = (patch: Partial<HabitItem>) => {
    if (!selectedHabitId) return;
    onUpdateState((prev) => ({
      ...prev,
      habits: prev.habits.map((h) => (h.id === selectedHabitId ? { ...h, ...patch } : h)),
    }));
  };

  const toggleExpandHabit = (habitId: string) => {
    setExpandedHabitIds((prev) =>
      prev.includes(habitId) ? prev.filter((id) => id !== habitId) : [...prev, habitId]
    );
  };

  const handleToggleSubHabit = (habitId: string, subHabitId: string) => {
    let autoCompleted = false;
    let uncheckedParent = false;
    onUpdateState((prev) => {
      const result = toggleSubHabitOnDate(prev, habitId, subHabitId, today);
      autoCompleted = result.autoCompletedParent;
      uncheckedParent = result.uncheckedParent;
      return result.state;
    });
    window.setTimeout(() => {
      if (autoCompleted) onNotify(tr('All steps done. Habit marked complete for today.'));
      else if (uncheckedParent) onNotify(tr('Habit updated to partial progress for today.'));
    }, 0);
  };

  const handleAddSubHabit = (habitId: string) => {
    const title = newSubHabitTitle.trim();
    if (!title) return;
    const habit = state.habits.find((h) => h.id === habitId);
    if ((habit?.subHabits ?? []).length >= MAX_SUB_HABITS) {
      onNotify(tr('Maximum of {n} subhabits reached.', { n: MAX_SUB_HABITS }));
      return;
    }
    onUpdateState((prev) => addSubHabitToState(prev, habitId, title, newSubHabitNote).state);
    setNewSubHabitTitle('');
    setNewSubHabitNote('');
    window.requestAnimationFrame(() => subHabitInputRef.current?.focus());
  };

  const handleCommitSubHabitEdit = (habitId: string, subHabitId: string) => {
    onUpdateState((prev) =>
      updateSubHabit(prev, habitId, subHabitId, {
        title: editingSubHabitTitle,
        note: editingSubHabitNote,
      })
    );
    setEditingSubHabitId(null);
    setEditingSubHabitTitle('');
    setEditingSubHabitNote('');
  };

  const handleDeleteSubHabit = (habitId: string, subHabitId: string) => {
    const prevSnapshot = state.habits;
    onUpdateState((prev) => removeSubHabit(prev, habitId, subHabitId));
    onNotify(tr('Subhabit deleted.'), () =>
      onUpdateState((prev) => ({ ...prev, habits: prevSnapshot }))
    );
  };

  const handleDropReorderSubHabit = (habit: HabitItem, targetId: string) => {
    if (!draggingSubHabitId || draggingSubHabitId === targetId) return;
    const ids = [...(habit.subHabits ?? [])]
      .sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999))
      .map((s) => s.id);
    const fromIdx = ids.indexOf(draggingSubHabitId);
    const toIdx = ids.indexOf(targetId);
    if (fromIdx < 0 || toIdx < 0) return;
    ids.splice(fromIdx, 1);
    ids.splice(toIdx, 0, draggingSubHabitId);
    onUpdateState((prev) => reorderSubHabits(prev, habit.id, ids));
    setDraggingSubHabitId(null);
  };

  const executeDeleteHabit = (habit: HabitItem) => {
    const snapshot = habit;
    onUpdateState((prev) => ({
      ...prev,
      habits: prev.habits.filter((h) => h.id !== snapshot.id),
    }));
    setSelectedHabitId(null);
    setPendingDeleteHabitId(null);
    onNotify(tr('Habit deleted.'), () =>
      onUpdateState((prev) => ({ ...prev, habits: [...prev.habits, snapshot] }))
    );
  };

  const requestDeleteHabit = (habit: HabitItem) => {
    if ((habit.subHabits ?? []).length > 0) {
      setPendingDeleteHabitId(habit.id);
      return;
    }
    executeDeleteHabit(habit);
  };

  const renderHabitRow = (habit: HabitItem) => {
    const status = getHabitDayStatus(habit, today);
    const strength = computeHabitStrength(habit, today, state.habitSettings);
    const streak = computeHabitStreakWithPauses(habit, today, state.habitSettings);
    const due = isHabitDueOnDate(habit, today);
    const log = getHabitLogForDate(habit, today);
    const accent = habit.accentColor || '#0284c7';
    const skipReminder = shouldSkipHabitReminder(habit, today, state.habitSettings);

    const subProg = getSubHabitProgress(habit, today);
    const sortedSubs = [...(habit.subHabits ?? [])].sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999));
    const isExpanded = expandedHabitIds.includes(habit.id);

    return (
      <div
        key={habit.id}
        draggable={!habit.archived}
        onDragStart={() => setDraggingId(habit.id)}
        onDragOver={(e) => e.preventDefault()}
        onDrop={() => handleDropReorder(habit.id)}
        className={`group rounded-xl border border-slate-200/80 bg-white px-3.5 py-3 transition-colors hover:bg-slate-50/90 dark:border-white/[0.08] dark:bg-[#111926] dark:hover:bg-white/[0.04] ${
          draggingId === habit.id ? 'opacity-50' : ''
        }`}
      >
        <div className="flex items-center gap-3">
        {!habit.archived && (
          <GripVertical className="h-4 w-4 shrink-0 cursor-grab text-slate-300 dark:text-slate-600" aria-hidden="true" />
        )}
        <button
          type="button"
          onClick={() => handleCycleStatus(habit)}
          title={tr('Click to cycle: Full done -> Minimum done -> Missed')}
          aria-label={`${habit.title}: ${status}`}
          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl transition-colors"
          style={
            status === 'full'
              ? { backgroundColor: accent, color: '#ffffff' }
              : status === 'min'
              ? { backgroundColor: '#d97706', color: '#ffffff' }
              : status === 'freeze'
              ? { backgroundColor: '#0ea5e9', color: '#ffffff' }
              : undefined
          }
        >
          {status === 'full' ? (
            <Check className="h-5 w-5" />
          ) : status === 'min' ? (
            <Minus className="h-5 w-5" />
          ) : status === 'freeze' ? (
            <Snowflake className="h-4 w-4" />
          ) : (
            <span className="flex h-7 w-7 items-center justify-center rounded-lg border border-slate-300 bg-slate-50 text-xs font-semibold text-slate-500 dark:border-white/15 dark:bg-white/[0.05] dark:text-slate-300">
              {habit.icon || ''}
            </span>
          )}
        </button>

        <button
          type="button"
          onClick={() => setSelectedHabitId(habit.id)}
          className="min-w-0 flex-1 text-start"
        >
          <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
            <span className="truncate text-[15px] font-semibold text-slate-900 dark:text-white">
              {habit.title}
            </span>
            {habit.mode === 'quit' && (
              <span className="text-[11px] font-semibold text-rose-600 dark:text-rose-400">
                {tr('Quit')}
              </span>
            )}
            {habit.mode === 'neutral' && (
              <span className="text-[11px] font-medium text-slate-500 dark:text-slate-400">
                {tr('Track')}
              </span>
            )}
            {!due && (
              <span className="text-[11px] text-slate-400 dark:text-slate-500">{tr('Off today')}</span>
            )}
          </div>
          <div className="mt-0.5 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-xs text-slate-500 dark:text-slate-400">
            <span>{tr(habit.category)}</span>
            {habit.targetType && habit.targetType !== 'boolean' && (
              <span className="font-mono tabular-nums text-slate-700 dark:text-slate-300">
                {log?.value ?? 0}/{habit.targetValue ?? 1} {habit.targetUnit ?? ''}
              </span>
            )}
            <span className="font-mono tabular-nums font-semibold text-slate-700 dark:text-slate-200">
              {streak}d
            </span>
            <span className="font-mono tabular-nums font-semibold text-emerald-700 dark:text-emerald-400">
              {strength}% {tr('strength')}
            </span>
            {(habit.reminderTimes ?? []).length > 0 && (
              <span className="inline-flex items-center gap-1 font-mono tabular-nums">
                <Clock className="h-3 w-3" aria-hidden="true" />
                {habit.reminderTimes![0]}
                {skipReminder ? ` (${tr('skipped')})` : ''}
              </span>
            )}
            {(habit.tags ?? []).map((t) => (
              <span key={t} className="text-sky-700 dark:text-sky-400">#{t}</span>
            ))}
          </div>
        </button>

        <div className="flex shrink-0 items-center gap-1">
          {subProg.total > 0 && (
            <button
              type="button"
              onClick={() => toggleExpandHabit(habit.id)}
              aria-expanded={isExpanded}
              aria-label={isExpanded ? tr('Collapse subhabits') : tr('Expand subhabits')}
              className="inline-flex min-h-9 items-center gap-1 rounded-lg border border-slate-200 px-2 text-[11px] font-semibold text-slate-600 hover:bg-slate-100 dark:border-white/10 dark:text-slate-300 dark:hover:bg-white/10"
            >
              {isExpanded ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
              <span className="font-mono tabular-nums">
                {subProg.done}/{subProg.total}
              </span>
            </button>
          )}
          {habit.mode === 'quit' && !habit.archived && (
            <button
              type="button"
              onClick={() => {
                setRelapseHabitId(habit.id);
                setRelapseTrigger('');
                setRelapseNote('');
              }}
              aria-label={tr('Log relapse')}
              title={tr('Log relapse')}
              className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-rose-500 hover:bg-rose-50 dark:hover:bg-rose-950/40"
            >
              <ShieldAlert className="h-4 w-4" />
            </button>
          )}
          <button
            type="button"
            onClick={() => onUpdateState((prev) => toggleHabitFreezeDate(prev, habit.id, today))}
            title={status === 'freeze' ? tr('Remove freeze day') : tr('Freeze streak today')}
            aria-label={tr('Freeze streak today')}
            className={`inline-flex h-10 w-10 items-center justify-center rounded-lg transition-colors ${
              status === 'freeze'
                ? 'text-sky-600 bg-sky-50 dark:bg-sky-500/15 dark:text-sky-300'
                : 'text-slate-400 hover:bg-slate-100 hover:text-sky-600 dark:hover:bg-white/[0.08]'
            }`}
          >
            <Snowflake className="h-4 w-4" />
          </button>
          <button
            type="button"
            onClick={() => setSelectedHabitId(habit.id)}
            aria-label={tr('Edit habit')}
            className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-100 hover:text-slate-800 dark:hover:bg-white/[0.08] dark:hover:text-white"
          >
            <Settings2 className="h-4 w-4" />
          </button>
        </div>
        </div>

        {/* Expandable inline subhabits directly on the habit card (resets daily) */}
        {isExpanded && sortedSubs.length > 0 && (
          <div className="mt-2.5 space-y-1.5 border-t border-slate-200/70 pt-2.5 pl-12 dark:border-white/[0.08]">
            {sortedSubs.map((sh) => {
              const checked = isSubHabitDoneOn(sh, today);
              return (
                <button
                  key={sh.id}
                  type="button"
                  onClick={() => handleToggleSubHabit(habit.id, sh.id)}
                  className="flex w-full items-start gap-2.5 rounded-lg bg-slate-50/90 px-2.5 py-2 text-start text-xs hover:bg-slate-100 dark:bg-white/[0.04] dark:hover:bg-white/[0.07]"
                >
                  <span
                    className={`mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-md border ${
                      checked
                        ? 'border-emerald-600 bg-emerald-600 text-white'
                        : 'border-slate-300 bg-white dark:border-white/25 dark:bg-transparent'
                    }`}
                  >
                    {checked && <Check className="h-3 w-3" />}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span
                      className={`block font-medium ${
                        checked ? 'line-through text-slate-400 dark:text-slate-500' : 'text-slate-800 dark:text-slate-100'
                      }`}
                    >
                      {sh.title}
                    </span>
                    {sh.note && (
                      <span className="block text-[11px] text-slate-500 dark:text-slate-400">
                        {sh.note}
                      </span>
                    )}
                  </span>
                  {(sh.doneDates ?? []).length > 0 && (
                    <span className="shrink-0 font-mono text-[11px] tabular-nums text-slate-400">
                      {sh.doneDates.length}d
                    </span>
                  )}
                </button>
              );
            })}
          </div>
        )}
      </div>
    );
  };

  return (
    <div className="space-y-6">
      {/* Subtle XP + Vacation Pause + Controls Strip */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200 pb-4 dark:border-white/[0.08]">
        <div className="flex flex-wrap items-center gap-4 text-sm">
          <div className="flex items-center gap-2">
            <Award className="h-4 w-4 text-amber-600 dark:text-amber-400" aria-hidden="true" />
            <span className="font-semibold text-slate-900 dark:text-white">
              {tr('Level')} <span className="font-mono tabular-nums">{xpSummary.level}</span>
            </span>
            <span className="font-mono text-xs text-slate-500 tabular-nums dark:text-slate-400">
              {xpSummary.currentLevelXp}/{xpSummary.nextLevelXp} XP
            </span>
          </div>
          <div className="h-1.5 w-24 overflow-hidden rounded-full bg-slate-200 dark:bg-white/10">
            <div
              className="h-full rounded-full bg-amber-500 transition-all duration-300"
              style={{ width: `${xpSummary.progressPercent}%` }}
            />
          </div>
          {inVacationToday && (
            <span className="inline-flex items-center gap-1 text-xs font-semibold text-sky-700 dark:text-sky-300">
              <Plane className="h-3.5 w-3.5" aria-hidden="true" />
              {tr('Vacation pause active')}
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => setShowVacationPanel((v) => !v)}
            className={`inline-flex min-h-9 items-center gap-1.5 rounded-lg border px-3 text-xs font-semibold transition-colors ${
              inVacationToday
                ? 'border-sky-300 bg-sky-50 text-sky-800 dark:border-sky-500/40 dark:bg-sky-500/15 dark:text-sky-200'
                : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200'
            }`}
          >
            <Plane className="h-3.5 w-3.5" />
            <span>{tr('Vacation Pause')}</span>
          </button>
          <button
            type="button"
            onClick={() => {
              const csv = exportHabitsToCsv(state.habits, state.habitSettings);
              downloadTextFile(`ironclax-habits-${today}.csv`, csv, 'text/csv;charset=utf-8');
              onNotify(tr('Exported habits CSV.'));
            }}
            className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-[#111926] dark:text-slate-200"
          >
            <Download className="h-3.5 w-3.5" />
            <span>{tr('CSV')}</span>
          </button>
        </div>
      </div>

      {/* Vacation Pause Editor */}
      {showVacationPanel && (
        <section className="rounded-xl border border-sky-200 bg-sky-50/70 p-4 dark:border-sky-500/30 dark:bg-sky-500/10">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <label className="inline-flex items-center gap-2 text-sm font-semibold text-slate-900 dark:text-white">
              <input
                type="checkbox"
                checked={Boolean(state.habitSettings?.vacationPauseEnabled)}
                onChange={(e) =>
                  onUpdateState((prev) => ({
                    ...prev,
                    habitSettings: {
                      vacationPauseEnabled: e.target.checked,
                      vacationPauseStart: prev.habitSettings?.vacationPauseStart ?? today,
                      vacationPauseEnd: prev.habitSettings?.vacationPauseEnd ?? '',
                      bonusXp: prev.habitSettings?.bonusXp,
                      unlockedBadges: prev.habitSettings?.unlockedBadges,
                    },
                  }))
                }
                className="h-4 w-4 accent-sky-600"
              />
              <span>{tr('Pause all streaks & reminders for travel or recovery')}</span>
            </label>
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <input
                type="date"
                value={state.habitSettings?.vacationPauseStart ?? ''}
                onChange={(e) =>
                  onUpdateState((prev) => ({
                    ...prev,
                    habitSettings: {
                      vacationPauseEnabled: Boolean(prev.habitSettings?.vacationPauseEnabled),
                      vacationPauseStart: e.target.value,
                      vacationPauseEnd: prev.habitSettings?.vacationPauseEnd ?? '',
                    },
                  }))
                }
                aria-label={tr('Vacation start')}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 font-mono dark:border-white/15 dark:bg-[#0f172a] dark:text-white"
              />
              <span className="text-xs font-medium text-slate-500">{tr('to')}</span>
              <input
                type="date"
                value={state.habitSettings?.vacationPauseEnd ?? ''}
                onChange={(e) =>
                  onUpdateState((prev) => ({
                    ...prev,
                    habitSettings: {
                      vacationPauseEnabled: Boolean(prev.habitSettings?.vacationPauseEnabled),
                      vacationPauseStart: prev.habitSettings?.vacationPauseStart ?? '',
                      vacationPauseEnd: e.target.value,
                    },
                  }))
                }
                aria-label={tr('Vacation end')}
                className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 font-mono dark:border-white/15 dark:bg-[#0f172a] dark:text-white"
              />
            </div>
          </div>
        </section>
      )}

      {/* Sub-view Switcher + Live Search with quick clear */}
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          {(
            [
              { id: 'today', label: 'Today' },
              { id: 'all', label: 'Heatmap & All' },
              { id: 'stacks', label: `Stacks (${(state.habitStacks ?? []).length})` },
              { id: 'archived', label: `Archived (${archivedHabits.length})` },
            ] as const
          ).map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setViewMode(tab.id)}
              className={`min-h-10 rounded-lg border px-3.5 text-xs font-semibold transition-colors whitespace-nowrap ${
                viewMode === tab.id
                  ? 'border-sky-600 bg-sky-600 text-white'
                  : 'border-slate-200 bg-white text-slate-600 hover:text-slate-900 dark:border-white/10 dark:bg-[#111926] dark:text-slate-300'
              }`}
            >
              {tr(tab.label)}
            </button>
          ))}
        </div>
        <div className="relative">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400" />
          <input
            type="text"
            value={habitSearch}
            onChange={(e) => setHabitSearch(e.target.value)}
            placeholder={tr('Search habits...')}
            aria-label={tr('Search habits')}
            className="min-h-10 w-52 rounded-lg border border-slate-200 bg-white pl-8 pr-7 text-xs dark:border-white/10 dark:bg-[#111926] dark:text-white"
          />
          {habitSearch && (
            <button
              type="button"
              onClick={() => setHabitSearch('')}
              aria-label={tr('Clear search')}
              className="absolute right-1.5 top-1/2 inline-flex h-6 w-6 -translate-y-1/2 items-center justify-center rounded-md text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-white/10 dark:hover:text-slate-200"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>
      </div>

      {/* Add Habit Bar — Smooth Segmented Sheet */}
      {viewMode !== 'stacks' && viewMode !== 'archived' && (
        <section className="rounded-2xl border border-slate-200 bg-white p-4 sm:p-5 dark:border-white/[0.08] dark:bg-[#111926]">
          <form onSubmit={handleCreateHabit} className="space-y-4">
            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={() => {
                  const idx = HABIT_ICONS.indexOf(newIcon);
                  setNewIcon(HABIT_ICONS[(idx + 1) % HABIT_ICONS.length]);
                }}
                aria-label={tr('Change habit icon')}
                title={tr('Click to cycle icon letter')}
                className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full border border-slate-200 bg-slate-100 text-sm font-bold text-slate-700 transition-colors hover:border-sky-400 hover:text-sky-700 dark:border-white/15 dark:bg-white/[0.07] dark:text-slate-100"
              >
                {newIcon || '?'}
              </button>
              <input
                type="text"
                value={newTitle}
                onChange={(e) => setNewTitle(e.target.value)}
                placeholder={tr('Read for 20 minutes')}
                aria-label={tr('Habit title')}
                className="min-h-11 min-w-0 flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-sm text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/10 dark:bg-white/[0.04] dark:text-white"
              />
              <button type="submit" className="btn-primary min-h-11 shrink-0 px-4 sm:px-5 text-sm">
                <Plus className="h-4 w-4" />
                <span className="hidden sm:inline">{tr('Add habit')}</span>
                <span className="sm:hidden">{tr('Add')}</span>
              </button>
            </div>

            <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
              <div className="space-y-1.5">
                <span className="block text-xs font-semibold text-slate-700 dark:text-slate-200">
                  {tr('How do you track it?')}
                </span>
                <div className="grid grid-cols-2 rounded-xl border border-slate-200 bg-slate-50 p-1 dark:border-white/10 dark:bg-white/[0.04]">
                  <button
                    type="button"
                    onClick={() => setNewTargetType('boolean')}
                    className={`min-h-10 rounded-lg text-xs font-semibold transition-colors ${
                      newTargetType === 'boolean'
                        ? 'bg-sky-600 text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                    }`}
                  >
                    {tr('Check off')}
                  </button>
                  <button
                    type="button"
                    onClick={() => setNewTargetType(newTargetType === 'boolean' ? 'numeric' : newTargetType)}
                    className={`min-h-10 rounded-lg text-xs font-semibold transition-colors ${
                      newTargetType !== 'boolean'
                        ? 'bg-sky-600 text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                    }`}
                  >
                    {tr('Amount')}
                  </button>
                </div>
                {newTargetType !== 'boolean' && (
                  <div className="flex items-center gap-2 pt-1.5">
                    <input
                      type="number"
                      min={1}
                      max={999}
                      value={newTargetValue}
                      onChange={(e) => setNewTargetValue(e.target.value)}
                      className="min-h-10 w-20 rounded-xl border border-slate-200 bg-slate-50 px-3 font-mono text-xs tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      aria-label={tr('Target value')}
                    />
                    <input
                      type="text"
                      value={newTargetUnit}
                      onChange={(e) => setNewTargetUnit(e.target.value)}
                      placeholder={tr('min / pages')}
                      className="min-h-10 flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      aria-label={tr('Target unit')}
                    />
                  </div>
                )}
              </div>

              <div className="space-y-1.5">
                <span className="block text-xs font-semibold text-slate-700 dark:text-slate-200">
                  {tr('How often?')}
                </span>
                <div className="grid grid-cols-3 rounded-xl border border-slate-200 bg-slate-50 p-1 dark:border-white/10 dark:bg-white/[0.04]">
                  {(
                    [
                      { id: 'daily', label: 'Daily' },
                      { id: 'weekdays', label: 'Some days' },
                      { id: 'weekly_count', label: 'Weekly' },
                    ] as const
                  ).map((opt) => (
                    <button
                      key={opt.id}
                      type="button"
                      onClick={() => setNewScheduleType(opt.id)}
                      className={`min-h-10 rounded-lg px-2 text-xs font-semibold transition-colors ${
                        newScheduleType === opt.id
                          ? 'bg-sky-600 text-white'
                          : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                      }`}
                    >
                      {tr(opt.label)}
                    </button>
                  ))}
                </div>
                <p className="text-xs text-slate-500 dark:text-slate-400">
                  {getWeeklyDueHelper(newScheduleType, newWeekdays, newWeeklyTarget)}
                </p>
              </div>
            </div>

            {newScheduleType === 'weekdays' && (
              <div className="flex flex-wrap gap-1.5">
                {WEEKDAY_LABELS.map((label, idx) => {
                  const active = newWeekdays.includes(idx);
                  return (
                    <button
                      key={label}
                      type="button"
                      onClick={() =>
                        setNewWeekdays((prev) =>
                          prev.includes(idx)
                            ? prev.length > 1
                              ? prev.filter((d) => d !== idx)
                              : prev
                            : [...prev, idx].sort()
                        )
                      }
                      className={`min-h-10 min-w-10 rounded-xl border px-3 text-xs font-semibold transition-colors ${
                        active
                          ? 'border-sky-600 bg-sky-600 text-white'
                          : 'border-slate-200 bg-slate-50 text-slate-600 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300'
                      }`}
                    >
                      {tr(label)}
                    </button>
                  );
                })}
              </div>
            )}

            {newScheduleType === 'weekly_count' && (
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <span className="text-slate-600 dark:text-slate-300">{tr('Target days')}</span>
                <select
                  value={newWeeklyTarget}
                  onChange={(e) => setNewWeeklyTarget(Number(e.target.value))}
                  className="min-h-10 rounded-xl border border-slate-200 bg-slate-50 px-3 font-medium dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                  aria-label={tr('Days per week')}
                >
                  {[1, 2, 3, 4, 5, 6, 7].map((n) => (
                    <option key={n} value={n}>
                      {n === 1 ? tr('1 day per week') : tr('{n} days per week', { n })}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 dark:border-white/[0.08] dark:bg-white/[0.03]">
              <label className="flex min-h-10 cursor-pointer items-center gap-2.5">
                <Bell className="h-4 w-4 text-slate-500 dark:text-slate-400" aria-hidden="true" />
                <div>
                  <div className="text-xs font-semibold text-slate-800 dark:text-slate-100">
                    {tr('Remind me')}
                  </div>
                  <div className="text-[11px] text-slate-500 dark:text-slate-400">
                    {tr('On days it is due, until it is done')}
                  </div>
                </div>
                <input
                  type="checkbox"
                  checked={newReminderEnabled}
                  onChange={(e) => setNewReminderEnabled(e.target.checked)}
                  className="ml-2 h-4 w-4 accent-sky-600"
                />
              </label>
              <div className="flex items-center gap-2">
                {newReminderEnabled && (
                  <input
                    type="time"
                    value={newReminderTime}
                    onChange={(e) => setNewReminderTime(e.target.value)}
                    aria-label={tr('Reminder time')}
                    className="min-h-10 rounded-xl border border-slate-200 bg-white px-2.5 font-mono text-xs dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                  />
                )}
                <button
                  type="button"
                  onClick={() => setShowAddOptions((v) => !v)}
                  className="inline-flex min-h-10 items-center gap-1 rounded-xl border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-[#0f172a] dark:text-slate-200"
                >
                  <span>{tr('More options')}</span>
                  {showAddOptions ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
                </button>
              </div>
            </div>

            {showAddOptions && (
              <div className="grid grid-cols-1 gap-2.5 rounded-xl border border-slate-200 bg-slate-50/50 p-3 text-xs sm:grid-cols-3 dark:border-white/[0.08] dark:bg-white/[0.02]">
                <label className="space-y-1">
                  <span className="text-slate-500 dark:text-slate-400">{tr('Category')}</span>
                  <select
                    value={newCat}
                    onChange={(e) => setNewCat(e.target.value as HabitItem['category'])}
                    className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                  >
                    <option value="Recovery">{tr('Recovery')}</option>
                    <option value="Focus">{tr('Focus')}</option>
                    <option value="Health">{tr('Health')}</option>
                    <option value="Discipline">{tr('Discipline')}</option>
                  </select>
                </label>
                <label className="space-y-1">
                  <span className="text-slate-500 dark:text-slate-400">{tr('Habit type')}</span>
                  <select
                    value={newMode}
                    onChange={(e) => setNewMode(e.target.value as HabitMode)}
                    className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                  >
                    <option value="build">{tr('Build')}</option>
                    <option value="quit">{tr('Quit / Abstain')}</option>
                    <option value="neutral">{tr('Neutral Track')}</option>
                  </select>
                </label>
                <label className="space-y-1">
                  <span className="text-slate-500 dark:text-slate-400">{tr('Time of day')}</span>
                  <select
                    value={newTimeOfDay}
                    onChange={(e) => setNewTimeOfDay(e.target.value as HabitTimeOfDay)}
                    className="min-h-10 w-full rounded-xl border border-slate-200 bg-white px-2.5 dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                  >
                    {HABIT_TIME_GROUPS.map((g) => (
                      <option key={g.id} value={g.id}>{tr(g.label)}</option>
                    ))}
                  </select>
                </label>
              </div>
            )}
          </form>
        </section>
      )}

      {/* TODAY — Time-of-day groups + drag reorder */}
      {viewMode === 'today' && (
        <div className="space-y-5">
          {HABIT_TIME_GROUPS.map((group) => {
            const list = activeHabits.filter((h) => (h.timeOfDay ?? 'anytime') === group.id);
            if (list.length === 0) return null;
            return (
              <section key={group.id} className="space-y-2.5">
                <div className="flex items-center justify-between px-1">
                  <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">
                    {tr(group.label)}
                  </h3>
                  <span className="font-mono text-xs tabular-nums text-slate-400">
                    {list.filter((h) => ['full', 'min', 'freeze'].includes(getHabitDayStatus(h, today))).length}/
                    {list.length}
                  </span>
                </div>
                <div className="space-y-2">{list.map(renderHabitRow)}</div>
              </section>
            );
          })}
          {activeHabits.length === 0 && (
            <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-white/[0.08] dark:bg-[#111926] dark:text-slate-400">
              {tr('Add your first habit above to begin building daily momentum.')}
            </div>
          )}

          {/* Habit Badges Strip */}
          <section className="rounded-xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]">
            <div className="mb-3 flex items-center gap-2 text-sm font-bold text-slate-900 dark:text-white">
              <Sparkles className="h-4 w-4 text-amber-500" />
              <span>{tr('Milestone badges')}</span>
            </div>
            <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-3 lg:grid-cols-6">
              {xpSummary.badges.map((b) => (
                <div
                  key={b.id}
                  className={`rounded-xl border p-3 ${
                    b.unlocked
                      ? 'border-emerald-200 bg-emerald-50/70 text-emerald-900 dark:border-emerald-500/30 dark:bg-emerald-500/10 dark:text-emerald-200'
                      : 'border-slate-200 bg-slate-50/60 text-slate-400 dark:border-white/[0.07] dark:bg-white/[0.02] dark:text-slate-500'
                  }`}
                >
                  <div className="text-xs font-bold">{tr(b.label)}</div>
                  <div className="mt-0.5 text-[11px] leading-snug">{tr(b.description)}</div>
                </div>
              ))}
            </div>
          </section>
        </div>
      )}

      {/* HEATMAP & ALL */}
      {viewMode === 'all' && (
        <section className="rounded-xl border border-slate-200 bg-white p-5 sm:p-6 dark:border-white/[0.08] dark:bg-[#111926]">
          <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                {tr('30-day habit strength heatmap')}
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {tr('Emerald for full, amber for minimum, sky for freeze. Click any cell to toggle.')}
              </p>
            </div>
            <span className="text-xs text-slate-500 dark:text-slate-400">
              {hoveredCell
                ? `${hoveredCell.habitTitle} on ${hoveredCell.date} (${hoveredCell.status})`
                : tr('Hover a square for details')}
            </span>
          </div>
          <div className="space-y-4 overflow-x-auto pb-2">
            {activeHabits.map((habit) => {
              const strength = computeHabitStrength(habit, today, state.habitSettings);
              const streak = computeHabitStreakWithPauses(habit, today, state.habitSettings);
              return (
                <div key={habit.id} className="min-w-[640px] space-y-1.5">
                  <div className="flex items-center justify-between text-xs">
                    <span className="font-semibold text-slate-900 dark:text-white">{habit.title}</span>
                    <span className="font-mono tabular-nums text-slate-600 dark:text-slate-300">
                      {streak}d streak, {strength}% {tr('strength')}
                    </span>
                  </div>
                  <div className="grid gap-1" style={{ gridTemplateColumns: 'repeat(30, minmax(0, 1fr))' }}>
                    {recent30Dates.map((dateIso) => {
                      const st = getHabitDayStatus(habit, dateIso);
                      const colorClass =
                        st === 'full'
                          ? 'bg-emerald-500'
                          : st === 'min'
                          ? 'bg-amber-500'
                          : st === 'freeze'
                          ? 'bg-sky-400'
                          : 'bg-slate-200 dark:bg-white/[0.08]';
                      return (
                        <button
                          key={dateIso}
                          type="button"
                          onClick={() =>
                            onUpdateState((prev) =>
                              upsertHabitLog(prev, habit.id, {
                                date: dateIso,
                                status: st === 'full' ? 'missed' : 'full',
                              })
                            )
                          }
                          onMouseEnter={() => setHoveredCell({ habitTitle: habit.title, date: dateIso, status: st })}
                          onMouseLeave={() => setHoveredCell(null)}
                          aria-label={`${habit.title} ${dateIso}: ${st}`}
                          className={`aspect-square w-full rounded-[5px] transition-transform hover:scale-110 ${colorClass} ${
                            dateIso === today ? 'ring-2 ring-sky-500 ring-offset-1 dark:ring-offset-[#111926]' : ''
                          }`}
                        />
                      );
                    })}
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* STACKS — Ordered Habit Stacks with Guided Step Timer */}
      {viewMode === 'stacks' && (
        <div className="space-y-5">
          <section className="rounded-xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]">
            <h3 className="mb-3 flex items-center gap-2 text-base font-bold text-slate-900 dark:text-white">
              <Layers className="h-4 w-4 text-sky-600" />
              <span>{tr('Create a guided habit stack')}</span>
            </h3>
            <form onSubmit={handleCreateStack} className="space-y-3">
              <div className="flex flex-wrap gap-2">
                <input
                  type="text"
                  value={newStackTitle}
                  onChange={(e) => setNewStackTitle(e.target.value)}
                  placeholder={tr('Stack title (e.g. Morning Launchpad)')}
                  className="min-h-10 min-w-0 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                />
                <select
                  value={newStackTime}
                  onChange={(e) => setNewStackTime(e.target.value as HabitTimeOfDay)}
                  className="min-h-10 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                >
                  {HABIT_TIME_GROUPS.map((g) => (
                    <option key={g.id} value={g.id}>{tr(g.label)}</option>
                  ))}
                </select>
                <button type="submit" className="btn-primary min-h-10 px-4 text-xs">
                  {tr('Save stack')}
                </button>
              </div>
              <div className="flex flex-wrap gap-2">
                {activeHabits.map((h) => {
                  const picked = newStackHabitIds.includes(h.id);
                  return (
                    <button
                      key={h.id}
                      type="button"
                      onClick={() =>
                        setNewStackHabitIds((prev) =>
                          prev.includes(h.id) ? prev.filter((id) => id !== h.id) : [...prev, h.id]
                        )
                      }
                      className={`rounded-lg border px-2.5 py-1.5 text-xs font-medium transition-colors ${
                        picked
                          ? 'border-sky-600 bg-sky-50 text-sky-800 dark:bg-sky-500/20 dark:text-sky-200'
                          : 'border-slate-200 text-slate-600 dark:border-white/10 dark:text-slate-300'
                      }`}
                    >
                      {picked ? `${newStackHabitIds.indexOf(h.id) + 1}. ` : ''}{h.title}
                    </button>
                  );
                })}
              </div>
            </form>
          </section>

          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            {(state.habitStacks ?? []).map((stack) => (
              <div
                key={stack.id}
                className="flex flex-col justify-between gap-4 rounded-xl border border-slate-200 bg-white p-5 dark:border-white/[0.08] dark:bg-[#111926]"
              >
                <div>
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="text-xs font-semibold uppercase tracking-wide text-slate-500 dark:text-slate-400">
                        {tr(stack.timeOfDay)}
                      </div>
                      <h4 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                        {stack.title}
                      </h4>
                    </div>
                    <button
                      type="button"
                      aria-label={tr('Delete stack')}
                      onClick={() =>
                        onUpdateState((prev) => ({
                          ...prev,
                          habitStacks: (prev.habitStacks ?? []).filter((s) => s.id !== stack.id),
                        }))
                      }
                      className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                  <ol className="mt-3 space-y-1.5 text-sm text-slate-700 dark:text-slate-300">
                    {stack.steps.map((step, i) => {
                      const h = state.habits.find((x) => x.id === step.habitId);
                      return (
                        <li key={`${stack.id}-${step.habitId}-${i}`} className="flex items-center justify-between gap-2">
                          <span className="truncate">
                            <span className="font-mono text-xs text-slate-400 mr-2">{i + 1}.</span>
                            {h?.title ?? tr('Deleted habit')}
                          </span>
                          <span className="font-mono text-xs text-slate-500 tabular-nums">
                            {Math.round(step.durationSeconds / 60)}m
                          </span>
                        </li>
                      );
                    })}
                  </ol>
                </div>
                <button
                  type="button"
                  onClick={() => startGuidedStack(stack)}
                  className="btn-primary min-h-10 w-full text-xs"
                >
                  <Play className="h-3.5 w-3.5" />
                  <span>{tr('Start guided stack timer')}</span>
                </button>
              </div>
            ))}
          </div>
          {(state.habitStacks ?? []).length === 0 && (
            <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-white/[0.08] dark:bg-[#111926] dark:text-slate-400">
              {tr('Chain habits into an ordered routine with a guided countdown timer.')}
            </div>
          )}
        </div>
      )}

      {/* ARCHIVED */}
      {viewMode === 'archived' && (
        <div className="space-y-2.5">
          {archivedHabits.length === 0 ? (
            <div className="rounded-xl border border-slate-200 bg-white p-10 text-center text-sm text-slate-500 dark:border-white/[0.08] dark:bg-[#111926]">
              {tr('No archived habits.')}
            </div>
          ) : (
            archivedHabits.map(renderHabitRow)
          )}
        </div>
      )}

      {/* HABIT DETAIL & LOG DRAWER */}
      <AnimatePresence>
        {selectedHabit && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setSelectedHabitId(null)}
            className="fixed inset-0 z-50 flex justify-end bg-slate-950/50 backdrop-blur-xs"
          >
            <motion.div
              initial={{ x: '100%' }}
              animate={{ x: 0 }}
              exit={{ x: '100%' }}
              transition={{ duration: 0.22, ease: EASE_SETTLE }}
              onClick={(e) => e.stopPropagation()}
              className="flex h-full w-full max-w-md flex-col border-l border-slate-200 bg-white dark:border-white/10 dark:bg-[#0f172a]"
            >
              <div className="flex shrink-0 items-start justify-between gap-2 border-b border-slate-200 px-6 py-4 dark:border-white/10">
                <div>
                  <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                    {selectedHabit.title}
                  </h3>
                  <p className="font-mono text-xs text-slate-500 tabular-nums dark:text-slate-400">
                    {computeHabitStreakWithPauses(selectedHabit, today, state.habitSettings)}d streak,{' '}
                    {computeHabitStrength(selectedHabit, today, state.habitSettings)}% strength
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setSelectedHabitId(null)}
                  aria-label={tr('Close drawer')}
                  className="inline-flex h-10 w-10 items-center justify-center rounded-xl text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="flex-1 space-y-5 overflow-y-auto px-6 py-5 text-sm">
                {/* Subhabits (daily reset, per-day history, auto-complete parent) */}
                <div className="space-y-2.5 rounded-2xl border border-slate-200 bg-slate-50/70 p-4 text-xs dark:border-white/[0.08] dark:bg-white/[0.03]">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold text-slate-800 dark:text-slate-100">
                      {tr('Subhabits')}
                    </span>
                    <span className="font-mono text-[11px] tabular-nums text-slate-500 dark:text-slate-400">
                      {getSubHabitProgress(selectedHabit, today).done}/
                      {getSubHabitProgress(selectedHabit, today).total} {tr('today')}
                    </span>
                  </div>
                  <p className="text-[11px] text-slate-500 dark:text-slate-400">
                    {tr('Checkmarks reset daily and keep history. Completing all steps completes this habit.')}
                  </p>
                  <div className="space-y-1.5">
                    {[...(selectedHabit.subHabits ?? [])]
                      .sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999))
                      .map((sh) => {
                        const checked = isSubHabitDoneOn(sh, today);
                        return (
                          <div
                            key={sh.id}
                            draggable
                            onDragStart={() => setDraggingSubHabitId(sh.id)}
                            onDragOver={(e) => e.preventDefault()}
                            onDrop={() => handleDropReorderSubHabit(selectedHabit, sh.id)}
                            className={`flex items-start gap-2 rounded-xl border border-slate-200 bg-white p-2 dark:border-white/10 dark:bg-[#0f172a] ${
                              draggingSubHabitId === sh.id ? 'opacity-50' : ''
                            }`}
                          >
                            <GripVertical className="mt-1 h-4 w-4 shrink-0 cursor-grab text-slate-300 dark:text-slate-600" aria-hidden="true" />
                            <button
                              type="button"
                              onClick={() => handleToggleSubHabit(selectedHabit.id, sh.id)}
                              aria-label={checked ? tr('Uncheck subhabit') : tr('Check subhabit')}
                              className={`mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-md border ${
                                checked
                                  ? 'border-emerald-600 bg-emerald-600 text-white'
                                  : 'border-slate-300 dark:border-white/25'
                              }`}
                            >
                              {checked && <Check className="h-3 w-3" />}
                            </button>
                            {editingSubHabitId === sh.id ? (
                              <div className="flex-1 space-y-1.5">
                                <input
                                  type="text"
                                  autoFocus
                                  value={editingSubHabitTitle}
                                  onChange={(e) => setEditingSubHabitTitle(e.target.value)}
                                  autoCapitalize="sentences"
                                  onKeyDown={(e) => {
                                    if (e.key === 'Enter') {
                                      e.preventDefault();
                                      handleCommitSubHabitEdit(selectedHabit.id, sh.id);
                                    } else if (e.key === 'Escape') {
                                      setEditingSubHabitId(null);
                                    }
                                  }}
                                  className="min-h-8 w-full rounded-lg border border-sky-500 bg-white px-2 text-xs text-slate-900 dark:bg-[#0b1220] dark:text-white"
                                />
                                <input
                                  type="text"
                                  value={editingSubHabitNote}
                                  onChange={(e) => setEditingSubHabitNote(e.target.value)}
                                  placeholder={tr('Optional note')}
                                  onKeyDown={(e) => {
                                    if (e.key === 'Enter') {
                                      e.preventDefault();
                                      handleCommitSubHabitEdit(selectedHabit.id, sh.id);
                                    } else if (e.key === 'Escape') {
                                      setEditingSubHabitId(null);
                                    }
                                  }}
                                  className="min-h-8 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 text-[11px] text-slate-700 dark:border-white/10 dark:bg-white/[0.05] dark:text-slate-200"
                                />
                                <div className="flex justify-end gap-1.5">
                                  <button
                                    type="button"
                                    onClick={() => setEditingSubHabitId(null)}
                                    className="rounded-md px-2 py-1 text-[11px] text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10"
                                  >
                                    {tr('Cancel')}
                                  </button>
                                  <button
                                    type="button"
                                    onClick={() => handleCommitSubHabitEdit(selectedHabit.id, sh.id)}
                                    className="rounded-md bg-sky-600 px-2 py-1 text-[11px] font-semibold text-white"
                                  >
                                    {tr('Save')}
                                  </button>
                                </div>
                              </div>
                            ) : (
                              <button
                                type="button"
                                onClick={() => {
                                  setEditingSubHabitId(sh.id);
                                  setEditingSubHabitTitle(sh.title);
                                  setEditingSubHabitNote(sh.note ?? '');
                                }}
                                title={tr('Tap to edit subhabit')}
                                className="min-w-0 flex-1 text-start"
                              >
                                <span
                                  className={`block font-medium ${
                                    checked
                                      ? 'line-through text-slate-400 dark:text-slate-500'
                                      : 'text-slate-800 dark:text-slate-100'
                                  }`}
                                >
                                  {sh.title}
                                </span>
                                {sh.note && (
                                  <span className="block text-[11px] text-slate-500 dark:text-slate-400">
                                    {sh.note}
                                  </span>
                                )}
                                {(sh.doneDates ?? []).length > 0 && (
                                  <span className="font-mono text-[10px] tabular-nums text-slate-400">
                                    {tr('{n} days logged', { n: sh.doneDates.length })}
                                  </span>
                                )}
                              </button>
                            )}
                            <button
                              type="button"
                              onClick={() => handleDeleteSubHabit(selectedHabit.id, sh.id)}
                              aria-label={tr('Delete subhabit')}
                              className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-slate-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                            </button>
                          </div>
                        );
                      })}
                  </div>
                  <div className="space-y-1.5 pt-1">
                    <div className="flex gap-2">
                      <input
                        ref={subHabitInputRef}
                        type="text"
                        value={newSubHabitTitle}
                        onChange={(e) => setNewSubHabitTitle(e.target.value)}
                        autoCapitalize="sentences"
                        enterKeyHint="done"
                        onKeyDown={(e) => {
                          if (e.key === 'Enter') {
                            e.preventDefault();
                            handleAddSubHabit(selectedHabit.id);
                          }
                        }}
                        placeholder={tr('Add subhabit (Enter to add another)')}
                        className="min-h-10 flex-1 rounded-xl border border-slate-200 bg-white px-3 text-xs dark:border-white/10 dark:bg-[#0f172a] dark:text-white"
                      />
                      <button
                        type="button"
                        onClick={() => handleAddSubHabit(selectedHabit.id)}
                        className="min-h-10 rounded-xl bg-sky-600 px-3.5 text-xs font-semibold text-white hover:bg-sky-700"
                      >
                        {tr('Add')}
                      </button>
                    </div>
                    <input
                      type="text"
                      value={newSubHabitNote}
                      onChange={(e) => setNewSubHabitNote(e.target.value)}
                      autoCapitalize="sentences"
                      onKeyDown={(e) => {
                        if (e.key === 'Enter') {
                          e.preventDefault();
                          handleAddSubHabit(selectedHabit.id);
                        }
                      }}
                      placeholder={tr('Optional note for this step')}
                      className="min-h-9 w-full rounded-xl border border-slate-200 bg-white px-3 text-[11px] dark:border-white/10 dark:bg-[#0f172a] dark:text-slate-200"
                    />
                  </div>
                </div>

                {/* Today's Check-In & Reflection */}
                <div className="space-y-3 rounded-2xl border border-slate-200 bg-slate-50/70 p-4 dark:border-white/[0.08] dark:bg-white/[0.03]">
                  <div className="text-xs font-semibold text-slate-700 dark:text-slate-200">
                    {tr('Log for')} {today}
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    {(['full', 'min', 'missed'] as HabitLogStatus[]).map((st) => (
                      <button
                        key={st}
                        type="button"
                        onClick={() => setDraftStatus(st)}
                        className={`min-h-10 rounded-lg border text-xs font-semibold capitalize ${
                          draftStatus === st
                            ? 'border-sky-600 bg-sky-600 text-white'
                            : 'border-slate-200 text-slate-700 dark:border-white/10 dark:text-slate-300'
                        }`}
                      >
                        {st === 'min' ? tr('Minimum') : tr(st)}
                      </button>
                    ))}
                  </div>
                  {selectedHabit.targetType && selectedHabit.targetType !== 'boolean' && (
                    <label className="block space-y-1 text-xs">
                      <span className="text-slate-600 dark:text-slate-400">
                        {tr('Value')} ({selectedHabit.targetUnit ?? 'units'})
                      </span>
                      <input
                        type="number"
                        min={0}
                        value={draftValue}
                        onChange={(e) => setDraftValue(e.target.value)}
                        className="min-h-10 w-full rounded-lg border border-slate-200 bg-slate-50 px-3 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                    </label>
                  )}
                  <div className="flex flex-wrap gap-1.5">
                    {MOOD_OPTIONS.map((m) => (
                      <button
                        key={m}
                        type="button"
                        onClick={() => setDraftMood(draftMood === m ? '' : m)}
                        className={`rounded-lg border px-2.5 py-1 text-xs capitalize ${
                          draftMood === m
                            ? 'border-emerald-600 bg-emerald-50 text-emerald-800 dark:bg-emerald-500/20 dark:text-emerald-200'
                            : 'border-slate-200 text-slate-500 dark:border-white/10 dark:text-slate-400'
                        }`}
                      >
                        {tr(m)}
                      </button>
                    ))}
                  </div>
                  <input
                    type="text"
                    value={draftTrigger}
                    onChange={(e) => setDraftTrigger(e.target.value)}
                    placeholder={tr('Trigger / context (optional)')}
                    className="min-h-10 w-full rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                  />
                  <textarea
                    rows={2}
                    value={draftNote}
                    onChange={(e) => setDraftNote(e.target.value)}
                    placeholder={tr('Quick reflection note...')}
                    className="w-full rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      onUpdateState((prev) =>
                        upsertHabitLog(prev, selectedHabit.id, {
                          date: today,
                          status: draftStatus,
                          value: selectedHabit.targetType && selectedHabit.targetType !== 'boolean' ? Number(draftValue) || 0 : undefined,
                          mood: draftMood || undefined,
                          trigger: draftTrigger,
                          note: draftNote,
                        })
                      );
                      onNotify(tr('Check-in saved.'));
                    }}
                    className="btn-primary min-h-10 w-full text-xs"
                  >
                    {tr('Save check-in')}
                  </button>
                </div>

                {/* Schedule, Focus Link, Icon & Accent */}
                <div className="space-y-3 border-t border-slate-200 pt-4 dark:border-white/10">
                  <button
                    type="button"
                    onClick={() => setShowDrawerAdvanced((v) => !v)}
                    className="flex min-h-10 w-full items-center justify-between rounded-xl border border-slate-200 bg-slate-50 px-3.5 text-xs font-semibold text-slate-700 hover:bg-slate-100 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200"
                  >
                    <span>{tr('Schedule and advanced settings')}</span>
                    {showDrawerAdvanced ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
                  </button>
                  {showDrawerAdvanced && (
                    <div className="space-y-3 pt-1">
                  <div className="grid grid-cols-2 gap-2 text-xs">
                    <label className="space-y-1">
                      <span className="text-slate-500">{tr('Time of day')}</span>
                      <select
                        value={selectedHabit.timeOfDay ?? 'anytime'}
                        onChange={(e) => updateSelectedHabit({ timeOfDay: e.target.value as HabitTimeOfDay })}
                        className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      >
                        {HABIT_TIME_GROUPS.map((g) => (
                          <option key={g.id} value={g.id}>{tr(g.label)}</option>
                        ))}
                      </select>
                    </label>
                    <label className="space-y-1">
                      <span className="text-slate-500">{tr('Short icon/glyph')}</span>
                      <input
                        type="text"
                        maxLength={2}
                        value={selectedHabit.icon ?? ''}
                        onChange={(e) => updateSelectedHabit({ icon: e.target.value })}
                        placeholder="R"
                        className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                    </label>
                    <label className="space-y-1">
                      <span className="text-slate-500">{tr('Schedule rule')}</span>
                      <select
                        value={selectedHabit.scheduleType ?? 'daily'}
                        onChange={(e) => updateSelectedHabit({ scheduleType: e.target.value as HabitScheduleType })}
                        className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      >
                        <option value="daily">{tr('Every day')}</option>
                        <option value="weekdays">{tr('Specific weekdays')}</option>
                        <option value="weekly_count">{tr('X times / week')}</option>
                        <option value="interval">{tr('Every N days')}</option>
                      </select>
                    </label>
                    {selectedHabit.scheduleType === 'weekly_count' && (
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Times per week')}</span>
                        <input
                          type="number"
                          min={1}
                          max={7}
                          value={selectedHabit.weeklyTarget ?? 4}
                          onChange={(e) => updateSelectedHabit({ weeklyTarget: Math.max(1, Math.min(7, Number(e.target.value) || 1)) })}
                          className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    )}
                    {selectedHabit.scheduleType === 'interval' && (
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Every N days')}</span>
                        <input
                          type="number"
                          min={2}
                          max={30}
                          value={selectedHabit.intervalDays ?? 2}
                          onChange={(e) => updateSelectedHabit({ intervalDays: Math.max(2, Math.min(30, Number(e.target.value) || 2)) })}
                          className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    )}
                    {selectedHabit.targetType && selectedHabit.targetType !== 'boolean' && (
                      <label className="space-y-1">
                        <span className="text-slate-500">{tr('Minimum target')}</span>
                        <input
                          type="number"
                          min={1}
                          value={selectedHabit.minTargetValue ?? 1}
                          onChange={(e) => updateSelectedHabit({ minTargetValue: Math.max(1, Number(e.target.value) || 1) })}
                          className="min-h-9 w-full rounded-lg border border-slate-200 bg-slate-50 px-2 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    )}
                  </div>

                  {/* Weekday selector */}
                  {(selectedHabit.scheduleType ?? 'daily') === 'weekdays' && (
                    <div className="flex gap-1.5">
                      {WEEKDAY_LABELS.map((label, idx) => {
                        const active = (selectedHabit.scheduleWeekdays ?? [1, 2, 3, 4, 5]).includes(idx);
                        return (
                          <button
                            key={label}
                            type="button"
                            onClick={() => {
                              const cur = selectedHabit.scheduleWeekdays ?? [1, 2, 3, 4, 5];
                              const next = cur.includes(idx) ? cur.filter((d) => d !== idx) : [...cur, idx].sort();
                              updateSelectedHabit({ scheduleWeekdays: next });
                            }}
                            className={`h-8 flex-1 rounded-lg border text-xs font-semibold ${
                              active
                                ? 'border-sky-600 bg-sky-600 text-white'
                                : 'border-slate-200 text-slate-500 dark:border-white/10'
                            }`}
                          >
                            {label}
                          </button>
                        );
                      })}
                    </div>
                  )}

                  {/* Accent swatches */}
                  <div className="flex items-center gap-2">
                    {ACCENT_SWATCHES.map((sw) => (
                      <button
                        key={sw.id}
                        type="button"
                        aria-label={sw.label}
                        onClick={() => updateSelectedHabit({ accentColor: sw.hex })}
                        className={`h-7 w-7 rounded-full border-2 ${
                          (selectedHabit.accentColor ?? '#0284c7') === sw.hex
                            ? 'border-slate-900 dark:border-white'
                            : 'border-transparent'
                        }`}
                        style={{ backgroundColor: sw.hex }}
                      />
                    ))}
                  </div>

                  {/* Tags */}
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={draftTags}
                      onChange={(e) => setDraftTags(e.target.value)}
                      onBlur={() =>
                        updateSelectedHabit({
                          tags: draftTags
                            .split(',')
                            .map((t) => t.trim().toLowerCase().replace(/^#/, ''))
                            .filter(Boolean)
                            .slice(0, 8),
                        })
                      }
                      placeholder={tr('Tags separated by commas')}
                      className="min-h-9 flex-1 rounded-lg border border-slate-200 bg-slate-50 px-3 text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                    />
                  </div>

                  {/* Multi-time smart reminders */}
                  <div className="space-y-2">
                    <div className="text-xs font-semibold text-slate-600 dark:text-slate-400">
                      {tr('Smart daily reminders (auto-skip if done)')}
                    </div>
                    <div className="flex flex-wrap gap-1.5">
                      {(selectedHabit.reminderTimes ?? []).map((tm) => (
                        <button
                          key={tm}
                          type="button"
                          onClick={() =>
                            updateSelectedHabit({
                              reminderTimes: (selectedHabit.reminderTimes ?? []).filter((r) => r !== tm),
                            })
                          }
                          className="inline-flex items-center gap-1 rounded-lg border border-slate-200 px-2 py-1 font-mono text-xs dark:border-white/15"
                        >
                          {tm} <X className="h-3 w-3" />
                        </button>
                      ))}
                    </div>
                    <div className="flex gap-2">
                      <input
                        type="time"
                        value={draftReminderTime}
                        onChange={(e) => setDraftReminderTime(e.target.value)}
                        className="min-h-9 rounded-lg border border-slate-200 bg-slate-50 px-2 font-mono text-xs dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                      />
                      <button
                        type="button"
                        onClick={() => {
                          const existing = selectedHabit.reminderTimes ?? [];
                          if (!existing.includes(draftReminderTime) && existing.length < 6) {
                            updateSelectedHabit({ reminderTimes: [...existing, draftReminderTime].sort() });
                          }
                        }}
                        className="rounded-lg border border-slate-200 px-3 text-xs font-semibold dark:border-white/15"
                      >
                        {tr('Add time')}
                      </button>
                    </div>
                  </div>

                  {/* Focus Timer auto-complete link */}
                  <div className="space-y-2 rounded-lg border border-slate-200 p-3 text-xs dark:border-white/10">
                    <label className="flex items-center justify-between gap-2">
                      <span>{tr('Auto-complete after Focus session')}</span>
                      <input
                        type="checkbox"
                        checked={Boolean(selectedHabit.autoCompleteOnFocus)}
                        onChange={(e) => updateSelectedHabit({ autoCompleteOnFocus: e.target.checked })}
                        className="h-4 w-4 accent-sky-600"
                      />
                    </label>
                    {selectedHabit.autoCompleteOnFocus && (
                      <label className="flex items-center justify-between gap-2 text-slate-500">
                        <span>{tr('Min focus minutes')}</span>
                        <input
                          type="number"
                          min={1}
                          max={240}
                          value={selectedHabit.linkedFocusMinutes ?? 25}
                          onChange={(e) => updateSelectedHabit({ linkedFocusMinutes: Math.max(1, Math.min(240, Number(e.target.value) || 25)) })}
                          className="h-8 w-20 rounded border border-slate-200 bg-slate-50 px-2 font-mono tabular-nums dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
                        />
                      </label>
                    )}
                  </div>
                    </div>
                  )}
                </div>

                {/* Recent Relapse Logs (for Quit habits) */}
                {(selectedHabit.relapseLogs ?? []).length > 0 && (
                  <div className="space-y-2 border-t border-slate-200 pt-4 dark:border-white/10">
                    <div className="text-xs font-bold uppercase tracking-wider text-rose-600">
                      {tr('Relapse reflection log')}
                    </div>
                    {(selectedHabit.relapseLogs ?? []).slice(0, 5).map((r) => (
                      <div key={r.id} className="rounded-lg border border-rose-200/70 bg-rose-50/50 p-2.5 text-xs dark:border-rose-500/25 dark:bg-rose-500/10">
                        <div className="flex justify-between font-semibold">
                          <span>{r.trigger}</span>
                          <span className="font-mono text-slate-500">{r.date}</span>
                        </div>
                        {r.note && <p className="mt-0.5 text-slate-600 dark:text-slate-300">{r.note}</p>}
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="flex shrink-0 items-center justify-between gap-2 border-t border-slate-200 bg-white px-6 py-4 dark:border-white/10 dark:bg-[#0f172a]">
                <button
                  type="button"
                  onClick={() => {
                    const prevVal = Boolean(selectedHabit.archived);
                    const id = selectedHabit.id;
                    updateSelectedHabit({ archived: !prevVal });
                    setSelectedHabitId(null);
                    onNotify(prevVal ? tr('Habit restored.') : tr('Habit archived.'), () =>
                      onUpdateState((prev) => ({
                        ...prev,
                        habits: prev.habits.map((h) => (h.id === id ? { ...h, archived: prevVal } : h)),
                      }))
                    );
                  }}
                  className="inline-flex min-h-11 items-center gap-1.5 rounded-xl border border-slate-200 px-3.5 text-xs font-semibold text-slate-700 dark:border-white/15 dark:text-slate-200"
                >
                  <Archive className="h-3.5 w-3.5" />
                  <span>{selectedHabit.archived ? tr('Restore') : tr('Archive')}</span>
                </button>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => requestDeleteHabit(selectedHabit)}
                    className="inline-flex min-h-11 items-center gap-1.5 rounded-xl bg-red-50 px-3.5 text-xs font-semibold text-red-700 hover:bg-red-100 dark:bg-red-950/50 dark:text-red-300"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    <span>{tr('Delete')}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => setSelectedHabitId(null)}
                    className="btn-primary min-h-11 px-4 text-xs"
                  >
                    {tr('Done')}
                  </button>
                </div>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Safe Delete Confirmation Modal for Habits with Subhabits */}
      <AnimatePresence>
        {pendingDeleteHabitId && (() => {
          const target = state.habits.find((h) => h.id === pendingDeleteHabitId);
          if (!target) return null;
          const count = (target.subHabits ?? []).length;
          return (
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setPendingDeleteHabitId(null)}
              className="fixed inset-0 z-[60] flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs"
            >
              <motion.div
                initial={{ scale: 0.96, opacity: 0 }}
                animate={{ scale: 1, opacity: 1 }}
                exit={{ scale: 0.96, opacity: 0 }}
                onClick={(e) => e.stopPropagation()}
                role="alertdialog"
                aria-modal="true"
                className="w-full max-w-sm space-y-4 rounded-2xl border border-slate-200 bg-white p-6 dark:border-white/10 dark:bg-[#0f172a]"
              >
                <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                  {count === 1
                    ? tr('Delete habit and 1 subhabit?')
                    : tr('Delete habit and {n} subhabits?', { n: count })}
                </h3>
                <p className="text-xs text-slate-600 dark:text-slate-300">
                  {tr('You can undo immediately after deleting.')}
                </p>
                <div className="flex justify-end gap-2">
                  <button
                    type="button"
                    onClick={() => setPendingDeleteHabitId(null)}
                    className="btn-quiet min-h-10 px-4 text-xs"
                  >
                    {tr('Cancel')}
                  </button>
                  <button
                    type="button"
                    onClick={() => executeDeleteHabit(target)}
                    className="inline-flex min-h-10 items-center gap-1.5 rounded-xl bg-red-600 px-4 text-xs font-semibold text-white hover:bg-red-700"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    <span>{tr('Delete all')}</span>
                  </button>
                </div>
              </motion.div>
            </motion.div>
          );
        })()}
      </AnimatePresence>

      {/* RELAPSE LOG MODAL */}
      <AnimatePresence>
        {relapseHabitId && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            onClick={() => setRelapseHabitId(null)}
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-xs"
          >
            <motion.div
              initial={{ scale: 0.96, opacity: 0 }}
              animate={{ scale: 1, opacity: 1 }}
              exit={{ scale: 0.96, opacity: 0 }}
              transition={SPRING_MODAL}
              onClick={(e) => e.stopPropagation()}
              className="w-full max-w-md space-y-4 rounded-2xl border border-slate-200 bg-white p-6 dark:border-white/10 dark:bg-[#0f172a]"
            >
              <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                {tr('Log relapse & learn')}
              </h3>
              <input
                type="text"
                value={relapseTrigger}
                onChange={(e) => setRelapseTrigger(e.target.value)}
                placeholder={tr('Trigger (e.g. Stress after work)')}
                className="min-h-10 w-full rounded-lg border border-slate-200 bg-slate-50 px-3 text-sm dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
              <textarea
                rows={3}
                value={relapseNote}
                onChange={(e) => setRelapseNote(e.target.value)}
                placeholder={tr('What will help next time?')}
                className="w-full rounded-lg border border-slate-200 bg-slate-50 p-3 text-sm dark:border-white/10 dark:bg-white/[0.05] dark:text-white"
              />
              <div className="flex justify-end gap-2">
                <button type="button" onClick={() => setRelapseHabitId(null)} className="btn-quiet min-h-10 px-4 text-xs">
                  {tr('Cancel')}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    onUpdateState((prev) => logHabitRelapse(prev, relapseHabitId, relapseTrigger, relapseNote, today));
                    setRelapseHabitId(null);
                    onNotify(tr('Relapse reflection saved.'));
                  }}
                  className="btn-primary min-h-10 px-4 text-xs"
                >
                  {tr('Save')}
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* GUIDED HABIT STACK TIMER MODAL */}
      <AnimatePresence>
        {activeStack && (
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            className="fixed inset-0 z-50 flex items-center justify-center bg-[#070d16]/95 p-6 text-white"
          >
            <div className="w-full max-w-md space-y-6 text-center">
              <div className="text-xs font-semibold text-sky-400">
                {activeStack.title} ({stackStepIdx + 1}/{activeStack.steps.length})
              </div>
              <h3 className="font-display text-3xl font-bold">
                {state.habits.find((h) => h.id === activeStack.steps[stackStepIdx]?.habitId)?.title ?? tr('Step')}
              </h3>
              <div className="font-mono text-6xl font-bold tabular-nums">
                {formatCountdown(stackSecLeft)}
              </div>
              <div className="flex items-center justify-center gap-3">
                <button
                  type="button"
                  onClick={() => setStackRunning((r) => !r)}
                  className="inline-flex min-h-12 items-center gap-2 rounded-xl bg-white/10 px-5 text-sm font-semibold hover:bg-white/20"
                >
                  {stackRunning ? <Pause className="h-4 w-4" /> : <Play className="h-4 w-4" />}
                  <span>{stackRunning ? tr('Pause') : tr('Resume')}</span>
                </button>
                <button
                  type="button"
                  onClick={completeStackStepAndAdvance}
                  className="inline-flex min-h-12 items-center gap-2 rounded-xl bg-emerald-600 px-6 text-sm font-semibold hover:bg-emerald-500"
                >
                  <Check className="h-4 w-4" />
                  <span>{stackStepIdx + 1 < activeStack.steps.length ? tr('Done & Next') : tr('Finish Stack')}</span>
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setStackRunning(false);
                    setActiveStack(null);
                  }}
                  aria-label={tr('Close')}
                  className="inline-flex h-12 w-12 items-center justify-center rounded-xl bg-white/10 hover:bg-white/20"
                >
                  <RotateCcw className="h-4 w-4" />
                </button>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
