import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn() },
}));
vi.mock("../../../hooks/useInstitutions", () => ({
  useInstitutions: () => ({
    institutions: [
      { institutionId: "inst-1", institutionName: "Main School", institutionType: "SCHOOL" },
    ],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
  invalidateInstitutions: vi.fn(),
  clearInstitutionsCache: vi.fn(),
}));
vi.mock("../hooks/useAcademicLookups", () => ({
  useAcademicLookups: () => ({
    loading: false,
    sectionOptions: [],
    sectionNameById: new Map(),
    offeringOptions: [{ id: "offering-1", label: "Maths - Grade 1" }],
    teachers: [{ staffProfileId: "staff-1", userAccountId: "examiner-1", fullName: "Asha Rao", designation: "Teacher" }],
    departments: [],
  }),
}));
vi.mock("../../students/components/StudentPicker", () => ({
  StudentPicker: ({ onChange }: { onChange: (id: string) => void }) => (
    <button type="button" onClick={() => onChange("student-1")}>
      Pick student
    </button>
  ),
}));

import MarksEntrySheetPage from "../pages/MarksEntrySheetPage";

function mockLookups() {
  vi.mocked(api.get).mockImplementation(((url: string) => {
    if (url.endsWith("/exams/cycles"))
      return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
    return Promise.resolve({
      data: [
        {
          exam_schedule_id: "schedule-1",
          exam_date: "2026-12-10",
          course_offering_id: "offering-1",
        },
      ],
    });
  }) as never);
}

async function fillForm() {
  await screen.findByRole("option", { name: "Mid-term" });
  fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
  await screen.findByRole("option", { name: /Maths - Grade 1/ });
  fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });
  fireEvent.click(screen.getByRole("button", { name: "Pick student" }));
  fireEvent.change(screen.getByLabelText(/External examiner/), { target: { value: "examiner-1" } });
}

describe("MarksEntrySheetPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockLookups();
  });

  it("renders marks capture with names, not typed IDs, and hides moderation until marks exist", () => {
    render(<MarksEntrySheetPage />);
    expect(screen.getByRole("heading", { name: "Marks entry & moderation" })).toBeInTheDocument();
    expect(screen.getByLabelText(/Exam paper/)).toBeInTheDocument();
    expect(screen.getByLabelText(/External examiner/)).toBeInTheDocument();
    expect(screen.queryByLabelText(/profile ID/i)).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /Course teacher: approve/ }),
    ).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
    expect(screen.getByText("Choose the exam paper.")).toBeInTheDocument();
  });

  it("captures marks and exposes the independent moderation workflow", async () => {
    vi.mocked(api.post).mockResolvedValueOnce({
      data: {
        exam_mark_id: "mark-1",
        student_profile_id: "student-1",
        marks_obtained: 78,
        is_absent: false,
        status: "ENTERED",
      },
    } as never);
    render(<MarksEntrySheetPage />);
    await fillForm();
    fireEvent.change(screen.getByLabelText(/Marks obtained/), { target: { value: "78" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));

    expect(
      await screen.findByRole("button", { name: "Course teacher: approve first tier" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Submit external moderation" })).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/academic/exams/marks", {
      examScheduleId: "schedule-1",
      studentProfileId: "student-1",
      marksObtained: 78,
      isAbsent: false,
      externalExaminerUserId: "examiner-1",
    });
  });

  it("asks before the first-tier approval and does not call the API when cancelled", async () => {
    vi.mocked(api.post).mockResolvedValueOnce({
      data: { exam_mark_id: "mark-1", status: "ENTERED", is_absent: false, marks_obtained: 78 },
    } as never);
    render(<MarksEntrySheetPage />);
    await fillForm();
    fireEvent.change(screen.getByLabelText(/Marks obtained/), { target: { value: "78" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    fireEvent.click(
      await screen.findByRole("button", { name: "Course teacher: approve first tier" }),
    );
    expect(
      await screen.findByText("Approve these marks as the course teacher?"),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Cancel/ }));
    await waitFor(() =>
      expect(
        screen.queryByText("Approve these marks as the course teacher?"),
      ).not.toBeInTheDocument(),
    );
    expect(api.post).toHaveBeenCalledTimes(1);
  });

  it("does not submit numeric marks for an absent student", async () => {
    vi.mocked(api.post).mockResolvedValueOnce({
      data: { exam_mark_id: "mark-2", status: "ENTERED", is_absent: true, marks_obtained: null },
    } as never);
    render(<MarksEntrySheetPage />);
    await fillForm();
    fireEvent.click(screen.getByLabelText(/Student absent/));
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(api.post).toHaveBeenCalled());
    expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/academic/exams/marks", {
      examScheduleId: "schedule-1",
      studentProfileId: "student-1",
      marksObtained: null,
      isAbsent: true,
      externalExaminerUserId: "examiner-1",
    });
  });
});
