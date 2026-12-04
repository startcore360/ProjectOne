# Frontend Engineering & UI/UX Audit — Sprint 3

> **Status: IN PROGRESS — NOT A COMPLETED AUDIT**
>
> This is a rolling evidence log. Findings are provisional until the relevant file/module review is complete. No application implementation changes have been made as part of this audit. The only intended repository change is this report.

## 1. Audit control

| Field | Value |
|---|---|
| Repository | `startcore360/ProjectOne` |
| Required branch | `sprint-3-development` only |
| Baseline commit audited | `116f6a0124d056350deec770944d978a81d43759` |
| Baseline commit date | 2026-12-04 |
| Audit report | `docs/FRONTEND_AUDIT_SPRINT3.md` |
| Audit mode | Read-only application review; report updates only |
| Implementation fixes | Not authorized in current scope |
| Other branches | Not to be used |

### Audit method and evidence rules

- Repository inventory is derived from the recursive Git tree at the baseline commit.
- File-level findings cite repository paths and line numbers from the reviewed baseline.
- CI observations cite the workflow run and job logs for the exact baseline SHA.
- A file is not considered fully audited merely because its name or directory was inventoried.
- A module is not considered accessibility- or responsive-verified without suitable automated/manual evidence.
- No production-readiness percentage will be assigned until coverage and verification are sufficient to support one.
- Any inability to inspect binary/generated/large files or execute local commands will be recorded explicitly.

## 2. Repository inventory (baseline)

Recursive tree result: **3,317 entries**, comprising **2,940 blobs/files** and **377 directories**. The tree response was not truncated.

| Inventory slice | Count | Meaning |
|---|---:|---|
| All repository files | 2,940 | Git blobs in the recursive tree |
| Directories | 377 | Git tree entries |
| `app/` files | 746 | Frontend application subtree, including non-source assets/configuration |
| Frontend-relevant extensions under `app/` | 607 | `.ts`, `.tsx`, `.js`, `.jsx`, `.css`, `.scss`, `.html` files |
| Java source files | 1,478 | Backend source; outside the primary frontend review but relevant to API/security boundaries |
| SQL files | 349 | Database/migration assets; outside primary frontend review |
| PNG assets | 112 | Image assets; visual/asset inventory pending |

The extension totals are repository-wide and overlap neither categories nor file totals only where stated; they are not an audit-completion count. The frontend-relevant count is a scoping aid, not a count of inspected files.

## 3. Progress and coverage tracker

### Completed in this pass

- [x] Revalidated required branch and baseline commit.
- [x] Rebuilt recursive repository inventory from the branch tree.
- [x] Retrieved and reviewed initial frontend entry/configuration files:
  - `app/package.json`
  - `app/tsconfig.json`
  - `app/vite.config.ts`
  - `app/eslint.config.js`
  - `app/vitest.config.ts`
  - `app/src/main.tsx`
  - `app/src/App.tsx`
  - `app/src/features/auth/pages/LoginPage.tsx` (targeted security review; full line-by-line review pending)
  - `app/src/features/auth/pages/LoginPage.test.tsx` (retrieved; full test review pending)
  - `app/src/features/user-management/pages/UserManagementPages.test.tsx` (retrieved; full test review pending)
- [x] Inspected latest GitHub Actions run for baseline commit:
  - Run: [EDU 360 CI #47265570407](https://github.com/startcore360/ProjectOne/actions/runs/47265570407)
  - Frontend, dependency/secret, CodeQL, backend, and SQL job summaries reviewed.
  - Frontend job log reviewed for lint, full unit test, build, and bundle output.
  - Dependency audit log reviewed.
- [x] Recorded first confirmed source-level security finding (FE-SEC-001).

### Not yet completed

- [ ] Line-by-line review of every frontend source, test, style, asset manifest, and configuration file.
- [ ] Route-by-route and role-by-role screen inventory and UI/UX inspection.
- [ ] Full design-system token/component usage and duplication analysis.
- [ ] Every `useEffect`, API call, state update, async lifecycle, and subscription review.
- [ ] Authentication, authorization, storage, XSS, upload, validation, and API-boundary review across all frontend modules.
- [ ] Responsive verification at desktop/tablet/mobile viewports.
- [ ] WCAG 2.2 AA keyboard, focus, semantic, label, and contrast review.
- [ ] Bundle and runtime performance profiling with reproducible measurements.
- [ ] Complete test, dependency, and static-analysis evidence collection.
- [ ] Final per-file disposition and audit coverage reconciliation.

## 4. Confirmed findings

### FE-SEC-001 — Password and MFA enrolment material persisted in sessionStorage

- **Severity:** High
- **Status:** Open; no remediation applied
- **File:** `app/src/features/auth/pages/LoginPage.tsx`
- **Evidence:**
  - Lines 39–45: `loadLoginDraft()` reads a JSON object from `sessionStorage`.
  - Lines 53–62: `saveLoginDraft()` merges the supplied draft and serializes the full object into `sessionStorage`.
  - Line 82: password state is initialized from `draft?.password`.
  - Lines 184–185: after an MFA challenge, the current password is passed to `saveLoginDraft`.
  - Lines 190–198: the MFA enrolment response's `enrolmentId`, `qrCode`, and `secret` are assembled into a pending enrolment object and passed to `saveLoginDraft` together with the password.
- **Impact:** Same-origin JavaScript can read sessionStorage. An exploitable XSS or compromised third-party script in the origin could therefore obtain a user's password and MFA enrolment seed/material. Session-scoped storage does not make these credentials safe. The 15-minute draft expiry is not a confidentiality control.
- **Recommended remediation:** Keep password, MFA seed/secret, QR payload, and enrolment identifiers only in component memory for the active flow. Persist only non-sensitive continuation state (for example, email and a validated step identifier), and clear any legacy draft containing sensitive fields on read. Add regression tests proving sensitive fields are never serialized and legacy drafts are sanitized.
- **Verification required after remediation:** Unit tests for password/MFA challenge and enrolment resume flows; storage inspection assertions; full auth test suite; production build. No fix is claimed in this report.

## 5. CI and automated quality evidence

### Baseline run

Run **47265570407**, commit `116f6a0124d056350deec770944d978a81d43759`, triggered by push on 2026-12-04.

| Check | Result | Evidence / interpretation |
|---|---|---|
| Frontend ESLint | Pass | CI step `Lint` succeeded. The log contains React Hooks `set-state-in-effect` warnings; warning count/details still need a full inventory. |
| Focused T1/T5/T6/T7/T8 frontend tests | Pass | All five targeted test steps succeeded. |
| Full frontend unit suite | **Fail** | 932 passed, 4 failed; 161 test files, 160 passed and 1 failed. |
| TypeScript + Vite production build | Pass | CI step succeeded and generated the frontend artifact. |
| npm dependency audit | **Fail** | 9 vulnerabilities: 7 moderate, 1 high, 1 critical. |
| Gitleaks | Pass | No leaks found in the push commit range scanned by the workflow. This is not proof that all historical secrets or runtime exposures are absent. |
| CodeQL | Pass | Static analysis job succeeded. This does not replace manual security review or penetration testing. |
| PostgreSQL migration validation | **Fail** | SQL validation job failed; details are backend/database scope and are being tracked separately from frontend findings. |
| Spring Boot quality gate | **Fail** | Backend quality gate failed; not a frontend test result. |

### Frontend unit-test failures

All four failures are in `app/src/features/user-management/pages/UserManagementPages.test.tsx` and appear to be heading-name expectation mismatches:

1. `links guardian to student via modal` — expected heading matching `Link Parent or Guardian`.
2. `requests guardian change with reason via modal` — expected heading matching `Request Change or Block`.
3. `reviews guardian change decision and approves block` — expected heading matching `Review Guardian Change`.
4. `changes student academic status with statutory reason` — expected heading matching `Change Student Academic Status`.

The CI output establishes that the expected headings were not found. Whether the defect is stale test copy or a user-facing UI regression must be determined by comparing the rendered UI and product requirements; no assumption is made here.

### Dependency audit detail

The CI `npm audit --audit-level=high` step reported:

- **Critical:** `cross-spawn` versions 7.0.0–7.0.6; Windows command/argument injection advisories.
- **High:** `ws` versions 8.0.0–8.22.2; memory-exhaustion denial-of-service advisory.
- **Moderate:** `minimatch` versions 7.0.0–11.0.7; denial-of-service and escaping behavior advisories, pulled through the `typescript-eslint` dependency chain.
- Total: **9 vulnerabilities (7 moderate, 1 high, 1 critical)**.

The affected installed dependency paths and whether each vulnerable package is reachable in production versus build/test tooling require lockfile and dependency-tree analysis. No dependency update has been made.

### Bundle evidence from the same CI build

The Vite build completed and emitted 166 files in the uploaded build artifact. Selected emitted JavaScript chunk sizes (uncompressed; gzip shown by Vite):

| Chunk | Size | Gzip |
|---|---:|---:|
| `vendor-react` | 235.68 kB | 75.84 kB |
| `CheckInLocationSettingsPage` | 163.76 kB | 48.57 kB |
| `institution-academic-modals` | 133.32 kB | 36.65 kB |
| `InstitutionSetupPages` | 97.26 kB | 23.66 kB |
| `index` | 80.06 kB | 22.90 kB |
| `UserManagementPages` | 66.30 kB | 19.02 kB |

These are selected chunks, not total initial-load transfer size. Route reachability, preload behavior, source maps, CSS, compression, caching, and real-device measurements remain to be assessed. The CI log also reports 166 files in the uploaded artifact; that count is not a bundle-size metric.

### Test-runner performance signal

The full Vitest run spawned **161 workers** (one per test file in the observed run). The Vitest output estimated that worker reuse with `isolate: false` might reduce runtime by approximately 48.72 seconds. This is a tool-generated estimate, not a measured before/after optimization. It requires correctness/isolation analysis and controlled benchmarking before any configuration change is recommended.

## 6. Initial architecture/configuration observations (not final findings)

- React 19, TypeScript, Vite, Redux Toolkit, React Router, and Axios are declared in `app/package.json`.
- The production build script is `tsc -b && vite build`, so the CI build gate exercises TypeScript project build and Vite bundling together.
- Vite config defines manual chunks for React, Redux, Axios, and selected academic modal code.
- `main.tsx` installs Axios interceptors before auth bootstrap and renders the app under React StrictMode, Redux Provider, and BrowserRouter.
- The Vite dev server binds to `0.0.0.0`; its allowed-host list is scoped to specified tenant/local testing suffixes. Production routing is described in comments as reverse-proxy based. Deployment configuration and proxy headers still need review.
- ESLint explicitly downgrades `react-hooks/set-state-in-effect` to a warning. The observed CI log includes this warning in `app/src/features/user-management/components/common/ScopeFields.tsx`; all occurrences and their correctness implications remain to be enumerated.
- These observations are context, not by themselves defects.

## 7. Remediation log

No application-code remediation has been applied. The user requested an audit/report workflow and explicitly required the Sprint 3 branch only. This report is the only intended write.

| Finding | Proposed action | Applied? | Verification |
|---|---|---|---|
| FE-SEC-001 | Remove sensitive login/MFA material from browser storage; sanitize legacy draft; add regression tests | No | Pending |

## 8. Final report sections — pending

The completed report will include:

1. Repository-wide file inventory and reconciled audit coverage.
2. Files fully inspected, partially inspected, modified, verified, and excluded with reasons.
3. Severity-ranked findings with exact file/line evidence and remediation guidance.
4. UI/UX consistency review across routes and modules.
5. Design-system duplication/reuse analysis.
6. Hardcoded values, duplicated code, dead code, and dependency analysis.
7. Long-form workflow/form usability review.
8. Frontend security assessment and dependency exposure analysis.
9. Performance findings and measured before/after results where available.
10. Responsive and WCAG 2.2 AA results, with test method and viewport/device details.
11. Test/build/security results and unresolved risks.
12. Production-readiness assessment only if the evidence supports a defensible score; otherwise, explicit blockers and no percentage.

---

**Last updated:** 2026-12-04  
**Current audit state:** Early pass; 10 initial files retrieved, 8 configuration/entry/security files targeted-reviewed, 1 confirmed high-severity finding, 607 frontend-relevant files still require systematic coverage.  
**Next review slice:** Authentication/session services, route guards, API client/interceptors, permission gates, and auth-related storage/tests.
