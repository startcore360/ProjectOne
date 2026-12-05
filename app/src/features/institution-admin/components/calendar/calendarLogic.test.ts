import { describe, expect, it } from "vitest";
import type { WeeklyOffRuleItem } from "../../api/institutionService";
import {
  choiceForWeekday,
  dayKind,
  isoWeekday,
  itemsOnDay,
  monthGrid,
  planCopyLastYear,
  planHolidays,
  planPattern,
  shiftYear,
} from "./calendarLogic";

const rule = (over: Partial<WeeklyOffRuleItem>): WeeklyOffRuleItem => ({
  weeklyOffRuleId: "r1",
  institutionId: "i1",
  dayOfWeek: 7,
  occurrence: "ALL",
  dayType: "OFF",
  effectiveFrom: "2026-06-01",
  ...over,
});

describe("month grid", () => {
  it("is always 42 days starting on a Monday and covers the whole month", () => {
    const grid = monthGrid(2026, 12);
    expect(grid).toHaveLength(42);
    expect(isoWeekday(grid[0].iso)).toBe(1);
    expect(grid.filter((d) => d.inMonth)).toHaveLength(31);
  });
});

describe("items on a day", () => {
  it("shows a multi-day item on each of its days", () => {
    const items = [{ kind: "EVENT", title: "Camp", startDate: "2026-12-10", endDate: "2026-12-12", sourceId: "a", editable: true, eventType: "LOCAL_EVENT", detail: null }] as never;
    expect(itemsOnDay(items, "2026-12-11")).toHaveLength(1);
    expect(itemsOnDay(items, "2026-12-13")).toHaveLength(0);
  });
});

describe("weekly pattern", () => {
  it("Sunday off every week", () => {
    expect(dayKind([rule({})], "2026-12-06")).toBe("OFF");
    expect(dayKind([rule({})], "2026-12-07")).toBe("WORKING");
  });

  it("a half-day Saturday is a half day, not a day off", () => {
    expect(dayKind([rule({ dayOfWeek: 6, dayType: "HALF_DAY" })], "2026-12-05")).toBe("HALF_DAY");
  });

  it("alternate Saturdays: 2nd and 4th off, the others work", () => {
    const rules = [rule({ dayOfWeek: 6, occurrence: "EVEN" })];
    expect(dayKind(rules, "2026-12-05")).toBe("WORKING"); // 1st Saturday
    expect(dayKind(rules, "2026-12-12")).toBe("OFF"); // 2nd
    expect(dayKind(rules, "2026-12-19")).toBe("WORKING"); // 3rd
  });

  it("a rule does not apply before it starts", () => {
    expect(dayKind([rule({ effectiveFrom: "2027-01-01" })], "2026-12-06")).toBe("WORKING");
  });

  it("an old rule with no kind is read as a day off", () => {
    expect(dayKind([rule({ dayType: undefined as never })], "2026-12-06")).toBe("OFF");
  });

  it("reads saved rules as one choice per weekday", () => {
    expect(choiceForWeekday([], 6)).toBe("WORKING");
    expect(choiceForWeekday([rule({ dayOfWeek: 6, dayType: "HALF_DAY" })], 6)).toBe("HALF_DAY");
    expect(choiceForWeekday([rule({ dayOfWeek: 6, occurrence: "ODD" })], 6)).toBe("ODD_OFF");
  });

  it("plans only the weekdays that changed", () => {
    const saved = [rule({ weeklyOffRuleId: "sat", dayOfWeek: 6 })];
    const changes = planPattern({ 6: "HALF_DAY", 7: "OFF" }, saved, "i1", "2026-06-01");
    const sat = changes.find((c) => c.weekday === 6)!;
    expect(sat.action).toBe("save");
    expect(sat.action === "save" && sat.deleteIds).toEqual(["sat"]);
    expect(sat.action === "save" && sat.rule.dayType).toBe("HALF_DAY");
    expect(changes.find((c) => c.weekday === 7)!.action).toBe("save");
    expect(changes.find((c) => c.weekday === 1)!.action).toBe("none");
  });

  it("choosing a working day removes the rule", () => {
    const changes = planPattern({ 7: "WORKING" }, [rule({ weeklyOffRuleId: "sun" })], "i1", "2026-06-01");
    const sun = changes.find((c) => c.weekday === 7)!;
    expect(sun.action).toBe("clear");
  });
});

describe("holidays", () => {
  it("adds ticked standard holidays for the year and skips ones that already exist", () => {
    const { items } = planHolidays(2027, ["republic", "independence"], "", [
      { title: "Republic Day", startDate: "2027-01-26", endDate: "2027-01-26" },
    ]);
    expect(items.map((i) => [i.name, i.exists])).toEqual([
      ["Republic Day", true],
      ["Independence Day", false],
    ]);
  });

  it("reads typed holidays, with a single date or a range, and reports lines it cannot read", () => {
    const { items, problems } = planHolidays(2026, [], "Diwali, 2026-11-08\nSummer break, 2027-05-01 to 2027-05-31\nnonsense", []);
    expect(items).toHaveLength(2);
    expect(items[1]).toMatchObject({ name: "Summer break", startDate: "2027-05-01", endDate: "2027-05-31" });
    expect(problems).toHaveLength(1);
  });

  it("rejects a range that ends before it starts", () => {
    expect(planHolidays(2026, [], "Break, 2026-05-10 to 2026-05-01", []).problems).toHaveLength(1);
  });

  it("copies last year's holidays one year ahead and clamps Feb 29", () => {
    expect(shiftYear("2028-02-29", 1)).toBe("2029-02-28");
    const plan = planCopyLastYear([{ title: "Holi", startDate: "2026-03-04", endDate: "2026-03-04" }], []);
    expect(plan[0]).toMatchObject({ startDate: "2027-03-04", exists: false });
  });
});
