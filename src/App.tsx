import { useCallback, useEffect, useState } from 'react';
import { AuthModal } from './components/AuthModal';
import { DashboardSection, SignedInDashboard } from './components/SignedInDashboard';
import { WelcomeScrollPage } from './components/WelcomeScrollPage';
import { useAuthController } from './features/auth/model/useAuthController';
import { useCloudSync } from './features/cloud-sync/model/useCloudSync';
import { useKioskSimulator } from './features/kiosk-policy/model/useKioskSimulator';
import { useSelfImprovement } from './features/self-improvement/model/useSelfImprovement';
import {
  ThemeMode,
  clearLocalConsoleData,
  loadInitialTheme,
  persistPinSalt,
  persistThemeMode,
} from './shared/lib/storage';
import { KioskState } from './utils/kioskEngine';
import { generatePinSalt } from './utils/pinHash';
import { WEB_CONSOLE_DEVICE_ID } from './utils/cloudSyncEngine';

export default function App() {
  const [activeView, setActiveView] = useState<'welcome' | 'console'>('welcome');
  const [activeSection, setActiveSection] = useState<DashboardSection>('growth');
  const [themeMode, setThemeMode] = useState<ThemeMode>(loadInitialTheme);
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const isDark = themeMode === 'dark';

  const kiosk = useKioskSimulator();
  const growth = useSelfImprovement();
  const auth = useAuthController();
  const cloudSync = useCloudSync({
    authReady: auth.authReady,
    user: auth.user,
    userBootstrapReady: auth.userBootstrapReady,
    localKioskState: kiosk.state,
    selfImprovement: growth.selfImprovement,
    localSelfUpdatedAtMsRef: growth.localUpdatedAtMsRef,
    onApplyRemoteSelfImprovement: growth.applyRemoteSelfImprovement,
  });

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    document.documentElement.style.colorScheme = isDark ? 'dark' : 'light';
    persistThemeMode(themeMode);
  }, [isDark, themeMode]);

  useEffect(() => {
    if (auth.authReady && !auth.user && activeView === 'console') {
      setActiveView('welcome');
    }
  }, [auth.authReady, auth.user, activeView]);

  const handleToggleTheme = useCallback(() => {
    setThemeMode((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }, []);

  const handleLocalUpdateSettings = useCallback(
    async (
      updater: (current: KioskState) => KioskState,
      options?: { clearPinLockout?: boolean; newPlainPin?: string }
    ): Promise<{ ok: boolean; error?: string }> => {
      if (options?.newPlainPin) {
        persistPinSalt(generatePinSalt());
      }
      kiosk.setState((prev) => {
        const next = updater(prev);
        if (options?.clearPinLockout) {
          return {
            ...next,
            pinLockedUntilMs: 0,
            failedPinAttempts: 0,
            tamperEscalationTier: 0,
          };
        }
        return next;
      });

      // If managing an enrolled remote Android device, push policy update to Firestore
      const targetDevice = cloudSync.selectedDevice;
      if (targetDevice && targetDevice.deviceId !== WEB_CONSOLE_DEVICE_ID) {
        return await cloudSync.updateRemoteDevicePolicy(targetDevice.deviceId, updater);
      }

      return { ok: true };
    },
    [kiosk, cloudSync]
  );

  const handleResetLocalWorkspace = useCallback(() => {
    clearLocalConsoleData();
    kiosk.handleResetAll();
    growth.handleResetSelfImprovement();
  }, [kiosk, growth]);

  const handleOpenAuth = useCallback(() => {
    auth.clearAuthError();
    setAuthModalOpen(true);
  }, [auth]);

  return (
    <>
      {activeView === 'welcome' || !auth.user ? (
        <WelcomeScrollPage
          isDark={isDark}
          onToggleTheme={handleToggleTheme}
          onOpenConsole={() => {
            if (!auth.user) {
              handleOpenAuth();
              return;
            }
            setActiveSection('growth');
            setActiveView('console');
          }}
          authUser={auth.user}
          onOpenAuth={handleOpenAuth}
          onSignOut={auth.signOutUser}
        />
      ) : (
        <SignedInDashboard
          activeSection={activeSection}
          onSelectSection={setActiveSection}
          onOpenOverview={() => setActiveView('welcome')}
          isDark={isDark}
          onToggleTheme={handleToggleTheme}
          localKioskState={kiosk.state}
          selfImprovement={growth.selfImprovement}
          onLocalUpdateSettings={handleLocalUpdateSettings}
          onResetLocalWorkspace={handleResetLocalWorkspace}
          authUser={auth.user}
          isFirebaseConfigured={auth.isFirebaseConfigured}
          cloudSyncStatus={cloudSync.syncStatus}
          cloudDevices={cloudSync.devices}
          devicesLoading={cloudSync.devicesLoading}
          selectedDevice={cloudSync.selectedDevice}
          onSelectDevice={cloudSync.setSelectedDeviceId}
          lastSyncedAtMs={cloudSync.lastSyncedAtMs}
          syncError={cloudSync.syncError}
          onOpenAuth={handleOpenAuth}
          onSignOut={auth.signOutUser}
          onSyncNow={cloudSync.syncNow}
          onWipeCloudData={cloudSync.wipeAllCloudData}
          onToggleDeviceOwner={kiosk.handleToggleDeviceOwner}
          onApplyProtectionProfile={kiosk.handleApplyProtectionProfile}
          onSetCoolOffDelay={kiosk.handleSetCoolOffDelay}
          onCancelPendingCoolOff={kiosk.handleCancelPendingCoolOff}
          onCompletePendingCoolOff={kiosk.handleCompletePendingCoolOff}
          onUpdateAllyConfig={kiosk.handleUpdateAllyConfig}
          onClearAllyAlerts={kiosk.handleClearAllyAlerts}
          onSetReleaseMode={kiosk.handleSetReleaseMode}
          onToggleVpnDns={kiosk.handleToggleVpnDns}
          onToggleEssentialUtilityExemptions={kiosk.handleToggleEssentialUtilityExemptions}
          onToggleMonochromeLauncher={kiosk.handleToggleMonochromeLauncher}
          onUpdateTrustedWifiSsids={kiosk.handleUpdateTrustedWifiSsids}
          onSimulateReboot={kiosk.handleSimulateReboot}
          onToggleOrientation={kiosk.handleToggleOrientation}
          onToggleFontScale={kiosk.handleToggleFontScale}
          onToggleAdminRestriction={kiosk.handleToggleAdminRestriction}
          onToggleHardwarePolicy={kiosk.handleToggleHardwarePolicy}
          onToggleBlockerShield={kiosk.handleToggleBlockerShield}
          onSetFamilyDnsMode={kiosk.handleSetFamilyDnsMode}
          onTestInAppBrowser={kiosk.handleTestInAppBrowser}
          onSetAppTimeLimit={kiosk.handleSetAppTimeLimit}
          onUpdateAppTimerPolicy={kiosk.handleUpdateAppTimerPolicy}
          onUpdateGuardSuiteBundle={kiosk.handleUpdateGuardSuiteBundle}
          onResetAppUsage={kiosk.handleResetAppUsage}
          onUpdateDowntimeSchedule={kiosk.handleUpdateDowntimeSchedule}
          onSetFocusBlockSession={kiosk.handleSetFocusBlockSession}
          onAdvanceAppUsage={kiosk.handleAdvanceAppUsage}
          onTriggerPanic={kiosk.handleTriggerPanic}
          onClearPanicLockdown={kiosk.handleClearPanicLockdown}
          onResetTamperDiagnostics={kiosk.handleResetTamperDiagnostics}
          onSimulateRapidAdminToggles={kiosk.handleSimulateRapidAdminToggles}
          onSetKioskMode={(mode) => kiosk.handleSetKioskMode(mode)}
          onResetAll={kiosk.handleResetAll}
          onLogCleanDay={growth.handleLogCleanDay}
          onResetCleanStreak={growth.handleResetCleanStreak}
          onRecordSlipAndReflect={growth.handleRecordSlipAndReflect}
          onLogUrgeVictory={growth.handleLogUrgeVictory}
          onUpdateWhyIStarted={growth.handleUpdateWhyIStarted}
          onRecordFocusSession={growth.handleRecordFocusSession}
          onAddHabit={growth.handleAddHabit}
          onToggleHabitDate={growth.handleToggleHabitDate}
          onDeleteHabit={growth.handleDeleteHabit}
          onAddTask={growth.handleAddTask}
          onToggleTask={growth.handleToggleTask}
          onDeleteTask={growth.handleDeleteTask}
          onAddGoal={growth.handleAddGoal}
          onToggleGoalMilestone={growth.handleToggleGoalMilestone}
          onAddGoalMilestone={growth.handleAddGoalMilestone}
          onDeleteGoal={growth.handleDeleteGoal}
          onCreateNote={growth.handleCreateNote}
          onUpdateNote={growth.handleUpdateNote}
          onDeleteNote={growth.handleDeleteNote}
          onToggleHabitToday={growth.handleToggleHabitToday}
          onUpdateSelfImprovement={growth.setSelfImprovement}
        />
      )}

      <AuthModal
        open={authModalOpen}
        onClose={() => setAuthModalOpen(false)}
        isFirebaseConfigured={auth.isFirebaseConfigured}
        authBusy={auth.authBusy}
        authError={auth.authError}
        onClearError={auth.clearAuthError}
        onSignInGoogle={auth.signInWithGoogle}
        onSignInEmail={auth.signInWithEmail}
        onSignUpEmail={auth.signUpWithEmail}
      />
    </>
  );
}
