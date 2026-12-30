import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Activity,
  Check,
  CheckCircle2,
  Clock,
  Copy,
  Eye,
  EyeOff,
  Layers,
  Lock,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Smartphone,
  Timer,
  Trash2,
  Unlock,
  UserCheck,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import { EASE_SETTLE, SPRING_SNAPPY } from './MotionPrimitives';
import {
  AllyConfig,
  BLOCKED_DISTRACTION_DOMAINS,
  BlockerShieldToggleKey,
  COOL_OFF_DELAY_OPTIONS,
  CoolOffDelayMinutes,
  DEFAULT_ADMIN_RESTRICTIONS,
  DEFAULT_ALLY_CONFIG,
  DEFAULT_BLOCKER_SHIELDS,
  DEFAULT_DOWNTIME_SCHEDULE,
  DEFAULT_HARDWARE_LOCKS,
  DISTRUST_TIER1_THRESHOLD,
  DISTRUST_TIER2_THRESHOLD,
  DowntimeSchedule,
  FamilyDnsMode,
  HardwareLockPolicyKey,
  KIOSK_BROWSER_PACKAGE,
  KioskOperationMode,
  KioskState,
  PROTECTION_PROFILES,
  ProtectionProfileId,
  ReleaseFrictionMode,
  RestrictionKey,
  UNSUPPORTED_BROWSER_PACKAGES,
  formatAllyDigestText,
  getAllInstalledApps,
  getAppRemainingSeconds,
  getEnforcedRestrictions,
  getFocusBlockRemainingMinutes,
  getLockTaskWhitelist,
  getPanicLockRemainingMinutes,
  getPendingCoolOffRemainingSeconds,
  getPinLockoutRemainingSeconds,
  getStrictShieldRemainingMinutes,
  getTamperWarningEvents,
  isDowntimeActive,
} from '../utils/kioskEngine';
import { useI18n } from '../i18n/LocaleProvider';
import { DEFAULT_PAGE_SIZE, paginateItems } from '../utils/pagination';
import { AppTimerPolicy } from '../utils/appTimerEngine';
import { AppTimersPanel } from './AppTimersPanel';
import type { GuardSuiteBundle } from '../utils/guardSuiteEngine';
import { GuardSuitePanel } from './GuardSuitePanel';

function formatCoolOffOptionLabel(minutes: number): string {
  if (minutes <= 0) return 'Off';
  if (minutes < 60) return `${minutes}m`;
  if (minutes < 1440) return `${Math.round(minutes / 60)}h`;
  return `${Math.round(minutes / 1440)}d`;
}

interface PolicyInspectorPanelProps {
  state: KioskState;
  cleanStreakDays?: number;
  onToggleDeviceOwner: () => { ok: boolean; error?: string; pending?: boolean };
  onApplyProtectionProfile: (profileId: ProtectionProfileId) => void;
  onSetCoolOffDelay: (minutes: CoolOffDelayMinutes) => { ok: boolean; error?: string };
  onCancelPendingCoolOff: () => void;
  onCompletePendingCoolOff: () => { ok: boolean; error?: string };
  onUpdateAllyConfig: (patch: Partial<AllyConfig>) => void;
  onClearAllyAlerts: () => void;
  onSetReleaseMode?: (mode: ReleaseFrictionMode) => { ok: boolean; error?: string };
  onToggleVpnDns?: () => void;
  onToggleEssentialUtilityExemptions?: () => void;
  onToggleMonochromeLauncher?: () => void;
  onUpdateTrustedWifiSsids?: (ssids: string[]) => void;
  onSimulateReboot: () => void;
  onToggleOrientation: () => void;
  onToggleFontScale: () => void;
  onToggleAdminRestriction: (key: RestrictionKey) => void;
  onToggleHardwarePolicy: (key: HardwareLockPolicyKey) => void;
  onToggleBlockerShield: (key: BlockerShieldToggleKey) => { ok: boolean; error?: string; pending?: boolean };
  onSetFamilyDnsMode: (mode: FamilyDnsMode) => { ok: boolean; error?: string; pending?: boolean };
  onTestInAppBrowser: (packageName: string) => { allowed: boolean; reason: string };
  onSetAppTimeLimit: (packageName: string, minutes: number) => { ok: boolean; error?: string };
  onUpdateAppTimerPolicy?: (policy: AppTimerPolicy) => { ok: boolean; error?: string };
  onUpdateGuardSuiteBundle?: (bundle: GuardSuiteBundle) => { ok: boolean; error?: string };
  onResetAppUsage: (packageName: string) => { ok: boolean; error?: string };
  onUpdateDowntimeSchedule: (patch: Partial<DowntimeSchedule>) => { ok: boolean; error?: string };
  onSetFocusBlockSession: (minutes: number) => { ok: boolean; error?: string };
  onAdvanceAppUsage: (packageName: string, deltaSeconds: number) => void;
  onTriggerPanic: () => void;
  onClearPanicLockdown: () => void;
  onResetTamperDiagnostics: () => void;
  onSimulateRapidAdminToggles: () => void;
  onSetKioskMode: (mode: KioskOperationMode) => void;
  onResetAll: () => void;
}

const RESTRICTION_META: Record<
  RestrictionKey,
  { title: string; detail: string }
> = {
  DISALLOW_SAFE_BOOT: {
    title: 'UserManager.DISALLOW_SAFE_BOOT',
    detail: 'Blocks booting into Android Safe Mode to bypass the kiosk launcher.',
  },
  DISALLOW_FACTORY_RESET: {
    title: 'UserManager.DISALLOW_FACTORY_RESET',
    detail: 'Prevents wiping the device via Settings or hardware recovery triggers.',
  },
  DISALLOW_ADD_USER: {
    title: 'UserManager.DISALLOW_ADD_USER',
    detail: 'Disables creating secondary or guest user profiles.',
  },
  DISALLOW_APPS_CONTROL: {
    title: 'UserManager.DISALLOW_APPS_CONTROL',
    detail: 'Blocks modifying, force-stopping, or uninstalling apps unless unlocked by Admin Passcode.',
  },
};

const HARDWARE_POLICY_ROWS: {
  key: HardwareLockPolicyKey;
  apiCall: string;
  detail: string;
  requiresDeviceOwner: boolean;
  invertDisplay?: boolean;
}[] = [
  {
    key: 'statusBarDisabled',
    apiCall: 'dpm.setStatusBarDisabled(admin, true)',
    detail: 'Blocks pulling down notification shade, Quick Settings toggles, and system alerts.',
    requiresDeviceOwner: true,
  },
  {
    key: 'usbTransferBlocked',
    apiCall: 'UserManager.DISALLOW_USB_FILE_TRANSFER + MOUNT_PHYSICAL_MEDIA',
    detail: 'Prevents sideloading APKs or extracting files via MTP/USB drives and SD cards.',
    requiresDeviceOwner: true,
  },
  {
    key: 'dateTimeLocked',
    apiCall: 'UserManager.DISALLOW_CONFIG_DATE_TIME',
    detail: 'Prevents altering device clock to bypass daily sobriety streaks or scheduled locks.',
    requiresDeviceOwner: true,
  },
  {
    key: 'cameraDisabled',
    apiCall: 'dpm.setCameraDisabled(admin, true)',
    detail: 'Disables hardware camera access across all installed apps.',
    requiresDeviceOwner: true,
  },
  {
    key: 'keyguardDisabled',
    apiCall: 'dpm.setKeyguardDisabled(admin, true)',
    detail: 'Bypasses Android keyguard lockscreen for instant dedicated terminal boot.',
    requiresDeviceOwner: true,
  },
  {
    key: 'screenCaptureDisabled',
    apiCall: 'dpm.setScreenCaptureDisabled(admin, true)',
    detail: 'Blocks screenshots and screen recording across kiosk sessions.',
    requiresDeviceOwner: true,
  },
  {
    key: 'keepScreenAwake',
    apiCall: 'WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON',
    detail: 'Keeps display awake during continuous kiosk check-in or deep focus timers.',
    requiresDeviceOwner: false,
  },
  {
    key: 'blockPasswordClipboard',
    apiCall: 'PinEditText.allowUnlockClipboard(true by default)',
    detail: 'Allow copy, cut, paste, select all, and clipboard bar on Admin, locked app, and lock screen password prompts. Turn Off to block them later.',
    requiresDeviceOwner: false,
    invertDisplay: true,
  },
];

const BLOCKER_SHIELD_ROWS: {
  key: BlockerShieldToggleKey;
  apiCall: string;
  detail: string;
}[] = [
  {
    key: 'disablePornOnBrowsers',
    apiCall: 'dpm.setApplicationRestrictions("com.android.chrome", SafeSearch=true, Incognito=1)',
    detail: 'Forces Google SafeSearch, Strict YouTube Restricted Mode, URLBlocklist & disables Incognito.',
  },
  {
    key: 'blockInAppBrowsers',
    apiCall: 'KioskGuardAccessibilityService.blockInAppBrowsers(whitelistOnly=true)',
    detail: 'Blocks CustomTabs and embedded WebViews inside social/messaging apps unless whitelisted.',
  },
  {
    key: 'blockAllInAppBrowsers',
    apiCall: 'KioskGuardAccessibilityService.blockAllInAppBrowsers(allApps=true)',
    detail: 'Disables CustomTabs, Trusted Web Activities, and embedded in-app WebViews across external apps except apps on the In-App Browser Whitelist.',
  },
  {
    key: 'blockUnsupportedBrowsers',
    apiCall: `dpm.setPackagesSuspended([Firefox, Brave, Opera, DuckDuckGo, Tor])`,
    detail: 'Suspends unmonitored privacy/alternative browsers so web filters cannot be bypassed.',
  },
  {
    key: 'blockShortFormFeeds',
    apiCall: 'KioskGuard.blockShortFormFeeds(/shorts, /reels, TikTok)',
    detail: 'Blocks infinite-scroll short-form video feeds while preserving productive search & study.',
  },
];

type PolicySection = 'device' | 'access' | 'limits' | 'locks' | 'diagnostics';

const POLICY_SECTIONS: { id: PolicySection; label: string; Icon: React.ElementType }[] = [
  { id: 'device', label: 'Device', Icon: Smartphone },
  { id: 'access', label: 'Shields', Icon: ShieldCheck },
  { id: 'limits', label: 'Limits', Icon: Timer },
  { id: 'locks', label: 'Locks', Icon: Lock },
  { id: 'diagnostics', label: 'Diagnostics', Icon: Activity },
];

export const PolicyInspectorPanel: React.FC<PolicyInspectorPanelProps> = ({
  state,
  cleanStreakDays = 0,
  onToggleDeviceOwner,
  onApplyProtectionProfile,
  onSetCoolOffDelay,
  onCancelPendingCoolOff,
  onCompletePendingCoolOff,
  onUpdateAllyConfig,
  onClearAllyAlerts,
  onSetReleaseMode,
  onToggleVpnDns,
  onToggleEssentialUtilityExemptions,
  onToggleMonochromeLauncher,
  onUpdateTrustedWifiSsids,
  onSimulateReboot,
  onToggleOrientation,
  onToggleFontScale,
  onToggleAdminRestriction,
  onToggleHardwarePolicy,
  onToggleBlockerShield,
  onSetFamilyDnsMode,
  onTestInAppBrowser,
  onSetAppTimeLimit,
  onUpdateAppTimerPolicy,
  onUpdateGuardSuiteBundle,
  onResetAppUsage,
  onUpdateDowntimeSchedule,
  onSetFocusBlockSession,
  onAdvanceAppUsage,
  onTriggerPanic,
  onClearPanicLockdown,
  onResetTamperDiagnostics,
  onSimulateRapidAdminToggles,
  onSetKioskMode,
  onResetAll,
}) => {
  const { tr } = useI18n();
  const [deviceAlert, setDeviceAlert] = useState<string | null>(null);
  const [blockerAlert, setBlockerAlert] = useState<string | null>(null);
  const [limitAlert, setLimitAlert] = useState<string | null>(null);
  const [allyCopied, setAllyCopied] = useState(false);
  const [showHiddenScore, setShowHiddenScore] = useState(false);
  const [coolOffTickMs, setCoolOffTickMs] = useState(() => Date.now());
  const restrictions = getEnforcedRestrictions(state);
  const hardwareLocks = state.hardwareLocks ?? DEFAULT_HARDWARE_LOCKS;
  const shields = state.blockerShields ?? DEFAULT_BLOCKER_SHIELDS;
  const downtime = state.downtimeSchedule ?? DEFAULT_DOWNTIME_SCHEDULE;
  const allyConfig = state.allyConfig ?? DEFAULT_ALLY_CONFIG;
  const allyAlertLog = state.allyAlertLog ?? [];
  const lockTaskWhitelist = getLockTaskWhitelist(state);
  const strictLockRemaining = getStrictShieldRemainingMinutes(state);
  const focusBlockRemaining = getFocusBlockRemainingMinutes(state);
  const panicLockRemaining = getPanicLockRemainingMinutes(state);
  const downtimeActive = isDowntimeActive(state);
  const limitedPackages = Object.entries(state.appTimeLimits ?? {}).filter(([, mins]) => mins > 0);
  const allApps = getAllInstalledApps(state);
  const tamperEvents = getTamperWarningEvents(state);
  const pinLockoutSeconds = getPinLockoutRemainingSeconds(state);
  const escalationTier = state.tamperEscalationTier ?? 0;
  const hiddenScore = state.distrustScore ?? 0;

  useEffect(() => {
    if (!state.pendingProtectionDisable) return;
    setCoolOffTickMs(Date.now());
    const id = window.setInterval(() => setCoolOffTickMs(Date.now()), 1000);
    return () => window.clearInterval(id);
  }, [state.pendingProtectionDisable]);

  const pendingCoolOffSeconds = getPendingCoolOffRemainingSeconds(state, coolOffTickMs);

  const activeHardwareCount = HARDWARE_POLICY_ROWS.filter((row) => {
    const enabled = row.invertDisplay ? !hardwareLocks[row.key] : hardwareLocks[row.key];
    return enabled && (!row.requiresDeviceOwner || state.isDeviceOwner);
  }).length;

  const activeBlockerCount = BLOCKER_SHIELD_ROWS.filter((row) => shields[row.key]).length;
  const [policySection, setPolicySection] = useState<PolicySection>('device');
  const [eventsPage, setEventsPage] = useState(1);
  const cooldownRef = useRef<Record<string, number>>({});
  const canTrigger = (key: string, cooldownMs = 400): boolean => {
    const now = Date.now();
    const last = cooldownRef.current[key] ?? 0;
    if (now - last < cooldownMs) return false;
    cooldownRef.current[key] = now;
    return true;
  };
  const eventsPagination = useMemo(
    () => paginateItems(state.events, eventsPage, DEFAULT_PAGE_SIZE),
    [state.events, eventsPage]
  );

  const handleCopyAllyDigest = () => {
    const digest = formatAllyDigestText(state);
    if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
      void navigator.clipboard.writeText(digest).catch(() => {});
    }
    setAllyCopied(true);
    window.setTimeout(() => setAllyCopied(false), 2000);
  };

  return (
    <div className="space-y-5">
      {state.pendingProtectionDisable && (
        <div
          role="status"
          data-testid="pending-cooloff-banner"
          className="surface border-amber-300 dark:border-amber-700 bg-amber-50/90 dark:bg-amber-950/50 p-4 flex flex-wrap items-center justify-between gap-3"
        >
          <div className="flex items-start gap-2.5 min-w-0">
            <Clock className="w-4 h-4 text-amber-700 dark:text-amber-300 mt-0.5 shrink-0" aria-hidden="true" />
            <div className="min-w-0">
              <div className="text-xs font-bold text-amber-950 dark:text-amber-100">
                {tr('Strict Cool-Off Pending: {label}', { label: state.pendingProtectionDisable.label })}
              </div>
              <div className="text-[11px] text-amber-900 dark:text-amber-200 mt-0.5 tabular-nums">
                {pendingCoolOffSeconds > 0
                  ? tr('Protection remains enforced for {m}m {s}s before this change can apply.', {
                      m: Math.floor(pendingCoolOffSeconds / 60),
                      s: pendingCoolOffSeconds % 60,
                    })
                  : tr('Cool-off wait finished. Confirm below to apply the requested change.')}
              </div>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              onClick={onCancelPendingCoolOff}
              className="min-h-9 px-3 py-1.5 rounded-lg bg-slate-900 dark:bg-sky-600 text-white text-xs font-semibold hover:bg-slate-800 dark:hover:bg-sky-500"
            >
              {tr('Keep Protection')}
            </button>
            <button
              type="button"
              disabled={pendingCoolOffSeconds > 0}
              onClick={() => {
                const res = onCompletePendingCoolOff();
                setDeviceAlert(res.ok ? null : res.error ?? null);
              }}
              className="min-h-9 px-3 py-1.5 rounded-lg border border-amber-400 dark:border-amber-700 bg-white dark:bg-slate-900 text-xs font-semibold text-amber-950 dark:text-amber-100 disabled:opacity-50"
            >
              {tr('Confirm Disable')}
            </button>
          </div>
        </div>
      )}

      <div
        role="tablist"
        aria-label={tr("Policy groups")}
        className="relative grid grid-cols-2 sm:flex sm:max-w-full sm:flex-wrap items-center gap-1 rounded-xl border border-slate-200/80 bg-slate-100/70 p-1 dark:border-white/10 dark:bg-white/[0.04]"
      >
        {POLICY_SECTIONS.map((tab) => {
          const active = policySection === tab.id;
          const Icon = tab.Icon;
          return (
            <motion.button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={active}
              whileTap={{ scale: 0.96 }}
              transition={{ duration: 0.12, ease: EASE_SETTLE }}
              onClick={() => setPolicySection(tab.id)}
              className={`relative min-h-10 inline-flex items-center justify-center sm:justify-start gap-1.5 whitespace-nowrap rounded-lg px-2.5 sm:px-3 py-2 text-xs sm:text-[13px] font-medium transition-colors ${
                active
                  ? 'text-slate-900 dark:text-white'
                  : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
              }`}
            >
              {active && (
                <motion.span
                  layoutId="policy-section-pill"
                  transition={SPRING_SNAPPY}
                  className="absolute inset-0 rounded-lg bg-white shadow-sm dark:bg-slate-800"
                  aria-hidden="true"
                />
              )}
              <Icon className="relative z-10 h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span className="relative z-10 truncate">{tr(tab.label)}</span>
            </motion.button>
          );
        })}
      </div>

      <AnimatePresence mode="wait" initial={false}>
        <motion.div
          key={policySection}
          initial={{ opacity: 0, y: 6 }}
          animate={{ opacity: 1, y: 0 }}
          exit={{ opacity: 0, y: -4 }}
          transition={{ duration: 0.18, ease: EASE_SETTLE }}
          className="space-y-5"
        >
      {policySection === 'device' && (<>
      {/* Device Controls */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-3 pb-4 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h2 className="text-base font-bold text-slate-900 dark:text-slate-100">{tr("Device Policy Controller")}</h2>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{"\n              "}{tr("Test Device Owner provisioning, kiosk operation modes, hardware locks, and reboot recovery.")}{"\n            "}</p>
          </div>
          <button
            type="button"
            onClick={onResetAll}
            className="min-h-10 px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-800 inline-flex items-center gap-1.5 whitespace-nowrap"
          >
            <RotateCcw className="w-3.5 h-3.5" aria-hidden="true" />
            <span>{tr("Reset State")}</span>
          </button>
        </div>

        {deviceAlert && (
          <div
            role="status"
            className="mt-3 p-2.5 rounded-lg bg-amber-50 dark:bg-amber-950/60 border border-amber-200 dark:border-amber-800 text-xs text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2"
          >
            <span>{deviceAlert}</span>
            <button
              type="button"
              onClick={() => setDeviceAlert(null)}
              className="min-h-10 text-amber-900 dark:text-amber-300 font-semibold px-2.5 shrink-0"
            >
              {tr('Close')}
            </button>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 mt-4">
          <button
            type="button"
            role="switch"
            aria-checked={state.isDeviceOwner}
            onClick={() => {
              const res = onToggleDeviceOwner();
              setDeviceAlert(res.ok ? null : res.error ?? null);
            }}
            className={`min-h-[44px] px-4 py-2.5 rounded-lg border text-start flex items-center justify-between transition-colors ${
              state.isDeviceOwner
                ? 'border-sky-300 dark:border-sky-700 bg-sky-50/70 dark:bg-sky-950/50 text-slate-900 dark:text-slate-100'
                : 'border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/70 text-slate-700 dark:text-slate-300'
            }`}
          >
            <div>
              <div className="text-xs font-semibold">{tr("Device Owner Mode")}</div>
              <div className="text-[11px] text-slate-600 dark:text-slate-400">
                {state.isDeviceOwner ? tr("Provisioned (dpm active)") : tr("Not provisioned")}
              </div>
            </div>
            <span
              className={`text-xs font-semibold ${
                state.isDeviceOwner ? 'text-sky-700 dark:text-sky-400' : 'text-slate-600 dark:text-slate-400'
              }`}
            >
              {state.isDeviceOwner ? tr("Active") : tr("Inactive")}
            </span>
          </button>

          <button
            type="button"
            disabled={state.activeScreen === 'rebooting'}
            onClick={() => {
              if (!canTrigger('reboot', 500)) return;
              onSimulateReboot();
            }}
            className="min-h-[44px] px-4 py-2.5 rounded-lg border border-slate-900 dark:border-slate-700 bg-slate-900 dark:bg-slate-800 text-white hover:bg-slate-800 dark:hover:bg-slate-700 disabled:opacity-50 disabled:cursor-not-allowed transition-colors flex items-center justify-between gap-2"
          >
            <div className="text-start min-w-0">
              <div className="text-xs font-semibold">
                {state.activeScreen === 'rebooting' ? tr("Rebooting Device...") : tr("Simulate Device Reboot")}
              </div>
              <div className="text-[11px] text-slate-300 dark:text-slate-400">
                {tr("Fires LOCKED_BOOT_COMPLETED")}
              </div>
            </div>
            <RefreshCw
              className={`w-4 h-4 shrink-0 ${state.activeScreen === 'rebooting' ? 'animate-spin' : ''}`}
              aria-hidden="true"
            />
          </button>

          <button
            type="button"
            onClick={onToggleOrientation}
            className="min-h-[42px] px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950/60 hover:bg-slate-50 dark:hover:bg-slate-800 flex items-center justify-between text-xs"
          >
            <span className="font-medium text-slate-800 dark:text-slate-200 inline-flex items-center gap-1.5">
              <Smartphone className="w-3.5 h-3.5 text-slate-600 dark:text-slate-400" aria-hidden="true" />
              <span>{tr("Config Orientation")}</span>
            </span>
            <span className="font-mono font-semibold text-slate-900 dark:text-slate-100 capitalize">
              {state.orientation === 'portrait' ? tr('Portrait') : tr('Landscape')}
            </span>
          </button>

          <button
            type="button"
            onClick={onToggleFontScale}
            className="min-h-[42px] px-4 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-950/60 hover:bg-slate-50 dark:hover:bg-slate-800 flex items-center justify-between text-xs"
          >
            <span className="font-medium text-slate-800 dark:text-slate-200">{tr("Config Font Scale")}</span>
            <span className="font-mono font-semibold text-slate-900 dark:text-slate-100 tabular-nums">
              {state.fontScale}
            </span>
          </button>
        </div>

        {/* Kiosk Mode Selector */}
        <div className="mt-4 pt-4 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">{tr("Active Kiosk Boot Profile")}</div>
            <div className="text-[11px] text-slate-600 dark:text-slate-400">{"\n              "}{tr("Choose Multi-App Grid, Single-App Auto-Launch, or Locked Web Browser mode.")}{"\n            "}</div>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            {(
              [
                { id: 'multi_app', label: 'Multi-App' },
                { id: 'single_app', label: 'Single-App' },
                { id: 'kiosk_browser', label: 'Browser Only' },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                aria-pressed={state.kioskMode === opt.id}
                onClick={() => onSetKioskMode(opt.id)}
                className={`min-h-10 px-3 py-2 rounded-lg border text-xs font-semibold whitespace-nowrap transition-colors ${
                  state.kioskMode === opt.id
                    ? 'bg-sky-600 border-sky-600 text-white'
                    : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700'
                }`}
              >
                {tr(opt.label)}
              </button>
            ))}
          </div>
        </div>

        {/* Quick Protection Profiles (Work, Study, Deep Detox) */}
        <div className="mt-4 pt-4 border-t border-slate-100 dark:border-slate-800 space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <Layers className="w-3.5 h-3.5 text-sky-700 dark:text-sky-400" aria-hidden="true" />
              <span className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                {tr('Quick Protection Profiles')}
              </span>
            </div>
            <span className="text-[11px] text-slate-600 dark:text-slate-400">
              {state.activeProfile
                ? tr('Active: {p}', { p: tr(PROTECTION_PROFILES[state.activeProfile].label) })
                : tr('Custom policy')}
            </span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5" data-testid="quick-protection-profiles">
            {(['work', 'study', 'deep_detox'] as const).map((profileId) => {
              const preset = PROTECTION_PROFILES[profileId];
              const isSelected = state.activeProfile === profileId;
              return (
                <button
                  key={profileId}
                  type="button"
                  data-testid={`profile-preset-${profileId}`}
                  aria-pressed={isSelected}
                  onClick={() => {
                    onApplyProtectionProfile(profileId);
                    setDeviceAlert(
                      tr('Applied {label} protection preset.', { label: tr(preset.label) })
                    );
                  }}
                  className={`p-3 rounded-xl border text-start transition-colors flex flex-col justify-between gap-1.5 ${
                    isSelected
                      ? 'border-sky-500 bg-sky-50/90 dark:border-sky-500 dark:bg-sky-950/50'
                      : 'border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/60 hover:bg-slate-100/80 dark:hover:bg-slate-800'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-bold text-slate-900 dark:text-white">
                      {tr(preset.label)}
                    </span>
                    <span className="text-[11px] font-mono font-semibold text-sky-700 dark:text-sky-300">
                      {preset.focusMinutes}m
                    </span>
                  </div>
                  <p className="text-[11px] leading-snug text-slate-600 dark:text-slate-400">
                    {tr(preset.tagline)}
                  </p>
                </button>
              );
            })}
          </div>
        </div>

        {/* Release Friction Mode & Strict Mode Cool-Off Delay */}
        <div className="mt-4 pt-4 border-t border-slate-100 dark:border-slate-800 space-y-3">
          {onSetReleaseMode && (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="min-w-0">
                <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                  {tr('Release Friction Mode')}
                </div>
                <div className="text-[11px] text-slate-600 dark:text-slate-400">
                  {tr('Controls how shields or Device Owner can be weakened (24h Cooldown default).')}
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-1.5" data-testid="release-friction-modes">
                {(
                  [
                    { id: 'cooldown', label: 'Cooldown' },
                    { id: 'ironclad', label: 'Ironclad' },
                    { id: 'partner_cosign', label: 'Partner Co-Sign' },
                    { id: 'schedule_wifi', label: 'Schedule / Wi-Fi' },
                  ] as const
                ).map((modeOpt) => {
                  const active = (state.releaseMode ?? 'cooldown') === modeOpt.id;
                  return (
                    <button
                      key={modeOpt.id}
                      type="button"
                      aria-pressed={active}
                      onClick={() => {
                        const res = onSetReleaseMode(modeOpt.id);
                        setDeviceAlert(res.ok ? null : res.error ?? null);
                      }}
                      className={`min-h-10 px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap transition-colors ${
                        active
                          ? 'bg-sky-600 border-sky-600 text-white'
                          : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700'
                      }`}
                    >
                      {tr(modeOpt.label)}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="min-w-0">
              <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                {tr('Strict Mode Cool-Off Delay')}
              </div>
              <div className="text-[11px] text-slate-600 dark:text-slate-400">
                {tr('Requires waiting before Device Owner, web shields, or Family DNS can be weakened.')}
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-1.5" data-testid="cooloff-delay-options">
              {COOL_OFF_DELAY_OPTIONS.map((mins) => {
                const active = (state.coolOffDelayMinutes ?? 0) === mins;
                return (
                  <button
                    key={mins}
                    type="button"
                    aria-pressed={active}
                    onClick={() => {
                      const res = onSetCoolOffDelay(mins);
                      setDeviceAlert(res.ok ? null : res.error ?? null);
                    }}
                    className={`min-h-10 px-3 py-1.5 rounded-lg border text-xs font-mono font-semibold whitespace-nowrap transition-colors ${
                      active
                        ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                        : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700'
                    }`}
                  >
                    {mins === 0 ? tr('Off') : formatCoolOffOptionLabel(mins)}
                  </button>
                );
              })}
            </div>
          </div>

          {(onToggleVpnDns || onToggleEssentialUtilityExemptions || onToggleMonochromeLauncher) && (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5 pt-2">
              {onToggleVpnDns && (
                <button
                  type="button"
                  role="switch"
                  aria-checked={state.vpnDnsEnabled ?? true}
                  onClick={onToggleVpnDns}
                  className={`min-h-11 px-3 py-2 rounded-xl border text-start flex items-center justify-between gap-2 text-xs transition-colors ${
                    state.vpnDnsEnabled ?? true
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-900 dark:text-emerald-200'
                      : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200'
                  }`}
                >
                  <span className="font-semibold">{tr('Always-On DNS VPN')}</span>
                  <span className="font-mono text-[11px]">
                    {state.vpnDnsEnabled ?? true ? tr('On') : tr('Off')}
                  </span>
                </button>
              )}
              {onToggleEssentialUtilityExemptions && (
                <button
                  type="button"
                  role="switch"
                  aria-checked={state.essentialUtilityExemptions ?? true}
                  onClick={onToggleEssentialUtilityExemptions}
                  className={`min-h-11 px-3 py-2 rounded-xl border text-start flex items-center justify-between gap-2 text-xs transition-colors ${
                    state.essentialUtilityExemptions ?? true
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-900 dark:text-emerald-200'
                      : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200'
                  }`}
                >
                  <span className="font-semibold">{tr('2FA / SMS / Maps Safe')}</span>
                  <span className="font-mono text-[11px]">
                    {state.essentialUtilityExemptions ?? true ? tr('On') : tr('Off')}
                  </span>
                </button>
              )}
              {onToggleMonochromeLauncher && (
                <button
                  type="button"
                  role="switch"
                  aria-checked={state.monochromeLauncher ?? true}
                  onClick={onToggleMonochromeLauncher}
                  className={`min-h-11 px-3 py-2 rounded-xl border text-start flex items-center justify-between gap-2 text-xs transition-colors ${
                    state.monochromeLauncher ?? true
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-900 dark:text-emerald-200'
                      : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200'
                  }`}
                >
                  <span className="font-semibold">{tr('Grayscale Icons')}</span>
                  <span className="font-mono text-[11px]">
                    {state.monochromeLauncher ?? true ? tr('On') : tr('Off')}
                  </span>
                </button>
              )}
            </div>
          )}

          {onUpdateTrustedWifiSsids && (state.releaseMode ?? 'cooldown') === 'schedule_wifi' && (
            <div className="pt-2 flex flex-wrap items-center justify-between gap-2 text-xs">
              <span className="text-slate-600 dark:text-slate-400">
                {tr('Trusted Wi-Fi SSIDs:')} {(state.trustedWifiSsids ?? []).join(', ') || tr('Any Wi-Fi')}
              </span>
              <button
                type="button"
                onClick={() => onUpdateTrustedWifiSsids(['Home-Fiber', 'Office-Corp'])}
                className="min-h-9 px-3 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-xs font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700"
              >
                {tr('Preset Trusted SSIDs')}
              </button>
            </div>
          )}
        </div>
      </section>

      </>)}

      {policySection === 'access' && (<>
      {/* BlockP / BlockerX / BlockerHero Porn & In-App Browser Shields */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{"\n              "}{tr("Porn, In-App Browser & DNS Shields (BlockP / BlockerX)")}{"\n            "}</h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{"\n              "}{tr("Native Chrome SafeSearch/No-Incognito, In-App WebView Whitelist, Unsupported Browsers, & Private DNS.")}{"\n            "}</p>
          </div>
          <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums shrink-0">
            {activeBlockerCount}/{BLOCKER_SHIELD_ROWS.length}{" "}{tr("Shields")}{"\n          "}</span>
        </div>

        {blockerAlert && (
          <div
            role="status"
            className="mt-3 p-2.5 rounded-lg bg-amber-50 dark:bg-amber-950/60 border border-amber-200 dark:border-amber-800 text-xs text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2"
          >
            <span>{blockerAlert}</span>
            <button
              type="button"
              onClick={() => setBlockerAlert(null)}
              className="min-h-10 text-amber-800 dark:text-amber-300 font-semibold px-2.5 shrink-0"
            >{"\n              "}{tr("Close")}{"\n            "}</button>
          </div>
        )}

        <div className="divide-y divide-slate-100 dark:divide-slate-800 mt-2">
          {BLOCKER_SHIELD_ROWS.map((row) => {
            const active = shields[row.key];
            return (
              <div key={row.key} className="py-2.5 flex items-start justify-between gap-4">
                <div className="min-w-0">
                  <div className="font-mono text-xs font-semibold text-slate-900 dark:text-slate-100 break-all">
                    {row.apiCall}
                  </div>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{tr(row.detail)}</p>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={active}
                  onClick={() => {
                    const res = onToggleBlockerShield(row.key);
                    setBlockerAlert(res.ok ? null : res.error ?? null);
                  }}
                  className={`min-h-10 min-w-[82px] px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
                    active
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                      : 'bg-white dark:bg-slate-800 border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-700'
                  }`}
                >
                  {active ? tr("Enforced") : tr("Off")}
                </button>
              </div>
            );
          })}
        </div>

        {/* Private DNS & VPN Bypass Guard */}
        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3">
          <div className="min-w-0">
            <div className="font-mono text-xs font-semibold text-slate-900 dark:text-slate-100 break-all">
              dpm.setGlobalPrivateDnsModeSpecifiedHost() + DISALLOW_CONFIG_VPN
            </div>
            <div className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              {tr("System-wide DoT filtering; prevents VPN bypass when active.")}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            {(
              [
                { id: 'cloudflare', label: '1.1.1.3 Family' },
                { id: 'cleanbrowsing', label: 'CleanBrowsing' },
                { id: 'off', label: 'Off' },
              ] as const
            ).map((opt) => (
              <button
                key={opt.id}
                type="button"
                aria-pressed={shields.familyDnsMode === opt.id}
                onClick={() => {
                  const res = onSetFamilyDnsMode(opt.id);
                  setBlockerAlert(res.ok ? null : res.error ?? null);
                }}
                className={`min-h-10 px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap ${
                  shields.familyDnsMode === opt.id
                    ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                    : 'bg-white dark:bg-slate-800 border-slate-200 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-50 dark:hover:bg-slate-700'
                }`}
              >
                {tr(opt.label)}
              </button>
            ))}
          </div>
        </div>

        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600 dark:text-slate-400">
          <span>
            {tr("In-App Whitelist:")} <strong className="text-slate-900 dark:text-slate-100">{shields.inAppBrowserWhitelist.length}</strong> {tr("pkgs")} ·{' '}
            {tr("Keywords:")} <strong className="text-slate-900 dark:text-slate-100">{shields.blockedKeywords.length}</strong> ·{' '}
            {tr("Blocked Browsers:")} <strong className="text-slate-900 dark:text-slate-100">{UNSUPPORTED_BROWSER_PACKAGES.size}</strong>
          </span>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => {
                const res = onTestInAppBrowser('com.instagram.android');
                setBlockerAlert(res.reason);
              }}
              className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-[11px] font-medium text-slate-800 dark:text-slate-200 whitespace-nowrap"
            >{"\n              "}{tr("Simulate Instagram In-App Link")}{"\n            "}</button>
            <button
              type="button"
              onClick={() => {
                const res = onTestInAppBrowser('com.Slack');
                setBlockerAlert(res.reason);
              }}
              className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-[11px] font-medium text-slate-800 dark:text-slate-200 whitespace-nowrap"
            >{"\n              "}{tr("Simulate Slack In-App Link")}{"\n            "}</button>
            {strictLockRemaining > 0 && (
              <span className="font-mono text-[11px] font-semibold text-amber-800 dark:text-amber-300 tabular-nums">{"\n                "}{tr("Strict Lock:")}{" "}{strictLockRemaining}m
              </span>
            )}
          </div>
        </div>
      </section>

      </>)}

      {policySection === 'limits' && (<>
      {/* App Time Limits, Scheduled Quiet Hours & Freedom Focus Lock */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{"\n              "}{tr("App Limits, Downtime & Focus Lock (AppBlock / Freedom)")}{"\n            "}</h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{"\n              "}{tr("Per-app daily foreground caps, Quiet Hours schedule, and Focus Lock with automatic package suspension.")}{"\n            "}</p>
          </div>
          <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums shrink-0">
            {limitedPackages.length}{" "}{tr("Capped ·")}{" "}{state.blockedAttemptsToday ?? 0}{" "}{tr("Blocked Today")}{"\n          "}</span>
        </div>

        {limitAlert && (
          <div
            role="status"
            className="mt-3 p-2.5 rounded-lg bg-amber-50 dark:bg-amber-950/60 border border-amber-200 dark:border-amber-800 text-xs text-amber-900 dark:text-amber-200 flex items-center justify-between gap-2"
          >
            <span>{limitAlert}</span>
            <button
              type="button"
              onClick={() => setLimitAlert(null)}
              className="min-h-10 text-amber-800 dark:text-amber-300 font-semibold px-2.5 shrink-0"
            >{"\n              "}{tr("Close")}{"\n            "}</button>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 mt-3">
          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700/80 flex items-center justify-between gap-2">
            <div>
              <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">{"\n                "}{tr("Freedom Focus Lock")}{"\n              "}</div>
              <div className="text-[11px] text-slate-600 dark:text-slate-400 tabular-nums">
                {focusBlockRemaining > 0
                  ? tr('{m}m left (Focus & Growth exempt)', { m: focusBlockRemaining })
                  : tr("Inactive — tap to lock distracting apps")}
              </div>
            </div>
            <div className="flex items-center gap-1.5 shrink-0">
              <button
                type="button"
                onClick={() => {
                  const res = onSetFocusBlockSession(25);
                  setLimitAlert(res.ok ? null : res.error ?? null);
                }}
                className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
              >{"\n                "}{tr("Focus 25m")}{"\n              "}</button>
              {focusBlockRemaining > 0 && (
                <button
                  type="button"
                  onClick={() => {
                    const res = onSetFocusBlockSession(0);
                    setLimitAlert(res.ok ? null : res.error ?? null);
                  }}
                  className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
                >{"\n                  "}{tr("Stop")}{"\n                "}</button>
              )}
            </div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700/80 flex items-center justify-between gap-2">
            <div>
              <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">{"\n                "}{tr("Quiet Hours (")}{String(downtime.startHour).padStart(2, '0')}:00–{String(downtime.endHour).padStart(2, '0')}:00)
              </div>
              <div className="text-[11px] text-slate-600 dark:text-slate-400">
                {downtimeActive ? tr("Active now (blocking non-essential apps)") : downtime.enabled ? tr("Scheduled (outside window)") : tr("Disabled")}
              </div>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={downtimeActive}
              onClick={() => {
                const nextActive = !downtimeActive;
                const res = onUpdateDowntimeSchedule({
                  enabled: nextActive,
                  simulateActiveNow: nextActive,
                });
                setLimitAlert(res.ok ? null : res.error ?? null);
              }}
              className={`min-h-10 px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap shrink-0 ${
                downtimeActive
                  ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                  : 'bg-white dark:bg-slate-900 border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-700'
              }`}
            >
              {downtimeActive ? tr("Active") : tr("Simulate Now")}
            </button>
          </div>
        </div>

        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-xs font-medium text-slate-700 dark:text-slate-300">{"\n              "}{tr("Configured Daily App Caps (")}{limitedPackages.length})
            </span>
            <div className="flex flex-wrap items-center gap-1.5">
              <button
                type="button"
                onClick={() => {
                  const res = onSetAppTimeLimit(KIOSK_BROWSER_PACKAGE, 5);
                  setLimitAlert(
                    res.ok ? tr("Applied 5m/day limit to Kiosk Browser.") : res.error ?? null
                  );
                }}
                className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-[11px] font-medium text-slate-800 dark:text-slate-200 whitespace-nowrap"
              >{"\n                "}{tr("Cap Kiosk Browser 5m")}{"\n              "}</button>
              {((state.appTimeLimits ?? {})[KIOSK_BROWSER_PACKAGE] ?? 0) > 0 && (
                <>
                  <button
                    type="button"
                    onClick={() => onAdvanceAppUsage(KIOSK_BROWSER_PACKAGE, 300)}
                    className="min-h-10 px-3 py-1.5 rounded-lg border border-amber-300 dark:border-amber-700 bg-amber-50 dark:bg-amber-950/60 hover:bg-amber-100 dark:hover:bg-amber-900/60 text-[11px] font-medium text-amber-900 dark:text-amber-200 whitespace-nowrap"
                  >{"\n                    "}{tr("+5m Browser Use")}{"\n                  "}</button>
                  <button
                    type="button"
                    onClick={() => {
                      const res = onResetAppUsage(KIOSK_BROWSER_PACKAGE);
                      setLimitAlert(res.ok ? tr("Reset Kiosk Browser usage for today.") : res.error ?? null);
                    }}
                    className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-100 dark:hover:bg-slate-700 text-[11px] font-medium text-slate-700 dark:text-slate-200 whitespace-nowrap"
                  >{"\n                    "}{tr("Reset Usage")}{"\n                  "}</button>
                </>
              )}
            </div>
          </div>

          {limitedPackages.length === 0 ? (
            <div className="text-xs text-slate-500 dark:text-slate-400">{"\n              "}{tr("No per-app time limits set yet. Set daily caps inside Admin Settings → Allowed Kiosk Apps or use the quick cap test above.")}{"\n            "}</div>
          ) : (
            <div className="divide-y divide-slate-100 dark:divide-slate-800">
              {limitedPackages.map(([pkg, limitMins]) => {
                const appLabel = allApps.find((a) => a.packageName === pkg)?.label ?? pkg;
                const usedSec = (state.appUsageSeconds ?? {})[pkg] ?? 0;
                const remSec = getAppRemainingSeconds(state, pkg) ?? 0;
                return (
                  <div key={pkg} className="py-1.5 flex items-center justify-between gap-2 text-xs">
                    <div className="min-w-0">
                      <span className="font-medium text-slate-900 dark:text-slate-100">{appLabel}</span>{' '}
                      <span className="font-mono text-[11px] text-slate-500 dark:text-slate-400">({pkg})</span>
                    </div>
                    <span
                      className={`font-mono text-[11px] tabular-nums shrink-0 ${
                        remSec <= 0 ? 'text-red-600 dark:text-red-400 font-semibold' : 'text-sky-700 dark:text-sky-400'
                      }`}
                    >
                      {tr('{u}m / {l}m ({r}m left)', {
                        u: Math.floor(usedSec / 60),
                        l: limitMins,
                        r: Math.ceil(remSec / 60),
                      })}
                    </span>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </section>

      {onUpdateAppTimerPolicy && (
        <AppTimersPanel
          policy={state.appTimerPolicy}
          apps={allApps.map((app) => ({ packageName: app.packageName, label: app.label }))}
          tamperWarningsCount={state.tamperWarningsCount ?? 0}
          frictionActive={
            (state.coolOffDelayMinutes ?? 0) > 0 ||
            (state.releaseMode !== undefined && state.releaseMode !== 'cooldown')
          }
          onUpdatePolicy={onUpdateAppTimerPolicy}
        />
      )}

      {onUpdateGuardSuiteBundle && (
        <GuardSuitePanel
          allowedSchedulePolicy={state.allowedSchedulePolicy}
          blockScreenPolicy={state.blockScreenPolicy}
          focusProfilesPolicy={state.focusProfilesPolicy}
          shieldSuitePolicy={state.shieldSuitePolicy}
          apps={allApps.map((app) => ({ packageName: app.packageName, label: app.label }))}
          blockedAttemptsToday={state.blockedAttemptsToday ?? 0}
          tamperWarningsCount={state.tamperWarningsCount ?? 0}
          cleanStreakDays={cleanStreakDays}
          deviceLabel="Web Console"
          frictionActive={
            (state.coolOffDelayMinutes ?? 0) > 0 ||
            (state.releaseMode !== undefined && state.releaseMode !== 'cooldown')
          }
          onUpdateBundle={onUpdateGuardSuiteBundle}
        />
      )}

      </>)}

      {policySection === 'locks' && (<>
      {/* Enforced UserManager Restrictions */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div className="min-w-0">
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100 break-words min-w-0">
              DevicePolicyManager.addUserRestriction()
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              {tr("Strong OS-level admin restrictions enforced when Device Owner is active.")}
            </p>
          </div>
          <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums shrink-0">
            {Object.values(restrictions).filter(Boolean).length}/4 {tr('Enforced')}
          </span>
        </div>

        <div className="divide-y divide-slate-100 dark:divide-slate-800 mt-2">
          {(Object.keys(RESTRICTION_META) as RestrictionKey[]).map((key) => {
            const configured = (state.adminRestrictions ?? DEFAULT_ADMIN_RESTRICTIONS)[key];
            const active = restrictions[key];
            const isTempLifted =
              key === 'DISALLOW_APPS_CONTROL' && configured && state.isDeviceOwner && state.adminUnlocked;
            const meta = RESTRICTION_META[key];

            return (
              <div key={key} className="py-3 flex items-start justify-between gap-4">
                <div className="min-w-0">
                  <div className="font-mono text-xs font-semibold text-slate-900 dark:text-slate-100">
                    {meta.title}
                  </div>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{tr(meta.detail)}</p>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={configured}
                  aria-label={meta.title}
                  onClick={() => onToggleAdminRestriction(key)}
                  className={`min-h-10 min-w-[82px] px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
                    active
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                      : isTempLifted || (configured && !state.isDeviceOwner)
                      ? 'bg-amber-50 dark:bg-amber-950/60 border-amber-300 dark:border-amber-700 text-amber-800 dark:text-amber-300'
                      : 'bg-white dark:bg-slate-800 border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-700'
                  }`}
                >
                  {active
                    ? tr("Enforced")
                    : isTempLifted
                    ? tr("Admin Unlocked")
                    : configured
                    ? tr("Need DO")
                    : tr("Off")}
                </button>
              </div>
            );
          })}
        </div>
      </section>

      {/* Hardware, Peripheral & Anti-Tamper Restrictions */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div className="min-w-0">
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
              {tr("Hardware, Peripheral & Anti-Tamper Lockdown")}
            </h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
              {tr("Enterprise hardware & tamper policies (SureLock / Scalefusion pattern).")}
            </p>
          </div>
          <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums shrink-0">
            {activeHardwareCount}/{HARDWARE_POLICY_ROWS.length} {tr("Active")}
          </span>
        </div>

        <div className="divide-y divide-slate-100 dark:divide-slate-800 mt-2">
          {HARDWARE_POLICY_ROWS.map((row) => {
            const checked = row.invertDisplay ? !hardwareLocks[row.key] : hardwareLocks[row.key];
            const enforced = checked && (!row.requiresDeviceOwner || state.isDeviceOwner);
            return (
              <div key={row.key} className="py-2.5 flex items-start justify-between gap-4">
                <div className="min-w-0">
                  <div className="font-mono text-xs font-semibold text-slate-900 dark:text-slate-100 break-all">
                    {row.apiCall}
                  </div>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{tr(row.detail)}</p>
                </div>
                <button
                  type="button"
                  role="switch"
                  aria-checked={checked}
                  onClick={() => onToggleHardwarePolicy(row.key)}
                  className={`min-h-10 min-w-[82px] px-3 py-1.5 rounded-lg border text-xs font-semibold whitespace-nowrap shrink-0 transition-colors ${
                    enforced
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 border-emerald-300 dark:border-emerald-700 text-emerald-800 dark:text-emerald-300'
                      : checked
                      ? 'bg-amber-50 dark:bg-amber-950/60 border-amber-300 dark:border-amber-700 text-amber-800 dark:text-amber-300'
                      : 'bg-white dark:bg-slate-800 border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-50 dark:hover:bg-slate-700'
                  }`}
                >
                  {enforced ? tr("Enforced") : checked ? tr("Need DO") : tr("Off")}
                </button>
              </div>
            );
          })}
        </div>

        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-600 dark:text-slate-400">
          <span>
            {tr("Kiosk Browser Guard:")} <strong className="text-slate-900 dark:text-slate-100">{state.allowedDomains.length}</strong>{' '}
            {tr("allowlisted domains ·")}{' '}
            <strong className="text-red-700 dark:text-red-400">{BLOCKED_DISTRACTION_DOMAINS.length}</strong>{' '}
            {tr("adult/social domains blocked")}
          </span>
          <span className="font-mono text-[11px] text-slate-500 dark:text-slate-400 tabular-nums">
            {tr("Admin Passcode:")} {tr('{n}/50 chars', { n: state.adminPin.length })}
          </span>
        </div>
      </section>

      {/* LockTask Whitelist & Settings Guard */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{"\n            "}{tr("LockTask Allowlist & Settings Guard")}{"\n          "}</h3>
          <span className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-700 dark:text-slate-300 shrink-0">
            {state.adminUnlocked ? (
              <>
                <Unlock className="w-3.5 h-3.5 text-amber-600 dark:text-amber-400" aria-hidden="true" />
                <span className="text-amber-800 dark:text-amber-300">{tr("Settings Temporarily Unlocked")}</span>
              </>
            ) : (
              <>
                <Lock className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                <span className="text-emerald-700 dark:text-emerald-400">{tr("Settings & Uninstall Blocked")}</span>
              </>
            )}
          </span>
        </div>

        <div className="mt-3">
          <div className="text-xs font-medium text-slate-600 dark:text-slate-400 mb-2">
            dpm.setLockTaskPackages(admin, arrayOf({lockTaskWhitelist.length}))
          </div>
          <div className="bg-slate-50 dark:bg-slate-950 border border-slate-200 dark:border-slate-800 rounded-lg p-3 font-mono text-xs text-slate-800 dark:text-slate-200 space-y-1 min-w-0">
            {lockTaskWhitelist.map((pkg) => (
              <div key={pkg} className="flex items-center gap-2 min-w-0">
                <CheckCircle2 className="w-3.5 h-3.5 text-sky-600 dark:text-sky-400 shrink-0" aria-hidden="true" />
                <span className="break-all min-w-0">{pkg}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      </>)}

      {policySection === 'diagnostics' && (<>
      {/* Bypass & Tamper Diagnostics */}
      <section className="surface p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div>
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{"\n              "}{tr("Bypass & Tamper Diagnostics")}{"\n            "}</h3>
            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">{"\n              "}{tr("Detects rapid admin setting toggles & bypass surges, logs Tamper Warnings, and triggers escalating lockouts.")}{"\n            "}</p>
          </div>
          <span
            className={`text-xs font-semibold tabular-nums shrink-0 ${
              tamperEvents.length > 0 ? 'text-red-700 dark:text-red-400' : 'text-slate-600 dark:text-slate-400'
            }`}
          >
            {state.tamperWarningsCount ?? tamperEvents.length}{" "}{tr("Tamper Warnings")}{"\n          "}</span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3 mt-3">
          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700/80">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Escalation Status")}</div>
            <div
              className={`text-xs font-bold mt-1 ${
                escalationTier >= 2
                  ? 'text-red-700 dark:text-red-400'
                  : escalationTier === 1
                  ? 'text-amber-800 dark:text-amber-300'
                  : 'text-emerald-700 dark:text-emerald-400'
              }`}
            >
              {escalationTier >= 2
                ? tr("Tier 2 (+300s + 30m Shield Lock)")
                : escalationTier === 1
                ? tr("Tier 1 (+90s Extra Lockout)")
                : tr("Normal (No Lockout Escalation)")}
            </div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700/80">
            <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Active Admin Lockout")}</div>
            <div className="text-xs font-mono font-bold text-slate-900 dark:text-slate-100 mt-1 tabular-nums">
              {pinLockoutSeconds > 0
                ? tr('{s}s Remaining', { s: pinLockoutSeconds })
                : tr("Unlocked / Ready")}
            </div>
          </div>

          <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700/80 flex items-center justify-between gap-2">
            <div className="min-w-0">
              <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">{tr("Internal Distrust Score")}</div>
              <div className="text-xs font-mono font-bold text-slate-900 dark:text-slate-100 mt-1 tabular-nums">
                {showHiddenScore
                  ? tr('{pts} pts (T1:{t1} / T2:{t2})', {
                      pts: hiddenScore,
                      t1: DISTRUST_TIER1_THRESHOLD,
                      t2: DISTRUST_TIER2_THRESHOLD,
                    })
                  : tr("Hidden from device UI")}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setShowHiddenScore((prev) => !prev)}
              aria-label={showHiddenScore ? tr("Hide hidden distrust score") : tr("Reveal hidden distrust score")}
              className="min-h-10 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-700 text-[11px] font-medium text-slate-700 dark:text-slate-200 inline-flex items-center gap-1 shrink-0"
            >
              {showHiddenScore ? (
                <>
                  <EyeOff className="w-3 h-3" aria-hidden="true" />
                  <span>{tr("Hide")}</span>
                </>
              ) : (
                <>
                  <Eye className="w-3 h-3" aria-hidden="true" />
                  <span>{tr("Reveal")}</span>
                </>
              )}
            </button>
          </div>
        </div>

        {/* Emergency Panic Lockdown & Clipboard Wipe */}
        <div
          data-testid="policy-panic-status"
          className={`mt-3 p-3 rounded-lg border flex flex-wrap items-center justify-between gap-3 ${
            panicLockRemaining > 0
              ? 'bg-red-50 dark:bg-red-950/50 border-red-200 dark:border-red-800'
              : 'bg-slate-50 dark:bg-slate-800/70 border-slate-200 dark:border-slate-700/80'
          }`}
        >
          <div className="min-w-0">
            <div className="text-xs font-semibold text-slate-900 dark:text-slate-100 tabular-nums">
              {panicLockRemaining > 0
                ? tr('Emergency Panic Lockdown Active ({m}m left)', { m: panicLockRemaining })
                : tr("Emergency Panic Recovery Protocol")}
            </div>
            <div className="text-[11px] text-slate-600 dark:text-slate-400 tabular-nums mt-0.5">
              {tr("Triggers:")} {state.panicCount ?? 0} {tr("· Clipboard Wipe:")}{' '}
              {state.lastClipboardWipedAt
                ? tr('Cleared at {t}', { t: state.lastClipboardWipedAt })
                : tr("Not yet triggered")}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-1.5 shrink-0">
            <button
              type="button"
              onClick={() => {
                if (!canTrigger('panic', 600)) return;
                if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
                  void navigator.clipboard.writeText('').catch(() => {});
                }
                onTriggerPanic();
              }}
              className="min-h-10 px-3 py-2 rounded-lg bg-red-600 hover:bg-red-700 text-white text-xs font-semibold whitespace-nowrap"
            >
              {tr("Trigger Emergency Panic")}
            </button>
            {panicLockRemaining > 0 && (
              <button
                type="button"
                data-testid="clear-panic-lock-button"
                onClick={() => {
                  if (!canTrigger('clear_panic', 400)) return;
                  onClearPanicLockdown();
                }}
                className="min-h-10 px-3 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-semibold text-slate-800 dark:text-slate-200 whitespace-nowrap"
              >
                {tr("Clear Panic Lock")}
              </button>
            )}
          </div>
        </div>

        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => {
                if (!canTrigger('rapid_toggles', 500)) return;
                onSimulateRapidAdminToggles();
              }}
              className="min-h-10 px-3 py-2 rounded-lg border border-red-300 dark:border-red-800 bg-red-50 dark:bg-red-950/60 hover:bg-red-100 dark:hover:bg-red-900/60 text-xs font-semibold text-red-900 dark:text-red-200 whitespace-nowrap"
            >
              {tr("Simulate Rapid Admin Toggles (4x)")}
            </button>
            <button
              type="button"
              onClick={() => {
                if (!canTrigger('reset_tamper', 400)) return;
                onResetTamperDiagnostics();
              }}
              className="min-h-10 px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 text-xs font-medium text-slate-700 dark:text-slate-200 whitespace-nowrap"
            >
              {tr("Reset Diagnostics")}
            </button>
          </div>
          <span className="text-[11px] text-slate-600 dark:text-slate-400">
            {tr("Thresholds: ≥4 toggles / 15s → Warning · 40+ pts → +90s Lockout · 70+ pts → +300s & 30m Shield Lock")}
          </span>
        </div>

        {tamperEvents.length > 0 && (
          <div
            aria-live="polite"
            className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 space-y-1.5"
          >
            <div className="text-[11px] font-semibold text-red-800 dark:text-red-300">
              {tr("Recent Tamper Warning Entries (")}{tamperEvents.length})
            </div>
            {tamperEvents.slice(0, 3).map((evt) => (
              <div
                key={evt.id}
                className="p-2 rounded-lg bg-red-50/70 dark:bg-red-950/50 border border-red-200 dark:border-red-800 text-xs text-red-900 dark:text-red-200 flex items-start justify-between gap-2"
              >
                <span className="font-medium min-w-0 break-words">{tr(evt.detail)}</span>
                <span className="font-mono text-[11px] text-red-700 dark:text-red-400 shrink-0 tabular-nums">
                  {evt.timestamp}
                </span>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* Accountability Partner (Ally) & Tamper / Uninstall Alert Log */}
      <section className="surface p-5" data-testid="ally-accountability-section">
        <div className="flex flex-wrap items-center justify-between gap-3 pb-3 border-b border-slate-200 dark:border-slate-800">
          <div className="flex items-start gap-2.5 min-w-0">
            <UserCheck className="w-4 h-4 text-sky-700 dark:text-sky-400 mt-0.5 shrink-0" aria-hidden="true" />
            <div className="min-w-0">
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                {tr('Accountability Partner (Ally) & Alert Log')}
              </h3>
              <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                {tr('Designate a trusted partner and export tamper, uninstall, panic, and cool-off alerts.')}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2 shrink-0">
            <button
              type="button"
              data-testid="copy-ally-digest-button"
              onClick={handleCopyAllyDigest}
              className="min-h-9 px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-50 dark:hover:bg-slate-800 text-xs font-semibold text-slate-800 dark:text-slate-200 inline-flex items-center gap-1.5 whitespace-nowrap"
            >
              {allyCopied ? (
                <Check className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
              ) : (
                <Copy className="w-3.5 h-3.5" aria-hidden="true" />
              )}
              <span>{allyCopied ? tr('Digest Copied') : tr('Copy Ally Digest')}</span>
            </button>
            {allyAlertLog.length > 0 && (
              <button
                type="button"
                onClick={onClearAllyAlerts}
                className="min-h-9 px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 hover:bg-slate-50 dark:hover:bg-slate-800 text-xs font-medium text-slate-700 dark:text-slate-300 inline-flex items-center gap-1"
              >
                <Trash2 className="w-3.5 h-3.5" aria-hidden="true" />
                <span>{tr('Clear Log')}</span>
              </button>
            )}
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 mt-3">
          <div>
            <label htmlFor="ally-name-input" className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
              {tr('Partner Name')}
            </label>
            <input
              id="ally-name-input"
              type="text"
              maxLength={80}
              value={allyConfig.name}
              onChange={(e) => onUpdateAllyConfig({ name: e.target.value })}
              placeholder={tr('e.g., Alex Morgan')}
              className="w-full h-9 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-500"
            />
          </div>
          <div>
            <label htmlFor="ally-contact-input" className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
              {tr('Partner Email or Contact')}
            </label>
            <input
              id="ally-contact-input"
              type="text"
              maxLength={120}
              value={allyConfig.contact}
              onChange={(e) => onUpdateAllyConfig({ contact: e.target.value })}
              placeholder={tr('partner@example.com')}
              className="w-full h-9 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 text-xs text-slate-900 dark:text-slate-100 placeholder:text-slate-500"
            />
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-4 mt-3 text-xs text-slate-700 dark:text-slate-300">
          <label className="inline-flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={allyConfig.notifyOnTamper}
              onChange={(e) => onUpdateAllyConfig({ notifyOnTamper: e.target.checked })}
              className="h-4 w-4 rounded border-slate-300 text-sky-600 focus:ring-sky-600"
            />
            <span>{tr('Flag tamper & uninstall attempts')}</span>
          </label>
          <label className="inline-flex items-center gap-2 cursor-pointer">
            <input
              type="checkbox"
              checked={allyConfig.notifyOnCoolOff}
              onChange={(e) => onUpdateAllyConfig({ notifyOnCoolOff: e.target.checked })}
              className="h-4 w-4 rounded border-slate-300 text-sky-600 focus:ring-sky-600"
            />
            <span>{tr('Flag cool-off unlock requests')}</span>
          </label>
        </div>

        <div className="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800 space-y-2">
          <div className="flex items-center justify-between text-[11px] font-semibold text-slate-700 dark:text-slate-300">
            <span>{tr('Accountability Alert History ({n})', { n: allyAlertLog.length })}</span>
            {allyConfig.contact.trim() && (
              <span className="text-sky-700 dark:text-sky-400">
                {tr('Digest ready for {recipient}', { recipient: allyConfig.name.trim() || allyConfig.contact.trim() })}
              </span>
            )}
          </div>
          {allyAlertLog.length === 0 ? (
            <div className="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/60 text-xs text-slate-600 dark:text-slate-400">
              {tr('No tamper, unauthorized uninstall, panic, or cool-off alerts recorded yet.')}
            </div>
          ) : (
            <div className="divide-y divide-slate-100 dark:divide-slate-800 max-h-48 overflow-y-auto">
              {allyAlertLog.slice(0, 12).map((entry) => (
                <div key={entry.id} className="py-2 flex items-start justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <span
                      className={`inline-block font-mono text-[10px] font-bold uppercase me-2 ${
                        entry.severity === 'high'
                          ? 'text-red-700 dark:text-red-400'
                          : 'text-amber-800 dark:text-amber-300'
                      }`}
                    >
                      {entry.category}
                    </span>
                    <span className="text-slate-800 dark:text-slate-200">{tr(entry.summary)}</span>
                  </div>
                  <span className="font-mono text-[11px] text-slate-600 dark:text-slate-400 shrink-0 tabular-nums">
                    {entry.timestamp}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      </section>

      {/* Policy Audit Trail */}
      {(state.auditEvents ?? []).length > 0 && (
        <section className="surface p-5">
          <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-slate-800">
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{tr('Device Audit Events')}</h3>
            <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums">
              {(state.auditEvents ?? []).length} {tr('entries')}
            </span>
          </div>
          <div className="divide-y divide-slate-100 dark:divide-slate-800 mt-1 max-h-48 overflow-y-auto">
            {(state.auditEvents ?? []).slice(0, 12).map((entry) => (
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

      {/* Android Policy Event Log */}
      <section className="surface p-5">
        <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">{tr("Kotlin Policy Execution Trace")}</h3>
          <span className="text-xs text-slate-600 dark:text-slate-400 tabular-nums">{state.events.length}{" "}{tr("events")}</span>
        </div>

        <div className="divide-y divide-slate-100 dark:divide-slate-800 mt-1 max-h-[260px] overflow-y-auto">
          {eventsPagination.totalItems === 0 ? (
            <div className="py-6 text-center text-xs text-slate-600 dark:text-slate-400">
              {tr("No policy execution events recorded yet. Toggle policies above to inspect live Android DPM traces.")}
            </div>
          ) : (
            eventsPagination.items.map((event) => {
              const isTamper =
                event.apiCall.includes('TamperDiagnostics') ||
                event.detail.includes('Tamper Warning');
              return (
                <div
                  key={event.id}
                  className={`py-2.5 flex flex-col sm:flex-row sm:items-start sm:justify-between gap-1.5 sm:gap-3 ${
                    isTamper ? 'bg-red-50/50 dark:bg-red-950/40 px-2 -mx-2 rounded' : ''
                  }`}
                >
                  <div className="min-w-0">
                    <div
                      className={`font-mono text-xs font-medium break-all ${
                        isTamper ? 'text-red-900 dark:text-red-200 font-semibold' : 'text-slate-900 dark:text-slate-100'
                      }`}
                    >
                      {event.apiCall}
                    </div>
                    <div className={`text-xs mt-0.5 ${isTamper ? 'text-red-800 dark:text-red-300' : 'text-slate-600 dark:text-slate-400'}`}>
                      {tr(event.detail)}
                    </div>
                  </div>
                  <div className="text-start sm:text-end shrink-0 flex sm:flex-col items-center sm:items-end justify-between gap-2">
                    <div className="font-mono text-[11px] text-slate-600 dark:text-slate-400 tabular-nums">
                      {event.timestamp}
                    </div>
                    <div
                      className={`text-[11px] font-semibold capitalize ${
                        isTamper
                          ? 'text-red-700 dark:text-red-400'
                          : event.outcome === 'blocked'
                          ? 'text-red-600 dark:text-red-400'
                          : event.outcome === 'enforced'
                          ? 'text-emerald-700 dark:text-emerald-400'
                          : 'text-sky-700 dark:text-sky-400'
                      }`}
                    >
                      {isTamper ? tr("Tamper Warning") : tr(event.outcome)}
                    </div>
                  </div>
                </div>
              );
            })
          )}
        </div>
        {eventsPagination.totalPages > 1 && (
          <div className="pt-3 mt-2 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between gap-2 text-xs">
            <button
              type="button"
              disabled={!eventsPagination.hasPrev}
              onClick={() => setEventsPage(eventsPagination.page - 1)}
              className="min-h-10 px-3.5 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40"
            >
              {tr("Previous")}
            </button>
            <span className="font-mono text-[11px] text-slate-600 dark:text-slate-400 tabular-nums">
              {tr('Page {p} of {total}', { p: eventsPagination.page, total: eventsPagination.totalPages })}
            </span>
            <button
              type="button"
              disabled={!eventsPagination.hasNext}
              onClick={() => setEventsPage(eventsPagination.page + 1)}
              className="min-h-10 px-3.5 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 disabled:opacity-40"
            >
              {tr("Next")}
            </button>
          </div>
        )}
      </section>
      </>)}
        </motion.div>
      </AnimatePresence>
    </div>
  );
};
