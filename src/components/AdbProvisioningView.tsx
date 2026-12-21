import React, { useEffect, useRef, useState } from 'react';
import {
  Check,
  ChevronDown,
  Copy,
  PlugZap,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Terminal,
  Unplug,
  Usb,
} from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import { EASE_SETTLE } from './MotionPrimitives';
import { useI18n } from '../i18n/LocaleProvider';
import {
  AdbLogEntry,
  AdbSessionHandle,
  connectWebUsbAdb,
  formatAdbErrorGuidance,
  isWebUsbSupported,
  PreflightReport,
  provisionDeviceOwnerViaWebUsb,
  runDeviceOwnerPreflight,
  safeExitDeviceOwnerViaWebUsb,
} from '../utils/webUsbAdb';

interface CommandStep {
  id: string;
  title: string;
  hint: string;
  command: string;
}

const STEPS: CommandStep[] = [
  {
    id: 'install',
    title: 'Install IronclaxOS.apk on a clean Android device',
    hint: 'Download the APK above first. For Device Owner provisioning, remove existing Google/OEM accounts under Settings -> Accounts (you can sign back in after setup).',
    command: 'adb install -r IronclaxOS.apk',
  },
  {
    id: 'device-owner',
    title: 'Set Device Owner',
    hint: 'Grants enterprise lock-task, DNS pinning, and anti-uninstall authority. Enforcement begins only once Ironclax OS becomes Default Home.',
    command: 'adb shell dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver',
  },
  {
    id: 'permissions',
    title: 'Grant Usage, Overlay & Accessibility Guard',
    hint: 'Eliminates manual System Settings hunting so short-form feed & keyword urge reset work immediately.',
    command:
      'adb shell appops set com.slopstead.ironclax GET_USAGE_STATS allow && adb shell settings put secure enabled_accessibility_services com.slopstead.ironclax/com.kiosk.launcher.service.KioskGuardAccessibilityService',
  },
  {
    id: 'reboot',
    title: 'Reboot and verify Direct Boot',
    hint: 'BootCompletedReceiver & KioskHealthWorker verify all locks and Always-On DNS before the screen first unlocks.',
    command: 'adb reboot',
  },
];

const MATRIX: { requirement: string; implementation: string }[] = [
  {
    requirement: 'DeviceAdminReceiver & Direct Boot storage',
    implementation: 'Device-encrypted mirror prevents post-reboot bypass before lockscreen unlock',
  },
  {
    requirement: 'LockTask & Hardware Restrictions',
    implementation: 'DISALLOW_SAFE_BOOT, FACTORY_RESET, ADD_USER, INSTALL_UNKNOWN_SOURCES_GLOBALLY, USB/ADB lock',
  },
  {
    requirement: 'Force-Stop & Data-Wipe Tamper Immunity',
    implementation: 'setUserControlDisabledPackages([com.slopstead.ironclax]) locks Force Stop & Clear Data in Settings',
  },
  {
    requirement: 'Always-On Local DNS VPN + Private DNS',
    implementation: 'Loopback DNS filter blocks adult domains, DoH bypass hosts, and user keywords across Wi-Fi & cellular',
  },
  {
    requirement: '4-Mode Release Friction Engine',
    implementation: 'Cooldown (24h default with monotonic clock guard), Ironclad, Partner Co-Sign, and Schedule/Trusted Wi-Fi',
  },
  {
    requirement: '60s Urge-Reset & Aho-Corasick Filter',
    implementation: 'Volatile RAM URL-bar & Reels/Shorts feed inspection with OAuth & banking safe harbor',
  },
];

export const AdbProvisioningView: React.FC = () => {
  const { tr } = useI18n();
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [copyError, setCopyError] = useState<string | null>(null);
  const copyTimerRef = useRef<number | null>(null);

  // Interactive WebUSB ADB Wizard state
  const webUsbAvailable = isWebUsbSupported();
  const [session, setSession] = useState<AdbSessionHandle | null>(null);
  const [busy, setBusy] = useState(false);
  const [preflight, setPreflight] = useState<PreflightReport | null>(null);
  const [grantUsageStats, setGrantUsageStats] = useState(true);
  const [grantOverlay, setGrantOverlay] = useState(true);
  const [enableAccessibilityGuard, setEnableAccessibilityGuard] = useState(true);
  const [logs, setLogs] = useState<AdbLogEntry[]>([]);

  useEffect(() => {
    return () => {
      if (copyTimerRef.current !== null) {
        window.clearTimeout(copyTimerRef.current);
      }
    };
  }, []);

  const appendLog = (level: AdbLogEntry['level'], message: string) => {
    const now = new Date();
    const at = now.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
    setLogs((prev) => [
      ...prev.slice(-39),
      {
        id: `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
        at,
        level,
        message,
      },
    ]);
  };

  const handleCopy = async (id: string, command: string) => {
    setCopyError(null);
    if (typeof navigator === 'undefined' || !navigator.clipboard?.writeText) {
      setCopyError(tr('Clipboard access is unavailable in this browser. Copy the command manually.'));
      return;
    }
    try {
      await navigator.clipboard.writeText(command);
      setCopiedId(id);
      if (copyTimerRef.current !== null) {
        window.clearTimeout(copyTimerRef.current);
      }
      copyTimerRef.current = window.setTimeout(
        () => setCopiedId((prev) => (prev === id ? null : prev)),
        1800
      );
    } catch {
      setCopyError(tr('Clipboard permission denied. Select and copy the command manually.'));
    }
  };

  const handleConnect = async () => {
    if (busy) return;
    setBusy(true);
    setPreflight(null);
    try {
      if (session) {
        await session.close();
        setSession(null);
      }
      const handle = await connectWebUsbAdb(appendLog);
      setSession(handle);
      const report = await runDeviceOwnerPreflight(handle.adb, appendLog);
      setPreflight(report);
    } catch (err) {
      appendLog('error', formatAdbErrorGuidance(err));
    } finally {
      setBusy(false);
    }
  };

  const handleDisconnect = async () => {
    if (!session) return;
    setBusy(true);
    try {
      await session.close();
      appendLog('info', `Disconnected ${session.deviceName}.`);
      setSession(null);
      setPreflight(null);
    } finally {
      setBusy(false);
    }
  };

  const handleRunPreflight = async () => {
    if (!session || busy) return;
    setBusy(true);
    try {
      const report = await runDeviceOwnerPreflight(session.adb, appendLog);
      setPreflight(report);
    } catch (err) {
      appendLog('error', formatAdbErrorGuidance(err));
    } finally {
      setBusy(false);
    }
  };

  const handleProvision = async () => {
    if (!session || busy) return;
    setBusy(true);
    try {
      await provisionDeviceOwnerViaWebUsb(
        session.adb,
        { grantUsageStats, grantOverlay, enableAccessibilityGuard },
        appendLog
      );
      const report = await runDeviceOwnerPreflight(session.adb, appendLog);
      setPreflight(report);
    } catch (err) {
      appendLog('error', formatAdbErrorGuidance(err));
    } finally {
      setBusy(false);
    }
  };

  const handleSafeExit = async () => {
    if (!session || busy) return;
    setBusy(true);
    try {
      await safeExitDeviceOwnerViaWebUsb(session.adb, appendLog);
    } catch (err) {
      appendLog('error', formatAdbErrorGuidance(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section aria-labelledby="adb-provisioning-heading" className="mx-auto max-w-4xl space-y-6">
      <div>
        <h2 id="adb-provisioning-heading" className="font-display text-xl font-bold text-slate-900 dark:text-white">
          {tr('Device Owner Provisioning & Safe Exit')}
        </h2>
        <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
          {tr('Provision using only your phone (Wireless Debugging + LADB / Shizuku), 1-click browser WebUSB ADB, or the manual PC CLI steps below for')}{' '}
          <span className="font-mono text-[13px] text-slate-800 dark:text-slate-200">com.slopstead.ironclax</span>.
        </p>
      </div>

      {/* Phone-Only Method (No PC Needed) */}
      <div className="surface space-y-3.5 p-4 sm:p-5">
        <div className="flex items-center gap-2">
          <Smartphone className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
            {tr('Phone-Only Setup (No PC Required — Wireless Debugging + LADB / Shizuku)')}
          </h3>
        </div>
        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
          {tr(
            'First remove Google/OEM accounts under Settings -> Accounts (you can sign back in after setup). Enable Developer options & Wireless debugging, open Settings beside LADB in Split Screen (or pair Shizuku + aShell), then run:'
          )}
        </p>
        <div className="flex items-center gap-2 overflow-hidden rounded-lg border border-slate-200 bg-slate-50/80 px-3 py-2 dark:border-white/10 dark:bg-black/40">
          <Terminal className="h-3.5 w-3.5 shrink-0 text-slate-400" aria-hidden="true" />
          <code className="min-w-0 flex-1 overflow-x-auto whitespace-nowrap text-[11px] text-slate-800 dark:text-slate-200">
            dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver
          </code>
          <motion.button
            type="button"
            whileTap={{ scale: 0.9 }}
            transition={{ duration: 0.12, ease: EASE_SETTLE }}
            onClick={() =>
              void handleCopy(
                'phone-shell',
                'dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver'
              )
            }
            aria-label={tr('Copy Phone-Only Device Owner shell command')}
            className="inline-flex min-h-10 min-w-10 shrink-0 items-center justify-center rounded-md p-1.5 text-slate-500 transition-colors hover:bg-slate-200/70 hover:text-slate-700 dark:text-slate-400 dark:hover:bg-white/10 dark:hover:text-white"
          >
            {copiedId === 'phone-shell' ? (
              <Check className="h-3.5 w-3.5 text-emerald-500" aria-hidden="true" />
            ) : (
              <Copy className="h-3.5 w-3.5" aria-hidden="true" />
            )}
          </motion.button>
        </div>
      </div>

      {/* Interactive WebUSB ADB Wizard */}
      <div className="surface space-y-4 p-4 sm:p-5">
        <div className="flex flex-col sm:flex-row sm:flex-wrap sm:items-start sm:justify-between gap-3 sm:gap-4 border-b border-slate-200/80 pb-4 dark:border-white/10">
          <div className="space-y-1 min-w-0 flex-1">
            <div className="flex items-center gap-2">
              <Usb className="h-4 w-4 shrink-0 text-teal-600 dark:text-teal-400" aria-hidden="true" />
              <h3 className="text-sm font-semibold text-slate-900 dark:text-white">
                {tr('1-Click Browser WebUSB ADB Provisioner')}
              </h3>
            </div>
            <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
              {tr('Automatically verifies accounts/users, binds Device Owner, grants Usage/Overlay permissions, and activates the Accessibility Guard directly over USB.')}
            </p>
          </div>

          <div className="flex w-full sm:w-auto flex-wrap items-center gap-2 shrink-0">
            {!session ? (
              <button
                type="button"
                disabled={!webUsbAvailable || busy}
                onClick={() => void handleConnect()}
                className="inline-flex min-h-10 w-full sm:w-auto items-center justify-center gap-2 whitespace-nowrap rounded-xl bg-teal-600 px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-teal-700 disabled:cursor-not-allowed disabled:opacity-50"
              >
                <PlugZap className="h-3.5 w-3.5" aria-hidden="true" />
                {busy ? tr('Connecting...') : tr('Connect Phone via USB')}
              </button>
            ) : (
              <>
                <span className="font-mono text-xs font-medium text-emerald-700 dark:text-emerald-300 truncate max-w-full">
                  {session.deviceName} ({session.serial})
                </span>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void handleDisconnect()}
                  className="inline-flex min-h-10 w-full sm:w-auto items-center justify-center gap-1.5 whitespace-nowrap rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-100 dark:border-white/15 dark:text-slate-200 dark:hover:bg-white/10"
                >
                  <Unplug className="h-3.5 w-3.5" aria-hidden="true" />
                  {tr('Disconnect')}
                </button>
              </>
            )}
          </div>
        </div>

        {!webUsbAvailable && (
          <div className="rounded-xl border border-amber-300/80 bg-amber-50/80 p-3.5 text-xs text-amber-900 dark:border-amber-700/60 dark:bg-amber-950/40 dark:text-amber-200">
            {tr('WebUSB is not supported in this browser or context. Use desktop Google Chrome or Microsoft Edge over HTTPS for 1-click USB provisioning, or copy the 4 manual ADB commands below.')}
          </div>
        )}

        <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
          <label className="flex cursor-pointer items-center gap-2.5 rounded-xl border border-slate-200/80 px-3 py-2.5 text-xs text-slate-700 dark:border-white/10 dark:text-slate-300">
            <input
              type="checkbox"
              checked={grantUsageStats}
              onChange={(e) => setGrantUsageStats(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 text-teal-600 focus:ring-teal-500"
            />
            <span>{tr('Grant Usage Stats')}</span>
          </label>
          <label className="flex cursor-pointer items-center gap-2.5 rounded-xl border border-slate-200/80 px-3 py-2.5 text-xs text-slate-700 dark:border-white/10 dark:text-slate-300">
            <input
              type="checkbox"
              checked={grantOverlay}
              onChange={(e) => setGrantOverlay(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 text-teal-600 focus:ring-teal-500"
            />
            <span>{tr('Grant Draw Over Apps')}</span>
          </label>
          <label className="flex cursor-pointer items-center gap-2.5 rounded-xl border border-slate-200/80 px-3 py-2.5 text-xs text-slate-700 dark:border-white/10 dark:text-slate-300">
            <input
              type="checkbox"
              checked={enableAccessibilityGuard}
              onChange={(e) => setEnableAccessibilityGuard(e.target.checked)}
              className="h-4 w-4 rounded border-slate-300 text-teal-600 focus:ring-teal-500"
            />
            <span>{tr('Activate Window Guard')}</span>
          </label>
        </div>

        {session && (
          <div className="space-y-3 rounded-xl border border-slate-200/80 bg-slate-50/70 p-4 dark:border-white/10 dark:bg-black/30">
            {preflight && (
              <div className="grid gap-3 text-xs sm:grid-cols-3">
                <div className="rounded-lg border border-slate-200/80 bg-white px-3 py-2 dark:border-white/10 dark:bg-slate-900">
                  <div className="text-slate-500 dark:text-slate-400">{tr('APK Installed')}</div>
                  <div className="mt-0.5 font-mono font-semibold text-slate-900 dark:text-white">
                    {preflight.packageInstalled ? tr('Yes') : tr('Missing')}
                  </div>
                </div>
                <div className="rounded-lg border border-slate-200/80 bg-white px-3 py-2 dark:border-white/10 dark:bg-slate-900">
                  <div className="text-slate-500 dark:text-slate-400">{tr('Blocking Accounts')}</div>
                  <div className="mt-0.5 font-mono font-semibold tabular-nums text-slate-900 dark:text-white">
                    {preflight.accountsCount}
                  </div>
                </div>
                <div className="rounded-lg border border-slate-200/80 bg-white px-3 py-2 dark:border-white/10 dark:bg-slate-900">
                  <div className="text-slate-500 dark:text-slate-400">{tr('User Profiles')}</div>
                  <div className="mt-0.5 font-mono font-semibold tabular-nums text-slate-900 dark:text-white">
                    {preflight.usersCount}
                  </div>
                </div>
              </div>
            )}

            <div className="grid grid-cols-1 sm:flex sm:flex-wrap items-center gap-2">
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleRunPreflight()}
                className="inline-flex min-h-10 w-full sm:w-auto items-center justify-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-xs font-medium text-slate-800 hover:bg-slate-100 disabled:opacity-50 dark:border-white/15 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-white/10"
              >
                <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
                {tr('Re-run Pre-Flight Check')}
              </button>
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleProvision()}
                className="inline-flex min-h-10 w-full sm:w-auto items-center justify-center gap-1.5 rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50 dark:bg-teal-500 dark:text-slate-950 dark:hover:bg-teal-400"
              >
                <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" />
                {busy ? tr('Running...') : tr('Set Device Owner & Harden')}
              </button>
              <button
                type="button"
                disabled={busy}
                onClick={() => void handleSafeExit()}
                className="inline-flex min-h-10 w-full sm:w-auto items-center justify-center gap-1.5 rounded-lg border border-rose-300 px-3 py-2 text-xs font-medium text-rose-700 hover:bg-rose-50 disabled:opacity-50 dark:border-rose-800 dark:text-rose-300 dark:hover:bg-rose-950/40"
              >
                {tr('Safe Exit (Remove Admin)')}
              </button>
            </div>
          </div>
        )}

        {logs.length > 0 && (
          <div
            aria-live="polite"
            className="max-h-52 overflow-y-auto rounded-xl border border-slate-200 bg-slate-950 p-3 font-mono text-[11px] leading-relaxed text-slate-200 dark:border-white/10"
          >
            {logs.map((entry) => (
              <div key={entry.id} className="flex gap-2">
                <span className="shrink-0 tabular-nums text-slate-500">{entry.at}</span>
                <span
                  className={
                    entry.level === 'error'
                      ? 'text-rose-400'
                      : entry.level === 'warn'
                        ? 'text-amber-300'
                        : entry.level === 'ok'
                          ? 'text-emerald-400'
                          : 'text-slate-200'
                  }
                >
                  {entry.message}
                </span>
              </div>
            ))}
          </div>
        )}
      </div>

      {copyError && (
        <p
          role="alert"
          className="rounded-xl border border-amber-300 bg-amber-50 px-3.5 py-2.5 text-xs font-medium text-amber-900 dark:border-amber-700 dark:bg-amber-950/60 dark:text-amber-200"
        >
          {copyError}
        </p>
      )}

      <div aria-live="polite" className="sr-only">
        {copiedId ? tr('Copied command to clipboard') : ''}
      </div>

      <ol className="surface divide-y divide-slate-200/80 dark:divide-white/10">
        {STEPS.map((step, index) => (
          <motion.li
            key={step.id}
            initial={{ opacity: 0, y: 8 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ duration: 0.22, delay: index * 0.045, ease: EASE_SETTLE }}
            className="px-4 py-4 sm:px-5"
          >
            <div className="flex items-start gap-3">
              <span className="mt-0.5 inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg border border-slate-200/90 bg-gradient-to-b from-white to-slate-100 font-mono text-[11px] font-bold tabular-nums text-slate-700 shadow-xs dark:border-white/15 dark:from-white/10 dark:to-white/[0.03] dark:text-sky-300">
                {String(index + 1).padStart(2, '0')}
              </span>
              <div className="min-w-0 flex-1">
                <h3 className="text-[13px] font-semibold text-slate-900 dark:text-white">
                  {tr(step.title)}
                </h3>
                <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                  {tr(step.hint)}
                </p>
                <div className="mt-2.5 flex items-center gap-2 overflow-hidden rounded-lg border border-slate-200 bg-slate-50/80 px-3 py-2 dark:border-white/10 dark:bg-black/40">
                  <Terminal className="h-3.5 w-3.5 shrink-0 text-slate-400" aria-hidden="true" />
                  <code className="min-w-0 flex-1 overflow-x-auto whitespace-nowrap text-[11px] text-slate-800 dark:text-slate-200">
                    {step.command}
                  </code>
                  <motion.button
                    type="button"
                    whileTap={{ scale: 0.9 }}
                    transition={{ duration: 0.12, ease: EASE_SETTLE }}
                    onClick={() => void handleCopy(step.id, step.command)}
                    aria-label={`${tr('Copy command for')} ${tr(step.title)}`}
                    className="inline-flex min-h-10 min-w-10 shrink-0 items-center justify-center rounded-md p-1.5 text-slate-500 transition-colors hover:bg-slate-200/70 hover:text-slate-700 dark:text-slate-400 dark:hover:bg-white/10 dark:hover:text-white"
                  >
                    <AnimatePresence mode="wait" initial={false}>
                      {copiedId === step.id ? (
                        <motion.span
                          key="copied"
                          initial={{ scale: 0.6, opacity: 0 }}
                          animate={{ scale: 1, opacity: 1 }}
                          exit={{ scale: 0.6, opacity: 0 }}
                          transition={{ duration: 0.14, ease: EASE_SETTLE }}
                          className="inline-flex"
                        >
                          <Check className="h-3.5 w-3.5 text-emerald-500" aria-hidden="true" />
                        </motion.span>
                      ) : (
                        <motion.span
                          key="copy"
                          initial={{ scale: 0.6, opacity: 0 }}
                          animate={{ scale: 1, opacity: 1 }}
                          exit={{ scale: 0.6, opacity: 0 }}
                          transition={{ duration: 0.14, ease: EASE_SETTLE }}
                          className="inline-flex"
                        >
                          <Copy className="h-3.5 w-3.5" aria-hidden="true" />
                        </motion.span>
                      )}
                    </AnimatePresence>
                  </motion.button>
                </div>
              </div>
            </div>
          </motion.li>
        ))}
      </ol>

      <div className="surface space-y-2 p-4 sm:px-5">
        <h3 className="text-[13px] font-semibold text-slate-900 dark:text-white">
          {tr('Safe Exit & Uninstall Recovery')}
        </h3>
        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
          {tr('To uninstall Ironclax OS cleanly without factory resetting, wait out your configured Release Friction cooldown inside Admin Settings -> Remove Device Ownership. It releases all UserManager restrictions, package uninstall blocks, and Home launcher pins before handing back control.')}
        </p>
      </div>

      <details className="surface group px-4 py-4 sm:px-5">
        <summary className="flex cursor-pointer list-none items-center justify-between gap-3 text-[13px] font-semibold text-slate-900 dark:text-white">
          {tr('Verification matrix')}
          <ChevronDown
            className="h-4 w-4 text-slate-400 transition-transform group-open:rotate-180"
            aria-hidden="true"
          />
        </summary>
        <dl className="mt-4 space-y-3">
          {MATRIX.map((row) => (
            <div key={tr(row.requirement)}>
              <dt className="text-xs font-medium text-slate-900 dark:text-slate-100">
                {tr(row.requirement)}
              </dt>
              <dd className="break-words text-xs text-slate-500 dark:text-slate-400">
                {tr(row.implementation)}
              </dd>
            </div>
          ))}
        </dl>
      </details>
    </section>
  );
};
