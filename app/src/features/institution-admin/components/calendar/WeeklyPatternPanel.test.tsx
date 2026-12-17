import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it } from "vitest";
import type { WeeklyOffRuleItem } from "../../api/institutionService";
import { WeeklyPatternPanel } from "./WeeklyPatternPanel";

const saturdayHalf: WeeklyOffRuleItem = {
  weeklyOffRuleId: "w1",
  institutionId: "i1",
  dayOfWeek: 6,
  occurrence: "ALL",
  dayType: "HALF_DAY",
  halfDayPeriods: 5,
  effectiveFrom: "2026-01-01",
};

const renderPanel = (rules: WeeklyOffRuleItem[]) =>
  render(
    <MemoryRouter>
      <WeeklyPatternPanel tenantId="t1" institutionId="i1" rules={rules} effectiveFrom="2026-01-01" canEdit onSaved={() => {}} />
    </MemoryRouter>,
  );

describe("WeeklyPatternPanel", () => {
  it("warns about timetable periods a half day now rules out, without deleting them", () => {
    renderPanel([{ ...saturdayHalf, periodsAffected: 6 }]);
    expect(screen.getByText(/6 timetable periods fall on Saturday after period 5/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Move or remove them in the timetable" })).toHaveAttribute("href", "/academic/timetable");
  });

  it("says nothing when no period is affected", () => {
    renderPanel([{ ...saturdayHalf, periodsAffected: 0 }]);
    expect(screen.queryByText(/timetable period/)).not.toBeInTheDocument();
  });
});
