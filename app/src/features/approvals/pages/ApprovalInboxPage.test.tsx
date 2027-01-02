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
import { leaveService } from "../../leave/api/leaveService";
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

function renderPage(allowedActions: string[] = [], path = "/approvals") {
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
      <MemoryRouter initialEntries={[path]}>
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

  it("opens the request a notification links to, not the first one", async () => {
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([item(), item({ approvalRequestId: "r2" })]);
    renderPage(undefined, "/approvals?request=r2");
    await waitFor(() => expect(approvalDelegationService.getApprovalRequest).toHaveBeenCalledWith("t1", "r2"));
    expect(approvalDelegationService.getApprovalRequest).not.toHaveBeenCalledWith("t1", "r1");
  });

  it("opens My requests for a decided request", async () => {
    renderPage(undefined, "/approvals?view=mine&request=r1");
    await waitFor(() => expect(approvalDelegationService.getApprovalRequest).toHaveBeenCalledWith("t1", "r1"));
    expect(screen.getByRole("button", { name: "My requests" })).toHaveAttribute("aria-pressed", "true");
    expect(approvalDelegationService.listInbox).not.toHaveBeenCalled();
  });

  it("links a scholarship request to its student list", async () => {
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([item()]);
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      approvalRequestId: "r1", processCode: "SCHOLARSHIP_LIST", status: "PENDING", currentStepNo: 1,
      subject: { type: "SCHOLARSHIP_AWARD_LIST", id: "l1", display: "Scholarship · Merit · 2 students · ₹1,000.00" },
      steps: [{ stepNo: 1, approverRoleCode: "MANAGEMENT", decision: "PENDING" }],
    } as never);
    renderPage();
    expect(await screen.findByRole("link", { name: "Open the scholarship list" })).toHaveAttribute("href", "/finance/scholarships?list=l1");
  });

  it("says so when the linked request is no longer waiting, and opens no other request", async () => {
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([item()]);
    renderPage(undefined, "/approvals?request=gone");
    expect(await screen.findByText(/no longer waiting for you/)).toBeInTheDocument();
    expect(approvalDelegationService.getApprovalRequest).not.toHaveBeenCalled();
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

  const feeRequest = (feeStructure: unknown) => {
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([
      item({ processCode: "FEE_STRUCTURE", subjectType: "FEE_STRUCTURE", subjectDisplay: "Fees · Grade 1" }),
    ]);
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      approvalRequestId: "r1",
      processCode: "FEE_STRUCTURE",
      status: "PENDING",
      currentStepNo: 1,
      subject: { type: "FEE_STRUCTURE", id: "f1", display: "Fees · Grade 1", feeStructure },
      steps: [{ stepNo: 1, approverRoleCode: "SCHOOL_PRINCIPAL", decision: "PENDING" }],
    } as never);
  };

  it("BUG-05: shows the class, year, fee items, total and instalments before approving", async () => {
    feeRequest({
      appliesTo: "Grade 1",
      college: false,
      academicYear: "2026-27",
      totalAmount: 15000,
      items: [{ name: "Tuition", amount: 14000 }, { name: "Library", amount: 1000 }],
      instalments: [
        { number: 1, dueDate: "2027-01-10", amount: 7500 },
        { number: 2, dueDate: "2027-03-10", amount: 7500 },
      ],
    });
    renderPage();
    expect(await screen.findByText("Grade 1")).toBeInTheDocument();
    expect(screen.getByText("2026-27")).toBeInTheDocument();
    expect(screen.getByText("Tuition").parentElement).toHaveTextContent("₹14,000.00");
    expect(screen.getByText("Total").parentElement).toHaveTextContent("₹15,000.00");
    expect(screen.getByText("1 · Due 10 Jan 2027").parentElement).toHaveTextContent("₹7,500.00");
    expect(screen.getByRole("button", { name: "Approve" })).toBeEnabled();
  });

  it("BUG-05: blocks approving, but not rejecting, when the fee details could not be loaded", async () => {
    feeRequest(null);
    renderPage();
    expect(await screen.findByText(/fee items and instalments could not be loaded/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Approve" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Reject" })).toBeEnabled();
  });

  it("UX-06: My requests has its own caption and empty message", async () => {
    vi.mocked(approvalDelegationService.listMyRequests).mockResolvedValue([]);
    renderPage();
    expect(await screen.findByText("Current approval steps assigned to your account")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "My requests" }));
    expect(await screen.findByText("No requests yet")).toBeInTheDocument();
    expect(screen.getByText("Requests you have raised")).toBeInTheDocument();
    expect(screen.queryByText(/assigned to your/)).not.toBeInTheDocument();
  });

  it("sends the requester of a leave to Self-service, where cancelling asks for a reason", async () => {
    const request = await approvalDelegationService.getApprovalRequest("t1", "r1");
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      ...request, subject: { ...request.subject, type: "LEAVE_REQUEST" },
    });
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "My requests" }));
    fireEvent.click(await screen.findByText("Salary change · Asha Rao · new basic 40000"));
    expect(await screen.findByRole("link", { name: /Self-service/ })).toHaveAttribute("href", "/self-service?tab=leaves");
    expect(screen.queryByRole("button", { name: "Cancel request" })).not.toBeInTheDocument();
  });

  it("downloads the paper of a leave with the sign-in, not through a plain link", async () => {
    const request = await approvalDelegationService.getApprovalRequest("t1", "r1");
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      ...request, subject: { ...request.subject, type: "LEAVE_REQUEST", documentFileId: "f1", documentScanStatus: "CLEAN" },
    });
    const download = vi.spyOn(leaveService, "downloadPaper").mockResolvedValue(undefined);
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([item()]);
    renderPage();
    fireEvent.click(await screen.findByText("Salary change · Asha Rao · new basic 40000"));
    fireEvent.click(await screen.findByRole("button", { name: "Download supporting document" }));
    await waitFor(() => expect(download).toHaveBeenCalledWith("t1", "f1", "supporting-document"));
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

  const showRequest = (type: string, subject: Record<string, unknown>) => {
    vi.mocked(approvalDelegationService.listInbox).mockResolvedValue([item({ subjectType: type, subjectDisplay: "Exam request" })]);
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue({
      approvalRequestId: "r1", processCode: "EXAM", status: "PENDING", currentStepNo: 1,
      subject: { type, id: "s1", display: "Exam request", ...subject },
      steps: [{ stepNo: 1, approverRoleCode: "SCHOOL_PRINCIPAL", decision: "PENDING" }],
    } as never);
    renderPage();
  };

  it("EX-11: shows every paper of an exam timetable before it can be approved", async () => {
    showRequest("EXAM_CYCLE", { examTimetable: { cycleName: "Mid", startDate: "2026-12-10", endDate: "2026-12-19", papers: [
      { subject: "English", className: "LKG A", examDate: "2026-12-14", startTime: "09:00:00", endTime: "10:00:00", maxMarks: 50, passMarks: 18, room: "101", invigilators: ["Asha Rao"] }] } });
    expect(await screen.findByText("English · LKG A")).toBeInTheDocument();
    expect(screen.getByText(/Invigilator: Asha Rao/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Approve" })).toBeEnabled();
  });

  it("EX-17: shows each student's mark or absence", async () => {
    showRequest("EXAM_PAPER_SUBMISSION", { examMarks: { subject: "English", section: "LKG A", cycleName: "Mid", examDate: "2026-12-14", maxMarks: 50, passMarks: 18, submittedBy: "Teacher One",
      students: [{ studentName: "Asha", studentCode: "S1", marks: 12, absent: false }, { studentName: "Ravi", studentCode: "S2", marks: null, absent: true }] } });
    expect(await screen.findByText("12 / 50 · below pass")).toBeInTheDocument();
    expect(screen.getByText("Absent")).toBeInTheDocument();
    expect(screen.getByText("Teacher One")).toBeInTheDocument();
  });

  it("EX-17: marks that could not be read cannot be approved", async () => {
    showRequest("EXAM_PAPER_SUBMISSION", { examMarks: null });
    expect(await screen.findByText(/student marks could\s+not be loaded/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Approve" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Reject" })).toBeEnabled();
  });

  it("DOC-4: lists notices approved or rejected recently, with the reason", async () => {
    const base = { body: "", created_by: "u2", audience_kind: "INSTITUTION" };
    vi.mocked(campusOperationsApi.notices).mockResolvedValue([
      { ...base, notice_id: "n1", title: "Holiday", status: "PUBLISHED", published_at: "2026-12-20T10:00:00Z" },
      { ...base, notice_id: "n2", title: "Trip", status: "REJECTED", rejected_at: "2026-12-21T10:00:00Z", rejected_reason: "Wrong date" },
      { ...base, notice_id: "n3", title: "Draft only", status: "DRAFT" },
    ] as never);
    renderPage(["NOTICE_PUBLISH_INSTITUTION"]);
    expect(await screen.findByRole("link", { name: "Holiday" })).toHaveAttribute("href", "/notices");
    expect(screen.getByText("Reason: Wrong date")).toBeInTheDocument();
    expect(screen.queryByText("Draft only")).not.toBeInTheDocument();
  });

  it("BC-5: Refresh, and coming back to the tab, show the new status of the open request", async () => {
    const detail = (status: string) => ({
      approvalRequestId: "r1", processCode: "SALARY_CHANGE_SCHOOL", status, currentStepNo: 1,
      subject: { type: "SALARY_CHANGE_REQUEST", id: "s1", display: "Salary change · Asha Rao" },
      steps: [{ stepNo: 1, approverRoleCode: "SCHOOL_PRINCIPAL", decision: status }],
    }) as never;
    renderPage(undefined, "/approvals?view=mine&request=r1");
    await waitFor(() => expect(approvalDelegationService.getApprovalRequest).toHaveBeenCalled());
    await screen.findByRole("button", { name: /refresh/i });

    vi.mocked(approvalDelegationService.listMyRequests).mockResolvedValue([item({ requestStatus: "APPROVED" })]);
    vi.mocked(approvalDelegationService.getApprovalRequest).mockResolvedValue(detail("APPROVED"));
    const before = vi.mocked(approvalDelegationService.getApprovalRequest).mock.calls.length;
    fireEvent.click(screen.getByRole("button", { name: /refresh/i }));
    await waitFor(() => expect(vi.mocked(approvalDelegationService.getApprovalRequest).mock.calls.length).toBeGreaterThan(before));
    await waitFor(() => expect(screen.getAllByText(/^Approved$/).length).toBeGreaterThan(1));

    const again = vi.mocked(approvalDelegationService.getApprovalRequest).mock.calls.length;
    fireEvent(document, new Event("visibilitychange"));
    await waitFor(() => expect(vi.mocked(approvalDelegationService.getApprovalRequest).mock.calls.length).toBeGreaterThan(again));
  });
});
