import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import StaffAppraisalPage from "./StaffAppraisalPage";

const state = vi.hoisted(() => ({
  auth: { user: { tenantId: "tenant-1" } },
  tenantPermissions: { current: { allowedActions: [] as string[] } },
}));
vi.mock("../../../store/hooks", () => ({ useAppSelector: (select: (value: typeof state) => unknown) => select(state) }));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn(), patch: vi.fn() } }));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listAcademicSessions: vi.fn().mockResolvedValue([]) },
}));
vi.mock("../../institution-admin/api/staffService", () => ({
  staffService: { list: vi.fn().mockResolvedValue({ items: [{ id: "staff-1", fullName: "Asha Rao", staffCode: "E-7" }] }) },
}));

const show = (actions: string[]) => {
  state.tenantPermissions.current.allowedActions = actions;
  render(
    <MemoryRouter initialEntries={["/i/inst-1"]}>
      <Routes><Route path="/i/:institutionId" element={<StaffAppraisalPage />} /></Routes>
    </MemoryRouter>,
  );
};

describe("StaffAppraisalPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.get).mockImplementation(async (url: string) => ({
      data: url.endsWith("/submissions")
        ? [{ id: "sub-1", staff_id: "staff-1", self_score: 60, hod_score: null, principal_score: null, final_rating: null, status: "SELF_SUBMITTED" }]
        : [{ id: "cycle-1", institution_id: "inst-1", academic_year_id: "y", name: "Annual", start_date: "2026-04-01", end_date: "2027-03-31", status: "OPEN", row_version: 1 }],
    }) as never);
    vi.mocked(api.patch).mockResolvedValue({} as never);
  });

  it("N8: shows staff by name and code, and N9: only the forms this role may use", async () => {
    show(["STAFF_APPRAISAL_VIEW"]);
    expect(await screen.findByText("1 Apr 2026 – 31 Mar 2027")).toBeInTheDocument();
    const picker = screen.getByLabelText(/Open cycle/);
    if (picker.tagName === "SELECT") {
      fireEvent.change(picker, { target: { value: "cycle-1" } });
    } else {
      fireEvent.click(picker);
      fireEvent.click(await screen.findByRole("option", { name: "Annual" }));
    }
    expect(await screen.findByRole("cell", { name: "Asha Rao (E-7)" })).toBeInTheDocument();
    expect(screen.queryByText("staff-1")).not.toBeInTheDocument();
    for (const name of [/Create cycle/, "Close", /self-evaluation/i, /HOD review/, /principal review/i, /peer feedback/i]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
  });

  it("N9: closing a cycle asks first", async () => {
    show(["STAFF_APPRAISAL_VIEW", "STAFF_APPRAISAL_CYCLE_MANAGE"]);
    fireEvent.click(await screen.findByRole("button", { name: "Close" }));
    expect(api.patch).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Close cycle" }));
    await waitFor(() => expect(api.patch).toHaveBeenCalledWith("/api/tenants/tenant-1/appraisals/cycles/cycle-1/status", { status: "CLOSED" }));
  });
});
