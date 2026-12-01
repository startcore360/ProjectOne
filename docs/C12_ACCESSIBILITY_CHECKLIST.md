# C12 Accessibility Checklist

**Status: global accessibility safeguards are written; screen-by-screen review is not verified.** The frontend package has Testing Library/Vitest but no axe-core, jest-axe, @axe-core/react or Playwright axe integration. No accessibility dependency was added.

## Global code baseline

- `app/src/main.css` provides a visible three-pixel keyboard focus indicator, forced-colors focus support, stronger control borders under `prefers-contrast: more`, and reduced-motion overrides for animation, transitions and smooth scrolling.
- The focus indicator uses the platform `Highlight` system color so it remains visible across light/dark themes and forced-colors modes.

## Screen-by-screen review checklist

For each screen, run the manual checks below with keyboard only and with browser zoom at 200%:

- [ ] Login and password reset
- [ ] Tenant dashboard and global navigation
- [ ] Student directory, student profile and student notes
- [ ] Staff directory and staff profile
- [ ] Bulk student/staff import and file-upload states
- [ ] Timetable builder, solver results and publication flow
- [ ] Fees, payments and payroll/payslip screens
- [ ] Grievance submission, case view and evidence upload
- [ ] Community composer, gallery uploader and moderation queue
- [ ] Platform tenant lifecycle, export and support-session screens

For each screen:
1. Tab and Shift+Tab through every control; focus order must follow the visual/task order and never become trapped.
2. Activate every control using Enter/Space; menus and dialogs must close with Escape and return focus to the opener.
3. Confirm every input has a programmatic label, every icon-only control has an accessible name, and validation/error text is associated with its input.
4. Confirm focus is always visible and not hidden under sticky headers or dialogs.
5. Check normal text contrast at least 4.5:1, large text and meaningful UI boundaries at least 3:1; do not rely on color alone for status.
6. Enable reduced motion and confirm non-essential animation/transition is suppressed without removing state feedback.
7. Test forced-colors/high-contrast mode and 200% zoom without horizontal page-level scrolling.

## OPEN

- Complete and record the manual checks above for the listed screens.
- Add an automated axe-style test only if an approved axe library is added to the project by a separate dependency decision; C12 did not add dependencies.
- Verify text and non-text contrast against the actual theme tokens and screenshots; global CSS cannot prove per-component contrast.
- Verify keyboard focus order in modal, drawer, table, and drag/drop workflows with keyboard-only testing.

Accessibility code and checklist are written, not verified.
