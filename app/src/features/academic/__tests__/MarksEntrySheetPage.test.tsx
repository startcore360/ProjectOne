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

// BLK-06: the mocked institution is a SCHOOL, so this screen is the single-tier flow — no external
// examiner, no two-tier moderation, and a Principal approval queue. awaiting-approval defaults to empty.
function mockLookups(awaiting: unknown[] = []) {
  vi.mocked(api.get).mockImplementation(((url: string) => {
    if (url.endsWith("/exams/cycles"))
      return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
    if (url.endsWith("/marks/awaiting-approval")) return Promise.resolve({ data: awaiting });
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
}

describe("MarksEntrySheetPage (school, single tier)", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockLookups();
  });

  it("shows the school approval wording and no external-examiner field", () => {
    render(<MarksEntrySheetPage />);
    expect(screen.getByRole("heading", { name: "Marks entry & approval" })).toBeInTheDocument();
    expect(screen.getByLabelText(/Exam paper/)).toBeInTheDocument();
    expect(screen.queryByLabelText(/External examiner/)).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/profile ID/i)).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
    expect(screen.getByText("Choose the exam paper.")).toBeInTheDocument();
  });

  it("saves marks without an external examiner and shows no two-tier moderation", async () => {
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

    await waitFor(() => expect(api.post).toHaveBeenCalled());
    expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/academic/exams/marks", {
      examScheduleId: "schedule-1",
      studentProfileId: "student-1",
      marksObtained: 78,
      isAbsent: false,
      externalExaminerUserId: null,
    });
    expect(
      screen.queryByRole("button", { name: "Submit external moderation" }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /Course teacher: approve/ }),
    ).not.toBeInTheDocument();
  });

  it("lets the Principal approve a mark that is awaiting approval", async () => {
    mockLookups([
      {
        exam_mark_id: "mark-9",
        status: "ENTERED",
        marks_obtained: 64,
        is_absent: false,
        student_name: "Kabir Singh",
        student_code: "S-1",
        subject_name: "English",
        class_name: "Grade 1-A",
        cycle_name: "Mid-term",
      },
    ]);
    vi.mocked(api.post).mockResolvedValueOnce({ data: { status: "APPROVED" } } as never);
    render(<MarksEntrySheetPage />);

    const approve = await screen.findByRole("button", { name: "Approve" });
    expect(screen.getByText(/Marks awaiting your approval/)).toBeInTheDocument();
    fireEvent.click(approve);

    await waitFor(() => expect(api.post).toHaveBeenCalled());
    expect(api.post).toHaveBeenCalledWith(
      "/api/tenants/tenant-1/academic/exams/marks/mark-9/principal-approve",
      { decision: "APPROVED", comment: null },
    );
  });

  it("UX-28: loads the class list and saves every row through the marks endpoint", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/marks/awaiting-approval")) return Promise.resolve({ data: [] });
      if (url.endsWith("/marks-sheet"))
        return Promise.resolve({
          data: {
            maxMarks: 100,
            students: [
              { student_profile_id: "stu-1", student_name: "Asha Rao", student_code: "S-1", marks_obtained: null, is_absent: false, status: null },
              { student_profile_id: "stu-2", student_name: "Kabir Singh", student_code: "S-2", marks_obtained: 40, is_absent: false, status: "ENTERED" },
            ],
          },
        });
      return Promise.resolve({
        data: [{ exam_schedule_id: "schedule-1", exam_date: "2026-12-10", course_offering_id: "offering-1" }],
      });
    }) as never);
    vi.mocked(api.post).mockResolvedValue({ data: { status: "ENTERED" } } as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
    await screen.findByRole("option", { name: /Maths - Grade 1/ });
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });

    fireEvent.click(screen.getByRole("button", { name: "Load class list" }));
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Marks for Asha Rao"), { target: { value: "88" } });
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));

    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/academic/exams/marks", {
      examScheduleId: "schedule-1",
      studentProfileId: "stu-1",
      marksObtained: 88,
      isAbsent: false,
      externalExaminerUserId: null,
    }));
    // Kabir already had 40 marks loaded, so his row is saved too (still ENTERED, editable).
    expect(await screen.findByText(/student.*saved/i)).toBeInTheDocument();
  });

  it("UX-28: flags a class-grid mark above the maximum without calling the server", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/marks/awaiting-approval")) return Promise.resolve({ data: [] });
      if (url.endsWith("/marks-sheet"))
        return Promise.resolve({
          data: { maxMarks: 100, students: [{ student_profile_id: "stu-1", student_name: "Asha Rao", student_code: "S-1", marks_obtained: null, is_absent: false, status: null }] },
        });
      return Promise.resolve({ data: [{ exam_schedule_id: "schedule-1", exam_date: "2026-12-10", course_offering_id: "offering-1" }] });
    }) as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
    await screen.findByRole("option", { name: /Maths - Grade 1/ });
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Load class list" }));
    await screen.findByText("Asha Rao");
    fireEvent.change(screen.getByLabelText("Marks for Asha Rao"), { target: { value: "150" } });
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    expect(await screen.findByText(/number from 0 to 100/i)).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();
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
      externalExaminerUserId: null,
    });
  });
});
