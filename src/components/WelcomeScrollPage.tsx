import React, { useEffect, useRef, useState } from 'react';
import { AnimatePresence, motion, useReducedMotion, useScroll, useSpring, useTransform } from 'motion/react';
import {
  AlertTriangle,
  ArrowRight,
  Ban,
  Check,
  Cloud,
  Download,
  Fingerprint,
  Flame,
  KeyRound,
  Languages,
  ListChecks,
  Lock,
  LogIn,
  Moon,
  RotateCcw,
  ShieldCheck,
  Smartphone,
  Sun,
  ZapOff,
} from 'lucide-react';
import { APK_META_VARS } from '../generated/apkMeta';
import { Locale } from '../i18n/messages';
import { useI18n } from '../i18n/LocaleProvider';
import { AuthModalMode } from './AuthModal';
import { LegalFooter } from './LegalFooter';
import { QuickSettingsMenu } from './QuickSettingsMenu';
import {
  EASE_SETTLE,
  HeroSecurityCanvas,
  SCROLL_VIEWPORT,
  SpatialTiltCard,
  SvgProgressRing,
  createSlideUpItemVariants,
  createStaggerContainerVariants,
} from './MotionPrimitives';

interface WelcomeScrollPageProps {
  isDark: boolean;
  onToggleTheme: () => void;
  onOpenAuthModal: (mode: AuthModalMode) => void;
}

const CORE_LOCKS = [
  { titleKey: 'features.survives.title', bodyKey: 'features.survives.body', Icon: RotateCcw },
  { titleKey: 'features.porn.title', bodyKey: 'features.porn.body', Icon: Ban },
  { titleKey: 'features.social.title', bodyKey: 'features.social.body', Icon: Smartphone },
  { titleKey: 'features.allowlist.title', bodyKey: 'features.allowlist.body', Icon: ListChecks },
  { titleKey: 'features.tamper.title', bodyKey: 'features.tamper.body', Icon: Fingerprint },
  { titleKey: 'features.willpower.title', bodyKey: 'features.willpower.body', Icon: ZapOff },
] as const;

const heroContainerVariants = createStaggerContainerVariants(0.055, 0.02);
const heroItemVariants = createSlideUpItemVariants(16, 0.38);
const sectionContainerVariants = createStaggerContainerVariants(0.09, 0.03);
const gridContainerVariants = createStaggerContainerVariants(0.065, 0.06);
const listContainerVariants = createStaggerContainerVariants(0.06, 0.08);
const slideUpBlockVariants = createSlideUpItemVariants(22, 0.44);
const slideUpCardVariants = createSlideUpItemVariants(20, 0.4);
const slideUpRowVariants = createSlideUpItemVariants(12, 0.34);

export const WelcomeScrollPage: React.FC<WelcomeScrollPageProps> = ({
  isDark,
  onToggleTheme,
  onOpenAuthModal,
}) => {
  const { t, locale, setLocale, tr } = useI18n();
  const shouldReduceMotion = useReducedMotion();
  const [langMenuOpen, setLangMenuOpen] = useState(false);
  const langMenuRef = useRef<HTMLDivElement | null>(null);
  const heroRef = useRef<HTMLElement | null>(null);
  const [appIconError, setAppIconError] = useState(false);
  const [heroImageError, setHeroImageError] = useState(false);
  const [heroPointer, setHeroPointer] = useState({ x: 0.5, y: 0.5 });
  const [previewTab, setPreviewTab] = useState<'urge' | 'friction'>('urge');
  const [selectedFrictionPreview, setSelectedFrictionPreview] = useState<
    'cooldown' | 'ironclad' | 'partner_cosign' | 'schedule_wifi'
  >('cooldown');
  const [urgeTimerRunning, setUrgeTimerRunning] = useState(false);
  const [urgeSecondsLeft, setUrgeSecondsLeft] = useState(60);

  const { scrollYProgress } = useScroll();
  const progressScaleX = useSpring(scrollYProgress, {
    stiffness: 220,
    damping: 32,
    restDelta: 0.001,
  });

  const { scrollYProgress: heroScrollProgress } = useScroll({
    target: heroRef,
    offset: ['start start', 'end start'],
  });
  const heroShieldParallaxY = useTransform(
    heroScrollProgress,
    [0, 1],
    shouldReduceMotion ? [0, 0] : [0, 34]
  );

  useEffect(() => {
    if (!langMenuOpen) return;
    const handlePointerDown = (event: PointerEvent) => {
      if (!langMenuRef.current?.contains(event.target as Node)) {
        setLangMenuOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setLangMenuOpen(false);
    };
    document.addEventListener('pointerdown', handlePointerDown);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('pointerdown', handlePointerDown);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [langMenuOpen]);

  useEffect(() => {
    if (!urgeTimerRunning) return;
    if (urgeSecondsLeft <= 0) {
      setUrgeTimerRunning(false);
      return;
    }
    const id = window.setInterval(() => {
      setUrgeSecondsLeft((s) => (s > 0 ? s - 1 : 0));
    }, 1000);
    return () => window.clearInterval(id);
  }, [urgeTimerRunning, urgeSecondsLeft]);

  const initialVariant = shouldReduceMotion ? false : 'hidden';

  return (
    <div className="flex min-h-screen flex-col overflow-x-clip text-slate-900 antialiased dark:text-slate-100">
      <a
        href="#welcome-top"
        className="sr-only focus:not-sr-only focus:fixed focus:start-4 focus:top-4 focus:z-50 focus:rounded-lg focus:bg-sky-600 focus:px-3.5 focus:py-2 focus:text-xs focus:font-semibold focus:text-white focus:shadow-lg"
      >
        {tr('Skip to main content')}
      </a>

      {/* Clean Single-Line Top Bar (Zero workspace section tabs) */}
      <header className="sticky top-0 z-30 border-b border-slate-200/80 bg-white/85 backdrop-blur-xl dark:border-white/10 dark:bg-[#070b11]/88">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-2 px-3 sm:gap-3 sm:px-6">
          <a
            href="#welcome-top"
            className="font-display group inline-flex shrink items-center gap-2 whitespace-nowrap text-sm font-bold tracking-tight text-slate-900 sm:gap-2.5 sm:text-base dark:text-white min-w-0"
          >
            {!appIconError ? (
              <img
                src="/app-icon.svg"
                alt=""
                width={28}
                height={28}
                onError={() => setAppIconError(true)}
                className="h-7 w-7 shrink-0 rounded-lg transition-transform duration-150 group-hover:scale-105 group-hover:-rotate-3"
              />
            ) : (
              <ShieldCheck
                className="h-6 w-6 shrink-0 text-sky-600 dark:text-sky-400"
                aria-hidden="true"
              />
            )}
            <span className="truncate">Ironclax OS</span>
          </a>

          <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">
            {/* Mobile Quick-Settings Menu (collapses Language, 3D style, and Theme on mobile) */}
            <QuickSettingsMenu
              isDark={isDark}
              onToggleTheme={onToggleTheme}
              className="sm:hidden"
            />

            {/* Tablet & Desktop Dedicated Toggles */}
            <div className="relative hidden sm:block" ref={langMenuRef}>
              <button
                type="button"
                data-testid="locale-toggle-button"
                aria-label={t('lang.label')}
                aria-haspopup="menu"
                aria-expanded={langMenuOpen}
                title={t('lang.label')}
                onClick={() => setLangMenuOpen((open) => !open)}
                className={`inline-flex h-10 w-10 items-center justify-center rounded-xl border transition-colors ${
                  langMenuOpen
                    ? 'border-sky-300 bg-sky-50 text-sky-700 dark:border-sky-800 dark:bg-sky-950/50 dark:text-sky-300'
                    : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]'
                }`}
              >
                <Languages className="h-4 w-4" aria-hidden="true" />
              </button>
              <AnimatePresence>
                {langMenuOpen && (
                  <motion.div
                    role="menu"
                    aria-label={t('lang.label')}
                    data-testid="locale-menu"
                    initial={{ opacity: 0, y: -4, scale: 0.96 }}
                    animate={{ opacity: 1, y: 0, scale: 1 }}
                    exit={{ opacity: 0, y: -4, scale: 0.96 }}
                    transition={{ duration: 0.15, ease: EASE_SETTLE }}
                    className="absolute end-0 top-full z-40 mt-1.5 min-w-36 origin-top-right rtl:origin-top-left overflow-hidden rounded-xl border border-slate-200 bg-white p-1 shadow-lg dark:border-white/10 dark:bg-[#0d131b]"
                  >
                    {(
                      [
                        { code: 'en', label: t('lang.toEnglish') },
                        { code: 'ar', label: t('lang.toArabic') },
                      ] as { code: Locale; label: string }[]
                    ).map((option) => (
                      <button
                        key={option.code}
                        type="button"
                        role="menuitemradio"
                        aria-checked={locale === option.code}
                        lang={option.code}
                        onClick={() => {
                          setLocale(option.code);
                          setLangMenuOpen(false);
                        }}
                        className={`flex w-full items-center justify-between gap-3 rounded-lg px-2.5 py-2 text-start text-[13px] font-medium transition-colors ${
                          locale === option.code
                            ? 'bg-sky-50 text-sky-700 dark:bg-sky-950/50 dark:text-sky-300'
                            : 'text-slate-600 hover:bg-slate-50 dark:text-slate-300 dark:hover:bg-white/[0.06]'
                        }`}
                      >
                        <span>{option.label}</span>
                        {locale === option.code && (
                          <Check className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
                        )}
                      </button>
                    ))}
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            <button
              type="button"
              data-testid="theme-toggle-button"
              aria-pressed={isDark}
              aria-label={isDark ? t('theme.toLight') : t('theme.toDark')}
              title={isDark ? t('theme.lightMode') : t('theme.darkMode')}
              onClick={onToggleTheme}
              className="hidden sm:inline-flex h-10 w-10 items-center justify-center rounded-xl border border-slate-200 bg-white text-slate-600 transition-colors hover:bg-slate-50 dark:border-white/10 dark:bg-white/[0.04] dark:text-slate-300 dark:hover:bg-white/[0.08]"
            >
              {isDark ? (
                <Sun className="h-4 w-4" aria-hidden="true" />
              ) : (
                <Moon className="h-4 w-4" aria-hidden="true" />
              )}
            </button>

            <button
              type="button"
              data-testid="header-signin-button"
              onClick={() => onOpenAuthModal('signin')}
              className="btn-quiet min-h-9 px-2.5 sm:min-h-10 sm:px-3 text-xs sm:text-[13px] whitespace-nowrap"
            >
              <LogIn className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span>{tr('Sign In')}</span>
            </button>

            <a
              href="/downloads/IronclaxOS.apk"
              download="Ironclax-OS.apk"
              aria-label={t('download.apkAria')}
              title={t('download.apkTitle', APK_META_VARS)}
              className="btn-primary min-h-9 px-2.5 sm:min-h-10 sm:px-3 text-xs sm:text-[13px] whitespace-nowrap"
            >
              <Smartphone className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
              <span className="hidden sm:inline">{t('download.apk')}</span>
              <span className="sm:hidden">{tr('APK')}</span>
            </a>
          </div>
        </div>

        {/* GPU Scroll Progress Indicator */}
        {!shouldReduceMotion && (
          <motion.div
            aria-hidden="true"
            style={{ scaleX: progressScaleX }}
            className="h-[2px] w-full origin-left bg-gradient-to-r from-sky-500 via-cyan-400 to-sky-600 rtl:origin-right"
          />
        )}
      </header>

      <main id="welcome-top" className="flex-1">
        {/* Opening Hero */}
        <section
          ref={heroRef}
          className="mx-auto grid max-w-6xl items-center gap-10 px-4 pb-14 pt-10 sm:px-6 sm:pb-20 sm:pt-14 lg:grid-cols-[minmax(0,1fr)_340px]"
        >
          <motion.div
            initial={initialVariant}
            animate="visible"
            variants={heroContainerVariants}
            className="max-w-2xl"
          >
            <motion.p
              variants={heroItemVariants}
              className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400"
            >
              {t('hero.eyebrow')}
            </motion.p>
            <motion.h1
              variants={heroItemVariants}
              className="font-display mt-3 text-[34px] font-extrabold leading-[1.06] tracking-tight text-slate-900 dark:text-white sm:text-[48px]"
            >
              {t('hero.title')}
            </motion.h1>
            <motion.p
              variants={heroItemVariants}
              className="mt-4 max-w-xl text-base leading-relaxed text-slate-600 dark:text-slate-400"
            >
              {t('hero.lead')}
            </motion.p>

            <motion.div
              variants={heroItemVariants}
              className="mt-7 flex flex-wrap items-start gap-3"
            >
              <div className="flex w-full flex-col items-center sm:w-auto sm:items-start">
                <a
                  href="/downloads/IronclaxOS.apk"
                  download="Ironclax-OS.apk"
                  title={t('download.apkTitle', APK_META_VARS)}
                  className="group btn-primary min-h-11 w-full px-5 text-sm sm:w-auto"
                >
                  <Download
                    className="h-4 w-4 transition-transform duration-150 group-hover:translate-y-0.5"
                    aria-hidden="true"
                  />
                  <span>{t('hero.cta')}</span>
                </a>
                <motion.p
                  variants={heroItemVariants}
                  className="mx-0 mt-[15px] pl-[1px] text-center font-mono text-[11px] font-medium whitespace-nowrap text-slate-600 sm:text-start rtl:font-sans rtl:tracking-normal dark:text-slate-400"
                >
                  {t('hero.meta', APK_META_VARS)}
                </motion.p>
              </div>
              <button
                type="button"
                data-testid="hero-signin-button"
                onClick={() => onOpenAuthModal('signin')}
                className="btn-quiet min-h-11 w-full px-5 text-sm sm:w-auto"
              >
                <Cloud className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                <span>{tr('Sign in to Sync Phone')}</span>
              </button>
            </motion.div>

            <motion.ul
              variants={listContainerVariants}
              className="mt-6 grid grid-cols-1 gap-x-6 gap-y-2.5 text-xs font-medium text-slate-700 sm:grid-cols-2 dark:text-slate-300"
            >
              {(
                [
                  t('hero.bullet.reset'),
                  t('hero.bullet.block'),
                  t('hero.bullet.allowlist'),
                  t('hero.bullet.bypass'),
                ] as const
              ).map((item) => (
                <motion.li
                  key={item}
                  variants={slideUpRowVariants}
                  className="flex items-center gap-2"
                >
                  <Check
                    className="h-3.5 w-3.5 shrink-0 text-sky-600 dark:text-sky-400"
                    aria-hidden="true"
                  />
                  <span>{item}</span>
                </motion.li>
              ))}
            </motion.ul>
          </motion.div>

          <motion.div
            style={{ y: heroShieldParallaxY }}
            initial={shouldReduceMotion ? false : { opacity: 0, y: 16, scale: 0.96 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            transition={{ duration: 0.46, delay: 0.08, ease: EASE_SETTLE }}
            onPointerMove={(e) => {
              const rect = e.currentTarget.getBoundingClientRect();
              if (rect.width > 0 && rect.height > 0) {
                setHeroPointer({
                  x: (e.clientX - rect.left) / rect.width,
                  y: (e.clientY - rect.top) / rect.height,
                });
              }
            }}
            onPointerLeave={() => setHeroPointer({ x: 0.5, y: 0.5 })}
            className="mx-auto w-full max-w-[340px]"
          >
            <div
              style={
                shouldReduceMotion
                  ? undefined
                  : {
                      transform: `perspective(1000px) rotateX(${((0.5 - heroPointer.y) * 7).toFixed(
                        2
                      )}deg) rotateY(${((heroPointer.x - 0.5) * 7).toFixed(2)}deg)`,
                      transition: 'transform 220ms cubic-bezier(0.16, 1, 0.3, 1)',
                    }
              }
              className="surface relative aspect-square overflow-hidden rounded-2xl border border-slate-300/60 bg-[#0a1220] shadow-xl dark:border-white/15"
            >
              {!heroImageError ? (
                <img
                  src="/brand/ironclax-shield.jpg"
                  alt={t('hero.imageAlt')}
                  width={1024}
                  height={1024}
                  loading="eager"
                  onError={() => setHeroImageError(true)}
                  className="h-full w-full object-cover opacity-90 transition-transform duration-300 ease-out"
                  style={
                    shouldReduceMotion
                      ? undefined
                      : {
                          transform: `scale(1.04) translate3d(${(heroPointer.x - 0.5) * -7}px, ${
                            (heroPointer.y - 0.5) * -7
                          }px, 0)`,
                        }
                  }
                />
              ) : (
                <div className="flex h-full w-full items-center justify-center bg-gradient-to-br from-slate-900 to-[#060b14]">
                  <ShieldCheck className="h-16 w-16 text-sky-400/80" aria-hidden="true" />
                </div>
              )}
              <HeroSecurityCanvas
                pointerX={heroPointer.x}
                pointerY={heroPointer.y}
                className="absolute inset-0 h-full w-full"
              />
              <div
                className="pointer-events-none absolute inset-0 rounded-2xl ring-1 ring-inset ring-white/20"
                aria-hidden="true"
              />
            </div>
          </motion.div>
        </section>

        {/* Chapter 01: Core System Lockdown */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="chapter-locks-heading"
          className="border-t border-slate-200/80 py-16 sm:py-22 dark:border-white/10"
        >
          <div className="mx-auto max-w-6xl px-4 sm:px-6">
            <motion.div variants={slideUpBlockVariants} className="max-w-2xl">
              <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                01 · {t('features.eyebrow')}
              </p>
              <h2
                id="chapter-locks-heading"
                className="font-display mt-3 text-[28px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[36px]"
              >
                {t('features.title')}
              </h2>
              <p className="mt-3 text-[15px] leading-relaxed text-slate-600 dark:text-slate-400">
                {t('features.lead')}
              </p>
            </motion.div>

            <motion.div
              variants={gridContainerVariants}
              className="mt-10 grid gap-5 sm:grid-cols-2 lg:grid-cols-3"
            >
              {CORE_LOCKS.map(({ titleKey, bodyKey, Icon }, index) => (
                <motion.div key={titleKey} variants={slideUpCardVariants}>
                  <SpatialTiltCard
                    index={index}
                    maxTiltDeg={5}
                    revealOnMount={false}
                    className="surface group h-full p-5 sm:p-6"
                  >
                    <div className="flex items-start justify-between gap-3">
                      <span className="inline-flex h-11 w-11 items-center justify-center rounded-xl border border-slate-200/90 bg-gradient-to-br from-sky-50 via-white to-slate-100 text-sky-700 shadow-xs transition-transform duration-150 group-hover:scale-105 dark:border-white/15 dark:from-sky-500/20 dark:via-slate-800/90 dark:to-slate-900 dark:text-sky-300">
                        <Icon className="h-5 w-5" strokeWidth={1.9} aria-hidden="true" />
                      </span>
                      <span className="font-mono text-[11px] font-semibold tabular-nums text-slate-400 transition-colors group-hover:text-sky-600 dark:text-slate-500 dark:group-hover:text-sky-400">
                        {String(index + 1).padStart(2, '0')}
                      </span>
                    </div>
                    <h3 className="font-display mt-4 text-[17px] font-bold leading-snug text-slate-900 dark:text-white">
                      {t(titleKey)}
                    </h3>
                    <p className="mt-2 text-[13px] leading-relaxed text-slate-600 dark:text-slate-400">
                      {t(bodyKey)}
                    </p>
                  </SpatialTiltCard>
                </motion.div>
              ))}
            </motion.div>
          </div>
        </motion.section>

        {/* Chapter 02: Content Shields, Family DNS & Time Caps */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="chapter-shields-heading"
          className="border-t border-slate-200/80 py-16 sm:py-22 dark:border-white/10"
        >
          <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-12">
            <motion.div variants={slideUpBlockVariants} className="lg:col-span-6">
              <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                02 · {tr('Shields, DNS & Daily Limits')}
              </p>
              <h2
                id="chapter-shields-heading"
                className="font-display mt-3 text-[28px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[34px]"
              >
                {tr('Every browser loophole and feed sealed automatically')}
              </h2>
              <p className="mt-3 text-[15px] leading-relaxed text-slate-600 dark:text-slate-400">
                {tr(
                  'System-wide Family DNS, enforced SafeSearch, unsupported browser suspension, in-app WebView blocking, and per-app daily time caps work together even when your phone is completely offline.'
                )}
              </p>

              <motion.ul
                variants={listContainerVariants}
                className="mt-6 space-y-3 text-sm text-slate-700 dark:text-slate-300"
              >
                {[
                  tr('Cloudflare Family (1.1.1.3) or CleanBrowsing DNS enforced across Wi-Fi and cellular'),
                  tr('Kills embedded in-app browsers inside Telegram, Discord, and third-party apps'),
                  tr('Daily minute limits per app, quiet-hours schedule, and instant Focus or Panic locks'),
                ].map((line) => (
                  <motion.li
                    key={line}
                    variants={slideUpRowVariants}
                    className="flex items-start gap-2.5"
                  >
                    <Check
                      className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600 dark:text-emerald-400"
                      aria-hidden="true"
                    />
                    <span>{line}</span>
                  </motion.li>
                ))}
              </motion.ul>
            </motion.div>

            <motion.div variants={slideUpCardVariants} className="lg:col-span-6">
              <div className="surface p-5 sm:p-6">
                <div className="flex items-center justify-between gap-2 pb-4">
                  <div>
                    <p className="font-mono text-[11px] uppercase tracking-[0.14em] text-slate-600 dark:text-slate-400">
                      {tr('Device Protection Matrix')}
                    </p>
                    <p className="font-display mt-1 text-base font-bold text-slate-900 dark:text-white">
                      {tr('Enforced On-Device Rules')}
                    </p>
                  </div>
                  <span className="font-mono text-xs font-semibold tabular-nums text-emerald-700 dark:text-emerald-400">
                    {tr('5 / 5 Shields')}
                  </span>
                </div>

                <motion.div
                  variants={listContainerVariants}
                  className="divide-y divide-slate-200/80 border-t border-slate-200/80 text-xs dark:divide-white/10 dark:border-white/10"
                >
                  {[
                    {
                      label: tr('Disable Porn & Enforce SafeSearch'),
                      meta: tr('Chrome Managed Policy + No Incognito'),
                      value: tr('Locked'),
                    },
                    {
                      label: tr('Private Family DNS'),
                      meta: 'family-filter-dns.cleanbrowsing.org',
                      value: tr('Active'),
                    },
                    {
                      label: tr('Short-Form Video Feeds'),
                      meta: tr('YouTube Shorts · Reels · TikTok'),
                      value: tr('Blocked'),
                    },
                    {
                      label: tr('Embedded In-App Browsers'),
                      meta: tr('CustomTabs & WebView intercept'),
                      value: tr('Closed'),
                    },
                    {
                      label: tr('Tamper & Safe Mode Shield'),
                      meta: tr('Factory Reset · Add User · Uninstall Block'),
                      value: tr('Device Owner'),
                    },
                  ].map((row) => (
                    <motion.div
                      key={row.label}
                      variants={slideUpRowVariants}
                      className="flex items-center justify-between gap-3 py-3"
                    >
                      <div className="min-w-0">
                        <div className="font-semibold text-slate-900 dark:text-white">
                          {row.label}
                        </div>
                        <div className="mt-0.5 truncate font-mono text-[11px] text-slate-600 dark:text-slate-400">
                          {row.meta}
                        </div>
                      </div>
                      <span className="shrink-0 font-mono text-[11px] font-semibold text-emerald-700 dark:text-emerald-400">
                        {row.value}
                      </span>
                    </motion.div>
                  ))}
                </motion.div>
              </div>
            </motion.div>
          </div>
        </motion.section>

        {/* Chapter 03: Built-in Recovery, Habits & Private Notes */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="chapter-growth-heading"
          className="border-t border-slate-200/80 py-16 sm:py-22 dark:border-white/10"
        >
          <div className="mx-auto grid max-w-6xl items-center gap-10 px-4 sm:px-6 lg:grid-cols-12">
            <motion.div
              variants={slideUpCardVariants}
              className="order-2 lg:order-1 lg:col-span-6"
            >
              <div className="surface p-5 sm:p-6">
                <div className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-200/80 pb-5 dark:border-white/10">
                  <div>
                    <p className="font-mono text-[11px] uppercase tracking-[0.14em] text-slate-600 dark:text-slate-400">
                      {tr('Inside the Phone Launcher')}
                    </p>
                    <div className="mt-1 flex items-center gap-2">
                      <Flame className="h-5 w-5 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                      <span className="font-display text-2xl font-bold tabular-nums text-slate-900 dark:text-white">
                        {tr('21 Days Clean')}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-slate-600 dark:text-slate-400">
                      {tr('Daily habits, urges resisted, focus timer, and reflection notes')}
                    </p>
                  </div>

                  <SvgProgressRing
                    progress={0.78}
                    size={88}
                    strokeWidth={6}
                    trackClassName="stroke-slate-200 dark:stroke-slate-800"
                    progressClassName="stroke-sky-500"
                  >
                    <span className="font-display text-base font-bold tabular-nums text-slate-900 dark:text-white">
                      78%
                    </span>
                    <span className="text-[10px] font-medium text-slate-600 dark:text-slate-400">
                      {tr('30d score')}
                    </span>
                  </SvgProgressRing>
                </div>

                <motion.div
                  variants={listContainerVariants}
                  className="divide-y divide-slate-200/80 pt-1 text-xs dark:divide-white/10"
                >
                  {[
                    { title: tr('Morning Sunlight & No Phone 30m'), status: tr('Completed') },
                    { title: tr('Deep Work Block · 45 min'), status: tr('Logged') },
                    { title: tr('Evening Reflection Journal'), status: tr('Pinned Note') },
                  ].map((habit) => (
                    <motion.div
                      key={habit.title}
                      variants={slideUpRowVariants}
                      className="flex items-center justify-between gap-3 py-3"
                    >
                      <span className="font-medium text-slate-800 dark:text-slate-200">
                        {habit.title}
                      </span>
                      <span className="shrink-0 font-mono text-[11px] font-semibold text-sky-700 dark:text-sky-400">
                        {habit.status}
                      </span>
                    </motion.div>
                  ))}
                </motion.div>
              </div>
            </motion.div>

            <motion.div
              variants={slideUpBlockVariants}
              className="order-1 lg:order-2 lg:col-span-6"
            >
              <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                03 · {tr('Recovery & Focus Studio')}
              </p>
              <h2
                id="chapter-growth-heading"
                className="font-display mt-3 text-[28px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[34px]"
              >
                {tr('Replace scrolling with measurable momentum')}
              </h2>
              <p className="mt-3 text-[15px] leading-relaxed text-slate-600 dark:text-slate-400">
                {tr(
                  'Blockers alone leave empty time. Ironclax OS builds clean-day streaks, a 60-second urge-reset timer, daily habits, goal milestones, and rich notebooks directly into your launcher—and syncs them to your PC dashboard.'
                )}
              </p>
            </motion.div>
          </div>
        </motion.section>

        {/* Interactive Architecture & Friction Preview */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="interactive-preview-heading"
          className="border-t border-slate-200/80 py-16 sm:py-20 dark:border-white/10"
        >
          <div className="mx-auto max-w-6xl px-4 sm:px-6 space-y-6">
            <motion.div variants={slideUpBlockVariants} className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-4">
              <div className="max-w-2xl">
                <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                  03B · {tr('Interactive Mechanics Preview')}
                </p>
                <h2
                  id="interactive-preview-heading"
                  className="font-display mt-2 text-[26px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[32px]"
                >
                  {tr('Test the urge-reset coach and release friction rules')}
                </h2>
              </div>
              <div className="flex flex-wrap items-center gap-2 shrink-0">
                <button
                  type="button"
                  aria-pressed={previewTab === 'urge'}
                  onClick={() => setPreviewTab('urge')}
                  className={`min-h-10 px-4 py-2 rounded-xl border text-xs font-semibold whitespace-nowrap ${
                    previewTab === 'urge'
                      ? 'bg-sky-600 border-sky-600 text-white'
                      : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-white/10 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  {tr('60s Urge-Reset Coach')}
                </button>
                <button
                  type="button"
                  aria-pressed={previewTab === 'friction'}
                  onClick={() => setPreviewTab('friction')}
                  className={`min-h-10 px-4 py-2 rounded-xl border text-xs font-semibold whitespace-nowrap ${
                    previewTab === 'friction'
                      ? 'bg-sky-600 border-sky-600 text-white'
                      : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-white/10 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  {tr('4 Release Friction Modes')}
                </button>
              </div>
            </motion.div>

            <div className="surface p-6 sm:p-8">
              {previewTab === 'urge' ? (
                <div className="grid gap-6 md:grid-cols-12 items-center">
                  <div className="md:col-span-5 flex flex-col items-center justify-center rounded-2xl border border-slate-200/80 bg-slate-50/80 p-6 dark:border-white/10 dark:bg-white/[0.03]">
                    <div className="font-mono text-4xl font-bold tabular-nums text-slate-900 dark:text-white">
                      {String(urgeSecondsLeft).padStart(2, '0')}s
                    </div>
                    <p className="mt-2 text-xs font-medium text-sky-700 dark:text-sky-400">
                      {urgeSecondsLeft === 0
                        ? tr('Reset Complete — Return Clean')
                        : urgeSecondsLeft % 16 < 4
                        ? tr('Inhale Slowly (4s)')
                        : urgeSecondsLeft % 16 < 8
                        ? tr('Hold Steady (4s)')
                        : urgeSecondsLeft % 16 < 12
                        ? tr('Exhale Long (4s)')
                        : tr('Observe & Wait (4s)')}
                    </p>
                    <div className="mt-4 flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          if (urgeSecondsLeft === 0) setUrgeSecondsLeft(60);
                          setUrgeTimerRunning((r) => !r);
                        }}
                        className="btn-primary min-h-10 px-4 text-xs whitespace-nowrap"
                      >
                        {urgeTimerRunning
                          ? tr('Pause Coach')
                          : urgeSecondsLeft === 0
                          ? tr('Restart 60s')
                          : tr('Start 60s Reset')}
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          setUrgeTimerRunning(false);
                          setUrgeSecondsLeft(60);
                        }}
                        className="btn-quiet min-h-10 px-3.5 text-xs whitespace-nowrap"
                      >
                        {tr('Reset')}
                      </button>
                    </div>
                  </div>
                  <div className="md:col-span-7 space-y-3">
                    <h3 className="font-display text-lg font-bold text-slate-900 dark:text-white">
                      {tr('Intercept impulses before another app or browser opens')}
                    </h3>
                    <p className="text-sm leading-relaxed text-slate-600 dark:text-slate-400">
                      {tr(
                        'Whenever Ironclax OS blocks a short-form feed, WebView, or distraction domain on Android, it launches a full-screen Urge Reset overlay with box breathing, your saved Why I Started anchor, and a one-tap Return to Focus button.'
                      )}
                    </p>
                    <p className="font-mono text-xs text-slate-500 dark:text-slate-400">
                      {tr('Android target: UrgeResetOverlayActivity · 4-4-4-4 breathing cadence')}
                    </p>
                  </div>
                </div>
              ) : (
                <div className="space-y-4">
                  <div className="flex flex-wrap gap-2">
                    {(
                      [
                        { id: 'cooldown', label: 'Cooldown (24h Default)' },
                        { id: 'ironclad', label: 'Ironclad Lock' },
                        { id: 'partner_cosign', label: 'Partner Co-Sign' },
                        { id: 'schedule_wifi', label: 'Schedule / Trusted Wi-Fi' },
                      ] as const
                    ).map((opt) => (
                      <button
                        key={opt.id}
                        type="button"
                        aria-pressed={selectedFrictionPreview === opt.id}
                        onClick={() => setSelectedFrictionPreview(opt.id)}
                        className={`min-h-10 px-3.5 py-2 rounded-xl border text-xs font-semibold whitespace-nowrap ${
                          selectedFrictionPreview === opt.id
                            ? 'bg-slate-900 dark:bg-sky-600 border-slate-900 dark:border-sky-500 text-white'
                            : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-white/10 text-slate-700 dark:text-slate-300'
                        }`}
                      >
                        {tr(opt.label)}
                      </button>
                    ))}
                  </div>
                  <div className="rounded-xl border border-slate-200/80 bg-slate-50/80 p-5 dark:border-white/10 dark:bg-white/[0.03] space-y-2">
                    {selectedFrictionPreview === 'cooldown' && (
                      <>
                        <div className="text-sm font-bold text-slate-900 dark:text-white">
                          {tr('Time-Delayed Cooldown (24h Default · 5m to 30d)')}
                        </div>
                        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                          {tr(
                            'Weakening DNS, shields, or Device Owner starts a server-signed cooldown anchored to monotonic uptime on Android. You can cancel anytime to stay clean.'
                          )}
                        </p>
                      </>
                    )}
                    {selectedFrictionPreview === 'ironclad' && (
                      <>
                        <div className="text-sm font-bold text-slate-900 dark:text-white">
                          {tr('Ironclad Mode (Zero Bypass Until Window Ends)')}
                        </div>
                        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                          {tr(
                            'Completely refuses shield weakening or Device Owner exit while active. Ideal for deep recovery blocks and exam sprints.'
                          )}
                        </p>
                      </>
                    )}
                    {selectedFrictionPreview === 'partner_cosign' && (
                      <>
                        <div className="text-sm font-bold text-slate-900 dark:text-white">
                          {tr('Accountability Partner Co-Sign')}
                        </div>
                        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                          {tr(
                            'Requires a trusted partner code hash generated offline or on PC before any blocking shield can be relaxed.'
                          )}
                        </p>
                      </>
                    )}
                    {selectedFrictionPreview === 'schedule_wifi' && (
                      <>
                        <div className="text-sm font-bold text-slate-900 dark:text-white">
                          {tr('Schedule Window + Trusted Wi-Fi SSID Gate')}
                        </div>
                        <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                          {tr(
                            'Blocks administrative changes during Quiet Hours and outside your configured home or office Wi-Fi SSIDs.'
                          )}
                        </p>
                      </>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>
        </motion.section>

        {/* Competitive Completeness Matrix */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="comparison-matrix-heading"
          className="border-t border-slate-200/80 py-16 sm:py-20 dark:border-white/10"
        >
          <div className="mx-auto max-w-6xl px-4 sm:px-6 space-y-6">
            <motion.div variants={slideUpBlockVariants} className="max-w-2xl">
              <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                03C · {tr('Competitive Completeness')}
              </p>
              <h2
                id="comparison-matrix-heading"
                className="font-display mt-2 text-[26px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[32px]"
              >
                {tr('How Ironclax OS compares end-to-end')}
              </h2>
            </motion.div>

            <div className="surface overflow-x-auto">
              <table className="w-full min-w-[680px] text-start text-xs">
                <thead>
                  <tr className="border-b border-slate-200 dark:border-white/10 text-slate-600 dark:text-slate-400">
                    <th className="p-3.5 font-semibold text-start">{tr('Capability')}</th>
                    <th className="p-3.5 font-bold text-sky-700 dark:text-sky-300 text-start">Ironclax OS</th>
                    <th className="p-3.5 font-semibold text-start">{tr('Cold Turkey / BlockerX')}</th>
                    <th className="p-3.5 font-semibold text-start">{tr('Opal / Jomo')}</th>
                    <th className="p-3.5 font-semibold text-start">{tr('Brick')}</th>
                    <th className="p-3.5 font-semibold text-start">{tr('OwnDroid / Test DPC')}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200/70 dark:divide-white/10">
                  {[
                    [
                      tr('Device Owner OS Lock + One UI Guard'),
                      tr('Full DPM + Clear Data/Safe Boot Lock'),
                      tr('Accessibility Only'),
                      tr('Screen Time API'),
                      tr('NFC + App Suspension'),
                      tr('Manual Enterprise Flags'),
                    ],
                    [
                      tr('Release Friction & Monotonic Timer'),
                      tr('24h Cooldown + 4 Friction Modes'),
                      tr('Timed Lock / Random Text'),
                      tr('Timeout Friction'),
                      tr('Physical Tap Only'),
                      tr('Immediate Toggle'),
                    ],
                    [
                      tr('Always-On Loopback DNS + In-App Guard'),
                      tr('VpnService + Aho-Corasick Accessibility'),
                      tr('Browser / Accessibility'),
                      tr('DNS / Content'),
                      tr('App Limits Only'),
                      tr('Private DNS Toggle'),
                    ],
                    [
                      tr('Safe Browser Setup (WebUSB ADB)'),
                      tr('Built-In Step Wizard + Clean Exit'),
                      tr('Play Store Only'),
                      tr('App Store Only'),
                      tr('Paired Hardware Tag'),
                      tr('Manual CLI adb'),
                    ],
                    [
                      tr('Minimalist Launcher + Recovery Studio'),
                      tr('Monochrome Home + Streaks + Urge Reset'),
                      tr('Blocker Only'),
                      tr('Stats Only'),
                      tr('Minimalist Mode'),
                      tr('None'),
                    ],
                  ].map((row) => (
                    <tr key={row[0]} className="text-slate-700 dark:text-slate-300">
                      <td className="p-3.5 font-semibold text-slate-900 dark:text-white">{row[0]}</td>
                      <td className="p-3.5 font-semibold text-emerald-700 dark:text-emerald-400">{row[1]}</td>
                      <td className="p-3.5">{row[2]}</td>
                      <td className="p-3.5">{row[3]}</td>
                      <td className="p-3.5">{row[4]}</td>
                      <td className="p-3.5">{row[5]}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </motion.section>

        {/* Architecture Guarantees & FAQ */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="faq-guarantees-heading"
          className="border-t border-slate-200/80 py-16 sm:py-20 dark:border-white/10"
        >
          <div className="mx-auto max-w-6xl px-4 sm:px-6 space-y-6">
            <h2
              id="faq-guarantees-heading"
              className="font-display text-[24px] font-bold tracking-tight text-slate-900 dark:text-white"
            >
              {tr('Architecture guarantees & everyday safety')}
            </h2>
            <div className="grid gap-5 md:grid-cols-3">
              {[
                {
                  title: tr('Offline-First Lock Enforcement'),
                  body: tr(
                    'All Device Owner rules, DNS blocklists, cooldown timers, and recovery habits run locally on Android even in airplane mode.'
                  ),
                },
                {
                  title: tr('Samsung One UI & Direct Boot Safe'),
                  body: tr(
                    'Critical lock state mirrors into device-encrypted storage so protections apply immediately on LOCKED_BOOT_COMPLETED before PIN entry.'
                  ),
                },
                {
                  title: tr('Clean Guided Setup & Safe Exit'),
                  body: tr(
                    'Provision from Chrome via WebUSB ADB in minutes, and remove Device Owner cleanly inside Admin Settings once your release condition passes.'
                  ),
                },
              ].map((card) => (
                <div key={card.title} className="surface p-5 space-y-2">
                  <h3 className="font-display text-base font-bold text-slate-900 dark:text-white">
                    {card.title}
                  </h3>
                  <p className="text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                    {card.body}
                  </p>
                </div>
              ))}
            </div>
          </div>
        </motion.section>

        {/* Chapter 04: PC-to-Phone Sync via Email or Google */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={sectionContainerVariants}
          aria-labelledby="chapter-sync-heading"
          className="border-t border-slate-200/80 py-16 sm:py-22 dark:border-white/10"
        >
          <div className="mx-auto max-w-6xl px-4 sm:px-6">
            <motion.div variants={slideUpCardVariants} className="surface p-6 sm:p-10">
              <div className="grid items-center gap-8 lg:grid-cols-12">
                <motion.div variants={slideUpBlockVariants} className="lg:col-span-7">
                  <p className="font-mono text-[11px] font-semibold uppercase tracking-[0.16em] text-sky-700 rtl:font-sans rtl:text-xs rtl:tracking-normal dark:text-sky-400">
                    04 · {tr('Email & Google Cloud Sync')}
                  </p>
                  <h2
                    id="chapter-sync-heading"
                    className="font-display mt-3 text-[26px] font-bold tracking-tight text-slate-900 dark:text-white sm:text-[34px]"
                  >
                    {tr('Check your phone status from any PC browser')}
                  </h2>
                  <p className="mt-3 text-[15px] leading-relaxed text-slate-600 dark:text-slate-400">
                    {tr(
                      'Sign in with your email and password or Google account on both your Android device and this website. View live lock status, shields, app limits, and recovery streaks—and make remote admin changes only after entering your phone Admin PIN.'
                    )}
                  </p>

                  <div className="mt-6 flex flex-wrap items-center gap-3">
                    <button
                      type="button"
                      data-testid="bottom-signin-button"
                      onClick={() => onOpenAuthModal('signin')}
                      className="btn-primary min-h-11 w-full px-5 text-sm sm:w-auto"
                    >
                      <LogIn className="h-4 w-4 shrink-0" aria-hidden="true" />
                      <span>{tr('Sign In with Email or Google')}</span>
                      <ArrowRight className="h-4 w-4 shrink-0" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      data-testid="bottom-signup-button"
                      onClick={() => onOpenAuthModal('signup')}
                      className="btn-quiet min-h-11 w-full px-5 text-sm sm:w-auto"
                    >
                      <span>{tr('Create Account')}</span>
                    </button>
                  </div>
                </motion.div>

                <motion.div
                  variants={gridContainerVariants}
                  className="grid gap-3 sm:grid-cols-2 lg:col-span-5"
                >
                  {[
                    {
                      Icon: Smartphone,
                      title: tr('Live Phone Status'),
                      body: tr('Device Owner lock state, active mode, tamper alerts, and app caps at a glance.'),
                    },
                    {
                      Icon: KeyRound,
                      title: tr('PIN-Gated Remote Controls'),
                      body: tr('Salted SHA-256 Admin Password check required before modifying any rule from PC.'),
                    },
                    {
                      Icon: Lock,
                      title: tr('100% Offline Safe'),
                      body: tr('Your phone never needs internet or an account to enforce kiosk locks locally.'),
                    },
                    {
                      Icon: Cloud,
                      title: tr('Two-Way Growth Sync'),
                      body: tr('Log clean days, check off habits, and edit reflection notes from PC or phone.'),
                    },
                  ].map(({ Icon, title, body }) => (
                    <motion.div
                      key={title}
                      variants={slideUpCardVariants}
                      className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-4 dark:border-white/10 dark:bg-white/[0.03]"
                    >
                      <Icon className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
                      <h3 className="font-display mt-2.5 text-sm font-bold text-slate-900 dark:text-white">
                        {title}
                      </h3>
                      <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-400">
                        {body}
                      </p>
                    </motion.div>
                  ))}
                </motion.div>
              </div>
            </motion.div>
          </div>
        </motion.section>

        {/* Permanent Lockdown Warning */}
        <motion.section
          initial={initialVariant}
          whileInView="visible"
          viewport={SCROLL_VIEWPORT}
          variants={slideUpCardVariants}
          className="mx-auto w-full max-w-6xl px-4 pb-10 sm:px-6"
        >
          <div className="flex items-start gap-3 rounded-2xl border border-amber-300/70 bg-amber-50/80 p-4 dark:border-amber-500/25 dark:bg-amber-500/[0.07]">
            <AlertTriangle
              className="mt-0.5 h-5 w-5 shrink-0 text-amber-600 dark:text-amber-400"
              aria-hidden="true"
            />
            <div>
              <p className="text-[13px] font-semibold text-amber-900 dark:text-amber-200">
                {t('notice.title')}
              </p>
              <p className="mt-1 text-xs leading-relaxed text-amber-800 dark:text-amber-200/80">
                {t('notice.body')}
              </p>
            </div>
          </div>
        </motion.section>
      </main>

      <LegalFooter />
    </div>
  );
};
