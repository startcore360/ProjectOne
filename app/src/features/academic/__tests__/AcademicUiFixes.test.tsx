import { MemoryRouter } from "react-router-dom";
import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import AttendanceRegisterPage from "../pages/AttendanceRegisterPage";
import AttendanceOversightPage from "../pages/AttendanceOversightPage";
import StudentRecordsCorrectionPage from "../pages/StudentRecordsCorrectionPage";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } }, tenantPermissions: { current: null } }),
}));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "i1" }));
const institutions = [{ institutionId: "i1", institutionName: "School", institutionType: "SCHOOL" }];
const college = () => { institutions[0].institutionType = "COLLEGE"; };
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions, loading: false }),
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listSections: vi.fn().mockResolvedValue([{ sectionId: "s1", sectionName: "A", classId: "c1" }]),
    listSchoolClasses: vi.fn().mockResolvedValue([{ classId: "c1", className: "Class 5" }]),
    listInstitutions: vi.fn().mockResolvedValue({ items: [] }),
  },
}));

describe("academic UI fixes", () => {
  beforeEach(() => vi.clearAllMocks());

  it("AC-08, AC-09: attendance review names the class and shows no developer text", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    render(<MemoryRouter><AttendanceOversightPage /></MemoryRouter>);
    expect(await screen.findByRole("option", { name: "Class 5 - A" })).toBeInTheDocument();
    expect(screen.queryByText(/API/)).not.toBeInTheDocument();
  });

  it("AC-02: changing the date drops the period chosen for the old date", async () => {
    college();
    vi.mocked(api.get).mockImplementation((async (url: string, config?: { params?: { date?: string } }) => {
      if (url.endsWith("/timetable/slots"))
        return { data: config?.params?.date === "2026-01-05"
          ? [] : [{ timetable_slot_id: "slot-1", subject_allocation_id: "al-1", period_no: 1, start_time: "09:00", end_time: "10:00" }] };
      return { data: [] };
    }) as never);
    render(<MemoryRouter><AttendanceRegisterPage /></MemoryRouter>);
    await screen.findByRole("option", { name: "Class 5 - A" });
    fireEvent.change(screen.getByLabelText("Class / section"), { target: { value: "s1" } });
    await vi.waitFor(() => expect(document.getElementById("att-slot-id")).toHaveValue("slot-1"));
    fireEvent.change(document.getElementById("att-date")!, { target: { value: "2026-01-05" } });
    await vi.waitFor(() => expect(document.getElementById("att-slot-id")).toHaveValue(""));
    institutions[0].institutionType = "SCHOOL";
  });

  it("AC-10: a requested record change is shown in plain words", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [{ certificate_request_id: "r1", full_name: "Asha", admission_id: "A1", details: "Wrong number",
        correction_payload: '{"field":"mobile","newValue":"999"}' }],
    } as never);
    render(<MemoryRouter><StudentRecordsCorrectionPage /></MemoryRouter>);
    const load = screen.getByRole("button", { name: "Load approved corrections" });
    await vi.waitFor(() => expect(load).toBeEnabled());
    fireEvent.click(load);
    expect(await screen.findByText("Mobile: 999")).toBeInTheDocument();
  });
});
