import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizePowerModePreference, resolvePowerMode } from './powerMode';

test('normalizePowerModePreference defaults invalid values to auto', () => {
  assert.equal(normalizePowerModePreference('off'), 'off');
  assert.equal(normalizePowerModePreference('on'), 'on');
  assert.equal(normalizePowerModePreference('auto'), 'auto');
  assert.equal(normalizePowerModePreference('unknown'), 'auto');
  assert.equal(normalizePowerModePreference(null), 'auto');
});

test('manual overrides win regardless of battery or OS signals', () => {
  const forcedOn = resolvePowerMode({
    preference: 'on',
    batteryLevel: 1,
    charging: true,
    osPowerSave: false,
  });
  assert.equal(forcedOn.effective, 'low');
  assert.equal(forcedOn.reason, 'manual_on');

  const forcedOff = resolvePowerMode({
    preference: 'off',
    batteryLevel: 0.05,
    charging: false,
    osPowerSave: true,
    saveData: true,
  });
  assert.equal(forcedOff.effective, 'normal');
  assert.equal(forcedOff.reason, 'manual_off');
});

test('auto engages on unplugged battery <= 20% and stays normal when charging or > 20%', () => {
  const lowUnplugged = resolvePowerMode({
    preference: 'auto',
    batteryLevel: 0.2,
    charging: false,
  });
  assert.equal(lowUnplugged.effective, 'low');
  assert.equal(lowUnplugged.reason, 'low_battery');

  const lowCharging = resolvePowerMode({
    preference: 'auto',
    batteryLevel: 0.12,
    charging: true,
  });
  assert.equal(lowCharging.effective, 'normal');
  assert.equal(lowCharging.reason, 'normal');

  const healthyUnplugged = resolvePowerMode({
    preference: 'auto',
    batteryLevel: 0.21,
    charging: false,
  });
  assert.equal(healthyUnplugged.effective, 'normal');
  assert.equal(healthyUnplugged.reason, 'normal');
});

test('auto engages on OS power save or save-data signals even without Battery API', () => {
  const fromOs = resolvePowerMode({
    preference: 'auto',
    osPowerSave: true,
    batteryLevel: null,
    charging: null,
  });
  assert.equal(fromOs.effective, 'low');
  assert.equal(fromOs.reason, 'os_power_save');

  const fromSaveData = resolvePowerMode({
    preference: 'auto',
    saveData: true,
  });
  assert.equal(fromSaveData.effective, 'low');
  assert.equal(fromSaveData.reason, 'os_power_save');

  const unknownBattery = resolvePowerMode({
    preference: 'auto',
    batteryLevel: null,
    charging: null,
  });
  assert.equal(unknownBattery.effective, 'normal');
});
