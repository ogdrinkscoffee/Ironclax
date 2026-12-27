#!/usr/bin/env node
/**
 * Pure-Node binary delta patch generator & verifier for Ironclax OS APK updates.
 *
 * Format: gzip-compressed "ICXD" v1 stream:
 *   Header (13 bytes):
 *     [0..3]  ASCII magic "ICXD"
 *     [4]     Format version (0x01)
 *     [5..12] Expected output length (uint64 big-endian)
 *   Instructions (repeated until EOF):
 *     0x00                                    EOF
 *     0x01 <offset:u64be> <length:u32be>      COPY from base APK
 *     0x02 <length:u32be> <bytes...>          LITERAL bytes
 *
 * Guarantees bit-for-bit identical reconstruction of signed APKs (preserving zipalign
 * padding and APK v2/v3 signing blocks) using only built-in Node.js zlib and Android's
 * built-in GZIPInputStream — zero native libraries or extra dependencies.
 */
import { createHash } from 'node:crypto';
import {
  existsSync,
  mkdirSync,
  readdirSync,
  readFileSync,
  statSync,
  writeFileSync,
} from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { gunzipSync, gzipSync } from 'node:zlib';

export const PATCH_MAGIC = Buffer.from('ICXD', 'ascii');
export const PATCH_VERSION = 1;
export const OP_EOF = 0;
export const OP_COPY = 1;
export const OP_LITERAL = 2;

const WINDOW_SIZE = 64;
const HASH_BITS = 21; // 2,097,152 buckets (~8 MB Int32Array)
const HASH_SIZE = 1 << HASH_BITS;
const HASH_MASK = HASH_SIZE - 1;
const HASH_BASE = 257;
const MAX_LITERAL_CHUNK = 1 * 1024 * 1024; // 1 MB per LITERAL record
const MAX_PATCH_LITERAL_ALLOWED = 8 * 1024 * 1024; // 8 MB hard limit per LITERAL record
const MAX_COPY_RECORD = 0xffffffff;
const DEFAULT_MAX_RATIO = 0.8; // Skip patches that are >= 80% of the full APK size

// Precompute HASH_BASE^(WINDOW_SIZE - 1) mod 2^32 for O(1) rolling hash updates.
let HASH_BASE_POW = 1;
for (let i = 0; i < WINDOW_SIZE - 1; i++) {
  HASH_BASE_POW = Math.imul(HASH_BASE_POW, HASH_BASE) >>> 0;
}

function sha256Hex(buf) {
  return createHash('sha256').update(buf).digest('hex');
}

function rollingHashAt(buf, offset) {
  let h = 0;
  const end = offset + WINDOW_SIZE;
  for (let i = offset; i < end; i++) {
    h = (Math.imul(h, HASH_BASE) + buf[i]) >>> 0;
  }
  return h;
}

function bytesEqualAt(a, aOff, b, bOff, len) {
  for (let i = 0; i < len; i++) {
    if (a[aOff + i] !== b[bOff + i]) return false;
  }
  return true;
}

/**
 * Indexes WINDOW_SIZE-byte anchors across `baseBuf` at fixed stride `WINDOW_SIZE`.
 * Because we roll the hash byte-by-byte over `targetBuf`, any matching run in `targetBuf`
 * of length >= 2*WINDOW_SIZE - 1 is guaranteed to hit an indexed anchor even if shifted
 * by an arbitrary number of bytes.
 */
function buildBaseIndex(baseBuf) {
  const table = new Int32Array(HASH_SIZE);
  table.fill(-1);
  if (baseBuf.length < WINDOW_SIZE) {
    return table;
  }
  const limit = baseBuf.length - WINDOW_SIZE;
  for (let pos = 0; pos <= limit; pos += WINDOW_SIZE) {
    const h = rollingHashAt(baseBuf, pos) & HASH_MASK;
    table[h] = pos;
  }
  return table;
}

/**
 * Generates a gzip-compressed ICXD v1 binary patch transforming `oldBuf` into `newBuf`.
 */
export function createDelta(oldBuf, newBuf, options = {}) {
  const oldBytes = Buffer.isBuffer(oldBuf) ? oldBuf : Buffer.from(oldBuf);
  const newBytes = Buffer.isBuffer(newBuf) ? newBuf : Buffer.from(newBuf);
  const gzipLevel = options.gzipLevel ?? 9;

  const chunks = [];
  const header = Buffer.alloc(13);
  PATCH_MAGIC.copy(header, 0);
  header[4] = PATCH_VERSION;
  header.writeBigUInt64BE(BigInt(newBytes.length), 5);
  chunks.push(header);

  let copyOps = 0;
  let copiedBytes = 0;
  let literalOps = 0;
  let literalBytes = 0;

  const flushLiteral = (start, end) => {
    let cursor = start;
    while (cursor < end) {
      const len = Math.min(MAX_LITERAL_CHUNK, end - cursor);
      const op = Buffer.alloc(5);
      op[0] = OP_LITERAL;
      op.writeUInt32BE(len, 1);
      chunks.push(op);
      chunks.push(newBytes.subarray(cursor, cursor + len));
      literalOps += 1;
      literalBytes += len;
      cursor += len;
    }
  };

  const emitCopy = (offset, length) => {
    let off = offset;
    let remaining = length;
    while (remaining > 0) {
      const len = Math.min(MAX_COPY_RECORD, remaining);
      const op = Buffer.alloc(13);
      op[0] = OP_COPY;
      op.writeBigUInt64BE(BigInt(off), 1);
      op.writeUInt32BE(len, 9);
      chunks.push(op);
      copyOps += 1;
      copiedBytes += len;
      off += len;
      remaining -= len;
    }
  };

  if (oldBytes.length >= WINDOW_SIZE && newBytes.length >= WINDOW_SIZE) {
    const table = buildBaseIndex(oldBytes);
    const limit = newBytes.length - WINDOW_SIZE;

    let pos = 0;
    let litStart = 0;
    let hash = rollingHashAt(newBytes, 0);
    let hashPos = 0;

    while (pos <= limit) {
      if (hashPos !== pos) {
        hash = rollingHashAt(newBytes, pos);
        hashPos = pos;
      }

      const candidate = table[hash & HASH_MASK];
      if (candidate !== -1 && bytesEqualAt(oldBytes, candidate, newBytes, pos, WINDOW_SIZE)) {
        // Extend match backwards into the un-flushed literal span to recover exact boundaries.
        let matchOld = candidate;
        let matchNew = pos;
        while (matchOld > 0 && matchNew > litStart && oldBytes[matchOld - 1] === newBytes[matchNew - 1]) {
          matchOld -= 1;
          matchNew -= 1;
        }

        // Extend match forwards as far as bytes remain identical.
        let matchLen = pos - matchNew + WINDOW_SIZE;
        while (
          matchOld + matchLen < oldBytes.length &&
          matchNew + matchLen < newBytes.length &&
          oldBytes[matchOld + matchLen] === newBytes[matchNew + matchLen]
        ) {
          matchLen += 1;
        }

        if (matchNew > litStart) {
          flushLiteral(litStart, matchNew);
        }
        emitCopy(matchOld, matchLen);
        pos = matchNew + matchLen;
        litStart = pos;
        if (pos <= limit) {
          hash = rollingHashAt(newBytes, pos);
          hashPos = pos;
        }
        continue;
      }

      if (pos < limit) {
        const outByte = newBytes[pos];
        const inByte = newBytes[pos + WINDOW_SIZE];
        const dropped = Math.imul(outByte, HASH_BASE_POW) >>> 0;
        hash = (Math.imul((hash - dropped) >>> 0, HASH_BASE) + inByte) >>> 0;
        hashPos = pos + 1;
      }
      pos += 1;
    }

    if (litStart < newBytes.length) {
      flushLiteral(litStart, newBytes.length);
    }
  } else if (newBytes.length > 0) {
    flushLiteral(0, newBytes.length);
  }

  chunks.push(Buffer.from([OP_EOF]));
  const rawPatch = Buffer.concat(chunks);
  const patchBuf = gzipSync(rawPatch, { level: gzipLevel });

  return {
    patchBuf,
    stats: {
      oldBytes: oldBytes.length,
      newBytes: newBytes.length,
      rawPatchBytes: rawPatch.length,
      patchBytes: patchBuf.length,
      ratio: newBytes.length > 0 ? patchBuf.length / newBytes.length : 1,
      copyOps,
      copiedBytes,
      literalOps,
      literalBytes,
    },
  };
}

/**
 * Applies a gzip-compressed ICXD v1 patch against `oldBuf` with strict bounds checks.
 */
export function applyDelta(oldBuf, patchBuf, maxOutputSize = null) {
  const oldBytes = Buffer.isBuffer(oldBuf) ? oldBuf : Buffer.from(oldBuf);
  const raw = maxOutputSize !== null
    ? gunzipSync(patchBuf, { maxOutputLength: maxOutputSize + 13 + Math.max(1024 * 1024, Math.ceil(maxOutputSize * 0.1)) })
    : gunzipSync(patchBuf);

  if (raw.length < 14) {
    throw new Error('patch_truncated_header');
  }
  if (!raw.subarray(0, 4).equals(PATCH_MAGIC)) {
    throw new Error('patch_bad_magic');
  }
  if (raw[4] !== PATCH_VERSION) {
    throw new Error(`patch_unsupported_version_${raw[4]}`);
  }
  const outputSizeBig = raw.readBigUInt64BE(5);
  if (outputSizeBig > BigInt(Number.MAX_SAFE_INTEGER)) {
    throw new Error('patch_output_overflow');
  }
  const outputSize = Number(outputSizeBig);
  if (maxOutputSize !== null && outputSize !== maxOutputSize) {
    throw new Error(`patch_output_size_mismatch_${outputSize}_vs_${maxOutputSize}`);
  }

  const out = Buffer.allocUnsafe(outputSize);
  let cursor = 13;
  let written = 0;
  let sawEof = false;

  while (cursor < raw.length) {
    const op = raw[cursor++];
    if (op === OP_EOF) {
      sawEof = true;
      break;
    }
    if (op === OP_COPY) {
      if (cursor + 12 > raw.length) throw new Error('patch_truncated_copy');
      const offsetBig = raw.readBigUInt64BE(cursor);
      const length = raw.readUInt32BE(cursor + 8);
      cursor += 12;
      if (length <= 0) throw new Error('patch_invalid_copy_length');
      if (offsetBig > BigInt(oldBytes.length) || offsetBig + BigInt(length) > BigInt(oldBytes.length)) {
        throw new Error('patch_copy_out_of_bounds');
      }
      if (written + length > outputSize) {
        throw new Error('patch_output_exceeded');
      }
      const offset = Number(offsetBig);
      oldBytes.copy(out, written, offset, offset + length);
      written += length;
    } else if (op === OP_LITERAL) {
      if (cursor + 4 > raw.length) throw new Error('patch_truncated_literal_len');
      const length = raw.readUInt32BE(cursor);
      cursor += 4;
      if (length <= 0 || length > MAX_PATCH_LITERAL_ALLOWED) {
        throw new Error('patch_invalid_literal_length');
      }
      if (cursor + length > raw.length) throw new Error('patch_truncated_literal_data');
      if (written + length > outputSize) {
        throw new Error('patch_output_exceeded');
      }
      raw.copy(out, written, cursor, cursor + length);
      cursor += length;
      written += length;
    } else {
      throw new Error(`patch_unknown_opcode_${op}`);
    }
  }

  if (!sawEof) throw new Error('patch_missing_eof');
  if (cursor !== raw.length) throw new Error('patch_trailing_bytes');
  if (written !== outputSize) throw new Error('patch_incomplete_output');
  return out;
}

/**
 * Decides whether a generated patch offers meaningful savings compared to the full APK.
 */
export function shouldPublishPatch(patchBytes, fullApkBytes, maxRatio = DEFAULT_MAX_RATIO) {
  if (patchBytes <= 0 || fullApkBytes <= 0) return false;
  return patchBytes < fullApkBytes * maxRatio;
}

function parseFlag(args, name) {
  const idx = args.indexOf(name);
  if (idx === -1 || idx + 1 >= args.length) return null;
  return args[idx + 1];
}

function buildReleasePatches(args) {
  const newApkPath = parseFlag(args, '--new-apk');
  const newVersionCodeRaw = parseFlag(args, '--new-version-code');
  const feedPath = parseFlag(args, '--feed');
  const prevDir = parseFlag(args, '--prev-dir');
  const outDir = parseFlag(args, '--out-dir');
  const baseUrl = parseFlag(args, '--base-url');
  const maxRatio = Number(parseFlag(args, '--max-ratio') ?? DEFAULT_MAX_RATIO);

  if (!newApkPath || !newVersionCodeRaw || !feedPath || !prevDir || !outDir || !baseUrl) {
    console.error(
      'Usage: node scripts/apk-delta.mjs release-patches --new-apk <path> --new-version-code <n> --feed <latest.json> --prev-dir <dir> --out-dir <dir> --base-url <https://...>'
    );
    process.exit(1);
  }
  if (!baseUrl.startsWith('https://')) {
    console.error('apk-delta: --base-url must start with https://');
    process.exit(1);
  }

  const newVersionCode = Number(newVersionCodeRaw);
  const newBuf = readFileSync(newApkPath);
  const feed = JSON.parse(readFileSync(feedPath, 'utf8'));
  mkdirSync(outDir, { recursive: true });

  const patches = [];
  const entries = existsSync(prevDir) ? readdirSync(prevDir).sort() : [];
  for (const name of entries) {
    // Expect filenames like "48.apk" (or "<versionCode>.apk")
    const match = name.match(/^(\d+)\.apk$/);
    if (!match) continue;
    const fromVersionCode = Number(match[1]);
    if (!Number.isInteger(fromVersionCode) || fromVersionCode <= 0 || fromVersionCode >= newVersionCode) {
      continue;
    }
    const prevPath = path.join(prevDir, name);
    if (!statSync(prevPath).isFile()) continue;

    const oldBuf = readFileSync(prevPath);
    const fromSha256 = sha256Hex(oldBuf);
    const { patchBuf, stats } = createDelta(oldBuf, newBuf);

    if (!shouldPublishPatch(patchBuf.length, newBuf.length, maxRatio)) {
      console.log(
        `apk-delta: skip ${fromVersionCode} -> ${newVersionCode} (${(stats.patchBytes / (1024 * 1024)).toFixed(2)} MB is ${(stats.ratio * 100).toFixed(1)}% of full APK)`
      );
      continue;
    }

    // Round-trip verify before publishing so a broken patch can never reach devices.
    const rebuilt = applyDelta(oldBuf, patchBuf, newBuf.length);
    if (sha256Hex(rebuilt) !== sha256Hex(newBuf)) {
      throw new Error(`apk-delta: round-trip verification failed for ${fromVersionCode} -> ${newVersionCode}`);
    }

    const patchFileName = `IronclaxOS-${fromVersionCode}-to-${newVersionCode}.patch`;
    writeFileSync(path.join(outDir, patchFileName), patchBuf);
    patches.push({
      fromVersionCode,
      fromSha256,
      url: `${baseUrl.replace(/\/$/, '')}/${patchFileName}`,
      sha256: sha256Hex(patchBuf),
      sizeBytes: patchBuf.length,
    });
    console.log(
      `apk-delta: ${patchFileName} — ${(stats.patchBytes / (1024 * 1024)).toFixed(2)} MB (${(stats.ratio * 100).toFixed(1)}% of ${(newBuf.length / (1024 * 1024)).toFixed(2)} MB full APK, copied ${(stats.copiedBytes / (1024 * 1024)).toFixed(2)} MB)`
    );
  }

  patches.sort((a, b) => b.fromVersionCode - a.fromVersionCode);
  feed.patches = patches;
  writeFileSync(feedPath, `${JSON.stringify(feed, null, 2)}\n`);
  console.log(`apk-delta: updated ${feedPath} with ${patches.length} patch descriptor(s)`);
}

function main() {
  const [cmd, ...rest] = process.argv.slice(2);
  if (cmd === 'create' && rest.length === 3) {
    const [oldPath, newPath, outPath] = rest;
    const oldBuf = readFileSync(oldPath);
    const newBuf = readFileSync(newPath);
    const { patchBuf, stats } = createDelta(oldBuf, newBuf);
    mkdirSync(path.dirname(path.resolve(outPath)), { recursive: true });
    writeFileSync(outPath, patchBuf);
    console.log(
      JSON.stringify({
        patchPath: outPath,
        fromSha256: sha256Hex(oldBuf),
        toSha256: sha256Hex(newBuf),
        patchSha256: sha256Hex(patchBuf),
        ...stats,
      })
    );
    return;
  }
  if (cmd === 'apply' && rest.length === 3) {
    const [oldPath, patchPath, outPath] = rest;
    const oldBuf = readFileSync(oldPath);
    const patchBuf = readFileSync(patchPath);
    const rebuilt = applyDelta(oldBuf, patchBuf);
    mkdirSync(path.dirname(path.resolve(outPath)), { recursive: true });
    writeFileSync(outPath, rebuilt);
    console.log(JSON.stringify({ outputBytes: rebuilt.length, sha256: sha256Hex(rebuilt) }));
    return;
  }
  if (cmd === 'verify' && rest.length === 3) {
    const [oldPath, patchPath, expectedPath] = rest;
    const oldBuf = readFileSync(oldPath);
    const patchBuf = readFileSync(patchPath);
    const expectedBuf = readFileSync(expectedPath);
    const rebuilt = applyDelta(oldBuf, patchBuf, expectedBuf.length);
    if (sha256Hex(rebuilt) !== sha256Hex(expectedBuf)) {
      console.error('apk-delta: checksum mismatch after applying patch');
      process.exit(1);
    }
    console.log('apk-delta: verified bit-for-bit match');
    return;
  }
  if (cmd === 'release-patches') {
    buildReleasePatches(rest);
    return;
  }
  console.error(
    'Usage:\n' +
      '  node scripts/apk-delta.mjs create <old.apk> <new.apk> <out.patch>\n' +
      '  node scripts/apk-delta.mjs apply <old.apk> <in.patch> <out.apk>\n' +
      '  node scripts/apk-delta.mjs verify <old.apk> <in.patch> <expected.apk>\n' +
      '  node scripts/apk-delta.mjs release-patches --new-apk <path> --new-version-code <n> --feed <latest.json> --prev-dir <dir> --out-dir <dir> --base-url <https://...>'
  );
  process.exit(1);
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  main();
}
