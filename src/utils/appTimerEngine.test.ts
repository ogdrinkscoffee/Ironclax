import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_APP_TIMER_INTEGRITY,
  advanceAppTimerTick,
  computeNextResetEpochMs,
  computeTimerDayKey,
  createEmptyTimerRuntimeState,
  decideTimerEditTransition,
  deriveLegacyAppTimeLimits,
  effectiveDailyLimitMinutes,
  evaluateAppTimerStatus,
  evaluateClockIntegrity,
  rolloverTimerRuntimeIfNeeded,
  sanitizeAppTimerPolicy,
} from './appTimerEngine';

test('custom daily reset hour shifts logical day key cleanly', () => {
  const beforeReset = new Date(2026, 5, 10, 3, 59, 0).getTime();
  const afterReset = new Date(2026, 5, 10, 4, 0, 0).getTime();
  assert.equal(computeTimerDayKey(beforeReset, 4), '2026-06-09');
  assert.equal(computeTimerDayKey(afterReset, 4), '2026-06-10');
  const nextReset = new Date(computeNextResetEpochMs(afterReset, 4));
  assert.equal(nextReset.getDate(), 11);
  assert.equal(nextReset.getHours(), 4);
});

test('weekday and weekend limits split properly and derive legacy limits', () => {
  const wednesday = new Date(2026, 5, 10, 12, 0, 0).getTime();
  const saturday = new Date(2026, 5, 13, 12, 0, 0).getTime();
  const policy = sanitizeAppTimerPolicy({
    resetHour: 0,
    rules: {
      'com.example.chat': {
        enabled: true,
        weekdayLimitMinutes: 30,
        weekendLimitMinutes: 90,
        sessionCapMinutes: 0,
        breakCooldownMinutes: 0,
        warnAt5Min: true,
        warnAt1Min: true,
      },
    },
    groups: [],
    integrity: DEFAULT_APP_TIMER_INTEGRITY,
  });
  assert.equal(effectiveDailyLimitMinutes(policy.rules['com.example.chat'], wednesday, 0), 30);
  assert.equal(effectiveDailyLimitMinutes(policy.rules['com.example.chat'], saturday, 0), 90);
  assert.deepEqual(deriveLegacyAppTimeLimits(policy, wednesday), { 'com.example.chat': 30 });
  assert.deepEqual(deriveLegacyAppTimeLimits(policy, saturday), { 'com.example.chat': 90 });
});

test('shared group budget pools usage across apps and blocks all members', () => {
  const now = new Date(2026, 5, 10, 12, 0, 0).getTime();
  const policy = sanitizeAppTimerPolicy({
    resetHour: 0,
    rules: {},
    groups: [
      {
        id: 'social',
        name: 'Social',
        packages: ['com.app.a', 'com.app.b'],
        weekdayLimitMinutes: 20,
        weekendLimitMinutes: 40,
        sessionCapMinutes: 0,
        breakCooldownMinutes: 0,
      },
    ],
    integrity: DEFAULT_APP_TIMER_INTEGRITY,
  });
  let rt = createEmptyTimerRuntimeState(now, 0, 1000);
  rt = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.a',
    deltaSeconds: 12 * 60,
    nowWallMs: now + 12 * 60_000,
    nowElapsedMs: 1000 + 12 * 60_000,
  }).runtime;
  const tickB = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.b',
    deltaSeconds: 8 * 60,
    nowWallMs: now + 20 * 60_000,
    nowElapsedMs: 1000 + 20 * 60_000,
  });
  assert.equal(tickB.evaluation.blocked, true);
  assert.equal(tickB.evaluation.reason, 'group_limit');
  assert.equal(tickB.evaluation.groupName, 'Social');
});

test('session cap triggers mandatory break cooldown and dedupes 5m and 1m warnings', () => {
  const now = new Date(2026, 5, 10, 12, 0, 0).getTime();
  const policy = sanitizeAppTimerPolicy({
    resetHour: 0,
    rules: {
      'com.app.video': {
        enabled: true,
        weekdayLimitMinutes: 60,
        weekendLimitMinutes: 60,
        sessionCapMinutes: 15,
        breakCooldownMinutes: 10,
        warnAt5Min: true,
        warnAt1Min: true,
      },
    },
    groups: [],
    integrity: DEFAULT_APP_TIMER_INTEGRITY,
  });
  let rt = createEmptyTimerRuntimeState(now, 0, 500);
  const w5 = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.video',
    deltaSeconds: 10 * 60,
    nowWallMs: now + 10 * 60_000,
    nowElapsedMs: 500 + 10 * 60_000,
  });
  assert.equal(w5.emittedWarning, '5m');
  rt = w5.runtime;
  const w5Dup = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.video',
    deltaSeconds: 30,
    nowWallMs: now + 630_000,
    nowElapsedMs: 500 + 630_000,
  });
  assert.equal(w5Dup.emittedWarning, 'none');
  rt = w5Dup.runtime;
  const w1 = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.video',
    deltaSeconds: 220,
    nowWallMs: now + 850_000,
    nowElapsedMs: 500 + 850_000,
  });
  assert.equal(w1.emittedWarning, '1m');
  rt = w1.runtime;
  const capped = advanceAppTimerTick({
    policy,
    runtime: rt,
    packageName: 'com.app.video',
    deltaSeconds: 60,
    nowWallMs: now + 910_000,
    nowElapsedMs: 500 + 910_000,
  });
  assert.equal(capped.evaluation.blocked, true);
  assert.equal(capped.evaluation.reason, 'session_break');
  assert.equal(capped.evaluation.breakRemainingSeconds, 600);
});

test('integrity checks fail closed on missing permissions or clock rollback while exempting emergency calls', () => {
  const now = new Date(2026, 5, 10, 12, 0, 0).getTime();
  const policy = sanitizeAppTimerPolicy({
    resetHour: 0,
    rules: {
      'com.app.mail': {
        enabled: true,
        weekdayLimitMinutes: 60,
        weekendLimitMinutes: 60,
        sessionCapMinutes: 0,
        breakCooldownMinutes: 0,
        warnAt5Min: true,
        warnAt1Min: true,
      },
      'com.android.dialer': {
        enabled: true,
        weekdayLimitMinutes: 1,
        weekendLimitMinutes: 1,
        sessionCapMinutes: 0,
        breakCooldownMinutes: 0,
        warnAt5Min: true,
        warnAt1Min: true,
      },
    },
    groups: [],
    integrity: DEFAULT_APP_TIMER_INTEGRITY,
  });
  const rt = createEmptyTimerRuntimeState(now, 0, 10_000);
  const noUsage = evaluateAppTimerStatus({
    policy,
    runtime: rt,
    packageName: 'com.app.mail',
    nowMs: now,
    usageStatsGranted: false,
    accessibilityEnabled: true,
  });
  assert.equal(noUsage.blocked, true);
  assert.equal(noUsage.reason, 'missing_usage_stats');

  const noA11y = evaluateAppTimerStatus({
    policy,
    runtime: rt,
    packageName: 'com.app.mail',
    nowMs: now,
    usageStatsGranted: true,
    accessibilityEnabled: false,
  });
  assert.equal(noA11y.blocked, true);
  assert.equal(noA11y.reason, 'missing_accessibility');

  const dialerEval = evaluateAppTimerStatus({
    policy,
    runtime: { ...rt, clockTamperActive: true },
    packageName: 'com.android.dialer',
    nowMs: now,
    exemptPackages: new Set(['com.android.dialer']),
    usageStatsGranted: false,
    accessibilityEnabled: false,
  });
  assert.equal(dialerEval.exempt, true);
  assert.equal(dialerEval.blocked, false);

  const rollback = evaluateClockIntegrity(now, 10_000, now - 300_000, 15_000);
  assert.equal(rollback.tamperDetected, true);
});

test('release friction gates loosening edits while allowing tightening edits immediately', () => {
  const prev = sanitizeAppTimerPolicy({
    resetHour: 4,
    rules: {
      'com.app.chat': {
        enabled: true,
        weekdayLimitMinutes: 30,
        weekendLimitMinutes: 60,
        sessionCapMinutes: 15,
        breakCooldownMinutes: 10,
        warnAt5Min: true,
        warnAt1Min: true,
      },
    },
    groups: [],
    integrity: DEFAULT_APP_TIMER_INTEGRITY,
  });
  const tighter = {
    ...prev,
    rules: { 'com.app.chat': { ...prev.rules['com.app.chat'], weekdayLimitMinutes: 20 } },
  };
  assert.equal(decideTimerEditTransition(prev, tighter, true, true).allowedImmediately, true);

  const looser = {
    ...prev,
    rules: { 'com.app.chat': { ...prev.rules['com.app.chat'], weekdayLimitMinutes: 45 } },
  };
  const gate = decideTimerEditTransition(prev, looser, true, true);
  assert.equal(gate.requiresReleaseGate, true);
  assert.ok(gate.looseningReasons.includes('weekday_limit_raised:com.app.chat'));
});

test('sanitization clamps bounds, hydrates legacy limits, and preserves tamper flag on day rollover', () => {
  const hydrated = sanitizeAppTimerPolicy(undefined, { 'com.app.legacy': 99999 });
  assert.equal(hydrated.rules['com.app.legacy'].weekdayLimitMinutes, 1440);
  const day1 = new Date(2026, 5, 10, 12, 0, 0).getTime();
  const day2 = new Date(2026, 5, 11, 12, 0, 0).getTime();
  const rt = {
    ...createEmptyTimerRuntimeState(day1, 0, 100),
    dailyUsageSeconds: { 'com.app.legacy': 500 },
    clockTamperActive: true,
  };
  const rolled = rolloverTimerRuntimeIfNeeded(rt, day2, 0);
  assert.equal(Object.keys(rolled.dailyUsageSeconds).length, 0);
  assert.equal(rolled.clockTamperActive, true);
});
