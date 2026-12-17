# EDU 360 School / College Side — Coverage Table

| Role | Screen / Tab | Status | Notes |
| :--- | :--- | :--- | :--- |
| School Admin | Overview (`/dashboard`) & Setup guide | Used in depth | Step 7 & Step 9 blocked (`Access unavailable`) |
| School Admin | Check-in location (`/university/setup/check-in-location`) | Used in depth | Saved GPS & timezone |
| School Admin | Calendar & events (`/university/setup/calendar-events`) | Used in depth | Created 2 sessions, tested edge cases |
| School Admin | Classes & structure (`/university/setup/structure`) | Used in depth | Created 3 classes, 4 sections, 6 subjects |
| School Admin | Leave policy (`/university/institutions/.../leave-policy`) | Used in depth | Created `CASUAL_LEAVE` |
| School Admin | Fee structures (`/finance/structures`) | Opened | Accessible after fix |
| School Admin | Staff (`/university/staff`) & Users (`/university/users`) | Used in depth | Created 5 users, set categories |
| School Admin | Institutions (`/university/institutions`) | Used in depth | Assigned Principal's leave approver |
| School Admin | Fee structures (`/finance/structures`) | Used in depth | Drafts created; **Submit** blocked (`503`) |
| School Admin | Students (`/tenants/students`) | Used in depth | Created 15 students + 10 guardians |
| School Admin | Class teachers (`/university/setup/class-teacher`) | Used in depth | Assigned `Test Teacher 2` to `Grade 1 - A` |
| School Admin | Timetable (`/academic/timetable`) | Used in depth | Blocked: no Subject-Teacher allocation UI; Rooms `422` |
| School Admin | Notices (`/notices`) | Used in depth | Published `Test Notice 2026-12-02` |
| School Admin | Attendance (`/academic/attendance`) | Used in depth | Blocked: `403` (missing Step-in UI) |
| School Admin | Exams (`/academic/exams`) | Used in depth | Blocked: `422` on Exam cycle creation |
| School Admin | Admissions (`/admissions/cycles`) | Used in depth | Blocked: `Program *` empty |
| School Admin | Fee invoices (`/finance/invoices`) | Used in depth | Lookup-only; no create/list UI |
| School Admin | Payroll (`/university/payroll`) | Used in depth | Components/templates work; assign `404`, run `422` |
| School Admin | Library (`/library`) | Used in depth | Blocked: no catalog/add-book UI |
| School Admin | Transport (`/transport`) | Used in depth | Created `Test Route 1` |
| School Admin | Certificates & ID cards | Used in depth | Templates work; issuance blocked (`422`) |
| School Admin | Grievances & Disciplinary | Used in depth | Submitted `GRV-2026-164E3A21D1` |
| School Admin | Reports (`/executive-dashboard`) & Data protection | Opened | Both fail with `HTTP 422` |
| School Admin | Roles & permissions (`/university/roles`) | Used in depth | Shows `UNIVERSITY` roles on School |
| School Admin | Year-end promotion (`/academic/year-end`) | Used in depth | Works; doesn't auto-select single school |
| School Admin | Weekly off (`/university/setup/weekly-off`) | Used in depth | Works; doesn't auto-load single school |
| School Admin | Student login (`/university/setup/student-login`) | Used in depth | Works; `Save` enabled before selecting class |
| School Admin | Term lock (`/university/setup/term-lock`) | Used in depth | Works; `Lock term` enabled before selecting session |
| School Admin | Support (`/support`) | Used in depth | Created `SUP-2026-88345` |
| School Admin | My check-in, Self-service, My payslips, My sessions | Used in depth | `My sessions` works; others show `404` for unlinked admin |
