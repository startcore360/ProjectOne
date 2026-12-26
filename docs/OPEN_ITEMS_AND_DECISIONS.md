# Open items and decisions (one file)

**Made:** 2026-12-02, when old sprint reports, agent prompts and agent progress logs were deleted.
This one file holds everything from those files that is still open or was decided.
Part 1 holds decisions. Part 2 holds incomplete work from chunks C0–C19.
These decisions are not in `docs/GOVERNANCE_DECISION_LOG.md`. Move them there when you next
update it.
The deleted files are still in git history if you need the full text.

Where they came from:
- `docs/SPRINT1_GAP_VALIDATION.md` (Sprint 1 review, 7 Nov 2026)
- `SPRINT2_PROGRESS.md` (Sprint 2 tracker, 13 Nov 2026)
- `docs/T10_IMPLEMENTATION_NOTES.md` (T10 contract)

Platform decisions PD-7 to PD-11 and the rules in section 0.3 are **not** copied here.
They are still in `docs/PLATFORM_COMPLETION_PLAN.md`. TPA-01 to TPA-05 and SES-01 are in the
governance log.

---

## 1. Product Owner decisions, 7 November 2026

| # | Decision | What it means |
|---|---|---|
| PO-1 | A University Admin can manage all colleges of that university, under the normal scope and permission rules. | It widens **scope, not actions**. University Admin never enters marks, marks attendance, runs payroll or takes fee payments. Approvals stay with the chain. `HOD_ASSIGN` stays with College Admin. It covers only University Admin, not other tenant-wide roles. |
| PO-2 | Use the D5 error format for all APIs. | Closes OD-74. Format: `{error:{code,message,status,correlationId,auditId?,retryable,timestamp,details?,retryAfterSeconds?,context?}}`, with field errors in `details[]`. |
| PO-3 | A user may hold several roles at the same scope. Permissions are **never** combined. | Matches D3 K-010 and the `ux_user_role_assignment_1` index. Addendum rule 10 should say: many roles held, one active per request. Every role switch is audited. |
| PO-4 | Check by Docker and live testing where possible, and report real results. | Approved. |

## 2. Other Sprint 1 questions that were closed

1. **Platform Admin cannot activate tenants.** Only the Product Owner can.
2. **First admin of a new tenant:** invite them (D1 §11.1 step 8). *Note: the later platform
   decision PD-10 replaced this with a one-time temporary password. PD-10 wins.*
3. **Unlocking a user (T11):** keep their password. Only clear the lock.
4. **Sample data on platform screens:** remove it. Show real data or a clear "not built yet" message.
5. **Approvals:** build one shared approvals module first.

Recommendations that were never formally decided:
- Temporary passwords: return them only for printed student first-login passwords. Never log them.
- Two-step login: authenticator app (TOTP) first, not SMS.
- Still to decide: dedicated databases per tenant (a deviation from the spec), extra profile
  fields (V4-OD-01), and reactivating a deactivated user.

## 3. Database standards set in Sprint 1

- Set session values per transaction with `set_config(name, value, true)`. Never use a
  session-wide `SET`.
- `app.institution_scope` is `ALL` for tenant-wide roles and empty for others.
  `app.institution_ids` comes from the active role's assignments.
- `edu_app` gets nothing in `platform.*`. `edu_platform` gets `platform` and `ref` only.

## 4. Sprint 2 decisions, 13 November 2026

1. **Staff email login.** Store official and personal email separately. The official email is
   the main Keycloak username. The personal email is a second login name for the same account
   (`app.user_login_alias`).
2. **Email provider deferred (Product Owner).** Do not choose or connect an SMTP or SMS provider
   for now. Personal email aliases stay unverified and cannot be used to log in. Verification,
   invitations, resend, expiry and rate limits wait until this decision is reopened.
3. **DEC-14** applies only to standard role templates. Tenant copies of roles are not changed
   (OD-62). Rolling it out to live tenants needs a tenant list and approval first.
4. **DEC-9:** academic structure PATCH/If-Match and subject-group APIs were carried forward,
   not built in Sprint 2.
5. **File storage:** local disk is a temporary stand-in. D5 object storage and expiring links
   are not built.
6. **Virus scanning:** the code uses ClamAV, and since 26 Dec 2026 it is **on by default in
   production** too. Go-live needs a running `clamd` service that the API can reach
   (`FILES_SCANNER_CLAMAV_HOST` / `_PORT`). Without it, uploads wait or are refused, and the API logs
   a clear error at start. Who runs it is still open (see "Virus scanner" below).

Items still open at the end of Sprint 2 (check the code before assuming they are still open):
- A general "attach a file to any record" feature (only staff documents have one).
- In-app notifications for timetable publish, assignment publish, absence alerts and HOD
  self-approval.
- Own-data checks for future academic endpoints.

## 5. T10 contract: library fines and the No-Dues view

- `app.library_fine_policy` is set per institution: grace days, daily amount, calendar or
  working days, and a cap.
- **The INR 5 a day, INR 500 cap, no-grace seed is only a placeholder.** It is not an approved
  business rule. Each institution can change it.
- Fines are worked out by `app.fn_library_fine_amount(tenant_id, institution_id, due_date)`.
  Only full payment is allowed (`amount_paid` is 0 or the full amount).
- Borrow limits are checked on the server from the borrower's real role: Student 3, Faculty 10.
- T9 No-Dues reads the view `app.v_student_library_dues_flag` (`has_library_dues`,
  `outstanding_fine_balance`). No row means no library dues.
- Dashboard reports use the separate `edu_report` connection. The username must be exactly
  `edu_report` (`APP_EDU_REPORT_DATASOURCE_*` settings).

---

# Part 2. Incomplete work from the owner-lifecycle chunks C0–C19

Copied from `docs/agent-progress/C0.md` to `C19.md` before that folder was deleted on 2026-12-02.
The plan for these chunks was `docs/OWNER_LIFECYCLE_PLAN.md` (deleted 2026-12-02, in git history). Each item is tagged with its chunk.
The tenant agent prompts (T1–T10) were also deleted. All their migrations (55–74) exist. Their
Product Owner decisions (PO-T01 to PO-T06) and conflicts are kept in
`docs/TENANT_COMPLETION_PLAN.md`.

**Status:** C0–C19 were all marked code complete, except **C12 (production readiness), which is
only partly done**. Almost every chunk says **"code complete, not tested"**. For current test
results see `docs/TEST_HANDOFF.md`.

## 6. Decisions people still need to make

1. **Hosting (C12):** production domain, wildcard DNS, TLS certificates and renewal, reverse
   proxy or CDN, trusted proxy chain, storage backend. See `docker/PRODUCTION_TENANT_ROUTING.txt`.
2. **Security (C12, C6):** which KMS or secrets manager, who holds the keys, rotation and recovery.
   Bank account numbers need approved encryption before going live. Run the bank-encryption
   backfill only after an approved backup and change window.
3. **Virus scanner (C12, C3):** how ClamAV is deployed, who owns it, its network path and updates.
   Until then uploads stay `PENDING`.
4. **Backups (C12):** a named owner, where backups go, encryption, retention, continuous WAL/PITR,
   and a restore drill.
5. **Monitoring (C12):** log and metrics backend, alert thresholds, paging, and on-call contacts.
6. **DPO / Legal (C12):** retention schedule, lawful basis and notices, children's-photo consent
   wording, legal-hold lifecycle, data-request deadline (DSR SLA), load-test limits.
7. **Event reminders (C12):** does "reminder" mean 24 hours before, or the day before by local
   date? Code now uses a 23–25 hour UTC window.
8. **Finance (C12, C16):** a refund or account-credit process for paid or part-paid library and
   transport charges. Code now blocks reversing any charge once a payment is applied.
9. **Fee heads (C16):** which fee-head category and structure library and transport charges use.
10. **Room rules (C7):** migration 65 says room capacity must be 1–10,000. Migration 80 allows
    empty or 0. 65 wins for now. Old rooms have no `name`/`kind` until an Admin sets them, so
    room-kind scheduling skips them. `room_type` and `kind` use different word lists.
11. **Promotion rules (C15):** the exact shape of `program_rule_set.rules`. Code only reads simple
    pass-percentage keys, not subject-wise or attendance rules.
12. **Certificates (C15):** is a saved PDF copy of each certificate needed? Today it is printed only.
13. **Teacher marks due (C17):** is there a due date? Today the feed lists DRAFT and REJECTED marks.
14. **Bell schedule defaults (C2):** short primary day is 6 periods × 35 minutes, lunch after
    period 3, start 08:00, Monday–Friday. Confirm these defaults.
15. **Student checklist (C3):** default checklist items are optional. Confirm which must be required.
16. **Payroll owner approval (C6):** `PAYROLL_APPROVE_TOTALS` stays locked for owner posts.
    Decide the governance boundary.
17. **Principal approver (C9, C13):** each institution must map `approver_for_principal_role` to
    its real Owner post, or Principal requests are blocked.
18. **API request limits (OD-77, SEC-V4-12), added 2026-12-08:** `ApiRateLimitFilter` limits every
    API call. Proposed numbers per minute: signed-in user 300 reads / 60 writes; no sign-in, per
    network address 60 reads / 20 writes (`app.rate-limit.api.*`). Decide the real numbers. Open points:
    (a) a school where everyone shares one public IP may hit the per-address limit of
    `ApiRateLimitFilter` at sign-in time. The `RateLimitService` part is DECIDED (user, 26 Dec):
    sign-in 20 per account and 300 per address per 15 minutes, bulk import 30 per person per hour.
    The other per-address numbers were raised in the same approved plan;
    (b) counters are in memory per API instance, so several instances need Redis;
    (c) DONE 26 Dec: every `RateLimitService` caller now uses `ApiRateLimitFilter.clientIp`. Before
    SQL 166 the counter of SQL 97 never refused anyone, so these limits only work once 166 is applied;
    (d) edge protection (Cloudflare rate-limit rule, Turnstile, nginx `limit_req`) is not set up.

## 7. Temporary permission mappings (need proper action codes)

No action codes were added. These existing codes stand in until the action catalogue is updated:

| Chunk | What | Stand-in code used | Needed |
|---|---|---|---|
| C13 | Edit staff attendance policy | `STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE` | `STAFF_ATTENDANCE_POLICY_MANAGE` |
| C13 | Staff attendance register and reports | `STAFF_ATTENDANCE_CHECKIN_REVIEW` | `STAFF_ATTENDANCE_REPORT_VIEW` |
| C16 | Library fine waiver approval | `CONCESSION_APPROVE` (PO-T04) | confirm concession approvers are right |
| C17 | Student/Parent read class notices | none, so notices are hidden | `NOTICE_VIEW_OWN` |
| C18 | Report a post or comment | `COMMUNITY_LIKE_COMMENT` | PO decision; replace later |
| C18 | Pin or unpin a post | `COMMUNITY_POST_APPROVE` | PO decision; replace later |
| C18 | Word filter, hide comments, report outcomes | `COMMUNITY_COMMENT_HIDE` | PO decision; replace later |
| C18 | Event attendance and gallery | `EVENT_PROPOSE` (organiser), `EVENT_APPROVE` (approver) | PO decision; replace later |
| C19 | Engagement settings switch | `STRUCTURE_MANAGE` | `ENGAGEMENT_SETTINGS_MANAGE` |
| C3 | Student create, documents, checklist | `USER_CREATE`, `USER_BULK_UPLOAD`, `STUDENT_STATUS_CHANGE`, `STUDENT_SEARCH` | check against the role workbook |

Photo-consent management (C18) has no action code. Only parent roles can use it, and a database
trigger checks the guardian link.

## 8. Features missing or not connected

1. **No message provider (C1, C8, C14, C18):** email, SMS and parent notices go through a no-op
   or a port with no adapter. Password-reset email is not wired. Fee reminders are not delivered.
2. **Sign-in sheet (C1):** the PDF font can't show Indic or non-Latin names (they show as `?`).
   The cache is per server, so several servers need sticky routing.
3. **Missing endpoints (C11):**
   - no HTTP trigger for tenant renewal (`PlatformTenantRenewalController` is missing)
   - no POST to publish the first result (only withdraw and republish exist)
   - no endpoint to activate a guardian link, so links stay `PENDING_ACTIVATION`
4. **Community (C18):** no scheduler for event reminders (manual only). No C8 fee adapter, so event
   fees are inactive. The student-tag picker was added later by C12 but is not tested.
5. **Role portals (C17):** college subject-group attendance is not mapped to its cohort. The
   College Mentor allocation mapping is missing. Student leave is not built.
6. **Engagement (C19):** college goal editing is Admin-only until the C17 mentor mapping exists.
7. **ID cards (C16):** replacement needs a typed receipt number; there is no receipt picker.
8. **Year-end (C15):** rollover does not fill `academic_year_rollover_item` rows. The admission
   fee's link to the main fee ledger is not checked.
9. **Dashboards (C9):** per-college figures need Foundation Item 7 (`TenantUserLookup`). Do not
   set scope to `ALL`.
10. **Fees (C8):** no server PDF receipt (browser print only). No late-fee admin screen.
11. **Design-system pass (C10):** not finished across the whole feature tree. Several screens
    were skipped because other agents were editing them. `BillingEstimateShareModal` is not
    converted.
12. **Production work (C12) not done:** every file-upload path uses the scanner
    (done 26 Dec 2026, kept by `EveryUploadIsScannedTest`), full secret scan, load tests (k6 scripts written, not run), accessibility checks (keyboard, screen
    reader, contrast), audit links for support-session actions, and a review of missing action codes.
13. **SYSTEM user (C1, C12, C13, C16):** scheduled jobs need an active SYSTEM user per tenant.
    Tenants without one are skipped. Test provisioning and the backfill end to end.
14. **Leave (C5):** rows marked `REVIEW_REQUIRED` in `app.leave_balance_duplicate_report` block
    leave credits until an Admin fixes them.
15. **Email outbox (C1):** a message can be sent twice if the server dies right after the
    provider accepts it. A provider idempotency key would fix this.
16. **School results publishing (BLK-09, built 22 Dec 2026, migration 155):** deliberate
    deviations from the V4.0 documents, recorded here so they are not mistaken for the spec:
    - D5 `publishResults` publishes an `app.exam` (the `marks_submission` model). The UI and
      teachers use the T7 model (`exam_cycle` / `exam_mark`). Migration 155 lets a
      `result_publication` point to an `exam_cycle_id` instead of an `exam_id` (exactly one of
      the two). This is a conflict between D4/D5 and the T7 prompt, which neither source
      resolves.
    - The publish gate `fn_publish_gate()` now has an exam-cycle branch: every active enrolled
      student of each in-scope paper's class needs an APPROVED mark (absent counts, as a mark).
      The report-card gate `fn_publish_gate(uuid,uuid)` now checks only the papers of the
      student's own class. Fee holds are unchanged.
    - Report-card generation from approved marks (`POST /report-cards/generate`) and publishing a
      whole class (`POST /report-cards/publish-class`) are not in D5. They were added at the
      user's request (one yearly card per student, plus a per-exam publish).
    - `POST /v1/tenants/{id}/result-publications` does not enforce the `Idempotency-Key` header
      yet. A duplicate publish is refused by the unique index instead (409 ALREADY_PUBLISHED).
    - School grades on report cards need an ACTIVE grading scheme; without one the grade is blank.

## 9. Testing still to do (all chunks)

- Run `sql/run_all.sh` on a fresh database **and** on one that already has the migrations.
  Include rollbacks. Check migration 65 → 80 both ways (C7) and 101 (C14).
- Run backend and frontend tests, lint and build. Nearly all chunk tests were written but never
  run by the agents.
- Run database-backed tests for fees: ledger posting, reversals, the `v_fee_invoice` view,
  transport and library charges, No-Dues, and locked periods (C12, C16).
- Run the cross-tenant and cross-institution access tests for salary, bank accounts, payslips
  and exports (C6).
- Visual checks at phone and laptop sizes, in light and dark themes (C16, C17).
- C11 lifecycle test needs: the Razorpay webhook secret (`EDU360_C11_RAZORPAY_WEBHOOK_SECRET`),
  a DPO login (`EDU360_C11_DPO_USERNAME` / `EDU360_C11_DPO_PASSWORD`), and a fake clock for
  library fines.

---

# Part 3. Open items from other deleted reviews (2026-12-02)

## 10. Security and performance audit, 17 Nov 2026 (`SECURITY_PERFORMANCE_AUDIT.md`)

Rechecked against the code on 2026-12-02.

**Still in the code:**
1. **SEC-03 (High):** `identity/TenantUserLookup.java` turns a `PENDING_ACTIVATION` account into
   `ACTIVE` on token exchange, with no audit record.
2. **SEC-06 (Medium):** `config/SecurityConfig.java` sets no CSP, HSTS or Referrer-Policy headers.
   (They may be set by the reverse proxy instead; decide which.)
3. **SEC-07 (Low):** `platformops/TenantManagementService.java` and
   `tenant/TenantRoutingDataSource.java` build `SET app.tenant_id = '...'` by joining strings.
   Use `set_config(..., true)` with a bound parameter (see section 3).

**Fixed since:** SEC-01 (error details leaked), SEC-02 (phone check bypass), SEC-08 (rate
limiting, now `security/RateLimitService`), PERF-01 (pages now lazy-loaded), PERF-02 (`findAll`
user list), PERF-04 (unused packages).

**Not rechecked:** SEC-04 (`/v1` paths missing from filter allow-lists), SEC-05 (staff directory
falls back to a generic name), PERF-03 (one audit write per staff row in lists), PERF-05
(calendar and grading lists have no paging), PERF-07 (big tables not virtualised), PERF-08
(no search debounce), PERF-09 (no cache headers for `/assets/*` in the proxy plan).

**Decisions still open:** OD-39 (how long idempotency records are kept), OD-59 (log one row per
list view, or one per profile viewed), and the use of `app.institution_scope = 'ALL'` during
tenant provisioning and go-live checks in `TenantManagementService`.

## 11. Timetable (`implementation/` registers)

1. **Conflict: warning or block?** V4.0 §8.3 [MD-05] says a teacher or room double-booking is a
   **warning, not a block**. But migration 65 adds database constraints
   (`ex_timetable_teacher_no_overlap`, `ex_timetable_room_no_overlap`) that **block** the save, and
   test `65t` expects them. Needs a Product Owner decision. Until then the screen must not suggest
   a warning can be overridden.
2. Publishing by class, teacher or room, version history and notifications are not confirmed.
   Do not add buttons for them until the backend supports them.

## 12. Tenant purge design (`E5-S4_PURGE_DESIGN.md`)

A design for permanently deleting a tenant's data. Kept as a reference only, **not approved for
build**. Parked until OD-06 (how long data is kept, and what may be destroyed) is decided. The
full design is in git history.

## 13. Accessibility and audit reviews (C12)

`C12_ACCESSIBILITY_REVIEW.md` and `C12_AUDIT_REVIEW.md` were source-only reviews, with nothing run.
The work left is listed in section 8, item 12, and section 9. The monitoring event list moved to
the appendix of `docs/OPERATIONS_RUNBOOK.md`.
