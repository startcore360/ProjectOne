import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

const access = vi.hoisted(() => ({ current: null as null | { activeRoleCode: string; allowedActions: string[] } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } }, tenantPermissions: { current: access.current } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));
vi.mock("../../../hooks/useInstitutions", () => ({
  useInstitutions: () => ({
    institutions: [
      {
        institutionId: "institution-1",
        institutionName: "Institution 1",
        institutionType: "SCHOOL",
      },
      {
        institutionId: "institution-2",
        institutionName: "Institution 2",
        institutionType: "SCHOOL",
      },
    ],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
  invalidateInstitutions: vi.fn(),
  clearInstitutionsCache: vi.fn(),
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listSections: vi
      .fn()
      .mockResolvedValue([{ sectionId: "section-1", sectionName: "Section 1", status: "ACTIVE" }]),
    listSchoolClasses: vi.fn().mockResolvedValue([]),
    listInstitutions: vi.fn().mockResolvedValue({ items: [] }),
  },
}));
import AttendanceRegisterPage from "../pages/AttendanceRegisterPage";
import { institutionService } from "../../institution-admin/api/institutionService";

describe("AttendanceRegisterPage", () => {
  beforeEach(() => vi.clearAllMocks());
  it("loads an enrolled class roster and exposes only canonical attendance statuses", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          enrollment_id: "enrol-1",
          student_profile_id: "student-1",
          student_code: "S001",
          full_name: "A Student",
        },
      ],
    } as never);
    render(
      <MemoryRouter>
        <AttendanceRegisterPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await screen.findByRole("option", { name: /Section 1/ });
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "section-1" } });
    await waitFor(() => expect(screen.getByText("A Student")).toBeInTheDocument());
    expect(screen.getByText("Present")).toBeInTheDocument();
    expect(screen.getByText("Absent")).toBeInTheDocument();
    expect(screen.getByText("Approved leave")).toBeInTheDocument();
    expect(screen.queryByText(/Late|Excused/)).not.toBeInTheDocument();
  });
  it("TC-28: hides archived sections and tells a role without the correction right who can correct a locked register", async () => {
    vi.mocked(institutionService.listSections).mockResolvedValueOnce([
      { sectionId: "section-1", sectionName: "Section 1", status: "ACTIVE" },
      { sectionId: "section-old", sectionName: "Old section", status: "ARCHIVED" },
    ] as never);
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/attendance/register")) {
        return { data: [{ session_kind: "DAILY", enrollment_id: "enrol-1", attendance_status: "PRESENT", submitted_at: "2026-12-22T09:00:00Z" }] } as never;
      }
      return { data: [{ enrollment_id: "enrol-1", student_profile_id: "student-1", student_code: "S001", full_name: "A Student" }] } as never;
    });
    render(
      <MemoryRouter>
        <AttendanceRegisterPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await screen.findByRole("option", { name: /Section 1/ });
    expect(screen.queryByRole("option", { name: /Old section/ })).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "section-1" } });
    expect(await screen.findByText(/ask the class teacher to raise an attendance correction request/)).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /raise an attendance correction request/ })).not.toBeInTheDocument();
  });

  it("offers only the two halves when the school takes the register twice a day", async () => {
    vi.mocked(api.get).mockImplementation(async (url: string) =>
      (url.endsWith("/marking-pattern") ? { data: { markingPattern: "TWICE_DAILY" } } : { data: [] }) as never);
    render(
      <MemoryRouter>
        <AttendanceRegisterPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await waitFor(() => expect(screen.queryByRole("option", { name: "Full day" })).not.toBeInTheDocument());
    expect(screen.getByLabelText("Session kind")).toHaveValue("SCHOOL_FIRST_HALF");
    expect(screen.getByRole("option", { name: "Second half" })).toBeInTheDocument();
  });

  it("submits school half-day attendance using canonical statuses", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          enrollment_id: "enrol-1",
          student_profile_id: "student-1",
          student_code: "S001",
          full_name: "A Student",
        },
      ],
    } as never);
    vi.mocked(api.post).mockResolvedValueOnce({
      data: { attendance_session_id: "session-1" },
    } as never);
    render(
      <MemoryRouter>
        <AttendanceRegisterPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await screen.findByRole("option", { name: /Section 1/ });
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "section-1" } });
    fireEvent.change(screen.getByLabelText("Session kind"), {
      target: { value: "SCHOOL_FIRST_HALF" },
    });
    await waitFor(() => expect(screen.getByText("A Student")).toBeInTheDocument());
    fireEvent.click(screen.getByLabelText("A Student ABSENT"));
    fireEvent.click(screen.getByRole("button", { name: "Submit attendance" }));
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Submit" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledTimes(3));
    expect(api.post).toHaveBeenNthCalledWith(
      1,
      "/api/tenants/tenant-1/academic/attendance/sessions",
      expect.objectContaining({
        institutionId: "institution-1",
        sectionId: "section-1",
        subjectGroupId: null,
        timetableSlotId: null,
        subjectAllocationId: null,
        sessionKind: "SCHOOL_FIRST_HALF",
        notHeld: false,
        entries: [],
      }),
    );
    expect(api.post).toHaveBeenNthCalledWith(
      2,
      "/api/tenants/tenant-1/academic/attendance/entries",
      {
        institutionId: "institution-1",
        attendanceSessionId: "session-1",
        entries: [{ enrollmentId: "enrol-1", status: "ABSENT" }],
      },
    );
    expect(api.post).toHaveBeenNthCalledWith(
      3,
      "/api/tenants/tenant-1/academic/attendance/sessions/session-1/submit",
      null,
      { params: { institutionId: "institution-1" } },
    );
    expect(await screen.findByText("Attendance submitted.")).toBeInTheDocument();
    // AC-03: the sent register is read-only and cannot be sent again.
    expect(screen.getByRole("button", { name: "Submit attendance" })).toBeDisabled();
    expect(screen.getByLabelText("A Student PRESENT")).toBeDisabled();
  });

  it("shows a live summary and says how many students are not marked yet", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [
        {
          enrollment_id: "enrol-1",
          student_profile_id: "student-1",
          student_code: "S001",
          full_name: "A Student",
        },
      ],
    } as never);
    render(
      <MemoryRouter>
        <AttendanceRegisterPage />
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await screen.findByRole("option", { name: /Section 1/ });
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "section-1" } });
    await waitFor(() => expect(screen.getByText("A Student")).toBeInTheDocument());
    expect(screen.getByText("1 not marked")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Submit attendance" })).toBeDisabled();
    fireEvent.click(screen.getByLabelText("A Student PRESENT"));
    expect(screen.getByText("1 present")).toBeInTheDocument();
    expect(screen.getByText("0 not marked")).toBeInTheDocument();
  });

  it.each(["l", "o"])("marks approved leave with the %s key on a student's row", async (key) => {
    vi.mocked(api.get).mockResolvedValue({
      data: [{ enrollment_id: "enrol-1", student_profile_id: "student-1", student_code: "S001", full_name: "A Student" }],
    } as never);
    render(<MemoryRouter><AttendanceRegisterPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Institution"), { target: { value: "institution-1" } });
    await screen.findByRole("option", { name: /Section 1/ });
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "section-1" } });
    await screen.findByText("A Student");
    const row = screen.getByText("A Student").closest('[role="row"]') as HTMLElement;
    fireEvent.keyDown(row, { key });
    expect(screen.getByLabelText("A Student ON_APPROVED_LEAVE")).toBeChecked();
    expect(screen.getByText(/You can also press P, A\s+or L/)).toBeInTheDocument();
  });

  it("DOC-3: a Principal sees the marked register and can export it, but cannot mark", async () => {
    access.current = { activeRoleCode: "SCHOOL_PRINCIPAL", allowedActions: ["ATTENDANCE_VIEW"] };
    vi.mocked(api.get).mockImplementation(((url: string) =>
      Promise.resolve({
        data: url.endsWith("/register")
          ? [{ session_kind: "DAILY", enrollment_id: "enrol-1", attendance_status: "ABSENT", submitted_at: "2026-12-20T04:00:00Z" }]
          : [{ enrollment_id: "enrol-1", student_profile_id: "student-1", student_code: "S001", full_name: "A Student" }],
      })) as never);
    render(<MemoryRouter><AttendanceRegisterPage /></MemoryRouter>);
    await screen.findByRole("option", { name: /Section 1/ });
    fireEvent.change(document.getElementById("att-section-id")!, { target: { value: "section-1" } });
    expect(await screen.findByRole("cell", { name: "Absent" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Download for Excel" })).toBeEnabled();
    expect(screen.queryByRole("button", { name: "Submit attendance" })).not.toBeInTheDocument();
    access.current = null;
  });

  it("DOC-3: an owner post still has the marking form, because it may step in", () => {
    access.current = { activeRoleCode: "SCHOOL_ADMIN", allowedActions: ["ATTENDANCE_VIEW"] };
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    render(<MemoryRouter><AttendanceRegisterPage /></MemoryRouter>);
    expect(screen.getByRole("button", { name: "Submit attendance" })).toBeInTheDocument();
    access.current = null;
  });
});
