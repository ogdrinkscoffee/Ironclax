import React, { useEffect, useState } from 'react';
import { usePowerMode } from '../../shared/context/PowerModeContext';
import { SKELETON_DELAY_MS, shouldAnimateSkeleton } from '../../utils/skeletonDelay';

interface SkeletonProps {
  className?: string;
  rounded?: 'sm' | 'md' | 'lg' | 'xl' | 'full';
}

const ROUNDED_MAP = {
  sm: 'rounded',
  md: 'rounded-md',
  lg: 'rounded-lg',
  xl: 'rounded-xl',
  full: 'rounded-full',
} as const;

export function useDelayedSkeleton(loading: boolean, delayMs: number = SKELETON_DELAY_MS): boolean {
  const [visible, setVisible] = useState(loading && delayMs <= 0);

  useEffect(() => {
    if (!loading) {
      setVisible(false);
      return;
    }
    if (delayMs <= 0) {
      setVisible(true);
      return;
    }
    const timer = window.setTimeout(() => setVisible(true), delayMs);
    return () => window.clearTimeout(timer);
  }, [loading, delayMs]);

  return loading && visible;
}

export const Skeleton: React.FC<SkeletonProps> = ({ className = '', rounded = 'md' }) => {
  const { isLowBattery, prefersReducedMotion } = usePowerMode();
  const animate = shouldAnimateSkeleton({ isLowBattery, prefersReducedMotion });

  return (
    <span
      aria-hidden="true"
      data-skeleton-bone=""
      data-skeleton-static={animate ? undefined : 'true'}
      className={`block ${ROUNDED_MAP[rounded]} ${className}`}
    />
  );
};

export const SkeletonText: React.FC<{ lines?: number; className?: string }> = ({
  lines = 3,
  className = '',
}) => (
  <div className={`space-y-2 ${className}`} aria-hidden="true">
    {Array.from({ length: lines }).map((_, idx) => (
      <Skeleton
        key={idx}
        className={`h-3.5 ${idx === lines - 1 ? 'w-3/5' : idx % 2 === 0 ? 'w-full' : 'w-11/12'}`}
      />
    ))}
  </div>
);

export const SkeletonCard: React.FC<{ className?: string; lines?: number }> = ({
  className = '',
  lines = 2,
}) => (
  <div
    className={`rounded-xl border border-slate-200 dark:border-slate-700/80 bg-slate-50/70 dark:bg-slate-800/50 p-4 space-y-2.5 ${className}`}
    aria-hidden="true"
  >
    <Skeleton className="h-3 w-24" />
    <Skeleton className="h-5 w-28" />
    {lines > 0 && <SkeletonText lines={lines} />}
  </div>
);

export const SkeletonDeviceRow: React.FC<{ className?: string }> = ({ className = '' }) => (
  <div
    className={`flex items-center justify-between gap-3 rounded-xl border border-slate-200 dark:border-slate-700/80 bg-white dark:bg-slate-900/60 p-3.5 ${className}`}
    aria-hidden="true"
  >
    <div className="flex items-center gap-3 min-w-0 flex-1">
      <Skeleton rounded="lg" className="h-9 w-9 shrink-0" />
      <div className="space-y-1.5 min-w-0 flex-1">
        <Skeleton className="h-3.5 w-36 max-w-full" />
        <Skeleton className="h-3 w-48 max-w-full" />
      </div>
    </div>
    <Skeleton rounded="lg" className="h-7 w-20 shrink-0" />
  </div>
);

export const SkeletonTelemetryGrid: React.FC<{ label: string }> = ({ label }) => (
  <div
    role="status"
    aria-busy="true"
    aria-label={label}
    data-testid="skeleton-telemetry-grid"
    className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-3"
  >
    <span className="sr-only">{label}</span>
    {[0, 1, 2, 3].map((idx) => (
      <div
        key={idx}
        className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/70 border border-slate-200 dark:border-slate-700 space-y-2.5"
      >
        <Skeleton className="h-3 w-28" />
        <Skeleton className="h-5 w-24" />
        <Skeleton className="h-3 w-36 max-w-full" />
      </div>
    ))}
  </div>
);

export const SkeletonPromptCard: React.FC<{ label: string }> = ({ label }) => (
  <div
    role="status"
    aria-busy="true"
    aria-label={label}
    data-testid="skeleton-prompt-card"
    className="pt-3 border-t border-slate-100 dark:border-slate-800 space-y-2.5"
  >
    <span className="sr-only">{label}</span>
    <div className="flex items-center gap-2">
      <Skeleton className="h-4 w-20" />
      <Skeleton className="h-3.5 w-44 max-w-full" />
    </div>
    <Skeleton className="h-4 w-full" />
    <Skeleton className="h-4 w-4/5" />
    <Skeleton className="h-3.5 w-3/5" />
    <div className="flex gap-2 pt-1">
      <Skeleton rounded="lg" className="h-10 w-40" />
      <Skeleton rounded="lg" className="h-10 w-44" />
    </div>
  </div>
);

export const SkeletonAppShell: React.FC<{ label?: string }> = ({
  label = 'Loading Ironclax OS...',
}) => (
  <div
    role="status"
    aria-busy="true"
    aria-label={label}
    data-testid="skeleton-app-shell"
    className="min-h-screen bg-[var(--page-bg)] text-slate-900 dark:text-slate-100 flex flex-col"
  >
    <span className="sr-only">{label}</span>
    <header className="border-b border-slate-200/80 dark:border-white/10 px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
      <div className="flex items-center gap-2.5">
        <Skeleton rounded="lg" className="h-9 w-9 shrink-0" />
        <Skeleton className="h-4 w-28" />
      </div>
      <div className="flex items-center gap-2">
        <Skeleton rounded="lg" className="h-9 w-9" />
        <Skeleton rounded="lg" className="h-9 w-24" />
        <Skeleton rounded="lg" className="h-9 w-20 hidden sm:block" />
      </div>
    </header>
    <div className="flex-1 w-full max-w-6xl mx-auto px-4 sm:px-6 py-8 grid grid-cols-1 lg:grid-cols-[240px_1fr] gap-6">
      <aside className="hidden lg:block space-y-2.5">
        {[0, 1, 2, 3, 4].map((idx) => (
          <Skeleton key={idx} rounded="lg" className="h-10 w-full" />
        ))}
      </aside>
      <main className="space-y-5 min-w-0">
        <div className="surface p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-2 min-w-0 flex-1 max-w-md">
              <Skeleton className="h-5 w-52 max-w-full" />
              <Skeleton className="h-3.5 w-full" />
            </div>
            <Skeleton rounded="lg" className="h-10 w-28 shrink-0" />
          </div>
          <div className="pt-4 border-t border-slate-100 dark:border-slate-800 grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-3">
            {[0, 1, 2, 3].map((idx) => (
              <SkeletonCard key={idx} lines={1} />
            ))}
          </div>
        </div>
        <div className="surface p-5 space-y-3">
          <Skeleton className="h-4 w-44" />
          <SkeletonDeviceRow />
          <SkeletonDeviceRow />
        </div>
      </main>
    </div>
  </div>
);

export const SkeletonUsageChart: React.FC<{ label?: string }> = ({
  label = 'Loading 7-day usage analytics...',
}) => (
  <div
    role="status"
    aria-busy="true"
    aria-label={label}
    data-testid="skeleton-usage-chart"
    className="surface p-5 space-y-4"
  >
    <span className="sr-only">{label}</span>
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div className="space-y-1.5 min-w-0 flex-1 max-w-sm">
        <Skeleton className="h-4 w-56 max-w-full" />
        <Skeleton className="h-3 w-72 max-w-full" />
      </div>
      <div className="flex items-center gap-3">
        <Skeleton className="h-3.5 w-24" />
        <Skeleton className="h-3.5 w-28" />
      </div>
    </div>
    <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
      {[0, 1, 2, 3].map((idx) => (
        <div
          key={idx}
          className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700/80 space-y-2"
        >
          <Skeleton className="h-3 w-20" />
          <Skeleton className="h-5 w-16" />
        </div>
      ))}
    </div>
    <div className="h-[220px] rounded-xl border border-slate-200/80 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-900/40 px-5 py-4 flex items-end justify-between gap-3">
      {[38, 62, 48, 84, 54, 70, 44].map((pct, idx) => (
        <div key={idx} className="flex-1 flex flex-col items-center justify-end gap-2 h-full">
          <div className="w-full max-w-[26px] flex-1 flex items-end">
            <div className="w-full" style={{ height: `${pct}%` }}>
              <Skeleton rounded="sm" className="h-full w-full" />
            </div>
          </div>
          <Skeleton className="h-2.5 w-9" />
        </div>
      ))}
    </div>
  </div>
);

