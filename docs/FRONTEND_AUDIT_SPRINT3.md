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



## 9. Authentication, token lifecycle, and authorization review — second pass

### Files retrieved and targeted-reviewed in this pass

- `app/src/services/tokenStorage.ts`
- `app/src/services/sessionCleanup.ts`
- `app/src/services/bootstrapAuth.tsx`
- `app/src/services/authManager.tsx`
- `app/src/services/axios.ts`
- `app/src/services/axiosInterceptor.ts`
- `app/src/services/apiHelper.ts`
- `app/src/services/modules/authService.tsx`
- `app/src/routes/PrivateRoute.tsx`
- `app/src/routes/PublicRoute.tsx`
- `app/src/routes/ActionGate.tsx`
- `app/src/routes/TenantUserRoute.tsx`
- `app/src/routes/PlatformConsoleRoute.tsx`
- `app/src/routes/PlatformOwnerRoute.tsx`
- `app/src/routes/Routes.tsx` (route-tree review; detailed route-by-route authorization matrix pending)
- `app/src/routes/tenantRouteActions.ts`
- `app/src/store/slices/authSlice.ts`
- `app/src/store/slices/tenantPermissionsSlice.ts`
- `app/src/store/slices/platformPermissionsSlice.ts`
- `app/src/features/profile/api/tenantPermissionsService.ts`
- `app/src/features/profile/hooks/useTenantAccess.ts`
- `app/src/features/platform/platformAccess.ts`
- `app/src/features/support/supportSessionKeys.ts`
- `app/src/features/support/useSupportSession.ts`
- `app/src/features/platform/components/support/supportSessionAddress.ts`
- `app/src/features/support/SupportSessionBanner.tsx`
- `app/src/features/support/SupportSessionDashboard.tsx`
- Related tests: `authManager.test.ts`, `platformAccess.test.ts`, `ActionGate.test.tsx`, `SupportSessionBanner.test.tsx`, `tenantPermissionsSlice.test.ts`, and `authSlice.test.ts`.

This is a targeted security/control-flow review, not yet a full line-by-line audit of every listed file.

### FE-SEC-002 — Access and refresh bearer tokens are stored in sessionStorage

- **Severity:** High
- **Status:** Open; no remediation applied
- **File:** `app/src/services/tokenStorage.ts`
- **Evidence:** Lines 1–4 define access/refresh token keys and explicitly acknowledge that the values remain readable by same-origin JavaScript. Lines 7–15 write both tokens into sessionStorage. Lines 17–20 return the stored values to application code. Lines 22–25 remove them on clear.
- **Impact:** Any successful same-origin script execution (including XSS or a compromised dependency/script) can read and exfiltrate bearer credentials. A refresh token can extend the impact beyond the access-token lifetime. Tab scoping and sessionStorage cleanup reduce persistence but do not protect credentials from injected JavaScript.
- **Existing mitigation/evidence:** The file comment correctly recognizes the limitation and recommends Secure, HttpOnly, SameSite cookies, but that requires coordinated backend changes. Axios sets `withCredentials: false` and explicitly attaches bearer headers.
- **Recommended remediation:** Plan a coordinated server/client migration to HttpOnly, Secure, SameSite refresh/session cookies with CSRF protection appropriate to the deployment model. Until then, reduce token lifetime and scope, strengthen CSP and dependency controls, and ensure tokens are never placed in URLs/logs. Do not independently switch to cookies without backend and CSRF design.
- **Verification required:** Auth refresh/logout/revocation integration tests, cross-site request/CSRF tests, cookie-flag verification in deployed responses, and XSS/CSP validation.

### FE-UX-001 — Malformed support-session expiry can leave stale support-session UI state

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/support/useSupportSession.ts`, `app/src/services/axios.ts`, `app/src/services/axiosInterceptor.ts`
- **Evidence:**
  - `useSupportSession.ts` lines 60–70 parses `expiresAt` with `new Date(...).getTime()`, schedules a timer, and considers a session expired only when `expiredAtMs === expiresAtMs`.
  - An invalid date produces `NaN`; equality with `NaN` is always false, so the hook can continue reporting `isSupportSession: true`.
  - `axios.ts` lines 90–107 treats a non-future expiry as inactive and removes support-session storage. It does not dispatch the `edu360:support-session-ended` event listened for by the hook.
  - `axiosInterceptor.ts` lines 21–26 independently considers a missing expiry active, while an invalid non-empty expiry is inactive.
- **Impact:** UI support-session state and request authorization state can diverge for malformed or invalid expiry metadata. The page can continue displaying the read-only support banner / bypassing client-side route gates after the request interceptor has discarded the support token. If a normal access token is present in the tab, subsequent requests can fall through to that token, which needs explicit session-isolation verification.
- **Recommended remediation:** Validate the expiry value once when reading the support session; reject malformed or absent expiry unless the signed token's validated expiry is used as the authoritative source. Centralize active/expired determination and dispatch a single end-session event whenever storage is cleared. Consider validating JWT expiry only as a UX hint; server verification remains authoritative.
- **Verification required:** Add tests for malformed date, missing expiry, already-expired expiry, expiry transition, storage cleanup event propagation, and a tab containing both support and normal session credentials. Verify that no regular bearer token is attached after a support-session handoff unless explicitly intended.

### Authorization architecture observations

- `PrivateRoute.tsx` uses Redux authentication state and separately permits a detected support session. Its comment correctly states that the forced password-change redirect is a UX convenience; backend enforcement is the security boundary.
- `ActionGate.tsx` denies rendering while tenant permissions are loading or failed, and denies confidential grievance workflows during support sessions even if the general support bypass is enabled. The route-action table also marks check-in, identity-card, certificate, grievance, and disciplinary routes with explicit support-session restrictions. This is a positive control, but the backend must continue enforcing every action independently.
- `tenantPermissionsService.reload()` fetches `/me/permissions`, clears state for non-tenant identities, and fails closed by clearing current permissions on error. The Redux slice has tests for loading, clearing, and failure.
- `axios.ts` blocks absolute requests to a different origin before adding the EDU 360 bearer token. This is a positive credential-exfiltration mitigation. The API base URL is same-origin in production and the development override is explicit.
- `axiosInterceptor.ts` coalesces concurrent refresh attempts through a shared in-flight promise, marks a request as retried, excludes login/refresh/public requests, and avoids treating expected support-session 401s as ordinary login expiry. These are positive controls; race/replay behavior still requires dedicated interceptor tests.
- `authManager.tsx` intentionally starts tenant permission reload without awaiting it after login and hydration; `AppLayout.tsx` contains a follow-up permission-context check. The end-to-end race and duplicate-request behavior still needs measurement.
- `platformAccess.ts` uses role-derived standard actions until the server permission response is stored, while the navigation itself is built from `serverActions`. The platform route gate can therefore use role defaults before the authoritative permission response. Backend authorization remains decisive, but this is a potential transient UI/control mismatch that requires review against custom-role and step-in flows.
- `SupportSessionDashboard.tsx` launches one platform-tenant name lookup plus four tenant diagnostic requests. The name lookup uses `/platform/tenants/{id}`, whereas the support token request interceptor only attaches its token to `/tenants/{id}/...`; the platform lookup can therefore fail in a support-only tab and is silently ignored. This appears to be a diagnostic display inefficiency, not evidence of data access. Confirm whether a separate permitted lookup is intended.
- The support dashboard uses `Promise.allSettled` and an `isCurrent` cleanup flag to avoid committing stale diagnostic results after unmount. Its countdown interval is cleaned up on expiry change/unmount.

### Test coverage observations

- Existing tests cover basic tenant permission load/failure/clear behavior, action-gate denied/loading/error states, confidential grievance support-session denial, support banner end action, and platform permission fetch failure.
- Current support-session tests seed only a valid future ISO expiry. They do not cover malformed/missing/expired expiry values or the stale hook/storage divergence described in FE-UX-001.
- No dedicated `tokenStorage.ts` test file appears in the frontend tree inventory.
- No dedicated `axiosInterceptor.ts` or `axios.ts` test file appears in the frontend tree inventory. This is a coverage gap to verify against integration-level tests elsewhere; it is not proof that the behavior is untested globally.

## 10. Updated audit tracker

- [x] Authentication/session/token/permission core files identified and targeted-reviewed.
- [x] Support-session flow and route-gate tests retrieved.
- [x] Two additional findings recorded (FE-SEC-002, FE-UX-001).
- [ ] Full line-by-line authentication module review, including all tests and edge cases.
- [ ] Verify backend authorization enforcement for every frontend route action and support-session endpoint boundary.
- [ ] Inspect all remaining API services and their request/response/error handling.
- [ ] Inspect all React hooks/effects/subscriptions and async cleanup across the application.
- [ ] UI/UX, forms, design-system, responsive, accessibility, performance and bundle analysis.
- [ ] Reconcile all 607 frontend-relevant files to a final inspected/partial/excluded status.



## 11. API-service inventory and initial data-boundary review — third pass

The frontend tree contains **38 feature-level API service files** under `app/src/features/**/api/`. All 38 paths were enumerated from the recursive tree. A subset was retrieved and targeted-reviewed; the remainder are inventoried but not yet audited line by line.

### API service paths inventoried

- Campus operations: `campusOperationsApi.ts`
- Community: `communityApi.ts`
- Dashboard: `dashboardService.ts`
- Documents: `documentsApi.ts`
- Governance: `governanceApi.ts`
- Institution administration: `academicHierarchyApi.ts`, `academicService.ts`, `academicYearRolloverService.ts`, `approvalDelegationService.ts`, `institutionService.ts`, `leaveApproverService.ts`, `roleAssignmentService.ts`, `rolldownService.ts`, `staffImportService.ts`, `staffLeaveCalendarService.ts`, `staffLeavePolicyService.ts`, `staffReadinessService.ts`, `staffService.ts`, `termLockService.ts`
- Landing: `landingApi.ts`
- Notifications: `notificationsApi.ts`
- Payroll: `payrollService.ts`
- Platform: `platformDataProtectionService.ts`, `platformNotificationsApi.ts`, `platformOpsService.ts`, `platformRoleService.ts`, `platformTenantService.ts`, `platformUserService.ts`
- Profile: `meService.ts`, `profileService.ts`, `tenantPermissionsService.ts`
- Self-service: `selfServiceApi.ts`
- Sessions: `sessionsService.ts`
- Staff check-in: `staffCheckInApi.ts`
- Students: `studentApi.ts`
- User management: `guardianService.ts`, `studentOnboardingService.ts`, `userManagementService.ts`

### Targeted-reviewed API service examples

- `staffCheckInApi.ts`: strongly typed request/response DTOs; check-in consent, selfie upload/download, geolocation and review operations; download uses Blob response; server is documented as authoritative for geofence, accuracy, one-per-day, review rights and selfie visibility.
- `studentApi.ts`: student profile, attendance, results, report-card PDF, guardian links/preferences, notes and legal holds. Types expose sensitive student details and legal-hold records; backend authorization and tenant isolation must be verified for every route.
- `studentOnboardingService.ts`: student document checklist, upload, verification, rejection, sensitive details and pending counts. Upload uses FormData; client-side type/size checks were not established from this service file alone and need review in the calling UI.
- `userManagementService.ts`: documents that temporary passwords are one-time and should not be logged or persisted; includes reset/show temporary-password endpoints, user creation, bulk import and sign-in-sheet download. UI lifecycle and clipboard/logging behavior need follow-up.
- `academicService.ts`: central service for program rules, grading schemes, subject allocations, promotion preview/execution/undo and student status. Optional institution IDs are interpolated into query strings in several list methods rather than passed via Axios `params`; UUID-like identifiers are expected, but parameter encoding and malformed-input behavior should be verified.
- `academicYearRolloverService.ts`: separates preview from the mutating rollover call; API authorization/idempotency and confirmation UX remain to be checked.
- `guardianService.ts`: separate link, change-request and decision endpoints with optional institution scope; no local authorization is implied by the service.
- `communityApi.ts`, `documentsApi.ts`, `payrollService.ts`, and `platformDataProtectionService.ts` include file/blob or FormData paths and are queued for focused upload/download lifecycle and sensitive-data review.

### Cross-cutting service review notes

- The shared Axios instance is used throughout the reviewed service examples; tenant services consistently include tenant IDs in route paths. This is not proof of tenant isolation: server-side authorization and object-level checks remain mandatory and are outside a frontend-only conclusion.
- Both `/api/tenants/...` and `/tenants/...` / `/v1/tenants/...` call forms exist. The shared request interceptor normalizes the former prefixes. This convention should be tested for every service path and documented to prevent accidental double-prefix or path drift.
- Blob download endpoints exist across documents, payroll, platform data-protection, student report cards, and user-import sign-in sheets. Object URL creation/revocation, filename handling, cache policy, and error handling in their consuming components are not yet reviewed.
- Several high-sensitivity data shapes are represented in client DTOs: student medical details, guardian contact information, legal holds, staff attendance coordinates/selfies, payroll data, temporary passwords, and platform data-protection exports. The presence of these types is not itself a vulnerability; each consuming screen's authorization, minimization, logging and lifecycle must be inspected.
- A source scan of these API service files found no direct `dangerouslySetInnerHTML` / `innerHTML`, localStorage/sessionStorage access, or raw `fetch()` use in the retrieved subset. This statement applies only to the service files sampled, not the application as a whole.

### New findings

No additional confirmed severity-ranked defect is assigned from this service inventory pass alone. Potential file-validation and query-encoding concerns remain provisional until the calling components and API contract are inspected.

## 12. Updated coverage status

- [x] Enumerated all 38 feature-level API service paths.
- [x] Retrieved all 38 service files in bounded batches for structural inventory; a targeted subset received content review.
- [ ] Complete line-by-line review of the 38 service files, including every endpoint, parameter, response shape, upload/download and error path.
- [ ] Trace each API method to its calling hooks/components and inspect duplicate requests, cancellation, stale response handling and cache behavior.
- [ ] Verify upload validation in all calling forms and file components.
- [ ] Review all download flows for object URL revocation, filename sanitization, sensitive-data caching and error states.
- [ ] Continue through feature components/pages, hooks, styles and tests with a reconciled per-file ledger.



## 13. Upload/download and profile-photo lifecycle review — fourth pass

### Files reviewed in this slice

- `app/src/components/common/FileDrop.tsx`
- `app/src/components/common/FileDrop.test.tsx`
- `app/src/features/documents/api/documentsApi.ts`
- `app/src/features/institution-admin/api/staffImportService.ts`
- `app/src/features/institution-admin/components/staff/StaffImportModal.tsx`
- `app/src/features/institution-admin/components/staff/StaffImportModal.test.tsx`
- `app/src/features/profile/hooks/useProfilePhoto.ts`
- `app/src/features/profile/hooks/useProfilePhoto.test.ts`
- Related usage inspected in `app/src/layout/AppLayout.tsx`, `app/src/services/authManager.tsx`, `app/src/services/sessionCleanup.ts`, `app/src/store/slices/authSlice.ts`, and `app/src/features/profile/pages/ProfilePage.tsx`.

### FE-SEC-003 — Profile-photo cache key is not scoped to the authenticated user

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files/evidence:**
  - `app/src/features/profile/hooks/useProfilePhoto.ts` lines 13–15: a module-global `cachedPhoto` and `pendingPhotoFetch` are shared across component instances.
  - Lines 55–60: cache key is constructed only from `photoUrl` and `revision`; it does not include the authenticated user ID or tenant.
  - `app/src/store/slices/authSlice.ts` lines 25–29: the photo endpoint is documented as the fixed path `/me/profile/photo`; absent `photoRevision` defaults to 0.
  - `app/src/layout/AppLayout.tsx` line 263: the shared app-shell avatar calls `useProfilePhoto(user?.photoUrl, user?.photoRevision)`.
  - `app/src/services/authManager.tsx` lines 38–44 and `app/src/services/sessionCleanup.ts` lines 14–20: the reviewed logout/session-cleanup path clears tokens and Redux identity/permissions/notifications but does not invalidate the module-level photo cache.
- **Impact:** If two accounts in the same tab have the same fixed photo path and revision (the normal initial revision is 0), the second account can receive the first account's cached object URL without making an authenticated photo request. This can expose the previous account's profile image in the next account's shell until the cache is replaced or the page is fully reloaded.
- **Recommended remediation:** Include a stable authenticated principal key (tenant + user ID) in the cache key, and invalidate cache/pending requests on logout, account switch, tenant switch and session revocation. Ensure a late photo response from a prior identity cannot populate the cache after identity changes.
- **Verification required:** Add a regression test that loads User A's photo, signs out, signs in as User B with the same `photoUrl` and revision, and proves User B triggers a new request and never renders User A's blob. Add a delayed-response race test for account switch.

### FE-UX-002 — FileDrop's accept list is not enforced for drag-and-drop

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/components/common/FileDrop.tsx`
- **Evidence:** The native file input receives `accept={accept}`, but the shared `select()` function only checks `file.size`. The `onDrop` handler passes the first dropped file directly to `select()` without validating its extension or MIME type. The `accept` prop therefore acts as a picker hint, not a complete component-level validation rule.
- **Impact:** A user can drop an unsupported file into a control configured for a specific format (for example, a CSV import), and the calling component may attempt to parse or upload it. Server-side validation remains mandatory; no server bypass is established by this UI finding.
- **Recommended remediation:** Enforce a documented allowed extension/MIME policy in the common selection path for both picker and drop events, with clear rejection and input reset. Treat MIME and extension checks as usability safeguards only; validate content and file signatures server-side.
- **Verification required:** Add drag/drop tests for supported and unsupported files, including a mismatched extension/MIME pair, and confirm that the callback receives null for rejected input.

### Additional implementation observations

- `FileDrop.tsx` correctly associates its visible label with the file input, exposes invalid state and error text, announces the selected filename, and offers a keyboard-operable Choose file button. Its current tests cover size rejection, accepted selection, and helper copy, but not drag/drop format validation.
- `StaffImportModal.tsx` uses a FileReader to parse CSV text and submits it to the server-side validation endpoint before allowing import. The shared FileDrop default size cap is 10 MiB, but the modal does not supply a more specific cap. Its FileReader has no explicit abort/cleanup path if the modal unmounts during a read.
- The same modal downloads a generated CSV template and one-time sign-in sheet through a helper that calls `URL.createObjectURL`, clicks an anchor, and immediately calls `URL.revokeObjectURL`. Immediate revocation can race the browser's download navigation; use a delayed cleanup or a tested download utility and verify across supported browsers.
- `documentsApi.ts` exposes SVG/HTML-like printable document data, PDF Blob downloads, and public verification endpoints. The consuming print components and any HTML/SVG insertion paths still require inspection. No unsafe HTML sink is confirmed from the API service alone.
- `useProfilePhoto.ts` correctly revokes superseded cached URLs and discards a response when its request version is stale. Those protections do not solve identity scoping because the cache key omits the principal.
- The profile-page upload flow increments `photoRevision` after successful upload and reloads the photo. The cache is designed to support replacement within one identity, but the account-switch lifecycle is not covered by the current tests.

## 14. Updated coverage status

- [x] Reviewed shared FileDrop control and its current unit tests.
- [x] Reviewed staff CSV import workflow, service calls, and sign-in-sheet download helper.
- [x] Reviewed profile photo cache, app-shell consumer, auth identity shape, and logout cleanup path.
- [x] Added FE-SEC-003 (Medium) and FE-UX-002 (Low).
- [ ] Inspect every other upload/drop control and validate size/type/content checks against its server contract.
- [ ] Review all Blob/object URL/download consumers and ensure safe URL lifecycle and filename handling.
- [ ] Inspect printable certificate/ID-card components for HTML/SVG injection and sanitization.
- [ ] Continue feature-by-feature component, hook, CSS, form, responsive and accessibility review.



## 15. Printable document, public verification, and student-file workflow review — fifth pass

### Files retrieved and reviewed

- `app/src/features/documents/components/PrintableCertificate.tsx`
- `app/src/features/documents/components/PrintableIdCard.tsx`
- `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx`
- `app/src/features/documents/pages/IdCardManagementPage.tsx` (targeted flow review)
- `app/src/features/documents/pages/CertificateRequestPage.tsx` (targeted flow review)
- `app/src/features/documents/api/documentsApi.ts`
- `app/src/features/user-management/components/users/BulkUploadModal.tsx`
- `app/src/features/students/components/StudentImportModal.tsx`
- `app/src/features/students/components/StudentImportModal.test.tsx`
- `app/src/features/user-management/components/users/StudentFamilyImportModal.tsx`
- `app/src/features/user-management/components/users/StudentFamilyImportModal.test.tsx`
- `app/src/features/user-management/components/details/StudentDocumentsPanel.tsx`

### FE-SEC-004 — Public certificate verification code is interpolated into a URL path without encoding

- **Severity:** Medium (potential path-confusion; exploitability not demonstrated)
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/documents/api/documentsApi.ts`, `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx`
- **Evidence:** `documentsApi.ts` defines `verifyCertificate(code)` as a template-string path ending in `/public/certificates/verify/\u0024{code}` without `encodeURIComponent`. The value comes from a user-editable input and also from the `code` query parameter in `PublicCertificateVerificationPage.tsx`. In the same API object, `verifyIdCard(token)` explicitly uses `encodeURIComponent(token)`.
- **Impact:** Reserved path characters or dot-segments in the user-supplied code can alter URL path interpretation before the request reaches the server. Because the shared Axios client attaches the normal bearer token to non-auth requests, malformed path handling should not be allowed to route a public verification input to another same-origin API endpoint. No successful route-confusion or data disclosure has been demonstrated.
- **Recommended remediation:** Encode the verification code as a single path segment (or send it as a query parameter), impose a documented length/character allowlist matching the server-issued verification-code format, and keep the public endpoint response minimal.
- **Verification required:** Unit tests with slash, percent-encoding, dot-segment, query and fragment characters; assert the final request remains on the exact public verification route and does not target another API path.

### FE-UX-003 — Student-family import polling can overlap and is not tied to component lifecycle

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/user-management/components/users/StudentFamilyImportModal.tsx`
- **Evidence:** The `startImport` handler creates a 1,200 ms `setInterval` that issues `getImportJob` requests, then clears the interval only in the awaited import request's `finally` block. The interval callback does not guard against an earlier poll still being in flight. There is no effect-level cleanup for this poller if the modal/component unmounts while the start request remains pending.
- **Impact:** Slow polling responses can overlap, producing redundant network traffic and out-of-order job-state updates. If the component unmounts while the start call is unresolved, polling can continue until that promise settles.
- **Recommended remediation:** Prefer a recursive timeout scheduled only after the prior poll completes, or use a single poll controller/ref with an in-flight guard. Stop polling on terminal job states and on component unmount/close; consider AbortController if the API client and backend support cancellation.
- **Verification required:** Fake-timer tests proving no concurrent polls, terminal-state stop, close/unmount cleanup, and no state update after unmount.

### Additional document and import observations

- `PrintableIdCard.tsx` uses an iframe with an empty sandbox attribute for SVG preview. `PrintableCertificate.tsx` uses `sandbox="allow-same-origin"` but does not allow scripts. The latter is less restrictive than the ID-card preview; confirm whether same-origin access is required for printing and remove it if not. This is a hardening recommendation, not a demonstrated script execution vulnerability.
- The certificate template workflow accepts `templateHtml` and renders server-returned print HTML in a sandboxed iframe. The template authoring UI, server-side sanitization policy, and content security policy need deeper review before assigning a confirmed XSS finding.
- `PublicCertificateVerificationPage.tsx` renders returned certificate fields as React text nodes, not raw HTML. This is a positive XSS control in the reviewed view.
- `documentsApi.verifyIdCard` encodes its token path segment; the certificate verifier does not, as recorded in FE-SEC-004.
- Student and staff import flows prevalidate CSV server-side before allowing import. The StudentImportModal tests cover single-institution selection, template retrieval, successful import, row errors, and failed pre-validation.
- `StudentFamilyImportModal` also prevalidates and supports row-level errors. It uses a raw file input with an accept hint and a FileReader; the shared FileDrop control is not used in this modal, so its extension/size behavior differs from the other import workflows.
- `StudentDocumentsPanel` gates actions based on read-only state after a 403 and requires a CLEAN scan before verification. The file input's `accept` attribute is only a picker hint; explicit client-side file-size/type validation is not present in this component. Server-side scanning and validation must remain authoritative.
- The student document panel displays rejection reasons, scan status and seen-in-person metadata. This is useful workflow context, but contrast, long-text wrapping, and narrow-screen layout remain to be tested.
- The certificate and ID-card pages contain long multi-stage workflows (template creation, requests, approvals, No-Dues overrides, issuance, revocation, batch issuance and public verification). The page-level review has not yet validated the complete visual hierarchy, field-level validation, focus handling, or responsive behavior.

## 16. Updated coverage status

- [x] Reviewed certificate and ID-card print iframe sandbox attributes.
- [x] Reviewed public certificate verification input-to-request path.
- [x] Reviewed student CSV import and student-family import workflows and tests.
- [x] Reviewed student document upload/verification component.
- [x] Added FE-SEC-004 (Medium, potential path-confusion) and FE-UX-003 (Low).
- [ ] Inspect complete bulk-user import modal and all file-upload callers.
- [ ] Trace certificate template HTML from authoring through server storage and print rendering.
- [ ] Verify server-side upload validation/scanning and tenant authorization against the API contract.
- [ ] Continue screen-by-screen UI/UX and accessibility checks, then reconcile every remaining frontend file.



### FE-UX-004 — Bulk user template downloads do not revoke their object URLs

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/user-management/components/users/BulkUploadModal.tsx`
- **Evidence:** Lines 53–61 create a Blob URL for the downloaded CSV template, click an anchor, and remove the anchor, but never call `URL.revokeObjectURL`. The sign-in-sheet download path in the same file (lines 135–144) does schedule URL revocation after download, demonstrating the intended lifecycle pattern.
- **Impact:** Repeated template downloads retain Blob URL references for the lifetime of the document, potentially retaining memory unnecessarily. The impact is limited but avoidable.
- **Recommended remediation:** Revoke the template Blob URL after the browser has had time to start the download, using a shared tested download helper; ensure cleanup also occurs on error.
- **Verification required:** Unit test that confirms revocation is scheduled after template download and that sign-in sheet downloads retain their existing delayed cleanup.

### Bulk-user import workflow observations

- `BulkUploadModal.tsx` uses the shared `FileDrop` with a 10 MiB default cap and CSV accept hint. Its file reader has no explicit error handler or abort-on-unmount path.
- Template download creates a Blob URL without revocation (FE-UX-004); the confidential sign-in-sheet path revokes its URL after one second.
- Sign-in-sheet UI clearly warns that the PDF contains temporary passwords, is available once, expires after ten minutes, and must only be handed to the named person. The flow prefers Web Share where supported and falls back to a download if sharing is cancelled.
- Import prevalidation and row-level error retrieval are server-backed. The UI requires explicit user action to start import and distinguishes clean-only from good-rows-only modes.
- The cancel button is disabled while validation/import is active, but modal-level Escape/backdrop close behavior should be checked against the shared Modal component to ensure the operation cannot be visually dismissed while still mutating data.

### Finding count reconciliation (rolling)

As of this update, the report contains **8 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004 (3)
- Low: FE-UX-002, FE-UX-003, FE-UX-004 (3)

This is a working count, not a final risk rating. Severity may change as more context and backend/API contracts are reviewed.




## 17. Shared hooks, polling, and tenant-context review — sixth pass

### Files reviewed

- `app/src/features/notifications/hooks/useNotifications.ts`
- `app/src/features/notifications/hooks/useNotifications.test.tsx`
- `app/src/features/notifications/api/notificationsApi.ts`
- `app/src/store/slices/notificationsSlice.ts`
- `app/src/features/branding/useTenantBranding.ts`
- `app/src/features/branding/useTenantBranding.test.ts`
- `app/src/features/institution-admin/hooks/useActiveInstitutionId.ts`
- `app/src/features/institution-admin/hooks/useActiveInstitutionId.test.tsx`
- `app/src/hooks/useClickOutside.ts`
- `app/src/hooks/useDebounce.ts`
- `app/src/features/profile/hooks/useTenantAccess.ts`
- Previously reviewed support-session and profile-photo hooks were cross-referenced.

### FE-SEC-005 — Notification refresh deduplication is global rather than tenant-scoped; stale responses can repopulate shared state

- **Severity:** Medium (potential cross-tenant/user notification disclosure; requires an in-flight context switch)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/notifications/hooks/useNotifications.ts`
- **Evidence:**
  - Lines 43–49 define one global `activeTenantId`, `subscriberCount`, and `refreshInFlight` for all hook consumers.
  - Lines 51–54 return the existing `refreshInFlight` promise without checking whether it belongs to the requested tenant.
  - Lines 58–75 dispatch notification items, unread count, and approval count after the requests complete, without checking that the original tenant/user context is still active.
  - Lines 136–152 clear listeners and set `refreshInFlight = null`, but do not cancel or invalidate the underlying HTTP requests. A previous request can therefore still dispatch after cleanup; its `finally` also sets the shared in-flight reference to null.
  - Existing `useNotifications.test.tsx` covers polling, focus refresh, live events and null tenant. It does not cover tenant changes while requests are unresolved, stale responses after unmount/cleanup, or two different tenant IDs sharing the global promise.
- **Impact:** If the active tenant/account context changes while an earlier notification request is in flight, a later consumer can reuse the wrong tenant's promise, or the old response can dispatch its notifications/counts into the shared Redux slice after cleanup. This can display stale notification content or approval counts from the previous context. The backend still authorizes the API request; the defect is stale client-side state isolation.
- **Recommended remediation:** Associate every refresh promise with its tenant and authenticated principal, and invalidate a generation/request token whenever the active identity changes or the last subscriber leaves. Before every Redux dispatch, verify that the captured generation and principal are still current. Prefer aborting obsolete requests where supported.
- **Verification required:** Deferred-promise tests that switch tenant and user while list/summary/approval requests are unresolved; assert that old responses never dispatch after cleanup or identity change, and that requests for tenant B never await tenant A's promise.

### FE-UX-005 — Active institution hook can retain a previous tenant's fallback ID during a tenant-context change

- **Severity:** Low (conditional stale-context issue; dynamic in-app tenant switching path not yet confirmed)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/hooks/useActiveInstitutionId.ts`
- **Evidence:** Lines 19–21 derive the current tenant ID but initialize `onlyInstitutionId` only once from module cache. When `tenantId` changes on an already-mounted hook, the state is not synchronously keyed/reset to the new tenant. Lines 23–42 update it only after the effect runs and the new tenant's institution request resolves. The return at line 44 can therefore temporarily combine the new tenant ID with the old tenant's institution fallback.
- **Impact:** A page reacting to an in-app auth/tenant change could briefly issue requests with a new tenant ID and a stale institution ID. Server-side tenant and institution authorization must reject mismatches; no data exposure is demonstrated. If tenant changes always force a full page reload, practical reachability is reduced.
- **Recommended remediation:** Store the fallback as a tenant-keyed pair and return it only when its tenant key matches the current tenant; otherwise return empty/loading until the current tenant lookup resolves.
- **Verification required:** Add a renderHook test that changes tenantId on the same mounted hook from a one-institution tenant to a different tenant and asserts the prior institution ID is never returned for the new tenant.

### Positive hook patterns observed

- `useTenantBranding.ts` caches branding per tenant, validates custom colors against a six-digit hex pattern before applying CSS variables, removes applied CSS variables on effect cleanup, and revokes replaced logo object URLs. Tests cover cache reuse and tenant switching.
- `useClickOutside.ts` registers a pointer listener and removes it during cleanup.
- `useDebounce.ts` clears its timeout during dependency changes/unmount.
- `useSupportSession.ts` cleans up the expiry timeout and end-session listener, although its invalid-expiry edge case remains FE-UX-001.
- `useProfilePhoto.ts` uses request versioning to avoid committing a late response after explicit cache invalidation; the identity key/invalidation gap remains FE-SEC-003.
- The notification controller correctly removes its interval, focus listener and live listener on last-subscriber cleanup, but does not cancel/invalidate the in-flight data request. This distinction is the basis of FE-SEC-005.

## 18. Updated coverage status

- [x] Reviewed the shared notifications controller and its tests.
- [x] Reviewed tenant branding and active-institution hooks with their tests.
- [x] Reviewed generic click-outside and debounce hooks.
- [x] Added FE-SEC-005 (Medium) and FE-UX-005 (Low).
- [ ] Review remaining hooks and live socket lifecycle in full.
- [ ] Trace notification hook consumers and confirm actual account/tenant-switch paths.
- [ ] Review every page-level data-loading effect for stale response protection and duplicate requests.
- [ ] Continue module-by-module UI, form, design-system, accessibility and responsive review.

### Updated provisional finding count

There are now **10 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005 (4)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005 (4)

These remain provisional pending full application and backend-contract review.




## 19. Finance, community, and profile page async-flow review — seventh pass

### Pages reviewed

- `app/src/features/finance/pages/FeePaymentPortalPage.tsx` (200 lines; async account/invoice/checkout/receipt flow)
- `app/src/features/finance/pages/FeeStructureManagementPage.tsx` (555 lines; initial effect and option-loading flow sampled; remainder pending)
- `app/src/features/community/pages/CommunityPage.tsx` (535 lines; load, audience-dependent fetch, file upload/download and post flow sampled)
- `app/src/features/payroll/pages/PayrollPage.tsx` (640 lines; institution loading, institution-scoped data, preview and salary-history flows sampled)
- `app/src/features/profile/pages/ProfilePage.tsx` (316 lines; profile/photo loading and upload lifecycle sampled)
- `app/src/features/sessions/pages/SessionsPage.tsx` (326 lines; session listing and revoke workflows sampled)
- `app/src/features/dashboard/pages/DashboardPage.tsx` (49 lines; composition-only page)
- `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx` (94 lines; route shell and API flow sampled)

This pass is focused on async state transitions and API effects. It does not represent complete visual, form, or line-by-line review of these pages.

### FE-UX-006 — Payroll institution changes can commit stale institution-scoped data

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/payroll/pages/PayrollPage.tsx`
- **Evidence:** Lines 87–109 define `loadInstitutionData(id)`, fetch institution-specific salary components/templates/bank accounts, and write results into shared page state. Lines 124–126 invoke it when `institutionId` changes but do not cancel the previous request or check that the returned data still belongs to the currently selected institution. The same page's preview and salary-history callbacks also lack a request-generation guard (lines 128–155).
- **Impact:** When a user changes institution before the earlier request completes, the earlier institution's salary templates/components/bank accounts can overwrite the newer institution's data. This can display mismatched financial configuration and can lead to failed or misdirected follow-up operations. Server-side scope checks remain authoritative; no backend authorization bypass is demonstrated.
- **Recommended remediation:** Use an effect cleanup generation/active flag or request cancellation keyed by tenant, institution, role and selected staff. Clear institution-scoped state immediately when the selected institution changes. Apply the same stale-response guard to preview and salary-history requests.
- **Verification required:** Deferred-response tests that switch A→B and resolve A after B; assert only B data is rendered and that late A results cannot overwrite preview, payslip, bank-account or salary-history state.

### FE-UX-007 — Fee invoice fetch can render the previous account's invoices under the newly selected account

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/finance/pages/FeePaymentPortalPage.tsx`
- **Evidence:** Lines 54–71 define `loadInvoices`, which captures the current `accountId` but commits its response without checking whether the account selection is still the same. The account selector at lines 118 onward allows the account to change while an invoice request is in progress; it clears the current invoice state but does not invalidate the pending request.
- **Impact:** A slow response for account A can arrive after the user selects account B and repopulate the table with A's invoices while B is selected. Checkout then uses the current `accountId` together with the current `payable` invoice rows. The backend should reject mismatched account/installment pairs, but the UI state is inconsistent and can confuse payment selection.
- **Recommended remediation:** Capture the requested account ID and only commit results if it still equals the selected account; cancel obsolete requests where supported. Clear stale selection and receipt/checkout state on account change.
- **Verification required:** A deferred API test that starts A's invoice load, switches to B, resolves A late, and verifies that A's rows are not rendered or submitted for B.

### FE-PERF-001 — Community initial load can issue the same data requests twice

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/community/pages/CommunityPage.tsx`
- **Evidence:** Lines 97–108 define `load`, which fetches audiences/feed/events/consents and then initializes `audienceChoice` and `eventAudience` when empty. Those two state values are also dependencies of the `load` callback at line 116. The mount effect at line 118 depends on `load`. When the initial response sets either default, the callback identity changes and the effect invokes the complete load again.
- **Impact:** On first load with at least one audience, the page can repeat the audience, feed, events and parent-consent calls, plus moderation/hidden-comment calls for moderators. This adds avoidable latency and server load.
- **Recommended remediation:** Keep default-selection initialization out of the load callback dependency cycle (for example, derive defaults from the response or use functional state initialization guarded by current selection) while preserving user changes.
- **Verification required:** Component test asserting one initial call per endpoint when default audience values are populated, and no second full fetch after those defaults are set.

### FE-UX-008 — Profile photo response can create an unreleased object URL after page unmount

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/profile/pages/ProfilePage.tsx`
- **Evidence:** Lines 82–86 revoke the current `objectUrlRef` only during unmount. Lines 88–101 perform an asynchronous photo request and create/set a new object URL when it resolves, without checking whether the component is still mounted or whether the request has become stale. If the request resolves after the cleanup has already run, the newly created URL is not revoked by that cleanup.
- **Impact:** Navigating away while a photo request is pending can leave an object URL alive for the remainder of the page session and attempt a state update after unmount. Repeated retries/photo updates can compound the leak.
- **Recommended remediation:** Add an active/request-version guard and revoke any newly created URL when the result is stale or the component has unmounted. Ensure replacement and unmount cleanup share one lifecycle.
- **Verification required:** Deferred photo-response test that unmounts before resolution and asserts the late object URL is revoked and no state update is attempted.

### Additional observations

- The fee payment portal uses a request-key fingerprint and an in-flight ref to prevent duplicate checkout creation for the same selected installments. It also communicates that payment status is pending until a signed provider webhook is reconciled. This is a positive idempotency/UX pattern.
- The account-list effect in the fee portal uses an `active` flag on cleanup; the invoice-list callback does not use the same stale-response protection.
- The Community page protects the audience-dependent student-tag fetch and institution-type lookup with active flags, but the main `load` callback has no stale tenant/institution guard. Its attachment download helper revokes the Blob URL immediately after click; browser download lifecycle should be standardized with the delayed cleanup pattern used elsewhere.
- The Profile page validates photo MIME type and a 2 MiB size limit before upload, resets the input value to permit re-selection, and revokes the currently tracked photo URL on replacement/unmount. The late-response case remains FE-UX-008.
- The Sessions page has a single mount fetch and explicit user-triggered refresh, with no background polling by design. Its fetch callback has no unmount guard; further review is needed for navigation during a pending fetch.
- The Dashboard page is a composition layer; its data fetching is delegated to role-specific child components and those remain to be audited individually.
- The Payroll page contains sensitive salary, bank-account, payslip and payroll-run data. Its institution scoping and stale-response behavior are priority review areas.
- The Fee Structure Management page is 555 lines and has multiple institution, policy, fee-head, structure and installment state groups. Full form validation, state reset and responsive review remains pending.

## 20. Updated coverage status

- [x] Sampled the major async data flows in fee payments, payroll, community and profile pages.
- [x] Reviewed the session-management page's initial load and device-revocation pattern.
- [x] Added FE-UX-006, FE-UX-007, FE-PERF-001 and FE-UX-008.
- [ ] Complete the full 555-line fee-structure form and 640-line payroll workflow review.
- [ ] Review every page-level fetch effect for request cancellation, tenant/institution scoping and stale-response protection.
- [ ] Review all other modules' forms, tables, responsive behavior and keyboard/focus flows.

### Updated provisional finding count

There are now **14 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007 (6)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008 (6)

The risk count remains provisional and may change after remaining module and API-contract review.




## 21. Design-system and global styling review — eighth pass

### Design-system inventory

Recursive tree inventory for `app/src/design-system/`:

- **58 files** total.
- **423 lines / 15,448 bytes** in `tokens.css`.
- **4,885 lines / 229,376 bytes** in `components.css`.
- Core components present include Button, Modal, DataTable, TextField, SelectField, Tabs, Pagination, ConfirmDialog, Toast, ActionMenu, StatusBadge, DateField, PhoneField, Skeleton and shared form validation.
- The `main.css` entry imports the design-system stylesheet into the components layer and retains Tailwind base/components/utilities.
- The repository has **18 CSS/SCSS files** under `app/src/`.

### Source specification used for comparison

The uploaded `EDU360_V4.0_09_Master_Design_System.html` identifies itself as Stillwater v2.1, updated 29 Oct 2026, with product baseline V3.3. It specifies:
- A single primitive → semantic → component token system.
- One spacing, radius, control-height and breakpoint scale.
- Breakpoints: sm ≤640 px; md 641–1024 px; lg 1025–1279 px; xl ≥1280 px.
- 44 px minimum touch target and 40 px compact desktop control target.
- WCAG 2.2 AA target, including 4.5:1 normal text contrast and 3:1 control/focus boundaries.
- The design system itself explicitly says it does not certify accessibility of the rendered product or prove production readiness.
- It records that Google Fonts are used in the reference document only and that the product must self-host fonts for privacy/CSP reasons (V4-F-16).
- Its changelog says the dark theme remains proposed / decision required.

### FE-SEC-007 — Production frontend loads fonts from Google Fonts rather than self-hosting

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/index.html`
- **Evidence:** Lines 13–24 preconnect to `fonts.googleapis.com` and `fonts.gstatic.com`, preload a Google Fonts stylesheet and load the stylesheet asynchronously. Lines 26–30 repeat the external stylesheet for no-JavaScript clients. The design-system source at its changelog line 1035 explicitly says the product must self-host fonts for privacy and Content-Security-Policy reasons (finding V4-F-16).
- **Impact:** Every client that needs the specified fonts makes third-party requests, disclosing client network metadata to Google and creating an external availability/CSP dependency in the critical rendering path. This conflicts with the supplied design-system production requirement.
- **Recommended remediation:** Self-host the required WOFF2 font subsets/weights under the application origin, define `@font-face` with `font-display: swap`, preload only the critical Latin subset/weights, and remove external preconnect/preload/stylesheet links. Ensure Indic subsets load only when required.
- **Verification required:** Production network trace shows no Google Fonts requests; CSP does not need `fonts.googleapis.com` or `fonts.gstatic.com`; verify fallback/Indic glyph coverage and compare LCP/font swap behavior.

### FE-UX-009 — Token aliases are duplicated and the content width diverges from the supplied design-system specification

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/design-system/tokens.css`
- **Evidence:**
  - In the base `:root` block, `--color-border` is declared at lines 74 and 147 with different expressions, so the latter overrides the former.
  - `--color-text-secondary` is declared twice in the same base block at lines 76 and 149 with the same value.
  - `--content-max` is 1440 px at line 225, while the supplied Master Design System defines 1280 px at its token block line 113.
- **Impact:** Duplicate aliases obscure the canonical token source and make later edits harder to reason about. The content-width divergence can cause wider desktop layouts than the product design reference intends. No runtime defect has been demonstrated solely from these declarations.
- **Recommended remediation:** Remove duplicate base declarations, retain a single canonical alias per semantic token, and reconcile the 1280/1440 content-width difference with an explicit product decision before changing the value.
- **Verification required:** CSS custom-property audit confirms one base declaration per token; screenshot/layout comparison at 1280, 1440 and 1920 px confirms the approved maximum content width.

### Component quality observations

- `Button.tsx` centralizes variants/sizes and explicitly maps literal class names, avoiding Tailwind class purging of dynamic variants.
- `Modal.tsx` implements dialog semantics, an Escape handler, a Tab focus loop, initial focus and focus restoration. Automated tests exist; nested-modal, hidden/disabled focusable controls, screen-reader announcements and browser-level focus behavior still need manual validation.
- `TextField.tsx` associates labels, hint/error descriptions and `aria-invalid`; it provides a consistent validation hook.
- `SelectField.tsx` provides the same label/hint/error pattern and supports single-option auto-selection. Its synthetic change event behavior needs a targeted compatibility test with controlled and uncontrolled callers.
- `Tabs.tsx` supports tablist semantics and arrow/Home/End keyboard movement, and uses ResizeObserver to manage horizontal overflow. It needs tests for disabled tabs, zero tabs, tab panels and focus visibility.
- `DataTable.tsx` supports loading skeletons, pagination, mobile card presentation, and a scrollable table region. The CSS hides the table at ≤640 px when mobile cards are active, so its `aria-hidden` does not leave the hidden table's controls in the tab order at that breakpoint. Row-details mode is Enter-key-only and should be reviewed for Space activation/semantics.
- `Pagination.tsx` exposes a labelled navigation landmark, rows-per-page control and disabled navigation state.
- `Toast.tsx` owns timers and cleanup; its full announcement and pause/resume behavior still requires screen-reader testing.
- `ConfirmDialog.tsx` composes the shared Modal and disables confirmation/cancel actions while busy.
- `ActionMenu.tsx` closes on outside click/Escape and supports arrow-key movement. Full Home/End and focus-after-selection behavior still need verification.
- Several application pages combine design-system components with raw Tailwind color utilities (for example, indigo/slate classes in Community and FeePaymentPortal pages) and local inline styles. This is a visible design-system adoption gap; the number of affected screens and contrast consequences remain to be quantified.

### Product decision mismatch to resolve

The supplied design-system changelog describes dark theme as proposed / decision required, while `app/index.html` lines 33–43 and `app/src/lib/theme.ts` automatically select dark mode for users whose OS preference is dark and expose a user toggle. This is recorded as a governance mismatch, not a confirmed defect: the product owner decision and any later approval record must be checked before recommending removal or retention.

## 22. Updated coverage status

- [x] Enumerated all 58 design-system files and 18 application stylesheet files.
- [x] Compared token foundations and breakpoints against the supplied Master Design System.
- [x] Reviewed core Button, Modal, DataTable, TextField, SelectField, Tabs, Pagination, ConfirmDialog, Toast and ActionMenu implementations.
- [x] Added FE-SEC-007 (Medium) and FE-UX-009 (Low).
- [ ] Review all 58 design-system files, including every component/test and the full 4,885-line stylesheet.
- [ ] Quantify Tailwind/raw-color/inline-style usage across all pages and reconcile against Stillwater tokens.
- [ ] Run contrast calculations on actual application CSS combinations and inspect representative rendered states.
- [ ] Complete keyboard, screen-reader, zoom/reflow and responsive testing across all routes.
- [ ] Resolve the product decision for dark theme and 1280/1440 content width.

### Updated provisional finding count

There are now **16 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007 (7)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009 (7)

These are provisional and do not represent a final risk register.




## 23. Route tree and application-shell review — ninth pass

### Route inventory

- `app/src/routes/Routes.tsx`: 400 lines.
- **127 route declarations** (including root, wildcard and public verification routes); no duplicate path strings found in the route declaration scan.
- **107 lazy-loaded page/component imports**.
- **90 tenant `ActionGate` occurrences** and **15 platform page-gate occurrences** in the route tree.
- Route wrappers reviewed: `PrivateRoute`, `PublicRoute`, `TenantUserRoute`, `PlatformConsoleRoute`, `PlatformOwnerRoute`, `ActionGate`, `UniversityAdminRoute`, and `LazyRouteView`.
- `tenantRouteActions.ts` centralizes route-to-action mappings. Sensitive support-session exclusions are explicit for staff check-in/selfie, ID cards, certificates, grievances and disciplinary routes.
- `RouteErrorBoundary` is mounted around lazy route views, and page chunks use an `AppLoader` Suspense fallback.
- The root route sends platform identities to a role-specific platform landing path and tenant identities to the dashboard. The route comments document that tenant-side university-admin identity is not yet represented in the auth response.

### Authorization observations

- Client route gates are correctly documented as presentation controls; API endpoint authorization must remain authoritative.
- The public certificate verification route is intentionally outside the authenticated route wrappers.
- The platform console entry gate checks the platform role; individual pages additionally use platform action gates.
- Student/guardian route restrictions are applied through `UniversityAdminRoute`, with explicit portal/payment paths. Other tenant routes rely on action gates and tenant-specific service authorization.
- The route tree contains a small number of personal routes (profile, sessions, dashboard, password change) that do not use feature action gates; this is expected for self-service, but their APIs must enforce ownership.
- A route declaration scan is not a complete permission proof. Each route's allowed-action set still needs to be compared with the authoritative V4.0 role/action workbook and backend permission evaluator.

### App shell review

- `app/src/layout/AppLayout.tsx`: 687 lines, 14 `useEffect` calls, 2 `useCallback` calls, 3 window listeners, 2 document listeners, 2 observer usages and 1 timeout occurrence in the source scan.
- The shell has cleanup for resize/scroll listeners, ResizeObserver, the mobile drawer key handler, user-menu outside-click listener and logo animation timeout.
- It stores sidebar state and pinned navigation in browser storage, and applies navigation filtering from permission state.
- Mobile navigation auto-hides/reveals based on scroll direction; the implementation uses requestAnimationFrame and resets its scroll state on path change.
- The navigation observer and scroll restoration logic are non-trivial and require browser-level tests at 320/360/640/768/1024/1280 px and keyboard focus checks.
- Some effects intentionally update state in response to route changes or viewport changes; the CI lint warning inventory must distinguish safe derived-state patterns from avoidable render/effect cycles.
- No additional confirmed finding is assigned from the route/shell inventory alone.

## 24. Updated coverage status

- [x] Counted route declarations, lazy imports, tenant action gates and platform page gates.
- [x] Checked route path strings for duplicates.
- [x] Reviewed all route guard implementations and central tenant route-action map.
- [x] Counted and sampled AppLayout effects/listeners/observers and cleanup paths.
- [ ] Compare all route action sets against the authoritative role/action workbook and backend authorization.
- [ ] Test route behavior for all user types, platform roles, custom roles, step-in and support sessions.
- [ ] Browser-test shell behavior and responsive navigation at every design-system breakpoint.
- [ ] Continue page-level review for all remaining route targets.



## 25. Academic attendance and admissions workflow review — tenth pass

### Pages reviewed in this slice

- `AttendanceRegisterPage.tsx` — 490 lines; institution/section/class/slot/roster loading and attendance submission sampled.
- `AttendanceCorrectionRequestPage.tsx` — 141 lines; institution, section/group, submitted register and correction request flows reviewed.
- `AttendanceBulkUploadPage.tsx` — 114 lines; template download, CSV validation and apply flow reviewed.
- `MarksEntrySheetPage.tsx` — 78 lines; wrapper/composition reviewed; delegated page implementation remains pending.
- `TimetableGridPage.tsx` — 5 lines; route wrapper reviewed; delegated grid view remains pending.
- `ExamSchedulePage.tsx` — 344 lines; institution-scoped data loading, cycle and schedule flows sampled.
- `AdmissionCyclesPage.tsx` — 345 lines; load, institution-dependent targets and cycle creation sampled.
- `ApplicationScrutinyPage.tsx` — 33 lines; full compressed component reviewed.

### FE-UX-010 — Attendance register can commit stale roster/slot data after scope changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/AttendanceRegisterPage.tsx`
- **Evidence:** The sections/classes fetch at lines 93–112 has no active/request-generation guard. The timetable slots fetch at lines 122–142 has no active guard and depends on `slotId` even though the request does not use it. The roster request at lines 144–168 commits students and resets marks after awaiting the API without checking that tenant, institution, section and date still match the request's captured scope.
- **Impact:** If the user changes institution, section or date while requests are pending, older responses can overwrite the currently selected scope's classes, slots or roster. In an attendance-entry screen, a stale roster is especially risky because the user may mark the wrong students while the visible selectors describe another scope. Server validation remains required; no server authorization bypass is demonstrated.
- **Recommended remediation:** Add request-generation or AbortController handling keyed by tenant/institution/section/date/session kind. Clear the roster and marks immediately when scope changes, and only commit a response if its key still matches the current scope.
- **Verification required:** Deferred-response tests that change institution, section and date before resolving earlier requests; assert stale rows/slots/marks are discarded.

### FE-PERF-002 — Attendance timetable slots refetch whenever the selected slot changes

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/AttendanceRegisterPage.tsx`
- **Evidence:** The timetable slots effect at lines 122–142 includes `slotId` in its dependency list, but `slotId` is used only to decide whether to select the first returned slot; it is not part of the request parameters. Selecting a different slot therefore triggers the effect and repeats the same timetable-slots request.
- **Impact:** Each slot selection can cause an unnecessary identical API request and re-render. The effect also repeats once when it initializes the first slot.
- **Recommended remediation:** Remove the selected slot from the fetch effect's dependencies; initialize the default selection in a separate guarded state transition or derive it from the returned slots.
- **Verification required:** A component test that changes slot selection several times and asserts only one slots request for a given tenant/institution/section/date.

### FE-UX-011 — Attendance CSV upload reads unbounded files into memory and lacks an accept hint

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/AttendanceBulkUploadPage.tsx`
- **Evidence:** The file input at lines 96–100 uses `TextField type="file"` without an `accept` restriction or a file-size check, then calls `file.text()` and stores the entire content in React state. This differs from shared `FileDrop`, which has a default 10 MiB cap.
- **Impact:** Users can select an unrelated or very large file and cause unnecessary browser memory use before server-side validation. This is a usability/resilience issue; server-side validation remains mandatory.
- **Recommended remediation:** Restrict the picker to CSV, enforce a documented client-side maximum size before reading, show a clear rejection message and retain server-side content validation.
- **Verification required:** Tests for unsupported file types, oversized files, empty files and valid CSV; assert oversized files are not read or submitted.

### FE-UX-012 — Attendance correction form initializes its date using UTC rather than local calendar date

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/AttendanceCorrectionRequestPage.tsx`
- **Evidence:** Line 34 initializes `date` with `new Date().toISOString().slice(0, 10)`, which uses the UTC calendar date. The attendance register page uses local year/month/day components at line 56.
- **Impact:** For users east of UTC (including India), between local midnight and UTC midnight rollover, the default correction date can be one calendar day behind the user's local date.
- **Recommended remediation:** Use a shared local-date helper consistently for date-only form defaults. Do not convert date-only values through UTC ISO strings.
- **Verification required:** Fake-clock tests around local midnight in an Asia/Kolkata timezone and a UTC-negative timezone.

### FE-UX-013 — Application scrutiny retains the previous institution's applicant queue after institution selection changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/admissions/pages/ApplicationScrutinyPage.tsx`
- **Evidence:** Line 30 changes `institutionId` through the SelectField but does not clear `rows`, `notes` or `feeReferences`. The queue is fetched only when the explicit Load applications button calls `load()`. Until the user loads the new institution, the previous institution's applicant rows remain visible under the newly selected institution control. The component has no stale-request guard in `load()` (line 24).
- **Impact:** Reviewers can confuse the visible applicant queue with the newly selected institution and may attempt to verify/reject an applicant from the previous scope. Backend tenant/institution authorization must reject mismatches; the UI should not present stale records as if they belong to the selected scope.
- **Recommended remediation:** Clear the queue and institution-scoped draft state immediately when institution changes; show a clear "not loaded for this institution" state. Capture institution ID on load and discard results if selection changes before response.
- **Verification required:** Component test that loads institution A, switches to B, confirms A's rows disappear immediately, and resolves A's pending request after B is selected to prove it cannot repopulate the queue.

### Additional observations

- `AttendanceCorrectionRequestPage` uses active flags for institution, section/group and submitted-register requests, which protects against stale responses. It preserves submitted attendance until an independent correction is approved, as described in the user-facing workflow.
- `AttendanceBulkUploadPage` validates the whole file before apply and does not apply when row errors exist; pending approval is shown separately. Its template download revokes the Blob URL immediately after click, so browser download lifecycle should use the shared delayed-revocation helper.
- `ExamSchedulePage` uses `Promise.allSettled` and an active flag for the main institution-scoped lookup group, a positive resilience pattern. However, its separate `loadCycles` and `loadSchedules` callbacks write results without checking that the institution/cycle is still current; this remains queued for follow-up.
- `AdmissionCyclesPage` resets institution-dependent sessions/programs/classes and uses an active flag for the target lookups. The initial cycles list is tenant-wide and currently has no request-generation guard.
- `ApplicationScrutinyPage` is compressed into long one-line declarations/handlers, making its state transitions, error handling and action wiring harder to review and maintain. This is a readability/maintainability issue in addition to FE-UX-013.
- `MarksEntrySheetPage` and `TimetableGridPage` are small wrappers; their imported implementation modules must be reviewed rather than treating the wrappers as the full screen.

## 26. Updated coverage status

- [x] Reviewed academic attendance register, correction request and bulk upload page flows.
- [x] Reviewed exam scheduling and admission-cycle data loading patterns.
- [x] Reviewed application scrutiny's full component and institution-selection behavior.
- [x] Added FE-UX-010, FE-PERF-002, FE-UX-011, FE-UX-012 and FE-UX-013.
- [ ] Review delegated marks-entry and timetable-grid implementations in full.
- [ ] Review remaining academic pages (daily attendance, oversight, shortage, medical exemptions, report cards, results, student correction, assignments, homework, hall tickets).
- [ ] Review all admissions pages and applicant upload/download components.
- [ ] Verify academic and admissions route action codes against role matrix and API contracts.

### Updated provisional finding count

There are now **21 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013 (9)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012 (10)

All findings remain provisional pending full codebase and server-contract review.




## 27. Student directory, student detail, guardian and user-provisioning review — eleventh pass

### Files reviewed

- `app/src/features/students/pages/StudentDirectoryPage.tsx` (470 lines; directory filters, CSV/PDF export and student detail data loading sampled)
- `app/src/features/students/pages/StudentDirectoryPage.test.tsx` (130 lines; directory/profile/guardian/notes/attendance/results test cases)
- `app/src/features/students/components/AddStudentModal.tsx` (214 lines)
- `app/src/features/students/components/GuardianManagerModal.tsx` (171 lines)
- `app/src/features/user-management/components/details/GuardianManagementPanel.tsx` (439 lines)
- `app/src/features/user-management/components/details/GuardianManagementPanel.test.tsx` (37 lines; one focused validation test)
- `app/src/features/user-management/components/details/StudentStatusPanel.tsx` (146 lines)
- `app/src/features/user-management/pages/UserManagementPages.tsx` (1,036 lines; user-list and user-detail async flows sampled)
- `app/src/features/user-management/components/users/CreateStudentModal.tsx` (327 lines)
- `app/src/features/user-management/components/users/CreateStudentModal.test.tsx` (114 lines)
- `app/src/features/user-management/components/users/CreatedCredentialsModal.tsx` (158 lines)

### FE-SEC-008 — Student CSV export is vulnerable to spreadsheet formula injection

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/students/pages/StudentDirectoryPage.tsx`
- **Evidence:** Lines 35–42 export student-controlled values from student code, admission number, full name, roll number and status into a CSV. Values are quoted and embedded double quotes are escaped, but leading formula characters such as `=`, `+`, `-` or `@` are not neutralized.
- **Impact:** If an exported field begins with a spreadsheet formula, spreadsheet software may evaluate it when a staff member opens the CSV. This is a stored-data-to-export risk (CSV injection); quoting a field alone is not a reliable mitigation.
- **Recommended remediation:** Apply a CSV-safe formula neutralization policy to every untrusted text cell before quoting/escaping (including leading whitespace/control characters followed by formula markers). Keep the CSV quoting logic separate from the formula-safety function and document compatibility trade-offs for spreadsheet software.
- **Verification required:** Tests for values beginning with each formula marker, whitespace/control prefixes, quotes, commas, CR/LF, and normal Unicode names. Confirm the exported file opens as literal text in supported spreadsheet applications.

### FE-UX-014 — Student detail and guardian requests can commit data from a previous student after route-param changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/students/pages/StudentDirectoryPage.tsx`, `app/src/features/user-management/components/details/GuardianManagementPanel.tsx`
- **Evidence:**
  - Student detail page lines 243–248 fetch profile, guardian links/preferences and legal holds when `studentId` changes, but do not clear the previous profile first, use an active flag, or check the captured student ID before committing results.
  - Notes fetch at lines 249–252 also commits without a stale-request guard.
  - `GuardianManagementPanel.tsx` lines 61–81 fetch guardian links for `studentId` and writes them to component state without checking whether the student ID still matches after the request resolves.
  - Existing StudentDirectoryPage tests mount a single student ID and do not change the route parameter while requests are pending. GuardianManagementPanel tests do not exercise student changes or stale responses.
- **Impact:** Navigating directly from student A to student B while the same route component remains mounted can allow A's delayed profile/guardian/hold/note response to overwrite B's state. Sensitive student and guardian information can therefore be displayed under the wrong record URL, and subsequent UI actions may use a mismatched student context.
- **Recommended remediation:** Clear record-specific state synchronously when the student ID changes; use a request generation or active flag for each request group; capture and verify tenant/student identity before every state commit. Consider aborting obsolete requests.
- **Verification required:** Deferred-promise tests for A→B navigation where A resolves last for profile, guardians, preferences, holds and notes; assert only B's data remains visible and actions use B's IDs.

### Additional observations

- The student directory uses cursor-based pagination and sends selected filters to the API. Its list loader does not currently use a request-generation guard for rapid repeated filter submissions; this remains queued for review.
- CSV export correctly limits columns to a documented allowlist and excludes internal record IDs. PDF export inserts values into HTML text cells after escaping ampersands and less-than signs; no raw HTML sink is confirmed in the reviewed print export.
- CSV and some other download paths revoke object URLs immediately after triggering the click; this is part of the inconsistent download lifecycle already tracked under FE-UX-004.
- Student detail tabs are conditionally shown based on tenant actions, and notes API calls are skipped when the user lacks note permission. Existing tests verify this positive UI permission behavior.
- `UserManagementPages.tsx` uses a latest-user-ID ref to discard stale user-detail responses when the route user ID changes. This is a positive pattern that should be reused in student detail and guardian panels.
- The temporary-password reset dialog in `UserManagementPages.tsx` clears its local password state on close and explicitly tells the operator it is no longer available. The page also resets temporary-password state when the user ID changes.
- `CreateStudentModal.tsx` uses an active flag for institution-list loading but its institution-specific section/session option loader does not cancel or generation-check concurrent requests. This is queued for follow-up; form submission is gated by `optionsLoadedFor` matching the selected institution.
- `CreatedCredentialsModal.tsx` writes temporary passwords to the clipboard and reports "Copied" without awaiting or handling clipboard rejection; it also creates a timeout without cleanup. This is a small feedback/lifecycle issue and remains queued for follow-up.
- The current GuardianManagementPanel test file contains only a focused mobile-number validation test; link, change request, decision review, failure recovery and student-switch behavior are not covered by that test file.

## 28. Updated coverage status

- [x] Reviewed student directory exports, profile/guardian/hold/note loading and associated tests.
- [x] Reviewed guardian management panel and its focused validation test.
- [x] Reviewed user list/detail async guards and temporary-password dialog lifecycle.
- [x] Added FE-SEC-008 (Medium) and FE-UX-014 (Medium).
- [ ] Add regression coverage for student route-param changes and guardian panel student switches.
- [ ] Add CSV formula-injection tests and review other CSV/XLSX export paths.
- [ ] Complete the long user-management page and all modals/panels line by line.
- [ ] Review create-student option loading races and credentials-modal clipboard/timer behavior.
- [ ] Continue through remaining student, guardian and role-management modules.

### Updated provisional finding count

There are now **23 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014 (11)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012 (10)

The count is provisional; duplicate/root-cause consolidation will be done during final reconciliation.




## 29. Institution role administration and platform tenant governance review — twelfth pass

### Files reviewed

- `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx` (196 lines)
- `app/src/features/institution-admin/components/roles/RolePermissionsModal.tsx` (110 lines)
- `app/src/features/institution-admin/components/roles/RolldownOverrideModal.tsx` (191 lines)
- `app/src/features/platform/components/roles/RoleEditorModal.tsx` (207 lines)
- `app/src/features/platform/components/roles/StepInModal.tsx` (66 lines)
- `app/src/features/platform/components/tenants/TenantDataProtectionModal.tsx` (495 lines; initial data loading and request handlers reviewed)
- `app/src/features/platform/components/tenants/TenantSettingsModal.tsx` (178 lines; structure/controlled state reviewed)
- `app/src/features/platform/components/tenants/TenantBrandingModal.tsx` (190 lines; load/upload/save lifecycle reviewed)

### FE-SEC-010 — Tenant data-protection modal can commit a previous tenant's export/retention/deletion data after tenant changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/components/tenants/TenantDataProtectionModal.tsx`
- **Evidence:** Lines 65–92 run asynchronous export, retention and deletion-history requests when the modal, tab or tenant changes. None of the promise handlers checks that the modal is still open or that the captured `tenantId` and `activeTab` remain current before writing to component state. The deletion-history endpoint returns a list that the component filters client-side at line 88, so an old tenant request can set that old tenant's filtered records after the selected tenant changes.
- **Impact:** If an operator changes the selected tenant or tab while a request is pending, export history, retention policies or deletion requests from the previous tenant can be rendered under the new tenant context. These are sensitive governance and data-protection records. This is a stale client-state isolation issue; backend access control must still restrict each endpoint.
- **Recommended remediation:** Use a request generation keyed by tenant ID, active tab and modal-open state; clear tenant-scoped state immediately on tenant change; ignore late responses and loading/error state from stale generations. Prefer server-side tenant scoping for deletion history instead of fetching a global list and filtering only in the browser.
- **Verification required:** Deferred-promise tests switching tenant A→B and tab export→deletion while requests are pending; assert no A data is visible after B is selected and no state update occurs after close.

### Positive role and governance patterns

- `CreateCustomRoleModal.tsx` filters copied template actions against the current user's held actions before adding them to a new custom role. The explanatory note tells the operator which actions were excluded.
- `RolePermissionsModal.tsx` uses an active flag when the selected role changes, resets state before loading, and differentiates custom-role edits from standard-role edits. It also requires explicit confirmation for saving/resetting standard-role permissions and reports holder counts.
- `RolldownOverrideModal.tsx` requires an active role and a 5–500 character rationale before creating an override; it resets the form on close.
- `StepInModal.tsx` requires a rationale of at least five characters, describes the 30-minute duration and audit recording, and disables cancellation while the action is in flight.
- `TenantBrandingModal.tsx` validates logo MIME type and a 512 KiB size limit, validates six-digit hex colors, and documents that the server rechecks actual file content and refuses unsafe SVGs. It revokes replaced logo object URLs.
- `TenantSettingsModal.tsx` uses controlled inputs and explicit save actions; its complete role/tenant state transitions and accessibility still need review.
- `TenantDataProtectionModal.tsx` requires exact tenant-name confirmation for deletion request submission and exposes the optional retention-waiver rationale. The backend must independently enforce the Product Owner / DPO separation-of-duties workflow; UI role gating is not sufficient.
- `RolePermissionsModal` and `CreateCustomRoleModal` still require a complete comparison against the authoritative permission workbook and server permission evaluator. Frontend filtering is a usability guard, not the authorization boundary.

### Additional review queue

- The tenant branding loader can still finish after the modal closes or tenant changes; although logo URLs are revoked when replaced, request cancellation/stale identity checks should be added to avoid setting state or creating object URLs for an obsolete tenant.
- The tenant data-protection modal's `listDeletionRequests()` call is filtered client-side. Confirm the server's response scope and platform role requirements; do not treat this UI filter as data isolation.
- The platform RoleEditorModal has no local async effect; verify that the parent supplies a current role record and that save actions are protected by the platform action service.
- The RolePermissionsModal's effect has an active guard, but role changes during a pending save and closing during save need dedicated interaction tests.

## 30. Updated coverage status

- [x] Reviewed custom role creation, permission editing, role roll-down override and platform step-in modals.
- [x] Reviewed tenant data-protection modal loading and deletion confirmation flow.
- [x] Reviewed tenant settings and branding modal structure, validation and upload lifecycle.
- [x] Added FE-SEC-010 (Medium).
- [ ] Review remaining platform role, tenant and data-protection screens and their parent components.
- [ ] Verify server-side deletion/export/retention response scoping and separation of duties.
- [ ] Test role editor, role permissions, step-in and custom role flows against all platform and tenant role types.
- [ ] Complete the 495-line tenant data-protection modal review, including every tab and confirm action.

### Updated provisional finding count

There are now **24 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010 (12)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012 (10)

The count remains provisional and will be deduplicated after the full role, tenant and platform review.




## 31. Platform console data views — thirteenth pass

### Pages reviewed

- `TenantsView.tsx` — 1,295 lines; menu lifecycle, initial tenant/plan loading, activation-payment and readiness effects sampled.
- `PlatformUsersView.tsx` — 469 lines; user/role list and mutation flows sampled.
- `RolesView.tsx` — 323 lines; role list loading and mutation flow sampled.
- `InvoicesView.tsx` — 1,262 lines; invoice detail, invoice-line and tenant-admin loading; list request-generation handling reviewed.
- `TicketsView.tsx` — 865 lines; ticket comments, list loading, support grant listener and reply flow sampled.
- `DataProtectionWorkspaceView.tsx` — 394 lines; export/deletion/retention queue refresh and DPO delegation flow sampled.
- `AuditLogView.tsx` — 356 lines; filters, tenant/actor lookups, audit event query and export flow sampled.
- `ReportsView.tsx` — 1,268 lines; report-code loading and CSV/PDF export flow sampled.

### FE-UX-015 — Switching platform report tabs can allow an older report response to overwrite the current report

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/components/reports/ReportsView.tsx`
- **Evidence:** Lines 41–90 define `loadReport(code)`, which awaits the report and supporting tenant/invoice/ticket requests and commits each result without checking whether `code` is still the selected report code. Lines 92–94 call it whenever `reportCode` changes, but the effect has no cleanup or request-generation guard.
- **Impact:** If an operator switches report tabs while an earlier request is pending, the older report can finish last and replace the currently selected report. The visible tab/filter context can then disagree with the displayed report and exported CSV/PDF.
- **Recommended remediation:** Add a monotonically increasing request ID or active flag per report code; commit the report and supporting data only when the captured code remains current. Abort obsolete requests where supported.
- **Verification required:** Deferred-promise test switching report A→B and resolving A last; assert B remains visible and both export actions use B's report code.

### FE-UX-016 — Audit-log actor dropdown can be overwritten by a stale tenant-filter response

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/components/observability/AuditLogView.tsx`
- **Evidence:** Lines 106–114 define `loadActors()`, which captures the current draft tenant filter and commits actor rows without checking that the tenant filter is still the same. Lines 116–121 call it when `draftFilters.tenantId` changes, but the effect has no active flag/request generation.
- **Impact:** When the operator changes tenant filters quickly, a slower actor response for the previous tenant can overwrite the current tenant's actor dropdown. This is a filter correctness issue; the audit event endpoint still enforces its own access rules.
- **Recommended remediation:** Capture the tenant ID and discard results if it no longer matches; clear actors while the new tenant's list loads.
- **Verification required:** Deferred-response test changing tenant A→B and resolving A last; assert only B actors appear.

### Positive platform-console patterns

- `InvoicesView.tsx` uses a request-ID ref in its main list loader and an active flag for invoice detail subrequests, preventing stale list/detail commits.
- `TicketsView.tsx` resets comments/reply state when ticket ID changes and uses a cancellation flag to ignore old comment responses.
- `TenantsView.tsx` uses cancellation flags for activation payment/readiness requests when the selected tenant/dialog changes.
- `AuditLogView.tsx` uses an active flag for the main paginated audit event request and for actor-name lookup; the remaining actor dropdown loader is the narrower FE-UX-016 gap.
- `AuditLogView.tsx` caps export result size through server response handling and displays a specific message for HTTP 413. Its export Blob URL is revoked immediately after click; use the shared delayed-revocation helper.
- `ReportsView.tsx` revokes CSV and PDF Blob URLs after download, but immediately; browser download lifecycle should be standardized and cross-browser tested.
- `DataProtectionWorkspaceView.tsx` loads global platform queues in parallel and gates review/delegation actions by platform permission helpers. Its refresh/delegate-candidate effects still need unmount/stale-request protection.
- `PlatformUsersView.tsx` and `RolesView.tsx` use shared service functions and explicit permission-aware actions. Full row-level permission and form validation review remains pending.
- `TenantsView.tsx` uses an accessible custom row menu with outside-click and keyboard behavior and repositions it on resize/scroll; the full keyboard focus/escape path needs browser testing.
- The platform invoice list uses a request-generation guard, a positive pattern to replicate in ReportsView and other data-heavy screens.

### Additional risk/coverage notes

- The platform console contains very large view modules (Tenants 1,295 lines; Invoices 1,262; Reports 1,268; Tickets 865). Their complete component-boundary, hook, form, responsive and keyboard audits remain pending.
- Audit-log `requestFilters` converts date-only filters to ISO timestamps; the intended timezone semantics for inclusive end dates need product/API confirmation to avoid excluding events on the selected end date.
- The platform data-protection tenant modal still calls the deletion-history list and filters in the browser (FE-SEC-010); verify the endpoint is appropriately scoped server-side.
- No new confirmed server authorization defect is assigned from these frontend view samples.

## 32. Updated coverage status

- [x] Sampled all major platform console view modules listed above.
- [x] Reviewed stale-response handling in invoice, ticket, tenant activation and audit event flows.
- [x] Added FE-UX-015 (Medium) and FE-UX-016 (Low).
- [ ] Complete all 1,295-line TenantsView, 1,262-line InvoicesView and ReportsView, and 865-line TicketsView audits.
- [ ] Inspect all platform view tests, forms, modal interactions, permission gates and responsive states.
- [ ] Verify tenant data-protection list endpoints are server-scoped and test cross-tenant isolation.
- [ ] Review platform API services and error/loading states across every page.

### Updated provisional finding count

There are now **26 provisional findings**:
- High: FE-SEC-001, FE-SEC-002 (2)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015 (13)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016 (11)

This is a rolling count and will be deduplicated in the final risk register.




## 33. Staff check-in, camera/location capture and geospatial settings review — fourteenth pass

### Files reviewed

- `app/src/features/staff-checkin/pages/StaffCheckInPage.tsx` (498 lines; consent, camera, geolocation, capture, upload and submit flow sampled)
- `app/src/features/staff-checkin/pages/StaffCheckInReviewPage.tsx` (462 lines; inbox, reviewed history, selfie preview and decision flow sampled)
- `app/src/features/staff-checkin/pages/CheckInLocationSettingsPage.tsx` (420 lines; campus location, map search, configuration and retention settings sampled)
- `app/src/features/staff-checkin/components/LocationMap.tsx` (78 lines)
- `app/src/features/staff-checkin/lib/deviceCapture.ts` (149 lines)
- `app/src/features/staff-checkin/lib/mapProvider.ts` (55 lines)
- `app/src/features/staff-checkin/lib/checkInPresentation.ts` (213 lines)
- `app/src/features/staff-checkin/StaffCheckIn.css` (285 lines)
- Test files inventoried: `CheckInLocationSettingsPage.test.tsx`, `StaffCheckInPage.test.tsx`, `StaffCheckInReviewPage.test.tsx`, `mapProvider.test.ts`.

### FE-SEC-011 — Camera stream can remain active if getUserMedia resolves after page unmount

- **Severity:** High
- **Status:** Open; no remediation applied
- **File:** `app/src/features/staff-checkin/pages/StaffCheckInPage.tsx`
- **Evidence:** Lines 205–211 define `stopCamera` and register it as the page-unmount cleanup. Lines 237–250 call `openCamera()` asynchronously and assign its result to `streamRef.current` only after the permission/device promise resolves. If the user navigates away while the browser camera permission prompt or device initialization is pending, unmount cleanup runs while `streamRef.current` is still null. The promise can then resolve after unmount and assign a live stream with no remaining cleanup.
- **Impact:** The camera track can remain active after the user leaves the check-in page, keeping the device camera in use and its browser privacy indicator active. The user has no visible page control to stop the late stream.
- **Recommended remediation:** Track a mounted/capture-generation flag. After `openCamera()` resolves, immediately stop the returned stream if the component is no longer mounted or the capture attempt has been cancelled; otherwise assign it to the ref. Also stop any stream created by a superseded attempt. Do not rely only on unmount cleanup of the ref.
- **Verification required:** Test with a deferred `openCamera()` promise: unmount before resolving, resolve with a fake MediaStream, and assert every track's `stop()` is called and no post-unmount state update occurs.

### FE-UX-017 — Staff check-in data loaders do not consistently discard stale tenant/institution responses

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `StaffCheckInPage.tsx`, `StaffCheckInReviewPage.tsx`, `CheckInLocationSettingsPage.tsx`
- **Evidence:**
  - `StaffCheckInPage.tsx` lines 142–188 load own check-in history and consent when `tenantId` changes, but the async callbacks do not verify the captured tenant before writing state.
  - `StaffCheckInReviewPage.tsx` lines 152–177 and 179–213 load pending/reviewed check-ins and commit results without an active/request-generation guard.
  - `CheckInLocationSettingsPage.tsx` lines 128–162 loads configuration for `tenantId` and `institutionId` but does not invalidate the request when either changes. A late configuration response can replace the form/saved state for the currently selected institution and can initiate reverse geocoding for the old campus point.
- **Impact:** During account, tenant or institution context changes, delayed results can populate a new context with another context's attendance history, review queue, consent state or campus settings. The API still has to authorize each request; this is a client-side data-isolation and data-integrity defect.
- **Recommended remediation:** Add request generations keyed by authenticated principal, tenant and institution. Clear old data immediately on context change and ignore all late success/error/finally handlers. For location settings, also bind reverse-geocode results to the same configuration generation.
- **Verification required:** Deferred-response tests for tenant A→B and institution A→B; resolve old requests after the new context and assert no old records/configuration/address are displayed or saved.

### FE-PERF-003 — Nominatim place search can issue overlapping requests from repeated Enter submissions

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/staff-checkin/pages/CheckInLocationSettingsPage.tsx`
- **Evidence:** Lines 184–202 define `runSearch()` and call `searchPlaces(searchText)` without an in-flight guard or AbortController. The search button exposes a busy state, but the text field's Enter handler at the map-search form can call `runSearch()` again while a prior search is pending. The provider module comment at `mapProvider.ts` lines 5–7 explicitly says OpenStreetMap/Nominatim should be queried only on explicit search and one request at a time.
- **Impact:** Repeated Enter presses can create overlapping Nominatim requests, out-of-order results and unnecessary external traffic, contrary to the provider's stated light-use constraint.
- **Recommended remediation:** Guard `runSearch` while `searching`, use a single AbortController/request generation, and disable the Enter submission while the request is pending.
- **Verification required:** Test repeated Enter events during a deferred search and assert only one provider request is in flight and stale results cannot replace newer ones.

### Positive security/privacy controls observed

- `deviceCapture.ts` requests only the front camera with audio disabled, requires a secure context, requests a fresh high-accuracy geolocation fix with `maximumAge: 0`, and provides a central `stopStream` helper.
- The check-in flow records explicit server-side consent against a notice version and blocks submission until consent matches the current version.
- The page refreshes location if the fix is older than 60 seconds, and sends reported GPS accuracy to the server rather than pretending the coordinates are exact.
- Camera frames are downscaled to at most 960 px wide and JPEG-encoded; the code comments document expected size limits, though actual client-side Blob/frame-size enforcement is not performed here.
- The review page fetches selfies through the protected file-download endpoint; its `SelfiePreview` component uses an active flag and revokes the Blob URL on cleanup.
- The reviewer UI explicitly says the liveness score is only a camera-liveness signal and does not identify the person. A human must compare the photo.
- Check-in location settings validate latitude/longitude/radius/accuracy/timezone/retention fields through a dedicated helper and use a row-version optimistic concurrency token when saving.
- `lookupAddress` aborts the previous reverse-geocode request and aborts on unmount; this is a good cancellation pattern.
- The map uses OpenStreetMap tiles and Nominatim search/reverse geocoding over HTTPS, encodes the typed search query, caps returned labels, and retains attribution. Third-party map requests disclose IP/network metadata; product privacy notice and vendor/data-processing review should cover this dependency.
- The map marker is configured with `keyboard: false`; exact coordinate fields are available as a keyboard alternative. Verify that this alternative is sufficiently discoverable and usable without a pointer.

## 34. Updated coverage status

- [x] Reviewed camera permission, stream creation/cleanup and geolocation capture helpers.
- [x] Reviewed staff self-check-in consent, location refresh, selfie upload and submission.
- [x] Reviewed reviewer inbox, selfie access and decision workflow.
- [x] Reviewed campus map, Nominatim search/reverse geocoding and location configuration.
- [x] Added FE-SEC-011 (High), FE-UX-017 (Medium) and FE-PERF-003 (Low).
- [ ] Inspect all staff-check-in tests and add deferred-camera/unmount and tenant-switch regression tests.
- [ ] Validate real camera behavior on mobile Safari/Chrome and low-end Android devices.
- [ ] Verify server-side selfie limits, liveness payload validation, GPS accuracy enforcement and retention/legal-hold deletion.
- [ ] Review map third-party privacy notice and Content Security Policy.
- [ ] Continue with remaining institution setup, academic, admissions, HR and platform feature modules.

### Updated provisional finding count

There are now **29 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017 (14)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003 (12)

The report's findings are not yet a final risk register; final reconciliation and duplicate/root-cause consolidation are pending.




## 35. Institution administration and academic setup workflows — fifteenth pass

### Inventory and module structure

The `app/src/features/institution-admin/` subtree contains **92 files**. Major reviewed files include:

- `InstitutionSetupPages.tsx`: **3,943 lines**, **11 exported route-page components**, **24 `useEffect` calls**.
- `InstitutionAdminPages.tsx`: 899 lines, four exported page components.
- `InstitutionDetailPage.tsx`: 41 lines.
- `CreateInstitutionModal.tsx`: 321 lines.
- Academic modals: AddAcademicSessionModal (121), AddDepartmentModal (90), PromotionRunModal (107), SetProgramRulesModal (91).
- Previously reviewed role and staff import modals are included in the 92-file inventory.

### FE-ARCH-001 — Institution setup route pages are concentrated in a 3,943-line multi-page module

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx`
- **Evidence:** The file exports 11 separate page components (InstitutionHierarchyPage, HodAssignmentPage, MentorAssignmentPage, ClassTeacherAssignmentPage, StudentLoginSwitchPage, CalendarEventsPage, WeeklyOffRulesPage, AcademicStructurePage, TermLockPage, DelegationsApprovalsPage and AcademicGovernancePage) and contains 24 effects plus a large set of unrelated page-specific forms and API workflows.
- **Impact:** A single module owns institution hierarchy, staff assignment, student-login controls, calendar, weekly-off rules, academic structure, term locks, delegations and academic governance. This raises cognitive load, increases merge/conflict risk, makes per-screen tests harder to isolate, and causes each lazy route import from this module to load the shared module chunk rather than a focused screen chunk.
- **Recommended remediation:** Split by existing domain/page boundaries (not by arbitrary tiny components), preserve the current route exports as compatibility re-exports if needed, and keep only genuinely shared helpers in a small module. Extract one page at a time with no business-logic rewrite.
- **Verification required:** Route-level regression tests for all 11 exports, unchanged route-action behavior, bundle analysis showing per-page chunks where useful, and no increase in total transfer size.

### FE-UX-018 — Institution setup loaders can commit stale institution-scoped data after selection changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx`
- **Evidence:**
  - `AcademicStructurePage.loadStructureFor()` at lines 1618–1674 fetches school/college structure and writes multiple state collections without a request-generation or selected-institution check. An older institution response can therefore overwrite the new institution's classes, sections, sessions, departments, programs, subjects and offerings.
  - `CalendarEventsPage.loadEvents()` at lines 826–849 commits event rows without checking the selected institution; its effect at lines 851–856 invokes it on institution change.
  - `WeeklyOffRulesPage.loadRules()` at lines 1224–1247 commits rules without checking the selected institution; its effect at lines 1249–1253 invokes it on institution change.
  - `TermLockPage.fetchLocks()` at lines 2847–2856 commits locks without checking the institution after the request resolves.
- **Impact:** When an operator changes institutions before prior requests complete, the page can show records from the previous institution under the newly selected institution. Academic structure, calendar and weekly-off settings are used for operational decisions; stale state can lead to incorrect follow-up actions.
- **Recommended remediation:** Add request-generation keys including tenant, institution and selected academic entity. Clear institution-scoped data immediately on selection changes and discard results whose captured key no longer matches. Use the same generation guard for loading/error/finally state.
- **Verification required:** Deferred API tests that switch institution A→B and resolve A last for each page; assert only B's structure/events/rules/locks are visible and that submitted mutations use B's IDs and row versions.

### FE-PERF-004 — TermLockPage reloads the institution list whenever the selected institution changes

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx`
- **Evidence:** Lines 2858–2872 fetch the tenant's institution list in an effect whose dependency array includes `institutionId`. The effect itself only needs the list when `tenantId` changes; selecting a different institution therefore repeats `listInstitutions(tenantId)`. The first auto-selection also changes `institutionId` and triggers a second list call.
- **Impact:** Unnecessary repeated API traffic and avoidable loading/race opportunities in the term-lock page.
- **Recommended remediation:** Depend on `tenantId` only for institution discovery; keep the institution-specific lock/session fetch in its separate effect.
- **Verification required:** Test initial one-institution auto-selection and multiple institution changes; assert the institution list is requested once per tenant mount while sessions/locks reload only for the selected institution.

### Additional institution-setup observations

- HOD, mentor and class-teacher assignment effects use active flags for institution/department/section-specific lookups, and mutation requests include row-version `If-Match` headers. These are positive stale-response and optimistic-concurrency patterns.
- Student login switch page clears class selection and row version on institution change and uses an active flag for class and class-detail lookups.
- Calendar session/master-event and local-event loaders do not consistently use active flags; the institution-scoped local event issue is included in FE-UX-018.
- Weekly-off institution discovery and rule loading do not use active flags; stale rule rows are included in FE-UX-018.
- Academic structure auto-loads the first institution and loads multiple datasets in parallel. The function does not guard late responses and can update many related state variables after the selected institution changes.
- TermLockPage's institution list effect is coupled to institution selection (FE-PERF-004); its lock and academic-session requests also need coordinated stale-response handling (FE-UX-018).
- DelegationsApprovalsPage uses cancellation for eligible delegate lookup but the delegation/inbox list fetches require further review.
- AcademicGovernancePage loads rules/grading/allocations/promotion runs based on selected tab; the request callback has no generation guard. This remains queued for follow-up.
- `InstitutionAdminPages.tsx` currently uses real institution, role, leave-approver and rolldown services in the reviewed exports. The comment in `InstitutionSetupPages.tsx` describing older sample-data screens should not be treated as proof that current route pages still use mock data.
- The long academic structure and governance forms need complete field-by-field validation, keyboard, error-summary and responsive review.

## 36. Updated coverage status

- [x] Enumerated the 92-file institution-admin subtree.
- [x] Counted the 11 exported page components and 24 effects in InstitutionSetupPages.
- [x] Reviewed HOD/mentor/class-teacher, student-login switch, calendar, weekly-off, academic structure and term-lock loading patterns.
- [x] Reviewed InstitutionAdminPages exports and confirmed real service usage in sampled views.
- [x] Added FE-ARCH-001 (Medium), FE-UX-018 (Medium) and FE-PERF-004 (Low).
- [ ] Complete all 3,943 lines of InstitutionSetupPages and its delegated forms/modals.
- [ ] Complete all 899 lines of InstitutionAdminPages and its tests.
- [ ] Review institution creation/governance decision/vice-chancellor/leave-approver modals in full.
- [ ] Review academic structure, term lock, calendar and delegation forms field by field.
- [ ] Trace every institution-admin route action against the role/action workbook and server authorization.

### Updated provisional finding count

There are now **32 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018 (16)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

This count is provisional and may change as the remaining 92 files are reviewed.




## 37. Staff records, leave management, readiness and tenant support review — sixteenth pass

### Pages reviewed

- `StaffRecordsPage.tsx` — 809 lines; directory search, profile detail, assignments, documents, service records and staff provisioning sampled.
- `StaffLeavePolicyPage.tsx` — 440 lines; policy/type loading, policy editing, accrual and carry-forward workflows sampled.
- `StaffLeaveCalendarPage.tsx` — 218 lines; month, institution, department and class-teacher filter loading sampled.
- `StaffPeopleReadinessPage.tsx` — 51 lines; institution readiness and type lookup reviewed.
- `LeavePolicyEntryPage.tsx` — 42 lines; route wrapper reviewed; delegated leave policy form remains pending.
- `YearEndOperationsPage.tsx` — 51 lines; institution/session/promotion-run lifecycle reviewed.
- `TenantSupportPage.tsx` — 215 lines; support ticket and access-grant lifecycle sampled.
- `AcademicSessionDetailPage.tsx` — 55 lines; wrapper reviewed.

### FE-UX-019 — Staff leave and tenant support loaders can commit stale scoped data after context changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `StaffLeavePolicyPage.tsx`, `StaffLeaveCalendarPage.tsx`, `TenantSupportPage.tsx`
- **Evidence:**
  - `StaffLeavePolicyPage.tsx` lines 159–177 loads policies and leave types for `tenantId/institutionId` and commits the results in success/error/finally handlers without checking that the captured context is still active.
  - `StaffLeaveCalendarPage.tsx` lines 47–69 loads approved leave for `tenantId/institutionId/month/department/classTeachersOnly` and commits rows without a request-generation guard. Its effect at line 97 reruns the loader when any filter changes.
  - `TenantSupportPage.tsx` lines 61–75 loads support tickets and access grants for the current tenant and writes both results without an active/request-generation check.
- **Impact:** A slow response for an earlier institution/month/tenant can overwrite the currently selected scope's leave policy, staff absence calendar, support tickets or access grants. These screens contain employment and support-access information; stale context can mislead operators and expose records from a previously selected scope in the current UI.
- **Recommended remediation:** Use request generations keyed by principal, tenant, institution and all relevant filters. Clear scoped state immediately on selection changes; ignore stale success, error and finally handlers. Abort obsolete requests where supported.
- **Verification required:** Deferred-response tests for institution A→B, month M1→M2 and tenant A→B; assert that only the latest scope is rendered.

### Positive patterns and remaining notes

- `StaffRecordsPage.tsx` uses `latestStaffIdRef` to discard late profile/assignment/document/service-record responses after a staff member selection changes. Institution and department lookup effects also use active flags.
- `StaffLeaveCalendarPage.tsx` uses active flags for institution-type and department lookups, and resets the selected day when month/department/class-teacher filters change. The main leave-calendar query itself lacks the same protection.
- `StaffPeopleReadinessPage.tsx` uses live flags for readiness and institution-type lookups, and explains when the institution is outside the current access scope.
- `YearEndOperationsPage.tsx` uses active flags for institution, session and promotion-run lookups and clears institution-dependent session/run state when selection is absent. Its compact one-line formatting makes maintenance and review difficult, but no separate finding is assigned yet.
- `StaffLeavePolicyPage.tsx` synchronizes draft state from the selected policy with an effect. This is a source of the React Hooks `set-state-in-effect` lint warnings and should be reviewed for a controlled-form design that does not overwrite in-progress edits when the policy object is refreshed.
- `TenantSupportPage.tsx` prevents ticket/grant loading while in a support session and disables support access creation in that context. The backend must still enforce that support-session tokens cannot create grants or tickets.
- `StaffRecordsPage.loadProfile()` checks the latest staff ID before writing profile/assignment/document/service-record data. This is a good pattern for the student detail page issue FE-UX-014.
- Staff records contain personal email/mobile, national-ID last four digits, employment history, emergency contacts and staff documents. The full field-level minimization, document download, retention and export review remains pending.

## 38. Updated coverage status

- [x] Reviewed staff records and profile/assignment/document data loading.
- [x] Reviewed leave policy and leave calendar loading patterns.
- [x] Reviewed staff readiness and year-end operations lifecycle.
- [x] Reviewed tenant support ticket and support access grant loading.
- [x] Added FE-UX-019 (Medium).
- [ ] Complete all 809 lines of StaffRecordsPage and its 800+ line test file.
- [ ] Complete all 440 lines of StaffLeavePolicyPage and all form/modal workflows.
- [ ] Complete all 218 lines of StaffLeaveCalendarPage, including keyboard and month-grid accessibility.
- [ ] Review LeavePolicyEntryPage's delegated form and all staff leave policy modals.
- [ ] Review tenant support grant creation/withdrawal, ticket creation and read-only support session boundaries.
- [ ] Verify staff PII minimization, retention, export and document access against the V4.0 security specification.

### Updated provisional finding count

There are now **33 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018, FE-UX-019 (17)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

This is a provisional working register, not a final severity distribution.




## 39. Certificate and identity-card issuance workflows — seventeenth pass

### Files reviewed

- `app/src/features/documents/pages/CertificateRequestPage.tsx` — 251 lines; permission-dependent template/request/issuance loading, request/withdrawal/prepare/approve/revoke flows sampled.
- `app/src/features/documents/pages/IdCardManagementPage.tsx` — 342 lines; institution, academic batch audience, templates, card list, replacement queue, issue/preview/revoke and PDF downloads sampled.
- `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx` — 40 lines; full public input/query/verification result flow reviewed.
- `app/src/design-system/components/JsonDocumentBuilder.tsx` — 192 lines; recursive JSON field editor reviewed.
- `PrintableCertificate.tsx` and `PrintableIdCard.tsx` — iframe sandbox behavior cross-checked.
- API layer: `documentsApi.ts` and its URL encoding differences were cross-referenced.

### FE-UX-020 — Certificate and identity-card data loaders can render stale records after institution changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `CertificateRequestPage.tsx`, `IdCardManagementPage.tsx`
- **Evidence:**
  - `CertificateRequestPage.tsx` lines 76–90 loads templates, requests and issuances for the selected institution, then commits each result through `.then(set...)` without verifying that the captured institution is still current. A separate effect clears the arrays on institution change (lines 88–90), but an older in-flight request can repopulate them afterward.
  - `IdCardManagementPage.tsx` lines 76–81 loads batch audience options on tenant/institution/scope changes without an active/request-generation guard.
  - `IdCardManagementPage.tsx` lines 83–104 loads templates, cards and replacement requests and commits them without a stale institution check. The reset effect at lines 106–112 does not cancel or invalidate in-flight work.
- **Impact:** After switching institutions, the old institution's certificate requests/issuances, ID cards, replacement queue or academic group options can reappear under the newly selected institution. These are identity and credential records; operators could review or act on the wrong institution's record.
- **Recommended remediation:** Add request-generation guards keyed by tenant, institution, role/action set and selected batch scope. Clear all dependent state immediately when the institution changes and discard stale responses, including individual Promise.all task completions.
- **Verification required:** Deferred-response tests switching A→B and resolving A last for templates, requests, issuances, cards, replacement requests and batch audiences; assert no A records appear or can be acted on under B.

### FE-UX-021 — Public certificate verifier can display a stale result for a different code

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx`
- **Evidence:** Lines 14–18 issue a verification request and commit its result without tracking the code that initiated it. The verification input remains editable while `busy` is true (line 29); only the Verify button is busy/disabled. The query-parameter effect at lines 20–26 also issues a request without cancellation or request-generation checks.
- **Impact:** If code A is being verified and the user edits the field to code B, the response for A can appear below the B input. Similarly, query-param changes can allow an earlier result/error to overwrite the current request. The public verifier may therefore show a VALID result for the wrong code, undermining credential verification trust.
- **Recommended remediation:** Capture the submitted code and only commit results if it still matches the current input and request generation. Disable the input during verification or clearly label the result with the exact verified code. Abort/invalidate automatic query-param requests when the parameter changes or the page unmounts.
- **Verification required:** Deferred-request test for A→B input changes and query-param changes; resolve A last and assert the page never labels A's result as B's verification result.

### Additional observations

- `IdCardManagementPage` uses a 60-second delayed Blob URL revocation for print preview and a shared download helper with delayed cleanup; this is preferable to immediate revocation.
- Its expiry checkbox compares a date-only expiry string against `new Date().toISOString().slice(0,10)`, which uses UTC rather than the user's/institution's date. This is another occurrence of the date-only timezone concern already tracked under FE-UX-012.
- `CertificateRequestPage` clears templates/requests/issuances when institution changes, but that alone is insufficient while requests remain in flight (FE-UX-020).
- `CertificateRequestPage` uses active flags for the institution and department dropdown lookups. This is a positive pattern; the main certificate-record loader does not use the same guard.
- `JsonDocumentBuilder` renders recursive object/array structures using React text nodes and does not inject raw HTML. It has no explicit maximum nesting depth or total node count; deeply nested/large JSON can create an excessively deep/large editor tree. Add bounds if document data is user-controlled and can become large.
- `PrintableIdCard` uses a fully sandboxed iframe. `PrintableCertificate` allows same-origin but not scripts; the reason for that difference still needs confirmation.
- Public certificate verification renders metadata through React text nodes and does not disclose request-level details in the UI, a positive data-minimization pattern.

## 40. Updated coverage status

- [x] Reviewed certificate request and ID-card issuance page data loaders and mutation flows.
- [x] Reviewed public verification input, query parameter and result lifecycle.
- [x] Reviewed JsonDocumentBuilder recursion and print iframe sandbox attributes.
- [x] Added FE-UX-020 (Medium) and FE-UX-021 (Medium).
- [ ] Complete the remaining 251/342-line document pages, including all tabs, forms, approval and revocation paths.
- [ ] Add stale-institution and stale-verification regression tests.
- [ ] Verify certificate template HTML substitution/sanitization and server-side verification-code format/length.
- [ ] Review all other public verification and QR-token paths for URL encoding and response minimization.

### Updated provisional finding count

There are now **34 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018, FE-UX-019, FE-UX-020, FE-UX-021 (18)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

All findings remain provisional pending full codebase review and backend contract verification.




## 41. Academic oversight, medical exemptions, student corrections and results review — eighteenth pass

### Pages reviewed

- `AttendanceOversightPage.tsx` — 226 lines; institution/section/date attendance review.
- `AttendanceShortagePage.tsx` — 121 lines; institution/class/program shortage list and CSV export.
- `MedicalExemptionReviewPage.tsx` — 139 lines; medical certificate download and approve/reject flow.
- `StudentRecordsCorrectionPage.tsx` — 136 lines; student search, note correction and approved record correction application.
- `ReportCardViewerPage.tsx` — 77 lines; report-card retrieval, publish and PDF download.
- `ResultsAndMarksheetPage.tsx` — 162 lines; exam/publication lists, marksheet retrieval, PDF export, result withdrawal and republish.
- `DailyAttendanceSheetPage.tsx` — 5-line route wrapper; delegated implementation remains to be reviewed.
- `StudentMedicalExemptionPage.tsx` — 51-line wrapper; delegated student request workflow remains to be reviewed.

### FE-UX-022 — Attendance oversight and shortage screens can retain or commit data from an earlier institution/filter scope

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `AttendanceOversightPage.tsx`, `AttendanceShortagePage.tsx`
- **Evidence:**
  - `AttendanceOversightPage.tsx` lines 58–65 reloads the institution list when `institutionId` changes and has no active guard; lines 67–75 loads sections without a stale-response guard; lines 77–107 loads attendance rows for tenant/institution/section/date and commits results without checking that the current selection still matches.
  - `AttendanceShortagePage.tsx` lines 39–48 loads class/program options without an active guard. Lines 50–63 load shortage rows for institution/class/program but do not capture/verify the request scope. Changing institution clears the class/program options but does not clear existing shortage rows.
- **Impact:** An earlier institution/section/date response can overwrite current attendance review rows, or the previous shortage list can remain visible under a newly selected institution. Attendance and shortage data drive compliance and intervention decisions; stale scope can mislead staff and risk action against the wrong group.
- **Recommended remediation:** Clear rows and selection state immediately on every scope change; use request generations keyed by tenant/institution/section/date/class/program; ignore late success/error/finally handlers. Load the institution list once per tenant, not on institution selection changes.
- **Verification required:** Deferred A→B institution, section and date tests for both pages; assert stale rows never render and actions/exports use the latest scope.

### FE-SEC-012 — Medical exemption review can retain a previous institution's sensitive medical requests

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/MedicalExemptionReviewPage.tsx`
- **Evidence:** Lines 40–54 load medical exemptions for the current tenant/institution/department and write results without checking the captured scope. The institution selector at lines 106–109 can change while the loaded rows remain in component state; no effect clears rows or invalidates the request. A late response for the prior institution can therefore repopulate the list.
- **Impact:** Medical exemption records and certificate references from one institution can remain visible after selecting another institution. Medical information is sensitive personal data; stale context can disclose it to an operator in the wrong institution context and can cause decisions against the wrong request.
- **Recommended remediation:** Clear medical rows and per-row notes immediately when institution/department changes; use request generations keyed by tenant/institution/department; verify identity/scope before every commit. Keep the document-download endpoint server-authorized.
- **Verification required:** Deferred response test switching institution A→B and resolving A last; assert no A request/certificate row is visible or actionable in B.

### FE-UX-023 — Student correction screen can repopulate old student notes/corrections after institution or student changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/StudentRecordsCorrectionPage.tsx`
- **Evidence:** Lines 36–44 search students, lines 46–54 load notes for a student, and lines 56–64 load approved corrections for an institution. These asynchronous handlers commit results without checking the latest search/student/institution scope. The institution selector at lines 98–100 clears students, selected student and notes, but does not clear the corrections list or invalidate pending requests.
- **Impact:** A delayed note or correction response from student/institution A can repopulate the screen after the operator has selected student/institution B. The page contains sensitive welfare notes and statutory record-correction history; stale data can be shown under the wrong record context.
- **Recommended remediation:** Use request-generation keys for student search, student notes and institution corrections; clear all scope-bound state when the corresponding selection changes; discard stale responses before updating state.
- **Verification required:** Deferred tests for search A→B, student A→B and institution A→B; assert stale notes/corrections cannot appear or be applied in the new context.

### FE-UX-024 — Results and marksheet screen can show a previous institution's exams/publications or a stale student's marksheet

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/ResultsAndMarksheetPage.tsx`
- **Evidence:** Lines 47–65 load exams/publications for the selected institution without an active/request-generation guard. Lines 67–77 retrieve a marksheet for the current institution/exam/admission number and commit the response without verifying those inputs remain current. The institution effect clears rows only when institution is empty; it does not invalidate an in-flight response.
- **Impact:** Switching institutions, exam or admission number while a request is pending can display a marksheet or publication list for the previous selection. Marks and result publication status are high-integrity academic records; stale content can mislead students or staff and create confusion about publication/withdrawal state.
- **Recommended remediation:** Track a request generation keyed by tenant/institution/exam/admission number; clear the marksheet on any relevant input change; commit results only when the full request key remains current.
- **Verification required:** Deferred-response tests switching institution A→B and admission number/exam A→B; assert the earlier marksheet is never shown under the new selection.

### Additional observations

- `AttendanceOversightPage` fetches the institution list in an effect dependent on `institutionId`, causing an unnecessary repeat each time the institution changes. This is part of FE-UX-022 and should be corrected with the same refactor.
- `AttendanceShortagePage` immediately revokes the CSV Blob URL after clicking the download link; use the delayed cleanup helper already used by other pages.
- `MedicalExemptionReviewPage` uses a 60-second delayed object URL cleanup for medical-certificate downloads. It uses a free-text department ID rather than a scoped department picker; consider a picker to reduce invalid IDs and wrong-scope submissions.
- `StudentRecordsCorrectionPage` preserves original notes and appends linked corrections rather than editing/deleting the original. This is a positive audit-trail pattern. It also requires an explicit request reason and uses a separate apply action for approved corrections.
- `ReportCardViewerPage` retrieves by report-card ID and uses a Blob PDF download; it does not have a stale route/input state issue in the sampled wrapper, but immediate Blob URL revocation should be standardized.
- `ResultsAndMarksheetPage` uses UTC ISO date strings in the ID-card expiry check elsewhere (FE-UX-012); this page's date semantics and publication timestamps still require server timezone confirmation.
- `ResultsAndMarksheetPage` uses immediate Blob URL revocation for marksheet PDFs. The PDF contains student marks and must remain non-cacheable/appropriately authorized at the API layer.
- The medical exemption, student correction and results screens use several direct Tailwind/raw utility classes and native controls instead of consistent design-system field/table wrappers. Their keyboard/focus/contrast behavior is not yet verified.

## 42. Updated coverage status

- [x] Reviewed attendance oversight and shortage workflows.
- [x] Reviewed medical exemption review and certificate download.
- [x] Reviewed student note correction and statutory record correction flow.
- [x] Reviewed report card and marksheet retrieval/publication workflows.
- [x] Added FE-UX-022, FE-SEC-012, FE-UX-023 and FE-UX-024.
- [ ] Review DailyAttendanceSheetPage delegated implementation and all associated tests.
- [ ] Review StudentMedicalExemptionPage delegated request form and evidence upload.
- [ ] Review AttendanceShortage export CSV generation on the backend for formula injection.
- [ ] Validate medical certificate retention/legal hold and document access against backend controls.
- [ ] Continue remaining academic pages and all related tests.

### Updated provisional finding count

There are now **38 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018, FE-UX-019, FE-UX-020, FE-UX-021, FE-UX-022, FE-SEC-012, FE-UX-023, FE-UX-024 (22)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

The findings are provisional and not yet reconciled for common root causes.




## 43. Timetable, assignments, homework, hall tickets and admissions merit workflow — nineteenth pass

### Pages reviewed

- `AssignmentManagementPage.tsx` — 79 lines; assignment creation/publication/closure and list load.
- `AssignmentSubmissionReviewPage.tsx` — 146 lines; assignment/submission loading, protected file download, rubric grading and feedback.
- `HallTicketManagementPage.tsx` — 147 lines; institution/cycle eligibility checks, generation, withholding and reasoned override.
- `HomeworkCompliancePage.tsx` — 82 lines; institution/date-range compliance report.
- `TimetableGridView.tsx` — 572 lines; setup lookups, filters, conflict detection, create/move/publish, room and online meeting workflows.
- `ApplicantPortalPage.tsx` — 98 lines; applicant registration, document uploads, fee receipts, application status and seat decisions.
- `MeritListGenerationPage.tsx` — 45 lines; merit generation, approval, seat allocation, fee confirmation and student conversion.

### FE-UX-025 — Merit-list selection can retain the previous cycle's ranking and seat state

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/admissions/pages/MeritListGenerationPage.tsx`
- **Evidence:** The cycle selector at lines 35–39 updates `cycleId` but does not clear `lists`, `items`, `selectedList` or `seatRows`. Lists and seats reload only after the explicit button at line 39 or a mutation. `loadItems(id)` at line 25 commits a ranking response without verifying that the selected list/cycle is still current.
- **Impact:** After changing cycle, the prior cycle's merit list, ranked applicants and seat offers can remain visible under the new cycle selection. A delayed ranking response can also replace the currently selected list. This is a high-integrity admissions workflow; stale rankings can mislead approval/allocation decisions.
- **Recommended remediation:** On cycle change, clear lists/items/seats/selected IDs and load the new cycle's state; key every request by cycle/list ID and discard stale responses. Display the cycle and round explicitly in each list/seat panel.
- **Verification required:** Deferred tests switching cycle A→B and list A→B, resolving A last; assert no A ranking/seat rows remain under B.

### FE-UX-026 — Timetable filter changes can commit stale slot rows from an earlier view

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/TimetableGridView.tsx`
- **Evidence:** Lines 107–114 define `load()` for institution, section, session, view mode, teacher, room, date and day filters. It writes `slots`, feedback and loading state after the request without an active/request-generation guard. The effect invokes it whenever any filter changes. Other setup/lookup effects in the same component use active flags, but the main timetable query does not.
- **Impact:** When a user changes class/teacher/room/session/date quickly, a slower response for the previous filter can overwrite the current timetable and loading state. Users may then move/publish a slot while the filters describe a different view.
- **Recommended remediation:** Add a request generation keyed by all timetable filters and only commit data/error/loading for the latest key. Clear or visibly mark old slots while the new query is pending.
- **Verification required:** Deferred API tests for section A→B, teacher A→B, session A→B and date changes; assert only the latest timetable remains and mutation payloads use the displayed scope.

### FE-A11Y-001 — Draft timetable periods can only be moved with drag-and-drop

- **Severity:** Medium (WCAG 2.2 AA: SC 2.5.7 Dragging Movements; keyboard interaction also needs verification)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/academic/pages/TimetableGridView.tsx`
- **Evidence:** Lines 175–198 implement `dropOn()` using drag/drop events. Lines 291–299 make draft slot cards `draggable` and add a Publish button, but there is no move/edit action or keyboard handler for changing the day/time. Lines 398 onward provide drop targets through `onDragOver` and `onDrop`.
- **Impact:** Users who cannot perform a dragging movement, including users with motor disabilities and keyboard-only users, cannot move a draft period even though moving periods is a core timetable-editing action.
- **Recommended remediation:** Provide an equivalent non-drag control (for example, an Edit/Move period dialog with day, start time and period fields) that invokes the same validated update path. Keep drag-and-drop as an optional shortcut, not the only method.
- **Verification required:** Keyboard-only test moves a draft period without dragging; single-pointer click/tap test performs the same action; screen-reader test announces source and destination; automated WCAG 2.2 AA review.

### Additional observations

- `AssignmentSubmissionReviewPage` uses active flags for institution and assignment/submission lookups and resets selected submission/rubric when assignment changes. Its protected submission-file download revokes the Blob URL immediately; standardize delayed cleanup.
- `HallTicketManagementPage` uses an active flag for institution cycle/policy lookup and clears tickets when institution changes. Its explicit `loadTickets(selectedCycle)` does not guard against the selected cycle changing before the request resolves.
- `HomeworkCompliancePage` clears rows when institution changes and uses a clear report scope panel, but date-range changes do not clear the previous report until the user loads again. Add a visible "results for" summary so users can distinguish loaded scope from current filter values.
- `TimetableGridView` uses active flags for institutions, academic setup options, conflict slots and subject/teacher lookup. It validates teacher/room conflicts in the UI and relies on database constraints for final enforcement, which is appropriate as a server-side integrity boundary.
- `TimetableGridView` uses mobile one-day-at-a-time presentation at ≤640 px and includes a keyboard-accessible coordinate/filter alternative for the map elsewhere. The timetable's drag-only movement remains a separate accessibility gap.
- `ApplicantPortalPage` validates each file's size (5 MiB) and filename extension (PDF/JPG/PNG), with photos restricted to JPG/PNG. The server must validate MIME/content signature and malware scan; client extension validation is not a security boundary.
- Applicant document upload is sequential. If one upload fails after earlier files succeeded, retrying the whole batch can upload duplicates unless the backend deduplicates by document type/content or the UI tracks completed files. This requires an API/idempotency check.
- `MeritListGenerationPage.tsx` compresses multiple state declarations, handlers and the full screen into 45 lines. This is difficult to maintain and test; its action buttons for approve/allocate do not consistently use the shared `busy` state (the allocate button is not disabled while an allocation request is pending). Duplicate mutation protection should be verified at the backend.
- Merit-list ranking/seat-allocation actions are high impact. Confirm server-side idempotency and state-transition checks for generate, approve, allocate, admission-fee confirmation and student conversion.

## 44. Updated coverage status

- [x] Reviewed assignment management and submission review.
- [x] Reviewed hall-ticket generation, eligibility and override flow.
- [x] Reviewed homework compliance report.
- [x] Reviewed timetable filters, conflicts, drag/drop movement and mobile presentation.
- [x] Reviewed applicant portal document upload and merit-list/seat-allocation workflow.
- [x] Added FE-UX-025 (Medium), FE-UX-026 (Medium) and FE-A11Y-001 (Medium).
- [ ] Add non-drag timetable period movement and verify keyboard/touch accessibility.
- [ ] Add deferred request tests for timetable, hall-ticket cycle and merit-list cycle/list changes.
- [ ] Verify applicant upload idempotency and server-side file validation/scanning.
- [ ] Verify server-side merit-list and seat-allocation idempotency/state transitions.
- [ ] Complete remaining academic pages and delegated marks-entry implementation.

### Updated provisional finding count

There are now **41 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018, FE-UX-019, FE-UX-020, FE-UX-021, FE-UX-022, FE-SEC-012, FE-UX-023, FE-UX-024, FE-UX-025, FE-UX-026, FE-A11Y-001 (26)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

The risk register is provisional; all remaining page, hook, style and test files are still in scope.




## 45. Fee structure, student invoices, payment checkout and payroll self-service — twentieth pass

### Files reviewed

- `FeeStructureManagementPage.tsx` — 555 lines; institution setup, fee policies, fee heads, structures, installment totals, approval readiness, assignment preview/assign-all and reports.
- `FeePaymentPortalPage.tsx` — 200 lines; linked accounts, invoices, checkout idempotency, provider handoff and receipt retrieval.
- `StudentFeeInvoicesPage.tsx` — 138 lines; self-service linked account and invoice list.
- `RazorpayCheckoutModal.tsx` — 121 lines; dynamic provider SDK loading and checkout handler.
- `MyPayslipsPage.tsx` — 69 lines; self-service payslip list and PDF download.
- `MyBankAccountSection.tsx` — 84 lines; private bank details, access notice and change request.
- `PayrollPage.tsx` — 640 lines; previously sampled, cross-referenced for staff/preview/history state.

### FE-UX-027 — Student fee invoice and receipt requests can display data for an earlier account/reference

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `StudentFeeInvoicesPage.tsx`, `FeePaymentPortalPage.tsx`
- **Evidence:**
  - `StudentFeeInvoicesPage.tsx` lines 65–84 captures `accountId` for an invoice request and commits its response without verifying the currently selected account. The account selector at lines 93–98 clears visible rows but does not cancel or invalidate the pending request.
  - `FeePaymentPortalPage.tsx` lines 54–71 similarly commits invoice results without checking the selected account ID after the await. Its selector at lines 143–152 clears state but does not invalidate an in-flight request.
  - `FeePaymentPortalPage.tsx` lines 122–132 loads a receipt for `receiptPaymentId` and commits it without checking that the reference is still current; the reference input remains editable while loading.
- **Impact:** A slow response for student/account A can populate the invoice table after the user has selected student/account B. A delayed receipt response can display receipt A below a newly entered reference B. This is financial/student personal data and can confuse payment selection or receipt reconciliation.
- **Recommended remediation:** Capture the requested account/payment reference and only commit results if it still matches current state and request generation. Clear receipt state immediately when the reference changes; disable or identify the input while a receipt lookup is pending.
- **Verification required:** Deferred A→B account and receipt-reference tests; assert no A invoice/receipt is rendered under B and checkout payloads only include the currently displayed account's invoice IDs.

### FE-A11Y-002 — Razorpay/Stripe checkout dialog lacks modal focus management

- **Severity:** Medium (WCAG 2.2 AA keyboard/focus behavior)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/finance/components/RazorpayCheckoutModal.tsx`
- **Evidence:** Lines 96–119 implement a custom `role="dialog"` / `aria-modal="true"` overlay. It does not move focus into the dialog on open, trap Tab/Shift+Tab within the dialog, restore focus to the invoking control on close, or handle Escape. The shared design-system `Modal.tsx` implements these behaviors, but this payment modal does not use it.
- **Impact:** Keyboard and screen-reader users can tab behind the modal into the page while checkout is open, and focus can be lost when the modal closes. This is especially problematic during a financial transaction.
- **Recommended remediation:** Compose the shared Modal component or implement equivalent initial-focus, focus-trap, Escape, and focus-restoration behavior. Ensure closing the provider checkout returns focus to the payment action.
- **Verification required:** Keyboard-only and screen-reader tests for open, tab cycle, Shift+Tab, Escape, backdrop close and focus restoration.

### FE-UX-029 — Fee structure setup/options can be overwritten by an earlier institution response

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/finance/pages/FeeStructureManagementPage.tsx`
- **Evidence:** Lines 93–108 define `loadOptions(id)`, which writes setup/policy/year/form state without a generation check. Lines 110–114 define `loadStructures(id)`, which writes the structure list without a generation check. Lines 142–147 change the selected institution and await both requests, but do not cancel/invalidate requests already started for the previous institution.
- **Impact:** If an operator switches from institution A to B before A's options/structures requests finish, A's fee policies, fee heads, academic years or structures can overwrite B's state. The page creates and assigns financial structures; mismatched institution context can lead to incorrect financial setup.
- **Recommended remediation:** Use a request generation keyed by tenant/institution; clear all institution-bound setup/structure/policy/preview/report state on change; only commit results when the request key remains current.
- **Verification required:** Deferred A→B tests resolving A last for options, structures, reports and assignment previews; assert only B's values are visible and mutation payloads contain B's institution ID.

### FE-SEC-013 — Payroll self-service payslip and bank-account loaders do not guard tenant-context changes

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/payroll/pages/MyPayslipsPage.tsx`, `app/src/features/payroll/pages/MyBankAccountSection.tsx`
- **Evidence:**
  - `MyPayslipsPage.tsx` lines 22–30 reloads payslips when `tenantId/allowed` changes, but the loader does not clear old rows or check that the captured tenant is still current before writing rows/error/no-profile/loading state.
  - `MyBankAccountSection.tsx` lines 19–29 loads the current user's bank accounts for `tenantId` and commits the result without an active flag/request-generation check. Its `tenantId` prop can change while the component remains mounted.
- **Impact:** If the self-service page is reused across a tenant/account context change, a delayed prior-tenant response can display the previous tenant's salary documents or bank details in the new tenant context. Bank account numbers are particularly sensitive; the UI states that full-number access is audited, but stale UI state still needs identity scoping.
- **Recommended remediation:** Key each request by authenticated principal and tenant; clear old payslip/bank rows on context change and discard stale responses. Ensure the backend logs every full bank-account-number retrieval and returns only the authenticated user's own records.
- **Verification required:** Deferred tenant A→B tests; assert A payslips/bank details never appear in B and all full-number access is audited server-side.

### Additional finance/payroll observations

- `FeePaymentPortalPage` uses a checkout fingerprint and `crypto.randomUUID()` request key to avoid duplicate checkout creation for the same account/provider/installment set. It explicitly treats the browser callback as submission only and waits for signed provider webhook reconciliation before confirming payment. These are strong controls.
- `RazorpayCheckoutModal` loads the official Razorpay script from `checkout.razorpay.com`; third-party script execution runs in the application page context. Keep the script host tightly allowlisted in CSP and include this dependency in the third-party script/supply-chain review. The payment amount/order ID/key are supplied by the server session; the public key is not a secret.
- `RazorpayCheckoutModal` does not trust the browser handler as proof of payment; the code comment correctly states that only the signed server notification reconciles status.
- `FeeStructureManagementPage` validates fee-head ranges, installment totals and independent approval readiness before submission. Assignment preview is separate from assign-all, and the UI explicitly states that repeated assignment creates no duplicates. Verify that this idempotency is enforced by the backend.
- `FeeStructureManagementPage` uses `Promise.all` for setup and structure loads; one failure can fail the combined load. The page catches and surfaces the error. Its reports loader also needs a request-generation guard if institution/date filters can change while loading.
- `MyBankAccountSection` displays full bank account numbers and IFSC details in the authenticated self-service view and states that access is audited. Confirm the server-side access log and field-level ownership checks; do not mask only in the UI and assume security.
- `MyBankAccountSection` initializes effective dates with `new Date().toISOString().slice(0,10)`, another UTC/local date-only issue already tracked in FE-UX-012.
- `MyPayslipsPage` downloads payslip PDFs via Blob URLs and revokes immediately after click; this should use the tested delayed cleanup helper.
- `PayrollPage.loadSalaryHistory()` and `loadPreview()` do not guard stale staff/month/institution responses; this was included in FE-UX-006 and remains a priority because salary history and bank account data are sensitive.
- `PayrollPage.loadInstitutionData()` requests the tenant staff list using `staffService.list(tenantId, "")` without passing the selected institution ID. Confirm that the backend filters staff by the caller's institution scope and does not return all tenant staff to an institution-scoped payroll operator.
- The payroll and fee screens mix design-system components with raw Tailwind utilities; consistency, responsive table behavior and contrast need full screen-level review.

## 46. Updated coverage status

- [x] Reviewed fee structure setup, policy, totals, approval and assignment flows.
- [x] Reviewed student fee invoice and online checkout flows.
- [x] Reviewed Razorpay/Stripe checkout dialog and provider trust boundary.
- [x] Reviewed payslip and own bank-account self-service.
- [x] Added FE-UX-027, FE-A11Y-002, FE-UX-029 and FE-SEC-013.
- [ ] Add stale-account/reference regression tests for invoices and receipt retrieval.
- [ ] Add focus-trap and keyboard tests for checkout modal.
- [ ] Verify Razorpay CSP/third-party script controls and server webhook signature/idempotency.
- [ ] Verify payroll staff-list institution scoping and full bank-account access audit.
- [ ] Complete all 640 lines of PayrollPage and all 555 lines of FeeStructureManagementPage, including every form/tab/action.
- [ ] Continue remaining finance, payroll, HR and platform modules.

### Updated provisional finding count

There are now **45 provisional findings**:
- High: FE-SEC-001, FE-SEC-002, FE-SEC-011 (3)
- Medium: FE-UX-001, FE-SEC-003, FE-SEC-004, FE-SEC-005, FE-UX-006, FE-UX-007, FE-SEC-007, FE-UX-010, FE-UX-013, FE-SEC-008, FE-UX-014, FE-SEC-010, FE-UX-015, FE-UX-017, FE-ARCH-001, FE-UX-018, FE-UX-019, FE-UX-020, FE-UX-021, FE-UX-022, FE-SEC-012, FE-UX-023, FE-UX-024, FE-UX-025, FE-UX-026, FE-A11Y-001, FE-UX-027, FE-A11Y-002, FE-UX-029, FE-SEC-013 (30)
- Low: FE-UX-002, FE-UX-003, FE-UX-004, FE-UX-005, FE-PERF-001, FE-UX-008, FE-UX-009, FE-PERF-002, FE-UX-011, FE-UX-012, FE-UX-016, FE-PERF-003, FE-PERF-004 (13)

The findings remain provisional pending complete UI, backend contract, and test verification.



## 46. Academic attendance and admissions workflow review — additional pass

### Pages reviewed in this pass

- Academic attendance: `AttendanceBulkUploadPage.tsx`, `AttendanceCorrectionRequestPage.tsx`, `AttendanceOversightPage.tsx`, `AttendanceRegisterPage.tsx`, `AttendanceShortagePage.tsx`, `DailyAttendanceSheetPage.tsx`, `MarksEntrySheetPage.tsx`, and `ResultsAndMarksheetPage.tsx`.
- Admissions: `AdmissionCyclesPage.tsx`, `ApplicantPortalPage.tsx`, `ApplicationScrutinyPage.tsx`, and `MeritListGenerationPage.tsx`.
- Student and staff workflows: `StudentDirectoryPage.tsx`, `StaffRecordsPage.tsx), and `StaffAttendancePages.tsx` (check-in, register and correction flow sampled).
- This pass is targeted to data loading, selection changes, file handling and async lifecycle. It is not a complete visual or form validation audit of these large pages.

### Corroborating evidence for existing FE-UX-010 — attendance roster scope

The additional source inspection in this pass corroborates the existing FE-UX-010 finding in section 25: roster state is retained when institution, section or date changes, and the save operation uses the current selectors with the retained roster. This is the same defect, not a separate finding.

### Corroborating evidence for existing FE-SEC-011 — camera stream cleanup

The pending getUserMedia permission-resolution race described in this pass is the same camera lifecycle defect already recorded as FE-SEC-011 in section 33. The later inspection confirms the risk; it is not a separate finding.

### Additional academic workflow observations

- `AttendanceCorrectionRequestPage.tsx` uses an active flag on institution/section/register requests and therefore prevents stale results from committing after scope changes. This is a positive contrast with the register page.
- `AttendanceOversightPage.tsx` loads institution/section/register data without an active/generation guard. Rapid section/date changes can cause out-of-order rows to replace the latest scope. The institution-list effect also depends on `institutionId`, causing a second institutions request after default selection. These remain candidate issues pending dedicated tests and complete component review.
- `AttendanceBulkUploadPage.tsx` validates the entire CSV on the server before application and explains the approval boundary. The file is read using `File.text()` without a local size limit; server-side request limits and CSV validation must be confirmed. Template download revokes its object URL immediately after click, which should use the shared tested download lifecycle.
- `AttendanceRegisterPage.tsx` saves a session, then entries, then submits the session through three sequential API calls. If the second or third request fails, the earlier server-side writes may remain. The UI reports a generic failure but does not reconcile/refresh the partially created session. Confirm backend transaction/idempotency behavior and provide a recoverable draft/retry flow if the operations are not atomic.
- `ResultsAndMarksheetPage.tsx` loads institution-specific exams/publications and marksheets without stale-response guards. Its PDF download immediately revokes the object URL. The marksheet displays personal academic data and needs verification of ownership/role authorization at the API.
- `ApplicantPortalPage.tsx` validates file extension and 5 MiB size in the client and communicates server scanning. Uploads are sequential; if a later upload fails, earlier files remain uploaded but the UI reports the entire batch as failed without identifying completed items. A user may retry and create duplicates unless the API deduplicates by document type/content. The server must remain authoritative for file validation.
- `ApplicationScrutinyPage.tsx` exposes document download, fee-reference confirmation, and verify/defective/reject actions. These are high-impact administrative actions; per-row busy state exists, but loading a new institution does not synchronously clear the old queue and request results are not scope-guarded. Confirm backend authorization and add explicit confirmation/audit context for rejection and fee confirmation.
- `MeritListGenerationPage.tsx` supports provisional generation, approval, allocation, fee confirmation and student conversion. The list/item/seat loading callbacks do not bind results to the current cycle; selecting a new cycle while requests are in flight can show the previous cycle's merit lists/seats under the new cycle. Selecting a merit list also leaves the previous `items` visible until the new response completes.
- `AdmissionCyclesPage.tsx` uses active flags for the institution-specific session/program/class requests. The cycle list is tenant-wide and is not institution-filtered in the UI; confirm that this matches the intended API contract.
- `StudentDirectoryPage.tsx` uses a tenant-keyed institution lookup and active flags for institution metadata. Its student list fetch is not protected against overlapping filter submissions or stale responses, and pagination appends to the existing rows. A request-generation key should include tenant and all filters/cursor to prevent old responses from overwriting or appending into a newer result set.
- `StaffRecordsPage.tsx` uses a latest-staff-ID ref to prevent a previous staff profile request from overwriting the currently selected staff record. This is a positive stale-response control. Department lookup uses an active flag.
- `StaffAttendancePages.tsx` explicitly stops camera tracks on ordinary unmount and after successful check-in, but the pending-permission race is FE-SEC-008. The check-in captures geolocation, three liveness frames and a selfie upload; privacy notice, retention, consent and server-side verification must be validated against the security/compliance spec and backend.

## 47. Updated coverage status

- [x] Reviewed eight academic attendance/results page files (targeted).
- [x] Reviewed four admissions workflow pages.
- [x] Sampled student directory, staff records and staff attendance workflows.
- [x] Added FE-UX-010 (Medium) and FE-SEC-008 (Medium).
- [ ] Complete remaining academic/exam/assessment pages and all related components.
- [ ] Review all student detail tabs and sensitive health/legal-hold/guardian workflows in full.
- [ ] Review admissions document storage/scanning, fee reconciliation and seat-allocation backend contracts.
- [ ] Test attendance multi-step partial-failure recovery and idempotency.
- [ ] Continue full responsive/accessibility/form validation review across all route targets.

### Updated provisional finding count

Finding counts in earlier checkpoints are superseded by the consolidated register in the final audit reconciliation section. Severity distribution is not a release-readiness score.



## 48. Student detail, guardian and sensitive-record lifecycle review — additional pass

### Corroborating evidence for existing FE-UX-014 — student detail identity changes

The StudentDetailPage review confirms the previously recorded FE-UX-014 finding: profile, guardian, legal-hold and private-note requests are not consistently bound to the current student route parameter. This is corroborating evidence, not a second finding.

### Additional student-detail observations

- The detail view intentionally gates attendance, results, fees and notes using permission selectors, and its private-note API is called only when note-view permission is present. This is a positive UI minimization control, but backend authorization is still required.
- Guardians, legal holds and sign-in/role cards are included as tabs without a visible permission predicate in this component. The API must enforce guardian/legal-hold/account permissions, and the intended role matrix should be checked before treating this as a UI defect.
- Student profile editing carries hidden `department_id`, `program_id` and `batch_id` values through the save payload to avoid clearing them. This preserves values but makes stale hidden fields a concern if the profile is switched without clearing state; FE-SEC-009 includes that broader identity-switch lifecycle.
- Student notes are immutable in the UI, have a 5,000-character cap, and show retention date metadata. The screen distinguishes discipline and health note permissions through `useTenantAccess`; retention enforcement and note audit history must be verified server-side.
- Legal holds are shown as read-only and block deletion in the UI; placement/release actions are explicitly unavailable. The API remains the authority for retention/legal-hold enforcement.

## 49. Updated coverage status

- [x] Reviewed StudentDetailPage profile, guardian, note, legal-hold, fees, attendance/results tab gating and sign-in account presentation.
- [x] Added FE-SEC-009 (Medium).
- [ ] Review all student detail child tabs and their API error/loading/empty states.
- [ ] Inspect GuardianManagerModal, emergency contact, student overview, attendance, results and fees components.
- [ ] Verify role/action workbook coverage for health/discipline notes, guardians, legal holds and account management.
- [ ] Complete remaining academic, admissions, finance, payroll, platform and support page/component review.

### Updated provisional finding count

Finding counts in earlier checkpoints are superseded by the consolidated register in the final audit reconciliation section. Severity distribution is not a release-readiness score.




### Student-detail child component and test follow-up

- Reviewed `StudentOverviewTab.tsx`: it uses an active flag and waits for both permitted attendance/results requests before committing data. Permission flags determine which requests are issued and which metrics are rendered. This is a positive pattern.
- Reviewed `StudentFeesTab.tsx`: it filters the tenant invoice response to the selected student code, but its request has no active/generation guard. If the student detail component is reused for another student, an earlier invoice response can overwrite the new student's fee rows. FE-SEC-009 should therefore be considered to cover the parent profile/guardian/hold/note race; a separate student-fee request-generation test is still required.
- Reviewed `EmergencyContactPanel.tsx`: the URL-dependent read uses an active flag; edit is hidden unless `canEdit` is true. This is a positive stale-response and UI-permission pattern.
- Reviewed `GuardianManagerModal.tsx` and its test suite: tests cover successful link/preferences creation, API failure, preferences failure, guardian-count cap, field validation, and one-time password display. The two-call create-then-preferences sequence can leave a linked guardian if preferences update fails; the test explicitly expects a retry. Confirm server idempotency/upsert semantics so retry cannot create a duplicate guardian or lose preference changes.
- Reviewed `PersonRolesCard.tsx`: it loads role assignments and institutions and exposes assign/end actions. This component has no local action-permission gating; the code comment delegates authorization to the server. Verify that server checks are comprehensive and decide whether the UI should hide controls for users without role-assignment permissions.
- Reviewed `SignInAccountCard.tsx`: reset/unlock actions are confirmation-gated and require an institution context. Temporary-password visibility is delegated to `PendingCredentials`. The component does not fetch account state itself; it relies on server permission checks for password reset/unlock/show operations.
- No test files were found for `StudentFeesTab`, `StudentOverviewTab`, `EmergencyContactPanel`, `PersonRolesCard`, or `SignInAccountCard` in the current frontend tree. This is a component-level coverage gap, not evidence that the behavior is untested at integration level.




## 50. Remaining academic/examination workflows — additional pass

### Pages reviewed

- `AssignmentManagementPage.tsx`
- `AssignmentSubmissionReviewPage.tsx`
- `ExamSchedulePage.tsx)
- `HallTicketManagementPage.tsx`
- `HomeworkCompliancePage.tsx`
- `MedicalExemptionReviewPage.tsx`
- `ReportCardViewerPage.tsx`
- `StudentMedicalExemptionPage.tsx`
- `StudentRecordsCorrectionPage.tsx`
- `TimetableGridPage.tsx` and `TimetableGridView.tsx` (targeted data lifecycle, conflict and mutation review)

### Positive controls and implementation observations

- `AssignmentSubmissionReviewPage.tsx` uses active flags for institution and assignment-scoped requests. It clears assignments/submissions when the parent selection is removed, and uses weighted rubric totals with a maximum-marks check before grading. The submitted student file is downloaded through a Blob URL; immediate revocation is a repeated download-lifecycle issue already recorded in earlier sections.
- `ExamSchedulePage.tsx` uses an active flag for institution-scoped setup lookups and uses `Promise.allSettled` so one missing lookup does not discard all available options. Date-only values are formatted without UTC day-shift; timestamps are converted to local time.
- `HallTicketManagementPage.tsx` fails closed by default for attendance and fee checks and describes that missing eligibility data withholds a ticket. Override requires a reason and records an audit message in the UI. Its institution-options effect is guarded, but manual ticket loads are not generation-scoped; changing cycle/institution while a ticket request is pending can allow the earlier response to repopulate the register. This remains a candidate stale-scope defect pending a targeted test.
- `MedicalExemptionReviewPage.tsx` uses a delayed object-URL revocation for medical certificates (60 seconds) and records approval/rejection notes. The page exposes a raw Department ID text input rather than a name-based department picker, which is inconsistent with the broader task-first UX pattern and invites malformed IDs. Its request loader is not guarded against rapid institution/department changes.
- `StudentMedicalExemptionPage.tsx` loads the current user's active enrolments and allows an exemption request only for a listed enrolment. The initial request has no unmount/identity-change guard; backend ownership checks are mandatory.
- `ReportCardViewerPage.tsx` requires a report-card reference, displays student identity and verification hash, and gates publication through the API response. Its PDF download immediately revokes the Blob URL after click; use a tested shared download helper.
- `StudentRecordsCorrectionPage.tsx` separates immutable original notes from linked correction notes and applies only approved record corrections. This supports an auditable correction workflow. Student search, note loading and approved-correction loading are manual and currently lack request-generation guards; ensure selected institution/student changes cannot leave old sensitive notes or correction rows visible.
- `TimetableGridView.tsx` uses active flags for institution-scoped setup lookups and conflict-slot data. It provides draft/publish separation, clash checks, room/teacher assignment, and one-time meeting-token access. The main timetable `load` callback commits responses without a request-generation guard; rapid changes to institution/session/view/filter can allow an old response to replace the current timetable. Online meeting creation and slot creation are two sequential mutations, so a meeting-link failure can leave a draft slot without the expected meeting link; the UI reports failure but does not reconcile the created slot. The meeting URL is opened in a new tab with `noopener noreferrer`, which is positive.
- `AssignmentManagementPage.tsx` and `HomeworkCompliancePage.tsx` are small pages with simple data loading and are queued for line-by-line form/empty-state review.
- `MarksEntrySheetPage.tsx` remains a minimal manual-reference form that asks for exam schedule ID, student profile ID and external examiner user ID directly. This conflicts with the name-based selection principle documented in the same feature's exam-scheduling UX. Confirm whether this page is a transitional internal workflow or a production route before assigning severity.

### Additional verification work still required

- Compare hall-ticket eligibility policy controls and override permissions with the role/action workbook and backend policy enforcement.
- Verify medical certificate document retention, access logs, download authorization and cache headers.
- Verify assignment submission upload size/type validation and the backend malware scan before teacher download.
- Verify timetable overlap constraints, draft/publish state machine, meeting token TTL, one-time semantics and idempotency against backend implementation.
- Verify report-card reference entropy/public lookup behavior and ensure the verification hash is not a bearer secret.
- Inspect all remaining components/tests for these modules and run targeted UI tests after the audit-only pass is complete.

## 51. Updated coverage status

- [x] Enumerated 20 academic feature page files (including one test file and the timetable wrapper/view); targeted-review pass completed across the remaining examination pages.
- [x] Reviewed assignment grading, exam scheduling, hall-ticket generation/override, medical exemptions, report cards, record correction and timetable workflows.
- [ ] Complete detailed review of the 572-line timetable view and all timetable child components.
- [ ] Complete detailed review of medical exemption modal, report-card publish gate, assignment creation and upload components.
- [ ] Verify API/backend contracts for hall-ticket, attendance exemption, student-record correction and timetable.
- [ ] Continue with remaining feature pages and all route-target components.



### FE-UX-030 — Leave carry-forward preview can be applied after the institution or leave year changes

- **Severity:** Medium (HR balance integrity risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/StaffLeavePolicyPage.tsx`
- **Evidence:**
  - Lines 155–157 hold `leaveYear` and `preview` as independent state values.
  - Lines 248–259 create a preview for the current `tenantId`, `institutionId` and `leaveYear`.
  - Lines 262–279 apply carry-forward using the current `tenantId`, `institutionId` and `leaveYear`, provided only that `preview` is non-null. The preview itself is not checked for matching institution/year and no preview identity/token is passed to the apply operation.
  - The leave-year input at lines 416–418 can be changed without clearing the existing preview; institution is derived from the route and can change when the detail route is reused.
- **Impact:** An administrator can preview carry-forward for institution A/year X, change the selected leave year or navigate to institution B, and still see the old preview while the Apply action targets the new current context. This can cause the user to apply a different set of leave balances than the set they reviewed. The server must still authorize and validate the operation; the defect is a mismatch between reviewed preview and applied parameters.
- **Recommended remediation:** Bind preview state to a scope key containing tenant, institution and leave year (and preferably a server-issued preview/version token). Disable Apply unless the key matches the current selection. Clear the preview whenever institution or leave year changes and require a fresh preview before application.
- **Verification required:** Tests for changing leave year and route institution after preview; assert Apply is disabled until a matching preview is generated. Add a stale-preview test for a delayed preview response after the scope changes.

### Additional institution-admin observations

- `StaffLeavePolicyPage.tsx` validates non-negative half-day increments, leave-year start month, carry-forward limit and document-required threshold before saving policy changes. Leave-type creation derives a normalized code from the user-facing name and creates zero-entitlement safe policies before use. These are positive guardrails.
- `StaffLeaveCalendarPage.tsx` derives month boundaries in local time, filters approved absences by date range, deduplicates staff in the month grid and hides supporting-document links unless scan status is CLEAN. Its main data load lacks an active/generation guard; changing month/department/class-teacher filter quickly can allow an earlier response to overwrite the selected scope. The raw file download is same-origin and relies on server authorization.
- `StaffPeopleReadinessPage.tsx` uses an active flag for institution-scoped readiness data and maps each gap to a task link. This is a positive pattern.
- `YearEndOperationsPage.tsx` uses active flags for institution/session/promotion-run reads, separates preview, submit and independent approval, and exposes undo behavior through the promotion workflow panel. The approval boundary is clearly communicated in the UI; backend separation-of-duties and transaction semantics still require verification.
- `DetailPageFrame.tsx` clears the previous record to a loading state before each load and uses an active flag to prevent stale route responses. This is a positive reusable detail-page pattern.
- `AcademicSessionDetailPage`, `DepartmentDetailPage`, `InstitutionDetailPage`, `ProgramDetailPage` and `SectionDetailPage` delegate their reads to `DetailPageFrame`; the shared frame filters internal IDs/version/JSON fields from the display.
- `InstitutionAdminPages.tsx` (899 lines) and `InstitutionSetupPages.tsx` (3,943 lines) remain too large for a complete review in this pass; they require segmented line-by-line review of each embedded workflow, modal, effect and permission gate.




### Institution-admin review extension

- `InstitutionsPage` combines institution CRUD/go-live readiness, executive block decisions, Principal/VC leave approver setup and ID-format configuration. The UI displays the server's go-live blockers and states that activation remains subject to server checks. The role-derived visibility fallback is not a substitute for backend authorization; activation and governance endpoint checks must be verified against the permission workbook.
- `RolesPermissionsPage` hides university/college role levels for standalone-school tenants and presents custom role create/retire and permission-copy flows. Standard roles are displayed read-only. Full review of modal validation, sensitive-role safeguards, and action-set diffs remains pending.
- `MissingRolesPage` separates approval work from operational work and explicitly states that approval rights cannot be withheld. Override/revoke actions are shown only when `ROLLDOWN_OVERRIDE_SET` is present; backend policy must also prohibit approval-withholding overrides.
- `InstitutionUsersPage` is an explicit not-yet-available state that directs users to tenant-wide user management; it does not present a nonfunctional form.
- `InstitutionAdminPages.tsx` has a substantial role/governance surface; only Institutions, Roles & Permissions and Missing Roles received the targeted review above. Other exports in this file remain queued.





### Staff check-in and privacy review extension

- `StaffCheckInPage.tsx` stores consent per institution/notice version on the server, requires the current consent version before submission, records check-in history and shows GPS distance/accuracy and reviewer notes. The camera is normally stopped on cancel and unmount; the asynchronous acquisition race is included in FE-SEC-008.
- `StaffCheckInReviewPage.tsx` separates pending and reviewed queues, requires a reason for rejection, displays GPS/liveness evidence and uses a keyed selfie preview that revokes its object URL on cleanup. The reviewed queue supports cursor pagination. Request-generation behavior for changing tenant/unmount during queue loads remains to be verified.
- `CheckInLocationSettingsPage.tsx` validates the campus point/radius and uses optimistic row versioning for location configuration. Address lookup uses AbortController and aborts on unmount; this is a positive cancellation pattern. Place search itself is not debounced or generation-scoped, so rapid searches can display stale result sets.
- The staff check-in workflow's explicit consent, selfie purge messaging, clean-scan evidence visibility, rejection reason and reviewer history are positive privacy/transparency controls. Backend consent-version enforcement, selfie retention/purge jobs, file access logs, liveness verification and GPS spoofing defenses remain server/deployment verification items.
- `StaffCheckInPage.tsx` and `StaffCheckInReviewPage.tsx` have dedicated test suites. The review page's selfie component needs a deferred-download/unmount test; the camera lifecycle needs the pending-`getUserMedia` regression test recorded under FE-SEC-008.





### FE-SEC-019 — Platform tenant detail data is not isolated by route-parameter request generation

- **Severity:** Medium (cross-tenant administrative data display risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/pages/PlatformDetailPages.tsx` (`TenantDetailBody`)
- **Evidence:**
  - The `load` callback at approximately lines 90–103 clears only the main tenant state, then launches first-admin, tenant-list, provisioning and usage requests for the captured `tenantId`.
  - The callback has no active flag, AbortController or generation check before committing `admin`, `tenant`, `setup` or `usage`.
  - The effect reruns when `tenantId` or `reloadKey` changes, but does not invalidate the earlier request.
  - On a tenant route change, the component may continue to hold the previous `admin`, `setup` and `usage` while the new tenant loads; late responses can overwrite the current tenant's detail state.
- **Impact:** Navigating directly from tenant A to tenant B while requests are pending can temporarily or finally display A's first-admin contact details, setup status or usage figures in B's detail view. This is a platform-operator context-isolation issue; the user already has platform-level access, but the incorrect tenant attribution can lead to operational mistakes and expose one tenant's contact details in another tenant's context.
- **Recommended remediation:** Capture a tenant-scoped request generation for all four request groups, clear all tenant-dependent state at the start of each load, and commit results only when the generation and tenant ID still match. Abort obsolete requests where supported.
- **Verification required:** Deferred-promise tests for tenant A→B navigation, resolving B then A; assert the rendered tenant, first admin, provisioning steps and usage all remain B-scoped.





### FE-SEC-020 — Confidential grievance and disciplinary case details are not bound to the currently selected case/institution

- **Severity:** Medium (confidential case display/isolation risk)
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx`, `app/src/features/governance/pages/DisciplinaryIncidentManagementPage.tsx`
- **Evidence:**
  - In `GrievanceCaseManagementPage.tsx`, `openCase(row)` starts four parallel requests for case details, action history, hearings and evidence, then writes all results into shared state. It does not capture/check the current institution or selected case before committing. The institution-change effect clears selected case/evidence but does not invalidate in-flight requests.
  - In `DisciplinaryIncidentManagementPage.tsx`, `open(row)` fetches incident details and, for staff, action/evidence history before writing to the same shared state. The institution-change effect clears rows/selection/evidence but does not cancel or invalidate pending incident requests.
- **Impact:** If a reviewer opens case A and then switches to case B or another institution before the first request resolves, late A responses can replace B's current detail/history/evidence state. A reviewer may see confidential information from a different case or institution under the wrong selected context. Each API request still depends on backend authorization; this finding concerns stale client state and case attribution.
- **Recommended remediation:** Use a request generation keyed by tenant, institution and case ID for each open operation. Clear the current detail/history/evidence immediately when selection changes, and only commit all parallel results if the captured key still matches. Abort obsolete requests where supported.
- **Verification required:** Deferred-promise tests that open A→B, change institution during A, and resolve requests out of order. Assert the visible case number, history, hearings and evidence always match the currently selected case.

### Governance workflow observations

- The grievance submit path separates receipt confirmation from case-detail access and explains anonymity/confidentiality. Review mode exposes investigator assignment, hearing, append-only minutes/actions, evidence upload and reason-required resolve/dismiss/penalty actions. This is a positive auditability pattern.
- The disciplinary page restricts evidence/history controls to staff view permission and limits guardian views to incidents returned by the server for linked children. The backend must enforce guardian-link verification and evidence authorization; client role checks are not sufficient.
- Both governance pages use the same stale-case lifecycle pattern described in FE-SEC-012. Their evidence downloads revoke object URLs immediately after click; use the shared tested download helper.




### FE-PERF-005 — Library catalogue search reloads every institution library dataset on each keystroke

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/campus-operations/pages/LibraryCatalogPage.tsx`
- **Evidence:** The `load` callback depends on `query` and performs the catalogue request plus circulation, overdue, reservations, fines, waivers and fine-policy/member-policy requests according to permissions. A mount effect invokes `load` whenever the callback identity changes. The catalogue search input updates `query` on every keystroke, so each character causes the full library load sequence, not just a catalogue search. The callback also has no active/generation guard, so overlapping searches can commit out of order.
- **Impact:** Typing a short search term can trigger several sequential API calls per keystroke, increasing server load and delaying the visible catalogue. Older responses can replace results for the latest query or selected institution.
- **Recommended remediation:** Separate catalogue search from the institution-wide circulation/fine/policy loader. Debounce or submit catalogue search explicitly, and generation-scope/cancel the catalogue request. Keep the other library datasets keyed only by tenant, institution and relevant permissions.
- **Verification required:** Component test that types a multi-character query and asserts only one catalogue search occurs after the debounce interval, with no repeat circulation/fine/policy requests. Add a stale-response test for out-of-order search results.

### Campus operations and messaging observations

- `MessageComposerPage.tsx` uses tenant/institution-scoped recipient loading with an active flag and correctly describes queued/provider-pending/delivered statuses without claiming that a queued message has been delivered. Group dispatch requires a saved template and selected audience. Template, audience and dispatch-history requests do not all use active/generation guards; changing institution while they are pending can leave old templates/audience/history visible. Dispatch history contains message bodies and recipient information, so verify `DELIVERY_FAILURES_VIEW` authorization and server-side institution scoping.
- `NoticeBulletinPage.tsx` separates draft save, publish and independent approval, supports target-role and audience scopes, and communicates when a notice is pending approval. The notice list and audience requests are not generation-scoped; rapid institution/audience changes can show stale options or notices. The publish flow first saves a draft and then publishes it; if publish fails, the draft remains and the UI correctly reloads the list, but should identify the retained draft for recovery.
- `TransportRoutePage.tsx` gates management panels using transport actions, validates stop fee references before route creation, limits route capacity, and only includes parent phone numbers in the print manifest for managers. Driver manifests expose student names and contact data; confirm the manifest endpoint and print action are limited to authorized transport staff and that printed copies are covered by operational privacy procedures.
- `ExecutiveDashboardPage.tsx` scopes its rendered metric data by a tenant/institution key, so old metrics are not displayed under a new key. It does not cancel old requests, but commits results with the captured key and the render selector ignores mismatched keys; this is a positive stale-display control.
- `LibraryCatalogPage.tsx` uses action-based rendering for catalogue, circulation, reservation, fine collection, concessions and settings. Fine waiver requests require a reason and go to an independent approval inbox; policy defaults are explicitly labelled placeholders. The broad reload-on-query behavior is FE-PERF-002.
- `DisciplinaryIncidentManagementPage.tsx` and `GrievanceCaseManagementPage.tsx` are covered by FE-SEC-012. Both show role-specific confidentiality messaging, append-only case history and scan-state messaging for evidence.




## 31. Platform security, support and data-protection workflow review — thirteenth pass

### Components reviewed

- `SecurityPolicyView.tsx`
- `SupportAccessView.tsx`
- `DataProtectionWorkspaceView.tsx`
- `RbacMappingCheckView.tsx` (component inventory/targeted review)
- `AuditLogView.tsx`
- `BackupStatusView.tsx`
- `RoleEditorModal.tsx`
- `StepInModal.tsx`
- `PermissionPicker.tsx`
- `PlatformDetailPages.tsx` (tenant detail, platform-user detail and tenant branding/features panels)

### Positive security and governance controls observed

- `SecurityPolicyView.tsx` reads back the persisted security policy after save rather than trusting the submitted values, and reports realm-sync failures rather than calling a partially applied policy successful. Realm sync is explicitly previewed before apply, uses a server-issued preview ID, and supports retrying failed realms.
- `SupportAccessView.tsx` requires the `SUPPORT_ACCESS_USE` platform action to assume a session, opens a separate tenant tab, and describes ticket-linked, read-only, tenant-approved, time-limited access. It listens for a tenant-origin support-session-end message and calls the platform end-session endpoint. Verify message source/origin binding and server ticket/grant enforcement in integration testing.
- `DataProtectionWorkspaceView.tsx` gates export, deletion and retention decisions separately by platform action, requires a reason for rejection, and passes the export row version into the decision request. Delegation is separately action-gated and requires a valid from/to interval. The queue refresh is shared across all three request classes.
- `AuditLogView.tsx` filters server-side by tenant, actor, action, outcome and time range; uses active flags for the main event list and actor/tenant-name lookups; exports only the current server-side filters; and displays the event payload in a bounded scroll area. CSV Blob URL is revoked after click. Actor lookup on tenant changes is not generation-scoped and can briefly show actor options from the previous tenant filter.
- `BackupStatusView.tsx` explicitly warns when it is not connected to a real backup system and distinguishes recorded backup/restore status from a live integrated backup provider. This is an important truth-in-status control.
- `RoleEditorModal.tsx` and `PermissionPicker.tsx` expose platform role customization through a catalog and the allowed access modes; full policy-level validation of forbidden/privileged action combinations remains to be compared with the platform role governance spec.
- `StepInModal.tsx` requires a reason before a platform operator can step into a tenant role. Server-side approval, expiry, audit and read-only/operational scope are still the authoritative controls.
- `TenantDetailBody` shows first-admin identity, tenant plan/status, region, limits, setup and usage, with a one-time temporary-password control. Its route-parameter request race is recorded as FE-SEC-011.

### Platform component verification gaps

- `SecurityPolicyView` needs tests for partial realm-sync failure, stale preview expiry, and a policy update racing a second preview/apply attempt.
- `DataProtectionWorkspaceView` needs tests for permission changes while a decision modal is open, stale queue responses after refresh, and the export row-version conflict path.
- `SupportAccessView` needs a message-event test proving that unrelated windows/origins cannot terminate the current support session, and a test for popup failure/assume-session failure cleanup.
- `AuditLogView` needs an actor-list tenant-switch race test and validation that a reversed From/To interval is rejected before `toISOString()` can throw.
- `BackupStatusView` has a positive active-flag request cleanup pattern; the source's explicit non-production integration warning should be retained until a real backup provider is wired.
- `PlatformDetailPages.tsx` includes several asynchronous detail panels and should be reviewed in full for route-param isolation. FE-SEC-011 currently covers the tenant detail body's main record/admin/setup/usage state; platform-user detail also needs a separate userId generation test.

## 53. Updated coverage status

- [x] Reviewed the platform security policy and realm synchronization flow.
- [x] Reviewed support access grant/assume/end-session UI.
- [x] Reviewed data-protection export/deletion/retention decision and delegation flow.
- [x] Reviewed audit log filters/details/export and backup status messaging.
- [x] Reviewed platform role editor, permission picker and step-in reason dialog.
- [ ] Complete platform components line by line, including billing, plans, entitlements, integrations, reports, releases, tenant lifecycle modals, tickets and notification views.
- [ ] Compare platform action catalog and role-editor restrictions against platform governance specifications.
- [ ] Verify backend support-session, tenant export/deletion and security-policy realm-sync contracts.


### FE-UX-032 — Entitlement editor retains unsaved switches when the target plan/tenant changes

- **Severity:** Medium (commercial configuration integrity)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/components/entitlements/EntitlementEditor.tsx`
- **Evidence:**
  - The `base` endpoint changes with `target` and `targetId`; `load` reloads modules when that base changes.
  - The load effect does not clear `changes`, reset `loading` to true, or invalidate a prior request when the modal closes or its target changes.
  - `toggle` stores changes by module/feature key independently of the target identity.
  - `save` submits the entire retained `changes` object to the current `base` endpoint.
- **Impact:** An operator can open the editor for plan/tenant A, make unsaved changes, close it, then open the same mounted editor for plan/tenant B. The unsaved switches from A can remain and be submitted to B. A late A load can also overwrite B's module state. This can unintentionally enable/disable features for the wrong commercial target.
- **Recommended remediation:** Reset `changes`, open-module state, errors and loading state whenever the target kind/ID changes or the modal closes. Associate each load with a target generation and ignore late results. Consider keying the editor component by target kind and ID.
- **Verification required:** Component tests that open A, toggle a feature, close, open B and assert no unsaved A changes remain; add an A→B deferred-load race test and verify only B's module set is saved.





### FE-UX-033 — Invoice line details are not protected against out-of-order invoice selection

- **Severity:** Medium (billing record integrity and operator-confusion risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/platform/components/billing/InvoicesView.tsx`
- **Evidence:** `openInvoiceLines(invoice)` sets the selected `lineInvoice`, clears the current line array and starts `listInvoiceLines(invoice.invoiceId)`. The response is committed without checking that the selected invoice is still the same. The add/remove handlers subsequently use the current `lineInvoice.invoiceId` together with the line IDs currently in `invoiceLines`.
- **Impact:** If an operator opens invoice A and then invoice B before A's line request completes, A's slower response can populate the modal after B is selected. The modal can then display A's line details under B's invoice heading; an attempted remove can pair B's invoice ID with A's line ID. Server-side ownership checks should reject mismatched IDs, but the UI presents misleading billing data and can produce failed or confusing edits.
- **Recommended remediation:** Use a request generation keyed by invoice ID and commit lines only when it still matches `lineInvoice.invoiceId`. Clear line details on selection changes and disable line mutations until the matching invoice lines are loaded.
- **Verification required:** Deferred-promise test opening A→B and resolving A last; assert only B's lines render and all mutation calls use matching invoice/line identifiers.

### Platform billing, plans, reporting and support observations

- `InvoicesView.tsx` uses a request ID for its main invoice/tenant list and a separate invoice ID ref for estimate sharing. Billing-cycle creation and discounts use idempotency keys. The invoice line drawer does not yet use equivalent request identity protection (FE-UX-014).
- Invoice create validates positive amount and period ordering. Discount reason is required and discount application is Product Owner gated in the UI; verify percentage bounds and all state transitions in the backend. Payment recording requires a reference and clearly distinguishes offline/gateway mode.
- `PlansView.tsx` loads plan/catalog data, uses row-versioned plan status updates and a debounced search timer. The plan-builder flow resets its key and component draft before opening. Full pricing, feature and plan-retirement validation remains pending.
- `ReportsView.tsx` loads report, tenant, invoice and ticket datasets concurrently with `Promise.allSettled`, so one failed data source does not suppress the others. It does not use a request generation when report tabs change; a slower prior report load can overwrite the report and datasets after a newer tab is selected. CSV/PDF exports use locally generated Blob URLs and revoke them immediately after click.
- `TenantsView.tsx` includes activation payment verification and readiness checks, row-versioned settings, tenant lifecycle modals and explicit setup/activation states. Activation dialog reads are cancelled on close/target change; the entire tenant list and plan list still require complete review.
- `TicketsView.tsx` resets and cancels ticket-comment requests when the selected ticket changes. Its main ticket/grant list load is not generation-scoped, and the support-session end message listener uses the same origin-only message validation pattern as SupportAccessView. Verify source binding and ticket authorization server-side.
- `ReleasesView.tsx` supports draft/create, edit, schedule/deploy and rollout status, but its initial release-list request is not guarded on unmount. Deployment reason and schema compatibility validation need to be checked against release governance and API contract.
- `PlatformUsersView.tsx` action-gates create/role/status/reset/unlock/MFA operations, prevents self-MFA reset in the UI and requires a reason for MFA reset. Server authorization and audit evidence must be verified for every administrative action.





### FE-PERF-006 — Calendar page duplicates its initial session, master-event and local-event requests

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx` (`CalendarEventsPage`)
- **Evidence:** The component has two separate effects keyed to `tenantId` that both call `loadSessions()` and `loadMasterEvents()` (around lines 778–785 and 887–894). It also has two effects that both call `loadEvents()` when the institution is selected (around lines 853–856 and 894–897). These effects run on the same mount/selection transitions.
- **Impact:** The calendar page can issue duplicate requests for academic sessions, master calendar events and institution-local events. This adds avoidable API load and can produce competing loading/error state updates.
- **Recommended remediation:** Retain one tenant-scoped effect for master sessions/events and one institution-scoped effect for local events. Keep explicit Refresh actions for manual reloads.
- **Verification required:** Component test asserting exactly one initial request per endpoint and one local-event request per institution selection.

### Institution setup workflow observations

- `StudentLoginSwitchPage.tsx` uses cancellation flags for institution, class and class-login-setting reads. The save request includes an `If-Match` row version, which is a positive optimistic-concurrency control.
- `InstitutionHierarchyPage` loads the hierarchy through a single callback and exposes HOD assignment/edit operations; the page's full validation and permission-state review remains pending.
- HOD, mentor and class-teacher assignment pages use separate institution/department/section and staff lookups. Several effects have cancellation flags, but the full role-assignment permission matrix and stale selection behavior still need verification.
- `CalendarEventsPage` has duplicate effects (FE-PERF-004). It also loads tenant-wide master academic sessions/events separately from institution-local events; verify the intended visibility and authorization boundary for tenant-wide calendar data.
- `WeeklyOffRulesPage` loads rules automatically on institution selection and uses local effective dates. Its load is invoked from two effects (institution and tenant/institution), which can also duplicate the first selected-institution request; include it in the same effect consolidation/test.
- `AcademicStructurePage` (over 1,300 lines) manages departments, programs, classes, sections and curriculum versioning. It contains multiple dependent asynchronous lookups and remains a priority for detailed state-reset and institution-switch testing.
- `TermLockPage` includes explicit `TERM_LOCK` permission gating and requires institution/session selection before locking. The lock call and optimistic state update need API-level transaction/row-version verification. Its institution/lock list fetch does not yet have a generation guard.
- `DelegationsApprovalsPage` uses tenant-scoped eligible-delegate loading with cancellation, validates delegation start/end times, excludes self-approval in its success messaging and supports step-by-step and bulk approval decisions. Its main delegation/inbox list requests are not generation-scoped; the bulk UI should be tested for partial-success reporting and refreshed inbox state.
- `AcademicGovernancePage` loads the active tab's program rules, grading schemes, subject allocations or promotion runs. The active-tab fetch has no cleanup/generation guard; a slow response from a prior tab can update its backing state and loading flag after a newer tab request. Promotion submit/approve calls are separate and the backend must enforce the principal approval boundary.





### FE-UX-034 — Academic Structure retains program/curriculum selections across institution changes

- **Severity:** Medium (institution-scoped academic configuration integrity)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx` (`AcademicStructurePage`)
- **Evidence:**
  - `loadStructureFor(id)` fetches institution-specific departments/programs or school classes/sections/sessions and writes the results into shared state without a request-generation guard.
  - The institution selector around lines 2067–2080 clears departments, programs, school classes, sections and sessions, then loads the new institution. It does not clear `selectedProgramId`, `programYears`, `selectedProgramYearId`, `semesters` or `curriculumVersions`.
  - Curriculum and program-year actions use the current `institutionId` together with the retained `selectedProgramId`; semester actions use the current institution and retained program-year ID.
  - A late response from the previous institution can also repopulate the shared department/program/class state after the new institution has been selected.
- **Impact:** Switching from institution A to B can leave A's selected program/year and curriculum history in state while the page context says B. The user may attempt to create or view curriculum/semester data for an A-owned program under B's context, or see stale structure rows. Backend ownership checks should reject mismatched IDs, but the frontend does not maintain a consistent institution-scoped selection model.
- **Recommended remediation:** Treat institution change as a full context reset: clear selected program/year, semesters, curriculum versions, drafts dependent on the old context and all child lists. Add a request generation keyed by tenant/institution and guard every structure lookup before committing.
- **Verification required:** Component tests switching A→B after selecting a program/year; assert all A-derived dependent state is cleared, no action can submit an A ID under B, and delayed A responses cannot overwrite B's data.





### FE-SEC-021 — Leave supporting-document reference is retained when the leave type/institution changes

- **Severity:** Medium (sensitive attachment association risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/self-service/components/StaffLeaveApplicationPanel.tsx`
- **Evidence:** After uploading a supporting document, the component stores `documentFileId`, filename and scan status. The leave-type selector's `onChange` only updates `leaveTypeId`; it does not clear the existing file reference. The uploaded file is scoped using the selected leave type's `institutionId`, while the final request submits the current `leaveTypeId` together with the retained `documentFileId`.
- **Impact:** In a tenant with leave types belonging to multiple institutions, a user can upload a document for leave type A/institution A, switch to leave type B/institution B, and submit the old file reference with the new leave request. This can associate sensitive supporting evidence with the wrong institution/request or cause a late server-side rejection.
- **Recommended remediation:** Clear the uploaded file reference, scan status and filename whenever leave type changes. If retaining the file is desired, re-upload/re-validate it against the newly selected institution before submission. The server must verify file tenant, institution, owner, scan status and intended leave request association.
- **Verification required:** Component test that uploads for leave type A, switches to B and verifies the old file ID is not included in B's request. Add server integration tests for cross-institution file reference rejection.




### FE-SEC-014 — Transport driver manifest response is not bound to the institution/route that requested it

- **Severity:** Medium (student/guardian contact-data display risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/campus-operations/pages/TransportRoutePage.tsx`
- **Evidence:** The Driver manifest action fetches `routeManifest(tenant, institution, route.id)` and writes the returned rows and route name directly into shared `manifest`/`manifestRoute` state. The request has no generation or current-institution/current-route check. The institution-scoped `load` callback clears manifest state when it begins, but a previously pending manifest request can resolve afterward and repopulate the print view.
- **Impact:** If an operator requests a manifest for institution A and switches the active institution or route before the request resolves, the earlier manifest can appear in the current page context and print view. The manifest includes student names and, for transport managers, parent phone numbers. This is a client-side cross-institution context leak; backend authorization still must restrict the manifest endpoint.
- **Recommended remediation:** Bind manifest state to the tenant/institution/route identity and render/print it only when the key matches the current selection. Invalidate the request whenever institution/route changes and ignore late results; abort where supported.
- **Verification required:** Deferred-request tests for institution A→B and route A→B, proving the old manifest is never displayed or printable after the context changes.





### Fee-account and payroll self-service follow-up

- `StudentFeeInvoicesPage.tsx` uses a ref to prevent duplicate invoice requests and clears rows when the selected account changes. However, the account selector remains enabled while an invoice request is in flight; a late response for account A can repopulate the invoice table after account B has been selected. This is the same stale-account class as FE-UX-007 and should be included in its regression suite.
- `MyBankAccountSection.tsx` displays the staff member's own bank-account rows, sends change requests through the approval workflow, and communicates that new details are not used until an authorised approver accepts them and the effective date arrives. Full masking/access-log behavior and server-side bank-data encryption still require verification.
- `MyPayslipsPage.tsx` gates the payslip list behind `SELF_SERVICE_VIEW`, handles missing staff profiles separately, and downloads the user's own payslip through the service. The Blob URL is revoked immediately after the click; use the shared delayed/revocation-safe download helper.
- `StaffAppraisalPage.tsx` exposes annual cycle management, self-evaluation, peer feedback, HOD score and Principal review. The KPI labels/weights and 20/50/30 final-rating formula are explicitly described in the UI as provisional; do not treat the scorecard as an approved institutional appraisal policy. Its cycle/submission requests lack stale-response protection when the route institution or selected cycle changes. Verify role-specific endpoint authorization because the page renders several review forms in the same component.
- `ApprovalInboxPage.tsx` uses an active flag for request-detail loads, requires a remark for rejection, and tells the user the server rechecks active role, approval sequence, delegation and institution/department scope. The inbox list load itself is not cancellation/generation-scoped; the detailed request panel is better protected.
- `CertificateRequestPage.tsx` and `IdCardManagementPage.tsx` contain multi-stage request/prepare/approve/issue/revoke/replacement/template workflows and were retrieved for structural review. Complete validation, state-machine, permission, print and responsive review remains pending; their API endpoints and print templates must be reconciled with the V4.0 roles and documents specifications.




### FE-UX-035 — Certificate and ID-card issuance can succeed before a later preview/read failure is reported as issuance failure

- **Severity:** Medium (duplicate-issuance and operator-recovery risk)
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/documents/pages/CertificateRequestPage.tsx`, `app/src/features/documents/pages/IdCardManagementPage.tsx`
- **Evidence:**
  - Certificate `prepare(r)` first calls the mutating `prepareCertificate` endpoint, stores the returned issuance/verification code, and then calls the separate `printCertificate` endpoint in the same `try`. Any print-fetch failure falls into a catch message stating that the certificate was not issued.
  - ID-card `issueCard` first calls the mutating `issueIdCard` endpoint, then reloads the card lists and calls `showCard` to fetch the SVG preview in the same `try`. A list or preview failure falls into a catch message stating that the identity card was not issued.
- **Impact:** The server-side issuance may already be complete while the UI reports a failed issuance. An operator/requester may retry and create duplicate or replacement issuance attempts, or may not realise that a valid credential already exists. The issuance and preview are separate operations and must not share one success/failure message.
- **Recommended remediation:** Treat the issuance response as the transaction result and show a clear “issued; preview unavailable” state if the follow-up read fails. Refresh issuance records independently. Use an idempotency key or server-side uniqueness guard for retries, and never tell the user issuance failed unless the issuance endpoint itself failed.
- **Verification required:** Mock successful issuance followed by failed list/preview fetch; assert the UI confirms issuance, retains the issuance ID/verification reference and offers a separate retry for preview/list loading. Verify repeated submit cannot create duplicate active issuance.





## 33. V4.0 action/role baseline reconciliation — first crosswalk pass

### Normative sources consulted

- `EDU360_V4.0_02_Product_Governance_and_Action_Register.xlsx`, Data sheet and V4.0 Added Actions.
- `EDU360_V4.0_03_Master_Roles_and_Permission_Specification.xlsx`, Master Matrix, Baseline Templates, Template Governance, Custom Role Governance, Delegation & SoD Rules, and Role Lifecycle & Audit.
- `EDU360_V4.0_06_Requirements_Traceability_and_QA.xlsx`, V4.0 Action Trace and Phase 1 Action Tests.
- `EDU360_V4.0_07_Unified_Workflow_and_UX_Specification.html`, role workflow descriptions.
- `EDU360_V4.0_08_Security_Compliance_and_Final_Validation_Report.md`, application-readiness and source-gap statements.

### Key baseline rules to apply to the remaining audit

- The V4.0 matrix contains **71 roles × 28 functional areas**, but the Action List's per-action actors, scope, rules and “Never allowed” columns control where they are more specific than area-level letters.
- Permission letters are not interchangeable with effective access: the action-specific list and approval chains control. Approval power comes only from the approval chain; self-approval is prohibited.
- Baseline templates are draft starting profiles only. Selecting a template must not assign a role or grant access. Template activation and assignment are separate, authorized and audited operations.
- The Product Owner does not access tenant academic, attendance, exams, results, student, fee or payroll records. Platform Admin also must not see tenant academic/financial data; support access is the only ticket-bound, tenant-granted, read-only exception for Support Manager.
- `PLATFORM_REPORTS_VIEW` is explicitly limited to the role's own area: Billing Manager gets revenue/collections/outstanding; Support Manager gets ticket-volume/resolution-time. It is platform-level data, never tenant data.
- The Action List explicitly limits `ATTENDANCE_MARK` to Professor, Associate Professor, Assistant Professor, Head of Department, Class Teacher and Subject Teacher within assigned subject/class/section or substitute scope; Admins, Principals and HOD-as-approver must never mark for others.
- The V4.0 security report states that database tests and design validation do not establish application production readiness; application authorization, browser E2E, penetration, load, restore and UAT evidence are not established by the deliverable itself.

### FE-SEC-015 — Platform Reports screen requests billing and support datasets regardless of the active report area

- **Severity:** Low (unnecessary denied requests / confusing partial-data state)
- **Status:** UI overfetch confirmed; sampled backend list endpoints enforce their respective action codes
- **File:** `app/src/features/platform/components/reports/ReportsView.tsx`
- **Evidence:**
  - `loadReport(code)` invokes `getReport(code)`, `getTenants(0,100)`, `listInvoices()` and `listSupportTickets()` together in `Promise.allSettled`, regardless of the selected report code or current platform role.
  - All report tabs are rendered from the same component; the current UI does not filter report codes or the supporting datasets by the role's area.
  - The V4.0 Action Register / Traceability source defines `PLATFORM_REPORTS_VIEW` for Billing Manager and Support Manager only within their own area: Billing Manager receives revenue/collections/outstanding; Support Manager receives ticket volume/resolution time. It explicitly says platform-level data only and never tenant data.
  - The V4.0 Baseline Templates grant Support Manager `SUPPORT_TICKET_MANAGE`, `SUPPORT_ACCESS_USE` and `PLATFORM_REPORTS_VIEW`, but no billing action; Billing Manager receives invoice/report actions but no support-management action.
- **Impact:** A Support Manager opening Reports causes a billing invoice-list request even though billing is outside that role's report area; a Billing Manager similarly causes a support-ticket-list request. The sampled backend endpoints independently enforce `INVOICE_MANAGE` and `SUPPORT_TICKET_MANAGE`, so no cross-area data disclosure was established in this review. The frontend still issues avoidable 403 requests and can display misleading partial-data errors; report tabs are not filtered to the role's own area.
- **Recommended remediation:** Derive allowed report codes and supporting datasets from the active platform role/action set. Load only the report and datasets for that role's permitted area. Keep `PLATFORM_REPORTS_VIEW` server-enforced at report-code and dataset level; never infer data access from the fact that the user can open the Reports route.
- **Verification required:** Integration tests for Product Owner, Platform Admin, Billing Manager and Support Manager. Assert each role can request only its permitted report codes and supporting datasets; assert forbidden endpoints return 403 and no sensitive response body is delivered.

### Crosswalk status

- [x] Established that action-level permissions, scope and “Never allowed” rules override broad area-level summaries.
- [x] Confirmed the platform reports own-area restriction and the attendance-mark actor/scope rule from the source register.
- [ ] Compare every `PLATFORM_PAGE_ACTIONS` and `TENANT_ROUTE_ACTIONS` mapping with the 278-action register and exact role list.
- [ ] Compare all sensitive data selectors (student health/discipline, guardian contacts, bank details, payroll, selfies, audit exports, support sessions) with the Sensitive Data column and action-specific scopes.
- [ ] Verify every frontend permission gate is backed by server authorization and that no UI action implies authority beyond the source action list.




### FE-SEC-016 — Tenant directory route is granted by Support Ticket Manage despite the narrower V4.0 action mapping

- **Severity:** Low (platform role-scope discrepancy; returned list fields are limited)
- **Status:** Frontend and backend action-scope mismatch confirmed; no first-admin PII in the list response
- **Files:** `app/src/features/platform/platformAccess.ts`, `app/src/routes/Routes.tsx`, `app/src/features/platform/components/tenants/TenantsView.tsx`, `app/src/features/platform/api/platformTenantService.ts`
- **Evidence:**
  - `PLATFORM_PAGE_ACTIONS.tenants` includes `SUPPORT_TICKET_MANAGE` as an alternative to tenant lifecycle actions and `INVOICE_MANAGE`.
  - The `/platform/tenants` and `/platform/tenants/:tenantId` routes use this same `PlatformPageGate`.
  - `TenantsView` calls `platformTenantService.getTenants()` for the full tenant directory and maps first-admin contact fields into its tenant model. `TenantItem` includes first-admin email/mobile and national-ID last four digits.
  - `TenantDetailBody` also attempts to load first-admin, provisioning, setup and usage information for a selected tenant; several of those endpoints require separate tenant-management actions. The tenant list response itself maps first-admin contact fields to null in `TenantManagementService.listTenants`, so this finding does not claim those fields are returned by the list endpoint.
  - The backend `PlatformTenantController.listTenants` explicitly authorizes `SUPPORT_TICKET_MANAGE` alongside tenant lifecycle actions and `INVOICE_MANAGE`. The service then returns the paginated tenant directory (tenant name/type, plan, state, isolation mode, subdomain, region, limits and timestamps) without a ticket ID/grant check.
  - The V4.0 Action Register says `SUPPORT_ACCESS_USE` is the only way platform staff may view tenant data: Support Manager, granted ticket only, read-only, 24 hours, every view logged. The Support Manager baseline template has `SUPPORT_TICKET_MANAGE` and `SUPPORT_ACCESS_USE`, but no tenant lifecycle or tenant-oversight action. The V4.0 action trace maps `GET /v1/platform/tenants` to tenant create/settings/activate/suspend and invoice actions, not `SUPPORT_TICKET_MANAGE`.
- **Impact:** A Support Manager with `SUPPORT_TICKET_MANAGE` can retrieve the tenant directory without a ticket-bound support grant. The current list mapper returns tenant operational metadata and explicitly nulls first-admin contact fields; no first-admin PII disclosure was established. The route/action mapping nevertheless exceeds the V4.0 trace's listed actors for `GET /v1/platform/tenants`, and needs an explicit product decision or a narrower API response/scope.
- **Recommended remediation:** Remove `SUPPORT_TICKET_MANAGE` as a tenant-directory route grant. If support needs tenant lookup, provide a minimal ticket-linked lookup that returns only the tenant identifier/name needed to bind the ticket and does not expose admin contact, setup, usage or tenant records outside the granted session. Keep all tenant data endpoints independently action-gated and audited.
- **Verification required:** Platform-role integration tests for Support Manager, Billing Manager, Platform Admin and Product Owner. Confirm Support Manager cannot list tenant contacts or open tenant details without an active ticket-bound support grant; verify every tenant-data view is logged and expires/withdraws with the grant.





### FE-UX-036 — Attendance register exposes marking controls to correction approvers without ATTENDANCE_MARK

- **Severity:** Low (unauthorized action affordance; backend must deny)
- **Status:** Open; no remediation applied
- **Files:** `app/src/routes/tenantRouteActions.ts`, `app/src/routes/Routes.tsx`, `app/src/features/academic/pages/AttendanceRegisterPage.tsx`
- **Evidence:**
  - `TENANT_ROUTE_ACTIONS.attendance` includes `ATTENDANCE_VIEW`, `ATTENDANCE_MARK` and `ATTENDANCE_CORRECTION_APPROVE`; the attendance register route is admitted when any one is present.
  - `AttendanceRegisterPage.tsx` does not derive a `canMark` flag or hide/disable the marking and Save controls when `ATTENDANCE_MARK` is absent. It renders the attendance-entry UI and its step-in dialog with `actionCode="ATTENDANCE_MARK"`.
  - The V4.0 Action Register says `ATTENDANCE_MARK` is limited to specified teaching roles and assigned subject/class/section scope; Admins, Principals and HOD-as-approver are never allowed to mark for others.
- **Impact:** A Principal or correction approver who has `ATTENDANCE_CORRECTION_APPROVE` but not `ATTENDANCE_MARK` can open the marking page and interact with controls that will ultimately be denied by the server. This creates a misleading action affordance and avoidable failed requests; it is not a confirmed backend authorization bypass.
- **Recommended remediation:** Split attendance viewing, marking and correction approval into distinct screen states. Require `ATTENDANCE_MARK` for the editable register and show a read-only state to users with only `ATTENDANCE_VIEW` or `ATTENDANCE_CORRECTION_APPROVE`.
- **Verification required:** Role-based route/component tests for teacher, HOD-as-teacher, HOD-as-approver, Principal, Admin and correction approver. Assert marking controls are present only for actors with `ATTENDANCE_MARK`, while the server still rejects out-of-scope marking.





### FE-SEC-017 — User register retains the previous scope's rows after institution/department scope changes

- **Severity:** Medium (cross-scope user-record display and action-context risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/user-management/pages/UserManagementPages.tsx` (`UserListPage`)
- **Evidence:**
  - The `load` function fetches users for the captured `scope` and writes the response into shared `users` state without a request-generation check.
  - The `ScopeFields` change handler only sets `scopeTouched` and the new scope; it does not clear the previous `users` or move the page out of the `loaded` state.
  - The table remains rendered whenever `state === "loaded"`, even after the selected institution/department changes and before the user presses Load users.
  - A second Load users request can overlap the first; the earlier response can overwrite the newer scope's rows.
- **Impact:** The page can show institution A's users while the scope selector says institution B. If the user opens a row, the new scope is passed into the detail route for a user loaded under the previous scope. Backend object/scope authorization should reject an out-of-scope detail/action, but the list itself is misleading and can expose contact/account metadata across the operator's selected scope.
- **Recommended remediation:** Mark the list stale and clear/hide rows immediately when scope changes. Bind the result to the tenant/scope key and only render it when the key matches the current scope. Use a request generation/AbortController so late responses from an earlier scope cannot overwrite the current result.
- **Verification required:** Tests for institution A→B and department A→B changes, with and without a manual reload; assert old rows are not displayed under the new scope and delayed A results cannot replace B.





### FE-UX-037 — User detail exposes edit and account-security controls without per-action UI gating

- **Severity:** Low (unauthorized action affordance; backend must deny)
- **Status:** Open; no backend bypass established
- **Files:** `app/src/routes/tenantRouteActions.ts`, `app/src/routes/Routes.tsx`, `app/src/features/user-management/pages/UserManagementPages.tsx`
- **Evidence:** The user detail route is gated by any of `USER_VIEW`, `USER_CREATE`, `USER_EDIT` or `USER_DEACTIVATE`. Once loaded, `UserDetailPage` renders profile edit fields and Save, Deactivate, Reset password, Unlock account and Reset two-step login controls without checking the corresponding individual action codes. The component does not call `useTenantAccess` for these controls. The API service/server remains responsible for rejecting actions the actor cannot perform.
- **Impact:** A user with read-only `USER_VIEW` access can see edit/deactivate/password/MFA controls that their role cannot execute. This creates confusing failed actions and may expose workflow affordances beyond the role's actual authority. No successful unauthorized mutation is demonstrated.
- **Recommended remediation:** Derive a per-action capability map from `useTenantAccess` and render/disable each control according to its specific action. Keep backend authorization and self-MFA-reset prohibition authoritative.
- **Verification required:** Component tests for read-only, edit-only, deactivate-only, password-reset, account-unlock and MFA-reset roles; assert only authorized controls are visible and denied API responses still fail closed.





### FE-UX-038 — One-time credential dialog reports a successful copy before clipboard write completes

- **Severity:** Medium (one-time credential delivery/recovery risk)
- **Status:** Open; no remediation applied
- **Files:** `app/src/features/user-management/components/users/CreatedCredentialsModal.tsx`, `app/src/components/common/PendingCredentials.tsx`
- **Evidence:** `copyToClipboard` calls `navigator.clipboard.writeText(user.temporaryPassword)` without awaiting or handling its promise, then immediately sets `copied=true`. The UI therefore switches to its copied confirmation state even when the browser rejects clipboard access. `PendingCredentials.tsx` repeats the same behavior: it calls `navigator.clipboard?.writeText(password)` without awaiting the result, immediately sets `copied=true`, and uses a timeout without cleanup. The created-credential modal also uses a timeout without cleanup.
- **Impact:** A user may believe the one-time temporary password was copied, close the credential dialog and lose the only visible copy, even though the clipboard write failed. This is particularly problematic because the product explicitly says the password is shown only once and is not persisted in the browser.
- **Recommended remediation:** Await the clipboard promise, show success only after it resolves, and surface a clear failure state with selectable text/manual-copy instructions. Use a cleaned-up timeout or avoid the timer by resetting copied state on dialog close.
- **Verification required:** Mock clipboard success and rejection; assert the success label appears only on resolution, rejection leaves the password visible and prompts manual copy, and closing/unmounting clears pending timers.





### User-management component follow-up

- `StudentSensitiveDetailsPanel.tsx` and `StudentOnboardingSection.tsx` use active flags and clear sensitive detail state before loading a new student reference. This is a positive protection against stale medical/student data responses.
- `StudentDocumentsPanel.tsx` correctly requires CLEAN scan status before verification, shows read-only state after a 403 and requires a reason for rejection. Its raw file input uses an accept hint but no local file-size/type validation; server validation and malware scanning remain mandatory.
- `GuardianManagementPanel.tsx` separates link, change-request and Principal decision flows and requires a reason for change requests. Its fetch request has no active flag, though the current parent unmounts the panel while the student reference is loading. Verify exactly-one-primary enforcement and idempotency for retries after partial guardian-link/preferences success.
- `StudentStatusPanel.tsx` requires a reason for status change and describes permanent/academic status outcomes, but the Change Student Status control is not locally action-gated. It relies on the API to enforce the relevant status-change permission.
- `ScopeFields.tsx` uses active flags for institution/department lookup and clears department selection on institution changes; this is a positive pattern.
- `GuardianChildSwitcher.tsx` loads linked children and feeds selected child data through the generic `RolePortalFeed`, whose request-version guard prevents a previous child response from overwriting the current child feed.
- `PersonRolesCard.tsx` and `SignInAccountCard.tsx` are shared across staff/student/user screens. Both show role/account-management actions without individual local action gates; the server remains authoritative. `SignInAccountCard` chooses the first institution returned by the list rather than receiving the target user's actual institution, which can cause a legitimate reset/unlock to be attempted against the wrong scope in multi-institution tenants. The backend `UserGovernanceGuard` must reject target users outside the supplied institution.
- `CreatedCredentialsModal.tsx` and `PendingCredentials.tsx` both use optimistic clipboard success state (FE-UX-021). Temporary passwords are high-sensitivity one-time credentials; the copy result must be truthful.





## 34. Cross-layer API authorization observations (not counted as frontend findings)

The following issues were discovered while validating frontend action boundaries against backend controllers. They are included because the frontend's security posture cannot be assessed independently of the API, but they are **not counted** in the 36 frontend findings.

### API-SEC-001 — Tenant-specific platform report endpoint uses only PLATFORM_REPORTS_VIEW

- **Severity:** High (cross-tenant data confidentiality; backend finding)
- **File:** `api/src/main/java/com/edu360/api/platformops/report/PlatformReportController.java`
- **Evidence:** `GET /v1/platform/tenants/{tenantId}/reports` calls only `permissionService.authorize(principal, "PLATFORM_REPORTS_VIEW")`. It then loads invoice rows and support tickets for the supplied `tenantId` and returns tenant-specific invoice count, billed amount and ticket count. It does not check that the caller is entitled to tenant-specific reporting for that tenant, that a support grant is active, or that the caller is the tenant's own authorized administrator.
- **Specification conflict:** The V4.0 Action Register defines `PLATFORM_REPORTS_VIEW` as platform-level data only, never tenant data. Support Manager's only permitted tenant-data access is ticket-bound, read-only, time-limited and logged. The same generic action is not sufficient authorization for arbitrary tenant-specific reports.
- **Impact:** Any platform principal with `PLATFORM_REPORTS_VIEW` can request a report for an arbitrary tenant ID and receive that tenant's invoice totals and ticket count. This is a backend authorization gap, not a frontend-only issue. The reviewed frontend ReportsView does not appear to call this tenant-specific endpoint, so direct reachability from the current UI was not established.
- **Required remediation:** Remove this endpoint if unused, or require a distinct tenant-scoped report action and verify the target tenant scope. For support operators, require an active, unexpired, non-withdrawn ticket grant and log every view. Add role × tenant authorization tests for Product Owner, Platform Admin, Billing Manager, Support Manager and tenant-scoped principals.
- **Test coverage note:** No `PlatformReportControllerTest` file was present in the recursive repository tree at this branch snapshot.

### API-SEC-002 — Platform tenant list endpoint authorizes SUPPORT_TICKET_MANAGE outside the V4.0 action trace

- **Severity:** Low (role/action scope discrepancy; tenant list response contains operational metadata only)
- **File:** `api/src/main/java/com/edu360/api/platformops/PlatformTenantController.java`
- **Evidence:** `GET /v1/platform/tenants` authorizes `SUPPORT_TICKET_MANAGE` in addition to tenant lifecycle and invoice actions. The current `TenantManagementService.listTenants` mapper sets first-admin email/mobile/national-ID-last-four to null, but returns tenant name/type, plan, status, isolation, subdomain, region, limits and timestamps.
- **Specification conflict:** The V4.0 Action Register's endpoint-to-action trace does not list `SUPPORT_TICKET_MANAGE` as an actor for `GET /v1/platform/tenants`; it also limits Support Manager's tenant data visibility to the ticket-bound support-access workflow.
- **Impact:** Support Manager can retrieve the tenant directory without an active ticket grant. The current response is operational metadata, not first-admin PII, so no personal-data exposure is established. Confirm whether this minimal directory is an intentional support-triage exception; if so, document and narrow the response to ticket-relevant fields.
- **Required remediation:** Align the controller action list with the approved V4.0 actor set or formally approve a minimal ticket-triage directory exception. Add a role/action test proving the intended behavior.





### FE-UX-039 — Reason dialog promise is not resolved when its owning component unmounts

- **Severity:** Low
- **Status:** Open; no remediation applied
- **File:** `app/src/design-system/components/ReasonDialog.tsx`
- **Evidence:** `useReasonDialog().ask()` creates a Promise and stores its resolver in a ref. The resolver is called only by the dialog's submit or cancel handlers. There is no effect cleanup to resolve the pending request with `null` if the component using the hook unmounts while the dialog is open.
- **Impact:** If a route/component unmounts while a reason dialog is awaiting input, the async handler awaiting `ask()` can remain pending indefinitely. The dialog disappears with the page, but the caller's async operation does not resume or clean up.
- **Recommended remediation:** Resolve any pending request with `null` in an unmount cleanup and clear the resolver. Prevent a second `ask()` from silently replacing an unresolved resolver.
- **Verification required:** Render a component that calls `ask()`, unmount it before submitting, and assert the returned promise resolves to `null`. Add a test for a second concurrent `ask()`.





### FE-UX-040 — Component stylesheet uses many undocumented responsive breakpoints outside the canonical token scale

- **Severity:** Low (responsive consistency and maintenance)
- **Status:** Open; no remediation applied
- **File:** `app/src/design-system/components.css`
- **Evidence:** The 4,885-line stylesheet contains 72 media-query blocks. In addition to the canonical 640 px and 641–1024 px breakpoints, it uses independent cutoffs at 480, 520, 560, 620, 720, 760, 800, 900, 960, 980 and 1100 px, with mixed formatting/spacing. The supplied Master Design System defines a single breakpoint scale of sm ≤640, md 641–1024, lg 1025–1279 and xl ≥1280.
- **Impact:** Component behavior changes at many undocumented widths, increasing the chance of inconsistent wrapping, navigation/table transitions and breakpoint regressions. The source does not prove that each custom cutoff is incorrect; the issue is the lack of a governed scale and documented component exceptions.
- **Recommended remediation:** Consolidate common breakpoints into named CSS custom properties or documented media-query mixins, and record justified component-specific exceptions. Validate the shared shell and complex tables at 320, 360, 640, 768, 1024, 1280 and 1440 px.
- **Verification required:** Responsive screenshot/E2E matrix at the canonical widths plus intermediate 480/560/720/900 px cases where the current stylesheet has custom cutoffs. Confirm no horizontal overflow or inaccessible hidden controls.

### Token-level accessibility check

- Calculated contrast ratios for representative Stillwater semantic token pairs in the light and dark palettes: primary text/canvas 12.77:1, muted text/canvas 5.20:1, brand text/soft brand surface 5.78:1, white/primary green 7.12:1, warning 7.05:1, danger 5.46:1, info 7.56:1, focus/surface 5.38:1, dark primary text/canvas 15.38:1, dark muted text/surface 8.41:1 and dark brand text/surface 8.98:1. These sampled pairs exceed WCAG AA text contrast.
- `components.css` includes `prefers-reduced-motion` handling and print styles. No `forced-colors` or `prefers-contrast` rules were found in the shared component stylesheet.
- These are token/source-level checks only. They do not establish actual contrast for arbitrary raw Tailwind colors, inline styles, overlays, disabled states, hover/focus combinations, screenshots or user-generated content. Full rendered contrast and keyboard/screen-reader testing remains outstanding.





## 52. Governance, payroll, finance and campus-operations review — additional pass

### FE-SEC-018 — Confidential grievance detail requests can commit after institution scope changes

- **Severity:** Medium (confidential-record display/isolation risk)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx`
- **Evidence:**
  - The institution-change effect clears `cases`, `selected` and `evidence` at line 36.
  - `openCase` at line 39 launches four asynchronous requests for the selected grievance and writes the returned case, action history, hearings and evidence directly to state without checking that the institution or selected case is still current.
  - The queue `load` callback at line 35 also commits results without an active/generation check; a slower response for the previous institution can replace the newer queue after a scope change.
- **Impact:** If a committee reviewer opens a confidential case and changes institution while the detail calls are in flight, the previous institution's grievance details can repopulate the screen after the clearing effect. The backend may still have authorized the original request, but the UI fails to keep the displayed confidential record bound to the current institution selection.
- **Recommended remediation:** Key queue and detail data to a tenant/institution/case identity; clear selected detail, actions, hearings, evidence and pending file state on institution change. Use AbortController where supported or request-generation guards for queue/detail requests and verify the captured key before every state update.
- **Verification required:** Deferred-response tests for institution A→B while queue and detail calls are pending; resolve B first then A and assert only B's queue/detail remains. Confirm that file downloads are authorized against the exact case and current session.

### FE-UX-031 — Grievance evidence download revokes its object URL immediately

- **Severity:** Low (download reliability)
- **Status:** Open; no remediation applied
- **File:** `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx`
- **Evidence:** The `download` handler creates an object URL, clicks a temporary anchor and calls `URL.revokeObjectURL` immediately in the same synchronous turn.
- **Impact:** Some browsers may revoke the Blob URL before the download subsystem has consumed it, resulting in intermittent failed or zero-byte downloads. The same immediate-revocation pattern was observed in several other file-download pages and is tracked as a shared lifecycle concern.
- **Recommended remediation:** Use a shared, tested download utility that appends/removes the anchor and revokes the URL after a safe completion delay, or uses a supported download abstraction with explicit lifecycle management.
- **Verification required:** Browser-level tests for PDF/image downloads in supported browsers, including repeated downloads and large evidence files.

### Additional feature observations

- `GrievanceCaseManagementPage.tsx` separates submit and review modes, uses permission-derived controls for case assignment/hearing/evidence/resolution, requires reason text for resolution/dismissal and penalty, and describes confidential committee access. The frontend uses the tenant's action list but API authorization, evidence scan/retention and audit immutability remain server-side requirements. The anonymous option must be verified not to leak submitter identity through receipts, logs or case list DTOs.
- `SessionsPage.tsx` makes the current-device versus other-device distinction explicit, confirms revocation, and clears local tokens/session state after successful current-device revocation. "Sign out all other devices" processes revocations sequentially and reports partial failures rather than implying total success. The page intentionally does not background-poll. Its list request is not abortable on unmount, but it is scoped to the authenticated user's own sessions.
- `StaffCheckInReviewPage.tsx` fetches selfie blobs through a dedicated API, guards the asynchronous response with an active flag and revokes each object URL on unmount/file change. This is a positive privacy lifecycle pattern. The review list's load functions still lack request-generation guards; pagination and refresh should be tested for duplicate/overlapping pages and stale append.
- `CheckInLocationSettingsPage.tsx` validates coordinate syntax/range and uses AbortController for reverse geocoding. However, configuration loads and place search are not generation-scoped; switching institution or starting a second place search while the first is pending can allow the earlier result to populate the current form. Review the effect's load and search paths before assigning a separate finding.
- `StaffCheckInPage.tsx` explicitly collects consent, camera/liveness frames and location evidence, and releases camera tracks on unmount. The pending getUserMedia resolution race remains FE-SEC-008. Consent versioning, evidence retention and location accuracy decisions must be verified against the API and security spec.
- `StaffAppraisalPage.tsx` uses provisional KPI labels/weights and explicitly disclaims that they are institution-approved. Self/HOD/principal scores are submitted separately and peer feedback is qualitative. However, cycle/submission loaders lack stale-response guards when the institution or cycle changes; the UI must not display one institution's submissions under another institution's route.
- `MessageComposerPage.tsx` gates sending on MESSAGE_SEND, uses a user list scoped to the active institution and has active-flag cleanup for institution/user requests. Template, audience and history fetches are not consistently guarded; rapid institution/audience changes can leave old recipient/template/audience options visible. Bulk/group recipient authorization and channel consent/opt-out must be enforced server-side.
- `TransportRoutePage.tsx` gates operational controls on transport actions and separates route, stop, manifest and allocation operations. Main route, stop, manifest and passenger loads do not consistently guard against stale institution/route requests. The printable driver manifest conditionally includes guardian phone numbers only for transport managers; verify print CSS, access logging and driver-specific least-privilege policy.
- `LibraryCatalogPage.tsx` resets much of its data before reload and conditionally loads collections based on library action permissions. Its sequential multi-resource load can leave partial data when one request fails, and copy/managed-copy loaders lack stale-request guards when book selection changes. Fine policy JSON parsing should be defensive against malformed server values.
- `ExecutiveDashboardPage.tsx` uses a keyed result/failure shape to associate metrics with an institution selection; verify the render guard actually compares that key before presenting data. Its dashboard payload includes aggregate tenant/institution operational metrics and needs backend scope checks.
- `MyBankAccountSection.tsx` communicates approval separation and effective-date behavior, and displays an audit notice for account-number viewing. The full account number is rendered in plain text after the API returns it; verify server-side reveal authorization, audit event creation, cache controls and masking policy. Its load is not guarded against tenant changes/unmount.
- `MyPayslipsPage.tsx` gates self-service data and delegates own payslip access to the payroll service; download authorization, PDF cache headers and ownership must be verified at the API.
- `StudentFeeInvoicesPage.tsx` loads own fee accounts from a /me endpoint, auto-selects a sole account, and clears displayed invoices when the account selection changes. The invoice fetch is protected against duplicate concurrent submits with a ref; backend must still enforce ownership of the account ID supplied by the browser.

## 32. Updated coverage status

- [x] Targeted review of governance grievance submission/review, session management and staff check-in review/settings.
- [x] Targeted review of finance invoice, payroll bank account/payslip, staff appraisal, messaging, transport and library workflows.
- [x] Added FE-SEC-018 (Medium) and FE-UX-031 (Low).
- [ ] Finish detailed staff-check-in capture/review/settings review and tests.
- [ ] Finish institution/admin setup and campus-operations page review; inspect notice and messaging APIs.
- [ ] Verify grievance, payroll, fee, library and transport authorization/retention contracts on backend.
- [ ] Continue remaining feature pages, design-system component coverage, accessibility and responsive verification.

### Updated provisional finding count

Finding counts in earlier checkpoints are superseded by the consolidated register in the final audit reconciliation section. Severity distribution is not a release-readiness score.




## 54. Approval, identity, profile and document workflows — additional pass

### Corroborating evidence for existing FE-UX-021 — public certificate verification

The review of PublicCertificateVerificationPage confirms the stale-result race already recorded as FE-UX-021 in section 39. It is not a separate finding.

### Additional observations

- `ApprovalInboxPage.tsx` protects selected-request detail loading with an active flag and requires a remark for rejection. The decision call sends the current approval step number so the server can reject stale workflow decisions. The inbox loader itself has no request-generation guard; refresh overlapping with another load should be tested. The UI explicitly states that server authorization rechecks active role, sequence, delegation and scope.
- `ChangePasswordPage.tsx` keeps current/new/confirmation passwords in component state only, uses appropriate autocomplete values and delegates the mandatory-change gate to a server-side filter. The client minimum is eight characters; password policy strength, breached-password screening, history and rate limiting must be verified on the identity provider/backend. The inactivity tracker is stopped through its returned cleanup.
- `PublicCertificateVerificationPage.tsx` is intentionally unauthenticated and presents a limited verification result; confirm that its public DTO does not expose student personal data or internal issuance metadata.
- `CertificateRequestPage.tsx` separates request, approval, No-Dues override, issuance, revocation and public verification; requires reasoned override/rejection/revocation and communicates the clearance authority. The main institution-scoped loader is not request-generation guarded, while an institution-change effect clears lists; an earlier institution response can repopulate the screen after the change. Its issuance sequence obtains the certificate then requests printable HTML; if the second call fails, the issuance has succeeded while the UI presents a general failure, so refresh/reconciliation must be tested.
- `IdCardManagementPage.tsx` uses action-derived controls for issue/template/replacement/revoke/export and reason dialogs for replacement decisions. It clears institution-scoped lists and preview on institution changes, but template/card/replacement/audience loaders do not consistently guard late responses. Template configuration is accepted as JSON text; server schema validation and safe SVG rendering are required. Batch issue must be idempotent under retries.
- `ProfilePage.tsx` uses a ref-managed object URL for the profile photo and revokes it on replacement/unmount; this is a positive resource lifecycle pattern. Profile and photo loads have active/request guards in the reviewed paths. Verify photo upload type/size/content checks, private caching and account-specific API authorization.
- `CommunityPage.tsx` uses active flags for its main loads and gallery downloads, revokes preview URLs on cleanup and renders user-generated content through React text nodes in the reviewed sections rather than raw HTML. Its direct download handler revokes the object URL immediately after click. Verify attachment scan status, access controls and moderation/audit behavior for private groups.
- `DashboardPage.tsx` is a role-based composition shell; data ownership and role-specific visibility are delegated to dashboard components. Each role dashboard still needs route/action coverage and data-query review.
- `UserManagementPages.tsx` (1,036 lines) includes tenant/institution user creation, role assignment, credential reset and account lifecycle. This pass identified it as a critical remaining review target; the full modal, validation, role scoping and async request paths are not yet fully audited.

## 55. Repository page-level coverage checkpoint

The current recursive tree contains **71 frontend feature page modules** across 20 feature groups. This count excludes non-page components, hooks, API services, styles, tests, design-system assets and public shell routes. The audit has now sampled or reviewed page workflows across academic, admissions, students, staff, institution administration, finance, payroll, governance, campus operations, platform, approvals, auth, community, dashboard, documents, profile, sessions, staff check-in and user management. "Reviewed" here means targeted source inspection; it does not mean every line, visual state or interaction has been fully verified.

Remaining high-priority work includes:
- Full segmented review of `InstitutionSetupPages.tsx` (3,943 lines), `UserManagementPages.tsx` (1,036 lines), `InstitutionAdminPages.tsx` (899 lines), and the remaining large page modules.
- Complete staff check-in capture and location-settings lifecycle review, including deferred permission/device APIs and tests.
- Complete all modal, picker, table, upload, download and responsive states used by the 71 page modules.
- Trace all frontend API calls to backend authorization, tenant scoping, validation, transaction, idempotency, audit and retention controls.
- Full route-by-route WCAG 2.2 AA review, including keyboard-only use, focus management, screen-reader semantics, zoom/reflow, contrast and reduced motion.
- Design-system conformance comparison against the supplied EDU 360 V4.0 design-system specification, including token drift, duplicate styles, component variants and legacy utility classes.
- Performance validation using production bundle graph, browser traces, Core Web Vitals and representative low-end/mobile devices.





### Corroborating evidence for existing FE-SEC-017 — user register scope isolation

The targeted UserListPage review confirms the existing FE-SEC-017 finding: overlapping list requests are not bound to the selected tenant/institution/department scope, and stale rows can be rendered under a newer scope. This is corroborating evidence, not a second finding.


**Last updated:** 2026-12-04  
**Current audit state:** Ongoing; 51 distinct frontend findings in the consolidated register (3 High, 33 Medium, 15 Low), plus 2 cross-layer backend/API observations. No application code changed.  
**Next review slice:** Complete user-management scope/action review and institution setup, then cross-cutting design-system, accessibility, responsive and performance validation.


## 56. Finding-ID and coverage reconciliation

The rolling audit had earlier checkpoint sections that reused some finding IDs as additional page slices were appended. Those duplicate descriptions have now been reconciled: repeated attendance-register, camera-stream, student-detail, public-certificate and user-register observations are treated as corroborating evidence for their existing findings, not counted as new defects.

**Consolidated register at this checkpoint:** 67 distinct frontend findings — 3 High, 42 Medium and 22 Low — plus 2 cross-layer API/backend observations (one High, one Low). The API observations are not included in the frontend finding total. This is a unique-ID count, not a validated defect count or release-readiness score. The finding register remains provisional pending reproduction tests and backend contract verification.

**New unique findings added in the latest continuation:** FE-UX-030 (leave carry-forward preview/apply scope mismatch), FE-SEC-018 (confidential grievance detail scope race) and FE-UX-031 (immediate evidence object-URL revocation). All remain open; no fixes applied.

**Branch and change control:** All report updates are on `sprint-3-development`. Application source files have not been modified by this audit.


## 57. Finding identifier reconciliation — duplicate IDs in earlier checkpoints

A second reconciliation pass identified distinct findings that had been assigned the same identifier in earlier rolling sections. The following later entries have been assigned unique identifiers without changing their evidence or severity:

- FE-SEC-019 — platform tenant detail route-parameter isolation
- FE-SEC-020 — grievance/disciplinary case detail scope isolation
- FE-PERF-005 — library catalogue repeated dataset loading
- FE-UX-032 — entitlement editor stale unsaved state
- FE-UX-033 — invoice line detail out-of-order selection
- FE-PERF-006 — duplicate calendar initialization requests
- FE-UX-034 — academic structure stale selections
- FE-SEC-021 — leave supporting-document reference scope
- FE-UX-035 — certificate/ID-card issuance followed by preview/read failure
- FE-UX-036 — attendance correction approver marking controls
- FE-UX-037 — user detail action controls without per-action UI gating
- FE-UX-038 — credential copy success state before clipboard completion
- FE-UX-039 — reason-dialog promise on owner unmount
- FE-UX-040 — undocumented responsive breakpoint proliferation

**Reconciled unique-ID count:** 65 frontend findings (3 High, 42 Medium, 22 Low), plus 2 cross-layer API/backend observations (one High, one Low). This count excludes duplicate headings now corrected and excludes corroborating evidence blocks. All findings remain provisional pending validation.


## 58. User-management component and regression-test follow-up

### Files reviewed in this pass

- UserManagementPages.tsx — list, detail, acting-scope selection, edit, deactivate, password reset, unlock, MFA reset and one-time credential delivery.
- UserManagementPages.test.tsx — existing list/detail, create-user, bulk-import, password reset/unlock, guardian and student-status tests.
- CreatedCredentialsModal.tsx — temporary credential clipboard flow.
- ScopeFields.tsx — institution/department lookups and scope transition behavior.
- BulkUploadModal.tsx — template download, CSV read/pre-validation, import execution and one-time sign-in sheet.
- GuardianManagementPanel.tsx and StudentStatusPanel.tsx — targeted data lifecycle and action controls.

### Test coverage observations

- Existing user-management tests cover baseline tenant list loading, 403 handling, create-user authorization, user creation and credential display, bulk import, user detail, deactivation, unlock, guardian link/change/decision and student status change.
- The current page test suite does not exercise deferred overlapping user-list requests across TENANT→INSTITUTION or INSTITUTION→DEPARTMENT scope changes. Add the reverse-resolution regression described by FE-SEC-017.
- The suite does not directly test the CreatedCredentialsModal clipboard promise success/failure path. Add a rejected clipboard-write test and assert the UI never reports "Copied" when the API rejects; this validates FE-UX-038.
- ScopeFields.tsx uses active flags for institution and department lookup requests and disables dependent controls while loading. This is a positive stale-response control.
- GuardianManagementPanel.tsx loads links when tenant/student props change but does not use an active flag or request key. This corroborates FE-UX-014; add A→B student identity deferred-response coverage.
- BulkUploadModal.tsx uses a cancelled flag for institution lookup and a one-second delayed URL revoke for the sign-in PDF. The CSV template download path at lines 48–61 does not revoke its object URL; this corroborates FE-UX-004 and should be consolidated into the shared download helper.
- The CSV reader path uses FileReader and does not enforce a client-side file size bound in the modal. The server-side pre-validation remains authoritative; the UX should still impose a documented upload size cap and report the limit before reading large files.

### Positive security and accessibility controls observed

- MoreActionsMenu implements arrow-key navigation, Home/End, Escape return-to-trigger focus, outside-click close and menu roles. Verify it against the complete APG menu-button pattern, including Tab behavior and focus restoration when the menu is dismissed.
- UserDetailPage uses a latest-user-ID ref to prevent a prior route user's profile response from overwriting the next route user's profile. The scope-specific user-list race remains separately tracked by FE-SEC-017.
- Temporary passwords are held in component state and removed when the one-time modal closes. The copy flow's premature success state is tracked by FE-UX-038.
- Account deactivation is confirmation-gated and clearly states permanence; password reset and unlock are also confirmation-gated. MFA reset excludes self-reset in the UI and requires a reason. The server must independently enforce all of these restrictions.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing; 67 distinct frontend findings (3 High, 42 Medium, 22 Low), plus 2 cross-layer API/backend observations (one High, one Low). No application code changed.  
**Next review slice:** Finish institution setup, complete cross-cutting design-system component inspection, keyboard/screen-reader and responsive validation, then perform API-to-permission traceability and final CI/test reconciliation.


## 59. Institution setup and active-institution context — fourth pass

### Files retrieved and targeted-reviewed in this pass

- `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx` (3,943 lines; targeted inspection of module structure and selected flows; full line-by-line review remains pending)
- `app/src/features/institution-admin/pages/InstitutionSetupPages.test.tsx` (1,256 lines; setup action coverage and fixtures)
- `app/src/features/institution-admin/components/institutions/CreateInstitutionModal.tsx`
- `app/src/features/institution-admin/components/institutions/CreateInstitutionModal.test.tsx`
- `app/src/features/institution-admin/components/InstitutionPicker.tsx`
- `app/src/features/institution-admin/hooks/useActiveInstitutionId.ts`
- `app/src/features/institution-admin/hooks/useActiveInstitutionId.test.tsx`
- `app/src/features/institution-admin/api/institutionService.ts`

The institution-admin subtree contains 92 TypeScript/TSX/CSS files. This pass retrieved seven source/test files from that subtree; it does not represent full module coverage.

### FE-UX-041 — Single-institution lookup cache is not invalidated after institution creation

- **Severity:** Medium
- **Status:** Open; no remediation applied
- **File:** `app/src/features/institution-admin/hooks/useActiveInstitutionId.ts`
- **Evidence:**
  - Lines 5–6 define a module-level `Map<string, string>` keyed only by tenant ID.
  - Lines 28–35 cache the lookup result for every successful list response, including an empty string when the tenant has zero institutions or more than one.
  - Lines 24–27 return the cached value on subsequent hook mounts without issuing another list request.
  - The related `CreateInstitutionModal.tsx` creates a draft institution and calls its `onCreated` callback, but the hook exposes no cache invalidation/update API and does not subscribe to a creation event.
  - `useActiveInstitutionId.test.tsx` covers role-scoped institution, single-institution fallback, multi-institution empty result and request failure. It does not cover the lifecycle where an initially empty tenant creates its first institution and then remounts the hook.
- **Impact:** If a tenant's institution list is first loaded while empty, the empty result is cached for the lifetime of the SPA module. After the first institution is created, pages using this hook can continue returning an empty institution ID and show a missing-institution state until a full page reload (which resets the module cache). A similar stale-cache condition can occur when the tenant's institution set changes during the same browser session.
- **Recommended remediation:** Replace the module-level cache with a tenant-scoped query/cache that has explicit invalidation after create/archive/restore operations, or expose a small invalidation function and invoke it after successful institution mutations. Do not cache empty results indefinitely. Ensure tenant changes cannot temporarily return the previous tenant's cached institution ID; reset the hook's local value when its tenant key changes.
- **Verification required:** Add a regression test that mounts with an empty institution list, creates the first institution, invalidates/reloads, and confirms the next hook result is the new institution ID without a browser reload. Add a tenant-switch test that asserts the previous tenant's ID is never returned while the new tenant lookup is pending.

### Positive controls and coverage observations

- `InstitutionPicker.tsx` displays institution names rather than requiring users to type internal IDs; it hides the picker for a single available institution and retains a screen-reader-only description of the selected institution.
- `useActiveInstitutionId.ts` uses an `active` cleanup flag to prevent a completed request from setting component state after unmount. This prevents one class of stale async update, but does not invalidate the module-level cache.
- Institution setup tests cover tenant-identity denial, automatic school structure loading, HOD assignment selection/submission, and surfacing a server-side 403 for mentor assignment. The full test file contains additional cases that still require systematic review.
- `CreateInstitutionModal.test.tsx` covers blur-triggered required/email validation and tenant-kind restrictions for standalone school, standalone college and university-group tenants.
- `institutionService.ts` uses `If-Match` row-version headers for institution updates, supporting optimistic concurrency at this API boundary.
- `InstitutionSetupPages.tsx` is a very large multi-screen module (3,943 lines) with multiple exported page components, shared request/status plumbing and numerous form states. This is a maintainability and reviewability concern, not sufficient evidence by itself to justify splitting it. Component boundaries and repeated patterns need a full call-site/prop/state analysis before refactoring is recommended.

### Updated progress

- [x] Institution-admin subtree enumerated: 92 relevant source/style/test files.
- [x] Seven institution setup source/test files retrieved and targeted-reviewed.
- [x] One additional provisional Medium UI/data-lifecycle finding recorded (FE-UX-041).
- [ ] Full line-by-line review of the 3,943-line institution setup module and all related modals/pages.
- [ ] Review institution create/update/activation/blocking workflows against the product requirements and API contracts.
- [ ] Continue through remaining institution-admin pages, staff/academic submodules, and shared design-system components.
- [ ] Run focused regression tests after any authorized remediation; no application code has been changed in this pass.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. One additional provisional finding added; aggregate severity totals are intentionally not revised until the existing finding-ID/count inconsistencies are reconciled. No application code changed.  
**Next review slice:** Complete institution setup workflows and inspect the remaining academic/staff administration modules, then continue the cross-cutting design-system and accessibility review.


## 60. Staff directory request ordering and academic-year rollover preview integrity

### Files retrieved and reviewed in this pass

- `app/src/features/institution-admin/pages/StaffRecordsPage.tsx` (809 lines; targeted review of tenant/institution state, directory loader, profile loader, list controls and staff actions)
- `app/src/features/institution-admin/pages/StaffRecordsPage.test.tsx` (253 lines; full test file retrieved)
- `app/src/features/institution-admin/components/academic/AcademicYearRolloverWizard.tsx` (54 lines; full component retrieved)
- `app/src/features/institution-admin/components/academic/PromotionWorkflowPanel.tsx` (122 lines; request lifecycle and mutation actions targeted)
- `app/src/features/institution-admin/components/academic/PromotionRunModal.tsx` (107 lines; full component retrieved)
- `app/src/features/institution-admin/pages/StaffLeavePolicyPage.tsx` (440 lines; loader and carry-forward flow targeted)
- `app/src/features/institution-admin/pages/StaffLeaveCalendarPage.tsx` (218 lines; request lifecycle targeted)
- `app/src/features/institution-admin/components/staff/StaffImportModal.tsx` (135 lines; async import and download paths targeted)
- Related page tests and service modules were retrieved for targeted coverage and contract checks.

This was a targeted workflow pass, not a complete line-by-line review of every institution-admin page or every academic/staff component.

### FE-UX-042 — Staff directory responses are not ordered by the active tenant/search request

- **Severity:** Medium
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/features/institution-admin/pages/StaffRecordsPage.tsx`
- **Evidence:**
  - `loadDirectory(search)` at lines 164–176 calls `staffService.list(tenantId, search.trim())` and writes the result to `staff` when the promise resolves. It does not capture/check a request generation, the current tenant, or the current search string.
  - The same unguarded success/error/finally path can therefore run after a later search or tenant-context change. An older request can replace the latest result set or error state.
  - The profile loader in the same component uses `latestStaffIdRef` to discard stale profile/assignment/document/service-record results, demonstrating that request identity is already used for the detail workflow but not for the directory workflow.
  - The 253-line `StaffRecordsPage.test.tsx` covers initial directory loading, error/retry, authorization, pagination and staff creation fields. It does not exercise two deferred directory requests resolved in reverse order or a tenant change while a directory request is pending.
- **Impact:** Search results can visibly revert to an earlier query after a more recent search has completed. If tenant context changes while the page remains mounted, a late response from the prior tenant can also populate the directory state for the new context. Server authorization remains mandatory; this is a client-side stale-state and potential cross-context display defect.
- **Recommended remediation:** Give directory loads a monotonically increasing request ID or cancellation mechanism keyed by authenticated principal, tenant and normalized search. Only the latest request may update rows, error and loading state. Clear tenant-scoped rows immediately when tenant identity changes.
- **Verification required:** Add deferred-promise tests for query A→query B with A resolving last, and tenant A→tenant B with the old tenant response resolving last. Assert that only the newest request controls rows and status.

### FE-UX-043 — Academic-year rollover can be opened with inputs that differ from the reviewed preview

- **Severity:** Medium (academic-year data-integrity risk)
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/features/institution-admin/components/academic/AcademicYearRolloverWizard.tsx`
- **Evidence:**
  - Lines 8–16 hold the editable year label, start/end dates, academic year, and preview in separate state values. The `request()` helper at lines 17–18 constructs a fresh request from the current props and current input state.
  - `runPreview()` at lines 19–24 stores the server preview, but editing any of the request fields does not clear or invalidate that preview.
  - `open()` at lines 26–32 checks only that `preview` is non-null, then calls `openNextYear(tenantId, request())` using the current values. It does not compare the current request with the request that produced the preview, nor submit a preview identity/version token.
  - The Open button at line 48 is disabled only when there is no preview or a result already exists. It remains enabled after the operator changes the year label or dates following preview.
  - The component file has no colocated test file in the retrieved repository tree; no regression test for editing inputs after preview was identified in this pass.
  - This is a separate implementation from the institution/leave-year carry-forward mismatch already recorded as FE-UX-030 in `StaffLeavePolicyPage.tsx`; it is not a duplicate finding.
- **Impact:** The administrator can review counts for one academic-year rollover configuration and then execute a different configuration without generating a new preview. The preview therefore does not reliably describe the operation being submitted. The server must still validate source/target session eligibility and idempotency.
- **Recommended remediation:** Store the exact normalized request (and, preferably, a server-issued preview/version token) alongside the preview. Clear the preview whenever any request field or relevant prop changes. Enable Open only when the current normalized request exactly matches the preview request; submit the preview token if the API supports it.
- **Verification required:** Add tests that preview, change each request field in turn, and assert Open is disabled until a new preview is completed. Add a test for changes to `tenantId`, `institutionId` or `fromSessionId` while the wizard remains mounted. Verify that the open request is identical to the previewed request.

### Additional workflow observations

- `StaffRecordsPage.loadProfile()` uses `latestStaffIdRef` to prevent late profile and related-record responses from replacing the selected staff member's details. This is a positive control; it does not protect the separate directory loader.
- Institution and department lookup effects in `StaffRecordsPage` use active cleanup flags. The staff directory's tenant-wide list call does not currently receive the selected institution value as a request parameter; the institution selector currently updates the import/readiness context. The intended product meaning of that selector should be checked against the requirements before classifying this as a separate defect.
- `StaffImportModal` has a one-second object-URL revocation helper for generated downloads. Its template download path should continue to be checked against the shared download helper and the existing object-URL finding; no new finding was created from this targeted inspection.
- `PromotionRunModal` uses cancelled flags for institution/session lookup effects, which is a positive stale-response control. `PromotionWorkflowPanel` reloads a preview after decision/apply/undo actions, but its `load` callback has no explicit request-generation guard if the `runId` prop changes while mounted. Confirm whether this component is route-reused before elevating that observation; no additional finding was created in this pass.
- The leave-policy and leave-calendar loader risks remain covered by FE-UX-019. The carry-forward preview/apply context mismatch remains covered by FE-UX-030; neither was duplicated here.

### Updated progress

- [x] Targeted staff directory, profile, import, leave policy/calendar and academic rollover/promotion workflows retrieved.
- [x] Staff directory reverse-resolution gap documented as FE-UX-042.
- [x] Academic-year rollover preview/request mismatch documented as FE-UX-043.
- [ ] Complete full line-by-line review of remaining institution setup screens and modals.
- [ ] Review academic/staff administration modules against product requirements and API contracts.
- [ ] Continue shared design-system, responsive and accessibility review.
- [ ] Run focused regression tests after any authorized remediation; no application code has been changed in this pass.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. Two additional provisional Medium findings recorded; aggregate severity totals remain unchanged pending the existing finding-ID/count reconciliation. No application code changed.  
**Next review slice:** Continue through remaining institution-admin setup screens and shared design-system components, then complete keyboard/screen-reader and responsive validation.


## 61. Shared DataTable mobile-card keyboard semantics

### Files retrieved and reviewed in this pass

- `app/src/design-system/components/DataTable.tsx` (206 lines; full component retrieved)
- `app/src/design-system/components/DataTable.test.tsx` (186 lines; full test file retrieved)
- `app/src/design-system/components/Modal.tsx` and `Modal.test.tsx` (focus trap and test coverage targeted)
- `app/src/design-system/components/Tabs.tsx` and `Tabs.test.tsx` (full component/test retrieved)
- `app/src/design-system/components/ActionMenu.tsx` and `ActionMenu.test.tsx` (full component/test retrieved)
- `app/src/design-system/components/DateField.tsx`, `TextField.tsx`, `SelectField.tsx`, `Button.tsx`, `components.css` and `tokens.css` (targeted review of semantics, focus, responsive and reduced-motion rules)

### FE-A11Y-003 — Clickable mobile DataTable cards are focusable but not keyboard-operable by default

- **Severity:** Medium (keyboard and assistive-technology accessibility)
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/design-system/components/DataTable.tsx`
- **Evidence:**
  - The mobile card renderer at lines 158–164 creates each card as `<article role="listitem">`. When the source table row has an `onClick`, the article receives the click handler, a positive `tabIndex`, and the row's accessible label.
  - The card renderer copies the row's `onKeyDown` only if the caller supplied one. It does not itself implement Enter or Space activation, and it does not expose the interactive card as `role="button"`.
  - A source row with only an `onClick` therefore becomes a focusable list item that activates with pointer input but has no built-in keyboard activation. Screen readers are also told it is a list item rather than an actionable control.
  - The mobile-card test at lines 156–166 renders exactly this shape: a row with `aria-label` and `onClick`, then verifies only that clicking the list item invokes the callback. It does not assert button semantics or keyboard activation.
  - This is distinct from the previously recorded row-details-mode observation (section 8), which concerns the optional `rowDetails` dialog behavior in the desktop table path.
- **Impact:** Keyboard-only users may tab to a mobile record card but cannot activate it using the standard Enter/Space interaction. Screen-reader users may not be informed that the card is actionable.
- **Recommended remediation:** Render an appropriate interactive element for clickable mobile rows, or add button semantics and equivalent Enter/Space handling with correct prevention of Space scrolling. Preserve nested interactive controls and avoid double activation when a row contains links or buttons. Prefer a semantic button/link in the card structure where the design permits.
- **Verification required:** Extend the mobile DataTable test to assert the actionable role/name and verify Enter and Space invoke the row action exactly once. Also verify nested links/buttons retain their own action and do not trigger the row action.

### Additional shared-component observations

- `Modal.tsx` implements Escape dismissal, Tab/Shift+Tab focus wrapping, initial focus and focus restoration. Its current test file verifies accessible name/description, size and close-button activation, but does not exercise focus wrapping, Escape or restoration; add dedicated keyboard regression tests.
- `Tabs.tsx` implements horizontal ArrowLeft/ArrowRight and Home/End navigation, skips disabled tabs, and exposes tablist/tab/selected/controls semantics. The current test exercises ArrowRight and button-mode semantics; Home/End, reverse navigation, disabled-tab skipping and scroll-into-view remain untested.
- `ActionMenu.tsx` implements ArrowUp/ArrowDown, Escape and outside-click dismissal. It does not handle Tab/Shift+Tab dismissal or move focus to the first menu item on opening; the existing audit observation in section 8 already calls for full APG menu-button verification, so this remains a validation item rather than a duplicate finding in this pass.
- Shared CSS contains a global `:focus-visible` ring, field-specific focus/error styling, coarse-pointer adjustments and `prefers-reduced-motion: reduce` handling. This is positive baseline coverage, not proof of complete WCAG conformance across all pages.
- No application code or design-system implementation was changed. No tests were run during this source-inspection pass.

### Updated progress

- [x] Core shared component implementations and their colocated tests retrieved.
- [x] Mobile clickable DataTable card semantics documented as FE-A11Y-003.
- [ ] Complete APG keyboard verification for Modal, Tabs and ActionMenu using automated and manual keyboard testing.
- [ ] Validate representative mobile/tablet/desktop workflows with keyboard and screen-reader tooling.
- [ ] Continue remaining institution setup and academic/staff administration review.
- [ ] Reconcile the report's finding identifiers and aggregate counts before changing summary totals.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. One additional provisional Medium accessibility finding recorded; aggregate severity totals remain unchanged pending reconciliation. No application or design-system code changed.  
**Next review slice:** Continue remaining institution setup workflows and complete representative keyboard/screen-reader and responsive checks across shared components and high-risk administration pages.


## 62. Role coverage override guard — work type can change after selecting Withhold

### Files and requirements retrieved in this pass

- `app/src/features/institution-admin/components/roles/RolldownOverrideModal.tsx` (190 lines; full component retrieved)
- `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx` (899 lines; MissingRolesPage loader, override entry points and revoke flow targeted)
- `app/src/features/institution-admin/pages/InstitutionAdminPages.test.tsx` (746 lines; role-coverage tests targeted)
- `app/src/features/institution-admin/components/roles/StepInHistoryPanel.tsx` (60 lines; full component retrieved)
- `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx` (196 lines; full component retrieved)
- `app/src/features/institution-admin/components/roles/RolePermissionsModal.tsx` (110 lines; load/save flow targeted)
- `app/src/features/institution-admin/components/roles/PermissionPicker.tsx` (63 lines; full component retrieved)
- The role coverage UI was compared with the V4.0 role/permission workbook.

### FE-UX-044 — Role coverage form can submit WITHHOLD for an approval action after a work-type change

- **Severity:** Medium (policy guard and workflow integrity)
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/features/institution-admin/components/roles/RolldownOverrideModal.tsx`
- **Requirements evidence:**
  - `EDU360_V4.0_03_Master_Roles_and_Permission_Specification.xlsx`, sheet **Roll-down Rules**, row 17 (SET-4), limits University Admin changes to **OTHER (non-approval) actions only**.
  - The same workbook, sheet **Roles & Permissions Screens**, row 7 (RP-06), specifies that withholding is available for **non-approval only**.
  - The component's own dialog description at line 101 says approval responsibilities must always be assigned and only eligible operational work can be withheld.
- **Implementation evidence:**
  - Lines 36–37 hold `permissionKind` and `mode` independently.
  - Lines 128–129 allow the operator to choose Approval or Operational work.
  - Lines 137–140 disable the Withhold option only while `permissionKind === "APPROVE"`.
  - If the operator first chooses Operational work and selects Withhold, then changes Work type back to Approval, `mode` remains `"WITHHOLD"`. The selected option is disabled, but no change handler resets the selected mode and no validation rejects the combination.
  - Lines 74–80 submit the current `permissionKind` and `mode` directly to `rolldownService.createOverride`; there is no guard against `permissionKind === "APPROVE" && mode === "WITHHOLD"`.
  - The 746-line `InstitutionAdminPages.test.tsx` covers a normal role coverage override creation, but does not cover the invalid work-type transition. No colocated `RolldownOverrideModal.test.tsx` exists in the retrieved tree.
- **Reproduction:** Open Set role coverage override → select Operational work → select Withhold operational work → change Work type to Approval → enter a valid reason → submit. The frontend constructs and sends an Approval + WITHHOLD request.
- **Impact:** The UI can submit a role coverage configuration that contradicts the explicit policy rule that approval responsibilities cannot be withheld. Server-side validation must reject it, but the frontend should not offer or submit the prohibited combination. If the server accepts it, this is a substantive governance control failure; server behavior was not tested in this frontend pass.
- **Recommended remediation:** Enforce the invariant in the state transition and again at submit: when `permissionKind` changes to `APPROVE`, set `mode` to `ASSIGN`; also block submission if the combination is invalid. Prefer a derived disabled state plus an explicit submit guard, rather than relying only on a disabled option. Keep backend validation authoritative.
- **Verification required:** Add a component test for the exact transition above and assert `createOverride` is not called with `APPROVE/WITHHOLD`. Also test direct initial props with `initialPermissionKind="APPROVE"`, switching between work types, and the valid `OTHER/WITHHOLD` path. Verify the server independently rejects invalid combinations.

### Additional observations from the same role-administration slice

- `StepInHistoryPanel.tsx` uses an active cleanup flag for its tenant/refresh-key request and suppresses the panel on HTTP 403; this is a positive access-display and stale-response control.
- `RolePermissionsModal.tsx` clears selection/standard-role/confirmation state when its role identity changes and uses an active flag for the detail fetch. Save/reset handlers still need dedicated tests for closing or switching roles while a mutation is pending; this is already called out in section 9 and is not duplicated.
- `CreateCustomRoleModal.applyTemplate()` filters copied actions against the current user's allowed action set, but overlapping template lookups are not generation-scoped. A delayed response for an earlier selected template could overwrite the action selection/note for the latest template. This remains a candidate pending a focused deferred-promise test.
- `MissingRolesPage.fetchRolldown()` commits map and override results without a request-generation guard. Tenant changes or overlapping reloads may allow stale data to commit; this is queued for a separate scope/reachability check and was not added as a duplicate of existing cross-module stale-request findings in this pass.
- No application code was changed and no tests were run in this source-inspection pass.

### Updated progress

- [x] Retrieved and targeted-reviewed the institution register/governance page, role permissions page, Missing Roles page and related role modals.
- [x] Compared the role coverage UI against the V4.0 role/permission workbook's Roll-down Rules and RP-06 requirements.
- [x] Documented the prohibited Approval + WITHHOLD state transition as FE-UX-044.
- [ ] Complete remaining line-by-line review of InstitutionAdminPages and its four exported page workflows.
- [ ] Complete full review of institution creation, governance decision, ID-format and leave-approver modal validation/async behavior.
- [ ] Test role editor, role permissions, step-in and custom role flows against the full role/action workbook and server permission evaluator.
- [ ] Continue keyboard/screen-reader and responsive verification for high-risk administration workflows.
- [ ] Reconcile all finding IDs and aggregate totals before revising the report summary.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. One additional provisional Medium policy/workflow finding recorded; aggregate severity totals remain unchanged pending reconciliation. No application code changed.  
**Next review slice:** Finish InstitutionAdminPages and its remaining governance/creation workflows, then compare the academic/staff forms and route actions against the V4.0 product and permission specifications.


## 63. Institution register loader is not scoped to the latest tenant/request

### Files retrieved and reviewed

- `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx` (899 lines; InstitutionsPage loader, activation action, readiness state and modal integration targeted)
- `app/src/features/institution-admin/pages/InstitutionAdminPages.test.tsx` (746 lines; institution register and governance tests targeted)
- `app/src/features/institution-admin/api/institutionService.ts` (institution list, activation, block-request, block-decision and ID-format methods targeted)
- `app/src/features/institution-admin/api/leaveApproverService.ts` (go-live readiness and principal/VC approver methods targeted)
- `BlockRequestModal.tsx`, `GovernanceDecisionModal.tsx`, `InstitutionIdFormatsModal.tsx`, and `PrincipalLeaveApproverModal.tsx` (full component source retrieved)

### FE-UX-045 — Institution register and readiness requests can commit stale tenant data

- **Severity:** Medium (tenant-context integrity and workflow correctness)
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx`
- **Implementation evidence:**
  - `InstitutionsPage.fetchInstitutions` is memoized by `tenantId` and requests `institutionService.listInstitutions(tenantId)`, then unconditionally writes `data.items` into the page's `institutions` state.
  - The same function subsequently requests `leaveApproverService.getGoLiveCheck(tenantId)` and unconditionally writes either the readiness result or its error state.
  - There is no request-generation token, cancellation signal, or captured-tenant/current-tenant comparison before these state commits. The `finally` block also unconditionally clears `loading`.
  - The effect starts a new loader when the tenant-bound callback changes, but starting a new request does not prevent an earlier request from committing later.
  - The page's retry control invokes the same loader, so overlapping retry/initial loads have the same ordering risk.
  - Existing institution-page tests cover initial loading, creation, activation, block requests/decisions, and readiness warnings. The retrieved test coverage does not exercise reverse-resolved list/readiness requests or a tenant change while a request is pending.
- **Reproduction / failure mode:** Start an institution-list request for tenant A, change the authenticated tenant to tenant B (or start a later retry), allow B's request to resolve first, then resolve A's request. The older result can overwrite the current institution rows. The readiness request has the same race and can display blockers belonging to the wrong tenant. If an earlier request resolves last, it can also clear the loading indicator while the newer request remains pending.
- **Impact:** Institution names, statuses, and statutory go-live blockers can be displayed from a stale tenant/request context. This is a UI state-integrity issue; the API calls themselves remain tenant-scoped, and this review did not establish a backend authorization bypass or cross-tenant data disclosure at the API layer.
- **Recommended remediation:** Scope each loader invocation to a monotonically increasing request generation and captured tenant ID. Before committing list data, readiness data, errors, or loading state, confirm that the invocation is still the latest and that its tenant still matches. Clear tenant-specific institution/readiness state when the tenant changes. Consider separating list and readiness loading so a readiness retry does not unnecessarily reload the institution register.
- **Verification required:** Add deferred-promise tests that resolve tenant A after tenant B and assert that only B's rows/readiness remain visible. Add overlapping retry tests with reverse resolution and verify stale requests cannot clear the current loading state. Test the list-success/readiness-failure and list-failure paths independently.

### Modal and governance observations

- `BlockRequestModal` requires a nonblank trimmed reason and disables Cancel while its request is pending. The form itself has no request-identity guard; parent integration currently supplies a selected institution and closes on successful submission.
- `GovernanceDecisionModal` defaults the decision to Approve Block and permits optional notes. The page exposes Review Block Decision for every institution row in the administrator action set, not only rows whose status visibly indicates a pending block request. The backend's eligibility/state-transition enforcement was not inspected in this pass; confirm against the V4.0 workflow and server contract before treating this as a defect.
- `InstitutionIdFormatsModal` uses an active flag for its load effect, preventing a prior institution's GET response from committing after the effect is cleaned up. Its save handler does not capture/validate the institution identity after awaiting the PUT; switching institution while a save is pending could allow the saved response to update the modal's local formats state and invoke the parent callback for the now-selected context. This is a candidate for a focused deferred-mutation test, not yet a separate finding.
- `PrincipalLeaveApproverModal` uses a cancellation flag for candidate lookup and clears the selected candidate when tenant, institution, or approver kind changes. The candidate lookup's effect dependencies are keyed by tenant ID, institution ID, and approver kind. Save completion is not similarly identity-guarded if the modal is switched while a mutation is pending; verify the modal's close/switch behavior with a deferred mutation test.
- `InstitutionUsersPage` is an explicit unavailable-state screen and does not offer unsupported user-creation actions; this is an honest capability boundary.
- The page's `canManageInstitutions` / `canSetVcApprover` checks combine tenant action checks with role-code fallback logic. This needs full comparison against the V4.0 permission matrix and server-side authorization; no bypass was demonstrated from this UI inspection alone.

### Verification status

- No application code was changed.
- No tests were run in this source-inspection pass.
- Findings and candidate observations remain provisional pending requirements reconciliation and focused regression tests.

### Updated progress

- [x] Retrieved the institution register, governance decision, block-request, ID-format and principal leave-approver source files.
- [x] Reviewed institution list/readiness request lifecycle and existing institution-page tests.
- [x] Recorded the tenant/request stale-commit risk as FE-UX-045.
- [ ] Complete full line-by-line review of the four exported InstitutionAdminPages workflows and their modal integration.
- [ ] Compare governance decision eligibility and modal state transitions against the V4.0 product workflow and API specifications.
- [ ] Add deferred-response tests for institution register/readiness and pending modal mutations.
- [ ] Compare academic/staff forms and route actions against the V4.0 product and permission specifications.
- [ ] Continue keyboard/screen-reader and responsive verification for high-risk administration workflows.
- [ ] Reconcile all finding IDs and aggregate totals before revising the report summary.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. One additional provisional Medium stale-request finding recorded; aggregate severity totals remain unchanged pending reconciliation. No application code changed.  
**Next review slice:** Complete the InstitutionAdminPages governance and role-management workflows, then continue the academic/staff requirements-to-UI comparison.


## 64. Custom-role template selection can be overwritten by an older lookup

### Files and requirements reviewed

- `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx` (196 lines; full component)
- `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx` (RolesPermissionsPage template wiring and create-modal integration targeted)
- `app/src/features/institution-admin/pages/InstitutionAdminPages.test.tsx` (custom-role creation test targeted)
- `EDU360_V4.0_03_Master_Roles_and_Permission_Specification.xlsx`, sheets **Custom Role Governance** and **Template Governance** (CR-07 and template-selection rules)

### FE-UX-046 — An earlier template lookup can overwrite the currently selected role draft

- **Severity:** Medium (role configuration integrity)
- **Status:** Open; provisional; no remediation applied
- **File:** `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx`
- **Requirements evidence:**
  - **Custom Role Governance**, CR-07: selecting a template copies a draft profile; it never assigns a user or grants access.
  - **Template Governance**, Selection: selecting a template copies a draft role profile and does not assign a person or grant effective access.
  - The same sheet requires customisation to remain within administrator authority, tenant/institution ownership, active scope and reserved security restrictions.
- **Implementation evidence:**
  - `applyTemplate(roleDefinitionId)` stores the selected template ID, clears the template note, and requests `roleAssignmentService.getRole(tenantId, roleDefinitionId)`.
  - When that promise resolves, the function unconditionally sets `actionCodes` and `templateNote`; there is no request generation, cancellation, or comparison with the currently selected `templateId`.
  - Selecting the blank template option immediately resets `actionCodes` to [`USER_VIEW`], but does not invalidate an earlier pending template request.
  - Selecting template A and then template B can therefore allow A's slower response to overwrite B's permissions. Selecting No template while A is pending can likewise repopulate the draft with A's permissions after the UI has reset to the blank template.
  - The retrieved page test verifies blank-template custom-role creation. No colocated `CreateCustomRoleModal.test.tsx` exists in the current branch tree, and the retrieved test does not cover template selection or reverse-resolved requests.
- **Reproduction:** Open Create role → select template A → before its lookup resolves, select No template (or template B) → resolve A's request last. The permission picker can show A's actions while the template selector shows No template (or B).
- **Impact:** The operator can unknowingly create a custom role with permissions from a different template than the one currently displayed. The permissions remain visible in the picker and the operator must submit explicitly; this is not an automatic grant or assignment. Nevertheless, the mismatch can cause an incorrect role profile to be saved.
- **Recommended remediation:** Increment a request-generation token for every template selection, including the blank option. Only apply lookup results/errors if the generation and selected template ID still match. Reset template note/error consistently when changing selection. Consider disabling template selection while a lookup is pending only if that interaction is acceptable; generation-scoped results are still required.
- **Verification required:** Add deferred-promise component tests for A→No template and A→B with reverse resolution. Assert the selected template, permission picker contents and note always correspond to the latest selection. Also verify a failed stale lookup does not surface an error for the current template.

### Related role-page observation

- `RolesPermissionsPage.fetchRoles` uses parallel role-list and hierarchy requests and unconditionally commits the results and loading/error state. It has no request-generation or tenant-identity guard. A tenant switch or overlapping reload can allow stale role data to commit. This is recorded as a related stale-request validation item; it is not separately counted here to avoid inflating findings before cross-module deduplication against FE-UX-045 and existing stale-response findings.
- The V4.0 workbook's RP-01 to RP-03 rules distinguish standard-role read-only behavior, custom-role management, and template-based draft creation. This pass did not complete a full row-by-row permission matrix comparison for every role screen.
- No application code was changed and no tests were run in this source-inspection pass.

### Updated progress

- [x] Completed full source review of `CreateCustomRoleModal.tsx` and targeted review of its page wiring and existing creation test.
- [x] Compared template-selection behavior with CR-07 and Template Governance requirements.
- [x] Recorded the stale template-selection race as FE-UX-046.
- [ ] Add deferred-response tests for template changes and stale role-page requests.
- [ ] Complete RP-01 through RP-08 screen-by-screen comparison against the V4.0 workbook and relevant route permissions.
- [ ] Continue academic/staff requirements-to-UI comparison.
- [ ] Continue keyboard/screen-reader and responsive verification for high-risk administration workflows.
- [ ] Reconcile all finding IDs and aggregate totals before revising the report summary.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. One additional provisional Medium role-configuration finding recorded; aggregate severity totals remain unchanged pending reconciliation. No application code changed.  
**Next review slice:** Complete the remaining role-screen permission comparison and then proceed with academic/staff workflow requirements traceability.


## 65. V4.0 RP-01 through RP-08 screen traceability — role catalogue, assignment and delegation gaps

### Source baseline

Compared the current frontend against the exact rows in workbook sheet **Roles & Permissions Screens** (RP-01 to RP-08), plus **Custom Role Governance**, **Template Governance**, **Role Lifecycle & Audit**, **Delegation & SoD Rules**, and **Permission Codes** in `EDU360_V4.0_03_Master_Roles_and_Permission_Specification.xlsx`.

Relevant implementation inspected:
- `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx` (RolesPermissionsPage, MissingRolesPage; targeted)
- `app/src/features/institution-admin/components/roles/PermissionPicker.tsx` (full, 63 lines)
- `app/src/features/institution-admin/components/roles/RolePermissionsModal.tsx` (full, 110 lines)
- `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx` (full, 196 lines)
- `app/src/features/institution-admin/components/roles/RetireCustomRoleModal.tsx` (full, 76 lines)
- `app/src/features/institution-admin/components/roles/RolldownOverrideModal.tsx` (full, 191 lines)
- `app/src/features/institution-admin/api/roleAssignmentService.ts` (full, 135 lines)
- `app/src/features/institution-admin/api/approvalDelegationService.ts` (full, 144 lines)
- `app/src/features/user-management/pages/UserManagementPages.tsx` (UserListPage and UserDetailPage targeted)
- `app/src/components/common/PersonRolesCard.tsx` (full, 86 lines)
- `app/src/features/approvals/pages/ApprovalInboxPage.tsx` (full, 220 lines)

### FE-UX-047 — Tenant role catalogue and detail screens omit required V4.0 information

- **Severity:** Medium (administrative visibility and role-governance completeness)
- **Status:** Open; requirements traceability gap
- **Files:** `InstitutionAdminPages.tsx`, `RolePermissionsModal.tsx`, `PermissionPicker.tsx`
- **Workbook requirements:**
  - RP-01 requires every standard and custom role to show name, level, origin, status, holder count and sensitive flag, with filters for level, status and sensitivity.
  - RP-02 requires role actions grouped by module with phase, “Limited to”, sensitive flag and “Never allowed”; it also requires the matrix-letter summary and holders.
- **Implementation evidence:**
  - The tenant RolesPermissionsPage table renders role name, level, standard/custom type, status, “Who can assign it”, and actions. It filters by text and level only. It does not render holder count or sensitive flag and does not provide status or sensitive filters.
  - The list empty state is “No roles yet” with a school-oriented description, rather than the RP-01 specified “No custom roles yet” state; verify intended standard-role catalogue semantics for a tenant with no custom roles before changing copy.
  - RolePermissionsModal passes selected action codes into PermissionPicker. PermissionPicker groups codes by `permissionGroup` and shows labels, search and selected counts. It does not render phase, “Limited to”, sensitive flag, “Never allowed” explanations, matrix-letter summaries or role holders.
  - StandardRoleDetail exposes holderCount, but the modal uses it only in the save/reset confirmation message; the tenant role list does not show it. Custom-role detail response is typed as actionCodes without the RP-02 metadata.
- **Impact:** Administrators cannot use the tenant role screens to perform the full comparison and governance review specified by RP-01/RP-02. The action picker is useful for editing, but it is not a substitute for the required role-detail governance view.
- **Recommended remediation:** Extend the role list/detail view model and UI from the authoritative Action List metadata. Add RP-01 holder/sensitive fields and filters; show the RP-02 action metadata and matrix summary, while preserving the Action List as the controlling permission source (D-003/RL-05). Do not infer missing metadata from action-code labels.
- **Verification required:** Fixture tests for role rows with mixed sensitivity/status/holder counts; detail tests proving metadata and Never-allowed state are visible and not editable; tests that all required filters compose correctly.

### FE-UX-048 — Tenant custom-role lifecycle does not expose the separate activation operation

- **Severity:** Medium (role lifecycle / access governance)
- **Status:** Open; implementation gap against V4.0 baseline recommendation
- **Files:** `InstitutionAdminPages.tsx`, `CreateCustomRoleModal.tsx`, `RetireCustomRoleModal.tsx`, `roleAssignmentService.ts`
- **Workbook requirements:**
  - RP-03: “save draft → activate are separate”; every change audited.
  - CR-08: saving, activating and assigning a role are separate audited operations (V4.0 recommendation; referenced Role and Permission Management Rules source was not supplied).
  - Template Governance: activation and assignment are separate operations and require their own authorization and audit events.
  - Role Lifecycle & Audit recommends Draft → Active → Inactive → Archived; it notes the current data model today holds ACTIVE / RETIRED and marks the broader lifecycle as a V4.0 recommendation.
- **Implementation evidence:**
  - CreateCustomRoleModal calls `createCustomRole` and immediately reports the new role as created; it does not present a draft-save/activation sequence.
  - RolesPermissionsPage offers Create role and Retire for active custom roles. It does not expose an activation action for a DRAFT custom role.
  - `roleAssignmentService.ts` exposes create, get/update actions and retire methods, but no tenant custom-role activate or deactivate method.
  - `RoleDefinitionStatus` includes DRAFT, ACTIVE, INACTIVE, RETIRED and ARCHIVED, but the tenant UI's lifecycle actions do not cover those states.
- **Qualification:** The workbook labels CR-08 and the fuller lifecycle states as V4.0 recommendations, not all as already-approved requirements. The separately referenced Role and Permission Management Rules document was not among the supplied sources. This is therefore recorded as a V4.0 baseline/recommendation gap, not a claim that an approved backend contract is violated.
- **Impact:** The tenant UI cannot demonstrate the specified separation between saving a draft role and activating it. A role returned in DRAFT state may have no available activation path in this screen.
- **Recommended remediation:** Confirm with product/governance owners whether CR-08 and the recommended lifecycle are in scope for this release. If adopted, add explicit activation/deactivation service operations and state-aware UI with confirmation and audit evidence; do not conflate activation with assignment.
- **Verification required:** Tests for DRAFT → ACTIVE, ACTIVE → INACTIVE, historical retention and assignment denial for non-active roles, plus audit-event assertions at the API/integration layer.

### FE-UX-049 — Person-level role assignment UI hard-codes institution scope and omits effective dates

- **Severity:** Medium (assignment scope and lifecycle completeness)
- **Status:** Open; requirements traceability gap
- **Files:** `app/src/components/common/PersonRolesCard.tsx`, `app/src/features/institution-admin/api/roleAssignmentService.ts`
- **Workbook requirements:**
  - RP-04 requires user, role, scope (tenant / institution / department), effective dates and current assignments.
  - RP-04 action codes are ROLE_ASSIGN, ROLE_ASSIGN_NON_SENSITIVE and USER_DEACTIVATE; nobody changes their own roles; IT roles see only non-sensitive roles (MX-04).
  - SD-06 requires delegation only for set dates, and is a separate workflow.
- **Implementation evidence:**
  - PersonRolesCard displays active assignments with role, “Where” and start date, and allows ending an assignment.
  - Its Give another role action always submits `scopeType: "INSTITUTION"`; the UI has no tenant or department scope selection and no effective-from/effective-to inputs.
  - The component does not display effectiveTo or ended assignments; its visible table filters to ACTIVE only.
  - `AssignRoleRequest` and `UserRoleAssignmentItem` types support tenant/institution/department scopes and effective dates, but the component does not expose those fields.
  - The card's local UI does not itself check whether the target user is the signed-in user or filter non-sensitive roles for IT users; the inspected source does not establish whether the backend enforces these restrictions.
- **Impact:** The visible person-level assignment path is narrower than RP-04 and does not let an administrator configure the full scope/date tuple or review historical/current assignment lifecycle in one place.
- **Recommended remediation:** Build assignment controls from the active role's authorized scopes and assignment contract; expose effective dates and assignment history. Confirm and test server-side enforcement of self-role-change and IT non-sensitive-role restrictions. Do not treat frontend hiding as authorization.
- **Verification required:** Tests for all supported scopes, effective date boundaries, ended assignment history, self-assignment denial and IT non-sensitive-role restrictions.

### RP-07 delegation workflow — implementation not located in the inspected frontend

- Workbook RP-07 specifies an approver-facing delegation screen, date-bounded delegation, same-or-higher role or designated deputy, no re-delegation and merit-list exclusion.
- `approvalDelegationService.ts` exposes listEligibleDelegates, listDelegations, createDelegation and cancelDelegation API methods, but the current frontend tree search and inspected approval inbox did not locate a corresponding delegation-management component or route. ApprovalInboxPage supports decision handling and explains that the server rechecks delegation, but it is not a delegation management screen.
- This is an **unverified UI coverage gap**, not yet assigned a new FE finding. A route-level audit is still needed to confirm there is no implementation under a generic route/component name.
- SD-06 to SD-08 remain mandatory requirements for the eventual UI and server validation: date-bounded delegation, same-or-higher/designated deputy, no re-delegation, merit-list exclusion; DPO-specific restrictions also apply.

### RP-05 and RP-08 remain open for dedicated traceability

- UserDetailPage includes PersonRolesCard, which lists a user's active role assignments, but the inspected component does not present a consolidated “what this user can do now” view of effective actions, delegations and roll-down rights with a source for each right as RP-05 requires.
- The inspected tree includes platform audit-log UI, but that alone does not establish the tenant DPO/Audit Officer read-only RBAC mapping and role/assignment/roll-down history review specified by RP-08.
- No finding is added for RP-05/RP-08 until their routes, permissions and any shared audit components are traced end-to-end.

### RP-06 cross-check against existing findings

- The current MissingRolesPage shows default stand-in role, context, work kind, preference and override state; it also states that live role-holder assignments are not included in this view.
- RP-06 requires unresolved rows first with a warning, per-institution and university-wide missing-role coverage, who acts now, the path and how the coverage is handled. The visible screen does not present the full acting path/holder resolution model in the inspected component.
- FE-UX-044 already records the approval-withhold transition defect; FE-UX-045 records the stale tenant/request loader race. Keep these IDs and avoid creating duplicate findings for the same issues.

### Updated progress

- [x] Reopened the V4.0 role/permission workbook and extracted RP-01 through RP-08 and supporting governance rules.
- [x] Compared tenant role catalogue, permission detail, custom-role create/retire, person-level assignment and role coverage UI against RP-01/RP-02/RP-03/RP-04/RP-06.
- [x] Recorded FE-UX-047, FE-UX-048 and FE-UX-049; existing FE-UX-044/045/046 retained.
- [ ] Complete route-level search for RP-07 delegation UI.
- [ ] Trace RP-05 effective user access and RP-08 DPO/Audit Officer review screens end-to-end.
- [ ] Verify server-side enforcement and audit events for role lifecycle, assignment, delegation and self-role-change constraints.
- [ ] Continue academic/staff workflow requirements traceability.
- [ ] Reconcile finding IDs and aggregate totals before revising report summary.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. Three additional Medium requirements-traceability findings recorded; RP-07 is an unverified UI coverage gap; RP-05/RP-08 require dedicated route-level tracing. No application code changed. No tests run in this pass.  
**Next review slice:** Complete route-level RP-05/RP-07/RP-08 tracing, then continue academic and staff workflow comparisons.


## 66. RP-05 / RP-07 / RP-08 route trace and delegation contract verification

### Files and requirements reviewed

- `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx` — `DelegationsApprovalsPage` (lines 3112–3548; full component review)
- `app/src/features/institution-admin/pages/InstitutionSetupPages.test.tsx` — delegation creation and bulk approval tests (targeted)
- `app/src/features/institution-admin/api/approvalDelegationService.ts` (full, 144 lines)
- `api/src/main/java/com/edu360/api/approval/ApprovalDelegationService.java` (bulk/delegation rules targeted)
- `app/src/layout/navigationConfig.ts`, `app/src/routes/Routes.tsx`, `app/src/routes/tenantRouteActions.ts` (role/access/audit route trace)
- `app/src/features/user-management/pages/UserManagementPages.tsx` and `app/src/components/common/PersonRolesCard.tsx` (UserDetailPage and role card targeted)
- `app/src/features/platform/components/observability/AuditLogView.tsx` (platform audit UI targeted)
- V4.0 workbook: **Roles & Permissions Screens** RP-05, RP-07, RP-08; **Delegation & SoD Rules** SD-06 to SD-08; **Permission Codes**; **Custom Role Governance**.

### FE-UX-050 — Bulk approval UI offers a rejection mode that the API explicitly prohibits

- **Severity:** Medium (predictable failed action / workflow-contract mismatch)
- **Status:** Open; confirmed frontend/API contract mismatch
- **Files:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx`, `app/src/features/institution-admin/api/approvalDelegationService.ts`
- **Requirements and API evidence:**
  - The backend `ApprovalDelegationService.bulkDecide` documents D5 bulkApprove as approvals only and explicitly rejects any decision other than `APPROVED` with `NOT_BULK_ELIGIBLE`: “Only approvals can be decided in bulk; rejections never are”.
  - The same backend service pre-rejects a batch containing merit-list or Data Protection Officer items; Rule C12 says these are individual decisions and never bulk-approved.
  - The frontend `ApprovalInboxItem` includes `processCode`, but the bulk selector maps every inbox item with an ID into a checkbox; it does not filter merit-list or Data Protection Officer items.
- **Implementation evidence:**
  - `DelegationsApprovalsPage` exposes a Decision select with both `APPROVED` (“Approve all selected requests”) and `REJECTED` (“Reject all selected requests”).
  - `handleBulkDecision` forwards the selected decision to `approvalDelegationService.bulkDecide` without a client-side guard for `REJECTED`.
  - The backend rejects bulk rejection before processing any item. It also pre-validates all IDs and rejects the batch if any selected item is a merit-list or DPO approval.
  - The UI's bulk list is built from all `inboxItems`; the row label shows approver role and step only, not process category or bulk eligibility.
  - Existing tests prove a valid approval batch succeeds but do not exercise the exposed rejection option or non-bulk-eligible process categories.
- **Reproduction:** Open Delegations & approvals, select one or more pending requests, choose “Reject all selected requests”, then Apply bulk decision. The API rejects the request as not bulk eligible. Alternatively, mix a merit-list or DPO request into a batch; backend pre-validation rejects the entire batch.
- **Impact:** The UI advertises an operation that is guaranteed to fail under the current API contract. The absence of eligibility cues also permits one prohibited item to invalidate an otherwise valid approval batch.
- **Recommended remediation:** Remove the REJECTED option from the bulk decision selector and keep rejection as an individual inbox action. Exclude merit-list and DPO items from bulk selection using authoritative process metadata, and explain why they require individual review. Retain backend validation as the security boundary.
- **Verification required:** Component tests assert the bulk selector offers only APPROVED; merit-list and DPO requests are not selectable for bulk; a valid mixed inbox can still bulk-approve eligible items; individual rejection remains available with a required remark.

### FE-UX-051 — RP-07 admin view-only delegation visibility is not implemented in the inspected page/API contract

- **Severity:** Medium (delegation oversight / requirements coverage)
- **Status:** Open; confirmed RP-07 coverage gap in the inspected frontend and service contract
- **Files:** `DelegationsApprovalsPage`, `approvalDelegationService.ts`, backend `ApprovalDelegationService.java`
- **Workbook requirement:** RP-07 says “Every approver (own); Admins (view)” and describes own approvals handed to someone for set dates.
- **Implementation evidence:**
  - The page loads delegations using `listDelegations(tenantId)` and renders them under “My active delegations”.
  - Backend `listDelegations(tenantId, currentUserId)` queries `findByIdTenantIdAndDelegatorUserId(tenantId, currentUserId)`; it returns only delegations created by the current user.
  - The page has no separate administrator read-only list or filter for delegations created by other approvers.
  - The page's create/cancel controls are tied to the current user's `APPROVAL_DELEGATE` permission; the route is gated by `APPROVAL_DELEGATE` or `APPROVAL_BULK` (via `TENANT_ROUTE_ACTIONS.delegations`), rather than a distinct admin-view capability.
- **Impact:** The specified administrator oversight view is not demonstrated. A tenant administrator who is not the delegator cannot use this page/service path to review other approvers' delegations.
- **Recommended remediation:** Confirm the intended administrator-view permission and scope with governance owners, then add a separate read-only endpoint/query and UI view for in-scope administrators. Keep the personal “My delegations” view separate; do not expose cancellation or creation controls to view-only administrators.
- **Verification required:** Tests for an approver viewing their own records, an authorized administrator viewing only in-scope delegation records without mutation controls, and an unrelated administrator receiving no records/access.

### RP-05 effective user access — partial implementation, full requirement not met

- `UserDetailPage` renders `PersonRolesCard`, which shows a user's active role assignments and scope/start date. The card does not resolve the effective action set, delegations in force, acting-for/roll-down grants or the source of each effective right.
- `tenantPermissionsService.reload()` loads `/me/permissions` for the signed-in user, not an arbitrary target user. It cannot by itself satisfy RP-05's user-specific access review.
- RP-05 requires a read-only explanation of what one user can do now and whether each right comes from a role, delegation or roll-down. This is a requirements coverage gap; no separate finding assigned in this pass pending API contract and route review.

### RP-08 access review and role audit — no tenant RBAC review screen located in the traced route/navigation surface

- RP-08 requires DPO/Audit Officer read-only comparison of live permissions with the matrix and custom roles, plus role, assignment and roll-down history.
- The traced tenant navigation exposes Roles & permissions, Missing roles and Delegations & approvals, but no dedicated access-review or tenant role-audit route. The only audit-log route found in the traced route/navigation files is `/platform/audit`, gated by platform audit permissions and described as platform actions.
- The platform audit view is not evidence of the tenant-scoped DPO/Audit Officer RP-08 workflow. No dedicated tenant RBAC comparison/history page was located in this route trace.
- This is recorded as an **unverified implementation coverage gap**, not a confirmed absence across every possible shared component or API surface. Continue tracing data-protection routes and audit APIs before assigning a separate finding.

### Correction to Section 65

Section 65 described RP-07 as “implementation not located”. That statement was premature: the current branch does contain `DelegationsApprovalsPage` at `/university/setup/delegations`. This section supersedes that specific statement. The page supports date-bounded delegation and personal delegation management; FE-UX-051 concerns the separate RP-07 administrator view-only requirement, not absence of the entire workflow.

### Updated progress

- [x] Located and reviewed the RP-07 delegation page and its route gate.
- [x] Confirmed date-bounded delegation inputs and eligible-delegate lookup; the existing test covers a successful bounded delegation.
- [x] Compared bulk approval UI behavior with backend D5 and Rule C12 exclusions; recorded FE-UX-050.
- [x] Compared personal delegation list/API behavior with RP-07 administrator view-only requirement; recorded FE-UX-051.
- [x] Traced RP-05 UserDetailPage/PersonRolesCard and the signed-in-user permissions endpoint; documented remaining effective-access gap.
- [x] Traced tenant navigation/routes against RP-08; no dedicated tenant RBAC review route located in this pass.
- [ ] Trace tenant Data Protection routes and audit API coverage for RP-08.
- [ ] Verify server-side role/assignment/delegation audit history and in-scope administrator view contract.
- [ ] Continue academic/staff workflow requirements traceability.
- [ ] Reconcile finding IDs and aggregate totals before revising report summary.

**Last updated:** 2026-12-04  
**Current audit state:** Ongoing. Two additional Medium findings recorded (FE-UX-050 and FE-UX-051). RP-05 and RP-08 remain requirements coverage gaps pending API/route trace. No application code changed. No tests run in this pass.  
**Next review slice:** Trace tenant Data Protection/audit routes and then continue academic-year, promotion, attendance and staff workflow comparisons.


## Section 67 — Design-system foundation and shared component batch DS-01

**Scope:** 15 files fetched from and reviewed against `sprint-3-development`, including the complete 423-line token stylesheet and 14 shared React components. No application code was changed and no tests were run.

### Files reviewed in full
- `app/src/design-system/tokens.css` (423 lines)
- `app/src/design-system/components/Badge.tsx` (27)
- `Button.tsx` (60)
- `CheckboxField.tsx` (39)
- `DateField.tsx` (9)
- `DateTimeField.tsx` (8)
- `EmptyState.tsx` (25)
- `ErrorState.tsx` (27)
- `Kicker.tsx` (7)
- `LinkButton.tsx` (13)
- `PageHeader.tsx` (29)
- `Panel.tsx` (26)
- `PasswordField.tsx` (34)
- `PermissionDeniedState.tsx` (35)
- `Spinner.tsx` (18)

### Verified observations
1. The token stylesheet defines primitive and semantic colour tiers, typography, spacing, radius, control dimensions, elevation, z-index and motion tokens. It also contains legacy/EDS compatibility aliases. Some semantic alias names (including `--color-border` and `--color-text-secondary`) are declared more than once; the later declarations currently resolve to the same semantic targets, so this is redundant cascade ownership rather than a proven visual defect. Cross-file usage must be checked before assigning a finding.
2. Dark values are implemented both in an OS-preference media query and in an explicit `[data-theme="dark"]` block. The source comment says the dark semantic mapping was proposed in the master specification; the live app theme provider and rendered states must be checked before treating activation as intended or unintended.
3. `Button` centralizes five explicit variants and three sizes, uses literal class mappings for Tailwind compatibility, and disables itself while busy. `Badge` provides five semantic tones. These are existing shared primitives and should be evaluated as candidate standards, not presumed complete standards.
4. `DateField` and `DateTimeField` delegate to `TextField`, providing a single field implementation for those input types. `CheckboxField` associates a supplied ID with its label and composes helper text into `aria-describedby`.
5. `PageHeader` provides a common title/description/actions structure. `EmptyState` and `PermissionDeniedState` share the EDS empty-state class family but represent different semantics; permission denial uses a polite status announcement.
6. `ErrorState` uses `role="alert"`, but its optional action spacing is applied through an inline style rather than a token-backed class. This is a consistency candidate; inspect the stylesheet and usage before deciding whether it merits an issue.
7. `Panel` uses the `app-panel` class family rather than the `eds-panel` naming convention used by several other shared components. Determine whether it is an intentional legacy surface or a parallel implementation by inspecting CSS and consumers.
8. `PasswordField` contains its own show/hide state and derives required-label wording by checking whether the label string contains an asterisk. Review consumer conventions and the alternative text-field pattern before recommending standardization.
9. `Spinner` uses a status role and visible loading label; `Kicker` and `LinkButton` are narrow presentation primitives with explicit responsibilities.

### Findings
- No new issue ID assigned in this batch. The token aliases, inline spacing, and legacy panel naming are retained as cross-file consistency candidates pending inspection of `components.css`, theme wiring and consumers. This avoids promoting isolated observations into unsupported defects.

### Progress
- [x] Complete token stylesheet reviewed.
- [x] Shared component batch DS-01 reviewed.
- [ ] Complete `components.css` review.
- [ ] Review all remaining design-system components, component tests and utilities.
- [ ] Compare actual consumers across platform, auth, landing, tenant, staff, student, guardian and shared UI modules.
- [ ] Continue full-app tracker in the required sequence.

**Last file finished:** `app/src/design-system/components/Spinner.tsx`  
**Next file:** `app/src/design-system/components.css`  
**Tracker:** 15 of 746 files marked Read fully (2.01%).  
**Tests:** None run.  
**Application code changes:** None.


## Section 68 — Complete shared component stylesheet review (DS-02)

**File:** app/src/design-system/components.css  
**Branch snapshot:** sprint-3-development; blob 178705322cc0559d9348f24e7fc38552cf43fb7f  
**Review scope:** all 4,885 lines fetched in consecutive ranges and inspected. No application code changed; no tests run.

### Stylesheet architecture and consistency observations

- The file is a single large global stylesheet combining foundational EDS styles, auth, application shell/navigation, platform console, tenant-specific overrides, dashboard compositions, staff, profile, approval, timetable, attendance and other feature-specific styles. It is the main shared style source but also acts as a feature stylesheet for many unrelated modules.
- Foundational controls include .eds-button variants, .eds-badge tones, .eds-field controls, focus-visible treatment, disabled/error states, reduced-motion overrides and coarse-pointer target sizing. These are candidates for baseline shared patterns, subject to consumer comparison.
- Multiple parallel component families exist: .eds-*, .app-*, .po-*, .app-approval-*, .app-profile-*, .role-preview-*, .kpi*, .hero*, .att-* and .timetable-*. Several implement overlapping concepts such as cards, empty states, badges/status indicators, tabs, search/filter rows, dialogs, forms and tables.
- Repeated later definitions override or extend earlier definitions. Verified duplicate selector locations: .eds-empty-state at lines 280 and 2173; .eds-error-state at 304 and 2202; .eds-page-header at 321 and 342; .app-nav--more-below at 815 and 4391. Effective styling depends on cascade order.
- Modal, table and form rules are layered through generic app classes, responsive normalization, tenant-shell scoping and portalled-modal selectors. This is partly intentional for compatibility, but the effective contract must be checked with markup and runtime theme wiring before consolidation.
- Search/filter patterns are distinct: .app-search, .role-search, .app-topsearch and .app-filter-bar. They have different purposes; do not collapse global navigation search and list-local search into one component.
- Table patterns include .app-table with horizontal scrolling and a mobile card alternative, plus independent timetable and attendance grid structures. Mobile card mode needs semantic and keyboard parity checks against desktop.
- Form layout includes two-column .app-form-grid and single-column .app-form-single-column / .app-form-section patterns. Tenant styles apply a separate field normalization layer. Sectioned single-column forms are a promising pattern for complex workflows; individual forms still require review.
- Responsive rules span 480, 520, 560, 620, 640, 720, 760, 800, 900, 960, 980, 1024 and 1100px, plus pointer, reduced-motion and viewport-height queries. Component-specific thresholds may be justified, but a single documented breakpoint contract has not yet been demonstrated.
- The stylesheet contains legitimate feature-specific literals and tokenized values. Examples include duplicate 44px declarations in .theme-toggle--fab (lines 433–438), raw geometry in auth/dashboard/KPI/approval styles and fallback colours in approval/status styles. Do not mass-convert literals without classifying local geometry versus shared design tokens.
- Positive provisions include 320px minimum viewport width, overflow containment, focus-visible rules, reduced-motion overrides, touch sizing, safe-area insets, mobile navigation, stacked form grids and responsive modal layouts. These source-level provisions do not constitute completed device or WCAG validation.

### New issue

**FE-DS-001 — Low — duplicated and cascade-dependent shared component definitions**

- **Evidence:** components.css defines .eds-empty-state at lines 280 and 2173, .eds-error-state at 304 and 2202, .eds-page-header at 321 and 342, and .app-nav--more-below at 815 and 4391.
- **Impact:** A maintainer reading only the first component definition can misunderstand the effective styling; changes can be overridden later in the same file. This increases regression risk and makes component standards harder to enforce.
- **Recommendation:** After the full consumer and visual audit, consolidate each shared selector into one canonical base definition with clearly grouped responsive/theme modifiers. Preserve intentional compatibility overrides only where documented and tested.
- **Status:** Open; report-only. No fix attempted.

### Consistency matrix — stylesheet-level implementations located

| Element | Implementations found | Provisional standard |
|---|---|---|
| Buttons | .eds-button; .app-icon-button; .app-approval-refresh; .app-dashboard__refresh; .hero__cta | .eds-button for standard actions; icon-only and domain-specific controls remain specialized but inherit shared target/focus/state rules |
| Badges/status | .eds-badge; .po-pill; .kpi__trend-badge; feature status classes | .eds-badge semantic tone contract for generic status; data-viz and domain indicators remain distinct |
| Empty states | .eds-empty-state; .app-empty-inline; .app-admin-empty; .app-approval-empty; .app-empty; .role-preview-empty | .eds-empty-state for reusable page/section states; compact inline placeholders remain distinct |
| Errors/notices | .eds-error-state; .eds-notice; .app-inline-notice; .app-approval-alert; .auth-message | .eds-notice for inline feedback; .eds-error-state for standalone error panels |
| Search | .app-search; .role-search; .app-topsearch; .app-search-field | .app-topsearch for global navigation; list search to be unified after consumer review |
| Filters | .app-filter-bar; .app-filter-tabs/.app-filter-tab; .po-chips | .app-filter-bar for field filters; tabs/chips remain selection controls |
| Tables | .app-table; .app-table-wrap; .app-table-scroll + mobile cards; .timetable-workspace-grid; attendance roster | .app-table for conventional data tables with tested mobile-card mode; timetable/attendance matrices remain specialized |
| Forms | .app-form-grid; .app-form-single-column; .app-form-section; .app-form-field; tenant/platform wrappers | Shared field primitives; one-column sectioned pattern for complex forms, two-column grid for short/simple forms |
| Dialogs/drawers | .app-modal; .app-more-drawer; .notif-bell__panel mobile sheet | .app-modal for dialogs; navigation/notification sheets remain purpose-specific |
| Tabs | .app-tabs; .app-filter-tabs; .app-modal-nav; .app-profile-tabs | .app-tabs for page navigation; segmented filters and modal navigation require semantic comparison |
| Cards/panels | .app-panel; .app-card; .app-plan-card; .kpi; .app-dash-card; feature cards | .app-panel for structured sections; specialized KPI/dashboard/plan cards retain distinct hierarchy |
| Headers/navigation | .eds-page-header; .app-topbar; sidebar/mobile nav groups | .eds-page-header for page title/description/actions; shell navigation remains separate |
| Loading | .eds-spinner; .eds-app-loader; .po-skeleton; .notice-loading | route loader, inline spinner and content skeletons serve distinct states |
| Pagination | .app-pagination; list-summary row-size controls | .app-pagination as default pager, with responsive behavior |
| Theme | token-based light/dark rules; tenant overrides; feature fallback colours | semantic tokens as standard; verify explicit and OS-driven dark themes |

### Progress
- [x] Complete components.css review (4,885 lines).
- [x] Recorded FE-DS-001 and stylesheet-level consistency matrix.
- [ ] Review remaining design-system components and tests, including ActionMenu, DataTable, Modal, Tabs, Toast, fields, skeletons, pagination and notice primitives.
- [ ] Trace component families to consumers across platform, auth, landing, tenant, staff, student, guardian and profile screens.
- [ ] Continue full-app inventory after the design-system pass.

**Last file finished:** app/src/design-system/components.css  
**Next file:** app/src/design-system/components/ActionMenu.test.tsx  
**Tracker status:** 16 / 746 Read fully (2.14%); remaining 730.  
**Tests:** None run.  
**Application code changes:** None.


## Section 69 — ActionMenu and AppLoader review (DS-03)

### Files read fully
- app/src/design-system/components/ActionMenu.test.tsx — 46 lines
- app/src/design-system/components/ActionMenu.tsx — 64 lines
- app/src/design-system/components/AppLoader.tsx — 25 lines

### Findings

**FE-A11Y-004 — Low — ActionMenu does not close on keyboard focus departure or manage initial menu focus**

- **Evidence:** ActionMenu.tsx installs a document mousedown listener while open (lines 20–24) and handles Escape plus ArrowUp/ArrowDown (lines 35–42). It does not handle Tab/Shift+Tab or focus leaving the menu; opening leaves focus on the trigger and does not move focus to the first enabled menu item. The component's tests cover open/close, item selection, Escape and outside mousedown, but not keyboard tabbing or focus entry/exit.
- **Impact:** Keyboard users can leave the action menu with Tab while its open state remains true; keyboard focus entry into menu items is not explicitly managed. This creates inconsistent menu interaction and can leave a visually open menu after focus has moved elsewhere.
- **Recommendation:** Implement and test a deliberate menu focus model consistent with the chosen ARIA menu-button pattern: focus first enabled item on open (or explicitly document and test trigger-first arrow navigation), close on Tab/Shift+Tab focus departure, and restore focus to trigger on Escape. Test disabled-item skipping, Home/End if supported by the pattern, and focus restoration.
- **Status:** Open; report-only. No fix attempted.

### Positive observations
- ActionMenu uses a native button trigger with aria-haspopup, aria-expanded and aria-controls; menu items are native buttons with role=menuitem and disabled state.
- The outside-click listener is installed only while open and is removed during effect cleanup.
- ArrowUp/ArrowDown navigation wraps across enabled items. Escape closes and restores focus to the trigger.
- Empty item lists render nothing.
- AppLoader exposes an accessible status label, aria-busy state and branded mark; its reduced-motion behavior is styled in components.css.

### Coverage / test notes
- Existing ActionMenu tests verify initial closed state, opening, item callback, disabled item behavior, Escape, outside click and empty list.
- Tests were inspected but not executed in this report-only session.
- No new issue was assigned to AppLoader in this pass.

### Progress
- [x] ActionMenu.test.tsx read fully.
- [x] ActionMenu.tsx read fully.
- [x] AppLoader.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/AppLoader.tsx  
**Next file:** app/src/design-system/components/ConfirmDialog.test.tsx  
**Tracker:** 19 / 746 Read fully (2.55%); 727 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 70 — ConfirmDialog and DataTable review (DS-04)

### Files read fully
- app/src/design-system/components/ConfirmDialog.test.tsx — 59 lines
- app/src/design-system/components/ConfirmDialog.tsx — 63 lines
- app/src/design-system/components/DataTable.test.tsx — 186 lines
- app/src/design-system/components/DataTable.tsx — 206 lines

### ConfirmDialog observations
- ConfirmDialog delegates overlay, dialog semantics and dismissal behavior to the shared Modal component; it supplies title, optional kicker, small size and footer actions.
- String messages are passed to Modal as description and are not duplicated in the body; rich ReactNode messages remain in the dialog body and do not receive aria-describedby. Tests verify both cases.
- Confirm and cancel actions are distinct shared Button variants; busy disables cancel and is passed to confirm Button.
- The footer layout and rich-message body still use inline style objects (ConfirmDialog.tsx lines 34 and 46). This is a consistency candidate for the shared stylesheet/component API, not a standalone defect absent evidence of behavior or accessibility failure.
- Tests cover description association, rich content placement and confirmation callback. Modal keyboard, focus trap, close button, Escape and backdrop behavior are delegated and must be inspected in Modal's own component/tests.

### DataTable observations
- DataTable centralizes desktop semantic table rendering, optional mobile cards, loading skeletons, empty state, client-side pagination and optional row-detail dialog.
- Desktop table uses scoped column headers. The scroll wrapper is a named region and is removed from the accessibility tree when mobile cards replace the table.
- Mobile card rendering uses list/listitem semantics and retains cell content/actions. Loading skeletons expose a labelled busy status while hiding decorative duplicate desktop/mobile skeleton structures.
- Pagination false correctly avoids slicing rows; tests cover this, page navigation/page-size changes, empty state, loading skeletons and mobile cards.
- Row details use a dialog and exclude action/header fields from extracted details. The generated row handler supports Enter on the row itself (DataTable.tsx lines 143–148), but not Space. The mobile card receives that handler and becomes tabbable where an onClick exists (lines 180–183). This overlaps the existing FE-A11Y-003 concern around focusable clickable mobile DataTable cards lacking complete keyboard activation. No duplicate issue ID created; existing finding should include this source-level evidence.
- Existing caller-provided onClick handlers are preserved rather than wrapped with a keyboard handler (decorate returns the row unchanged when onClick exists, line 143). The mobile card then receives onClick/onKeyDown from that row and is focusable if onClick exists. Keyboard parity therefore depends on each caller; inspect consumers before deciding whether to extend FE-A11Y-003 scope.
- The component's mobile media query subscription uses useSyncExternalStore with addEventListener/removeEventListener; older browser support for MediaQueryList.addEventListener should be considered against the project's browser support matrix, not assumed defective.
- The tests include a mobile card click activation case, but no keyboard activation assertions for mobile cards or rowDetails.

### Existing finding cross-reference
**FE-A11Y-003 — Medium — clickable mobile DataTable cards lack default keyboard activation.** Add DataTable.tsx lines 143–148 and 180–183 as evidence in the existing issue register. In particular, the default rowDetails handler supports Enter only, and mobile card role=listitem is not itself a native interactive element; focusability is added when an onClick exists. Space activation is absent. This batch does not create a duplicate issue.

### Progress
- [x] ConfirmDialog.test.tsx read fully.
- [x] ConfirmDialog.tsx read fully.
- [x] DataTable.test.tsx read fully.
- [x] DataTable.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/DataTable.tsx  
**Next file:** app/src/design-system/components/DateField.test.tsx  
**Tracker:** 23 / 746 Read fully (3.08%); 723 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 71 — DateField test, JsonDocumentBuilder, MetricCard and Modal review (DS-05)

### Files read fully
- app/src/design-system/components/DateField.test.tsx — 12 lines
- app/src/design-system/components/JsonDocumentBuilder.tsx — 192 lines
- app/src/design-system/components/MetricCard.test.tsx — 42 lines
- app/src/design-system/components/MetricCard.tsx — 226 lines
- app/src/design-system/components/Modal.test.tsx — 33 lines
- app/src/design-system/components/Modal.tsx — 147 lines

### DateField test
- Verifies the rendered date input is label-associated, uses type="date", and forwards a changed value through onChange.
- Test inspected only; not executed.

### JsonDocumentBuilder observations
- Recursive editor supports text, number, boolean, object, array and null value kinds; nested object/array nodes can be added, renamed, updated and removed.
- Uses useId to generate per-node field IDs and shared TextField, SelectField and Button primitives.
- Rename trims whitespace and silently rejects blank/duplicate keys. Empty numeric input is normalized to 0, so the editor cannot preserve an intentionally blank numeric value.
- Array children use positional index keys (lines 111–113); removal shifts subsequent keys. This is a React identity/stability concern to validate against real nested field behavior and usage before assigning a finding.
- Depth is exposed as a capped data-depth attribute for styling; recursive rendering itself is not depth-limited.
- No standalone defect confirmed in this pass.

### MetricCard observations
- Component no longer synthesizes a sparkline from the displayed metric: sparkline is rendered only when actual sparkline data is supplied. Explicit trends are supported; auto trend is derived only from supplied history.
- getDeterministicSeries remains exported and tested, but the MetricCard component does not call it. The test confirms zero does not generate an invented positive trend.
- KpiSparkline generates an SVG gradient ID from the sum of values and label length (lines 92–93). Different series can theoretically collide when those two inputs match; inspect multi-card consumers before determining whether this causes duplicate document IDs.
- Several SVG geometry/style values and unit typography remain inline. They are consistency candidates, not confirmed functional defects.

### Modal observations
- Uses a portal to document.body, semantic dialog role, aria-modal, labelled title and optional described-by relationship.
- Escape closes the modal. Tab/Shift+Tab are trapped between focusable descendants; when no focusable descendants exist, focus is moved to the dialog container.
- On open, focus moves to the first focusable descendant (or dialog); cleanup restores the previously focused element. Backdrop dismissal is configurable and only occurs when the backdrop itself is the event target.
- The close control is rendered only when title, kicker or description is present. This is relevant when reviewing callers that render a dialog without any heading content.
- The two existing tests verify description association/size and close-button callback, but do not exercise focus entry/restoration, Tab wrapping, Escape, backdrop behavior, or the no-focusable-content case. These are coverage gaps; no Modal behavior finding is assigned without a demonstrated failure.

### Findings
- No new confirmed issue ID assigned in DS-05.
- Candidate follow-ups retained for cross-consumer validation: array index keys in JsonDocumentBuilder; possible KpiSparkline gradient-ID collision; Modal close affordance when no header content is supplied; and inline style consistency.

### Progress
- [x] DateField.test.tsx read fully.
- [x] JsonDocumentBuilder.tsx read fully.
- [x] MetricCard.test.tsx read fully.
- [x] MetricCard.tsx read fully.
- [x] Modal.test.tsx read fully.
- [x] Modal.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/Modal.tsx  
**Next file:** app/src/design-system/components/Notice.tsx  
**Tracker:** 29 / 746 Read fully (3.89%); 717 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 72 — Notice, Pagination, PhoneField, ReasonDialog and SampleNote review (DS-06)

### Files read fully
- app/src/design-system/components/Notice.tsx — 111 lines
- app/src/design-system/components/Pagination.tsx — 133 lines
- app/src/design-system/components/PhoneField.test.tsx — 68 lines
- app/src/design-system/components/PhoneField.tsx — 103 lines
- app/src/design-system/components/ReasonDialog.tsx — 61 lines
- app/src/design-system/components/SampleNote.tsx — 21 lines

### Component observations

**Notice**
- Supports inline semantic status/alert presentation and delegates popup mode to Toast; maps info/success/warning/danger to the shared toast variants.
- Inline danger uses role=alert/assertive; other tones use role=status/polite. Icon is hidden from assistive technology.
- The popup prop documentation says success defaults to popup, but implementation defaults popup to undefined and popup mode requires alert, popup or asToast to be truthy (unless inline). Documentation and implementation are inconsistent; confirm intended contract and consumers before raising a finding.
- autoDismiss defaults true and duration defaults 4000ms for popup mode; verify Toast live-region and timeout behavior in its own source/tests.

**Pagination**
- Uses a labelled nav landmark, shared Button primitives, disabled navigation boundaries, page-size selection and range text.
- Page number is clamped for display, but callback correctness and zero/negative page-size handling depend on callers and inputs. Page-size select value can be undefined when pageSize is omitted while the control is enabled; consumer validation is needed.
- Range text is ordinary text; current page has a separate polite live region.
- No confirmed defect assigned without reviewing consumer input contracts.

**PhoneField**
- Uses native type=tel and inputMode=tel; associates label, hint and error IDs; preserves caller aria-describedby and aria-invalid; error uses role=alert.
- Blur validation is delegated to validatePhoneNumber and optional form-error callbacks; change clears an existing field error.
- Test covers default label/hint/placeholder, custom label/error state, country-code validation examples and integration callbacks.
- Default placeholder and hint are India-specific (+91). This is a localization/default-value candidate; assess product locale and tenant configuration before deciding whether it is a defect.
- Component forces type, inputMode, value, onChange, onBlur, aria-describedby and aria-invalid after spreading remaining props, so callers cannot override those controlled semantics through rest props.

**ReasonDialog**
- useReasonDialog returns an async ask() API resolving trimmed text or null; renders the shared Modal and TextAreaField with required validation and explicit cancel/confirm controls.
- Confirm remains disabled for whitespace-only content; form submit prevents native navigation.
- Field ID is a fixed literal (reason-dialog-text). Multiple hook instances rendered concurrently could duplicate DOM IDs and label associations; validate whether concurrent instances are possible in consumers before classifying.
- No cancellation/unmount resolver cleanup is visible; inspect hook consumers and lifecycle before assessing pending Promise behavior.

**SampleNote**
- Lightweight sample-data disclosure with a decorative shield icon hidden from assistive technology; customizable message and class name.
- Default copy explicitly communicates that displayed data is sample-only and actions are not connected.

### Findings
- No new confirmed issue ID assigned in DS-06.
- Cross-consumer validation candidates: Notice popup default documentation/implementation mismatch; PhoneField locale-specific defaults; Pagination optional pageSize behavior; ReasonDialog duplicate fixed field IDs and pending Promise lifecycle.

### Progress
- [x] Notice.tsx read fully.
- [x] Pagination.tsx read fully.
- [x] PhoneField.test.tsx read fully.
- [x] PhoneField.tsx read fully.
- [x] ReasonDialog.tsx read fully.
- [x] SampleNote.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/SampleNote.tsx  
**Next file:** app/src/design-system/components/SearchBox.tsx  
**Tracker:** 35 / 746 Read fully (4.69%); 711 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 73 — SearchBox, SelectField, ShareMenu, Skeleton, Spinner and StatusBadge review (DS-07)

### Files read fully
- app/src/design-system/components/SearchBox.tsx — 45 lines
- app/src/design-system/components/SelectField.tsx — 88 lines
- app/src/design-system/components/ShareMenu.test.tsx — 67 lines
- app/src/design-system/components/ShareMenu.tsx — 336 lines
- app/src/design-system/components/Skeleton.css — 89 lines
- app/src/design-system/components/Skeleton.test.tsx — 46 lines
- app/src/design-system/components/Skeleton.tsx — 181 lines
- app/src/design-system/components/Spinner.tsx — 18 lines
- app/src/design-system/components/StatusBadge.test.tsx — 45 lines
- app/src/design-system/components/StatusBadge.tsx — 93 lines

### Component observations

**SearchBox**
- Controlled value/onChange API, generated ID when an explicit visible label is supplied, and visually hidden "Search" label when used without one.
- Uses a wrapping label for the unlabeled-prop mode and a separate label linked by htmlFor when label is supplied.
- No type=search or explicit autocomplete semantics; assess consumer conventions and intended search behavior.

**SelectField**
- Associates visible label, optional hint and error; merges caller aria-describedby and aria-invalid; errors use role=alert.
- autoSingle filters disabled/empty options and calls the supplied onChange from an effect when exactly one eligible choice remains, while hiding the field.
- The effect synthesizes a ChangeEvent-shaped object rather than dispatching a native event. This is an API compatibility risk for consumers that expect native event properties; consumer tracing required.
- autoSingle with children derives choices from valid React elements only; fragments or custom option wrappers may not be interpreted as intended. Verify actual call patterns before classifying.

**ShareMenu**
- Portals the destination menu to document.body; trigger exposes aria-haspopup/expanded; menu items are native buttons with role=menuitem.
- On open, focus moves to the first menu item. ArrowUp/ArrowDown wrap, Home/End jump, Escape closes and restores trigger focus, outside mousedown closes, and scroll/resize repositioning listeners are cleaned up.
- On menu-item activation, actions close the menu but do not explicitly restore focus to the trigger. After the portal is removed, focus may fall back to the document body. This is a keyboard continuity concern; validate browser behavior and caller expectations before assigning severity.
- Copy action reports success/failure in the item label and schedules menu closure/reset after 1.2 seconds; timer is cleared on unmount.
- Uses numerous inline style objects and direct hover style mutation; style-system consistency candidates.
- Tests cover open/menu contents, focus movement, Escape, and outside click, but do not assert focus restoration after action selection or clipboard/share failures.

**Skeleton**
- SkeletonText, SkeletonAvatar and SkeletonCard are hidden from assistive technology as decorative placeholders; SkeletonTable and SkeletonPage expose labelled busy status.
- Reduced-motion CSS only animates when prefers-reduced-motion is no-preference; base fade-in animation on SkeletonPage is not in that media query, so reduced-motion behavior needs visual/accessibility validation.
- SkeletonPage wraps a table skeleton in an aria-hidden panel; nested status semantics are therefore hidden from the accessibility tree in that composition.
- Components use array index keys for fixed-count decorative rows/cells; no data identity concern for static placeholders.
- Tests cover aria-hidden text, avatar dimensions, table row count and page busy label.

**Spinner**
- Exposes role=status with a visible label; spinner glyph itself is aria-hidden.

**StatusBadge**
- Normalizes enum-like uppercase underscore statuses into title case and maps known lifecycle/billing/operation values to semantic Badge tones; unknown values fall back to neutral.
- Tests cover humanization, case-insensitive mappings and representative tone rendering.
- Mapping is a finite allowlist; new backend status values will render neutral until explicitly mapped.

### Findings
- No new issue ID assigned in DS-07.
- Keyboard focus after ShareMenu action selection retained as a validation candidate, not a confirmed defect.
- Reduced-motion behavior and SelectField autoSingle event compatibility require consumer/browser validation.

### Progress
- [x] SearchBox.tsx read fully.
- [x] SelectField.tsx read fully.
- [x] ShareMenu.test.tsx read fully.
- [x] ShareMenu.tsx read fully.
- [x] Skeleton.css read fully.
- [x] Skeleton.test.tsx read fully.
- [x] Skeleton.tsx read fully.
- [x] Spinner.tsx read fully.
- [x] StatusBadge.test.tsx read fully.
- [x] StatusBadge.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/StatusBadge.tsx  
**Next file:** app/src/design-system/components/Tabs.test.tsx  
**Tracker:** 45 / 746 Read fully (6.03%); 701 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 74 — Tabs, TextAreaField, TextField, Toast and ToastHost review (DS-08)

### Files read fully
- app/src/design-system/components/Tabs.test.tsx — 36 lines
- app/src/design-system/components/Tabs.tsx — 122 lines
- app/src/design-system/components/TextAreaField.tsx — 53 lines
- app/src/design-system/components/TextField.test.tsx — 109 lines
- app/src/design-system/components/TextField.tsx — 103 lines
- app/src/design-system/components/Toast.test.tsx — 123 lines
- app/src/design-system/components/Toast.tsx — 302 lines
- app/src/design-system/components/ToastHost.tsx — 150 lines

### Component observations

**Tabs**
- Implements tablist/tab semantics, roving tabindex, arrow-key wrap, Home/End navigation, disabled-tab exclusion, and button-group mode with aria-pressed.
- Uses ResizeObserver for overflow indicators and scrolls the active tab into view.
- If controlled activeId points to a disabled tab, that disabled button still receives tabIndex=0 (while native disabled prevents focus). Consumer state should guarantee activeId is enabled or component should normalize the roving target.
- aria-controls references panel-{id}; panel rendering is delegated to consumers. Verify consumers provide matching tabpanel IDs and relationships.
- Tests cover basic ArrowRight behavior and button-mode semantics, but not Home/End, reverse wrap, disabled active state, or panels.

**TextAreaField**
- Associates visible label, hint, error, and caller-provided aria-describedby; sets aria-invalid and exposes error with role=alert.
- Native textarea props are forwarded. No dedicated test file in this batch.

**TextField**
- Controlled/uncontrolled native input props are forwarded; blur validation supports required, email, and custom validator; change clears errors and caller callbacks are retained.
- Error and hint IDs are composed into aria-describedby; error uses role=alert.
- aria-invalid is forced to Boolean(error or callerInvalid); string "true" becomes true. Check compatibility with caller usage.
- Existing tests cover label/hint, required/email/custom validation, and clearing errors on change.

**Toast / ToastHost**
- Toast supports five semantic variants, action button, manual dismissal, optional popup wrapper, and auto-dismiss timer cleanup.
- ToastHost isolates each toast in a child component so stable per-item onDismiss callbacks do not reset existing toast timers on every host update; registry subscription is cleaned up.
- Manual dismiss schedules a 200ms timeout without retaining/clearing its handle. Repeated dismiss clicks can schedule multiple callbacks, and unmount during the exit interval can still invoke onDismiss. Validate whether reachable in consumers; candidate lifecycle issue.
- Toast root uses role=alert with aria-live=polite; role=alert normally carries assertive live semantics, so explicit polite may conflict with intended announcement behavior. Confirm with assistive technology.
- Root card also invokes onDismiss on any click when supplied, while an explicit dismiss button is present; broad click-to-dismiss may cause accidental dismissal.
- ToastHostProps declares popup, but ToastHost does not destructure or use it. Confirm whether intentionally obsolete or missing behavior.
- Tests cover popup/host placement, dismiss, Notice popup behavior, and token variants; no tests cover repeated dismissal, unmount during exit, timer stability when a new toast arrives, or action interaction.

### Findings
- No new issue ID assigned in DS-08; observations remain validation candidates pending consumer and assistive-technology checks.
- No application code changed and no tests run.

### Progress
- [x] Tabs.test.tsx read fully.
- [x] Tabs.tsx read fully.
- [x] TextAreaField.tsx read fully.
- [x] TextField.test.tsx read fully.
- [x] TextField.tsx read fully.
- [x] Toast.test.tsx read fully.
- [x] Toast.tsx read fully.
- [x] ToastHost.tsx read fully.
- [ ] Continue remaining design-system components and tests.

**Last file finished:** app/src/design-system/components/ToastHost.tsx  
**Next file:** app/src/design-system/components/__tests__/FormFields.test.tsx  
**Tracker:** 53 / 746 Read fully (7.10%); 693 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 75 — Form fields, validation utilities and toast registry review (DS-09)

### Files read fully
- app/src/design-system/components/__tests__/FormFields.test.tsx
- app/src/design-system/components/formValidation.ts
- app/src/design-system/components/index.ts
- app/src/design-system/components/phoneUtils.ts
- app/src/design-system/components/toastRegistry.ts

### Component observations

**FormFields tests**
- Exercises TextField label/required/hint/error semantics, suppression of duplicate required marker, and merging caller aria-describedby with generated hint/error IDs.
- Exercises SelectField option-array rendering and change callback, child-option rendering, TextAreaField hint/error semantics, date and datetime-local input types, and checkbox labeling/click callback.
- The suite does not directly test the exported validation helpers in formValidation.ts or phoneUtils.ts; behavior and edge cases remain unverified by this test file.

**formValidation**
- validateRequired trims input and removes a trailing asterisk suffix or "(Required)" suffix from the field label before constructing the required message.
- validateEmail trims input and applies a simple non-whitespace local@domain.tld pattern; it does not implement full email-address syntax validation.
- validateNationalIdLast4 accepts exactly four ASCII numeric digits after trimming. Confirm whether localized digit input is intentionally excluded and whether this format matches all supported national-ID contexts.

**Component barrel exports**
- index.ts re-exports the shared field controls, validation helpers, phone validation, toast registry, and the broader design-system components.
- No implementation behavior is present in this barrel; verify exported surface against actual consumer imports when doing integration tracing.

**phoneUtils**
- validatePhoneNumber trims input, permits empty values unless required, and otherwise requires a plus-prefixed E.164-shaped string with 8–15 total digits and a nonzero first digit after the plus.
- The error example is fixed to an Indian-style +91 number. The validator checks syntax/length only; it does not validate numbering-plan allocation or whether the number is reachable. Confirm whether the fixed example is suitable for all locales.

**toastRegistry**
- Registry subscriptions synchronously receive a snapshot and return an unsubscribe callback; get() returns a shallow array copy.
- show() assigns an ID when absent, defaults error duration to 6 seconds and other variants to 4 seconds, replaces an existing item with the same ID, and caps the active list at three by retaining the newest three.
- hide() removes a specified toast or the latest toast; clear() removes all. These removal paths do not invoke the removed item's onDismiss callback themselves; callback ownership appears delegated to Toast/ToastHost.
- When show() exceeds the three-toast cap, older items are silently evicted without an onDismiss callback. Confirm whether this is intentional and whether callers rely on onDismiss for cleanup or completion.
- Toast helper methods set popup=true by default, while later options spread can override it. The generic show helper similarly permits options to override its popup default.
- Generated IDs combine Date.now() and an incrementing counter; explicit duplicate IDs intentionally replace the previous entry.

### Findings
- No new issue ID assigned in DS-09. Validation helper coverage, locale-specific phone error copy, and toast eviction/removal callback semantics are validation candidates pending consumer tracing.
- No application code changed and no tests run.

### Progress
- [x] components/__tests__/FormFields.test.tsx read fully.
- [x] components/formValidation.ts read fully.
- [x] components/index.ts read fully.
- [x] components/phoneUtils.ts read fully.
- [x] components/toastRegistry.ts read fully.
- [ ] Continue remaining design-system files.

**Last file finished:** app/src/design-system/components/toastRegistry.ts  
**Next file:** app/src/design-system/index.ts  
**Tracker:** 58 / 746 Read fully (7.77%); 688 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 76 — Design-system entry point and app-root configuration review (ROOT-01)

### Files read fully
- app/src/design-system/index.ts
- app/.audit-login.example.json
- app/.env
- app/.env.development
- app/.env.example
- app/.env.production
- app/.gitignore
- app/.lighthouserc.cjs
- app/.prettierignore
- app/.prettierrc.json

### File observations

**Design-system entry point**
- The design-system root index is a single barrel re-export of the components module; it introduces no additional runtime logic.

**Audit login example**
- The JSON file documents the expected audit-bot email, password and TOTP setup fields. The password and authenticator values are instructional placeholders, not usable credentials.
- Avoid copying credentials or secret values from local environment files into audit documentation; this reviewed file contains no actual credential value.

**Environment configuration**
- .env and .env.development intentionally leave VITE_API_BASE_URL unset so axios.ts can derive the API host from the browser hostname, preserving tenant resolution through the request Host header.
- .env.example instructs developers to copy it to .env.local and not place credentials there; its sample points to a local API endpoint.
- .env.production configures the API base as the relative /api path.
- These files encode different environment-specific API-host strategies. Confirm the build/deployment environment loads the intended file and that production reverse-proxy routing matches /api; no contradiction is established from these files alone.

**Repository/tooling configuration**
- .gitignore excludes logs, dependencies, build outputs, local files, and common editor artifacts. No explicit exception or rule for environment files appears in this file; inspect repository-level ignore rules and tracked-file state before assessing exposure.
- Lighthouse CI starts the Vite preview server, runs one URL/run, stores reports in .lighthouseci, and sets warning thresholds of 0.80 performance and 0.90 for accessibility, best practices and SEO. These are warning assertions, not hard failure thresholds.
- Prettier ignores dist, coverage and node_modules; formatting uses semicolons, trailing commas, a 100-character print width and preserved prose wrapping.

### Findings
- No new issue ID assigned in ROOT-01.
- Deployment environment selection, /api reverse-proxy behavior, and environment-file ignore/tracking status are follow-up verification points, not confirmed defects.
- No application code changed and no tests run.

### Progress
- [x] design-system/index.ts read fully.
- [x] .audit-login.example.json read fully.
- [x] .env read fully.
- [x] .env.development read fully.
- [x] .env.example read fully.
- [x] .env.production read fully.
- [x] .gitignore read fully.
- [x] .lighthouserc.cjs read fully.
- [x] .prettierignore read fully.
- [x] .prettierrc.json read fully.
- [ ] Continue remaining frontend files.

**Last file finished:** app/.prettierrc.json  
**Next file:** app/README.md  
**Tracker:** 68 / 746 Read fully (9.12%); 678 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 77 — App tooling, package graph and stored Playwright artifacts review (ROOT-02)

### Files read / inspected
- app/README.md — complete text reviewed
- app/edu360-playwright-audit.mjs — all 346 lines reviewed
- app/eslint.config.js — complete text reviewed
- app/index.html — complete HTML, inline theme bootstrap, loader markup and styles reviewed
- app/package-lock.json — complete 5,789-line JSON parsed and inspected (412 package records; lockfileVersion 3)
- app/package.json — complete manifest reviewed
- app/playwright-report/edu360-audit.zip — binary archive signature and byte size inspected; 23,262,570 bytes; archive internals not line-readable in this review
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-1366x768.png — PNG signature, dimensions and byte size inspected; 1356 × 917; 218,699 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-1440x900.png — PNG signature, dimensions and byte size inspected; 1430 × 917; 230,177 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-390x844.png — PNG signature, dimensions and byte size inspected; 390 × 844; 83,081 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-1366x768.png — PNG signature, dimensions and byte size inspected; 1356 × 917; 242,028 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-1440x900.png — PNG signature, dimensions and byte size inspected; 1430 × 917; 261,346 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-390x844.png — PNG signature, dimensions and byte size inspected; 390 × 844; 86,136 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-1366x768.png — PNG signature, dimensions and byte size inspected; 1356 × 1329; 216,650 bytes
- app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-1440x900.png — PNG signature, dimensions and byte size inspected; 1430 × 1307; 224,697 bytes

### File observations

**README and lint configuration**
- README remains the standard React/TypeScript/Vite starter guidance. It recommends optional type-aware TypeScript ESLint rules and optional React-specific plugins, but does not document EDU 360 application-specific setup or scripts.
- ESLint applies recommended JavaScript, TypeScript, React Hooks and React Refresh configurations to TS/TSX files; it ignores dist and sets react-hooks/set-state-in-effect to warn.
- The ESLint configuration does not set type-aware parser project options despite the README's suggestion; that is an optional stricter mode, not a contradiction.

**Playwright audit script**
- Script is designed as a local, read-only UI audit: public login first, then 17 platform routes, three viewport presets, light/dark themes; records screenshots, overflow, accessible names, headings, API failures/repeats and browser errors.
- Supports manual login or credentials from environment variables / a local .audit-login.json; TOTP is generated in-process using HMAC-SHA1. The script does not print the password or TOTP secret.
- Prior report directories can be deleted only after an explicit affirmative environment variable or interactive answer; default behavior preserves them.
- Confirmed implementation/documentation mismatch: the header says the script signs out at the end, and a signOut helper is defined, but no call to signOut appears in the execution path. A completed run therefore closes the browser without executing the advertised application sign-out. This is a security/session-hygiene concern for the audit operator; no application-code modification was made.
- Browser launch requires installed Google Chrome and runs headful. Failure to launch removes the newly created output folder and exits.
- Audit checks use a 500ms post-network-idle wait and one run per page/theme/viewport. Results are observational and do not establish exhaustive accessibility or performance conformance.

**HTML shell**
- Includes document language, viewport, theme-color, description, SVG/ICO favicon links, Google font preconnect/preload and a non-blocking stylesheet strategy with noscript fallback.
- Inline bootstrap reads localStorage theme and applies data-theme, background and color-scheme before React mounts; errors are swallowed. Initial loader includes role=status and accessible label; logo is labelled as an image.
- The loader pulse animation is disabled under prefers-reduced-motion.
- HTML has a hardcoded initial theme-color but updates it during the bootstrap according to stored/system theme.

**Package manifest and lockfile**
- package.json declares React 19, React Router 7, Redux Toolkit, Axios, Leaflet and the Vite/TypeScript/Vitest/ESLint toolchain; scripts cover dev, build, lint, format, preview, test and coverage.
- package-lock.json is lockfileVersion 3 and contains 412 package records. Root dependency declarations align with package.json at the root lock entry.
- The lockfile is pinned with package versions and integrity metadata where resolved registry artifacts are recorded. No git-based dependency references were observed in the parsed package graph.

**Stored Playwright artifacts**
- The ZIP file has a ZIP local-file-header signature, but archive entries were not decoded in this metadata-only pass; binary ZIP content has no source lines.
- All eight PNGs have valid PNG signatures. Mobile captures are 390px wide; desktop capture widths are 1356px and 1430px despite filenames naming 1366px and 1440px. This is a metadata discrepancy worth checking against browser viewport/device-scale behavior and the original report; not enough evidence to call it a layout defect.
- Desktop screenshot heights vary with captured full-page content; the files are report artifacts, not source implementation.

### Findings
- One confirmed audit-script issue: signOut is never invoked although the script documentation says it signs out. Record for follow-up as an audit tooling/session-hygiene issue; no FE issue ID assigned in this report-only pass.
- Desktop screenshot filename/dimension discrepancy retained as a validation candidate only.
- No application code changed and no tests run.

### Progress
- [x] README.md read fully.
- [x] edu360-playwright-audit.mjs read fully.
- [x] eslint.config.js read fully.
- [x] index.html read fully.
- [x] package-lock.json fully parsed and inspected (5,789 lines).
- [x] package.json read fully.
- [x] ZIP archive metadata inspected; archive internals not line-readable.
- [x] Eight PNG assets' signatures, dimensions and byte sizes inspected; image content not line-readable.
- [ ] Continue remaining frontend files.

**Last file finished:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-1440x900.png  
**Next file:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-390x844.png  
**Tracker:** 83 / 746 Read fully (11.13%); 663 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 77 — Playwright screenshot asset metadata review (ROOT-02)

### Scope
Reviewed the next 25 tracker entries after the confirmed 83-file checkpoint. All 25 are PNG screenshot assets under `app/playwright-report/edu360-audit/2026-11-19_23-43-52/`.

### Coverage
- Platform base screens: dark and light, desktop and mobile captures.
- Platform audit screens: dark and light, desktop and mobile captures.
- Backup-status screens: dark and light, desktop and mobile captures.
- Data-protection screens: dark and light, desktop and mobile captures.
- Integration-types screens: dark captures at desktop and mobile viewports.

### Metadata observations
- PNG signatures and IHDR dimensions were decoded from the binary content.
- Dimensions align with the named capture profiles: desktop approximately 1366×768 / 1440×900 (some captures have 1356/1430 widths), and mobile approximately 390×844 (some captures have 380 CSS/device-scaled widths).
- Several tall mobile captures are full-page screenshots (e.g. audit 380×10440; integration-types 380×3582), not viewport-only snapshots.
- No binary corruption was indicated by the successful PNG header reads and distinct Git blob SHAs.
- GitHub code search for the exact screenshot basename returned no indexed source references. This does not establish that no runtime/test references exist.

### Limitations and findings
- This was a binary-metadata pass, not a pixel-level visual review. No claim is made about visual defects, accessibility, responsive correctness, or content accuracy based on dimensions alone.
- The 25 assets are marked metadata-reviewed in the tracker; visual inspection and linkage to the generating Playwright test remain follow-up work.
- No new defect ID assigned. No application code changed and no tests run.

### Progress
- [x] 25 PNG files fetched from the audit branch and their PNG headers/dimensions inspected.
- [ ] Pixel-level visual inspection and screenshot-to-test traceability.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-dark-390x844.png  
**Tracker:** 108 / 746 files reviewed (14.48%); 638 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 78 — Playwright screenshot asset metadata review (ROOT-03)

### Scope
Reviewed the next 25 unreviewed tracker entries after the 108-file checkpoint. All are PNG screenshot assets under `app/playwright-report/edu360-audit/2026-11-19_23-43-52/`.

### Coverage
- Integration-types: light theme, desktop and mobile.
- Invoices: dark and light themes, desktop and mobile.
- Plans: dark and light themes, desktop and mobile.
- Releases: dark and light themes, desktop and mobile.
- Reports: dark theme at desktop/mobile and light theme at desktop.

### Metadata observations
- All 25 fetched assets have valid PNG signatures.
- Dimensions and byte sizes were recorded in the tracker at the individual file rows.
- Desktop files named 1366×768 are generally 1356px wide and those named 1440×900 are generally 1430px wide for the full-page captures. The reports dark and light desktop files are exact 1366×768 / 1440×900 viewport captures.
- Mobile captures are 380px wide in this batch, with full-page heights varying by route (including plans at 9,173px and invoices at 4,517px).
- No image decode was performed beyond PNG signature/IHDR metadata; no visual conclusion is inferred from dimensions.

### Limitations and findings
- This was a binary-metadata pass, not pixel-level visual inspection. No claim is made about visual defects, accessibility, responsive correctness, or content accuracy based on dimensions alone.
- No confirmed defect or new finding ID assigned. The recurring desktop filename/width difference remains a metadata observation, not a confirmed defect.
- No application code changed and no tests run.

### Progress
- [x] 25 PNG files fetched; signatures, dimensions and byte sizes inspected.
- [ ] Pixel-level visual inspection and screenshot-to-test traceability.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-light-1440x900.png  
**Next file:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-light-390x844.png  
**Tracker:** 133 / 746 files reviewed (17.83%); 613 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 79 — Playwright screenshot asset metadata review (ROOT-04)

### Scope
Reviewed the next 25 unreviewed tracker entries after the 133-file checkpoint. All are PNG screenshot assets under `app/playwright-report/edu360-audit/2026-11-19_23-43-52/`.

### Coverage
- Reports: final light-mode mobile capture.
- Role templates: dark and light themes, desktop and mobile.
- Roles: dark and light themes, desktop and mobile.
- Security policy: dark and light themes, desktop and mobile.
- Support: dark and light themes, desktop and mobile.

### Metadata observations
- All 25 fetched assets have valid PNG signatures.
- PNG dimensions and byte sizes were inspected and recorded individually in the tracker.
- Full-page capture dimensions vary by route. The role-templates, roles and security-policy mobile captures are 380px wide; the support captures are viewport-sized at 390×844.
- Desktop full-page captures in these route groups commonly report 1356px or 1430px widths despite 1366px or 1440px filename profiles. Support viewport captures are exact 1366×768 and 1440×900.
- No pixel decoding or visual comparison was performed.

### Limitations and findings
- This is a binary-metadata pass, not pixel-level visual inspection. No conclusion is made about layout, contrast, accessibility, responsive behavior, or content accuracy.
- No confirmed defect or new finding ID assigned. Width differences remain metadata observations only.
- No application code changed and no tests run.

### Progress
- [x] 25 PNG files fetched; signatures, dimensions and byte sizes inspected.
- [ ] Pixel-level visual inspection and screenshot-to-test traceability.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-light-390x844.png  
**Tracker:** 158 / 746 files reviewed (21.18%); 588 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 80 — Tenant, ticket, usage-counts and users captures; Playwright report JSON review (ROOT-05)

### Files inspected
- 24 PNG screenshot assets: tenant, ticket, usage-counts and users routes across the available light/dark desktop and mobile capture profiles. All fetched assets have valid PNG signatures; dimensions and byte sizes are recorded per file in the tracker.
- `app/playwright-report/edu360-audit/2026-11-19_23-43-52/report.json` — complete JSON fetched, parsed and all 108 finding records plus aggregate counters inspected.

### Report JSON observations
- Generated at 2026-11-19T18:19:26.750Z against the local platform URL recorded in the report; the run is explicitly described as read-only with no form submissions.
- 108 captures cover 18 routes, with six captures per route (three viewport profiles in light and dark themes).
- Aggregate counters: zero reported errors, horizontal overflow, missing accessible names, unnamed buttons, images without alt, failed API calls, repeated-API pages, page errors or failed requests.
- The report separately records two console errors on the login page: a 404 for `/favicon.ico` and a 401 response from the login API endpoint. These are not reflected in the top-level `errors` count. The 401 may be related to the unauthenticated login-page audit; confirm intended behavior before classifying it. The favicon 404 merits checking against the HTML shell's declared favicon assets.
- All six data-protection captures (three viewport profiles in both themes) display the H2 heading “Access unavailable”; their main and nav landmarks are present, banner landmark is absent, and each records 12 API calls with no failed or repeated calls. Whether this reflects intended role-based access cannot be established from the report alone.

### Limitations and findings
- PNG review remains metadata-only; no pixel-level visual inspection was performed.
- The report is a point-in-time local audit snapshot. It does not establish behavior beyond the captured routes, themes, viewport profiles and test data.
- No new defect ID assigned. Console errors and the repeated “Access unavailable” state are validation candidates requiring expected-behavior and source-level correlation.
- No application code changed and no tests run.

### Progress
- [x] 24 PNG assets fetched; signatures, dimensions and byte sizes inspected.
- [x] Complete report.json parsed; all 108 findings and aggregate counters inspected.
- [ ] Correlate console errors and data-protection access state with source, permissions and intended audit behavior.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** app/playwright-report/edu360-audit/2026-11-19_23-43-52/report.json  
**Tracker:** 183 / 746 files reviewed (24.53%); 563 remaining.  
**Tests:** None run.  
**Application code changes:** None.


## Section 81 — Playwright report mirrors, application root/assets and common components review (ROOT-06)

### Files inspected
- Timestamped `report.md` — complete 108-capture human-readable audit report.
- `latest/report.json` and `latest/report.md` — complete latest mirrors of the timestamped report; JSON parsed and all 108 findings inspected.
- `postcss.config.ts`, `public/robots.txt`, `App.css`, `App.tsx`, `Edu360Logo.tsx`, and `components/README.md`.
- Eight assets: `favicon.ico`, `favicon.svg`, `vite.svg`, four platform-preview PNGs and `react.svg`. Binary headers and metadata inspected; no pixel-level visual inspection.
- Common components: `DiffTable.tsx`, `EmergencyContactPanel.tsx`, `FileDrop.test.tsx`, `FileDrop.tsx`, `PendingCredentials.tsx`, `PercentBars.css`, `PercentBars.tsx`, and `PersonPicker.tsx`.

### File observations

**Playwright report mirrors**
- Latest JSON and Markdown reports match the timestamped report snapshot: generated 2026-11-19T18:19:26.750Z, 108 captures across 18 routes, with the same aggregate counters and two console errors.
- The two console errors remain a 404 for `/favicon.ico` and a 401 from `/api/auth/login`. The repository contains both `public/favicon.ico` and favicon SVG declarations in the HTML shell reviewed earlier; the 404 therefore needs runtime/static-serving correlation rather than a claim that the asset is absent.
- All six data-protection captures show “Access unavailable”, with main/nav landmarks, no banner landmark, and 12 API calls per capture without failed/repeated calls. Authorization expectations remain unverified.

**Root, configuration and assets**
- PostCSS enables Tailwind CSS and Autoprefixer.
- `robots.txt` disallows every path for every user agent. This may be correct for a non-public deployment; confirm production indexing policy before treating it as an issue.
- `App.css` contains only a token-usage comment. `App.tsx` composes the outer Suspense/AppLoader, route title listener, route tree and top-positioned ToastHost.
- `Edu360Logo` supports full and mark variants, uses generated SVG IDs, provides title/description for the full logo and marks the compact mark decorative.
- The ICO header is valid (150 bytes, one image entry). The four preview PNGs have valid signatures and dimensions: login captures 1356×917; platform captures 1356×1111. SVG assets were fetched as source. No pixel review was performed.

**Common components**
- `DiffTable` renders a semantic table, row headers and an empty-state message.
- `EmergencyContactPanel` loads contact data with an active-effect guard, exposes editing only when `canEdit` and no load error, and reports load/save errors. Server-side authorization is outside this component review.
- `FileDrop` enforces its size limit for both picker and drop paths, but the `accept` attribute is only applied to the native input; dropped files are not checked against the accepted extension/type list. Retain as a validation candidate pending confirmation of the component's contract and parent-side validation.
- `PendingCredentials` renders temporary credentials and offers Copy/Share. Its Copy handler calls optional `navigator.clipboard.writeText` without awaiting/catching the result, then immediately displays “Copied”. If the Clipboard API is unavailable or the write is rejected, the success feedback can be false; this is a confirmed component-level behavior, but no new finding ID was assigned in this report-only pass.
- `PercentBars` documents values as 0–100 and clamps only the visual bar width; the displayed number uses the original input. Invalid caller values could therefore produce a clamped bar with an out-of-range label. Caller-contract validation remains a follow-up.
- `PersonPicker` uses a native controlled select nested in a label, so the visible label is implicitly associated. No separate `id`/ `htmlFor` is required for this structure.
- FileDrop tests cover oversized-file rejection and input reset, accepted-file callback, and accept-derived helper text; they do not cover drag/drop type rejection.

### Findings and validation candidates
- No new FE issue ID assigned.
- Confirmed behavior to track: PendingCredentials can display “Copied” even when the clipboard write is unavailable or rejected.
- Validation candidates: FileDrop dropped-file type enforcement; PercentBars caller range; robots.txt production policy; favicon 404 despite a repository ICO asset; and data-protection authorization state.
- No application code changed and no tests run.

### Progress
- [x] 25 files fetched and inspected; JSON report fully parsed; binary assets metadata-checked.
- [ ] Confirm runtime favicon serving, robots deployment policy and data-protection role expectations.
- [ ] Validate clipboard failure feedback, FileDrop drag/drop type contract and PercentBars caller ranges.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** app/src/components/common/PersonPicker.tsx  
**Next file:** app/src/components/common/PersonRolesCard.tsx  
**Tracker:** 208 / 746 files reviewed (27.88%); 538 remaining.  
**Tests:** None run.  
**Application code changes:** None.



## Section 82 — Shared person controls, academic pickers, feedback components and role navigation (ROOT-07)

### Files inspected
- Common person and academic components: `PersonRolesCard.tsx`, `SectionPicker.tsx`, `SignInAccountCard.tsx`, `StatusToggleRoster.tsx`, `SubjectAllocationPicker.tsx`, `WarningsPanel.tsx`, `WeekGrid.tsx`, `WeekGrid.test.tsx`, `components.test.tsx`, `exportList.ts`, and common component barrel exports.
- Feedback components and exports: `EmptyState.tsx`, `ErrorState.tsx`, `NoStaffProfileNotice.tsx`, `noStaffProfile.ts`, and feedback/root component barrels.
- Layout and role navigation: `PageHeader.tsx`, `RoleSwitcher.tsx`, `RoleSwitcher.test.tsx`, and layout barrel.
- Legacy UI adapters: `Badge.tsx`, `Button.tsx`, `Button.test.tsx`, and `Icon.tsx`.
- Supporting dependencies read to understand component behavior: `RoleSelect.tsx`, `InstitutionPicker.tsx`, role assignment and institution services, API error helpers, `PendingCredentials.tsx`, `FileDrop.tsx`, and `DiffTable.tsx`.

### File observations

**Person roles and sign-in account**
- `PersonRolesCard` loads role assignments and institution options separately. Role-assignment load failures are surfaced through a danger notice; institution-list failures are silently ignored, leaving the institution picker empty and the role-assignment action unavailable without an explanatory error. The child `RoleSelect` has its own loading/failure message, but it does not report the separate institution lookup failure.
- Role assignment creation is explicitly scoped to `INSTITUTION`; the UI does not offer tenant- or department-scope assignment in this card. This may be intentional for this shared staff/student card; verify against the intended role-administration workflow before treating it as a gap.
- The role list labels every `TENANT` assignment as “Whole school”. The tenant hierarchy supports more than school-only tenants, so this wording may be inaccurate for university/college tenants. Validate with the product terminology and tenant types before assigning a finding.
- `SignInAccountCard` guards its institution lookup against unmount/tenant changes. It intentionally chooses the first institution for the permission-check context; multi-institution authorization semantics should be confirmed with the backend contract.
- `PendingCredentials`'s clipboard success-feedback behavior was already recorded in Section 81; it was not duplicated here.

**Academic shared controls and timetable**
- `SectionPicker` and `SubjectAllocationPicker` are small controlled native-select wrappers. `StatusToggleRoster` exposes status selection with per-row accessible names and a read-only mode.
- `WeekGrid` implements a one-dimensional ARIA grid with roving tabindex and arrow/Home/End keyboard navigation. Its tests cover roles, keyboard movement, shrinking collections, and activation; no tests were run in this audit batch.
- `WarningsPanel` uses a fixed `id="warnings-title"`. If multiple instances are rendered on one page, the document contains duplicate IDs and each region's `aria-labelledby` can resolve ambiguously. Repository-wide usage and multi-instance rendering still require confirmation; retain as an accessibility validation candidate rather than assigning a finding ID.
- The shared component tests exercise basic selection callbacks, grid navigation, oversized file rejection, warning rendering and diff-table output. They do not establish responsive behavior or full keyboard/screen-reader conformance.

**Exports and feedback**
- `downloadCsv` quotes cell values and doubles embedded quotes, but it does not neutralize spreadsheet formula prefixes. Review caller-controlled values and the intended export threat model before deciding whether formula injection mitigation is required.
- `printAsPdf` interpolates the supplied title and column labels into HTML without escaping them; cell values pass through a helper that escapes ampersand and less-than. Callers were not fully traced in this batch, so this remains an input-trust/XSS validation candidate, not a confirmed finding.
- Feedback components mostly delegate to the design-system EmptyState/ErrorState/Notice implementations. `NoStaffProfileNotice` uses role-dependent school/institution wording; `isNoStaffProfileError` classifies Axios 404 responses as the no-staff-profile state, which should be checked against endpoint-specific 404 semantics at call sites.

**Role navigation and legacy adapters**
- `RoleSwitcher` uses an active-effect guard for its role-list request and removes its global active-role-required event listener on unmount. On role-switch failure, the catch block silently retains the previous role and does not expose an error message; the user receives no visible explanation. The existing test confirms the page and stored role remain unchanged, but does not assert user-facing failure feedback.
- The role-switch tests cover single-role display, multi-role selection, successful switch dispatch/navigation, and failed-switch state retention. They do not assert error feedback, permission reload failure, or rapid repeated selection behavior.
- The legacy Button adapter maps old variants/sizes/loading/full-width props to the design-system Button; its tests cover the ghost/full-width and loading mappings. Badge and PageHeader are thin design-system adapters.
- `Icon` renders decorative SVGs by default (`aria-hidden`, `focusable=false`) while spreading caller props afterward; callers can override those defaults. Verify whether overrideability is intentional and ensure meaningful icons receive accessible text at their usage sites.

### Findings and validation candidates
- No new finding ID assigned; no defect was confirmed to the standard required for a formal finding in this batch.
- Validation candidates: silent institution-list failure in `PersonRolesCard`; tenant-scope label “Whole school” across non-school tenant types; fixed duplicate warning-region ID; spreadsheet formula injection in CSV exports; unescaped print title/column labels; silent role-switch failure feedback; and caller overrides of decorative Icon accessibility defaults.
- Existing Section 81 clipboard feedback and FileDrop type-validation candidates remain cross-referenced and were not duplicated.

### Progress
- [x] 25 tracker files fully fetched and inspected; supporting dependencies were read where needed to understand behavior.
- [x] Tracker inventory updated; no application files changed.
- [ ] Validate the listed candidates against call sites, tenant terminology, permission contracts and rendered multi-instance pages.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** `app/src/components/ui/Icon.tsx`  
**Next file:** `app/src/components/ui/Spinner.tsx`  
**Tracker:** 233 / 746 files reviewed (31.23%); 513 remaining.  
**Tests:** None run.  
**Application code changes:** None.



## Section 83 — Shared UI adapters and design-system primitives (DS-10)

### Files inspected
- Shared UI adapters: `Spinner.tsx`, `ThemeToggle.tsx`, and the UI component barrel.
- Full design-system stylesheet: `components.css` (4,885 lines), including responsive, theme, focus, motion, navigation, form, table, modal, dashboard, tenant and feature-specific rules.
- Menu/loading/status/action primitives: `ActionMenu.test.tsx`, `ActionMenu.tsx`, `AppLoader.tsx`, `Badge.tsx`, and `Button.tsx`.
- Form and confirmation primitives: `CheckboxField.tsx`, `ConfirmDialog.test.tsx`, `ConfirmDialog.tsx`, `DateField.test.tsx`, `DateField.tsx`, and `DateTimeField.tsx`.
- Table and feedback primitives: `DataTable.test.tsx`, `DataTable.tsx`, `EmptyState.tsx`, and `ErrorState.tsx`.
- Structured content and metrics: `JsonDocumentBuilder.tsx`, `Kicker.tsx`, `LinkButton.tsx`, `MetricCard.test.tsx`, and `MetricCard.tsx`.
- Dialog regression coverage: `Modal.test.tsx`.

### File observations

**Design-system stylesheet and shared UI**
- The complete 4,885-line stylesheet was retrieved. It contains responsive rules at multiple breakpoints, light/dark theme selectors, focus-visible treatments, touch-target sizing and reduced-motion overrides. This is positive source-level coverage, not proof of visual consistency or accessibility across real devices.
- The stylesheet contains repeated selectors and media-query blocks, including repeated `.eds-empty-state`, `.eds-error-state`, `.eds-page-header` and navigation rules. This reinforces the already documented cascade/maintainability issue FE-DS-001; no duplicate issue ID was created.
- The `.theme-toggle--fab` rule contains repeated min-width/min-height declarations, and the stylesheet mixes shared tokens with feature-specific geometry and fallback literals. These remain part of FE-DS-001's consolidation scope; no broad token conversion is recommended before consumer review.
- `ThemeToggle` exposes a pressed state and uses stored-theme helpers; the shared UI barrel exports the common controls. `Spinner` and `Badge` are thin design-system adapters.
- `Button` centralizes variant class names as explicit literals, avoiding dynamic class construction that could be removed by Tailwind scanning. Busy state disables the native button and exposes `aria-busy`.

**ActionMenu and loading/feedback primitives**
- ActionMenu's current implementation and test coverage reconfirm FE-A11Y-004: the trigger remains focused when opened, and Tab/Shift+Tab focus departure does not close the menu. Arrow navigation and Escape restoration are implemented. No new ID was assigned.
- AppLoader uses a status role, busy state and accessible label. Its reduced-motion styling is present in the shared stylesheet.
- Badge renders a semantic tone class and forwards span attributes. EmptyState marks its decorative icon hidden from assistive technology. ErrorState uses an alert region.

**Forms and confirmation**
- CheckboxField associates its visible label through a required ID and combines hint and caller-provided `aria-describedby` values.
- DateField and DateTimeField reuse TextField rather than duplicating field markup; DateField's test checks label association and change forwarding.
- ConfirmDialog delegates to Modal, uses a string message as the dialog description, and keeps rich React-node content in the dialog body. Its tests cover both message forms and confirmation callback.
- LinkButton remains a native button for in-place actions; Kicker is a simple presentational heading label.

**DataTable**
- DataTable supports desktop table rendering, responsive mobile cards, loading skeletons, client-side pagination, optional row-details dialogs and caller-supplied server pagination.
- Existing tests cover desktop cells/actions, mobile-card content, pagination, empty/loading states and row-details behavior.
- The mobile clickable-card test still validates pointer activation only. The renderer creates a focusable `article role="listitem"` for a source row with `onClick`, without built-in Enter/Space activation or button semantics. This is the existing FE-A11Y-003 issue; this batch adds supporting evidence but does not duplicate the finding.
- Row-details mode adds focusability and Enter handling to a table row; Space activation and the corresponding accessible interaction model are not covered by the inspected tests. Retain this as a targeted validation point under the existing table accessibility review.

**Structured document builder and metric cards**
- JsonDocumentBuilder is controlled by its parent and supports text, number, boolean, object, array and null values, with add/remove/rename operations. Object-key renames reject empty and duplicate names. Array items use their current index as React keys, so removing an earlier item shifts subsequent keys; inspect focus/interaction behavior in a future targeted test before deciding whether stable item identity is required.
- MetricCard only draws a sparkline when real history is supplied; its test explicitly protects against synthesizing a positive trend for a zero value. The optional progress element forwards caller-supplied values and maximum without component-level range validation.
- KpiSparkline derives its SVG gradient ID from the sum of the data and label length. Different cards with the same derived value can produce duplicate document IDs; actual collision in a rendered page depends on the consumer data. Retain as a targeted validation candidate rather than assigning a finding without tracing live usages.

### Findings and validation candidates
- No new finding ID assigned in this batch.
- Existing issues reinforced: FE-DS-001 (duplicate/cascade-dependent stylesheet definitions), FE-A11Y-003 (clickable mobile DataTable cards lack built-in keyboard activation/appropriate action semantics), and FE-A11Y-004 (ActionMenu focus management and keyboard departure).
- Additional validation candidates: DataTable row-details keyboard semantics; JsonDocumentBuilder array item identity after removal; caller range validation for MetricCard progress; and uniqueness of KpiSparkline SVG gradient IDs when multiple cards render together.
- Tests were inspected only; none were executed. No visual or responsive browser run was performed.

### Progress
- [x] 25 tracker entries fully inspected; full 4,885-line component stylesheet retrieved.
- [x] Tracker inventory updated; existing finding IDs cross-referenced without duplication.
- [ ] Validate the remaining candidates against actual component consumers and rendered multi-instance pages.
- [ ] Continue with the next 25 unreviewed tracker entries.

**Last file finished:** `app/src/design-system/components/Modal.test.tsx`  
**Next file:** `app/src/design-system/components/Modal.tsx`  
**Tracker:** 258 / 746 files reviewed (34.58%); 488 remaining.  
**Tests:** None run.  
**Application code changes:** None.



## Section 84 — Academic module first-pass review (ACAD-01)

### Files reviewed
25 files were fetched and inspected in full on `sprint-3-development`:

- Academic workflow tests: AttendanceRegisterPage, MarksEntrySheetPage, StepInDialog, TimetableGenerationPanel, TimetableGenerationReview and TimetableGenerationWizard.
- Shared academic components: ClashWarningToast, MedicalExemptionModal, PublishGateBlockModal, StepInDialog and TimetableGenerationPanel.
- Academic pages: AssignmentManagementPage, AssignmentSubmissionReviewPage, AttendanceBulkUploadPage, AttendanceCorrectionRequestPage, AttendanceOversightPage, AttendanceRegisterPage, AttendanceShortagePage, DailyAttendanceSheetPage, ExamSchedulePage, HallTicketManagementPage, HomeworkCompliancePage, MarksEntrySheetPage, MedicalExemptionReviewPage and ReportCardViewerPage.

### New findings

**FE-PERF-001 — Medium — attendance pages refetch lookup data when selection state changes**

- **Files:** `AttendanceRegisterPage.tsx`, `AttendanceOversightPage.tsx`.
- **Evidence:** AttendanceRegisterPage's institution lookup effect depends on `institutionId` even though its purpose is to load the institution list; selecting an institution therefore reruns the same institution-list request. Its timetable-slot effect also depends on `slotId`, then sets the first slot when no slot is selected, causing the selected-slot state update to retrigger the same slot request. AttendanceOversightPage's institution-list effect likewise depends on `institutionId`, so changing the selected institution repeats that lookup.
- **Impact:** Avoidable network requests, loading churn and unnecessary work on common selection changes. The timetable effect can issue a duplicate request immediately after defaulting the first slot.
- **Recommendation:** Separate one-time tenant-level institution loading from institution selection state. Remove selected slot from the timetable lookup dependencies; use a stable query key for tenant/institution/section/date/session kind. Add request cancellation or stale-response guards to the related section/roster fetches.
- **Status:** Open; report-only. No code changed and no runtime request trace was performed.

**FE-STATE-001 — Low — attendance correction loading can remain stuck after the selected scope is cleared**

- **File:** `AttendanceCorrectionRequestPage.tsx`.
- **Evidence:** The attendance lookup effect sets `loading=true` when it starts. When the scope becomes incomplete, its early-return branch clears rows but does not clear loading. Cleanup marks the previous request inactive, so its `finally` deliberately skips `setLoading(false)`. If the user clears the section/group or changes institution while a request is pending, the loading state can remain true.
- **Impact:** The page can continue showing a loading state after there is no active request, obscuring the empty-state and preventing accurate feedback.
- **Recommendation:** Set loading false in the incomplete-scope branch and consider a request ID/AbortController pattern so only the latest request owns loading state.
- **Status:** Open; report-only.

**FE-ERROR-001 — Medium — a successful grade can be reported as failed if the subsequent refresh fails**

- **File:** `AssignmentSubmissionReviewPage.tsx`.
- **Evidence:** The grade POST succeeds and the page sets a success message, but the subsequent GET that refreshes submissions is inside the same `try`. If that GET fails, the shared `catch` displays “The submission was not graded,” even though the grade mutation already succeeded.
- **Impact:** The teacher receives a false failure message and may retry a grading action that has already been committed.
- **Recommendation:** Treat the grade POST and post-save refresh as separate outcomes. Preserve the successful mutation message; report refresh failure separately and provide a retry-refresh action without repeating the grade POST.
- **Status:** Open; report-only.

**FE-ERROR-002 — Medium — a successful medical-exemption decision can be reported as failed if the list reload fails**

- **File:** `MedicalExemptionReviewPage.tsx`.
- **Evidence:** The decision POST succeeds and sets a success message, then `await load()` runs inside the same `try`. If the list GET fails, the outer `catch` reports that the decision could not be made, although the server may already have accepted it.
- **Impact:** Reviewers may misunderstand the request's final state or repeat an approval/rejection.
- **Recommendation:** Separate decision mutation success from list refresh. Keep the decision confirmation and show a distinct refresh warning if reloading the queue fails.
- **Status:** Open; report-only.

**FE-DATA-001 — Medium — changing institution does not reset the selected exam cycle and paper state**

- **File:** `ExamSchedulePage.tsx`.
- **Evidence:** The institution-dependent lookup effect reloads sessions, offerings, subjects, rooms, teachers and semesters, but it does not clear `cycleId`, `scheduleId` or `schedules`. The institution picker updates `institutionId` without resetting those selected-cycle values. The existing cycle can therefore remain selected while the lookup data now belongs to another institution.
- **Impact:** The UI can display stale cycle/paper context and continue exposing the add-paper or invigilator workflow for an old cycle after the institution changes. Backend authorization remains authoritative, but the UI state is misleading and may cause failed or mis-scoped requests.
- **Recommendation:** On institution change, synchronously clear cycle, schedule, invigilator, and schedule-list state before loading the new institution's cycles. Ensure the selected cycle belongs to the current institution before rendering cycle actions.
- **Status:** Open; report-only.

**FE-DATA-002 — Medium — blank marks can be silently submitted as zero for a present student**

- **File:** `MarksEntrySheetPage.tsx`.
- **Evidence:** The “Marks obtained” input is not marked `required`. When the student is not marked absent and the field is blank, `Number(marks)` converts the empty string to `0`, and the form submits that value.
- **Impact:** An omitted mark can be recorded as an intentional zero, creating an incorrect academic result that may proceed into moderation.
- **Recommendation:** Require a marks value when `absent=false`, validate it as a finite number within the exam's maximum marks, and keep the absent path explicitly sending `null`.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- AttendanceRegisterPage has an automatic roster-loading effect and a separate manual “Load class roster” action. Confirm intended UX and ensure both paths cannot race and overwrite a newer roster.
- AttendanceRegisterPage and AttendanceOversightPage have asynchronous section/roster requests that should be checked for stale-response protection when the institution, section or date changes.
- AttendanceRegisterPage's keyboard helper maps `O` to approved leave, while the visible mark chip uses `L`; the helper text does say `O`. Confirm that the displayed shortcut and keyboard shortcut are intentionally different.
- AttendanceBulkUploadPage and ReportCardViewerPage revoke download object URLs immediately after `link.click()`; verify cross-browser download behavior and use delayed cleanup where needed.
- AssignmentManagementPage and MarksEntrySheetPage, plus MedicalExemptionReviewPage, still use legacy `form-grid`, native fields/buttons and raw table markup rather than the shared PageHeader/Panel/field primitives. This is a consistency and accessibility remediation candidate, not a confirmed runtime defect.
- TimetableGenerationPanel uses a multi-step flow and separate requests for setup, substitute search, generation, swap and publication. Tests cover core wizard progression, unplaced-period handling, substitute results, review modes and swap/publish paths. The test suite does not establish full API/backend correctness or browser-level responsive behavior.
- Attendance tests cover canonical statuses, half-day submission, live summary and disabled save while unmarked. They do not cover stale-response races, duplicate lookup calls, partial multi-request save failure or keyboard shortcuts.
- Hall-ticket, homework-compliance, medical-exemption and report-card workflows were source-reviewed only; API permissions, backend invariants and end-to-end user journeys still require integration testing.

### Progress and verification

- [x] 25 academic files fully fetched and inspected.
- [x] Six new findings recorded: FE-PERF-001, FE-STATE-001, FE-ERROR-001, FE-ERROR-002, FE-DATA-001 and FE-DATA-002.
- [x] Tracker file statuses and next-file pointer updated.
- [ ] Execute targeted component tests and end-to-end flows in a controlled test environment.
- [ ] Continue the remaining academic pages and feature workflows.

**Last file finished:** `app/src/features/academic/pages/ReportCardViewerPage.tsx`  
**Next file:** `app/src/features/academic/pages/ResultsAndMarksheetPage.tsx`  
**Unique inventory progress:** 261 / 746 files (35.00%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 85 — Results, student records and timetable grid review (ACAD-02)

### Files reviewed
Six files were fetched and inspected in full on `sprint-3-development`:

- `app/src/features/academic/pages/ResultsAndMarksheetPage.tsx`
- `app/src/features/academic/pages/StudentMedicalExemptionPage.tsx`
- `app/src/features/academic/pages/StudentRecordsCorrectionPage.tsx`
- `app/src/features/academic/pages/TimetableGridPage.tsx`
- `app/src/features/academic/pages/TimetableGridView.test.tsx`
- `app/src/features/academic/pages/TimetableGridView.tsx` (572 lines)

### New findings

**FE-DATA-003 — Medium — marksheet remains visible for an outdated search selection**

- **File:** `ResultsAndMarksheetPage.tsx`.
- **Evidence:** The marksheet is cleared when the institution changes and when a new search starts, but changing the exam selection or editing the admission-number field does not clear the existing `marksheet` state.
- **Impact:** After changing the exam or admission number, the page can continue displaying a marksheet returned for the previous search. A user may mistake that result for the currently selected student/exam.
- **Recommendation:** Clear the displayed marksheet whenever either search criterion changes. Prefer storing the query identity alongside the response and render the marksheet only when its institution, exam and admission number still match the current form state.
- **Status:** Open; report-only.

**FE-STATE-002 — Medium — institution lookup responses can overwrite a newer institution selection**

- **File:** `ResultsAndMarksheetPage.tsx`.
- **Evidence:** The institution-dependent effect calls `loadInstitutionData()`, which captures the current institution ID and issues exam/publication requests. There is no active-request guard or cancellation. If the user changes institutions before the earlier request completes, the earlier response can resolve later and overwrite the exam/publication lists for the newly selected institution.
- **Impact:** The dropdowns can show exams or publications from the wrong institution, creating misleading context and potentially causing failed or incorrectly targeted follow-up actions.
- **Recommendation:** Add an AbortController or effect-scoped active flag and ignore stale responses. Keep loading state owned by the latest request.
- **Status:** Open; report-only.

**FE-STATE-003 — Medium — timetable requests can complete out of order when filters change**

- **File:** `TimetableGridView.tsx`.
- **Evidence:** The `load` callback fetches timetable slots for the current institution, session, view mode and filters, then unconditionally calls `setSlots(res.data)`. The effect invokes it whenever those dependencies change, but there is no request identity, cancellation or stale-response guard. Its `finally` also unconditionally clears `slotsLoading`.
- **Impact:** A slower response for an earlier filter selection can replace the results for a newer selection. An earlier request can also clear the loading indicator while a later request remains pending.
- **Recommendation:** Use AbortController or a monotonically increasing request ID; only the latest request should update slots, errors and loading state.
- **Status:** Open; report-only.

**FE-ERROR-004 — Medium — timetable slot creation can succeed while the UI reports the overall action as failed**

- **File:** `TimetableGridView.tsx`.
- **Evidence:** `createSlot` first POSTs the timetable slot. If the period is online, it then makes a separate POST to create the meeting link. Both calls share one `try/catch`. If the second request fails, the catch displays a timetable-slot creation error even though the first POST has already created the draft slot.
- **Impact:** The user can believe no period was created and retry, potentially creating duplicate draft periods. The current message does not distinguish the persisted slot from the failed meeting-link setup.
- **Recommendation:** Treat slot creation and meeting-link provisioning as separate outcomes. Once the slot POST succeeds, retain its ID and report that the draft exists; show a specific meeting-link setup failure and offer a retry for that step without recreating the slot.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `ResultsAndMarksheetPage.tsx` uses one `loading` state for both institution data and marksheet search. Concurrent operations can therefore make the loading indicator inaccurate; consider independent loading states for each workflow.
- The marksheet PDF download immediately revokes its object URL after `link.click()` and has no dedicated busy state. Validate download behaviour across supported browsers and use delayed cleanup if required.
- Result withdrawal and republication call `loadInstitutionData()` after the mutation. That loader catches its own refresh error and sets an error message; the mutation success message can remain visible at the same time. Separate mutation confirmation from refresh status so users understand both outcomes.
- `StudentRecordsCorrectionPage.tsx` shares a single loading flag across student search, note loading and approved-correction loading. These actions should be checked for overlapping requests and independent loading feedback.
- `StudentRecordsCorrectionPage.tsx` correctly describes append-only note correction in the UI; source inspection alone does not establish that the backend enforces immutability, author-only correction or approval requirements.
- `StudentMedicalExemptionPage.tsx` and the student-facing modal were reviewed as a workflow entry point. End-to-end submission, attachment validation, date-range validation and server-side enrollment checks still need integration coverage.
- `TimetableGridView.tsx` loads timetable setup, conflict slots, display labels and the active grid through separate effects. The display-label effect uses `Promise.allSettled`, which permits partial lookup failure; users may see fallback labels such as “Subject”, “Class” or “Teacher” without an explicit lookup warning.
- `TimetableGridView.tsx` creates a slot and then optionally provisions an online meeting link as a second mutation. This is the basis of FE-ERROR-004; no backend transaction or compensating action is visible in this frontend file.
- Drag-and-drop slot movement calls the update endpoint without setting the shared `busy` state or disabling subsequent moves. Validate concurrent drag operations and stale slot updates.
- Date defaults for timetable validity and online occurrence use `new Date().toISOString().slice(0,10)`, which derives a UTC calendar date rather than a local calendar date. Validate around local midnight for users outside UTC.
- The 200-line timetable test file covers name-based display, single-institution behaviour, slot creation, role-based view-only controls, room management, publishing, mobile day-by-day rendering and the empty-state checklist. These are useful component tests, but they do not cover out-of-order filter responses, partial online-meeting provisioning failure, drag race conditions or backend conflict enforcement.

### Progress and verification

- [x] Six files fully fetched and inspected.
- [x] Four new findings recorded: FE-DATA-003, FE-STATE-002, FE-STATE-003 and FE-ERROR-004.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Execute the timetable component tests and add regression tests for stale requests and partial meeting-link provisioning.
- [ ] Continue the admissions feature and then remaining application inventory.
 
**Last file finished:** `app/src/features/academic/pages/TimetableGridView.tsx`  
**Next file:** `app/src/features/admissions/__tests__/AdmissionCyclesPage.test.tsx`  
**Unique inventory progress:** 267 / 746 files (35.79%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 86 — Admissions module first-pass review (ADM-01)

### Files reviewed
Nine files were fetched and inspected in full on `sprint-3-development`:

- Tests: `admissions/__tests__/AdmissionCyclesPage.test.tsx`, `ApplicantPortalPage.test.tsx`, `MeritListGenerationPage.test.tsx`.
- Components: `admissions/components/AdmissionEnquiryPanel.tsx`, `MeritApprovalModal.tsx`.
- Pages: `admissions/pages/AdmissionCyclesPage.tsx`, `ApplicantPortalPage.tsx`, `ApplicationScrutinyPage.tsx`, `MeritListGenerationPage.tsx`.

### New findings

**FE-PERF-003 — Medium — admission enquiry list reloads when the selected cycle changes**

- **File:** `AdmissionEnquiryPanel.tsx`.
- **Evidence:** The `load` callback fetches admission cycles and enquiries, and its dependency list includes `cycleId). An effect invokes `load` whenever that callback changes. On initial load, the first returned cycle is assigned to `cycleId`; that state update recreates `load` and causes the effect to fetch the same cycles and enquiries again. Subsequent cycle changes repeat both list requests even though those two list endpoints are scoped by institution, not the selected cycle.
- **Impact:** Unnecessary duplicate API traffic and avoidable loading flicker whenever the user selects another admission cycle.
- **Recommendation:** Separate institution-scoped cycle/enquiry loading from cycle-scoped document-checklist loading. The list loader should depend on tenant and institution only; keep the checklist request dependent on cycle ID.
- **Status:** Open; report-only.

**FE-VALIDATION-001 — Low — admission-cycle form does not enforce date order or non-negative application fee**

- **File:** `AdmissionCyclesPage.tsx`.
- **Evidence:** The application-open and application-close date fields are required, but the close date has no `min={start}` constraint and there is no explicit start-before-or-equal-to-end validation. The application fee input is numeric but has no minimum, and the submit-disabled condition does not reject a negative fee.
- **Impact:** The client can submit an inverted application window or a negative application fee to the API. Backend validation may reject these values, but the form does not prevent the invalid input or explain it before submission.
- **Recommendation:** Set the close date minimum to the opening date; add explicit date-order validation; set application fee minimum to zero and validate finite numeric values. Confirm equivalent server-side validation remains authoritative.
- **Status:** Open; report-only.

**FE-DATA-004 — Medium — failed merit-list item loading can leave a previous ranking visible under a new selection**

- **File:** `MeritListGenerationPage.tsx`.
- **Evidence:** `loadItems(id)` updates `selectedList` before fetching the new list's items. If the GET fails, it sets an error but does not clear `items`. The ranked-applicants panel continues rendering the previous `items` collection while the selected list ID points to the newly requested list.
- **Impact:** Reviewers can mistake the previous merit ranking for the ranking they just selected.
- **Recommendation:** Clear `items` before loading a different list, track loading/error state for the ranking panel, and associate returned items with the requested list ID before rendering.
- **Status:** Open; report-only.

**FE-DATA-005 — Medium — application scrutiny queue remains visible after institution scope changes**

- **File:** `ApplicationScrutinyPage.tsx`.
- **Evidence:** Changing the institution updates `institutionId), but the change handler does not clear `rows). The previous institution's scrutiny queue therefore remains rendered until the reviewer explicitly loads the new institution's applications.
- **Impact:** The page can display applicant records from the previous institution beneath the newly selected institution filter. This is a confusing and potentially sensitive cross-scope presentation issue; backend tenant/institution authorization was not tested here.
- **Recommendation:** Clear the queue and any institution-scoped notes/fee-reference state immediately when institution changes. Display an explicit unloaded state until the new institution's queue is fetched, and guard against stale responses.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The admission-cycle page's tests cover school-versus-college target selection, class/program lookup choice, reserved-seat versus quota wording and cycle submission. They do not cover invalid date ordering, negative fees, capacity edge cases or institution-switch request races.
- The applicant portal tests cover restoring the latest application, fee/verification status presentation, and blur-triggered name, email and phone validation. They do not cover multi-file partial upload failures, upload progress, MIME/content validation, seat-decision races or applicant switching.
- `ApplicantPortalPage.tsx` uploads the selected files sequentially. If a later upload fails, earlier uploads may already have succeeded, but the UI presents one aggregate error and does not identify which files completed. Consider per-file progress and retry state; server-side scanning and validation must remain authoritative.
- `ApplicationScrutinyPage.tsx` uses one `busy` string for document downloads, fee confirmation and scrutiny decisions. Concurrent actions on different rows can overwrite that state and make per-row busy indicators unreliable.
- `ApplicationScrutinyPage.tsx` immediately revokes its download object URL after triggering the anchor click. Validate download behaviour in supported browsers and delay cleanup if necessary.
- `MeritListGenerationPage.tsx` exposes generation and list/seat loading without dedicated loading state for each data region. Verify duplicate-click protection and partial refresh behaviour for generation, approval, seat allocation, fee confirmation and conversion.
- `MeritApprovalModal.tsx` communicates that master merit-list approval is a controlled, individual action and names the authorized approver categories. Frontend presentation does not prove the backend enforces non-delegability or blocks bulk approval.
- `AdmissionEnquiryPanel.tsx` correctly makes document checklist selection cycle-specific, but the list-fetch effect currently combines institution-level and cycle-level concerns. Refactor only after confirming the expected request contract and tests.
- The current component tests do not prove server-side quota capacity integrity, admission fee confirmation integrity, duplicate application prevention, merit rank correctness, seat-allocation fairness or conversion transactionality. These require backend/integration tests.

### Progress and verification

- [x] Nine admissions files fully fetched and inspected.
- [x] Four new findings recorded: FE-PERF-003, FE-VALIDATION-001, FE-DATA-004 and FE-DATA-005.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for institution-scope clearing, merit-list fetch failures and enquiry request counts.
- [ ] Continue the approvals module and remaining application inventory.

**Last file finished:** `app/src/features/admissions/pages/MeritListGenerationPage.tsx`  
**Next file:** `app/src/features/approvals/pages/ApprovalInboxPage.tsx`  
**Unique inventory progress:** 276 / 746 files (37.00%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 87 — Approvals and authentication review (AUTH-01)

### Files reviewed
15 files were fetched and inspected in full on `sprint-3-development`:

- Approval workflow: `approvals/pages/ApprovalInboxPage.tsx`.
- MFA enrolment: `auth/components/AuthenticatorSetup.css`, `AuthenticatorSetup.test.tsx`, `AuthenticatorSetup.tsx`, `authenticatorLink.ts`.
- Recovery codes and MFA reset: `BackupCodes.css`, `BackupCodes.tsx`, `BackupCodesSection.tsx`, `MfaRecovery.test.tsx`, `MfaResetDialog.tsx`.
- Password and login: `ChangePasswordPage.test.tsx`, `ChangePasswordPage.tsx`, `LoginPage.test.tsx`, `LoginPage.tsx`, `serverMessage.ts).

### New findings

**FE-SECURITY-001 — High — login draft persists the user's password and MFA enrolment secret in sessionStorage**

- **File:** `LoginPage.tsx`.
- **Evidence:** `saveLoginDraft` serializes a `LoginDraft` object into `sessionStorage`. It is called after `MFA_REQUIRED` with `{ email, password, step: "code" }`, and after `MFA_ENROLMENT_REQUIRED` with the password plus the pending enrolment object, which contains the authenticator secret and QR payload. The component also restores the password and enrolment from that stored object on mount.
- **Impact:** The user's plaintext password and TOTP enrolment secret are available to JavaScript running on the same origin for the lifetime of the session-storage entry. Any successful same-origin script injection or compromised dependency can read these values. A 15-minute expiry does not make browser storage an appropriate location for reusable credentials or MFA seeds.
- **Recommendation:** Do not persist passwords or TOTP secrets in localStorage/sessionStorage. Keep the password in component memory for the active challenge only, or redesign the continuation around a short-lived, opaque server-issued challenge token that is not equivalent to the password or MFA seed. Clear any legacy draft key during migration and on cancellation, expiry, lockout and success. Add a regression test asserting that no credential or enrolment secret is written to web storage.
- **Status:** Open; high-priority security remediation. Report-only; no code changed.

**FE-APPROVAL-001 — Medium — decision remark is retained when the approver switches to another request**

- **File:** `ApprovalInboxPage.tsx`.
- **Evidence:** The selected approval request changes through `setSelectedId`, and the detail-loading effect refreshes the request and clears feedback, but the `remark` state is not reset when `selectedId` changes.
- **Impact:** Text written as context for one approval can remain in the decision field for a different request. If the approver rejects the second request without noticing, the first request's remark can be recorded against the wrong approval.
- **Recommendation:** Clear the remark whenever the selected request changes. Consider a request-specific draft keyed by approval request ID only if preserving unsent remarks is an intentional requirement. Add a test that enters a remark, switches requests and confirms the new request starts with an empty field.
- **Status:** Open; report-only.

**FE-UX-001 — Low — closing the backup-code dialog can discard the only displayed copy without confirmation**

- **File:** `BackupCodesSection.tsx`.
- **Evidence:** Once new recovery codes have been issued, `close()` clears the `codes` state and password. It sets `done=true` whenever codes existed, regardless of whether the user checked the “I have saved these codes” confirmation inside `BackupCodes`. The completion message then says the new codes are active and old codes no longer work.
- **Impact:** A user can close the one-time display without confirming they saved the codes. The newly issued codes are then no longer available to copy or download, while the previous set has already been replaced.
- **Recommendation:** Require an explicit saved confirmation before treating the one-time display as complete. If dismissal is allowed, explain that the current codes will be lost and provide a safe regenerate path; do not report “saved” or “done” when the confirmation was not given.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The login page intentionally stores an email and challenge step to resume MFA after reload. That continuation goal should be retained without persisting the password, TOTP seed or QR secret in browser storage.
- `cancelEnrolment()` changes the in-memory step back to password but does not clear the previously saved enrolment draft. This leaves the stored password and enrolment secret available for restoration until expiry or another path clears the draft; it is included in FE-SECURITY-001.
- `AuthenticatorSetup.tsx` clears the six-digit code immediately after calling `onConfirm`. If enrolment fails, the user must re-enter the code. This is acceptable from a security perspective, but confirm the intended retry UX.
- `BackupCodes.tsx` creates a text-file object URL and revokes it immediately after clicking the download anchor. Validate whether the file reliably downloads in all supported browsers; delay URL revocation if required.
- `BackupCodesSection.tsx` requires the current password before generating a new set and warns that the old codes are replaced. Its tests cover the password gate, one-time display, replacement notice and friendly handling of unavailable recovery endpoints.
- `MfaResetDialog.tsx` requires a trimmed reason of at least five characters and explains the effects of reset. The component test covers reason validation and server error display; backend authorization, self-reset prevention, audit persistence and sign-out invalidation still require integration verification.
- `ChangePasswordPage.tsx` enforces a minimum of eight characters and matching confirmation in the client. The source does not establish that this matches the configured Keycloak password policy; the server must remain authoritative. The page starts the inactivity tracker and its test covers idle sign-out.
- `LoginPage.tsx` prefetches the dashboard chunk for every validly submitted login attempt before authentication outcome is known. This is an intentional latency optimization but may download a protected destination chunk for failed attempts; measure its impact before changing it.
- The login tests cover suspended tenant messaging, lockout, password expiry, MFA-required flow, in-app enrolment, invalid/expired setup codes, recovery-code switching and backup-code display. They do not assert that secrets are absent from sessionStorage or test cancellation/reload of an enrolment challenge.
- The approval inbox guards stale detail responses with an effect-scoped active flag and requires a remark for rejection. It rechecks role, approval sequence and scope on the server according to the UI text; only backend tests can prove those controls.

### Progress and verification

- [x] 15 approval/authentication files fully fetched and inspected.
- [x] Three new findings recorded: FE-SECURITY-001, FE-APPROVAL-001 and FE-UX-001.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add security regression tests for credential-free challenge persistence and cancellation cleanup.
- [ ] Add approval-request remark-reset test and backup-code dismissal test.
- [ ] Continue the branding and campus-operations modules.

**Last file finished:** `app/src/features/auth/serverMessage.ts`  
**Next file:** `app/src/features/branding/TrialExpiredBanner.test.tsx`  
**Unique inventory progress:** 282 / 746 files (37.80%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 88 — Tenant branding and trial-state review (BRAND-01)

### Files reviewed
Four files were fetched and inspected in full on `sprint-3-development`:

- `branding/TrialExpiredBanner.test.tsx`
- `branding/TrialExpiredBanner.tsx`
- `branding/useTenantBranding.test.ts`
- `branding/useTenantBranding.ts`

Related service dependencies were also inspected for context:

- `app/src/services/trialNotice.ts`
- `app/src/App.tsx`
- `app/src/main.tsx`

### Review outcome

No new confirmed defect was assigned in this batch.

- Trial-expiry state is stored per browser tab in sessionStorage and broadcast through a custom event. The banner listens for that event and cleans up its listener on unmount.
- The banner test covers the no-notice state, a dated trial-expiry event and persistence within the same tab.
- Tenant branding validates primary/accent colours against a six-digit hexadecimal pattern before applying design-system CSS variables.
- Branding is cached by tenant ID; in-flight fetches are shared through a pending-promise map. The logo is fetched as a blob and represented by an object URL.
- The hook guards state application after unmount and removes CSS variables that it applied during cleanup.
- Tests cover initial fetch, logo fetch, cache reuse on remount, CSS token application/cleanup and switching between tenant A, tenant B and a null tenant.

### Additional validation candidates

- `clearBrandingCache` removes a pending-promise entry, but it does not cancel the underlying network request. If a fetch completes after the cache is cleared, `fetchBranding` can still write the result into the cache. Confirm all cache-clear call sites and whether this can repopulate a cache after logout or a branding reset.
- Validate object URL lifecycle when branding is cleared while a logo request is still in flight. The current cache cleanup revokes object URLs already in the cache; it cannot revoke an object URL that has not yet been created.
- The tests do not cover two concurrent hook consumers for the same tenant, stale in-flight cache completion after explicit clearing, invalid colour values, or logo-fetch failure after branding succeeds.
- `trialNotice.ts` intentionally retains the expiry signal for the rest of the current tab and exposes a clear operation. Confirm the sign-out/new-sign-in flow calls `clearTrialExpired` at the appropriate point; the inspected files show the service and app shell but not every caller.

### Progress and verification

- [x] Four branding files fully fetched and inspected.
- [x] Related trial-notice service and app bootstrap context inspected.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Validate cache clearing against logout, tenant switching and branding update call sites.
- [ ] Continue campus operations workflows.

**Last file finished:** `app/src/features/branding/useTenantBranding.ts`  
**Next file:** `app/src/features/campus-operations/api/campusOperationsApi.ts`  
**Unique inventory progress:** 286 / 746 files (38.34%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 89 — Campus operations review (CAMPUS-01)

### Files reviewed
Twelve files were fetched and inspected in full on `sprint-3-development`:

- API/types: `campus-operations/api/campusOperationsApi.ts`.
- Screen contract: `campus-operations/pages/C16ScreenCopyAndStateContract.test.tsx`.
- Executive dashboard: `ExecutiveDashboardPage.test.tsx`, `ExecutiveDashboardPage.tsx`.
- Library: `LibraryCatalogPage.test.tsx`, `LibraryCatalogPage.tsx`.
- Communications: `MessageComposerPage.test.tsx`, `MessageComposerPage.tsx`.
- Notices: `NoticeBulletinPage.test.tsx`, `NoticeBulletinPage.tsx`.
- Transport: `TransportRoutePage.test.tsx`, `TransportRoutePage.tsx`.

### New findings

**FE-PERF-004 — Medium — library catalogue search refetches unrelated library registers on every keystroke**

- **File:** `LibraryCatalogPage.tsx`.
- **Evidence:** The main `load` callback depends on `query`, and an effect invokes it whenever the callback changes. The callback reloads the catalogue and, based on permissions, also fetches circulation, overdue, reservations, fines, waiver requests and fine-policy/member-policy data. Each character typed into the catalogue search therefore reruns the full multi-register load.
- **Impact:** Unnecessary network traffic and sequential requests while a user is simply searching for a book. The callback clears several registers before reloading them, which can also cause visible flicker.
- **Recommendation:** Separate catalogue search from the other library register loaders. Debounce or explicitly submit the search, and load circulation/fines/policy data only on initial scope load or after a relevant mutation. Use independent loading/error states per panel.
- **Status:** Open; report-only.

**FE-DATA-006 — Medium — available-copy response can belong to a previously selected book**

- **File:** `LibraryCatalogPage.tsx`.
- **Evidence:** Changing `issueBookId` triggers `loadCopies`. The function clears the current copies, awaits the selected book's copy request and then unconditionally writes the returned copies and first copy ID into state. There is no cancellation or request identity check.
- **Impact:** If a user changes books quickly and the earlier request finishes last, the “Available copy” dropdown can show copies for the previous book while the selected book field shows the new book. The issue request can then send a book ID and copy ID from different catalogue records; backend validation should reject it, but the UI state is inconsistent.
- **Recommendation:** Guard copy responses by the current book ID or use AbortController/request IDs. Clear `issueCopyId` immediately when the selected book changes, and only set it from the latest matching response.
- **Status:** Open; report-only.

**FE-STATE-005 — Medium — transport stop lookup has a stale permission dependency and no stale-response guard**

- **File:** `TransportRoutePage.tsx`.
- **Evidence:** `loadStops` checks `canView` but its `useCallback` dependency list contains `canManage` instead of `canView`. A permission change that changes `canView` without changing `canManage` will not recreate the callback or rerun the effect. The request also unconditionally sets the returned stops and default pickup/drop selections after awaiting the API, even if the selected route has changed in the meantime.
- **Impact:** Stop loading may not react correctly to a view-permission change, and a slower request for an earlier route can populate the stop selectors for a later selected route.
- **Recommendation:** Depend on `canView` and use a request identity or AbortController keyed by tenant, institution and route ID. Ignore responses that do not match the current selection.
- **Status:** Open; report-only.

**FE-DATA-007 — Medium — adding a route stop after removing another can create duplicate stop-order values**

- **File:** `TransportRoutePage.tsx`.
- **Evidence:** Each stop receives its initial `order` from its array index. Removing a stop filters the array but does not renumber the remaining stops. “Add another stop” assigns the new stop's order using `current.length`. For example, removing the middle stop from orders 0, 1, 2 leaves 0 and 2; adding a stop then assigns order 2 again.
- **Impact:** The create-route payload can contain duplicate `order` values, making the intended stop sequence ambiguous or causing backend validation failure.
- **Recommendation:** Normalize stop order to contiguous zero-based values after add/remove, or derive order from the current array index at submission. Add a test for remove-middle-then-add and assert unique ascending order values.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The campus operations API centralizes the notice, library, communications, transport and executive-dashboard endpoint calls and DTOs. Source inspection does not confirm the matching backend route contracts, permission enforcement, tenant isolation or transaction guarantees.
- `LibraryCatalogPage.tsx` performs multiple register requests sequentially. In addition to FE-PERF-004, this makes initial page load latency depend on the sum of several endpoint latencies. Consider parallelizing independent reads with `Promise.allSettled` and displaying panel-specific failures.
- The library borrower lookup and managed-copy lookup do not have stale-response guards when institution/book selection changes. Validate that data from an earlier scope cannot be shown after a scope switch.
- Library issue, return, renew, fine collection and waiver actions are mutation-heavy and use one shared `busy` state. Backend enforcement of copy availability, renewal limits, fine balance, waiver approval separation and append-only financial records needs integration testing.
- The library screen test is only an eight-line smoke test for title and empty catalogue state. It does not cover circulation, fines, policy validation, copy selection, race conditions or mutation outcomes.
- `MessageComposerPage.tsx` uses active guards for the recipient lookup, but template and audience lookup effects do not use active guards. Validate stale response handling when institution, group type or audience kind changes.
- The communications page deliberately distinguishes queue acceptance from provider delivery and reports `WAITING_PROVIDER` without claiming a message was sent. Tests cover the provider-not-configured message and school/college group scopes.
- `NoticeBulletinPage.tsx` loads notices and audience choices separately. Both effects can complete after the institution selection changes; add request-scope guards so a previous institution's notices or audience options cannot overwrite the new scope.
- Notice publishing uses a two-step draft-then-publish process. If the publish step fails, the UI notes that the draft may remain; verify draft recovery and retry behaviour end to end.
- `ExecutiveDashboardPage.tsx` keys displayed metrics by tenant and institution, which avoids showing a previous institution's metrics as the current scope. The institution-list effect includes `selectedInstitution` as a dependency and can repeat the institution lookup after auto-selecting the default institution; consider separating initial lookup from selection state.
- The executive dashboard test checks only the title and two returned metric values. It does not cover tenant/institution switching, read-only permission behaviour, error state or refresh races.
- The transport manifest test confirms stop ordering and pickup/drop details in the print-only sheet. The source conditionally includes parent phone numbers only for transport managers. Validate print privacy, route cancellation, capacity enforcement, passenger eligibility and fee integration end to end.
- The C16 source-contract test checks that key campus/document/governance screens expose loading, empty, error, validation, permission and success states, and that school/college terminology is differentiated. These source-pattern checks are useful guardrails but do not prove that the states render correctly under real API responses.

### Progress and verification

- [x] Twelve campus-operations files fully fetched and inspected.
- [x] Four new findings recorded: FE-PERF-004, FE-DATA-006, FE-STATE-005 and FE-DATA-007.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for library search request isolation, stale copy responses, transport stop races and stop-order normalization.
- [ ] Continue the community and dashboard modules.

**Last file finished:** `app/src/features/campus-operations/pages/TransportRoutePage.tsx`  
**Next file:** `app/src/features/community/api/communityApi.ts`  
**Unique inventory progress:** 298 / 746 files (39.95%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 90 — Community and dashboard review (COMM-DASH-01)

### Files reviewed
Nineteen files were fetched and inspected in full on `sprint-3-development`:

- Community API and page: `community/api/communityApi.ts`, `community/pages/CommunityPage.tsx`, `CommunityPage.test.tsx`.
- Dashboard API and shared layout: `dashboard/api/dashboardService.ts`, `DashboardPanel.tsx`, `GenericWorkspace.tsx`, `dashboard/components/index.ts`, `dashboard/pages/DashboardPage.tsx`.
- Admin and role workspaces: `AdminOverview.tsx`, `RoleWorkspace.tsx`, `RoleWorkspace.test.tsx`.
- Engagement and feed: `EngagementPanels.tsx`, `EngagementPanels.test.tsx`, `RolePortalFeed.tsx`, `RolePortalFeed.test.tsx`.
- Setup and student dashboards: `SetupGuideCard.tsx`, `SetupGuideCard.test.tsx`, `StudentDashboard.tsx`, `StudentDashboard.test.tsx`.

### New findings

**FE-PERF-005 — Medium — changing the community audience reloads the entire feed and events**

- **File:** `CommunityPage.tsx`.
- **Evidence:** The main `load` callback fetches audiences, feed, events and guardian photo consents, then moderation data when permitted. Its dependency list includes `audienceChoice` and `eventAudience`, even though those values are only used to set defaults after the fetch. The effect invokes `load` whenever the callback changes. Initial default selection therefore triggers another full load, and changing either audience selection repeats the feed, events and other institution-level reads.
- **Impact:** Unnecessary network requests and loading flicker during normal post/event composition.
- **Recommendation:** Separate institution-level feed/event/consent loading from audience selection state. Set default audience choices from the initial response without making them dependencies of the full-page loader. Reload only the data affected by a changed scope.
- **Status:** Open; report-only.

**FE-STATE-008 — Medium — community load responses can overwrite data after an institution change**

- **File:** `CommunityPage.tsx`.
- **Evidence:** The main `load` function awaits multiple institution-scoped endpoints and then unconditionally writes audiences, posts, events, child consents, moderation queue and hidden comments into component state. Unlike the student-tag, gallery, attendee and gallery-tag effects, this loader has no active-request guard or request identity.
- **Impact:** If an institution changes while a previous load is pending, the earlier institution's data can resolve last and replace the currently selected institution's feed and related data. This is a cross-scope presentation risk; backend isolation was not tested.
- **Recommendation:** Add an AbortController or request identity keyed by tenant and institution. Apply all returned state only if the request still matches the current scope.
- **Status:** Open; report-only.

**FE-DATA-008 — Medium — retrying a gallery photo after a tag failure can create a duplicate gallery item**

- **File:** `CommunityPage.tsx`.
- **Evidence:** `addGallery` uploads a file, creates the gallery item, then tags selected students one by one. If a tag request fails after gallery creation, `createdGalleryItemId` is used to show a message that the photo was saved but some tags failed. However, the selected file and consent state are retained, and the same Add gallery photo action remains available. Retrying runs the upload and gallery-item creation steps again before attempting the tags.
- **Impact:** A user following the retry path can create duplicate gallery items for the same photo while the original item remains saved.
- **Recommendation:** Persist the created gallery item ID in state and make tag retry operate only on the existing item. After partial success, clear or disable the upload/create action and present a distinct tag-retry workflow.
- **Status:** Open; report-only.

**FE-MOD-001 — Medium — one moderation reason field is shared across every queue item**

- **File:** `CommunityPage.tsx`.
- **Evidence:** Each moderation row renders a `TextField` whose value and onChange both use the same `moderationReason` state. Every row therefore displays the same text, and each row's action submits that shared reason.
- **Impact:** A reason entered while reviewing one report/comment/post can be applied accidentally to a different moderation item. This weakens the accuracy and traceability of moderation decisions.
- **Recommendation:** Store reasons by moderation object ID, or use a single active decision dialog bound to the selected item. Clear the draft when switching items and add a test proving reasons do not leak across rows.
- **Status:** Open; report-only.

**FE-STATE-006 — Medium — engagement panels can render stale data after their endpoint changes**

- **File:** `EngagementPanels.tsx`.
- **Evidence:** `EngagementStudentPanel` and `EngagementTeacherPanel` rebuild their loaders when `endpoint` changes, and `EngagementLeadershipPanel` reloads when tenant ID changes. These loaders unconditionally write data/error/disabled/loading state after awaiting the request. They do not use a request ID, AbortController or effect-scoped active guard. `EngagementFeatureSwitch` has the same issue when its tenant/institution endpoint changes.
- **Impact:** A slow response for a previous student, teacher, tenant or institution can overwrite the newer panel state or clear its loading indicator.
- **Recommendation:** Use the same request-version approach already implemented in `RolePortalFeed.tsx`, or an AbortController, for every endpoint-dependent engagement loader.
- **Status:** Open; report-only.

**FE-UX-002 — Low — setup-guide dismissal is shared across all tenants and institutions in the browser**

- **File:** `SetupGuideCard.tsx`.
- **Evidence:** The completion dismissal uses the single global localStorage key `edu360.setupGuide.dismissed`, with no tenant, institution or user identifier.
- **Impact:** Dismissing the completed setup message for one institution hides it for other institutions or tenants opened in the same browser profile, even if those institutions have not acknowledged their own setup completion.
- **Recommendation:** Scope the dismissal key to the authenticated user and institution (or tenant where institution scope is not available). Keep the storage operation resilient to browser storage restrictions.
- **Status:** Open; report-only.

**FE-DATA-009 — Medium — role dashboard summary does not reload when the active institution changes**

- **File:** `RoleWorkspace.tsx`.
- **Evidence:** The summary-loading effect depends on role code, tenant ID and refresh version. The component also reads `activeInstitutionId` from the tenant-permissions state, but that value is not included in the effect dependencies. The summary request is therefore not triggered solely by a change to the active institution context.
- **Impact:** An institution-scoped admin/principal can continue seeing the previous institution's summary metrics after switching active institution, until another refresh trigger occurs. The dashboard uses the returned `summary.institutionId` for scoped links, so stale summary context can also leave links pointed at the previous institution.
- **Recommendation:** Include the active institution/scope identity in the request key and effect dependencies. Ensure the server's active scope is refreshed before requesting metrics, and ignore stale responses when the scope changes.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The community page has explicit consent declarations, first-name-only student tag candidates, guardian consent checks for tags, file scan status handling, event audience selection, waitlist feedback, moderation reason capture and hidden-comment retention. Frontend code does not prove the backend enforces guardian linkage, consent state, audience membership, file scanning, event capacity or moderation permissions.
- Gallery previews use object URLs and revoke them on effect cleanup. The direct attachment-download helper revokes the object URL immediately after triggering the anchor click; validate browser download behaviour and delay cleanup if needed.
- A partial gallery tag failure can leave some student tags already recorded and others missing. The current UI describes a partial outcome but does not expose which tag succeeded. Add per-tag status or a retry queue in addition to the duplicate-create fix.
- Community's main `load` uses a Promise.all for core reads and then a second Promise.all for moderation data. A single failure in either group can make the whole load show an error even if other independent sections returned successfully. Consider panel-specific error states if partial availability is expected.
- Community tests cover consent-aware student tags, read-only role behaviour, guardian consent withdrawal, event gallery tags, comment reporting, event deep links, school/college wording, pending virus scan handling and the child-photo declaration. They do not cover audience-change request counts, institution-switch races, moderation reason isolation or partial gallery tag retries.
- `RolePortalFeed.tsx` already uses a request-version ref to prevent a slow previous child's feed from overwriting the current child's data. Its tests explicitly cover that race and role-specific 404/403 handling.
- `EngagementPanels.tsx` does not yet use the same request-version protection. Its tests cover loading, empty, success, denied, retry, feature-off, goal saving and aggregate leadership privacy, but not endpoint/tenant switching or out-of-order responses.
- `RoleWorkspace.tsx` does use an active flag for the summary fetch and a request-context guard for individual metric retries. However, active institution ID is absent from the summary effect dependency list; see FE-DATA-009.
- `SetupGuideCard.tsx` labels setup steps differently for schools and colleges, keeps the next step visible and makes the rest expandable. The tests cover progress, navigation, dismissal and terminology, but do not cover two institutions sharing the same browser storage.
- `AdminOverview.tsx` loads upcoming calendar events and notices independently and guards updates after unmount/scope change. Its date cutoff uses a UTC ISO date string; validate the intended institution-local date boundary for users in non-UTC time zones.
- `DashboardPage.tsx` routes student, guardian, applicant, support-session and role-based users into separate workspaces. The student dashboard uses independent role portal feeds and hides fee links unless the corresponding permission is present. The guardian child switcher is delegated to its own component and needs its own audit.
- The dashboard role tests cover many role-specific cards, money permission hiding, independent metric retries, new-institution setup guidance, Principal/Management oversight, University Admin tenant totals and teacher feeds. They do not test active institution switching within the same mounted workspace.
- The setup guide uses one persistent browser key for dismissal. No test verifies multi-tenant isolation of that preference.

### Progress and verification

- [x] Nineteen Community/dashboard files fully fetched and inspected.
- [x] Seven new findings recorded: FE-PERF-005, FE-STATE-008, FE-DATA-008, FE-MOD-001, FE-STATE-006, FE-UX-002 and FE-DATA-009.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for audience-triggered reloads, institution-switch races, gallery tag retries, moderation reason isolation, engagement endpoint changes, setup dismissal scope and dashboard scope switching.
- [ ] Continue data-protection, document and finance workflows.

**Last file finished:** `app/src/features/dashboard/pages/DashboardPage.tsx`  
**Next file:** `app/src/features/dataprotection/TenantDataProtectionPage.css`  
**Unique inventory progress:** 317 / 746 files (42.49%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 91 — Tenant data-protection workflow review (DATA-PROTECTION-01)

### Files reviewed
Four files were fetched and inspected in full on `sprint-3-development`:

- `dataprotection/TenantDataProtectionPage.css`
- `dataprotection/TenantDataProtectionPage.test.tsx`
- `dataprotection/TenantDataProtectionPage.tsx`
- `dataprotection/tenantDataProtectionService.ts`

### New finding

**FE-STATE-009 — Medium — tenant export/deletion history can be overwritten by a stale response after tenant context changes**

- **File:** `TenantDataProtectionPage.tsx`.
- **Evidence:** `refresh` fetches export and deletion history for the current `tenantId`, then unconditionally writes both results into component state. The effect reruns when the tenant ID changes, but the previous request is not cancelled and has no active-request guard or request identity. The error path also leaves previously loaded export/deletion arrays intact.
- **Impact:** If tenant context changes while the previous request is pending, the older response can replace the new tenant's history. If the new refresh fails, the previous tenant's history can remain visible alongside an error message. This is a cross-tenant presentation risk; server-side isolation was not tested.
- **Recommendation:** Guard refresh responses with an effect-scoped active flag or request ID keyed by tenant ID. Clear tenant-scoped histories immediately when tenant ID changes and avoid rendering history unless it matches the current tenant. Keep backend tenant authorization authoritative.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- Export and deletion histories are loaded in parallel, which avoids unnecessary serial latency. The page uses separate submitting and downloading states and disables a second deletion request while an open request exists.
- The UI clearly states that export requires DPO review and deletion requires Product Owner confirmation, export completion, retention and DPO approval. The page does not itself perform immediate deletion.
- The page checks export expiry on the client before showing Download ZIP. The backend must independently enforce READY state, tenant ownership, expiry and one-time/authorized download rules.
- Download handling revokes the ZIP object URL immediately after clicking the anchor. Validate this in supported browsers and delay cleanup if required.
- The deletion confirmation uses `window.confirm`. Consider a design-system confirmation dialog for consistent accessibility, focus handling and application styling.
- The test suite covers role-based action visibility, tenant-scoped history calls, export submission and refresh, duplicate open-deletion prevention, and hiding expired downloads. It does not cover tenant-switch races, refresh failure retaining old history, download expiry crossing while the page remains open, or server-side retention/deletion workflow integrity.
- The service uses tenant path encoding and separate export/deletion endpoints. API source alone does not prove backend tenant isolation, immutable audit history, DPO separation of duties, export completeness, retention-period enforcement or irreversible purge controls.

### Progress and verification

- [x] Four tenant data-protection files fully fetched and inspected.
- [x] One new finding recorded: FE-STATE-009.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add a regression test for a tenant switch while history requests are pending and for failed refresh clearing stale history.
- [ ] Continue document and finance workflows.

**Last file finished:** `app/src/features/dataprotection/tenantDataProtectionService.ts`  
**Next file:** `app/src/features/documents/api/documentsApi.ts`  
**Unique inventory progress:** 321 / 746 files (43.03%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 92 — Certificates and identity cards review (DOCS-01)

### Files reviewed
Six files were fetched and inspected in full on `sprint-3-development`:

- `documents/api/documentsApi.ts`
- `documents/components/PrintableCertificate.tsx`
- `documents/components/PrintableIdCard.tsx`
- `documents/pages/CertificateRequestPage.tsx`
- `documents/pages/IdCardManagementPage.tsx`
- `documents/pages/PublicCertificateVerificationPage.tsx`

### New findings

**FE-API-001 — Low — public certificate verification code is interpolated into a URL without path encoding**

- **File:** `documentsApi.ts`.
- **Evidence:** `verifyIdCard` correctly applies `encodeURIComponent(token)` when building the public ID-card verification path, but `verifyCertificate` interpolates `code` directly into the URL path.
- **Impact:** A verification code containing reserved URL characters such as `/`, `?` or `#` can alter the request path or query instead of being treated as one opaque code. The UI accepts free-form input.
- **Recommendation:** Apply `encodeURIComponent(code)` consistently, matching `verifyIdCard`, and add tests for reserved characters and malformed input.
- **Status:** Open; report-only.

**FE-ERROR-006 — Medium — certificate issuance can succeed while the UI reports that issuance failed if printing fails**

- **File:** `CertificateRequestPage.tsx`.
- **Evidence:** `prepare` first calls `documentsApi.prepareCertificate`, which issues/prepares the certificate and returns an issuance ID. It then calls `documentsApi.printCertificate` inside the same `try`. If the print HTML request fails after the prepare endpoint succeeds, the shared catch displays “The certificate was not issued.”
- **Impact:** The user may believe no certificate exists and retry the preparation action, potentially attempting a duplicate issuance. The error message conflates issuance outcome with printable-view retrieval.
- **Recommendation:** Handle the prepare mutation and print-view fetch as separate steps. Once the issuance succeeds, preserve its certificate number and verification code and show a distinct “issued, but preview unavailable” message with a print retry that does not call prepare again.
- **Status:** Open; report-only.

**FE-STATE-010 — Medium — certificate and ID-card records can be repopulated by requests from a previously selected institution**

- **Files:** `CertificateRequestPage.tsx`, `IdCardManagementPage.tsx`.
- **Evidence:** Both pages clear institution-scoped state when `institutionId` changes. Their loaders then fetch templates/requests/issuances or templates/cards/replacements and unconditionally apply results after the requests complete. Neither loader has an active-request guard or request identity. The ID-card batch-audience lookup effect also writes its result without checking whether the institution/scope selection still matches.
- **Impact:** If a user switches institutions while an earlier load is pending, the earlier response can repopulate the new institution's screen with records, templates or academic scope choices from the previous institution.
- **Recommendation:** Use request IDs or AbortController for all institution- and scope-dependent loads. Clear dependent selections and lists on scope change and apply results only when the response's institution/scope key matches the current selection.
- **Status:** Open; report-only.

**FE-STATE-011 — Medium — public verification can display a result for an earlier code after the user enters a new code**

- **File:** `PublicCertificateVerificationPage.tsx`.
- **Evidence:** The initial query-string code is verified in an effect with no active guard or request identity. The user can edit the input and start a second verification while that initial request remains pending. Both requests write to the same `result` and `error` state, with no check that the response matches the current input.
- **Impact:** A slower response for the original query-string code can overwrite the result for the newly entered code, so the displayed verification status may not correspond to the code currently in the input.
- **Recommendation:** Use a request version or AbortController keyed by the trimmed verification code. Clear the old result on input changes or display the code associated with each returned result.
- **Status:** Open; report-only.

**FE-UX-003 — Low — ID-card print preview can report a popup-blocked error even when the browser opens the preview**

- **File:** `IdCardManagementPage.tsx`.
- **Evidence:** `printPreview` calls `window.open(url, "_blank", "noopener,noreferrer")` and treats a falsy return value as proof that the browser blocked the popup. The `noopener` feature deliberately severs the opener relationship and can cause `window.open` to return `null` even when a new browsing context was opened.
- **Impact:** Users may see a misleading popup-blocked error after the print preview has actually opened.
- **Recommendation:** Do not use the return value as a reliable popup-block signal when `noopener` is requested. Use a pre-opened safe link with `rel="noopener noreferrer"`, or a print-preview route/window flow that can report its own load state.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The certificate template preview uses an iframe with `sandbox="allow-same-origin"` and does not grant script execution. The ID-card SVG preview uses an empty sandbox. Keep these restrictions; do not add `allow-scripts` or relax the sandbox without a separate security review.
- Certificate templates are user-editable HTML. Validate server-side sanitization, token replacement escaping and the generated print document's handling of untrusted student/institution fields. The frontend sandbox alone does not establish safe server-side rendering.
- The certificate request page has separate permissions for request, approve, prepare, template management, No-Dues override, revoke and department clearance. Frontend role gating does not prove the backend enforces separation of duties or rechecks clearance immediately before issuance.
- The No-Dues workflow is described as including fees, library, transport and applicable departmental equipment clearance. Backend integration tests must verify that missing/unavailable clearance fails closed and that an override is reasoned and audited.
- Year-end transfer and withdrawal actions use separate API paths from the shared certificate request workflow. Confirm their state transitions, issuance immutability and audit history in backend tests.
- The ID-card management page supports individual and batch issue, replacement requests, reasoned replacement decisions, revocation and PDF export. Backend tests must confirm active-card uniqueness, receipt validation, atomic batch behaviour, QR-token revocation and institution isolation.
- `PrintableCertificate.tsx` calls `print()` on a sandboxed iframe that does not include `allow-modals`. Validate whether printing is permitted in supported browsers; if it is blocked, provide a dedicated print route or carefully scoped sandbox capability.
- `downloadBlob` and print-preview object URL cleanup use delayed revocation for generated PDFs/SVGs, which is safer than immediate cleanup. Other download helpers in previously reviewed modules still need consistent browser verification.
- The public certificate verification page intentionally displays certificate type, student name, program, institution and issue date, and explicitly says it does not disclose the underlying request or student record. Confirm that this is the approved public metadata policy and that revoked/invalid codes do not disclose additional personal data.
- The public verification page test coverage was not present in the inspected inventory; no dedicated component test file was listed for this page. Add tests for valid, revoked, invalid, query-string and manual-code verification, plus out-of-order responses.

### Progress and verification

- [x] Six document files fully fetched and inspected.
- [x] Five new findings recorded: FE-API-001, FE-ERROR-006, FE-STATE-010, FE-STATE-011 and FE-UX-003.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for print-preview failure after issuance, institution-switch races, encoded verification codes and overlapping public verification requests.
- [ ] Continue the finance workflows.

**Last file finished:** `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx`  
**Next file:** `app/src/features/finance/__tests__/FeePaymentPortalPage.test.tsx`  
**Unique inventory progress:** 327 / 746 files (43.83%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 93 — Finance and payment workflows review (FINANCE-01)

### Files reviewed
Thirteen files were fetched and inspected in full on `sprint-3-development`:

- Tests: `finance/__tests__/FeePaymentPortalPage.test.tsx`, `FeeStructureManagementPage.test.tsx`, `PrintableFeeReceipt.test.tsx`, `RazorpayCheckoutModal.test.tsx`, `StudentFeeInvoicesPage.test.tsx`, `finance/components/FeeHandoverPanel.test.tsx`.
- Components: `FeeHandoverPanel.tsx`, `PrintableFeeReceipt.tsx`, `RazorpayCheckoutModal.tsx`, `StaffInvoiceList.tsx`.
- Pages: `FeePaymentPortalPage.tsx`, `FeeStructureManagementPage.tsx`, `StudentFeeInvoicesPage.tsx`.

### New findings

**FE-STATE-012 — Medium — invoice requests can display the previous student's invoices after the selected account changes**

- **Files:** `FeePaymentPortalPage.tsx`, `StudentFeeInvoicesPage.tsx`.
- **Evidence:** Both pages clear the visible invoice array when the account selection changes, but their in-flight invoice GET requests are not cancelled or associated with the account ID that initiated them. When the response resolves, it unconditionally updates the invoice state. The payment portal's `loadInvoices` callback and the own-invoice form handler can therefore apply a previous account's response after the user has selected a different account.
- **Impact:** The screen can show invoices for a previously selected student under the newly selected student field. In the payment portal this can also affect which invoice IDs are offered for checkout. Backend account ownership must still reject cross-account requests, but the frontend must not display mismatched financial records.
- **Recommendation:** Use an AbortController or request identity keyed by tenant and fee-account ID. Clear invoices immediately on account change and only apply results whose key still matches the selected account.
- **Status:** Open; report-only.

**FE-DATA-013 — Medium — a previous receipt remains visible when a different receipt lookup fails**

- **File:** `FeePaymentPortalPage.tsx`.
- **Evidence:** `loadReceipt` does not clear the existing `receipt` before requesting the new payment reference. On failure, it sets an error but does not clear the previous receipt. Editing the payment reference also leaves the previously loaded receipt rendered.
- **Impact:** A user can enter a new payment reference, receive an error for that reference and still see the previous receipt. They may mistake the old receipt for the result of the latest lookup.
- **Recommendation:** Clear the displayed receipt as soon as the reference changes or a new lookup begins. Track the payment ID associated with each returned receipt and render it only while it matches the current reference. Add a receipt-specific loading state.
- **Status:** Open; report-only.

**FE-STATE-013 — Medium — fee structure setup and structure lists can be overwritten by a previous institution's response**

- **File:** `FeeStructureManagementPage.tsx`.
- **Evidence:** `changeInstitution` clears current setup and structures, then concurrently calls `loadOptions(id)` and `loadStructures(id)`. Those helpers write their responses directly into shared state and have no request identity or cancellation. If the user switches institutions quickly, a slower response for the earlier institution can overwrite the setup options and fee structures for the currently selected institution.
- **Impact:** Fee policies, academic groups and fee structures from one institution can be presented under another institution's selected scope. This can lead to an invalid draft or misdirected follow-up action; server authorization was not tested.
- **Recommendation:** Key setup and structure state by institution ID and apply responses only if the request key matches the current selection. Abort prior loads when changing institution and clear dependent draft selections.
- **Status:** Open; report-only.

**FE-STATE-014 — Medium — staff invoice search can show results from an earlier institution or search term**

- **File:** `StaffInvoiceList.tsx`.
- **Evidence:** The `load` callback fetches invoices using institution ID and search term, but it unconditionally writes returned rows. The effect starts a new request whenever institution or term changes, without aborting or ignoring earlier requests.
- **Impact:** A slower response for an earlier search or institution can overwrite the latest ledger result. This can show a previous institution's student invoices under the current scope.
- **Recommendation:** Use a request ID keyed by tenant, institution and normalized search term. Clear or mark old rows as stale while a new scope loads; only the latest request should set rows, errors and loading state.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The payment portal uses a stable request key for retrying the same checkout intent and sends selected installment IDs with the fee-account ID. The UI explicitly states that provider callbacks are not payment proof and that the signed server notification is authoritative. Preserve this distinction.
- `RazorpayCheckoutModal.tsx` loads the provider script asynchronously and uses a ref to prevent opening a second checkout. If a script element already exists but is still loading, a second modal does not subscribe to its load event; it can show “provider is still loading” until the user retries. Consider a shared script-loader promise.
- The payment portal and receipt tests cover unpaid-only selection, retrying checkout with the same idempotency key, and receipt display without exposing the internal payment ID. They do not cover account-switch request races, receipt-reference mismatch, Stripe redirect return validation, webhook reconciliation or duplicate webhook handling.
- The fee structure page validates fee-head totals, installment totals, policy ranges, program/year/semester scope and second-approver readiness. The form performs explicit validation in `createStructure` even though its submit button can remain enabled for incomplete rows; consider disabling submission until every fee line and installment row is valid to improve feedback.
- `FeeStructureManagementPage.tsx` uses one general `loading` state for initial setup, institution switching and report loading. Concurrent refreshes across tabs can produce inaccurate loading feedback. Consider separate loading states for setup, structure list and reports.
- The fee structure tests cover school/college naming, installment totals, second approver readiness, negative amounts, standard policy creation, policy range validation and reports tab visibility. They do not cover institution-switch races, simultaneous assignment actions, report date boundaries, duplicate assignment attempts or server-side fee calculation integrity.
- `assignAll` reports the server-returned enrollment and invoice counts and explicitly says repeated assignment creates no duplicates. Only backend idempotency and transaction tests can prove that guarantee.
- `FeeHandoverPanel.tsx` presents role handover and reasoned owner step-in as separate actions. The frontend does not prove that the backend enforces step-in expiry, owner override rules, audit persistence or that handed-over roles cannot act without the required state.
- `StaffInvoiceList.tsx` automatically loads the current institution ledger and allows staff to search by student name or ID. Its 500-row limit is disclosed. Validate server-side pagination/search completeness and ensure the permission gate remains server-enforced.
- `StudentFeeInvoicesPage.tsx` switches between staff ledger and own-account views based on `LEDGER_VIEW`. The own-account page uses an in-flight ref to prevent duplicate submit requests; it still needs request-scope protection for account changes.
- `PrintableFeeReceipt.tsx` displays the server-issued receipt label, student/institution, paid date, payment method, allocated installments and total. It deliberately hides the internal payment ID. Its test checks that display and print action; backend reconciliation and receipt immutability remain outside this source review.
- CSV export in `FeeStructureManagementPage.tsx` immediately revokes its object URL after clicking the anchor. Validate browser download behaviour and delay cleanup if required.
- The staff ledger is a sensitive financial view. Confirm backend permission checks and institution RLS on every list/search endpoint; hiding the component based on `LEDGER_VIEW` is not a security boundary.

### Progress and verification

- [x] Thirteen finance files fully fetched and inspected.
- [x] Four new findings recorded: FE-STATE-012, FE-DATA-013, FE-STATE-013 and FE-STATE-014.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for invoice account switches, receipt reference changes, fee-structure institution switches and ledger search races.
- [ ] Continue governance and approvals workflows.

**Last file finished:** `app/src/features/finance/pages/StudentFeeInvoicesPage.tsx`  
**Next file:** `app/src/features/governance/__tests__/GrievanceCaseManagementPage.test.tsx`  
**Unique inventory progress:** 340 / 746 files (45.58%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 94 — Governance and confidential case workflows review (GOV-01)

### Files reviewed
Five files were fetched and inspected in full on `sprint-3-development`:

- `governance/__tests__/GrievanceCaseManagementPage.test.tsx`
- `governance/api/governanceApi.ts`
- `governance/components/HearingMinutesModal.tsx`
- `governance/pages/DisciplinaryIncidentManagementPage.tsx`
- `governance/pages/GrievanceCaseManagementPage.tsx`

### New findings

**FE-GOV-001 — Medium — the same notes state is reused for different governance actions**

- **Files:** `GrievanceCaseManagementPage.tsx`, `DisciplinaryIncidentManagementPage.tsx`.
- **Evidence:** The grievance page uses one `notes` state value for both investigator-assignment notes and hearing-notice notes. The disciplinary page reuses its `notes` state for incident status updates and for the separate append-only action ledger.
- **Impact:** Notes typed for one action can remain in the other action's field and be submitted in the wrong context. This can put misleading or unrelated text into a confidential governance record.
- **Recommendation:** Use separate state variables for assignment notes, hearing notes, incident update notes and action-ledger notes. Clear the relevant draft when the selected case or action type changes. Add tests that switch between action forms and confirm values do not leak.
- **Status:** Open; report-only.

**FE-GOV-002 — Medium — grievance and disciplinary details can be overwritten by slower responses for a previously selected case**

- **Files:** `GrievanceCaseManagementPage.tsx`, `DisciplinaryIncidentManagementPage.tsx`.
- **Evidence:** Both pages load list data for the selected institution and load details/history/evidence after a case row is clicked. The list and detail handlers apply responses without an active request guard or request identity. In the grievance page, `openCase` runs detail, action, hearing and evidence requests concurrently and writes all results when they finish. In the disciplinary page, `open` similarly writes the incident and related history/evidence after awaiting requests.
- **Impact:** When a user changes institution or selects another case while a request is pending, an earlier response can overwrite the currently selected case or institution data. For confidential grievance and disciplinary evidence, this creates a cross-case presentation risk.
- **Recommendation:** Use request IDs keyed by tenant, institution and selected case/incident. Clear selected details immediately on selection changes and ignore any response that does not match the latest key. Cancel prior requests where supported.
- **Status:** Open; report-only.

**FE-GOV-003 — Low — successfully saved hearing minutes remain in the modal when it is reopened**

- **File:** `HearingMinutesModal.tsx`.
- **Evidence:** The modal clears its `notes` state in the `close()` handler. The Save button calls `onSave(notes.trim())` but does not clear the notes. In the grievance page, a successful save closes the modal by setting the parent's `minutesOpen=false`; it does not call the modal's `close()` handler.
- **Impact:** Reopening the modal can show the previous hearing's minutes in the text area. A user may accidentally submit the same minutes again for the current hearing.
- **Recommendation:** Clear the local notes after a confirmed successful save, or have the modal own an async save contract and close/reset only after success. Keep the text on failure so the user can retry.
- **Status:** Open; report-only.

**FE-PERF-006 — Low — grievance review mode fetches the institution user directory even though it is only used by submission mode**

- **File:** `GrievanceCaseManagementPage.tsx`.
- **Evidence:** The institution-user lookup effect calls `userManagementService.listUsers` whenever tenant and institution IDs are available. It does not check `mode`, while the loaded directory is only used by the “Accused person” dropdown rendered in `mode="submit"`.
- **Impact:** Review mode makes an unnecessary user-directory request for every selected institution, adding network work and retrieving data that the review UI does not use.
- **Recommendation:** Add `mode === "submit"` to the effect guard/dependencies, or move the directory lookup into a submit-only component.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- Grievance submission distinguishes a receipt from permission to access case details, and the UI supports named or anonymous submissions. Verify that the backend does not expose the identity of anonymous complainants to unauthorised roles and that audit access is appropriately restricted.
- The grievance review page gates case detail, evidence, assignment, hearing, resolution and penalty controls by separate permissions. The frontend does not prove backend enforcement, independent approver rules, committee membership checks, case confidentiality or append-only audit persistence.
- The page allows evidence uploads and says files are subject to clean scanning and confidentiality controls. Validate file-size/type enforcement, malware scan status, download authorization and audit events at the API layer.
- The disciplinary page allows guardians to see only incidents linked to their own child through an active verified guardian link, while staff actions and evidence remain restricted. This is a critical backend relationship/authorization requirement and cannot be confirmed from UI role checks alone.
- Both governance pages revoke downloaded evidence object URLs immediately after clicking the anchor. Validate browser behaviour and use delayed cleanup if required.
- `HearingMinutesModal.tsx` limits minutes to 5,000 characters and advises users to avoid unnecessary personal details. The frontend cannot enforce immutable storage; verify that the server prevents editing/deletion and preserves author/time audit metadata.
- The grievance test covers named/anonymous submission, receipt-only response and loading only cases returned by the protected API. It does not cover institution-switch races, cross-case detail races, role matrices for every action, evidence scan/download or minutes reset.
- `DisciplinaryIncidentManagementPage.tsx` shares a single busy state across list loads, detail loads, mutations and evidence downloads. Concurrent operations can overwrite the busy indicator; consider action-specific busy state.
- After a disciplinary incident status update, the page calls `load()`, which resets the selected detail panel. Confirm that returning to the list is the intended post-save workflow; otherwise preserve the selected incident and refresh its details.
- The disciplinary incident action form allows the action type to be changed while notes, penalty and file IDs remain in component state. Clear irrelevant fields when action type changes or ensure only the active action's fields are submitted. The payload currently sends penalty/file IDs conditionally, but retained values can still confuse users.
- Governance API helpers consistently centralize tenant-scoped endpoints and use FormData for evidence upload. The client contracts do not prove tenant isolation, evidence retention, case lifecycle transitions, hearing scheduling constraints or no-self-approval controls.

### Progress and verification

- [x] Five governance files fully fetched and inspected.
- [x] Four new findings recorded: FE-GOV-001, FE-GOV-002, FE-GOV-003 and FE-PERF-006.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add tests for notes isolation, cross-case request races and hearing-minutes reset after successful save.
- [ ] Continue institution administration services and workflows.

**Last file finished:** `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx`  
**Next file:** `app/src/features/institution-admin/api/academicHierarchyApi.ts`  
**Unique inventory progress:** 345 / 746 files (46.25%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 95 — Institution administration API/service review (INST-API-01)

### Files reviewed
Fourteen service modules were fetched and inspected in full on `sprint-3-development`:

- `institution-admin/api/academicHierarchyApi.ts`
- `institution-admin/api/academicService.ts`
- `institution-admin/api/academicYearRolloverService.ts`
- `institution-admin/api/approvalDelegationService.ts`
- `institution-admin/api/institutionService.ts` (605 lines, inspected in four ranges)
- `institution-admin/api/leaveApproverService.ts`
- `institution-admin/api/roleAssignmentService.ts`
- `institution-admin/api/rolldownService.ts`
- `institution-admin/api/staffImportService.ts`
- `institution-admin/api/staffLeaveCalendarService.ts`
- `institution-admin/api/staffLeavePolicyService.ts`
- `institution-admin/api/staffReadinessService.ts`
- `institution-admin/api/staffService.ts`
- `institution-admin/api/termLockService.ts`

### Review outcome

No new confirmed defect was assigned in this service-only batch.

- Academic hierarchy helpers validate non-empty tenant/institution context and URL-encode identifiers. Detail reads return response data and the current-session setter is an explicit POST action.
- Academic services define typed contracts for grading schemes, subject allocation, promotion previews/decisions/execution/undo and student status changes. The service exposes separate preview, submit, decide, execute and undo operations.
- Academic-year rollover separates preview from opening the next year, with the response carrying copied/skipped counts and the operation message.
- Approval delegation services expose eligible delegate lookup, delegation lifecycle, approval inbox/detail/decision and bulk decisions with a structured partial-success response.
- Institution services cover institution lifecycle, departments, programs, classes, sections, subjects, course offerings, academic sessions, calendar events, curriculum versions, period structures, rooms and row-version concurrency headers on supported updates/deletes.
- Leave approver services separate institution Principal and tenant Vice-Chancellor approver configuration, candidate lookup and go-live blocker checks.
- Role assignment services expose standard/custom role definitions, scoped user assignments, role action sets and retirement. Rolldown services use URLSearchParams for optional filters and send the active role explicitly when creating an override.
- Staff import, readiness, leave calendar/policy, staff profile, assignments, documents, service records and onboarding checklist operations have distinct service methods and response types.
- Term locking and temporary unlock are separate service operations with reason/duration request types.

### Additional validation candidates

- Several services interpolate IDs directly into path segments while `academicHierarchyApi.ts` URL-encodes them. Most current IDs are UUID-like, but use a consistent path-segment encoder for all caller-supplied identifiers to avoid malformed paths if identifier formats change.
- Some API helpers use `/api/tenants`, others use `/v1/tenants`, and others omit the `/api` prefix. Confirm this is intentional under the Axios base URL/proxy contract and maintain a documented convention so future endpoints are not routed inconsistently.
- `academicService.listGradingSchemes` and `listSubjectAllocations` construct query strings manually. Prefer Axios `params` for consistent escaping and future filter expansion.
- `StaffListResponse` includes cursor pagination metadata, while `staffService.list` currently requests a fixed limit of 100 and does not expose a cursor argument. Confirm callers intentionally need only the first 100 records; otherwise provide a pagination-aware service method.
- `StaffOnboardingResponse` includes a temporary password. Confirm the onboarding UI reveals it only once, avoids browser persistence/logging and provides a secure handoff or reset path. The service type alone cannot establish how the credential is handled.
- `staffService` includes personal email/mobile and last four national-ID digits in the staff profile type. Ensure endpoints and screens return/render these fields only for roles with the corresponding HR/personnel permissions.
- Leave policy and carry-forward services expose both preview and apply operations. Validate that apply always requires a fresh server-side preview or equivalent transaction checks, and that duplicate carry-forward execution is idempotent.
- Term lock and unlock APIs expose rowVersion on returned items, but the service methods do not send If-Match. Confirm that the backend uses a separate lock-state transition rule or add optimistic concurrency if concurrent term administrators are possible.
- The service modules do not include dedicated unit tests in the inventoried files. Contract verification should be covered by page/component tests and backend API integration tests, especially for role scope, institution isolation, row-version conflicts, import atomicity, leave balance integrity and academic-year rollover idempotency.

### Progress and verification

- [x] Fourteen institution-admin service modules fully fetched and inspected.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [x] No new finding ID assigned; validation candidates retained for related UI/integration review.
- [ ] Continue institution-admin components and academic workflow modals.

**Last file finished:** `app/src/features/institution-admin/api/termLockService.ts`  
**Next file:** `app/src/features/institution-admin/components/IdFormatField.test.tsx`  
**Unique inventory progress:** 359 / 746 files (48.12%).  
**Tests:** Service files inspected; no tests executed in this batch.  
**Application code changes:** None.



## Section 96 — Institution administration components and academic workflows (INST-COMP-01)

### Files reviewed
Twenty-one files were fetched and inspected in full on `sprint-3-development`:

- ID format: `IdFormatField.test.tsx`, `IdFormatField.tsx`.
- Institution selection: `InstitutionPicker.test.tsx`, `InstitutionPicker.tsx`.
- Role/staff selection: `RoleChecklist.tsx`, `RoleSelect.test.tsx`, `RoleSelect.tsx`, `StaffPicker.tsx`.
- Academic schedule: `AcademicSchedulePanel.tsx`, `AcademicYearRolloverWizard.tsx`.
- Setup modals: `AddAcademicSessionModal.tsx`, `AddDepartmentModal.tsx`, `AddMasterEventModal.tsx`, `AddProgramModal.tsx`, `AllocateSubjectModal.tsx`.
- Promotion: `PromotionRunModal.tsx`, `PromotionWorkflowPanel.tsx`.
- Governance controls: `SetGradingSchemeModal.tsx`, `SetProgramRulesModal.tsx`, `TermLockModal.test.tsx`, `UnlockTermModal.tsx`.

### New findings

**FE-ROLE-001 — Medium — RoleChecklist failure message does not match the role codes actually submitted**

- **File:** `RoleChecklist.tsx`.
- **Evidence:** If role lookup fails, the component displays “Roles could not be loaded, so this notice will go to everyone.” The failure handler clears the displayed role options but does not call `onChange([])` or otherwise clear the existing `value` prop.
- **Impact:** When editing an existing notice with a non-empty role selection, the UI can say the notice will go to everyone while the parent still holds the previous restricted role codes. The submitted audience may therefore differ from the message shown to the user.
- **Recommendation:** On lookup failure, do not claim “everyone” unless the payload is actually reset to an empty role list. Prefer disabling save until roles load successfully, or explicitly clear the role selection with a clear warning and require confirmation.
- **Status:** Open; report-only.

**FE-STAFF-001 — Low — StaffPicker keeps previous search results selectable while a new query is pending**

- **File:** `StaffPicker.tsx`.
- **Evidence:** When `query` changes, the effect waits 300 ms before setting `loading=true` and starting the request. It does not clear the old `rows` immediately. While the new query is debouncing or loading, the select continues rendering choices from the previous query.
- **Impact:** A user can select a staff member who does not match the text currently entered, especially during the debounce/network window.
- **Recommendation:** Clear or disable the previous choices immediately when the query changes. Keep the selected value visible separately if needed, and only enable selection from results whose query key matches the current input.
- **Status:** Open; report-only.

**FE-STATE-015 — Medium — AcademicSchedulePanel can apply a previous institution's schedule response after a scope switch**

- **File:** `AcademicSchedulePanel.tsx`.
- **Evidence:** The `load` callback fetches sessions, period structures and rooms for the current institution, then unconditionally writes all three arrays and the selected session. The effect reruns when institution ID changes, but the loader has no cancellation or request identity.
- **Impact:** A slower request for the previous institution can overwrite the new institution's academic sessions, period structures and rooms. The panel may then display or edit data from the wrong institution scope.
- **Recommendation:** Use an AbortController or request ID keyed by tenant/institution. Apply the three result arrays and selected session only if the request still matches the current scope.
- **Status:** Open; report-only.

**FE-ROLLOVER-001 — High — academic-year rollover can be opened using values that were changed after the preview**

- **File:** `AcademicYearRolloverWizard.tsx`.
- **Evidence:** `runPreview` stores a preview, but changing the session label, academic year, start date or end date does not clear that preview. The Open button remains enabled whenever `preview` exists, and `open()` submits the current form values without verifying that they match the values used for the preview.
- **Impact:** The user can review a preview for one set of year dates/label and then open a different academic year without seeing a matching preview. The preview is the user's confirmation checkpoint for a bulk copy operation, so this breaks the UI's stated review-before-open flow.
- **Recommendation:** Store the exact preview request payload alongside the preview. Invalidate the preview whenever any source/target field changes, and require a fresh preview whose payload exactly matches the submission before enabling Open.
- **Status:** Open; high-priority data-integrity remediation. Report-only.

**FE-UX-004 — Low — cancelling AddDepartmentModal leaves the auto-code generator disabled**

- **File:** `AddDepartmentModal.tsx`.
- **Evidence:** Typing a short code sets `codeEdited=true`. The Cancel button and modal close handler clear `deptCode` and `deptName`, but neither resets `codeEdited`. Only the successful submit path resets it.
- **Impact:** After a user manually edits the code, cancels, and reopens the modal, typing a new department name no longer generates the suggested short code.
- **Recommendation:** Reset `codeEdited` whenever the modal is cancelled or closed, along with the field values. Add a cancel/reopen regression test.
- **Status:** Open; report-only.

**FE-DATA-014 — Medium — AddMasterEventModal can retain an academic-session ID from a previous institution/session list**

- **File:** `AddMasterEventModal.tsx`.
- **Evidence:** `targetSessionId` is initialized from `sessions[0]` only once. If the parent replaces the `sessions` prop after institution/session context changes, the component does not reconcile the stored ID. The form continues using the non-empty old ID instead of falling back to the first session.
- **Impact:** A calendar event can be submitted with a session ID that is no longer in the current institution's session options. The server should reject the mismatch, but the UI can present an invalid or blank selection and submit stale context.
- **Recommendation:** Synchronize the selected session when the sessions collection changes, preserving the current value only if it still exists. Otherwise select the first available session or clear the value.
- **Status:** Open; report-only.

**FE-DATA-015 — Medium — AddProgramModal can retain a department ID after the available department list changes**

- **File:** `AddProgramModal.tsx`.
- **Evidence:** `deptId` is initialized from the first department only on mount. If the modal remains mounted and the parent changes `departments` (for example after switching institutions), the stored ID is not reconciled. The form uses the stale non-empty ID rather than the new first department.
- **Impact:** A program can be submitted with a department that is not in the current institution's department list, resulting in a failed request or misleading scope.
- **Recommendation:** When the department options change, preserve the current ID only if it still exists; otherwise reset to the first available department or empty. Add a test for institution/department list changes while the modal remains mounted.
- **Status:** Open; report-only.

**FE-STATE-016 — Medium — PromotionWorkflowPanel can display a preview from a previously selected promotion run**

- **File:** `PromotionWorkflowPanel.tsx`.
- **Evidence:** The `load` callback fetches the preview for `runId` and writes it unconditionally. The effect reruns when `runId` changes, but an earlier request is not cancelled or guarded by a request identity.
- **Impact:** If the user changes the selected promotion run while a preview is loading, the older response can arrive last and replace the preview for the currently selected run. Individual student decisions could then be reviewed against the wrong run context.
- **Recommendation:** Key preview state by run ID and ignore responses that do not match the latest run. Clear the previous preview immediately when `runId` changes and disable override/apply/undo actions until the matching preview loads.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `AcademicSchedulePanel.tsx` validates required session/name/scope/working days and prevents empty structures, but does not validate slot time ordering, end-after-start, overlap, duplicate period numbers or slot chronology before sending the structure. Backend validation remains essential; add client-side validation to provide actionable feedback before saving.
- `AcademicSchedulePanel.tsx` has separate effects for program years and semesters with active guards. The primary sessions/structures/rooms loader does not have the same protection; align the patterns.
- `AcademicYearRolloverWizard.tsx` correctly separates preview and open endpoints, requires a valid year/date range before preview and describes draft-only fee structure copying. The preview-payload mismatch is the principal issue; server-side preview binding must also be enforced.
- `PromotionWorkflowPanel.tsx` requires a reason for individual overrides and only exposes apply for APPROVED runs and undo for executed runs. Applying or undoing a bulk promotion run is a high-impact action; consider an explicit confirmation step that repeats the run ID and expected scope before the mutation.
- `StaffPicker.tsx` debounces lookup by 300 ms and uses an active flag to ignore responses after cleanup. The old-results issue is independent of stale network completion; the options should be tied to the current query.
- `RoleChecklist.tsx` and `RoleSelect.tsx` fetch tenant roles and tenant type concurrently and use active flags. The failure fallback should remain fail-safe and accurately describe the payload that will be submitted.
- `IdFormatField.tsx` keeps a local `customChosen` flag. If its parent replaces a custom value with a preset while the component remains mounted, the flag can keep the custom input visible. Validate parent-driven value changes and reset local mode when the value matches a preset.
- `AddMasterEventModal.tsx` does not validate that end date is on/after start date, and `AddAcademicSessionModal.tsx` has the same missing client-side date-order constraint. Validate these ranges in the form as well as on the server.
- `AddProgramModal.tsx` accepts duration years and semesters per year as numeric state without explicit integer/range validation. Add positive integer constraints consistent with supported programme rules.
- `UnlockTermModal.tsx` fixes the temporary unlock at 72 hours and requires a trimmed 20-character rationale. The current test covers this rule. The parent/server must still enforce the maximum duration and automatically re-lock the term at expiry.
- `PromotionRunModal.tsx` uses active guards for institution and academic-session lookups, and prevents selecting the same source and target session. It does not check chronological ordering of source/target sessions; confirm this is a backend invariant or add a date-based guard.
- `AllocateSubjectModal.tsx` uses cancellation flags for institution and institution-dependent lookups, filters active sections and computes eligible sections from the selected course offering. Its lookup uses Promise.all, so one failed lookup makes all required choices unavailable; consider partial error reporting if the lookup contracts can fail independently.
- `AddDepartmentModal.tsx`, `AddProgramModal.tsx` and `AddMasterEventModal.tsx` have differing close/reset behaviour. Standardize form lifecycle so reopening a modal starts from a deliberate clean state or explicitly restores a draft.
- `InstitutionPicker` intentionally hides the selector when exactly one institution is available and exposes the institution name to screen readers. Tests cover single/multiple institution and kind-filter behaviour.
- `IdFormatField` tests cover presets, examples, custom patterns, staff manual entry and locked formats. The component's local custom-mode state should be tested when the parent changes the value.
- The promotion/term-lock controls need backend integration verification for separation of duties, approval state, immutable execution history, seven-day undo conditions, lock expiry and statutory rationale audit.

### Progress and verification

- [x] Twenty-one institution-admin component/modal files fully fetched and inspected.
- [x] Eight new findings recorded: FE-ROLE-001, FE-STAFF-001, FE-STATE-015, FE-ROLLOVER-001, FE-UX-004, FE-DATA-014, FE-DATA-015 and FE-STATE-016.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for role fallback, staff search options, rollover preview invalidation, institution switching, department code reset and modal option reconciliation.
- [ ] Continue institution lifecycle and role management components.

**Last file finished:** `app/src/features/institution-admin/components/academic/UnlockTermModal.tsx`  
**Next file:** `app/src/features/institution-admin/components/index.ts`  
**Unique inventory progress:** 380 / 746 files (50.94%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 97 — Institution lifecycle, governance and role controls (INST-ROLE-01)

### Files reviewed
Fifteen files were fetched and inspected in full on `sprint-3-development`:

- Barrel export: `institution-admin/components/index.ts`.
- Institution lifecycle: `institutions/BlockRequestModal.tsx`, `CreateInstitutionModal.test.tsx`, `CreateInstitutionModal.tsx`, `GovernanceDecisionModal.tsx`, `InstitutionIdFormatsModal.tsx`.
- Leave approvers: `PrincipalLeaveApproverModal.tsx`, `ViceChancellorModal.tsx`.
- Role management: `roles/CreateCustomRoleModal.tsx`, `PermissionPicker.tsx`, `RetireCustomRoleModal.tsx`, `RolePermissionsModal.tsx`, `RolldownOverrideModal.tsx`.
- Step-in history: `StepInHistoryPanel.test.tsx`, `StepInHistoryPanel.tsx`.

### New findings

**FE-INST-001 — Medium — block request and decision notes can carry over when the selected institution changes**

- **Files:** `BlockRequestModal.tsx`, `GovernanceDecisionModal.tsx`.
- **Evidence:** Both modals receive the currently selected institution as a prop and keep the reason/decision notes in local state. The state is cleared on close/cancel or successful submit, but there is no effect that resets it when `institution.institutionId` changes while the modal remains mounted.
- **Impact:** A reason entered for one institution can remain in the modal after the parent switches to another institution. The reviewer may submit the old reason against the new institution, creating a misleading governance record.
- **Recommendation:** Reset reason/notes and the approval decision whenever the selected institution ID changes. Consider keying the modal by institution ID so its state cannot be reused across institutions. Add an institution-switch regression test.
- **Status:** Open; report-only.

**FE-SECURITY-002 — Medium — custom-role permission picker does not lock permissions outside the administrator's own allowed action set**

- **Files:** `CreateCustomRoleModal.tsx`, `RolePermissionsModal.tsx`, `PermissionPicker.tsx`.
- **Evidence:** `PermissionPicker` supports `lockUnavailable`, but both custom-role creation and custom-role editing render it without that prop. In non-read-only mode, its displayed codes are the union of `available` and `selected`; without `lockUnavailable`, selected permissions not in the current user's `availableActions` remain editable. The create modal's template helper filters copied actions, but the initialActions prop is assigned directly and the picker does not lock unavailable selected codes.
- **Impact:** The UI can allow an administrator to retain or reselect permissions that the current administrator does not hold, contrary to the screen's “only permissions you hold yourself” rule. The backend must reject such grants, but the client-side permission boundary is inconsistent.
- **Recommendation:** Pass `lockUnavailable` for custom-role create/edit pickers and filter all initial/copy actions against the current user's allowed actions before rendering/submitting. Keep backend permission-subset validation authoritative. Add tests for preselected unavailable permissions.
- **Status:** Open; security/authorization remediation.

**FE-STATE-017 — Low — StepInHistoryPanel remains hidden after a 403 when the tenant changes**

- **File:** `StepInHistoryPanel.tsx`.
- **Evidence:** The request effect sets `hidden=true` on a 403 response, but does not reset `hidden=false` when a new tenant ID is supplied. The effect does rerun on tenant ID or refresh key changes.
- **Impact:** If a user switches from a tenant where they cannot view step-in history to one where they can, the component continues returning null without making the successful new-tenant history visible.
- **Recommendation:** Reset `hidden` and error state at the start of a new tenant-scoped request. Keep the active flag so old responses cannot change the new tenant's state.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `CreateInstitutionModal.tsx` loads tenant type and limits institution kind choices for standalone school/college tenants. If the lookup fails, the UI falls back to both kinds and relies on backend validation. Confirm that this fail-open convenience is acceptable; a safer option is to disable submission until tenant type is known.
- The institution-create test covers required-field blur validation, invalid principal email and standalone school/college kind restrictions. It does not cover tenant-type lookup failure, parent tenant switching while open, duplicate institution code, or ID format validation parity with the backend.
- `InstitutionIdFormatsModal.tsx` guards stale lookup results with an active flag and disables locked formats after the first student/staff ID has been created. The child `IdFormatField` has a local custom-mode flag; validate that it resets correctly when the parent loads a different institution's format.
- Principal leave approver and Vice-Chancellor approver candidate lookups use cancellation flags and clear selected users when the institution/approver kind changes. Confirm that the server validates candidate eligibility again at save time and prevents self-approval or incompatible tenant types.
- `RolePermissionsModal.tsx` correctly uses `lockUnavailable` for standard-role edits and filters copied standard-role permissions to those the current user holds. Custom-role paths should use the same guard; see FE-SECURITY-002.
- `CreateCustomRoleModal.tsx` resets its permission list when opening and applies role templates by intersecting with the current user's allowed actions. Its effect depends on the `initialActions` array identity; callers should memoize that prop or the component should derive a stable key to avoid resetting user edits when a parent supplies a fresh array on rerender.
- `PermissionPicker.tsx` maintains its search query locally. When the same modal remains open and the selected role changes, the prior search term can continue filtering the new role's permissions. Clear or key the search state when role identity changes if the modal is reused.
- `RetireCustomRoleModal.tsx` correctly describes retirement as a non-deleting operation and preserves historical assignments. Verify that the backend refuses retirement while active critical assignments or protected approval steps depend on the role.
- `RolldownOverrideModal.tsx` prevents withholding approval work, requires an active role and a reason, and only shows a stand-in role for ASSIGN mode. Backend checks must still validate eligible stand-in roles, override scope, effective dates and audit immutability.
- `StepInHistoryPanel.tsx` intentionally renders nothing on a 403 and shows a maximum 50-record immutable history. Its tests cover success, empty state and 403; they do not cover tenant switch after 403, request errors or refresh races.
- `BlockRequestModal` and `GovernanceDecisionModal` use local state for high-impact institution blocking decisions. In addition to resetting on institution switch, verify the server enforces the two-person request/decision process and records decision notes and actor metadata.
- The institution components use mixed direct styling and design-system primitives. A follow-up consistency pass should align modal field spacing, form reset behaviour, button variants and error placement after correctness issues are addressed.

### Progress and verification

- [x] Fifteen institution governance/role files fully fetched and inspected.
- [x] Three new findings recorded: FE-INST-001, FE-SECURITY-002 and FE-STATE-017.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for institution-switch note isolation, unavailable role permissions and tenant-switch after a 403.
- [ ] Continue staff profile/import/leave components.

**Last file finished:** `app/src/features/institution-admin/components/roles/StepInHistoryPanel.tsx`  
**Next file:** `app/src/features/institution-admin/components/staff/StaffEmploymentDetails.test.tsx`  
**Unique inventory progress:** 395 / 746 files (52.95%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 98 — Staff profile, import, payroll and leave components (INST-STAFF-01)

### Files reviewed
Nine files were fetched and inspected in full on `sprint-3-development`:

- `staff/StaffEmploymentDetails.test.tsx`, `StaffEmploymentDetails.tsx`
- `staff/StaffImportModal.test.tsx`, `StaffImportModal.tsx`
- `staff/StaffLeaveTab.test.tsx`, `StaffMoneyTabs.tsx`
- `staff/StaffOnboardingChecklistPanel.test.tsx`, `StaffOnboardingChecklistPanel.tsx`
- `staff/StaffOverviewTab.tsx`

### New findings

**FE-STAFF-002 — Medium — staff import job and completed state can persist across modal close/reopen or institution changes**

- **File:** `StaffImportModal.tsx`.
- **Evidence:** The modal retains CSV text, import job, row errors and completion state in local component state. It has no reset effect for `isOpen`, `tenantId` or `institutionId`. A job validated for institution A can remain in state after the parent switches to institution B, and the Add action calls `staffImportService.start(tenantId, job.importJobId, mode)` without rechecking that the job belongs to the current institution. After a completed import, reopening the same mounted modal also leaves `finished=true`, so the user cannot start a new import without remounting/resetting it.
- **Impact:** The UI can present a previously checked import job under a different institution context, and the import dialog can remain stuck in its completed state after being reopened.
- **Recommendation:** Reset CSV/job/errors/status when the modal closes or its tenant/institution scope changes. Store the institution ID associated with the checked job and verify it matches before allowing Add. Provide a deliberate “Start another import” reset after completion.
- **Status:** Open; report-only.

**FE-STAFF-003 — High — staff salary and leave hooks can continue showing the previous staff member's records after selection changes**

- **File:** `StaffMoneyTabs.tsx`.
- **Evidence:** The shared `useRows(url)` hook loads rows in a promise chain but does not set rows to null when the URL changes, expose a loading state, cancel the previous request or guard the response by URL. It is used by salary, bank-account and leave-balance panels. When `staffId` changes, the hook can continue rendering the previous staff member's data while the new request is pending; a slower earlier response can also overwrite the newer state.
- **Impact:** Salary history, leave balances or bank details for a previously selected staff member can be displayed under the current staff member's profile. This is a sensitive cross-person data presentation risk.
- **Recommendation:** Key the hook state by URL, clear old rows immediately when URL changes, and apply responses only if their request key is still current. Add an explicit loading state and cancellation/request-version guard.
- **Status:** Open; high-priority privacy remediation.

**FE-SECURITY-003 — High — staff bank-account endpoint retrieves institution-wide bank details and filters by staff ID only in the browser**

- **File:** `StaffMoneyTabs.tsx`.
- **Evidence:** `StaffBankPanel` requests `/payroll/bank-accounts` using only tenant and institution IDs. It then filters the returned array in the browser using `row.staffProfileId === staffId`. The response type contains account-holder name, bank name, masked account number and IFSC code for each row.
- **Impact:** A user opening one staff member's salary tab can receive bank details for every staff member returned by the institution-wide endpoint, even though the UI renders only one account. This violates data minimization and exposes other employees' financial metadata in the browser/network payload.
- **Recommendation:** Prefer a server endpoint scoped to the selected `staffId`, or pass the staff ID as a server-side filter and have the backend authorize that exact record. Do not rely on client-side filtering for sensitive bank data. Verify the endpoint's permission and audit rules.
- **Status:** Open; high-priority security/privacy remediation.

**FE-STAFF-004 — Medium — onboarding checklist responses can overwrite the currently selected staff member's checklist**

- **File:** `StaffOnboardingChecklistPanel.tsx`.
- **Evidence:** The component calls `load()` when tenant, institution or staff ID changes. The loader has no active flag, AbortController or request identity and unconditionally writes `items`, `error` and `denied` after the request completes.
- **Impact:** If a user switches staff while a checklist request is pending, an earlier response can overwrite the checklist for the currently selected staff member.
- **Recommendation:** Add an effect-scoped active flag or request ID keyed by tenant/institution/staff. Clear old checklist state on scope change and only apply the latest response.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `StaffImportModal.tsx` uses a CSV check endpoint before starting an import and supports CLEAN_ONLY/GOOD_ROWS_ONLY modes. Backend import-job ownership, idempotency, row-level validation, duplicate detection, partial success and audit history must be verified. The import job must be bound to the institution that was checked.
- The staff import modal downloads a CSV template and sign-in sheet by creating object URLs and revoking them immediately after click. Validate cross-browser download behaviour and use delayed cleanup if needed.
- `StaffImportModal.tsx` reads the uploaded file with FileReader and does not show a maximum file size or progress indicator. Server-side size, encoding, column and content validation remain mandatory.
- `StaffEmploymentDetails.tsx` deliberately shows a prompt to set the staff leave category when missing. The tests cover missing category, explicit non-teaching category and persisted employment details.
- `StaffMoneyTabs.tsx` displays only masked account numbers in the rendered bank panel, and salary is shown only to roles with the salary permission. The bank endpoint's institution-wide response scope is the primary issue; also verify that sensitive response fields are minimized at the API boundary.
- `StaffLeaveTab` filters creditable leave types to active balance-tracking types that are not loss-of-pay. It validates whole/half-day increments, four-digit leave year and a reason before posting a credit. The test covers permission hiding, validation and server refusal.
- The leave-type lookup in `StaffLeaveTab` does not use an active-request guard. If institution changes while it is loading, a previous institution's leave types can replace the current options. Validate the parent staff-selection lifecycle and add a request-scope guard.
- `StaffOnboardingChecklistPanel.tsx` uses `window.prompt` for waiver reason capture. Consider a design-system modal so the reason is accessible, validated and consistent with other governance/HR actions.
- The onboarding checklist test covers empty configuration and successful item update. It does not cover staff switching during a pending load, reason validation for waiver, repeated updates or denied state.
- `StaffOverviewTab.tsx` uses an active flag for the attendance/leave parallel load and presents partial failures without discarding the successful dataset. This is a good pattern to reuse in other staff panels.
- `StaffOverviewTab.tsx` shows monthly attendance, late/absent counts and leave balances for the latest year returned. Confirm the server returns a complete 12-month window and that leave-year boundaries follow the institution's timezone and academic calendar.

### Progress and verification

- [x] Nine staff component/test files fully fetched and inspected.
- [x] Four new findings recorded: FE-STAFF-002, FE-STAFF-003, FE-SECURITY-003 and FE-STAFF-004.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for import modal scope reset, staff switch races, bank endpoint response scope and onboarding checklist request identity.
- [ ] Continue institution-admin academic structure and staff pages.

**Last file finished:** `app/src/features/institution-admin/components/staff/StaffOverviewTab.tsx`  
**Next file:** `app/src/features/institution-admin/pages/AcademicStructurePage.tsx`  
**Unique inventory progress:** 404 / 746 files (54.16%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 99 — Institution setup and academic administration pages (INST-PAGES-01)

### Files reviewed
Eight files were fetched and inspected in full on `sprint-3-development`:

- `institution-admin/pages/AcademicSessionDetailPage.tsx`
- `institution-admin/pages/DepartmentDetailPage.tsx`
- `institution-admin/pages/DetailPageFrame.tsx`
- `institution-admin/pages/InstitutionAdminPages.test.tsx`
- `institution-admin/pages/InstitutionAdminPages.tsx`
- `institution-admin/pages/InstitutionDetailPage.tsx`
- `institution-admin/pages/InstitutionSetupPages.test.tsx` (1,256 lines)
- `institution-admin/pages/InstitutionSetupPages.tsx` (3,943 lines, inspected in line ranges)

### New findings

**FE-PERF-007 — Medium — CalendarEventsPage and WeeklyOffRulesPage issue duplicate list requests**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** CalendarEventsPage contains two tenant-dependent effects that both call `loadSessions()` and `loadMasterEvents()`. In production, the earlier effect runs because `MODE !== "test"`, and the later effect also runs unconditionally. It also has two effects that call `loadEvents()` for institution changes: one depends on `institutionId`, the other on `tenantId, institutionId`. WeeklyOffRulesPage similarly has one effect keyed by `institutionId` and another keyed by `tenantId, institutionId`, both calling `loadRules()`.
- **Impact:** Mounting the calendar page in production duplicates the academic-session and master-event requests; selecting an institution duplicates local-event requests. Weekly-off rule loads also duplicate on institution changes.
- **Recommendation:** Keep one effect per resource/scope. Use a shared loader with explicit dependencies and add request-count tests to ensure one request per initial load and one per scope change.
- **Status:** Open; report-only.

**FE-STATE-018 — High — AcademicStructurePage retains and can reapply data from a previous institution**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** `loadStructureFor` has no request identity or cancellation, so an earlier institution's response can overwrite state after a later institution is selected. On institution change, the handler clears departments, programs, classes, sections and sessions, but does not clear all dependent state such as program years, semesters, curriculum versions, selected program/year, subjects and offerings. The college branch of `loadStructureFor` does not reload or clear school subject/offerings state. The tenant bootstrap effect also does not clear the previous institution selection/lists when tenant ID changes.
- **Impact:** The page can show or use subject offerings, curriculum, program years or semesters belonging to the previous institution/tenant. This is a cross-institution data integrity and presentation risk.
- **Recommendation:** Treat institution change as a full scope reset: clear all institution-dependent collections, selected IDs, drafts and modal state before fetching. Key every load by tenant/institution and ignore stale responses. Load only the datasets relevant to the new institution type.
- **Status:** Open; high-priority scope/data remediation.

**FE-ERROR-007 — Medium — curriculum/program-year/semester creation can be reported as failed after the create request succeeds**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** `createCurriculumVersion`, `createProgramYear` and `createSemester` perform their POST mutation and then issue a follow-up GET inside the same `try`. If the create POST succeeds but the subsequent list GET fails, the shared catch displays an error for the whole operation.
- **Impact:** Users can believe the new curriculum version/year/semester was not created and retry, potentially creating duplicate records or conflicting versions.
- **Recommendation:** Separate mutation outcome from refresh outcome. Once the POST succeeds, show the created record/confirmation. If the refresh fails, show “saved, but list refresh failed” and provide a refresh-only retry that does not repeat the mutation.
- **Status:** Open; report-only.

**FE-STAFF-005 — Medium — assignment pages can retain a staff/section selection when the active institution changes**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** `HodAssignmentPage`, `MentorAssignmentPage` and `ClassTeacherAssignmentPage` derive institution ID from `useActiveInstitutionId` and reload their department/section/staff options when it changes. The effects use active flags for the responses, but the components do not consistently clear all selected IDs when the active institution changes. In particular, the class-teacher page retains `sectionId` and `staffAssignmentId` while new institution options load; its submit guard checks only that both strings are non-empty.
- **Impact:** A stale section or staff assignment ID can remain selected and the form can submit a relationship from the previous institution under the new active institution context. Backend checks should reject it, but the UI does not reliably prevent the invalid combination.
- **Recommendation:** On active institution change, synchronously clear selected department/section/staff IDs and dependent options. Disable submit until all lookups for the current institution have completed and the selected IDs exist in the current option sets.
- **Status:** Open; report-only.

**FE-APPROVAL-002 — Medium — bulk rejection does not require a rejection comment although individual rejection requires a reason**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** Individual approval rejection prompts for a non-empty reason before calling `decideApproval`. The bulk form uses the same decision selector for APPROVED and REJECTED, but `bulkComment` is labelled optional and the submit handler sends `comment: bulkComment.trim() || undefined` without requiring a comment for bulk rejection.
- **Impact:** A reviewer can reject multiple approval requests without recording the rationale that the individual rejection path requires. This weakens the audit trail and creates inconsistent governance behaviour.
- **Recommendation:** Require a non-empty, trimmed bulk comment when `bulkDecision === "REJECTED"`, or explicitly document and enforce a separate approved bulk-rejection policy on the backend.
- **Status:** Open; report-only.

**FE-APPROVAL-003 — Medium — successful bulk decisions do not refresh the approval inbox**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** After `bulkDecide` succeeds, the handler clears `selectedApprovalIds` and `bulkComment` but does not call `fetchInbox()`. The individual decision handler does call `fetchInbox()` after success.
- **Impact:** The approval inbox continues to display requests that may already have been approved/rejected. Users can see stale pending status and may attempt another decision against a completed request.
- **Recommendation:** Refresh the inbox after every successful bulk decision and reconcile the returned succeeded/failed item list. Preserve failed selections and explain partial outcomes rather than clearing every selected ID unconditionally.
- **Status:** Open; report-only.

**FE-STATE-019 — Medium — term-lock list can be overwritten by a response for a previously selected institution**

- **File:** `InstitutionSetupPages.tsx`.
- **Evidence:** `TermLockPage.fetchLocks(instId)` sets the returned lock list without a request ID or cancellation. Selecting a new institution starts another request, but a slower response for the earlier institution can still call `setLocks` later.
- **Impact:** The active term-lock table can show locks for a different institution than the current picker selection. Since unlocking is available from each row, stale rows could also expose an incorrect action context (the service call uses the lock's institution ID when present).
- **Recommendation:** Key the lock list by institution ID and apply only the latest matching response. Clear locks immediately on institution change and disable unlock actions until the current institution's lock list has loaded.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `InstitutionHierarchyPage` uses row-version If-Match when editing an institution and assigning an HOD, which is a good concurrency safeguard. Its hierarchy loader and the inline HOD teacher lookup do not use active request guards; clicking Assign HOD for another department while a prior lookup is pending can allow the earlier teacher list to overwrite the new department's options.
- `CalendarEventsPage` and `WeeklyOffRulesPage` validate date order and required scope before mutation. Their duplicated effects are the primary confirmed issue; also add stale-response guards so old institution responses cannot replace new local data.
- `TermLockPage`'s institution-list effect depends on `institutionId` even though it loads the tenant institution list, so auto-selecting the first institution causes the institution list to be fetched again. The lock list also needs the request-scope guard in FE-STATE-019.
- `AcademicStructurePage` uses optimistic concurrency for edit/archive operations and validates section capacity, program duration, semester dates and curriculum effective ranges. Preserve these checks while addressing scope reset and refresh outcome handling.
- `AcademicStructurePage`'s `createCurriculumVersion`, `createProgramYear` and `createSemester` are the only mutation paths in this reviewed file where the follow-up GET is awaited inside the same try/catch. Other create/update paths call `loadStructureFor`, which handles its own refresh errors separately.
- `AcademicGovernancePage` loads rules, grading, allocations and promotions based on active tab. The tab loader has a shared loading flag and no request identity; rapid tab switches can allow an earlier request to clear loading while the latest tab is still loading. Add request-scoped loading/error state or a request version.
- `DelegationsApprovalsPage`'s delegation and inbox loaders are tenant-scoped but have no stale-response guard. Tenant switching while either request is pending can leave a previous tenant's approvals/delegations in the page. Add tenant-keyed request identity.
- `DelegationsApprovalsPage` uses `window.prompt` for individual rejection reason capture. A design-system dialog would provide consistent focus handling, validation and accessible feedback.
- `DelegationsApprovalsPage` bulk decision response includes `succeeded`, `failed` and `errors`; the UI currently reports only succeeded count. The refreshed inbox and a visible partial-failure summary should be part of the outcome.
- `InstitutionSetupPages.test.tsx` covers HOD, mentor, class teacher, student login, calendar, weekly-off, hierarchy, institution edit, academic structure, term locking, delegations, bulk approval and academic governance. It does not assert request counts for calendar/weekly-off, institution-switch races, staff assignment reset, bulk rejection rationale or inbox refresh after bulk action.
- `InstitutionAdminPages.tsx` and its test cover institution register, role/rolldown and user management workflows, but their detailed audit is tracked separately in this batch. Do not infer that those pages are covered by the InstitutionSetupPages review.
- `DetailPageFrame.tsx` filters internal IDs/version/JSON fields and uses a guarded load effect. Its date formatter should continue distinguishing date-only values from timestamps; validate local-time display for timestamp fields.
- The setup page uses a support-session read-only banner and hides mutation controls in several workflows. Verify backend support-session enforcement as well; hiding controls is not a security boundary.

### Progress and verification

- [x] Eight institution-admin page/test files fully fetched and inspected.
- [x] Seven new findings recorded: FE-PERF-007, FE-STATE-018, FE-ERROR-007, FE-STAFF-005, FE-APPROVAL-002, FE-APPROVAL-003 and FE-STATE-019.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for duplicate request counts, institution scope resets, post-mutation refresh failures, staff selection reset, bulk rejection comments, inbox refresh and term-lock request races.
- [ ] Continue leave policy, staff calendar/readiness and staff records pages.

**Last file finished:** `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx`  
**Next file:** `app/src/features/institution-admin/pages/LeavePolicyEntryPage.test.tsx`  
**Unique inventory progress:** 412 / 746 files (55.23%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 100 — Staff leave policy and calendar workflows (INST-LEAVE-01)

### Files reviewed
Eight files were fetched and inspected in full on `sprint-3-development`:

- `institution-admin/pages/LeavePolicyEntryPage.test.tsx`, `LeavePolicyEntryPage.tsx`
- `institution-admin/pages/ProgramDetailPage.tsx`
- `institution-admin/pages/SectionDetailPage.tsx`
- `institution-admin/pages/StaffLeaveCalendarPage.test.tsx`, `StaffLeaveCalendarPage.tsx`
- `institution-admin/pages/StaffLeavePolicyPage.test.tsx`, `StaffLeavePolicyPage.tsx`

### New findings

**FE-STATE-022 — Medium — staff leave calendar can render results for an earlier month/filter after the user changes scope**

- **File:** `StaffLeaveCalendarPage.tsx`.
- **Evidence:** The `load` callback fetches absences using month, department and class-teacher filters, then unconditionally writes `items`, `loaded`, `error` and `loading`. The effect starts a new request whenever those filters change, but the loader has no AbortController, active flag or request identity.
- **Impact:** If the user changes month/department/filter while an earlier request is pending, the older response can arrive last and populate the calendar for the wrong filter. The displayed month heading and selected filters can then disagree with the records shown.
- **Recommendation:** Key the request by tenant, institution, month and filters. Abort or ignore prior requests and only let the latest request update items/loading/error.
- **Status:** Open; report-only.

**FE-LEAVE-001 — High — carry-forward can be applied for a year that was not the year shown in the preview**

- **File:** `StaffLeavePolicyPage.tsx`.
- **Evidence:** `showPreview` stores the preview response but does not store the source year alongside it. Changing `leaveYear` does not clear the preview. `applyPreview` only checks that `preview` is non-null, then sends the current `leaveYear` to the apply endpoint.
- **Impact:** An administrator can preview carry-forward for one leave year, change the year field and apply the carry-forward for a different year without reviewing the matching preview. This is a high-impact balance mutation.
- **Recommendation:** Store the year and institution used to generate the preview. Clear the preview whenever either changes, and allow Apply only when the preview key exactly matches the current institution/year. Add tests for year change after preview and institution change after preview.
- **Status:** Open; high-priority financial/leave-balance integrity remediation.

**FE-STATE-023 — Medium — staff leave policy lists can be overwritten by a previous institution's response**

- **File:** `StaffLeavePolicyPage.tsx`.
- **Evidence:** The `load` callback fetches policies and leave types for the route's `institutionId`, then writes them directly into state. The effect reruns when the route parameter changes but does not cancel or ignore an earlier request. It also does not clear the old policy/type arrays at the start of a new institution load.
- **Impact:** Navigating between institution policy routes while a request is pending can leave policies or leave types from the previous institution visible under the new route.
- **Recommendation:** Key data by tenant/institution, clear it immediately on scope change and apply results only if their request key matches the current route. Use AbortController or an active flag.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `LeavePolicyEntryPage.tsx` uses an active flag when resolving a tenant's institution list and routes directly to the active or sole institution. Its tests cover active institution, one institution and multiple institutions.
- `ProgramDetailPage.tsx` and `SectionDetailPage.tsx` use `DetailFrame` with parameter-validated service loaders. The shared frame's active guard prevents stale detail responses after route changes.
- `StaffLeaveCalendarPage.tsx` uses local calendar date formatting and distinct-staff counts per day. The department lookup and institution-type lookup use active flags; the main monthly absence loader does not.
- The leave calendar page links to supporting documents only when scan status is CLEAN and shows pending/unavailable states otherwise. The document endpoint must still authorize the viewer and verify institution/staff scope.
- `StaffLeavePolicyPage.tsx` validates policy entitlement, carry-forward limit, document threshold and leave-year month as non-negative half-day increments/ranges. It separates preview from apply, but the preview needs to be bound to the exact year/institution; see FE-LEAVE-001.
- `StaffLeavePolicyPage.tsx` uses the same general `loading` state for policies and leave types. It uses independent preview/apply flags for carry-forward. Consider keeping the preview disabled if the source year is invalid or changes after preview.
- The staff leave policy test covers plain-language entitlement preview, leave type create/rename/deactivate, denied state and search/category filtering. It does not cover carry-forward preview/apply, source-year changes, institution-switch races, half-day policy validation or duplicate carry-forward application.
- The staff leave calendar test covers school/college terminology, month/list view, department filtering and class-teacher-only filtering. It does not cover overlapping requests, tenant/institution switching, request failure after a previous success or stale results.
- Leave balance carry-forward and accrual must be verified server-side for idempotency, locking, rounding, policy versioning and audit records. The frontend's preview is not a transactional guarantee.

### Progress and verification

- [x] Eight leave-policy/calendar/detail files fully fetched and inspected.
- [x] Three new findings recorded: FE-STATE-022, FE-LEAVE-001 and FE-STATE-023.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for month/filter request races, carry-forward preview invalidation and institution-switch policy loads.
- [ ] Continue staff readiness, records and tenant support pages.

**Last file finished:** `app/src/features/institution-admin/pages/StaffLeavePolicyPage.tsx`  
**Next file:** `app/src/features/institution-admin/pages/StaffPeopleReadinessPage.test.tsx`  
**Unique inventory progress:** 420 / 746 files (56.30%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 101 — Staff readiness, staff records, tenant support and year-end operations (INST-STAFF-PAGES-01)

### Files reviewed
Eight files were fetched and inspected in full on `sprint-3-development`:

- `StaffPeopleReadinessPage.test.tsx`, `StaffPeopleReadinessPage.tsx`
- `StaffRecordsPage.css`, `StaffRecordsPage.test.tsx`, `StaffRecordsPage.tsx` (809 lines)
- `TenantSupportPage.test.tsx`, `TenantSupportPage.tsx`
- `YearEndOperationsPage.tsx`

### New findings

**FE-STAFF-006 — Medium — Staff directory ignores the cursor metadata returned by the API**

- **File:** `StaffRecordsPage.tsx`.
- **Evidence:** The staff service response includes `page.nextCursor` and `page.hasMore`, but `StaffRecordsPage.loadDirectory` stores only `result.items`. The service call does not pass a cursor, and the page's pagination is performed by the shared DataTable over the returned in-memory array.
- **Impact:** The directory can display only the first API page (currently requested with a fixed limit of 100). If the institution/tenant has more than 100 staff, remaining records are not reachable through the UI even though the response signals that more pages exist.
- **Recommendation:** Implement server-side cursor pagination in the service and page, retaining client-side page controls only within the loaded result if desired. Show total/hasMore state and reset the cursor when search/filter scope changes.
- **Status:** Open; report-only.

**FE-STAFF-007 — Medium — staff directory search requests can complete out of order**

- **File:** `StaffRecordsPage.tsx`.
- **Evidence:** `loadDirectory(search)` unconditionally writes returned items and state. The user can submit multiple search terms while a prior request is pending; no request ID or AbortController ties the response to the submitted query.
- **Impact:** A slower earlier search can overwrite results for the latest search term, leaving the displayed directory inconsistent with the search box.
- **Recommendation:** Use a request ID keyed by tenant and normalized search term, abort earlier requests and only apply the latest result/error/loading state.
- **Status:** Open; report-only.

**FE-ERROR-008 — Medium — staff actions can be reported as failed after the mutation succeeds if the follow-up list request fails**

- **File:** `StaffRecordsPage.tsx`.
- **Evidence:** `addAssignment`, `verifyDocument` and `addServiceRecord` perform their POST mutation and then await a GET refresh inside the same `try/catch`. If the mutation succeeds but the list refresh fails, the shared catch displays the operation as failed.
- **Impact:** Users may retry an assignment, document verification or service-history entry that the server already committed, creating duplicate or confusing records.
- **Recommendation:** Separate mutation success from refresh success. Confirm the mutation immediately, then report refresh failure separately and provide a refresh-only retry. Do not repeat the POST when the list reload fails.
- **Status:** Open; report-only.

**FE-SUPPORT-001 — High — support ticket and institution selections are retained when the tenant changes**

- **File:** `TenantSupportPage.tsx`.
- **Evidence:** `ticketId` and `institutionId` are held in component state and are not reset when `tenantId` changes. The load callback only sets `ticketId` if its current value is empty, so an existing ticket ID is not replaced by the first ticket from the new tenant.
- **Impact:** The support-grant form can retain a ticket/institution selection from the previous tenant. The user can attempt to grant access for an old ticket or institution under the new tenant context.
- **Recommendation:** Clear ticket and institution selections and tenant-scoped ticket/grant arrays whenever tenant ID changes. After the new ticket list loads, choose a valid ticket only if the user has not explicitly selected one in that tenant.
- **Status:** Open; high-priority scope integrity remediation.

**FE-SUPPORT-002 — Medium — support ticket/grant requests can overwrite a newer tenant's support data**

- **File:** `TenantSupportPage.tsx`.
- **Evidence:** The tenant-scoped `load` callback fetches tickets and grants with Promise.all, then unconditionally writes both arrays and the default ticket ID. It has no active-request guard or request identity. A tenant change starts another request but does not prevent the earlier response from updating the component later.
- **Impact:** Tickets and support-access grants from a previous tenant can appear in the current tenant's support page. This is a cross-tenant presentation risk; backend isolation was not tested.
- **Recommendation:** Key the request by tenant ID, clear the old arrays on scope change and apply only the latest matching response. Abort prior requests when possible.
- **Status:** Open; report-only.

**FE-STATE-024 — Low — year-end rollover completion can refresh academic sessions for an institution that is no longer selected**

- **File:** `YearEndOperationsPage.tsx`.
- **Evidence:** The `AcademicYearRolloverWizard.onOpened` callback starts `institutionService.listAcademicSessions(tenantId, institutionId)` and calls `setSessions` without a request identity or active-scope check. The institution can be changed while the rollover wizard's open request is pending.
- **Impact:** A delayed refresh for the previous institution can replace the current institution's academic-session options after a rollover completes.
- **Recommendation:** Guard the callback by the institution ID captured when the request began and apply the response only if it still matches the current selection. Clear stale session choices on institution change.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `StaffPeopleReadinessPage.tsx` uses an active flag for both institution-type lookup and readiness data. It only renders links to staff, leave policy and leave calendar pages. The test covers a readiness gap route and the no-gaps success state.
- `StaffRecordsPage.tsx` uses a latest-staff-ID ref to prevent stale profile detail responses when navigating between staff members. This is a good request-scope pattern to reuse for the directory loader and staff subpanels.
- The staff records page returns a temporary password in a one-time credentials modal and explicitly tells the administrator to share it securely. Verify that the password is never persisted to browser storage, logs or analytics.
- `StaffRecordsPage.tsx` uses two-step document upload and verification, and hides self-verification by checking `createdBy !== userId`. The backend must independently enforce clean scan state, document ownership, second-person verification and audit immutability.
- The document upload flow uploads a file before attaching it to the staff record. If attachment fails, the uploaded file can remain unattached. Provide a retry-attach path or server-side cleanup/expiry for unattached uploads; do not re-upload the same file unnecessarily.
- `StaffRecordsPage.tsx` shows personal email/mobile and the last four national-ID digits to users with staff-record view access. Confirm that this is the intended data classification for that permission; otherwise split sensitive personal-data viewing into a separate permission.
- `TenantSupportPage.tsx` clearly blocks ticket creation, grant management and withdrawal while in a support session, and says the session is view-only. The test covers this support-session state only; it does not cover tenant-user ticket/grant creation, tenant switching, expiration or withdrawal.
- The support page enforces 1–24 hour grant duration in the client and explains that grants are ticket-bound and read-only. The backend must enforce expiry, institution scope, ticket ownership, support-role restrictions and immediate withdrawal.
- `TenantSupportPage.tsx` does not refresh ticket/grant arrays with a per-action request state. A successful ticket/grant mutation followed by a failed refresh can produce a success toast followed by stale data. Keep mutation and refresh outcomes distinct.
- `YearEndOperationsPage.tsx` uses active flags for its institution, session and promotion-run lookup effects. Its rollover-completion session refresh is the unguarded exception noted in FE-STATE-024.
- The year-end page separates creating/submitting/approving a promotion run and delegates individual student decisions to `PromotionWorkflowPanel`. Backend tests must verify requester/approver separation, approval quorum, preview immutability, promotion execution idempotency and seven-day undo rules.
- The `StaffRecordsPage.test.tsx` suite covers directory display, retryable load failure, permission gating, local table pagination, profile validation, employment fields and management-user creation. It does not cover server cursor pagination, out-of-order search responses, post-mutation refresh failures, cross-tenant support selection or staff detail request races.
- The tenant-support test contains only the support-session read-only case. Add tenant-user workflow tests for ticket creation, grant creation, duration limits, withdrawal, tenant switching and stale responses.

### Progress and verification

- [x] Eight readiness/staff/support/year-end files fully fetched and inspected.
- [x] Six new findings recorded: FE-STAFF-006, FE-STAFF-007, FE-ERROR-008, FE-SUPPORT-001, FE-SUPPORT-002 and FE-STATE-024.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for server cursor pagination, directory search races, staff mutation refresh failures and tenant-scoped support state.
- [ ] Continue institution-admin calendar and remaining page workflows.

**Last file finished:** `app/src/features/institution-admin/pages/YearEndOperationsPage.tsx`  
**Next file:** `app/src/features/institution-admin/pages/__tests__/AcademicCalendarPage.test.tsx`  
**Unique inventory progress:** 428 / 746 files (57.37%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 102 — Final institution-admin test inventory (INST-TEST-01)

### File reviewed
- `institution-admin/pages/__tests__/AcademicCalendarPage.test.tsx`

### Review outcome

No new defect was assigned.

- The file is named `AcademicCalendarPage.test.tsx`, but imports and renders `AcademicSessionDetailPage`.
- Its test verifies that the selected academic-session route loads the session label and status.
- This overlaps the purpose of `AcademicSessionDetailPage.tsx` and should be renamed to reflect the actual component under test, or rewritten to test the intended calendar page if one exists.
- The test provides route-context coverage but does not test the academic calendar management workflow itself.

### Progress and verification

- [x] Final institution-admin test file fetched and inspected.
- [x] Institution-admin inventory section is now fully reviewed.
- [ ] Rename or correct the mismatched test file during a dedicated remediation pass.

**Last file finished:** `app/src/features/institution-admin/pages/__tests__/AcademicCalendarPage.test.tsx`  
**Next file:** `app/src/features/landing/LandingPage.css`  
**Unique inventory progress:** 429 / 746 files (57.51%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 103 — Public landing page, institution selector and theme review (LANDING-01)

### Files reviewed
Five files were fetched and inspected in full on `sprint-3-development`:

- `landing/LandingPage.css` (2,637 lines)
- `landing/LandingPage.test.tsx`
- `landing/LandingPage.tsx` (1,643 lines, inspected in line ranges)
- `landing/api/landingApi.ts`
- `landing/components/InstitutionSelectorModal.tsx`

### New findings

**FE-LANDING-001 — Medium — changing to ?switch=1 after mount does not reliably open the institution selector**

- **File:** `LandingPage.tsx`.
- **Evidence:** `redirecting` and `selectorOpen` are initialized with `useState` from the initial `isSwitching` query value. They are not synchronized when `useSearchParams` changes after the component is already mounted. The effect clears remembered institution state and removes the `switch` query parameter, but it does not set `selectorOpen=true` or recompute `redirecting`.
- **Impact:** If the router navigates to `/?switch=1` without remounting LandingPage while a remembered institution had already set `redirecting=true`, the page can remain stuck on the redirecting screen. If `redirecting=false`, the selector still may not open because `selectorOpen` was initialized before the query change.
- **Recommendation:** Derive switch handling from the current query state in an effect and explicitly set `redirecting=false` and `selectorOpen=true` when `switch=1` is observed. Add a test that changes search params after the component is mounted.
- **Status:** Open; report-only.

**FE-SECURITY-004 — Medium — video embed URL accepts arbitrary schemes and untrusted hosts**

- **File:** `landingApi.ts`, used by `LandingPage.tsx`.
- **Evidence:** `toEmbeddableVideoUrl` converts recognized YouTube/Vimeo URLs but returns every other input unchanged. It does not require HTTPS or reject schemes such as `javascript:`/other non-HTTP protocols, and the landing page uses the returned value as an iframe `src` for non-MP4/WebM URLs without a sandbox.
- **Impact:** A compromised or incorrectly configured testimonial URL can cause the public landing page to embed content from an arbitrary origin or unsafe scheme. This is a stored-content attack surface, even though the CMS is intended for platform administrators.
- **Recommendation:** Validate URLs at the API boundary and in the client: require HTTPS, allowlist approved video hosts, and permit direct video files only from approved media hosts. Reject all other schemes/hosts. Add tests for javascript:, data:, HTTP, malformed and unapproved domains.
- **Status:** Open; security remediation.

**FE-PERF-009 — Medium — institution selector downloads the full public directory before filtering suggestions**

- **File:** `InstitutionSelectorModal.tsx`.
- **Evidence:** The API helper supports a query argument, but the selector calls `landingApi.listPublicInstitutions()` with no query when the modal opens. It then filters and ranks the complete returned array in the browser, showing only five suggestions.
- **Impact:** The interface visually shows only five results, but every public directory record is downloaded to the browser on opening the modal. As the institution directory grows, this increases response size, parsing and client-side filtering work.
- **Recommendation:** Debounce the search input and call `listPublicInstitutions(query)` with the current query. Keep only the top five server-ranked suggestions and avoid loading the directory until the user types. Add loading, empty and error states keyed to the query.
- **Status:** Open; report-only.

**FE-CSS-001 — Medium — landing CSS contains multiple stacked design revisions and conflicting overrides**

- **File:** `LandingPage.css`.
- **Evidence:** The 2,637-line stylesheet repeats major selectors such as `.landing-page`, `.landing-wrap`, `.landing-nav`, `.landing-hero`, `.landing-section`, and several component classes across base rules, a V4 refresh, an editorial direction and later polish sections. Later blocks override earlier rules with repeated media queries and many `!important` declarations.
- **Impact:** The effective styling depends on long-range source order and specificity. This makes responsive fixes difficult to reason about, increases regression risk and makes the page inconsistent with the shared design system.
- **Recommendation:** Consolidate to one authoritative rule set per component. Remove superseded blocks, group responsive rules by component, replace avoidable `!important` declarations with scoped selectors and use design tokens for shared colors, spacing and radii.
- **Status:** Open; medium-priority maintainability/design-system remediation.

**FE-UX-006 — Medium — landing page dark theme is partially overridden by hard-coded light-theme styles**

- **File:** `LandingPage.css`.
- **Evidence:** The page exposes a ThemeToggle and reads the `data-theme` attribute to select dark/light hero images. However, the later editorial CSS hard-codes light surfaces and text values (for example `#f7f8f4`, `#172c26`, `#40564d`, `rgba(247,248,244,.86)`) without equivalent dark-theme overrides.
- **Impact:** Switching the global theme changes the hero image but leaves much of the page in a hard-coded light palette. This can produce a mixed theme and poor contrast/visual consistency.
- **Recommendation:** Replace hard-coded surface/text colors with design tokens or add a complete `html[data-theme="dark"] .landing-page` token mapping. Verify contrast and image selection in both themes.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The landing page uses an active flag for the public landing data request, and the institution selector uses an active flag for its directory request when the modal closes. These are good lifecycle patterns.
- The selector's directory failure is caught by setting an empty array, but no explicit load error is shown. The UI then says no institution matched or suggests manual entry. Distinguish directory lookup failure from a genuine no-match result.
- The public institution list endpoint is expected to return only institutions intentionally listed in the directory. Confirm that hidden/unlisted tenants are excluded server-side; client filtering is not a privacy boundary.
- `LandingPage.tsx` uses server-managed public content for hero copy, capability modules, solutions, role benefits, testimonials and contact details. The fallback content is clearly labelled as workflow concepts rather than fabricated customer testimonials.
- The video testimonial modal uses an iframe without a sandbox for non-file URLs. This should be safe only after FE-SECURITY-004 host/scheme validation is enforced. Add an appropriate referrer policy and a restrictive sandbox if the supported video providers permit it.
- Direct video detection uses case-sensitive `.endsWith(".mp4")` / `.endsWith(".webm")`. URLs with uppercase extensions or query strings may be treated as iframe URLs rather than direct media. Parse the URL pathname and compare extensions case-insensitively.
- The landing page has a large amount of content and a 2,637-line stylesheet. The CSS includes responsive breakpoints at 960/900/640/600/480px and repeated overrides; a visual regression suite should cover desktop, tablet, mobile, dark mode and reduced motion.
- The testimonial marquee has a reduced-motion CSS rule, but the component still renders movement controls when there are four or fewer testimonials and the track is static. Hide or disable the controls when the list is not looping.
- The page has strong form validation for quotation/demo contact details and maps server field errors to field-level messages. The test suite covers email/phone validation, public enquiry submission, initial remembered-institution redirect, initial switch query, selector search/manual code, testimonials and security/FAQ content.
- The landing tests do not cover SPA query-param switching after mount, video URL allowlisting, failed directory lookup, dark-theme visual states, reduced-motion controls or directory request volume.

### Progress and verification

- [x] Five landing files fully fetched and inspected.
- [x] Five new findings recorded: FE-LANDING-001, FE-SECURITY-004, FE-PERF-009, FE-CSS-001 and FE-UX-006.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add tests for SPA switch flow, video URL validation, directory search volume and theme switching.
- [ ] Consolidate landing CSS in a dedicated remediation pass after design approval.

**Last file finished:** `app/src/features/landing/components/InstitutionSelectorModal.tsx`  
**Next file:** `app/src/features/live/liveSocket.test.tsx`  
**Unique inventory progress:** 434 / 746 files (58.18%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 104 — Live WebSocket and notifications review (LIVE-NOTIF-01)

### Files reviewed
Eight files were fetched and inspected in full on `sprint-3-development`:

- `live/liveSocket.test.tsx`, `live/liveSocket.ts`
- `notifications/api/notificationsApi.ts`
- `notifications/components/NotificationBell.test.tsx`, `NotificationBell.tsx`
- `notifications/hooks/useNotifications.test.tsx`, `useNotifications.ts`
- `notifications/utils/timeAgo.ts`

### New findings

**FE-LIVE-001 — Medium — WebSocket does not initiate token refresh/reconnect when the connection closes with an expired-token code and no access token**

- **File:** `liveSocket.ts`.
- **Evidence:** The close handler reconnects for code 4401 only when `getAccessToken()` is truthy. If the access token has been cleared but a refresh token remains, it does not reconnect or attempt refresh. The `edu360:token-refreshed` listener only calls `authenticate()`; when the socket is already closed, there is no open socket to authenticate and it does not call `connect()`.
- **Impact:** After an authentication close in this state, live notifications/updates can remain disconnected until the component remounts, even if the session is successfully refreshed elsewhere.
- **Recommendation:** On an authentication close, attempt the shared refresh-token flow (with single-flight protection) and reconnect after successful refresh. Make the token-refreshed listener reconnect when the socket is closed, not only send auth when it is open.
- **Status:** Open; report-only.

**FE-PERF-010 — Medium — notification polling downloads the full approval inbox just to calculate a count**

- **File:** `notificationsApi.ts`.
- **Evidence:** `pendingApprovalCount` calls the approvals inbox endpoint and returns `items.length`. `refreshNotifications` invokes this endpoint after the notification list and summary, and the shared controller repeats the refresh every 60 seconds, on focus and on new-notification events.
- **Impact:** The notification bell retrieves approval inbox records that it does not render, only to count them. This adds avoidable response payload, parsing and server work on a recurring poll.
- **Recommendation:** Use a lightweight server-side pending-approval count/summary endpoint or include the count in the notification summary response. Keep the full approval inbox fetch for the actual approvals screen.
- **Status:** Open; report-only.

**FE-SECURITY-005 — High — notification refresh deduplication is global and can dispatch one tenant's notifications into another tenant's store**

- **File:** `useNotifications.ts`.
- **Evidence:** `refreshInFlight` is a single global promise with no tenant ID attached. If a refresh for tenant A is pending and the shared controller switches to tenant B while another subscriber remains mounted, `refreshNotifications(B)` returns the tenant A promise. When A's request resolves, its list and summary are dispatched into the global Redux notifications slice without checking that `activeTenantId` still matches the request tenant. The same unguarded dispatch can occur after `cleanupSharedController` clears the store if a request is still pending.
- **Impact:** Notifications and unread counts from a previous tenant can be rendered for the currently selected tenant or repopulate the store after logout/unmount. This is a cross-tenant privacy issue.
- **Recommendation:** Store the tenant ID alongside the in-flight promise and deduplicate only requests for the same tenant. Before every dispatch, verify the request tenant is still active and the controller has not been disposed. Abort pending requests on final cleanup and clear tenant-scoped state on tenant change.
- **Status:** Open; high-priority privacy remediation.

### Additional observations and validation candidates

- `useNotifications` centralizes a single timer, focus listener and live-event listener, which avoids one polling loop per bell consumer. Its global subscriber count/controller should be tested with two consumers and a tenant switch while a request is pending.
- The notification list and summary use Promise.allSettled, so one endpoint failure does not suppress the other. The pending approval count is also isolated from notification failures; preserve this partial availability while moving to a lightweight count endpoint.
- `markRead` and `markAllRead` optimistically update local state, then refresh on failure. The reducer/API behaviour should be tested for tenant changes while those mutations are pending so an old failure cannot refresh or modify the new tenant's state.
- `NotificationBell.tsx` uses a portal, focus return, Escape handling and a focus trap. It displays at most 10 notifications and links to Self-service for the full list. The test suite covers unread counts, pending approvals, mark-one/all-read, no-read-state, empty/error states, focus return, backdrop/Escape and invalid timestamps.
- The notification tests do not cover multiple subscribers, tenant switch while refresh is pending, logout during refresh, refresh failure after optimistic read, or approval-count endpoint response volume.
- `liveSocket.ts` authenticates on open, responds to ping with pong, refreshes credentials on `reauth_required`, reloads tenant permissions on permission changes and logs out on session revocation. The current tests cover initial authentication, exponential reconnect after unexpected close and platform/no-tenant suppression, but not token refresh, code 4401 handling, permission events or stale tenant switch.
- The WebSocket URL derives protocol/host from the current page and uses the local API port only for the configured development case. Confirm reverse proxy and tenant hostname behaviour in deployed environments.
- The live socket effect is scoped by tenant ID and platform-user status and closes the socket on cleanup. The backend must still authorize the token and tenant on every connection/message; client-side scoping is not a security boundary.
- `timeAgo` safely returns an empty string for invalid timestamps and uses local date formatting for older notifications. It clamps future timestamps to “now”, which is appropriate for minor server/client clock skew.

### Progress and verification

- [x] Eight live/notification files fully fetched and inspected.
- [x] Three new findings recorded: FE-LIVE-001, FE-PERF-010 and FE-SECURITY-005.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add tenant-switch/cleanup regression tests for shared notification refresh.
- [ ] Add WebSocket expired-token refresh/reconnect tests.
- [ ] Replace the approval inbox count fetch with a lightweight count contract.

**Last file finished:** `app/src/features/notifications/utils/timeAgo.ts`  
**Next file:** `app/src/features/payroll/api/payrollService.ts`  
**Unique inventory progress:** 442 / 746 files (59.25%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 105 — Payroll and employee self-service review (PAYROLL-01)

### Files reviewed
Seven files were fetched and inspected in full on `sprint-3-development`:

- `payroll/api/payrollService.ts`
- `payroll/pages/MyBankAccountSection.tsx`
- `payroll/pages/MyPayslipsPage.test.tsx`
- `payroll/pages/MyPayslipsPage.tsx`
- `payroll/pages/PayrollPage.css`
- `payroll/pages/PayrollPage.test.tsx`
- `payroll/pages/PayrollPage.tsx` (820 lines, inspected in line ranges)

### New findings

**FE-PAYROLL-001 — High — payroll administration can retain and reapply data from a previous institution**

- **File:** `PayrollPage.tsx`.
- **Evidence:** `loadInstitutionData` loads salary components, templates, staff and bank accounts for the selected institution, but it has no request identity/cancellation. Changing institution starts another load without clearing every dependent list or preventing the previous request from writing its response later. The tenant institution-list effect also retains a non-empty `institutionId` when tenant context changes instead of validating it against the new tenant's institution list.
- **Impact:** Salary components, templates, staff choices or bank-account rows from the previous institution can remain visible or overwrite the current institution's data. This can lead to a salary assignment or payroll action being prepared against the wrong scope.
- **Recommendation:** Key all payroll setup data by tenant/institution, clear dependent data and selections immediately on scope change, and apply results only if the response key still matches. On tenant change, reset the selected institution unless it exists in the new tenant's list.
- **Status:** Open; high-priority financial scope remediation.

**FE-PAYROLL-002 — Medium — payroll preview can be replaced by a response for a previously selected month**

- **File:** `PayrollPage.tsx`.
- **Evidence:** `loadPreview` fetches a payroll run by current institution and month, then writes `preview` unconditionally. Changing the month clears the current preview but does not cancel or version an already pending preview request.
- **Impact:** A slower response for the earlier month can arrive after the new month is selected and display the wrong payroll run/period under the current month field.
- **Recommendation:** Key preview state by tenant, institution and month. Abort/ignore prior requests and only display a preview whose key matches the current form state.
- **Status:** Open; report-only.

**FE-PAYROLL-003 — Medium — salary history can show a previous staff member's records after staff selection changes**

- **File:** `PayrollPage.tsx`.
- **Evidence:** `loadSalaryHistory` fetches by staff ID and writes `salaryHistory` after awaiting the response. It has no request ID or active guard and does not clear the old history immediately when `selectedStaffId` changes.
- **Impact:** A slower history response for a previously selected staff member can overwrite the history for the currently selected employee, exposing salary history in the wrong profile context.
- **Recommendation:** Key history state by staff ID and apply only the latest response. Clear or mark old history stale when the selected staff member changes.
- **Status:** Open; report-only.

**FE-PAYROLL-004 — High — employee payslip and bank-account pages can retain previous tenant data during tenant changes**

- **Files:** `MyPayslipsPage.tsx`, `MyBankAccountSection.tsx`.
- **Evidence:** The payslip loader and bank-account loader apply results without a tenant-scoped request identity. `MyPayslipsPage` can continue rendering old rows while a new tenant request is loading, and a slower earlier request can overwrite the latest state. `MyBankAccountSection` also retains its selected institution ID and `noStaffProfile` state across tenant changes.
- **Impact:** Payslips or bank-account details for a previous tenant can remain visible or be restored after the active tenant changes. This is a high-sensitivity cross-tenant presentation risk.
- **Recommendation:** Clear tenant-scoped rows, selected institution and profile status on tenant change. Guard every request by tenant ID and only render records whose tenant key matches the active tenant.
- **Status:** Open; high-priority privacy remediation.

**FE-PAYROLL-005 — Medium — payroll staff selection is not institution-scoped and ignores staff cursor pagination**

- **File:** `PayrollPage.tsx`.
- **Evidence:** `loadInstitutionData` calls `staffService.list(tenantId, "")` without an institution filter or cursor. The service requests a fixed limit of 100 and returns cursor metadata, but the page stores only the first page as the staff choices for salary assignment.
- **Impact:** The salary-assignment dropdown can include staff from other institutions in the tenant and omit staff beyond the first 100 records. The user can prepare an assignment for an employee outside the currently selected institution or fail to find a valid employee.
- **Recommendation:** Use an institution-scoped staff lookup with cursor/search support. Apply server-side institution filtering and display only eligible active staff assigned to the current institution.
- **Status:** Open; report-only.

**FE-PAYROLL-006 — Medium — payslip generation can be reported as failed after the generation request succeeds**

- **File:** `PayrollPage.tsx`.
- **Evidence:** `generatePayslips` posts the generation request and then fetches the generated payslip list inside the same `try/catch`. If the POST succeeds but the subsequent GET fails, the catch reports that generation failed.
- **Impact:** The payroll administrator may retry generation even though the server has already created payslips, risking duplicate or confusing generation attempts.
- **Recommendation:** Treat generation and result refresh as separate outcomes. Confirm generation as soon as the POST succeeds; if the list refresh fails, show a separate warning and offer a refresh-only retry.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- The payroll workflow correctly separates DRAFT, SUBMITTED, APPROVED, LOCKED and PAID stages and uses distinct actions for submission, approval, locking, payment and payslip generation. Verify the backend enforces role separation, approval thresholds, period locking, payment reconciliation and idempotency.
- The page uses permission gates for salary structure, individual salary and bank information. Hiding controls is not a security boundary; each payroll API must enforce the same permissions and institution scope.
- Salary templates expose staff categories, while the assignment UI currently presents the template list without visibly filtering it by the selected staff member's category. Confirm the backend rejects category mismatches and consider filtering the dropdown by the selected employee's employment category.
- The payroll page requests a list of bank accounts for the institution when the viewer has salary access. It renders masked account values in the admin screen; confirm the API does not return full account numbers unless a separate audited export action requires them.
- The employee bank-account section intentionally displays full account numbers and states that access is audited. Confirm the backend records each read, restricts the response to the authenticated employee and does not return other staff bank accounts.
- `MyPayslipsPage.tsx` uses a tenant-scoped payslip service and separates own payslip access from staff payroll administration. Its test covers a successful payslip list and PDF action, but not tenant switching, stale response races, expired sessions or PDF access after role changes.
- `MyBankAccountSection.tsx` submits a bank-change request with the selected institution, account number, IFSC and effective date. Validate the account number/IFSC format and ensure the backend records the request as pending rather than overwriting the active account directly.
- `PayrollPage.tsx` has a 60-second lock countdown and disables edits when the lock expires. The client timer is only a UX aid; the backend must enforce lock expiry on every mutation.
- The page exports bank-transfer files only after the payroll run is locked/paid and warns about missing bank accounts. Verify that the server export uses the same locked run snapshot and that no later profile edit changes the exported amounts.
- `generatePayslips` and payment confirmation are sensitive bulk operations. Add a clear confirmation step with the run period, staff count and expected amount before irreversible bulk actions, while retaining backend idempotency.
- `PayrollPage.css` styles the payroll console independently from the shared design system. A future consistency pass should align tabs, tables, modal spacing and responsive breakpoints after data-scope and mutation correctness are fixed.
- The current payroll tests cover key page headings, role access, unpaid installment selection, retry key stability, payslip receipt details and print output. They do not cover institution/month/staff races, server-side staff pagination, mutation success followed by refresh failure or tenant changes.

### Progress and verification

- [x] Seven payroll files fully fetched and inspected.
- [x] Six new findings recorded: FE-PAYROLL-001 through FE-PAYROLL-006.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for tenant/institution scope reset, month/staff request races, server-side staff lookup and payslip-generation refresh failure.
- [ ] Continue platform administration and tenant billing.

**Last file finished:** `app/src/features/payroll/pages/PayrollPage.tsx`  
**Next file:** `app/src/features/platform/api/platformDataProtectionService.ts`  
**Unique inventory progress:** 449 / 746 files (60.19%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 106 — Platform core APIs, billing, entitlements and shared components (PLATFORM-CORE-01)

### Files reviewed
Twenty-five files were fetched and inspected in full on `sprint-3-development`:

- Platform APIs: `platformDataProtectionService.ts`, `platformNotificationsApi.ts`, `platformOpsService.ts`, `platformRoleService.ts`, `platformTenantService.ts`, `platformUserService.ts`.
- Billing: `BillingEstimateShareModal.tsx`, `InvoicesView.test.tsx`, `InvoicesView.tsx`, `estimateExportUtils.ts`.
- Shared types: `common/types.test.ts`, `common/types.ts`.
- Data protection/RBAC: `DataProtectionWorkspaceView.css`, `DataProtectionWorkspaceView.test.tsx`, `DataProtectionWorkspaceView.tsx`, `RbacMappingCheckView.tsx`.
- Entitlements: `EntitlementEditor.test.tsx`, `EntitlementEditor.tsx`.
- Integrations: `CreateIntegrationTypeModal.tsx`, `EditIntegrationTypeModal.tsx`, `IntegrationTypesView.tsx`.
- Landing CMS: `PlatformLandingCmsView.test.tsx`, `PlatformLandingCmsView.tsx`.
- Platform notifications: `PlatformNotificationBell.test.tsx`, `PlatformNotificationBell.tsx`.

### New findings

**FE-PLATFORM-001 — Medium — security-policy realm-sync polling reads the global latest run rather than the run started by this action**

- **File:** `platformOpsService.ts`.
- **Evidence:** `applySecurityPolicyRealmSync` posts a new sync request, then polls the `latest` endpoint until it sees a completed/failed state. It does not capture or poll a run ID returned by the POST.
- **Impact:** If two platform operators start realm syncs close together, each caller can observe the other operator's latest run and report the wrong outcome. A concurrent run can also replace the latest result while the first caller is polling.
- **Recommendation:** Have the POST return a run ID and poll a run-specific endpoint. If the API cannot return one, add a correlation/idempotency ID and require the status response to match it.
- **Status:** Open; report-only.

**FE-PLATFORM-003 — Medium — invoice tenant selector is limited to the first 50 tenants**

- **File:** `InvoicesView.tsx`.
- **Evidence:** The invoice view loads tenants using `platformTenantService.getTenants()` without overriding its default page size of 50 and stores only `items`. The create-invoice tenant selector is populated from that array and does not expose a next-cursor/page request.
- **Impact:** Platform operators cannot select tenants beyond the first API page when creating invoices, even though the tenant service supports paginated results.
- **Recommendation:** Add server-side search and pagination to the tenant selector. Query tenants as the operator types and fetch the next page when needed; do not load the full tenant directory into memory.
- **Status:** Open; report-only.

**FE-PLATFORM-004 — High — EntitlementEditor retains changes and old module data when its target changes**

- **File:** `EntitlementEditor.tsx`.
- **Evidence:** The editor loads modules when `isOpen` or `targetId` changes, but it does not clear `changes`, `modules` or `openModule` when the target changes. The loader does not set `loading=true` at the start of each target load and has no request identity. The `value()` helper applies the existing changes map over the newly loaded module list.
- **Impact:** Unsaved feature/module changes made for target A can be carried into target B. While B is loading, A's module data and change map can still be visible and saved against B's `base` URL. A slower A response can also overwrite B's state.
- **Recommendation:** Key editor state by target type/ID. On target change, clear changes and expanded module state, set loading, clear old modules and cancel/ignore prior requests. Only enable Save after the matching target's data has loaded.
- **Status:** Open; high-priority entitlement scope remediation.

**FE-PLATFORM-005 — Medium — disabling a module does not clear feature overrides already enabled beneath it**

- **File:** `EntitlementEditor.tsx`.
- **Evidence:** Toggling a module updates only the module key in `changes`. Feature-level changes already stored for that module remain in the map. The feature checkbox is disabled while the parent module is off, but the existing true feature override is still included in the payload assembled by `save`.
- **Impact:** The client can submit a disabled module with one or more enabled feature overrides, violating the dependency model presented by the editor. Backend validation must reject or normalize this inconsistent combination.
- **Recommendation:** When a module is disabled, clear or explicitly set all its feature overrides to false. Also validate dependencies immediately before save and test the sequence enable feature → disable parent module → save.
- **Status:** Open; report-only.

**FE-BILLING-001 — High — estimate exports hard-code INR even when the estimate supplies another currency**

- **Files:** `estimateExportUtils.ts`, `BillingEstimateShareModal.tsx`.
- **Evidence:** `EstimateData` contains `currencyCode` and `currencySymbol`, and the on-screen preview uses the supplied symbol. The PDF/image renderer instead hard-codes the rupee symbol and the share-text formatter hard-codes “Rs.”. `numberToIndianWords` always appends “Rupees Only”.
- **Impact:** For an estimate in USD or another supported currency, the preview and exported/shareable document can display different currency units and the amount-in-words line can state Rupees. This is a financial representation error.
- **Recommendation:** Use the estimate's currency code/symbol consistently in preview, PDF, image and share text. Implement currency-aware amount-to-words formatting or omit the words line for unsupported currencies.
- **Status:** Open; high-priority billing correctness.

**FE-BILLING-002 — Medium — PDF/image exports invent a default license scope when the estimate has no scope**

- **File:** `estimateExportUtils.ts`.
- **Evidence:** The export renderer always draws a scope card and substitutes defaults such as “Enterprise Academic Cloud Tier”, “Standard Tier”, “1 Campus” and “Annual Subscription Term” when `data.scope` is absent. The modal preview and text formatter only render scope details when scope is actually provided.
- **Impact:** The exported estimate can claim a license tier, campus count or subscription term that was not present in the source estimate, and it can disagree with the on-screen preview.
- **Recommendation:** Render the scope card only when scope data exists. If scope is incomplete, show an explicit “Scope to be confirmed” label rather than inventing values. Keep preview, PDF, image and text outputs aligned.
- **Status:** Open; report-only.

**FE-BILLING-003 — Medium — estimate exports omit the tax breakdown present in the estimate data model**

- **File:** `estimateExportUtils.ts`, `BillingEstimateShareModal.tsx`.
- **Evidence:** `EstimateData` includes `taxPercent` and `taxAmount`, but the PDF/image summary and share text display subtotal, discount and total only. The on-screen preview also does not show the tax amount or rate.
- **Impact:** Where tax is applied, the customer cannot see the tax calculation or reconcile subtotal/discount to the final amount from the shared estimate. This can create tax-compliance and billing-transparency issues.
- **Recommendation:** Include taxable base, tax rate, tax amount and final total consistently in all share/export formats. If the estimate is tax-exempt, explicitly label it as such.
- **Status:** Open; report-only.

**FE-BILLING-004 — Medium — estimate PDF/image renderer uses a fixed canvas height and does not paginate long line-item lists**

- **File:** `estimateExportUtils.ts`.
- **Evidence:** `renderInvoiceCanvas` allocates a fixed 1754px canvas and positions the summary, words and footer based on the number of line items without adding pages or clipping/overflow checks. Line-item text is drawn on a single line with `fillText`.
- **Impact:** Estimates with many line items or long descriptions can overlap the summary/footer or be clipped below the canvas. The PDF/image export can omit billable rows or totals even though the preview shows the full list.
- **Recommendation:** Calculate canvas height from content and/or implement multi-page A4 rendering. Wrap long descriptions, repeat table headers across pages and verify the last line item and total are visible in exported files.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `InvoicesView.tsx` uses request IDs for the main tenant/invoice load and a request identity for invoice share data, which is a strong pattern. It still limits the tenant selector to the first 50 tenants.
- Billing actions use idempotency keys for billing-cycle runs and discount actions, and the modal retains the key while the same action is open. Verify the backend rejects duplicate invoice creation, payment recording and discount application even after browser reload or a manual retry.
- The platform invoice view separates create, approve, cancel, record-payment, discount, billing-cycle and export actions. The backend must enforce the corresponding role/approval rules, invoice immutability after payment, payment-reference uniqueness and ledger reconciliation.
- The manual payment form generates a default `TXN-...` reference when no reference is supplied. Confirm this is an approved internal receipt reference for all selectable payment modes; gateway/bank payment modes should not be marked paid without an externally verifiable transaction reference.
- `BillingEstimateShareModal.tsx` provides native share, email, WhatsApp, Telegram, copy text, PDF and image export. The share/download flows use the same estimate but the export data inconsistencies in FE-BILLING-001 through FE-BILLING-004 need correction before customer use.
- The PDF renderer embeds the logo as an image and uses a custom rasterized A4 canvas. Text in the generated PDF is not selectable/searchable. Consider a vector/text PDF renderer for accessibility, text extraction and better print scaling.
- `EntitlementEditor.tsx` checks module dependencies before enabling a feature and prevents enabling a module whose dependencies are off. The target-state reset and parent-disable behaviour are the main gaps. Backend entitlement validation must still enforce the dependency graph.
- `DataProtectionWorkspaceView.tsx` separates DPO decisions and delegation permissions, and the test covers export approval/rejection, deletion approval/rejection and delegation visibility. The API/backend must enforce DPO/PO separation, row-version concurrency, export expiry, immutable deletion audit and retention.
- `RbacMappingCheckView.tsx` shows a tenant-to-role mapping report and allows a PDF download only when the report is available. Verify that the export includes no secrets or personal data beyond the approved RBAC audit scope.
- `PlatformLandingCmsView.tsx` saves content with rowVersion and supports preview, media upload, testimonials and enquiries. The video URL field is free-form; apply the same HTTPS/host allowlist as FE-SECURITY-004 to prevent arbitrary public embeds.
- `PlatformNotificationBell.tsx` polls independently from tenant notifications. It does not deduplicate overlapping refreshes; if the endpoint takes longer than the interval, multiple requests can run and older responses can overwrite newer ones. Add a single-flight request guard.
- Integration type creation/editing uses explicit field validation and separate active/inactive states. Confirm code uniqueness and deactivation rules server-side, and ensure existing tenant integrations remain readable when a type is deactivated.
- The platform API helpers centralize many idempotency and If-Match headers, but not every mutation has a caller-stable key. High-impact actions should keep the same idempotency key across retries of the same logical operation, not generate a new key for each retry attempt.
- The data-protection service supports export, deletion, retention-change and DPO delegation actions. Verify tenant deletion confirmation and retention enforcement with backend tests; frontend action visibility does not establish the actual deletion/retention boundary.

### Progress and verification

- [x] Twenty-five platform API/component files fully fetched and inspected.
- [x] Eight new findings recorded: FE-PLATFORM-001, FE-PLATFORM-003, FE-PLATFORM-004, FE-PLATFORM-005, FE-BILLING-001, FE-BILLING-002, FE-BILLING-003 and FE-BILLING-004.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add tests for concurrent realm sync, entitlement target changes, feature dependency cleanup, multi-currency exports, scope omission, tax breakdown and long estimate pagination.
- [ ] Continue platform observability, overview, reports, roles, support, tenants and users.

**Last file finished:** `app/src/features/platform/components/notifications/PlatformNotificationBell.tsx`  
**Next file:** `app/src/features/platform/components/observability/AuditLogView.css`  
**Unique inventory progress:** 474 / 746 files (63.54%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 107 — Platform observability and role dashboards (PLATFORM-DASH-01)

### Files reviewed
Sixteen files were fetched and inspected in full on `sprint-3-development`:

- Audit log: `observability/AuditLogView.css`, `AuditLogView.test.tsx`, `AuditLogView.tsx`, `auditWording.ts`.
- Backup/usage: `BackupStatusView.test.tsx`, `BackupStatusView.tsx`, `UsageCountsView.tsx`.
- Billing Manager: `overview/BillingManagerDashboard.test.tsx`, `BillingManagerDashboard.tsx`.
- DPO: `DataProtectionOfficerDashboard.test.tsx`, `DataProtectionOfficerDashboard.tsx`.
- Platform Admin: `PlatformAdminDashboard.test.tsx`, `PlatformAdminDashboard.tsx`.
- Overview/router: `PlatformOverviewView.tsx`.
- Product Owner: `ProductOwnerDashboard.test.tsx`, `ProductOwnerDashboard.tsx`.

### New findings

**FE-PLATFORM-006 — Medium — platform tenant filters and legacy overview counts do not load all tenants**

- **Files:** `AuditLogView.tsx`, `PlatformOverviewView.tsx`.
- **Evidence:** AuditLogView requests tenants with `getTenants(0, 100)` once and does not expose pagination for the filter dropdown. The legacy overview calls `getTenants()` with the service default page size of 50 and uses the returned array length as the total tenant count.
- **Impact:** Platforms with more than 100 tenants cannot filter audit events by tenants beyond the first page. The legacy overview can undercount tenants and active/trial totals because it treats the first page as the complete directory.
- **Recommendation:** Use the same cursor/page-aware tenant loader already used by ProductOwnerDashboard and PlatformAdminDashboard. For the audit filter, use server-side tenant search/pagination rather than loading a fixed first page.
- **Status:** Open; report-only.

**FE-PLATFORM-007 — High — DPO dashboard treats failed data-protection requests as an empty queue**

- **File:** `DataProtectionOfficerDashboard.tsx`.
- **Evidence:** Each of the three requests (exports, deletions and retention changes) catches its own error and substitutes `{data: []}`. The outer catch therefore does not see these failures and the dashboard clears its error state while showing zero pending requests.
- **Impact:** A network/permission/server failure for one request category can make the DPO dashboard say “All clear” even though the queue was not successfully read. This can cause statutory requests to be missed.
- **Recommendation:** Preserve independent loading/success/error states for each queue. Never convert a failed queue request into an empty successful list. Show a visible warning that the total is incomplete and link to retry the failed category.
- **Status:** Open; high-priority compliance remediation.

**FE-PLATFORM-008 — Medium — Billing Manager dashboard displays generated sparkline values as financial trends**

- **File:** `BillingManagerDashboard.tsx`.
- **Evidence:** The KPI tile uses `getDeterministicSeries(title, currentValue)` to generate sparkline values. The dashboard fetches only current invoice counts and current-month revenue/renewal metrics; it does not fetch historical series for those tiles. The sparkline is labelled as a trend/financial telemetry.
- **Impact:** Users can interpret a synthetic deterministic curve as a real financial trend, even though the chart is not backed by historical data.
- **Recommendation:** Remove the sparkline until a real historical series is available, or fetch and display actual dated values from the revenue report. Label any placeholder as illustrative rather than telemetry.
- **Status:** Open; report-only.

**FE-PLATFORM-009 — Medium — Platform Admin dashboard does not check whether the backup system is connected before reporting backup alerts**

- **File:** `PlatformAdminDashboard.tsx`.
- **Evidence:** The backup API response includes `wiredToRealBackupSystem`, and the standalone BackupStatusView explicitly warns when it is false. PlatformAdminDashboard casts the response to a type containing only `tenants` and counts `stale === true` without checking the connection flag.
- **Impact:** If the backup integration is not wired but returns placeholder tenant rows with `stale=false`, the dashboard can show zero backup alerts and present that as an operational metric.
- **Recommendation:** Include `wiredToRealBackupSystem` in the response type and render “Not measured” whenever it is false. Only show a zero alert count when the live backup source is connected and the status data is complete.
- **Status:** Open; report-only.

**FE-PLATFORM-011 — Medium — Platform Admin dashboard assigns incorrect meanings to tenant lifecycle states**

- **File:** `PlatformAdminDashboard.tsx`.
- **Evidence:** The “Tenants pending activation” tile counts tenants in `TRIAL`, while “Failed setups” counts every tenant in `CREATED`. ProductOwnerDashboard distinguishes `CREATED` as “Setup not finished” and calls the provisioning endpoint to identify which created tenants actually failed. It treats `TRIAL` as an active trial with an end date.
- **Impact:** The Platform Admin dashboard can label trial tenants as pending activation and every not-yet-finished tenant as a failed setup, even if its provisioning state is still in progress. The KPI labels therefore misrepresent operational state.
- **Recommendation:** Align lifecycle semantics with the tenant state/provisioning contract. Count CREATED tenants as pending setup; count failed setups only when the provisioning status is FAILED; treat TRIAL as a live trial and show its expiry separately.
- **Status:** Open; report-only.

**FE-PLATFORM-013 — Medium — Product Owner dashboard performs an unbounded parallel provisioning lookup for every CREATED tenant**

- **File:** `ProductOwnerDashboard.tsx`.
- **Evidence:** After loading all tenants, the dashboard filters every `CREATED` tenant and executes `Promise.all(created.map(getProvisioning))`. There is no concurrency limit or batch endpoint.
- **Impact:** A large platform with many incomplete tenant setups can issue hundreds or thousands of simultaneous provisioning requests on initial load and every refresh, increasing API/database load and risking rate limits/timeouts.
- **Recommendation:** Add a server-side aggregate endpoint returning failed setup tenant IDs/statuses, or batch the lookups with bounded concurrency and pagination. Only fetch provisioning details for the small set actually displayed in the attention list.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `ProductOwnerDashboard` has a robust per-source `useSource` hook that keeps old successful data while refreshing and ignores responses after cleanup. Its tenant loader correctly pages through all tenant records.
- The Product Owner dashboard uses actual `monthlyRevenue` values for its six-month chart and labels missing metrics as “Not measured yet”. This is a better data-integrity pattern than the synthetic Billing Manager sparkline.
- `ProductOwnerDashboard` fetches recent audit activity with a six-item limit and filters denied attempts server-side. Its attention list separates actions for the current role from items waiting on the DPO.
- `PlatformAdminDashboard` correctly pages through tenants in batches of 200. Its support ticket count uses an unpaginated list helper; verify that endpoint returns the full set or add a server-side count.
- `BillingManagerDashboard` calls the full invoice list and overdue invoice list to calculate counts. Confirm these endpoints return complete datasets; if they are paginated, the KPI counts must use server-side aggregates or cursor traversal.
- `DataProtectionOfficerDashboard` uses a single loading/error state for three independent queues. Even after fixing the silent-empty behaviour, per-queue state will allow partial availability and more precise retry feedback.
- `AuditLogView.tsx` uses server-side pagination for audit events and an active flag for the event-list request. The tenant list is limited to 100 and the actor lookup does not guard out-of-order tenant-filter changes.
- `AuditLogView.tsx` fetches the full actor-name directory once for table labels and separately fetches actor choices when the draft tenant filter changes. Confirm the actor endpoint is scoped appropriately and does not expose users outside the platform audit audience.
- The audit detail drawer renders the full event payload as JSON. Confirm the server redacts credentials, secrets, tokens and unnecessary personal data before storing/returning payloads.
- `BackupStatusView.tsx` and `UsageCountsView.tsx` use active flags to prevent updates after unmount and display “Not measured”/not-connected states honestly. Reuse these patterns in role dashboards.
- The Platform Admin test currently asserts that CREATED tenants count as failed setups and TRIAL tenants count as pending activation. Update these tests with the correct provisioning-state semantics when FE-PLATFORM-011 is remediated.
- The DPO dashboard tests cover empty and pending queues only. Add a test for each queue endpoint failing independently and assert the dashboard never displays “All clear” while a queue is unreadable.
- The Billing Manager tests assert counts and revenue values but do not validate that sparkline data comes from a real historical series.
- The Product Owner tests cover role-based access, per-block retry, attention ordering, setup failures, trial expiry, revenue history and audit filtering. They do not stress-test a large number of CREATED tenants or verify bounded provisioning concurrency.

### Progress and verification

- [x] Sixteen platform observability/dashboard files fully fetched and inspected.
- [x] Six new findings recorded: FE-PLATFORM-006, FE-PLATFORM-007, FE-PLATFORM-008, FE-PLATFORM-009, FE-PLATFORM-011 and FE-PLATFORM-013.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for partial DPO failures, real backup wiring state, tenant lifecycle semantics, historical sparkline data and bounded provisioning concurrency.
- [ ] Continue plan management, roles, security, support, tenants and platform users.

**Last file finished:** `app/src/features/platform/components/overview/ProductOwnerDashboard.tsx`  
**Next file:** `app/src/features/platform/components/plans/CommercialCatalogModal.tsx`  
**Unique inventory progress:** 490 / 746 files (65.68%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 108 — Platform commercial plans, catalog and customer quote workflows (PLATFORM-PLANS-01)

### Files reviewed
Four files were fetched and inspected in full on `sprint-3-development`:

- `plans/CommercialCatalogModal.tsx`
- `plans/CreatePlanModal.tsx` (924 lines)
- `plans/PlansView.tsx` (1,359 lines)
- `plans/plainError.ts`

### New findings

**FE-PLATFORM-014 — Medium — plan allocation counts use only the first 50 tenants**

- **File:** `PlansView.tsx`.
- **Evidence:** `loadPlans` calls `platformTenantService.getTenants()` with the default first-page size and stores only `items`. Each plan card calculates allocation count by filtering this array.
- **Impact:** If the platform has more than 50 tenants, the displayed allocation count under-reports tenants assigned to a plan.
- **Recommendation:** Use cursor/page traversal or a server-side plan allocation count endpoint. Avoid using a first-page tenant list as the denominator for platform-wide plan metrics.
- **Status:** Open; report-only.

**FE-PLATFORM-015 — High — clearing all package items or all selected modules does not persist the empty state**

- **Files:** `PlansView.tsx`, `CreatePlanModal.tsx`.
- **Evidence:** `submitCreatePlan` calls `replacePlanComponents` only when `planComponents.length > 0`. If an administrator removes every package item from an existing plan, the empty array is not sent and the server retains the old package items. Similarly, the features PUT is sent only when `selectedModules.length > 0`; clearing all modules skips the request, leaving previously enabled modules unchanged.
- **Impact:** The editor can show no package items/modules after save while the stored plan still contains the previous items/modules. Administrators cannot reliably remove all package items or disable all plan modules.
- **Recommendation:** Distinguish “not loaded/not edited” from an intentional empty array. Always send an explicit replacement payload after the user edits a collection, including `[]` when the intended state is empty. Add regression tests for removing the final package item and clearing the final module.
- **Status:** Open; high-priority plan configuration integrity.

**FE-PLATFORM-016 — Medium — plan builder can silently ignore package-item persistence when the catalog/component API returns 404**

- **File:** `PlansView.tsx`.
- **Evidence:** The plan builder treats a 404 from `getCommercialCatalog` or `getPlanComponents` as an empty list. During save, a 404 from `replacePlanComponents` is also swallowed as non-blocking, after which the UI reports “Plan created/updated successfully.” The component editor can fall back to synthetic `mod-...` catalog IDs when the catalog is empty.
- **Impact:** An administrator can configure package items in the UI, save a plan, and receive a success message even though the package items were not persisted. Synthetic fallback catalog IDs may also be submitted when the real catalog is unavailable.
- **Recommendation:** Do not treat package-item API absence as successful persistence. Disable package-item editing/save until the real catalog is available, or explicitly label the mode as unsupported. If plan save succeeds but package items fail, show a partial-success warning and retain the draft for retry.
- **Status:** Open; report-only.

**FE-PLATFORM-017 — Medium — selected module updates are silently skipped when the feature list is empty or the endpoint fails**

- **File:** `PlansView.tsx`.
- **Evidence:** The feature update PUT is conditional on `createDraft.selectedModules.length > 0`. An intentionally empty module selection does not send a payload to turn all modules off. The PUT catch is also swallowed, so a failed entitlement update does not prevent the page from showing the overall plan save as successful.
- **Impact:** The plan's visible module selection can differ from its persisted entitlements, and the user receives no warning when the feature update fails.
- **Recommendation:** Send an explicit full feature-state replacement (including all false values) after a deliberate module edit. Treat feature update failure as a partial-save result with a clear warning and a retry action.
- **Status:** Open; report-only.

**FE-BILLING-005 — High — local customer quote fallback uses simplified pricing that does not represent combo/custom/per-module plan rules**

- **File:** `PlansView.tsx`.
- **Evidence:** When the quote API returns 404, `computeLocalCustomerQuote` calculates a quote from `PlanItem` fields. It treats COMBO and CUSTOM as flat pricing, calculates PER_MODULE using only the number of requested modules and base price, and does not use the commercial catalog or saved plan components. It also selects a “best fit” plan based on this simplified total.
- **Impact:** The fallback can recommend a plan or quote a total that differs from the actual commercial package, especially for combo/custom plans and plans with priced capacity/service components. The result is shareable with a customer and can be mistaken for an authoritative quote.
- **Recommendation:** Do not generate a customer-facing quote from an incomplete local pricing model. Show “Quote service unavailable” and retry, or implement the complete pricing engine locally from the same versioned catalog/component rules and clearly mark the result as provisional.
- **Status:** Open; high-priority commercial pricing correctness.

**FE-BILLING-006 — Medium — shared plan-comparison estimate has line-item totals that do not reconcile to the displayed total**

- **File:** `PlansView.tsx`.
- **Evidence:** `shareQuoteComparison` creates line items for every plan in the comparison, but sets subtotal/discount/total using only the recommended plan. The sum of the displayed plan line items therefore does not equal the summary total.
- **Impact:** The exported comparison document can show several plan prices as billable line items but a single recommended-plan total, creating a misleading financial document.
- **Recommendation:** Render comparison options as separate plan sections/cards with their own totals, not as additive invoice line items. Alternatively, include only the recommended plan's line items in the estimate and attach the other plans as a clearly labelled comparison table.
- **Status:** Open; report-only.

**FE-BILLING-007 — High — flat/combo/custom plan live estimate multiplies the base price by the number of months**

- **File:** `CreatePlanModal.tsx`.
- **Evidence:** The live estimate formula for non-PER_STUDENT_YEAR and non-PER_MODULE pricing is `priceAmount * billingCycleMonths`. The same component labels FLAT pricing as “/ year flat fee”, so a 12-month cycle multiplies an annual flat price by 12 instead of scaling by `billingCycleMonths / 12` or using the plan's defined billing interval.
- **Impact:** The live estimate can be overstated by a factor of 12 for annual flat pricing and by other multiples for multi-month terms. Administrators may configure or communicate incorrect plan prices.
- **Recommendation:** Use one shared pricing calculation function based on `pricingType`, `billingCycleMonths` and the plan's billing interval. Keep the modal preview, customer quote endpoint and saved plan calculation aligned; add tests for 1, 3, 6, 12 and 24-month flat/combo/custom terms.
- **Status:** Open; high-priority pricing correctness.

### Additional observations and validation candidates

- `PlansView` generates a share estimate currency symbol as ₹ for INR and $ for every other currency code. This needs to be corrected with FE-BILLING-001's currency-aware handling for USD, EUR, GBP and any future supported currencies.
- The plan builder opens the modal before its asynchronous plan-component lookup completes. The current empty-array persistence guard prevents clearing existing components by accident, but the UI can still briefly show an empty package list for an existing plan. Add an explicit component-loading state and disable save until the edit data has loaded.
- `CreatePlanModal` uses a static `AVAILABLE_SYSTEM_MODULES` list while the customer quote workspace uses the commercial catalog. Confirm the static list is kept in sync with actual entitlement codes; ideally use one server-backed source for selectable modules.
- `CreatePlanModal`'s live estimate is a client-side preview and does not show tax. The actual quote endpoint returns tax separately. Label the estimate as pre-tax and show tax only when supplied by the authoritative pricing engine.
- `CommercialCatalogModal` locks identity fields on edit and uses rowVersion for update. It allows category-specific pricing bases and clamps quantity/interval values. Backend validation must still enforce category/basis compatibility, module-code uniqueness, row-version conflicts and whether catalog items are referenced by active plans.
- `plainError.ts` maps technical/network/HTTP errors into short user-facing messages and handles 400/401/403/404/409/412/5xx. Its message classifier should be tested against structured field-validation errors so useful user-facing details are not replaced unnecessarily.
- `PlansView` loads plans and tenants together; a tenant lookup failure currently fails the entire plans list even though plan data may have loaded. Consider separate source states so pricing administration can remain available when tenant allocation counts fail.
- The plan builder's package-component API and feature-entitlement API are separate mutations from the base plan create/update. Use a server-side transactional command or explicit partial-save status so users can tell which parts persisted.

### Progress and verification

- [x] Four plan/catalog files fully fetched and inspected.
- [x] Seven new findings recorded: FE-PLATFORM-014, FE-PLATFORM-015, FE-PLATFORM-016, FE-PLATFORM-017, FE-BILLING-005, FE-BILLING-006 and FE-BILLING-007.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add pricing regression tests for flat terms, combo/custom plans, local quote fallback and comparison estimate reconciliation.
- [ ] Add persistence tests for clearing all package items/modules and catalog endpoint failure.
- [ ] Continue platform detail pages, user/role administration and tenant operations.

**Last file finished:** `app/src/features/platform/components/plans/plainError.ts`  
**Next file:** `app/src/features/platform/pages/PlatformDetailPages.tsx`  
**Unique inventory progress:** 494 / 746 files (66.22%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 109 — Platform detail routes and page registry (PLATFORM-PAGES-01)

### Files reviewed
Four files were fetched and inspected in full on `sprint-3-development`:

- `platform/pages/PlatformDetailPages.tsx`
- `platform/pages/PlatformPages.test.tsx`
- `platform/pages/PlatformPages.tsx`
- `platform/pages/PlatformRoles.test.tsx`

### New findings

**FE-PLATFORM-018 — Medium — tenant detail route searches only the first 200 tenants**

- **File:** `PlatformDetailPages.tsx`.
- **Evidence:** `TenantDetailBody.load` calls `platformTenantService.getTenants(0, 200)` and then finds the requested tenant ID within that page. It does not call a tenant-by-ID endpoint or continue pagination.
- **Impact:** A valid tenant whose record is beyond the first 200 can show “Institution not found” even though it exists and is accessible.
- **Recommendation:** Use a tenant-by-ID detail endpoint. If one is not available, page through the tenant list or provide a server-side lookup by ID; do not treat a first-page miss as a deleted tenant.
- **Status:** Open; report-only.

**FE-PLATFORM-019 — High — tenant detail and first-admin requests can overwrite state after the route changes to another tenant**

- **File:** `PlatformDetailPages.tsx`.
- **Evidence:** `TenantDetailBody.load` starts the first-admin request and then fetches tenant, provisioning and usage data. None of these requests is keyed to the current tenant ID or guarded against a stale response. The effect reruns when `tenantId` changes, but an earlier response can still update `admin`, `tenant`, `setup` or `usage` after the new route is active. The nested provisioning/usage requests also write state without checking the tenant ID.
- **Impact:** The detail page can display an administrator, setup steps or usage from the previous tenant under the current tenant route. This is a cross-tenant data presentation risk.
- **Recommendation:** Use an AbortController or active request key for every tenant-scoped request. Clear tenant-specific state immediately on tenant ID change and apply responses only when their captured tenant ID still matches the route.
- **Status:** Open; high-priority tenant data isolation remediation.

**FE-SECURITY-006 — High — PlatformUserDetailPage fails open when the platform permission checker is unavailable**

- **File:** `PlatformDetailPages.tsx`.
- **Evidence:** `canManage` is computed as `access.can?.("PLATFORM_USER_MANAGE") ?? true`. If the permission checker is undefined or unavailable, the fallback is `true`, so role change, deactivate/reactivate, unlock, password reset and MFA reset controls are rendered.
- **Impact:** A missing permission API on the client results in management controls being shown rather than hidden. The backend must still reject unauthorized requests, but the frontend's default is unsafe and can mislead operators.
- **Recommendation:** Default to false when the permission checker is unavailable. Render a loading/permission-unavailable state until permissions are resolved, and keep backend authorization authoritative.
- **Status:** Open; high-priority authorization UI remediation.

### Additional observations and validation candidates

- `BrandingAndFeatures` uses an active flag for tenant branding and module lookups and revokes a created logo object URL on cleanup. If the logo blob request resolves after cleanup, it creates an object URL after the cleanup already ran; add a post-response active check that revokes the newly created URL when inactive.
- `PlatformUserDetailPage.load` fetches the platform user list and finds the requested user ID rather than using a direct detail endpoint. Confirm the service returns the complete list; if it is paginated, use a direct user detail route or pagination.
- `PlatformUserDetailPage` loads role options once on mount and does not guard a stale role response after unmount. The page is platform-scoped, but it should follow the same active-request pattern as tenant details.
- `PlatformUserDetailPage` performs status, role, password, unlock and MFA actions from a single detail view. Verify that every action requires the correct server-side platform permission, reason where required, session revocation and audit entry.
- `TenantDetailBody` displays first-admin email/mobile and last four national-ID digits and exposes a one-time temporary password through `PendingCredentials`. Verify field-level permission checks and that the password endpoint is audited and returns the credential only once.
- `TenantDetailBody` loads setup progress and monthly usage as separate requests after the tenant list lookup. Consider a dedicated tenant detail endpoint that returns the required panel data and supports field-level redaction.
- `PlatformPages.tsx` is a clean re-export barrel for the platform views and backward-compatible design-system primitives; no new defect was identified.
- `PlatformPages.test.tsx` is a large integration-style page suite for tenant, invoice, audit, support, backup, usage and integration screens. `PlatformRoles.test.tsx` covers custom role creation, template copying, sensitive action locks, step-in, take-back and template editing. Neither suite covers the tenant detail request race or permission-checker fallback.
- The platform user detail page uses `ConfirmDialog` for status/unlock/password actions and a reasoned MFA reset dialog. Ensure status deactivation also revokes active sessions server-side and the UI refreshes user status after the action.
- `day()` formats timestamps with local timezone conversion. If backend fields are date-only values, use a date-only parser to avoid timezone shifts in non-India deployments.

### Progress and verification

- [x] Four platform detail/page registry/test files fully fetched and inspected.
- [x] Three new findings recorded: FE-PLATFORM-018, FE-PLATFORM-019 and FE-SECURITY-006.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for tenants beyond page 200, tenant route changes during pending requests and missing permission-checker behaviour.
- [ ] Continue platform role/permission management and support access.

**Last file finished:** `app/src/features/platform/pages/PlatformRoles.test.tsx`  
**Next file:** `app/src/features/platform/components/roles/PermissionPicker.test.tsx`  
**Unique inventory progress:** 498 / 746 files (66.76%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 110 — Platform roles, security policy and support access (PLATFORM-ROLE-SECURITY-01)

### Files reviewed
Fourteen files were fetched and inspected in full on `sprint-3-development`:

- Roles: `PermissionPicker.test.tsx`, `PermissionPicker.tsx`, `RoleEditorModal.test.tsx`, `RoleEditorModal.tsx`, `RolesView.tsx`, `StepInModal.test.tsx`, `StepInModal.tsx`, `TemplatesView.tsx`.
- Security: `SecurityPolicyView.test.tsx`, `SecurityPolicyView.tsx`.
- Support: `SupportAccessView.tsx`, `TicketsView.test.tsx`, `TicketsView.tsx`, `supportSessionAddress.ts`.

### New findings

**FE-PLATFORM-020 — Medium — role/template editors can retain permissions that are locked for the selected base role**

- **Files:** `RoleEditorModal.tsx`, `TemplatesView.tsx`, `PermissionPicker.tsx`.
- **Evidence:** Selecting a role template copies every `template.actionCodes` entry into `selected` without filtering through `baseLimitReason`. The PermissionPicker disables a locked action but does not remove it from the selected map. Saving serializes `Object.entries(selected)` / `Object.keys(selected)`, so locked action codes remain in the payload. Editing an existing template also initializes selected from all stored action codes and saves all of them.
- **Impact:** A legacy/inconsistent template can carry a permission that the selected base role cannot grant. The UI shows it as locked but still submits it, relying on backend rejection/normalization and making the visible selection differ from the effective payload.
- **Recommendation:** Normalize selected permissions against the selected base and current action catalog on load, template selection and save. Remove or explicitly surface invalid legacy codes before allowing persistence. Keep server-side base-role restrictions authoritative.
- **Status:** Open; report-only.

**FE-SECURITY-007 — High — security policy form displays special-character/digit requirements as enabled regardless of the stored values**

- **File:** `SecurityPolicyView.tsx`.
- **Evidence:** `loadPolicy` stores `pol.requireSpecialChar` and `pol.requireDigit` in state. The corresponding checkboxes render `checked={true}` unconditionally and are disabled, while `handleSavePolicy` submits the stored state values.
- **Impact:** If the server returns either requirement as false, the UI displays it as true but submits false on the next policy save. An operator can therefore unknowingly preserve or reapply a weaker password baseline while the screen claims the requirement is always on.
- **Recommendation:** If these controls are mandatory, force the loaded/submitted state to true and validate the server response against that invariant. Otherwise render the actual stored values and provide an explicit, permission-gated control. Never display a hard-coded checked state while submitting a different state value.
- **Status:** Open; high-priority security policy correctness.

**FE-SECURITY-008 — High — support-session handoff opens a tenant tab without severing window.opener**

- **Files:** `TicketsView.tsx`, `SupportAccessView.tsx`.
- **Evidence:** Both handlers call `window.open("about:blank", "_blank")` and later navigate the returned window to the tenant support-session URL. Neither sets `opened.opener = null` before navigation nor uses an equivalent safe handoff.
- **Impact:** The tenant page is opened with an opener relationship to the platform console. A compromised or malicious tenant-origin page can potentially navigate the opener window (reverse-tabnabbing), putting the privileged platform console at risk.
- **Recommendation:** Open the blank tab with a safe noopener strategy supported by the browser flow, or set `opened.opener = null` immediately before navigation and verify the new tab can still receive the URL. Add a test that the opener relationship is severed before the tenant page loads.
- **Status:** Open; high-priority security remediation.

**FE-SECURITY-009 — Medium — security policy realm preview remains usable after the policy values change**

- **File:** `SecurityPolicyView.tsx`.
- **Evidence:** `handlePreviewRealmSync` stores a preview snapshot. Editing password/session/backup policy fields or saving a new policy does not clear `realmPreview`. The “Apply to Previewed Realms” button remains available and sends the old preview ID.
- **Impact:** An operator can change the visible policy form after previewing and then apply the previous snapshot while believing the currently displayed values are being synchronized.
- **Recommendation:** Bind the preview to a hash/version of the policy settings and clear it whenever any policy field changes or a new policy is saved. Require a fresh preview matching the current policy before enabling Apply.
- **Status:** Open; report-only.

**FE-SECURITY-010 — Medium — realm sync is reported as successful even when some realms failed**

- **File:** `SecurityPolicyView.tsx`.
- **Evidence:** `handleApplyRealmSync` always sets the success message “Security rules applied. See the results below.” after the run resolves. It does not inspect `run.results` for failed realms before setting the success notice. The UI later displays a failed count and warning, but the global success notice remains.
- **Impact:** The page simultaneously tells the operator the policy was applied and that some realms failed, creating an ambiguous operational status for a security baseline rollout.
- **Recommendation:** Derive the message from the returned run. Use full success only when all targeted realms applied; otherwise show a partial-failure warning with applied/failed counts and the failed realm names.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `PermissionPicker` correctly locks action codes with a server-provided `lockedReason` or `baseLimitReason` and shows a sensitive badge. It only renders actions present in the catalog; selected deprecated/unknown action codes are not visible in the picker but may remain in the selected map and be resubmitted. Add an explicit invalid-permission list or remove unknown codes before save.
- `RoleEditorModal` supports draft creation followed by activation. If activation fails after creation, it retains the created role ID and offers a retry activation action, which avoids creating another role. Preserve this two-step recovery flow.
- `RoleEditorModal` changes take effect immediately for all role holders. Consider an explicit confirmation when the permission diff includes sensitive actions or removes a critical action from an active role.
- `RolesView` confirms destructive archive/take-back actions and refreshes platform permissions after role changes. Its main loader uses Promise.all for roles/templates/catalog/step-ins, so one endpoint failure hides all four panels; partial source states could improve availability.
- `TemplatesView` clearly states that template edits affect future roles only. Locked templates are read-only and standard templates can be reset; backend must enforce locked-template immutability and role-template versioning.
- `StepInModal` requires a reason of at least five characters and tells the operator that the 30-minute step-in is recorded and immutable. Backend must enforce expiry, allowed action scope and append-only audit history.
- `SecurityPolicyView` separates policy, incident and realm-sync errors, and its tests cover policy-load failure, successful form rendering, failed realm results returned from policy save, and incident submission failure. It does not cover false/true stored special-character/digit flags, preview invalidation or partial failure from the apply endpoint.
- `SecurityPolicyView` policy inputs have client minimums for password length, failed login count, lockout, idle timeout and backup retention. Confirm matching server validation and reject invalid values independently of the browser.
- `TicketsView` uses a detail-ticket cancellation flag for comment history and requires non-empty replies, resolution/closing notes and escalation notes. The ticket list and active-grant loader itself has no request identity; overlapping refreshes can overwrite each other.
- `TicketsView` only shows “Assume Session” and “End access” when an active grant exists and the operator has SUPPORT_ACCESS_USE. The backend must still verify ticket/tenant binding, grant expiry, read-only scope, user identity and withdrawal.
- `supportSessionAddress.ts` keeps the support token in the URL fragment rather than the query string, so the fragment is not sent as part of the HTTP request. The tenant support page must still validate token expiry, ticket number, platform origin and one-time use before exchanging it.
- `TicketsView` and `SupportAccessView` store the expected tenant origin in sessionStorage and validate the origin/type of the postMessage before ending a support session. Keep the origin comparison exact; do not replace it with substring matching.
- `SupportAccessView` loads grants and ticket details with Promise.all and has no request cancellation. If the view unmounts while loading, it may update state after unmount; add an active flag or AbortController.
- The support ticket workflow should be tested end-to-end for request → tenant grant → assume → read-only session → expiry/withdrawal → session end message, including a malicious/invalid origin and popup-blocked browser.

### Progress and verification

- [x] Fourteen platform role/security/support files fully fetched and inspected.
- [x] Five new findings recorded: FE-PLATFORM-020, FE-SECURITY-007, FE-SECURITY-008, FE-SECURITY-009 and FE-SECURITY-010.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for invalid template action codes, stored security boolean mismatch, preview invalidation, partial realm-sync outcomes and opener isolation.
- [ ] Continue platform tenant lifecycle, branding, credentials and settings components.

**Last file finished:** `app/src/features/platform/components/support/supportSessionAddress.ts`  
**Next file:** `app/src/features/platform/components/tenants/ActivateTenantModal.test.tsx`  
**Unique inventory progress:** 512 / 746 files (68.63%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 111 — Platform tenant creation, lifecycle and compliance controls (PLATFORM-TENANTS-01)

### Files reviewed
Nineteen files were fetched and inspected in full on `sprint-3-development`:

- Activation: `ActivateTenantModal.test.tsx`, `ActivateTenantModal.tsx`.
- Creation: `CreateTenantModal.test.tsx`, `CreateTenantModal.tsx`.
- Branding/credentials: `TenantBrandingModal.test.tsx`, `TenantBrandingModal.tsx`, `TenantCredentialsNotice.tsx`.
- Compliance: `TenantDataProtectionModal.test.tsx`, `TenantDataProtectionModal.tsx`.
- Lifecycle: `TenantLifecycleModals.tsx`.
- Settings: `TenantSettingsModal.test.tsx`, `TenantSettingsModal.tsx`.
- Provisioning: `TenantSetupModal.test.tsx`, `TenantSetupModal.tsx`.
- Usage: `TenantUsageModal.test.tsx`, `TenantUsageModal.tsx`.
- Directory/address: `TenantsView.tsx`, `tenantAddress.test.ts`, `tenantAddress.ts`.

### New findings

**FE-PLATFORM-021 — High — tenant type changes can retain an incompatible plan**

- **File:** `CreateTenantModal.tsx`.
- **Evidence:** `planForType` matches plan names by substring. When no college/university match exists, it returns undefined; the tenant-type change handler then uses `match?.planId ?? draft.planId`, retaining the previous type's plan. For schools, the fallback is the first non-Enterprise plan, which can still be a college/university plan. The plan dropdown itself lists all plans without filtering by tenant type.
- **Impact:** The create form can submit a tenant type and a plan intended for another institution type. This can create incorrect entitlement/pricing configuration or rely on backend rejection.
- **Recommendation:** Use explicit plan eligibility metadata (supported tenant types) rather than plan-name substring matching. Clear the selected plan when the new type has no compatible plan and disable submission until a compatible plan is selected. Filter the plan dropdown to eligible plans.
- **Status:** Open; high-priority tenant/plan integrity.

**FE-PLATFORM-022 — Medium — tenant retention and operational limits have incomplete client-side numeric/reason validation**

- **Files:** `CreateTenantModal.tsx`, `TenantSettingsModal.tsx`, `TenantDataProtectionModal.tsx`.
- **Evidence:** Tenant creation's retention months and backup retention days inputs have no `min`/`max` attributes despite the displayed 1–240 and 7–3650 ranges. Tenant settings' user/storage/SMS/API limit fields have no non-negative minimums. The retention-change reason uses HTML `required` but the submit handler does not trim/validate it, so whitespace-only text can be sent.
- **Impact:** The UI can submit negative/out-of-range limits or meaningless retention reasons, producing avoidable backend errors and weakening audit quality if the server accepts blank-like text.
- **Recommendation:** Add numeric min/max constraints matching server rules and validate finite integers before submission. Trim and require a meaningful retention-change reason. Keep the same validation in the backend.
- **Status:** Open; report-only.

**FE-PLATFORM-023 — Medium — TenantSetupModal can show setup status from the previous tenant after its tenant prop changes**

- **File:** `TenantSetupModal.tsx`.
- **Evidence:** The load effect reruns when `tenantId` changes, but the loader has no active flag/request identity, does not clear the old `status` and does not set `loading=true` for the new tenant. An earlier request can still update status after a later tenant has been selected.
- **Impact:** The modal title can show tenant B while the steps/retryability belong to tenant A. Retrying then uses tenant B's ID with stale readiness/status context.
- **Recommendation:** Reset status/errors/retention draft and set loading at the start of each tenant-scoped load. Ignore stale responses by tenant ID or abort the prior request. Only enable Retry when the displayed status belongs to the current tenant.
- **Status:** Open; report-only.

**FE-PLATFORM-024 — Medium — TenantUsageModal can render a previous tenant's usage under the newly selected tenant**

- **File:** `TenantUsageModal.tsx`.
- **Evidence:** The component prevents duplicate fetches for the same tenant using `requestedTenantIdRef`, but `fetchUsage` has no request identity or cancellation. It does not clear `usageList` when the tenant changes. A slower old request can overwrite the new tenant's usage list, and old rows remain visible while the new request is loading.
- **Impact:** Resource usage records can be shown under the wrong tenant name, creating a cross-tenant data presentation risk.
- **Recommendation:** Key usage state by tenant ID, clear it immediately on tenant change, and apply results only if the captured tenant ID still matches. Add cancellation or request-version protection.
- **Status:** Open; report-only.

**FE-PLATFORM-025 — High — TenantDataProtectionModal retains tenant-specific request state and accepts stale responses across tenant changes**

- **File:** `TenantDataProtectionModal.tsx`.
- **Evidence:** The tab loader starts exports, retention-policy or deletion-request requests when `tenantId`/tab changes, but has no active flag or request identity. Existing arrays, `confirmTarget`, waiver reason, retention draft and active tab are not reset when the tenant changes. The deletion request list is fetched globally and filtered by tenant in the browser.
- **Impact:** A modal can show one tenant's export/retention/deletion rows while titled for another tenant. A stale `confirmTarget` can remain actionable after the tenant changes, and the browser receives deletion-request records for other tenants even though the modal displays one tenant.
- **Recommendation:** Reset all tenant-specific data/drafts/confirmation state when tenant ID changes. Guard every response by tenant ID. Prefer a server-side tenant-scoped deletion-request endpoint instead of fetching the global list and filtering client-side.
- **Status:** Open; high-priority compliance data isolation.

**FE-PLATFORM-026 — Medium — TenantsView loads only the first 50 tenants despite describing the register as the full directory**

- **File:** `TenantsView.tsx`.
- **Evidence:** `loadTenants` calls `platformTenantService.getTenants()` with the default page size of 50, maps only `data.items` and never requests subsequent pages. Search, status counts and row actions all operate on this first page.
- **Impact:** Tenants beyond the first page cannot be found, filtered, activated, suspended, archived or opened from the main register.
- **Recommendation:** Implement cursor/page traversal or server-side search and filtering. Display totalElements and page state instead of labelling the first page as the complete tenant register.
- **Status:** Open; high-priority operational completeness.

**FE-PLATFORM-027 — Medium — archive reason can be whitespace-only and is then submitted as undefined**

- **File:** `TenantsView.tsx`, used by `TenantLifecycleModals.tsx`.
- **Evidence:** The archive modal marks the reason field required, but `handleConfirmArchive` sends `archiveReason.trim() || undefined` without rejecting an empty trimmed value. A value consisting only of spaces passes the browser's required check and is sent as no reason. The suspension handler explicitly validates the trimmed reason; archive does not.
- **Impact:** A tenant can be archived without a meaningful audit reason, despite the required field label.
- **Recommendation:** Apply the same trimmed non-empty validation used by suspension before enabling/processing archive. Enforce the requirement on the server as well.
- **Status:** Open; report-only.

**FE-PLATFORM-028 — High — TenantSettings can be saved with stale settings/plan limits after the current tenant settings request fails**

- **File:** `TenantsView.tsx`, `TenantSettingsModal.tsx`.
- **Evidence:** `handleOpenSettings` sets the selected tenant and opens the modal but does not clear `settingsDraft` or `settingsPlan` before fetching the new tenant's settings. If the request fails, it only sets `settingsError`; the previous tenant's draft/plan remains and the Save button is not disabled by the error. If there was no prior plan, `plan=null` causes the modal's `blocked` calculation to skip plan-limit restrictions.
- **Impact:** A user can save settings copied from another tenant or change limits beyond the plan when the authoritative plan limits failed to load. This is a fail-open control on tenant configuration.
- **Recommendation:** Clear settings/plan state before each tenant load and disable Save unless the current tenant's settings and plan limits have loaded successfully. Guard the response by tenant ID. Never treat missing plan data as permission to exceed plan limits.
- **Status:** Open; high-priority tenant settings integrity.

**FE-PLATFORM-030 — Medium — TenantsView reports one open gate for every trial tenant without reading actual readiness**

- **File:** `TenantsView.tsx`.
- **Evidence:** The tenant mapper assigns `gates: t.state === "TRIAL" ? 1 : 0`. The table then renders this value as the number of open gates, but the actual activation-readiness endpoint is fetched only when an operator opens the activation modal.
- **Impact:** Every trial tenant is shown as having exactly one pending gate, regardless of the actual statutory/payment/setup blockers. The table's “Open gates” value is not a real readiness count.
- **Recommendation:** Populate gate count from an authoritative readiness summary endpoint or label the column as “Trial status” rather than a gate count. Do not synthesize a readiness metric from tenant state.
- **Status:** Open; report-only.

**FE-PLATFORM-031 — Low — TenantsView labels tenant creation date as “Last updated”**

- **File:** `TenantsView.tsx`.
- **Evidence:** The tenant row's `updated` display value is derived from `t.createdAt`, while the table header says “Last updated”. The `TenantItem` contract currently exposes `createdAt` but not an updated timestamp.
- **Impact:** Operators can mistake the tenant creation date for the last time the tenant record changed, which is misleading when tracking recent lifecycle/configuration changes.
- **Recommendation:** Rename the column to “Created” if creation time is the only available value, or expose/use an authoritative `updatedAt` field from the backend.
- **Status:** Open; low-priority UI/data label correction.

### Existing finding refinement

- **FE-PLATFORM-011** also applies to `TenantsView.tsx`: it maps every `CREATED` tenant to “Setup failed” even though the comment describes that state as “setup has not finished”. ProductOwnerDashboard already checks the provisioning endpoint to distinguish failed provisioning from an unfinished/in-progress setup. The tenant register should use the same provisioning status or label CREATED as “Setup pending” rather than “Setup failed”.

### Additional observations and validation candidates

- `ActivateTenantModal` itself is a controlled form and relies on the parent to load activation readiness and verified paid invoices. The parent uses a cancellation flag keyed by selected tenant ID, clears old readiness/payment options when opening and blocks activation until readiness is ready and a paid invoice is selected. This is a good pattern.
- `TenantBrandingModal` uses a tenant-scoped load guard and supports logo preview, color fields and reset. Verify that uploaded media is scanned and that a failed save does not leave an unreferenced public logo.
- `TenantCredentialsNotice` displays a temporary first-admin password after creation/reset and provides copy/share controls. Confirm the password is never persisted in localStorage/sessionStorage, logs or analytics and that it is invalidated after first sign-in.
- `TenantSetupModal` test covers failed step explanation, retention re-entry only when the retention step failed and permission gating for retry. It does not cover tenant switching during a pending setup fetch or the stale status/retention state.
- `TenantUsageModal` test covers usage metrics and the not-measured state. It does not cover tenant switching, overlapping requests or stale rows during a new tenant load.
- `TenantDataProtectionModal` requires exact tenant-name confirmation for a deletion request, displays the staged deletion workflow and requires a waiver reason when retention wait is waived. The server must still enforce Product Owner confirmation, DPO decision, export completion, retention wait, rowVersion and immutable audit.
- `TenantSettingsModal` correctly prevents Platform Admin from increasing limits above the plan when the current plan data is loaded and allows Product Owner override with a reminder. The plan-load failure path must not bypass that control; see FE-PLATFORM-028.
- `tenantAddress.ts` derives the tenant login address from the platform console's current host and supports localhost, hosts-file and DuckDNS patterns. The tests cover these four address forms. Validate subdomain syntax before calling the helper and ensure production wildcard DNS/TLS is configured.
- `TenantsView` plan change uses an idempotency key per change dialog and schedules V2 changes for renewal, while legacy immediate upgrades create a pro-rata invoice. Verify that the same key is reused for retries of the same logical action and that downgrade restrictions are enforced server-side.
- The tenant register maps every TRIAL to one gate and every CREATED state to Setup failed; both values should come from provisioning/readiness, not a fixed state mapping.
- The tenant list and the platform plan/invoice/audit selectors use fixed first-page tenant queries in different components. Standardize on one server-side paginated/searchable tenant lookup to prevent inconsistent counts and missing records.

### Progress and verification

- [x] Nineteen tenant administration files fully fetched and inspected.
- [x] Ten new findings recorded: FE-PLATFORM-021 through FE-PLATFORM-028, plus FE-PLATFORM-030 and FE-PLATFORM-031.
- [x] Existing FE-PLATFORM-011 refined to include the tenant directory state label.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add regression tests for tenant-type/plan mismatch, retention/settings validation, stale tenant modal requests, tenant pagination, archive reason, plan-limit load failure and actual readiness gate counts.
- [ ] Continue platform user administration and tenant detail support.

**Last file finished:** `app/src/features/platform/components/tenants/tenantAddress.ts`  
**Next file:** `app/src/features/platform/components/users/CreatePlatformUserModal.tsx`  
**Unique inventory progress:** 531 / 746 files (71.18%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 112 — Platform user invitation and account management (PLATFORM-USERS-01)

### Files reviewed
Two files were fetched and inspected in full on `sprint-3-development`:

- `users/CreatePlatformUserModal.tsx`
- `users/PlatformUsersView.tsx`

### Review outcome

No new finding was assigned.

- The create-user flow offers standard platform roles and active custom roles, and shows the temporary password only through the one-time credentials modal after successful creation.
- The user directory gates invitation and management actions with `PLATFORM_USER_MANAGE`. Self-management actions are hidden for the currently signed-in platform user.
- Role changes, activation/deactivation, unlock, password reset and MFA reset are separated into distinct actions/dialogs. MFA reset requires a reason and cannot target the current user.
- The directory refreshes after user creation, role change and status change. Password reset returns the new temporary credential to the credentials modal.
- The page loads custom roles only when the current user has management permission and only offers active custom roles in the selection list.

### Additional observations and validation candidates

- `loadUsers` and `loadRoles` do not use an active flag or request identity. They are platform-global requests, so this is lower risk than tenant-scoped loaders, but an unmount during load can still attempt state updates. Add cancellation if these views become embedded or reused.
- `CreatePlatformUserModal` relies on browser-required name/email and a non-empty role select. Add explicit trimmed-name validation and ensure the backend enforces email uniqueness and role eligibility.
- `ChangeRoleModal` applies role changes immediately and tells the user that permissions take effect right away. Consider a confirmation showing the role/permission delta when changing to a highly privileged role.
- `PlatformUsersView` closes the password-reset dialog after both success and failure; failures are surfaced by toast. Keeping the dialog open on failure could make retry easier.
- Verify backend session revocation on deactivation, password reset and MFA reset; the UI messages state that sessions end, but source inspection does not establish backend enforcement.
- Verify that temporary passwords are single-use, expire, require password change on first sign-in and are never stored in browser storage or telemetry.

### Progress and verification

- [x] Two platform user management files fully fetched and inspected.
- [x] No new finding assigned.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Continue platform access/permission hook and profile services.

**Last file finished:** `app/src/features/platform/components/users/PlatformUsersView.tsx`  
**Next file:** `app/src/features/platform/platformAccess.test.ts`  
**Unique inventory progress:** 533 / 746 files (71.45%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 113 — Platform permission hook and navigation authorization (PLATFORM-ACCESS-01)

### Files reviewed
Two files were fetched and inspected in full on `sprint-3-development`:

- `platformAccess.test.ts`
- `platformAccess.ts`

### New finding

**FE-SECURITY-011 — Medium — usePlatformAccess grants static standard-role actions before the server permission list is loaded**

- **File:** `platformAccess.ts`.
- **Evidence:** `usePlatformAccess` computes `actions = current?.actions ?? STANDARD_ACTIONS[platformRole] ?? null`. Until `/platform/me/permissions` returns, components calling `can`/ `canAny` receive the full static standard-role action set. This hook is used for page-level action controls as well as navigation, not only for route visibility. Custom-role and server-restricted action sets are therefore not applied until the request resolves.
- **Impact:** During initial load, a custom or restricted platform user can briefly see standard-role management controls that the server later removes. Backend authorization should reject the calls, but the UI is temporarily inconsistent with the user's actual permissions and may expose privileged workflows.
- **Recommendation:** Fail closed for action-level controls until server permissions are loaded. If standard-role defaults are retained for navigation skeletons, expose a separate navigation-only fallback and do not use it for mutation/action controls. Add a test that renders a restricted custom role before the permission request resolves.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `loadPlatformPermissions` dispatches an empty action set with `failed=true` on request failure, and the existing test verifies that failed requests do not substitute role defaults after the failure has been recorded.
- `filterPlatformNavigation` uses any-of semantics for route groups and always retains items with `anyOf=null`, allowing the Overview route to remain visible. Confirm that each route's component independently checks the required action and that the backend authorizes every API.
- `platformLandingPath` sends Release Managers and DPOs to their role-specific landing routes and other platform roles to `/platform`. The test covers the standard platform roles.
- The static `STANDARD_ACTIONS` table duplicates backend permission definitions. It can drift when new actions are added or role templates change. Prefer server-provided actions as the source of truth and keep any fallback minimal.
- `usePlatformAccess` sorts the action list before building its memo key, avoiding unnecessary callback recreation when the server returns the same actions in a different order. This is a good stability pattern.
- The hook filters the stored permission object by current user ID, so a previous user's stored actions are not reused for a different authenticated user. Ensure the auth/logout reducer also clears platform permission state.

### Progress and verification

- [x] Two platform access files fully fetched and inspected.
- [x] One new finding recorded: FE-SECURITY-011.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add a pre-permission-load render test for a custom role with restricted actions.
- [ ] Continue profile, account security, sessions and tenant-permission flows.

**Last file finished:** `app/src/features/platform/platformAccess.ts`  
**Next file:** `app/src/features/profile/api/meService.ts`  
**Unique inventory progress:** 535 / 746 files (71.72%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.



## Section 114 — Profile, self-service permissions and account devices (PROFILE-01)

### Files reviewed
Nineteen files were fetched and inspected in full on `sprint-3-development`:

- APIs: `meService.ts`, `profileService.ts`, `tenantPermissionsService.ts`.
- Components: `ProfileAvatarSection.tsx`, `ProfileDetailsTab.test.tsx`, `ProfileDetailsTab.tsx`, `ProfileDevicesTab.test.tsx`, `ProfileDevicesTab.tsx`, `ProfileHeader.test.tsx`, `ProfileHeader.tsx`, `ProfileIcons.tsx`, `ProfileSecurityTab.tsx`, `components/index.ts`, `profileFormatting.ts`.
- Hooks: `useProfilePhoto.test.ts`, `useProfilePhoto.ts`, `useTenantAccess.ts`.
- Page: `ProfilePage.test.tsx`, `ProfilePage.tsx`.

### New findings

**FE-SECURITY-012 — High — tenant permission state remains active while a different tenant/user's permissions are loading**

- **Files:** `tenantPermissionsService.ts`, `useTenantAccess.ts`, `tenantPermissionsSlice.ts`.
- **Evidence:** `tenantPermissionsService.reload` dispatches `tenantPermissionsLoading()` before fetching the current user's permissions. The reducer sets `loading=true` but does not clear `current`. `useTenantAccess` continues to derive `can` and `canAny` from `permissions.current` without checking the current auth user's tenant/user ID or the loading state. The reload request also does not verify that the authenticated user/tenant is still the same before dispatching its response.
- **Impact:** After switching accounts or tenants, the previous user's allowed actions can remain active while the new permission request is pending. A slow earlier request can also dispatch old permission data after the newer user's request. Backend authorization remains authoritative, but the UI can expose stale tenant actions and show incorrect access.
- **Recommendation:** Clear or invalidate current permissions immediately when a reload starts for a different tenant/user. Key requests by tenant ID and userAccountId, ignore stale responses and have `useTenantAccess` return no permissions unless the stored permission identity matches the current authenticated user and tenant.
- **Status:** Open; high-priority tenant authorization-state remediation.

**FE-SECURITY-013 — High — profile photo cache key does not distinguish authenticated users**

- **File:** `useProfilePhoto.ts`.
- **Evidence:** The global cache key is `${photoUrl}:${revision}`. The self-profile endpoint is the same relative path (for example `/me/profile/photo`) for every authenticated user, and the key does not include userAccountId/tenantId. The module-level cache survives hook unmounts until `clearProfilePhotoCache` is explicitly called.
- **Impact:** If the application switches accounts without a full page reload, the next user's hook can reuse the previous user's cached object URL for the same `/me/profile/photo` path and revision. This can display another user's private profile photo.
- **Recommendation:** Include the authenticated user identity in the cache key and clear the cache on logout/account/tenant switch. Ensure pending requests from a previous identity cannot populate the new identity's cache.
- **Status:** Open; high-priority privacy remediation.

**FE-PROFILE-001 — Medium — ProfilePage fetches profile data only on mount and does not guard responses against account changes**

- **File:** `ProfilePage.tsx`.
- **Evidence:** The profile fetch effect has an empty dependency array and calls `fetchProfile()` once. The component does not track the authenticated user ID. The profile/photo loaders also have no request identity, so a response started for one authenticated account can update the page after the auth context changes.
- **Impact:** If the application switches accounts without unmounting the profile route, the page can continue displaying the previous user's name, email, mobile and photo. A late photo response can also overwrite the new account's avatar.
- **Recommendation:** Key profile and photo loads by authenticated user ID, clear old profile/photo state on identity change and ignore stale responses. Revoke old object URLs on identity change as well as unmount.
- **Status:** Open; report-only.

### Additional observations and validation candidates

- `ProfileDetailsTab` intentionally leaves email and role read-only because email is the Keycloak login name and role is administrator-managed. Guardian mobile editing is also intentionally disabled until phone verification is available; the test covers this backend constraint.
- `ProfileDetailsTab` validates trimmed display name and E.164-style mobile values on blur and submit, maps backend field errors to the corresponding controls and announces general failures through a Notice. The test covers blur validation for invalid mobile and blank display name.
- `ProfilePage` protects unsaved profile edits when changing tabs, following same-origin in-app links and unloading the browser. The tests cover the tab discard dialog, in-app navigation interception and URL query state.
- `ProfilePage` fetches the photo blob through authenticated axios and creates an object URL rather than using a plain `img src` request without bearer authentication. It revokes the previous object URL when replacing the image and on unmount. The account-change lifecycle still needs the identity guard in FE-PROFILE-001.
- `ProfilePage.onPhotoSelected` validates MIME type and 2 MB size before upload and clears the file input so the same file can be selected again. The upload test coverage is limited; add cases for upload failure, successful upload followed by photo GET failure, rapid repeat upload and account switch while upload is pending.
- `ProfileDevicesTab` uses an active flag for the session summary request and provides retry/refresh actions. It fetches only when the Devices tab is selected, as verified by the ProfilePage test.
- `ProfileSecurityTab` routes password changes to the existing password flow and shows two-step login as On only for platform accounts, where the product policy requires it. It does not claim tenant MFA state when the profile API does not provide that data.
- `tenantPermissionsService.reload` correctly clears tenant permissions for platform accounts or when no tenant is present, and records a distinct failed state when the permission endpoint fails. The missing identity guard/current-state invalidation is the remaining issue.
- `meService.getMe` returns active role assignments and the role-switch endpoint accepts an assignment ID. The profile page reviewed here does not expose role switching; ensure the separate role-switch flow reloads tenant permissions after a successful switch.
- `ProfileAvatarSection.tsx` and `ProfileHeader.tsx` both implement avatar/photo controls. The profile page currently uses ProfileHeader; confirm whether ProfileAvatarSection is legacy/unused and remove duplicate presentation code if it is not required.
- The profile test suite covers initial loading, retry, read-only identity fields, successful profile update, guardian restrictions, validation, unsaved navigation, platform security display and lazy device count. It does not cover identity changes while mounted, tenant permission reload races, profile photo cache identity or object URL lifecycle across logout.

### Progress and verification

- [x] Nineteen profile/self-service files fully fetched and inspected.
- [x] Three new findings recorded: FE-SECURITY-012, FE-SECURITY-013 and FE-PROFILE-001.
- [x] Tracker statuses, batch log and next-file pointer updated.
- [ ] Add account-switch tests for profile state, permission store and profile photo cache.
- [ ] Continue role preview dashboards and self-service workflows.

**Last file finished:** `app/src/features/profile/pages/ProfilePage.tsx`  
**Next file:** `app/src/features/role-previews/RoleDashboardPage.tsx`  
**Unique inventory progress:** 554 / 746 files (74.26%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 115 — Institution helpers, platform reports, role previews and self-service (ROLE-SELF-01)

### Files reviewed

Twenty-five files were fetched and inspected in full on `sprint-3-development`:

- Institution administration helpers and tests: `institution-admin/hooks/useActiveInstitutionId.test.tsx`, `useActiveInstitutionId.ts`, `institution-admin/lib/idFormat.test.ts`, `idFormat.ts`, `permissionLabels.ts`, `roleOptions.test.ts`, `roleOptions.ts` and `sectionLabel.ts`.
- Platform release management: `platform/components/release/ReleasesView.test.tsx` and `ReleasesView.tsx`.
- Platform reporting: `platform/components/reports/ReportsView.test.tsx`, `ReportsView.tsx` and `reportExportUtils.ts`.
- Role preview catalogue: `role-previews/RoleDashboardPage.tsx`, `components/RoleCard.tsx`, `components/RoleDirectoryTools.tsx`, `components/RoleHero.tsx`, `components/index.ts`, `roleDashboardCatalog.test.ts` and `roleDashboardCatalog.ts`.
- Self-service: `self-service/api/selfServiceApi.ts`, `components/StaffLeaveApplicationPanel.test.tsx`, `components/StaffLeaveApplicationPanel.tsx`, `pages/SelfServicePage.test.tsx` and `pages/SelfServicePage.tsx`.

### New findings

**FE-REPORT-001 — Medium — overlapping report requests can display data from the wrong selected report**

- **File:** `platform/components/reports/ReportsView.tsx`.
- **Evidence:** The `reportCode` effect calls `loadReport(reportCode)`. Each call launches the report, tenant, invoice and support-ticket requests together with `Promise.allSettled`, then writes all four results into shared component state. There is no request sequence, abort signal or active-request guard.
- **Impact:** If a user switches report tabs quickly and an earlier request resolves after the newer request, the older report and datasets can overwrite the newer selection. The rendered report branch is still selected using the current `reportCode`, so metrics/layout for one report can be populated with another report's response.
- **Recommendation:** Give each report load a request identity (or abort the previous request where supported) and commit results only when the response still belongs to the latest selected report. Add a test with deferred promises that resolves two report requests in reverse order.
- **Status:** Open; report-only.

**FE-SELF-001 — High — self-service leave and notice responses are not isolated across tenant changes**

- **File:** `self-service/pages/SelfServicePage.tsx`.
- **Evidence:** `loadNotices` and `loadLeaves` are recreated when `tenantId` changes, but their in-flight requests do not carry an active flag, request ID or cancellation guard. Their continuations write notice, balance, request, loading and error state unconditionally. `loadLeaves` uses `Promise.allSettled`, but that only isolates endpoint failures; it does not prevent an old tenant's result from being committed after a tenant switch.
- **Impact:** When the same page instance remains mounted while the authenticated tenant changes, a slow response for the previous tenant can populate the new tenant's self-service screen. This can expose stale notice/leave information in the wrong tenant context and produce misleading loading/error states.
- **Recommendation:** Clear tenant-scoped data immediately when `tenantId` changes, and guard every completion with a tenant/request identity (or abort the previous requests). Apply the same identity check to both notices and leave balances/history. Add a test that switches tenant while both requests are pending and resolves the old tenant last.
- **Status:** Open; high-priority tenant-context isolation issue. Backend authorization remains authoritative.

**FE-SELF-002 — Medium — leave application draft and uploaded document reference survive tenant changes**

- **File:** `self-service/components/StaffLeaveApplicationPanel.tsx`.
- **Evidence:** The `tenantId` effect reloads leave types and resets the selected leave type, but does not reset the other form state. Existing values for dates, reason, selected `documentFile`, `documentFileId`, filename and scan status remain. On submit, the request uses the current `tenantId` while reusing the retained `documentFileId` if present.
- **Impact:** If the component remains mounted across a tenant switch, a new tenant's user/context can see a previous tenant's draft and attempt to attach a file ID created under the previous tenant. The backend should reject an out-of-scope file reference, but the UI can leak prior draft content and produce a confusing failed submission.
- **Recommendation:** Reset the complete leave form and attachment state whenever `tenantId` changes; also invalidate any upload still in flight when the tenant changes. Add a tenant-switch test that verifies no previous reason, dates, file or file ID is retained.
- **Status:** Open; report-only.

### Positive patterns and observations

- `useActiveInstitutionId` avoids an institution-list request when the active role already carries an institution ID, and caches the one-institution fallback per tenant. Its tests cover institution-scoped roles, standalone tenants, multi-institution tenants and failed lookup.
- `idFormat.ts` keeps ID-format logic outside page components and its tests cover preset validity, year/sequence previews and institution/short-code suggestions.
- `roleOptions.ts` centralises active-role filtering, tenant-level filtering and optional learner inclusion; tests cover school, college and university role sets.
- `sectionLabel.ts` improves ambiguous section names by prefixing the owning class where available.
- `ReleasesView` has explicit whitespace-aware required-field validation and distinguishes scheduled deployment from Product Owner early deployment with a reason. Its UI still relies on server-side transition enforcement; duplicate action clicks and concurrent refresh ordering should be covered in integration tests.
- `ReportsView` deliberately uses `Promise.allSettled` so a failed supporting dataset does not suppress a successful report, and exposes per-dataset error messages. The tenant directory is requested with a fixed page size of 100 and no visible pagination in this view; confirm whether that is an intentional reporting limit or whether the full tenant directory is expected.
- Role previews clearly identify themselves as design previews and explicitly state that they do not grant access or switch the signed-in role. The role catalogue and dashboard content are data-driven, and the same `NO_HERO_ROLES` policy is shared with the signed-in dashboard.
- Self-service loads notices by default and defers leave history until its tab is first opened. It isolates failures between leave balance and request endpoints and presents a dedicated no-staff-profile state.
- The leave attachment flow accepts only the documented PDF/JPG/PNG types and 10 MiB maximum through `FileDrop`, uploads before submitting the request, and rejects infected/failed/quarantined upload results. The tests cover pending scan attachment, infected-file rejection and submission without an attachment.
- The self-service tests cover initial notices, lazy leave/notification tabs, leave submission, and an isolated leave API failure. They do not cover tenant changes during in-flight loads or retained form drafts across tenant changes.

### Progress and verification

- [x] Twenty-five files fully fetched and inspected.
- [x] Three new findings recorded: FE-REPORT-001, FE-SELF-001 and FE-SELF-002.
- [x] Tracker inventory statuses and batch log updated.
- [ ] Add reverse-resolution tests for report-tab requests and tenant-switch tests for self-service data and leave drafts.
- [ ] Continue with sessions and device-management workflows.

**Last file finished:** `app/src/features/self-service/pages/SelfServicePage.tsx`  
**Next file:** `app/src/features/sessions/api/sessionsService.ts`  
**Unique inventory progress:** 488 / 746 files (65.42%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 116 — Sessions and device-management workflows (SESSION-01)

### Files reviewed

Eight files were fetched and inspected in full on `sprint-3-development`:

- API: `sessions/api/sessionsService.ts`.
- Components: `sessions/components/SessionDeviceCard.tsx`, `deviceLabels.ts`, `deviceLabels.test.ts` and `index.ts`.
- Page and styling: `sessions/pages/SessionsPage.tsx`, `SessionsPage.test.tsx` and `SessionsPage.css`.

### New findings

No new confirmed finding was recorded in this batch.

### Positive patterns and observations

- `sessionsService` keeps the session API contract in one small service and URL-encodes the session ID before constructing the revoke path.
- The UI distinguishes the current session from other sessions, disables revocation when the server marks a session non-revocable, and explains when a legacy session has no recorded device details.
- The current-device sign-out path waits for the server revoke call before clearing local tokens/session state and redirecting to sign-in. If the revoke call fails, the page retains the local session and displays an error.
- Single-device sign-out removes the session from the displayed list only after the revoke request succeeds. Failure leaves the device visible and reports the error.
- Bulk sign-out targets only other sessions marked revocable with a session ID, processes each request independently, preserves the current device, removes only successful revocations and reports the aggregate number of failures.
- `activityStatus` uses explicit five-minute and one-hour windows, treats the current device as active and handles missing/invalid activity timestamps as idle. Its unit tests cover the current, live, recent and idle states.
- The page provides loading, retryable load-error and empty states; the test suite covers those states, current/other-device presentation, legacy device labels, single and bulk revocation, failed revocation, current-device redirect and non-revocable sessions.
- The page intentionally refreshes only on initial load or user request; there is no background polling. Activity labels therefore describe the last fetched snapshot, not continuously updated presence.
- The page's fetch lifecycle has no explicit abort/unmount guard. This batch did not establish a user-visible failure from that omission because the reviewed UI exposes only the initial request and an explicit retry after a failed load; retain lifecycle coverage as a future validation candidate rather than logging a confirmed defect.
- The page labels all non-current entries as “Other active devices”, while the activity classifier can label older sessions “Idle”. Consider wording such as “Other signed-in devices” to avoid implying that every listed session is currently active.

### Progress and verification

- [x] Eight session/device-management files fully fetched and inspected.
- [x] No new confirmed finding recorded.
- [x] Tracker inventory statuses and batch log updated.
- [ ] Add explicit component lifecycle coverage if the page later gains automatic refresh or can remain mounted across account changes.
- [ ] Continue with staff check-in workflows.

**Last file finished:** `app/src/features/sessions/pages/SessionsPage.css`  
**Next file:** `app/src/features/staff-checkin/StaffCheckIn.css`  
**Unique inventory progress:** 496 / 746 files (66.49%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 117 — Staff self-check-in, campus location and reviewer workflows (CHECKIN-01)

### Files reviewed

Thirteen files were fetched and inspected in full on `sprint-3-development`:

- Styling: `staff-checkin/StaffCheckIn.css`.
- API: `staff-checkin/api/staffCheckInApi.ts`.
- Map component: `staff-checkin/components/LocationMap.tsx`.
- Capture, presentation and map helpers: `staff-checkin/lib/deviceCapture.ts`, `checkInPresentation.ts` and `mapProvider.ts`.
- Pages: `staff-checkin/pages/StaffCheckInPage.tsx`, `StaffCheckInReviewPage.tsx` and `CheckInLocationSettingsPage.tsx`.
- Tests: `staff-checkin/__tests__/StaffCheckInPage.test.tsx`, `StaffCheckInReviewPage.test.tsx`, `CheckInLocationSettingsPage.test.tsx` and `mapProvider.test.ts`.

### New findings

**FE-CHECKIN-001 — High — self-check-in history and consent responses are not isolated across tenant changes**

- **File:** `staff-checkin/pages/StaffCheckInPage.tsx` (lines 149–190; consent mutation at 192–203).
- **Evidence:** `loadHistory` and `loadConsent` capture the current `tenantId`, but their asynchronous completions write to shared component state without checking that the tenant is still current. The effects rerun when the callbacks change, but the old request is not cancelled or invalidated, and tenant-scoped history/consent state is not cleared before the new request. `acceptConsent` likewise writes its result/error after awaiting a request made for the tenant captured at invocation.
- **Impact:** If the page remains mounted while the active tenant/account changes, a slower response for the previous tenant can overwrite the new tenant's history or consent state. Previous-tenant attendance information can remain visible in the new context. A consent response for the old tenant can also make the current page appear consented when it is not.
- **Recommendation:** Clear tenant-scoped history, consent, denial and submission state immediately on identity change. Guard each completion with a tenant/request identity or abort the prior request. Apply the same guard to consent recording and check-in submission/upload so an operation started in one tenant cannot update the next tenant's UI. Add deferred-promise tests that switch tenant and resolve the old requests last.
- **Status:** Open; high-priority tenant-context isolation issue. Backend authorization remains authoritative.

**FE-CHECKIN-002 — High — reviewer inbox and reviewed-history state can survive a tenant switch**

- **File:** `staff-checkin/pages/StaffCheckInReviewPage.tsx` (lines 152–177 and 179–211; decision action at 238–268).
- **Evidence:** `load` and `loadReviewed` request data using the captured `tenantId`, then write `items`, `reviewed`, selection IDs, pagination cursor and load states without checking that the tenant is still current. The effects rerun for the new tenant but do not invalidate the earlier requests or clear the old tenant's lists. The decision handler uses the current render's `tenantId` with the selected item ID, while the selected item may still be from the previous tenant.
- **Impact:** A mounted reviewer page can temporarily display another tenant's staff identities, check-in metadata and review notes after a tenant switch. If a user acts on a retained selection, the client can submit the old check-in ID against the new tenant path; server-side tenant checks should reject it, but the UI state and action context are inconsistent.
- **Recommendation:** Reset pending/reviewed lists, selected IDs, cursors, errors and decision state when tenant identity changes. Ignore stale request completions using a tenant/request key. Before approve/reject, ensure the selected item's institution/tenant context matches the current page context. Add tests for tenant changes during pending and reviewed list loads and for a retained selection.
- **Status:** Open; high-priority reviewer-context isolation issue. Server-side authorization must continue to enforce the tenant boundary.

**FE-CHECKIN-003 — Medium–High — location settings can apply a stale institution response to the currently selected institution**

- **File:** `staff-checkin/pages/CheckInLocationSettingsPage.tsx` (load at lines 128–159; save at 226–253).
- **Evidence:** `load` is recreated when `tenantId` or `institutionId` changes and the effect starts a new request, but an earlier `getLocationConfig` request is not cancelled or guarded. Any response unconditionally updates `saved`, `form`, `errors` and `loadState`. The save handler also commits its response to those same states after awaiting a request for the institution captured at submit time, without verifying that the selected institution is still the same.
- **Impact:** For a tenant-wide role using the institution picker, switching institutions while a request is pending can cause the old institution's coordinates, geofence, timezone, retention and approver settings to appear under the newly selected institution. A late save response can similarly replace the currently displayed form with another institution's saved configuration.
- **Recommendation:** Key every load/save operation by tenant and institution identity; cancel or ignore responses whose key no longer matches the current selection. Clear the prior institution's form and saved row version while the new selection loads. Disable institution switching while saving if that is the intended UX, or otherwise guard save completion. Add deferred-response tests for both load and save across institution changes.
- **Status:** Open; report-only.

### Positive patterns and observations

- Camera access is requested only after the user starts capture, uses the front-facing camera with audio disabled, and stops the stream on page cleanup or after successful/duplicate submission. Captured frames are taken from the live video rather than a file picker.
- Geolocation requests a fresh high-accuracy fix (`maximumAge: 0`), includes the browser-reported accuracy and refreshes fixes older than one minute before submission.
- The capture flow separates camera, location, capture, upload and submission phases, gives actionable permission/device guidance, and avoids calling the liveness score identity verification.
- The UI requires consent for the displayed consent-text version and the API sends that version to the server. The page explains photo retention and the distinction between retained attendance records and deleted photos.
- Location settings validate latitude/longitude, integer radius and accuracy limits, time zone, retention and address length before sending. The API includes `expectedRowVersion`, and the page handles version conflicts by disabling save until settings are reloaded.
- Principal reviewer configuration exposes the documented Management and Governing Body Approver options, warns when no reviewer is configured and surfaces the number of blocked check-ins.
- Map-provider access is centralised. Place search runs only after explicit user action, limits results, URL-encodes the query and retains OpenStreetMap attribution. The map component cleans up its Leaflet instance and ResizeObserver.
- Review decisions require a reason for rejection, enforce the client-side remark limit, display the server's final authorization check and refresh the pending list after success or a conflict/not-reviewable response.
- Reviewer selfie previews use the authenticated file-download endpoint, revoke object URLs on cleanup and show a distinct message when the photo has been purged or is inaccessible.
- Tests cover location form limits, geofence configuration creation/version conflicts, permission denial, place search/map selection, capture and consent paths, review decisions, and map-provider helpers. The inspected tests do not cover tenant/institution switches while requests are pending.
- The settings page's place search has no request identity: if two explicit searches overlap, an earlier response may replace the newer results. This is retained as a lower-priority validation candidate and was not promoted to a separate finding in this batch.

### Progress and verification

- [x] Thirteen staff check-in files fully fetched and inspected.
- [x] Three new findings recorded: FE-CHECKIN-001, FE-CHECKIN-002 and FE-CHECKIN-003.
- [x] Tracker inventory statuses, finding IDs and batch log updated.
- [ ] Add tenant-switch race tests for self-check-in history/consent and reviewer pending/reviewed lists.
- [ ] Add institution-switch race tests for location-config load/save.
- [ ] Continue with staff appraisal and staff-management workflows.

**Last file finished:** `app/src/features/staff-checkin/pages/StaffCheckInReviewPage.tsx`  
**Next file:** `app/src/features/staff/pages/StaffAppraisalPage.tsx`  
**Unique inventory progress:** 509 / 746 files (68.23%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 118 — Staff appraisal and attendance administration (STAFF-01)

### Files reviewed

Four files were fetched and inspected in full on `sprint-3-development`:

- `app/src/features/staff/pages/StaffAppraisalPage.tsx`.
- `app/src/features/staff/pages/StaffAttendancePages.tsx`.
- `app/src/features/staff/pages/StaffAttendancePages.test.tsx`.
- `app/src/features/staff/pages/StaffAttendancePages.css`.

### New findings

**FE-STAFF-001 — High — appraisal cycle and submission state is not isolated when institution context changes**

- **File:** `staff/pages/StaffAppraisalPage.tsx` (cycle load at lines 46–55; submission load at lines 57–64; context effects at lines 66–74).
- **Evidence:** The cycles request and submission request write to shared component state without a request identity/current-context check. Changing `institutionId` or `tenantId` starts another load but does not invalidate the earlier request. `selectedCycle`, `selectedSubmission`, and the submission list are not reset when the institution changes. The academic-session request has an active flag, but the cycle/submission requests do not.
- **Impact:** If the route changes institution while the component remains mounted, an earlier response can replace the current institution's cycle or submission list. A previously selected cycle/submission can remain selected while the visible institution changes. Subsequent self-evaluation/review actions can then submit identifiers selected in the previous context against the current tenant API path. Backend ownership checks should remain the security boundary, but the frontend context and selected record can be inconsistent.
- **Recommendation:** On tenant/institution change, clear cycles, sessions, selected cycle/submission, submissions, errors and draft state as appropriate. Use request-version or cancellation guards for both cycle and submission loads. Before mutation, ensure the selected cycle/submission belongs to the currently loaded institution context. Add deferred-promise tests that switch institutions while both requests are in flight.
- **Status:** Open; high-priority context isolation issue.

**FE-STAFF-002 — Medium–High — attendance register and monthly report can display stale institution/date results**

- **File:** `staff/pages/StaffAttendancePages.tsx` (register load at lines 230–241; monthly report load at lines 269–280).
- **Evidence:** Both pages issue a new request when tenant, institution or selected date/month changes, but neither load uses an abort controller, request counter or stale-response guard. Each request unconditionally writes response data and loading/error state when it completes.
- **Impact:** When the user changes the date/month quickly, or navigates between institution routes while the component remains mounted, an older slower response can overwrite the latest register/report. The page can therefore show attendance totals and staff rows for a different date or institution than the current selector and route indicate.
- **Recommendation:** Apply request-version or cancellation guards keyed by tenant, institution and date/month. Clear prior data when context changes and ensure only the latest request controls loading/error state. Add deferred-response tests for rapid date/month changes and institution navigation.
- **Status:** Open; medium–high data-context correctness issue.

### Positive patterns and observations

- The attendance rules page already uses a monotonically increasing request-version ref to ignore stale policy/location loads and save completions; it also clears the old form state when a new institution load begins. This is a useful pattern to apply to the other screens.
- The institution-type lookup hook in the attendance pages uses an active flag to prevent a stale institution lookup from changing school/college terminology after cleanup.
- The attendance rules workflow keeps the timezone with the attendance location, derives the weekly-off days from ISO weekday numbers and documents that holidays come from the academic calendar.
- The attendance register and monthly report surface recoverable errors and use institution-scoped endpoints with date/month parameters.
- The attendance correction flow requires a reason and at least one corrected time in the UI; the correction test verifies the institution ID, date and reason in the request.
- The appraisal UI explicitly labels KPI dimensions and the 20/50/30 rating formula as provisional placeholders, warns that KPI weights are not an approved institutional framework and does not invent a numeric promotion-readiness threshold.
- Appraisal cycle, self-evaluation, peer-feedback, HOD and Principal review operations are separated into explicit actions. The API is called with tenant-scoped routes; server-side role and ownership enforcement still needs to be verified in the backend audit.
- The inspected attendance tests cover school/college wording, register empty/data states, correction submission, permission denial, monthly report error recovery and attendance policy loading/saving. They do not cover stale response ordering across date/month or institution changes.
- No dedicated appraisal test file was present in the inspected `staff/pages` directory. Appraisal lifecycle, permissions, score bounds, status transitions and tenant/institution switching therefore remain candidates for backend/API and integration-test verification.

### Progress and verification

- [x] Four staff appraisal/attendance files fully fetched and inspected.
- [x] Two new findings recorded: FE-STAFF-001 and FE-STAFF-002.
- [x] Tracker inventory statuses, finding IDs and batch log updated.
- [ ] Add appraisal institution-switch and stale-response tests.
- [ ] Add register/report date/month and institution-switch race tests.
- [ ] Continue with the next prioritized staff-management workflows.

**Last file finished:** `app/src/features/staff/pages/StaffAttendancePages.css`  
**Next file:** `app/src/features/staff/pages/StaffAppraisalPage.tsx`  
**Unique inventory progress:** 513 / 746 files (68.77%).  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 119 — Student management (STUDENT-01)

### Files reviewed

Twelve files were fetched and inspected line by line on `sprint-3-development`:

- `app/src/features/students/api/studentApi.ts`
- `app/src/features/students/components/AddStudentModal.tsx`
- `app/src/features/students/components/GuardianManagerModal.tsx`
- `app/src/features/students/components/GuardianManagerModal.test.tsx`
- `app/src/features/students/components/StudentAcademicTabs.tsx`
- `app/src/features/students/components/StudentFeesTab.tsx`
- `app/src/features/students/components/StudentImportModal.tsx`
- `app/src/features/students/components/StudentImportModal.test.tsx`
- `app/src/features/students/components/StudentOverviewTab.tsx`
- `app/src/features/students/components/StudentPicker.tsx`
- `app/src/features/students/pages/StudentDirectoryPage.tsx`
- `app/src/features/students/pages/StudentDirectoryPage.test.tsx`

### New findings

**FE-STUDENT-001 — High — student detail data is not invalidated when the route student or tenant changes**

- **File:** `students/pages/StudentDirectoryPage.tsx` (detail-page profile, guardian, legal-hold and notes effects).
- **Evidence:** The detail page starts profile, guardian/preferences, legal-hold and note requests when `tenantId` or `studentId` changes. These requests have no abort controller, active flag or request-version check. Existing `profile`, `guardians`, `holds`, `notes`, selected guardian/note IDs and edit draft are not cleared at the start of a new record load. Completion handlers unconditionally write their responses into shared state.
- **Impact:** A mounted detail page navigating from one student to another (or across tenant context) can temporarily or permanently display the previous student's personal/contact/guardian/note data under the new route. An old response can overwrite the newer record. This is a frontend context-isolation defect; backend tenant/student authorization remains essential.
- **Recommendation:** Clear all student-specific state immediately on identity change; key every request to tenant and student IDs and ignore stale completions. Reset open dialogs, selections and drafts. Add deferred-promise route-switch tests for each data group and assert that old student data never renders under the new route.
- **Status:** Open; high-priority student PII/context isolation issue.

**FE-STUDENT-002 — Medium–High — directory and student picker can retain stale query/filter results**

- **Files:** `students/pages/StudentDirectoryPage.tsx`; `students/components/StudentPicker.tsx`.
- **Evidence:** Directory `load` has no request identity guard. Applying filters, loading another cursor page, or switching tenant can leave overlapping requests whose responses unconditionally update `rows`, `next`, `cursor`, `busy` and `error`. The directory's institution metadata lookups are guarded, but its student-list requests are not. StudentPicker correctly cancels its debounce timer and ignores responses after effect cleanup, but it does not clear old `rows` when query/institution context changes; old options remain selectable while the new request is pending.
- **Impact:** The directory can display a result set or pagination cursor from an earlier filter/tenant request. A picker can offer a student matching the previous query or institution while showing the new search text.
- **Recommendation:** Add request-version/cancellation guards to directory list and pagination loads; reset rows/cursors when tenant/filter identity changes. Clear picker options immediately when query, institution or tenant changes and disable selection while loading. Add out-of-order response and stale-option tests.
- **Status:** Open; data correctness and context integrity.

**FE-STUDENT-003 — Medium–High — academic and overview tabs can render stale student data after student changes**

- **Files:** `students/components/StudentAcademicTabs.tsx`; `students/components/StudentOverviewTab.tsx`.
- **Evidence:** The shared `useLoad` hook in StudentAcademicTabs has no request cancellation/identity check and does not clear prior `data` when its task changes. A prior attendance/results response can therefore update the component after `tenantId` or `studentId` changes. StudentOverviewTab does guard completion with an `active` flag, but it leaves the prior attendance/results objects in state while the new student is loading; its render path shows a skeleton while loading, then replaces data after completion.
- **Impact:** Academic tabs can show a prior student's attendance/results after route changes if an older request completes late. Overview reduces visible exposure during loading but does not clear the prior state itself; its active guard prevents stale completion from committing after cleanup.
- **Recommendation:** Make the shared loader identity-aware, clear data on key changes, and ignore stale success and error completions. Keep the overview active guard and also clear its student-scoped data when identity changes. Add route-switch tests with deferred requests.
- **Status:** Open; medium–high student data-context issue.

**FE-STUDENT-004 — Medium–High — fee tab can display invoices from a previous student or institution**

- **File:** `students/components/StudentFeesTab.tsx`.
- **Evidence:** The fee loader depends on tenant, institution and student code, but every completion unconditionally updates `rows` or `error`. It does not clear old rows when the key changes and has no stale-response guard. The client filters the returned invoice list by exact `studentCode`, which is a useful narrowing step but does not prevent an earlier student's response from replacing the current state.
- **Impact:** When the component remains mounted while the student or institution changes, the fee panel may show old invoice amounts/status under the new student context.
- **Recommendation:** Clear rows on key changes and guard load/error completion by tenant, institution and student code. Prefer a student-specific server endpoint or enforce exact student ownership server-side; retain the client-side exact-code filter as defence in depth. Add deferred-response tests.
- **Status:** Open; financial data-context issue.

**FE-STUDENT-005 — Medium–High — guardian creation and preference update are separate, non-atomic requests**

- **File:** `students/components/GuardianManagerModal.tsx` (submit sequence); `GuardianManagerModal.test.tsx`.
- **Evidence:** Submit first calls `linkGuardian`, then calls `guardianPreferences` using the returned link ID. If the second request fails, the catch path leaves the modal open and re-enables Save. The existing test explicitly verifies this failure path and retry affordance, but does not assert or prevent duplicate guardian creation on retry.
- **Impact:** The guardian link may already have been created when preferences fail. Retrying repeats `linkGuardian`, potentially creating a duplicate guardian/link or another account-provisioning attempt. The UI reports failure despite a committed first step.
- **Recommendation:** Make guardian creation and preferences one server-side transaction/command, or retain the returned link ID and retry only the preference update. After partial success, surface the created guardian and a recoverable “finish preferences” state rather than repeating creation. Add a test proving retry does not call `linkGuardian` twice.
- **Status:** Open; workflow integrity / duplicate-record risk.

**FE-STUDENT-006 — Medium — student import state can survive tenant changes and late validation responses**

- **File:** `students/components/StudentImportModal.tsx`.
- **Evidence:** The institutions fetch uses a cancellation flag, but the effect does not reset `institutionId`, `job`, `rowErrors`, `finished`, CSV content or other import state when `tenantId` changes or the modal is reopened. A single-institution response sets the institution ID, but a multi-institution response does not clear a previously selected ID. The validation and row-error requests do not capture/check a tenant/institution request key before committing `job` or `rowErrors`; import completion similarly writes `finished` unconditionally.
- **Impact:** A modal reused across tenant changes can retain an institution selection or validated job from the prior context. A late validation/import response can populate the UI after the user has changed tenant/institution or closed/reopened the modal. Server-side tenant/job ownership must reject invalid operations, but the UI can present a misleading context and offer an action against a stale job.
- **Recommendation:** Reset institution and all job/file/result state on tenant change and modal close/reopen; clear institution selection before loading the new tenant's list. Key validation, row-error and import completion handlers to tenant, institution and job identity; ignore stale responses and disable context changes while an import is executing. Add tenant-switch, modal-reopen and deferred-response tests.
- **Status:** Open; import context-integrity issue.

### Positive patterns and observations

- `studentApi.ts` centralises tenant-scoped routes and provides explicit request/response types for attendance, results, report cards, guardian links, notes and legal holds. The type definitions are frontend contracts, not a substitute for backend ownership checks.
- AddStudentModal guards its institution list and class/section/session setup responses with effect-local active flags. It validates that the student name, institution and an active section are selected, and requires guardian name/mobile together when guardian details are started.
- The add-student workflow derives the academic session from the selected section rather than asking users to choose a potentially inconsistent year independently.
- GuardianManagerModal caps additions using the non-blocked guardian count, validates required name/mobile and email/mobile formats through shared form validation, and displays a newly provisioned temporary password before closing. Tests cover successful linking/preferences, API errors, validation, the three-guardian limit and one-time credential display.
- The student import flow distinguishes validation from execution, offers clean-only and good-rows-only modes, retrieves row-level errors and clearly communicates that import execution may partially succeed. Tests cover clean import, invalid-row guidance and validation failure.
- StudentAcademicTabs and StudentOverviewTab call student-scoped attendance/results APIs; overview suppresses data display while loading and ignores requests after effect cleanup.
- StudentFeesTab narrows the institution invoice search response to exact student code before rendering; it does not display all institution invoices returned by the search.
- Directory export limits columns to student-facing fields and escapes CSV quotes and printable HTML cell content. PDF export uses a separate window and reports when pop-ups are blocked.
- The directory/detail tests cover navigation, status filter query construction, profile edit, guardian creation/preferences, note-tab visibility and attendance/results permissions/data. They do not cover out-of-order requests, route/tenant changes, import context changes, or partial guardian retry duplication.
- StudentPicker correctly clears its debounce timer and ignores responses after cleanup; this is a positive stale-response control, but old options remain visible until the replacement request completes.
- AddStudentModal's setup-list requests are guarded against unmount/context cleanup; the component has no dedicated test file in this reviewed directory. Its institution selection/state reset on tenant change remains a candidate for targeted follow-up, not a separate finding in this batch.

### Progress and verification

- [x] Twelve student-management files fully fetched and inspected line by line.
- [x] Six new findings recorded: FE-STUDENT-001 through FE-STUDENT-006.
- [x] Tracker inventory statuses, finding IDs and batch log updated.
- [ ] Add deferred-response tests for student route, directory, academic, fee and import context changes.
- [ ] Add guardian partial-success retry test proving a guardian is not created twice.
- [ ] Verify server-side guardian-link creation idempotency/transaction behavior and tenant/job ownership checks in backend audit.
- [ ] Continue with the next prioritized frontend workflow.

**Last file finished:** `app/src/features/students/pages/StudentDirectoryPage.test.tsx`  
**Next file:** `app/src/features/support/SupportSessionBanner.test.tsx`  
**Unique inventory progress:** 525 / 746 files (70.38%).  
**Findings logged:** 145.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 120 — Support-session banner, lifecycle and diagnostics (SUPPORT-02)

### Files reviewed

Five files were fetched and inspected line by line on `sprint-3-development`:

- `app/src/features/support/SupportSessionBanner.test.tsx`
- `app/src/features/support/SupportSessionBanner.tsx`
- `app/src/features/support/SupportSessionDashboard.tsx`
- `app/src/features/support/supportSessionKeys.ts`
- `app/src/features/support/useSupportSession.ts`

The related Axios request interceptor and the AppLayout/ActionGate integration were also inspected to establish how the support token is applied and how support-mode navigation is selected. No application code was changed.

### New finding

**FE-SUPPORT-003 — Medium — missing or malformed support-session expiry metadata leaves the client in support mode**

- **Files:** `support/useSupportSession.ts` (session parsing and expiry timer); `services/axios.ts` (support-token active predicate).
- **Evidence:** `readSession()` accepts a stored support token even when the expiry key is absent or malformed. In `useSupportSession()`, `expiresAtMs` becomes `null` for missing expiry or `NaN` for an invalid date. The expiry timer is not scheduled for `null`; for `NaN`, the timeout delay effectively becomes zero but `expiredAtMs === expiresAtMs` can never be true because `NaN !== NaN`. The resulting `isExpired` value remains false and the banner/navigation continue to identify the browser as a support session. Separately, the Axios interceptor explicitly treats a token with no expiry value as active (`!supportExpiry`) and continues attaching it to tenant API paths.
- **Impact:** Missing/corrupt expiry metadata does not establish a valid client-side session lifetime. The UI can remain in read-only support mode indefinitely and the interceptor can keep selecting the support token instead of the signed-in user's token. The backend must still validate the signed support JWT and enforce its own expiry; this finding does not assert that an expired JWT is accepted by the server.
- **Recommendation:** Treat missing, unparsable or non-finite expiry metadata as an invalid support session. Validate the expiry before exposing support mode or attaching the support token; clear all support-session keys and emit the ended event on invalid state. Add tests for absent expiry, invalid date, expired date and valid future expiry in both the hook and Axios interceptor.
- **Status:** Open; medium-priority client lifecycle and token-selection defect. Backend JWT expiry remains the security boundary.

### Positive patterns and observations

- The support banner clearly labels the mode as read-only, includes the ticket reference and expiry display, and exposes an explicit End session action.
- Ending a support session removes the token, expiry, ticket and platform-origin values from session storage, dispatches a local ended event and asks the opener tab to end the server session using an explicit target origin.
- The token is transferred in the URL fragment rather than a query string; the Axios module removes the fragment from browser history after extracting the support token and metadata.
- The Axios interceptor blocks requests to origins other than the configured API origin and attaches the support bearer token only to tenant API paths; it does not attach that token to platform or unrelated API paths.
- AppLayout switches to the dedicated support navigation and displays the banner only while the hook reports an active support session. ActionGate allows the read-only support navigation path but explicitly denies confidential grievance workflows and routes configured with `allowSupportSession={false}`.
- SupportSessionDashboard clears its interval on unmount/expiry change and uses an effect-local active flag to prevent stale tenant diagnostic responses from committing after a tenant change or unmount.
- Dashboard diagnostic requests use `Promise.allSettled`, so one unavailable endpoint does not prevent the other diagnostic counts from loading. However, failed endpoints are represented as empty arrays and therefore displayed as zero; this can make an unavailable diagnostic endpoint look like a genuine zero count. Consider rendering an unavailable/unknown state per failed endpoint rather than zero.
- The dashboard's tenant-name request is also guarded by the effect-local active flag. Its errors are intentionally silent and the UI falls back to a shortened tenant ID.
- The banner tests cover ticket/expiry presentation and the local end-session flow including opener notification and token removal. They do not cover expiry timing, malformed/missing metadata, storage corruption, cross-tab behavior or dashboard request failures.
- The reviewed dashboard says that all reads are audited to the tenant outbox and platform compliance log and that mutation is blocked. This is a UI assertion; enforcement and audit completeness must be confirmed in backend/service tests. The frontend interceptor scopes token attachment but does not itself implement a general HTTP write-method block.

### Progress and verification

- [x] Five support-session files fully fetched and inspected line by line.
- [x] One new finding recorded: FE-SUPPORT-003.
- [x] Tracker inventory statuses, finding references, batch log and next-file pointer updated.
- [ ] Add expiry metadata validation and regression tests for missing, malformed, expired and valid support-session expiry values.
- [ ] Add tests proving invalid support metadata cannot leave the client in support mode or select the support bearer token.
- [ ] Verify backend read-only enforcement and audited-read behavior against the support-session endpoints.
- [ ] Continue with the next prioritized user-management workflow.

**Last file finished:** `app/src/features/support/useSupportSession.ts`  
**Next file:** `app/src/features/user-management/api/guardianService.ts`  
**Unique inventory progress:** 530 / 746 files (71.05%).  
**Findings logged:** 146.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 121 — User-management services, guardian/student onboarding and user provisioning (USERMGMT-01)

### Files reviewed

Twenty-five files were fetched from `sprint-3-development` and inspected line by line:

- `app/src/features/user-management/api/guardianService.ts`
- `app/src/features/user-management/api/studentOnboardingService.ts`
- `app/src/features/user-management/api/userManagementService.ts`
- `app/src/features/user-management/components/common/GuardianChildSwitcher.test.tsx`
- `app/src/features/user-management/components/common/GuardianChildSwitcher.tsx`
- `app/src/features/user-management/components/common/ScopeFields.test.tsx`
- `app/src/features/user-management/components/common/ScopeFields.tsx`
- `app/src/features/user-management/components/common/types.ts`
- `app/src/features/user-management/components/details/GuardianManagementPanel.test.tsx`
- `app/src/features/user-management/components/details/GuardianManagementPanel.tsx`
- `app/src/features/user-management/components/details/StudentDocumentsPanel.test.tsx`
- `app/src/features/user-management/components/details/StudentDocumentsPanel.tsx`
- `app/src/features/user-management/components/details/StudentOnboardingSection.tsx`
- `app/src/features/user-management/components/details/StudentSensitiveDetailsPanel.tsx`
- `app/src/features/user-management/components/details/StudentStatusPanel.tsx`
- `app/src/features/user-management/components/users/BulkUploadModal.tsx`
- `app/src/features/user-management/components/users/CreateStudentModal.test.tsx`
- `app/src/features/user-management/components/users/CreateStudentModal.tsx`
- `app/src/features/user-management/components/users/CreateTopUserModal.test.tsx`
- `app/src/features/user-management/components/users/CreateTopUserModal.tsx`
- `app/src/features/user-management/components/users/CreateUserCheckModal.tsx`
- `app/src/features/user-management/components/users/CreateUserModal.test.tsx`
- `app/src/features/user-management/components/users/CreateUserModal.tsx`
- `app/src/features/user-management/components/users/CreatedCredentialsModal.tsx`
- `app/src/features/user-management/components/users/StudentFamilyImportModal.test.tsx`

No application code was changed.

### New findings

**FE-USERMGMT-001 — High — student and guardian panels can commit stale data or complete actions against a changed record context**

- **Files:** `GuardianManagementPanel.tsx`, `StudentDocumentsPanel.tsx`, `StudentStatusPanel.tsx`; related child selector and onboarding section.
- **Evidence:** Guardian link loading has no effect/request identity guard and does not clear existing links when tenant/student changes. Document loading and mutations similarly have no request identity guard; `refresh()` closes over tenant/student, but a pending mutation can finish after props change and then refresh the old context while the component is now rendering the new one. StudentStatusPanel's status GET and status mutation have no active/request guard and retain the previous status while a new student is loading. The onboarding section guards the student-reference GET and sensitive-details panel clears its previous details and uses an active flag, demonstrating inconsistent protection across sibling panels.
- **Impact:** During fast student/tenant navigation, old guardian links, document statuses or academic status can appear under the newly selected student; delayed responses can overwrite the new record view. A mutation initiated for the prior student can produce misleading success feedback in the current view.
- **Recommendation:** Key each panel's state to tenant/student identity, clear record-specific state immediately on identity change, abort requests where supported or use monotonically increasing request IDs, and suppress mutation completions when their captured context no longer matches. Add delayed-response and in-flight mutation tests for student and tenant switches.

**FE-USERMGMT-002 — Medium–High — CreateStudentModal academic-option requests can race across institution selections**

- **File:** `CreateStudentModal.tsx`.
- **Evidence:** `loadAcademicOptions(selectedInstitutionId)` starts parallel section/session requests but has no cancellation or request-version check. Selecting institution A and then B can allow A's slower response to overwrite B's sections/sessions and set `optionsLoadedFor` back to A. The form checks that the loaded marker matches the current institution, which blocks submission while A is the last response, but the UI can still show stale options and the user must retry/reselect. The institutions retry handler also lacks the active flag used by the initial institution load.
- **Impact:** Institution-dependent academic choices can become inconsistent with the selected institution, causing confusing validation failures or stale options being presented. Server-side ownership validation remains necessary and is not evaluated by this frontend finding.
- **Recommendation:** Use an AbortController or request sequence keyed by tenant and institution for both initial and retry loads; commit sections, sessions, errors and loading state only for the latest request. Test A/B selection with deliberately reversed response order and tenant change during load.

**FE-USERMGMT-003 — Medium — bulk-user upload retains asynchronous work and object URLs without complete lifecycle cleanup**

- **File:** `BulkUploadModal.tsx`.
- **Evidence:** FileReader completion writes CSV content without checking whether the modal is still open or the selected file/context has changed. Template download creates an object URL and clicks a temporary anchor but does not revoke the URL. The institution fetch is guarded on unmount/close, but the CSV reader, pre-validation/error-list sequence and import/start operations do not carry a modal/tenant request identity guard; component state is retained when closed and reopened.
- **Impact:** A late file read or import response can repopulate stale CSV/job/error state after close/reopen or tenant change. Repeated template downloads can retain object URLs for the page lifetime.
- **Recommendation:** Abort or invalidate FileReader and all async sequences on close, tenant change and unmount; reset modal-scoped import state when starting a new session; revoke template object URLs after the download handoff (with a safe delayed cleanup if needed). Add close/reopen and tenant-switch race tests.

**FE-USERMGMT-004 — Medium — temporary credentials are exposed through multiple sharing surfaces and clipboard success is optimistic**

- **File:** `CreatedCredentialsModal.tsx`.
- **Evidence:** The same plaintext temporary password is supplied to two separate ShareMenu instances in one modal (one beside the password field and another in the footer), each embedding it in share/email text. The copy handler invokes `navigator.clipboard.writeText()` without awaiting or catching the returned promise and immediately displays “Copied!”; clipboard denial or unavailable API is therefore reported as success.
- **Impact:** Two independent sharing controls increase the chance of unintended disclosure of one-time credentials, and the UI can falsely confirm a failed copy. The product intentionally permits credential sharing, so this is a handling/UX risk rather than a claim that the intended sharing capability itself is unauthorized.
- **Recommendation:** Provide one clearly scoped share action and make the intended recipient/channel explicit; avoid duplicate credential-bearing share surfaces. Await clipboard completion, catch failure, and show success only after resolution. Add tests for clipboard rejection and verify the one-time password is not persisted after modal close.

### Positive controls and observations

- Guardian service endpoints are tenant- and student/link-scoped; change-request and approval calls optionally carry institutionId. The GuardianManagementPanel describes the three-guardian limit and principal review workflow, and its test verifies invalid mobile formatting on blur.
- GuardianChildSwitcher filters its returned links to ACTIVE children, does not render student IDs/codes in its selector test, and gates fees/receipts behind primary-guardian status and the corresponding permission actions. It also hides notices while the action catalogue lacks a read permission rather than inventing a client-side permission.
- ScopeFields clears department selection when institution changes and uses effect-local active flags for institution and department lookups. The user-management service centralizes typed request/response contracts and omits institution/department query parameters according to the selected scope.
- Student document verification is disabled until a submitted file has a CLEAN scan status or the document is marked seen in person; 403 responses switch the panel to a read-only presentation. The tests cover scanner-pending and empty-checklist states.
- Student sensitive details are cleared on student/tenant change, the fetch is guarded against stale completion, and 403 is distinguished from generic load errors. The panel labels the data restricted and states successful views are audited; backend audit enforcement was not verified in this frontend batch.
- CreateStudentModal validates institution membership against the loaded list and checks that the selected section is active and belongs to the selected academic session before submission. CreateUserModal sends only the last four digits of a national identifier and has regression tests for duplicate email/mobile field errors and blur validation.
- CreateTopUserModal provides role-specific governance guidance and tests required name, email and phone validation. CreateUserCheckModal clearly distinguishes the authorization check from actual account creation.
- StudentFamilyImportModal tests confirm institution-specific college template selection and that pre-validation is disabled without an institution. Only its test file was included in this batch; implementation review is next.

### Progress and verification

- [x] Twenty-five files fully fetched and inspected line by line.
- [x] Four new findings recorded: FE-USERMGMT-001 through FE-USERMGMT-004.
- [x] Tracker inventory, progress, finding references, batch log and next-file pointer updated.
- [ ] Add request-identity and stale-response tests for guardian links, student documents and academic status.
- [ ] Add institution-selection race tests for student creation.
- [ ] Add modal lifecycle tests and object-URL cleanup for bulk upload.
- [ ] Add clipboard rejection and credential-sharing surface tests.
- [ ] Continue with StudentFamilyImportModal implementation and remaining user-management files.

**Last file finished:** `app/src/features/user-management/components/users/StudentFamilyImportModal.test.tsx`  
**Next file:** `app/src/features/user-management/components/users/StudentFamilyImportModal.tsx`  
**Unique inventory progress:** 555 / 746 files (74.40%).  
**Findings logged:** 150.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 122 — Remaining user-management flows, shared hooks, application shell and navigation (LAYOUT-01)

### Files reviewed

Twenty-five files were fetched from `sprint-3-development` and inspected line by line:

- `app/src/features/user-management/components/index.ts`
- `app/src/features/user-management/components/users/StudentFamilyImportModal.tsx`
- `app/src/features/user-management/components/users/UserLimitBanner.test.tsx`
- `app/src/features/user-management/components/users/UserLimitBanner.tsx`
- `app/src/features/user-management/pages/UserManagementPages.test.tsx`
- `app/src/features/user-management/pages/UserManagementPages.tsx`
- `app/src/hooks/index.ts`
- `app/src/hooks/useClickOutside.ts`
- `app/src/hooks/useDebounce.ts`
- `app/src/hooks/useDocumentTitle.ts`
- `app/src/hooks/useFormErrors.ts`
- `app/src/hooks/useUrlFilters.ts`
- `app/src/index.css`
- `app/src/layout/AppLayout.test.tsx`
- `app/src/layout/AppLayout.tsx`
- `app/src/layout/AuthLayout.tsx`
- `app/src/layout/NavSearch.tsx`
- `app/src/layout/navFeatures.ts`
- `app/src/layout/navSearch.test.tsx`
- `app/src/layout/navigationConfig.ts`
- `app/src/layout/usePinnedNav.ts`
- `app/src/lib/tenantHost.test.ts`
- `app/src/lib/tenantHost.ts`
- `app/src/lib/theme.ts`
- `app/src/lib/trimInputs.test.tsx`

No application code was changed.

### New findings

**FE-USERMGMT-005 — Medium–High — student-family import work can outlive the modal and write stale state**

- **File:** `components/users/StudentFamilyImportModal.tsx`.
- **Evidence:** The FileReader callback writes CSV content without checking whether the modal is still open or whether the selected tenant/institution has changed. The pre-validation request and subsequent row-error request have no request identity guard. The import start handler creates a repeating `getImportJob` interval and clears it only when `startImport` resolves or rejects; it does not clear the interval on modal close or component unmount. Poll responses can call `setJob` after the component has been closed or the tenant context has changed.
- **Impact:** Import status and row errors can be associated with an old tenant/institution context; polling may continue after the user leaves the modal while the start request remains pending.
- **Recommendation:** Tie file-read, validation, row-error and poll operations to a modal-session/tenant/institution request identity. Store the interval handle in a ref and clear it on close, context change and unmount; stop polling on terminal job states. Add delayed-response and close-during-import tests.

**FE-USERMGMT-006 — Medium–High — user register responses and displayed rows are not isolated by tenant/scope request identity**

- **File:** `pages/UserManagementPages.tsx`.
- **Evidence:** `UserListPage.load()` has no abort or request-sequence guard and commits both success and failure state unconditionally. The `users` collection is not cleared when tenant or acting scope changes. Multiple loads can overlap; an older response can overwrite a newer scope's results. On a tenant context change, previously loaded rows remain in state until another load completes.
- **Impact:** The user register can temporarily display data from a prior tenant or scope and an older request can overwrite the latest results. This is a client-side context-isolation defect; it does not establish a backend authorization bypass.
- **Recommendation:** Clear users and reset load state when tenant/scope identity changes; capture tenant and full scope in a request key and commit results only if the key remains current. Abort superseded requests where supported. Test tenant switch and overlapping scope requests with reversed response order.

**FE-LAYOUT-001 — Medium — pinned navigation state is not reloaded when the signed-in user changes**

- **File:** `layout/usePinnedNav.ts` (used by `AppLayout.tsx`).
- **Evidence:** The storage key is derived from `userId`, but `useState(read)` reads only on the hook's initial mount. When the same mounted layout receives a different user ID, the callback begins writing to the new user's key while the in-memory `pinned` array still contains the previous user's pins. The hook tests cover separate hook instances per user but not changing userId in one mounted instance.
- **Impact:** A second user signing in without a full application remount can see the previous user's pinned pages, and toggling pins can write the stale list into the second user's storage namespace. This is a navigation preference leak, not an authorization control.
- **Recommendation:** Rehydrate pinned state when userId changes (or key the hook-owning subtree by user ID); ensure toggles use the current user's list. Add a rerender test changing userId in the same hook instance and assert no prior user's pins are shown or copied.

### Positive controls and observations

- StudentFamilyImportModal selects the institution-specific template and uses the explicit `STUDENT_FAMILIES` import type; it displays row-level errors and communicates that credentials are handed off through an in-memory sign-in-sheet flow rather than shown in the modal. Its current tests cover college template selection and institution-required pre-validation.
- UserLimitBanner uses an effect-local active flag to prevent stale usage responses from committing after unmount/tenant change; it hides below 90% and when the tenant has no limit. Tests cover threshold, full-limit and upgrade-request behavior.
- The user-management page tests cover tenant-only access, scoped list requests, 403 handling, create-authorization checks and account actions. UserListPage defaults its scope from the active permission assignment rather than always assuming tenant-wide scope.
- Shared hooks are small and generally clean up their resources: useClickOutside removes its pointer listener, useDebounce clears its timeout, and useDocumentTitle restores the previous title. useFormErrors centralizes backend field errors and avoids a generic banner when field-specific errors exist.
- AppLayout removes its resize/scroll/key/pointer listeners and clears the logo animation timeout; it preserves sidebar scroll position across shell remounts and has broad navigation tests for role filtering, grouped menus, support-session exclusions, mobile/desktop behavior and keyboard search.
- Navigation configuration reuses tenant route action codes for visibility, and searchNav filters actions by the pages available in the active menu. The server remains the authorization boundary.
- tenantHost validates institution slugs against a DNS-label pattern, uses explicit URL builders for tenant/platform/tunnel navigation, and treats the remembered institution slug as a non-sensitive preference. Tests cover local, production, DuckDNS and Cloudflare tunnel URL construction and corrupted localStorage values.
- Theme preference falls back to system preference when localStorage is unavailable. Global input trimming skips numeric/date/file/checkbox controls, read-only/disabled fields and explicit `data-no-trim` fields; tests cover text, textarea, password and opt-out behavior.
- The batch did not execute tests. The NavSearch implementation's displayed highlighting expression was not assigned a finding because the fetched representation was not sufficient to establish a source defect.

### Progress and verification

- [x] Twenty-five files fully fetched and inspected line by line.
- [x] Three new findings recorded: FE-USERMGMT-005, FE-USERMGMT-006 and FE-LAYOUT-001.
- [x] Tracker inventory, progress, finding references, batch log and next-file pointer updated.
- [ ] Add close/unmount and tenant-context tests for student-family import polling.
- [ ] Add stale-response and tenant/scope-switch tests for the user register.
- [ ] Add a same-hook-instance userId-change test for pinned navigation.
- [ ] Continue with the next shared utility file.

**Last file finished:** `app/src/lib/trimInputs.test.tsx`  
**Next file:** `app/src/lib/trimInputs.ts`  
**Unique inventory progress:** 580 / 746 files (77.75%).  
**Findings logged:** 153.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 123 — Shared utilities, application bootstrap and route authorization/navigation (ROUTE-01)

### Files reviewed

Twenty-five files were fetched from `sprint-3-development` and inspected line by line:

- `app/src/lib/trimInputs.ts`
- `app/src/lib/utils.ts`
- `app/src/main.css`
- `app/src/main.tsx`
- `app/src/routes/ActionGate.test.tsx`
- `app/src/routes/ActionGate.tsx`
- `app/src/routes/PlatformConsoleRoute.test.tsx`
- `app/src/routes/PlatformConsoleRoute.tsx`
- `app/src/routes/PlatformOwnerRoute.test.tsx`
- `app/src/routes/PlatformOwnerRoute.tsx`
- `app/src/routes/PrivateRoute.tsx`
- `app/src/routes/PublicRoute.tsx`
- `app/src/routes/RootEntry.test.tsx`
- `app/src/routes/RouteActionContracts.test.ts`
- `app/src/routes/RouteErrorBoundary.test.tsx`
- `app/src/routes/RouteErrorBoundary.tsx`
- `app/src/routes/RouteTitleListener.test.tsx`
- `app/src/routes/RouteTitleListener.tsx`
- `app/src/routes/Routes.tsx`
- `app/src/routes/StudentFeatureRoutes.tsx`
- `app/src/routes/TenantUserRoute.test.tsx`
- `app/src/routes/TenantUserRoute.tsx`
- `app/src/routes/tenantRouteActions.test.ts`
- `app/src/routes/tenantRouteActions.ts`
- `app/src/services/activeRoleRequired.test.ts`

No application code was changed.

### New findings

**FE-ROUTE-001 — Low — route-title lookup omits parameterized platform detail routes**

- **File:** `app/src/routes/RouteTitleListener.tsx`.
- **Evidence:** The title table matches the platform collection paths `/platform/tenants`, `/platform/invoices`, `/platform/tickets` and `/platform/users`, but does not define corresponding parameterized patterns for the actual detail routes `/platform/tenants/:tenantId`, `/platform/invoices/:invoiceId`, `/platform/tickets/:ticketId` and `/platform/users/:userId`. The route table in `Routes.tsx` registers these detail paths. `getTitleForPath` therefore falls through to the generic `EDU 360` title on those pages.
- **Impact:** Browser-tab and assistive-technology page context is less informative on platform detail pages; users cannot distinguish the active detail view from an unknown route by its document title.
- **Recommendation:** Add parameterized title patterns for the registered detail routes (and tests for each), keeping the more specific patterns ahead of collection patterns if any future patterns overlap.

### Existing finding cross-reference

- `ActionGate.tsx` immediately renders children for an active support session when the route permits the support bypass; it intentionally denies confidential grievance actions and honors `allowSupportSession={false}`. This route-level behavior is consistent with the previously recorded support-session review. The earlier audit already notes that the Axios layer does not establish a generic write-method blocker, so this batch does not duplicate that finding or claim that route visibility alone proves a backend authorization bypass.
- `PrivateRoute.tsx` permits a support session to pass its signed-in check and delegates route-specific exclusions to `ActionGate`; first-time password change is skipped for support sessions. The backend remains the security boundary.
- `PlatformConsoleRoute` separates console entry (platform identity) from per-page action checks; `PlatformOwnerRoute` restricts role-preview routes to `PRODUCT_OWNER`.
- `TenantUserRoute` checks for a tenant identity before rendering self-service. `UniversityAdminRoute` additionally redirects student/guardian identities away from most administrative routes, with explicit student-facing exceptions.
- `tenantRouteActions.ts` centralizes route action sets; route-action tests assert selected mappings and a static role/action contract. These tests do not replace backend endpoint authorization.
- RootEntry tests cover shared landing-host behavior, tenant subdomains, Cloudflare quick tunnels and authentication redirects. Route error-boundary tests cover chunk failures and reload behavior. Input trimming is installed once at bootstrap and removes listeners through the returned cleanup function; the utility tests cover opted-out and non-text input types.

### Positive controls and observations

- ActionGate distinguishes permission-loading, permission-fetch failure, denied and allowed states; retry invokes permission reload. Tests cover these states and support-session exclusion for confidential grievances.
- Platform console tests cover platform-role entry, per-page denial, server-provided action permissions overriding standard role defaults, and non-platform redirection.
- PlatformOwnerRoute tests verify Product Owner access and redirect platform-admin/tenant identities away from role preview.
- RootEntry regression tests cover landing behavior on localhost and Cloudflare quick tunnels, tenant-subdomain login redirection, and authentication requirements for student/guardian portal/payment routes.
- RouteErrorBoundary catches lazy chunk errors and offers a reload action; its tests cover normal rendering, chunk failure and Suspense/lazy success.
- RouteTitleListener restores the prior document title during effect cleanup and has baseline tests for platform collection/common routes and unknown-route fallback.
- TenantUserRoute denies a platform identity without a tenant ID; tests cover student, guardian, staff and platform identity cases.
- The global CSS adds high-contrast and forced-colors focus affordances. The shared `cn` helper is a thin `clsx` wrapper.
- `main.tsx` initializes theme and input trimming, installs Axios response interceptors before auth bootstrap, and clears auth/permission state for unauthenticated startup. The HMR disconnect handler intentionally suppresses a reload that would otherwise discard mobile form state.

### Progress and verification

- [x] Twenty-five files fully fetched and inspected line by line.
- [x] One new finding recorded: FE-ROUTE-001.
- [x] Tracker inventory, progress, finding references, batch log and next-file pointer updated.
- [ ] Add document-title tests for parameterized platform detail routes.
- [ ] Continue with the active-role-required service implementation and remaining API/authentication service files.

**Last file finished:** `app/src/services/activeRoleRequired.test.ts`  
**Next file:** `app/src/services/activeRoleRequired.ts`  
**Unique inventory progress:** 605 / 746 files (81.10%).  
**Findings logged:** 154.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.


## Section 124 — Authentication services, API infrastructure and Redux session state (SERVICE-01)

### Files reviewed

Twenty-five files were fetched from `sprint-3-development` and inspected line by line:

- `app/src/services/activeRoleRequired.ts`
- `app/src/services/apiHelper.test.ts`
- `app/src/services/apiHelper.ts`
- `app/src/services/authManager.test.ts`
- `app/src/services/authManager.tsx`
- `app/src/services/axios.ts`
- `app/src/services/axiosInterceptor.ts`
- `app/src/services/bootstrapAuth.tsx`
- `app/src/services/browserId.ts`
- `app/src/services/forceLogout.ts`
- `app/src/services/inactivityTracker.ts`
- `app/src/services/index.ts`
- `app/src/services/logoutNotice.ts`
- `app/src/services/modules/authService.tsx`
- `app/src/services/modules/index.ts`
- `app/src/services/sessionCleanup.ts`
- `app/src/services/tokenStorage.ts`
- `app/src/services/trialNotice.ts`
- `app/src/store/hooks.tsx`
- `app/src/store/index.tsx`
- `app/src/store/slices/authSlice.test.ts`
- `app/src/store/slices/authSlice.ts`
- `app/src/store/slices/index.ts`
- `app/src/store/slices/notificationsSlice.ts`
- `app/src/store/slices/platformPermissionsSlice.ts`

No application code was changed.

### New findings

No new findings were raised in this batch. The review did identify several controls and cross-references that should remain explicit:

- **Support-session expiry:** `axios.ts` and `axiosInterceptor.ts` both treat a missing expiry as active. This is the same missing/malformed-expiry issue already recorded as FE-SUPPORT-003 in the support-session batch; it is not duplicated here.
- **Password-change session invalidation:** The frontend `changePassword` path refreshes the current tab's token and keeps the current session. This is consistent with the previously recorded AUTH-C01 backend/session-lifecycle concern: changing a password does not itself demonstrate termination of other sessions. No new finding is created from this frontend call path.
- **Refresh behavior:** `axiosInterceptor.ts` shares one in-flight refresh promise across concurrent 401 responses, marks each original request as retried, excludes login/refresh/public requests, and locally clears credentials and session-scoped Redux state when refresh fails.
- **Permission bootstrap:** login and session hydration clear prior tenant permissions and trigger a server permission reload for tenant identities. `ActionGate` is responsible for the loading gap; this batch did not establish a stale-permission race.
- **Credential storage:** access and refresh tokens are stored in tab-scoped `sessionStorage`, not localStorage. The source explicitly acknowledges that same-origin JavaScript can read them and that this is not an XSS defense; HttpOnly cookie migration requires coordinated backend work.

### Positive controls and observations

- `activeRoleRequired.ts` recognizes only HTTP 409 with the exact `ACTIVE_ROLE_REQUIRED` code and dispatches a dedicated window event; tests cover exact status/code matching and event delivery.
- `apiHelper.ts` normalizes 401/403/404/409/412/5xx and validation errors, avoids exposing common backend/internal error strings, and supports structured permission-denial details. Tests cover field-level email/phone errors, sensitive-action role-name suppression, and non-403 behavior.
- `authManager.tsx` clears token and Redux session state in logout's finally path, clears stale permission state during login/hydration, and clears the current session locally if password-change token refresh fails. Hydration clears local credentials and identity after a failed `/me` request.
- `axios.ts` rejects requests whose resolved origin differs from the configured API origin, does not forward the normal bearer token to login/refresh bootstrap requests, and scopes a support token to tenant API paths. Production API origin is same-origin; the explicit API base override is development-only.
- `axiosInterceptor.ts` deduplicates concurrent refresh attempts, avoids recursive refresh on login/refresh failures, excludes public requests, and handles password-change-required, active-role-required and trial-expired response signals.
- `authService.tsx` centralizes authentication endpoints and sends the browser identifier header only when a browser ID can be generated/stored. The browser ID is a random per-browser identifier, not an authentication credential; storage failure allows login to proceed without same-browser replacement semantics.
- `inactivityTracker.ts` installs activity listeners and returns cleanup that removes listeners and clears the timeout. `sessionCleanup.ts` clears identity, tenant/platform permissions and notifications together.
- `tokenStorage.ts` removes an old refresh token when a token response intentionally contains none and emits a token-refreshed event after setting tokens. Its source comment correctly notes the XSS limitation of web storage.
- `trialNotice.ts` treats storage as best-effort and still dispatches the event if storage is unavailable. `logoutNotice.ts` uses tab-scoped storage to carry a logout reason across a page reload.
- Redux auth state derives `isAuthenticated` from whether a user object exists; profile updates increment a photo revision to force avatar refresh even when the URL remains constant. Notification reducers update unread state locally and reset the full notification slice on session cleanup. Platform permissions are stored with a user ID and support a failed-load state.

### Progress and verification

- [x] Twenty-five files fully fetched and inspected line by line.
- [x] No new findings added; existing FE-SUPPORT-003 and AUTH-C01 cross-referenced.
- [x] Tracker inventory, progress, batch log and next-file pointer updated.
- [ ] Add malformed/missing support-session expiry regression tests (tracked under FE-SUPPORT-003).
- [ ] Add explicit cross-session password-change invalidation tests (tracked under AUTH-C01).
- [ ] Continue with tenant-permission Redux slice and remaining store/test utilities.

**Last file finished:** `app/src/store/slices/platformPermissionsSlice.ts`  
**Next file:** `app/src/store/slices/tenantPermissionsSlice.test.ts`  
**Unique inventory progress:** 630 / 746 files (84.45%).  
**Findings logged:** 154.  
**Tests:** Inspected only; none executed in this batch.  
**Application code changes:** None.
