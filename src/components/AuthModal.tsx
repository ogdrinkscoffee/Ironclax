import React, { useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { AlertCircle, Cloud, Lock, Mail, ShieldCheck, X } from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { EASE_SETTLE, SPRING_MODAL } from './MotionPrimitives';

interface AuthModalProps {
  open: boolean;
  onClose: () => void;
  isFirebaseConfigured: boolean;
  authBusy: boolean;
  authError: string | null;
  onClearError: () => void;
  onSignInGoogle: () => Promise<boolean>;
  onSignInEmail: (email: string, password: string) => Promise<boolean>;
  onSignUpEmail: (email: string, password: string, displayName?: string) => Promise<boolean>;
}

export const AuthModal: React.FC<AuthModalProps> = ({
  open,
  onClose,
  isFirebaseConfigured,
  authBusy,
  authError,
  onClearError,
  onSignInGoogle,
  onSignInEmail,
  onSignUpEmail,
}) => {
  const { tr } = useI18n();
  const [mode, setMode] = useState<'signin' | 'signup'>('signin');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [localError, setLocalError] = useState<string | null>(null);
  const dialogRef = useRef<HTMLDivElement | null>(null);

  useDialogFocusTrap(open, dialogRef, onClose);

  if (!open) return null;

  const activeError = localError || authError;

  const handleGoogle = async () => {
    setLocalError(null);
    onClearError();
    const ok = await onSignInGoogle();
    if (ok) onClose();
  };

  const handleSubmitEmail = async (e: React.FormEvent) => {
    e.preventDefault();
    setLocalError(null);
    onClearError();

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !trimmedEmail.includes('@')) {
      setLocalError(tr('Enter a valid email address.'));
      return;
    }
    if (password.length < 6) {
      setLocalError(tr('Password must be at least 6 characters.'));
      return;
    }

    const ok =
      mode === 'signin'
        ? await onSignInEmail(trimmedEmail, password)
        : await onSignUpEmail(trimmedEmail, password, displayName.trim());
    if (ok) {
      setPassword('');
      onClose();
    }
  };

  return (
    <AnimatePresence>
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.16, ease: EASE_SETTLE }}
          onClick={onClose}
          className="absolute inset-0 bg-slate-950/60 backdrop-blur-sm"
        />
        <motion.div
          ref={dialogRef}
          tabIndex={-1}
          role="dialog"
          aria-modal="true"
          aria-labelledby="auth-modal-heading"
          data-testid="auth-modal"
          initial={{ opacity: 0, y: 12, scale: 0.96 }}
          animate={{ opacity: 1, y: 0, scale: 1 }}
          exit={{ opacity: 0, y: 10, scale: 0.96 }}
          transition={SPRING_MODAL}
          onClick={(e) => e.stopPropagation()}
          className="surface relative w-full max-w-md max-h-[90dvh] overflow-y-auto p-5 sm:p-6"
        >
          <div className="flex items-start justify-between gap-3 border-b border-slate-200/80 pb-4 dark:border-white/10">
            <div className="flex items-center gap-2.5">
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-sky-500/10 text-sky-600 dark:bg-sky-400/10 dark:text-sky-400">
                <Cloud className="h-5 w-5" aria-hidden="true" />
              </div>
              <div>
                <h2
                  id="auth-modal-heading"
                  className="font-display text-base font-bold text-slate-900 dark:text-white"
                >
                  {tr('Ironclax Cloud Sync')}
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  {tr('Project: ironclaxos · Optional sync across Android & Web')}
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label={tr('Close dialog')}
              className="inline-flex h-9 w-9 items-center justify-center rounded-xl text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/[0.08]"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>
          </div>

          {!isFirebaseConfigured && (
            <div
              role="status"
              className="mt-4 rounded-xl border border-amber-300/70 bg-amber-50/80 p-3 text-xs text-amber-900 dark:border-amber-500/30 dark:bg-amber-500/10 dark:text-amber-200"
            >
              <p className="font-semibold">{tr('Firebase API Key Needed in Config')}</p>
              <p className="mt-1 leading-relaxed">
                {tr(
                  'Replace PASTE_IN_CODE_TAB in firebase-applet-config.json (or set VITE_FIREBASE_API_KEY) to enable Google Sign-In and Firestore sync. Local offline kiosk mode remains 100% active.'
                )}
              </p>
            </div>
          )}

          {activeError && (
            <div
              role="alert"
              className="mt-4 flex items-start gap-2 rounded-xl border border-red-200 bg-red-50/80 p-3 text-xs text-red-700 dark:border-red-900/60 dark:bg-red-950/40 dark:text-red-300"
            >
              <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{activeError}</span>
            </div>
          )}

          <div className="mt-5 space-y-4">
            <button
              type="button"
              disabled={authBusy || !isFirebaseConfigured}
              onClick={handleGoogle}
              data-testid="google-signin-button"
              className="flex min-h-11 w-full items-center justify-center gap-2.5 rounded-xl border border-slate-300 bg-white px-4 text-sm font-semibold text-slate-900 shadow-xs transition-colors hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50 dark:border-white/15 dark:bg-white/[0.06] dark:text-white dark:hover:bg-white/[0.1]"
            >
              <ShieldCheck className="h-4 w-4 text-sky-600 dark:text-sky-400" aria-hidden="true" />
              <span>{tr('Continue with Google')}</span>
            </button>

            <div className="relative flex items-center py-1">
              <div className="flex-grow border-t border-slate-200 dark:border-white/10" />
              <span className="mx-3 shrink text-[11px] font-medium text-slate-500 dark:text-slate-400">
                {tr('or Email & Password')}
              </span>
              <div className="flex-grow border-t border-slate-200 dark:border-white/10" />
            </div>

            <div role="tablist" className="surface-muted grid grid-cols-2 gap-1 p-1">
              <button
                type="button"
                role="tab"
                aria-selected={mode === 'signin'}
                onClick={() => {
                  setMode('signin');
                  setLocalError(null);
                  onClearError();
                }}
                className={`min-h-9 rounded-lg px-2 py-1.5 text-xs font-semibold transition-colors ${
                  mode === 'signin'
                    ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                }`}
              >
                {tr('Sign In')}
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={mode === 'signup'}
                onClick={() => {
                  setMode('signup');
                  setLocalError(null);
                  onClearError();
                }}
                className={`min-h-9 rounded-lg px-2 py-1.5 text-xs font-semibold transition-colors ${
                  mode === 'signup'
                    ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                    : 'text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white'
                }`}
              >
                {tr('Create Account')}
              </button>
            </div>

            <form onSubmit={handleSubmitEmail} className="space-y-3">
              {mode === 'signup' && (
                <div>
                  <label className="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                    {tr('Display Name (Optional)')}
                  </label>
                  <input
                    type="text"
                    value={displayName}
                    onChange={(e) => setDisplayName(e.target.value)}
                    placeholder="Omar"
                    maxLength={80}
                    className="w-full rounded-xl border border-slate-200 bg-white px-3 py-2.5 text-xs text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/15 dark:bg-slate-900 dark:text-white"
                  />
                </div>
              )}

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                  {tr('Email Address')}
                </label>
                <div className="relative">
                  <Mail
                    className="pointer-events-none absolute start-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="you@example.com"
                    className="w-full rounded-xl border border-slate-200 bg-white py-2.5 pe-3 ps-9 text-xs text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/15 dark:bg-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <div>
                <label className="mb-1 block text-xs font-medium text-slate-700 dark:text-slate-300">
                  {tr('Password')}
                </label>
                <div className="relative">
                  <Lock
                    className="pointer-events-none absolute start-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    type="password"
                    required
                    minLength={6}
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="••••••••"
                    className="w-full rounded-xl border border-slate-200 bg-white py-2.5 pe-3 ps-9 text-xs text-slate-900 focus:border-sky-500 focus:outline-none dark:border-white/15 dark:bg-slate-900 dark:text-white"
                  />
                </div>
              </div>

              <button
                type="submit"
                disabled={authBusy || !isFirebaseConfigured}
                className="btn-primary min-h-10 w-full text-xs disabled:cursor-not-allowed disabled:opacity-50"
              >
                {authBusy
                  ? tr('Connecting...')
                  : mode === 'signin'
                  ? tr('Sign In with Email')
                  : tr('Create Cloud Account')}
              </button>
            </form>

            <p className="text-center text-[11px] leading-relaxed text-slate-600 dark:text-slate-400">
              {tr('Prefer zero accounts? Dismiss this dialog anytime—every kiosk tool works 100% offline.')}
            </p>
          </div>
        </motion.div>
      </div>
    </AnimatePresence>
  );
};
