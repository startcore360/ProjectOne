/** Date and time helpers for the design-system pickers. Values stay in the same text form the browser inputs used. */
export type PickerKind = "date" | "time" | "datetime-local" | "month";

export const PICKER_KINDS: readonly string[] = ["date", "time", "datetime-local", "month"];

export interface DateParts {
  y: number;
  m: number; // 1-12
  d: number; // 1-31
}

export interface TimeParts {
  h: number;
  min: number;
}

export const pad = (n: number, size = 2) => String(n).padStart(size, "0");

export function isRealDate(y: number, m: number, d: number): boolean {
  if (m < 1 || m > 12 || d < 1 || y < 1000 || y > 9999) return false;
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

export function daysInMonth(y: number, m: number): number {
  return new Date(y, m, 0).getDate();
}

export function toIsoDate(p: DateParts): string {
  return `${pad(p.y, 4)}-${pad(p.m)}-${pad(p.d)}`;
}

export function toIsoTime(t: TimeParts): string {
  return `${pad(t.h)}:${pad(t.min)}`;
}

export function todayParts(now = new Date()): DateParts {
  return { y: now.getFullYear(), m: now.getMonth() + 1, d: now.getDate() };
}

export function nowTime(now = new Date()): TimeParts {
  return { h: now.getHours(), min: now.getMinutes() };
}

export function parseIsoDate(value: string | undefined | null): DateParts | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec((value ?? "").trim());
  if (!match) return null;
  const parts = { y: Number(match[1]), m: Number(match[2]), d: Number(match[3]) };
  return isRealDate(parts.y, parts.m, parts.d) ? parts : null;
}

export function parseIsoTime(value: string | undefined | null): TimeParts | null {
  const match = /(?:^|T)(\d{2}):(\d{2})/.exec((value ?? "").trim());
  if (!match) return null;
  const h = Number(match[1]);
  const min = Number(match[2]);
  return h <= 23 && min <= 59 ? { h, min } : null;
}

export function parseIsoMonth(value: string | undefined | null): { y: number; m: number } | null {
  const match = /^(\d{4})-(\d{2})/.exec((value ?? "").trim());
  if (!match) return null;
  const y = Number(match[1]);
  const m = Number(match[2]);
  return m >= 1 && m <= 12 ? { y, m } : null;
}

/** "2026-12-05" -> "05-12-2026" for the box people type in. */
export function formatDisplay(kind: PickerKind, value: string): string {
  if (!value) return "";
  if (kind === "date") {
    const d = parseIsoDate(value);
    return d ? `${pad(d.d)}-${pad(d.m)}-${pad(d.y, 4)}` : value;
  }
  if (kind === "time") {
    const t = parseIsoTime(value);
    return t ? toIsoTime(t) : value;
  }
  if (kind === "month") {
    const m = parseIsoMonth(value);
    return m ? `${pad(m.m)}-${pad(m.y, 4)}` : value;
  }
  const d = parseIsoDate(value);
  const t = parseIsoTime(value);
  return d && t ? `${pad(d.d)}-${pad(d.m)}-${pad(d.y, 4)} ${toIsoTime(t)}` : value;
}

function parseTypedDate(text: string): DateParts | null {
  const iso = parseIsoDate(text);
  if (iso && /^\d{4}-/.test(text.trim())) return iso;
  const match = /^(\d{1,2})[-/. ](\d{1,2})[-/. ](\d{4})$/.exec(text.trim());
  if (!match) return null;
  const parts = { d: Number(match[1]), m: Number(match[2]), y: Number(match[3]) };
  return isRealDate(parts.y, parts.m, parts.d) ? parts : null;
}

function parseTypedTime(text: string): TimeParts | null {
  const match = /^(\d{1,2}):(\d{2})(?::\d{2})?$/.exec(text.trim());
  if (!match) return null;
  const h = Number(match[1]);
  const min = Number(match[2]);
  return h <= 23 && min <= 59 ? { h, min } : null;
}

/** Turns what a person typed (or an ISO text) into the stored value. Returns null when it is not complete or real. */
export function parseTyped(kind: PickerKind, text: string): string | null {
  const t = text.trim();
  if (kind === "date") {
    const d = parseTypedDate(t);
    return d ? toIsoDate(d) : null;
  }
  if (kind === "time") {
    const time = parseTypedTime(t);
    return time ? toIsoTime(time) : null;
  }
  if (kind === "month") {
    const iso = /^(\d{4})-(\d{2})$/.exec(t);
    const typed = /^(\d{1,2})[-/](\d{4})$/.exec(t);
    const y = iso ? Number(iso[1]) : typed ? Number(typed[2]) : NaN;
    const m = iso ? Number(iso[2]) : typed ? Number(typed[1]) : NaN;
    return m >= 1 && m <= 12 && y >= 1000 ? `${pad(y, 4)}-${pad(m)}` : null;
  }
  const split = /^(.+?)[T ]+(\d{1,2}:\d{2}(?::\d{2})?)$/.exec(t);
  if (!split) return null;
  const d = parseTypedDate(split[1]);
  const time = parseTypedTime(split[2]);
  return d && time ? `${toIsoDate(d)}T${toIsoTime(time)}` : null;
}

export const PLACEHOLDERS: Record<PickerKind, string> = {
  date: "DD-MM-YYYY",
  time: "HH:MM",
  "datetime-local": "DD-MM-YYYY HH:MM",
  month: "MM-YYYY",
};

export const MONTH_NAMES = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];
export const MONTH_SHORT = MONTH_NAMES.map((n) => n.slice(0, 3));
/** Monday first. */
export const WEEKDAYS = ["Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"];

export function compareDate(a: DateParts, b: DateParts): number {
  return a.y - b.y || a.m - b.m || a.d - b.d;
}

export function addDays(p: DateParts, days: number): DateParts {
  const date = new Date(p.y, p.m - 1, p.d + days);
  return { y: date.getFullYear(), m: date.getMonth() + 1, d: date.getDate() };
}

export function addMonths(p: DateParts, months: number): DateParts {
  const total = p.y * 12 + (p.m - 1) + months;
  const y = Math.floor(total / 12);
  const m = (total % 12) + 1;
  return { y, m, d: Math.min(p.d, daysInMonth(y, m)) };
}

/** 42 cells (6 weeks), Monday first, covering the month of `view`. */
export function monthGrid(y: number, m: number): DateParts[] {
  const firstWeekday = (new Date(y, m - 1, 1).getDay() + 6) % 7;
  const start = addDays({ y, m, d: 1 }, -firstWeekday);
  return Array.from({ length: 42 }, (_, i) => addDays(start, i));
}
