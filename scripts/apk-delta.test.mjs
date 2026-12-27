import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { gzipSync } from 'node:zlib';
import {
  applyDelta,
  createDelta,
  OP_COPY,
  OP_EOF,
  PATCH_MAGIC,
  PATCH_VERSION,
  shouldPublishPatch,
} from './apk-delta.mjs';

function sha256(buf) {
  return createHash('sha256').update(buf).digest('hex');
}

function seededRandomBytes(len, seedStart = 123456789) {
  const buf = Buffer.allocUnsafe(len);
  let s = seedStart >>> 0;
  for (let i = 0; i < len; i++) {
    s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
    buf[i] = (s >>> 24) & 0xff;
  }
  return buf;
}

test('createDelta and applyDelta reproduce identical files with tiny patch', () => {
  const base = seededRandomBytes(512 * 1024, 11);
  const { patchBuf, stats } = createDelta(base, base);
  const rebuilt = applyDelta(base, patchBuf, base.length);
  assert.equal(sha256(rebuilt), sha256(base));
  assert.ok(patchBuf.length < 256, `expected tiny patch, got ${patchBuf.length} bytes`);
  assert.equal(stats.literalBytes, 0);
  assert.equal(stats.copiedBytes, base.length);
});

test('createDelta handles shifted large binary assets and small code edits', () => {
  // Simulate 4 MB unchanged uncompressible audio + 128 KB edited dex/signature shifted by 37 bytes.
  const audio1 = seededRandomBytes(2 * 1024 * 1024, 42);
  const audio2 = seededRandomBytes(2 * 1024 * 1024, 99);
  const oldCode = seededRandomBytes(128 * 1024, 7);
  const newCode = seededRandomBytes(128 * 1024 + 37, 8);
  const oldTail = Buffer.from('OLD-SIG-BLOCK-1234');
  const newTail = Buffer.from('NEW-SIG-BLOCK-567890');

  const oldApk = Buffer.concat([oldCode, audio1, audio2, oldTail]);
  const newApk = Buffer.concat([newCode, audio1, audio2, newTail]);

  const { patchBuf, stats } = createDelta(oldApk, newApk);
  const rebuilt = applyDelta(oldApk, patchBuf, newApk.length);

  assert.equal(rebuilt.length, newApk.length);
  assert.equal(sha256(rebuilt), sha256(newApk));
  assert.ok(
    stats.ratio < 0.08,
    `expected patch under 8% of full APK, got ${(stats.ratio * 100).toFixed(2)}% (${patchBuf.length} / ${newApk.length})`
  );
  assert.equal(shouldPublishPatch(patchBuf.length, newApk.length), true);
});

test('createDelta handles empty and tiny inputs', () => {
  const empty = Buffer.alloc(0);
  const tiny = Buffer.from('hello world');

  assert.deepEqual(applyDelta(empty, createDelta(empty, empty).patchBuf, 0), empty);
  assert.deepEqual(applyDelta(empty, createDelta(empty, tiny).patchBuf, tiny.length), tiny);
  assert.deepEqual(applyDelta(tiny, createDelta(tiny, empty).patchBuf, 0), empty);
  assert.deepEqual(applyDelta(tiny, createDelta(tiny, tiny).patchBuf, tiny.length), tiny);
});

test('applyDelta rejects corrupt headers, out-of-bounds copy, and output size mismatch', () => {
  const base = Buffer.from('0123456789abcdef'.repeat(8));

  const badMagic = gzipSync(Buffer.from('NOPE\x01\x00\x00\x00\x00\x00\x00\x00\x00\x00'));
  assert.throws(() => applyDelta(base, badMagic), /patch_bad_magic/);

  // Craft a COPY that reads past base.length
  const oob = Buffer.alloc(13 + 13 + 1);
  PATCH_MAGIC.copy(oob, 0);
  oob[4] = PATCH_VERSION;
  oob.writeBigUInt64BE(BigInt(200), 5);
  oob[13] = OP_COPY;
  oob.writeBigUInt64BE(BigInt(100), 14);
  oob.writeUInt32BE(200, 22);
  oob[26] = OP_EOF;
  assert.throws(() => applyDelta(base, gzipSync(oob), 200), /patch_copy_out_of_bounds/);

  const valid = createDelta(base, base).patchBuf;
  assert.throws(() => applyDelta(base, valid, base.length + 1), /patch_output_size_mismatch/);
});

test('shouldPublishPatch skips patches >= 80% of full APK size', () => {
  assert.equal(shouldPublishPatch(2_000_000, 59_000_000), true);
  assert.equal(shouldPublishPatch(47_000_000, 59_000_000), true);
  assert.equal(shouldPublishPatch(48_000_000, 59_000_000), false);
  assert.equal(shouldPublishPatch(60_000_000, 59_000_000), false);
  assert.equal(shouldPublishPatch(0, 59_000_000), false);
});
