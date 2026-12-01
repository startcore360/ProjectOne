import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it } from "vitest";
import { SetupGuideCard } from "./SetupGuideCard";

const steps = [
  { key: "year", label: "Academic year", done: true, path: "/university/setup/structure", hint: "Create the year." },
  { key: "students", label: "Students and guardians", done: false, path: "/tenants/students", hint: "Upload one file." },
  { key: "fees", label: "Fees", done: false, path: "/finance/structures", hint: "Set the fee structure." },
];

function renderCard(list = steps) {
  return render(
    <MemoryRouter>
      <Routes>
        <Route path="/" element={<SetupGuideCard steps={list} />} />
        <Route path="/tenants/students" element={<p>Students screen</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("SetupGuideCard", () => {
  it("shows progress and points at the first open step", () => {
    renderCard();
    expect(screen.getByText(/1 of 3 steps done/i)).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: /setup progress/i })).toHaveAttribute("aria-valuenow", "33");
    expect(screen.getAllByRole("button", { name: "Do this next" })).toHaveLength(1);
    expect(screen.getByText("Upload one file.")).toBeInTheDocument();
  });

  it("opens the right screen from a step", () => {
    renderCard();
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("Students screen")).toBeInTheDocument();
  });

  it("shows only the next step until all steps are asked for", () => {
    renderCard();
    expect(screen.queryByText("Academic year")).not.toBeInTheDocument();
    expect(screen.queryByText("Fees")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Show all steps" }));
    expect(screen.getByText("Academic year")).toBeInTheDocument();
    expect(screen.getByText("Fees")).toBeInTheDocument();
  });

  it("says the school is ready when every step is done, and can be dismissed", () => {
    window.localStorage.removeItem("edu360.setupGuide.dismissed");
    renderCard(steps.map((s) => ({ ...s, done: true })));
    expect(screen.getByText("Your school is ready")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Dismiss" }));
    expect(screen.queryByText("Your school is ready")).not.toBeInTheDocument();
    window.localStorage.removeItem("edu360.setupGuide.dismissed");
  });
});
