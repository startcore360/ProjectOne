# EDU 360 Frontend Audit Tracker

**Repository:** `startcore360/ProjectOne`  
**Branch:** `sprint-3-development` (exclusive; no other branch is in scope)  
**Baseline head:** `e492759a117266ea841ad9ade4e9c7707fed0a68`  
**Scope:** every blob under `app/`, including source, tests, CSS, config, assets, scripts and lockfiles.  
**Mode:** REPORT ONLY. No application code, tests, configuration, assets or lockfiles will be modified.  
**Status rule:** `Read fully` means the complete file content was fetched and inspected line by line. `Findings logged` means that full review is complete and all applicable findings are recorded. File metadata or excerpts alone do not qualify.

## Progress

- Total tracked files: **746**.
- Fully read: **630 / 746** (84.45%), reconciled from unique file-inventory statuses; includes self-profile APIs, role permissions, profile editing, photo upload/cache, device summary, security/backup codes and profile routing.
- Findings logged: **154** new findings to date (FE-DS-001, FE-A11Y-004, FE-PERF-001, FE-STATE-001, FE-ERROR-001, FE-ERROR-002, FE-DATA-001, FE-DATA-002, FE-DATA-003, FE-STATE-002, FE-STATE-003, FE-ERROR-004, FE-PERF-003, FE-VALIDATION-001, FE-DATA-004, FE-DATA-005, FE-APPROVAL-001, FE-UX-001, FE-SECURITY-001, FE-PERF-004, FE-DATA-006, FE-STATE-005, FE-DATA-007, FE-PERF-005, FE-STATE-008, FE-DATA-008, FE-MOD-001, FE-STATE-006, FE-UX-002, FE-DATA-009, FE-STATE-009, FE-API-001, FE-ERROR-006, FE-STATE-010, FE-STATE-011, FE-UX-003, FE-STATE-012, FE-DATA-013, FE-STATE-013, FE-STATE-014, FE-GOV-001, FE-GOV-002, FE-GOV-003, FE-PERF-006, FE-ROLE-001, FE-STAFF-001, FE-STATE-015, FE-ROLLOVER-001, FE-UX-004, FE-DATA-014, FE-DATA-015, FE-STATE-016, FE-INST-001, FE-SECURITY-002, FE-STATE-017, FE-STAFF-002, FE-STAFF-003, FE-SECURITY-003, FE-STAFF-004, FE-PERF-007, FE-STATE-018, FE-ERROR-007, FE-STAFF-005, FE-APPROVAL-002, FE-APPROVAL-003, FE-STATE-019, FE-STATE-022, FE-LEAVE-001, FE-STATE-023, FE-STAFF-006, FE-STAFF-007, FE-ERROR-008, FE-SUPPORT-001, FE-SUPPORT-002, FE-STATE-024, FE-CSS-001, FE-UX-006, FE-LANDING-001, FE-SECURITY-004, FE-PERF-009, FE-LIVE-001, FE-PERF-010, FE-SECURITY-005, FE-PAYROLL-001, FE-PAYROLL-002, FE-PAYROLL-003, FE-PAYROLL-004, FE-PAYROLL-005, FE-PAYROLL-006, FE-PLATFORM-001, FE-PLATFORM-003, FE-PLATFORM-004, FE-PLATFORM-005, FE-BILLING-001, FE-BILLING-002, FE-BILLING-003, FE-BILLING-004, FE-PLATFORM-006, FE-PLATFORM-007, FE-PLATFORM-008, FE-PLATFORM-009, FE-PLATFORM-011, FE-PLATFORM-013, FE-PLATFORM-014, FE-PLATFORM-015, FE-PLATFORM-016, FE-PLATFORM-017, FE-BILLING-005, FE-BILLING-006, FE-BILLING-007, FE-PLATFORM-018, FE-PLATFORM-019, FE-SECURITY-006, FE-PLATFORM-020, FE-SECURITY-007, FE-SECURITY-008, FE-SECURITY-009 and FE-SECURITY-010, FE-PLATFORM-021, FE-PLATFORM-022, FE-PLATFORM-023, FE-PLATFORM-024, FE-PLATFORM-025, FE-PLATFORM-026, FE-PLATFORM-027, FE-PLATFORM-028, FE-PLATFORM-030 and FE-PLATFORM-031 and FE-SECURITY-011, FE-SECURITY-012, FE-SECURITY-013 and FE-PROFILE-001, FE-REPORT-001, FE-SELF-001, FE-SELF-002, FE-CHECKIN-001, FE-CHECKIN-002 and FE-CHECKIN-003, FE-STAFF-001 and FE-STAFF-002, FE-STUDENT-001 through FE-STUDENT-006, FE-SUPPORT-003, FE-USERMGMT-001 through FE-USERMGMT-006, FE-LAYOUT-001, FE-ROUTE-001); FE-A11Y-003 remains an existing cross-reference.
- Last file finished: `app/src/store/slices/platformPermissionsSlice.ts`.
- Next file in the prioritized frontend sequence: `app/src/store/slices/tenantPermissionsSlice.test.ts`.
- Binary assets: recorded individually; line-by-line reading is inapplicable to binary formats. Their metadata and source references must still be inspected and the exact limitation recorded.

## Batch log

| Batch | Files fully read | Outcome |
|---|---:|---|
| DS-01 | 15 | Token foundation and 14 shared components inspected; no application code changed. |
| DS-02 | 1 | Complete 4,885-line component stylesheet reviewed; FE-DS-001 recorded. |
| DS-03 | 3 | ActionMenu test/component and AppLoader reviewed; FE-A11Y-004 recorded. |
| DS-04 | 4 | ConfirmDialog and DataTable tests/components reviewed; existing FE-A11Y-003 cross-referenced. |
| DS-05 | 6 | DateField test, JsonDocumentBuilder, MetricCard test/component and Modal test/component reviewed; no new confirmed finding. |
| DS-06 | 6 | Notice, Pagination, PhoneField test/component, ReasonDialog and SampleNote reviewed; no new confirmed finding. |
| DS-07 | 10 | SearchBox, SelectField, ShareMenu test/component, Skeleton CSS/test/component, Spinner and StatusBadge test/component reviewed; keyboard focus restoration in ShareMenu flagged for consumer validation. |
| DS-08 | 8 | Tabs, TextAreaField, TextField and Toast/ToastHost implementations and tests reviewed; Toast manual-dismiss timer lifecycle and Tabs active-disabled state flagged for validation. |
| DS-09 | 5 | Form control tests, validation helpers, component barrel exports, phone validation and toast registry reviewed; validation coverage and toast eviction/dismissal lifecycle flagged for follow-up. |
| ROOT-01 | 10 | Design-system root export and nine app-root environment/tooling files reviewed; API-host configuration and Lighthouse thresholds documented; no confirmed defects. |
| ROOT-02A | 15 | README, Playwright audit script, ESLint, HTML shell, full 5,789-line lockfile, package manifest, ZIP report archive and eight PNGs reviewed; audit script's documented sign-out is not invoked; binary limitations recorded. |
| ROOT-03 | 25 | Next 25 Playwright PNG assets fetched; valid PNG signatures, dimensions and byte sizes recorded; metadata-only review, no pixel-level conclusions. |
| ROOT-04 | 25 | Reports-light, role-templates, roles, security-policy and support screenshot assets fetched; valid PNG signatures, dimensions and byte sizes recorded; metadata-only review. |
| ROOT-05 | 25 | 24 tenant, ticket, usage-counts and users PNGs metadata-reviewed; full report.json parsed (108 captures, aggregate counters and console errors reviewed). |
| ROOT-06 | 25 | Timestamped/latest Markdown and JSON reports, PostCSS/robots/app root/logo, eight public/preview assets and common components reviewed; clipboard feedback and dropped-file type handling retained as validation candidates. |
| ROOT-07 | 25 | Person role/account controls, academic pickers, timetable grid and tests, feedback wrappers, shared exports, role switcher and legacy UI adapters reviewed; no new finding ID assigned; duplicate warning-region IDs, silent async failures and print/export input handling retained for targeted validation. |
| DS-10 | 25 | Remaining shared UI adapters and design-system primitives reviewed, including full 4,885-line component stylesheet, ActionMenu, DataTable, forms, document builder, metrics and dialog tests; existing FE-DS-001, FE-A11Y-003 and FE-A11Y-004 cross-referenced; no new finding ID assigned. |
| ACAD-01 | 25 | Academic tests, shared dialogs, timetable generation, attendance workflows, assignment grading, exam scheduling, hall tickets, homework compliance and report-card viewing reviewed; six new findings recorded; report-only, no code changes. |
| ACAD-02 | 6 | Results/marksheet publication, student medical exemption, append-only record correction and timetable grid workflows plus timetable tests reviewed; four new findings recorded; no application code changed. |
| ADM-01 | 9 | Admission-cycle setup, enquiry/checklist management, applicant portal, scrutiny, merit ranking and approval controls reviewed with their tests; four new findings recorded; report-only. |
| ROLE-SELF-01 | 25 | Institution identity helpers, platform releases/reports, role-preview catalogue and self-service leave/notice workflows reviewed with tests; three new findings recorded for report request races and tenant-context state isolation; report-only. |
| SESSION-01 | 8 | Session API, device card/labels, sessions page, styles and tests reviewed; no new confirmed finding; report-only. |
| CHECKIN-01 | 13 | Staff self-check-in, geolocation/camera capture, campus location configuration, map provider and reviewer workflows plus tests reviewed; three findings logged for stale tenant/institution response state and cross-context submissions; report-only. |
| STAFF-01 | 4 | Staff appraisal and attendance check-in/register/monthly report/rules screens, stylesheet and tests reviewed; two findings logged for stale institution-context responses and selections; attendance-rules request-version guard verified; report-only. |
| STUDENT-01 | 12 | Student API, directory/detail pages, add/import/guardian workflows, academic/fees/overview tabs, picker and adjacent tests reviewed line by line; six findings logged for stale student/context state, import context, and non-atomic guardian preference creation; report-only. |
| SUPPORT-02 | 5 | Support-session banner, hook, dashboard, key constants and banner tests reviewed line by line; one finding logged for missing/invalid expiry metadata leaving the client in support mode; report-only. |
| USERMGMT-01 | 25 | User-management API services, guardian/child scope controls, student onboarding/detail panels, bulk upload and account-creation/credential dialogs plus adjacent tests reviewed line by line; four findings logged for stale context, asynchronous option races and confidential credential handling; report-only. |
| LAYOUT-01 | 25 | Remaining user-management import/limit/page components, shared hooks, app shell, navigation search/configuration, tenant-host and theme utilities reviewed line by line; three findings logged for import lifecycle, stale user-list requests and user-specific pinned navigation state; report-only. |
| ROUTE-01 | 25 | Shared input utilities, application entry/styles, route guards, root routing, route-action contracts, title listener and route error handling reviewed line by line; one low-severity route-title coverage finding recorded; support-session route bypass cross-referenced to prior finding; report-only. |
| SERVICE-01 | 25 | Active-role event, API error normalization, auth lifecycle, Axios request/response interceptors, browser ID, inactivity/logout helpers, token storage, session cleanup, Redux store and auth/notification/platform-permission slices reviewed line by line; no new findings; report-only. |

## File inventory

| path | purpose | module | type | status | finding IDs |
|---|---|---|---|---|---|
| `app/.audit-login.example.json` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.env` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.env.development` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.env.example` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.env.production` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.gitignore` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.lighthouserc.cjs` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.prettierignore` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/.prettierrc.json` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/README.md` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/edu360-playwright-audit.mjs` | Application source/support file; exact responsibility to be established during full read | app-root | logic | Read fully | — |
| `app/eslint.config.js` | Build, tooling or package configuration | app-root | logic | Read fully | — |
| `app/index.html` | Application source/support file; exact responsibility to be established during full read | app-root | config | Read fully | — |
| `app/package-lock.json` | Build, tooling or package configuration | app-root | config | Read fully | — |
| `app/package.json` | Build, tooling or package configuration | app-root | config | Read fully | — |
| `app/playwright-report/edu360-audit.zip` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary zip asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-1366x768.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-1440x900.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-dark-390x844.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-1366x768.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-1440x900.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/login-light-390x844.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-1366x768.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-1440x900.png` | Binary/static asset; inspect metadata and references; bytes not line-readable; exact limitation: binary png asset has no source lines | playwright-report | style | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-dark-390x844.png` | Binary PNG metadata inspected (380×2695); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-light-1366x768.png` | Binary PNG metadata inspected (1356×1329); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-light-1440x900.png` | Binary PNG metadata inspected (1430×1307); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform-light-390x844.png` | Binary PNG metadata inspected (380×2695); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-dark-1366x768.png` | Binary PNG metadata inspected (1356×2963); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-dark-1440x900.png` | Binary PNG metadata inspected (1430×2955); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-dark-390x844.png` | Binary PNG metadata inspected (380×10440); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-light-1366x768.png` | Binary PNG metadata inspected (1356×2962); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-light-1440x900.png` | Binary PNG metadata inspected (1430×2955); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_audit-light-390x844.png` | Binary PNG metadata inspected (380×10462); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-dark-1366x768.png` | Binary PNG metadata inspected (1366×768); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-dark-1440x900.png` | Binary PNG metadata inspected (1440×900); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-dark-390x844.png` | Binary PNG metadata inspected (390×844); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-light-1366x768.png` | Binary PNG metadata inspected (1366×768); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-light-1440x900.png` | Binary PNG metadata inspected (1440×900); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_backup-status-light-390x844.png` | Binary PNG metadata inspected (390×844); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-dark-1366x768.png` | Binary PNG metadata inspected (1366×768); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-dark-1440x900.png` | Binary PNG metadata inspected (1440×900); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-dark-390x844.png` | Binary PNG metadata inspected (390×844); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-light-1366x768.png` | Binary PNG metadata inspected (1366×768); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-light-1440x900.png` | Binary PNG metadata inspected (1440×900); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_data-protection-light-390x844.png` | Binary PNG metadata inspected (390×844); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-dark-1366x768.png` | Binary PNG metadata inspected (1356×1196); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-dark-1440x900.png` | Binary PNG metadata inspected (1430×1176); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-dark-390x844.png` | Binary PNG metadata inspected (380×3582); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-light-1366x768.png` | Binary PNG metadata inspected (1356×1196; 185,423 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-light-1440x900.png` | Binary PNG metadata inspected (1430×1176; 193,993 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_integration-types-light-390x844.png` | Binary PNG metadata inspected (380×3582; 241,821 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-dark-1366x768.png` | Binary PNG metadata inspected (1356×1379; 214,157 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-dark-1440x900.png` | Binary PNG metadata inspected (1430×1379; 223,018 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-dark-390x844.png` | Binary PNG metadata inspected (380×4517; 255,661 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-light-1366x768.png` | Binary PNG metadata inspected (1356×1379; 214,705 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-light-1440x900.png` | Binary PNG metadata inspected (1430×1379; 222,982 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_invoices-light-390x844.png` | Binary PNG metadata inspected (380×4517; 258,544 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-dark-1366x768.png` | Binary PNG metadata inspected (1356×3419; 387,595 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-dark-1440x900.png` | Binary PNG metadata inspected (1430×3364; 301,639 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-dark-390x844.png` | Binary PNG metadata inspected (380×9173; 468,570 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-light-1366x768.png` | Binary PNG metadata inspected (1356×3419; 392,985 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-light-1440x900.png` | Binary PNG metadata inspected (1430×3364; 305,966 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_plans-light-390x844.png` | Binary PNG metadata inspected (380×9173; 471,245 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-dark-1366x768.png` | Binary PNG metadata inspected (1356×1373; 214,340 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-dark-1440x900.png` | Binary PNG metadata inspected (1430×1373; 221,452 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-dark-390x844.png` | Binary PNG metadata inspected (380×4174; 247,292 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-light-1366x768.png` | Binary PNG metadata inspected (1356×1373; 213,607 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-light-1440x900.png` | Binary PNG metadata inspected (1430×1373; 220,704 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_releases-light-390x844.png` | Binary PNG metadata inspected (380×4174; 249,978 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-dark-1366x768.png` | Binary PNG metadata inspected (1366×768; 113,763 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-dark-1440x900.png` | Binary PNG metadata inspected (1440×900; 114,708 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-dark-390x844.png` | Binary PNG metadata inspected (380×1349; 94,790 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-light-1366x768.png` | Binary PNG metadata inspected (1366×768; 114,589 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-light-1440x900.png` | Binary PNG metadata inspected (1440×900; 115,314 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_reports-light-390x844.png` | Binary PNG metadata inspected (380×1349; 96,465 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-dark-1366x768.png` | Binary PNG metadata inspected (1356×1111; 177,545 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-dark-1440x900.png` | Binary PNG metadata inspected (1430×1111; 183,260 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-dark-390x844.png` | Binary PNG metadata inspected (380×3469; 208,350 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-light-1366x768.png` | Binary PNG metadata inspected (1356×1111; 176,573 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-light-1440x900.png` | Binary PNG metadata inspected (1430×1111; 181,801 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_role-templates-light-390x844.png` | Binary PNG metadata inspected (380×3469; 208,697 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-dark-1366x768.png` | Binary PNG metadata inspected (1356×1435; 181,973 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-dark-1440x900.png` | Binary PNG metadata inspected (1430×1435; 188,568 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-dark-390x844.png` | Binary PNG metadata inspected (380×3679; 213,353 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-light-1366x768.png` | Binary PNG metadata inspected (1356×1435; 181,292 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-light-1440x900.png` | Binary PNG metadata inspected (1430×1435; 187,033 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_roles-light-390x844.png` | Binary PNG metadata inspected (380×3679; 214,459 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-dark-1366x768.png` | Binary PNG metadata inspected (1356×1549; 232,972 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-dark-1440x900.png` | Binary PNG metadata inspected (1430×1549; 243,158 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-dark-390x844.png` | Binary PNG metadata inspected (380×4190; 263,713 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-light-1366x768.png` | Binary PNG metadata inspected (1356×1549; 233,750 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-light-1440x900.png` | Binary PNG metadata inspected (1430×1549; 244,185 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_security-policy-light-390x844.png` | Binary PNG metadata inspected (380×4190; 265,854 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-dark-1366x768.png` | Binary PNG metadata inspected (1366×768; 78,134 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-dark-1440x900.png` | Binary PNG metadata inspected (1440×900; 87,373 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-dark-390x844.png` | Binary PNG metadata inspected (390×844; 51,364 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-light-1366x768.png` | Binary PNG metadata inspected (1366×768; 78,817 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-light-1440x900.png` | Binary PNG metadata inspected (1440×900; 88,077 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_support-light-390x844.png` | Binary PNG metadata inspected (390×844; 51,982 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-dark-1366x768.png` | Binary PNG metadata inspected (1356×2015; 289,925 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-dark-1440x900.png` | Binary PNG metadata inspected (1430×1805; 289,491 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-dark-390x844.png` | Binary PNG metadata inspected (380×5781; 347,150 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-light-1366x768.png` | Binary PNG metadata inspected (1356×2015; 289,331 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-light-1440x900.png` | Binary PNG metadata inspected (1430×1805; 288,504 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tenants-light-390x844.png` | Binary PNG metadata inspected (380×5781; 347,693 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-dark-1366x768.png` | Binary PNG metadata inspected (1356×2078; 341,071 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-dark-1440x900.png` | Binary PNG metadata inspected (1430×1806; 345,484 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-dark-390x844.png` | Binary PNG metadata inspected (380×5907; 391,957 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-light-1366x768.png` | Binary PNG metadata inspected (1356×2078; 338,983 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-light-1440x900.png` | Binary PNG metadata inspected (1430×1806; 343,435 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_tickets-light-390x844.png` | Binary PNG metadata inspected (380×5907; 391,068 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-dark-1366x768.png` | Binary PNG metadata inspected (1366×768; 88,813 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-dark-1440x900.png` | Binary PNG metadata inspected (1440×900; 90,414 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-dark-390x844.png` | Binary PNG metadata inspected (380×1091; 69,181 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-light-1366x768.png` | Binary PNG metadata inspected (1366×768; 89,870 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-light-1440x900.png` | Binary PNG metadata inspected (1440×900; 91,447 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_usage-counts-light-390x844.png` | Binary PNG metadata inspected (380×1091; 70,389 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-dark-1366x768.png` | Binary PNG metadata inspected (1356×1614; 262,186 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-dark-1440x900.png` | Binary PNG metadata inspected (1430×1614; 271,507 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-dark-390x844.png` | Binary PNG metadata inspected (380×4310; 294,255 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-light-1366x768.png` | Binary PNG metadata inspected (1356×1614; 259,192 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-light-1440x900.png` | Binary PNG metadata inspected (1430×1614; 268,036 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/platform_users-light-390x844.png` | Binary PNG metadata inspected (380×4332; 293,490 bytes); visual pixel review and HTML/source linkage not established in this metadata-only pass | playwright-report | style | Metadata reviewed | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/report.json` | Complete Playwright audit report JSON parsed and all 108 viewport/theme findings and aggregate counters inspected | playwright-report | config | Read fully | — |
| `app/playwright-report/edu360-audit/2026-11-19_23-43-52/report.md` | Complete human-readable Playwright report; 108 route/theme/viewport observations and two console errors | playwright-report | config | Read fully | — |
| `app/playwright-report/edu360-audit/latest/report.json` | Complete latest JSON report; same generated snapshot and 108 findings as timestamped report; parsed all records and aggregate counters | playwright-report | util | Read fully | — |
| `app/playwright-report/edu360-audit/latest/report.md` | Complete latest Markdown report; duplicate of timestamped report.md snapshot | playwright-report | util | Read fully | — |
| `app/postcss.config.ts` | PostCSS pipeline configures Tailwind CSS and Autoprefixer | app-root | logic | Read fully | — |
| `app/public/favicon.ico` | ICO binary validated by header; 150 bytes, 1 image entry; metadata only | public | style | Read fully | — |
| `app/public/favicon.svg` | SVG source fetched and inspected; EDU 360 favicon artwork and gradients; 3,325 bytes | public | style | Read fully | — |
| `app/public/robots.txt` | Robots policy disallows all paths for all user agents; deployment-environment suitability requires confirmation | public | logic | Read fully | — |
| `app/public/vite.svg` | SVG source fetched; Vite starter-logo asset, 1,497 bytes | public | style | Read fully | — |
| `app/src/App.css` | One-line app-level stylesheet note; directs styles to semantic design-system tokens | App.css | style | Read fully | — |
| `app/src/App.tsx` | Root React composition: outer Suspense/AppLoader, routes, title listener and ToastHost | App.tsx | UI | Read fully | — |
| `app/src/assets/Edu360Logo.tsx` | Full/mark SVG logo component; generated IDs, accessible title/description for full variant, decorative mark variant | assets/Edu360Logo.tsx | UI | Read fully | — |
| `app/src/assets/platform-previews/login-dark.png` | PNG signature/IHDR validated; 1356×917, 215,111 bytes; metadata-only, no pixel review | assets/platform-previews | style | Read fully | — |
| `app/src/assets/platform-previews/login-light.png` | PNG signature/IHDR validated; 1356×917, 238,058 bytes; metadata-only, no pixel review | assets/platform-previews | style | Read fully | — |
| `app/src/assets/platform-previews/platform-dark.png` | PNG signature/IHDR validated; 1356×1111, 177,545 bytes; metadata-only, no pixel review | assets/platform-previews | style | Read fully | — |
| `app/src/assets/platform-previews/platform-light.png` | PNG signature/IHDR validated; 1356×1111, 176,573 bytes; metadata-only, no pixel review | assets/platform-previews | style | Read fully | — |
| `app/src/assets/react.svg` | SVG source fetched; React/Vite starter asset, 4,126 bytes | assets/react.svg | style | Read fully | — |
| `app/src/components/README.md` | Component organization guidance: reusable domain-independent components; feature UI belongs under features; no placeholder controls | components/README.md | config | Read fully | — |
| `app/src/components/common/DiffTable.tsx` | Simple semantic comparison table with empty state and row headers | components/common | UI | Read fully | — |
| `app/src/components/common/EmergencyContactPanel.tsx` | Loads and edits emergency contact via API; cancellation-safe load effect, edit guard, modal and error states | components/common | UI | Read fully | — |
| `app/src/components/common/FileDrop.test.tsx` | Three tests cover oversized-file rejection/reset, accepted-file callback, and accept-derived helper text | components/common | util | Read fully | — |
| `app/src/components/common/FileDrop.tsx` | File picker/drag-drop with size limit, live filename, helper text and alert; file type enforcement for dropped files is a validation candidate | components/common | UI | Read fully | — |
| `app/src/components/common/PendingCredentials.tsx` | Loads and displays temporary password with Copy/Share; clipboard feedback reports Copied without awaiting/catching write result | components/common | UI | Read fully | — |
| `app/src/components/common/PercentBars.css` | Token-based grid/bar styling with responsive label column and numeric alignment | components/common | style | Read fully | — |
| `app/src/components/common/PercentBars.tsx` | Semantic list of labelled percentage bars; visual width clamps to 0–100 while displayed value is unmodified | components/common | UI | Read fully | — |
| `app/src/components/common/PersonPicker.tsx` | Controlled native select with implicit label and optional designation/department details | components/common | UI | Read fully | — |
| `app/src/components/common/PersonRolesCard.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/SectionPicker.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/SignInAccountCard.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/StatusToggleRoster.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/SubjectAllocationPicker.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/WarningsPanel.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/WeekGrid.test.tsx` | Automated tests for adjacent feature/component | components/common | util | Read fully | — |
| `app/src/components/common/WeekGrid.tsx` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/components.test.tsx` | Automated tests for adjacent feature/component | components/common | util | Read fully | — |
| `app/src/components/common/exportList.ts` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/common/index.ts` | Shared application component | components/common | UI | Read fully | — |
| `app/src/components/feedback/EmptyState.tsx` | Shared application component | components/feedback | UI | Read fully | — |
| `app/src/components/feedback/ErrorState.tsx` | Shared application component | components/feedback | UI | Read fully | — |
| `app/src/components/feedback/NoStaffProfileNotice.tsx` | Shared application component | components/feedback | UI | Read fully | — |
| `app/src/components/feedback/index.ts` | Shared application component | components/feedback | UI | Read fully | — |
| `app/src/components/feedback/noStaffProfile.ts` | Shared application component | components/feedback | UI | Read fully | — |
| `app/src/components/index.ts` | Shared application component | components/index.ts | UI | Read fully | — |
| `app/src/components/layout/PageHeader.tsx` | Shared application component | components/layout | UI | Read fully | — |
| `app/src/components/layout/RoleSwitcher.test.tsx` | Automated tests for adjacent feature/component | components/layout | util | Read fully | — |
| `app/src/components/layout/RoleSwitcher.tsx` | Shared application component | components/layout | UI | Read fully | — |
| `app/src/components/layout/index.ts` | Shared application component | components/layout | UI | Read fully | — |
| `app/src/components/ui/Badge.tsx` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/components/ui/Button.test.tsx` | Automated tests for adjacent feature/component | components/ui | util | Read fully | — |
| `app/src/components/ui/Button.tsx` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/components/ui/Icon.tsx` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/components/ui/Spinner.tsx` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/components/ui/ThemeToggle.tsx` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/components/ui/index.ts` | Shared application component | components/ui | UI | Read fully | — |
| `app/src/design-system/components.css` | Shared design-system tokens, components or utilities | design-system/components.css | style | Findings logged | FE-DS-001 |
| `app/src/design-system/components/ActionMenu.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Findings logged | FE-A11Y-004 |
| `app/src/design-system/components/ActionMenu.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Findings logged | FE-A11Y-004 |
| `app/src/design-system/components/AppLoader.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Badge.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Button.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/CheckboxField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/ConfirmDialog.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/ConfirmDialog.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/DataTable.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/DataTable.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Findings logged | FE-A11Y-003 |
| `app/src/design-system/components/DateField.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/DateField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/DateTimeField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/EmptyState.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/ErrorState.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/JsonDocumentBuilder.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Kicker.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/LinkButton.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/MetricCard.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/MetricCard.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Modal.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/Modal.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Notice.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/PageHeader.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Pagination.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Panel.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/PasswordField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/PermissionDeniedState.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/PhoneField.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/PhoneField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/ReasonDialog.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/SampleNote.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/SearchBox.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/SelectField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/ShareMenu.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/ShareMenu.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Skeleton.css` | Shared design-system tokens, components or utilities | design-system/components | style | Read fully | — |
| `app/src/design-system/components/Skeleton.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/Skeleton.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Spinner.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/StatusBadge.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/StatusBadge.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Tabs.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/Tabs.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/TextAreaField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/TextField.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/TextField.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/Toast.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/Toast.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/ToastHost.tsx` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/__tests__/FormFields.test.tsx` | Automated tests for adjacent feature/component | design-system/components | util | Read fully | — |
| `app/src/design-system/components/formValidation.ts` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/index.ts` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/phoneUtils.ts` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/components/toastRegistry.ts` | Shared design-system tokens, components or utilities | design-system/components | UI | Read fully | — |
| `app/src/design-system/index.ts` | Shared design-system tokens, components or utilities | design-system/index.ts | logic | Read fully | — |
| `app/src/design-system/tokens.css` | Shared design-system tokens, components or utilities | design-system/tokens.css | style | Read fully | — |
| `app/src/features/academic/__tests__/AttendanceRegisterPage.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/__tests__/MarksEntrySheetPage.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/components/ClashWarningToast.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/components/MedicalExemptionModal.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/components/PublishGateBlockModal.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/components/StepInDialog.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/components/StepInDialog.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/components/TimetableGenerationPanel.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/components/TimetableGenerationPanel.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/components/TimetableGenerationReview.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/components/TimetableGenerationWizard.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/pages/AssignmentManagementPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/AssignmentSubmissionReviewPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-ERROR-001 |
| `app/src/features/academic/pages/AttendanceBulkUploadPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/AttendanceCorrectionRequestPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-STATE-001 |
| `app/src/features/academic/pages/AttendanceOversightPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-PERF-001 |
| `app/src/features/academic/pages/AttendanceRegisterPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-PERF-001 |
| `app/src/features/academic/pages/AttendanceShortagePage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/DailyAttendanceSheetPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/ExamSchedulePage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-DATA-001 |
| `app/src/features/academic/pages/HallTicketManagementPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/HomeworkCompliancePage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/MarksEntrySheetPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-DATA-002 |
| `app/src/features/academic/pages/MedicalExemptionReviewPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-ERROR-002 |
| `app/src/features/academic/pages/ReportCardViewerPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/ResultsAndMarksheetPage.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-DATA-003 |
| `app/src/features/academic/pages/StudentMedicalExemptionPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/StudentRecordsCorrectionPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/TimetableGridPage.tsx` | Feature implementation: academic | features/academic | UI | Read fully | — |
| `app/src/features/academic/pages/TimetableGridView.test.tsx` | Automated tests for adjacent feature/component | features/academic | util | Read fully | — |
| `app/src/features/academic/pages/TimetableGridView.tsx` | Feature implementation: academic | features/academic | UI | Findings logged | FE-ERROR-004 |
| `app/src/features/admissions/__tests__/AdmissionCyclesPage.test.tsx` | Automated tests for adjacent feature/component | features/admissions | util | Read fully | — |
| `app/src/features/admissions/__tests__/ApplicantPortalPage.test.tsx` | Automated tests for adjacent feature/component | features/admissions | util | Read fully | — |
| `app/src/features/admissions/__tests__/MeritListGenerationPage.test.tsx` | Automated tests for adjacent feature/component | features/admissions | util | Read fully | — |
| `app/src/features/admissions/components/AdmissionEnquiryPanel.tsx` | Feature implementation: admissions | features/admissions | UI | Findings logged | FE-PERF-003 |
| `app/src/features/admissions/components/MeritApprovalModal.tsx` | Feature implementation: admissions | features/admissions | UI | Read fully | — |
| `app/src/features/admissions/pages/AdmissionCyclesPage.tsx` | Feature implementation: admissions | features/admissions | UI | Findings logged | FE-VALIDATION-001 |
| `app/src/features/admissions/pages/ApplicantPortalPage.tsx` | Feature implementation: admissions | features/admissions | UI | Read fully | — |
| `app/src/features/admissions/pages/ApplicationScrutinyPage.tsx` | Feature implementation: admissions | features/admissions | UI | Findings logged | FE-DATA-005 |
| `app/src/features/admissions/pages/MeritListGenerationPage.tsx` | Feature implementation: admissions | features/admissions | UI | Findings logged | FE-DATA-004 |
| `app/src/features/approvals/pages/ApprovalInboxPage.tsx` | Feature implementation: approvals | features/approvals | UI | Findings logged | FE-APPROVAL-001 |
| `app/src/features/auth/components/AuthenticatorSetup.css` | Feature implementation: auth | features/auth | style | Read fully | — |
| `app/src/features/auth/components/AuthenticatorSetup.test.tsx` | Automated tests for adjacent feature/component | features/auth | util | Read fully | — |
| `app/src/features/auth/components/AuthenticatorSetup.tsx` | Feature implementation: auth | features/auth | UI | Read fully | — |
| `app/src/features/auth/components/BackupCodes.css` | Feature implementation: auth | features/auth | style | Read fully | — |
| `app/src/features/auth/components/BackupCodes.tsx` | Feature implementation: auth | features/auth | UI | Read fully | — |
| `app/src/features/auth/components/BackupCodesSection.tsx` | Feature implementation: auth | features/auth | UI | Findings logged | FE-UX-001 |
| `app/src/features/auth/components/MfaRecovery.test.tsx` | Automated tests for adjacent feature/component | features/auth | util | Read fully | — |
| `app/src/features/auth/components/MfaResetDialog.tsx` | Feature implementation: auth | features/auth | UI | Read fully | — |
| `app/src/features/auth/components/authenticatorLink.ts` | Feature implementation: auth | features/auth | UI | Read fully | — |
| `app/src/features/auth/pages/ChangePasswordPage.test.tsx` | Automated tests for adjacent feature/component | features/auth | util | Read fully | — |
| `app/src/features/auth/pages/ChangePasswordPage.tsx` | Feature implementation: auth | features/auth | UI | Read fully | — |
| `app/src/features/auth/pages/LoginPage.test.tsx` | Automated tests for adjacent feature/component | features/auth | util | Read fully | — |
| `app/src/features/auth/pages/LoginPage.tsx` | Feature implementation: auth | features/auth | UI | Findings logged | FE-SECURITY-001 |
| `app/src/features/auth/serverMessage.ts` | Feature implementation: auth | features/auth | logic | Read fully | — |
| `app/src/features/branding/TrialExpiredBanner.test.tsx` | Automated tests for adjacent feature/component | features/branding | util | Read fully | — |
| `app/src/features/branding/TrialExpiredBanner.tsx` | Feature implementation: branding | features/branding | UI | Read fully | — |
| `app/src/features/branding/useTenantBranding.test.ts` | Automated tests for adjacent feature/component | features/branding | util | Read fully | — |
| `app/src/features/branding/useTenantBranding.ts` | Feature implementation: branding | features/branding | logic | Read fully | — |
| `app/src/features/campus-operations/api/campusOperationsApi.ts` | Feature implementation: campus-operations | features/campus-operations | logic | Read fully | — |
| `app/src/features/campus-operations/pages/C16ScreenCopyAndStateContract.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/ExecutiveDashboardPage.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/ExecutiveDashboardPage.tsx` | Feature implementation: campus-operations | features/campus-operations | UI | Read fully | — |
| `app/src/features/campus-operations/pages/LibraryCatalogPage.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/LibraryCatalogPage.tsx` | Feature implementation: campus-operations | features/campus-operations | UI | Findings logged | FE-PERF-004 / FE-DATA-006 |
| `app/src/features/campus-operations/pages/MessageComposerPage.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/MessageComposerPage.tsx` | Feature implementation: campus-operations | features/campus-operations | UI | Read fully | — |
| `app/src/features/campus-operations/pages/NoticeBulletinPage.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/NoticeBulletinPage.tsx` | Feature implementation: campus-operations | features/campus-operations | UI | Read fully | — |
| `app/src/features/campus-operations/pages/TransportRoutePage.test.tsx` | Automated tests for adjacent feature/component | features/campus-operations | util | Read fully | — |
| `app/src/features/campus-operations/pages/TransportRoutePage.tsx` | Feature implementation: campus-operations | features/campus-operations | UI | Findings logged | FE-STATE-005 / FE-DATA-007 |
| `app/src/features/community/api/communityApi.ts` | Feature implementation: community | features/community | logic | Read fully | — |
| `app/src/features/community/pages/CommunityPage.test.tsx` | Automated tests for adjacent feature/component | features/community | util | Read fully | — |
| `app/src/features/community/pages/CommunityPage.tsx` | Feature implementation: community | features/community | UI | Findings logged | FE-PERF-005 / FE-STATE-008 / FE-DATA-008 / FE-MOD-001 |
| `app/src/features/dashboard/api/dashboardService.ts` | Feature implementation: dashboard | features/dashboard | logic | Read fully | — |
| `app/src/features/dashboard/components/AdminOverview.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/components/DashboardPanel.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/components/EngagementPanels.test.tsx` | Automated tests for adjacent feature/component | features/dashboard | util | Read fully | — |
| `app/src/features/dashboard/components/EngagementPanels.tsx` | Feature implementation: dashboard | features/dashboard | UI | Findings logged | FE-STATE-006 |
| `app/src/features/dashboard/components/GenericWorkspace.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/components/RolePortalFeed.test.tsx` | Automated tests for adjacent feature/component | features/dashboard | util | Read fully | — |
| `app/src/features/dashboard/components/RolePortalFeed.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/components/RoleWorkspace.test.tsx` | Automated tests for adjacent feature/component | features/dashboard | util | Read fully | — |
| `app/src/features/dashboard/components/RoleWorkspace.tsx` | Feature implementation: dashboard | features/dashboard | UI | Findings logged | FE-DATA-009 |
| `app/src/features/dashboard/components/SetupGuideCard.test.tsx` | Automated tests for adjacent feature/component | features/dashboard | util | Read fully | — |
| `app/src/features/dashboard/components/SetupGuideCard.tsx` | Feature implementation: dashboard | features/dashboard | UI | Findings logged | FE-UX-002 |
| `app/src/features/dashboard/components/StudentDashboard.test.tsx` | Automated tests for adjacent feature/component | features/dashboard | util | Read fully | — |
| `app/src/features/dashboard/components/StudentDashboard.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/components/index.ts` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dashboard/pages/DashboardPage.tsx` | Feature implementation: dashboard | features/dashboard | UI | Read fully | — |
| `app/src/features/dataprotection/TenantDataProtectionPage.css` | Feature implementation: dataprotection | features/dataprotection | style | Read fully | — |
| `app/src/features/dataprotection/TenantDataProtectionPage.test.tsx` | Automated tests for adjacent feature/component | features/dataprotection | util | Read fully | — |
| `app/src/features/dataprotection/TenantDataProtectionPage.tsx` | Feature implementation: dataprotection | features/dataprotection | UI | Findings logged | FE-STATE-009 |
| `app/src/features/dataprotection/tenantDataProtectionService.ts` | Feature implementation: dataprotection | features/dataprotection | logic | Read fully | — |
| `app/src/features/documents/api/documentsApi.ts` | Feature implementation: documents | features/documents | logic | Findings logged | FE-API-001 |
| `app/src/features/documents/components/PrintableCertificate.tsx` | Feature implementation: documents | features/documents | UI | Read fully | — |
| `app/src/features/documents/components/PrintableIdCard.tsx` | Feature implementation: documents | features/documents | UI | Read fully | — |
| `app/src/features/documents/pages/CertificateRequestPage.tsx` | Feature implementation: documents | features/documents | UI | Findings logged | FE-ERROR-006 / FE-STATE-010 |
| `app/src/features/documents/pages/IdCardManagementPage.tsx` | Feature implementation: documents | features/documents | UI | Findings logged | FE-UX-003 |
| `app/src/features/documents/pages/PublicCertificateVerificationPage.tsx` | Feature implementation: documents | features/documents | UI | Findings logged | FE-STATE-011 |
| `app/src/features/finance/__tests__/FeePaymentPortalPage.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/__tests__/FeeStructureManagementPage.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/__tests__/PrintableFeeReceipt.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/__tests__/RazorpayCheckoutModal.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/__tests__/StudentFeeInvoicesPage.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/components/FeeHandoverPanel.test.tsx` | Automated tests for adjacent feature/component | features/finance | util | Read fully | — |
| `app/src/features/finance/components/FeeHandoverPanel.tsx` | Feature implementation: finance | features/finance | UI | Read fully | — |
| `app/src/features/finance/components/PrintableFeeReceipt.tsx` | Feature implementation: finance | features/finance | UI | Read fully | — |
| `app/src/features/finance/components/RazorpayCheckoutModal.tsx` | Feature implementation: finance | features/finance | UI | Read fully | — |
| `app/src/features/finance/components/StaffInvoiceList.tsx` | Feature implementation: finance | features/finance | UI | Findings logged | FE-STATE-014 |
| `app/src/features/finance/pages/FeePaymentPortalPage.tsx` | Feature implementation: finance | features/finance | UI | Findings logged | FE-STATE-012 / FE-DATA-013 |
| `app/src/features/finance/pages/FeeStructureManagementPage.tsx` | Feature implementation: finance | features/finance | UI | Findings logged | FE-STATE-013 |
| `app/src/features/finance/pages/StudentFeeInvoicesPage.tsx` | Feature implementation: finance | features/finance | UI | Findings logged | FE-STATE-012 |
| `app/src/features/governance/__tests__/GrievanceCaseManagementPage.test.tsx` | Automated tests for adjacent feature/component | features/governance | util | Read fully | — |
| `app/src/features/governance/api/governanceApi.ts` | Feature implementation: governance | features/governance | logic | Read fully | — |
| `app/src/features/governance/components/HearingMinutesModal.tsx` | Feature implementation: governance | features/governance | UI | Findings logged | FE-GOV-003 |
| `app/src/features/governance/pages/DisciplinaryIncidentManagementPage.tsx` | Feature implementation: governance | features/governance | UI | Findings logged | FE-GOV-001 / FE-GOV-002 |
| `app/src/features/governance/pages/GrievanceCaseManagementPage.tsx` | Feature implementation: governance | features/governance | UI | Findings logged | FE-GOV-001 / FE-GOV-002 / FE-PERF-006 |
| `app/src/features/institution-admin/api/academicHierarchyApi.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/academicService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/academicYearRolloverService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/approvalDelegationService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/institutionService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/leaveApproverService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/roleAssignmentService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/rolldownService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/staffImportService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/staffLeaveCalendarService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/staffLeavePolicyService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/staffReadinessService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/staffService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/api/termLockService.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/components/IdFormatField.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/IdFormatField.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/InstitutionPicker.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/InstitutionPicker.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/RoleChecklist.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-ROLE-001 |
| `app/src/features/institution-admin/components/RoleSelect.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/RoleSelect.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/StaffPicker.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STAFF-001 |
| `app/src/features/institution-admin/components/academic/AcademicSchedulePanel.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STATE-015 |
| `app/src/features/institution-admin/components/academic/AcademicYearRolloverWizard.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-ROLLOVER-001 |
| `app/src/features/institution-admin/components/academic/AddAcademicSessionModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/academic/AddDepartmentModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-UX-004 |
| `app/src/features/institution-admin/components/academic/AddMasterEventModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-DATA-014 |
| `app/src/features/institution-admin/components/academic/AddProgramModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-DATA-015 |
| `app/src/features/institution-admin/components/academic/AllocateSubjectModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/academic/PromotionRunModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/academic/PromotionWorkflowPanel.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STATE-016 |
| `app/src/features/institution-admin/components/academic/SetGradingSchemeModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/academic/SetProgramRulesModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/academic/TermLockModal.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/academic/UnlockTermModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/index.ts` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/institutions/BlockRequestModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-INST-001 |
| `app/src/features/institution-admin/components/institutions/CreateInstitutionModal.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/institutions/CreateInstitutionModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/institutions/GovernanceDecisionModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-INST-001 |
| `app/src/features/institution-admin/components/institutions/InstitutionIdFormatsModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/institutions/PrincipalLeaveApproverModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/institutions/ViceChancellorModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/roles/CreateCustomRoleModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-SECURITY-002 |
| `app/src/features/institution-admin/components/roles/PermissionPicker.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/roles/RetireCustomRoleModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/roles/RolePermissionsModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-SECURITY-002 |
| `app/src/features/institution-admin/components/roles/RolldownOverrideModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/roles/StepInHistoryPanel.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/roles/StepInHistoryPanel.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STATE-017 |
| `app/src/features/institution-admin/components/staff/StaffEmploymentDetails.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/staff/StaffEmploymentDetails.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/components/staff/StaffImportModal.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/staff/StaffImportModal.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STAFF-002 |
| `app/src/features/institution-admin/components/staff/StaffLeaveTab.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/staff/StaffMoneyTabs.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STAFF-003 / FE-SECURITY-003 |
| `app/src/features/institution-admin/components/staff/StaffOnboardingChecklistPanel.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/components/staff/StaffOnboardingChecklistPanel.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STAFF-004 |
| `app/src/features/institution-admin/components/staff/StaffOverviewTab.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/hooks/useActiveInstitutionId.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/hooks/useActiveInstitutionId.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/lib/idFormat.test.ts` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/lib/idFormat.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/lib/permissionLabels.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/lib/roleOptions.test.ts` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/lib/roleOptions.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/lib/sectionLabel.ts` | Feature implementation: institution-admin | features/institution-admin | logic | Read fully | — |
| `app/src/features/institution-admin/pages/AcademicSessionDetailPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/DepartmentDetailPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/DetailPageFrame.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/InstitutionAdminPages.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/InstitutionAdminPages.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/InstitutionDetailPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/InstitutionSetupPages.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/InstitutionSetupPages.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-PERF-007 / FE-STATE-018 / FE-ERROR-007 / FE-STAFF-005 / FE-APPROVAL-002 / FE-APPROVAL-003 / FE-STATE-019 |
| `app/src/features/institution-admin/pages/LeavePolicyEntryPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/LeavePolicyEntryPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/ProgramDetailPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/SectionDetailPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/StaffLeaveCalendarPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/StaffLeaveCalendarPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STATE-022 |
| `app/src/features/institution-admin/pages/StaffLeavePolicyPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/StaffLeavePolicyPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-LEAVE-001 / FE-STATE-023 |
| `app/src/features/institution-admin/pages/StaffPeopleReadinessPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/StaffPeopleReadinessPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Read fully | — |
| `app/src/features/institution-admin/pages/StaffRecordsPage.css` | Feature implementation: institution-admin | features/institution-admin | style | Read fully | — |
| `app/src/features/institution-admin/pages/StaffRecordsPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/StaffRecordsPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STAFF-006 / FE-STAFF-007 / FE-ERROR-008 |
| `app/src/features/institution-admin/pages/TenantSupportPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/institution-admin/pages/TenantSupportPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-SUPPORT-001 / FE-SUPPORT-002 |
| `app/src/features/institution-admin/pages/YearEndOperationsPage.tsx` | Feature implementation: institution-admin | features/institution-admin | UI | Findings logged | FE-STATE-024 |
| `app/src/features/institution-admin/pages/__tests__/AcademicCalendarPage.test.tsx` | Automated tests for adjacent feature/component | features/institution-admin | util | Read fully | — |
| `app/src/features/landing/LandingPage.css` | Feature implementation: landing | features/landing | style | Findings logged | FE-CSS-001 / FE-UX-006 |
| `app/src/features/landing/LandingPage.test.tsx` | Automated tests for adjacent feature/component | features/landing | util | Read fully | — |
| `app/src/features/landing/LandingPage.tsx` | Feature implementation: landing | features/landing | UI | Findings logged | FE-LANDING-001 |
| `app/src/features/landing/api/landingApi.ts` | Feature implementation: landing | features/landing | logic | Findings logged | FE-SECURITY-004 |
| `app/src/features/landing/components/InstitutionSelectorModal.tsx` | Feature implementation: landing | features/landing | UI | Findings logged | FE-PERF-009 |
| `app/src/features/live/liveSocket.test.tsx` | Automated tests for adjacent feature/component | features/live | util | Read fully | — |
| `app/src/features/live/liveSocket.ts` | Feature implementation: live | features/live | logic | Findings logged | FE-LIVE-001 |
| `app/src/features/notifications/api/notificationsApi.ts` | Feature implementation: notifications | features/notifications | logic | Findings logged | FE-PERF-010 |
| `app/src/features/notifications/components/NotificationBell.test.tsx` | Automated tests for adjacent feature/component | features/notifications | util | Read fully | — |
| `app/src/features/notifications/components/NotificationBell.tsx` | Feature implementation: notifications | features/notifications | UI | Read fully | — |
| `app/src/features/notifications/hooks/useNotifications.test.tsx` | Automated tests for adjacent feature/component | features/notifications | util | Read fully | — |
| `app/src/features/notifications/hooks/useNotifications.ts` | Feature implementation: notifications | features/notifications | logic | Findings logged | FE-SECURITY-005 |
| `app/src/features/notifications/utils/timeAgo.ts` | Feature implementation: notifications | features/notifications | logic | Read fully | — |
| `app/src/features/payroll/api/payrollService.ts` | Feature implementation: payroll | features/payroll | logic | Read fully | — |
| `app/src/features/payroll/pages/MyBankAccountSection.tsx` | Feature implementation: payroll | features/payroll | UI | Findings logged | FE-PAYROLL-004 |
| `app/src/features/payroll/pages/MyPayslipsPage.test.tsx` | Automated tests for adjacent feature/component | features/payroll | util | Read fully | — |
| `app/src/features/payroll/pages/MyPayslipsPage.tsx` | Feature implementation: payroll | features/payroll | UI | Findings logged | FE-PAYROLL-004 |
| `app/src/features/payroll/pages/PayrollPage.css` | Feature implementation: payroll | features/payroll | style | Read fully | — |
| `app/src/features/payroll/pages/PayrollPage.test.tsx` | Automated tests for adjacent feature/component | features/payroll | util | Read fully | — |
| `app/src/features/payroll/pages/PayrollPage.tsx` | Feature implementation: payroll | features/payroll | UI | Findings logged | FE-PAYROLL-001 / FE-PAYROLL-002 / FE-PAYROLL-003 / FE-PAYROLL-005 / FE-PAYROLL-006 |
| `app/src/features/platform/api/platformDataProtectionService.ts` | Feature implementation: platform | features/platform | logic | Read fully | — |
| `app/src/features/platform/api/platformNotificationsApi.ts` | Feature implementation: platform | features/platform | logic | Read fully | — |
| `app/src/features/platform/api/platformOpsService.ts` | Feature implementation: platform | features/platform | logic | Findings logged | FE-PLATFORM-001 |
| `app/src/features/platform/api/platformRoleService.ts` | Feature implementation: platform | features/platform | logic | Read fully | — |
| `app/src/features/platform/api/platformTenantService.ts` | Feature implementation: platform | features/platform | logic | Read fully | — |
| `app/src/features/platform/api/platformUserService.ts` | Feature implementation: platform | features/platform | logic | Read fully | — |
| `app/src/features/platform/components/billing/BillingEstimateShareModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-BILLING-001 / FE-BILLING-002 / FE-BILLING-003 / FE-BILLING-004 |
| `app/src/features/platform/components/billing/InvoicesView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/billing/InvoicesView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-003 |
| `app/src/features/platform/components/billing/estimateExportUtils.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/common/types.test.ts` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/common/types.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/dataprotection/DataProtectionWorkspaceView.css` | Feature implementation: platform | features/platform | style | Read fully | — |
| `app/src/features/platform/components/dataprotection/DataProtectionWorkspaceView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/dataprotection/DataProtectionWorkspaceView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/dataprotection/RbacMappingCheckView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/entitlements/EntitlementEditor.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/entitlements/EntitlementEditor.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-004 / FE-PLATFORM-005 |
| `app/src/features/platform/components/integrations/CreateIntegrationTypeModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/integrations/EditIntegrationTypeModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/integrations/IntegrationTypesView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/landing/PlatformLandingCmsView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/landing/PlatformLandingCmsView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/notifications/PlatformNotificationBell.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/notifications/PlatformNotificationBell.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/observability/AuditLogView.css` | Feature implementation: platform | features/platform | style | Read fully | — |
| `app/src/features/platform/components/observability/AuditLogView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/observability/AuditLogView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-006 |
| `app/src/features/platform/components/observability/BackupStatusView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/observability/BackupStatusView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/observability/UsageCountsView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/observability/auditWording.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/overview/BillingManagerDashboard.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/overview/BillingManagerDashboard.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-008 |
| `app/src/features/platform/components/overview/DataProtectionOfficerDashboard.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/overview/DataProtectionOfficerDashboard.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-007 |
| `app/src/features/platform/components/overview/PlatformAdminDashboard.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/overview/PlatformAdminDashboard.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-009 / FE-PLATFORM-011 |
| `app/src/features/platform/components/overview/PlatformOverviewView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-006 |
| `app/src/features/platform/components/overview/ProductOwnerDashboard.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/overview/ProductOwnerDashboard.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-013 |
| `app/src/features/platform/components/plans/CommercialCatalogModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/plans/CreatePlanModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-BILLING-007 |
| `app/src/features/platform/components/plans/PlansView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-014 / FE-PLATFORM-015 / FE-PLATFORM-016 / FE-PLATFORM-017 / FE-BILLING-005 / FE-BILLING-006 |
| `app/src/features/platform/components/plans/plainError.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/release/ReleasesView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/release/ReleasesView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/reports/ReportsView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/reports/ReportsView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-REPORT-001 |
| `app/src/features/platform/components/reports/reportExportUtils.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/roles/PermissionPicker.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/roles/PermissionPicker.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/roles/RoleEditorModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/roles/RoleEditorModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-020 |
| `app/src/features/platform/components/roles/RolesView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/roles/StepInModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/roles/StepInModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/roles/TemplatesView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-020 |
| `app/src/features/platform/components/security/SecurityPolicyView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/security/SecurityPolicyView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-SECURITY-007 / FE-SECURITY-009 / FE-SECURITY-010 |
| `app/src/features/platform/components/support/SupportAccessView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-SECURITY-008 |
| `app/src/features/platform/components/support/TicketsView.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/support/TicketsView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-SECURITY-008 |
| `app/src/features/platform/components/support/supportSessionAddress.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/tenants/ActivateTenantModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/ActivateTenantModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/tenants/CreateTenantModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/CreateTenantModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-021 / FE-PLATFORM-022 |
| `app/src/features/platform/components/tenants/TenantBrandingModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/TenantBrandingModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/tenants/TenantCredentialsNotice.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/tenants/TenantDataProtectionModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/TenantDataProtectionModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-025 |
| `app/src/features/platform/components/tenants/TenantLifecycleModals.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/tenants/TenantSettingsModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/TenantSettingsModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-022 |
| `app/src/features/platform/components/tenants/TenantSetupModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/TenantSetupModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-023 |
| `app/src/features/platform/components/tenants/TenantUsageModal.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/TenantUsageModal.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-024 |
| `app/src/features/platform/components/tenants/TenantsView.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-026 / FE-PLATFORM-027 / FE-PLATFORM-028 / FE-PLATFORM-030 / FE-PLATFORM-031 / FE-PLATFORM-011 |
| `app/src/features/platform/components/tenants/tenantAddress.test.ts` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/components/tenants/tenantAddress.ts` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/users/CreatePlatformUserModal.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/components/users/PlatformUsersView.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/pages/PlatformDetailPages.tsx` | Feature implementation: platform | features/platform | UI | Findings logged | FE-PLATFORM-018 / FE-PLATFORM-019 / FE-SECURITY-006 |
| `app/src/features/platform/pages/PlatformPages.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/pages/PlatformPages.tsx` | Feature implementation: platform | features/platform | UI | Read fully | — |
| `app/src/features/platform/pages/PlatformRoles.test.tsx` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/platformAccess.test.ts` | Automated tests for adjacent feature/component | features/platform | util | Read fully | — |
| `app/src/features/platform/platformAccess.ts` | Feature implementation: platform | features/platform | logic | Findings logged | FE-SECURITY-011 |
| `app/src/features/profile/api/meService.ts` | Feature implementation: profile | features/profile | logic | Read fully | — |
| `app/src/features/profile/api/profileService.ts` | Feature implementation: profile | features/profile | logic | Read fully | — |
| `app/src/features/profile/api/tenantPermissionsService.ts` | Feature implementation: profile | features/profile | logic | Findings logged | FE-SECURITY-012 |
| `app/src/features/profile/components/ProfileAvatarSection.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/ProfileDetailsTab.test.tsx` | Automated tests for adjacent feature/component | features/profile | util | Read fully | — |
| `app/src/features/profile/components/ProfileDetailsTab.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/ProfileDevicesTab.test.tsx` | Automated tests for adjacent feature/component | features/profile | util | Read fully | — |
| `app/src/features/profile/components/ProfileDevicesTab.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/ProfileHeader.test.tsx` | Automated tests for adjacent feature/component | features/profile | util | Read fully | — |
| `app/src/features/profile/components/ProfileHeader.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/ProfileIcons.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/ProfileSecurityTab.tsx` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/index.ts` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/components/profileFormatting.ts` | Feature implementation: profile | features/profile | UI | Read fully | — |
| `app/src/features/profile/hooks/useProfilePhoto.test.ts` | Automated tests for adjacent feature/component | features/profile | util | Read fully | — |
| `app/src/features/profile/hooks/useProfilePhoto.ts` | Feature implementation: profile | features/profile | logic | Findings logged | FE-SECURITY-013 |
| `app/src/features/profile/hooks/useTenantAccess.ts` | Feature implementation: profile | features/profile | logic | Read fully | — |
| `app/src/features/profile/pages/ProfilePage.test.tsx` | Automated tests for adjacent feature/component | features/profile | util | Read fully | — |
| `app/src/features/profile/pages/ProfilePage.tsx` | Feature implementation: profile | features/profile | UI | Findings logged | FE-PROFILE-001 |
| `app/src/features/role-previews/RoleDashboardPage.tsx` | Feature implementation: role-previews | features/role-previews | UI | Read fully | — |
| `app/src/features/role-previews/components/RoleCard.tsx` | Feature implementation: role-previews | features/role-previews | UI | Read fully | — |
| `app/src/features/role-previews/components/RoleDirectoryTools.tsx` | Feature implementation: role-previews | features/role-previews | UI | Read fully | — |
| `app/src/features/role-previews/components/RoleHero.tsx` | Feature implementation: role-previews | features/role-previews | UI | Read fully | — |
| `app/src/features/role-previews/components/index.ts` | Feature implementation: role-previews | features/role-previews | UI | Read fully | — |
| `app/src/features/role-previews/roleDashboardCatalog.test.ts` | Automated tests for adjacent feature/component | features/role-previews | util | Read fully | — |
| `app/src/features/role-previews/roleDashboardCatalog.ts` | Feature implementation: role-previews | features/role-previews | logic | Read fully | — |
| `app/src/features/self-service/api/selfServiceApi.ts` | Feature implementation: self-service | features/self-service | logic | Read fully | — |
| `app/src/features/self-service/components/StaffLeaveApplicationPanel.test.tsx` | Automated tests for adjacent feature/component | features/self-service | util | Read fully | — |
| `app/src/features/self-service/components/StaffLeaveApplicationPanel.tsx` | Feature implementation: self-service | features/self-service | UI | Findings logged | FE-SELF-002 |
| `app/src/features/self-service/pages/SelfServicePage.test.tsx` | Automated tests for adjacent feature/component | features/self-service | util | Read fully | — |
| `app/src/features/self-service/pages/SelfServicePage.tsx` | Feature implementation: self-service | features/self-service | UI | Findings logged | FE-SELF-001 |
| `app/src/features/sessions/api/sessionsService.ts` | Feature implementation: sessions | features/sessions | logic | Read fully | — |
| `app/src/features/sessions/components/SessionDeviceCard.tsx` | Feature implementation: sessions | features/sessions | UI | Read fully | — |
| `app/src/features/sessions/components/deviceLabels.test.ts` | Automated tests for adjacent feature/component | features/sessions | util | Read fully | — |
| `app/src/features/sessions/components/deviceLabels.ts` | Feature implementation: sessions | features/sessions | UI | Read fully | — |
| `app/src/features/sessions/components/index.ts` | Feature implementation: sessions | features/sessions | UI | Read fully | — |
| `app/src/features/sessions/pages/SessionsPage.css` | Feature implementation: sessions | features/sessions | style | Read fully | — |
| `app/src/features/sessions/pages/SessionsPage.test.tsx` | Automated tests for adjacent feature/component | features/sessions | util | Read fully | — |
| `app/src/features/sessions/pages/SessionsPage.tsx` | Feature implementation: sessions | features/sessions | UI | Read fully | — |
| `app/src/features/staff-checkin/StaffCheckIn.css` | Feature implementation: staff-checkin | features/staff-checkin | style | Read fully | — |
| `app/src/features/staff-checkin/__tests__/CheckInLocationSettingsPage.test.tsx` | Automated tests for adjacent feature/component | features/staff-checkin | util | Read fully | — |
| `app/src/features/staff-checkin/__tests__/StaffCheckInPage.test.tsx` | Automated tests for adjacent feature/component | features/staff-checkin | util | Read fully | — |
| `app/src/features/staff-checkin/__tests__/StaffCheckInReviewPage.test.tsx` | Automated tests for adjacent feature/component | features/staff-checkin | util | Read fully | — |
| `app/src/features/staff-checkin/__tests__/mapProvider.test.ts` | Automated tests for adjacent feature/component | features/staff-checkin | util | Read fully | — |
| `app/src/features/staff-checkin/api/staffCheckInApi.ts` | Feature implementation: staff-checkin | features/staff-checkin | logic | Read fully | — |
| `app/src/features/staff-checkin/components/LocationMap.tsx` | Feature implementation: staff-checkin | features/staff-checkin | UI | Read fully | — |
| `app/src/features/staff-checkin/lib/checkInPresentation.ts` | Feature implementation: staff-checkin | features/staff-checkin | logic | Read fully | — |
| `app/src/features/staff-checkin/lib/deviceCapture.ts` | Feature implementation: staff-checkin | features/staff-checkin | logic | Read fully | — |
| `app/src/features/staff-checkin/lib/mapProvider.ts` | Feature implementation: staff-checkin | features/staff-checkin | logic | Read fully | — |
| `app/src/features/staff-checkin/pages/CheckInLocationSettingsPage.tsx` | Feature implementation: staff-checkin | features/staff-checkin | UI | Read fully | FE-CHECKIN-003 |
| `app/src/features/staff-checkin/pages/StaffCheckInPage.tsx` | Feature implementation: staff-checkin | features/staff-checkin | UI | Read fully | FE-CHECKIN-001 |
| `app/src/features/staff-checkin/pages/StaffCheckInReviewPage.tsx` | Feature implementation: staff-checkin | features/staff-checkin | UI | Read fully | FE-CHECKIN-002 |
| `app/src/features/staff/pages/StaffAppraisalPage.tsx` | Feature implementation: staff | features/staff | UI | Read fully | FE-STAFF-001 |
| `app/src/features/staff/pages/StaffAttendancePages.css` | Feature implementation: staff | features/staff | style | Read fully | — |
| `app/src/features/staff/pages/StaffAttendancePages.test.tsx` | Automated tests for adjacent feature/component | features/staff | util | Read fully | — |
| `app/src/features/staff/pages/StaffAttendancePages.tsx` | Feature implementation: staff | features/staff | UI | Read fully | FE-STAFF-002 |
| `app/src/features/students/api/studentApi.ts` | Feature implementation: students | features/students | logic | Read fully | — |
| `app/src/features/students/components/AddStudentModal.tsx` | Feature implementation: students | features/students | UI | Read fully | — |
| `app/src/features/students/components/GuardianManagerModal.test.tsx` | Automated tests for adjacent feature/component | features/students | util | Read fully | — |
| `app/src/features/students/components/GuardianManagerModal.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-005 |
| `app/src/features/students/components/StudentAcademicTabs.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-003 |
| `app/src/features/students/components/StudentFeesTab.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-004 |
| `app/src/features/students/components/StudentImportModal.test.tsx` | Automated tests for adjacent feature/component | features/students | util | Read fully | — |
| `app/src/features/students/components/StudentImportModal.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-006 |
| `app/src/features/students/components/StudentOverviewTab.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-003 |
| `app/src/features/students/components/StudentPicker.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-002 |
| `app/src/features/students/pages/StudentDirectoryPage.test.tsx` | Automated tests for adjacent feature/component | features/students | util | Read fully | — |
| `app/src/features/students/pages/StudentDirectoryPage.tsx` | Feature implementation: students | features/students | UI | Read fully | FE-STUDENT-001, FE-STUDENT-002 |
| `app/src/features/support/SupportSessionBanner.test.tsx` | Automated tests for adjacent feature/component | features/support | util | Read fully | — |
| `app/src/features/support/SupportSessionBanner.tsx` | Feature implementation: support | features/support | UI | Read fully | FE-SUPPORT-003 |
| `app/src/features/support/SupportSessionDashboard.tsx` | Feature implementation: support | features/support | UI | Read fully | — |
| `app/src/features/support/supportSessionKeys.ts` | Feature implementation: support | features/support | logic | Read fully | — |
| `app/src/features/support/useSupportSession.ts` | Feature implementation: support | features/support | logic | Read fully | FE-SUPPORT-003 |
| `app/src/features/user-management/api/guardianService.ts` | Feature implementation: user-management | features/user-management | logic | Read fully | — |
| `app/src/features/user-management/api/studentOnboardingService.ts` | Feature implementation: user-management | features/user-management | logic | Read fully | — |
| `app/src/features/user-management/api/userManagementService.ts` | Feature implementation: user-management | features/user-management | logic | Read fully | — |
| `app/src/features/user-management/components/common/GuardianChildSwitcher.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/common/GuardianChildSwitcher.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/common/ScopeFields.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/common/ScopeFields.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/common/types.ts` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/details/GuardianManagementPanel.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/details/GuardianManagementPanel.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/details/StudentDocumentsPanel.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/details/StudentDocumentsPanel.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/details/StudentOnboardingSection.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/details/StudentSensitiveDetailsPanel.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/details/StudentStatusPanel.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/index.ts` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/BulkUploadModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/CreateStudentModal.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/users/CreateStudentModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/CreateTopUserModal.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/users/CreateTopUserModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/CreateUserCheckModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/CreateUserModal.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/users/CreateUserModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/CreatedCredentialsModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/StudentFamilyImportModal.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/users/StudentFamilyImportModal.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/components/users/UserLimitBanner.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/components/users/UserLimitBanner.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/features/user-management/pages/UserManagementPages.test.tsx` | Automated tests for adjacent feature/component | features/user-management | util | Read fully | — |
| `app/src/features/user-management/pages/UserManagementPages.tsx` | Feature implementation: user-management | features/user-management | UI | Read fully | — |
| `app/src/hooks/index.ts` | Shared/custom React hook | hooks/index.ts | logic | Read fully | — |
| `app/src/hooks/useClickOutside.ts` | Shared/custom React hook | hooks/useClickOutside.ts | logic | Read fully | — |
| `app/src/hooks/useDebounce.ts` | Shared/custom React hook | hooks/useDebounce.ts | logic | Read fully | — |
| `app/src/hooks/useDocumentTitle.ts` | Shared/custom React hook | hooks/useDocumentTitle.ts | logic | Read fully | — |
| `app/src/hooks/useFormErrors.ts` | Shared/custom React hook | hooks/useFormErrors.ts | logic | Read fully | — |
| `app/src/hooks/useUrlFilters.ts` | Shared/custom React hook | hooks/useUrlFilters.ts | logic | Read fully | — |
| `app/src/index.css` | Application styling | index.css | style | Read fully | — |
| `app/src/layout/AppLayout.test.tsx` | Automated tests for adjacent feature/component | layout/AppLayout.test.tsx | util | Read fully | — |
| `app/src/layout/AppLayout.tsx` | Application source/support file; exact responsibility to be established during full read | layout/AppLayout.tsx | UI | Read fully | — |
| `app/src/layout/AuthLayout.tsx` | Application source/support file; exact responsibility to be established during full read | layout/AuthLayout.tsx | UI | Read fully | — |
| `app/src/layout/NavSearch.tsx` | Application source/support file; exact responsibility to be established during full read | layout/NavSearch.tsx | UI | Read fully | — |
| `app/src/layout/navFeatures.ts` | Application source/support file; exact responsibility to be established during full read | layout/navFeatures.ts | logic | Read fully | — |
| `app/src/layout/navSearch.test.tsx` | Automated tests for adjacent feature/component | layout/navSearch.test.tsx | util | Read fully | — |
| `app/src/layout/navigationConfig.ts` | Routing and navigation | layout/navigationConfig.ts | logic | Read fully | — |
| `app/src/layout/usePinnedNav.ts` | Application source/support file; exact responsibility to be established during full read | layout/usePinnedNav.ts | logic | Read fully | — |
| `app/src/lib/tenantHost.test.ts` | Automated tests for adjacent feature/component | lib/tenantHost.test.ts | util | Read fully | — |
| `app/src/lib/tenantHost.ts` | Application source/support file; exact responsibility to be established during full read | lib/tenantHost.ts | logic | Read fully | — |
| `app/src/lib/theme.ts` | Application source/support file; exact responsibility to be established during full read | lib/theme.ts | logic | Read fully | — |
| `app/src/lib/trimInputs.test.tsx` | Automated tests for adjacent feature/component | lib/trimInputs.test.tsx | util | Read fully | — |
| `app/src/lib/trimInputs.ts` | Application source/support file; exact responsibility to be established during full read | lib/trimInputs.ts | logic | Read fully | — |
| `app/src/lib/utils.ts` | Application source/support file; exact responsibility to be established during full read | lib/utils.ts | logic | Read fully | — |
| `app/src/main.css` | Application styling | main.css | style | Read fully | — |
| `app/src/main.tsx` | Application source/support file; exact responsibility to be established during full read | main.tsx | UI | Read fully | — |
| `app/src/routes/ActionGate.test.tsx` | Automated tests for adjacent feature/component | routes/ActionGate.test.tsx | util | Read fully | — |
| `app/src/routes/ActionGate.tsx` | Routing and navigation | routes/ActionGate.tsx | UI | Read fully | — |
| `app/src/routes/PlatformConsoleRoute.test.tsx` | Automated tests for adjacent feature/component | routes/PlatformConsoleRoute.test.tsx | util | Read fully | — |
| `app/src/routes/PlatformConsoleRoute.tsx` | Routing and navigation | routes/PlatformConsoleRoute.tsx | UI | Read fully | — |
| `app/src/routes/PlatformOwnerRoute.test.tsx` | Automated tests for adjacent feature/component | routes/PlatformOwnerRoute.test.tsx | util | Read fully | — |
| `app/src/routes/PlatformOwnerRoute.tsx` | Routing and navigation | routes/PlatformOwnerRoute.tsx | UI | Read fully | — |
| `app/src/routes/PrivateRoute.tsx` | Routing and navigation | routes/PrivateRoute.tsx | UI | Read fully | — |
| `app/src/routes/PublicRoute.tsx` | Routing and navigation | routes/PublicRoute.tsx | UI | Read fully | — |
| `app/src/routes/RootEntry.test.tsx` | Automated tests for adjacent feature/component | routes/RootEntry.test.tsx | util | Read fully | — |
| `app/src/routes/RouteActionContracts.test.ts` | Automated tests for adjacent feature/component | routes/RouteActionContracts.test.ts | util | Read fully | — |
| `app/src/routes/RouteErrorBoundary.test.tsx` | Automated tests for adjacent feature/component | routes/RouteErrorBoundary.test.tsx | util | Read fully | — |
| `app/src/routes/RouteErrorBoundary.tsx` | Routing and navigation | routes/RouteErrorBoundary.tsx | UI | Read fully | — |
| `app/src/routes/RouteTitleListener.test.tsx` | Automated tests for adjacent feature/component | routes/RouteTitleListener.test.tsx | util | Read fully | — |
| `app/src/routes/RouteTitleListener.tsx` | Routing and navigation | routes/RouteTitleListener.tsx | UI | Read fully | — |
| `app/src/routes/Routes.tsx` | Routing and navigation | routes/Routes.tsx | UI | Read fully | — |
| `app/src/routes/StudentFeatureRoutes.tsx` | Routing and navigation | routes/StudentFeatureRoutes.tsx | UI | Read fully | — |
| `app/src/routes/TenantUserRoute.test.tsx` | Automated tests for adjacent feature/component | routes/TenantUserRoute.test.tsx | util | Read fully | — |
| `app/src/routes/TenantUserRoute.tsx` | Routing and navigation | routes/TenantUserRoute.tsx | UI | Read fully | — |
| `app/src/routes/tenantRouteActions.test.ts` | Automated tests for adjacent feature/component | routes/tenantRouteActions.test.ts | util | Read fully | — |
| `app/src/routes/tenantRouteActions.ts` | Routing and navigation | routes/tenantRouteActions.ts | logic | Read fully | — |
| `app/src/services/activeRoleRequired.test.ts` | Automated tests for adjacent feature/component | services/activeRoleRequired.test.ts | util | Read fully | — |
| `app/src/services/activeRoleRequired.ts` | API/service integration | services/activeRoleRequired.ts | logic | Read fully | — |
| `app/src/services/apiHelper.test.ts` | Automated tests for adjacent feature/component | services/apiHelper.test.ts | util | Read fully | — |
| `app/src/services/apiHelper.ts` | API/service integration | services/apiHelper.ts | logic | Read fully | — |
| `app/src/services/authManager.test.ts` | Automated tests for adjacent feature/component | services/authManager.test.ts | util | Read fully | — |
| `app/src/services/authManager.tsx` | API/service integration | services/authManager.tsx | UI | Read fully | — |
| `app/src/services/axios.ts` | API/service integration | services/axios.ts | logic | Read fully | — |
| `app/src/services/axiosInterceptor.ts` | API/service integration | services/axiosInterceptor.ts | logic | Read fully | — |
| `app/src/services/bootstrapAuth.tsx` | API/service integration | services/bootstrapAuth.tsx | UI | Read fully | — |
| `app/src/services/browserId.ts` | API/service integration | services/browserId.ts | logic | Read fully | — |
| `app/src/services/forceLogout.ts` | API/service integration | services/forceLogout.ts | logic | Read fully | — |
| `app/src/services/inactivityTracker.ts` | API/service integration | services/inactivityTracker.ts | logic | Read fully | — |
| `app/src/services/index.ts` | API/service integration | services/index.ts | logic | Read fully | — |
| `app/src/services/logoutNotice.ts` | API/service integration | services/logoutNotice.ts | logic | Read fully | — |
| `app/src/services/modules/authService.tsx` | API/service integration | services/modules | UI | Read fully | — |
| `app/src/services/modules/index.ts` | API/service integration | services/modules | logic | Read fully | — |
| `app/src/services/sessionCleanup.ts` | API/service integration | services/sessionCleanup.ts | logic | Read fully | — |
| `app/src/services/tokenStorage.ts` | API/service integration | services/tokenStorage.ts | logic | Read fully | — |
| `app/src/services/trialNotice.ts` | API/service integration | services/trialNotice.ts | logic | Read fully | — |
| `app/src/store/hooks.tsx` | Shared/custom React hook | store/hooks.tsx | UI | Read fully | — |
| `app/src/store/index.tsx` | Application source/support file; exact responsibility to be established during full read | store/index.tsx | UI | Read fully | — |
| `app/src/store/slices/authSlice.test.ts` | Automated tests for adjacent feature/component | store/slices | util | Read fully | — |
| `app/src/store/slices/authSlice.ts` | Application source/support file; exact responsibility to be established during full read | store/slices | logic | Read fully | — |
| `app/src/store/slices/index.ts` | Application source/support file; exact responsibility to be established during full read | store/slices | logic | Read fully | — |
| `app/src/store/slices/notificationsSlice.ts` | Application source/support file; exact responsibility to be established during full read | store/slices | logic | Read fully | — |
| `app/src/store/slices/platformPermissionsSlice.ts` | Application source/support file; exact responsibility to be established during full read | store/slices | logic | Read fully | — |
| `app/src/store/slices/tenantPermissionsSlice.test.ts` | Automated tests for adjacent feature/component | store/slices | util | Not started | — |
| `app/src/store/slices/tenantPermissionsSlice.ts` | Application source/support file; exact responsibility to be established during full read | store/slices | logic | Not started | — |
| `app/src/test/setup.tsx` | Application source/support file; exact responsibility to be established during full read | test/setup.tsx | util | Not started | — |
| `app/src/utils/dateUtils.test.ts` | Automated tests for adjacent feature/component | utils/dateUtils.test.ts | util | Not started | — |
| `app/src/utils/dateUtils.ts` | Application source/support file; exact responsibility to be established during full read | utils/dateUtils.ts | logic | Not started | — |
| `app/src/utils/formErrorMapping.ts` | Application source/support file; exact responsibility to be established during full read | utils/formErrorMapping.ts | logic | Not started | — |
| `app/src/utils/greeting.ts` | Application source/support file; exact responsibility to be established during full read | utils/greeting.ts | logic | Not started | — |
| `app/src/utils/greeting.tsx` | Application source/support file; exact responsibility to be established during full read | utils/greeting.tsx | UI | Not started | — |
| `app/src/utils/index.ts` | Application source/support file; exact responsibility to be established during full read | utils/index.ts | logic | Not started | — |
| `app/tailwind.config.ts` | Build, tooling or package configuration | app-root | logic | Not started | — |
| `app/tsconfig.app.json` | Build, tooling or package configuration | app-root | config | Not started | — |
| `app/tsconfig.json` | Build, tooling or package configuration | app-root | config | Not started | — |
| `app/tsconfig.node.json` | Build, tooling or package configuration | app-root | config | Not started | — |
| `app/vite.config.ts` | Build, tooling or package configuration | app-root | logic | Not started | — |
| `app/vite.tunnel.config.ts` | Build, tooling or package configuration | app-root | logic | Not started | — |
| `app/vitest.config.ts` | Build, tooling or package configuration | app-root | util | Not started | — |

| ROOT-02B | 25 | Playwright screenshot PNG batch: binary headers and dimensions inspected across platform, audit, backup-status, data-protection and integration-types views; metadata only, not visual sign-off. |