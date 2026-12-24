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
import { getOrCreatePinSalt, isNetworkUnavailableError } from '../../../shared/lib/storage';
import {
  CloudDeviceDocument,
  WEB_CONSOLE_DEVICE_ID,
  applyCloudSelfImprovementToLocal,
  buildCloudDeviceDocument,
  buildCloudSelfImprovementDocument,
  parseCloudDeviceDocument,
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
  onApplyRemoteSelfImprovement: (next: SelfImprovementState) => void;
}

export function useCloudSync({
  authReady,
  user,
  userBootstrapReady,
  localKioskState,
  selfImprovement,
  onApplyRemoteSelfImprovement,
}: UseCloudSyncParams) {
  const [devices, setDevices] = useState<CloudDeviceDocument[]>([]);
  const [devicesLoading, setDevicesLoading] = useState(false);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string | null>(null);
  const [syncStatus, setSyncStatus] = useState<CloudSyncStatus>('offline_local');
  const [lastSyncedAtMs, setLastSyncedAtMs] = useState<number | null>(null);
  const [syncError, setSyncError] = useState<string | null>(null);

  const localKioskRef = useRef(localKioskState);
  localKioskRef.current = localKioskState;
  const selfImprovementRef = useRef(selfImprovement);
  selfImprovementRef.current = selfImprovement;
  const skipSelfPushRef = useRef(false);
  const lastSelfHashRef = useRef('');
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
      return;
    }

    setDevicesLoading(true);
    setSyncStatus('syncing');
    setSyncError(null);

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
      (snapshot) => {
        if (!snapshot.exists()) return;
        const data = snapshot.data() as Record<string, unknown>;
        if (data.lastModifiedBy === 'web_simulator') return;
        const nextLocal = applyCloudSelfImprovementToLocal(data, selfImprovementRef.current);
        lastSelfHashRef.current = JSON.stringify(nextLocal);
        skipSelfPushRef.current = true;
        onApplyRemoteRef.current(nextLocal);
        setSyncStatus('synced');
        setLastSyncedAtMs(Date.now());
      },
      (err) => {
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
      unsubscribeDevices();
      unsubscribeSelf();
    };
  }, [canSync, uid]);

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
        const payload = buildCloudSelfImprovementDocument({
          ownerId: uid,
          state: stateToSave,
          source: 'web_simulator',
        });
        const hashCheck = JSON.stringify({ ...payload, updatedAtMs: 0 });
        if (hashCheck === lastSelfHashRef.current && !explicitSelf) {
          return true;
        }
        await setDoc(doc(db, 'users', uid, 'selfImprovement', 'state'), payload);
        lastSelfHashRef.current = hashCheck;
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
    [canSync, uid]
  );

  // Debounced auto-push for kiosk state when signed in
  useEffect(() => {
    if (!canSync) return;
    const timer = window.setTimeout(() => {
      void pushWebConsoleSnapshot(localKioskState);
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [canSync, localKioskState, pushWebConsoleSnapshot]);

  // Debounced auto-push for self-improvement state when signed in
  useEffect(() => {
    if (!canSync) return;
    if (skipSelfPushRef.current) {
      skipSelfPushRef.current = false;
      return;
    }
    const timer = window.setTimeout(() => {
      void pushSelfImprovementSnapshot(selfImprovement);
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [canSync, selfImprovement, pushSelfImprovementSnapshot]);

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
    deleteCloudDevice,
    wipeAllCloudData,
  };
}
