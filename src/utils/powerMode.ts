export type PowerModePreference = 'off' | 'auto' | 'on';
export type EffectivePowerMode = 'normal' | 'low';

export const POWER_MODE_STORAGE_KEY = 'kioskos_power_mode_v1';
export const LOW_BATTERY_THRESHOLD = 0.2;

export interface PowerSignals {
  /** User preference ('off' | 'auto' | 'on'). Defaults to 'auto'. */
  preference: PowerModePreference;
  /** OS/browser reduced-motion or explicit Power Save Mode signal. */
  osPowerSave?: boolean;
  /** Battery level from 0..1 when exposed by Battery Status API or native bridge. */
  batteryLevel?: number | null;
  /** Whether the device is currently charging when exposed by Battery Status API. */
  charging?: boolean | null;
  /** Whether the browser signals Save-Data mode. */
  saveData?: boolean;
}

export interface PowerResolution {
  preference: PowerModePreference;
  effective: EffectivePowerMode;
  isLowBattery: boolean;
  reason: 'manual_on' | 'manual_off' | 'os_power_save' | 'low_battery' | 'normal';
}

export function normalizePowerModePreference(raw: unknown): PowerModePreference {
  if (raw === 'off' || raw === 'auto' || raw === 'on') return raw;
  return 'auto';
}

export function resolvePowerMode(signals: PowerSignals): PowerResolution {
  const preference = normalizePowerModePreference(signals.preference);
  if (preference === 'on') {
    return {
      preference,
      effective: 'low',
      isLowBattery: true,
      reason: 'manual_on',
    };
  }
  if (preference === 'off') {
    return {
      preference,
      effective: 'normal',
      isLowBattery: false,
      reason: 'manual_off',
    };
  }

  if (signals.osPowerSave || signals.saveData) {
    return {
      preference,
      effective: 'low',
      isLowBattery: true,
      reason: 'os_power_save',
    };
  }

  const hasValidLevel =
    typeof signals.batteryLevel === 'number' &&
    Number.isFinite(signals.batteryLevel) &&
    signals.batteryLevel >= 0 &&
    signals.batteryLevel <= 1;

  if (hasValidLevel && signals.charging === false && (signals.batteryLevel as number) <= LOW_BATTERY_THRESHOLD) {
    return {
      preference,
      effective: 'low',
      isLowBattery: true,
      reason: 'low_battery',
    };
  }

  return {
    preference,
    effective: 'normal',
    isLowBattery: false,
    reason: 'normal',
  };
}
