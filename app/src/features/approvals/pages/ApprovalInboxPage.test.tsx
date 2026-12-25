import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import { campusOperationsApi } from "../../campus-operations/api/campusOperationsApi";
import {
  approvalDelegationService,
  type ApprovalInboxItem,
} from "../../institution-admin/api/approvalDelegationService";
import ApprovalInboxPage from "./ApprovalInboxPage";

vi.mock("../../campus-operations/api/campusOperationsApi", () => ({
  campusOperationsApi: { notices: vi.fn() },
}));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({
  useActiveInstitutionId: () => "i1",
}));

vi.mock("../../institution-admin/api/approvalDelegationService", () => ({
  approvalDelegationService: {
    listInbox: vi.fn(),
    listMyRequests: vi.fn(),
    getApprovalRequest: vi.fn(),
    decideApproval: vi.fn(),
    cancelRequest: vi.fn(),
  },
}));

const item = (over: Partial<ApprovalInboxItem> = {}): ApprovalInboxItem => ({
  approvalRequestId: "r1",
  stepNo: 1,
  approverRoleCode: "SCHOOL_PRINCIPAL",
  decision: "PENDING",
  processCode: "SALARY_CHANGE_SCHOOL",
  subjectType: "SALARY_CHANGE_REQUEST",
  subjectId: "s1",
  subjectDisplay: "Salary change · Asha Rao · new basic 40000",
  institutionId: "i1",
  requesterActiveRole: "SCHOOL_ACCOUNTANT",
  requestedAt: "2026-12-01T10:00:00Z",
  currentStepNo: 1,
  requestStatus: "PENDING",
  ...over,
});

function renderPage(allowedActions: string[] = []) {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setTenantPermissions({
      tenantId: "t1",
      userAccountId: "u1",
      activeRoleCode: "SCHOOL_PRINCIPAL",
      activeRoleName: "Principal",
      allowedActions,
    }),
  );
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Acc",
      tenantId: "t1",
      userType: "STAFF",
      platformRole: null,
      roleCode: "SCHOOL_ACCOUNTANT",
      roleName: "Accountant",
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <ApprovalInboxPage />
      </MemoryRouter>
    </Provider>,
  );
}

describe("ApprovalInboxPage", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([]);
    vi.mocked(approvalDelegationService.listMyRequests).mockResolvedValue([item()]);
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      approvalRequestId: "r1",
      processCode: "SALARY_CHANGE_SCHOOL",
      status: "PENDING",
      currentStepNo: 1,
      subject: { type: "SALARY_CHANGE_REQUEST", id: "s1", display: "Salary change · Asha Rao" },
      steps: [{ stepNo: 1, approverRoleCode: "SCHOOL_PRINCIPAL", decision: "PENDING" }],
    } as never);
  });

  it("retest 22 Dec: school marks come into this inbox as requests, so there is no separate marks card", async () => {
    renderPage();
    expect(await screen.findByText("You’re all caught up")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Open marks approval" })).not.toBeInTheDocument();
  });

  it("TC-01: points a notice approver to notices others wrote that wait for approval", async () => {
    const notice = (id: string, over: Record<string, unknown>) => ({
      notice_id: id, title: id, body: "", status: "PENDING_APPROVAL", created_by: "u2", can_approve: true, ...over,
    });
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      notice("n1", {}),
      notice("n2", {}),
      notice("own", { created_by: "u1" }),
      notice("not-mine-to-approve", { can_approve: false }),
      notice("live", { status: "PUBLISHED" }),
    ] as never);
    renderPage(["NOTICE_PUBLISH_INSTITUTION"]);
    expect(await screen.findByText("2 notices are waiting for your approval.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open notices" })).toHaveAttribute("href", "/notices");
    expect(campusOperationsApi.notices).toHaveBeenCalledWith("t1", "i1");
  });

  it("TC-01: does not look up notices for a role that cannot publish them", async () => {
    renderPage(["NOTICE_SUBMIT"]);
    expect(await screen.findByText("You’re all caught up")).toBeInTheDocument();
    expect(campusOperationsApi.notices).not.toHaveBeenCalled();
    expect(screen.queryByRole("link", { name: "Open notices" })).not.toBeInTheDocument();
  });

  it("TC-02: shows request dates as day month year, not the US format", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "My requests" }));
    expect(await screen.findByText(/1 Dec 2026/)).toBeInTheDocument();
    expect(screen.queryByText(/12\/1\/2026/)).not.toBeInTheDocument();
  });

  it("shows the empty inbox state first", async () => {
    renderPage();
    expect(await screen.findByText("You’re all caught up")).toBeInTheDocument();
  });

  it("lists my requests and lets the requester cancel an untouched one", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "My requests" }));
    const row = await screen.findByText("Salary change · Asha Rao · new basic 40000");
    fireEvent.click(row);
    expect(await screen.findByRole("button", { name: "Cancel request" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Approve" })).not.toBeInTheDocument();
    await waitFor(() => expect(approvalDelegationService.listMyRequests).toHaveBeenCalled());
  });
});
