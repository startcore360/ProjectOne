import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { InstitutionSelectorModal } from "./InstitutionSelectorModal";
import { landingApi } from "../api/landingApi";

vi.mock("../api/landingApi", () => ({ landingApi: { listPublicInstitutions: vi.fn() } }));

describe("InstitutionSelectorModal", () => {
  it("keeps the Platform Console as a small corner link that still opens the platform login", async () => {
    vi.mocked(landingApi.listPublicInstitutions).mockResolvedValue([]);
    const onNavigate = vi.fn();
    render(<InstitutionSelectorModal isOpen onClose={() => undefined} onNavigate={onNavigate} />);

    // The popup is about finding a school; the platform entry is no longer a large card.
    expect(screen.queryByText(/For Product Owners, Platform Admins/)).not.toBeInTheDocument();
    const link = await screen.findByRole("button", { name: "Platform console" });
    expect(link).toHaveAttribute("title", "For EDU 360 Product Owners, Platform Admins and support teams");

    fireEvent.click(link);
    expect(onNavigate).toHaveBeenCalledTimes(1);
    expect(onNavigate.mock.calls[0][0]).toContain("platform");
  });
});
