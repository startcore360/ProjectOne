# Standalone college: hierarchy, fallbacks and approvals

Applies only to tenants with `platform.tenant.tenant_type = 'STANDALONE_COLLEGE'` (decision TPA-23). Schools and university colleges are not changed.

This page records the decision. Check the code to see what is built.

## Who sits where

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

## Who approves what

"Else" means: use the next one only when the post before it is missing or is the requester.

### Money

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

### Records

One step only: Principal, else Management, else GBA.

| Item |
|---|
| Guardian change |
| Promotion |
| Certificate request, record correction |
| Bulk attendance upload |
| Withdraw a published result |

The exam timetable is the one exception: **Vice Principal (College), else Principal**.

### Attendance and leave (unchanged)

| Item | Chain |
|---|---|
| Attendance correction | Faculty requests → HOD |
| Faculty leave | Faculty → HOD → Principal |
| Non-teaching staff leave | Staff → HR Manager → Principal |
| Principal's own leave | Management, else GBA |

Other leave chains and the marks and results chain stay as in D1 §7.1.

## Rules for every item

1. Nobody approves their own request.
2. One person never decides two steps.
3. A rejection needs a reason and ends the request. Submit it again.

## If a post is missing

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

## How this differs from the standalone school (TPA-16)

| Topic | Standalone school | Standalone college |
|---|---|---|
| Top posts | School Admin, School Principal | College Admin (owner), Principal (College) |
| Department level | No HOD | HOD, with faculty and mentors |
| HR and payroll | School Accountant does payroll; no HR step | HR Manager verifies payroll and salary; Payroll Officer generates |
| Records approver | Vice Principal, else Principal | Principal, else Management, else GBA |
| Exam timetable | Vice Principal, else Principal | Same |
| Attendance correction | Vice Principal, else Principal | HOD |
| Staff leave | School chain | Faculty through HOD; non-teaching through HR Manager |

## How this differs from D1 §7.1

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
