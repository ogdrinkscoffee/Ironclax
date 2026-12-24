import assert from 'node:assert/strict';
import test from 'node:test';
import { APK_RELEASE_INFO, buildCategorySummaries } from './apkReleaseInfo';

test('APK_RELEASE_INFO matches published APK and staged offline asset manifest', () => {
  assert.ok(APK_RELEASE_INFO.publishedSizeBytes > 0);
  assert.equal(APK_RELEASE_INFO.offlineAssetsCount, 10);
  assert.ok(APK_RELEASE_INFO.offlineAssetsBytes > 40 * 1024 * 1024);
  assert.equal(
    APK_RELEASE_INFO.projectedNextApkBytes,
    APK_RELEASE_INFO.publishedSizeBytes + APK_RELEASE_INFO.offlineAssetsBytes
  );
  assert.equal(
    APK_RELEASE_INFO.projectedNextApkMb,
    (APK_RELEASE_INFO.projectedNextApkBytes / (1024 * 1024)).toFixed(1)
  );
});

test('APK_RELEASE_INFO categories sum to total offline asset bytes', () => {
  const sum = APK_RELEASE_INFO.categories.reduce((acc, c) => acc + c.sizeBytes, 0);
  assert.equal(sum, APK_RELEASE_INFO.offlineAssetsBytes);
  const count = APK_RELEASE_INFO.categories.reduce((acc, c) => acc + c.count, 0);
  assert.equal(count, APK_RELEASE_INFO.offlineAssetsCount);
});

test('buildCategorySummaries formats MB and KB buckets accurately', () => {
  const result = buildCategorySummaries([
    {
      path: 'audio/rain.wav',
      category: 'offline_ambient_audio',
      compressedInApk: false,
      sizeBytes: 2 * 1024 * 1024,
      sha256: 'abc',
    },
    {
      path: 'reference/playbook.json',
      category: 'offline_reference_schema',
      compressedInApk: true,
      sizeBytes: 2048,
      sha256: 'def',
    },
  ]);

  assert.equal(result.length, 2);
  assert.equal(result[0].sizeLabel, '2.0 MB');
  assert.equal(result[1].sizeLabel, '2.0 KB');
});
