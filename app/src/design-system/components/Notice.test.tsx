import { render, screen } from "@testing-library/react";
import { describe, expect, it, afterEach } from "vitest";
import { Notice } from "./Notice";
import ToastHost from "./ToastHost";
import { toastRegistry } from "./toastRegistry";

afterEach(() => toastRegistry.clear());

describe("Notice placement", () => {
  it("sends a result message to the shared toast stack once, even when two screens show it", () => {
    render(
      <>
        <ToastHost />
        <Notice tone="danger">Could not save.</Notice>
        <Notice tone="danger">Could not save.</Notice>
      </>,
    );
    expect(screen.getAllByText("Could not save.")).toHaveLength(1);
    expect(screen.getByTestId("toast-host")).toBeInTheDocument();
  });

  it("keeps warning, info and inline notices in the page", () => {
    render(
      <>
        <ToastHost />
        <Notice tone="warning">Grade 2 has no bell schedule.</Notice>
        <Notice tone="danger" inline>Could not load.</Notice>
      </>,
    );
    expect(screen.queryByTestId("toast-host")).not.toBeInTheDocument();
    expect(screen.getByText("Could not load.").closest(".eds-notice")).not.toBeNull();
  });
});
