import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { SupportManagerDashboard } from "./SupportManagerDashboard";
import { platformOpsService } from "../../api/platformOpsService";

const access = vi.hoisted(() => ({ can: vi.fn<(action: string) => boolean>(), canAny: vi.fn<(actions: string[]) => boolean>() }));
vi.mock("../../platformAccess", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../platformAccess")>()),
  usePlatformAccess: () => access,
}));
vi.mock("../../api/platformNotificationsApi", () => ({ platformNotificationsApi: { list: vi.fn(async () => []) } }));
vi.mock("../../api/platformOpsService", () => ({ platformOpsService: { listSupportTickets: vi.fn(), listActiveGrants: vi.fn() } }));

const ops = vi.mocked(platformOpsService);
const renderDashboard = () => render(<MemoryRouter><SupportManagerDashboard /></MemoryRouter>);
const labels = () => Array.from(document.querySelectorAll(".kpi__label"), (node) => node.textContent);
const ticket = (id: string, status: string, extra: Record<string, unknown> = {}) =>
  ({ supportTicketId: id, ticketNumber: `T-${id}`, subject: `Subject ${id}`, priority: "HIGH", status, createdAt: "2026-12-01T10:00:00Z", ...extra });

describe("SupportManagerDashboard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    access.can.mockReturnValue(true);
    access.canAny.mockReturnValue(true);
    ops.listSupportTickets.mockResolvedValue([ticket("1", "ESCALATED"), ticket("2", "NEW"), ticket("3", "CLOSED")] as never);
    ops.listActiveGrants.mockResolvedValue([{}] as never);
  });

  it("shows its four figures in order, with no made-up trend", async () => {
    const { container } = renderDashboard();
    expect(await screen.findByRole("link", { name: "Escalated tickets: 1. Open" })).toBeInTheDocument();
    expect(labels()).toEqual(["Escalated tickets", "Open tickets", "Unassigned tickets", "Active support access"]);
    expect(screen.getByRole("link", { name: "Open tickets: 2. Open" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open ticket: Subject 2" })).toHaveAttribute("href", "/platform/tickets/2");
    expect(container.querySelector(".kpi__sparkline-wrap")).toBeNull();
  });

  it("hides support access without the right to use it", async () => {
    access.can.mockImplementation((action) => action !== "SUPPORT_ACCESS_USE");
    renderDashboard();
    expect(await screen.findByRole("link", { name: "Open tickets: 2. Open" })).toBeInTheDocument();
    expect(screen.queryByText("Active support access")).not.toBeInTheDocument();
    expect(ops.listActiveGrants).not.toHaveBeenCalled();
  });

  it("keeps the ticket figures when the access list fails", async () => {
    ops.listActiveGrants.mockRejectedValue(new Error("down"));
    renderDashboard();
    expect(await screen.findByRole("button", { name: "Try again: Active support access" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Open tickets: 2. Open" })).toBeInTheDocument();
  });

  it("does not call an empty queue clear when tickets could not load", async () => {
    ops.listSupportTickets.mockRejectedValue(new Error("down"));
    renderDashboard();
    expect(await screen.findByText("Tickets could not load")).toBeInTheDocument();
    expect(screen.queryByText("Nothing escalated")).not.toBeInTheDocument();
  });
});
