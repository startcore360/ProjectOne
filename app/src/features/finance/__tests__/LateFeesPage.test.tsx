import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearInstitutionsCache } from "../../../hooks";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { institutionService } from "../../institution-admin/api/institutionService";
import { lateFeeService, type LateFeeItem, type LateFeeRule, type LateFeeWaiver } from "../api/lateFeeService";
import LateFeesPage from "../pages/LateFeesPage";

vi.mock("../../institution-admin/api/institutionService", () => ({ institutionService: { listInstitutions: vi.fn() } }));
vi.mock("../api/lateFeeService", () => ({
  lateFeeService: { rules: vi.fn(), addRule: vi.fn(), stopRule: vi.fn(), fines: vi.fn(), waivers: vi.fn(), askWaiver: vi.fn() },
}));

const service = vi.mocked(lateFeeService);
const failure = (status: number, data: object) => ({ isAxiosError: true, response: { status, data } });
const ACCOUNTANT = ["LATE_FEE_RULES_SET", "LATE_FEE_WAIVER_REQUEST"];

function show(tab: string, allowedActions: string[] = ACCOUNTANT) {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: () => ({ current: { institutionId: "i-1", allowedActions } }) },
  });
  store.dispatch(setUser({
    id: "u-1", displayName: "Asha", tenantId: "t-1", userType: "STAFF", platformRole: null,
    roleCode: "SCHOOL_ACCOUNTANT", roleName: "Accountant", photoUrl: null, mustChangePassword: false,
  }));
  return render(<Provider store={store}><MemoryRouter initialEntries={[`/finance/late-fees?tab=${tab}`]}><LateFeesPage /></MemoryRouter></Provider>);
}

const fine = (over: Partial<LateFeeItem> = {}): LateFeeItem => ({
  studentInstallmentId: "si-1", studentName: "Ravi Kumar", studentCode: "S-7", installmentNumber: 2, dueDate: "2027-01-10",
  waivedAmount: 0, fineAmount: 30, outstandingAmount: 1030, waitingAmount: null, ...over,
});
const rule = (over: Partial<LateFeeRule> = {}): LateFeeRule => ({
  id: "r-1", calculationMode: "FLAT_DAILY", graceDays: 0, amountOrPercent: 10, capAmount: 500, effectiveFrom: "2027-01-01",
  status: "ACTIVE", retiredOn: null, phase: "CURRENT", appliesUntil: null, ...over,
});

beforeEach(() => {
  vi.clearAllMocks();
  clearInstitutionsCache();
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({
    items: [{ institutionId: "i-1", institutionName: "Main School", institutionType: "SCHOOL" }],
  } as never);
});

describe("Late fees list", () => {
  it("asks to waive with a reason and reads the list again", async () => {
    service.fines.mockResolvedValueOnce([fine()]).mockResolvedValue([fine({ waitingAmount: 30 })]);
    service.askWaiver.mockResolvedValue({ approvalChain: "the Principal" });
    show("fines");
    fireEvent.click(await screen.findByRole("button", { name: "Ask to waive the late fee of Ravi Kumar, instalment 2" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText(/new days can still add a late fee/)).toBeInTheDocument();
    expect(within(dialog).getByRole("button", { name: "Send for approval" })).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: " Hospital stay " } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));
    await waitFor(() => expect(service.askWaiver).toHaveBeenCalledWith("t-1", "si-1", "Hospital stay"));
    expect(await screen.findByText("Waiting for approval")).toBeInTheDocument();
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("keeps the dialog open with the server's message when it is refused", async () => {
    service.fines.mockResolvedValue([fine()]);
    service.askWaiver.mockRejectedValue(failure(422, { error: "A waiver request for this late fee is already waiting for approval." }));
    show("fines");
    fireEvent.click(await screen.findByRole("button", { name: /Ask to waive/ }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Hospital" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));
    expect(await within(dialog).findByText(/already waiting for approval/)).toBeInTheDocument();
  });

  it("is read only without the right, and shows a fine that grew while the request waits", async () => {
    service.fines.mockResolvedValue([fine({ fineAmount: 40, waitingAmount: 30 }), fine({ studentInstallmentId: "si-2", studentName: "Mala", fineAmount: 0, waivedAmount: 20 }),
      fine({ studentInstallmentId: "si-3", studentName: "Tara" })]);
    show("fines", ["LEDGER_VIEW"]);
    expect(await screen.findByText("₹30.00 of it was asked")).toBeInTheDocument();
    expect(screen.getByText("Waived")).toBeInTheDocument();
    expect(screen.getByText("Charged")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Ask to waive/ })).not.toBeInTheDocument();
  });

  it("shows empty, error and no access", async () => {
    service.fines.mockResolvedValueOnce([]);
    const first = show("fines");
    expect(await screen.findByText("No late fees")).toBeInTheDocument();
    first.unmount();
    service.fines.mockRejectedValueOnce(failure(500, {}));
    const second = show("fines");
    expect(await screen.findByText("The list could not be loaded")).toBeInTheDocument();
    second.unmount();
    service.fines.mockRejectedValueOnce(failure(403, { error: "No access" }));
    show("fines");
    await waitFor(() => expect(screen.queryByLabelText("Find a student")).not.toBeInTheDocument());
  });
});

describe("Waiver requests", () => {
  it("shows the status and the reason of a rejection", async () => {
    const row: LateFeeWaiver = { id: "w-1", studentName: "Ravi Kumar", studentCode: "S-7", installmentNumber: 2, dueDate: "2027-01-10", reason: "Hospital",
      status: "REJECTED", requestedAt: "2027-01-12T05:00:00Z", amount: 30, finedUntil: "2027-01-12", decisionRemark: "No proof" };
    service.waivers.mockResolvedValue([row, { ...row, id: "w-2", status: "CANCELLED", decisionRemark: null }]);
    show("waivers");
    expect(await screen.findByText("No proof")).toBeInTheDocument();
    expect(screen.getByText("Rejected")).toBeInTheDocument();
    expect(screen.getByText("Withdrawn")).toBeInTheDocument();
  });
});

describe("Late fee rules", () => {
  it("saves a new rule after showing a worked example", async () => {
    service.rules.mockResolvedValue({ today: "2027-01-05", items: [] });
    service.addRule.mockResolvedValue(undefined);
    show("rules");
    fireEvent.click(await screen.findByRole("button", { name: "Add a rule" }));
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("button", { name: "Save rule" })).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Amount a day/), { target: { value: "10" } });
    expect(within(dialog).getByText("Example: 10 days late = 10 × ₹10.00 = ₹100.00.")).toBeInTheDocument();
    expect(within(dialog).getByText(/Without a maximum/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Maximum/), { target: { value: "500" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save rule" }));
    await waitFor(() => expect(service.addRule).toHaveBeenCalledWith("t-1", {
      institutionId: "i-1", calculationMode: "FLAT_DAILY", graceDays: 0, amountOrPercent: 10, capAmount: 500, effectiveFrom: "2027-01-05",
    }));
    await waitFor(() => expect(service.rules).toHaveBeenCalledTimes(2));
  });

  it("shows a refused start date under its field", async () => {
    service.rules.mockResolvedValue({ today: "2027-01-05", items: [] });
    service.addRule.mockRejectedValue(failure(422, { error: "x", fieldErrors: { effectiveFrom: "The start date cannot be in the past." } }));
    show("rules");
    fireEvent.click(await screen.findByRole("button", { name: "Add a rule" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByLabelText(/No late fee/));
    expect(within(dialog).queryByLabelText(/Amount a day/)).not.toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Save rule" }));
    expect(await within(dialog).findByText(/cannot be in the past/)).toBeInTheDocument();
  });

  it("stops a rule after a question; past and stopped rules stay in the list", async () => {
    service.rules.mockResolvedValue({ today: "2027-02-05", items: [rule({ effectiveFrom: "2027-02-01" }),
      rule({ id: "r-0", phase: "PAST", appliesUntil: "2027-01-31" }), rule({ id: "r-x", phase: "STOPPED", status: "RETIRED", retiredOn: "2026-12-20" })] });
    service.stopRule.mockResolvedValue(undefined);
    show("rules");
    expect(await screen.findByText("Replaced")).toBeInTheDocument();
    const buttons = screen.getAllByRole("button", { name: /^Stop the rule from/ });
    expect(buttons).toHaveLength(2);
    fireEvent.click(buttons[0]);
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Stop rule" }));
    await waitFor(() => expect(service.stopRule).toHaveBeenCalledWith("t-1", "r-1"));
  });

  it("is read only without the right", async () => {
    service.rules.mockResolvedValue({ today: "2027-01-05", items: [rule()] });
    show("rules", ["LEDGER_VIEW"]);
    expect(await screen.findByText(/In use now/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Add a rule|Stop/ })).not.toBeInTheDocument();
  });
});
