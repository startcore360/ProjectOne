import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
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
    fireEvent.click(screen.getByRole("button", { name: "Save attendance" }));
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
    expect(await screen.findByText("Attendance session and entries saved.")).toBeInTheDocument();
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
    expect(screen.getByRole("button", { name: "Save attendance" })).toBeDisabled();
    fireEvent.click(screen.getByLabelText("A Student PRESENT"));
    expect(screen.getByText("1 present")).toBeInTheDocument();
    expect(screen.getByText("0 not marked")).toBeInTheDocument();
  });
});
