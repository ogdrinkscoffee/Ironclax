# Ironclax OS

**Ironclax OS** is an Android Enterprise Device-Owner kiosk launcher paired with a full-stack Web Management Console, WebUSB ADB provisioning tool, offline-capable Focus & Growth recovery suite, and signed HTTPS in-app update server (`v3.4.3`, `versionCode 51`).

> **Documentation Suite:**
> [Engineering Contract (`AGENTS.md`)](AGENTS.md) · [System & UI Spec (`SPEC.md`)](SPEC.md) · [Security & Compliance (`SECURITY_AND_COMPLIANCE.md`)](SECURITY_AND_COMPLIANCE.md) · [Workflow, Testing & Release (`WORKFLOW_AND_TESTING.md`)](WORKFLOW_AND_TESTING.md) · [Copyright & License (`COPYRIGHT.md`)](COPYRIGHT.md)

---

## 1. What Ironclax OS Includes

- **Android Device-Owner Launcher (`android-kiosk-launcher/`, `com.slopstead.ironclax`):**
  - Enforces multi-app, single-app, or kiosk-browser Lock Task modes via `DevicePolicyManager` with opt-in + Home ownership gating (`PolicyGate.kt`).
  - Hardware & system restrictions: safe-boot block, factory-reset block, add-user block, app-control block, status-bar disable, camera/USB/screen-capture locks, private/family DNS VPN guard (`KioskDnsVpnService`), in-app browser & short-form feed shields, and per-package uninstall blocking.
  - Self-restoring watchdog (`RecoveryPolicy.kt`, `KioskWatchdog`, 30s delayed heartbeat), fail-closed scheduled kiosk hours (`KioskSchedule.kt`), timed Admin unlock windows (`AdminWindowExpiry.kt`), custom foreground lock screen (`LockScreenController`), 4–50 character salted SHA-256 PINs with clipboard lockdown (`PinEditText` + `ClipboardGuardPolicy`), Android Keystore AES-256-GCM preference encryption (`SecurePrefCipher`), Mindful Launch Pause (`MindfulLaunchPauseDialog`), offline Focus timer + bundled ambient `.wav` audio, and EN/AR bilingual parity (760 strings).
- **Web Management Console & Simulator (`src/`, `server.ts`):**
  - Interactive Android simulator + PC Remote policy workspace (`PcRemoteWorkspace.tsx`), WebUSB ADB provisioning flow (`AdbProvisioningView.tsx` powered by `@yume-chan/adb*`), Focus/Habits/Tasks/Goals/Rich Notes suite (`SelfImprovementWorkspace.tsx`), 7-locale i18n (`en`, `ar`, `es`, `de`, `fr`, `it`, `ru`), optional Cloud Firestore sync (`ironclaxos`), and Express API proxy for signed cooldown tokens, PIN lockout verification, Turnstile bot checks, Gemini Daily Prompts, and HTTPS `/downloads/latest.json` APK delivery.

---

## 2. Prerequisites & Platform Matrix

| Component | Supported Toolchain / Target | Notes |
| :--- | :--- | :--- |
| **Web Console & Server** | Node.js 20+ (with `npm`), TypeScript `7.0.2`, Vite `8.3.0`, Express `4.21.2` | Runs dev & prod on port `3000` (`0.0.0.0:3000`) |
| **WebUSB ADB Provisioner** | Chromium-based desktop browser (`Chrome`, `Edge`) | Requires WebUSB API over HTTPS or `http://localhost` |
| **Android Build** | JDK `17` (Temurin), Gradle `8.11.1`, AGP `8.7.2`, Kotlin `2.0.21`, Android SDK Platform `36` + Build-Tools `36.0.0` | Configured in `android-kiosk-launcher/` |
| **Android Target Devices** | Android `7.0` (API `24`) through Android `16` (API `36`), ABIs `arm64-v8a` & `armeabi-v7a` | Device-Owner provisioning via ADB `dpm set-device-owner` or QR/Enterprise setup |
| **Cloud Sync (Optional)** | Firebase Project `ironclaxos`, Firestore DB `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` | 100% functional offline in local storage / `SharedPreferences` when signed out |

---

## 3. Quick Start

### 3.1 Web Console & Express API Server

1. **Install dependencies:**
   ```bash
   npm install
   ```
2. **Configure environment variables (optional for basic offline simulator; required for Gemini AI prompts or Turnstile):**
   ```bash
   cp .env.example .env
   ```
   Fill in `GEMINI_API_KEY` or `COOLDOWN_HMAC_SECRET` as needed (see §4). Never commit `.env`.
3. **Verify APK metadata alignment & start the development server:**
   ```bash
   npm run apk:check
   npm run dev
   ```
   The Express + Vite middleware server listens at `http://localhost:3000`.
4. **Build and run production output:**
   ```bash
   npm run build
   NODE_ENV=production npm start
   ```

### 3.2 Android Kiosk Launcher APK

From repository root or `android-kiosk-launcher/`:

```bash
cd android-kiosk-launcher
./build-apk.sh
```

`build-apk.sh` runs `gradle assembleRelease` (Gradle `8.11.1`, signed by `kiosk-release.jks`), copies `app-release.apk` to `public/downloads/IronclaxOS.apk`, executes `node scripts/apk-size-audit.mjs`, and regenerates `src/generated/apkMeta.ts` + `public/downloads/latest.json` via `npm run apk:meta`.

> **Environment Note:** If neither `./gradlew` nor `gradle` is installed locally, open `android-kiosk-launcher/` in Android Studio or run `.github/workflows/main.yml` via GitHub Actions.

---

## 4. Environment Variables (`.env.example`)

| Variable | Side | Default / Behavior | Purpose |
| :--- | :--- | :--- | :--- |
| `PORT` | Server (`server.ts`) | `3000` | HTTP server port (`0.0.0.0:PORT`) |
| `DISABLE_HMR` | Vite (`vite.config.ts`) | Unset (`HMR` active unless `'true'`) | Set `true` in headless/agent sandboxes to disable HMR & file watching |
| `GEMINI_API_KEY` | Server (`server.ts`) | Unconfigured -> `503 ai_not_configured` | Powers `POST /api/notes/daily-prompt` (`gemini-4-hydrogen`); never exposed to browser |
| `COOLDOWN_HMAC_SECRET` | Server (`server.ts`) | Required in production; ephemeral dev fallback with warning | Signs `POST /api/policy/cooldown/*` tokens persistently across restarts |
| `TURNSTILE_SECRET_KEY` | Server (`server.ts`) | Optional in dev; required in prod unless `ALLOW_UNVERIFIED_AI=1` | Verifies Cloudflare Turnstile tokens on `/api/auth/verify-turnstile` & AI prompts |
| `ALLOW_UNVERIFIED_AI` | Server (`server.ts`) | Unset (fail closed in prod) | Set `1` only to explicitly opt out of Turnstile on `/api/notes/daily-prompt` in production |
| `VITE_TURNSTILE_SITE_KEY` | Client (`TurnstileChallenge.tsx`) | Unset -> widget hidden | Public Cloudflare Turnstile site key |
| `UPDATE_FEED_BASE_URL` | Server + `scripts/apk-meta.mjs` | `https://ironclax-os.freecode.page` | Canonical HTTPS base origin for `apkUrl` in `latest.json` |
| `VITE_FIREBASE_API_KEY` | Client (`src/firebase.ts`) | Falls back to `firebase-applet-config.json` | Optional override for Web Firebase API key |

---

## 5. Available Scripts & Verification Commands

| Command | Purpose |
| :--- | :--- |
| `npm run dev` | Start Express + Vite dev middleware on port `3000` (`tsx server.ts`) |
| `npm run build` | Run `prebuild` (`apk:meta --check`) then `vite build --base=./` into `dist/` |
| `npm start` | Start production Express server (`node server.ts`, serves `dist/`, `/downloads/*`, and `/api/*`) |
| `npm run lint` | Run strict TypeScript check (`tsc --noEmit`) across `src/`, `vite.config.ts`, `server.ts`, and `firestore.rules.test.ts` |
| `npm run lint:rules` | Lint `firestore.rules` with `@firebase/eslint-plugin-security-rules` |
| `npm test` | Run Web unit tests (`tsx --test src/utils/*.test.ts`) |
| `npm run test:rules` | Run the 12 adversarial "Dirty Dozen" pure-Node Firestore rule assertions |
| `npm run test:delta` | Verify ICXD v1 binary delta patch creation, application, and bounds checks |
| `npm run audit:catch` | Audit Kotlin files for empty `catch {}` blocks and `DiagnosticRingBuffer` usage |
| `npm run audit:apk-size` | Audit ZIP directory entries, `offline_payload_manifest.json` integrity, and 35–75 MB release envelope |
| `npm run apk:meta` | Regenerate `src/generated/apkMeta.ts` and `public/downloads/latest.json` from `build.gradle.kts` & `IronclaxOS.apk` |
| `npm run apk:check` | Fail if `build.gradle.kts`, `IronclaxOS.apk`, `apkMeta.ts`, or `latest.json` disagree |

---

## 6. Troubleshooting & Operational Notes

- **`npm run build` fails in `prebuild` (`apkMeta.ts` or `latest.json` mismatch):** Run `npm run apk:meta` to resynchronize `src/generated/apkMeta.ts` and `public/downloads/latest.json` against `android-kiosk-launcher/app/build.gradle.kts` and `public/downloads/IronclaxOS.apk`.
- **`apk-size-audit.mjs` & current APK 3-way mismatch:** `scripts/apk-size-audit.mjs` enforces a `35–75 MB` release gate for full builds bundling offline `.wav` packs. Currently in this workspace, `build.gradle.kts`, `src/generated/apkMeta.ts`, and `public/downloads/latest.json` declare `versionCode 52` (`59.3 MB`, `sha256: 4a453220...`), whereas the committed `public/downloads/IronclaxOS.apk` measures `9.96 MB` (`10,445,559` bytes, `sha256: 1cf6a0e8...`) and `offline_payload_manifest.json` (`code=41`) references 3 unbundled `audio/ambient_*.wav` files. See `IMPLEMENTATION_PLAN.md` before cutting the next signed release.
- **Android Lock Screen Keyguard stays active:** If the device already has a system screen lock PIN/password configured, Android's `setKeyguardDisabled()` returns `false`. Ironclax reports this honestly in Diagnostics rather than hiding the state.
- **Device Owner ADB provisioning fails (`already several users` or `accounts exist`):** Remove secondary users, work profiles, and Google accounts before running `adb shell dpm set-device-owner com.slopstead.ironclax/com.kiosk.launcher.admin.KioskDeviceAdminReceiver`, or re-add accounts after provisioning completes.
- **Firebase Cloud Sync disabled or offline:** Both Web and Android run 100% locally offline without sign-in. Ensure client configs point to Firestore database `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` on project `ironclaxos` (never `(default)`).

---

## 7. Support & Security Reporting

| Channel | Contact / Location | Purpose |
| :--- | :--- | :--- |
| Maintainer / Licensing / Support | `omarelgeneady85@gmail.com` | Commercial, licensing, and technical support (`COPYRIGHT.md`) |
| Security Vulnerabilities | `omarelgeneady85@gmail.com` or GitHub Private Security Advisories | Coordinated disclosure (`SECURITY_AND_COMPLIANCE.md` §A) |
| Public Bug Tracker | GitHub repository `ogdrinkscoffee/Ironclax` Issues | Feature requests & bug reports (`WORKFLOW_AND_TESTING.md`) |
| PGP Key / Public Bug Bounty / Chat Forum | *Not configured* | No PGP key, paid bounty program, or Discord/forum is currently configured |

---

## 8. Intellectual Property & Open-Source Attribution

**Ironclax OS is proprietary software.** Copyright © 2026 `ogdrinkscoffee`. All Rights Reserved. See `COPYRIGHT.md` for full end-user grant terms and strict prohibitions on cloning, decompiling, rebranding, or redistributing the web bundle, source code, UI, or compiled APK.

Both the Web Console and Android Launcher bundle third-party open-source dependencies under their respective permissive licenses (MIT, Apache-2.0, ISC):

- **Web & Server (`package.json`):** `react`, `react-dom`, `motion`, `lucide-react`, `recharts`, `tailwindcss`, `@tailwindcss/vite`, `qrcode`, `zod`, `express`, `dotenv`, `firebase`, `@google/genai`, `@marsidev/react-turnstile`, `@yume-chan/adb`, `@yume-chan/adb-credential-web`, `@yume-chan/adb-daemon-webusb`, `vite`, `@vitejs/plugin-react`, `typescript`, `tsx`, `eslint`, `@firebase/eslint-plugin-security-rules`.
- **Android (`android-kiosk-launcher/app/build.gradle.kts`):** AndroidX (`core-ktx`, `appcompat`, `constraintlayout`, `recyclerview`, `work-runtime-ktx`, `credentials`, `credentials-play-services-auth`), Google Material Components, `googleid`, Google Firebase Android BoM (`firebase-auth`, `firebase-firestore`), JUnit 4 & Robolectric (test-only).

---

## 9. Changelog

### `3.4.3` (`versionCode 51`) — Shipped Release Baseline
- Published signed Android APK (`10,445,559` bytes, `sha256: 1cf6a0e86842dbc22e18ec6b235d8d94f6089d990135689def5030e1d02c7e96`) with synchronized `src/generated/apkMeta.ts` and `public/downloads/latest.json`.
- Hardened credential & kiosk lifecycle: 50-character `PinEditText` bulk-paste filter ordering, lock-screen clipboard lockdown (`UNLOCK_LOCK_SCREEN`), `KioskApplication` foreground visibility + 30s delayed heartbeat watchdog, 10s hold-to-remove `ACTION_CANCEL` race fix, and 760/760 EN/AR string parity.
- Hardened Firestore rules (`ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426`) with "Dirty Dozen" adversarial payload verification, RFC 9457 Problem Details API responses, HMAC-signed cooldown tokens, and ICXD v1 binary delta patch pipeline in CI.

### `[Unreleased]` (`3.4.4` / `versionCode 59` target)
- Bumped `versionName` to `3.4.4` (`versionCode = 59` in `android-kiosk-launcher/app/build.gradle.kts`, `version = "3.4.4"` in `package.json`); `src/generated/apkMeta.ts` and `public/downloads/latest.json` remain at shipped `3.4.3` (`versionCode 58`) until GitHub Actions CI builds `v3.4.4-b59`.
- Fixed `GuardSuiteSheet` bottom-sheet rounded corners, drag handle, active-tab highlighting, horizontal tab fading, `NestedScrollView` viewport sizing, and gesture navigation bar footer clearance; switched CI delta releases to immutable `v<version>-b<versionCode>` tags with pre-overwrite APK staging.
- Consolidated repository documentation into the 5-file Ironclax-specific suite (`AGENTS.md`, `README.md`, `SPEC.md`, `SECURITY_AND_COMPLIANCE.md`, `WORKFLOW_AND_TESTING.md`) alongside `COPYRIGHT.md`.
- Hardened `server.ts` production posture (`COOLDOWN_HMAC_SECRET` fail-fast, `TURNSTILE_SECRET_KEY` / `ALLOW_UNVERIFIED_AI=1` production guard, HSTS in production, Report-Only CSP, single-instance in-memory store startup notice).
- Expanded `tsconfig.json` `include` to cover `server.ts` and `firestore.rules.test.ts`; added explicit `test:rules`, `test:delta`, `lint:rules`, `audit:catch`, and `audit:apk-size` scripts in `package.json`; added `PORT=` and `ALLOW_UNVERIFIED_AI=` to `.env.example`.
- Added `firestore.indexes.json`, `THIRD_PARTY_LICENSES.md`, `IMPLEMENTATION_PLAN.md`, and reusable 4-phase playbook `TUTORIAL.md`.
