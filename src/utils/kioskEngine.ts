import { AppTimerPolicy, DEFAULT_APP_TIMER_POLICY } from './appTimerEngine';
import {
  AllowedSchedulePolicy,
  BlockScreenPolicy,
  DEFAULT_ALLOWED_SCHEDULE_POLICY,
  DEFAULT_BLOCK_SCREEN_POLICY,
  DEFAULT_FOCUS_PROFILES_POLICY,
  DEFAULT_SHIELD_SUITE_POLICY,
  FocusProfilesPolicy,
  ShieldSuitePolicy,
} from './guardSuiteEngine';

export type RestrictionKey =
  | 'DISALLOW_SAFE_BOOT'
  | 'DISALLOW_FACTORY_RESET'
  | 'DISALLOW_ADD_USER'
  | 'DISALLOW_APPS_CONTROL';

export type ExtendedPolicyKey =
  | 'DISALLOW_USB_FILE_TRANSFER'
  | 'DISALLOW_MOUNT_PHYSICAL_MEDIA'
  | 'DISALLOW_CONFIG_DATE_TIME'
  | 'SET_STATUS_BAR_DISABLED'
  | 'SET_CAMERA_DISABLED'
  | 'SET_KEYGUARD_DISABLED'
  | 'SET_SCREEN_CAPTURE_DISABLED'
  | 'KEEP_SCREEN_AWAKE';

export type HardwareLockPolicyKey =
  | 'statusBarDisabled'
  | 'keyguardDisabled'
  | 'cameraDisabled'
  | 'usbTransferBlocked'
  | 'dateTimeLocked'
  | 'screenCaptureDisabled'
  | 'keepScreenAwake'
  | 'blockPasswordClipboard';

export interface HardwareLockPolicies {
  statusBarDisabled: boolean;
  keyguardDisabled: boolean;
  cameraDisabled: boolean;
  usbTransferBlocked: boolean;
  dateTimeLocked: boolean;
  screenCaptureDisabled: boolean;
  keepScreenAwake: boolean;
  blockPasswordClipboard: boolean;
}

export type FamilyDnsMode = 'cloudflare' | 'cleanbrowsing' | 'off';

export type BlockerShieldToggleKey =
  | 'disablePornOnBrowsers'
  | 'blockInAppBrowsers'
  | 'blockAllInAppBrowsers'
  | 'blockUnsupportedBrowsers'
  | 'blockShortFormFeeds';

export interface BlockerShieldPolicies {
  disablePornOnBrowsers: boolean;
  blockInAppBrowsers: boolean;
  blockAllInAppBrowsers: boolean;
  inAppBrowserWhitelist: string[];
  blockUnsupportedBrowsers: boolean;
  blockShortFormFeeds: boolean;
  familyDnsMode: FamilyDnsMode;
  blockedKeywords: string[];
  strictShieldLockUntilMs: number;
}

export type KioskOperationMode = 'multi_app' | 'single_app' | 'kiosk_browser';

export interface SimulatedAndroidApp {
  packageName: string;
  label: string;
  category: 'Focus' | 'Enterprise' | 'Utility' | 'System';
  isSystemRestricted: boolean;
  isUnsupportedBrowser?: boolean;
  description: string;
}

export interface AllowedAppConfig {
  passwordProtected: boolean;
}

export type KioskScreen =
  | 'home'
  | 'app_lock_task'
  | 'self_improvement'
  | 'kiosk_browser'
  | 'pin_gate'
  | 'admin_settings'
  | 'android_settings'
  | 'rebooting';

export type PinGateTarget = 'admin_settings' | 'exit_lock_task' | 'unlock_system';

export interface PolicyEvent {
  id: string;
  timestamp: string;
  apiCall: string;
  detail: string;
  outcome: 'enforced' | 'blocked' | 'allowed' | 'info';
}

export interface DowntimeSchedule {
  enabled: boolean;
  startHour: number;
  endHour: number;
  simulateActiveNow: boolean;
}

export type ProtectionProfileId = 'work' | 'study' | 'deep_detox';

export interface ProtectionProfilePreset {
  id: ProtectionProfileId;
  label: string;
  tagline: string;
  kioskMode: KioskOperationMode;
  singleAppPackage: string | null;
  allowedPackages: string[];
  allowedDomains: string[];
  downtimeEnabled: boolean;
  focusMinutes: number;
  strictLockMinutes: number;
}

export const COOL_OFF_DELAY_OPTIONS = [0, 5, 15, 60, 720, 1440, 4320, 10080, 43200] as const;
export type CoolOffDelayMinutes = (typeof COOL_OFF_DELAY_OPTIONS)[number];
export const CONSUMER_COOL_OFF_OPTIONS = [0, 720, 1440, 4320, 10080, 43200] as const;

export type ReleaseFrictionMode = 'cooldown' | 'ironclad' | 'partner_cosign' | 'schedule_wifi';

export interface AuditEventEntry {
  id: string;
  type: string;
  detail: string;
  atMs: number;
}

export interface PendingProtectionDisable {
  id: string;
  actionType: 'disable_device_owner' | 'weaken_shield' | 'disable_dns';
  shieldKey?: BlockerShieldToggleKey;
  label: string;
  requestedAtMs: number;
  readyAtMs: number;
  mode?: ReleaseFrictionMode;
  cooldownToken?: string;
}

export interface AllyConfig {
  name: string;
  contact: string;
  notifyOnTamper: boolean;
  notifyOnCoolOff: boolean;
}

export type AllyAlertCategory = 'tamper' | 'uninstall' | 'cool_off' | 'panic';
export type AllyAlertSeverity = 'high' | 'medium' | 'info';

export interface AllyAlertEntry {
  id: string;
  timestamp: string;
  createdAtMs: number;
  category: AllyAlertCategory;
  severity: AllyAlertSeverity;
  summary: string;
}

export interface DailyUsageStat {
  date: string;
  screenTimeSeconds: number;
  blockedEvents: number;
}

export const MAX_DAILY_USAGE_HISTORY_DAYS = 14;

export interface KioskState {
  isDeviceOwner: boolean;
  adminPin: string;
  failedPinAttempts: number;
  pinLockedUntilMs: number;
  kioskMode: KioskOperationMode;
  singleAppPackage: string | null;
  kioskTitle: string;
  activeProfile: ProtectionProfileId | null;
  releaseMode: ReleaseFrictionMode;
  coolOffDelayMinutes: CoolOffDelayMinutes;
  pendingProtectionDisable: PendingProtectionDisable | null;
  vpnDnsEnabled: boolean;
  essentialUtilityExemptions: boolean;
  monochromeLauncher: boolean;
  trustedWifiSsids: string[];
  partnerCoSignCodeHash: string;
  lastHeartbeatMs: number;
  auditEvents: AuditEventEntry[];
  allyConfig: AllyConfig;
  allyAlertLog: AllyAlertEntry[];
  adminRestrictions: Record<RestrictionKey, boolean>;
  hardwareLocks: HardwareLockPolicies;
  blockerShields: BlockerShieldPolicies;
  appTimeLimits: Record<string, number>;
  appTimerPolicy?: AppTimerPolicy;
  allowedSchedulePolicy?: AllowedSchedulePolicy;
  blockScreenPolicy?: BlockScreenPolicy;
  focusProfilesPolicy?: FocusProfilesPolicy;
  shieldSuitePolicy?: ShieldSuitePolicy;
  appUsageSeconds: Record<string, number>;
  usageDateIso: string;
  dailyUsageHistory?: DailyUsageStat[];
  downtimeSchedule: DowntimeSchedule;
  focusBlockUntilMs: number;
  panicLockUntilMs: number;
  panicCount: number;
  lastClipboardWipedAt: string | null;
  blockedAttemptsToday: number;
  distrustScore: number;
  tamperEscalationTier: 0 | 1 | 2;
  adminToggleTimestampsMs: number[];
  bypassAttemptTimestampsMs: number[];
  tamperWarningsCount: number;
  allowedDomains: string[];
  browserCurrentUrl: string;
  browserBlockedUrl: string | null;
  customApps: SimulatedAndroidApp[];
  allowedPackages: string[];
  allowedApps: Record<string, AllowedAppConfig>;
  adminUnlocked: boolean;
  activeScreen: KioskScreen;
  activeAppPackage: string | null;
  lockTaskActive: boolean;
  pinGateTarget: PinGateTarget | null;
  blockedNotice: string | null;
  orientation: 'portrait' | 'landscape';
  fontScale: '1.0x' | '1.15x';
  rebootCount: number;
  events: PolicyEvent[];
}

export const DEFAULT_KIOSK_PIN = '1234';
export const MIN_ADMIN_PIN_LENGTH = 4;
export const MAX_ADMIN_PIN_LENGTH = 50;
export const MAX_FAILED_PIN_ATTEMPTS = 5;
export const PIN_LOCKOUT_DURATION_MS = 30_000;

export const TAMPER_WINDOW_MS = 15_000;
export const RAPID_ADMIN_TOGGLE_THRESHOLD = 4;
export const RAPID_BYPASS_SURGE_THRESHOLD = 3;
export const DISTRUST_TIER1_THRESHOLD = 40;
export const DISTRUST_TIER2_THRESHOLD = 70;
export const TIER1_EXTRA_LOCKOUT_SECONDS = 90;
export const TIER2_EXTRA_LOCKOUT_SECONDS = 300;

export const SELF_IMPROVEMENT_PACKAGE = 'com.kiosk.selfimprovement';
export const KIOSK_BROWSER_PACKAGE = 'com.kiosk.browser';
export const MAX_DAILY_APP_LIMIT_MINUTES = 480;
export const PANIC_RECOVERY_MINUTES = 15;

export const ESSENTIAL_FOCUS_PACKAGES = new Set([
  'com.slopstead.ironclax',
  SELF_IMPROVEMENT_PACKAGE,
  'com.android.calculator2',
]);

export const PANIC_EXEMPT_PACKAGES = new Set([
  'com.slopstead.ironclax',
  SELF_IMPROVEMENT_PACKAGE,
]);

export const DEFAULT_DOWNTIME_SCHEDULE: DowntimeSchedule = {
  enabled: false,
  startHour: 22,
  endHour: 6,
  simulateActiveNow: false,
};

export const UNSUPPORTED_BROWSER_PACKAGES = new Set([
  'org.mozilla.firefox',
  'com.opera.browser',
  'com.opera.mini.native',
  'com.brave.browser',
  'com.duckduckgo.mobile.android',
  'com.UCMobile.intl',
  'org.torproject.torbrowser',
  'com.kiwibrowser.browser',
]);

export const DEFAULT_ALLOWED_DOMAINS = [
  'wikipedia.org',
  'developer.android.com',
  'coursera.org',
  'scholar.google.com',
];

export const BLOCKED_DISTRACTION_DOMAINS = [
  'instagram.com',
  'tiktok.com',
  'facebook.com',
  'x.com',
  'twitter.com',
  'reddit.com',
  'youtube.com',
  'pornhub.com',
  'xvideos.com',
  'xnxx.com',
  'onlyfans.com',
  'twitch.tv',
  'chaturbate.com',
  'redtube.com',
  'youporn.com',
];

export const DEFAULT_BLOCKED_KEYWORDS = [
  'porn',
  'xxx',
  'nsfw',
  'onlyfans',
  'hentai',
  'xvideos',
  'xnxx',
  'brazzers',
];

export const DEFAULT_IN_APP_BROWSER_WHITELIST = [
  'com.slopstead.ironclax',
  'com.google.android.apps.docs',
  'com.Slack',
];

export const DEFAULT_ADMIN_RESTRICTIONS: Record<RestrictionKey, boolean> = {
  DISALLOW_SAFE_BOOT: true,
  DISALLOW_FACTORY_RESET: true,
  DISALLOW_ADD_USER: true,
  DISALLOW_APPS_CONTROL: true,
};

export const DEFAULT_HARDWARE_LOCKS: HardwareLockPolicies = {
  statusBarDisabled: true,
  keyguardDisabled: false,
  cameraDisabled: false,
  usbTransferBlocked: true,
  dateTimeLocked: true,
  screenCaptureDisabled: false,
  keepScreenAwake: true,
  blockPasswordClipboard: false,
};

export const DEFAULT_BLOCKER_SHIELDS: BlockerShieldPolicies = {
  disablePornOnBrowsers: true,
  blockInAppBrowsers: true,
  blockAllInAppBrowsers: false,
  inAppBrowserWhitelist: [...DEFAULT_IN_APP_BROWSER_WHITELIST],
  blockUnsupportedBrowsers: true,
  blockShortFormFeeds: true,
  familyDnsMode: 'cloudflare',
  blockedKeywords: [...DEFAULT_BLOCKED_KEYWORDS],
  strictShieldLockUntilMs: 0,
};

export const DEFAULT_ALLY_CONFIG: AllyConfig = {
  name: '',
  contact: '',
  notifyOnTamper: true,
  notifyOnCoolOff: true,
};

export const PROTECTION_PROFILES: Record<ProtectionProfileId, ProtectionProfilePreset> = {
  work: {
    id: 'work',
    label: 'Work',
    tagline: 'Enterprise apps + Kiosk Browser work docs, 25m focus block.',
    kioskMode: 'multi_app',
    singleAppPackage: SELF_IMPROVEMENT_PACKAGE,
    allowedPackages: [
      SELF_IMPROVEMENT_PACKAGE,
      KIOSK_BROWSER_PACKAGE,
      'com.enterprise.pos',
      'com.enterprise.checkin',
      'com.enterprise.scanner',
      'com.android.calculator2',
    ],
    allowedDomains: [
      'wikipedia.org',
      'developer.android.com',
      'scholar.google.com',
      'coursera.org',
    ],
    downtimeEnabled: false,
    focusMinutes: 25,
    strictLockMinutes: 0,
  },
  study: {
    id: 'study',
    label: 'Study',
    tagline: 'Research browser + Calculator + Focus & Growth, Quiet Hours armed, 45m focus.',
    kioskMode: 'multi_app',
    singleAppPackage: SELF_IMPROVEMENT_PACKAGE,
    allowedPackages: [
      SELF_IMPROVEMENT_PACKAGE,
      KIOSK_BROWSER_PACKAGE,
      'com.android.calculator2',
    ],
    allowedDomains: [
      'wikipedia.org',
      'scholar.google.com',
      'coursera.org',
      'khanacademy.org',
    ],
    downtimeEnabled: true,
    focusMinutes: 45,
    strictLockMinutes: 0,
  },
  deep_detox: {
    id: 'deep_detox',
    label: 'Deep Detox',
    tagline: 'Single-app Focus & Growth lock, Quiet Hours active, 60m Focus + 30m Strict Lock.',
    kioskMode: 'single_app',
    singleAppPackage: SELF_IMPROVEMENT_PACKAGE,
    allowedPackages: [
      SELF_IMPROVEMENT_PACKAGE,
      'com.android.calculator2',
    ],
    allowedDomains: ['wikipedia.org'],
    downtimeEnabled: true,
    focusMinutes: 60,
    strictLockMinutes: 30,
  },
};

export const INSTALLED_APPS: SimulatedAndroidApp[] = [
  {
    packageName: SELF_IMPROVEMENT_PACKAGE,
    label: 'Focus & Growth',
    category: 'Focus',
    isSystemRestricted: false,
    description:
      'Integrated self-improvement hub: rich Notion-style notes & diary, habit tracker, task tracker, goal setter, and clean streak anchor.',
  },
  {
    packageName: KIOSK_BROWSER_PACKAGE,
    label: 'Kiosk Browser',
    category: 'Focus',
    isSystemRestricted: false,
    description:
      'Locked WebView browser enforcing domain allowlisting, keyword filtering, Shorts/Reels blocking, and file download blocking.',
  },
  {
    packageName: 'com.enterprise.pos',
    label: 'Retail POS',
    category: 'Enterprise',
    isSystemRestricted: false,
    description: 'Point-of-sale checkout terminal running in pinned LockTask mode.',
  },
  {
    packageName: 'com.enterprise.checkin',
    label: 'Visitor Check-In',
    category: 'Enterprise',
    isSystemRestricted: false,
    description: 'Lobby badge registration & guest directory.',
  },
  {
    packageName: 'com.enterprise.scanner',
    label: 'Inventory Scan',
    category: 'Enterprise',
    isSystemRestricted: false,
    description: 'Warehouse barcode & pallet audit utility.',
  },
  {
    packageName: 'com.enterprise.catalog',
    label: 'Product Catalog',
    category: 'Enterprise',
    isSystemRestricted: false,
    description: 'Interactive showroom catalog & spec sheet viewer.',
  },
  {
    packageName: 'com.android.calculator2',
    label: 'Calculator',
    category: 'Utility',
    isSystemRestricted: false,
    description: 'Standard arithmetic utility.',
  },
  {
    packageName: 'com.android.camera2',
    label: 'Camera',
    category: 'Utility',
    isSystemRestricted: false,
    description: 'Device camera capture.',
  },
  {
    packageName: 'org.mozilla.firefox',
    label: 'Firefox Browser',
    category: 'Utility',
    isSystemRestricted: false,
    isUnsupportedBrowser: true,
    description: 'Unmonitored third-party browser blocked by BlockP/BlockerX Unsupported Browser guard.',
  },
  {
    packageName: 'com.duckduckgo.mobile.android',
    label: 'DuckDuckGo Privacy',
    category: 'Utility',
    isSystemRestricted: false,
    isUnsupportedBrowser: true,
    description: 'Private/incognito third-party browser suspended when Unsupported Browser shield is active.',
  },
  {
    packageName: 'com.android.settings',
    label: 'Android Settings',
    category: 'System',
    isSystemRestricted: true,
    description: 'System network, display, security & app management settings.',
  },
  {
    packageName: 'com.google.android.packageinstaller',
    label: 'Package Installer',
    category: 'System',
    isSystemRestricted: true,
    description: 'Handles APK installs and app uninstallation prompts.',
  },
];

export const RESTRICTED_SYSTEM_PACKAGES = new Set([
  'com.android.settings',
  'com.android.packageinstaller',
  'com.google.android.packageinstaller',
  'com.android.vending',
]);

export function getLocalDateIso(nowMs = Date.now()): string {
  const d = new Date(nowMs);
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

export function createInitialKioskState(): KioskState {
  return {
    isDeviceOwner: true,
    adminPin: DEFAULT_KIOSK_PIN,
    failedPinAttempts: 0,
    pinLockedUntilMs: 0,
    kioskMode: 'multi_app',
    singleAppPackage: SELF_IMPROVEMENT_PACKAGE,
    kioskTitle: 'Kiosk Home',
    activeProfile: null,
    releaseMode: 'cooldown',
    coolOffDelayMinutes: 0,
    pendingProtectionDisable: null,
    vpnDnsEnabled: true,
    essentialUtilityExemptions: true,
    monochromeLauncher: false,
    trustedWifiSsids: [],
    partnerCoSignCodeHash: '',
    lastHeartbeatMs: 1_700_000_000_000,
    auditEvents: [
      {
        id: 'audit-init-1',
        type: 'policy',
        detail: 'Device Owner shield armed (Release timer off).',
        atMs: 1_700_000_000_000,
      },
    ],
    allyConfig: { ...DEFAULT_ALLY_CONFIG },
    allyAlertLog: [],
    adminRestrictions: { ...DEFAULT_ADMIN_RESTRICTIONS },
    hardwareLocks: { ...DEFAULT_HARDWARE_LOCKS },
    blockerShields: {
      ...DEFAULT_BLOCKER_SHIELDS,
      inAppBrowserWhitelist: [...DEFAULT_IN_APP_BROWSER_WHITELIST],
      blockedKeywords: [...DEFAULT_BLOCKED_KEYWORDS],
    },
    appTimeLimits: {},
    appTimerPolicy: { ...DEFAULT_APP_TIMER_POLICY, rules: {}, groups: [], integrity: { ...DEFAULT_APP_TIMER_POLICY.integrity } },
    allowedSchedulePolicy: { ...DEFAULT_ALLOWED_SCHEDULE_POLICY, appWindows: {}, groupWindows: {} },
    blockScreenPolicy: {
      ...DEFAULT_BLOCK_SCREEN_POLICY,
      enabledCategories: { ...DEFAULT_BLOCK_SCREEN_POLICY.enabledCategories },
    },
    focusProfilesPolicy: { ...DEFAULT_FOCUS_PROFILES_POLICY, profiles: [], quickPresetsMinutes: [15, 25, 45, 90] },
    shieldSuitePolicy: {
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
    },
    appUsageSeconds: {},
    usageDateIso: getLocalDateIso(),
    dailyUsageHistory: [],
    downtimeSchedule: { ...DEFAULT_DOWNTIME_SCHEDULE },
    focusBlockUntilMs: 0,
    panicLockUntilMs: 0,
    panicCount: 0,
    lastClipboardWipedAt: null,
    blockedAttemptsToday: 0,
    distrustScore: 0,
    tamperEscalationTier: 0,
    adminToggleTimestampsMs: [],
    bypassAttemptTimestampsMs: [],
    tamperWarningsCount: 0,
    allowedDomains: [...DEFAULT_ALLOWED_DOMAINS],
    browserCurrentUrl: `https://${DEFAULT_ALLOWED_DOMAINS[0]}`,
    browserBlockedUrl: null,
    customApps: [],
    allowedPackages: [
      SELF_IMPROVEMENT_PACKAGE,
      KIOSK_BROWSER_PACKAGE,
      'com.enterprise.pos',
      'com.enterprise.checkin',
      'com.enterprise.scanner',
    ],
    allowedApps: {
      [SELF_IMPROVEMENT_PACKAGE]: { passwordProtected: false },
      [KIOSK_BROWSER_PACKAGE]: { passwordProtected: false },
      'com.enterprise.pos': { passwordProtected: false },
      'com.enterprise.checkin': { passwordProtected: false },
      'com.enterprise.scanner': { passwordProtected: false },
    },
    adminUnlocked: false,
    activeScreen: 'home',
    activeAppPackage: null,
    lockTaskActive: true,
    pinGateTarget: null,
    blockedNotice: null,
    orientation: 'portrait',
    fontScale: '1.0x',
    rebootCount: 0,
    events: [
      {
        id: 'init-1',
        timestamp: '08:30:00',
        apiCall: 'dpm.isDeviceOwnerApp("com.slopstead.ironclax") -> true',
        detail:
          'Enforced DISALLOW_SAFE_BOOT, DISALLOW_FACTORY_RESET, DISALLOW_ADD_USER, DISALLOW_APPS_CONTROL, USB block, Family DNS 1.1.1.3 & SafeSearch/Incognito lock.',
        outcome: 'enforced',
      },
      {
        id: 'init-2',
        timestamp: '08:30:00',
        apiCall: 'dpm.addPersistentPreferredActivity(HOME)',
        detail: 'Pinned KioskLauncherActivity as default HOME launcher.',
        outcome: 'enforced',
      },
    ],
  };
}

export function getAllInstalledApps(state: KioskState): SimulatedAndroidApp[] {
  return [...INSTALLED_APPS, ...(state.customApps ?? [])];
}

export function getEnforcedRestrictions(state: KioskState): Record<RestrictionKey, boolean> {
  if (!state.isDeviceOwner) {
    return {
      DISALLOW_SAFE_BOOT: false,
      DISALLOW_FACTORY_RESET: false,
      DISALLOW_ADD_USER: false,
      DISALLOW_APPS_CONTROL: false,
    };
  }
  const configured = state.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS;
  return {
    DISALLOW_SAFE_BOOT: configured.DISALLOW_SAFE_BOOT,
    DISALLOW_FACTORY_RESET: configured.DISALLOW_FACTORY_RESET,
    DISALLOW_ADD_USER: configured.DISALLOW_ADD_USER,
    DISALLOW_APPS_CONTROL: configured.DISALLOW_APPS_CONTROL && !state.adminUnlocked,
  };
}

export function getExtendedPolicies(state: KioskState): Record<ExtendedPolicyKey, boolean> {
  const hw = state.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS;
  const doActive = state.isDeviceOwner;
  return {
    DISALLOW_USB_FILE_TRANSFER: doActive && hw.usbTransferBlocked,
    DISALLOW_MOUNT_PHYSICAL_MEDIA: doActive && hw.usbTransferBlocked,
    DISALLOW_CONFIG_DATE_TIME: doActive && hw.dateTimeLocked,
    SET_STATUS_BAR_DISABLED: doActive && hw.statusBarDisabled,
    SET_CAMERA_DISABLED: doActive && hw.cameraDisabled,
    SET_KEYGUARD_DISABLED: doActive && hw.keyguardDisabled,
    SET_SCREEN_CAPTURE_DISABLED: doActive && hw.screenCaptureDisabled,
    KEEP_SCREEN_AWAKE: hw.keepScreenAwake,
  };
}

export function isWithinScheduleHours(
  currentHour: number,
  startHour: number,
  endHour: number
): boolean {
  const hour = ((Math.floor(currentHour) % 24) + 24) % 24;
  const start = ((Math.floor(startHour) % 24) + 24) % 24;
  const end = ((Math.floor(endHour) % 24) + 24) % 24;
  if (start === end) return false;
  return start < end ? hour >= start && hour < end : hour >= start || hour < end;
}

export function isDowntimeActive(
  state: KioskState,
  currentHour = new Date().getHours()
): boolean {
  const schedule = state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
  if (!schedule.enabled) return false;
  if (schedule.simulateActiveNow) return true;
  return isWithinScheduleHours(currentHour, schedule.startHour, schedule.endHour);
}

export function getFocusBlockRemainingMinutes(state: KioskState, nowMs = Date.now()): number {
  const diff = (state.focusBlockUntilMs ?? 0) - nowMs;
  return diff > 0 ? Math.ceil(diff / 60_000) : 0;
}

export function getPanicLockRemainingMinutes(state: KioskState, nowMs = Date.now()): number {
  const diff = (state.panicLockUntilMs ?? 0) - nowMs;
  return diff > 0 ? Math.ceil(diff / 60_000) : 0;
}

export function sumAppUsageSeconds(appUsageSeconds: Record<string, number> | undefined): number {
  if (!appUsageSeconds) return 0;
  let total = 0;
  for (const val of Object.values(appUsageSeconds)) {
    if (typeof val === 'number' && Number.isFinite(val) && val > 0) {
      total += Math.round(val);
    }
  }
  return Math.min(86400, Math.max(0, total));
}

export function normalizeDailyUsageHistory(
  history: DailyUsageStat[] | undefined
): DailyUsageStat[] {
  if (!Array.isArray(history) || history.length === 0) return [];
  const byDate = new Map<string, DailyUsageStat>();
  for (const entry of history) {
    if (!entry || typeof entry.date !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(entry.date)) {
      continue;
    }
    const screenTimeSeconds = Number.isFinite(entry.screenTimeSeconds)
      ? Math.max(0, Math.min(86400, Math.round(entry.screenTimeSeconds)))
      : 0;
    const blockedEvents = Number.isFinite(entry.blockedEvents)
      ? Math.max(0, Math.min(100000, Math.round(entry.blockedEvents)))
      : 0;
    const prev = byDate.get(entry.date);
    byDate.set(entry.date, {
      date: entry.date,
      screenTimeSeconds: prev ? Math.max(prev.screenTimeSeconds, screenTimeSeconds) : screenTimeSeconds,
      blockedEvents: prev ? Math.max(prev.blockedEvents, blockedEvents) : blockedEvents,
    });
  }
  return Array.from(byDate.values())
    .sort((a, b) => a.date.localeCompare(b.date))
    .slice(-MAX_DAILY_USAGE_HISTORY_DAYS);
}

export function upsertDailyUsageHistory(
  history: DailyUsageStat[] | undefined,
  dateIso: string,
  screenTimeSeconds: number,
  blockedEvents: number
): DailyUsageStat[] {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateIso)) {
    return normalizeDailyUsageHistory(history);
  }
  const normalized = normalizeDailyUsageHistory(history).filter((e) => e.date !== dateIso);
  normalized.push({
    date: dateIso,
    screenTimeSeconds: Math.max(0, Math.min(86400, Math.round(screenTimeSeconds))),
    blockedEvents: Math.max(0, Math.min(100000, Math.round(blockedEvents))),
  });
  return normalized
    .sort((a, b) => a.date.localeCompare(b.date))
    .slice(-MAX_DAILY_USAGE_HISTORY_DAYS);
}

function recordBlockedAttemptUpdate(state: KioskState): {
  blockedAttemptsToday: number;
  dailyUsageHistory: DailyUsageStat[];
} {
  const nextBlocked = Math.min(100000, (state.blockedAttemptsToday ?? 0) + 1);
  const dateIso = /^\d{4}-\d{2}-\d{2}$/.test(state.usageDateIso)
    ? state.usageDateIso
    : getLocalDateIso();
  const existingScreen =
    (state.dailyUsageHistory ?? []).find((e) => e.date === dateIso)?.screenTimeSeconds ?? 0;
  const currentScreen = Math.max(existingScreen, sumAppUsageSeconds(state.appUsageSeconds));
  return {
    blockedAttemptsToday: nextBlocked,
    dailyUsageHistory: upsertDailyUsageHistory(
      state.dailyUsageHistory,
      dateIso,
      currentScreen,
      nextBlocked
    ),
  };
}

export function ensureUsageDateCurrent(
  state: KioskState,
  todayIso = getLocalDateIso()
): KioskState {
  if (state.usageDateIso === todayIso) {
    return state;
  }
  const prevDate = state.usageDateIso;
  const prevScreenSeconds = sumAppUsageSeconds(state.appUsageSeconds);
  const prevBlocked = Math.max(0, Math.min(100000, Math.round(state.blockedAttemptsToday ?? 0)));
  let nextHistory = normalizeDailyUsageHistory(state.dailyUsageHistory);
  if (
    /^\d{4}-\d{2}-\d{2}$/.test(prevDate) &&
    (prevScreenSeconds > 0 || prevBlocked > 0 || nextHistory.some((e) => e.date === prevDate))
  ) {
    const existingPrev = nextHistory.find((e) => e.date === prevDate);
    nextHistory = upsertDailyUsageHistory(
      nextHistory,
      prevDate,
      Math.max(existingPrev?.screenTimeSeconds ?? 0, prevScreenSeconds),
      Math.max(existingPrev?.blockedEvents ?? 0, prevBlocked)
    );
  }
  return {
    ...state,
    usageDateIso: todayIso,
    appUsageSeconds: {},
    blockedAttemptsToday: 0,
    dailyUsageHistory: nextHistory,
  };
}

export function getAppRemainingSeconds(
  state: KioskState,
  packageName: string,
  todayIso = getLocalDateIso()
): number | null {
  const limitMins = (state.appTimeLimits ?? {})[packageName] ?? 0;
  if (limitMins <= 0) return null;
  const usedSeconds =
    state.usageDateIso === todayIso ? (state.appUsageSeconds ?? {})[packageName] ?? 0 : 0;
  return Math.max(0, limitMins * 60 - usedSeconds);
}

export function getAppScheduleOrLimitBlockReason(
  state: KioskState,
  packageName: string,
  options?: { todayIso?: string; currentHour?: number; nowMs?: number }
): string | null {
  if (state.adminUnlocked) return null;
  const todayIso = options?.todayIso ?? getLocalDateIso(options?.nowMs);
  const nowMs = options?.nowMs ?? Date.now();
  const currentHour = options?.currentHour ?? new Date(nowMs).getHours();

  const panicMinsLeft = getPanicLockRemainingMinutes(state, nowMs);
  if (panicMinsLeft > 0 && !PANIC_EXEMPT_PACKAGES.has(packageName)) {
    return `Locked to Kiosk Dashboard by Emergency Panic Mode (${panicMinsLeft}m remaining).`;
  }

  const limitMins = (state.appTimeLimits ?? {})[packageName] ?? 0;
  const remainingSec = getAppRemainingSeconds(state, packageName, todayIso);
  if (limitMins > 0 && remainingSec !== null && remainingSec <= 0) {
    return `Daily time limit reached (${limitMins}m/day used today). Resets tomorrow or via Admin Settings.`;
  }

  const isEssential = ESSENTIAL_FOCUS_PACKAGES.has(packageName);
  const focusMinsLeft = getFocusBlockRemainingMinutes(state, nowMs);
  if (!isEssential && focusMinsLeft > 0) {
    return `Blocked by Freedom Focus Lock (${focusMinsLeft}m remaining). Only Focus & essential utilities are allowed.`;
  }

  if (!isEssential && isDowntimeActive(state, currentHour)) {
    const sched = state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
    const s = String(sched.startHour).padStart(2, '0');
    const e = String(sched.endHour).padStart(2, '0');
    return `Blocked by Scheduled Quiet Hours (${s}:00–${e}:00). Only Focus & Growth is exempt.`;
  }

  return null;
}

export function getLockTaskWhitelist(state: KioskState, nowMs = Date.now()): string[] {
  const shields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const whitelist = new Set<string>(['com.slopstead.ironclax']);
  for (const pkg of state.allowedPackages) {
    const blockedBrowser =
      !state.adminUnlocked &&
      shields.blockUnsupportedBrowsers &&
      UNSUPPORTED_BROWSER_PACKAGES.has(pkg);
    const timeOrScheduleBlocked =
      !state.adminUnlocked && getAppScheduleOrLimitBlockReason(state, pkg, { nowMs }) !== null;
    if ((!RESTRICTED_SYSTEM_PACKAGES.has(pkg) && !blockedBrowser && !timeOrScheduleBlocked) || state.adminUnlocked) {
      whitelist.add(pkg);
    }
  }
  if (state.adminUnlocked) {
    whitelist.add('com.android.settings');
  }
  return Array.from(whitelist);
}

export function getVisibleHomeApps(state: KioskState): SimulatedAndroidApp[] {
  const allowedSet = new Set(state.allowedPackages);
  return getAllInstalledApps(state).filter(
    (app) => allowedSet.has(app.packageName) && !app.isSystemRestricted
  );
}

export function syncAllowedAppsMap(
  packages: string[],
  existing?: Record<string, AllowedAppConfig>
): Record<string, AllowedAppConfig> {
  const next: Record<string, AllowedAppConfig> = {};
  for (const pkg of packages) {
    next[pkg] = {
      passwordProtected: Boolean(existing?.[pkg]?.passwordProtected),
    };
  }
  return next;
}

export function isAppPasswordProtected(state: KioskState, packageName: string): boolean {
  if (!state.allowedPackages.includes(packageName)) return false;
  return Boolean(state.allowedApps?.[packageName]?.passwordProtected);
}

/**
 * Allows any printable passcode (letters, digits, symbols, interior spaces)
 * between 4 and 50 characters inclusive. Rejects blank strings or ISO control chars.
 */
export function isValidPinFormat(pin: string): boolean {
  if (pin.length < MIN_ADMIN_PIN_LENGTH || pin.length > MAX_ADMIN_PIN_LENGTH) {
    return false;
  }
  if (pin.trim().length === 0) {
    return false;
  }
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u001F\u007F]/.test(pin)) {
    return false;
  }
  return true;
}

export function isValidPackageName(packageName: string): boolean {
  return /^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$/.test(packageName);
}

export function extractHost(rawUrl: string): string {
  const trimmed = rawUrl.trim();
  if (!trimmed) return '';
  const explicitScheme = /^([a-zA-Z][a-zA-Z0-9+.-]*):/.exec(trimmed);
  if (explicitScheme) {
    const scheme = explicitScheme[1].toLowerCase();
    if (scheme !== 'http' && scheme !== 'https') {
      return '';
    }
  }
  const withScheme = trimmed.includes('://') ? trimmed : `https://${trimmed}`;
  try {
    const parsed = new URL(withScheme);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      return '';
    }
    return parsed.hostname.toLowerCase().replace(/^www\./, '');
  } catch (err) {
    if (typeof console !== 'undefined' && typeof console.warn === 'function') {
      console.warn('[kioskEngine:extractHost]', err instanceof Error ? err.message : String(err));
    }
    return '';
  }
}

export function detectBlockedKeywordOrFeed(
  rawText: string,
  blockedKeywords: string[] = DEFAULT_BLOCKED_KEYWORDS,
  blockShortFormFeeds = true
): string | null {
  const lower = rawText.trim().toLowerCase();
  if (!lower) return null;

  if (
    blockShortFormFeeds &&
    (lower.includes('/shorts') ||
      lower.includes('youtube.com/shorts') ||
      lower.includes('/reels') ||
      lower.includes('instagram.com/reels') ||
      lower.includes('tiktok.com'))
  ) {
    return 'Short-form video feed (/shorts or /reels) is blocked by distraction shield.';
  }

  const matchedKeyword = blockedKeywords.find((kw) => {
    const clean = kw.trim().toLowerCase();
    return clean.length > 0 && lower.includes(clean);
  });
  if (matchedKeyword) {
    return `Blocked keyword ("${matchedKeyword}") matched in URL/search query.`;
  }

  return null;
}

export function isUrlAllowedInKioskBrowser(
  rawUrl: string,
  allowedDomains: string[],
  blockedKeywords: string[] = DEFAULT_BLOCKED_KEYWORDS,
  blockShortFormFeeds = true
): { allowed: boolean; host: string; reason?: string } {
  const explicitScheme = /^([a-zA-Z][a-zA-Z0-9+.-]*):/.exec(rawUrl.trim());
  if (explicitScheme) {
    const scheme = explicitScheme[1].toLowerCase();
    if (scheme !== 'http' && scheme !== 'https') {
      return {
        allowed: false,
        host: '',
        reason: `Blocked unsupported URI scheme (${scheme}:). Only http:// and https:// URLs are permitted.`,
      };
    }
  }
  const host = extractHost(rawUrl);
  if (!host) {
    return { allowed: false, host: '', reason: 'Enter a valid http:// or https:// domain or URL.' };
  }
  const blockedMatch = BLOCKED_DISTRACTION_DOMAINS.find(
    (blocked) => host === blocked || host.endsWith(`.${blocked}`)
  );
  if (blockedMatch) {
    return {
      allowed: false,
      host,
      reason: `Blocked distraction / restricted site (${blockedMatch}) cannot be opened in Kiosk Browser.`,
    };
  }

  const keywordOrFeedReason = detectBlockedKeywordOrFeed(
    rawUrl,
    blockedKeywords,
    blockShortFormFeeds
  );
  if (keywordOrFeedReason) {
    return {
      allowed: false,
      host,
      reason: keywordOrFeedReason,
    };
  }

  const isPermitted = allowedDomains.some((domain) => {
    const clean = domain.trim().toLowerCase().replace(/^www\./, '');
    return clean.length > 0 && (host === clean || host.endsWith(`.${clean}`));
  });
  if (!isPermitted) {
    return {
      allowed: false,
      host,
      reason: `${host} is not on the Admin Browser Allowlist.`,
    };
  }
  return { allowed: true, host };
}

export function getPinLockoutRemainingSeconds(state: KioskState, nowMs = Date.now()): number {
  const diff = (state.pinLockedUntilMs ?? 0) - nowMs;
  return diff > 0 ? Math.ceil(diff / 1000) : 0;
}

export function getStrictShieldRemainingMinutes(state: KioskState, nowMs = Date.now()): number {
  const until = state.blockerShields?.strictShieldLockUntilMs ?? 0;
  const diff = until - nowMs;
  return diff > 0 ? Math.ceil(diff / 60_000) : 0;
}

export function getTamperWarningEvents(state: KioskState): PolicyEvent[] {
  return state.events.filter(
    (e) => e.apiCall.includes('TamperDiagnostics') || e.detail.includes('Tamper Warning')
  );
}

function appendEvent(
  events: PolicyEvent[],
  apiCall: string,
  detail: string,
  outcome: PolicyEvent['outcome'],
  timestamp: string
): PolicyEvent[] {
  const next: PolicyEvent = {
    id: `${Date.now()}-${Math.random().toString(36).slice(2, 6)}-${events.length + 1}`,
    timestamp,
    apiCall,
    detail,
    outcome,
  };
  return [next, ...events].slice(0, 36);
}

export function appendAllyAlert(
  log: AllyAlertEntry[] | undefined,
  category: AllyAlertCategory,
  severity: AllyAlertSeverity,
  summary: string,
  timestamp: string,
  nowMs = Date.now()
): AllyAlertEntry[] {
  const current = log ?? [];
  const entry: AllyAlertEntry = {
    id: `ally-${nowMs}-${Math.random().toString(36).slice(2, 6)}-${current.length + 1}`,
    timestamp,
    createdAtMs: nowMs,
    category,
    severity,
    summary,
  };
  return [entry, ...current].slice(0, 30);
}

function applyDistrustAndEscalation(
  state: KioskState,
  delta: number,
  sourceReason: string,
  timestamp: string,
  nowMs: number
): KioskState {
  const nextScore = Math.min(200, (state.distrustScore ?? 0) + delta);
  const prevTier = state.tamperEscalationTier ?? 0;
  const nextTier: 0 | 1 | 2 =
    nextScore >= DISTRUST_TIER2_THRESHOLD
      ? 2
      : nextScore >= DISTRUST_TIER1_THRESHOLD
      ? 1
      : 0;

  let nextState: KioskState = {
    ...state,
    distrustScore: nextScore,
  };

  if (nextTier > prevTier) {
    const extraSeconds =
      nextTier >= 2 ? TIER2_EXTRA_LOCKOUT_SECONDS : TIER1_EXTRA_LOCKOUT_SECONDS;
    const lockUntilMs = Math.max(state.pinLockedUntilMs ?? 0, nowMs + extraSeconds * 1000);
    const currentShields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
    const autoLockUntil =
      nextTier >= 2
        ? Math.max(currentShields.strictShieldLockUntilMs ?? 0, nowMs + 30 * 60_000)
        : currentShields.strictShieldLockUntilMs ?? 0;

    const warningDetail =
      nextTier >= 2
        ? `Tamper Warning: Severe bypass anomaly (${sourceReason}). Enforced +${extraSeconds}s Admin Lockout & 30m Shield Lock.`
        : `Tamper Warning: Bypass threshold exceeded (${sourceReason}). Enforced extra +${extraSeconds}s Admin Lockout.`;

    const evictedFromAdmin = nextState.activeScreen === 'admin_settings';
    nextState = {
      ...nextState,
      tamperEscalationTier: nextTier,
      pinLockedUntilMs: lockUntilMs,
      adminUnlocked: false,
      activeScreen: evictedFromAdmin ? 'pin_gate' : nextState.activeScreen,
      pinGateTarget: evictedFromAdmin ? 'admin_settings' : nextState.pinGateTarget,
      tamperWarningsCount: (nextState.tamperWarningsCount ?? 0) + 1,
      blockedNotice: warningDetail,
      blockerShields:
        nextTier >= 2
          ? { ...currentShields, strictShieldLockUntilMs: autoLockUntil }
          : currentShields,
      allyAlertLog: appendAllyAlert(
        nextState.allyAlertLog,
        'tamper',
        'high',
        warningDetail,
        timestamp,
        nowMs
      ),
      events: appendEvent(
        nextState.events,
        `TamperDiagnostics.escalateLockout(tier=${nextTier}, +${extraSeconds}s)`,
        warningDetail,
        'blocked',
        timestamp
      ),
    };
  }

  return nextState;
}

export function recordAdminSettingMutation(
  state: KioskState,
  actionName: string,
  timestamp = '08:31:25',
  nowMs = Date.now()
): KioskState {
  const cutoff = nowMs - TAMPER_WINDOW_MS;
  const pruned = (state.adminToggleTimestampsMs ?? []).filter(
    (ts) => ts >= cutoff && ts <= nowMs + 1000
  );
  const nextTimestamps = [...pruned, nowMs];

  if (nextTimestamps.length < RAPID_ADMIN_TOGGLE_THRESHOLD) {
    return {
      ...state,
      adminToggleTimestampsMs: nextTimestamps.slice(-20),
    };
  }

  const warningDetail = `Tamper Warning: Rapid admin setting toggling detected (${actionName}, ${nextTimestamps.length} changes in <15s).`;
  const warned: KioskState = {
    ...state,
    adminToggleTimestampsMs: [],
    tamperWarningsCount: (state.tamperWarningsCount ?? 0) + 1,
    allyAlertLog: appendAllyAlert(
      state.allyAlertLog,
      'tamper',
      'high',
      warningDetail,
      timestamp,
      nowMs
    ),
    events: appendEvent(
      state.events,
      'TamperDiagnostics.warn("RAPID_ADMIN_TOGGLE")',
      warningDetail,
      'blocked',
      timestamp
    ),
  };

  return applyDistrustAndEscalation(warned, 20, actionName, timestamp, nowMs);
}

export function recordBypassAttempt(
  state: KioskState,
  source: string,
  points = 5,
  timestamp = '08:31:25',
  nowMs = Date.now()
): KioskState {
  const cutoff = nowMs - TAMPER_WINDOW_MS;
  const pruned = (state.bypassAttemptTimestampsMs ?? []).filter(
    (ts) => ts >= cutoff && ts <= nowMs + 1000
  );
  const nextTimestamps = [...pruned, nowMs];
  const surge = nextTimestamps.length >= RAPID_BYPASS_SURGE_THRESHOLD;

  let working: KioskState = {
    ...state,
    bypassAttemptTimestampsMs: surge ? [] : nextTimestamps.slice(-20),
  };

  if (surge) {
    const warningDetail = `Tamper Warning: Repeated bypass probing detected (${source}).`;
    working = {
      ...working,
      tamperWarningsCount: (working.tamperWarningsCount ?? 0) + 1,
      allyAlertLog: appendAllyAlert(
        working.allyAlertLog,
        'tamper',
        'high',
        warningDetail,
        timestamp,
        nowMs
      ),
      events: appendEvent(
        working.events,
        'TamperDiagnostics.warn("BYPASS_PROBE_SURGE")',
        warningDetail,
        'blocked',
        timestamp
      ),
    };
  }

  return applyDistrustAndEscalation(
    working,
    points + (surge ? 15 : 0),
    source,
    timestamp,
    nowMs
  );
}

export function resetTamperDiagnostics(
  state: KioskState,
  timestamp = '08:31:30'
): KioskState {
  return {
    ...state,
    distrustScore: 0,
    tamperEscalationTier: 0,
    adminToggleTimestampsMs: [],
    bypassAttemptTimestampsMs: [],
    tamperWarningsCount: 0,
    pinLockedUntilMs: 0,
    failedPinAttempts: 0,
    events: appendEvent(
      state.events,
      'TamperDiagnostics.reset()',
      'Cleared bypass warning telemetry & reset internal security escalation counters.',
      'info',
      timestamp
    ),
  };
}

export function addCustomApp(
  state: KioskState,
  label: string,
  packageName: string,
  timestamp = '08:31:02'
): { nextState: KioskState; ok: boolean; error?: string } {
  const trimmedLabel = label.trim();
  const trimmedPkg = packageName.trim();

  if (!trimmedLabel) {
    return { ok: false, error: 'App name is required.', nextState: state };
  }
  if (!isValidPackageName(trimmedPkg)) {
    return {
      ok: false,
      error: 'Enter a valid Android package ID (e.g. com.amazon.kindle).',
      nextState: state,
    };
  }
  if (RESTRICTED_SYSTEM_PACKAGES.has(trimmedPkg) || trimmedPkg === 'com.slopstead.ironclax') {
    return {
      ok: false,
      error: `${trimmedPkg} is protected by Kiosk policy and cannot be added to Kiosk Home.`,
      nextState: state,
    };
  }
  if (getAllInstalledApps(state).some((app) => app.packageName === trimmedPkg)) {
    return {
      ok: false,
      error: `${trimmedPkg} is already installed in the allowlist manager.`,
      nextState: state,
    };
  }

  const newApp: SimulatedAndroidApp = {
    packageName: trimmedPkg,
    label: trimmedLabel,
    category: 'Enterprise',
    isSystemRestricted: false,
    description: `Custom application (${trimmedPkg}) added by Admin and launched in LockTask mode.`,
  };

  const nextAllowed = [...state.allowedPackages, trimmedPkg];
  const nextState: KioskState = {
    ...state,
    customApps: [...(state.customApps ?? []), newApp],
    allowedPackages: nextAllowed,
    allowedApps: syncAllowedAppsMap(nextAllowed, state.allowedApps),
  };

  return {
    ok: true,
    nextState: {
      ...nextState,
      events: appendEvent(
        nextState.events,
        `dpm.setLockTaskPackages(admin, [${getLockTaskWhitelist(nextState).length} pkgs])`,
        `Added ${trimmedLabel} (${trimmedPkg}) from Admin Settings and enabled LockTask launch.`,
        'allowed',
        timestamp
      ),
    },
  };
}

export function launchApp(
  state: KioskState,
  packageName: string,
  timestamp = '08:31:00',
  nowMs = Date.now()
): KioskState {
  const currentState = ensureUsageDateCurrent(state, getLocalDateIso(nowMs));
  const app = getAllInstalledApps(currentState).find((item) => item.packageName === packageName);
  if (!app) return currentState;

  const shields = currentState.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  if (
    (app.isUnsupportedBrowser || UNSUPPORTED_BROWSER_PACKAGES.has(packageName)) &&
    currentState.isDeviceOwner &&
    shields.blockUnsupportedBrowsers &&
    !currentState.adminUnlocked
  ) {
    const blocked: KioskState = {
      ...currentState,
      ...recordBlockedAttemptUpdate(currentState),
      blockedNotice: `${app.label} (${packageName}) is suspended by Unsupported Browser Shield. Only managed Kiosk Browser is allowed.`,
      events: appendEvent(
        currentState.events,
        `KioskGuard.blockUnsupportedBrowser("${packageName}")`,
        `Suspended unmonitored third-party browser ${app.label} to prevent filter bypass.`,
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, `Unsupported browser launch: ${packageName}`, 8, timestamp, nowMs);
  }

  const timeOrScheduleBlock = getAppScheduleOrLimitBlockReason(currentState, packageName, { nowMs });
  if (timeOrScheduleBlock && !currentState.adminUnlocked) {
    const blocked: KioskState = {
      ...currentState,
      ...recordBlockedAttemptUpdate(currentState),
      blockedNotice: `${app.label}: ${timeOrScheduleBlock}`,
      events: appendEvent(
        currentState.events,
        `AppBlockGuard.block("${packageName}")`,
        `${app.label} prevented from launching: ${timeOrScheduleBlock}`,
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, `Schedule/limit bypass attempt: ${packageName}`, 5, timestamp, nowMs);
  }

  if (
    packageName === 'com.android.camera2' &&
    currentState.isDeviceOwner &&
    currentState.hardwareLocks?.cameraDisabled
  ) {
    const blocked: KioskState = {
      ...currentState,
      ...recordBlockedAttemptUpdate(currentState),
      blockedNotice:
        'Camera is disabled by DevicePolicyManager.setCameraDisabled(admin, true).',
      events: appendEvent(
        currentState.events,
        'dpm.getCameraDisabled(admin) -> true',
        'Blocked Camera launch: hardware camera lockdown enabled.',
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, `Disabled camera launch: ${packageName}`, 5, timestamp, nowMs);
  }

  if (app.isSystemRestricted && !currentState.adminUnlocked) {
    const blocked: KioskState = {
      ...currentState,
      ...recordBlockedAttemptUpdate(currentState),
      blockedNotice: `${app.label} (${app.packageName}) is blocked by Device Owner policy unless unlocked with the Admin PIN.`,
      events: appendEvent(
        currentState.events,
        `KioskGuard.block("${packageName}")`,
        `Blocked access to ${app.label}: DISALLOW_APPS_CONTROL and package suspension active.`,
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, `Restricted system launch: ${packageName}`, 6, timestamp, nowMs);
  }

  if (packageName === 'com.android.settings' && currentState.adminUnlocked) {
    return {
      ...currentState,
      activeScreen: 'android_settings',
      activeAppPackage: packageName,
      lockTaskActive: false,
      blockedNotice: null,
      events: appendEvent(
        currentState.events,
        'startActivity(Settings.ACTION_SETTINGS)',
        'Opened Android Settings using temporary Admin PIN unlock.',
        'allowed',
        timestamp
      ),
    };
  }

  const isAllowed = currentState.allowedPackages.includes(packageName) || currentState.adminUnlocked;
  if (!isAllowed) {
    return {
      ...currentState,
      blockedNotice: `${app.label} is not in the allowed kiosk app list.`,
      events: appendEvent(
        currentState.events,
        `launchPackageInKioskMode("${packageName}") -> false`,
        'Rejected launch: package not in Admin allowlist.',
        'blocked',
        timestamp
      ),
    };
  }

  if (packageName === SELF_IMPROVEMENT_PACKAGE) {
    return {
      ...currentState,
      activeScreen: 'self_improvement',
      activeAppPackage: packageName,
      lockTaskActive: currentState.isDeviceOwner,
      blockedNotice: null,
      events: appendEvent(
        currentState.events,
        'startActivity(SelfImprovementActivity, setLockTaskEnabled(true))',
        'Launched integrated Focus & Growth self-improvement hub in LockTask mode.',
        'allowed',
        timestamp
      ),
    };
  }

  if (packageName === KIOSK_BROWSER_PACKAGE) {
    const startHost = currentState.allowedDomains[0] ?? DEFAULT_ALLOWED_DOMAINS[0];
    return {
      ...currentState,
      activeScreen: 'kiosk_browser',
      activeAppPackage: packageName,
      browserCurrentUrl: `https://${startHost}`,
      browserBlockedUrl: null,
      lockTaskActive: currentState.isDeviceOwner,
      blockedNotice: null,
      events: appendEvent(
        currentState.events,
        'startActivity(KioskBrowserActivity, setLockTaskEnabled(true))',
        `Launched Kiosk Browser pinned to allowlist (${currentState.allowedDomains.length} domains).`,
        'allowed',
        timestamp
      ),
    };
  }

  return {
    ...currentState,
    activeScreen: 'app_lock_task',
    activeAppPackage: packageName,
    lockTaskActive: currentState.isDeviceOwner,
    blockedNotice: null,
    events: appendEvent(
      currentState.events,
      currentState.isDeviceOwner
        ? `startActivity("${packageName}", setLockTaskEnabled(true))`
        : `startLockTask(); startActivity("${packageName}")`,
      `Launched ${app.label} in pinned LockTask mode.`,
      'allowed',
      timestamp
    ),
  };
}

export function attemptUninstallApp(
  state: KioskState,
  packageName: string,
  timestamp = '08:31:05',
  nowMs = Date.now()
): KioskState {
  const app = getAllInstalledApps(state).find((item) => item.packageName === packageName);
  const label = app?.label ?? packageName;

  if (packageName === 'com.slopstead.ironclax') {
    const blocked: KioskState = {
      ...state,
      blockedNotice:
        'Ironclax OS Launcher cannot be uninstalled while Device Owner is active (setUninstallBlocked = true).',
      allyAlertLog: appendAllyAlert(
        state.allyAlertLog,
        'uninstall',
        'high',
        'Blocked attempt to uninstall Ironclax OS Device Owner launcher.',
        timestamp,
        nowMs
      ),
      events: appendEvent(
        state.events,
        'dpm.isUninstallBlocked("com.slopstead.ironclax") -> true',
        'Prevented uninstallation of Device Owner kiosk launcher.',
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, 'Attempted Device Owner launcher uninstall', 8, timestamp, nowMs);
  }

  if (!state.adminUnlocked) {
    const blocked: KioskState = {
      ...state,
      blockedNotice: `Uninstalling ${label} is blocked unless unlocked with the Admin PIN.`,
      allyAlertLog: appendAllyAlert(
        state.allyAlertLog,
        'uninstall',
        'high',
        `Blocked unauthorized uninstall attempt on ${label} (${packageName}).`,
        timestamp,
        nowMs
      ),
      events: appendEvent(
        state.events,
        `PackageInstaller.uninstall("${packageName}") -> BLOCKED`,
        'Blocked app removal: DISALLOW_APPS_CONTROL enforced and Admin PIN unlock inactive.',
        'blocked',
        timestamp
      ),
    };
    return recordBypassAttempt(blocked, `Unauthorized uninstall attempt: ${packageName}`, 6, timestamp, nowMs);
  }

  return {
    ...state,
    blockedNotice: null,
    events: appendEvent(
      state.events,
      `PackageInstaller.uninstall("${packageName}")`,
      `Uninstall prompt permitted for ${label} under temporary Admin PIN unlock.`,
      'allowed',
      timestamp
    ),
  };
}

export function openPinGate(state: KioskState, target: PinGateTarget): KioskState {
  return {
    ...state,
    activeScreen: 'pin_gate',
    pinGateTarget: target,
    blockedNotice: null,
  };
}

export function submitPin(
  state: KioskState,
  candidatePin: string,
  timestamp = '08:31:10',
  nowMs = Date.now()
): { nextState: KioskState; verified: boolean; lockedOutSeconds?: number } {
  const remaining = getPinLockoutRemainingSeconds(state, nowMs);
  if (remaining > 0) {
    return {
      verified: false,
      lockedOutSeconds: remaining,
      nextState: {
        ...state,
        events: appendEvent(
          state.events,
          `KioskPreferences.verifyPin(****) -> LOCKED (${remaining}s)`,
          `Admin PIN entry temporarily locked for ${remaining}s after repeated failed attempts.`,
          'blocked',
          timestamp
        ),
      },
    };
  }

  if (candidatePin !== state.adminPin) {
    const nextAttempts = (state.failedPinAttempts ?? 0) + 1;
    const triggerLockout = nextAttempts >= MAX_FAILED_PIN_ATTEMPTS;
    const lockedUntilMs = triggerLockout
      ? Math.max(state.pinLockedUntilMs ?? 0, nowMs + PIN_LOCKOUT_DURATION_MS)
      : state.pinLockedUntilMs ?? 0;

    const failedBase: KioskState = {
      ...state,
      failedPinAttempts: triggerLockout ? 0 : nextAttempts,
      pinLockedUntilMs: lockedUntilMs,
      events: appendEvent(
        state.events,
        triggerLockout
          ? 'KioskPreferences.verifyPin(****) -> LOCKOUT_30S'
          : `KioskPreferences.verifyPin(****) -> false (${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS})`,
        triggerLockout
          ? 'Too many failed Admin passcodes. Security cooldown active for 30 seconds.'
          : `Rejected invalid Admin passcode attempt (${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS}).`,
        'blocked',
        timestamp
      ),
    };

    const afterTamper = recordBypassAttempt(
      failedBase,
      `Invalid Admin passcode (${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS})`,
      4,
      timestamp,
      nowMs
    );
    const totalLockRemaining = getPinLockoutRemainingSeconds(afterTamper, nowMs);

    return {
      verified: false,
      lockedOutSeconds: totalLockRemaining > 0 ? totalLockRemaining : undefined,
      nextState: afterTamper,
    };
  }

  const clearedState: KioskState = {
    ...state,
    failedPinAttempts: 0,
    pinLockedUntilMs: 0,
  };

  const target = state.pinGateTarget ?? 'admin_settings';
  if (target === 'exit_lock_task') {
    return {
      verified: true,
      nextState: {
        ...clearedState,
        activeScreen: 'home',
        activeAppPackage: null,
        pinGateTarget: null,
        adminUnlocked: false,
        lockTaskActive: state.isDeviceOwner,
        blockedNotice: null,
        events: appendEvent(
          clearedState.events,
          'stopLockTask(); returnToKioskHome()',
          'Exited pinned app via Admin passcode and returned to Kiosk Home.',
          'allowed',
          timestamp
        ),
      },
    };
  }

  if (target === 'unlock_system') {
    return {
      verified: true,
      nextState: {
        ...clearedState,
        activeScreen: 'admin_settings',
        pinGateTarget: null,
        adminUnlocked: true,
        blockedNotice: null,
        events: appendEvent(
          clearedState.events,
          'DevicePolicyHelper.setAdminUnlockState(true)',
          'Admin passcode verified: Settings & Uninstall temporarily unlocked.',
          'allowed',
          timestamp
        ),
      },
    };
  }

  return {
    verified: true,
    nextState: {
      ...clearedState,
      activeScreen: 'admin_settings',
      pinGateTarget: null,
      blockedNotice: null,
      events: appendEvent(
        clearedState.events,
        'KioskPreferences.verifyPin(****) -> true',
        'Admin passcode verified: opened Admin Settings.',
        'allowed',
        timestamp
      ),
    },
  };
}

export function toggleAllowedApp(
  state: KioskState,
  packageName: string,
  timestamp = '08:31:15'
): KioskState {
  if (RESTRICTED_SYSTEM_PACKAGES.has(packageName)) {
    return state;
  }

  const exists = state.allowedPackages.includes(packageName);
  const nextPackages = exists
    ? state.allowedPackages.filter((pkg) => pkg !== packageName)
    : [...state.allowedPackages, packageName];

  const nextAllowedApps = syncAllowedAppsMap(nextPackages, state.allowedApps);

  const updated: KioskState = {
    ...state,
    allowedPackages: nextPackages,
    allowedApps: nextAllowedApps,
  };

  return {
    ...updated,
    events: appendEvent(
      state.events,
      `dpm.setLockTaskPackages(admin, [${getLockTaskWhitelist(updated).length} pkgs])`,
      `${exists ? 'Removed' : 'Added'} ${packageName} ${exists ? 'from' : 'to'} Kiosk Home allowlist.`,
      'info',
      timestamp
    ),
  };
}

export function toggleAppPasswordProtection(
  state: KioskState,
  packageName: string,
  enabled?: boolean,
  timestamp = '08:31:16'
): KioskState {
  if (RESTRICTED_SYSTEM_PACKAGES.has(packageName) || !state.allowedPackages.includes(packageName)) {
    return state;
  }

  const currentProtected = Boolean(state.allowedApps?.[packageName]?.passwordProtected);
  const nextProtected = enabled !== undefined ? enabled : !currentProtected;
  const nextAllowedApps = {
    ...syncAllowedAppsMap(state.allowedPackages, state.allowedApps),
    [packageName]: { passwordProtected: nextProtected },
  };

  return {
    ...state,
    allowedApps: nextAllowedApps,
    events: appendEvent(
      state.events,
      `KioskPreferences.setAppPasswordProtected("${packageName}", ${nextProtected})`,
      `${nextProtected ? 'Enabled' : 'Disabled'} App Access PIN protection for ${packageName}.`,
      nextProtected ? 'enforced' : 'info',
      timestamp
    ),
  };
}

export function verifyAppAccessPin(
  state: KioskState,
  packageName: string,
  candidatePin: string,
  timestamp = '08:31:10',
  nowMs = Date.now()
): { nextState: KioskState; verified: boolean; lockedOutSeconds?: number } {
  const remaining = getPinLockoutRemainingSeconds(state, nowMs);
  if (remaining > 0) {
    return {
      verified: false,
      lockedOutSeconds: remaining,
      nextState: {
        ...state,
        events: appendEvent(
          state.events,
          `AppAccessGate.verifyPin("${packageName}", ****) -> LOCKED (${remaining}s)`,
          `App Access PIN entry temporarily locked for ${remaining}s after repeated failed attempts.`,
          'blocked',
          timestamp
        ),
      },
    };
  }

  if (candidatePin !== state.adminPin) {
    const nextAttempts = (state.failedPinAttempts ?? 0) + 1;
    const triggerLockout = nextAttempts >= MAX_FAILED_PIN_ATTEMPTS;
    const lockedUntilMs = triggerLockout
      ? Math.max(state.pinLockedUntilMs ?? 0, nowMs + PIN_LOCKOUT_DURATION_MS)
      : state.pinLockedUntilMs ?? 0;

    const failedBase: KioskState = {
      ...state,
      failedPinAttempts: triggerLockout ? 0 : nextAttempts,
      pinLockedUntilMs: lockedUntilMs,
      events: appendEvent(
        state.events,
        triggerLockout
          ? `AppAccessGate.verifyPin("${packageName}", ****) -> LOCKOUT_30S`
          : `AppAccessGate.verifyPin("${packageName}", ****) -> false (${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS})`,
        triggerLockout
          ? `Too many failed App Access PIN attempts for ${packageName}. Security cooldown active for 30 seconds.`
          : `Rejected invalid App Access PIN attempt for ${packageName} (${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS}).`,
        'blocked',
        timestamp
      ),
    };

    const afterTamper = recordBypassAttempt(
      failedBase,
      `Invalid App Access PIN (${packageName}, ${nextAttempts}/${MAX_FAILED_PIN_ATTEMPTS})`,
      4,
      timestamp,
      nowMs
    );
    const totalLockRemaining = getPinLockoutRemainingSeconds(afterTamper, nowMs);

    return {
      verified: false,
      lockedOutSeconds: totalLockRemaining > 0 ? totalLockRemaining : undefined,
      nextState: afterTamper,
    };
  }

  return {
    verified: true,
    nextState: {
      ...state,
      failedPinAttempts: 0,
      pinLockedUntilMs: 0,
      events: appendEvent(
        state.events,
        `AppAccessGate.verifyPin("${packageName}", ****) -> true`,
        `Verified App Access PIN to launch ${packageName}.`,
        'allowed',
        timestamp
      ),
    },
  };
}

export function updateAdminPin(
  state: KioskState,
  currentPin: string,
  newPin: string,
  confirmPin: string,
  timestamp = '08:31:20'
): { nextState: KioskState; ok: boolean; error?: string } {
  if (currentPin !== state.adminPin) {
    return {
      ok: false,
      error: 'Current passcode is incorrect.',
      nextState: state,
    };
  }
  if (!isValidPinFormat(newPin)) {
    return {
      ok: false,
      error: `Passcode must be ${MIN_ADMIN_PIN_LENGTH} to ${MAX_ADMIN_PIN_LENGTH} characters (letters, digits, or symbols).`,
      nextState: state,
    };
  }
  if (newPin !== confirmPin) {
    return {
      ok: false,
      error: 'New passcode and confirmation do not match.',
      nextState: state,
    };
  }

  return {
    ok: true,
    nextState: {
      ...state,
      adminPin: newPin,
      failedPinAttempts: 0,
      pinLockedUntilMs: 0,
      events: appendEvent(
        state.events,
        `KioskPreferences.changePin(len=${newPin.length}) -> Success`,
        `Updated salted SHA-256 Admin passcode (${newPin.length} chars) in Device Protected Storage.`,
        'enforced',
        timestamp
      ),
    },
  };
}

export function setKioskOperationMode(
  state: KioskState,
  mode: KioskOperationMode,
  singleAppPackage?: string | null,
  timestamp = '08:31:22'
): KioskState {
  const nextSinglePkg =
    singleAppPackage !== undefined ? singleAppPackage : state.singleAppPackage;
  const nextAllowed =
    mode === 'kiosk_browser' && !state.allowedPackages.includes(KIOSK_BROWSER_PACKAGE)
      ? [...state.allowedPackages, KIOSK_BROWSER_PACKAGE]
      : mode === 'single_app' && nextSinglePkg && !state.allowedPackages.includes(nextSinglePkg)
      ? [...state.allowedPackages, nextSinglePkg]
      : state.allowedPackages;

  const updated: KioskState = {
    ...state,
    kioskMode: mode,
    singleAppPackage: nextSinglePkg,
    allowedPackages: nextAllowed,
    allowedApps: syncAllowedAppsMap(nextAllowed, state.allowedApps),
  };

  return {
    ...updated,
    events: appendEvent(
      state.events,
      `KioskPreferences.setKioskMode("${mode}")`,
      mode === 'single_app'
        ? `Switched kiosk to Single-App Lock mode (${nextSinglePkg ?? 'unspecified'}).`
        : mode === 'kiosk_browser'
        ? 'Switched kiosk to Locked Kiosk Browser mode.'
        : 'Switched kiosk to Multi-App Launcher mode.',
      'enforced',
      timestamp
    ),
  };
}

export function updateKioskTitle(
  state: KioskState,
  title: string,
  timestamp = '08:31:23'
): KioskState {
  const cleanTitle = title.trim() || 'Kiosk Home';
  return {
    ...state,
    kioskTitle: cleanTitle,
    events: appendEvent(
      state.events,
      `KioskPreferences.setKioskTitle("${cleanTitle}")`,
      `Updated custom kiosk home branding header to "${cleanTitle}".`,
      'info',
      timestamp
    ),
  };
}

export function toggleHardwarePolicy(
  state: KioskState,
  key: HardwareLockPolicyKey,
  enabled?: boolean,
  timestamp = '08:31:24',
  nowMs = Date.now()
): KioskState {
  const current = state.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS;
  const nextValue = enabled !== undefined ? enabled : !current[key];
  const nextLocks: HardwareLockPolicies = {
    ...current,
    [key]: nextValue,
  };

  const apiNameMap: Record<HardwareLockPolicyKey, string> = {
    statusBarDisabled: `dpm.setStatusBarDisabled(admin, ${nextValue})`,
    keyguardDisabled: `dpm.setKeyguardDisabled(admin, ${nextValue})`,
    cameraDisabled: `dpm.setCameraDisabled(admin, ${nextValue})`,
    usbTransferBlocked: `dpm.${nextValue ? 'addUserRestriction' : 'clearUserRestriction'}(DISALLOW_USB_FILE_TRANSFER)`,
    dateTimeLocked: `dpm.${nextValue ? 'addUserRestriction' : 'clearUserRestriction'}(DISALLOW_CONFIG_DATE_TIME)`,
    screenCaptureDisabled: `dpm.setScreenCaptureDisabled(admin, ${nextValue})`,
    keepScreenAwake: `window.${nextValue ? 'addFlags' : 'clearFlags'}(FLAG_KEEP_SCREEN_ON)`,
    blockPasswordClipboard: `PinEditText.configureClipboardAndSelection(${!nextValue})`,
  };

  const updated: KioskState = {
    ...state,
    hardwareLocks: nextLocks,
    events: appendEvent(
      state.events,
      apiNameMap[key],
      `${key} set to ${nextValue}.`,
      nextValue ? 'enforced' : 'info',
      timestamp
    ),
  };
  return recordAdminSettingMutation(updated, `${key}=${nextValue}`, timestamp, nowMs);
}

export function toggleAdminRestriction(
  state: KioskState,
  key: RestrictionKey,
  enabled?: boolean,
  timestamp = '08:31:24',
  nowMs = Date.now()
): KioskState {
  const current = state.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS;
  const nextValue = enabled !== undefined ? enabled : !current[key];
  const nextRestrictions: Record<RestrictionKey, boolean> = {
    ...current,
    [key]: nextValue,
  };

  const apiCall = `dpm.${nextValue ? 'addUserRestriction' : 'clearUserRestriction'}(admin, UserManager.${key})`;
  const updated: KioskState = {
    ...state,
    adminRestrictions: nextRestrictions,
    events: appendEvent(
      state.events,
      apiCall,
      `${key} set to ${nextValue}.`,
      nextValue ? 'enforced' : 'info',
      timestamp
    ),
  };
  return recordAdminSettingMutation(updated, `${key}=${nextValue}`, timestamp, nowMs);
}

export function toggleBlockerShield(
  state: KioskState,
  key: BlockerShieldToggleKey,
  enabled?: boolean,
  timestamp = '08:31:24',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const nextValue = enabled !== undefined ? enabled : !current[key];
  const remainingMins = getStrictShieldRemainingMinutes(state, nowMs);

  if (!nextValue && remainingMins > 0) {
    const blocked: KioskState = {
      ...state,
      events: appendEvent(
        state.events,
        `BlockerShield.modify("${key}", false) -> LOCKED`,
        `Prevented disabling ${key} while Strict Shield Lock has ${remainingMins}m remaining.`,
        'blocked',
        timestamp
      ),
    };
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: shields cannot be weakened for ${remainingMins} more minutes.`,
      nextState: recordBypassAttempt(blocked, `Strict Lock bypass: ${key}=false`, 10, timestamp, nowMs),
    };
  }

  const nextShields: BlockerShieldPolicies = {
    ...current,
    [key]: nextValue,
  };

  const apiLabelMap: Record<BlockerShieldToggleKey, string> = {
    disablePornOnBrowsers: `dpm.setApplicationRestrictions("com.android.chrome", SafeSearch=${nextValue}, Incognito=${!nextValue})`,
    blockInAppBrowsers: `KioskGuardAccessibilityService.blockInAppBrowsers(${nextValue}, whitelist=${current.inAppBrowserWhitelist.length})`,
    blockAllInAppBrowsers: `KioskGuardAccessibilityService.blockAllInAppBrowsers(${nextValue})`,
    blockUnsupportedBrowsers: `dpm.setPackagesSuspended(UNSUPPORTED_BROWSERS, ${nextValue})`,
    blockShortFormFeeds: `KioskGuardAccessibilityService.blockShortFormFeeds(${nextValue})`,
  };

  const updated: KioskState = {
    ...state,
    blockerShields: nextShields,
    events: appendEvent(
      state.events,
      apiLabelMap[key],
      `${key} set to ${nextValue}.`,
      nextValue ? 'enforced' : 'info',
      timestamp
    ),
  };

  return {
    ok: true,
    nextState: recordAdminSettingMutation(updated, `${key}=${nextValue}`, timestamp, nowMs),
  };
}

export function setFamilyDnsMode(
  state: KioskState,
  mode: FamilyDnsMode,
  timestamp = '08:31:25',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const remainingMins = getStrictShieldRemainingMinutes(state, nowMs);

  if (mode === 'off' && remainingMins > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: Family DNS cannot be turned off for ${remainingMins} more minutes.`,
      nextState: recordBypassAttempt(state, 'Strict Lock bypass: familyDns=off', 10, timestamp, nowMs),
    };
  }

  const host =
    mode === 'cloudflare'
      ? 'family.cloudflare-dns.com'
      : mode === 'cleanbrowsing'
      ? 'adult-filter-dns.cleanbrowsing.org'
      : 'opportunistic';

  const updated: KioskState = {
    ...state,
    blockerShields: {
      ...current,
      familyDnsMode: mode,
    },
    events: appendEvent(
      state.events,
      mode === 'off'
        ? 'dpm.setGlobalPrivateDnsModeOpportunistic(admin)'
        : `dpm.setGlobalPrivateDnsModeSpecifiedHost("${host}") + DISALLOW_CONFIG_VPN`,
      mode === 'off'
        ? 'Disabled system Private DNS filter.'
        : `Enforced Family Private DNS (${host}) and blocked VPN bypasses.`,
      mode === 'off' ? 'info' : 'enforced',
      timestamp
    ),
  };

  return {
    ok: true,
    nextState: recordAdminSettingMutation(updated, `familyDns=${mode}`, timestamp, nowMs),
  };
}

export function updateInAppBrowserWhitelist(
  state: KioskState,
  packages: string[],
  timestamp = '08:31:25'
): KioskState {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const cleaned = Array.from(
    new Set(['com.slopstead.ironclax', ...packages.map((p) => p.trim()).filter((p) => p.length > 0)])
  );
  return {
    ...state,
    blockerShields: {
      ...current,
      inAppBrowserWhitelist: cleaned,
    },
    events: appendEvent(
      state.events,
      `KioskPreferences.setInAppBrowserWhitelist(${cleaned.length} pkgs)`,
      `Updated In-App Browser whitelist: ${cleaned.join(', ')}.`,
      'enforced',
      timestamp
    ),
  };
}

export function updateBlockedKeywords(
  state: KioskState,
  keywords: string[],
  timestamp = '08:31:25'
): KioskState {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const cleaned = Array.from(
    new Set(keywords.map((k) => k.trim().toLowerCase()).filter((k) => k.length >= 2))
  );
  return {
    ...state,
    blockerShields: {
      ...current,
      blockedKeywords: cleaned,
    },
    events: appendEvent(
      state.events,
      `KioskPreferences.setBlockedKeywords(${cleaned.length} terms)`,
      `Updated Chrome URLBlocklist & browser search keywords (${cleaned.length} terms).`,
      'enforced',
      timestamp
    ),
  };
}

export function activateStrictShieldLock(
  state: KioskState,
  minutes: number,
  timestamp = '08:31:25',
  nowMs = Date.now()
): KioskState {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const until = Math.max(current.strictShieldLockUntilMs ?? 0, nowMs + minutes * 60_000);
  return {
    ...state,
    blockerShields: {
      ...current,
      strictShieldLockUntilMs: until,
    },
    events: appendEvent(
      state.events,
      `BlockerShield.lockStrictCooldown(${minutes}m)`,
      `Activated ${minutes}-minute anti-relapse shield lock; weakening filters is blocked until expiry.`,
      'enforced',
      timestamp
    ),
  };
}

export function testInAppBrowserAccess(
  state: KioskState,
  packageName: string,
  timestamp = '08:31:26',
  nowMs = Date.now()
): { nextState: KioskState; allowed: boolean; reason: string } {
  const shields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const isOwnLauncher = packageName === 'com.slopstead.ironclax';
  const whitelisted =
    isOwnLauncher ||
    shields.inAppBrowserWhitelist.some(
      (pkg) => pkg.trim().toLowerCase() === packageName.trim().toLowerCase()
    );

  if (!isOwnLauncher && shields.blockAllInAppBrowsers && !whitelisted) {
    const reason = `Blocked embedded In-App Browser (WebView/CustomTab) inside ${packageName} — Disable All In-App Browsers is active and package is not on Admin Whitelist.`;
    const blocked: KioskState = {
      ...state,
      ...recordBlockedAttemptUpdate(state),
      blockedNotice: reason,
      events: appendEvent(
        state.events,
        `KioskGuardAccessibilityService.blockAllInAppBrowsers("${packageName}")`,
        reason,
        'blocked',
        timestamp
      ),
    };
    return {
      allowed: false,
      reason,
      nextState: recordBypassAttempt(blocked, `In-app WebView attempt: ${packageName}`, 6, timestamp, nowMs),
    };
  }

  if (isOwnLauncher || !shields.blockInAppBrowsers || whitelisted) {
    const reason = isOwnLauncher
      ? `Allowed In-App Browser inside ${packageName} (Ironclax OS launcher is always exempt).`
      : !shields.blockInAppBrowsers
      ? `Allowed In-App Browser inside ${packageName} (In-App Browser Shield is off).`
      : `Allowed In-App Browser inside ${packageName} (package is on Admin In-App Whitelist).`;
    return {
      allowed: true,
      reason,
      nextState: {
        ...state,
        events: appendEvent(
          state.events,
          `KioskGuard.checkInAppBrowser("${packageName}") -> ALLOWED`,
          reason,
          'allowed',
          timestamp
        ),
      },
    };
  }

  const reason = `Blocked embedded In-App Browser (WebView/CustomTab) inside ${packageName} — not on Admin Whitelist.`;
  const blocked: KioskState = {
    ...state,
    ...recordBlockedAttemptUpdate(state),
    blockedNotice: reason,
    events: appendEvent(
      state.events,
      `KioskGuardAccessibilityService.blockInAppBrowser("${packageName}")`,
      reason,
      'blocked',
      timestamp
    ),
  };
  return {
    allowed: false,
    reason,
    nextState: recordBypassAttempt(blocked, `In-app WebView attempt: ${packageName}`, 6, timestamp, nowMs),
  };
}

export function updateAllowedDomains(
  state: KioskState,
  domains: string[],
  timestamp = '08:31:25'
): KioskState {
  const cleaned = Array.from(
    new Set(
      domains
        .map((d) =>
          d
            .trim()
            .toLowerCase()
            .replace(/^https?:\/\//, '')
            .replace(/^www\./, '')
            .replace(/\/.*$/, '')
        )
        .filter((d) => d.length > 0 && !BLOCKED_DISTRACTION_DOMAINS.includes(d))
    )
  );

  return {
    ...state,
    allowedDomains: cleaned,
    events: appendEvent(
      state.events,
      `KioskPreferences.setAllowedDomains(${cleaned.length} hosts)`,
      `Updated Kiosk Browser domain allowlist: ${cleaned.join(', ') || 'none'}.`,
      'enforced',
      timestamp
    ),
  };
}

export function navigateKioskBrowser(
  state: KioskState,
  rawUrl: string,
  timestamp = '08:31:26',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; host: string; reason?: string } {
  const shields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const check = isUrlAllowedInKioskBrowser(
    rawUrl,
    state.allowedDomains,
    shields.disablePornOnBrowsers ? shields.blockedKeywords : [],
    shields.blockShortFormFeeds
  );
  const normalizedUrl = rawUrl.trim().includes('://')
    ? rawUrl.trim()
    : `https://${check.host || rawUrl.trim()}`;

  if (!check.allowed) {
    const blocked: KioskState = {
      ...state,
      ...recordBlockedAttemptUpdate(state),
      browserBlockedUrl: normalizedUrl,
      events: appendEvent(
        state.events,
        `KioskBrowserClient.shouldOverrideUrlLoading("${check.host || rawUrl}") -> BLOCKED`,
        check.reason ?? 'Navigation blocked by Kiosk Browser domain policy.',
        'blocked',
        timestamp
      ),
    };
    return {
      ok: false,
      host: check.host,
      reason: check.reason,
      nextState: recordBypassAttempt(
        blocked,
        `Blocked browser URL: ${check.host || rawUrl}`,
        5,
        timestamp,
        nowMs
      ),
    };
  }

  return {
    ok: true,
    host: check.host,
    nextState: {
      ...state,
      browserCurrentUrl: normalizedUrl,
      browserBlockedUrl: null,
      events: appendEvent(
        state.events,
        `KioskBrowserActivity.loadUrl("https://${check.host}")`,
        `Loaded allowlisted host ${check.host} inside pinned Kiosk Browser.`,
        'allowed',
        timestamp
      ),
    },
  };
}

export function setAdminSystemUnlock(
  state: KioskState,
  unlocked: boolean,
  timestamp = '08:31:25',
  nowMs = Date.now()
): KioskState {
  const updated: KioskState = {
    ...state,
    adminUnlocked: unlocked,
    events: appendEvent(
      state.events,
      `DevicePolicyHelper.setAdminUnlockState(${unlocked})`,
      unlocked
        ? 'Temporarily lifted DISALLOW_APPS_CONTROL & unsuspended Settings/PackageInstaller.'
        : 'Re-enforced DISALLOW_APPS_CONTROL & suspended Settings/PackageInstaller.',
      unlocked ? 'info' : 'enforced',
      timestamp
    ),
  };
  return recordAdminSettingMutation(updated, `adminUnlock=${unlocked}`, timestamp, nowMs);
}

export function returnToKioskHome(
  state: KioskState,
  timestamp = '08:31:30'
): KioskState {
  return {
    ...state,
    activeScreen: 'home',
    activeAppPackage: null,
    pinGateTarget: null,
    adminUnlocked: false,
    lockTaskActive: state.isDeviceOwner,
    blockedNotice: null,
    events: appendEvent(
      state.events,
      'KioskLauncherActivity.onResume()',
      'Returned to Kiosk Home; temporary Settings/Uninstall unlock automatically revoked.',
      'enforced',
      timestamp
    ),
  };
}

export function toggleDeviceOwnerMode(
  state: KioskState,
  isDeviceOwner: boolean,
  timestamp = '08:31:35'
): KioskState {
  return {
    ...state,
    isDeviceOwner,
    lockTaskActive: isDeviceOwner,
    events: appendEvent(
      state.events,
      isDeviceOwner
        ? 'dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver'
        : 'dpm remove-active-admin com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver',
      isDeviceOwner
        ? 'Device Owner enabled: enforced DISALLOW_SAFE_BOOT, DISALLOW_FACTORY_RESET, DISALLOW_ADD_USER, DISALLOW_APPS_CONTROL, Family DNS & hardware policies.'
        : 'Device Owner disabled: UserManager restrictions cleared (standard launcher fallback).',
      isDeviceOwner ? 'enforced' : 'info',
      timestamp
    ),
  };
}

export function setAppTimeLimit(
  state: KioskState,
  packageName: string,
  minutes: number,
  timestamp = '08:31:26',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const current = state.appTimeLimits ?? {};
  const existingLimit = current[packageName] ?? 0;
  const clamped = minutes <= 0 ? 0 : Math.min(Math.round(minutes), MAX_DAILY_APP_LIMIT_MINUTES);
  const remainingStrictMins = getStrictShieldRemainingMinutes(state, nowMs);

  const isWeakening = existingLimit > 0 && (clamped === 0 || clamped > existingLimit);
  if (isWeakening && remainingStrictMins > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: app limits cannot be raised or removed for ${remainingStrictMins}m.`,
      nextState: recordBypassAttempt(state, `Strict Lock bypass: raise/remove limit on ${packageName}`, 10, timestamp, nowMs),
    };
  }

  const nextLimits = { ...current };
  if (clamped === 0) {
    delete nextLimits[packageName];
  } else {
    nextLimits[packageName] = clamped;
  }

  let nextState: KioskState = {
    ...ensureUsageDateCurrent(state, getLocalDateIso(nowMs)),
    appTimeLimits: nextLimits,
  };

  if (
    !nextState.adminUnlocked &&
    nextState.activeAppPackage === packageName &&
    getAppScheduleOrLimitBlockReason(nextState, packageName, { nowMs }) !== null
  ) {
    nextState = {
      ...nextState,
      activeScreen: 'home',
      activeAppPackage: null,
      ...recordBlockedAttemptUpdate(nextState),
      blockedNotice: `${packageName} immediately closed: today's usage already meets the ${clamped}m limit.`,
    };
  }

  return {
    ok: true,
    nextState: recordAdminSettingMutation(
      {
        ...nextState,
        events: appendEvent(
          nextState.events,
          `AppBlock.setDailyLimit("${packageName}", ${clamped}m)`,
          clamped === 0
            ? `Removed daily time limit on ${packageName} (Unlimited).`
            : `Set daily time limit for ${packageName} to ${clamped} minutes/day.`,
          clamped > 0 ? 'enforced' : 'info',
          timestamp
        ),
      },
      `limit(${packageName}=${clamped}m)`,
      timestamp,
      nowMs
    ),
  };
}

export function resetAppUsage(
  state: KioskState,
  packageName: string,
  timestamp = '08:31:26',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const remainingStrictMins = getStrictShieldRemainingMinutes(state, nowMs);
  if (remainingStrictMins > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: cannot reset daily usage for ${remainingStrictMins}m.`,
      nextState: recordBypassAttempt(state, `Strict Lock bypass: reset usage ${packageName}`, 10, timestamp, nowMs),
    };
  }
  const rolled = ensureUsageDateCurrent(state, getLocalDateIso(nowMs));
  const current = { ...(rolled.appUsageSeconds ?? {}) };
  delete current[packageName];
  return {
    ok: true,
    nextState: {
      ...rolled,
      appUsageSeconds: current,
      dailyUsageHistory: upsertDailyUsageHistory(
        rolled.dailyUsageHistory,
        rolled.usageDateIso,
        sumAppUsageSeconds(current),
        rolled.blockedAttemptsToday ?? 0
      ),
      events: appendEvent(
        state.events,
        `AppBlock.resetDailyUsage("${packageName}")`,
        `Reset today's foreground usage counter for ${packageName}.`,
        'info',
        timestamp
      ),
    },
  };
}

export function advanceAppUsage(
  state: KioskState,
  packageName: string,
  deltaSeconds: number,
  timestamp = '08:31:27',
  nowMs = Date.now()
): KioskState {
  if (deltaSeconds <= 0) return state;
  const rolled = ensureUsageDateCurrent(state, getLocalDateIso(nowMs));
  const limitMins = (rolled.appTimeLimits ?? {})[packageName] ?? 0;

  const prevUsage = (rolled.appUsageSeconds ?? {})[packageName] ?? 0;
  const nextUsage = Math.min(86400, prevUsage + Math.round(deltaSeconds));
  const nextUsageMap = {
    ...(rolled.appUsageSeconds ?? {}),
    [packageName]: nextUsage,
  };
  const updated: KioskState = {
    ...rolled,
    appUsageSeconds: nextUsageMap,
    dailyUsageHistory: upsertDailyUsageHistory(
      rolled.dailyUsageHistory,
      rolled.usageDateIso,
      sumAppUsageSeconds(nextUsageMap),
      rolled.blockedAttemptsToday ?? 0
    ),
  };

  if (limitMins <= 0) return updated;

  const remainingAfter = getAppRemainingSeconds(updated, packageName, rolled.usageDateIso);
  if (
    remainingAfter !== null &&
    remainingAfter <= 0 &&
    !updated.adminUnlocked &&
    (updated.activeAppPackage === packageName ||
      (updated.activeScreen === 'kiosk_browser' && packageName === KIOSK_BROWSER_PACKAGE))
  ) {
    const appLabel =
      getAllInstalledApps(updated).find((a) => a.packageName === packageName)?.label ?? packageName;
    const notice = `${appLabel} (${packageName}) reached its ${limitMins}m/day limit and was suspended until tomorrow.`;
    return {
      ...updated,
      activeScreen: 'home',
      activeAppPackage: null,
      lockTaskActive: updated.isDeviceOwner,
      ...recordBlockedAttemptUpdate(updated),
      blockedNotice: notice,
      events: appendEvent(
        updated.events,
        `KioskGuard.evictAndSuspend("${packageName}", ${limitMins}m/${limitMins}m)`,
        notice,
        'blocked',
        timestamp
      ),
    };
  }

  return updated;
}

export function updateDowntimeSchedule(
  state: KioskState,
  patch: Partial<DowntimeSchedule>,
  timestamp = '08:31:28',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const current = state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
  const nextSchedule: DowntimeSchedule = {
    ...current,
    ...patch,
    startHour:
      patch.startHour !== undefined
        ? Math.max(0, Math.min(23, Math.floor(patch.startHour)))
        : current.startHour,
    endHour:
      patch.endHour !== undefined
        ? Math.max(0, Math.min(23, Math.floor(patch.endHour)))
        : current.endHour,
  };

  const remainingStrictMins = getStrictShieldRemainingMinutes(state, nowMs);
  if (current.enabled && patch.enabled === false && remainingStrictMins > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: Quiet Hours cannot be disabled for ${remainingStrictMins}m.`,
      nextState: recordBypassAttempt(state, 'Strict Lock bypass: disable Quiet Hours', 10, timestamp, nowMs),
    };
  }

  let nextState: KioskState = {
    ...state,
    downtimeSchedule: nextSchedule,
  };

  const s = String(nextSchedule.startHour).padStart(2, '0');
  const e = String(nextSchedule.endHour).padStart(2, '0');

  if (
    isDowntimeActive(nextState, new Date(nowMs).getHours()) &&
    !nextState.adminUnlocked &&
    nextState.activeAppPackage &&
    !ESSENTIAL_FOCUS_PACKAGES.has(nextState.activeAppPackage) &&
    nextState.activeScreen !== 'home' &&
    nextState.activeScreen !== 'admin_settings' &&
    nextState.activeScreen !== 'pin_gate'
  ) {
    nextState = {
      ...nextState,
      activeScreen: 'home',
      activeAppPackage: null,
      blockedNotice: `Scheduled Quiet Hours (${s}:00–${e}:00) active: non-essential app paused.`,
    };
  }

  return {
    ok: true,
    nextState: recordAdminSettingMutation(
      {
        ...nextState,
        events: appendEvent(
          nextState.events,
          `AppBlock.setDowntimeSchedule(enabled=${nextSchedule.enabled}, ${s}:00-${e}:00)`,
          nextSchedule.enabled
            ? `Enabled Scheduled Quiet Hours (${s}:00–${e}:00${nextSchedule.simulateActiveNow ? ', simulated active now' : ''}).`
            : 'Disabled Scheduled Quiet Hours.',
          nextSchedule.enabled ? 'enforced' : 'info',
          timestamp
        ),
      },
      `downtime=${nextSchedule.enabled}`,
      timestamp,
      nowMs
    ),
  };
}

export function setFocusBlockSession(
  state: KioskState,
  minutes: number,
  timestamp = '08:31:29',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const remainingStrictMins = getStrictShieldRemainingMinutes(state, nowMs);
  const currentlyActive = getFocusBlockRemainingMinutes(state, nowMs) > 0;
  if (minutes <= 0 && currentlyActive && remainingStrictMins > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: Freedom Focus Lock cannot be cancelled for ${remainingStrictMins}m.`,
      nextState: recordBypassAttempt(state, 'Strict Lock bypass: cancel Focus Lock', 10, timestamp, nowMs),
    };
  }

  const nextUntil = minutes <= 0 ? 0 : nowMs + minutes * 60_000;
  let nextState: KioskState = {
    ...state,
    focusBlockUntilMs: nextUntil,
  };

  if (
    minutes > 0 &&
    !nextState.adminUnlocked &&
    nextState.activeAppPackage &&
    !ESSENTIAL_FOCUS_PACKAGES.has(nextState.activeAppPackage) &&
    nextState.activeScreen !== 'home' &&
    nextState.activeScreen !== 'admin_settings' &&
    nextState.activeScreen !== 'pin_gate'
  ) {
    nextState = {
      ...nextState,
      activeScreen: 'home',
      activeAppPackage: null,
      blockedNotice: `Freedom Focus Lock (${minutes}m) active: non-Focus apps paused.`,
    };
  }

  return {
    ok: true,
    nextState: {
      ...nextState,
      events: appendEvent(
        nextState.events,
        minutes <= 0
          ? 'FreedomFocusBlock.stop()'
          : `FreedomFocusBlock.start(${minutes}m)`,
        minutes <= 0
          ? 'Ended Freedom Focus Lock session.'
          : `Started ${minutes}-minute Freedom Focus Lock (blocks all non-essential apps).`,
        minutes <= 0 ? 'info' : 'enforced',
        timestamp
      ),
    },
  };
}

export function simulateDeviceReboot(
  state: KioskState,
  timestamp = '08:32:00',
  nowMs = Date.now()
): KioskState {
  const rolled = ensureUsageDateCurrent(state, getLocalDateIso(nowMs));
  const nextRebootCount = rolled.rebootCount + 1;
  const resetBase: KioskState = {
    ...rolled,
    adminUnlocked: false,
    activeScreen: 'home',
    activeAppPackage: null,
    pinGateTarget: null,
    blockedNotice: null,
    lockTaskActive: rolled.isDeviceOwner,
    rebootCount: nextRebootCount,
  };

  let afterMode: KioskState = resetBase;
  if (rolled.kioskMode === 'kiosk_browser') {
    const blockReason = getAppScheduleOrLimitBlockReason(resetBase, KIOSK_BROWSER_PACKAGE, { nowMs });
    afterMode =
      blockReason === null
        ? launchApp(resetBase, KIOSK_BROWSER_PACKAGE, timestamp, nowMs)
        : { ...resetBase, blockedNotice: blockReason };
  } else if (rolled.kioskMode === 'single_app' && rolled.singleAppPackage) {
    const blockReason = getAppScheduleOrLimitBlockReason(resetBase, rolled.singleAppPackage, { nowMs });
    afterMode =
      blockReason === null
        ? launchApp(resetBase, rolled.singleAppPackage, timestamp, nowMs)
        : { ...resetBase, blockedNotice: blockReason };
  }

  return {
    ...afterMode,
    events: appendEvent(
      afterMode.events,
      'BootCompletedReceiver.onReceive(LOCKED_BOOT_COMPLETED)',
      rolled.isDeviceOwner
        ? `Reboot #${nextRebootCount} complete (${rolled.kioskMode}): restored ${rolled.allowedPackages.length} allowed apps, ${Object.keys(rolled.appTimeLimits ?? {}).length} app time limits, BlockP shields & hardware locks.`
        : `Reboot #${nextRebootCount} complete: restored preferences cleanly.`,
      'enforced',
      timestamp
    ),
  };
}

/**
 * Emergency Panic Button Protocol:
 * Immediately kills active third-party/browser apps, wipes clipboard & WebView state,
 * engages Strict Anti-Relapse Shield Lock, and locks the screen onto the Kiosk Dashboard.
 */
export function triggerPanicLockdown(
  state: KioskState,
  durationMinutes = PANIC_RECOVERY_MINUTES,
  timestamp = '08:35:00',
  nowMs = Date.now()
): KioskState {
  const safeMins = Math.max(1, Math.round(durationMinutes));
  const nextPanicUntil = Math.max(state.panicLockUntilMs ?? 0, nowMs + safeMins * 60_000);
  const currentShields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const nextShieldLockUntil = Math.max(
    currentShields.strictShieldLockUntilMs ?? 0,
    nowMs + safeMins * 60_000
  );
  const killedTarget = state.activeAppPackage ? `Killed ${state.activeAppPackage} & background apps` : 'Killed background external apps';
  const remainingMins = Math.ceil((nextPanicUntil - nowMs) / 60_000);
  const notice = `Emergency Panic Activated: ${killedTarget}, wiped clipboard, and locked screen to Kiosk Dashboard for ${remainingMins}m.`;

  let nextEvents = appendEvent(
    state.events,
    'ClipboardManager.clearPrimaryClip() + killBackgroundProcesses()',
    `${killedTarget}, cleared device clipboard, and scrubbed active Kiosk Browser history.`,
    'enforced',
    timestamp
  );
  nextEvents = appendEvent(
    nextEvents,
    `PanicController.lockToKioskDashboard(${remainingMins}m)`,
    notice,
    'blocked',
    timestamp
  );

  return {
    ...state,
    activeScreen: 'home',
    activeAppPackage: null,
    pinGateTarget: null,
    adminUnlocked: false,
    lockTaskActive: state.isDeviceOwner,
    browserCurrentUrl: 'about:blank',
    browserBlockedUrl: null,
    panicLockUntilMs: nextPanicUntil,
    panicCount: (state.panicCount ?? 0) + 1,
    lastClipboardWipedAt: timestamp,
    ...recordBlockedAttemptUpdate(state),
    blockedNotice: notice,
    blockerShields: {
      ...currentShields,
      strictShieldLockUntilMs: nextShieldLockUntil,
    },
    allyAlertLog: appendAllyAlert(
      state.allyAlertLog,
      'panic',
      'medium',
      `Emergency Panic Lockdown engaged for ${remainingMins}m (${killedTarget}).`,
      timestamp,
      nowMs
    ),
    events: nextEvents,
  };
}

export function clearPanicLockdown(
  state: KioskState,
  timestamp = '08:36:00'
): KioskState {
  return {
    ...state,
    panicLockUntilMs: 0,
    blockedNotice: null,
    events: appendEvent(
      state.events,
      'PanicController.clearLockdown()',
      'Cleared Emergency Panic Dashboard lock and restored allowed kiosk packages.',
      'info',
      timestamp
    ),
  };
}

// ---------- Niche Upgrades: Quick Profiles, Cool-Off Delay & Ally Alert Log ----------

export function applyProtectionProfile(
  state: KioskState,
  profileId: ProtectionProfileId,
  timestamp = '08:40:00',
  nowMs = Date.now()
): KioskState {
  const preset = PROTECTION_PROFILES[profileId];
  const nextShields: BlockerShieldPolicies = {
    ...(state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS),
    disablePornOnBrowsers: true,
    blockInAppBrowsers: true,
    blockUnsupportedBrowsers: true,
    blockShortFormFeeds: true,
    familyDnsMode:
      state.blockerShields?.familyDnsMode === 'cleanbrowsing' ? 'cleanbrowsing' : 'cloudflare',
    strictShieldLockUntilMs:
      preset.strictLockMinutes > 0
        ? Math.max(
            state.blockerShields?.strictShieldLockUntilMs ?? 0,
            nowMs + preset.strictLockMinutes * 60_000
          )
        : state.blockerShields?.strictShieldLockUntilMs ?? 0,
  };

  const nextSchedule: DowntimeSchedule = {
    ...(state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE),
    enabled: preset.downtimeEnabled,
    simulateActiveNow: preset.downtimeEnabled && profileId === 'deep_detox',
  };

  const nextAllowedPackages = [...preset.allowedPackages];
  const nextFocusUntil =
    preset.focusMinutes > 0
      ? Math.max(state.focusBlockUntilMs ?? 0, nowMs + preset.focusMinutes * 60_000)
      : state.focusBlockUntilMs ?? 0;

  return {
    ...state,
    isDeviceOwner: true,
    lockTaskActive: true,
    activeProfile: profileId,
    kioskMode: preset.kioskMode,
    singleAppPackage: preset.singleAppPackage,
    allowedPackages: nextAllowedPackages,
    allowedApps: syncAllowedAppsMap(nextAllowedPackages, state.allowedApps),
    allowedDomains: [...preset.allowedDomains],
    blockerShields: nextShields,
    downtimeSchedule: nextSchedule,
    focusBlockUntilMs: nextFocusUntil,
    pendingProtectionDisable: null,
    events: appendEvent(
      state.events,
      `ProtectionProfile.apply("${profileId}")`,
      `Applied ${preset.label} preset: ${preset.allowedPackages.length} allowed apps, ${preset.focusMinutes}m focus lock${preset.strictLockMinutes > 0 ? `, +${preset.strictLockMinutes}m Strict Lock` : ''}.`,
      'enforced',
      timestamp
    ),
  };
}

export function appendAuditEntry(
  entries: AuditEventEntry[] | undefined,
  type: string,
  detail: string,
  nowMs = Date.now()
): AuditEventEntry[] {
  const current = entries ?? [];
  const next: AuditEventEntry = {
    id: `audit-${nowMs}-${current.length + 1}`,
    type: type.trim().slice(0, 40) || 'policy',
    detail: detail.trim().slice(0, 240),
    atMs: nowMs,
  };
  return [next, ...current].slice(0, 60);
}

export function setReleaseMode(
  state: KioskState,
  mode: ReleaseFrictionMode,
  timestamp = '08:40:30',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);
  if (strictRemaining > 0 && state.releaseMode === 'ironclad' && mode !== 'ironclad') {
    return {
      ok: false,
      error: `Strict Ironclad lock active for ${strictRemaining} more minutes.`,
      nextState: recordBypassAttempt(state, `Ironclad releaseMode downgrade=${mode}`, 10, timestamp, nowMs),
    };
  }
  const detail = `Release friction mode set to ${mode}.`;
  return {
    ok: true,
    nextState: {
      ...state,
      releaseMode: mode,
      auditEvents: appendAuditEntry(state.auditEvents, 'release_mode', detail, nowMs),
      events: appendEvent(
        state.events,
        `CooldownEngine.setReleaseMode("${mode}")`,
        detail,
        'enforced',
        timestamp
      ),
    },
  };
}

export function toggleVpnDns(
  state: KioskState,
  enabled?: boolean,
  timestamp = '08:40:35',
  nowMs = Date.now()
): KioskState {
  const next = enabled !== undefined ? enabled : !state.vpnDnsEnabled;
  const detail = `Local Always-On Loopback DNS VPN ${next ? 'enabled' : 'disabled'}.`;
  return {
    ...state,
    vpnDnsEnabled: next,
    auditEvents: appendAuditEntry(state.auditEvents, 'vpn_dns', detail, nowMs),
    events: appendEvent(
      state.events,
      `dpm.setAlwaysOnVpnPackage("com.slopstead.ironclax", ${next})`,
      detail,
      next ? 'enforced' : 'info',
      timestamp
    ),
  };
}

export function toggleEssentialUtilityExemptions(
  state: KioskState,
  enabled?: boolean,
  timestamp = '08:40:40',
  nowMs = Date.now()
): KioskState {
  const next = enabled !== undefined ? enabled : !state.essentialUtilityExemptions;
  const detail = `Essential utility exemptions (SMS, 2FA, Maps, Clock) ${next ? 'enabled' : 'disabled'}.`;
  return {
    ...state,
    essentialUtilityExemptions: next,
    auditEvents: appendAuditEntry(state.auditEvents, 'policy', detail, nowMs),
    events: appendEvent(
      state.events,
      `KioskLockTaskPackages.essentialExemptions(${next})`,
      detail,
      next ? 'enforced' : 'info',
      timestamp
    ),
  };
}

export function toggleMonochromeLauncher(
  state: KioskState,
  enabled?: boolean,
  timestamp = '08:40:45',
  nowMs = Date.now()
): KioskState {
  const next = enabled !== undefined ? enabled : !state.monochromeLauncher;
  const detail = `Grayscale minimalist icon rendering ${next ? 'enabled' : 'disabled'}.`;
  return {
    ...state,
    monochromeLauncher: next,
    auditEvents: appendAuditEntry(state.auditEvents, 'appearance', detail, nowMs),
    events: appendEvent(
      state.events,
      `AppIconRenderer.setMonochrome(${next})`,
      detail,
      'info',
      timestamp
    ),
  };
}

export function updateTrustedWifiSsids(
  state: KioskState,
  ssids: string[],
  timestamp = '08:40:50',
  nowMs = Date.now()
): KioskState {
  const cleaned = Array.from(
    new Set(ssids.map((s) => s.trim().slice(0, 64)).filter(Boolean))
  ).slice(0, 20);
  const detail = `Updated trusted Wi-Fi SSIDs (${cleaned.length}).`;
  return {
    ...state,
    trustedWifiSsids: cleaned,
    auditEvents: appendAuditEntry(state.auditEvents, 'schedule_wifi', detail, nowMs),
    events: appendEvent(
      state.events,
      `CooldownEngine.setTrustedSsids(${cleaned.length})`,
      detail,
      'enforced',
      timestamp
    ),
  };
}

export function getPendingCoolOffRemainingSeconds(
  state: KioskState,
  nowMs = Date.now()
): number {
  const pending = state.pendingProtectionDisable;
  if (!pending) return 0;
  const diff = pending.readyAtMs - nowMs;
  return diff > 0 ? Math.ceil(diff / 1000) : 0;
}

export function setCoolOffDelayMinutes(
  state: KioskState,
  minutes: CoolOffDelayMinutes,
  timestamp = '08:41:00',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const valid = COOL_OFF_DELAY_OPTIONS.includes(minutes) ? minutes : 0;
  const current = state.coolOffDelayMinutes ?? 0;
  const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);
  if (valid < current && strictRemaining > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: cool-off delay cannot be shortened for ${strictRemaining}m.`,
      nextState: recordBypassAttempt(state, `Strict Lock bypass: coolOff=${valid}m`, 8, timestamp, nowMs),
    };
  }

  return {
    ok: true,
    nextState: {
      ...state,
      coolOffDelayMinutes: valid,
      auditEvents: appendAuditEntry(
        state.auditEvents,
        'cool_off',
        valid === 0 ? 'Cool-off delay disabled.' : `Cool-off delay set to ${valid}m.`,
        nowMs
      ),
      events: appendEvent(
        state.events,
        `StrictCoolOff.setDelay(${valid}m)`,
        valid === 0
          ? 'Disabled cool-off delay before disabling protection.'
          : `Set ${valid}-minute cool-off wait timer before weakening protection or Device Owner.`,
        valid > 0 ? 'enforced' : 'info',
        timestamp
      ),
    },
  };
}

function queuePendingDisable(
  state: KioskState,
  pending: PendingProtectionDisable,
  timestamp: string,
  nowMs: number
): KioskState {
  const delayMins = Math.max(1, Math.ceil((pending.readyAtMs - nowMs) / 60_000));
  const summary = `Cool-off delay (${delayMins}m) triggered for "${pending.label}".`;
  return {
    ...state,
    pendingProtectionDisable: pending,
    auditEvents: appendAuditEntry(state.auditEvents, 'cool_off', summary, nowMs),
    allyAlertLog: appendAllyAlert(
      state.allyAlertLog,
      'cool_off',
      'medium',
      summary,
      timestamp,
      nowMs
    ),
    events: appendEvent(
      state.events,
      `StrictCoolOff.queue("${pending.actionType}", ${delayMins}m)`,
      summary,
      'blocked',
      timestamp
    ),
  };
}

function evaluateNonCooldownReleaseGate(
  state: KioskState,
  actionLabel: string,
  timestamp: string,
  nowMs: number,
  options?: { coSignVerified?: boolean; currentWifiSsid?: string }
): { blocked: boolean; error?: string; nextState?: KioskState } {
  const mode = state.releaseMode ?? 'cooldown';
  if (mode === 'ironclad') {
    const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);
    const reason =
      strictRemaining > 0
        ? `Ironclad Lock active for ${strictRemaining}m: "${actionLabel}" is locked until expiry.`
        : `Ironclad Lock active: "${actionLabel}" cannot be weakened while Device Owner shields are pinned.`;
    return {
      blocked: true,
      error: reason,
      nextState: recordBypassAttempt(
        {
          ...state,
          auditEvents: appendAuditEntry(state.auditEvents, 'tamper', reason, nowMs),
        },
        `Ironclad block: ${actionLabel}`,
        8,
        timestamp,
        nowMs
      ),
    };
  }

  if (mode === 'partner_cosign' && !options?.coSignVerified) {
    const reason = `Accountability Partner Co-Sign required before "${actionLabel}".`;
    return {
      blocked: true,
      error: reason,
      nextState: {
        ...state,
        auditEvents: appendAuditEntry(state.auditEvents, 'partner_cosign', reason, nowMs),
        events: appendEvent(
          state.events,
          `CooldownEngine.requirePartnerCoSign("${actionLabel}")`,
          reason,
          'blocked',
          timestamp
        ),
      },
    };
  }

  if (mode === 'schedule_wifi') {
    const inQuietHours = isDowntimeActive(state, new Date(nowMs).getHours());
    const trusted = state.trustedWifiSsids ?? [];
    const currentSsid = (options?.currentWifiSsid ?? '').trim();
    const ssidOk = trusted.length === 0 || (currentSsid.length > 0 && trusted.includes(currentSsid));
    if (inQuietHours || !ssidOk) {
      const reason = inQuietHours
        ? `Scheduled Quiet Hours active: "${actionLabel}" is blocked until scheduled unlock hours.`
        : `Trusted Wi-Fi verification required (${trusted.join(', ') || 'configured SSID'}) before "${actionLabel}".`;
      return {
        blocked: true,
        error: reason,
        nextState: {
          ...state,
          auditEvents: appendAuditEntry(state.auditEvents, 'schedule_wifi', reason, nowMs),
          events: appendEvent(
            state.events,
            `CooldownEngine.checkScheduleWifi("${actionLabel}") -> BLOCKED`,
            reason,
            'blocked',
            timestamp
          ),
        },
      };
    }
  }

  return { blocked: false };
}

export function requestDeviceOwnerToggle(
  state: KioskState,
  enabled: boolean,
  timestamp = '08:42:00',
  nowMs = Date.now(),
  options?: { coSignVerified?: boolean; currentWifiSsid?: string }
): { nextState: KioskState; ok: boolean; pending?: boolean; error?: string } {
  if (enabled) {
    return {
      ok: true,
      nextState: toggleDeviceOwnerMode(
        { ...state, pendingProtectionDisable: null },
        true,
        timestamp
      ),
    };
  }

  const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);
  if (strictRemaining > 0) {
    return {
      ok: false,
      error: `Strict Anti-Relapse Lock active: Device Owner cannot be disabled for ${strictRemaining}m.`,
      nextState: recordBypassAttempt(state, 'Strict Lock bypass: disable Device Owner', 10, timestamp, nowMs),
    };
  }

  const gate = evaluateNonCooldownReleaseGate(state, 'Disable Device Owner protection', timestamp, nowMs, options);
  if (gate.blocked) {
    return { ok: false, error: gate.error, nextState: gate.nextState ?? state };
  }

  const delayMinutes = state.coolOffDelayMinutes ?? 0;
  if ((state.releaseMode ?? 'cooldown') === 'cooldown' && delayMinutes > 0) {
    const pending: PendingProtectionDisable = {
      id: `cooloff-${nowMs}`,
      actionType: 'disable_device_owner',
      label: 'Disable Device Owner protection',
      requestedAtMs: nowMs,
      readyAtMs: nowMs + delayMinutes * 60_000,
      mode: 'cooldown',
    };
    return {
      ok: false,
      pending: true,
      error: `Cool-off active: wait ${delayMinutes}m before disabling Device Owner protection.`,
      nextState: queuePendingDisable(state, pending, timestamp, nowMs),
    };
  }

  return {
    ok: true,
    nextState: toggleDeviceOwnerMode(state, false, timestamp),
  };
}

export function requestToggleBlockerShield(
  state: KioskState,
  key: BlockerShieldToggleKey,
  enabled?: boolean,
  timestamp = '08:42:05',
  nowMs = Date.now(),
  options?: { coSignVerified?: boolean; currentWifiSsid?: string }
): { nextState: KioskState; ok: boolean; pending?: boolean; error?: string } {
  const current = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const nextValue = enabled !== undefined ? enabled : !current[key];
  const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);

  if (!nextValue && strictRemaining === 0) {
    const gate = evaluateNonCooldownReleaseGate(state, `Disable ${key}`, timestamp, nowMs, options);
    if (gate.blocked) {
      return { ok: false, error: gate.error, nextState: gate.nextState ?? state };
    }
  }

  if (!nextValue && strictRemaining === 0 && (state.releaseMode ?? 'cooldown') === 'cooldown' && (state.coolOffDelayMinutes ?? 0) > 0) {
    const delayMinutes = state.coolOffDelayMinutes;
    const pending: PendingProtectionDisable = {
      id: `cooloff-${nowMs}`,
      actionType: 'weaken_shield',
      shieldKey: key,
      label: `Disable ${key}`,
      requestedAtMs: nowMs,
      readyAtMs: nowMs + delayMinutes * 60_000,
      mode: 'cooldown',
    };
    return {
      ok: false,
      pending: true,
      error: `Cool-off active: wait ${delayMinutes}m before disabling ${key}.`,
      nextState: queuePendingDisable(state, pending, timestamp, nowMs),
    };
  }

  return toggleBlockerShield(state, key, nextValue, timestamp, nowMs);
}

export function requestSetFamilyDnsMode(
  state: KioskState,
  mode: FamilyDnsMode,
  timestamp = '08:42:10',
  nowMs = Date.now(),
  options?: { coSignVerified?: boolean; currentWifiSsid?: string }
): { nextState: KioskState; ok: boolean; pending?: boolean; error?: string } {
  const strictRemaining = getStrictShieldRemainingMinutes(state, nowMs);
  if (mode === 'off' && strictRemaining === 0) {
    const gate = evaluateNonCooldownReleaseGate(state, 'Disable Family Private DNS', timestamp, nowMs, options);
    if (gate.blocked) {
      return { ok: false, error: gate.error, nextState: gate.nextState ?? state };
    }
  }

  if (mode === 'off' && strictRemaining === 0 && (state.releaseMode ?? 'cooldown') === 'cooldown' && (state.coolOffDelayMinutes ?? 0) > 0) {
    const delayMinutes = state.coolOffDelayMinutes;
    const pending: PendingProtectionDisable = {
      id: `cooloff-${nowMs}`,
      actionType: 'disable_dns',
      label: 'Disable Family Private DNS',
      requestedAtMs: nowMs,
      readyAtMs: nowMs + delayMinutes * 60_000,
      mode: 'cooldown',
    };
    return {
      ok: false,
      pending: true,
      error: `Cool-off active: wait ${delayMinutes}m before turning Family Private DNS off.`,
      nextState: queuePendingDisable(state, pending, timestamp, nowMs),
    };
  }

  return setFamilyDnsMode(state, mode, timestamp, nowMs);
}

export function cancelPendingCoolOff(
  state: KioskState,
  timestamp = '08:42:20',
  nowMs = Date.now()
): KioskState {
  if (!state.pendingProtectionDisable) return state;
  const label = state.pendingProtectionDisable.label;
  return {
    ...state,
    pendingProtectionDisable: null,
    auditEvents: appendAuditEntry(
      state.auditEvents,
      'cool_off_cancelled',
      `Cancelled pending cool-off request (${label}); full protection kept active.`,
      nowMs
    ),
    events: appendEvent(
      state.events,
      'StrictCoolOff.cancel()',
      `Cancelled pending cool-off request (${label}); full protection kept active.`,
      'enforced',
      timestamp
    ),
  };
}

export function completePendingCoolOffIfReady(
  state: KioskState,
  timestamp = '08:43:00',
  nowMs = Date.now()
): { nextState: KioskState; ok: boolean; error?: string } {
  const pending = state.pendingProtectionDisable;
  if (!pending) {
    return { ok: false, error: 'No pending cool-off unlock request.', nextState: state };
  }

  const remainingSeconds = getPendingCoolOffRemainingSeconds(state, nowMs);
  if (remainingSeconds > 0) {
    const mins = Math.ceil(remainingSeconds / 60);
    return {
      ok: false,
      error: `Cool-off still active: ${mins}m (${remainingSeconds}s) remaining.`,
      nextState: state,
    };
  }

  const clearedBase: KioskState = {
    ...state,
    pendingProtectionDisable: null,
  };

  if (pending.actionType === 'disable_device_owner') {
    return {
      ok: true,
      nextState: toggleDeviceOwnerMode(clearedBase, false, timestamp),
    };
  }
  if (pending.actionType === 'weaken_shield' && pending.shieldKey) {
    return toggleBlockerShield(clearedBase, pending.shieldKey, false, timestamp, nowMs);
  }
  if (pending.actionType === 'disable_dns') {
    return setFamilyDnsMode(clearedBase, 'off', timestamp, nowMs);
  }
  return { ok: true, nextState: clearedBase };
}

export function updateAllyConfig(
  state: KioskState,
  patch: Partial<AllyConfig>
): KioskState {
  const current = state.allyConfig ?? DEFAULT_ALLY_CONFIG;
  return {
    ...state,
    allyConfig: {
      name:
        patch.name !== undefined
          // eslint-disable-next-line no-control-regex
          ? patch.name.replace(/[\u0000-\u001F\u007F]/g, '').slice(0, 80)
          : current.name,
      contact:
        patch.contact !== undefined
          // eslint-disable-next-line no-control-regex
          ? patch.contact.replace(/[\u0000-\u001F\u007F]/g, '').slice(0, 120)
          : current.contact,
      notifyOnTamper:
        patch.notifyOnTamper !== undefined ? patch.notifyOnTamper : current.notifyOnTamper,
      notifyOnCoolOff:
        patch.notifyOnCoolOff !== undefined ? patch.notifyOnCoolOff : current.notifyOnCoolOff,
    },
  };
}

export function clearAllyAlertLog(
  state: KioskState,
  timestamp = '08:44:00'
): KioskState {
  return {
    ...state,
    allyAlertLog: [],
    events: appendEvent(
      state.events,
      'AllyAccountability.clearLog()',
      'Cleared accountability partner alert history.',
      'info',
      timestamp
    ),
  };
}

export function formatAllyDigestText(state: KioskState): string {
  const ally = state.allyConfig ?? DEFAULT_ALLY_CONFIG;
  const recipient = ally.name.trim()
    ? `${ally.name.trim()}${ally.contact.trim() ? ` (${ally.contact.trim()})` : ''}`
    : ally.contact.trim() || 'Accountability Partner';
  const lines = [
    `Ironclax OS Accountability Digest — To: ${recipient}`,
    `Profile: ${state.activeProfile ? PROTECTION_PROFILES[state.activeProfile].label : 'Custom'} · Device Owner: ${state.isDeviceOwner ? 'Active' : 'Inactive'} · Cool-Off: ${state.coolOffDelayMinutes}m`,
    `Blocked Attempts Today: ${state.blockedAttemptsToday} · Tamper Warnings: ${state.tamperWarningsCount} · Panic Count: ${state.panicCount}`,
  ];
  const entries = (state.allyAlertLog ?? []).slice(0, 10);
  if (entries.length === 0) {
    lines.push('Alerts: No tamper, uninstall, or cool-off events logged.');
  } else {
    lines.push('Recent Alerts:');
    for (const entry of entries) {
      lines.push(`- [${entry.timestamp}] (${entry.category.toUpperCase()}) ${entry.summary}`);
    }
  }
  return lines.join('\n');
}

