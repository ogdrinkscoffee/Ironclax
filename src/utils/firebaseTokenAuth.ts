import fs from 'node:fs';
import path from 'node:path';

export interface VerifiedFirebaseUser {
  uid: string;
  email?: string;
  emailVerified: boolean;
}

export interface VerifyFirebaseTokenOptions {
  apiKey?: string;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
}

export type VerifyFirebaseTokenResult =
  | { ok: true; user: VerifiedFirebaseUser }
  | { ok: false; status: 401 | 502 | 503 | 504; error: string };

let cachedConfigApiKey: string | null = null;

export function resolveFirebaseWebApiKey(explicitKey?: string): string {
  const trimmedExplicit = explicitKey?.trim();
  if (trimmedExplicit) return trimmedExplicit;

  const envKey = process.env.FIREBASE_WEB_API_KEY?.trim() || process.env.VITE_FIREBASE_API_KEY?.trim();
  if (envKey) return envKey;

  if (cachedConfigApiKey !== null) return cachedConfigApiKey;
  try {
    const configPath = path.resolve(process.cwd(), 'firebase-applet-config.json');
    const raw = fs.readFileSync(configPath, 'utf8');
    const parsed = JSON.parse(raw) as { apiKey?: unknown };
    cachedConfigApiKey = typeof parsed.apiKey === 'string' ? parsed.apiKey.trim() : '';
  } catch (err) {
    console.warn(
      '[firebaseTokenAuth:resolveFirebaseWebApiKey]',
      err instanceof Error ? err.message : String(err)
    );
    cachedConfigApiKey = '';
  }
  return cachedConfigApiKey;
}

export function extractBearerToken(headerValue?: string | string[]): string | null {
  const raw = Array.isArray(headerValue) ? headerValue[0] : headerValue;
  if (typeof raw !== 'string') return null;
  const match = /^Bearer\s+([^\s]+)$/i.exec(raw.trim());
  if (!match) return null;
  const token = match[1].trim();
  if (token.length < 20 || token.length > 8192) return null;
  return token;
}

interface IdentityToolkitUser {
  localId?: unknown;
  email?: unknown;
  emailVerified?: unknown;
  disabled?: unknown;
}

interface IdentityToolkitLookupResponse {
  users?: IdentityToolkitUser[];
  error?: { message?: unknown };
}

export async function verifyFirebaseIdToken(
  idToken: string,
  options: VerifyFirebaseTokenOptions = {}
): Promise<VerifyFirebaseTokenResult> {
  const trimmedToken = idToken.trim();
  if (!trimmedToken || trimmedToken.length > 8192) {
    return { ok: false, status: 401, error: 'Missing or malformed session token.' };
  }

  const apiKey = resolveFirebaseWebApiKey(options.apiKey);
  if (!apiKey) {
    return {
      ok: false,
      status: 503,
      error: 'Firebase authentication verification is not configured on the server.',
    };
  }

  const fetchImpl = options.fetchImpl ?? fetch;
  const timeoutMs = options.timeoutMs ?? 8_000;
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), timeoutMs);

  try {
    const response = await fetchImpl(
      `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${encodeURIComponent(apiKey)}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ idToken: trimmedToken }),
        signal: controller.signal,
      }
    );

    const data = (await response.json().catch(() => ({}))) as IdentityToolkitLookupResponse;
    if (!response.ok) {
      if (response.status === 400 || response.status === 401 || response.status === 403) {
        return {
          ok: false,
          status: 401,
          error: 'Session token is invalid or expired. Sign in again to continue.',
        };
      }
      return {
        ok: false,
        status: 502,
        error: 'Unable to verify session token with authentication service.',
      };
    }

    const user = Array.isArray(data.users) ? data.users[0] : undefined;
    if (!user || typeof user.localId !== 'string' || !user.localId.trim()) {
      return {
        ok: false,
        status: 401,
        error: 'Session token did not resolve to an active account.',
      };
    }
    if (user.disabled === true) {
      return {
        ok: false,
        status: 401,
        error: 'This account has been disabled.',
      };
    }

    return {
      ok: true,
      user: {
        uid: user.localId,
        email: typeof user.email === 'string' ? user.email : undefined,
        emailVerified: user.emailVerified === true,
      },
    };
  } catch (err: unknown) {
    if (controller.signal.aborted || (err instanceof Error && err.name === 'AbortError')) {
      return {
        ok: false,
        status: 504,
        error: 'Session verification timed out. Please try again.',
      };
    }
    return {
      ok: false,
      status: 502,
      error: 'Unable to reach session verification service.',
    };
  } finally {
    clearTimeout(timeoutId);
  }
}
