# Security Summary

This audit and hardening pass inspected credential entry flows, clipboard guard enforcement, long passcodes (up to 50 characters), and core kiosk lifecycle behaviors across both the Android kiosk launcher and the web management console.

### Key Fixes Applied
1. **Lock Screen Unlock Clipboard Lockdown**:
   - Upgraded the lock screen unlock input from a plain `EditText` to `PinEditText` and added `UNLOCK_LOCK_SCREEN` to `ClipboardGuardPolicy.EntryPurpose`.
   - Context menus (copy, cut, paste, paste as plain text, select all, autofill, share), keyboard shortcuts (`Ctrl+V`, `Ctrl+C`, `Ctrl+X`, `Ctrl+A`, `Shift+Insert`), and drag-and-drop are now blocked on the lock screen unlock overlay while keeping standard clipboard operations fully enabled during credential setup.
2. **50-Character Passcode Support & Filter Ordering**:
   - Corrected `PinEditText` filter ordering so `bulkPasteBlockingFilter` evaluates the entire incoming slice before `LengthFilter(50)` truncates it, preventing multi-character clipboard payloads from slipping through when 49 characters are already entered.
   - Refined `shouldRejectBulkPaste` with common-prefix and common-suffix difference analysis to ensure soft-keyboard IME composing edits, backspace deletions inside multi-character tokens, and single-character typing anywhere in a string function smoothly without triggering false-positive paste blocks.
   - Enhanced all credential fields across Android dialogs, the lock screen overlay, and the web PC Remote console with single-line horizontal scrolling, monospace font styling, live character counters (`0 / 50`), and password visibility toggles (`Show`/`Hide`) that preserve cursor position and formatting.
3. **Kiosk Watchdog & Lifecycle Signal Restoration**:
   - Restored application-level activity lifecycle callbacks in `KioskApplication.kt` to accurately track foreground kiosk visibility (`kioskUiVisible`).
   - Implemented the periodic 30-second heartbeat loop updating `launcherHeartbeatMs` (with its first beat delayed by 30 seconds to prevent overwriting crash evidence).
   - Installed the `UncaughtExceptionHandler` to synchronously record process death and arm immediate recovery via `KioskWatchdog.scheduleCrashRetry(context)`.
4. **Hold-to-Remove Gesture Race Condition**:
   - Synthesized a `MotionEvent.ACTION_CANCEL` on the launcher grid upon completing the 10-second hold gesture so `ItemTouchHelper` cleanly ends drag state before the adapter list updates.
5. **Codebase Parity & Hygiene**:
   - Delegated `AppAccessPinDialog.kt` directly to `PinGate.promptAppPassword` to eliminate divergent copy/paste dialog logic.
   - Validated complete string key and format specifier parity across English and Arabic localization dictionaries with zero missing keys or mismatched specifiers.

## PoC Verification

### 1. Password Verification & 50-Character Boundaries
- Validated salted SHA-256 password hashing matches byte-for-byte across Android (`PinHash.kt`) and web (`cloudSyncEngine.ts`).
- Tested `adminPinValueSchema` and `LockUnlockPolicy.isValidSecret` against 4-character minimums, whitespace rejections, 50-character alphanumeric/symbol strings, and 51-character over-length rejections.
- Tested `PinEditTextTest.kt` under Robolectric (SDK 35) to verify:
  - Setup dialogs accept pasting full 50-character passcodes.
  - Verification dialogs reject multi-character pastes even when 49 characters are already present, while still accepting single-character typing up to the 50-character limit.

### 2. Automated Test Results
- Ran 53 unit tests covering cryptographic hashing, validation schemas, update feed verification, and Turnstile challenges:
  - `53/53 tests passed (0 failed)`.
- Verified APK metadata parity (`node scripts/apk-meta.mjs --check`):
  - Check passed with identical SHA-256, version code, and manifest feed endpoints.
- Validated TypeScript compilation and linting:
  - `compile_applet`: Succeeded.
  - `lint_applet` (`tsc --noEmit`): Passed with zero errors.
- Verified Android localization parity via XML parser:
  - 760/760 strings in sync between `values/strings.xml` and `values-ar/strings.xml` with zero format specifier mismatches.
