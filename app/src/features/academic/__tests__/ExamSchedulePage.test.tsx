import { fireEvent, within, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
const confirmSpy = vi.hoisted(() => vi.fn<(request: { message: string }) => Promise<boolean>>(() => Promise.resolve(true)));
let actions = ["EXAM_SCHEDULE_INTERNAL"];
let activeRoleCode = "SCHOOL_ADMIN";
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({ can: (action: string) => actions.includes(action), permissions: { activeRoleCode } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: confirmSpy, dialog: null }),
  useInstitutions: () => ({
    institutions: [{ institutionId: "inst-1", institutionName: "Main School", institutionType: "SCHOOL" }],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({
  useActiveInstitutionId: () => "inst-1",
}));
vi.mock("../../institution-admin/api/staffService", () => ({
  staffService: { teacherLookup: vi.fn().mockResolvedValue([{ staffProfileId: "t1", fullName: "Asha Rao", designation: "Teacher" }]) },
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listAcademicSessions: vi.fn().mockResolvedValue([
      { academicSessionId: "s", sessionLabel: "2026-27", startDate: "2026-06-01", endDate: "2027-04-30", status: "ACTIVE" },
    ]),
    listSubjects: vi.fn().mockResolvedValue([{ subjectId: "sub-en", subjectName: "English" }]),
    listSchoolClasses: vi.fn().mockResolvedValue([
      { classId: "c1", className: "Grade 1" },
      { classId: "c2", className: "Grade 2" },
    ]),
    listCourseOfferings: vi.fn().mockResolvedValue([
      { courseOfferingId: "off-1", subjectId: "sub-en", classId: "c1", academicSessionId: "s", semesterId: null },
      { courseOfferingId: "off-2", subjectId: "sub-en", classId: "c2", academicSessionId: "s", semesterId: null },
    ]),
  },
}));

import ExamSchedulePage from "../pages/ExamSchedulePage";

const cycle = (over: Record<string, unknown> = {}) => ({
  exam_cycle_id: "cy-1", academic_session_id: "s", cycle_name: "Unit Test 2", cycle_type: "INTERNAL",
  start_date: "2026-12-10", end_date: "2026-12-19", status: "DRAFT", row_version: 3, paper_count: 1, ...over,
});
const paper = (over: Record<string, unknown> = {}) => ({
  exam_schedule_id: "p1", exam_date: "2026-12-14", start_time: "09:00:00", end_time: "10:00:00",
  course_offering_id: "off-1", room_id: null, max_marks: 50, pass_marks: 18, row_version: 2,
  invigilators: [{ staff_user_id: "u-9", full_name: "Test Teacher One", account_status: "ACTIVE" }], ...over,
});
function show(cycles: unknown[], papers: unknown[] = []) {
  vi.mocked(api.get).mockImplementation(((url: string) => {
    if (url.endsWith("/exams/cycles")) return Promise.resolve({ data: cycles });
    if (url.endsWith("/cy-1/schedules")) return Promise.resolve({ data: papers });
    return Promise.resolve({ data: [] });
  }) as never);
  render(<MemoryRouter><ExamSchedulePage /></MemoryRouter>);
}
const open = async () => fireEvent.click(await screen.findByRole("button", { name: "Open cycle" }));
const base = "/api/tenants/tenant-1/academic/exams";

describe("ExamSchedulePage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    actions = ["EXAM_SCHEDULE_INTERNAL"];
    activeRoleCode = "SCHOOL_ADMIN";
  });

  it("retest 22 Dec: names the class, so the same subject in two classes is not mistaken for a duplicate", async () => {
    show([cycle({ status: "SCHEDULED" })], [paper(), paper({ exam_schedule_id: "p2", course_offering_id: "off-2" })]);
    await open();
    expect(await screen.findByRole("cell", { name: "English - Grade 1" })).toBeInTheDocument();
    expect(screen.getByRole("cell", { name: "English - Grade 2" })).toBeInTheDocument();
  });

  it("EX-04 and EX-08: shows marks and invigilators, and lets them be changed later", async () => {
    show([cycle({ status: "SCHEDULED" })], [paper()]);
    await open();
    const row = (await screen.findByRole("cell", { name: "English - Grade 1" })).closest("tr")!;
    expect(within(row).getByText("50")).toBeInTheDocument();
    expect(within(row).getByText("18")).toBeInTheDocument();
    expect(within(row).getByText("Test Teacher One")).toBeInTheDocument();
    expect(within(row).queryByRole("button", { name: /Delete/ })).not.toBeInTheDocument();
    fireEvent.click(within(row).getByRole("button", { name: /Invigilators for/ }));
    fireEvent.click(await screen.findByRole("button", { name: "Remove Test Teacher One" }));
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith(`${base}/schedules/p1/invigilators/u-9`));
  });

  it("EX-03: deletes a draft cycle with its version, and a draft paper", async () => {
    show([cycle()], [paper()]);
    await open();
    fireEvent.click(await screen.findByRole("button", { name: /Delete the English - Grade 1 paper/ }));
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith(`${base}/schedules/p1`, { params: { rowVersion: 2 } }));
    fireEvent.click(screen.getByRole("button", { name: "Delete Unit Test 2" }));
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith(`${base}/cycles/cy-1`, { params: { rowVersion: 3 } }));
  });

  it("EX-05: a cycle waiting for approval is locked and says why", async () => {
    show([cycle({ status: "PENDING_APPROVAL", approval_required: true })], [paper()]);
    await open();
    expect(await screen.findByText(/its timetable is locked/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add paper" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Edit Unit Test 2" })).not.toBeInTheDocument();
  });

  it("EX-06: says which field is wrong and does not send the paper", async () => {
    show([cycle()]);
    await open();
    await screen.findByRole("option", { name: "English - Grade 1" });
    fireEvent.change(document.getElementById("exam-course")!, { target: { value: "off-1" } });
    fireEvent.change(document.getElementById("exam-pass")!, { target: { value: "120" } });
    fireEvent.submit(document.getElementById("exam-course")!.closest("form")!);
    expect(api.post).not.toHaveBeenCalled();
  });

  it("EX-12: shows why the timetable was sent back", async () => {
    show([cycle({ sent_back_reason: "Move Maths", sent_back_by: "Principal One", sent_back_at: "2026-12-20T10:00:00Z" })]);
    expect(await screen.findByText(/Sent back by Principal One on 20 Dec 2026: Move Maths/)).toBeInTheDocument();
  });

  it("EX-10: with cycles present, asks to open one instead of creating one", async () => {
    show([cycle()]);
    expect(await screen.findByText("Open an exam cycle above to see its timetable.")).toBeInTheDocument();
  });

  it("TPA-25: an approved timetable takes no more papers and says what to do", async () => {
    show([cycle({ status: "SCHEDULED", approval_required: true })], [paper()]);
    await open();
    expect(await screen.findByText(/already approved, so no paper can be added/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add paper" })).not.toBeInTheDocument();
  });

  it("NB-18: a published timetable takes no more papers and says so", async () => {
    show([cycle({ status: "SCHEDULED" })], [paper()]);
    await open();
    expect(await screen.findByText(/is published, so its timetable cannot be changed/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add paper" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Publish Unit Test 2" })).not.toBeInTheDocument();
  });

  it("NB-18: publishing asks first and says families will see the dates", async () => {
    show([cycle()]);
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    fireEvent.click(await screen.findByRole("button", { name: "Publish Unit Test 2" }));
    expect(confirmSpy).toHaveBeenCalledWith(
      expect.objectContaining({ message: expect.stringMatching(/will see the exam dates.*cannot be changed/) }),
    );
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(expect.stringMatching(/\/exams\/cycles\/cy-1\/publish$/)));
  });

  it("NB-18: the Examination Clerk gets a hint instead of Publish", async () => {
    activeRoleCode = "EXAMINATION_CLERK";
    show([cycle()]);
    expect(await screen.findByText("School Admin publishes it")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Publish Unit Test 2" })).not.toBeInTheDocument();
  });

  it("NB-18: where timetables are approved there is no Publish", async () => {
    show([cycle({ approval_required: true })]);
    expect(await screen.findByRole("button", { name: "Send for approval" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Publish Unit Test 2" })).not.toBeInTheDocument();
  });

  const pattern = {
    id: "pat-1", patternName: "Theory with test", versionNo: 1, status: "ACTIVE", version: 1, paperCount: 0,
    components: [
      { componentId: "a", name: "Test", isInternal: true, maxMarks: 20, passMarks: 7 },
      { componentId: "b", name: "Theory", isInternal: false, maxMarks: 60, passMarks: 21 },
    ],
  };
  function answer(cycles: unknown[], papers: unknown[], extra: Record<string, unknown> = {}) {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      const found = Object.keys(extra).find((end) => url.endsWith(end));
      if (found) return Promise.resolve({ data: extra[found] });
      if (url.endsWith("/exams/cycles")) return Promise.resolve({ data: cycles });
      if (url.endsWith("/cy-1/schedules")) return Promise.resolve({ data: papers });
      return Promise.resolve({ data: [] });
    }) as never);
    render(<MemoryRouter><ExamSchedulePage /></MemoryRouter>);
  }

  it("a paper with a pattern takes its marks from the parts", async () => {
    answer([cycle()], [], { "/exam-patterns": { items: [pattern], canSet: false, activeRule: null } });
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    await open();
    await screen.findByRole("option", { name: "English - Grade 1" });
    fireEvent.change(await screen.findByLabelText(/Exam pattern/), { target: { value: "pat-1" } });
    expect(document.getElementById("exam-max")).toBeDisabled();
    expect(document.getElementById("exam-max")).toHaveValue(80);
    expect(document.getElementById("exam-pass")).toHaveValue(28);
    const set = (id: string, value: string) => fireEvent.change(document.getElementById(id)!, { target: { value } });
    set("exam-course", "off-1");
    set("exam-date", "2026-12-14");
    set("exam-from", "09:00");
    set("exam-to", "10:00");
    fireEvent.submit(document.getElementById("exam-course")!.closest("form")!);
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`${base}/schedules`, expect.objectContaining({ examPatternId: "pat-1", maxMarks: 80, passMarks: 28 })));
  });

  it("without patterns the form is as before", async () => {
    show([cycle()]);
    await open();
    expect(screen.queryByLabelText(/Exam pattern/)).not.toBeInTheDocument();
    expect(document.getElementById("exam-max")).toBeEnabled();
  });

  it("with only EXAM_VIEW the page is read-only and shows the state of the marks", async () => {
    actions = ["EXAM_VIEW"];
    show([cycle({ approval_required: true })], [
      paper({ subject_name: "English", class_name: "Grade 1", room_id: "r", room_number: "R-12", marks_entered: 3, marks_approved: 1 }),
      paper({ exam_schedule_id: "p2", subject_name: "Maths", marks_entered: 0, marks_approved: 0 }),
    ]);
    await open();
    expect(await screen.findByText("English - Grade 1")).toBeInTheDocument();
    expect(screen.getByText("R-12")).toBeInTheDocument();
    expect(screen.getByText("3 entered, 1 approved")).toBeInTheDocument();
    expect(screen.getByText("Not entered")).toBeInTheDocument();
    for (const name of [/Create cycle/, /Add paper/, /^Edit/, /^Delete/, /Invigilators/, /Send for approval/, /university exam/])
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
  });

  it("college staff see a university exam but cannot change it", async () => {
    show([cycle({ cycle_type: "UNIVERSITY", schedule_owner: "CONTROLLER" })], [paper()]);
    await open();
    expect(await screen.findByText("University")).toBeInTheDocument();
    expect(screen.getByText(/Only the Controller of Examinations can change it/)).toBeInTheDocument();
    for (const name of [/Add paper/, /^Edit/, /^Delete/]) expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    expect(await screen.findByRole("button", { name: /Invigilators for/ })).toBeInTheDocument();
  });

  it("the Controller sees what does not match before a university exam is saved", async () => {
    actions = ["EXAM_SCHEDULE_UNIVERSITY", "EXAM_VIEW"];
    answer([cycle({ cycle_type: "UNIVERSITY", schedule_owner: "CONTROLLER" })], [], {
      "/university": [],
      "/university/options": {
        colleges: [{ institutionId: "n", institutionName: "North" }, { institutionId: "s", institutionName: "South" }],
        courses: [{ programCode: "BSC", programName: "BSc", semesterNumber: 1, subjects: [{ subjectCode: "PHY", subjectName: "Physics" }] }],
      },
    });
    vi.mocked(api.post).mockImplementation(((url: string) => Promise.resolve({
      data: url.endsWith("/check")
        ? { matched: [{ institutionId: "n" }], notMatched: [{ institutionId: "s", institutionName: "South", subjectCode: "PHY", reason: "Subject PHY is not taught here in this semester." }] }
        : { created: [{}], notMatched: [] },
    })) as never);
    expect(await screen.findByRole("button", { name: "Edit Unit Test 2" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Create cycle" })).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "Plan a university exam" }));
    const set = (id: string, value: string) => fireEvent.change(document.getElementById(id)!, { target: { value } });
    set("university-exam-name", "End exam");
    set("university-exam-course", "BSC/1");
    set("university-exam-start", "2026-12-10");
    set("university-exam-end", "2026-12-19");
    fireEvent.click(screen.getByRole("button", { name: "Choose all colleges" }));
    set("university-paper-subject-0", "PHY");
    set("university-paper-date-0", "2026-12-11");
    set("university-paper-from-0", "09:00");
    set("university-paper-to-0", "12:00");
    fireEvent.click(screen.getByRole("button", { name: "Check and create" }));
    expect(await screen.findByText("South: Subject PHY is not taught here in this semester.")).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledTimes(1);
    fireEvent.click(screen.getByRole("button", { name: "Leave these out and create for 1 college" }));
    await waitFor(() => expect(api.post).toHaveBeenLastCalledWith(`${base}/university`, expect.objectContaining({
      leaveOutUnmatched: true, institutionIds: ["n", "s"], programCode: "BSC", semesterNumber: 1,
    })));
  });
});
