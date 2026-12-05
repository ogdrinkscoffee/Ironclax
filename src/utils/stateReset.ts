export interface SimulatorResetCheck {
  shouldResetKioskState: boolean;
  nextVersionMarker: string;
}

/**
 * Advances the stored web app version marker without wiping saved kiosk simulator
 * configuration or personal self-improvement data across updates.
 */
export function evaluateSimulatorVersionReset(params: {
  storedVersion: string | null;
  currentVersion: string;
  hasStoredSimulatorState: boolean;
}): SimulatorResetCheck {
  const { currentVersion } = params;
  return {
    shouldResetKioskState: false,
    nextVersionMarker: currentVersion,
  };
}
