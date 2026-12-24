import assert from 'node:assert/strict';
import test from 'node:test';
import { createInitialKioskState } from './kioskEngine';
import { createInitialSelfImprovementState } from './selfImprovementEngine';
import {
  applyCloudSelfImprovementToLocal,
  buildCloudDeviceDocument,
  buildCloudSelfImprovementDocument,
  normalizeCloudDeviceId,
  parseCloudDeviceDocument,
} from './cloudSyncEngine';

test('normalizeCloudDeviceId enforces Firestore ID regex and length bounds', () => {
  assert.equal(normalizeCloudDeviceId('pixel 8 pro/../../evil'), 'pixel-8-pro-------evil');
  assert.equal(normalizeCloudDeviceId(''), 'web-console');
  assert.equal(normalizeCloudDeviceId('a'.repeat(200)).length, 128);
});

test('buildCloudDeviceDocument excludes shadow/local cooldown fields and respects collection bounds', () => {
  const state = createInitialKioskState();
  const doc = buildCloudDeviceDocument({
    ownerId: 'uid_abc_123',
    state,
    deviceId: 'pixel-9',
    deviceLabel: 'Pixel 9',
    adminPinSalt: '00112233445566778899aabbccddeeff',
    adminPinHash: 'a'.repeat(64),
    nowMs: 1700000000000,
  });

  assert.equal(doc.ownerId, 'uid_abc_123');
  assert.equal(doc.deviceId, 'pixel-9');
  assert.equal('pendingProtectionDisable' in doc, false);
  assert.equal(doc.updatedAtMs, 1700000000000);

  const parsed = parseCloudDeviceDocument(doc as unknown as Record<string, unknown>, 'pixel-9');
  assert.ok(parsed);
  assert.equal(parsed.ownerId, 'uid_abc_123');
  assert.equal(parsed.kioskMode, state.kioskMode);
});

test('buildCloudSelfImprovementDocument round-trips cleanly via applyCloudSelfImprovementToLocal', () => {
  const initial = createInitialSelfImprovementState();
  const payload = buildCloudSelfImprovementDocument({
    ownerId: 'uid_abc_123',
    state: {
      ...initial,
      cleanStreakDays: 14,
      longestCleanStreakDays: 21,
      urgeVictories: 7,
      whyIStarted: 'Reclaim focus & clarity',
    },
    nowMs: 1700000000500,
  });

  assert.equal(payload.ownerId, 'uid_abc_123');
  assert.equal(payload.cleanStreakDays, 14);
  const restored = applyCloudSelfImprovementToLocal(payload as unknown as Record<string, unknown>, initial);
  assert.equal(restored.cleanStreakDays, 14);
  assert.equal(restored.longestCleanStreakDays, 21);
  assert.equal(restored.urgeVictories, 7);
  assert.equal(restored.whyIStarted, 'Reclaim focus & clarity');
});

test('parseCloudDeviceDocument resets pre-epoch release friction and preserves post-epoch choices', () => {
  const preResetRaw = {
    ownerId: 'uid_abc_123',
    releaseMode: 'ironclad',
    coolOffDelayMinutes: 1440,
    partnerCoSignCodeHash: 'b'.repeat(64),
    updatedAtMs: 1_700_000_000_000,
  };
  const preReset = parseCloudDeviceDocument(preResetRaw, 'pixel-9');
  assert.ok(preReset);
  assert.equal(preReset.releaseMode, 'cooldown');
  assert.equal(preReset.coolOffDelayMinutes, 0);
  assert.equal(preReset.partnerCoSignCodeHash, '');

  const postResetRaw = {
    ownerId: 'uid_abc_123',
    releaseMode: 'partner_cosign',
    coolOffDelayMinutes: 720,
    partnerCoSignCodeHash: 'c'.repeat(64),
    updatedAtMs: 1_798_135_200_000 + 60_000,
  };
  const postReset = parseCloudDeviceDocument(postResetRaw, 'pixel-9');
  assert.ok(postReset);
  assert.equal(postReset.releaseMode, 'partner_cosign');
  assert.equal(postReset.coolOffDelayMinutes, 720);
  assert.equal(postReset.partnerCoSignCodeHash, 'c'.repeat(64));
});
