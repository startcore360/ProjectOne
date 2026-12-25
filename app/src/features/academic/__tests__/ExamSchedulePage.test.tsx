import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn() },
}));
vi.mock("../../../hooks", () => ({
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
  staffService: { teacherLookup: vi.fn().mockResolvedValue([]) },
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listAcademicSessions: vi.fn().mockResolvedValue([]),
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

describe("ExamSchedulePage timetable", () => {
  beforeEach(() => {
    vi.mocked(api.get).mockImplementation(((url: string) => {
      if (url.endsWith("/exams/cycles"))
        return Promise.resolve({
          data: [{ exam_cycle_id: "cy-1", cycle_name: "Unit Test 2", cycle_type: "INTERNAL", start_date: "2026-12-10", end_date: "2026-12-19", status: "SCHEDULED" }],
        });
      if (url.endsWith("/cy-1/schedules"))
        return Promise.resolve({
          data: [
            { exam_schedule_id: "p1", exam_date: "2026-12-14", start_time: "09:00:00", end_time: "10:00:00", course_offering_id: "off-1", room_id: null },
            { exam_schedule_id: "p2", exam_date: "2026-12-14", start_time: "09:00:00", end_time: "10:00:00", course_offering_id: "off-2", room_id: null },
          ],
        });
      return Promise.resolve({ data: [] });
    }) as never);
  });

  it("retest 22 Dec: names the class, so the same subject in two classes is not mistaken for a duplicate", async () => {
    render(<ExamSchedulePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Open cycle" }));
    expect(await screen.findByRole("cell", { name: "English - Grade 1" })).toBeInTheDocument();
    expect(screen.getByRole("cell", { name: "English - Grade 2" })).toBeInTheDocument();
  });
});
