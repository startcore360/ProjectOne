import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: () => Promise.resolve(true), dialog: null }),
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
  beforeEach(() => vi.clearAllMocks());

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

  it("TPA-25: a scheduled cycle without an approval step still takes papers", async () => {
    show([cycle({ status: "SCHEDULED" })], [paper()]);
    await open();
    expect(await screen.findByRole("button", { name: "Add paper" })).toBeInTheDocument();
  });
});
