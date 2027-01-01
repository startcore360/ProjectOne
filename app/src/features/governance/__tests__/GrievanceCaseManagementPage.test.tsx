import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import GrievanceCaseManagementPage from "../pages/GrievanceCaseManagementPage";

const mocks = vi.hoisted(() => ({
  can: vi.fn(() => true),
  submit: vi.fn(),
  list: vi.fn(),
  detail: vi.fn(),
  evidence: vi.fn(),
  actions: vi.fn(),
  hearings: vi.fn(),
  escalate: vi.fn(),
}));
vi.mock("../../profile/hooks/useTenantAccess", () => ({ useTenantAccess: () => ({ can: mocks.can }) }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: () => "tenant-t9" }));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn().mockResolvedValue({ items: [{ institutionId: "institution-1", institutionName: "Test School", institutionType: "SCHOOL" }] }) },
}));
vi.mock("../../user-management/api/userManagementService", () => ({
  userManagementService: { listUsers: vi.fn().mockResolvedValue({ data: { users: [] } }) },
}));
vi.mock("../api/governanceApi", () => ({
  governanceApi: {
    submitGrievance: mocks.submit,
    grievances: mocks.list,
    grievance: mocks.detail,
    grievanceEvidence: mocks.evidence,
    grievanceActions: mocks.actions,
    grievanceHearings: mocks.hearings,
    escalateOverdueGrievances: mocks.escalate,
    assignGrievance: vi.fn(),
    scheduleHearing: vi.fn(),
    recordMinutes: vi.fn(),
    issuePenalty: vi.fn(),
    resolveGrievance: vi.fn(),
    uploadGrievanceEvidence: vi.fn(),
  },
}));

const renderPage = (ui: React.ReactElement, path = "/governance") => render(<MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>);

describe("GrievanceCaseManagementPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.can.mockReturnValue(true);
    mocks.actions.mockResolvedValue([]);
    mocks.hearings.mockResolvedValue([]);
    mocks.submit.mockResolvedValue({ caseNumber: "GRV-2026-T9TEST", status: "SUBMITTED", submittedAt: "2026-11-26T10:00:00Z" });
  });

  it("submits a named or anonymous grievance and shows only a receipt", async () => {
    renderPage(<GrievanceCaseManagementPage mode="submit" />);
    expect(await screen.findByText("Test School")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Details/), { target: { value: "I need to report an incident." } });
    fireEvent.click(screen.getByRole("button", { name: "Submit confidential grievance" }));

    await waitFor(() => expect(mocks.submit).toHaveBeenCalledWith("tenant-t9", {
      institutionId: "institution-1", category: "GENERAL",
      details: "I need to report an incident.", accusedUserId: null, anonymous: false,
    }));
    expect(await screen.findByText("GRV-2026-T9TEST")).toBeInTheDocument();
    expect(screen.getByText(/does not grant access to case details/i)).toBeInTheDocument();
  });

  it("renders only cases returned by the PO-T05-protected API", async () => {
    mocks.list.mockResolvedValue([{
      grievanceCaseId: "case-1", caseNumber: "GRV-2026-001", institutionId: "institution-1",
      category: "HARASSMENT", details: "Confidential case details", accusedUserId: "accused-1",
      anonymousSubmission: false, status: "SUBMITTED", assignedToUserId: null,
      nextHearingAt: null, resolutionNotes: null, submittedAt: "2026-11-26T10:00:00Z",
    }]);
    mocks.detail.mockResolvedValue({
      grievanceCaseId: "case-1", caseNumber: "GRV-2026-001", institutionId: "institution-1",
      category: "HARASSMENT", details: "Confidential case details", accusedUserId: "accused-1",
      anonymousSubmission: false, status: "SUBMITTED", assignedToUserId: null,
      nextHearingAt: null, resolutionNotes: null, submittedAt: "2026-11-26T10:00:00Z",
    });
    mocks.evidence.mockResolvedValue([]);
    renderPage(<GrievanceCaseManagementPage mode="review" />);
    expect(await screen.findByText("Test School")).toBeInTheDocument();
    expect(await screen.findByText("GRV-2026-001")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /GRV-2026-001/ }));
    await waitFor(() => expect(mocks.detail).toHaveBeenCalledWith("tenant-t9", "case-1"));
    expect(await screen.findByText("Confidential case details")).toBeInTheDocument();
  });

  it("opens the case a notification links to", async () => {
    mocks.detail.mockResolvedValue({
      grievanceCaseId: "case-9", caseNumber: "GRV-2026-009", institutionId: "institution-1",
      category: "GENERAL", details: "Linked case details", accusedUserId: null,
      anonymousSubmission: false, status: "SUBMITTED", assignedToUserId: null,
      nextHearingAt: null, resolutionNotes: null, submittedAt: "2026-11-26T10:00:00Z",
    });
    mocks.evidence.mockResolvedValue([]);
    renderPage(<GrievanceCaseManagementPage mode="review" />, "/governance?tab=grievances&case=case-9");
    expect(await screen.findByText("Test School")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("Linked case details")).toBeInTheDocument());
    expect(mocks.detail).toHaveBeenCalledWith("tenant-t9", "case-9");
  });

  it("shows an empty state when the queue has no cases", async () => {
    mocks.list.mockResolvedValue([]);
    renderPage(<GrievanceCaseManagementPage mode="review" />);
    expect(await screen.findByText("No cases in this queue")).toBeInTheDocument();
  });

  it("shows a retry state when the queue cannot be loaded", async () => {
    mocks.list.mockRejectedValue(new Error("boom"));
    renderPage(<GrievanceCaseManagementPage mode="review" />);
    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(screen.queryByText("boom")).not.toBeInTheDocument();
  });

  it("asks for confirmation before escalating overdue cases and does nothing on cancel", async () => {
    renderPage(<GrievanceCaseManagementPage mode="review" />);
    await waitFor(() => expect(screen.getByRole("button", { name: "Escalate overdue cases" })).toBeEnabled());
    fireEvent.click(screen.getByRole("button", { name: "Escalate overdue cases" }));
    expect(await screen.findByText("Escalate overdue cases?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /cancel/i }));
    await waitFor(() => expect(screen.queryByText("Escalate overdue cases?")).not.toBeInTheDocument());
    expect(mocks.escalate).not.toHaveBeenCalled();
  });

  it("names the accused and offers no changes on a closed case", async () => {
    const { userManagementService } = await import("../../user-management/api/userManagementService");
    vi.mocked(userManagementService.listUsers).mockResolvedValue({
      data: { users: [{ userAccountId: "accused-1", displayName: "Ravi Kumar", userType: "STAFF" }] },
    } as never);
    mocks.detail.mockResolvedValue({
      grievanceCaseId: "case-2", caseNumber: "GRV-2026-002", institutionId: "institution-1",
      category: "GENERAL", details: "Closed case details", accusedUserId: "accused-1",
      anonymousSubmission: false, status: "RESOLVED", assignedToUserId: null,
      nextHearingAt: null, resolutionNotes: "Done", submittedAt: "2026-11-26T10:00:00Z",
    });
    mocks.evidence.mockResolvedValue([]);
    renderPage(<GrievanceCaseManagementPage mode="review" />, "/governance?tab=grievances&case=case-2");
    expect(await screen.findByText("Accused: Ravi Kumar")).toBeInTheDocument();
    for (const name of ["Assign", "Schedule", "Upload evidence", "Resolve", "Dismiss", "Record penalty"]) {
      expect(screen.queryByRole("button", { name })).not.toBeInTheDocument();
    }
  });
});
