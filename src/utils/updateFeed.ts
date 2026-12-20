export interface UpdateFeedMeta {
  version: string;
  versionCode: number;
  sizeBytes: number;
  sha256: string;
  notes?: string;
  generatedAt?: string;
}

export interface UpdateFeedPayload {
  version: string;
  versionCode: number;
  apkUrl: string;
  sha256: string;
  sizeBytes: number;
  notes?: string;
  generatedAt: string;
}

export const DEFAULT_CANONICAL_FEED_ORIGIN = 'https://ironclax-os.freecode.page';

const SAFE_HOST_RE = /^[a-z0-9.-]+(?::\d+)?$/i;
const LOCAL_HOST_RE = /^(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1\])(?::\d+)?$/i;

export function resolveFeedOrigin(options: {
  forwardedProto?: string;
  protocol?: string;
  forwardedHost?: string;
  host?: string;
  envBaseUrl?: string;
  fallbackOrigin?: string;
}): string {
  const envOrigin = options.envBaseUrl?.trim().replace(/\/+$/, '');
  const fallbackCandidate = options.fallbackOrigin?.trim().replace(/\/+$/, '');
  const fallback =
    envOrigin && envOrigin.startsWith('https://')
      ? envOrigin
      : fallbackCandidate && fallbackCandidate.startsWith('https://')
      ? fallbackCandidate
      : DEFAULT_CANONICAL_FEED_ORIGIN;

  const rawHost = (options.forwardedHost || options.host || '').split(',')[0].trim();
  if (!rawHost || !SAFE_HOST_RE.test(rawHost) || LOCAL_HOST_RE.test(rawHost)) {
    return fallback;
  }

  const rawProto = (options.forwardedProto || options.protocol || 'https')
    .split(',')[0]
    .trim()
    .toLowerCase();

  // Android UpdateManifest strictly requires an https:// apkUrl; refuse non-HTTPS request origins.
  if (rawProto !== 'https') {
    return fallback;
  }
  return `https://${rawHost}`;
}

export function buildUpdateFeedPayload(
  meta: UpdateFeedMeta,
  origin: string,
  apkFileName = 'IronclaxOS.apk',
): UpdateFeedPayload {
  const cleanOrigin = origin.replace(/\/+$/, '');
  const payload: UpdateFeedPayload = {
    version: meta.version,
    versionCode: meta.versionCode,
    apkUrl: `${cleanOrigin}/downloads/${apkFileName}`,
    sha256: meta.sha256,
    sizeBytes: meta.sizeBytes,
    generatedAt: meta.generatedAt || new Date().toISOString(),
  };
  const trimmedNotes = meta.notes?.trim();
  if (trimmedNotes) {
    payload.notes = trimmedNotes;
  }
  return payload;
}
