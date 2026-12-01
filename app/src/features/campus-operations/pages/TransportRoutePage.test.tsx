import { beforeEach, describe, it, expect, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import TransportRoutePage from "./TransportRoutePage";

const mockState = vi.hoisted(() => ({
  auth: { user: { tenantId: "tenant-1" } },
  tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["DRIVER_ROUTE_VIEW"] as string[] } },
}));
const apiMocks = vi.hoisted(() => ({
  routes: vi.fn().mockResolvedValue([]),
  routeStops: vi.fn().mockResolvedValue([]),
  allocations: vi.fn().mockResolvedValue([]),
  routeManifest: vi.fn().mockResolvedValue([]),
}));
vi.mock("../../../store/hooks", () => ({ useAppSelector: (fn: (state: typeof mockState) => unknown) => fn(mockState) }));
vi.mock("../api/campusOperationsApi", () => ({ campusOperationsApi: apiMocks }));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "inst-1" }));
vi.mock("../../user-management/api/userManagementService", () => ({
  userManagementService: { listUsers: vi.fn().mockResolvedValue({ data: { users: [] } }) },
}));

describe("TransportRoutePage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockState.tenantPermissions.current.allowedActions = ["DRIVER_ROUTE_VIEW"];
    apiMocks.routes.mockResolvedValue([]);
    apiMocks.routeStops.mockResolvedValue([]);
    apiMocks.allocations.mockResolvedValue([]);
    apiMocks.routeManifest.mockResolvedValue([]);
  });

  it("loads institution routes and shows the empty state", async () => {
    render(<TransportRoutePage />);
    expect(screen.getByText("Transport Tracking")).toBeInTheDocument();
    expect(await screen.findByText("No transport routes are configured for this institution. Add a route and its stops if you manage transport, or contact your Admin to confirm the transport setup.")).toBeInTheDocument();
  });

  it("prints a route-only manifest in stop order with student pickup/drop details and staff contact", async () => {
    mockState.tenantPermissions.current.allowedActions = ["TRANSPORT_MANAGE"];
    apiMocks.routes.mockResolvedValue([{
      id: "route-1", route_name: "North Route", vehicle_number: "KA-01", driver_name: "Route Driver",
      driver_phone: null, total_capacity: 20, allocated_seats: 1, transport_fee_code: null, active: true,
    }]);
    apiMocks.routeManifest.mockResolvedValue([
      { stop_id: "stop-2", stop_order: 1, stop_name: "Library Gate", pickup_time: "08:20", drop_time: "15:20",
        passenger_user_id: "student-1", student_name: "Aarav", pickup_stop_id: "stop-1", drop_stop_id: "stop-2",
        parent_phone: "+919900000001", driver_name: "Route Driver", vehicle_number: "KA-01" },
      { stop_id: "stop-1", stop_order: 0, stop_name: "Main Gate", pickup_time: "08:00", drop_time: "15:40",
        passenger_user_id: "student-1", student_name: "Aarav", pickup_stop_id: "stop-1", drop_stop_id: "stop-2",
        parent_phone: "+919900000001", driver_name: "Route Driver", vehicle_number: "KA-01" },
    ]);
    render(<TransportRoutePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Driver manifest" }));
    await waitFor(() => expect(apiMocks.routeManifest).toHaveBeenCalledWith("tenant-1", "inst-1", "route-1"));
    const printSheet = document.querySelector("#driver-manifest-print");
    expect(printSheet).toBeInTheDocument();
    expect(printSheet?.textContent).toContain("Aarav");
    expect(printSheet?.textContent).toContain("Main Gate");
    expect(printSheet?.textContent).toContain("Library Gate");
    expect(printSheet?.textContent).toContain("Pickup");
    expect(printSheet?.textContent).toContain("Drop");
    expect(printSheet?.textContent).toContain("+919900000001");
    const text = printSheet?.textContent ?? "";
    expect(text.indexOf("Main Gate")).toBeLessThan(text.indexOf("Library Gate"));
  });
});
