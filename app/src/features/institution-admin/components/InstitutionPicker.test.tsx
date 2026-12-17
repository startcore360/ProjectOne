import { useState } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { InstitutionPicker } from "./InstitutionPicker";
import type { InstitutionItem } from "../api/institutionService";

const school = {
  institutionId: "i-school",
  institutionName: "Greenwood School",
  institutionType: "SCHOOL",
} as InstitutionItem;
const college = {
  institutionId: "i-college",
  institutionName: "Lakeside College",
  institutionType: "COLLEGE",
} as InstitutionItem;

describe("InstitutionPicker", () => {
  it("shows the only institution by name, selects it for the page, and asks nothing", async () => {
    const onChange = vi.fn();
    render(<InstitutionPicker id="inst" institutions={[school]} value="" onChange={onChange} />);

    expect(screen.getByText("Greenwood School")).toBeInTheDocument();
    expect(screen.queryByRole("combobox")).not.toBeInTheDocument();
    await waitFor(() => expect(onChange).toHaveBeenCalledWith("i-school"));
  });

  it("does not call onChange again once the only institution is already selected", () => {
    const onChange = vi.fn();
    render(
      <InstitutionPicker id="inst" institutions={[school]} value="i-school" onChange={onChange} />,
    );
    expect(onChange).not.toHaveBeenCalled();
  });

  it("offers a dropdown of NAMES (never IDs or codes) when there are several institutions", () => {
    function Harness() {
      const [value, setValue] = useState("");
      return (
        <InstitutionPicker
          id="inst"
          institutions={[school, college]}
          value={value}
          onChange={setValue}
        />
      );
    }
    render(<Harness />);

    const select = screen.getByLabelText(/Institution/i) as HTMLSelectElement;
    expect(screen.getByRole("option", { name: "Greenwood School (School)" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Lakeside College (College)" })).toBeInTheDocument();
    fireEvent.change(select, { target: { value: "i-college" } });
    expect(select.value).toBe("i-college");
  });

  it("limits the choices to the allowed kinds, so a school-only page treats one school as the only choice", async () => {
    const onChange = vi.fn();
    render(
      <InstitutionPicker
        id="inst"
        label="School"
        institutions={[school, college]}
        kinds={["SCHOOL"]}
        value=""
        onChange={onChange}
      />,
    );

    expect(screen.getByText("Greenwood School")).toBeInTheDocument();
    expect(screen.queryByText("Lakeside College")).not.toBeInTheDocument();
    await waitFor(() => expect(onChange).toHaveBeenCalledWith("i-school"));
  });

  it("says plainly when there are no institutions yet, and cannot be changed", () => {
    render(<InstitutionPicker id="inst" institutions={[]} value="" onChange={vi.fn()} />);
    expect(screen.getByRole("option", { name: "No institutions yet" })).toBeInTheDocument();
    expect(screen.getByLabelText(/Institution/i)).toBeDisabled();
  });
});
