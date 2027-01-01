import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import ReceiptsPage from "../pages/ReceiptsPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), actions: [] as string[], userType: "STAFF" }));

vi.mock("../../../services/axios", () => ({ default: { get: mocks.get } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (pick: (state: unknown) => unknown) => pick({
    auth: { user: { tenantId: "t1", userType: mocks.userType } },
    tenantPermissions: { current: { institutionId: "school-1", allowedActions: mocks.actions } },
  }),
}));

const row = { paymentId: "p1", receiptLabel: "R26/1", status: "ISSUED", amount: 500, financialYear: "2026", paidAt: "2027-03-31T10:00:00Z",
  paymentMethod: "CASH", studentName: "Asha Rao", studentCode: "S-1" };
const receipt = { receiptLabel: "R26/1", paymentId: "p1", studentName: "Asha Rao", institutionName: "First school", paidAt: row.paidAt,
  paymentMethod: "CASH", amount: 500, allocations: [{ installmentNumber: 1, dueDate: "2027-03-31", amount: 500 }] };
const listed = () => mocks.get.mock.calls.map(([url]) => String(url)).filter((url) => url.endsWith("fee-receipts"));

describe("ReceiptsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.userType = "STAFF";
    mocks.actions = ["RECEIPT_DOWNLOAD"];
    mocks.get.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith("/receipt") ? receipt
      : url.endsWith("/pdf") ? new Blob(["%PDF"]) : [row, { ...row, paymentId: "p0", receiptLabel: "R25/1", financialYear: "2025", status: "VOID" }] }));
  });

  it("staff with only the receipt right see the institution's receipts; a cancelled one cannot be opened", async () => {
    render(<ReceiptsPage />);
    expect(await screen.findByRole("button", { name: "Open receipt R26/1" })).toBeInTheDocument();
    expect(screen.getByText("Cancelled")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Open receipt R25/1" })).not.toBeInTheDocument();
    expect(listed()).toEqual(["/tenants/t1/fee-receipts"]);
  });

  it("searches by text and days, and refuses days in the wrong order", async () => {
    const user = userEvent.setup();
    render(<ReceiptsPage />);
    await screen.findByText("R26/1");
    await user.type(screen.getByLabelText("Student or receipt number"), " R26 ");
    await user.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() => expect(mocks.get).toHaveBeenLastCalledWith("/tenants/t1/fee-receipts", { params: { institutionId: "school-1", q: "R26" } }));
    const type = (label: string, value: string) => {
      fireEvent.change(screen.getByLabelText(label), { target: { value } });
      fireEvent.blur(screen.getByLabelText(label));
    };
    type("Paid from", "02/04/2027");
    type("Paid until", "01/04/2027");
    expect(await screen.findByText(/must be the same day/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Search" })).toBeDisabled();
  });

  it.each(["GUARDIAN", "STUDENT"])("a %s with the same right sees only their own receipts", async (userType) => {
    mocks.userType = userType;
    render(<ReceiptsPage />);
    await screen.findByText("R26/1");
    expect(listed()).toEqual(["/tenants/t1/me/fee-receipts"]);
    expect(screen.queryByLabelText("Student or receipt number")).not.toBeInTheDocument();
  });

  it("opens a receipt, prints it and saves the PDF", async () => {
    const user = userEvent.setup();
    const print = vi.fn();
    Object.defineProperty(window, "print", { configurable: true, value: print });
    const make = vi.fn(() => "blob:x");
    Object.assign(URL, { createObjectURL: make, revokeObjectURL: vi.fn() });
    let savedAs = "";
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) { savedAs = this.download; });
    render(<ReceiptsPage />);
    await user.click(await screen.findByRole("button", { name: "Open receipt R26/1" }));
    const dialog = screen.getByRole("dialog");
    expect(await within(dialog).findByText("First school")).toBeInTheDocument();
    await user.click(within(dialog).getByRole("button", { name: "Print receipt" }));
    expect(print).toHaveBeenCalledTimes(1);
    await user.click(within(dialog).getByRole("button", { name: "Save as PDF" }));
    await waitFor(() => expect(savedAs).toBe("receipt-R26-1.pdf"));
    expect(mocks.get).toHaveBeenLastCalledWith("/tenants/t1/payments/p1/receipt/pdf", { responseType: "blob" });

    mocks.get.mockRejectedValueOnce(new Error("no"));
    await user.click(within(dialog).getByRole("button", { name: "Save as PDF" }));
    expect(await within(dialog).findByText(/The PDF was not saved/)).toBeInTheDocument();
    click.mockRestore();
  });

  it("shows empty and failed lists", async () => {
    mocks.get.mockResolvedValue({ data: [] });
    const view = render(<ReceiptsPage />);
    expect(await screen.findByText(/No receipts yet/)).toBeInTheDocument();
    view.unmount();
    mocks.get.mockRejectedValue(new Error("x"));
    render(<ReceiptsPage />);
    expect(await screen.findByText("The receipts did not load")).toBeInTheDocument();
  });
});
