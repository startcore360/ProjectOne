import { describe, expect, it, vi, beforeEach } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { StaffOnboardingChecklistPanel } from "./StaffOnboardingChecklistPanel";
import { staffService } from "../../api/staffService";

vi.mock("../../api/staffService", () => ({
  staffService: { getOnboardingChecklist: vi.fn(), updateOnboardingChecklistItem: vi.fn() },
}));
const item = {
  itemId: "item-1",
  itemCode: "ID_PROOF",
  label: "Identity proof",
  owner: "ADMIN" as const,
  dueDate: null,
  status: "PENDING" as const,
  waivedReason: null,
  completedBy: null,
  completedAt: null,
  displayStatus: "PENDING",
};

describe("StaffOnboardingChecklistPanel", () => {
  beforeEach(() => vi.clearAllMocks());
  it("shows an empty state when the institution has no checklist items", async () => {
    vi.mocked(staffService.getOnboardingChecklist).mockResolvedValue([]);
    render(
      <StaffOnboardingChecklistPanel
        tenantId="tenant"
        institutionId="institution"
        staffId="staff"
      />,
    );
    expect(await screen.findByText(/No checklist items are configured/)).toBeInTheDocument();
  });
  it("updates an item and shows success feedback", async () => {
    vi.mocked(staffService.getOnboardingChecklist).mockResolvedValue([item]);
    vi.mocked(staffService.updateOnboardingChecklistItem).mockResolvedValue({
      ...item,
      status: "DONE",
      displayStatus: "DONE",
    });
    render(
      <StaffOnboardingChecklistPanel
        tenantId="tenant"
        institutionId="institution"
        staffId="staff"
      />,
    );
    fireEvent.click(await screen.findByRole("button", { name: "Done" }));
    expect(await screen.findByText(/The onboarding checklist was updated/)).toBeInTheDocument();
  });
});
