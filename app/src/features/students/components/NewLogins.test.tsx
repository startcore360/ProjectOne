import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { NewLogins } from "./NewLogins";

describe("NewLogins", () => {
  it("shows each new sign-in once, with its password, and a Done button", () => {
    const onDone = vi.fn();
    render(
      <NewLogins
        onDone={onDone}
        logins={[
          { name: "Asha Rao", role: "Student", signInName: "ADM001", temporaryPassword: "Pw-1" },
          { name: "Ramesh Rao", role: "Guardian of Asha Rao", signInName: "r@example.com", temporaryPassword: "Pw-2" },
        ]}
      />,
    );
    expect(screen.getByText(/only once/i)).toBeInTheDocument();
    expect((screen.getByLabelText("Temporary password for Asha Rao") as HTMLInputElement).value).toBe("Pw-1");
    expect((screen.getByLabelText("Temporary password for Ramesh Rao") as HTMLInputElement).value).toBe("Pw-2");
    fireEvent.click(screen.getByRole("button", { name: "Done" }));
    expect(onDone).toHaveBeenCalled();
  });
});
