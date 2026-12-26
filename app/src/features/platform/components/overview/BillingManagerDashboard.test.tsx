import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { BillingManagerDashboard } from "./BillingManagerDashboard";
import { platformOpsService } from "../../api/platformOpsService";
import { platformTenantService } from "../../api/platformTenantService";

const access = vi.hoisted(() => ({ can: vi.fn<(action: string) => boolean>(), canAny: vi.fn<(actions: string[]) => boolean>() }));
vi.mock("../../platformAccess", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../platformAccess")>()),
  usePlatformAccess: () => access,
}));
vi.mock("../../api/platformOpsService", () => ({
  platformOpsService: { listInvoices: vi.fn(), listOverdueInvoices: vi.fn(), getReport: vi.fn() },
}));
vi.mock("../../api/platformNotificationsApi", () => ({ platformNotificationsApi: { list: vi.fn(async () => []) } }));
vi.mock("../../api/platformTenantService", () => ({ platformTenantService: { getTenants: vi.fn() } }));

const ops = vi.mocked(platformOpsService);
const tenants = vi.mocked(platformTenantService);
const renderDashboard = () => render(<MemoryRouter><BillingManagerDashboard /></MemoryRouter>);
const labels = () => Array.from(document.querySelectorAll(".kpi__label"), (node) => node.textContent);
const invoice = (id: string, extra: Record<string, unknown> = {}) =>
  ({ invoiceId: id, tenantId: `t-${id}`, invoiceNumber: `INV-${id}`, totalAmount: 125000, currencyCode: "INR", status: "SENT", overdue: false, ...extra });

describe("BillingManagerDashboard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    access.can.mockReturnValue(true);
    access.canAny.mockReturnValue(true);
    ops.listInvoices.mockResolvedValue([]);
    ops.listOverdueInvoices.mockResolvedValue([]);
    ops.getReport.mockResolvedValue({ currency: "INR", metrics: { totalCollectionsThisMonth: 640400, renewalsDueIn60Days: 3 } } as never);
    tenants.getTenants.mockResolvedValue({ data: { items: [] } } as never);
  });

  it("shows overdue, due, revenue, renewals in that order, with no made-up trend", async () => {
    const { container } = renderDashboard();
    expect(await screen.findByText("₹6,40,400")).toBeInTheDocument();
    expect(labels()).toEqual(["Overdue invoices", "Invoices due", "Revenue this month", "Renewals due in 60 days"]);
    expect(container.querySelector(".kpi__sparkline-wrap")).toBeNull();
    expect(screen.queryByText(/telemetry|Phase I/i)).not.toBeInTheDocument();
  });

  it("lists overdue invoices with institution, amount and days late", async () => {
    const dueAt = new Date(Date.now() - 3 * 86_400_000).toLocaleDateString("en-CA");
    ops.listOverdueInvoices.mockResolvedValue([invoice("1", { dueAt })] as never);
    tenants.getTenants.mockResolvedValue({ data: { items: [{ tenantId: "t-1", tenantName: "Oakridge High" }] } } as never);
    renderDashboard();
    expect(await screen.findByText("Oakridge High")).toBeInTheDocument();
    expect(screen.getByText("₹1,25,000 · 3 days late · INV-1")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open invoice: Oakridge High" })).toHaveAttribute("href", "/platform/invoices/1");
  });

  it("keeps the other figures when one source fails, and retries it", async () => {
    ops.getReport.mockRejectedValueOnce(new Error("down"));
    renderDashboard();
    fireEvent.click(await screen.findByRole("button", { name: "Try again: Revenue this month" }));
    expect(await screen.findByText("Nothing past due")).toBeInTheDocument();
    expect(await screen.findByText("₹6,40,400")).toBeInTheDocument();
  });

  it("hides figures the role may not read and does not call for them", async () => {
    access.can.mockImplementation((action) => action !== "INVOICE_MANAGE");
    renderDashboard();
    expect(await screen.findByText("₹6,40,400")).toBeInTheDocument();
    expect(labels()).toEqual(["Revenue this month", "Renewals due in 60 days", "Unread notifications", "Notifications this week"]);
    expect(ops.listInvoices).not.toHaveBeenCalled();
    expect(ops.listOverdueInvoices).not.toHaveBeenCalled();
  });

  it("puts a figure that is not measured in one line, not a card", async () => {
    ops.getReport.mockResolvedValue({ currency: "INR", metrics: {} } as never);
    renderDashboard();
    await waitFor(() => expect(screen.getByText("Not measured yet: revenue this month · renewals.")).toBeInTheDocument());
    expect(labels()).toEqual(["Overdue invoices", "Invoices due", "Invoices paid", "Draft invoices"]);
  });
});
