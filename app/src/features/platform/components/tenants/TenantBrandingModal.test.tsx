import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import { TenantBrandingModal } from "./TenantBrandingModal";

vi.mock("../../../../services/axios", () => ({
  default: { get: vi.fn(), put: vi.fn() },
}));

describe("TenantBrandingModal", () => {
  beforeEach(() => vi.clearAllMocks());
  it("offers a retry when branding cannot load and recovers to the form", async () => {
    vi.mocked(api.get)
      .mockRejectedValueOnce(new Error("network down"))
      .mockResolvedValueOnce({
        data: {
          hasLogo: false,
          logoVersion: null,
          primary: null,
          accent: null,
          colorsAllowed: false,
        },
      } as never);

    render(
      <TenantBrandingModal
        isOpen
        tenantId="tenant-1"
        tenantName="Northbridge School"
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    );

    expect(await screen.findByRole("heading", { name: "Branding details could not be loaded" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(await screen.findByLabelText("Primary colour")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Choose logo" })).toBeInTheDocument();
    expect((document.getElementById("branding-logo") as HTMLInputElement).accept).toBe("image/png,image/svg+xml");
    expect(api.get).toHaveBeenCalledTimes(2);
  });

  it("explains the next step and support contact when saving branding fails", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({
      data: {
        hasLogo: false,
        logoVersion: null,
        primary: null,
        accent: null,
        colorsAllowed: false,
      },
    } as never);
    vi.mocked(api.put).mockRejectedValueOnce(new Error("network down"));

    render(
      <TenantBrandingModal
        isOpen
        tenantId="tenant-1"
        tenantName="Northbridge School"
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    );

    await screen.findByLabelText("Primary colour");
    fireEvent.click(screen.getByRole("button", { name: "Save branding" }));

    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("network down");
    expect(alert).toHaveTextContent("Review your logo and colour settings");
    expect(alert).toHaveTextContent("contact your platform administrator");
  });

});
