import assert from 'node:assert/strict';
import test from 'node:test';
import {
  ALL_DAYS_MASK,
  DEFAULT_ALLOWED_SCHEDULE_POLICY,
  DEFAULT_BLOCK_SCREEN_POLICY,
  DEFAULT_FOCUS_PROFILES_POLICY,
  DEFAULT_SHIELD_SUITE_POLICY,
  WEEKDAYS_MASK,
  calculateEarnedMinutes,
  decideGuardSuiteEditTransition,
  distanceMeters,
  evaluateAllowedSchedule,
  formatPartnerSummaryReport,
  generateMathChallenge,
  isWindowActiveAt,
  matchUrlPolicy,
  resolveActiveFocusProfile,
  sanitizeBlockScreenPolicy,
  sanitizeFocusProfilesPolicy,
  sanitizeShieldSuitePolicy,
} from './guardSuiteEngine';

test('Allowed app schedules handle daytime and midnight-crossing windows plus grace warning', () => {
  // Wednesday 18:59 local time
  const wedEvening = new Date(2026, 11, 30, 18, 59, 0).getTime();
  // Thursday 02:30 local time
  const thuEarly = new Date(2026, 11, 31, 2, 30, 0).getTime();

  const overnight = { dayMask: WEEKDAYS_MASK, startMinute: 22 * 60, endMinute: 6 * 60 };
  assert.equal(isWindowActiveAt(overnight, wedEvening), false);
  assert.equal(isWindowActiveAt(overnight, thuEarly), true);

  const policy = {
    ...DEFAULT_ALLOWED_SCHEDULE_POLICY,
    enabled: true,
    graceWarningMinutes: 5,
    appWindows: {
      'com.social.app': [{ dayMask: ALL_DAYS_MASK, startMinute: 18 * 60, endMinute: 19 * 60 }],
    },
  };
  const inside = evaluateAllowedSchedule(policy, 'com.social.app', [], wedEvening);
  assert.equal(inside.allowed, true);
  assert.equal(inside.graceWarning, true);
  assert.equal(inside.minutesRemaining, 1);

  const outside = evaluateAllowedSchedule(policy, 'com.social.app', [], thuEarly);
  assert.equal(outside.allowed, false);
  assert.equal(outside.reason, 'outside_window');
});

test('Focus profiles activate by recurring window, Wi-Fi SSID, GPS geofence, and quick pause override', () => {
  const now = new Date(2026, 11, 30, 10, 0, 0).getTime(); // Wednesday 10:00
  const policy = sanitizeFocusProfilesPolicy({
    enabled: true,
    profiles: [
      {
        id: 'deep',
        name: 'Deep Work',
        allowedPackages: ['com.docs.app'],
        windows: [{ dayMask: WEEKDAYS_MASK, startMinute: 9 * 60, endMinute: 12 * 60 }],
        wifiSsids: ['Office-5G'],
        geofence: {
          enabled: true,
          label: 'Library',
          latitude: 37.7749,
          longitude: -122.4194,
          radiusMeters: 200,
        },
        chargingOnly: false,
        bedtimeOnly: true,
      },
    ],
  });

  assert.equal(resolveActiveFocusProfile(policy, { nowMs: now })?.name, 'Deep Work');
  assert.equal(
    resolveActiveFocusProfile(
      { ...policy, pauseNextSessionUntilMs: now + 60_000 },
      { nowMs: now }
    ),
    null
  );
  assert.ok(distanceMeters(37.7749, -122.4194, 37.7752, -122.4194) < 100);
  assert.equal(
    resolveActiveFocusProfile(
      {
        ...policy,
        profiles: [{ ...policy.profiles[0], windows: [] }],
      },
      { nowMs: now, currentWifiSsid: 'office-5g' }
    )?.id,
    'deep'
  );
  assert.equal(
    resolveActiveFocusProfile(
      {
        ...policy,
        profiles: [{ ...policy.profiles[0], windows: [] }],
      },
      { nowMs: now, latitude: 37.7751, longitude: -122.4194 }
    )?.id,
    'deep'
  );
});

test('URL policy enforces category packs, custom wildcards, allowlist overrides, and SafeSearch redirects', () => {
  const shield = sanitizeShieldSuitePolicy({
    ...DEFAULT_SHIELD_SUITE_POLICY,
    categoryPacks: {
      adult: true,
      gambling: true,
      socialVideo: false,
      gamingShoppingNewsDating: false,
    },
    customBlockedUrls: ['*.badsite.com', 'reddit.com/r/nsfw*'],
    customAllowedUrls: ['docs.badsite.com'],
  });

  assert.equal(matchUrlPolicy(shield, 'https://pornhub.com/view').blocked, true);
  assert.equal(matchUrlPolicy(shield, 'https://bet365.com').category, 'gambling');
  assert.equal(matchUrlPolicy(shield, 'https://sub.badsite.com/page').blocked, true);
  assert.equal(matchUrlPolicy(shield, 'https://docs.badsite.com/guide').blocked, false);
  assert.equal(matchUrlPolicy(shield, 'https://docs.badsite.com/guide').reason, 'allowlist_override');
  assert.equal(
    matchUrlPolicy(shield, 'https://www.google.com/search?q=focus').reason,
    'safesearch_redirect'
  );
  assert.equal(
    matchUrlPolicy(shield, 'https://www.youtube.com/watch?v=123').redirectUrl?.includes('restrict=strict'),
    true
  );
});

test('Earned time, math challenges, partner summary, and block screen sanitization stay deterministic', () => {
  assert.equal(calculateEarnedMinutes(DEFAULT_SHIELD_SUITE_POLICY.controlledBreaks, 2, 35), 30);
  const math = generateMathChallenge(14);
  assert.ok(math.prompt.includes('+') || math.prompt.includes('-'));
  assert.ok(Number.isFinite(Number(math.answer)));

  const block = sanitizeBlockScreenPolicy({
    mode: 'popup_card',
    breathingSeconds: 999,
    redirectTarget: 'goals',
    whyStatement: 'Protect mornings',
  });
  assert.equal(block.mode, 'popup_card');
  assert.equal(block.breathingSeconds, 60);
  assert.equal(block.redirectTarget, 'goals');

  const report = formatPartnerSummaryReport({
    deviceLabel: 'Pixel 8',
    cleanStreakDays: 12,
    blockedAttemptsToday: 4,
    tamperWarningsCount: 0,
    activeFocusName: 'Deep Work',
    enabledPacks: ['Adult', 'Gambling'],
  });
  assert.ok(report.includes('Clean streak: 12 days'));
  assert.ok(report.includes('Deep Work'));
});

test('Release friction gates loosening of active schedules, strict guards, and partner approval', () => {
  const prev = {
    allowedSchedulePolicy: { ...DEFAULT_ALLOWED_SCHEDULE_POLICY, enabled: true },
    blockScreenPolicy: DEFAULT_BLOCK_SCREEN_POLICY,
    focusProfilesPolicy: { ...DEFAULT_FOCUS_PROFILES_POLICY, enabled: true },
    shieldSuitePolicy: {
      ...DEFAULT_SHIELD_SUITE_POLICY,
      partner: { ...DEFAULT_SHIELD_SUITE_POLICY.partner, requireCodeToWeaken: true },
    },
  };
  const next = {
    ...prev,
    allowedSchedulePolicy: { ...prev.allowedSchedulePolicy, enabled: false },
    shieldSuitePolicy: {
      ...prev.shieldSuitePolicy,
      safeSearchEnabled: false,
      partner: { ...prev.shieldSuitePolicy.partner, requireCodeToWeaken: false },
    },
  };
  const blocked = decideGuardSuiteEditTransition(prev, next, true, true);
  assert.equal(blocked.requiresGate, true);
  assert.ok(blocked.reasons.includes('allowed_schedule_disabled'));
  assert.ok(blocked.reasons.includes('safesearch_disabled'));
  assert.ok(blocked.reasons.includes('partner_code_gate_disabled'));

  const allowedWhenOff = decideGuardSuiteEditTransition(prev, next, false, true);
  assert.equal(allowedWhenOff.allowedImmediately, true);
});
