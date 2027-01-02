/**
 * Pure helpers for the school calendar screen: the month grid, which feed items land on which day, the weekly
 * pattern (working / half day / off), and the holiday quick-add list. No network and no React here, so the rules
 * are easy to test.
 */
import type { CalendarFeedItem, WeeklyOffRuleItem, WeeklyOffRulePayload } from "../../api/institutionService";

export const pad = (n: number, size = 2) => String(n).padStart(size, "0");
export const iso = (y: number, m: number, d: number) => `${pad(y, 4)}-${pad(m)}-${pad(d)}`;
export const isoOf = (date: Date) => iso(date.getFullYear(), date.getMonth() + 1, date.getDate());

export const WEEKDAY_NAMES = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"] as const;
export const MONTH_NAMES = [
  "January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December",
] as const;

/** ISO weekday of a date: Monday = 1 … Sunday = 7. */
export function isoWeekday(dateIso: string): number {
  const [y, m, d] = dateIso.split("-").map(Number);
  const day = new Date(y, m - 1, d).getDay();
  return day === 0 ? 7 : day;
}

export type GridDay = { iso: string; day: number; inMonth: boolean };

/** Six weeks (42 days) starting on Monday, covering the month. */
export function monthGrid(year: number, month: number): GridDay[] {
  const first = new Date(year, month - 1, 1);
  const lead = (first.getDay() + 6) % 7;
  return Array.from({ length: 42 }, (_, i) => {
    const date = new Date(year, month - 1, 1 - lead + i);
    return { iso: isoOf(date), day: date.getDate(), inMonth: date.getMonth() === month - 1 };
  });
}

export function monthRange(year: number, month: number): { from: string; to: string } {
  const grid = monthGrid(year, month);
  return { from: grid[0].iso, to: grid[grid.length - 1].iso };
}

/** Feed items that touch one day (a multi-day item appears on each of its days). */
export function itemsOnDay(items: CalendarFeedItem[], dayIso: string): CalendarFeedItem[] {
  return items.filter((item) => item.startDate <= dayIso && item.endDate >= dayIso);
}

export type DayKind = "WORKING" | "HALF_DAY" | "OFF";

/** Which Saturday-of-the-month a date is, the same way the server counts it: days 1-7 are the 1st, 8-14 the 2nd… */
export const occurrenceNumber = (dayIso: string) => Math.floor((Number(dayIso.slice(8, 10)) - 1) / 7) + 1;

/** What the weekly pattern says about one date: a full day off, a half day, or a normal working day. */
export function dayKind(rules: WeeklyOffRuleItem[], dayIso: string): DayKind {
  const weekday = isoWeekday(dayIso);
  const nth = occurrenceNumber(dayIso);
  const matching = rules.filter(
    (rule) =>
      rule.dayOfWeek === weekday &&
      rule.effectiveFrom <= dayIso &&
      (!rule.effectiveTo || rule.effectiveTo >= dayIso) &&
      (rule.occurrence === "ALL" || (rule.occurrence === "ODD" && nth % 2 === 1) || (rule.occurrence === "EVEN" && nth % 2 === 0)),
  );
  if (matching.some((rule) => (rule.dayType ?? "OFF") === "OFF")) return "OFF";
  if (matching.some((rule) => rule.dayType === "HALF_DAY")) return "HALF_DAY";
  return "WORKING";
}

/** What a person picks for one weekday. ODD_OFF / EVEN_OFF = every other week off (1st, 3rd, 5th or 2nd, 4th). */
export type PatternChoice = "WORKING" | "HALF_DAY" | "OFF" | "ODD_OFF" | "EVEN_OFF";

export const PATTERN_LABEL: Record<PatternChoice, string> = {
  WORKING: "Full working day",
  HALF_DAY: "Half day",
  OFF: "Off every week",
  ODD_OFF: "Off on 1st, 3rd and 5th",
  EVEN_OFF: "Off on 2nd and 4th",
};

/** Read the saved rules of one weekday as a single choice. */
export function choiceForWeekday(rules: WeeklyOffRuleItem[], weekday: number): PatternChoice {
  const mine = rules.filter((rule) => rule.dayOfWeek === weekday);
  if (mine.some((r) => r.occurrence === "ALL" && (r.dayType ?? "OFF") === "OFF")) return "OFF";
  if (mine.some((r) => r.occurrence === "ALL" && r.dayType === "HALF_DAY")) return "HALF_DAY";
  if (mine.some((r) => r.occurrence === "ODD" && (r.dayType ?? "OFF") === "OFF")) return "ODD_OFF";
  if (mine.some((r) => r.occurrence === "EVEN" && (r.dayType ?? "OFF") === "OFF")) return "EVEN_OFF";
  return "WORKING";
}

/** How many periods a saved half day holds (null when it was not said). */
export function halfPeriodsFor(rules: WeeklyOffRuleItem[], weekday: number): number | null {
  const rule = rules.find((r) => r.dayOfWeek === weekday && r.occurrence === "ALL" && r.dayType === "HALF_DAY");
  return rule?.halfDayPeriods ?? null;
}

export const DEFAULT_HALF_DAY_PERIODS = 4;

/** The one rule a choice becomes (null = working day, so no rule). */
export function ruleForChoice(
  choice: PatternChoice,
  weekday: number,
  institutionId: string,
  effectiveFrom: string,
  halfDayPeriods: number = DEFAULT_HALF_DAY_PERIODS,
): WeeklyOffRulePayload | null {
  if (choice === "WORKING") return null;
  const base = { institutionId, dayOfWeek: weekday, effectiveFrom, effectiveTo: null };
  if (choice === "HALF_DAY") return { ...base, occurrence: "ALL", dayType: "HALF_DAY", halfDayPeriods };
  if (choice === "OFF") return { ...base, occurrence: "ALL", dayType: "OFF", halfDayPeriods: null };
  return { ...base, occurrence: choice === "ODD_OFF" ? "ODD" : "EVEN", dayType: "OFF", halfDayPeriods: null };
}

export type PatternChange =
  | { weekday: number; action: "none" }
  | { weekday: number; action: "save"; deleteIds: string[]; rule: WeeklyOffRulePayload }
  | { weekday: number; action: "clear"; deleteIds: string[] };

/** Compare wanted choices with the saved rules and say what to delete and create for each weekday that changed. */
export function planPattern(
  wanted: Record<number, PatternChoice>,
  rules: WeeklyOffRuleItem[],
  institutionId: string,
  effectiveFrom: string,
  wantedHalfPeriods: Record<number, number> = {},
): PatternChange[] {
  return [1, 2, 3, 4, 5, 6, 7].map((weekday): PatternChange => {
    const want = wanted[weekday] ?? "WORKING";
    const periods = wantedHalfPeriods[weekday] ?? halfPeriodsFor(rules, weekday) ?? DEFAULT_HALF_DAY_PERIODS;
    const sameChoice = want === choiceForWeekday(rules, weekday);
    const sameHalfPeriods = want !== "HALF_DAY" || periods === (halfPeriodsFor(rules, weekday) ?? DEFAULT_HALF_DAY_PERIODS);
    if (sameChoice && sameHalfPeriods) return { weekday, action: "none" };
    const deleteIds = rules.filter((rule) => rule.dayOfWeek === weekday).map((rule) => rule.weeklyOffRuleId);
    const rule = ruleForChoice(want, weekday, institutionId, effectiveFrom, periods);
    return rule ? { weekday, action: "save", deleteIds, rule } : { weekday, action: "clear", deleteIds };
  });
}

/** Common holidays that fall on the same date every year. Moving ones (Diwali, Eid, Holi…) are typed in by the school. */
export const STANDARD_HOLIDAYS: { id: string; name: string; month: number; day: number }[] = [
  { id: "new-year", name: "New Year's Day", month: 1, day: 1 },
  { id: "republic", name: "Republic Day", month: 1, day: 26 },
  { id: "labour", name: "Labour Day", month: 5, day: 1 },
  { id: "independence", name: "Independence Day", month: 8, day: 15 },
  { id: "gandhi", name: "Gandhi Jayanti", month: 10, day: 2 },
  { id: "children", name: "Children's Day", month: 11, day: 14 },
  { id: "christmas", name: "Christmas", month: 12, day: 25 },
];

export type HolidayPlanItem = { name: string; startDate: string; endDate: string; exists: boolean };

const sameName = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/**
 * Turn ticked standard holidays and typed ones into a list to create. A holiday that already exists on the same
 * date with the same name is marked `exists` and skipped, so running it twice never makes duplicates.
 * `custom` lines look like "Diwali, 2026-11-08" or "Summer break, 2027-05-01 to 2027-05-31".
 */
export function planHolidays(
  year: number,
  ticked: string[],
  customText: string,
  existing: Pick<CalendarFeedItem, "title" | "startDate" | "endDate">[],
): { items: HolidayPlanItem[]; problems: string[] } {
  const items: HolidayPlanItem[] = [];
  const problems: string[] = [];
  for (const standard of STANDARD_HOLIDAYS.filter((h) => ticked.includes(h.id))) {
    const date = iso(year, standard.month, standard.day);
    items.push({ name: standard.name, startDate: date, endDate: date, exists: false });
  }
  customText
    .split(/\n/)
    .map((line) => line.trim())
    .filter(Boolean)
    .forEach((line) => {
      const match = /^(.+?)[,;]\s*(\d{4}-\d{2}-\d{2})(?:\s*(?:to|-|–)\s*(\d{4}-\d{2}-\d{2}))?$/i.exec(line);
      if (!match) {
        problems.push(`“${line}” — write it like: Diwali, 2026-11-08`);
        return;
      }
      const start = match[2];
      const end = match[3] ?? start;
      if (end < start) {
        problems.push(`“${line}” — the end date is before the start date`);
        return;
      }
      items.push({ name: match[1].trim(), startDate: start, endDate: end, exists: false });
    });
  return {
    items: items.map((item) => ({
      ...item,
      exists: existing.some((e) => sameName(e.title, item.name) && e.startDate === item.startDate),
    })),
    problems,
  };
}

/** The same holidays one year later, for "copy last year". Feb 29 becomes Feb 28 in a normal year. */
export function shiftYear(dateIso: string, years: number): string {
  const y = Number(dateIso.slice(0, 4)) + years;
  const m = Number(dateIso.slice(5, 7));
  let d = Number(dateIso.slice(8, 10));
  const last = new Date(y, m, 0).getDate();
  if (d > last) d = last;
  return iso(y, m, d);
}

export function planCopyLastYear(
  lastYear: Pick<CalendarFeedItem, "title" | "startDate" | "endDate">[],
  existing: Pick<CalendarFeedItem, "title" | "startDate" | "endDate">[],
): HolidayPlanItem[] {
  return lastYear.map((item) => {
    const startDate = shiftYear(item.startDate, 1);
    const endDate = shiftYear(item.endDate, 1);
    return {
      name: item.title,
      startDate,
      endDate,
      exists: existing.some((e) => sameName(e.title, item.title) && e.startDate === startDate),
    };
  });
}
