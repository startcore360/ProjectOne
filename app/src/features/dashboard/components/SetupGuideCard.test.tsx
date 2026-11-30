import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it } from "vitest";
import { SetupGuideCard } from "./SetupGuideCard";

const steps = [
  { key: "year", label: "Academic year", done: true, path: "/university/setup/structure", hint: "Create the year." },
  { key: "program", label: "Programme", done: false, path: "/university/setup/structure", hint: "Create a programme." },
  { key: "semester", label: "Semester", done: false, path: "/university/setup/structure", hint: "Create a semester." },
  { key: "subjects", label: "Subjects", done: false, path: "/university/setup/structure", hint: "Create courses." },
  { key: "staff", label: "Staff", done: false, path: "/university/staff", hint: "Add faculty." },
  { key: "students", label: "Students and guardians", done: false, path: "/tenants/students", hint: "Upload one file." },
  { key: "fees", label: "Fees", done: false, path: "/finance/structures", hint: "Set the fee structure." },
];

function renderCard(list = steps, institutionType: "SCHOOL" | "COLLEGE" = "SCHOOL") {
  return render(
    <MemoryRouter>
      <Routes>
        <Route path="/" element={<SetupGuideCard steps={list} institutionType={institutionType} />} />
        <Route path="/tenants/students" element={<p>Students screen</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("SetupGuideCard", () => {
  it("shows progress and points at the first open step", () => {
    renderCard();
    expect(screen.getByText(/1 of 6 steps done/i)).toBeInTheDocument();
    expect(screen.getByText("Done")).toBeInTheDocument();
    expect(screen.getByText("Next")).toBeInTheDocument();
    expect(screen.getByRole("progressbar", { name: /setup progress/i })).toHaveAttribute("aria-valuenow", "17");
    expect(screen.getAllByRole("button", { name: "Do this next" })).toHaveLength(1);
    expect(screen.getByText("Upload one file.")).toBeInTheDocument();
  });

  it("opens the right screen from a step", () => {
    renderCard();
    fireEvent.click(screen.getByRole("button", { name: "Do this next" }));
    expect(screen.getByText("Students screen")).toBeInTheDocument();
  });

  it("uses college Program, Semester, Course and Faculty wording", () => {
    renderCard(steps, "COLLEGE");
    expect(screen.getByText("Get your college ready")).toBeInTheDocument();
    expect(screen.getByText("Program")).toBeInTheDocument();
    expect(screen.getByText("Semester")).toBeInTheDocument();
    expect(screen.getByText("Courses")).toBeInTheDocument();
    expect(screen.getByText("Faculty")).toBeInTheDocument();
  });

  it("disappears when every step is done", () => {
    const { container } = renderCard(steps.map((s) => ({ ...s, done: true })));
    expect(container).toBeEmptyDOMElement();
  });
});
