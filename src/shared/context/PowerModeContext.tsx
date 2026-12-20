import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import {
  POWER_MODE_STORAGE_KEY,
  normalizePowerModePreference,
  resolvePowerMode,
  type EffectivePowerMode,
  type PowerModePreference,
  type PowerResolution,
} from '../../utils/powerMode';
import { logRecoverableError } from '../../utils/safeLog';

interface BatteryManagerLike extends EventTarget {
  level: number;
  charging: boolean;
}

interface NavigatorWithBattery extends Navigator {
  getBattery?: () => Promise<BatteryManagerLike>;
  connection?: { saveData?: boolean; addEventListener?: (t: string, cb: () => void) => void; removeEventListener?: (t: string, cb: () => void) => void };
}

interface PowerModeContextValue {
  preference: PowerModePreference;
  effectiveMode: EffectivePowerMode;
  isLowBattery: boolean;
  prefersReducedMotion: boolean;
  reason: PowerResolution['reason'];
  batteryLevel: number | null;
  charging: boolean | null;
  setPreference: (next: PowerModePreference) => void;
}

const PowerModeContext = createContext<PowerModeContextValue | null>(null);

function loadStoredPreference(): PowerModePreference {
  if (typeof window === 'undefined') return 'auto';
  try {
    return normalizePowerModePreference(window.localStorage.getItem(POWER_MODE_STORAGE_KEY));
  } catch (err) {
    logRecoverableError('PowerMode:loadPreference', err);
    return 'auto';
  }
}

export const PowerModeProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [preference, setPreferenceState] = useState<PowerModePreference>(loadStoredPreference);
  const [batteryLevel, setBatteryLevel] = useState<number | null>(null);
  const [charging, setCharging] = useState<boolean | null>(null);
  const [saveData, setSaveData] = useState<boolean>(false);
  const [osPowerSave, setOsPowerSave] = useState<boolean>(false);

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const motionQuery = window.matchMedia?.('(prefers-reduced-motion: reduce)');
    const syncMotion = () => setOsPowerSave(Boolean(motionQuery?.matches));
    syncMotion();
    motionQuery?.addEventListener?.('change', syncMotion);

    const nav = navigator as NavigatorWithBattery;
    const conn = nav.connection;
    const syncConn = () => setSaveData(Boolean(conn?.saveData));
    syncConn();
    conn?.addEventListener?.('change', syncConn);

    let active = true;
    let batteryRef: BatteryManagerLike | null = null;
    const syncBattery = () => {
      if (!active || !batteryRef) return;
      setBatteryLevel(batteryRef.level);
      setCharging(batteryRef.charging);
    };

    if (typeof nav.getBattery === 'function') {
      nav
        .getBattery()
        .then((battery) => {
          if (!active) return;
          batteryRef = battery;
          syncBattery();
          battery.addEventListener('levelchange', syncBattery);
          battery.addEventListener('chargingchange', syncBattery);
        })
        .catch((err) => {
          logRecoverableError('PowerMode:getBattery', err);
        });
    }

    return () => {
      active = false;
      motionQuery?.removeEventListener?.('change', syncMotion);
      conn?.removeEventListener?.('change', syncConn);
      if (batteryRef) {
        batteryRef.removeEventListener('levelchange', syncBattery);
        batteryRef.removeEventListener('chargingchange', syncBattery);
      }
    };
  }, []);

  const resolution = useMemo(
    () =>
      resolvePowerMode({
        preference,
        osPowerSave,
        saveData,
        batteryLevel,
        charging,
      }),
    [preference, osPowerSave, saveData, batteryLevel, charging]
  );

  useEffect(() => {
    if (typeof document === 'undefined') return;
    document.documentElement.dataset.powerMode = resolution.effective;
    window.dispatchEvent(new CustomEvent('ironclax:power-mode-change', { detail: resolution }));
  }, [resolution]);

  const setPreference = useCallback((next: PowerModePreference) => {
    setPreferenceState(next);
    try {
      window.localStorage.setItem(POWER_MODE_STORAGE_KEY, next);
    } catch (err) {
      logRecoverableError('PowerMode:savePreference', err);
    }
  }, []);

  const value = useMemo<PowerModeContextValue>(
    () => ({
      preference: resolution.preference,
      effectiveMode: resolution.effective,
      isLowBattery: resolution.isLowBattery,
      prefersReducedMotion: osPowerSave,
      reason: resolution.reason,
      batteryLevel,
      charging,
      setPreference,
    }),
    [resolution, osPowerSave, batteryLevel, charging, setPreference]
  );

  return <PowerModeContext.Provider value={value}>{children}</PowerModeContext.Provider>;
};

export function usePowerMode(): PowerModeContextValue {
  const ctx = useContext(PowerModeContext);
  if (!ctx) {
    return {
      preference: 'auto',
      effectiveMode: 'normal',
      isLowBattery: false,
      prefersReducedMotion: false,
      reason: 'normal',
      batteryLevel: null,
      charging: null,
      setPreference: () => undefined,
    };
  }
  return ctx;
}
