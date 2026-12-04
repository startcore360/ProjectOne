import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { staffLeavePolicyService } from "../api/staffLeavePolicyService";
import StaffLeavePolicyPage from "./StaffLeavePolicyPage";

vi.mock("../api/staffLeavePolicyService", () => ({
  staffLeavePolicyService: {
    list: vi.fn(),
    save: vi.fn(),
    previewCarryForward: vi.fn(),
    applyCarryForward: vi.fn(),
    listLeaveTypes: vi.fn(),
    createLeaveType: vi.fn(),
    renameLeaveType: vi.fn(),
    deactivateLeaveType: vi.fn(),
  },
}));

function renderPolicyPage(listError?: unknown) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "user-1", displayName: "Admin", roleCode: "ADMIN", roleName: "Admin",
    tenantId: "tenant-1", userType: "STAFF", platformRole: null, photoUrl: null,
    mustChangePassword: false,
  }));
  vi.mocked(staffLeavePolicyService.listLeaveTypes).mockResolvedValue({
    data: [{
      leaveTypeId: "leave-type-1", institutionId: "institution-1", leaveCode: "CASUAL",
      leaveName: "Casual leave", tracksBalance: true, isLossOfPay: false, isDefault: true, status: "ACTIVE",
    }],
  } as never);
  vi.mocked(staffLeavePolicyService.list).mockResolvedValue({
    data: [{
      policyId: "policy-1", leaveTypeId: "leave-type-1", leaveCode: "CASUAL",
      leaveName: "Casual leave", staffCategory: "TEACHING",
      daysPerYear: null, daysPerMonth: 1, leaveYearStartMonth: 4,
      carryForwardLimit: 0, encashmentAllowed: false, canGoNegative: false,
      documentRequiredAfterDays: null, halfDayAllowed: true,
      countWeekends: false, countHolidays: false,
      plainLanguagePreview: "A new teacher or faculty member gets 12 days of casual leave a year, 1 per month.",
    }],
  } as never);
  if (listError) vi.mocked(staffLeavePolicyService.list).mockRejectedValue(listError);
  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/university/institutions/institution-1/leave-policy"]}>
        <Routes>
          <Route path="/university/institutions/:institutionId/leave-policy" element={<StaffLeavePolicyPage />} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

const openTab = (name: string) => fireEvent.click(screen.getByRole("tab", { name: new RegExp(name) }));

describe("StaffLeavePolicyPage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows plain-language annual and monthly entitlement preview", async () => {
    renderPolicyPage();
    expect(await screen.findByText("Casual leave")).toBeInTheDocument();
    expect(screen.getByText("1 day a month")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Edit Casual leave for Teaching staff" }));
    expect(await screen.findByText("A new teacher or faculty member gets 12 days of casual leave a year, 1 per month.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save policy" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("button", { name: "Save policy" })).not.toBeInTheDocument());
    openTab("Year-end");
    expect(screen.getByRole("button", { name: "Preview carry-forward" })).toBeInTheDocument();
  });

  it("adds a custom leave type with the safe default policy workflow", async () => {
    vi.mocked(staffLeavePolicyService.createLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    // The internal code is made from the name; the admin is never asked for it.
    expect(screen.queryByLabelText("New leave code")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("New leave name"), { target: { value: "Special leave" } });
    fireEvent.click(screen.getByRole("button", { name: "Add leave type" }));
    await waitFor(() => expect(staffLeavePolicyService.createLeaveType).toHaveBeenCalledWith(
      "tenant-1", "institution-1",
      { leaveCode: "SPECIAL_LEAVE", leaveName: "Special leave", tracksBalance: true, isLossOfPay: false },
    ));
  });

  it("renames a leave type without deleting its history", async () => {
    vi.mocked(staffLeavePolicyService.renameLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    fireEvent.change(screen.getByLabelText("Leave type name"), { target: { value: "Casual time off" } });
    fireEvent.click(screen.getByRole("button", { name: "Save name" }));
    await waitFor(() => expect(staffLeavePolicyService.renameLeaveType).toHaveBeenCalledWith(
      "tenant-1", "institution-1", "leave-type-1", "Casual time off",
    ));
  });

  it("deactivates a leave type while preserving historical records", async () => {
    vi.mocked(staffLeavePolicyService.deactivateLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    fireEvent.click(screen.getByRole("button", { name: "Deactivate" }));
    await waitFor(() => expect(staffLeavePolicyService.deactivateLeaveType).toHaveBeenCalledWith(
      "tenant-1", "institution-1", "leave-type-1",
    ));
  });

  it("shows a denied state when the current role cannot manage policies", async () => {
    renderPolicyPage({ response: { status: 403 } });
    await waitFor(() => {
      expect(screen.getByText(/You do not have access to manage leave policies/i)).toBeInTheDocument();
    });
  });

  it("searches the rules and filters them by staff category", async () => {
    renderPolicyPage();
    await screen.findByText("Casual leave");
    const search = screen.getByLabelText("Search");
    fireEvent.change(search, { target: { value: "sick" } });
    expect(await screen.findByText("No leave type matches your search.")).toBeInTheDocument();
    fireEvent.change(search, { target: { value: "casual" } });
    expect(await screen.findByText("Casual leave")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Staff category"), { target: { value: "TEACHING" } });
    expect(screen.getByRole("button", { name: "Edit Casual leave for Teaching staff" })).toBeInTheDocument();
  });
});
