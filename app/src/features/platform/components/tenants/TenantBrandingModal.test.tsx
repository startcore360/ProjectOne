import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import api from "../../../../services/axios";
import { TenantBrandingModal } from "./TenantBrandingModal";

vi.mock("../../../../services/axios", () => ({
  default: { get: vi.fn(), put: vi.fn() },
}));

describe("TenantBrandingModal", () => {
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
});
