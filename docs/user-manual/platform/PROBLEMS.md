# EDU 360 Platform Owner — Problems & Improvements

## 1. Blockers Found

1. **School Admin could not open Institutions to set the Principal leave approver** — **FIXED by user during session**
   - **Where:** School Admin (`principal@testschool2026.edu`) -> **Get your school ready** -> **Principal's approver assigned** -> `/university/institutions`.
   - **What happened:** Clicking **Open** showed *"Access unavailable — Your current role does not have permission to view this page."* Because no `University Admin` user is created for a new standalone school, the `Principal leave approver missing` activation blocker could not be cleared.
   - **Status:** Fixed by user (`tenantRouteActions.ts` and `InstitutionAdminPages.tsx`), re-tested, and verified working.

---

## 2. UI and UX Problems (Grouped by Screen)

### Sidebar (All Platform Console Screens)
- **Floating `^ Up` and `More v` buttons overlap menu labels** (`011-screen-overview.png`, `012-screen-tenants.png`): The scroll buttons cover `PEOPLE & ACCESS`, `Support access`, and `Security policy`. *Seriousness: Annoying.* **Suggestion:** Reserve space at the top/bottom of the sidebar or use a clean scrollbar without floating pills.
- **Account email is truncated** (`011-screen-overview.png`): Shows `anti@edu360.c...` in the bottom-left footer. *Seriousness: Small.* **Suggestion:** Allow wrapping or show the full email on hover.

### Landing Page (`001-landing-hero.png`, `002-landing-full.png`)
- **`Include in my estimate →` does not select the capability**: Clicking it scrolls to the quotation form, but leaves the capability unchecked. *Seriousness: Small.* **Suggestion:** Auto-check the matching capability when clicked.
- **Testimonial video play button (`▶`) does nothing**: Clicking `Play video testimonial from Manoj` opens no video or modal. *Seriousness: Annoying.* **Suggestion:** Open a video player or hide the play button if no video is attached.
- **Duplicate testimonial cards**: The carousel shows duplicate cards for the same person. *Seriousness: Small.*
- **Toast overlaps modal close button**: After submitting the Demo modal, the green top-center notification overlaps the `×` button. *Seriousness: Small.*

### Overview (`011-screen-overview.png`)
- **Currency format inconsistency**: Shows `INR 900` instead of `₹900` used on Plans and Invoices. *Seriousness: Small.*

### Tenants (`012-screen-tenants.png`)
- **Grammar typo in subtitle**: Reads *"A app-level register"* instead of *"An app-level register"*. *Seriousness: Small.*
- **Create school defaults**: `Subscription plan` defaults to `Enterprise University Group Plan` even when `School` is selected; `Data retention` and `Backup retention` start blank. *Seriousness: Annoying.* **Suggestion:** Auto-select `Standard School Plan` when `School` is chosen, and pre-fill sensible defaults.

### Plans & billing (`013-screen-plans-billing.png`), Invoices (`014-screen-invoices.png`), Platform reports (`026-screen-platform-reports.png`), Security policy (`027-screen-security-policy.png`)
- **Decorative percentage badges on static counts**: Cards like `3 Total Subscription Plans ▲ 53%` or `Cloud Telemetry: Phase 2 ▲ 67%` show trend arrows that do not represent real changes. *Seriousness: Annoying.* **Suggestion:** Remove decorative percentages from static counts.

### Platform users (`017-screen-platform-users.png`)
- **Action buttons wrap across 3 lines**: Five buttons in each row make rows very tall. *Seriousness: Small.* **Suggestion:** Group secondary actions into a `⋯` menu.

### Landing & leads (`016-screen-landing-leads.png`)
- **`Trust strip label` input truncates text**: The single-line box cuts off the end of the text. *Seriousness: Small.*

### Audit log (`025-screen-audit-log.png`)
- **Hard for non-technical users to read**: `Actor` and `Target` show long IDs instead of names, and `Action` shows uppercase codes (`TENANT_ACTIVATE`). *Seriousness: Annoying.* **Suggestion:** Show human names and plain-language action labels.

### Usage & metrics (`022-screen-usage-metrics.png`), Backup status (`023-screen-backup-status.png`), Integrations (`024-screen-integrations.png`)
- **Sidebar vs. page title mismatch**: Sidebar says `Usage & metrics` / `Integrations`, while the pages say `Usage counts` / `Integration types`. *Seriousness: Small.*

---

## 3. Wording to Change

| Screen | Exact Text on Screen | Simpler Replacement |
| :--- | :--- | :--- |
| Tenants | `A app-level register` | `List of all schools and colleges` |
| Plans & billing | `₹1999 · PER_STUDENT_YEAR` | `₹1,999 per student each year` |
| Releases | `Schema Migration` | `Database update` |
| Backup status | `platform.tenant_backup_status` | *(Remove internal table name)* |
| Integrations | `platform.integration_type` | *(Remove internal table name)* |
| Audit log | `platform.audit_outbox` | *(Remove internal table name)* |
| Audit log | `TENANT_ACTIVATE` / `INVOICE_MANAGE` | `Activated school` / `Updated invoice` |
| Support tickets | `app-wide` / `SLA satisfied` | `Across all schools` / `Resolved on time` |
| Security policy | `Realm Security Policy Re-application` | `Apply security rules to all schools` |
| Role previews | `EDU 360 · V4.0 ROLE CATALOGUE` | `All EDU 360 Roles` |

---

## 4. Top 10 Improvements That Would Help a New User Most

1. **Fix the sidebar `^ Up` / `More v` overlap** so menu items are never hidden.
2. **Replace internal database table names and uppercase codes** (`platform.audit_outbox`, `PER_STUDENT_YEAR`, `TENANT_ACTIVATE`) with plain words.
3. **Show human names instead of long IDs** in the Audit log.
4. **Auto-select the matching plan** (`Standard School Plan` for School) and pre-fill retention defaults when creating a tenant.
5. **Explain the activation flow clearly** on the Tenants screen (creating the school -> paying the invoice -> having the school admin set the Principal's leave approver -> activating).
6. **Remove decorative `▲ 67%` badges** from static counts so numbers are trustworthy.
7. **Make `Include in my estimate →`** on the landing page automatically check that capability in the form.
8. **Fix or hide the non-working video play button** on the landing page testimonial.
9. **Group the 5 action buttons** on Platform users into a clean `⋯` menu.
10. **Match sidebar labels to page titles** (`Usage & metrics`, `Integrations`).

---

## 5. Form Validation & Mistake Handling Issues (Part 5)

- **Tenants -> Create trial tenant (`070-val-tenant-invalid-subdomain.png`):** Typing an invalid subdomain (`invalid subdomain!`) submits to the server and shows only a generic `"Validation failed"` at the bottom of the modal without saying which box is wrong or what characters are allowed. *Seriousness: Annoying.* **Suggestion:** Validate subdomain format inline and say *"Use only lowercase letters and numbers, with no spaces."*
- **Invoices -> Create invoice (`071-val-invoice-empty-amount.png`, `072-val-invoice-negative-amount.png`):**
  - Clearing `Subtotal Amount (₹ INR)` (marked Required) still submits and creates a `₹0` Draft invoice instead of stopping the user. *Seriousness: Annoying.*
  - Typing `-10` shows the raw technical message `"Request failed with status code 400"` instead of *"Please enter an amount greater than 0."* *Seriousness: Annoying.*

---

## 6. Phone-Width (`375x812`) & Theme Issues (Part 6)

- **Light & Dark Themes (`076-theme-overview-dark.png` to `079-theme-tenants-light.png`):** Both themes are clean and readable with good contrast.
- **Phone-Width (`375x812`) (`080-mobile-overview.png` to `084-mobile-reports-table-overflow.png`):**
  - **Platform reports** tables (`Customer Tenants Table` and `Subsystem Readiness Matrix`) do not convert to mobile cards and overflow horizontally, clipping columns off-screen. *Seriousness: Annoying.*
  - **Filter tab strips** on Tenants, Invoices, and Platform reports clip on the right edge on narrow screens. *Seriousness: Small.*
  - **Floating bottom mobile nav** on Overview truncates `Plans & billi...` and overlaps scrolled content at the bottom edge. *Seriousness: Small.*

---

## 7. Pass 2 — Function Failures (By Severity)

### BLOCKER
1. **Releases -> `Deploy` fails every time (`112-releases-deploy-409-error.png`)**: Clicking **Deploy** on a `Staging Tested` release fails with `Request failed with status code 409` (`DEPLOYMENT_REQUIRES_DUE_SCHEDULE_OR_PRODUCT_OWNER_REASON`) because the UI has no field for a schedule or reason.
2. **Profile -> `Devices` tab logs the user out (`153-profile-devices-401-logout.png`)**: Clicking **Devices** on `/profile` fires `GET /api/me/sessions -> 401` and immediately signs the user out to `/login`.

### MAJOR
3. **Plans & billing -> Customer quotation math bug (`097-plans-quote-math-bug.png`)**: Legacy plans (`₹499/student/year`) multiply by `12` (`₹5,988`) and ignore the student count (`300`), while new plans multiply by `300` (`799 × 300 = ₹2,39,700`).
4. **Plans & billing -> No way to retire, archive, or delete a plan (`098-plans-edited-plan.png`)**, even though an `Inactive (0)` tab exists.
5. **Invoices -> No Cancel or Void action (`101-invoices-initial.png`)** on Draft, Approved, or Sent invoices.
6. **Invoices -> Draft invoice can be paid directly (`105-invoices-draft-paid-bypass.png`)** without ever being Approved or Sent.
7. **Invoices -> `Share Bill` omits discount line & shows wrong term (`107-invoices-share-bill-mismatch.png`)**: Lists `₹300` line item and `Total ₹270` with no `-₹30` discount line, and says `"12 Months Term"` for a 10-day period.
8. **Platform reports -> `Outstanding Balance` shows `₹0` (`142-reports-billing-mismatch.png`)** despite 4 unpaid `SENT` invoices (`₹400` total) listed right below.
9. **Security policy -> `Update Security Policy` hangs permanently on `"Saving Policy..."`** (`status: 0` timeout) even though the change saves in the backend.
10. **Audit log -> `Details` modal dumps internal `JsonNode` metadata (`139-audit-log-initial.png`)** instead of the actual event payload.
11. **Overview -> `Refresh dashboard` button does nothing (`085-overview-top.png`)** (fires zero requests).
12. **Tenants -> `Rows per page = 50` hides the entire pagination bar**, **double-clicking `Create trial tenant` sends 2 requests (`089-tenant-long-name-double-click.png`)**, and **Suspend dialog fails silently (`090-tenant-suspend-silent-fail.png`)**.
13. **Tenants -> Suspended school still shows `/login` (`092-tenant-suspended-login-page.png`)** with no `"This school is suspended"` notice.

---

## 8. Data Check (Where Created Data Appears)

- **I created `Test School 2026-12-01`.** It appears on **Overview**, **Tenants**, **Invoices** dropdown, **Platform reports**, **Landing & leads -> Sign-in Directory**, **Security policy -> Preview Realm Sync**, and **Audit log**. **OK.**
- **I created `Test College 2026-12-01`.** It appears on **Overview**, **Tenants**, **Platform reports**, and **Audit log**. **OK.**
- **I created `Test Plan 2026-12-01` (`₹799`).** It appears on **Plans & billing** and **Tenants** (`Create trial tenant` and `Change plan` dropdowns). **OK.**
- **I created `INV-2026-E83CC301` (`₹499`, Paid).** It appears on **Invoices**, **Overview** revenue, **Tenants** activation modal, **Platform reports**, and **Audit log**. **OK.**
- **I created `Test Release 1.0.0`.** It appears on **Releases** and **Audit log**, but cannot be deployed. **BROKEN (Deploy fails).**
- **I submitted `QA Live Landing School` on `/`.** It appears on **Landing & leads -> Enquiries & Quotes** and **Audit log**. **OK.**
- **I created `Test Staff 2026` & `Test Custom Role`.** They appear on **Overview** user count, **Platform users**, **Platform roles** (`People` count), and **Audit log**. **OK.**
- **I created `Test Integration`.** It appears on **Integrations**, **Overview** activity feed, and **Audit log**. **OK.**

---

## 9. Feature Scorecard

| Feature | Where Used | Valid? | Stable? | Biggest Missing Piece |
| :--- | :--- | :--- | :--- | :--- |
| Overview Dashboard | Overview | VALID BUT INCOMPLETE | MOSTLY STABLE | `Refresh dashboard` button does nothing |
| Tenant Lifecycle | Tenants, Overview, Invoices, Reports | VALID BUT INCOMPLETE | MOSTLY STABLE | Suspended school `/login` shows no suspended notice |
| Plans & Quotation | Plans & billing, Tenants | VALID BUT INCOMPLETE | MOSTLY STABLE | Quote math bug + no Retire/Archive plan |
| Invoices & Billing | Invoices, Overview, Reports, Tenants | VALID BUT INCOMPLETE | MOSTLY STABLE | No Cancel/Void + Draft->Paid bypass |
| Releases | Releases, Audit log | NOT VALID | MOSTLY STABLE | `Deploy` fails every time with 409 |
| Landing & Leads | Landing `/`, Landing & leads | VALID BUT INCOMPLETE | STABLE | No "Convert to tenant" button |
| Platform Users & Roles | Platform users, roles, templates | VALID | STABLE | Invite Cancel keeps stale values |
| Support Tickets & Access | Support tickets, Support access | NOT TESTED ENOUGH (0 tickets) | STABLE | Empty queue (school-side creation) |
| Audit Log | Audit log | VALID BUT INCOMPLETE | STABLE | `Details` dumps `JsonNode` metadata |
| Platform Reports | Platform reports | VALID BUT INCOMPLETE | STABLE | `Outstanding Balance` shows `₹0` |
| Security Policy & Incidents | Security policy, Audit log | VALID BUT INCOMPLETE | UNSTABLE (Save hangs) | `Update Security Policy` times out |
| Profile & Devices | Profile | NOT VALID (Devices tab) | UNSTABLE (401 logout) | `Devices` tab logs user out |

---

## 10. Re-Test of Known Problems (Pass 1)

- **Empty invoice amount creates ₹0 invoice:** **NOT FIXED** (reproduced in Pass 2).
- **`-10` invoice amount shows `"Request failed with status code 400"`:** **NOT FIXED**.
- **Bad subdomain shows only `"Validation failed"`:** **NOT FIXED**.
- **Sidebar `"More v"` / `"^ Up"` overlaps labels:** **NOT FIXED**.
- **Raw table names / codes on Audit log:** **NOT FIXED**.

---

## 11. Coverage Table (All 20 Screens)

| Screen | Status | Notes |
| :--- | :--- | :--- |
| Overview (`/platform`) | Used in depth | Cross-checked all counts |
| Tenants (`/platform/tenants`) | Used in depth | Tested tabs, search, paging, edge cases, suspend consequence |
| Plans & billing (`/platform/plans`) | Used in depth | Created/edited plan, tested quote math |
| Invoices (`/platform/invoices`) | Used in depth | Tested lifecycle, billing cycle, line items, discounts, Share Bill |
| Releases (`/platform/releases`) | Used in depth | Created, edited, Pass Staging, tested Deploy |
| Landing & leads (`/platform/landing`) | Used in depth | Tested all 4 tabs, live sync to `/`, public enquiry -> lead |
| Platform users (`/platform/users`) | Used in depth | Invited, changed role, deactivated, reactivated |
| Platform roles (`/platform/roles`) | Used in depth | Created custom role, edited, activated, assigned |
| Role templates (`/platform/role-templates`) | Used in depth | Searched, viewed locked DPO, edited + Cancel |
| Support tickets (`/platform/tickets`) | Used in depth (empty) | Tested all 7 tabs, 8 categories, search |
| Support access (`/platform/support`) | Used in depth (empty) | Verified policy banner and empty table |
| Usage & metrics (`/platform/usage-counts`) | Used in depth | Verified tenant count matches Overview |
| Backup status (`/platform/backup-status`) | Used in depth | Verified banner and empty table |
| Integrations (`/platform/integration-types`) | Used in depth | Created, edited, set Disallowed |
| Audit log (`/platform/audit`) | Used in depth | Searched, filtered, paged, inspected Details, exported CSV |
| Platform reports (`/platform/reports`) | Used in depth | Tested all 3 tabs, CSV & PDF exports |
| Security policy (`/platform/security-policy`) | Used in depth | Tested Preview Realm Sync, policy edit/revert, incident lifecycle |
| Role previews (`/role-previews`) | Used in depth | Searched, filtered, opened dashboard preview |
| Notifications (bell icon) | Used in depth (empty) | Opened popover, clicked Refresh |
| Profile (`/profile`) | Used in depth | Tested Details, Security, Devices (hit 401 logout) |

---

## 12. Readiness Verdict

**NOT READY for a first real customer** — Core workflows (creating schools, invoicing, paying, activating, managing staff/roles, and landing leads) work, **but** there are **2 Blockers** (`Releases -> Deploy` always fails with 409; `Profile -> Devices` logs the user out) and **multiple Major financial/business bugs** (quotation math multiplying annual rates by 12 while ignoring student count, `Outstanding Balance` showing `₹0` in Reports, `Draft -> Paid` invoice bypass, no Cancel/Void on invoices, `Update Security Policy` hanging).

---

## 13. Top 10 Fixes (In Order of Priority)

1. **Fix `Profile -> Devices` (`GET /api/me/sessions -> 401`)** so checking active devices does not log the user out.
2. **Fix `Releases -> Deploy` (`409`)** by adding the required schedule/reason modal.
3. **Fix Customer Quotation math** on Plans & billing and Enquiry Snapshots so legacy plans multiply by student count instead of `× 12`.
4. **Fix `Platform reports -> Billing & Revenue`** so `Outstanding Balance` and `Unpaid Invoices` count unpaid `SENT` invoices.
5. **Fix `Update Security Policy`** so it responds immediately instead of hanging on `"Saving Policy..."`.
6. **Add Cancel / Void to Invoices** and block `Draft -> Paid` without approval.
7. **Fix `Share Bill`** to show the discount line and actual billing dates.
8. **Fix `Audit log -> Details`** to show the actual event payload instead of `JsonNode` metadata.
9. **Add Retire / Deactivate** to Plans & billing.
10. **Show a clear "This school is suspended" message** on a suspended school's `/login` page, and wire **Overview -> `Refresh dashboard`**.
