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
});
