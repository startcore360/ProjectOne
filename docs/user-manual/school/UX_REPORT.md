# School Admin: UI and UX report (2 December 2026)

Checked in Chrome on a laptop-size window, dark theme, on `testschool20261202`.

**Not checked:** phone size (the window would not shrink), light theme, other roles, and the popups inside rows that need submitting or deleting data.

## What a school user struggles with

1. Screens show system language: raw records, codes, "tenant", "university".
2. The same thing is named differently in the menu and on the page.
3. Some jobs need IDs or code that a school cannot know.
4. Messages say "Contact your Admin" to the person who is the Admin.

## Findings and plan

Priority: **P1** blocks or confuses badly, **P2** slows people down, **P3** polish.

| # | Priority | Screen | Problem | Fix |
|---|---|---|---|---|
| 1 | P1 | Student page | Raw database record with internal IDs and wrong dates | Grouped, labelled profile |
| 2 | P1 | Classes & structure | Broken layout; classes at the bottom | Classes first; schedule and rooms in cards |
| 3 | P1 | Transport | Unstyled table and form | Standard table and form |
| 4 | P1 | Dashboard | Four cards say "You don't have access" | Show only cards the user can read |
| 5 | P1 | My payslips | Red error for a user with no staff record | Plain information message |
| 6 | P1 | Certificates | School must edit raw HTML | Needs a template designer (decision) |
| 7 | P1 | ID cards | School must edit JSON | Needs tick boxes and colour pickers |
| 8 | P1 | Results | Asks for a "report card reference" nobody has | Choose class and student (needs a new list from the server) |
| 9 | P1 | Custom role popup | Type permission codes; level defaults to College | Permission picker; school level only |
| 10 | P2 | All screens | Titles differ from menu names | Use the menu name |
| 11 | P2 | Users, calendar, support, data protection, profile | "Tenant" and "university" wording | School wording |
| 12 | P2 | Class teachers | Developer note with codes | Remove |
| 13 | P2 | Calendar & events | Dates shown as 2026-04-01 | Show as 1 Apr 2026 |
| 14 | P2 | Users, calendar, weekly off, ID cards, disciplinary | "Load" buttons before anything shows | Load automatically |
| 15 | P2 | Many error messages | "Contact your Admin" shown to the Admin | Say what to do next |
| 16 | P2 | Fees | Offers to hand fees to class and subject teachers | Offer only finance roles (decision) |
| 17 | P3 | Dashboard | "Links remain subject to the permissions" | Plain sentence |
| 18 | P3 | Login | Scrolls on a laptop; "Welcome back" twice | Compact heading |
| 19 | P3 | Long forms (Transport, Notices, Admissions) | Everything open at once | Split into steps or sections |

## Design rules to keep screens consistent

- Page title = menu name, in sentence case, with one plain sentence under it.
- List first, then the form to add. One main button per card.
- Two-column forms on laptop, one column on phone.
- Dates as `1 Apr 2026`. Never show IDs, codes or raw timestamps.
- Use only design-system parts: panel, field, table, button, empty state.
- Hide what a role cannot use, instead of showing a refusal.

## Status

See the chat summary for what has been fixed and tested. Items 6 to 9, 14 to 16 and 19 need server work or your decision.
