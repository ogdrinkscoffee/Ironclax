import { useCallback, useEffect, useRef, useState } from 'react';
import {
  LOCAL_SAVE_DEBOUNCE_MS,
  STORAGE_KEY,
  formatClockNow,
  loadInitialKioskState,
  writeLocalJson,
} from '../../../shared/lib/storage';
import {
  AppTimerPolicy,
  DEFAULT_APP_TIMER_POLICY,
  decideTimerEditTransition,
  deriveLegacyAppTimeLimits,
  sanitizeAppTimerPolicy,
} from '../../../utils/appTimerEngine';
import {
  DEFAULT_ALLOWED_SCHEDULE_POLICY,
  DEFAULT_BLOCK_SCREEN_POLICY,
  DEFAULT_FOCUS_PROFILES_POLICY,
  DEFAULT_SHIELD_SUITE_POLICY,
  decideGuardSuiteEditTransition,
  sanitizeAllowedSchedulePolicy,
  sanitizeBlockScreenPolicy,
  sanitizeFocusProfilesPolicy,
  sanitizeShieldSuitePolicy,
  type GuardSuiteBundle,
} from '../../../utils/guardSuiteEngine';
import {
  AllyConfig,
  BlockerShieldToggleKey,
  CoolOffDelayMinutes,
  DowntimeSchedule,
  FamilyDnsMode,
  HardwareLockPolicyKey,
  KioskOperationMode,
  KioskState,
  ProtectionProfileId,
  ReleaseFrictionMode,
  RestrictionKey,
  advanceAppUsage,
  applyProtectionProfile,
  cancelPendingCoolOff,
  clearAllyAlertLog,
  clearPanicLockdown,
  completePendingCoolOffIfReady,
  createInitialKioskState,
  requestDeviceOwnerToggle,
  requestSetFamilyDnsMode,
  requestToggleBlockerShield,
  resetAppUsage,
  resetTamperDiagnostics,
  setAppTimeLimit,
  setCoolOffDelayMinutes,
  setFocusBlockSession,
  setKioskOperationMode,
  setReleaseMode,
  simulateDeviceReboot,
  testInAppBrowserAccess,
  toggleAdminRestriction,
  toggleEssentialUtilityExemptions,
  toggleHardwarePolicy,
  toggleMonochromeLauncher,
  toggleVpnDns,
  triggerPanicLockdown,
  updateAllyConfig,
  updateDowntimeSchedule,
  updateTrustedWifiSsids,
} from '../../../utils/kioskEngine';

export function useKioskSimulator() {
  const [state, setState] = useState<KioskState>(loadInitialKioskState);
  const stateRef = useRef(state);
  stateRef.current = state;
  const rebootTimerRef = useRef<number | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      writeLocalJson(STORAGE_KEY, state);
    }, LOCAL_SAVE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [state]);

  useEffect(() => {
    const flushLocal = () => writeLocalJson(STORAGE_KEY, stateRef.current);
    window.addEventListener('pagehide', flushLocal);
    return () => {
      window.removeEventListener('pagehide', flushLocal);
      flushLocal();
      if (rebootTimerRef.current !== null) {
        window.clearTimeout(rebootTimerRef.current);
      }
    };
  }, []);

  const handleSetKioskMode = useCallback((mode: KioskOperationMode, singleAppPackage?: string | null) => {
    setState((prev) => setKioskOperationMode(prev, mode, singleAppPackage, formatClockNow()));
  }, []);

  const handleToggleAdminRestriction = useCallback((key: RestrictionKey) => {
    setState((prev) => toggleAdminRestriction(prev, key, undefined, formatClockNow()));
  }, []);

  const handleToggleHardwarePolicy = useCallback((key: HardwareLockPolicyKey) => {
    setState((prev) => toggleHardwarePolicy(prev, key, undefined, formatClockNow()));
  }, []);

  const handleToggleBlockerShield = useCallback(
    (key: BlockerShieldToggleKey): { ok: boolean; error?: string; pending?: boolean } => {
      const res = requestToggleBlockerShield(stateRef.current, key, undefined, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error, pending: res.pending };
    },
    []
  );

  const handleSetFamilyDnsMode = useCallback(
    (mode: FamilyDnsMode): { ok: boolean; error?: string; pending?: boolean } => {
      const res = requestSetFamilyDnsMode(stateRef.current, mode, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error, pending: res.pending };
    },
    []
  );

  const handleTestInAppBrowser = useCallback((packageName: string): { allowed: boolean; reason: string } => {
    const res = testInAppBrowserAccess(stateRef.current, packageName, formatClockNow());
    setState(res.nextState);
    return { allowed: res.allowed, reason: res.reason };
  }, []);

  const handleSetAppTimeLimit = useCallback(
    (packageName: string, minutes: number): { ok: boolean; error?: string } => {
      const res = setAppTimeLimit(stateRef.current, packageName, minutes, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleUpdateAppTimerPolicy = useCallback(
    (nextRaw: AppTimerPolicy): { ok: boolean; error?: string } => {
      const prevState = stateRef.current;
      const prevPolicy = sanitizeAppTimerPolicy(prevState.appTimerPolicy ?? DEFAULT_APP_TIMER_POLICY);
      const nextPolicy = sanitizeAppTimerPolicy(nextRaw);
      const frictionActive =
        (prevState.coolOffDelayMinutes ?? 0) > 0 ||
        (prevState.releaseMode !== undefined && prevState.releaseMode !== 'cooldown');
      const transition = decideTimerEditTransition(
        prevPolicy,
        nextPolicy,
        prevState.isDeviceOwner,
        frictionActive
      );
      if (transition.requiresReleaseGate) {
        return {
          ok: false,
          error: `Release friction is active. Cannot loosen app timers here (${transition.looseningReasons.join(', ')}).`,
        };
      }
      const derivedLimits = deriveLegacyAppTimeLimits(nextPolicy, Date.now());
      setState((prev) => ({
        ...prev,
        appTimerPolicy: nextPolicy,
        appTimeLimits: derivedLimits,
        events: [
          {
            id: `evt_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            timestamp: formatClockNow(),
            apiCall: 'AppTimerEnforcer.reconcileAndEnforce()',
            detail: 'Updated Allowed App Timers policy and integrity guardrails.',
            outcome: 'info',
          },
          ...prev.events.slice(0, 35),
        ],
      }));
      return { ok: true };
    },
    []
  );

  const handleUpdateGuardSuiteBundle = useCallback(
    (nextRaw: GuardSuiteBundle): { ok: boolean; error?: string } => {
      const prevState = stateRef.current;
      const prevBundle: GuardSuiteBundle = {
        allowedSchedulePolicy: sanitizeAllowedSchedulePolicy(prevState.allowedSchedulePolicy ?? DEFAULT_ALLOWED_SCHEDULE_POLICY),
        blockScreenPolicy: sanitizeBlockScreenPolicy(prevState.blockScreenPolicy ?? DEFAULT_BLOCK_SCREEN_POLICY),
        focusProfilesPolicy: sanitizeFocusProfilesPolicy(prevState.focusProfilesPolicy ?? DEFAULT_FOCUS_PROFILES_POLICY),
        shieldSuitePolicy: sanitizeShieldSuitePolicy(prevState.shieldSuitePolicy ?? DEFAULT_SHIELD_SUITE_POLICY),
      };
      const nextBundle: GuardSuiteBundle = {
        allowedSchedulePolicy: sanitizeAllowedSchedulePolicy(nextRaw.allowedSchedulePolicy),
        blockScreenPolicy: sanitizeBlockScreenPolicy(nextRaw.blockScreenPolicy),
        focusProfilesPolicy: sanitizeFocusProfilesPolicy(nextRaw.focusProfilesPolicy),
        shieldSuitePolicy: sanitizeShieldSuitePolicy(nextRaw.shieldSuitePolicy),
      };
      const frictionActive =
        (prevState.coolOffDelayMinutes ?? 0) > 0 ||
        (prevState.releaseMode !== undefined && prevState.releaseMode !== 'cooldown');
      const transition = decideGuardSuiteEditTransition(
        prevBundle,
        nextBundle,
        prevState.isDeviceOwner,
        frictionActive
      );
      if (transition.requiresGate) {
        return {
          ok: false,
          error: `Release friction is active. Cannot weaken protection rules here (${transition.reasons.join(', ')}).`,
        };
      }
      setState((prev) => ({
        ...prev,
        allowedSchedulePolicy: nextBundle.allowedSchedulePolicy,
        blockScreenPolicy: nextBundle.blockScreenPolicy,
        focusProfilesPolicy: nextBundle.focusProfilesPolicy,
        shieldSuitePolicy: nextBundle.shieldSuitePolicy,
        events: [
          {
            id: `evt_${Date.now()}_${Math.random().toString(36).slice(2, 6)}`,
            timestamp: formatClockNow(),
            apiCall: 'GuardSuiteEnforcer.syncPolicy()',
            detail: 'Updated Extended Protection Suite policies.',
            outcome: 'info',
          },
          ...prev.events.slice(0, 35),
        ],
      }));
      return { ok: true };
    },
    []
  );

  const handleResetAppUsage = useCallback((packageName: string): { ok: boolean; error?: string } => {
    const res = resetAppUsage(stateRef.current, packageName, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleUpdateDowntimeSchedule = useCallback(
    (patch: Partial<DowntimeSchedule>): { ok: boolean; error?: string } => {
      const res = updateDowntimeSchedule(stateRef.current, patch, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleSetFocusBlockSession = useCallback((minutes: number): { ok: boolean; error?: string } => {
    const res = setFocusBlockSession(stateRef.current, minutes, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleAdvanceAppUsage = useCallback((packageName: string, deltaSeconds: number) => {
    setState((prev) =>
      advanceAppUsage(prev, packageName, deltaSeconds, formatClockNow(), Date.now())
    );
  }, []);

  const handleTriggerPanic = useCallback(() => {
    setState((prev) => triggerPanicLockdown(prev, undefined, formatClockNow(), Date.now()));
  }, []);

  const handleClearPanicLockdown = useCallback(() => {
    setState((prev) => clearPanicLockdown(prev, formatClockNow()));
  }, []);

  const handleResetTamperDiagnostics = useCallback(() => {
    setState((prev) => resetTamperDiagnostics(prev, formatClockNow()));
  }, []);

  const handleSimulateRapidAdminToggles = useCallback(() => {
    const ts = formatClockNow();
    const baseMs = Date.now();
    setState((prev) => {
      let next = prev;
      for (let i = 0; i < 4; i += 1) {
        next = toggleHardwarePolicy(next, 'statusBarDisabled', undefined, ts, baseMs + i * 250);
      }
      return next;
    });
  }, []);

  const handleToggleDeviceOwner = useCallback((): {
    ok: boolean;
    error?: string;
    pending?: boolean;
  } => {
    const current = stateRef.current;
    const res = requestDeviceOwnerToggle(
      current,
      !current.isDeviceOwner,
      formatClockNow(),
      Date.now()
    );
    setState(res.nextState);
    return { ok: res.ok, error: res.error, pending: res.pending };
  }, []);

  const handleApplyProtectionProfile = useCallback((profileId: ProtectionProfileId) => {
    setState((prev) => applyProtectionProfile(prev, profileId, formatClockNow(), Date.now()));
  }, []);

  const handleSetCoolOffDelay = useCallback(
    (minutes: CoolOffDelayMinutes): { ok: boolean; error?: string } => {
      const res = setCoolOffDelayMinutes(stateRef.current, minutes, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleCancelPendingCoolOff = useCallback(() => {
    setState((prev) => cancelPendingCoolOff(prev, formatClockNow()));
  }, []);

  const handleCompletePendingCoolOff = useCallback((): { ok: boolean; error?: string } => {
    const res = completePendingCoolOffIfReady(stateRef.current, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleUpdateAllyConfig = useCallback((patch: Partial<AllyConfig>) => {
    setState((prev) => updateAllyConfig(prev, patch));
  }, []);

  const handleClearAllyAlerts = useCallback(() => {
    setState((prev) => clearAllyAlertLog(prev, formatClockNow()));
  }, []);

  const handleSetReleaseMode = useCallback(
    (mode: ReleaseFrictionMode): { ok: boolean; error?: string } => {
      const res = setReleaseMode(stateRef.current, mode, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleToggleVpnDns = useCallback(() => {
    setState((prev) => toggleVpnDns(prev, undefined, formatClockNow(), Date.now()));
  }, []);

  const handleToggleEssentialUtilityExemptions = useCallback(() => {
    setState((prev) => toggleEssentialUtilityExemptions(prev, undefined, formatClockNow(), Date.now()));
  }, []);

  const handleToggleMonochromeLauncher = useCallback(() => {
    setState((prev) => toggleMonochromeLauncher(prev, undefined, formatClockNow(), Date.now()));
  }, []);

  const handleUpdateTrustedWifiSsids = useCallback((ssids: string[]) => {
    setState((prev) => updateTrustedWifiSsids(prev, ssids, formatClockNow(), Date.now()));
  }, []);

  const handleSimulateReboot = useCallback(() => {
    if (rebootTimerRef.current !== null) {
      window.clearTimeout(rebootTimerRef.current);
    }
    setState((prev) => ({ ...prev, activeScreen: 'rebooting', blockedNotice: null }));
    rebootTimerRef.current = window.setTimeout(() => {
      rebootTimerRef.current = null;
      setState((prev) => simulateDeviceReboot(prev, formatClockNow()));
    }, 450);
  }, []);

  const handleToggleOrientation = useCallback(() => {
    setState((prev) => ({
      ...prev,
      orientation: prev.orientation === 'portrait' ? 'landscape' : 'portrait',
    }));
  }, []);

  const handleToggleFontScale = useCallback(() => {
    setState((prev) => ({
      ...prev,
      fontScale: prev.fontScale === '1.0x' ? '1.15x' : '1.0x',
    }));
  }, []);

  const handleResetAll = useCallback(() => {
    setState(createInitialKioskState());
  }, []);

  return {
    state,
    setState,
    stateRef,
    handleSetKioskMode,
    handleToggleAdminRestriction,
    handleToggleHardwarePolicy,
    handleToggleBlockerShield,
    handleSetFamilyDnsMode,
    handleTestInAppBrowser,
    handleSetAppTimeLimit,
    handleUpdateAppTimerPolicy,
    handleUpdateGuardSuiteBundle,
    handleResetAppUsage,
    handleUpdateDowntimeSchedule,
    handleSetFocusBlockSession,
    handleAdvanceAppUsage,
    handleTriggerPanic,
    handleClearPanicLockdown,
    handleResetTamperDiagnostics,
    handleSimulateRapidAdminToggles,
    handleToggleDeviceOwner,
    handleApplyProtectionProfile,
    handleSetCoolOffDelay,
    handleCancelPendingCoolOff,
    handleCompletePendingCoolOff,
    handleUpdateAllyConfig,
    handleClearAllyAlerts,
    handleSetReleaseMode,
    handleToggleVpnDns,
    handleToggleEssentialUtilityExemptions,
    handleToggleMonochromeLauncher,
    handleUpdateTrustedWifiSsids,
    handleSimulateReboot,
    handleToggleOrientation,
    handleToggleFontScale,
    handleResetAll,
  };
}
