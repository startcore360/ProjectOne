import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { academicService, type CoverageRow, type SubjectAllocationCoverage } from "../../api/academicService";
import { SubjectCoveragePanel } from "./SubjectCoveragePanel";

vi.mock("../../api/academicService", () => ({
  academicService: { getSubjectAllocationCoverage: vi.fn() },
}));

const row = (over: Partial<CoverageRow>): CoverageRow => ({
  classId: "c5",
  className: "Grade 5",
  sectionId: "s-a",
  sectionName: "A",
  courseOfferingId: "o-maths",
  subjectId: "sub-maths",
  subjectCode: "MAT",
  subjectName: "Mathematics",
  assigned: false,
  teachers: [],
  ...over,
});

const coverage: SubjectAllocationCoverage = {
  academicSessionId: "y1",
  sessionLabel: "2026-27",
  slotsNeeded: 2,
  slotsFilled: 1,
  rows: [
    row({
      assigned: true,
      teachers: [
        { subjectAllocationId: "a1", staffAssignmentId: "sa1", fullName: "Priya Nair", staffCode: "T012", teacherActive: true },
      ],
    }),
    row({ courseOfferingId: "o-sci", subjectId: "sub-sci", subjectCode: "SCI", subjectName: "Science" }),
  ],
  otherAllocations: [],
};

const renderPanel = (onAssign = vi.fn(), canAllocate = true) =>
  render(<SubjectCoveragePanel tenantId="t-1" institutionId="i-1" canAllocate={canAllocate} onAssign={onAssign} />);

describe("SubjectCoveragePanel", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows a grid: sections as rows, subjects as columns, teacher names in the cells", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue(coverage);
    renderPanel();
    expect(await screen.findByText("2026-27: 1 of 2 filled. 1 still need a teacher. Click a cell to change its teachers.")).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Mathematics" })).toBeInTheDocument();
    expect(screen.getByRole("columnheader", { name: "Science" })).toBeInTheDocument();
    expect(screen.getByText("Grade 5 · A")).toBeInTheDocument();
    expect(screen.getByText("Priya Nair")).toHaveAttribute("title", "Staff code: T012");
    expect(screen.getByRole("button", { name: "Sections with gaps (1)" })).toHaveAttribute("aria-pressed", "true");
  });

  it("an empty cell's + Add opens the teachers window for that subject", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue(coverage);
    const onChangeTeacher = vi.fn();
    render(
      <SubjectCoveragePanel tenantId="t-1" institutionId="i-1" canAllocate onAssign={vi.fn()} onChangeTeacher={onChangeTeacher} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: "Add a teacher for Science in Grade 5 · A" }));
    expect(onChangeTeacher).toHaveBeenCalledWith(expect.objectContaining({ courseOfferingId: "o-sci", sectionId: "s-a" }));
  });

  it("clicking a filled cell opens its teachers to change or remove", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue(coverage);
    const onChangeTeacher = vi.fn();
    render(
      <SubjectCoveragePanel tenantId="t-1" institutionId="i-1" canAllocate onAssign={vi.fn()} onChangeTeacher={onChangeTeacher} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Change the teachers for Mathematics in Grade 5 · A/ }));
    expect(onChangeTeacher).toHaveBeenCalledWith(expect.objectContaining({ subjectName: "Mathematics" }));
  });

  it("shows a dash where the class does not learn the subject", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue({
      ...coverage,
      rows: [...coverage.rows, row({ sectionId: "s-b", sectionName: "B", assigned: true, teachers: coverage.rows[0].teachers })],
    });
    renderPanel();
    fireEvent.click(await screen.findByRole("button", { name: "All sections (2)" }));
    expect(screen.getByText("Grade 5 · B")).toBeInTheDocument();
    expect(screen.getByTitle("This class does not learn this subject")).toBeInTheDocument();
  });

  it("flags a subject with more than 3 teachers", async () => {
    const t = (n: number) => ({ subjectAllocationId: `a${n}`, staffAssignmentId: `sa${n}`, fullName: `Teacher ${n}`, staffCode: null, teacherActive: true });
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue({
      ...coverage,
      rows: [row({ assigned: true, teachers: [t(1), t(2), t(3), t(4)] })],
      slotsNeeded: 1,
    });
    renderPanel();
    expect(await screen.findByText("Over 3")).toBeInTheDocument();
  });

  it("hides the buttons for a role that may not allocate", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue(coverage);
    renderPanel(vi.fn(), false);
    expect(await screen.findByText("No teacher")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Add a teacher/ })).not.toBeInTheDocument();
  });

  it("marks a teacher who is no longer active", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue({
      ...coverage,
      slotsFilled: 1,
      slotsNeeded: 1,
      rows: [
        row({
          assigned: true,
          teachers: [
            { subjectAllocationId: "a1", staffAssignmentId: "sa1", fullName: "Ravi Kumar", staffCode: null, teacherActive: false },
          ],
        }),
      ],
    });
    renderPanel();
    expect(await screen.findByText("Ravi Kumar")).toBeInTheDocument();
    expect(screen.getByText("No longer active")).toBeInTheDocument();
  });

  it("explains when there is no academic year yet", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockResolvedValue({
      academicSessionId: null,
      sessionLabel: null,
      slotsNeeded: 0,
      slotsFilled: 0,
      rows: [],
      otherAllocations: [],
    });
    renderPanel();
    expect(await screen.findByText("No academic year yet")).toBeInTheDocument();
  });

  it("offers a retry when loading fails", async () => {
    vi.mocked(academicService.getSubjectAllocationCoverage).mockRejectedValue(new Error("boom"));
    renderPanel();
    expect(await screen.findByText("Could not load subject allocations")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
