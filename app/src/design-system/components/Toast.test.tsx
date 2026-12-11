import { act, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import Toast from "./Toast";
import ToastHost from "./ToastHost";
import Notice from "./Notice";
import { TOAST_DURATION, toast, toastRegistry } from "./toastRegistry";

describe("Toast & ToastHost popup functionality", () => {
  afterEach(() => {
    toastRegistry.clear();
    vi.clearAllMocks();
  });

  it("renders a Toast component with popup styling by default when alert is true", () => {
    render(<Toast variant="success" title="Success!" description="Operation completed" alert={true} />);

    const toastEl = screen.getByTestId("toast");
    expect(toastEl).toBeInTheDocument();
    expect(toastEl).toHaveClass("eds-toast--success");
    expect(toastEl).toHaveClass("eds-toast--popup");
    expect(screen.getByText("Success!")).toBeInTheDocument();
    expect(screen.getByText("Operation completed")).toBeInTheDocument();
  });

  it("ToastHost renders toasts at top-center by default", () => {
    render(<ToastHost />);

    act(() => {
      toast.success("Profile updated", "Saved successfully.");
    });

    const host = screen.getByTestId("toast-host");
    expect(host).toBeInTheDocument();
    expect(host).toHaveAttribute("data-position", "top");
    expect(screen.getByText("Profile updated")).toBeInTheDocument();
    expect(screen.getByText("Saved successfully.")).toBeInTheDocument();
  });

  it("ToastHost supports custom position prop", () => {
    render(<ToastHost position="bottom-center" />);

    act(() => {
      toast.error("Failed", "Network issue");
    });

    const host = screen.getByTestId("toast-host");
    expect(host).toBeInTheDocument();
    expect(host).toHaveAttribute("data-position", "bottom-center");
  });

  it("allows dismissing toasts via dismiss button", async () => {
    const user = userEvent.setup();
    const onDismiss = vi.fn();

    render(
      <Toast
        variant="info"
        title="Heads up"
        description="Check your inbox"
        alert={true}
        onDismiss={onDismiss}
      />
    );

    const dismissBtn = screen.getByRole("button", { name: /dismiss/i });
    await user.click(dismissBtn);

    // Wait for the exit animation timeout
    await new Promise((r) => setTimeout(r, 250));
    expect(onDismiss).toHaveBeenCalled();
  });

  it("Notice renders as a top popup when popup or asToast prop is true", async () => {
    const user = userEvent.setup();
    const onDismiss = vi.fn();

    const { rerender } = render(
      <Notice tone="success" popup={true} onDismiss={onDismiss}>
        Saved successfully!
      </Notice>
    );

    const popupToast = screen.getByTestId("toast");
    expect(popupToast).toBeInTheDocument();
    expect(popupToast).toHaveClass("eds-toast--popup");
    expect(screen.getByText("Saved successfully!")).toBeInTheDocument();

    const dismissBtn = screen.getByRole("button", { name: /dismiss/i });
    await user.click(dismissBtn);
    await new Promise((r) => setTimeout(r, 250));
    expect(onDismiss).toHaveBeenCalled();

    // Rerender as normal inline notice
    rerender(<Notice tone="info">Inline notice</Notice>);
    const inlineNotice = screen.getByRole("status");
    expect(inlineNotice).toHaveClass("eds-notice");
    expect(screen.getByText("Inline notice")).toBeInTheDocument();
  });

  it("renders all 5 Toast variants with literal token classes and no inline sizes or colours", () => {
    const variants = ["info", "success", "warning", "error", "neutral"] as const;
    for (const v of variants) {
      const { unmount } = render(<Toast variant={v} title={`${v} title`} description={`${v} description`} />);
      const toastEl = screen.getByTestId("toast");
      expect(toastEl).toHaveClass("eds-toast", `eds-toast--${v}`);
      expect(toastEl.getAttribute("style")).toBeNull();
      expect(screen.getByText(`${v} title`)).toHaveClass("eds-toast__title");
      expect(screen.getByText(`${v} description`)).toHaveClass("eds-toast__desc");
      unmount();
    }
  });

  it("announces errors assertively and everything else politely", () => {
    const { unmount } = render(<Toast variant="error" title="Could not save" />);
    expect(screen.getByRole("alert")).toHaveAttribute("aria-live", "assertive");
    unmount();
    render(<Toast variant="success" title="Saved" />);
    expect(screen.getByRole("status")).toHaveAttribute("aria-live", "polite");
  });

  it("gives every floating toast a close button, including errors", () => {
    render(<ToastHost />);
    act(() => {
      toast.error("Could not save", "Try again.");
    });
    expect(screen.getByRole("button", { name: /dismiss/i })).toBeInTheDocument();
  });

  it("success toasts leave after ~4s and error toasts stay for ~8s", () => {
    vi.useFakeTimers();
    try {
      render(<ToastHost />);
      act(() => {
        toast.success("Saved");
        toast.error("Could not delete");
      });
      act(() => vi.advanceTimersByTime(4300));
      expect(screen.queryByText("Saved")).not.toBeInTheDocument();
      expect(screen.getByText("Could not delete")).toBeInTheDocument();
      act(() => vi.advanceTimersByTime(4000));
      expect(screen.queryByText("Could not delete")).not.toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it("pauses auto-dismiss while the pointer is on the toast", () => {
    vi.useFakeTimers();
    try {
      render(<ToastHost />);
      act(() => {
        toast.success("Saved");
      });
      fireEvent.mouseEnter(screen.getByTestId("toast"));
      act(() => vi.advanceTimersByTime(6000));
      expect(screen.getByText("Saved")).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it("does not show the same message twice", () => {
    render(<ToastHost />);
    act(() => {
      toast.error("Could not save", "Network issue");
      toast.error("Could not save", "Network issue");
    });
    expect(screen.getAllByTestId("toast")).toHaveLength(1);
    expect(toastRegistry.get()).toHaveLength(1);
  });

  it("uses per-variant default durations in the registry", () => {
    toast.success("A");
    toast.error("B");
    const [a, b] = toastRegistry.get();
    expect(a.alertDuration).toBe(TOAST_DURATION.success);
    expect(b.alertDuration).toBe(TOAST_DURATION.error);
    expect(TOAST_DURATION.success).toBe(4000);
    expect(TOAST_DURATION.error).toBe(8000);
  });

  it("draws the host from position classes only", () => {
    render(<ToastHost position="bottom-right" />);
    act(() => {
      toast.info("Heads up");
    });
    const host = screen.getByTestId("toast-host");
    expect(host).toHaveClass("eds-toast-host", "eds-toast-host--bottom-right");
    expect(host.getAttribute("style")).toBeNull();
  });
});
