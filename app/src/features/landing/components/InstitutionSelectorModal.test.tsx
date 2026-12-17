import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { InstitutionSelectorModal } from "./InstitutionSelectorModal";
import { landingApi } from "../api/landingApi";

vi.mock("../api/landingApi", () => ({ landingApi: { listPublicInstitutions: vi.fn() } }));

describe("InstitutionSelectorModal", () => {
  it("CI-003: opens manual code entry when a search finds no listed institution", async () => {
    vi.mocked(landingApi.listPublicInstitutions).mockResolvedValue([]);
    render(<InstitutionSelectorModal isOpen onClose={() => undefined} onNavigate={() => undefined} />);
    // A tenant not opted into the public directory never matches; the manual-code field used to stay
    // hidden behind a link, dead-ending the search. It should now appear on its own.
    fireEvent.change(await screen.findByLabelText("Search institution"), { target: { value: "Claude" } });
    expect(await screen.findByText(/No listed institution matching "Claude"/)).toBeInTheDocument();
    await waitFor(() => expect(screen.getByLabelText("Institution code")).toBeInTheDocument());
  });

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
