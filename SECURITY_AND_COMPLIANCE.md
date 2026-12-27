# SECURITY_AND_COMPLIANCE.md — Security Model, Firestore Invariants, Cryptography & Compliance

> **Scope:** Authoritative security disclosure policy, STRIDE threat model, Firestore Security Rules & "Dirty Dozen" invariants, credential/crypto/clipboard hardening, Android manifest permission inventory, and licensing/OSS compliance for **Ironclax OS**.
> **Companion Docs:** [Engineering Contract (`AGENTS.md`)](AGENTS.md) · [Setup & Scripts (`README.md`)](README.md) · [System & UI Spec (`SPEC.md`)](SPEC.md) · [Workflow & Testing (`WORKFLOW_AND_TESTING.md`)](WORKFLOW_AND_TESTING.md) · [Copyright (`COPYRIGHT.md`)](COPYRIGHT.md)

---

## §A. Coordinated Vulnerability Disclosure & Supported Versions

- **Reporting Channel:** Email security vulnerabilities directly to `omarelgeneady85@gmail.com` or open a **GitHub Private Security Advisory** on `ogdrinkscoffee/Ironclax`. Do not open public GitHub issues for exploitable Device-Owner bypasses, Firestore rule escapes, update-feed spoofing, or key/secret exposure.
- **PGP Encryption & Bug Bounty:** *Not configured.* Neither a PGP public key nor a paid bug bounty program is currently established for this repository.
- **Supported Versions:** Active security fixes target `main` and the latest signed `3.4.x` Android APK release (`v3.4.3`, `versionCode 51`).

---

## §B. STRIDE Threat Model & Trust Boundaries (`TB-01` through `TB-06`)

| Boundary | Components Crossing Boundary | Primary Threats (STRIDE) | Implemented Defenses |
| :--- | :--- | :--- | :--- |
| **`TB-01` Client Browser ↔ Express Server** | Web SPA (`src/`) ↔ `server.ts` (`/api/*`) | Brute-force PIN guessing, cooldown clock tampering, automated Turnstile/AI abuse, JSON DoS | `256kb` JSON body limit, IP sliding-window rate limiters (`authVerifyLimiter` `20/min`, `aiMinuteLimiter` `10/min`), `5`-attempt `60s` PIN lockout, HMAC-SHA256 cooldown tokens (`COOLDOWN_HMAC_SECRET` required in production), Cloudflare Turnstile (required in prod unless `ALLOW_UNVERIFIED_AI=1`) + honeypot (`website`), HSTS (prod) + Report-Only CSP, RFC 9457 Problem Details. *Known limit:* state is in-memory (single-instance) and routes do not yet verify Firebase Auth ID tokens (`firebase-admin` not configured). |
| **`TB-02` Express Server ↔ Gemini API** | `server.ts` ↔ `@google/genai` (`gemini-4-hydrogen`) | API key leakage, prompt injection via `whyIStarted`/goal titles, unbounded spend/hangs | Server-only `GEMINI_API_KEY` (never in Vite bundle), `<context_data>` non-instructional fence, `dailyPromptRequestSchema` + `dailyPromptResponseSchema` Zod validation, `15s` `AbortController`, `320` max tokens, `15` max concurrency, daily quota (`100`/client, `2000` global) |
| **`TB-03` Clients ↔ Cloud Firestore** | Web SDK & Android SDK ↔ `ironclaxos` named DB | Cross-tenant read/write, privilege escalation (`isAdmin`), ownerId hijacking, denial-of-wallet array/string bloat, path poisoning | Strict `firestore.rules` (`isOwner`, `hasValidParentUser`, immutable `ownerId`, `.keys().hasAll`/`.hasOnly`, `^[a-zA-Z0-9_-]{1,128}$` IDs, size caps), `firestore.indexes.json`, `@firebase/eslint-plugin-security-rules`, and `firestore.rules.test.ts` *(pure-Node invariant mock; Firestore Emulator not wired in web-only sandbox)* |
| **`TB-04` PC Browser ↔ Android Device** | `AdbProvisioningView.tsx` (`@yume-chan/adb*`) ↔ Target Phone USB | Unauthorized device provisioning, accidental lockout | Client-side WebUSB requiring explicit physical USB debugging authorization + RSA ADB key confirmation on the target phone screen |
| **`TB-05` Update Feed ↔ Android `UpdateManager`** | GitHub Releases / CDN (`latest.json` + `.patch` + APK) ↔ `UpdateHttpClient` / `DeltaPatcher` | MITM APK swap, downgrade, decompression bomb, zip-slip / out-of-bounds patch copy | `UpdateManifest.kt` mandates `https://` `apkUrl`, `sizeBytes`, and exact `sha256`; `DeltaPatcher.kt` / `scripts/apk-delta.mjs` enforce `ICXD` v1 magic, output length, literal/copy bounds, post-patch `sha256`, and APK signature match (`kiosk-release.jks`) |
| **`TB-06` Physical User / Local Apps ↔ Android Device Owner** | Lock Screen / System Settings / Third-Party Apps ↔ `com.slopstead.ironclax` | Clipboard password theft/paste bypass, process kill, safe boot, factory reset, uninstall bypass, clock rollback | Hardware-backed Keystore AES-256-GCM, 50-char `PinEditText` + `ClipboardGuardPolicy`, foreground-only lock screen trigger, `PolicyGate` + `KioskWatchdog` + 30s delayed heartbeat, `MonotonicClockGuard`, `DevicePolicyManager` restrictions & `setUninstallBlocked` |

---

## §C. Cloud Firestore Security Specification & "Dirty Dozen" Invariants

*(Merged and updated from verified `firestore.rules`, `firebase-blueprint.json`, and `firestore.rules.test.ts`.)*

### C.1 Named Database & Default-Deny Posture
- Client SDKs (`src/firebase.ts` and Android `res/values/cloud_config.xml`) connect to project `ironclaxos` and named database **`ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426`** (never `(default)`).
- `firestore.rules` opens with a global catch-all `match /{document=**} { allow read, write: if false; }`.

### C.2 Master Data Invariants
1. **Strict Ownership Boundary:** Every document in `/users/{userId}`, `/users/{userId}/private/profile`, `/users/{userId}/devices/{deviceId}`, and `/users/{userId}/selfImprovement/state` is readable and writable **only** when `request.auth != null && request.auth.uid == userId`.
2. **Identity Integrity:** `incoming().ownerId` must equal `userId` and `request.auth.uid` on every `create`, and must remain immutable (`incoming().ownerId == existing().ownerId`) on every `update`.
3. **Isolated PII:** Email addresses and provider IDs reside solely in `/users/{userId}/private/profile` with `allow list: if false;` so directory enumeration is impossible.
4. **Master Gate Parent Link (`hasValidParentUser`):** Subcollection creates and updates (`private`, `devices`, `selfImprovement`) verify `exists(/databases/$(database)/documents/users/$(userId))`, ensuring subcollection writes cannot bypass root user lifecycle setup.
5. **Bounded Inputs & Anti-Shadow Keys:** Every collection enforces `.keys().hasAll(...)` and `.keys().hasOnly(...)` on create, `.diff(existing()).affectedKeys().hasOnly(...)` on update, regex-validated document IDs (`^[a-zA-Z0-9_-]{1,128}$`), and strict field bounds (`allowedPackages <= 120`, `kioskTitle 1..80`, `whyIStarted <= 2000`, `habits <= 50`, `tasks <= 150`, `goals <= 40`, `notes <= 100`, `northStarGoalIds <= 3`).

### C.3 The "Dirty Dozen" Attack Payloads (All Must Evaluate to `PERMISSION_DENIED`)
Verified by `npx tsx --test firestore.rules.test.ts`:
1. **Unauthenticated Device Write:** `auth = null` creating `/users/userA/devices/pixel8` → Denied (`request.auth != null` fails).
2. **Cross-Tenant Device Read:** `auth.uid = userB` reading `/users/userA/devices/pixel8` → Denied (`isOwner` fails).
3. **Cross-Tenant Device Spoof Create:** `auth.uid = userB` creating `/users/userA/devices/pixel8` with `ownerId: "userB"` → Denied (`isOwner(userId)` fails).
4. **OwnerId Hijack Inside Own Subcollection:** `auth.uid = userA` creating `/users/userA/devices/pixel8` with `ownerId: "userB"` → Denied (`incoming().ownerId == request.auth.uid` fails).
5. **Immutable OwnerId Mutation / Missing OwnerId Bypass on Update:** `auth.uid = userA` updating `/users/userA/devices/pixel8` to alter or omit `ownerId` → Denied (`affectedKeys().hasOnly(...)` / `isValidDevicePolicy` fails).
6. **Self-Assigned Privilege / Shadow Role Field:** `auth.uid = userA` writing `{ ownerId: "userA", isAdmin: true, role: "superadmin" }` to `/users/userA` → Denied (`keys().hasOnly(...)` rejects shadow fields).
7. **ID Poisoning Injection:** `auth.uid = userA` targeting `/users/userA/devices/../admins/evil` → Denied (`isValidId` rejects).
8. **Cross-Tenant PII Leak:** `auth.uid = userB` accessing `/users/userA/private/profile` → Denied (`isOwner` fails).
9. **Oversized `deviceId` Denial-of-Wallet String:** `200`-char `deviceId` → Denied (`id.size() <= 128` fails; also enforced on `list` queries via `isOwner(userId) && resource.data.ownerId == request.auth.uid`).
10. **Unbounded Array Exhaustion:** Writing `200` strings into `allowedPackages` → Denied (`allowedPackages.size() <= 120` fails).
11. **Oversized String Exhaustion:** Writing `5,000` characters into `whyIStarted` (limit `2,000`) or exceeding `kioskTitle` `80` chars → Denied.
12. **Type-Confusion Injection:** Writing string values to `blockedAttemptsToday` (must be `int`) or non-list values to `habits` → Denied.

---

## §D. Cryptography, Credentials, Input Sanitization & Hardening

*(Merged from `DESIGN.md` and `walkthrough.md` verified security hardening passes.)*

1. **Android Keystore Encryption (`SecurePrefCipher`):** Sensitive preferences are encrypted at rest with **AES-256-GCM** using hardware-backed keys inside `AndroidKeyStore`, with automatic transparent migration of legacy plaintext entries.
2. **Byte-for-Byte Salted SHA-256 PIN Parity (`PinHash.kt` ↔ `src/utils/pinHash.ts`):** Passcodes (4–50 characters, no control chars, no all-whitespace) hash via identical salted SHA-256 hex digests across Android and the Web Console/Express backend (`adminPinSalt` + `adminPinHash`). Note: Server-side cooldown tokens use HMAC-SHA256 verified with `crypto.timingSafeEqual` (`server.ts`).
3. **50-Character `PinEditText` & Lock Screen Clipboard Lockdown:**
   - Lock screen unlock input uses `PinEditText` with `ClipboardGuardPolicy.EntryPurpose.UNLOCK_LOCK_SCREEN`.
   - Context menus (copy, cut, paste, paste as plain text, select all, autofill, share), keyboard shortcuts (`Ctrl+V`, `Ctrl+C`, `Ctrl+X`, `Ctrl+A`, `Shift+Insert`), and drag-and-drop are blocked during unlock/verification (`UNLOCK_LOCK_SCREEN`, Admin PIN verification, App Password gate) while allowing paste during initial PIN setup dialogs.
   - `PinEditText` places `bulkPasteBlockingFilter` **before** `LengthFilter(50)` so multi-character clipboard slices cannot slip past truncation when 49 characters are already entered, while common-prefix/common-suffix diffing keeps IME composing edits, mid-string backspaces, and single-character typing functional up to 50 characters.
   - `AppAccessPinDialog.kt` delegates directly to `PinGate.promptAppPassword` so clipboard protection never diverges across dialogs.
4. **Watchdog & Gesture Integrity:**
   - `KioskApplication` tracks `kioskUiVisible`, refreshes `launcherHeartbeatMs` every 30s (first beat delayed 30s so crash evidence stays intact), and hooks `UncaughtExceptionHandler` to schedule 3-second recovery via `KioskWatchdog.scheduleCrashRetry`.
   - Completing the 10-second hold-to-remove gesture injects `MotionEvent.ACTION_CANCEL` before list mutation so `ItemTouchHelper` exits drag state cleanly without a race condition.
5. **Rich Note XSS & URL Validation (`src/utils/validation.ts`):**
   - `sanitizeRichHtml()` strips comments, `<script>`, `<style>`, `<iframe>`, `<object>`, `<embed>`, `<svg>`, `<math>`, event handlers, and non-`http(s)` `href` schemes (`extractSafeHref` restricts to `http:` / `https:`), permitting only structured formatting tags (`p`, `h1`–`h4`, `ul`/`ol`/`li`, `table`, `input type="checkbox"`, `a rel="noopener noreferrer"`).
   - `browserUrlSchema` permits only `http://` and `https://` in Kiosk Browser; `UpdateManifest.kt` mandates strict `https://` + `sha256` + `sizeBytes`.
6. **App Check / Play Integrity Status:** Firebase App Check and Play Integrity attestation are **not configured** in the current client apps; abuse protection today relies on Cloudflare Turnstile (required in prod for AI prompts unless `ALLOW_UNVERIFIED_AI=1`), Firebase Auth tokens, `firestore.rules`, and `kiosk-release.jks` APK signing verification. See `THIRD_PARTY_LICENSES.md` for dependency license compliance inventory.

---

## §E. Privacy Inventory, Android Permissions & Self-Service Wipe

### E.1 Data Processing Summary (`LegalFooter.tsx` & `server.ts`)
- **Offline Local-First Default:** Kiosk policies, streaks, habits, tasks, goals, and notes operate 100% locally without accounts or network telemetry.
- **Optional Cloud Sync (`ironclaxos`):** Only when a user explicitly signs in (Google Sign-In via Credential Manager / OAuth popup or Email/Password) do `UserAccount`, `UserPrivateProfile`, `DeviceKioskPolicy`, and `SelfImprovementDoc` sync to Firestore.
- **Bot Protection:** Optional Cloudflare Turnstile checks browser integrity tokens when `TURNSTILE_SECRET_KEY` / `VITE_TURNSTILE_SITE_KEY` are configured.
- **Gemini AI Prompting:** Opt-in per click (`Suggest Daily Prompt`); transmits aggregated counts, `whyIStarted`, up to 6 goal titles, and up to 5 note titles only—never full note HTML bodies.
- **User Deletion / Reset:** Users can erase all local browser state via Web Console reset controls (`src/utils/stateReset.ts`), clear Android app data via Admin → **Reset All App Data** (`KioskAppDataResetter.kt`), or delete their Firebase Auth / Firestore documents.

### E.2 Android Manifest Permissions (`AndroidManifest.xml`)

| Permission / Service Binding | Functional Justification |
| :--- | :--- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | HTTPS APK update checks, optional Firebase Auth/Firestore sync |
| `QUERY_ALL_PACKAGES` | Enumerating installed packages for allowlist grid selection, uninstall blocking, and usage reporting |
| `PACKAGE_USAGE_STATS` *(protected)* | App time-limit tracking and daily usage analytics |
| `SYSTEM_ALERT_WINDOW`, `USE_FULL_SCREEN_INTENT` | Lock screen / urge-reset overlay presentation on supported Android versions |
| `REQUEST_INSTALL_PACKAGES` | Handing verified HTTPS / delta-patched release APKs to `PackageInstaller` (`FileProvider` `${applicationId}.updates`) |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `BLUETOOTH*`, `ACCESS_NOTIFICATION_POLICY`, `WRITE_SETTINGS` | In-kiosk Quick Controls panel & trusted Wi-Fi SSID release rules |
| `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `KILL_BACKGROUND_PROCESSES` | Direct-Boot policy restoration, fail-closed schedule flip alarms, admin window expiry, Focus timer + ambient audio (`FocusTimerService`), watchdog recovery |
| `POST_NOTIFICATIONS`, `DISABLE_KEYGUARD` | Focus timer/lock screen status notifications and Android 7.x–8.0 legacy lock flags |
| `BIND_DEVICE_ADMIN` (`KioskDeviceAdminReceiver`) | Device Owner `DevicePolicyManager` enforcement |
| `BIND_ACCESSIBILITY_SERVICE` (`KioskGuardAccessibilityService`) | System-settings / prohibited UI tamper interception |
| `BIND_VPN_SERVICE` (`KioskDnsVpnService`) | Local packet DNS enforcement (Cloudflare Family / CleanBrowsing DNS) without external proxy traffic relay |
| `BIND_NOTIFICATION_LISTENER_SERVICE` (`LockScreenNotificationService`) | Controlled lock-screen notification filtering |

---

## §F. Proprietary Licensing & Third-Party Dependency Compliance

- **Proprietary Codebase (`COPYRIGHT.md`):** All source code, React/TypeScript web simulator/console, native Kotlin/XML Android launcher, visual assets, documentation, and compiled APKs (`com.slopstead.ironclax`) are copyright © 2026 `ogdrinkscoffee`, All Rights Reserved. End users receive a limited non-transferable license solely to use the web app and install the unmodified official signed APK on devices they own or are authorized to administer.
- **Signing Key Governance:** `android-kiosk-launcher/kiosk-release.jks` and `keystore.properties` maintain consistent release signing identity across updates so CI APKs install cleanly over user devices. Never redistribute re-signed builds or alter signing certificates without a formal migration plan.
- **Open-Source Dependency Intake:** All runtime Web/Server (`package.json`) and Android (`build.gradle.kts`) dependencies use permissive MIT/Apache-2.0/ISC licenses (listed in `README.md` §8). New dependencies must avoid copyleft (`GPL`/`AGPL`) license contamination, pin exact ranges via lockfiles, and undergo security/license inspection prior to merge.
