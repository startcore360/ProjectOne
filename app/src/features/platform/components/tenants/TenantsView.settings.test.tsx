import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import authReducer, { setUser } from "../../../../store/slices/authSlice";
import { TenantsView } from "./TenantsView";

vi.mock("../../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn(), patch: vi.fn() } }));
const http = api as unknown as Record<"get" | "post" | "patch", ReturnType<typeof vi.fn>>;

type Answer = () => Promise<unknown>;
let settings: Record<string, Answer[]>;

const tenantRow = (id: string, name: string) => ({
  tenantId: id, tenantName: name, tenantType: "STANDALONE_SCHOOL", planId: "p1", planName: "Standard",
  state: "ACTIVE", subdomain: id, rowVersion: 1,
});
const settingsOf = (domain: string, userLimit: number) => ({
  data: {
    timeZone: "Asia/Kolkata", dataRegion: "IN", analyticsOptOut: false, customDomain: domain, userLimit, storageLimitGb: 50,
    planUserLimit: 5000, planStorageLimitGb: 500, customDomainAllowed: true,
  },
});
const later = () => {
  let resolve!: (value: unknown) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<unknown>((done, fail) => { resolve = done; reject = fail; });
  return { promise, resolve, reject };
};

beforeEach(() => {
  vi.resetAllMocks();
  settings = {};
  http.get.mockImplementation((url: string) => {
    const match = /tenants\/([^/]+)\/settings$/.exec(url);
    if (match) return (settings[match[1]].length > 1 ? settings[match[1]].shift()! : settings[match[1]][0])();
    if (url.includes("/platform/tenants?")) {
      return Promise.resolve({ data: { items: [tenantRow("alpha", "Alpha School"), tenantRow("beta", "Beta School")], totalElements: 2, totalPages: 1, page: 0, size: 50 } });
    }
    return Promise.resolve({ data: [] });
  });
  http.patch.mockResolvedValue({ data: {} });
});

async function renderView() {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "plt-1", displayName: "Priya Nair", tenantId: null, userType: null, platformRole: "PRODUCT_OWNER",
    roleCode: null, roleName: null, photoUrl: null, mustChangePassword: false,
  }));
  render(<Provider store={store}><MemoryRouter><TenantsView /></MemoryRouter></Provider>);
  await screen.findByText("Alpha School");
}
async function openSettings(name: string) {
  const row = screen.getByText(name).closest("tr") as HTMLElement;
  const menu = Array.from(row.querySelectorAll("button")).find((button) => button.getAttribute("aria-haspopup") === "menu")!;
  fireEvent.click(menu);
  fireEvent.click(await screen.findByRole("menuitem", { name: "Settings" }));
  await screen.findByRole("heading", { name: `Tenant Settings: ${name}` });
}
const save = () => screen.getByRole("button", { name: /Save Settings/i });
const domain = () => screen.findByLabelText("Custom Domain");
const patchedUrls = () => http.patch.mock.calls.map((call) => call[0]);

describe("TenantsView settings: only the opened tenant's own settings can be saved", () => {
  it("saves nothing when the second tenant's settings fail to load, and can retry", async () => {
    settings = {
      alpha: [() => Promise.resolve(settingsOf("alpha.example", 700))],
      beta: [() => Promise.reject(new Error("down")), () => Promise.resolve(settingsOf("beta.example", 300))],
    };
    await renderView();
    await openSettings("Alpha School");
    expect(await domain()).toHaveValue("alpha.example");
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));

    await openSettings("Beta School");
    const retry = await screen.findByRole("button", { name: "Try again" });
    expect(screen.queryByDisplayValue("alpha.example")).not.toBeInTheDocument();
    expect(save()).toBeDisabled();
    fireEvent.click(save());
    expect(http.patch).not.toHaveBeenCalled();

    fireEvent.click(retry);
    expect(await domain()).toHaveValue("beta.example");
    fireEvent.click(save());
    await waitFor(() => expect(http.patch).toHaveBeenCalledTimes(1));
    expect(http.patch.mock.calls[0][0]).toBe("/platform/tenants/beta/settings");
    expect(http.patch.mock.calls[0][1]).toMatchObject({ customDomain: "beta.example", userLimit: 300 });
  });

  it.each([["no body", { data: null }], ["an empty body", { data: {} }]])("treats %s as not loaded", async (_label, answer) => {
    settings = { alpha: [() => Promise.resolve(answer)] };
    await renderView();
    await openSettings("Alpha School");
    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
    expect(save()).toBeDisabled();
  });

  it("ignores the first tenant's late answer", async () => {
    const slow = later();
    settings = { alpha: [() => slow.promise], beta: [() => Promise.resolve(settingsOf("beta.example", 300))] };
    await renderView();
    await openSettings("Alpha School");
    expect(save()).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await openSettings("Beta School");
    expect(await domain()).toHaveValue("beta.example");

    await act(async () => { slow.resolve(settingsOf("alpha.example", 700)); });
    expect(await domain()).toHaveValue("beta.example");
    fireEvent.click(save());
    await waitFor(() => expect(patchedUrls()).toEqual(["/platform/tenants/beta/settings"]));
    expect(http.patch.mock.calls[0][1]).toMatchObject({ customDomain: "beta.example", userLimit: 300 });
  });

  it("keeps the edits after a failed save, so the user can save again", async () => {
    settings = { alpha: [() => Promise.resolve(settingsOf("alpha.example", 700))] };
    http.patch.mockRejectedValueOnce({});
    await renderView();
    await openSettings("Alpha School");
    fireEvent.change(await domain(), { target: { value: "new.example" } });
    fireEvent.click(save());
    expect(await screen.findByText(/The settings could not be saved/)).toBeInTheDocument();
    expect(await domain()).toHaveValue("new.example");
    expect(save()).toBeEnabled();
    fireEvent.click(save());
    await waitFor(() => expect(screen.queryByRole("heading", { name: /Tenant Settings/ })).not.toBeInTheDocument());
    expect(http.patch.mock.calls[1][1]).toMatchObject({ customDomain: "new.example" });
  });

  it("does not close or mark another tenant's window when an earlier save finishes", async () => {
    const slowSave = later();
    settings = { alpha: [() => Promise.resolve(settingsOf("alpha.example", 700))], beta: [() => Promise.resolve(settingsOf("beta.example", 300))] };
    http.patch.mockReturnValueOnce(slowSave.promise);
    await renderView();
    await openSettings("Alpha School");
    await domain();
    fireEvent.click(save());
    fireEvent.keyDown(document, { key: "Escape" });
    await openSettings("Beta School");
    await domain();
    await act(async () => { slowSave.reject({}); });
    expect(screen.getByRole("heading", { name: "Tenant Settings: Beta School" })).toBeInTheDocument();
    expect(screen.queryByText(/could not be saved/)).not.toBeInTheDocument();
    expect(await domain()).toHaveValue("beta.example");
  });

  it("PL-03: a failed reactivation is explained inside the dialog", async () => {
    http.get.mockImplementation((url: string) => Promise.resolve(url.includes("/platform/tenants?")
      ? { data: { items: [{ ...tenantRow("alpha", "Alpha School"), state: "SUSPENDED" }], totalElements: 1, totalPages: 1, page: 0, size: 50 } }
      : { data: [] }));
    http.post.mockRejectedValue({ response: { data: { error: "Keycloak is not reachable." } } });
    await renderView();
    fireEvent.click(screen.getByRole("button", { name: "Reactivate" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.click(Array.from(dialog.querySelectorAll("button")).find((b) => b.textContent === "Reactivate")!);
    await waitFor(() => expect(screen.getByRole("dialog")).toHaveTextContent(/Keycloak is not reachable|could not be reactivated/));
  });
});
