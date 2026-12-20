/**
 * Centralized contextual warning logger for recoverable client/storage fallbacks.
 * Avoids silent catch blocks while keeping optional storage and clipboard APIs non-fatal.
 */
export function logRecoverableError(scope: string, error: unknown): void {
  const detail = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  if (typeof console !== 'undefined' && typeof console.warn === 'function') {
    console.warn(`[${scope}]`, detail);
  }
}

export function extractErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof Error && error.message.trim()) {
    return error.message.trim();
  }
  return fallback;
}
