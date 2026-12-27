# 4-Phase Spec-Driven Setup & Hardening Tutorial

This playbook documents the strict 4-phase workflow used on **Ironclax OS** so you can reuse it on any repository that ships a consolidated Markdown spec suite (either as a `.zip` archive or already committed at the repo root).

---

## Reusable Prompt Template

Copy and paste the prompt below when starting a new audit or implementation pass:

> You are a staff software engineer executing a strict 4-phase setup and full implementation from a ZIP archive of 5 consolidated Markdown specs inside this repository.
>
> Follow the phases **strictly in order**. Do NOT skip ahead, skim files, or modify application code before I answer Phase 2.
>
> ### PHASE 0 — Inspect & Safely Extract the ZIP (No App Code Changes Yet)
> 1. Locate the `.zip` archive containing the 5 consolidated `.md` files (report filename + byte size). If no `.zip` exists and the files are already at the root, state that honestly and measure them.
> 2. Before extracting, inspect every archive entry and reject path traversal (`..`), leading `/` or `\`, drive prefixes (`C:`), NUL bytes, symlinks, hardlinks, or unexpected extra files. Back up any existing files that would be overwritten.
> 3. Extract preserving internal paths so root files (`AGENTS.md`, `README.md`) stay at the root and `docs/*.md` stay in `docs/`. Do **not** delete the `.zip` yet.
> 4. Run `git status` (or note if `.git` is absent) and list every extracted file with exact relative path, byte size, and line count.
>
> ### PHASE 1 — Complete Full-File Read + Proof-of-Read Inventory (Zero Skimming)
> 1. Read **all 5 `.md` files completely from line 1 to EOF**.
> 2. Produce a Proof-of-Read Table with: exact path, line count, byte size, every `#`/`##` heading, unique `[PLACEHOLDER]` / template tokens, requirement/rule/threat IDs (`RULE-*`, `FR-*`, `NFR-*`, `TB-*`), manual human-only steps, and `Unverified` items.
> 3. Perform a **read-only** audit of the live codebase (`package.json`, `tsconfig.json`, lint config, `.env.example`, DB rules/schemas, CI workflows, build manifests) to spot every real spec-vs-code drift.
>
> ### PHASE 2 — Ask EXACTLY 50 High-Signal Questions & HARD STOP
> Group 50 numbered questions into 7 sections:
> 1. Repo Placement, Overwrites & Cleanup (`Q1–Q6`)
> 2. Product Scope, Features & Existing App Behavior (`Q7–Q14`)
> 3. Architecture, Layering & Runtime Boundaries (`Q15–Q21`)
> 4. Database, Storage & Cloud Activation (`Q22–Q29`)
> 5. Security, Privacy, Supply Chain & Licensing (`Q30–Q37`)
> 6. UI/UX, Design System & Zero-CLS Contract (`Q38–Q42`)
> 7. Testing, CI/CD, Release & Verification Strategy (`Q43–Q50`)
>
> Each question must cite its source file/section and include a concise `[Recommended Default: ...]`. **Stop completely** until the user replies (e.g., `"accept all defaults"` or `"accept defaults except Q21, Q43..."`).
>
> ### PHASE 3 — Complete Phased Implementation
> 1. Record resolved decisions and open blockers in `IMPLEMENTATION_PLAN.md`.
> 2. Execute small vertical slices (runtime hardening, env/config alignment, tooling scripts, spec sync, companion docs like `THIRD_PARTY_LICENSES.md` / `TUTORIAL.md`).
> 3. Run real checks after changes — never mask failures with `|| true` or fabricate artifacts/test outputs.
> 4. Pause on manual blockers (cloud consoles, signing keys, missing SDKs) and document them clearly.
>
> ### PHASE 4 — Final Honest Audit & Cleanup
> 1. Verify internal doc links and cross-references.
> 2. Publish a **Coverage Matrix** mapping accepted decisions/requirements to actual files changed.
> 3. Publish an **Honest Verification Ledger** distinguishing `Verified (Pass)`, `Failed`, and `Unverified` with exact commands and outputs.
> 4. Ask before deleting any `.zip` archive or pushing commits.

---

## How Each Phase Worked on Ironclax OS (Worked Example)

### Phase 0 — Honest Environment Discovery
- No `.zip` archive existed in the workspace — all 5 specs (`AGENTS.md`, `README.md`, `SECURITY_AND_COMPLIANCE.md`, `SPEC.md`, `WORKFLOW_AND_TESTING.md`) plus `COPYRIGHT.md` were already at the repository root.
- No `.git` directory existed in the sandbox, so that was reported verbatim instead of guessing.
- Exact byte sizes and line counts were measured with `wc -l -c`.

### Phase 1 — Real Drifts Uncovered (Why Reading Code Beats Trusting Docs)
Reading the live codebase alongside the 5 specs uncovered real issues that would have stayed invisible if we only skimmed docs:
1. **3-way APK mismatch:** Docs said `versionCode 51` (`10 MB`), metadata/Gradle said `versionCode 52` (`59.3 MB`), while `public/downloads/IronclaxOS.apk` on disk was `9.96 MB` (`10,445,559` B) — explaining why `npm run apk:check` failed.
2. **Offline assets gap:** `offline_payload_manifest.json` (`code=41`) referenced 3 missing `audio/ambient_*.wav` files.
3. **Production env/security gaps in `server.ts`:** Ephemeral random fallback for `COOLDOWN_HMAC_SECRET`, optional Turnstile skip when unset, missing `PORT` in `.env.example`, no HSTS or Report-Only CSP headers, and undocumented single-instance in-memory stores.
4. **Typecheck scope gap:** `tsconfig.json` excluded `server.ts` and `firestore.rules.test.ts`.
5. **Rules test honesty:** `firestore.rules.test.ts` runs a pure-Node mock rather than the Firestore Emulator.
6. **Doc count drift:** `SPEC.md` listed `760/760` Android strings, while actual files held `1,576` (`values/`) vs `1,484` (`values-ar/`) — a `92`-key translation gap.

### Phase 2 — Fast Approval via Recommended Defaults
Every question (`Q1–Q50`) gave a safe, fail-closed `[Recommended Default: ...]` so the user approved all 50 decisions in one reply (`"accept all defaults"`).

### Phase 3 — Targeted, Safe Changes
- **Server & env:** Hardened `server.ts` (prod `COOLDOWN_HMAC_SECRET` fail-fast, Turnstile prod guard with `ALLOW_UNVERIFIED_AI=1`, HSTS in prod, Report-Only CSP, single-instance warning) and added `PORT=` + `ALLOW_UNVERIFIED_AI=` to `.env.example`.
- **Tooling:** Expanded `tsconfig.json` `include`, added explicit `package.json` scripts (`test:rules`, `test:delta`, `lint:rules`, `audit:catch`, `audit:apk-size`), and created `firestore.indexes.json` + `THIRD_PARTY_LICENSES.md`.
- **Docs:** Updated all 5 root specs so every command, version note, limit, and open risk matches reality. Left `firestore.rules`, `COPYRIGHT.md`, and `kiosk-release.jks` untouched.

### Phase 4 — Honest Verification Ledger
Every check is run verbatim and recorded with its real exit status:
- Web/Node checks (`tsc --noEmit`, `npm test`, `npm run test:rules`, `npm run test:delta`, `npm run lint:rules`, `npm run audit:catch`, `npx vite build --base=./`) are verified directly.
- Known repo discrepancies (`npm run apk:check`, `npm run audit:apk-size`) are reported as **`Failed`** with exact root cause — never hidden or faked.
- Missing toolchains (JDK 17 + Android SDK 36 for `gradle testDebugUnitTest`, `./build-apk.sh`, `apksigner verify`) are marked **`Unverified`** with copy-pasteable commands for Android Studio / CI.
