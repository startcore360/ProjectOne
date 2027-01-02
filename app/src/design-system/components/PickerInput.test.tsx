import { useState } from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import PickerInput from "./PickerInput";

function Field({ start = "2026-12-25" }: { start?: string }) {
  const [value, setValue] = useState(start);
  return <PickerInput kind="date" id="d" aria-label="Exam date" value={value} onChange={(e) => setValue(e.target.value)} />;
}

describe("PickerInput calendar with the cursor in the field (Exams log, 25 Dec)", () => {
  it("moves to the month of a date typed while it is open, and keeps the cursor in the field", () => {
    render(<Field />);
    const input = screen.getByRole("textbox", { name: "Exam date" });
    fireEvent.click(input);
    expect(screen.getByRole("button", { name: "Choose month and year" })).toHaveTextContent(/December 2026/);
    input.focus();
    fireEvent.change(input, { target: { value: "05-01-2027" } });
    expect(screen.getByRole("button", { name: "Choose month and year" })).toHaveTextContent(/January 2027/);
    expect(input).toHaveFocus();
  });

  it("closes on Escape from the field without passing Escape to the window around it", () => {
    const outer = vi.fn();
    render(<div onKeyDown={outer}><Field /></div>);
    const input = screen.getByRole("textbox", { name: "Exam date" });
    fireEvent.click(input);
    fireEvent.keyDown(input, { key: "Escape" });
    expect(input).toHaveAttribute("aria-expanded", "false");
    expect(outer).not.toHaveBeenCalled();
    fireEvent.keyDown(input, { key: "Escape" });
    expect(outer).toHaveBeenCalledTimes(1);
  });
});
