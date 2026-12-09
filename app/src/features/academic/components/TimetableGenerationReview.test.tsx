import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { TimetableGenerationPanel } from "./TimetableGenerationPanel";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const draft = {
  generation_run_id: "run-internal",
  status: "DRAFT",
  seed: 41027,
  placed_period_count: 2,
  unplaced_period_count: 0,
  report_json: { feasible: true, summary: "The draft is complete.", unplaced: [] },
  slots: [
    {
      timetable_slot_id: "slot-internal-1",
      section_id: "section-internal-1",
      subject_group_id: null,
      teacher_id: "staff-internal-1",
      room_id: "room-internal-1",
      subject_name: "Mathematics",
      target_name: "Class 8A",
      teacher_name: "Asha Rao",
      room_name: "Room 12",
      day_of_week: 1,
      period_no: 1,
      start_time: "09:00:00",
      end_time: "10:00:00",
      status: "DRAFT",
    },
    {
      timetable_slot_id: "slot-internal-2",
      section_id: "section-internal-2",
      subject_group_id: null,
      teacher_id: "staff-internal-2",
      room_id: "room-internal-2",
      subject_name: "Science",
      target_name: "Class 8B",
      teacher_name: "Ravi Kumar",
      room_name: "Laboratory",
      day_of_week: 2,
      period_no: 2,
      start_time: "10:00:00",
      end_time: "11:00:00",
      status: "DRAFT",
    },
  ],
};
const props = {
  tenantId: "tenant-1",
  institutionId: "institution-1",
  academicSessionId: "session-1",
  allocations: [
    {
      subjectAllocationId: "allocation-internal",
      sectionId: "section-1",
      subjectGroupId: null,
      status: "ACTIVE",
      label: "Mathematics · Class 8A · Asha Rao",
    },
  ] as never,
  sections: [{ sectionId: "section-1", sectionName: "Class 8A" }] as never,
  onRefresh: vi.fn(),
};

describe("TimetableGenerationReview", () => {
  beforeEach(() => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/teachers")
        ? Promise.resolve({
            data: [
              {
                staff_profile_id: "staff-internal",
                full_name: "Asha Rao",
                staff_assignment_id: "assignment-internal",
                designation: "Teacher",
              },
            ],
          })
        : Promise.resolve({ data: [] }),
    );
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: draft });
    (api.put as ReturnType<typeof vi.fn>).mockResolvedValue({ data: draft });
  });
  afterEach(() => vi.clearAllMocks());

  it("lists named periods and swaps them through the clash-checked endpoint", async () => {
    render(<TimetableGenerationPanel {...props} />);
    await waitFor(() =>
      expect(screen.queryByText(/Loading timetable generation setup/)).not.toBeInTheDocument(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Next: make the timetable" }));
    fireEvent.click(screen.getByRole("button", { name: "Make timetable" }));
    expect(await screen.findByText("2 of 2 periods placed")).toBeInTheDocument();
    // The draft is checked in the weekly grid; swapping is folded away and lists named periods.
    fireEvent.click(screen.getByText("Swap two periods"));
    expect(
      screen.getAllByText(/Mathematics · Class 8A · Monday period 1/).length,
    ).toBeGreaterThan(0);
    expect(document.body.textContent).not.toMatch(
      /run-internal|slot-internal|allocation-internal|staff-internal/,
    );

    fireEvent.change(screen.getByLabelText(/First period/), {
      target: { value: "slot-internal-1" },
    });
    fireEvent.change(screen.getByLabelText(/Second period/), {
      target: { value: "slot-internal-2" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Swap" }));
    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith(
        "/api/tenants/tenant-1/academic/timetable/generation/runs/run-internal/swap",
        { firstSlotId: "slot-internal-1", secondSlotId: "slot-internal-2" },
        { params: { institutionId: "institution-1" } },
      ),
    );
  });
});
