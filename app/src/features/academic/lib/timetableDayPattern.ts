import type { PeriodStructureItem, WeeklyOffRuleItem } from "../../institution-admin/api/institutionService";
import { getLocalDateString } from "../../../utils/dateUtils";

/**
 * WHAT: the school day the timetable grid should show: which days, which rows (the bell schedule's periods and
 * breaks), and which cells take no period (a half day after its last period).
 * HOW: pure functions over the weekly-off rules and the bell schedules, so they are easy to test. The server applies
 * the same rule when a period is saved (TimetableService#ensureSchoolDay).
 * WHY: the grid used fixed 08:00-16:00 rows on Monday to Saturday, so a 5-period Saturday looked like a full day.
 */

export type GridRow =
  | { kind: "period"; time: string; end: string; periodNo: number }
  | { kind: "break"; time: string; end: string; label: string };

export type DayPattern = {
  /** Days (1 = Monday ... 7 = Sunday) that are off every week. */
  offDays: Set<number>;
  /** Half days with a period limit: day -> last period held. */
  halfDayLimit: Map<number, number>;
  /** Days off only on some weeks, with a plain note ("Off on 2nd and 4th"). */
  alternateNote: Map<number, string>;
};

const inForce = (rule: WeeklyOffRuleItem, today: string) => !rule.effectiveTo || rule.effectiveTo >= today;

export function dayPattern(rules: readonly WeeklyOffRuleItem[], today = getLocalDateString()): DayPattern {
  const offDays = new Set<number>();
  const halfDayLimit = new Map<number, number>();
  const alternateNote = new Map<number, string>();
  for (const rule of rules) {
    if (!inForce(rule, today)) continue;
    const type = rule.dayType ?? "OFF";
    if (rule.occurrence === "ALL" && type === "OFF") offDays.add(rule.dayOfWeek);
    else if (rule.occurrence === "ALL" && type === "HALF_DAY" && rule.halfDayPeriods) {
      const current = halfDayLimit.get(rule.dayOfWeek);
      halfDayLimit.set(rule.dayOfWeek, current ? Math.min(current, rule.halfDayPeriods) : rule.halfDayPeriods);
    } else if (rule.occurrence === "ODD" && type === "OFF") alternateNote.set(rule.dayOfWeek, "Off on 1st, 3rd and 5th");
    else if (rule.occurrence === "EVEN" && type === "OFF") alternateNote.set(rule.dayOfWeek, "Off on 2nd and 4th");
  }
  for (const day of offDays) alternateNote.delete(day);
  return { offDays, halfDayLimit, alternateNote };
}

/** The bell schedule for one class in one academic year; the first by name if a class is in more than one. */
export function bellFor(
  structures: readonly PeriodStructureItem[],
  academicSessionId: string,
  classId: string | null | undefined,
): { structure: PeriodStructureItem | null; ambiguous: boolean } {
  const ofYear = structures.filter((item) => item.academicSessionId === academicSessionId && item.slots.length > 0);
  const matching = classId ? ofYear.filter((item) => item.classIds.includes(classId)) : ofYear.length === 1 ? ofYear : [];
  const sorted = [...matching].sort((a, b) => a.name.localeCompare(b.name));
  return { structure: sorted[0] ?? null, ambiguous: sorted.length > 1 };
}

export function bellRows(structure: PeriodStructureItem): GridRow[] {
  return [...structure.slots]
    .sort((a, b) => a.slotOrder - b.slotOrder)
    .map((slot) =>
      slot.isBreak || slot.periodNo == null
        ? { kind: "break" as const, time: slot.startTime.slice(0, 5), end: slot.endTime.slice(0, 5), label: slot.breakLabel || "Break" }
        : { kind: "period" as const, time: slot.startTime.slice(0, 5), end: slot.endTime.slice(0, 5), periodNo: slot.periodNo },
    );
}

/** Days the grid shows: the bell schedule's working days (else Monday-Saturday) minus every-week off days, plus any
 *  day that already has a period, so nothing saved is hidden. */
export function visibleDays(pattern: DayPattern, workingDays: readonly number[] | null, daysWithPeriods: Iterable<number>): number[] {
  const base = workingDays && workingDays.length > 0 ? workingDays : [1, 2, 3, 4, 5, 6];
  const days = new Set(base.filter((day) => !pattern.offDays.has(day)));
  for (const day of daysWithPeriods) days.add(day);
  return [...days].sort((a, b) => a - b);
}

/** Why no period can be held in this cell, or null when it can. */
export function closedReason(pattern: DayPattern, day: number, periodNo: number | null): string | null {
  if (pattern.offDays.has(day)) return "Weekly off";
  const limit = pattern.halfDayLimit.get(day);
  if (limit != null && periodNo != null && periodNo > limit) return "Half day · no period";
  return null;
}
