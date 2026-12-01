import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { describe, expect, it, vi } from "vitest";
import { sessionsService } from "../../sessions/api/sessionsService";
import { ProfileDevicesTab } from "./ProfileDevicesTab";

vi.mock("../../sessions/api/sessionsService", () => ({
  sessionsService: { list: vi.fn() },
}));

describe("ProfileDevicesTab", () => {
  it("offers retry after a failed lookup and a refresh action when no devices are active", async () => {
    vi.mocked(sessionsService.list)
      .mockRejectedValueOnce(new Error("network down"))
      .mockResolvedValueOnce({ data: [] } as never);
    render(
      <MemoryRouter>
        <ProfileDevicesTab />
      </MemoryRouter>,
    );

    expect(await screen.findByRole("heading", { name: "Your devices could not be loaded" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));

    expect(await screen.findByRole("heading", { name: "No active devices" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Refresh devices" })).toBeInTheDocument();
    expect(screen.getByText(/contact EDU 360 support/)).toBeInTheDocument();
    expect(sessionsService.list).toHaveBeenCalledTimes(2);
  });
});
