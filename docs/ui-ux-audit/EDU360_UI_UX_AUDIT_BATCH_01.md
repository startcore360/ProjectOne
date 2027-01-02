# EDU 360 UI/UX Audit — Batch 01

- **Repository:** startcore360/ProjectOne
- **Branch:** manoj_feature
- **Audit scope:** Shared UI, common components, and design-system primitives
- **Audit date:** 2027-01-01
- **Method:** Source-level inspection of component markup and shared CSS. This is not a rendered visual-regression or browser QA sign-off.

## Executive assessment

The shared design system has a sound foundation: semantic colour tokens, Manrope/DM Sans typography, component classes, responsive breakpoints, and reusable controls. However, the implementation does not consistently enforce the requested **four-size type scale** or a strict **8-point spacing grid**. Several shared components also bypass the design-system composition patterns.

## Findings

| ID | Severity | File / location | Finding | Recommendation |
|---|---|---|---|---|
| UX-001 | High | `app/src/design-system/tokens.css` lines 182–200 | The core type tokens define display 40px, H1 32px, H2 22px, H3 19px, H4 16px, body 14px, body-sm 13px, caption 12px, plus other sizes. This is not a four-size system. | Consolidate semantic text roles to four approved sizes. Use weight, line-height, and colour for secondary hierarchy. Map component tokens to the four sizes. |
| UX-002 | High | `app/src/design-system/tokens.css` lines 212–218 | Spacing tokens use a 4px base with 12px and 20px increments. This is a coherent 4px system, but not a strict 8-point grid. | Adopt 8px multiples for layout spacing (8, 16, 24, 32, 40, 48, 64). Retain 4px only for micro-spacing with documented exceptions. |
| UX-003 | High | `app/src/design-system/components.css` lines 1936–2002 | KPI styles introduce 13px, 36px, 26px, 12px and 14px typography outside the central semantic type tokens. | Replace hard-coded type values with the four approved typography tokens; retain metric emphasis through weight and layout, not additional sizes. |
| UX-004 | Medium | `app/src/design-system/components.css` lines 1777–1855 | Dashboard and role-preview compositions use multiple custom sizes and spacing values (including 21px, 23px, 26px, 27px, 13px, 18px and 22px). | Bring these compositions back to shared tokens. Treat one-off responsive values as documented exceptions, not parallel type scales. |
| UX-005 | Medium | `app/src/components/common/StatusToggleRoster.tsx` line 5 | Roster renders a bare `ul/li/span/select` structure without a component class or design-system list/field component. Its visual hierarchy and spacing are dependent on browser defaults or broad global styles. | Add a semantic roster component class and explicit row layout, label/status alignment, spacing, and responsive wrapping. Prefer the shared select/field primitive. |
| UX-006 | Medium | `app/src/components/common/WarningsPanel.tsx` line 4 | The panel uses a bare heading and list and hard-codes `id="warnings-title"`. Multiple instances on one page create duplicate IDs and can mis-associate the section label. | Use `useId()` for the heading relationship and apply a shared Notice/Panel/heading-list composition with token-based spacing. |
| UX-007 | Medium | `app/src/components/common/RowProblems.tsx` line 20 | Inline spacing style `paddingLeft: "1.1rem"` bypasses the stylesheet and introduces a non-grid measurement. | Move the spacing into a reusable class and align it to the approved spacing scale. |
| UX-008 | Medium | `app/src/design-system/components/MetricCard.tsx` lines 71 and 164–168 | Sparkline spacing is inline and the unit has a hard-coded 0.875rem size. | Move presentation values into CSS classes and map unit typography to the approved type token. Keep dynamic chart dimensions as data-driven values only. |
| UX-009 | Low | `app/src/components/common/SectionPicker.tsx`, `PersonPicker.tsx`, `SubjectAllocationPicker.tsx` | These components use legacy `field-label` and `app-input` classes rather than the newer FormField/SelectField design-system API. The classes are styled, so this is not an immediate visual defect, but it leaves two component conventions in circulation. | Migrate to the design-system field/select primitives when touching these components; preserve current labels, values, and disabled behaviour. |
| UX-010 | Low | `app/src/components/common/FileDrop.tsx` | The file drop uses a bespoke button/label/input composition. Its CSS is token-aware, but it is a parallel field implementation. | Confirm visual parity with FormField and standard button states; consider extracting a shared file-input/dropzone primitive. |

## Positive observations

- Font families are centralised as Manrope for display and DM Sans for body text.
- Semantic colour tokens are used extensively and support light/dark themes.
- Core button, badge, page-header, panel, empty-state, and form-field primitives exist.
- Focus-visible styling and reduced-motion handling are present in the shared stylesheet.
- Common person-photo and file-drop styles use design tokens for most spacing and colour decisions.

## Recommended correction order

1. Approve the four-size typography mapping and update tokens.
2. Define the strict 8-point spacing policy and exception rule.
3. Refactor KPI/dashboard/role-preview typography and spacing to tokens.
4. Standardise roster and warning components.
5. Remove inline spacing styles and migrate legacy field wrappers incrementally.
6. Run browser visual QA at desktop, tablet, and mobile breakpoints in both themes.

## Scope and limitations

This batch inspected shared UI/common components and selected design-system primitives. It does not claim that all 945 frontend source files or all rendered screens have been audited. No application code was modified as part of this audit. Browser screenshots, actual viewport checks, and interaction testing remain outstanding.
