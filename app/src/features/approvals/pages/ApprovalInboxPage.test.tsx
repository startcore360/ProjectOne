import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import {
  approvalDelegationService,
  type ApprovalInboxItem,
} from "../../institution-admin/api/approvalDelegationService";
import ApprovalInboxPage from "./ApprovalInboxPage";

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

function renderPage() {
  const store = configureStore({ reducer: { auth: authReducer } });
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
