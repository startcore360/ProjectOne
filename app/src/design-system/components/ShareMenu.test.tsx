import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import ShareMenu from "./ShareMenu";

describe("ShareMenu", () => {
  it("renders trigger button and opens destination menu with tokenized styles", () => {
    render(<ShareMenu text="https://example.com/share" label="Share document" />);

    const trigger = screen.getByRole("button", { name: /share document/i });
    expect(trigger).toBeInTheDocument();

    fireEvent.click(trigger);

    const menu = screen.getByRole("menu", { name: /share document destinations/i });
    expect(menu).toBeInTheDocument();
    expect(menu.parentElement).toBe(document.body);
    expect(menu).toHaveStyle({ position: "fixed" });
    expect(trigger).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByRole("menuitem", { name: /copy to clipboard/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /whatsapp/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /telegram/i })).toBeInTheDocument();
    expect(screen.getByRole("menuitem", { name: /email/i })).toBeInTheDocument();
  });

  it("moves focus through menu items with arrow keys and Home/End", () => {
    render(<ShareMenu text="https://example.com/share" label="Share document" />);
    fireEvent.click(screen.getByRole("button", { name: /share document/i }));

    const items = screen.getAllByRole("menuitem");
    expect(items[0]).toHaveFocus();

    fireEvent.keyDown(screen.getByRole("menu"), { key: "ArrowDown" });
    expect(items[1]).toHaveFocus();
    fireEvent.keyDown(screen.getByRole("menu"), { key: "End" });
    expect(items[items.length - 1]).toHaveFocus();
    fireEvent.keyDown(screen.getByRole("menu"), { key: "ArrowDown" });
    expect(items[0]).toHaveFocus();
    fireEvent.keyDown(screen.getByRole("menu"), { key: "Home" });
    expect(items[0]).toHaveFocus();
  });

  it("closes with Escape and restores focus to the trigger", () => {
    render(<ShareMenu text="https://example.com/share" label="Share document" />);
    const trigger = screen.getByRole("button", { name: /share document/i });
    fireEvent.click(trigger);
    expect(screen.getByRole("menu")).toBeInTheDocument();

    fireEvent.keyDown(document, { key: "Escape" });

    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
    expect(trigger).toHaveAttribute("aria-expanded", "false");
  });

  it("closes when the user clicks outside the trigger and menu", () => {
    render(
      <div>
        <ShareMenu text="https://example.com/share" label="Share document" />
        <button type="button">Outside</button>
      </div>,
    );
    fireEvent.click(screen.getByRole("button", { name: /share document/i }));
    expect(screen.getByRole("menu")).toBeInTheDocument();
    fireEvent.mouseDown(screen.getByRole("button", { name: "Outside" }));
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
  });
});
