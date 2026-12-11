import { describe, expect, it } from "vitest";
import type { PeriodStructureItem, WeeklyOffRuleItem } from "../../institution-admin/api/institutionService";
import { bellFor, bellRows, closedReason, dayPattern, visibleDays } from "./timetableDayPattern";

const rule = (over: Partial<WeeklyOffRuleItem>): WeeklyOffRuleItem => ({
  weeklyOffRuleId: "r",
  institutionId: "i",
  dayOfWeek: 7,
  occurrence: "ALL",
  dayType: "OFF",
  halfDayPeriods: null,
  effectiveFrom: "2026-01-01",
  effectiveTo: null,
  ...over,
});

const structure = (over: Partial<PeriodStructureItem>): PeriodStructureItem => ({
  periodStructureId: "ps1",
  name: "School day 1",
  institutionType: "SCHOOL",
  academicSessionId: "y1",
  classGroupId: "g1",
  groupName: "Primary",
  classIds: ["c5"],
  programName: null,
  programId: null,
  programYearId: null,
  semesterId: null,
  workingDays: [1, 2, 3, 4, 5, 6],
  slots: [
    { slotOrder: 1, periodNo: 1, startTime: "08:00", endTime: "08:45", isBreak: false, breakLabel: null },
    { slotOrder: 2, periodNo: null, startTime: "08:45", endTime: "09:00", isBreak: true, breakLabel: "Short break" },
    { slotOrder: 3, periodNo: 2, startTime: "09:00", endTime: "09:45", isBreak: false, breakLabel: null },
  ],
  ...over,
});

describe("timetableDayPattern", () => {
  const pattern = dayPattern(
    [
      rule({ dayOfWeek: 7, dayType: "OFF" }),
      rule({ dayOfWeek: 6, dayType: "HALF_DAY", halfDayPeriods: 5 }),
      rule({ dayOfWeek: 3, occurrence: "EVEN", dayType: "OFF" }),
      rule({ dayOfWeek: 1, dayType: "OFF", effectiveTo: "2025-12-31" }),
    ],
    "2026-12-08",
  );

  it("reads off days, half-day limits and alternate weeks, ignoring rules that have ended", () => {
    expect([...pattern.offDays]).toEqual([7]);
    expect(pattern.halfDayLimit.get(6)).toBe(5);
    expect(pattern.alternateNote.get(3)).toBe("Off on 2nd and 4th");
    expect(pattern.offDays.has(1)).toBe(false);
  });

  it("closes a weekly off and the periods after a half day's last one, and nothing else", () => {
    expect(closedReason(pattern, 7, 1)).toBe("Weekly off");
    expect(closedReason(pattern, 6, 5)).toBeNull();
    expect(closedReason(pattern, 6, 6)).toBe("Half day · no period");
    expect(closedReason(pattern, 3, 8)).toBeNull(); // alternate weeks stay open: other weeks are working days
  });

  it("shows the bell schedule's working days minus weekly offs, but never hides a day that has a period", () => {
    expect(visibleDays(pattern, [1, 2, 3, 4, 5, 6, 7], [])).toEqual([1, 2, 3, 4, 5, 6]);
    expect(visibleDays(pattern, null, [7])).toEqual([1, 2, 3, 4, 5, 6, 7]);
  });

  it("uses the bell schedule of the section's class, with its breaks, in order", () => {
    const { structure: found, ambiguous } = bellFor([structure({})], "y1", "c5");
    expect(found?.name).toBe("School day 1");
    expect(ambiguous).toBe(false);
    expect(bellRows(found!)).toEqual([
      { kind: "period", time: "08:00", end: "08:45", periodNo: 1 },
      { kind: "break", time: "08:45", end: "09:00", label: "Short break" },
      { kind: "period", time: "09:00", end: "09:45", periodNo: 2 },
    ]);
    expect(bellFor([structure({})], "y1", "c9").structure).toBeNull();
    expect(bellFor([structure({}), structure({ periodStructureId: "ps2", name: "A day" })], "y1", "c5")).toMatchObject({
      ambiguous: true,
      structure: { name: "A day" },
    });
  });
});
