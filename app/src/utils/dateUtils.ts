/**
 * Local calendar date helpers to avoid UTC day rollover bugs (EDU-UX-010, EDU-UX-030).
 * Standard new Date().toISOString().slice(0, 10) converts to UTC first, which can lag
 * behind the local calendar date for time zones like Asia/Kolkata (UTC+05:30) around midnight.
 */

export function getLocalDateString(date: Date = new Date()): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export function getLocalMonthStart(date: Date = new Date()): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  return `${year}-${month}-01`;
}

/**
 * The one date style for showing dates to people: "18 Dec 2026" for a day and
 * "18 Dec 2026, 14:05" for a moment. Raw ISO text ("2026-12-18") is never shown.
 *
 * A plain date ("2026-12-18") is a calendar day and is shown as that same day in every time zone.
 * A full timestamp ("2026-12-23T18:30:00.000Z") is a moment, so its day is read in the viewer's
 * local time (that moment is 24 Dec in India). Empty or unreadable values show "-".
 */
const DAY_OPTIONS: Intl.DateTimeFormatOptions = { day: "numeric", month: "short", year: "numeric" };
const PLAIN_DATE = /^\d{4}-\d{2}-\d{2}$/;

function toDate(value: string): Date {
  return PLAIN_DATE.test(value) ? new Date(`${value}T00:00:00`) : new Date(value);
}

export function formatDay(value?: string | null): string {
  if (!value) return "\u2014";
  const date = toDate(value.trim());
  return Number.isNaN(date.getTime()) ? "\u2014" : date.toLocaleDateString("en-GB", DAY_OPTIONS);
}

export function formatDateTime(value?: string | null): string {
  if (!value) return "\u2014";
  const date = toDate(value.trim());
  if (Number.isNaN(date.getTime())) return "\u2014";
  return date.toLocaleString("en-GB", { ...DAY_OPTIONS, hour: "2-digit", minute: "2-digit" });
}

/**
 * UX-32: a clock time for people, from a stored "HH:mm" or "HH:mm:ss" value. Drops the seconds and
 * shows 12-hour time with am/pm (e.g. "09:00:00" -> "9:00 am"). Returns the input unchanged if it is
 * not a recognisable time, so it can be dropped into existing displays safely.
 */
export function formatTime(value?: string | null): string {
  if (!value) return "\u2014";
  const match = /^(\d{1,2}):(\d{2})(?::\d{2})?$/.exec(value.trim());
  if (!match) return value;
  const hours = Number(match[1]);
  const minutes = match[2];
  if (hours < 0 || hours > 23) return value;
  const period = hours < 12 ? "am" : "pm";
  const twelve = hours % 12 === 0 ? 12 : hours % 12;
  return `${twelve}:${minutes} ${period}`;
}
