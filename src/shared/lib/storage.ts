import { APK_META } from '../../generated/apkMeta';
import { generatePinSalt } from '../../utils/pinHash';
import {
  KioskState,
  createInitialKioskState,
  ensureUsageDateCurrent,
  getLocalDateIso,
} from '../../utils/kioskEngine';
import {
  SelfImprovementState,
  createInitialSelfImprovementState,
} from '../../utils/selfImprovementEngine';
import { evaluateSimulatorVersionReset } from '../../utils/stateReset';
import {
  parseSelfImprovementPayload,
  parseStoredKioskPayload,
} from '../../utils/validation';
import { logRecoverableError } from '../../utils/safeLog';

export type ThemeMode = 'light' | 'dark';

export const STORAGE_KEY = 'kioskos_simulator_state_v1';
export const STORAGE_VERSION_KEY = 'kioskos_state_version_v1';
export const SI_STORAGE_KEY = 'kioskos_self_improvement_v1';
export const SI_UPDATED_AT_STORAGE_KEY = 'kioskos_self_improvement_updated_at_v1';
export const SI_SYNCED_AT_STORAGE_KEY = 'kioskos_self_improvement_synced_at_v1';
export const PIN_SALT_STORAGE_KEY = 'kioskos_pin_salt_v1';
export const THEME_STORAGE_KEY = 'kioskos_theme_v1';
export const LOCAL_SAVE_DEBOUNCE_MS = 300;

export function formatClockNow(): string {
  return new Date().toTimeString().slice(0, 8);
}

export function isNetworkUnavailableError(err: unknown): boolean {
  const msg = err instanceof Error ? err.message.toLowerCase() : String(err).toLowerCase();
  return (
    msg.includes('unavailable') ||
    msg.includes('offline') ||
    msg.includes('failed to get document') ||
    msg.includes('network') ||
    msg.includes('does not exist') ||
    msg.includes('not-found')
  );
}

export function loadInitialTheme(): ThemeMode {
  if (typeof window === 'undefined') return 'light';
  try {
    const saved = window.localStorage.getItem(THEME_STORAGE_KEY);
    if (saved === 'dark' || saved === 'light') return saved;
    if (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) {
      return 'dark';
    }
  } catch (err) {
    logRecoverableError('storage:loadInitialTheme', err);
  }
  return 'light';
}

export function persistThemeMode(mode: ThemeMode): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(THEME_STORAGE_KEY, mode);
  } catch (err) {
    logRecoverableError('storage:persistThemeMode', err);
  }
}

export function getOrCreatePinSalt(): string {
  if (typeof window === 'undefined') return generatePinSalt();
  try {
    const existing = window.localStorage.getItem(PIN_SALT_STORAGE_KEY);
    if (existing && existing.length >= 16) return existing;
    const created = generatePinSalt();
    window.localStorage.setItem(PIN_SALT_STORAGE_KEY, created);
    return created;
  } catch (err) {
    logRecoverableError('storage:getOrCreatePinSalt', err);
    return generatePinSalt();
  }
}

export function persistPinSalt(salt: string): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(PIN_SALT_STORAGE_KEY, salt);
  } catch (err) {
    logRecoverableError('storage:persistPinSalt', err);
  }
}

export function writeLocalJson(key: string, value: unknown): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch (err) {
    logRecoverableError(`storage:writeLocalJson:${key}`, err);
  }
}

export function readLocalTimestamp(key: string): number {
  if (typeof window === 'undefined') return 0;
  try {
    const raw = window.localStorage.getItem(key);
    const parsed = raw ? Number(raw) : 0;
    return Number.isFinite(parsed) && parsed > 0 ? Math.floor(parsed) : 0;
  } catch (err) {
    logRecoverableError(`storage:readLocalTimestamp:${key}`, err);
    return 0;
  }
}

export function writeLocalTimestamp(key: string, tsMs: number): void {
  if (typeof window === 'undefined') return;
  try {
    const safe = Math.max(0, Math.floor(tsMs));
    window.localStorage.setItem(key, String(safe));
  } catch (err) {
    logRecoverableError(`storage:writeLocalTimestamp:${key}`, err);
  }
}

export function clearLocalConsoleData(): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.removeItem(STORAGE_KEY);
    window.localStorage.removeItem(SI_STORAGE_KEY);
    window.localStorage.removeItem(SI_UPDATED_AT_STORAGE_KEY);
    window.localStorage.removeItem(SI_SYNCED_AT_STORAGE_KEY);
    window.localStorage.removeItem(PIN_SALT_STORAGE_KEY);
  } catch (err) {
    logRecoverableError('storage:clearLocalConsoleData', err);
  }
}

export function loadInitialKioskState(): KioskState {
  if (typeof window === 'undefined') {
    return createInitialKioskState();
  }
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    const storedVersion = window.localStorage.getItem(STORAGE_VERSION_KEY);
    const resetCheck = evaluateSimulatorVersionReset({
      storedVersion,
      currentVersion: `${APK_META.version}+${APK_META.versionCode}`,
      hasStoredSimulatorState: Boolean(raw),
    });
    if (storedVersion !== resetCheck.nextVersionMarker) {
      window.localStorage.setItem(STORAGE_VERSION_KEY, resetCheck.nextVersionMarker);
    }
    if (resetCheck.shouldResetKioskState) {
      window.localStorage.removeItem(STORAGE_KEY);
      return createInitialKioskState();
    }
    if (!raw) return createInitialKioskState();
    const parsed: unknown = JSON.parse(raw);
    const validatedState = parseStoredKioskPayload(parsed, createInitialKioskState());
    return ensureUsageDateCurrent(validatedState, getLocalDateIso());
  } catch (err) {
    logRecoverableError('storage:loadInitialKioskState', err);
    return createInitialKioskState();
  }
}

export function loadInitialSelfImprovement(): SelfImprovementState {
  if (typeof window === 'undefined') {
    return createInitialSelfImprovementState();
  }
  try {
    const raw = window.localStorage.getItem(SI_STORAGE_KEY);
    if (!raw) return createInitialSelfImprovementState();
    const parsed: unknown = JSON.parse(raw);
    return parseSelfImprovementPayload(parsed, createInitialSelfImprovementState());
  } catch (err) {
    logRecoverableError('storage:loadInitialSelfImprovement', err);
    return createInitialSelfImprovementState();
  }
}
