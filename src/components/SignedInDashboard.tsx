import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  AlertTriangle,
  BookOpen,
  Check,
  Cloud,
  HelpCircle,
  Home,
  Languages,
  LogOut,
  Menu,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  QrCode,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Sun,
  Terminal,
  Trash2,
  TrendingUp,
  X,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import type { CloudSyncStatus } from '../features/cloud-sync/model/useCloudSync';
import type { CloudDeviceDocument } from '../utils/cloudSyncEngine';
import type { AppTimerPolicy } from '../utils/appTimerEngine';
import type { GuardSuiteBundle } from '../utils/guardSuiteEngine';
import { APK_DISPLAY_VARS, APK_RELEASE_INFO } from '../utils/apkReleaseInfo';
import { LOCALE_OPTIONS } from '../i18n/messages';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { AdbProvisioningView } from './AdbProvisioningView';
import { DeviceQrModal } from './DeviceQrModal';
import { ErrorBoundary } from './ErrorBoundary';
import { LegalFooter } from './LegalFooter';
import { WorkspaceTutorialModal } from './WorkspaceTutorialModal';
import {
  hasSeenWorkspaceTutorial,
  markWorkspaceTutorialSeen,
  shouldAutoShowWorkspaceTutorial,
} from '../utils/workspaceTutorial';
import {
  EASE_SETTLE,
  MotionWorkspacePanel,
  RevealSection,
  SPRING_MODAL,
  ScrollProgressBar,
} from './MotionPrimitives';
import { PcRemoteWorkspace } from './PcRemoteWorkspace';
import { PolicyInspectorPanel } from './PolicyInspectorPanel';
import { DailyPromptContext, RichNotesEditor } from './RichNotesEditor';
import { SelfImprovementWorkspace } from './SelfImprovementWorkspace';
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
} from '../utils/kioskEngine';
import {
  GoalItem,
  HabitItem,
  NoteNotebook,
  RichNote,
  SelfImprovementState,
  TaskPriority,
  getDailyHabitProgress,
  getGoalProgressPercent,
  getTodayFocusSummary,
} from '../utils/selfImprovementEngine';

export type DashboardSection = 'growth' | 'notes' | 'status' | 'policy' | 'adb';

interface SignedInDashboardProps {
  activeSection: DashboardSection;
  onSelectSection: (section: DashboardSection) => void;
  onOpenOverview: () => void;
  isDark: boolean;
  onToggleTheme: () => void;
  localKioskState: KioskState;
  selfImprovement: SelfImprovementState;
  onLocalUpdateSettings: (
    updater: (current: KioskState) => KioskState,
    options?: { clearPinLockout?: boolean; newPlainPin?: string }
  ) => Promise<{ ok: boolean; error?: string }>;
  onResetLocalWorkspace: () => void;
  authUser?: User | null;
  isFirebaseConfigured?: boolean;
  cloudSyncStatus?: CloudSyncStatus;
  cloudDevices?: CloudDeviceDocument[];
  devicesLoading?: boolean;
  selectedDevice?: CloudDeviceDocument | null;
  onSelectDevice?: (deviceId: string) => void;
  lastSyncedAtMs?: number | null;
  syncError?: string | null;
  onOpenAuth?: () => void;
  onSignOut?: () => Promise<void>;
  onSyncNow?: () => Promise<void>;
  onWipeCloudData?: () => Promise<void>;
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
  onLogCleanDay: () => void;
  onResetCleanStreak: () => void;
  onRecordSlipAndReflect?: (trigger: string, reflection: string) => void;
  onLogUrgeVictory: () => void;
  onUpdateWhyIStarted: (text: string) => void;
  onRecordFocusSession: (minutes: number, label: string) => void;
  onAddHabit: (title: string, category: HabitItem['category']) => void;
  onToggleHabitDate: (habitId: string, dateIso: string) => void;
  onDeleteHabit: (habitId: string) => void;
  onAddTask: (title: string, priority: TaskPriority, category: string, dueTime: string, dueDate?: string) => void;
  onToggleTask: (taskId: string) => void;
  onDeleteTask: (taskId: string) => void;
  onAddGoal: (
    title: string,
    category: GoalItem['category'],
    targetDate: string,
    whyItMatters: string,
    milestones: string[]
  ) => void;
  onToggleGoalMilestone: (goalId: string, milestoneId: string) => void;
  onAddGoalMilestone: (goalId: string, title: string) => void;
  onDeleteGoal: (goalId: string) => void;
  onCreateNote: (notebook: NoteNotebook, title?: string, htmlContent?: string, tags?: string[]) => string;
  onUpdateNote: (
    noteId: string,
    patch: Partial<Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned' | 'tags'>>
  ) => void;
  onDeleteNote: (noteId: string) => void;
  onToggleHabitToday: (habitId: string) => void;
  onUpdateSelfImprovement?: (updater: (prev: SelfImprovementState) => SelfImprovementState) => void;
}

export const SignedInDashboard: React.FC<SignedInDashboardProps> = (props) => {
  const {
    activeSection,
    onSelectSection,
    onOpenOverview,
    isDark,
    onToggleTheme,
    localKioskState,
    selfImprovement,
    onLocalUpdateSettings,
    onResetLocalWorkspace,
    authUser = null,
    isFirebaseConfigured = false,
    cloudSyncStatus = 'offline_local',
    cloudDevices = [],
    devicesLoading = false,
    selectedDevice = null,
    onSelectDevice,
    syncError = null,
    onOpenAuth,
    onSignOut,
    onSyncNow,
    onWipeCloudData,
    onToggleHabitToday,
    onLogCleanDay,
    onLogUrgeVictory,
  } = props;

  const { t, locale, setLocale, tr } = useI18n();
  const [langMenuOpen, setLangMenuOpen] = useState(false);
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const langMenuRef = useRef<HTMLDivElement | null>(null);
  const mobileHeaderRef = useRef<HTMLElement | null>(null);
  const resetDialogRef = useRef<HTMLDivElement | null>(null);
  const [appIconError, setAppIconError] = useState(false);
  const [qrModalOpen, setQrModalOpen] = useState(false);
  const [resetModalOpen, setResetModalOpen] = useState(false);
  const [tutorialOpen, setTutorialOpen] = useState(false);
  const tutorialCheckedUidRef = useRef<string | null>(null);
  const [wipeCloudToo, setWipeCloudToo] = useState(false);
  const [selectedNoteId, setSelectedNoteId] = useState<string | null>(
    selfImprovement.notes[0]?.id ?? null
  );
  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem('ironclax_sidebar_collapsed') === '1';
    } catch {
      return false;
    }
  });

  useEffect(() => {
    try {
      window.localStorage.setItem('ironclax_sidebar_collapsed', sidebarCollapsed ? '1' : '0');
    } catch {
      // Ignore storage quota errors in private browsing.
    }
  }, [sidebarCollapsed]);

  useEffect(() => {
    if (!selectedNoteId && selfImprovement.notes.length > 0) {
      setSelectedNoteId(selfImprovement.notes[0].id);
    } else if (
      selectedNoteId &&
      !selfImprovement.notes.some((n) => n.id === selectedNoteId)
    ) {
      setSelectedNoteId(selfImprovement.notes[0]?.id ?? null);
    }
  }, [selectedNoteId, selfImprovement.notes]);

  const dailyPromptContext: DailyPromptContext = React.useMemo(() => {
    const dailyProgress = getDailyHabitProgress(selfImprovement.habits);
    const todayFocus = getTodayFocusSummary(selfImprovement);
    return {
      cleanStreakDays: selfImprovement.cleanStreakDays,
      longestCleanStreakDays: selfImprovement.longestCleanStreakDays,
      urgeVictories: selfImprovement.urgeVictories,
      todayHabitPercent: dailyProgress.percent,
      habitsCompletedToday: dailyProgress.completed,
      habitsTotal: dailyProgress.total,
      focusSessionsToday: todayFocus.sessions,
      focusMinutesToday: todayFocus.minutes,
      whyIStarted: selfImprovement.whyIStarted,
      goals: selfImprovement.goals.slice(0, 5).map((g) => ({
        title: g.title,
        category: g.category,
        progressPercent: getGoalProgressPercent(g),
        targetDate: g.targetDate,
      })),
    };
  }, [selfImprovement]);

  const closeResetModal = useCallback(() => {
    setResetModalOpen(false);
  }, []);

  useDialogFocusTrap(resetModalOpen, resetDialogRef, closeResetModal);

  useEffect(() => {
    const uid = authUser?.uid ?? null;
    if (!uid || tutorialCheckedUidRef.current === uid) return;
    tutorialCheckedUidRef.current = uid;
    const alreadySeen = hasSeenWorkspaceTutorial(
      typeof window !== 'undefined' ? window.localStorage : null,
      uid
    );
    if (shouldAutoShowWorkspaceTutorial({ isSignedIn: true, alreadySeen })) {
      setTutorialOpen(true);
    }
  }, [authUser?.uid]);

  const handleCompleteTutorial = useCallback(() => {
    markWorkspaceTutorialSeen(
      typeof window !== 'undefined' ? window.localStorage : null,
      authUser?.uid ?? null
    );
    setTutorialOpen(false);
  }, [authUser?.uid]);

  const handleDismissTutorial = useCallback(() => {
    setTutorialOpen(false);
  }, []);

  useEffect(() => {
    if (!langMenuOpen) return;
    const handlePointerDown = (event: PointerEvent) => {
      if (!langMenuRef.current?.contains(event.target as Node)) {
        setLangMenuOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setLangMenuOpen(false);
    };
    document.addEventListener('pointerdown', handlePointerDown);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('pointerdown', handlePointerDown);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [langMenuOpen]);

  useEffect(() => {
    if (!mobileNavOpen) return;
    const handlePointerDown = (event: PointerEvent) => {
      if (!mobileHeaderRef.current?.contains(event.target as Node)) {
        setMobileNavOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMobileNavOpen(false);
    };
    document.addEventListener('pointerdown', handlePointerDown);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('pointerdown', handlePointerDown);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [mobileNavOpen]);

  const navItems: {
    id: DashboardSection;
    label: string;
    shortLabel: string;
    Icon: typeof Smartphone;
  }[] = [
    { id: 'growth', label: tr('Growth'), shortLabel: tr('Growth'), Icon: TrendingUp },
    { id: 'notes', label: tr('Notes'), shortLabel: tr('Notes'), Icon: BookOpen },
    { id: 'status', label: tr('Device Status'), shortLabel: tr('Status'), Icon: Smartphone },
    { id: 'policy', label: tr('Policy Simulator'), shortLabel: tr('Policy'), Icon: ShieldCheck },
    { id: 'adb', label: tr('ADB Setup'), shortLabel: tr('ADB'), Icon: Terminal },
  ];

  const activeNav = navItems.find((n) => n.id === activeSection) ?? navItems[0];

  const handleSelectNav = (section: DashboardSection) => {
    onSelectSection(section);
    setMobileNavOpen(false);
  };

  const handleConfirmResetData = async () => {
    if (wipeCloudToo && authUser && onWipeCloudData) {
      await onWipeCloudData();
    }
    onResetLocalWorkspace();
    setWipeCloudToo(false);
    setResetModalOpen(false);
  };

  return (
    <div className="flex min-h-screen flex-col overflow-x-clip text-slate-900 antialiased dark:text-slate-100">
      <a
        href="#dashboard-main"
        className="sr-only focus:not-sr-only focus:fixed focus:start-4 focus:top-4 focus:z-50 focus:rounded-lg focus:bg-sky-600 focus:px-3.5 focus:py-2 focus:text-xs focus:font-semibold focus:text-white focus:shadow-lg"
      >
        {tr('Skip to main content')}
      </a>

      {/* Single Sticky Top Bar (<=15% mobile height) + Collapsible Mobile Menu Drawer */}
      <header
        ref={mobileHeaderRef}
        className="sticky top-0 z-30 border-b border-slate-200/80 bg-white/90 backdrop-blur-xl dark:border-white/10 dark:bg-[#070b11]/92"
      >
        <div className="flex h-16 w-full items-center justify-between gap-2 px-4 sm:gap-3 sm:px-6 lg:px-8">
          <div className="flex min-w-0 items-center gap-1.5 sm:gap-3">
            <button
              type="button"
              data-testid="mobile-menu-toggle"
              aria-expanded={mobileNavOpen}
              aria-controls="mobile-dashboard-drawer"
              aria-label={mobileNavOpen ? tr('Close navigation menu') : tr('Open navigation menu')}
              onClick={() => setMobileNavOpen((open) => !open)}
              className={`inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border transition-colors sm:h-10 sm:w-10 lg:hidden ${
                mobileNavOpen
                  ? 'border-sky-300 bg-sky-50 text-sky-700 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-300'
                  : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200 dark:hover:bg-white/[0.08]'
              }`}
            >
              {mobileNavOpen ? (
                <X className="h-4.5 w-4.5" aria-hidden="true" />
              ) : (
                <Menu className="h-4.5 w-4.5" aria-hidden="true" />
              )}
            </button>

            <button
              type="button"
              data-no-keycap
              onClick={onOpenOverview}
              className="font-display group inline-flex shrink items-center gap-2 whitespace-nowrap text-sm font-bold tracking-tight text-slate-900 sm:gap-2.5 sm:text-base dark:text-white min-w-0"
            >
              {!appIconError ? (
                <img
                  src="/app-icon.svg"
                  alt=""
                  width={28}
                  height={28}
                  onError={() => setAppIconError(true)}
                  className="h-7 w-7 shrink-0 rounded-lg transition-transform duration-150 group-hover:scale-105"
                />
              ) : (
                <ShieldCheck
                  className="h-6 w-6 shrink-0 text-sky-600 dark:text-sky-400"
                  aria-hidden="true"
                />
              )}
              <span className="truncate max-w-[100px] min-[360px]:max-w-[130px] sm:max-w-none">
                Ironclax OS
              </span>
            </button>

            <span className="hidden text-slate-300 sm:inline dark:text-white/20" aria-hidden="true">
              /
            </span>
            <span className="hidden truncate text-xs font-semibold text-slate-600 sm:inline dark:text-slate-300">
              {activeNav.label}
            </span>
          </div>

          <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
            <div className="relative" ref={langMenuRef}>
              <button
                type="button"
                data-testid="locale-toggle-button"
                aria-label={t('lang.label')}
                aria-haspopup="menu"
                aria-expanded={langMenuOpen}
                title={t('lang.label')}
                onClick={() => setLangMenuOpen((open) => !open)}
                className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border transition-colors sm:h-10 sm:w-10 ${
                  langMenuOpen
                    ? 'border-sky-300 bg-sky-50 text-sky-700 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-300'
                    : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]'
                }`}
              >
                <Languages className="h-4 w-4" aria-hidden="true" />
              </button>
              <AnimatePresence>
                {langMenuOpen && (
                  <motion.div
                    role="menu"
                    aria-label={t('lang.label')}
                    data-testid="locale-menu"
                    initial={{ opacity: 0, y: -4, scale: 0.96 }}
                    animate={{ opacity: 1, y: 0, scale: 1 }}
                    exit={{ opacity: 0, y: -4, scale: 0.96 }}
                    transition={{ duration: 0.15, ease: EASE_SETTLE }}
                    className="absolute end-0 top-full z-40 mt-1.5 min-w-44 origin-top-right rtl:origin-top-left overflow-hidden rounded-xl border border-slate-200 bg-white p-1 shadow-lg dark:border-white/10 dark:bg-[#0d131b]"
                  >
                    {LOCALE_OPTIONS.map((option) => (
                      <button
                        key={option.code}
                        type="button"
                        role="menuitemradio"
                        aria-checked={locale === option.code}
                        lang={option.code}
                        onClick={() => {
                          setLocale(option.code);
                          setLangMenuOpen(false);
                        }}
                        className={`flex w-full items-center justify-between gap-3 rounded-lg px-2.5 py-2 text-start text-[13px] font-medium transition-colors ${
                          locale === option.code
                            ? 'bg-sky-50 text-sky-700 dark:bg-sky-950/50 dark:text-sky-300'
                            : 'text-slate-600 hover:bg-slate-50 dark:text-slate-300 dark:hover:bg-white/[0.06]'
                        }`}
                      >
                        <span>{option.nativeName}</span>
                        <span className="flex items-center gap-1.5">
                          <span className="font-mono text-[10px] opacity-65">{option.shortCode}</span>
                          {locale === option.code && (
                            <Check className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                          )}
                        </span>
                      </button>
                    ))}
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            <button
              type="button"
              data-testid="theme-toggle-button"
              aria-pressed={isDark}
              aria-label={isDark ? t('theme.toLight') : t('theme.toDark')}
              title={isDark ? t('theme.lightMode') : t('theme.darkMode')}
              onClick={onToggleTheme}
              className="inline-flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 transition-colors hover:bg-slate-50 sm:h-10 sm:w-10 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]"
            >
              {isDark ? (
                <Sun className="h-4 w-4" aria-hidden="true" />
              ) : (
                <Moon className="h-4 w-4" aria-hidden="true" />
              )}
            </button>

            {onOpenAuth && (
              <button
                type="button"
                data-testid="dashboard-auth-button"
                onClick={() => {
                  if (authUser) {
                    void onSyncNow?.();
                  } else {
                    onOpenAuth();
                  }
                }}
                title={authUser ? tr('Sync Cloud Workspace') : tr('Sign In for Cloud Sync')}
                className="btn-quiet inline-flex min-h-9 px-2.5 sm:min-h-10 sm:px-3 items-center gap-1.5 text-xs"
              >
                <Cloud
                  className={`h-4 w-4 shrink-0 ${
                    cloudSyncStatus === 'synced'
                      ? 'text-emerald-600 dark:text-emerald-400'
                      : cloudSyncStatus === 'error'
                      ? 'text-red-600 dark:text-red-400'
                      : 'text-sky-600 dark:text-sky-400'
                  }`}
                  aria-hidden="true"
                />
                <span className="hidden md:inline">
                  {authUser
                    ? cloudSyncStatus === 'syncing'
                      ? tr('Syncing...')
                      : tr('Synced')
                    : tr('Sign In')}
                </span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setQrModalOpen(true)}
              title={tr('Device Enrollment QR Code')}
              aria-label={tr('Device Enrollment QR Code')}
              className="btn-quiet inline-flex min-h-9 px-2.5 sm:min-h-10 sm:px-3 items-center gap-1.5 text-xs"
            >
              <QrCode className="h-4 w-4 shrink-0 text-sky-600 dark:text-sky-400" aria-hidden="true" />
              <span className="hidden md:inline">{tr('Device QR')}</span>
            </button>

            <button
              type="button"
              data-testid="workspace-tutorial-open-button"
              onClick={() => setTutorialOpen(true)}
              title={tr('Workspace Guide')}
              aria-label={tr('Workspace Guide')}
              className="btn-quiet inline-flex min-h-9 px-2.5 sm:min-h-10 sm:px-3 items-center gap-1.5 text-xs"
            >
              <HelpCircle className="h-4 w-4 shrink-0 text-slate-600 dark:text-slate-300" aria-hidden="true" />
              <span className="hidden xl:inline">{tr('Guide')}</span>
            </button>

            <a
              href="/downloads/IronclaxOS.apk"
              download="Ironclax-OS.apk"
              aria-label={t('download.apkAria')}
              title={t('download.apkTitle', APK_DISPLAY_VARS)}
              className="btn-quiet hidden min-h-10 whitespace-nowrap sm:inline-flex"
            >
              <Smartphone className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span>{tr('Get APK')}</span>
            </a>

            <button
              type="button"
              data-testid="header-overview-button"
              aria-label={tr('Overview')}
              title={tr('Overview')}
              onClick={onOpenOverview}
              className="btn-quiet min-h-9 px-2 sm:min-h-10 sm:px-3 whitespace-nowrap text-xs sm:text-[13px] text-slate-700 dark:text-slate-200"
            >
              <Home className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span className="hidden sm:inline">{tr('Overview')}</span>
            </button>
          </div>
        </div>

        {/* Collapsible Mobile / Tablet Navigation Drawer */}
        <AnimatePresence>
          {mobileNavOpen && (
            <motion.div
              id="mobile-dashboard-drawer"
              data-testid="mobile-dashboard-drawer"
              initial={{ opacity: 0, y: -8 }}
              animate={{ opacity: 1, y: 0 }}
              exit={{ opacity: 0, y: -8 }}
              transition={{ duration: 0.18, ease: EASE_SETTLE }}
              className="absolute inset-x-0 top-full z-40 border-b border-slate-200/90 bg-white/97 px-4 pb-5 pt-3 shadow-xl backdrop-blur-xl lg:hidden dark:border-white/10 dark:bg-[#0a1019]/97"
            >
              <div className="mx-auto max-w-7xl space-y-4">
                <nav aria-label={tr('Dashboard sections')} className="space-y-1.5">
                  {navItems.map(({ id, label, Icon }) => {
                    const active = activeSection === id;
                    return (
                      <button
                        key={id}
                        type="button"
                        data-testid={`mobile-nav-${id}`}
                        onClick={() => handleSelectNav(id)}
                        aria-current={active ? 'page' : undefined}
                        className={`flex min-h-11 w-full items-center gap-3 whitespace-nowrap rounded-xl px-3.5 py-2.5 text-start text-sm font-semibold transition-colors ${
                          active
                            ? 'bg-slate-900 text-white shadow-sm dark:bg-sky-600 dark:text-white'
                            : 'text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-white/[0.06]'
                        }`}
                      >
                        <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
                        <span>{label}</span>
                      </button>
                    );
                  })}
                </nav>

                <div className="surface-muted space-y-2 p-3.5 text-xs">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold text-slate-900 dark:text-white">
                      {authUser
                        ? authUser.displayName || authUser.email || tr('Cloud Account')
                        : tr('Local Browser Console')}
                    </span>
                    <span className="text-[11px] font-medium text-emerald-700 dark:text-emerald-400">
                      {authUser
                        ? cloudSyncStatus === 'offline_paused'
                          ? tr('Offline Fallback')
                          : tr('Cloud Synced')
                        : tr('Offline Ready')}
                    </span>
                  </div>
                  <div className="font-mono text-[11px] text-slate-500 tabular-nums dark:text-slate-400">
                    {tr('Published APK: v{v} · {s} MB', {
                      v: APK_RELEASE_INFO.displayVersion,
                      s: APK_RELEASE_INFO.displaySizeMb,
                    })}
                  </div>
                  {onOpenAuth && (
                    <div className="flex gap-2 pt-1">
                      {authUser ? (
                        <>
                          <button
                            type="button"
                            onClick={() => void onSyncNow?.()}
                            className="btn-quiet min-h-9 flex-1 text-xs"
                          >
                            <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>{tr('Sync Now')}</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => void onSignOut?.()}
                            className="btn-quiet min-h-9 px-3 text-xs"
                          >
                            <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>{tr('Sign Out')}</span>
                          </button>
                        </>
                      ) : (
                        <button
                          type="button"
                          onClick={() => {
                            setMobileNavOpen(false);
                            onOpenAuth();
                          }}
                          className="btn-primary min-h-9 w-full text-xs"
                        >
                          <Cloud className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{tr('Sign In for Cloud Sync')}</span>
                        </button>
                      )}
                    </div>
                  )}
                </div>

                <div className="grid grid-cols-1 gap-2 sm:hidden">
                  <a
                    href="/downloads/IronclaxOS.apk"
                    download="Ironclax-OS.apk"
                    aria-label={t('download.apkAria')}
                    title={t('download.apkTitle', APK_DISPLAY_VARS)}
                    className="btn-primary min-h-11 w-full whitespace-nowrap"
                  >
                    <Smartphone className="h-4 w-4 shrink-0" aria-hidden="true" />
                    <span>{tr('Get APK')}</span>
                  </a>
                </div>

                <button
                  type="button"
                  data-testid="mobile-reset-data-button"
                  onClick={() => {
                    setMobileNavOpen(false);
                    setResetModalOpen(true);
                  }}
                  className="inline-flex min-h-10 w-full items-center justify-center gap-2 rounded-xl border border-red-200 bg-red-50/70 px-3 text-xs font-semibold text-red-700 transition-colors hover:bg-red-100/80 dark:border-red-900/60 dark:bg-red-950/35 dark:text-red-300 dark:hover:bg-red-950/60"
                >
                  <Trash2 className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span>{tr('Reset Local Data')}</span>
                </button>
              </div>
            </motion.div>
          )}
        </AnimatePresence>
        <ScrollProgressBar />
      </header>

      <div className="flex w-full flex-1 gap-6 px-4 py-5 pb-24 sm:px-6 sm:py-7 lg:gap-8 lg:px-8 lg:pb-10">
        {/* Desktop Collapsible Slim Left Sidebar */}
        <aside
          className={`hidden shrink-0 transition-[width] duration-200 lg:block ${
            sidebarCollapsed ? 'w-[72px]' : 'w-60'
          }`}
        >
          <div className="sticky top-24 flex flex-col gap-5">
            <div className="flex items-center justify-between">
              {!sidebarCollapsed && (
                <span className="px-3 text-xs font-semibold text-slate-500 dark:text-slate-400">
                  {tr('Workspace')}
                </span>
              )}
              <button
                type="button"
                data-testid="sidebar-collapse-button"
                aria-label={sidebarCollapsed ? tr('Expand sidebar') : tr('Collapse sidebar')}
                title={sidebarCollapsed ? tr('Expand sidebar') : tr('Collapse sidebar')}
                onClick={() => setSidebarCollapsed((c) => !c)}
                className={`inline-flex h-9 w-9 items-center justify-center rounded-xl text-slate-500 transition-colors hover:bg-slate-200/70 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-white/[0.08] dark:hover:text-white ${
                  sidebarCollapsed ? 'mx-auto' : ''
                }`}
              >
                {sidebarCollapsed ? (
                  <PanelLeftOpen className="h-4 w-4" aria-hidden="true" />
                ) : (
                  <PanelLeftClose className="h-4 w-4" aria-hidden="true" />
                )}
              </button>
            </div>

            <nav aria-label={tr('Dashboard navigation')} className="space-y-1.5">
              {navItems.map(({ id, label, Icon }) => {
                const active = activeSection === id;
                return (
                  <button
                    key={id}
                    type="button"
                    data-testid={`sidebar-nav-${id}`}
                    onClick={() => handleSelectNav(id)}
                    aria-current={active ? 'page' : undefined}
                    aria-label={sidebarCollapsed ? label : undefined}
                    title={sidebarCollapsed ? label : undefined}
                    className={`flex min-h-11 w-full items-center whitespace-nowrap rounded-xl text-sm font-semibold transition-colors ${
                      sidebarCollapsed ? 'justify-center px-0' : 'gap-3 px-3.5 text-start'
                    } ${
                      active
                        ? 'bg-sky-600 text-white shadow-sm dark:bg-sky-500 dark:text-white'
                        : 'text-slate-600 hover:bg-white/90 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-white/[0.07] dark:hover:text-white'
                    }`}
                  >
                    <Icon className="h-[18px] w-[18px] shrink-0" aria-hidden="true" />
                    {!sidebarCollapsed && <span className="truncate">{label}</span>}
                  </button>
                );
              })}
            </nav>

            {!sidebarCollapsed && (
              <div className="surface space-y-3 p-4 text-xs">
                <div className="min-w-0">
                  <div className="truncate text-[13px] font-semibold text-slate-900 dark:text-white">
                    {authUser
                      ? authUser.displayName || authUser.email || tr('Cloud Account')
                      : tr('Local Browser Console')}
                  </div>
                  <div
                    className={`mt-0.5 text-xs font-medium ${
                      cloudSyncStatus === 'error'
                        ? 'text-red-700 dark:text-red-400'
                        : cloudSyncStatus === 'offline_paused'
                        ? 'text-amber-700 dark:text-amber-400'
                        : 'text-emerald-700 dark:text-emerald-400'
                    }`}
                  >
                    {authUser
                      ? cloudSyncStatus === 'syncing'
                        ? tr('Syncing with ironclaxos...')
                        : cloudSyncStatus === 'offline_paused'
                        ? tr('Offline fallback active')
                        : cloudSyncStatus === 'error'
                        ? tr('Sync paused')
                        : tr('Synced to cloud')
                      : isFirebaseConfigured
                      ? tr('Local only')
                      : tr('Offline safe')}
                  </div>
                </div>

                {syncError && (
                  <p className="text-xs leading-relaxed text-amber-800 dark:text-amber-300">
                    {syncError}
                  </p>
                )}

                {authUser && cloudDevices.length > 0 && onSelectDevice && (
                  <div className="space-y-1.5 border-t border-slate-100 pt-3 dark:border-white/[0.07]">
                    <label className="block text-xs font-medium text-slate-500 dark:text-slate-400">
                      {tr('Synced Device')}
                    </label>
                    <select
                      value={selectedDevice?.deviceId ?? ''}
                      onChange={(e) => onSelectDevice(e.target.value)}
                      className="w-full rounded-xl bg-slate-100 px-3 py-2 text-xs text-slate-900 dark:bg-white/[0.06] dark:text-white"
                    >
                      {cloudDevices.map((d) => (
                        <option key={d.deviceId} value={d.deviceId}>
                          {d.deviceLabel} ({d.platform === 'android' ? 'Android' : 'Web'})
                        </option>
                      ))}
                    </select>
                  </div>
                )}

                {onOpenAuth && (
                  <div className="border-t border-slate-100 pt-3 dark:border-white/[0.07]">
                    {authUser ? (
                      <div className="flex gap-2">
                        <button
                          type="button"
                          onClick={() => void onSyncNow?.()}
                          className="btn-quiet min-h-9 flex-1 text-xs"
                        >
                          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
                          <span>{tr('Sync')}</span>
                        </button>
                        <button
                          type="button"
                          onClick={() => void onSignOut?.()}
                          className="btn-quiet min-h-9 px-3 text-xs"
                          title={tr('Sign Out')}
                          aria-label={tr('Sign Out')}
                        >
                          <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
                        </button>
                      </div>
                    ) : (
                      <button
                        type="button"
                        data-testid="sidebar-auth-button"
                        onClick={onOpenAuth}
                        className="btn-primary min-h-10 w-full text-xs"
                      >
                        <Cloud className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>{tr('Sign In / Cloud Sync')}</span>
                      </button>
                    )}
                  </div>
                )}

                <div
                  className="border-t border-slate-100 pt-3 font-mono text-[11px] text-slate-500 tabular-nums dark:border-white/[0.07] dark:text-slate-400"
                  data-testid="sidebar-apk-version"
                >
                  {tr('APK v{v} · {s} MB', {
                    v: APK_RELEASE_INFO.displayVersion,
                    s: APK_RELEASE_INFO.displaySizeMb,
                  })}
                </div>
                <button
                  type="button"
                  data-testid="sidebar-reset-data-button"
                  onClick={() => setResetModalOpen(true)}
                  className="inline-flex min-h-9 w-full items-center justify-center gap-1.5 rounded-xl bg-red-50 px-3 text-xs font-semibold text-red-700 transition-colors hover:bg-red-100 dark:bg-red-950/35 dark:text-red-300 dark:hover:bg-red-950/60"
                >
                  <Trash2 className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span>{tr('Reset Local Data')}</span>
                </button>
              </div>
            )}

            {sidebarCollapsed && (
              <div className="flex flex-col items-center gap-2 pt-2">
                {authUser && onSyncNow && (
                  <button
                    type="button"
                    onClick={() => void onSyncNow()}
                    title={tr('Sync Now')}
                    aria-label={tr('Sync Now')}
                    className="inline-flex h-10 w-10 items-center justify-center rounded-xl text-slate-500 hover:bg-white hover:text-sky-600 dark:text-slate-400 dark:hover:bg-white/[0.08] dark:hover:text-sky-400"
                  >
                    <RefreshCw className="h-4 w-4" aria-hidden="true" />
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => setResetModalOpen(true)}
                  title={tr('Reset Local Data')}
                  aria-label={tr('Reset Local Data')}
                  className="inline-flex h-10 w-10 items-center justify-center rounded-xl text-slate-500 hover:bg-red-50 hover:text-red-600 dark:text-slate-400 dark:hover:bg-red-950/40 dark:hover:text-red-300"
                >
                  <Trash2 className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>
            )}
          </div>
        </aside>

        {/* Full-Width Main Dashboard Workspace */}
        <main id="dashboard-main" className="min-w-0 flex-1 space-y-6">
          <ErrorBoundary
            resetKey={activeSection}
            sectionName={activeNav.label}
            onReset={() => onSelectSection('growth')}
          >
            <AnimatePresence mode="wait" initial={false}>
              <MotionWorkspacePanel key={activeSection}>
                {activeSection === 'growth' && (
                  <SelfImprovementWorkspace
                    state={selfImprovement}
                    isDark={isDark}
                    blockedAttemptsToday={localKioskState.blockedAttemptsToday ?? 0}
                    localKioskState={localKioskState}
                    remoteDevice={selectedDevice}
                    devicesLoading={devicesLoading}
                    onOpenDeviceStatus={() => onSelectSection('status')}
                    onOpenPolicySimulator={() => onSelectSection('policy')}
                    onOpenNoteInTab={(noteId) => {
                      setSelectedNoteId(noteId);
                      onSelectSection('notes');
                    }}
                    onLogCleanDay={onLogCleanDay}
                    onResetCleanStreak={props.onResetCleanStreak}
                    onRecordSlipAndReflect={props.onRecordSlipAndReflect}
                    onLogUrgeVictory={onLogUrgeVictory}
                    onUpdateWhyIStarted={props.onUpdateWhyIStarted}
                    onRecordFocusSession={props.onRecordFocusSession}
                    onAddHabit={props.onAddHabit}
                    onToggleHabitDate={props.onToggleHabitDate}
                    onDeleteHabit={props.onDeleteHabit}
                    onAddTask={props.onAddTask}
                    onToggleTask={props.onToggleTask}
                    onDeleteTask={props.onDeleteTask}
                    onAddGoal={props.onAddGoal}
                    onToggleGoalMilestone={props.onToggleGoalMilestone}
                    onAddGoalMilestone={props.onAddGoalMilestone}
                    onDeleteGoal={props.onDeleteGoal}
                    onCreateNote={props.onCreateNote}
                    onUpdateNote={props.onUpdateNote}
                    onDeleteNote={props.onDeleteNote}
                    onUpdateSelfImprovement={props.onUpdateSelfImprovement}
                  />
                )}

                {activeSection === 'notes' && (
                  <RichNotesEditor
                    notes={selfImprovement.notes}
                    selectedNoteId={selectedNoteId}
                    promptContext={dailyPromptContext}
                    onSelectNote={setSelectedNoteId}
                    onCreateNote={(notebook, title, htmlContent, tags) => {
                      const createdId = props.onCreateNote(notebook, title, htmlContent, tags);
                      setSelectedNoteId(createdId);
                    }}
                    onUpdateNote={props.onUpdateNote}
                    onDeleteNote={(noteId) => {
                      props.onDeleteNote(noteId);
                      if (selectedNoteId === noteId) {
                        const next = selfImprovement.notes.find((n) => n.id !== noteId);
                        setSelectedNoteId(next?.id ?? null);
                      }
                    }}
                  />
                )}

                {activeSection === 'status' && (
                  <PcRemoteWorkspace
                    isDark={isDark}
                    localKioskState={localKioskState}
                    selfImprovement={selfImprovement}
                    remoteDevice={selectedDevice}
                    devicesLoading={devicesLoading}
                    onLocalUpdateSettings={onLocalUpdateSettings}
                    onToggleHabitToday={onToggleHabitToday}
                    onLogCleanDay={onLogCleanDay}
                    onLogUrgeVictory={onLogUrgeVictory}
                    onOpenSelfImprovementTab={() => onSelectSection('growth')}
                    onOpenPolicySimulator={() => onSelectSection('policy')}
                  />
                )}

                {activeSection === 'policy' && (
                  <PolicyInspectorPanel
                    state={localKioskState}
                    cleanStreakDays={selfImprovement.cleanStreakDays}
                    onToggleDeviceOwner={props.onToggleDeviceOwner}
                    onApplyProtectionProfile={props.onApplyProtectionProfile}
                    onSetCoolOffDelay={props.onSetCoolOffDelay}
                    onCancelPendingCoolOff={props.onCancelPendingCoolOff}
                    onCompletePendingCoolOff={props.onCompletePendingCoolOff}
                    onUpdateAllyConfig={props.onUpdateAllyConfig}
                    onClearAllyAlerts={props.onClearAllyAlerts}
                    onSetReleaseMode={props.onSetReleaseMode}
                    onToggleVpnDns={props.onToggleVpnDns}
                    onToggleEssentialUtilityExemptions={props.onToggleEssentialUtilityExemptions}
                    onToggleMonochromeLauncher={props.onToggleMonochromeLauncher}
                    onUpdateTrustedWifiSsids={props.onUpdateTrustedWifiSsids}
                    onSimulateReboot={props.onSimulateReboot}
                    onToggleOrientation={props.onToggleOrientation}
                    onToggleFontScale={props.onToggleFontScale}
                    onToggleAdminRestriction={props.onToggleAdminRestriction}
                    onToggleHardwarePolicy={props.onToggleHardwarePolicy}
                    onToggleBlockerShield={props.onToggleBlockerShield}
                    onSetFamilyDnsMode={props.onSetFamilyDnsMode}
                    onTestInAppBrowser={props.onTestInAppBrowser}
                    onSetAppTimeLimit={props.onSetAppTimeLimit}
                    onUpdateAppTimerPolicy={props.onUpdateAppTimerPolicy}
                    onUpdateGuardSuiteBundle={props.onUpdateGuardSuiteBundle}
                    onResetAppUsage={props.onResetAppUsage}
                    onUpdateDowntimeSchedule={props.onUpdateDowntimeSchedule}
                    onSetFocusBlockSession={props.onSetFocusBlockSession}
                    onAdvanceAppUsage={props.onAdvanceAppUsage}
                    onTriggerPanic={props.onTriggerPanic}
                    onClearPanicLockdown={props.onClearPanicLockdown}
                    onResetTamperDiagnostics={props.onResetTamperDiagnostics}
                    onSimulateRapidAdminToggles={props.onSimulateRapidAdminToggles}
                    onSetKioskMode={props.onSetKioskMode}
                    onResetAll={props.onResetAll}
                  />
                )}

                {activeSection === 'adb' && <AdbProvisioningView />}
              </MotionWorkspacePanel>
            </AnimatePresence>
          </ErrorBoundary>

          {activeSection !== 'notes' && (
            <RevealSection className="pt-2">
              <div className="flex items-start gap-3 rounded-2xl bg-amber-50/90 p-5 dark:bg-amber-500/[0.08]">
                <AlertTriangle
                  className="mt-0.5 h-5 w-5 shrink-0 text-amber-600 dark:text-amber-400"
                  aria-hidden="true"
                />
                <div>
                  <p className="text-sm font-semibold text-amber-900 dark:text-amber-200">
                    {t('notice.title')}
                  </p>
                  <p className="mt-1 text-xs leading-relaxed text-amber-800 dark:text-amber-200/80">
                    {t('notice.body')}
                  </p>
                </div>
              </div>
            </RevealSection>
          )}
        </main>
      </div>

      {/* Fixed Mobile Bottom Tab Bar */}
      <nav
        aria-label={tr('Dashboard sections')}
        data-testid="mobile-bottom-tabs"
        className="pb-safe fixed inset-x-0 bottom-0 z-30 border-t border-slate-200/80 bg-white/95 px-2 pt-1.5 backdrop-blur-xl lg:hidden dark:border-white/10 dark:bg-[#090f18]/95"
      >
        <div className="mx-auto grid max-w-lg grid-cols-5 gap-1">
          {navItems.map(({ id, shortLabel, Icon }) => {
            const active = activeSection === id;
            return (
              <button
                key={id}
                type="button"
                data-testid={`mobile-tab-${id}`}
                onClick={() => handleSelectNav(id)}
                aria-current={active ? 'page' : undefined}
                className={`flex min-h-12 flex-col items-center justify-center gap-0.5 rounded-xl px-1 py-1.5 text-[11px] font-semibold transition-colors ${
                  active
                    ? 'bg-sky-50 text-sky-700 dark:bg-sky-500/15 dark:text-sky-300'
                    : 'text-slate-500 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                }`}
              >
                <Icon className="h-[18px] w-[18px] shrink-0" aria-hidden="true" />
                <span className="max-w-full truncate">{shortLabel}</span>
              </button>
            );
          })}
        </div>
      </nav>

      <div className="pb-20 lg:pb-0">
        <LegalFooter />
      </div>

      <DeviceQrModal
        open={qrModalOpen}
        onClose={() => setQrModalOpen(false)}
        selectedDevice={selectedDevice}
      />

      <AnimatePresence>
        {resetModalOpen && (
          <motion.div
            key="reset-local-backdrop"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.16, ease: EASE_SETTLE }}
            onClick={closeResetModal}
            role="presentation"
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm"
          >
            <motion.div
              ref={resetDialogRef}
              tabIndex={-1}
              role="dialog"
              aria-modal="true"
              aria-labelledby="reset-local-heading"
              data-testid="reset-local-modal"
              initial={{ opacity: 0, scale: 0.96, y: 10 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={{ opacity: 0, scale: 0.96, y: 8 }}
              transition={SPRING_MODAL}
              onClick={(e) => e.stopPropagation()}
              className="surface max-h-[90dvh] w-full max-w-md overflow-y-auto p-5 sm:p-6"
            >
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-red-200 bg-red-50 text-red-700 dark:border-red-900/60 dark:bg-red-950/50 dark:text-red-300">
                    <Trash2 className="h-4 w-4" aria-hidden="true" />
                  </span>
                  <div>
                    <h2
                      id="reset-local-heading"
                      className="font-display text-base font-bold text-slate-900 dark:text-white"
                    >
                      {tr('Reset local browser data?')}
                    </h2>
                    <p className="text-xs text-slate-600 dark:text-slate-400">
                      {tr('Clears local simulator rules, habits, notes, and PIN salt.')}
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={closeResetModal}
                  aria-label={tr('Close dialog')}
                  className="inline-flex h-9 w-9 items-center justify-center rounded-lg text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>

              <p className="mt-4 text-xs leading-relaxed text-slate-700 dark:text-slate-300">
                {tr(
                  'All simulated kiosk policies, Focus & Growth history, and local notebooks in this browser will be reset to defaults. Rules running on your Android phone remain offline and untouched.'
                )}
              </p>

              {authUser && onWipeCloudData && (
                <label className="mt-3 flex items-center gap-2 rounded-xl border border-red-200/80 bg-red-50/60 p-3 text-xs text-red-900 dark:border-red-900/50 dark:bg-red-950/30 dark:text-red-200">
                  <input
                    type="checkbox"
                    checked={wipeCloudToo}
                    onChange={(e) => setWipeCloudToo(e.target.checked)}
                    className="h-4 w-4 rounded border-red-300 text-red-600 focus:ring-red-500"
                  />
                  <span>{tr('Also delete my synced Cloud Firestore documents in ironclaxos')}</span>
                </label>
              )}

              <div className="mt-5 flex flex-wrap items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={closeResetModal}
                  className="btn-quiet min-h-10 px-4 text-xs"
                >
                  {tr('Cancel')}
                </button>
                <button
                  type="button"
                  data-testid="confirm-reset-local-button"
                  onClick={handleConfirmResetData}
                  className="inline-flex min-h-10 items-center justify-center gap-1.5 rounded-xl bg-red-600 px-4 text-xs font-semibold text-white transition-colors hover:bg-red-700"
                >
                  <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                  <span>{tr('Reset Data')}</span>
                </button>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      <WorkspaceTutorialModal
        open={tutorialOpen}
        onComplete={handleCompleteTutorial}
        onDismiss={handleDismissTutorial}
        onNavigateSection={(section) => onSelectSection(section)}
      />
    </div>
  );
};
