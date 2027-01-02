/** Today if it is inside the school year, otherwise the nearest day of it (first day, or last day if the year is over). */
export function startInside(today: string, start: string, end: string): string {
  if (start && today < start) return start;
  if (end && today > end) return end;
  return today;
}

/** Today's date (yyyy-mm-dd) in the user's own time zone, not UTC. */
export function localToday(now: Date = new Date()): string {
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return now.getFullYear() + "-" + month + "-" + day;
}

/**
 * True when a published period applies on the given day. Drafts always count, because they
 * are work in progress and must stay visible until they are published or deleted.
 */
export function appliesOn(
  slot: { status?: string; valid_from?: string | null; valid_to?: string | null },
  day: string,
): boolean {
  if (slot.status === "DRAFT") return true;
  if (slot.valid_from && slot.valid_from.slice(0, 10) > day) return false;
  if (slot.valid_to && slot.valid_to.slice(0, 10) < day) return false;
  return true;
}

/** The first day on or after `from` (yyyy-mm-dd) that is this weekday (1 = Monday, 7 = Sunday). */
export function nextWeekday(weekday: number, from: string): string {
  const day = new Date(from + "T12:00:00");
  day.setDate(day.getDate() + ((weekday - (day.getDay() || 7) + 7) % 7));
  return localToday(day);
}
