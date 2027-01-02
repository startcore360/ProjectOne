import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import MultiSelectField from "./MultiSelectField";

const options = ["Asha", "Ravi", "Divya", "Imran"].map((name) => ({ value: name, label: name }));

function Harness({ start = [] as string[], max }: { start?: string[]; max?: number }) {
  const [selected, setSelected] = useState(start);
  return <MultiSelectField id="t" label="Teachers" options={options} selected={selected} onChange={setSelected} max={max} />;
}

describe("MultiSelectField with a limit", () => {
  it("closes the list once the limit is reached", () => {
    render(<Harness start={["Asha", "Ravi"]} max={3} />);
    fireEvent.focus(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("option", { name: "Divya" }));
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(screen.getByText("3 of 3 chosen, the most allowed.")).toBeInTheDocument();
  });

  it("turns red and says only 3 allowed when trying to add more", () => {
    render(<Harness start={["Asha", "Ravi", "Divya"]} max={3} />);
    fireEvent.click(screen.getByRole("combobox"));
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent("Only 3 allowed. Remove one to add another.");
    expect(screen.getByRole("combobox")).toHaveAttribute("aria-invalid", "true");
  });

  it("clears the red message after a chip is removed", () => {
    render(<Harness start={["Asha", "Ravi", "Divya"]} max={3} />);
    fireEvent.click(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("button", { name: "Remove Divya" }));
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("Select all stops at the limit", () => {
    render(<Harness max={3} />);
    fireEvent.focus(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("button", { name: "Select all" }));
    expect(screen.getAllByRole("button", { name: /^Remove / })).toHaveLength(3);
  });

  it("the arrow closes an open list", () => {
    const { container } = render(<Harness />);
    fireEvent.focus(screen.getByRole("combobox"));
    expect(screen.getByRole("listbox")).toBeInTheDocument();
    fireEvent.click(container.querySelector(".eds-multiselect__toggle")!);
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
  });

  it("a keyboard pick that reaches the limit closes the list", () => {
    render(<Harness start={["Asha", "Ravi"]} max={3} />);
    const box = screen.getByRole("combobox");
    fireEvent.focus(box);
    fireEvent.keyDown(box, { key: "End" });
    fireEvent.keyDown(box, { key: "Enter" });
    expect(screen.getAllByRole("button", { name: /^Remove / })).toHaveLength(3);
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(screen.getByText("3 of 3 chosen, the most allowed.")).toBeInTheDocument();
  });
});

describe("MultiSelectField list and keyboard", () => {
  it("keeps chosen options in the list, ticked, and unticks them from the list", () => {
    render(<Harness start={["Ravi"]} />);
    fireEvent.focus(screen.getByRole("combobox"));
    const ravi = screen.getByRole("option", { name: "Ravi" });
    expect(ravi).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("option", { name: "Asha" })).toHaveAttribute("aria-selected", "false");
    fireEvent.click(ravi);
    expect(screen.getByRole("listbox")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Ravi" })).toHaveAttribute("aria-selected", "false");
    expect(screen.queryByRole("button", { name: "Remove Ravi" })).not.toBeInTheDocument();
  });

  it("stays open after ticking, and every option can be ticked", () => {
    render(<Harness />);
    fireEvent.focus(screen.getByRole("combobox"));
    for (const name of ["Asha", "Ravi", "Divya", "Imran"]) fireEvent.click(screen.getByRole("option", { name }));
    expect(screen.getByRole("listbox")).toBeInTheDocument();
    expect(screen.getAllByRole("option").every((o) => o.getAttribute("aria-selected") === "true")).toBe(true);
    expect(screen.getByText("4 chosen")).toBeInTheDocument();
  });

  it("moves with the arrow keys (wrapping), Home and End, and toggles with Enter and Space", () => {
    render(<Harness />);
    const box = screen.getByRole("combobox");
    fireEvent.focus(box);
    const active = () => document.getElementById(box.getAttribute("aria-activedescendant") ?? "")?.textContent;
    fireEvent.keyDown(box, { key: "ArrowDown" });
    expect(active()).toBe("Asha");
    fireEvent.keyDown(box, { key: "ArrowUp" });
    expect(active()).toBe("Imran");
    fireEvent.keyDown(box, { key: "ArrowDown" });
    expect(active()).toBe("Asha");
    fireEvent.keyDown(box, { key: "End" });
    expect(active()).toBe("Imran");
    fireEvent.keyDown(box, { key: "Home" });
    expect(active()).toBe("Asha");
    fireEvent.keyDown(box, { key: "Enter" });
    expect(screen.getByRole("option", { name: "Asha" })).toHaveAttribute("aria-selected", "true");
    fireEvent.keyDown(box, { key: " " });
    expect(screen.getByRole("option", { name: "Asha" })).toHaveAttribute("aria-selected", "false");
    fireEvent.keyDown(box, { key: "Escape" });
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(box).not.toHaveAttribute("aria-activedescendant");
  });

  it("typing filters and Enter ticks the first match; Tab closes the list", () => {
    render(<Harness />);
    const box = screen.getByRole("combobox");
    fireEvent.focus(box);
    fireEvent.change(box, { target: { value: "iv" } });
    expect(screen.getAllByRole("option").map((o) => o.textContent)).toEqual(["Divya"]);
    fireEvent.keyDown(box, { key: "Enter" });
    expect(screen.getByRole("button", { name: "Remove Divya" })).toBeInTheDocument();
    fireEvent.keyDown(box, { key: "Tab" });
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
  });

  it("Backspace in an empty field removes the last chip", () => {
    render(<Harness start={["Asha", "Ravi"]} />);
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Backspace" });
    expect(screen.queryByRole("button", { name: "Remove Ravi" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Remove Asha" })).toBeInTheDocument();
  });

  it("Select all and Clear all", () => {
    render(<Harness />);
    fireEvent.focus(screen.getByRole("combobox"));
    fireEvent.click(screen.getByRole("button", { name: "Select all" }));
    expect(screen.getByText("4 chosen")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Select all" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Clear all" }));
    expect(screen.getByText("0 chosen")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Clear all" })).toBeDisabled();
  });

  it("shows 3 chips and '+N more' at rest, and every chip while in use", () => {
    render(
      <>
        <Harness start={["Asha", "Ravi", "Divya", "Imran"]} />
        <button type="button">Elsewhere</button>
      </>,
    );
    expect(screen.getAllByRole("button", { name: /^Remove / })).toHaveLength(3);
    expect(screen.getByText("and 1 more selected")).toBeInTheDocument();
    const box = screen.getByRole("combobox");
    fireEvent.focus(box);
    expect(screen.getAllByRole("button", { name: /^Remove / })).toHaveLength(4);
    expect(screen.queryByText("and 1 more selected")).not.toBeInTheDocument();
    fireEvent.blur(box, { relatedTarget: screen.getByRole("button", { name: "Elsewhere" }) });
    expect(screen.getAllByRole("button", { name: /^Remove / })).toHaveLength(3);
    expect(screen.getByText("and 1 more selected")).toBeInTheDocument();
  });
});
