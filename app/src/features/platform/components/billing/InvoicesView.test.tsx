/** @vitest-environment jsdom */
import { MemoryRouter } from "react-router-dom";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { InvoicesView } from "./InvoicesView";
import { platformOpsService } from "../../api/platformOpsService";
import { platformTenantService } from "../../api/platformTenantService";
import { getLocalDateString, getLocalMonthStart } from "../../../../utils/dateUtils";
import { formatDisplay } from "../../../../design-system/components/dateTimeUtils";

vi.mock("../../platformAccess", () => ({
  usePlatformAccess: () => ({
    can: () => true,
    role: "PRODUCT_OWNER",
  }),
}));

vi.mock("../../api/platformOpsService", () => ({
  platformOpsService: {
    listInvoices: vi.fn(),
    createInvoice: vi.fn(),
    approveInvoice: vi.fn(),
    sendInvoice: vi.fn(),
    recordPayment: vi.fn(),
    flagOverdue: vi.fn(),
    applyDiscount: vi.fn(),
    listInvoiceLines: vi.fn(),
    addInvoiceLine: vi.fn(),
    removeInvoiceLine: vi.fn(),
    createBillingCycle: vi.fn(),
  },
}));

vi.mock("../../api/platformTenantService", () => ({
  platformTenantService: {
    getTenants: vi.fn(),
  },
}));

describe("InvoicesView", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const mockTenants = [
    { tenantId: "tenant-1", tenantName: "Springfield Academy", subdomain: "springfield" },
    { tenantId: "tenant-2", tenantName: "Shelbyville High", subdomain: "shelbyville" },
  ];

  it("initializes modal dates with local date helpers and shows error inside modal on create failure", async () => {
    const user = userEvent.setup();
    vi.mocked(platformOpsService.listInvoices).mockResolvedValueOnce([]);
    vi.mocked(platformTenantService.getTenants).mockResolvedValueOnce({
      data: { items: mockTenants, total: 2 },
    } as never);
    vi.mocked(platformOpsService.createInvoice).mockRejectedValueOnce(
      new Error("Overlapping billing cycle for tenant")
    );

    render(<MemoryRouter><InvoicesView /></MemoryRouter>);

    await waitFor(() => {
      expect(screen.getByRole("button", { name: "Create Invoice" })).toBeInTheDocument();
    });

    await user.click(screen.getByRole("button", { name: "Create Invoice" }));

    // Verify modal is open and has accessible SelectField for tenant
    expect(screen.getByRole("heading", { name: "Create Tenant Invoice" })).toBeInTheDocument();
    expect(screen.getByLabelText(/Tenant Institution/i)).toBeInTheDocument();

    const startInput = screen.getByLabelText(/Period Start/i) as HTMLInputElement;
    const endInput = screen.getByLabelText(/Period End/i) as HTMLInputElement;

    expect(startInput.value).toBe(formatDisplay("date", getLocalMonthStart()));
    expect(endInput.value).toBe(formatDisplay("date", getLocalDateString()));

    // PL-16: no institution is chosen for the person any more.
    fireEvent.change(screen.getByLabelText(/Tenant Institution/i), { target: { value: "tenant-1" } });
    await user.type(screen.getByLabelText(/Subtotal Amount/i), "50000");
    await user.click(screen.getByRole("button", { name: "Save Draft Invoice" }));

    // Verify in-modal error
    await waitFor(() => {
      expect(screen.getByText("Overlapping billing cycle for tenant")).toBeInTheDocument();
    });

    // Modal stays open and preserves input
    expect(screen.getByRole("heading", { name: "Create Tenant Invoice" })).toBeInTheDocument();
    expect(startInput.value).toBe(formatDisplay("date", getLocalMonthStart()));
  });
});

describe("InvoicesView risky actions", () => {
  beforeEach(() => vi.clearAllMocks());

  const invoice = {
    invoiceId: "inv-1", invoiceNumber: "INV-1", tenantId: "tenant-1", status: "APPROVED",
    periodStart: "2026-11-01", periodEnd: "2026-11-30", subtotalAmount: 100, discountAmount: 0,
    totalAmount: 100, currencyCode: "INR", overdue: false,
  };

  async function openRowMenu() {
    const user = userEvent.setup();
    vi.mocked(platformOpsService.listInvoices).mockResolvedValue([invoice] as never);
    vi.mocked(platformTenantService.getTenants).mockResolvedValue({
      data: { items: [{ tenantId: "tenant-1", tenantName: "Springfield Academy", subdomain: "springfield" }], total: 1 },
    } as never);
    render(<MemoryRouter><InvoicesView /></MemoryRouter>);
    await user.click(await screen.findByRole("button", { name: "Actions for invoice INV-1" }));
    return user;
  }

  it("PL-04: does not make up a payment reference", async () => {
    const user = await openRowMenu();
    await user.click(screen.getByRole("menuitem", { name: "Record payment" }));
    const reference = screen.getByLabelText(/Payment Reference/i) as HTMLInputElement;
    expect(reference.value).toBe("");
    fireEvent.change(reference, { target: { value: "   " } });
    await user.click(screen.getByRole("button", { name: "Confirm Payment" }));
    expect(platformOpsService.recordPayment).not.toHaveBeenCalled();
  });

  it("PL-15: asks before sending an invoice", async () => {
    const user = await openRowMenu();
    vi.mocked(platformOpsService.sendInvoice).mockResolvedValue({} as never);
    await user.click(screen.getByRole("menuitem", { name: "Send" }));
    expect(platformOpsService.sendInvoice).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Send invoice" }));
    expect(platformOpsService.sendInvoice).toHaveBeenCalledWith("inv-1");
  });
});
