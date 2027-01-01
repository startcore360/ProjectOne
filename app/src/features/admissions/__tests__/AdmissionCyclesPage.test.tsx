import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { institutionService } from "../../institution-admin/api/institutionService";

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn() },
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listInstitutions: vi.fn(),
    listAcademicSessions: vi.fn(),
    listSchoolClasses: vi.fn(),
    listPrograms: vi.fn(),
  },
}));

import AdmissionCyclesPage from "../pages/AdmissionCyclesPage";

const choose = (label: RegExp, value: string) =>
  fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe("AdmissionCyclesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.get).mockResolvedValue({ data: [] } as never);
    vi.mocked(api.post).mockResolvedValue({ data: {} } as never);
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: [
        { institutionId: "school-1", institutionName: "Green School", institutionType: "SCHOOL" },
        { institutionId: "college-1", institutionName: "Blue College", institutionType: "COLLEGE" },
      ],
    } as never);
    vi.mocked(institutionService.listAcademicSessions).mockResolvedValue([
      { academicSessionId: "session-1", sessionLabel: "2027-28" },
    ] as never);
    vi.mocked(institutionService.listSchoolClasses).mockResolvedValue([
      { classId: "class-5", className: "5", status: "ACTIVE" },
    ] as never);
    vi.mocked(institutionService.listPrograms).mockResolvedValue([
      { programId: "program-1", programName: "BSc", programCode: "BSC" },
    ] as never);
  });

  it("creates a school cycle for a class, with reserved seat wording", async () => {
    render(<AdmissionCyclesPage />);
    await screen.findByRole("option", { name: "Green School" });
    choose(/^Institution/, "school-1");
    await screen.findByRole("option", { name: "5" });
    expect(screen.queryByLabelText(/^Program/)).not.toBeInTheDocument();
    expect(screen.getByLabelText(/General reserved seats/)).toBeInTheDocument();
    expect(screen.queryByText(/quota/i)).not.toBeInTheDocument();
    expect(institutionService.listPrograms).not.toHaveBeenCalled();

    await screen.findByRole("option", { name: "2027-28" });
    choose(/^Academic session/, "session-1");
    choose(/^Class/, "class-5");
    choose(/^Cycle name/, "Intake");
    choose(/^Application opens/, "2027-01-01");
    choose(/^Application closes/, "2027-02-01");
    choose(/^Total seats/, "40");
    fireEvent.click(screen.getByRole("button", { name: "Create cycle" }));

    await waitFor(() => expect(api.post).toHaveBeenCalled());
    const body = vi.mocked(api.post).mock.calls[0][1] as Record<string, unknown>;
    expect(body.classId).toBe("class-5");
    expect(body).not.toHaveProperty("programId");
  });

  it("keeps program and quota wording for a college", async () => {
    render(<AdmissionCyclesPage />);
    await screen.findByRole("option", { name: "Blue College" });
    choose(/^Institution/, "college-1");
    await screen.findByRole("option", { name: "BSc (BSC)" });
    expect(screen.getByLabelText(/General quota seats/)).toBeInTheDocument();
    expect(institutionService.listSchoolClasses).not.toHaveBeenCalled();
  });

  it("closes applications only after the confirm step", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: [{ id: "cycle-1", cycle_name: "Intake", status: "OPEN", start_date: "2027-01-01", end_date: "2027-02-01", total_seats: 40 }],
    } as never);
    render(<AdmissionCyclesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Close applications" }));
    expect(await screen.findByText("Close applications for Intake?")).toBeInTheDocument();
    expect(api.put).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Yes, close applications" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledTimes(1));
  });

  it("says access is missing instead of saying there are no cycles", async () => {
    vi.mocked(api.get).mockRejectedValue({ response: { status: 403 } });
    render(<AdmissionCyclesPage />);
    expect(await screen.findByText(/cannot see the list of admission cycles/)).toBeInTheDocument();
    expect(screen.queryByText(/No admission cycles yet/)).not.toBeInTheDocument();
  });
});
