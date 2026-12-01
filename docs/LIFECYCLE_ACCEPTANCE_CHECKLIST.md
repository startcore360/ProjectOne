# EDU 360 — Lifecycle manual acceptance checklist

Use this checklist against a newly created C11 throwaway tenant. Complete the School table for a standalone school and the College table for a standalone college. Do not use an existing tenant. Record a screenshot or a response reference for every step.

- Run ID: ____________________
- Tenant name / ID: ____________________
- Tenant host: ____________________
- Reviewer: ____________________
- Date: ____________________

> **Known step-2 sequencing risk to verify:** the current provisioning path auto-creates an ACTIVE default institution for a standalone school/college, while tenant activation preflight requires an active Principal leave approver for each institution. The requested journey activates before the first Admin signs in and can configure that approver. If activation returns GO_LIVE_BLOCKED for a missing Principal leave approver, record FAIL with the response evidence and contact the C1/platform lifecycle owner plus the C3/leave-approver owner. Do not bypass or weaken the activation guard as part of C11.

> **School step-5 prerequisite:** Class/Section creation requires an academicSessionId. The inspected StructureController/StructureService expose academic-session list/detail and current-session selection, but no initial academic-session create route was found. If the new tenant has no session, mark School step 5 BLOCKED and contact the C2 owner; do not invent or directly seed a session.

## School acceptance

| Step | What to do on screen | What you should see | PASS or FAIL | Evidence | If it fails |
|---:|---|---|---|---|---|
| 1 | Platform Owner creates a new tenant and selects Admin as first user | A new tenant is created with a unique host; the first user is Admin, not combined Principal + Admin. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 2 | Create the platform invoice, approve it, record payment, then activate the tenant | The invoice is paid and the tenant state changes to ACTIVE. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 3 | Sign in as the first Admin and change the temporary password before opening any other screen | The temporary-password gate allows only password change; the new password works. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 4 | Open the tenant setup guide | The guide shows the correct institution-specific wording and the next incomplete step. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 5 | Confirm the auto-created institution, then create the academic structure | School: confirm the Institution, then Academic Year, Class and Section. College: confirm the Institution, then Academic Year, Program and Semester. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 6 | Import staff and open the sign-in sheet | Valid staff rows import; invalid rows show clear row errors; the sign-in sheet is available only to permitted roles. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 7 | Import students and open the sign-in sheet | Valid student rows import; invalid rows show clear row errors; student login is enabled only where configured. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 8 | Set up the leave policy | The saved policy shows the correct leave types, accrual and approval rules. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 9 | Create the salary structure and try to read salary data as platform staff | Tenant Admin can manage the permitted salary setup; platform staff without tenant grant cannot read tenant salary data. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 10 | Create a timetable draft and publish it | The draft is visible before publishing; published timetable uses Class/Section or Program/Semester correctly. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 11 | Set up fees, then approve as a second person | The first Admin cannot approve their own fee setup; the separate approver can approve it. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 12 | Take the first attendance register | The register lists the right students and saves the attendance for the selected date. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 13 | Create the first student invoice and record a payment | The invoice is linked to the right student and the payment is recorded once. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 14 | Create and publish the first notice | The notice appears to its intended audience with the correct title and message. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 15 | Suspend the tenant and try to sign in as a tenant user | The tenant user is refused with a plain explanation; no tenant data is shown. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 16 | Renew the tenant through the renewal/payment process | The renewal is approved and the subscription dates/state reflect the renewal. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 17 | Set a small student limit and try to create one student beyond the limit | The allowed students can be created; the next student is refused with a clear limit message. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 18 | Request a tenant export and approve it as the separate Data Protection Officer | The owner cannot self-approve; the DPO approves; the export contains only this tenant's data. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 19 | Run payroll, submit it, approve it as a second person, lock it and generate a payslip | The preparer cannot approve their own run; the second approver can; the staff member can read their payslip. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 20 | Preview year-end promotion, apply it, then try to undo after attendance exists | The preview is correct; apply updates the right cohort; undo is refused after attendance exists. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 21 | Sign in to student and parent portals; try another student's ID as the parent | Student sees only their own information; parent sees only their linked child; forged student ID is refused. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 22 | Create a community post as one person and approve it as another | The post is pending approval first and becomes visible only after the different approver approves it. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 23 | Request a transfer certificate for a student with outstanding dues | The request is refused or held with a clear dues message; no certificate is issued. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 24 | Issue a library book, allow a fine to accrue and check the student's fee account | The library fine reaches the fee account once only; retrying does not create a duplicate. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |

## College acceptance

| Step | What to do on screen | What you should see | PASS or FAIL | Evidence | If it fails |
|---:|---|---|---|---|---|
| 1 | Platform Owner creates a new tenant and selects Admin as first user | A new tenant is created with a unique host; the first user is Admin, not combined Principal + Admin. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 2 | Create the platform invoice, approve it, record payment, then activate the tenant | The invoice is paid and the tenant state changes to ACTIVE. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 3 | Sign in as the first Admin and change the temporary password before opening any other screen | The temporary-password gate allows only password change; the new password works. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 4 | Open the tenant setup guide | The guide shows the correct institution-specific wording and the next incomplete step. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 5 | Create the institution and academic structure | School: Institution, Academic Year, Program and Semester. College: Institution, Academic Year, Program and Semester. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 6 | Import staff and open the sign-in sheet | Valid staff rows import; invalid rows show clear row errors; the sign-in sheet is available only to permitted roles. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 7 | Import students and open the sign-in sheet | Valid student rows import; invalid rows show clear row errors; student login is enabled only where configured. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 8 | Set up the leave policy | The saved policy shows the correct leave types, accrual and approval rules. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 9 | Create the salary structure and try to read salary data as platform staff | Tenant Admin can manage the permitted salary setup; platform staff without tenant grant cannot read tenant salary data. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 10 | Create a timetable draft and publish it | The draft is visible before publishing; published timetable uses Program/Semester or Program/Semester correctly. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 11 | Set up fees, then approve as a second person | The first Admin cannot approve their own fee setup; the separate approver can approve it. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 12 | Take the first attendance register | The register lists the right students and saves the attendance for the selected date. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 13 | Create the first student invoice and record a payment | The invoice is linked to the right student and the payment is recorded once. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 14 | Create and publish the first notice | The notice appears to its intended audience with the correct title and message. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 15 | Suspend the tenant and try to sign in as a tenant user | The tenant user is refused with a plain explanation; no tenant data is shown. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 16 | Renew the tenant through the renewal/payment process | The renewal is approved and the subscription dates/state reflect the renewal. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 17 | Set a small student limit and try to create one student beyond the limit | The allowed students can be created; the next student is refused with a clear limit message. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 18 | Request a tenant export and approve it as the separate Data Protection Officer | The owner cannot self-approve; the DPO approves; the export contains only this tenant's data. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 19 | Run payroll, submit it, approve it as a second person, lock it and generate a payslip | The preparer cannot approve their own run; the second approver can; the staff member can read their payslip. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 20 | Preview year-end promotion, apply it, then try to undo after attendance exists | The preview is correct; apply updates the right cohort; undo is refused after attendance exists. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 21 | Sign in to student and parent portals; try another student's ID as the parent | Student sees only their own information; parent sees only their linked child; forged student ID is refused. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 22 | Create a community post as one person and approve it as another | The post is pending approval first and becomes visible only after the different approver approves it. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 23 | Request a transfer certificate for a student with outstanding dues | The request is refused or held with a clear dues message; no certificate is issued. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |
| 24 | Issue a library book, allow a fine to accrue and check the student's fee account | The library fine reaches the fee account once only; retrying does not create a duplicate. | ☐ PASS  ☐ FAIL | ________________ | Record what happened, why, next action and owner to contact. |

## Phone-width and theme checks

Perform each check for the named role at a phone-width viewport (approximately 390 CSS pixels). Repeat once in light theme and once in dark theme.

| Screen | What to do on screen | What you should see | PASS or FAIL | Evidence | If it fails |
|---|---|---|---|---|---|
| Teacher | Open timetable, attendance and notice screens on a phone-width viewport; repeat in light and dark themes. | Controls fit the viewport; text is readable; loading, empty, error and denied states are understandable. | ☐ PASS  ☐ FAIL | ________________ | Capture the screen and record the device width, theme, what happened, why, next action and owner to contact. |
| Student | Open the student portal, timetable, attendance, notices and fees on a phone-width viewport; repeat in light and dark themes. | Student sees only their own records; no horizontal overflow; theme contrast and navigation remain clear. | ☐ PASS  ☐ FAIL | ________________ | Capture the screen and record the device width, theme, what happened, why, next action and owner to contact. |
| Parent | Open the parent portal and linked-child records on a phone-width viewport; repeat in light and dark themes. | Parent sees only linked child records; child switch is clear; no horizontal overflow or theme contrast issue. | ☐ PASS  ☐ FAIL | ________________ | Capture the screen and record the device width, theme, what happened, why, next action and owner to contact. |

## Security and separation-of-duties checks

- [ ] The first Admin changes the temporary password before any other tenant workflow is available.
- [ ] The same person cannot prepare and approve the fee setup.
- [ ] The same person cannot prepare and approve the payroll run or their own pay.
- [ ] Platform staff without a tenant-granted, ticket-bound support session cannot read tenant salary data.
- [ ] A suspended tenant's users receive a plain refusal and cannot continue using tenant endpoints.
- [ ] The next student beyond the plan limit is refused.
- [ ] Tenant export requires a separate Data Protection Officer approval; the export contains only the selected tenant's data.
- [ ] A parent cannot read a different student's data by changing the student ID in the request.
- [ ] Community approval is performed by a different user from the post author.
- [ ] A transfer certificate is not issued while dues remain.
- [ ] A library fine is posted to the fee account once, not more than once.

## Evidence and cleanup

For each failed or blocked step, record: what happened, why it happened (or which dependency has not yet been run), what to do next, and who to contact. Distinguish a missing endpoint from an endpoint that exists but returns an error. If an earlier chunk's endpoint is missing, record BLOCKED and name that chunk; do not change that chunk's production code as part of C11.

The C11 automated tests intentionally retain their uniquely named throwaway tenant for review. After all screenshots and response evidence have been retained, remove the throwaway tenant, its Keycloak realm and linked test artifacts using the approved platform-owner cleanup process. Do not remove or alter any pre-existing tenant.
