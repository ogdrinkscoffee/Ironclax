/**
 * Copyright (c) 2026 [Your Name / Studio Name]. All Rights Reserved.
 * Proprietary and confidential. Unauthorized copying, reverse-engineering,
 * modification, or redistribution of this file is strictly prohibited.
 */
import { useCallback, useEffect, useRef, useState } from 'react';
import {
  DocumentData,
  QueryDocumentSnapshot,
  Timestamp,
  collection,
  doc,
  getDoc,
  getDocs,
  limit,
  onSnapshot,
  query,
  serverTimestamp,
  setDoc,
  startAfter,
  updateDoc,
  where,
  writeBatch,
} from 'firebase/firestore';
import { AuthModal, AuthModalMode } from './components/AuthModal';
import { DashboardSection, SignedInDashboard } from './components/SignedInDashboard';
import { TURNSTILE_SITE_KEY } from './components/TurnstileChallenge';
import { WelcomeScrollPage } from './components/WelcomeScrollPage';
import { useI18n } from './i18n/LocaleProvider';
import { APK_META } from './generated/apkMeta';
import { evaluateSimulatorVersionReset } from './utils/stateReset';
import {
  User,
  auth,
  db,
  formatFirebaseAuthError,
  onAuthStateChanged,
  refreshCurrentUser,
  resendVerificationEmail,
  sendPasswordReset,
  signInWithEmailAccount,
  signInWithGoogleAccount,
  signOutAccount,
  signUpWithEmailAccount,
  testConnection,
} from './firebase';
import {
  CloudDeviceSnapshot,
  CloudGrowthSnapshot,
  SyncSourceTag,
  applyRemoteDeviceToKioskState,
  applyRemoteGrowthToLocalState,
  buildDeviceSyncPayload,
  buildGrowthSyncPayload,
  generatePinSalt,
  hashPinWithSalt,
} from './utils/cloudSyncEngine';
import {
  BlockerShieldToggleKey,
  DowntimeSchedule,
  FamilyDnsMode,
  HardwareLockPolicyKey,
  KioskOperationMode,
  KioskState,
  RestrictionKey,
  advanceAppUsage,
  clearPanicLockdown,
  createInitialKioskState,
  ensureUsageDateCurrent,
  getLocalDateIso,
  resetAppUsage,
  resetTamperDiagnostics,
  setAppTimeLimit,
  setFamilyDnsMode,
  setFocusBlockSession,
  setKioskOperationMode,
  simulateDeviceReboot,
  testInAppBrowserAccess,
  toggleAdminRestriction,
  toggleBlockerShield,
  toggleDeviceOwnerMode,
  toggleHardwarePolicy,
  triggerPanicLockdown,
  updateDowntimeSchedule,
} from './utils/kioskEngine';
import {
  SelfImprovementState,
  addGoal,
  addGoalMilestone,
  addHabit,
  addTask,
  createInitialSelfImprovementState,
  createNote,
  deleteGoal,
  deleteHabit,
  deleteNote,
  deleteTask,
  formatIsoDate,
  logCleanDay,
  logUrgeVictory,
  recordFocusSession,
  resetCleanStreak,
  toggleGoalMilestone,
  toggleHabitDate,
  toggleTask,
  updateNote,
  updateWhyIStarted,
} from './utils/selfImprovementEngine';
import { parseSelfImprovementPayload, parseStoredKioskPayload } from './utils/validation';

type ThemeMode = 'light' | 'dark';

const STORAGE_KEY = 'kioskos_simulator_state_v1';
const STORAGE_VERSION_KEY = 'kioskos_state_version_v1';
const SI_STORAGE_KEY = 'kioskos_self_improvement_v1';
const PIN_SALT_STORAGE_KEY = 'kioskos_pin_salt_v1';
const THEME_STORAGE_KEY = 'kioskos_theme_v1';
const DEFAULT_DEVICE_ID = 'primary-kiosk';
const DEFAULT_PROFILE_ID = 'main';
const DEVICE_PAGE_SIZE = 20;
const LOCAL_SAVE_DEBOUNCE_MS = 300;

function loadInitialTheme(): ThemeMode {
  if (typeof window === 'undefined') return 'light';
  try {
    const saved = window.localStorage.getItem(THEME_STORAGE_KEY);
    if (saved === 'dark' || saved === 'light') return saved;
    if (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) {
      return 'dark';
    }
  } catch {
    // Ignore storage access issues
  }
  return 'light';
}

function getOrCreatePinSalt(): string {
  if (typeof window === 'undefined') return generatePinSalt();
  try {
    const existing = window.localStorage.getItem(PIN_SALT_STORAGE_KEY);
    if (existing && existing.length >= 16) return existing;
    const created = generatePinSalt();
    window.localStorage.setItem(PIN_SALT_STORAGE_KEY, created);
    return created;
  } catch {
    return generatePinSalt();
  }
}

function isNetworkUnavailableError(err: unknown): boolean {
  const msg = err instanceof Error ? err.message.toLowerCase() : String(err).toLowerCase();
  return (
    msg.includes('unavailable') ||
    msg.includes('offline') ||
    msg.includes('failed to get document') ||
    msg.includes('network')
  );
}

function formatClockNow(): string {
  const now = new Date();
  return now.toTimeString().slice(0, 8);
}

function loadInitialState(): KioskState {
  if (typeof window === 'undefined') {
    return createInitialKioskState();
  }
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    const storedVersion = window.localStorage.getItem(STORAGE_VERSION_KEY);
    const resetCheck = evaluateSimulatorVersionReset({
      storedVersion,
      currentVersion: `${APK_META.version}+${APK_META.versionCode}`,
      hasStoredSimulatorState: Boolean(raw),
    });
    if (storedVersion !== resetCheck.nextVersionMarker) {
      window.localStorage.setItem(STORAGE_VERSION_KEY, resetCheck.nextVersionMarker);
    }
    if (resetCheck.shouldResetKioskState) {
      window.localStorage.removeItem(STORAGE_KEY);
      return createInitialKioskState();
    }
    if (!raw) return createInitialKioskState();
    const parsed: unknown = JSON.parse(raw);
    const validatedState = parseStoredKioskPayload(parsed, createInitialKioskState());
    return ensureUsageDateCurrent(validatedState, getLocalDateIso());
  } catch {
    return createInitialKioskState();
  }
}

function loadInitialSelfImprovement(): SelfImprovementState {
  if (typeof window === 'undefined') {
    return createInitialSelfImprovementState();
  }
  try {
    const raw = window.localStorage.getItem(SI_STORAGE_KEY);
    if (!raw) return createInitialSelfImprovementState();
    const parsed: unknown = JSON.parse(raw);
    return parseSelfImprovementPayload(parsed, createInitialSelfImprovementState());
  } catch {
    return createInitialSelfImprovementState();
  }
}

export default function App() {
  const { tr } = useI18n();
  const [activeSection, setActiveSection] = useState<DashboardSection>('status');
  const [themeMode, setThemeMode] = useState<ThemeMode>(loadInitialTheme);
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [authModalMode, setAuthModalMode] = useState<AuthModalMode>('signin');
  const [authBusy, setAuthBusy] = useState(false);
  const [authRefreshNonce, setAuthRefreshNonce] = useState(0);
  const isDark = themeMode === 'dark';
  const [state, setState] = useState<KioskState>(loadInitialState);
  const [selfImprovement, setSelfImprovement] = useState<SelfImprovementState>(
    loadInitialSelfImprovement
  );

  // Cross-Device Firebase Auth & Cloud Sync State
  const [user, setUser] = useState<User | null>(null);
  const [authError, setAuthError] = useState<string | null>(null);
  const [isOnline, setIsOnline] = useState(
    typeof navigator !== 'undefined' ? navigator.onLine : true
  );
  const [cloudConnected, setCloudConnected] = useState(false);
  const [syncBusy, setSyncBusy] = useState(false);
  const [lastSyncedAt, setLastSyncedAt] = useState<string | null>(null);
  const [pendingOfflineSync, setPendingOfflineSync] = useState(false);
  const [syncError, setSyncError] = useState<string | null>(null);
  const [syncedDevices, setSyncedDevices] = useState<CloudDeviceSnapshot[]>([]);
  const [devicesLoading, setDevicesLoading] = useState(false);
  const [hasMoreDevices, setHasMoreDevices] = useState(false);
  const [loadingMoreDevices, setLoadingMoreDevices] = useState(false);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string>(DEFAULT_DEVICE_ID);
  const [pinSalt, setPinSalt] = useState<string>(getOrCreatePinSalt);
  const [syncRetryNonce, setSyncRetryNonce] = useState(0);

  const applyingRemoteDeviceRef = useRef(false);
  const applyingRemoteGrowthRef = useRef(false);
  const hasEnsuredCloudProfileRef = useRef<string | null>(null);
  const ensuredCloudDocsRef = useRef<Set<string>>(new Set());
  const devicesCursorRef = useRef<QueryDocumentSnapshot<DocumentData> | null>(null);
  const syncInFlightRef = useRef(false);
  const syncRetryAttemptRef = useRef(0);
  const syncBackoffUntilRef = useRef(0);
  const authActionBusyRef = useRef(false);
  const authFailuresRef = useRef(0);
  const authCooldownUntilRef = useRef(0);
  const rebootTimerRef = useRef<number | null>(null);
  const stateRef = useRef(state);
  const selfImprovementRef = useRef(selfImprovement);
  const syncedDevicesRef = useRef(syncedDevices);
  stateRef.current = state;
  selfImprovementRef.current = selfImprovement;
  syncedDevicesRef.current = syncedDevices;

  const lastDeviceDigestRef = useRef<string | null>(null);
  const lastGrowthDigestRef = useRef<string | null>(null);

  const computeDeviceDigest = useCallback((payload: Omit<CloudDeviceSnapshot, 'createdAt' | 'updatedAt'>) => {
    const { lastModifiedBy: _lmb, ...rest } = payload;
    return JSON.stringify(rest);
  }, []);

  const computeGrowthDigest = useCallback((payload: Omit<CloudGrowthSnapshot, 'createdAt' | 'updatedAt'>) => {
    const { lastUpdatedSource: _lus, ...rest } = payload;
    return JSON.stringify(rest);
  }, []);

  useEffect(() => {
    document.documentElement.classList.toggle('dark', isDark);
    document.documentElement.style.colorScheme = isDark ? 'dark' : 'light';
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, themeMode);
    } catch {
      // Ignore storage quota errors
    }
  }, [isDark, themeMode]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      try {
        window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
      } catch {
        // Ignore storage quota errors
      }
    }, LOCAL_SAVE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [state]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      try {
        window.localStorage.setItem(SI_STORAGE_KEY, JSON.stringify(selfImprovement));
      } catch {
        // Ignore storage quota errors
      }
    }, LOCAL_SAVE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [selfImprovement]);

  useEffect(() => {
    const flushLocalStorage = () => {
      try {
        window.localStorage.setItem(STORAGE_KEY, JSON.stringify(stateRef.current));
        window.localStorage.setItem(SI_STORAGE_KEY, JSON.stringify(selfImprovementRef.current));
      } catch {
        // Ignore storage quota errors
      }
    };
    window.addEventListener('pagehide', flushLocalStorage);
    return () => {
      window.removeEventListener('pagehide', flushLocalStorage);
      flushLocalStorage();
    };
  }, []);

  // Network listeners + startup Firestore check (non-blocking for offline mode)
  useEffect(() => {
    let mounted = true;
    const handleOnline = () => {
      syncBackoffUntilRef.current = 0;
      syncRetryAttemptRef.current = 0;
      setIsOnline(true);
    };
    const handleOffline = () => setIsOnline(false);
    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    void testConnection()
      .then((ok) => {
        if (mounted) setCloudConnected(ok);
      })
      .catch(() => {
        if (mounted) setCloudConnected(false);
      });
    return () => {
      mounted = false;
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      if (rebootTimerRef.current !== null) {
        window.clearTimeout(rebootTimerRef.current);
      }
    };
  }, []);

  // Auth listener (Email + Google)
  useEffect(() => {
    const unsub = onAuthStateChanged(
      auth,
      (nextUser) => {
        setUser(nextUser);
        if (nextUser) {
          setActiveSection('status');
          setAuthModalOpen(false);
        } else {
          setSyncedDevices([]);
          setDevicesLoading(false);
          setHasMoreDevices(false);
          setSyncError(null);
          setSelectedDeviceId(DEFAULT_DEVICE_ID);
          devicesCursorRef.current = null;
          hasEnsuredCloudProfileRef.current = null;
          ensuredCloudDocsRef.current.clear();
          lastDeviceDigestRef.current = null;
          lastGrowthDigestRef.current = null;
          syncRetryAttemptRef.current = 0;
          syncBackoffUntilRef.current = 0;
        }
      },
      (err) => {
        setAuthError(err instanceof Error ? err.message : tr('Authentication listener failed.'));
      }
    );
    return () => unsub();
  }, [tr]);

  const pushLocalToCloud = useCallback(
    async (
      targetUser: User,
      kioskSnapshot: KioskState,
      growthSnapshot: SelfImprovementState,
      source: SyncSourceTag,
      overrideSalt?: string,
      forcePush = false
    ) => {
      if (!targetUser.emailVerified) {
        setSyncError(tr('Verify your account email to enable cloud sync. Local mode stays active.'));
        return;
      }
      if (!navigator.onLine) {
        setPendingOfflineSync(true);
        return;
      }
      if (syncInFlightRef.current) {
        return;
      }
      if (!forcePush && Date.now() < syncBackoffUntilRef.current) {
        return;
      }

      const activeSalt = overrideSalt ?? pinSalt;
      const pinHash = await hashPinWithSalt(kioskSnapshot.adminPin, activeSalt);
      const userPath = `users/${targetUser.uid}`;
      const devicePath = `users/${targetUser.uid}/devices/${selectedDeviceId}`;
      const growthPath = `users/${targetUser.uid}/growth/${DEFAULT_PROFILE_ID}`;

      const knownDevice = syncedDevicesRef.current.find((d) => d.deviceId === selectedDeviceId);
      const isAndroidTarget = knownDevice?.platform === 'android';
      const canPushSimulatorDevice = !isAndroidTarget && selectedDeviceId === DEFAULT_DEVICE_ID;
      const devicePayload = buildDeviceSyncPayload({
        state: kioskSnapshot,
        ownerId: targetUser.uid,
        deviceId: selectedDeviceId,
        deviceLabel: knownDevice?.deviceLabel ?? 'Pixel Kiosk Mobile',
        platform: knownDevice?.platform ?? 'web_simulator',
        isOnline: navigator.onLine,
        adminPinSalt: activeSalt,
        adminPinHash: pinHash,
        source,
      });

      const growthPayload = buildGrowthSyncPayload({
        growth: growthSnapshot,
        ownerId: targetUser.uid,
        profileId: DEFAULT_PROFILE_ID,
        source,
      });

      const nextDeviceDigest = computeDeviceDigest(devicePayload);
      const nextGrowthDigest = computeGrowthDigest(growthPayload);
      const deviceChanged = canPushSimulatorDevice && (forcePush || nextDeviceDigest !== lastDeviceDigestRef.current);
      const growthChanged = forcePush || nextGrowthDigest !== lastGrowthDigestRef.current;

      if (!deviceChanged && !growthChanged && hasEnsuredCloudProfileRef.current === targetUser.uid) {
        setPendingOfflineSync(false);
        return;
      }

      syncInFlightRef.current = true;
      setSyncBusy(true);
      setSyncError(null);
      try {
        const userRef = doc(db, 'users', targetUser.uid);
        if (hasEnsuredCloudProfileRef.current !== targetUser.uid) {
          const userSnap = await getDoc(userRef);
          if (!userSnap.exists()) {
            await setDoc(userRef, {
              uid: targetUser.uid,
              email: (targetUser.email ?? '').slice(0, 254),
              displayName: (targetUser.displayName ?? 'Kiosk Owner').slice(0, 100),
              lastActiveDeviceId: selectedDeviceId,
              createdAt: serverTimestamp(),
              updatedAt: serverTimestamp(),
            });
          } else {
            await updateDoc(userRef, {
              email: (targetUser.email ?? '').slice(0, 254),
              displayName: (targetUser.displayName ?? 'Kiosk Owner').slice(0, 100),
              lastActiveDeviceId: selectedDeviceId,
              updatedAt: serverTimestamp(),
            });
          }
          hasEnsuredCloudProfileRef.current = targetUser.uid;
          ensuredCloudDocsRef.current.add(userPath);
        }

        const deviceRef = doc(db, 'users', targetUser.uid, 'devices', selectedDeviceId);
        const growthRef = doc(db, 'users', targetUser.uid, 'growth', DEFAULT_PROFILE_ID);

        // Fetch existence metadata in parallel only for docs not yet known to exist in this session
        const [devExists, growthExists] = await Promise.all([
          !deviceChanged
            ? Promise.resolve(false)
            : ensuredCloudDocsRef.current.has(devicePath)
            ? Promise.resolve(true)
            : getDoc(deviceRef).then((snap) => snap.exists()),
          !growthChanged
            ? Promise.resolve(false)
            : ensuredCloudDocsRef.current.has(growthPath)
            ? Promise.resolve(true)
            : getDoc(growthRef).then((snap) => snap.exists()),
        ]);

        if (deviceChanged || growthChanged) {
          const batch = writeBatch(db);
          if (deviceChanged) {
            if (!devExists) {
              batch.set(deviceRef, {
                ...devicePayload,
                createdAt: serverTimestamp(),
                updatedAt: serverTimestamp(),
              });
            } else {
              const { ownerId: _o, deviceId: _d, ...updatable } = devicePayload;
              batch.update(deviceRef, {
                ...updatable,
                updatedAt: serverTimestamp(),
              });
            }
          }
          if (growthChanged) {
            if (!growthExists) {
              batch.set(growthRef, {
                ...growthPayload,
                createdAt: serverTimestamp(),
                updatedAt: serverTimestamp(),
              });
            } else {
              const { ownerId: _go, profileId: _gp, ...updatableGrowth } = growthPayload;
              batch.update(growthRef, {
                ...updatableGrowth,
                updatedAt: serverTimestamp(),
              });
            }
          }
          await batch.commit();
          if (deviceChanged) {
            ensuredCloudDocsRef.current.add(devicePath);
            lastDeviceDigestRef.current = nextDeviceDigest;
          }
          if (growthChanged) {
            ensuredCloudDocsRef.current.add(growthPath);
            lastGrowthDigestRef.current = nextGrowthDigest;
          }
        }

        syncRetryAttemptRef.current = 0;
        syncBackoffUntilRef.current = 0;
        setPendingOfflineSync(false);
        setCloudConnected(true);
        setLastSyncedAt(formatClockNow());
      } catch (err) {
        if (isNetworkUnavailableError(err)) {
          const attempt = Math.min(5, syncRetryAttemptRef.current);
          syncRetryAttemptRef.current = attempt + 1;
          syncBackoffUntilRef.current = Date.now() + Math.min(60_000, 2_000 * 2 ** attempt);
          setPendingOfflineSync(true);
          setSyncError(tr('Offline or Firestore unreachable — changes remain saved locally and will sync later.'));
        } else {
          setSyncError(
            err instanceof Error
              ? err.message
              : tr('Cloud sync failed. Local data remains saved safely.')
          );
        }
      } finally {
        syncInFlightRef.current = false;
        setSyncBusy(false);
      }
    },
    [pinSalt, selectedDeviceId, computeDeviceDigest, computeGrowthDigest, tr]
  );

  // Attach bounded single-doc Firestore listeners + cursor-paginated device list (20/page)
  useEffect(() => {
    if (!user) return;
    if (!user.emailVerified) {
      setSyncError(tr('Verify your account email to enable cloud sync. Local mode stays active.'));
      return;
    }
    let cancelled = false;
    lastDeviceDigestRef.current = null;
    lastGrowthDigestRef.current = null;
    devicesCursorRef.current = null;
    setDevicesLoading(true);
    setSyncError(null);

    const toDeviceSnapshot = (raw: CloudDeviceSnapshot): CloudDeviceSnapshot => ({
      ...raw,
      createdAt: raw.createdAt instanceof Timestamp ? raw.createdAt.toMillis() : raw.createdAt,
      updatedAt: raw.updatedAt instanceof Timestamp ? raw.updatedAt.toMillis() : raw.updatedAt,
    });

    const initAndSubscribe = async () => {
      try {
        const userRef = doc(db, 'users', user.uid);
        const userSnap = await getDoc(userRef);
        if (!userSnap.exists()) {
          await setDoc(userRef, {
            uid: user.uid,
            email: (user.email ?? '').slice(0, 254),
            displayName: (user.displayName ?? 'Kiosk Owner').slice(0, 100),
            lastActiveDeviceId: selectedDeviceId,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }
        hasEnsuredCloudProfileRef.current = user.uid;
        ensuredCloudDocsRef.current.add(`users/${user.uid}`);

        const devRef = doc(db, 'users', user.uid, 'devices', selectedDeviceId);
        const growthRef = doc(db, 'users', user.uid, 'growth', DEFAULT_PROFILE_ID);
        const devicesPageQuery = query(
          collection(db, 'users', user.uid, 'devices'),
          where('ownerId', '==', user.uid),
          limit(DEVICE_PAGE_SIZE)
        );

        const [devSnap, gSnap, devicesPageSnap] = await Promise.all([
          getDoc(devRef),
          getDoc(growthRef),
          getDocs(devicesPageQuery),
        ]);

        const batch = writeBatch(db);
        let batchHasWrites = false;
        let seededDevicePayload: Omit<CloudDeviceSnapshot, 'createdAt' | 'updatedAt'> | null = null;
        let seededGrowthPayload: Omit<CloudGrowthSnapshot, 'createdAt' | 'updatedAt'> | null = null;

        if (!devSnap.exists() && selectedDeviceId === DEFAULT_DEVICE_ID) {
          const currentState = stateRef.current;
          const pinHash = await hashPinWithSalt(currentState.adminPin, pinSalt);
          seededDevicePayload = buildDeviceSyncPayload({
            state: currentState,
            ownerId: user.uid,
            deviceId: selectedDeviceId,
            adminPinSalt: pinSalt,
            adminPinHash: pinHash,
            source: 'web_simulator',
          });
          batch.set(devRef, {
            ...seededDevicePayload,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          batchHasWrites = true;
        }

        if (!gSnap.exists()) {
          seededGrowthPayload = buildGrowthSyncPayload({
            growth: selfImprovementRef.current,
            ownerId: user.uid,
            profileId: DEFAULT_PROFILE_ID,
            source: 'web_simulator',
          });
          batch.set(growthRef, {
            ...seededGrowthPayload,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          batchHasWrites = true;
        }

        if (batchHasWrites) {
          await batch.commit();
        }
        if (devSnap.exists() || seededDevicePayload) {
          ensuredCloudDocsRef.current.add(`users/${user.uid}/devices/${selectedDeviceId}`);
        }
        ensuredCloudDocsRef.current.add(`users/${user.uid}/growth/${DEFAULT_PROFILE_ID}`);
        if (seededDevicePayload) {
          lastDeviceDigestRef.current = computeDeviceDigest(seededDevicePayload);
        }
        if (seededGrowthPayload) {
          lastGrowthDigestRef.current = computeGrowthDigest(seededGrowthPayload);
        }

        if (!cancelled) {
          const initialDocs = devicesPageSnap.docs.map((d) =>
            toDeviceSnapshot(d.data() as CloudDeviceSnapshot)
          );
          devicesCursorRef.current =
            devicesPageSnap.docs[devicesPageSnap.docs.length - 1] ?? null;
          setHasMoreDevices(devicesPageSnap.docs.length === DEVICE_PAGE_SIZE);
          setSyncedDevices(initialDocs);
          const androidDevice = initialDocs.find((d) => d.platform === 'android');
          if (
            androidDevice &&
            selectedDeviceId === DEFAULT_DEVICE_ID &&
            !initialDocs.some((d) => d.deviceId === DEFAULT_DEVICE_ID && d.platform === 'android')
          ) {
            setSelectedDeviceId(androidDevice.deviceId);
          }
          setCloudConnected(true);
          setSyncError(null);
          setLastSyncedAt(formatClockNow());
        }
      } catch (err) {
        if (!cancelled) {
          if (isNetworkUnavailableError(err)) {
            setPendingOfflineSync(true);
            setSyncError(
              tr('Offline or Firestore unreachable — local mode remains active and will sync when online.')
            );
          } else {
            setCloudConnected(false);
            setSyncError(
              err instanceof Error
                ? err.message
                : tr('Could not load cloud device sync. Local mode stays active.')
            );
          }
        }
      } finally {
        if (!cancelled) {
          setDevicesLoading(false);
        }
      }
    };

    void initAndSubscribe();

    // Listen ONLY to the active selected device document instead of subscribing to the whole collection
    const unsubSelectedDevice = onSnapshot(
      doc(db, 'users', user.uid, 'devices', selectedDeviceId),
      (snapshot) => {
        if (!snapshot.exists()) return;
        const matched = toDeviceSnapshot(snapshot.data() as CloudDeviceSnapshot);
        ensuredCloudDocsRef.current.add(`users/${user.uid}/devices/${selectedDeviceId}`);

        setSyncedDevices((prev) => {
          const exists = prev.some((d) => d.deviceId === matched.deviceId);
          return exists
            ? prev.map((d) => (d.deviceId === matched.deviceId ? matched : d))
            : [matched, ...prev];
        });

        if (matched.platform !== 'android' && matched.lastModifiedBy === 'pc_web') {
          applyingRemoteDeviceRef.current = true;
          const nextState = applyRemoteDeviceToKioskState(stateRef.current, matched);
          const expectedPayload = buildDeviceSyncPayload({
            state: nextState,
            ownerId: user.uid,
            deviceId: selectedDeviceId,
            deviceLabel: matched.deviceLabel ?? 'Pixel Kiosk Mobile',
            platform: matched.platform ?? 'web_simulator',
            isOnline: navigator.onLine,
            adminPinSalt: matched.adminPinSalt ?? pinSalt,
            adminPinHash: matched.adminPinHash ?? '',
            source: 'web_simulator',
          });
          lastDeviceDigestRef.current = computeDeviceDigest(expectedPayload);
          setState(nextState);
          window.setTimeout(() => {
            applyingRemoteDeviceRef.current = false;
          }, 0);
        }
        setLastSyncedAt(formatClockNow());
      },
      (error) => {
        if (isNetworkUnavailableError(error)) {
          setPendingOfflineSync(true);
        } else {
          setSyncError(
            error instanceof Error
              ? error.message
              : tr('Cloud listener paused. Local data remains saved safely.')
          );
        }
      }
    );

    const unsubGrowth = onSnapshot(
      doc(db, 'users', user.uid, 'growth', DEFAULT_PROFILE_ID),
      (snapshot) => {
        if (!snapshot.exists()) return;
        ensuredCloudDocsRef.current.add(`users/${user.uid}/growth/${DEFAULT_PROFILE_ID}`);
        const remote = snapshot.data() as CloudGrowthSnapshot;
        const shouldHydrate =
          lastGrowthDigestRef.current === null ||
          Boolean(remote.lastUpdatedSource && remote.lastUpdatedSource !== 'web_simulator');
        if (shouldHydrate) {
          applyingRemoteGrowthRef.current = true;
          const nextGrowth = applyRemoteGrowthToLocalState(selfImprovementRef.current, remote);
          const expectedGrowthPayload = buildGrowthSyncPayload({
            growth: nextGrowth,
            ownerId: user.uid,
            profileId: DEFAULT_PROFILE_ID,
            source: 'web_simulator',
          });
          lastGrowthDigestRef.current = computeGrowthDigest(expectedGrowthPayload);
          setSelfImprovement(nextGrowth);
          window.setTimeout(() => {
            applyingRemoteGrowthRef.current = false;
          }, 0);
        }
      },
      (error) => {
        if (isNetworkUnavailableError(error)) {
          setPendingOfflineSync(true);
        } else {
          setSyncError(
            error instanceof Error
              ? error.message
              : tr('Growth sync listener paused. Local data remains saved safely.')
          );
        }
      }
    );

    return () => {
      cancelled = true;
      unsubSelectedDevice();
      unsubGrowth();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user, selectedDeviceId, syncRetryNonce, authRefreshNonce]);

  const handleLoadMoreDevices = useCallback(async () => {
    if (!user || !user.emailVerified || loadingMoreDevices || !hasMoreDevices || !devicesCursorRef.current) {
      return;
    }
    setLoadingMoreDevices(true);
    try {
      const nextPageQuery = query(
        collection(db, 'users', user.uid, 'devices'),
        where('ownerId', '==', user.uid),
        startAfter(devicesCursorRef.current),
        limit(DEVICE_PAGE_SIZE)
      );
      const snap = await getDocs(nextPageQuery);
      const moreDocs = snap.docs.map((d) => {
        const raw = d.data() as CloudDeviceSnapshot;
        return {
          ...raw,
          createdAt: raw.createdAt instanceof Timestamp ? raw.createdAt.toMillis() : raw.createdAt,
          updatedAt: raw.updatedAt instanceof Timestamp ? raw.updatedAt.toMillis() : raw.updatedAt,
        };
      });
      devicesCursorRef.current = snap.docs[snap.docs.length - 1] ?? null;
      setHasMoreDevices(snap.docs.length === DEVICE_PAGE_SIZE);
      if (moreDocs.length > 0) {
        setSyncedDevices((prev) => {
          const seen = new Set(prev.map((d) => d.deviceId));
          return [...prev, ...moreDocs.filter((d) => !seen.has(d.deviceId))];
        });
      }
    } catch (err) {
      if (isNetworkUnavailableError(err)) {
        setPendingOfflineSync(true);
      } else {
        setSyncError(
          err instanceof Error ? err.message : tr('Failed to load additional synced devices.')
        );
      }
    } finally {
      setLoadingMoreDevices(false);
    }
  }, [user, loadingMoreDevices, hasMoreDevices, tr]);

  // Debounced auto-sync when local Kiosk or Growth state changes while signed in & verified
  useEffect(() => {
    if (!user || !user.emailVerified) return;
    if (applyingRemoteDeviceRef.current || applyingRemoteGrowthRef.current) return;
    if (!isOnline) {
      setPendingOfflineSync(true);
      return;
    }
    const timer = window.setTimeout(() => {
      void pushLocalToCloud(user, stateRef.current, selfImprovementRef.current, 'web_simulator');
    }, 650);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state, selfImprovement, user, isOnline]);

  // Flush queued offline changes only when transitioning online (not on failed retry loops)
  useEffect(() => {
    if (user && user.emailVerified && isOnline && pendingOfflineSync) {
      void pushLocalToCloud(user, stateRef.current, selfImprovementRef.current, 'web_simulator');
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isOnline, user]);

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
        let verifyData: { ok?: boolean; error?: string } = {};
        if (rawText) {
          try {
            verifyData = JSON.parse(rawText) as { ok?: boolean; error?: string };
          } catch {
            verifyData = {};
          }
        }
        if (!verifyResponse.ok || !verifyData.ok) {
          setAuthError(
            verifyData.error ??
              tr('Bot verification failed ({status}). Please try again.', {
                status: verifyResponse.status,
              })
          );
          return false;
        }
      }

      await action();
      authFailuresRef.current = 0;
      authCooldownUntilRef.current = 0;
      return true;
    } catch (err) {
      const nextFails = authFailuresRef.current + 1;
      authFailuresRef.current = nextFails;
      if (nextFails >= 3) {
        authCooldownUntilRef.current = Date.now() + Math.min(60_000, 5_000 * 2 ** (nextFails - 3));
      }
      setAuthError(err ? formatFirebaseAuthError(err) : fallbackError);
      return false;
    } finally {
      authActionBusyRef.current = false;
      setAuthBusy(false);
    }
  };

  const handleSignInGoogle = async (challenge: {
    captchaToken: string;
    website: string;
  }): Promise<boolean> =>
    runAuthChallengeAction(
      challenge,
      () => signInWithGoogleAccount(),
      tr('Google Sign-In cancelled or blocked.')
    );

  const handleSignInEmail = async (params: {
    email: string;
    password: string;
    captchaToken: string;
    website: string;
  }): Promise<boolean> =>
    runAuthChallengeAction(
      { captchaToken: params.captchaToken, website: params.website },
      () => signInWithEmailAccount(params.email, params.password),
      tr('Unable to sign in with email.')
    );

  const handleSignUpEmail = async (params: {
    email: string;
    password: string;
    displayName: string;
    captchaToken: string;
    website: string;
  }): Promise<boolean> =>
    runAuthChallengeAction(
      { captchaToken: params.captchaToken, website: params.website },
      () => signUpWithEmailAccount(params.email, params.password, params.displayName),
      tr('Unable to create account.')
    );

  const handlePasswordReset = async (email: string): Promise<boolean> => {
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
  };

  const handleResendVerification = async (): Promise<boolean> => {
    try {
      await resendVerificationEmail();
      return true;
    } catch (err) {
      setAuthError(formatFirebaseAuthError(err));
      return false;
    }
  };

  const handleRefreshVerification = async (): Promise<boolean> => {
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
  };

  const handleSignOut = async () => {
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
  };

  const handleRemoteUpdateSettings = async (
    updater: (current: KioskState) => KioskState,
    options?: { clearPinLockout?: boolean; newPlainPin?: string }
  ): Promise<{ ok: boolean; error?: string }> => {
    if (!user) return { ok: false, error: tr('Sign in first.') };
    if (!user.emailVerified) {
      return { ok: false, error: tr('Verify your account email before remote updates.') };
    }
    if (!isOnline) {
      return { ok: false, error: tr('PC is offline — connect to push remote updates to your phone.') };
    }

    const remoteSnap = syncedDevicesRef.current.find((d) => d.deviceId === selectedDeviceId);
    const baseState: KioskState = remoteSnap
      ? applyRemoteDeviceToKioskState(stateRef.current, remoteSnap)
      : stateRef.current;
    const updatedState = updater(baseState);

    let nextSalt = pinSalt;
    let nextHash = remoteSnap?.adminPinHash ?? (await hashPinWithSalt(updatedState.adminPin, pinSalt));
    if (options?.newPlainPin) {
      nextSalt = generatePinSalt();
      setPinSalt(nextSalt);
      try {
        window.localStorage.setItem(PIN_SALT_STORAGE_KEY, nextSalt);
      } catch {
        // Ignore storage error
      }
      nextHash = await hashPinWithSalt(options.newPlainPin, nextSalt);
    }

    const payload = buildDeviceSyncPayload({
      state: updatedState,
      ownerId: user.uid,
      deviceId: selectedDeviceId,
      deviceLabel: remoteSnap?.deviceLabel ?? 'Pixel Kiosk Mobile',
      platform: remoteSnap?.platform ?? 'web_simulator',
      isOnline: remoteSnap?.isOnline ?? true,
      adminPinSalt: nextSalt,
      adminPinHash: nextHash,
      source: 'pc_web',
    });

    const {
      ownerId: _o,
      deviceId: _d,
      deviceLabel: _dl,
      platform: _pl,
      isOnline: _io,
      isDeviceOwner: _ido,
      activeScreen: _as,
      lockTaskActive: _lt,
      panicCount: _pc,
      ...pcAllowedFields
    } = payload;

    try {
      applyingRemoteDeviceRef.current = true;
      if (remoteSnap?.platform !== 'android') {
        lastDeviceDigestRef.current = computeDeviceDigest(payload);
        setState(updatedState);
      }
      await updateDoc(doc(db, 'users', user.uid, 'devices', selectedDeviceId), {
        ...pcAllowedFields,
        updatedAt: serverTimestamp(),
      });
      setLastSyncedAt(formatClockNow());
      window.setTimeout(() => {
        applyingRemoteDeviceRef.current = false;
      }, 0);
      return { ok: true };
    } catch (err) {
      applyingRemoteDeviceRef.current = false;
      const msg = isNetworkUnavailableError(err)
        ? tr('Network unavailable — remote update could not reach your phone.')
        : err instanceof Error
        ? err.message
        : tr('Failed to push remote update.');
      return { ok: false, error: msg };
    }
  };

  const handleSetKioskMode = useCallback((mode: KioskOperationMode, singleAppPackage?: string | null) => {
    setState((prev) => setKioskOperationMode(prev, mode, singleAppPackage, formatClockNow()));
  }, []);

  const handleToggleAdminRestriction = useCallback((key: RestrictionKey) => {
    setState((prev) => toggleAdminRestriction(prev, key, undefined, formatClockNow()));
  }, []);

  const handleToggleHardwarePolicy = useCallback((key: HardwareLockPolicyKey) => {
    setState((prev) => toggleHardwarePolicy(prev, key, undefined, formatClockNow()));
  }, []);

  const handleToggleBlockerShield = useCallback(
    (key: BlockerShieldToggleKey): { ok: boolean; error?: string } => {
      const res = toggleBlockerShield(stateRef.current, key, undefined, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleSetFamilyDnsMode = useCallback((mode: FamilyDnsMode): { ok: boolean; error?: string } => {
    const res = setFamilyDnsMode(stateRef.current, mode, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleTestInAppBrowser = useCallback((packageName: string): { allowed: boolean; reason: string } => {
    const res = testInAppBrowserAccess(stateRef.current, packageName, formatClockNow());
    setState(res.nextState);
    return { allowed: res.allowed, reason: res.reason };
  }, []);

  const handleSetAppTimeLimit = useCallback(
    (packageName: string, minutes: number): { ok: boolean; error?: string } => {
      const res = setAppTimeLimit(stateRef.current, packageName, minutes, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleResetAppUsage = useCallback((packageName: string): { ok: boolean; error?: string } => {
    const res = resetAppUsage(stateRef.current, packageName, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleUpdateDowntimeSchedule = useCallback(
    (patch: Partial<DowntimeSchedule>): { ok: boolean; error?: string } => {
      const res = updateDowntimeSchedule(stateRef.current, patch, formatClockNow(), Date.now());
      setState(res.nextState);
      return { ok: res.ok, error: res.error };
    },
    []
  );

  const handleSetFocusBlockSession = useCallback((minutes: number): { ok: boolean; error?: string } => {
    const res = setFocusBlockSession(stateRef.current, minutes, formatClockNow(), Date.now());
    setState(res.nextState);
    return { ok: res.ok, error: res.error };
  }, []);

  const handleAdvanceAppUsage = useCallback((packageName: string, deltaSeconds: number) => {
    setState((prev) =>
      advanceAppUsage(prev, packageName, deltaSeconds, formatClockNow(), Date.now())
    );
  }, []);

  const handleTriggerPanic = useCallback(() => {
    setState((prev) => triggerPanicLockdown(prev, undefined, formatClockNow(), Date.now()));
  }, []);

  const handleClearPanicLockdown = useCallback(() => {
    setState((prev) => clearPanicLockdown(prev, formatClockNow()));
  }, []);

  const handleResetTamperDiagnostics = useCallback(() => {
    setState((prev) => resetTamperDiagnostics(prev, formatClockNow()));
  }, []);

  const handleSimulateRapidAdminToggles = useCallback(() => {
    const ts = formatClockNow();
    const baseMs = Date.now();
    setState((prev) => {
      let next = prev;
      for (let i = 0; i < 4; i += 1) {
        next = toggleHardwarePolicy(next, 'statusBarDisabled', undefined, ts, baseMs + i * 250);
      }
      return next;
    });
  }, []);

  const handleToggleDeviceOwner = useCallback(() => {
    setState((prev) => toggleDeviceOwnerMode(prev, !prev.isDeviceOwner, formatClockNow()));
  }, []);

  const handleSimulateReboot = useCallback(() => {
    if (rebootTimerRef.current !== null) {
      window.clearTimeout(rebootTimerRef.current);
    }
    setState((prev) => ({ ...prev, activeScreen: 'rebooting', blockedNotice: null }));
    rebootTimerRef.current = window.setTimeout(() => {
      rebootTimerRef.current = null;
      setState((prev) => simulateDeviceReboot(prev, formatClockNow()));
    }, 450);
  }, []);

  const handleToggleOrientation = useCallback(() => {
    setState((prev) => ({
      ...prev,
      orientation: prev.orientation === 'portrait' ? 'landscape' : 'portrait',
    }));
  }, []);

  const handleToggleFontScale = useCallback(() => {
    setState((prev) => ({
      ...prev,
      fontScale: prev.fontScale === '1.0x' ? '1.15x' : '1.0x',
    }));
  }, []);

  const handleResetAll = useCallback(() => {
    setState(createInitialKioskState());
  }, []);

  const handleRecordFocusSession = useCallback((minutes: number, label: string) => {
    setSelfImprovement((prev) => recordFocusSession(prev, minutes, label));
  }, []);

  const handleCreateNote = useCallback(
    (notebook: Parameters<typeof createNote>[1], title?: string, htmlContent?: string): string => {
      const { nextState, createdNoteId } = createNote(
        selfImprovementRef.current,
        notebook,
        title,
        htmlContent
      );
      setSelfImprovement(nextState);
      return createdNoteId;
    },
    []
  );

  if (!user) {
    return (
      <>
        <WelcomeScrollPage
          isDark={isDark}
          onToggleTheme={() => setThemeMode((prev) => (prev === 'dark' ? 'light' : 'dark'))}
          onOpenAuthModal={(mode) => {
            setAuthError(null);
            setAuthModalMode(mode);
            setAuthModalOpen(true);
          }}
        />
        <AuthModal
          open={authModalOpen}
          initialMode={authModalMode}
          authBusy={authBusy}
          authError={authError}
          onClose={() => setAuthModalOpen(false)}
          onClearError={() => setAuthError(null)}
          onGoogleSignIn={handleSignInGoogle}
          onEmailSignIn={handleSignInEmail}
          onEmailSignUp={handleSignUpEmail}
          onPasswordReset={handlePasswordReset}
        />
      </>
    );
  }

  return (
    <SignedInDashboard
      user={user}
      activeSection={activeSection}
      onSelectSection={setActiveSection}
      isDark={isDark}
      onToggleTheme={() => setThemeMode((prev) => (prev === 'dark' ? 'light' : 'dark'))}
      authBusy={authBusy}
      authError={authError}
      isOnline={isOnline}
      cloudConnected={cloudConnected}
      syncBusy={syncBusy}
      devicesLoading={devicesLoading}
      lastSyncedAt={lastSyncedAt}
      pendingOfflineSync={pendingOfflineSync}
      syncError={syncError}
      syncedDevices={syncedDevices}
      hasMoreDevices={hasMoreDevices}
      loadingMoreDevices={loadingMoreDevices}
      selectedDeviceId={selectedDeviceId}
      remoteDevice={syncedDevices.find((d) => d.deviceId === selectedDeviceId) ?? null}
      localKioskState={state}
      selfImprovement={selfImprovement}
      onSelectDeviceId={setSelectedDeviceId}
      onLoadMoreDevices={handleLoadMoreDevices}
      onRetrySync={() => setSyncRetryNonce((n) => n + 1)}
      onSignOut={handleSignOut}
      onResendVerification={handleResendVerification}
      onRefreshVerification={handleRefreshVerification}
      onSyncNow={async () => {
        if (user) {
          try {
            await pushLocalToCloud(user, state, selfImprovement, 'web_simulator', undefined, true);
          } catch (err) {
            setSyncError(err instanceof Error ? err.message : tr('Sync failed.'));
          }
        }
      }}
      onRemoteUpdateSettings={handleRemoteUpdateSettings}
      onToggleDeviceOwner={handleToggleDeviceOwner}
      onSimulateReboot={handleSimulateReboot}
      onToggleOrientation={handleToggleOrientation}
      onToggleFontScale={handleToggleFontScale}
      onToggleAdminRestriction={handleToggleAdminRestriction}
      onToggleHardwarePolicy={handleToggleHardwarePolicy}
      onToggleBlockerShield={handleToggleBlockerShield}
      onSetFamilyDnsMode={handleSetFamilyDnsMode}
      onTestInAppBrowser={handleTestInAppBrowser}
      onSetAppTimeLimit={handleSetAppTimeLimit}
      onResetAppUsage={handleResetAppUsage}
      onUpdateDowntimeSchedule={handleUpdateDowntimeSchedule}
      onSetFocusBlockSession={handleSetFocusBlockSession}
      onAdvanceAppUsage={handleAdvanceAppUsage}
      onTriggerPanic={handleTriggerPanic}
      onClearPanicLockdown={handleClearPanicLockdown}
      onResetTamperDiagnostics={handleResetTamperDiagnostics}
      onSimulateRapidAdminToggles={handleSimulateRapidAdminToggles}
      onSetKioskMode={(mode) => handleSetKioskMode(mode)}
      onResetAll={handleResetAll}
      onLogCleanDay={() => setSelfImprovement((prev) => logCleanDay(prev))}
      onResetCleanStreak={() => setSelfImprovement((prev) => resetCleanStreak(prev))}
      onLogUrgeVictory={() => setSelfImprovement((prev) => logUrgeVictory(prev))}
      onUpdateWhyIStarted={(text) => setSelfImprovement((prev) => updateWhyIStarted(prev, text))}
      onRecordFocusSession={handleRecordFocusSession}
      onAddHabit={(title, cat) => setSelfImprovement((prev) => addHabit(prev, title, cat))}
      onToggleHabitDate={(id, d) => setSelfImprovement((prev) => toggleHabitDate(prev, id, d))}
      onDeleteHabit={(id) => setSelfImprovement((prev) => deleteHabit(prev, id))}
      onAddTask={(title, priority, cat, time) =>
        setSelfImprovement((prev) => addTask(prev, title, priority, cat, time))
      }
      onToggleTask={(id) => setSelfImprovement((prev) => toggleTask(prev, id))}
      onDeleteTask={(id) => setSelfImprovement((prev) => deleteTask(prev, id))}
      onAddGoal={(title, cat, targetDate, why, milestones) =>
        setSelfImprovement((prev) => addGoal(prev, title, cat, targetDate, why, milestones))
      }
      onToggleGoalMilestone={(gId, mId) =>
        setSelfImprovement((prev) => toggleGoalMilestone(prev, gId, mId))
      }
      onAddGoalMilestone={(gId, title) =>
        setSelfImprovement((prev) => addGoalMilestone(prev, gId, title))
      }
      onDeleteGoal={(gId) => setSelfImprovement((prev) => deleteGoal(prev, gId))}
      onCreateNote={handleCreateNote}
      onUpdateNote={(noteId, patch) => setSelfImprovement((prev) => updateNote(prev, noteId, patch))}
      onDeleteNote={(noteId) => setSelfImprovement((prev) => deleteNote(prev, noteId))}
      onToggleHabitToday={(habitId) =>
        setSelfImprovement((prev) => toggleHabitDate(prev, habitId, formatIsoDate()))
      }
    />
  );
}
