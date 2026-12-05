/**
 * The one date style for institution-admin screens: "2 Dec 2026" for a day and
 * "2 Dec 2026, 14:05" for a moment. Raw ISO strings ("2026-12-02") are never shown.
 *
 * A plain date ("2026-12-02") is read as a local calendar day, so it never shifts by a day
 * because of the time zone. Empty or unreadable values show "—".
 */
const DAY_OPTIONS: Intl.DateTimeFormatOptions = { day: "numeric", month: "short", year: "numeric" };

export function formatDay(value?: string | null): string {
  if (!value) return "—";
  const date = new Date(`${value.slice(0, 10)}T00:00:00`);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleDateString("en-GB", DAY_OPTIONS);
}

export function formatDateTime(value?: string | null): string {
  if (!value) return "—";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleString("en-GB", {
    ...DAY_OPTIONS,
    hour: "2-digit",
    minute: "2-digit",
  });
}

/** "December 2026" for calendar headings. */
export function formatMonthYear(year: number, month: number): string {
  return new Date(year, month - 1, 1).toLocaleDateString("en-GB", {
    month: "long",
    year: "numeric",
  });
}
