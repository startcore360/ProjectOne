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

## How this file is organised (since 2026-12-29)

**This is the only file for decisions that are made.** Decisions still needed are in `PROJECT_TRACKER.md`, section 6.

| Part | What is in it |
|---|---|
| Part 1 | Official decisions: OD, SOURCE-GAP, TPA, SES, MFA and SAC numbers |
| Part 2 | User decisions of December 2026 (UD-01 to UD-67), and older ones from November |
| Part 3 | Platform decisions (PD-7 to PD-11). Moved from `PLATFORM_COMPLETION_PLAN.md` |
| Part 4 | Tenant decisions (PO-T01 to PO-T06). Moved from `TENANT_COMPLETION_PLAN.md` |
| Annex A to E | Full text of five rule files that were separate before |

Code comments and older entries still use the old file names. Find them here:

| Old file in `docs/` | Now |
|---|---|
| `TOP_POST_AUTHORITY_RULES.md` | Annex A |
| `STANDALONE_SCHOOL_HIERARCHY.md` | Annex B |
| `STANDALONE_COLLEGE_HIERARCHY.md` | Annex C |
| `ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md` | Annex D |
| `REQUIREMENTS_TRACEABILITY_AND_GAP_UPDATE.md` | Annex E |

**To add a decision:** give it the next number, the date, who decided, and one or two plain sentences. If it changes an
older one, say which.

---

# Part 1. Official decisions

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
- **Affected documents:** `docs/KEYCLOAK_MIGRATION_PLAN.md` (removed 29 Dec 2026, kept in git history; its rules are in `docs/ENGINEERING_RULES.md`), D1 (security/identity sections).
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
- **Implementation:** planned in chunk C6 of the owner lifecycle plan (deleted 2026-12-02; see `PROJECT_TRACKER.md`). Change `PermissionEvaluatorService.LOCKED_ACTIONS` and the gained-action list at the same time as the payroll tables, with tests.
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

---

# Part 2. User decisions

Moved from `PROJECT_TRACKER.md` on 2026-12-29. A TPA or OD number in a row points to the full entry in Part 1.

### User decisions, December 2026

| No. | Date | Topic | Decision |
|---|---|---|---|
| UD-01 | 16 Dec | Class leader (PDF-PR-2) | Not needed |
| UD-02 | 16 Dec | Approvers (S-02, S-10) | Two for money and salary, one elsewhere (TPA-20) |
| UD-03 | 16 Dec | Teacher timetable (ST-1) | Show blocked slots, the class teacher's guardian list, and Principal and HOD names |
| UD-04 | 16 Dec | Staff role and subjects (PDF-SA-1, 2), guardian phone layout (PDF-AG-2) | Approved |
| UD-05 | 22 Dec | Fees due (OD-51, report cards) | Only unpaid instalments past their due date |
| UD-06 | 22 Dec | Back-dated salary | Allowed with a typed reason and the normal two approvals |
| UD-07 | 22 Dec | Notices | Reject is final, with a reason. The author can withdraw to draft |
| UD-08 | 22 Dec | ID card replacement | Any paid, issued receipt of that student is accepted, for now |
| UD-09 | 22 Dec | Attendance correction | Teachers get a link, others a hint. No permission change |
| UD-10 | 22 Dec | Wrong sessions (BLK-02) | Leave as they are. They are older than the date check |
| UD-11 | 22 Dec | Temporary password (CI-008) | Visible until first sign-in |
| UD-12 | 22 Dec | Marks waiting for approval (BLK-06) | Show a link card on the Approvals page that opens marks approval |
| UD-13 | 22 Dec | Salary fix button (TC-06) | Keep it |
| UD-14 | 23 Dec | Cancel a session (FN-22) | Class teacher asks with a reason, Principal approves, all entries become "Not held" |
| UD-15 | 23 Dec | Report cards (FN-10, FN-46) | Principal can withdraw a published card. A card stays as published when an exam is withdrawn |
| UD-16 | 23 Dec | Basic pay (FN-49) | Refuse any fixed earning with "basic" in its code or name. Show the monthly total |
| UD-17 | 23 Dec | Homework (FN-52) | View only for school students and parents |
| UD-18 | 23 Dec | Delegates (FN-55) | Active staff who already hold the approval right |
| UD-19 | 25 Dec | Exam dates (EX-14) | No marks before the exam date and no publishing before the last paper (TPA-22) |
| UD-20 | 25 Dec | Class teacher review (EX-28) | Being the assigned class teacher is enough |
| UD-21 | 25 Dec | Fee policy | Any School Admin, for their own school (TPA-22) |
| UD-22 | 25 Dec | Notices on Approvals | Listed there; approving stays on Notices |
| UD-23 | 25 Dec | Dashboards | Each role sees its own data, with exactly 4 figures, in the School Admin look |
| UD-24 | 25 Dec | Dashboards, other points | Product Owner, Platform Admin, School and College Admin keep their content. No made-up trend lines. The student dashboard gets a slightly younger look |
| UD-25 | 25 Dec | Reports page (BUG-03) | Leadership only |
| UD-26 | 25 Dec | "+ Section" button (UX-03) | Ask first, then add |
| UD-27 | 25 Dec | Accountant "Create user" | Create choices show only by permission |
| UD-28 | 25 Dec | College approvals | Money: Principal, then Management. Records: Principal. HOD and HR Manager steps stay (TPA-23) |
| UD-29 | 25 Dec | Salary view when approving | Principal and Management may see one person's salary in a standalone college |
| UD-30 | 25 Dec | Student leave | College: Mentor to 2 days, HOD to 7, Principal above. School: Class Teacher to 3 days, then Principal |
| UD-31 | 26 Dec | Leave and attendance | Approved leave still counts as absent, for schools and colleges |
| UD-32 | 26 Dec | Issued cards and certificates | Keep their old design |
| UD-33 | 26 Dec | Sign-in limits | 20 per account and 300 per network in 15 minutes. Bulk import: 30 per person an hour |
| UD-34 | 26 Dec | Alerts | Count drops when a message is clicked. Desktop first, mobile next |
| UD-35 | 26 Dec | Assignments and pay | Teachers see only subjects they teach. Staff see their own approved salary (TPA-27) |
| UD-36 | 26 Dec | Class teacher timetable | View only |
| UD-37 | 26 Dec | Two-step login switch | The Platform Owner can turn it on or off for the whole application (TPA-26) |
| UD-38 | 26 Dec | School logo | School or College Admin sets it (TPA-28) |
| UD-39 | 26 Dec | Teachers, guardians and homework | Who sees guardians, who a teacher may write to, own marks only, homework alerts to parents (TPA-29) |
| UD-40 | 29 Dec | Library fines (NB-4) | A student fine on the fee account is collected by the Accountant or School Admin on the fee screens, not at the library. The library fine then becomes paid by itself. Staff fines and fines not on a fee account stay with the library |
| UD-41 | 29 Dec | Fee ledger (LEDGER-1) | Use the safest method: post charges for new fee assignments only. Old records are not changed. Built on 29 Dec together with UD-42 |
| UD-42 | 29 Dec | Hall tickets and fees (LEDGER-1, OD-51) | Hold a hall ticket for fees only when fees are overdue, the same rule as report cards (UD-05). After that, new fee assignments post their charges to the ledger |
| UD-43 | 29 Dec | Library fee type (NB-8) | Allow a LIBRARY fee type in the database, so a student's library fine can go on the fee account |
| UD-44 | 29 Dec | Half-built features (PART-1) | Finish them in 9 batches (52 counted when this was approved). Show the exact plan and wait for a yes before each batch. Commit locally after each batch |
| UD-45 | 29 Dec | Features needing outside accounts | Emergency SMS, automatic online meetings and the online application fee: build and test with a pretend provider, switched off until real accounts exist. Release deployment waits for the hosting choice. All four stay "Partly" until connected |
| UD-46 | 29 Dec | Principal approvals | Stay the same. Finishing the half-built features must not change what the Principal approves today |
| UD-47 | 29 Dec | College marks approval (COL-S3) | Faculty, then HOD, then Principal, then publish, as in D1 §7.1. This is the one agreed exception to UD-46: the College Principal gets this new approval. School marks approval and all other Principal approvals stay the same. College marks already waiting for an examiner can still be finished the old way |
| UD-48 | 29 Dec | Held hall ticket (NB-15) | "Generate" checks held tickets again and releases those now in order. It never takes back a ticket already given or released |
| UD-49 | 29 Dec | Who publishes results in a university's colleges (NB-16) | Chosen for each college: the College Admin (the default, as today) or the Controller of Examinations. Nothing changes until someone chooses |
| UD-50 | 29 Dec | Standalone college without a Principal (NB-17) | Management, else the Governing Body Approver, decides college marks and result withdrawal. With a Principal in place nothing changes (UD-46, UD-47) |
| UD-51 | 29 Dec | University exams | Get a "Publish" step. Students and parents see the dates only after it |
| UD-52 | 29 Dec | Unpaid leave (LV-10, NB-20) | HR Manager or School Admin confirms unpaid days after the leave is approved. Payroll cannot be approved until they are confirmed. Approving leave no longer confirms them. Leave already approved and payroll already made do not change |
| UD-53 | 29 Dec | Sandwich rule (LV-08) | Staff only, off by default, set by each institution. Counts the off days between two leave days in one request. New requests only |
| UD-54 | 29 Dec | Medical papers on student leave | Opened only by the approver and the College or School Admin, and every view is recorded. Others on the student leave list see only dates and status |
| UD-55 | 29 Dec | Substitute teacher | For one subject and chosen dates, even one day. The class teacher's daily register can be covered too |
| UD-56 | 29 Dec | Risk alerts | No alerts on the first calculation. After that, only when the level changes (RK-04) |
| UD-57 | 29 Dec | Risk remarks | Families see a teacher's remark only if the teacher ticks "Share with family". Differs from D1 §7.7, which always shows them |
| UD-58 | 29 Dec | A university college's own exams (NB-18) | The College Admin gets a "Publish" step. Students and parents see the dates only after it. Standalone schools and colleges keep their approval |
| UD-59 | 31 Dec | Off days in between and pay (NB-27) | When a school counts the off days between two leave days (UD-53) and the leave is unpaid, payroll also cuts pay for those off days. New requests only. Pay never goes below zero |
| UD-60 | 31 Dec | Batch 4 scope | Build 9 fee features: the 5 half-built ones, plus scholarship schemes, late fee rules, and asking for and approving a late fee waiver. Same approval chain as discounts. No refunds |
| UD-61 | 31 Dec | Which fee a scholarship reduces | Split evenly over the unpaid instalments. Never a paid one, never below zero. An amount that cannot be used is shown on the list. The code called this question OD-30 |
| UD-62 | 31 Dec | Who gets a scholarship (OD-30, rule format) | The Accountant picks the students by hand, then sends the list for approval. No automatic rules |
| UD-63 | 31 Dec | Start of a late fee rule | Only instalments due on or after the rule's start date are fined. Older dues are not fined by it |
| UD-64 | 2 Jan 2027 | Batch 5, notices and complaints (PART-1c) | Build all 5: university notice, emergency notice, class message, failed messages list, escalated complaints. SMS, email and push stay off until real accounts exist (UD-45), so the emergency notice stays "Partly" |
| UD-65 | 2 Jan 2027 | Emergency notice by the School or College Admin | It goes out at once, without the Principal's approval, and the Principal gets an alert. Only emergency notices change (D1 §7.1). Normal notices still need the Principal where they do today (UD-46) |
| UD-66 | 2 Jan 2027 | Escalated complaints for the University Admin | Case number, institution, type, dates, status and who handles it. Names of the complainant and the accused, the details and the proof stay hidden |
| UD-67 | 2 Jan 2027 | Night rule, 9 pm to 7 am | Class, group and private messages to teachers and parents are refused with a clear reason. Emergency notices always go out (D1 §7.10, CM-02, CM-18) |

### Product Owner decisions, 7 November 2026

| # | Decision | What it means |
|---|---|---|
| PO-1 | A University Admin can manage all colleges of that university, under the normal scope and permission rules. | It widens **scope, not actions**. University Admin never enters marks, marks attendance, runs payroll or takes fee payments. Approvals stay with the chain. `HOD_ASSIGN` stays with College Admin. It covers only University Admin, not other tenant-wide roles. |
| PO-2 | Use the D5 error format for all APIs. | Closes OD-74. Format: `{error:{code,message,status,correlationId,auditId?,retryable,timestamp,details?,retryAfterSeconds?,context?}}`, with field errors in `details[]`. |
| PO-3 | A user may hold several roles at the same scope. Permissions are **never** combined. | Matches D3 K-010 and the `ux_user_role_assignment_1` index. Addendum rule 10 should say: many roles held, one active per request. Every role switch is audited. |
| PO-4 | Check by Docker and live testing where possible, and report real results. | Approved. |

### Other Sprint 1 questions that were closed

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

### Database standards set in Sprint 1

- Set session values per transaction with `set_config(name, value, true)`. Never use a
  session-wide `SET`.
- `app.institution_scope` is `ALL` for tenant-wide roles and empty for others.
  `app.institution_ids` comes from the active role's assignments.
- `edu_app` gets nothing in `platform.*`. `edu_platform` gets `platform` and `ref` only.

### Sprint 2 decisions, 13 November 2026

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
   a clear error at start. Who runs it is still open (see `PROJECT_TRACKER.md` section 6.2, item 3).

### Library fines and the No-Dues view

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

# Part 3. Platform decisions

### 0.1 Already recorded (decision log)

| Decision | Effect on this plan |
|---|---|
| **TPA-01** Product Owner runs the platform and holds every platform action; hands work to others later | Every story is written so the PO can do it alone; other platform roles get the same screens filtered by their held actions. |
| **TPA-02** Shared / only-this-person hand-over; PO acts on handed-over work only by stepping in with a reason (30 min) | Already built (`PlatformPermissionService`, `PlatformStepInService`). No story changes it. |
| **TPA-03** Editable templates; PO and DPO roles not customisable | Already built. |
| **TPA-04** Safety rules stay: the four data-protection approvals stay with a **separate** Data Protection Officer; platform staff see tenant data only through a tenant-granted, ticket-bound, read-only session ≤ 24 h | The DPO is a second person. The PO can *request* exports/deletions/retention changes but never *approve* them. Stories E5 and E4-S1 enforce this. |
| **SES-01** many devices, one session per browser | Already built for platform users. |
| **PD-7** (code comment, `PlatformDataProtectionService`) "mark now, purge later" | Deletion approval locks the tenant immediately; purge runs after `retention_ends_at`. Kept. |
| **L-01** `DELETE /platform/tenants/{id}` removed | Deletion only through the three-step chain. The frontend is fixed to match (E0-B2). |

### 0.2 Decided on 2026-11-16 (project owner, this session) — add to `GOVERNANCE_DECISION_LOG.md`

| ID | Decision | Replaces / conflicts with |
|---|---|---|
| **PD-8 Isolation** | All tenants are created **SHARED** (one database, RLS) in this plan. `ISOLATED` provisioning (database per tenant, Secrets Manager, migrations) is a later epic (E10-S9, optional). The create-tenant API rejects `ISOLATED` with 422 until then; the form does not offer it. | D2 row 202 / TE-01 "own database by default" — recorded deviation. |
| **PD-9 Retention at creation** | The create-tenant form **requires** `retentionMonths` (applies to every `ref.data_class` that is not a system class) and `backupRetentionDays`. No system default. Later changes go through the DPO-approved retention-change request. | OD-06 stays open (durations need counsel); this only fixes *who enters* the number. |
| **PD-10 First admin** | The first tenant admin gets a **temporary password shown once** at creation, never stored or returned again, forced change on first login. Invitation e-mails are not built. | D7 F02_T04 "invite first Admin"; D5 responses carry no password — recorded deviation until an e-mail service exists. |
| **PD-11 Feature catalogue** | The entitlement editor offers **modules (29, from `ref.module_catalog`) and a provisional feature list per module** (section 6). The list is seeded into `ref.feature_catalog` and marked `provisional = true`; OD-43 closes it. | OD-43 open. |

### 0.3 Resolved by this plan without a new decision (follows the documents)

- Discounts are entered as a **percentage** (D1 §11.1 step 14) and stored as the resulting amount (`platform.invoice.discount_amount`).
- Invoices gain the **APPROVED** step (`ck_invoice_status` already allows it): Billing Manager drafts → Product Owner approves → Billing Manager sends.
- Billing cycle generates invoices from the **plan price** plus **usage lines** (`invoice_line` SMS/STORAGE) where `tenant_usage_monthly` has rows; tenants without usage rows get a plan line only (OD-73 open; nothing is estimated).
- Support ticket categories (OD-15 open): a fixed provisional list `LOGIN, ACCESS, DATA, BILLING, PERFORMANCE, BUG, OTHER`, stored in `ref.setting_definition` so OD-15 can replace it without code change.
- Security incidents (OD-137 open): keep the existing create/update endpoints; the recording action stays `PLATFORM_AUDIT_VIEW` / `SECURITY_POLICY_SET` as today.
- Who requests a retention change (OD-130 open): `TENANT_SETTINGS` holders (PO, PA) on the platform side, as today.
- Idle timeout per role class (D1 §11.0): policy gains `idleTimeoutMinutesPrivileged` (default 15) and `idleTimeoutMinutesStandard` (default 60); platform roles use the privileged value.

### 0.4 Still open for the Product Owner (not blocking the plan)

OD-06 durations · OD-42/OD-70/OD-73 usage semantics and billable units · OD-63 backup thresholds · OD-11/OD-60 relocation and migration tool · OD-79 grant scope by module · OD-39 idempotency-key retention · OD-77 rate limits · P9 custom-domain ownership proof · the real production domain name.

---

# Part 4. Tenant decisions

- **OD-03 (Institution Scope):** RESOLVED. Colleges and schools enforce strict `institution_id` filtering; only tenant-wide governance roles use `ALL`.
- **OD-09 (Audit Strategy):** RESOLVED. Immutable append-only audit outbox within transaction.
- **OD-73 (Usage Billing Rates):** OPEN. The architectural mechanism for capturing usage metrics (`platform.tenant_usage_monthly`) and consolidating them into `platform.invoice` via Migration 54 is implemented; however, final production tariff rates per SMS and storage GB remain open pending Product Owner sign-off (non-blocking for tenant feature execution).
- **V4-PD-01 (Roll-Down Engine):** RESOLVED. GBA roll-down authority is active only when no `MANAGEMENT` assignment exists (RD-G8).
- **PO-T01 (Hierarchical Grade Scales — Decided 2026-11-21):** APPROVED. Fully customizable grade scales across the institutional hierarchy (Tenant -> University -> College -> School -> Department). Pre-seeded defaults provided out-of-the-box; lower levels inherit or configure custom grade boundaries, letters, and point values.
- **PO-T02 (Configurable Attendance Exam Gate — Decided 2026-11-21):** APPROVED. Exam hall ticket eligibility threshold is not hardcoded; it is configurable per institution and per department in settings (with medical exemption adjustments applied).
- **PO-T03 (Customizable Late Fee Policies — Decided 2026-11-21):** APPROVED. Late fee rules are fully customizable per fee structure/institution: configurable grace period days, calculation mode (`FLAT_DAILY`, `PERCENTAGE_MONTHLY`, `NONE`), and fine cap limits.
- **PO-T04 (Fee Concession Approval Hierarchy — Decided 2026-11-21):** APPROVED. Primary approval authority for all fee discounts and scholarships belongs to Management / Trustees. If Management is not assigned, authority rolls down to the Principal and designated financial approvers.
- **PO-T05 (Confidential Grievance Privacy — Decided 2026-11-21):** APPROVED. Strict privacy enforced via `fn_complaint_guard` and RLS. Only the Internal Complaints Committee (ICC) and Principal can view cases; accused faculty and their immediate HOD are strictly barred from viewing to prevent bias.
- **PO-T06 (Delegated Autonomy with Executive Override — Decided 2026-11-21):** APPROVED. Constituent College and School Principals operate autonomously for daily academic schedules, internal examinations, and student admissions without requiring central approval for routine operations. However, the University Head (Vice-Chancellor / Registrar / Management) holds supreme supervisory authority and can execute an "Executive Override" on any affiliated institution's decision whenever required, provided a mandatory rationale (minimum 20 characters) is entered and recorded in `app.audit_outbox`.

---

# Annex A. TOP_POST_AUTHORITY_RULES

Full text of the old file `docs/TOP_POST_AUTHORITY_RULES.md`.

## EDU 360: Top Post Authority Rules

**Status:** Approved by the project owner, 2026-11-07, including decisions A to E. The Product Owner rows are implemented. The tenant rows are not (Phase 3).
**Decision record:** `docs/GOVERNANCE_DECISION_LOG.md`, round 2026-11-07.
**Source data:** D2 sheet *Data* (278 actions and their "Never allowed" rules) and `sql/05_ref_data.sql` (who holds each action today).

The treatment column was prepared for this review. The register does not classify its own rules this way.

### How the top posts relate

Product Owner runs the platform. Inside a university tenant the order is University Admin (TPA-05, 9 November 2026), then Management, then Vice Chancellor, then Principal or School Principal. Inside a standalone college or school, the College or School Admin set up when the tenant is created is the owner and comes first (TPA-06, 28 November 2026), then Management, then the Principal.

| Top post | Actions today | Actions under this rule | Area |
|---|---:|---:|---|
| Product Owner | 24 | 28 of the 32 platform actions | Platform only, never tenant data without a tenant grant |
| Management | 32 | 233 | Own tenant |
| Vice Chancellor | 32 | 231 | Own university |
| Principal (College) | 73 | 210 | Own college |
| School Principal | 75 | 188 | Own school |

The tenant figures are upper limits. They drop for any action that stays locked under the decisions in section 3. Having an action does not skip an approval chain, and approvals still happen one step at a time.

### 1. What no top post can do

**Personal actions (22).** These belong to a student, parent or applicant, such as paying a fee as a parent or submitting an application.

**Data protection approvals (4 actions, Product Owner).** `TENANT_EXPORT_APPROVE`, `TENANT_DELETION_APPROVE`, `RETENTION_CHANGE_APPROVE` and `APPROVAL_DELEGATE` stay with the Data Protection Officer. D2 action 198 says "Product Owner cannot approve".

**Merit list approval.** `MERIT_LIST_APPROVE` stays with the Principal or School Principal because it can never be delegated (D2 action 20). No higher post can step in on it.

**Rules locked for everyone (45).** Appendix A marks these "Locked for everyone". Examples:
- Nobody approves their own request, leave, marks or salary change.
- Nobody changes their own roles.
- Receipts, student notes and audit logs are never edited.
- Nobody publishes results before final approval.
- Student records are never hard-deleted.
- Platform roles never see a tenant's keys, webhooks or audit logs.

### 2. Rules that do not affect top posts (12)

These limit a lower role, such as "Billing Manager cannot give discounts". They stay as they are and apply to any custom role built from that lower role's work. Appendix A marks them "Limits a lower role".

### 3. Decisions made (5)

These "Never allowed" rules apply to a top post, or leave it out, so they conflict with "the top post can do everything". The project owner approved every recommendation below on 2026-11-07.

| | Register rule | Decision | Reason |
|---|---|---|---|
| A | Principal never creates users (`USER_CREATE`) | **Allow** | Normal for a top post, and it's logged |
| B | Admins and Principals never mark attendance for others; Admins never enter marks (`ATTENDANCE_MARK`, `MARKS_ENTER`) | **Allow only by stepping in, with a reason** | Useful when a teacher is absent, but it changes student records, so it must be visible |
| C | Admin and Principal never configure fees (`FEE_STRUCTURE_CREATE`) | **Allow, keep fee approval separate** | They can prepare the structure but can't approve what they prepared |
| D | Principal, Finance Director and others see salary totals only (`PAYROLL_APPROVE_TOTALS`, `SALARY_INDIVIDUAL_VIEW`) | **Keep locked** | Individual salaries are private, and rule C11 limits them deliberately |
| E | Only Records Officer and Controller confirm graduation (`GRADUATION_CONFIRM`) | **Allow only by stepping in, with a reason** | Keeps work moving when nobody holds those roles |

### 4. Who can do what after handing work over

| When giving a permission, the top post chooses | Who does the work | Can the top post still do it? |
|---|---|---|
| Shared | Both | Yes, directly |
| Only this person | The assigned person | Only by clicking "Step in" and giving a reason, which is recorded |

In both cases the top post can take the permission back at any time. Stepping in on an approval covers one step of a request, never their own request, and never skips a step.

### Appendix A: every "Never allowed" rule (64)

| # | Action | Rule in the register (D2) | Treatment |
|---:|---|---|---|
| 9 | `USER_CREATE` | Principal never creates users | Decision A |
| 45 | `ATTENDANCE_MARK` | Admins, Principals and HOD-as-approver never mark for others | Decision B |
| 64 | `MARKS_ENTER` | Admins never enter marks | Decision B |
| 89 | `FEE_STRUCTURE_CREATE` | Admin and Principal never configure fees | Decision C |
| 223 | `PAYROLL_APPROVE_TOTALS` | Never sees individual salaries | Decision D |
| 225 | `SALARY_INDIVIDUAL_VIEW` | Principal, Finance Director and Accountant see totals only (Changed in 3.3) Finance Director, Registrar, Principals, College Accountant and all others see totals only [C11]. | Decision D |
| 257 | `GRADUATION_CONFIRM` | (Changed in 3.3) Only the Records Officer and Controller confirm graduation; the Alumni Coordinator manages alumni after graduation [3.3]. | Decision E |
| 15 | `ROLE_ASSIGN_NON_SENSITIVE` | Cannot assign Admin, Principal, HOD, Accountant, HR, Payroll or exam roles | Limits a lower role |
| 49 | `ATTENDANCE_CORRECTION_APPROVE` | School Admin no longer approves | Limits a lower role |
| 55 | `EXAM_RULES_SET` | Controller no longer sets rules | Limits a lower role |
| 76 | `RESULT_WITHDRAW_APPROVE` | College Admin cannot withdraw without approval | Limits a lower role |
| 124 | `STUDENT_LEAVE_VIEW` | Admins never approve leave | Limits a lower role |
| 133 | `LOSS_OF_PAY_CONFIRM` | HR Executive cannot confirm | Limits a lower role |
| 201 | `PLAN_MANAGE` | Platform Admin cannot change pricing | Limits a lower role |
| 208 | `DISCOUNT_APPLY` | Billing Manager cannot give discounts | Limits a lower role |
| 219 | `BACKUP_STATUS_VIEW` | IT cannot download backups | Limits a lower role |
| 234 | `FINE_WAIVE` | Library Assistant cannot waive | Limits a lower role |
| 235 | `INVENTORY_AUDIT` | Library Assistant cannot | Limits a lower role |
| 252 | `HOSTEL_MANAGE` | Warden cannot edit academic records | Limits a lower role |
| 5 | `PROFILE_EDIT_OWN` | Cannot change own roles | Locked for everyone |
| 20 | `APPROVAL_DELEGATE` | Delegate cannot delegate again No other lower-role pairs (for example HOD → Professor) [D-001, 3.2]. (Changed in 3.3) Merit-list approval can never be delegated [WF-37, C12]. | Locked for everyone |
| 21 | `APPROVAL_BULK` | (Changed in 3.3) Data Protection Officer approvals (exports, deletions, retention) are never bulk-approved; each is reviewed separately [C12]. | Locked for everyone |
| 24 | `INSTITUTION_BLOCK_REQUEST` | Only the platform bills or suspends tenants | Locked for everyone |
| 29 | `CALENDAR_LOCAL_SET` | Cannot change university semester dates | Locked for everyone |
| 38 | `STUDENT_STATUS_CHANGE` | No hard delete of student records | Locked for everyone |
| 65 | `MARKS_EDIT_DRAFT` | No edits after submitting | Locked for everyone |
| 68 | `MARKS_APPROVE_HOD` | Cannot approve own marks | Locked for everyone |
| 69 | `MARKS_REVIEW_CLASS_TEACHER` | Cannot review own subject marks (skipped) | Locked for everyone |
| 74 | `RESULT_PUBLISH` | Nobody publishes before final approval | Locked for everyone |
| 78 | `RESULT_VIEW_OWN` | Cannot request re-evaluation in v1 | Locked for everyone |
| 104 | `PAYMENT_MARK_PAID_MANUAL` | Never without a gateway reference | Locked for everyone |
| 105 | `RECEIPT_DOWNLOAD` | Receipts are never edited | Locked for everyone |
| 128 | `STAFF_LEAVE_VERIFY_HR` | No HR step in schools | Locked for everyone |
| 131 | `PRINCIPAL_LEAVE_APPROVE` | The Principal never approves own leave [D-002, 3.2] | Locked for everyone |
| 140 | `MESSAGE_SEND` | Students cannot message students; parents reach the Principal only through the office; school students cannot message | Locked for everyone |
| 143 | `NOTIFICATION_OPTIONS_SET` | Users cannot switch notifications off | Locked for everyone |
| 149 | `COMMUNITY_LIKE_COMMENT` | No share in v1; school students have no community access | Locked for everyone |
| 154 | `COMPLAINT_RAISE` | Staff cannot raise complaints | Locked for everyone |
| 159 | `NOTE_CORRECT` | Notes are never edited or deleted | Locked for everyone |
| 180 | `BULK_CORRECT` | Never writes attendance, marks or fees directly | Locked for everyone |
| 186 | `AUDIT_LOG_VIEW` | No role can edit or delete logs | Locked for everyone |
| 189 | `COMPLIANCE_REPORT_MANAGE` | (Changed in 3.3) The preparer never approves the same report [AP-04, PQ-18]. | Locked for everyone |
| 190 | `ACCREDITATION_EVIDENCE_MAP` | (Changed in 3.3) The preparer never approves the same item [AP-04, PQ-18]. | Locked for everyone |
| 191 | `GOVERNANCE_ITEM_APPROVE` | (Changed in 3.3) Nobody approves an item they prepared or drafted [AP-04, PQ-18]. | Locked for everyone |
| 213 | `SUPPORT_ACCESS_USE` | The only way platform staff see tenant data | Locked for everyone |
| 214 | `RELEASE_MANAGE` | No per-tenant rollout in v1 | Locked for everyone |
| 215 | `INTEGRATION_TYPES_MANAGE` | Platform roles never see a tenant's keys or webhooks | Locked for everyone |
| 216 | `PLATFORM_AUDIT_VIEW` | Never tenant audit logs | Locked for everyone |
| 227 | `OWN_SALARY_CHANGE_APPROVE` | Nobody changes their own salary without approval | Locked for everyone |
| 255 | `DRIVER_ROUTE_VIEW` | Never phone numbers or addresses | Locked for everyone |
| 262 | `TENANT_INTEGRATION_MANAGE` | Platform roles never see these | Locked for everyone |
| 266 | `SENIOR_LEAVE_APPROVE` | Nobody approves their own leave | Locked for everyone |
| 267 | `PLATFORM_USER_MANAGE` | Platform users never get tenant roles | Locked for everyone |
| 268 | `TENANT_TOP_USERS_CREATE` | Cannot give these roles to themselves | Locked for everyone |
| 269 | `PRINCIPAL_LEAVE_APPROVER_SET` | Can never be the Principal | Locked for everyone |
| 270 | `CONSENT_RECORD` | Consent cannot be backdated | Locked for everyone |
| 271 | `UNIVERSITY_POLICY_APPROVE` | Never approves a policy they drafted [AP-04] | Locked for everyone |
| 272 | `STUDENT_RECORD_EDIT` | Cannot change the student ID or status (status has its own actions); no hard delete [MX-09] | Locked for everyone |
| 273 | `RECORD_CORRECTION_APPLY` | Never without an approved request | Locked for everyone |
| 275 | `VC_LEAVE_APPROVER_SET` | Can never be the Vice-Chancellor | Locked for everyone |
| 276 | `TENANT_OVERSIGHT_VIEW` | No create, edit, delete or approval through this action | Locked for everyone |
| 277 | `PLATFORM_REPORTS_VIEW` | Never tenant data | Locked for everyone |
| 278 | `INTEGRATION_SETTINGS_VIEW` | Never sees keys or secrets; cannot change settings | Locked for everyone |
| 198 | `TENANT_DELETION_APPROVE` | Product Owner cannot approve (Data Protect M) | Locked; named holder only |

### Appendix B: all 278 actions

Has = holds it in the register today. Gains = new under this rule. No = can never hold it. Blank = outside that post's area.

| # | Module | Action | What it does | Group | PO | Mgmt | VC | Principal | School Principal | Treatment |
|---:|---|---|---|---|---|---|---|---|---|---|
| 1 | Sign-in and account | `AUTH_LOGIN` | Log in | Both | Has | Has | Has | Has | Has |  |
| 2 | Sign-in and account | `AUTH_FIRST_LOGIN_RESET` | Change the printed first-login password | Personal |  |  |  |  |  |  |
| 3 | Sign-in and account | `AUTH_PASSWORD_CHANGE` | Change own password | Both | Has | Has | Has | Has | Has |  |
| 4 | Sign-in and account | `AUTH_DEVICES_MANAGE` | See own active devices and log them out | Both | Has | Has | Has | Has | Has |  |
| 5 | Sign-in and account | `PROFILE_EDIT_OWN` | Edit own profile and contact details | Both | Has | Has | Has | Has | Has | Locked for everyone |
| 6 | Sign-in and account | `ROLE_SWITCH` | Switch the active role | Both | Has | Has | Has | Has | Has |  |
| 7 | Sign-in and account | `SELF_SERVICE_VIEW` | See own payslips, notices and leave | Tenant |  | Gains | Has | Has | Has |  |
| 8 | Users and roles | `USER_VIEW` | See user accounts | Tenant |  | Has | Has | Has | Has |  |
| 9 | Users and roles | `USER_CREATE` | Create a user (single) | Tenant |  | Gains | Gains | Gains | Gains | Decision A |
| 10 | Users and roles | `USER_BULK_UPLOAD` | Create users from a file | Tenant |  | Gains | Gains | Gains | Gains |  |
| 11 | Users and roles | `USER_EDIT` | Edit a user account | Tenant |  | Gains | Gains | Gains | Gains |  |
| 12 | Users and roles | `USER_DEACTIVATE` | Deactivate a user | Tenant |  | Gains | Gains | Gains | Gains |  |
| 13 | Users and roles | `USER_PASSWORD_RESET_UNLOCK` | Reset a password or unlock an account | Tenant |  | Gains | Gains | Gains | Gains |  |
| 14 | Users and roles | `ROLE_ASSIGN` | Give a user any role | Tenant |  | Gains | Gains | Gains | Gains |  |
| 15 | Users and roles | `ROLE_ASSIGN_NON_SENSITIVE` | Give a user a non-sensitive role | Tenant |  | Gains | Gains | Gains | Gains | Limits a lower role |
| 16 | Users and roles | `ROLE_CUSTOM_MANAGE` | Create a custom role and set its rights | Tenant |  | Gains | Gains | Gains | Gains |  |
| 17 | Users and roles | `GUARDIAN_LINK` | Link a parent or guardian to a student | Tenant |  | Gains | Gains | Gains | Gains |  |
| 18 | Users and roles | `GUARDIAN_CHANGE_REQUEST` | Ask to change or block a guardian | Tenant |  | Gains | Gains | Gains | Gains |  |
| 19 | Users and roles | `GUARDIAN_CHANGE_APPROVE` | Approve a guardian change or block | Tenant |  | Gains | Gains | Has | Has |  |
| 20 | Users and roles | `APPROVAL_DELEGATE` | Hand own approvals to someone else for set dates | Both | No | Has | Has | Has | Has | Locked for everyone |
| 21 | Users and roles | `APPROVAL_BULK` | Approve several requests at once | Tenant |  | Has | Has | Has | Has | Locked for everyone |
| 22 | Institution setup | `INSTITUTION_CREATE_DRAFT` | Create a college or school (as Draft) | Tenant |  | Gains | Gains |  |  |  |
| 23 | Institution setup | `INSTITUTION_ACTIVATE` | Approve a Draft institution so it goes live | Tenant |  | Gains | Has |  |  |  |
| 24 | Institution setup | `INSTITUTION_BLOCK_REQUEST` | Ask to block an institution's access | Tenant |  | Gains | Gains |  |  | Locked for everyone |
| 25 | Institution setup | `INSTITUTION_BLOCK_APPROVE` | Approve or reject an institution block | Tenant |  | Gains | Has |  |  |  |
| 26 | Institution setup | `STRUCTURE_MANAGE` | Create and edit departments, programs, years, semesters, sections, classes, subjects and subject groups | Tenant |  | Gains | Has | Has | Has |  |
| 27 | Institution setup | `PROGRAM_RULES_SET` | Set program and curriculum rules | Tenant |  | Gains | Gains |  |  |  |
| 28 | Institution setup | `CALENDAR_MASTER_SET` | Set semester dates and university holidays | Tenant |  | Gains | Gains | Gains | Gains |  |
| 29 | Institution setup | `CALENDAR_LOCAL_SET` | Add local holidays and events | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 30 | Institution setup | `WEEKLY_OFF_SET` | Set the weekly-off pattern | Tenant |  | Gains | Gains | Gains | Gains |  |
| 31 | Institution setup | `GRADING_SCHEME_SET` | Set grade points, credits and grade bands | Tenant |  | Gains | Gains | Gains | Gains |  |
| 32 | Institution setup | `HOD_ASSIGN` | Make a faculty member HOD | Tenant |  | Gains | Gains | Gains |  |  |
| 33 | Institution setup | `SUBJECT_ALLOCATE` | Give subjects to teachers | Tenant |  | Gains | Gains | Gains | Gains |  |
| 34 | Institution setup | `MENTOR_ASSIGN` | Assign a mentor / class coordinator to a section | Tenant |  | Gains | Gains | Gains |  |  |
| 35 | Institution setup | `CLASS_TEACHER_ASSIGN` | Assign a Class Teacher to a class | Tenant |  | Gains | Gains |  | Gains |  |
| 36 | Institution setup | `PROMOTION_RUN` | Run year-end promotion | Tenant |  | Gains | Gains | Gains | Gains |  |
| 37 | Institution setup | `PROMOTION_APPROVE` | Approve year-end promotion | Tenant |  | Gains | Gains | Has | Has |  |
| 38 | Institution setup | `STUDENT_STATUS_CHANGE` | Change a student's status (On hold, Withdrawn, Transferred, Dropped, Detained, Graduated) | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 39 | Institution setup | `STUDENT_LOGIN_SWITCH` | Turn on view-only login for chosen school classes | Tenant |  | Gains | Gains |  | Gains |  |
| 40 | Institution setup | `TERM_LOCK` | Lock the term | Tenant |  | Gains | Gains | Has | Has |  |
| 41 | Institution setup | `TERM_UNLOCK` | Unlock a locked term | Tenant |  | Gains | Gains | Has | Has |  |
| 42 | Timetable | `TIMETABLE_BUILD` | Build and publish the timetable | Tenant |  | Gains | Gains | Gains | Gains |  |
| 43 | Timetable | `ONLINE_PERIOD_SET` | Mark a period as online (meeting created automatically) | Tenant |  | Gains | Gains | Gains | Gains |  |
| 44 | Timetable | `TIMETABLE_VIEW` | See the timetable | Tenant |  | Gains | Gains | Has | Has |  |
| 45 | Attendance | `ATTENDANCE_MARK` | Mark student attendance | Tenant |  | Gains | Gains | Gains | Gains | Decision B |
| 46 | Attendance | `ATTENDANCE_NOT_HELD` | Mark a period "Not held" | Tenant |  | Gains | Gains | Gains | Gains |  |
| 47 | Attendance | `SUBSTITUTE_ASSIGN` | Assign a substitute teacher for a date | Tenant |  | Gains | Gains | Has | Has |  |
| 48 | Attendance | `ATTENDANCE_CORRECTION_REQUEST` | Ask to correct submitted attendance | Tenant |  | Gains | Gains | Gains | Gains |  |
| 49 | Attendance | `ATTENDANCE_CORRECTION_APPROVE` | Approve or reject an attendance correction | Tenant |  | Gains | Gains | Gains | Has | Limits a lower role |
| 50 | Attendance | `ATTENDANCE_BULK_UPLOAD` | Upload attendance from a file | Tenant |  | Gains | Gains | Gains | Gains |  |
| 51 | Attendance | `ATTENDANCE_BULK_UPLOAD_APPROVE` | Approve an Admin attendance upload | Tenant |  | Gains | Gains | Has | Has |  |
| 52 | Attendance | `ATTENDANCE_RULES_SET` | Set attendance rules (minimums, formula, school marking pattern) | Tenant |  | Gains | Gains | Gains | Gains |  |
| 53 | Attendance | `ATTENDANCE_VIEW` | See attendance and defaulter lists | Tenant |  | Has | Has | Has | Has |  |
| 54 | Attendance | `ATTENDANCE_VIEW_OWN` | See own or own child's attendance | Personal |  |  |  |  |  |  |
| 55 | Exams | `EXAM_RULES_SET` | Set exam rules (internal / external split, grading) | Tenant |  | Gains | Gains |  |  | Limits a lower role |
| 56 | Exams | `EXAM_PATTERN_SET` | Set exam patterns and grade bands | Tenant |  | Gains | Gains | Gains | Gains |  |
| 57 | Exams | `EXAM_SCHEDULE_UNIVERSITY` | Create university exam schedules | Tenant |  | Gains | Gains |  |  |  |
| 58 | Exams | `EXAM_SCHEDULE_INTERNAL` | Create internal exam schedules | Tenant |  | Gains | Gains | Gains | Gains |  |
| 59 | Exams | `EXAM_SCHEDULE_APPROVE` | Approve exam schedules | Tenant |  | Gains | Gains | Gains | Gains |  |
| 60 | Exams | `HALL_TICKET_CHECKS_SET` | Switch hall-ticket checks (attendance, overdue fees) on or off | Tenant |  | Gains | Gains | Gains | Gains |  |
| 61 | Exams | `HALL_TICKET_GENERATE` | Generate hall tickets | Tenant |  | Gains | Gains | Gains | Gains |  |
| 62 | Exams | `HALL_TICKET_OVERRIDE` | Release a withheld hall ticket for one student | Tenant |  | Gains | Gains | Has | Has |  |
| 63 | Exams | `HALL_TICKET_DOWNLOAD` | Download a hall ticket | Personal |  |  |  |  |  |  |
| 64 | Exams | `MARKS_ENTER` | Enter marks (draft) | Tenant |  | Gains | Gains | Gains | Gains | Decision B |
| 65 | Exams | `MARKS_EDIT_DRAFT` | Edit marks while in Draft | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 66 | Exams | `MARKS_SUBMIT` | Submit marks for approval | Tenant |  | Gains | Gains | Gains | Gains |  |
| 67 | Exams | `MARKS_EXTERNAL_UPLOAD` | Upload external / paper marks | Tenant |  | Gains | Gains | Gains |  |  |
| 68 | Exams | `MARKS_APPROVE_HOD` | Approve or reject department marks | Tenant |  | Gains | Gains | Gains |  | Locked for everyone |
| 69 | Exams | `MARKS_REVIEW_CLASS_TEACHER` | Review subject marks for the class | Tenant |  | Gains | Gains |  | Gains | Locked for everyone |
| 70 | Exams | `MARKS_APPROVE_PRINCIPAL` | Approve or reject results | Tenant |  | Gains | Gains | Has | Has |  |
| 71 | Exams | `SUPPLEMENTARY_EXAM_MANAGE` | Track backlogs and run supplementary exam registration | Tenant |  | Gains | Gains | Gains |  |  |
| 72 | Exams | `SUPPLEMENTARY_REGISTER` | See own backlogs and register for supplementary exams | Personal |  |  |  |  |  |  |
| 73 | Exams | `EXAM_VIEW` | See exam schedules and marks status | Tenant |  | Has | Has | Has | Has |  |
| 74 | Results | `RESULT_PUBLISH` | Publish results | Tenant |  | Gains | Gains | Gains | Has | Locked for everyone |
| 75 | Results | `RESULT_WITHDRAW` | Withdraw a published result | Tenant |  | Gains | Gains | Gains | Has |  |
| 76 | Results | `RESULT_WITHDRAW_APPROVE` | Approve a College Admin's result withdrawal | Tenant |  | Gains | Gains | Has |  | Limits a lower role |
| 77 | Results | `RESULT_VIEW` | See results and analysis | Tenant |  | Has | Has | Has | Has |  |
| 78 | Results | `RESULT_VIEW_OWN` | See own or own child's published results | Personal |  |  |  |  |  | Locked for everyone |
| 79 | Assignments and homework | `ASSIGNMENT_CREATE` | Create an assignment or homework | Tenant |  | Gains | Gains | Gains | Gains |  |
| 80 | Assignments and homework | `ASSIGNMENT_CLOSE` | Close an assignment | Tenant |  | Gains | Gains | Gains | Gains |  |
| 81 | Assignments and homework | `STUDY_MATERIAL_UPLOAD` | Upload study material | Tenant |  | Gains | Gains | Gains | Gains |  |
| 82 | Assignments and homework | `ASSIGNMENT_SUBMIT` | Submit an assignment | Personal |  |  |  |  |  |  |
| 83 | Assignments and homework | `ASSIGNMENT_EVALUATE` | Mark and give feedback | Tenant |  | Gains | Gains | Gains | Gains |  |
| 84 | Assignments and homework | `HOMEWORK_STATUS_MARK` | Mark school homework status | Tenant |  | Gains | Gains |  | Gains |  |
| 85 | Assignments and homework | `ASSIGNMENT_VIEW_OWN` | See assignments, status and feedback | Personal |  |  |  |  |  |  |
| 86 | Assignments and homework | `HOMEWORK_COMPLIANCE_VIEW` | See homework compliance | Tenant |  | Gains | Gains | Has | Has |  |
| 87 | Fees | `FEE_POLICY_SET` | Set the fee policy (heads, ranges, schemes, penalty policy) | Tenant |  | Has | Gains | Has | Has |  |
| 88 | Fees | `FEE_POLICY_DATA_ENTER` | Enter fee policy data for the Finance Director | Tenant |  | Gains | Gains |  |  |  |
| 89 | Fees | `FEE_STRUCTURE_CREATE` | Build a fee structure | Tenant |  | Gains | Gains | Gains | Gains | Decision C |
| 90 | Fees | `FEE_STRUCTURE_APPROVE` | Approve a fee structure | Tenant |  | Gains | Gains | Has | Has |  |
| 91 | Fees | `FEE_EXCEPTION_REQUEST` | Ask for an out-of-range fee | Tenant |  | Gains | Gains | Gains | Gains |  |
| 92 | Fees | `FEE_EXCEPTION_APPROVE_FIRST` | First approval of a fee exception | Tenant |  | Has | Gains |  |  |  |
| 93 | Fees | `FEE_EXCEPTION_APPROVE_PRINCIPAL` | Principal approval of a fee exception | Tenant |  | Gains | Gains | Has | Has |  |
| 94 | Fees | `INSTALLMENT_SET` | Define installments | Tenant |  | Gains | Gains | Gains | Gains |  |
| 95 | Fees | `SCHOLARSHIP_MANAGE` | Create scholarship schemes and run eligibility | Tenant |  | Gains | Gains | Gains | Gains |  |
| 96 | Fees | `SCHOLARSHIP_LIST_APPROVE` | Approve the scholarship list | Tenant |  | Gains | Gains | Has | Has |  |
| 97 | Fees | `CONCESSION_REQUEST` | Ask for a one-off discount for a student | Tenant |  | Gains | Gains | Gains | Gains |  |
| 98 | Fees | `CONCESSION_APPROVE` | Approve a concession | Tenant |  | Gains | Gains | Has | Has |  |
| 99 | Fees | `LATE_FEE_RULES_SET` | Set late-fee rules | Tenant |  | Gains | Gains | Gains | Gains |  |
| 100 | Fees | `LATE_FEE_WAIVER_REQUEST` | Ask to waive a late fee | Tenant |  | Gains | Gains | Gains | Gains |  |
| 101 | Fees | `LATE_FEE_WAIVER_APPROVE` | Approve a late-fee waiver | Tenant |  | Gains | Gains | Has | Has |  |
| 102 | Fees | `FEE_PAY_ONLINE` | Pay fees online | Personal |  |  |  |  |  |  |
| 103 | Fees | `PAYMENT_OFFLINE_RECORD` | Record a cash or cheque payment | Tenant |  | Gains | Gains | Gains | Gains |  |
| 104 | Fees | `PAYMENT_MARK_PAID_MANUAL` | Mark an online payment as paid by hand | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 105 | Fees | `RECEIPT_DOWNLOAD` | Download a receipt | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 106 | Fees | `RECEIPT_CANCEL_REQUEST` | Ask to cancel a wrong receipt | Tenant |  | Gains | Gains | Gains | Gains |  |
| 107 | Fees | `RECEIPT_CANCEL_APPROVE` | Approve a receipt cancellation | Tenant |  | Gains | Gains | Has | Has |  |
| 108 | Fees | `PERIOD_LOCK` | Lock a financial month | Tenant |  | Gains | Gains | Gains | Gains |  |
| 109 | Fees | `PERIOD_UNLOCK_REQUEST` | Ask to unlock a locked month | Tenant |  | Gains | Gains | Gains | Gains |  |
| 110 | Fees | `PERIOD_UNLOCK_APPROVE` | Approve unlocking a month | Tenant |  | Gains | Gains | Has | Has |  |
| 111 | Fees | `FEE_REMINDER_SEND` | Send a manual fee reminder | Tenant |  | Gains | Gains | Gains | Gains |  |
| 112 | Fees | `NO_DUES_OVERRIDE` | Override the no-dues check for a certificate or TC | Tenant |  | Gains | Gains | Has | Has |  |
| 113 | Fees | `LEDGER_VIEW` | See student ledgers, collections and fee reports | Tenant |  | Has | Has | Has | Has |  |
| 114 | Fees | `DUES_STATUS_VIEW` | See whether a student has dues (yes / no only) | Tenant |  | Gains | Gains | Gains | Gains |  |
| 115 | Fees | `DAILY_COLLECTION_REPORT_VIEW` | See the daily collection report | Tenant |  | Has | Gains | Has | Has |  |
| 116 | Fees | `TALLY_EXPORT` | Export the ledger as a Tally-format file | Tenant |  | Gains | Gains | Gains | Gains |  |
| 117 | Fees | `FEE_VIEW_OWN` | See own or own child's fees, dues and receipts | Personal |  |  |  |  |  |  |
| 118 | Leave | `LEAVE_TYPES_SET` | Set leave types and the sandwich rule | Tenant |  | Gains | Gains | Gains | Gains |  |
| 119 | Leave | `STUDENT_LEAVE_APPLY` | Apply for student leave | Personal |  |  |  |  |  |  |
| 120 | Leave | `STUDENT_LEAVE_APPROVE_MENTOR` | Approve or reject student leave as mentor | Tenant |  | Gains | Gains | Gains |  |  |
| 121 | Leave | `STUDENT_LEAVE_APPROVE_HOD` | Approve or reject student leave | Tenant |  | Gains | Gains | Gains |  |  |
| 122 | Leave | `STUDENT_LEAVE_APPROVE_CT` | Approve or reject student leave | Tenant |  | Gains | Gains |  | Gains |  |
| 123 | Leave | `STUDENT_LEAVE_APPROVE_PRINCIPAL` | Approve or reject long student leave | Tenant |  | Gains | Gains | Has | Has |  |
| 124 | Leave | `STUDENT_LEAVE_VIEW` | See student leave | Tenant |  | Has | Gains | Gains | Gains | Limits a lower role |
| 125 | Leave | `LEAVE_CANCEL_OWN` | Cancel own leave request | Tenant |  | Gains | Has | Has | Has |  |
| 126 | Leave | `STAFF_LEAVE_APPLY` | Apply for own leave | Tenant |  | Gains | Has | Has | Has |  |
| 127 | Leave | `STAFF_LEAVE_RECOMMEND_HOD` | Recommend faculty leave | Tenant |  | Gains | Gains | Gains |  |  |
| 128 | Leave | `STAFF_LEAVE_VERIFY_HR` | Verify staff leave (balance, overlap) | Tenant |  | Gains | Gains | Gains |  | Locked for everyone |
| 129 | Leave | `STAFF_LEAVE_APPROVE_PRINCIPAL` | Approve or reject staff leave | Tenant |  | Gains | Gains | Has | Has |  |
| 130 | Leave | `STAFF_LEAVE_APPROVE_REGISTRAR` | Approve university staff leave | Tenant |  | Gains | Gains |  |  |  |
| 131 | Leave | `PRINCIPAL_LEAVE_APPROVE` | Approve the Principal's own leave | Tenant |  | Has | Has |  |  | Locked for everyone |
| 132 | Leave | `LEAVE_BALANCE_CREDIT` | Credit yearly leave balances | Tenant |  | Gains | Gains | Gains | Gains |  |
| 133 | Leave | `LOSS_OF_PAY_CONFIRM` | Confirm flagged loss of pay | Tenant |  | Gains | Gains | Gains | Gains | Limits a lower role |
| 134 | Communication | `NOTICE_PUBLISH_INSTITUTION` | Publish an institution-wide notice directly | Tenant |  | Gains | Gains | Has | Has |  |
| 135 | Communication | `NOTICE_PUBLISH_UNIVERSITY` | Publish a university notice | Tenant |  | Gains | Gains |  |  |  |
| 136 | Communication | `NOTICE_PUBLISH_CLASS_DEPT` | Publish a class or department notice directly | Tenant |  | Gains | Gains | Gains | Gains |  |
| 137 | Communication | `NOTICE_SUBMIT` | Write a notice for Principal approval | Tenant |  | Gains | Gains | Gains | Gains |  |
| 138 | Communication | `NOTICE_APPROVE` | Approve or reject a notice | Tenant |  | Gains | Gains | Has | Has |  |
| 139 | Communication | `NOTICE_EMERGENCY` | Send an emergency notice | Tenant |  | Gains | Gains | Has | Has |  |
| 140 | Communication | `MESSAGE_SEND` | Send a private message | Tenant |  | Gains | Gains | Has | Has | Locked for everyone |
| 141 | Communication | `MESSAGE_OFFICE_HANDLE` | Handle messages sent to the office | Tenant |  | Gains | Gains | Gains | Gains |  |
| 142 | Communication | `CLASS_BROADCAST` | Send a one-way broadcast to a class | Tenant |  | Gains | Gains | Gains | Gains |  |
| 143 | Communication | `NOTIFICATION_OPTIONS_SET` | Tick which optional notifications the institution sends | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 144 | Communication | `DELIVERY_FAILURES_VIEW` | See failed SMS / email and wrong numbers | Tenant |  | Gains | Gains | Gains | Gains |  |
| 145 | Communication | `SMS_EMAIL_SETUP` | Set up SMS sender ID and templates (DLT), email and meeting tools | Tenant |  | Gains | Gains | Gains | Gains |  |
| 146 | Community and events | `COMMUNITY_POST_DIRECT` | Publish a community post directly | Tenant |  | Gains | Gains | Has | Has |  |
| 147 | Community and events | `COMMUNITY_POST_SUBMIT` | Write a community post for approval | Tenant |  | Gains | Gains | Gains | Gains |  |
| 148 | Community and events | `COMMUNITY_POST_APPROVE` | Approve or reject a community post | Tenant |  | Gains | Gains | Has | Has |  |
| 149 | Community and events | `COMMUNITY_LIKE_COMMENT` | Like and comment on posts | Tenant |  | Has | Has | Has | Has | Locked for everyone |
| 150 | Community and events | `COMMUNITY_COMMENT_HIDE` | Hide a comment | Tenant |  | Gains | Gains | Has | Has |  |
| 151 | Community and events | `EVENT_PROPOSE` | Propose an event | Tenant |  | Gains | Gains | Gains | Gains |  |
| 152 | Community and events | `EVENT_APPROVE` | Approve or reject an event | Tenant |  | Gains | Gains | Has | Has |  |
| 153 | Community and events | `EVENT_RSVP` | Register for an event | Tenant |  | Has | Has | Has | Has |  |
| 154 | Complaints | `COMPLAINT_RAISE` | Raise a complaint | Personal |  |  |  |  |  | Locked for everyone |
| 155 | Complaints | `COMPLAINT_ASSIGN` | Assign a complaint to an owner | Tenant |  | Gains | Gains | Has | Has |  |
| 156 | Complaints | `COMPLAINT_RESOLVE` | Resolve or escalate a complaint | Tenant |  | Gains | Gains | Has | Has |  |
| 157 | Complaints | `COMPLAINT_ESCALATED_VIEW` | Review escalated complaints | Tenant |  | Gains | Gains |  |  |  |
| 158 | Student notes | `NOTE_ADD` | Add a discipline or health note | Tenant |  | Gains | Gains | Has | Has |  |
| 159 | Student notes | `NOTE_CORRECT` | Add a correction to an existing note | Tenant |  | Gains | Gains | Has | Has | Locked for everyone |
| 160 | Student notes | `NOTE_VIEW_DISCIPLINE` | See discipline notes | Tenant |  | Gains | Gains | Has | Has |  |
| 161 | Student notes | `NOTE_VIEW_HEALTH` | See health notes | Tenant |  | Gains | Gains | Has | Has |  |
| 162 | Student notes | `HEALTH_NOTES_SWITCH` | Turn parents' view of health notes on or off | Tenant |  | Gains | Gains | Gains | Gains |  |
| 163 | Policies and documents | `POLICY_DRAFT` | Draft a university policy | Tenant |  | Gains | Gains | Has | Has |  |
| 164 | Policies and documents | `POLICY_PUBLISH` | Publish a policy | Tenant |  | Gains | Gains | Gains | Gains |  |
| 165 | Policies and documents | `POLICY_ACCEPT` | Read and accept a policy | Tenant |  | Gains | Has | Has | Has |  |
| 166 | Policies and documents | `DEPT_DOCUMENT_UPLOAD` | Upload department documents | Tenant |  | Gains | Gains | Gains |  |  |
| 167 | Staff records | `STAFF_RECORD_MANAGE` | Create and update staff profiles and service records | Tenant |  | Gains | Gains | Gains | Gains |  |
| 168 | Staff records | `STAFF_DOCUMENT_VERIFY` | Verify staff documents (degrees, ID) | Tenant |  | Gains | Gains | Gains | Gains |  |
| 169 | Staff records | `STAFF_RECORD_VIEW` | See staff records | Tenant |  | Has | Has | Has | Has |  |
| 170 | Risk monitoring | `RISK_THRESHOLDS_SET` | Change risk thresholds | Tenant |  | Gains | Gains | Gains | Gains |  |
| 171 | Risk monitoring | `RISK_LIST_VIEW` | See risk lists | Tenant |  | Has | Gains | Has | Has |  |
| 172 | Risk monitoring | `RISK_REMARK_ADD` | Add remarks to a flagged student | Tenant |  | Gains | Gains | Gains | Gains |  |
| 173 | Risk monitoring | `RISK_VIEW_OWN` | See own or own child's risk status | Personal |  |  |  |  |  |  |
| 174 | Reports and dashboards | `REPORTS_VIEW` | See fixed reports with filters | Tenant |  | Has | Has | Has | Has |  |
| 175 | Reports and dashboards | `BUYER_DASHBOARD_VIEW` | See the buyer dashboard (fees, attendance, results) | Tenant |  | Has | Has | Has | Has |  |
| 176 | Reports and dashboards | `USAGE_ANALYTICS_VIEW` | See usage analytics for own scope | Tenant |  | Has | Has | Has | Has |  |
| 177 | Reports and dashboards | `STATUTORY_EXPORT` | Export UDISE+, AISHE and affiliating-university files | Tenant |  | Gains | Gains | Gains | Gains |  |
| 178 | Reports and dashboards | `ID_CARD_EXPORT` | Export ID card data (photo + details) | Tenant |  | Gains | Gains | Gains | Gains |  |
| 179 | Data and records | `DATA_IMPORT` | Import students, staff, parents, fee dues or past results from templates | Tenant |  | Gains | Gains | Gains | Gains |  |
| 180 | Data and records | `BULK_CORRECT` | Correct many records at once | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 181 | Data and records | `STUDENT_SEARCH` | Search students by name, ID or phone | Tenant |  | Gains | Gains | Has | Has |  |
| 182 | Data and records | `STUDENT_RECORD_VIEW_OWN` | See own student record | Personal |  |  |  |  |  |  |
| 183 | Data and records | `CERTIFICATE_REQUEST` | Request a certificate, TC or record correction | Personal |  |  |  |  |  |  |
| 184 | Data and records | `CERTIFICATE_APPROVE` | Approve a certificate, TC or record correction | Tenant |  | Gains | Gains | Has | Has |  |
| 185 | Data and records | `CERTIFICATE_PREPARE` | Prepare the approved certificate or TC | Tenant |  | Gains | Gains | Gains |  |  |
| 186 | Governance and data protection | `AUDIT_LOG_VIEW` | See audit logs | Tenant |  | Has | Has | Has | Has | Locked for everyone |
| 187 | Governance and data protection | `AUDIT_LOG_EXPORT` | Export audit logs | Tenant |  | Has | Has | Has | Has |  |
| 188 | Governance and data protection | `AUDIT_FINDING_RECORD` | Record audit findings | Tenant |  | Gains | Gains | Gains |  |  |
| 189 | Governance and data protection | `COMPLIANCE_REPORT_MANAGE` | Prepare compliance reports and statutory returns (AISHE, UDISE+ and the like) | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 190 | Governance and data protection | `ACCREDITATION_EVIDENCE_MAP` | Upload accreditation documents and map evidence | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 191 | Governance and data protection | `GOVERNANCE_ITEM_APPROVE` | Approve or reject items in own governance area | Tenant |  | Has | Gains | Has | Has | Locked for everyone |
| 192 | Governance and data protection | `DATA_REQUEST_RAISE` | Ask for own personal data, a correction or deletion | Tenant |  | Has | Has | Has | Has |  |
| 193 | Governance and data protection | `DATA_REQUEST_HANDLE` | Handle personal-data requests | Tenant |  | Gains |  |  |  |  |
| 194 | Governance and data protection | `TENANT_EXPORT_REQUEST` | Request a full-tenant export | Both | Has | Gains | Gains | Gains | Gains |  |
| 195 | Governance and data protection | `TENANT_EXPORT_APPROVE` | Approve a full-tenant export | Platform | No |  |  |  |  | Named holder only |
| 196 | Governance and data protection | `TENANT_DELETION_REQUEST` | Request tenant deletion | Both | Has | Gains | Gains | Gains | Gains |  |
| 197 | Governance and data protection | `TENANT_DELETION_CONFIRM` | Confirm a tenant deletion request | Platform | Has |  |  |  |  |  |
| 198 | Governance and data protection | `TENANT_DELETION_APPROVE` | Approve tenant deletion | Platform | No |  |  |  |  | Locked; named holder only |
| 199 | Governance and data protection | `RETENTION_CHANGE_APPROVE` | Approve retention changes | Platform | No |  |  |  |  | Named holder only |
| 200 | Governance and data protection | `RBAC_MAPPING_CHECK` | Compare live permissions with the matrix and custom roles | Both | Gains | Gains | Gains | Gains |  |  |
| 201 | Platform | `PLAN_MANAGE` | Create plans and set prices | Platform | Has |  |  |  |  | Limits a lower role |
| 202 | Platform | `TENANT_CREATE` | Create a tenant (starts in Trial) | Platform | Has |  |  |  |  |  |
| 203 | Platform | `TENANT_ACTIVATE` | Activate a tenant after payment | Platform | Has |  |  |  |  |  |
| 204 | Platform | `TENANT_SUSPEND_ARCHIVE` | Suspend or archive a tenant | Platform | Has |  |  |  |  |  |
| 205 | Platform | `TENANT_SETTINGS` | Change a tenant's limits, features and branding within its plan | Platform | Has |  |  |  |  |  |
| 206 | Platform | `FEATURE_TOGGLE` | Switch modules and features on or off per plan or tenant | Platform | Has |  |  |  |  |  |
| 207 | Platform | `INVOICE_MANAGE` | Generate, send and record platform invoices | Platform | Has |  |  |  |  |  |
| 208 | Platform | `DISCOUNT_APPLY` | Give a platform discount | Platform | Has |  |  |  |  | Limits a lower role |
| 209 | Platform | `OVERDUE_FLAG` | Flag an overdue tenant for suspension review | Platform | Gains |  |  |  |  |  |
| 210 | Platform | `SUPPORT_TICKET_RAISE` | Raise a support ticket | Tenant |  | Has | Has | Has | Has |  |
| 211 | Platform | `SUPPORT_TICKET_MANAGE` | Triage, assign, escalate and close tickets | Platform | Has |  |  |  |  |  |
| 212 | Platform | `SUPPORT_ACCESS_GRANT` | Give Support read-only access for one ticket | Tenant |  | Gains | Gains | Gains | Gains |  |
| 213 | Platform | `SUPPORT_ACCESS_USE` | View tenant data under a granted ticket | Platform | Gains |  |  |  |  | Locked for everyone |
| 214 | Platform | `RELEASE_MANAGE` | Upload, test, deploy and roll back releases | Platform | Has |  |  |  |  | Locked for everyone |
| 215 | Platform | `INTEGRATION_TYPES_MANAGE` | Manage the list of allowed integration types | Platform | Has |  |  |  |  | Locked for everyone |
| 216 | Platform | `PLATFORM_AUDIT_VIEW` | See platform audit logs | Platform | Has |  |  |  |  | Locked for everyone |
| 217 | Platform | `USAGE_COUNTS_VIEW` | See built-in usage counts and revenue | Platform | Has |  |  |  |  |  |
| 218 | Platform | `SECURITY_POLICY_SET` | Set password, session and backup policy | Platform | Has |  |  |  |  |  |
| 219 | Platform | `BACKUP_STATUS_VIEW` | See backup status | Both | Has | Gains | Gains | Gains | Gains | Limits a lower role |
| 220 | Payroll | `SALARY_STRUCTURE_EDIT` | Set salary structures and deductions | Tenant |  | Gains | Gains | Gains | Gains |  |
| 221 | Payroll | `PAYROLL_GENERATE` | Generate monthly payroll | Tenant |  | Gains | Gains | Gains | Gains |  |
| 222 | Payroll | `PAYROLL_VERIFY` | Verify generated payroll | Tenant |  | Gains | Gains | Gains |  |  |
| 223 | Payroll | `PAYROLL_APPROVE_TOTALS` | Approve payroll totals | Tenant |  | Gains | Gains | Has | Has | Decision D |
| 224 | Payroll | `PAYSLIP_RELEASE` | Release payslips | Tenant |  | Gains | Gains | Gains | Gains |  |
| 225 | Payroll | `SALARY_INDIVIDUAL_VIEW` | See individual salaries | Tenant |  | Gains | Gains | Gains | Gains | Decision D |
| 226 | Payroll | `PAYROLL_TOTALS_VIEW` | See payroll totals for reconciliation | Tenant |  | Gains | Gains | Has | Has |  |
| 227 | Payroll | `OWN_SALARY_CHANGE_APPROVE` | Approve the payroll maker's own salary change | Tenant |  | Gains | Gains | Gains | Has | Locked for everyone |
| 228 | Library | `LIBRARY_SETTINGS_SET` | Set issue limits and fines per role | Tenant |  | Gains | Gains | Gains | Gains |  |
| 229 | Library | `CATALOG_MANAGE` | Add and update books and digital records; print barcode labels | Tenant |  | Gains | Gains | Gains | Gains |  |
| 230 | Library | `LIBRARY_CARD_ISSUE` | Issue library cards | Tenant |  | Gains | Gains | Gains | Gains |  |
| 231 | Library | `BOOK_ISSUE_RETURN` | Issue and return books | Tenant |  | Gains | Gains | Gains | Gains |  |
| 232 | Library | `RESERVATION_MANAGE` | Handle reservations | Tenant |  | Gains | Gains | Gains | Gains |  |
| 233 | Library | `FINE_COLLECT` | Collect library fines | Tenant |  | Gains | Gains | Gains | Gains |  |
| 234 | Library | `FINE_WAIVE` | Waive a library fine | Tenant |  | Gains | Gains | Gains | Gains | Limits a lower role |
| 235 | Library | `INVENTORY_AUDIT` | Mark books damaged or lost | Tenant |  | Gains | Gains | Gains | Gains | Limits a lower role |
| 236 | Library | `BOOK_SEARCH_RESERVE` | Search and reserve books | Tenant |  | Gains | Gains | Gains | Gains |  |
| 237 | Library | `LIBRARY_VIEW_OWN` | See issued books and fines | Tenant |  | Gains | Gains | Gains | Gains |  |
| 238 | Placement | `PLACEMENT_OFFICER_CREATE` | Create the Placement Officer account | Tenant |  | Gains | Gains | Gains |  |  |
| 239 | Placement | `PLACEMENT_MANAGE` | Manage companies, job posts, eligibility, shortlists, interviews, offers and Placed status | Tenant |  | Gains | Gains | Gains |  |  |
| 240 | Placement | `PLACEMENT_PROFILE_EDIT` | Keep a placement profile with resume | Personal |  |  |  |  |  |  |
| 241 | Placement | `JOB_APPLY` | Apply for a job | Personal |  |  |  |  |  |  |
| 242 | Placement | `OFFER_RESPOND` | Accept or decline an offer | Personal |  |  |  |  |  |  |
| 243 | Placement | `PLACEMENT_VIEW_CHILD` | See job posts and the child's applications and offers | Personal |  |  |  |  |  |  |
| 244 | Placement | `PLACEMENT_REPORT_VIEW` | See placement reports | Tenant |  | Has | Gains | Has |  |  |
| 245 | Admissions | `ADMISSION_FORM_CREATE` | Create the application form for a session | Tenant |  | Gains | Gains | Gains | Gains |  |
| 246 | Admissions | `APPLICATION_SUBMIT` | Apply for admission and pay the application fee | Personal |  |  |  |  |  |  |
| 247 | Admissions | `APPLICATION_VERIFY` | Verify documents and fees | Tenant |  | Gains | Gains | Gains |  |  |
| 248 | Admissions | `MERIT_LIST_GENERATE` | Generate the merit list | Tenant |  | Gains | Gains | Gains |  |  |
| 249 | Admissions | `MERIT_LIST_APPROVE` | Approve the final merit list | Tenant |  | No | No | Has | Has | Named holder only |
| 250 | Admissions | `SEAT_ALLOCATE` | Allocate seats and confirm admissions | Tenant |  | Gains | Gains | Gains |  |  |
| 251 | Admissions | `APPLICATION_FEE_VIEW` | See application-fee collection | Tenant |  | Gains | Gains | Gains | Gains |  |
| 252 | Hostel | `HOSTEL_MANAGE` | Manage blocks, rooms, allocation and vacancies | Tenant |  | Gains | Gains | Gains | Gains | Limits a lower role |
| 253 | Hostel | `HOSTEL_ATTENDANCE_MARK` | Mark hostel attendance | Tenant |  | Gains | Gains | Gains | Gains |  |
| 254 | Transport | `TRANSPORT_MANAGE` | Manage routes, vehicles, drivers and pickup points | Tenant |  | Gains | Gains | Gains | Gains |  |
| 255 | Transport | `DRIVER_ROUTE_VIEW` | See own route and student list | Tenant |  | Gains | Gains | Gains |  | Locked for everyone |
| 256 | Transport | `TRANSPORT_VIEW_OWN` | See route, driver contact and pickup point | Personal |  |  |  |  |  |  |
| 257 | Alumni | `GRADUATION_CONFIRM` | Confirm graduation (creates the alumni record) | Tenant |  | Gains | Gains | Gains |  | Decision E |
| 258 | Alumni | `ALUMNI_RECORD_MANAGE` | Manage alumni records and communications | Tenant |  | Gains | Gains | Gains |  |  |
| 259 | Research | `RESEARCH_RECORD_ADD` | Add research records and publications | Tenant |  | Gains | Gains | Gains |  |  |
| 260 | Research | `RESEARCH_RECORD_VERIFY` | Verify research records | Tenant |  | Gains | Gains | Gains |  |  |
| 261 | Research | `RESEARCH_GRANT_APPROVE` | Approve research and grant records | Tenant |  | Gains | Gains |  |  |  |
| 262 | API and integrations | `TENANT_INTEGRATION_MANAGE` | Manage the tenant's API keys and webhooks | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 263 | Exams | `EXAM_SCHEDULE_VIEW_OWN` | See own or own child's exam schedule and hall-ticket status | Personal |  |  |  |  |  |  |
| 264 | Timetable | `SYLLABUS_VIEW` | See the syllabus of own or own child's subjects | Tenant |  | Gains | Gains | Gains | Gains |  |
| 265 | Hostel | `HOSTEL_VIEW_OWN` | See own or own child's room, hostel attendance and mess fees | Personal |  |  |  |  |  |  |
| 266 | Leave | `SENIOR_LEAVE_APPROVE` | Approve the Registrar's or the Vice-Chancellor's own leave | Tenant |  | Has | Has |  |  | Locked for everyone |
| 267 | Platform | `PLATFORM_USER_MANAGE` | Create and deactivate platform staff accounts | Platform | Has |  |  |  |  | Locked for everyone |
| 268 | Users and roles | `TENANT_TOP_USERS_CREATE` | Create the Management, Data Protection Contact, Vice-Chancellor and Governing Body Approver accounts | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 269 | Institution setup | `PRINCIPAL_LEAVE_APPROVER_SET` | Set who approves the Principal's own leave | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 270 | Governance and data protection | `CONSENT_RECORD` | Record a parent's consent with its date | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 271 | Policies and documents | `UNIVERSITY_POLICY_APPROVE` | Approve or reject a university policy | Tenant |  | Gains | Has |  |  | Locked for everyone |
| 272 | Data and records | `STUDENT_RECORD_EDIT` | Edit an individual student record | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 273 | Data and records | `RECORD_CORRECTION_APPLY` | Apply an approved record correction | Tenant |  | Gains | Gains | Gains | Gains | Locked for everyone |
| 274 | Timetable | `SYLLABUS_MANAGE` | Create and maintain the syllabus of subjects | Tenant |  | Gains | Gains | Gains | Gains |  |
| 275 | Institution setup | `VC_LEAVE_APPROVER_SET` | Set who approves the Vice-Chancellor's own leave | Tenant |  | Gains | Gains |  |  | Locked for everyone |
| 276 | Reports and dashboards | `TENANT_OVERSIGHT_VIEW` | See every tenant area read-only (oversight) | Tenant |  | Has |  |  |  | Locked for everyone |
| 277 | Platform | `PLATFORM_REPORTS_VIEW` | See platform reports for own area | Platform | Gains |  |  |  |  | Locked for everyone |
| 278 | Communication | `INTEGRATION_SETTINGS_VIEW` | See SMS, email and meeting-tool settings and status (read-only) | Tenant |  | Gains | Gains | Gains |  | Locked for everyone |

---

# Annex B. STANDALONE_SCHOOL_HIERARCHY

Full text of the old file `docs/STANDALONE_SCHOOL_HIERARCHY.md`.

## Standalone school: hierarchy, fallbacks and approvals

Applies only to tenants with `platform.tenant.tenant_type = 'STANDALONE_SCHOOL'` (decision TPA-16). Colleges, universities and university-group schools are not changed.

### Ladder
Governing Body Approver (backup to Management) → Management → School Admin and Principal → Vice Principal, School Accountant → Class / Subject Teacher, Librarian, IT Support, Office / Admin Manager → Office Staff → Lab Assistant, Transport / Hostel / Security → Parent, Student.

### If a post is missing
"Decisions" = approvals. "Daily work" = every other job of the post.

| Missing post | Decisions go to | Daily work goes to |
|---|---|---|
| Management | Principal | School Admin |
| School Admin | Principal | Vice Principal |
| Principal | Management | Vice Principal |
| Vice Principal | Principal | Principal |
| School Accountant | Principal | School Admin |
| Class / Subject Teacher | Principal | Vice Principal |
| Librarian, IT Support | Principal | School Admin |
| Office Staff, Office / Admin Manager | Principal | School Admin |
| Lab Assistant | Principal | Office Staff |
| Transport / Hostel / Security | Principal | School Admin |

The Governing Body Approver is only ever a step approver. It is never a stand-in and never a missing post.

### Who approves what
| Item | First approver | Final step |
|---|---|---|
| Salary change, monthly payroll, payroll unlock, bank account change | Principal (Management if the Principal asks, Governing Body Approver if Management asks) | Management, else Governing Body Approver, else skipped |
| Payroll maker's own salary change | Principal | Management, else Governing Body Approver, else skipped |
| Fee structure | Principal | Management, else Governing Body Approver, else skipped |
| Fee exception | Management | Principal |
| Concession, scholarship list | Principal | Management, else Governing Body Approver, else skipped |
| Receipt cancel, late fine cancel, fee month unlock | Principal | Management, else Governing Body Approver, else skipped |
| Exam timetable, attendance correction, bulk attendance, guardian change, promotion, certificate, withdraw result | Vice Principal (Principal if none or the Vice Principal asks) | none |
| Notice, community post, event from teacher, staff or School Admin | Principal | none |
| Notice from Management | published directly | none |
| Staff leave, student leave, Principal's own leave | unchanged | unchanged |

Rules for every item: nobody approves their own request, nobody acts at two steps, a rejection needs a reason and ends the request (submit again).

---

# Annex C. STANDALONE_COLLEGE_HIERARCHY

Full text of the old file `docs/STANDALONE_COLLEGE_HIERARCHY.md`.

## Standalone college: hierarchy, fallbacks and approvals

Applies only to tenants with `platform.tenant.tenant_type = 'STANDALONE_COLLEGE'` (decision TPA-23). Schools and university colleges are not changed.

This page records the decision. Check the code to see what is built.

### Who sits where

1. Governing Body Approver: backup approver to Management.
2. Management.
3. College Admin (the owner) and Principal (College).
4. Vice Principal (College), HR Manager, College Accountant.
5. HOD, under the academic line. Payroll Officer, under the HR Manager.
6. Faculty and mentors.
7. Office Staff, Examination Clerk, Records Officer, Librarian, IT. These work under the College Admin.
8. Students and parents.

```mermaid
flowchart TD
  GBA["Governing Body Approver (backup)"] -.-> MGT["Management"]
  MGT --> CA["College Admin (owner)"]
  MGT --> PR["Principal (College)"]
  PR --> VP["Vice Principal (College)"]
  PR --> HR["HR Manager"]
  PR --> ACC["College Accountant"]
  PR --> HOD["Head of Department"]
  HOD --> FAC["Faculty / Mentors"]
  HR --> PAY["Payroll Officer"]
  CA --> OFF["Office Staff"]
  CA --> EC["Examination Clerk"]
  CA --> REC["Records Officer"]
  CA --> LIB["Librarian"]
  CA --> IT["IT"]
  FAC --> STU["Students"]
  STU --- PAR["Parents"]
```

### Who approves what

"Else" means: use the next one only when the post before it is missing or is the requester.

#### Money

| Item | Check step | First approver | Final step |
|---|---|---|---|
| Salary change | HR Manager verifies, if there is one | Principal, else Management, else GBA | Management, else GBA |
| Payroll run | HR Manager verifies, if there is one | Principal, else Management, else GBA | Management, else GBA |
| Payroll unlock | none | Principal, else Management, else GBA | Management, else GBA |
| Bank account change | none | Principal, else Management, else GBA | Management, else GBA |
| Fee structure | none | Principal, else Management, else GBA | Management, else GBA |
| Concession, scholarship | none | Principal, else Management, else GBA | Management, else GBA |
| Receipt cancel | none | Principal, else Management, else GBA | Management, else GBA |
| Fee month unlock | none | Principal, else Management, else GBA | Management, else GBA |
| Fee exception | Accountant raises it | Management | Principal (D1 §7.1) |

GBA = Governing Body Approver.

1. If there is no Management and no GBA for the final step, the step is skipped (same as TPA-16).
2. If Management already decided the first step, the final step goes to the GBA. One person never decides two steps.
3. Fee exception with no Management post: one Principal approval is enough (D1 §7.1).

#### Records

One step only: Principal, else Management, else GBA.

| Item |
|---|
| Guardian change |
| Promotion |
| Certificate request, record correction |
| Bulk attendance upload |
| Withdraw a published result |

The exam timetable is the one exception: **Vice Principal (College), else Principal**.

#### Attendance and leave (unchanged)

| Item | Chain |
|---|---|
| Attendance correction | Faculty requests → HOD |
| Faculty leave | Faculty → HOD → Principal |
| Non-teaching staff leave | Staff → HR Manager → Principal |
| Principal's own leave | Management, else GBA |

Other leave chains and the marks and results chain stay as in D1 §7.1.

### Rules for every item

1. Nobody approves their own request.
2. One person never decides two steps.
3. A rejection needs a reason and ends the request. Submit it again.

### If a post is missing

"Decisions" = approvals. "Daily work" = every other job of the post.

The database context is `STANDALONE_COLLEGE` (planned in migration 163).

| Missing post | Decisions go to | Daily work goes to |
|---|---|---|
| Management | Principal | College Admin |
| College Admin | Principal | Vice Principal |
| Principal | Management | Vice Principal |
| Vice Principal | Principal | Principal |
| Head of Department | Principal | Vice Principal |
| HR Manager, Payroll Officer | Principal | College Admin |
| College Accountant | Principal | College Admin |
| Office Staff, Examination Clerk, Records Officer, Librarian, IT | Principal | College Admin |

Faculty, students, parents and the Governing Body Approver never roll down. The GBA is only ever a step approver.

### How this differs from the standalone school (TPA-16)

| Topic | Standalone school | Standalone college |
|---|---|---|
| Top posts | School Admin, School Principal | College Admin (owner), Principal (College) |
| Department level | No HOD | HOD, with faculty and mentors |
| HR and payroll | School Accountant does payroll; no HR step | HR Manager verifies payroll and salary; Payroll Officer generates |
| Records approver | Vice Principal, else Principal | Principal, else Management, else GBA |
| Exam timetable | Vice Principal, else Principal | Same |
| Attendance correction | Vice Principal, else Principal | HOD |
| Staff leave | School chain | Faculty through HOD; non-teaching through HR Manager |

### How this differs from D1 §7.1

| Topic | D1 §7.1 | This decision |
|---|---|---|
| Fee structure, concession, scholarship, receipt cancel, fee month unlock | Principal only | Principal, then Management |
| Payroll run | Payroll Officer → HR Manager → Principal | Adds a final Management step |
| Salary change | Only the Payroll Officer's own change: HR Manager approves | HR Manager verifies → Principal → Management |
| Payroll unlock, bank account change | Not listed | Principal → Management |
| Guardian change, promotion, certificate, correction, bulk attendance | Principal | Same, with Management then GBA as fallback |
| Withdraw a published result | College Admin requests → Principal | Same approver, with the same fallback |
| Exam timetable | Vice Principal, only if the institution switches the step on | Vice Principal, else Principal |
| Fee exception | Management → Principal | Same |

The open points are listed under TPA-23 in `docs/GOVERNANCE_DECISION_LOG.md`.

---

# Annex D. ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM

Full text of the old file `docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md`.

## EDU 360 — Role and Permission Management Rules (Addendum, approved for next revision)

**Status:** Approved for the next requirements revision by Product Owner decision, 2026-11-04
(see `docs/GOVERNANCE_DECISION_LOG.md`, decision SOURCE-GAP).

**What this document is:** this closes the previously-open gap noted in
`docs/V4.0_SPEC_SUMMARY.md` §5 and §2 — the "Role and Permission Management Rules" source
document referenced by one open High-severity security finding was never supplied to this
repository. The Product Owner has now approved its content for incorporation into the next
revision of D1 (Master Product Specification) and D3 (Master Roles & Permission Specification).

**What this document is not:** it is not retroactive V3.3 functionality, and it is not a complete
transcription of the full 12-section source. The Product Owner's approval message gave this
document's **section structure** (12 named sections) and a **consolidated list of critical rules**
drawn from across those sections — it did not supply the full prose of each section. Per the
governance restriction "do not invent product behaviour," this addendum records exactly what was
supplied: the 12 section titles (as a next-revision table of contents) and the critical rules
verbatim. **Where a section's full text has not been supplied, that is stated explicitly below —
it is not filled in or paraphrased.**

---

### 1. Section structure (approved as the next-revision table of contents for this topic)

1. Organisational hierarchy and role ownership.
2. Standard roles and custom roles.
3. Institution-level and university-level administrative roles.
4. Role creation and permission configuration.
5. Permission model.
6. Multiple institutional assignments.
7. Mandatory security and approval restrictions.
8. University control over institution roles.
9. Role lifecycle and change management.
10. Role Management functionality.
11. Required operational behaviour.
12. Final acceptance criteria.

**Full prose for each section has not been supplied to this repository.** Only the critical rules
below (§2 of this document) were given, cutting across these 12 sections. Do not treat any
section above as having content beyond what §2 records — if a future revision supplies the full
section text, it replaces this note, it does not get reconstructed from the rules list.

---

### 2. Critical rules (approved verbatim, consolidated across the 12 sections)

These are binding requirements for the next revision of D1/D3 and for the design of Foundation
item 7 (the 71-role/280-action authorisation model). Each is recorded exactly as approved — none
are paraphrased or extended:

1. Role ownership must follow organisational hierarchy.
2. Lower-level administrators cannot manage higher-level-owned roles.
3. Standard roles are suggested templates, not compulsory roles.
4. Custom roles can use only approved Action List permissions.
5. Role authority depends on permissions and organisational scope, not its name.
6. Role creation must validate the administrator's delegated authority.
7. Role, permission, organisational scope and approval authority remain separate concepts.
8. Multiple institutional assignments must remain separately scoped.
9. Permissions from separate assignments must not be combined to expand access.
10. Only one role is active within a given assignment and access context.
11. Self-elevation and self-approval are prohibited.
12. Mandatory approval chains cannot be bypassed.
13. Tenant and institution isolation must remain enforced.
14. Platform-reserved restrictions cannot be overridden by tenant administrators.
15. Every protected operation requires server-side authorisation.
16. Role lifecycle must support Draft, Active, Inactive and Archived.
17. Roles with historical assignments or records must not be hard-deleted.
18. Role changes and assignments must be auditable.

**Source-of-truth constraint (unchanged):** the existing Action List and Permission Matrix
(D2/D3) remain the sources of truth for available action codes and role-action mappings. This
addendum does not create new permission codes or alter existing permission mappings — any action
code referenced elsewhere in planning (e.g. `ROLE_CUSTOM_MANAGE`, `USER_CREATE`) is the one
already catalogued in D2/D3, not a new one introduced here.

---

### 3. How these rules map onto rule #10 above and existing V4.0 concepts

A few of the 18 rules restate or sharpen mechanisms already described in
`docs/V4.0_SPEC_SUMMARY.md` §2 rather than introducing new ones — recorded here so the two don't
read as independent requirements that happen to agree:

- Rule 10 ("only one role active within a given assignment and access context") is the same
  constraint already described as "a user can hold multiple role assignments, but only one is
  active per request" (D1 Part I) and implemented as the Sign-in epic's `ROLE_SWITCH` story.
- Rules 11–12 (no self-elevation/self-approval, approval chains can't be bypassed) restate
  `GUARD_NO_SELF_APPROVAL` and the Delegation & SoD rules already in §2.
- Rule 13 (tenant/institution isolation) restates `GUARD_PLATFORM_ISOLATION` plus OD-03 (this
  round's institution-RLS decision — see `docs/GOVERNANCE_DECISION_LOG.md`).
- Rule 14 (platform-reserved restrictions) restates the platform/tenant role separation already
  enforced by `PlatformPrincipal`/`TenantPrincipal` being distinct Java types.
- Rule 15 (server-side authorisation for every protected operation) restates `GUARD_ROLE_SCOPE_STATE`.
- Rules 16–17 (Draft/Active/Inactive/Archived lifecycle, no hard delete) restate the "Role
  lifecycle & audit" mechanism already named in §2, and generalise the SQL bundle's existing
  soft-delete-only convention (D4) to the role model specifically.

What's genuinely new in this addendum, not previously stated elsewhere in the summarised package:
rules 1–2 (ownership follows organisational hierarchy; lower-level admins can't manage
higher-level-owned roles) and rule 6 (role creation must validate the creating administrator's
own delegated authority, not just their role name) — these are concrete, checkable constraints
that Foundation item 7's data model and action evaluator must satisfy and that were not
explicit in the previously-summarised D1–D10 package.

---

### 4. Implementation status

**Not implemented.** No role_definition/role_assignment model exists in `api/` yet (see
`docs/GOVERNANCE_DECISION_LOG.md`, SOURCE-GAP entry, and the Section 2 baseline review from
2026-11-04). This document is a design input for the Foundation item 7 implementation brief, to
be presented and approved per `CLAUDE.md`'s workflow before any code is written against it.

---

# Annex E. REQUIREMENTS_TRACEABILITY_AND_GAP_UPDATE

Full text of the old file `docs/REQUIREMENTS_TRACEABILITY_AND_GAP_UPDATE.md`.

## EDU 360 — Requirements Traceability and Implementation Gap Update

**Covers:** the seven governance decisions in `docs/GOVERNANCE_DECISION_LOG.md` (2026-11-04).

**Identifier convention used here:** existing identifiers only — decision IDs (OD-xx,
SOURCE-GAP) from D2's governance register, action codes (e.g. `USER_CREATE`) from D2/D3's Action
List, and epic/story names from the Sprint 1 story list supplied separately (the project has no
in-repo sprint-planning file; the 67-story breakdown was supplied as an external prompt document
and is treated as the current authoritative Sprint 1 scope, consistent with
`docs/V4.0_SPEC_SUMMARY.md`'s own statement that sprint planning isn't part of the V4.0 package).
No new numbering scheme is introduced.

**Traceability matrix location note:** D6 (`docs/EDU360_V4.0_Final/06_Requirements_Traceability_and_QA/*.xlsx`)
is the original, signed-off traceability matrix for the full V4.0 package's 278 actions against
408 API operations. This document is a **targeted update** covering only what changed with this
round's seven decisions — it does not reproduce or re-derive the full matrix, and does not edit
the original xlsx in place (per governance restriction #8, preserve historical
decisions/traceability).

---

### A. Traceability: decision → requirement → story → test → status

| Decision | Requirement/rule affected | Epic / Story | Acceptance criteria (per story's existing ALLOW/DENY/SCOPE/GUARD pattern) | Test IDs | Implementation status |
|---|---|---|---|---|---|
| OD-03 | Institution-level RLS (PTD-I1) | Foundation item 5 (tenant/institution context); Institution setup epic (all 22 stories' "Scope: Own institution/college/school"); Users & roles `USER_VIEW`/`ROLE_ASSIGN*` | SCOPE tests for every affected story must fail closed across institution boundaries, not just tenant boundaries | DB-side: already covered by `sql/04_tests.sql`/`sql/09_tests_v40.sql` (RLS/`p_institution` tests, passing). App-side: no `ACT-*-SCOPE` tests exist yet for institution boundaries specifically | **Not implemented** (app-side GUC wiring missing) |
| OD-10 / OD-80 | Keycloak realm-per-tenant + `user_identity_link` | Sign-in epic story 1 (`AUTH_LOGIN`); Foundation item 6 (Identity) | Login resolves correct tenant/platform realm from hostname; identity link correctly maps Keycloak subject to `UserAccount` | `TenantIssuerAuthenticationManagerResolverIT` (7/7 passing) | **Mostly implemented** — core linkage done; per-role-type login rules and two-step login not yet built |
| OD-09 | Append-only audit, full event taxonomy, actor/role/scope/correlation-id | Cross-cutting — the GUARD test of every one of the 67 stories | Every create/edit/delete/approval/export/login/denied-attempt/sensitive-view produces an immutable audit row with actor, active role, scope, correlation id | None yet beyond `LOGIN_SUCCESS`/`LOGIN_FAILURE`/`LOGOUT`/`ACCOUNT_CREATED`/`PASSWORD_CHANGED` coverage (no dedicated audit tests found) | **Partially implemented** |
| OD-01 | PostgreSQL 16 | Foundation item 3 (SQL runner + CI) | CI's `database-migration-validation` job runs against `postgres:16` and passes | `sql/run_all.sh` → `SUMMARY \| PASS \| 97` (re-verified live 2026-11-04) | **Implemented and verified** |
| OD-62 | Role-template update propagation | Users & roles story 9 (`ROLE_CUSTOM_MANAGE`) | N/A — explicitly deferred; no acceptance criteria exist until un-deferred | None (correctly none) | **Deferred — not implemented, not to be implemented** |
| OD-134 | `USER_CREATE` covers single-student creation | Users & roles story 2 (`USER_CREATE`) | `POST /v1/tenants/{tenantId}/students` authorised under the `USER_CREATE` action code, not a new one | `ACT-USER_CREATE-ALLOW/DENY/SCOPE/GUARD` (to be written when the story is built) | **Not implemented** (decision only fixes the action code to use) |
| SOURCE-GAP | 18 critical role/permission rules (`docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md`) | Users & roles story 9 (`ROLE_CUSTOM_MANAGE`) directly; binding design input to Foundation item 7 (71-role/280-action model) | Foundation item 7's data model must satisfy all 18 rules (ownership hierarchy, lifecycle states, no hard delete, self-elevation ban, etc.) before any `ROLE_*` story is accepted | None yet — Foundation item 7 not started | **Documentation only — no code** |

---

### B. Implementation Gap Register (this round's items only)

| Area | Already implemented & verified | Partially implemented | Not implemented | Blocked by dependency | Deferred by PO decision |
|---|---|---|---|---|---|
| Tenant-level RLS | ✅ `app.tenant_id` GUC via `TenantRoutingDataSource` | | | | |
| Institution-level RLS (OD-03) | | | ✅ app-side wiring | blocked on Foundation item 5 brief approval | |
| SQL bundle + DB tests (OD-01) | ✅ 97/97 PASS, re-verified live 2026-11-04 | | | | |
| Keycloak identity linkage (OD-10/OD-80) | ✅ realm resolution, `UserIdentityLink` | ✅ two-step login, per-role-type login rules not built | | | |
| Audit append-only + full taxonomy (OD-09) | | ✅ basic audit log exists (5 event types) | ✅ append-only trigger, correlation id, remaining event types | blocked on Foundation item 7 (need a role to log `activeRole` against) | |
| `USER_CREATE` / student creation (OD-134) | | | ✅ endpoint + action evaluator | blocked on Foundation item 7 | |
| Role-template update propagation (OD-62) | | | | | ✅ deferred until `ROLE_CUSTOM_MANAGE` exists |
| Role/Permission Management Rules (SOURCE-GAP) | | | ✅ no code yet | blocked on Foundation item 7 brief | |

**Explicitly not marking anything "complete" on the basis of documentation alone** — per
governance restriction #7, every "implemented" status above is backed by either a passing test
run shown in this conversation or an explicit "not implemented" where no such evidence exists.

---

### C. Epic/Sprint planning impact

No change to the approved Sprint 1 scope (67 stories, 4 epics) is made here — per governance
restriction, planning changes are recommended separately, not applied silently. What this round's
decisions do is:

1. **Unblock** Foundation item 5 (tenant/institution context) to proceed to its implementation
   brief, now that OD-03 is approved.
2. **Unblock** Foundation item 9 (audit) to be scoped, now that OD-09 is approved — recommended to
   sequence after Foundation item 7 (role model), not before, since audit's `activeRole`/`scope`
   fields need a role to log against (see gap register above). This is a sequencing
   recommendation, not a scope change.
3. **Add a binding design constraint** to Foundation item 7 (the 18 rules in
   `docs/ROLE_PERMISSION_MANAGEMENT_RULES_ADDENDUM.md`) — no story count change, but Foundation
   item 7's acceptance criteria now explicitly include satisfying those 18 rules.
4. **Fix the action code** for Users & roles story 2 (`USER_CREATE`, not a new `STUDENT_CREATE`) —
   no scope change, just removes an ambiguity the story list already left open.
5. **Confirm no new work** from OD-62 (deferred) or OD-01 (already satisfied).

No stories are added, removed, or resequenced beyond the sequencing note in (2) above.
