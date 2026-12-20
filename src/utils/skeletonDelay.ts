export const SKELETON_DELAY_MS = 100;

export function shouldShowSkeleton(options: {
  loading: boolean;
  elapsedMs: number;
  delayMs?: number;
}): boolean {
  if (!options.loading) return false;
  const threshold = Math.max(0, options.delayMs ?? SKELETON_DELAY_MS);
  return options.elapsedMs >= threshold;
}

export function shouldAnimateSkeleton(options: {
  isLowBattery: boolean;
  prefersReducedMotion: boolean;
}): boolean {
  return !options.isLowBattery && !options.prefersReducedMotion;
}
