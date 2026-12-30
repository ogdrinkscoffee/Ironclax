/**
 * Pure domain engine for Ironclax OS Allowed App Timers & Integrity Guardrails.
 *
 * Shared logic contract mirrored in Kotlin (`admin/AppTimerPolicy.kt`) so the
 * Android Device-Owner launcher and the Web Management Console agree identically
 * on custom reset hours, weekday/weekend budgets, continuous session caps with
 * mandatory break cooldowns, shared app group budgets, 5m/1m warning deduplication,
 * monotonic clock rollback detection, fail-closed permission checks, and
 * release-friction loosening gates.
 */

export const MAX_APP_TIMER_RULES = 100;
export const MAX_APP_TIMER_GROUPS = 20;
export const MAX_APPS_PER_TIMER_GROUP = 40;
export const MAX_DAILY_TIMER_MINUTES = 1440;
export const MAX_SESSION_CAP_MINUTES = 240;
export const MAX_BREAK_COOLDOWN_MINUTES = 240;
export const BACKWARDS_CLOCK_TOLERANCE_MS = 120_000;

export const APP_TIMER_WARN_5M_SECONDS = 300;
export const APP_TIMER_WARN_1M_SECONDS = 60;

export interface AppTimerRule {
  enabled: boolean;
  weekdayLimitMinutes: number;
  weekendLimitMinutes: number;
  sessionCapMinutes: number;
  breakCooldownMinutes: number;
  warnAt5Min: boolean;
  warnAt1Min: boolean;
}

export interface AppTimerGroup {
  id: string;
  name: string;
  packages: string[];
  weekdayLimitMinutes: number;
  weekendLimitMinutes: number;
  sessionCapMinutes: number;
  breakCooldownMinutes: number;
}

export interface AppTimerIntegrityConfig {
  failClosedWithoutUsageStats: boolean;
  failClosedWithoutAccessibility: boolean;
  enforceReleaseFriction: boolean;
  resuspendOnUpdateAndBoot: boolean;
}

export interface AppTimerPolicy {
  resetHour: number;
  rules: Record<string, AppTimerRule>;
  groups: AppTimerGroup[];
  integrity: AppTimerIntegrityConfig;
}

export type AppTimerBlockReason =
  | 'none'
  | 'daily_limit'
  | 'group_limit'
  | 'session_break'
  | 'group_break'
  | 'missing_usage_stats'
  | 'missing_accessibility'
  | 'clock_tamper';

export type AppTimerWarningLevel = 'none' | '5m' | '1m';

export interface AppTimerRuntimeState {
  dayKey: string;
  dailyUsageSeconds: Record<string, number>;
  sessionUsageSeconds: Record<string, number>;
  groupSessionUsageSeconds: Record<string, number>;
  breakUntilWallMs: Record<string, number>;
  groupBreakUntilWallMs: Record<string, number>;
  warningsSent5m: string[];
  warningsSent1m: string[];
  lastAnchorWallMs: number;
  lastAnchorElapsedMs: number;
  clockTamperActive: boolean;
}

export interface AppTimerEvaluation {
  packageName: string;
  hasTimer: boolean;
  exempt: boolean;
  blocked: boolean;
  shouldSuspend: boolean;
  reason: AppTimerBlockReason;
  remainingSeconds: number;
  dailyUsedSeconds: number;
  dailyLimitSeconds: number;
  sessionUsedSeconds: number;
  sessionCapSeconds: number;
  breakRemainingSeconds: number;
  resetAtMs: number;
  groupId: string | null;
  groupName: string | null;
  groupUsedSeconds: number;
  groupLimitSeconds: number;
  warningLevel: AppTimerWarningLevel;
}

export interface AppTimerEditTransition {
  allowedImmediately: boolean;
  requiresReleaseGate: boolean;
  looseningReasons: string[];
}

export interface ClockIntegrityResult {
  tamperDetected: boolean;
  driftMs: number;
}

export const DEFAULT_APP_TIMER_INTEGRITY: AppTimerIntegrityConfig = {
  failClosedWithoutUsageStats: true,
  failClosedWithoutAccessibility: true,
  enforceReleaseFriction: true,
  resuspendOnUpdateAndBoot: true,
};

export const DEFAULT_APP_TIMER_POLICY: AppTimerPolicy = {
  resetHour: 0,
  rules: {},
  groups: [],
  integrity: { ...DEFAULT_APP_TIMER_INTEGRITY },
};

const PACKAGE_NAME_RE = /^[a-zA-Z0-9._-]{2,160}$/;

function clampInt(raw: unknown, min: number, max: number, fallback: number): number {
  const num = typeof raw === 'number' ? raw : Number(raw);
  if (!Number.isFinite(num)) return fallback;
  return Math.max(min, Math.min(max, Math.floor(num)));
}

function sanitizePackageId(raw: unknown): string | null {
  if (typeof raw !== 'string') return null;
  const trimmed = raw.trim();
  if (!PACKAGE_NAME_RE.test(trimmed)) return null;
  return trimmed;
}

export function sanitizeAppTimerRule(raw: unknown): AppTimerRule {
  const obj = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {};
  const sessionCapMinutes = clampInt(obj.sessionCapMinutes, 0, MAX_SESSION_CAP_MINUTES, 0);
  const breakCooldownMinutes = clampInt(
    obj.breakCooldownMinutes,
    0,
    MAX_BREAK_COOLDOWN_MINUTES,
    sessionCapMinutes > 0 ? 10 : 0
  );
  return {
    enabled: obj.enabled !== false,
    weekdayLimitMinutes: clampInt(obj.weekdayLimitMinutes, 0, MAX_DAILY_TIMER_MINUTES, 0),
    weekendLimitMinutes: clampInt(obj.weekendLimitMinutes, 0, MAX_DAILY_TIMER_MINUTES, 0),
    sessionCapMinutes,
    breakCooldownMinutes,
    warnAt5Min: obj.warnAt5Min !== false,
    warnAt1Min: obj.warnAt1Min !== false,
  };
}

export function sanitizeAppTimerGroup(raw: unknown, index = 0): AppTimerGroup | null {
  if (!raw || typeof raw !== 'object') return null;
  const obj = raw as Record<string, unknown>;
  const name = typeof obj.name === 'string' ? obj.name.trim().slice(0, 40) : '';
  if (!name) return null;
  const rawId = typeof obj.id === 'string' ? obj.id.trim() : `group_${index + 1}`;
  const id = rawId.replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 64) || `group_${index + 1}`;
  const pkgsRaw = Array.isArray(obj.packages) ? obj.packages : [];
  const pkgs: string[] = [];
  const seen = new Set<string>();
  for (const item of pkgsRaw) {
    const clean = sanitizePackageId(item);
    if (clean && !seen.has(clean)) {
      seen.add(clean);
      pkgs.push(clean);
      if (pkgs.length >= MAX_APPS_PER_TIMER_GROUP) break;
    }
  }
  const sessionCapMinutes = clampInt(obj.sessionCapMinutes, 0, MAX_SESSION_CAP_MINUTES, 0);
  const breakCooldownMinutes = clampInt(
    obj.breakCooldownMinutes,
    0,
    MAX_BREAK_COOLDOWN_MINUTES,
    sessionCapMinutes > 0 ? 10 : 0
  );
  return {
    id,
    name,
    packages: pkgs,
    weekdayLimitMinutes: clampInt(obj.weekdayLimitMinutes, 0, MAX_DAILY_TIMER_MINUTES, 0),
    weekendLimitMinutes: clampInt(obj.weekendLimitMinutes, 0, MAX_DAILY_TIMER_MINUTES, 0),
    sessionCapMinutes,
    breakCooldownMinutes,
  };
}

export function sanitizeAppTimerPolicy(raw: unknown, fallbackLimits?: Record<string, number>): AppTimerPolicy {
  const obj = raw && typeof raw === 'object' ? (raw as Record<string, unknown>) : {};
  const resetHour = clampInt(obj.resetHour, 0, 23, 0);
  const rules: Record<string, AppTimerRule> = {};
  if (obj.rules && typeof obj.rules === 'object' && !Array.isArray(obj.rules)) {
    const entries = Object.entries(obj.rules as Record<string, unknown>);
    for (const [k, v] of entries) {
      if (Object.keys(rules).length >= MAX_APP_TIMER_RULES) break;
      const pkg = sanitizePackageId(k);
      if (!pkg) continue;
      rules[pkg] = sanitizeAppTimerRule(v);
    }
  } else if (fallbackLimits && typeof fallbackLimits === 'object') {
    for (const [k, mins] of Object.entries(fallbackLimits)) {
      if (Object.keys(rules).length >= MAX_APP_TIMER_RULES) break;
      const pkg = sanitizePackageId(k);
      const clamped = clampInt(mins, 0, MAX_DAILY_TIMER_MINUTES, 0);
      if (!pkg || clamped <= 0) continue;
      rules[pkg] = {
        enabled: true,
        weekdayLimitMinutes: clamped,
        weekendLimitMinutes: clamped,
        sessionCapMinutes: 0,
        breakCooldownMinutes: 0,
        warnAt5Min: true,
        warnAt1Min: true,
      };
    }
  }

  const groups: AppTimerGroup[] = [];
  const seenGroupIds = new Set<string>();
  if (Array.isArray(obj.groups)) {
    for (let i = 0; i < obj.groups.length && groups.length < MAX_APP_TIMER_GROUPS; i += 1) {
      const sanitized = sanitizeAppTimerGroup(obj.groups[i], i);
      if (sanitized && !seenGroupIds.has(sanitized.id)) {
        seenGroupIds.add(sanitized.id);
        groups.push(sanitized);
      }
    }
  }

  const intObj =
    obj.integrity && typeof obj.integrity === 'object' && !Array.isArray(obj.integrity)
      ? (obj.integrity as Record<string, unknown>)
      : {};
  const integrity: AppTimerIntegrityConfig = {
    failClosedWithoutUsageStats: intObj.failClosedWithoutUsageStats !== false,
    failClosedWithoutAccessibility: intObj.failClosedWithoutAccessibility !== false,
    enforceReleaseFriction: intObj.enforceReleaseFriction !== false,
    resuspendOnUpdateAndBoot: intObj.resuspendOnUpdateAndBoot !== false,
  };

  return { resetHour, rules, groups, integrity };
}

export function computeTimerDayKey(nowMs: number, resetHour = 0): string {
  const safeReset = clampInt(resetHour, 0, 23, 0);
  const shifted = new Date(nowMs - safeReset * 3_600_000);
  const y = shifted.getFullYear();
  const m = String(shifted.getMonth() + 1).padStart(2, '0');
  const d = String(shifted.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function isWeekendTimerDay(nowMs: number, resetHour = 0): boolean {
  const safeReset = clampInt(resetHour, 0, 23, 0);
  const shifted = new Date(nowMs - safeReset * 3_600_000);
  const day = shifted.getDay();
  return day === 0 || day === 6;
}

export function computeNextResetEpochMs(nowMs: number, resetHour = 0): number {
  const safeReset = clampInt(resetHour, 0, 23, 0);
  const d = new Date(nowMs);
  d.setHours(safeReset, 0, 0, 0);
  if (d.getTime() <= nowMs) {
    d.setDate(d.getDate() + 1);
    d.setHours(safeReset, 0, 0, 0);
  }
  return d.getTime();
}

export function effectiveDailyLimitMinutes(
  rule: { weekdayLimitMinutes: number; weekendLimitMinutes: number },
  nowMs: number,
  resetHour = 0
): number {
  return isWeekendTimerDay(nowMs, resetHour)
    ? Math.max(0, rule.weekendLimitMinutes)
    : Math.max(0, rule.weekdayLimitMinutes);
}

export function ruleHasActiveConstraint(rule: AppTimerRule | undefined): boolean {
  if (!rule || !rule.enabled) return false;
  return rule.weekdayLimitMinutes > 0 || rule.weekendLimitMinutes > 0 || rule.sessionCapMinutes > 0;
}

export function groupHasActiveConstraint(group: AppTimerGroup | undefined): boolean {
  if (!group || group.packages.length === 0) return false;
  return group.weekdayLimitMinutes > 0 || group.weekendLimitMinutes > 0 || group.sessionCapMinutes > 0;
}

export function deriveLegacyAppTimeLimits(policy: AppTimerPolicy, nowMs = Date.now()): Record<string, number> {
  const out: Record<string, number> = {};
  for (const [pkg, rule] of Object.entries(policy.rules)) {
    if (!rule.enabled) continue;
    const mins = effectiveDailyLimitMinutes(rule, nowMs, policy.resetHour);
    if (mins > 0) out[pkg] = mins;
  }
  return out;
}

export function createEmptyTimerRuntimeState(
  nowMs: number,
  resetHour = 0,
  nowElapsedMs = 0
): AppTimerRuntimeState {
  return {
    dayKey: computeTimerDayKey(nowMs, resetHour),
    dailyUsageSeconds: {},
    sessionUsageSeconds: {},
    groupSessionUsageSeconds: {},
    breakUntilWallMs: {},
    groupBreakUntilWallMs: {},
    warningsSent5m: [],
    warningsSent1m: [],
    lastAnchorWallMs: nowMs,
    lastAnchorElapsedMs: nowElapsedMs,
    clockTamperActive: false,
  };
}

export function evaluateClockIntegrity(
  previousWallMs: number,
  previousElapsedMs: number,
  currentWallMs: number,
  currentElapsedMs: number
): ClockIntegrityResult {
  if (previousWallMs <= 0 || previousElapsedMs <= 0 || currentElapsedMs < previousElapsedMs) {
    return { tamperDetected: false, driftMs: 0 };
  }
  const expectedMinWallMs = previousWallMs + (currentElapsedMs - previousElapsedMs) - BACKWARDS_CLOCK_TOLERANCE_MS;
  if (currentWallMs < expectedMinWallMs) {
    return { tamperDetected: true, driftMs: expectedMinWallMs - currentWallMs };
  }
  return { tamperDetected: false, driftMs: 0 };
}

export function rolloverTimerRuntimeIfNeeded(
  runtime: AppTimerRuntimeState,
  nowMs: number,
  resetHour = 0
): AppTimerRuntimeState {
  const currentKey = computeTimerDayKey(nowMs, resetHour);
  if (runtime.dayKey === currentKey) return runtime;
  return {
    dayKey: currentKey,
    dailyUsageSeconds: {},
    sessionUsageSeconds: {},
    groupSessionUsageSeconds: {},
    breakUntilWallMs: {},
    groupBreakUntilWallMs: {},
    warningsSent5m: [],
    warningsSent1m: [],
    lastAnchorWallMs: runtime.lastAnchorWallMs,
    lastAnchorElapsedMs: runtime.lastAnchorElapsedMs,
    clockTamperActive: runtime.clockTamperActive,
  };
}

export function findGroupsForPackage(policy: AppTimerPolicy, packageName: string): AppTimerGroup[] {
  return policy.groups.filter((g) => groupHasActiveConstraint(g) && g.packages.includes(packageName));
}

export function isPackageTimed(policy: AppTimerPolicy, packageName: string): boolean {
  return ruleHasActiveConstraint(policy.rules[packageName]) || findGroupsForPackage(policy, packageName).length > 0;
}

export function evaluateAppTimerStatus(params: {
  policy: AppTimerPolicy;
  runtime: AppTimerRuntimeState;
  packageName: string;
  nowMs: number;
  exemptPackages?: Set<string>;
  usageStatsGranted?: boolean;
  accessibilityEnabled?: boolean;
}): AppTimerEvaluation {
  const {
    policy,
    runtime,
    packageName,
    nowMs,
    exemptPackages = new Set<string>(),
    usageStatsGranted = true,
    accessibilityEnabled = true,
  } = params;

  const resetAtMs = computeNextResetEpochMs(nowMs, policy.resetHour);
  const exempt = exemptPackages.has(packageName);
  const rule = policy.rules[packageName];
  const ruleActive = ruleHasActiveConstraint(rule);
  const activeGroups = findGroupsForPackage(policy, packageName);
  const hasTimer = ruleActive || activeGroups.length > 0;

  const dailyUsed = Math.max(0, runtime.dailyUsageSeconds[packageName] ?? 0);
  const dailyLimit = ruleActive && rule ? effectiveDailyLimitMinutes(rule, nowMs, policy.resetHour) * 60 : 0;
  const sessionUsed = Math.max(0, runtime.sessionUsageSeconds[packageName] ?? 0);
  const sessionCap = ruleActive && rule ? Math.max(0, rule.sessionCapMinutes * 60) : 0;

  if (exempt || !hasTimer) {
    return {
      packageName,
      hasTimer,
      exempt,
      blocked: false,
      shouldSuspend: false,
      reason: 'none',
      remainingSeconds: Number.MAX_SAFE_INTEGER,
      dailyUsedSeconds: dailyUsed,
      dailyLimitSeconds: dailyLimit,
      sessionUsedSeconds: sessionUsed,
      sessionCapSeconds: sessionCap,
      breakRemainingSeconds: 0,
      resetAtMs,
      groupId: activeGroups[0]?.id ?? null,
      groupName: activeGroups[0]?.name ?? null,
      groupUsedSeconds: 0,
      groupLimitSeconds: 0,
      warningLevel: 'none',
    };
  }

  const failClosed = (reason: AppTimerBlockReason): AppTimerEvaluation => ({
    packageName,
    hasTimer: true,
    exempt: false,
    blocked: true,
    shouldSuspend: true,
    reason,
    remainingSeconds: 0,
    dailyUsedSeconds: dailyUsed,
    dailyLimitSeconds: dailyLimit,
    sessionUsedSeconds: sessionUsed,
    sessionCapSeconds: sessionCap,
    breakRemainingSeconds: 0,
    resetAtMs,
    groupId: activeGroups[0]?.id ?? null,
    groupName: activeGroups[0]?.name ?? null,
    groupUsedSeconds: 0,
    groupLimitSeconds: 0,
    warningLevel: 'none',
  });

  if (runtime.clockTamperActive) return failClosed('clock_tamper');
  if (policy.integrity.failClosedWithoutUsageStats && !usageStatsGranted) return failClosed('missing_usage_stats');
  if (policy.integrity.failClosedWithoutAccessibility && !accessibilityEnabled) return failClosed('missing_accessibility');

  let minRemaining = Number.MAX_SAFE_INTEGER;
  let blockReason: AppTimerBlockReason = 'none';
  let breakRemaining = 0;
  let groupId: string | null = activeGroups[0]?.id ?? null;
  let groupName: string | null = activeGroups[0]?.name ?? null;
  let groupUsed = 0;
  let groupLimit = 0;

  const appBreakUntil = runtime.breakUntilWallMs[packageName] ?? 0;
  if (appBreakUntil > nowMs) {
    breakRemaining = Math.ceil((appBreakUntil - nowMs) / 1000);
    blockReason = 'session_break';
    minRemaining = 0;
  }

  for (const g of activeGroups) {
    const gBreakUntil = runtime.groupBreakUntilWallMs[g.id] ?? 0;
    if (gBreakUntil > nowMs) {
      const rem = Math.ceil((gBreakUntil - nowMs) / 1000);
      if (rem > breakRemaining) breakRemaining = rem;
      if (blockReason === 'none' || blockReason === 'session_break') {
        blockReason = 'group_break';
        groupId = g.id;
        groupName = g.name;
      }
      minRemaining = 0;
    }
  }

  if (ruleActive && dailyLimit > 0) {
    const rem = Math.max(0, dailyLimit - dailyUsed);
    if (rem === 0) {
      blockReason = 'daily_limit';
      minRemaining = 0;
    } else {
      minRemaining = Math.min(minRemaining, rem);
    }
  }

  for (const g of activeGroups) {
    const gLimitSec = effectiveDailyLimitMinutes(g, nowMs, policy.resetHour) * 60;
    const gUsedSec = g.packages.reduce((sum, p) => sum + Math.max(0, runtime.dailyUsageSeconds[p] ?? 0), 0);
    if (g.id === groupId || groupLimit === 0) {
      groupUsed = gUsedSec;
      groupLimit = gLimitSec;
    }
    if (gLimitSec > 0) {
      const gRem = Math.max(0, gLimitSec - gUsedSec);
      if (gRem === 0 && blockReason !== 'daily_limit') {
        blockReason = 'group_limit';
        groupId = g.id;
        groupName = g.name;
        groupUsed = gUsedSec;
        groupLimit = gLimitSec;
        minRemaining = 0;
      } else {
        minRemaining = Math.min(minRemaining, gRem);
      }
    }
  }

  if (ruleActive && sessionCap > 0 && rule) {
    const sessRem = Math.max(0, sessionCap - sessionUsed);
    minRemaining = Math.min(minRemaining, sessRem);
    if (sessRem === 0 && blockReason === 'none') {
      blockReason = 'session_break';
      breakRemaining = Math.max(1, rule.breakCooldownMinutes > 0 ? rule.breakCooldownMinutes : 1) * 60;
    }
  }

  for (const g of activeGroups) {
    if (g.sessionCapMinutes > 0) {
      const gCap = g.sessionCapMinutes * 60;
      const gSessUsed = Math.max(0, runtime.groupSessionUsageSeconds[g.id] ?? 0);
      const gRem = Math.max(0, gCap - gSessUsed);
      minRemaining = Math.min(minRemaining, gRem);
      if (gRem === 0 && blockReason === 'none') {
        blockReason = 'group_break';
        groupId = g.id;
        groupName = g.name;
        breakRemaining = Math.max(1, g.breakCooldownMinutes > 0 ? g.breakCooldownMinutes : 1) * 60;
      }
    }
  }

  const blocked = blockReason !== 'none';
  let warningLevel: AppTimerWarningLevel = 'none';
  if (!blocked && minRemaining < Number.MAX_SAFE_INTEGER && minRemaining > 0) {
    const allow5 = !ruleActive || !rule || rule.warnAt5Min;
    const allow1 = !ruleActive || !rule || rule.warnAt1Min;
    if (allow1 && minRemaining <= APP_TIMER_WARN_1M_SECONDS) {
      warningLevel = '1m';
    } else if (allow5 && minRemaining <= APP_TIMER_WARN_5M_SECONDS) {
      warningLevel = '5m';
    }
  }

  return {
    packageName,
    hasTimer: true,
    exempt: false,
    blocked,
    shouldSuspend: blocked,
    reason: blockReason,
    remainingSeconds: blocked ? 0 : minRemaining === Number.MAX_SAFE_INTEGER ? 0 : minRemaining,
    dailyUsedSeconds: dailyUsed,
    dailyLimitSeconds: dailyLimit,
    sessionUsedSeconds: sessionUsed,
    sessionCapSeconds: sessionCap,
    breakRemainingSeconds: breakRemaining,
    resetAtMs,
    groupId,
    groupName,
    groupUsedSeconds: groupUsed,
    groupLimitSeconds: groupLimit,
    warningLevel,
  };
}

export interface AdvanceTickResult {
  runtime: AppTimerRuntimeState;
  evaluation: AppTimerEvaluation;
  emittedWarning: AppTimerWarningLevel;
  tamperDetected: boolean;
}

export function advanceAppTimerTick(params: {
  policy: AppTimerPolicy;
  runtime: AppTimerRuntimeState;
  packageName: string;
  deltaSeconds: number;
  nowWallMs: number;
  nowElapsedMs: number;
  exemptPackages?: Set<string>;
  usageStatsGranted?: boolean;
  accessibilityEnabled?: boolean;
}): AdvanceTickResult {
  const {
    policy,
    packageName,
    deltaSeconds,
    nowWallMs,
    nowElapsedMs,
    exemptPackages = new Set<string>(),
    usageStatsGranted = true,
    accessibilityEnabled = true,
  } = params;

  const rolled = rolloverTimerRuntimeIfNeeded(params.runtime, nowWallMs, policy.resetHour);
  const clockCheck = evaluateClockIntegrity(
    rolled.lastAnchorWallMs,
    rolled.lastAnchorElapsedMs,
    nowWallMs,
    nowElapsedMs
  );
  const tamperDetected = clockCheck.tamperDetected;
  const safeDelta = Math.max(0, Math.min(86_400, Math.floor(deltaSeconds)));

  const next: AppTimerRuntimeState = {
    ...rolled,
    dailyUsageSeconds: { ...rolled.dailyUsageSeconds },
    sessionUsageSeconds: { ...rolled.sessionUsageSeconds },
    groupSessionUsageSeconds: { ...rolled.groupSessionUsageSeconds },
    breakUntilWallMs: { ...rolled.breakUntilWallMs },
    groupBreakUntilWallMs: { ...rolled.groupBreakUntilWallMs },
    warningsSent5m: [...rolled.warningsSent5m],
    warningsSent1m: [...rolled.warningsSent1m],
    lastAnchorWallMs: nowWallMs,
    lastAnchorElapsedMs: nowElapsedMs,
    clockTamperActive: rolled.clockTamperActive || tamperDetected,
  };

  if (!exemptPackages.has(packageName) && safeDelta > 0 && isPackageTimed(policy, packageName)) {
    next.dailyUsageSeconds[packageName] = Math.min(
      86_400,
      (next.dailyUsageSeconds[packageName] ?? 0) + safeDelta
    );
    next.sessionUsageSeconds[packageName] = Math.min(
      86_400,
      (next.sessionUsageSeconds[packageName] ?? 0) + safeDelta
    );

    const rule = policy.rules[packageName];
    if (rule && ruleHasActiveConstraint(rule) && rule.sessionCapMinutes > 0) {
      const capSec = rule.sessionCapMinutes * 60;
      if ((next.sessionUsageSeconds[packageName] ?? 0) >= capSec) {
        const cooldownMins = rule.breakCooldownMinutes > 0 ? rule.breakCooldownMinutes : 1;
        next.breakUntilWallMs[packageName] = nowWallMs + cooldownMins * 60_000;
        next.sessionUsageSeconds[packageName] = 0;
      }
    }

    for (const g of findGroupsForPackage(policy, packageName)) {
      next.groupSessionUsageSeconds[g.id] = Math.min(
        86_400,
        (next.groupSessionUsageSeconds[g.id] ?? 0) + safeDelta
      );
      if (g.sessionCapMinutes > 0 && (next.groupSessionUsageSeconds[g.id] ?? 0) >= g.sessionCapMinutes * 60) {
        const cooldownMins = g.breakCooldownMinutes > 0 ? g.breakCooldownMinutes : 1;
        next.groupBreakUntilWallMs[g.id] = nowWallMs + cooldownMins * 60_000;
        next.groupSessionUsageSeconds[g.id] = 0;
      }
    }
  }

  const evaluation = evaluateAppTimerStatus({
    policy,
    runtime: next,
    packageName,
    nowMs: nowWallMs,
    exemptPackages,
    usageStatsGranted,
    accessibilityEnabled,
  });

  let emittedWarning: AppTimerWarningLevel = 'none';
  if (!evaluation.blocked && evaluation.warningLevel !== 'none') {
    const key = `${next.dayKey}:${packageName}:${evaluation.warningLevel}`;
    if (evaluation.warningLevel === '1m' && !next.warningsSent1m.includes(key)) {
      next.warningsSent1m.push(key);
      emittedWarning = '1m';
    } else if (evaluation.warningLevel === '5m' && !next.warningsSent5m.includes(key)) {
      next.warningsSent5m.push(key);
      emittedWarning = '5m';
    }
  }

  return { runtime: next, evaluation, emittedWarning, tamperDetected };
}

export function decideTimerEditTransition(
  prev: AppTimerPolicy,
  next: AppTimerPolicy,
  kioskActive: boolean,
  frictionActive: boolean
): AppTimerEditTransition {
  if (!kioskActive || !frictionActive || !prev.integrity.enforceReleaseFriction) {
    return { allowedImmediately: true, requiresReleaseGate: false, looseningReasons: [] };
  }
  const reasons: string[] = [];
  if (next.resetHour !== prev.resetHour) reasons.push('reset_hour_changed');
  if (prev.integrity.failClosedWithoutUsageStats && !next.integrity.failClosedWithoutUsageStats) {
    reasons.push('usage_stats_guard_disabled');
  }
  if (prev.integrity.failClosedWithoutAccessibility && !next.integrity.failClosedWithoutAccessibility) {
    reasons.push('accessibility_guard_disabled');
  }
  if (prev.integrity.enforceReleaseFriction && !next.integrity.enforceReleaseFriction) {
    reasons.push('release_friction_guard_disabled');
  }
  if (prev.integrity.resuspendOnUpdateAndBoot && !next.integrity.resuspendOnUpdateAndBoot) {
    reasons.push('resuspend_guard_disabled');
  }

  for (const [pkg, pr] of Object.entries(prev.rules)) {
    if (!ruleHasActiveConstraint(pr)) continue;
    const nr = next.rules[pkg];
    if (!nr || !nr.enabled) {
      reasons.push(`rule_removed:${pkg}`);
      continue;
    }
    if (pr.weekdayLimitMinutes > 0 && (nr.weekdayLimitMinutes === 0 || nr.weekdayLimitMinutes > pr.weekdayLimitMinutes)) {
      reasons.push(`weekday_limit_raised:${pkg}`);
    }
    if (pr.weekendLimitMinutes > 0 && (nr.weekendLimitMinutes === 0 || nr.weekendLimitMinutes > pr.weekendLimitMinutes)) {
      reasons.push(`weekend_limit_raised:${pkg}`);
    }
    if (pr.sessionCapMinutes > 0 && (nr.sessionCapMinutes === 0 || nr.sessionCapMinutes > pr.sessionCapMinutes)) {
      reasons.push(`session_cap_raised:${pkg}`);
    }
    if (pr.breakCooldownMinutes > 0 && nr.breakCooldownMinutes < pr.breakCooldownMinutes) {
      reasons.push(`break_shortened:${pkg}`);
    }
  }

  for (const pg of prev.groups) {
    if (!groupHasActiveConstraint(pg)) continue;
    const ng = next.groups.find((g) => g.id === pg.id);
    if (!ng) {
      reasons.push(`group_removed:${pg.name}`);
      continue;
    }
    if (pg.packages.some((p) => !ng.packages.includes(p))) reasons.push(`group_app_removed:${pg.name}`);
    if (pg.weekdayLimitMinutes > 0 && (ng.weekdayLimitMinutes === 0 || ng.weekdayLimitMinutes > pg.weekdayLimitMinutes)) {
      reasons.push(`group_weekday_raised:${pg.name}`);
    }
    if (pg.weekendLimitMinutes > 0 && (ng.weekendLimitMinutes === 0 || ng.weekendLimitMinutes > pg.weekendLimitMinutes)) {
      reasons.push(`group_weekend_raised:${pg.name}`);
    }
    if (pg.sessionCapMinutes > 0 && (ng.sessionCapMinutes === 0 || ng.sessionCapMinutes > pg.sessionCapMinutes)) {
      reasons.push(`group_session_raised:${pg.name}`);
    }
    if (pg.breakCooldownMinutes > 0 && ng.breakCooldownMinutes < pg.breakCooldownMinutes) {
      reasons.push(`group_break_shortened:${pg.name}`);
    }
  }

  return reasons.length > 0
    ? { allowedImmediately: false, requiresReleaseGate: true, looseningReasons: reasons }
    : { allowedImmediately: true, requiresReleaseGate: false, looseningReasons: [] };
}

export function formatTimerRemainingCompact(seconds: number): string {
  const safe = Math.max(0, Math.floor(seconds));
  if (safe === 0) return '0m';
  if (safe < 60) return `${safe}s`;
  const totalMins = Math.ceil(safe / 60);
  const h = Math.floor(totalMins / 60);
  const m = totalMins % 60;
  if (h === 0) return `${m}m`;
  if (m === 0) return `${h}h`;
  return `${h}h ${m}m`;
}

export function formatResetHourLabel(hour: number): string {
  const h = clampInt(hour, 0, 23, 0);
  if (h === 0) return '12:00 AM';
  if (h === 12) return '12:00 PM';
  if (h < 12) return `${h}:00 AM`;
  return `${h - 12}:00 PM`;
}
