import { render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import notificationsReducer, { setPendingApprovalCount, setUnreadCount } from "../../../store/slices/notificationsSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { dashboardService } from "../api/dashboardService";
import { GenericWorkspace } from "./GenericWorkspace";

vi.mock("../api/sharedGet", () => ({ sharedGet: vi.fn().mockResolvedValue({ status: 200, data: [] }) }));
vi.mock("../api/dashboardService", () => ({ dashboardService: { getSummary: vi.fn(), getMetric: vi.fn() } }));
vi.mock("../../campus-operations/api/campusOperationsApi", () => ({ campusOperationsApi: { notices: vi.fn().mockResolvedValue([]) } }));

function renderFallback(props: { userType: "STAFF" | "APPLICANT"; roleName?: string | null }, pendingApprovalCount = 0, roleCode: string | null = null) {
  const store = configureStore({ reducer: { auth: authReducer, notifications: notificationsReducer, tenantPermissions: tenantPermissionsReducer } });
  store.dispatch(setUser({
    id: "u1", displayName: "Asha", tenantId: "tenant-1", userType: props.userType, platformRole: null,
    roleCode, roleName: props.roleName ?? null, photoUrl: null, mustChangePassword: false,
  }));
  store.dispatch(setTenantPermissions({
    tenantId: "tenant-1", userAccountId: "u1", activeRoleCode: roleCode, activeRoleName: null, scopeType: "INSTITUTION",
    institutionId: "inst-1", departmentId: null, allowedActions: ["SELF_SERVICE_VIEW", "APPROVAL_DELEGATE", "GRIEVANCE_CASE_VIEW"],
  }));
  store.dispatch(setPendingApprovalCount(pendingApprovalCount));
  store.dispatch(setUnreadCount(0));
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <GenericWorkspace name="Asha" userType={props.userType} roleName={props.roleName} />
      </MemoryRouter>
    </Provider>,
  );
}

const cardLabels = () => [...document.querySelectorAll(".kpi-grid .kpi__label")].map((node) => node.textContent);

describe("GenericWorkspace fallback", () => {
  beforeEach(() => { vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: { metrics: {} } } as never); });

  it("gives a staff member with no mapped role four own cards and the common pages instead of an empty shell", async () => {
    renderFallback({ userType: "STAFF", roleName: "Exam Coordinator" });
    expect(screen.getByText(/signed in as Exam Coordinator/i)).toBeInTheDocument();
    expect(cardLabels()).toEqual(["Approvals waiting", "Unread notifications", "My leave balance", "My leave requests"]);
    expect(await screen.findByText("Not set")).toBeInTheDocument();
    expect(screen.getByText("Notices").closest("a")).toHaveAttribute("href", "/notices");
    expect(screen.getByText("Leave and requests").closest("a")).toHaveAttribute("href", "/self-service");
    expect(screen.getByText("My profile").closest("a")).toHaveAttribute("href", "/profile");
    expect(await screen.findByText("Latest notices")).toBeInTheDocument();
    // No role dashboard, but it is not the dead "workspace is ready" shell.
    expect(screen.queryByText("Your workspace is ready")).not.toBeInTheDocument();
  });

  it("explains a missing active role when roleName is null", async () => {
    renderFallback({ userType: "STAFF", roleName: null });
    expect(screen.getByText(/No active role is set for you yet/i)).toBeInTheDocument();
    expect(await screen.findByText("Not set")).toBeInTheDocument();
  });

  it("puts waiting approvals first, with a link to the inbox", async () => {
    renderFallback({ userType: "STAFF", roleName: null }, 3);
    expect(screen.getByRole("region", { name: "Most important now" })).toHaveTextContent("3 approvals waiting for you");
    expect(screen.getByRole("link", { name: /Approvals waiting: 3/ })).toHaveAttribute("href", "/approvals");
    expect(await screen.findByText("Not set")).toBeInTheDocument();
  });

  it("says all caught up when nothing is pending", async () => {
    renderFallback({ userType: "STAFF", roleName: null }, 0);
    expect(await screen.findByText("You are all caught up")).toBeInTheDocument();
    expect(screen.getByText("Nothing waiting for you")).toBeInTheDocument();
  });

  it("shows the Internal Complaints Committee its open grievances first", async () => {
    vi.mocked(dashboardService.getSummary).mockResolvedValue({ data: { metrics: { grievancesOpen: { status: "SUCCESS", value: 2 } } } } as never);
    renderFallback({ userType: "STAFF", roleName: "Internal Complaints Committee" }, 0, "INTERNAL_COMPLAINTS_COMMITTEE");
    expect(await screen.findByRole("link", { name: /Open grievances: 2/ })).toHaveAttribute("href", "/governance");
    await waitFor(() => expect(cardLabels()).toEqual(["Open grievances", "Approvals waiting", "Unread notifications", "My leave balance"]));
  });

  it("keeps the original empty-state card for an applicant", () => {
    renderFallback({ userType: "APPLICANT", roleName: null });
    expect(screen.getByText("Your workspace is ready")).toBeInTheDocument();
  });
});
