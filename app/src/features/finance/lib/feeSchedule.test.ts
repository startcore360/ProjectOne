import { describe, expect, it } from "vitest";
import { addMonths, dueDates, equalPlan, isoDay, nextWorkingDay, offReason, planProblem, scheduleFor, splitByShares, splitPaise, toPaise, type OffDays } from "./feeSchedule";

describe("feeSchedule", () => {
  it("splits a total equally and puts leftover paise on the last part", () => {
    expect(splitPaise(toPaise(10000), 3)).toEqual([333333, 333333, 333334]);
    expect(splitPaise(toPaise(30000), 3)).toEqual([1000000, 1000000, 1000000]);
    expect(splitPaise(100, 0)).toEqual([]);
  });

  it("splits by percentage shares and always adds up to the total", () => {
    const parts = splitByShares(toPaise(30001), [50, 25, 25]);
    expect(parts.reduce((a, b) => a + b, 0)).toBe(toPaise(30001));
    expect(parts).toEqual([1500050, 750025, 750025]);
  });

  it("adds months and keeps month-end dates valid", () => {
    expect(addMonths("2027-01-31", 1)).toBe("2027-02-28");
    expect(addMonths("2028-01-31", 1)).toBe("2028-02-29");
    expect(addMonths("2027-11-15", 3)).toBe("2028-02-15");
    expect(dueDates("2027-06-01", 3, 3)).toEqual(["2027-06-01", "2027-09-01", "2027-12-01"]);
  });

  it("builds an equal plan whose shares add up to 100%", () => {
    const plan = equalPlan("2027-06-01", 3, 3);
    expect(plan.map((p) => p.dueDate)).toEqual(["2027-06-01", "2027-09-01", "2027-12-01"]);
    expect(planProblem(plan)).toBe("");
    expect(scheduleFor(toPaise(30000), plan, true).map((p) => p.amount)).toEqual([10000, 10000, 10000]);
    expect(scheduleFor(toPaise(10000), plan, true).map((p) => p.amount)).toEqual([3333.33, 3333.33, 3333.34]);
  });

  it("explains plan problems in plain words", () => {
    expect(planProblem([])).toMatch(/how many instalments/);
    expect(planProblem([{ dueDate: "2027-06-01", share: "60" }, { dueDate: "2027-05-01", share: "40" }])).toMatch(/after the one before/);
    expect(planProblem([{ dueDate: "2027-06-01", share: "60" }, { dueDate: "2027-07-01", share: "30" }])).toMatch(/add up to 90%/);
  });

  // 2027-01-31 is a Sunday; 2027-02-01 a Monday; 2027-02-13 the 2nd Saturday of February.
  const off: OffDays = {
    weeklyOff: [{ dayOfWeek: 7, occurrence: "ALL", dayType: "OFF" }, { dayOfWeek: 6, occurrence: "EVEN", dayType: "OFF" },
      { dayOfWeek: 5, occurrence: "ALL", dayType: "HALF_DAY" }],
    holidays: [{ title: "Republic Day", startDate: "2027-01-26", endDate: "2027-01-26" }],
  };

  it("knows weekly offs, alternate Saturdays and holidays, but not half days", () => {
    expect(offReason("2027-01-31", off)).toBe("weekly off");
    expect(offReason("2027-02-13", off)).toBe("weekly off");
    expect(offReason("2027-02-06", off)).toBe("");
    expect(offReason("2027-02-05", off)).toBe("");
    expect(offReason("2027-01-26", off)).toBe("holiday: Republic Day");
    expect(offReason("2027-01-26", null)).toBe("");
  });

  it("moves a due date on an off day to the next working day", () => {
    expect(nextWorkingDay("2027-01-31", off)).toEqual({ date: "2027-02-01", why: "weekly off" });
    expect(nextWorkingDay("2027-02-01", off)).toEqual({ date: "2027-02-01", why: "" });
    const plan = equalPlan("2026-12-31", 2, 1, off);
    expect(plan.map((p) => p.dueDate)).toEqual(["2026-12-31", "2027-02-01"]);
    expect(plan[1]).toMatchObject({ movedFrom: "2027-01-31", movedWhy: "weekly off" });
    expect(planProblem(plan)).toBe("");
  });

  it("accepts only plain dates", () => {
    expect(isoDay("2026-06-01T00:00:00Z")).toBe("2026-06-01");
    expect(isoDay(1780272000000)).toBe("");
    expect(isoDay(undefined)).toBe("");
  });
});
