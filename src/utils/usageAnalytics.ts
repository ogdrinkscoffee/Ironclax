import type { CloudDeviceSnapshot } from './cloudSyncEngine';
import {
  DailyUsageStat,
  KioskState,
  getLocalDateIso,
  normalizeDailyUsageHistory,
  sumAppUsageSeconds,
} from './kioskEngine';
import { getRecentDates } from './selfImprovementEngine';

export interface DailyUsageChartPoint {
  date: string;
  shortDateLabel: string;
  weekdayLabel: string;
  screenTimeSeconds: number;
  screenTimeMinutes: number;
  blockedEvents: number;
  isToday: boolean;
}

export interface UsageAnalyticsSummary {
  points: DailyUsageChartPoint[];
  totalScreenTimeSeconds: number;
  averageScreenTimeSeconds: number;
  totalBlockedEvents: number;
  blockedToday: number;
  screenTimeTodaySeconds: number;
  hasAnyData: boolean;
  sourceKind: 'android_synced' | 'web_simulator';
}

export function formatDurationCompact(totalSeconds: number): string {
  const clamped = Math.max(0, Math.round(totalSeconds));
  if (clamped === 0) return '0m';
  if (clamped < 60) return `${clamped}s`;
  const totalMins = Math.floor(clamped / 60);
  const hours = Math.floor(totalMins / 60);
  const mins = totalMins % 60;
  if (hours === 0) return `${mins}m`;
  if (mins === 0) return `${hours}h`;
  return `${hours}h ${mins}m`;
}

export function formatAxisMinutes(minutes: number): string {
  const safe = Math.max(0, Math.round(minutes));
  if (safe < 60) return `${safe}m`;
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return m === 0 ? `${h}h` : `${h}h${m}m`;
}

function formatWeekdayShort(dateIso: string, locale = 'en-US'): string {
  const parts = dateIso.split('-').map((p) => Number.parseInt(p, 10));
  if (parts.length !== 3 || parts.some((n) => !Number.isFinite(n))) return dateIso.slice(5);
  const dt = new Date(parts[0], parts[1] - 1, parts[2], 12, 0, 0);
  try {
    return new Intl.DateTimeFormat(locale, { weekday: 'short' }).format(dt);
  } catch (err) {
    if (typeof console !== 'undefined' && typeof console.warn === 'function') {
      console.warn('[usageAnalytics:formatWeekdayShort]', err instanceof Error ? err.message : String(err));
    }
    return dateIso.slice(5);
  }
}

function mergeBucket(
  map: Map<string, { screenTimeSeconds: number; blockedEvents: number }>,
  dateIso: string,
  screenTimeSeconds: number,
  blockedEvents: number
): void {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(dateIso)) return;
  const safeScreen = Number.isFinite(screenTimeSeconds)
    ? Math.max(0, Math.min(86400, Math.round(screenTimeSeconds)))
    : 0;
  const safeBlocks = Number.isFinite(blockedEvents)
    ? Math.max(0, Math.min(100000, Math.round(blockedEvents)))
    : 0;
  const prev = map.get(dateIso);
  map.set(dateIso, {
    screenTimeSeconds: prev ? Math.max(prev.screenTimeSeconds, safeScreen) : safeScreen,
    blockedEvents: prev ? Math.max(prev.blockedEvents, safeBlocks) : safeBlocks,
  });
}

export function build7DayUsageAnalytics(options: {
  remoteDevice?: CloudDeviceSnapshot | null;
  localKioskState: KioskState;
  anchorDate?: Date;
  locale?: string;
}): UsageAnalyticsSummary {
  const { remoteDevice = null, localKioskState, anchorDate = new Date(), locale = 'en' } = options;
  const dates = getRecentDates(7, anchorDate);
  const todayIso = dates[dates.length - 1];
  const intlLocale = locale === 'ar' ? 'ar-EG' : 'en-US';

  const sourceKind: 'android_synced' | 'web_simulator' =
    remoteDevice?.platform === 'android' ? 'android_synced' : 'web_simulator';

  const buckets = new Map<string, { screenTimeSeconds: number; blockedEvents: number }>();

  const seedFromHistory = (entries: DailyUsageStat[] | undefined) => {
    for (const entry of normalizeDailyUsageHistory(entries)) {
      mergeBucket(buckets, entry.date, entry.screenTimeSeconds, entry.blockedEvents);
    }
  };

  if (remoteDevice) {
    seedFromHistory(remoteDevice.dailyUsageHistory);
    // If the synced cloud doc is a simulator device whose dailyUsageHistory wasn't written yet,
    // also merge local simulator history so existing multi-day local data stays visible.
    if (remoteDevice.platform !== 'android' && (!remoteDevice.dailyUsageHistory || remoteDevice.dailyUsageHistory.length === 0)) {
      seedFromHistory(localKioskState.dailyUsageHistory);
    }
    const remoteDateIso =
      typeof remoteDevice.updatedAt === 'number' && Number.isFinite(remoteDevice.updatedAt) && remoteDevice.updatedAt > 0
        ? getLocalDateIso(remoteDevice.updatedAt)
        : todayIso;
    const remoteScreenSecs = sumAppUsageSeconds(remoteDevice.appUsageSeconds);
    const remoteBlocked = Math.max(0, Math.min(100000, Math.round(remoteDevice.blockedAttemptsToday ?? 0)));
    if (remoteScreenSecs > 0 || remoteBlocked > 0) {
      mergeBucket(buckets, remoteDateIso, remoteScreenSecs, remoteBlocked);
    }
  } else {
    seedFromHistory(localKioskState.dailyUsageHistory);
    const localDateIso = /^\d{4}-\d{2}-\d{2}$/.test(localKioskState.usageDateIso)
      ? localKioskState.usageDateIso
      : todayIso;
    const localScreenSecs = sumAppUsageSeconds(localKioskState.appUsageSeconds);
    const localBlocked = Math.max(0, Math.min(100000, Math.round(localKioskState.blockedAttemptsToday ?? 0)));
    if (localScreenSecs > 0 || localBlocked > 0) {
      mergeBucket(buckets, localDateIso, localScreenSecs, localBlocked);
    }
  }

  let totalScreenTimeSeconds = 0;
  let totalBlockedEvents = 0;

  const points: DailyUsageChartPoint[] = dates.map((dateIso) => {
    const bucket = buckets.get(dateIso) ?? { screenTimeSeconds: 0, blockedEvents: 0 };
    totalScreenTimeSeconds += bucket.screenTimeSeconds;
    totalBlockedEvents += bucket.blockedEvents;
    const screenTimeMinutes =
      bucket.screenTimeSeconds <= 0
        ? 0
        : Math.round((bucket.screenTimeSeconds / 60) * 10) / 10;

    return {
      date: dateIso,
      shortDateLabel: dateIso.slice(5),
      weekdayLabel: formatWeekdayShort(dateIso, intlLocale),
      screenTimeSeconds: bucket.screenTimeSeconds,
      screenTimeMinutes,
      blockedEvents: bucket.blockedEvents,
      isToday: dateIso === todayIso,
    };
  });

  const todayPoint = points[points.length - 1];
  const hasAnyData = points.some((p) => p.screenTimeSeconds > 0 || p.blockedEvents > 0);

  return {
    points,
    totalScreenTimeSeconds,
    averageScreenTimeSeconds: Math.round(totalScreenTimeSeconds / 7),
    totalBlockedEvents,
    blockedToday: todayPoint?.blockedEvents ?? 0,
    screenTimeTodaySeconds: todayPoint?.screenTimeSeconds ?? 0,
    hasAnyData,
    sourceKind,
  };
}
