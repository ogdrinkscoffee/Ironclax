import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Eye,
  EyeOff,
  Flame,
  KeyRound,
  Laptop,
  Lock,
  ShieldCheck,
  Smartphone,
  Unlock,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import { EASE_SETTLE } from './MotionPrimitives';
import { AnimatedCountUp } from './AnimatedCountUp';
import {
  AuditEventEntry,
  BlockerShieldToggleKey,
  COOL_OFF_DELAY_OPTIONS,
  CoolOffDelayMinutes,
  DEFAULT_ADMIN_RESTRICTIONS,
  DEFAULT_DOWNTIME_SCHEDULE,
  DEFAULT_HARDWARE_LOCKS,
  FamilyDnsMode,
  HardwareLockPolicyKey,
  KioskState,
  MAX_ADMIN_PIN_LENGTH,
  PendingProtectionDisable,
  ReleaseFrictionMode,
  RestrictionKey,
  appendAuditEntry,
  getAllInstalledApps,
  getAppRemainingSeconds,
  getFocusBlockRemainingMinutes,
  getPanicLockRemainingMinutes,
  getPendingCoolOffRemainingSeconds,
  getPinLockoutRemainingSeconds,
  getStrictShieldRemainingMinutes,
} from '../utils/kioskEngine';
import {
  SelfImprovementState,
  formatIsoDate,
  getTodayFocusSummary,
} from '../utils/selfImprovementEngine';
import { LocalDeviceSnapshot, hashPinWithSalt, verifyAdminPasscodeHash } from '../utils/pinHash';
import { applyCloudDeviceToKioskState, WEB_CONSOLE_DEVICE_ID } from '../utils/cloudSyncEngine';
import { getOrCreatePinSalt } from '../shared/lib/storage';
import { useI18n } from '../i18n/LocaleProvider';
import {
  adminPinValueSchema,
  downtimeHoursSchema,
  kioskTitleSchema,
} from '../utils/validation';
import { DEFAULT_PAGE_SIZE, paginateItems } from '../utils/pagination';
import { usePowerMode } from '../shared/context/PowerModeContext';
import { logRecoverableError } from '../utils/safeLog';
import { build7DayUsageAnalytics } from '../utils/usageAnalytics';
import { DailyUsageAnalyticsChart } from './DailyUsageAnalyticsChart';

interface PcRemoteWorkspaceProps {
  isDark?: boolean;
  localKioskState: KioskState;
  selfImprovement: SelfImprovementState;
  remoteDevice?: LocalDeviceSnapshot | null;
  devicesLoading?: boolean;
  onLocalUpdateSettings: (
    updater: (current: KioskState) => KioskState,
    options?: { clearPinLockout?: boolean; newPlainPin?: string }
  ) => Promise<{ ok: boolean; error?: string }>;
  onToggleHabitToday: (habitId: string) => void;
  onLogCleanDay: () => void;
  onLogUrgeVictory: () => void;
  onOpenSelfImprovementTab: () => void;
  onOpenPolicySimulator?: () => void;
}

const SHIELD_TOGGLES: { key: BlockerShieldToggleKey; label: string; detail: string }[] = [
  {
    key: 'disablePornOnBrowsers',
    label: 'Disable Porn on Browsers',
    detail: 'SafeSearch + Strict YouTube + Block Incognito',
  },
  {
    key: 'blockInAppBrowsers',
    label: 'Block In-App Browsers (Except Whitelist)',
    detail: 'Intercepts WebView / CustomTabs inside apps',
  },
  {
    key: 'blockAllInAppBrowsers',
    label: 'Disable ALL In-App Browsers',
    detail: 'Closes CustomTabs & embedded WebViews in every external app',
  },
  {
    key: 'blockUnsupportedBrowsers',
    label: 'Block Unsupported Browsers',
    detail: 'Suspends Firefox, Brave, Opera, DuckDuckGo, Tor',
  },
  {
    key: 'blockShortFormFeeds',
    label: 'Block Short-Form Feeds',
    detail: 'Blocks YouTube Shorts, Reels & TikTok feeds',
  },
];

const ADMIN_RESTRICTION_TOGGLES: { key: RestrictionKey; label: string }[] = [
  { key: 'DISALLOW_SAFE_BOOT', label: 'Disable Safe Mode' },
  { key: 'DISALLOW_FACTORY_RESET', label: 'Disable Factory Reset' },
  { key: 'DISALLOW_ADD_USER', label: 'Disable Add User / Guest Profiles' },
  { key: 'DISALLOW_APPS_CONTROL', label: 'Disable App Control & Uninstall' },
];

const HARDWARE_LOCK_TOGGLES: {
  key: HardwareLockPolicyKey;
  label: string;
  invertDisplay?: boolean;
}[] = [
  { key: 'statusBarDisabled', label: 'Block Status Bar Shade' },
  { key: 'usbTransferBlocked', label: 'Block USB & External Media' },
  { key: 'dateTimeLocked', label: 'Lock Date & Time (Anti-Tamper)' },
  { key: 'cameraDisabled', label: 'Disable Device Camera' },
  { key: 'keyguardDisabled', label: 'Skip Lockscreen Keyguard' },
  { key: 'screenCaptureDisabled', label: 'Block Screenshots' },
  { key: 'keepScreenAwake', label: 'Keep Kiosk Screen Awake' },
  {
    key: 'blockPasswordClipboard',
    label: 'Allow Copy & Paste on Password Screens',
    invertDisplay: true,
  },
];

function formatCoolOffOption(minutes: number): string {
  if (minutes <= 0) return 'Off';
  if (minutes < 60) return `${minutes}m`;
  if (minutes < 1440) return `${Math.round(minutes / 60)}h`;
  return `${Math.round(minutes / 1440)}d`;
}

function formatHeartbeatStatus(
  lastHeartbeatMs: number | undefined,
  nowMs: number,
  tr: (text: string, vars?: Record<string, string | number>) => string
): { label: string; toneClass: string } {
  if (!lastHeartbeatMs || lastHeartbeatMs <= 0) {
    return {
      label: tr('Heartbeat: Awaiting phone'),
      toneClass: 'text-slate-500 dark:text-slate-400',
    };
  }
  const ageSec = Math.max(0, Math.floor((nowMs - lastHeartbeatMs) / 1000));
  if (ageSec < 120) {
    return {
      label: ageSec < 15 ? tr('Heartbeat: Online (<15s)') : tr('Heartbeat: Online ({s}s ago)', { s: ageSec }),
      toneClass: 'text-emerald-700 dark:text-emerald-400',
    };
  }
  const ageMin = Math.floor(ageSec / 60);
  if (ageMin < 30) {
    return {
      label: tr('Heartbeat: Idle ({m}m ago)', { m: ageMin }),
      toneClass: 'text-amber-700 dark:text-amber-400',
    };
  }
  return {
    label: tr('Heartbeat: Offline ({m}m ago)', { m: ageMin }),
    toneClass: 'text-slate-600 dark:text-slate-400',
  };
}

export const PcRemoteWorkspace: React.FC<PcRemoteWorkspaceProps> = ({
  isDark = false,
  localKioskState,
  selfImprovement,
  remoteDevice = null,
  devicesLoading = false,
  onLocalUpdateSettings,
  onToggleHabitToday,
  onLogCleanDay,
  onLogUrgeVictory,
  onOpenSelfImprovementTab,
  onOpenPolicySimulator,
}) => {
  const { tr, pluralDays } = useI18n();
  const { isLowBattery } = usePowerMode();
  const [adminPasswordInput, setAdminPasswordInput] = useState('');
  const [remoteAdminUnlocked, setRemoteAdminUnlocked] = useState(false);
  const [remoteUnlockBusy, setRemoteUnlockBusy] = useState(false);
  const [remoteSavingBusy, setRemoteSavingBusy] = useState(false);
  const [failedVerifyCount, setFailedVerifyCount] = useState(0);
  const [remoteVerifyCooldownUntil, setRemoteVerifyCooldownUntil] = useState(0);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [actionFeedback, setActionFeedback] = useState<{ type: 'ok' | 'error'; text: string } | null>(null);
  const remoteSavingRef = useRef(false);
  const remoteUnlockBusyRef = useRef(false);
  const [appsPage, setAppsPage] = useState(1);

  const [newPinDraft, setNewPinDraft] = useState('');
  const [confirmPinDraft, setConfirmPinDraft] = useState('');
  const [showAdminPasswordInput, setShowAdminPasswordInput] = useState(false);
  const [showNewPinDraft, setShowNewPinDraft] = useState(false);
  const [showConfirmPinDraft, setShowConfirmPinDraft] = useState(false);
  const [titleDraft, setTitleDraft] = useState(localKioskState.kioskTitle);
  const [downtimeStartDraft, setDowntimeStartDraft] = useState(
    String((localKioskState.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).startHour)
  );
  const [downtimeEndDraft, setDowntimeEndDraft] = useState(
    String((localKioskState.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).endHour)
  );
  const [allowedDomainsDraft, setAllowedDomainsDraft] = useState(
    localKioskState.allowedDomains.join(', ')
  );
  const [blockedKeywordsDraft, setBlockedKeywordsDraft] = useState(
    localKioskState.blockerShields.blockedKeywords.join(', ')
  );
  const [inAppWhitelistDraft, setInAppWhitelistDraft] = useState(
    localKioskState.blockerShields.inAppBrowserWhitelist.join(', ')
  );
  const [trustedSsidsDraft, setTrustedSsidsDraft] = useState(
    (localKioskState.trustedWifiSsids ?? []).join(', ')
  );
  const [nowTickMs, setNowTickMs] = useState(() => Date.now());

  const today = formatIsoDate();
  const focusSummary = getTodayFocusSummary(selfImprovement, today);
  const effectiveKioskForReadout: KioskState = useMemo(() => {
    if (!remoteDevice || remoteDevice.deviceId === WEB_CONSOLE_DEVICE_ID) {
      return localKioskState;
    }
    return applyCloudDeviceToKioskState(remoteDevice, localKioskState);
  }, [localKioskState, remoteDevice]);

  useEffect(() => {
    setTitleDraft(effectiveKioskForReadout.kioskTitle);
    setDowntimeStartDraft(
      String((effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).startHour)
    );
    setDowntimeEndDraft(
      String((effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).endHour)
    );
    setAllowedDomainsDraft(effectiveKioskForReadout.allowedDomains.join(', '));
    setBlockedKeywordsDraft(effectiveKioskForReadout.blockerShields.blockedKeywords.join(', '));
    setInAppWhitelistDraft(
      effectiveKioskForReadout.blockerShields.inAppBrowserWhitelist.join(', ')
    );
    setTrustedSsidsDraft((effectiveKioskForReadout.trustedWifiSsids ?? []).join(', '));
  }, [
    remoteDevice?.deviceId,
    effectiveKioskForReadout.kioskTitle,
    effectiveKioskForReadout.downtimeSchedule,
    effectiveKioskForReadout.allowedDomains,
    effectiveKioskForReadout.blockerShields.blockedKeywords,
    effectiveKioskForReadout.blockerShields.inAppBrowserWhitelist,
    effectiveKioskForReadout.trustedWifiSsids,
  ]);

  useEffect(() => {
    if (isLowBattery) return;
    let timer: number | null = null;
    const start = () => {
      if (timer !== null || document.visibilityState !== 'visible') return;
      setNowTickMs(Date.now());
      timer = window.setInterval(() => setNowTickMs(Date.now()), 10_000);
    };
    const stop = () => {
      if (timer !== null) {
        window.clearInterval(timer);
        timer = null;
      }
    };
    const onVisibility = () => {
      if (document.visibilityState === 'visible') start();
      else stop();
    };
    start();
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      stop();
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [isLowBattery]);

  useEffect(() => {
    setTitleDraft(localKioskState.kioskTitle);
    const sched = localKioskState.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
    setDowntimeStartDraft(String(sched.startHour));
    setDowntimeEndDraft(String(sched.endHour));
    setAllowedDomainsDraft(localKioskState.allowedDomains.join(', '));
    setBlockedKeywordsDraft(localKioskState.blockerShields.blockedKeywords.join(', '));
    setInAppWhitelistDraft(localKioskState.blockerShields.inAppBrowserWhitelist.join(', '));
    setTrustedSsidsDraft((localKioskState.trustedWifiSsids ?? []).join(', '));
  }, [
    localKioskState.kioskTitle,
    localKioskState.downtimeSchedule.startHour,
    localKioskState.downtimeSchedule.endHour,
    localKioskState.allowedDomains,
    localKioskState.blockerShields,
    localKioskState.trustedWifiSsids,
  ]);

  const panicMinsLeft = getPanicLockRemainingMinutes(effectiveKioskForReadout);
  const focusMinsLeft = getFocusBlockRemainingMinutes(effectiveKioskForReadout);
  const strictMinsLeft = getStrictShieldRemainingMinutes(effectiveKioskForReadout);
  const pinLockoutSecs = getPinLockoutRemainingSeconds(effectiveKioskForReadout);
  const pendingDisable = effectiveKioskForReadout.pendingProtectionDisable ?? null;
  const pendingCoolOffSecs = getPendingCoolOffRemainingSeconds(effectiveKioskForReadout, nowTickMs);
  const auditEvents: AuditEventEntry[] = effectiveKioskForReadout.auditEvents ?? [];
  const shieldsCount = SHIELD_TOGGLES.filter(
    (s) => effectiveKioskForReadout.blockerShields[s.key]
  ).length;
  const allInstalledApps = useMemo(
    () => getAllInstalledApps(effectiveKioskForReadout).filter((a) => !a.isSystemRestricted),
    [effectiveKioskForReadout]
  );
  const appsPagination = useMemo(
    () => paginateItems(allInstalledApps, appsPage, DEFAULT_PAGE_SIZE),
    [allInstalledApps, appsPage]
  );

  const handleUnlockRemoteAdmin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (remoteUnlockBusyRef.current) return;
    const now = Date.now();
    if (remoteVerifyCooldownUntil > now) {
      const secs = Math.ceil((remoteVerifyCooldownUntil - now) / 1000);
      setPasswordError(tr('Too many wrong passwords. Wait {secs}s before retrying.', { secs }));
      return;
    }

    remoteUnlockBusyRef.current = true;
    setRemoteUnlockBusy(true);
    try {
      const salt = getOrCreatePinSalt();
      const expectedHash = await hashPinWithSalt(localKioskState.adminPin, salt);
      let verified = false;
      let handledByServer = false;

      if (typeof navigator === 'undefined' || navigator.onLine !== false) {
        try {
          const response = await fetch('/api/admin/verify-pin', {
            method: 'POST',
            headers: {
              'Content-Type': 'application/json',
            },
            body: JSON.stringify({
              deviceId: 'local-console',
              candidatePin: adminPasswordInput,
              adminPinSalt: salt,
              adminPinHash: expectedHash,
            }),
          });

          if (response.status === 429) {
            const problem = (await response.json().catch(() => ({}))) as { detail?: string };
            const retrySecs = Number.parseInt(response.headers.get('Retry-After') ?? '300', 10) || 300;
            setRemoteVerifyCooldownUntil(Date.now() + retrySecs * 1000);
            setPasswordError(
              problem.detail ??
                tr('Too many invalid Admin PIN attempts. Wait {secs}s before retrying.', {
                  secs: retrySecs,
                })
            );
            setAdminPasswordInput('');
            return;
          }

          if (response.ok) {
            const payload = (await response.json()) as {
              verified?: boolean;
              remainingAttempts?: number;
            };
            verified = payload.verified === true;
            handledByServer = true;
            if (!verified) {
              const remaining = payload.remainingAttempts ?? Math.max(0, 5 - (failedVerifyCount + 1));
              setFailedVerifyCount(Math.max(1, 5 - remaining));
              setPasswordError(
                tr('Incorrect Admin Password ({n}/5 attempts).', {
                  n: Math.max(1, 5 - remaining),
                })
              );
              setAdminPasswordInput('');
              return;
            }
          }
        } catch (err) {
          logRecoverableError('PcRemoteWorkspace.verifyAdminPinServer', err);
          // Network or server fallback proceeds to offline salted SHA-256 check below.
        }
      }

      if (!handledByServer) {
        verified = await verifyAdminPasscodeHash(adminPasswordInput, salt, expectedHash);
      }

      if (verified) {
        setRemoteAdminUnlocked(true);
        setFailedVerifyCount(0);
        setRemoteVerifyCooldownUntil(0);
        setPasswordError(null);
        setAdminPasswordInput('');
        setTitleDraft(localKioskState.kioskTitle);
        setActionFeedback({
          type: 'ok',
          text: tr('Admin Password verified. Local admin settings unlocked.'),
        });
      } else {
        const nextFails = failedVerifyCount + 1;
        if (nextFails >= 5) {
          setFailedVerifyCount(0);
          setRemoteVerifyCooldownUntil(now + 30_000);
          setPasswordError(tr('Too many failed attempts. Admin Gate locked for 30s.'));
        } else {
          setFailedVerifyCount(nextFails);
          setPasswordError(tr('Incorrect Admin Password ({n}/5 attempts).', { n: nextFails }));
        }
        setAdminPasswordInput('');
      }
    } catch (err) {
      logRecoverableError('PcRemoteWorkspace.handleUnlockRemoteAdmin', err);
      setPasswordError(tr('Unable to verify Admin Password right now. Please try again.'));
    } finally {
      remoteUnlockBusyRef.current = false;
      setRemoteUnlockBusy(false);
    }
  };

  const applySettingAction = async (
    updater: (curr: KioskState) => KioskState,
    successMsg: string,
    options?: { clearPinLockout?: boolean; newPlainPin?: string }
  ) => {
    if (remoteSavingRef.current) return;
    remoteSavingRef.current = true;
    setRemoteSavingBusy(true);
    try {
      const res = await onLocalUpdateSettings(updater, options);
      if (res.ok) {
        setActionFeedback({ type: 'ok', text: successMsg });
      } else {
        setActionFeedback({ type: 'error', text: res.error ?? tr("Failed to apply update.") });
      }
    } catch (err) {
      setActionFeedback({
        type: 'error',
        text: err instanceof Error ? err.message : tr("Failed to apply update."),
      });
    } finally {
      remoteSavingRef.current = false;
      setRemoteSavingBusy(false);
    }
  };

  const scheduleRemoteCooldown = async (
    actionType: PendingProtectionDisable['actionType'],
    label: string,
    shieldKey?: BlockerShieldToggleKey
  ) => {
    const delayMinutes = effectiveKioskForReadout.coolOffDelayMinutes ?? 0;
    const now = Date.now();
    let requestedAtMs = now;
    let readyAtMs = now + delayMinutes * 60_000;
    let cooldownToken: string | undefined;

    if (typeof navigator === 'undefined' || navigator.onLine !== false) {
      try {
        const res = await fetch('/api/policy/cooldown/request', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({
            deviceId: 'local-console',
            actionType,
            shieldKey,
            label,
            delayMinutes,
          }),
        });
        if (res.ok) {
          const data = (await res.json()) as {
            requestedAtMs?: number;
            readyAtMs?: number;
            cooldownToken?: string;
          };
          if (typeof data.requestedAtMs === 'number') requestedAtMs = data.requestedAtMs;
          if (typeof data.readyAtMs === 'number') readyAtMs = data.readyAtMs;
          if (typeof data.cooldownToken === 'string') cooldownToken = data.cooldownToken;
        }
      } catch (err) {
        logRecoverableError('PcRemoteWorkspace.scheduleRemoteCooldown', err);
        // Fallback to local timestamp window if network unavailable.
      }
    }

    const pending: PendingProtectionDisable = {
      id: `cooloff-${requestedAtMs}`,
      actionType,
      shieldKey,
      label,
      requestedAtMs,
      readyAtMs,
      mode: 'cooldown',
      cooldownToken,
    };

    await applySettingAction(
      (curr) => ({
        ...curr,
        pendingProtectionDisable: pending,
        auditEvents: appendAuditEntry(
          curr.auditEvents,
          'cool_off',
          `Queued cooldown (${formatCoolOffOption(delayMinutes)}) for "${label}".`,
          requestedAtMs
        ),
      }),
      tr('Cooldown queued ({window}) before "{label}" can complete.', {
        window: formatCoolOffOption(delayMinutes),
        label: tr(label),
      })
    );
  };

  const handleCompleteRemoteCooldown = async () => {
    if (!pendingDisable) return;
    if (
      pendingDisable.cooldownToken &&
      (typeof navigator === 'undefined' || navigator.onLine !== false)
    ) {
      try {
        const res = await fetch('/api/policy/cooldown/complete', {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({
            deviceId: 'local-console',
            cooldownToken: pendingDisable.cooldownToken,
          }),
        });
        if (!res.ok) {
          const problem = (await res.json().catch(() => ({}))) as { detail?: string };
          setActionFeedback({
            type: 'error',
            text: problem.detail ?? tr('Cooldown timer has not finished yet.'),
          });
          return;
        }
      } catch (err) {
        logRecoverableError('PcRemoteWorkspace.handleCompleteRemoteCooldown', err);
        if (Date.now() < pendingDisable.readyAtMs) {
          setActionFeedback({
            type: 'error',
            text: tr('Cooldown timer still has {s}s remaining.', { s: pendingCoolOffSecs }),
          });
          return;
        }
      }
    } else if (Date.now() < pendingDisable.readyAtMs) {
      setActionFeedback({
        type: 'error',
        text: tr('Cooldown timer still has {s}s remaining.', { s: pendingCoolOffSecs }),
      });
      return;
    }

    await applySettingAction(
      (curr) => {
        const pending = curr.pendingProtectionDisable;
        const base: KioskState = {
          ...curr,
          pendingProtectionDisable: null,
          auditEvents: appendAuditEntry(
            curr.auditEvents,
            'cool_off_completed',
            `Completed cooldown release: ${pending?.label ?? 'Protection change'}.`,
            Date.now()
          ),
        };
        if (pending?.actionType === 'disable_dns') {
          return {
            ...base,
            vpnDnsEnabled: false,
            blockerShields: { ...base.blockerShields, familyDnsMode: 'off' },
          };
        }
        if (pending?.actionType === 'weaken_shield' && pending.shieldKey) {
          return {
            ...base,
            blockerShields: { ...base.blockerShields, [pending.shieldKey]: false },
          };
        }
        if (pending?.actionType === 'disable_device_owner') {
          return { ...base, isDeviceOwner: false, lockTaskActive: false };
        }
        return base;
      },
      tr('Cooldown complete. Requested change applied cleanly.')
    );
  };

  const canModifyWeakeningPolicy = (actionLabel: string): boolean => {
    if (strictMinsLeft > 0) {
      setActionFeedback({
        type: 'error',
        text: tr('Strict Anti-Relapse Lock active ({m}m left) — "{label}" is blocked.', {
          m: strictMinsLeft,
          label: actionLabel,
        }),
      });
      return false;
    }
    const mode = effectiveKioskForReadout.releaseMode ?? 'cooldown';
    if (mode === 'ironclad') {
      setActionFeedback({
        type: 'error',
        text: tr('Ironclad release mode is active: weakening shields is locked until switched out.'),
      });
      return false;
    }
    if (mode === 'partner_cosign') {
      setActionFeedback({
        type: 'error',
        text: tr('Partner Co-Sign mode requires your accountability partner approval code on the phone.'),
      });
      return false;
    }
    return true;
  };

  return (
    <div className="space-y-5">
      {/* Top Offline-First Guarantee Header */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0 max-w-2xl">
            <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100">
              <Laptop className="w-5 h-5 text-sky-600 dark:text-sky-400 shrink-0" aria-hidden="true" />
              <h2 className="text-base font-semibold tracking-tight">
                {tr("Device Status & Local Admin Console")}
              </h2>
            </div>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-1 leading-relaxed">
              {tr("Configure kiosk locks, shields, app time limits, and self-improvement streaks locally in your browser. Mobile kiosk enforcement runs")}{" "}
              <strong>{tr("100% offline on your Android device")}</strong>.
            </p>
          </div>

          <span className="inline-flex min-h-10 items-center justify-center sm:justify-start gap-1.5 px-3 py-1.5 rounded-lg border border-emerald-200 dark:border-emerald-800/70 bg-emerald-50 dark:bg-emerald-950/40 text-xs font-medium text-emerald-800 dark:text-emerald-300 w-full sm:w-auto shrink-0">
            <ShieldCheck className="w-3.5 h-3.5" aria-hidden="true" />
            <span>{tr("Local-First Storage")}</span>
          </span>
        </div>
      </section>

      {/* Section 1: Local Kiosk Status Telemetry */}
      <section className="surface p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100 inline-flex items-center gap-2">
              <Smartphone className="w-4 h-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
              <span>{tr("Local Kiosk Status")}</span>
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              {tr("View-only kiosk telemetry stored locally in this browser. Modifying controls below requires your Admin Password.")}
            </p>
          </div>
          <span className="text-xs font-mono text-slate-500 dark:text-slate-400">
            {tr("Browser Local State")}
          </span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-3">
          <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-1">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Device Owner & Mode")}</div>
            <div className="text-sm font-bold text-slate-900 dark:text-slate-100">
              {effectiveKioskForReadout.isDeviceOwner ? tr("DO Enforced") : tr("Standard Mode")}
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-400 break-words">
              {effectiveKioskForReadout.kioskMode === 'single_app'
                ? tr("Single-App Lock")
                : effectiveKioskForReadout.kioskMode === 'kiosk_browser'
                ? tr("Locked Kiosk Browser")
                : tr("Multi-App Kiosk HOME")}
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-1">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("BlockP & DNS Shields")}</div>
            <div className="text-sm font-bold text-emerald-700 dark:text-emerald-400 tabular-nums">
              {tr('{n} / {total} Active', { n: shieldsCount, total: SHIELD_TOGGLES.length })}
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-400 tabular-nums break-words">
              {tr("DNS:")}{" "}{effectiveKioskForReadout.blockerShields.familyDnsMode}
              {strictMinsLeft > 0 ? ` · ${tr('Strict {m}m', { m: strictMinsLeft })}` : ''}
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-1">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Emergency Panic & Focus")}</div>
            <div
              className={`text-sm font-bold tabular-nums ${
                panicMinsLeft > 0 ? 'text-red-700 dark:text-red-400' : 'text-slate-900 dark:text-slate-100'
              }`}
            >
              {panicMinsLeft > 0
                ? tr('Panic Lock ({m}m)', { m: panicMinsLeft })
                : focusMinsLeft > 0
                ? tr('Focus Lock ({m}m)', { m: focusMinsLeft })
                : tr("Normal Dashboard")}
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-400 tabular-nums">
              {tr("Panic count:")}{" "}{effectiveKioskForReadout.panicCount}{" "}{tr("· Apps:")}{' '}
              {effectiveKioskForReadout.allowedPackages.length}
            </div>
          </div>

          <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-1">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Security & Tamper")}</div>
            <div
              className={`text-sm font-bold tabular-nums ${
                effectiveKioskForReadout.tamperWarningsCount > 0 || pinLockoutSecs > 0
                  ? 'text-red-700 dark:text-red-400'
                  : 'text-slate-900 dark:text-slate-100'
              }`}
            >
              {pinLockoutSecs > 0
                ? tr('PIN Locked ({s}s)', { s: pinLockoutSecs })
                : tr('{n} Warnings', { n: effectiveKioskForReadout.tamperWarningsCount })}
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-400 tabular-nums">
              {tr("Blocked today:")}{" "}{effectiveKioskForReadout.blockedAttemptsToday}{" "}{tr("· Tier")}{' '}
              {effectiveKioskForReadout.tamperEscalationTier}
            </div>
          </div>
        </div>
      </section>

      <DailyUsageAnalyticsChart
        summary={build7DayUsageAnalytics({
          remoteDevice,
          localKioskState: effectiveKioskForReadout,
        })}
        isDark={isDark}
        loading={devicesLoading && !remoteDevice}
        deviceLabel={remoteDevice?.deviceLabel ?? tr("Local Kiosk Console")}
        onOpenPolicySimulator={onOpenPolicySimulator}
      />

      {/* Section 2: Local Self-Improvement Tracker */}
      <section className="surface p-5 space-y-4">
        <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100 inline-flex items-center gap-2">
              <Flame className="w-4 h-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
              <span>{tr("Self-Improvement & Daily Momentum")}</span>
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              {tr("Log clean days, urge victories, and habit completions right in your local workspace.")}
            </p>
          </div>
          <button
            type="button"
            onClick={onOpenSelfImprovementTab}
            className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 text-xs font-semibold text-slate-800 dark:text-slate-100 whitespace-nowrap shrink-0"
          >
            {tr("Open Full Analytics & Notes")}
          </button>
        </div>

            <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 flex flex-col justify-between gap-3">
                <div>
                  <div className="text-xs font-medium text-slate-600 dark:text-slate-400">{tr("Clean Recovery Streak")}</div>
                  <div className="text-2xl font-bold text-slate-900 dark:text-slate-100 mt-1 tabular-nums">
                    <AnimatedCountUp value={selfImprovement.cleanStreakDays} />{" "}{pluralDays(selfImprovement.cleanStreakDays)}
                  </div>
                  <div className="text-xs text-slate-600 dark:text-slate-400 mt-1 tabular-nums">
                    {tr("Best:")}{" "}{selfImprovement.longestCleanStreakDays}d · {selfImprovement.urgeVictories}{' '}
                    {tr("urges resisted")}
                  </div>
                </div>
                <div className="grid grid-cols-1 sm:flex sm:flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={onLogCleanDay}
                    disabled={selfImprovement.lastCleanCheckInDate === today}
                    className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 disabled:bg-emerald-700 dark:disabled:bg-emerald-700 text-white text-xs font-semibold whitespace-nowrap"
                  >
                    {selfImprovement.lastCleanCheckInDate === today ? tr("Logged Today") : tr("+1 Clean Day")}
                  </button>
                  <button
                    type="button"
                    onClick={onLogUrgeVictory}
                    className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-medium text-slate-800 dark:text-slate-200 whitespace-nowrap"
                  >
                    {tr("+Urge Resisted")}
                  </button>
                </div>
              </div>

              <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 lg:col-span-2 space-y-2.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-slate-900 dark:text-slate-100">{"\n                    "}{tr("Today's Habits (")}{selfImprovement.habits.filter((h) => h.completedDates.includes(today)).length}/
                    {selfImprovement.habits.length})
                  </span>
                  <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums">{"\n                    "}{tr("Focus today:")}{" "}{focusSummary.minutes}m ({focusSummary.sessions}{" "}{tr("sessions)")}{"\n                  "}</span>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {selfImprovement.habits.slice(0, 6).map((habit) => {
                    const done = habit.completedDates.includes(today);
                    return (
                      <button
                        key={habit.id}
                        type="button"
                        onClick={() => onToggleHabitToday(habit.id)}
                        className={`min-h-11 p-3 rounded-lg border text-start text-xs flex items-center justify-between gap-2 transition-colors ${
                          done
                            ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-200 dark:border-emerald-800 text-emerald-950 dark:text-emerald-200'
                            : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 text-slate-800 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800'
                        }`}
                      >
                        <span className="min-w-0 font-medium leading-snug">{tr(habit.title)}</span>
                        <span
                          className={`text-[11px] font-semibold shrink-0 ${
                            done ? 'text-emerald-700 dark:text-emerald-400' : 'text-slate-400 dark:text-slate-500'
                          }`}
                        >
                          {done ? tr("Done") : tr("Pending")}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          </section>

          {/* Section 3: Password-Gated Remote Admin Settings */}
          <section className="surface p-5 space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 pb-3 border-b border-slate-200 dark:border-slate-800">
              <div>
                <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100 inline-flex items-center gap-2">
                  {remoteAdminUnlocked ? (
                    <Unlock className="w-4 h-4 text-amber-600 dark:text-amber-400" aria-hidden="true" />
                  ) : (
                    <Lock className="w-4 h-4 text-slate-700 dark:text-slate-300" aria-hidden="true" />
                  )}
                  <span>{tr("Local Admin Settings (Password Protected)")}</span>
                </h3>
                <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                  {tr("Change kiosk modes, allowlists, lockouts, or content shields — requires your Admin Password.")}
                </p>
              </div>
              {remoteAdminUnlocked && (
                <button
                  type="button"
                  onClick={() => {
                    setRemoteAdminUnlocked(false);
                    setActionFeedback(null);
                  }}
                  className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-semibold text-slate-800 dark:text-slate-100 whitespace-nowrap shrink-0"
                >
                  {tr("Lock Admin Panel")}
                </button>
              )}
            </div>

            <AnimatePresence mode="wait" initial={false}>
            {!remoteAdminUnlocked ? (
              <motion.form
                key="pc-admin-gate"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: EASE_SETTLE }}
                onSubmit={(e) => void handleUnlockRemoteAdmin(e)}
                data-testid="pc-admin-password-gate"
                className="max-w-lg space-y-3"
              >
                <p className="text-xs text-slate-700 dark:text-slate-300">
                  {tr("Enter your Admin Password (default")}{" "}<code className="font-mono font-semibold">1234</code>{' '}
                  {tr("unless changed) verified via salted SHA-256 hash:")}
                </p>
                <div className="space-y-1.5">
                  <div className="flex items-center justify-end">
                    <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400 tabular-nums">
                      {adminPasswordInput.length}/{MAX_ADMIN_PIN_LENGTH}
                    </span>
                  </div>
                  <div className="flex flex-col sm:flex-row sm:items-center gap-2">
                    <div className="relative flex-1 w-full">
                      <KeyRound
                        className="w-3.5 h-3.5 text-slate-400 dark:text-slate-500 absolute start-3 top-1/2 -translate-y-1/2"
                        aria-hidden="true"
                      />
                      <input
                        type={showAdminPasswordInput ? 'text' : 'password'}
                        aria-label={tr("Admin Password")}
                        data-testid="pc-admin-password-input"
                        maxLength={MAX_ADMIN_PIN_LENGTH}
                        value={adminPasswordInput}
                        onChange={(e) => {
                          setPasswordError(null);
                          setAdminPasswordInput(e.target.value);
                        }}
                        placeholder={tr("Enter Admin Password (4–50 chars)")}
                        className="w-full h-11 sm:h-10 ps-8 pe-11 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 font-mono text-xs focus:outline-2 focus:outline-sky-600"
                      />
                      <button
                        type="button"
                        onClick={() => setShowAdminPasswordInput((prev) => !prev)}
                        aria-label={showAdminPasswordInput ? tr('Hide PIN') : tr('Show PIN')}
                        className="absolute end-0.5 top-1/2 -translate-y-1/2 min-h-10 min-w-10 flex items-center justify-center rounded-md text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200"
                      >
                        {showAdminPasswordInput ? (
                          <EyeOff className="w-3.5 h-3.5" aria-hidden="true" />
                        ) : (
                          <Eye className="w-3.5 h-3.5" aria-hidden="true" />
                        )}
                      </button>
                    </div>
                    <button
                      type="submit"
                      disabled={remoteUnlockBusy}
                      data-testid="pc-admin-unlock-button"
                      className="h-11 sm:h-10 w-full sm:w-auto px-4 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 disabled:opacity-50 text-white text-xs font-semibold whitespace-nowrap shrink-0"
                    >
                      {remoteUnlockBusy ? tr("Verifying...") : tr("Unlock Settings")}
                    </button>
                  </div>
                </div>
                {passwordError && (
                  <p role="alert" className="text-xs font-medium text-red-600 dark:text-red-400">
                    {passwordError}
                  </p>
                )}
              </motion.form>
            ) : (
              <motion.div
                key="pc-admin-unlocked"
                initial={{ opacity: 0, y: 6 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -4 }}
                transition={{ duration: 0.18, ease: EASE_SETTLE }}
                data-testid="pc-remote-admin-panel"
                className="space-y-5"
              >
                <AnimatePresence>
                {actionFeedback && (
                  <motion.div
                    role="status"
                    initial={{ opacity: 0, y: -6 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, y: -6 }}
                    transition={{ duration: 0.16, ease: EASE_SETTLE }}
                    className={`p-3 rounded-lg border text-xs font-medium flex items-center justify-between gap-2 ${
                      actionFeedback.type === 'ok'
                        ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-200 dark:border-emerald-800 text-emerald-900 dark:text-emerald-200'
                        : 'bg-red-50 dark:bg-red-950/60 border-red-200 dark:border-red-800 text-red-900 dark:text-red-200'
                    }`}
                  >
                    <span>{actionFeedback.text}</span>
                    <button
                      type="button"
                      onClick={() => setActionFeedback(null)}
                      className="min-h-10 font-semibold px-2.5 shrink-0"
                    >{"\n                      "}{tr("Close")}{"\n                    "}</button>
                  </motion.div>
                )}
                </AnimatePresence>

                {/* Pending Server-Verified Cooldown Banner */}
                {pendingDisable && (
                  <div
                    role="status"
                    data-testid="pc-pending-cooldown-banner"
                    className="p-4 rounded-xl border border-amber-300 dark:border-amber-700 bg-amber-50/90 dark:bg-amber-950/50 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3"
                  >
                    <div className="min-w-0 space-y-0.5">
                      <div className="text-xs font-bold text-amber-950 dark:text-amber-100">
                        {tr('Pending Unlock Request: {label}', { label: tr(pendingDisable.label) })}
                      </div>
                      <div className="text-xs font-mono tabular-nums text-amber-900 dark:text-amber-200">
                        {pendingCoolOffSecs > 0
                          ? tr('Wait timer remaining: {m}m ({s}s)', {
                              m: Math.ceil(pendingCoolOffSecs / 60),
                              s: pendingCoolOffSecs,
                            })
                          : tr('Cooldown elapsed — ready to apply or stay clean.')}
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                      <button
                        type="button"
                        disabled={remoteSavingBusy || pendingCoolOffSecs > 0}
                        onClick={() => void handleCompleteRemoteCooldown()}
                        className="min-h-10 px-3.5 py-2 rounded-lg bg-slate-900 dark:bg-sky-600 text-white text-xs font-semibold disabled:opacity-45 whitespace-nowrap"
                      >
                        {tr('Complete Unlock')}
                      </button>
                      <button
                        type="button"
                        disabled={remoteSavingBusy}
                        onClick={() =>
                          void applySettingAction(
                            (curr) => ({
                              ...curr,
                              pendingProtectionDisable: null,
                              auditEvents: appendAuditEntry(
                                curr.auditEvents,
                                'cool_off_cancelled',
                                `Cancelled pending unlock (${curr.pendingProtectionDisable?.label ?? 'shield'}); kept clean.`,
                                Date.now()
                              ),
                            }),
                            tr('Cancelled pending unlock — full protection kept active.')
                          )
                        }
                        className="min-h-10 px-3.5 py-2 rounded-lg border border-emerald-300 dark:border-emerald-700 bg-white dark:bg-slate-900 text-emerald-800 dark:text-emerald-300 text-xs font-semibold whitespace-nowrap"
                      >
                        {tr('Cancel Unlock Request (Stay Clean)')}
                      </button>
                    </div>
                  </div>
                )}

                {/* Release Friction, Cooldown & Always-On VPN Controls */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
                  <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2.5">
                    <div>
                      <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                        {tr('Release Friction & Cooldown Window')}
                      </div>
                      <div className="text-[11px] text-slate-600 dark:text-slate-400">
                        {tr('Default is 24h Cooldown before weakening shields or Device Owner.')}
                      </div>
                    </div>
                    <div className="flex flex-wrap items-center gap-1.5">
                      {(
                        [
                          { id: 'cooldown', label: 'Cooldown' },
                          { id: 'ironclad', label: 'Ironclad' },
                          { id: 'partner_cosign', label: 'Partner Co-Sign' },
                          { id: 'schedule_wifi', label: 'Schedule / Wi-Fi' },
                        ] as const
                      ).map((modeOpt) => {
                        const active = (effectiveKioskForReadout.releaseMode ?? 'cooldown') === modeOpt.id;
                        return (
                          <button
                            key={modeOpt.id}
                            type="button"
                            disabled={remoteSavingBusy}
                            aria-pressed={active}
                            onClick={() => {
                              if (
                                strictMinsLeft > 0 &&
                                effectiveKioskForReadout.releaseMode === 'ironclad' &&
                                modeOpt.id !== 'ironclad'
                              ) {
                                setActionFeedback({
                                  type: 'error',
                                  text: tr('Strict Ironclad lock active ({m}m left).', { m: strictMinsLeft }),
                                });
                                return;
                              }
                              void applySettingAction(
                                (curr) => ({
                                  ...curr,
                                  releaseMode: modeOpt.id as ReleaseFrictionMode,
                                  auditEvents: appendAuditEntry(
                                    curr.auditEvents,
                                    'release_mode',
                                    `Remote release mode set to ${modeOpt.id}.`,
                                    Date.now()
                                  ),
                                }),
                                tr('Set release friction mode to {mode}.', { mode: tr(modeOpt.label) })
                              );
                            }}
                            className={`min-h-10 px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap ${
                              active
                                ? 'bg-sky-600 border-sky-600 text-white'
                                : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200'
                            }`}
                          >
                            {tr(modeOpt.label)}
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5">
                    {COOL_OFF_DELAY_OPTIONS.map((mins) => {
                      const currentMins = effectiveKioskForReadout.coolOffDelayMinutes ?? 0;
                      const active = currentMins === mins;
                      return (
                        <button
                          key={mins}
                          type="button"
                          disabled={remoteSavingBusy}
                          aria-pressed={active}
                          onClick={() => {
                            if (mins < currentMins && strictMinsLeft > 0) {
                              setActionFeedback({
                                type: 'error',
                                text: tr('Strict lock prevents shortening cool-off ({m}m left).', {
                                  m: strictMinsLeft,
                                }),
                              });
                              return;
                            }
                            void applySettingAction(
                              (curr) => ({
                                ...curr,
                                coolOffDelayMinutes: mins as CoolOffDelayMinutes,
                                auditEvents: appendAuditEntry(
                                  curr.auditEvents,
                                  'cool_off',
                                  `Remote cool-off delay set to ${formatCoolOffOption(mins)}.`,
                                  Date.now()
                                ),
                              }),
                              tr('Updated cool-off window to {w}.', { w: formatCoolOffOption(mins) })
                            );
                          }}
                          className={`min-h-9 px-2.5 py-1 rounded-lg border text-xs font-mono font-semibold whitespace-nowrap ${
                            active
                              ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                              : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                          }`}
                        >
                          {mins === 0 ? tr('Off') : formatCoolOffOption(mins)}
                        </button>
                      );
                    })}
                  </div>

                  <div className="grid grid-cols-1 md:grid-cols-3 gap-2.5 pt-1">
                    {(
                      [
                        {
                          key: 'vpnDnsEnabled' as const,
                          label: 'Local Always-On DNS VPN',
                          active: effectiveKioskForReadout.vpnDnsEnabled ?? true,
                        },
                        {
                          key: 'essentialUtilityExemptions' as const,
                          label: '2FA / SMS / Maps Safe',
                          active: effectiveKioskForReadout.essentialUtilityExemptions ?? true,
                        },
                        {
                          key: 'monochromeLauncher' as const,
                          label: 'Grayscale Launcher Icons',
                          active: effectiveKioskForReadout.monochromeLauncher ?? true,
                        },
                      ]
                    ).map((toggle) => (
                      <button
                        key={toggle.key}
                        type="button"
                        role="switch"
                        aria-checked={toggle.active}
                        disabled={remoteSavingBusy}
                        onClick={() => {
                          if (
                            toggle.key === 'vpnDnsEnabled' &&
                            toggle.active &&
                            !canModifyWeakeningPolicy('Disable Always-On DNS VPN')
                          ) {
                            return;
                          }
                          if (
                            toggle.key === 'vpnDnsEnabled' &&
                            toggle.active &&
                            (effectiveKioskForReadout.releaseMode ?? 'cooldown') === 'cooldown' &&
                            (effectiveKioskForReadout.coolOffDelayMinutes ?? 0) > 0
                          ) {
                            void scheduleRemoteCooldown('disable_dns', 'Disable Always-On DNS VPN');
                            return;
                          }
                          void applySettingAction(
                            (curr) => ({
                              ...curr,
                              [toggle.key]: !toggle.active,
                              auditEvents: appendAuditEntry(
                                curr.auditEvents,
                                'policy',
                                `${toggle.label} set to ${!toggle.active ? 'On' : 'Off'}.`,
                                Date.now()
                              ),
                            }),
                            tr('{label} {state} remotely.', {
                              label: tr(toggle.label),
                              state: !toggle.active ? tr('enabled') : tr('disabled'),
                            })
                          );
                        }}
                        className={`min-h-10 px-3 py-2 rounded-lg border flex items-center justify-between gap-2 text-xs font-semibold ${
                          toggle.active
                            ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                            : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                        }`}
                      >
                        <span>{tr(toggle.label)}</span>
                        <span className="font-mono">{toggle.active ? tr('On') : tr('Off')}</span>
                      </button>
                    ))}
                  </div>

                  {(effectiveKioskForReadout.releaseMode ?? 'cooldown') === 'schedule_wifi' && (
                    <div className="flex flex-col sm:flex-row sm:items-center gap-2 pt-1">
                      <input
                        type="text"
                        aria-label={tr('Trusted Wi-Fi SSIDs')}
                        value={trustedSsidsDraft}
                        onChange={(e) => setTrustedSsidsDraft(e.target.value)}
                        placeholder="Home-Fiber, Office-Corp"
                        className="flex-1 min-w-0 h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs font-mono text-slate-900 dark:text-slate-100"
                      />
                      <button
                        type="button"
                        disabled={remoteSavingBusy}
                        onClick={() => {
                          const ssids = Array.from(
                            new Set(trustedSsidsDraft.split(/[,\n]+/).map((s) => s.trim()).filter(Boolean))
                          ).slice(0, 20);
                          void applySettingAction(
                            (curr) => ({ ...curr, trustedWifiSsids: ssids }),
                            tr('Saved {n} trusted Wi-Fi SSIDs.', { n: ssids.length })
                          );
                        }}
                        className="h-10 px-4 rounded-lg bg-slate-900 dark:bg-sky-600 text-white text-xs font-semibold whitespace-nowrap shrink-0"
                      >
                        {tr('Save Trusted Wi-Fi')}
                      </button>
                    </div>
                  )}
                </div>

                {/* Troubleshooting & Recovery Actions */}
                <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-2.5">
                  <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                    {tr("Mobile Issue Recovery & Emergency Overrides")}
                  </div>
                  <div className="grid grid-cols-1 sm:flex sm:flex-wrap items-center gap-2">
                    <button
                      type="button"
                      disabled={remoteSavingBusy}
                      data-testid="pc-clear-panic-button"
                      onClick={() =>
                        void applySettingAction(
                          (curr) => ({ ...curr, panicLockUntilMs: 0, blockedNotice: null }),
                          tr('Cleared Emergency Panic Lock remotely.')
                        )
                      }
                      className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 disabled:opacity-50 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
                    >
                      {tr("Clear Panic Lock")}{" "}{panicMinsLeft > 0 ? tr('({m}m)', { m: panicMinsLeft }) : ''}
                    </button>
                    <button
                      type="button"
                      disabled={remoteSavingBusy}
                      onClick={() =>
                        void applySettingAction(
                          (curr) => ({ ...curr, focusBlockUntilMs: 0 }),
                          tr('Ended Freedom Focus Lock remotely.')
                        )
                      }
                      className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 disabled:opacity-50 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
                    >
                      {tr("End Focus Lock")}{" "}{focusMinsLeft > 0 ? tr('({m}m)', { m: focusMinsLeft }) : ''}
                    </button>
                    <button
                      type="button"
                      disabled={remoteSavingBusy}
                      onClick={() =>
                        void applySettingAction(
                          (curr) => ({
                            ...curr,
                            pinLockedUntilMs: 0,
                            failedPinAttempts: 0,
                            tamperEscalationTier: 0,
                          }),
                          tr('Cleared Tamper / PIN Lockout cooldown remotely.'),
                          { clearPinLockout: true }
                        )
                      }
                      className="min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-600 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 disabled:opacity-50 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
                    >
                      {tr("Clear Tamper Lockout")}
                    </button>
                  </div>
                </div>

                {/* Boot Mode & Title */}
                <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                  <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2.5">
                    <div className="text-xs font-bold text-slate-900 dark:text-slate-100">{tr("Kiosk Operation Mode")}</div>
                    <div className="grid grid-cols-1 sm:flex sm:flex-wrap gap-2">
                      {(
                        [
                          { id: 'multi_app', label: 'Multi-App HOME' },
                          { id: 'single_app', label: 'Single-App' },
                          { id: 'kiosk_browser', label: 'Browser Only' },
                        ] as const
                      ).map((mode) => (
                        <button
                          key={mode.id}
                          type="button"
                          disabled={remoteSavingBusy}
                          aria-pressed={effectiveKioskForReadout.kioskMode === mode.id}
                          onClick={() =>
                            void applySettingAction(
                              (curr) => ({ ...curr, kioskMode: mode.id }),
                              tr('Switched remote kiosk boot mode to {mode}.', { mode: tr(mode.label) })
                            )
                          }
                          className={`min-h-10 w-full sm:w-auto px-3.5 py-2 rounded-lg border text-xs font-semibold whitespace-nowrap disabled:opacity-50 ${
                            effectiveKioskForReadout.kioskMode === mode.id
                              ? 'bg-sky-600 border-sky-600 text-white'
                              : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-700'
                          }`}
                        >
                          {tr(mode.label)}
                        </button>
                      ))}
                    </div>
                  </div>

                  <form
                    onSubmit={(e) => {
                      e.preventDefault();
                      if (remoteSavingBusy) return;
                      const parsed = kioskTitleSchema.safeParse({ title: titleDraft });
                      if (!parsed.success) {
                        setActionFeedback({
                          type: 'error',
                          text: tr(parsed.error.issues[0]?.message ?? 'Title cannot be empty.'),
                        });
                        return;
                      }
                      const clean = parsed.data.title;
                      setTitleDraft(clean);
                      void applySettingAction(
                        (curr) => ({ ...curr, kioskTitle: clean }),
                        tr('Updated phone Kiosk Header Title to "{title}".', { title: clean })
                      );
                    }}
                    className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2.5"
                  >
                    <label htmlFor="pc-kiosk-title" className="block text-xs font-bold text-slate-900 dark:text-slate-100">
                      {tr("Kiosk Dashboard Header Title")}
                    </label>
                    <div className="flex flex-col sm:flex-row sm:items-center gap-2">
                      <input
                        id="pc-kiosk-title"
                        type="text"
                        maxLength={80}
                        disabled={remoteSavingBusy}
                        value={titleDraft}
                        onChange={(e) => setTitleDraft(e.target.value)}
                        className="flex-1 min-w-0 h-10 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 text-xs disabled:opacity-50"
                      />
                      <button
                        type="submit"
                        disabled={remoteSavingBusy}
                        className="h-10 w-full sm:w-auto px-4 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 disabled:opacity-50 text-white text-xs font-semibold whitespace-nowrap shrink-0"
                      >
                        {remoteSavingBusy ? tr("Saving...") : tr("Save")}
                      </button>
                    </div>
                  </form>
                </div>

                {/* BlockP Shields & Family DNS */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
                  <div className="flex flex-col lg:flex-row lg:items-center lg:justify-between gap-2.5">
                    <span className="text-xs font-bold text-slate-900 dark:text-slate-100">
                      {tr("Porn, In-App Browser & Family DNS Shields")}
                    </span>
                    <div className="grid grid-cols-1 sm:grid-cols-3 lg:flex lg:flex-wrap items-center gap-2 w-full lg:w-auto">
                      {(
                        [
                          { id: 'cloudflare', label: '1.1.1.3 Family' },
                          { id: 'cleanbrowsing', label: 'CleanBrowsing' },
                          { id: 'off', label: 'DNS Off' },
                        ] as const
                      ).map((dns) => (
                        <button
                          key={dns.id}
                          type="button"
                          disabled={remoteSavingBusy}
                          aria-pressed={effectiveKioskForReadout.blockerShields.familyDnsMode === dns.id}
                          onClick={() => {
                            if (dns.id === 'off') {
                              if (!canModifyWeakeningPolicy('Disable Family Private DNS')) return;
                              if (
                                (effectiveKioskForReadout.releaseMode ?? 'cooldown') === 'cooldown' &&
                                (effectiveKioskForReadout.coolOffDelayMinutes ?? 0) > 0
                              ) {
                                void scheduleRemoteCooldown('disable_dns', 'Disable Family Private DNS');
                                return;
                              }
                            }
                            void applySettingAction(
                              (curr) => ({
                                ...curr,
                                blockerShields: {
                                  ...curr.blockerShields,
                                  familyDnsMode: dns.id as FamilyDnsMode,
                                },
                              }),
                              tr('Set Family DNS mode to {dns}.', { dns: tr(dns.label) })
                            );
                          }}
                          className={`min-h-10 w-full sm:w-auto px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap disabled:opacity-50 ${
                            effectiveKioskForReadout.blockerShields.familyDnsMode === dns.id
                              ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                              : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-700'
                          }`}
                        >
                          {tr(dns.label)}
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
                    {SHIELD_TOGGLES.map((shield) => {
                      const active = effectiveKioskForReadout.blockerShields[shield.key];
                      return (
                        <div
                          key={shield.key}
                          className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 flex items-center justify-between gap-3"
                        >
                          <div className="min-w-0">
                            <div className="text-xs font-semibold text-slate-900 dark:text-slate-100 leading-snug">
                              {tr(shield.label)}
                            </div>
                            <div className="text-[11px] text-slate-600 dark:text-slate-400 mt-0.5 leading-snug">
                              {tr(shield.detail)}
                            </div>
                          </div>
                          <button
                            type="button"
                            role="switch"
                            aria-checked={active}
                            onClick={() => {
                              if (active) {
                                if (!canModifyWeakeningPolicy(`Disable ${shield.label}`)) return;
                                if (
                                  (effectiveKioskForReadout.releaseMode ?? 'cooldown') === 'cooldown' &&
                                  (effectiveKioskForReadout.coolOffDelayMinutes ?? 0) > 0
                                ) {
                                  void scheduleRemoteCooldown(
                                    'weaken_shield',
                                    `Disable ${shield.label}`,
                                    shield.key
                                  );
                                  return;
                                }
                              }
                              void applySettingAction(
                                (curr) => ({
                                  ...curr,
                                  blockerShields: {
                                    ...curr.blockerShields,
                                    [shield.key]: !active,
                                  },
                                }),
                                tr('{label} {state} remotely.', {
                                  label: tr(shield.label),
                                  state: !active ? tr('enabled') : tr('disabled'),
                                })
                              );
                            }}
                            className={`min-h-10 min-w-[68px] px-3 py-1.5 rounded-lg border text-xs font-semibold shrink-0 whitespace-nowrap ${
                              active
                                ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                                : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-600 text-slate-600 dark:text-slate-300'
                            }`}
                          >
                            {active ? tr('On') : tr("Off")}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                </div>

                {/* Strong Admin Restrictions (UserManager) */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
                  <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                    {tr("Strong Admin Restrictions (UserManager)")}
                  </div>
                  <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
                    {ADMIN_RESTRICTION_TOGGLES.map((item) => {
                      const active =
                        (effectiveKioskForReadout.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS)[item.key];
                      return (
                        <div
                          key={item.key}
                          className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 flex items-center justify-between gap-3"
                        >
                          <div className="min-w-0">
                            <div className="text-xs font-semibold text-slate-900 dark:text-slate-100 leading-snug">
                              {tr(item.label)}
                            </div>
                            <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400 mt-0.5 break-all">
                              {item.key}
                            </div>
                          </div>
                          <button
                            type="button"
                            role="switch"
                            aria-checked={active}
                            onClick={() =>
                              void applySettingAction(
                                (curr) => ({
                                  ...curr,
                                  adminRestrictions: {
                                    ...(curr.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS),
                                    [item.key]: !active,
                                  },
                                }),
                                tr('{label} {state} remotely.', {
                                  label: tr(item.label),
                                  state: !active ? tr('enabled') : tr('disabled'),
                                })
                              )
                            }
                            className={`min-h-10 min-w-[68px] px-3 py-1.5 rounded-lg border text-xs font-semibold shrink-0 whitespace-nowrap ${
                              active
                                ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                                : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-600 text-slate-600 dark:text-slate-300'
                            }`}
                          >
                            {active ? tr('On') : tr("Off")}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                </div>

                {/* Hardware & Anti-Tamper Lockdown */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3">
                  <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                    {tr("Hardware & Anti-Tamper Lockdown")}
                  </div>
                  <div className="grid grid-cols-1 lg:grid-cols-2 gap-3">
                    {HARDWARE_LOCK_TOGGLES.map((item) => {
                      const rawValue =
                        (effectiveKioskForReadout.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS)[item.key];
                      const active = item.invertDisplay ? !rawValue : rawValue;
                      return (
                        <div
                          key={item.key}
                          className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 flex items-center justify-between gap-3"
                        >
                          <span className="text-xs font-semibold text-slate-900 dark:text-slate-100 min-w-0 leading-snug">
                            {tr(item.label)}
                          </span>
                          <button
                            type="button"
                            role="switch"
                            aria-checked={active}
                            onClick={() =>
                              void applySettingAction(
                                (curr) => ({
                                  ...curr,
                                  hardwareLocks: {
                                    ...(curr.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS),
                                    [item.key]: !rawValue,
                                  },
                                }),
                                tr('{label} {state} remotely.', {
                                  label: tr(item.label),
                                  state: !active ? tr('enabled') : tr('disabled'),
                                })
                              )
                            }
                            className={`min-h-10 min-w-[68px] px-3 py-1.5 rounded-lg border text-xs font-semibold shrink-0 whitespace-nowrap ${
                              active
                                ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                                : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-600 text-slate-600 dark:text-slate-300'
                            }`}
                          >
                            {active ? tr('On') : tr("Off")}
                          </button>
                        </div>
                      );
                    })}
                  </div>
                </div>

                {/* Scheduled Quiet Hours */}
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    const parsed = downtimeHoursSchema.safeParse({
                      startHour: downtimeStartDraft,
                      endHour: downtimeEndDraft,
                    });
                    if (!parsed.success) {
                      setActionFeedback({
                        type: 'error',
                        text: tr(parsed.error.issues[0]?.message ?? 'Enter valid hours (0–23).'),
                      });
                      return;
                    }
                    const { startHour: start, endHour: end } = parsed.data;
                    setDowntimeStartDraft(String(start));
                    setDowntimeEndDraft(String(end));
                    void applySettingAction(
                      (curr) => ({
                        ...curr,
                        downtimeSchedule: {
                          ...(curr.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE),
                          startHour: start,
                          endHour: end,
                        },
                      }),
                      tr('Saved Quiet Hours window.')
                    );
                  }}
                  className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-bold text-slate-900 dark:text-slate-100">
                      {tr("Scheduled Quiet Hours (Downtime)")}
                    </span>
                    <button
                      type="button"
                      role="switch"
                      aria-checked={(effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).enabled}
                      onClick={() => {
                        const prev = effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
                        void applySettingAction(
                          (curr) => ({
                            ...curr,
                            downtimeSchedule: {
                              ...(curr.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE),
                              enabled: !prev.enabled,
                            },
                          }),
                          tr('{label} {state} remotely.', {
                            label: tr('Scheduled Quiet Hours (Downtime)'),
                            state: !prev.enabled ? tr('enabled') : tr('disabled'),
                          })
                        );
                      }}
                      className={`min-h-10 min-w-[68px] px-3 py-1.5 rounded-lg border text-xs font-semibold shrink-0 whitespace-nowrap ${
                        (effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).enabled
                          ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                          : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-600 text-slate-600 dark:text-slate-300'
                      }`}
                    >
                      {(effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).enabled
                        ? tr('On')
                        : tr('Off')}
                    </button>
                  </div>
                  <div className="grid grid-cols-2 sm:flex sm:flex-wrap sm:items-end gap-2.5">
                    <div className="space-y-1">
                      <label
                        htmlFor="pc-downtime-start"
                        className="block text-[11px] font-medium text-slate-600 dark:text-slate-400"
                      >
                        {tr("Start Hour (0–23)")}
                      </label>
                      <input
                        id="pc-downtime-start"
                        type="number"
                        min={0}
                        max={23}
                        value={downtimeStartDraft}
                        onChange={(e) => setDowntimeStartDraft(e.target.value)}
                        className="w-full sm:w-24 h-10 px-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 text-xs font-mono"
                      />
                    </div>
                    <div className="space-y-1">
                      <label
                        htmlFor="pc-downtime-end"
                        className="block text-[11px] font-medium text-slate-600 dark:text-slate-400"
                      >
                        {tr("End Hour (0–23)")}
                      </label>
                      <input
                        id="pc-downtime-end"
                        type="number"
                        min={0}
                        max={23}
                        value={downtimeEndDraft}
                        onChange={(e) => setDowntimeEndDraft(e.target.value)}
                        className="w-full sm:w-24 h-10 px-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 text-xs font-mono"
                      />
                    </div>
                    <button
                      type="submit"
                      className="col-span-2 sm:col-span-1 h-10 w-full sm:w-auto px-4 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 text-white text-xs font-semibold whitespace-nowrap"
                    >
                      {tr("Save")}
                    </button>
                    <label className="col-span-2 sm:ms-auto inline-flex min-h-10 items-center gap-2 text-xs text-slate-700 dark:text-slate-300 cursor-pointer">
                      <input
                        type="checkbox"
                        checked={
                          (effectiveKioskForReadout.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE).simulateActiveNow
                        }
                        onChange={(e) =>
                          void applySettingAction(
                            (curr) => ({
                              ...curr,
                              downtimeSchedule: {
                                ...(curr.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE),
                                simulateActiveNow: e.target.checked,
                              },
                            }),
                            tr('{label} {state} remotely.', {
                              label: tr('Simulate Quiet Hours active right now (test mode)'),
                              state: e.target.checked ? tr('enabled') : tr('disabled'),
                            })
                          )
                        }
                        className="h-4 w-4 rounded border-slate-300 dark:border-slate-700"
                      />
                      <span>{tr("Simulate Quiet Hours active right now (test mode)")}</span>
                    </label>
                  </div>
                </form>

                {/* Allowed Apps & Per-App Limits */}
                <div className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                      {tr("Allowed Apps & Daily Time Caps")}
                    </div>
                    <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400 tabular-nums">
                      {appsPagination.totalItems} {tr("apps")}
                    </span>
                  </div>
                  <div className="divide-y divide-slate-100 dark:divide-slate-800">
                    {appsPagination.items.map((app) => {
                      const allowed = effectiveKioskForReadout.allowedPackages.includes(app.packageName);
                      const isPinProtected =
                        effectiveKioskForReadout.allowedApps?.[app.packageName]?.passwordProtected === true;
                      const limitMins = effectiveKioskForReadout.appTimeLimits[app.packageName] ?? 0;
                      const remSec = getAppRemainingSeconds(effectiveKioskForReadout, app.packageName);
                      return (
                        <div
                          key={app.packageName}
                          className="py-3 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2.5"
                        >
                          <div className="min-w-0">
                            <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">{app.label}</div>
                            <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400 break-all">
                              {app.packageName}
                              {remSec !== null ? ` · ${tr('{m}m left today', { m: Math.ceil(remSec / 60) })}` : ''}
                            </div>
                          </div>
                          <div className="flex flex-wrap items-center gap-2 w-full sm:w-auto shrink-0">
                            <select
                              aria-label={tr('Remote daily limit for {label}', { label: app.label })}
                              value={limitMins}
                              onChange={(e) => {
                                const nextMins = Number.parseInt(e.target.value, 10);
                                if (strictMinsLeft > 0 && limitMins > 0 && (nextMins === 0 || nextMins > limitMins)) {
                                  setActionFeedback({
                                    type: 'error',
                                    text: tr('Strict Anti-Relapse Lock prevents raising or removing limits for {m}m.', { m: strictMinsLeft }),
                                  });
                                  return;
                                }
                                void applySettingAction((curr) => {
                                  const nextLimits = { ...curr.appTimeLimits };
                                  if (nextMins <= 0) delete nextLimits[app.packageName];
                                  else nextLimits[app.packageName] = nextMins;
                                  return { ...curr, appTimeLimits: nextLimits };
                                }, tr('Updated {label} daily cap to {cap}.', {
                                  label: app.label,
                                  cap: nextMins > 0 ? tr('{m}m', { m: nextMins }) : tr("Unlimited"),
                                }));
                              }}
                              className="flex-1 sm:flex-initial h-10 px-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 text-xs font-mono"
                            >
                              <option value={0}>{tr("Unlimited")}</option>
                              <option value={5}>{tr('{m}m/day', { m: 5 })}</option>
                              <option value={15}>{tr('{m}m/day', { m: 15 })}</option>
                              <option value={30}>{tr('{m}m/day', { m: 30 })}</option>
                              <option value={60}>{tr('{m}m/day', { m: 60 })}</option>
                              <option value={120}>{tr('{m}m/day', { m: 120 })}</option>
                            </select>
                            <button
                              type="button"
                              role="switch"
                              aria-checked={allowed && isPinProtected}
                              aria-label={tr('Require Admin PIN to open {label}', { label: app.label })}
                              title={
                                allowed
                                  ? tr('Require Admin PIN before opening this app')
                                  : tr('Allow this app on Kiosk Home to enable PIN lock')
                              }
                              disabled={remoteSavingBusy || !allowed}
                              onClick={() =>
                                void applySettingAction(
                                  (curr) => ({
                                    ...curr,
                                    allowedApps: {
                                      ...(curr.allowedApps ?? {}),
                                      [app.packageName]: { passwordProtected: !isPinProtected },
                                    },
                                  }),
                                  tr('{label} PIN lock {state} remotely.', {
                                    label: app.label,
                                    state: !isPinProtected ? tr('enabled') : tr('disabled'),
                                  })
                                )
                              }
                              className={`min-h-10 px-2.5 rounded-lg border text-xs font-semibold inline-flex items-center justify-center gap-1 whitespace-nowrap disabled:opacity-45 ${
                                allowed && isPinProtected
                                  ? 'bg-amber-50 dark:bg-amber-950/60 border-amber-300 dark:border-amber-700 text-amber-800 dark:text-amber-300'
                                  : 'bg-white dark:bg-slate-800 border-slate-300 dark:border-slate-600 text-slate-700 dark:text-slate-300'
                              }`}
                            >
                              <Lock className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                              <span>{allowed && isPinProtected ? tr('PIN Locked') : tr('PIN Lock')}</span>
                            </button>
                            <button
                              type="button"
                              role="switch"
                              aria-checked={allowed}
                              aria-label={tr('Allow {label} on kiosk home', { label: app.label })}
                              disabled={remoteSavingBusy}
                              onClick={() =>
                                void applySettingAction(
                                  (curr) => ({
                                    ...curr,
                                    allowedPackages: allowed
                                      ? curr.allowedPackages.filter((p) => p !== app.packageName)
                                      : [...curr.allowedPackages, app.packageName],
                                  }),
                                  tr('{action} {label} on Kiosk Home.', {
                                    action: allowed ? tr("Removed") : tr("Added"),
                                    label: app.label,
                                  })
                                )
                              }
                              className={`flex-1 sm:flex-initial min-w-[84px] h-10 px-3 rounded-lg border text-xs font-semibold whitespace-nowrap disabled:opacity-50 ${
                                allowed
                                  ? 'bg-sky-600 border-sky-600 text-white'
                                  : 'bg-white dark:bg-slate-800 border-slate-300 dark:border-slate-600 text-slate-700 dark:text-slate-300'
                              }`}
                            >
                              {allowed ? tr("Allowed") : tr("Hidden")}
                            </button>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                  {appsPagination.totalPages > 1 && (
                    <div className="pt-2 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between gap-2 text-xs">
                      <button
                        type="button"
                        disabled={!appsPagination.hasPrev}
                        onClick={() => setAppsPage(appsPagination.page - 1)}
                        className="min-h-10 px-3 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40"
                      >
                        {tr("Previous")}
                      </button>
                      <span className="font-mono text-[11px] text-slate-500 dark:text-slate-400 tabular-nums">
                        {tr('Page {p} of {total}', { p: appsPagination.page, total: appsPagination.totalPages })}
                      </span>
                      <button
                        type="button"
                        disabled={!appsPagination.hasNext}
                        onClick={() => setAppsPage(appsPagination.page + 1)}
                        className="min-h-10 px-3 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40"
                      >
                        {tr("Next")}
                      </button>
                    </div>
                  )}
                </div>

                {/* Browser Domains, Blocked Keywords & In-App Browser Whitelist */}
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    if (remoteSavingBusy) return;
                    const domainTokens = allowedDomainsDraft
                      .split(/[,\n]+/)
                      .map((raw) => raw.trim().toLowerCase())
                      .filter(Boolean)
                      .map((raw) => {
                        const stripped = raw.replace(/^https?:\/\//, '').split('/')[0]?.split(':')[0] ?? '';
                        return stripped.replace(/^\.+|\.+$/g, '');
                      })
                      .filter(Boolean);
                    const DOMAIN_RE = /^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/i;
                    const badDomain = domainTokens.find((d) => !DOMAIN_RE.test(d));
                    if (badDomain) {
                      setActionFeedback({
                        type: 'error',
                        text: tr('Invalid domain format: {d}', { d: badDomain }),
                      });
                      return;
                    }
                    const nextDomains = Array.from(new Set(domainTokens)).slice(0, 120);
                    if (nextDomains.length === 0) {
                      setActionFeedback({
                        type: 'error',
                        text: tr('Enter at least one valid allowed browser domain.'),
                      });
                      return;
                    }

                    const nextKeywords = Array.from(
                      new Set(
                        blockedKeywordsDraft
                          .split(/[,\n]+/)
                          .map((s) => s.trim().toLowerCase())
                          .filter(Boolean)
                      )
                    ).slice(0, 100);
                    const prevKeywords = effectiveKioskForReadout.blockerShields.blockedKeywords;
                    if (
                      strictMinsLeft > 0 &&
                      prevKeywords.some((kw) => !nextKeywords.includes(kw.toLowerCase()))
                    ) {
                      setActionFeedback({
                        type: 'error',
                        text: tr('Strict Anti-Relapse Lock active ({m}m left) — blocked keywords cannot be removed.', {
                          m: strictMinsLeft,
                        }),
                      });
                      return;
                    }

                    const whitelistTokens = inAppWhitelistDraft
                      .split(/[,\n]+/)
                      .map((s) => s.trim())
                      .filter(Boolean);
                    const PKG_RE = /^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$/;
                    const badPkg = whitelistTokens.find((pkg) => !PKG_RE.test(pkg));
                    if (badPkg) {
                      setActionFeedback({
                        type: 'error',
                        text: tr('Invalid package ID in whitelist: {pkg}', { pkg: badPkg }),
                      });
                      return;
                    }
                    const nextWhitelist = Array.from(new Set(whitelistTokens)).slice(0, 60);

                    void applySettingAction(
                      (curr) => ({
                        ...curr,
                        allowedDomains: nextDomains,
                        blockerShields: {
                          ...curr.blockerShields,
                          blockedKeywords: nextKeywords,
                          inAppBrowserWhitelist: nextWhitelist,
                        },
                      }),
                      tr('Saved remote browser domains & blocker lists.')
                    );
                  }}
                  className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-3"
                >
                  <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                    {tr("Web Domains, Blocked Keywords & In-App Whitelist")}
                  </div>
                  <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
                    <div className="space-y-1">
                      <label
                        htmlFor="pc-allowed-domains"
                        className="block text-[11px] font-medium text-slate-600 dark:text-slate-400"
                      >
                        {tr("Kiosk Browser Allowed Domains")}
                      </label>
                      <textarea
                        id="pc-allowed-domains"
                        rows={2}
                        disabled={remoteSavingBusy}
                        value={allowedDomainsDraft}
                        onChange={(e) => setAllowedDomainsDraft(e.target.value)}
                        placeholder="wikipedia.org, khanacademy.org"
                        className="w-full p-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 font-mono text-xs disabled:opacity-50"
                      />
                    </div>
                    <div className="space-y-1">
                      <label
                        htmlFor="pc-blocked-keywords"
                        className="block text-[11px] font-medium text-slate-600 dark:text-slate-400"
                      >
                        {tr("Blocked Search / URL Keywords")}
                      </label>
                      <textarea
                        id="pc-blocked-keywords"
                        rows={2}
                        disabled={remoteSavingBusy}
                        value={blockedKeywordsDraft}
                        onChange={(e) => setBlockedKeywordsDraft(e.target.value)}
                        placeholder="shorts, reels, incognito"
                        className="w-full p-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 font-mono text-xs disabled:opacity-50"
                      />
                    </div>
                    <div className="space-y-1">
                      <label
                        htmlFor="pc-inapp-whitelist"
                        className="block text-[11px] font-medium text-slate-600 dark:text-slate-400"
                      >
                        {tr("In-App Browser Whitelist (comma-separated packages)")}
                      </label>
                      <textarea
                        id="pc-inapp-whitelist"
                        rows={2}
                        disabled={remoteSavingBusy}
                        value={inAppWhitelistDraft}
                        onChange={(e) => setInAppWhitelistDraft(e.target.value)}
                        placeholder="com.Slack, org.mozilla.focus"
                        className="w-full p-2.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 font-mono text-xs disabled:opacity-50"
                      />
                    </div>
                  </div>
                  <div className="flex flex-wrap items-center justify-end gap-2">
                    <button
                      type="button"
                      disabled={remoteSavingBusy}
                      onClick={() => {
                        const cleanList = (raw: string, stripUrls = false) =>
                          Array.from(
                            new Set(
                              raw
                                .split(/[,\n\s]+/)
                                .map((s) => s.trim().toLowerCase())
                                .filter(Boolean)
                                .map((s) => (stripUrls ? s.replace(/^https?:\/\//, '').split('/')[0] ?? '' : s))
                                .filter(Boolean)
                            )
                          ).join(', ');
                        setAllowedDomainsDraft((d) => cleanList(d, true));
                        setBlockedKeywordsDraft((k) => cleanList(k, false));
                        setInAppWhitelistDraft((w) =>
                          Array.from(
                            new Set(w.split(/[,\n\s]+/).map((s) => s.trim()).filter(Boolean))
                          ).join(', ')
                        );
                      }}
                      className="h-10 w-full sm:w-auto px-3.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 text-xs font-semibold whitespace-nowrap"
                    >
                      {tr("Normalize & Dedupe Lists")}
                    </button>
                    <button
                      type="submit"
                      disabled={remoteSavingBusy}
                      className="h-10 w-full sm:w-auto px-4 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 disabled:opacity-50 text-white text-xs font-semibold whitespace-nowrap"
                    >
                      {remoteSavingBusy ? tr("Saving...") : tr("Save Blocker Lists")}
                    </button>
                  </div>
                </form>

                {/* Change Admin Password Remotely */}
                <form
                  onSubmit={(e) => {
                    e.preventDefault();
                    const parsedPin = adminPinValueSchema.safeParse(newPinDraft);
                    if (!parsedPin.success) {
                      setActionFeedback({
                        type: 'error',
                        text: tr(parsedPin.error.issues[0]?.message ?? 'New Admin Password must be 4 to 50 non-blank characters.'),
                      });
                      return;
                    }
                    if (parsedPin.data !== confirmPinDraft) {
                      setActionFeedback({ type: 'error', text: tr('New password confirmation does not match.') });
                      return;
                    }
                    const nextPin = parsedPin.data;
                    setNewPinDraft('');
                    setConfirmPinDraft('');
                    void applySettingAction(
                      (curr) => ({ ...curr, adminPin: nextPin }),
                      tr('Updated device Admin Password ({n} chars) & rotated salted hash.', { n: nextPin.length }),
                      { newPlainPin: nextPin }
                    );
                  }}
                  className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 space-y-2.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="text-xs font-bold text-slate-900 dark:text-slate-100">
                      {tr("Rotate Device Admin Password (4–50 chars)")}
                    </div>
                    <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400 tabular-nums">
                      {newPinDraft.length}/{MAX_ADMIN_PIN_LENGTH}
                    </span>
                  </div>
                  <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                    <div className="relative">
                      <input
                        type={showNewPinDraft ? 'text' : 'password'}
                        aria-label={tr("New Admin Password")}
                        disabled={remoteSavingBusy}
                        maxLength={MAX_ADMIN_PIN_LENGTH}
                        value={newPinDraft}
                        onChange={(e) => setNewPinDraft(e.target.value)}
                        placeholder={tr("New password (4–50 chars)")}
                        className="w-full h-10 ps-3 pe-11 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 font-mono text-xs disabled:opacity-50"
                      />
                      <button
                        type="button"
                        onClick={() => setShowNewPinDraft((prev) => !prev)}
                        aria-label={showNewPinDraft ? tr('Hide PIN') : tr('Show PIN')}
                        className="absolute end-0.5 top-1/2 -translate-y-1/2 min-h-10 min-w-10 flex items-center justify-center rounded text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200"
                      >
                        {showNewPinDraft ? (
                          <EyeOff className="w-3.5 h-3.5" aria-hidden="true" />
                        ) : (
                          <Eye className="w-3.5 h-3.5" aria-hidden="true" />
                        )}
                      </button>
                    </div>
                    <div className="relative">
                      <input
                        type={showConfirmPinDraft ? 'text' : 'password'}
                        aria-label={tr("Confirm new Admin Password")}
                        disabled={remoteSavingBusy}
                        maxLength={MAX_ADMIN_PIN_LENGTH}
                        value={confirmPinDraft}
                        onChange={(e) => setConfirmPinDraft(e.target.value)}
                        placeholder={tr("Confirm password")}
                        className="w-full h-10 ps-3 pe-11 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 font-mono text-xs disabled:opacity-50"
                      />
                      <button
                        type="button"
                        onClick={() => setShowConfirmPinDraft((prev) => !prev)}
                        aria-label={showConfirmPinDraft ? tr('Hide PIN') : tr('Show PIN')}
                        className="absolute end-0.5 top-1/2 -translate-y-1/2 min-h-10 min-w-10 flex items-center justify-center rounded text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-200"
                      >
                        {showConfirmPinDraft ? (
                          <EyeOff className="w-3.5 h-3.5" aria-hidden="true" />
                        ) : (
                          <Eye className="w-3.5 h-3.5" aria-hidden="true" />
                        )}
                      </button>
                    </div>
                    <button
                      type="submit"
                      disabled={remoteSavingBusy}
                      className="h-10 w-full px-4 rounded-lg bg-slate-900 dark:bg-sky-600 hover:bg-slate-800 dark:hover:bg-sky-500 disabled:opacity-50 text-white text-xs font-semibold whitespace-nowrap"
                    >
                      {remoteSavingBusy ? tr("Saving...") : tr("Save New Password")}
                    </button>
                  </div>
                </form>
              </motion.div>
            )}
            </AnimatePresence>
          </section>

          {/* Device Audit Events Timeline */}
          {auditEvents.length > 0 && (
            <section className="surface p-5 space-y-3">
              <div className="flex items-center justify-between gap-2 pb-2 border-b border-slate-200 dark:border-slate-800">
                <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                  {tr('Audit Events Timeline')}
                </h3>
                <span className="text-xs font-mono tabular-nums text-slate-500 dark:text-slate-400">
                  {auditEvents.length} {tr('entries')}
                </span>
              </div>
              <div className="divide-y divide-slate-100 dark:divide-slate-800 max-h-48 overflow-y-auto">
                {auditEvents.slice(0, 15).map((entry) => (
                  <div key={entry.id} className="py-2 flex items-start justify-between gap-3 text-xs">
                    <div className="min-w-0">
                      <span className="font-mono text-[11px] font-semibold uppercase text-sky-700 dark:text-sky-400 me-2">
                        {entry.type}
                      </span>
                      <span className="text-slate-800 dark:text-slate-200">{tr(entry.detail)}</span>
                    </div>
                    <span className="font-mono text-[11px] text-slate-500 dark:text-slate-400 shrink-0 tabular-nums">
                      {new Date(entry.atMs).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                    </span>
                  </div>
                ))}
              </div>
            </section>
          )}
    </div>
  );
};
