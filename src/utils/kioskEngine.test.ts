import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DISTRUST_TIER1_THRESHOLD,
  DISTRUST_TIER2_THRESHOLD,
  KIOSK_BROWSER_PACKAGE,
  SELF_IMPROVEMENT_PACKAGE,
  activateStrictShieldLock,
  addCustomApp,
  advanceAppUsage,
  applyProtectionProfile,
  attemptUninstallApp,
  cancelPendingCoolOff,
  clearAllyAlertLog,
  clearPanicLockdown,
  completePendingCoolOffIfReady,
  createInitialKioskState,
  DEFAULT_KIOSK_PIN,
  formatAllyDigestText,
  getAppRemainingSeconds,
  getAppScheduleOrLimitBlockReason,
  getEnforcedRestrictions,
  getExtendedPolicies,
  getFocusBlockRemainingMinutes,
  getLocalDateIso,
  getLockTaskWhitelist,
  getPanicLockRemainingMinutes,
  getPendingCoolOffRemainingSeconds,
  getPinLockoutRemainingSeconds,
  getStrictShieldRemainingMinutes,
  getTamperWarningEvents,
  getVisibleHomeApps,
  isAppPasswordProtected,
  isValidPinFormat,
  isWithinScheduleHours,
  launchApp,
  navigateKioskBrowser,
  openPinGate,
  requestDeviceOwnerToggle,
  requestSetFamilyDnsMode,
  requestToggleBlockerShield,
  resetAppUsage,
  resetTamperDiagnostics,
  returnToKioskHome,
  setAdminSystemUnlock,
  setAppTimeLimit,
  setCoolOffDelayMinutes,
  setFamilyDnsMode,
  setFocusBlockSession,
  setKioskOperationMode,
  setReleaseMode,
  simulateDeviceReboot,
  submitPin,
  testInAppBrowserAccess,
  toggleAdminRestriction,
  toggleAllowedApp,
  toggleAppPasswordProtection,
  toggleBlockerShield,
  toggleDeviceOwnerMode,
  toggleEssentialUtilityExemptions,
  toggleHardwarePolicy,
  toggleMonochromeLauncher,
  toggleVpnDns,
  triggerPanicLockdown,
  updateAdminPin,
  updateAllyConfig,
  updateAllowedDomains,
  updateBlockedKeywords,
  updateDowntimeSchedule,
  updateInAppBrowserWhitelist,
  updateTrustedWifiSsids,
  verifyAppAccessPin,
} from './kioskEngine';

test('Device Owner automatically enforces all 4 UserManager restrictions', () => {
  const state = createInitialKioskState();
  const restrictions = getEnforcedRestrictions(state);
  assert.deepEqual(restrictions, {
    DISALLOW_SAFE_BOOT: true,
    DISALLOW_FACTORY_RESET: true,
    DISALLOW_ADD_USER: true,
    DISALLOW_APPS_CONTROL: true,
  });

  const nonOwner = toggleDeviceOwnerMode(state, false);
  assert.deepEqual(getEnforcedRestrictions(nonOwner), {
    DISALLOW_SAFE_BOOT: false,
    DISALLOW_FACTORY_RESET: false,
    DISALLOW_ADD_USER: false,
    DISALLOW_APPS_CONTROL: false,
  });

  // Strong UserManager admin features are individually toggleable
  const noSafeToggle = toggleAdminRestriction(state, 'DISALLOW_SAFE_BOOT', false);
  assert.equal(getEnforcedRestrictions(noSafeToggle).DISALLOW_SAFE_BOOT, false);
  assert.equal(getEnforcedRestrictions(noSafeToggle).DISALLOW_FACTORY_RESET, true);

  const noResetToggle = toggleAdminRestriction(noSafeToggle, 'DISALLOW_FACTORY_RESET', false);
  assert.equal(getEnforcedRestrictions(noResetToggle).DISALLOW_FACTORY_RESET, false);

  const reEnabled = toggleAdminRestriction(noResetToggle, 'DISALLOW_SAFE_BOOT', true);
  assert.equal(getEnforcedRestrictions(reEnabled).DISALLOW_SAFE_BOOT, true);
});

test('Settings and uninstallation are blocked unless unlocked with Admin PIN', () => {
  const state = createInitialKioskState();

  const blockedSettings = launchApp(state, 'com.android.settings');
  assert.equal(blockedSettings.activeScreen, 'home');
  assert.ok(blockedSettings.blockedNotice?.includes('blocked'));

  const blockedUninstall = attemptUninstallApp(state, 'com.enterprise.pos');
  assert.ok(blockedUninstall.blockedNotice?.includes('blocked'));

  const gated = openPinGate(state, 'admin_settings');
  const { verified, nextState: inAdmin } = submitPin(gated, DEFAULT_KIOSK_PIN);
  assert.equal(verified, true);
  assert.equal(inAdmin.activeScreen, 'admin_settings');

  const unlocked = setAdminSystemUnlock(inAdmin, true);
  assert.equal(getEnforcedRestrictions(unlocked).DISALLOW_APPS_CONTROL, false);

  const openedSettings = launchApp(unlocked, 'com.android.settings');
  assert.equal(openedSettings.activeScreen, 'android_settings');
  assert.equal(openedSettings.blockedNotice, null);

  const relocked = returnToKioskHome(openedSettings);
  assert.equal(relocked.adminUnlocked, false);
  assert.equal(getEnforcedRestrictions(relocked).DISALLOW_APPS_CONTROL, true);
});

test('Admin can add any custom app, change PIN from 1234, launch via startLockTask, and survive reboot', () => {
  let state = createInitialKioskState();

  const gated = openPinGate(state, 'admin_settings');
  const badAttempt = submitPin(gated, '0000');
  assert.equal(badAttempt.verified, false);

  const goodAttempt = submitPin(gated, '1234');
  assert.equal(goodAttempt.verified, true);
  state = goodAttempt.nextState;

  // Reject restricted system package and invalid format
  assert.equal(addCustomApp(state, 'Settings', 'com.android.settings').ok, false);
  assert.equal(addCustomApp(state, 'Bad', 'invalid').ok, false);

  // Add custom app
  const added = addCustomApp(state, 'Kindle Reader', 'com.amazon.kindle');
  assert.equal(added.ok, true);
  state = added.nextState;
  assert.ok(getLockTaskWhitelist(state).includes('com.amazon.kindle'));

  // Allow Calculator too
  state = toggleAllowedApp(state, 'com.android.calculator2');
  assert.ok(getLockTaskWhitelist(state).includes('com.android.calculator2'));

  // Change PIN
  const updatedPin = updateAdminPin(state, '1234', '5678', '5678');
  assert.equal(updatedPin.ok, true);
  state = updatedPin.nextState;

  // Launch custom app via startLockTask
  state = setAdminSystemUnlock(state, true);
  state = launchApp(state, 'com.amazon.kindle');
  assert.equal(state.activeScreen, 'app_lock_task');
  assert.equal(state.lockTaskActive, true);

  const afterReboot = simulateDeviceReboot(state);
  assert.equal(afterReboot.activeScreen, 'home');
  assert.equal(afterReboot.adminUnlocked, false);
  assert.equal(afterReboot.adminPin, '5678');
  assert.equal(afterReboot.rebootCount, 1);
  assert.ok(
    getVisibleHomeApps(afterReboot).some((app) => app.packageName === 'com.amazon.kindle')
  );
  assert.ok(
    getVisibleHomeApps(afterReboot).some((app) => app.packageName === 'com.android.calculator2')
  );
});

test('Integrated Self-Improvement app launches inside LockTask mode', () => {
  const state = createInitialKioskState();
  const launched = launchApp(state, SELF_IMPROVEMENT_PACKAGE);
  assert.equal(launched.activeScreen, 'self_improvement');
  assert.equal(launched.lockTaskActive, true);
});

test('Admin Passcode allows letters, digits, symbols up to 50 chars and rejects >50 or <4', () => {
  assert.equal(isValidPinFormat('abc'), false);
  assert.equal(isValidPinFormat('    '), false);
  assert.equal(isValidPinFormat('A!b2'), true);

  const fiftyCharPassphrase = 'Kiosk!Admin#2026_Recovery_Strict_Mode_50Chars_Max!';
  assert.equal(fiftyCharPassphrase.length, 50);
  assert.equal(isValidPinFormat(fiftyCharPassphrase), true);
  assert.equal(isValidPinFormat(`${fiftyCharPassphrase}X`), false);

  let state = createInitialKioskState();
  const updated = updateAdminPin(state, '1234', fiftyCharPassphrase, fiftyCharPassphrase);
  assert.equal(updated.ok, true);
  state = simulateDeviceReboot(updated.nextState);
  assert.equal(state.adminPin, fiftyCharPassphrase);

  const gated = openPinGate(state, 'admin_settings');
  const verified = submitPin(gated, fiftyCharPassphrase);
  assert.equal(verified.verified, true);
  assert.equal(verified.nextState.activeScreen, 'admin_settings');
});

test('Five consecutive failed Admin passcodes trigger 30-second security cooldown', () => {
  let state = openPinGate(createInitialKioskState(), 'admin_settings');
  const baseTime = 1_000_000;

  for (let i = 0; i < 4; i += 1) {
    const res = submitPin(state, 'wrong', '08:31:00', baseTime + i * 1000);
    assert.equal(res.verified, false);
    assert.equal(res.lockedOutSeconds, undefined);
    state = res.nextState;
  }

  const fifth = submitPin(state, 'wrong', '08:31:05', baseTime + 4000);
  assert.equal(fifth.verified, false);
  assert.equal(fifth.lockedOutSeconds, 30);
  state = fifth.nextState;

  // Even correct PIN is rejected during cooldown window
  const blockedDuringCooldown = submitPin(state, '1234', '08:31:10', baseTime + 10_000);
  assert.equal(blockedDuringCooldown.verified, false);
  assert.ok((blockedDuringCooldown.lockedOutSeconds ?? 0) > 0);

  // After 31 seconds, valid PIN succeeds
  const afterCooldown = submitPin(state, '1234', '08:31:40', baseTime + 35_000);
  assert.equal(afterCooldown.verified, true);
});

test('Hardware policies & Locked Kiosk Browser enforce Camera disable and domain filtering', () => {
  let state = createInitialKioskState();
  state = toggleAllowedApp(state, 'com.android.camera2');
  state = toggleHardwarePolicy(state, 'cameraDisabled', true);
  assert.equal(getExtendedPolicies(state).SET_CAMERA_DISABLED, true);

  const camAttempt = launchApp(state, 'com.android.camera2');
  assert.ok(camAttempt.blockedNotice?.includes('Camera is disabled'));

  state = launchApp(state, KIOSK_BROWSER_PACKAGE);
  assert.equal(state.activeScreen, 'kiosk_browser');

  const okNav = navigateKioskBrowser(state, 'https://en.wikipedia.org/wiki/Focus');
  assert.equal(okNav.ok, true);
  assert.equal(okNav.host, 'en.wikipedia.org');

  const socialBlocked = navigateKioskBrowser(okNav.nextState, 'https://instagram.com');
  assert.equal(socialBlocked.ok, false);
  assert.ok(socialBlocked.reason?.includes('Blocked distraction'));

  const adultBlocked = navigateKioskBrowser(okNav.nextState, 'pornhub.com');
  assert.equal(adultBlocked.ok, false);

  const unlistedBlocked = navigateKioskBrowser(okNav.nextState, 'https://example.org');
  assert.equal(unlistedBlocked.ok, false);

  state = updateAllowedDomains(okNav.nextState, ['wikipedia.org', 'instagram.com', 'khanacademy.org']);
  // Explicitly verify blocked distraction domains are stripped even if typed into allowlist
  assert.equal(state.allowedDomains.includes('instagram.com'), false);
  assert.equal(state.allowedDomains.includes('khanacademy.org'), true);
});

test('Single-App and Browser-Only boot modes auto-launch pinned target on reboot', () => {
  let state = createInitialKioskState();
  state = setKioskOperationMode(state, 'single_app', SELF_IMPROVEMENT_PACKAGE);
  const afterSingleReboot = simulateDeviceReboot(state);
  assert.equal(afterSingleReboot.activeScreen, 'self_improvement');
  assert.equal(afterSingleReboot.lockTaskActive, true);

  state = setKioskOperationMode(state, 'kiosk_browser');
  const afterBrowserReboot = simulateDeviceReboot(state);
  assert.equal(afterBrowserReboot.activeScreen, 'kiosk_browser');
  assert.equal(afterBrowserReboot.lockTaskActive, true);
});

test('BlockP & BlockerX shields block porn keywords, /shorts feeds, unsupported browsers, and non-whitelisted in-app browsers', () => {
  let state = createInitialKioskState();

  // In-app browser check: blocks non-whitelisted packages (Instagram/Reddit), permits Slack & Ironclax OS
  const igCheck = testInAppBrowserAccess(state, 'com.instagram.android');
  assert.equal(igCheck.allowed, false);
  assert.ok(igCheck.reason.includes('Blocked embedded In-App Browser'));

  const slackCheck = testInAppBrowserAccess(state, 'com.Slack');
  assert.equal(slackCheck.allowed, true);
  assert.ok(slackCheck.reason.includes('Admin In-App Whitelist'));

  // Adding package to In-App Whitelist allows it
  state = updateInAppBrowserWhitelist(state, ['com.Slack', 'com.reddit.frontpage']);
  const redditAllowed = testInAppBrowserAccess(state, 'com.reddit.frontpage');
  assert.equal(redditAllowed.allowed, true);

  // Turning off in-app browser shield permits unwhitelisted apps
  const disabledInApp = toggleBlockerShield(state, 'blockInAppBrowsers', false);
  assert.equal(disabledInApp.ok, true);
  assert.equal(testInAppBrowserAccess(disabledInApp.nextState, 'com.instagram.android').allowed, true);

  // Unsupported third-party browsers (Firefox, DuckDuckGo) are suspended/blocked
  state = toggleAllowedApp(state, 'org.mozilla.firefox');
  const firefoxBlocked = launchApp(state, 'org.mozilla.firefox');
  assert.equal(firefoxBlocked.activeScreen, 'home');
  assert.ok(firefoxBlocked.blockedNotice?.includes('Unsupported Browser Shield'));

  // Keyword & Short-Form Feed blocking on allowlisted host in Kiosk Browser
  state = updateBlockedKeywords(state, ['porn', 'nsfw', 'gambling']);
  const keywordNav = navigateKioskBrowser(state, 'https://wikipedia.org/wiki?q=nsfw');
  assert.equal(keywordNav.ok, false);
  assert.ok(keywordNav.reason?.includes('Blocked keyword'));

  const shortsNav = navigateKioskBrowser(state, 'https://wikipedia.org/shorts');
  assert.equal(shortsNav.ok, false);
  assert.ok(shortsNav.reason?.includes('Short-form video feed'));
});

test('Strict Anti-Relapse Lock prevents weakening shields or disabling Family DNS until cooldown expires', () => {
  const baseTime = 1_700_000_000_000;
  let state = createInitialKioskState();

  // Activate 60-minute strict shield lock
  state = activateStrictShieldLock(state, 60, '09:00:00', baseTime);
  assert.equal(getStrictShieldRemainingMinutes(state, baseTime), 60);

  // Turning off disablePornOnBrowsers or Family DNS is blocked during cooldown
  const disableRes = toggleBlockerShield(state, 'disablePornOnBrowsers', false, '09:05:00', baseTime + 5 * 60_000);
  assert.equal(disableRes.ok, false);
  assert.ok(disableRes.error?.includes('Strict Anti-Relapse Lock active'));

  const dnsOffRes = setFamilyDnsMode(state, 'off', '09:05:00', baseTime + 5 * 60_000);
  assert.equal(dnsOffRes.ok, false);
  assert.ok(dnsOffRes.error?.includes('Strict Anti-Relapse Lock active'));

  // Switching to another strict DNS provider is still permitted
  const switchDnsRes = setFamilyDnsMode(state, 'cleanbrowsing', '09:05:00', baseTime + 5 * 60_000);
  assert.equal(switchDnsRes.ok, true);
  assert.equal(switchDnsRes.nextState.blockerShields.familyDnsMode, 'cleanbrowsing');

  // After 61 minutes, turning off DNS succeeds
  const afterExpiry = setFamilyDnsMode(switchDnsRes.nextState, 'off', '10:01:00', baseTime + 61 * 60_000);
  assert.equal(afterExpiry.ok, true);
  assert.equal(afterExpiry.nextState.blockerShields.familyDnsMode, 'off');
});

test('Per-app daily time limits evict active apps on exhaustion and auto-reset next calendar day', () => {
  const dayOneMs = new Date(2026, 4, 10, 10, 0, 0).getTime();
  const dayTwoMs = new Date(2026, 4, 11, 8, 0, 0).getTime();

  let state = createInitialKioskState();
  state = { ...state, usageDateIso: getLocalDateIso(dayOneMs) };

  const setRes = setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 5, '10:00:00', dayOneMs);
  assert.equal(setRes.ok, true);
  state = setRes.nextState;
  assert.equal(getAppRemainingSeconds(state, KIOSK_BROWSER_PACKAGE, getLocalDateIso(dayOneMs)), 300);

  // Launch Kiosk Browser cleanly
  state = launchApp(state, KIOSK_BROWSER_PACKAGE, '10:01:00', dayOneMs);
  assert.equal(state.activeScreen, 'kiosk_browser');

  // Consume 4 minutes -> 60s remaining
  state = advanceAppUsage(state, KIOSK_BROWSER_PACKAGE, 240, '10:05:00', dayOneMs);
  assert.equal(state.activeScreen, 'kiosk_browser');
  assert.equal(getAppRemainingSeconds(state, KIOSK_BROWSER_PACKAGE, getLocalDateIso(dayOneMs)), 60);

  // Consume final 60s -> evicted to Home and package excluded from LockTask whitelist
  state = advanceAppUsage(state, KIOSK_BROWSER_PACKAGE, 60, '10:06:00', dayOneMs);
  assert.equal(state.activeScreen, 'home');
  assert.ok(state.blockedNotice?.includes('5m/day limit'));
  assert.equal(state.blockedAttemptsToday, 1);
  assert.equal(getLockTaskWhitelist(state, dayOneMs).includes(KIOSK_BROWSER_PACKAGE), false);

  // Re-launching on same day is blocked
  const blockedLaunch = launchApp(state, KIOSK_BROWSER_PACKAGE, '10:07:00', dayOneMs);
  assert.equal(blockedLaunch.activeScreen, 'home');
  assert.equal(blockedLaunch.blockedAttemptsToday, 2);

  // Next calendar day automatically resets usage & unblocks launch
  const nextDayLaunch = launchApp(blockedLaunch, KIOSK_BROWSER_PACKAGE, '08:00:00', dayTwoMs);
  assert.equal(nextDayLaunch.activeScreen, 'kiosk_browser');
  assert.equal(nextDayLaunch.blockedAttemptsToday, 0);
  assert.equal(
    getAppRemainingSeconds(nextDayLaunch, KIOSK_BROWSER_PACKAGE, getLocalDateIso(dayTwoMs)),
    300
  );
});

test('Quiet Hours overnight schedule and Freedom Focus Lock block non-essential apps while keeping Focus & Growth exempt', () => {
  assert.equal(isWithinScheduleHours(23, 22, 6), true);
  assert.equal(isWithinScheduleHours(5, 22, 6), true);
  assert.equal(isWithinScheduleHours(14, 22, 6), false);

  const nowMs = 1_700_000_000_000;
  let state = createInitialKioskState();
  state = launchApp(state, 'com.enterprise.pos', '09:00:00', nowMs);
  assert.equal(state.activeScreen, 'app_lock_task');

  // Starting 25m Freedom Focus Lock immediately evicts non-essential Retail POS
  const focusRes = setFocusBlockSession(state, 25, '09:01:00', nowMs);
  assert.equal(focusRes.ok, true);
  state = focusRes.nextState;
  assert.equal(state.activeScreen, 'home');
  assert.equal(getFocusBlockRemainingMinutes(state, nowMs), 25);
  assert.ok(getAppScheduleOrLimitBlockReason(state, 'com.enterprise.pos', { nowMs })?.includes('Freedom Focus Lock'));

  // Focus & Growth remains launchable even during Focus Lock
  const focusApp = launchApp(state, SELF_IMPROVEMENT_PACKAGE, '09:02:00', nowMs);
  assert.equal(focusApp.activeScreen, 'self_improvement');

  // Simulate Quiet Hours active -> also keeps non-essential apps paused when Focus ends
  const endFocus = setFocusBlockSession(state, 0, '09:26:00', nowMs + 25 * 60_000);
  assert.equal(endFocus.ok, true);
  const quietRes = updateDowntimeSchedule(
    endFocus.nextState,
    { enabled: true, startHour: 22, endHour: 6, simulateActiveNow: true },
    '09:27:00',
    nowMs
  );
  assert.equal(quietRes.ok, true);
  const blockedByQuiet = launchApp(quietRes.nextState, KIOSK_BROWSER_PACKAGE, '09:28:00', nowMs);
  assert.equal(blockedByQuiet.activeScreen, 'home');
  assert.ok(blockedByQuiet.blockedNotice?.includes('Scheduled Quiet Hours'));
});

test('Strict Anti-Relapse Lock prevents removing app time limits, resetting usage, or cancelling active Focus Lock', () => {
  const baseTime = 1_700_000_000_000;
  let state = createInitialKioskState();

  state = setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 15, '09:00:00', baseTime).nextState;
  state = advanceAppUsage(state, KIOSK_BROWSER_PACKAGE, 120, '09:02:00', baseTime);
  state = setFocusBlockSession(state, 25, '09:03:00', baseTime).nextState;
  state = updateDowntimeSchedule(state, { enabled: true }, '09:04:00', baseTime).nextState;
  state = activateStrictShieldLock(state, 60, '09:05:00', baseTime);

  // Tightening limit (15 -> 5) is allowed during Strict Lock
  assert.equal(setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 5, '09:06:00', baseTime + 60_000).ok, true);

  // Loosening (15 -> 60 or 0), resetting usage, disabling Downtime, and stopping Focus Lock are rejected
  assert.equal(setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 60, '09:06:00', baseTime + 60_000).ok, false);
  assert.equal(setAppTimeLimit(state, KIOSK_BROWSER_PACKAGE, 0, '09:06:00', baseTime + 60_000).ok, false);
  assert.equal(resetAppUsage(state, KIOSK_BROWSER_PACKAGE, '09:06:00', baseTime + 60_000).ok, false);
  assert.equal(updateDowntimeSchedule(state, { enabled: false }, '09:06:00', baseTime + 60_000).ok, false);
  assert.equal(setFocusBlockSession(state, 0, '09:06:00', baseTime + 60_000).ok, false);
});

test('Bypass & Tamper Diagnostics detects rapid admin setting toggling, logs Tamper Warning, and triggers escalating extra lockouts', () => {
  const baseTime = 1_700_000_000_000;
  let state = openPinGate(createInitialKioskState(), 'admin_settings');
  state = submitPin(state, DEFAULT_KIOSK_PIN, '09:00:00', baseTime).nextState;
  state = setAdminSystemUnlock(state, true, '09:00:01', baseTime + 1000);
  // 2nd and 3rd mutations within <15s -> below threshold of 4, no warning yet
  state = toggleHardwarePolicy(state, 'statusBarDisabled', false, '09:00:02', baseTime + 2000);
  state = toggleHardwarePolicy(state, 'screenCaptureDisabled', false, '09:00:02', baseTime + 2500);
  assert.equal(getTamperWarningEvents(state).length, 0);

  // 4th mutation within 15s -> triggers Tamper Warning + +20 hidden Distrust Score
  state = toggleHardwarePolicy(state, 'statusBarDisabled', true, '09:00:03', baseTime + 3000);
  assert.equal(getTamperWarningEvents(state).length, 1);
  assert.ok(state.distrustScore >= 20 && state.distrustScore < DISTRUST_TIER1_THRESHOLD);
  assert.equal(state.tamperEscalationTier, 0);
  assert.equal(state.activeScreen, 'admin_settings');

  // Second burst of 4 rapid toggles reaches Tier 1 (>= 40 pts) -> +90s lockout, revokes unlock, evicts to PIN gate
  for (let i = 0; i < 4; i += 1) {
    state = toggleHardwarePolicy(state, 'screenCaptureDisabled', undefined, '09:00:05', baseTime + 4000 + i * 200);
  }
  assert.ok(state.distrustScore >= DISTRUST_TIER1_THRESHOLD);
  assert.equal(state.tamperEscalationTier, 1);
  assert.equal(state.adminUnlocked, false);
  assert.equal(state.activeScreen, 'pin_gate');
  assert.ok(getPinLockoutRemainingSeconds(state, baseTime + 5000) >= 85);
  assert.ok(getTamperWarningEvents(state).some((e) => e.detail.includes('Tamper Warning')));

  // Additional bypass surges reach Tier 2 (>= 70 pts) -> +300s lockout & auto 30m Strict Shield Lock
  for (let i = 0; i < 3; i += 1) {
    state = launchApp(state, 'com.android.settings', '09:00:08', baseTime + 6000 + i * 100);
  }
  assert.ok(state.distrustScore >= DISTRUST_TIER2_THRESHOLD);
  assert.equal(state.tamperEscalationTier, 2);
  assert.ok(getPinLockoutRemainingSeconds(state, baseTime + 6500) >= 295);
  assert.ok(getStrictShieldRemainingMinutes(state, baseTime + 6500) >= 29);

  // Admin diagnostics reset restores normal unlocked state
  const cleared = resetTamperDiagnostics(state, '09:01:00');
  assert.equal(cleared.distrustScore, 0);
  assert.equal(cleared.tamperEscalationTier, 0);
  assert.equal(cleared.tamperWarningsCount, 0);
  assert.equal(getPinLockoutRemainingSeconds(cleared, baseTime + 7000), 0);
});

test('Rapid blocked browser and in-app WebView probing emits bypass surge Tamper Warning', () => {
  const baseTime = 1_700_000_000_000;
  let state = createInitialKioskState();
  state = launchApp(state, KIOSK_BROWSER_PACKAGE, '09:00:00', baseTime);

  state = navigateKioskBrowser(state, 'https://pornhub.com', '09:00:01', baseTime + 1000).nextState;
  state = navigateKioskBrowser(state, 'https://instagram.com', '09:00:02', baseTime + 2000).nextState;
  const third = testInAppBrowserAccess(state, 'com.instagram.android', '09:00:03', baseTime + 3000);
  assert.equal(third.allowed, false);
  state = third.nextState;

  assert.ok(getTamperWarningEvents(state).length >= 1);
  assert.ok(state.distrustScore >= 31);
});

test('Emergency Panic Button kills active apps, scrubs browser & clipboard, locks to Kiosk Dashboard, and survives reboot', () => {
  const baseTime = 1_700_000_000_000;
  let state = createInitialKioskState();
  state = setKioskOperationMode(state, 'kiosk_browser');
  state = launchApp(state, KIOSK_BROWSER_PACKAGE, '09:10:00', baseTime);
  state = navigateKioskBrowser(state, 'https://wikipedia.org/wiki/Focus', '09:10:05', baseTime).nextState;
  assert.equal(state.activeScreen, 'kiosk_browser');

  const panicked = triggerPanicLockdown(state, 15, '09:11:00', baseTime);
  assert.equal(panicked.activeScreen, 'home');
  assert.equal(panicked.activeAppPackage, null);
  assert.equal(panicked.browserCurrentUrl, 'about:blank');
  assert.equal(panicked.lastClipboardWipedAt, '09:11:00');
  assert.equal(panicked.panicCount, 1);
  assert.equal(panicked.lockTaskActive, true);
  assert.equal(getPanicLockRemainingMinutes(panicked, baseTime), 15);
  assert.ok(getStrictShieldRemainingMinutes(panicked, baseTime) >= 15);
  assert.ok(
    panicked.events.some((e) => e.apiCall.includes('ClipboardManager.clearPrimaryClip'))
  );

  // Kiosk Browser & third-party apps remain locked to Dashboard during Panic Recovery
  const browserRetry = launchApp(panicked, KIOSK_BROWSER_PACKAGE, '09:12:00', baseTime + 60_000);
  assert.equal(browserRetry.activeScreen, 'home');
  assert.ok(browserRetry.blockedNotice?.includes('Emergency Panic Mode'));

  const posRetry = launchApp(panicked, 'com.enterprise.pos', '09:12:10', baseTime + 65_000);
  assert.equal(posRetry.activeScreen, 'home');

  // Focus & Growth remains accessible as recovery tool during Panic Lock
  const focusLaunch = launchApp(panicked, SELF_IMPROVEMENT_PACKAGE, '09:12:20', baseTime + 70_000);
  assert.equal(focusLaunch.activeScreen, 'self_improvement');

  // Rebooting during Panic Lock keeps device pinned on Dashboard rather than auto-reopening Browser
  const afterReboot = simulateDeviceReboot(panicked, '09:13:00', baseTime + 120_000);
  assert.equal(afterReboot.activeScreen, 'home');
  assert.ok(afterReboot.blockedNotice?.includes('Emergency Panic Mode'));

  // Clearing Panic Lock restores normal access
  const cleared = clearPanicLockdown(panicked, '09:14:00');
  assert.equal(getPanicLockRemainingMinutes(cleared, baseTime + 180_000), 0);
  const browserAfterClear = launchApp(cleared, KIOSK_BROWSER_PACKAGE, '09:14:05', baseTime + 185_000);
  assert.equal(browserAfterClear.activeScreen, 'kiosk_browser');
});

test('Per-app password protection toggles cleanly on allowed apps, verifies PIN with 5-attempt lockout, and survives reboot', () => {
  const baseTime = 1_700_000_000_000;
  let state = createInitialKioskState();

  // Default allowed apps start unprotected
  assert.equal(isAppPasswordProtected(state, 'com.enterprise.pos'), false);
  assert.equal(state.allowedApps['com.enterprise.pos']?.passwordProtected, false);

  // Restricted or non-allowed apps cannot be password-protected directly
  const nonAllowedToggle = toggleAppPasswordProtection(state, 'com.android.camera2', true, '09:15:00');
  assert.equal(isAppPasswordProtected(nonAllowedToggle, 'com.android.camera2'), false);
  const restrictedToggle = toggleAppPasswordProtection(state, 'com.android.settings', true, '09:15:01');
  assert.equal(isAppPasswordProtected(restrictedToggle, 'com.android.settings'), false);

  // Enable password protection on Retail POS
  state = toggleAppPasswordProtection(state, 'com.enterprise.pos', undefined, '09:15:02');
  assert.equal(isAppPasswordProtected(state, 'com.enterprise.pos'), true);

  // Adding a custom app preserves existing protected app flags and initializes the new app to false
  const added = addCustomApp(state, 'Kindle Reader', 'com.amazon.kindle', '09:15:03');
  assert.equal(added.ok, true);
  state = added.nextState;
  assert.equal(isAppPasswordProtected(state, 'com.enterprise.pos'), true);
  assert.equal(isAppPasswordProtected(state, 'com.amazon.kindle'), false);

  // Five failed App Access PIN attempts trigger 30s lockout and block even the right PIN during cooldown
  for (let i = 0; i < 4; i += 1) {
    const attempt = verifyAppAccessPin(state, 'com.enterprise.pos', '0000', '09:15:10', baseTime + i * 100);
    assert.equal(attempt.verified, false);
    assert.equal(attempt.lockedOutSeconds, undefined);
    state = attempt.nextState;
  }
  const fifth = verifyAppAccessPin(state, 'com.enterprise.pos', '0000', '09:15:11', baseTime + 500);
  assert.equal(fifth.verified, false);
  assert.ok((fifth.lockedOutSeconds ?? 0) >= 29);
  state = fifth.nextState;

  const blockedDuringCooldown = verifyAppAccessPin(
    state,
    'com.enterprise.pos',
    DEFAULT_KIOSK_PIN,
    '09:15:12',
    baseTime + 2000
  );
  assert.equal(blockedDuringCooldown.verified, false);
  assert.ok((blockedDuringCooldown.lockedOutSeconds ?? 0) >= 25);

  // After cooldown expires, valid PIN succeeds and resets failed attempts
  const afterCooldown = verifyAppAccessPin(
    state,
    'com.enterprise.pos',
    DEFAULT_KIOSK_PIN,
    '09:15:45',
    baseTime + 35_000
  );
  assert.equal(afterCooldown.verified, true);
  assert.equal(afterCooldown.nextState.failedPinAttempts, 0);
  assert.equal(afterCooldown.nextState.pinLockedUntilMs, 0);

  // Protection survives reboot
  const rebooted = simulateDeviceReboot(afterCooldown.nextState, '09:16:00', baseTime + 40_000);
  assert.equal(isAppPasswordProtected(rebooted, 'com.enterprise.pos'), true);

  // Removing an app from allowlist clears its passwordProtected entry cleanly
  const hidden = toggleAllowedApp(rebooted, 'com.enterprise.pos', '09:16:05');
  assert.equal(isAppPasswordProtected(hidden, 'com.enterprise.pos'), false);
  assert.equal('com.enterprise.pos' in hidden.allowedApps, false);
});

test('blockPasswordClipboard and blockAllInAppBrowsers default to false and enforce cleanly when toggled on', () => {
  let state = createInitialKioskState();
  assert.equal(state.hardwareLocks.blockPasswordClipboard, false);
  assert.equal(state.blockerShields.blockAllInAppBrowsers, false);

  // Whitelisted com.Slack is allowed by default
  assert.equal(testInAppBrowserAccess(state, 'com.Slack').allowed, true);

  // Enabling Disable ALL In-App Browsers blocks non-whitelisted apps while exempting whitelisted apps and Ironclax OS launcher
  const enabledAllInApp = toggleBlockerShield(state, 'blockAllInAppBrowsers', true, '09:20:00');
  assert.equal(enabledAllInApp.ok, true);
  state = enabledAllInApp.nextState;
  assert.equal(state.blockerShields.blockAllInAppBrowsers, true);

  const slackAllowed = testInAppBrowserAccess(state, 'com.Slack', '09:20:01');
  assert.equal(slackAllowed.allowed, true);
  assert.ok(slackAllowed.reason.includes('Admin In-App Whitelist'));

  const instaBlocked = testInAppBrowserAccess(state, 'com.instagram.android', '09:20:02');
  assert.equal(instaBlocked.allowed, false);
  assert.ok(instaBlocked.reason.includes('Disable All In-App Browsers is active'));

  const ownAllowed = testInAppBrowserAccess(state, 'com.slopstead.ironclax', '09:20:03');
  assert.equal(ownAllowed.allowed, true);

  // Toggling blockPasswordClipboard updates hardwareLocks state cleanly
  const clipboardBlocked = toggleHardwarePolicy(state, 'blockPasswordClipboard', true, '09:20:04');
  assert.equal(clipboardBlocked.hardwareLocks.blockPasswordClipboard, true);
});

test('Quick Protection Profiles configure allowlists, kiosk modes, focus lock, and Strict Lock presets', () => {
  const nowMs = 1_700_000_000_000;
  let state = createInitialKioskState();

  state = applyProtectionProfile(state, 'study', '09:30:00', nowMs);
  assert.equal(state.activeProfile, 'study');
  assert.equal(state.kioskMode, 'multi_app');
  assert.equal(state.downtimeSchedule.enabled, true);
  assert.equal(state.allowedDomains.includes('khanacademy.org'), true);
  assert.equal(getFocusBlockRemainingMinutes(state, nowMs), 45);

  state = applyProtectionProfile(state, 'deep_detox', '09:31:00', nowMs);
  assert.equal(state.activeProfile, 'deep_detox');
  assert.equal(state.kioskMode, 'single_app');
  assert.equal(state.singleAppPackage, SELF_IMPROVEMENT_PACKAGE);
  assert.deepEqual(state.allowedPackages, [SELF_IMPROVEMENT_PACKAGE, 'com.android.calculator2']);
  assert.equal(getFocusBlockRemainingMinutes(state, nowMs), 60);
  assert.equal(getStrictShieldRemainingMinutes(state, nowMs), 30);
});

test('Strict Mode Cool-Off delays disabling Device Owner or shields until wait elapses and supports cancel', () => {
  const nowMs = 1_700_000_000_000;
  let state = createInitialKioskState();

  const delayRes = setCoolOffDelayMinutes(state, 15, '10:00:00', nowMs);
  assert.equal(delayRes.ok, true);
  state = delayRes.nextState;
  assert.equal(state.coolOffDelayMinutes, 15);

  // Attempting to weaken shield queues a pending cool-off request and logs an Ally alert
  const shieldReq = requestToggleBlockerShield(state, 'blockShortFormFeeds', false, '10:01:00', nowMs);
  assert.equal(shieldReq.ok, false);
  assert.equal(shieldReq.pending, true);
  state = shieldReq.nextState;
  assert.equal(state.blockerShields.blockShortFormFeeds, true);
  assert.ok(state.pendingProtectionDisable);
  assert.ok(getPendingCoolOffRemainingSeconds(state, nowMs) >= 14 * 60);
  assert.equal(state.allyAlertLog[0]?.category, 'cool_off');

  // Cannot complete before cool-off finishes
  const premature = completePendingCoolOffIfReady(state, '10:05:00', nowMs + 4 * 60_000);
  assert.equal(premature.ok, false);

  // Cancelling keeps protection intact
  const cancelled = cancelPendingCoolOff(state, '10:05:10');
  assert.equal(cancelled.pendingProtectionDisable, null);
  assert.equal(cancelled.blockerShields.blockShortFormFeeds, true);

  // Queue Device Owner disable and complete after cool-off elapses
  const doReq = requestDeviceOwnerToggle(cancelled, false, '10:06:00', nowMs);
  assert.equal(doReq.ok, false);
  assert.equal(doReq.pending, true);
  const completed = completePendingCoolOffIfReady(doReq.nextState, '10:22:00', nowMs + 16 * 60_000);
  assert.equal(completed.ok, true);
  assert.equal(completed.nextState.isDeviceOwner, false);
  assert.equal(completed.nextState.pendingProtectionDisable, null);
});

test('Accountability Ally records uninstall, panic, and tamper alerts and formats digest cleanly', () => {
  const nowMs = 1_700_000_000_000;
  let state = createInitialKioskState();
  state = updateAllyConfig(state, {
    name: 'Sam\u0007',
    contact: 'sam@example.com',
    notifyOnTamper: true,
    notifyOnCoolOff: true,
  });
  assert.equal(state.allyConfig.name, 'Sam');

  // Unauthorized uninstall attempt logs an Ally alert
  state = attemptUninstallApp(state, 'com.slopstead.ironclax', '11:00:00', nowMs);
  assert.equal(state.allyAlertLog[0]?.category, 'uninstall');
  assert.equal(state.allyAlertLog[0]?.severity, 'high');

  // Emergency panic logs an Ally alert
  state = triggerPanicLockdown(state, 15, '11:01:00', nowMs + 1000);
  assert.equal(state.allyAlertLog[0]?.category, 'panic');

  const digest = formatAllyDigestText(state);
  assert.ok(digest.includes('Sam (sam@example.com)'));
  assert.ok(digest.includes('UNINSTALL'));
  assert.ok(digest.includes('PANIC'));

  const cleared = clearAllyAlertLog(state, '11:02:00');
  assert.equal(cleared.allyAlertLog.length, 0);
});

test('v2 defaults to 24h cooldown and enforces ironclad, partner_cosign, schedule_wifi, and v2 toggles', () => {
  const nowMs = 1_700_000_000_000;
  let state = createInitialKioskState();
  assert.equal(state.releaseMode, 'cooldown');
  assert.equal(state.coolOffDelayMinutes, 1440);
  assert.equal(state.vpnDnsEnabled, true);
  assert.equal(state.essentialUtilityExemptions, true);

  // Ironclad blocks Device Owner removal immediately
  const ironclad = setReleaseMode(state, 'ironclad', '12:00:00', nowMs);
  assert.equal(ironclad.ok, true);
  const blockedIron = requestDeviceOwnerToggle(ironclad.nextState, false, '12:00:10', nowMs);
  assert.equal(blockedIron.ok, false);
  assert.ok(blockedIron.error?.includes('Ironclad'));

  // Partner Co-Sign blocks unless verified
  const cosign = setReleaseMode(state, 'partner_cosign', '12:01:00', nowMs).nextState;
  const deniedCosign = requestToggleBlockerShield(cosign, 'blockShortFormFeeds', false, '12:01:05', nowMs);
  assert.equal(deniedCosign.ok, false);
  const approvedCosign = requestToggleBlockerShield(cosign, 'blockShortFormFeeds', false, '12:01:10', nowMs, {
    coSignVerified: true,
  });
  assert.equal(approvedCosign.ok, true);

  // Schedule / Wi-Fi enforces trusted SSID allowlist
  state = updateTrustedWifiSsids(state, ['Home-Fiber'], '12:02:00', nowMs);
  state = setReleaseMode(state, 'schedule_wifi', '12:02:05', nowMs).nextState;
  state = updateDowntimeSchedule(state, { enabled: false, simulateActiveNow: false }, '12:02:10', nowMs).nextState;
  const untrusted = requestSetFamilyDnsMode(state, 'off', '12:02:15', nowMs, { currentWifiSsid: 'CoffeeShop' });
  assert.equal(untrusted.ok, false);
  const trusted = requestSetFamilyDnsMode(state, 'off', '12:02:20', nowMs, { currentWifiSsid: 'Home-Fiber' });
  assert.equal(trusted.ok, true);

  // V2 boolean toggles append audit events cleanly
  state = toggleVpnDns(state, false, '12:03:00', nowMs);
  assert.equal(state.vpnDnsEnabled, false);
  state = toggleEssentialUtilityExemptions(state, false, '12:03:05', nowMs);
  assert.equal(state.essentialUtilityExemptions, false);
  state = toggleMonochromeLauncher(state, true, '12:03:10', nowMs);
  assert.equal(state.monochromeLauncher, true);
  assert.ok((state.auditEvents?.length ?? 0) >= 4);
});

