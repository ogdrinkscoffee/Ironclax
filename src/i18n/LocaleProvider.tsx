import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import {
  LOCALE_STORAGE_KEY,
  initialLocale,
  messages,
  type Locale,
  type MessageKey,
} from './messages';
import { panelAr } from './panelAr';
import { panelDe } from './panelDe';
import { panelEs } from './panelEs';
import { panelFr } from './panelFr';
import { panelIt } from './panelIt';
import { panelRu } from './panelRu';

const PANEL_DICTIONARIES: Partial<Record<Locale, Record<string, string>>> = {
  ar: panelAr,
  es: panelEs,
  de: panelDe,
  fr: panelFr,
  it: panelIt,
  ru: panelRu,
};

export type Direction = 'ltr' | 'rtl';

interface I18nValue {
  locale: Locale;
  dir: Direction;
  isRtl: boolean;
  setLocale: (next: Locale) => void;
  /**
   * Looks a key up in the active locale. English is the fallback, so a key added
   * before its Arabic translation still renders instead of showing the raw key.
   */
  t: (key: MessageKey, vars?: Record<string, string | number>) => string;
  /**
   * Translates a panel string by its English text: `tr('Allowlist')`. The English
   * text is the key, so an untranslated string renders in English instead of
   * disappearing, and no dictionary lookup can ever produce a raw key.
   */
  tr: (text: string, vars?: Record<string, string | number>) => string;
  /** Egyptian Arabic day forms: 1 يوم، 2 يومين، 3–10 أيام، 11+ يوم. */
  pluralDays: (count: number) => string;
}

const I18nContext = createContext<I18nValue | null>(null);

function interpolate(message: string, vars?: Record<string, string | number>): string {
  if (!vars) return message;
  return Object.entries(vars).reduce(
    (text, [key, value]) => text.replaceAll(`{${key}}`, String(value)),
    message
  );
}

export function LocaleProvider({ children }: { children: ReactNode }) {
  const [locale, setLocaleState] = useState<Locale>(initialLocale);
  const dir: Direction = locale === 'ar' ? 'rtl' : 'ltr';

  useEffect(() => {
    document.documentElement.lang = locale;
    document.documentElement.dir = dir;
    try {
      localStorage.setItem(LOCALE_STORAGE_KEY, locale);
    } catch (err) {
      console.warn('[LocaleProvider:persist]', err instanceof Error ? err.message : String(err));
    }
  }, [locale, dir]);

  const setLocale = useCallback((next: Locale) => setLocaleState(next), []);

  const t = useCallback(
    (key: MessageKey, vars?: Record<string, string | number>) =>
      interpolate(messages[locale][key] ?? messages.en[key] ?? key, vars),
    [locale]
  );

  const tr = useCallback(
    (text: string, vars?: Record<string, string | number>) =>
      interpolate(PANEL_DICTIONARIES[locale]?.[text] ?? text, vars),
    [locale]
  );

  const pluralDays = useCallback(
    (count: number) => {
      const abs = Math.abs(count);
      if (locale === 'ar') {
        const n = abs % 100;
        if (count === 1) return 'يوم';
        if (count === 2) return 'يومين';
        if (n >= 3 && n <= 10) return 'أيام';
        if (n >= 11 && n <= 99) return 'يوم';
        return 'يوم';
      }
      if (locale === 'es') return abs === 1 ? 'día' : 'días';
      if (locale === 'de') return abs === 1 ? 'Tag' : 'Tage';
      if (locale === 'fr') return abs < 2 ? 'jour' : 'jours';
      if (locale === 'it') return abs === 1 ? 'giorno' : 'giorni';
      if (locale === 'ru') {
        const mod10 = abs % 10;
        const mod100 = abs % 100;
        if (mod10 === 1 && mod100 !== 11) return 'день';
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return 'дня';
        return 'дней';
      }
      return abs === 1 ? 'day' : 'days';
    },
    [locale]
  );

  const value = useMemo<I18nValue>(
    () => ({ locale, dir, isRtl: dir === 'rtl', setLocale, t, tr, pluralDays }),
    [locale, dir, setLocale, t, tr, pluralDays]
  );

  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n(): I18nValue {
  const value = useContext(I18nContext);
  if (!value) throw new Error('useI18n must be used inside a LocaleProvider');
  return value;
}
