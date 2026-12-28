import {
  EisenhowerQuadrant,
  GoalItem,
  GoalMilestone,
  GoalTemplate,
  HabitItem,
  HabitLogEntry,
  HabitLogStatus,
  HabitSettings,
  HabitTimeOfDay,
  RichNote,
  SelfImprovementState,
  SmartTaskFilter,
  SubHabitItem,
  TaskEnergyLevel,
  TaskItem,
  TaskPriority,
  TaskRecurrenceKind,
  formatIsoDate,
} from './selfImprovementEngine';
import { stripControlChars } from './validation';

// ---------- Shared Safety & Constants ----------

export const COVER_BANNER_PRESETS: ReadonlyArray<{ id: string; label: string; css: string }> = [
  { id: 'sky', label: 'Horizon', css: 'linear-gradient(135deg, #0284c7 0%, #0ea5e9 55%, #38bdf8 100%)' },
  { id: 'emerald', label: 'Pine', css: 'linear-gradient(135deg, #059669 0%, #10b981 55%, #34d399 100%)' },
  { id: 'amber', label: 'Ember', css: 'linear-gradient(135deg, #b45309 0%, #d97706 55%, #fbbf24 100%)' },
  { id: 'slate', label: 'Obsidian', css: 'linear-gradient(135deg, #0f172a 0%, #334155 60%, #475569 100%)' },
  { id: 'indigo', label: 'Dusk', css: 'linear-gradient(135deg, #312e81 0%, #4f46e5 55%, #818cf8 100%)' },
  { id: 'rose', label: 'Copper', css: 'linear-gradient(135deg, #9f1239 0%, #e11d48 55%, #fb7185 100%)' },
];

export const ACCENT_SWATCHES: ReadonlyArray<{ id: string; label: string; hex: string }> = [
  { id: 'sky', label: 'Sky', hex: '#0284c7' },
  { id: 'emerald', label: 'Emerald', hex: '#059669' },
  { id: 'amber', label: 'Amber', hex: '#d97706' },
  { id: 'rose', label: 'Crimson', hex: '#dc2626' },
  { id: 'indigo', label: 'Indigo', hex: '#4f46e5' },
  { id: 'teal', label: 'Teal', hex: '#0d9488' },
];

export const HABIT_TIME_GROUPS: ReadonlyArray<{ id: HabitTimeOfDay; label: string }> = [
  { id: 'morning', label: 'Morning' },
  { id: 'afternoon', label: 'Afternoon' },
  { id: 'evening', label: 'Evening' },
  { id: 'anytime', label: 'Anytime' },
];

export const BUILT_IN_GOAL_BLUEPRINTS: ReadonlyArray<GoalTemplate> = [
  {
    id: 'bp-30d-detox',
    name: '30-Day Dopamine Reset',
    category: 'Recovery',
    horizon: 'monthly',
    whyItMatters: 'Clear mental fog, remove compulsive triggers, and rebuild daily self-trust.',
    milestoneTitles: [
      'Enable strict browser and short-form shields',
      'Complete 7 consecutive clean days',
      'Charge phone outside bedroom for 14 nights',
      'Finish full 30-day reset reflection',
    ],
    woop: {
      wish: 'Complete 30 consecutive clean days free of compulsive scrolling.',
      outcome: 'Calmer mornings, sharper attention, and steady self-respect.',
      obstacle: 'Late-night fatigue and boredom triggers.',
      ifThenPlan: 'If I feel restless after 22:00, then I put my phone on the desk charger and read 10 pages.',
    },
    accentColor: '#059669',
    icon: 'shield',
    coverBanner: 'preset:emerald',
    isBuiltIn: true,
  },
  {
    id: 'bp-90d-deep-work',
    name: '90-Day Deep Work Sprint',
    category: 'Career & Study',
    horizon: 'sprint_90',
    whyItMatters: 'Ship meaningful projects by protecting uninterrupted daily focus blocks.',
    milestoneTitles: [
      'Log 25 focused work hours',
      'Maintain 5-day deep-work streak',
      'Deliver milestone 1 without phone interruptions',
      'Reach 60 total focused hours',
    ],
    woop: {
      wish: 'Build an unshakeable 2-hour daily deep-work habit.',
      outcome: 'Higher quality output and stress-free evenings.',
      obstacle: 'Switching tabs when a task feels ambiguous.',
      ifThenPlan: 'If I hit resistance, then I write the single next 10-minute step on paper.',
    },
    accentColor: '#0284c7',
    icon: 'target',
    coverBanner: 'preset:sky',
    isBuiltIn: true,
  },
  {
    id: 'bp-strength-foundation',
    name: 'Strength & Energy Foundation',
    category: 'Fitness',
    horizon: 'quarterly',
    whyItMatters: 'Physical consistency anchors mood, focus, and sleep quality.',
    milestoneTitles: [
      'Complete 12 workouts in month 1',
      'Hit consistent 8,000 daily steps baseline',
      'Establish morning hydration + mobility stack',
    ],
    woop: {
      wish: 'Train 4 times per week for an entire quarter.',
      outcome: 'Higher daytime energy and deeper sleep.',
      obstacle: 'Skipping workouts after tiring afternoons.',
      ifThenPlan: 'If energy is low, then I commit to the 15-minute minimum session.',
    },
    accentColor: '#d97706',
    icon: 'flame',
    coverBanner: 'preset:amber',
    isBuiltIn: true,
  },
  {
    id: 'bp-reading-annual',
    name: 'Read 12 Non-Fiction Books',
    category: 'Mindset',
    horizon: 'annual',
    whyItMatters: 'Replace passive feeds with long-form thinking and structured note-taking.',
    milestoneTitles: [
      'Finish 3 books in Q1',
      'Finish 6 books by mid-year',
      'Finish 9 books in Q3',
      'Summarize all 12 books in Notes',
    ],
    accentColor: '#4f46e5',
    icon: 'book',
    coverBanner: 'preset:indigo',
    isBuiltIn: true,
  },
];

export function isSafeHttpUrl(rawUrl: string | undefined | null): boolean {
  if (!rawUrl || typeof rawUrl !== 'string') return false;
  const trimmed = stripControlChars(rawUrl).trim();
  if (!trimmed || trimmed.length > 1024) return false;
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' || parsed.protocol === 'http:';
  } catch {
    return false;
  }
}

export function sanitizeCoverBanner(raw?: string): string {
  if (!raw) return '';
  const trimmed = stripControlChars(raw).trim();
  if (trimmed.startsWith('preset:')) {
    const id = trimmed.slice('preset:'.length);
    return COVER_BANNER_PRESETS.some((p) => p.id === id) ? `preset:${id}` : '';
  }
  return isSafeHttpUrl(trimmed) && trimmed.startsWith('https://') ? trimmed : '';
}

export function resolveCoverBannerCss(coverBanner?: string): string | null {
  if (!coverBanner) return null;
  if (coverBanner.startsWith('preset:')) {
    const id = coverBanner.slice('preset:'.length);
    return COVER_BANNER_PRESETS.find((p) => p.id === id)?.css ?? null;
  }
  return null;
}

export function parseLocalDate(iso: string): Date {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso.trim());
  if (!m) return new Date();
  return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), 12, 0, 0);
}

export function addDaysIso(iso: string, deltaDays: number): string {
  const d = parseLocalDate(iso);
  d.setDate(d.getDate() + deltaDays);
  return formatIsoDate(d);
}

export function diffDaysIso(fromIso: string, toIso: string): number {
  const a = parseLocalDate(fromIso);
  const b = parseLocalDate(toIso);
  return Math.round((b.getTime() - a.getTime()) / 86_400_000);
}

// ---------- Habit Pure Engines ----------

export function getHabitLogForDate(habit: HabitItem, dateIso: string): HabitLogEntry | undefined {
  const found = (habit.logs ?? []).find((l) => l.date === dateIso);
  if (found) return found;
  if (habit.completedDates.includes(dateIso)) {
    return { date: dateIso, status: 'full' };
  }
  return undefined;
}

export function getHabitDayStatus(habit: HabitItem, dateIso: string): HabitLogStatus | 'freeze' | 'none' {
  if ((habit.freezeDates ?? []).includes(dateIso)) return 'freeze';
  const entry = (habit.logs ?? []).find((l) => l.date === dateIso);
  if (entry) return entry.status;
  if (habit.completedDates.includes(dateIso)) return 'full';
  return 'none';
}

export function isDateInVacationPause(settings: HabitSettings | undefined, dateIso: string): boolean {
  if (!settings?.vacationPauseEnabled) return false;
  const start = settings.vacationPauseStart?.trim() || '';
  const end = settings.vacationPauseEnd?.trim() || '';
  if (start && dateIso < start) return false;
  if (end && dateIso > end) return false;
  return true;
}

/** Evaluates whether a habit is scheduled to be due on a given YYYY-MM-DD date. */
export function isHabitDueOnDate(habit: HabitItem, dateIso: string): boolean {
  if (habit.archived) return false;
  const type = habit.scheduleType ?? 'daily';
  if (type === 'daily' || type === 'weekly_count') return true;
  const dateObj = parseLocalDate(dateIso);
  const dow = dateObj.getDay(); // 0 Sun..6 Sat
  if (type === 'weekdays') {
    const days = habit.scheduleWeekdays ?? [1, 2, 3, 4, 5];
    return days.includes(dow);
  }
  if (type === 'interval') {
    const interval = Math.max(2, Math.min(90, Math.round(habit.intervalDays ?? 2)));
    const earliest = [...habit.completedDates, ...(habit.logs ?? []).map((l) => l.date)].sort()[0];
    if (!earliest) return true;
    const diff = diffDaysIso(earliest, dateIso);
    return diff >= 0 && diff % interval === 0;
  }
  return true;
}

/**
 * Loop Habit Tracker-style rolling exponential moving average strength (0..100).
 * Full completion adds full credit; Minimum done adds 0.72 credit; Freeze/Vacation preserves strength without decay.
 */
export function computeHabitStrength(
  habit: HabitItem,
  anchorIso = formatIsoDate(),
  settings?: HabitSettings,
  windowDays = 60
): number {
  const alpha = 0.052; // ~30-day smoothing half-life similar to Loop
  let strength = 0;
  for (let offset = windowDays - 1; offset >= 0; offset--) {
    const dateIso = addDaysIso(anchorIso, -offset);
    if (isDateInVacationPause(settings, dateIso)) continue;
    const status = getHabitDayStatus(habit, dateIso);
    if (status === 'freeze') continue;
    const due = isHabitDueOnDate(habit, dateIso);
    if (status === 'full') {
      strength = strength + alpha * (1 - strength);
    } else if (status === 'min') {
      strength = strength + alpha * (0.72 - strength);
    } else if (due) {
      // Skip decay on today if day isn't over yet
      if (offset === 0) continue;
      strength = strength * (1 - alpha);
    }
  }
  return Math.max(0, Math.min(100, Math.round(strength * 100)));
}

/** Enhanced streak counter honoring full/min completion, freeze days, vacation pause, and off-schedule days. */
export function computeHabitStreakWithPauses(
  habit: HabitItem,
  anchorIso = formatIsoDate(),
  settings?: HabitSettings
): number {
  let streak = 0;
  for (let offset = 0; offset < 366; offset++) {
    const dateIso = addDaysIso(anchorIso, -offset);
    if (isDateInVacationPause(settings, dateIso)) continue;
    const status = getHabitDayStatus(habit, dateIso);
    if (status === 'full' || status === 'min') {
      streak += 1;
      continue;
    }
    if (status === 'freeze') continue;
    if (!isHabitDueOnDate(habit, dateIso)) continue;
    // Give today grace while still open
    if (offset === 0) continue;
    break;
  }
  return streak;
}

/** Upsert a day log with status, optional numeric value, note, mood, and trigger. */
export function upsertHabitLog(
  state: SelfImprovementState,
  habitId: string,
  entry: HabitLogEntry
): SelfImprovementState {
  const cleanEntry: HabitLogEntry = {
    date: entry.date,
    status: entry.status,
    ...(typeof entry.value === 'number' && Number.isFinite(entry.value) ? { value: Math.max(0, entry.value) } : {}),
    ...(entry.note?.trim() ? { note: stripControlChars(entry.note).trim().slice(0, 280) } : {}),
    ...(entry.mood ? { mood: entry.mood } : {}),
    ...(entry.trigger?.trim() ? { trigger: stripControlChars(entry.trigger).trim().slice(0, 80) } : {}),
  };

  return {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const otherLogs = (h.logs ?? []).filter((l) => l.date !== cleanEntry.date);
      const nextLogs = [cleanEntry, ...otherLogs]
        .sort((a, b) => b.date.localeCompare(a.date))
        .slice(0, 180);
      const doneSet = new Set(h.completedDates);
      if (cleanEntry.status === 'full' || cleanEntry.status === 'min') {
        doneSet.add(cleanEntry.date);
      } else {
        doneSet.delete(cleanEntry.date);
      }
      return {
        ...h,
        completedDates: Array.from(doneSet).sort(),
        logs: nextLogs,
      };
    }),
  };
}

export function logHabitRelapse(
  state: SelfImprovementState,
  habitId: string,
  trigger: string,
  note: string,
  dateIso = formatIsoDate()
): SelfImprovementState {
  const cleanTrigger = stripControlChars(trigger).trim().slice(0, 100) || 'Impulse';
  const cleanNote = stripControlChars(note).trim().slice(0, 280);
  const next = upsertHabitLog(state, habitId, {
    date: dateIso,
    status: 'missed',
    trigger: cleanTrigger,
    note: cleanNote,
  });
  return {
    ...next,
    habits: next.habits.map((h) => {
      if (h.id !== habitId) return h;
      const relapses = [
        {
          id: `rel-${Date.now()}-${(h.relapseLogs ?? []).length}`,
          date: dateIso,
          trigger: cleanTrigger,
          ...(cleanNote ? { note: cleanNote } : {}),
        },
        ...(h.relapseLogs ?? []),
      ].slice(0, 60);
      return { ...h, relapseLogs: relapses };
    }),
  };
}

export function toggleHabitFreezeDate(
  state: SelfImprovementState,
  habitId: string,
  dateIso = formatIsoDate()
): SelfImprovementState {
  return {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const set = new Set(h.freezeDates ?? []);
      if (set.has(dateIso)) set.delete(dateIso);
      else set.add(dateIso);
      return { ...h, freezeDates: Array.from(set).sort().slice(-60) };
    }),
  };
}

export function reorderHabits(
  state: SelfImprovementState,
  orderedIds: string[]
): SelfImprovementState {
  const rank = new Map<string, number>();
  orderedIds.forEach((id, idx) => rank.set(id, idx));
  return {
    ...state,
    habits: state.habits.map((h) => (rank.has(h.id) ? { ...h, sortOrder: rank.get(h.id) } : h)),
  };
}

export function shouldSkipHabitReminder(habit: HabitItem, dateIso: string, settings?: HabitSettings): boolean {
  if (habit.archived) return true;
  if (isDateInVacationPause(settings, dateIso)) return true;
  if (!isHabitDueOnDate(habit, dateIso)) return true;
  const status = getHabitDayStatus(habit, dateIso);
  return status === 'full' || status === 'min' || status === 'freeze';
}

export interface HabitXpSummary {
  totalXp: number;
  level: number;
  currentLevelXp: number;
  nextLevelXp: number;
  progressPercent: number;
  badges: Array<{ id: string; label: string; description: string; unlocked: boolean }>;
}

export function computeHabitXpAndBadges(state: SelfImprovementState): HabitXpSummary {
  let fullLogs = 0;
  let minLogs = 0;
  let maxStreak = 0;
  const today = formatIsoDate();

  for (const h of state.habits) {
    const seenDates = new Set<string>();
    for (const log of h.logs ?? []) {
      seenDates.add(log.date);
      if (log.status === 'full') fullLogs += 1;
      else if (log.status === 'min') minLogs += 1;
    }
    for (const d of h.completedDates) {
      if (!seenDates.has(d)) fullLogs += 1;
    }
    maxStreak = Math.max(maxStreak, computeHabitStreakWithPauses(h, today, state.habitSettings));
  }

  const focusXp = state.focusSessions.reduce((acc, s) => acc + Math.floor(s.minutes / 5), 0);
  const completedTasks = state.tasks.filter((t) => t.completed).length;
  const bonusXp = Math.max(0, Math.floor(state.habitSettings?.bonusXp ?? 0));
  const totalXp = fullLogs * 15 + minLogs * 10 + focusXp + completedTasks * 8 + bonusXp;

  // Gentle quadratic-ish level curve: level 1 starts at 0, level N needs 120 * N XP incrementally
  let level = 1;
  let xpRemaining = totalXp;
  let needed = 120;
  while (xpRemaining >= needed) {
    xpRemaining -= needed;
    level += 1;
    needed = 120 + (level - 1) * 40;
  }

  const badges = [
    {
      id: 'first_check',
      label: 'First Step',
      description: 'Log your first habit completion',
      unlocked: fullLogs + minLogs >= 1,
    },
    {
      id: 'streak_7',
      label: '7-Day Rhythm',
      description: 'Reach a 7-day streak on any habit',
      unlocked: maxStreak >= 7 || state.longestCleanStreakDays >= 7,
    },
    {
      id: 'logs_50',
      label: 'Steady Builder',
      description: 'Log 50 total habit check-ins',
      unlocked: fullLogs + minLogs >= 50,
    },
    {
      id: 'streak_30',
      label: 'Iron Consistency',
      description: 'Maintain a 30-day streak',
      unlocked: maxStreak >= 30 || state.longestCleanStreakDays >= 30,
    },
    {
      id: 'stack_runner',
      label: 'Routine Architect',
      description: 'Create your first guided habit stack',
      unlocked: (state.habitStacks ?? []).length >= 1,
    },
    {
      id: 'goal_finisher',
      label: 'Summit Reached',
      description: 'Complete a long-term goal',
      unlocked: state.goals.some((g) => g.status === 'completed' || getGoalCompositeProgress(g, state).percent === 100),
    },
  ];

  return {
    totalXp,
    level,
    currentLevelXp: xpRemaining,
    nextLevelXp: needed,
    progressPercent: Math.round((xpRemaining / Math.max(1, needed)) * 100),
    badges,
  };
}

export function exportHabitsToCsv(habits: HabitItem[], settings?: HabitSettings): string {
  const esc = (v: unknown) => {
    const s = String(v ?? '');
    return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const header = [
    'Habit ID',
    'Title',
    'Category',
    'Mode',
    'Time of Day',
    'Target',
    'Schedule',
    'Strength %',
    'Streak (Days)',
    'Archived',
    'Tags',
    'Date',
    'Status',
    'Value',
    'Mood',
    'Trigger',
    'Note',
  ].join(',');

  const today = formatIsoDate();
  const rows: string[] = [header];
  for (const h of habits) {
    const strength = computeHabitStrength(h, today, settings);
    const streak = computeHabitStreakWithPauses(h, today, settings);
    const targetDesc =
      (h.targetType ?? 'boolean') === 'boolean'
        ? 'Yes/No'
        : `${h.targetValue ?? 1} ${h.targetUnit ?? ''}`.trim();
    const base = [
      h.id,
      h.title,
      h.category,
      h.mode ?? 'build',
      h.timeOfDay ?? 'anytime',
      targetDesc,
      h.scheduleType ?? 'daily',
      strength,
      streak,
      h.archived ? 'yes' : 'no',
      (h.tags ?? []).join(';'),
    ];
    const logMap = new Map<string, HabitLogEntry>();
    for (const d of h.completedDates) {
      logMap.set(d, { date: d, status: 'full' });
    }
    for (const log of h.logs ?? []) {
      logMap.set(log.date, log);
    }
    if (logMap.size === 0) {
      rows.push([...base, '', '', '', '', '', ''].map(esc).join(','));
    } else {
      for (const entry of Array.from(logMap.values()).sort((a, b) => b.date.localeCompare(a.date))) {
        rows.push(
          [...base, entry.date, entry.status, entry.value ?? '', entry.mood ?? '', entry.trigger ?? '', entry.note ?? '']
            .map(esc)
            .join(',')
        );
      }
    }
  }
  return rows.join('\n');
}

// ---------- Task Pure Engines ----------

export interface ParsedQuickTask {
  title: string;
  dueDate?: string;
  dueTime?: string;
  priority?: TaskPriority;
  tags: string[];
  contextTag?: string;
  estimatedMinutes?: number;
  energyLevel?: TaskEnergyLevel;
}

/**
 * Parses inline natural-language tokens from a quick-add task line:
 * - dates: today, tomorrow, next week, YYYY-MM-DD
 * - times: 14:30, 9:00, 9am, 6pm
 * - priority: !high, !med, !medium, !low
 * - tags: #work, #reading
 * - context: @desk, @phone
 * - duration: ~30m, ~2h
 * - energy: ^low, ^med, ^high
 */
export function parseQuickAddTask(raw: string, todayIso = formatIsoDate()): ParsedQuickTask {
  let working = stripControlChars(raw).trim();
  const tags: string[] = [];
  let dueDate: string | undefined;
  let dueTime: string | undefined;
  let priority: TaskPriority | undefined;
  let contextTag: string | undefined;
  let estimatedMinutes: number | undefined;
  let energyLevel: TaskEnergyLevel | undefined;

  // Tags (#tag)
  working = working.replace(/(?:^|\s)#([a-zA-Z0-9_-]{1,24})/g, (_m, tag: string) => {
    const clean = tag.toLowerCase();
    if (!tags.includes(clean) && tags.length < 8) tags.push(clean);
    return ' ';
  });

  // Context (@desk)
  working = working.replace(/(?:^|\s)(@[a-zA-Z0-9_-]{1,20})/, (_m, ctx: string) => {
    contextTag = ctx.toLowerCase();
    return ' ';
  });

  // Priority (!high / !medium / !med / !low)
  working = working.replace(/(?:^|\s)!(high|medium|med|low)\b/i, (_m, p: string) => {
    const lc = p.toLowerCase();
    priority = lc === 'high' ? 'High' : lc === 'low' ? 'Low' : 'Medium';
    return ' ';
  });

  // Energy (^high / ^medium / ^med / ^low)
  working = working.replace(/(?:^|\s)\^(high|medium|med|low)\b/i, (_m, e: string) => {
    const lc = e.toLowerCase();
    energyLevel = lc === 'high' ? 'high' : lc === 'low' ? 'low' : 'medium';
    return ' ';
  });

  // Estimate (~30m / ~2h)
  working = working.replace(/(?:^|\s)~(\d{1,3})(m|h)\b/i, (_m, n: string, unit: string) => {
    const val = Number(n);
    if (Number.isFinite(val) && val > 0) {
      estimatedMinutes = unit.toLowerCase() === 'h' ? Math.min(480, val * 60) : Math.min(480, val);
    }
    return ' ';
  });

  // Explicit ISO date
  working = working.replace(/(?:^|\s)(\d{4}-\d{2}-\d{2})\b/, (_m, iso: string) => {
    dueDate = iso;
    return ' ';
  });

  // Relative dates
  if (!dueDate) {
    if (/\btomorrow\b/i.test(working)) {
      dueDate = addDaysIso(todayIso, 1);
      working = working.replace(/\btomorrow\b/i, ' ');
    } else if (/\bnext week\b/i.test(working)) {
      dueDate = addDaysIso(todayIso, 7);
      working = working.replace(/\bnext week\b/i, ' ');
    } else if (/\btoday\b/i.test(working)) {
      dueDate = todayIso;
      working = working.replace(/\btoday\b/i, ' ');
    }
  }

  // 24h time
  working = working.replace(/(?:^|\s)((?:[01]?\d|2[0-3]):[0-5]\d)\b/, (_m, t: string) => {
    const [hh, mm] = t.split(':');
    dueTime = `${hh.padStart(2, '0')}:${mm}`;
    return ' ';
  });

  // 12h time (9am, 6pm)
  if (!dueTime) {
    working = working.replace(/(?:^|\s)(1[0-2]|0?[1-9])\s*(am|pm)\b/i, (_m, h: string, ap: string) => {
      let hr = Number(h) % 12;
      if (ap.toLowerCase() === 'pm') hr += 12;
      dueTime = `${String(hr).padStart(2, '0')}:00`;
      return ' ';
    });
  }

  const title = working.replace(/\s+/g, ' ').trim().slice(0, 160);
  return { title, dueDate, dueTime, priority, tags, contextTag, estimatedMinutes, energyLevel };
}

export function computeNextTaskRecurrenceDate(
  rule: TaskRecurrenceKind | undefined,
  baseDateIso: string | undefined,
  completedDateIso = formatIsoDate(),
  intervalDays = 3
): string | null {
  if (!rule || rule === 'none') return null;
  const anchor = rule === 'after_completion'
    ? completedDateIso
    : (baseDateIso && /^\d{4}-\d{2}-\d{2}$/.test(baseDateIso) ? baseDateIso : completedDateIso);

  const d = parseLocalDate(anchor);
  switch (rule) {
    case 'daily':
      d.setDate(d.getDate() + 1);
      return formatIsoDate(d);
    case 'weekdays': {
      do {
        d.setDate(d.getDate() + 1);
      } while (d.getDay() === 0 || d.getDay() === 6);
      return formatIsoDate(d);
    }
    case 'weekly':
      d.setDate(d.getDate() + 7);
      return formatIsoDate(d);
    case 'monthly':
      d.setMonth(d.getMonth() + 1);
      return formatIsoDate(d);
    case 'interval':
    case 'after_completion':
      d.setDate(d.getDate() + Math.max(1, Math.min(365, Math.round(intervalDays || 1))));
      return formatIsoDate(d);
    default:
      return null;
  }
}

export function getChildTasks(tasks: TaskItem[], parentId: string): TaskItem[] {
  return tasks.filter((t) => t.parentTaskId === parentId && t.id !== parentId);
}

/** Cycle-safe recursive subtask progress summary for a parent task. */
export function getSubtaskProgress(
  tasks: TaskItem[],
  parentId: string,
  visited: Set<string> = new Set()
): { done: number; total: number; percent: number } {
  if (visited.has(parentId)) return { done: 0, total: 0, percent: 0 };
  visited.add(parentId);
  const direct = getChildTasks(tasks, parentId);
  if (direct.length === 0) return { done: 0, total: 0, percent: 0 };
  let done = 0;
  let total = 0;
  for (const child of direct) {
    total += 1;
    if (child.completed) done += 1;
    const nested = getSubtaskProgress(tasks, child.id, new Set(visited));
    done += nested.done;
    total += nested.total;
  }
  return { done, total, percent: total === 0 ? 0 : Math.round((done / total) * 100) };
}

export function getUnresolvedBlockers(task: TaskItem, allTasks: TaskItem[]): TaskItem[] {
  const ids = task.blockedByIds ?? [];
  if (ids.length === 0) return [];
  const map = new Map(allTasks.map((t) => [t.id, t]));
  return ids
    .map((id) => map.get(id))
    .filter((t): t is TaskItem => Boolean(t && !t.completed && t.id !== task.id));
}

export function resolveEisenhowerQuadrant(
  task: TaskItem,
  todayIso = formatIsoDate()
): Exclude<EisenhowerQuadrant, 'auto'> {
  if (task.eisenhowerQuadrant && task.eisenhowerQuadrant !== 'auto') {
    return task.eisenhowerQuadrant;
  }
  const urgent = Boolean(task.dueDate && task.dueDate <= addDaysIso(todayIso, 1));
  const important = task.priority === 'High' || (task.linkedGoalIds ?? []).length > 0;
  if (urgent && important) return 'do';
  if (!urgent && important) return 'schedule';
  if (urgent && !important) return 'delegate';
  return 'eliminate';
}

export function evaluateSmartTaskFilter(
  tasks: TaskItem[],
  filter: SmartTaskFilter['criteria'],
  todayIso = formatIsoDate()
): TaskItem[] {
  const q = (filter.query ?? '').trim().toLowerCase();
  return tasks.filter((t) => {
    if (t.archived && filter.status !== 'completed') return false;
    if (filter.status === 'active' && t.completed) return false;
    if (filter.status === 'completed' && !t.completed) return false;
    if (filter.status === 'inbox' && (!t.isInbox || t.completed)) return false;
    if (filter.status === 'overdue' && (t.completed || !t.dueDate || t.dueDate >= todayIso)) return false;
    if (filter.priority && filter.priority !== 'all' && t.priority !== filter.priority) return false;
    if (filter.energy && filter.energy !== 'all' && (t.energyLevel ?? 'none') !== filter.energy) return false;
    if (filter.tag && !(t.tags ?? []).includes(filter.tag.toLowerCase())) return false;
    if (filter.context && (t.contextTag ?? '').toLowerCase() !== filter.context.toLowerCase()) return false;
    if (q) {
      const hay = `${t.title} ${t.category} ${(t.tags ?? []).join(' ')} ${t.contextTag ?? ''}`.toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  });
}

export function applyAutoRolloverOverdue(
  tasks: TaskItem[],
  todayIso = formatIsoDate()
): { tasks: TaskItem[]; rolledCount: number } {
  let rolledCount = 0;
  const next = tasks.map((t) => {
    if (t.completed || t.archived || !t.dueDate || t.dueDate >= todayIso) return t;
    rolledCount += 1;
    return { ...t, dueDate: todayIso };
  });
  return { tasks: next, rolledCount };
}

// ---------- Goal Pure Engines ----------

export function getMilestoneProgressRatio(m: GoalMilestone): number {
  if (m.kind === 'key_result') {
    const target = Math.max(0.0001, m.targetValue ?? 1);
    const current = Math.max(0, m.currentValue ?? 0);
    return Math.min(1, current / target);
  }
  return m.done ? 1 : 0;
}

export interface GoalCompositeProgress {
  percent: number;
  milestonesPercent: number;
  subGoalsPercent: number | null;
  linkedHabitsPercent: number | null;
  linkedTasksPercent: number | null;
  linkedFocusPercent: number | null;
  totalFocusHours: number;
}

/** Cycle-safe composite Goal progress combining weighted milestones, OKR key results, nested sub-goals, and auto-rollup sources. */
export function getGoalCompositeProgress(
  goal: GoalItem,
  state: SelfImprovementState,
  visited: Set<string> = new Set()
): GoalCompositeProgress {
  if (visited.has(goal.id)) {
    return {
      percent: 0,
      milestonesPercent: 0,
      subGoalsPercent: null,
      linkedHabitsPercent: null,
      linkedTasksPercent: null,
      linkedFocusPercent: null,
      totalFocusHours: 0,
    };
  }
  visited.add(goal.id);

  // Weighted milestones & OKR key results
  let weightedSum = 0;
  let totalWeight = 0;
  for (const m of goal.milestones) {
    const w = Math.max(0.1, Number(m.weight ?? 1));
    totalWeight += w;
    weightedSum += w * getMilestoneProgressRatio(m);
  }
  const milestonesPercent = totalWeight > 0 ? Math.round((weightedSum / totalWeight) * 100) : 0;

  // Sub-goals
  const children = state.goals.filter((g) => g.parentGoalId === goal.id && g.id !== goal.id);
  const subGoalsPercent =
    children.length > 0
      ? Math.round(
          children.reduce((acc, c) => acc + getGoalCompositeProgress(c, state, new Set(visited)).percent, 0) /
            children.length
        )
      : null;

  // Auto-rollup from linked habits, tasks, focus hours
  const rollup = goal.autoRollup;
  const linkedHabitIds = new Set(goal.linkedHabitIds ?? []);
  const linkedHabits = state.habits.filter((h) => linkedHabitIds.has(h.id));
  const today = formatIsoDate();
  const linkedHabitsPercent =
    rollup?.includeLinkedHabits && linkedHabits.length > 0
      ? Math.round(
          linkedHabits.reduce((acc, h) => acc + computeHabitStrength(h, today, state.habitSettings), 0) /
            linkedHabits.length
        )
      : null;

  const linkedTaskIds = new Set([
    ...(goal.linkedTaskIds ?? []),
    ...state.tasks.filter((t) => (t.linkedGoalIds ?? []).includes(goal.id)).map((t) => t.id),
  ]);
  const linkedTasks = state.tasks.filter((t) => linkedTaskIds.has(t.id));
  const linkedTasksPercent =
    rollup?.includeLinkedTasks && linkedTasks.length > 0
      ? Math.round((linkedTasks.filter((t) => t.completed).length / linkedTasks.length) * 100)
      : null;

  const totalFocusMinutes = linkedTasks.reduce((acc, t) => acc + (t.actualMinutes ?? 0), 0) +
    state.focusSessions
      .filter((s) => s.label.toLowerCase().includes(goal.title.toLowerCase().slice(0, 14)))
      .reduce((acc, s) => acc + s.minutes, 0);
  const totalFocusHours = Math.round((totalFocusMinutes / 60) * 10) / 10;
  const linkedFocusPercent =
    rollup?.targetFocusHours && rollup.targetFocusHours > 0
      ? Math.min(100, Math.round((totalFocusHours / rollup.targetFocusHours) * 100))
      : null;

  const buckets: number[] = [];
  if (goal.milestones.length > 0) buckets.push(milestonesPercent);
  if (subGoalsPercent !== null) buckets.push(subGoalsPercent);
  if (linkedHabitsPercent !== null) buckets.push(linkedHabitsPercent);
  if (linkedTasksPercent !== null) buckets.push(linkedTasksPercent);
  if (linkedFocusPercent !== null) buckets.push(linkedFocusPercent);

  const percent =
    goal.status === 'completed'
      ? 100
      : buckets.length === 0
      ? 0
      : Math.round(buckets.reduce((a, b) => a + b, 0) / buckets.length);

  return {
    percent,
    milestonesPercent,
    subGoalsPercent,
    linkedHabitsPercent,
    linkedTasksPercent,
    linkedFocusPercent,
    totalFocusHours,
  };
}

export type GoalPacingStatus = 'On Track' | 'Behind' | 'At Risk' | 'Completed' | 'Paused';

export function computeGoalPacing(
  goal: GoalItem,
  progressPercent: number,
  todayIso = formatIsoDate()
): GoalPacingStatus {
  if (goal.status === 'completed' || progressPercent >= 100) return 'Completed';
  if (goal.status === 'paused' || goal.status === 'archived') return 'Paused';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(goal.targetDate)) return 'On Track';

  const daysLeft = diffDaysIso(todayIso, goal.targetDate);
  if (daysLeft < 0) return 'At Risk';

  // Estimate expected pacing from horizon span
  const horizonSpan =
    goal.horizon === 'annual' ? 365 : goal.horizon === 'quarterly' ? 90 : goal.horizon === 'sprint_90' ? 90 : 30;
  const elapsed = Math.max(0, Math.min(horizonSpan, horizonSpan - daysLeft));
  const expectedPct = (elapsed / horizonSpan) * 100;

  if (progressPercent + 25 < expectedPct || (daysLeft <= 7 && progressPercent < 70)) return 'At Risk';
  if (progressPercent + 10 < expectedPct) return 'Behind';
  return 'On Track';
}

export function exportGoalToMarkdown(goal: GoalItem, state: SelfImprovementState): string {
  const prog = getGoalCompositeProgress(goal, state);
  const pacing = computeGoalPacing(goal, prog.percent);
  const lines: string[] = [
    `# ${goal.title}`,
    '',
    `- **Category:** ${goal.category}`,
    `- **Horizon:** ${goal.horizon ?? 'quarterly'}`,
    `- **Status:** ${goal.status ?? 'active'} (${pacing})`,
    `- **Progress:** ${prog.percent}%`,
    `- **Target Date:** ${goal.targetDate}`,
    '',
    '## Why It Matters',
    goal.whyItMatters || '_Not specified_',
    '',
  ];

  if (goal.woop && (goal.woop.wish || goal.woop.outcome || goal.woop.obstacle || goal.woop.ifThenPlan)) {
    lines.push('## WOOP Plan');
    if (goal.woop.wish) lines.push(`- **Wish:** ${goal.woop.wish}`);
    if (goal.woop.outcome) lines.push(`- **Outcome:** ${goal.woop.outcome}`);
    if (goal.woop.obstacle) lines.push(`- **Obstacle:** ${goal.woop.obstacle}`);
    if (goal.woop.ifThenPlan) lines.push(`- **If-Then Plan:** ${goal.woop.ifThenPlan}`);
    lines.push('');
  }

  lines.push('## Milestones & Key Results');
  for (const m of goal.milestones) {
    if (m.kind === 'key_result') {
      lines.push(
        `- [${m.currentValue && m.targetValue && m.currentValue >= m.targetValue ? 'x' : ' '}] ${m.title} — **${m.currentValue ?? 0}/${m.targetValue ?? 1} ${m.unit ?? ''}** (weight ${m.weight ?? 1}${m.dueDate ? `, due ${m.dueDate}` : ''})`
      );
    } else {
      lines.push(`- [${m.done ? 'x' : ' '}] ${m.title}${m.dueDate ? ` (due ${m.dueDate})` : ''}`);
    }
  }
  if (goal.rewardNote) {
    lines.push('', '## Reward', goal.rewardNote);
  }
  if ((goal.weeklyCheckIns ?? []).length > 0) {
    lines.push('', '## Weekly Check-Ins');
    for (const c of goal.weeklyCheckIns ?? []) {
      lines.push(`- **${c.date}** · ${c.progressPercent}% · Confidence ${c.confidence}/10 — ${c.note}`);
    }
  }
  return lines.join('\n');
}

export function exportGoalsToJson(goals: GoalItem[]): string {
  return JSON.stringify(goals, null, 2);
}

// ---------- Bidirectional Relations Resolver ----------

export function getLinkedRelationsForTask(
  task: TaskItem,
  state: SelfImprovementState
): { goals: GoalItem[]; habits: HabitItem[]; notes: RichNote[] } {
  const goalIds = new Set(task.linkedGoalIds ?? []);
  const habitIds = new Set(task.linkedHabitIds ?? []);
  const noteIds = new Set(task.linkedNoteIds ?? []);
  // Also include reverse links declared on goals
  for (const g of state.goals) {
    if ((g.linkedTaskIds ?? []).includes(task.id)) goalIds.add(g.id);
  }
  return {
    goals: state.goals.filter((g) => goalIds.has(g.id)),
    habits: state.habits.filter((h) => habitIds.has(h.id)),
    notes: state.notes.filter((n) => noteIds.has(n.id)),
  };
}

export function getLinkedRelationsForGoal(
  goal: GoalItem,
  state: SelfImprovementState
): { tasks: TaskItem[]; habits: HabitItem[]; notes: RichNote[] } {
  const taskIds = new Set(goal.linkedTaskIds ?? []);
  for (const t of state.tasks) {
    if ((t.linkedGoalIds ?? []).includes(goal.id)) taskIds.add(t.id);
  }
  const habitIds = new Set(goal.linkedHabitIds ?? []);
  const noteIds = new Set(goal.linkedNoteIds ?? []);
  return {
    tasks: state.tasks.filter((t) => taskIds.has(t.id)),
    habits: state.habits.filter((h) => habitIds.has(h.id)),
    notes: state.notes.filter((n) => noteIds.has(n.id)),
  };
}

// ---------- Subhabits Pure Engines (Daily Reset + History + Auto-Complete) ----------

export const MAX_SUB_HABITS = 20;
export const MAX_SUB_HABIT_DATES = 180;
const ISO_DAY_RE = /^\d{4}-\d{2}-\d{2}$/;

/** Normalizes and bounds untrusted subHabits arrays for safe storage and Firestore sync. */
export function normalizeSubHabits(raw: unknown): SubHabitItem[] {
  if (!Array.isArray(raw)) return [];
  const out: SubHabitItem[] = [];
  const seenIds = new Set<string>();
  for (let i = 0; i < raw.length && out.length < MAX_SUB_HABITS; i++) {
    const item = raw[i];
    if (!item || typeof item !== 'object') continue;
    const obj = item as Partial<SubHabitItem>;
    const title = stripControlChars(String(obj.title ?? '')).trim().slice(0, 120);
    if (!title) continue;
    const baseId = stripControlChars(String(obj.id ?? '')).trim().slice(0, 80) || `sub-${i}`;
    if (seenIds.has(baseId)) continue;
    seenIds.add(baseId);
    const note = obj.note ? stripControlChars(String(obj.note)).trim().slice(0, 240) : '';
    const doneDates = Array.isArray(obj.doneDates)
      ? Array.from(
          new Set(
            obj.doneDates
              .filter((d): d is string => typeof d === 'string' && ISO_DAY_RE.test(d.trim()))
              .map((d) => d.trim())
          )
        )
          .sort()
          .slice(-MAX_SUB_HABIT_DATES)
      : [];
    out.push({
      id: baseId,
      title,
      ...(note ? { note } : {}),
      doneDates,
      sortOrder: typeof obj.sortOrder === 'number' && Number.isFinite(obj.sortOrder) ? Math.round(obj.sortOrder) : out.length,
    });
  }
  return out.sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999));
}

export function isSubHabitDoneOn(sub: SubHabitItem, dateIso: string): boolean {
  return (sub.doneDates ?? []).includes(dateIso);
}

export function getSubHabitProgress(
  habit: HabitItem,
  dateIso: string
): { done: number; total: number; percent: number } {
  const subs = habit.subHabits ?? [];
  if (subs.length === 0) return { done: 0, total: 0, percent: 0 };
  const done = subs.filter((s) => isSubHabitDoneOn(s, dateIso)).length;
  return {
    done,
    total: subs.length,
    percent: Math.round((done / subs.length) * 100),
  };
}

export function shouldAutoCompleteParentFromSubHabits(habit: HabitItem, dateIso: string): boolean {
  const subs = habit.subHabits ?? [];
  return subs.length > 0 && subs.every((s) => isSubHabitDoneOn(s, dateIso));
}

export function addSubHabitToState(
  state: SelfImprovementState,
  habitId: string,
  title: string,
  note = ''
): { state: SelfImprovementState; added: SubHabitItem | null } {
  const cleanTitle = stripControlChars(title).trim().slice(0, 120);
  if (!cleanTitle) return { state, added: null };
  const cleanNote = stripControlChars(note).trim().slice(0, 240);
  let created: SubHabitItem | null = null;
  const nextState: SelfImprovementState = {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const current = h.subHabits ?? [];
      if (current.length >= MAX_SUB_HABITS) return h;
      created = {
        id: `sh-${Date.now()}-${current.length}`,
        title: cleanTitle,
        ...(cleanNote ? { note: cleanNote } : {}),
        doneDates: [],
        sortOrder: current.length,
      };
      return { ...h, subHabits: [...current, created] };
    }),
  };
  return { state: nextState, added: created };
}

/**
 * Toggles a subhabit for `dateIso` (resetting naturally each calendar day while preserving
 * up to 180 days of per-day history). When all subhabits are checked for `dateIso`,
 * automatically marks the parent habit as completed (`full`). If a subhabit is unchecked
 * while the parent was completed on `dateIso`, transitions that day to `min` (partial) if
 * any remain checked, or `missed` if none remain checked.
 */
export function toggleSubHabitOnDate(
  state: SelfImprovementState,
  habitId: string,
  subHabitId: string,
  dateIso: string
): { state: SelfImprovementState; autoCompletedParent: boolean; uncheckedParent: boolean } {
  let autoCompletedParent = false;
  let uncheckedParent = false;
  let targetHabitAfter: HabitItem | null = null;
  let toggledOn = false;

  let nextState: SelfImprovementState = {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const nextSubs = (h.subHabits ?? []).map((s) => {
        if (s.id !== subHabitId) return s;
        const set = new Set(s.doneDates ?? []);
        if (set.has(dateIso)) {
          set.delete(dateIso);
          toggledOn = false;
        } else {
          set.add(dateIso);
          toggledOn = true;
        }
        return { ...s, doneDates: Array.from(set).sort().slice(-MAX_SUB_HABIT_DATES) };
      });
      const updated: HabitItem = { ...h, subHabits: nextSubs };
      targetHabitAfter = updated;
      return updated;
    }),
  };

  if (targetHabitAfter) {
    const habit = targetHabitAfter as HabitItem;
    const progress = getSubHabitProgress(habit, dateIso);
    const parentStatus = getHabitDayStatus(habit, dateIso);
    if (toggledOn && shouldAutoCompleteParentFromSubHabits(habit, dateIso) && parentStatus !== 'full') {
      nextState = upsertHabitLog(nextState, habitId, {
        date: dateIso,
        status: 'full',
        ...(habit.targetType && habit.targetType !== 'boolean' ? { value: habit.targetValue ?? 1 } : {}),
      });
      autoCompletedParent = true;
    } else if (!toggledOn && (parentStatus === 'full' || parentStatus === 'min')) {
      const nextStatus: HabitLogStatus = progress.done > 0 ? 'min' : 'missed';
      if (nextStatus !== parentStatus) {
        nextState = upsertHabitLog(nextState, habitId, {
          date: dateIso,
          status: nextStatus,
          ...(habit.targetType && habit.targetType !== 'boolean'
            ? { value: nextStatus === 'min' ? habit.minTargetValue ?? 1 : 0 }
            : {}),
        });
        if (parentStatus === 'full') uncheckedParent = true;
      }
    }
  }

  return { state: nextState, autoCompletedParent, uncheckedParent };
}

export function updateSubHabit(
  state: SelfImprovementState,
  habitId: string,
  subHabitId: string,
  patch: { title?: string; note?: string }
): SelfImprovementState {
  return {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const nextSubs = (h.subHabits ?? []).map((s) => {
        if (s.id !== subHabitId) return s;
        const nextTitle =
          patch.title !== undefined ? stripControlChars(patch.title).trim().slice(0, 120) || s.title : s.title;
        const nextNote =
          patch.note !== undefined ? stripControlChars(patch.note).trim().slice(0, 240) : s.note ?? '';
        return {
          ...s,
          title: nextTitle,
          ...(nextNote ? { note: nextNote } : { note: undefined }),
        };
      });
      return { ...h, subHabits: nextSubs };
    }),
  };
}

export function reorderSubHabits(
  state: SelfImprovementState,
  habitId: string,
  orderedIds: string[]
): SelfImprovementState {
  const rank = new Map<string, number>();
  orderedIds.forEach((id, idx) => rank.set(id, idx));
  return {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const nextSubs = [...(h.subHabits ?? [])]
        .map((s) => ({ ...s, sortOrder: rank.has(s.id) ? rank.get(s.id)! : 999 }))
        .sort((a, b) => (a.sortOrder ?? 999) - (b.sortOrder ?? 999))
        .map((s, idx) => ({ ...s, sortOrder: idx }));
      return { ...h, subHabits: nextSubs };
    }),
  };
}

export function removeSubHabit(
  state: SelfImprovementState,
  habitId: string,
  subHabitId: string
): SelfImprovementState {
  return {
    ...state,
    habits: state.habits.map((h) => {
      if (h.id !== habitId) return h;
      const remaining = (h.subHabits ?? [])
        .filter((s) => s.id !== subHabitId)
        .map((s, idx) => ({ ...s, sortOrder: idx }));
      return { ...h, subHabits: remaining };
    }),
  };
}

// ---------- Task Subtask Controls (Rename, Reorder, Promote, Delete Tree) ----------

export function renameTaskTitle(state: SelfImprovementState, taskId: string, newTitle: string): SelfImprovementState {
  const clean = stripControlChars(newTitle).trim().slice(0, 160);
  if (!clean) return state;
  return {
    ...state,
    tasks: state.tasks.map((t) => (t.id === taskId ? { ...t, title: clean } : t)),
  };
}

export function promoteSubtaskToStandalone(state: SelfImprovementState, subtaskId: string): SelfImprovementState {
  return {
    ...state,
    tasks: state.tasks.map((t) =>
      t.id === subtaskId ? { ...t, parentTaskId: null, isInbox: false } : t
    ),
  };
}

export function reorderSubtasks(
  state: SelfImprovementState,
  parentTaskId: string,
  orderedChildIds: string[]
): SelfImprovementState {
  const rank = new Map<string, number>();
  orderedChildIds.forEach((id, idx) => rank.set(id, idx));
  return {
    ...state,
    tasks: state.tasks.map((t) =>
      t.parentTaskId === parentTaskId && rank.has(t.id)
        ? { ...t, sortOrder: rank.get(t.id)! }
        : t
    ),
  };
}

/** Recursively collects a task and all descendant subtask IDs (cycle-safe) for safe delete & undo. */
export function collectTaskTreeIds(tasks: TaskItem[], rootId: string): Set<string> {
  const ids = new Set<string>([rootId]);
  const queue = [rootId];
  while (queue.length > 0) {
    const curr = queue.shift()!;
    for (const t of tasks) {
      if (t.parentTaskId === curr && !ids.has(t.id)) {
        ids.add(t.id);
        queue.push(t.id);
      }
    }
  }
  return ids;
}

export function removeTaskWithChildren(state: SelfImprovementState, taskId: string): SelfImprovementState {
  const removeSet = collectTaskTreeIds(state.tasks, taskId);
  return {
    ...state,
    tasks: state.tasks.filter((t) => !removeSet.has(t.id)),
  };
}

