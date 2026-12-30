import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  Clock,
  Lock,
  Plus,
  RotateCcw,
  ShieldCheck,
  Trash2,
  Users,
} from 'lucide-react';
import {
  AppTimerGroup,
  AppTimerPolicy,
  AppTimerRule,
  AppTimerRuntimeState,
  DEFAULT_APP_TIMER_POLICY,
  advanceAppTimerTick,
  createEmptyTimerRuntimeState,
  evaluateAppTimerStatus,
  formatResetHourLabel,
  formatTimerRemainingCompact,
  groupHasActiveConstraint,
  ruleHasActiveConstraint,
  sanitizeAppTimerPolicy,
} from '../utils/appTimerEngine';

export interface AppTimersAppOption {
  packageName: string;
  label: string;
}

interface AppTimersPanelProps {
  policy: AppTimerPolicy | undefined;
  apps: AppTimersAppOption[];
  tamperWarningsCount: number;
  frictionActive: boolean;
  onUpdatePolicy: (nextPolicy: AppTimerPolicy) => { ok: boolean; error?: string };
}

const RESET_HOURS = Array.from({ length: 24 }, (_, idx) => idx);

function parseNonNegInt(raw: string, max: number): number {
  const num = Number(raw);
  if (!Number.isFinite(num) || num < 0) return 0;
  return Math.min(max, Math.floor(num));
}

function describeBlockReason(reason: string, groupName: string | null): string {
  switch (reason) {
    case 'daily_limit':
      return 'Daily limit reached. App stays suspended until the next reset hour.';
    case 'group_limit':
      return `Shared budget reached for ${groupName ?? 'this group'}. All apps in the group stay suspended until reset.`;
    case 'session_break':
      return 'Session cap reached. Take a short break before opening this app again.';
    case 'group_break':
      return `Break required for ${groupName ?? 'this group'}. Apps reopen when the cooldown finishes.`;
    case 'missing_usage_stats':
      return 'Usage Access is turned off. Timed apps fail closed until permission is restored.';
    case 'missing_accessibility':
      return 'Accessibility Guard is turned off. Timed apps fail closed until the guard is enabled.';
    case 'clock_tamper':
      return 'Clock rollback detected. Timed apps stay suspended until an admin clears the lock.';
    default:
      return 'App is currently allowed.';
  }
}

export const AppTimersPanel: React.FC<AppTimersPanelProps> = ({
  policy,
  apps,
  tamperWarningsCount,
  frictionActive,
  onUpdatePolicy,
}) => {
  const current = useMemo(
    () => sanitizeAppTimerPolicy(policy ?? DEFAULT_APP_TIMER_POLICY),
    [policy]
  );

  const [notice, setNotice] = useState<{ kind: 'error' | 'ok'; text: string } | null>(null);

  // Add/update per-app rule form
  const [draftAppPkg, setDraftAppPkg] = useState<string>(apps[0]?.packageName ?? '');
  const [draftWeekday, setDraftWeekday] = useState('30');
  const [draftWeekend, setDraftWeekend] = useState('45');
  const [draftSessionCap, setDraftSessionCap] = useState('15');
  const [draftBreakCooldown, setDraftBreakCooldown] = useState('10');
  const [draftWarn5, setDraftWarn5] = useState(true);
  const [draftWarn1, setDraftWarn1] = useState(true);

  // Group budget form
  const [groupName, setGroupName] = useState('');
  const [groupPackages, setGroupPackages] = useState<string[]>([]);
  const [groupWeekday, setGroupWeekday] = useState('45');
  const [groupWeekend, setGroupWeekend] = useState('60');
  const [groupSessionCap, setGroupSessionCap] = useState('20');
  const [groupBreakCooldown, setGroupBreakCooldown] = useState('10');

  // Simulator preview state
  const [simNowMs, setSimNowMs] = useState(() => Date.now());
  const [simElapsedMs, setSimElapsedMs] = useState(10_000);
  const [simUsageGranted, setSimUsageGranted] = useState(true);
  const [simA11yGranted, setSimA11yGranted] = useState(true);
  const [simSelectedPkg, setSimSelectedPkg] = useState<string>(apps[0]?.packageName ?? '');
  const [simRuntime, setSimRuntime] = useState<AppTimerRuntimeState>(() =>
    createEmptyTimerRuntimeState(Date.now(), current.resetHour)
  );
  const [simLastWarning, setSimLastWarning] = useState<string | null>(null);

  const labelFor = (pkg: string): string =>
    apps.find((item) => item.packageName === pkg)?.label ?? pkg;

  const commitPolicy = (next: AppTimerPolicy, successText: string) => {
    const res = onUpdatePolicy(next);
    if (!res.ok) {
      setNotice({
        kind: 'error',
        text: res.error ?? 'Change blocked while release friction is active.',
      });
      return;
    }
    setNotice({ kind: 'ok', text: successText });
  };

  const configuredRuleEntries = Object.entries(current.rules);
  const activeTimedPackages = useMemo(() => {
    const set = new Set<string>();
    for (const [pkg, rule] of Object.entries(current.rules)) {
      if (ruleHasActiveConstraint(rule)) set.add(pkg);
    }
    for (const group of current.groups) {
      if (groupHasActiveConstraint(group)) {
        for (const pkg of group.packages) set.add(pkg);
      }
    }
    return Array.from(set);
  }, [current]);

  const effectiveSimPkg =
    activeTimedPackages.includes(simSelectedPkg)
      ? simSelectedPkg
      : activeTimedPackages[0] ?? simSelectedPkg;

  const simEval = useMemo(() => {
    if (!effectiveSimPkg) return null;
    return evaluateAppTimerStatus({
      policy: current,
      runtime: simRuntime,
      packageName: effectiveSimPkg,
      nowMs: simNowMs,
      usageStatsGranted: simUsageGranted,
      accessibilityEnabled: simA11yGranted,
    });
  }, [current, simRuntime, effectiveSimPkg, simNowMs, simUsageGranted, simA11yGranted]);

  const handleSaveRule = () => {
    const targetPkg = draftAppPkg || apps[0]?.packageName;
    if (!targetPkg) {
      setNotice({ kind: 'error', text: 'Select an app before saving a timer rule.' });
      return;
    }
    const nextRule: AppTimerRule = {
      enabled: true,
      weekdayLimitMinutes: parseNonNegInt(draftWeekday, 1440),
      weekendLimitMinutes: parseNonNegInt(draftWeekend, 1440),
      sessionCapMinutes: parseNonNegInt(draftSessionCap, 240),
      breakCooldownMinutes: parseNonNegInt(draftBreakCooldown, 240),
      warnAt5Min: draftWarn5,
      warnAt1Min: draftWarn1,
    };
    if (!ruleHasActiveConstraint(nextRule)) {
      setNotice({
        kind: 'error',
        text: 'Enter a weekday limit, weekend limit, or session cap greater than 0.',
      });
      return;
    }
    commitPolicy(
      {
        ...current,
        rules: {
          ...current.rules,
          [targetPkg]: nextRule,
        },
      },
      `Saved timer rule for ${labelFor(targetPkg)}.`
    );
    setSimSelectedPkg(targetPkg);
  };

  const handleToggleRuleEnabled = (pkg: string) => {
    const existing = current.rules[pkg];
    if (!existing) return;
    commitPolicy(
      {
        ...current,
        rules: {
          ...current.rules,
          [pkg]: { ...existing, enabled: !existing.enabled },
        },
      },
      `${existing.enabled ? 'Paused' : 'Resumed'} timer rule for ${labelFor(pkg)}.`
    );
  };

  const handleDeleteRule = (pkg: string) => {
    const nextRules = { ...current.rules };
    delete nextRules[pkg];
    commitPolicy({ ...current, rules: nextRules }, `Removed timer rule for ${labelFor(pkg)}.`);
  };

  const handleToggleGroupPkg = (pkg: string) => {
    setGroupPackages((prev) =>
      prev.includes(pkg) ? prev.filter((item) => item !== pkg) : [...prev, pkg]
    );
  };

  const handleCreateGroup = () => {
    const trimmedName = groupName.trim();
    if (!trimmedName) {
      setNotice({ kind: 'error', text: 'Enter a group name before creating a budget.' });
      return;
    }
    if (groupPackages.length < 2) {
      setNotice({ kind: 'error', text: 'Select at least 2 apps for a shared group budget.' });
      return;
    }
    const nextGroup: AppTimerGroup = {
      id: `grp_${Date.now().toString(36)}`,
      name: trimmedName.slice(0, 40),
      packages: groupPackages,
      weekdayLimitMinutes: parseNonNegInt(groupWeekday, 1440),
      weekendLimitMinutes: parseNonNegInt(groupWeekend, 1440),
      sessionCapMinutes: parseNonNegInt(groupSessionCap, 240),
      breakCooldownMinutes: parseNonNegInt(groupBreakCooldown, 240),
    };
    if (!groupHasActiveConstraint(nextGroup)) {
      setNotice({
        kind: 'error',
        text: 'Enter a daily limit or session cap greater than 0 for the group.',
      });
      return;
    }
    commitPolicy(
      { ...current, groups: [...current.groups, nextGroup] },
      `Created shared budget ${nextGroup.name}.`
    );
    setGroupName('');
    setGroupPackages([]);
  };

  const handleDeleteGroup = (groupId: string, name: string) => {
    commitPolicy(
      { ...current, groups: current.groups.filter((g) => g.id !== groupId) },
      `Removed shared budget ${name}.`
    );
  };

  const handleAdvanceSim = (minutes: number) => {
    if (!effectiveSimPkg) return;
    const nextWall = simNowMs + minutes * 60_000;
    const nextElapsed = simElapsedMs + minutes * 60_000;
    const res = advanceAppTimerTick({
      policy: current,
      runtime: simRuntime,
      packageName: effectiveSimPkg,
      deltaSeconds: minutes * 60,
      nowWallMs: nextWall,
      nowElapsedMs: nextElapsed,
      usageStatsGranted: simUsageGranted,
      accessibilityEnabled: simA11yGranted,
    });
    setSimRuntime(res.runtime);
    setSimNowMs(nextWall);
    setSimElapsedMs(nextElapsed);
    if (res.emittedWarning && res.emittedWarning !== 'none') {
      setSimLastWarning(
        `${res.emittedWarning === '1m' ? '1 minute' : '5 minutes'} left for ${labelFor(effectiveSimPkg)}.`
      );
    }
  };

  const handleRollbackClock = () => {
    const rolledBackWall = simNowMs - 10 * 60_000;
    const nextElapsed = simElapsedMs + 5_000;
    const res = advanceAppTimerTick({
      policy: current,
      runtime: simRuntime,
      packageName: effectiveSimPkg || apps[0]?.packageName || 'com.example.app',
      deltaSeconds: 0,
      nowWallMs: rolledBackWall,
      nowElapsedMs: nextElapsed,
      usageStatsGranted: simUsageGranted,
      accessibilityEnabled: simA11yGranted,
    });
    setSimRuntime(res.runtime);
    setSimNowMs(rolledBackWall);
    setSimElapsedMs(nextElapsed);
    setSimLastWarning('Backwards clock shift detected. Timed apps failed closed.');
  };

  const handleResetSim = () => {
    const freshNow = Date.now();
    setSimNowMs(freshNow);
    setSimElapsedMs(10_000);
    setSimUsageGranted(true);
    setSimA11yGranted(true);
    setSimLastWarning(null);
    setSimRuntime(createEmptyTimerRuntimeState(freshNow, current.resetHour));
  };

  return (
    <section className="surface p-5 space-y-5" aria-labelledby="app-timers-heading">
      <div className="flex flex-wrap items-start justify-between gap-3 pb-3 border-b border-slate-200 dark:border-slate-800">
        <div className="min-w-0">
          <h3
            id="app-timers-heading"
            className="text-sm font-bold text-slate-900 dark:text-slate-100 flex items-center gap-2"
          >
            <Clock className="w-4 h-4 text-sky-600 dark:text-sky-400 shrink-0" aria-hidden="true" />
            Allowed app timers and integrity guardrails
          </h3>
          <p className="text-xs text-slate-600 dark:text-slate-400 mt-1">
            Configure weekday and weekend budgets, continuous session caps with break cooldowns,
            shared app groups, and tamper-resistant suspension rules. Emergency calls, the dialer,
            and Ironclax OS remain exempt.
          </p>
        </div>
        <div className="text-xs text-slate-600 dark:text-slate-400 tabular-nums shrink-0">
          {activeTimedPackages.length} timed apps, {tamperWarningsCount} tamper warnings
        </div>
      </div>

      {notice && (
        <div
          role={notice.kind === 'error' ? 'alert' : 'status'}
          className={`rounded-xl px-3.5 py-2.5 text-xs border flex items-start justify-between gap-2 ${
            notice.kind === 'error'
              ? 'border-amber-300 bg-amber-50 text-amber-900 dark:border-amber-500/40 dark:bg-amber-500/10 dark:text-amber-200'
              : 'border-emerald-300 bg-emerald-50 text-emerald-900 dark:border-emerald-500/40 dark:bg-emerald-500/10 dark:text-emerald-200'
          }`}
        >
          <span>{notice.text}</span>
          <button
            type="button"
            onClick={() => setNotice(null)}
            className="underline text-[11px] shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 rounded"
          >
            Dismiss
          </button>
        </div>
      )}

      {frictionActive && (
        <div className="rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900/60 px-3.5 py-2.5 text-xs text-slate-700 dark:text-slate-300 flex items-start gap-2">
          <Lock className="w-4 h-4 text-slate-500 shrink-0 mt-0.5" aria-hidden="true" />
          <span>
            Release friction is active. Tightening limits applies right away, while raising limits,
            removing rules, changing the reset hour, or disabling integrity guards is blocked until
            cleared on the device.
          </span>
        </div>
      )}

      {/* Reset hour & Integrity controls */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-xl border border-slate-200 dark:border-slate-800 p-4 space-y-3">
          <label
            htmlFor="app-timer-reset-hour"
            className="block text-xs font-semibold text-slate-900 dark:text-slate-100"
          >
            Custom daily reset hour
          </label>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Daily budgets and weekday or weekend selection roll over at this local hour instead of
            midnight.
          </p>
          <select
            id="app-timer-reset-hour"
            value={current.resetHour}
            onChange={(e) => {
              const hour = parseNonNegInt(e.target.value, 23);
              commitPolicy(
                { ...current, resetHour: hour },
                `Set daily reset hour to ${formatResetHourLabel(hour)}.`
              );
            }}
            className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 text-xs text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
          >
            {RESET_HOURS.map((hour) => (
              <option key={hour} value={hour}>
                {formatResetHourLabel(hour)}
              </option>
            ))}
          </select>
        </div>

        <div className="rounded-xl border border-slate-200 dark:border-slate-800 p-4 space-y-2.5">
          <div className="text-xs font-semibold text-slate-900 dark:text-slate-100 flex items-center gap-1.5">
            <ShieldCheck className="w-4 h-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
            Integrity guardrails
          </div>
          {(
            [
              {
                key: 'failClosedWithoutUsageStats',
                label: 'Fail closed if Usage Access is revoked',
              },
              {
                key: 'failClosedWithoutAccessibility',
                label: 'Fail closed if Accessibility Guard is disabled',
              },
              {
                key: 'enforceReleaseFriction',
                label: 'Require release friction to raise or remove limits',
              },
              {
                key: 'resuspendOnUpdateAndBoot',
                label: 'Re-suspend timed apps on reboot and app updates',
              },
            ] as const
          ).map((item) => (
            <label
              key={item.key}
              className="flex items-start gap-2.5 text-xs text-slate-700 dark:text-slate-300 cursor-pointer"
            >
              <input
                type="checkbox"
                checked={current.integrity[item.key]}
                onChange={(e) => {
                  const checked = e.target.checked;
                  commitPolicy(
                    {
                      ...current,
                      integrity: {
                        ...current.integrity,
                        [item.key]: checked,
                      },
                    },
                    `Updated integrity guardrail: ${item.label}.`
                  );
                }}
                className="mt-0.5 rounded border-slate-300 dark:border-slate-600 text-sky-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
              />
              <span>{item.label}</span>
            </label>
          ))}
        </div>
      </div>

      {/* Per-app timer rules */}
      <div className="rounded-xl border border-slate-200 dark:border-slate-800 p-4 space-y-4">
        <div>
          <h4 className="text-xs font-semibold text-slate-900 dark:text-slate-100">
            Per-app timer rules
          </h4>
          <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
            Set separate weekday and weekend caps (0 means no daily limit), optional continuous
            session caps with mandatory breaks, and 5m or 1m warnings.
          </p>
        </div>

        <div className="grid grid-cols-2 md:grid-cols-6 gap-2.5 items-end">
          <div className="col-span-2">
            <label
              htmlFor="app-timer-pkg"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Allowed app
            </label>
            <select
              id="app-timer-pkg"
              value={draftAppPkg}
              onChange={(e) => setDraftAppPkg(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            >
              {apps.map((app) => (
                <option key={app.packageName} value={app.packageName}>
                  {app.label}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label
              htmlFor="app-timer-weekday"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Weekday (min)
            </label>
            <input
              id="app-timer-weekday"
              type="number"
              min={0}
              max={1440}
              value={draftWeekday}
              onChange={(e) => setDraftWeekday(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-weekend"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Weekend (min)
            </label>
            <input
              id="app-timer-weekend"
              type="number"
              min={0}
              max={1440}
              value={draftWeekend}
              onChange={(e) => setDraftWeekend(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-session"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Session cap (min)
            </label>
            <input
              id="app-timer-session"
              type="number"
              min={0}
              max={240}
              value={draftSessionCap}
              onChange={(e) => setDraftSessionCap(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-break"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Break (min)
            </label>
            <input
              id="app-timer-break"
              type="number"
              min={0}
              max={240}
              value={draftBreakCooldown}
              onChange={(e) => setDraftBreakCooldown(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-4 text-xs text-slate-700 dark:text-slate-300">
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={draftWarn5}
                onChange={(e) => setDraftWarn5(e.target.checked)}
                className="rounded border-slate-300 dark:border-slate-600 text-sky-600 focus-visible:ring-2 focus-visible:ring-sky-500"
              />
              Warn at 5 min left
            </label>
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={draftWarn1}
                onChange={(e) => setDraftWarn1(e.target.checked)}
                className="rounded border-slate-300 dark:border-slate-600 text-sky-600 focus-visible:ring-2 focus-visible:ring-sky-500"
              />
              Warn at 1 min left
            </label>
          </div>
          <button
            type="button"
            onClick={handleSaveRule}
            className="min-h-10 px-3.5 py-2 rounded-lg bg-sky-600 hover:bg-sky-700 text-white text-xs font-semibold inline-flex items-center gap-1.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
          >
            <Plus className="w-3.5 h-3.5" aria-hidden="true" />
            Save app timer
          </button>
        </div>

        {configuredRuleEntries.length === 0 ? (
          <p className="text-xs text-slate-500 dark:text-slate-400">
            No per-app timer rules configured yet.
          </p>
        ) : (
          <div className="divide-y divide-slate-200 dark:divide-slate-800">
            {configuredRuleEntries.map(([pkg, rule]) => (
              <div key={pkg} className="py-2.5 flex flex-wrap items-center justify-between gap-3">
                <div className="min-w-0">
                  <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                    {labelFor(pkg)}{' '}
                    <span className="font-mono font-normal text-[11px] text-slate-500 dark:text-slate-400">
                      ({pkg})
                    </span>
                  </div>
                  <div className="text-[11px] text-slate-600 dark:text-slate-400 tabular-nums mt-0.5">
                    Weekday {rule.weekdayLimitMinutes}m, weekend {rule.weekendLimitMinutes}m,
                    session {rule.sessionCapMinutes}m with {rule.breakCooldownMinutes}m break
                    {rule.warnAt5Min || rule.warnAt1Min
                      ? `, alerts at ${[rule.warnAt5Min ? '5m' : '', rule.warnAt1Min ? '1m' : '']
                          .filter(Boolean)
                          .join(' and ')}`
                      : ', alerts off'}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => handleToggleRuleEnabled(pkg)}
                    className="min-h-9 px-2.5 rounded-lg border border-slate-300 dark:border-slate-700 text-[11px] font-medium text-slate-700 dark:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
                  >
                    {rule.enabled ? 'Pause rule' : 'Resume rule'}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDeleteRule(pkg)}
                    aria-label={`Remove timer rule for ${labelFor(pkg)}`}
                    className="min-h-9 min-w-9 rounded-lg border border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:text-red-600 dark:hover:text-red-400 hover:border-red-300 dark:hover:border-red-500/40 inline-flex items-center justify-center focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
                  >
                    <Trash2 className="w-3.5 h-3.5" aria-hidden="true" />
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Shared group budgets */}
      <div className="rounded-xl border border-slate-200 dark:border-slate-800 p-4 space-y-4">
        <div>
          <h4 className="text-xs font-semibold text-slate-900 dark:text-slate-100 flex items-center gap-1.5">
            <Users className="w-4 h-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
            Shared group budgets
          </h4>
          <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
            Combine 2 or more allowed apps under one shared daily limit and session break rule.
          </p>
        </div>

        <div className="grid grid-cols-2 md:grid-cols-6 gap-2.5 items-end">
          <div className="col-span-2">
            <label
              htmlFor="app-timer-group-name"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Group name
            </label>
            <input
              id="app-timer-group-name"
              type="text"
              maxLength={40}
              placeholder="Social apps"
              value={groupName}
              onChange={(e) => setGroupName(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-group-weekday"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Weekday (min)
            </label>
            <input
              id="app-timer-group-weekday"
              type="number"
              min={0}
              max={1440}
              value={groupWeekday}
              onChange={(e) => setGroupWeekday(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-group-weekend"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Weekend (min)
            </label>
            <input
              id="app-timer-group-weekend"
              type="number"
              min={0}
              max={1440}
              value={groupWeekend}
              onChange={(e) => setGroupWeekend(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-group-session"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Session cap (min)
            </label>
            <input
              id="app-timer-group-session"
              type="number"
              min={0}
              max={240}
              value={groupSessionCap}
              onChange={(e) => setGroupSessionCap(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
          <div>
            <label
              htmlFor="app-timer-group-break"
              className="block text-[11px] font-medium text-slate-700 dark:text-slate-300 mb-1"
            >
              Break (min)
            </label>
            <input
              id="app-timer-group-break"
              type="number"
              min={0}
              max={240}
              value={groupBreakCooldown}
              onChange={(e) => setGroupBreakCooldown(e.target.value)}
              className="w-full min-h-10 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs tabular-nums text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
            />
          </div>
        </div>

        <div className="flex flex-wrap gap-2">
          {apps.map((app) => {
            const selected = groupPackages.includes(app.packageName);
            return (
              <button
                key={app.packageName}
                type="button"
                aria-pressed={selected}
                onClick={() => handleToggleGroupPkg(app.packageName)}
                className={`min-h-9 px-2.5 rounded-lg text-xs border transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                  selected
                    ? 'border-sky-600 bg-sky-50 text-sky-900 font-medium dark:border-sky-400 dark:bg-sky-500/20 dark:text-sky-100'
                    : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-300 dark:hover:bg-slate-800'
                }`}
              >
                {app.label}
              </button>
            );
          })}
        </div>

        <div className="flex justify-end">
          <button
            type="button"
            onClick={handleCreateGroup}
            className="min-h-10 px-3.5 py-2 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-semibold text-slate-900 dark:text-slate-100 inline-flex items-center gap-1.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
          >
            <Plus className="w-3.5 h-3.5" aria-hidden="true" />
            Create group budget
          </button>
        </div>

        {current.groups.length === 0 ? (
          <p className="text-xs text-slate-500 dark:text-slate-400">
            No shared group budgets created yet.
          </p>
        ) : (
          <div className="divide-y divide-slate-200 dark:divide-slate-800">
            {current.groups.map((group) => (
              <div key={group.id} className="py-2.5 flex flex-wrap items-center justify-between gap-3">
                <div className="min-w-0">
                  <div className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                    {group.name}
                  </div>
                  <div className="text-[11px] text-slate-600 dark:text-slate-400 tabular-nums mt-0.5">
                    {group.packages.map(labelFor).join(', ')} | Weekday {group.weekdayLimitMinutes}
                    m, weekend {group.weekendLimitMinutes}m, session {group.sessionCapMinutes}m
                    with {group.breakCooldownMinutes}m break
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => handleDeleteGroup(group.id, group.name)}
                  aria-label={`Remove group budget ${group.name}`}
                  className="min-h-9 min-w-9 rounded-lg border border-slate-300 dark:border-slate-700 text-slate-600 dark:text-slate-300 hover:text-red-600 dark:hover:text-red-400 inline-flex items-center justify-center focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
                >
                  <Trash2 className="w-3.5 h-3.5" aria-hidden="true" />
                </button>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* Interactive runtime preview */}
      <div className="rounded-xl border border-slate-200 dark:border-slate-800 p-4 space-y-3 bg-slate-50/70 dark:bg-slate-900/40">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h4 className="text-xs font-semibold text-slate-900 dark:text-slate-100">
            Timer enforcement preview
          </h4>
          <button
            type="button"
            onClick={handleResetSim}
            className="min-h-8 px-2.5 rounded-lg border border-slate-300 dark:border-slate-700 text-[11px] font-medium text-slate-700 dark:text-slate-200 hover:bg-white dark:hover:bg-slate-800 inline-flex items-center gap-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
          >
            <RotateCcw className="w-3 h-3" aria-hidden="true" />
            Reset preview
          </button>
        </div>

        {activeTimedPackages.length === 0 ? (
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Add a per-app rule or shared group budget above to preview suspension, warnings, and
            integrity checks.
          </p>
        ) : (
          <>
            <div className="flex flex-wrap items-center gap-3">
              <label htmlFor="app-timer-sim-pkg" className="sr-only">
                Preview app
              </label>
              <select
                id="app-timer-sim-pkg"
                value={effectiveSimPkg}
                onChange={(e) => setSimSelectedPkg(e.target.value)}
                className="min-h-9 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 text-xs text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
              >
                {activeTimedPackages.map((pkg) => (
                  <option key={pkg} value={pkg}>
                    {labelFor(pkg)}
                  </option>
                ))}
              </select>

              <label className="flex items-center gap-1.5 text-xs text-slate-700 dark:text-slate-300 cursor-pointer">
                <input
                  type="checkbox"
                  checked={simUsageGranted}
                  onChange={(e) => setSimUsageGranted(e.target.checked)}
                />
                Usage Access
              </label>
              <label className="flex items-center gap-1.5 text-xs text-slate-700 dark:text-slate-300 cursor-pointer">
                <input
                  type="checkbox"
                  checked={simA11yGranted}
                  onChange={(e) => setSimA11yGranted(e.target.checked)}
                />
                Accessibility Guard
              </label>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {[1, 5, 15].map((mins) => (
                <button
                  key={mins}
                  type="button"
                  onClick={() => handleAdvanceSim(mins)}
                  className="min-h-9 px-3 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-medium tabular-nums text-slate-800 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500"
                >
                  Simulate +{mins}m
                </button>
              ))}
              <button
                type="button"
                onClick={handleRollbackClock}
                className="min-h-9 px-3 rounded-lg border border-amber-300 dark:border-amber-500/40 bg-amber-50 dark:bg-amber-500/10 hover:bg-amber-100 dark:hover:bg-amber-500/20 text-xs font-medium text-amber-900 dark:text-amber-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500"
              >
                Simulate clock rollback
              </button>
            </div>

            {simLastWarning && (
              <div className="text-xs text-amber-800 dark:text-amber-200 bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/30 rounded-lg px-3 py-2 flex items-center gap-2">
                <AlertTriangle className="w-3.5 h-3.5 shrink-0" aria-hidden="true" />
                <span>{simLastWarning}</span>
              </div>
            )}

            {simEval && (
              <div
                className={`rounded-xl border p-3.5 text-xs space-y-1.5 ${
                  simEval.blocked
                    ? 'border-red-300 bg-red-50 text-red-900 dark:border-red-500/40 dark:bg-red-500/10 dark:text-red-100'
                    : 'border-slate-200 bg-white text-slate-800 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100'
                }`}
              >
                <div className="font-semibold flex flex-wrap items-center justify-between gap-2">
                  <span>
                    {simEval.blocked
                      ? `Blocked overlay: ${labelFor(simEval.packageName)}`
                      : `Allowed: ${labelFor(simEval.packageName)}`}
                  </span>
                  <span className="font-mono text-[11px] tabular-nums">
                    {simEval.blocked
                      ? simEval.breakRemainingSeconds > 0
                        ? `Break ${formatTimerRemainingCompact(simEval.breakRemainingSeconds)}`
                        : 'Suspended'
                      : `${formatTimerRemainingCompact(simEval.remainingSeconds)} left`}
                  </span>
                </div>
                <p className="text-[11px] opacity-90">
                  {describeBlockReason(simEval.reason, simEval.groupName)}
                </p>
                <div className="text-[11px] font-mono tabular-nums opacity-80">
                  Daily {formatTimerRemainingCompact(simEval.dailyUsedSeconds)}
                  {simEval.dailyLimitSeconds > 0
                    ? ` / ${formatTimerRemainingCompact(simEval.dailyLimitSeconds)}`
                    : ' (no daily cap)'}
                  {simEval.groupLimitSeconds > 0
                    ? `, Group ${formatTimerRemainingCompact(simEval.groupUsedSeconds)} / ${formatTimerRemainingCompact(simEval.groupLimitSeconds)}`
                    : ''}
                  , Reset {formatResetHourLabel(current.resetHour)}
                </div>
              </div>
            )}
          </>
        )}
      </div>
    </section>
  );
};
