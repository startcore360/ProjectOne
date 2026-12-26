import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { CollegePeriodTimings } from "./CollegePeriodTimings";
import { institutionService, type ProgramItem } from "../../api/institutionService";

const access = vi.hoisted(() => ({ allowed: true }));
vi.mock("../../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({ can: () => access.allowed, permissions: { allowedActions: [] } }),
}));
vi.mock("../../api/institutionService", () => ({
  institutionService: {
    listAcademicSessions: vi.fn(),
    listPeriodStructures: vi.fn(),
    listProgramYears: vi.fn(),
    listSemesters: vi.fn(),
    getPeriodTemplate: vi.fn(),
    createPeriodStructure: vi.fn(),
    updatePeriodStructure: vi.fn(),
    previewPeriodStructureCopy: vi.fn(),
    copyPreviousYearPeriodStructures: vi.fn(),
  },
}));

const service = vi.mocked(institutionService);
const programs = [{ programId: "p1", programName: "BSc", status: "ACTIVE" } as ProgramItem];
const session = { academicSessionId: "s1", sessionLabel: "2026-27", status: "ACTIVE" };
const slot = (slotOrder: number, periodNo: number | null, startTime: string, endTime: string) => ({
  slotOrder,
  periodNo,
  startTime,
  endTime,
  isBreak: periodNo === null,
  breakLabel: periodNo === null ? "Lunch" : null,
});
const template = [slot(1, 1, "08:00", "08:50"), slot(2, null, "08:50", "09:30")];

const show = () =>
  render(
    <MemoryRouter>
      <CollegePeriodTimings tenantId="t1" institutionId="i1" programs={programs} />
    </MemoryRouter>,
  );

const openAdd = async () => {
  show();
  fireEvent.click(await screen.findByRole("button", { name: "Add period timings" }));
  return within(screen.getByRole("dialog"));
};
const set = (element: HTMLElement, value: string) => fireEvent.change(element, { target: { value } });

beforeEach(() => {
  vi.clearAllMocks();
  access.allowed = true;
  service.listAcademicSessions.mockResolvedValue([session] as never);
  service.listPeriodStructures.mockResolvedValue([]);
  service.listProgramYears.mockResolvedValue([{ programYearId: "y2", yearNumber: 2, label: "Year 2" }] as never);
  service.listSemesters.mockResolvedValue([{ semesterId: "m3", label: "Semester 3" }] as never);
  service.getPeriodTemplate.mockResolvedValue(template);
  service.createPeriodStructure.mockResolvedValue({} as never);
});

describe("CollegePeriodTimings", () => {
  const saved = {
    periodStructureId: "ps1",
    name: "BSc - Year 2",
    academicSessionId: "s1",
    programId: "p1",
    programName: "BSc",
    programYearId: "y2",
    semesterId: null,
    workingDays: [1, 2, 3, 4, 5, 6],
    slots: template,
  };

  it("lists the saved timings", async () => {
    service.listPeriodStructures.mockResolvedValue([saved] as never);
    show();
    expect(await screen.findByText("Year 2")).toBeInTheDocument();
    expect(screen.getByText("BSc")).toBeInTheDocument();
    expect(screen.getByText("Mon to Sat")).toBeInTheDocument();
    expect(screen.getByText("1 period + 1 break")).toBeInTheDocument();
    expect(screen.getByText("08:00 – 09:30")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Edit BSc/ })).toBeInTheDocument();
  });

  it("hides the actions for a view-only user", async () => {
    access.allowed = false;
    service.listPeriodStructures.mockResolvedValue([saved] as never);
    show();
    expect(await screen.findByText("BSc")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Edit|Add|Copy/ })).not.toBeInTheDocument();
  });

  it("adds timings from the College standard template", async () => {
    const dialog = await openAdd();
    set(dialog.getByLabelText("Program"), "p1");
    fireEvent.click(dialog.getByRole("button", { name: "Start from College standard" }));
    await waitFor(() => expect(dialog.getByLabelText("Break name 2")).toHaveValue("Lunch"));
    fireEvent.click(dialog.getByRole("button", { name: "Save timings" }));
    await waitFor(() => expect(service.createPeriodStructure).toHaveBeenCalled());
    expect(service.getPeriodTemplate).toHaveBeenCalledWith("t1", "i1", "COLLEGE_STANDARD");
    expect(service.createPeriodStructure).toHaveBeenCalledWith("t1", "i1", {
      academicSessionId: "s1",
      name: "BSc - All years",
      workingDays: [1, 2, 3, 4, 5, 6],
      programId: "p1",
      programYearId: null,
      semesterId: null,
      slots: template,
    });
  });

  it.each([
    ["One year", "Year", "y2", { programYearId: "y2", semesterId: null }],
    ["One semester", "Semester", "m3", { programYearId: null, semesterId: "m3" }],
  ])("sends only the chosen override for %s", async (radio, field, value, expected) => {
    const dialog = await openAdd();
    set(dialog.getByLabelText("Program"), "p1");
    fireEvent.click(dialog.getByRole("radio", { name: radio }));
    await waitFor(() => expect(dialog.getByLabelText(field)).toBeEnabled());
    set(dialog.getByLabelText(field), value);
    set(dialog.getByLabelText("Start 1"), "09:00");
    set(dialog.getByLabelText("End 1"), "09:50");
    fireEvent.click(dialog.getByRole("button", { name: "Save timings" }));
    await waitFor(() => expect(service.createPeriodStructure).toHaveBeenCalled());
    expect(service.createPeriodStructure.mock.calls[0][2]).toMatchObject(expected);
  });

  it("blocks overlapping slots and shows server errors", async () => {
    const dialog = await openAdd();
    set(dialog.getByLabelText("Program"), "p1");
    set(dialog.getByLabelText("Start 1"), "09:00");
    set(dialog.getByLabelText("End 1"), "09:50");
    fireEvent.click(dialog.getByRole("button", { name: "Add row" }));
    set(dialog.getByLabelText("Start 2"), "09:30");
    set(dialog.getByLabelText("End 2"), "10:20");
    fireEvent.click(dialog.getByRole("button", { name: "Save timings" }));
    expect(await dialog.findByText(/Start at 09:50 or later/)).toBeInTheDocument();
    expect(service.createPeriodStructure).not.toHaveBeenCalled();

    service.createPeriodStructure.mockRejectedValue(new Error("boom"));
    set(dialog.getByLabelText("Start 2"), "09:50");
    fireEvent.click(dialog.getByRole("button", { name: "Save timings" }));
    await waitFor(() => expect(service.createPeriodStructure).toHaveBeenCalled());
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("previews and confirms the copy from last year", async () => {
    service.previewPeriodStructureCopy.mockResolvedValue({ copied: ["BSc"], skipped: [] });
    service.copyPreviousYearPeriodStructures.mockResolvedValue({ copied: ["BSc"], skipped: [] });
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Copy last year's timings" }));
    fireEvent.click(await screen.findByRole("button", { name: "Copy now" }));
    expect(await screen.findByText("Copied 1 from last year.")).toBeInTheDocument();
    expect(service.copyPreviousYearPeriodStructures).toHaveBeenCalledWith("t1", "i1", "s1");
  });

  it("shows the empty state", async () => {
    show();
    expect(await screen.findByText("No period timings yet")).toBeInTheDocument();
  });

  it("asks for a current academic year", async () => {
    service.listAcademicSessions.mockResolvedValue([{ ...session, status: "PLANNED" }] as never);
    show();
    expect(await screen.findByText(/There is no current academic year/)).toBeInTheDocument();
  });

  it("shows the error and retries", async () => {
    service.listPeriodStructures.mockRejectedValueOnce(new Error("down"));
    show();
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    expect(await screen.findByText("No period timings yet")).toBeInTheDocument();
  });
});
