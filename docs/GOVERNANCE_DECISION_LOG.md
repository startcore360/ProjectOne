# EDU 360 — Governance Decision Log

This log records Product Owner decisions on open items from
`docs/EDU360_V4.0_Final/02_Product_Governance_and_Action_Register/*.xlsx` ("Open Decisions 136")
as they are formally approved or deferred. It is an **addendum**, not a replacement — the
original governance register sheet is the historical record of record and is never edited in
place; this log is where a decision's current status, impact and traceability live going
forward. Where this log and the original register disagree on a decision's status, this log is
authoritative for anything dated after it (see each entry's date), and the disagreement itself is
flagged, not silently resolved.

Cross-referenced from `docs/V4.0_SPEC_SUMMARY.md` §2 and §8 (navigation table).

**Decided by:** Product Owner, per message received 2026-11-04 (see "Source of this round" below).

---

## Decisions in this round — 2026-11-04

| Decision | Status |
|---|---|
| OD-03 | Approved |
| OD-10 / OD-80 | Approved |
| OD-09 | Approved |
| OD-01 | Approved |
| OD-62 | Deferred |
| OD-134 | Approved |
| SOURCE-GAP | Approved for next revision |

---

### OD-03 — Institution-level RLS

- **Decision title:** Whether institution-level RLS is enforced as an additional scoping layer under tenant-level RLS.
- **Product Owner decision:** Approved. Implement PTD-I1 exactly as already defined in the committed SQL bundle (`sql/03_bindings.sql`'s `RESTRICTIVE p_institution` policies on tables with an `institution_id` column).
- **Status:** Approved.
- **Architectural / functional impact:** Every request must carry institution scope (not just tenant scope) from the identity through to the DB session. This is additive to the existing tenant-RLS mechanism (`TenantContext` / `TenantRoutingDataSource`'s `SET app.tenant_id`) — it does not replace or weaken it.
- **Affected documents:** D1 (Part I, PTD-I1), D4 (`04_Database_and_Technical_Architecture.md`, `sql/03_bindings.sql`), `docs/V4.0_SPEC_SUMMARY.md` §3.
- **Affected epics/stories:** Institution setup (all 22 stories — nearly every one has "Scope: Own institution/college/school"); Users & roles (`USER_VIEW`, `ROLE_ASSIGN*` — scope checks); cross-cutting Foundation item 5 (tenant/institution context).
- **Dependencies:** None blocking — the SQL-side policies already exist and pass (verified live 2026-11-04: 97/97 SQL tests, 160 RLS-forced tables, re-run against the local Postgres 16.15 container). The only missing piece is the application-side GUC wiring.
- **Implementation status:** **Not implemented.** `TenantContext` (`api/src/main/java/com/edu360/api/tenant/TenantContext.java`) currently carries only `tenantId` + `isolationMode` + `dbConnectionRef`. There is no `institutionScope`/`institutionIds` field, and `TenantRoutingDataSource` sets only `app.tenant_id` on connection borrow — `app.institution_scope`/`app.institution_ids` are never set. Until this is built, institution-scoped queries fail closed (return nothing), per the existing fail-closed design — this is safe, just incomplete.
- **Outstanding actions:** Build as Foundation item 5 (tenant/institution context) — add `institutionScope`/`institutionIds` to `TenantContext`, set them from the verified identity (not the request body), wire `SET`/`RESET` for both new GUCs the same way `app.tenant_id` already works, do not redesign or weaken the existing `p_tenant`/`p_institution` SQL policies.

---

### OD-10 / OD-80 — Keycloak identity linkage

- **Decision title:** Keycloak realm model and application-user ↔ Keycloak-identity linkage.
- **Product Owner decision:** Approved. Accept the existing architecture as-is: realm-per-tenant Keycloak model, `user_identity_link` mapping, `UserIdentityLink`/`TenantUserLookup` as the architectural basis. Do not redesign.
- **Status:** Approved.
- **Architectural / functional impact:** None beyond what's already running — this decision ratifies existing code rather than requiring new work. `docs/KEYCLOAK_MIGRATION_PLAN.md` is no longer purely a plan for this part; its realm-per-tenant + identity-link proposal is confirmed as the accepted design.
- **Affected documents:** `docs/KEYCLOAK_MIGRATION_PLAN.md`, D1 (security/identity sections).
- **Affected epics/stories:** Sign-in and account (`AUTH_LOGIN`), Foundation item 6 (Identity).
- **Dependencies:** None.
- **Implementation status:** **Mostly implemented.** `identity/UserIdentityLink`, `identity/UserAccount`, `tenant/LoginTenantResolver`, `config/TenantIssuerAuthenticationManagerResolver` all exist and are covered by `TenantIssuerAuthenticationManagerResolverIT` (7 tests passing as of the last full suite run). **Not yet implemented:** per-role-type login rules (staff email+password / college-student Student-ID+password / parent mobile OTP / applicant OTP), two-step login for the roles the spec requires it for, and device/session management (`AUTH_DEVICES_MANAGE`).
- **Outstanding actions:** None required by this decision alone — the remaining gaps above belong to Sign-in epic stories 1 and 4, to be scoped in their own briefs.

---

### OD-09 — Audit-store integrity

- **Decision title:** How audit records are protected from tampering.
- **Product Owner decision:** Approved. Implement append-only audit records: a DB trigger blocking UPDATE/DELETE, consistent with the existing `fn_audit_guard` pattern in the SQL bundle. Capture create/edit/delete/approval/export/login/denied-access/sensitive-view events, each with actor, role, scope and correlation ID. Cryptographic hash-chain integrity is explicitly deferred to a separate, future, separately-defined requirement — do not build an undocumented crypto mechanism now.
- **Status:** Approved (append-only trigger + expanded event coverage); hash-chain integrity explicitly out of scope for now.
- **Architectural / functional impact:** `audit.AuditLog`/`AuditLogService` needs to grow from its current 5 event types to cover the full GUARD_AUDIT list, add `activeRole`, `scope`, and `correlationId` columns, and gain a DB-level append-only guard.
- **Affected documents:** D1 (GUARD_AUDIT, §2 of `docs/V4.0_SPEC_SUMMARY.md`), D4 (`fn_audit_guard` in `sql/02_rules.sql`), D8 (security controls).
- **Affected epics/stories:** Cross-cutting — every story's GUARD test (the fourth of each story's four ALLOW/DENY/SCOPE/GUARD tests) depends on audit coverage existing for that action.
- **Dependencies:** None blocking on its own, but it is a practical prerequisite for any story's GUARD test to be meaningful.
- **Implementation status:** **Partially implemented.** `audit/AuditLog.java` and `audit/AuditLogService.java` exist; `AuditEventType` currently has only `LOGIN_SUCCESS, LOGIN_FAILURE, LOGOUT, ACCOUNT_CREATED, PASSWORD_CHANGED` — no `CREATE/EDIT/DELETE/APPROVAL/EXPORT/DENIED_ACCESS/SENSITIVE_VIEW` categories. No append-only DB trigger exists on the audit table yet (current schema is Hibernate auto-DDL, not the SQL bundle's `app` schema — see OD-03's note on `TenantContext`/schema status). No `correlationId`/`activeRole`/`scope` columns exist yet.
- **Outstanding actions:** Scope as its own Foundation-item brief (item 9, "Audit") once the role model (Foundation item 7) exists enough to populate `activeRole`/`scope` meaningfully — building the full event taxonomy before there's a role to log against would be premature.

---

### OD-01 — PostgreSQL major version

- **Decision title:** Which PostgreSQL major version is the project standard.
- **Product Owner decision:** Approved. PostgreSQL 16 is the official EDU 360 database major version. No other major version without Product Owner approval.
- **Status:** Approved.
- **Architectural / functional impact:** None — ratifies current state.
- **Affected documents:** D4, `docker-compose.yml`, `ci.yml`.
- **Affected epics/stories:** None directly; infrastructure-level.
- **Dependencies:** None.
- **Implementation status:** **Already implemented and verified.** Local dev runs `postgres:16-bookworm`; `ci.yml`'s `database-migration-validation` job uses `postgres:16`; the SQL bundle was re-validated live on 2026-11-04 against Postgres 16.15 (97/97 PASS). No action needed.
- **Outstanding actions:** None.

---

### OD-62 — Role-template update behaviour

- **Decision title:** Whether updates to a role template propagate automatically or manually to existing institutions already using that template.
- **Product Owner decision:** **Deferred.** Remains undecided until `ROLE_CUSTOM_MANAGE` is implemented. Do not assume automatic propagation. Do not assume manual propagation. Do not implement either behaviour as if approved.
- **Status:** Deferred.
- **Architectural / functional impact:** None yet — explicitly blocked from having any.
- **Affected documents:** D3 (Baseline Templates / Template Governance sheets).
- **Affected epics/stories:** Users & roles story 9 (`ROLE_CUSTOM_MANAGE`).
- **Dependencies:** Blocked on `ROLE_CUSTOM_MANAGE` existing at all (which itself depends on Foundation item 7, the role/action model).
- **Implementation status:** Not implemented; correctly not implemented — nothing in code currently propagates template changes in either direction.
- **Outstanding actions:** Revisit when `ROLE_CUSTOM_MANAGE` is scoped. Do not build template-update propagation logic before that revisit, in either direction.

---

### OD-134 — Individual student creation permission

- **Decision title:** Whether creating a single student needs its own action code.
- **Product Owner decision:** Approved. Use the existing `USER_CREATE` action. No separate `STUDENT_CREATE` permission.
- **Status:** Approved.
- **Architectural / functional impact:** Confirms the action-catalogue mapping for `POST /v1/tenants/{tenantId}/students` — no new action code, no new permission-matrix cell, no new role-action pairs needed.
- **Affected documents:** D2 (action register), D3 (permission matrix), D5 (OpenAPI `x-action-codes` for the `students` resource).
- **Affected epics/stories:** Users & roles story 2 (`USER_CREATE`).
- **Dependencies:** None.
- **Implementation status:** Not implemented — `USER_CREATE` itself (and the student-creation endpoint) doesn't exist in code yet; this decision only fixes which action code it will use once built.
- **Outstanding actions:** None beyond building `USER_CREATE` as scoped in the Users & roles epic brief, using this action code.

---

### SOURCE-GAP — Role and Permission Management Rules

- **Decision title:** Whether the previously-missing "Role and Permission Management Rules" source document's proposed content is approved.
- **Product Owner decision:** Approved for the next requirements revision. All 12 sections approved as listed (see `docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md` for the full incorporated text).
- **Status:** Approved for next revision — **not retroactive V3.3 functionality.** This closes the previously-open High-severity finding (§5 of `docs/V4.0_SPEC_SUMMARY.md`: "one High-severity finding is open because its own source document was never supplied") going forward, but does not change what V3.3 already specified.
- **Architectural / functional impact:** Materially shapes Foundation item 7 (the 71-role/280-action authorisation model) — role ownership hierarchy, role lifecycle states (Draft/Active/Inactive/Archived), no-hard-delete, self-elevation/self-approval prohibition, and the separation of role/permission/scope/approval-authority as distinct concepts are now binding requirements on that model's design, not just recommendations.
- **Affected documents:** D1 (new section, next revision), D3 (role/permission documentation), `docs/V4.0_SPEC_SUMMARY.md` §2 (the "one High-severity finding... source document was never supplied" note needs updating to reflect this closure).
- **Affected epics/stories:** Users & roles story 9 (`ROLE_CUSTOM_MANAGE`) directly; Foundation item 7 (role/action model) as a binding design input; indirectly every story via the GUARD_CUSTOM_ROLE / GUARD_NO_SELF_APPROVAL / GUARD_ROLE_SCOPE_STATE cross-cutting rules this document reinforces.
- **Dependencies:** None blocking adoption of the rules as documentation. Implementation is blocked on Foundation item 7 existing.
- **Implementation status:** Documentation only at this stage — **no code implements any of this yet.** See `docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md` for exactly what was approved vs. what full section text was not supplied and is therefore not recorded as content.
- **Outstanding actions:** Incorporate as a binding input when the Foundation item 7 implementation brief is written. Do not build any role-management code against this decision until that brief is presented and approved per `CLAUDE.md`'s workflow.

---

## Source of this round

These seven decisions were supplied verbatim by the Product Owner in a structured governance
message dated 2026-11-04, specifying status, required content and explicit restrictions
(including: do not invent product behaviour, do not change existing SQL security rules, do not
create new permission codes without approval, do not implement deferred OD-62 behaviour, do not
treat this documentation update as completed software implementation). This log, together with
`docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md` and
`docs/REQUIREMENTS_TRACEABILITY_AND_GAP_UPDATE.md`, is the complete record of that message's
instructions being carried out. No code was written or modified as part of this update.

---

## Decisions in this round — 2026-11-07

**Decided by:** the project owner, in the Claude Code session of 2026-11-07. These entries extend the original register and are authoritative for anything dated after it. **The platform side is implemented (see "Implementation status" below). The tenant side is not.**

| Decision | Status |
|---|---|
| TPA-01 Top post authority | Approved, including decisions A to E |
| TPA-02 Keep or hand over a permission | Approved |
| TPA-03 Editable templates | Approved |
| OD-62 Role-template update behaviour | Approved; replaces the 2026-11-04 deferral |
| TPA-04 Safety rules stay | Approved |

### TPA-01 — Top post authority

- **Decision:** The top post at each level starts with authority over almost all work in its area, then hands work to others as staff join. Product Owner runs the platform. Inside a tenant the order is Management, then Vice Chancellor, then Principal or School Principal. Management is above the Principal in schools and colleges, and above the Vice Chancellor in universities.
- **Conflicts with (flagged, not silently resolved):** D3 CR-02 and D2 action 16 (only Admins build custom roles); the D1 Management row and D2 action 276 (Management oversees rather than operates); D1 V4-19 RD-G5 and the never-roll-down list (platform roles excluded from roll-down); the exact-scope rule in `PermissionEvaluatorService`; and the register's "Never allowed" rules that name a top post.
- **Action list:** `docs/TOP_POST_AUTHORITY_RULES.md`, reviewed and approved the same day. The Addendum's source-of-truth constraint says it does not alter permission mappings, so this entry is the deliberate change to those mappings.
- **Decisions on "Never allowed" rules that name a top post:** A, allow `USER_CREATE`. B, allow `ATTENDANCE_MARK` and `MARKS_ENTER` only by stepping in with a reason. C, allow `FEE_STRUCTURE_CREATE`, with approval by someone else. D, keep individual salaries locked (`SALARY_INDIVIDUAL_VIEW`; `PAYROLL_APPROVE_TOTALS` stays totals only). E, allow `GRADUATION_CONFIRM` only by stepping in with a reason.

### TPA-02 — Keep or hand over a permission

- **Decision:** When giving a permission, the giver chooses "shared" or "only this person". Either way the giver can take it back at any time. With "only this person" the work goes to that person by default, and the top post can act only by stepping in with a recorded reason.
- **Approvals:** Stepping in covers one step of one request, never the person's own request, and never skips a step.

### TPA-03 — Editable templates

- **Decision:** Top posts can fully edit role templates, within the safety rules. The 71 standard templates stay as the starting library, and each tenant or the platform edits its own copy. Platform roles become editable as well.
- **Conflicts with (flagged):** D3 RP-01 and D10 (standard roles are read-only); the closed list of six platform roles in D3 and `ck_platform_user_platform_role`.
- **Limits that stay:** D3 CR-01 (approved actions only), CR-03 ("Never allowed" stays blocked), CR-04 (nobody gives more than they hold or changes their own roles), and CR-10 (approval power comes only from approval chains).

### OD-62 — Role-template update behaviour (replaces the 2026-11-04 deferral)

- **Decision:** Edits made while creating a role apply only to that role. The creator can separately choose to update the template, and later roles then start from the updated suggestion. Existing roles never change automatically.

### TPA-04 — Safety rules stay

- **Decision:** These remain in force over TPA-01 to TPA-03: nobody approves their own request (Addendum rules 11 and 12); platform roles see tenant data only through a tenant-granted, ticket-bound, read-only support session of up to 24 hours (D1 MX-01); and tenant and institution separation stays enforced (Addendum rule 13).
- **Data protection approvals:** Tenant export, tenant deletion and retention approvals stay with a separate Data Protection Officer (D2 action 198, D1 §7).
- **Product Owner support access:** Product Owner may use a tenant-granted support session, in addition to the Support Manager named in D2 action 213. Product Owner and Platform Admin can no longer grant that access themselves.

### Implementation status (2026-11-07)

**Platform side: implemented, not yet committed.**
- **Database:** `sql/12_v41_platform_roles.sql`, `12d_v41_platform_role_templates.sql`, `12r_v41_platform_roles_rollback.sql`, with tests DB-98 to DB-112 in `13_tests_platform_roles.sql`.
- **Backend:** `platformops/role/`, and `PlatformPermissionService` now checks custom roles, handed-over actions and step-ins.
- **Screens:** Platform roles, Role templates and Platform users, with menus built from the actions the server allows.

**Choices made while building, for the Product Owner to note:**
- **Never in a custom role:** the four Data Protection Officer actions, `PLATFORM_USER_MANAGE` and `TENANT_DELETION_CONFIRM`. The last two stay with the Product Owner so nobody can raise their own access or take both steps of a deletion.
- **Not customisable:** the Product Owner and Data Protection Officer roles. The Data Protection Officer template is locked, and that role is assigned as the standard role.
- **Limits carried into custom roles:** a Billing Manager role can't hold `DISCOUNT_APPLY`, only a Support Manager role can hold `SUPPORT_ACCESS_USE`, and only the Product Owner can change plan prices.
- **Step-ins:** last 30 minutes. A handed-over action blocks the Product Owner only while an active person holds an active role with it, so an empty role never stops the work.
- **Managing roles and templates:** uses `PLATFORM_USER_MANAGE`, because no new action code was approved.
- **Raising support tickets:** moved from `/platform/support-tickets` to the tenant path D5 defines. Any signed-in tenant user may raise one.

**New API operations not in D5 (deliberate deviation, to add at the next D5 revision):** `/platform/me/permissions`, `/platform/role-actions`, `/platform/roles` and its lifecycle and take-back operations, `/platform/role-templates` and its reset and archive operations, and `/platform/step-ins`.

**Tenant side: implemented.** Top post authority for Management, Vice Chancellor, University Admin, and the Principals (College & School), including decisions A to E, 30-minute step-in window, locked actions, and audit trail foundation (14_v41, 15_v41, 16_v41, 17_tests_tenant_top_post), is fully wired, verified with DB-113..125, and active.


---

## Decisions in this round — 2026-11-09

**Decided by:** the project owner, in the Claude Code session of 2026-11-09.

### TPA-05 — University Admin is the top post of a university tenant

- **Decision:** In a university tenant, the University Admin sits above everyone. The order is University Admin, then Management, then Vice Chancellor, then Principal (College) or School Principal. The University Admin holds top-post authority (TPA-01 to TPA-03) across the whole tenant.
- **Replaces:** the tenant order in TPA-01 for university tenants only.
- **Limits that still apply (TPA-04):**
  - No self-approval.
  - Approval chains can't be skipped.
  - Data protection approvals stay with a separate Data Protection Officer.
  - Platform staff see tenant data only through a tenant grant.
  - Tenant and institution separation stay enforced.
  - Decisions A to E apply to the University Admin as to any top post.
- **Conflicts with (flagged, not silently resolved):**
  - **D1 Management row:** names Management as the tenant top for private institutions.
  - **D2 action 276 (`TENANT_OVERSIGHT_VIEW`):** gives Management oversight.
  - **D2 action 16 note:** limits the University Admin to university-office custom roles [C4].
  - **D3 RP-06:** names Management and the Vice Chancellor for roll-down changes.
  - **`ck_role_rolldown_override_set_by_role`:** allows the University Admin only for non-approval roll-down actions.
  - These need revisiting when this decision is implemented.
- **Open:** whether the College Admin or School Admin is likewise the top post of a standalone college or school tenant. This decision covers university tenants only. (Decided in TPA-06, 2026-11-28.)
- **Implementation status:** **Implemented.** `PermissionEvaluatorService` evaluates tenant-scoped University Admin across constituent institutions under TPA-01..TPA-05, enforces TPA-04 limits (personal and locked action exclusions), respects 30-minute step-in limits, and enforces `SCHOOL_PRINCIPAL` standard role code. Fully tested by DB-113..125 and unit test suites.

## Decisions in this round — 2026-11-28

**Decided by:** the project owner, in the Claude Code session of 2026-11-28.

### TPA-06 — The first user of a new tenant is its owner; School Admin and College Admin are top posts of a standalone tenant

- **Decision:**
  - When a platform admin creates a tenant, the first user holds the major rights of that tenant. They are the owner. They create staff and hire the Principal.
  - For a standalone school or college this is the **School Admin** or **College Admin**. For a university it is the **University Admin** (TPA-05).
  - The School Admin and College Admin set up at tenant creation are top posts across their standalone institution, under TPA-01 to TPA-03. They were not top posts before.
  - The creation screen asks who the first user is. Two choices are planned: the Admin owner, and a combined "Principal + Admin" owner who holds both permission lists.
- **Replaces:** the open point in TPA-05 (whether the College or School Admin is the top post of a standalone tenant). The order inside a standalone tenant is now Admin owner, then Management, then Principal.
- **Limits that still apply (TPA-04):** no self-approval, approval chains can't be skipped, personal actions and locked actions stay excluded, data protection approvals stay with the Data Protection Officer, and Decisions A to E apply.
- **Safeguards added:**
  - A School Admin or College Admin can be given at tenant scope only by tenant creation. Anyone given the role later gets it at one institution (`ADMIN_ROLE_REQUIRES_INSTITUTION`), so the top-post cover cannot be widened by assigning the role later.
  - The owner Admin (the one holding the tenant-scope assignment from tenant creation) counts as top governance in `UserGovernanceGuard` (T02), so the owner can reset or deactivate the Principal they hired, and lower roles (IT support, HR) cannot touch the owner. An ordinary School or College Admin assigned to one institution is unchanged: the Principal stays protected from them (A-06, REG-A06-2).
- **Not done yet (flagged, not silently resolved):**
  - **Principal + Admin owner:** the API accepts `firstUserRole = PRINCIPAL_ADMIN` and refuses it with `FIRST_USER_ROLE_NOT_AVAILABLE`. A new combined standard role would be unknown to about 25 role-keyed rules (approval routing, result publishing, leave approvers, merit-list approval, confidential grievances, two-step login). Each needs checking first.
  - **A single owner approving their own requests:** still blocked by the self-approval rule. A second person (for example the hired Principal) approves them.
  - **TOP_POST_AUTHORITY_RULES.md Appendix B:** it has no School Admin or College Admin column yet.
  - **How roll-down grants actions:** roll-down is a map and a set of overrides. Whether it gives a stand-in role extra actions has not been confirmed.
- **Implementation status:** **Implemented (Admin owner only).** `PermissionEvaluatorService.topPostCovers`, `RoleAssignmentService`, `UserGovernanceGuard`, `TenantCreateRequest.firstUserRole` and `TenantManagementService.createTenant`; screen: `CreateTenantModal`. Tests: `PermissionEvaluatorServiceTest`, `RoleAssignmentControllerTest`, `UserGovernanceGuardTest`, `PlatformTenantControllerTest`, `PlatformPages.test.tsx`.

### SES-01 — Users may stay signed in on several devices; one session per browser

- **Decision:** A user (tenant or platform) can be signed in on any number of devices at once. Signing in again from the same browser replaces that browser's previous session. Every user can see all their signed-in devices in "My sessions" and sign any of them out.
- **Replaces:** R2-11 / WF-35 "one phone and one computer per user", as encoded by `ux_user_device_1` on `app.user_device` (one active row per user and device class).
- **What did not change:** students and guardians may still be remembered for up to 60 days (`remembered_until`); that part of R2-11 is not affected.
- **Platform accounts:** they get the same device list (new table `platform.platform_user_device`), which the original design did not cover.
- **Known consequence:** sign-in tokens are kept per browser tab, so signing in from a second tab of the same browser signs out the first tab.
- **Implementation:**
  - `sql/18_v41_user_sessions.sql`, with rollback `18r_` and tests DB-126..137 in `19_tests_user_sessions.sql`.
  - Backend: `SessionService`, `DeviceDescriptor`, `KeycloakAdminClient.listUserSessions`, and the login flow in `AuthService`.
  - Frontend: the "My sessions" page and the `X-Browser-Id` header sent on sign-in.
- **Status:** Implemented.

## Decisions in this round — 2026-11-16

**Decided by:** the project owner, in the Claude Code session of 2026-11-16.

### MFA-01 — Getting back in when the authenticator stops working

- **Problem:** a person whose authenticator no longer matches (lost or new phone, deleted app, an old entry in the app) was locked out, with no way back in from the app. The specification did not cover this.
- **Decision:** three ways back in.
  1. **Admin reset ("Reset two-step login").**
     - Tenant users: new action `USER_MFA_RESET`, held by exactly the standard roles that hold `USER_PASSWORD_RESET_UNLOCK`, at the same scope.
     - Platform staff: the Product Owner, under the existing `PLATFORM_USER_MANAGE`, which is reserved and can't be handed over. This also closes plan story E8-S4 "Reset authenticator".
     - Nobody resets their own. A reason is required and audited. The person is told in-app. All their sessions end. The password is not changed.
  2. **Backup codes.**
     - Everyone with two-step login gets 10 one-time codes when the authenticator is set up. New codes can be issued later from "My profile" after re-entering the password.
     - Only BCrypt hashes are stored.
     - A code works once and never issues tokens by itself: it removes the old authenticator and leads straight to setting up a new one.
     - Wrong codes are limited to 5 per hour per account.
     - This is how a Product Owner recovers alone.
  3. **Emergency procedure** (`docs/MFA_EMERGENCY_RESET_RUNBOOK.md`): when someone has lost both the phone and the codes. The reset is recorded and checked afterwards by the Data Protection Officer.
- **Limits that still apply (TPA-04):** no self-service bypass of the second factor without a backup code; tenant and institution separation unchanged; custom roles are not widened automatically.
- **Implementation:**
  - Database: `sql/51_v41_mfa_recovery.sql` (with `51r_`, `51t_`); `USER_MFA_RESET` also listed in `05_ref_data.sql`; reference counts updated (279 → 280 actions, 281 → 282 with roll-down).
  - Backend: `UserMfaResetController`, `PlatformUserMfaResetController`, `MfaRecoveryService`, `AuthService.loginWithRecoveryCode` / `issueRecoveryCodes`, `KeycloakAdminClient.removeOtpCredentials`.
  - Frontend: sign-in "Problem with your code?" and "Use a backup code"; backup codes shown once after set-up; "Reset two-step login" on the user detail and platform users screens; "Get new backup codes" on "My profile".
- **Status:** Implemented.

## Decisions in this round — 2026-11-29

### TPA-07 — The owner handles salaries and payroll; can hand them over later

- **Problem:** Decision D (TPA-01) kept individual salaries locked for everyone. A school or college cannot run without paying staff, and the owner is the only person there on day one.
- **Decision (product owner, 2026-11-29):** the owner posts (School Admin, College Admin, University Admin, Management) may **see individual salaries and run payroll** from the start. Later the owner can hand payroll to a named person (for example a Payroll Officer or Accountant) using the same "hand over, step in, take back" rule as TPA-02.
- **Replaces:** Decision D of TPA-01 for owner posts only. `SALARY_INDIVIDUAL_VIEW` and `PAYROLL_APPROVE_TOTALS` leave the locked list for owner posts.
- **Limits that still apply (TPA-04):**
  - Nobody approves a payroll run they prepared, and nobody approves their own salary or leave-pay change. A second person is needed (Principal or Management); the owner can step in only on steps that are not their own request.
  - Every view of an individual salary is written to the audit log with who and when.
  - Teachers and other staff see only their own payslip. Platform staff never see tenant salary data.
  - A locked payroll month cannot change without an unlock request.
- **Implementation:** planned in chunk C6 of the owner lifecycle plan (deleted 2026-12-02; see `docs/OPEN_ITEMS_AND_DECISIONS.md`). Change `PermissionEvaluatorService.LOCKED_ACTIONS` and the gained-action list at the same time as the payroll tables, with tests.
- **Status:** Decided. Not implemented yet.

## Decisions in this round — 2026-12-01

**Decided by:** the project owner, in the Claude Code sessions that built this feature (signed off on 2026-12-01).

### SAC-01 — Staff self-attendance check-in (selfie + location), an approved addition beyond V4.0

- **Problem:** V4.0 has no way for staff to record their own arrival. Attendance in V4.0 is marked by a teacher for students (`ATTENDANCE_MARK`). Biometric devices are out of V4.0 scope. Institutions asked for a simple "I am here" check-in from a phone or laptop.
- **Decision:** add staff self-check-in as a scope addition beyond V4.0. A staff member checks in once a day with a fresh camera photo and their current location. The rules:
  1. **Fresh selfie, basic liveness only.** The browser takes three quick frames from the live camera. A simple server check scores whether the frames look like a live camera, not one still image. A saved photo cannot be used: the photo must be uploaded in the last 10 minutes and never used before.
  2. **Liveness is not identity.** There is **no automated face matching**. The score never says who the person is. Screens and the consent notice say this in plain words.
  3. **Strict geofence, no bypass.** Each institution sets a campus point, a radius and a "worst allowed GPS accuracy". A check-in outside the radius, or with worse accuracy, is refused. It is never sent for approval and nobody can override it. Each refusal is audited.
  4. **Phone and laptop browsers, same rules.** There is no separate mobile app and no device-based exception. The device type is stored for information only.
  5. **Consent first, stored on the server, versioned.** Before the first check-in the staff member reads a notice and accepts it. The server stores who accepted, which version, at which institution, and when. A check-in without consent for the current version is refused. Changing the wording means a new version, and everyone is asked again.
  6. **Configurable retention.** Each institution sets how many days to keep check-in photos. After that, a daily job deletes the photo. The attendance record (date, time, status, distance, review trail) is kept.
  7. **One check-in per staff member per day.** "Day" means the institution's own local day, from the time zone the institution sets.
  8. **Doubtful liveness goes to a person.** A low score never rejects the check-in. It is saved as `PROVISIONAL` and sent for approval: Teacher → HOD of their own department; HOD → Principal; Accountant or other staff → the HOD of their department if they have one, else the Principal; Principal → the higher authority the institution sets (for example Management or the Governing Body Approver).
  9. **Not reviewed by day end → `CHECK_IN_ONLY`.** This is its own status. It is never shown or counted as present or absent. The approval moves up one level (HOD → Principal, Principal → the set higher authority) and can still be approved or rejected later.
  10. **Everything is audited.** Submit, consent, each hard refusal, approval, rejection, day-end change, start of a blocked review, settings change, each view of someone else's photo, and each photo deletion.
  11. **Approval routing is configurable.** It uses the shared approval engine, so delegation, roll-down overrides and the self-approval ban all apply. The Principal's reviewer is set per institution.
- **Explicitly excluded:**
  - Biometric **hardware** (fingerprint, face terminals, RFID). The V4.0 exclusion is unchanged.
  - Automated face matching or any face recognition.
  - Any way to bypass the geofence or the accuracy limit.
- **Why:** the photo plus a person's review discourages proxy check-ins. The geofence stops check-ins from home. Keeping liveness weak but honest, and sending doubtful cases to a person, avoids wrongly marking a real staff member absent. Not using face matching avoids storing face templates (biometric data) at all.
- **New action codes (V4.1, `sql/76`, `sql/113`):**
  - `STAFF_ATTENDANCE_CHECKIN_SUBMIT` — every staff role (`ref.standard_role.is_staff`). Personal action.
  - `STAFF_ATTENDANCE_CHECKIN_REVIEW` — College and School Principal, HOD, Management, Governing Body Approver. Approval action.
  - `STAFF_ATTENDANCE_CHECKIN_LOCATION_MANAGE` — College and School Principal.
  - `STAFF_ATTENDANCE_CHECKIN_RETENTION_PURGE` — given to no role. Only the system retention job uses it, so the deletion can be audited.
  - These add four rows to `ref.action_catalog`, beyond the 280 counted under MFA-01.
- **Related fixes made while building it:**
  - **HOD department scope in the shared approval engine.** An HOD holds a department-level role. The engine used to check every approver at institution level, so an HOD's approval never matched and was always denied. New `approval/ApprovalScopeResolver` now checks an HOD at the department of the request (from the requester's active staff assignment) and checks everyone else at institution level as before. It covers staff leave and staff check-in requests. **Side effect:** HOD steps on college faculty leave requests now work too; before, they were always denied. If the department cannot be worked out for certain, it fails closed (HOD denied, as before).
  - **Migration 112 restores the `ADMISSION_DOCUMENT` upload type.** Migration 63 added it to `ck_file_object_purpose`, but 66 and 72 later rewrote the list without it, so admission uploads were refused by the database. `sql/77_v41_file_purpose_reconcile.sql` adds back every value `FilePurpose.java` can write, without restating the list, and records what it added so its rollback removes only that.
- **Implementation:**
  - Database: `sql/76_v41_staff_attendance_checkin.sql` (tables `app.institution_attendance_location`, `app.staff_attendance_checkin`, `app.staff_reference_photo`; trigger `fn_checkin_capture_guard`; one-per-day index; approval process `STAFF_ATTENDANCE_REVIEW`), `sql/77_v41_file_purpose_reconcile.sql`, `sql/78_v41_staff_checkin_consent_and_retention.sql` (table `app.staff_checkin_consent`; photo purge columns; the guard's one allowed purge change), each with `r` (rollback) and `t` (tests) files.
  - Backend: `api/.../attendance/staffcheckin/` (controllers, `StaffCheckInService`, `StaffCheckinApproverResolver`, `BasicLivenessVerifier`, day-end and retention jobs), `approval/ApprovalScopeResolver`, and changes in `ApprovalInboxService`, `files/JdbcFileAccessPolicy`, `files/FileService`.
  - Frontend: `app/src/features/staff-checkin/` — "My check-in" (`/attendance/check-in`), "Staff check-in review" (`/attendance/check-ins/review`), "Staff check-in location" (`/university/setup/check-in-location`); a link from the approvals inbox.
  - Walk-through: `docs/E2E_FLOW/staff.md` and `docs/E2E_FLOW/tenant-admin.md`.
- **Known open items (flagged, not silently resolved):**
  - **Consent withdrawal is not built.** A staff member can accept but cannot withdraw. Consent rows are append-only, so withdrawal needs its own design.
  - **Legal-hold subject id is ambiguous.** `app.legal_hold.subject_id` for a STAFF hold could be a user account id or a staff profile id. The purge checks both to be safe. Who places and releases holds is still open (OD-34), so no screen creates one yet.
  - **HOD step with no HOD does not roll down in practice.** When the department has no HOD, the step is raised for the HOD role with no named person. The resolver's comment expects roll-down to find a stand-in, but this was reported not to happen. Today such a check-in waits until day end and then moves to the Principal.
  - **The department is read when the decision is made, not when the check-in was made.** If a staff member changes department in between, the new department's HOD decides.
  - **The Principal's reviewer is only checked to exist and not be a Principal role.** The screen offers Management or Governing Body Approver only. The server does not check that the role is actually above the Principal, so a direct API call could set a lower role.
  - **Day-end escalation happens once.** A `CHECK_IN_ONLY` record that the next level also leaves alone stays with that level; it is not escalated again.
  - **`app.staff_reference_photo` is unused.** It was created in 76 for an enrolment photo. This feature does not collect one, because there is no face matching.
  - **One SQL column comment is out of date.** The 76 comment on `staff_attendance_checkin.status` says outside-geofence check-ins become `PROVISIONAL`. The code hard-blocks them instead. 76 is committed history, so a later migration should correct the comment.
  - **Not yet verified on a live dev stack or in a real browser.** Backend unit tests, frontend tests and SQL tests (`76t`, `112t`, `113t`) were written and reported passing by the build sessions. The `*IT` tests, real RLS, real camera, real GPS on phone and laptop, and the scheduled jobs against a real database still need a manual pass.
- **Status:** Approved. Implemented (backend, frontend, SQL). Migration 76 is committed; the rest is not committed yet. Live-stack and browser verification pending.

## Decisions in this round — 2026-11-29

### TPA-08 — OD-20: Rooms are first-class institution entities

- **Decision (Product Owner, 2026-11-29):** implement `app.room` as a real institution-scoped entity with a name, kind (`CLASSROOM`, `LAB`, `GROUND`, `HALL`, `OTHER`), optional capacity, and `ACTIVE` / `INACTIVE` status.
- **Timetable compatibility:** add nullable `app.timetable_slot.room_id` with a tenant-and-institution-scoped foreign key. Keep `room_label` unchanged and do not rewrite legacy timetable rows.
- **Subject classification approved with C2:** add `app.subject.category` with `COMPULSORY`, `OPTIONAL`, and `LANGUAGE`. Backfill existing elective subjects as `OPTIONAL` and all other existing subjects as `COMPULSORY`; preserve `is_elective` and enforce consistency.
- **Decision number:** TPA-08 (next free Tenant/Product Admin decision number); closes OD-20.
- **Status:** **Decided, implemented in C2** (database migration 80 and application integration).

## Decisions in this round — 2026-12-02

### TPA-09 — The School Admin may lock a term; a term is open until someone locks it

- **Decision (Product Owner, 2026-12-02):** the School Admin, as the top post of a school, holds `TERM_LOCK` (own institution) as well as `TERM_UNLOCK`. Before this the standard template let only the School Principal lock a term.
- **Term rule (same decision):** a term is **open until a lock record exists**. A LOCKED record locks it, a 72-hour temporary unlock opens it again, and an unknown tenant or missing scope still counts as locked. Migrations 66 and 68 had made "no record" mean locked, which stopped a new school from saving attendance or marks. Migration 121 restores the original V4.0 rule from `02_rules.sql`.
- **Where:** `sql/121_v41_term_open_until_locked.sql`, `sql/122_v41_school_admin_term_lock.sql` (with rollbacks and tests `121t`, `122t`).
- **Known open items (flagged, not silently resolved):**
  - **College Admin is unchanged.** It still holds `TERM_UNLOCK` but not `TERM_LOCK`. The same reasoning probably applies; no decision has been taken.
  - **No automatic end-of-term lock.** Nothing locks a term when its dates end. Someone must press Lock term.
  - **Not yet verified in a real browser** on the Term locks screen.
- **Status:** Approved. Implemented in the database and applied to the dev database. Not committed.

### TPA-10 — Fee submit may wait for an approver who has not signed in

- **Decision (Product Owner, 2026-12-02):** a fee structure may be submitted when the independent approver account exists but is still `PENDING_ACTIVATION`. The request stays pending until they sign in and approve. Submit is still blocked when no independent approver exists. Self-approval stays blocked.

### TPA-11 — School Admin does library and certificate work

- **Decision (Product Owner, 2026-12-02):** the School Admin holds library management and certificate approve, prepare and revoke actions for the own institution (migration 126). College Admin is unchanged. Personal actions are not granted.
- **Flagged:** `docs/TOP_POST_AUTHORITY_RULES.md` leaves `CERTIFICATE_PREPARE` blank for the School Principal; this decision covers the School Admin only.

### TPA-12 — School admissions are by class

- **Decision (Product Owner, 2026-12-02):** a school admission cycle is for a class; a college cycle stays for a program (migration 128).
- **Flagged:** D1 describes seat allocation by course or program and places Admissions in Phase 2.

### TPA-13 — Standalone owner sees staff pay and check-ins; staff emergency contact (2026-12-03)

- **Decision (Product Owner):** the School or College Admin of a standalone tenant sees staff salary, masked bank details and check-in figures. Salary and bank follow TPA-07, which the server already applies. Migration 130 grants `STAFF_ATTENDANCE_CHECKIN_REVIEW` to those two roles.
- **Flagged:** that action also allows reviewing check-ins, not only viewing them. Self-approval stays blocked.
- **Staff emergency contact:** name, relationship and mobile are stored (migration 131), edited with the same permission as the staff record.

### TPA-14 — Standalone owner runs approvals, admissions and school policy (2026-12-03)

- **Decision (Product Owner):** the tenant-wide School Admin or College Admin of a standalone tenant gets approvals, delegation, messages, application scrutiny, merit list generate and **approve**, seat allocation, academic governance and missing roles (migration 132). University groups are unchanged for now.
- **Changes:** D2 action 20 limited merit list approval to the Principal. The standalone owner may now approve too; it still cannot be delegated.
- **Flagged:** nothing stops the same person generating and approving a merit list (this was already true for a Principal).
- **Not granted yet:** marks entry and assignments, because those screens ask the user to type internal IDs. Confidential grievance cases stay with the Principal and committee.

### TPA-15 — Standalone owner edits standard roles (2026-12-03)

- **Decision (Product Owner):** the tenant-wide School Admin or College Admin of a standalone tenant may change what a standard role does in their own institution, and reset it to default. This builds TPA-03 for standalone tenants only.
- **Limits:** their own role cannot be changed. Locked permissions and approval actions cannot be added or removed (CR-03, CR-10). Nobody adds or removes a permission they do not hold (CR-04). University tenants are unchanged.
- **Changes:** only this tenant's app.role_action rows. The platform standard list is not touched and is what reset restores. Changes are audit logged. No database migration.

### TPA-16 — Standalone school approval hierarchy (2026-12-05)

- **Decision (Product Owner):** a STANDALONE_SCHOOL tenant follows its own approval ladder. Colleges, universities and university-group schools are not changed.
- **Payroll** (salary change, monthly run, unlock, bank change): Principal first. If the Principal is the requester, Management. If Management is the requester, the Governing Body Approver.
- **Money items** (payroll, fee structure, concession, scholarship, receipt cancel, late fine, fee month unlock): after the first approver, Management approves as a final step. If there is no Management post the Governing Body Approver acts; if there is neither, the step is skipped. Nobody acts at two steps.
- **Concession and scholarship:** Principal then Management. This replaces the Management-first rule (PO-T04) for standalone schools only.
- **Records** (exam timetable, attendance correction, bulk attendance upload, guardian change, promotion, certificate, withdraw a published result): Vice Principal first. The Principal when there is no Vice Principal or the Vice Principal is the requester.
- **Notices and community posts:** teachers, staff and the School Admin need the Principal. Management publishes directly.
- **No send-back:** an approver rejects with a reason and the requester submits again.
- **Missing posts** use the standalone school fallback table (docs/STANDALONE_SCHOOL_HIERARCHY.md).
- **Changes:** PAYROLL_APPROVE_TOTALS may be held by Management and the Governing Body Approver of a standalone school (Decision D and OPEN_ITEMS #16 no longer apply there). The Vice Principal gets five more approval actions. The School Admin no longer publishes notices directly. New optional role Office / Admin Manager, with no approval rights.
- **Flagged:** receipt cancellation, late fine cancellation, fee month unlock and school result withdrawal are not built yet (Phase 5 of the plan).

### TPA-17 — Grievance handling in a standalone school (2026-12-05)
- **Decision (user, option "Management as the fallback"):** in a STANDALONE SCHOOL the tenant-wide Management and Governing Body Approver can view, assign, hold hearings on, resolve and see evidence for confidential grievance cases, next to the Principal. They can also be the investigator. This covers a case where the Principal is the accused.
- **Still excluded (PO-T05 unchanged):** the accused person, and the accused's immediate Head of Department, see nothing. Custom roles never get these actions. Colleges, universities and university-group schools are unchanged (the grants are per-tenant rows; the database rule checks the tenant type).
- **Where:** `sql/143_v41_standalone_grievance_fallback.sql` (grants + `fn_complaint_guard`), `PermissionEvaluatorService` (PO-T05 role boundary and top-post cover), `GrievanceService.assign` (investigator rule), `EventNotificationJob` (they are told when a grievance arrives).
- **Deviation noted:** D3/PO-T05 says only the ICC and the institution Principal. This is a deliberate, narrower-than-university exception for schools that have no ICC. Raise it again if a school group is later treated as a standalone school.

### TPA-18 — Principal screens that said "no permission" (2026-12-06)
- **Finding:** the Principal's 102 actions are all decisions and oversight (matches TPA-16). The 403s came from read-only screens that called School-Admin-only APIs, and from "all students" searches that ran at tenant scope for an institution-scoped Principal.
- **Change (no new permission granted):** the lists of academic years, weekly offs and local calendar events can be read by anyone who may view the timetable (or manage the structure for academic years). Writing is unchanged. A student search with no institution now uses the caller's own institution when the active role is institution-scoped.
- **Not changed:** `APPLICATION_VERIFY` already belongs to the School Admin (migration 132); admission document checks stay daily work, not a Principal decision.
- **Where:** `MasterCalendarService.listAcademicSessions`, `WeeklyOffRuleService.listRules`, `CalendarEventService.listLocalEvents`, `StudentDirectoryService.list`.

### TPA-19 — Timetable: limits, publishing and changes after publishing (2026-12-08)
Applies to every tenant type; no permission is added or removed (all actions stay `TIMETABLE_BUILD` / `TIMETABLE_VIEW`).
- **Teacher weekly limit stays 30 periods.** A teacher above it is shown in the result as "X has N periods a week but only C free periods. Give K of them to another teacher, or lower the periods a week", with a button to the teacher allocation screen.
- **One subject with several teachers in one section is allowed** (for example split groups). It is shown as a "Check:" warning only and never blocks.
- **A made timetable is published only as a whole.** Publishing one of its periods on its own is refused (`TIMETABLE_PUBLISH_WHOLE_DRAFT`), so the completeness, clash and teacher-limit checks always run. Hand-made single periods can still be published one by one.
- **Changes after publishing use an edit copy with a start day.** The published timetable is copied as a draft; when it is published from day D, the old periods end on D-1 (history and attendance already taken stay correct), old periods not yet started are replaced, and the copy goes live from D. D cannot be in the past or after the school year.
- **"Make it again" replaces the previous unpublished draft** for the same scope, so only one draft exists.
- **A class has one lesson at a time.** Adding or moving a period refuses a busy class, teacher or room in plain words (who is there, and what to do next); the grid offers "Swap these two lessons" or "Choose another time".
- **The grid shows the timetable that applies today** unless a date is picked; later published changes are counted in the hint.
- **Every failure says how to fix it**, with a button to the right screen where one exists, or "Try again" for network and server errors.

### TPA-20 — Two approvers for money and salary, one approver elsewhere (2026-12-17)
Closes QA items **S-02** and **S-10** ("who gives the final approval").
- **Decision (user, 2026-12-16, "go with recommended"):** money and salary items keep **two** approvers (the first approver, then a final Management step); every other kind of approval needs **one** approver. This is the same rule already ratified in **TPA-16** (2026-12-05) for standalone schools, now confirmed as the general intent for S-02/S-10.
- **Status:** no code change — the approval chains already follow TPA-16. This entry exists only to mark S-02/S-10 closed and to point future readers at TPA-16 for the exact ladder and fallbacks.

### TPA-21 — "Return for correction" (S-13) is still OPEN — conflicts with TPA-16 (2026-12-17)
- **User asked for (2026-12-16):** add a "return for correction" (send-back) step to leave and marks approvals, so an approver can hand a request back to be fixed instead of rejecting it.
- **Conflict flagged, not resolved:** **TPA-16** (2026-12-05) explicitly decided **"No send-back: an approver rejects with a reason and the requester submits again."** Building S-13 would reverse that ratified decision.
- **Status: BLOCKED pending the user's choice** between (a) keep TPA-16 "reject + resubmit" everywhere, (b) allow send-back only for leave and marks (a named exception to TPA-16), or (c) replace TPA-16's no-send-back rule entirely. No code written until this is decided.

### TPA-22 — Fee setup, exam dates, class teacher marks review and notices on Approvals (2026-12-25)
Four decisions by the user, 2026-12-25, after the "Exams bug log" and "Issues in EDU 1.1" reviews.
- **Fee setup:** every School Admin may set up fee items and the fee policy (`FEE_POLICY_SET`) for their **own school**. Before this only a tenant-wide owner post could. Approving fees (`FEE_STRUCTURE_APPROVE`) stays with the Principal. Migration `sql/161_v41_school_admin_fee_policy.sql`.
- **Exam dates:** marks can be entered from the exam day, never before it. Exam results can be published from the day of the last paper of that class, and report cards from the day of the last exam of the year (or semester). The screens say from which day. "Today" is the tenant's own calendar day. Applies to every tenant type and every role.
- **Class teacher marks review:** being assigned as class teacher of a section is enough to review that section's marks. The `CLASS_TEACHER` role is not needed as well. This covers only the class teacher step of `MARKS_SCHOOL` and only the assigned section; nobody reviews marks they sent. When the class teacher is replaced, reviews that are still waiting move to the new one.
- **Notices on Approvals:** the Approvals page lists notices waiting for the user and recently decided ones, with a link. Approving stays on the Notices page.

### TPA-29 — Class teacher: guardians, who a teacher may write to, own marks, homework alerts (2026-12-26)
Decisions by the user, 2026-12-26, after the "Class Teacher end-to-end test" report.
- **Guardian details:** the Principal and the student's own class teacher may see a student's guardians. Adding and changing them still needs `GUARDIAN_LINK` (School or College Admin). D2 has no "view guardians" action, so the two roles are checked in `GuardianViewAccess`. **Extends the documents, flagged.**
- **Who a teacher may write to:** notices and messages from a teacher role go only to sections they teach or are class teacher of. A whole class, semester or programme is allowed only when every section with students in it is their own. A college teacher may also write to their own department (`NOTICE_PUBLISH_CLASS_DEPT`); this is a reading of the rule, flagged. A parent whose account is not activated yet counts as a parent, not as staff. A teacher's class notice is still published without approval (QA-064).
- **Marks (defect fix):** a teacher opens, enters and sends marks only for the sections or subject groups they teach that subject to. The exam controller is not limited.
- **Absent in an exam:** counts as 0 in the total and the percentage, and the subject is shown as absent. This confirms how it already worked.
- **Homework alerts:** parents with an active link get an in-app alert when homework for their child's section is published. Migration `sql/168`. Students are not alerted.
- **Homework due date:** work whose due time has passed cannot be saved or published.

### TPA-28 — The School or College Admin sets the logo (2026-12-26)
Decision by the user, 2026-12-26.
- The School Admin and the College Admin add, change and remove the logo of their own school or college. Until now only the platform team could (`TENANT_SETTINGS`, D2 row 205). The platform team still can. **Extends the documents, flagged.**
- No new action code: the active role must be one of these two and hold `ID_CARD_TEMPLATE_MANAGE`. The Principal does not set the logo.
- In a group of institutions the logo is shared, so the Admin of one institution cannot change it.
- PNG only, up to 512 KB, with a virus check. The screen turns a JPG into a PNG. Colours stay with the platform team.
- `sql/167` adds one function for this write; `edu_app` gets no write access to `platform.tenant`.

### TPA-27 — Assignments by taught subject, and own approved salary (2026-12-26)
Decisions by the user, 2026-12-26, after the tester report "bugs chart today".
- **Assignments:** a teacher role creates assignments only for the sections and subjects given to them (subject allocation). The server refuses others. This is the document rule "Assigned subjects" for `ASSIGNMENT_CREATE`. Subjects are still created by the Admin.
- **Class teacher and the timetable:** stays view only (`TIMETABLE_VIEW`), as in the documents.
- **Own salary (extends, flagged):** staff see their own current approved salary on My payslips, with `SELF_SERVICE_VIEW`. The document text names only "own payslips". Waiting and rejected changes are not shown. Every view is recorded.
- **Photos:** when an office role removes a photo, the photo that person uploaded themselves is removed too.

### TPA-26 — The Platform Owner can turn two-step login on or off for the whole application (2026-12-26)
Decision by the user, 2026-12-26.
- **Decision:** one switch on the platform Security screen (`SECURITY_POLICY_SET`, Product Owner only) controls two-step login for the platform and every tenant, production included. There is no per-user or per-role setting.
- **Overrides (flagged):** D1 NF-09 (also F-14, C6) and PD-8, which make two-step login mandatory for the listed roles. While the switch is off, a password alone is enough for every account.
- **When on:** the same roles as before need a code. It is on by default, and stays on if the saved policy cannot be read.
- **When off:** saved authenticators and backup codes are kept and work again when it is turned on. A change applies from each person's next sign-in; open sessions are not ended.
- **Unchanged:** password rules, lockout and idle timeout. `platform.platform_user.mfa_required` stays true in the database; the switch decides.

### TPA-25 — Approved exam timetables are closed, and parent result downloads (2026-12-26)
Two decisions by the user, 2026-12-26.
- **Approved exam timetable:** no paper can be added to it. A missed paper goes into a new exam cycle, which is sent for approval. Applies where exam timetables need approval (standalone schools and standalone colleges). Other tenants have no approval step and are unchanged.
- **Parent downloads:** a parent may download the PDF of a linked child's published marksheets and report cards (`RESULT_VIEW_OWN`), with the same checks as the results list. This extends the student download in TPA-24.

### TPA-24 — Deactivating governance members, and student result downloads (2026-12-26)
Two decisions by the user, 2026-12-26.
- **Governance members** (Management, Vice Chancellor, Governing body approver, Data protection contact): only the top post of the tenant may deactivate them, and there is no delete. The top post is the owner Admin (TPA-05, TPA-06): the School Admin or College Admin from tenant creation, or the University Admin. Deactivation is permanent; the person stays on the Governance list as "Deactivated".
- **Extends (flagged):** the standard template limits `USER_DEACTIVATE` to "Own institution". These members belong to no institution, so for them alone the check runs for the whole tenant. Other roles with `USER_DEACTIVATE`, such as IT, are unchanged.
- **Student downloads:** a student may download the PDF of their own published marksheets and report cards (`RESULT_VIEW_OWN`). Drafts and withdrawn results cannot be downloaded.

### TPA-23 — Standalone college approval hierarchy (2026-12-25)

- **Decision (user, product owner, in chat):** "Standalone college ladder = copy TPA-16 with college posts; keep HOD and HR Manager steps; records go to the Principal (VP only exam timetable, D1 §13.3)".
- **Scope:** STANDALONE_COLLEGE tenants only. University colleges, universities and schools are unchanged.
- **Money** (salary change, payroll run, payroll unlock, fee structure, concession, scholarship, receipt cancel, fee month unlock, bank account change): the preparer submits. The Principal (College) approves first, else Management, else the Governing Body Approver. Management gives the final step, else the Governing Body Approver. Payroll run and salary change get an HR Manager verify step first when there is an HR Manager.
- **Fee exception:** Accountant → Management → Principal (D1 §7.1).
- **Records** (guardian change, promotion, certificate or record correction, bulk attendance, withdraw a result): one step. Principal, else Management, else the Governing Body Approver.
- **Exam timetable:** Vice Principal (College), else Principal.
- **Unchanged:** attendance correction (Faculty → HOD) and staff leave (faculty → HOD → Principal; non-teaching → HR Manager → Principal). The Principal's own leave goes to Management, else the Governing Body Approver.
- **Always:** nobody approves their own request, and one person never decides two steps.
- **Missing posts:** use the table in docs/STANDALONE_COLLEGE_HIERARCHY.md (context STANDALONE_COLLEGE, migration 163).

**OPEN POINTS (flagged, not resolved):**

1. **One approver or two for money.** D1 §7.1 and D6 sheet "Approval Chains" give most college money items **one** approver (Principal). This decision adds a final Management step, following the general intent of **TPA-20** (two approvers for money and salary).
2. **Concession and scholarship order.** D1 §7.1 says Principal. **PO-T04** (docs/TENANT_COMPLETION_PLAN.md, about line 731) says Management first. This decision uses Principal, then Management.
3. **Items D1 §7.6 does not cover.** It is silent on who approves a salary change (other than the Payroll Officer's own), a payroll unlock and a bank account change. D1 §7.6 also says the Principal sees **totals only**, never individual salaries (C11). Approving one person's salary or bank change would show the Principal and Management individual data. **Resolved 2026-12-25 (user):** showing one person's salary or bank change to the Principal and Management when they approve it is accepted, the same as standalone schools.
4. **Owner approvals.** **TPA-14** gives the standalone College Admin approval rights. **D1 §13.1** says the College Admin configures and monitors and does not approve leave. It is not decided whether the owner keeps any approval rights as a stand-in under this ladder.
5. **Notices and community posts** were not part of this decision. They work as before.
