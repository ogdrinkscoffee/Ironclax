import assert from 'node:assert/strict';
import test from 'node:test';
import {
  DEVICE_OWNER_ADB_COMMAND,
  TUTORIAL_ADB_STEPS,
  TUTORIAL_COOLDOWN_OPTIONS,
  TUTORIAL_SHIELD_ITEMS,
  WORKSPACE_TUTORIAL_STEPS,
  WORKSPACE_TUTORIAL_STORAGE_PREFIX,
  buildTutorialStorageKey,
  clampTutorialStep,
  computeCompletionPercent,
  computeTutorialProgressPercent,
  hasSeenWorkspaceTutorial,
  markWorkspaceTutorialSeen,
  resetWorkspaceTutorialSeen,
  shouldAutoShowWorkspaceTutorial,
  shouldMarkTutorialCompleted,
} from './workspaceTutorial.ts';

function createMemoryStorage() {
  const map = new Map<string, string>();
  return {
    getItem: (k: string) => map.get(k) ?? null,
    setItem: (k: string, v: string) => {
      map.set(k, v);
    },
    removeItem: (k: string) => {
      map.delete(k);
    },
  };
}

test('buildTutorialStorageKey scopes safely per user id', () => {
  assert.equal(buildTutorialStorageKey(null), WORKSPACE_TUTORIAL_STORAGE_PREFIX);
  assert.equal(buildTutorialStorageKey(''), WORKSPACE_TUTORIAL_STORAGE_PREFIX);
  assert.equal(
    buildTutorialStorageKey('user_123-abc'),
    `${WORKSPACE_TUTORIAL_STORAGE_PREFIX}:user_123-abc`
  );
  assert.equal(
    buildTutorialStorageKey('user/../bad$id'),
    `${WORKSPACE_TUTORIAL_STORAGE_PREFIX}:userbadid`
  );
});

test('workspace tutorial persistence shows strictly once per user', () => {
  const storage = createMemoryStorage();
  assert.equal(hasSeenWorkspaceTutorial(storage, 'u1'), false);
  assert.equal(
    shouldAutoShowWorkspaceTutorial({
      isSignedIn: true,
      alreadySeen: hasSeenWorkspaceTutorial(storage, 'u1'),
    }),
    true
  );

  markWorkspaceTutorialSeen(storage, 'u1');
  assert.equal(hasSeenWorkspaceTutorial(storage, 'u1'), true);
  assert.equal(
    shouldAutoShowWorkspaceTutorial({
      isSignedIn: true,
      alreadySeen: hasSeenWorkspaceTutorial(storage, 'u1'),
    }),
    false
  );
  assert.equal(hasSeenWorkspaceTutorial(storage, 'u2'), false);

  resetWorkspaceTutorialSeen(storage, 'u1');
  assert.equal(hasSeenWorkspaceTutorial(storage, 'u1'), false);
});

test('regenerated v2 tutorial appears again for users who only completed v1 and only marks done on finish', () => {
  const storage = createMemoryStorage();
  storage.setItem('kioskos_workspace_tutorial_seen_v1:u1', '1');
  assert.equal(WORKSPACE_TUTORIAL_STORAGE_PREFIX, 'kioskos_workspace_tutorial_completed_v2');
  assert.equal(hasSeenWorkspaceTutorial(storage, 'u1'), false);
  assert.equal(shouldMarkTutorialCompleted('dismiss'), false);
  assert.equal(shouldMarkTutorialCompleted('skip'), false);
  assert.equal(shouldMarkTutorialCompleted('complete'), true);
});

test('shouldAutoShowWorkspaceTutorial stays closed when signed out or auth not ready', () => {
  assert.equal(shouldAutoShowWorkspaceTutorial({ isSignedIn: false, alreadySeen: false }), false);
  assert.equal(
    shouldAutoShowWorkspaceTutorial({ isSignedIn: true, alreadySeen: false, authReady: false }),
    false
  );
  assert.equal(shouldAutoShowWorkspaceTutorial({ isSignedIn: true, alreadySeen: true }), false);
});

test('tutorial helpers compute progress percentages and clamp bounds safely', () => {
  const broken = {
    getItem: () => {
      throw new Error('blocked');
    },
    setItem: () => {
      throw new Error('blocked');
    },
    removeItem: () => {
      throw new Error('blocked');
    },
  };
  assert.equal(hasSeenWorkspaceTutorial(broken, 'u1'), false);
  assert.doesNotThrow(() => markWorkspaceTutorialSeen(broken, 'u1'));
  assert.doesNotThrow(() => resetWorkspaceTutorialSeen(broken, 'u1'));

  assert.equal(clampTutorialStep(-5), 0);
  assert.equal(clampTutorialStep(99), WORKSPACE_TUTORIAL_STEPS.length - 1);
  assert.equal(clampTutorialStep(Number.NaN), 0);
  assert.equal(clampTutorialStep(2.9), 2);

  assert.equal(computeTutorialProgressPercent(0, 5), 20);
  assert.equal(computeTutorialProgressPercent(2, 5), 60);
  assert.equal(computeTutorialProgressPercent(4, 5), 100);
  assert.equal(computeTutorialProgressPercent(0, 0), 0);

  assert.equal(computeCompletionPercent(0, 3), 0);
  assert.equal(computeCompletionPercent(2, 4), 50);
  assert.equal(computeCompletionPercent(9, 4), 100);
  assert.equal(computeCompletionPercent(1, 0), 0);
});

test('interactive tutorial step metadata and ADB command are valid', () => {
  const ids = new Set(WORKSPACE_TUTORIAL_STEPS.map((s) => s.id));
  assert.equal(ids.size, WORKSPACE_TUTORIAL_STEPS.length);
  assert.equal(WORKSPACE_TUTORIAL_STEPS.length, 5);
  for (const step of WORKSPACE_TUTORIAL_STEPS) {
    assert.ok(step.chapterNumber.length === 2);
    assert.ok(step.title.length > 0);
    assert.ok(step.summary.length > 0);
    assert.ok(step.mechanism.length > 0);
    assert.ok(step.outcome.length > 0);
    assert.ok(step.highlights.length >= 3);
  }
  assert.equal(TUTORIAL_SHIELD_ITEMS.length, 4);
  assert.equal(TUTORIAL_COOLDOWN_OPTIONS.length, 3);
  assert.ok(DEVICE_OWNER_ADB_COMMAND.includes('com.slopstead.ironclax'));
  assert.ok(TUTORIAL_ADB_STEPS.ladb.steps.length === 3);
  assert.ok(TUTORIAL_ADB_STEPS.shizuku.steps.length === 3);
  assert.ok(TUTORIAL_ADB_STEPS.usb.steps.length === 3);
});
