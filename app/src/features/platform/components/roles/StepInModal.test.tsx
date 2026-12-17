import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { platformRoleService } from "../../api/platformRoleService";
import { StepInModal } from "./StepInModal";

vi.mock("../../api/platformRoleService", () => ({
  platformRoleService: { stepIn: vi.fn() },
}));

describe("StepInModal", () => {
  it("explains how to recover and who to contact when step-in fails", async () => {
    vi.mocked(platformRoleService.stepIn).mockRejectedValueOnce(new Error("network down"));
    render(
      <StepInModal
        actionCode="TENANT_READ"
        actionLabel="View institutions"
        onClose={vi.fn()}
        onDone={vi.fn()}
      />,
    );

    fireEvent.change(screen.getByRole("textbox", { name: /^Reason/ }), {
      target: { value: "Urgent support while the role holder is unavailable" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Step in" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("network down");
    expect(screen.getByRole("alert")).toHaveTextContent("Try again.");
    expect(screen.getByRole("alert")).toHaveTextContent("Check that your reason is clear");
    expect(screen.getByRole("alert")).toHaveTextContent("contact your platform administrator");
  });
});
