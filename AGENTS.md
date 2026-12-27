# AGENTS.md — Ironclax OS Engineering & Operations Contract

> **Scope:** Authoritative engineering contract for AI coding agents, automated refactorers, and human contributors working on **Ironclax OS** (`ogdrinkscoffee/Ironclax`) across both the Android Device-Owner kiosk launcher (`android-kiosk-launcher/`) and the Web Management Console & APK update server (`src/`, `server.ts`, `scripts/`).
> **Precedence:** Explicit maintainer instructions in the active task override conventions here, except for **Hard Rules (`RULE-01` through `RULE-14`)**, which require a documented architectural/security waiver (`ADR` using `WORKFLOW_AND_TESTING.md` §7) before deviation.
> **Canonical 5-File Suite (Repo Root):**
> - `AGENTS.md` *(this file)* — Engineering rules, edit zones, command contract, Android policy invariants, doc-sync triggers, and Honest Verification Ledger
> - `README.md` — Product overview, prerequisites, quick start, environment variables, scripts, troubleshooting, support, OSS notices, and changelog
> - `SPEC.md` — PRD, system architecture, design system & accessibility invariants, Express API, Firestore schema, and Gemini Daily Prompt spec
> - `SECURITY_AND_COMPLIANCE.md` — Vulnerability disclosure, STRIDE threat model, Firestore security rules & "Dirty Dozen" invariants, crypto/PIN/clipboard hardening, permissions, and licensing
> - `WORKFLOW_AND_TESTING.md` — Contributing workflow, PR/issue checklists, Code of Conduct, testing & audit gates, APK release runbook, session handoff baton, glossary, and ADR template
> **Copyright Notice:** `COPYRIGHT.md` remains at repository root untouched as the legal proprietary license notice.

---

## 1. Repository Baseline & Session Boot Protocol

Do **not** guess project identifiers, Firebase IDs, or commands. Verified repository baselines:

| Parameter | Verified Value | Source of Truth |
| :--- | :--- | :--- |
| Product Name | Ironclax OS (`ogdrinkscoffee/Ironclax`) | `metadata.json`, `COPYRIGHT.md` |
| Current Release | `3.4.3` (`versionCode = 51`) | `package.json`, `android-kiosk-launcher/app/build.gradle.kts`, `src/generated/apkMeta.ts` |
| Default Branch | `main` | `.github/workflows/main.yml` |
| Web Stack | TypeScript 7 (strict) + React 19 + Vite 8 + Tailwind CSS v4 + Express 4 | `package.json`, `tsconfig.json`, `server.ts` |
| Package Manager | `npm` (`package.json`) | `package.json` |
| Android App ID / Namespace | `applicationId = "com.slopstead.ironclax"` · `namespace = "com.kiosk.launcher"` | `android-kiosk-launcher/app/build.gradle.kts` |
| Android SDK / Toolchain | Kotlin `2.0.21` · AGP `8.7.2` · Gradle `8.11.1` · JDK `17` · `minSdk = 24` · `targetSdk = 36` · `compileSdk = 36` | `android-kiosk-launcher/build.gradle.kts`, `app/build.gradle.kts`, `gradle-wrapper.properties` |
| Firebase Project | `ironclaxos` (project number `948948664666`) | `firebase-applet-config.json`, `cloud_config.xml` |
| Firestore Database ID | `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` *(never `(default)`)* | `firebase-applet-config.json`, `src/firebase.ts`, `cloud_config.xml` |
| Update Feed Origin | `https://ironclax-os.freecode.page` (overridable via `UPDATE_FEED_BASE_URL`) | `scripts/apk-meta.mjs`, `src/utils/updateFeed.ts` |

### 1.1 Session-Start Loading Order
1. Read **`AGENTS.md`** completely (`RULE-01..14`, edit zones, Android policy decisions, command contract, doc-sync triggers).
2. Read the live session handoff baton in `WORKFLOW_AND_TESTING.md` §6 before planning edits.
3. Load task-relevant sections on demand:
   - Requirements, UI/accessibility design invariants, Express API, Firestore schema, or Gemini prompt → `SPEC.md`
   - Threat boundaries, Firestore rules / Dirty Dozen payloads, Keystore/PIN/clipboard hardening, permissions, or licensing → `SECURITY_AND_COMPLIANCE.md`
   - Testing commands, CI release flow, rollback runbook, glossary, or ADRs → `WORKFLOW_AND_TESTING.md`
   - Env vars, local startup, or script catalog → `README.md`
4. **Secret Hygiene:** Never read, print, or commit `.env`, `*.jks` passwords in logs, service-account JSONs, or real user credentials. Treat ignore files (`.gitignore`, `.claudeignore`, `.geminiignore`) as convenience filters, never as security boundaries.
5. **Mandatory Session Boot Check:** Confirm target subsystem (`Web Console / Express`, `Android Launcher`, `Firestore Rules / Scripts`, or `Docs`), available verification tools in the current environment, and mark unavailable toolchains (such as Android Gradle/SDK in web-only sandboxes) `Unverified` in the final ledger.
6. **Two-Strike Stop-Loss:** After **2 failed attempts** on the same check or fix, stop patching and diagnose root cause before trying a third change.

---

## 2. Hard Non-Negotiable Rules (`RULE-01` through `RULE-14`)

Violating any rule below is a merge blocker regardless of whether tests appear green.

| Rule ID | Mandate | Enforcement Basis |
| :--- | :--- | :--- |
| `RULE-01` | **Zero Silent Failures:** No empty `catch {}`, no swallowed errors (`.catch(() => {})`), and no silent default returns masking I/O, parsing, crypto, or auth failures. On Kotlin critical boundaries, propagate typed results or log allowlisted tags to `DiagnosticRingBuffer`. | `scripts/silent-catch-audit.mjs` + Review |
| `RULE-02` | **Zero Dynamic Code Execution:** Never introduce `eval()`, `new Function()`, dynamic `import()` of untrusted strings, `exec` with interpolated shells, or raw HTML injection without allowlist sanitization (`sanitizeRichHtml`). | `src/utils/validation.ts` + `SECURITY_AND_COMPLIANCE.md` |
| `RULE-03` | **Zero Fake Mocks in Live Code:** Never ship hardcoded stub success responses, auth/PIN bypasses, or fake Device Owner grants in production code paths. Test doubles live strictly in `*.test.ts` / `android-kiosk-launcher/app/src/test/`. | Review + Build Guard |
| `RULE-04` | **Atomic Persistent Writes:** Mutating persistent files, backups, offline manifests, or APK update artifacts must write to a temp file, flush/sync, validate checksums, and atomically rename (`AtomicFileStore.kt` on Android; staged writes in `scripts/`). | `AtomicFileStore.kt` + Review |
| `RULE-05` | **Explicit Timeouts & Bounded Retries:** HTTP, Gemini AI (`15_000 ms` abort signal in `server.ts`), Turnstile, and Android update/sync network calls (`UpdateHttpClient.kt`, `KioskHealthWorker`) must enforce timeouts and cancellation handles. | `SPEC.md` §4 & §6 |
| `RULE-06` | **Deterministic Disposal & Teardown:** Release timers, WebUSB ADB transports, React listeners/focus traps (`useDialogFocusTrap`), abort signals, Android foreground services/receivers, and `MediaPlayer`/audio resources across success, error, and cancel paths. | Soak Tests + Review |
| `RULE-07` | **Strict Input, HTML, URL & Archive Validation:** Treat all client payloads, Firestore documents, update manifests, ICXD delta patches, URLs (`http://`/`https://` only for browser, strict `https://` for APK feed), and rich-note HTML as untrusted. Enforce Zod schemas (`src/utils/validation.ts`), `firestore.rules`, and `ICXD` bounds checks (`scripts/apk-delta.mjs` & `DeltaPatcher.kt`). | `SECURITY_AND_COMPLIANCE.md` |
| `RULE-08` | **Strict Layering & Identity Separation:** Keep pure domain logic (`src/utils/`, Android `admin/`, `schedule/`, `recovery/`) free of UI coupling. Never mix Web `appId` with Android `applicationId` (`com.slopstead.ironclax`), never use the `(default)` Firestore database instead of the named DB, and purge any retired project IDs. | `SPEC.md` §2 |
| `RULE-09` | **Fail Closed on Security, Schedule & Integrity:** Failed PINs trigger lockouts (`5` attempts -> `60s`), unreadable/empty active kiosk schedules stay locked (`KioskSchedule.kt`), missing/HTTP/unverified `sha256` updates reject as "no update" (`UpdateManifest.kt`), and unrecognized Firestore keys are denied (`firestore.rules`). | `AGENTS.md` §6 + `SECURITY_AND_COMPLIANCE.md` |
| `RULE-10` | **Zero Unrequested Scope Creep:** Keep diffs tightly scoped to the task. Never delete/skip tests (`.skip`, `@Ignore`), weaken `tsconfig.json` `strict: true`, or alter unrelated subsystems. | Diff Audit |
| `RULE-11` | **No Secrets or PII in Code/Logs:** Keep `GEMINI_API_KEY`, `COOLDOWN_HMAC_SECRET`, `TURNSTILE_SECRET_KEY`, and keystore passwords out of client bundles, git commits, and logs (`src/utils/safeLog.ts`). Never send full rich-note bodies to `/api/notes/daily-prompt`. | `SECURITY_AND_COMPLIANCE.md` |
| `RULE-12` | **Doc-Sync Is Part of Done:** Behavioral, API, schema, Android policy, UI/design, or CI workflow changes must update impacted docs per §8 in the same change set. | PR Gate |
| `RULE-13` | **Honest Verification Ledger:** Never claim TypeScript, Node tests, ESLint, Gradle, Robolectric, or `apksigner` passed unless executed on the current revision with exit code `0`. Mark unrun checks `Unverified` with exact commands. | §10 Ledger |
| `RULE-14` | **Zero-CLS & Accessibility UI Contract:** Reserve dialog/chart/banner layout space up front, honor `prefers-reduced-motion` and `prefers-reduced-transparency`, enforce WCAG AA (`>= 4.5:1`) contrast, keep `>= 48dp` Android touch targets, and never hide the Android navigation bar. | `SPEC.md` §3 |

---

## 3. Repository Navigation Map & Edit Zones

```text
Ironclax/
├── AGENTS.md                        # Engineering contract, Android policy invariants & verification ledger
├── README.md                        # Setup, env vars, scripts, support, OSS notices & changelog
├── SPEC.md                          # PRD, architecture, design system, Express API, Firestore & Gemini specs
├── SECURITY_AND_COMPLIANCE.md       # Disclosure, STRIDE, Firestore rules, Dirty Dozen, crypto/PIN/clipboard & license policy
├── WORKFLOW_AND_TESTING.md          # Contributing, templates, CoC, tests, APK release CI/runbook, baton, glossary & ADRs
├── COPYRIGHT.md                     # Proprietary copyright notice (keep untouched)
├── package.json / server.ts         # Node 20+ / Express 4 API + Vite SPA dev/prod server (port 3000)
├── firebase-applet-config.json      # Client Firebase binding (project ironclaxos + named Firestore DB)
├── firebase-blueprint.json          # Canonical Firestore collection schemas
├── firestore.rules                  # Production Firestore security rules (fail-closed)
├── firestore.rules.test.ts          # "Dirty Dozen" adversarial payload rule verification suite
├── src/
│   ├── features/                    # Feature controllers: auth, cloud-sync, kiosk-policy, self-improvement
│   ├── components/                  # React 19 UI components, WebUSB ADB view, RichNotesEditor, LegalFooter
│   ├── shared/                      # API helpers (problemDetails.ts), dialog focus trap hooks
│   ├── utils/                       # Pure engines & Zod schemas + *.test.ts suites
│   ├── i18n/                        # 7-language Web translations (en, ar, es, de, fr, it, ru)
│   └── generated/apkMeta.ts         # Auto-generated by scripts/apk-meta.mjs (DO NOT HAND-EDIT)
├── public/downloads/
│   ├── IronclaxOS.apk               # Published signed release APK (managed via build-apk.sh / CI)
│   └── latest.json                  # Auto-generated HTTPS update manifest (DO NOT HAND-EDIT)
├── scripts/                         # apk-meta.mjs, apk-delta.mjs, apk-size-audit.mjs, silent-catch-audit.mjs, etc.
├── .github/workflows/main.yml       # Signed APK release CI, delta patcher, GitHub Release & feed publisher
└── android-kiosk-launcher/          # Native Kotlin/XML Android 7–16 (API 24–36) Device-Owner launcher
    ├── build-apk.sh                 # Local release build + size audit + apk-meta regeneration
    ├── kiosk-release.jks            # Committed release keystore (preserves upgrade signature continuity)
    └── app/src/
        ├── main/kotlin/com/kiosk/launcher/   # admin/, data/, diagnostics/, receiver/, recovery/, schedule/, selfimprovement/, service/, sync/, ui/, update/, usage/, widget/
        ├── main/res/                         # EN/AR strings (760 keys), Material 3 & API 36 layouts, cloud_config.xml
        └── test/                             # JUnit 4 + Robolectric SDK 35 unit tests
```

| Zone / Path | Policy | Engineering Rules |
| :--- | :--- | :--- |
| `src/utils/` & `src/shared/` | Editable | Pure logic, Zod validation, hashing, update feed helpers. Co-locate deterministic `*.test.ts` unit tests. |
| `src/features/` & `src/components/` | Editable | React 19 UI & feature hooks. Obey `SPEC.md` §3 design/a11y/reduced-motion/focus-trap rules. |
| `server.ts` | Editable | Server-side Express proxy (`GEMINI_API_KEY`, Turnstile, HMAC cooldown, `latest.json`). Never use `firebase-admin`. |
| `firestore.rules` & `firebase-blueprint.json` | Restricted | Update together; verify with `npx eslint firestore.rules` and `npx tsx --test firestore.rules.test.ts`. |
| `android-kiosk-launcher/` | Restricted | Preserve §6 Android Policy Decisions, Keystore AES-256-GCM encryption, and EN/AR 760-string parity. |
| `src/generated/apkMeta.ts` & `public/downloads/latest.json` | Generated | Never hand-edit. Always regenerate with `npm run apk:meta`. |
| `.github/workflows/main.yml` | Restricted | Maintain `paths-ignore` + `[skip ci]` loop prevention and `apksigner` / `apk-meta.mjs` checks. |
| `COPYRIGHT.md` | Locked | Do not alter proprietary ownership/contact terms without explicit maintainer direction. |

---

## 4. Build, Test, Lint & Verification Command Contract

Run Web/Node commands from repository root (`./`), and Android Gradle commands from `android-kiosk-launcher/`.

| Logical Action | Exact Command | Scope / Target | Status Requirement |
| :--- | :--- | :--- | :--- |
| Install Web deps | `npm install` *(or `npm ci` in CI)* | `package.json` | Fresh checkout or dep change |
| Sync APK metadata | `npm run apk:meta` | Updates `src/generated/apkMeta.ts` & `public/downloads/latest.json` | Whenever `IronclaxOS.apk` or `build.gradle.kts` changes |
| Verify APK metadata | `npm run apk:check` *(also runs as `prebuild`)* | Checks `build.gradle.kts`, `apkMeta.ts`, `latest.json`, APK | Before every Web build |
| Typecheck (Web + Server + Rules Test) | `npm run lint` (`tsc --noEmit`) | `src/`, `vite.config.ts`, `server.ts`, `firestore.rules.test.ts` | Every Web/TS edit |
| Web Unit Tests | `npm test` (`tsx --test src/utils/*.test.ts`) | Pure TS/Node suites (`108` tests verified) | Every Web/util/validation edit |
| Dirty Dozen Rules Test | `npm run test:rules` (`tsx --test firestore.rules.test.ts`) | Pure-Node adversarial invariant suite *(not Firestore Emulator)* | Any `firestore.rules` / schema edit |
| Firestore Rules Lint | `npm run lint:rules` (`eslint firestore.rules`) | `@firebase/eslint-plugin-security-rules` | Any `firestore.rules` edit |
| Production Web Build | `npm run build` (`vite build --base=./`) | Runs `prebuild` + writes `dist/` | Any Web/UI/Vite config edit |
| Dev / Prod Server | `npm run dev` / `npm start` | Express + Vite on `0.0.0.0:3000` | Server/runtime verification |
| Delta Patch Tests | `npm run test:delta` (`node scripts/apk-delta.test.mjs`) | ICXD v1 binary patch round-trip & fuzz limits | Any `scripts/apk-delta.mjs` edit |
| Kotlin Silent-Catch Audit | `npm run audit:catch` (`node scripts/silent-catch-audit.mjs`) | Scans Kotlin sources & 16 hardened files | Any Kotlin error-handling change |
| APK Size & Asset Audit | `npm run audit:apk-size` (`node scripts/apk-size-audit.mjs`) | Checks ZIP directory + `offline_payload_manifest.json` + 35–75 MB envelope | Release APK verification |
| Android Release APK | `cd android-kiosk-launcher && ./build-apk.sh` *(Gradle `8.11.1`)* | Signed release APK (`kiosk-release.jks`) | Any Android release change |
| Android Unit Tests | `cd android-kiosk-launcher && gradle testDebugUnitTest` | JUnit 4 + Robolectric (SDK 35) tests | Any Android Kotlin/res edit |

### 4.1 Execution & Tool Safety Rules
- Never mask failing commands with `|| true` or discard stderr blindly; inspect actual exit codes.
- Never start long-running dev servers inside blocking automation scripts; use bounded requests or managed server restarts.
- Never run `git push --force`, `git reset --hard`, or edit `kiosk-release.jks` without explicit maintainer approval.

---

## 5. Forbidden Patterns vs. Required Patterns (TS & Kotlin)

### 5.1 Swallowed Exceptions (`RULE-01`)
```ts
// FORBIDDEN: hides corrupt JSON or storage failures
try {
  return JSON.parse(raw);
} catch {
  return {};
}

// REQUIRED: validate with Zod/fallback explicitly or return RFC 9457 Problem Details
const parsed = verifyPinRequestSchema.safeParse(req.body ?? {});
if (!parsed.success) {
  sendProblem(req, res, { status: 400, title: 'Validation Failed', detail: 'Invalid PIN payload.', code: 'invalid_pin_payload' });
  return;
}
```
```kotlin
// FORBIDDEN: silent empty catch on persistence or policy paths
try { prefs.edit().putString(k, v).apply() } catch (_: Exception) {}

// REQUIRED: record structured diagnostic tag or return AppResult failure
DiagnosticRingBuffer.record(tag = "SecurePrefCipher", message = "decrypt_failed", error = err)
```

### 5.2 Dynamic Code, Untrusted HTML & Feed URLs (`RULE-02`, `RULE-07`, `RULE-09`)
- **Rich Notes HTML:** Never insert raw user HTML into DOM; always sanitize through `sanitizeRichHtml()` (`src/utils/validation.ts`), stripping `<script>`, `<svg>`, `<iframe`, event handlers, and non-`http(s)` `href` URLs.
- **In-App Updates:** `UpdateManifest.kt` must reject any feed lacking `sha256`, `sizeBytes`, or an `https://` `apkUrl`. Never accept `http://` update URLs.

### 5.3 Timeouts & Cleanup (`RULE-05`, `RULE-06`)
- Always wire `AbortController` + `clearTimeout` in `finally` on Gemini/Turnstile HTTP calls (`server.ts`).
- Always register cleanup callbacks in React hooks (`useDialogFocusTrap`, WebUSB teardown) and Android services/receivers.

---

## 6. Android Enterprise Policy & Runtime Decisions (Ironclax-Specific)

These design decisions govern `android-kiosk-launcher/` and **must never be regressed**:

1. **Lock Task Features Derived From Toggles (`admin/LockTaskFeatures.kt`):**
   - Never revert to `LOCK_TASK_FEATURE_NONE`. Android documents it as disabling system info, notifications, Home button, Recents, power menu, and keyguard simultaneously, overriding every Admin toggle.
   - `LOCK_TASK_FEATURE_HOME` is **always kept enabled**; inside Lock Task mode, Home returns only to Ironclax OS (the default launcher).
2. **Keyguard Password Truthfulness:**
   - Android returns `false` from `DevicePolicyManager.setKeyguardDisabled()` whenever the device already has a lock screen PIN/password. The toggle is respected, the system keyguard still wins, and diagnostics report it honestly as **not applied** rather than claiming success.
3. **Never Hide the Navigation Bar:**
   - Under Lock Task mode, SystemUI's navigation bar *is* the Home affordance. Hiding it reproduces the dead-Home failure of `LOCK_TASK_FEATURE_NONE`.
   - Only the status bar follows its Admin toggle. `KioskLauncherActivity.onNewIntent` cancels single-app/browser auto-launch so a Home press always lands on the launcher grid instead of bouncing immediately back into the pinned app. Do **not** add an in-app "Home" tile to the grid (launching the already-foreground activity is a no-op).
4. **Single Foreground Trigger for Custom Lock Screen (`LockScreenController`):**
   - `KioskLauncherActivity` calls `LockScreenController.onKioskVisible()` from `onResume` / `onWindowFocusChanged` (foreground start).
   - `ACTION_SCREEN_OFF` (registered `RECEIVER_EXPORTED` because Android may drop system protected broadcasts to `NOT_EXPORTED` receivers) and display-off `onStop` / `BootCompletedReceiver` only record `lockScreenPending`.
   - **Never** launch `KioskLockScreenActivity` directly from a background `BroadcastReceiver` (Android 10+ may silently drop background activity starts).
5. **Opt-In + Home Ownership Gate (`admin/PolicyGate.kt` & `KioskActivation`):**
   - `applyPolicy()` enforces kiosk restrictions **only when** both `kiosk_enabled` is true **and** Android resolves `HOME` to `com.slopstead.ironclax`.
   - As soon as `kiosk_enabled` turns off or another launcher owns `HOME`, `PolicyGate` releases restrictions, uninstall blocks, lock-task packages, and suspended browsers immediately—re-deriving lock task features from toggles rather than resetting to `LOCK_TASK_FEATURE_NONE`.
   - When `HOME` does not resolve to Ironclax, the device is left untouched so a device-owner install cannot trap a device that never opted in.
   - `KioskActivation.resolve` runs once on upgrades predating `kiosk_enabled` (recorded choice → `1.3.1` `home_launcher_declined` → existing `HOME` ownership).
6. **Per-Package Uninstall Blocking & In-App Device-Owner Handover:**
   - Uninstall blocking (`setUninstallBlocked`) runs on a background worker, never blocks removal of `com.slopstead.ironclax` itself, and tracks blocked packages in `uninstall_blocked_packages`. A one-time full package sweep (`uninstall_release_swept`) clears legacy leftovers; subsequent release passes touch only recorded packages.
   - Admin's **Remove device ownership** synchronously releases policies and uninstall blocks, clears Home pins and lock-task packages, then invokes `clearDeviceOwnerApp` + removes admin so the app can uninstall cleanly without `adb` or factory reset. Any refusal by Android is reported as a failure.
7. **Self-Restoring Watchdog (`recovery/RecoveryPolicy.kt`, `KioskWatchdog`, `KioskApplication`):**
   - `RecoveryPolicy.kt` (unit-tested) restores the launcher **only** when a kiosk UI screen was in front (`kioskUiVisible`) and the process stopped refreshing its 30-second heartbeat (`launcherHeartbeatMs`).
   - It never interrupts paused states (an allowed kiosk app in front, lock screen, dark screen, admin window, or APK update installer), and never fights when kiosk mode is off or another launcher owns `HOME`.
   - `KioskApplication` writes both `kioskUiVisible` and `launcherHeartbeatMs` to `kiosk_prefs` so they survive process death; the first heartbeat is intentionally delayed 30s so a watchdog-restarted process cannot overwrite crash evidence. An `UncaughtExceptionHandler` records crashes and arms a 3-second recovery retry (`KioskWatchdog.scheduleCrashRetry`). Recovery is the sole receiver-initiated activity start (Device Owners are exempt from background launch restrictions).
8. **Fail-Closed Scheduled Kiosk Mode (`schedule/KioskSchedule.kt`, `ScheduleAlarm`, `ScheduleReceiver`):**
   - Windows are day-masked wall-clock ranges evaluated in the device's local timezone (handling midnight crossings and DST transitions) by walking real minutes (`ScheduleAlarm`).
   - Enabled schedules that are unreadable or have zero windows count as **kiosk time** (fail closed). Outside kiosk hours `PolicyGate` releases restrictions while keeping `kiosk_enabled` recorded, and `enterLockTask` exits lock task on resume. Separate weekday/weekend allowlists seed from the legacy single list on first enable.
9. **Timed Admin Unlock Window (`admin/AdminWindowExpiry.kt`, `receiver/AdminWindowReceiver.kt`):**
   - Configurable `adminUnlockMinutes` deadline is armed from `applyPolicy()` via alarm so expiry closes the window even while the admin is in Android System Settings. `AdminWindowReceiver` starts no activity; the next Home press re-enters lock task.
10. **Firebase Auth, Package Identity & Signing Continuity:**
    - Never use deprecated `GoogleSignInClient` (removed Aug 26, 2026); use **AndroidX Credential Manager** + `GoogleAuthProvider` passing Web OAuth Client ID (`client_type: 3`) via `setServerClientId()`, `.setFilterByAuthorizedAccounts(false)` on first sign-in, and `Activity` context on Android 16.
    - Release signing uses committed `kiosk-release.jks` (`keystore.properties`) intentionally so CI and local builds install cleanly over existing user installs. Inspect v2/v3 APK signatures via `apksigner verify --print-certs`, not legacy `keytool -jarfile`.

---

## 7. Error Handling & Boundary Policy

- **Express API Errors (`src/shared/api/problemDetails.ts`):** All JSON endpoints return RFC 9457 `application/problem+json` payloads (`type`, `title`, `status`, `detail`, `instance`, `code`) without leaking stack traces, filesystem paths, or raw upstream API keys.
- **Boundary Decision Tree:**
  - Auth/PIN/Cooldown/Firestore rules/Update signature/APK patch bounds failure → **Fail Closed** (deny, lock out if brute-forced, discard temp output).
  - Optional cloud telemetry/Firebase when signed out/Gemini unconfigured → **Fail Degraded** (100% local offline operation remains functional; return `503 ai_not_configured` only on explicit AI prompt click).

---

## 8. Doc-Sync Triggers Matrix (5-File Suite)

| Change Type | Mandatory Documents to Update |
| :--- | :--- |
| Product requirements, UI/design tokens, accessibility rules, Web/Android architecture, Express routes, Firestore schema, or Gemini prompt | `SPEC.md` (+ `README.md` if setup/env/user-visible changed) |
| Threat model, Firestore rules, Dirty Dozen payloads, Keystore/PIN/clipboard hardening, manifest permissions, or license/OSS deps | `SECURITY_AND_COMPLIANCE.md` (+ `README.md` §8/§9 if deps or security release changed) |
| Test suites, lint/audit gates, CI `.github/workflows/main.yml`, APK build/signing/delta scripts, session handoff, or ADRs | `WORKFLOW_AND_TESTING.md` |
| Scripts, Node/Android prerequisites, `.env.example`, support channels, or changelog | `README.md` (+ `AGENTS.md` if command contract changed) |
| Hard rules (`RULE-01..14`), edit zones, Android policy invariants, or doc-sync rules | `AGENTS.md` |

---

## 9. Multi-Lens Self-Review & Definition of Done

Before finishing non-trivial work, inspect diffs independently across 5 lenses:
1. **Correctness & Edge Cases:** DST/midnight schedule flips, 4–50 char PIN boundaries, IME composing input vs bulk paste, `ACTION_CANCEL` gesture completion, offline/unconfigured Firebase fallback.
2. **Security & Privacy:** Fail-closed `firestore.rules`, HMAC cooldown tokens, Turnstile + rate limits, Keystore AES-256-GCM, `https://` + `sha256` APK update validation, no PII/secrets in logs or Gemini context.
3. **Architecture & Policy Compliance:** Android §6 invariants preserved (`LOCK_TASK_FEATURE_HOME`, nav bar visible, foreground lock trigger, `PolicyGate`, fail-closed schedules, Credential Manager), named Firestore DB used everywhere.
4. **Resilience, Performance & UX:** `prefers-reduced-motion` / `prefers-reduced-transparency`, WCAG AA `>= 4.5:1` dynamic accent ink, `>= 48dp` targets, 200% font scaling, EN/AR parity (`760/760`), zero layout shift.
5. **Testability & Honesty:** Unit/rule tests passing on current state; unrun native/signing checks honestly marked `Unverified`.

---

## 10. Verification Workflow & Mandatory `Unverified` Ledger

Execute checks in order and report exact results using this template (never claim *"Everything works"* without actual commands and exit codes):

```markdown
### Verification Ledger

| Check | Exact Command / Procedure | Status | Evidence / Reason & Prerequisite |
| :--- | :--- | :--- | :--- |
| APK Metadata Parity | `npm run apk:check` | `Verified (Pass)` / `Failed` / `Unverified` | Exit code + output |
| Typecheck | `npm run lint` | `Verified (Pass)` / `Failed` / `Unverified` | Exit code (`tsc --noEmit`) |
| Web Unit Tests | `npm test` | `Verified (Pass)` / `Failed` / `Unverified` | `X passed, 0 failed` |
| Firestore Rules Lint | `npx eslint firestore.rules` | `Verified (Pass)` / `Failed` / `Unverified` | Exit code |
| Dirty Dozen Rule Suite | `npx tsx --test firestore.rules.test.ts` | `Verified (Pass)` / `Failed` / `Unverified` | Pass/fail count |
| Production Web Build | `npm run build` | `Verified (Pass)` / `Failed` / `Unverified` | `dist/` artifact |
| Delta Patch Tests | `node scripts/apk-delta.test.mjs` | `Verified (Pass)` / `Failed` / `Unverified` | Pass/fail count |
| Kotlin Catch Audit | `node scripts/silent-catch-audit.mjs` | `Verified (Pass)` / `Failed` / `Unverified` | Scanned files summary |
| Android Unit Tests | `cd android-kiosk-launcher && gradle testDebugUnitTest` | `Unverified` *(if no Android SDK/Gradle)* | Run in Android Studio or CI |
| Signed APK + Signature | `cd android-kiosk-launcher && ./build-apk.sh && apksigner verify --print-certs ...` | `Unverified` *(if no Android SDK)* | Run locally or in `.github/workflows/main.yml` |
```

---

## 11. Ambiguity & Escalation Protocol

Pause and ask before proceeding when: (1) two specifications or Android policies conflict, (2) a task asks to weaken Device-Owner lockdown guarantees, keyguard/lock-task invariants, or `firestore.rules`, (3) keystore/signing credentials or production Firebase projects would be changed, or (4) an audit uncovers a critical pre-existing vulnerability outside scope. When ambiguity is low-risk and reversible, choose the safest **fail-closed** default and document the assumption in the handoff baton (`WORKFLOW_AND_TESTING.md` §6).
