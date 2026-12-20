import test from 'node:test';
import assert from 'node:assert/strict';
import { buildQrMatrix } from './qrCode';

test('buildQrMatrix rejects empty payload', () => {
  assert.throws(() => buildQrMatrix('   '), /empty/i);
});

test('buildQrMatrix generates a valid scannable QR matrix with finder patterns and quiet zone', () => {
  const url = 'https://ironclax-os.freecode.page/#enroll=pixel-8&uid=abc123';
  const qr = buildQrMatrix(url, 4);

  // Standard QR version sizes follow 17 + 4 * version (v1 = 21, v2 = 25, ...)
  assert.ok(qr.moduleCount >= 21);
  assert.equal((qr.moduleCount - 17) % 4, 0);
  assert.equal(qr.viewBoxSize, qr.moduleCount + 8);
  assert.equal(qr.modules.length, qr.moduleCount);
  assert.equal(qr.modules[0].length, qr.moduleCount);

  // Top-left 7x7 finder pattern corners are dark and inner ring center is dark
  assert.equal(qr.modules[0][0], true);
  assert.equal(qr.modules[0][6], true);
  assert.equal(qr.modules[6][0], true);
  assert.equal(qr.modules[6][6], true);
  assert.equal(qr.modules[3][3], true);
  assert.equal(qr.modules[1][1], false);

  // Top-right and bottom-left finder centers
  const last = qr.moduleCount - 1;
  assert.equal(qr.modules[0][last], true);
  assert.equal(qr.modules[last][0], true);

  // Compact single-path SVG data contains offset coordinates matching quiet zone
  assert.ok(qr.pathData.startsWith('M4,4h1v1h-1z'));
});

test('buildQrMatrix output is deterministic and varies with payload', () => {
  const a1 = buildQrMatrix('ironclax://device-a', 2);
  const a2 = buildQrMatrix('ironclax://device-a', 2);
  const b = buildQrMatrix('ironclax://device-b', 2);

  assert.equal(a1.pathData, a2.pathData);
  assert.notEqual(a1.pathData, b.pathData);
});
