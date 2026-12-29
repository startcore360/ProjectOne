import { formatDay, getLocalDateString } from "../../../utils/dateUtils";

/** A period of today's published timetable, as portal/student/timetable returns it. */
export type ClassSlot = {
  slot_key?: string;
  period_no?: number | null;
  start_time?: string | null;
  end_time?: string | null;
  room_label?: string | null;
  is_online?: boolean | null;
  subject_name?: string | null;
  substituted?: boolean | null;
};

export type ClassState = "done" | "now" | "next" | "later";
export type TimedClass = ClassSlot & { state: ClassState };

function minutes(time?: string | null): number | null {
  const match = /^(\d{1,2}):(\d{2})/.exec(time ?? "");
  return match ? Number(match[1]) * 60 + Number(match[2]) : null;
}

/** Puts today's classes in time order and says where each one stands. Only the first one still to come is "next". */
export function timeClasses(slots: ClassSlot[], now: Date): TimedClass[] {
  const clock = now.getHours() * 60 + now.getMinutes();
  let nextTaken = false;
  return [...slots]
    .sort((a, b) => (minutes(a.start_time) ?? 1440) - (minutes(b.start_time) ?? 1440))
    .map((slot) => {
      const start = minutes(slot.start_time);
      const end = minutes(slot.end_time);
      if (start == null) return { ...slot, state: "later" };
      if (end != null && end <= clock) return { ...slot, state: "done" };
      if (start <= clock) return { ...slot, state: "now" };
      if (nextTaken) return { ...slot, state: "later" };
      nextTaken = true;
      return { ...slot, state: "next" };
    });
}

/** The calendar day, in the student's own time zone, of a plain date or a full timestamp. */
export function localDay(value?: string | null): string {
  if (!value) return "";
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return value;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "" : getLocalDateString(date);
}

function daysAway(day: string, now: Date): number {
  const [year, month, date] = day.split("-").map(Number);
  return Math.round((Date.UTC(year, month - 1, date) - Date.UTC(now.getFullYear(), now.getMonth(), now.getDate())) / 86_400_000);
}

/** "today", "tomorrow", "in 3 days", then the date itself. */
export function whenLabel(day: string, now: Date): string {
  if (!day) return "date not set";
  const away = daysAway(day, now);
  if (away === 0) return "today";
  if (away === 1) return "tomorrow";
  if (away > 1 && away <= 7) return `in ${away} days`;
  return formatDay(day);
}

/**
 * Homework due today or later first (soonest first), then past-due homework (newest first).
 * Homework stays "due" for the whole of its last day. Past due says only that the date has gone:
 * this list does not know whether the student did the work.
 */
export function splitHomework<T extends { due_at: string }>(rows: T[], now: Date = new Date()): { due: T[]; past: T[] } {
  const today = getLocalDateString(now);
  const sorted = [...rows].sort((a, b) => new Date(a.due_at).getTime() - new Date(b.due_at).getTime());
  return {
    due: sorted.filter((row) => localDay(row.due_at) >= today),
    past: sorted.filter((row) => localDay(row.due_at) < today).reverse(),
  };
}

/** Homework the student no longer has to do: closed or already handed in. */
export const isStillDue = (row: { assignment_status?: string | null; submitted_at?: string | null }) =>
  row.assignment_status !== "CLOSED" && !row.submitted_at;
