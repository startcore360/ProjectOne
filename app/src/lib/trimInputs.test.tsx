import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { installTrimOnBlur } from "./trimInputs";

function Form({ onSubmit }: { onSubmit: (values: Record<string, string>) => void }) {
  const [name, setName] = useState("");
  const [note, setNote] = useState("");
  const [secret, setSecret] = useState("");
  const [amount, setAmount] = useState("");
  return (
    <form onSubmit={(e) => { e.preventDefault(); onSubmit({ name, note, secret, amount }); }}>
      <input aria-label="name" value={name} onChange={(e) => setName(e.target.value)} />
      <textarea aria-label="note" value={note} onChange={(e) => setNote(e.target.value)} />
      <input aria-label="secret" type="password" value={secret} onChange={(e) => setSecret(e.target.value)} />
      <input aria-label="amount" type="number" value={amount} onChange={(e) => setAmount(e.target.value)} />
      <button type="submit">Save</button>
    </form>
  );
}

describe("installTrimOnBlur", () => {
  let remove: () => void;
  beforeEach(() => { remove = installTrimOnBlur(); });
  afterEach(() => remove());

  it("trims a text box when it loses focus, and keeps spaces inside", () => {
    render(<Form onSubmit={() => undefined} />);
    const box = screen.getByLabelText("name") as HTMLInputElement;
    box.focus();
    fireEvent.change(box, { target: { value: "  Asha   Rao  " } });
    box.blur();
    expect(box.value).toBe("Asha   Rao");
  });

  it("trims a multi-line box on blur", () => {
    render(<Form onSubmit={() => undefined} />);
    const box = screen.getByLabelText("note") as HTMLTextAreaElement;
    box.focus();
    fireEvent.change(box, { target: { value: "\n  hello \n" } });
    box.blur();
    expect(box.value).toBe("hello");
  });

  it("trims before the form sees the value when Enter is pressed", () => {
    let saved: Record<string, string> = {};
    render(<Form onSubmit={(values) => { saved = values; }} />);
    const box = screen.getByLabelText("name") as HTMLInputElement;
    box.focus();
    fireEvent.change(box, { target: { value: "  Ravi  " } });
    fireEvent.keyDown(box, { key: "Enter" });
    fireEvent.submit(box.closest("form")!);
    expect(saved.name).toBe("Ravi");
  });

  it("trims password boxes too, and keeps spaces inside the password", () => {
    render(<Form onSubmit={() => undefined} />);
    const secret = screen.getByLabelText("secret") as HTMLInputElement;
    secret.focus();
    fireEvent.change(secret, { target: { value: " pass word " } });
    secret.blur();
    expect(secret.value).toBe("pass word");
  });

  it("skips a box marked data-no-trim", () => {
    render(<input aria-label="raw" data-no-trim defaultValue="" />);
    const raw = screen.getByLabelText("raw") as HTMLInputElement;
    raw.focus();
    fireEvent.change(raw, { target: { value: "  keep  " } });
    raw.blur();
    expect(raw.value).toBe("  keep  ");
  });
});
