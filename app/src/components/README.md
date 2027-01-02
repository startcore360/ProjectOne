# Frontend component organization

This directory contains reusable, domain-independent components.

- `ui/`: `Icon` and `ThemeToggle`. `Button`, `Badge` and `Spinner` here are deprecated re-exports.
- `feedback/`: `NoStaffProfileNotice`. `EmptyState` and `ErrorState` here are deprecated re-exports.
- `layout/`: `RoleSwitcher`. `PageHeader` here is a deprecated re-export.
- `common/`: shared domain pieces (pickers, FileDrop, WeekGrid, ...).

`src/design-system/components` is the single source for UI primitives (Button, Badge, Spinner,
EmptyState, ErrorState, PageHeader, MetricCard, StatusBadge, Modal, FormModal, Drawer, Tooltip,
Breadcrumb, Switch, RadioGroup, FormField, FileInput, ...). Import new code from there.

## Feedback standard (one rule per event)

Pick the channel by the kind of event. Use `useFeedback()` from `src/hooks` (or the `feedback`
object outside components). Every error sentence comes from `getApiErrorMessage`
(`src/lib/apiErrors.ts`; also re-exported from `services/apiHelper` and `services`). Never render
`err.message`, a backend `code` or a correlation id yourself.

| Event | Use | Behaviour |
|---|---|---|
| Quick success (saved, copied, sent) | `notify.success("Timetable saved.")` | Toast, ~4s, `role="status"`, polite |
| Neutral info | `notify.info(msg)` | Toast, ~4s, polite |
| Action failed, no form on screen | `notify.error(err, { title })` | Toast, ~8s, close button, `role="alert"`, assertive |
| Form submit failed | `notify.formError(err)` in an inline `<Notice tone="danger">` + `notify.fieldErrors(err)` on the fields (or `useFormErrors`) | Inline only, no toast |
| Page or section failed to load | `<ErrorState>` with a Retry button | Inline only, no toast |
| Risky or irreversible action | `useConfirm()` before the call | Dialog, never a toast |
| Session expired (401) | Nothing: the axios interceptor signs the user out | `notify.error` stays silent |

Never show the same event twice: a form error goes inline only, and the toast registry drops a
message that is already on screen. Toasts pause while hovered or focused, respect
`prefers-reduced-motion`, and on phones (≤640px) always sit at the top so they never cover the
bottom action bar. Toast styling lives only in the `.eds-toast*` classes in
`design-system/components.css` (tokens, no inline sizes).

`useFeedback()` API: `success(message, { description?, action?, duration? })`,
`info(message, options?)`, `error(errorOrMessage, { title?, description?, fallback?, action?, duration? })`
(returns the toast id, or `null` for a 401), `formError(error, fallback?)` (text for the inline
Notice), `fieldErrors(error)`, `message(error)`, `dismiss(id?)`.

Feature-specific UI belongs under `src/features/<feature>/`. For example, authentication pages live in `src/features/auth/` and dashboard pages live in `src/features/dashboard/`.

Keep API calls and business rules out of presentational components. Add components only for real use cases; do not expose nonfunctional placeholder controls.
