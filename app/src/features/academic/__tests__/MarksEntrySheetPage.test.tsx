import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({
      auth: { user: { tenantId: "tenant-1" } },
      tenantPermissions: { current: null, loading: false, error: null },
    }),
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

import MarksEntrySheetPage from "../pages/MarksEntrySheetPage";

// The mocked institution is a SCHOOL: no external examiner, no two-tier moderation. Retest 22 Dec: school papers
// go for approval section by section; sent-back papers are listed for the teacher who sent them.
function mockLookups(sentBack: unknown[] = [], sections: unknown[] = []) {
  vi.mocked(api.get).mockImplementation(((url: string) => {
    if (url.endsWith("/exams/cycles"))
      return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
    if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: sentBack });
    if (url.endsWith("/approval-status")) return Promise.resolve({ data: { sections } });
    if (url.endsWith("/marks-sheet"))
      return Promise.resolve({
        data: { maxMarks: 100, students: [{ student_profile_id: "student-1", student_name: "Asha Rao", student_code: "S-1" }] },
      });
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
  await screen.findByRole("option", { name: "Asha Rao · S-1" });
  fireEvent.change(document.getElementById("marks-student") as HTMLSelectElement, { target: { value: "student-1" } });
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

  it("retest 22 Dec: sends a complete paper for approval and shows where each section stands", async () => {
    mockLookups([], [
      { sectionId: "sec-a", sectionLabel: "Grade 1-A", students: 2, missingMarks: 0, status: "NOT_SUBMITTED" },
      { sectionId: "sec-b", sectionLabel: "Grade 1-B", students: 3, missingMarks: 1, status: "NOT_SUBMITTED" },
    ]);
    vi.mocked(api.post).mockResolvedValueOnce({
      data: { message: "Sent for approval: Grade 1-A (to the class teacher, then the Principal)." },
    } as never);
    render(<MarksEntrySheetPage />);
    await fillForm();

    expect(await screen.findByText("1 of 3 still need marks")).toBeInTheDocument();
    expect(screen.getByText("All 2 entered")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Send for approval" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(
        "/api/tenants/tenant-1/academic/exams/schedules/schedule-1/submit-for-approval",
      ),
    );
    expect(screen.queryByText(/Marks awaiting your approval/)).not.toBeInTheDocument();
  });

  it("retest 22 Dec: lists papers sent back to the teacher and opens one to correct", async () => {
    mockLookups([
      {
        exam_paper_submission_id: "sub-1",
        exam_schedule_id: "schedule-1",
        exam_cycle_id: "cycle-1",
        cycle_name: "Mid-term",
        subject_name: "English",
        class_name: "Grade 1",
        section_name: "A",
        reason: "Kabir's total is wrong",
        decided_by: "Principal",
      },
    ]);
    render(<MarksEntrySheetPage />);

    expect(await screen.findByText("Sent back to you")).toBeInTheDocument();
    expect(screen.getByText(/Kabir's total is wrong/)).toBeInTheDocument();
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.click(screen.getByRole("button", { name: "Correct" }));

    await waitFor(() => expect(screen.getByLabelText(/Exam paper/)).toHaveValue("schedule-1"));
  });

  it("UX-28: loads the class list and saves every row through the marks endpoint", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: [] });
      if (url.endsWith("/approval-status")) return Promise.resolve({ data: { sections: [] } });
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
      if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: [] });
      if (url.endsWith("/approval-status")) return Promise.resolve({ data: { sections: [] } });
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

  it("BLK-05: once a paper is chosen, the student list shows only that paper's class", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: [] });
      if (url.endsWith("/approval-status")) return Promise.resolve({ data: { sections: [] } });
      if (url.endsWith("/marks-sheet"))
        return Promise.resolve({
          data: { maxMarks: 100, students: [{ student_profile_id: "stu-1", student_name: "Asha Rao", student_code: "S-1" }] },
        });
      return Promise.resolve({ data: [{ exam_schedule_id: "schedule-1", exam_date: "2026-12-10", course_offering_id: "offering-1" }] });
    }) as never);
    vi.mocked(api.post).mockResolvedValueOnce({ data: { exam_mark_id: "m-1", status: "ENTERED" } } as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
    await screen.findByRole("option", { name: /Maths - Grade 1/ });
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });

    expect(await screen.findByRole("option", { name: "Asha Rao · S-1" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Choose a student from this class" })).toBeInTheDocument();
    // The school-wide search is replaced, so students of other classes cannot be picked.
    expect(screen.queryByRole("button", { name: "Pick student" })).not.toBeInTheDocument();

    fireEvent.change(document.getElementById("marks-student") as HTMLSelectElement, { target: { value: "stu-1" } });
    fireEvent.change(screen.getByLabelText(/Marks obtained/), { target: { value: "70" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith("/api/tenants/tenant-1/academic/exams/marks", expect.objectContaining({
        examScheduleId: "schedule-1",
        studentProfileId: "stu-1",
        marksObtained: 70,
      })),
    );
  });

  it("retest 22 Dec: a paper the teacher does not teach shows the reason, never the whole school", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: [] });
      if (url.endsWith("/approval-status")) return Promise.resolve({ data: { sections: [] } });
      if (url.endsWith("/marks-sheet"))
        return Promise.reject({
          isAxiosError: true,
          response: { status: 422, data: { status: 422, error: "You can only enter marks for a subject you are allocated to teach." } },
        });
      return Promise.resolve({ data: [{ exam_schedule_id: "schedule-1", exam_date: "2026-12-10", course_offering_id: "offering-1" }] });
    }) as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
    await screen.findByRole("option", { name: /Maths - Grade 1/ });
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });

    expect(await screen.findByText(/only enter marks for a subject you are allocated to teach/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Pick student" })).not.toBeInTheDocument();
    expect(document.getElementById("marks-student")).toBeDisabled();
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
  });

  it("RT-02d: a paper the teacher is not allocated to is shown greyed out as 'not your subject'", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/papers/sent-back-to-me")) return Promise.resolve({ data: [] });
      if (url.endsWith("/schedules"))
        return Promise.resolve({ data: [
          { exam_schedule_id: "schedule-1", exam_date: "2026-12-10", course_offering_id: "offering-1", subject_name: "Mathematics", class_name: "Grade 2", can_enter_marks: true },
          { exam_schedule_id: "schedule-2", exam_date: "2026-12-14", course_offering_id: "offering-2", subject_name: "English", class_name: "Grade 2", can_enter_marks: false },
        ] });
      return Promise.resolve({ data: [] });
    }) as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });

    const english = await screen.findByRole("option", { name: /English · Grade 2 .*\(not your subject\)/ });
    expect(english).toBeDisabled();
    expect(screen.getByRole("option", { name: /Mathematics · Grade 2/ })).not.toBeDisabled();
    expect(screen.queryByText(/not allocated to teach any paper/)).not.toBeInTheDocument();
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

  it("EX-14: before the exam day it says when marks open and does not let them be entered", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles")) return Promise.resolve({ data: [{ exam_cycle_id: "cycle-1", cycle_name: "Mid-term" }] });
      if (url.endsWith("/schedules"))
        return Promise.resolve({ data: [{ exam_schedule_id: "schedule-1", exam_date: "2099-01-05", course_offering_id: "offering-1", marks_open: false }] });
      return Promise.resolve({ data: [] });
    }) as never);
    render(<MarksEntrySheetPage />);
    await screen.findByRole("option", { name: "Mid-term" });
    fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cycle-1" } });
    await screen.findByRole("option", { name: /Maths - Grade 1/ });
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "schedule-1" } });
    expect(await screen.findByText(/This exam is on 5 Jan 2099/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
    expect(screen.queryByText("Fill the whole class")).not.toBeInTheDocument();
  });

  it("EX-13: hides timetables that are not approved yet, where approval is needed", async () => {
    vi.mocked(api.get).mockImplementation(((url: string) =>
      Promise.resolve({
        data: url.endsWith("/exams/cycles")
          ? [
              { exam_cycle_id: "a", cycle_name: "Approved one", status: "SCHEDULED", approval_required: true },
              { exam_cycle_id: "b", cycle_name: "Draft one", status: "DRAFT", approval_required: true },
            ]
          : [],
      })) as never);
    render(<MarksEntrySheetPage />);
    expect(await screen.findByRole("option", { name: "Approved one" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Draft one" })).not.toBeInTheDocument();
  });

  it("EX-15 and EX-16: refuses three decimals, and forgets student and mark when the paper changes", async () => {
    render(<MarksEntrySheetPage />);
    await fillForm();
    const marks = () => document.getElementById("marks-obtained") as HTMLInputElement;
    fireEvent.change(marks(), { target: { value: "37.555" } });
    expect(screen.getAllByText("Use at most two decimal places, for example 37.55.").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "" } });
    await waitFor(() => expect(marks().value).toBe(""));
    expect((document.getElementById("marks-student") as HTMLSelectElement).value).toBe("");
  });
});

describe("Marks stay with their student, and only saved marks are sent", () => {
  const box = () => document.getElementById("marks-obtained") as HTMLInputElement;
  const gridBox = (id: string) => document.getElementById(`sheet-marks-${id}`) as HTMLInputElement;
  const pick = (id: string) =>
    fireEvent.change(document.getElementById("marks-student") as HTMLSelectElement, { target: { value: id } });
  const sendButton = () => screen.getByRole("button", { name: "Send for approval" });

  beforeEach(() => {
    vi.clearAllMocks();
    mockLookups([], [{ sectionId: "sec-a", sectionLabel: "Grade 1-A", students: 2, missingMarks: 0, status: "NOT_SUBMITTED" }]);
    const base = vi.mocked(api.get).getMockImplementation() as unknown as (url: string) => Promise<unknown>;
    vi.mocked(api.get).mockImplementation(((url: string) =>
      url.endsWith("/marks-sheet")
        ? Promise.resolve({
            data: {
              maxMarks: 50,
              students: [
                { student_profile_id: "student-1", student_name: "Asha Rao", student_code: "S-1", marks_obtained: 45, status: "ENTERED" },
                { student_profile_id: "student-2", student_name: "Diya Rao", student_code: "S-2", marks_obtained: 30, status: "ENTERED" },
              ],
            },
          })
        : base(url)) as never);
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
  });

  async function openPaper(withGrid = false) {
    render(<MarksEntrySheetPage />);
    await fillForm();
    await waitFor(() => expect(sendButton()).toBeEnabled());
    if (!withGrid) return;
    fireEvent.click(screen.getByRole("button", { name: "Load class list" }));
    await waitFor(() => expect(gridBox("student-1")).toBeInTheDocument());
  }

  it("TCH-01: choosing another student empties the mark, so it cannot be saved for them", async () => {
    await openPaper();
    fireEvent.change(box(), { target: { value: "45" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(box().value).toBe(""));
    await waitFor(() => expect(document.getElementById("marks-student")).toBeEnabled());
    pick("student-2");
    expect(box().value).toBe("");
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
  });

  it("TCH-01: Student absent is cleared too", async () => {
    await openPaper();
    fireEvent.click(document.getElementById("marks-absent") as HTMLInputElement);
    pick("student-2");
    expect(document.getElementById("marks-absent")).not.toBeChecked();
  });

  it("TCH-02: a mark changed in the class list blocks sending until it is saved or put back", async () => {
    await openPaper(true);
    expect(sendButton()).toBeEnabled();
    fireEvent.change(gridBox("student-1"), { target: { value: "12" } });
    expect(sendButton()).toBeDisabled();
    expect(screen.getByText(/Some marks are not saved yet: Asha Rao · S-1\./)).toBeInTheDocument();
    fireEvent.change(gridBox("student-1"), { target: { value: "45" } });
    expect(sendButton()).toBeEnabled();
    fireEvent.change(gridBox("student-1"), { target: { value: "12" } });
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    await waitFor(() => expect(sendButton()).toBeEnabled());
    expect(screen.queryByText(/Some marks are not saved yet/)).not.toBeInTheDocument();
  });

  it("TCH-02: a mark typed for one student blocks sending until it is saved", async () => {
    await openPaper();
    fireEvent.change(box(), { target: { value: "12" } });
    expect(sendButton()).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(sendButton()).toBeEnabled());
  });

  it("TCH-02: emptying a saved mark is reported, not skipped", async () => {
    await openPaper(true);
    fireEvent.change(gridBox("student-1"), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    expect(await screen.findByText("The saved mark was not removed. Enter a mark, or tick Absent.")).toBeInTheDocument();
    expect(sendButton()).toBeDisabled();
  });

  it("saving one student updates the open class list, so Save all does not put the old mark back", async () => {
    await openPaper(true);
    fireEvent.change(box(), { target: { value: "12" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(gridBox("student-1").value).toBe("12"));
    expect(sendButton()).toBeEnabled();
  });

  it("keeps the paper and the marks locked while a save is running", async () => {
    await openPaper(true);
    let finish: (value: unknown) => void = () => {};
    vi.mocked(api.post).mockReturnValueOnce(new Promise((resolve) => { finish = resolve; }) as never);
    fireEvent.change(box(), { target: { value: "12" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(screen.getByLabelText(/Exam paper/)).toBeDisabled());
    expect(screen.getByLabelText(/Exam cycle/)).toBeDisabled();
    expect(document.getElementById("marks-student")).toBeDisabled();
    expect(gridBox("student-2")).toBeDisabled();
    expect(screen.getByRole("button", { name: "Save all marks" })).toBeDisabled();
    finish({ data: {} });
    await waitFor(() => expect(screen.getByLabelText(/Exam paper/)).toBeEnabled());
  });

  it("says so when a typed mark was not saved before another student was chosen", async () => {
    await openPaper();
    fireEvent.change(box(), { target: { value: "12" } });
    pick("student-2");
    expect(screen.getByText(/The mark typed for Asha Rao · S-1 was not saved/)).toBeInTheDocument();
  });

  it("empties the top form after a save, so an older mark cannot be saved again over a newer one", async () => {
    await openPaper(true);
    fireEvent.change(box(), { target: { value: "45" } });
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(gridBox("student-1")).toBeEnabled());
    fireEvent.change(gridBox("student-1"), { target: { value: "12" } });
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    await waitFor(() => expect(sendButton()).toBeEnabled());
    expect(box().value).toBe("");
    expect((document.getElementById("marks-student") as HTMLSelectElement).value).toBe("");
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
  });

  it("AC-05: asks before Reload class list removes unsaved marks", async () => {
    await openPaper(true);
    fireEvent.change(gridBox("student-1"), { target: { value: "12" } });
    const calls = vi.mocked(api.get).mock.calls.length;
    fireEvent.click(screen.getByRole("button", { name: "Reload class list" }));
    expect(screen.getByText(/Marks for 1 student are not saved/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Keep my marks" }));
    expect(vi.mocked(api.get).mock.calls.length).toBe(calls);
    expect(gridBox("student-1").value).toBe("12");
    fireEvent.click(screen.getByRole("button", { name: "Reload class list" }));
    fireEvent.click(screen.getByRole("button", { name: "Reload and lose changes" }));
    await waitFor(() => expect(gridBox("student-1").value).toBe("45"));
  });

  it("AC-05: reloads straight away when nothing is unsaved", async () => {
    await openPaper(true);
    const calls = vi.mocked(api.get).mock.calls.length;
    fireEvent.click(screen.getByRole("button", { name: "Reload class list" }));
    expect(screen.queryByText("Reload the class list?")).not.toBeInTheDocument();
    await waitFor(() => expect(vi.mocked(api.get).mock.calls.length).toBeGreaterThan(calls));
  });
});
