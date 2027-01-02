import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { SetupChecklist } from "./SetupChecklist";

describe("SetupChecklist", () => {
  const steps = [
    { id: "a", title: "Academic year", description: "The year.", status: "done" as const, detail: "2026-27" },
    { id: "b", title: "Classes", description: "Add classes.", status: "next" as const, action: <button type="button">Add classes</button> },
    { id: "c", title: "Timetable", description: "Plan it.", status: "waiting" as const },
  ];

  it("shows how many steps are done and a progress bar", () => {
    render(<SetupChecklist ariaLabel="Steps" steps={steps} />);
    expect(screen.getByText("1 of 3 steps done")).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: "Setup progress" })).toHaveAttribute("aria-valuenow", "33");
  });

  it("labels each step Done, Next or Later and shows its action", () => {
    render(<SetupChecklist ariaLabel="Steps" steps={steps} />);
    expect(screen.getByText("Done")).toBeInTheDocument();
    expect(screen.getByText("Next")).toBeInTheDocument();
    expect(screen.getByText("Later")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add classes" })).toBeInTheDocument();
    expect(screen.getAllByRole("listitem")).toHaveLength(3);
  });
});
