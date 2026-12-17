import { describe, expect, it } from "vitest";
import { formatTime, getLocalDateString, getLocalMonthStart } from "./dateUtils";

describe("formatTime (UX-32)", () => {
  it("drops seconds and shows 12-hour time with am/pm", () => {
    expect(formatTime("09:00:00")).toBe("9:00 am");
    expect(formatTime("13:45:00")).toBe("1:45 pm");
    expect(formatTime("00:05")).toBe("12:05 am");
    expect(formatTime("12:30")).toBe("12:30 pm");
  });
  it("returns the input unchanged when it is not a recognisable time", () => {
    expect(formatTime("not a time")).toBe("not a time");
    expect(formatTime("")).toBe("—");
    expect(formatTime(null)).toBe("—");
  });
});

describe("dateUtils (EDU-UX-010, EDU-UX-030)", () => {
  it("formats local calendar date consistently", () => {
    // 2026-11-20 at 01:30 AM local time
    const testDate = new Date(2026, 10, 20, 1, 30, 0); // Month is 0-indexed, 10 = November
    expect(getLocalDateString(testDate)).toBe("2026-11-20");
    expect(getLocalMonthStart(testDate)).toBe("2026-11-01");
  });

  it("formats first day of month and leap years accurately", () => {
    const leapDate = new Date(2024, 1, 29, 23, 59, 59); // Feb 29, 2024
    expect(getLocalDateString(leapDate)).toBe("2024-02-29");
    expect(getLocalMonthStart(leapDate)).toBe("2024-02-01");
  });
});
