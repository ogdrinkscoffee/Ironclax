/**
 * Pure domain engine for Ironclax OS Extended Protection Suite:
 * 1. Allowed App Schedules (per-app & per-group recurring windows, midnight crossing, fail closed)
 * 2. Block Popup Screen Policy (overlay / popup_card / silent_home, custom message, why, redirect, breathing)
 * 3. Focus Mode Profiles & Schedules (named allowlists, strict lock, Pomodoro, Wi-Fi/GPS/charging triggers)
 * 4. Competitor-Gap Shield Suite (open-count caps, SafeSearch/YouTube/private tabs, 4 category packs,
 *    wildcard URL rules with allowlist overrides, mindful interventions, Focus notification mute/digest,
 *    Bulldog anti-bypass strict guards, accountability partner reports/approval, peek pass & earned time)
 *
 * Mirrored in Kotlin (`admin/GuardSuitePolicy.kt`) with identical evaluation precedence and bounds.
 */

export type DayBit = 1 | 2 | 4 | 8 | 16 | 32 | 64; // Mon=1 .. Sun=64
export const ALL_DAYS_MASK = 127;
export const WEEKDAYS_MASK = 31; // Mon-Fri
export const WEEKENDS_MASK = 96; // Sat-Sun

export const DAY_LABELS: ReadonlyArray<{ bit: DayBit; short: string; jsDay: number }> = [
  { bit: 1, short: 'Mon', jsDay: 1 },
  { bit: 2, short: 'Tue', jsDay: 2 },
  { bit: 4, short: 'Wed', jsDay: 3 },
  { bit: 8, short: 'Thu', jsDay: 4 },
  { bit: 16, short: 'Fri', jsDay: 5 },
  { bit: 32, short: 'Sat', jsDay: 6 },
  { bit: 64, short: 'Sun', jsDay: 0 },
];

export interface ScheduleWindow {
  dayMask: number; // bitmask Mon=1..Sun=64
  startMinute: number; // 0..1439
  endMinute: number; // 0..1439 (<= startMinute crosses midnight)
}

export interface AllowedSchedulePolicy {
  enabled: boolean;
  graceWarningMinutes: number;
  appWindows: Record<string, ScheduleWindow[]>;
  groupWindows: Record<string, ScheduleWindow[]>;
}

export type BlockScreenMode = 'overlay' | 'popup_card' | 'silent_home';
export type BlockRedirectTarget = 'focus' | 'notes' | 'goals' | 'none';
export type BlockEventCategory =
  | 'appsAndTimers'
  | 'webAndBrowsers'
  | 'feedsAndClipboard'
  | 'focusAndSchedules';

export interface BlockScreenPolicy {
  mode: BlockScreenMode;
  enabledCategories: Record<BlockEventCategory, boolean>;
  customMessage: string;
  showWhyStatement: boolean;
  whyStatement: string;
  redirectTarget: BlockRedirectTarget;
  breathingSeconds: number;
  showReasonAndReset: boolean;
  showDailyBlockCount: boolean;
}

export interface FocusGeofenceTrigger {
  enabled: boolean;
  label: string;
  latitude: number;
  longitude: number;
  radiusMeters: number;
}

export interface FocusProfile {
  id: string;
  name: string;
  allowedPackages: string[];
  strictLock: boolean;
  requireReleaseFriction: boolean;
  pomodoroWorkMinutes: number;
  pomodoroBreakMinutes: number;
  windows: ScheduleWindow[];
  wifiSsids: string[];
  geofence: FocusGeofenceTrigger;
  chargingOnly: boolean;
  bedtimeOnly: boolean;
}

export interface FocusProfilesPolicy {
  enabled: boolean;
  profiles: FocusProfile[];
  quickPresetsMinutes: number[];
  pauseNextSessionUntilMs: number;
  activeQuickProfileId: string;
  activeQuickUntilMs: number;
}

export type InterventionStyle = 'none' | 'timed' | 'breathing' | 'reason' | 'math' | 'phrase';

export interface AppInterventionConfig {
  style: InterventionStyle;
  seconds: number;
  minReasonChars: number;
}

export interface CategoryPacksConfig {
  adult: boolean;
  gambling: boolean;
  socialVideo: boolean;
  gamingShoppingNewsDating: boolean;
}

export interface NotificationShieldConfig {
  muteBlockedDuringFocus: boolean;
  digestEnabled: boolean;
  hideHomeBadges: boolean;
}

export interface StrictGuardConfig {
  blockSplitAndFloating: boolean;
  lockGuardSettingsPages: boolean;
  quarantineNewInstalls: boolean;
  blockSideloadAndDevDuringFocus: boolean;
}

export interface PartnerOversightConfig {
  enabled: boolean;
  partnerEmail: string;
  instantTamperAlerts: boolean;
  requireCodeToWeaken: boolean;
  summaryCadence: 'off' | 'daily' | 'weekly';
}

export interface ControlledBreaksConfig {
  peekPassEnabled: boolean;
  peekPassMinutes: number;
  peekPassPerDay: number;
  earnTimeEnabled: boolean;
  earnMinutesPerHabit: number;
  earnMinutesPerFocus15m: number;
  graceWarningMinutes: number;
}

export interface ShieldSuitePolicy {
  dailyOpenCaps: Record<string, number>;
  safeSearchEnabled: boolean;
  youtubeRestrictedMode: boolean;
  blockPrivateTabs: boolean;
  categoryPacks: CategoryPacksConfig;
  customBlockedUrls: string[];
  customAllowedUrls: string[];
  scanBrowserTitleAndUrl: boolean;
  mindfulInterventions: Record<string, AppInterventionConfig>;
  notifications: NotificationShieldConfig;
  strictGuards: StrictGuardConfig;
  partner: PartnerOversightConfig;
  controlledBreaks: ControlledBreaksConfig;
}

export interface GuardSuiteContextSnapshot {
  nowMs: number;
  currentWifiSsid?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  isCharging?: boolean;
  isBedtimeWindow?: boolean;
  activeFocusProfileId?: string | null;
}

export interface GuardSuiteRuntimeState {
  dayKey: string;
  openCounts: Record<string, number>;
  peekPassesUsed: number;
  peekPassUntilByPkg: Record<string, number>;
  earnedMinutesBalance: number;
  earnedPassUntilByPkg: Record<string, number>;
  quarantinedPackages: string[];
}

export interface GuardSuiteBundle {
  allowedSchedulePolicy: AllowedSchedulePolicy;
  blockScreenPolicy: BlockScreenPolicy;
  focusProfilesPolicy: FocusProfilesPolicy;
  shieldSuitePolicy: ShieldSuitePolicy;
}

export const DEFAULT_ALLOWED_SCHEDULE_POLICY: AllowedSchedulePolicy = {
  enabled: false,
  graceWarningMinutes: 2,
  appWindows: {},
  groupWindows: {},
};

export const DEFAULT_BLOCK_SCREEN_POLICY: BlockScreenPolicy = {
  mode: 'overlay',
  enabledCategories: {
    appsAndTimers: true,
    webAndBrowsers: true,
    feedsAndClipboard: true,
    focusAndSchedules: true,
  },
  customMessage: 'Stay aligned with what matters most right now.',
  showWhyStatement: true,
  whyStatement: '',
  redirectTarget: 'focus',
  breathingSeconds: 5,
  showReasonAndReset: true,
  showDailyBlockCount: true,
};

export const DEFAULT_FOCUS_PROFILES_POLICY: FocusProfilesPolicy = {
  enabled: false,
  profiles: [],
  quickPresetsMinutes: [15, 25, 45, 90],
  pauseNextSessionUntilMs: 0,
  activeQuickProfileId: '',
  activeQuickUntilMs: 0,
};

export const DEFAULT_SHIELD_SUITE_POLICY: ShieldSuitePolicy = {
  dailyOpenCaps: {},
  safeSearchEnabled: true,
  youtubeRestrictedMode: true,
  blockPrivateTabs: true,
  categoryPacks: {
    adult: true,
    gambling: false,
    socialVideo: false,
    gamingShoppingNewsDating: false,
  },
  customBlockedUrls: [],
  customAllowedUrls: [],
  scanBrowserTitleAndUrl: true,
  mindfulInterventions: {},
  notifications: {
    muteBlockedDuringFocus: false,
    digestEnabled: false,
    hideHomeBadges: false,
  },
  strictGuards: {
    blockSplitAndFloating: true,
    lockGuardSettingsPages: true,
    quarantineNewInstalls: false,
    blockSideloadAndDevDuringFocus: true,
  },
  partner: {
    enabled: false,
    partnerEmail: '',
    instantTamperAlerts: true,
    requireCodeToWeaken: false,
    summaryCadence: 'off',
  },
  controlledBreaks: {
    peekPassEnabled: true,
    peekPassMinutes: 5,
    peekPassPerDay: 1,
    earnTimeEnabled: true,
    earnMinutesPerHabit: 5,
    earnMinutesPerFocus15m: 10,
    graceWarningMinutes: 2,
  },
};

export const BUILTIN_CATEGORY_DOMAINS: Record<keyof CategoryPacksConfig, string[]> = {
  adult: [
    'pornhub.com',
    'xvideos.com',
    'xnxx.com',
    'xhamster.com',
    'redtube.com',
    'youporn.com',
    'onlyfans.com',
    'chaturbate.com',
    'rule34.xxx',
    'nhentai.net',
  ],
  gambling: [
    'bet365.com',
    'draftkings.com',
    'fanduel.com',
    'pokerstars.com',
    'stake.com',
    'betway.com',
    '1xbet.com',
    'bwin.com',
  ],
  socialVideo: [
    'instagram.com',
    'tiktok.com',
    'facebook.com',
    'x.com',
    'twitter.com',
    'reddit.com',
    'snapchat.com',
    'youtube.com',
    'netflix.com',
    'twitch.tv',
  ],
  gamingShoppingNewsDating: [
    'store.steampowered.com',
    'roblox.com',
    'amazon.com',
    'ebay.com',
    'aliexpress.com',
    'tinder.com',
    'bumble.com',
    'hinge.co',
    'cnn.com',
    'buzzfeed.com',
  ],
};

export const CHALLENGE_PHRASES: readonly string[] = [
  'I choose focus over impulse right now.',
  'My attention belongs to my goals today.',
  'Five quiet seconds beats one hour of regret.',
  'I am building self-trust with every pause.',
];

const PACKAGE_RE = /^[a-zA-Z0-9._-]{2,160}$/;
const URL_PATTERN_RE = /^[a-zA-Z0-9.*:/?&=_%+-]{2,200}$/;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function clampInt(val: unknown, min: number, max: number, fallback: number): number {
  const n = typeof val === 'number' ? val : Number(val);
  if (!Number.isFinite(n)) return fallback;
  return Math.max(min, Math.min(max, Math.floor(n)));
}

function clampFloat(val: unknown, min: number, max: number, fallback: number): number {
  const n = typeof val === 'number' ? val : Number(val);
  if (!Number.isFinite(n)) return fallback;
  return Math.max(min, Math.min(max, n));
}

function cleanText(val: unknown, maxLen: number): string {
  return typeof val === 'string' ? val.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, maxLen) : '';
}

function cleanStringList(val: unknown, maxItems: number, maxLen: number, regex?: RegExp): string[] {
  if (!Array.isArray(val)) return [];
  const seen = new Set<string>();
  const out: string[] = [];
  for (const item of val) {
    if (out.length >= maxItems) break;
    const cleaned = cleanText(item, maxLen);
    if (!cleaned) continue;
    if (regex && !regex.test(cleaned)) continue;
    if (seen.has(cleaned)) continue;
    seen.add(cleaned);
    out.push(cleaned);
  }
  return out;
}

export function sanitizeScheduleWindow(raw: unknown): ScheduleWindow | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
  const obj = raw as Record<string, unknown>;
  const dayMask = clampInt(obj.dayMask, 0, ALL_DAYS_MASK, 0);
  if (dayMask <= 0) return null;
  const startMinute = clampInt(obj.startMinute, 0, 1439, 0);
  const endMinute = clampInt(obj.endMinute, 0, 1439, 0);
  if (startMinute === endMinute) return null;
  return { dayMask, startMinute, endMinute };
}

function sanitizeWindowMap(raw: unknown, maxKeys: number): Record<string, ScheduleWindow[]> {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return {};
  const out: Record<string, ScheduleWindow[]> = {};
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    if (Object.keys(out).length >= maxKeys) break;
    const key = cleanText(k, 160);
    if (!key || !Array.isArray(v)) continue;
    const wins = v.slice(0, 14).map(sanitizeScheduleWindow).filter((w): w is ScheduleWindow => w !== null);
    if (wins.length > 0) out[key] = wins;
  }
  return out;
}

export function sanitizeAllowedSchedulePolicy(raw: unknown): AllowedSchedulePolicy {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return { ...DEFAULT_ALLOWED_SCHEDULE_POLICY, appWindows: {}, groupWindows: {} };
  }
  const obj = raw as Record<string, unknown>;
  return {
    enabled: obj.enabled === true,
    graceWarningMinutes: clampInt(obj.graceWarningMinutes, 0, 15, 2),
    appWindows: sanitizeWindowMap(obj.appWindows, 80),
    groupWindows: sanitizeWindowMap(obj.groupWindows, 20),
  };
}

export function sanitizeBlockScreenPolicy(raw: unknown): BlockScreenPolicy {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return {
      ...DEFAULT_BLOCK_SCREEN_POLICY,
      enabledCategories: { ...DEFAULT_BLOCK_SCREEN_POLICY.enabledCategories },
    };
  }
  const obj = raw as Record<string, unknown>;
  const mode: BlockScreenMode =
    obj.mode === 'popup_card' || obj.mode === 'silent_home' ? obj.mode : 'overlay';
  const redirectTarget: BlockRedirectTarget =
    obj.redirectTarget === 'notes' ||
    obj.redirectTarget === 'goals' ||
    obj.redirectTarget === 'none'
      ? obj.redirectTarget
      : 'focus';
  const catsRaw =
    obj.enabledCategories && typeof obj.enabledCategories === 'object'
      ? (obj.enabledCategories as Record<string, unknown>)
      : {};
  return {
    mode,
    enabledCategories: {
      appsAndTimers: catsRaw.appsAndTimers !== false,
      webAndBrowsers: catsRaw.webAndBrowsers !== false,
      feedsAndClipboard: catsRaw.feedsAndClipboard !== false,
      focusAndSchedules: catsRaw.focusAndSchedules !== false,
    },
    customMessage:
      cleanText(obj.customMessage, 220) || DEFAULT_BLOCK_SCREEN_POLICY.customMessage,
    showWhyStatement: obj.showWhyStatement !== false,
    whyStatement: cleanText(obj.whyStatement, 220),
    redirectTarget,
    breathingSeconds: clampInt(obj.breathingSeconds, 0, 60, 5),
    showReasonAndReset: obj.showReasonAndReset !== false,
    showDailyBlockCount: obj.showDailyBlockCount !== false,
  };
}

export function sanitizeFocusProfilesPolicy(raw: unknown): FocusProfilesPolicy {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return { ...DEFAULT_FOCUS_PROFILES_POLICY, profiles: [], quickPresetsMinutes: [15, 25, 45, 90] };
  }
  const obj = raw as Record<string, unknown>;
  const profiles: FocusProfile[] = [];
  const seenIds = new Set<string>();
  if (Array.isArray(obj.profiles)) {
    for (let i = 0; i < obj.profiles.length && profiles.length < 12; i++) {
      const pRaw = obj.profiles[i];
      if (!pRaw || typeof pRaw !== 'object' || Array.isArray(pRaw)) continue;
      const p = pRaw as Record<string, unknown>;
      const id = cleanText(p.id, 64).replace(/[^a-zA-Z0-9_-]/g, '') || `focus_${i + 1}`;
      const name = cleanText(p.name, 40);
      if (!name || seenIds.has(id)) continue;
      seenIds.add(id);
      const geoRaw =
        p.geofence && typeof p.geofence === 'object' ? (p.geofence as Record<string, unknown>) : {};
      const wins = Array.isArray(p.windows)
        ? p.windows.slice(0, 14).map(sanitizeScheduleWindow).filter((w): w is ScheduleWindow => w !== null)
        : [];
      profiles.push({
        id,
        name,
        allowedPackages: cleanStringList(p.allowedPackages, 80, 160, PACKAGE_RE),
        strictLock: p.strictLock !== false,
        requireReleaseFriction: p.requireReleaseFriction === true,
        pomodoroWorkMinutes: clampInt(p.pomodoroWorkMinutes, 0, 180, 0),
        pomodoroBreakMinutes: clampInt(p.pomodoroBreakMinutes, 0, 60, 5),
        windows: wins,
        wifiSsids: cleanStringList(p.wifiSsids, 12, 64),
        geofence: {
          enabled: geoRaw.enabled === true,
          label: cleanText(geoRaw.label, 40) || 'Zone',
          latitude: clampFloat(geoRaw.latitude, -90, 90, 0),
          longitude: clampFloat(geoRaw.longitude, -180, 180, 0),
          radiusMeters: clampInt(geoRaw.radiusMeters, 50, 5000, 200),
        },
        chargingOnly: p.chargingOnly === true,
        bedtimeOnly: p.bedtimeOnly === true,
      });
    }
  }
  const presets = Array.isArray(obj.quickPresetsMinutes)
    ? obj.quickPresetsMinutes
        .map((m) => clampInt(m, 5, 480, 25))
        .filter((m, idx, arr) => arr.indexOf(m) === idx)
        .slice(0, 6)
    : [15, 25, 45, 90];
  return {
    enabled: obj.enabled === true,
    profiles,
    quickPresetsMinutes: presets.length > 0 ? presets : [15, 25, 45, 90],
    pauseNextSessionUntilMs: clampInt(obj.pauseNextSessionUntilMs, 0, Number.MAX_SAFE_INTEGER, 0),
    activeQuickProfileId: cleanText(obj.activeQuickProfileId, 64),
    activeQuickUntilMs: clampInt(obj.activeQuickUntilMs, 0, Number.MAX_SAFE_INTEGER, 0),
  };
}

export function sanitizeShieldSuitePolicy(raw: unknown): ShieldSuitePolicy {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
    return {
      ...DEFAULT_SHIELD_SUITE_POLICY,
      dailyOpenCaps: {},
      customBlockedUrls: [],
      customAllowedUrls: [],
      mindfulInterventions: {},
      categoryPacks: { ...DEFAULT_SHIELD_SUITE_POLICY.categoryPacks },
      notifications: { ...DEFAULT_SHIELD_SUITE_POLICY.notifications },
      strictGuards: { ...DEFAULT_SHIELD_SUITE_POLICY.strictGuards },
      partner: { ...DEFAULT_SHIELD_SUITE_POLICY.partner },
      controlledBreaks: { ...DEFAULT_SHIELD_SUITE_POLICY.controlledBreaks },
    };
  }
  const obj = raw as Record<string, unknown>;
  const openCaps: Record<string, number> = {};
  if (obj.dailyOpenCaps && typeof obj.dailyOpenCaps === 'object' && !Array.isArray(obj.dailyOpenCaps)) {
    for (const [k, v] of Object.entries(obj.dailyOpenCaps as Record<string, unknown>)) {
      if (Object.keys(openCaps).length >= 80) break;
      if (!PACKAGE_RE.test(k)) continue;
      const cap = clampInt(v, 0, 200, 0);
      if (cap > 0) openCaps[k] = cap;
    }
  }
  const interventions: Record<string, AppInterventionConfig> = {};
  if (
    obj.mindfulInterventions &&
    typeof obj.mindfulInterventions === 'object' &&
    !Array.isArray(obj.mindfulInterventions)
  ) {
    for (const [k, v] of Object.entries(obj.mindfulInterventions as Record<string, unknown>)) {
      if (Object.keys(interventions).length >= 80) break;
      if (!PACKAGE_RE.test(k) || !v || typeof v !== 'object') continue;
      const item = v as Record<string, unknown>;
      const style: InterventionStyle =
        item.style === 'timed' ||
        item.style === 'breathing' ||
        item.style === 'reason' ||
        item.style === 'math' ||
        item.style === 'phrase'
          ? item.style
          : 'none';
      if (style === 'none') continue;
      interventions[k] = {
        style,
        seconds: clampInt(item.seconds, 3, 60, 10),
        minReasonChars: clampInt(item.minReasonChars, 4, 80, 10),
      };
    }
  }
  const cats = (obj.categoryPacks ?? {}) as Record<string, unknown>;
  const notifs = (obj.notifications ?? {}) as Record<string, unknown>;
  const strict = (obj.strictGuards ?? {}) as Record<string, unknown>;
  const partner = (obj.partner ?? {}) as Record<string, unknown>;
  const breaks = (obj.controlledBreaks ?? {}) as Record<string, unknown>;
  const rawEmail = cleanText(partner.partnerEmail, 160);
  const cadence: PartnerOversightConfig['summaryCadence'] =
    partner.summaryCadence === 'daily' || partner.summaryCadence === 'weekly'
      ? partner.summaryCadence
      : 'off';

  return {
    dailyOpenCaps: openCaps,
    safeSearchEnabled: obj.safeSearchEnabled !== false,
    youtubeRestrictedMode: obj.youtubeRestrictedMode !== false,
    blockPrivateTabs: obj.blockPrivateTabs !== false,
    categoryPacks: {
      adult: cats.adult !== false,
      gambling: cats.gambling === true,
      socialVideo: cats.socialVideo === true,
      gamingShoppingNewsDating: cats.gamingShoppingNewsDating === true,
    },
    customBlockedUrls: cleanStringList(obj.customBlockedUrls, 100, 200, URL_PATTERN_RE),
    customAllowedUrls: cleanStringList(obj.customAllowedUrls, 100, 200, URL_PATTERN_RE),
    scanBrowserTitleAndUrl: obj.scanBrowserTitleAndUrl !== false,
    mindfulInterventions: interventions,
    notifications: {
      muteBlockedDuringFocus: notifs.muteBlockedDuringFocus === true,
      digestEnabled: notifs.digestEnabled === true,
      hideHomeBadges: notifs.hideHomeBadges === true,
    },
    strictGuards: {
      blockSplitAndFloating: strict.blockSplitAndFloating !== false,
      lockGuardSettingsPages: strict.lockGuardSettingsPages !== false,
      quarantineNewInstalls: strict.quarantineNewInstalls === true,
      blockSideloadAndDevDuringFocus: strict.blockSideloadAndDevDuringFocus !== false,
    },
    partner: {
      enabled: partner.enabled === true,
      partnerEmail: EMAIL_RE.test(rawEmail) ? rawEmail : '',
      instantTamperAlerts: partner.instantTamperAlerts !== false,
      requireCodeToWeaken: partner.requireCodeToWeaken === true,
      summaryCadence: cadence,
    },
    controlledBreaks: {
      peekPassEnabled: breaks.peekPassEnabled !== false,
      peekPassMinutes: clampInt(breaks.peekPassMinutes, 1, 30, 5),
      peekPassPerDay: clampInt(breaks.peekPassPerDay, 0, 5, 1),
      earnTimeEnabled: breaks.earnTimeEnabled !== false,
      earnMinutesPerHabit: clampInt(breaks.earnMinutesPerHabit, 1, 60, 5),
      earnMinutesPerFocus15m: clampInt(breaks.earnMinutesPerFocus15m, 1, 60, 10),
      graceWarningMinutes: clampInt(breaks.graceWarningMinutes, 0, 15, 2),
    },
  };
}

export function dayBitForDate(date: Date): DayBit {
  const jsDay = date.getDay(); // 0=Sun..6=Sat
  const match = DAY_LABELS.find((d) => d.jsDay === jsDay);
  return match ? match.bit : 1;
}

export function prevDayBit(bit: DayBit): DayBit {
  return bit === 1 ? 64 : ((bit >> 1) as DayBit);
}

/** Checks whether nowMs falls inside a recurring ScheduleWindow (handles midnight crossing). */
export function isWindowActiveAt(window: ScheduleWindow, nowMs: number): boolean {
  const d = new Date(nowMs);
  const minuteNow = d.getHours() * 60 + d.getMinutes();
  const todayBit = dayBitForDate(d);
  const yestBit = prevDayBit(todayBit);

  if (window.endMinute > window.startMinute) {
    return (window.dayMask & todayBit) !== 0 && minuteNow >= window.startMinute && minuteNow < window.endMinute;
  }
  // Crosses midnight (e.g. 22:00 -> 06:00)
  const inEvening = (window.dayMask & todayBit) !== 0 && minuteNow >= window.startMinute;
  const inMorning = (window.dayMask & yestBit) !== 0 && minuteNow < window.endMinute;
  return inEvening || inMorning;
}

/** Returns remaining minutes in the active window (or null if outside). */
export function minutesUntilWindowEnds(window: ScheduleWindow, nowMs: number): number | null {
  if (!isWindowActiveAt(window, nowMs)) return null;
  const d = new Date(nowMs);
  const minuteNow = d.getHours() * 60 + d.getMinutes();
  if (window.endMinute > window.startMinute) {
    return window.endMinute - minuteNow;
  }
  return minuteNow >= window.startMinute
    ? 1440 - minuteNow + window.endMinute
    : window.endMinute - minuteNow;
}

export function formatMinuteOfDay(minute: number): string {
  const clamped = Math.max(0, Math.min(1439, Math.floor(minute)));
  const h24 = Math.floor(clamped / 60);
  const m = clamped % 60;
  const suffix = h24 >= 12 ? 'PM' : 'AM';
  const h12 = h24 % 12 === 0 ? 12 : h24 % 12;
  return `${h12}:${String(m).padStart(2, '0')} ${suffix}`;
}

export function formatDayMask(mask: number): string {
  if (mask === ALL_DAYS_MASK) return 'Every day';
  if (mask === WEEKDAYS_MASK) return 'Weekdays';
  if (mask === WEEKENDS_MASK) return 'Weekends';
  return DAY_LABELS.filter((d) => (mask & d.bit) !== 0)
    .map((d) => d.short)
    .join(', ');
}

export interface AllowedScheduleEval {
  allowed: boolean;
  reason: 'allowed' | 'outside_window' | 'schedule_empty_fail_closed';
  graceWarning: boolean;
  minutesRemaining: number | null;
}

/**
 * Evaluates whether a package is inside its allowed schedule windows.
 * Stacks strictly with daily timers: caller enforces BOTH schedule AND timer.
 */
export function evaluateAllowedSchedule(
  policy: AllowedSchedulePolicy,
  packageName: string,
  groupIds: string[],
  nowMs: number
): AllowedScheduleEval {
  if (!policy.enabled) {
    return { allowed: true, reason: 'allowed', graceWarning: false, minutesRemaining: null };
  }
  const appWins = policy.appWindows[packageName] ?? [];
  const grpWins = groupIds.flatMap((id) => policy.groupWindows[id] ?? []);
  const relevant = [...appWins, ...grpWins];
  if (relevant.length === 0) {
    // Package has no custom schedule restriction configured; let timers govern it.
    return { allowed: true, reason: 'allowed', graceWarning: false, minutesRemaining: null };
  }
  let bestRemaining: number | null = null;
  for (const w of relevant) {
    const rem = minutesUntilWindowEnds(w, nowMs);
    if (rem !== null) {
      bestRemaining = bestRemaining === null ? rem : Math.max(bestRemaining, rem);
    }
  }
  if (bestRemaining === null) {
    return { allowed: false, reason: 'outside_window', graceWarning: false, minutesRemaining: null };
  }
  return {
    allowed: true,
    reason: 'allowed',
    graceWarning: policy.graceWarningMinutes > 0 && bestRemaining <= policy.graceWarningMinutes,
    minutesRemaining: bestRemaining,
  };
}

/** Haversine distance in meters between two WGS84 coordinates. */
export function distanceMeters(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const R = 6_371_000;
  const toRad = (deg: number) => (deg * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
  return 2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

export function resolveActiveFocusProfile(
  policy: FocusProfilesPolicy,
  ctx: GuardSuiteContextSnapshot
): FocusProfile | null {
  if (!policy.enabled) return null;

  // Quick manual session overrides pauseNextSessionUntilMs
  if (policy.activeQuickProfileId && policy.activeQuickUntilMs > ctx.nowMs) {
    return policy.profiles.find((p) => p.id === policy.activeQuickProfileId) ?? null;
  }

  if (policy.pauseNextSessionUntilMs > ctx.nowMs) {
    return null;
  }

  const normalizedSsid = (ctx.currentWifiSsid ?? '').trim().toLowerCase();
  for (const profile of policy.profiles) {
    const windowHit = profile.windows.some((w) => isWindowActiveAt(w, ctx.nowMs));
    const wifiHit =
      normalizedSsid.length > 0 &&
      profile.wifiSsids.some((s) => s.trim().toLowerCase() === normalizedSsid);
    const geoHit =
      profile.geofence.enabled &&
      typeof ctx.latitude === 'number' &&
      typeof ctx.longitude === 'number' &&
      distanceMeters(ctx.latitude, ctx.longitude, profile.geofence.latitude, profile.geofence.longitude) <=
        profile.geofence.radiusMeters;
    const chargingHit = profile.chargingOnly && ctx.isCharging === true;
    const bedtimeHit = profile.bedtimeOnly && ctx.isBedtimeWindow === true;

    if (windowHit || wifiHit || geoHit || chargingHit || bedtimeHit) {
      return profile;
    }
  }
  return null;
}

export interface UrlMatchResult {
  blocked: boolean;
  reason: 'allowed' | 'allowlist_override' | 'custom_rule' | 'category_pack' | 'safesearch_redirect';
  category?: keyof CategoryPacksConfig;
  matchedPattern?: string;
  redirectUrl?: string;
}

function wildcardToRegex(pattern: string): RegExp {
  const escaped = pattern
    .trim()
    .toLowerCase()
    .replace(/[.+?^${}()|[\]\\]/g, '\\$&')
    .replace(/\*/g, '.*');
  return new RegExp(`(^|://|\\.|/)${escaped}($|/|\\?|#|&)`, 'i');
}

function normalizeUrlTarget(rawUrl: string): { host: string; full: string } {
  const trimmed = rawUrl.trim().toLowerCase();
  const withProto = trimmed.includes('://') ? trimmed : `https://${trimmed}`;
  try {
    const parsed = new URL(withProto);
    return { host: parsed.hostname.replace(/^www\./, ''), full: `${parsed.hostname}${parsed.pathname}${parsed.search}` };
  } catch {
    return { host: trimmed.replace(/^https?:\/\//, '').split('/')[0].replace(/^www\./, ''), full: trimmed };
  }
}

export function matchUrlPolicy(policy: ShieldSuitePolicy, rawUrl: string): UrlMatchResult {
  const { host, full } = normalizeUrlTarget(rawUrl);
  if (!host) return { blocked: false, reason: 'allowed' };

  // 1. Allowlist overrides always win inside blocked domains
  for (const allowPattern of policy.customAllowedUrls) {
    if (wildcardToRegex(allowPattern).test(full) || wildcardToRegex(allowPattern).test(host)) {
      return { blocked: false, reason: 'allowlist_override', matchedPattern: allowPattern };
    }
  }

  // 2. Custom wildcard blocklist
  for (const blockPattern of policy.customBlockedUrls) {
    if (wildcardToRegex(blockPattern).test(full) || wildcardToRegex(blockPattern).test(host)) {
      return { blocked: true, reason: 'custom_rule', matchedPattern: blockPattern };
    }
  }

  // 3. Built-in category packs
  const packEntries = Object.entries(policy.categoryPacks) as Array<[keyof CategoryPacksConfig, boolean]>;
  for (const [category, enabled] of packEntries) {
    if (!enabled) continue;
    for (const domain of BUILTIN_CATEGORY_DOMAINS[category]) {
      if (host === domain || host.endsWith(`.${domain}`)) {
        return { blocked: true, reason: 'category_pack', category, matchedPattern: domain };
      }
    }
  }

  // 4. SafeSearch / YouTube Restricted Mode enforcement check
  if (policy.safeSearchEnabled) {
    if ((host === 'google.com' || host.endsWith('.google.com')) && full.includes('/search') && !full.includes('safe=active')) {
      return {
        blocked: false,
        reason: 'safesearch_redirect',
        redirectUrl: `${rawUrl.includes('?') ? `${rawUrl}&` : `${rawUrl}?`}safe=active`,
      };
    }
    if ((host === 'bing.com' || host.endsWith('.bing.com')) && full.includes('/search') && !full.includes('adlt=strict')) {
      return {
        blocked: false,
        reason: 'safesearch_redirect',
        redirectUrl: `${rawUrl.includes('?') ? `${rawUrl}&` : `${rawUrl}?`}adlt=strict`,
      };
    }
  }
  if (
    policy.youtubeRestrictedMode &&
    (host === 'youtube.com' || host === 'm.youtube.com') &&
    !full.includes('restrict=strict')
  ) {
    return {
      blocked: false,
      reason: 'safesearch_redirect',
      redirectUrl: `${rawUrl.includes('?') ? `${rawUrl}&` : `${rawUrl}?`}restrict=strict`,
    };
  }

  return { blocked: false, reason: 'allowed' };
}

export function calculateEarnedMinutes(
  breaks: ControlledBreaksConfig,
  completedHabits: number,
  focusMinutes: number
): number {
  if (!breaks.earnTimeEnabled) return 0;
  const fromHabits = Math.max(0, Math.floor(completedHabits)) * breaks.earnMinutesPerHabit;
  const fromFocus = Math.floor(Math.max(0, focusMinutes) / 15) * breaks.earnMinutesPerFocus15m;
  return Math.min(240, fromHabits + fromFocus);
}

export interface MathChallenge {
  prompt: string;
  answer: string;
}

export function generateMathChallenge(seed: number): MathChallenge {
  const safe = Math.abs(Math.floor(seed));
  const a = 12 + (safe % 23);
  const b = 7 + ((safe * 3) % 19);
  const add = safe % 2 === 0;
  return {
    prompt: add ? `${a} + ${b}` : `${a + b} - ${b}`,
    answer: add ? String(a + b) : String(a),
  };
}

export interface GuardSuiteEditTransition {
  allowedImmediately: boolean;
  requiresGate: boolean;
  reasons: string[];
}

/** Prevents silent loosening of active schedules, strict guards, or Focus locks under friction. */
export function decideGuardSuiteEditTransition(
  prev: GuardSuiteBundle,
  next: GuardSuiteBundle,
  kioskActive: boolean,
  frictionActive: boolean
): GuardSuiteEditTransition {
  if (!kioskActive || !frictionActive) {
    return { allowedImmediately: true, requiresGate: false, reasons: [] };
  }
  const reasons: string[] = [];
  if (prev.allowedSchedulePolicy.enabled && !next.allowedSchedulePolicy.enabled) {
    reasons.push('allowed_schedule_disabled');
  }
  if (prev.focusProfilesPolicy.enabled && !next.focusProfilesPolicy.enabled) {
    reasons.push('focus_schedules_disabled');
  }
  if (prev.shieldSuitePolicy.safeSearchEnabled && !next.shieldSuitePolicy.safeSearchEnabled) {
    reasons.push('safesearch_disabled');
  }
  if (prev.shieldSuitePolicy.youtubeRestrictedMode && !next.shieldSuitePolicy.youtubeRestrictedMode) {
    reasons.push('youtube_restricted_disabled');
  }
  if (prev.shieldSuitePolicy.blockPrivateTabs && !next.shieldSuitePolicy.blockPrivateTabs) {
    reasons.push('private_tabs_guard_disabled');
  }
  if (prev.shieldSuitePolicy.categoryPacks.adult && !next.shieldSuitePolicy.categoryPacks.adult) {
    reasons.push('adult_pack_disabled');
  }
  if (prev.shieldSuitePolicy.strictGuards.blockSplitAndFloating && !next.shieldSuitePolicy.strictGuards.blockSplitAndFloating) {
    reasons.push('split_screen_guard_disabled');
  }
  if (prev.shieldSuitePolicy.strictGuards.lockGuardSettingsPages && !next.shieldSuitePolicy.strictGuards.lockGuardSettingsPages) {
    reasons.push('settings_lock_disabled');
  }
  if (prev.shieldSuitePolicy.partner.requireCodeToWeaken && !next.shieldSuitePolicy.partner.requireCodeToWeaken) {
    reasons.push('partner_code_gate_disabled');
  }
  return {
    allowedImmediately: reasons.length === 0,
    requiresGate: reasons.length > 0,
    reasons,
  };
}

export function formatPartnerSummaryReport(params: {
  deviceLabel: string;
  cleanStreakDays: number;
  blockedAttemptsToday: number;
  tamperWarningsCount: number;
  activeFocusName: string | null;
  enabledPacks: string[];
}): string {
  return [
    `Ironclax OS Accountability Report — ${params.deviceLabel}`,
    `Clean streak: ${params.cleanStreakDays} days`,
    `Blocked attempts today: ${params.blockedAttemptsToday}`,
    `Tamper warnings: ${params.tamperWarningsCount}`,
    `Active focus profile: ${params.activeFocusName ?? 'None'}`,
    `Category packs: ${params.enabledPacks.length > 0 ? params.enabledPacks.join(', ') : 'None'}`,
  ].join('\n');
}
