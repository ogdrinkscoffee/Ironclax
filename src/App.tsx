import { useCallback, useEffect, useState } from 'react';
import { AuthModal } from './components/AuthModal';
import { DashboardSection, SignedInDashboard } from './components/SignedInDashboard';
import { WelcomeScrollPage } from './components/WelcomeScrollPage';
import { SkeletonAppShell } from './components/ui/Skeleton';
import { useAuthController } from './features/auth/model/useAuthController';
import { useCloudSync } from './features/cloud-sync/model/useCloudSync';
import { useKioskSimulator } from './features/kiosk-policy/model/useKioskSimulator';
import { useSelfImprovement } from './features/self-improvement/model/useSelfImprovement';
import { useI18n } from './i18n/LocaleProvider';
import {
  ThemeMode,
  loadInitialTheme,
  persistThemeMode,
} from './shared/lib/storage';

export default function App() {
  const { tr } = useI18n();
  const [activeSection, setActiveSection] = useState<DashboardSection>('status');
  const [themeMode, setThemeMode] = useState<ThemeMode>(loadInitialTheme);
  const isDark = themeMode === 'dark';

  const kiosk = useKioskSimulator();
  const growth = useSelfImprovement();

  const [authRefreshNonce, setAuthRefreshNonce] = useState(0);
  const resetCloudRef = useState<{ fn: () => void }>(() => ({ fn: () => {} }))[0];

  const handleAfterDeleteReset = useCallback(() => {
    kiosk.handleResetAll();
    growth.handleResetSelfImprovement();
  }, [kiosk, growth]);

  const authController = useAuthController({
    tr,
    onAuthenticated: () => setActiveSection('status'),
    onSignedOut: () => resetCloudRef.fn(),
    onAfterDeleteLocalReset: handleAfterDeleteReset,
  });

  useEffect(() => {
    setAuthRefreshNonce(authController.authRefreshNonce);
  }, [authController.authRefreshNonce]);

  const cloudSync = useCloudSync({
    user: authController.user,
    authRefreshNonce,
    state: kiosk.state,
    selfImprovement: growth.selfImprovement,
    stateRef: kiosk.stateRef,
    selfImprovementRef: growth.selfImprovementRef,
    setState: kiosk.setState,
    setSelfImprovement: growth.setSelfImprovement,
    tr,
  });

  resetCloudRef.fn = cloudSync.resetCloudSyncState;

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    document.documentElement.style.colorScheme = isDark ? 'dark' : 'light';
    persistThemeMode(themeMode);
  }, [isDark, themeMode]);

  const handleToggleTheme = useCallback(() => {
    setThemeMode((prev) => (prev === 'dark' ? 'light' : 'dark'));
  }, []);

  if (authController.authInitializing) {
    return <SkeletonAppShell label={tr('Loading Ironclax OS...')} />;
  }

  if (!authController.user) {
    return (
      <>
        <WelcomeScrollPage
          isDark={isDark}
          onToggleTheme={handleToggleTheme}
          onOpenAuthModal={(mode) => {
            authController.setAuthError(null);
            authController.setAuthModalMode(mode);
            authController.setAuthModalOpen(true);
          }}
        />
        <AuthModal
          open={authController.authModalOpen}
          initialMode={authController.authModalMode}
          authBusy={authController.authBusy}
          authError={authController.authError}
          onClose={() => authController.setAuthModalOpen(false)}
          onClearError={() => authController.setAuthError(null)}
          onGoogleSignIn={authController.handleSignInGoogle}
          onEmailSignIn={authController.handleSignInEmail}
          onEmailSignUp={authController.handleSignUpEmail}
          onPasswordReset={authController.handlePasswordReset}
        />
      </>
    );
  }

  return (
    <SignedInDashboard
      user={authController.user}
      activeSection={activeSection}
      onSelectSection={setActiveSection}
      isDark={isDark}
      onToggleTheme={handleToggleTheme}
      authBusy={authController.authBusy}
      authError={authController.authError}
      isOnline={cloudSync.isOnline}
      cloudConnected={cloudSync.cloudConnected}
      syncBusy={cloudSync.syncBusy}
      devicesLoading={cloudSync.devicesLoading}
      lastSyncedAt={cloudSync.lastSyncedAt}
      pendingOfflineSync={cloudSync.pendingOfflineSync}
      syncError={cloudSync.syncError}
      syncedDevices={cloudSync.syncedDevices}
      hasMoreDevices={cloudSync.hasMoreDevices}
      loadingMoreDevices={cloudSync.loadingMoreDevices}
      selectedDeviceId={cloudSync.selectedDeviceId}
      remoteDevice={
        cloudSync.syncedDevices.find((d) => d.deviceId === cloudSync.selectedDeviceId) ?? null
      }
      localKioskState={kiosk.state}
      selfImprovement={growth.selfImprovement}
      onSelectDeviceId={cloudSync.setSelectedDeviceId}
      onLoadMoreDevices={cloudSync.handleLoadMoreDevices}
      onRetrySync={cloudSync.handleRetrySync}
      onSignOut={authController.handleSignOut}
      onDeleteAccount={authController.handleDeleteAccountAndData}
      onResendVerification={authController.handleResendVerification}
      onRefreshVerification={authController.handleRefreshVerification}
      onSyncNow={cloudSync.handleSyncNow}
      onRemoteUpdateSettings={cloudSync.handleRemoteUpdateSettings}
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
    />
  );
}
