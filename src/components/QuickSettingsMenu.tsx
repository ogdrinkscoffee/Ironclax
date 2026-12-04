import React, { useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  Check,
  Languages,
  Layers,
  Moon,
  Settings2,
  Square,
  Sun,
  X,
} from 'lucide-react';
import { Locale } from '../i18n/messages';
import { useI18n } from '../i18n/LocaleProvider';
import { useButtonStyle } from '../utils/buttonStyle';
import { EASE_SETTLE } from './MotionPrimitives';

interface QuickSettingsMenuProps {
  isDark: boolean;
  onToggleTheme: () => void;
  className?: string;
  triggerClassName?: string;
}

export const QuickSettingsMenu: React.FC<QuickSettingsMenuProps> = ({
  isDark,
  onToggleTheme,
  className = '',
  triggerClassName = '',
}) => {
  const { locale, setLocale, tr, t } = useI18n();
  const { is3d, toggleButtonStyle } = useButtonStyle();
  const [isOpen, setIsOpen] = useState(false);
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    const handlePointerDown = (event: PointerEvent) => {
      if (!containerRef.current?.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setIsOpen(false);
    };
    document.addEventListener('pointerdown', handlePointerDown);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('pointerdown', handlePointerDown);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen]);

  return (
    <div className={`relative ${className}`} ref={containerRef}>
      <button
        type="button"
        data-testid="quick-settings-trigger"
        aria-label={tr('Quick Settings (Language, 3D style, Theme)')}
        title={tr('Quick Settings')}
        aria-haspopup="dialog"
        aria-expanded={isOpen}
        onClick={() => setIsOpen((prev) => !prev)}
        className={`inline-flex h-9 w-9 items-center justify-center rounded-xl border transition-colors sm:h-10 sm:w-10 ${
          isOpen
            ? 'border-sky-300 bg-sky-50 text-sky-700 dark:border-sky-800 dark:bg-sky-950/60 dark:text-sky-300'
            : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-200 dark:hover:bg-white/[0.08]'
        } ${triggerClassName}`.trim()}
      >
        <Settings2 className="h-4 w-4 shrink-0" aria-hidden="true" />
      </button>

      <AnimatePresence>
        {isOpen && (
          <motion.div
            role="dialog"
            aria-label={tr('Quick Settings')}
            data-testid="quick-settings-popover"
            initial={{ opacity: 0, y: -6, scale: 0.95 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: -6, scale: 0.95 }}
            transition={{ duration: 0.16, ease: EASE_SETTLE }}
            className="absolute end-0 top-full z-50 mt-2 w-72 origin-top-right overflow-hidden rounded-2xl border border-slate-200/90 bg-white/95 p-3.5 shadow-2xl backdrop-blur-xl rtl:origin-top-left dark:border-white/10 dark:bg-[#0d131b]/95"
          >
            {/* Header */}
            <div className="mb-3 flex items-center justify-between border-b border-slate-100 pb-2.5 dark:border-white/[0.08]">
              <div className="flex items-center gap-2">
                <Settings2 className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                <span className="font-display text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                  {tr('Quick Settings')}
                </span>
              </div>
              <button
                type="button"
                onClick={() => setIsOpen(false)}
                aria-label={tr('Close')}
                className="inline-flex h-7 w-7 items-center justify-center rounded-lg text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-white/[0.06] dark:hover:text-slate-200"
              >
                <X className="h-3.5 w-3.5" aria-hidden="true" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              {/* Language Section */}
              <div>
                <div className="mb-1.5 flex items-center gap-1.5 font-medium text-slate-600 dark:text-slate-300">
                  <Languages className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  <span>{t('lang.label')}</span>
                </div>
                <div className="grid grid-cols-2 gap-1.5 rounded-xl border border-slate-200/70 bg-slate-50/70 p-1 dark:border-white/[0.06] dark:bg-white/[0.03]">
                  {(
                    [
                      { code: 'en', label: t('lang.toEnglish') },
                      { code: 'ar', label: t('lang.toArabic') },
                    ] as { code: Locale; label: string }[]
                  ).map((option) => (
                    <button
                      key={option.code}
                      type="button"
                      lang={option.code}
                      onClick={() => setLocale(option.code)}
                      className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-semibold transition-all ${
                        locale === option.code
                          ? 'bg-white text-sky-700 shadow-xs dark:bg-sky-950 dark:text-sky-300'
                          : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                      }`}
                    >
                      {locale === option.code && (
                        <Check className="h-3 w-3 shrink-0" aria-hidden="true" />
                      )}
                      <span>{option.label}</span>
                    </button>
                  ))}
                </div>
              </div>

              {/* Button Style Section */}
              <div>
                <div className="mb-1.5 flex items-center gap-1.5 font-medium text-slate-600 dark:text-slate-300">
                  <Layers className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  <span>{tr('Button Style')}</span>
                </div>
                <div className="grid grid-cols-2 gap-1.5 rounded-xl border border-slate-200/70 bg-slate-50/70 p-1 dark:border-white/[0.06] dark:bg-white/[0.03]">
                  <button
                    type="button"
                    onClick={() => {
                      if (!is3d) toggleButtonStyle();
                    }}
                    className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-semibold transition-all ${
                      is3d
                        ? 'bg-white text-sky-700 shadow-xs dark:bg-sky-950 dark:text-sky-300'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                    }`}
                  >
                    <Layers className="h-3 w-3 shrink-0" aria-hidden="true" />
                    <span>{tr('3D Tactile')}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (is3d) toggleButtonStyle();
                    }}
                    className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-semibold transition-all ${
                      !is3d
                        ? 'bg-white text-sky-700 shadow-xs dark:bg-sky-950 dark:text-sky-300'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                    }`}
                  >
                    <Square className="h-3 w-3 shrink-0" aria-hidden="true" />
                    <span>{tr('2D Flat')}</span>
                  </button>
                </div>
              </div>

              {/* Theme Section */}
              <div>
                <div className="mb-1.5 flex items-center gap-1.5 font-medium text-slate-600 dark:text-slate-300">
                  <Sun className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  <span>{tr('Appearance')}</span>
                </div>
                <div className="grid grid-cols-2 gap-1.5 rounded-xl border border-slate-200/70 bg-slate-50/70 p-1 dark:border-white/[0.06] dark:bg-white/[0.03]">
                  <button
                    type="button"
                    onClick={() => {
                      if (isDark) onToggleTheme();
                    }}
                    className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-semibold transition-all ${
                      !isDark
                        ? 'bg-white text-amber-700 shadow-xs dark:bg-slate-800 dark:text-amber-300'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                    }`}
                  >
                    <Sun className="h-3 w-3 shrink-0" aria-hidden="true" />
                    <span>{t('theme.lightMode')}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (!isDark) onToggleTheme();
                    }}
                    className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-1.5 text-xs font-semibold transition-all ${
                      isDark
                        ? 'bg-white text-sky-700 shadow-xs dark:bg-sky-950 dark:text-sky-300'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                    }`}
                  >
                    <Moon className="h-3 w-3 shrink-0" aria-hidden="true" />
                    <span>{t('theme.darkMode')}</span>
                  </button>
                </div>
              </div>
            </div>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
};
