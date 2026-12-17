import { describe, expect, it } from "vitest";
import { appliesOn, localToday, startInside } from "./timetableDates";

describe("timetableDates", () => {
  it("uses the local calendar day, not UTC", () => {
    expect(localToday(new Date(2027, 0, 5, 0, 30))).toBe("2027-01-05");
  });

  it("keeps the start date inside the school year", () => {
    expect(startInside("2026-05-01", "2026-06-01", "2027-03-31")).toBe("2026-06-01");
    expect(startInside("2027-05-01", "2026-06-01", "2027-03-31")).toBe("2027-03-31");
    expect(startInside("2026-09-01", "2026-06-01", "2027-03-31")).toBe("2026-09-01");
  });

  it("shows only the published version that applies on the day", () => {
    const ended = { status: "PUBLISHED", valid_from: "2027-01-01", valid_to: "2027-01-04" };
    const current = { status: "PUBLISHED", valid_from: "2027-01-05", valid_to: null };
    expect(appliesOn(ended, "2027-01-06")).toBe(false);
    expect(appliesOn(current, "2027-01-06")).toBe(true);
    expect(appliesOn(ended, "2027-01-04")).toBe(true);
    expect(appliesOn(current, "2027-01-04")).toBe(false);
  });

  it("always keeps drafts visible", () => {
    expect(appliesOn({ status: "DRAFT", valid_from: "2099-01-01" }, "2027-01-06")).toBe(true);
  });
});
