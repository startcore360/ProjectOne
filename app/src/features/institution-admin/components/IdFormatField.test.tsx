import { useState } from "react";
import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { IdFormatField } from "./IdFormatField";

function Harness({
  kind,
  initial,
  disabled,
}: {
  kind: "student" | "staff";
  initial: string;
  disabled?: boolean;
}) {
  const [value, setValue] = useState(initial);
  return (
    <>
      <IdFormatField
        id="f"
        kind={kind}
        label={kind === "student" ? "Student ID style" : "Staff ID style"}
        value={value}
        onChange={setValue}
        institutionCode="NBC-01"
        disabled={disabled}
      />
      <output data-testid="value">{value}</output>
    </>
  );
}

const year = String(new Date().getFullYear());

describe("IdFormatField", () => {
  it("shows readable choices with a real example, and no raw pattern box by default", () => {
    render(<Harness kind="student" initial="{INST}-{YYYY}-{SEQ:4}" />);
    expect(screen.getByText(`NBC-01-${year}-0001`)).toBeInTheDocument();
    expect(
      screen.getByRole("option", { name: `Short code, year and number (NBC-01-${year}-0001)` }),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText(/Custom pattern/i)).not.toBeInTheDocument();
  });

  it("picking another choice changes the pattern and its example", () => {
    render(<Harness kind="student" initial="{INST}-{YYYY}-{SEQ:4}" />);
    fireEvent.change(screen.getByLabelText(/Student ID style/i), {
      target: { value: "{YYYY}-{SEQ:4}" },
    });
    expect(screen.getByTestId("value")).toHaveTextContent("{YYYY}-{SEQ:4}");
    expect(screen.getByText(`${year}-0001`)).toBeInTheDocument();
  });

  it("keeps the raw token syntax available under Custom pattern", () => {
    render(<Harness kind="student" initial="{INST}-{YYYY}-{SEQ:4}" />);
    fireEvent.change(screen.getByLabelText(/Student ID style/i), {
      target: { value: "__custom__" },
    });
    const custom = screen.getByLabelText(/Custom pattern/i);
    fireEvent.change(custom, { target: { value: "{inst}-{seq:6}" } });
    expect(screen.getByTestId("value")).toHaveTextContent("{INST}-{SEQ:6}");
  });

  it("opens straight on Custom when a saved pattern is not one of the presets", () => {
    render(<Harness kind="student" initial="X-{SEQ:7}" />);
    expect((screen.getByLabelText(/Student ID style/i) as HTMLSelectElement).value).toBe(
      "__custom__",
    );
    expect(screen.getByLabelText(/Custom pattern/i)).toHaveValue("X-{SEQ:7}");
  });

  it("lets staff choose to enter codes by hand, with a plain explanation", () => {
    render(<Harness kind="staff" initial="" />);
    expect((screen.getByLabelText(/Staff ID style/i) as HTMLSelectElement).value).toBe("");
    expect(screen.getByText(/HR will type a unique code/i)).toBeInTheDocument();
  });

  it("cannot be changed when the pattern is locked", () => {
    render(<Harness kind="student" initial="{INST}-{YYYY}-{SEQ:4}" disabled />);
    expect(screen.getByLabelText(/Student ID style/i)).toBeDisabled();
  });
});
