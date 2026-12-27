# SPEC.md — Ironclax OS Product, Architecture, Design, API & Data Specification

> **Scope:** Authoritative product, architecture, visual/accessibility design system, Express backend API, Firestore data schema, and Gemini Daily Prompt specification for **Ironclax OS** (`v3.4.3`, `versionCode 51`).
> **Companion Docs:** [Engineering Contract (`AGENTS.md`)](AGENTS.md) · [Setup & Scripts (`README.md`)](README.md) · [Security & Compliance (`SECURITY_AND_COMPLIANCE.md`)](SECURITY_AND_COMPLIANCE.md) · [Workflow & Testing (`WORKFLOW_AND_TESTING.md`)](WORKFLOW_AND_TESTING.md)

---

## 1. Product Requirements Document (PRD)

### 1.1 Product Purpose & Target Personas
Ironclax OS locks down Android devices at the system level using Android Enterprise **Device Owner** (`DevicePolicyManager`) and Lock Task APIs while pairing distraction-free lockdown with self-improvement recovery tools (Focus timer, Habits, Tasks, Goals, Clean Streak, and Rich Notes).

| Persona | Primary Environment | Core Needs |
| :--- | :--- | :--- |
| **Self-Administering Recovery User** | Android Launcher + optional Web Sync | Friction-backed app/site blocking, Mindful Launch Pause, streak/habit/journal tracking, fail-closed scheduled kiosk windows, offline operation |
| **Accountability Partner / Guardian / IT Admin** | Web Console + Android Admin (`AdminSettingsActivity`) | Hardware & OS restrictions, timed Admin unlock windows, cooldown delays, partner co-sign / trusted Wi-Fi release modes, WebUSB ADB provisioning |
| **Offline-First Operator** | Standalone Android / Local Browser | Complete policy enforcement, bundled `.wav` ambient audio, and encrypted `SharedPreferences` / `localStorage` without any cloud account or API key |

### 1.2 Functional Requirements (`FR-01` through `FR-12`)

| ID | Requirement | Primary Components |
| :--- | :--- | :--- |
| `FR-01` | **Three Kiosk Enforcement Modes:** Support `multi_app` (allowlisted app grid), `single_app` (auto-launching pinned app), and `kiosk_browser` (`KioskBrowserActivity` restricted to allowlisted `http://`/`https://` domains), plus `disabled` state. | `KioskLauncherActivity.kt`, `InAppBrowserPolicy.kt`, `src/utils/kioskEngine.ts` |
| `FR-02` | **Opt-In + Home Ownership Gate & Handover:** Enforce policies via `PolicyGate.applyPolicy()` strictly when both `kiosk_enabled` is true and Android resolves `HOME` to `com.slopstead.ironclax`. Support one-time upgrade resolution (`KioskActivation.resolve`), worker-based per-package uninstall blocking (`uninstall_blocked_packages`), and clean in-app `clearDeviceOwnerApp` handover. | `PolicyGate.kt`, `KioskActivation.kt`, `DevicePolicyHelper.kt`, `AdminSettingsActivity.kt` |
| `FR-03` | **Hardware & System Restrictions:** Manage `DISALLOW_SAFE_BOOT`, `DISALLOW_FACTORY_RESET`, `DISALLOW_ADD_USER`, `DISALLOW_APPS_CONTROL`, status bar disable, camera disable, USB transfer block, date/time lock, screen capture disable, keep-screen-awake, and password clipboard guard. Never disable the navigation bar. | `KioskRestrictions.kt`, `LockTaskFeatures.kt`, `ClipboardGuardPolicy.kt` |
| `FR-04` | **Browser, Feed & Family DNS Shields:** Block adult/short-form feeds and unsupported/in-app browsers via `KioskDnsVpnService` (`cloudflare`, `cleanbrowsing`, `off`), `KioskGuardAccessibilityService`, and `AhoCorasickMatcher` keyword inspection. | `KioskNetworkPolicy.kt`, `InAppBrowserPolicy.kt`, `AhoCorasickMatcher.kt` |
| `FR-05` | **Release Friction, Cooldowns & Tamper Escalation:** Support `cooldown`, `ironclad`, `partner_cosign`, and `schedule_wifi` release modes, cooldown delays (`1–43,200` min) backed locally (`CooldownEngine.kt` + `MonotonicClockGuard.kt`) and via HMAC-signed server tokens (`POST /api/policy/cooldown/*`), plus tamper escalation tiers. | `ReleaseFrictionPolicy.kt`, `CooldownEngine.kt`, `server.ts` |
| `FR-06` | **Fail-Closed Scheduled Kiosk Hours:** Evaluate day-masked wall-clock windows (including midnight crossings and DST transitions via real-minute walking) in device local time with weekday/weekend allowlists. Unreadable or empty enabled schedules fail closed as kiosk time. | `KioskSchedule.kt`, `ScheduleAlarm.kt`, `ScheduleReceiver.kt` |
| `FR-07` | **Custom Foreground Lock Screen & 4–50 Char PIN Gate:** Display `KioskLockScreenActivity` strictly from foreground lifecycle (`LockScreenController.onKioskVisible`), enforce 4–50 character salted SHA-256 passcodes (`PinHash`) with `5`-attempt `60s` lockout, and block clipboard paste/shortcuts on verification inputs (`PinEditText`). | `LockScreenController.kt`, `PinGate`, `PinEditText`, `PinHash.kt`, `src/utils/pinHash.ts` |
| `FR-08` | **Self-Restoring Crash & Process-Death Watchdog:** Monitor `kioskUiVisible` and 30-second delayed `launcherHeartbeatMs` in `KioskApplication`; restore via `KioskWatchdogReceiver` only when a kiosk screen died unexpectedly, plus 3s uncaught-exception retry. | `RecoveryPolicy.kt`, `KioskWatchdog.kt`, `KioskApplication.kt` |
| `FR-09` | **Mindful Pause, Digital Detox & Recovery Suite:** Provide configurable 5s/10s/15s pre-launch pause displaying `whyIStarted` (`MindfulPausePolicy.kt`), Focus session timer + offline `.wav` audio (`FocusTimerService`), Clean Streaks, Habits & Habit Stacks, Tasks & Templates, Goals & North Stars, Slip Logs, Widgets, and sanitized Rich Notes (`sanitizeRichHtml`). | `selfimprovement/`, `widget/`, `RichNotesEditor.tsx`, `SelfImprovementWorkspace.tsx` |
| `FR-10` | **WebUSB ADB Provisioning & PC Remote:** Enable direct browser-to-Android Device Owner provisioning (`dpm set-device-owner`) over WebUSB (`@yume-chan/adb*`) plus Web Simulator / PC Remote state inspection and QR onboarding. | `AdbProvisioningView.tsx`, `webUsbAdb.ts`, `PcRemoteWorkspace.tsx`, `DeviceQrModal.tsx` |
| `FR-11` | **Signed Update Feed & ICXD Binary Delta Updates:** Serve live HTTPS `/downloads/latest.json` & `/latest.json` feeds (`server.ts`, `scripts/apk-meta.mjs`), validate `https://` + `sha256` + `sizeBytes` in `UpdateManifest.kt`, and apply gzip-compressed `ICXD` v1 binary delta patches (`DeltaPatcher.kt`, `scripts/apk-delta.mjs`). | `UpdateManager.kt`, `DeltaPatcher.kt`, `scripts/apk-meta.mjs`, `scripts/apk-delta.mjs` |
| `FR-12` | **Optional Multi-Device Cloud Sync & AI Daily Prompt:** Sync policies and self-improvement state across authenticated devices via Firebase Auth + Firestore (`ironclaxos`) when signed in, and generate single reflective journaling prompts via `POST /api/notes/daily-prompt`. | `src/firebase.ts`, `useCloudSync.ts`, `CloudSyncManager.kt`, `KioskHealthWorker`, `server.ts` |

### 1.3 Non-Functional Requirements (`NFR-01` through `NFR-06`)

| ID | Category | Concrete Target / Constraint |
| :--- | :--- | :--- |
| `NFR-01` | **Offline Resilience** | 100% of Web Simulator policy/self-improvement screens and Android launcher enforcement, Keystore crypto, ambient audio, and recovery tools operate with zero network connectivity or Firebase keys. |
| `NFR-02` | **API & AI Latency / Budgets** | Gemini Daily Prompt calls enforce a `15,000 ms` abort timeout, `320` max output tokens, `15` max concurrent in-flight requests, `10/min` client rate limit, and `100/client/day` (`2,000` global/day) quotas. |
| `NFR-03` | **Localization Parity** | Web supports 7 locales (`en`, `ar`, `es`, `de`, `fr`, `it`, `ru`) with full RTL layout support (`html[dir="rtl"]`); Android maintains 100% key and format-specifier parity across `values/strings.xml` and `values-ar/strings.xml` (`1,681/1,681` strings). |
| `NFR-04` | **Deterministic Build Parity** | `npm run apk:check` (enforced by `prebuild`) fails compilation if `build.gradle.kts`, `public/downloads/IronclaxOS.apk`, `src/generated/apkMeta.ts`, and `public/downloads/latest.json` disagree. |
| `NFR-05` | **Accessibility & Ergonomics** | WCAG AA `>= 4.5:1` dynamic contrast (`contrastingInkFor`, `#475569` muted text floor), `>= 48dp` Android touch targets, `200%` dynamic font scaling, WCAG 2.5.7 single-tap reorder fallback, keyboard focus traps (`Escape` + restore), and OS reduced-motion/transparency support. |
| `NFR-06` | **Failure-Mode Scope Limits** | If the device already has an OS lock password, `setKeyguardDisabled` returns `false` and Diagnostics reports it honestly; `PolicyGate` never traps a device that did not both opt in (`kiosk_enabled`) and assign Ironclax as `HOME`. |

---

## 2. System Architecture & Runtime Boundaries

### 2.1 Monorepo Component Overview

```text
+-------------------------------+       HTTPS / JSON / APK        +----------------------------------+
|   Web Console (React 19 SPA)  | <-----------------------------> |  Express Server (server.ts:3000) |
|  - Simulator & PC Remote      |                                 |  - /downloads/latest.json & APK  |
|  - WebUSB ADB (@yume-chan)    |                                 |  - /api/admin/verify-pin         |
|  - Self-Improvement & Notes   |                                 |  - /api/policy/cooldown/* (HMAC) |
+---------------+---------------+                                 |  - /api/auth/verify-turnstile    |
                |                                                 |  - /api/notes/daily-prompt       |
                | Firebase Auth + Firestore SDK                   +----------------+-----------------+
                | (DB: ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426)   | @google/genai
                v                                                                  v
+-------------------------------+                                 +----------------------------------+
| Cloud Firestore (ironclaxos)  |                                 |  Gemini API (gemini-4-hydrogen)  |
+---------------+---------------+                                 +----------------------------------+
                ^
                | Credential Manager + Firestore Sync (KioskHealthWorker, 30m)
+---------------+---------------+
| Android Launcher (Kotlin/XML) |  <-- Reads HTTPS latest.json & ICXD .patch from CDN / GitHub Releases
| com.slopstead.ironclax (API36)|
+-------------------------------+
```

### 2.2 Layering Rules
- **Web (`src/`):** Pure domain rules, Zod validation (`src/utils/validation.ts`), PIN hashing (`src/utils/pinHash.ts`), rate limiting (`src/utils/rateLimiter.ts`), and policy state reducers (`src/utils/kioskEngine.ts`, `src/utils/selfImprovementEngine.ts`) stay framework-independent so they execute directly in Node `tsx --test` without DOM/browser globals and share parity with `server.ts` and Android.
- **Android (`android-kiosk-launcher/app/src/main/kotlin/com/kiosk/launcher/`):**
  - `admin/` & `schedule/` & `recovery/`: Pure policy decision evaluators (`PolicyGate`, `LockTaskFeatures`, `KioskSchedule`, `RecoveryPolicy`, `AdminWindowExpiry`, `CooldownEngine`) decoupled from UI layouts for JVM/Robolectric testing.
  - `data/`: Atomic persistence (`AtomicFileStore`), Android Keystore encryption (`SecurePrefCipher`), Direct Boot policy mirror (`DirectBootPolicyMirror`), and offline asset checksum verification (`OfflineAssetManifestVerifier`).
  - `service/` & `receiver/`: System entry points (`KioskDnsVpnService`, `KioskGuardAccessibilityService`, `FocusTimerService`, `ScreenLockService`, `BootCompletedReceiver`, `ScheduleReceiver`, `AdminWindowReceiver`, `KioskWatchdogReceiver`).
  - `update/`: Strict manifest parser (`UpdateManifest`), HTTP downloader (`UpdateHttpClient`), gzip `ICXD` patcher (`DeltaPatcher`), and `PackageInstaller` receiver (`UpdateInstaller`, `UpdateInstallReceiver`).

### 2.3 Key State Machines
- **Policy Enforcement (`PolicyGate.kt`):**
  `[kiosk_enabled == false OR Home != com.slopstead.ironclax OR !KioskSchedule.isWithinKioskHours()]` → Release all restrictions, uninstall blocks, lock-task packages, and suspended browsers (re-deriving `LockTaskFeatures` from toggles).
  `[kiosk_enabled == true AND Home == com.slopstead.ironclax AND isWithinKioskHours()]` → Apply restrictions, per-package uninstall blocks, lock-task allowlist, and schedule next flip alarm + watchdog.
- **Timed Admin Unlock (`AdminWindowExpiry.kt` & `AdminWindowReceiver.kt`):** Admin authentication stores `adminUnlockDeadlineMs`, calls `applyPolicy()` (which schedules an alarm for expiry), and allows leaving to System Settings. When the alarm fires (even with launcher stopped) or launcher resumes past deadline, the window closes and policy re-applies; the next Home press re-enters Lock Task mode.

---

## 3. Design System & Accessibility Specification

*(Consolidated from verified engineering invariants for both Android Launcher and Web Console.)*

### 3.1 Visual Language, Palette & Typography
- **Web Console Palette:** Slate neutral surfaces (`#f3f5f8` / `#ffffff` in light mode; `#070b11` / `#0c121b` in dark mode), Sky Blue (`#0284c7` / `#38bdf8`) accents, Emerald (`#15803d`) active protection indicators, and Red (`#b42318`) lockout/tamper states.
- **Web Typography:** `Outfit` display headings, `Plus Jakarta Sans` UI body (`Noto Kufi Arabic` under `html[dir="rtl"]` with zero negative letter-spacing so Arabic ligatures join cleanly), and `JetBrains Mono` (`tabular-nums`) for timers, countdowns, PIN verifiers, package IDs, and diagnostic logs.
- **Android Theme & Lock Screen:** Material 3 components with system condensed display headers, monospace numerical readouts, and an intentionally dark custom lock screen (`#050A12`–`#111C2E`) across day and night modes.

### 3.2 Dynamic Contrast (`>= 4.5:1` WCAG AA) & Button Equalization
- **Android Dynamic Accent Ink (`LockScreenConfig.contrastingInkFor`):** Accented buttons (Lock Screen PIN Unlock, dialog positive actions, active customizer segments) compute foreground ink (`#0F172A` vs `#FFFFFF`) via WCAG relative luminance after compositing translucent fills over the card surface (`LockAccent.SNOW`, `TEAL`, `SKY`, `AMBER`, `ROSE`, and `EMERALD` pair with dark `#0F172A` ink `>= 4.5:1`; `INDIGO` pairs with crisp `#FFFFFF`). Never hardcode white ink on bright accents.
- **Web Muted Text Floor:** Muted labels on light `#f3f5f8` / `#ffffff` surfaces must meet at least `#475569` (`slate-600`, `>= 5.7:1`) rather than lower-contrast `slate-500`.
- **Android Multi-Line Horizontal Button Rows (`AppearanceController.equalizeHorizontalButtonRows`):** Horizontal button rows must use `android:layout_height="wrap_content"` + `minHeight`, never clip with `maxLines="1"` or `ellipsize="end"`, and dynamically equalize sibling button heights to the tallest wrapped label across orientation and locale switches.

### 3.3 Navigation, Accessibility & OS Motion/Transparency Fallbacks
- **Lock-Task Navigation Bar Preserved:** Android never hides system navigation bars (`LOCK_TASK_FEATURE_HOME` stays enabled; `LOCK_TASK_FEATURE_NONE` is prohibited; full immutable policy rules live in `AGENTS.md` §6).
- **Web Layout Refinements:** Footer bar maintains a compact horizontal span; Habits, Tasks, and Goals surfaces stay clean without decorative 3D square blocks.
- **Single-Tap Reorder (`WCAG 2.5.7`):** Drag-and-drop `ItemTouchHelper` grid reordering pairs with `HomeItemsReorderDialog` (single-tap Move Up/Down) and TalkBack custom actions (`Move earlier` / `Move later`).
- **Web Modal Focus Traps (`useDialogFocusTrap`):** `DeviceQrModal`, `LegalFooter` Privacy/Terms/Licensing dialog, and Reset Local Data confirmation trap `Tab`/`Shift+Tab`, close on `Escape`, and restore focus to the triggering button.
- **OS Accessibility Media Queries:**
  - `prefers-reduced-motion: reduce`: Stops decorative orbit/sweep animations, disables tilt/parallax transforms, hides sheen sweeps, and collapses motion durations.
  - `prefers-reduced-transparency: reduce`: Replaces translucent gradients and `backdrop-blur-*` glass surfaces (`.surface`, `.surface-muted`, sticky header, mobile drawer, modal backdrops) with solid opaque light/dark backgrounds and `backdrop-filter: none`.

### 3.4 Android 16 (API 36) Ergonomics & Mindful Launch Pause
- **Predictive Back & Transitions:** `enableOnBackInvokedCallback="true"` in `AndroidManifest.xml`, non-blocking back callbacks, and `overrideActivityTransition` respecting reduced-motion settings.
- **Touch Targets & 200% Font Scaling:** All interactive Android buttons, chips, and icon controls maintain `>= 48dp` minimum hit targets with `wrap_content` containers for `200%` font scaling.
- **Thumb-Zone Bars & `sw600dp+` Tablets:** Compact screens anchor primary navigation (`diagnosticsBottomBar`, `siBottomBar`, `adminBottomNavRow`) to edge-to-edge bottom bars; tablets/foldables (`sw600dp+`) center content (`640dp–960dp` max width) and expand the launcher grid up to 7 columns.
- **Adaptive Icons:** Three 108dp vector layers (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`) kept within the 66dp inner safe zone.
- **Mindful Launch Pause (`MindfulLaunchPauseDialog`):** Allowed apps can be configured with an intentional `5s`, `10s`, or `15s` pre-launch delay (`MindfulPausePolicy`), displaying the user's `whyIStarted` intention, tabular-nums countdown, and tick haptics across both the launcher grid and lock screen quick dock.

### 3.5 Legal & AI Transparency Surfaces
- **`LegalFooter.tsx` & Android Admin:** Documents 100% local-first default operation, Turnstile bot verification, exact Gemini context minimization, and self-service workspace/data wipe.
- **EU AI Act Art. 50 Labeling (`RichNotesEditor.tsx`):** AI-generated Daily Prompts render an explicit `AI-generated` badge and expandable disclosure detailing that only aggregated streak metrics, habit percentage, goal titles, and recent note titles are transmitted—never full diary/note bodies.

---

## 4. Express Backend API Specification (`server.ts`)

Express runs on `0.0.0.0:3000` (`PORT`), sets `trust proxy: 1`, disables `X-Powered-By`, forces `256kb` JSON body caps, sets security headers (`X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: geolocation=(), microphone=(), camera=()`, `Content-Security-Policy-Report-Only`, and `Strict-Transport-Security` in production), fails fast in production without `COOLDOWN_HMAC_SECRET`, and returns **RFC 9457 `application/problem+json`** (`src/shared/api/problemDetails.ts`) on all errors.

| Endpoint | Method | Rate Limiter / Quota | Request Validation (`validation.ts`) | Behavior & Response |
| :--- | :--- | :--- | :--- | :--- |
| `/downloads/latest.json`, `/latest.json` | `GET` | `downloadsLimiter` (`45/min`) | Queryless; `resolveFeedOrigin()` checks `x-forwarded-proto` / `host` / `UPDATE_FEED_BASE_URL` | Returns `Cache-Control: no-store` JSON feed with `version`, `versionCode`, `https://` `apkUrl`, `sha256`, `sizeBytes`, `generatedAt` |
| `/downloads/*` | `GET` | `downloadsLimiter` (`45/min`) | Static serve from `public/downloads` (`dotfiles: 'deny'`, `maxAge: '5m'`) | Serves signed `IronclaxOS.apk` |
| `/api/auth/verify-turnstile` | `POST` | `authVerifyLimiter` (`20/min`) | `{ captchaToken, website }` (honeypot checked) | Calls Cloudflare Turnstile verify API; returns `{ ok: true }` or Problem Details (`turnstile_failed`) |
| `/api/admin/verify-pin` | `POST` | `authVerifyLimiter` (`20/min`) + `5`-attempt `60s` lockout | `verifyPinRequestSchema` (`deviceId`, `candidatePin` `1..50`, `adminPinSalt` hex, `adminPinHash` 64-hex) | Timing-safe salted SHA-256 verification via `verifyAdminPasscodeHash`; returns `{ ok, verified, remainingAttempts, lockedOutSeconds }` or `429 pin_lockout_active` / `pin_lockout_triggered` |
| `/api/policy/cooldown/request` | `POST` | `authVerifyLimiter` (`20/min`) | `cooldownRequestSchema` (`deviceId`, `actionType`, optional `shieldKey`, `label`, `delayMinutes` `1..43200`) | Issues single-use HMAC-SHA256 `cooldownToken` (`rawBase64Url.sigBase64Url`) + `{ ok, requestedAtMs, readyAtMs, cooldownToken }` |
| `/api/policy/cooldown/complete` | `POST` | `authVerifyLimiter` (`20/min`) | `cooldownCompleteSchema` (`deviceId`, `cooldownToken`) | Verifies HMAC via `crypto.timingSafeEqual`, binds `clientKey` + `deviceId` + single-use `jti`, verifies server clock `>= readyAtMs`; returns `409 cooldown_not_ready` / `cooldown_already_used` or `{ ok, completedAtMs, actionType, shieldKey }` |
| `/api/notes/daily-prompt` | `POST` | `aiMinuteLimiter` (`10/min`) + `aiDailyQuota` (`100`/client, `2000` global) + `15` concurrency cap | `dailyPromptRequestSchema` (+ honeypot `website` + Turnstile required in prod unless `ALLOW_UNVERIFIED_AI=1`) | Calls `@google/genai` `gemini-4-hydrogen` (15s timeout, 320 tokens) and validates output against `dailyPromptResponseSchema`; returns `{ question, focusTheme, goalReferenced, writingStarter }` or `503 ai_not_configured` / `turnstile_not_configured` / `504 ai_timeout` |
| `/api/*` *(catch-all)* | Any | — | — | Returns `404 api_not_found` (`application/problem+json`) |

---

## 5. Persistence, Local-First Storage & Cloud Firestore Schema

### 5.1 Firebase Binding (Critical Invariant)
- **Project ID:** `ironclaxos` (`messagingSenderId / projectNumber: 948948664666`)
- **Named Firestore Database ID:** `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426`
- Both Web (`src/firebase.ts` reading `firebase-applet-config.json`) and Android (`res/values/cloud_config.xml`) **must bind explicitly to this named database**—never `(default)`.
- **No Server-Side `firebase-admin`:** Express (`server.ts`) carries zero Firebase credentials; Firestore access occurs strictly from signed-in client SDKs governed by `firestore.rules`.

### 5.2 Collection Hierarchy & Schema Bounds (`firebase-blueprint.json` + `firestore.rules`)

| Path | Entity | Required Fields | Optional Fields / Hard Bounds |
| :--- | :--- | :--- | :--- |
| `/users/{userId}` | `UserAccount` | `ownerId`, `displayName` (`<= 80`), `updatedAtMs` | Exact 3 keys only; root ownership anchor required before subcollection writes (`hasValidParentUser`) |
| `/users/{userId}/private/profile` | `UserPrivateProfile` | `ownerId`, `email` (`<= 254`), `providerIds` (`list <= 8`), `updatedAtMs` | Document ID strictly `'profile'`; isolated PII; `allow list: if false` |
| `/users/{userId}/devices/{deviceId}` | `DeviceKioskPolicy` | `ownerId`, `deviceId` (`^[a-zA-Z0-9_-]{1,128}$`), `deviceLabel` (`1..80`), `platform` (`android \| web_simulator`), `kioskMode`, `kioskTitle` (`1..80`), `allowedPackages` (`<= 120`), `allowedDomains` (`<= 120`), `lastModifiedBy`, `updatedAtMs` | Optional policy/hardware/shield/usage maps, `protectedPackages` (`<= 120`), `trustedWifiSsids` (`<= 20`), `auditEvents` (`<= 60`), `dailyUsageHistory` (`<= 35`), `coolOffDelayMinutes` (`0..43200`), `tamperEscalationTier` (`0..2`) |
| `/users/{userId}/selfImprovement/state` | `SelfImprovementDoc` | `ownerId`, `cleanStreakDays` (`0..36500`), `longestCleanStreakDays` (`0..36500`), `urgeVictories` (`0..1000000`), `whyIStarted` (`<= 2000`), `habits` (`<= 50`), `tasks` (`<= 150`), `goals` (`<= 40`), `notes` (`<= 100`), `lastModifiedBy`, `updatedAtMs` | Document ID strictly `'state'`; `cleanDaysHistory` (`<= 366`), `focusMinutesToday` (`0..1440`), `slipLogs` (`<= 100`), `habitStacks` (`<= 20`), `smartTaskFilters` (`<= 20`), `taskTemplates` (`<= 30`), `goalTemplates` (`<= 20`), `northStarGoalIds` (`<= 3`) |

### 5.3 Local Storage & Offline Android Persistence
- **Web (`localStorage`):** `src/utils/stateReset.ts` & `src/utils/validation.ts` sanitize and bound hydrated local payloads (`kioskos_theme_v1`, `kioskos_locale_v1`, `kioskos_button_style_v1`, `kioskos_power_mode_v1`, `kioskos_simulator_state_v1`, `kioskos_self_improvement_v1`, plus sync timestamps `SI_UPDATED_AT_STORAGE_KEY` / `kioskos_self_improvement_updated_at_v1` and `SI_SYNCED_AT_STORAGE_KEY` / `kioskos_self_improvement_synced_at_v1` driving conflict resolution alongside `lastModifiedBy` and the `selfHydrated` gate). Rich Notes sanitize and cap HTML at **`40,000` characters** across both `cloudSyncEngine.ts` and Android `RichNoteHtml.kt`.
- **Android (`SharedPreferences` + Keystore + Files):** `kiosk_prefs` encrypted via `SecurePrefCipher` (`AndroidKeyStore` AES-256-GCM), `AtomicFileStore` temp-write-and-rename persistence, `DirectBootPolicyMirror` for pre-unlock boot continuity, and `OfflineAssetManifestVerifier` validating SHA-256 checksums of the 10 assets in `assets/offline_payload_manifest.json`.

### 5.4 Human-Only Firebase Console Configuration Notes
- **Authentication Providers:** Enable Google and Email/Password in Firebase Console for `ironclaxos`; register Web OAuth Client ID (`client_type: 3`, `948948664666-qav9f3f536nfilqehflb1onoija4bdv4.apps.googleusercontent.com`) in `cloud_config.xml` for Credential Manager (`setServerClientId`).
- **Android SHA Certificates:** Ensure signing SHA-1/SHA-256 fingerprints (`kiosk-release.jks` / debug / Play App Signing keys) are registered under the Android app `com.slopstead.ironclax` in Firebase Project Settings so Credential Manager + Firestore tokens validate on Android builds.
- **Rules Deployment:** Any changes to `firestore.rules` must be deployed to the named database `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` via Firebase CLI/Console and verified against `eslint` + `firestore.rules.test.ts`.

---

## 6. Runtime Gemini AI Specification (`POST /api/notes/daily-prompt`)

- **Trigger & User Control:** Invoked **only** when the user explicitly clicks **Suggest Daily Prompt** in `RichNotesEditor.tsx` (optional feature; no background AI calls).
- **Model & Parameters (`server.ts`):** `@google/genai` `ai.models.generateContent` targeting `model: 'gemini-4-hydrogen'`, `thinkingConfig: { thinkingLevel: ThinkingLevel.LOW }`, `maxOutputTokens: 320`, `AbortController` `15_000 ms` timeout, JSON mode (`responseMimeType: 'application/json'`) enforcing `{ question, focusTheme, goalReferenced, writingStarter }` re-validated via `dailyPromptResponseSchema`.
- **Context Minimization & Prompt-Injection Boundary:** All client-supplied fields (`cleanStreakDays`, `longestCleanStreakDays`, `urgeVictories`, `todayHabitPercent`, `habitsCompletedToday`, `habitsTotal`, `focusSessionsToday`, `focusMinutesToday`, up to `6` goals, `whyIStarted` `<= 2000` chars, up to `5` recent note titles) are stripped of control chars, JSON-escaped, and fenced inside `<context_data>...</context_data>` with a system instruction treating context strictly as non-instructional data. **Full note bodies (`htmlContent`) are never transmitted.**
- **Transparency & Failure Behavior:** Renders an `AI-generated` badge (EU AI Act Art. 50) in `RichNotesEditor.tsx`; if `GEMINI_API_KEY` is absent or rate/quota limits trigger, returns RFC 9457 Problem Details cleanly without affecting offline rich-note editing or saving.
