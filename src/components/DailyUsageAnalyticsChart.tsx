import React from 'react';
import { BarChart3, ShieldAlert, Smartphone } from 'lucide-react';
import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useI18n } from '../i18n/LocaleProvider';
import { usePowerMode } from '../shared/context/PowerModeContext';
import {
  DailyUsageChartPoint,
  UsageAnalyticsSummary,
  formatAxisMinutes,
  formatDurationCompact,
} from '../utils/usageAnalytics';
import { SkeletonUsageChart, useDelayedSkeleton } from './ui/Skeleton';

interface DailyUsageAnalyticsChartProps {
  summary: UsageAnalyticsSummary;
  isDark?: boolean;
  loading?: boolean;
  deviceLabel?: string;
  onOpenPolicySimulator?: () => void;
  className?: string;
}

interface CustomTooltipProps {
  active?: boolean;
  payload?: Array<{ payload?: DailyUsageChartPoint }>;
  isDark: boolean;
  tr: (text: string, vars?: Record<string, string | number>) => string;
}

const UsageTooltipContent: React.FC<CustomTooltipProps> = ({ active, payload, isDark, tr }) => {
  if (!active || !payload || payload.length === 0) return null;
  const point = payload[0]?.payload;
  if (!point) return null;

  return (
    <div
      className={`rounded-xl border px-3 py-2.5 text-xs shadow-sm ${
        isDark
          ? 'border-slate-700 bg-slate-900 text-slate-100'
          : 'border-slate-200 bg-white text-slate-900'
      }`}
    >
      <div className="font-semibold flex items-center justify-between gap-3">
        <span>
          {point.weekdayLabel} · {point.date}
        </span>
        {point.isToday && (
          <span className="text-[11px] font-semibold text-sky-600 dark:text-sky-400">
            {tr('Today')}
          </span>
        )}
      </div>
      <div className="mt-1.5 space-y-1 tabular-nums">
        <div className="flex items-center justify-between gap-4">
          <span className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300">
            <span className="h-2.5 w-2.5 rounded-xs bg-sky-600 dark:bg-sky-400" aria-hidden="true" />
            <span>{tr('Screen Time')}</span>
          </span>
          <span className="font-mono font-semibold text-slate-900 dark:text-white">
            {formatDurationCompact(point.screenTimeSeconds)}
          </span>
        </div>
        <div className="flex items-center justify-between gap-4">
          <span className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300">
            <span className="h-2 w-2 rounded-full bg-rose-600 dark:bg-rose-400" aria-hidden="true" />
            <span>{tr('App Block Events')}</span>
          </span>
          <span className="font-mono font-semibold text-rose-700 dark:text-rose-300">
            {point.blockedEvents}
          </span>
        </div>
      </div>
    </div>
  );
};

export const DailyUsageAnalyticsChart: React.FC<DailyUsageAnalyticsChartProps> = ({
  summary,
  isDark = false,
  loading = false,
  deviceLabel,
  onOpenPolicySimulator,
  className = '',
}) => {
  const { tr } = useI18n();
  const { isLowBattery, prefersReducedMotion } = usePowerMode();
  const showSkeleton = useDelayedSkeleton(loading && !summary.hasAnyData);

  if (showSkeleton) {
    return <SkeletonUsageChart label={tr('Loading 7-day usage analytics...')} />;
  }

  const animateChart = !isLowBattery && !prefersReducedMotion;
  const barFill = isDark ? '#38bdf8' : '#0284c7';
  const lineStroke = isDark ? '#fb7185' : '#e11d48';
  const gridStroke = isDark ? '#1e293b' : '#e2e8f0';
  const axisTickColor = isDark ? '#94a3b8' : '#475569';
  const sourceLabel =
    summary.sourceKind === 'android_synced'
      ? tr('Synced Android UsageStats')
      : tr('Device Simulator History');

  return (
    <section
      className={`surface p-5 min-w-0 space-y-4 ${className}`}
      aria-label={tr('Daily Usage Analytics (Last 7 Days)')}
      data-testid="daily-usage-analytics-chart"
    >
      <div className="flex flex-col sm:flex-row sm:items-start sm:justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <div className="flex items-center gap-2">
            <BarChart3 className="h-4 w-4 text-sky-600 dark:text-sky-400 shrink-0" aria-hidden="true" />
            <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
              {tr('Daily Usage Analytics (Last 7 Days)')}
            </h3>
          </div>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            {tr('Screen time minutes (bars, left axis) compared against enforced app block events (line, right axis).')}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs shrink-0">
          <span className="inline-flex items-center gap-1.5 font-medium text-slate-700 dark:text-slate-300">
            <span className="h-2.5 w-2.5 rounded-xs bg-sky-600 dark:bg-sky-400 shrink-0" aria-hidden="true" />
            <span>{tr('Screen Time')}</span>
          </span>
          <span className="inline-flex items-center gap-1.5 font-medium text-slate-700 dark:text-slate-300">
            <span className="relative inline-flex items-center justify-center w-3.5 h-2.5 shrink-0" aria-hidden="true">
              <span className="h-0.5 w-full bg-rose-600 dark:bg-rose-400" />
              <span className="absolute h-2 w-2 rounded-full bg-rose-600 dark:bg-rose-400" />
            </span>
            <span>{tr('App Block Events')}</span>
          </span>
          <span className="text-slate-400 dark:text-slate-600 hidden sm:inline" aria-hidden="true">
            ·
          </span>
          <span className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-600 dark:text-slate-400">
            <Smartphone className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            <span>
              {deviceLabel ? `${deviceLabel} · ` : ''}
              {sourceLabel}
            </span>
          </span>
        </div>
      </div>

      {/* Summary KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700/80">
          <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">
            {tr('7d Screen Time')}
          </div>
          <div
            className="text-base font-bold text-slate-900 dark:text-slate-100 mt-1 tabular-nums"
            data-testid="usage-kpi-7d-screentime"
          >
            {formatDurationCompact(summary.totalScreenTimeSeconds)}
          </div>
        </div>

        <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700/80">
          <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">
            {tr('Daily Average')}
          </div>
          <div
            className="text-base font-bold text-sky-700 dark:text-sky-400 mt-1 tabular-nums"
            data-testid="usage-kpi-daily-avg"
          >
            {formatDurationCompact(summary.averageScreenTimeSeconds)}
          </div>
        </div>

        <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700/80">
          <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">
            {tr('7d App Blocks')}
          </div>
          <div
            className="text-base font-bold text-rose-700 dark:text-rose-400 mt-1 tabular-nums"
            data-testid="usage-kpi-7d-blocks"
          >
            {summary.totalBlockedEvents}
          </div>
        </div>

        <div className="p-3.5 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-700/80">
          <div className="text-[11px] font-medium text-slate-600 dark:text-slate-400">
            {tr('Blocked Today')}
          </div>
          <div
            className="text-base font-bold text-slate-900 dark:text-slate-100 mt-1 tabular-nums"
            data-testid="usage-kpi-today-blocks"
          >
            {summary.blockedToday}
          </div>
        </div>
      </div>

      {!summary.hasAnyData && (
        <div
          className="rounded-xl border border-dashed border-slate-300 dark:border-slate-700 bg-slate-50/70 dark:bg-slate-900/40 px-4 py-3 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-2.5 text-xs"
          data-testid="usage-chart-empty-notice"
        >
          <div className="flex items-start gap-2 min-w-0 text-slate-600 dark:text-slate-300">
            <ShieldAlert className="h-4 w-4 text-slate-500 dark:text-slate-400 shrink-0 mt-0.5" aria-hidden="true" />
            <span>
              {summary.sourceKind === 'android_synced'
                ? tr('No screen time synced yet. On your phone, open Admin → System and grant Usage data access, then sync again.')
                : tr('No screen time or app block events recorded across the last 7 days yet. Data fills in as your phone syncs UsageStats or as you test blocks in the Policy Simulator.')}
            </span>
          </div>
          {onOpenPolicySimulator && (
            <button
              type="button"
              onClick={onOpenPolicySimulator}
              className="min-h-9 px-3 py-1.5 rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-800 hover:bg-slate-50 dark:hover:bg-slate-700 text-xs font-semibold text-slate-800 dark:text-slate-100 whitespace-nowrap shrink-0"
            >
              {tr('Open Policy Simulator')}
            </button>
          )}
        </div>
      )}

      {/* Dual-Axis Combo Bar + Line Chart */}
      <div dir="ltr" className="w-full h-[240px] min-w-0" data-testid="daily-usage-combo-canvas">
        <ResponsiveContainer width="100%" height="100%">
          <ComposedChart data={summary.points} margin={{ top: 12, right: 10, left: 12, bottom: 2 }}>
            <CartesianGrid strokeDasharray="3 3" stroke={gridStroke} vertical={false} />
            <XAxis
              dataKey="shortDateLabel"
              tick={{ fontSize: 11, fill: axisTickColor }}
              tickLine={false}
              axisLine={{ stroke: gridStroke }}
            />
            <YAxis
              yAxisId="left"
              allowDecimals={false}
              width={58}
              tickFormatter={(v: number) => formatAxisMinutes(v)}
              tick={{ fontSize: 11, fill: axisTickColor }}
              tickLine={false}
              axisLine={false}
            />
            <YAxis
              yAxisId="right"
              orientation="right"
              allowDecimals={false}
              width={36}
              tick={{ fontSize: 11, fill: lineStroke }}
              tickLine={false}
              axisLine={false}
            />
            <Tooltip
              cursor={{ fill: isDark ? 'rgba(148, 163, 184, 0.08)' : 'rgba(15, 23, 42, 0.04)' }}
              content={<UsageTooltipContent isDark={isDark} tr={tr} />}
            />
            <Bar
              yAxisId="left"
              dataKey="screenTimeMinutes"
              name={tr('Screen Time')}
              fill={barFill}
              radius={[4, 4, 0, 0]}
              maxBarSize={26}
              isAnimationActive={animateChart}
            />
            <Line
              yAxisId="right"
              type="monotone"
              dataKey="blockedEvents"
              name={tr('App Block Events')}
              stroke={lineStroke}
              strokeWidth={2.5}
              dot={{ r: 3.5, fill: lineStroke, stroke: isDark ? '#0f172a' : '#ffffff', strokeWidth: 1.5 }}
              activeDot={{ r: 5.5, fill: lineStroke, stroke: isDark ? '#0f172a' : '#ffffff', strokeWidth: 2 }}
              isAnimationActive={animateChart}
            />
          </ComposedChart>
        </ResponsiveContainer>
      </div>
    </section>
  );
};
