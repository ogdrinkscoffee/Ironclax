import React, { useEffect, useMemo, useState } from 'react';
import {
  ALL_DAYS_MASK,
  DAY_LABELS,
  DEFAULT_ALLOWED_SCHEDULE_POLICY,
  DEFAULT_BLOCK_SCREEN_POLICY,
  DEFAULT_FOCUS_PROFILES_POLICY,
  DEFAULT_SHIELD_SUITE_POLICY,
  WEEKDAYS_MASK,
  WEEKENDS_MASK,
  calculateEarnedMinutes,
  evaluateAllowedSchedule,
  formatDayMask,
  formatMinuteOfDay,
  formatPartnerSummaryReport,
  matchUrlPolicy,
  resolveActiveFocusProfile,
  type AllowedSchedulePolicy,
  type BlockEventCategory,
  type BlockRedirectTarget,
  type BlockScreenMode,
  type BlockScreenPolicy,
  type FocusProfile,
  type FocusProfilesPolicy,
  type GuardSuiteBundle,
  type InterventionStyle,
  type ScheduleWindow,
  type ShieldSuitePolicy,
} from '../utils/guardSuiteEngine';

interface SimpleApp {
  packageName: string;
  label: string;
}

interface GuardSuitePanelProps {
  allowedSchedulePolicy?: AllowedSchedulePolicy;
  blockScreenPolicy?: BlockScreenPolicy;
  focusProfilesPolicy?: FocusProfilesPolicy;
  shieldSuitePolicy?: ShieldSuitePolicy;
  apps: SimpleApp[];
  blockedAttemptsToday: number;
  tamperWarningsCount: number;
  cleanStreakDays?: number;
  deviceLabel?: string;
  frictionActive: boolean;
  onUpdateBundle: (next: GuardSuiteBundle) => { ok: boolean; error?: string };
}

type SuiteTab = 'schedules' | 'popup' | 'focus' | 'shield' | 'partner';

function timeInputToMinute(value: string): number {
  const parts = value.split(':');
  const h = Math.max(0, Math.min(23, Number(parts[0] ?? 0) || 0));
  const m = Math.max(0, Math.min(59, Number(parts[1] ?? 0) || 0));
  return h * 60 + m;
}

export const GuardSuitePanel: React.FC<GuardSuitePanelProps> = ({
  allowedSchedulePolicy,
  blockScreenPolicy,
  focusProfilesPolicy,
  shieldSuitePolicy,
  apps,
  blockedAttemptsToday,
  tamperWarningsCount,
  cleanStreakDays = 0,
  deviceLabel = 'Android device',
  frictionActive,
  onUpdateBundle,
}) => {
  const sched = allowedSchedulePolicy ?? DEFAULT_ALLOWED_SCHEDULE_POLICY;
  const popup = blockScreenPolicy ?? DEFAULT_BLOCK_SCREEN_POLICY;
  const focus = focusProfilesPolicy ?? DEFAULT_FOCUS_PROFILES_POLICY;
  const shield = shieldSuitePolicy ?? DEFAULT_SHIELD_SUITE_POLICY;

  const [tab, setTab] = useState<SuiteTab>('schedules');
  const [notice, setNotice] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  // Schedule editor inputs
  const [schedPkg, setSchedPkg] = useState(apps[0]?.packageName ?? '');
  const [schedDays, setSchedDays] = useState<number>(WEEKDAYS_MASK);
  const [schedStart, setSchedStart] = useState('09:00');
  const [schedEnd, setSchedEnd] = useState('17:00');

  // Focus profile creation
  const [newFocusName, setNewFocusName] = useState('');
  const [selectedFocusId, setSelectedFocusId] = useState<string>(focus.profiles[0]?.id ?? '');
  const [wifiDraft, setWifiDraft] = useState('');

  // Shield URL & app inputs
  const [blockedUrlDraft, setBlockedUrlDraft] = useState('');
  const [allowedUrlDraft, setAllowedUrlDraft] = useState('');
  const [testUrl, setTestUrl] = useState('https://www.google.com/search?q=focus');
  const [capPkg, setCapPkg] = useState(apps[0]?.packageName ?? '');
  const [capLimit, setCapLimit] = useState(6);
  const [ivPkg, setIvPkg] = useState(apps[0]?.packageName ?? '');
  const [ivStyle, setIvStyle] = useState<InterventionStyle>('breathing');
  const [ivSeconds, setIvSeconds] = useState(10);
  const [ivMinChars, setIvMinChars] = useState(12);

  // Local drafts for text & numeric fields so typing never spams events/notices on every keystroke
  const [customMsgDraft, setCustomMsgDraft] = useState(popup.customMessage);
  const [whyDraft, setWhyDraft] = useState(popup.whyStatement);
  const [partnerEmailDraft, setPartnerEmailDraft] = useState(shield.partner.partnerEmail);
  const [focusWinDays, setFocusWinDays] = useState<number>(WEEKDAYS_MASK);
  const [focusWinStart, setFocusWinStart] = useState('09:00');
  const [focusWinEnd, setFocusWinEnd] = useState('12:00');

  useEffect(() => {
    setCustomMsgDraft(popup.customMessage);
  }, [popup.customMessage]);

  useEffect(() => {
    setWhyDraft(popup.whyStatement);
  }, [popup.whyStatement]);

  useEffect(() => {
    setPartnerEmailDraft(shield.partner.partnerEmail);
  }, [shield.partner.partnerEmail]);

  // Earned time calculator inputs
  const [simHabits, setSimHabits] = useState(2);
  const [simFocusMins, setSimFocusMins] = useState(45);

  const commit = (partial: Partial<GuardSuiteBundle>, successMessage: string) => {
    const next: GuardSuiteBundle = {
      allowedSchedulePolicy: partial.allowedSchedulePolicy ?? sched,
      blockScreenPolicy: partial.blockScreenPolicy ?? popup,
      focusProfilesPolicy: partial.focusProfilesPolicy ?? focus,
      shieldSuitePolicy: partial.shieldSuitePolicy ?? shield,
    };
    const res = onUpdateBundle(next);
    if (!res.ok) {
      setNotice({ kind: 'err', text: res.error ?? 'Could not save changes.' });
    } else {
      setNotice({ kind: 'ok', text: successMessage });
    }
  };

  const selectedProfile = useMemo(
    () => focus.profiles.find((p) => p.id === selectedFocusId) ?? focus.profiles[0] ?? null,
    [focus.profiles, selectedFocusId]
  );

  const [geoLatDraft, setGeoLatDraft] = useState(String(selectedProfile?.geofence.latitude ?? 0));
  const [geoLonDraft, setGeoLonDraft] = useState(String(selectedProfile?.geofence.longitude ?? 0));
  const [geoRadiusDraft, setGeoRadiusDraft] = useState(String(selectedProfile?.geofence.radiusMeters ?? 200));

  useEffect(() => {
    setGeoLatDraft(String(selectedProfile?.geofence.latitude ?? 0));
    setGeoLonDraft(String(selectedProfile?.geofence.longitude ?? 0));
    setGeoRadiusDraft(String(selectedProfile?.geofence.radiusMeters ?? 200));
  }, [selectedProfile?.id, selectedProfile?.geofence.latitude, selectedProfile?.geofence.longitude, selectedProfile?.geofence.radiusMeters]);

  const activeFocusNow = useMemo(
    () => resolveActiveFocusProfile(focus, { nowMs: Date.now() }),
    [focus]
  );

  const urlTestResult = useMemo(() => matchUrlPolicy(shield, testUrl), [shield, testUrl]);
  const simEarned = useMemo(
    () => calculateEarnedMinutes(shield.controlledBreaks, simHabits, simFocusMins),
    [shield.controlledBreaks, simHabits, simFocusMins]
  );

  const enabledPackLabels = useMemo(() => {
    const out: string[] = [];
    if (shield.categoryPacks.adult) out.push('Adult');
    if (shield.categoryPacks.gambling) out.push('Gambling');
    if (shield.categoryPacks.socialVideo) out.push('Social and video');
    if (shield.categoryPacks.gamingShoppingNewsDating) out.push('Gaming, shopping, news, dating');
    return out;
  }, [shield.categoryPacks]);

  const partnerReport = useMemo(
    () =>
      formatPartnerSummaryReport({
        deviceLabel,
        cleanStreakDays,
        blockedAttemptsToday,
        tamperWarningsCount,
        activeFocusName: activeFocusNow?.name ?? null,
        enabledPacks: enabledPackLabels,
      }),
    [deviceLabel, cleanStreakDays, blockedAttemptsToday, tamperWarningsCount, activeFocusNow, enabledPackLabels]
  );

  const appLabelFor = (pkg: string) => apps.find((a) => a.packageName === pkg)?.label ?? pkg;

  const updateProfile = (profileId: string, updater: (p: FocusProfile) => FocusProfile, msg: string) => {
    const nextProfiles = focus.profiles.map((p) => (p.id === profileId ? updater(p) : p));
    commit({ focusProfilesPolicy: { ...focus, profiles: nextProfiles } }, msg);
  };

  const tabs: Array<{ id: SuiteTab; label: string }> = [
    { id: 'schedules', label: 'Allowed schedules' },
    { id: 'popup', label: 'Block popup' },
    { id: 'focus', label: 'Focus profiles' },
    { id: 'shield', label: 'Shield and guards' },
    { id: 'partner', label: 'Partner and breaks' },
  ];

  const inputCls =
    'rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-2.5 py-1.5 text-sm text-slate-900 dark:text-slate-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500';
  const btnOutlineCls =
    'rounded-md border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-800 dark:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500';
  const btnPrimaryCls =
    'rounded-md bg-sky-700 dark:bg-sky-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-sky-800 dark:hover:bg-sky-500 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500';

  return (
    <section className="surface p-5 space-y-4">
      <div className="flex flex-wrap items-start justify-between gap-3 pb-3 border-b border-slate-200 dark:border-slate-800">
        <div className="min-w-0">
          <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
            Extended protection suite
          </h3>
          <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
            Allowed app schedules, block popup design, Focus mode profiles, browser shields, strict anti-bypass guards, partner reports, and earned breaks.
          </p>
        </div>
        {frictionActive && (
          <span className="rounded-md border border-amber-300 dark:border-amber-700 bg-amber-50 dark:bg-amber-950/60 px-2.5 py-1 text-xs font-medium text-amber-900 dark:text-amber-200">
            Release friction active
          </span>
        )}
      </div>

      <div className="flex flex-wrap gap-1.5 border-b border-slate-200 dark:border-slate-800 pb-2" role="tablist" aria-label="Extended protection suite sections">
        {tabs.map((item) => {
          const active = tab === item.id;
          return (
            <button
              key={item.id}
              type="button"
              role="tab"
              aria-selected={active}
              onClick={() => {
                setTab(item.id);
                setNotice(null);
              }}
              className={`rounded-md px-3 py-1.5 text-xs font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                active
                  ? 'bg-slate-900 text-white dark:bg-slate-100 dark:text-slate-900'
                  : 'border border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800'
              }`}
            >
              {item.label}
            </button>
          );
        })}
      </div>

      {notice && (
        <div
          role="status"
          className={`rounded-md border px-3 py-2 text-xs ${
            notice.kind === 'ok'
              ? 'border-emerald-300 dark:border-emerald-800 bg-emerald-50 dark:bg-emerald-950/50 text-emerald-900 dark:text-emerald-200'
              : 'border-rose-300 dark:border-rose-800 bg-rose-50 dark:bg-rose-950/50 text-rose-900 dark:text-rose-200'
          }`}
        >
          {notice.text}
        </div>
      )}

      {tab === 'schedules' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <label className="flex items-center gap-2 text-sm text-slate-900 dark:text-slate-100">
              <input
                type="checkbox"
                checked={sched.enabled}
                onChange={(e) => commit({ allowedSchedulePolicy: { ...sched, enabled: e.target.checked } }, e.target.checked ? 'Allowed app schedules enabled.' : 'Allowed app schedules disabled.')}
                className="h-4 w-4 accent-sky-600"
              />
              Enforce allowed app schedules
            </label>
            <label className="flex items-center gap-2 text-xs text-slate-700 dark:text-slate-300">
              Grace warning (minutes)
              <input
                type="number"
                min={0}
                max={15}
                value={sched.graceWarningMinutes}
                onChange={(e) => commit({ allowedSchedulePolicy: { ...sched, graceWarningMinutes: Math.max(0, Math.min(15, Number(e.target.value) || 0)) } }, 'Grace warning updated.')}
                className={`${inputCls} w-16`}
              />
            </label>
          </div>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            Both the allowed schedule window and the daily app timer must permit access. Overnight ranges like 22:00 to 06:00 are supported.
          </p>

          <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-3">
            <div className="flex flex-wrap items-end gap-2">
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300 min-w-[180px] flex-1">
                Allowed app
                <select value={schedPkg} onChange={(e) => setSchedPkg(e.target.value)} className={inputCls}>
                  {apps.map((a) => (
                    <option key={a.packageName} value={a.packageName}>
                      {a.label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                Start
                <input type="time" value={schedStart} onChange={(e) => setSchedStart(e.target.value)} className={inputCls} />
              </label>
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                End
                <input type="time" value={schedEnd} onChange={(e) => setSchedEnd(e.target.value)} className={inputCls} />
              </label>
              <button
                type="button"
                className={btnPrimaryCls}
                onClick={() => {
                  if (!schedPkg) return;
                  const s = timeInputToMinute(schedStart);
                  const e = timeInputToMinute(schedEnd);
                  if (s === e || schedDays === 0) {
                    setNotice({ kind: 'err', text: 'Pick at least one day and different start and end times.' });
                    return;
                  }
                  const win: ScheduleWindow = { dayMask: schedDays, startMinute: s, endMinute: e };
                  const prevWins = sched.appWindows[schedPkg] ?? [];
                  commit(
                    {
                      allowedSchedulePolicy: {
                        ...sched,
                        enabled: true,
                        appWindows: { ...sched.appWindows, [schedPkg]: [...prevWins, win].slice(0, 14) },
                      },
                    },
                    'Added schedule window.'
                  );
                }}
              >
                Add window
              </button>
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              {DAY_LABELS.map((d) => {
                const on = (schedDays & d.bit) !== 0;
                return (
                  <button
                    key={d.bit}
                    type="button"
                    onClick={() => setSchedDays((mask) => (mask & d.bit ? mask & ~d.bit : mask | d.bit))}
                    className={`rounded px-2 py-1 text-xs border focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                      on
                        ? 'bg-sky-700 text-white border-sky-700'
                        : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                    }`}
                  >
                    {d.short}
                  </button>
                );
              })}
              <button type="button" className={btnOutlineCls} onClick={() => setSchedDays(WEEKDAYS_MASK)}>Weekdays</button>
              <button type="button" className={btnOutlineCls} onClick={() => setSchedDays(WEEKENDS_MASK)}>Weekends</button>
              <button type="button" className={btnOutlineCls} onClick={() => setSchedDays(ALL_DAYS_MASK)}>Every day</button>
            </div>
          </div>

          <div className="space-y-2">
            {Object.entries(sched.appWindows).length === 0 ? (
              <p className="text-xs text-slate-600 dark:text-slate-400">No app schedule windows added yet. Apps follow daily timers only until a window is added.</p>
            ) : (
              Object.entries(sched.appWindows).map(([pkg, wins]) => {
                const evalNow = evaluateAllowedSchedule(sched, pkg, [], Date.now());
                return (
                  <div key={pkg} className="rounded-md border border-slate-200 dark:border-slate-800 p-3 flex flex-wrap items-center justify-between gap-2">
                    <div className="space-y-1 min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="text-sm font-medium text-slate-900 dark:text-slate-100">{appLabelFor(pkg)}</span>
                        <span className={`rounded px-1.5 py-0.5 text-[11px] font-medium ${evalNow.allowed ? 'bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200' : 'bg-rose-100 text-rose-900 dark:bg-rose-950 dark:text-rose-200'}`}>
                          {evalNow.allowed ? 'Open now' : 'Blocked now'}
                        </span>
                      </div>
                      <ul className="text-xs text-slate-600 dark:text-slate-400 space-y-0.5">
                        {wins.map((w, i) => (
                          <li key={i}>
                            {formatDayMask(w.dayMask)}: {formatMinuteOfDay(w.startMinute)} to {formatMinuteOfDay(w.endMinute)}
                          </li>
                        ))}
                      </ul>
                    </div>
                    <button
                      type="button"
                      className={btnOutlineCls}
                      onClick={() => {
                        const nextMap = { ...sched.appWindows };
                        delete nextMap[pkg];
                        commit({ allowedSchedulePolicy: { ...sched, appWindows: nextMap } }, 'Removed app schedule.');
                      }}
                    >
                      Remove
                    </button>
                  </div>
                );
              })
            )}
          </div>
        </div>
      )}

      {tab === 'popup' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="space-y-3">
            <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
              Display style
              <select
                value={popup.mode}
                onChange={(e) => commit({ blockScreenPolicy: { ...popup, mode: e.target.value as BlockScreenMode } }, 'Block screen style saved.')}
                className={inputCls}
              >
                <option value="overlay">Full-screen calm overlay</option>
                <option value="popup_card">Floating popup card</option>
                <option value="silent_home">Silent return to Home</option>
              </select>
            </label>

            <div className="space-y-1.5">
              <p className="text-xs font-medium text-slate-800 dark:text-slate-200">Trigger categories</p>
              {(
                [
                  ['appsAndTimers', 'Blocked apps and app timer limits'],
                  ['webAndBrowsers', 'Blocked websites, keywords, and unsupported browsers'],
                  ['feedsAndClipboard', 'In-app browsers, short-form feeds, and clipboard blocks'],
                  ['focusAndSchedules', 'Focus mode and allowed schedule lockouts'],
                ] as Array<[BlockEventCategory, string]>
              ).map(([key, label]) => (
                <label key={key} className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                  <input
                    type="checkbox"
                    checked={popup.enabledCategories[key]}
                    onChange={(e) =>
                      commit(
                        {
                          blockScreenPolicy: {
                            ...popup,
                            enabledCategories: { ...popup.enabledCategories, [key]: e.target.checked },
                          },
                        },
                        'Updated trigger category.'
                      )
                    }
                    className="h-4 w-4 accent-sky-600"
                  />
                  {label}
                </label>
              ))}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="guard-custom-msg" className="block text-xs text-slate-700 dark:text-slate-300">
                Custom message
              </label>
              <div className="flex gap-2 items-start">
                <textarea
                  id="guard-custom-msg"
                  rows={2}
                  maxLength={220}
                  value={customMsgDraft}
                  onChange={(e) => setCustomMsgDraft(e.target.value)}
                  className={`${inputCls} flex-1`}
                />
                <button
                  type="button"
                  className={btnOutlineCls}
                  onClick={() => commit({ blockScreenPolicy: { ...popup, customMessage: customMsgDraft.trim() || DEFAULT_BLOCK_SCREEN_POLICY.customMessage } }, 'Saved block message.')}
                >
                  Save
                </button>
              </div>
            </div>

            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={popup.showWhyStatement}
                onChange={(e) => commit({ blockScreenPolicy: { ...popup, showWhyStatement: e.target.checked } }, 'Updated why-statement display.')}
                className="h-4 w-4 accent-sky-600"
              />
              Show personal why-statement
            </label>
            <div className="flex gap-2">
              <input
                type="text"
                aria-label="Personal why-statement"
                maxLength={220}
                placeholder="Write the reason you set these boundaries"
                value={whyDraft}
                onChange={(e) => setWhyDraft(e.target.value)}
                className={`${inputCls} flex-1`}
              />
              <button
                type="button"
                className={btnOutlineCls}
                onClick={() => commit({ blockScreenPolicy: { ...popup, whyStatement: whyDraft.trim() } }, 'Saved why-statement.')}
              >
                Save
              </button>
            </div>

            <div className="flex flex-wrap gap-3">
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300 flex-1 min-w-[140px]">
                Redirect button
                <select
                  value={popup.redirectTarget}
                  onChange={(e) => commit({ blockScreenPolicy: { ...popup, redirectTarget: e.target.value as BlockRedirectTarget } }, 'Updated redirect target.')}
                  className={inputCls}
                >
                  <option value="focus">Open Focus mode</option>
                  <option value="notes">Open Notes</option>
                  <option value="goals">Open Goals</option>
                  <option value="none">No redirect button</option>
                </select>
              </label>
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300 w-36">
                Breathing wait (sec)
                <input
                  type="number"
                  min={0}
                  max={60}
                  value={popup.breathingSeconds}
                  onChange={(e) => commit({ blockScreenPolicy: { ...popup, breathingSeconds: Math.max(0, Math.min(60, Number(e.target.value) || 0)) } }, 'Updated breathing countdown.')}
                  className={inputCls}
                />
              </label>
            </div>

            <div className="flex flex-wrap gap-4 text-xs text-slate-800 dark:text-slate-200">
              <label className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={popup.showReasonAndReset}
                  onChange={(e) => commit({ blockScreenPolicy: { ...popup, showReasonAndReset: e.target.checked } }, 'Updated metadata display.')}
                  className="h-4 w-4 accent-sky-600"
                />
                Show reason and reset time
              </label>
              <label className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={popup.showDailyBlockCount}
                  onChange={(e) => commit({ blockScreenPolicy: { ...popup, showDailyBlockCount: e.target.checked } }, 'Updated count display.')}
                  className="h-4 w-4 accent-sky-600"
                />
                Show daily block count
              </label>
            </div>
          </div>

          <div className="rounded-lg border border-slate-300 dark:border-slate-700 bg-slate-50 dark:bg-slate-900/70 p-5 flex flex-col items-center justify-center text-center space-y-3">
            <p className="text-xs font-medium text-slate-600 dark:text-slate-400">Live preview ({popup.mode.replace('_', ' ')})</p>
            <div className={`w-full max-w-sm rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950 p-5 space-y-3 ${popup.mode === 'popup_card' ? 'shadow-md' : ''}`}>
              <h4 className="text-base font-bold text-slate-900 dark:text-slate-100">Access paused</h4>
              <p className="text-sm text-slate-700 dark:text-slate-200">{customMsgDraft.trim() || 'Stay aligned with what matters most right now.'}</p>
              {popup.showWhyStatement && whyDraft.trim() && (
                <p className="rounded-md bg-slate-100 dark:bg-slate-900 px-3 py-2 text-xs text-slate-700 dark:text-slate-300">
                  Why: {whyDraft.trim()}
                </p>
              )}
              {(popup.showReasonAndReset || popup.showDailyBlockCount) && (
                <div className="rounded-md border border-slate-200 dark:border-slate-800 px-3 py-2 text-xs text-slate-600 dark:text-slate-400 space-y-1">
                  {popup.showReasonAndReset && <p>Outside allowed app schedule window</p>}
                  {popup.showReasonAndReset && <p>Resets at 9:00 AM</p>}
                  {popup.showDailyBlockCount && <p>Blocked today: {blockedAttemptsToday}</p>}
                </div>
              )}
              {popup.breathingSeconds > 0 && (
                <p className="text-xs font-medium text-sky-700 dark:text-sky-400">
                  Take a breath ({popup.breathingSeconds}s remaining)
                </p>
              )}
              {popup.redirectTarget !== 'none' && (
                <div className="rounded-md bg-sky-700 px-3 py-2 text-xs font-medium text-white">
                  {popup.redirectTarget === 'focus' ? 'Start Focus session' : popup.redirectTarget === 'notes' ? 'Open Notes' : 'Open Goals'}
                </div>
              )}
              <div className="rounded-md border border-slate-300 dark:border-slate-700 px-3 py-2 text-xs text-slate-800 dark:text-slate-200">
                Return home
              </div>
            </div>
          </div>
        </div>
      )}

      {tab === 'focus' && (
        <div className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <label className="flex items-center gap-2 text-sm text-slate-900 dark:text-slate-100">
              <input
                type="checkbox"
                checked={focus.enabled}
                onChange={(e) => commit({ focusProfilesPolicy: { ...focus, enabled: e.target.checked } }, e.target.checked ? 'Focus profiles enabled.' : 'Focus profiles disabled.')}
                className="h-4 w-4 accent-sky-600"
              />
              Enable Focus mode profiles
            </label>
            <div className="flex flex-wrap gap-2">
              {focus.pauseNextSessionUntilMs > Date.now() && (
                <button
                  type="button"
                  className={btnOutlineCls}
                  onClick={() =>
                    commit(
                      { focusProfilesPolicy: { ...focus, pauseNextSessionUntilMs: 0 } },
                      'Resumed scheduled Focus sessions.'
                    )
                  }
                >
                  Resume schedule
                </button>
              )}
              <button
                type="button"
                className={btnOutlineCls}
                onClick={() =>
                  commit(
                    {
                      focusProfilesPolicy: {
                        ...focus,
                        pauseNextSessionUntilMs: Date.now() + 60 * 60_000,
                      },
                    },
                    'Paused scheduled Focus sessions for 60 minutes.'
                  )
                }
              >
                Pause next session (1 hour)
              </button>
            </div>
          </div>

          {focus.activeQuickProfileId && focus.activeQuickUntilMs > Date.now() && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-emerald-300 dark:border-emerald-800 bg-emerald-50 dark:bg-emerald-950/40 px-3 py-2 text-xs text-emerald-900 dark:text-emerald-200">
              <span>
                Quick Focus active: {focus.profiles.find((p) => p.id === focus.activeQuickProfileId)?.name ?? 'Profile'} until {new Date(focus.activeQuickUntilMs).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
              </span>
              <button
                type="button"
                className={btnOutlineCls}
                onClick={() =>
                  commit(
                    { focusProfilesPolicy: { ...focus, activeQuickProfileId: '', activeQuickUntilMs: 0 } },
                    'Stopped quick Focus session.'
                  )
                }
              >
                Stop session
              </button>
            </div>
          )}

          {focus.pauseNextSessionUntilMs > Date.now() && (
            <div className="rounded-md border border-amber-300 dark:border-amber-800 bg-amber-50 dark:bg-amber-950/40 px-3 py-2 text-xs text-amber-900 dark:text-amber-200">
              Scheduled Focus sessions paused until {new Date(focus.pauseNextSessionUntilMs).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}.
            </div>
          )}

          <div className="flex flex-wrap gap-2">
            <input
              type="text"
              placeholder="New profile name (e.g. Deep Work)"
              maxLength={40}
              value={newFocusName}
              onChange={(e) => setNewFocusName(e.target.value)}
              className={`${inputCls} flex-1 min-w-[200px]`}
            />
            <button
              type="button"
              className={btnPrimaryCls}
              onClick={() => {
                const name = newFocusName.trim();
                if (!name) {
                  setNotice({ kind: 'err', text: 'Enter a profile name first.' });
                  return;
                }
                const id = `focus_${Date.now()}`;
                const created: FocusProfile = {
                  id,
                  name,
                  allowedPackages: [],
                  strictLock: true,
                  requireReleaseFriction: true,
                  pomodoroWorkMinutes: 25,
                  pomodoroBreakMinutes: 5,
                  windows: [],
                  wifiSsids: [],
                  geofence: { enabled: false, label: 'Zone', latitude: 0, longitude: 0, radiusMeters: 200 },
                  chargingOnly: false,
                  bedtimeOnly: false,
                };
                commit(
                  { focusProfilesPolicy: { ...focus, enabled: true, profiles: [...focus.profiles, created].slice(0, 12) } },
                  `Created Focus profile ${name}.`
                );
                setSelectedFocusId(id);
                setNewFocusName('');
              }}
            >
              Add profile
            </button>
          </div>

          {focus.profiles.length > 0 && (
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
              <div className="space-y-2">
                {focus.profiles.map((p) => {
                  const selected = selectedProfile?.id === p.id;
                  const isActiveNow = activeFocusNow?.id === p.id;
                  return (
                    <button
                      key={p.id}
                      type="button"
                      onClick={() => setSelectedFocusId(p.id)}
                      className={`w-full text-left rounded-md border p-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                        selected
                          ? 'border-sky-600 bg-sky-50 dark:bg-sky-950/40'
                          : 'border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-900'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-sm font-medium text-slate-900 dark:text-slate-100">{p.name}</span>
                        {isActiveNow && <span className="text-[11px] font-medium text-emerald-700 dark:text-emerald-300">Active</span>}
                      </div>
                      <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                        {p.allowedPackages.length} allowed apps, Pomodoro {p.pomodoroWorkMinutes}/{p.pomodoroBreakMinutes}m
                      </p>
                    </button>
                  );
                })}
              </div>

              {selectedProfile && (
                <div className="lg:col-span-2 rounded-md border border-slate-200 dark:border-slate-800 p-4 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h4 className="text-sm font-bold text-slate-900 dark:text-slate-100">{selectedProfile.name}</h4>
                    <div className="flex flex-wrap gap-1.5">
                      {focus.quickPresetsMinutes.map((mins) => (
                        <button
                          key={mins}
                          type="button"
                          className={btnOutlineCls}
                          onClick={() =>
                            commit(
                              {
                                focusProfilesPolicy: {
                                  ...focus,
                                  enabled: true,
                                  activeQuickProfileId: selectedProfile.id,
                                  activeQuickUntilMs: Date.now() + mins * 60_000,
                                },
                              },
                              `Started ${selectedProfile.name} for ${mins} minutes.`
                            )
                          }
                        >
                          Start {mins}m
                        </button>
                      ))}
                      <button
                        type="button"
                        className={btnOutlineCls}
                        onClick={() => {
                          const next = focus.profiles.filter((p) => p.id !== selectedProfile.id);
                          const isQuick = focus.activeQuickProfileId === selectedProfile.id;
                          commit(
                            {
                              focusProfilesPolicy: {
                                ...focus,
                                profiles: next,
                                activeQuickProfileId: isQuick ? '' : focus.activeQuickProfileId,
                                activeQuickUntilMs: isQuick ? 0 : focus.activeQuickUntilMs,
                              },
                            },
                            'Deleted Focus profile.'
                          );
                        }}
                      >
                        Delete
                      </button>
                    </div>
                  </div>

                  <div className="flex flex-wrap gap-4 text-xs text-slate-800 dark:text-slate-200">
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={selectedProfile.strictLock}
                        onChange={(e) => updateProfile(selectedProfile.id, (p) => ({ ...p, strictLock: e.target.checked }), 'Updated strict lock.')}
                        className="h-4 w-4 accent-sky-600"
                      />
                      Strict lock until end
                    </label>
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={selectedProfile.chargingOnly}
                        onChange={(e) => updateProfile(selectedProfile.id, (p) => ({ ...p, chargingOnly: e.target.checked }), 'Updated charging trigger.')}
                        className="h-4 w-4 accent-sky-600"
                      />
                      Trigger while charging
                    </label>
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={selectedProfile.bedtimeOnly}
                        onChange={(e) => updateProfile(selectedProfile.id, (p) => ({ ...p, bedtimeOnly: e.target.checked }), 'Updated bedtime trigger.')}
                        className="h-4 w-4 accent-sky-600"
                      />
                      Trigger during bedtime (22:00 to 06:00)
                    </label>
                  </div>

                  <div className="flex flex-wrap gap-3">
                    <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                      Pomodoro focus (min)
                      <input
                        type="number"
                        min={0}
                        max={180}
                        value={selectedProfile.pomodoroWorkMinutes}
                        onChange={(e) => updateProfile(selectedProfile.id, (p) => ({ ...p, pomodoroWorkMinutes: Math.max(0, Math.min(180, Number(e.target.value) || 0)) }), 'Updated Pomodoro duration.')}
                        className={`${inputCls} w-24`}
                      />
                    </label>
                    <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                      Pomodoro break (min)
                      <input
                        type="number"
                        min={0}
                        max={60}
                        value={selectedProfile.pomodoroBreakMinutes}
                        onChange={(e) => updateProfile(selectedProfile.id, (p) => ({ ...p, pomodoroBreakMinutes: Math.max(0, Math.min(60, Number(e.target.value) || 0)) }), 'Updated break duration.')}
                        className={`${inputCls} w-24`}
                      />
                    </label>
                  </div>

                  <div className="space-y-2 border-t border-slate-200 dark:border-slate-800 pt-2">
                    <p className="text-xs font-medium text-slate-800 dark:text-slate-200">Recurring schedule windows</p>
                    <div className="flex flex-wrap items-end gap-2">
                      <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                        Start
                        <input type="time" value={focusWinStart} onChange={(e) => setFocusWinStart(e.target.value)} className={inputCls} />
                      </label>
                      <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                        End
                        <input type="time" value={focusWinEnd} onChange={(e) => setFocusWinEnd(e.target.value)} className={inputCls} />
                      </label>
                      <button
                        type="button"
                        className={btnOutlineCls}
                        onClick={() => {
                          const s = timeInputToMinute(focusWinStart);
                          const e = timeInputToMinute(focusWinEnd);
                          if (s === e || focusWinDays === 0) {
                            setNotice({ kind: 'err', text: 'Select at least one day and different start and end times.' });
                            return;
                          }
                          updateProfile(
                            selectedProfile.id,
                            (p) => ({ ...p, windows: [...p.windows, { dayMask: focusWinDays, startMinute: s, endMinute: e }].slice(0, 14) }),
                            'Added recurring Focus window.'
                          );
                        }}
                      >
                        Add window
                      </button>
                    </div>
                    <div className="flex flex-wrap gap-1.5">
                      {DAY_LABELS.map((d) => {
                        const on = (focusWinDays & d.bit) !== 0;
                        return (
                          <button
                            key={d.bit}
                            type="button"
                            onClick={() => setFocusWinDays((mask) => (mask & d.bit ? mask & ~d.bit : mask | d.bit))}
                            className={`rounded px-2 py-1 text-xs border focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                              on
                                ? 'bg-sky-700 text-white border-sky-700'
                                : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                            }`}
                          >
                            {d.short}
                          </button>
                        );
                      })}
                    </div>
                    {selectedProfile.windows.length > 0 && (
                      <ul className="space-y-1 text-xs text-slate-700 dark:text-slate-300">
                        {selectedProfile.windows.map((w, idx) => (
                          <li key={idx} className="flex items-center justify-between gap-2">
                            <span>{formatDayMask(w.dayMask)}: {formatMinuteOfDay(w.startMinute)} to {formatMinuteOfDay(w.endMinute)}</span>
                            <button
                              type="button"
                              className="text-sky-700 dark:text-sky-400 hover:underline"
                              onClick={() =>
                                updateProfile(
                                  selectedProfile.id,
                                  (p) => ({ ...p, windows: p.windows.filter((_, i) => i !== idx) }),
                                  'Removed Focus window.'
                                )
                              }
                            >
                              Remove
                            </button>
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>

                  <div>
                    <p className="text-xs font-medium text-slate-800 dark:text-slate-200 mb-1">Allowed apps during {selectedProfile.name}</p>
                    <div className="flex flex-wrap gap-1.5 max-h-28 overflow-y-auto">
                      {apps.map((a) => {
                        const checked = selectedProfile.allowedPackages.includes(a.packageName);
                        return (
                          <button
                            key={a.packageName}
                            type="button"
                            onClick={() =>
                              updateProfile(
                                selectedProfile.id,
                                (p) => ({
                                  ...p,
                                  allowedPackages: checked
                                    ? p.allowedPackages.filter((pkg) => pkg !== a.packageName)
                                    : [...p.allowedPackages, a.packageName],
                                }),
                                'Updated Focus allowed apps.'
                              )
                            }
                            className={`rounded border px-2 py-1 text-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-sky-500 ${
                              checked
                                ? 'bg-sky-700 text-white border-sky-700'
                                : 'border-slate-300 dark:border-slate-700 text-slate-700 dark:text-slate-300'
                            }`}
                          >
                            {a.label}
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    <p className="text-xs font-medium text-slate-800 dark:text-slate-200">Wi-Fi network triggers</p>
                    <div className="flex gap-2">
                      <input
                        type="text"
                        placeholder="Wi-Fi SSID (e.g. LibraryGuest)"
                        value={wifiDraft}
                        onChange={(e) => setWifiDraft(e.target.value)}
                        className={`${inputCls} flex-1`}
                      />
                      <button
                        type="button"
                        className={btnOutlineCls}
                        onClick={() => {
                          const s = wifiDraft.trim();
                          if (!s) return;
                          updateProfile(selectedProfile.id, (p) => ({ ...p, wifiSsids: Array.from(new Set([...p.wifiSsids, s])) }), 'Added Wi-Fi trigger.');
                          setWifiDraft('');
                        }}
                      >
                        Add SSID
                      </button>
                    </div>
                    <div className="flex flex-wrap gap-1.5">
                      {selectedProfile.wifiSsids.map((s) => (
                        <button
                          key={s}
                          type="button"
                          aria-label={`Remove Wi-Fi network ${s}`}
                          className={btnOutlineCls}
                          onClick={() => updateProfile(selectedProfile.id, (p) => ({ ...p, wifiSsids: p.wifiSsids.filter((x) => x !== s) }), 'Removed Wi-Fi trigger.')}
                        >
                          {s} ×
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="space-y-2 border-t border-slate-200 dark:border-slate-800 pt-2">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                        <input
                          type="checkbox"
                          checked={selectedProfile.geofence.enabled}
                          onChange={(e) =>
                            updateProfile(
                              selectedProfile.id,
                              (p) => ({ ...p, geofence: { ...p.geofence, enabled: e.target.checked } }),
                              'Updated GPS geofence trigger.'
                            )
                          }
                          className="h-4 w-4 accent-sky-600"
                        />
                        GPS geofence trigger
                      </label>
                      <button
                        type="button"
                        className={btnOutlineCls}
                        onClick={() => {
                          if (!navigator.geolocation) {
                            setNotice({ kind: 'err', text: 'Browser geolocation is unavailable.' });
                            return;
                          }
                          navigator.geolocation.getCurrentPosition(
                            (pos) => {
                              updateProfile(
                                selectedProfile.id,
                                (p) => ({
                                  ...p,
                                  geofence: {
                                    ...p.geofence,
                                    enabled: true,
                                    latitude: Number(pos.coords.latitude.toFixed(5)),
                                    longitude: Number(pos.coords.longitude.toFixed(5)),
                                  },
                                }),
                                'Set geofence coordinates from current location.'
                              );
                            },
                            () => setNotice({ kind: 'err', text: 'Location permission denied. Enter latitude and longitude manually.' })
                          );
                        }}
                      >
                        Use current location
                      </button>
                    </div>
                    <div className="flex flex-wrap items-end gap-2">
                      <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                        Latitude
                        <input
                          type="number"
                          step="0.0001"
                          value={geoLatDraft}
                          onChange={(e) => setGeoLatDraft(e.target.value)}
                          className={`${inputCls} w-28`}
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                        Longitude
                        <input
                          type="number"
                          step="0.0001"
                          value={geoLonDraft}
                          onChange={(e) => setGeoLonDraft(e.target.value)}
                          className={`${inputCls} w-28`}
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                        Radius (m)
                        <input
                          type="number"
                          min={50}
                          max={5000}
                          value={geoRadiusDraft}
                          onChange={(e) => setGeoRadiusDraft(e.target.value)}
                          className={`${inputCls} w-28`}
                        />
                      </label>
                      <button
                        type="button"
                        className={btnOutlineCls}
                        onClick={() => {
                          const lat = Number(geoLatDraft);
                          const lon = Number(geoLonDraft);
                          const rad = Math.max(50, Math.min(5000, Number(geoRadiusDraft) || 200));
                          if (!Number.isFinite(lat) || lat < -90 || lat > 90 || !Number.isFinite(lon) || lon < -180 || lon > 180) {
                            setNotice({ kind: 'err', text: 'Enter valid latitude (-90 to 90) and longitude (-180 to 180).' });
                            return;
                          }
                          updateProfile(
                            selectedProfile.id,
                            (p) => ({ ...p, geofence: { ...p.geofence, latitude: lat, longitude: lon, radiusMeters: rad } }),
                            'Saved geofence coordinates.'
                          );
                        }}
                      >
                        Save zone
                      </button>
                    </div>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {tab === 'shield' && (
        <div className="space-y-5">
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="space-y-2 rounded-md border border-slate-200 dark:border-slate-800 p-3">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Browser and search shields</p>
              {[
                ['safeSearchEnabled', 'Force SafeSearch on Google and Bing'],
                ['youtubeRestrictedMode', 'Force YouTube Restricted Mode'],
                ['blockPrivateTabs', 'Block Incognito and Private tabs'],
                ['scanBrowserTitleAndUrl', 'Scan browser titles and URLs for explicit rules'],
              ].map(([key, label]) => (
                <label key={key} className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                  <input
                    type="checkbox"
                    checked={Boolean(shield[key as keyof ShieldSuitePolicy])}
                    onChange={(e) => commit({ shieldSuitePolicy: { ...shield, [key]: e.target.checked } }, 'Updated browser shield setting.')}
                    className="h-4 w-4 accent-sky-600"
                  />
                  {label}
                </label>
              ))}
              <p className="text-[11px] text-slate-600 dark:text-slate-400 pt-1">
                SafeSearch and YouTube Restricted Mode route through CleanBrowsing Family DNS when the local DNS shield is active.
              </p>
            </div>

            <div className="space-y-2 rounded-md border border-slate-200 dark:border-slate-800 p-3">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Website category packs</p>
              {(
                [
                  ['adult', 'Adult and pornography'],
                  ['gambling', 'Gambling and betting'],
                  ['socialVideo', 'Social media and video streaming'],
                  ['gamingShoppingNewsDating', 'Gaming, shopping, news, and dating'],
                ] as Array<[keyof ShieldSuitePolicy['categoryPacks'], string]>
              ).map(([key, label]) => (
                <label key={key} className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                  <input
                    type="checkbox"
                    checked={shield.categoryPacks[key]}
                    onChange={(e) =>
                      commit(
                        { shieldSuitePolicy: { ...shield, categoryPacks: { ...shield.categoryPacks, [key]: e.target.checked } } },
                        'Updated category pack.'
                      )
                    }
                    className="h-4 w-4 accent-sky-600"
                  />
                  {label}
                </label>
              ))}
            </div>
          </div>

          <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-3">
            <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Wildcard URL rules and allowlist overrides</p>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              <div className="space-y-2">
                <div className="flex gap-2">
                  <input
                    type="text"
                    placeholder="Block pattern (e.g. *.reddit.com/r/all)"
                    value={blockedUrlDraft}
                    onChange={(e) => setBlockedUrlDraft(e.target.value)}
                    className={`${inputCls} flex-1`}
                  />
                  <button
                    type="button"
                    className={btnPrimaryCls}
                    onClick={() => {
                      const val = blockedUrlDraft.trim();
                      if (!val) return;
                      commit({ shieldSuitePolicy: { ...shield, customBlockedUrls: Array.from(new Set([...shield.customBlockedUrls, val])).slice(0, 100) } }, 'Added blocked URL pattern.');
                      setBlockedUrlDraft('');
                    }}
                  >
                    Block
                  </button>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {shield.customBlockedUrls.map((u) => (
                    <button key={u} type="button" aria-label={`Remove blocked URL ${u}`} className={btnOutlineCls} onClick={() => commit({ shieldSuitePolicy: { ...shield, customBlockedUrls: shield.customBlockedUrls.filter((x) => x !== u) } }, 'Removed blocked URL pattern.')}>
                      {u} ×
                    </button>
                  ))}
                </div>
              </div>
              <div className="space-y-2">
                <div className="flex gap-2">
                  <input
                    type="text"
                    placeholder="Allow override (e.g. youtube.com/watch*)"
                    value={allowedUrlDraft}
                    onChange={(e) => setAllowedUrlDraft(e.target.value)}
                    className={`${inputCls} flex-1`}
                  />
                  <button
                    type="button"
                    className={btnOutlineCls}
                    onClick={() => {
                      const val = allowedUrlDraft.trim();
                      if (!val) return;
                      commit({ shieldSuitePolicy: { ...shield, customAllowedUrls: Array.from(new Set([...shield.customAllowedUrls, val])).slice(0, 100) } }, 'Added allowlist override.');
                      setAllowedUrlDraft('');
                    }}
                  >
                    Allow
                  </button>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {shield.customAllowedUrls.map((u) => (
                    <button key={u} type="button" aria-label={`Remove allowlist override ${u}`} className={btnOutlineCls} onClick={() => commit({ shieldSuitePolicy: { ...shield, customAllowedUrls: shield.customAllowedUrls.filter((x) => x !== u) } }, 'Removed allowlist override.')}>
                      {u} ×
                    </button>
                  ))}
                </div>
              </div>
            </div>
            <p className="text-[11px] text-slate-600 dark:text-slate-400">
              Path-level rules (for example <span className="font-mono">reddit.com/r/all</span>) are checked in the browser address bar; DNS filtering blocks whole domains.
            </p>
            <div className="flex flex-wrap items-center gap-2 border-t border-slate-200 dark:border-slate-800 pt-2">
              <input
                type="text"
                placeholder="Test any URL against current rules"
                value={testUrl}
                onChange={(e) => setTestUrl(e.target.value)}
                className={`${inputCls} flex-1 min-w-[220px]`}
              />
              <span className="text-xs font-medium text-slate-800 dark:text-slate-200">
                Result: {urlTestResult.reason.replace(/_/g, ' ')}{urlTestResult.matchedPattern ? ` (${urlTestResult.matchedPattern})` : ''}
              </span>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-2">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Daily open-count caps</p>
              <div className="flex flex-wrap gap-2">
                <select value={capPkg} onChange={(e) => setCapPkg(e.target.value)} className={`${inputCls} flex-1 min-w-[140px]`}>
                  {apps.map((a) => (
                    <option key={a.packageName} value={a.packageName}>{a.label}</option>
                  ))}
                </select>
                <input type="number" min={1} max={200} value={capLimit} onChange={(e) => setCapLimit(Math.max(1, Math.min(200, Number(e.target.value) || 1)))} className={`${inputCls} w-20`} />
                <button
                  type="button"
                  className={btnPrimaryCls}
                  onClick={() => {
                    if (!capPkg) return;
                    commit({ shieldSuitePolicy: { ...shield, dailyOpenCaps: { ...shield.dailyOpenCaps, [capPkg]: capLimit } } }, 'Saved daily open-count cap.');
                  }}
                >
                  Save cap
                </button>
              </div>
              <div className="space-y-1">
                {Object.entries(shield.dailyOpenCaps).map(([pkg, max]) => (
                  <div key={pkg} className="flex items-center justify-between text-xs text-slate-700 dark:text-slate-300">
                    <span>{appLabelFor(pkg)}: max {max} opens/day</span>
                    <button
                      type="button"
                      className="text-sky-700 dark:text-sky-400 hover:underline"
                      onClick={() => {
                        const next = { ...shield.dailyOpenCaps };
                        delete next[pkg];
                        commit({ shieldSuitePolicy: { ...shield, dailyOpenCaps: next } }, 'Removed open-count cap.');
                      }}
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            </div>

            <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-2">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Mindful launch interventions</p>
              <div className="flex flex-wrap gap-2">
                <select value={ivPkg} onChange={(e) => setIvPkg(e.target.value)} className={`${inputCls} flex-1 min-w-[120px]`}>
                  {apps.map((a) => (
                    <option key={a.packageName} value={a.packageName}>{a.label}</option>
                  ))}
                </select>
                <select value={ivStyle} onChange={(e) => setIvStyle(e.target.value as InterventionStyle)} className={inputCls}>
                  <option value="timed">Timed wait</option>
                  <option value="breathing">Breathing pause</option>
                  <option value="reason">Type a reason</option>
                  <option value="math">Math challenge</option>
                  <option value="phrase">Exact phrase</option>
                </select>
                <label className="flex flex-col gap-1 text-[11px] text-slate-600 dark:text-slate-400">
                  Wait (s)
                  <input type="number" min={3} max={60} value={ivSeconds} onChange={(e) => setIvSeconds(Math.max(3, Math.min(60, Number(e.target.value) || 10)))} className={`${inputCls} w-16`} />
                </label>
                <label className="flex flex-col gap-1 text-[11px] text-slate-600 dark:text-slate-400">
                  Min chars
                  <input type="number" min={4} max={80} value={ivMinChars} onChange={(e) => setIvMinChars(Math.max(4, Math.min(80, Number(e.target.value) || 10)))} className={`${inputCls} w-16`} />
                </label>
                <button
                  type="button"
                  className={`${btnPrimaryCls} self-end`}
                  onClick={() => {
                    if (!ivPkg) return;
                    commit(
                      {
                        shieldSuitePolicy: {
                          ...shield,
                          mindfulInterventions: {
                            ...shield.mindfulInterventions,
                            [ivPkg]: { style: ivStyle, seconds: ivSeconds, minReasonChars: ivMinChars },
                          },
                        },
                      },
                      'Saved mindful intervention.'
                    );
                  }}
                >
                  Save
                </button>
              </div>
              <div className="space-y-1">
                {Object.entries(shield.mindfulInterventions).map(([pkg, iv]) => (
                  <div key={pkg} className="flex items-center justify-between text-xs text-slate-700 dark:text-slate-300">
                    <span>{appLabelFor(pkg)}: {iv.style}</span>
                    <button
                      type="button"
                      className="text-sky-700 dark:text-sky-400 hover:underline"
                      onClick={() => {
                        const next = { ...shield.mindfulInterventions };
                        delete next[pkg];
                        commit({ shieldSuitePolicy: { ...shield, mindfulInterventions: next } }, 'Removed intervention.');
                      }}
                    >
                      Remove
                    </button>
                  </div>
                ))}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-2">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Notification controls</p>
              {(
                [
                  ['muteBlockedDuringFocus', 'Mute notifications from blocked apps during Focus'],
                  ['digestEnabled', 'Collect muted notification counts in a scheduled digest'],
                  ['hideHomeBadges', 'Hide notification badges and previews on Home'],
                ] as Array<[keyof ShieldSuitePolicy['notifications'], string]>
              ).map(([key, label]) => (
                <label key={key} className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                  <input
                    type="checkbox"
                    checked={shield.notifications[key]}
                    onChange={(e) => commit({ shieldSuitePolicy: { ...shield, notifications: { ...shield.notifications, [key]: e.target.checked } } }, 'Updated notification control.')}
                    className="h-4 w-4 accent-sky-600"
                  />
                  {label}
                </label>
              ))}
            </div>

            <div className="rounded-md border border-slate-200 dark:border-slate-800 p-3 space-y-2">
              <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Strict anti-bypass guards</p>
              {(
                [
                  ['blockSplitAndFloating', 'Block split-screen and floating window bypasses'],
                  ['lockGuardSettingsPages', 'Lock Settings pages that disable guard permissions'],
                  ['quarantineNewInstalls', 'Freeze newly installed apps until approved'],
                  ['blockSideloadAndDevDuringFocus', 'Block APK sideloading and developer options during Focus'],
                ] as Array<[keyof ShieldSuitePolicy['strictGuards'], string]>
              ).map(([key, label]) => (
                <label key={key} className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
                  <input
                    type="checkbox"
                    checked={shield.strictGuards[key]}
                    onChange={(e) => commit({ shieldSuitePolicy: { ...shield, strictGuards: { ...shield.strictGuards, [key]: e.target.checked } } }, 'Updated strict guard.')}
                    className="h-4 w-4 accent-sky-600"
                  />
                  {label}
                </label>
              ))}
            </div>
          </div>
        </div>
      )}

      {tab === 'partner' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="rounded-md border border-slate-200 dark:border-slate-800 p-4 space-y-3">
            <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Accountability partner</p>
            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={shield.partner.enabled}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, partner: { ...shield.partner, enabled: e.target.checked } } }, 'Updated partner oversight.')}
                className="h-4 w-4 accent-sky-600"
              />
              Enable partner alert log and summary reports
            </label>
            <div className="flex flex-wrap gap-2">
              <input
                type="email"
                aria-label="Accountability partner email"
                placeholder="partner@example.com"
                value={partnerEmailDraft}
                onChange={(e) => setPartnerEmailDraft(e.target.value)}
                className={`${inputCls} flex-1 min-w-[180px]`}
              />
              <button
                type="button"
                className={btnOutlineCls}
                onClick={() => commit({ shieldSuitePolicy: { ...shield, partner: { ...shield.partner, partnerEmail: partnerEmailDraft.trim() } } }, 'Saved partner email.')}
              >
                Save email
              </button>
              <select
                aria-label="Report summary cadence"
                value={shield.partner.summaryCadence}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, partner: { ...shield.partner, summaryCadence: e.target.value as 'off' | 'daily' | 'weekly' } } }, 'Updated summary cadence.')}
                className={inputCls}
              >
                <option value="off">Manual only</option>
                <option value="daily">Daily summary</option>
                <option value="weekly">Weekly summary</option>
              </select>
            </div>
            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={shield.partner.instantTamperAlerts}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, partner: { ...shield.partner, instantTamperAlerts: e.target.checked } } }, 'Updated tamper alert preference.')}
                className="h-4 w-4 accent-sky-600"
              />
              Log instant alert on tamper, uninstall, or force-stop attempt
            </label>
            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={shield.partner.requireCodeToWeaken}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, partner: { ...shield.partner, requireCodeToWeaken: e.target.checked } } }, 'Updated partner code requirement.')}
                className="h-4 w-4 accent-sky-600"
              />
              Require partner approval code to weaken strict schedules
            </label>
            <pre className="rounded-md bg-slate-100 dark:bg-slate-900 p-3 text-[11px] font-mono text-slate-800 dark:text-slate-200 whitespace-pre-wrap">{partnerReport}</pre>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                className={btnPrimaryCls}
                onClick={async () => {
                  try {
                    await navigator.clipboard.writeText(partnerReport);
                    setNotice({ kind: 'ok', text: 'Copied accountability report.' });
                  } catch {
                    setNotice({ kind: 'err', text: 'Clipboard access blocked. Select and copy the report manually.' });
                  }
                }}
              >
                Copy report
              </button>
              {shield.partner.partnerEmail && (
                <a
                  href={`mailto:${encodeURIComponent(shield.partner.partnerEmail)}?subject=${encodeURIComponent('Ironclax OS Accountability Report')}&body=${encodeURIComponent(partnerReport)}`}
                  rel="noopener noreferrer"
                  className={btnOutlineCls}
                >
                  Open email draft
                </a>
              )}
            </div>
          </div>

          <div className="rounded-md border border-slate-200 dark:border-slate-800 p-4 space-y-3">
            <p className="text-xs font-bold text-slate-900 dark:text-slate-100">Controlled breaks and earned time</p>
            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={shield.controlledBreaks.peekPassEnabled}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, peekPassEnabled: e.target.checked } } }, 'Updated emergency peek pass.')}
                className="h-4 w-4 accent-sky-600"
              />
              Allow limited emergency peek pass
            </label>
            <div className="flex flex-wrap gap-3">
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                Pass length (min)
                <input
                  type="number"
                  min={1}
                  max={30}
                  value={shield.controlledBreaks.peekPassMinutes}
                  onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, peekPassMinutes: Math.max(1, Math.min(30, Number(e.target.value) || 5)) } } }, 'Updated peek pass length.')}
                  className={`${inputCls} w-24`}
                />
              </label>
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                Passes per day
                <input
                  type="number"
                  min={0}
                  max={5}
                  value={shield.controlledBreaks.peekPassPerDay}
                  onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, peekPassPerDay: Math.max(0, Math.min(5, Number(e.target.value) || 0)) } } }, 'Updated daily pass allowance.')}
                  className={`${inputCls} w-24`}
                />
              </label>
            </div>
            <label className="flex items-center gap-2 text-xs text-slate-800 dark:text-slate-200">
              <input
                type="checkbox"
                checked={shield.controlledBreaks.earnTimeEnabled}
                onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, earnTimeEnabled: e.target.checked } } }, 'Updated earned time.')}
                className="h-4 w-4 accent-sky-600"
              />
              Unlock extra app time by completing Habits or Focus sessions
            </label>
            <div className="flex flex-wrap gap-3">
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                Minutes per habit
                <input
                  type="number"
                  min={1}
                  max={60}
                  value={shield.controlledBreaks.earnMinutesPerHabit}
                  onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, earnMinutesPerHabit: Math.max(1, Math.min(60, Number(e.target.value) || 5)) } } }, 'Updated habit reward.')}
                  className={`${inputCls} w-24`}
                />
              </label>
              <label className="flex flex-col gap-1 text-xs text-slate-700 dark:text-slate-300">
                Minutes per 15m Focus
                <input
                  type="number"
                  min={1}
                  max={60}
                  value={shield.controlledBreaks.earnMinutesPerFocus15m}
                  onChange={(e) => commit({ shieldSuitePolicy: { ...shield, controlledBreaks: { ...shield.controlledBreaks, earnMinutesPerFocus15m: Math.max(1, Math.min(60, Number(e.target.value) || 10)) } } }, 'Updated Focus reward.')}
                  className={`${inputCls} w-24`}
                />
              </label>
            </div>
            <div className="rounded-md bg-slate-100 dark:bg-slate-900 p-3 space-y-2 text-xs text-slate-800 dark:text-slate-200">
              <p className="font-medium">Reward preview</p>
              <div className="flex flex-wrap items-center gap-2">
                <label className="flex items-center gap-1">
                  Habits
                  <input type="number" min={0} max={20} value={simHabits} onChange={(e) => setSimHabits(Math.max(0, Number(e.target.value) || 0))} className={`${inputCls} w-16`} />
                </label>
                <label className="flex items-center gap-1">
                  Focus min
                  <input type="number" min={0} max={360} value={simFocusMins} onChange={(e) => setSimFocusMins(Math.max(0, Number(e.target.value) || 0))} className={`${inputCls} w-20`} />
                </label>
                <span className="font-semibold text-sky-700 dark:text-sky-400">Earned: {simEarned} min</span>
              </div>
            </div>
          </div>
        </div>
      )}
    </section>
  );
};
