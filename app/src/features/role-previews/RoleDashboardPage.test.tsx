import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import RoleDashboardPage from "./RoleDashboardPage";
import { roleDashboardCatalog } from "./roleDashboardCatalog";

vi.mock("../dashboard/pages/DashboardPage", () => ({ StudentDashboard: () => null }));

describe("RoleDashboardPage preview cards", () => {
  it("shows four cards with no figures for every role except students", () => {
    for (const role of roleDashboardCatalog.filter((item) => item.family !== "student")) {
      const { unmount } = render(
        <MemoryRouter initialEntries={[`/role-preview/${role.code}`]}>
          <Routes><Route path="/role-preview/:roleCode" element={<RoleDashboardPage />} /></Routes>
        </MemoryRouter>,
      );
      const cards = screen.getAllByRole("article");
      expect(cards, role.code).toHaveLength(4);
      for (const card of cards) expect(card).toHaveTextContent("Preview only, no figures");
      unmount();
    }
  });
});
