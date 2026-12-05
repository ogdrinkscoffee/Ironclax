import test from 'node:test';
import assert from 'node:assert/strict';
import { evaluateSimulatorVersionReset } from './stateReset';

test('fresh visitor does not trigger reset and records current version', () => {
  assert.deepEqual(
    evaluateSimulatorVersionReset({
      storedVersion: null,
      currentVersion: '1.4.5',
      hasStoredSimulatorState: false,
    }),
    { shouldResetKioskState: false, nextVersionMarker: '1.4.5' },
  );
});

test('version upgrade preserves cached kiosk simulator state and updates version marker', () => {
  assert.deepEqual(
    evaluateSimulatorVersionReset({
      storedVersion: '1.4.1',
      currentVersion: '1.4.5',
      hasStoredSimulatorState: true,
    }),
    { shouldResetKioskState: false, nextVersionMarker: '1.4.5' },
  );
});

test('legacy untracked simulator cache preserves state and records current version', () => {
  assert.deepEqual(
    evaluateSimulatorVersionReset({
      storedVersion: null,
      currentVersion: '1.4.5',
      hasStoredSimulatorState: true,
    }),
    { shouldResetKioskState: false, nextVersionMarker: '1.4.5' },
  );
});

test('matching version leaves current kiosk simulator state intact', () => {
  assert.deepEqual(
    evaluateSimulatorVersionReset({
      storedVersion: '1.4.5',
      currentVersion: '1.4.5',
      hasStoredSimulatorState: true,
    }),
    { shouldResetKioskState: false, nextVersionMarker: '1.4.5' },
  );
});
