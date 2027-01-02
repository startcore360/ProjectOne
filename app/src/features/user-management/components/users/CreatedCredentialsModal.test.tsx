import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { CreatedCredentialsModal } from "./CreatedCredentialsModal";

const user = { displayName: "Asha Rao", temporaryPassword: "shown-once" };

describe("CreatedCredentialsModal", () => {
  it("asks before the one-time password is lost", () => {
    const onClose = vi.fn();
    render(<CreatedCredentialsModal user={user} isOpen onClose={onClose} />);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByText("Have you copied this password?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Keep this open" }));
    expect(screen.queryByText("Have you copied this password?")).not.toBeInTheDocument();
    fireEvent.keyDown(document, { key: "Escape" });
    fireEvent.click(screen.getByRole("button", { name: "Close anyway" }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it("closes at once from the main button, or when there is no password", () => {
    const onClose = vi.fn();
    const { rerender } = render(<CreatedCredentialsModal user={user} isOpen onClose={onClose} />);
    fireEvent.click(screen.getByRole("button", { name: "I've copied it, close" }));
    rerender(<CreatedCredentialsModal user={{ displayName: "Asha Rao" }} isOpen onClose={onClose} />);
    fireEvent.keyDown(document, { key: "Escape" });
    expect(onClose).toHaveBeenCalledTimes(2);
  });
});
