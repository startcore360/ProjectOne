import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import authReducer from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { setUser } from "../../../store/slices/authSlice";
import { supportService } from "../api/supportService";
import TenantSupportPage from "./TenantSupportPage";

const session = vi.hoisted(() => ({ on: true }));
vi.mock("../api/supportService", () => ({ supportService: { listTickets: vi.fn(), listGrants: vi.fn() } }));
vi.mock("../../support/useSupportSession", () => ({
  useSupportSession: () => ({
    isSupportSession: session.on,
    tenantId: "tenant-1",
    session: null,
    endSupportSession: vi.fn(),
  }),
}));

afterEach(() => sessionStorage.clear());

describe("TenantSupportPage in a support session", () => {
  it("hides ticket creation, grant management and withdrawal controls", () => {
    const store = configureStore({ reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer } });

    render(
      <Provider store={store}>
        <TenantSupportPage />
      </Provider>,
    );

    expect(screen.getByText("Read-only access is active")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /submit ticket/i })).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /grant read-only access/i }),
    ).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /withdraw now/i })).not.toBeInTheDocument();
  });

  it("BC-6: a teacher can raise a ticket, and is not asked to give support access", async () => {
    session.on = false;
    vi.mocked(supportService.listTickets).mockResolvedValue({ data: [] } as never);
    const store = configureStore({ reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer } });
    store.dispatch(setUser({ id: "u1", displayName: "T", tenantId: "tenant-1", userType: "STAFF", platformRole: null,
      roleCode: "CLASS_TEACHER", roleName: "Class Teacher", photoUrl: null, mustChangePassword: false }));
    store.dispatch(setTenantPermissions({ tenantId: "tenant-1", userAccountId: "u1", activeRoleCode: "CLASS_TEACHER",
      activeRoleName: "Class Teacher", scopeType: "INSTITUTION", allowedActions: ["SUPPORT_TICKET_RAISE"] }));
    render(<Provider store={store}><TenantSupportPage /></Provider>);
    expect(await screen.findByRole("button", { name: /submit ticket/i })).toBeInTheDocument();
    await waitFor(() => expect(supportService.listTickets).toHaveBeenCalled());
    expect(supportService.listGrants).not.toHaveBeenCalled();
    expect(screen.queryByText("Grant temporary support access")).not.toBeInTheDocument();
    expect(screen.queryByText("Support access history")).not.toBeInTheDocument();
    session.on = true;
  });
});
