import { describe, expect, it } from "vitest";
import {
  DEFAULT_ANSWERS,
  DEFAULT_START,
  addRow,
  buildRows,
  computeSlots,
  moveRow,
  removeRow,
  rowsFromSlots,
  summarize,
  updateRow,
  validateAnswers,
  validateDay,
} from "./bellSchedule";

const day = () => buildRows(DEFAULT_ANSWERS);

describe("bell schedule helpers", () => {
  it("builds the default day: 8 periods, a short break after 3, lunch after 5", () => {
    const slots = computeSlots(DEFAULT_START, day());
    expect(slots).toHaveLength(10);
    expect(slots[0]).toMatchObject({ slotOrder: 1, periodNo: 1, startTime: "08:30", endTime: "09:10", isBreak: false });
    expect(slots[3]).toMatchObject({ isBreak: true, breakLabel: "Short break", startTime: "10:30", endTime: "10:45", periodNo: null });
    expect(slots[6]).toMatchObject({ isBreak: true, breakLabel: "Lunch", startTime: "12:05", endTime: "12:45" });
    expect(slots[9].endTime).toBe("14:45");
    expect(summarize(DEFAULT_START, day())).toEqual({ periods: 8, from: "08:30", to: "14:45" });
  });

  it("leaves out a break that would come after the last period", () => {
    const rows = buildRows({ ...DEFAULT_ANSWERS, periods: 3, breaks: [{ after: 3, minutes: 15, label: "Break" }] });
    expect(rows.some((r) => r.kind === "break")).toBe(false);
  });

  it("builds any number of breaks with their own place, length and name", () => {
    const rows = buildRows({
      ...DEFAULT_ANSWERS,
      breaks: [
        { after: 2, minutes: 10, label: "Snacks" },
        { after: 4, minutes: 30, label: "Lunch" },
        { after: 6, minutes: 5, label: "Water" },
      ],
    });
    const slots = computeSlots(DEFAULT_START, rows);
    expect(slots.filter((s) => s.isBreak).map((s) => s.breakLabel)).toEqual(["Snacks", "Lunch", "Water"]);
    expect(slots[2]).toMatchObject({ isBreak: true, startTime: "09:50", endTime: "10:00" });
  });

  it("adds optional extra classes before or after the school day as ordinary periods", () => {
    const after = computeSlots(DEFAULT_START, buildRows({ ...DEFAULT_ANSWERS, extraPeriods: 2, extraMinutes: 30 }));
    expect(after.filter((s) => !s.isBreak)).toHaveLength(10);
    expect(after[after.length - 1]).toMatchObject({ periodNo: 10, startTime: "15:15", endTime: "15:45" });
    const before = computeSlots(DEFAULT_START, buildRows({ ...DEFAULT_ANSWERS, extraPeriods: 1, extraMinutes: 30, extraWhen: "before" }));
    expect(before[0]).toMatchObject({ periodNo: 1, startTime: "08:30", endTime: "09:00" });
    expect(before.filter((s) => !s.isBreak)).toHaveLength(9);
  });

  it("works out times by itself when the start time or a length changes", () => {
    const later = computeSlots("09:00", day());
    expect(later[0].startTime).toBe("09:00");
    const rows = updateRow(day(), 0, { minutes: 50 });
    const slots = computeSlots(DEFAULT_START, rows);
    expect(slots[0].endTime).toBe("09:20");
    expect(slots[1].startTime).toBe("09:20");
    expect(slots[9].endTime).toBe("14:55");
  });

  it("adds a period or a break after ANY row, not only after the second", () => {
    const withBreak = addRow(day(), 5, "break");
    expect(withBreak).toHaveLength(11);
    expect(withBreak[6]).toMatchObject({ kind: "break", minutes: 10 });
    const withPeriod = addRow(day(), 9, "period");
    expect(withPeriod[10]).toMatchObject({ kind: "period", minutes: 40 });
    const first = addRow(day(), -1, "break");
    expect(first[0].kind).toBe("break");
    expect(computeSlots(DEFAULT_START, withPeriod).filter((s) => !s.isBreak).map((s) => s.periodNo)).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9]);
  });

  it("deletes any row, closes the gap and renumbers periods", () => {
    const rows = removeRow(day(), 1);
    const slots = computeSlots(DEFAULT_START, rows);
    expect(slots).toHaveLength(9);
    expect(slots[1]).toMatchObject({ periodNo: 2, startTime: "09:10" });
    expect(slots.filter((s) => !s.isBreak).map((s) => s.periodNo)).toEqual([1, 2, 3, 4, 5, 6, 7]);
    expect(slots[8].endTime).toBe("14:05");
  });

  it("never deletes the last teaching period", () => {
    const one = buildRows({ ...DEFAULT_ANSWERS, periods: 1 });
    expect(removeRow(one, 0)).toEqual(one);
  });

  it("moves a row up or down and the times follow", () => {
    const rows = moveRow(day(), 3, -1);
    expect(rows[2].kind).toBe("break");
    const slots = computeSlots(DEFAULT_START, rows);
    expect(slots[2]).toMatchObject({ isBreak: true, startTime: "09:50", endTime: "10:05" });
    const same = day();
    expect(moveRow(same, 0, -1)).toBe(same);
  });

  it("explains problems in plain words", () => {
    const answers = validateAnswers({ ...DEFAULT_ANSWERS, periodMinutes: 5, periods: 20 });
    expect(answers.periodMinutes).toMatch(/10 to 120/);
    expect(answers.periods).toMatch(/1 to 12/);
    const bad = validateAnswers({ ...DEFAULT_ANSWERS, breaks: [{ after: 3, minutes: 15, label: "A" }, { after: 3, minutes: 15, label: "B" }, { after: 8, minutes: 2, label: "C" }] });
    expect(bad.break1After).toMatch(/already after/);
    expect(bad.break2After).toMatch(/before the last/);
    expect(bad.break2Minutes).toMatch(/5 to 120/);
    expect(validateAnswers(DEFAULT_ANSWERS)).toEqual({});
    expect(validateDay("", day()).start).toMatch(/time school starts/);
    expect(validateDay("08:30", []).rows).toMatch(/at least one period/);
    expect(validateDay("22:00", day()).rows).toMatch(/midnight/);
    expect(validateDay("08:30", updateRow(day(), 0, { minutes: 2 })).rows).toMatch(/5 to 180/);
    expect(validateDay("08:30", day())).toEqual({});
  });

  it("reads saved slots back into a start time and rows", () => {
    const back = rowsFromSlots(computeSlots("09:15", day()));
    expect(back.start).toBe("09:15");
    expect(back.rows.map((r) => [r.kind, r.minutes])).toEqual(day().map((r) => [r.kind, r.minutes]));
    expect(back.rows[3].label).toBe("Short break");
  });
});
