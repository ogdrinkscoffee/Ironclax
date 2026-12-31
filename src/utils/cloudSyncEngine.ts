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
  GoalTemplate,
  HabitItem,
  HabitSettings,
  HabitStack,
  RichNote,
  SelfImprovementState,
  SlipLogEntry,
  SmartTaskFilter,
  TaskItem,
  TaskTemplate,
  createInitialSelfImprovementState,
  normalizeNoteTags,
} from './selfImprovementEngine';
import { isSafeHttpUrl, normalizeSubHabits, sanitizeCoverBanner } from './growthEngines';
import { deriveLegacyAppTimeLimits, sanitizeAppTimerPolicy } from './appTimerEngine';
import {
  sanitizeAllowedSchedulePolicy,
  sanitizeBlockScreenPolicy,
  sanitizeFocusProfilesPolicy,
  sanitizeShieldSuitePolicy,
} from './guardSuiteEngine';
import { ensureRichHtml, sanitizeRichHtml, stripControlChars } from './validation';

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
  habitStacks?: HabitStack[];
  habitSettings?: HabitSettings;
  smartTaskFilters?: SmartTaskFilter[];
  taskTemplates?: TaskTemplate[];
  autoRolloverOverdue?: boolean;
  goalTemplates?: GoalTemplate[];
  northStarGoalIds?: string[];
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
    appTimeLimits: raw.appTimerPolicy
      ? deriveLegacyAppTimeLimits(sanitizeAppTimerPolicy(raw.appTimerPolicy, safeNumberMap(raw.appTimeLimits)))
      : safeNumberMap(raw.appTimeLimits),
    appTimerPolicy: sanitizeAppTimerPolicy(raw.appTimerPolicy, safeNumberMap(raw.appTimeLimits)),
    allowedSchedulePolicy: sanitizeAllowedSchedulePolicy(raw.allowedSchedulePolicy),
    blockScreenPolicy: sanitizeBlockScreenPolicy(raw.blockScreenPolicy),
    focusProfilesPolicy: sanitizeFocusProfilesPolicy(raw.focusProfilesPolicy),
    shieldSuitePolicy: sanitizeShieldSuitePolicy(raw.shieldSuitePolicy),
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
      ...(h.mode ? { mode: h.mode } : {}),
      ...(h.targetType ? { targetType: h.targetType } : {}),
      ...(typeof h.targetValue === 'number' ? { targetValue: Math.max(0, h.targetValue) } : {}),
      ...(typeof h.minTargetValue === 'number' ? { minTargetValue: Math.max(0, h.minTargetValue) } : {}),
      ...(h.targetUnit ? { targetUnit: stripControlChars(h.targetUnit).slice(0, 24) } : {}),
      ...(h.timeOfDay ? { timeOfDay: h.timeOfDay } : {}),
      ...(h.scheduleType ? { scheduleType: h.scheduleType } : {}),
      ...(typeof h.weeklyTarget === 'number' ? { weeklyTarget: Math.max(1, Math.min(7, Math.round(h.weeklyTarget))) } : {}),
      ...(Array.isArray(h.scheduleWeekdays) ? { scheduleWeekdays: h.scheduleWeekdays.slice(0, 7) } : {}),
      ...(typeof h.intervalDays === 'number' ? { intervalDays: Math.max(1, Math.min(90, Math.round(h.intervalDays))) } : {}),
      ...(Array.isArray(h.reminderTimes) ? { reminderTimes: h.reminderTimes.slice(0, 6).map((r) => String(r).slice(0, 8)) } : {}),
      ...(Array.isArray(h.logs) && h.logs.length > 0 ? { logs: h.logs.slice(0, 180) } : {}),
      ...(Array.isArray(h.relapseLogs) && h.relapseLogs.length > 0 ? { relapseLogs: h.relapseLogs.slice(0, 60) } : {}),
      ...(Array.isArray(h.freezeDates) && h.freezeDates.length > 0 ? { freezeDates: h.freezeDates.slice(-60) } : {}),
      ...(Array.isArray(h.subHabits) && h.subHabits.length > 0
        ? { subHabits: normalizeSubHabits(h.subHabits) }
        : {}),
      ...(typeof h.linkedFocusMinutes === 'number' ? { linkedFocusMinutes: Math.max(1, Math.min(240, Math.round(h.linkedFocusMinutes))) } : {}),
      ...(typeof h.autoCompleteOnFocus === 'boolean' ? { autoCompleteOnFocus: h.autoCompleteOnFocus } : {}),
      ...(h.icon ? { icon: stripControlChars(h.icon).slice(0, 32) } : {}),
      ...(h.accentColor ? { accentColor: stripControlChars(h.accentColor).slice(0, 16) } : {}),
      ...(Array.isArray(h.tags) && h.tags.length > 0 ? { tags: normalizeNoteTags(h.tags) } : {}),
      ...(typeof h.sortOrder === 'number' ? { sortOrder: Math.round(h.sortOrder) } : {}),
      ...(typeof h.archived === 'boolean' ? { archived: h.archived } : {}),
    })),
    tasks: (state.tasks ?? []).slice(0, 150).map((t) => ({
      id: t.id.slice(0, 80),
      title: stripControlChars(t.title).slice(0, 160),
      priority: t.priority,
      category: stripControlChars(t.category).slice(0, 40),
      dueTime: t.dueTime.slice(0, 16),
      ...(t.dueDate && /^\d{4}-\d{2}-\d{2}$/.test(t.dueDate) ? { dueDate: t.dueDate } : {}),
      completed: Boolean(t.completed),
      ...(t.parentTaskId ? { parentTaskId: t.parentTaskId.slice(0, 80) } : {}),
      ...(Array.isArray(t.blockedByIds) && t.blockedByIds.length > 0 ? { blockedByIds: t.blockedByIds.slice(0, 10) } : {}),
      ...(typeof t.estimatedMinutes === 'number' ? { estimatedMinutes: Math.max(0, Math.min(1440, Math.round(t.estimatedMinutes))) } : {}),
      ...(typeof t.actualMinutes === 'number' ? { actualMinutes: Math.max(0, Math.min(10000, Math.round(t.actualMinutes))) } : {}),
      ...(t.timeBlockStart ? { timeBlockStart: t.timeBlockStart.slice(0, 8) } : {}),
      ...(t.timeBlockEnd ? { timeBlockEnd: t.timeBlockEnd.slice(0, 8) } : {}),
      ...(t.startDate && /^\d{4}-\d{2}-\d{2}$/.test(t.startDate) ? { startDate: t.startDate } : {}),
      ...(t.recurrenceRule ? { recurrenceRule: t.recurrenceRule } : {}),
      ...(typeof t.recurrenceIntervalDays === 'number' ? { recurrenceIntervalDays: Math.max(1, Math.min(365, Math.round(t.recurrenceIntervalDays))) } : {}),
      ...(t.notesHtml ? { notesHtml: sanitizeRichHtml(t.notesHtml, 6000) } : {}),
      ...(Array.isArray(t.links) && t.links.length > 0
        ? {
            links: t.links
              .filter((l) => isSafeHttpUrl(l.url))
              .slice(0, 10)
              .map((l) => ({ title: stripControlChars(l.title).slice(0, 80), url: l.url.slice(0, 512) })),
          }
        : {}),
      ...(Array.isArray(t.tags) && t.tags.length > 0 ? { tags: normalizeNoteTags(t.tags) } : {}),
      ...(t.energyLevel ? { energyLevel: t.energyLevel } : {}),
      ...(t.contextTag ? { contextTag: stripControlChars(t.contextTag).slice(0, 24) } : {}),
      ...(typeof t.isInbox === 'boolean' ? { isInbox: t.isInbox } : {}),
      ...(t.reminderAtIso ? { reminderAtIso: t.reminderAtIso.slice(0, 32) } : {}),
      ...(t.eisenhowerQuadrant ? { eisenhowerQuadrant: t.eisenhowerQuadrant } : {}),
      ...(t.completedAtIso ? { completedAtIso: t.completedAtIso.slice(0, 32) } : {}),
      ...(typeof t.archived === 'boolean' ? { archived: t.archived } : {}),
      ...(Array.isArray(t.linkedGoalIds) && t.linkedGoalIds.length > 0 ? { linkedGoalIds: t.linkedGoalIds.slice(0, 10) } : {}),
      ...(Array.isArray(t.linkedHabitIds) && t.linkedHabitIds.length > 0 ? { linkedHabitIds: t.linkedHabitIds.slice(0, 10) } : {}),
      ...(Array.isArray(t.linkedNoteIds) && t.linkedNoteIds.length > 0 ? { linkedNoteIds: t.linkedNoteIds.slice(0, 10) } : {}),
      ...(typeof t.sortOrder === 'number' ? { sortOrder: Math.round(t.sortOrder) } : {}),
    })),
    goals: (state.goals ?? []).slice(0, 40).map((g) => {
      const safeBanner = sanitizeCoverBanner(g.coverBanner);
      return {
        id: g.id.slice(0, 80),
        title: stripControlChars(g.title).slice(0, 140),
        category: g.category,
        targetDate: g.targetDate.slice(0, 20),
        whyItMatters: stripControlChars(g.whyItMatters).slice(0, 400),
        milestones: (g.milestones ?? []).slice(0, 30).map((m) => ({
          id: m.id.slice(0, 80),
          title: stripControlChars(m.title).slice(0, 120),
          done: Boolean(m.done),
          ...(typeof m.weight === 'number' ? { weight: Math.max(0.1, Math.min(10, m.weight)) } : {}),
          ...(m.dueDate ? { dueDate: m.dueDate.slice(0, 16) } : {}),
          ...(m.kind ? { kind: m.kind } : {}),
          ...(typeof m.currentValue === 'number' ? { currentValue: Math.max(0, m.currentValue) } : {}),
          ...(typeof m.targetValue === 'number' ? { targetValue: Math.max(0.01, m.targetValue) } : {}),
          ...(m.unit ? { unit: stripControlChars(m.unit).slice(0, 24) } : {}),
        })),
        ...(g.parentGoalId ? { parentGoalId: g.parentGoalId.slice(0, 80) } : {}),
        ...(g.horizon ? { horizon: g.horizon } : {}),
        ...(g.status ? { status: g.status } : {}),
        ...(typeof g.isNorthStar === 'boolean' ? { isNorthStar: g.isNorthStar } : {}),
        ...(safeBanner ? { coverBanner: safeBanner } : {}),
        ...(g.icon ? { icon: stripControlChars(g.icon).slice(0, 32) } : {}),
        ...(g.accentColor ? { accentColor: stripControlChars(g.accentColor).slice(0, 16) } : {}),
        ...(g.woop ? { woop: {
          wish: stripControlChars(g.woop.wish ?? '').slice(0, 240),
          outcome: stripControlChars(g.woop.outcome ?? '').slice(0, 240),
          obstacle: stripControlChars(g.woop.obstacle ?? '').slice(0, 240),
          ifThenPlan: stripControlChars(g.woop.ifThenPlan ?? '').slice(0, 300),
        } } : {}),
        ...(g.rewardNote ? { rewardNote: stripControlChars(g.rewardNote).slice(0, 240) } : {}),
        ...(g.autoRollup ? { autoRollup: g.autoRollup } : {}),
        ...(Array.isArray(g.linkedHabitIds) && g.linkedHabitIds.length > 0 ? { linkedHabitIds: g.linkedHabitIds.slice(0, 20) } : {}),
        ...(Array.isArray(g.linkedTaskIds) && g.linkedTaskIds.length > 0 ? { linkedTaskIds: g.linkedTaskIds.slice(0, 30) } : {}),
        ...(Array.isArray(g.linkedNoteIds) && g.linkedNoteIds.length > 0 ? { linkedNoteIds: g.linkedNoteIds.slice(0, 20) } : {}),
        ...(Array.isArray(g.weeklyCheckIns) && g.weeklyCheckIns.length > 0 ? { weeklyCheckIns: g.weeklyCheckIns.slice(0, 24) } : {}),
        ...(Array.isArray(g.activityLog) && g.activityLog.length > 0 ? { activityLog: g.activityLog.slice(0, 40) } : {}),
        ...(typeof g.checkInWeekday === 'number' ? { checkInWeekday: Math.max(0, Math.min(6, Math.round(g.checkInWeekday))) } : {}),
        ...(typeof g.sortOrder === 'number' ? { sortOrder: Math.round(g.sortOrder) } : {}),
      };
    }),
    notes: (state.notes ?? []).slice(0, 100).map((n, index) => {
      const normalizedTags = normalizeNoteTags(n.tags);
      return {
        id: (typeof n.id === 'string' && n.id.trim() ? n.id.trim() : `note-${index}`).slice(0, 80),
        title: stripControlChars(typeof n.title === 'string' ? n.title : '').slice(0, 160),
        notebook: n.notebook ?? 'Diary',
        fontFamily: n.fontFamily ?? 'sans',
        fontSize: n.fontSize ?? 'base',
        htmlContent: ensureRichHtml(typeof n.htmlContent === 'string' ? n.htmlContent : '', 40_000),
        pinned: Boolean(n.pinned),
        ...(normalizedTags.length > 0 ? { tags: normalizedTags } : {}),
        updatedAt: (typeof n.updatedAt === 'string' ? n.updatedAt : '').slice(0, 40),
      };
    }),
    slipLogs: (state.slipLogs ?? []).slice(0, 100).map((s) => ({
      id: s.id.slice(0, 80),
      date: s.date.slice(0, 32),
      trigger: stripControlChars(s.trigger).slice(0, 120),
      reflection: stripControlChars(s.reflection).slice(0, 600),
      keptBestStreak: Math.max(0, Math.floor(s.keptBestStreak)),
    })),
    ...(Array.isArray(state.habitStacks) ? { habitStacks: state.habitStacks.slice(0, 20) } : {}),
    ...(state.habitSettings ? { habitSettings: state.habitSettings } : {}),
    ...(Array.isArray(state.smartTaskFilters) ? { smartTaskFilters: state.smartTaskFilters.slice(0, 20) } : {}),
    ...(Array.isArray(state.taskTemplates) ? { taskTemplates: state.taskTemplates.slice(0, 30) } : {}),
    ...(typeof state.autoRolloverOverdue === 'boolean' ? { autoRolloverOverdue: state.autoRolloverOverdue } : {}),
    ...(Array.isArray(state.goalTemplates) ? { goalTemplates: state.goalTemplates.slice(0, 20) } : {}),
    ...(Array.isArray(state.northStarGoalIds) ? { northStarGoalIds: state.northStarGoalIds.slice(0, 3) } : {}),
    lastModifiedBy: source,
    updatedAtMs: Math.max(0, Math.floor(nowMs)),
  };
}

function normalizeCloudRichNote(raw: unknown, index: number): RichNote | null {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
  const obj = raw as Record<string, unknown>;
  const id = typeof obj.id === 'string' && obj.id.trim() ? stripControlChars(obj.id.trim()).slice(0, 80) : `note-cloud-${index}`;
  const rawTitle = typeof obj.title === 'string' ? stripControlChars(obj.title).slice(0, 160) : '';
  const notebook: RichNote['notebook'] =
    obj.notebook === 'Diary' ||
    obj.notebook === 'Goals & Vision' ||
    obj.notebook === 'Urge Reflection' ||
    obj.notebook === 'Notes'
      ? obj.notebook
      : 'Diary';
  const fontFamily: RichNote['fontFamily'] =
    obj.fontFamily === 'serif' || obj.fontFamily === 'mono' ? obj.fontFamily : 'sans';
  const fontSize: RichNote['fontSize'] =
    obj.fontSize === 'sm' || obj.fontSize === 'lg' || obj.fontSize === 'xl'
      ? obj.fontSize
      : 'base';
  const rawHtml =
    typeof obj.htmlContent === 'string'
      ? obj.htmlContent
      : typeof obj.body === 'string'
        ? obj.body
        : '';
  const normalizedTags = Array.isArray(obj.tags)
    ? normalizeNoteTags(obj.tags.filter((t): t is string => typeof t === 'string'))
    : [];

  return {
    id,
    title: rawTitle || 'Untitled Entry',
    notebook,
    fontFamily,
    fontSize,
    htmlContent: ensureRichHtml(rawHtml, 40_000),
    pinned: Boolean(obj.pinned),
    ...(normalizedTags.length > 0 ? { tags: normalizedTags } : {}),
    updatedAt: typeof obj.updatedAt === 'string' ? stripControlChars(obj.updatedAt).slice(0, 40) : '',
  };
}

export function applyCloudSelfImprovementToLocal(
  cloud: Record<string, unknown>,
  fallback: SelfImprovementState = createInitialSelfImprovementState()
): SelfImprovementState {
  if (!cloud || typeof cloud !== 'object') return fallback;
  const normalizedNotes = Array.isArray(cloud.notes)
    ? cloud.notes
        .slice(0, 100)
        .map((item, idx) => normalizeCloudRichNote(item, idx))
        .filter((n): n is RichNote => n !== null)
    : fallback.notes;

  const normalizedTasks = Array.isArray(cloud.tasks)
    ? (cloud.tasks as TaskItem[]).slice(0, 150).map((t) => {
        if (!t || typeof t !== 'object') return t;
        return typeof t.notesHtml === 'string'
          ? { ...t, notesHtml: sanitizeRichHtml(t.notesHtml, 6000) }
          : t;
      })
    : fallback.tasks;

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
    habits: Array.isArray(cloud.habits)
      ? (cloud.habits as HabitItem[]).slice(0, 50).map((h) => ({
          ...h,
          ...(Array.isArray(h.subHabits) && h.subHabits.length > 0
            ? { subHabits: normalizeSubHabits(h.subHabits) }
            : {}),
        }))
      : fallback.habits,
    tasks: normalizedTasks,
    goals: Array.isArray(cloud.goals) ? (cloud.goals as GoalItem[]).slice(0, 40) : fallback.goals,
    notes: normalizedNotes,
    slipLogs: Array.isArray(cloud.slipLogs)
      ? (cloud.slipLogs as SlipLogEntry[]).slice(0, 100)
      : fallback.slipLogs,
    habitStacks: Array.isArray(cloud.habitStacks)
      ? (cloud.habitStacks as HabitStack[]).slice(0, 20)
      : fallback.habitStacks,
    habitSettings:
      cloud.habitSettings && typeof cloud.habitSettings === 'object'
        ? (cloud.habitSettings as HabitSettings)
        : fallback.habitSettings,
    smartTaskFilters: Array.isArray(cloud.smartTaskFilters)
      ? (cloud.smartTaskFilters as SmartTaskFilter[]).slice(0, 20)
      : fallback.smartTaskFilters,
    taskTemplates: Array.isArray(cloud.taskTemplates)
      ? (cloud.taskTemplates as TaskTemplate[]).slice(0, 30)
      : fallback.taskTemplates,
    autoRolloverOverdue:
      typeof cloud.autoRolloverOverdue === 'boolean'
        ? cloud.autoRolloverOverdue
        : fallback.autoRolloverOverdue,
    goalTemplates: Array.isArray(cloud.goalTemplates)
      ? (cloud.goalTemplates as GoalTemplate[]).slice(0, 20)
      : fallback.goalTemplates,
    northStarGoalIds: Array.isArray(cloud.northStarGoalIds)
      ? cloud.northStarGoalIds.filter((x): x is string => typeof x === 'string').slice(0, 3)
      : fallback.northStarGoalIds,
  };
}

export function buildSelfImprovementSyncSignature(
  ownerId: string,
  state: SelfImprovementState
): string {
  const normalized = buildCloudSelfImprovementDocument({
    ownerId,
    state,
    source: 'web_simulator',
    nowMs: 0,
  });
  return JSON.stringify(normalized);
}

export function shouldApplyRemoteSelfImprovement(params: {
  remoteUpdatedAtMs: number;
  localUpdatedAtMs: number;
  lastSyncedCloudUpdatedAtMs: number;
  lastPushedUpdatedAtMs: number;
  remoteSignature: string;
  localSignature: string;
}): boolean {
  const {
    remoteUpdatedAtMs,
    localUpdatedAtMs,
    lastSyncedCloudUpdatedAtMs,
    lastPushedUpdatedAtMs,
    remoteSignature,
    localSignature,
  } = params;

  if (remoteUpdatedAtMs > 0 && remoteUpdatedAtMs === lastPushedUpdatedAtMs) {
    return false;
  }
  if (remoteSignature === localSignature) {
    return false;
  }
  const hasUnsyncedLocalEdits = localUpdatedAtMs > lastSyncedCloudUpdatedAtMs;
  if (!hasUnsyncedLocalEdits) {
    return true;
  }
  return remoteUpdatedAtMs > localUpdatedAtMs;
}

export function applyCloudDeviceToKioskState(
  device: LocalDeviceSnapshot,
  baseState: KioskState
): KioskState {
  return {
    ...baseState,
    kioskMode: device.kioskMode,
    singleAppPackage: device.singleAppPackage,
    kioskTitle: device.kioskTitle || baseState.kioskTitle,
    allowedPackages: Array.isArray(device.allowedPackages) ? device.allowedPackages : baseState.allowedPackages,
    allowedDomains: Array.isArray(device.allowedDomains) ? device.allowedDomains : baseState.allowedDomains,
    adminRestrictions: {
      ...baseState.adminRestrictions,
      ...(device.adminRestrictions ?? {}),
    },
    hardwareLocks: {
      ...baseState.hardwareLocks,
      ...(device.hardwareLocks ?? {}),
    },
    blockerShields: {
      ...baseState.blockerShields,
      ...(device.blockerShields ?? {}),
    },
    downtimeSchedule: device.downtimeSchedule ?? baseState.downtimeSchedule,
    appTimeLimits: device.appTimeLimits ?? baseState.appTimeLimits,
    ...(device.appTimerPolicy ? { appTimerPolicy: device.appTimerPolicy } : {}),
    ...(device.allowedSchedulePolicy ? { allowedSchedulePolicy: device.allowedSchedulePolicy } : {}),
    ...(device.blockScreenPolicy ? { blockScreenPolicy: device.blockScreenPolicy } : {}),
    ...(device.focusProfilesPolicy ? { focusProfilesPolicy: device.focusProfilesPolicy } : {}),
    ...(device.shieldSuitePolicy ? { shieldSuitePolicy: device.shieldSuitePolicy } : {}),
    releaseMode: device.releaseMode ?? baseState.releaseMode,
    coolOffDelayMinutes: device.coolOffDelayMinutes ?? baseState.coolOffDelayMinutes,
    vpnDnsEnabled: device.vpnDnsEnabled ?? baseState.vpnDnsEnabled,
    essentialUtilityExemptions: device.essentialUtilityExemptions ?? baseState.essentialUtilityExemptions,
    monochromeLauncher: device.monochromeLauncher ?? baseState.monochromeLauncher,
    trustedWifiSsids: device.trustedWifiSsids ?? baseState.trustedWifiSsids,
  };
}

export function buildRemoteDevicePolicyPatch(params: {
  state: KioskState;
  existingDevice: CloudDeviceDocument;
  source?: ConsoleSourceTag;
  nowMs?: number;
}): CloudDeviceDocument {
  const { state, existingDevice, source = 'pc_web', nowMs = Date.now() } = params;
  const snapshot = buildLocalDeviceSnapshot({
    state,
    deviceId: existingDevice.deviceId,
    deviceLabel: existingDevice.deviceLabel,
    platform: existingDevice.platform,
    isOnline: existingDevice.isOnline,
    adminPinSalt: existingDevice.adminPinSalt,
    adminPinHash: existingDevice.adminPinHash,
    source,
  });

  const { pendingProtectionDisable: _omitPending, updatedAt: _omitTs, ...cleanSnapshot } = snapshot;

  return {
    ...cleanSnapshot,
    ownerId: existingDevice.ownerId,
    lastModifiedBy: source,
    updatedAtMs: Math.max(0, Math.floor(nowMs)),
  };
}

