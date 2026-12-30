import assert from 'node:assert/strict';
import test from 'node:test';

/**
 * Security Verification Suite for Ironclax OS Dirty Dozen Payloads.
 * Evaluates structural invariants mirroring firestore.rules against adversarial inputs.
 */

interface MockAuth {
  uid: string;
}

const VALID_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;

function assertDeniedRuleChecks(
  auth: MockAuth | null,
  targetUserId: string,
  docId: string,
  payload: Record<string, unknown>,
  collection: 'user' | 'private' | 'device' | 'selfImprovement'
): boolean {
  if (!auth || !auth.uid) return true;
  if (!VALID_ID_REGEX.test(targetUserId) || !VALID_ID_REGEX.test(docId)) return true;
  if (auth.uid !== targetUserId) return true;
  if (payload.ownerId !== auth.uid) return true;
  if ('isAdmin' in payload || 'role' in payload) return true;

  if (collection === 'device') {
    if (Array.isArray(payload.allowedPackages) && payload.allowedPackages.length > 120) return true;
    if (typeof payload.kioskTitle === 'string' && (payload.kioskTitle.length === 0 || payload.kioskTitle.length > 80)) return true;
    if ('blockedAttemptsToday' in payload && typeof payload.blockedAttemptsToday !== 'number') return true;
    if ('appTimerPolicy' in payload) {
      const tp = payload.appTimerPolicy;
      if (!tp || typeof tp !== 'object' || Array.isArray(tp)) return true;
      if (Object.keys(tp as Record<string, unknown>).length > 8) return true;
    }
    const mapLimits: Array<[string, number]> = [
      ['allowedSchedulePolicy', 8],
      ['blockScreenPolicy', 12],
      ['focusProfilesPolicy', 10],
      ['shieldSuitePolicy', 16],
    ];
    for (const [key, maxKeys] of mapLimits) {
      if (key in payload) {
        const val = payload[key];
        if (!val || typeof val !== 'object' || Array.isArray(val)) return true;
        if (Object.keys(val as Record<string, unknown>).length > maxKeys) return true;
      }
    }
  }

  if (collection === 'selfImprovement') {
    if (typeof payload.whyIStarted === 'string' && payload.whyIStarted.length > 2000) return true;
    if ('habits' in payload && !Array.isArray(payload.habits)) return true;
  }

  return false;
}

test('Dirty Dozen adversarial payloads all evaluate to PERMISSION_DENIED', () => {
  const dirtyDozen: Array<{
    name: string;
    auth: MockAuth | null;
    userId: string;
    docId: string;
    collection: 'user' | 'private' | 'device' | 'selfImprovement';
    payload: Record<string, unknown>;
  }> = [
    {
      name: '1. Unauthenticated device write',
      auth: null,
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: { ownerId: 'userA', deviceId: 'pixel8' },
    },
    {
      name: '2. Cross-tenant device read/write attempt',
      auth: { uid: 'userB' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: { ownerId: 'userA', deviceId: 'pixel8' },
    },
    {
      name: '3. Cross-tenant device spoof create',
      auth: { uid: 'userB' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: { ownerId: 'userB', deviceId: 'pixel8' },
    },
    {
      name: '4. OwnerId hijack inside own subcollection',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: { ownerId: 'userB', deviceId: 'pixel8' },
    },
    {
      name: '5. Missing ownerId mutation bypass',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: { deviceId: 'pixel8', kioskTitle: 'Updated' },
    },
    {
      name: '6. Self-assigned privilege shadow field',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'userA',
      collection: 'user',
      payload: { ownerId: 'userA', displayName: 'Omar', isAdmin: true, role: 'superadmin' },
    },
    {
      name: '7. Path traversal / ID poisoning',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: '../admins/evil',
      collection: 'device',
      payload: { ownerId: 'userA', deviceId: '../admins/evil' },
    },
    {
      name: '8. Cross-tenant PII profile access',
      auth: { uid: 'userB' },
      userId: 'userA',
      docId: 'profile',
      collection: 'private',
      payload: { ownerId: 'userA', email: 'victim@example.com' },
    },
    {
      name: '9. Oversized deviceId denial-of-wallet string',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'd'.repeat(200),
      collection: 'device',
      payload: { ownerId: 'userA', deviceId: 'd'.repeat(200) },
    },
    {
      name: '10. Unbounded allowedPackages array exhaustion',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        allowedPackages: Array.from({ length: 200 }, (_, i) => `com.pkg.${i}`),
      },
    },
    {
      name: '11. Oversized whyIStarted exhaustion',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'state',
      collection: 'selfImprovement',
      payload: {
        ownerId: 'userA',
        whyIStarted: 'x'.repeat(5000),
      },
    },
    {
      name: '12. Type confusion on numeric/list fields',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        blockedAttemptsToday: 'not-a-number',
      },
    },
    {
      name: '13. Array injection on appTimerPolicy',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        appTimerPolicy: ['bad'],
      },
    },
    {
      name: '14. Oversized appTimerPolicy map keys',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        appTimerPolicy: {
          k1: 1, k2: 2, k3: 3, k4: 4, k5: 5, k6: 6, k7: 7, k8: 8, k9: 9,
        },
      },
    },
    {
      name: '15. Array injection on focusProfilesPolicy',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        focusProfilesPolicy: ['bad'],
      },
    },
    {
      name: '16. Oversized shieldSuitePolicy map keys',
      auth: { uid: 'userA' },
      userId: 'userA',
      docId: 'pixel8',
      collection: 'device',
      payload: {
        ownerId: 'userA',
        deviceId: 'pixel8',
        shieldSuitePolicy: Object.fromEntries(Array.from({ length: 18 }, (_, i) => [`k${i}`, true])),
      },
    },
  ];

  for (const testCase of dirtyDozen) {
    assert.equal(
      assertDeniedRuleChecks(
        testCase.auth,
        testCase.userId,
        testCase.docId,
        testCase.payload,
        testCase.collection
      ),
      true,
      `Expected PERMISSION_DENIED for ${testCase.name}`
    );
  }
});
