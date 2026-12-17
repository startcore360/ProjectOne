import { describe, expect, it } from "vitest";
import { cleanFieldLabel, validateField, validateFormat, validatePersonName } from "./formValidation";

describe("validateFormat", () => {
  it("never reports an empty value (that is the required check's job)", () => {
    expect(validateFormat("", { type: "email", min: 1, pattern: "\\d+" })).toBeNull();
    expect(validateFormat("   ", { type: "number", min: 1 })).toBeNull();
  });

  it("checks email addresses", () => {
    expect(validateFormat("a@b", { type: "email" })).toBe("Enter a valid email address.");
    expect(validateFormat("a@b.in", { type: "email" })).toBeNull();
  });

  it("checks number ranges", () => {
    expect(validateFormat("abc", { type: "number" })).toBe("Enter a number.");
    expect(validateFormat("0", { type: "number", min: 1 })).toBe("Enter 1 or more.");
    expect(validateFormat("101", { type: "number", max: 100 })).toBe("Enter 100 or less.");
    expect(validateFormat("101", { type: "number", min: 0, max: 100 })).toBe("Enter a number from 0 to 100.");
    expect(validateFormat("2.5", { type: "number", min: 0 })).toBeNull();
  });

  it("checks date ranges and names the bound in the display format", () => {
    expect(validateFormat("2026-01-01", { type: "date", min: "2026-02-01" })).toBe("Choose 01-02-2026 or later.");
    expect(validateFormat("2026-03-01", { type: "date", max: "2026-02-01" })).toBe("Choose 01-02-2026 or earlier.");
    expect(validateFormat("2026-02-01", { type: "date", min: "2026-02-01", max: "2026-02-01" })).toBeNull();
  });

  it("checks lengths on the trimmed value", () => {
    expect(validateFormat("ab", { minLength: 3 })).toBe("Enter at least 3 characters.");
    expect(validateFormat("abcd", { maxLength: 3 })).toBe("Use 3 characters or fewer.");
    expect(validateFormat(" abc ", { maxLength: 3 })).toBeNull();
  });

  it("matches the whole value against a pattern and uses the given message", () => {
    expect(validateFormat("AB1", { pattern: "[A-Z0-9_.-]{2,20}", patternMessage: "Use capitals." })).toBeNull();
    expect(validateFormat("ab", { pattern: "[A-Z0-9_.-]{2,20}", patternMessage: "Use capitals." })).toBe("Use capitals.");
    expect(validateFormat("ABx", { pattern: "[A-Z]+" })).toBe("Enter it in the format shown.");
  });

  it("applies named rules", () => {
    expect(validateFormat("Anne-Marie O'Neil", { rule: "personName" })).toBeNull();
    expect(validateFormat("John3", { rule: "personName" })).toMatch(/letters only/);
    expect(validateFormat("12a", { rule: "digits" })).toBe("Use digits only.");
  });

  it("lets a custom validator replace the built-in format checks", () => {
    expect(validateFormat("x", { type: "email", validator: () => null })).toBeNull();
    expect(validateFormat("x", { validator: () => "Nope." })).toBe("Nope.");
  });
});

describe("validateField", () => {
  it("adds the required check with a clean label", () => {
    expect(validateField("", {}, { required: true, label: "Full name * (Required)" })).toBe("Full name is required.");
    expect(validateField("", {}, { required: false, label: "Full name" })).toBeNull();
    expect(validateField("x@", { type: "email" }, { required: true, label: "Email" })).toBe("Enter a valid email address.");
  });
});

describe("helpers", () => {
  it("cleans labels", () => {
    expect(cleanFieldLabel("Email *")).toBe("Email");
    expect(cleanFieldLabel("Email (Required)")).toBe("Email");
  });

  it("validates person names with the API's letters-only rule", () => {
    expect(validatePersonName("", true, "Name")).toBe("Name is required.");
    expect(validatePersonName("Ravi Kumar")).toBeNull();
    expect(validatePersonName("Zoë D'Souza")).toBeNull();
  });
});
