#!/usr/bin/env node
/**
 * Static audit for silent catch blocks, runCatching usage, and allowlisted DiagnosticRingBuffer tags
 * across the Ironclax Android Kotlin codebase.
 */
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const ktRoot = path.join(root, 'android-kiosk-launcher/app/src/main/kotlin');

function walk(dir) {
  const out = [];
  for (const name of readdirSync(dir)) {
    const abs = path.join(dir, name);
    const st = statSync(abs);
    if (st.isDirectory()) out.push(...walk(abs));
    else if (name.endsWith('.kt')) out.push(abs);
  }
  return out;
}

const HARDENED_FILES = [
  'com/kiosk/launcher/diagnostics/AppResult.kt',
  'com/kiosk/launcher/diagnostics/DiagnosticRingBuffer.kt',
  'com/kiosk/launcher/data/AtomicFileStore.kt',
  'com/kiosk/launcher/data/OfflineAssetManifestVerifier.kt',
  'com/kiosk/launcher/data/SecurePrefCipher.kt',
  'com/kiosk/launcher/data/DirectBootPolicyMirror.kt',
  'com/kiosk/launcher/data/InstalledAppsRepository.kt',
  'com/kiosk/launcher/recovery/KioskWatchdog.kt',
  'com/kiosk/launcher/recovery/KioskHealthWorker.kt',
  'com/kiosk/launcher/sync/SyncQueueStore.kt',
  'com/kiosk/launcher/sync/CloudSyncManager.kt',
  'com/kiosk/launcher/update/UpdateHttpClient.kt',
  'com/kiosk/launcher/update/UpdateInstaller.kt',
  'com/kiosk/launcher/update/UpdateManager.kt',
  'com/kiosk/launcher/KioskApplication.kt',
  'com/kiosk/launcher/selfimprovement/AmbientNoiseEngine.kt',
];

const files = walk(ktRoot);
let totalRunCatching = 0;
let totalEmptyCatch = 0;

for (const file of files) {
  const src = readFileSync(file, 'utf8');
  const rcMatches = src.match(/\brunCatching\b/g);
  if (rcMatches) totalRunCatching += rcMatches.length;
  const emptyCatchMatches = src.match(/catch\s*\([^)]*\)\s*\{\s*\}/g);
  if (emptyCatchMatches) totalEmptyCatch += emptyCatchMatches.length;
}

console.log(`Total Kotlin files scanned: ${files.length}`);
console.log(`Repo-wide runCatching occurrences: ${totalRunCatching}`);
console.log(`Repo-wide empty catch {} occurrences: ${totalEmptyCatch}`);
console.log('--- Hardened Critical Boundaries ---');

let missing = 0;
for (const rel of HARDENED_FILES) {
  const abs = path.join(ktRoot, rel);
  if (!existsSync(abs)) {
    console.log(`MISSING: ${rel}`);
    missing++;
    continue;
  }
  const src = readFileSync(abs, 'utf8');
  const rc = (src.match(/\brunCatching\b/g) || []).length;
  const ec = (src.match(/catch\s*\([^)]*\)\s*\{\s*\}/g) || []).length;
  const diag = /DiagnosticRingBuffer|AppResult/.test(src);
  console.log(`${rel.padEnd(64)} runCatching=${String(rc).padStart(2)} emptyCatch=${ec} typedOrRing=${diag}`);
}

if (missing > 0) process.exit(1);
