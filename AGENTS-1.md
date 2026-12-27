# AGENTS.md — Autonomous & Human Engineering Operating Contract

> **Scope:** Authoritative operational contract for AI coding agents, automated refactorers, and human contributors operating inside `[PROJECT_NAME]`.
> **Precedence:** Explicit maintainer instructions in the active task override conventions here, except for **Hard Rules (`RULE-01` through `RULE-14`)**, which require an explicit, recorded security/architecture waiver (`ADR` using `docs/WORKFLOW_AND_TESTING.md` §8) before deviation.
> **Canonical 5-File Suite:** Operating rules → `AGENTS.md` *(this file)* · Setup, scripts, support, attribution notices & changelog → `README.md` · Product, architecture, UI, API, DB, Firestore & AI spec → `docs/SPEC.md` · Security disclosure, threat model, privacy & license intake → `docs/SECURITY_AND_COMPLIANCE.md` · Contributing, templates, CoC, testing, deployment, handoff, glossary, ADR & prompt playbook → `docs/WORKFLOW_AND_TESTING.md`.
> **Thin Tool Pointer Notes (Do Not Duplicate Rules Elsewhere):** When using tool-specific entry files (`CLAUDE.md`, `GEMINI.md`, `.github/copilot-instructions.md` — unbundled in this 5-file pack), keep them as thin pointers referencing **`AGENTS.md`** as the single source of truth, never maintaining duplicate prose rules inside them.
> **Consolidated Reference Metadata:** Source reference version `[AGENTS_REF_VERSION]` · Keep always-loaded root agent context lean (`100–200` lines target when splitting monorepo rules across nested `packages/<pkg>/AGENTS.md` or `.cursor/rules/*.mdc` path-scoped files).

---

## 1. Placeholder Reference Convention & Session Boot Protocol

Do **not** invent repository-specific values. If a `[PLACEHOLDER]` below has not yet been resolved in this repository, read the repo config first (`package.json`, `Cargo.toml`, `pyproject.toml`, `go.mod`, CI workflows) or stop and ask before mutating files that depend on it.

| Token | Meaning | Typical Discovery Source |
| :--- | :--- | :--- |
| `[PROJECT_NAME]` | Human-readable product/repo name | `README.md`, root manifest |
| `[ORG_NAME]` | Organization or owner slug | Git remote URL |
| `[REPO_URL]` | Canonical Git repository URL | `git remote -v` |
| `[DEFAULT_BRANCH]` | Protected integration branch (e.g., `main`) | Repository default branch |
| `[PRIMARY_LANGUAGE]` | Primary runtime language | Root manifest / `tsconfig.json` / `Cargo.toml` |
| `[RUNTIME_VERSION]` | Exact pinned runtime/toolchain version | `.tool-versions`, `.nvmrc`, `rust-toolchain.toml` |
| `[PACKAGE_MANAGER]` | Canonical package manager | Lockfile at repo root |
| `[INSTALL_CMD]` | Reproducible dependency install command | CI workflow |
| `[BUILD_CMD]` | Production build command | Root manifest / `Makefile` |
| `[TEST_CMD]` | Full automated test command | Root manifest / CI workflow |
| `[TEST_UNIT_CMD]` | Fast unit test subset command | Root manifest |
| `[TEST_INTEGRATION_CMD]` | Integration/contract test command | Root manifest |
| `[TEST_E2E_CMD]` | End-to-end test command | Root manifest |
| `[LINT_CMD]` | Static lint command | Root manifest / CI workflow |
| `[FORMAT_CHECK_CMD]` | Formatting verification command | Root manifest / CI workflow |
| `[TYPECHECK_CMD]` | Strict static typecheck command | Root manifest / CI workflow |
| `[SEC_SCAN_CMD]` | SAST / SCA / secret scan command | CI security workflow |
| `[AUDIT_CMD]` | Dependency floor / CVE audit command | Root manifest / CI workflow |
| `[PLATFORM_LIST]` | Supported OS/arch/browser targets | `docs/SPEC.md` §1.6, CI matrix |

### 1.1 Session-Start Loading Order (Keep Context Lean)
1. Read **`AGENTS.md`** completely (this contract: `RULE-01..14`, edit zones, command contract, doc-sync triggers, Honest Verification Ledger).
2. Read the live session handoff baton (`docs/WORKFLOW_AND_TESTING.md` §6) before planning or editing to verify branch, expected `HEAD` SHA, active constraints, and the single next task.
3. Load **only** the task-relevant sections on demand:
   - Requirements / NFR budgets, layers / state machines / IPC / zero-CLS, design tokens, backend API, DB/migrations, Firestore overlay, or runtime AI prompts → `docs/SPEC.md`
   - Public disclosure, STRIDE threat model, auth/parsers/archives/CSP/crypto, privacy/DSRs, or license intake → `docs/SECURITY_AND_COMPLIANCE.md`
   - Contributing, PR/issue templates, CoC, testing/fault/fuzz/matrix, deployment/rollback/SRE, glossary, ADR template, or copy-paste prompts → `docs/WORKFLOW_AND_TESTING.md`
   - Setup, env vars, scripts, support routing, attribution notices & changelog → `README.md`
4. **Tool-Specific Reminders (Claude / Gemini / Copilot):** Plan before mutating across `> 2` files; verify manifests before guessing; never read, print, or commit real `.env`/keychain/credential files; keep production secrets outside the working tree (do **not** treat ignore files like `.claudeignore`/`.cursorignore`/`.geminiignore` as security boundaries).
5. **Mandatory Session Boot Check (4 Items):** Before generating code or files in a fresh session, briefly confirm: (1) **Active Project** (strictly one; see Appendix A if multi-project), (2) **Execution Environment** (browser sandbox, desktop/native, mobile, or CI), (3) **Target Deliverable** (ADR, bug fix, module slice, audit, or release build), and (4) **Verification Access** (what can run now vs. `Unverified` ledger).
6. **Two-Strike Stop-Loss:** After **2 failed attempts** on the same check or fix, STOP patching and diagnose root cause before a third attempt.

---

## 2. Hard Non-Negotiable Rules (`RULE-01` through `RULE-14`)

Violating any rule below is a merge blocker regardless of whether tests appear green.

| Rule ID | Mandate | Enforcement Basis |
| :--- | :--- | :--- |
| `RULE-01` | **Zero Silent Failures:** No empty `catch {}`, no swallowed errors (`let _ = ...`, `.catch(() => {})`, `except: pass`, `_ = err`), and no returning default values to hide I/O, parsing, or auth failures. | Lint + Review + `docs/WORKFLOW_AND_TESTING.md` §4 |
| `RULE-02` | **Zero Dynamic Code Execution:** Never introduce `eval()`, `new Function()`, dynamic `import()` of untrusted strings, `exec` with interpolated shells, unsafe deserializers (`pickle.loads`, `yaml.load`), or raw SQL string concatenation. | SAST + `docs/SECURITY_AND_COMPLIANCE.md` §B |
| `RULE-03` | **Zero Fake Mocks in Live Code:** Never ship hardcoded stub data, fake success responses, `return true` auth bypasses, or mock clients inside production modules. Test doubles live strictly under `[TESTS_DIR]/` or explicit build-time/env-gated dev harnesses that fail hard in production builds. | Review + Build Guard |
| `RULE-04` | **Atomic File Writes:** Any write that mutates persistent config, state, exports, cache metadata, or project files must write to a sibling temporary file, flush/fsync, atomically rename into place, fsync the parent directory where supported, and delete temp artifacts on error. | Code Review + Fault Tests |
| `RULE-05` | **Explicit Timeouts & Bounded Retries:** Every network call, IPC request, subprocess, database query, and lock acquisition must carry an explicit timeout/deadline and cancellation handle. Retries must be bounded, allowlisted to transient failures only, use exponential backoff with jitter, and respect abort signals. | Static Audit + `docs/SPEC.md` §2 & §4 |
| `RULE-06` | **Deterministic Disposal & Teardown:** Every acquired handle, file descriptor, timer, event listener, subscription, DB connection, child process, worker, and object URL must be deterministically released in `finally` / `defer` / `using` / `Drop` / unmount cleanup paths. | Soak Tests + Review |
| `RULE-07` | **Strict Input & Archive Validation:** Treat every external input, IPC message, file, URL, environment value, header, and archive as hostile. Enforce schema allowlists, bounds, canonical path containment (zip-slip defense), decompression caps (zip-bomb defense), header/magic-byte consistency, XXE disabled, and HTML/SVG allowlist sanitization. | `docs/SECURITY_AND_COMPLIANCE.md` §B.6 + Fuzz Tests |
| `RULE-08` | **Strict Separation of Concerns & Project Isolation:** Respect module dependency layers (`docs/SPEC.md` §2.3). Never bypass domain services from UI layers, leak mutable state across modules/projects/tenants, or introduce cross-project cache/storage collisions. | Boundary Linter + Review |
| `RULE-09` | **Fail Closed on Security & Integrity:** When authorization, signature verification, license validation, schema validation, archive inspection, or config parsing fails or is ambiguous, deny access and abort safely rather than falling back to permissive defaults. | `docs/SECURITY_AND_COMPLIANCE.md` §B |
| `RULE-10` | **Zero Unrequested Scope Creep:** Keep diffs minimal and tightly scoped to the task. Never silently reformat unrelated files, upgrade unrelated dependencies, rename public APIs, delete failing tests, or loosen compiler/lint strictness. | Diff Audit |
| `RULE-11` | **No Secrets or PII in Code/Logs:** Never commit credentials, tokens, private keys, real customer data, or internal endpoints. Apply centralized log redaction before writing any diagnostic output. | Secret Scan + `docs/SECURITY_AND_COMPLIANCE.md` §C |
| `RULE-12` | **Doc-Sync Is Part of Done:** Behavior, API, schema, security, test, or UI contract changes are incomplete until every impacted doc listed in §8 is updated in the same change set. | PR Gate |
| `RULE-13` | **Honest Verification Ledger:** Never claim a build, test, lint, scan, signature, or runtime check passed unless you actually executed it in the current revision and observed exit code `0`. Label every unexecuted check explicitly as `Unverified` with the exact command required to run it. | PR Template + §10 |
| `RULE-14` | **Zero-CLS UI Contract:** Any UI change affecting loading, hydration, async imagery, lists, or error surfaces must reserve layout geometry up front and obey `docs/SPEC.md` §2.9 & §3. | Visual/CLS Check |

---

## 3. Repository Navigation Map (5-File Documentation Layout) & Edit Zones

```text
[REPO_ROOT]/
├── AGENTS.md                        # This file — agent & engineering contract
├── README.md                        # Setup, matrix, env, scripts, support, notices, changelog
├── LICENSE                          # [LICENSE_SPDX] license text (external/unbundled)
├── .github/
│   └── workflows/                   # CI/CD pipelines (unbundled; least-privilege, SHA-pinned)
├── docs/
│   ├── SPEC.md                      # PRD, architecture, design, API, DB, Firestore & AI prompts
│   ├── SECURITY_AND_COMPLIANCE.md   # Public disclosure, STRIDE model, privacy & license intake
│   ├── WORKFLOW_AND_TESTING.md      # Contributing, templates, CoC, tests, deploy, handoff, glossary, ADR, playbook
│   └── adr/                         # Accepted per-decision ADRs (unbundled; copy from §8 template)
├── [SRC_DIR]/
│   ├── core/                        # Layer 0-1: pure domain types, logic, errors
│   ├── app/                         # Layer 2: use-cases, orchestration, state
│   ├── adapters/                    # Layer 3: DB, FS, HTTP, IPC, crypto, plugins
│   ├── ui/                          # Layer 4: presentation, view models, skeletons
│   └── entry/                       # Composition root / CLI / server / main
├── [NATIVE_OR_PLUGIN_DIR]/          # Isolated native/WASM/plugin boundary
├── [TESTS_DIR]/
│   ├── unit/                        # Pure fast tests mirroring [SRC_DIR]
│   ├── integration/                 # Real IO/DB/FS/archive tests
│   ├── contract/                    # Schema, IPC, API compatibility tests
│   ├── e2e/                         # Full user journey tests
│   ├── fuzz/                        # Parser, archive, sanitizer fuzz harnesses
│   └── fixtures/                    # Deterministic synthetic fixtures (zero PII)
└── [SCRIPTS_DIR]/                   # Maintenance, verification, release scripts
```

| Zone / Path | Access Policy | Rules |
| :--- | :--- | :--- |
| `[SRC_DIR]/core/` | Editable | Pure logic only. Zero framework, DOM, FS, network, or clock imports. |
| `[SRC_DIR]/app/` | Editable | Orchestrates `core/` via injected ports/interfaces. No raw SDK calls. |
| `[SRC_DIR]/adapters/` | Editable | Implements ports using concrete I/O, DB, HTTP, FS, or OS APIs. Enforce timeouts, atomic writes, sanitization. |
| `[SRC_DIR]/ui/` *(incl. copied `@aceternity` & `@react-bits` components)* | Editable | Presentation + layout-locked loading states. Never import `adapters/` directly. Audit registry-copied JS/TS/JSX/TSX/CSS for `RULE-01..14`, zero-CLS, `prefers-reduced-motion`, GSAP/WebGL disposal, and no blur over live canvas before commit (`docs/SPEC.md` §3.10–§3.11). |
| `components.json` *(optional shadcn / `@aceternity` / `@react-bits` config)* | Restricted | Add third-party registries (e.g., `"@aceternity": "https://ui.aceternity.com/registry/{name}.json"`, `"@react-bits": "https://reactbits.dev/r/{name}.json"`) only when explicitly requested; treat fetched JSON/source as untrusted external code (`docs/SECURITY_AND_COMPLIANCE.md` §B.9.2). |
| `[NATIVE_OR_PLUGIN_DIR]/` | Restricted | Requires boundary/IPC/licensing check (`docs/SPEC.md` §2.8) and security review (`docs/SECURITY_AND_COMPLIANCE.md` §B). |
| `[LOCKFILE]` / manifests | Restricted | Modify only when task explicitly requires adding/updating/removing a dependency; record rationale + audit check. |
| `[GENERATED_DIR]/` / `dist/` | Read-only | Never hand-edit generated output; edit source generator inputs and re-run build command. |
| `[MIGRATIONS_DIR]/` | Append-only | Never edit an already-released migration file; create a new forward migration (`docs/SPEC.md` §5.6). |
| `.github/workflows/` | Restricted | Pin third-party actions to full 40-char commit SHAs; keep `permissions: read-all` default. |
| `docs/SECURITY_AND_COMPLIANCE.md` | Sync-required | Update on any auth, IPC, crypto, parser, dependency-floor, privacy, or disclosure-process change. |

---

## 4. Build, Test, Lint & Verification Command Contract

Run commands strictly from `[REPO_ROOT]`. If a command requires missing SDKs, credentials, OS targets, or network access, mark it `Unverified` rather than faking or bypassing it.

| Logical Action | Command Token | Side Effects | Timeout Budget | When Mandatory |
| :--- | :--- | :--- | :--- | :--- |
| Install deps | `[INSTALL_CMD]` | Mutates `[DEPS_DIR]` | `[TIMEOUT_INSTALL]` | Fresh checkout or lockfile change |
| Format check | `[FORMAT_CHECK_CMD]` | Read-only | `60s` | Every code/doc edit |
| Static lint | `[LINT_CMD]` | Read-only | `120s` | Every code edit |
| Strict typecheck | `[TYPECHECK_CMD]` | Read-only | `180s` | Every code/type/contract edit |
| Unit tests | `[TEST_UNIT_CMD]` | Ephemeral temp | `180s` | Every code edit |
| Integration tests | `[TEST_INTEGRATION_CMD]` | Temp DB/FS/loopback | `300s` | Any adapter/DB/FS/IPC/parser edit |
| E2E tests | `[TEST_E2E_CMD]` | Ephemeral runtime | `600s` | UI flow, routing, auth, release prep |
| Full test suite | `[TEST_CMD]` | Ephemeral | `900s` | Pre-PR / milestone exit |
| Production build | `[BUILD_CMD]` | Writes `[BUILD_OUT_DIR]` | `600s` | Any compile/bundle/config/UI edit |
| Security scan | `[SEC_SCAN_CMD]` | Read-only | `300s` | Auth, input, parser, IPC, deps, CI |
| Dependency audit | `[AUDIT_CMD]` | Network / advisory DB | `120s` | Any manifest/lockfile edit |

### 4.1 Command Execution Rules
1. Never wrap failing commands in `|| true`, `2>/dev/null`, or exit-code masking scripts.
2. Capture and inspect the real exit code and final error/summary output.
3. Never run destructive commands (`rm -rf` outside verified temp dirs, `git reset --hard`, `git push --force`, database drops against non-ephemeral targets) without explicit human approval.
4. Keep commands reproducible across shells; cite exact flags used when recording results in the Verification Ledger.

### 4.2 Agent Tool & Command Safety Matrix

Configure matching deny/ask rules inside your agent runner's settings file (e.g., `.claude/settings.json` or equivalent sandbox policy) — **prose alone is not a security barrier**.

| Category | Examples | Recommended Agent Policy |
| :--- | :--- | :---: |
| **Safe Read-Only Inspection** | `git status`, `git diff`, `git log`, `ls`, file reads inside repo (excl. secret files), `[FORMAT_CHECK_CMD]`, `[LINT_CMD]`, `[TYPECHECK_CMD]` | **Auto-Allow** |
| **Bounded Local Verification** | `[TEST_UNIT_CMD]`, `[TEST_CONTRACT_CMD]`, `[TEST_INTEGRATION_CMD]`, `[BUILD_CMD]`, `[ARCH_LINT_CMD]` | **Auto-Allow** (ephemeral temp only) |
| **State-Mutating / External / Installs** | `[INSTALL_CMD]` (adding/upgrading deps), `[MIGRATE_DEV_CMD]`, `git commit`, `git push`, creating PRs/issues, outbound network calls, `[DOCKER_BUILD_CMD]` | **Ask First** (human confirms exact command) |
| **Destructive / Privileged / Secret-Touching** | `rm -rf` outside verified temp dir, `git push --force`, `git reset --hard`, reading `.env`/private keys/keychain/prod creds, running DDL/drops on non-ephemeral DBs, bypassing hooks (`--no-verify`), disabling TLS verify (`-k`), modifying signing keys | **DENY** |

---

## 5. Multi-Language Forbidden Patterns vs. Required Patterns

### 5.1 Swallowed Exceptions & I/O Errors (`RULE-01`)

**TypeScript / JavaScript:**
```ts
// FORBIDDEN: hides corrupt state, permission errors, and bugs
try {
  const raw = await fs.readFile(configPath, "utf8");
  return JSON.parse(raw);
} catch {}
return {};

// REQUIRED: explicit classification, contextual logging (redacted), fail-closed propagation
try {
  const raw = await fs.readFile(configPath, "utf8");
  return validateConfig(JSON.parse(raw));
} catch (err: unknown) {
  throw new AppError({
    code: isEnoentError(err) ? "CONFIG_NOT_FOUND" : "CONFIG_INVALID",
    category: isEnoentError(err) ? "not_found" : "storage",
    message: isEnoentError(err) ? "Required configuration file is missing" : "Failed to load configuration",
    retryable: false,
    traceId,
    cause: err,
    context: { configKey: "primary" }, // never log sensitive full paths/secrets
  });
}
```

**Rust:**
```rust
// FORBIDDEN: silently discards write failure and risks partial/missing state
let _ = std::fs::write(&path, &bytes);

// REQUIRED: propagate structured error with operation context
atomic_fs::write_bytes(&path, &bytes)
    .map_err(|source| StorageError::AtomicWrite { resource: "workspace_state", source })?;
```

**Python:**
```python
# FORBIDDEN: broad bare except swallows KeyboardInterrupt, bugs, and IO errors
try:
    sync_item(item)
except Exception:
    pass

# REQUIRED: catch narrow expected exceptions, re-raise unexpected bugs, log redacted context
try:
    sync_item(item)
except TransientTransportError as err:
    logger.warning("sync_retry_scheduled", extra={"trace_id": trace_id, "code": err.code})
    schedule_retry(item, err)
```

**Go:**
```go
// FORBIDDEN: discards error silently
_ = f.Sync()
_ = os.Rename(tmp, target)

// REQUIRED: check and wrap every I/O error
if err := f.Sync(); err != nil {
    return fmt.Errorf("sync temp file for %s: %w", resourceName, err)
}
if err := f.Close(); err != nil {
    return fmt.Errorf("close temp file for %s: %w", resourceName, err)
}
if err := os.Rename(tmp, target); err != nil {
    return fmt.Errorf("atomic rename for %s: %w", resourceName, err)
}
```

### 5.2 Dynamic Code Execution, Shell & SQL Safety (`RULE-02`, `RULE-07`)
```ts
// FORBIDDEN: arbitrary code execution + shell injection + SQL injection
const fn = new Function("ctx", userFormula);
exec(`convert ${userFilename} out.png`);
db.query(`SELECT * FROM items WHERE id = '${id}'`);

// REQUIRED: declarative AST evaluator, arg-array exec with shell:false, parameterized query
const result = evaluateSafeExpression(parseAllowedAst(userFormula), allowedVars);
await execFileAsync(CONVERT_BIN, ["--", validatedInputPath, validatedOutputPath], {
  shell: false,
  timeout: 10_000,
  signal: abortController.signal,
});
await db.query("SELECT id, name FROM items WHERE workspace_id = $1 AND id = $2", [workspaceId, id]);
```
```python
# Python subprocess: shell=False arg array, '--' terminator, minimal env allowlist, timeout
minimal_env = {"PATH": "/usr/bin:/bin", "LC_ALL": "C.UTF-8"}
proc = subprocess.run(
    [PINNED_BIN, "--format", "json", "--", validated_input_path],
    shell=False, env=minimal_env, timeout=10, capture_output=True, check=False,
)
if proc.returncode != 0:
    raise ToolExecutionError(code="TOOL_FAILED", exit_code=proc.returncode)
```
*(Cap captured `stdout`/`stderr` byte sizes in streaming wrappers so a noisy child process cannot OOM the host.)*

### 5.3 Fake Mocks in Live Production Paths (`RULE-03`)
```ts
// FORBIDDEN: fake success shipped in live adapter
export async function verifyLicense(token: string): Promise<LicenseStatus> {
  return { valid: true, tier: "pro" }; // silent bypass / TODO stub
}

// REQUIRED: real verifier in live path; fail closed; test doubles live in [TESTS_DIR]/
export async function verifyLicense(token: string, verifier: SignatureVerifier): Promise<LicenseStatus> {
  if (token.trim().length === 0) return { valid: false, reason: "MISSING_TOKEN" };
  return verifier.verifyEd25519(token);
}
```

### 5.4 Non-Atomic Writes (`RULE-04`, `RULE-06`)
```ts
// FORBIDDEN: crash/ENOSPC mid-write truncates and corrupts the existing file
await fs.writeFile(targetPath, JSON.stringify(state), "utf8");

// REQUIRED: sibling temp file -> flush/fsync -> atomic rename -> cleanup on failure
export async function writeFileAtomic(targetPath: string, data: Uint8Array): Promise<void> {
  const dir = path.dirname(targetPath);
  const tmpPath = path.join(dir, `.${path.basename(targetPath)}.${crypto.randomUUID()}.tmp`);
  let handle: fs.FileHandle | undefined;
  try {
    handle = await fs.open(tmpPath, "wx", 0o600);
    await handle.writeFile(data);
    await handle.sync();
    await handle.close();
    handle = undefined;
    await fs.rename(tmpPath, targetPath); // bounded retry on transient Win EACCES/EBUSY/EPERM AV locks (e.g., 3 attempts, 20ms/50ms/120ms)
    await syncDirectoryBestEffort(dir); // log explicit warning if POSIX returns EINVAL/EROFS; never silently swallow unexpected errors
  } catch (err) {
    if (handle) await handle.close().catch((closeErr) => logCloseFailure(closeErr));
    await fs.unlink(tmpPath).catch((unlinkErr) => {
      if (!isEnoentError(unlinkErr)) logTempCleanupFailure(unlinkErr);
    });
    throw err;
  }
}
```

### 5.5 Missing Timeouts, Unbounded Retries & Leaked Handles (`RULE-05`, `RULE-06`)
```ts
// FORBIDDEN: hangs forever, retries non-idempotent 500s infinitely, leaks timer
while (true) {
  try { return await fetch(url, { method: "POST", body }); } catch { await sleep(1000); }
}

// REQUIRED: per-attempt timeout, parent AbortSignal, bounded retries, jitter, retryable allowlist
export async function fetchWithRetry(
  url: string, init: RequestInit,
  opts: { maxAttempts: number; timeoutMs: number; signal?: AbortSignal; idempotent: boolean },
): Promise<Response> {
  const attempts = opts.idempotent ? Math.min(Math.max(opts.maxAttempts, 1), 4) : 1;
  let lastError: unknown;
  for (let attempt = 1; attempt <= attempts; attempt++) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(new Error("REQUEST_TIMEOUT")), opts.timeoutMs);
    const onParentAbort = () => controller.abort(opts.signal?.reason);
    opts.signal?.addEventListener("abort", onParentAbort, { once: true });
    try {
      const res = await fetch(url, { ...init, signal: controller.signal });
      if (isTransientStatus(res.status) && attempt < attempts) {
        await res.body?.cancel();
        await waitBackoffWithJitter(attempt, opts.signal);
        continue;
      }
      return res;
    } catch (err) {
      lastError = err;
      if (opts.signal?.aborted || attempt >= attempts || !isTransientTransportError(err)) throw err;
      await waitBackoffWithJitter(attempt, opts.signal);
    } finally {
      clearTimeout(timer);
      opts.signal?.removeEventListener("abort", onParentAbort);
    }
  }
  throw lastError;
}
```
*Deterministic Disposal:* Release timers (`clearTimeout`/`clearInterval`), event listeners (`removeEventListener` or `{ signal }`), file handles, sockets, DB connections/txs, child processes/workers, blob/object URLs (`URL.revokeObjectURL`), and GPU/WASM allocations across all three exits (success, error, cancel).

### 5.6 Unsafe Path, Archive & Cache Handling (`RULE-07`, `RULE-08`)
- Resolve `rootReal = realpath(extractDir)` once; reject absolute paths, drive prefixes, `..` segments, NUL bytes, trailing dot/space, NTFS ADS (`:`), Windows reserved basenames (`CON`, `PRN`, `AUX`, `NUL`, `COM1–9`, `LPT1–9`), encrypted entries (unless supported), symlinks, hardlinks, FIFOs, sockets, device nodes, and case-folded/NFC duplicates.
- Verify `target === rootReal || target.startsWith(rootReal + path.sep)`; verify header consistency and actual streamed byte/ratio/entry/depth caps (`docs/SECURITY_AND_COMPLIANCE.md` §B.6). Extract to staging, validate fully, swap atomically, delete staging on any failure.
- **Workspace-Scoped Cache Keys:** Never key caches solely by `recordId` — enforce bounded LRU + TTL and invalidate on mutation, logout, role downgrade, or workspace switch (never cache authZ decisions across role updates):
```ts
// REQUIRED: branded workspaceId + schema/version key
function buildCacheKey(workspaceId: WorkspaceId, recordId: RecordId, version: number): string {
  return `${workspaceId}\0rec\0${recordId}\0v${version}`;
}
```

---

## 6. Change Scoping, Execution Loops & Anti-Slopsquatting Protocol

### 6.1 Eight-Step Execution Sequence
1. **Discover:** Read target files, callers, tests, and relevant spec sections. Reuse existing helpers.
2. **Plan:** Define minimal file touch list, invariants, failure modes, edge cases, and verification commands. Confirm layer direction (`docs/SPEC.md` §2.3).
3. **Implement:** Write focused, cohesive changes obeying `RULE-01..14`.
4. **Add/Update Tests:** Failing-before-fix regression test for bugs (`test_reg_[ISSUE_ID]_...`); deterministic branch/error tests for new logic (`docs/WORKFLOW_AND_TESTING.md` §4).
5. **Sync Documentation:** Update every doc triggered in §8 in the same change set.
6. **Verify Honestly:** Execute applicable commands from §4.
7. **Self-Review (Multi-Lens):** Run §9 convergence triage before handoff.
8. **Report:** Emit concise diff summary, assumptions, executed output summary, and the `Unverified` Ledger (§10).

*Explicitly Forbidden:* Deleting/skipping (`.skip`/`#[ignore]`) or weakening failing tests; global `# eslint-disable`/`@ts-ignore`/`@ts-expect-error`/`#[allow(...)]`/`# noqa`; touching unrelated files/git history/release configs; adding unnecessary dependencies; committing debug logs, dead code, temp scripts, or unowned `TODO`s (require `TODO([ISSUE_ID]): ...`).

### 6.2 Anti-"Slopsquatting" & Dependency Intake (7 Steps)
Before installing any new package:
1. Check stdlib & existing deps first (if `<= 40` clean lines suffice, skip the package).
2. Confirm exact registry existence (`npm`, `PyPI`, `crates.io`, Go proxy), scoped namespace (`@org/pkg`), homepage, and matching upstream repo URL.
3. Check provenance & health (real release history, active maintainers, signed releases where available).
4. Pin exact version & commit lockfile (never `*` or `latest`).
5. Inspect install-script risk (`postinstall`, `preinstall`, `build.rs`).
6. Run `[LICENSE_AUDIT_CMD]` (`docs/SECURITY_AND_COMPLIANCE.md` §D) and `[AUDIT_CMD]` (`docs/SECURITY_AND_COMPLIANCE.md` §B.9).
7. Record the 6-point intake rationale in the PR description (`docs/WORKFLOW_AND_TESTING.md` §1.9 & §2.1).
8. **Remote Component Registries (`shadcn` / `jsrepo` / `@aceternity` / `@react-bits`):** Before running `npx shadcn@latest add @aceternity/<name>`, `npx shadcn@latest add @react-bits/<Component>-<JS|TS>-<CSS|TW>`, or `npx jsrepo@latest add https://reactbits.dev/r/<Component>-<JS|TS>-<CSS|TW>`, verify the exact registry origin (`https://ui.aceternity.com/registry/{name}.json` or `https://reactbits.dev/r/{name}.json`), inspect the fetched JSON/source diff (or manual Code-tab copy), audit every new transitive package (`motion`/`framer-motion`, `gsap`, `ogl`, `three`, `clsx`, `tailwind-merge`, `lucide-react`) plus its license terms (especially `gsap` commercial/redistribution terms), and ensure copied components do not violate `RULE-01..14` or bypass `prefers-reduced-motion`.

### 6.3 Copy-Paste Operational Checklists
- **Bug-Fix Execution Loop:** (1) Reproduce deterministically (`test_reg_[ISSUE_ID]_...`). (2) Identify root cause and check sibling paths. (3) Minimal scoped fix obeying `RULE-01..14`. (4) Confirm `Fail -> Pass` + affected suite. (5) §8 doc-sync + §9 multi-lens review. (6) Report exact checks + `Unverified` Ledger + update `docs/WORKFLOW_AND_TESTING.md` §6.
- **Feature Vertical-Slice Loop:** (1) Confirm `FR-*`/`NFR-*`/`TH-*`/`ADR` alignment. (2) Build inward-out (`L0–L1` types -> `L2` use-case + authZ -> `L3` adapter + atomic/timeout/validation -> `L4` zero-CLS UI states). (3) Unit, integration/fault, contract, and E2E/CLS tests. (4) Static + test + build checks + Honest Verification Ledger. (5) Sync docs (§8) + `README.md` §11 (`[Unreleased]`) + `docs/WORKFLOW_AND_TESTING.md` §6.
- **End-of-Session Handoff Loop:** (1) Inspect `git status` and `git diff --stat`. (2) Confirm zero secrets, real PII, or unflagged stubs. (3) Verify every test claim matches commands actually run on final `HEAD` SHA. (4) Overwrite `docs/WORKFLOW_AND_TESTING.md` §6 with exact SHA, inventory, constraints, blockers, `Unverified` checks, and the single next concrete task.

---

## 7. Error-Handling & Observability Mandate

| Field | Required | Audience | Example / Rule |
| :--- | :---: | :--- | :--- |
| `code` | Yes | Machine + Caller | Stable `SCREAMING_SNAKE_CASE` enum (e.g., `ARCHIVE_ZIP_SLIP`) |
| `message` | Yes | User-safe | Actionable, non-sensitive summary; zero SQL, paths, stack traces, or tokens |
| `retryable` | Yes | Client / Worker | Explicit boolean; drives bounded retry policy |
| `category` | Yes | Ops / Metrics | `validation` \| `auth` \| `not_found` \| `conflict` \| `timeout` \| `rate_limit` \| `storage` \| `external` \| `internal` |
| `traceId` | Yes | Logs + Support | Propagated correlation ID across UI -> IPC -> Backend -> DB |
| `cause` | Internal only | Logs (redacted) | Underlying error preserved for root-cause debugging; stripped at untrusted boundaries |
| `context` | Optional | Logs (redacted) | Allowlisted non-sensitive identifiers (`jobId`, `schemaVersion`, `attempt`) |

```text
Error occurred at boundary
├── Touches authN, authZ, tenant isolation, crypto, license, signature, archive safety, or input validation?
│   └── YES ──► FAIL CLOSED (deny / abort / rollback; emit security audit event)
├── Touches persistent state mutation (write, delete, migration, export)?
│   └── YES ──► FAIL CLOSED (abort transaction / discard temp file; preserve last known good state)
├── Touches non-critical enhancement (analytics, telemetry export, decorative avatar, update check)?
│   └── YES ──► FAIL DEGRADED (skip non-critical side effect, log structured warning/metric, preserve core flow)
└── Ambiguous classification?
    └── DEFAULT ──► FAIL CLOSED and surface explicit recoverable error state
```

---

## 8. Doc-Sync Triggers Matrix (5-File Suite)

| Change Type | Mandatory Documents to Update |
| :--- | :--- |
| Features, requirements, NFR budgets, architecture, state machines, IPC, caching, offline sync, plugins, design tokens, skeletons, Aceternity UI (`@aceternity`) & React Bits (`@react-bits` / `jsrepo`) registry components, API, DB, migrations, Firestore overlay, or AI prompts/evals | `docs/SPEC.md` (+ `README.md` if user-visible or env/setup changed; + ADR in `docs/adr/` if structural) |
| AuthN/AuthZ, session, crypto, input/archive parser, CSP/IPC hardening, secrets, dep floors, disclosure/supported versions, privacy/data inventory, consent, DSRs, sub-processors, or license tiers | `docs/SECURITY_AND_COMPLIANCE.md` (+ `README.md` §10 for attribution tables / §11 for security changelog entries) |
| Contributing rules, PR/issue templates, CoC, test layers, coverage, CI gates, platform matrix, quarantine, deployment/signing/rollback/SRE, session handoff, glossary, ADR template, or prompt playbook | `docs/WORKFLOW_AND_TESTING.md` |
| Repo scripts, prerequisites, setup, env vars, build matrix, support channels, attribution notices, or releases | `README.md` (+ `AGENTS.md` if command tokens/edit zones change) |
| Hard rules, edit zones, tool safety matrix, or doc-sync triggers | `AGENTS.md` |

---

## 9. Multi-Lens Review Convergence & Definition of Done

Review non-trivial diffs independently through **5 lenses** *(optional 6-agent split: `silent-failure-hunter`, `pr-test-analyzer`, `type-design-analyzer`, `comment-analyzer`, `code-reviewer` confidence `>= 80`, and `code-simplifier`)*:
1. **Correctness & Edge Cases:** Off-by-one, empty/null/Unicode/RTL/NUL/huge inputs, partial failures, idempotency, illegal state transitions, clock skew/DST.
2. **Security & Privacy:** Trust boundaries (`TB-01..08`), authZ/`workspaceId`, archive/XML/HTML/SVG/SSRF/injection, fail-closed behavior, secrets/PII redaction.
3. **Architecture & Maintainability:** `L0–L4` direction, zero circular imports, atomic writes (`RULE-04`), timeouts/retries (`RULE-05`), disposal (`RULE-06`), zero fake mocks (`RULE-03`), doc-sync (`§8`).
4. **Performance, Resilience & UX:** Main-thread blocking (`> 16.7ms`), bounded caches/queues, N+1 queries, bundle/binary budgets, offline/degraded UX, zero-CLS (`<= [MAX_CLS]`), keyboard & `axe` a11y.
5. **Testability & Honesty:** Failing-before-fix regression tests, error/timeout/authZ-denial paths, zero arbitrary sleeps/globals/`.skip`, accurate `Unverified` Ledger.

| Convergence Tier | Definition | Required Action |
| :--- | :--- | :--- |
| **`Unanimous`** | Independently identified by all active lenses (e.g., `5/5` or `5–6/6`). | **Mandatory blocker.** Must be fixed and re-verified before merge. Zero waivers for security/data-loss defects. |
| **`Majority`** | Independently identified by `> 50%` of active lenses. | **Fix-before-merge by default.** Deferral requires linked tracking issue, written rationale, and maintainer sign-off. |
| **`Unique`** | Identified by a single lens. | **Evaluate objectively.** Fix if reproducible defect, spec breach, or measurable risk; otherwise record rationale or file follow-up. Never ignore silently. |

**Definition of Done:** `0` open `Unanimous` defects; `Majority` resolved or waived; `Unique` triaged; zero `RULE-01..14` violations; checks verified or explicitly `Unverified`; §8 doc-sync complete; `git status` / `git diff` clean.

---

## 10. Verification Workflow & Mandatory `Unverified` Reporting Format

1. Fast static checks: `[FORMAT_CHECK_CMD]` -> `[LINT_CMD]` -> `[TYPECHECK_CMD]`.
2. Targeted unit & integration tests (happy + boundary + failure paths).
3. `[TEST_CMD]` and `[BUILD_CMD]` for shared layers, contracts, or UI bundles.
4. `[SEC_SCAN_CMD]` and `[AUDIT_CMD]` for inputs, parsers, auth, IPC, crypto, CI, or deps.
5. Runtime inspection (startup, degraded mode, CLS, logs) when environment supports it.
6. Record every executed and unexecuted check honestly in this table:

```markdown
### Verification Ledger

| Check | Exact Command / Procedure | Status | Evidence / Reason & Prerequisite |
| :--- | :--- | :--- | :--- |
| Format | `[FORMAT_CHECK_CMD]` | `Verified (Pass)` / `Failed` / `Unverified` | Exit `0`, 0 diffs *(or exact reason not run)* |
| Lint | `[LINT_CMD]` | `Verified (Pass)` / `Failed` / `Unverified` | Exit `0`, 0 warnings *(or exact reason not run)* |
| Typecheck | `[TYPECHECK_CMD]` | `Verified (Pass)` / `Failed` / `Unverified` | Exit `0` *(or exact reason not run)* |
| Unit Tests | `[TEST_UNIT_CMD]` | `Verified (Pass)` / `Failed` / `Unverified` | `X passed, 0 failed` *(or exact reason not run)* |
| Integration Tests | `[TEST_INTEGRATION_CMD]` | `Unverified` | Requires `[ENV_DEP]`; run `[TEST_INTEGRATION_CMD]` locally/CI |
| E2E / Visual / CLS | `[TEST_E2E_CMD]` | `Unverified` | Headless browser unavailable; run in CI job `[E2E_JOB]` |
| Build | `[BUILD_CMD]` | `Verified (Pass)` / `Failed` / `Unverified` | Artifact hash / size *(or exact reason not run)* |
| Security / SCA | `[SEC_SCAN_CMD]` | `Unverified` | Tool not installed in sandbox; run `[SEC_SCAN_CMD]` |
| Dep Audit | `[AUDIT_CMD]` | `Unverified` | Offline environment; run `[AUDIT_CMD]` with registry access |
| Signing / Notarization | `[SIGN_VERIFY_CMD]` | `Unverified` | Release keys unavailable outside protected CI |
| Cross-OS / Runtime | `[MATRIX_CHECK]` | `Unverified` | Tested on `[HOST_OS]` only; remaining `[PLATFORM_LIST]` pending CI |
```

**Forbidden Verification Language:** Never write *"Everything works"*, *"All checks look good"*, *"Should pass CI"*, *"No regressions introduced"*, or *"Verified end-to-end"* without executed command output from the current commit. Never extrapolate unit passes into E2E, security, perf, signing, or cross-OS passes.

---

## 11. Ambiguity & Escalation Protocol

Stop and ask **before** proceeding when: (1) two specs conflict, (2) a task requires destructive migration, breaking public API, license boundary change, or security waiver, (3) critical identifiers/secrets are absent and guessing causes irreversible side effects, or (4) verification uncovers a pre-existing `SEV-0`/`SEV-1` security defect outside task scope. When ambiguity is low-risk and reversible, take the safest fail-closed default, state the assumption explicitly, and keep the diff easy to revert.

---

## Appendix A: Strict Three-Project Firewall *(Optional Multi-Project Note)*

> *(Only apply when operating across these three separate repositories — **NEVER** cross-contaminate brand names, UI chrome, security configs, Firebase IDs, or kiosk policies across them.)*

- **Project A — FileSnacker** (Desktop local-first native-file workbench): Tauri v2 + Windows WebView2 + React 19 + TS + Rust + SQLite. **All rights reserved** (never add an open-source `LICENSE`). Target split `62%` TS/TSX, `24%` Rust, `7%` CSS, `4%` JSON/TOML/YAML, `2%` SQL, `1%` GLSL/Shell. Exact 13-view IA (10 standalone modules: `Docback` (Word), `Pressback` (Acrobat), `Canvas` (Photoshop), `Presenter` (PowerPoint), `Capsules` (VS Code), `Printer` (PrusaSlicer/Bambu — pure-TS `.stl`/`.obj` inspector), `Sheet` (Excel), `Haven` (Obsidian+Notion), `Boarder` (Miro/FigJam), `Plugger` (local-first prompt/tool vault with `{{variable}}` compiler opening external URLs strictly in OS default browser via `tauri-plugin-opener`) + grouped suite `Misses`: `Vault/Patcher`, `DiffDeck`, `Schema/Packet`; show `Misses` sub-switcher ONLY inside `Misses`). Single adapter seam `src/lib/desktopAdapter.ts` (`browserAdapter` vs. `tauriAdapter`); single Rust write path `fs_commit_atomic` (same-dir temp -> `blake3` -> `sync_all()` -> `(mtime_ns, size, hash)` conflict check -> atomic rename -> parent-dir sync); `<25 MB` full buffer / `25–250 MB` `tauri::ipc::Channel` (`64 KiB` chunks) / `>250 MB` read-only paging/mmap; deterministic cleanup in `disposeRegistry.ts`. Focused single-row top bar hides sibling modules while active (`Home` Welcome launcher, active module badge, file/save status, module CTAs, `Ctrl+K`); wrapping sub-ribbons (`flex-wrap: wrap; overflow-x: visible;`, `ResizeObserver` -> `--ribbon-height`, menus in portals); shortcuts `Ctrl+K` everywhere, `Ctrl+P` in `Capsules`, `Ctrl+S` atomic save (`Save changes` -> `Saved`), `Ctrl+F1` ribbon toggle, `Esc` closes overlays. Known UI defects to prevent/fix: zero `&#39;` HTML-entity leaks in syntax highlighters (use typed React spans); zero duplicate `[[wikilink]]` pills below paragraphs in `Haven`; pinned fixed-width `←` merge arrow gutter in `DiffDeck`; `>= 40%` `Layers` height + visible artboard contrast in `Canvas`; thin `4–6px` dark scrollbars in dark editors. Honest baseline: `791/10 = 79.1%` reviewed browser views, `791/13 = 60.8%` across 13 views, `~42.0%` full-app pre-Rust estimate.
- **Project B — Pylorn** (Cross-platform engineering workbench): Desktop shell + Flutter mobile (`apps/mobile/`) + shared typed contracts (`packages/contracts/`) + optional local backbone on port `8787` (`PYLORN_BACKBONE_URL`: desktop `http://127.0.0.1:8787`, Android emulator `http://10.0.2.2:8787`, USB `adb reverse tcp:8787 tcp:8787`). Cold start paints from local cache (`localOnly | pending | synced | conflict`). 9 locked modules (`Calculator`/`cac`, `Graph`, `Electrical`, `Chemistry`, `Physics`, `CAD 3D`, `Coding`, `Research`, secondary `Games` playable on mobile with sandboxed AI Builder Context sheet); cross-lab flows use typed `LabHandoffEvent` messages (never cross-module DOM coupling). Mobile 4 tabs (`Labs`, `Recents`, `Runs`, `Config`) with stage-plus-bottom-sheet layouts; keep `.gitignore` hygiene and exclude unrequested store URLs, release links, signing, and CI files during local scaffolding. `cac` hard invariants: **zero scrolling** inside keypad/LCD (tape/scratchpad in external bottom sheet); unified `.calc-shell` (`26–28px` radius, `overflow: clip`); zero negative `margin-top`, `translateY` row shifts, or `100dvh` row-crushing hacks; single `data-modifier="none|shift|alpha"` glow via `box-shadow` (never `border-width`) ONLY on active modifier key and keys with actual bindings — NEVER ring plain digits `0–9`, operators, `DEL`, `AC`, or `=`. Zero Ironclax or FileSnacker rules.
- **Project C — Ironclax** (Android Enterprise kiosk launcher + web console): Package `com.slopstead.ironclax` (never Web `appId`); Firebase project `ironclaxos` (`948948664666`); Spark-plan named Firestore DB `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` (explicitly initialized in both Web `src/firebase.ts` and Android `cloud_config.xml`; never `(default)`). `KioskOS` SHA-1 `B1:25:3D:B6:65:7E:83:B9:D5:8B:61:BF:8F:37:20:0E:CF:8F:88:49`, SHA-256 `51:08:BB:11:7D:3C:D7:0D:30:93:B5:56:A6:FF:C1:20:72:4D:BA:14:98:7F:8A:91:47:FC:B0:F3:CD:48:58:21`. Purge all references to retired `golden-pottery-vk4jk`. Keep `*.jks`, service-account JSONs, and API keys out of Git and prompts. Inspect v2/v3 APKs via `apksigner` (Android Studio JBR), not `keytool -jarfile`. Mandatory **Credential Manager** (`GoogleSignInClient` removed Aug 26, 2026): register every signing SHA-1 (debug, upload, Play App Signing all 3 hybrid keys, internal sharing), pass Web OAuth Client ID (`client_type: 3`) to `setServerClientId()`, use `.setFilterByAuthorizedAccounts(false)` on initial sign-in, and pass raw `Activity` context on Android 16; always work offline when signed out. Lock Task Mode requires Android Enterprise Device Owner (`isLockTaskPermitted` + `DeviceAdminReceiver` hooks + 7-day pilot soak). `35–75 MB` APK hardening with 100% visual/navigation/kiosk parity (freeze UI; audit via `apkanalyzer` with zero unstripped debug symbols or duplicate bundles; run 25-question pre-code gate first).
