# Security, Vulnerability Disclosure, Privacy & License Compliance — `[PROJECT_NAME]`

| Field | Value |
| :--- | :--- |
| Document Version | `[SEC_DOC_VERSION]` (e.g., `1.0.0`) |
| Security Owner | `[SECURITY_LEAD]` (`[SECURITY_EMAIL]`) |
| Privacy Owner / DPO | `[PRIVACY_OWNER]` (`[PRIVACY_EMAIL]`) |
| Legal Reviewer | `[LEGAL_OWNER]` *(review status: `[Unverified / Approved]`)* |
| Applicable Frameworks | `[APPLICABLE_REGULATION]` (e.g., GDPR, UK GDPR, CCPA/CPRA — confirm with counsel) |
| Last Threat-Model Review | `[YYYY-MM-DD]` (re-review every major release or new trust boundary) |

> **Canonical 5-File Suite:** Operating rules → `AGENTS.md` · Setup, scripts, support, notices & changelog → `README.md` · Product, architecture, UI, API, DB, Firestore & AI spec → `docs/SPEC.md` · Security disclosure, threat model, privacy & license intake → `docs/SECURITY_AND_COMPLIANCE.md` *(this file)* · Contributing, templates, CoC, testing, deployment, handoff, glossary, ADR & prompt playbook → `docs/WORKFLOW_AND_TESTING.md`.
>
> **Contents:** §A Public Vulnerability Disclosure Policy (External) · §B Internal Engineering Security Specification & Threat Model (incl. Verified Dec 2026 Security Floors) · §C Privacy, Data Governance & Compliance (incl. Runtime Permissions Appendix) · §D Third-Party License Compliance & Intake Policy.

---

# §A Public Vulnerability Disclosure Policy *(External Audience)*

> **Audience:** External security researchers, users, enterprise security teams, and operators reporting suspected vulnerabilities.
> **Internal Engineering Threat Model & Controls:** See **§B** of this document.
> **Privacy / Data-Subject Inquiries:** See **§C** of this document (`[PRIVACY_EMAIL]`).

## A.1 Supported Versions

Security patches are delivered **exclusively** for actively supported release lines. Verify artifact signatures and SHA-256 checksums before deploying (`[SIGN_VERIFY_CMD]`).

| Version Line | Support Status | Security Fixes? | End of Support (EOS) | Upgrade Guidance |
| :--- | :---: | :---: | :--- | :--- |
| `[CURRENT_MAJOR.CURRENT_MINOR].x` | Active (Latest) | Yes (`SEV-0`–`SEV-3`) | Until superseded | Recommended target |
| `[PREV_LTS_LINE].x` *(if applicable)* | Maintenance / LTS | Yes (`SEV-0`–`SEV-2`) | `[LTS_EOS_DATE]` | Plan upgrade to latest minor |
| `[OLD_LINE].x` | End of Life | **No** | `[OLD_EOS_DATE]` | Upgrade immediately; unpatched risk |
| Pre-releases (`alpha` / `beta` / `rc`) | Experimental | Best effort | N/A | Do not run with production/Tier-1 data |

*Honesty Note:* If a fix cannot be verified on a given OS/architecture in our CI matrix, the advisory will explicitly list that target as `Unverified` with manual verification steps.

## A.2 How to Report a Vulnerability (Private Channels Only)

**Please do NOT report security vulnerabilities through public GitHub issues, public pull requests, forums, chat rooms, or social media.**

Use one of these private channels:

1. **GitHub Private Vulnerability Reporting *(Preferred)*:** Navigate to `[REPO_URL]/security/advisories/new` and submit your report privately.
2. **Direct Security Email:** Send details to **`[SECURITY_EMAIL]`**.
3. **Encrypted Email (PGP — optional for sensitive payloads):**
   - Key ID: `[PGP_KEY_ID]`
   - Full Fingerprint: `[PGP_FINGERPRINT]`
   - Public Key URL / File: `[PGP_KEY_URL]` (verify fingerprint out-of-band before trusting)
   - Example:
     ```sh
     gpg --import [PGP_KEY_FILE]
     gpg --fingerprint [SECURITY_EMAIL]
     gpg --armor --encrypt --recipient [PGP_KEY_ID] report.txt
     ```

### Helpful Report Contents
To speed triage and accurate severity scoring, include:
- **Affected component & version(s)** (commit SHA, tag, OS/platform, config mode).
- **Vulnerability class** (e.g., authZ bypass, zip-slip, XSS, SSRF, crypto misuse, sandbox escape).
- **Step-by-step reproduction** or minimal proof-of-concept (non-destructive; synthetic data only).
- **Expected vs. actual behavior** and concrete security impact (what trust boundary or data is compromised).
- **Suggested mitigation** (optional) and preferred public credit name/handle (or *anonymous*).

## A.3 Response & Coordinated Disclosure SLAs

| Milestone | Target SLA | Commitment |
| :--- | :--- | :--- |
| **Initial Acknowledgment** | `<= [SEC_ACK_SLA]` (default `2` business days; `<= 24h` for `SEV-0`/`SEV-1`) | Confirm receipt, tracking ID, and assigned responder |
| **Initial Triage & Severity Assessment** | `<= [SEC_TRIAGE_SLA]` (default `5` business days) | Confirm reproducibility, `CVSS` / `SEV` tier, or explain out-of-scope rationale |
| **Status Updates** | Every `<= [SEC_UPDATE_CADENCE]` (default `7` days; daily for active `SEV-0`) | Transparent remediation progress & target patch window |
| **Target Patch Window** | `SEV-0`: `[SEV0_PATCH_SLA]` (e.g., `24–72h`) · `SEV-1`: `[SEV1_PATCH_SLA]` (e.g., `7–14d`) · `SEV-2`: `[SEV2_PATCH_SLA]` (e.g., `30–60d`) · `SEV-3`: `90d` / next minor | Fix built, verified, and signed for supported lines |
| **Coordinated Public Disclosure** | Up to **`[DISCLOSURE_WINDOW_DAYS]` days** (default `90`) post-report, or mutually agreed earlier date once patch + user upgrade window exist | Credit researcher (unless opting anonymous); never disclose before fix unless actively exploited |

*Note:* If active exploitation is observed in the wild, we may accelerate mitigation guidance and partial advisory publication to protect users.

## A.4 Safe Harbor (Authorized Good-Faith Research)

If you conduct security research in good faith in full compliance with this policy, we:
- Consider your authorized testing to be **permitted**, and will **not** initiate legal action (including CFAA/anti-circumvention claims) against you solely for good-faith testing within scope.
- Will work with you to understand, validate, and remediate the issue transparently.
- Will advocate on your behalf if a third party initiates action related to authorized good-faith research conducted under this policy.

To qualify for safe harbor, you **must**:
- Test **only** systems/accounts you own or have explicit written authorization to test (never touch other users' workspaces or data).
- Stop immediately and report if you accidentally encounter real PII, credentials, or production secrets; **never** exfiltrate, modify, store, or share them — delete local copies after confirming minimal evidence.
- Avoid destructive actions, denial-of-service (DoS/DDoS), phishing/social engineering of staff/users, physical attacks, or degrading availability.
- Keep details confidential until coordinated disclosure date.

## A.5 Scope & Out-of-Scope Rules

### In Scope
- Core `[PROJECT_NAME]` source code, official binaries/installers, and signed release artifacts listed under §A.1 Supported Versions.
- Authentication, authorization, tenant/workspace isolation, session lifecycle, cryptography, licensing verification, and plugin/sandbox boundaries.
- Archive/file/XML/HTML/SVG parsers, IPC/RPC handlers, and official API endpoints (`[IN_SCOPE_DOMAINS]`).
- Supply-chain, CI/CD release pipeline, and build-integrity flaws affecting shipped artifacts.

### Out of Scope
- Denial-of-service / volumetric load attacks (`DoS`/`DDoS`) against hosted services.
- Automated scanner output pasted verbatim without a verified, exploitable impact path.
- Social engineering, phishing, spam, or physical security attacks against maintainers/contributors/users.
- Vulnerabilities exclusively inside unsupported/EOL versions (§A.1), EOL browsers/OSes, or unpatched third-party services outside `[PROJECT_NAME]` control (unless we ship a vulnerable dependency floor).
- Theoretical best-practice notes lacking demonstrable security impact (e.g., missing banner hiding, non-exploitable clickjacking on static marketing pages, self-XSS requiring user to paste code into DevTools).
- Issues already publicly known, previously reported, or documented as accepted risk in **§B** of this document.

### Bounty Program Status
`[BOUNTY_STATUS]` *(e.g., "This project does not currently offer a paid bug bounty program; verified valid reports receive public acknowledgment in our advisory and Hall of Fame upon request" — or link to `[BOUNTY_PROGRAM_URL]`.)*

## A.6 Advisory Publication Format

Once patched, advisories are published via GitHub Security Advisories (`[REPO_URL]/security/advisories`), summarized in `README.md` §11 (Changelog), and assigned a `CVE` when eligible. Each advisory follows this structure:

```markdown
## [GHSA-xxxx-xxxx-xxxx] — [Concise Vulnerability Title]

- **CVE:** [CVE-YYYY-NNNNN | Pending]
- **Severity:** [Critical | High | Medium | Low] (CVSS v3.1/v4.0: `[SCORE]`, Vector: `[VECTOR]`)
- **Affected Product / Component:** `[PROJECT_NAME]` — `[COMPONENT]`
- **Affected Versions:** `[>= X.Y.Z, < A.B.C]`
- **Patched Versions:** `[A.B.C]` (backports: `[...]`)
- **Published:** `[YYYY-MM-DD]`

### Summary
[Plain-language description of root cause and trust boundary crossed.]

### Impact
[What an attacker could achieve and under what realistic preconditions/auth level.]

### Remediation
[Upgrade command, version floor, and post-upgrade actions such as session/key rotation.]

### Workarounds (If Upgrade Delayed)
[Concrete temporary mitigation, or explicitly state "None known; upgrade required."]

### Verification
- Checksum/signature verify: `[SIGN_VERIFY_CMD]`
- Regression test ref: `[TEST_ID]`
- Unverified targets (if any): `[TARGET — exact reason & command]`

### Credits & References
- Reported by: `[NAME_OR_HANDLE | Anonymous]`
- Fix commit / PR: `[LINK]`
```

## A.7 Security Notifications & Key Rotation

- Subscribe to release security advisories via GitHub Watch (`Custom -> Security alerts`) or `[SECURITY_ANNOUNCE_CHANNEL]`.
- Signing/PGP key rotations are signed by both the outgoing and incoming keys (when possible) and announced via `[REPO_URL]` and `[SECURITY_ANNOUNCE_CHANNEL]`.

---

# §B Internal Engineering Security Specification & Threat Model

> **Notice:** This section is the **internal engineering security specification, threat model, and control baseline** for developers and AI agents.
> **Public vulnerability disclosure, safe harbor, PGP instructions, and external SLAs live in §A.**
> **Data-inventory, consent, retention, and regulatory privacy rules live in §C.**

| Field | Value |
| :--- | :--- |
| Document Version | `[SEC_DOC_VERSION]` (e.g., `1.0.0`) |
| Security Owner | `[SECURITY_LEAD]` |
| Last Threat-Model Review | `[YYYY-MM-DD]` (re-review every major release or new trust boundary) |
| Companion Docs | `AGENTS.md` · `docs/SPEC.md` · `docs/WORKFLOW_AND_TESTING.md` · §A / §C / §D (this file) |

## B.1 Security Design Principles

1. **Fail Closed by Default:** Ambiguous authZ, corrupted signature, invalid schema, expired license, or parser uncertainty always denies/aborts safely.
2. **Least Privilege:** Every process, plugin, CI job, DB role, API token, and filesystem handle receives the minimum permissions required for its scoped operation.
3. **Defense in Depth:** UI hiding is never authorization; perimeter filtering never replaces parameterized queries; CSP complements (never replaces) output escaping and sanitization.
4. **Zero Implicit Trust:** Treat local files, user archives, query strings, IPC frames, webhooks, environment values, and third-party API responses as hostile until validated.
5. **Explicit Bounds Everywhere:** Bound byte sizes, nesting depth, compression ratios, entry counts, loop iterations, timeouts, rate limits, and cache capacity.
6. **Standard Cryptography Only:** Use vetted modern primitives and platform CSPRNGs; never write custom ciphers, hashes, or token schemes.
7. **Honest Security Posture:** Never mark a scan, pen-test, signature, or control verified without current-revision execution output (`Unverified` ledger).

## B.2 Asset Classification & Trust Boundaries

### B.2.1 Asset Tiers

| Tier | Classification | Examples | Protection Requirement |
| :---: | :--- | :--- | :--- |
| **Tier 0** | Crown Jewels | Signing keys, root KMS keys, auth secrets, DB superuser creds, encryption master keys | Hardware/KMS/OS keychain only; rotation + dual control; zero client exposure |
| **Tier 1** | Confidential / PII | Session tokens, refresh tokens, user credentials, workspace content, personal data | Encrypted in transit (TLS 1.2+/1.3) & at rest; strict tenant scoping; redacted from logs |
| **Tier 2** | Internal Operational | Audit events, aggregate metrics, config metadata, internal topology | Access-controlled; retention-bounded; stripped of raw PII |
| **Tier 3** | Public | Marketing assets, public docs, signed public checksums, open-source releases | Integrity verified (signing/checksums) |

### B.2.2 Trust Boundary Inventory

| Boundary ID | Crossing | Untrusted Side | Mandatory Gate Controls |
| :--- | :--- | :--- | :--- |
| `TB-01` | External Ingress (HTTP / CLI / Files / Imports) | End users, networks, external files | Size cap, MIME/magic check, schema allowlist, archive guard, rate limit |
| `TB-02` | UI / Webview ↔ Host Process (IPC/RPC) | Renderer DOM, untrusted content | Origin check, typed allowlist dispatch, schema validation, opaque file handles |
| `TB-03` | App ↔ Local Filesystem / OS | Other local processes, symlinks, disk state | Canonical path containment, `0o600` perms, atomic write, symlink refusal |
| `TB-04` | App ↔ External APIs / Webhooks | Remote servers, DNS, MITM, malformed JSON | TLS cert verify, webhook HMAC verify, timeouts, response schema validation |
| `TB-05` | Host ↔ Plugin / Native / DLC Runtime | 3rd-party or optional modules | Out-of-process/WASM sandbox, Ed25519 signature, capability allowlist, quotas |
| `TB-06` | App ↔ Logging / Telemetry / Support Export | Unintended PII/secret leakage | Allowlist fields, automated regex/key redactor, user consent on export |
| `TB-07` | CI/CD ↔ Source / Dependencies / Artifacts | Compromised deps, PR forks, build actions | Pinned SHAs, lockfile integrity, `read-all` tokens, SBOM, artifact signing |
| `TB-08` | Service ↔ Multi-Tenant Data Store | Cross-tenant/IDOR query bugs | Mandatory `tenantId`/`workspaceId` binding, parameterized SQL, row-level policies |

## B.3 STRIDE Threat Model Matrix

| Threat ID | STRIDE | Threat Scenario | Boundary | L | I | Primary Control | Detection / Alert | Test Ref (`docs/WORKFLOW_AND_TESTING.md` §4) |
| :--- | :---: | :--- | :---: | :---: | :---: | :--- | :--- | :--- |
| `TH-001` | **S** | Session hijack, token replay, or OAuth CSRF | `TB-01` | M | C | PKCE + state nonce, `HttpOnly`/`Secure`/`SameSite`, refresh rotation & reuse detection | Audit event on token reuse | `TEST-SEC-01` |
| `TH-002` | **S** | Brute-force or credential-stuffing login | `TB-01` | H | H | Per-IP/account rate limit, MFA/passkey, Argon2id hash, progressive backoff | Spike in `AUTH_FAILED` | `TEST-SEC-02` |
| `TH-003` | **T** | Zip-slip path traversal writes outside extract dir | `TB-01`/`TB-03` | M | C | Canonical containment check, reject `..`/abs/symlinks, staging dir | `ARCHIVE_ZIP_SLIP` audit log | `TEST-SEC-03` |
| `TH-004` | **T** | Tampered plugin/DLC/update binary executed | `TB-05`/`TB-07` | L | C | Ed25519 detached signature verification + pinned public keys; fail closed | `SIGNATURE_INVALID` event | `TEST-SEC-04` |
| `TH-005` | **T** | SQL, command, or prototype-pollution injection | `TB-01`/`TB-08` | M | C | Parameterized queries, `shell:false` arg arrays, strip `__proto__`/`constructor` | SAST + WAF/validation reject | `TEST-SEC-05` |
| `TH-006` | **T** | Unsigned/forged webhook triggers privileged action | `TB-04` | M | H | Constant-time HMAC-SHA256 + timestamp replay window (`<= 5 min`) | `WEBHOOK_SIG_FAIL` metric | `TEST-SEC-06` |
| `TH-007` | **R** | Admin or user denies performing destructive/export action | `TB-08` | M | M | Append-only structured audit log with `actorId`, `traceId`, `action`, `targetId`, `ts` | Audit integrity check | `TEST-SEC-07` |
| `TH-008` | **I** | Horizontal/vertical IDOR leaks another workspace's data | `TB-08` | M | C | Deny-by-default server authZ + mandatory `workspaceId` scope + non-enumerable IDs | `AUTHZ_DENIED` spike alert | `TEST-SEC-08` |
| `TH-009` | **I** | Secrets, tokens, or PII leaked in logs, errors, or bundles | `TB-06` | H | H | Centralized redaction middleware, sanitized client error DTOs, secret scanning CI | Secret scanner + log audit | `TEST-SEC-09` |
| `TH-010` | **I** | XXE reads local files or SSRF hits cloud metadata (`169.254.169.254`) | `TB-01`/`TB-04` | M | C | Disable XML DTD/entities; egress URL allowlist + block RFC1918/link-local IPs post-DNS | Blocked egress metric | `TEST-SEC-10` |
| `TH-011` | **D** | Zip-bomb, billion-laughs XML, or deep JSON exhausts RAM/CPU | `TB-01` | H | H | Stream byte caps, compression ratio cap, entry/depth limits, worker timeout | `RESOURCE_CAP_HIT` metric | `TEST-SEC-11` |
| `TH-012` | **D** | Slowloris / unbounded retry storm causes cascading outage | `TB-01`/`TB-04` | M | H | Explicit connect/read timeouts, bounded jittered retry, circuit breaker, queue cap | p99 / `QUEUE_FULL` alert | `TEST-SEC-12` |
| `TH-013` | **E** | XSS via unsanitized HTML/SVG escalates to IPC/RCE | `TB-02` | M | C | Strict CSP (no `unsafe-eval`), allowlist sanitizer, context isolation, typed IPC | CSP violation report | `TEST-SEC-13` |
| `TH-014` | **E** | Compromised npm/PyPI/crate dep runs malicious install script | `TB-07` | M | C | Lockfile pinning, disabled install scripts where feasible, floor audit, SBOM | CI SCA + diff alert | `TEST-SEC-14` |
| `TH-015` | **E** | Plugin escapes sandbox via unrestricted file/net/env access | `TB-05` | L | C | Out-of-process/WASM sandbox, minimal env, capability manifest, resource caps | Sandbox violation kill event | `TEST-SEC-15` |

## B.4 Authentication, Authorization & Session Lifecycle

### B.4.1 Authentication Standards
- **Preferred Methods:** OAuth2/OIDC with Authorization Code + PKCE (`S256`), WebAuthn/Passkeys, or email + strong password + phishing-resistant MFA.
- **Password Storage (when password auth exists):** Argon2id (baseline: `m=65536 KiB`, `t=3`, `p=1`, random 16-byte salt; tune upward per hardware) — never plaintext, MD5, SHA-1, or fast SHA-256.
- **Constant-Time Verification:** Compare HMACs, API tokens, reset nonces, and password digests with constant-time primitives (`timingSafeEqual` / `subtle::ConstantTimeEq`).
- **Anti-Enumeration:** Login, reset, and registration responses keep timing and wording uniform when an identifier does not exist.

### B.4.2 Authorization Rules
- **Deny by Default:** Every handler begins unauthorized; explicit policy grant required.
- **Boundary Enforcement:** Always authorize inside `L2`/server handlers — never rely on disabled UI buttons or hidden routes.
- **Scope Every Query:** Data-access methods require verified `tenantId`/`workspaceId` context derived from the authenticated session, **never** solely from an untrusted request body field.
- **Step-Up Authentication:** Require fresh MFA/re-auth for destructive/high-impact ops (account deletion, key creation, role escalation, org export, email change).

### B.4.3 Session Lifecycle Policy

| Stage | Control Requirement | Default Parameter Placeholder |
| :--- | :--- | :--- |
| Creation | Cryptographically random `>= 256-bit` opaque token (or short-lived signed JWT + server revocation list); rotate session ID on login and privilege change. | `[ACCESS_TTL_MIN]` (e.g., `15m`) |
| Transport / Storage | Web cookies: `HttpOnly; Secure; SameSite=Lax` (or `Strict`), `__Host-` prefix when applicable. Desktop/CLI: OS keychain (`TB-03`). Never store tokens in `localStorage` or URL query strings. | TLS 1.2+ mandatory |
| Refresh | Single-use rotating refresh tokens with reuse detection (reuse revokes entire token family + alerts user). | `[REFRESH_TTL_DAYS]` (e.g., `7–30d`) |
| Expiry | Both idle timeout and absolute max lifetime enforced server-side. | `[IDLE_TTL_MIN]` / `[ABS_TTL_DAYS]` |
| Revocation | Immediate server-side revocation on logout, password reset, MFA disable, role downgrade, or compromise; purge local keychain/caches. | SLA: immediate (`< 1 min` cache propagation) |

## B.5 Secret & Credential Management

- **Zero Hardcoded Secrets:** No API keys, private keys, DB URLs, webhook secrets, or signing certs in source, tests, Dockerfiles, client bundles, or git history.
- **Injection:** Load secrets at runtime from `[SECRET_MANAGER]` (CI/server) or OS keychain (desktop/CLI). Pass via memory/env-allowlist; never echo in shell trace (`set +x`).
- **Pre-Commit & CI Scanning:** Automated secret scanner blocks commits and PRs (`[SECRET_SCAN_CMD]`).
- **Rotation Schedule:**

| Secret Class | Normal Rotation | Emergency Rotation Trigger |
| :--- | :--- | :--- |
| Signing / KMS keys | `[KEY_ROTATE_DAYS]` (e.g., `365d` or HSM schedule) | Suspected exposure, departing key custodian |
| Service API / DB credentials | `[CRED_ROTATE_DAYS]` (e.g., `90d`) | Leak, dep compromise, unauthorized access |
| Webhook HMAC secrets | `[WEBHOOK_ROTATE_DAYS]` (dual-secret overlap window) | Replay anomaly or partner incident |
| Dev/CI deploy tokens | Short-lived OIDC preferred (zero static token) | Any workflow leak / fork exposure |

- **Compromised Secret Procedure:** Revoke/rotate **first** → invalidate active sessions derived from it → scrub git history only *after* rotation (treat committed secrets as permanently compromised even if deleted in a follow-up commit) → audit access logs → file incident report (§B.12).

## B.6 Input Validation, Deserialization & Archive Safety

### B.6.1 Canonical Validation Order
1. Enforce transport byte limit **before** buffering/parsing.
2. Decode exactly once (reject double-encoded `%252e%252e` tricks and invalid UTF-8).
3. Normalize Unicode (`NFC` for identifiers/names; check confusables where security-relevant).
4. Validate against strict **allowlist** schema (types, min/max length, numeric finiteness `isFinite`, enum membership, regex anchored with `\A...\z` and linear-time safe against ReDoS).
5. Reject unknown object properties (`additionalProperties: false`) and dangerous keys (`__proto__`, `constructor`, `prototype`).
6. Use the validated typed object — never re-read raw input.

### B.6.2 Deserialization Safety
- **Banned:** `eval()`, `new Function()`, Python `pickle`/`marshal`/`yaml.load` (use `yaml.safe_load`), Java `ObjectInputStream`, PHP `unserialize()`, unvalidated dynamic class instantiation.
- **JSON Safety:** Enforce max nesting depth (`[MAX_JSON_DEPTH]`, e.g., `32`), max string length, max array length, and duplicate-key rejection for security-critical envelopes (signatures, manifests, configs).

### B.6.3 Archive Safety Specification (Zip-Slip, Zip-Bomb, Header Consistency)

Every archive parser (`zip`, `tar`, `tar.gz`, custom bundles) **must** pass every check below inside an isolated staging directory before exposing any extracted file:

| Threat / Check | Mandatory Enforcement Rule | Recommended Baseline Cap (`[PLACEHOLDER]`) |
| :--- | :--- | :--- |
| **Zip-Slip / Path Traversal** | Canonicalize root (`realpath(stageDir)`) and each resolved path; reject `..`, leading `/`/`\`, drive prefixes (`C:`), NUL bytes, trailing dots/spaces (Windows), NTFS ADS (`:`), and reserved device names (`CON`, `PRN`, `AUX`, `NUL`, `COM1–9`, `LPT1–9`). | Zero escapes tolerated |
| **Symlinks & Special Files** | Reject symlinks, hardlinks, FIFOs, sockets, char/block devices, and setuid/setgid bits. Extract regular files + plain directories only. | `0` non-regular entries |
| **Duplicate / Case-Collision Entries** | Reject duplicate entry names after case-folding + Unicode normalization (prevents shadowing verification on case-insensitive macOS/Windows). | `0` collisions |
| **Zip-Bomb — File & Total Size** | Count **actual streamed bytes written** (never trust header `uncompressedSize` alone). Abort immediately if exceeded. | `[MAX_ENTRY_BYTES]` (e.g., `50 MB`), `[MAX_UNCOMPRESSED_BYTES]` (e.g., `250 MB`) |
| **Zip-Bomb — Compression Ratio** | Abort if `actualUncompressed / compressed` exceeds cap (exempt tiny metadata `< 10 KB` only if total stays capped). | `[MAX_COMPRESSION_RATIO]` (e.g., `100:1`) |
| **Entry Count & Nesting Depth** | Cap total files/dirs and directory depth; refuse nested archives (`.zip` inside `.zip`) unless explicitly required with recursive budget tracking. | `[MAX_ARCHIVE_ENTRIES]` (e.g., `5000`), depth `<= 16`, nesting `0` |
| **Header Consistency** | Compare central directory metadata vs. local file header metadata vs. actual streamed CRC32 & byte count; reject mismatches, encrypted entries (unless explicitly supported), overlapping offsets, or junk trailing bytes inside signed bundles. | Exact match required |
| **Magic Bytes & Allowlist** | Sniff file signature (magic bytes) against extension/MIME allowlist; never trust filename extension alone. | Allowlisted formats only |
| **Atomic Swap & Cleanup** | Extract → validate full manifest/integrity → atomically move into target workspace. Delete staging dir on any failure or abort. | Zero partial commits |

### B.6.4 XML, SVG & HTML Sanitization Rules
- **XML:** Disable DTD processing (`disallow-doctype-decl`), external general/parameter entities (XXE), XInclude, schema/network resolvers, and entity expansion (billion-laughs). Enforce byte and node-count caps.
- **HTML:** Never inject untrusted strings via `innerHTML`, `outerHTML`, `document.write`, or `dangerouslySetInnerHTML`. Run vetted allowlist sanitizer (`[HTML_SANITIZER]`) permitting safe formatting only; strip `<script>`, `<iframe>`, `<object>`, `<embed>`, `<form>`, `<style>` expressions, `on*` event handlers, and non-allowlisted URI schemes (block `javascript:`, `vbscript:`, `data:text/html`). Add `rel="noopener noreferrer"` on external `target="_blank"` links.
- **SVG:** Treat SVG as active executable content. For user-uploaded SVGs, either rasterize server/worker-side to PNG/WebP or serve from a sandboxed cookieless origin with `Content-Disposition: attachment` / strict CSP; if inline allowed, strip `<script>`, `on*`, `<foreignObject>`, `<animate>`, `<set>`, and external `href`/`xlink:href` references.

### B.6.5 SSRF, SQL & Shell Safety
- **SSRF:** Allowlist schemes (`https:`) and hosts where feasible. If fetching user-supplied URLs is required, resolve DNS **once**, verify IP is not loopback/RFC1918/link-local/multicast/IPv6-ULA/metadata (`169.254.169.254`, `fd00::/8`), connect to the validated IP with SNI/Host preserved, and re-validate every redirect hop (cap redirects `<= 3`).
- **SQL:** Parameterized queries / bound placeholders exclusively. Allowlist column/sort identifiers; never interpolate user text into identifiers.
- **Shell/Subprocess:** Pass argument arrays with `shell: false`; separate options from positional filenames with `--` when tools accept flags (prevents `-exec` arg injection).

## B.7 CSP, IPC, Webview & Sandboxing Hardening

### B.7.1 Web Security Headers & Baseline CSP

```text
Content-Security-Policy:
  default-src 'none';
  script-src 'self' 'nonce-[PER_REQ_NONCE]';
  style-src 'self' 'nonce-[PER_REQ_NONCE]';
  img-src 'self' data: blob:;
  font-src 'self';
  connect-src 'self' [ALLOWLISTED_API_ORIGINS];
  media-src 'self' blob:;
  object-src 'none';
  base-uri 'none';
  form-action 'self';
  frame-ancestors 'none';
  upgrade-insecure-requests;
  report-uri [CSP_REPORT_ENDPOINT];
```

| Header | Mandatory Value |
| :--- | :--- |
| `Strict-Transport-Security` | `max-age=63072000; includeSubDomains; preload` (after HTTPS confirmed) |
| `X-Content-Type-Options` | `nosniff` |
| `Referrer-Policy` | `strict-origin-when-cross-origin` |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=(), payment=(), usb=()` (enable only required features) |
| `Cross-Origin-Opener-Policy` | `same-origin` |
| `Cross-Origin-Resource-Policy` | `same-origin` (or `cross-origin` only on public CDN assets) |

*Note:* Forbidden CSP tokens in production: `'unsafe-eval'`, wildcard `*` in `script-src`/`connect-src`, and un-nonced `'unsafe-inline'` in `script-src`.

### B.7.2 Desktop / Webview / IPC Hardening
- Enable strict context isolation and OS sandboxing; disable Node/host runtime access inside renderers/webviews.
- Disable insecure navigation and popups (`window.open` routed through URL scheme allowlist `https:` + optional user confirmation).
- Validate IPC sender origin/frame ID on every handler; expose narrow typed commands instead of generic `fs.read(path)` or `shell.exec(cmd)` bridges.

### B.7.3 Subprocess & Plugin Sandboxing
- Pass minimal environment allowlist (strip `AWS_*`, `GITHUB_TOKEN`, API keys, `SSH_AUTH_SOCK`).
- Drop privileges where OS supports it; restrict filesystem views to explicit temp/workspace dirs.
- Apply OS resource limits (`RLIMIT_AS` / cgroups / Windows Job Objects) + wall-clock watchdog kill.

## B.8 Cryptography Standards & Key Management

| Purpose | Approved Standard | Explicitly Banned |
| :--- | :--- | :--- |
| Authenticated Symmetric Encryption | `AES-256-GCM` or `XChaCha20-Poly1305` (unique CSPRNG/counter nonce per key) | AES-ECB, CBC without HMAC, DES, 3DES, RC4, static IV/nonce |
| Digital Signatures | `Ed25519` or `ECDSA P-256` (SHA-256) | RSA `< 2048-bit`, PKCS#1 v1.5 signing for new designs, MD5/SHA-1 sigs |
| Hashing / Integrity | `SHA-256`, `SHA-384`, `SHA-512`, `BLAKE3` | `MD5`, `SHA-1` |
| Password Hashing | `Argon2id` (preferred), `scrypt` | Plaintext, unsalted hash, raw SHA-256/bcrypt misconfig (`< 10` cost) |
| Key Derivation | `HKDF-SHA256` | Hand-rolled concatenation / XOR KDF |
| CSPRNG | OS CSPRNG (`crypto.randomBytes`, `getrandom`, `secrets`) | `Math.random()`, `rand()`, predictable timestamps/PIDs |
| Transport | `TLS 1.3` (fallback `TLS 1.2` AEAD-only) | SSLv3, TLS 1.0/1.1, disabled cert verification (`rejectUnauthorized: false`) |

- **Envelope Encryption:** Encrypt large local/cloud artifacts with per-artifact random Data Encryption Keys (DEKs), wrapped by a rotatable Key Encryption Key (KEK) in KMS/keychain.
- **Crypto Agility:** Prefix stored ciphertexts/signatures with algorithm/key version identifier (`v1:aes256gcm:<keyId>:...`) so upgrades never require blind guessing.

## B.9 Supply-Chain Security & Dependency Floor Auditing

1. **Lockfile & Integrity Pinning:** Commit lockfiles with cryptographic hashes (`package-lock.json`, `Cargo.lock`, `uv.lock`/`poetry.lock`, `go.sum`). Install in CI with immutable flags (`[CI_FROZEN_INSTALL_CMD]`).
2. **Dependency Floor Policy:** Reject dependencies below patched minimum versions for known CVEs (`CVSS >= 7.0` blocks merge; `4.0–6.9` requires fix or time-bounded waiver `<= [MED_WAIVER_DAYS]` days).
3. **New Dependency Intake Checklist:** Verify (a) necessity vs. stdlib/existing dep, (b) active maintenance & commit history, (c) known publisher/provenance, (d) license compatibility (§D), (e) install-script risk (`postinstall`, `build.rs`), and (f) transitive tree size.
4. **Build & CI Hardening:**
   - Default workflow permissions: `permissions: read-all`; grant write scopes strictly per job.
   - Pin third-party CI actions to full 40-char commit SHAs (never mutable `@v3` tags).
   - Untrusted PRs from forks never receive write tokens or secrets.
   - Generate SBOM (`CycloneDX` or `SPDX`) on every release build (`[SBOM_CMD]`).
   - Sign and emit provenance attestation for release artifacts (`[SIGN_CMD]`; target `[SLSA_LEVEL]` — see `docs/WORKFLOW_AND_TESTING.md` §5).
   - Prefer reproducible builds so external auditors can match checksums.

### B.9.1 Verified December 2026 Security Floors *(Baseline for Applicable Stacks)*

> Enforce these concrete patched floors whenever the corresponding package or runtime is used (recorded in project transfer doctrine; re-verify against resolved lockfiles with `[AUDIT_CMD]` before release — status `Unverified` until run against the target repository's lockfile):

| Package / Runtime | Required Floor | Mandatory Configuration / Guard |
| :--- | :--- | :--- |
| `DOMPurify` | `>= 3.5.2` | Never use `IN_PLACE` on templates |
| `zip` *(Rust)* | `>= 9.0.5` | Explicitly enable **`enforce_header_consistency(true)`** (off by default!) + bomb/ratio/symlink/ADS guards (§B.6.3) |
| `quick-xml` *(Rust)* | `>= 0.41.0` | Reject DTD/XXE; cap `NamespaceResolver` declarations |
| `rusqlite` / `libsqlite3-sys` *(Rust)* | `rusqlite >= 0.41` / `libsqlite3-sys >= 0.39.0` (SQLite `>= 3.54.0`) | Avoid vulnerable `bundled-sqlcipher` in `0.39.0–0.39.1` |
| `blake3` *(Rust)* | `>= 1.8.9` | Use for atomic commit verification and content integrity digests |
| Tauri v2 Desktop Shell | Strict CSP | Never `"csp": null`; least-privilege per-window capabilities; deny `$APPLOCALDATA/EBWebView/**` |

### B.9.2 Third-Party Component Registry Hardening (`shadcn` / `jsrepo` / `@aceternity` / `@react-bits`)
When copying UI source code from remote registries such as `"@aceternity": "https://ui.aceternity.com/registry/{name}.json"` or `"@react-bits": "https://reactbits.dev/r/{name}.json"` (via `shadcn` CLI, `jsrepo` CLI, or manual Code-tab copy):
- **Treat Fetched JSON / JS / TS / CSS as Untrusted External Code:** Inspect the full registry payload, shader source, and `git diff` **before** committing or running builds. Never blindly overwrite existing files or run unreviewed `postinstall` scripts triggered by registry dependencies.
- **Origin & Integrity Check:** Pin registries to explicit `https://` official origins inside `components.json` (`https://ui.aceternity.com/registry/{name}.json`, `https://reactbits.dev/r/{name}.json`); reject HTTP URLs, unpinned redirects, or unknown lookalike domains (anti-slopsquatting, `AGENTS.md` §6.2).
- **Code, DOM & Shader Safety Audit:** Verify copied `.jsx`/`.tsx`/`.css` and GLSL shader strings contain zero `eval()`, `new Function()`, `dangerouslySetInnerHTML`, unsanitized `<svg>` injection, raw `innerHTML`, hardcoded API tokens, unbounded GPU loops, or unexpected external `fetch()`/`<img>` beacons (`TB-01`, `TH-013`).
- **CSP & Inline-Style Alignment:** Confirm animation engines (`motion`/`framer-motion`, `gsap`) and WebGL/visual effects (`aurora-background`, `sparkles`, `background-beams`, `globe`, React Bits `ogl`/`three` backgrounds) do not require `'unsafe-eval'` or overly broad `img-src`/`connect-src` wildcards (§B.7.1).
- **Transitive Dependency & License Audit:** Run `[AUDIT_CMD]` and `[LICENSE_AUDIT_CMD]` after installing registry-requested packages (especially `gsap`, `ogl`, `three`, `d3`, or icon packs). Verify `gsap` commercial/redistribution license terms explicitly before shipping (§D.4).

## B.10 Logging Redaction & Safe Error Output

| Category | Log Policy | Examples |
| :--- | :---: | :--- |
| Secrets & Credentials | **NEVER log** (strip/drop before emit) | `password`, `apiKey`, `authorization`, `cookie`, `set-cookie`, `token`, `privateKey`, `clientSecret`, `signature` |
| Direct PII | **Redact / Hash** (per §C) | Email, phone, full name, IP (truncate/hash unless security audit required), payment fields |
| Local User Paths | **Sanitize** in exported bundles | Replace `/Users/<name>/...` or `C:\Users\<name>\...` with `<HOME>/...` |
| Raw Payloads / Prompts | **Exclude** by default | Full HTTP bodies, archive contents, raw LLM prompts/responses |
| Safe Telemetry | **Allowlist** | `traceId`, `requestId`, `errorCode`, `category`, `durationMs`, `status`, `schemaVersion`, `attempt` |

- Client/API error responses **never** expose stack traces, SQL snippets, internal hostnames, dependency versions, or raw filesystem paths.

## B.11 Security CI Gates & Mandatory Verification

| Gate | Tool / Scope | Command Token | Fail Threshold | Waiver Allowed? |
| :--- | :--- | :--- | :--- | :---: |
| Secret Scanning | Repo diff + history spot check | `[SECRET_SCAN_CMD]` | Any verified secret | **No** (rotate immediately) |
| SAST | Static injection/crypto/unsafe patterns | `[SEC_SCAN_CMD]` | Any `High` / `Critical` | ADR + `[SECURITY_LEAD]` + expiry |
| SCA / Dep Floor | Known CVE + minimum version floor | `[AUDIT_CMD]` | `CVSS >= 7.0` or unmaintained critical | Time-bounded (`<= 14d`) w/ mitigation |
| License Audit | SPDX allowlist/denylist check | `[LICENSE_AUDIT_CMD]` | Any forbidden copyleft/unknown | Legal approval |
| Fuzz Smoke | Parser, archive, sanitizer harnesses | `[FUZZ_SMOKE_CMD]` | Any crash, panic, OOM, timeout | **No** |
| IaC / Container Scan | Dockerfile / Terraform / k8s manifests | `[IAC_SCAN_CMD]` | Any `High` / `Critical` | Time-bounded w/ owner |
| Header / CSP Check | Built app/staging headers check | `[CSP_CHECK_CMD]` | Missing header or banned token | **No** for `unsafe-eval` |
| Artifact Signing | Release binary/bundle verify | `[SIGN_VERIFY_CMD]` | Missing/invalid signature | **No** (release blocker) |

*Honesty Rule:* If any gate above cannot run in the current environment, mark it **`Unverified`** in the Verification Ledger with the exact command and prerequisite — never assume green.

## B.12 Security Incident Response Playbook

| Severity | Definition | Containment SLA | Update Cadence | Examples |
| :---: | :--- | :--- | :--- | :--- |
| `SEV-0` | Active exploitation, confirmed data breach, signing key compromise | Immediate (`<= 15m` mobilize; `<= 1h` contain) | Every `30m` | RCE, mass tenant leak, compromised release |
| `SEV-1` | Critical unexploited vuln, auth bypass, single-tenant exposure | `<= 4h` contain | Every `2h` | IDOR confirmed in prod, zip-slip shipped |
| `SEV-2` | High vuln with mitigating preconditions or limited scope | `<= 24h` triage / patch plan | Daily | High CVE in reachable dep, XSS behind auth |
| `SEV-3` | Low/medium defense-in-depth defect | Standard sprint triage | Weekly | Missing hardening header on non-prod route |

### Execution Phases
1. **Triage & Mobilize:** Assign Incident Commander (`IC`) and Comms Lead; create private incident channel; preserve evidence (logs, hashes, snapshots — do not overwrite forensic state).
2. **Contain:** Isolate compromised host/endpoint, revoke/rotate affected keys/tokens, disable vulnerable feature flag or plugin.
3. **Eradicate & Fix:** Identify root cause; patch with regression test; run full security CI gates; verify no persistence/backdoors.
4. **Recover:** Deploy verified patched release (`docs/WORKFLOW_AND_TESTING.md` §5), verify integrity checksums, monitor anomaly metrics.
5. **Notify:** Trigger external/regulatory notifications per §C.9 deadlines and coordinate public advisory via §A (CVE/GHSA) after fix availability.
6. **Post-Mortem (Blameless, `<= 5 business days`):** Document timeline, root cause, detection gap, controls added (`TH-*`, tests, CI gate), owners, and due dates.

## B.13 Multi-Lens Security Review Checklist

- [ ] New/changed trust boundaries reflected in §B.2 and `TH-*` table (§B.3).
- [ ] Zero `eval()`, `new Function()`, unsafe deserializers, raw SQL interpolation, or `shell: true`.
- [ ] Every mutating/read endpoint validates authN, authZ, and `workspaceId` scope at domain/server boundary.
- [ ] Archive/XML/HTML/SVG handlers enforce every cap and sanitization rule in §B.6 (and Dec 2026 floors in §B.9.1 where applicable).
- [ ] Zero secrets/PII in diffs, fixtures, logs, or client error payloads.
- [ ] New dependencies checked against intake checklist (§B.9 & §D.4) and floor audit.
- [ ] Security CI gates executed or explicitly logged `Unverified` with exact commands.

---

# §C Privacy, Data Governance & Compliance Specification

| Field | Value |
| :--- | :--- |
| Document Version | `[PRIVACY_DOC_VERSION]` (e.g., `1.0.0`) |
| Privacy Owner / DPO | `[PRIVACY_OWNER]` (`[PRIVACY_EMAIL]`) |
| Legal Reviewer | `[LEGAL_OWNER]` *(review status: `[Unverified / Approved]`)* |
| Applicable Frameworks | `[APPLICABLE_REGULATION]` (e.g., GDPR, UK GDPR, CCPA/CPRA — confirm with counsel) |
| Companion Specs | `AGENTS.md` · `docs/SPEC.md` · §A & §B (this file) |

> **Disclaimer:** This section defines **engineering privacy controls**, not formal legal advice. Jurisdictional notices, Data Processing Agreements (DPAs), and lawful-basis determinations require qualified legal sign-off (`Unverified` until approved by `[LEGAL_OWNER]`).

## C.1 Privacy-by-Design Principles

1. **Data Minimization:** Collect, store, and transmit only the minimum fields strictly needed for the documented feature.
2. **Local-First & Zero Silent Egress:** User workspace content stays local (or within the user's chosen workspace region) and is **never** uploaded for analytics, advertising, or AI model training without explicit informed opt-in.
3. **Purpose Limitation:** Data gathered for one purpose (e.g., authentication or error diagnostics) is never repurposed for unrelated profiling or monetization.
4. **Transparency & Honest Defaults:** Non-essential telemetry and optional external services default **OFF**.
5. **User Control & Portability:** Users can inspect, export (`FR-009`), correct, and permanently delete (`FR-012`) their data regardless of plugin/DLC license state.
6. **Redaction Before Egress:** Apply automated redaction (§B.10) before writing logs, metrics, crash reports, support bundles, or external LLM requests.

## C.2 Personal Data & Telemetry Inventory Register

Update this table in the **same PR** whenever any new field, table, cookie, log attribute, or third-party integration is added (`AGENTS.md` §8).

| Data Category | Concrete Examples | Tier | Primary Purpose | Default Lawful Basis Placeholder | Where Stored | Encrypted at Rest? | Retention Period | DSR Export? | DSR Delete? |
| :--- | :--- | :---: | :--- | :--- | :--- | :---: | :--- | :---: | :---: |
| Account Identity | User ID, email, display name, hashed password/OIDC sub | Tier 1 | AuthN, workspace membership, notices | Contract performance | `[REMOTE_DB]` / IdP | Yes | Active + `[DELETED_GRACE_DAYS]` | Yes | Yes (tombstone/purge) |
| Session & Auth Tokens | Token hashes, device hint, expiry | Tier 1 | Session security, revocation | Contract / Legit. interest | OS Keychain / HTTP-only cookie / DB hash | Yes | Session TTL + `[SESSION_AUDIT_DAYS]` | Metadata only | Revoked + purged |
| Workspace Content | User records, drafts, uploaded/imported files | Tier 1 | Core product function (`FR-001..009`) | Contract performance | Local disk / `[REMOTE_DB]` / Blob | `[ENC_STATUS]` | User-controlled; deleted w/ workspace | Yes (`FR-009`) | Yes (cascade) |
| Billing Metadata *(if applicable)* | Plan tier, external customer ID, invoices (zero raw PAN/CVV) | Tier 1 | Subscriptions, tax compliance | Contract / Legal obligation | Payment processor + ref ID | Yes | Statutory `[TAX_RETENTION_YEARS]` | Yes | Ref minimized; tax kept |
| Security Audit Events | `actorId`, `action`, `targetId`, `outcome`, `traceId`, truncated IP | Tier 2 | Security integrity, forensics, abuse defense | Legal obligation / Legit. interest | Append-only `audit_events` | Yes | `[AUDIT_RETENTION_DAYS]` | Scoped summary | Pseudonymized after TTL |
| Operational Telemetry *(opt-in)* | Aggregate feature counts, cold-start ms, CLS score, OS/arch bucket, `errorCode` | Tier 2 | Reliability & perf budgets (`NFR-*`) | Explicit consent (opt-in) | `[TELEMETRY_SINK]` | Yes | `[TELEMETRY_RETENTION_DAYS]` | No (non-linked) | Opt-out stops instantly |
| Diagnostic Bundle *(user-initiated)* | Redacted logs, app version, OS summary, sanitized flags | Tier 2 | Troubleshooting user-filed bug | User-initiated action | Local export / ticket | User-side | `[SUPPORT_RETENTION_DAYS]` | User controls | Deleted on request |
| AI / Prompt Inputs *(if applicable)* | User prompt context sent to `[LLM_PROVIDER]` | Tier 1 | User-requested AI feature (`docs/SPEC.md` §7) | Contract / explicit opt-in | Transient (zero-retention preferred) | In transit + provider policy | `0d` training / `[LLM_RETENTION_DAYS]` | If persisted | Yes |

## C.3 Telemetry, Logging & Crash-Reporting Policy

### C.3.1 Strict Allowlist Contract
Outbound telemetry emits **only** schema-allowlisted keys. Unknown fields are dropped before serialization:
- **Allowed:** `schemaVersion`, `appVersion`, `osFamily`, `arch`, `localeFamily`, `eventName`, `durationMs`, `clsScore`, `bucketedSize`, `errorCode`, `errorCategory`, `retryable`, `traceId` (ephemeral/rotated), `optInState`.
- **Strictly Forbidden:** Raw emails, names, passwords, session cookies, API keys, full IP addresses (unless required strictly for temporary rate-limit/security audit), raw filesystem paths (`/Users/alice/...`), document/record titles or bodies, search query text, archive entry filenames, full URLs with query strings, or raw LLM prompts/outputs.

### C.3.2 Redaction Rules
- Run centralized redaction middleware (§B.10) on **every** log sink and user-exported diagnostic bundle.
- Replace home directory paths with `<HOME>`, UUID-like bearer/API patterns with `<REDACTED>`, and truncate/hash emails when security correlation requires matching.
- Never silently auto-upload crash dumps; prompt the user with a previewable redacted summary unless they explicitly enabled crash sharing.

## C.4 Consent, Preferences & Browser/Local Storage Inventory

| Storage Item | Type | Purpose | Strictly Necessary? | Default | Expiry |
| :--- | :--- | :--- | :---: | :---: | :--- |
| `__Host-session` *(or equiv.)* | `HttpOnly` Cookie | Maintain authenticated session | Yes | On login | `[ACCESS_TTL_MIN]` / `[REFRESH_TTL_DAYS]` |
| `csrf_state` / PKCE verifier | Session storage / cookie | Prevent OAuth CSRF | Yes | During auth | `<= 10 min` |
| `ui_prefs` (theme, locale, sidebar) | Local storage / config | Preserve UI settings & prevent CLS flash | Yes | Local only | Persistent until cleared |
| `[ANALYTICS_PREF]` | Config flag | Gate opt-in non-PII telemetry | No | **`false` (OFF)** | Until changed |
| Marketing / ad trackers | — | **Not used** | No | **Prohibited** | N/A |

- Withdrawing consent takes effect immediately (stops new emits, clears local queued unsent telemetry buffer) with **zero** dark patterns and equal button weight for Accept vs. Decline.
- Record consent version + UTC timestamp locally/remotely when consent changes occur.

## C.5 Retention, Automated Expiry & Secure Disposal

- Apply automated TTL jobs from `docs/SPEC.md` §5.7 so expired personal data never accumulates indefinitely.
- **Tombstone Rule:** Deleted accounts/workspaces transition to `deleting` immediately (blocking login/reads), purge active DB rows + associated blob storage + search indexes + cached entries within `[ACTIVE_DELETE_SLA_DAYS]` (e.g., `<= 7d`), and naturally rotate out of immutable encrypted backups within `[REMOTE_BACKUP_DAYS]` (disclosed clearly to the user).
- **Restore Re-Suppression:** Maintain a minimal hashed tombstone list (with no personal fields) for `[REMOTE_BACKUP_DAYS]` so restoring an old backup never accidentally resurrects a deleted user's data.
- **Zero Residual Temp Files:** Delete import staging dirs, temp exports, and diagnostic zips immediately after completion/error/cancellation (`RULE-04`, `RULE-06`).

## C.6 Data Subject Rights (DSR) Engineering Workflows

Target response SLA: **`<= [DSR_SLA_DAYS]`** calendar days (baseline: `30` days under GDPR, `45` days under CCPA — confirm shorter internal SLA with `[LEGAL_OWNER]`).

| Right | Product / API Flow | Technical Guarantee | Verification Gate |
| :--- | :--- | :--- | :--- |
| **Access / Export (`FR-009`)** | Self-service workspace/account export (`[EXPORT_FORMAT]` + JSON manifest + SHA-256) | Complete copy of user-supplied content + account profile; excludes other users' private data & internal secrets | Authenticated session + step-up re-auth |
| **Rectification** | Account/record edit APIs | Atomic update + version increment | Standard authZ |
| **Erasure / Deletion (`FR-012`)** | Self-service account/workspace delete + email request fallback | Cascade deletes DB rows, blobs, caches, sessions, search index, plugin storage; logs deletion receipt (ID + ts only) | Step-up MFA/re-auth + explicit typed confirmation |
| **Portability** | Open documented machine-readable schema (zero proprietary lock-in) | Works even if optional plugin/DLC license expires (`docs/SPEC.md` §2.8.2) | Same as Export |
| **Restriction / Objection** | Disable telemetry/AI/marketing toggles + freeze processing flag | Immediately halts non-essential pipelines | Authenticated session |
| **Anti-Enumeration** | DSR request endpoint responses | Uniform timing/wording whether email exists or not | Verified email challenge before releasing data |

## C.7 Third-Party Sub-Processors & AI Vendor Controls

Maintain the live sub-processor list before enabling any cloud/external integration:

| Processor Name | Category | Data Shared | Region / Transfer Mechanism | Zero-Training / Retention Guarantee | DPA Signed? |
| :--- | :--- | :--- | :--- | :--- | :---: |
| `[CLOUD_HOST_PROVIDER]` | Infrastructure | Encrypted DB/blobs, runtime logs | `[DATA_REGION]` | No inspection; encrypted | `[STATUS]` |
| `[AUTH_IDP_PROVIDER]` | Identity / SSO | Email, auth subject, MFA state | `[DATA_REGION]` | Auth only | `[STATUS]` |
| `[EMAIL_PROVIDER]` | Transactional email | Recipient email, templated body (zero secrets/PII dumps) | `[DATA_REGION]` | Minimal bounce log TTL | `[STATUS]` |
| `[TELEMETRY_PROVIDER]` *(optional)* | Metrics/Errors | Redacted allowlisted Tier-2 fields | `[DATA_REGION]` | `[TELEMETRY_RETENTION_DAYS]` | `[STATUS]` |
| `[LLM_PROVIDER]` *(optional)* | AI feature (`docs/SPEC.md` §7) | User-triggered redacted prompt | `[DATA_REGION]` | **Zero training + zero/minimal retention contract required** | `[STATUS]` |

*Rule:* Never send Tier-1 data to a new third-party API/SDK without privacy review, updated inventory (§C.2 & §C.7), and `[LEGAL_OWNER]` DPA confirmation.

## C.8 Special Categories & Workspace-Admin Boundaries

- **Shared/Team Workspaces:** Clarify explicitly in UI notices what workspace administrators can view/export (e.g., workspace records and audit logs) vs. personal private account settings.
- **Children's Data:** `[PROJECT_NAME]` is `[INTENDED_AUDIENCE_AGE]` (default: not directed at children under `13`/`16`, or applicable local threshold). If minors are later permitted, complete age-gating and parental-consent design before launch.
- **Sensitive Categories:** Do not ask for health, biometric, racial/ethnic, political, religious, or government-ID fields unless core to the product and covered by a completed Data Protection Impact Assessment (`DPIA`).

## C.9 Privacy Incident & Breach Notification Protocol

1. Execute containment and forensics under §B.12 immediately (`SEV-0` / `SEV-1`).
2. Within **`<= [BREACH_ASSESS_HOURS]`** (e.g., `24h`), `[SECURITY_LEAD]` + `[PRIVACY_OWNER]` + `[LEGAL_OWNER]` assess: *What Tier-1 data was exposed? Encrypted (safe harbor)? How many individuals? Which jurisdictions? Risk of harm?*
3. Trigger mandatory regulatory notifications before statutory deadlines (e.g., **`<= 72h`** under GDPR Article 33 where applicable; `[BREACH_NOTIFY_HOURS]` per `[LEGAL_OWNER]`).
4. Notify affected users in plain language: what happened, what data was/wasn't affected, concrete steps taken, protective steps users should take (e.g., rotate keys/passwords), and direct contact (`[PRIVACY_EMAIL]`).
5. Never suppress, delay, or understate verified exposure.

## C.10 Privacy Impact Trigger & PR Checklist

Trigger a **Privacy Impact Assessment (PIA/DPIA)** before implementing if a change: adds a new third-party processor, enables cross-border transfers, introduces profiling/automated decisions, adds Tier-1 sensitive fields, or changes LLM retention/prompt egress.

- [ ] New stored/logged/transmitted fields registered in §C.2 (allowlist confirmed).
- [ ] Non-essential telemetry/AI flags default **OFF** (`opt-in`).
- [ ] Redaction rules cover any new log/error/bundle path (`docs/WORKFLOW_AND_TESTING.md` §4).
- [ ] Export (`FR-009`) and deletion (`FR-012`) cascades updated and tested for new tables/blobs.
- [ ] Retention TTL configured for ephemeral/new records.
- [ ] Legal/DPA/regulatory review marked **`Approved`** or explicitly **`Unverified`** (pending `[LEGAL_OWNER]`).

## C.11 Appendix: Runtime Permissions Justification Matrix

| Permission | Platform | Why It Is Needed | Required or Optional? |
| :--- | :--- | :--- | :--- |
| **Local Storage / Files** | Desktop / Mobile | Open, save, and export user-selected files and local app data | Required (core) |
| **Network Access** | All | Check for updates, download optional packs, or connect to user-configured sync server | Optional (offline-first) |
| `[ADDITIONAL_PERMISSION]` | `[PLATFORM]` | `[PLAIN_LANGUAGE_REASON]` | `[REQUIRED_OR_OPTIONAL]` |

---

# §D Third-Party License Compliance & Intake Policy

> **Attribution Tables & Verbatim Texts:** See `README.md` §10 for the project license posture, runtime/asset/native attribution inventory tables, and verbatim MIT/BSD/Apache-2.0/Tier-B notice reproduction blocks.
> **Anti-Slopsquatting Verification:** See `AGENTS.md` §6.2 for the 7-step package verification protocol before installing any dependency.
> **Disclaimer:** License compatibility tiers below are **engineering policy defaults**, not formal legal advice. Any `Review Required` license or closed-source distribution exception requires `[LEGAL_OWNER]` sign-off before merge/release.

## D.1 SPDX License Policy Matrix

Adjust allowlist/denylist strictly via ADR + `[LEGAL_OWNER]` approval if `[PROJECT_NAME]`'s license model changes.

| Tier | Policy | Typical SPDX Identifiers | Engineering Action |
| :---: | :--- | :--- | :--- |
| **Tier A — Allowlisted (Permissive)** | Permitted with attribution | `MIT`, `ISC`, `BSD-2-Clause`, `BSD-3-Clause`, `Apache-2.0`, `0BSD`, `Unlicense`, `CC0-1.0`, `Zlib`, `Python-2.0`, `BSL-1.0`, `MIT-0` | Record in `README.md` §10 + preserve copyright/NOTICE text |
| **Tier B — Conditional / Review Required** | Weak copyleft, font, or media terms | `MPL-2.0`, `LGPL-2.1-only`, `LGPL-3.0-or-later`, `EPL-2.0`, `OFL-1.1` (fonts), `CC-BY-4.0` (assets), dual-licensed (`MIT OR GPL-3.0`) | Verify dynamic linking / file-level scope / attribution duties; document chosen branch + `[LEGAL_OWNER]` note |
| **Tier C — Restricted / Denylisted** *(for permissive/proprietary distribution)* | Strong copyleft, viral, or unclear rights | `GPL-2.0-*`, `GPL-3.0-*`, `AGPL-3.0-*`, `SSPL-1.0`, `BUSL-1.1`, `CC-BY-NC-*`, `NOASSERTION` / `UNKNOWN` / unlicensed | **CI blocks merge** unless explicit written exception + ADR + distribution compliance confirmed (build/dev-only isolated tools may be reviewed separately) |

*Dual-license rule:* When a dependency declares `MIT OR Apache-2.0` (or `MIT OR GPL-3.0`), explicitly elect the Tier-A option (e.g., `MIT` or `Apache-2.0`) and record the elected SPDX identifier in `README.md` §10.

## D.2 Native, Plugin & DLC Isolation Compliance Notes (`docs/SPEC.md` §2.8)

- **Boundary Check:** Optional plugins, codecs, fonts, or native add-ons carrying Tier-B/C obligations must **never** be statically linked into core closed/permissive binaries in a way that triggers incompatible redistribution terms.
- **Core Independence:** Users must retain full ability to open and export their own workspace data (`FR-009`) without loading third-party commercial/licensed DLC plugins.
- **Exact Source-Offer Duties:** If any shipped binary includes Tier-B/C components requiring source offers, attach the exact corresponding source archive URL or written-offer statement inside `README.md` §10 and release artifacts.

## D.3 Dependency & License Intake Checklist

Verify before running `[INSTALL_CMD]` for any new package (paired with `AGENTS.md` §6.2 anti-slopsquatting checks):
- [ ] Package name verified against official registry (confirm exact spelling, real release history, and maintained upstream repo).
- [ ] `LICENSE` file read at the **pinned version tag** (not inferred from memory or outdated README).
- [ ] SPDX classified under Tier A (or Tier B approved by `[LEGAL_OWNER]`); zero Tier-C/unlicensed contamination.
- [ ] Transitive dependencies checked via `[LICENSE_AUDIT_CMD]`.
- [ ] Install scripts (`postinstall`, `build.rs`) and CVEs (`[AUDIT_CMD]`) reviewed (§B.9).
- [ ] `[SBOM_CMD]` regenerated on release build and reconciled with `README.md` §10.

## D.4 Honest License Verification Status

| Check | Exact Command | Status | Notes |
| :--- | :--- | :--- | :--- |
| Automated License Scan | `[LICENSE_AUDIT_CMD]` | `Unverified` | Run against resolved `[LOCKFILE]` before GA |
| SBOM Generation | `[SBOM_CMD]` | `Unverified` | Attach `[SBOM_ARTIFACT]` to release assets |
| Aceternity UI (`@aceternity`) Component & Dep Terms | Manual review of upstream terms + `[LICENSE_AUDIT_CMD]` | `Unverified` | Registry not installed in this repo; verify per-component terms & peer deps (`motion`, `clsx`, `tailwind-merge`, `lucide-react`, optional `three`) before shipping |
| React Bits (`@react-bits` / `jsrepo`) & `gsap`/`ogl`/`three` Terms | Manual review of upstream terms + `[LICENSE_AUDIT_CMD]` | `Unverified` | Registry not installed in this repo; confirm `reactbits.dev` terms plus exact pinned **`gsap`** (commercial/redistribution rules!), `ogl`, and `three` licenses before shipping |
| Legal Review (Tier-B/C exceptions) | Manual `[LEGAL_OWNER]` review | `Unverified` | Required prior to external commercial/OSS release |
