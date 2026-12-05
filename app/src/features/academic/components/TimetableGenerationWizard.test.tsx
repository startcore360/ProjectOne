import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { TimetableGenerationPanel } from "./TimetableGenerationPanel";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

describe("TimetableGenerationWizard", () => {
  const props = {
    tenantId: "tenant-1",
    institutionId: "institution-1",
    academicSessionId: "session-1",
    allocations: [
      {
        subjectAllocationId: "allocation-1",
        sectionId: "section-1",
        subjectGroupId: null,
        status: "ACTIVE",
        label: "Mathematics · Class 8A · Asha Rao",
      },
    ] as never,
    sections: [{ sectionId: "section-1", sectionName: "Class 8A" }] as never,
    onRefresh: vi.fn(),
  };
  beforeEach(() => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/teachers")
        ? Promise.resolve({
            data: [
              {
                staff_profile_id: "staff-1",
                full_name: "Asha Rao",
                staff_assignment_id: "assignment-1",
                designation: "Teacher",
              },
            ],
          })
        : Promise.resolve({ data: [] }),
    );
  });
  afterEach(() => vi.clearAllMocks());

  it("guides the user through all six setup and review steps", async () => {
    render(<TimetableGenerationPanel {...props} />);
    expect(await screen.findByText("1. Weekly subject requirements")).toBeInTheDocument();
    const steps = [
      "2. Teacher availability",
      "3. Fixed periods and blocked time",
      "4. Substitute planning",
      "5. Generate a draft",
      "6. Review, adjust and publish",
    ];
    for (const heading of steps) {
      fireEvent.click(screen.getByRole("button", { name: "Continue" }));
      expect(await screen.findByText(heading)).toBeInTheDocument();
    }
    expect(screen.getByText("Step 6 of 6")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Continue" })).not.toBeInTheDocument();
  });

  it("fills in every teacher's availability automatically and shows what is blocked", async () => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/teachers"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "staff-1",
              full_name: "Asha Rao",
              staff_assignment_id: "a1",
              designation: "Teacher",
            },
          ],
        });
      if (url.endsWith("/teacher-availability/overview"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "staff-1",
              full_name: "Asha Rao",
              designation: "Teacher",
              source: "AUTOMATIC",
              working_days: [1, 2, 3, 4, 5],
              unavailable_slots: [],
              max_periods_per_day: 6,
              max_periods_per_week: 30,
              leave: [{ from: "2026-12-10", to: "2026-12-12" }],
              periods_by_day: { "1": 3 },
            },
            {
              staff_profile_id: "staff-2",
              full_name: "Ravi Kumar",
              designation: "Teacher",
              source: "SAVED",
              working_days: [1, 2, 3, 4, 5, 6],
              unavailable_slots: [
                { dayOfWeek: 2, periodNo: 3 },
                { dayOfWeek: 2, periodNo: 4 },
              ],
              max_periods_per_day: 5,
              max_periods_per_week: 25,
              leave: [],
              periods_by_day: {},
            },
          ],
        });
      return Promise.resolve({ data: [] });
    });
    render(<TimetableGenerationPanel {...props} />);
    await screen.findByText("1. Weekly subject requirements");
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(await screen.findByText("Asha Rao", { selector: "strong" })).toBeInTheDocument();
    expect(
      screen.getByRole("list", { name: "What the availability marks mean" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Ravi Kumar", { selector: "strong" })).toBeInTheDocument();
    expect(screen.getByText(/On leave: 10 Dec – 12 Dec/)).toBeInTheDocument();
    expect(screen.getByText("2 blocked")).toBeInTheDocument();
    expect(screen.getByText("3 teaching")).toBeInTheDocument();
    expect(screen.getByText("Automatic")).toBeInTheDocument();
    expect(screen.getByText("Saved by you")).toBeInTheDocument();
    // Asha does not work Saturday (off); Ravi does.
    expect(screen.getAllByText("Off")).toHaveLength(1);
  });
});
