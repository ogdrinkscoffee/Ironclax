export interface SimulatorResetCheck {
  shouldResetKioskState: boolean;
  nextVersionMarker: string;
}

/**
 * Clears stale cached web kiosk simulator settings when the published app version changes
 * so the web console immediately demonstrates new release defaults (e.g. CleanBrowsing DNS,
 * hold-to-remove, clipboard toggle). Personal self-improvement journals stay untouched.
 */
export function evaluateSimulatorVersionReset(params: {
  storedVersion: string | null;
  currentVersion: string;
  hasStoredSimulatorState: boolean;
}): SimulatorResetCheck {
  const { storedVersion, currentVersion, hasStoredSimulatorState } = params;
  const changedTracked = storedVersion !== null && storedVersion !== currentVersion;
  const legacyUntracked = storedVersion === null && hasStoredSimulatorState;
  return {
    shouldResetKioskState: changedTracked || legacyUntracked,
    nextVersionMarker: currentVersion,
  };
}
