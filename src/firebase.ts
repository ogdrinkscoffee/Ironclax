import { FirebaseApp, getApps, initializeApp } from 'firebase/app';
import {
  Auth,
  GoogleAuthProvider,
  getAuth,
} from 'firebase/auth';
import {
  Firestore,
  getFirestore,
} from 'firebase/firestore';
import firebaseAppletConfig from '../firebase-applet-config.json';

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
    tenantId?: string | null;
    providerIds?: string[];
  };
}

const envApiKey =
  typeof import.meta !== 'undefined' && import.meta.env?.VITE_FIREBASE_API_KEY
    ? String(import.meta.env.VITE_FIREBASE_API_KEY).trim()
    : '';

const configApiKey = firebaseAppletConfig.apiKey.trim();
const resolvedApiKey =
  configApiKey && !configApiKey.startsWith('PASTE_') ? configApiKey : envApiKey;

export const isFirebaseConfigured = Boolean(
  resolvedApiKey &&
    !resolvedApiKey.startsWith('PASTE_') &&
    firebaseAppletConfig.projectId &&
    firebaseAppletConfig.appId
);

export const firebaseConfig = {
  apiKey: resolvedApiKey,
  authDomain: firebaseAppletConfig.authDomain,
  projectId: firebaseAppletConfig.projectId,
  storageBucket: firebaseAppletConfig.storageBucket,
  messagingSenderId: firebaseAppletConfig.messagingSenderId,
  appId: firebaseAppletConfig.appId,
  firestoreDatabaseId:
    firebaseAppletConfig.firestoreDatabaseId ||
    'ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426',
};

let app: FirebaseApp | null = null;
let auth: Auth | null = null;
let db: Firestore | null = null;

if (isFirebaseConfigured) {
  app = getApps().length > 0 ? getApps()[0] : initializeApp(firebaseConfig);
  auth = getAuth(app);
  db = getFirestore(app, firebaseConfig.firestoreDatabaseId);
}

export const googleProvider = new GoogleAuthProvider();
googleProvider.setCustomParameters({ prompt: 'select_account' });

export { app, auth, db };

export function handleFirestoreError(
  error: unknown,
  operationType: OperationType,
  path: string | null
): never {
  const currentUser = auth?.currentUser ?? null;
  const rawMessage = error instanceof Error ? error.message : String(error);
  const errInfo: FirestoreErrorInfo = {
    error: rawMessage,
    authInfo: {
      userId: currentUser?.uid ?? null,
      emailVerified: currentUser?.emailVerified ?? null,
      isAnonymous: currentUser?.isAnonymous ?? null,
      tenantId: currentUser?.tenantId ?? null,
      providerIds:
        currentUser?.providerData
          ?.map((provider) => provider.providerId)
          .filter((id): id is string => Boolean(id)) ?? [],
    },
    operationType,
    path,
  };
  console.error('Firestore Error:', JSON.stringify(errInfo));
  throw new Error(
    `Cloud sync ${operationType} failed${path ? ` (${path})` : ''}: ${rawMessage}`
  );
}
