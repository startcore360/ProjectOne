import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { WeeklyPeriodsGrid } from "./WeeklyPeriodsGrid";
import type { GridAllocation } from "./weeklyPeriods";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), put: vi.fn() } }));

const row = (over: Partial<GridAllocation>): GridAllocation => ({
  subject_allocation_id: "a1",
  section_id: "sA",
  subject_group_id: null,
  class_id: "c1",
  class_name: "UKG",
  section_name: "A",
  subject_id: "maths",
  subject_name: "Maths",
  teacher_name: "Asha Rao",
  periods_per_week: null,
  max_per_day: null,
  needs_double_period: false,
  preferred_part_of_day: "ANY",
  required_room_kind: null,
  periods_in_week: 30,
  ...over,
});

const rows = [
  row({}),
  row({ subject_allocation_id: "a2", teacher_name: "Divya Shetty" }),
  row({ subject_allocation_id: "a3", subject_id: "eng", subject_name: "English", teacher_name: "Ravi Kumar" }),
  row({ subject_allocation_id: "a4", section_id: "sB", section_name: "B", subject_id: "maths", teacher_name: "Kavitha Iyer" }),
];

const renderGrid = () =>
  render(<WeeklyPeriodsGrid tenantId="t" institutionId="i" academicSessionId="y" onSaved={vi.fn()} />);

describe("WeeklyPeriodsGrid", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
    vi.mocked(api.get).mockResolvedValue({ data: rows });
    vi.mocked(api.put).mockResolvedValue({ data: [] });
  });

  it("explains what to do and shows sections × subjects with a dash where a subject is not taught", async () => {
    renderGrid();
    expect(await screen.findByText("How to fill this in")).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Maths" })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "English" })).toBeInTheDocument();
    expect(screen.getByTitle("This section does not learn this subject")).toBeInTheDocument();
  });

  it("shares a subject's periods between its teachers and shows what is left in the week", async () => {
    renderGrid();
    fireEvent.change(await screen.findByLabelText("Periods a week of Maths in A"), { target: { value: "7" } });
    expect(screen.getByRole("button", { name: /Share Maths in A/ })).toHaveTextContent("Asha 4 · Divya 3");
    expect(screen.getByText("7/30 used")).toBeInTheDocument();
    expect(screen.getByText("23 left")).toBeInTheDocument();
    expect(screen.getByText("0/30 used")).toBeInTheDocument();
  });

  it("the guide can be closed and opened again", async () => {
    window.localStorage.clear();
    renderGrid();
    fireEvent.click(await screen.findByRole("button", { name: "Close the guide" }));
    expect(screen.queryByText("Choose a class.")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "How to fill this in" }));
    expect(screen.getByText("Choose a class.")).toBeInTheDocument();
  });

  it("copies the first section to the others", async () => {
    renderGrid();
    fireEvent.change(await screen.findByLabelText("Periods a week of Maths in A"), { target: { value: "6" } });
    fireEvent.click(screen.getByRole("button", { name: "Copy A to all sections" }));
    expect(screen.getByLabelText("Periods a week of Maths in B")).toHaveValue(6);
  });

  it("leaves a teacher out and saves everything in one call", async () => {
    renderGrid();
    fireEvent.change(await screen.findByLabelText("Periods a week of Maths in A"), { target: { value: "6" } });
    fireEvent.click(screen.getByRole("button", { name: /Share Maths in A/ }));
    fireEvent.click(screen.getAllByRole("button", { name: "Leave out" })[1]);
    fireEvent.change(screen.getByLabelText("Asha Rao"), { target: { value: "6" } });
    fireEvent.click(screen.getByRole("button", { name: "Use 6 periods a week" }));
    expect(screen.getByRole("button", { name: /Share Maths in A/ })).toHaveTextContent("Asha 6 · Divya out");
    fireEvent.click(screen.getByRole("button", { name: "Save all" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledTimes(1));
    const body = vi.mocked(api.put).mock.calls[0][1] as { items: { subjectAllocationId: string; periodsPerWeek: number }[] };
    expect(body.items).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ subjectAllocationId: "a1", periodsPerWeek: 6 }),
        expect.objectContaining({ subjectAllocationId: "a2", periodsPerWeek: 0 }),
      ]),
    );
  });

  it("blocks saving when a section needs more periods than its week has", async () => {
    renderGrid();
    fireEvent.change(await screen.findByLabelText("Periods a week of Maths in A"), { target: { value: "25" } });
    fireEvent.change(screen.getByLabelText("Periods a week of English in A"), { target: { value: "10" } });
    expect(screen.getByText("5 too many")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save all" })).toBeDisabled();
  });
});
