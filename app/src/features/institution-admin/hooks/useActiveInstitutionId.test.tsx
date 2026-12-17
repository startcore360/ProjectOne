import type { ReactNode } from "react";
import { renderHook, waitFor } from "@testing-library/react";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import { afterEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import { institutionService } from "../api/institutionService";
import { useActiveInstitutionId } from "./useActiveInstitutionId";

function wrapperFor(tenantId: string, roleInstitutionId: string | null) {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Owner",
      tenantId,
      userType: "STAFF",
      platformRole: null,
      roleCode: "SCHOOL_ADMIN",
      roleName: "School Admin",
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  store.dispatch(
    setTenantPermissions({
      tenantId,
      userAccountId: "u1",
      activeRoleCode: "SCHOOL_ADMIN",
      activeRoleName: "School Admin",
      scopeType: roleInstitutionId ? "INSTITUTION" : "TENANT",
      institutionId: roleInstitutionId,
      allowedActions: [],
    }),
  );
  return ({ children }: { children: ReactNode }) => <Provider store={store}>{children}</Provider>;
}

const listed = (items: Array<{ institutionId: string }>) =>
  ({ items, total: items.length }) as unknown as Awaited<
    ReturnType<typeof institutionService.listInstitutions>
  >;

describe("useActiveInstitutionId", () => {
  afterEach(() => vi.restoreAllMocks());

  it("uses the institution on the role and never asks the server", () => {
    const spy = vi.spyOn(institutionService, "listInstitutions");
    const { result } = renderHook(() => useActiveInstitutionId(), {
      wrapper: wrapperFor("t-role", "inst-role"),
    });
    expect(result.current).toBe("inst-role");
    expect(spy).not.toHaveBeenCalled();
  });

  it("falls back to the tenant's only institution for a tenant-wide owner (standalone school or college)", async () => {
    vi.spyOn(institutionService, "listInstitutions").mockResolvedValue(
      listed([{ institutionId: "inst-only" }]),
    );
    const { result } = renderHook(() => useActiveInstitutionId(), {
      wrapper: wrapperFor("t-owner", null),
    });
    await waitFor(() => expect(result.current).toBe("inst-only"));
  });

  it("stays empty for a university group with several institutions, so the page keeps asking which one", async () => {
    const spy = vi
      .spyOn(institutionService, "listInstitutions")
      .mockResolvedValue(listed([{ institutionId: "a" }, { institutionId: "b" }]));
    const { result } = renderHook(() => useActiveInstitutionId(), {
      wrapper: wrapperFor("t-univ", null),
    });
    await waitFor(() => expect(spy).toHaveBeenCalled());
    expect(result.current).toBe("");
  });

  it("stays empty and does not crash when the institution list cannot be loaded", async () => {
    const spy = vi
      .spyOn(institutionService, "listInstitutions")
      .mockRejectedValue(new Error("down"));
    const { result } = renderHook(() => useActiveInstitutionId(), {
      wrapper: wrapperFor("t-fail", null),
    });
    await waitFor(() => expect(spy).toHaveBeenCalled());
    expect(result.current).toBe("");
  });
});
