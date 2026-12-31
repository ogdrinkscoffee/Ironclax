import assert from 'node:assert/strict';
import test from 'node:test';
import { createInitialKioskState } from './kioskEngine';
import { createInitialSelfImprovementState } from './selfImprovementEngine';
import {
  applyCloudDeviceToKioskState,
  applyCloudSelfImprovementToLocal,
  buildCloudDeviceDocument,
  buildCloudSelfImprovementDocument,
  buildRemoteDevicePolicyPatch,
  buildSelfImprovementSyncSignature,
  normalizeCloudDeviceId,
  parseCloudDeviceDocument,
  shouldApplyRemoteSelfImprovement,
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

test('applyCloudSelfImprovementToLocal normalizes partial/double-escaped notes and preserves >16KB notes cleanly', () => {
  const initial = createInitialSelfImprovementState();
  const longParagraph = `<p>${'Focus '.repeat(3500)}</p>`;
  const payload = buildCloudSelfImprovementDocument({
    ownerId: 'uid_abc',
    state: {
      ...initial,
      notes: [
        {
          id: 'note-long',
          title: 'Long Routine',
          notebook: 'Diary',
          fontFamily: 'sans',
          fontSize: 'base',
          htmlContent: longParagraph,
          pinned: true,
          updatedAt: '2026-12-25',
        },
      ],
    },
    nowMs: 1_800_000_000_000,
  });

  assert.ok(payload.notes[0].htmlContent.length > 16_000);
  assert.ok(payload.notes[0].htmlContent.endsWith('</p>'));

  const corruptedCloud = {
    notes: [
      { id: 'broken-1' }, // missing htmlContent, title, etc.
      {
        id: 'corrupted-entities',
        title: 'Routine: Friday',
        htmlContent: '<p>Wake Up &amp;nbsp;Masjid &amp;amp; Commute</p>',
      },
    ],
  };

  const restored = applyCloudSelfImprovementToLocal(corruptedCloud, initial);
  assert.equal(restored.notes.length, 2);
  assert.equal(restored.notes[0].title, 'Untitled Entry');
  assert.equal(restored.notes[0].htmlContent, '');
  assert.equal(restored.notes[1].htmlContent, '<p>Wake Up &nbsp;Masjid &amp; Commute</p>');
});

test('shouldApplyRemoteSelfImprovement hydrates fresh loads from web_simulator without overwriting unsynced newer edits', () => {
  const initial = createInitialSelfImprovementState();
  const edited = { ...initial, whyIStarted: 'Stay steady daily' };
  const sigA = buildSelfImprovementSyncSignature('uid_1', initial);
  const sigB = buildSelfImprovementSyncSignature('uid_1', edited);

  // Fresh browser (localUpdatedAtMs = 0, lastSyncedCloudUpdatedAtMs = 0) accepts remote change
  assert.equal(
    shouldApplyRemoteSelfImprovement({
      remoteUpdatedAtMs: 5000,
      localUpdatedAtMs: 0,
      lastSyncedCloudUpdatedAtMs: 0,
      lastPushedUpdatedAtMs: 0,
      remoteSignature: sigB,
      localSignature: sigA,
    }),
    true
  );

  // Self echo is ignored
  assert.equal(
    shouldApplyRemoteSelfImprovement({
      remoteUpdatedAtMs: 5000,
      localUpdatedAtMs: 5000,
      lastSyncedCloudUpdatedAtMs: 5000,
      lastPushedUpdatedAtMs: 5000,
      remoteSignature: sigB,
      localSignature: sigA,
    }),
    false
  );

  // Newer unsynced local edit wins over stale cloud
  assert.equal(
    shouldApplyRemoteSelfImprovement({
      remoteUpdatedAtMs: 5000,
      localUpdatedAtMs: 7000,
      lastSyncedCloudUpdatedAtMs: 4000,
      lastPushedUpdatedAtMs: 0,
      remoteSignature: sigB,
      localSignature: sigA,
    }),
    false
  );

  // Newer remote edit wins over older local edit
  assert.equal(
    shouldApplyRemoteSelfImprovement({
      remoteUpdatedAtMs: 8000,
      localUpdatedAtMs: 7000,
      lastSyncedCloudUpdatedAtMs: 4000,
      lastPushedUpdatedAtMs: 0,
      remoteSignature: sigB,
      localSignature: sigA,
    }),
    true
  );
});

test('applyCloudDeviceToKioskState and buildRemoteDevicePolicyPatch correctly sync policies', () => {
  const base = createInitialKioskState();
  const existingDevice = buildCloudDeviceDocument({
    ownerId: 'uid_test_owner',
    state: base,
    deviceId: 'android_tablet_1',
    deviceLabel: 'Galaxy Tab Active 5',
    adminPinSalt: '00112233445566778899aabbccddeeff',
    adminPinHash: 'b'.repeat(64),
    source: 'mobile_app',
    nowMs: 1700000000000,
  });

  const modifiedKioskState = {
    ...base,
    kioskMode: 'single_app' as const,
    singleAppPackage: 'org.chromium.chrome',
    allowedDomains: ['example.com', 'wikipedia.org'],
    hardwareLocks: {
      ...base.hardwareLocks,
      statusBarDisabled: true,
      cameraDisabled: true,
    },
  };

  const patch = buildRemoteDevicePolicyPatch({
    state: modifiedKioskState,
    existingDevice,
    source: 'pc_web',
    nowMs: 1700000005000,
  });

  assert.equal(patch.ownerId, 'uid_test_owner');
  assert.equal(patch.deviceId, 'android_tablet_1');
  assert.equal(patch.lastModifiedBy, 'pc_web');
  assert.equal(patch.kioskMode, 'single_app');
  assert.equal(patch.singleAppPackage, 'org.chromium.chrome');
  assert.deepEqual(patch.allowedDomains, ['example.com', 'wikipedia.org']);
  assert.equal(patch.hardwareLocks.statusBarDisabled, true);
  assert.equal(patch.hardwareLocks.cameraDisabled, true);
  assert.equal(patch.updatedAtMs, 1700000005000);

  const appliedState = applyCloudDeviceToKioskState(patch, base);
  assert.equal(appliedState.kioskMode, 'single_app');
  assert.equal(appliedState.singleAppPackage, 'org.chromium.chrome');
  assert.deepEqual(appliedState.allowedDomains, ['example.com', 'wikipedia.org']);
  assert.equal(appliedState.hardwareLocks.statusBarDisabled, true);
  assert.equal(appliedState.hardwareLocks.cameraDisabled, true);
});

