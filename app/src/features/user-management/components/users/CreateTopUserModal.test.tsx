import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { CreateTopUserModal } from "./CreateTopUserModal";
import { institutionService } from "../../../institution-admin/api/institutionService";
import { userManagementService } from "../../api/userManagementService";

describe("CreateTopUserModal", () => {
  it("fires blur-triggered format validation when an invalid mobile number is entered and blurred", async () => {
    render(
      <CreateTopUserModal
        tenantId="tenant-1"
        isOpen={true}
        onClose={vi.fn()}
        onCreated={vi.fn()}
      />
    );

    const mobileInput = screen.getByRole("textbox", { name: "Mobile number" });
    fireEvent.change(mobileInput, { target: { value: "12345" } });
    fireEvent.blur(mobileInput);

    await waitFor(() => {
      expect(mobileInput).toHaveAttribute("aria-invalid", "true");
      expect(screen.getByRole("alert")).toHaveTextContent("A mobile number for India has 10 digits, for example 9876543210.");
    });
  });

  it("fires blur-triggered validation for required name and invalid email", async () => {
    render(
      <CreateTopUserModal
        tenantId="tenant-1"
        isOpen={true}
        onClose={vi.fn()}
        onCreated={vi.fn()}
      />
    );

    const nameInput = screen.getByLabelText("Full name (Required)");
    fireEvent.focus(nameInput);
    fireEvent.blur(nameInput);

    await waitFor(() => {
      expect(nameInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("top-user-name-error")).toHaveTextContent("Full name is required.");
    });

    const emailInput = screen.getByLabelText("Email address (Required)");
    fireEvent.change(emailInput, { target: { value: "invalid-email" } });
    fireEvent.blur(emailInput);

    await waitFor(() => {
      expect(emailInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("top-user-email-error")).toHaveTextContent("Enter a valid email address.");
    });
  });

  it("BC-2: a school sends the role shown in the form, also after the form was opened again", async () => {
    const get = vi.spyOn(institutionService, "getHierarchy").mockResolvedValue({ tenantType: "STANDALONE_SCHOOL" } as never);
    const create = vi.spyOn(userManagementService, "createTopUser").mockResolvedValue({ data: {} } as never);
    const modal = (isOpen: boolean) => <CreateTopUserModal tenantId="tenant-1" isOpen={isOpen} onClose={vi.fn()} onCreated={vi.fn()} />;
    const { rerender } = render(modal(true));
    await waitFor(() => expect(get).toHaveBeenCalled());
    await waitFor(() => expect(screen.getByRole("combobox", { name: /role/i })).toHaveValue("MANAGEMENT"));
    fireEvent.click(screen.getByRole("button", { name: /cancel/i }));
    rerender(modal(false));
    rerender(modal(true));
    fireEvent.change(screen.getByLabelText("Full name (Required)"), { target: { value: "Asha Rao" } });
    fireEvent.change(screen.getByLabelText("Email address (Required)"), { target: { value: "asha@example.edu" } });
    fireEvent.change(screen.getByRole("textbox", { name: "Mobile number" }), { target: { value: "9876543210" } });
    fireEvent.submit(screen.getByLabelText("Full name (Required)").closest("form") as HTMLFormElement);
    await waitFor(() => expect(create).toHaveBeenCalled());
    expect(JSON.stringify(create.mock.calls[0])).toContain("MANAGEMENT");
    expect(JSON.stringify(create.mock.calls[0])).not.toContain("VICE_CHANCELLOR");
  });
});
