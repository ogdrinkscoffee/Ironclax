import { initializeApp } from 'firebase/app';
import {
  GoogleAuthProvider,
  User,
  createUserWithEmailAndPassword,
  deleteUser,
  getAuth,
  onAuthStateChanged,
  sendEmailVerification,
  sendPasswordResetEmail,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
  updateProfile,
} from 'firebase/auth';
import { doc, getDocFromServer, getFirestore } from 'firebase/firestore';
import firebaseConfig from '../firebase-applet-config.json';

const app = initializeApp(firebaseConfig);
export const db = getFirestore(app, firebaseConfig.firestoreDatabaseId);
export const auth = getAuth(app);
export const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: 'select_account' });

export enum OperationType {
  CREATE = 'create',
  UPDATE = 'update',
  DELETE = 'delete',
  LIST = 'list',
  GET = 'get',
  WRITE = 'write',
}

export interface FirestoreErrorInfo {
  error: string;
  operationType: OperationType;
  path: string | null;
  authInfo: {
    userId?: string | null;
    emailVerified?: boolean | null;
    isAnonymous?: boolean | null;
    providerIds?: string[];
  };
}

export function handleFirestoreError(
  error: unknown,
  operationType: OperationType,
  path: string | null
): never {
  const errInfo: FirestoreErrorInfo = {
    error: error instanceof Error ? error.message : String(error),
    authInfo: {
      userId: auth.currentUser?.uid,
      emailVerified: auth.currentUser?.emailVerified,
      isAnonymous: auth.currentUser?.isAnonymous,
      providerIds:
        auth.currentUser?.providerData?.map((provider) => provider.providerId) || [],
    },
    operationType,
    path,
  };
  console.error('Firestore Error:', errInfo.operationType, errInfo.path ?? 'unknown');
  throw new Error(JSON.stringify(errInfo));
}

export async function testConnection(): Promise<boolean> {
  try {
    await getDocFromServer(doc(db, 'test', 'connection'));
    return true;
  } catch (error) {
    if (error instanceof Error && error.message.includes('the client is offline')) {
      console.error('Please check your Firebase configuration.');
      return false;
    }
    return true;
  }
}

export async function signInWithGoogleAccount(): Promise<User> {
  const result = await signInWithPopup(auth, googleProvider);
  return result.user;
}

export async function signInWithEmailAccount(
  email: string,
  password: string
): Promise<User> {
  const result = await signInWithEmailAndPassword(auth, email.trim(), password);
  return result.user;
}

export async function signUpWithEmailAccount(
  email: string,
  password: string,
  displayName?: string
): Promise<User> {
  const result = await createUserWithEmailAndPassword(auth, email.trim(), password);
  const cleanName = displayName?.trim().slice(0, 80);
  if (cleanName) {
    await updateProfile(result.user, { displayName: cleanName }).catch(() => {
      // Profile display name is optional; do not fail account creation.
    });
  }
  await sendEmailVerification(result.user).catch(() => {
    // Verification can also be triggered from the dashboard banner.
  });
  return result.user;
}

export async function resendVerificationEmail(): Promise<void> {
  if (!auth.currentUser) {
    throw new Error('No signed-in user.');
  }
  await sendEmailVerification(auth.currentUser);
}

export async function refreshCurrentUser(): Promise<User | null> {
  if (!auth.currentUser) return null;
  await auth.currentUser.reload();
  return auth.currentUser;
}

export async function sendPasswordReset(email: string): Promise<void> {
  await sendPasswordResetEmail(auth, email.trim());
}

export async function signOutAccount(): Promise<void> {
  await signOut(auth);
}

export async function deleteCurrentUserAccount(): Promise<void> {
  if (!auth.currentUser) {
    throw new Error('No signed-in user.');
  }
  await deleteUser(auth.currentUser);
}

export function formatFirebaseAuthError(error: unknown): string {
  const code =
    typeof error === 'object' && error !== null && 'code' in error
      ? String((error as { code?: unknown }).code ?? '')
      : '';
  switch (code) {
    case 'auth/invalid-email':
      return 'Enter a valid email address.';
    case 'auth/user-disabled':
      return 'This account has been disabled.';
    case 'auth/user-not-found':
    case 'auth/wrong-password':
    case 'auth/invalid-credential':
      return 'Incorrect email or password.';
    case 'auth/email-already-in-use':
      return 'An account with this email already exists. Try signing in instead.';
    case 'auth/weak-password':
      return 'Password must be at least 6 characters.';
    case 'auth/too-many-requests':
      return 'Too many attempts. Wait a moment and try again.';
    case 'auth/operation-not-allowed':
      return 'This sign-in method is not enabled yet in Firebase Console. Enable Google and Email/Password under Authentication → Sign-in method.';
    case 'auth/unauthorized-domain':
      return 'This website domain is not authorized in Firebase Console yet. Add it under Authentication → Settings → Authorized domains.';
    case 'auth/account-exists-with-different-credential':
      return 'This email is already linked to another sign-in method. Sign in with the original method.';
    case 'auth/popup-closed-by-user':
      return 'Google Sign-In window was closed before completing.';
    case 'auth/cancelled-popup-request':
      return 'Google Sign-In was interrupted by another sign-in request. Please try again.';
    case 'auth/popup-blocked':
      return 'Browser blocked the Google Sign-In popup. Allow popups for this site and try again.';
    case 'auth/requires-recent-login':
      return 'For security, please sign out and sign back in right before deleting your account.';
    case 'auth/network-request-failed':
      return 'Network error while contacting authentication service.';
    default:
      return error instanceof Error ? error.message : 'Authentication failed. Please try again.';
  }
}

export { onAuthStateChanged, firebaseConfig };
export type { User };

