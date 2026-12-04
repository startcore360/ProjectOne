# TODO checklist

Every request goes here first. An item is removed only when it is finished **and checked** (tests plus a look in the browser where the item is visible). Nothing is committed or pushed.

## Platform: detail pages like the school admin (same layout as staff and student pages)
- [ ] Invoices: confirm in browser the rebuilt page (stacked panels, empty fields hidden, first admin shown, buttons in the Amount panel)
- [ ] Support tickets: confirm in browser (page built, tests pass, not seen)
- [ ] Support access: row opens a detail page
- [ ] Plans: row opens a detail page
- [ ] Releases, integration types, role templates, platform roles: row opens a detail page
- [ ] Audit log, data protection requests, backup status, security policy, reports, landing CMS: row opens a detail page
- [ ] Institution page: refresh and confirm First admin (name, email, mobile) now shows the owner admin, plus branding (logo top right), modules, plan, usage
- [ ] Check that creating an institution saves the first admin name, email and mobile (database shows they are saved for existing ones)
- [ ] Platform user page: check in browser (credentials block, unlock, reset, change role, deactivate, reset two-step login)
- [ ] Institution page: check in browser the new Edit buttons on Address and region (time zone, region, domain) and Limits (users, storage, SMS, API). Web address and sign-in realm stay fixed
- [ ] Edit options on other platform detail pages (invoice amounts, tickets, plans) as each page is built

## Temporary passwords (visible until the person signs in and sets their own)
- [ ] Check in browser: school student / staff / user pages show the password with Copy and Share
- [ ] Check in browser: platform user and institution first admin show the password with Copy and Share
- [ ] Parent accounts: card on the parent record (not built)
- [ ] Old temporary passwords made before this feature cannot be shown. Tell users to reset once

## Roles and permissions
- [ ] Check in browser: standard role edit (tick and untick, Reset to default, own role locked)
- [ ] Check in browser: Roles card and Sign-in account card at the bottom of staff, student and user pages

## School admin screens (earlier batches)
- [ ] Replace typed IDs with dropdowns: marks entry, assignments, report card, medical exemption, transport fee code, timetable allocation, fee account reference
- [ ] Auto-make short codes: salary component, leave type, subject, department
- [ ] Batch 2 left: institutions list, classes and structure, class teachers, mentors, student login, term lock, delegations (window.prompt), academic governance, year-end
- [ ] Batches 3 to 7 from the consistency task
- [ ] Account popups and guardian panel inline styles from batch 1
- [ ] Menu links for pages that have no menu entry
- [ ] Setup guide uses tick and circle symbols (design system says avoid)
- [ ] Student remarks and activities (needs a design)

## Open problems
- [ ] StepInHistoryPanel test fails (file is not mine, not in git)
- [ ] Full backend `mvnw verify` had failures in ApprovalDelegationControllerTest and ApprovalDepartmentScopeTest, never investigated
- [ ] CertificateService.request does not check the student is the caller or their child
- [ ] Visual check of every changed page at 1440, 1366, 1024, 768 and 390 wide, light and dark

## Menu and search (agreed 4 Dec)
- [ ] Check in browser, desktop and phone: simplified top bar (search left, icons right; phone shows the page name and a search icon that opens full width)
- [ ] Check in browser: pin pages with the star in the menu (nothing pinned by default, saved per browser)
- [ ] Check in browser: search finds pages and actions (for example add student, reset password) and shows only what the role can open
- [ ] Check in browser: regrouped menu (Classes & teaching, Exams & results, Money, Documents, Communication, Campus, Setup, Governance, Reports & help). Approvals is now at the top
- [ ] Dark and light theme check of the search dropdown and pin star
- [ ] Search people and records by name (not built, only if wanted)

## Tabs, headers and phone (4 Dec)
- [ ] Check in browser, phone and laptop: tab bar fade + "+N" arrow does not touch the last visible tab; click scrolls; left arrow shows after scrolling
- [ ] Check in browser: Staff header has Add staff member, Export and More (Add from a file, Add management user, People readiness)
- [ ] Same one-main-button plus menus pattern on other pages with 4+ header buttons (find them)
- [ ] Check in browser, phone: top bar shows the area (School admin) not the page name; smaller page title; compact action button
