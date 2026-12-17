# Standalone school: hierarchy, fallbacks and approvals

Applies only to tenants with `platform.tenant.tenant_type = 'STANDALONE_SCHOOL'` (decision TPA-16). Colleges, universities and university-group schools are not changed.

## Ladder
Governing Body Approver (backup to Management) → Management → School Admin and Principal → Vice Principal, School Accountant → Class / Subject Teacher, Librarian, IT Support, Office / Admin Manager → Office Staff → Lab Assistant, Transport / Hostel / Security → Parent, Student.

## If a post is missing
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

## Who approves what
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
