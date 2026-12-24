import {
  DEFAULT_ADMIN_RESTRICTIONS,
  DEFAULT_BLOCKER_SHIELDS,
  DEFAULT_DOWNTIME_SCHEDULE,
  DEFAULT_HARDWARE_LOCKS,
  KioskState,
  normalizeDailyUsageHistory,
} from './kioskEngine';
import {
  ConsoleSourceTag,
  LocalDeviceSnapshot,
  buildLocalDeviceSnapshot,
} from './pinHash';
import {
  GoalItem,
  HabitItem,
  RichNote,
  SelfImprovementState,
  SlipLogEntry,
  TaskItem,
  createInitialSelfImprovementState,
  normalizeNoteTags,
} from './selfImprovementEngine';
import { sanitizeRichHtml, stripControlChars } from './validation';

export interface CloudDeviceDocument extends LocalDeviceSnapshot {
  ownerId: string;
  updatedAtMs: number;
}

export interface CloudSelfImprovementDocument {
  ownerId: string;
  cleanStreakDays: number;
  longestCleanStreakDays: number;
  lastCleanDateIso: string;
  cleanDaysHistory: string[];
  urgeVictories: number;
  whyIStarted: string;
  focusMinutesToday: number;
  focusSessionsCount: number;
  habits: HabitItem[];
  tasks: TaskItem[];
  goals: GoalItem[];
  notes: RichNote[];
  slipLogs: SlipLogEntry[];
  lastModifiedBy: ConsoleSourceTag;
  updatedAtMs: number;
}

export const WEB_CONSOLE_DEVICE_ID = 'web-console';

/**
 * UTC epoch (2026-12-24T18:00:00Z) matching Android ReleaseFrictionPolicy.RESET_EPOCH_MS.
 * Pre-reset cloud snapshots automatically reset Release Friction to Cooldown (Timer off).
 */
export const RELEASE_FRICTION_RESET_EPOCH_MS = 1_798_135_200_000;

export function normalizeCloudDeviceId(rawId: string | undefined): string {
  const cleaned = (rawId ?? '')
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, '-')
    .slice(0, 128);
  return cleaned || WEB_CONSOLE_DEVICE_ID;
}

export function buildCloudDeviceDocument(params: {
  ownerId: string;
  state: KioskState;
  deviceId?: string;
  deviceLabel?: string;
  adminPinSalt: string;
  adminPinHash: string;
  source?: ConsoleSourceTag;
  nowMs?: number;
}): CloudDeviceDocument {
  const snapshot = buildLocalDeviceSnapshot({
    state: params.state,
    deviceId: normalizeCloudDeviceId(params.deviceId ?? WEB_CONSOLE_DEVICE_ID),
    deviceLabel: params.deviceLabel ?? 'Web Browser Console',
    platform: 'web_simulator',
    isOnline: typeof navigator !== 'undefined' ? navigator.onLine : true,
    adminPinSalt: params.adminPinSalt,
    adminPinHash: params.adminPinHash,
    source: params.source ?? 'web_simulator',
  });

  // Strip pendingProtectionDisable (kept local cooldown state) & undefined values so
  // Firestore keys match firestore.rules isValidDevicePolicy strict hasOnly() allowlist.
  const { pendingProtectionDisable: _omitPending, updatedAt: _omitTs, ...cleanSnapshot } = snapshot;

  return {
    ...cleanSnapshot,
    ownerId: params.ownerId.trim().slice(0, 128),
    updatedAtMs: Math.max(0, Math.floor(params.nowMs ?? Date.now())),
  };
}

export function parseCloudDeviceDocument(raw: Record<string, unknown>, docId: string): CloudDeviceDocument | null {
  if (!raw || typeof raw !== 'object') return null;
  const ownerId = typeof raw.ownerId === 'string' ? raw.ownerId.trim() : '';
  if (!ownerId) return null;

  const kioskMode =
    raw.kioskMode === 'multi_app' ||
    raw.kioskMode === 'single_app' ||
    raw.kioskMode === 'kiosk_browser'
      ? raw.kioskMode
      : 'multi_app';

  const platform = raw.platform === 'android' ? 'android' : 'web_simulator';
  const lastModifiedBy: ConsoleSourceTag =
    raw.lastModifiedBy === 'mobile_app' || raw.lastModifiedBy === 'pc_web'
      ? raw.lastModifiedBy
      : 'web_simulator';

  const arRaw = (raw.adminRestrictions && typeof raw.adminRestrictions === 'object'
    ? raw.adminRestrictions
    : {}) as Record<string, unknown>;
  const hwRaw = (raw.hardwareLocks && typeof raw.hardwareLocks === 'object'
    ? raw.hardwareLocks
    : {}) as Record<string, unknown>;
  const bsRaw = (raw.blockerShields && typeof raw.blockerShields === 'object'
    ? raw.blockerShields
    : {}) as Record<string, unknown>;
  const dsRaw = (raw.downtimeSchedule && typeof raw.downtimeSchedule === 'object'
    ? raw.downtimeSchedule
    : {}) as Record<string, unknown>;

  const safeStringArray = (val: unknown, max: number): string[] =>
    Array.isArray(val)
      ? val.filter((v): v is string => typeof v === 'string' && v.trim().length > 0).slice(0, max)
      : [];

  const safeNumberMap = (val: unknown): Record<string, number> => {
    const out: Record<string, number> = {};
    if (!val || typeof val !== 'object') return out;
    for (const [k, v] of Object.entries(val as Record<string, unknown>)) {
      if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
        out[k] = Math.round(v);
      }
    }
    return out;
  };

  return {
    ownerId,
    deviceId: normalizeCloudDeviceId(typeof raw.deviceId === 'string' ? raw.deviceId : docId),
    deviceLabel:
      typeof raw.deviceLabel === 'string' && raw.deviceLabel.trim()
        ? raw.deviceLabel.trim().slice(0, 80)
        : 'Ironclax Device',
    platform,
    isOnline: Boolean(raw.isOnline),
    isDeviceOwner: Boolean(raw.isDeviceOwner),
    kioskMode,
    singleAppPackage: typeof raw.singleAppPackage === 'string' ? raw.singleAppPackage.slice(0, 160) : '',
    kioskTitle:
      typeof raw.kioskTitle === 'string' && raw.kioskTitle.trim()
        ? raw.kioskTitle.trim().slice(0, 80)
        : 'Kiosk Home',
    activeScreen: typeof raw.activeScreen === 'string' ? raw.activeScreen.slice(0, 40) : 'kiosk_grid',
    lockTaskActive: Boolean(raw.lockTaskActive),
    adminPinSalt: typeof raw.adminPinSalt === 'string' ? raw.adminPinSalt.slice(0, 64) : '',
    adminPinHash: typeof raw.adminPinHash === 'string' ? raw.adminPinHash.slice(0, 64) : '',
    allowedPackages: safeStringArray(raw.allowedPackages, 120),
    protectedPackages: safeStringArray(raw.protectedPackages, 120),
    allowedDomains: safeStringArray(raw.allowedDomains, 120),
    adminRestrictions: {
      DISALLOW_SAFE_BOOT: Boolean(arRaw.DISALLOW_SAFE_BOOT ?? DEFAULT_ADMIN_RESTRICTIONS.DISALLOW_SAFE_BOOT),
      DISALLOW_FACTORY_RESET: Boolean(arRaw.DISALLOW_FACTORY_RESET ?? DEFAULT_ADMIN_RESTRICTIONS.DISALLOW_FACTORY_RESET),
      DISALLOW_ADD_USER: Boolean(arRaw.DISALLOW_ADD_USER ?? DEFAULT_ADMIN_RESTRICTIONS.DISALLOW_ADD_USER),
      DISALLOW_APPS_CONTROL: Boolean(arRaw.DISALLOW_APPS_CONTROL ?? DEFAULT_ADMIN_RESTRICTIONS.DISALLOW_APPS_CONTROL),
    },
    hardwareLocks: {
      statusBarDisabled: Boolean(hwRaw.statusBarDisabled ?? DEFAULT_HARDWARE_LOCKS.statusBarDisabled),
      keyguardDisabled: Boolean(hwRaw.keyguardDisabled ?? DEFAULT_HARDWARE_LOCKS.keyguardDisabled),
      cameraDisabled: Boolean(hwRaw.cameraDisabled ?? DEFAULT_HARDWARE_LOCKS.cameraDisabled),
      usbTransferBlocked: Boolean(hwRaw.usbTransferBlocked ?? DEFAULT_HARDWARE_LOCKS.usbTransferBlocked),
      dateTimeLocked: Boolean(hwRaw.dateTimeLocked ?? DEFAULT_HARDWARE_LOCKS.dateTimeLocked),
      screenCaptureDisabled: Boolean(hwRaw.screenCaptureDisabled ?? DEFAULT_HARDWARE_LOCKS.screenCaptureDisabled),
      keepScreenAwake: Boolean(hwRaw.keepScreenAwake ?? DEFAULT_HARDWARE_LOCKS.keepScreenAwake),
      blockPasswordClipboard: Boolean(hwRaw.blockPasswordClipboard ?? DEFAULT_HARDWARE_LOCKS.blockPasswordClipboard),
    },
    blockerShields: {
      disablePornOnBrowsers: Boolean(bsRaw.disablePornOnBrowsers ?? DEFAULT_BLOCKER_SHIELDS.disablePornOnBrowsers),
      blockInAppBrowsers: Boolean(bsRaw.blockInAppBrowsers ?? DEFAULT_BLOCKER_SHIELDS.blockInAppBrowsers),
      blockAllInAppBrowsers: Boolean(bsRaw.blockAllInAppBrowsers ?? DEFAULT_BLOCKER_SHIELDS.blockAllInAppBrowsers),
      inAppBrowserWhitelist: safeStringArray(bsRaw.inAppBrowserWhitelist, 60),
      blockUnsupportedBrowsers: Boolean(bsRaw.blockUnsupportedBrowsers ?? DEFAULT_BLOCKER_SHIELDS.blockUnsupportedBrowsers),
      blockShortFormFeeds: Boolean(bsRaw.blockShortFormFeeds ?? DEFAULT_BLOCKER_SHIELDS.blockShortFormFeeds),
      familyDnsMode:
        bsRaw.familyDnsMode === 'cleanbrowsing' ||
        bsRaw.familyDnsMode === 'cloudflare' ||
        bsRaw.familyDnsMode === 'off'
          ? bsRaw.familyDnsMode
          : DEFAULT_BLOCKER_SHIELDS.familyDnsMode,
      blockedKeywords: safeStringArray(bsRaw.blockedKeywords, 100),
      strictShieldLockUntilMs:
        typeof bsRaw.strictShieldLockUntilMs === 'number' ? Math.max(0, Math.floor(bsRaw.strictShieldLockUntilMs)) : 0,
    },
    appTimeLimits: safeNumberMap(raw.appTimeLimits),
    appUsageSeconds: safeNumberMap(raw.appUsageSeconds),
    downtimeSchedule: {
      enabled: Boolean(dsRaw.enabled ?? DEFAULT_DOWNTIME_SCHEDULE.enabled),
      startHour: typeof dsRaw.startHour === 'number' ? Math.max(0, Math.min(23, Math.floor(dsRaw.startHour))) : DEFAULT_DOWNTIME_SCHEDULE.startHour,
      endHour: typeof dsRaw.endHour === 'number' ? Math.max(0, Math.min(23, Math.floor(dsRaw.endHour))) : DEFAULT_DOWNTIME_SCHEDULE.endHour,
      simulateActiveNow: Boolean(dsRaw.simulateActiveNow),
    },
    focusBlockUntilMs: typeof raw.focusBlockUntilMs === 'number' ? Math.max(0, Math.floor(raw.focusBlockUntilMs)) : 0,
    panicLockUntilMs: typeof raw.panicLockUntilMs === 'number' ? Math.max(0, Math.floor(raw.panicLockUntilMs)) : 0,
    panicCount: typeof raw.panicCount === 'number' ? Math.max(0, Math.floor(raw.panicCount)) : 0,
    blockedAttemptsToday: typeof raw.blockedAttemptsToday === 'number' ? Math.max(0, Math.floor(raw.blockedAttemptsToday)) : 0,
    tamperWarningsCount: typeof raw.tamperWarningsCount === 'number' ? Math.max(0, Math.floor(raw.tamperWarningsCount)) : 0,
    tamperEscalationTier:
      raw.tamperEscalationTier === 1 || raw.tamperEscalationTier === 2 ? raw.tamperEscalationTier : 0,
    pinLockedUntilMs: typeof raw.pinLockedUntilMs === 'number' ? Math.max(0, Math.floor(raw.pinLockedUntilMs)) : 0,
    releaseMode:
      (typeof raw.updatedAtMs === 'number' ? Math.max(0, Math.floor(raw.updatedAtMs)) : 0) <
      RELEASE_FRICTION_RESET_EPOCH_MS
        ? 'cooldown'
        : raw.releaseMode === 'ironclad' ||
            raw.releaseMode === 'partner_cosign' ||
            raw.releaseMode === 'schedule_wifi'
          ? raw.releaseMode
          : 'cooldown',
    coolOffDelayMinutes:
      (typeof raw.updatedAtMs === 'number' ? Math.max(0, Math.floor(raw.updatedAtMs)) : 0) <
      RELEASE_FRICTION_RESET_EPOCH_MS
        ? 0
        : typeof raw.coolOffDelayMinutes === 'number'
          ? (raw.coolOffDelayMinutes as LocalDeviceSnapshot['coolOffDelayMinutes'])
          : 0,
    vpnDnsEnabled: raw.vpnDnsEnabled !== false,
    essentialUtilityExemptions: raw.essentialUtilityExemptions !== false,
    monochromeLauncher: Boolean(raw.monochromeLauncher),
    trustedWifiSsids: safeStringArray(raw.trustedWifiSsids, 20),
    partnerCoSignCodeHash:
      (typeof raw.updatedAtMs === 'number' ? Math.max(0, Math.floor(raw.updatedAtMs)) : 0) <
      RELEASE_FRICTION_RESET_EPOCH_MS
        ? ''
        : typeof raw.partnerCoSignCodeHash === 'string'
          ? raw.partnerCoSignCodeHash.slice(0, 64)
          : '',
    lastHeartbeatMs: typeof raw.lastHeartbeatMs === 'number' ? Math.max(0, Math.floor(raw.lastHeartbeatMs)) : 0,
    auditEvents: Array.isArray(raw.auditEvents) ? (raw.auditEvents.slice(0, 60) as LocalDeviceSnapshot['auditEvents']) : [],
    dailyUsageHistory: normalizeDailyUsageHistory(
      Array.isArray(raw.dailyUsageHistory) ? (raw.dailyUsageHistory as KioskState['dailyUsageHistory']) : undefined
    ),
    lastModifiedBy,
    updatedAtMs: typeof raw.updatedAtMs === 'number' ? Math.max(0, Math.floor(raw.updatedAtMs)) : 0,
  };
}

export function buildCloudSelfImprovementDocument(params: {
  ownerId: string;
  state: SelfImprovementState;
  source?: ConsoleSourceTag;
  nowMs?: number;
}): CloudSelfImprovementDocument {
  const { ownerId, state, source = 'web_simulator', nowMs = Date.now() } = params;
  const todayFocusMins = state.focusSessions.reduce((acc, s) => acc + Math.max(0, Math.floor(s.minutes)), 0);

  return {
    ownerId: ownerId.trim().slice(0, 128),
    cleanStreakDays: Math.max(0, Math.min(36500, Math.floor(state.cleanStreakDays))),
    longestCleanStreakDays: Math.max(0, Math.min(36500, Math.floor(state.longestCleanStreakDays))),
    lastCleanDateIso: (state.lastCleanCheckInDate ?? '').slice(0, 16),
    cleanDaysHistory: (state.cleanCheckInDates ?? []).slice(-366).map((d) => String(d).slice(0, 16)),
    urgeVictories: Math.max(0, Math.min(1_000_000, Math.floor(state.urgeVictories))),
    whyIStarted: stripControlChars(state.whyIStarted ?? '').slice(0, 2000),
    focusMinutesToday: Math.max(0, Math.min(1440, todayFocusMins)),
    focusSessionsCount: Math.max(0, Math.min(10000, state.focusSessions.length)),
    habits: (state.habits ?? []).slice(0, 50).map((h) => ({
      id: h.id.slice(0, 80),
      title: stripControlChars(h.title).slice(0, 120),
      category: h.category,
      completedDates: (h.completedDates ?? []).slice(-180),
    })),
    tasks: (state.tasks ?? []).slice(0, 150).map((t) => ({
      id: t.id.slice(0, 80),
      title: stripControlChars(t.title).slice(0, 160),
      priority: t.priority,
      category: stripControlChars(t.category).slice(0, 40),
      dueTime: t.dueTime.slice(0, 16),
      ...(t.dueDate && /^\d{4}-\d{2}-\d{2}$/.test(t.dueDate) ? { dueDate: t.dueDate } : {}),
      completed: Boolean(t.completed),
    })),
    goals: (state.goals ?? []).slice(0, 40).map((g) => ({
      id: g.id.slice(0, 80),
      title: stripControlChars(g.title).slice(0, 140),
      category: g.category,
      targetDate: g.targetDate.slice(0, 20),
      whyItMatters: stripControlChars(g.whyItMatters).slice(0, 400),
      milestones: (g.milestones ?? []).slice(0, 30).map((m) => ({
        id: m.id.slice(0, 80),
        title: stripControlChars(m.title).slice(0, 120),
        done: Boolean(m.done),
      })),
    })),
    notes: (state.notes ?? []).slice(0, 100).map((n) => {
      const normalizedTags = normalizeNoteTags(n.tags);
      return {
        id: n.id.slice(0, 80),
        title: stripControlChars(n.title).slice(0, 160),
        notebook: n.notebook,
        fontFamily: n.fontFamily,
        fontSize: n.fontSize,
        htmlContent: sanitizeRichHtml(n.htmlContent).slice(0, 16000),
        pinned: Boolean(n.pinned),
        ...(normalizedTags.length > 0 ? { tags: normalizedTags } : {}),
        updatedAt: n.updatedAt.slice(0, 40),
      };
    }),
    slipLogs: (state.slipLogs ?? []).slice(0, 100).map((s) => ({
      id: s.id.slice(0, 80),
      date: s.date.slice(0, 32),
      trigger: stripControlChars(s.trigger).slice(0, 120),
      reflection: stripControlChars(s.reflection).slice(0, 600),
      keptBestStreak: Math.max(0, Math.floor(s.keptBestStreak)),
    })),
    lastModifiedBy: source,
    updatedAtMs: Math.max(0, Math.floor(nowMs)),
  };
}

export function applyCloudSelfImprovementToLocal(
  cloud: Record<string, unknown>,
  fallback: SelfImprovementState = createInitialSelfImprovementState()
): SelfImprovementState {
  if (!cloud || typeof cloud !== 'object') return fallback;
  return {
    ...fallback,
    cleanStreakDays:
      typeof cloud.cleanStreakDays === 'number'
        ? Math.max(0, Math.floor(cloud.cleanStreakDays))
        : fallback.cleanStreakDays,
    longestCleanStreakDays:
      typeof cloud.longestCleanStreakDays === 'number'
        ? Math.max(0, Math.floor(cloud.longestCleanStreakDays))
        : fallback.longestCleanStreakDays,
    lastCleanCheckInDate:
      typeof cloud.lastCleanDateIso === 'string' && cloud.lastCleanDateIso.trim()
        ? cloud.lastCleanDateIso.trim()
        : fallback.lastCleanCheckInDate,
    cleanCheckInDates: Array.isArray(cloud.cleanDaysHistory)
      ? cloud.cleanDaysHistory.filter((d): d is string => typeof d === 'string').slice(-366)
      : fallback.cleanCheckInDates,
    urgeVictories:
      typeof cloud.urgeVictories === 'number'
        ? Math.max(0, Math.floor(cloud.urgeVictories))
        : fallback.urgeVictories,
    whyIStarted:
      typeof cloud.whyIStarted === 'string'
        ? stripControlChars(cloud.whyIStarted).slice(0, 2000)
        : fallback.whyIStarted,
    habits: Array.isArray(cloud.habits) ? (cloud.habits as HabitItem[]).slice(0, 50) : fallback.habits,
    tasks: Array.isArray(cloud.tasks) ? (cloud.tasks as TaskItem[]).slice(0, 150) : fallback.tasks,
    goals: Array.isArray(cloud.goals) ? (cloud.goals as GoalItem[]).slice(0, 40) : fallback.goals,
    notes: Array.isArray(cloud.notes) ? (cloud.notes as RichNote[]).slice(0, 100) : fallback.notes,
    slipLogs: Array.isArray(cloud.slipLogs)
      ? (cloud.slipLogs as SlipLogEntry[]).slice(0, 100)
      : fallback.slipLogs,
  };
}
