import {
  Ban,
  Fingerprint,
  ListChecks,
  RotateCcw,
  Smartphone,
  ZapOff,
  type LucideIcon,
} from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import type { MessageKey } from '../i18n/messages';
import { SpatialTiltCard } from './MotionPrimitives';

interface Feature {
  titleKey: MessageKey;
  bodyKey: MessageKey;
  Icon: LucideIcon;
}

const FEATURES: Feature[] = [
  { titleKey: 'features.survives.title', bodyKey: 'features.survives.body', Icon: RotateCcw },
  { titleKey: 'features.porn.title', bodyKey: 'features.porn.body', Icon: Ban },
  { titleKey: 'features.social.title', bodyKey: 'features.social.body', Icon: Smartphone },
  { titleKey: 'features.allowlist.title', bodyKey: 'features.allowlist.body', Icon: ListChecks },
  { titleKey: 'features.tamper.title', bodyKey: 'features.tamper.body', Icon: Fingerprint },
  { titleKey: 'features.willpower.title', bodyKey: 'features.willpower.body', Icon: ZapOff },
];

export function FeaturesView() {
  const { t } = useI18n();

  return (
    <section aria-labelledby="features-heading" className="pt-2">
      <div className="max-w-2xl">
        <div className="inline-flex items-center gap-2 border-s-2 border-sky-500 ps-2.5 font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
          {t('features.eyebrow')}
        </div>
        <h2
          id="features-heading"
          className="font-display mt-3 text-[24px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[30px]"
        >
          {t('features.title')}
        </h2>
        <p className="mt-2.5 text-sm leading-relaxed text-slate-600 dark:text-slate-400">
          {t('features.lead')}
        </p>
      </div>

      <div className="mt-7 grid gap-5 sm:grid-cols-2 lg:grid-cols-3">
        {FEATURES.map(({ titleKey, bodyKey, Icon }, index) => (
          <SpatialTiltCard
            key={titleKey}
            index={index}
            maxTiltDeg={5}
            className="surface group p-5 sm:p-6"
          >
            <div className="flex items-start justify-between gap-3">
              <span className="inline-flex h-11 w-11 items-center justify-center rounded-xl border border-slate-200/90 bg-gradient-to-br from-sky-50 via-white to-slate-100 text-sky-700 shadow-sm transition-transform duration-150 ease-[cubic-bezier(0.16,1,0.3,1)] group-hover:scale-105 dark:border-white/15 dark:from-sky-500/20 dark:via-slate-800/90 dark:to-slate-900 dark:text-sky-300">
                <Icon className="h-5 w-5" strokeWidth={1.9} aria-hidden="true" />
              </span>
              <div className="flex items-center gap-2">
                {index === 0 && (
                  <span className="rounded-md border border-amber-300/80 bg-amber-50/90 px-2 py-0.5 font-mono text-[10px] font-semibold uppercase tracking-wider text-amber-800 rtl:font-sans rtl:tracking-normal dark:border-amber-500/30 dark:bg-amber-500/15 dark:text-amber-300">
                    {t('features.tag')}
                  </span>
                )}
                <span className="font-mono text-[11px] font-semibold tabular-nums text-slate-400 transition-colors group-hover:text-sky-600 dark:text-slate-500 dark:group-hover:text-sky-400">
                  {String(index + 1).padStart(2, '0')}
                </span>
              </div>
            </div>
            <h3 className="font-display mt-4 text-[16px] font-bold leading-snug text-slate-900 dark:text-white">
              {t(titleKey)}
            </h3>
            <p className="mt-2 text-[13px] leading-relaxed text-slate-600 dark:text-slate-400">
              {t(bodyKey)}
            </p>
          </SpatialTiltCard>
        ))}
      </div>
    </section>
  );
}
