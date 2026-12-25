import { useState } from "react";
import { describe, expect, it } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { useReasonDialog } from "./ReasonDialog";

function Harness() {
  const { ask, dialog } = useReasonDialog();
  const [answer, setAnswer] = useState("");
  return (
    <>
      <button
        type="button"
        onClick={async () => {
          const value = await ask({
            title: "Enter the fee receipt", description: "Paid receipt.", label: "Receipt number", singleLine: true,
            initialValue: "R26/1", error: "This receipt was already used for another card replacement.",
          });
          setAnswer(value ?? "cancelled");
        }}
      >
        Ask
      </button>
      <output>{answer}</output>
      {dialog}
    </>
  );
}

describe("useReasonDialog (UX-40)", () => {
  it("starts with the earlier value and shows why it was refused", async () => {
    render(<Harness />);
    fireEvent.click(screen.getByRole("button", { name: "Ask" }));
    expect(await screen.findByLabelText(/Receipt number/)).toHaveValue("R26/1");
    expect(screen.getByRole("alert")).toHaveTextContent("already used");
    fireEvent.change(screen.getByLabelText(/Receipt number/), { target: { value: "R26/3" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    expect(await screen.findByText("R26/3")).toBeInTheDocument();
  });
});
