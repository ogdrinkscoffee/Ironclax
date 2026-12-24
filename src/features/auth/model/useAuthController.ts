import { useCallback, useEffect, useState } from 'react';
import {
  User,
  createUserWithEmailAndPassword,
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  updateProfile,
} from 'firebase/auth';
import { doc, getDoc, setDoc, updateDoc } from 'firebase/firestore';
import {
  OperationType,
  auth,
  db,
  googleProvider,
  handleFirestoreError,
  isFirebaseConfigured,
} from '../../../firebase';
import { isNetworkUnavailableError } from '../../../shared/lib/storage';
import { logRecoverableError } from '../../../utils/safeLog';

export interface AuthControllerState {
  authReady: boolean;
  user: User | null;
  userBootstrapReady: boolean;
  authBusy: boolean;
  authError: string | null;
  isFirebaseConfigured: boolean;
  clearAuthError: () => void;
  signInWithGoogle: () => Promise<boolean>;
  signInWithEmail: (email: string, password: string) => Promise<boolean>;
  signUpWithEmail: (email: string, password: string, displayName?: string) => Promise<boolean>;
  signOutUser: () => Promise<void>;
}

function mapFirebaseAuthError(err: unknown): string {
  const code =
    typeof err === 'object' && err !== null && 'code' in err
      ? String((err as { code?: unknown }).code ?? '')
      : '';
  switch (code) {
    case 'auth/popup-closed-by-user':
      return 'Sign-in popup was closed before completing.';
    case 'auth/popup-blocked':
      return 'Popup was blocked by the browser. Allow popups for this site and try again.';
    case 'auth/invalid-credential':
    case 'auth/wrong-password':
    case 'auth/user-not-found':
      return 'Invalid email address or password.';
    case 'auth/email-already-in-use':
      return 'An account already exists with this email. Sign in with your existing method or link providers in Firebase Console.';
    case 'auth/weak-password':
      return 'Password must be at least 6 characters.';
    case 'auth/invalid-email':
      return 'Enter a valid email address.';
    case 'auth/operation-not-allowed':
      return 'This sign-in provider is not enabled yet in Firebase Console for ironclaxos.';
    case 'auth/unauthorized-domain':
      return 'Add this domain to Firebase Console -> Authentication -> Settings -> Authorized domains.';
    case 'auth/network-request-failed':
      return 'Network unavailable. Local offline kiosk mode remains active.';
    default:
      return err instanceof Error ? err.message : 'Unable to authenticate right now.';
  }
}

async function ensureUserDocuments(user: User): Promise<boolean> {
  if (!db) return false;
  const uid = user.uid;
  const nowMs = Math.floor(Date.now());
  const displayName = (user.displayName || user.email?.split('@')[0] || 'Ironclax User')
    .trim()
    .slice(0, 80);

  const userPath = `users/${uid}`;
  const userRef = doc(db, 'users', uid);
  const canonicalUser = {
    ownerId: uid,
    displayName,
    updatedAtMs: nowMs,
  };
  let userOp: OperationType = OperationType.GET;
  try {
    const snap = await getDoc(userRef);
    if (!snap.exists()) {
      userOp = OperationType.CREATE;
      await setDoc(userRef, canonicalUser);
    } else {
      const existingData = snap.data() as Record<string, unknown>;
      const existingKeys = Object.keys(existingData);
      const hasExactSchema =
        existingData.ownerId === uid &&
        existingKeys.every((k) => k === 'ownerId' || k === 'displayName' || k === 'updatedAtMs');
      if (hasExactSchema) {
        userOp = OperationType.UPDATE;
        await updateDoc(userRef, {
          displayName,
          updatedAtMs: nowMs,
        });
      } else {
        userOp = OperationType.UPDATE;
        await setDoc(userRef, canonicalUser);
      }
    }
  } catch (err) {
    if (isNetworkUnavailableError(err)) {
      logRecoverableError('auth:ensureUserRootOffline', err);
      return false;
    }
    handleFirestoreError(err, userOp, userPath);
  }

  const profilePath = `users/${uid}/private/profile`;
  const profileRef = doc(db, 'users', uid, 'private', 'profile');
  const providerIds = Array.from(
    new Set(
      (user.providerData ?? [])
        .map((p) => p?.providerId)
        .filter((id): id is string => typeof id === 'string' && id.trim().length > 0)
    )
  ).slice(0, 8);
  const email = (user.email ?? '').trim().slice(0, 254);
  const safeProviderIds = providerIds.length > 0 ? providerIds : ['password'];
  const canonicalProfile = {
    ownerId: uid,
    email,
    providerIds: safeProviderIds,
    updatedAtMs: nowMs,
  };

  let profileOp: OperationType = OperationType.GET;
  try {
    const profSnap = await getDoc(profileRef);
    if (!profSnap.exists()) {
      profileOp = OperationType.CREATE;
      await setDoc(profileRef, canonicalProfile);
    } else {
      const existingProf = profSnap.data() as Record<string, unknown>;
      const existingKeys = Object.keys(existingProf);
      const hasExactSchema =
        existingProf.ownerId === uid &&
        existingKeys.every(
          (k) => k === 'ownerId' || k === 'email' || k === 'providerIds' || k === 'updatedAtMs'
        );
      if (hasExactSchema) {
        profileOp = OperationType.UPDATE;
        await updateDoc(profileRef, {
          email,
          providerIds: safeProviderIds,
          updatedAtMs: nowMs,
        });
      } else {
        profileOp = OperationType.UPDATE;
        await setDoc(profileRef, canonicalProfile);
      }
    }
  } catch (err) {
    if (isNetworkUnavailableError(err)) {
      logRecoverableError('auth:ensurePrivateProfileOffline', err);
      return false;
    }
    handleFirestoreError(err, profileOp, profilePath);
  }

  return true;
}

export function useAuthController(): AuthControllerState {
  const [authReady, setAuthReady] = useState(!isFirebaseConfigured || !auth);
  const [user, setUser] = useState<User | null>(null);
  const [userBootstrapReady, setUserBootstrapReady] = useState(false);
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);

  useEffect(() => {
    if (!isFirebaseConfigured || !auth) {
      setAuthReady(true);
      setUser(null);
      setUserBootstrapReady(false);
      return;
    }

    const unsubscribe = onAuthStateChanged(auth, async (nextUser) => {
      setUser(nextUser);
      setAuthReady(true);
      if (!nextUser) {
        setUserBootstrapReady(false);
        return;
      }
      try {
        const ready = await ensureUserDocuments(nextUser);
        setUserBootstrapReady(ready);
      } catch (err) {
        logRecoverableError('auth:bootstrapUserDocs', err);
        setUserBootstrapReady(false);
        setAuthError(err instanceof Error ? err.message : 'Unable to prepare cloud profile.');
      }
    });

    return () => unsubscribe();
  }, []);

  const clearAuthError = useCallback(() => setAuthError(null), []);

  const signInWithGoogle = useCallback(async (): Promise<boolean> => {
    if (!auth || !isFirebaseConfigured) {
      setAuthError('Firebase API key is not configured yet in firebase-applet-config.json.');
      return false;
    }
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signInWithPopup(auth, googleProvider);
      return true;
    } catch (err) {
      setAuthError(mapFirebaseAuthError(err));
      return false;
    } finally {
      setAuthBusy(false);
    }
  }, []);

  const signInWithEmail = useCallback(async (email: string, password: string): Promise<boolean> => {
    if (!auth || !isFirebaseConfigured) {
      setAuthError('Firebase API key is not configured yet in firebase-applet-config.json.');
      return false;
    }
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signInWithEmailAndPassword(auth, email.trim(), password);
      return true;
    } catch (err) {
      setAuthError(mapFirebaseAuthError(err));
      return false;
    } finally {
      setAuthBusy(false);
    }
  }, []);

  const signUpWithEmail = useCallback(
    async (email: string, password: string, displayName?: string): Promise<boolean> => {
      if (!auth || !isFirebaseConfigured) {
        setAuthError('Firebase API key is not configured yet in firebase-applet-config.json.');
        return false;
      }
      setAuthBusy(true);
      setAuthError(null);
      try {
        const cred = await createUserWithEmailAndPassword(auth, email.trim(), password);
        const cleanName = displayName?.trim();
        if (cleanName) {
          await updateProfile(cred.user, { displayName: cleanName.slice(0, 80) });
        }
        return true;
      } catch (err) {
        setAuthError(mapFirebaseAuthError(err));
        return false;
      } finally {
        setAuthBusy(false);
      }
    },
    []
  );

  const signOutUser = useCallback(async (): Promise<void> => {
    if (!auth) return;
    setAuthBusy(true);
    setAuthError(null);
    try {
      await signOut(auth);
    } catch (err) {
      setAuthError(mapFirebaseAuthError(err));
    } finally {
      setAuthBusy(false);
    }
  }, []);

  return {
    authReady,
    user,
    userBootstrapReady,
    authBusy,
    authError,
    isFirebaseConfigured,
    clearAuthError,
    signInWithGoogle,
    signInWithEmail,
    signUpWithEmail,
    signOutUser,
  };
}
