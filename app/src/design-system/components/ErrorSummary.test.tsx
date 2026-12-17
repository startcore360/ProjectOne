import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ErrorSummary } from "./ErrorSummary";

describe("ErrorSummary", () => {
  it("renders nothing when there is nothing to fix", () => {
    const { container } = render(<ErrorSummary items={[]} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("lists each field inline (not as a toast) and jumps to it, opening a collapsed section", () => {
    render(
      <>
        <ErrorSummary
          items={[
            { fieldId: "email", label: "Official email", message: "Already used." },
            { fieldId: "dob", label: "Date of birth", message: "Cannot be in the future." },
          ]}
        />
        <input id="email" aria-label="Official email" />
        <details>
          <summary>More</summary>
          <input id="dob" aria-label="Date of birth" />
        </details>
      </>,
    );

    expect(screen.getByRole("alert")).toHaveTextContent("Fix 2 details before saving:");
    fireEvent.click(screen.getByRole("link", { name: "Date of birth" }));
    expect(document.querySelector("details")).toHaveAttribute("open");
    expect(screen.getByLabelText("Date of birth")).toHaveFocus();
  });
});
