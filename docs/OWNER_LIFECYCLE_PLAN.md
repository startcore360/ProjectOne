# Owner Lifecycle Plan: from "school created" to "school running" (school and college)

**Audience:** developer agents building the work, and the reviewer (Claude) who validates each chunk afterwards.
**Branch:** `sprint-3-development` only, on GitHub `startcore360/ProjectOne`. SQL numbers are reserved per chunk (see the table below; 76 is the latest in `sql/`).
**Rule for every chunk:** follow CLAUDE.md (read the spec summary first, analyse the code, keep `GlobalExceptionHandler` conventions, no second migration tool, every visible screen follows the design system and states loading / empty / error / denied / success).
**Rule for every message a user can read:** say **what happened, why, what to do next, and who to contact** (the Admin, or EDU 360 support from the Support page). No raw codes, no IDs, no stack traces.
**Words:** the "owner" is not a new role. It means the existing top post: School Admin (school), College Admin (college), University Admin (university), and Management above the Principal (TPA-01 to TPA-06).

## HOW EVERY AGENT MUST WORK (read this first, it applies to all chunks)

**Repository:** `https://github.com/startcore360/ProjectOne`
**Branch:** `sprint-3-development`. **This is the only branch you may use.**
You have GitHub access but **no local copy of anyone else's work**. You work independently, and several other agents are pushing to the **same branch at the same time**. The rules below exist so nobody loses anyone's work.

### Branch rules (never break these)
1. Work **only** on `sprint-3-development`. **Do not create, switch to, push to, merge, rebase onto, delete or change any other branch.** No feature branches, no pull requests to other branches, no tags.
2. **Before you start**, and **before every push**, check the branch is current: `git fetch origin`, then `git pull --rebase origin sprint-3-development`. Look at `git log origin/sprint-3-development --oneline -20` to see what others added. If git cannot reach GitHub, use the GitHub connector instead: read the current file on the branch right before you change it, and commit and push your change directly to sprint-3-development through the connector. Never overwrite a newer version of a file with an old copy.
3. If the rebase conflicts: **stop and resolve it by keeping both sides' intent.** Never delete another agent's code to make a conflict go away. If you cannot tell whose code is right, leave the other agent's code as it is and add yours beside it.
4. **Never** `git push --force`, `--force-with-lease`, `git reset --hard origin/...` on pushed work, `git rebase -i`, or rewrite history. If a push is rejected, fetch, rebase, re-run your tests, and push again.
5. Commit **small and often** (one logical step per commit, clear message). Push after each finished step so others see your work early.
6. **You cannot run or test anything. You only write code.** So before every push, re-read your own diff line by line as a compiler would: imports, types, method names that really exist on the branch (open the file and check), SQL syntax, matching parentheses, no unused or missing files. Never guess an API or a column name: open the file and read it. After a rebase, re-read the files others changed that you also touch. A broken build blocks every other agent, so be strict.
7. Do not edit files that belong to another chunk, except for the small, additive hooks listed in your chunk. If you must touch a shared file (`Routes.tsx`, `tenantRouteActions.ts`, `SecurityConfig`, `ref data`, `PermissionEvaluatorService`), change only your lines and keep the edit small, because others edit the same file.
8. Do not reformat files you did not need to change. No mass renames. No dependency upgrades.

### Before you write any code
1. Read `CLAUDE.md` in the repo root. It is the rulebook. Follow it, including the UI/UX standard and the "analyse code and documents before you build" workflow.
2. Read `docs/V4.0_SPEC_SUMMARY.md`, `docs/GOVERNANCE_DECISION_LOG.md` (decisions TPA-01 to TPA-07) and `docs/OWNER_LIFECYCLE_PLAN.md` (this file).
3. **Check what already exists on the branch** for your chunk (the code may have changed since this plan was written) and write down what you found at the top of your progress file.
4. Check the **Dependency** line of your chunk. If the chunk you depend on is not marked DONE in `docs/agent-progress/`, build only the parts that do not need it, or wait.

### Shared-branch safety: database migrations
All agents share one `sql/` folder, so numbers must not collide. **Use only the numbers reserved for your chunk.** Each migration needs its rollback (`NNr_...`) and test (`NNt_...`) file, as the existing files do. Never renumber or edit a migration that is already on the branch; add a new one.

| Chunk | Reserved SQL numbers |
|---|---|
| C1 credentials and email | 77, 78 |
| C2 structure and bell schedule | 79, 80 |
| C3 student onboarding | 81, 82 |
| C4 staff onboarding | 83, 84 |
| C5 leave policy | 85, 86 |
| C6 salary and payroll | 87, 88, 89 |
| C7 timetable generator | 90, 91, 92 |
| C8 fees | 93, 94 |
| C9 dashboards | 95 |
| C11 lifecycle tests | 96 |
| C12 hardening | 97, 98 |
| C13 staff attendance | 99, 100 |
| C14 verify daily modules | 101, 102 |
| C15 admissions and year-end | 103, 104, 105 |
| C16 campus services | 106, 107 |
| C17 role portals | 108 |
| C18 community and events | 109, 110 |

If you need more numbers, ask the product owner. Do not take someone else's.

### Progress file (so the others and the reviewer can see you)
Create and keep updating **only your own file**: `docs/agent-progress/C<number>.md`. Put in it: status (NOT STARTED, IN PROGRESS, **CODE COMPLETE - NOT TESTED**), what you found, what you built (file list), the tests you wrote (names only), your self-review notes, open questions, and anything the next chunk must know. Do not edit another chunk's file. Agents never mark a chunk DONE: **only the reviewer marks DONE after running the real tests.**

### Quality bar (the reviewer will check these)
**You write tests, but you do not run them.** Write them carefully for the reviewer to run (`./mvnw clean verify`, `npm test`, `npm run lint`, `npm run build`, and the `*IT` tests when tenant routing, RLS or login change). Every message a person can read says what happened, why, what to do and who to contact. Works for **school and college**. Screens use the design system only and handle loading, empty, error, denied and success. Do not log or store passwords. Tenant data stays isolated.

### Prompt to paste to each agent (replace the chunk)
```
You are a senior full-stack developer (Java 21 / Spring Boot, React 19 / TypeScript, PostgreSQL).
Repository: https://github.com/startcore360/ProjectOne  Branch: sprint-3-development ONLY.
Do not create or touch any other branch. Other agents push to this same branch at the same time:
before EVERY push re-read the latest version of each file you change from sprint-3-development (use git fetch and pull --rebase if git works; if git cannot reach GitHub, read the files through the GitHub connector and push through the connector),
never force-push, never rewrite history, never delete other people's work to fix a conflict.
You cannot run builds or tests. You only write code (and tests) very carefully, and re-read your diff before every push.
First read CLAUDE.md, then docs/OWNER_LIFECYCLE_PLAN.md ("HOW EVERY AGENT MUST WORK" and your chunk), then
docs/GOVERNANCE_DECISION_LOG.md. Your chunk is: C<NUMBER>. Use only your reserved SQL numbers.
Keep docs/agent-progress/C<NUMBER>.md up to date. Report back with the files you changed, the tests you wrote, and your self-review notes.
```

### Important note for the product owner about what the agents can see
The agents see **only what is pushed to `sprint-3-development` on GitHub**. These local, uncommitted changes (made before this plan) are not there until you commit and push them. Chunks C1, C3, C4 and C8 build on them, so push them first or tell the agents to ignore them:
- Student and guardian file import (`imports/StudentImportResolver`, `UserBulkUploadService`, `UserBulkImportRowService`, `StudentCreateRequest`, `StudentCreationService`, `StudentImportModal`, `StudentDirectoryPage`).
- Dashboard totals and setup guide (`OwnerSummaryService`, `DashboardSummaryController`, `RoleWorkspace`, `SetupGuideCard`).
- Owner fee authority, handover and step-in (`PermissionEvaluatorService`, `TenantHandoverService`, `TenantHandoverController`, `FeeHandoverPanel`).

---

## 0. Where we are (verified in code, 2026-11-29)

| Done | Not done |
|---|---|
| Tenant creation makes the first Admin and the one institution for a standalone school or college | No end-to-end run from platform owner to a working school has been executed |
| Admin can do fee actions, hand over, step in, take back (backend + Fees page panel) | Fee setup screen asks for raw IDs and JSON; no way to create a fee policy |
| Student + guardian CSV (names, not IDs), admission number optional | Passwords from bulk import are thrown away; no PDF, no email |
| Dashboard totals and setup guide (single-institution roles only) | University dashboard, college wording, per-college numbers |
| Timetable grid with database clash protection (`timetable_slot`) | No bell schedule, no weekly subject requirement, no teacher availability, no auto-draft |
| Leave tables (`leave_type`, `leave_balance`, `leave_request`) and backend | No leave screens (frontend 0%), no yearly/monthly entitlement rules |
| Staff profile, documents, service record tables | No payroll or salary tables at all; no onboarding checklist |

## 1. Decisions already made by the product owner (do not re-ask)

1. **Bulk creation sends no email.** It produces a **PDF sign-in sheet** that the Admin can share. Nothing is stored after it is shown once.
2. **Single creation sends an email**, behind a mail port. The real provider is integrated later; build everything else now.
3. **Take the best real-world decision** when the spec is silent, and record it in `docs/GOVERNANCE_DECISION_LOG.md`.
4. Everything must work for **school and college**. University follows after, using the same parts.

## 2. Decision on salary visibility (answered 2026-11-29, TPA-07)
**Answered by the product owner: the owner posts handle salaries and payroll now, and can hand them over later** (recorded as TPA-07 in `docs/GOVERNANCE_DECISION_LOG.md`). This replaces Decision D for owner posts. Safety rules stay: nobody approves a run they prepared or their own pay, every view of an individual salary is audited, staff see only their own payslip, platform staff never see it. Chunk C6 is no longer blocked.
---

## 3. Chunks (do them in this order; each chunk is shippable alone)

### C0. Make the base trustworthy (small, do first)
- Fix the backend compile error recorded in `PHASE1_PROGRESS_CHECKLIST.md` §0 if it still exists.
- Stop the flaky frontend tests (they time out under full-suite load: `RootEntry`, `InstitutionSetupPages`, `LandingPage`, `AppLayout`). Raise timeouts or fix slow setup.
- Complete `docker/PRODUCTION_TENANT_ROUTING.txt` items that block login on a real domain.
- **Done when (reviewer runs it):** `./mvnw clean verify` and `npm test` are green three times in a row.

### C1. Credentials: sign-in sheet PDF (bulk) and email (single)
**Why:** today bulk import creates accounts whose temporary passwords nobody sees.
- **Backend:**
  - `ImportRowService` returns the created user's name, sign-in name and temporary password for each row. Keep them **in memory for the one response only**; never store the password, never log it.
  - `POST .../imports/{jobId}/sign-in-sheet` returns a **PDF** (one row per person: name, role or class, sign-in name, temporary password, "change at first login"). The endpoint works **once per import job**; a second call says "This sheet was already downloaded. Reset passwords from Users if you lost it."
  - New `NotificationEmailPort` (interface) with an `OutboxEmailAdapter` that writes to a new table `app.email_outbox(status, to, template, payload_json, attempts, last_error)` and a worker that sends through a pluggable `EmailSender`. Default `NoopEmailSender` marks mail as `NOT_CONFIGURED`.
  - Templates: `WELCOME_NEW_USER` (single create), `PASSWORD_RESET`. Plain text and HTML, tenant name and logo, **no password in the mail body if the policy forbids it**; default: the mail carries a one-time link, not the password. If no provider is configured, the screen shows the password once, exactly like today.
  - A student has no email. Their sheet row shows the admission number as the sign-in name.
- **Frontend:** after a bulk import the result screen shows a **Download sign-in sheet (PDF)** button and a **Share** button (browser share sheet where available, else download). One-time warning: "This is shown once. Keep it private."
- **Friendly errors:** "Email is not set up yet. The person was created. Give them the password shown here, or ask EDU 360 support to switch email on."
- **Tests:** PDF contains every imported person and no one else; second download is refused; no password in logs (add a test that scans captured log output); outbox retry; tenant isolation.

### C2. Institution structure and the missing bell schedule
- **School:** academic year, **grades/classes** (Nursery to 12), **sections**, **subjects per class** (compulsory, optional, language), rooms/labs.
- **College:** departments, programs, program years, **semesters**, sections/batches, courses per semester.
- **New:** `app.period_structure` (name, applies to class/program, working days) and `app.period_slot` (period number, start, end, `is_break`, break label). One structure per class group so primary and senior school can differ. Provide default templates ("8 periods, 40 minutes, lunch after 4") the Admin can accept in one click.
- **New:** `app.room` (name, kind: classroom, lab, ground, capacity).
- **Screens:** one guided "Structure" page for school and one for college, with copy-from-last-year. Labels follow the tenant type.
- **Done when:** a new school can define 12 classes with sections and subjects in under 10 minutes without typing an ID.

### C3. Student onboarding v2 (school and college)
- **File columns by type.**
  - School: `studentName, className, sectionName, dateOfBirth, gender, admissionDate, rollNumber, admissionNumber, guardian1..., guardian2..., bloodGroup, category/quota, transportRoute, previousSchool`.
  - College: `studentName, programName, yearOrSemester, sectionName, dateOfBirth, gender, admissionDate, rollNumber, admissionNumber, guardian..., category/quota, previousInstitution`.
  - Resolver: match by name, never guess, explain in plain words (extend `StudentImportResolver`).
- **What a real school collects** (store only what is needed; mark sensitive fields; honour DPDP): legal name, date of birth, gender, photo, address, guardian names + relation + mobile + email + occupation, emergency contact, blood group and allergies (sensitive), previous school and transfer certificate, birth certificate, category/quota proof, Aadhaar **last 4 only**, vaccination or medical note, transport and hostel needs, siblings in the school, languages. Colleges add: previous marks and board, entrance rank, scholarship, hostel, mentor.
- **Document checklist per student:** required vs optional documents, "pending" shown on the student card and on the Admin dashboard.
- **Login rule (already in code):** school follows the class switch (off by default); college logs in by default. Show this plainly on the import screen and on **Setup > Student login**.
- **Done when:** a 500-row file imports, siblings share one guardian, the sign-in sheet downloads, and a bad row never blocks good rows.

### C4. Staff onboarding (new joiners and bulk)
- **Bulk file:** `fullName, email, mobile, role, department/subjects taught, classes, joiningDate, employmentType, qualification, experienceYears, salaryGrade(optional)`; creates account, staff profile, role assignment, subject allocation in one transaction per row. Uses C1 for credentials.
- **Onboarding checklist per new staff member** (status on the staff page and dashboard): documents (ID proof, qualifications, experience letters, police verification where the school needs it, bank details, photo), contract/offer accepted, role and class assignment, leave entitlement set (C5), salary structure assigned (C6), orientation done. Each item has an owner (Admin, HR, the staff member) and a due date. `STAFF_DOCUMENT_VERIFY` already exists; use it.
- **Assignments:** assign a Principal (one per institution), HODs (college), class teachers, subject teachers, other staff (accountant, librarian, office, transport). Setup screens exist for some; give one guided "People" page that shows **who is missing** (no Principal, class without class teacher, subject without teacher).
- **Done when:** a file of 40 teachers becomes 40 working logins with roles, subjects and an onboarding checklist, and the Admin sees exactly what is still missing.

### C5. Leave policy and leave screens
- **Policy (per institution, per staff category):** for each leave type (casual, sick, earned, maternity, paternity, comp-off, loss of pay): **days per year** or **days per month** (accrual), start of leave year, carry-forward limit, encashment yes/no, can go negative yes/no, needs document after N days, half-day allowed, weekends/holidays counted or not.
- **Credit engine:** a scheduled job credits monthly accrual and yearly entitlement into `app.leave_balance`, idempotent per period, with an audit row. Pro-rata for a mid-year joiner. Year-end carry-forward run with a preview.
- **Screens (frontend is 0% today):** staff apply and see balance; approver inbox (chain already in backend); calendar of who is away; Admin policy page with plain-language previews ("A new teacher gets 12 casual days a year, 1 per month"). Student leave stays in its own module.
- **Link to timetable:** an approved leave marks the teacher unavailable and raises "substitute needed" for affected periods (`SUBSTITUTE_ASSIGN` exists).
- **Link to payroll:** unpaid leave days feed the salary run (C6).
- **Done when:** the Admin sets a policy once, every teacher's balance appears correctly, and applying and approving a leave works for school and college.

### C6. Salary and payroll (owner handles it now; hand over later, TPA-07)
- **Tables (new):** `salary_component` (basic, HRA, allowances, deductions, PF/ESI/TDS as configurable), `salary_structure` (grade), `staff_salary_assignment` (effective dates, never edited, only superseded), `payroll_run` (month, status DRAFT, REVIEWED, APPROVED, PAID, LOCKED), `payroll_line` (per staff), `payslip` (generated PDF reference).
- **Run logic:** working days from the calendar, minus loss-of-pay days from C5, plus/minus adjustments, compute components, statutory deductions as configurable rules (do not hard-code rates), produce a draft run. A different person approves (no self-approval). Locked month cannot change without an unlock request (same pattern as `financial_period_lock`).
- **Outputs:** payslip PDF per staff (staff see only their own), bank transfer file (generic CSV), statutory summary, register. The owner sees individual salaries (every view audited). Add a **hand over to Payroll Officer / Accountant** option with step-in and take-back, exactly like fees (reuse `TenantHandoverService`, add a `payroll` group). Remove `SALARY_INDIVIDUAL_VIEW` and `PAYROLL_APPROVE_TOTALS` from the locked list for owner posts only; keep the preparer-cannot-approve rule and a second approver (Principal or Management).
- **Done when:** a month can be drafted, reviewed, approved and payslips downloaded, with an audit trail and tests for rounding and mid-month joiners.

### C7. Automatic timetable draft (the big one)
**Goal:** the Admin tells the system what each class needs and who can teach it, answers "what are the class timings", and gets a **draft** that can be adjusted. Nothing goes live until published.

**Inputs (guided screens, no IDs):**
1. Period structure from C2 (days, periods, breaks).
2. **Weekly requirement** per class and subject: `periods_per_week` (for example Maths 9), optional `max_per_day`, `needs_double_period` (labs), `preferred_part_of_day` (hard subjects in the morning).
3. **Teacher for each class and subject** (the Admin says "Class 8-A Maths: Mr. Rao; 8-B Maths: Ms. Iyer").
4. **Teacher limits:** days/periods unavailable, `max_periods_per_day`, `max_periods_per_week`, part-time days. Pulled automatically from approved leave for the dates in question.
5. Rooms for labs and shared spaces, optional.
6. Fixed slots the Admin pins ("Assembly Monday period 1", "Sports Friday last two periods").

**Feasibility check before solving (must be friendly):** for every teacher and every subject, compare needed periods with available periods. Example message: "Maths for 8-A, 8-B and 8-C needs 27 periods a week. Mr. Rao and Ms. Iyer can give at most 24 (their free periods). Add a Maths teacher, reduce Maths periods by 3, or free up 3 more periods." Never fail silently.

**Rules.** Hard (never broken): a teacher is in one place at a time; a section has one subject at a time; a room has one class at a time; teacher unavailable slots and approved leave; `max_per_day` / weekly limits; pinned slots; double periods stay together and do not cross a break. Soft (scored, minimised): spread a subject over different days, no same subject twice a day unless needed, hard subjects early, avoid teacher gaps, balanced load across days, avoid a teacher's first/last period every day.

**Algorithm (deterministic, explainable):**
1. Build slots and demand. Order demands by **most constrained first** (fewest legal slots, labs, pinned).
2. Place with constraint propagation and **backtracking with a time limit** (default 20 s); then improve with **local search** (swap two slots when the total soft score drops). Use a fixed random seed so the same input gives the same draft; allow "try another version".
3. Output: the draft (rows in `timetable_slot` with `status = DRAFT`), a **score**, and an **unplaced list with plain reasons** ("8-B Maths period 9: no teacher free").
4. Re-run for **one class or one teacher** without moving the rest ("keep everything else").

**Adjustments:** drag and drop (or a "swap with" dialog) between two periods; the screen shows live conflicts in red with the reason, and a **teacher availability panel** ("who is free in this period and teaches this subject"). Substitute suggestions use the same free-teacher query. Publishing runs the full check again and then the existing database exclusion constraints protect against double booking. Published versions supersede the old one (existing `supersedes_slot_id`).

**New tables:** `subject_weekly_requirement`, `teacher_availability` (and limits), `timetable_generation_run` (inputs hash, seed, score, status, report), `timetable_pin`.
**Screens:** Setup wizard (timings → needs → teachers → limits → pins), Generate, Review/adjust grid (class view, teacher view, room view), Publish. Print/PDF of class and teacher timetables.
**Tests:** unit tests for feasibility and solver using fixtures (3 classes × 9 Maths with 2 teachers must report "not enough"; with 3 teachers must succeed); property test that every generated draft has zero hard conflicts; performance test for 40 sections × 40 teachers within the time limit; determinism test; college variant (course offerings by semester, labs, electives).
**Done when:** a school with 24 sections and 45 teachers gets a conflict-free draft in under a minute, the Admin can swap periods with clear warnings, and publishing never double-books anyone.

### C8. Fees, end to end (blocker found)
- **Backend:** create/list **fee policy**, **fee heads**, **structures by name**, **installments as rows** (not JSON). Endpoints accept names or picker IDs from lists.
- **Frontend:** replace the typed-ID Fee structure page with a guided flow: choose class (school) or program year (college) from lists; add heads with amounts; add installments in a small table with due dates; "Preview what a student in this class pays".
- **Approval:** a new school with only the Admin cannot approve its own structure (no self-approval, TPA-04). Detect it and say: "Fees need a second person to approve. Add your Principal or Management under Users, then press Submit." Offer a one-click link.
- **After approval:** assign structures to students on admission; raise first invoices; receipts; late fee rules; concessions; reminders (message port, no provider yet); daily collection report.
- **Done when:** a non-technical Admin sets up fees for all classes without seeing a UUID, and the Accountant can take over using the existing handover panel.

### C9. Dashboards and setup guide for every institution type
- **School and college admin:** done for totals and money; make the guide wording follow the tenant type; add pending admissions, documents pending, leave today, absentees, fee due today.
- **Principal / Management:** attendance today, results pending approval, fee overdue, staff on leave, approvals waiting.
- **University admin:** per-college figures. Needs real institution IDs in the database session (Foundation Item 7 in CLAUDE.md); do not show tenant-wide totals as if they were per college.
- **Teacher and student/parent dashboards:** today's timetable, homework, attendance, fees due.

### C10. UI clarity pass ("I cannot tell the screens apart")
- Use `UI_CONSISTENCY_AUDIT.md` as the starting list. Group the menu by task (**Setup, Daily work, People, Money, Reports**), not by module. Same page layout everywhere: title, one-line purpose, primary action top right, filters, table, empty state with one next step.
- Replace Tailwind one-off pages (for example Fee structure, Fee payment) with design-system components; one button style per importance level; consistent status badges.
- Labels follow the tenant type (School: Class/Section/Teacher; College: Program/Semester/Faculty). No "University" words for a school.
- Check light and dark theme, laptop height (no needless scrolling), focus and disabled states. Add visual tests for the ten most-used screens.

### C11. Platform owner to working school: lifecycle run and tests
Write one automated end-to-end script (and a manual checklist) that runs: platform owner creates a school tenant → activates it (invoice paid) → first Admin logs in and changes the password → setup guide → structure → staff import + sheet → student import + sheet → leave policy → salary structure → timetable draft and publish → fee setup with second approver → first attendance → first invoice and payment → first notice. Also: suspend, renew, plan limits reached, tenant export. Runs against the local stack (`dev-up.ps1`) and the `*IT` tests. Every step records pass/fail with the screenshot or response.

### C12. Production readiness
Backups and restore test, rate limits, audit review, DPDP checks on student and staff data, secrets, monitoring, load test for the import and the timetable solver, accessibility check, runbook ("what to do when it breaks, who to call"), and the wildcard-domain routing work from C0.

### C13. Teacher and staff attendance (school and college)
**Found on the branch:** backend only: `attendance/staffcheckin/` (check-in with GPS and photo liveness, location config, approval inbox, expiry job, `76_v41_staff_attendance_checkin.sql`). **No screens at all**, and it is not linked to leave or payroll.
- **Screens:** (1) staff **Check in / Check out** page for phone and laptop (shows the school location rule, retries, plain errors such as "You are outside the school area. Move closer, or ask your Principal to approve a manual check-in."); (2) **Today's staff register** for the Admin and Principal (present, late, on leave, absent, not yet in; filter by department or class teachers); (3) **Approval inbox** for manual or failed check-ins; (4) **Monthly staff attendance report** with export.
- **Rules (configurable per institution, school and college):** shift or working hours (from the bell schedule in C2), grace minutes, late mark after N minutes, half-day rule, minimum hours for a full day, Saturday/alternate working days, holidays from the academic calendar. Reuse the existing location and liveness code; keep the verification pluggable (`AttendanceVerifier` port: GPS+photo now, QR, biometric device or face match later, no provider chosen yet).
- **Links (must be built, not left open):** approved leave (C5) shows as "On leave" and is never "Absent"; an absent day without leave becomes **loss of pay** in payroll (C6); a teacher marked absent raises **substitute needed** for their periods in the timetable (C7); late and absent counts show on the Principal dashboard (C9).
- **Corrections:** a staff member asks for a correction with a reason; the Principal approves; the original record is kept (append-only), never edited. No one approves their own correction.
- **Both institution types:** school staff use the school day; college faculty can have period-wise duty, and lecture-based attendance can be derived from the timetable later (leave this as a port, do not build it now).
- **Done when:** a teacher can check in from a phone, the Principal sees today's register, leave and absence flow into the leave balance and payroll preview, and a month report matches the daily records.

### C14. Finish and verify the partly-built daily modules
**Why:** the checklist shows these as present but only "presence-checked": student attendance (~95%), assignments and homework (~79%), exams (~75%), results and report cards (~75%), student notes (~55%), data and records (~80%). Each agent must **run the real flow, fix what breaks, and fill the gaps**:
- **Student attendance:** daily and period-wise, school and college variants, bulk upload, correction approval, medical exemption, parent notification hook (message port, no provider), attendance percentage and shortage list.
- **Exams and results:** exam schedule, hall tickets, marks entry by teacher with moderation, grading scales (school grades, college SGPA/CGPA), result publish with the publish gate, report card PDF for school and marksheet for college, withdraw and re-publish.
- **Assignments and homework:** create, submit, evaluate, compliance report.
- **Student notes and records:** the missing codes noted in the checklist (`NOTE_*`, `RECORD_CORRECTION_APPLY`).
- **Done when:** each module has an automated end-to-end test that a teacher, an Admin and a student or parent can complete, and the checklist rows are re-measured by running code, not by grepping action codes.

### C15. Admissions, promotion and year-end (the real-life year cycle)
- **Admissions (school and college):** enquiry, application form, documents, scrutiny, merit list or first-come rule, quota seats, fee at admission, offer, **conversion to a student with admission number** (this is the normal way students arrive; the CSV import is for existing students).
- **Year-end:** result-based **promotion**, detention, transfer certificate, **new academic year roll-over** (copy structure, subjects, fee structures, timetable pattern; move sections; carry dues). Alumni status for passed-out students. Preview before apply, with undo window.
- **Done when:** a school can admit 100 new students, finish the year, and open the next year with promoted students in the right sections.

### C16. Communication and campus services (verify and complete)
Notices and circulars, parent and staff messaging (provider port only), library (catalog, issue, return, fines), transport (routes, stops, vehicle, student allocation), ID cards, certificates (bonafide, transfer) with no-dues check, grievances and discipline. These exist in code (T9, T10). Each agent **runs the flow and closes the gaps**, with school and college variants. **Hostel** has an action code but no module: build room allocation, mess and fee link only if the product owner confirms (see §3b).

### C17. Role portals: Teacher, Student, Parent, Principal
Each role needs one "today" screen that is simple and fast: **Teacher** (today's timetable, attendance to mark, homework to check, marks due, leave balance, my check-in), **Student** (timetable, homework, attendance, results, fees due, notices), **Parent** (children switcher, fees, attendance, results, notices, leave for the child), **Principal** (today's attendance, approvals, absences, results pending, fee overdue). Use C9 numbers and C13 data.

### C18. Community feed and events (school and college)
**Found:** 0% in both backend and frontend (confirmed absent in `PHASE1_PROGRESS_CHECKLIST.md`). Action codes already exist in `ref.action_catalog`: `COMMUNITY_POST_DIRECT`, `COMMUNITY_POST_SUBMIT`, `COMMUNITY_POST_APPROVE`, `COMMUNITY_LIKE_COMMENT`, `COMMUNITY_COMMENT_HIDE`, `EVENT_PROPOSE`, `EVENT_APPROVE`, `EVENT_RSVP`. D5 lists the paths under "Community/events: community-posts (+publication/submission/likes/comments), comment hide, events". Read D1, D3, D5, D7 for the exact rules before building, and the TPA table in `docs/TOP_POST_AUTHORITY_RULES.md`.
- **Community feed:** staff, students (college) and parents see a feed of posts (text, photo, file). **Two ways to post:** people allowed to publish post directly; others **submit for approval** and a Principal or Admin approves or rejects with a reason. Like and comment; a moderator can **hide** a comment (kept, not deleted). Report a post. Pin an important post. Audience control: whole institution, one class or section, one department or program, staff only, parents only.
- **Events:** propose an event (title, date and time, place, audience, capacity, optional fee or form), approval chain, publish to the **academic calendar**, **RSVP** with seat limit and waiting list, reminders (message port, no provider), attendance at the event, photo gallery after the event. Typical school events: annual day, sports day, PTM, field trip. College: fest, seminar, placement drive, guest lecture.
- **Fixed rules from the spec:** school students have **no community access** and `COMMUNITY_LIKE_COMMENT` is **locked for everyone** to the stated audiences (see the TPA table row). Do not give school students a login to the feed; parents see the school feed read-and-comment only if the spec allows it. Nobody approves their own post or event.
- **Safety:** profanity and abuse report flow, moderation log, files go through the existing file scanner, no personal data of minors in public text, DPDP consent for photos of children (consent flag per student; do not show a child's photo without it).
- **Both institution types:** wording and audience options follow the tenant type (Class/Section vs Program/Semester).
- **Screens:** Feed, Post composer, Moderation queue, Events list and calendar, Event detail with RSVP, Propose event, Event approvals in the existing approval inbox.
- **Tests:** permission matrix per role, approval flow, hidden comment stays in the database, audience filters never leak across classes or institutions, school-student denial, event capacity and waiting list, calendar link.
- **Dependencies:** C2 (structure for audience), C9 (dashboard widget "upcoming events"), the existing approval engine.
- **Done when:** a Principal can approve a teacher's post and an event, parents see only what they should, and the event appears on the calendar with RSVP counts.

## 3b. What is still NOT in this plan (ask the product owner before building)
Policy documents and acceptance, risk monitoring (both 0% in code); hostel; placement; alumni network; research (university); inventory and stores; health room. Say which of these you want in this phase and I will add chunks.

---

## 4. Dependency order

```
C0 ─► C1 ─► C2 ─► C3 ─┐
            └─► C4 ─► C5 ─► C6 (decision made, TPA-07)
            └─────────────► C7 (needs C2, C4, C5; uses C13 absences)
C2 ─► C8 ─► C9
C5 ─► C13 (staff attendance) ─► feeds C6 and C7
C2 ─► C14, C15 ─► C16, C17 (need C9 and C13 data)
C2, C9 ─► C18 (community and events)
C10 runs alongside everything; C11 and C12 close the work (after C13 to C17).
```

## 5. What the reviewer (Claude) will check on every chunk

1. **Spec:** matches `docs/V4.0_SPEC_SUMMARY.md` and the governance log; deviations are written down.
2. **Safety:** no self-approval; tenant and institution isolation; no password or personal data in logs; sensitive fields masked; server enforces every permission the UI hides.
3. **Messages:** every error says what happened, why, what to do, who to contact.
4. **Both institution types:** school and college each have a passing test; university is not silently broken.
5. **Evidence:** the reviewer runs everything himself and records real output (`./mvnw clean verify`, `npm test`, `npm run lint`, `npm run build`, the `*IT` tests where RLS or tenant routing changed), plus a screenshot or recorded run for each screen. Agents cannot run tests, so the first run is the reviewer's; expect fixes.
6. **UI:** design-system tokens only, light and dark, short laptop height, all states.
