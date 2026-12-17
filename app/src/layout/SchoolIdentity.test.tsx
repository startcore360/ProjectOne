import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { SchoolIdentity } from "./SchoolIdentity";
import { schoolInitials } from "./schoolInitials";

describe("SchoolIdentity", () => {
  it("shows the school name, the user's role and initials when there is no logo", () => {
    render(<SchoolIdentity name="Green Valley School" logoUrl={null} loading={false} roleLabel="School admin" />);

    expect(screen.getByText("Signed in to")).toBeInTheDocument();
    expect(screen.getByText("Green Valley School")).toBeInTheDocument();
    expect(screen.getByText("School admin")).toBeInTheDocument();
    expect(screen.getByText("GV")).toBeInTheDocument();
    expect(screen.getByTitle("Green Valley School · School admin")).toBeInTheDocument();
  });

  it("uses the uploaded logo instead of initials", () => {
    const { container } = render(
      <SchoolIdentity name="Green Valley School" logoUrl="blob:logo" loading={false} roleLabel="Teacher" />,
    );

    expect(container.querySelector("img")).toHaveAttribute("src", "blob:logo");
    expect(screen.queryByText("GV")).not.toBeInTheDocument();
  });

  it("shows a loading placeholder, then nothing if no name ever arrives", () => {
    const { rerender } = render(<SchoolIdentity name={null} logoUrl={null} loading roleLabel="Student space" />);
    expect(screen.getByLabelText("Loading school")).toHaveAttribute("aria-busy", "true");

    rerender(<SchoolIdentity name={null} logoUrl={null} loading={false} roleLabel="Student space" />);
    expect(screen.queryByLabelText("Loading school")).not.toBeInTheDocument();
    expect(screen.queryByText("Student space")).not.toBeInTheDocument();
  });

  it("compact variant drops the 'Signed in to' kicker", () => {
    render(<SchoolIdentity name="Green Valley School" logoUrl={null} loading={false} roleLabel="Student space" variant="compact" />);
    expect(screen.queryByText("Signed in to")).not.toBeInTheDocument();
    expect(screen.getByText("Student space")).toBeInTheDocument();
  });

  it("builds initials from the first two words that start with a letter or digit", () => {
    expect(schoolInitials("St. Mary's  Convent School")).toBe("SM");
    expect(schoolInitials("- & -")).toBe("?");
  });
});
