import React, { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AnimatePresence, motion } from 'motion/react';
import {
  BatteryLow,
  Check,
  Languages,
  Layers,
  Moon,
  Settings2,
  Sun,
  X,
} from 'lucide-react';
import { Locale } from '../i18n/messages';
import { useI18n } from '../i18n/LocaleProvider';
import { usePowerMode } from '../shared/context/PowerModeContext';
import { type PowerModePreference } from '../utils/powerMode';
import { computeMobilePopoverPosition, MobilePopoverPosition } from '../utils/popoverPosition';
import { ButtonStyleToggle } from './ButtonStyleToggle';
import { EASE_SETTLE } from './MotionPrimitives';

interface QuickSettingsMenuProps {
  isDark: boolean;
  onToggleTheme: () => void;
  className?: string;
  triggerClassName?: string;
}

const MOBILE_BREAKPOINT_PX = 640;

export const QuickSettingsMenu: React.FC<QuickSettingsMenuProps> = ({
  isDark,
  onToggleTheme,
  className = '',
  triggerClassName = '',
}) => {
  const { locale, setLocale, tr, t } = useI18n();
  const { preference: powerPref, isLowBattery, setPreference: setPowerPref } = usePowerMode();
  const [isOpen, setIsOpen] = useState(false);
  const [mobilePos, setMobilePos] = useState<MobilePopoverPosition | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const triggerRef = useRef<HTMLButtonElement | null>(null);
  const popoverRef = useRef<HTMLDivElement | null>(null);

  const syncMobilePosition = useCallback(() => {
    if (typeof window === 'undefined' || window.innerWidth >= MOBILE_BREAKPOINT_PX) {
      setMobilePos(null);
      return;
    }
    const trigger = triggerRef.current;
    if (!trigger) return;
    setMobilePos(
      computeMobilePopoverPosition({
        triggerRect: trigger.getBoundingClientRect(),
        viewportWidth: window.innerWidth,
      })
    );
  }, []);

  useLayoutEffect(() => {
    if (!isOpen) return;
    syncMobilePosition();
    window.addEventListener('resize', syncMobilePosition);
    window.addEventListener('scroll', syncMobilePosition, true);
    return () => {
      window.removeEventListener('resize', syncMobilePosition);
      window.removeEventListener('scroll', syncMobilePosition, true);
    };
  }, [isOpen, syncMobilePosition]);

  useEffect(() => {
    if (!isOpen) return;
    const handlePointerDown = (event: PointerEvent) => {
      const target = event.target as Node;
      if (
        !containerRef.current?.contains(target) &&
        !popoverRef.current?.contains(target)
      ) {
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

  const handleToggle = () => {
    if (isOpen) {
      setIsOpen(false);
      return;
    }
    syncMobilePosition();
    setIsOpen(true);
  };

  const popoverCard = (
    <motion.div
      key="quick-settings-popover"
      ref={popoverRef}
      role="dialog"
      aria-label={tr('Quick Settings')}
      data-testid="quick-settings-popover"
      initial={isLowBattery ? false : { opacity: 0, y: -6, scale: 0.95 }}
      animate={{ opacity: 1, y: 0, scale: 1 }}
      exit={isLowBattery ? { opacity: 0 } : { opacity: 0, y: -6, scale: 0.95 }}
      transition={{ duration: isLowBattery ? 0 : 0.16, ease: EASE_SETTLE }}
      style={
        mobilePos
          ? {
              position: 'fixed',
              top: mobilePos.top,
              left: mobilePos.left,
              width: mobilePos.width,
            }
          : undefined
      }
      className={
        mobilePos
          ? `z-[60] origin-top overflow-hidden rounded-2xl border border-slate-200/90 p-3.5 shadow-2xl dark:border-white/10 ${
              isLowBattery
                ? 'bg-white dark:bg-[#0d131b]'
                : 'bg-white/95 backdrop-blur-xl dark:bg-[#0d131b]/95'
            }`
          : `absolute end-0 top-full z-50 mt-2 w-72 origin-top-right overflow-hidden rounded-2xl border border-slate-200/90 p-3.5 shadow-2xl rtl:origin-top-left dark:border-white/10 ${
              isLowBattery
                ? 'bg-white dark:bg-[#0d131b]'
                : 'bg-white/95 backdrop-blur-xl dark:bg-[#0d131b]/95'
            }`
      }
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

              {/* Button Style Section */}
              <div className="flex items-center justify-between gap-2 pt-0.5">
                <div className="flex items-center gap-1.5 font-medium text-slate-600 dark:text-slate-300">
                  <Layers className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  <span>{tr('Button Style')}</span>
                </div>
                <ButtonStyleToggle className="h-8 px-2.5" />
              </div>

              {/* Low Battery Mode Section */}
              <div>
                <div className="mb-1.5 flex items-center justify-between gap-2 font-medium text-slate-600 dark:text-slate-300">
                  <div className="flex items-center gap-1.5">
                    <BatteryLow
                      className={`h-3.5 w-3.5 ${
                        isLowBattery ? 'text-amber-600 dark:text-amber-400' : 'text-slate-400'
                      }`}
                      aria-hidden="true"
                    />
                    <span>{tr('Low Battery Mode')}</span>
                  </div>
                  {isLowBattery && (
                    <span
                      data-testid="power-saving-active-label"
                      className="text-[10px] font-semibold text-amber-700 dark:text-amber-300"
                    >
                      {tr('Saving active')}
                    </span>
                  )}
                </div>
                <div
                  role="group"
                  aria-label={tr('Low Battery Mode')}
                  className="grid grid-cols-3 gap-1 rounded-xl border border-slate-200/70 bg-slate-50/70 p-1 dark:border-white/[0.06] dark:bg-white/[0.03]"
                >
                  {(
                    [
                      { id: 'off', label: tr('Off') },
                      { id: 'auto', label: tr('Auto') },
                      { id: 'on', label: tr('On') },
                    ] as { id: PowerModePreference; label: string }[]
                  ).map((option) => (
                    <button
                      key={option.id}
                      type="button"
                      data-testid={`power-mode-${option.id}`}
                      aria-pressed={powerPref === option.id}
                      onClick={() => setPowerPref(option.id)}
                      className={`inline-flex items-center justify-center rounded-lg py-1.5 text-[11px] font-semibold transition-all ${
                        powerPref === option.id
                          ? 'bg-white text-sky-700 shadow-xs dark:bg-sky-950 dark:text-sky-300'
                          : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-slate-200'
                      }`}
                    >
                      {option.label}
                    </button>
                  ))}
                </div>
                {isLowBattery && (
                  <p className="mt-1 text-[10px] leading-snug text-slate-500 dark:text-slate-400">
                    {tr('Animations & polling paused to save battery.')}
                  </p>
                )}
              </div>
            </div>
          </motion.div>
  );

  const isMobilePortal = mobilePos !== null && typeof document !== 'undefined';

  return (
    <div className={`relative ${className}`} ref={containerRef}>
      <button
        ref={triggerRef}
        type="button"
        data-testid="quick-settings-trigger"
        aria-label={tr('Quick Settings')}
        aria-haspopup="dialog"
        aria-expanded={isOpen}
        title={tr('Quick Settings')}
        onClick={handleToggle}
        className={`inline-flex h-10 w-10 items-center justify-center rounded-xl border transition-colors ${
          isOpen
            ? 'border-sky-300 bg-sky-50 text-sky-700 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-300'
            : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]'
        } ${triggerClassName}`}
      >
        <Settings2 className="h-4 w-4" aria-hidden="true" />
      </button>

      {isMobilePortal ? (
        createPortal(
          <AnimatePresence>{isOpen && popoverCard}</AnimatePresence>,
          document.body
        )
      ) : (
        <AnimatePresence>{isOpen && popoverCard}</AnimatePresence>
      )}
    </div>
  );
};
