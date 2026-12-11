# UI rules for every screen

Design system: `app/src/design-system/components` (PageHeader, Panel, Tabs, DataTable, Pagination, Modal, Button, TextField, SelectField, DateField, TextAreaField, CheckboxField, SearchBox, EmptyState, ErrorState, Notice, Badge, StatusBadge). Upload: `app/src/components/common/FileDrop`.

## Page layouts

- Every page: `<div className="app-page">` then `PageHeader` (title = menu name, one plain sentence, actions on the right).
- List page: filter row, then table. Filter row is `<section className="app-panel"><form className="app-filter-bar">…`. The add form opens in a `Modal`, or sits in its own `Panel` below the list.
- Record page: PageHeader with the person or item name and a Back button, then `Tabs`, one `Panel` per tab.
- Long task: numbered steps (`app-steps`, `app-step`), with one sentence saying what to do now.
- Headline numbers: `Kpi` cards inside `kpi-grid`.

## Inside a panel

- Never put content with no padding. Forms use `className="app-form"`; two columns use `app-form-grid`; plain text uses `app-form`.
- No bare `<input>`, `<select>`, `<textarea>`, `<button>` or `<table>`. Use the components above (tables: `DataTable`).
- File choosing always uses `FileDrop`.
- Rarely used fields go in `<details className="app-more-fields">`.
- Popups: fields in `app-form-grid`, buttons in `<footer className="app-modal__footer">`, Cancel then the main action.

## Words

- Plain English. School wording on a school; hide programme, semester, department, university.
- Never show IDs, UUIDs, raw codes (`PENDING_ACTIVATION`), JSON, HTML or ISO timestamps. Dates look like `2 Dec 2026`.
- No picker for institution when there is only one; select it automatically.
- Every list has a loading, empty and error state. The empty state says what to do next.
- One main (primary) button per card.

## Do not

- No new colours or fonts, no inline style where a class exists, no Tailwind colour classes.
- Do not change business rules, permissions or API calls.
