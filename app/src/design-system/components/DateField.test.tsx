import { describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { useState } from "react";
import DateField from "./DateField";
import DateTimeField from "./DateTimeField";
import TextField from "./TextField";

function Controlled({ initial = "", ...props }: { initial?: string; min?: string; max?: string; required?: boolean }) {
  const [value, setValue] = useState(initial);
  return (
    <>
      <DateField id="d" label="Effective date" value={value} onChange={(e) => setValue(e.target.value)} {...props} />
      <output data-testid="stored">{value}</output>
    </>
  );
}

describe("design-system DateField", () => {
  it("shows the stored ISO date as DD-MM-YYYY and forwards typed changes as ISO", () => {
    const onChange = vi.fn();
    render(<DateField id="effective-date" label="Effective date" value="2026-11-11" onChange={onChange} />);
    const input = screen.getByLabelText("Effective date");
    expect(input).toHaveValue("11-11-2026");
    fireEvent.change(input, { target: { value: "12-11-2026" } });
    expect(onChange.mock.calls[0][0].target.value).toBe("2026-11-12");
  });

  it("still accepts an ISO date typed or pasted", () => {
    render(<Controlled />);
    fireEvent.change(screen.getByLabelText("Effective date"), { target: { value: "2026-03-04" } });
    expect(screen.getByTestId("stored")).toHaveTextContent("2026-03-04");
  });

  it("stores nothing for an incomplete or impossible date", () => {
    render(<Controlled initial="2026-03-04" />);
    fireEvent.change(screen.getByLabelText("Effective date"), { target: { value: "31-02-2026" } });
    expect(screen.getByTestId("stored")).toHaveTextContent("");
  });

  it("opens our own calendar, picks a day and closes", () => {
    render(<Controlled initial="2026-12-05" />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    expect(screen.getByRole("dialog", { name: "Choose date" })).toBeInTheDocument();
    expect(screen.getByText("December 2026")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("gridcell", { name: "9 December 2026" }));
    expect(screen.getByTestId("stored")).toHaveTextContent("2026-12-09");
    expect(screen.queryByRole("dialog", { name: "Choose date" })).not.toBeInTheDocument();
  });

  it("opens the calendar when the date text itself is clicked (QA S5)", () => {
    render(<Controlled initial="2026-12-05" />);
    fireEvent.click(screen.getByRole("textbox"));
    expect(screen.getByRole("dialog", { name: "Choose date" })).toBeInTheDocument();
  });

  it("disables days outside min and max", () => {
    render(<Controlled initial="2026-12-05" min="2026-12-02" max="2026-12-20" />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    expect(screen.getByRole("gridcell", { name: "1 December 2026" })).toBeDisabled();
    expect(screen.getByRole("gridcell", { name: "21 December 2026" })).toBeDisabled();
    expect(screen.getByRole("gridcell", { name: "10 December 2026" })).toBeEnabled();
  });

  it("moves between months and years", () => {
    render(<Controlled initial="2026-12-05" />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    fireEvent.click(screen.getByRole("button", { name: "Next month" }));
    expect(screen.getByText("January 2027")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Choose month and year" }));
    fireEvent.click(screen.getByRole("button", { name: "Choose year" }));
    fireEvent.click(screen.getByRole("button", { name: "2024" }));
    fireEvent.click(screen.getByRole("button", { name: "Mar" }));
    expect(screen.getByText("March 2024")).toBeInTheDocument();
  });

  it("clears the date unless it is required, and closes on Escape", () => {
    const { unmount } = render(<Controlled initial="2026-12-05" />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    fireEvent.click(screen.getByRole("button", { name: "Clear" }));
    expect(screen.getByTestId("stored")).toHaveTextContent("");
    unmount();
    render(<Controlled initial="2026-12-05" required />);
    fireEvent.click(screen.getByRole("button", { name: "Choose date" }));
    expect(screen.queryByRole("button", { name: "Clear" })).not.toBeInTheDocument();
    fireEvent.keyDown(screen.getByRole("dialog", { name: "Choose date" }), { key: "Escape" });
    expect(screen.queryByRole("dialog", { name: "Choose date" })).not.toBeInTheDocument();
  });
});

describe("design-system time and date-time boxes", () => {
  it("picks a time from the hour and minute lists", () => {
    function Time() {
      const [v, setV] = useState("");
      return (
        <>
          <TextField id="t" label="Starts at" type="time" value={v} onChange={(e) => setV(e.target.value)} />
          <output data-testid="stored">{v}</output>
        </>
      );
    }
    render(<Time />);
    fireEvent.click(screen.getByRole("button", { name: "Choose time" }));
    fireEvent.click(within(screen.getByRole("listbox", { name: "Hour" })).getByRole("option", { name: "14" }));
    fireEvent.click(within(screen.getByRole("listbox", { name: "Minute" })).getByRole("option", { name: "30" }));
    expect(screen.getByTestId("stored")).toHaveTextContent("14:30");
  });

  it("types a date and time together", () => {
    const onChange = vi.fn();
    render(<DateTimeField id="dt" label="Scheduled at" onChange={onChange} />);
    fireEvent.change(screen.getByLabelText("Scheduled at"), { target: { value: "05-12-2026 09:30" } });
    expect(onChange.mock.calls[0][0].target.value).toBe("2026-12-05T09:30");
  });
});
