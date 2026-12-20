import assert from 'node:assert/strict';
import test from 'node:test';
import {
  SKELETON_DELAY_MS,
  shouldAnimateSkeleton,
  shouldShowSkeleton,
} from './skeletonDelay';

test('shouldShowSkeleton returns false when not loading', () => {
  assert.equal(shouldShowSkeleton({ loading: false, elapsedMs: 500 }), false);
});

test('shouldShowSkeleton suppresses flicker before delay threshold', () => {
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: 0 }), false);
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: SKELETON_DELAY_MS - 1 }), false);
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: SKELETON_DELAY_MS }), true);
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: 420 }), true);
});

test('shouldShowSkeleton respects custom delayMs and clamps negatives', () => {
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: 0, delayMs: 0 }), true);
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: 0, delayMs: -50 }), true);
  assert.equal(shouldShowSkeleton({ loading: true, elapsedMs: 120, delayMs: 200 }), false);
});

test('shouldAnimateSkeleton freezes under Low Battery Mode or reduced motion', () => {
  assert.equal(shouldAnimateSkeleton({ isLowBattery: false, prefersReducedMotion: false }), true);
  assert.equal(shouldAnimateSkeleton({ isLowBattery: true, prefersReducedMotion: false }), false);
  assert.equal(shouldAnimateSkeleton({ isLowBattery: false, prefersReducedMotion: true }), false);
  assert.equal(shouldAnimateSkeleton({ isLowBattery: true, prefersReducedMotion: true }), false);
});
