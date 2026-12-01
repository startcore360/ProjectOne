# C12 Frontend Accessibility Review

**Status: source inspection only; no browser, screen-reader, contrast analyzer, build, or test was run.** This is not a WCAG conformance statement.

## Existing design-system support found

- `app/src/design-system/components.css` applies a visible `:focus-visible` outline to buttons, inputs, selects, textareas, links and tabindex elements using the design-system focus token and offset.
- C12 adds `prefers-contrast: more` control borders/text decoration and `forced-colors: active` focus styling in `app/src/main.css`; these supplement the design-system focus/reduced-motion rules.
- The same stylesheet includes a `prefers-reduced-motion: reduce` media query that disables smooth scrolling and reduces animation/transition durations.
- Shared button styles use a minimum height and target-size token; coarse-pointer styles preserve the larger minimum target for small buttons.
- `app/src/design-system/tokens.css` defines semantic text/background/border/focus tokens for light and dark themes. Token presence alone does not prove contrast ratios.

## Main-screen source review

C12 also added a manual checklist for login, dashboard, student directory, staff directory, imports, timetable, fees/payroll, grievance, community and platform workflows. The checklist is not a browser test result; the screens below remain the only ones with prior source-level inspection.

| Screen | Source evidence | Remaining review |
|---|---|---|
| Community composer / events / gallery | `CommunityPage.tsx` uses labeled `TextAreaField` / `SelectField` controls, text-named buttons, consent actions, and button names for calendar navigation. | Verify keyboard order through the full composer/event/gallery flow; add student-tag picker and consent-result announcement; test error/success announcements with assistive technology |
| Staff self-service payslips | `MyPayslipsPage.tsx` uses a table and text-labeled download actions; loading/error states are rendered. | Verify table header associations, focus after download/error, and keyboard-only use |
| Tenant data-protection requests | `TenantDataProtectionPage.tsx` has named sections, status/error messages, and text-labeled export/deletion actions. | Verify focus return after async request, table header associations, and contrast of status variants |
| Platform data-protection workspace | `DataProtectionWorkspaceView.tsx` uses tab/tabpanel roles, `aria-labelledby`, queue labels, loading state labels, and explicit labels on delegation fields. | Verify arrow-key tab behavior and focus management for decision dialogs |
| Shared design-system controls | Buttons, fields, tables, modals, tabs, loading/empty/error/permission-denied states have component-level tests in the existing frontend suite. | Run keyboard-only and screen-reader review after the reviewer executes the suite |

## Automated checks

- `app/package.json` includes Vitest and Testing Library.
- No axe, axe-core, jest-axe, or equivalent accessibility library is present in the inspected package manifest. C12 does not add a dependency.
- Existing component tests are not a substitute for a screen-level accessibility audit.

## OPEN

1. Keyboard-only review of login, dashboard, student directory, attendance, timetable, payroll, grievance, community, and platform data-protection workflows; record focus order and focus restoration.
2. Screen-reader review of form labels, field errors, async status announcements, tables, modal focus trapping, and tab/tabpanel keyboard behavior.
3. Measure contrast ratios for semantic text, muted text, status badges, disabled states, focus indicators, and chart/status colors in both themes; token names are not measurement evidence.
4. Verify reduced-motion behavior in browser with operating-system reduced-motion preference enabled.
5. Add an axe-style frontend test only if a compatible library is already added by the project owner/reviewer; no dependency was introduced.

## Result

The shared CSS already includes global focus-visible and reduced-motion support, and the inspected main screens use named controls and semantic regions. The full requested keyboard/focus/contrast checks remain **written, not verified** and require browser/screen-reader review.
