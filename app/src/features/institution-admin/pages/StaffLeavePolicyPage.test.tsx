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
    getLeaveRule: vi.fn(),
    saveLeaveRule: vi.fn(),
  },
}));

function renderPolicyPage(listError?: unknown) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(
    setUser({
      id: "user-1",
      displayName: "Admin",
      roleCode: "ADMIN",
      roleName: "Admin",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  vi.mocked(staffLeavePolicyService.listLeaveTypes).mockResolvedValue({
    data: [
      {
        leaveTypeId: "leave-type-1",
        institutionId: "institution-1",
        leaveCode: "CASUAL",
        leaveName: "Casual leave",
        tracksBalance: true,
        isLossOfPay: false,
        isDefault: true,
        status: "ACTIVE",
      },
    ],
  } as never);
  vi.mocked(staffLeavePolicyService.list).mockResolvedValue({
    data: [
      {
        policyId: "policy-1",
        leaveTypeId: "leave-type-1",
        leaveCode: "CASUAL",
        leaveName: "Casual leave",
        staffCategory: "TEACHING",
        daysPerYear: null,
        daysPerMonth: 1,
        leaveYearStartMonth: 4,
        carryForwardLimit: 0,
        encashmentAllowed: false,
        canGoNegative: false,
        documentRequiredAfterDays: null,
        halfDayAllowed: true,
        countWeekends: false,
        countHolidays: false,
        plainLanguagePreview:
          "A new teacher or faculty member gets 12 days of casual leave a year, 1 per month.",
      },
    ],
  } as never);
  if (listError) vi.mocked(staffLeavePolicyService.list).mockRejectedValue(listError);
  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/admin/institutions/institution-1/leave-policy"]}>
        <Routes>
          <Route
            path="/admin/institutions/:institutionId/leave-policy"
            element={<StaffLeavePolicyPage />}
          />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

const openTab = (name: string) =>
  fireEvent.click(screen.getByRole("tab", { name: new RegExp(name) }));

describe("StaffLeavePolicyPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(staffLeavePolicyService.getLeaveRule).mockResolvedValue({ data: { countDaysBetween: false } } as never);
  });

  it("switches on counting the off days between two leave days", async () => {
    vi.mocked(staffLeavePolicyService.saveLeaveRule).mockResolvedValue({ data: { countDaysBetween: true } } as never);
    renderPolicyPage();
    const box = await screen.findByLabelText("Count off days between two leave days");
    const save = screen.getByRole("button", { name: "Save" });
    expect(box).not.toBeChecked();
    expect(save).toBeDisabled();
    expect(screen.getByText(/takes 2 days.*payroll cuts 2 days of pay/)).toBeInTheDocument();
    fireEvent.click(box);
    expect(screen.getByText(/takes 4 days.*payroll cuts 4 days of pay/)).toBeInTheDocument();
    fireEvent.click(save);
    await waitFor(() => expect(staffLeavePolicyService.saveLeaveRule).toHaveBeenCalledWith("tenant-1", "institution-1", { countDaysBetween: true }));
    await waitFor(() => expect(save).toBeDisabled());
    expect(box).toBeChecked();
  });

  it("shows why the off-day rule was not saved and keeps the choice", async () => {
    vi.mocked(staffLeavePolicyService.saveLeaveRule).mockRejectedValue({ isAxiosError: true, response: { status: 409, data: { error: "The rule is locked." } } });
    renderPolicyPage();
    fireEvent.click(await screen.findByLabelText("Count off days between two leave days"));
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(await screen.findByText("The rule is locked.")).toBeInTheDocument();
    expect(screen.getByLabelText("Count off days between two leave days")).toBeChecked();
  });

  it("shows plain-language annual and monthly entitlement preview", async () => {
    renderPolicyPage();
    expect(await screen.findByText("Casual leave")).toBeInTheDocument();
    expect(screen.getByText("1 day a month")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Edit Casual leave for Teaching staff" }));
    expect(
      await screen.findByText(
        "A new teacher or faculty member gets 12 days of casual leave a year, 1 per month.",
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Save policy" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() =>
      expect(screen.queryByRole("button", { name: "Save policy" })).not.toBeInTheDocument(),
    );
    openTab("Year-end");
    expect(screen.getByRole("button", { name: "Preview carry-forward" })).toBeInTheDocument();
  });

  it("UX-18: adds the standard leave types in one click, skipping any that already exist", async () => {
    vi.mocked(staffLeavePolicyService.createLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    fireEvent.click(await screen.findByRole("button", { name: "Add standard leave types" }));
    // Casual leave is already present, so only the other five standard types are created.
    await waitFor(() => expect(staffLeavePolicyService.createLeaveType).toHaveBeenCalledTimes(5));
    const names = vi.mocked(staffLeavePolicyService.createLeaveType).mock.calls.map((c) => c[2].leaveName);
    expect(names).toContain("Sick leave");
    expect(names).toContain("Loss of pay");
    expect(names).not.toContain("Casual leave");
  });

  it("keeps the chosen basis while the number is cleared and saves a monthly entitlement above 1", async () => {
    vi.mocked(staffLeavePolicyService.save).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    fireEvent.click(await screen.findByRole("button", { name: "Edit Casual leave for Teaching staff" }));
    const month = await screen.findByLabelText("Days per month");
    fireEvent.change(month, { target: { value: "" } });
    // Clearing the number must not flip the basis back to "per year".
    expect(screen.getByLabelText("Entitlement basis")).toHaveValue("MONTH");
    expect(screen.getByLabelText("Days per month")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save policy" }));
    expect(await screen.findByText("Enter the days given each month. Use 0 for none.")).toBeInTheDocument();
    expect(staffLeavePolicyService.save).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText("Days per month"), { target: { value: "2.5" } });
    fireEvent.click(screen.getByRole("button", { name: "Save policy" }));
    await waitFor(() => expect(staffLeavePolicyService.save).toHaveBeenCalled());
    const input = vi.mocked(staffLeavePolicyService.save).mock.calls[0].at(-1) as { daysPerMonth: number | null; daysPerYear: number | null };
    expect(input.daysPerMonth).toBe(2.5);
    expect(input.daysPerYear).toBeNull();
  });

  it("remembers each basis value separately when switching between month and year", async () => {
    renderPolicyPage();
    fireEvent.click(await screen.findByRole("button", { name: "Edit Casual leave for Teaching staff" }));
    fireEvent.change(await screen.findByLabelText("Entitlement basis"), { target: { value: "YEAR" } });
    fireEvent.change(screen.getByLabelText("Days per year"), { target: { value: "12" } });
    fireEvent.change(screen.getByLabelText("Entitlement basis"), { target: { value: "MONTH" } });
    expect(screen.getByLabelText("Days per month")).toHaveValue(1);
    fireEvent.change(screen.getByLabelText("Entitlement basis"), { target: { value: "YEAR" } });
    expect(screen.getByLabelText("Days per year")).toHaveValue(12);
  });

  it("adds a custom leave type with the safe default policy workflow", async () => {
    vi.mocked(staffLeavePolicyService.createLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    // The internal code is made from the name; the admin is never asked for it.
    expect(screen.queryByLabelText("New leave code")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("New leave name"), {
      target: { value: "Special leave" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Add leave type" }));
    await waitFor(() =>
      expect(staffLeavePolicyService.createLeaveType).toHaveBeenCalledWith(
        "tenant-1",
        "institution-1",
        {
          leaveCode: "SPECIAL_LEAVE",
          leaveName: "Special leave",
          tracksBalance: true,
          isLossOfPay: false,
        },
      ),
    );
  });

  it("renames a leave type without deleting its history", async () => {
    vi.mocked(staffLeavePolicyService.renameLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    fireEvent.change(screen.getByLabelText("Leave type name"), {
      target: { value: "Casual time off" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save name" }));
    await waitFor(() =>
      expect(staffLeavePolicyService.renameLeaveType).toHaveBeenCalledWith(
        "tenant-1",
        "institution-1",
        "leave-type-1",
        "Casual time off",
      ),
    );
  });

  it("deactivates a leave type while preserving historical records", async () => {
    vi.mocked(staffLeavePolicyService.deactivateLeaveType).mockResolvedValue({ data: {} } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Leave types");
    fireEvent.click(screen.getByRole("button", { name: "Deactivate" }));
    expect(staffLeavePolicyService.deactivateLeaveType).not.toHaveBeenCalled(); // asks first
    const confirmButtons = screen.getAllByRole("button", { name: "Deactivate" });
    fireEvent.click(confirmButtons[confirmButtons.length - 1]);
    await waitFor(() =>
      expect(staffLeavePolicyService.deactivateLeaveType).toHaveBeenCalledWith(
        "tenant-1",
        "institution-1",
        "leave-type-1",
      ),
    );
  });

  it("asks with the counts before applying carry-forward", async () => {
    const data = { staffCount: 4, carryForwardDays: 10, daysForfeited: 2, message: "Preview ready." };
    vi.mocked(staffLeavePolicyService.previewCarryForward).mockResolvedValue({ data } as never);
    vi.mocked(staffLeavePolicyService.applyCarryForward).mockResolvedValue({ data } as never);
    renderPolicyPage();
    await screen.findByText("Casual leave");
    openTab("Year-end");
    fireEvent.click(screen.getByRole("button", { name: "Preview carry-forward" }));
    fireEvent.click(await screen.findByRole("button", { name: "Apply reviewed carry-forward" }));
    expect(screen.getByText(/For 4 staff/)).toBeInTheDocument();
    expect(staffLeavePolicyService.applyCarryForward).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Yes, apply" }));
    await waitFor(() => expect(staffLeavePolicyService.applyCarryForward).toHaveBeenCalled());
  });

  it("shows a denied state when the current role cannot manage policies", async () => {
    renderPolicyPage({ response: { status: 403 } });
    await waitFor(() => {
      expect(
        screen.getByText(/You do not have access to manage leave policies/i),
      ).toBeInTheDocument();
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
    expect(
      screen.getByRole("button", { name: "Edit Casual leave for Teaching staff" }),
    ).toBeInTheDocument();
  });
});
