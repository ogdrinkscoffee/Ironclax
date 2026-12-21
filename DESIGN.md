# Design System & Engineering Specification (`DESIGN.md`)

Canonical visual, interaction, accessibility, and platform invariants for **Ironclax OS** across both the Android Device-Owner Launcher (`android-kiosk-launcher/`) and the Web Console (`src/`, `server.ts`), kept strictly aligned with `AGENTS.md`.

---

## 1. Visual Language & Typography

- **Web Console Palette:** Crisp slate neutral surfaces (`#f3f5f8` / `#ffffff` in light mode; `#070b11` / `#0c121b` in dark mode) paired with Sky Blue (`#0284c7` / `#38bdf8`) accents, Emerald (`#15803d`) protection indicators, and Red (`#b42318`) lockout/tamper states.
- **Web Typography:** `Outfit` display headings, `Plus Jakarta Sans` UI copy (`Noto Kufi Arabic` under `html[dir="rtl"]` with zero negative tracking so Arabic letter joins stay intact), and `JetBrains Mono` (`tabular-nums`) reserved for clock timers, PIN verifiers, package IDs, and diagnostic readouts.
- **Android Typography & Theme:** Uses Material 3 components with system condensed display headers, monospace numerical readouts, and an intentionally dark custom lock screen palette (`#050A12`–`#111C2E`) across both day and night modes.

---

## 2. Dynamic Contrast & WCAG AA (`>= 4.5:1`) Invariants

- **Android Dynamic Accent Ink (`LockScreenConfig.contrastingInkFor`):** Accented buttons (including lock screen PIN Unlock, dialog positive actions, and active customizer segments) must never hardcode white text. Foreground ink (`#0F172A` dark slate vs `#FFFFFF` crisp white) is computed dynamically via WCAG relative luminance after compositing translucent fills over the card surface (`LockAccent.SNOW`, `TEAL`, `SKY`, `AMBER`, `ROSE`, and `EMERALD` pair with dark ink >= 4.5:1; `INDIGO` pairs with white ink).
- **Web Muted Text Floor:** Muted text on light `#f3f5f8` / `#ffffff` surfaces must meet at least `#475569` (`slate-600`, >= 5.7:1) instead of `slate-500`.

---

## 3. Android Multi-Line Horizontal Button Row Rules

- **Never clip multi-line buttons:** Side-by-side buttons inside horizontal `LinearLayout` rows must use `android:layout_height="wrap_content"` with `minHeight` (never `match_parent` on one sibling paired with `wrap_content`, and never fixed `34dp`/`38dp` heights without wrapping) and avoid `maxLines="1"` / `ellipsize="end"` on segmented or action buttons.
- **Sibling Height Equalization (`AppearanceController.equalizeHorizontalButtonRows`):** Horizontal button rows preserve each button's baseline `minHeight`, measure siblings at exact column width, and apply the tallest sibling's height across the whole row cleanly across orientation and locale updates.

---

## 4. Chrome, Navigation & Lock-Task Invariants (Synced with `AGENTS.md`)

- **Navigation Bar Preserved:** Android never hides system navigation bars because under Lock Task mode that bar provides the SystemUI Home affordance (`LOCK_TASK_FEATURE_HOME` is always kept enabled; `LOCK_TASK_FEATURE_NONE` is never used).
- **Single-Tap Accessibility (`WCAG 2.5.7`):** Drag-and-drop grid reordering on Android (`ItemTouchHelper`) is paired with both a one-tap `Reorder` dialog (`HomeItemsReorderDialog` via the Home apps header and Admin -> Home Layout) and TalkBack custom accessibility actions (`Move earlier` / `Move later`).
- **Keyboard Focus & Escape (`Web Modals`):** All modal dialogs (`DeviceQrModal`, `LegalFooter` Privacy/Terms modal, and Reset Local Data confirmation dialog) trap `Tab` / `Shift+Tab` inside the active dialog, close on `Escape`, and restore focus to the triggering element on close.

---

## 5. OS Accessibility & Motion Fallbacks

- **Reduced Motion (`prefers-reduced-motion: reduce`):** Stops decorative orbit/sweep keyframe animations, disables tilt/parallax transforms, hides button sheen sweeps, and collapses motion durations cleanly.
- **Reduced Transparency (`prefers-reduced-transparency: reduce`):** Switches translucent gradients and `backdrop-blur-*` glass surfaces (`.surface`, `.surface-muted`, sticky header, mobile drawer, modal overlays) to solid opaque light/dark surfaces with `backdrop-filter: none`.

---

## 6. Legal & AI Transparency Disclosures

- **Privacy & Terms (`LegalFooter` & Android Admin):** Documents 100% local-first operation, Cloudflare Turnstile bot checks, Gemini Daily Prompt context boundaries, and self-service local workspace/data reset available directly on web and in-app on Android.
- **EU AI Act Art. 50 Labeling (`RichNotesEditor`):** Gemini-suggested Daily Prompts render an explicit `AI-generated` badge and expandable transparency disclosure explaining that only aggregated streak, habit percentage, goal titles, and recent note titles are sent on request.

---

## 7. Android 16 (API 36) Platform Craft & Ergonomics

- **API 36 Target & Predictive Back:** Android launcher targets Android 16 (API 36) with `enableOnBackInvokedCallback="true"`, non-blocking gesture back callbacks, and modern Android 14+ `overrideActivityTransition` with reduced-motion skips.
- **48dp Touch Targets & 200% Font Scaling:** Every interactive button, chip, text button, and icon in layouts and dialogs adheres to a strict `>= 48dp` minimum height/width and avoids fixed-height text containers, allowing `wrap_content` with multi-line wrap under 200% dynamic font scaling.
- **One-Handed Thumb-Zone Bars:** Primary screen controls on compact screens are anchored to fixed bottom thumb-zone bars (`diagnosticsBottomBar`, `siBottomBar`, `adminBottomNavRow`) with edge-to-edge inset handling.
- **Tablet / Foldable Containers (`sw600dp+`):** On screens with `sw600dp+`, content areas (`launcherContent`, `lockContent`, `diagnosticsContent`, `siContent`, `adminContent`) are centered and constrained to readable max widths (640dp–960dp), expanding the home grid dynamically up to 7 columns.
- **Layered Adaptive Launcher Icons:** The launcher icon consists of three distinct 108dp vector layers (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`) safely contained within the 66dp inner mask.

---

## 8. Android Keystore AES-256-GCM & Mindful Launch Friction

- **Hardware-Backed Keystore Encryption (`SecurePrefCipher`):** Sensitive local values and preferences are encrypted at rest with AES-256-GCM using keys stored in the Android Keystore (`AndroidKeyStore`), with seamless transparent backward-compatible migration for legacy plaintext records.
- **Byte-for-Byte SHA-256 PIN Parity (`PinHash`):** Salted admin passcode hashes remain pure hex-encoded SHA-256 digests identical between Android and the web console (`src/utils/pinHash.ts`).
- **Mindful Launch Pause (`MindfulLaunchPauseDialog`):** Allowed apps can optionally be configured in Admin Settings with an intentional 5s, 10s, or 15s pause before opening (`MindfulPausePolicy`). The dialog surfaces the user's personal recovery intention (`whyIStarted`), accompanied by mono countdown and tick haptics, preventing habituated reflex opening across both the home grid and lock screen quick dock.

---

## 9. Optional Client-Side Firebase Auth & Cloud Firestore Sync (`ironclaxos`)

- **Local-First Offline Fallback:** Both the Web Console (`src/firebase.ts`) and Android launcher (`CloudSyncManager.kt`) run 100% offline with local storage / `SharedPreferences` whenever Firebase keys are unconfigured, signed out, or offline. No `firebase-admin` server dependency is used.
- **Database Target & Ownership Security:** Client SDKs bind explicitly to project `ironclaxos` and its `(default)` Firestore database (`firebase-applet-config.json` on Web, `res/values/cloud_config.xml` on Android). Strict `firestore.rules` enforce `request.auth.uid == userId`, parent `/users/{userId}` document existence (`hasValidParentUser`), isolated PII (`/users/{userId}/private/profile`), and exact key allowlists for `/users/{userId}/devices/{deviceId}` and `/users/{userId}/selfImprovement/state`.
- **Android Auth Methods:** Supports both Google Sign-In (AndroidX Credential Manager + `GoogleAuthProvider`) and Firebase Email/Password authentication directly from Admin → System → Account & Cloud Sync, plus 30-minute background synchronization in `KioskHealthWorker`.

