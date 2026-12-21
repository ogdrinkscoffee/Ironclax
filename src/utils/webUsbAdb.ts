import { Adb, AdbDaemonTransport } from '@yume-chan/adb';
import AdbWebCredentialStore from '@yume-chan/adb-credential-web';
import {
  AdbDaemonWebUsbDevice,
  AdbDaemonWebUsbDeviceManager,
} from '@yume-chan/adb-daemon-webusb';

export const IRONCLAX_PACKAGE = 'com.slopstead.ironclax';
export const IRONCLAX_ADMIN_COMPONENT = `${IRONCLAX_PACKAGE}/com.kiosk.launcher.admin.KioskDeviceAdminReceiver`;
export const IRONCLAX_ACCESSIBILITY_COMPONENT = `${IRONCLAX_PACKAGE}/com.kiosk.launcher.service.KioskGuardAccessibilityService`;

export interface AdbLogEntry {
  id: string;
  at: string;
  level: 'info' | 'ok' | 'warn' | 'error';
  message: string;
}

export interface AdbSessionHandle {
  adb: Adb;
  serial: string;
  deviceName: string;
  close: () => Promise<void>;
}

export interface PreflightReport {
  accountsCount: number;
  accountsSummary: string[];
  usersCount: number;
  packageInstalled: boolean;
  readyForDeviceOwner: boolean;
  warnings: string[];
}

export interface ProvisionOptions {
  grantUsageStats: boolean;
  grantOverlay: boolean;
  enableAccessibilityGuard: boolean;
}

export function isWebUsbSupported(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof navigator !== 'undefined' &&
    Boolean(AdbDaemonWebUsbDeviceManager.BROWSER)
  );
}

export async function runAdbShell(adb: Adb, command: string): Promise<{ stdout: string; stderr: string; exitCode: number }> {
  if (adb.subprocess.shellProtocol) {
    return adb.subprocess.shellProtocol.spawnWaitText(command);
  }
  const stdout = await adb.subprocess.noneProtocol.spawnWaitText(command);
  return { stdout, stderr: '', exitCode: 0 };
}

export function formatAdbErrorGuidance(error: unknown): string {
  const raw = error instanceof Error ? error.message : String(error ?? 'Unknown ADB error');
  const lower = raw.toLowerCase();

  if (lower.includes('already some accounts') || lower.includes('accounts on the device')) {
    return 'Android blocked Device Owner because Google, Samsung, or work accounts are signed in. Remove all accounts under Settings -> Accounts before running set-device-owner, then sign back in afterwards.';
  }
  if (lower.includes('already several users') || lower.includes('multiple users')) {
    return 'Android detected secondary users or guest/dual-app profiles. Remove secondary users, Secure Folder, or Dual Messenger profiles in Settings and retry.';
  }
  if (lower.includes('grant_runtime_permissions') || lower.includes('securityexception') || lower.includes('xiaomi') || lower.includes('miui')) {
    return 'OEM security blocked ADB permissions. On Xiaomi / HyperOS / POCO, turn on "USB debugging (Security settings)" under Developer Options and retry.';
  }
  if (lower.includes('device is already provisioned') || lower.includes('already set')) {
    return 'This device already has a Device Owner assigned. Clear existing device owner or use Safe Exit first.';
  }
  if (lower.includes('busy') || lower.includes('claiminterface') || lower.includes('unable to claim')) {
    return 'Another program (such as local `adb server` or Android Studio) is holding the USB interface. Run `adb kill-server` on your computer and reconnect.';
  }
  if (lower.includes('no device selected') || lower.includes('notfounderror')) {
    return 'No Android USB device selected. Plug in a USB data cable, enable USB Debugging in Developer Options, and choose your device.';
  }
  return raw;
}

export async function connectWebUsbAdb(
  emitLog: (level: AdbLogEntry['level'], message: string) => void
): Promise<AdbSessionHandle> {
  const manager = AdbDaemonWebUsbDeviceManager.BROWSER;
  if (!manager) {
    throw new Error('WebUSB is unavailable in this browser. Use desktop Chrome or Microsoft Edge over HTTPS.');
  }

  emitLog('info', 'Requesting Android device over WebUSB...');
  const device: AdbDaemonWebUsbDevice | undefined = await manager.requestDevice();
  if (!device) {
    throw new Error('No device selected.');
  }

  emitLog('info', `Opening USB interface for ${device.name || device.serial}...`);
  const connection = await device.connect();
  const credentialStore = new AdbWebCredentialStore('IronclaxOS');

  emitLog('warn', 'Confirm "Allow USB debugging" on your phone screen if prompted.');
  const transport = await AdbDaemonTransport.authenticate({
    serial: device.serial,
    connection,
    credentialStore,
  });

  const adb = new Adb(transport);
  emitLog('ok', `Authenticated ADB session (${device.serial}).`);

  return {
    adb,
    serial: device.serial,
    deviceName: device.name || device.serial,
    close: async () => {
      await adb.close().catch(() => undefined);
    },
  };
}

export async function runDeviceOwnerPreflight(
  adb: Adb,
  emitLog: (level: AdbLogEntry['level'], message: string) => void
): Promise<PreflightReport> {
  emitLog('info', 'Checking installed APK, Android user profiles, and active accounts...');

  const pkgCheck = await runAdbShell(adb, `pm path ${IRONCLAX_PACKAGE}`);
  const packageInstalled = pkgCheck.stdout.trim().startsWith('package:');
  if (packageInstalled) {
    emitLog('ok', `Found ${IRONCLAX_PACKAGE} installed on device.`);
  } else {
    emitLog('error', `${IRONCLAX_PACKAGE} is NOT installed yet. Install IronclaxOS.apk first.`);
  }

  const usersRes = await runAdbShell(adb, 'pm list users');
  const userLines = usersRes.stdout
    .split('\n')
    .map((l) => l.trim())
    .filter((l) => l.startsWith('UserInfo{'));
  const usersCount = Math.max(1, userLines.length);

  const accountsRes = await runAdbShell(adb, 'dumpsys account');
  const accountMatches = accountsRes.stdout
    .split('\n')
    .map((l) => l.trim())
    .filter((l) => l.startsWith('Account {'));

  const warnings: string[] = [];
  if (!packageInstalled) {
    warnings.push('Install IronclaxOS.apk on the phone before provisioning Device Owner.');
  }
  if (usersCount > 1) {
    warnings.push(`Detected ${usersCount} Android user profiles (secondary/dual/work profiles can block Device Owner).`);
  }
  if (accountMatches.length > 0) {
    warnings.push(`Detected ${accountMatches.length} active account(s). Remove accounts in Settings -> Accounts first.`);
  }

  if (warnings.length === 0) {
    emitLog('ok', 'Pre-flight passed: 1 user profile, 0 blocking accounts, APK ready.');
  } else {
    warnings.forEach((w) => emitLog('warn', w));
  }

  return {
    accountsCount: accountMatches.length,
    accountsSummary: accountMatches.slice(0, 6),
    usersCount,
    packageInstalled,
    readyForDeviceOwner: packageInstalled && usersCount <= 1 && accountMatches.length === 0,
    warnings,
  };
}

export async function provisionDeviceOwnerViaWebUsb(
  adb: Adb,
  options: ProvisionOptions,
  emitLog: (level: AdbLogEntry['level'], message: string) => void
): Promise<void> {
  emitLog('info', `Executing dpm set-device-owner ${IRONCLAX_ADMIN_COMPONENT}...`);
  const dpmRes = await runAdbShell(adb, `dpm set-device-owner ${IRONCLAX_ADMIN_COMPONENT}`);
  const combined = `${dpmRes.stdout}\n${dpmRes.stderr}`.trim();
  const isSuccess =
    combined.toLowerCase().includes('success') &&
    !combined.toLowerCase().includes('exception') &&
    dpmRes.exitCode === 0;

  if (!isSuccess) {
    throw new Error(combined || `dpm set-device-owner failed with exit code ${dpmRes.exitCode}`);
  }
  emitLog('ok', combined);

  if (options.grantUsageStats) {
    emitLog('info', 'Granting PACKAGE_USAGE_STATS via appops...');
    await runAdbShell(adb, `appops set ${IRONCLAX_PACKAGE} GET_USAGE_STATS allow`);
    emitLog('ok', 'Usage stats permission granted.');
  }

  if (options.grantOverlay) {
    emitLog('info', 'Granting SYSTEM_ALERT_WINDOW via appops...');
    await runAdbShell(adb, `appops set ${IRONCLAX_PACKAGE} SYSTEM_ALERT_WINDOW allow`);
    emitLog('ok', 'Display over other apps granted.');
  }

  if (options.enableAccessibilityGuard) {
    emitLog('info', 'Enabling Ironclax Accessibility Window & Urge Guard...');
    await runAdbShell(
      adb,
      `settings put secure enabled_accessibility_services ${IRONCLAX_ACCESSIBILITY_COMPONENT}`
    );
    await runAdbShell(adb, 'settings put secure accessibility_enabled 1');
    emitLog('ok', 'Accessibility Guard activated.');
  }

  emitLog('ok', 'Provisioning complete! Open Ironclax OS and complete the 6-Step Health Checklist.');
}

export async function safeExitDeviceOwnerViaWebUsb(
  adb: Adb,
  emitLog: (level: AdbLogEntry['level'], message: string) => void
): Promise<void> {
  emitLog('info', `Attempting dpm remove-active-admin ${IRONCLAX_ADMIN_COMPONENT}...`);
  const res = await runAdbShell(adb, `dpm remove-active-admin ${IRONCLAX_ADMIN_COMPONENT}`);
  const out = `${res.stdout}\n${res.stderr}`.trim();
  if (out.toLowerCase().includes('exception') || res.exitCode !== 0) {
    throw new Error(
      out || 'Android refused CLI removal on a non-testOnly build. Use Admin -> Remove Device Ownership inside Ironclax OS.'
    );
  }
  emitLog('ok', out || 'Active admin removed.');
}
