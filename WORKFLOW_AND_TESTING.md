# WORKFLOW_AND_TESTING.md — Contributing, Testing, Release Runbook & Handoff

> **Scope:** Contributor workflow, Code of Conduct, Web & Android testing/audit strategy, CI/CD signed APK release & rollback runbook, live session handoff baton, canonical glossary, and ADR template for **Ironclax OS**.
> **Companion Docs:** [Engineering Contract (`AGENTS.md`)](AGENTS.md) · [Setup & Scripts (`README.md`)](README.md) · [System & UI Spec (`SPEC.md`)](SPEC.md) · [Security & Compliance (`SECURITY_AND_COMPLIANCE.md`)](SECURITY_AND_COMPLIANCE.md) · [Copyright (`COPYRIGHT.md`)](COPYRIGHT.md)

---

## 1. Contributing Workflow & Pull Request Checklist

1. **Scope & Layering:** Read `AGENTS.md` before modifying code. Keep pure rules in `src/utils/` (Web) and `admin/`/`schedule/`/`recovery/` (Android) decoupled from UI views.
2. **Branch & Commit Hygiene:** Integrate changes cleanly onto `main`. Remember `.github/workflows/main.yml` ignores commits touching only APK output paths and uses `[skip ci]` on bot publish commits to prevent infinite CI loops.
3. **Never Bypass Gates:** Do not commit `.env`, signing secrets, or failing `.skip` / `@Ignore` tests. Never hand-edit generated files (`src/generated/apkMeta.ts`, `public/downloads/latest.json`).

### Pre-Merge PR Checklist
- [ ] Diff obeys `RULE-01..14` and Android policy invariants (`AGENTS.md` §2 & §6)
- [ ] `npm run apk:check`, `npm run lint`, `npm test`, `npm run build` executed cleanly
- [ ] Any `firestore.rules` or `firebase-blueprint.json` edits verified with `npx eslint firestore.rules` and `npx tsx --test firestore.rules.test.ts`
- [ ] Any Android `strings.xml` edits verified for EN/AR key and format-specifier parity (`values/` vs `values-ar/`)
- [ ] Impacted documentation updated per `AGENTS.md` §8 Doc-Sync Matrix
- [ ] Honest Verification Ledger attached (marking unrun checks `Unverified` with exact commands)

---

## 2. Code of Conduct

Contributors and reviewers agree to maintain constructive, security-conscious engineering collaboration: focus feedback on technical correctness and user safety, keep security vulnerability details confidential until remediated (`omarelgeneady85@gmail.com`), and uphold inclusive accessibility standards across RTL/LTR locales and assistive technologies. Code of Conduct concerns may be escalated directly to `omarelgeneady85@gmail.com`.

---

## 3. Testing Strategy & Automated Audit Gates

### 3.1 Web & Server Verification (`npm` / `tsx`)
- **TypeScript Strict Check:** `npm run lint` (`tsc --noEmit` with `strict: true`).
- **Node Unit & Security Validation Suite (`npm test` → `tsx --test src/utils/*.test.ts`):**
  Covers pure engines, schemas, cryptography, and server helpers:
  - `pinHash.test.ts` — Salted SHA-256 parity with Kotlin `PinHash.kt`
  - `securityValidation.test.ts` — `sanitizeRichHtml`, `browserUrlSchema`, `adminPinValueSchema` (`4..50` char boundaries), `verifyPinRequestSchema`, cooldown schemas, daily prompt schemas
  - `kioskEngine.test.ts` & `growthEngines.test.ts` & `selfImprovementEngine.test.ts` — Policy state transitions, mindful pause, streaks, habits, tasks, goals, slip reflections
  - `cloudSyncEngine.test.ts` — Snapshot normalization & offline resilience
  - `updateFeed.test.ts` & `apkReleaseInfo.test.ts` — Strict HTTPS origin & manifest generation
  - `turnstile.test.ts` & `infraHardening.test.ts` — Turnstile challenge & sliding-window rate limiter / daily quota checks
  - `animatedCountUp.test.ts`, `buttonStyle.test.ts`, `popoverPosition.test.ts`, `powerMode.test.ts`, `qrCode.test.ts`, `skeletonDelay.test.ts`, `stateReset.test.ts`, `usageAnalytics.test.ts`
- **Firestore Security Rules Gate:**
  - `npx eslint firestore.rules` (`@firebase/eslint-plugin-security-rules`)
  - `npx tsx --test firestore.rules.test.ts` (asserts all 12 "Dirty Dozen" adversarial payloads evaluate to `PERMISSION_DENIED`)
- **Binary Delta Patch Suite:**
  - `node scripts/apk-delta.test.mjs` — Tests `ICXD` v1 creation, bit-for-bit patch application, corrupt header/EOF rejection, and copy/literal bounds enforcement.
- **APK Metadata & Size/Catch Audits:**
  - `npm run apk:check` (`node scripts/apk-meta.mjs --check`)
  - `node scripts/silent-catch-audit.mjs` — Scans all Kotlin files for empty `catch {}` blocks and verifies the 16 hardened boundary files (`AppResult.kt`, `DiagnosticRingBuffer.kt`, `AtomicFileStore.kt`, `SecurePrefCipher.kt`, `UpdateManager.kt`, `DeltaPatcher`, `CloudSyncManager.kt`, etc.).
  - `node scripts/apk-size-audit.mjs public/downloads/IronclaxOS.apk` — Parses ZIP Central Directory for duplicates, verifies `assets/offline_payload_manifest.json` SHA-256 integrity, and checks the `35–75 MB` target envelope (pass `--warn-only` for slim builds lacking offline `.wav` ambient packs).

### 3.2 Android Unit Tests & Robolectric Mandate
- **Location:** `android-kiosk-launcher/app/src/test/` (covers `admin/`, `data/`, `diagnostics/`, `recovery/`, `schedule/`, `selfimprovement/`, `service/`, `sync/`, `ui/`, `update/`, `usage/`).
- **Mandatory Robolectric Rule (`AGENTS.md`):**
  > Any Android unit test touching `org.json` **or** `Build.VERSION.SDK_INT` **must** run under `@RunWith(RobolectricTestRunner::class)` with `@Config(sdk = [35])`. In plain JVM tests, `SDK_INT` is `0` and `org.json` throws unimplemented stubs or silently misbehaves.
- `app/build.gradle.kts` enables `testOptions { unitTests.isIncludeAndroidResources = true }` so Robolectric can resolve layouts, strings, and `PinEditText` XML attributes.
- **Run Locally / CI:**
  ```bash
  cd android-kiosk-launcher
  gradle testDebugUnitTest
  ```

---

## 4. Signed APK Release CI & Rollback Runbook

### 4.1 GitHub Actions Pipeline (`.github/workflows/main.yml`)
Triggered on pushes to `main` (ignoring APK/feed auto-commit paths) or manual `workflow_dispatch`:
1. **Strict Monotonic `versionCode` Check/Bump:** Compares `versionCode` in `android-kiosk-launcher/app/build.gradle.kts` against `public/downloads/latest.json` and auto-bumps `versionCode` if needed so updates always advance forward.
2. **Toolchain Setup:** JDK `17` (`temurin`), Android SDK (`platform-tools`, `platforms;android-36`, `build-tools;36.0.0`), Gradle `8.11.1`.
3. **Signed Release Build:** Runs `gradle assembleRelease` using committed `kiosk-release.jks` (`keystore.properties`) so newly released APKs install cleanly over existing user devices.
4. **Embedded Version & Signature Verification:**
   - `node scripts/apk-meta.mjs --check --apk android-kiosk-launcher/app/build/outputs/apk/release/app-release.apk`
   - `$ANDROID_HOME/build-tools/36.0.0/apksigner verify --print-certs ...`
   - Re-checks `versionCode > published`.
5. **Metadata & Feed Publication:** Stages the previously committed `public/downloads/IronclaxOS.apk` before overwriting it so `N-1 -> N` always has a local delta base, copies `app-release.apk` to `public/downloads/IronclaxOS.apk`, runs `node scripts/apk-meta.mjs` (writes `src/generated/apkMeta.ts` and `public/downloads/latest.json`), and validates parity with `node scripts/apk-meta.mjs --check`.
6. **Binary Delta Patch Generation:** Checks `latest.json` across recent non-draft GitHub Releases (never skipping older builds that share the same `versionName`), queues up to `5` distinct prior `versionCode` APKs (including the staged `N-1` build), invokes `node scripts/apk-delta.mjs release-patches`, discards patches `>= 80%` of full APK size, round-trip verifies SHA-256 reconstruction, and writes `patches[]` descriptors into `latest.json`.
7. **GitHub Release & Repo Sync:** Uploads workflow artifact `Ironclax OS-release-apk`, publishes immutable per-build GitHub Release `v<version>-b<versionCode>` marked `--latest` with `IronclaxOS.apk`, `latest.json`, and `*.patch` assets (so `/releases/latest/download/latest.json` always resolves to the newest build without clobbering older bases), then commits updated artifacts to `main` with `[skip ci]`.

### 4.2 Local Signed Release Build (`android-kiosk-launcher/build-apk.sh`)
```bash
cd android-kiosk-launcher
./build-apk.sh
```
Executes `assembleRelease`, copies `app-release.apk` → `../public/downloads/IronclaxOS.apk`, runs `apk-size-audit.mjs`, and updates `src/generated/apkMeta.ts` + `public/downloads/latest.json`.

### 4.3 Rollback Strategy
Because Android `PackageInstaller` rejects downgrades to a lower `versionCode`:
1. Revert the regression commit(s) on `main`.
2. **Never lower `versionCode`** below the currently published `latest.json` `versionCode`; bump `versionCode` forward (`+1`) in `android-kiosk-launcher/app/build.gradle.kts` and update `versionName` accordingly.
3. Run `.github/workflows/main.yml` (or `./build-apk.sh`) signed with `kiosk-release.jks` so `latest.json` publishes the clean higher-`versionCode` APK.
4. For Web/Express-only regressions, revert on `main`, confirm `npm run apk:check && npm run lint && npm test && npm run build`, and redeploy `server.ts` + `dist/`.

---

## 5. Canonical Ironclax Glossary

| Term | Definition |
| :--- | :--- |
| **Device Owner** | Android Enterprise administrative privilege provisioned via `dpm set-device-owner` granting `DevicePolicyManager` control to `KioskDeviceAdminReceiver`. |
| **`LOCK_TASK_FEATURE_HOME`** | Flag kept enabled in `LockTaskFeatures.kt` so SystemUI Home always returns to Ironclax OS rather than stranding the device as `LOCK_TASK_FEATURE_NONE` does. |
| **`PolicyGate`** | Central Android enforcer requiring **both** persisted opt-in (`kiosk_enabled`) and `HOME` ownership before applying restrictions. |
| **`KioskActivation`** | One-time upgrade resolver migrating legacy installs to explicit `kiosk_enabled` state without silently un-kiosking active devices. |
| **`LockScreenController`** | Foreground-only controller launching `KioskLockScreenActivity` from `onResume`/`onWindowFocusChanged` when `lockScreenPending` is flagged. |
| **`RecoveryPolicy`** | Pure decision engine deciding when `KioskWatchdogReceiver` restores a crashed launcher (`kioskUiVisible && heartbeat stale`) without interrupting allowed apps or screens-off states. |
| **`KioskSchedule`** | Fail-closed day-masked local-timezone scheduler switching between kiosk and normal phone hours plus weekday/weekend allowlists. |
| **`AdminWindowExpiry`** | Alarm-backed deadline closing temporary Admin unlock windows even while the user is inside system Settings. |
| **`ICXD` v1 Patch** | Gzip-compressed binary delta format (`scripts/apk-delta.mjs` ↔ `DeltaPatcher.kt`) preserving zipalign and v2/v3 APK signing blocks bit-for-bit. |
| **Named Firestore DB** | Dedicated Cloud Firestore instance `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` inside project `ironclaxos` (used instead of `(default)`). |
| **Dirty Dozen** | The 12 adversarial Firestore access/injection/bloat payloads in `firestore.rules.test.ts` verified to return `PERMISSION_DENIED`. |

---

## 6. Live Session Handoff Baton

> *Overwrite this section at the end of every working session per `AGENTS.md` §1.1 & §8.*

- **Baseline Version:** `3.4.4` pending CI release (`package.json` = `3.4.4`, `build.gradle.kts` = `3.4.4` / `versionCode: 59`; shipped `apkMeta.ts` & `latest.json` remain at `3.4.3` / `versionCode: 58` until CI builds `v3.4.4-b59`; local workspace `IronclaxOS.apk` is `10,445,559` bytes / `9.96 MB` with `sha256: 1cf6a0e8...`)
- **Active Workspace State:** Completed 4-phase spec audit and accepted-defaults hardening pass: hardened `server.ts` (`COOLDOWN_HMAC_SECRET` fail-fast in prod, Turnstile prod guard with `ALLOW_UNVERIFIED_AI=1`, HSTS + Report-Only CSP, single-instance notice), expanded `tsconfig.json` to check `server.ts` & `firestore.rules.test.ts`, added explicit npm scripts (`test:rules`, `test:delta`, `lint:rules`, `audit:catch`, `audit:apk-size`), updated `.env.example`, synced all 5 root specs, and added `firestore.indexes.json`, `THIRD_PARTY_LICENSES.md`, `IMPLEMENTATION_PLAN.md`, and `TUTORIAL.md`. Zero edits made to `firestore.rules`, `COPYRIGHT.md`, or `kiosk-release.jks`.
- **Active Constraints:**
  - Always bind Web (`src/firebase.ts`) and Android (`res/values/cloud_config.xml`) clients to `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` in project `ironclaxos`.
  - Do **not** fabricate APKs or blindly roll back `apkMeta.ts` / `latest.json`; reconcile `public/downloads/IronclaxOS.apk` with the real `versionCode 52` release artifact (or approve metadata rollback).
  - Preserve all Android policy invariants (`AGENTS.md` §6) and `1,596/1,596` EN/AR string parity (`0` missing, `0` format-specifier mismatches).
- **Environment-Unverified Checks (Web-Only Sandbox):** Android `gradle testDebugUnitTest` (incl. `WorkspaceTutorialPolicyTest`), `./build-apk.sh`, and `apksigner verify` require JDK 17 + Android SDK Platform 36 (`Unverified` unless executed in Android Studio or GitHub Actions). Real Firestore Emulator testing requires Java + Firebase CLI.
- **Next Concrete Task:** Rebuild/publish the signed `v52` APK via Android Studio or GitHub Actions CI so `public/downloads/IronclaxOS.apk` bundles the `48.41 MB` offline assets (`status=OK`) and passes `npm run apk:check` + `npm run audit:apk-size`.

---

## 7. Architecture Decision Record (ADR) Template

Copy into a new numbered section or linked ADR when proposing structural changes or waiving any rule in `AGENTS.md`:

```markdown
## ADR-NNN: <Short Decision Title>

- **Status:** Proposed | Accepted | Superseded
- **Date:** YYYY-MM-DD
- **Impacted Subsystems:** Android Launcher / Express Server / Web SPA / Firestore Rules / CI
- **Context:** What problem or constraint forced this decision?
- **Decision:** Exact technical approach chosen and invariants preserved.
- **Alternatives Rejected:** Why simpler/other approaches fail (e.g., `LOCK_TASK_FEATURE_NONE`, `(default)` DB, broadcast-started lock screen).
- **Consequences & Verification:** What breaks if regressed and exact tests/audits enforcing it.
```
