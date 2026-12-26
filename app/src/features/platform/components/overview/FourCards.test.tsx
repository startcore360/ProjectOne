import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import authReducer from "../../../../store/slices/authSlice";
import { PlatformOverviewView } from "./PlatformOverviewView";

// Stable functions, so screens that depend on can/canAny do not reload on every render.
const access = vi.hoisted(() => {
  const state = { role: "", allowed: true, can: () => state.allowed, canAny: () => state.allowed };
  return state;
});
vi.mock("../../platformAccess", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../platformAccess")>()),
  usePlatformAccess: () => ({ role: access.role, can: access.can, canAny: access.canAny }),
}));

// Every read answers with nothing: a new platform on an empty day.
vi.mock("../../../../services/axios", () => ({
  default: {
    get: vi.fn(async (url: string) => {
      if (url.includes("/platform/tenants")) return { data: { items: [] } };
      if (url.includes("/reports/")) return { data: { currency: "INR", metrics: {} } };
      if (url.includes("/backup-status")) return { data: { wiredToRealBackupSystem: false, tenants: [] } };
      if (url.includes("/usage-counts")) return { data: { metrics: [] } };
      if (url.includes("/pending-count")) return { data: { count: 0 } };
      return { data: [] };
    }),
  },
}));

const ROLES = ["PRODUCT_OWNER", "PLATFORM_ADMIN", "BILLING_MANAGER", "SUPPORT_MANAGER", "RELEASE_MANAGER", "DATA_PROTECTION_OFFICER"];

describe.each(ROLES)("%s dashboard", (role) => {
  beforeEach(() => { access.role = role; });

  it.each([["all figures allowed", true], ["all figures denied", false]])("shows exactly four cards with %s", async (_name, allowed) => {
    access.allowed = allowed as boolean;
    const store = configureStore({ reducer: { auth: authReducer } });
    const { container } = render(<Provider store={store}><MemoryRouter><PlatformOverviewView /></MemoryRouter></Provider>);
    await waitFor(() => {
      expect(container.querySelectorAll(".kpi")).toHaveLength(4);
      expect(container.querySelectorAll(".kpi__value")).toHaveLength(4);
    });
    expect(container).not.toHaveTextContent("Loading…");
  });
});
