import React, { useCallback, useEffect, useId, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  AlertCircle,
  CheckCircle2,
  Eye,
  EyeOff,
  KeyRound,
  Lock,
  Mail,
  ShieldCheck,
  User as UserIcon,
  X,
} from 'lucide-react';
import { useI18n } from '../i18n/LocaleProvider';
import { useDialogFocusTrap } from '../shared/lib/useDialogFocusTrap';
import { EASE_SETTLE, SPRING_MODAL } from './MotionPrimitives';
import { TURNSTILE_SITE_KEY, TurnstileChallenge } from './TurnstileChallenge';

export type AuthModalMode = 'signin' | 'signup' | 'reset';

interface AuthModalProps {
  open: boolean;
  initialMode?: AuthModalMode;
  authBusy: boolean;
  authError: string | null;
  onClose: () => void;
  onClearError: () => void;
  onGoogleSignIn: (challenge: { captchaToken: string; website: string }) => Promise<boolean>;
  onEmailSignIn: (params: {
    email: string;
    password: string;
    captchaToken: string;
    website: string;
  }) => Promise<boolean>;
  onEmailSignUp: (params: {
    email: string;
    password: string;
    displayName: string;
    captchaToken: string;
    website: string;
  }) => Promise<boolean>;
  onPasswordReset: (email: string) => Promise<boolean>;
}

export const AuthModal: React.FC<AuthModalProps> = ({
  open,
  initialMode = 'signin',
  authBusy,
  authError,
  onClose,
  onClearError,
  onGoogleSignIn,
  onEmailSignIn,
  onEmailSignUp,
  onPasswordReset,
}) => {
  const { tr } = useI18n();
  const titleId = useId();
  const [mode, setMode] = useState<AuthModalMode>(initialMode);
  const [email, setEmail] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);
  const [resetSent, setResetSent] = useState(false);

  const [captchaToken, setCaptchaToken] = useState<string | null>(null);
  const [honeypot, setHoneypot] = useState('');
  const [turnstileResetKey, setTurnstileResetKey] = useState(0);
  const dialogRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    setMode(initialMode);
    setLocalError(null);
    setResetSent(false);
    onClearError();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, initialMode]);

  const handleEscapeClose = useCallback(() => {
    if (!authBusy) {
      onClose();
    }
  }, [authBusy, onClose]);

  useDialogFocusTrap(open, dialogRef, handleEscapeClose);

  const switchMode = (nextMode: AuthModalMode) => {
    setMode(nextMode);
    setLocalError(null);
    setResetSent(false);
    onClearError();
  };

  const turnstileRequired = Boolean(TURNSTILE_SITE_KEY);
  const effectiveToken = turnstileRequired ? captchaToken ?? '' : 'no-turnstile-configured';

  const handleGoogleClick = async () => {
    setLocalError(null);
    onClearError();
    if (turnstileRequired && !captchaToken) {
      setLocalError(tr('Please complete the verification check below first.'));
      return;
    }
    const ok = await onGoogleSignIn({
      captchaToken: effectiveToken,
      website: honeypot,
    });
    if (ok) {
      onClose();
    } else if (turnstileRequired) {
      setCaptchaToken(null);
      setTurnstileResetKey((k) => k + 1);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLocalError(null);
    onClearError();

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setLocalError(tr('Enter a valid email address.'));
      return;
    }

    if (mode === 'reset') {
      const ok = await onPasswordReset(trimmedEmail);
      if (ok) {
        setResetSent(true);
      }
      return;
    }

    if (password.length < 6) {
      setLocalError(tr('Password must be at least 6 characters.'));
      return;
    }

    if (mode === 'signup' && password !== confirmPassword) {
      setLocalError(tr('Passwords do not match.'));
      return;
    }

    if (turnstileRequired && !captchaToken) {
      setLocalError(tr('Please complete the verification check below first.'));
      return;
    }

    const ok =
      mode === 'signup'
        ? await onEmailSignUp({
            email: trimmedEmail,
            password,
            displayName: displayName.trim(),
            captchaToken: effectiveToken,
            website: honeypot,
          })
        : await onEmailSignIn({
            email: trimmedEmail,
            password,
            captchaToken: effectiveToken,
            website: honeypot,
          });

    if (ok) {
      setPassword('');
      setConfirmPassword('');
      onClose();
    } else if (turnstileRequired) {
      setCaptchaToken(null);
      setTurnstileResetKey((k) => k + 1);
    }
  };

  const shownError = localError ?? authError;

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          key="auth-modal-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.18, ease: EASE_SETTLE }}
          onClick={(e) => {
            if (e.target === e.currentTarget && !authBusy) {
              onClose();
            }
          }}
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4 backdrop-blur-sm"
        >
          <motion.div
            ref={dialogRef}
            tabIndex={-1}
            role="dialog"
            aria-modal="true"
            aria-labelledby={titleId}
            data-testid="auth-modal"
            initial={{ opacity: 0, y: 14, scale: 0.97 }}
            animate={{ opacity: 1, y: 0, scale: 1 }}
            exit={{ opacity: 0, y: 10, scale: 0.97 }}
            transition={SPRING_MODAL}
            className="surface relative w-full max-w-md max-h-[90dvh] overflow-y-auto p-5 sm:p-7"
          >
            <button
              type="button"
              onClick={onClose}
              disabled={authBusy}
              aria-label={tr('Close dialog')}
              className="absolute end-3 top-3 inline-flex h-10 w-10 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-slate-100 hover:text-slate-900 disabled:opacity-50 dark:text-slate-300 dark:hover:bg-white/[0.08] dark:hover:text-white"
            >
              <X className="h-4 w-4" aria-hidden="true" />
            </button>

            <div className="flex items-center gap-2.5">
              <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-sky-200/80 bg-sky-50 text-sky-700 dark:border-sky-500/25 dark:bg-sky-500/15 dark:text-sky-300">
                <ShieldCheck className="h-5 w-5" aria-hidden="true" />
              </span>
              <div>
                <h2
                  id={titleId}
                  className="font-display text-lg font-bold tracking-tight text-slate-900 dark:text-white"
                >
                  {mode === 'signup'
                    ? tr('Create your Ironclax sync account')
                    : mode === 'reset'
                    ? tr('Reset your password')
                    : tr('Sign in to sync your phone')}
                </h2>
                <p className="text-xs text-slate-600 dark:text-slate-400">
                  {tr('Use Google or email to link your Android device and PC dashboard.')}
                </p>
              </div>
            </div>

            {mode !== 'reset' && (
              <div className="mt-5">
                <button
                  type="button"
                  data-testid="modal-google-signin-button"
                  disabled={authBusy}
                  onClick={() => void handleGoogleClick()}
                  className="flex min-h-11 w-full items-center justify-center gap-2.5 rounded-xl border border-slate-200 bg-white px-4 text-sm font-semibold text-slate-800 shadow-xs transition-colors hover:bg-slate-50 disabled:opacity-50 dark:border-white/15 dark:bg-white/[0.05] dark:text-white dark:hover:bg-white/[0.09]"
                >
                  <svg className="h-4 w-4 shrink-0" viewBox="0 0 24 24" aria-hidden="true">
                    <path
                      fill="#4285F4"
                      d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17Z"
                    />
                    <path
                      fill="#34A853"
                      d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.11-6.72-4.96H1.29v3.14C3.26 21.3 7.31 24 12 24Z"
                    />
                    <path
                      fill="#FBBC05"
                      d="M5.28 14.24c-.24-.72-.38-1.49-.38-2.24s.14-1.52.38-2.24V6.62H1.29C.47 8.24 0 10.06 0 12s.47 3.76 1.29 5.38l3.99-3.14Z"
                    />
                    <path
                      fill="#EA4335"
                      d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0 7.31 0 3.26 2.7 1.29 6.62l3.99 3.14c.95-2.85 3.6-4.96 6.72-4.96Z"
                    />
                  </svg>
                  <span>{tr('Continue with Google')}</span>
                </button>

                <div className="my-4 flex items-center gap-3 text-[11px] font-medium text-slate-600 dark:text-slate-400">
                  <span className="h-px flex-1 bg-slate-200 dark:bg-white/10" aria-hidden="true" />
                  <span>{tr('or use email and password')}</span>
                  <span className="h-px flex-1 bg-slate-200 dark:bg-white/10" aria-hidden="true" />
                </div>

                <div className="surface-muted grid grid-cols-2 gap-1 p-1">
                  <button
                    type="button"
                    onClick={() => switchMode('signin')}
                    className={`min-h-10 rounded-lg py-2 text-xs font-semibold transition-colors ${
                      mode === 'signin'
                        ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                    }`}
                  >
                    {tr('Sign In')}
                  </button>
                  <button
                    type="button"
                    onClick={() => switchMode('signup')}
                    className={`min-h-10 rounded-lg py-2 text-xs font-semibold transition-colors ${
                      mode === 'signup'
                        ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-800 dark:text-white'
                        : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white'
                    }`}
                  >
                    {tr('Create Account')}
                  </button>
                </div>
              </div>
            )}

            <form onSubmit={(e) => void handleSubmit(e)} className="mt-4 space-y-3">
              {mode === 'signup' && (
                <div className="space-y-1">
                  <label
                    htmlFor="auth-display-name"
                    className="block text-xs font-medium text-slate-700 dark:text-slate-300"
                  >
                    {tr('Name (optional)')}
                  </label>
                  <div className="relative">
                    <UserIcon
                      className="pointer-events-none absolute start-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                      aria-hidden="true"
                    />
                    <input
                      id="auth-display-name"
                      type="text"
                      autoComplete="name"
                      maxLength={80}
                      value={displayName}
                      onChange={(e) => setDisplayName(e.target.value)}
                      placeholder={tr('e.g. Alex')}
                      className="h-10 w-full rounded-xl border border-slate-300 bg-white ps-9 pe-3 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-600 dark:border-white/15 dark:bg-slate-950 dark:text-white dark:placeholder:text-slate-500"
                    />
                  </div>
                </div>
              )}

              <div className="space-y-1">
                <label
                  htmlFor="auth-email"
                  className="block text-xs font-medium text-slate-700 dark:text-slate-300"
                >
                  {tr('Email address')}
                </label>
                <div className="relative">
                  <Mail
                    className="pointer-events-none absolute start-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                    aria-hidden="true"
                  />
                  <input
                    id="auth-email"
                    type="email"
                    required
                    autoComplete="email"
                    value={email}
                    onChange={(e) => {
                      setLocalError(null);
                      setEmail(e.target.value);
                    }}
                    placeholder="you@example.com"
                    className="h-10 w-full rounded-xl border border-slate-300 bg-white ps-9 pe-3 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-600 dark:border-white/15 dark:bg-slate-950 dark:text-white dark:placeholder:text-slate-500"
                  />
                </div>
              </div>

              {mode !== 'reset' && (
                <div className="space-y-1">
                  <div className="flex items-center justify-between gap-2">
                    <label
                      htmlFor="auth-password"
                      className="block text-xs font-medium text-slate-700 dark:text-slate-300"
                    >
                      {tr('Password')}
                    </label>
                    {mode === 'signin' && (
                      <button
                        type="button"
                        onClick={() => switchMode('reset')}
                        className="inline-flex min-h-10 items-center px-1.5 text-[11px] font-medium text-sky-700 hover:underline dark:text-sky-400"
                      >
                        {tr('Forgot password?')}
                      </button>
                    )}
                  </div>
                  <div className="relative">
                    <Lock
                      className="pointer-events-none absolute start-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                      aria-hidden="true"
                    />
                    <input
                      id="auth-password"
                      type={showPassword ? 'text' : 'password'}
                      required
                      minLength={6}
                      autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
                      value={password}
                      onChange={(e) => {
                        setLocalError(null);
                        setPassword(e.target.value);
                      }}
                      placeholder={tr('At least 6 characters')}
                      className="h-10 w-full rounded-xl border border-slate-300 bg-white ps-9 pe-11 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-600 dark:border-white/15 dark:bg-slate-950 dark:text-white dark:placeholder:text-slate-500"
                    />
                    <button
                      type="button"
                      onClick={() => setShowPassword((prev) => !prev)}
                      aria-label={showPassword ? tr('Hide password') : tr('Show password')}
                      className="absolute end-0.5 top-1/2 inline-flex h-10 w-10 -translate-y-1/2 items-center justify-center rounded-lg text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-white"
                    >
                      {showPassword ? (
                        <EyeOff className="h-3.5 w-3.5" aria-hidden="true" />
                      ) : (
                        <Eye className="h-3.5 w-3.5" aria-hidden="true" />
                      )}
                    </button>
                  </div>
                </div>
              )}

              {mode === 'signup' && (
                <div className="space-y-1">
                  <label
                    htmlFor="auth-confirm-password"
                    className="block text-xs font-medium text-slate-700 dark:text-slate-300"
                  >
                    {tr('Confirm password')}
                  </label>
                  <div className="relative">
                    <KeyRound
                      className="pointer-events-none absolute start-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                      aria-hidden="true"
                    />
                    <input
                      id="auth-confirm-password"
                      type={showPassword ? 'text' : 'password'}
                      required
                      minLength={6}
                      autoComplete="new-password"
                      value={confirmPassword}
                      onChange={(e) => {
                        setLocalError(null);
                        setConfirmPassword(e.target.value);
                      }}
                      placeholder={tr('Re-enter your password')}
                      className="h-10 w-full rounded-xl border border-slate-300 bg-white ps-9 pe-3 text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-sky-600 dark:border-white/15 dark:bg-slate-950 dark:text-white dark:placeholder:text-slate-500"
                    />
                  </div>
                </div>
              )}

              {turnstileRequired ? (
                <TurnstileChallenge
                  honeypot={honeypot}
                  onHoneypotChange={setHoneypot}
                  onTokenChange={setCaptchaToken}
                  resetCounter={turnstileResetKey}
                />
              ) : (
                <div className="sr-only" aria-hidden="true">
                  <input
                    type="text"
                    name="website"
                    tabIndex={-1}
                    autoComplete="off"
                    value={honeypot}
                    onChange={(e) => setHoneypot(e.target.value)}
                  />
                </div>
              )}

              {shownError && (
                <div
                  role="alert"
                  className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 p-3 text-xs font-medium text-red-900 dark:border-red-900/70 dark:bg-red-950/60 dark:text-red-200"
                >
                  <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-red-600 dark:text-red-400" aria-hidden="true" />
                  <span>{tr(shownError)}</span>
                </div>
              )}

              {resetSent && (
                <div
                  role="status"
                  className="flex items-start gap-2 rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-xs font-medium text-emerald-900 dark:border-emerald-900/70 dark:bg-emerald-950/60 dark:text-emerald-200"
                >
                  <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
                  <span>{tr('Password reset email sent. Check your inbox and follow the link.')}</span>
                </div>
              )}

              <button
                type="submit"
                data-testid="modal-email-submit-button"
                disabled={authBusy}
                className="btn-primary min-h-11 w-full text-sm disabled:opacity-50"
              >
                {authBusy
                  ? tr('Please wait...')
                  : mode === 'signup'
                  ? tr('Create Account & Send Verification')
                  : mode === 'reset'
                  ? tr('Send Password Reset Email')
                  : tr('Sign In with Email')}
              </button>

              {mode === 'reset' && (
                <button
                  type="button"
                  onClick={() => switchMode('signin')}
                  className="min-h-10 w-full py-2 text-center text-xs font-medium text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white"
                >
                  {tr('Back to Sign In')}
                </button>
              )}
            </form>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
};
