export type TutorialStepId = 'growth' | 'notes' | 'policy' | 'adb' | 'privacy';

export type WorkspaceDestination = 'growth' | 'notes' | 'status' | 'policy' | 'adb';

export interface WorkspaceTutorialStep {
  id: TutorialStepId;
  chapterNumber: string;
  navLabel: string;
  durationHint: string;
  section?: WorkspaceDestination;
  title: string;
  summary: string;
  mechanism: string;
  outcome: string;
  highlights: readonly string[];
  actionLabel?: string;
}

export type TutorialExitReason = 'complete' | 'dismiss' | 'skip';

export const WORKSPACE_TUTORIAL_STORAGE_PREFIX = 'kioskos_workspace_tutorial_completed_v2';

export const DEVICE_OWNER_ADB_COMMAND =
  'dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver';

export const TUTORIAL_SHIELD_ITEMS = [
  { id: 'dns', label: 'Family DNS', detail: 'Blocks adult domains system-wide' },
  { id: 'safesearch', label: 'SafeSearch', detail: 'Forces safe filtering & kills incognito' },
  { id: 'shorts', label: 'Short-Form Feeds', detail: 'Reels, Shorts & TikTok blocked' },
  { id: 'webview', label: 'In-App Browsers', detail: 'Stops CustomTabs & WebView leaks' },
] as const;

export const TUTORIAL_COOLDOWN_OPTIONS = [
  { id: '24h', label: '24 hours', note: 'Solid daily friction' },
  { id: '72h', label: '72 hours', note: 'Weekend-proof buffer' },
  { id: '7d', label: '7 days', note: 'High-commitment lock' },
] as const;

export type TutorialAdbMethod = 'ladb' | 'shizuku' | 'usb';

export const TUTORIAL_ADB_STEPS: Record<
  TutorialAdbMethod,
  { label: string; prereq: string; steps: readonly string[] }
> = {
  ladb: {
    label: 'LADB',
    prereq: 'No PC needed. Temporarily remove Google/OEM accounts before running.',
    steps: [
      'Enable Developer options & Wireless debugging.',
      'Open Settings beside LADB in Split Screen.',
      'Pair port + code, then paste the command below.',
    ],
  },
  shizuku: {
    label: 'Shizuku',
    prereq: 'Works over Wireless debugging with zero cable.',
    steps: [
      'Start Shizuku via Wireless debugging pairing.',
      'Open an ADB shell app authorized by Shizuku.',
      'Paste and execute the Device Owner command.',
    ],
  },
  usb: {
    label: 'PC USB',
    prereq: 'Fastest option inside this browser via WebUSB.',
    steps: [
      'Enable USB debugging and plug your phone into Chrome.',
      'Open the ADB Setup section and confirm RSA prompt.',
      'Click Activate Device Owner in the guided wizard.',
    ],
  },
};

export const WORKSPACE_TUTORIAL_STEPS: readonly WorkspaceTutorialStep[] = [
  {
    id: 'growth',
    chapterNumber: '01',
    navLabel: 'Growth Studio',
    durationHint: 'Core loop',
    section: 'growth',
    title: 'Build momentum before urges hit',
    summary:
      'Replace passive scrolling with a focused daily loop: protect your clean streak, check off habits by time of day, and pin up to 3 North Star goals.',
    mechanism: 'Try toggling the habits in the preview',
    outcome: 'Every completed habit updates your daily ring automatically.',
    highlights: [
      'Build, quit, and neutral habit modes with strength scores',
      '60-second urge reset timer and focus blocks linked to habits',
      'Quick-Add tasks with due times, tags, and priority markers',
    ],
    actionLabel: 'Open Growth',
  },
  {
    id: 'notes',
    chapterNumber: '02',
    navLabel: 'Rich Notes',
    durationHint: 'Offline-first',
    section: 'notes',
    title: 'Capture routines and clear reflections',
    summary:
      'Write structured routines, daily check-ins, and checklists inside a calm editor that auto-saves locally and syncs identically to Android.',
    mechanism: 'Try checking off routine items',
    outcome: 'Optional Daily Prompts only read counts and titles, never note bodies.',
    highlights: [
      'Tables, checklists, headings, and instant local persistence',
      'Sanitized HTML parity between Web and Android RichNoteHtml',
      'Safe conflict handling preserves your latest edits across devices',
    ],
    actionLabel: 'Open Notes',
  },
  {
    id: 'policy',
    chapterNumber: '03',
    navLabel: 'Shields & Friction',
    durationHint: 'Lock engine',
    section: 'policy',
    title: 'Seal loopholes before temptation starts',
    summary:
      'Configure your allowlist, DNS shields, and release cooldown right from the Policy Simulator so unlocking takes deliberate time, not impulse.',
    mechanism: 'Toggle shields and pick a cooldown buffer',
    outcome: 'Higher cooldown friction turns weak moments into calm waiting periods.',
    highlights: [
      'Strict allowlist keeps only essential tools on your home screen',
      'System Family DNS, SafeSearch, and embedded browser blocking',
      'Signed server cooldown tokens resist local clock rollback',
    ],
    actionLabel: 'Open Policy',
  },
  {
    id: 'adb',
    chapterNumber: '04',
    navLabel: 'Phone Setup',
    durationHint: 'One-time step',
    section: 'adb',
    title: 'Activate Device Owner on Android',
    summary:
      'Install the signed APK, choose your preferred activation method below, and link your phone with Device QR for synced policies and growth data.',
    mechanism: 'Pick a setup path and copy the command',
    outcome: 'Once active, uninstall blocks and lock-task features enforce offline.',
    highlights: [
      'Phone-only (LADB / Shizuku) or guided PC WebUSB wizard',
      'Signed HTTPS updates verify SHA-256 checksums before install',
      'Diagnostics reports exact enforcement status honestly',
    ],
    actionLabel: 'Open ADB Setup',
  },
  {
    id: 'privacy',
    chapterNumber: '05',
    navLabel: 'Safety & Exit',
    durationHint: 'Always yours',
    title: 'Private by default, reversible when ready',
    summary:
      'All core tools run 100% offline. Cloud Sync is scoped strictly to your account, and you can replay this tour anytime from the Guide button in the top bar.',
    mechanism: 'Choose where to start right now',
    outcome: 'Finish this step to stop this walkthrough from appearing again automatically.',
    highlights: [
      'Zero ads or third-party tracking inside the workspace',
      'One-click local reset or full Cloud Firestore account wipe',
      'Clean Device Owner handover inside Android Admin Settings',
    ],
  },
];

export type MinimalStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>;

export function buildTutorialStorageKey(userId?: string | null): string {
  const safeUid = (userId ?? '').trim().replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 128);
  return safeUid
    ? `${WORKSPACE_TUTORIAL_STORAGE_PREFIX}:${safeUid}`
    : WORKSPACE_TUTORIAL_STORAGE_PREFIX;
}

export function clampTutorialStep(
  index: number,
  total: number = WORKSPACE_TUTORIAL_STEPS.length
): number {
  if (!Number.isFinite(total) || total <= 0) return 0;
  if (!Number.isFinite(index)) return 0;
  return Math.max(0, Math.min(Math.floor(index), total - 1));
}

export function computeTutorialProgressPercent(
  index: number,
  total: number = WORKSPACE_TUTORIAL_STEPS.length
): number {
  if (!Number.isFinite(total) || total <= 0) return 0;
  const clamped = clampTutorialStep(index, total);
  return Math.round(((clamped + 1) / total) * 100);
}

export function computeCompletionPercent(completed: number, total: number): number {
  if (!Number.isFinite(total) || total <= 0) return 0;
  if (!Number.isFinite(completed) || completed <= 0) return 0;
  return Math.min(100, Math.round((completed / total) * 100));
}

export function shouldMarkTutorialCompleted(reason: TutorialExitReason): boolean {
  return reason === 'complete';
}

export function shouldAutoShowWorkspaceTutorial(params: {
  isSignedIn: boolean;
  alreadySeen: boolean;
  authReady?: boolean;
}): boolean {
  if (params.authReady === false) return false;
  return params.isSignedIn && !params.alreadySeen;
}

export function hasSeenWorkspaceTutorial(
  storage: Pick<Storage, 'getItem'> | null | undefined,
  userId?: string | null
): boolean {
  if (!storage) return false;
  try {
    return storage.getItem(buildTutorialStorageKey(userId)) === '1';
  } catch {
    return false;
  }
}

export function markWorkspaceTutorialSeen(
  storage: Pick<Storage, 'setItem'> | null | undefined,
  userId?: string | null
): void {
  if (!storage) return;
  try {
    storage.setItem(buildTutorialStorageKey(userId), '1');
  } catch {
    // Ignore storage quota or private-browsing failures.
  }
}

export function resetWorkspaceTutorialSeen(
  storage: Pick<Storage, 'removeItem'> | null | undefined,
  userId?: string | null
): void {
  if (!storage) return;
  try {
    storage.removeItem(buildTutorialStorageKey(userId));
  } catch {
    // Ignore storage errors.
  }
}
