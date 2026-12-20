import assert from 'node:assert/strict';
import test from 'node:test';
import {
  KIOSK_BROWSER_PACKAGE,
  advanceAppUsage,
  createInitialKioskState,
  ensureUsageDateCurrent,
  getLocalDateIso,
  launchApp,
  setAppTimeLimit,
} from './kioskEngine';
import {
  build7DayUsageAnalytics,
  formatAxisMinutes,
  formatDurationCompact,
} from './usageAnalytics';
import { buildDeviceSyncPayload, generatePinSalt, hashPinWithSalt } from './cloudSyncEngine';
import type { CloudDeviceSnapshot } from './cloudSyncEngine';

test('rollover preserves yesterday screen time and blocked attempts into dailyUsageHistory', () => {
  const dayOneMs = new Date(2026, 4, 10, 14, 0, 0).getTime();
  const dayTwoMs = new Date(2026, 4, 11, 9, 0, 0).getTime();
  const dayOneIso = getLocalDateIso(dayOneMs);
  const dayTwoIso = getLocalDateIso(dayTwoMs);

  let state = createInitialKioskState();
  state = { ...state, usageDateIso: dayOneIso };
  state = setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 5, '14:00:00', dayOneMs).nextState;
  state = launchApp(state, KIOSK_BROWSER_PACKAGE, '14:01:00', dayOneMs);
  state = advanceAppUsage(state, KIOSK_BROWSER_PACKAGE, 300, '14:06:00', dayOneMs);
  state = launchApp(state, KIOSK_BROWSER_PACKAGE, '14:07:00', dayOneMs); // blocked re-launch (+1 block)

  assert.equal(state.blockedAttemptsToday, 2);
  assert.equal(state.appUsageSeconds[KIOSK_BROWSER_PACKAGE], 300);

  const rolled = ensureUsageDateCurrent(state, dayTwoIso);
  assert.equal(rolled.usageDateIso, dayTwoIso);
  assert.equal(rolled.blockedAttemptsToday, 0);
  assert.deepEqual(rolled.appUsageSeconds, {});
  assert.ok(rolled.dailyUsageHistory?.some((d) => d.date === dayOneIso && d.screenTimeSeconds === 300 && d.blockedEvents === 2));
});

test('advanceAppUsage still records screenTimeSeconds and history when no daily limit is set', () => {
  const dayMs = new Date(2026, 4, 12, 11, 0, 0).getTime();
  const dayIso = getLocalDateIso(dayMs);
  let state = createInitialKioskState();
  state = { ...state, usageDateIso: dayIso };
  state = advanceAppUsage(state, KIOSK_BROWSER_PACKAGE, 180, '11:03:00', dayMs);

  assert.equal(state.appUsageSeconds[KIOSK_BROWSER_PACKAGE], 180);
  assert.deepEqual(state.dailyUsageHistory, [
    { date: dayIso, screenTimeSeconds: 180, blockedEvents: 0 },
  ]);
});

test('build7DayUsageAnalytics produces exact 7 local days and totals from local and Android snapshots', async () => {
  const anchor = new Date(2026, 4, 15, 16, 0, 0); // 2026-05-15 -> range 2026-05-09 .. 2026-05-15
  const localState = {
    ...createInitialKioskState(),
    usageDateIso: '2026-05-15',
    appUsageSeconds: { 'com.enterprise.pos': 1800 }, // 30m
    blockedAttemptsToday: 3,
    dailyUsageHistory: [
      { date: '2026-05-10', screenTimeSeconds: 3600, blockedEvents: 4 },
      { date: '2026-05-14', screenTimeSeconds: 5400, blockedEvents: 2 },
    ],
  };

  const localSummary = build7DayUsageAnalytics({
    localKioskState: localState,
    anchorDate: anchor,
  });

  assert.equal(localSummary.points.length, 7);
  assert.equal(localSummary.points[0].date, '2026-05-09');
  assert.equal(localSummary.points[6].date, '2026-05-15');
  assert.equal(localSummary.points[6].isToday, true);
  assert.equal(localSummary.points[1].screenTimeMinutes, 60);
  assert.equal(localSummary.points[1].blockedEvents, 4);
  assert.equal(localSummary.totalScreenTimeSeconds, 10800); // 30m + 60m + 90m = 180m
  assert.equal(localSummary.totalBlockedEvents, 9);
  assert.equal(localSummary.blockedToday, 3);
  assert.equal(localSummary.hasAnyData, true);
  assert.equal(localSummary.sourceKind, 'web_simulator');

  // Verify Android remote snapshot prefers remote telemetry and preserves 7-day breakdown
  const salt = generatePinSalt();
  const hash = await hashPinWithSalt('1234', salt);
  const payload = buildDeviceSyncPayload({
    state: localState,
    ownerId: 'uid_1',
    deviceId: 'android-pixel',
    platform: 'android',
    adminPinSalt: salt,
    adminPinHash: hash,
    source: 'mobile_app',
  });
  const androidSnap: CloudDeviceSnapshot = {
    ...payload,
    dailyUsageHistory: [
      { date: '2026-05-11', screenTimeSeconds: 7200, blockedEvents: 5 },
      { date: '2026-05-15', screenTimeSeconds: 2700, blockedEvents: 6 },
    ],
    appUsageSeconds: { 'com.whatsapp': 2700 },
    blockedAttemptsToday: 6,
    updatedAt: anchor.getTime(),
  };

  const remoteSummary = build7DayUsageAnalytics({
    remoteDevice: androidSnap,
    localKioskState: localState,
    anchorDate: anchor,
  });

  assert.equal(remoteSummary.sourceKind, 'android_synced');
  assert.equal(remoteSummary.totalScreenTimeSeconds, 9900);
  assert.equal(remoteSummary.totalBlockedEvents, 11);
  assert.equal(remoteSummary.blockedToday, 6);
  assert.equal(remoteSummary.points[2].blockedEvents, 5); // 2026-05-11
});

test('build7DayUsageAnalytics returns honest zero state when empty and formats durations', () => {
  const anchor = new Date(2026, 4, 15, 16, 0, 0);
  const empty = build7DayUsageAnalytics({
    localKioskState: {
      ...createInitialKioskState(),
      usageDateIso: '2026-05-15',
      appUsageSeconds: {},
      blockedAttemptsToday: 0,
      dailyUsageHistory: [],
    },
    anchorDate: anchor,
  });

  assert.equal(empty.hasAnyData, false);
  assert.equal(empty.totalScreenTimeSeconds, 0);
  assert.equal(empty.totalBlockedEvents, 0);
  assert.equal(formatDurationCompact(0), '0m');
  assert.equal(formatDurationCompact(45), '45s');
  assert.equal(formatDurationCompact(3660), '1h 1m');
  assert.equal(formatAxisMinutes(90), '1h30m');
});
