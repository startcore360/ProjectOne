import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactElement } from "react";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearInstitutionsCache } from "../../../hooks";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { leaveService, type ApprovedLeave, type StudentLeaveRow, type UnpaidLeave } from "../api/leaveService";
import ApprovedLeavePage from "./ApprovedLeavePage";
import StudentLeaveListPage from "./StudentLeaveListPage";
import UnpaidLeavePage from "./UnpaidLeavePage";

vi.mock("../../institution-admin/api/institutionService", () => ({ institutionService: { listInstitutions: vi.fn() } }));
vi.mock("../api/leaveService", () => ({
  leaveService: {
    unpaidToConfirm: vi.fn(), confirmUnpaid: vi.fn(), approvedByMe: vi.fn(), cancelApproved: vi.fn(),
    studentLeave: vi.fn(), downloadPaper: vi.fn(),
  },
}));

const service = vi.mocked(leaveService);
const failure = (status: number, error: string) => ({ isAxiosError: true, response: { status, data: { error } } });
const institutions = (...names: string[]) =>
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({
    items: names.map((name, index) => ({ institutionId: `i-${index + 1}`, institutionName: name, institutionType: "COLLEGE" })),
  } as never);

function show(page: ReactElement) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "u-1", displayName: "Asha", tenantId: "t-1", userType: "STAFF", platformRole: null,
    roleCode: "HR_MANAGER", roleName: "HR Manager", photoUrl: null, mustChangePassword: false,
  }));
  return render(<Provider store={store}><MemoryRouter>{page}</MemoryRouter></Provider>);
}

beforeEach(() => {
  vi.clearAllMocks();
  clearInstitutionsCache();
  institutions("Main College");
});

describe("Unpaid leave to confirm", () => {
  const row = (over: Partial<UnpaidLeave> = {}): UnpaidLeave => ({
    leaveRequestId: "l-1", staffName: "Ravi Kumar", staffCode: "S-7", institutionName: "Main College", leaveTypeName: "Casual leave",
    startDate: "2026-12-07", endDate: "2026-12-09", days: 3, unpaidDays: 2, approvedAt: null, canConfirm: true, ...over,
  });

  it("confirms after a question and reads the list again", async () => {
    service.unpaidToConfirm.mockResolvedValueOnce([row()]).mockResolvedValueOnce([]);
    service.confirmUnpaid.mockResolvedValue(undefined);
    show(<UnpaidLeavePage />);
    expect(screen.queryByText("Nothing to confirm")).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "Confirm unpaid days of Ravi Kumar" }));
    const question = await screen.findByRole("dialog");
    expect(within(question).getByText(/will not be paid for 2 days/)).toBeInTheDocument();
    expect(service.confirmUnpaid).not.toHaveBeenCalled();
    fireEvent.click(within(question).getByRole("button", { name: "Confirm" }));
    await waitFor(() => expect(service.confirmUnpaid).toHaveBeenCalledWith("t-1", "l-1"));
    expect(await screen.findByText("Nothing to confirm")).toBeInTheDocument();
  });

  it("does not offer Confirm for a row the person may not confirm", async () => {
    service.unpaidToConfirm.mockResolvedValue([row({ canConfirm: false })]);
    show(<UnpaidLeavePage />);
    expect(await screen.findByText("Ravi Kumar")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Confirm unpaid days/ })).not.toBeInTheDocument();
    expect(screen.getByText("Another HR Manager or Admin confirms this")).toBeInTheDocument();
  });

  it("shows the server's message when a confirmation is refused", async () => {
    service.unpaidToConfirm.mockResolvedValue([row()]);
    service.confirmUnpaid.mockRejectedValue(failure(409, "These unpaid days are already confirmed."));
    show(<UnpaidLeavePage />);
    fireEvent.click(await screen.findByRole("button", { name: /Confirm unpaid days/ }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Confirm" }));
    expect(await screen.findByText("These unpaid days are already confirmed.")).toBeInTheDocument();
    expect(service.unpaidToConfirm).toHaveBeenCalledTimes(2);
  });

  it("filters by institution only when there are several", async () => {
    institutions("Main College", "Other College");
    service.unpaidToConfirm.mockResolvedValue([row()]);
    show(<UnpaidLeavePage />);
    fireEvent.change(await screen.findByLabelText("Institution"), { target: { value: "i-2" } });
    await waitFor(() => expect(service.unpaidToConfirm).toHaveBeenLastCalledWith("t-1", "i-2"));
  });

  it("offers a retry after an error and explains a missing right", async () => {
    service.unpaidToConfirm.mockRejectedValueOnce(failure(500, "Something went wrong.")).mockResolvedValueOnce([]);
    const { unmount } = show(<UnpaidLeavePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Nothing to confirm")).toBeInTheDocument();
    unmount();
    service.unpaidToConfirm.mockRejectedValue(failure(403, "You cannot see unpaid leave."));
    show(<UnpaidLeavePage />);
    await waitFor(() => expect(screen.queryByText("Waiting for confirmation")).not.toBeInTheDocument());
    expect(screen.queryByRole("button", { name: "Try again" })).not.toBeInTheDocument();
  });
});

describe("Approved leave", () => {
  const row = (over: Partial<ApprovedLeave> = {}): ApprovedLeave => ({
    leaveRequestId: "l-1", kind: "STAFF", personName: "Ravi Kumar", leaveTypeName: "Casual leave",
    startDate: "2026-12-07", endDate: "2026-12-08", unit: "FULL_DAY", days: 2, ...over,
  });

  it("needs a reason of 5 characters, then cancels and names the payroll to check", async () => {
    service.approvedByMe.mockResolvedValue([row()]);
    service.cancelApproved.mockResolvedValue({ payrollMonthsToCheck: ["December 2026"] });
    show(<ApprovedLeavePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Cancel leave of Ravi Kumar" }));
    let dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Reason for cancelling/), { target: { value: "no" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel leave" }));
    dialog = await screen.findByRole("dialog");
    expect(await within(dialog).findByText("Write a reason of 5 to 500 characters.")).toBeInTheDocument();
    expect(service.cancelApproved).not.toHaveBeenCalled();
    fireEvent.change(within(dialog).getByLabelText(/Reason for cancelling/), { target: { value: "Came to work instead" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel leave" }));
    await waitFor(() => expect(service.cancelApproved).toHaveBeenCalledWith("t-1", "l-1", "Came to work instead"));
    expect(await screen.findByText(/payroll for December 2026 was already prepared/)).toBeInTheDocument();
  });

  it("shows why a leave could not be cancelled, and students as students", async () => {
    service.approvedByMe.mockResolvedValue([row({ kind: "STUDENT", personName: "Bala", unit: "HALF_DAY" })]);
    service.cancelApproved.mockRejectedValue(failure(409, "The payroll of that month is already approved."));
    show(<ApprovedLeavePage />);
    expect(await screen.findByText("Student")).toBeInTheDocument();
    expect(screen.getByText("Half day")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel leave of Bala" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText(/attendance register/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Reason for cancelling/), { target: { value: "Came to school" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel leave" }));
    expect(await screen.findByText("The payroll of that month is already approved.")).toBeInTheDocument();
  });

  it("explains an empty list", async () => {
    service.approvedByMe.mockResolvedValue([]);
    show(<ApprovedLeavePage />);
    expect(await screen.findByText("No approved leave")).toBeInTheDocument();
  });
});

describe("Student leave list", () => {
  const row = (over: Partial<StudentLeaveRow> = {}): StudentLeaveRow => ({
    leaveRequestId: "l-1", studentName: "Asha", studentCode: "ST-1", sectionLabel: "BSc 1 A", institutionName: "Main College",
    fromDate: "2026-12-07", toDate: "2026-12-08", unit: "FULL_DAY", days: 2, status: "APPROVED",
    detailsVisible: false, reason: null, documentFileId: null, ...over,
  });
  const page = (items: StudentLeaveRow[], totalCount = items.length) => ({ items, totalCount, page: 1, pageSize: 25 });

  it("shows dates and status only, without reason or paper, when the server hides them", async () => {
    service.studentLeave.mockResolvedValue(page([row()]));
    show(<StudentLeaveListPage />);
    expect(await screen.findByText("Asha")).toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: "Reason" })).not.toBeInTheDocument();
    expect(screen.queryByRole("columnheader", { name: "Medical paper" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /medical paper/ })).not.toBeInTheDocument();
  });

  it("opens the paper for someone who may see it", async () => {
    service.studentLeave.mockResolvedValue(page([row({ detailsVisible: true, reason: "High fever", documentFileId: "f-1" })]));
    service.downloadPaper.mockResolvedValue(undefined);
    show(<StudentLeaveListPage />);
    expect(await screen.findByText("High fever")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Open the medical paper of Asha" }));
    await waitFor(() => expect(service.downloadPaper).toHaveBeenCalledWith("t-1", "f-1", "medical-paper-ST-1"));
  });

  it("filters, pages, and starts at page 1 again after a new filter", async () => {
    service.studentLeave.mockResolvedValue(page([row()], 60));
    show(<StudentLeaveListPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Next" }));
    await waitFor(() => expect(service.studentLeave).toHaveBeenLastCalledWith("t-1", expect.objectContaining({ page: 2 })));
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "PENDING" } });
    await waitFor(() => expect(service.studentLeave).toHaveBeenLastCalledWith("t-1", expect.objectContaining({ page: 1, status: "PENDING" })));
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "ash" } });
    await waitFor(() => expect(service.studentLeave).toHaveBeenLastCalledWith("t-1", expect.objectContaining({ search: "ash" })));
  });

  it("does not ask the server when the dates are the wrong way round", async () => {
    service.studentLeave.mockResolvedValue(page([]));
    show(<StudentLeaveListPage />);
    expect(await screen.findByText("No student leave yet")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-12-10" } });
    await waitFor(() => expect(service.studentLeave).toHaveBeenCalledTimes(2));
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2026-12-01" } });
    expect(await screen.findByText("This is before the From date.")).toBeInTheDocument();
    expect(service.studentLeave).toHaveBeenCalledTimes(2);
    fireEvent.click(screen.getByRole("button", { name: "Clear filters" }));
    expect(await screen.findByText("No student leave yet")).toBeInTheDocument();
  });

  it("offers a retry after an error", async () => {
    service.studentLeave.mockRejectedValueOnce(failure(500, "Something went wrong.")).mockResolvedValueOnce(page([row()]));
    show(<StudentLeaveListPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByText("Asha")).toBeInTheDocument();
  });
});
