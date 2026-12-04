# EDU 360 School / College Side — Problems & Improvements (Live)

## 1. Blockers Found

1. **[FIXED BY USER] Setup guide Step 7 (`Attendance location set`) & Step 9 (`First fee structure`):** Initially showed `Access unavailable` for `School Admin`. Fixed by user and verified working.
2. **[OPEN BLOCKER] Fee structures (`/finance/structures`) -> `Submit`:** Returns `canSubmit: false` (*"Fees need a second person to approve. Add your Principal or Management under Users, then come back and press Submit."*) even though `Test Principal` and `Test Management` exist (`Pending Activation`). (`025-fee-submit-canSubmit-false.png`)
3. **[OPEN BLOCKER] Timetable (`/academic/timetable`):** No UI anywhere to create Subject-Teacher allocations (`Subject and teacher` dropdown is empty, keeping `Add period` disabled), and adding a room (`Room 101`) fails with `HTTP 422`. (`026-timetable-no-subject-allocations.png`)
4. **[OPEN BLOCKER] Attendance (`/academic/attendance`):** `Save attendance` fails with `HTTP 403` (*"use Step in and write the reason"*), but there is **no Step-in button or modal** anywhere on the screen. (`028-attendance-403-no-step-in.png`)
5. **[OPEN BLOCKER] Exams (`/academic/exams`):** Creating an Exam cycle (`Test Exam 2026-12-02`) fails with `HTTP 422` (`"The requested operation violates a business rule constraint."`). (`029-exams-422-blocker.png`)

---

## 2. UI/UX & Functional Bugs Found So Far

- **Setup guide Step 1 (`Academic year`):** Opens `/university/setup/structure` (wrong screen) instead of `/university/setup/calendar-events`.
- **Setup guide Step 7 (`Attendance location set`):** Opens read-only `/staff-attendance/rules` (which logs `422` without a bell schedule) instead of `/university/setup/check-in-location`.
- **Setup guide Step 8 (`Leave policy set`):** Copy tells the School Admin to *"Contact your Admin if this screen is unavailable"*.
- **Setup guide Step 12 (`First notice`):** Still shows `To do` even after publishing `Test Notice 2026-12-02`.
- **Students (`/tenants/students`):**
  - `Institution` filter dropdown shows `"No institutions yet"`.
  - `Class / section` dropdowns across Students, Timetable, Attendance, and Class Teachers show only section letters (`A, A, A, B`) without class names (`Grade 1`, `Grade 2`, `Grade 3`).
  - Student detail page logs `403` on `/notes` and `503` on `/legal-holds`.
- **Fee structures (`/finance/structures`):** Negative amount (`-500`) shows `-₹500.00` with `"Installments must add up to the total."` instead of a negative-amount error.
- **Exams (`/academic/exams`):** Navigating via sidebar shows `"No sessions available"` until a full page reload.

---

## 3. Re-Test Results (17:40) & Additional UI/UX Bugs

- **Exams (`/academic/exams`) — Exam cycle creation FIXED (`201`):** `Test Exam 2026-12-02` created, **but** `Add a paper` is still blocked because `Subject (Required)` says `"No subjects are offered in this session yet."`, and reloading `/academic/exams` hides the created cycle.
- **Timetable (`/academic/timetable`) — Rooms FIXED (`201`), Subject teachers STILL BLOCKED:** `Room 101` saves (though it requires a full page reload to appear, and displays raw `hall`), **but** `Subject (Required)` is still empty.
- **Attendance (`/academic/attendance`) — Step-in FIXED (`200`), Save attendance STILL BLOCKED (`422`):** Step-in dialog appears and succeeds, **but** saving attendance returns `HTTP 422` (`"Request failed with status code 422"`). Also: Step-in dialog wraps `(Require / d)`, `Session kind` defaults to `College period` on a School, and `Roll / ID` abuts the Student name.
- **Fee structures (`/finance/structures`) — STILL BLOCKED:** `Submit` still returns `canSubmit: false`, contradicting the `Who handles fees?` card.

---

## 4. Re-Test Results (18:07)

- **FIXED:** `Academic structure -> Subjects -> Teach a subject in a class` works; `Timetable -> Rooms` auto-refreshes and shows `Hall`; `Timetable -> Subject teachers & Add period` work; `Exams -> Open cycle & Add a paper` work; `Attendance -> Session kind` defaults to `Full day`.
- **STILL BLOCKED — Attendance (`/academic/attendance`) `409`:** `POST /academic/attendance/sessions` creates the session with `submitted_at` already set, so the immediate `POST /academic/attendance/entries` fails with `HTTP 409` (*"Submitted attendance cannot be changed."* / *"This record has changed. Refresh it and try again."*). (`041-attendance-409-submitted.png`)
- **UI/UX Bugs Noted:**
  - `Exams`: **Your exam cycles** and **Exam timetable** display raw ISO timestamps shifted to UTC (`2026-12-09T18:30:00.000Z` for Dec 10); `Subject (Required)` lists duplicate labels (`Mathematics` x3) without grade names; `Room (optional)` defaults to `"No room yet"`.
  - `Timetable`: `Subject (Required)` lists duplicate labels (`Mathematics` x3) without grade names; `+ Add period` has an orphan half-width `Ends` field; empty grid says `"Click a + in the grid"` with no `+` buttons.
  - `Academic structure -> Rooms`: still displays lowercase `hall` (unlike Timetable).

---

## 5. Additional Screens Tested (18:25)

- **Admissions (`/admissions/cycles`) — BLOCKED:** `Program *` dropdown is empty (`programs` = `[]`), keeping `Create cycle` disabled; uses college wording (`Program *`, `quota seats`) on a School. (`045-admissions-program-empty.png`)
- **Fee invoices (`/finance/invoices`):** Lookup-only screen; no UI to create or list student fee invoices. (`046-fee-invoices-lookup-only.png`)
- **Payroll (`/university/payroll`):** Component (`HRA`) and template (`Teacher Standard`) creation work, **but** assigning salary to `Test Teacher 1` fails with `404` and **Create draft preview** fails with `422` (*"No active C2 bell schedule..."*). URL is `/university/payroll` on a School. (`048-payroll-run-422-c2.png`)
- **Library (`/library`) — BLOCKED:** Only shows fine rules/policy; no catalog or add-book UI; card titles overlap top borders; `Save fine policy` looks like plain text. (`049-library-no-catalog.png`)
- **Transport (`/transport`) — PASS:** `Test Route 1` created (`0 / 40`), **but** guardians are labeled `(Staff)` and copy leaks raw `C8` code. (`050-transport-route-added.png`)
- **Certificates & ID cards:** Templates created, **but** no certificate issuance UI exists, and ID card issuance fails with `422` (student has no linked user account / signing key < 32 chars). (`052-id-card-student-422.png`, `053-id-card-staff-422.png`)
- **Grievances & Disciplinary — PASS:** Grievance `GRV-2026-164E3A21D1` submitted, **but** receipt shows raw ISO timestamp and `(STAFF)`/`(GUARDIAN)` tags. (`054-grievance-submitted.png`)
- **Reports (`/executive-dashboard`) & Data protection (`/tenant/data-protection`) — FAIL (`422`):** Reports fails with *"The dedicated read-only edu_report connection is not configured"*; Data protection fails with *"The requested operation violates a business rule constraint."* (`055-reports-422.png`, `056-data-protection-422.png`)

---

## 6. Remaining School Admin Screens & UI/UX Issues (18:30)

- **Roles & permissions (`/university/roles`):** Shows `UNIVERSITY` / `COLLEGE` roles (e.g., `Vice Chancellor`) and raw uppercase codes (`SCHOOL`, `TENANT`, `ACTIVE`) on a School tenant. (`057-roles-permissions.png`)
- **Year-end promotion (`/academic/year-end`) & Weekly off (`/university/setup/weekly-off`):** Do not auto-select/auto-load when there is only 1 school. (`058-year-end-promotion.png`, `059-weekly-off.png`)
- **Student login (`/university/setup/student-login`) & Term lock (`/university/setup/term-lock`):** Primary action buttons (`Save`, `Lock term`) are enabled before required dropdowns are selected. (`060-student-login.png`, `061-term-lock.png`)
- **Support (`/support`):** `Submit ticket` is enabled when empty; `Institution` helper text says `"Leave blank"` on a `<select>` that cannot be blank; raw `NEW` status. (`062-support-ticket-created.png`)
- **My space (`My check-in`, `Self-service`, `My payslips`):** Show red `404` error boxes (`Staff profile not found` / `Something went wrong`) for an admin without a linked staff profile instead of a clean informational message; use college wording (`on campus`, `Campus Notices`) and expose `NOTICE_BULLETIN` on a School. (`063-my-checkin.png` to `065-my-payslips.png`)
- **Top Breadcrumb (All School Admin screens):** Every screen shows `EDU 360 / School admin` instead of the current page name.
