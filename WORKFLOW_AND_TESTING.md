# Workflow, Contributing, Testing, Deployment, Handoff & Playbook — `[PROJECT_NAME]`

| Field | Value |
| :--- | :--- |
| Document Version | `[WORKFLOW_DOC_VERSION]` (e.g., `1.0.0`) |
| Engineering / QA / Release Owners | `[TECH_LEAD]` · `[QA_LEAD]` · `[RELEASE_LEAD]` · `[SECURITY_LEAD]` |
| Default Branch / CI Platform | `[DEFAULT_BRANCH]` · `[CI_PLATFORM]` (e.g., GitHub Actions) |
| Consolidated Source Tokens | `[TEST_DOC_VERSION]` · `[DEPLOY_DOC_VERSION]` · `[GLOSSARY_VERSION]` |
| Last Reviewed | `[YYYY-MM-DD]` |

> **Canonical 5-File Suite:** Operating rules → `AGENTS.md` · Setup, scripts, support, notices & changelog → `README.md` · Product, architecture, UI, API, DB, Firestore & AI spec → `docs/SPEC.md` · Security disclosure, threat model, privacy & license intake → `docs/SECURITY_AND_COMPLIANCE.md` · Contributing, templates, CoC, testing, deployment, handoff, glossary, ADR & prompt playbook → `docs/WORKFLOW_AND_TESTING.md` *(this file)*.
>
> **Contents:** §1 Contributing Guide · §2 PR & Issue Intake Templates · §3 Code of Conduct · §4 Testing & Quality Gates · §5 Deployment, Release & SRE Runbooks (incl. Windows & Android Addendum) · §6 Session Handoff Baton · §7 Canonical Glossary & Naming Registry · §8 ADR Template · §9 Universal Prompt Playbook.

---

# §1 Contributing Guide

Thank you for helping improve `[PROJECT_NAME]`. Whether you are a human contributor or operating an AI coding assistant, every change follows the same durability, security, documentation, and honest-verification bar defined in `AGENTS.md`.

> **Read First:** §3 Code of Conduct (this file) · `AGENTS.md` (`RULE-01..14`) · `docs/SPEC.md` §2 · `docs/SECURITY_AND_COMPLIANCE.md` §B · §4 Testing (this file).
> **Security Reports:** Never file vulnerability details in public issues or PRs — follow `docs/SECURITY_AND_COMPLIANCE.md` §A.

## 1.1 Before You Write Code

- Check existing issues and open PRs to avoid duplicated work.
- For **large features, breaking API/schema changes, new dependencies, trust-boundary edits, or license-boundary changes**, open an issue using §2.3 (Feature Request template) — and draft an ADR using §8 (stored as `docs/adr/NNNN-kebab-title.md` *(unbundled when created)*) — **before** coding.
- For **small bug fixes, doc improvements, or targeted refactors**, link or open a concise issue referencing the defect or spec requirement (`FR-*`, `TH-*`, `NFR-*`).

## 1.2 Development Environment Setup

1. Fork `[REPO_URL]` (or create a branch if you have write access) and clone locally.
2. Install pinned toolchain versions listed in `README.md` §3 (`[RUNTIME_VERSION]`, `[PACKAGE_MANAGER]`).
3. Run `[CI_FROZEN_INSTALL_CMD]`.
4. Copy `[ENV_EXAMPLE_FILE]` to `[ENV_LOCAL_FILE]` (never commit `[ENV_LOCAL_FILE]` or real credentials).
5. Enable optional local git hooks (`[HOOKS_INSTALL_CMD]`) so formatting and secret scanning catch issues before push.
6. Confirm baseline health:
   ```sh
   [FORMAT_CHECK_CMD] && [LINT_CMD] && [TYPECHECK_CMD] && [TEST_UNIT_CMD]
   ```

## 1.3 Branching Strategy & Naming

`[DEFAULT_BRANCH]` is protected: direct pushes, force-pushes, and unreviewed merges are prohibited.

| Branch Type | Format | Example | Lifetime |
| :--- | :--- | :--- | :--- |
| Feature | `feat/<issue-id>-<short-kebab>` | `feat/142-offline-conflict-banner` | Delete on merge |
| Bug fix | `fix/<issue-id>-<short-kebab>` | `fix/189-atomic-rename-win-lock` | Delete on merge |
| Refactor / Perf | `refactor/<scope>-<short-kebab>` / `perf/<scope>-<short-kebab>` | `perf/search-bounded-cache` | Delete on merge |
| Security (non-public) | Private GHSA fork/branch per `docs/SECURITY_AND_COMPLIANCE.md` §A | *(never push unpatched details publicly)* | Delete post-advisory |
| Documentation | `docs/<short-kebab>` | `docs/sync-architecture-ipc` | Delete on merge |
| Test / Chore / CI | `test/...` \| `chore/...` \| `ci/...` | `ci/pin-action-shas` | Delete on merge |
| Release / Hotfix | `release/vX.Y` \| `hotfix/vX.Y.Z-<slug>` | `hotfix/v1.4.1-archive-cap` | Per §5 |

Keep branches rebased cleanly on `[DEFAULT_BRANCH]` (or update via merge commit if shared with multiple reviewers). Never rewrite published shared history with `git push --force` — use `--force-with-lease` strictly on personal feature branches.

## 1.4 Commit Message Specification (Conventional Commits 1.0)

Every commit (and squash-merge PR title) must follow Conventional Commits:

```text
<type>(<optional-scope>)<!>: <imperative summary, <= 72 chars, no trailing period>

<optional body explaining WHY, constraints, trade-offs, and invariants>

<optional footers>
Refs: #123
Closes: #456
BREAKING CHANGE: <concrete break and migration summary>
Co-authored-by: Name <email>
```

### Allowed Types

| Type | SemVer Impact | When to Use |
| :--- | :---: | :--- |
| `feat` | `MINOR` | New user-facing or API capability |
| `fix` | `PATCH` | Bug fix (includes security fixes unless breaking) |
| `perf` | `PATCH` | Measurable performance/memory/CLS improvement |
| `refactor` | None | Behavior-preserving internal restructuring |
| `docs` | None | Documentation-only changes |
| `test` | None | Adding/correcting tests without prod code changes |
| `build` / `ci` | None | Build system, packaging, or CI pipeline edits |
| `chore` | None | Maintenance, dependency bumps (if non-functional), repo hygiene |
| `revert` | Varies | Reverts a prior commit (include reverted SHA in body) |
| `!` / `BREAKING CHANGE:` | `MAJOR` | Incompatible API, CLI, schema, IPC, or config contract change |

*Rules:*
- Keep commits atomic (one logical intent per commit). Never mix formatting sweeps with behavioral changes.
- Reference issue numbers, spec IDs (`FR-*`, `TH-*`), or ADRs when applicable.
- Sign commits (`git commit -S`) if required by repository policy `[SIGN_COMMITS_POLICY]`.

## 1.5 Pull Request Workflow & Sizing Limits

### 1.5.1 PR Sizing Guidelines

Smaller PRs uncover real defects faster and lower revert blast radius.

| Tier | Hand-Written Diff Size (excl. lockfiles/snapshots/generated) | Guidance |
| :--- | :--- | :--- |
| **Ideal (`XS` / `S`)** | `<= 250` lines | Fast review; lowest defect escape rate |
| **Acceptable (`M`)** | `251–500` lines | Single cohesive vertical slice or feature + tests |
| **Large (`L`)** | `501–1000` lines | Add a reviewer guide explaining commit-by-commit reading order |
| **Oversized (`XL`)** | `> 1000` lines | **Split into stacked/phased PRs** unless generated/mechanical migration or approved by `[TECH_LEAD]` |

### 1.5.2 Submission Rules
1. Open as **Draft** while iterating or awaiting feedback.
2. Fill out the PR Template (§2.1) **completely** — no deleted sections, no empty Verification Ledger.
3. Keep unrelated cleanup out of your diff (`RULE-10`).
4. Ensure CI passes **and** every unexecuted check is honestly logged as `Unverified` with the exact command.
5. Disclose AI-assisted generation transparently if substantial logic was generated, and confirm you audited every line against `RULE-01..14`.
6. Squash-merge is default (`[MERGE_STRATEGY]`) so `[DEFAULT_BRANCH]` preserves a clean linear history.

## 1.6 Code Review SLAs & Multi-Lens Review Rubric

### 1.6.1 Review Turnaround SLAs

| PR Class | First Triage SLA | Substantive Review SLA | Required Approvals |
| :--- | :---: | :---: | :--- |
| `SEV-0` / `SEV-1` hotfix | `<= 30 min` | `<= 2h` | `1` Maintainer + `[SECURITY_LEAD]` (or delegate) |
| Small PR (`XS` / `S`) | `<= 1 business day` | `<= 2 business days` | `1` CODEOWNER |
| Standard PR (`M` / `L`) | `<= 1 business day` | `<= 3 business days` | `1–2` CODEOWNERS |
| Security / Auth / Crypto / Archive / CI | `<= 1 business day` | `<= 3 business days` | `1` CODEOWNER + `[SECURITY_LEAD]` |
| Breaking Change / ADR / DB Migration | `<= 2 business days` | `<= 5 business days` | `[TECH_LEAD]` + affected owners |

### 1.6.2 Multi-Lens Review Rubric

Reviewers evaluate non-trivial PRs across **5 independent lenses** (aligned with `AGENTS.md` §9):

1. **Correctness & Edge Cases:** Empty/null/Unicode/boundary inputs, partial failure recovery, idempotency, state-machine illegal transitions.
2. **Security & Privacy:** Trust boundaries (`TB-01..08`), authZ/tenant isolation, archive/XML/HTML/SVG validation, zero secrets/PII in logs or fixtures (`docs/SECURITY_AND_COMPLIANCE.md` §B & §C).
3. **Architecture & Maintainability:** Layer direction (`L0–L4`), atomic writes, timeouts/bounded retries, disposal/teardown, zero dead code, doc-sync completeness.
4. **Performance, Resilience & UX:** Blocking work off UI thread, memory/bundle budgets, offline/degraded behavior, accessibility, zero-CLS geometry (`docs/SPEC.md` §2.9).
5. **Testability & Honesty:** Deterministic failure-path & regression tests, zero fake live mocks, zero weakened assertions, accurate `Unverified` Ledger.

### 1.6.3 Defect Triage Convergence (`Unanimous` / `Majority` / `Unique`)

| Tier | Definition | Merge Policy |
| :--- | :--- | :--- |
| **`Unanimous`** | Flagged by all active review lenses/reviewers. | **Mandatory blocker.** Fix and re-verify before merge. Zero waivers for security/data-loss defects. |
| **`Majority`** | Flagged by `> 50%` of active review lenses/reviewers. | **Fix-before-merge default.** Deferral requires linked tracking issue + written rationale + maintainer sign-off. |
| **`Unique`** | Flagged by a single lens/reviewer. | **Triage objectively:** fix if reproducible bug/spec breach/risk; otherwise reply with concise technical evidence or file follow-up issue. |

**Comment Prefixes (to keep feedback clear and kind):**
- `[blocker]` — violates `RULE-01..14`, correctness, security, data durability, or spec contract; must resolve before merge.
- `[suggestion]` — concrete improvement worth considering; author may accept or decline with brief rationale.
- `[question]` — seeking clarification on intent or edge case before deciding.
- `[nit]` — optional polish; never blocks merge.

## 1.7 Coding, Error-Handling & AI-Hygiene Standards

Full authoritative rules live in `AGENTS.md` §2 & §5; multi-language code patterns live in `AGENTS.md` §6.1. Every PR must satisfy:

- **Zero silent errors (`RULE-01`):** No empty `catch {}`, `let _ = ...`, `.catch(() => {})`, or `except: pass`. Propagate or explicitly handle with structured `AppError` (`code`, `category`, `message`, `retryable`, `traceId`).
- **Zero dynamic execution (`RULE-02`):** No `eval()`, `new Function()`, unsafe deserializers, raw SQL concatenation, or `shell: true` with untrusted inputs.
- **Zero fake mocks in live code (`RULE-03`):** Test doubles belong strictly in `[TESTS_DIR]/`.
- **Atomic persistence (`RULE-04`):** Temp file → flush/fsync → atomic rename → cleanup on failure.
- **Timeouts, retries & teardown (`RULE-05`, `RULE-06`):** Explicit deadlines + abort propagation + bounded jittered retry on transient/idempotent ops only + deterministic cleanup in `finally`/`defer`/`Drop`.
- **Strict validation (`RULE-07`):** Allowlist schemas, canonical path containment, archive ratio/size/entry/header checks, XXE disabled, HTML/SVG sanitization.
- **Project isolation (`RULE-08`):** Scope caches, queries, and paths by `workspaceId`/`tenantId`.
- **Typed contracts & UI stability (`RULE-14`):** Update `[SRC_DIR]/core/` first for cross-layer contract changes; lock skeleton and content dimensions for `CLS = 0.00`, use `tabular-nums` for dynamic readouts, and honor `prefers-reduced-motion` (`docs/SPEC.md` §3).
- **Formatting & lints:** Never submit global `eslint-disable`, `@ts-ignore`, `#[allow(...)]`, or `# noqa`. Narrow per-line suppressions require a reason and issue link.

## 1.8 Testing & Documentation Expectations

### 1.8.1 Test Requirements
- **Bug fixes:** Add a regression test that fails prior to your fix and passes after (`test_reg_[ISSUE_ID]_...`).
- **New features / branches:** Cover happy path, boundary edges, and error/timeout/authZ-denial paths.
- **Schema/IPC/parser changes:** Add contract tests and, for untrusted parsers, hostile/fuzz cases (§4.3.7).
- **UI changes:** Confirm keyboard navigation, `axe` scan, and CLS budget (`<= [MAX_CLS]`).
- **No skipped hacks:** Never add `.skip` / `#[ignore]` to bypass failures; follow the flaky quarantine policy (§4.9).

### 1.8.2 Documentation Sync
Update every impacted section across the 5 canonical docs in the **same PR** per the Doc-Sync Matrix in `AGENTS.md` §8 (`AGENTS.md`, `README.md`, `docs/SPEC.md`, `docs/SECURITY_AND_COMPLIANCE.md`, `docs/WORKFLOW_AND_TESTING.md`).

If your change adds a user-visible feature, fix, breaking change, or security patch, add a line under `## [Unreleased]` in `README.md` §11 (Changelog).

## 1.9 Adding Dependencies

Follow the 7-step anti-"slopsquatting" verification protocol in `AGENTS.md` §6.2 and license intake checklist in `docs/SECURITY_AND_COMPLIANCE.md` §D.3 before adding any package. Before opening a PR that modifies `[LOCKFILE]` or package manifests, include answers to all 6 points in your PR description:
1. Why standard library or existing approved dependencies are insufficient.
2. Exact package name, pinned version, and maintenance health.
3. License compatibility (`SPDX` verified via `[LICENSE_AUDIT_CMD]`).
4. Install-script risk (`postinstall`, `build.rs`, native binary download).
5. Transitive dependency count and bundle/binary footprint delta.
6. `[AUDIT_CMD]` result confirming zero unwaived `CVSS >= 7.0` CVEs.
7. **Copied UI Registry Components (`shadcn` / `jsrepo` / `@aceternity` / `@react-bits`):** Review the full fetched `.js`/`.jsx`/`.ts`/`.tsx`/`.css` diff for `RULE-01..14`, `prefers-reduced-motion`, zero-CLS slot dimensions, GSAP (`gsap.context().revert()`) / WebGL (`ogl`, `three`) disposal cleanup, bundle delta (especially for 3D/canvas/shader components like `globe` or React Bits Backgrounds), and upstream usage/license terms including **`gsap`** (`docs/SECURITY_AND_COMPLIANCE.md` §B.9.2 & §D.4).

## 1.10 Deprecation Policy

Removing or changing public APIs, IPC commands, CLI flags, config keys, or stored schemas requires a structured deprecation window:

1. **Announce:** Record in `README.md` §11 (Changelog) under `### Deprecated` and add inline doc/runtime deprecation warnings (once per session — never log-spam) naming the replacement and target removal version.
2. **Minimum Window:**
   - Public libraries/APIs/CLI/IPC: at least **`[DEPRECATION_MINORS]`** minor releases or **`[DEPRECATION_MONTHS]`** months (whichever is longer), removed only in a `MAJOR` version.
   - Stored schemas: maintain forward migration support from at least `[PREVIOUS_N_RELEASES]` prior releases (`docs/SPEC.md` §5).
   - Emergency security exception: vulnerable behaviors may be removed immediately with a `SECURITY` advisory in `README.md` §11 and `docs/SECURITY_AND_COMPLIANCE.md` §A.
3. **Migration Guide:** Provide concrete before/after snippets and rollback guidance before removal.

## 1.11 Release Handoff Checklist

Release managers and contributors handing off a release tag verify:

- [ ] All milestone `P0` issues closed; zero open `Unanimous` defects; all `Majority` waivers recorded.
- [ ] `README.md` §11 (Changelog) updated: `[Unreleased]` rolled to `[X.Y.Z] - YYYY-MM-DD` with migration notes & security advisories.
- [ ] Full CI pipeline green on the release commit (or exact missing platforms/checks explicitly listed as `Unverified`).
- [ ] Dependency floor audit (`[AUDIT_CMD]`), license audit (`[LICENSE_AUDIT_CMD]`), and SBOM (`[SBOM_CMD]`) generated and archived.
- [ ] Artifact signing/notarization verified via `[SIGN_VERIFY_CMD]` (or explicitly held if keys unavailable).
- [ ] Rollback procedure and SRE alerts verified (§5).
- [ ] `docs/SECURITY_AND_COMPLIANCE.md` §A.1 supported versions matrix updated if branching/EOLing a minor line.
- [ ] Final release Honest Verification Ledger attached to release tag/notes.

---

# §2 Pull Request & Issue Intake Templates

> Copy the relevant subsection when opening a GitHub PR or issue (unbundled platform templates under `.github/` may mirror these verbatim if desired).

## 2.1 Pull Request Template

### Summary
- **Primary Intent:** *(concise explanation of WHAT changed and WHY; include root cause for bug fixes)*
- **Related Issue(s) / Spec IDs:** Closes # / Refs # / `FR-*` / `NFR-*` / `TH-*` / `ADR-*`
- **Reviewer Reading Guide (if diff > 500 lines):**

### Change Type
- [ ] `feat` — New user-facing or API capability (`MINOR`)
- [ ] `fix` — Bug fix (`PATCH`) — includes failing-before-fix regression test
- [ ] `perf` — Performance / memory / bundle / CLS improvement
- [ ] `refactor` — Behavior-preserving restructuring
- [ ] `security` — Vulnerability fix / hardening (do **not** leak unpatched exploit details)
- [ ] `docs` — Documentation only
- [ ] `test` — Test coverage / harness / fixture update
- [ ] `build` / `ci` / `chore` — Tooling, deps, CI pipeline

### Architectural, Compatibility & Breaking Impact
- [ ] No breaking changes (`API`, `CLI`, `IPC`, `DB schema`, `config`, `plugin ABI`)
- [ ] **Breaking change** — requires `BREAKING CHANGE:` footer, `README.md` §11 migration guide, and ADR (§8)
- [ ] **New/updated dependency** — lockfile updated; intake checklist completed:
  - *Why stdlib/existing deps are insufficient:*
  - *Package, pinned version, SPDX license, CVE audit status:*
  - *Install-script / bundle-size impact:*
- [ ] **DB / Storage migration** — append-only migration, verified pre-migration backup, newer-schema downgrade guard (`docs/SPEC.md` §5)
- [ ] **Doc-sync completed (`AGENTS.md` §8):** list every updated doc (`AGENTS.md`, `README.md`, `docs/SPEC.md`, `docs/SECURITY_AND_COMPLIANCE.md`, `docs/WORKFLOW_AND_TESTING.md`):
  - Updated docs:
  - N/A reason (if none):

### Security, Durability & AI-Hygiene Checklist (`AGENTS.md` `RULE-01..14`)
Mark every box honestly (`[x]` verified, or note `N/A — <reason>`). Do not check unverified boxes.
- [ ] **Zero silent errors (`RULE-01`):** No empty `catch {}`, `let _ = ...`, `.catch(() => {})`, or `except: pass`.
- [ ] **Zero dynamic execution (`RULE-02`):** No `eval()`, `new Function()`, unsafe deserializers, raw SQL interpolation, or `shell: true`.
- [ ] **Zero fake mocks in live code (`RULE-03`):** No hardcoded stubs, `return true` auth/license bypasses, or mock clients in `[SRC_DIR]/`.
- [ ] **Atomic persistence (`RULE-04`):** Mutations write to sibling temp → fsync → atomic rename → cleanup on error.
- [ ] **Timeouts & bounded retries (`RULE-05`):** Explicit deadlines, abort propagation, jittered bounded retry for idempotent transient ops only.
- [ ] **Clean disposal (`RULE-06`):** Timers, FDs, sockets, listeners, workers, DB handles released deterministically on success/error/cancel.
- [ ] **Strict input & archive validation (`RULE-07`):** Allowlist schema, zip-slip/zip-bomb/header/symlink guards, XXE off, HTML/SVG sanitized.
- [ ] **Layer & workspace isolation (`RULE-08`):** Respects `L0–L4` dependency direction; caches/queries/paths scoped by `workspaceId`/`tenantId`.
- [ ] **Fail closed (`RULE-09`):** AuthZ, signature, schema, and migration failures deny/abort safely.
- [ ] **Tight scope (`RULE-10`):** Zero unrelated reformatting, weakened assertions, skipped tests, or broad lint suppressions.
- [ ] **Zero secrets or PII (`RULE-11`):** No credentials, tokens, or real user data in code, fixtures, logs, or error DTOs.
- [ ] **Zero-CLS UI & states (`RULE-14`):** Skeleton/content dimensions locked (`CLS <= [MAX_CLS]`), `tabular-nums` on dynamic metrics, `prefers-reduced-motion` honored, no layout-shifting banners, and explicit `LoadState` handling (`uninitialized | loading | ready | degraded | offline | conflict | error`).
- [ ] **AI-assisted code audited:** *(check or write `N/A — human-authored`)* I reviewed every AI-generated line, edge case, and dependency.

### Multi-Lens Self-Review & Defect Convergence (`AGENTS.md` §9)
- [ ] **Unanimous** defects resolved and re-verified (`0` open)
- [ ] **Majority** defects resolved or waived with tracking issue + maintainer sign-off
- [ ] **Unique** findings triaged (fixed or justified)

### Metrics, Screenshots & Artifacts *(N/A for non-UI/non-perf PRs)*

| Metric / View | Before (`[DEFAULT_BRANCH]`) | After (this PR) | Budget / Ceiling | Evidence (screenshot / trace / link) |
| :--- | :---: | :---: | :---: | :--- |
| Bundle size (compressed) | `[KB]` | `[KB]` | `[BUNDLE_BUDGET_KB]` KB | |
| Binary / Installer size | `[MB]` | `[MB]` | `[BINARY_BUDGET_MB]` MB | |
| Cold / Warm startup (p95) | `[MS]` | `[MS]` | `[COLD_START_MS]` ms | |
| Peak memory (`[MAX_DATASET_SIZE]`) | `[MB]` | `[MB]` | `[PEAK_RAM_MB]` MB | |
| CLS (boot / hydrate / error) | `[SCORE]` | `[SCORE]` | `<= [MAX_CLS]` (`0.00` target) | |
| Visual / A11y (`axe`, Light/Dark, RTL) | — | — | `0` critical/serious | |

### Rollback & Recovery Plan
- **Revert Safety:** Can this PR be cleanly reverted with `git revert <sha>`? (`Yes` / `No — explain`)
- **Feature Flag / Kill Switch:** `[FLAG_NAME or N/A]`
- **Data / Migration Rollback:** `[Restore backup <store>.bak-v<old> / N/A]`
- **Post-Deploy Verification Signal:** `[Health check / metric / log event to confirm healthy rollout]`

### Mandatory Honest Verification Ledger (`RULE-13`)
> Mark a check `Verified (Pass)` **only** if executed on the current PR head SHA with exit code `0`. Every unexecuted check **must** remain `Unverified` with exact command and prerequisite.

| Check | Exact Command / Procedure | Status | Evidence / Reason & Prerequisite |
| :--- | :--- | :--- | :--- |
| Format | `[FORMAT_CHECK_CMD]` | `Unverified` | *(replace with exit code & output, or state why unrun)* |
| Lint | `[LINT_CMD]` | `Unverified` | |
| Typecheck | `[TYPECHECK_CMD]` | `Unverified` | |
| Architecture Boundary Lint | `[ARCH_LINT_CMD]` | `Unverified` | |
| Unit Tests | `[TEST_UNIT_CMD]` | `Unverified` | |
| Contract Tests | `[TEST_CONTRACT_CMD]` | `Unverified` | |
| Integration Tests | `[TEST_INTEGRATION_CMD]` | `Unverified` | |
| Fuzz Smoke | `[FUZZ_SMOKE_CMD]` | `Unverified` | |
| E2E / Visual / A11y / CLS | `[TEST_E2E_CMD]` | `Unverified` | |
| Production Build | `[BUILD_CMD]` | `Unverified` | |
| Secret Scan | `[SECRET_SCAN_CMD]` | `Unverified` | |
| Security / SAST Scan | `[SEC_SCAN_CMD]` | `Unverified` | |
| Dependency Floor Audit | `[AUDIT_CMD]` | `Unverified` | |
| License Audit | `[LICENSE_AUDIT_CMD]` | `Unverified` | |
| Signing / Notarization | `[SIGN_VERIFY_CMD]` | `Unverified` | *(normally CI release-only)* |
| Cross-OS / Runtime Matrix | `[PLATFORM_LIST]` manual/CI | `Unverified` | *(list tested host OS + remaining untested OSes)* |

## 2.2 Bug Report Issue Template

- **Metadata:** `name: Bug Report` · `title: "fix([component]): [concise symptom]"` · `labels: ["bug", "needs-triage"]`
- **SECURITY STOP:** Do **NOT** submit security vulnerabilities, exploits, auth bypasses, credentials, or private user data in public issues. Report vulnerabilities privately via `docs/SECURITY_AND_COMPLIANCE.md` §A (`[SECURITY_EMAIL]` or `[REPO_URL]/security/advisories/new`).

1. **Classification & Severity:**
   - [ ] `SEV-0 / Critical` — Data loss/corruption, crash loop on startup, unrecoverable blocker (no workaround)
   - [ ] `SEV-1 / High` — Core `P0` workflow broken, workspace leak, severe perf/memory regression
   - [ ] `SEV-2 / Medium` — Feature broken with workaround, degraded offline/sync UX, a11y barrier
   - [ ] `SEV-3 / Low` — Minor cosmetic defect, typo, non-blocking layout/CLS flicker
   - Affected layer: `L0–L1` Core · `L2` App/Sync · `L3` Storage/DB · `L3` Import/Archive · `L3` Net/Auth · `L4` UI/A11y/i18n · Plugin/DLC · CLI/Packaging/CI
   - Related Spec ID: `FR-*` / `NFR-*` / `RULE-*`
2. **Environment Matrix:** `[PROJECT_NAME]` version/SHA *(e.g., `1.2.3` or `abc1234`)* · Install method · OS & version · CPU arch (`x64`/`arm64`) · Runtime/Browser version · Locale/RTL/Scale/Dark/Reduced Motion *(e.g., `en-US` / LTR / 125%)* · Online/Offline/Proxy · Active plugins/DLC/flags.
3. **Regression Status:** Confirmed regression (last good `[LAST_GOOD_VERSION]`) vs. pre-existing (`[FIRST_BAD_VERSION]`) · Reproducibility (`100%` / `50–99%` / `<50%` / once).
4. **Minimal Reproduction Steps:** Fewest deterministic steps using **synthetic, non-sensitive data** + workaround found (if any).
5. **Expected vs. Actual Behavior:** Reference `docs/SPEC.md` §1/§2 · exact error `code` / message / state transition / CLS jump · data intact (`Yes` / `No` / `Unknown`).
6. **Logs, Stacktraces & Artifacts Checklist:** Redact secrets/tokens/emails/paths (`<HOME>/...`) first · correlation `traceId` · error `code`/`category` · redacted logs · screenshot/CLS trace · synthetic repro fixture · redacted diagnostic bundle.
   ```text
   Paste redacted logs, error output, or exact stacktrace here.
   ```
7. **Verification Notes *(optional)*:** Reproduced on `[HOST_OS]` (`[EXACT_CMD]`) · unverified platforms (`[PLATFORM_LIST]`) · candidate fix PR.

## 2.3 Feature Request / Proposal Issue Template

- **Metadata:** `name: Feature Request / Proposal` · `title: "feat([component]): [concise proposal]"` · `labels: ["enhancement", "needs-triage"]`
- **Guideline:** Frame proposals around concrete user problems and measurable outcomes. Changes affecting trust boundaries, persistence engines, licensing, breaking APIs, or `RULE-01..14` waivers require an ADR (§8, saved as `docs/adr/NNNN-kebab-title.md` *(unbundled when created)*).

1. **Problem Statement & Evidence:** Friction today · Target persona (`docs/SPEC.md` §1: `PER-01` Operator / `PER-02` Power User / `PER-03` Admin / `PER-04` Integrator) · Current workaround & gap · Evidence (reports, metrics, `#...`).
2. **User Value & Success Metrics:** One-sentence outcome · Measurable signal · Proposed priority (`P0` / `P1` / `P2`).
3. **Proposed Design:** High-level approach · Zero-CLS UX (skeleton, empty state, offline banner, keyboard flow, error fallback with `traceId`) · Rejected alternatives A & B · Requires ADR (`Yes` / `No`).
4. **Explicit Non-Goals (Out of Scope):** Keep tight (`RULE-10`).
5. **Affected Modules, Contracts & Documentation:** Layers (`L0–L4`, `[NATIVE_OR_PLUGIN_DIR]/`, `.github/workflows/`) · Contracts (API/IPC `schemaVersion`, DB schema `docs/SPEC.md` §5, env vars `README.md`, breaking change deprecation window §1.10) · New deps (SPDX, install-script risk, size) · Docs to sync across the 5 canonical files (`AGENTS.md` §8).
6. **Impact Matrix:**

   | Dimension | Assessment & Mitigations Required |
   | :--- | :--- |
   | **Security (`docs/SECURITY_AND_COMPLIANCE.md` §B)** | New trust boundary (`TB-*`)? Untrusted input/archive/URL/HTML parser? AuthZ / `workspaceId` scoping? Fail-closed path? |
   | **Privacy (`docs/SECURITY_AND_COMPLIANCE.md` §C)** | New personal data collected/stored/logged/egressed? Export/deletion (`FR-009`) updated? Opt-in required? |
   | **Durability & Error Handling (`RULE-01..06`)** | Atomic writes? Timeouts, bounded retries, abort cancellation, clean teardown? Degraded/offline behavior? |
   | **Performance & Budgets (`NFR-P*`, `NFR-R*`)** | Startup, latency, bundle/binary size, RAM, or cache bounds impact? |
   | **Accessibility & i18n (`NFR-X*`)** | Keyboard parity, focus, ARIA, contrast, RTL, `+35%` expansion, `prefers-reduced-motion`? |
   | **Licensing / Isolation** | Keeps core open/export functional without optional plugin/DLC? Compatible SPDX? |

7. **Acceptance Criteria (Given / When / Then):** `AC-1` Happy Path · `AC-2` Boundary/Validation (fail closed, zero partial mutation) · `AC-3` Failure/Offline/Timeout · `AC-4` Durability/Disposal · `AC-5` UI/A11y/CLS (`CLS <= [MAX_CLS]`).
8. **Proposed Test & Rollout Plan:** Unit/Property · Integration/Fault-Injection/Archive · Contract/Fuzz · E2E/Visual/A11y/CLS (journeys mapped to `AC-*`) · Feature flag & rollback · Expected pre-merge `Unverified` checks.

---

# §3 Code of Conduct

## 3.1 Our Pledge

We, the maintainers and contributors of `[PROJECT_NAME]`, pledge to make participation in our project and community a harassment-free, respectful, and inclusive experience for everyone — regardless of age, body size, visible or invisible disability, ethnicity, sex characteristics, gender identity and expression, level of experience, education, socio-economic status, nationality, personal appearance, race, caste, color, religion, or sexual identity and orientation.

We commit to acting and interacting in ways that uphold technical rigor **and** human dignity across every interaction.

## 3.2 Scope

This Code of Conduct applies to **all project spaces**, both online and offline, including:
- Git repositories, issues, pull requests, code reviews, commit messages, discussions, and wikis.
- Official chat servers, forums, mailing lists, social accounts, and community calls.
- Events, hackathons, workshops, or conferences where an individual represents `[PROJECT_NAME]`.
- Private communications directly involving project conduct, contributor disputes, or maintainer duties.

## 3.3 Expected Community Standards

Examples of behavior that fosters a healthy engineering community include:
- Giving and receiving **constructive, evidence-based technical feedback** (critique code and ideas, never people).
- Respecting different levels of experience and onboarding newcomers patiently.
- Taking responsibility for mistakes, acknowledging impact, apologizing sincerely, and correcting course.
- Prioritizing the safety, durability, and trustworthiness of `[PROJECT_NAME]` users over personal ego.
- Being transparent about uncertainty, limitations, and `Unverified` claims.
- Respecting personal boundaries, privacy, and confidential reporting channels.

## 3.4 Unacceptable Behavior

The following behaviors are prohibited in all project spaces:
- **Harassment & Discrimination:** Slurs, demeaning remarks, derogatory jokes, unwelcome sexual attention or advances, stalking, intimidation, or targeted hostility based on protected or personal characteristics.
- **Personal Attacks & Trolling:** Insults, name-calling, dogpiling, bad-faith derailment, or sustained disruption of technical discussions.
- **Privacy Violations (Doxxing):** Publishing or threatening to publish another person's private information (physical/email address, phone number, employer, private messages, or credentials) without explicit consent.
- **Retaliation:** Punishing, blacklisting, or harassing anyone who reports a violation or participates in a conduct review in good faith.
- **Security/Integrity Abuse:** Deliberately introducing malicious code, social-engineering maintainers, or weaponizing community channels to pressure disclosure of unpatched vulnerabilities (use `docs/SECURITY_AND_COMPLIANCE.md` §A instead).
- **Other Unprofessional Conduct:** Any behavior that would reasonably be considered inappropriate in a professional open-source or engineering workplace.

## 3.5 Reporting Channels

If you experience, witness, or become aware of unacceptable behavior, report it promptly via the safest available channel:

| Channel | Contact | Who Receives It | Notes |
| :--- | :--- | :--- | :--- |
| Primary Conduct Email | `[CONDUCT_EMAIL]` | Conduct Committee (`[CONDUCT_TEAM_HANDLES]`) | Preferred for confidential reports |
| Encrypted Report *(optional)* | `[CONDUCT_PGP_KEY_ID]` / `[CONDUCT_PGP_FINGERPRINT]` | Conduct Committee Lead | Use for high-sensitivity attachments |
| Conflict-of-Interest Fallback | `[CONDUCT_ESCALATION_EMAIL]` | `[ORG_OMBUDS_OR_EXTERNAL_MEDIATOR]` | Use if the report involves a Conduct Committee member or lead maintainer |

### What to Include in a Report (Helpful, Not Required)
- Approximate date, time, and platform/space where the incident occurred.
- Links, screenshots, commit/PR/issue IDs, or quoted excerpts (if safe to capture).
- Names/handles of individuals involved and any witnesses.
- Brief description of the behavior and any immediate safety concerns.

*Emergency note:* If anyone faces immediate physical danger, contact local emergency services first.

## 3.6 Confidential Triage & Investigation Process

Every report is handled strictly on a **need-to-know basis**:
1. **Acknowledgment (`<= [COC_ACK_HOURS]` hours, target `24–48h`):** Acknowledge receipt privately, confirm who is handling the case, and state expected timeline.
2. **Conflict Check:** Any Conduct Committee member named in, closely affiliated with, or witnessing the report **must recuse immediately**.
3. **Interim Safety Measures (if urgent):** Temporarily mute, lock thread, or suspend access during review when ongoing harm is plausible.
4. **Fact-Finding (`<= [COC_REVIEW_DAYS]` business days, target `5–10`):** Review logs, artifacts, and context; invite the reporter and (when safe and appropriate without exposing the reporter to retaliation) the reported party to share their account privately.
5. **Decision & Proportional Action:** Select the appropriate rung from the Graduated Enforcement Ladder (§3.7) based on severity, intent/impact, pattern of prior conduct, and willingness to repair harm.
6. **Notification:** Inform the reporter of outcome status (respecting others' privacy) and inform the reported party of the specific violation, enforcement action, duration, reinstatement criteria, and appeal path.
7. **Recordkeeping:** Retain minimal anonymized/access-restricted case records for `[COC_RETENTION_MONTHS]` months solely to identify repeat patterns and audit fairness. Delete raw sensitive evidence after retention expiry.

## 3.7 Graduated Enforcement Ladder

Decisions consider severity and history; severe incidents may jump directly to Level 3 or Level 4.

| Level | Action | Typical Trigger | Community Visibility | Reinstatement / Exit Criteria |
| :---: | :--- | :--- | :--- | :--- |
| **1 — Correction** | Private written warning | Isolated minor lapse, inappropriate wording, tone breach | Private | Acknowledge guideline + refrain from repetition |
| **2 — Warning** | Formal written warning + behavioral conditions | Repeated Level 1 lapses, disrespectful review attack, single moderate incident | Private | Defined cooling-off period (`[L2_COOLING_DAYS]`, e.g., `14–30d`) + demonstrated compliance |
| **3 — Temporary Ban** | Time-boxed suspension from all project spaces (`[L3_BAN_RANGE]`, e.g., `30–90d`) | Sustained harassment, severe disrespect, retaliation threat, ignored Level 2 warning | Private (brief neutral notice only if disrupting public thread) | Zero contact/evasion during ban + written acknowledgment before return review |
| **4 — Permanent Ban** | Permanent removal from repos, chats, events, and maintainer roles | Severe harassment, hate speech, doxxing, threats, sexual misconduct, malicious sabotage | Brief factual notice if public safety warrants (zero victim PII) | Not eligible for reinstatement unless overturned on formal appeal |

## 3.8 Appeals Process

Either party (reported individual, or reporter alleging procedural failure) may appeal an enforcement decision within **`[COC_APPEAL_DAYS]` calendar days** (default `14`) by emailing `[CONDUCT_APPEAL_EMAIL]`:
- Provide the case ID (if shared), the specific decision or process contested, and any new verifiable evidence not available during initial review.
- Appeals are reviewed by **uninvolved reviewers** (different individuals from the original decision-makers, or `[CONDUCT_ESCALATION_EMAIL]` when committee is small).
- Target resolution: **`<= [COC_APPEAL_SLA_DAYS]` business days** (default `10`). Outcomes: *Uphold*, *Modify*, or *Overturn*. One appeal decision is final unless materially new evidence emerges.

## 3.9 Maintainer Accountability

Maintainers and project leads are held to a **higher standard**, not exempt from this Code:
- Maintainers may not use commit rights, moderation tools, or PR merge control to bully, retaliate, or silence good-faith disagreement.
- Reports involving maintainers route automatically around the named maintainer via `[CONDUCT_ESCALATION_EMAIL]`.
- Sustained maintainer violations may result in suspension or revocation of maintainer/admin privileges.
- At least annually, maintainers review anonymized enforcement summaries and update response SLAs, contacts, and escalation paths to ensure this Code remains active and trustworthy.

## 3.10 Attribution

Adapted from principles established by the [Contributor Covenant 2.1](https://www.contributor-covenant.org/version/2/1/code_of_conduct.html), extended with concrete confidentiality, conflict-of-interest, SLA, appeals, and maintainer-accountability controls.

---

# §4 Testing, Verification & Quality Gate Specification

| Field | Value |
| :--- | :--- |
| Document Version | `[TEST_DOC_VERSION]` (e.g., `1.0.0`) |
| QA / Tech Owners | `[QA_LEAD]` · `[TECH_LEAD]` |
| Companion Docs | `AGENTS.md` · `docs/SPEC.md` · `docs/SECURITY_AND_COMPLIANCE.md` · §5 (this file) |

## 4.1 Testing Philosophy & Core Invariants

1. **Test Behavior & Invariants, Not Implementation Trivia:** Refactors that preserve behavior must not break tests.
2. **Real Boundaries Over Tautological Mocks:** Mock external unstable networks in unit tests, but exercise real filesystems, DB engines, serializers, parsers, and archive extractors in integration tests.
3. **Zero Fake Live Paths:** Test doubles live exclusively inside `[TESTS_DIR]/` (`RULE-03`).
4. **Deterministic & Isolated:** Every test runs identically in any order, on any developer machine or CI runner, with zero shared mutable global state.
5. **Failure Paths Are First-Class:** Test invalid inputs, boundary edges, timeouts, aborts, `ENOSPC`, corrupt data, and denied authZ alongside happy paths.
6. **Honest Reporting:** An unexecuted test or platform cell is **`Unverified`** — never inferred as passing.

## 4.2 Test Pyramid & Coverage Targets

```text
                /\
               /E2E\          ~5–10%  Critical user journeys, offline, upgrade, CLS
              /------\
             /Contract\       ~10%    IPC/API/schema/plugin compat & negative authZ
            /----------\
           /Integration \     ~20–25% Real DB/FS/atomic writes/archive/fault inject
          /--------------\
         /  Unit + Prop   \   ~60%    Pure domain logic, state machines, edge bounds
        /------------------\
  [Cross-Cutting Lanes: Fuzz/Security · Visual/A11y/CLS · Perf/Soak · Native Matrix]
```

| Layer | Target Share | Per-Run Budget | Coverage Target (`[PLACEHOLDER]`) | Mock Policy | Trigger |
| :--- | :---: | :---: | :--- | :--- | :--- |
| **Unit** | ~60% | `< 1–3 min` | Line `>= [UNIT_LINE_COV]%` (e.g., `85%`); Branch `>= [UNIT_BRANCH_COV]%` (e.g., `80%`); `core/` `>= 90%` | Fake ports/clock/RNG only | Every commit / PR |
| **Property-Based** | Included in Unit | `< 60s` (CI); deep nightly | Key round-trip, state-machine & math invariants | Pure | PR + deep nightly |
| **Integration** | ~20–25% | `< 5 min` | Every adapter, migration, atomic write & parser path | Real local DB/tempdir/loopback; external 3rd party stubbed | Every PR |
| **Contract / Schema** | ~10% | `< 2 min` | 100% IPC commands, public APIs, stored schema versions, plugin manifests | Schema validators + recorded contracts | Every PR |
| **Fuzz / Security Negative** | Dedicated lane | `2–5 min` smoke; `>= 30m` nightly | Every `TH-*` control, archive/XML/HTML/SVG parser, URL/path validator | Hostile corpora | PR smoke + Nightly |
| **E2E / System** | ~5–10% | `< 10 min` | 100% `P0` `FR-*` journeys + auth/offline/degraded flows | Minimal (sandboxed test env) | PR (core subset) / Release |
| **Visual / A11y / CLS** | Dedicated lane | `< 5 min` | Key screens × viewports × themes × loading/error states | Deterministic fonts & data | PR (critical) / Nightly |
| **Performance / Soak** | Dedicated lane | `5–30 min` | All `NFR-P*` & `NFR-R*` budgets | Baseline runner hardware | Nightly / Release |

*Coverage anti-gaming rule:* Unasserted execution tests (calling code purely to tick coverage counters) fail review. Critical modules (`auth`, `archive`, `atomic storage`, `crypto`) also target mutation testing score `>= [MUTATION_TARGET]%` on nightly runs where tooling supports it.

## 4.3 Testing Strategies by Layer

### 4.3.1 Unit Testing
- Mirror `[SRC_DIR]/` inside `[TESTS_DIR]/unit/`.
- Follow **Arrange → Act → Assert** with one clear behavioral contract per test.
- Cover table-driven cases: normal, empty, single-element, max-boundary, max+1, Unicode/emoji/RTL, NUL/control chars, NaN/Infinity/negative, and error branches.
- *Anti-pattern:* Asserting `expect(mockRepo.save).toHaveBeenCalledTimes(1)` without verifying state, validation, or error propagation.
- *Required pattern:* Using an in-memory contract-tested fake repository, invoking the use-case, asserting persisted domain state, emitted event, returned `Result`, **and** asserting rejected input leaves stored state untouched.

### 4.3.2 Integration Testing
Use ephemeral temp directories (`mkdtemp` with guaranteed teardown) and isolated ephemeral DB instances/schemas per test worker. Mandatory integration suites:
1. **Atomic Write & Durability:** Write → verify byte-exact content + mode (`0o600`) + zero orphaned `.tmp` files; simulate failure mid-write and verify prior revision intact.
2. **Migrations:** Migrate from **every** supported prior schema fixture (`v1`, `v2`, …) → verify backup created → verify data integrity → verify newer-schema downgrade refuses writes cleanly.
3. **Archive Safety:** Run synthetic malicious fixtures (zip-slip `../`, absolute path, Windows reserved name, symlink entry, duplicate case-folded entry, mismatched CRC/header, zip-bomb ratio trigger, nested zip, oversized entry) → assert staging deleted and zero external bytes created.
4. **Tenant/Workspace Isolation:** Create `workspace-A` and `workspace-B`; assert searches, caches, exports, and direct ID lookups never leak across boundaries.
5. **HTTP/IPC Client Resilience:** Local loopback server testing `200`, malformed JSON, `429` + `Retry-After`, `500`/`503` transient retry cap, non-retryable `400`/`403`, slow-drip timeout, and mid-flight abort.

### 4.3.3 Contract & Schema Testing
- Validate every IPC request/response against canonical versioned JSON Schema/type definitions (including unknown-field rejection).
- Consumer-provider contract tests for `docs/SPEC.md` §4 APIs so frontend/backend skew is caught pre-deploy.
- Backwards-compatibility tests loading golden serialized files from `[PREVIOUS_N_RELEASES]` (`N >= 2`).
- Plugin/DLC manifest compatibility matrix: valid signed, unsigned, expired, tampered payload, incompatible `hostApiVersion`, excessive capability request.

### 4.3.4 End-to-End (E2E) Testing
Map every E2E spec directly to `FR-*` IDs in `docs/SPEC.md` §1:
- `E2E-01` Fresh install/boot → create workspace → primary CRUD → reload → verify persistence (`FR-001`, `FR-002`, `FR-005`).
- `E2E-02` Search/filter/sort/paginate with special characters + multi-workspace switch (`FR-003`).
- `E2E-03` Valid import + hostile archive reject + full open export round-trip (`FR-008`, `FR-009`).
- `E2E-04` Auth login, session expiry draft preservation, unauthorized cross-workspace reject, logout purge (`FR-010`–`FR-012`).
- `E2E-05` Go offline → perform queueable edit → reconnect → sync; trigger 409 conflict → resolve explicitly (`FR-013`).
- `E2E-06` Optional plugin crash containment + core export availability (`FR-014`).
- `E2E-07` Actionable error UI with `traceId` + redacted diagnostic bundle check (`FR-015`).
- `E2E-08` Keyboard-only navigation across all `P0` flows (`FR-004`, `NFR-X01`).

Keep E2E selectors resilient (`data-testid` or accessible ARIA roles/labels — never brittle CSS class chains or deep XPaths). Never use arbitrary `sleep(3000)` waits; await deterministic conditions with bounded timeouts.

### 4.3.5 Regression & Defect-Anchored Testing
- Every confirmed bug fix PR must include a test that **fails before the fix** and **passes after**.
- Name regression tests with the issue reference: `test_reg_[ISSUE_ID]_<short_behavior>`.

### 4.3.6 Property-Based & Invariant Testing
- Round-trip invariants: `decode(encode(x)) == x` across arbitrary valid generated structs.
- Idempotency: applying the same `idempotencyKey` twice produces identical final state and zero duplicate records.
- State-machine fuzzing: random valid/invalid event sequences never enter illegal states or leak resources.
- Path canonicalizer: generated weird paths never escape the sandbox root.
- Preserve failing shrunk seeds permanently as regression fixtures.

### 4.3.7 Fuzzing & Security Negative Testing
Maintain committed corpora under `[TESTS_DIR]/fuzz/corpus/` covering:
- Archive parser (zip/tar headers, compressed streams) — `TH-003`, `TH-011`.
- Structured text/XML/HTML/SVG sanitizers — `TH-010`, `TH-013`.
- URL/SSRF validator & filename normalizer — `TH-003`, `TH-010`.
- IPC/RPC envelope & JSON depth/type decoder — `TH-005`, `TH-011`.
- Policy: Every fuzzer crash saves a minimized reproducer file, becomes a permanent unit regression test, and requires root-cause fix before re-enabling merge.

## 4.4 Test Isolation, Determinism & Fixture Hygiene

| Concern | Mandatory Rule |
| :--- | :--- |
| **Filesystem** | Unique temp dir per test (`mkdtemp`); delete in `afterEach`/`Drop`/`finally`. Never write to repo root or user home. |
| **Time & Clock** | Inject controllable fake clock; freeze timestamps for deterministic serialization/expiry tests. |
| **Randomness & IDs** | Inject seeded PRNG / deterministic ID generator in unit tests. |
| **Environment Vars** | Snapshot and restore modified env vars inside teardown; disallow parallel mutation of process-global env. |
| **Network** | Block real outbound internet in unit/integration suites (`localhost` loopback allowed only for test servers). |
| **Fixtures** | Store synthetic, minimized, **zero-PII** fixtures in `[TESTS_DIR]/fixtures/`. Build objects via factory helpers with minimal overrides. |
| **Snapshots** | Use snapshots only for compact canonical outputs (error DTOs, sanitized HTML, serialized schemas). Every snapshot diff requires deliberate review — never blind `-u` updates. |
| **Zero Leaked Handles** | Fail suite if dangling timers, open DB connections, child processes, or unclosed sockets remain after teardown. |

## 4.5 Concurrency, Race & Fault-Injection Testing

### 4.5.1 Concurrency & Race Suite
- Run language-native race/UB detectors in CI where applicable (Go `-race`, C/C++ `TSan`/`ASan`/`UBSan`, Rust `loom`/Miri on unsafe/concurrent primitives, strict async leak detectors in Node/Python).
- Parallel stress tests: N concurrent mutations against the same workspace, concurrent cache read/write/invalidate, concurrent token refresh (verify single-flight/reuse detection), and concurrent shutdown while jobs are `running`.
- Cancellation tests: abort `AbortSignal` at queue, connect, mid-stream, and pre-commit phases; verify clean rollback, zero orphaned temp files, and zero double-close errors.

### 4.5.2 Fault-Injection Matrix

| Injected Fault | Test Trigger | Expected Invariant |
| :--- | :--- | :--- |
| `ENOSPC` (disk full) | Stub FS writer or capped tmpfs | Atomic rollback; prior file byte-identical; temp deleted; `STORAGE_FULL` surfaced |
| `EACCES` / read-only dir | `chmod 0o555` temp root (non-root) | Fail closed; clear error; zero panic/empty catch |
| Partial / torn write | Truncate stream at 37% bytes | Reject corrupt staging; prior valid file untouched |
| Transient file lock (Win-style) | Lock target briefly on rename | Bounded retry succeeds; persistent lock returns `STORAGE_LOCKED` |
| Slow-drip / hung socket | Test server stalls headers/body | Request aborts at explicit timeout; worker/timer cleaned up |
| HTTP `429` / `500` / `503` | Mock loopback statuses | Bounded jittered retry for idempotent ops only; non-idempotent executes once |
| Corrupt DB / JSON / archive | Flip random/header bytes | Quarantined safely; explicit recovery screen; zero silent wipe |
| Clock skew (`+/- 24h`) | Fake clock jump | Token/replay windows behave predictably; UI timestamps valid |
| Plugin crash / hang / OOM | Test fixture plugin exits `SIGKILL` or loops | Host stays alive; plugin isolated & disabled after circuit-breaker count |
| Telemetry sink unreachable | Dead endpoint / drop packets | Core operations unaffected; bounded buffer cap holds |

## 4.6 UI, Visual Regression, Accessibility, Performance & CLS Testing

### 4.6.1 Visual Regression
- Pin browser/font binaries, disable CSS animations/caret blink, freeze dynamic timestamps, and render deterministic fixtures.
- Matrix: Mobile (`375x812`), Tablet (`768x1024`), Desktop (`1280x720`, `1920x1080`) × Light/Dark × Default/LTR + RTL (`docs/SPEC.md` §3).
- Diff threshold: `<= [VISUAL_DIFF_PCT]%` (e.g., `0.1%`). Intentional visual updates require side-by-side reviewer approval.

### 4.6.2 Accessibility Verification (`NFR-X01`)
- Automated: Run `axe-core` (or equivalent) on every primary view, modal, menu, error banner, and empty state — **0** critical/serious violations.
- Keyboard-only script: Complete `E2E-08` without mouse; verify logical tab order, visible focus indicator, `Escape` dismissal, focus restoration after modal close, and zero traps.
- Manual screen-reader smoke (release gate — mark `Unverified` until performed): `[SCREEN_READER_MATRIX]` (e.g., NVDA/Windows, VoiceOver/macOS, TalkBack/Android).
- Verify `prefers-reduced-motion` disables non-essential motion and color contrast meets `4.5:1` (text) / `3:1` (UI components).

### 4.6.3 Performance, Memory & Zero-CLS Gates
- Measure `NFR-P01..06` and `NFR-R01..05` against pinned baselines (`[BASELINE_HW]`); flag regression `> [PERF_REGRESSION_PCT]%` (e.g., `10%`).
- **Bundle / Binary Size Gate:** Print exact diff vs. `[DEFAULT_BRANCH]` on every PR; fail if exceeding `[BUNDLE_BUDGET_KB]` / `[BINARY_BUDGET_MB]`.
- **Memory Soak:** Execute repeated workspace create/switch/import/close cycles over `[SOAK_DURATION_MIN]` min; verify RSS plateaus (no monotonic leak) and handle counts return to baseline.
- **Zero-CLS Contract Verification (`docs/SPEC.md` §2.9):** Instrument `PerformanceObserver({ type: "layout-shift", buffered: true })`. Test across cold shell → skeleton → hydrated data → late image/font load → offline banner → error card → locale swap. Assert total `CLS <= [MAX_CLS]` (target `0.00`) and skeleton bounding-box delta `<= 1px` vs. hydrated element.
- **Animated Registry Component Gates (`@aceternity` & `@react-bits` / `jsrepo`, if adopted — `docs/SPEC.md` §3.10–§3.11):** Verify `BentoGrid`/`BentoGridItem` and text/reveal containers (`SplitText`, `BlurText`, `CountUp`, `ScrollReveal`) keep layout stability (`CLS = 0.00`, `|loadingRect - readyRect| <= 1px`); verify `prefers-reduced-motion` and Low Battery Mode pause infinite marquees/beams/sparkles/tilt/scramble/shaders and render final text immediately at `0ms`; verify **zero** `backdrop-filter: blur(...)` over live `<canvas>`/WebGL viewports (`globe`, `ogl`/`three` backgrounds); verify keyboard/focus parity (`floating-dock`, `animated-tooltip`, `PillNav`, `OptionWheels`); and verify deterministic cleanup of `gsap.context()` / `ScrollTrigger`, RAF loops, observers, event listeners, and WebGL contexts on unmount.

## 4.7 Native, Plugin & Cross-Platform Test Matrix

| Target OS / Platform | Arch / Engine | Automated CI Tier | Clean Install | Upgrade Path | High-DPI / Scale | Locale / RTL |
| :--- | :--- | :--- | :---: | :---: | :---: | :---: |
| `[PLATFORM_LINUX]` | `x64` / `arm64` | Every PR | Automated | Nightly | Release | Nightly |
| `[PLATFORM_MACOS]` | `arm64` / `x64` | PR (core) / Nightly (full) | Nightly | Release | Release (2x) | Release |
| `[PLATFORM_WINDOWS]` | `x64` / `arm64` | PR (core) / Nightly (full) | Nightly | Release | Release (125%/200%) | Release |
| `[BROWSER_CHROMIUM]` | Latest + floor | Every PR | Automated | N/A | Automated | Automated |
| `[BROWSER_WEBKIT_SAFARI]` | Latest + floor | Nightly / Release | Automated | N/A | Manual/`Unverified` | Release |
| `[BROWSER_FIREFOX]` | Latest ESR | Nightly / Release | Automated | N/A | Manual/`Unverified` | Release |
| `[MOBILE_OR_WASM]` *(if applicable)* | `[TARGET_SPEC]` | Release / Manual | `[STATUS]` | `[STATUS]` | `[STATUS]` | `[STATUS]` |

*Rule:* Any cell not executed on the current release SHA must be carried into the release Honest Verification Ledger as `Unverified` with exact runner/command instructions.

## 4.8 Naming, Organization & CI Execution Stages (Pipeline Gates)

```text
[TESTS_DIR]/
├── unit/<mirror-of-src>.test.[ext]
├── integration/<subsystem>.int.test.[ext]
├── contract/<contract-name>.contract.test.[ext]
├── e2e/<fr-id>-<journey>.e2e.test.[ext]
├── fuzz/<target>/ (harness + corpus/ + regressions/)
└── fixtures/ (synthetic, deterministic, zero PII)
```
Naming pattern: `<unit/scope> — <condition> -> <expected outcome>` (include `[FR-xxx]`, `[TH-xxx]`, or `[ISSUE-xxx]` tag where applicable).

| Stage | Name | Commands | Timeout | Merge Blocking? | Retained Artifacts |
| :---: | :--- | :--- | :---: | :---: | :--- |
| **0** | Pre-Commit (local optional) | `[FORMAT_CHECK_CMD]`, `[SECRET_SCAN_CMD]` (staged) | `30s` | Local advisory | None |
| **1** | Static & Hygiene | `[FORMAT_CHECK_CMD]`, `[LINT_CMD]`, `[TYPECHECK_CMD]`, `[ARCH_LINT_CMD]` | `5m` | **Yes** | Lint SARIF |
| **2** | Fast Verification | `[TEST_UNIT_CMD]`, `[TEST_CONTRACT_CMD]`, `[BUILD_CMD]` + size gate | `10m` | **Yes** | JUnit XML, coverage, bundle report |
| **3** | Deep Integration & Security | `[TEST_INTEGRATION_CMD]`, `[SEC_SCAN_CMD]`, `[AUDIT_CMD]`, `[FUZZ_SMOKE_CMD]` | `15m` | **Yes** | Logs, SARIF, crash repros |
| **4** | E2E / Visual / A11y / CLS | `[TEST_E2E_CMD]`, `[A11Y_CMD]`, `[VISUAL_CMD]`, `[CLS_CMD]` | `20m` | **Yes** (core subset) | Traces, screenshots, video on fail |
| **5** | Nightly & Release Gate | Cross-OS matrix, race/soak, deep fuzz, signed build verify, SBOM | `60m` | **Release blocker** | Signed artifacts, SBOM, benchmark diff |

## 4.9 Flaky-Test Quarantine Policy

A test is **flaky** if it exhibits both pass and fail outcomes on an identical commit/artifact without code change.
1. **Zero Silent Masking:** Retries inside CI may collect diagnostic artifacts, but a test that only passes on retry **must** be recorded as flaky — never silently reported as clean green.
2. **Quarantine Protocol:** Move flaky test to the explicit advisory quarantine tag/lane **only** with metadata: tracking issue ID (`[ISSUE_ID]`), owner, root-cause hypothesis, date quarantined, and hard expiry (`<= [QUARANTINE_MAX_DAYS]`, e.g., `14 days`).
3. **Quarantine Budget:** Max `[MAX_QUARANTINED_TESTS]` active quarantined tests (e.g., `5` or `< 1%` of suite). Exceeding the cap blocks non-fix merges.
4. **Resolution Options:** Fix root cause **or** replace with a deterministic lower-layer test providing equivalent coverage. Deleting a failing test without replacement or explicit risk acceptance is forbidden (`AGENTS.md` §6).
5. **Security/Data-Integrity Exception:** Tests guarding `RULE-04`, `TH-*`, or `FR-005`/`FR-008`/`FR-011` **cannot** be quarantined silently; treat as active `P0`/`P1` defects.

## 4.10 Traceability & Honest `Unverified` Test Reporting

| Spec ID | Risk / Priority | Mapped Test ID(s) | Latest SHA Status |
| :--- | :---: | :--- | :--- |
| `FR-005` / `NFR-A02` | `P0` | `INT-ATOMIC-01..05`, `E2E-01` | `Verified` / `Unverified` |
| `FR-008` / `TH-003` / `TH-011` | `P0` | `TEST-SEC-03`, `TEST-SEC-11`, `FUZZ-ARCHIVE` | `Verified` / `Unverified` |
| `FR-011` / `TH-008` | `P0` | `TEST-SEC-08`, `E2E-04` | `Verified` / `Unverified` |
| `NFR-P05` (CLS `0.00`) | `P0` | `CLS-BOOT`, `CLS-HYDRATE`, `CLS-ERROR` | `Verified` / `Unverified` |

Align status vocabulary identically with `AGENTS.md` §10 and §2.1: `Verified (Pass)` | `Failed` | `Unverified`.
- Valid claim: *"Unit tests `Verified (Pass)` (`[TEST_UNIT_CMD]`, exit `0`, 142 passed); macOS WebKit E2E `Unverified` — requires macOS runner executing `[TEST_E2E_MACOS_CMD]`."*
- Invalid claim: *"Tests pass across all platforms."* (when run only on Linux headless).

## 4.11 QA Definition of Done & Multi-Lens Test Review Checklist

- [ ] New/changed logic includes happy-path, boundary, and error-path tests.
- [ ] Confirmed bugs carry failing-before-fix regression tests linked to `[ISSUE_ID]`.
- [ ] Zero fake mocks inside production code; zero shared mutable test globals; zero arbitrary sleeps.
- [ ] Security-sensitive changes cover corresponding `TH-*` negative tests.
- [ ] UI changes verify keyboard flow, `axe` scan, and CLS budget (`<= [MAX_CLS]`).
- [ ] Flaky tests quarantined only with owner, issue ID, and expiry date (never silently skipped).
- [ ] Honest Verification Ledger completed with exact executed commands and every `Unverified` item explicitly called out.

---

# §5 Deployment, Release Engineering & SRE Runbooks

## 5.1 Environment Topology & Strict Isolation

| Environment | Purpose | Deploy Trigger | Data Policy | Secrets & Infra Isolation |
| :--- | :--- | :--- | :--- | :--- |
| `local` | Developer workstation | Manual (`[DEV_CMD]`) | Synthetic / local dev only | `[ENV_LOCAL_FILE]` — zero prod secrets |
| `ci` | Ephemeral PR/nightly runners | PR / schedule | Ephemeral synthetic fixtures | Fork PRs get **zero** write tokens/secrets |
| `staging` | Pre-release soak, migration & E2E smoke | Merge to `[DEFAULT_BRANCH]` / release candidate | Synthetic anonymized subset (zero raw prod PII) | Dedicated DB, KMS keys, domain, bucket |
| `canary` | Small-traffic prod validation (`1%–10%`) | Approved release tag | Production (isolated blast radius) | Prod keys scoped; fast auto-rollback |
| `production` | General availability | Staged promotion from `canary` | Production (`docs/SECURITY_AND_COMPLIANCE.md` §C) | Least-privilege OIDC/short-lived tokens; audit logged |

**Hard Isolation Rule:** Staging and CI must **never** share production DB credentials, signing keys, webhook secrets, API tokens, or storage buckets.

## 5.2 CI/CD Pipeline Architecture (Build Once, Promote Many)

```text
[PR / Tag Push]
      │
      ▼
[Stage 1: Static]     format · lint · typecheck · arch-lint · secret-scan
      │
      ▼
[Stage 2: Fast Test]  unit · contract · deterministic build · size budget check
      │
      ▼
[Stage 3: Deep Sec]   integration · fuzz smoke · SAST · SCA/audit · license audit
      │
      ▼
[Stage 4: UI/E2E]     E2E core journeys · visual diff · axe a11y · zero-CLS gate
      │   (on release tag only, protected environment with manual approval)
      ▼
[Stage 5: Release]    immutable build · SBOM · sign & attest · cross-OS matrix
      │
      ▼
[Stage 6: Rollout]    staging smoke ──► canary (1%→10%) ──► 50% ──► 100% GA
                          │ (SLO / integrity breach)
                          ▼
                   [Auto/Manual Rollback + Incident Playbook]
```

### Mandatory Workflow Hardening (`docs/SECURITY_AND_COMPLIANCE.md` §B.9)
- Default `permissions: read-all`; grant `contents: write`, `packages: write`, `id-token: write`, or `attestations: write` strictly to the single job that requires it.
- Pin every third-party CI action to its full **40-character commit SHA** (with a trailing `# vX.Y.Z` human comment — never bare mutable tags).
- Use **OIDC federation** to cloud providers/registries instead of long-lived static deploy secrets.
- Cache keys include lockfile hashes; never restore untrusted PR caches into protected release builds.
- Enforce immutable lockfile install (`[CI_FROZEN_INSTALL_CMD]`).

## 5.3 Release Channels, Versioning & Packaging

| Channel | Tag Pattern | Audience | Auto-Update Policy | Support Policy |
| :--- | :--- | :--- | :--- | :--- |
| `nightly` | `nightly-YYYYMMDD` | Internal / CI soak | Opt-in only | Unsupported; ephemeral |
| `beta` / `rc` | `vX.Y.Z-beta.N` / `-rc.N` | Early testers | Opt-in channel | Best effort; no prod Tier-1 SLA |
| `stable` | `vX.Y.Z` | General users | Staged rollout (`1% → 10% → 50% → 100%`) | Latest minor (`docs/SECURITY_AND_COMPLIANCE.md` §A.1) |
| `lts` *(optional)* | `vX.Y.Z` (`release/vX.Y`) | Enterprise/pinned | Security/critical backports only | Until `[LTS_EOS_DATE]` |

*Container Baseline (when server-deployed):* Minimal distroless/pinned base image by digest (`@sha256:...`), non-root UID (`>= 1000`), read-only root filesystem, dropped Linux capabilities (`ALL`), explicit health/readiness probes, and no shell/curl in final image unless justified.

## 5.4 Artifact Integrity, Code Signing, Notarization & SBOM

1. **Reproducible Build & Checksums:** Emit `SHA256SUMS.txt` alongside every artifact. Record compiler/toolchain versions in release metadata.
2. **SBOM Generation:** Execute `[SBOM_CMD]` (`CycloneDX` JSON or `SPDX`) for every release build; publish alongside artifacts and scan for post-release CVEs.
3. **Provenance Attestation:** Emit signed build provenance (`[ATTEST_CMD]`, target `[SLSA_LEVEL]`, e.g., SLSA Build L2/L3).
4. **Platform Signing Matrix:**

| Artifact / Platform | Signing Mechanism | Protected Key Location | Verify Command |
| :--- | :--- | :--- | :--- |
| `[PLATFORM_MACOS]` | Developer ID + Hardened Runtime + Apple Notarization + Staple | Protected CI HSM / Secret Vault | `[MACOS_SIGN_VERIFY_CMD]` |
| `[PLATFORM_WINDOWS]` | Authenticode EV / Azure Trusted Signing (SHA-256 + RFC3161 timestamp) | Protected CI HSM / Vault | `[WIN_SIGN_VERIFY_CMD]` |
| `[PLATFORM_LINUX]` / Containers | Sigstore `cosign` / detached `Ed25519` + GPG checksum signature | OIDC keyless / HSM | `[SIGN_VERIFY_CMD]` |
| Plugins / DLC Bundles | Detached `Ed25519` signature + `manifest.json` SHA-256 | Dedicated offline/HSM plugin key | `[PLUGIN_VERIFY_CMD]` |
| Auto-Updater Metadata | Signed manifest with monotonic version + anti-rollback floor | Offline/HSM updater key | Built-in host verifier |

> **Honest Verification Rule:** Signing/notarization keys are **never** exported to developer laptops or sandboxed agent environments. Any release candidate built without access to protected release signing **must** label signing `Unverified` and cannot promote to `stable`.

## 5.5 Progressive Rollout, Migrations & Feature Flags

### 5.5.1 Staged Rollout Schedule (Web / API / Server)

| Stage | Traffic / Users | Minimum Soak | Promotion Gate | Abort / Rollback Action |
| :---: | :---: | :---: | :--- | :--- |
| `staging` | Internal + synthetic E2E | `>= [STAGING_SOAK_MIN]` | 100% smoke + `readyz` + zero errors | Halt promotion; fix on branch |
| `canary` | `1% → 10%` | `>= [CANARY_SOAK_MIN]` | Error rate `< [MAX_ERR_PCT]`, p95 within `[API_P95_MS]`, zero data-integrity events | Instant revert traffic to `N-1` |
| `ramp` | `50%` | `>= [RAMP_SOAK_MIN]` | All golden signals green; no alert burn | Revert traffic to `N-1` |
| `ga` | `100%` | Continuous | Monitor `24h` post-release | Follow §5.7 rollback |

### 5.5.2 Desktop / Native Client Auto-Update Rollout
- Roll out metadata manifest progressively (`5% → 25% → 100%`), holding each cohort `>= [CLIENT_SOAK_HOURS]`.
- Host client verifies detached signature + SHA-256 + `minAllowedVersion` **before** extracting into staging and atomically swapping binary.
- On launch crash-loop (`>= 2` consecutive crashes before `READY`), auto-updater preserves user data directory untouched and rolls back to prior installed slot (where OS installer architecture supports A/B slots) or surfaces safe recovery + download link.

### 5.5.3 Feature Flag / Kill-Switch Discipline
- Gate high-risk features, new parsers, external integrations, and optional AI features behind server/config kill switches defaulting safely.
- Every flag defines: `owner`, `defaultState`, `fallbackBehavior`, `createdDate`, and **`expiryDate`** (clean up dead flags within `[FLAG_CLEANUP_DAYS]`, e.g., `30–60d` post-GA).

## 5.6 Pre-Flight Release Checklist

- [ ] Milestone `P0` issues closed; zero open `Unanimous` defects; `Majority` waivers signed off.
- [ ] Database migrations follow **expand-phase** compatibility (safe for `N-1` app during rollout — `docs/SPEC.md` §5.6.2).
- [ ] `README.md` §11 (Changelog) rolled from `[Unreleased]` to `[X.Y.Z] - YYYY-MM-DD` with migration guide / security notes.
- [ ] `docs/SECURITY_AND_COMPLIANCE.md` §A.1 supported-versions matrix updated if starting/EOLing a minor line.
- [ ] All triggered docs synced (`AGENTS.md` §8).
- [ ] `SBOM`, `SHA256SUMS.txt`, provenance attestation, and platform signatures verified via `[SIGN_VERIFY_CMD]`.
- [ ] Rollback command tested or verified current (`N-1` artifact pinned and still pullable).
- [ ] **Honest Verification Ledger** attached to GitHub Release notes — every unexecuted OS/browser/screen-reader/DR check explicitly marked `Unverified`.

## 5.7 Rollback & Recovery Playbook

### 5.7.1 Mandatory Abort / Rollback Triggers
- Any confirmed silent data loss, corruption, or failed atomic commit (`NFR-A02`).
- Confirmed authZ / cross-workspace isolation regression (`SEV-0` / `SEV-1`).
- Crash-free rate drops below `[FLOOR_CRASH_FREE]%` or 5xx rate `> [ROLLBACK_5XX_PCT]%` sustained `>= 5m`.
- Startup / API p95 latency degrades `> 2x` baseline or memory shows runaway OOM restart loop.
- Critical migration error or lock contention blocking core writes.

### 5.7.2 Step-by-Step Rollback Commands
1. **Freeze promotions:** Pause auto-updater / CI rollout pipeline immediately.
2. **Switch traffic / deploy `N-1` artifact:** `[ROLLBACK_DEPLOY_CMD]` *(reference immutable prior image digest / artifact tag, never `:latest`)*.
3. **Disable culprit feature flag / plugin:** `[FLAG_DISABLE_CMD]`.
4. **Database considerations:** If migration was **expand-only**, leave schema in place (compatible with `N-1`); stop backfill job. **Do NOT blindly run destructive down-migrations** against live data — restore verified PITR backup (`docs/SPEC.md` §5.8) if corruption occurred.
5. **Desktop/local downgrade note:** Clients whose on-disk schema already advanced past `N-1` enter `SAFE_ERROR` read-only mode intentionally (`FR-006`) — never bypass this check; ship a patched `N+1` forward fix or restore `<store>.bak-v<old>`.
6. **Verify recovery:** Confirm `/readyz`, synthetic smoke (`FR-001..005`), error rate drop, and clean baseline for `>= 30m`.

## 5.8 Observability, Alerts & SLO Burn-Rate Matrix

| Signal / Alert | Condition / Threshold | Severity | Paging / Route | Immediate First Action |
| :--- | :--- | :---: | :--- | :--- |
| Data-integrity / corrupt commit | Any `> 0` unrecovered event | `SEV-1` | Page On-Call immediately | Runbook §5.9.1; freeze writes if systemic |
| Availability burn rate | Fast burn `> 14.4x` (5m/1h) vs. `[AVAILABILITY_SLO]` | `SEV-1` | Page On-Call | Check recent deploy → rollback if correlated |
| Error rate (`5xx`) | `> [ALERT_5XX_PCT]%` for `5m` | `SEV-1`/`2` | Page / Slack | Inspect `errorCode` + `traceId` sample |
| Latency regression (`p95`) | `> [API_P95_MS]` sustained `15m` | `SEV-2` | Ticket / Slack | Check DB locks, upstream slowness, GC/RAM |
| AuthZ / Archive-reject spike | `> 5x` rolling baseline | `SEV-2` | Security channel | Check for active probing/abuse (`docs/SECURITY_AND_COMPLIANCE.md` §B) |
| Queue / DLQ backlog | DLQ count `> 0` or oldest queued `> [MAX_QUEUE_AGE_MIN]` | `SEV-2` | On-Call | Runbook §5.9.3 |
| Disk / Storage headroom | `< 15%` free (or DB quota `> 85%`) | `SEV-2` | Ops channel | Runbook §5.9.4; prune expired TTLs/backups |
| Cert / Signing key expiry | `< 30 days` remaining (`< 7d` critical) | `SEV-2`/`1` | Ops + Security | Renew/rotate cert; verify trust chain |
| Telemetry sink down | Export failure `> 10m` | `SEV-3` | Ops channel | Core unaffected; verify collector & buffer cap |

## 5.9 Operational SRE Runbooks

1. **§5.9.1 Suspected Data Corruption / Failed Migration:** Pause mutations/rollout; capture `errorCode`, `traceId`, `schemaVersion`. Preserve forensic copy first. Verify `<store>.bak-v*` / PITR snapshot on an **isolated** instance. Roll back or restore; emit honest user notice on any RPO loss. Add reproducing fixture to §4 before re-attempting.
2. **§5.9.2 High Latency / DB Saturation / Crash Loop:** Check correlation with deploy/flag within 2h → rollback. Inspect active locks, slow queries (`statement_timeout`), pool exhaustion, RSS trend. Shed heavy non-critical traffic (`exports`, `imports`, `AI` kill switch). Scale workers within `max_connections` headroom.
3. **§5.9.3 Queue Backlog / DLQ Spike:** Pause retry loops on poison-pill job type. Inspect sample DLQ metadata (`errorCode`, `attemptCount`, `traceId` — zero raw Tier-1 dump). On upstream outage wait for circuit-breaker recovery, then replay preserving `idempotencyKey`. On code bug deploy fix, test 1 item, then ramp.
4. **§5.9.4 Disk Full (`ENOSPC`) / Headroom Exhaustion:** Confirm atomic guards preserved existing files; watch `STORAGE_FULL`. Clear **only** verified disposable paths (expired `*.tmp` orphans, old rotated logs, expired caches) — never delete active WAL, quarantine evidence, or user exports blindly. Trigger TTL purge batches; expand disk volume if organic.
5. **§5.9.5 Emergency Key / Secret / Certificate Compromise:** Follow `docs/SECURITY_AND_COMPLIANCE.md` §B.5 & §B.12: generate & deploy replacement secret **first** → revoke compromised credential → invalidate derived sessions/tokens → verify audit logs → complete post-mortem within `5` business days.

## 5.10 Release Honest Verification Ledger Template

| Check | Command / Job | Status | Evidence / Reason & Prerequisite |
| :--- | :--- | :--- | :--- |
| Full CI Suite (`[DEFAULT_BRANCH]` / Tag SHA) | `[TEST_CMD]` | `Unverified` | *(fill SHA + job URL)* |
| Cross-OS Matrix (`[PLATFORM_LIST]`) | `[MATRIX_WORKFLOW]` | `Unverified` | *(list pass/fail/untested OSes)* |
| Security / SCA / License / Secret Scans | `[SEC_SCAN_CMD]` / `[AUDIT_CMD]` / `[LICENSE_AUDIT_CMD]` | `Unverified` | |
| SBOM + Provenance Attestation | `[SBOM_CMD]` / `[ATTEST_CMD]` | `Unverified` | |
| Code Signing & Notarization | `[SIGN_VERIFY_CMD]` | `Unverified` | *(requires protected release keys)* |
| Staging Migration & Rollback Drill | `[MIGRATE_CHECK_CMD]` / `[ROLLBACK_VERIFY_CMD]` | `Unverified` | |
| DB Restore Drill (latest schema) | `[RESTORE_DRILL_CMD]` | `Unverified` | *(last drill date + measured RTO/RPO)* |
| Manual Screen-Reader / A11y Pass | `[SCREEN_READER_MATRIX]` | `Unverified` | |

## 5.11 Platform-Specific Build & Verification Addendum *(Optional)*

Use only the subsections matching your shipped targets.

### Windows Desktop (`x86_64-pc-windows-msvc` — Tauri v2 / Native)
```powershell
# Clean release build with symbols stripped and zero .pdb leakage
$env:RUSTFLAGS = "-C link-arg=/OPT:REF -C link-arg=/OPT:ICF"
cargo tauri build --target x86_64-pc-windows-msvc

# Confirm zero .pdb debug files shipped in release resources
Get-ChildItem -Path "src-tauri\target\x86_64-pc-windows-msvc\release\bundle" -Recurse -Include *.pdb

# Print top 20 largest files in bundle
Get-ChildItem -Path "src-tauri\target\x86_64-pc-windows-msvc\release\bundle" -Recurse -File |
  Sort-Object Length -Descending | Select-Object -First 20 Name, @{N='MB';E={[math]::Round($_.Length/1MB,2)}}
```
- **Verify:** Final installer `.exe` / `.msi` falls strictly within the project's documented target size band.
- **Verify:** All dynamic `.dll` sidecars and pre-indexed databases resolve relative to the executable / app-data path without requiring developer tools on the host machine.

### Android Mobile (`arm64-v8a` Only, 16 KB ELF Page-Size Aligned)
```bash
# 1. Strip native .so libraries
$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip --strip-unneeded \
  apps/mobile/src/main/jniLibs/arm64-v8a/*.so

# 2. Build signed release APK/AAB
cd apps/mobile/android && ./gradlew clean assembleRelease bundleRelease

# 3. MANDATORY 16 KB ELF page alignment verification
zipalign -c -P 16 -v 4 app/build/outputs/apk/release/app-release.apk

# 4. Verify APK signature
apksigner verify --verbose app/build/outputs/apk/release/app-release.apk

# 5. Print top 20 largest entries inside the APK
unzip -l app/build/outputs/apk/release/app-release.apk | sort -k1 -n -r | head -n 20
```
- **Verify:** Only `arm64-v8a` is packaged (zero duplicate ABIs unless explicitly budgeted).
- **Verify:** `extractNativeLibs="false"` (or `packaging.jniLibs.useLegacyPackaging = false`).
- **Verify:** Final APK size falls strictly inside the target band and contains zero leaked desktop-only binaries or DLC-only mega-packs.

---

# §6 Session Handoff & Live State Baton

> **Lifecycle Rule:** Keep this section **factual, concise, and current** (overwrite stale session state rather than appending a diary — history belongs in Git, PRs, and `README.md` §11). Update **before ending** any substantive coding/review session, and **read first** (right after `AGENTS.md`) at the start of every new session.

## 6.1 Session Snapshot

| Field | Current Value *(replace every session)* |
| :--- | :--- |
| Last Updated (UTC) | `[YYYY-MM-DDTHH:MMZ]` |
| Outgoing Agent / Engineer | `[NAME_OR_TOOL_SESSION]` |
| Repository Branch | `[ACTIVE_BRANCH]` *(base: `[DEFAULT_BRANCH]`)* |
| HEAD Commit SHA | `[SHORT_SHA]` *(tree state: `clean` \| `dirty — list below`)* |
| Active Milestone / Phase | `[PHASE_NAME]` *(see `docs/SPEC.md` §1.8)* |
| Active Ticket / Spec IDs | `[ISSUE_ID]` · `[FR-* / NFR-* / TH-* / ADR-*]` |
| Blocking Status | `None` \| `Blocked — see §6.6` |
| Next Single Concrete Action | `[ONE_EXACT_TASK_DESCRIPTION]` |

## 6.2 Executive State (30-Second Brief)
- **What works right now (verified):** `[BULLET_1 — exact feature/module and how verified]`
- **What is partially built / in progress (NOT done):** `[WIP_ITEM_1 — exact file paths, what remains, why it stopped]`
- **What is explicitly NOT started yet:** `[NOT_STARTED_1 — prevent next session from assuming it exists]`

## 6.3 Working Tree & Touched File Inventory

| Relative Path | State | Purpose of Change | Verification State |
| :--- | :---: | :--- | :--- |
| `[SRC_DIR]/...` | `committed` / `staged` / `unstaged` / `untracked` | `[SHORT_REASON]` | `Verified` / `Unverified` |
| `[TESTS_DIR]/...` | `[STATE]` | `[SHORT_REASON]` | `Verified` / `Unverified` |
| `docs/...` | `[STATE]` | Doc-sync per `AGENTS.md` §8 | `Verified` / `Unverified` |

*Stray/temp artifacts check:* Confirm `git status` shows zero unintended `.tmp`, debug logs, screenshots, secrets, or generated dumps.

## 6.4 Active Decisions, Invariants & Do-Not-Undo Constraints

| Constraint / Decision | Why It Exists (Do Not Revert) | Reference |
| :--- | :--- | :--- |
| `[CONSTRAINT_1]` | `[E.g., Keep rename retry cap at 3 w/ jitter for Windows AV locks]` | `[ADR-NNNN / PR # / ISSUE #]` |
| `[CONSTRAINT_2]` | `[E.g., Do not import adapters/ directly inside ui/; breaks [ARCH_LINT_CMD]]` | `docs/SPEC.md` §2.3 |
| `[CONSTRAINT_3]` | `[E.g., Placeholder [TOKEN] intentionally unresolved until Phase 0 config lock]` | `README.md` §6 |

### Approaches Already Tried & Rejected (Stop Re-Attempting)
- **`[REJECTED_APPROACH_1]`:** Failed because `[CONCRETE_ERROR_OR_TRADE_OFF]`. Use `[CHOSEN_APPROACH]` instead.
- **`[REJECTED_APPROACH_2]`:** Violated `[RULE-XX / NFR-XX / TH-XX]`.

## 6.5 Known Defects, Regressions & Flaky Tests

| ID / Issue | Severity | Symptom / Repro | Affected Path / Test | Owner / Workaround |
| :--- | :---: | :--- | :--- | :--- |
| `[ISSUE_ID]` | `SEV-0`..`3` | `[CONCISE_SYMPTOM]` | `[FILE_OR_TEST_ID]` | `[OWNER / NONE]` |

*Active quarantined tests (§4.9):* `[COUNT]` / `[MAX_QUARANTINED_TESTS]` — list each with expiry date or write `None`.

## 6.6 Blockers, Open Questions & Escalations

| ID | Blocker / Question | Who Must Answer | Impact If Unresolved | Safe Default While Waiting |
| :--- | :--- | :--- | :--- | :--- |
| `[BLK-01]` | `[EXACT_QUESTION_OR_MISSING_ENV_DEP]` | `[ROLE_OR_USER]` | `[WHAT_CANNOT_PROCEED]` | `[FAIL_CLOSED_DEFAULT]` |

## 6.7 Honest Verification Ledger (Current HEAD SHA Only)

> **Rule (`RULE-13`):** Copy results strictly from commands executed on **`[SHORT_SHA]`**. If any edit occurred after a command ran, downgrade that row to **`Unverified`**. Never carry forward a stale pass.

| Check | Exact Command / Procedure | Status | Evidence / Reason & Prerequisite |
| :--- | :--- | :--- | :--- |
| Format / Lint / Typecheck / Arch Lint | `[FORMAT_CHECK_CMD]` · `[LINT_CMD]` · `[TYPECHECK_CMD]` · `[ARCH_LINT_CMD]` | `Unverified` | *(record exit code & timestamp, or reason not run)* |
| Unit / Contract / Integration / Fuzz | `[TEST_UNIT_CMD]` · `[TEST_CONTRACT_CMD]` · `[TEST_INTEGRATION_CMD]` · `[FUZZ_SMOKE_CMD]` | `Unverified` | |
| E2E / Visual / A11y / CLS | `[TEST_E2E_CMD]` | `Unverified` | |
| Production Build | `[BUILD_CMD]` | `Unverified` | |
| Secret / SAST / Dep / License Audit | `[SECRET_SCAN_CMD]` · `[SEC_SCAN_CMD]` · `[AUDIT_CMD]` · `[LICENSE_AUDIT_CMD]` | `Unverified` | |
| Signing / Cross-OS | `[SIGN_VERIFY_CMD]` · `[PLATFORM_LIST]` | `Unverified` | |

## 6.8 Next Session Concrete Plan (Ordered Steps)
1. **Re-confirm baseline:** `git status && git log -n 5 --oneline` — verify HEAD matches `[SHORT_SHA]`.
2. **Primary next task:** `[EXACT_TASK_WITH_TARGET_FILES_AND_ACCEPTANCE_CRITERIA]` (entry files: `[FILE_A]`, `[FILE_B]`, `[SPEC_SECTION]`; DoD: `[SPECIFIC_TEST_OR_ASSERTION]`).
3. **Follow-up task (only if step 2 passes cleanly):** `[NEXT_TASK]`.
4. **Verification to run before handing off:** `[EXACT_COMMANDS]`.
5. **Doc-sync & handoff:** Update impacted docs (`AGENTS.md` §8) and overwrite §6 with fresh SHA and Verification Ledger.

## 6.9 Copy-Paste Resume Prompt

```text
Resume work on [PROJECT_NAME] on branch [ACTIVE_BRANCH] (expected HEAD: [SHORT_SHA]).
1. Read AGENTS.md, docs/WORKFLOW_AND_TESTING.md §6, and only the spec/source files required for the next task.
2. Verify `git status` and `git rev-parse --short HEAD` match §6.1 before editing.
3. Execute ONLY the next concrete task in §6.8 — keep diffs tightly scoped (RULE-10), obey RULE-01..14, and do not undo §6.4 constraints.
4. Run applicable verification commands, report every unexecuted check honestly as Unverified, sync affected docs, and update §6 before finishing.
```

## 6.10 Anti-Drift Rules for Maintaining This Baton
- **Never paste secrets, tokens, API keys, raw customer data, or full log dumps** (`RULE-11`).
- **Never delete `Unverified` rows** to make the table look shorter.
- **Never claim `"all tests green"`** if `git diff` changed since the last executed run.
- **Prune resolved history** on every update — keep only active constraints, current blockers, and the next concrete task.

---

# §7 Canonical Glossary & Naming Registry

> **Purpose:** Single canonical vocabulary across code identifiers, API payloads, database tables, UI labels, tests, and multi-session AI prompts.

## 7.1 Core Domain & Isolation Entities

| Canonical Term | Code / DB Token | Exact Definition | Distinct From (Do NOT Confuse With) |
| :--- | :--- | :--- | :--- |
| **Workspace** | `workspace` / `workspaceId` / `workspace_id` | Primary **isolation boundary** containing records, settings, local files, caches, and audit events. Zero state bleeds across workspace IDs. | *Organization* (billing/admin umbrella) or *Folder* (grouping inside a workspace) |
| **Tenant** | `tenant` / `tenantId` | Security/multi-tenancy isolation scope at the infrastructure/server tier. Maps `1:1` to `workspaceId` in single-workspace accounts; groups workspaces in multi-workspace orgs. | *User* (individual principal) |
| **Principal / Actor** | `actorId` / `userId` | Verified authenticated identity (human user, service account, or scoped automation token) initiating a command or audit event. | *Workspace* or untrusted `claimedBy` body string |
| **Role** | `role` (`owner` \| `admin` \| `editor` \| `viewer`) | Static workspace-level permission tier evaluated deterministically at the `L2`/server boundary (`FR-011`). | UI feature flag or license tier |
| **Record** | `record` / `recordId` / `records` | Primary versioned domain item stored inside a workspace (`parent_id` scoped by composite FK to the same workspace). | *Artifact* (packaged bundle) or *Outbox Job* |
| **Artifact / Package** | `artifact` / `artifactHandle` | External or exported archive/bundle (`zip`, `tar`, `[EXPORT_FORMAT]`) subject to staging + hostile-archive validation (`docs/SECURITY_AND_COMPLIANCE.md` §B.6.3). | *Record* (validated in-app entity) |
| **Optional Module / Plugin / DLC** | `plugin` / `moduleId` | Separately versioned, signed, sandboxed capability executing outside the core trust domain (`TB-05`). Never required to export user data. | Core `L3` adapter |
| **Feature Flag / Kill Switch** | `flagKey` | Server/config toggle gating rollout or rapid rollback (§5.5.3). Always has an owner and expiry date. | Permission / authZ control (flags never replace authZ) |
| **UI Component Registry (`@aceternity`)** | `@aceternity` / `components.json` | Optional shadcn-compatible remote registry (`https://ui.aceternity.com/registry/{name}.json`) supplying copied React + Tailwind + `motion` UI source (`bento-grid`, etc.; `docs/SPEC.md` §3.10). | Pre-audited runtime core dependency or sandboxed plugin |
| **UI Component Registry (`@react-bits` / `jsrepo`)** | `@react-bits` / `jsrepo` | Optional React Bits remote registry (`https://reactbits.dev/r/{name}.json`) installing owned React components in `JS|TS` × `CSS|TW` variants (`SplitText`, `BlurText`, `PillNav`, `ogl`/`three` backgrounds; `docs/SPEC.md` §3.11). | Pre-audited runtime core dependency or sandboxed plugin |

## 7.2 Canonical Lifecycle, LoadState & Async States

Do **not** invent synonyms (`pending`, `waiting`, `in_progress`, `done`, `canceled` with one `l`).

### Application Lifecycle (`docs/SPEC.md` §2.4.2)
`BOOTING` (no writes) · `HYDRATING` (no writes) · `READY` (writes allowed) · `DEGRADED` / `OFFLINE` (local/queueable only) · `SAFE_ERROR` (fail closed, no writes) · `SHUTTING_DOWN` (drain only) · `TERMINATED` (no writes).

### UI LoadState (`[SRC_DIR]/core/`)
Lowercase canonical union: `uninitialized | loading | ready | degraded | offline | conflict | error`.

### Async Job / Outbox State (`docs/SPEC.md` §2.4.3 & §5.4)
- Non-terminal: `queued` · `running` · `retry_wait`
- Terminal: `succeeded` · `failed` · **`cancelled`** *(double-L **`cancelled`** / **`CANCELLED`** everywhere in code, DB constraints, APIs, and docs)*

### Sync / Concurrency Terms
- **Atomic Commit:** Sibling temp file → `fsync` → atomic `rename` (or ACID DB transaction) (`RULE-04`).
- **Idempotency Key:** Opaque token (`16–128` printable ASCII chars) scoped to `(workspaceId, actorId, routeKey)`.
- **Optimistic Concurrency:** Integer `version` checked via `If-Match` / `ETag: "v<n>"`; mismatch emits `409 CONFLICT_STALE_VERSION`.
- **Conflict:** Explicit dual-edit state requiring user/operator resolution — never silent LWW for Tier-1 records.
- **Quarantine:** Safe relocation of corrupt local store/file to `<quarantineDir>/<utc-ts>-<name>` without silent deletion (`FR-007`).
- **Tombstone:** Minimal marker recording soft-delete or hard-delete re-suppression across backup restores (`docs/SECURITY_AND_COMPLIANCE.md` §C.5).

## 7.3 Error Categories, Asset Tiers & Trust Boundaries

- **Canonical Error Categories (`AGENTS.md` §7 · `docs/SPEC.md` §4.3.3):** `validation` · `auth` · `not_found` · `conflict` · `timeout` · `rate_limit` · `storage` · `external` · `internal`. Codes in `SCREAMING_SNAKE_CASE`. Correlation IDs: `traceId` (`trc_...`, cross-hop) and `requestId` (`req_...`, single hop).
- **Asset Tiers (`docs/SECURITY_AND_COMPLIANCE.md` §B.2.1):** `Tier 0` Crown Jewels · `Tier 1` Confidential/PII · `Tier 2` Internal Operational · `Tier 3` Public.
- **Trust Boundaries (`docs/SECURITY_AND_COMPLIANCE.md` §B.2.2):** `TB-01` External ingress · `TB-02` UI ↔ Host IPC · `TB-03` App ↔ OS/FS · `TB-04` App ↔ External API/Webhook · `TB-05` Host ↔ Plugin/Native/DLC · `TB-06` App ↔ Logs/Telemetry/Export · `TB-07` CI/Supply Chain · `TB-08` Service ↔ Multi-Tenant DB.

## 7.4 Verification, Severity & Review Convergence Terms

- **Verification Status:** `Verified (Pass)` (executed on current HEAD SHA, exit `0`) · `Failed` (non-zero) · `Unverified` (not executed — state exact command & reason).
- **Defect Severity (`SEV-*`):** `SEV-0` Critical · `SEV-1` High · `SEV-2` Medium · `SEV-3` Low.
- **Requirement Priority:** `P0` Release blocker · `P1` GA parity · `P2` Fast-follow.
- **Review Convergence:** `Unanimous` (all lenses — mandatory fix) · `Majority` (`> 50%` — fix default or waiver) · `Unique` (single lens — triage objectively).
- **Zero-CLS Contract:** `CLS` target **`0.00`** (ceiling `<= [MAX_CLS]`).
- **ADR:** Architecture Decision Record stored in `docs/adr/NNNN-kebab-title.md` *(unbundled when created)* using §8.
- **DSR:** Data Subject Request (`docs/SECURITY_AND_COMPLIANCE.md` §C.6).
- **Slopsquatting:** Supply-chain attack registering hallucinated LLM package names (`AGENTS.md` §6.2).

## 7.5 Formatting, ID, Unit & Time Conventions

| Data Type | Internal / Storage / API Format | UI Display Format |
| :--- | :--- | :--- |
| Timestamps | ISO-8601 UTC with `Z` (e.g., `2026-12-26T20:15:00Z`) | Localized via `Intl.DateTimeFormat` |
| Dates (date-only) | `YYYY-MM-DD` (ISO 8601) | Localized via `Intl.DateTimeFormat` |
| Durations | Explicit unit suffix (`timeoutMs`, `graceSec`, `ttlHours`) | Humanized locale duration |
| Byte sizes | Exact integer bytes with suffix (`maxImportBytes`, `cacheBytes`) | `KB` / `MB` / `GiB` consistently labeled |
| Money / currency | Integer minor units (`BIGINT`) + ISO-4217 code (`USD`, `EUR`) | `Intl.NumberFormat` currency style |
| Entity IDs | Opaque non-enumerable prefixed IDs (`ws_`, `rec_`, `trc_`, `req_`, `job_`) | Copyable mono font (`tabular-nums`) |
| Paths inside logs/bugs | POSIX normalized `<HOME>/...` redacted placeholders | Never leak raw user home path publicly |

## 7.6 Deprecated / Banned Synonyms (Anti-Drift Table)

| Do NOT Use | Use Instead | Why |
| :--- | :--- | :--- |
| `project` / `folder` / `account` *(as isolation boundary)* | **`workspace`** | Prevents schema/cache mismatches across layers |
| `canceled` (single `l`) | **`cancelled`** | Keeps DB `CHECK` constraints, APIs & UI enums consistent |
| `done` / `complete` / `ok` *(as job status)* | **`succeeded`** | Matches state machine (`docs/SPEC.md` §2.4.3) |
| `pending` *(for async job waiting)* | **`queued`** or **`retry_wait`** | Distinguishes first run vs. backoff retry |
| `error_msg` / `err` / `reason` *(mixed API error keys)* | **`error.code` + `error.message` + `error.category`** | Enforces canonical envelope (`docs/SPEC.md` §4.3.2) |
| `correlationId` / `rid` / `txId` *(interchangeably)* | **`traceId`** (cross-hop) / **`requestId`** (single hop) | Keeps logs & support tickets unambiguous |
| `mock` *(inside `[SRC_DIR]/`)* | **Test double** *(inside `[TESTS_DIR]/` only)* | Reinforces `RULE-03` |
| `sanitized` / `safe` *(unverified claim)* | **Specify exact control** (e.g., `realpath-contained`, `allowlist-HTML`) | Prevents vague security hand-waving |

## 7.7 Glossary Governance
1. Add a new entry **in the same PR** introducing a new domain entity, status enum, error category, acronym, or cross-layer identifier.
2. Never redefine an existing canonical term silently — bump via ADR and note affected contracts (`docs/SPEC.md`, `README.md` §11).
3. Record legacy spellings under §7.6 with a migration issue rather than duplicating both silently.

---

# §8 Architecture Decision Record (ADR) Template

> **Usage:** Copy this section to `docs/adr/NNNN-short-kebab-title.md` *(unbundled when created)* using the next sequential 4-digit integer. Never reuse numbers; never delete rejected or superseded ADRs.

## ADR-0000: `[Short Imperative Decision Title]`

| Field | Value |
| :--- | :--- |
| ADR ID | `ADR-NNNN` |
| Status | `Proposed` \| `Accepted` \| `Rejected` \| `Deprecated` \| `Superseded by ADR-XXXX` |
| Date Proposed / Decided | `[YYYY-MM-DD]` / `[YYYY-MM-DD \| Pending]` |
| Author(s) | `[NAME_OR_HANDLE]` |
| Decision Makers / Approvers | `[TECH_LEAD]` · `[SECURITY_LEAD]` · `[OTHER_OWNER]` |
| Affected Layers / Modules | `L0–L1` \| `L2` \| `L3` \| `L4` \| `[NATIVE_OR_PLUGIN_DIR]` \| `CI/CD` |
| Related Specs / Issues | `[FR-*]` · `[NFR-*]` · `[TH-*]` · `[ISSUE_ID]` · `[PR #]` |
| Supersedes / Amended By | `None` \| `ADR-XXXX` |

### Mandatory ADR Trigger Check
- [ ] New persistence engine, storage format, or major schema architecture (`docs/SPEC.md` §5)
- [ ] Breaking public API, CLI, IPC envelope, config, or `hostApiVersion` change (`docs/SPEC.md` §2 & §4)
- [ ] New trust boundary (`TB-*`), auth/session model, cryptography primitive, or sandbox change (`docs/SECURITY_AND_COMPLIANCE.md` §B)
- [ ] New optional native/plugin/DLC runtime or third-party license-boundary change (`docs/SECURITY_AND_COMPLIANCE.md` §D)
- [ ] Runtime LLM/AI provider, prompt-egress, or tool-authority change (`docs/SPEC.md` §7, `docs/SECURITY_AND_COMPLIANCE.md` §C)
- [ ] Major framework, bundler, or runtime toolchain migration (`README.md`, §5)
- [ ] Temporary or permanent waiver of any Hard Rule (`RULE-01..14` in `AGENTS.md`) — *requires expiry date & compensating control*

### Context, Drivers & Options
- **Context & Problem Statement:** Current state (`[DESCRIBE_HOW_IT_WORKS_TODAY_AND_WHAT_BREAKS]`), constraints (`[E.G., offline-first, bundle budget, regulatory rule]`), evidence/measurements (label unmeasured items `Unverified`).
- **Decision Drivers (top 3–5):** Durability (`NFR-A02`) · Security/isolation (`TB-*`, `RULE-09`) · Simplicity · Perf/RAM/binary budgets · Permissive SPDX license.
- **Options Considered (minimum 2 + Status Quo):** Option A / Option B / Option C — summary, pros (`[CONCRETE_ADVANTAGES]`), cons (`[CONCRETE_DRAWBACKS]`), security/privacy impact, performance/cost/licensing impact.

| Criterion (Weight) | Option A | Option B | Option C |
| :--- | :---: | :---: | :---: |
| `[DRIVER_1]` (`High`) | `[Pass / Partial / Fail]` | `[Pass / Partial / Fail]` | `[...]` |
| `[DRIVER_2]` (`High`) | `[...]` | `[...]` | `[...]` |
| `[DRIVER_3]` (`Med`) | `[...]` | `[...]` | `[...]` |
| Reversibility / Exit Cost | `[Low / Med / High]` | `[Low / Med / High]` | `[...]` |

### Decision, Consequences, Rollback & Sign-Off
- **Decision:** Adopt **Option `[X]` (`[Name]`)** with falsifiable rationale + key invariants (`[INVARIANT_1]`, `[INVARIANT_2]`) *(if waiving `RULE-XX`, list exact scope, compensating control, and expiry date `YYYY-MM-DD`)*.
- **Consequences:** Positive (`[MEASURABLE_GAINS]`) · Negative/trade-offs · Required mitigations/guardrails · Follow-ups (`[LINKED_ISSUES]`).
- **Rollback, Migration & Exit Strategy:** Migration plan · Objective revert trigger · Rollback steps (`[CONCRETE_REVERSIBLE_PROCEDURE]`) · Exit cost (`[HOW_TO_REPLACE_OPTION_X_IF_NEEDED_IN_12_MONTHS]`).
- **Doc-Sync Checklist (`AGENTS.md` §8):** Update impacted sections of `docs/SPEC.md`, `docs/SECURITY_AND_COMPLIANCE.md`, `docs/WORKFLOW_AND_TESTING.md`, `README.md`, and `AGENTS.md`.
- **Honest Verification Status:** `[EXACT_COMMAND + RESULT]` *(or `Unverified — exact command & prerequisite`)*.
- **Approval Record:** `[TECH_LEAD]` · `[SECURITY_LEAD]` · `[LEGAL_OWNER]` (`Approved` / `N/A` / `Pending`, date).

```text
Proposed ──► Accepted ──► Deprecated (still active during migration window)
    │            │
    │            └──► Superseded by ADR-YYYY (immutable historical record)
    └──► Rejected (kept permanently so future sessions don't re-propose without new evidence)
```

---

# §9 Universal Prompt Playbook

> Copy the prompt block for your exact phase, replace every `<ANGLE_BRACKET>` placeholder with your real repo values, and paste it directly into your AI coding agent. Every prompt enforces **zero mocks**, **explicit state machines**, **strict scope**, **security hygiene**, and an **honest `Unverified` Ledger**.

## 9.0 Master Context Preamble (Paste First in Any New Session)

```text
You are operating as a Principal Systems Architect, Senior Full-Stack & Native Build Engineer, Security Auditor, and Frontend Performance Specialist.

Before writing or editing ANY code:
1. Read `AGENTS.md`, `docs/SPEC.md`, `docs/SECURITY_AND_COMPLIANCE.md`, and `docs/WORKFLOW_AND_TESTING.md` if present.
2. Inspect the real repository structure (`ls`, `git status`, `git log -n 5`, manifest files) and verify exact dependency versions—NEVER guess file paths, APIs, or library versions.
3. Restate your plan in 3–5 bullet points: exact files you will create/modify, exact boundaries you will NOT touch, and exact verification commands you will run.

NON-NEGOTIABLE GLOBAL RULES:
- STRICT SCOPE: Touch ONLY files required for `<TASK_NAME>`. Do NOT mix unrelated projects, dependencies, or unrequested refactors.
- ZERO FAKE FALLBACKS: No dummy data, no silent mocks, no dead buttons, no hardcoded `true` returns, no `TODO: implement later` stubs presented as finished.
- ZERO SWALLOWED ERRORS: No empty `catch {}`, no `catch (e) { console.log(e) }` without state transition, no `let _ = ...` on fallible I/O, no `unwrap()`/`expect()` on untrusted input in production paths.
- ZERO DYNAMIC CODE EXECUTION: No `eval()`, no `new Function()`, no string-interpolated shell commands, no string-interpolated SQL queries.
- HONESTY PROTOCOL: Never claim a build, test, linter, or binary check passed unless you actually executed it and saw exit code 0 in this session. Everything else goes into the `Unverified` Ledger with exact copy-paste local commands.
```

## 9.1 Greenfield / Repository Bootstrap Prompt

```text
Bootstrap `<PROJECT_NAME>` (`<PLATFORM_LIST: e.g., Web / Windows Desktop / Android / iOS / CLI / API>`) using `<TECH_STACK>`.

EXECUTE IN THIS EXACT ORDER:
1. Directory & Workspace Layout:
   - `[SRC_DIR]/core/` (shared DTOs, discriminated unions, error codes, event bus schemas — single source of truth)
   - `src/` or `apps/` (UI, state machines, feature modules, adapters)
   - `tests/` (unit, integration, layout parity, security regression)
   - `.github/workflows/` (unbundled CI check, security audit, release build)
   - `docs/` (`SPEC.md`, `SECURITY_AND_COMPLIANCE.md`, `WORKFLOW_AND_TESTING.md`)
2. Toolchain & Strict Configs:
   - Enable strictest practical compiler/typechecker flags (TypeScript `strict: true`, `noUncheckedIndexedAccess: true`, `exactOptionalPropertyTypes: true`; Rust `#![deny(clippy::unwrap_used)]` on lib paths; Python `mypy --strict` / `ruff`).
   - Add formatter + linter configs and wire scripts: `dev`, `build`, `typecheck`, `lint`, `test`, `audit`.
3. Foundational State & Error Primitives:
   - Define `LoadState = "uninitialized" | "loading" | "ready" | "degraded" | "offline" | "conflict" | "error"` and `Result<T>` discriminated union inside `[SRC_DIR]/core/`.
   - Define centralized logger/telemetry interface with zero secret/PII leakage.
4. Smoke Verification:
   - Run install, typecheck, lint, test, and build. Fix every error at the root cause.

REQUIRED OUTPUT:
- Full created file tree with a 1-line purpose per file.
- Exact versions locked in manifest files.
- Command output summary + `Unverified` Ledger for any platform toolchain absent in this environment.
```

## 9.2 New Feature — Complete Vertical Slice Prompt

```text
Implement `<FEATURE_NAME>` inside `<PROJECT_NAME>` as a single, complete, production-ready vertical slice.

### Context
- User Goal: `<WHAT_THE_USER_DOES_AND_WHY>`
- Entry Point: `<ROUTE / TAB / COMMAND / MENU>`
- Inputs: `<EXACT_FIELDS_TYPES_AND_CONSTRAINTS>`
- Outputs: `<EXACT_RETURN_SCHEMA_AND_UI_REPRESENTATION>`
- Offline Requirement: `<MUST_WORK_OFFLINE: YES/NO + LOCAL_STORAGE_ENGINE>`
- Out of Scope: `<EXPLICITLY_EXCLUDED_FEATURES>`

### Mandatory Implementation Steps
1. Contract First (`[SRC_DIR]/core/`):
   - Define request schema, response `Result<T>` discriminated union, validation bounds, and explicit machine-readable error codes (`<FEATURE>_INVALID_INPUT`, `<FEATURE>_TIMEOUT`, `<FEATURE>_OFFLINE`, `<FEATURE>_IO_FAILED`).
   - Zero `any`, zero loosely typed `Record<string, unknown>` leaking into UI components.
2. Core Logic & Persistence:
   - Validate and sanitize every input at the boundary before calling parsers, DBs, subprocesses, or network APIs.
   - Use parameterized queries / prepared statements for all DB operations.
   - Write files atomically (write temp file -> fsync -> atomic rename).
   - Add explicit timeout + cancellation (`AbortController` / cancellation token) for every async operation.
3. UI Integration (Zero CLS, Full State Coverage):
   - Render LoadState explicitly: `uninitialized`, `loading` (layout-synced skeleton, `120ms` anti-flash delay on warm transitions), `ready`, `degraded`, `offline`, `conflict`, and `error` (human-readable cause + error code + working Retry button).
   - Use `font-variant-numeric: tabular-nums` on every numeric value, timer, counter, table cell, and readout.
   - Ensure full keyboard navigation, visible focus rings, `aria-busy="true"` while loading, and `aria-live="polite"` on status transitions.
   - Dispose every listener, subscription, timer, worker, stream, and GPU/canvas context on unmount or error.
4. Tests:
   - Unit tests: valid happy path, boundary values (empty, min, max, unicode, malformed), error mapping, cancellation/timeout.
   - Integration test: end-to-end transition `loading -> ready` and `loading -> error -> retry -> ready`.

### Required Output
1. Changed file tree (only files touched for `<FEATURE_NAME>`).
2. Contract schema summary + error code table.
3. Test execution results + `Unverified` Ledger.
```

## 9.3 Permanent Zero-CLS Layout-Synced Skeleton Refactor Prompt

```text
Audit and permanently eliminate ALL skeleton-loading flicker, layout shift (`CLS > 0`), stuck skeletons, and bounding-box mismatches across `<LIST_ALL_VIEWS_OR_TABS>`.

### Hard Rules (Zero Exceptions)
1. Ban Standalone Guessed Skeletons: build shared geometry frame/slot primitives where `loading` and `ready` render inside the EXACT SAME outer container, CSS Grid/Flex tracks, padding, gaps, borders, corner radii, and `aspect-ratio`.
2. Mathematical Zero CLS (`CLS = 0.00`): pre-reserve exact geometry before async data/WASM/IPC/network resolves; apply `tabular-nums` to all numeric readouts.
3. Deterministic State Sync: bind every skeleton strictly to `LoadState` (`uninitialized | loading | ready | degraded | offline | conflict | error`) — NEVER arbitrary `setTimeout` delays or unlinked booleans. Add a `120ms` anti-flash delay on warm navigations; show immediately only on cold start with zero local cache. NEVER revert an already-`ready` view back to a full-page skeleton during background sync.
4. GPU-Composited Motion & Accessibility: animate shimmer strictly via `transform`/`opacity`. NEVER layer `backdrop-filter: blur(...)` over live WebGL, `<canvas>`, video, or native surface viewports. Disable shimmer (`0ms` static neutral block) under `prefers-reduced-motion: reduce` and Low Battery Mode.
5. Automated Bounding-Box Parity Test: measure `getBoundingClientRect()` in `loading` vs `ready` at desktop (`1280×800`) and mobile (`390×844`); fail if `max(|dx|, |dy|, |dw|, |dh|) > 1px`.

### Required Output
- Skeleton Geometry Audit Table: `Component | Viewport | Loading Rect (x,y,w,h) | Ready Rect (x,y,w,h) | Max Delta px | CLS`
- List of deleted/replaced hardcoded skeleton files.
- Test results + `Unverified` Ledger.
```

## 9.4 Deep Root-Cause Debugging & Regression Fix Prompt

```text
Diagnose and permanently fix the following bug WITHOUT patching symptoms or suppressing errors.

### Bug Report
- Observed Behavior: `<EXACT_ERROR_MESSAGE_OR_WRONG_BEHAVIOR>`
- Expected Behavior: `<EXACT_CORRECT_BEHAVIOR>`
- Reproduction Steps: `<1, 2, 3...>`
- Affected Platform(s): `<OS / BROWSER / DEVICE / VERSION>`

### Debugging Protocol
1. Reproduce First: run failing test or trace exact code path from trigger to failure.
2. Root-Cause Proof: identify exact file path(s), line number(s), and broken invariant. Do NOT guess.
3. Minimal, Clean Fix: fix root cause with smallest diff matching repo conventions.
4. Check Sibling Paths: search repo for the same buggy pattern and report (or fix if directly in scope).
5. Regression Test: add an automated test that fails before the fix and passes after.

### Required Output
- Root Cause (file + line + 2-3 sentence explanation).
- Exact diff summary.
- Regression test name + command to run it.
- `Unverified` Ledger for any platform/device reproduction not possible here.
```

## 9.5 Security, Privacy & Dependency Audit Prompt

```text
Perform a thorough security, privacy, and dependency audit of `<TARGET_SCOPE_OR_WHOLE_REPO>` against `docs/SECURITY_AND_COMPLIANCE.md`.

### Audit Checklist (Inspect Real Files — Do Not Assume)
1. Injection & Code Execution: search for `eval(`, `new Function(`, `dangerouslySetInnerHTML`, `innerHTML`, `outerHTML`, `document.write`, `child_process.exec`, `shell=True`, `os.system`, raw SQL string concatenation.
2. Secrets & Sensitive Data: search for hardcoded API keys, bearer tokens, private keys, signing keystores, tracked `.env` files, or PII in logs/analytics.
3. Filesystem & Archive Safety: canonical path containment; zip-slip (`../`), symlinks, absolute paths, zip-bomb caps, header consistency.
4. Network, CSP & Permissions: HTTPS-only, strict CSP (no `unsafe-eval`, no unrestricted wildcard script sources), least-privilege capabilities.
5. Error Handling & Resilience: empty `catch {}`, ignored I/O results, unbounded retry loops, missing timeouts, unhandled rejections.
6. Dependency & License Hygiene: check lockfiles against CVEs (`npm audit` / `cargo audit` / `pip-audit` where available) and Dec 2026 security floors (`docs/SECURITY_AND_COMPLIANCE.md` §B.9.1), SPDX licenses, link mode, attribution notices.

### Required Output
Prioritized findings table: `Severity | File:Line | Issue | Exploit/Failure Scenario | Concrete Fix`
Fix all `CRITICAL` and `HIGH` issues immediately and log unrun audit CLI commands in the `Unverified` Ledger.
```

## 9.6 Performance, Memory & Binary/Bundle Size Optimization Prompt

```text
Optimize `<TARGET: runtime speed / memory / web bundle / desktop installer / mobile APK>` for `<PROJECT_NAME>` without breaking correctness or shipping mocks.

### Hard Rules
- Measure First, Cut Second: capture baseline top 20 largest files/chunks/assets/native libs.
- Zero Fake Cuts: never strip required features, weaken error handling, or replace real engines with stubs.
- Target Budgets: Web (`< X KB` gzipped initial JS) · Desktop installer (`X-Y MB`) · Mobile APK/AAB (`X-Y MB`, single required ABI, stripped symbols, required ELF page alignment).

### Checklist
1. Remove unused deps, dead exports, duplicate ABIs, unstripped debug symbols (`.pdb`, DWARF), and test fixtures from release artifacts.
2. Enable release compiler optimizations (`opt-level`, LTO, tree-shaking, `strip = "symbols"` / `llvm-strip --strip-unneeded`).
3. Move heavy optional offline packs/assets/models to on-demand DLC with SHA-256 verification and atomic install.
4. Eliminate redundant re-renders, main-thread blocking loops, synchronous UI-thread disk I/O, and unclosed listeners/streams/GPU buffers.

### Required Output
- Before vs. After Size/Timing Table (including top 20 largest entries).
- Exact compiler/bundler flags changed.
- `Unverified` Ledger for any release build or profiler run requiring a local toolchain.
```

## 9.7 Multi-Agent PR / Diff Review & Convergence Triage Prompt

```text
Review the current `git diff` (or PR `<NUMBER/BRANCH>`) from 6 specialist perspectives in a single structured pass:
1. Architecture & Contracts (boundaries, single source of truth, state machines)
2. Correctness & Edge Cases (null/empty/max/timeout/offline/concurrency/races)
3. Security & Privacy (injection, authz, secrets, path traversal, CSP, permissions)
4. Performance & Layout (CLS, re-renders, main-thread blocking, memory leaks, bundle size)
5. Accessibility & UX (keyboard nav, focus, contrast, `aria-*`, `prefers-reduced-motion`, `tabular-nums`, honest error UI)
6. Build, CI & Release Hygiene (lockfiles, stripping, signing, license notices, cross-platform breakage)

### Convergence Scoring Rule
- UNANIMOUS / BLOCKING (5-6 lenses or any security/data-loss defect): Must fix before merge.
- MAJORITY / STRUCTURAL (3-4 lenses): Fix now or file tracked follow-up.
- UNIQUE / MINOR (1-2 lenses): Triage individually.

### Required Output
- Verdict: `APPROVE | APPROVE WITH MINOR NITS | REQUEST CHANGES`
- Table: `Tier | Lens(es) | File:Line | Issue | Why It Matters | Exact Fix`
- Untested paths to add to the `Unverified` Ledger.
```

## 9.8 DLC / Offline Pack Manager & Resumable Installer Prompt

```text
Design and implement a hardened, resumable DLC / Offline Pack Manager for `<PROJECT_NAME>`.

### Explicit State Machine (Persisted Atomically Per Pack)
`NOT_INSTALLED | DOWNLOADING | VERIFYING | EXTRACTING | READY | DEGRADED | ERROR`

### Manifest Schema (`dlc-manifest.json` — unbundled artifact)
Every entry MUST declare: `id`, `version` (semver), `platform`, `url` (HTTPS only), `sha256` (64-char hex), `compressedBytes`, `installedBytes`, `license` (SPDX), `minAppVersion`.

### Mandatory Installer Pipeline
1. Disk-Space Precheck: free space >= `compressedBytes + installedBytes + 128 MB`.
2. Resumable Streaming Download: `<packId>.part` with HTTP `Range` resume, progress %, speed (`tabular-nums`), pause, and cancel.
3. SHA-256 Verification: streaming digest check before extraction; on mismatch delete `.part`, set `ERROR`, show Retry.
4. Safe Extraction: block zip-slip (`../`), symlinks, absolute paths, and zip bombs (max ratio + byte cap).
5. Atomic Commit: rename verified folder into final DLC directory transactionally; update local registry atomically.
6. Integrity & Purge UI: one-click Verify Integrity and Uninstall (Purge) with reclaimed bytes shown.
7. Zero Silent Fallbacks: uninstalled required pack renders explicit "Pack not installed" panel with exact size and Download CTA.

### Required Output
- Pack manifest JSON schema + TypeScript/Rust types.
- State transition test coverage (corrupted hash, interrupted download, insufficient disk space, zip-slip).
- `Unverified` Ledger for live CDN/network tests not executable offline.
```

## 9.9 CI/CD Release Pipeline & Verification Ledger Prompt

```text
Create or harden GitHub Actions workflows in `.github/workflows/` (unbundled) for `<PROJECT_NAME>` (`<PLATFORMS>`).

### Mandatory Workflow Guarantees
1. CI PR Gate (`ci.yml`): least-privilege `permissions: { contents: read }`; pinned action SHAs; frozen lockfile install -> typecheck -> lint -> unit tests -> layout parity test -> dependency security audit -> production build.
2. Release Build Workflow (`release.yml`): trigger on `v*` tags or `workflow_dispatch`; verify stripped artifacts, target ABI/page alignment (e.g., Android 16 KB ELF via `zipalign -c -P 16 -v 4`), size band; print top 20 largest files/entries and final size; upload with `.sha256` sidecar and third-party license notices.
3. Fail Fast & Honest Logs: NEVER use `continue-on-error: true` to hide broken builds, tests, or security gates.

### Required Output
- Created/updated `.github/workflows/*.yml` files.
- Exact secrets/env vars to configure in GitHub Settings (never hardcoded values).
- `Unverified` Ledger with copy-paste local equivalents for every CI step.
```

## 9.10 Pre-Ship Release Gate & Final Handoff Prompt

```text
Run the final pre-ship release gate for `<PROJECT_NAME>` version `<VERSION>`.

### Final Verification Checklist
- [ ] Clean working tree on intended release branch (`git status` clean).
- [ ] Zero empty `catch {}`, `eval()`, `new Function()`, hardcoded secrets, or unimplemented stubs.
- [ ] All async flows tested for `loading`, `ready`, `degraded`, `offline`, `conflict`, `error`, timeout, and cancellation.
- [ ] Zero layout shift (`CLS = 0.00`), `|loadingRect - readyRect| <= 1px`, `tabular-nums`, and `prefers-reduced-motion` verified.
- [ ] Dependency security audit clean (or documented exceptions).
- [ ] Third-party license notices bundled for every shipped library/engine.
- [ ] Release artifacts built, stripped, aligned, checksummed (SHA-256), and within size budgets.
- [ ] `README.md` §11 (Changelog) updated with user-facing and breaking changes.

### Final Delivery Format (Mandatory)
1. Release Summary (what shipped, commit SHA, version tag).
2. Artifact Size & Checksum Table (`Platform | File | Size | SHA-256 | Target Band Status`).
3. Skeleton / Performance Audit Table (if UI changed).
4. `Unverified` Ledger — EVERY unrun command, device test, installer check, or store validation with exact copy-paste local commands.
```

## 9.11 Aceternity UI (`@aceternity`) Registry Setup & Integration Prompt

```text
Set up this React + Tailwind CSS project for Aceternity UI safely (obeying `AGENTS.md` `RULE-01..14`, `docs/SPEC.md` §3.10, and `docs/SECURITY_AND_COMPLIANCE.md` §B.9.2):

1. If there is no `components.json`, run `npx shadcn@latest init` (after inspecting `package.json` and existing Tailwind config — never overwrite custom tokens blindly).
2. Add `"@aceternity": "https://ui.aceternity.com/registry/{name}.json"` under `"registries"` in `components.json`.
3. Install `@aceternity/bento-grid` with `npx shadcn@latest add @aceternity/bento-grid` (or discover additional components via `npx shadcn@latest list @aceternity` / `npx shadcn@latest search @aceternity -q "<query>"`) and render it on the home page.
4. Before finishing, audit the copied `.tsx` and any newly added packages (`motion`, `clsx`, `tailwind-merge`, `lucide-react`, optional `three`/D3):
   - Zero `eval()`, `new Function()`, unsanitized HTML/SVG, dead buttons, or fake placeholder links presented as real features.
   - Explicit grid/card geometry so `CLS = 0.00` (`|loadingRect - readyRect| <= 1px`), `tabular-nums` for dynamic readouts, and WCAG 2.2 AA contrast in Light & Dark themes.
   - GPU-composited animations (`transform`/`opacity`) only, full `0ms` degradation under `prefers-reduced-motion` and Low Battery Mode, and NEVER `backdrop-filter: blur(...)` over live `<canvas>`/WebGL viewports.
   - Deterministic cleanup for all RAF loops, observers, event listeners, and WebGL contexts on unmount.
5. Run typecheck, lint, build, `[AUDIT_CMD]`, and `[LICENSE_AUDIT_CMD]`; record every unrun check honestly in the `Unverified` Ledger.
```

## 9.12 React Bits (`@react-bits` / `jsrepo`) Setup & Integration Prompt

```text
Add a React Bits component to this React project safely (obeying `AGENTS.md` `RULE-01..14`, `docs/SPEC.md` §3.11, and `docs/SECURITY_AND_COMPLIANCE.md` §B.9.2):

1. Optionally register `"@react-bits": "https://reactbits.dev/r/{name}.json"` under `"registries"` in `components.json` (never overwrite existing tokens or config blindly).
2. Install the chosen component using `<JS|TS>-<CSS|TW>` matching this repo's stack (default to `TS-TW` for TypeScript + Tailwind; example below uses `SplitText-JS-CSS`):
   - shadcn: `npx shadcn@latest add @react-bits/SplitText-JS-CSS`
   - jsrepo: `npx jsrepo@latest add https://reactbits.dev/r/SplitText-JS-CSS`
   - (Use `pnpm dlx`, `yarn`, or `bun x --bun` instead of `npx` if applicable, or copy directly from the component's **Code** tab after selecting JS/TS + CSS/TW in header Preferences and installing listed deps such as `npm install gsap`.)
3. Import and render the component (example: `import SplitText from "./SplitText"; <SplitText text="Hello, you!" delay={100} duration={0.6} />`), replacing any placeholder copy or dead handlers with real data/actions.
4. Before finishing, audit the copied source and any new packages (`gsap`, `motion`/`framer-motion`, `ogl`, `three`):
   - Zero `eval()`, `new Function()`, unsanitized HTML/SVG, external beacons, or dead controls.
   - Lock container height/line-height so text/scroll reveals keep `CLS = 0.00` (`|loadingRect - readyRect| <= 1px`) and `tabular-nums` for `CountUp`.
   - Render final text/static state immediately (`0ms`) under `prefers-reduced-motion` and Low Battery Mode; NEVER place `backdrop-filter: blur(...)` over live `<canvas>`, `ogl`, or `three` WebGL backgrounds.
   - Deterministic cleanup on unmount: `gsap.context().revert()` (incl. `ScrollTrigger`) and WebGL/RAF/observer/listener disposal.
   - Verify exact license terms (especially `gsap` for commercial/redistribution use) via `[LICENSE_AUDIT_CMD]` + `[LEGAL_OWNER]` review.
5. Run typecheck, lint, build, `[AUDIT_CMD]`, and `[LICENSE_AUDIT_CMD]`; record every unrun check honestly in the `Unverified` Ledger.
```
