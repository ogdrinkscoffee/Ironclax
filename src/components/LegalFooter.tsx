import { useCallback, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { X } from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { EASE_SETTLE, SPRING_MODAL } from './MotionPrimitives';

type LegalTab = 'privacy' | 'terms' | 'licensing';

const TERMS: { heading: string; body: string }[] = [
  {
    heading: 'Intellectual property',
    body: 'All software, web tools, APK packages, source code, graphics and branding associated with Ironclax OS are the exclusive property of the creator and are protected by copyright law. All rights reserved.',
  },
  {
    heading: 'Usage restrictions',
    body: 'You may not copy, clone, scrape, modify, rebrand, decompile, reverse-engineer, mirror, sublicense or commercially distribute Ironclax OS, its UI design or its APK, in whole or in part, without prior written consent.',
  },
  {
    heading: 'Device Owner responsibility',
    body: 'Ironclax OS uses Android Device Owner and DevicePolicyManager lockdown APIs. You are solely responsible for securing your administrator passcode, backing up your device before provisioning, and complying with applicable law.',
  },
  {
    heading: 'Disclaimer',
    body: 'Ironclax OS is provided “as is”, without warranties of any kind. The copyright holder assumes no liability for device lockouts, data loss or system issues resulting from installation or use.',
  },
];

const LICENSING_SECTIONS: { heading: string; body: string }[] = [
  {
    heading: 'Permitted licence',
    body: 'You are granted a limited, personal, non-exclusive, non-transferable licence to use this web application and install the official Ironclax OS APK on Android devices that you own or are explicitly authorised to manage.',
  },
  {
    heading: 'Official APK distribution & signing',
    body: 'Official Ironclax OS updates are signed with the publisher release certificate and distributed over HTTPS with SHA-256 checksum verification. Repackaged or re-signed binaries are not licensed or supported.',
  },
  {
    heading: 'Open-source dependencies',
    body: 'The web console and Android launcher bundle third-party open-source libraries (including React, Motion, Tailwind CSS, QRCode, AndroidX, and Firebase SDKs) under their respective MIT and Apache-2.0 licences.',
  },
];

const PRIVACY_SECTIONS: { heading: string; body: string }[] = [
  {
    heading: 'Local-first storage & offline guarantee',
    body: 'On Android and in this web console, your kiosk rules, clean-day streaks, habits, tasks, goals, and notes work locally on your device without requiring an account. Signing in is optional and only used when you enable cloud sync.',
  },
  {
    heading: 'Firebase Authentication & Cloud Firestore sync',
    body: 'When you sign in and verify your email, Ironclax OS uses Google Firebase Authentication and Cloud Firestore to store your account identifier, paired device telemetry/policies (protected with salted SHA-256 PIN verifiers—never plaintext Admin PINs), and your Focus & Growth notebooks.',
  },
  {
    heading: 'Bot protection (Cloudflare Turnstile)',
    body: 'Anonymous AI Daily Prompt requests and authentication forms may be verified using Cloudflare Turnstile to prevent automated abuse. Turnstile evaluates browser integrity tokens without tracking your private journal notes.',
  },
  {
    heading: 'AI Daily Prompt processing (Gemini)',
    body: 'When you explicitly click Suggest Daily Prompt in Rich Notes, your clean-streak count, daily habit rate, active goal titles, and recent note titles are sent to our backend AI coach endpoint to generate one reflection question. Your full note contents are never sent or used for advertising.',
  },
  {
    heading: 'Self-service data & account deletion',
    body: 'You can permanently delete your cloud device records, Focus & Growth history, local browser cache, and Firebase Authentication account at any time from Account Settings inside the signed-in dashboard.',
  },
];

export function LegalFooter() {
  const [activeTab, setActiveTab] = useState<LegalTab | null>(null);
  const { t, tr } = useI18n();
  const dialogRef = useRef<HTMLDivElement | null>(null);
  const closeDialog = useCallback(() => setActiveTab(null), []);

  useDialogFocusTrap(activeTab !== null, dialogRef, closeDialog);

  const sections =
    activeTab === 'privacy'
      ? PRIVACY_SECTIONS
      : activeTab === 'licensing'
      ? LICENSING_SECTIONS
      : TERMS;
  const headingText =
    activeTab === 'privacy'
      ? tr('Privacy Policy')
      : activeTab === 'licensing'
      ? tr('Software Licensing')
      : tr('Terms & conditions');

  return (
    <>
      <footer className="mt-auto border-t border-slate-200/80 dark:border-white/10">
        <div className="mx-auto flex max-w-6xl flex-col items-center justify-between gap-2 px-4 py-5 text-xs text-slate-600 dark:text-slate-400 sm:flex-row sm:px-6">
          <p>{t('footer.copyright')}</p>
          <div className="flex flex-wrap items-center gap-4">
            <button
              type="button"
              onClick={() => setActiveTab('privacy')}
              className="min-h-[36px] font-medium text-slate-700 underline-offset-4 transition-colors hover:text-slate-900 hover:underline dark:text-slate-300 dark:hover:text-white"
            >
              {tr('Privacy Policy')}
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('terms')}
              className="min-h-[36px] font-medium text-slate-700 underline-offset-4 transition-colors hover:text-slate-900 hover:underline dark:text-slate-300 dark:hover:text-white"
            >
              {t('footer.terms')}
            </button>
            <button
              type="button"
              onClick={() => setActiveTab('licensing')}
              className="min-h-[36px] font-medium text-slate-700 underline-offset-4 transition-colors hover:text-slate-900 hover:underline dark:text-slate-300 dark:hover:text-white"
            >
              {t('footer.licensing')}
            </button>
          </div>
        </div>
      </footer>

      <AnimatePresence>
        {activeTab !== null && (
          <motion.div
            key="legal-terms-backdrop"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.16, ease: EASE_SETTLE }}
            className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm"
            onClick={closeDialog}
            role="presentation"
          >
            <motion.div
              ref={dialogRef}
              tabIndex={-1}
              key="legal-terms-dialog"
              role="dialog"
              aria-modal="true"
              aria-labelledby="legal-terms-heading"
              initial={{ opacity: 0, scale: 0.95, y: 12 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={{ opacity: 0, scale: 0.97, y: 8 }}
              transition={SPRING_MODAL}
              className="surface max-h-[82vh] w-full max-w-xl overflow-y-auto p-6"
              onClick={(event) => event.stopPropagation()}
            >
              <div className="mb-4 flex items-start justify-between gap-4">
                <div>
                  <h2
                    id="legal-terms-heading"
                    className="font-display text-base font-bold text-slate-900 dark:text-white"
                  >
                    {headingText}
                  </h2>
                  <p className="mt-1 text-xs text-slate-600 dark:text-slate-400">
                    {tr('© 2026 Ironclax OS. All rights reserved.')}
                  </p>
                </div>
                <button
                  type="button"
                  onClick={closeDialog}
                  aria-label={tr('Close')}
                  className="inline-flex min-h-[36px] min-w-[36px] items-center justify-center rounded-lg p-1.5 text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-white/10 dark:hover:text-white"
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>

              <div role="tablist" aria-label={tr('Legal documents')} className="surface-muted mb-5 grid grid-cols-3 gap-1 p-1">
                <button
                  type="button"
                  role="tab"
                  aria-selected={activeTab === 'privacy'}
                  onClick={() => setActiveTab('privacy')}
                  className={`min-h-9 rounded-lg px-2 py-1.5 text-xs font-semibold transition-colors ${
                    activeTab === 'privacy'
                      ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                      : 'text-slate-700 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                  }`}
                >
                  {tr('Privacy Policy')}
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={activeTab === 'terms'}
                  onClick={() => setActiveTab('terms')}
                  className={`min-h-9 rounded-lg px-2 py-1.5 text-xs font-semibold transition-colors ${
                    activeTab === 'terms'
                      ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                      : 'text-slate-700 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                  }`}
                >
                  {t('footer.terms')}
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={activeTab === 'licensing'}
                  onClick={() => setActiveTab('licensing')}
                  className={`min-h-9 rounded-lg px-2 py-1.5 text-xs font-semibold transition-colors ${
                    activeTab === 'licensing'
                      ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                      : 'text-slate-700 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                  }`}
                >
                  {t('footer.licensing')}
                </button>
              </div>

              <div className="space-y-4">
                {sections.map((section) => (
                  <section key={section.heading}>
                    <h3 className="text-[13px] font-semibold text-slate-900 dark:text-white">
                      {tr(section.heading)}
                    </h3>
                    <p className="mt-1 text-xs leading-relaxed text-slate-600 dark:text-slate-300">
                      {tr(section.body)}
                    </p>
                  </section>
                ))}
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>
    </>
  );
}
