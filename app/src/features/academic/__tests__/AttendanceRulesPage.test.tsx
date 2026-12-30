import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

const many = vi.hoisted(() => ({ value: false }));
vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({ auth: { user: { tenantId: "t1" } } }),
}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({
  useActiveInstitutionId: () => (many.value ? "" : "i1"),
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: () => Promise.resolve(true), dialog: null }),
  useInstitutions: () => ({
    institutions: [
      { institutionId: "i1", institutionName: "North" },
      ...(many.value ? [{ institutionId: "i2", institutionName: "South" }] : []),
    ],
  }),
}));

import AttendanceRulesPage from "../pages/AttendanceRulesPage";

const row = (over: Record<string, unknown> = {}) => ({
  id: "m1", departmentId: null, departmentName: null, minimumPercent: 75, from: "2026-06-01", to: null, planned: false, ...over,
});
const rules = (over: Record<string, unknown> = {}) => ({
  institutionId: "i1", institutionType: "SCHOOL", today: "2026-12-30", minimums: [row()], departments: [],
  markingPattern: "TEACHER_CHOICE", ...over,
});
const get = (data: unknown) => vi.mocked(api.get).mockResolvedValue({ data });

describe("attendance rules", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    many.value = false;
  });

  it("saves a new minimum for a school from a later day and refuses a past day", async () => {
    get(rules());
    vi.mocked(api.put).mockResolvedValue({ data: {} });
    render(<AttendanceRulesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Change the minimum of Whole institution" }));
    expect(screen.queryByLabelText(/^For/)).not.toBeInTheDocument();
    expect(screen.getByRole("spinbutton")).toHaveValue(75);
    fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "80" } });
    const save = within(screen.getByRole("dialog")).getByRole("button", { name: "Save" });
    fireEvent.change(screen.getByLabelText(/Starts on/), { target: { value: "2026-12-01" } });
    fireEvent.click(save);
    await waitFor(() => expect(screen.getByLabelText(/Starts on/)).toBeInvalid());
    expect(api.put).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/Starts on/), { target: { value: "2027-01-10" } });
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/tenants/t1/academic/attendance/thresholds", {
      institutionId: "i1", departmentId: null, minimumAttendancePercentage: 80, effectiveFrom: "2027-01-10",
    }));
  });

  it("shows what is in use and what starts later, and cancels only what may be cancelled", async () => {
    get(rules({
      institutionType: "COLLEGE", markingPattern: null, departments: [{ id: "d1", name: "Science" }],
      minimums: [row({ to: "2027-01-09" }), row({ id: "m2", minimumPercent: 80, from: "2027-01-10", planned: true }),
        row({ id: "m3", departmentId: "d1", departmentName: "Science", minimumPercent: 70 })],
    }));
    vi.mocked(api.delete).mockResolvedValue({ data: null });
    render(<AttendanceRulesPage />);
    expect(await screen.findByText("Starts later")).toBeInTheDocument();
    expect(screen.getAllByText("In use")).toHaveLength(2);
    expect(screen.queryByText("How the register is taken")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Remove the minimum of Whole institution" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Remove the minimum of Science" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel the planned minimum of Whole institution" }));
    await waitFor(() => expect(api.delete).toHaveBeenCalledWith(
      "/api/tenants/t1/academic/attendance/thresholds/m2", { params: { institutionId: "i1" } }));
  });

  it("saves how a school takes its register", async () => {
    get(rules());
    vi.mocked(api.put).mockResolvedValue({ data: {} });
    render(<AttendanceRulesPage />);
    expect(await screen.findByRole("radio", { name: /The teacher chooses/ })).toBeChecked();
    expect(screen.getByRole("button", { name: "Save" })).toBeDisabled();
    fireEvent.click(screen.getByRole("radio", { name: /Twice a day/ }));
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    await waitFor(() => expect(api.put).toHaveBeenCalledWith("/api/tenants/t1/academic/attendance/marking-pattern",
      { institutionId: "i1", markingPattern: "TWICE_DAILY" }));
  });

  it("keeps the form open with the server's reason when saving is refused", async () => {
    get(rules());
    vi.mocked(api.put).mockRejectedValue({ isAxiosError: true, response: { status: 422, data: {
      status: 422, code: "ATTENDANCE_RULE_DATE_PAST", error: "The start date is in the past. Choose today or a later date." } } });
    render(<AttendanceRulesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Set a minimum" }));
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Save" }));
    expect(await screen.findByText(/The start date is in the past/)).toBeInTheDocument();
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  it("asks a university which institution, and tells a person without the right", async () => {
    many.value = true;
    vi.mocked(api.get).mockRejectedValue({ isAxiosError: true, response: { status: 403, data: { status: 403, error: "No access" } } });
    render(<AttendanceRulesPage />);
    expect(screen.getByText("Its attendance rules are shown here.")).toBeInTheDocument();
    expect(api.get).not.toHaveBeenCalled();
    fireEvent.change(document.getElementById("attendance-rules-institution")!, { target: { value: "i2" } });
    await waitFor(() => expect(api.get).toHaveBeenCalled());
    await waitFor(() => expect(document.querySelector(".eds-skeleton")).toBeNull());
    expect(screen.queryByRole("button", { name: "Set a minimum" })).not.toBeInTheDocument();
  });

  it("offers to try again when loading fails", async () => {
    vi.mocked(api.get).mockRejectedValueOnce(new Error("offline"));
    render(<AttendanceRulesPage />);
    expect(await screen.findByText("We could not load the attendance rules")).toBeInTheDocument();
    get(rules());
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("In use")).toBeInTheDocument();
  });
});
