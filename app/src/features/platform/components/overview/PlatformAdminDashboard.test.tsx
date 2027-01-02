import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { PlatformAdminDashboard } from "./PlatformAdminDashboard";
import { platformTenantService } from "../../api/platformTenantService";
import { platformOpsService } from "../../api/platformOpsService";

const access = vi.hoisted(() => ({
  can: vi.fn<(action: string) => boolean>(),
  canAny: vi.fn<(actions: string[]) => boolean>(),
}));

vi.mock("../../platformAccess", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../platformAccess")>()),
  usePlatformAccess: () => access,
}));
vi.mock("../../api/platformTenantService", () => ({
  platformTenantService: {
    getTenants: vi.fn(),
    getProvisioning: vi.fn(),
  },
}));
vi.mock("../../api/platformOpsService", () => ({
  platformOpsService: {
    getPlatformBackupStatus: vi.fn(),
    listSupportTickets: vi.fn(),
  },
}));

const tenants = vi.mocked(platformTenantService);
const ops = vi.mocked(platformOpsService);

const renderDashboard = () => render(<MemoryRouter><PlatformAdminDashboard /></MemoryRouter>);
const labels = () => Array.from(document.querySelectorAll(".kpi__label"), (node) => node.textContent);
const figure = (label: string, value: number) => screen.findByRole("link", { name: `${label}: ${value}. Open` });

function resolveAllEmpty() {
  tenants.getTenants.mockResolvedValue({
    data: { items: [], page: 0, size: 200, totalElements: 0, totalPages: 0 },
  } as never);
  tenants.getProvisioning.mockResolvedValue({ data: { overallStatus: "FAILED" } } as never);
  ops.listSupportTickets.mockResolvedValue([] as never);
  ops.getPlatformBackupStatus.mockResolvedValue({ tenants: [{ tenantId: "tenant-1", stale: false }] } as never);
}

describe("PlatformAdminDashboard tile states", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    access.can.mockReturnValue(true);
    access.canAny.mockReturnValue(true);
    resolveAllEmpty();
  });

  it("shows its four figures in order, with no made-up trend or filler labels", async () => {
    const { container } = renderDashboard();
    expect(await figure("Backup alerts", 0)).toBeInTheDocument();
    expect(labels()).toEqual(["Tenants pending activation", "Failed setups", "Open tickets", "Backup alerts"]);
    expect(screen.getByText("Not measured yet: failed background jobs.")).toBeInTheDocument();
    expect(screen.getByText("Nothing urgent right now")).toBeInTheDocument();
    expect(container.querySelector(".kpi__sparkline-wrap")).toBeNull();
    expect(screen.queryByText(/telemetry/i)).not.toBeInTheDocument();
  });

  it("loads the tenant list once and counts only setups that failed", async () => {
    tenants.getTenants.mockResolvedValue({
      data: { items: [
        { tenantId: "trial-1", tenantName: "Trial School", state: "TRIAL" },
        { tenantId: "created-1", tenantName: "Broken School", state: "CREATED" },
        { tenantId: "created-2", tenantName: "New School", state: "CREATED" },
      ] },
    } as never);
    tenants.getProvisioning.mockImplementation(async (id) => ({ data: { overallStatus: id === "created-1" ? "FAILED" : "IN_PROGRESS" } }) as never);

    renderDashboard();

    expect(await figure("Failed setups", 1)).toBeInTheDocument();
    expect(await figure("Tenants pending activation", 1)).toBeInTheDocument();
    expect(tenants.getTenants).toHaveBeenCalledTimes(1);
    expect(screen.getByText("1 institution setup failed")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Retry setup: Broken School: setup failed" })).toHaveAttribute("href", "/platform/tenants/created-1");
    expect(screen.getByRole("link", { name: "Open: Trial School: waiting for activation" })).toBeInTheDocument();
  });

  it("shows an error for a failed source without hiding other figures", async () => {
    ops.listSupportTickets.mockRejectedValue(new Error("ticket service unavailable"));
    renderDashboard();
    expect(await screen.findByRole("button", { name: "Try again: Open tickets" })).toBeInTheDocument();
    expect(await figure("Failed setups", 0)).toBeInTheDocument();
    expect(screen.queryByText("Nothing urgent right now")).not.toBeInTheDocument();
  });

  it("hides figures the role may not read", async () => {
    access.can.mockImplementation((action) => action !== "BACKUP_STATUS_VIEW" && action !== "SUPPORT_TICKET_MANAGE");
    renderDashboard();
    expect(await figure("Failed setups", 0)).toBeInTheDocument();
    expect(labels()).toEqual(["Tenants pending activation", "Failed setups", "Active institutions", "All institutions"]);
    expect(ops.listSupportTickets).not.toHaveBeenCalled();
    expect(ops.getPlatformBackupStatus).not.toHaveBeenCalled();
  });

  it("says backups are not measured without the server-computed stale flag", async () => {
    ops.getPlatformBackupStatus.mockResolvedValue({ tenants: [{ tenantId: "tenant-1" }] } as never);
    renderDashboard();
    expect(await screen.findByText("Not measured yet: failed background jobs · backups.")).toBeInTheDocument();
    expect(screen.queryByText("Backup alerts")).not.toBeInTheDocument();
    expect(labels()).toHaveLength(4);
  });
});
