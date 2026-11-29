import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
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
  },
}));

function renderPolicyPage() {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "user-1", displayName: "Admin", roleCode: "ADMIN", roleName: "Admin",
    tenantId: "tenant-1", userType: "STAFF", platformRole: null, photoUrl: null,
    mustChangePassword: false,
  }));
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

describe("StaffLeavePolicyPage", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows plain-language annual and monthly entitlement preview", async () => {
    renderPolicyPage();
    await waitFor(() => {
      expect(screen.getByText("A new teacher or faculty member gets 12 days of casual leave a year, 1 per month."))
        .toBeInTheDocument();
      expect(screen.getByRole("button", { name: "Save policy" })).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "Preview carry-forward" })).toBeInTheDocument();
    });
  });

  it("shows a denied state when the current role cannot manage policies", async () => {
    vi.mocked(staffLeavePolicyService.list).mockRejectedValue({ response: { status: 403 } });
    renderPolicyPage();
    await waitFor(() => {
      expect(screen.getByText(/You do not have access to manage leave policies/i)).toBeInTheDocument();
    });
  });
});
