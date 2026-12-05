import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { TimetableGenerationPanel } from "./TimetableGenerationPanel";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const TENANT = "tenant-1",
  INST = "inst-1",
  SESSION = "session-1",
  SECTION = "section-1";
const allocations = [
  {
    subjectAllocationId: "allocation-1",
    institutionId: INST,
    courseOfferingId: "offering-1",
    sectionId: SECTION,
    subjectGroupId: null,
    staffAssignmentId: "assignment-1",
    status: "ACTIVE",
    createdAt: "",
    label: "Mathematics · Class 8A · Asha Rao",
  },
] as never;
const sections = [{ sectionId: SECTION, sectionName: "Class 8A" }] as never;
const feasibleRun = {
  generation_run_id: "run-1",
  status: "DRAFT",
  seed: 41027,
  placed_period_count: 4,
  unplaced_period_count: 0,
  report_json: { feasible: true, summary: "The draft was generated.", unplaced: [] },
};
const incompleteRun = {
  generation_run_id: "run-2",
  status: "DRAFT",
  seed: 41027,
  placed_period_count: 3,
  unplaced_period_count: 1,
  report_json: {
    feasible: false,
    summary: "The draft is incomplete.",
    unplaced: [
      {
        subjectName: "Mathematics",
        periodOrdinal: 4,
        reason:
          "No teacher-free period remains within the teacher's working days and availability.",
      },
    ],
  },
};

function renderPanel() {
  return render(
    <TimetableGenerationPanel
      tenantId={TENANT}
      institutionId={INST}
      academicSessionId={SESSION}
      allocations={allocations}
      sections={sections}
      onRefresh={vi.fn()}
    />,
  );
}

describe("TimetableGenerationPanel", () => {
  beforeEach(() => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/teachers"))
        return Promise.resolve({
          data: [
            {
              staff_profile_id: "staff-1",
              full_name: "Asha Rao",
              staff_assignment_id: "assignment-1",
              designation: "Teacher",
            },
          ],
        });
      return Promise.resolve({ data: [] });
    });
  });
  afterEach(() => {
    vi.clearAllMocks();
  });

  it("shows a plain reason for every unplaced period and blocks publication", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({ data: incompleteRun });
    renderPanel();
    await waitFor(() =>
      expect(screen.queryByText(/Loading timetable generation setup/)).not.toBeInTheDocument(),
    );
    for (let step = 0; step < 4; step++)
      fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    fireEvent.click(screen.getByRole("button", { name: "Generate draft timetable" }));
    expect(await screen.findByText(/No teacher-free period remains/)).toBeInTheDocument();
    const publish = screen.getByRole("button", { name: "Confirm and publish timetable" });
    expect(publish).toBeDisabled();
    expect(document.body.textContent).not.toMatch(/run-2|allocation-1|staff-1/);
  });

  it("persists substitute suggestions through a separate search request", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValue({
      data: [
        {
          suggestionId: "suggestion-internal",
          suggestionBatchId: "batch-internal",
          staffProfileId: "staff-2",
          fullName: "Ravi Kumar",
          designation: "Teacher",
          availability: "Available for this period",
        },
      ],
    });
    renderPanel();
    await waitFor(() =>
      expect(screen.queryByText(/Loading timetable generation setup/)).not.toBeInTheDocument(),
    );
    for (let step = 0; step < 3; step++)
      fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    fireEvent.change(screen.getByLabelText(/Absent teacher's subject allocation/), {
      target: { value: "allocation-1" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Find available substitutes" }));
    expect(await screen.findByText("Ravi Kumar")).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith(
      "/api/tenants/" + TENANT + "/academic/timetable/generation/substitute-suggestions",
      expect.objectContaining({
        institutionId: INST,
        subjectAllocationId: "allocation-1",
        periodNo: 1,
      }),
    );
    expect(document.body.textContent).not.toMatch(/suggestion-internal|batch-internal|staff-2/);
  });

  it("requires a separate Admin confirmation before publishing the generated draft", async () => {
    (api.post as ReturnType<typeof vi.fn>)
      .mockResolvedValueOnce({ data: feasibleRun })
      .mockResolvedValueOnce({ data: { ...feasibleRun, status: "PUBLISHED" } });
    renderPanel();
    await waitFor(() =>
      expect(screen.queryByText(/Loading timetable generation setup/)).not.toBeInTheDocument(),
    );
    for (let step = 0; step < 4; step++)
      fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    fireEvent.click(screen.getByRole("button", { name: "Generate draft timetable" }));
    await screen.findByText("The draft was generated.");
    fireEvent.click(screen.getByRole("button", { name: "Confirm and publish timetable" }));
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByText(/published timetable remains unchanged until you confirm/i),
    ).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Confirm publication" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(2));
    expect((api.post as ReturnType<typeof vi.fn>).mock.calls[1][0]).toContain(
      "/runs/run-1/publish",
    );
  });
});
