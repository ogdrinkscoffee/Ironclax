import test from 'node:test';
import assert from 'node:assert/strict';

function calculateEaseOutProgress(start: number, target: number, progress: number): number {
  const clamped = Math.max(0, Math.min(1, progress));
  const easeOut = 1 - Math.pow(1 - clamped, 3);
  return Math.round(start + (target - start) * easeOut);
}

test('easeOutCubic calculation starts at initial value and ends at target', () => {
  assert.equal(calculateEaseOutProgress(0, 100, 0), 0);
  assert.equal(calculateEaseOutProgress(0, 100, 1), 100);
  assert.equal(calculateEaseOutProgress(5, 5, 0.5), 5);
});

test('easeOutCubic produces front-loaded deceleration progression', () => {
  const halfway = calculateEaseOutProgress(0, 100, 0.5);
  // With cubic deceleration, 50% time elapsed should reach ~88% of target
  assert.equal(halfway, 88);
  assert.ok(halfway > 50, 'Deceleration curve should progress more than 50% by halfway mark');
});

test('easeOutCubic handles non-zero start values during update cycles', () => {
  const current = calculateEaseOutProgress(10, 15, 0.5);
  assert.equal(current, 14); // 10 + 5 * 0.875 = 14.375 -> rounded to 14
  assert.equal(calculateEaseOutProgress(10, 15, 1), 15);
});
