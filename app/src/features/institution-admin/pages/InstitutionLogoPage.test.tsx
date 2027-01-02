import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Provider } from "react-redux";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import InstitutionLogoPage from "./InstitutionLogoPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), del: vi.fn(), reload: vi.fn() }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post, delete: mocks.del } }));
vi.mock("../../branding/useTenantBranding", () => ({ reloadBranding: mocks.reload }));

function open(role = "SCHOOL_ADMIN", hasLogo = false) {
  mocks.get.mockImplementation((url: string) =>
    Promise.resolve({ data: url.endsWith("/logo") ? new Blob(["x"]) : { hasLogo } }));
  const store = configureStore({ reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer } });
  store.dispatch(setUser({ id: "u", displayName: "A", tenantId: "t1", userType: "STAFF", platformRole: null,
    roleCode: role, roleName: role, photoUrl: null, mustChangePassword: false }));
  store.dispatch(setTenantPermissions({ tenantId: "t1", userAccountId: "u", activeRoleCode: role, activeRoleName: role,
    allowedActions: ["ID_CARD_TEMPLATE_MANAGE"] }));
  return render(<Provider store={store}><InstitutionLogoPage /></Provider>);
}

const input = () => document.getElementById("institution-logo") as HTMLInputElement;

describe("InstitutionLogoPage (TPA-28)", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    URL.createObjectURL = vi.fn(() => "blob:logo");
    URL.revokeObjectURL = vi.fn();
    mocks.post.mockResolvedValue({});
    mocks.del.mockResolvedValue({});
  });

  it("lets the School Admin add a logo and refreshes the menu", async () => {
    open();
    expect(await screen.findByText("Your school has no logo yet.")).toBeInTheDocument();
    fireEvent.change(input(), { target: { files: [new File(["png"], "l.png", { type: "image/png" })] } });
    await waitFor(() => expect(mocks.post).toHaveBeenCalledWith("/tenants/t1/branding/logo", expect.any(FormData)));
    await waitFor(() => expect(mocks.reload).toHaveBeenCalledWith("t1"));
  });

  it("refuses a file that is not a picture", async () => {
    open();
    await screen.findByText("Your school has no logo yet.");
    fireEvent.change(input(), { target: { files: [new File(["x"], "l.pdf", { type: "application/pdf" })] } });
    expect(await screen.findByText("Use a PNG or JPG picture.")).toBeInTheDocument();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("removes the logo only after the question is answered", async () => {
    open("COLLEGE_ADMIN", true);
    expect(await screen.findByRole("heading", { name: "College logo" })).toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "Remove" }));
    expect(mocks.del).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("button", { name: "Remove logo" }));
    await waitFor(() => expect(mocks.del).toHaveBeenCalledWith("/tenants/t1/branding/logo"));
  });

  it("is closed for other roles that may design ID cards", () => {
    open("SCHOOL_PRINCIPAL");
    expect(screen.getByText("Only the Admin can change the logo")).toBeInTheDocument();
    expect(mocks.get).not.toHaveBeenCalled();
  });
});
