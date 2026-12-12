import test from 'node:test';
import assert from 'node:assert/strict';
import { computeMobilePopoverPosition } from './popoverPosition';

test('centers under mid-header mobile trigger without clipping off left edge', () => {
  const pos = computeMobilePopoverPosition({
    triggerRect: { left: 155, right: 191, bottom: 50, width: 36 },
    viewportWidth: 390,
  });

  assert.equal(pos.width, 288);
  assert.equal(pos.top, 58);
  assert.ok(pos.left >= 12, `expected left >= 12, got ${pos.left}`);
  assert.ok(pos.left + pos.width <= 390 - 12, `expected right <= 378, got ${pos.left + pos.width}`);
  assert.equal(pos.left, 29);
});

test('clamps right-side mobile triggers inside right viewport margin', () => {
  const pos = computeMobilePopoverPosition({
    triggerRect: { left: 330, right: 366, bottom: 52, width: 36 },
    viewportWidth: 390,
  });

  assert.equal(pos.width, 288);
  assert.equal(pos.left, 390 - 288 - 12);
});

test('clamps left-side triggers inside left viewport margin', () => {
  const pos = computeMobilePopoverPosition({
    triggerRect: { left: 8, right: 44, bottom: 48, width: 36 },
    viewportWidth: 390,
  });

  assert.equal(pos.width, 288);
  assert.equal(pos.left, 12);
});

test('shrinks popover width cleanly on ultra-narrow viewports', () => {
  const pos = computeMobilePopoverPosition({
    triggerRect: { left: 120, right: 156, bottom: 50, width: 36 },
    viewportWidth: 300,
  });

  assert.equal(pos.width, 276);
  assert.equal(pos.left, 12);
  assert.equal(pos.left + pos.width, 288);
});
