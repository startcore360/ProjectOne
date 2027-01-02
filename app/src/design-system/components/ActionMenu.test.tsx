import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { ActionMenu } from "./ActionMenu";

describe("ActionMenu", () => {
  const setup = () => {
    const first = vi.fn();
    const second = vi.fn();
    render(<div><ActionMenu label="More" items={[{ label: "Add from a file", onSelect: first }, { label: "Add manager", onSelect: second, disabled: true }]} /><p>elsewhere</p></div>);
    return { first, second };
  };

  it("is closed at first and opens its items from the button", () => {
    setup();
    expect(screen.queryByRole("menu")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /More/ }));
    expect(screen.getByRole("button", { name: /More/ })).toHaveAttribute("aria-expanded", "true");
    expect(screen.getAllByRole("menuitem")).toHaveLength(2);
  });

  it("runs the chosen item and closes; a disabled item does nothing", () => {
    const { first, second } = setup();
    fireEvent.click(screen.getByRole("button", { name: /More/ }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Add manager" }));
    expect(second).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("menuitem", { name: "Add from a file" }));
    expect(first).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("menu")).toBeNull();
  });

  it("closes on Escape and when you click elsewhere", () => {
    setup();
    fireEvent.click(screen.getByRole("button", { name: /More/ }));
    fireEvent.keyDown(screen.getByRole("menu"), { key: "Escape" });
    expect(screen.queryByRole("menu")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /More/ }));
    fireEvent.pointerDown(screen.getByText("elsewhere"));
    expect(screen.queryByRole("menu")).toBeNull();
  });

  it("shows nothing when there are no items", () => {
    const { container } = render(<ActionMenu label="More" items={[]} />);
    expect(container).toBeEmptyDOMElement();
  });
});
