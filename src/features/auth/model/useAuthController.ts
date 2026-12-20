import { useCallback, useEffect, useRef, useState } from 'react';
import {
  collection,
  doc,
  getDocs,
  limit,
  query,
  writeBatch,
} from 'firebase/firestore';
import { AuthModalMode } from '../../../components/AuthModal';
import { TURNSTILE_SITE_KEY } from '../../../components/TurnstileChallenge';
import {
  User,
  auth,
  db,
  deleteCurrentUserAccount,
  formatFirebaseAuthError,
  onAuthStateChanged,
  refreshCurrentUser,
  resendVerificationEmail,
  sendPasswordReset,
  signInWithEmailAccount,
  signInWithGoogleAccount,
  signOutAccount,
  signUpWithEmailAccount,
} from '../../../firebase';
import { extractApiErrorMessage } from '../../../shared/api/problemDetails';
import { clearAccountLocalData } from '../../../shared/lib/storage';

interface UseAuthControllerOptions {
  tr: (msg: string, vars?: Record<string, string | number>) => string;
  onAuthenticated?: () => void;
  onSignedOut?: () => void;
  onAfterDeleteLocalReset?: () => void;
}

export function useAuthController({
  tr,
  onAuthenticated,
  onSignedOut,
  onAfterDeleteLocalReset,
}: UseAuthControllerOptions) {
  const [user, setUser] = useState<User | null>(null);
  const [authInitializing, setAuthInitializing] = useState(true);
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [authModalMode, setAuthModalMode] = useState<AuthModalMode>('signin');
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [authRefreshNonce, setAuthRefreshNonce] = useState(0);

  const authActionBusyRef = useRef(false);
  const authFailuresRef = useRef(0);
  const authCooldownUntilRef = useRef(0);
  const onAuthenticatedRef = useRef(onAuthenticated);
  const onSignedOutRef = useRef(onSignedOut);
  onAuthenticatedRef.current = onAuthenticated;
  onSignedOutRef.current = onSignedOut;

  useEffect(() => {
    const unsub = onAuthStateChanged(
      auth,
      (nextUser) => {
        setUser(nextUser);
        setAuthInitializing(false);
        if (nextUser) {
          setAuthModalOpen(false);
          onAuthenticatedRef.current?.();
        } else {
          onSignedOutRef.current?.();
        }
      },
      (err) => {
        setAuthInitializing(false);
        setAuthError(err instanceof Error ? err.message : tr('Authentication listener failed.'));
      }
    );
    return () => unsub();
  }, [tr]);

  const runAuthChallengeAction = async (
    challenge: { captchaToken: string; website: string },
    action: () => Promise<unknown>,
    fallbackError: string
  ): Promise<boolean> => {
    if (authActionBusyRef.current) return false;
    if (challenge.website.trim().length > 0) {
      setAuthError(tr('Automated submission rejected.'));
      return false;
    }
    const turnstileEnabled = Boolean(TURNSTILE_SITE_KEY);
    if (turnstileEnabled && !challenge.captchaToken) {
      setAuthError(tr('Please complete the Turnstile verification challenge first.'));
      return false;
    }
    const now = Date.now();
    if (now < authCooldownUntilRef.current) {
      const waitSecs = Math.max(1, Math.ceil((authCooldownUntilRef.current - now) / 1000));
      setAuthError(tr('Too many sign-in attempts. Wait {s}s and try again.', { s: waitSecs }));
      return false;
    }

    authActionBusyRef.current = true;
    setAuthBusy(true);
    setAuthError(null);
    try {
      if (turnstileEnabled) {
        const verifyResponse = await fetch('/api/auth/verify-turnstile', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            captchaToken: challenge.captchaToken,
            website: challenge.website,
          }),
        });
        const rawText = await verifyResponse.text();
        let verifyData: Record<string, unknown> = {};
        if (rawText) {
          try {
            verifyData = JSON.parse(rawText) as Record<string, unknown>;
          } catch (parseErr) {
            console.warn(
              '[useAuthController:verifyTurnstileJson]',
              parseErr instanceof Error ? parseErr.message : String(parseErr)
            );
            verifyData = {};
          }
        }
        if (!verifyResponse.ok || !verifyData.ok) {
          setAuthError(
            extractApiErrorMessage(
              verifyData,
              tr('Bot verification failed ({status}). Please try again.', {
                status: verifyResponse.status,
              })
            )
          );
          return false;
        }
      }

      await action();
      authFailuresRef.current = 0;
      authCooldownUntilRef.current = 0;
      return true;
    } catch (err) {
      const errorCode =
        typeof err === 'object' && err !== null && 'code' in err
          ? String((err as { code?: unknown }).code ?? '')
          : '';
      const nonBruteForceError =
        errorCode === 'auth/popup-closed-by-user' ||
        errorCode === 'auth/cancelled-popup-request' ||
        errorCode === 'auth/popup-blocked' ||
        errorCode === 'auth/unauthorized-domain';
      if (!nonBruteForceError) {
        const nextFails = authFailuresRef.current + 1;
        authFailuresRef.current = nextFails;
        if (nextFails >= 3) {
          authCooldownUntilRef.current = Date.now() + Math.min(60_000, 5_000 * 2 ** (nextFails - 3));
        }
      }
      setAuthError(err ? formatFirebaseAuthError(err) : fallbackError);
      return false;
    } finally {
      authActionBusyRef.current = false;
      setAuthBusy(false);
    }
  };

  const handleSignInGoogle = useCallback(
    (challenge: { captchaToken: string; website: string }) =>
      runAuthChallengeAction(
        challenge,
        () => signInWithGoogleAccount(),
        tr('Google Sign-In cancelled or blocked.')
      ),
    [tr]
  );

  const handleSignInEmail = useCallback(
    (params: { email: string; password: string; captchaToken: string; website: string }) =>
      runAuthChallengeAction(
        { captchaToken: params.captchaToken, website: params.website },
        () => signInWithEmailAccount(params.email, params.password),
        tr('Unable to sign in with email.')
      ),
    [tr]
  );

  const handleSignUpEmail = useCallback(
    (params: {
      email: string;
      password: string;
      displayName: string;
      captchaToken: string;
      website: string;
    }) =>
      runAuthChallengeAction(
        { captchaToken: params.captchaToken, website: params.website },
        () => signUpWithEmailAccount(params.email, params.password, params.displayName),
        tr('Unable to create account.')
      ),
    [tr]
  );

  const handlePasswordReset = useCallback(async (email: string): Promise<boolean> => {
    if (authActionBusyRef.current) return false;
    authActionBusyRef.current = true;
    setAuthBusy(true);
    setAuthError(null);
    try {
      await sendPasswordReset(email);
      return true;
    } catch (err) {
      setAuthError(formatFirebaseAuthError(err));
      return false;
    } finally {
      authActionBusyRef.current = false;
      setAuthBusy(false);
    }
  }, []);

  const handleResendVerification = useCallback(async (): Promise<boolean> => {
    try {
      await resendVerificationEmail();
      return true;
    } catch (err) {
      setAuthError(formatFirebaseAuthError(err));
      return false;
    }
  }, []);

  const handleRefreshVerification = useCallback(async (): Promise<boolean> => {
    try {
      const reloaded = await refreshCurrentUser();
      if (reloaded) {
        setUser(reloaded);
        setAuthRefreshNonce((n) => n + 1);
      }
      return Boolean(reloaded?.emailVerified);
    } catch (err) {
      setAuthError(formatFirebaseAuthError(err));
      return false;
    }
  }, []);

  const handleSignOut = useCallback(async () => {
    if (authActionBusyRef.current) return;
    authActionBusyRef.current = true;
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signOutAccount();
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : tr('Failed to sign out.'));
    } finally {
      authActionBusyRef.current = false;
      setAuthBusy(false);
    }
  }, [tr]);

  const handleDeleteAccountAndData = useCallback(async (): Promise<{
    ok: boolean;
    error?: string;
  }> => {
    const activeUser = auth.currentUser;
    if (!activeUser) {
      return { ok: false, error: tr('Sign in first.') };
    }
    if (authActionBusyRef.current) {
      return { ok: false, error: tr('An account action is already in progress.') };
    }

    authActionBusyRef.current = true;
    setAuthBusy(true);
    setAuthError(null);
    try {
      // Only verified sessions hold Firestore read/delete permission under security rules.
      if (activeUser.emailVerified) {
        const uid = activeUser.uid;
        const deleteSubcollection = async (subcollection: 'devices' | 'growth') => {
          while (true) {
            const snap = await getDocs(
              query(collection(db, 'users', uid, subcollection), limit(50))
            );
            if (snap.empty) break;
            const batch = writeBatch(db);
            for (const docSnap of snap.docs) {
              batch.delete(docSnap.ref);
            }
            await batch.commit();
          }
        };

        await deleteSubcollection('devices');
        await deleteSubcollection('growth');

        const rootBatch = writeBatch(db);
        rootBatch.delete(doc(db, 'users', uid));
        await rootBatch.commit();
      }

      await deleteCurrentUserAccount();
      clearAccountLocalData();
      onAfterDeleteLocalReset?.();
      onSignedOutRef.current?.();
      return { ok: true };
    } catch (err) {
      const msg = formatFirebaseAuthError(err);
      setAuthError(msg);
      return { ok: false, error: msg };
    } finally {
      authActionBusyRef.current = false;
      setAuthBusy(false);
    }
  }, [onAfterDeleteLocalReset, tr]);

  return {
    user,
    authInitializing,
    authModalOpen,
    setAuthModalOpen,
    authModalMode,
    setAuthModalMode,
    authBusy,
    authError,
    setAuthError,
    authRefreshNonce,
    handleSignInGoogle,
    handleSignInEmail,
    handleSignUpEmail,
    handlePasswordReset,
    handleResendVerification,
    handleRefreshVerification,
    handleSignOut,
    handleDeleteAccountAndData,
  };
}
