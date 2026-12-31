#!/usr/bin/env node
/**
 * Single source of truth for the APK version and size shown on the website.
 *
 * The numbers on the download page (button tooltip + release-notes line) used to be
 * typed into src/i18n/messages.ts, so the site could advertise a version the file in
 * public/downloads did not have. They now come from src/generated/apkMeta.ts, which
 * this script writes from two real sources:
 *
 *   version / versionCode -> android-kiosk-launcher/app/build.gradle.kts
 *   sizeBytes / sizeMb / sha256 -> public/downloads/IronclaxOS.apk
 *
 * It also writes public/downloads/latest.json, the in-app update feed. Installed copies
 * fetch that file, compare versionCode, and install the APK only after the sha256 matches.
 * Keeping this in one script means the site, the feed and the shipped APK cannot disagree.
 *
 * Usage:
 *   node scripts/apk-meta.mjs          regenerate src/generated/apkMeta.ts
 *   node scripts/apk-meta.mjs --check   fail if anything disagrees (used by the site build and CI)
 *   node scripts/apk-meta.mjs --check --apk <path>
 *                                      also validate a freshly built APK's embedded version
 *
 * When aapt2 is available (CI and any machine with the Android SDK) the version and
 * versionCode inside the APK are read back and must match build.gradle.kts, so bumping
 * the Gradle version without rebuilding the shipped APK is an error rather than a stale page.
 */
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { inflateRawSync } from 'node:zlib';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const gradleFile = path.join(root, 'android-kiosk-launcher/app/build.gradle.kts');
const publishedApk = path.join(root, 'public/downloads/IronclaxOS.apk');
const updateFeed = path.join(root, 'public/downloads/latest.json');
const generatedFile = path.join(root, 'src/generated/apkMeta.ts');

/**
 * Where installed copies fetch updates from. It must be the public origin the site is
 * served on, because the kiosk build has no knowledge of the hosting provider.
 * Override with UPDATE_FEED_BASE_URL when the site moves domain.
 */
const rawFeedBaseUrl = process.env.UPDATE_FEED_BASE_URL?.trim();
const DEFAULT_FEED_BASE_URL =
  rawFeedBaseUrl && rawFeedBaseUrl.startsWith('https://')
    ? rawFeedBaseUrl
    : 'https://ironclax-os.freecode.page';
const APK_FILE_NAME = 'IronclaxOS.apk';

const args = process.argv.slice(2);
const checkOnly = args.includes('--check');
const syncFromApk = args.includes('--sync-from-apk');
const apkArgIndex = args.indexOf('--apk');
const extraApkArg = apkArgIndex === -1 ? null : args[apkArgIndex + 1];
if (apkArgIndex !== -1 && (!extraApkArg || extraApkArg.startsWith('--'))) {
  fail('missing path after --apk');
}
const extraApk = extraApkArg ? path.resolve(process.cwd(), extraApkArg) : null;

function fail(message) {
  console.error(`apk-meta: ${message}`);
  process.exit(1);
}

function readGradleVersion() {
  if (!existsSync(gradleFile)) fail(`missing ${path.relative(root, gradleFile)}`);
  const source = readFileSync(gradleFile, 'utf8');
  const versionName = source.match(/versionName\s*=\s*"([^"]+)"/)?.[1];
  const versionCode = source.match(/versionCode\s*=\s*(\d+)/)?.[1];
  if (!versionName || !versionCode) {
    fail('could not read versionName/versionCode from android-kiosk-launcher/app/build.gradle.kts');
  }
  return { versionName, versionCode: Number(versionCode) };
}

function findAapt2() {
  const candidates = [];
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (sdk) {
    const buildTools = path.join(sdk, 'build-tools');
    if (existsSync(buildTools)) {
      // Highest build-tools version first.
      for (const version of readdirSync(buildTools).sort().reverse()) {
        candidates.push(path.join(buildTools, version, 'aapt2'));
      }
    }
  }
  candidates.push('aapt2');
  for (const candidate of candidates) {
    try {
      execFileSync(candidate, ['version'], { stdio: 'ignore' });
      return candidate;
    } catch {
      // try the next candidate
    }
  }
  return null;
}

/**
 * Pure-Node fallback that extracts versionCode and versionName directly from the APK's
 * binary AndroidManifest.xml (AXML) when aapt2 is unavailable.
 */
function readApkVersionFromAxml(apkPath, label) {
  const buf = readFileSync(apkPath);
  const minOff = Math.max(0, buf.length - 65557);
  let eocd = -1;
  for (let i = buf.length - 22; i >= minOff; i--) {
    if (buf.readUInt32LE(i) === 0x06054b50) {
      eocd = i;
      break;
    }
  }
  if (eocd === -1) fail(`could not locate ZIP directory in ${label}`);

  const cdCount = buf.readUInt16LE(eocd + 10);
  const cdOffset = buf.readUInt32LE(eocd + 16);
  let pos = cdOffset;
  let xml = null;
  for (let i = 0; i < cdCount; i++) {
    if (pos + 46 > buf.length || buf.readUInt32LE(pos) !== 0x02014b50) break;
    const method = buf.readUInt16LE(pos + 10);
    const compSize = buf.readUInt32LE(pos + 20);
    const nameLen = buf.readUInt16LE(pos + 28);
    const extraLen = buf.readUInt16LE(pos + 30);
    const commentLen = buf.readUInt16LE(pos + 32);
    const localOff = buf.readUInt32LE(pos + 42);
    const name = buf.subarray(pos + 46, pos + 46 + nameLen).toString('utf8');
    if (name === 'AndroidManifest.xml') {
      const lNameLen = buf.readUInt16LE(localOff + 26);
      const lExtraLen = buf.readUInt16LE(localOff + 28);
      const dataStart = localOff + 30 + lNameLen + lExtraLen;
      const raw = buf.subarray(dataStart, dataStart + compSize);
      xml = method === 0 ? raw : method === 8 ? inflateRawSync(raw) : null;
      break;
    }
    pos += 46 + nameLen + extraLen + commentLen;
  }
  if (!xml) fail(`AndroidManifest.xml not found in ${label}`);
  if (xml.length < 8 || xml.readUInt16LE(0) !== 0x0003) {
    fail(`invalid binary AndroidManifest.xml in ${label}`);
  }

  let off = 8;
  const strings = [];
  const resIds = [];
  let versionCode = null;
  let versionName = null;

  while (off + 8 <= xml.length) {
    const type = xml.readUInt16LE(off);
    const hdrSize = xml.readUInt16LE(off + 2);
    const chunkSize = xml.readUInt32LE(off + 4);
    if (chunkSize < 8 || off + chunkSize > xml.length) break;

    if (type === 0x0001) {
      const strCount = xml.readUInt32LE(off + 8);
      const flags = xml.readUInt32LE(off + 16);
      const strStart = xml.readUInt32LE(off + 20);
      const isUtf8 = (flags & (1 << 8)) !== 0;
      for (let s = 0; s < strCount; s++) {
        const sOff = off + strStart + xml.readUInt32LE(off + hdrSize + s * 4);
        if (sOff >= xml.length) {
          strings.push('');
          continue;
        }
        if (isUtf8) {
          let p = sOff;
          let len = xml[p++];
          if (len & 0x80) len = ((len & 0x7f) << 8) | xml[p++];
          let blen = xml[p++];
          if (blen & 0x80) blen = ((blen & 0x7f) << 8) | xml[p++];
          strings.push(xml.subarray(p, p + blen).toString('utf8'));
        } else {
          let len = xml.readUInt16LE(sOff);
          let p = sOff + 2;
          if (len & 0x8000) {
            len = ((len & 0x7fff) << 16) | xml.readUInt16LE(p);
            p += 2;
          }
          strings.push(xml.subarray(p, p + len * 2).toString('utf16le'));
        }
      }
    } else if (type === 0x0180) {
      for (let r = hdrSize; r + 4 <= chunkSize; r += 4) {
        resIds.push(xml.readUInt32LE(off + r));
      }
    } else if (type === 0x0102) {
      const nameIdx = xml.readInt32LE(off + 20);
      if (strings[nameIdx] === 'manifest') {
        const attrStart = xml.readUInt16LE(off + 24);
        const attrSize = xml.readUInt16LE(off + 26);
        const attrCount = xml.readUInt16LE(off + 28);
        for (let a = 0; a < attrCount; a++) {
          const ao = off + 16 + attrStart + a * attrSize;
          if (ao + 20 > off + chunkSize) break;
          const aNameIdx = xml.readInt32LE(ao + 4);
          const aRawIdx = xml.readInt32LE(ao + 8);
          const aType = xml[ao + 15];
          const aData = xml.readUInt32LE(ao + 16);
          const aName = strings[aNameIdx] || '';
          const aResId = resIds[aNameIdx] || 0;
          if (aName === 'versionCode' || aResId === 0x0101021b) {
            if (aType === 0x10 || aType === 0x11) versionCode = aData;
          } else if (aName === 'versionName' || aResId === 0x0101021c) {
            if (aRawIdx >= 0 && aRawIdx < strings.length) versionName = strings[aRawIdx];
            else if (aType === 0x03 && aData < strings.length) versionName = strings[aData];
          }
        }
        break;
      }
    }
    off += chunkSize;
  }

  if (versionCode === null || versionCode <= 0 || !versionName) {
    fail(`could not extract versionCode/versionName from binary AndroidManifest.xml in ${label}`);
  }
  return { versionCode, versionName };
}

/** Version baked into the APK itself (aapt2 when available, pure-Node AXML fallback otherwise). */
function readApkBadging(apkPath, label) {
  if (!existsSync(apkPath)) fail(`${label} not found at ${path.relative(root, apkPath) || apkPath}`);
  const aapt2 = findAapt2();
  if (!aapt2) {
    try {
      return readApkVersionFromAxml(apkPath, label);
    } catch (error) {
      fail(`failed to parse embedded version from ${label}: ${error.message}`);
    }
  }
  let badging;
  try {
    badging = execFileSync(aapt2, ['dump', 'badging', apkPath], { encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
  } catch (error) {
    fail(`aapt2 could not read ${label}: ${error.message}`);
  }
  const match = badging.match(/versionCode='(\d+)'.*versionName='([^']*)'/);
  if (!match) fail(`could not read versionCode/versionName from ${label}`);
  return { versionCode: Number(match[1]), versionName: match[2] };
}

function assertVersionsAgree(declared, embedded, label) {
  if (!embedded) return;
  if (embedded.versionName !== declared.versionName || embedded.versionCode !== declared.versionCode) {
    fail(
      `${label} is v${embedded.versionName} (code ${embedded.versionCode}) but ` +
        `build.gradle.kts declares v${declared.versionName} (code ${declared.versionCode}). ` +
        'Rebuild the APK with Gradle/CI, fix app/build.gradle.kts, or run `npm run apk:meta -- --sync-from-apk`.'
    );
  }
}

function readPublishedApk() {
  if (!existsSync(publishedApk)) fail('missing public/downloads/IronclaxOS.apk');
  const bytes = readFileSync(publishedApk);
  return {
    sizeBytes: bytes.length,
    sizeMb: (bytes.length / (1024 * 1024)).toFixed(1),
    sha256: createHash('sha256').update(bytes).digest('hex'),
  };
}

function render(release, published) {
  return `// Generated by scripts/apk-meta.mjs — do not edit by hand.
// Version: android-kiosk-launcher/app/build.gradle.kts (verified against IronclaxOS.apk manifest)
// Size and checksum: public/downloads/IronclaxOS.apk
// Refresh with \`npm run apk:meta\` (build-apk.sh and CI do it for you).

export const APK_META = {
  version: '${release.versionName}',
  versionCode: ${release.versionCode},
  sizeMb: '${published.sizeMb}',
  sizeBytes: ${published.sizeBytes},
  sha256: '${published.sha256}',
} as const;

/** Interpolation values for the \`download.apk*\` strings. */
export const APK_META_VARS = { version: APK_META.version, size: APK_META.sizeMb };
`;
}

/** The in-app update feed served at /downloads/latest.json. */
function renderFeed(release, published) {
  return `${JSON.stringify(
    {
      version: release.versionName,
      versionCode: release.versionCode,
      apkUrl: `${DEFAULT_FEED_BASE_URL.replace(/\/$/, '')}/downloads/${APK_FILE_NAME}`,
      sha256: published.sha256,
      sizeBytes: published.sizeBytes,
      generatedAt: new Date().toISOString(),
    },
    null,
    2,
  )}\n`;
}

const declared = readGradleVersion();

if (extraApk) {
  assertVersionsAgree(declared, readApkBadging(extraApk, 'the built APK'), 'the built APK');
  if (checkOnly) {
    console.log(
      `apk-meta: ok — built APK matches v${declared.versionName} (code ${declared.versionCode})`
    );
    process.exit(0);
  }
}

const embedded = readApkBadging(publishedApk, 'public/downloads/IronclaxOS.apk');
const published = readPublishedApk();

if (checkOnly) {
  const current = existsSync(generatedFile) ? readFileSync(generatedFile, 'utf8') : null;
  if (current === null) {
    fail('src/generated/apkMeta.ts is missing. Run `npm run apk:meta`.');
  }
  // The feed drives in-app updates: a version mismatch here is worse than on the page.
  if (!existsSync(updateFeed)) {
    fail('public/downloads/latest.json is missing. Run `npm run apk:meta`.');
  }
  const currentFeed = JSON.parse(readFileSync(updateFeed, 'utf8'));

  // Never allow latest.json to advertise a different versionCode/versionName than the APK itself.
  if (
    embedded &&
    (currentFeed.versionCode !== embedded.versionCode || currentFeed.version !== embedded.versionName)
  ) {
    fail(
      `public/downloads/latest.json advertises v${currentFeed.version} (code ${currentFeed.versionCode}) ` +
        `but public/downloads/IronclaxOS.apk actually contains v${embedded.versionName} (code ${embedded.versionCode}). ` +
        'Devices newer than the embedded code will fail with INSTALL_FAILED_VERSION_DOWNGRADE. ' +
        'Rebuild the APK via Gradle/CI, or run `npm run apk:meta -- --sync-from-apk`.'
    );
  }

  const pendingCiBump =
    embedded &&
    declared.versionCode > embedded.versionCode &&
    currentFeed.versionCode === embedded.versionCode;

  if (!pendingCiBump && typeof currentFeed.versionCode === 'number' && declared.versionCode < currentFeed.versionCode) {
    fail(
      `build.gradle.kts declares versionCode=${declared.versionCode} which is behind published ` +
        `latest.json versionCode=${currentFeed.versionCode}. Bump versionCode forward.`
    );
  }

  if (!pendingCiBump) {
    assertVersionsAgree(declared, embedded, 'the published APK');
  }

  const effectiveRelease = pendingCiBump ? embedded : declared;
  const expectedMeta = render(effectiveRelease, published);
  const expectedFeed = JSON.parse(renderFeed(effectiveRelease, published));

  if (current !== expectedMeta) {
    fail(
      'src/generated/apkMeta.ts does not match the shipped APK. ' +
        'Run `npm run apk:meta` (or `--sync-from-apk` when pending CI) and commit the result.'
    );
  }
  for (const key of ['version', 'versionCode', 'apkUrl', 'sha256', 'sizeBytes']) {
    if (currentFeed[key] !== expectedFeed[key]) {
      fail(
        `public/downloads/latest.json has ${key}=${currentFeed[key]} but the shipped APK is ` +
          `${expectedFeed[key]}. Run \`npm run apk:meta\` and commit the result.`
      );
    }
  }
  if (pendingCiBump) {
    console.warn(
      `apk-meta: pending CI build — shipped APK/feed verified at v${effectiveRelease.versionName} ` +
        `(code ${effectiveRelease.versionCode}), build.gradle.kts is ready for v${declared.versionName} ` +
        `(code ${declared.versionCode})`
    );
  } else {
    console.log(
      `apk-meta: ok — IronclaxOS.apk v${declared.versionName} (code ${declared.versionCode}), ` +
        `${published.sizeMb} MB, sha256 ${published.sha256.slice(0, 12)}…, update feed matches`
    );
  }
} else {
  const targetRelease = syncFromApk ? embedded : declared;
  if (!syncFromApk) {
    assertVersionsAgree(declared, embedded, 'the published APK');
  }
  const next = render(targetRelease, published);
  const nextFeed = renderFeed(targetRelease, published);
  mkdirSync(path.dirname(generatedFile), { recursive: true });
  writeFileSync(generatedFile, next);
  writeFileSync(updateFeed, nextFeed);
  console.log(
    `apk-meta: wrote src/generated/apkMeta.ts + public/downloads/latest.json — ` +
      `v${targetRelease.versionName} (code ${targetRelease.versionCode}), ${published.sizeMb} MB` +
      (syncFromApk ? ' (synced from embedded APK manifest)' : '')
  );
}
