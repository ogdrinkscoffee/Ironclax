import {
  Dispatch,
  MutableRefObject,
  SetStateAction,
  useCallback,
  useEffect,
  useRef,
  useState,
} from 'react';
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
import { User, db, testConnection } from '../../../firebase';
import {
  formatClockNow,
  getOrCreatePinSalt,
  isNetworkUnavailableError,
  persistPinSalt,
} from '../../../shared/lib/storage';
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
} from '../../../utils/cloudSyncEngine';
import { KioskState } from '../../../utils/kioskEngine';
import { SelfImprovementState } from '../../../utils/selfImprovementEngine';

const DEFAULT_DEVICE_ID = 'primary-kiosk';
const DEFAULT_PROFILE_ID = 'main';
const DEVICE_PAGE_SIZE = 20;

interface UseCloudSyncOptions {
  user: User | null;
  authRefreshNonce: number;
  state: KioskState;
  selfImprovement: SelfImprovementState;
  stateRef: MutableRefObject<KioskState>;
  selfImprovementRef: MutableRefObject<SelfImprovementState>;
  setState: Dispatch<SetStateAction<KioskState>>;
  setSelfImprovement: Dispatch<SetStateAction<SelfImprovementState>>;
  tr: (msg: string, vars?: Record<string, string | number>) => string;
}

export function useCloudSync({
  user,
  authRefreshNonce,
  state,
  selfImprovement,
  stateRef,
  selfImprovementRef,
  setState,
  setSelfImprovement,
  tr,
}: UseCloudSyncOptions) {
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
  const syncedDevicesRef = useRef(syncedDevices);
  syncedDevicesRef.current = syncedDevices;

  const lastDeviceDigestRef = useRef<string | null>(null);
  const lastGrowthDigestRef = useRef<string | null>(null);

  const computeDeviceDigest = useCallback(
    (payload: Omit<CloudDeviceSnapshot, 'createdAt' | 'updatedAt'>) => {
      const { lastModifiedBy: _lmb, ...rest } = payload;
      return JSON.stringify(rest);
    },
    []
  );

  const computeGrowthDigest = useCallback(
    (payload: Omit<CloudGrowthSnapshot, 'createdAt' | 'updatedAt'>) => {
      const { lastUpdatedSource: _lus, ...rest } = payload;
      return JSON.stringify(rest);
    },
    []
  );

  const resetCloudSyncState = useCallback(() => {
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
  }, []);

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
    };
  }, []);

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
      const deviceChanged =
        canPushSimulatorDevice && (forcePush || nextDeviceDigest !== lastDeviceDigestRef.current);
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
          setSyncError(
            tr('Offline or Firestore unreachable — changes remain saved locally and will sync later.')
          );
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

    const unsubDevicesList = onSnapshot(
      query(
        collection(db, 'users', user.uid, 'devices'),
        where('ownerId', '==', user.uid),
        limit(DEVICE_PAGE_SIZE)
      ),
      (snapshot) => {
        const liveDocs = snapshot.docs.map((d) =>
          toDeviceSnapshot(d.data() as CloudDeviceSnapshot)
        );
        if (liveDocs.length === 0) return;
        setSyncedDevices((prev) => {
          const byId = new Map(prev.map((d) => [d.deviceId, d]));
          for (const docItem of liveDocs) {
            byId.set(docItem.deviceId, docItem);
          }
          return Array.from(byId.values());
        });
        const androidDoc = liveDocs.find((d) => d.platform === 'android');
        if (
          androidDoc &&
          selectedDeviceId === DEFAULT_DEVICE_ID &&
          !liveDocs.some((d) => d.deviceId === DEFAULT_DEVICE_ID && d.platform === 'android')
        ) {
          setSelectedDeviceId(androidDoc.deviceId);
        }
      },
      () => {
        // Ignore transient collection listener errors; selected-device listener handles surfacing sync errors.
      }
    );

    return () => {
      cancelled = true;
      unsubSelectedDevice();
      unsubGrowth();
      unsubDevicesList();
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

  useEffect(() => {
    if (user && user.emailVerified && isOnline && pendingOfflineSync) {
      void pushLocalToCloud(user, stateRef.current, selfImprovementRef.current, 'web_simulator');
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isOnline, user]);

  const handleRemoteUpdateSettings = useCallback(
    async (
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
        persistPinSalt(nextSalt);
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
    },
    [user, isOnline, selectedDeviceId, pinSalt, stateRef, computeDeviceDigest, setState, tr]
  );

  const handleSyncNow = useCallback(async () => {
    if (!user) return;
    try {
      await pushLocalToCloud(user, stateRef.current, selfImprovementRef.current, 'web_simulator', undefined, true);
    } catch (err) {
      setSyncError(err instanceof Error ? err.message : tr('Sync failed.'));
    }
  }, [user, pushLocalToCloud, stateRef, selfImprovementRef, tr]);

  const handleRetrySync = useCallback(() => {
    setSyncRetryNonce((n) => n + 1);
  }, []);

  return {
    isOnline,
    cloudConnected,
    syncBusy,
    lastSyncedAt,
    pendingOfflineSync,
    syncError,
    syncedDevices,
    devicesLoading,
    hasMoreDevices,
    loadingMoreDevices,
    selectedDeviceId,
    setSelectedDeviceId,
    handleLoadMoreDevices,
    handleRemoteUpdateSettings,
    handleSyncNow,
    handleRetrySync,
    resetCloudSyncState,
  };
}
