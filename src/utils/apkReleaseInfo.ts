import offlineManifest from '../../android-kiosk-launcher/app/src/main/assets/offline_payload_manifest.json';
import { APK_META } from '../generated/apkMeta';

interface OfflineAssetEntry {
  path: string;
  category: string;
  compressedInApk: boolean;
  sizeBytes: number;
  sha256: string;
}

export interface ApkCategorySummary {
  category: 'offline_ambient_audio' | 'offline_fallback_texture' | 'offline_reference_schema';
  label: string;
  count: number;
  sizeBytes: number;
  sizeLabel: string;
}

const BYTES_PER_MB = 1024 * 1024;
const BYTES_PER_KB = 1024;

function formatMb(bytes: number): string {
  return (bytes / BYTES_PER_MB).toFixed(1);
}

function formatCompactSize(bytes: number): string {
  if (bytes >= BYTES_PER_MB) return `${formatMb(bytes)} MB`;
  return `${(bytes / BYTES_PER_KB).toFixed(1)} KB`;
}

export function buildCategorySummaries(assets: readonly OfflineAssetEntry[]): ApkCategorySummary[] {
  const buckets = new Map<string, { count: number; sizeBytes: number }>();
  for (const asset of assets) {
    const prev = buckets.get(asset.category) ?? { count: 0, sizeBytes: 0 };
    buckets.set(asset.category, {
      count: prev.count + 1,
      sizeBytes: prev.sizeBytes + asset.sizeBytes,
    });
  }

  const defs: {
    category: ApkCategorySummary['category'];
    label: string;
  }[] = [
    { category: 'offline_ambient_audio', label: 'ambient audio' },
    { category: 'offline_fallback_texture', label: 'fallback textures' },
    { category: 'offline_reference_schema', label: 'reference playbooks' },
  ];

  return defs
    .map((def) => {
      const bucket = buckets.get(def.category);
      if (!bucket || bucket.count === 0) return null;
      return {
        category: def.category,
        label: def.label,
        count: bucket.count,
        sizeBytes: bucket.sizeBytes,
        sizeLabel: formatCompactSize(bucket.sizeBytes),
      };
    })
    .filter((item): item is ApkCategorySummary => item !== null);
}

const assets = (offlineManifest.assets ?? []) as readonly OfflineAssetEntry[];
const offlineAssetsBytes = assets.reduce((sum, item) => sum + item.sizeBytes, 0);
const projectedNextApkBytes = APK_META.sizeBytes + offlineAssetsBytes;

export const APK_RELEASE_INFO = {
  publishedVersion: APK_META.version,
  publishedVersionCode: APK_META.versionCode,
  publishedSizeMb: APK_META.sizeMb,
  publishedSizeBytes: APK_META.sizeBytes,
  nextVersion: offlineManifest.schemaVersion,
  nextVersionCode: offlineManifest.versionCode,
  isPendingCiBuild: offlineManifest.versionCode > APK_META.versionCode,
  offlineAssetsCount: assets.length,
  offlineAssetsBytes,
  offlineAssetsMb: formatMb(offlineAssetsBytes),
  projectedNextApkBytes,
  projectedNextApkMb: formatMb(projectedNextApkBytes),
  displayVersion:
    offlineManifest.versionCode > APK_META.versionCode
      ? offlineManifest.schemaVersion
      : APK_META.version,
  displaySizeMb:
    offlineManifest.versionCode > APK_META.versionCode
      ? formatMb(projectedNextApkBytes)
      : APK_META.sizeMb,
  categories: buildCategorySummaries(assets),
} as const;

export const APK_DISPLAY_VARS = {
  version: APK_RELEASE_INFO.displayVersion,
  size: APK_RELEASE_INFO.displaySizeMb,
};
