import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { RowProblems } from "./RowProblems";
import { problemsIn } from "./rowProblemsData";

const data = JSON.stringify({
  fullName: "Asha Rao",
  problems: [
    { field: "guardian1Mobile", message: "Guardian 1 mobile '123' is not a mobile number." },
    { field: "gender", message: "Gender 'girl' is not one we can save." },
  ],
});

describe("RowProblems", () => {
  it("lists every problem on its own line with the column named", () => {
    render(<RowProblems rowData={data} fallback="old message" />);
    expect(screen.getAllByRole("listitem")).toHaveLength(2);
    expect(screen.getByText("Guardian 1 mobile:")).toBeInTheDocument();
    expect(screen.getByText("Gender:")).toBeInTheDocument();
    expect(screen.queryByText("old message")).not.toBeInTheDocument();
  });

  it("falls back to the saved message for older rows", () => {
    render(<RowProblems rowData="{}" fallback="old message" />);
    expect(screen.getByText("old message")).toBeInTheDocument();
    expect(problemsIn("not json")).toEqual([]);
  });
});
