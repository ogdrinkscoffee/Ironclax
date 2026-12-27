import assert from 'node:assert/strict';
import test from 'node:test';
import {
  applyAutoRolloverOverdue,
  computeGoalPacing,
  computeHabitStrength,
  computeHabitStreakWithPauses,
  computeHabitXpAndBadges,
  computeNextTaskRecurrenceDate,
  evaluateSmartTaskFilter,
  exportGoalToMarkdown,
  exportHabitsToCsv,
  getGoalCompositeProgress,
  getSubtaskProgress,
  getUnresolvedBlockers,
  isHabitDueOnDate,
  isSafeHttpUrl,
  logHabitRelapse,
  parseQuickAddTask,
  resolveEisenhowerQuadrant,
  sanitizeCoverBanner,
  shouldSkipHabitReminder,
  toggleHabitFreezeDate,
  upsertHabitLog,
} from './growthEngines';
import { createInitialSelfImprovementState, HabitItem, TaskItem } from './selfImprovementEngine';
import { applyCloudSelfImprovementToLocal, buildCloudSelfImprovementDocument } from './cloudSyncEngine';

test('computeHabitStrength rewards full and minimum check-ins and preserves during freeze/vacation', () => {
  const anchor = '2026-12-20';
  const h: HabitItem = {
    id: 'h1',
    title: 'Read 20 pages',
    category: 'Focus',
    completedDates: [],
    logs: [],
  };
  assert.equal(computeHabitStrength(h, anchor), 0);

  let state = createInitialSelfImprovementState(anchor);
  state = { ...state, habits: [h] };
  for (let i = 0; i < 15; i++) {
    const d = `2026-12-${String(20 - i).padStart(2, '0')}`;
    state = upsertHabitLog(state, 'h1', { date: d, status: i % 2 === 0 ? 'full' : 'min' });
  }
  const sWithLogs = computeHabitStrength(state.habits[0], anchor);
  assert.ok(sWithLogs > 35 && sWithLogs < 90, `expected moderate-high strength, got ${sWithLogs}`);

  const sWithVacation = computeHabitStrength(state.habits[0], '2026-12-25', {
    vacationPauseEnabled: true,
    vacationPauseStart: '2026-12-21',
    vacationPauseEnd: '2026-12-25',
  });
  assert.equal(sWithVacation, sWithLogs);
});

test('computeHabitStreakWithPauses respects freeze days and vacation pause', () => {
  const h: HabitItem = {
    id: 'h2',
    title: 'Workout',
    category: 'Health',
    completedDates: ['2026-12-16', '2026-12-17', '2026-12-19', '2026-12-20'],
    freezeDates: ['2026-12-18'],
  };
  assert.equal(computeHabitStreakWithPauses(h, '2026-12-20'), 4);
  assert.equal(shouldSkipHabitReminder(h, '2026-12-20'), true);
  assert.equal(shouldSkipHabitReminder(h, '2026-12-15'), false);

  const hWeekday: HabitItem = {
    ...h,
    scheduleType: 'weekdays',
    scheduleWeekdays: [1, 3, 5], // Mon Wed Fri
  };
  assert.equal(isHabitDueOnDate(hWeekday, '2026-12-21'), true); // Mon
  assert.equal(isHabitDueOnDate(hWeekday, '2026-12-22'), false); // Tue
});

test('logHabitRelapse records trigger and toggleHabitFreezeDate toggles freeze', () => {
  let state = createInitialSelfImprovementState('2026-12-20');
  const firstId = state.habits[0].id;
  state = logHabitRelapse(state, firstId, 'Late night boredom', 'Put charger in hallway', '2026-12-20');
  assert.equal(state.habits[0].relapseLogs?.[0].trigger, 'Late night boredom');
  assert.equal(state.habits[0].logs?.[0].status, 'missed');

  state = toggleHabitFreezeDate(state, firstId, '2026-12-20');
  assert.deepEqual(state.habits[0].freezeDates, ['2026-12-20']);
  state = toggleHabitFreezeDate(state, firstId, '2026-12-20');
  assert.deepEqual(state.habits[0].freezeDates, []);
});

test('parseQuickAddTask extracts dates, times, tags, context, estimate, energy, and priority', () => {
  const parsed = parseQuickAddTask(
    'Draft sprint spec tomorrow 14:30 #work #docs @desk ~45m ^high !high',
    '2026-12-20'
  );
  assert.equal(parsed.title, 'Draft sprint spec');
  assert.equal(parsed.dueDate, '2026-12-21');
  assert.equal(parsed.dueTime, '14:30');
  assert.equal(parsed.priority, 'High');
  assert.deepEqual(parsed.tags, ['work', 'docs']);
  assert.equal(parsed.contextTag, '@desk');
  assert.equal(parsed.estimatedMinutes, 45);
  assert.equal(parsed.energyLevel, 'high');
});

test('computeNextTaskRecurrenceDate supports monthly, interval, and after_completion', () => {
  assert.equal(computeNextTaskRecurrenceDate('monthly', '2026-01-15', '2026-01-16'), '2026-02-15');
  assert.equal(computeNextTaskRecurrenceDate('interval', '2026-12-01', '2026-12-05', 4), '2026-12-05');
  assert.equal(computeNextTaskRecurrenceDate('after_completion', '2026-12-01', '2026-12-05', 3), '2026-12-08');
  assert.equal(computeNextTaskRecurrenceDate('none', '2026-12-01'), null);
});

test('getSubtaskProgress and getUnresolvedBlockers are cycle-safe and accurate', () => {
  const tasks: TaskItem[] = [
    { id: 'p', title: 'Parent', priority: 'High', category: 'Work', dueTime: '', completed: false },
    { id: 'c1', title: 'Child 1', priority: 'Medium', category: 'Work', dueTime: '', completed: true, parentTaskId: 'p' },
    { id: 'c2', title: 'Child 2', priority: 'Medium', category: 'Work', dueTime: '', completed: false, parentTaskId: 'p', blockedByIds: ['b1'] },
    { id: 'g1', title: 'Grandchild', priority: 'Low', category: 'Work', dueTime: '', completed: true, parentTaskId: 'c2' },
    { id: 'b1', title: 'Blocker', priority: 'High', category: 'Work', dueTime: '', completed: false },
  ];
  const prog = getSubtaskProgress(tasks, 'p');
  assert.equal(prog.done, 2);
  assert.equal(prog.total, 3);
  assert.equal(prog.percent, 67);
  assert.equal(getUnresolvedBlockers(tasks[2], tasks).length, 1);

  assert.equal(resolveEisenhowerQuadrant(tasks[4], '2026-12-20'), 'schedule');
  const filtered = evaluateSmartTaskFilter(tasks, { priority: 'High', status: 'active' }, '2026-12-20');
  assert.equal(filtered.length, 2);
});

test('applyAutoRolloverOverdue moves overdue incomplete tasks to today', () => {
  const tasks: TaskItem[] = [
    { id: '1', title: 'Old', priority: 'High', category: 'Work', dueTime: '', dueDate: '2026-12-10', completed: false },
    { id: '2', title: 'Done old', priority: 'Low', category: 'Work', dueTime: '', dueDate: '2026-12-10', completed: true },
  ];
  const { tasks: rolled, rolledCount } = applyAutoRolloverOverdue(tasks, '2026-12-20');
  assert.equal(rolledCount, 1);
  assert.equal(rolled[0].dueDate, '2026-12-20');
  assert.equal(rolled[1].dueDate, '2026-12-10');
});

test('goal composite OKR rollup, pacing, markdown export, and XP/badges work together', () => {
  const state = createInitialSelfImprovementState('2026-12-20');
  const goal = {
    id: 'g-okr',
    title: 'Ship v4',
    category: 'Career & Study' as const,
    targetDate: '2026-12-22',
    whyItMatters: 'Focus output',
    horizon: 'monthly' as const,
    status: 'active' as const,
    milestones: [
      { id: 'm1', title: 'Pages read', done: false, kind: 'key_result' as const, currentValue: 50, targetValue: 100, unit: 'pages', weight: 2 },
      { id: 'm2', title: 'Spec approved', done: true, weight: 1 },
    ],
    autoRollup: { includeLinkedHabits: false, includeLinkedTasks: false, targetFocusHours: 0 },
  };
  const nextState = { ...state, goals: [goal] };
  const prog = getGoalCompositeProgress(goal, nextState);
  assert.equal(prog.milestonesPercent, 67); // (2*0.5 + 1*1)/3 = 66.7 -> 67%
  assert.equal(computeGoalPacing(goal, prog.percent, '2026-12-20'), 'At Risk');

  const md = exportGoalToMarkdown(goal, nextState);
  assert.match(md, /# Ship v4/);
  assert.match(md, /50\/100 pages/);

  const csv = exportHabitsToCsv(state.habits, state.habitSettings);
  assert.match(csv, /Strength %/);

  const xp = computeHabitXpAndBadges(nextState);
  assert.ok(xp.totalXp > 0);
  assert.ok(xp.badges.length >= 6);
});

test('safety helpers reject dangerous URLs and cloud sync round-trips extended Growth fields', () => {
  assert.equal(isSafeHttpUrl('https://example.com/doc'), true);
  assert.equal(isSafeHttpUrl('javascript:alert(1)'), false);
  assert.equal(sanitizeCoverBanner('preset:emerald'), 'preset:emerald');
  assert.equal(sanitizeCoverBanner('data:image/png;base64,abc'), '');
  assert.equal(sanitizeCoverBanner('javascript:alert(1)'), '');

  const state = createInitialSelfImprovementState('2026-12-20');
  state.northStarGoalIds = ['goal-1'];
  state.autoRolloverOverdue = true;
  state.habitSettings = { vacationPauseEnabled: true, vacationPauseStart: '2026-12-21', vacationPauseEnd: '2026-12-28' };
  state.habitStacks = [{ id: 'st-1', title: 'Morning Reset', timeOfDay: 'morning', steps: [{ habitId: state.habits[0].id, durationSeconds: 300, order: 0 }] }];

  const doc = buildCloudSelfImprovementDocument({ ownerId: 'u1', state });
  const restored = applyCloudSelfImprovementToLocal(doc as unknown as Record<string, unknown>);
  assert.deepEqual(restored.northStarGoalIds, ['goal-1']);
  assert.equal(restored.autoRolloverOverdue, true);
  assert.equal(restored.habitSettings?.vacationPauseEnabled, true);
  assert.equal(restored.habitStacks?.[0].title, 'Morning Reset');
});
