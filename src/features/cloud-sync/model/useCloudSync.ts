import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { User } from 'firebase/auth';
import {
  collection,
  deleteDoc,
  doc,
  getDoc,
  limit,
  onSnapshot,
  query,
  setDoc,
  where,
} from 'firebase/firestore';
import {
  OperationType,
  db,
  handleFirestoreError,
  isFirebaseConfigured,
} from '../../../firebase';
import {
  SI_SYNCED_AT_STORAGE_KEY,
  getOrCreatePinSalt,
  isNetworkUnavailableError,
  readLocalTimestamp,
  writeLocalTimestamp,
} from '../../../shared/lib/storage';
import {
  CloudDeviceDocument,
  WEB_CONSOLE_DEVICE_ID,
  applyCloudDeviceToKioskState,
  applyCloudSelfImprovementToLocal,
  buildCloudDeviceDocument,
  buildCloudSelfImprovementDocument,
  buildRemoteDevicePolicyPatch,
  buildSelfImprovementSyncSignature,
  parseCloudDeviceDocument,
  shouldApplyRemoteSelfImprovement,
} from '../../../utils/cloudSyncEngine';
import { KioskState } from '../../../utils/kioskEngine';
import { hashPinWithSalt } from '../../../utils/pinHash';
import { logRecoverableError } from '../../../utils/safeLog';
import { SelfImprovementState } from '../../../utils/selfImprovementEngine';

export type CloudSyncStatus =
  | 'offline_local'
  | 'syncing'
  | 'synced'
  | 'offline_paused'
  | 'error';

interface UseCloudSyncParams {
  authReady: boolean;
  user: User | null;
  userBootstrapReady: boolean;
  localKioskState: KioskState;
  selfImprovement: SelfImprovementState;
  localSelfUpdatedAtMsRef: React.RefObject<number>;
  onApplyRemoteSelfImprovement: (next: SelfImprovementState, remoteUpdatedAtMs?: number) => void;
}

export function useCloudSync({
  authReady,
  user,
  userBootstrapReady,
  localKioskState,
  selfImprovement,
  localSelfUpdatedAtMsRef,
  onApplyRemoteSelfImprovement,
}: UseCloudSyncParams) {
  const [devices, setDevices] = useState<CloudDeviceDocument[]>([]);
  const [devicesLoading, setDevicesLoading] = useState(false);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string | null>(null);
  const [syncStatus, setSyncStatus] = useState<CloudSyncStatus>('offline_local');
  const [lastSyncedAtMs, setLastSyncedAtMs] = useState<number | null>(null);
  const [syncError, setSyncError] = useState<string | null>(null);
  const [selfHydrated, setSelfHydrated] = useState(false);

  const localKioskRef = useRef(localKioskState);
  localKioskRef.current = localKioskState;
  const selfImprovementRef = useRef(selfImprovement);
  selfImprovementRef.current = selfImprovement;
  const skipSelfPushRef = useRef(false);
  const lastSelfSignatureRef = useRef('');
  const lastPushedSelfUpdatedAtRef = useRef(0);
  const lastSyncedCloudUpdatedAtRef = useRef<number>(readLocalTimestamp(SI_SYNCED_AT_STORAGE_KEY));
  const lastDeviceHashRef = useRef('');
  const onApplyRemoteRef = useRef(onApplyRemoteSelfImprovement);
  onApplyRemoteRef.current = onApplyRemoteSelfImprovement;

  const uid = user?.uid ?? null;
  const canSync = Boolean(isFirebaseConfigured && db && authReady && uid && userBootstrapReady);

  useEffect(() => {
    if (!canSync || !db || !uid) {
      setDevices([]);
      setDevicesLoading(false);
      setSelectedDeviceId(null);
      setSyncStatus('offline_local');
      setSyncError(null);
      setSelfHydrated(false);
      return;
    }

    setDevicesLoading(true);
    setSyncStatus('syncing');
    setSyncError(null);
    setSelfHydrated(false);

    // Offline safety valve so initial edits offline don't wait indefinitely to queue.
    const hydrationFallbackTimer = window.setTimeout(() => {
      setSelfHydrated(true);
    }, 2500);

    const devicesPath = `users/${uid}/devices`;
    const devicesQuery = query(
      collection(db, 'users', uid, 'devices'),
      where('ownerId', '==', uid),
      limit(10)
    );

    const unsubscribeDevices = onSnapshot(
      devicesQuery,
      (snapshot) => {
        const parsed = snapshot.docs
          .map((d) => parseCloudDeviceDocument(d.data() as Record<string, unknown>, d.id))
          .filter((d): d is CloudDeviceDocument => d !== null)
          .sort((a, b) => {
            if (a.platform === 'android' && b.platform !== 'android') return -1;
            if (a.platform !== 'android' && b.platform === 'android') return 1;
            return b.updatedAtMs - a.updatedAtMs;
          });
        setDevices(parsed);
        setDevicesLoading(false);
        setSelectedDeviceId((prev) => {
          if (prev && parsed.some((d) => d.deviceId === prev)) return prev;
          return parsed[0]?.deviceId ?? null;
        });
        setSyncStatus('synced');
        setLastSyncedAtMs(Date.now());
      },
      (err) => {
        setDevicesLoading(false);
        if (isNetworkUnavailableError(err)) {
          setSyncStatus('offline_paused');
          setSyncError('Offline — changes stay saved locally until back online.');
          return;
        }
        logRecoverableError(`cloudSync:devices:${devicesPath}`, err);
        setSyncStatus('error');
        setSyncError(err instanceof Error ? err.message : 'Device sync error.');
      }
    );

    const selfPath = `users/${uid}/selfImprovement/state`;
    const selfDocRef = doc(db, 'users', uid, 'selfImprovement', 'state');
    const unsubscribeSelf = onSnapshot(
      selfDocRef,
      { includeMetadataChanges: true },
      (snapshot) => {
        const isServerOrConfirmed = !snapshot.metadata.fromCache;
        if (!snapshot.exists()) {
          if (isServerOrConfirmed) {
            window.clearTimeout(hydrationFallbackTimer);
            setSelfHydrated(true);
          }
          return;
        }

        const data = snapshot.data() as Record<string, unknown>;
        const remoteUpdatedAtMs =
          typeof data.updatedAtMs === 'number' && Number.isFinite(data.updatedAtMs)
            ? Math.max(0, Math.floor(data.updatedAtMs))
            : 0;
        const nextLocal = applyCloudSelfImprovementToLocal(data, selfImprovementRef.current);
        const remoteSig = buildSelfImprovementSyncSignature(uid, nextLocal);
        const localSig = buildSelfImprovementSyncSignature(uid, selfImprovementRef.current);

        // Do not let an unconfirmed offline cache snapshot clobber state unless server also confirms.
        if (
          shouldApplyRemoteSelfImprovement({
            remoteUpdatedAtMs,
            localUpdatedAtMs: localSelfUpdatedAtMsRef.current ?? 0,
            lastSyncedCloudUpdatedAtMs: lastSyncedCloudUpdatedAtRef.current,
            lastPushedUpdatedAtMs: lastPushedSelfUpdatedAtRef.current,
            remoteSignature: remoteSig,
            localSignature: localSig,
          })
        ) {
          lastSelfSignatureRef.current = remoteSig;
          lastSyncedCloudUpdatedAtRef.current = Math.max(
            lastSyncedCloudUpdatedAtRef.current,
            remoteUpdatedAtMs
          );
          skipSelfPushRef.current = true;
          onApplyRemoteRef.current(nextLocal, remoteUpdatedAtMs);
          setSyncStatus('synced');
          setLastSyncedAtMs(Date.now());
        } else if (remoteSig === localSig) {
          lastSelfSignatureRef.current = localSig;
          if (remoteUpdatedAtMs > lastSyncedCloudUpdatedAtRef.current) {
            lastSyncedCloudUpdatedAtRef.current = remoteUpdatedAtMs;
            writeLocalTimestamp(SI_SYNCED_AT_STORAGE_KEY, remoteUpdatedAtMs);
          }
        }

        if (isServerOrConfirmed) {
          window.clearTimeout(hydrationFallbackTimer);
          setSelfHydrated(true);
        }
      },
      (err) => {
        window.clearTimeout(hydrationFallbackTimer);
        setSelfHydrated(true);
        if (isNetworkUnavailableError(err)) {
          setSyncStatus('offline_paused');
          return;
        }
        logRecoverableError(`cloudSync:self:${selfPath}`, err);
        setSyncStatus('error');
        setSyncError(err instanceof Error ? err.message : 'Self-improvement sync error.');
      }
    );

    return () => {
      window.clearTimeout(hydrationFallbackTimer);
      unsubscribeDevices();
      unsubscribeSelf();
    };
  }, [canSync, uid, localSelfUpdatedAtMsRef]);

  const pushWebConsoleSnapshot = useCallback(
    async (explicitState?: KioskState): Promise<boolean> => {
      if (!canSync || !db || !uid) return false;
      const stateToSave = explicitState ?? localKioskRef.current;
      const devicePath = `users/${uid}/devices/${WEB_CONSOLE_DEVICE_ID}`;
      try {
        const salt = getOrCreatePinSalt();
        const pinHash = await hashPinWithSalt(stateToSave.adminPin || '1234', salt);
        const docData = buildCloudDeviceDocument({
          ownerId: uid,
          state: stateToSave,
          deviceId: WEB_CONSOLE_DEVICE_ID,
          deviceLabel: 'Web Browser Console',
          adminPinSalt: salt,
          adminPinHash: pinHash,
          source: 'web_simulator',
        });
        const hashCheck = JSON.stringify({ ...docData, updatedAtMs: 0 });
        if (hashCheck === lastDeviceHashRef.current && !explicitState) {
          return true;
        }
        await setDoc(doc(db, 'users', uid, 'devices', WEB_CONSOLE_DEVICE_ID), docData);
        lastDeviceHashRef.current = hashCheck;
        setSyncStatus('synced');
        setLastSyncedAtMs(Date.now());
        setSyncError(null);
        return true;
      } catch (err) {
        if (isNetworkUnavailableError(err)) {
          logRecoverableError('cloudSync:pushDeviceOffline', err);
          setSyncStatus('offline_paused');
          return false;
        }
        logRecoverableError(`cloudSync:pushDevice:${devicePath}`, err);
        setSyncStatus('error');
        setSyncError(err instanceof Error ? err.message : 'Failed to save device state.');
        return false;
      }
    },
    [canSync, uid]
  );

  const pushSelfImprovementSnapshot = useCallback(
    async (explicitSelf?: SelfImprovementState): Promise<boolean> => {
      if (!canSync || !db || !uid) return false;
      const stateToSave = explicitSelf ?? selfImprovementRef.current;
      const selfPath = `users/${uid}/selfImprovement/state`;
      try {
        const pushTs = Math.max(Date.now(), localSelfUpdatedAtMsRef.current ?? 0);
        const payload = buildCloudSelfImprovementDocument({
          ownerId: uid,
          state: stateToSave,
          source: 'web_simulator',
          nowMs: pushTs,
        });
        const sig = buildSelfImprovementSyncSignature(uid, stateToSave);
        if (sig === lastSelfSignatureRef.current && !explicitSelf) {
          return true;
        }
        lastPushedSelfUpdatedAtRef.current = pushTs;
        await setDoc(doc(db, 'users', uid, 'selfImprovement', 'state'), payload);
        lastSelfSignatureRef.current = sig;
        lastSyncedCloudUpdatedAtRef.current = pushTs;
        writeLocalTimestamp(SI_SYNCED_AT_STORAGE_KEY, pushTs);
        setSyncStatus('synced');
        setLastSyncedAtMs(Date.now());
        setSyncError(null);
        return true;
      } catch (err) {
        if (isNetworkUnavailableError(err)) {
          logRecoverableError('cloudSync:pushSelfOffline', err);
          setSyncStatus('offline_paused');
          return false;
        }
        logRecoverableError(`cloudSync:pushSelf:${selfPath}`, err);
        setSyncStatus('error');
        setSyncError(err instanceof Error ? err.message : 'Failed to save self-improvement state.');
        return false;
      }
    },
    [canSync, uid, localSelfUpdatedAtMsRef]
  );

  // Debounced auto-push for kiosk state when signed in
  useEffect(() => {
    if (!canSync) return;
    const timer = window.setTimeout(() => {
      void pushWebConsoleSnapshot(localKioskState);
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [canSync, localKioskState, pushWebConsoleSnapshot]);

  // Debounced auto-push for self-improvement state only after initial cloud hydration finishes
  useEffect(() => {
    if (!canSync || !selfHydrated) return;
    if (skipSelfPushRef.current) {
      skipSelfPushRef.current = false;
      return;
    }
    const timer = window.setTimeout(() => {
      void pushSelfImprovementSnapshot(selfImprovement);
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [canSync, selfHydrated, selfImprovement, pushSelfImprovementSnapshot]);

  // Best-effort flush when tab is backgrounded or navigating away if dirty local edits exist
  useEffect(() => {
    if (!canSync || !selfHydrated) return;
    const flushIfDirty = () => {
      const localTs = localSelfUpdatedAtMsRef.current ?? 0;
      if (localTs > lastSyncedCloudUpdatedAtRef.current) {
        void pushSelfImprovementSnapshot(selfImprovementRef.current);
      }
    };
    const onVisibilityChange = () => {
      if (document.visibilityState === 'hidden') flushIfDirty();
    };
    window.addEventListener('pagehide', flushIfDirty);
    document.addEventListener('visibilitychange', onVisibilityChange);
    return () => {
      window.removeEventListener('pagehide', flushIfDirty);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [canSync, selfHydrated, localSelfUpdatedAtMsRef, pushSelfImprovementSnapshot]);

  const syncNow = useCallback(async (): Promise<void> => {
    if (!canSync) return;
    setSyncStatus('syncing');
    await Promise.all([pushWebConsoleSnapshot(), pushSelfImprovementSnapshot()]);
  }, [canSync, pushWebConsoleSnapshot, pushSelfImprovementSnapshot]);

  const deleteCloudDevice = useCallback(
    async (deviceId: string): Promise<void> => {
      if (!canSync || !db || !uid) return;
      const targetPath = `users/${uid}/devices/${deviceId}`;
      try {
        await deleteDoc(doc(db, 'users', uid, 'devices', deviceId));
      } catch (err) {
        if (isNetworkUnavailableError(err)) {
          setSyncStatus('offline_paused');
          return;
        }
        handleFirestoreError(err, OperationType.DELETE, targetPath);
      }
    },
    [canSync, uid]
  );

  const wipeAllCloudData = useCallback(async (): Promise<void> => {
    if (!db || !uid) return;
    const rootPath = `users/${uid}`;
    try {
      for (const device of devices) {
        await deleteDoc(doc(db, 'users', uid, 'devices', device.deviceId));
      }
      const selfSnap = await getDoc(doc(db, 'users', uid, 'selfImprovement', 'state'));
      if (selfSnap.exists()) {
        await deleteDoc(doc(db, 'users', uid, 'selfImprovement', 'state'));
      }
      const profSnap = await getDoc(doc(db, 'users', uid, 'private', 'profile'));
      if (profSnap.exists()) {
        await deleteDoc(doc(db, 'users', uid, 'private', 'profile'));
      }
      const rootSnap = await getDoc(doc(db, 'users', uid));
      if (rootSnap.exists()) {
        await deleteDoc(doc(db, 'users', uid));
      }
      setDevices([]);
      setSelectedDeviceId(null);
    } catch (err) {
      if (isNetworkUnavailableError(err)) {
        setSyncStatus('offline_paused');
        return;
      }
      handleFirestoreError(err, OperationType.DELETE, rootPath);
    }
  }, [uid, devices]);

  // Auto-recovery when network returns online
  useEffect(() => {
    const handleOnline = () => {
      if (!canSync) return;
      setSyncStatus('syncing');
      setSyncError(null);
      void Promise.all([pushWebConsoleSnapshot(), pushSelfImprovementSnapshot()])
        .then(() => {
          setSyncStatus('synced');
          setLastSyncedAtMs(Date.now());
        })
        .catch((err) => {
          logRecoverableError('cloudSync:autoReconnectSync', err);
        });
    };

    const handleOffline = () => {
      setSyncStatus('offline_paused');
      setSyncError('Offline — changes stay saved locally until back online.');
    };

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);
    return () => {
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
    };
  }, [canSync, pushWebConsoleSnapshot, pushSelfImprovementSnapshot]);

  const updateRemoteDevicePolicy = useCallback(
    async (
      deviceId: string,
      updater: (current: KioskState) => KioskState
    ): Promise<{ ok: boolean; error?: string }> => {
      if (!canSync || !db || !uid) {
        return { ok: false, error: 'Cloud sync is not available or not signed in.' };
      }
      const targetDevice = devices.find((d) => d.deviceId === deviceId);
      if (!targetDevice) {
        return { ok: false, error: `Device ${deviceId} not found in cloud devices.` };
      }
      const devicePath = `users/${uid}/devices/${deviceId}`;
      try {
        const currentKioskState = applyCloudDeviceToKioskState(targetDevice, localKioskRef.current);
        const nextKioskState = updater(currentKioskState);
        const pushTs = Date.now();
        const patch = buildRemoteDevicePolicyPatch({
          state: nextKioskState,
          existingDevice: targetDevice,
          source: 'pc_web',
          nowMs: pushTs,
        });

        await setDoc(doc(db, 'users', uid, 'devices', deviceId), patch);

        setDevices((prev) =>
          prev.map((d) => (d.deviceId === deviceId ? patch : d))
        );
        setSyncStatus('synced');
        setLastSyncedAtMs(pushTs);
        setSyncError(null);
        return { ok: true };
      } catch (err) {
        if (isNetworkUnavailableError(err)) {
          logRecoverableError('cloudSync:updateRemoteDeviceOffline', err);
          setSyncStatus('offline_paused');
          return { ok: false, error: 'Offline — changes could not be delivered to device.' };
        }
        logRecoverableError(`cloudSync:updateRemoteDevice:${devicePath}`, err);
        setSyncStatus('error');
        const msg = err instanceof Error ? err.message : 'Failed to update remote device policy.';
        setSyncError(msg);
        return { ok: false, error: msg };
      }
    },
    [canSync, uid, devices]
  );

  const selectedDevice = useMemo(
    () => devices.find((d) => d.deviceId === selectedDeviceId) ?? devices[0] ?? null,
    [devices, selectedDeviceId]
  );

  return {
    canSync,
    devices,
    devicesLoading,
    selectedDevice,
    selectedDeviceId,
    setSelectedDeviceId,
    syncStatus,
    lastSyncedAtMs,
    syncError,
    syncNow,
    updateRemoteDevicePolicy,
    deleteCloudDevice,
    wipeAllCloudData,
  };
}
