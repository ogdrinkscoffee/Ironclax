import React, { useCallback, useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  AlertTriangle,
  Check,
  Cloud,
  Home,
  Languages,
  LogOut,
  Menu,
  Moon,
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
import { APK_META, APK_META_VARS } from '../generated/apkMeta';
import { Locale } from '../i18n/messages';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { AdbProvisioningView } from './AdbProvisioningView';
import { DeviceQrModal } from './DeviceQrModal';
import { ErrorBoundary } from './ErrorBoundary';
import { LegalFooter } from './LegalFooter';
import { QuickSettingsMenu } from './QuickSettingsMenu';
import {
  EASE_SETTLE,
  MotionWorkspacePanel,
  RevealSection,
  SPRING_MODAL,
  ScrollProgressBar,
} from './MotionPrimitives';
import { PcRemoteWorkspace } from './PcRemoteWorkspace';
import { PolicyInspectorPanel } from './PolicyInspectorPanel';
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
} from '../utils/selfImprovementEngine';

export type DashboardSection = 'status' | 'growth' | 'policy' | 'adb';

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
  onAddTask: (title: string, priority: TaskPriority, category: string, dueTime: string) => void;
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
  onCreateNote: (notebook: NoteNotebook, title?: string, htmlContent?: string) => string;
  onUpdateNote: (
    noteId: string,
    patch: Partial<Pick<RichNote, 'title' | 'notebook' | 'fontFamily' | 'fontSize' | 'htmlContent' | 'pinned'>>
  ) => void;
  onDeleteNote: (noteId: string) => void;
  onToggleHabitToday: (habitId: string) => void;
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
  const [wipeCloudToo, setWipeCloudToo] = useState(false);

  const closeResetModal = useCallback(() => {
    setResetModalOpen(false);
  }, []);

  useDialogFocusTrap(resetModalOpen, resetDialogRef, closeResetModal);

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
    { id: 'status', label: tr('Device Status'), shortLabel: tr('Status'), Icon: Smartphone },
    { id: 'growth', label: tr('Growth & Notes'), shortLabel: tr('Growth'), Icon: TrendingUp },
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
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-2 px-3 sm:gap-3 sm:px-6">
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
            <QuickSettingsMenu
              isDark={isDark}
              onToggleTheme={onToggleTheme}
            />

            <div className="relative hidden sm:block" ref={langMenuRef}>
              <button
                type="button"
                data-testid="locale-toggle-button"
                aria-label={t('lang.label')}
                aria-haspopup="menu"
                aria-expanded={langMenuOpen}
                title={t('lang.label')}
                onClick={() => setLangMenuOpen((open) => !open)}
                className={`inline-flex h-10 w-10 items-center justify-center rounded-xl border transition-colors ${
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
                    className="absolute end-0 top-full z-40 mt-1.5 min-w-36 origin-top-right rtl:origin-top-left overflow-hidden rounded-xl border border-slate-200 bg-white p-1 shadow-lg dark:border-white/10 dark:bg-[#0d131b]"
                  >
                    {(
                      [
                        { code: 'en', label: t('lang.toEnglish') },
                        { code: 'ar', label: t('lang.toArabic') },
                      ] as { code: Locale; label: string }[]
                    ).map((option) => (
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
                        <span>{option.label}</span>
                        {locale === option.code && (
                          <Check className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                        )}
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
              className="hidden sm:inline-flex h-10 w-10 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 transition-colors hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]"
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

            <a
              href="/downloads/IronclaxOS.apk"
              download="Ironclax-OS.apk"
              aria-label={t('download.apkAria')}
              title={t('download.apkTitle', APK_META_VARS)}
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
                    {tr('Published APK: v{v} · {s} MB', { v: APK_META.version, s: APK_META.sizeMb })}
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
                    title={t('download.apkTitle', APK_META_VARS)}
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

      <div className="mx-auto flex w-full max-w-7xl flex-1 gap-7 px-4 py-5 sm:px-6 sm:py-8">
        {/* Desktop 240px Left Sidebar */}
        <aside className="hidden w-60 shrink-0 lg:block">
          <div className="sticky top-24 space-y-5">
            <nav aria-label={tr('Dashboard navigation')} className="space-y-1">
              {navItems.map(({ id, label, Icon }) => {
                const active = activeSection === id;
                return (
                  <button
                    key={id}
                    type="button"
                    data-testid={`sidebar-nav-${id}`}
                    onClick={() => handleSelectNav(id)}
                    aria-current={active ? 'page' : undefined}
                    className={`flex min-h-11 w-full items-center gap-2.5 whitespace-nowrap rounded-xl px-3.5 py-2.5 text-start text-sm font-semibold transition-colors ${
                      active
                        ? 'bg-slate-900 text-white shadow-sm dark:bg-white dark:text-slate-950'
                        : 'text-slate-600 hover:bg-slate-200/60 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-white/[0.06] dark:hover:text-white'
                    }`}
                  >
                    <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
                    <span>{label}</span>
                  </button>
                );
              })}
            </nav>

            <div className="surface space-y-3 p-4 text-xs">
              <div className="min-w-0">
                <div className="truncate font-semibold text-slate-900 dark:text-white">
                  {authUser
                    ? authUser.displayName || authUser.email || tr('Cloud Account')
                    : tr('Local Browser Console')}
                </div>
                <div
                  className={`text-[11px] font-medium ${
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
                      ? tr('Offline · Local Fallback Active')
                      : cloudSyncStatus === 'error'
                      ? tr('Sync paused · Check rules/config')
                      : tr('Synced · ironclaxos')
                    : isFirebaseConfigured
                    ? tr('Local Only · Sign in to sync')
                    : tr('Local Only · Offline Safe')}
                </div>
              </div>

              {syncError && (
                <p className="text-[11px] leading-relaxed text-amber-800 dark:text-amber-300">
                  {syncError}
                </p>
              )}

              {authUser && cloudDevices.length > 0 && onSelectDevice && (
                <div className="space-y-1 border-t border-slate-200/80 pt-2.5 dark:border-white/10">
                  <label className="block text-[11px] font-medium text-slate-600 dark:text-slate-400">
                    {tr('Synced Device')}
                  </label>
                  <select
                    value={selectedDevice?.deviceId ?? ''}
                    onChange={(e) => onSelectDevice(e.target.value)}
                    className="w-full rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-[11px] text-slate-900 dark:border-white/10 dark:bg-slate-900 dark:text-white"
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
                <div className="border-t border-slate-200/80 pt-2.5 dark:border-white/10">
                  {authUser ? (
                    <div className="flex gap-1.5">
                      <button
                        type="button"
                        onClick={() => void onSyncNow?.()}
                        className="btn-quiet min-h-8 flex-1 text-[11px]"
                      >
                        <RefreshCw className="h-3 w-3" aria-hidden="true" />
                        <span>{tr('Sync')}</span>
                      </button>
                      <button
                        type="button"
                        onClick={() => void onSignOut?.()}
                        className="btn-quiet min-h-8 px-2.5 text-[11px]"
                        title={tr('Sign Out')}
                      >
                        <LogOut className="h-3 w-3" aria-hidden="true" />
                      </button>
                    </div>
                  ) : (
                    <button
                      type="button"
                      data-testid="sidebar-auth-button"
                      onClick={onOpenAuth}
                      className="btn-primary min-h-9 w-full text-[11px]"
                    >
                      <Cloud className="h-3.5 w-3.5" aria-hidden="true" />
                      <span>{tr('Sign In / Cloud Sync')}</span>
                    </button>
                  )}
                </div>
              )}

              <div
                className="border-t border-slate-200/80 pt-2.5 font-mono text-[11px] text-slate-500 tabular-nums dark:border-white/10 dark:text-slate-400"
                data-testid="sidebar-apk-version"
              >
                {tr('Published APK: v{v} · {s} MB', { v: APK_META.version, s: APK_META.sizeMb })}
              </div>
              <div className="border-t border-slate-200/80 pt-2.5 dark:border-white/10">
                <button
                  type="button"
                  data-testid="sidebar-reset-data-button"
                  onClick={() => setResetModalOpen(true)}
                  className="inline-flex min-h-9 w-full items-center justify-center gap-1.5 rounded-lg border border-red-200 bg-red-50/70 px-2.5 text-[11px] font-semibold text-red-700 transition-colors hover:bg-red-100/80 dark:border-red-900/60 dark:bg-red-950/35 dark:text-red-300 dark:hover:bg-red-950/60"
                >
                  <Trash2 className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span>{tr('Reset Local Data')}</span>
                </button>
              </div>
            </div>
          </div>
        </aside>

        {/* Main Dashboard Workspace */}
        <main id="dashboard-main" className="min-w-0 flex-1 space-y-5">
          {/* Mobile & Tablet 1-Tap Section Switcher */}
          <nav
            aria-label={tr('Dashboard sections')}
            className="grid grid-cols-2 gap-1.5 rounded-2xl border border-slate-200/80 bg-white/80 p-1.5 shadow-xs sm:grid-cols-4 lg:hidden dark:border-white/10 dark:bg-[#0d131b]/85"
          >
            {navItems.map(({ id, shortLabel, Icon }) => {
              const active = activeSection === id;
              return (
                <button
                  key={id}
                  type="button"
                  onClick={() => handleSelectNav(id)}
                  aria-current={active ? 'page' : undefined}
                  className={`flex min-h-10 items-center justify-center gap-1.5 rounded-xl px-2.5 py-2 text-xs font-semibold transition-colors ${
                    active
                      ? 'bg-slate-900 text-white shadow-xs dark:bg-sky-600 dark:text-white'
                      : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-white/[0.06] dark:hover:text-white'
                  }`}
                >
                  <Icon className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                  <span className="truncate">{shortLabel}</span>
                </button>
              );
            })}
          </nav>

          <ErrorBoundary
            resetKey={activeSection}
            sectionName={activeNav.label}
            onReset={() => onSelectSection('status')}
          >
            <AnimatePresence mode="wait" initial={false}>
              <MotionWorkspacePanel key={activeSection}>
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

                {activeSection === 'growth' && (
                  <SelfImprovementWorkspace
                    state={selfImprovement}
                    isDark={isDark}
                    blockedAttemptsToday={localKioskState.blockedAttemptsToday ?? 0}
                    localKioskState={localKioskState}
                    remoteDevice={selectedDevice}
                    devicesLoading={devicesLoading}
                    onOpenPolicySimulator={() => onSelectSection('policy')}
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
                  />
                )}

                {activeSection === 'policy' && (
                  <PolicyInspectorPanel
                    state={localKioskState}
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

          <RevealSection className="pt-2">
            <div className="flex items-start gap-3 rounded-2xl border border-amber-300/70 bg-amber-50/80 p-4 dark:border-amber-500/25 dark:bg-amber-500/[0.07]">
              <AlertTriangle
                className="mt-0.5 h-5 w-5 shrink-0 text-amber-600 dark:text-amber-400"
                aria-hidden="true"
              />
              <div>
                <p className="text-[13px] font-semibold text-amber-900 dark:text-amber-200">
                  {t('notice.title')}
                </p>
                <p className="mt-1 text-xs leading-relaxed text-amber-800 dark:text-amber-200/80">
                  {t('notice.body')}
                </p>
              </div>
            </div>
          </RevealSection>
        </main>
      </div>

      <LegalFooter />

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
    </div>
  );
};
