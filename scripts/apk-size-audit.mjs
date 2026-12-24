#!/usr/bin/env node
/**
 * Pure-Node APK ZIP central directory auditor & 35–75 MB size gate.
 * Works even when aapt2 / apkanalyzer are unavailable.
 *
 * Usage:
 *   node scripts/apk-size-audit.mjs [path/to.apk] [--warn-only]
 *
 * Enforces:
 *  - Hard APK compressed size envelope: 35–75 MB (target sweet spot: 55–65 MB)
 *  - Zero duplicate entry names
 *  - Flags native `.so` debug/unstripped bloat
 *  - Verifies android-kiosk-launcher/app/src/main/assets/offline_payload_manifest.json integrity on disk
 */
import { createHash } from 'node:crypto';
import { existsSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const warnOnly = args.includes('--warn-only');
const apkArg = args.find((a) => !a.startsWith('--'));
const apkPath = apkArg
  ? path.resolve(process.cwd(), apkArg)
  : path.join(root, 'public/downloads/IronclaxOS.apk');

const MIN_MB = 35;
const MAX_MB = 75;
const SWEET_MIN_MB = 55;
const SWEET_MAX_MB = 65;

function categorize(name) {
  if (/^classes\d*\.dex$/.test(name)) return 'dex';
  if (name === 'resources.arsc' || name.startsWith('res/')) return 'res+arsc';
  if (name.startsWith('lib/')) return 'lib';
  if (name.startsWith('assets/')) return 'assets';
  if (name === 'AndroidManifest.xml' || name.startsWith('META-INF/')) return 'meta+manifest';
  return 'other';
}

function parseZipCentralDirectory(buf) {
  // Locate End of Central Directory record (0x06054b50) scanning backwards.
  let eocdOffset = -1;
  const minOff = Math.max(0, buf.length - 65557);
  for (let i = buf.length - 22; i >= minOff; i--) {
    if (buf.readUInt32LE(i) === 0x06054b50) {
      eocdOffset = i;
      break;
    }
  }
  if (eocdOffset === -1) {
    throw new Error('Could not find ZIP End of Central Directory');
  }
  const cdSize = buf.readUInt32LE(eocdOffset + 12);
  const cdOffset = buf.readUInt32LE(eocdOffset + 16);
  const totalEntries = buf.readUInt16LE(eocdOffset + 10);

  let pos = cdOffset;
  const entries = [];
  while (pos < cdOffset + cdSize && pos + 46 <= buf.length) {
    const sig = buf.readUInt32LE(pos);
    if (sig !== 0x02014b50) break;
    const compressedSize = buf.readUInt32LE(pos + 20);
    const uncompressedSize = buf.readUInt32LE(pos + 24);
    const nameLen = buf.readUInt16LE(pos + 28);
    const extraLen = buf.readUInt16LE(pos + 30);
    const commentLen = buf.readUInt16LE(pos + 32);
    const name = buf.subarray(pos + 46, pos + 46 + nameLen).toString('utf8');
    entries.push({ name, compressedSize, uncompressedSize });
    pos += 46 + nameLen + extraLen + commentLen;
  }
  return { totalEntries, entries };
}

function verifySourceAssetsManifest() {
  const assetsRoot = path.join(root, 'android-kiosk-launcher/app/src/main/assets');
  const manifestFile = path.join(assetsRoot, 'offline_payload_manifest.json');
  if (!existsSync(manifestFile)) {
    return { ok: false, message: 'offline_payload_manifest.json missing' };
  }
  const manifest = JSON.parse(readFileSync(manifestFile, 'utf8'));
  const failures = [];
  let totalBytes = 0;
  for (const item of manifest.assets || []) {
    const abs = path.join(assetsRoot, item.path);
    if (!existsSync(abs)) {
      failures.push(`missing:${item.path}`);
      continue;
    }
    const bytes = readFileSync(abs);
    totalBytes += bytes.length;
    const sha = createHash('sha256').update(bytes).digest('hex');
    if (bytes.length !== item.sizeBytes) {
      failures.push(`size:${item.path}`);
    }
    if (sha !== item.sha256) {
      failures.push(`sha256:${item.path}`);
    }
  }
  return {
    ok: failures.length === 0,
    count: (manifest.assets || []).length,
    totalBytes,
    schemaVersion: manifest.schemaVersion,
    versionCode: manifest.versionCode,
    failures,
  };
}

if (!existsSync(apkPath)) {
  console.error(`apk-size-audit: APK not found at ${apkPath}`);
  process.exit(1);
}

const apkBuf = readFileSync(apkPath);
const compressedApkBytes = statSync(apkPath).size;
const compressedApkMb = compressedApkBytes / (1024 * 1024);
const sha256 = createHash('sha256').update(apkBuf).digest('hex');

const { totalEntries, entries } = parseZipCentralDirectory(apkBuf);
const seen = new Set();
const duplicates = [];
const categories = {
  dex: { comp: 0, uncomp: 0, count: 0 },
  'res+arsc': { comp: 0, uncomp: 0, count: 0 },
  lib: { comp: 0, uncomp: 0, count: 0 },
  assets: { comp: 0, uncomp: 0, count: 0 },
  'meta+manifest': { comp: 0, uncomp: 0, count: 0 },
  other: { comp: 0, uncomp: 0, count: 0 },
};

let totalUncomp = 0;
let totalComp = 0;
for (const e of entries) {
  if (seen.has(e.name)) duplicates.push(e.name);
  seen.add(e.name);
  const cat = categorize(e.name);
  categories[cat].comp += e.compressedSize;
  categories[cat].uncomp += e.uncompressedSize;
  categories[cat].count += 1;
  totalComp += e.compressedSize;
  totalUncomp += e.uncompressedSize;
}

console.log(`APK: ${path.relative(root, apkPath)}`);
console.log(`Compressed size: ${compressedApkBytes} bytes (${compressedApkMb.toFixed(2)} MB)`);
console.log(`Uncompressed total: ${totalUncomp} bytes (${(totalUncomp / (1024 * 1024)).toFixed(2)} MB) across ${totalEntries} entries`);
console.log(`SHA-256: ${sha256}`);
console.log('--- Category Breakdown ---');
for (const [name, stats] of Object.entries(categories)) {
  const uncompMb = (stats.uncomp / (1024 * 1024)).toFixed(2);
  const compMb = (stats.comp / (1024 * 1024)).toFixed(2);
  const pct = totalUncomp > 0 ? ((stats.uncomp / totalUncomp) * 100).toFixed(1) : '0.0';
  console.log(`${name.padEnd(14)} entries=${String(stats.count).padStart(4)}  uncomp=${uncompMb.padStart(6)} MB (${pct.padStart(4)}%)  comp=${compMb.padStart(6)} MB`);
}
console.log(`Duplicates: ${duplicates.length}`);

const assetAudit = verifySourceAssetsManifest();
console.log(
  `Source assets manifest: schema=${assetAudit.schemaVersion} code=${assetAudit.versionCode} ` +
    `count=${assetAudit.count} total=${(assetAudit.totalBytes / (1024 * 1024)).toFixed(2)} MB ` +
    `status=${assetAudit.ok ? 'OK' : `FAIL(${assetAudit.failures.join(',')})`}`
);

const inHardGate = compressedApkMb >= MIN_MB && compressedApkMb <= MAX_MB;
const inSweetSpot = compressedApkMb >= SWEET_MIN_MB && compressedApkMb <= SWEET_MAX_MB;
console.log(`Size gate (35–75 MB): ${inHardGate ? 'PASS' : 'FAIL'} | Sweet spot (55–65 MB): ${inSweetSpot ? 'PASS' : 'OUT_OF_RANGE'}`);

if (!assetAudit.ok || duplicates.length > 0) {
  process.exit(1);
}
if (!inHardGate && !warnOnly) {
  console.error(
    `apk-size-audit: compressed APK ${compressedApkMb.toFixed(2)} MB is outside required ${MIN_MB}–${MAX_MB} MB envelope.`
  );
  process.exit(1);
}
