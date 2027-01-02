import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import AttendanceCorrectionRequestPage from "../pages/AttendanceCorrectionRequestPage";
import api from "../../../services/axios";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (fn: (s: unknown) => unknown) => fn({ auth: { user: { tenantId: "t-1" } } }),
}));
vi.mock("../../../hooks", async (orig) => ({
  ...(await orig<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [{ institutionId: "inst-1", institutionName: "QA School", institutionType: "SCHOOL" }] }),
  useConfirm: () => ({ confirm: () => Promise.resolve(true), dialog: null }),
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listSections: vi.fn().mockResolvedValue([
      { sectionId: "sec-1", institutionId: "inst-1", academicSessionId: "s", semesterId: null, classId: "c-1", sectionName: "A", status: "ACTIVE" },
      { sectionId: "sec-2", institutionId: "inst-1", academicSessionId: "s", semesterId: null, classId: "c-2", sectionName: "A", status: "ACTIVE" },
      { sectionId: "sec-old", institutionId: "inst-1", academicSessionId: "s", semesterId: null, classId: "c-1", sectionName: "Z", status: "ARCHIVED" },
    ]),
    listSchoolClasses: vi.fn().mockResolvedValue([
      { classId: "c-1", institutionId: "inst-1", className: "Grade 1", displayOrder: 1, studentLoginEnabled: true, status: "ACTIVE" },
      { classId: "c-2", institutionId: "inst-1", className: "Grade 2", displayOrder: 2, studentLoginEnabled: true, status: "ACTIVE" },
    ]),
  },
}));

const row = (over: Record<string, unknown>) => ({
  attendance_session_id: "ses-1", attendance_entry_id: "e-1", enrollment_id: "en-1", full_name: "Aarav",
  student_code: "QA-1", attendance_status: "PRESENT", submitted_at: "2026-12-20T05:00:00Z", session_kind: "DAILY", session_label: "", ...over,
});

describe("AttendanceCorrectionRequestPage", () => {
  beforeEach(() => {
    vi.mocked(api.get).mockReset();
    vi.mocked(api.post).mockReset();
    vi.mocked(api.get).mockImplementation(async (url: string) =>
      url.endsWith("/attendance/register") ? { data: [row({}), row({ attendance_entry_id: "e-2", full_name: "Diya" })] } : { data: [] },
    );
  });

  async function pickSection() {
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    await screen.findByRole("option", { name: "Grade 2 – A" });
    fireEvent.change(screen.getByLabelText(/Class and section/), { target: { value: "sec-1" } });
  }

  it("UX-29: names the class with each section, hides archived ones, and has no bare separators", async () => {
    render(<AttendanceCorrectionRequestPage />);
    await pickSection();
    expect(screen.getByRole("option", { name: "Grade 1 – A" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: /Z$/ })).not.toBeInTheDocument();
    expect(await screen.findByRole("option", { name: "Aarav · Present" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Not held" })).not.toBeInTheDocument();
  });

  it("FN-22: asks to cancel the whole session with a reason", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { status: "REQUESTED" } });
    render(<AttendanceCorrectionRequestPage />);
    await pickSection();
    const button = await screen.findByRole("button", { name: "Cancel this session" });
    expect(button).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Why should this session not count/), { target: { value: "Sunday, no school" } });
    fireEvent.click(button);
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(
      "/api/tenants/t-1/academic/attendance/corrections/session-cancellations",
      { institutionId: "inst-1", attendanceSessionId: "ses-1", reason: "Sunday, no school" },
    ));
    expect(await screen.findByText(/cancel this session was sent for approval/)).toBeInTheDocument();
  });
});
