import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Check,
  Copy,
  Shield,
  ShieldCheck,
  Terminal,
  TrendingUp,
  X,
} from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import {
  DEVICE_OWNER_ADB_COMMAND,
  TUTORIAL_ADB_STEPS,
  TUTORIAL_COOLDOWN_OPTIONS,
  TUTORIAL_SHIELD_ITEMS,
  TutorialAdbMethod,
  TutorialStepId,
  WORKSPACE_TUTORIAL_STEPS,
  WorkspaceDestination,
  clampTutorialStep,
  computeCompletionPercent,
  computeTutorialProgressPercent,
} from '../utils/workspaceTutorial';
import { EASE_SETTLE, SPRING_MODAL } from './MotionPrimitives';

interface WorkspaceTutorialModalProps {
  open: boolean;
  onComplete: () => void;
  onDismiss?: () => void;
  onNavigateSection?: (section: WorkspaceDestination) => void;
}

const STEP_ICON: Record<TutorialStepId, typeof TrendingUp> = {
  growth: TrendingUp,
  notes: BookOpen,
  policy: ShieldCheck,
  adb: Terminal,
  privacy: Shield,
};

const SAMPLE_HABITS = [
  { id: 'morning', label: 'No phone for first 30 min', slot: 'Morning' },
  { id: 'focus', label: '45 min deep work block', slot: 'Afternoon' },
  { id: 'read', label: 'Read 20 pages offline', slot: 'Evening' },
] as const;

const SAMPLE_NOTE_ITEMS = [
  { id: 'n1', label: 'Plug phone in outside the bedroom' },
  { id: 'n2', label: 'Review tomorrow’s top 2 tasks' },
  { id: 'n3', label: 'Log one urge victory before sleep' },
] as const;

const DESTINATIONS: readonly {
  id: WorkspaceDestination;
  label: string;
  detail: string;
  Icon: typeof TrendingUp;
}[] = [
  { id: 'growth', label: 'Growth Studio', detail: 'Streaks, habits & goals', Icon: TrendingUp },
  { id: 'notes', label: 'Rich Notes', detail: 'Routines & checklists', Icon: BookOpen },
  { id: 'policy', label: 'Policy Simulator', detail: 'Shields & allowlist', Icon: ShieldCheck },
  { id: 'adb', label: 'ADB Setup', detail: 'Activate on Android', Icon: Terminal },
];

export const WorkspaceTutorialModal: React.FC<WorkspaceTutorialModalProps> = ({
  open,
  onComplete,
  onDismiss,
  onNavigateSection,
}) => {
  const { tr } = useI18n();
  const handleDismiss = onDismiss ?? onComplete;
  const dialogRef = useRef<HTMLDivElement | null>(null);
  const [stepIndex, setStepIndex] = useState(0);
  const [visitedMax, setVisitedMax] = useState(0);

  // Interactive micro-simulation state for each step
  const [checkedHabits, setCheckedHabits] = useState<string[]>(['morning']);
  const [previewStreak, setPreviewStreak] = useState(7);
  const [checkedNotes, setCheckedNotes] = useState<string[]>(['n1']);
  const [privacyOpen, setPrivacyOpen] = useState(false);
  const [activeShields, setActiveShields] = useState<string[]>(['dns', 'safesearch', 'shorts']);
  const [cooldownId, setCooldownId] = useState<string>('24h');
  const [adbMethod, setAdbMethod] = useState<TutorialAdbMethod>('ladb');
  const [copiedCmd, setCopiedCmd] = useState(false);
  const [selectedDest, setSelectedDest] = useState<WorkspaceDestination>('growth');

  useEffect(() => {
    if (open) {
      setStepIndex(0);
      setVisitedMax(0);
      setCopiedCmd(false);
    }
  }, [open]);

  useDialogFocusTrap(open, dialogRef, handleDismiss);

  const safeIndex = clampTutorialStep(stepIndex, WORKSPACE_TUTORIAL_STEPS.length);
  const step = WORKSPACE_TUTORIAL_STEPS[safeIndex];
  const isFirst = safeIndex === 0;
  const isLast = safeIndex === WORKSPACE_TUTORIAL_STEPS.length - 1;
  const progressPct = computeTutorialProgressPercent(safeIndex, WORKSPACE_TUTORIAL_STEPS.length);

  const goToStep = useCallback((next: number) => {
    const clamped = clampTutorialStep(next, WORKSPACE_TUTORIAL_STEPS.length);
    setStepIndex(clamped);
    setVisitedMax((prev) => Math.max(prev, clamped));
  }, []);

  const handleNext = useCallback(() => {
    if (isLast) {
      if (onNavigateSection) {
        onNavigateSection(selectedDest);
      }
      onComplete();
      return;
    }
    goToStep(safeIndex + 1);
  }, [goToStep, isLast, onComplete, onNavigateSection, safeIndex, selectedDest]);

  const handleBack = useCallback(() => {
    goToStep(safeIndex - 1);
  }, [goToStep, safeIndex]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      const target = event.target as HTMLElement | null;
      const tag = target?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;
      if (event.key === 'ArrowRight') {
        event.preventDefault();
        goToStep(safeIndex + 1);
      } else if (event.key === 'ArrowLeft') {
        event.preventDefault();
        goToStep(safeIndex - 1);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [goToStep, open, safeIndex]);

  const toggleItem = (list: string[], id: string) =>
    list.includes(id) ? list.filter((x) => x !== id) : [...list, id];

  const handleCopyCommand = async () => {
    try {
      await navigator.clipboard.writeText(DEVICE_OWNER_ADB_COMMAND);
      setCopiedCmd(true);
      window.setTimeout(() => setCopiedCmd(false), 1800);
    } catch {
      setCopiedCmd(false);
    }
  };

  const renderInteractiveStage = () => {
    if (step.id === 'growth') {
      const pct = computeCompletionPercent(checkedHabits.length, SAMPLE_HABITS.length);
      const radius = 34;
      const circumference = 2 * Math.PI * radius;
      const dashOffset = circumference * (1 - pct / 100);

      return (
        <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 sm:p-5 dark:border-white/10 dark:bg-white/[0.03]">
          <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-center gap-4">
              <div className="relative h-20 w-20 shrink-0">
                <svg className="h-20 w-20 -rotate-90" viewBox="0 0 80 80" aria-hidden="true">
                  <circle
                    cx="40"
                    cy="40"
                    r={radius}
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="6"
                    className="text-slate-200 dark:text-white/10"
                  />
                  <circle
                    cx="40"
                    cy="40"
                    r={radius}
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="6"
                    strokeLinecap="round"
                    strokeDasharray={circumference}
                    strokeDashoffset={dashOffset}
                    className="text-sky-600 transition-[stroke-dashoffset] duration-300 dark:text-sky-400"
                  />
                </svg>
                <span className="font-mono absolute inset-0 flex items-center justify-center text-sm font-bold text-slate-900 tabular-nums dark:text-white">
                  {pct}%
                </span>
              </div>
              <div>
                <p className="text-xs text-slate-600 dark:text-slate-400">{tr('Sample daily streak')}</p>
                <p className="font-display mt-0.5 text-2xl font-bold tracking-tight text-slate-900 tabular-nums dark:text-white">
                  {previewStreak} {tr('days clean')}
                </p>
                <p className="font-mono mt-0.5 text-[11px] text-slate-600 tabular-nums dark:text-slate-400">
                  {checkedHabits.length} / {SAMPLE_HABITS.length} {tr('habits done')}
                </p>
              </div>
            </div>

            <button
              type="button"
              data-testid="tutorial-preview-log-day"
              onClick={() => setPreviewStreak((d) => d + 1)}
              className="btn-quiet min-h-10 shrink-0 px-4 text-xs whitespace-nowrap"
            >
              +1 {tr('Clean day')}
            </button>
          </div>

          <div className="mt-4 divide-y divide-slate-200/80 border-t border-slate-200/80 dark:divide-white/10 dark:border-white/10">
            {SAMPLE_HABITS.map((habit) => {
              const done = checkedHabits.includes(habit.id);
              return (
                <button
                  key={habit.id}
                  type="button"
                  onClick={() => setCheckedHabits((prev) => toggleItem(prev, habit.id))}
                  aria-pressed={done}
                  className="flex min-h-11 w-full items-center justify-between gap-3 py-2.5 text-start transition-colors hover:text-sky-700 dark:hover:text-sky-300"
                >
                  <span className="flex items-center gap-3 min-w-0">
                    <span
                      className={`inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-md border transition-colors ${
                        done
                          ? 'border-sky-600 bg-sky-600 text-white dark:border-sky-400 dark:bg-sky-400 dark:text-slate-950'
                          : 'border-slate-300 bg-white dark:border-white/25 dark:bg-transparent'
                      }`}
                    >
                      {done && <Check className="h-3 w-3" aria-hidden="true" />}
                    </span>
                    <span
                      className={`truncate text-sm ${
                        done
                          ? 'text-slate-500 line-through dark:text-slate-400'
                          : 'font-medium text-slate-900 dark:text-slate-100'
                      }`}
                    >
                      {tr(habit.label)}
                    </span>
                  </span>
                  <span className="shrink-0 text-xs text-slate-500 dark:text-slate-400">
                    {tr(habit.slot)}
                  </span>
                </button>
              );
            })}
          </div>
        </div>
      );
    }

    if (step.id === 'notes') {
      return (
        <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 sm:p-5 dark:border-white/10 dark:bg-white/[0.03]">
          <div className="flex items-center justify-between gap-2 border-b border-slate-200/80 pb-3 dark:border-white/10">
            <div>
              <p className="font-display text-sm font-bold text-slate-900 dark:text-white">
                {tr('Evening Reset Routine')}
              </p>
              <p className="font-mono mt-0.5 text-[11px] text-slate-600 tabular-nums dark:text-slate-400">
                {checkedNotes.length} / {SAMPLE_NOTE_ITEMS.length} {tr('checked')} · {tr('Saved locally')}
              </p>
            </div>
            <button
              type="button"
              onClick={() => setPrivacyOpen((v) => !v)}
              aria-expanded={privacyOpen}
              className="btn-quiet min-h-9 px-3 text-xs whitespace-nowrap"
            >
              {privacyOpen ? tr('Hide privacy note') : tr('AI privacy note')}
            </button>
          </div>

          <div className="mt-2 divide-y divide-slate-200/80 dark:divide-white/10">
            {SAMPLE_NOTE_ITEMS.map((item) => {
              const done = checkedNotes.includes(item.id);
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setCheckedNotes((prev) => toggleItem(prev, item.id))}
                  aria-pressed={done}
                  className="flex min-h-11 w-full items-center gap-3 py-2.5 text-start"
                >
                  <span
                    className={`inline-flex h-5 w-5 shrink-0 items-center justify-center rounded-md border transition-colors ${
                      done
                        ? 'border-emerald-600 bg-emerald-600 text-white dark:border-emerald-400 dark:bg-emerald-400 dark:text-slate-950'
                        : 'border-slate-300 bg-white dark:border-white/25 dark:bg-transparent'
                    }`}
                  >
                    {done && <Check className="h-3 w-3" aria-hidden="true" />}
                  </span>
                  <span
                    className={`text-sm ${
                      done
                        ? 'text-slate-500 line-through dark:text-slate-400'
                        : 'text-slate-900 dark:text-slate-100'
                    }`}
                  >
                    {tr(item.label)}
                  </span>
                </button>
              );
            })}
          </div>

          {privacyOpen && (
            <p className="mt-3 border-t border-slate-200/80 pt-3 text-xs leading-relaxed text-slate-600 dark:border-white/10 dark:text-slate-300">
              {tr(
                'When you click Suggest Daily Prompt, only streak counts, habit percent, goal titles, and up to 5 note titles are sent. Full note HTML bodies never leave your device.'
              )}
            </p>
          )}
        </div>
      );
    }

    if (step.id === 'policy') {
      const selectedCooldown =
        TUTORIAL_COOLDOWN_OPTIONS.find((c) => c.id === cooldownId) ?? TUTORIAL_COOLDOWN_OPTIONS[0];
      return (
        <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 sm:p-5 dark:border-white/10 dark:bg-white/[0.03]">
          <div className="flex flex-wrap items-baseline justify-between gap-2 pb-3 border-b border-slate-200/80 dark:border-white/10">
            <p className="text-sm font-semibold text-slate-900 dark:text-white">
              {tr('Interactive shield preview')}
            </p>
            <p className="font-mono text-xs text-slate-600 tabular-nums dark:text-slate-400">
              {activeShields.length} / {TUTORIAL_SHIELD_ITEMS.length} {tr('locked')}
            </p>
          </div>

          <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
            {TUTORIAL_SHIELD_ITEMS.map((shield) => {
              const on = activeShields.includes(shield.id);
              return (
                <button
                  key={shield.id}
                  type="button"
                  onClick={() => setActiveShields((prev) => toggleItem(prev, shield.id))}
                  aria-pressed={on}
                  className={`flex min-h-14 flex-col items-start justify-center rounded-xl border px-3.5 py-2.5 text-start transition-colors ${
                    on
                      ? 'border-sky-500/70 bg-sky-50/90 text-slate-900 dark:border-sky-400/60 dark:bg-sky-950/35 dark:text-white'
                      : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-100/70 dark:border-white/10 dark:bg-white/[0.02] dark:text-slate-300 dark:hover:bg-white/[0.05]'
                  }`}
                >
                  <span className="flex w-full items-center justify-between gap-2 text-xs font-semibold">
                    <span>{tr(shield.label)}</span>
                    <span className="font-mono text-[11px] font-medium text-sky-700 dark:text-sky-300">
                      {on ? tr('On') : tr('Off')}
                    </span>
                  </span>
                  <span className="mt-0.5 text-[11px] text-slate-600 dark:text-slate-400">
                    {tr(shield.detail)}
                  </span>
                </button>
              );
            })}
          </div>

          <div className="mt-4 border-t border-slate-200/80 pt-3.5 dark:border-white/10">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-medium text-slate-700 dark:text-slate-300">
                {tr('Release cooldown buffer')}
              </span>
              <span className="text-xs text-slate-500 dark:text-slate-400">
                {tr(selectedCooldown.note)}
              </span>
            </div>
            <div className="mt-2 grid grid-cols-3 gap-1 rounded-xl bg-slate-200/70 p-1 dark:bg-white/[0.06]">
              {TUTORIAL_COOLDOWN_OPTIONS.map((opt) => {
                const active = opt.id === cooldownId;
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => setCooldownId(opt.id)}
                    className={`min-h-9 rounded-lg px-2 text-xs font-semibold transition-colors whitespace-nowrap ${
                      active
                        ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-800 dark:text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                    }`}
                  >
                    {tr(opt.label)}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      );
    }

    if (step.id === 'adb') {
      const info = TUTORIAL_ADB_STEPS[adbMethod];
      return (
        <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 sm:p-5 dark:border-white/10 dark:bg-white/[0.03]">
          <div className="grid grid-cols-3 gap-1 rounded-xl bg-slate-200/70 p-1 dark:bg-white/[0.06]">
            {(['ladb', 'shizuku', 'usb'] as TutorialAdbMethod[]).map((m) => {
              const active = m === adbMethod;
              return (
                <button
                  key={m}
                  type="button"
                  onClick={() => setAdbMethod(m)}
                  className={`min-h-9 rounded-lg px-2 text-xs font-semibold transition-colors whitespace-nowrap ${
                    active
                      ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-800 dark:text-white'
                      : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                  }`}
                >
                  {TUTORIAL_ADB_STEPS[m].label}
                </button>
              );
            })}
          </div>

          <p className="mt-3 text-xs text-slate-600 dark:text-slate-400">{tr(info.prereq)}</p>

          <ol className="mt-3 space-y-2 text-xs leading-relaxed text-slate-800 sm:text-[13px] dark:text-slate-200">
            {info.steps.map((line, i) => (
              <li key={line} className="flex items-start gap-2.5">
                <span className="font-mono mt-0.5 text-[11px] font-semibold text-sky-700 tabular-nums dark:text-sky-400">
                  0{i + 1}.
                </span>
                <span>{tr(line)}</span>
              </li>
            ))}
          </ol>

          <div className="mt-4 flex min-w-0 flex-col gap-2 rounded-xl border border-slate-200 bg-slate-950 p-3 sm:flex-row sm:items-center sm:justify-between dark:border-white/10">
            <code dir="ltr" className="font-mono min-w-0 flex-1 overflow-x-auto text-left text-[11px] leading-relaxed text-sky-300 whitespace-nowrap">
              {DEVICE_OWNER_ADB_COMMAND}
            </code>
            <button
              type="button"
              data-testid="tutorial-copy-adb-button"
              onClick={handleCopyCommand}
              className="inline-flex min-h-9 shrink-0 items-center justify-center gap-1.5 rounded-lg bg-white/10 px-3 text-xs font-semibold text-white transition-colors hover:bg-white/20 whitespace-nowrap"
            >
              {copiedCmd ? (
                <>
                  <Check className="h-3.5 w-3.5 text-emerald-400" aria-hidden="true" />
                  <span>{tr('Copied')}</span>
                </>
              ) : (
                <>
                  <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>{tr('Copy')}</span>
                </>
              )}
            </button>
          </div>
        </div>
      );
    }

    // Step 5: Privacy & choose starting destination
    return (
      <div className="rounded-2xl border border-slate-200 bg-slate-50/80 p-4 sm:p-5 dark:border-white/10 dark:bg-white/[0.03]">
        <p className="text-xs font-medium text-slate-600 dark:text-slate-400">
          {tr('Where would you like to begin?')}
        </p>
        <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
          {DESTINATIONS.map(({ id, label, detail, Icon }) => {
            const active = selectedDest === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => setSelectedDest(id)}
                aria-pressed={active}
                className={`flex min-h-14 items-center gap-3 rounded-xl border px-3.5 py-2.5 text-start transition-colors ${
                  active
                    ? 'border-sky-500/80 bg-sky-50 text-slate-900 dark:border-sky-400/70 dark:bg-sky-950/40 dark:text-white'
                    : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-100/70 dark:border-white/10 dark:bg-white/[0.02] dark:text-slate-300 dark:hover:bg-white/[0.05]'
                }`}
              >
                <Icon
                  className={`h-4.5 w-4.5 shrink-0 ${
                    active ? 'text-sky-600 dark:text-sky-400' : 'text-slate-500 dark:text-slate-400'
                  }`}
                  aria-hidden="true"
                />
                <span className="min-w-0">
                  <span className="block truncate text-xs font-semibold sm:text-[13px]">
                    {tr(label)}
                  </span>
                  <span className="block truncate text-[11px] text-slate-600 dark:text-slate-400">
                    {tr(detail)}
                  </span>
                </span>
              </button>
            );
          })}
        </div>
      </div>
    );
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.16, ease: EASE_SETTLE }}
          onClick={handleDismiss}
          role="presentation"
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/65 p-3 sm:p-6 backdrop-blur-sm"
        >
          <motion.div
            ref={dialogRef}
            tabIndex={-1}
            role="dialog"
            aria-modal="true"
            aria-labelledby="workspace-tutorial-heading"
            data-testid="workspace-tutorial-modal"
            data-no-keycap-scope="true"
            initial={{ opacity: 0, scale: 0.97, y: 12 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.97, y: 8 }}
            transition={SPRING_MODAL}
            onClick={(e) => e.stopPropagation()}
            className="flex max-h-[92dvh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white text-slate-900 shadow-2xl lg:flex-row dark:border-white/10 dark:bg-[#0c121b] dark:text-slate-100"
          >
            {/* Left Chapter Rail (Desktop) */}
            <aside className="flex flex-col justify-between border-b border-slate-200 bg-slate-50/90 p-5 lg:w-64 lg:shrink-0 lg:border-b-0 lg:border-e dark:border-white/10 dark:bg-[#080d14]">
              <div>
                <div className="flex items-center justify-between gap-2 lg:block">
                  <p className="font-display text-sm font-bold tracking-tight text-slate-900 dark:text-white">
                    {tr('Workspace Guide')}
                  </p>
                  <p className="font-mono mt-0.5 text-[11px] text-slate-600 tabular-nums dark:text-slate-400">
                    {tr('Step')} {safeIndex + 1} / {WORKSPACE_TUTORIAL_STEPS.length} · {progressPct}%
                  </p>
                </div>

                {/* Progress bar */}
                <div className="mt-3 h-1 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-white/10">
                  <div
                    className="h-full origin-left rtl:origin-right bg-sky-600 transition-transform duration-300 dark:bg-sky-400"
                    style={{ transform: `scaleX(${progressPct / 100})` }}
                  />
                </div>

                {/* Chapter list (desktop) / compact selector (mobile) */}
                <nav
                  aria-label={tr('Tutorial chapters')}
                  className="mt-4 flex gap-1.5 overflow-x-auto pb-1 lg:flex-col lg:gap-1 lg:overflow-visible lg:pb-0"
                >
                  {WORKSPACE_TUTORIAL_STEPS.map((item, idx) => {
                    const active = idx === safeIndex;
                    const completed = idx < visitedMax && !active;
                    const Icon = STEP_ICON[item.id];
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => goToStep(idx)}
                        aria-current={active ? 'step' : undefined}
                        className={`flex min-h-10 shrink-0 items-center gap-2.5 rounded-xl px-3 py-2 text-start text-xs transition-colors whitespace-nowrap lg:w-full ${
                          active
                            ? 'bg-white font-semibold text-slate-900 shadow-sm dark:bg-white/[0.08] dark:text-white'
                            : 'text-slate-600 hover:bg-slate-200/60 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-white/[0.04] dark:hover:text-slate-200'
                        }`}
                      >
                        <span className="font-mono text-[11px] text-slate-500 tabular-nums dark:text-slate-400">
                          {completed ? (
                            <Check className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                          ) : (
                            item.chapterNumber
                          )}
                        </span>
                        <Icon className="h-3.5 w-3.5 shrink-0 hidden lg:inline" aria-hidden="true" />
                        <span className="truncate">{tr(item.navLabel)}</span>
                      </button>
                    );
                  })}
                </nav>
              </div>

              <p className="mt-6 hidden text-[11px] leading-relaxed text-slate-500 lg:block dark:text-slate-400">
                {tr('Finish the last step once to hide this guide automatically. Use arrow keys to step through or Esc to close for now.')}
              </p>
            </aside>

            {/* Right Interactive Content Pane */}
            <div className="flex min-h-0 min-w-0 flex-1 flex-col">
              <div className="flex-1 overflow-y-auto p-5 sm:p-7">
                <div className="flex items-start justify-between gap-4">
                  <div className="min-w-0">
                    <p className="font-mono text-[11px] font-medium text-sky-700 tabular-nums dark:text-sky-400">
                      {step.chapterNumber}. {tr(step.navLabel)} · {tr(step.durationHint)}
                    </p>
                    <h2
                      id="workspace-tutorial-heading"
                      className="font-display mt-1 text-xl font-bold tracking-tight text-slate-900 text-balance sm:text-2xl dark:text-white"
                    >
                      {tr(step.title)}
                    </h2>
                  </div>
                  <button
                    type="button"
                    data-testid="tutorial-close-button"
                    onClick={handleDismiss}
                    aria-label={tr('Close tutorial')}
                    className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-slate-600 transition-colors hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                  >
                    <X className="h-4.5 w-4.5" aria-hidden="true" />
                  </button>
                </div>

                <AnimatePresence mode="wait">
                  <motion.div
                    key={step.id}
                    initial={{ opacity: 0, y: 6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -6 }}
                    transition={{ duration: 0.16, ease: EASE_SETTLE }}
                    className="mt-4 min-w-0"
                  >
                    <p className="max-w-[65ch] text-sm leading-relaxed text-slate-700 dark:text-slate-300">
                      {tr(step.summary)}
                    </p>

                    <div className="mt-5">
                      <p className="mb-2 text-xs text-slate-600 dark:text-slate-400">
                        {tr(step.mechanism)} — {tr(step.outcome)}
                      </p>
                      {renderInteractiveStage()}
                    </div>

                    <ul className="mt-5 grid grid-cols-1 gap-2 sm:grid-cols-3 sm:gap-4 border-t border-slate-200/80 pt-4 dark:border-white/10">
                      {step.highlights.map((item) => (
                        <li
                          key={item}
                          className="text-xs leading-relaxed text-slate-600 dark:text-slate-300"
                        >
                          {tr(item)}
                        </li>
                      ))}
                    </ul>
                  </motion.div>
                </AnimatePresence>
              </div>

              {/* Footer Action Bar */}
              <div className="flex flex-wrap items-center justify-between gap-2 border-t border-slate-200 bg-slate-50/70 px-5 py-3.5 sm:px-7 dark:border-white/10 dark:bg-[#080d14]">
                <div className="flex items-center gap-2">
                  {!isFirst ? (
                    <button
                      type="button"
                      data-testid="tutorial-back-button"
                      onClick={handleBack}
                      className="btn-quiet min-h-10 px-4 text-xs whitespace-nowrap"
                    >
                      <ArrowLeft className="h-3.5 w-3.5 rtl:rotate-180" aria-hidden="true" />
                      <span>{tr('Back')}</span>
                    </button>
                  ) : (
                    <button
                      type="button"
                      data-testid="tutorial-skip-button"
                      onClick={handleDismiss}
                      className="btn-quiet min-h-10 px-4 text-xs whitespace-nowrap"
                    >
                      {tr('Skip tour')}
                    </button>
                  )}
                </div>

                <div className="flex items-center gap-2">
                  {!isLast && step.section && step.actionLabel && onNavigateSection && (
                    <button
                      type="button"
                      data-testid="tutorial-jump-button"
                      onClick={() => {
                        onNavigateSection(step.section!);
                        handleDismiss();
                      }}
                      className="btn-quiet hidden min-h-10 px-4 text-xs whitespace-nowrap sm:inline-flex"
                    >
                      {tr(step.actionLabel)}
                    </button>
                  )}
                  <button
                    type="button"
                    data-testid="tutorial-next-button"
                    onClick={handleNext}
                    className="inline-flex min-h-10 items-center justify-center gap-1.5 rounded-xl bg-sky-600 px-5 text-xs font-semibold text-white transition-colors hover:bg-sky-700 whitespace-nowrap dark:bg-sky-500 dark:text-slate-950 dark:hover:bg-sky-400"
                  >
                    <span>
                      {isLast
                        ? tr('Open Workspace')
                        : tr('Continue')}
                    </span>
                    <ArrowRight className="h-3.5 w-3.5 rtl:rotate-180" aria-hidden="true" />
                  </button>
                </div>
              </div>
            </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};
