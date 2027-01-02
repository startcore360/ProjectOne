import { act, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Form } from "./Form";
import { FormModal } from "./FormModal";
import PhoneField from "./PhoneField";
import SelectField from "./SelectField";
import TextAreaField from "./TextAreaField";
import TextField from "./TextField";
import { LIVE_VALIDATION_DELAY_MS } from "./useFieldValidation";

function ControlledEmail({ required = false }: { required?: boolean }) {
  const [value, setValue] = useState("");
  return <TextField id="email" label="Email" type="email" required={required} value={value} onChange={(e) => setValue(e.target.value)} />;
}

describe("live field validation", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it("shows a format error only after a pause in typing, and clears it at once when fixed", () => {
    render(<ControlledEmail />);
    const input = screen.getByLabelText(/Email/);
    fireEvent.change(input, { target: { value: "a" } });
    expect(screen.queryByRole("alert")).toBeNull();
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(screen.getByRole("alert")).toHaveTextContent("Enter a valid email address.");
    expect(input).toHaveAttribute("aria-invalid", "true");

    fireEvent.change(input, { target: { value: "a@b.in" } });
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("keeps quiet while a required field is untouched and says so after blur", () => {
    render(<ControlledEmail required />);
    const input = screen.getByLabelText(/Email/);
    expect(screen.queryByRole("alert")).toBeNull();
    fireEvent.blur(input);
    expect(screen.getByRole("alert")).toHaveTextContent("Email is required.");
    fireEvent.change(input, { target: { value: "x" } });
    // Typing removes the required message; a format problem waits for the pause.
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("does not flag an emptied field while typing", () => {
    render(<ControlledEmail required />);
    const input = screen.getByLabelText(/Email/);
    fireEvent.change(input, { target: { value: "x" } });
    fireEvent.change(input, { target: { value: "" } });
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("checks number ranges while typing", () => {
    function Age() {
      const [value, setValue] = useState("");
      return <TextField id="age" label="Age" type="number" min={3} max={25} value={value} onChange={(e) => setValue(e.target.value)} />;
    }
    render(<Age />);
    fireEvent.change(screen.getByLabelText(/Age/), { target: { value: "40" } });
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(screen.getByRole("alert")).toHaveTextContent("Enter a number from 3 to 25.");
  });

  it("routes messages to the form's own error state when setFieldError is given", () => {
    const setFieldError = vi.fn();
    const clearFieldError = vi.fn();
    render(
      <TextField id="n" fieldName="name" label="Name" rule="personName" value="" onChange={() => {}}
        setFieldError={setFieldError} clearFieldError={clearFieldError} />,
    );
    fireEvent.change(screen.getByLabelText(/Name/), { target: { value: "R2" } });
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(setFieldError).toHaveBeenCalledWith("name", expect.stringMatching(/letters only/));
  });

  it("checks a phone number for its country while typing", () => {
    function Phone() {
      const [value, setValue] = useState("");
      return <PhoneField id="phone" label="Mobile number" value={value} onChange={(e) => setValue(e.target.value)} />;
    }
    render(<Phone />);
    fireEvent.change(screen.getByLabelText("Mobile number"), { target: { value: "98765" } });
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(screen.getByRole("alert")).toHaveTextContent(/India has 10 digits/);
  });

  it("checks text area length", () => {
    function Notes() {
      const [value, setValue] = useState("");
      return <TextAreaField id="notes" label="Notes" maxLength={5} value={value} onChange={(e) => setValue(e.target.value)} />;
    }
    render(<Notes />);
    fireEvent.change(screen.getByLabelText("Notes"), { target: { value: "too long" } });
    act(() => vi.advanceTimersByTime(LIVE_VALIDATION_DELAY_MS));
    expect(screen.getByRole("alert")).toHaveTextContent("Use 5 characters or fewer.");
  });
});

describe("submit guard", () => {
  function Sample({ onSubmit }: { onSubmit: () => void }) {
    const [name, setName] = useState("");
    const [kind, setKind] = useState("");
    return (
      <Form onSubmit={(e) => { e.preventDefault(); onSubmit(); }}>
        <TextField id="name" label="Full name" required value={name} onChange={(e) => setName(e.target.value)} />
        <SelectField id="kind" label="Kind" required value={kind} onChange={(e) => setKind(e.target.value)}>
          <option value="">Choose</option>
          <option value="A">A</option>
        </SelectField>
        <label htmlFor="raw">Raw count</label>
        <input id="raw" type="number" min={1} defaultValue="0" />
        <button type="submit">Save</button>
      </Form>
    );
  }

  it("blocks the submit, lists every problem and focuses the first field", () => {
    const onSubmit = vi.fn();
    render(<Sample onSubmit={onSubmit} />);
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("Fix 3 details before saving:")).toBeInTheDocument();
    expect(screen.getAllByText(/Full name is required\./)).toHaveLength(2); // inline + summary
    expect(screen.getAllByText(/Kind is required\./)).toHaveLength(2);
    expect(screen.getByText(/Enter 1 or more\./)).toBeInTheDocument(); // plain input: summary only
    expect(document.activeElement).toBe(screen.getByLabelText(/Full name/));
  });

  it("submits once every field is valid and drops fixed entries from the summary", async () => {
    const onSubmit = vi.fn();
    render(<Sample onSubmit={onSubmit} />);
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    fireEvent.change(screen.getByLabelText(/Full name/), { target: { value: "Asha" } });
    await act(async () => new Promise((r) => setTimeout(r, 5)));
    expect(screen.getByText("Fix 2 details before saving:")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Kind/), { target: { value: "A" } });
    fireEvent.change(screen.getByLabelText("Raw count"), { target: { value: "2" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledTimes(1);
    expect(screen.queryByText(/before saving/)).toBeNull();
  });

  it("guards FormModal the same way", () => {
    const onSubmit = vi.fn();
    render(
      <FormModal isOpen onClose={() => {}} title="Add" description="Adds it." onSubmit={onSubmit}>
        <TextField id="code" label="Code" required defaultValue="" />
      </FormModal>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("Fix 1 detail before saving:")).toBeInTheDocument();
  });
});

describe("submit guard skips controls the person cannot use", () => {
  it("ignores disabled, read-only, hidden-type and hidden-section controls", () => {
    const onSubmit = vi.fn();
    render(
      <Form onSubmit={(e) => { e.preventDefault(); onSubmit(); }}>
        <input aria-label="Disabled" required disabled />
        <input aria-label="Read only" required readOnly />
        <input type="hidden" required />
        <div hidden>
          <input aria-label="In hidden section" required />
        </div>
        <div style={{ display: "none" }}>
          <input aria-label="In collapsed panel" required />
        </div>
        <button type="submit">Save</button>
      </Form>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledTimes(1);
    expect(screen.queryByText(/before saving/)).toBeNull();
  });
});

describe("forms that check required fields themselves (noValidate)", () => {
  function SelfChecked({ onSubmit }: { onSubmit: () => void }) {
    const [email, setEmail] = useState("");
    return (
      <Form noValidate onSubmit={(e) => { e.preventDefault(); onSubmit(); }}>
        <TextField id="mail" label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <button type="submit">Save</button>
      </Form>
    );
  }

  it("leaves an empty required field to the form's own handler", () => {
    const onSubmit = vi.fn();
    render(<SelfChecked onSubmit={onSubmit} />);
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).toHaveBeenCalledTimes(1);
  });

  it("still blocks a filled-in field with a format problem", () => {
    const onSubmit = vi.fn();
    render(<SelfChecked onSubmit={onSubmit} />);
    fireEvent.change(screen.getByLabelText(/Email/), { target: { value: "not-an-email" } });
    fireEvent.click(screen.getByRole("button", { name: "Save" }));
    expect(onSubmit).not.toHaveBeenCalled();
    expect(screen.getByText("Fix 1 detail before saving:")).toBeInTheDocument();
  });
});
