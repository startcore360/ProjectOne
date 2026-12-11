/**
 * The one date style for institution-admin screens: "2 Dec 2026" for a day and
 * "2 Dec 2026, 14:05" for a moment. Raw ISO strings ("2026-12-02") are never shown.
 *
 * A plain date ("2026-12-02") is read as a local calendar day, so it never shifts by a day
 * because of the time zone. Empty or unreadable values show "—".
 */
export { formatDay, formatDateTime } from "../../../utils/dateUtils";

/** "December 2026" for calendar headings. */
export function formatMonthYear(year: number, month: number): string {
  return new Date(year, month - 1, 1).toLocaleDateString("en-GB", {
    month: "long",
    year: "numeric",
  });
}
