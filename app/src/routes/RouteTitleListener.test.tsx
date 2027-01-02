import { describe, it, expect, beforeEach, afterEach } from "vitest";
import { render } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { RouteTitleListener } from "./RouteTitleListener";
import { getTitleForPath } from "./routeTitles";
import { personalNavigation, platformNavigation, tenantNavigation } from "../layout/navigationConfig";

describe("RouteTitleListener & getTitleForPath", () => {
  let originalTitle: string;

  beforeEach(() => {
    originalTitle = document.title;
  });

  afterEach(() => {
    document.title = originalTitle;
  });

  it("returns correct titles for platform routes", () => {
    expect(getTitleForPath("/platform/tenants")).toBe("Tenants — EDU 360");
    expect(getTitleForPath("/platform/reports")).toBe("Platform reports — EDU 360");
    expect(getTitleForPath("/platform/plans")).toBe("Plans & billing — EDU 360");
    expect(getTitleForPath("/platform/invoices")).toBe("Invoices — EDU 360");
  });

  it("gives the platform detail pages and the combined screens their own titles", () => {
    expect(getTitleForPath("/platform/tenants/abc-123")).toBe("Tenant Details — EDU 360");
    expect(getTitleForPath("/platform/invoices/abc-123")).toBe("Invoice Details — EDU 360");
    expect(getTitleForPath("/platform/tickets/abc-123")).toBe("Ticket Details — EDU 360");
    expect(getTitleForPath("/platform/users/abc-123")).toBe("Platform User Details — EDU 360");
    expect(getTitleForPath("/calendar")).toBe("Calendar — EDU 360");
    expect(getTitleForPath("/governance")).toBe("Governance — EDU 360");
  });

  it("returns correct titles for dashboard and common routes", () => {
    expect(getTitleForPath("/dashboard")).toBe("Overview — EDU 360");
    expect(getTitleForPath("/profile")).toBe("Profile — EDU 360");
    expect(getTitleForPath("/sessions")).toBe("My sessions — EDU 360");
    expect(getTitleForPath("/login")).toBe("Sign In — EDU 360");
  });

  it("names every page in a menu the same as the menu does (N23)", () => {
    for (const item of [...platformNavigation, ...tenantNavigation("workspace"), ...personalNavigation]) {
      if (item.to.includes("?") || item.to === "/platform") continue;
      expect(getTitleForPath(item.to)).toBe(`${item.label} — EDU 360`);
    }
  });

  it("falls back to EDU 360 for unknown routes", () => {
    expect(getTitleForPath("/unknown-route")).toBe("EDU 360");
  });

  it("updates document.title when rendered inside a router", () => {
    render(
      <MemoryRouter initialEntries={["/platform/tenants"]}>
        <RouteTitleListener />
      </MemoryRouter>
    );

    expect(document.title).toBe("Tenants — EDU 360");
  });
});
