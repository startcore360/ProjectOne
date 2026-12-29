import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

const allowed = vi.hoisted(() => ({ actions: [] as string[] }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({
      auth: { user: { tenantId: "t1" } },
      tenantPermissions: { current: { tenantId: "t1", allowedActions: allowed.actions }, loading: false, error: null },
    }),
}));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
vi.mock("../../../hooks/useInstitutions", () => ({
  useInstitutions: () => ({
    institutions: [{ institutionId: "c1", institutionName: "City College", institutionType: "COLLEGE" }],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
  invalidateInstitutions: vi.fn(),
  clearInstitutionsCache: vi.fn(),
}));
vi.mock("../hooks/useAcademicLookups", () => ({
  useAcademicLookups: () => ({ offeringOptions: [], teachers: [], departments: [], sectionOptions: [], loading: false }),
}));

import MarksEntrySheetPage from "../pages/MarksEntrySheetPage";

const FACULTY = ["MARKS_ENTER", "MARKS_SUBMIT"];
const CLERK = ["MARKS_EXTERNAL_UPLOAD", "EXAM_VIEW"];
const PARTS = [
  { componentId: "th", name: "Theory", isInternal: false, maxMarks: 70, passMarks: 28 },
  { componentId: "pr", name: "Practical", isInternal: true, maxMarks: 30, passMarks: 12 },
];
const section = (over: object = {}) => ({
  sectionId: "s1", sectionLabel: "Semester 1-A", students: 2, missingMarks: 0, withExaminer: 0, status: "NOT_SUBMITTED",
  source: null, waitingFor: null, reason: null, ...over,
});

function server({ sections = [section()], parts = [] as object[], waiting = [] as object[], sentBack = [] as object[] } = {}) {
  vi.mocked(api.get).mockImplementation(((url: string) => {
    const answer = url.endsWith("/exams/cycles")
      ? [{ exam_cycle_id: "cy", cycle_name: "Mid-term" }]
      : url.endsWith("/schedules")
        ? [{ exam_schedule_id: "p1", exam_date: "2026-01-10", course_offering_id: "o1", subject_name: "Optics", can_enter_marks: !allowed.actions.includes("MARKS_EXTERNAL_UPLOAD") }]
        : url.endsWith("/approval-status")
          ? { sections }
          : url.endsWith("/marks-sheet")
            ? { maxMarks: 100, parts, students: [{ student_profile_id: "a", student_name: "Asha", student_code: "S1", parts: { th: 40 } }] }
            : url.endsWith("/waiting-for-my-check")
              ? waiting
              : sentBack;
    return Promise.resolve({ data: answer });
  }) as never);
}

async function openPaper() {
  render(<MarksEntrySheetPage />);
  await screen.findByRole("option", { name: "Mid-term" });
  fireEvent.change(screen.getByLabelText(/Exam cycle/), { target: { value: "cy" } });
  await screen.findByRole("option", { name: /Optics/ });
  fireEvent.change(screen.getByLabelText(/Exam paper/), { target: { value: "p1" } });
}

beforeEach(() => {
  vi.clearAllMocks();
  allowed.actions = FACULTY;
  server();
});

describe("Marks page in a college (UD-47)", () => {
  it("sends the paper to the Head of Department, with no external examiner step", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { message: "Sent" } } as never);
    await openPaper();
    fireEvent.click(await screen.findByRole("button", { name: "Send for approval" }));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent(/Head of Department, then to the Principal/);
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/academic/exams/schedules/p1/submit-for-approval"));
    expect(screen.queryByLabelText(/External examiner/)).not.toBeInTheDocument();
    expect(screen.queryByText("Upload outside marks")).not.toBeInTheDocument();
  });

  it("shows where each section stands", async () => {
    server({ sections: [
      section({ status: "SUBMITTED", waitingFor: "the Principal" }),
      section({ sectionId: "s2", sectionLabel: "Semester 1-B", status: "REJECTED", reason: "Wrong total" }),
      section({ sectionId: "s3", sectionLabel: "Semester 1-C", withExaminer: 1 }),
    ] });
    await openPaper();
    expect(await screen.findByText(/waiting for the Principal/)).toBeInTheDocument();
    expect(screen.getByText(/sent back: Wrong total/)).toBeInTheDocument();
    expect(screen.getByText(/1 with the examiner/)).toBeInTheDocument();
  });

  it("takes marks part by part with a live total", async () => {
    server({ parts: PARTS });
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    await openPaper();
    fireEvent.click(await screen.findByRole("button", { name: "Load class list" }));
    const practical = await screen.findByLabelText("Practical for Asha");
    const table = practical.closest("table") as HTMLElement;
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    expect(await within(table).findByText("Practical: Enter the marks of every part.")).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();

    fireEvent.change(practical, { target: { value: "20.5" } });
    expect(within(table).getByText("60.5")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save all marks" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/academic/exams/marks", {
      examScheduleId: "p1", studentProfileId: "a", marksObtained: 60.5, isAbsent: false, externalExaminerUserId: null,
      parts: [{ componentId: "th", marks: 40 }, { componentId: "pr", marks: 20.5 }],
    }));
  });

  it("asks for each part of one student too, and sends none when absent", async () => {
    server({ parts: PARTS });
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    await openPaper();
    fireEvent.change(await screen.findByLabelText(/Theory \(out of 70\)/), { target: { value: "71" } });
    expect(screen.queryByLabelText(/Marks obtained/)).not.toBeInTheDocument();
    fireEvent.change(document.getElementById("marks-student") as HTMLSelectElement, { target: { value: "a" } });
    expect(screen.getByRole("button", { name: "Save marks" })).toBeDisabled();
    fireEvent.click(screen.getByLabelText(/Student absent/));
    fireEvent.click(screen.getByRole("button", { name: "Save marks" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(expect.any(String), expect.objectContaining({ marksObtained: null, isAbsent: true, parts: [] })));
  });

  it("lets an examiner finish marks that were already with them", async () => {
    server({ waiting: [{ exam_mark_id: "m1", marks_obtained: 40, is_absent: false, max_marks: 100, subject_name: "Optics", cycle_name: "Old exam", student_name: "Bala" }] });
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    render(<MarksEntrySheetPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Check" }));
    fireEvent.change(screen.getByLabelText(/Final marks/), { target: { value: "42" } });
    fireEvent.click(screen.getByRole("button", { name: "Save decision" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/academic/exams/marks/m1/external-moderation",
      { moderatedMarks: 42, decision: "APPROVED", comment: "" }));
  });
});

describe("Outside marks upload (Examination Clerk)", () => {
  const csv = () => {
    const file = new File(["student_code,marks\nS1,40"], "board.csv", { type: "text/csv" });
    Object.defineProperty(file, "text", { value: () => Promise.resolve("student_code,marks\nS1,40") });
    return file;
  };
  async function chooseFile() {
    fireEvent.change(await screen.findByLabelText(/Marks file/), { target: { files: [csv()] } });
    await waitFor(() => expect(screen.getByRole("button", { name: "Check file" })).toBeEnabled());
    fireEvent.click(screen.getByRole("button", { name: "Check file" }));
  }
  beforeEach(() => { allowed.actions = CLERK; });

  it("shows the upload and the status, but nothing to enter or send", async () => {
    await openPaper();
    expect(await screen.findByText("Upload outside marks")).toBeInTheDocument();
    expect(screen.getByText("Approval status")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save marks" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Send for approval" })).not.toBeInTheDocument();
    expect(vi.mocked(api.get).mock.calls.some(([url]) => String(url).endsWith("/marks-sheet"))).toBe(false);
  });

  it("lists the problems and does not offer to save", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { rows: 1, students: 2, replacing: 0, errorCount: 2, errors: [
      { row: 3, message: "Student code X9 is not in this section." }, { row: null, message: "Bala (S2) is not in the file." } ] } } as never);
    await openPaper();
    await chooseFile();
    expect(await screen.findByText("Student code X9 is not in this section.")).toBeInTheDocument();
    expect(screen.getByText("Whole file")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save and send for approval" })).not.toBeInTheDocument();
  });

  it("saves a correct file only after checking and confirming", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { rows: 2, students: 2, replacing: 1, errorCount: 0, errors: [], message: "Saved" } } as never);
    await openPaper();
    await chooseFile();
    fireEvent.click(await screen.findByRole("button", { name: "Save and send for approval" }));
    const dialog = await screen.findByRole("dialog");
    expect(dialog).toHaveTextContent("1 mark already entered will be replaced.");
    fireEvent.click(within(dialog).getByRole("button", { name: "Save and send" }));
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith("/api/tenants/t1/external-marks-uploads",
      { examScheduleId: "p1", sectionId: "s1", fileName: "board.csv", csvContent: "student_code,marks\nS1,40", checkOnly: false }));
  });

  it("offers no upload when every section is already sent", async () => {
    server({ sections: [section({ status: "SUBMITTED", waitingFor: "the Head of Department" })] });
    await openPaper();
    expect(await screen.findByText(/nothing can be uploaded/)).toBeInTheDocument();
  });

  it("shows the server's reason when the upload is refused", async () => {
    vi.mocked(api.post).mockRejectedValue({ isAxiosError: true, response: { status: 422, data: { status: 422, error: "Nobody is set up as Principal to approve marks yet." } } });
    await openPaper();
    await chooseFile();
    expect(await screen.findByText(/Nobody is set up as Principal/)).toBeInTheDocument();
  });
});
