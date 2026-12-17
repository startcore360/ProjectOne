import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearInstitutionsCache } from "../../../hooks";
import { institutionService } from "../api/institutionService";

const mocks = vi.hoisted(() => ({ active: "" }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "tenant-1" } } }),
}));
vi.mock("../hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => mocks.active }));
vi.mock("../api/institutionService", () => ({ institutionService: { listInstitutions: vi.fn() } }));

import LeavePolicyEntryPage from "./LeavePolicyEntryPage";

function renderEntry() {
  return render(
    <MemoryRouter initialEntries={["/admin/setup/leave-policy"]}>
      <Routes>
        <Route path="/admin/setup/leave-policy" element={<LeavePolicyEntryPage />} />
        <Route path="/admin/institutions/:id/leave-policy" element={<p>Policy page opened</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("LeavePolicyEntryPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache();
    mocks.active = "";
  });

  it("opens the policy page for the admin's own institution", () => {
    mocks.active = "inst-1";
    renderEntry();
    expect(screen.getByText("Policy page opened")).toBeInTheDocument();
  });

  it("opens the only institution of the tenant when the admin has none chosen", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: [{ institutionId: "inst-9", institutionName: "SSPM" }],
    } as never);
    renderEntry();
    expect(await screen.findByText("Policy page opened")).toBeInTheDocument();
  });

  it("asks which institution when there are several", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: [
        { institutionId: "a", institutionName: "North School", institutionCode: "N" },
        { institutionId: "b", institutionName: "South School", institutionCode: "S" },
      ],
    } as never);
    renderEntry();
    expect(await screen.findByText(/Choose the institution whose leave rules/)).toBeInTheDocument();
    expect(screen.queryByText("Policy page opened")).not.toBeInTheDocument();
  });
});
