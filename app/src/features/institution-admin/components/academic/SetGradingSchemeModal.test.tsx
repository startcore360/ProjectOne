import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { SetGradingSchemeModal } from "./SetGradingSchemeModal";
import { gradeBandProblem } from "./gradeBands";

const row = (label: string, lowerPercent: string, pass = true) => ({ label, lowerPercent, gradePoints: "1", pass });

describe("SetGradingSchemeModal (retest 22 Dec: grade bands)", () => {
  it("sends the default school grades with the scheme", async () => {
    const onSubmit = vi.fn().mockResolvedValue(undefined);
    render(<SetGradingSchemeModal isOpen onClose={vi.fn()} onSubmit={onSubmit} saving={false} />);

    fireEvent.click(screen.getByRole("button", { name: "Save scheme" }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalled());
    const bands = onSubmit.mock.calls[0][2];
    expect(bands).toHaveLength(8);
    expect(bands[0]).toEqual({ label: "A1", lowerPercent: 91, gradePoints: 10, pass: true });
    expect(bands[7]).toEqual({ label: "E", lowerPercent: 0, gradePoints: 0, pass: false });
  });

  it("refuses grades that leave a mark without a grade", async () => {
    const onSubmit = vi.fn();
    render(<SetGradingSchemeModal isOpen onClose={vi.fn()} onSubmit={onSubmit} saving={false} />);

    fireEvent.change(screen.getByLabelText("Starts at, row 8"), { target: { value: "10" } });
    fireEvent.click(screen.getByRole("button", { name: "Save scheme" }));

    expect(await screen.findByText("One grade must start at 0%, so every mark gets a grade.")).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("checks the bands the same way the server does", () => {
    expect(gradeBandProblem([row("A", "50"), row("F", "0", false)])).toBe("");
    expect(gradeBandProblem([row("A", "50"), row("a", "0")])).toMatch(/used twice/);
    expect(gradeBandProblem([row("A", "0"), row("B", "0")])).toMatch(/start at 0%/);
    expect(gradeBandProblem([row("A", "0", false)])).toMatch(/Tick Pass/);
    expect(gradeBandProblem([row("A", "0"), row("F", "60", false)])).toMatch(/Fail grades must be the lowest/);
  });
});
