import { AppTimerPolicy, sanitizeAppTimerPolicy } from './appTimerEngine';
import {
  AllowedSchedulePolicy,
  BlockScreenPolicy,
  FocusProfilesPolicy,
  ShieldSuitePolicy,
  sanitizeAllowedSchedulePolicy,
  sanitizeBlockScreenPolicy,
  sanitizeFocusProfilesPolicy,
  sanitizeShieldSuitePolicy,
} from './guardSuiteEngine';
import {
  AuditEventEntry,
  BlockerShieldPolicies,
  COOL_OFF_DELAY_OPTIONS,
  CoolOffDelayMinutes,
  DEFAULT_ADMIN_RESTRICTIONS,
  DEFAULT_BLOCKER_SHIELDS,
  DEFAULT_DOWNTIME_SCHEDULE,
  DEFAULT_HARDWARE_LOCKS,
  DailyUsageStat,
  DowntimeSchedule,
  HardwareLockPolicies,
  KioskOperationMode,
  KioskState,
  MAX_DAILY_APP_LIMIT_MINUTES,
  PendingProtectionDisable,
  ReleaseFrictionMode,
  RestrictionKey,
  getLocalDateIso,
  normalizeDailyUsageHistory,
  sumAppUsageSeconds,
  upsertDailyUsageHistory,
} from './kioskEngine';

export type ConsoleSourceTag = 'mobile_app' | 'web_simulator' | 'pc_web';

export interface LocalDeviceSnapshot {
  deviceId: string;
  deviceLabel: string;
  platform: 'android' | 'web_simulator';
  isOnline: boolean;
  isDeviceOwner: boolean;
  kioskMode: KioskOperationMode;
  singleAppPackage: string;
  kioskTitle: string;
  activeScreen: string;
  lockTaskActive: boolean;
  adminPinSalt: string;
  adminPinHash: string;
  allowedPackages: string[];
  protectedPackages?: string[];
  allowedDomains: string[];
  adminRestrictions?: Record<RestrictionKey, boolean>;
  hardwareLocks: HardwareLockPolicies;
  blockerShields: BlockerShieldPolicies;
  appTimeLimits: Record<string, number>;
  appTimerPolicy?: AppTimerPolicy;
  allowedSchedulePolicy?: AllowedSchedulePolicy;
  blockScreenPolicy?: BlockScreenPolicy;
  focusProfilesPolicy?: FocusProfilesPolicy;
  shieldSuitePolicy?: ShieldSuitePolicy;
  appUsageSeconds: Record<string, number>;
  downtimeSchedule: DowntimeSchedule;
  focusBlockUntilMs: number;
  panicLockUntilMs: number;
  panicCount: number;
  blockedAttemptsToday: number;
  tamperWarningsCount: number;
  tamperEscalationTier: 0 | 1 | 2;
  pinLockedUntilMs: number;
  releaseMode?: ReleaseFrictionMode;
  coolOffDelayMinutes?: CoolOffDelayMinutes;
  pendingProtectionDisable?: PendingProtectionDisable | null;
  vpnDnsEnabled?: boolean;
  essentialUtilityExemptions?: boolean;
  monochromeLauncher?: boolean;
  trustedWifiSsids?: string[];
  partnerCoSignCodeHash?: string;
  lastHeartbeatMs?: number;
  auditEvents?: AuditEventEntry[];
  dailyUsageHistory?: DailyUsageStat[];
  lastModifiedBy: ConsoleSourceTag;
  updatedAt?: unknown;
}

const VALID_HEX64_REGEX = /^[a-f0-9]{64}$/;

export function generatePinSalt(byteLength = 16): string {
  const bytes = new Uint8Array(byteLength);
  if (typeof globalThis.crypto?.getRandomValues !== 'function') {
    throw new Error('Cryptographically secure random number generator is unavailable.');
  }
  globalThis.crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

/**
 * Android's stored salt is hex text; hashing uses the raw 16 bytes it encodes.
 * Mirrors KioskPreferences.hexToBytes(): invalid chunks are skipped, not thrown.
 */
function saltHexToBytes(salt: string): Uint8Array {
  const chunks = salt.trim().match(/.{1,2}/g) ?? [];
  const bytes: number[] = [];
  for (const chunk of chunks) {
    if (!/^[0-9a-fA-F]{1,2}$/.test(chunk)) continue;
    bytes.push(Number.parseInt(chunk, 16) & 0xff);
  }
  return new Uint8Array(bytes);
}

/**
 * Matches Android KioskPreferences / PinHash.digest(): SHA-256 over the raw salt
 * bytes followed by the UTF-8 PIN bytes (no separator).
 */
export async function hashPinWithSalt(pin: string, salt: string): Promise<string> {
  const saltBytes = saltHexToBytes(salt);
  const pinBytes = new TextEncoder().encode(pin);
  const input = new Uint8Array(saltBytes.length + pinBytes.length);
  input.set(saltBytes, 0);
  input.set(pinBytes, saltBytes.length);

  if (typeof globalThis.crypto?.subtle?.digest === 'function') {
    const digest = await globalThis.crypto.subtle.digest('SHA-256', input);
    return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('');
  }
  const { createHash } = await import('node:crypto');
  return createHash('sha256').update(input).digest('hex');
}

export async function verifyAdminPasscodeHash(
  candidatePin: string,
  salt: string,
  expectedHashHex: string
): Promise<boolean> {
  if (!candidatePin || candidatePin.trim().length === 0) return false;
  if (!salt || !/^[0-9a-fA-F]+$/.test(salt) || !VALID_HEX64_REGEX.test(expectedHashHex)) return false;
  const computed = await hashPinWithSalt(candidatePin, salt);
  if (computed.length !== expectedHashHex.length) return false;
  let diff = 0;
  for (let i = 0; i < computed.length; i += 1) {
    diff |= computed.charCodeAt(i) ^ expectedHashHex.charCodeAt(i);
  }
  return diff === 0;
}

function clampStringList(items: string[], maxItems: number, maxLen = 160): string[] {
  return Array.from(
    new Set(
      items
        .filter((s): s is string => typeof s === 'string')
        .map((s) => s.trim().slice(0, maxLen))
        .filter((s) => s.length > 0)
    )
  ).slice(0, maxItems);
}

function sanitizeNumberMap(
  source: Record<string, number> | undefined,
  maxValue: number,
  maxKeys = 100
): Record<string, number> {
  const out: Record<string, number> = {};
  if (!source) return out;
  for (const [k, v] of Object.entries(source)) {
    if (Object.keys(out).length >= maxKeys) break;
    if (typeof k === 'string' && k.trim().length > 0 && k.length <= 160 && Number.isFinite(v) && v > 0) {
      out[k] = Math.min(maxValue, Math.max(0, Math.round(v)));
    }
  }
  return out;
}

export function buildLocalDeviceSnapshot(params: {
  state: KioskState;
  deviceId?: string;
  deviceLabel?: string;
  platform?: 'android' | 'web_simulator';
  isOnline?: boolean;
  adminPinSalt: string;
  adminPinHash: string;
  source?: ConsoleSourceTag;
}): LocalDeviceSnapshot {
  const {
    state,
    deviceId = 'local-console',
    deviceLabel = 'Local Kiosk Simulator',
    platform = 'web_simulator',
    isOnline = true,
    adminPinSalt,
    adminPinHash,
    source = 'web_simulator',
  } = params;

  const ar = state.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS;
  const hw = state.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS;
  const bs = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const ds = state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;

  return {
    deviceId: deviceId.trim().slice(0, 128) || 'local-console',
    deviceLabel: deviceLabel.trim().slice(0, 80) || 'Local Kiosk Simulator',
    platform,
    isOnline: Boolean(isOnline),
    isDeviceOwner: Boolean(state.isDeviceOwner),
    kioskMode: state.kioskMode,
    singleAppPackage: (state.singleAppPackage ?? '').slice(0, 160),
    kioskTitle: (state.kioskTitle.trim() || 'Kiosk Home').slice(0, 80),
    activeScreen: state.activeScreen.slice(0, 40),
    lockTaskActive: Boolean(state.lockTaskActive),
    adminPinSalt: adminPinSalt.slice(0, 64),
    adminPinHash: adminPinHash.slice(0, 64).toLowerCase(),
    allowedPackages: clampStringList(state.allowedPackages, 120),
    protectedPackages: clampStringList(
      state.allowedPackages.filter((pkg) => state.allowedApps?.[pkg]?.passwordProtected === true),
      120
    ),
    allowedDomains: clampStringList(state.allowedDomains, 120),
    adminRestrictions: {
      DISALLOW_SAFE_BOOT: Boolean(ar.DISALLOW_SAFE_BOOT),
      DISALLOW_FACTORY_RESET: Boolean(ar.DISALLOW_FACTORY_RESET),
      DISALLOW_ADD_USER: Boolean(ar.DISALLOW_ADD_USER),
      DISALLOW_APPS_CONTROL: Boolean(ar.DISALLOW_APPS_CONTROL),
    },
    hardwareLocks: {
      statusBarDisabled: Boolean(hw.statusBarDisabled),
      keyguardDisabled: Boolean(hw.keyguardDisabled),
      cameraDisabled: Boolean(hw.cameraDisabled),
      usbTransferBlocked: Boolean(hw.usbTransferBlocked),
      dateTimeLocked: Boolean(hw.dateTimeLocked),
      screenCaptureDisabled: Boolean(hw.screenCaptureDisabled),
      keepScreenAwake: Boolean(hw.keepScreenAwake),
      blockPasswordClipboard: Boolean(hw.blockPasswordClipboard),
    },
    blockerShields: {
      disablePornOnBrowsers: Boolean(bs.disablePornOnBrowsers),
      blockInAppBrowsers: Boolean(bs.blockInAppBrowsers),
      blockAllInAppBrowsers: Boolean(bs.blockAllInAppBrowsers),
      inAppBrowserWhitelist: clampStringList(bs.inAppBrowserWhitelist, 60),
      blockUnsupportedBrowsers: Boolean(bs.blockUnsupportedBrowsers),
      blockShortFormFeeds: Boolean(bs.blockShortFormFeeds),
      familyDnsMode: bs.familyDnsMode,
      blockedKeywords: clampStringList(bs.blockedKeywords, 100),
      strictShieldLockUntilMs: Math.max(0, Math.floor(bs.strictShieldLockUntilMs ?? 0)),
    },
    appTimeLimits: sanitizeNumberMap(state.appTimeLimits, MAX_DAILY_APP_LIMIT_MINUTES, 100),
    ...(state.appTimerPolicy ? { appTimerPolicy: sanitizeAppTimerPolicy(state.appTimerPolicy, state.appTimeLimits) } : {}),
    ...(state.allowedSchedulePolicy ? { allowedSchedulePolicy: sanitizeAllowedSchedulePolicy(state.allowedSchedulePolicy) } : {}),
    ...(state.blockScreenPolicy ? { blockScreenPolicy: sanitizeBlockScreenPolicy(state.blockScreenPolicy) } : {}),
    ...(state.focusProfilesPolicy ? { focusProfilesPolicy: sanitizeFocusProfilesPolicy(state.focusProfilesPolicy) } : {}),
    ...(state.shieldSuitePolicy ? { shieldSuitePolicy: sanitizeShieldSuitePolicy(state.shieldSuitePolicy) } : {}),
    appUsageSeconds: sanitizeNumberMap(state.appUsageSeconds, 86400, 100),
    downtimeSchedule: {
      enabled: Boolean(ds.enabled),
      startHour: Math.max(0, Math.min(23, Math.floor(ds.startHour))),
      endHour: Math.max(0, Math.min(23, Math.floor(ds.endHour))),
      simulateActiveNow: Boolean(ds.simulateActiveNow),
    },
    focusBlockUntilMs: Math.max(0, Math.floor(state.focusBlockUntilMs ?? 0)),
    panicLockUntilMs: Math.max(0, Math.floor(state.panicLockUntilMs ?? 0)),
    panicCount: Math.max(0, Math.min(100000, Math.floor(state.panicCount ?? 0))),
    blockedAttemptsToday: Math.max(0, Math.min(100000, Math.floor(state.blockedAttemptsToday ?? 0))),
    tamperWarningsCount: Math.max(0, Math.min(100000, Math.floor(state.tamperWarningsCount ?? 0))),
    tamperEscalationTier:
      state.tamperEscalationTier === 1 || state.tamperEscalationTier === 2
        ? state.tamperEscalationTier
        : 0,
    pinLockedUntilMs: Math.max(0, Math.floor(state.pinLockedUntilMs ?? 0)),
    releaseMode: state.releaseMode ?? 'cooldown',
    coolOffDelayMinutes: (COOL_OFF_DELAY_OPTIONS as readonly number[]).includes(
      state.coolOffDelayMinutes ?? 0
    )
      ? state.coolOffDelayMinutes
      : 0,
    pendingProtectionDisable: state.pendingProtectionDisable ?? null,
    vpnDnsEnabled: Boolean(state.vpnDnsEnabled ?? true),
    essentialUtilityExemptions: Boolean(state.essentialUtilityExemptions ?? true),
    monochromeLauncher: Boolean(state.monochromeLauncher ?? false),
    trustedWifiSsids: clampStringList(state.trustedWifiSsids ?? [], 20, 64),
    partnerCoSignCodeHash:
      typeof state.partnerCoSignCodeHash === 'string' &&
      /^[a-f0-9]{64}$/.test(state.partnerCoSignCodeHash)
        ? state.partnerCoSignCodeHash
        : '',
    lastHeartbeatMs: Math.max(0, Math.floor(state.lastHeartbeatMs ?? 0)),
    auditEvents: (state.auditEvents ?? []).slice(0, 60),
    dailyUsageHistory: (() => {
      const base = normalizeDailyUsageHistory(state.dailyUsageHistory);
      const usageSecs = sumAppUsageSeconds(state.appUsageSeconds);
      const blockedToday = Math.max(0, Math.min(100000, Math.floor(state.blockedAttemptsToday ?? 0)));
      const dateIso = /^\d{4}-\d{2}-\d{2}$/.test(state.usageDateIso)
        ? state.usageDateIso
        : getLocalDateIso();
      if (usageSecs > 0 || blockedToday > 0) {
        return upsertDailyUsageHistory(base, dateIso, usageSecs, blockedToday);
      }
      return base;
    })(),
    lastModifiedBy: source,
  };
}
