import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import PhoneField from "./PhoneField";
import { validatePhoneNumber } from "./phoneUtils";

describe("PhoneField component", () => {
  it("shows a country picker beside a tel input with the country's example", () => {
    render(<PhoneField id="test-phone" value="" onChange={() => {}} />);

    const input = screen.getByRole("textbox");
    expect(input).toHaveAttribute("type", "tel");
    expect(input).toHaveAttribute("inputmode", "tel");
    expect(input).toHaveAttribute("placeholder", "9876543210");
    expect(screen.getByLabelText(/country code/i)).toHaveValue("IN");
  });

  it("splits a stored number into country and number", () => {
    render(<PhoneField id="p" value="+14155552671" onChange={() => {}} />);
    expect(screen.getByLabelText(/country code/i)).toHaveValue("US");
    expect(screen.getByRole("textbox")).toHaveValue("4155552671");
  });

  it("reports the full number with the country code when the user types", () => {
    const onChange = vi.fn();
    render(<PhoneField id="p" value="" onChange={onChange} />);
    fireEvent.change(screen.getByRole("textbox"), { target: { value: "9876543210" } });
    expect(onChange.mock.calls[0][0].target.value).toBe("+919876543210");
  });

  it("changes the code and keeps the number when another country is chosen", () => {
    const onChange = vi.fn();
    render(<PhoneField id="p" value="+919876543210" onChange={onChange} />);
    fireEvent.change(screen.getByLabelText(/country code/i), { target: { value: "AE" } });
    expect(onChange.mock.calls[0][0].target.value).toBe("+9719876543210");
  });

  it("shows an error with role='alert' and marks the field invalid", () => {
    render(<PhoneField id="p" label="Emergency mobile number" error="Too short." value="12345" onChange={() => {}} />);
    expect(screen.getByRole("alert")).toHaveTextContent("Too short.");
    expect(screen.getByRole("textbox")).toHaveAttribute("aria-invalid", "true");
  });

  it("validates per country", () => {
    expect(validatePhoneNumber("", false)).toBeNull();
    expect(validatePhoneNumber("", true)).toBe("Mobile number is required.");
    // Only the country code: an optional mobile is empty, a required one is still asked for.
    expect(validatePhoneNumber("+91", false)).toBeNull();
    expect(validatePhoneNumber("+91", true)).toBe("Enter the India mobile number.");
    expect(validatePhoneNumber("+919876543210", true)).toBeNull();
    expect(validatePhoneNumber("+14155552671", true)).toBeNull();
    expect(validatePhoneNumber("+91987654", false)).toMatch(/for India has 10 digits/);
    expect(validatePhoneNumber("+915876543210", false)).toMatch(/does not look like a mobile number for India/);
    expect(validatePhoneNumber("+91abc", false)).toMatch(/digits only/);
    expect(validatePhoneNumber("+97150123456", false)).toMatch(/United Arab Emirates/);
    expect(validatePhoneNumber("+971501234567", false)).toBeNull();
  });

  it("validates on blur and clears on change through the form-error hooks", () => {
    const setFieldError = vi.fn();
    const clearFieldError = vi.fn();
    render(
      <PhoneField id="mobile" name="mobile" required value="+91987" setFieldError={setFieldError}
        clearFieldError={clearFieldError} onChange={() => {}} />,
    );
    const input = screen.getByRole("textbox");
    fireEvent.blur(input);
    expect(setFieldError).toHaveBeenCalledWith("mobile", expect.stringMatching(/India/));
    fireEvent.change(input, { target: { value: "9876543210" } });
    expect(clearFieldError).toHaveBeenCalledWith("mobile");
  });
});
