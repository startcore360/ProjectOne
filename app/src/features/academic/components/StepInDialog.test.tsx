import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { StepInDialog } from "./StepInDialog";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));

const post = api.post as ReturnType<typeof vi.fn>;

function renderDialog(onSteppedIn = vi.fn(), onClose = vi.fn()) {
  render(
    <StepInDialog
      isOpen
      tenantId="tenant-1"
      actionCode="ATTENDANCE_MARK"
      workLabel="marking attendance"
      onClose={onClose}
      onSteppedIn={onSteppedIn}
    />,
  );
  return { onSteppedIn, onClose };
}

describe("StepInDialog", () => {
  beforeEach(() => post.mockReset());

  it("keeps the button disabled until a real reason is written", () => {
    renderDialog();
    const button = screen.getByRole("button", { name: "Step in and continue" });
    expect(button).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/why are you stepping in/i), {
      target: { value: "abc" },
    });
    expect(button).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/why are you stepping in/i), {
      target: { value: "Teacher is absent" },
    });
    expect(button).toBeEnabled();
  });

  it("records the step-in for the action with the reason, then tells the page to continue", async () => {
    post.mockResolvedValue({ data: { expiresAt: "2026-12-02T12:00:00Z" } });
    const { onSteppedIn } = renderDialog();
    fireEvent.change(screen.getByLabelText(/why are you stepping in/i), {
      target: { value: "  Teacher is absent  " },
    });
    fireEvent.click(screen.getByRole("button", { name: "Step in and continue" }));
    await waitFor(() => expect(onSteppedIn).toHaveBeenCalled());
    expect(post).toHaveBeenCalledWith("/tenants/tenant-1/handovers/step-ins", {
      actionCode: "ATTENDANCE_MARK",
      reason: "Teacher is absent",
    });
  });
});
