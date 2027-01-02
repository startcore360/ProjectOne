export function validateRequired(value: string, fieldLabel = "This field"): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    const cleanLabel = fieldLabel
      .replace(/\s*\*.*$/, "")
      .replace(/\s*\(Required\).*$/, "")
      .trim();
    return `${cleanLabel || "This field"} is required.`;
  }
  return null;
}

export function validateEmail(value: string, required = false): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return required ? "Email address is required." : null;
  }
  const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
  if (!emailRegex.test(trimmed)) {
    return "Enter a valid email address.";
  }
  return null;
}

export function validateNationalIdLast4(value: string, required = false): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return required ? "National ID (last 4 digits) is required." : null;
  }
  if (!/^\d{4}$/.test(trimmed)) {
    return "Enter exactly 4 numeric digits.";
  }
  return null;
}

/**
 * Shared field rules (D9 form-validation pattern). Every design-system field runs these, and the Form /
 * FormModal submit guard reuses them through the browser's own constraint state. Rules come from what the
 * field already declares (type, min/max, minLength/maxLength, pattern) plus an optional named rule, and must
 * never be stricter than the server's request DTO: a rule that is not in the DTO does not belong here.
 */

/** Letters (any script), spaces, dots, apostrophes and hyphens; mirrors the API's `^[\p{L} .'-]+$`. */
export const PERSON_NAME = /^[\p{L}][\p{L} .'-]*$/u;

/** Named rules a field can opt in to where the API enforces the same pattern. */
export type FieldRule = "personName" | "email" | "digits";

export interface FieldConstraints {
  type?: string;
  min?: number | string;
  max?: number | string;
  minLength?: number;
  maxLength?: number;
  /** An HTML pattern: the whole value must match. */
  pattern?: string;
  /** Message for a pattern mismatch; the field's `title` is used when this is missing. */
  patternMessage?: string;
  rule?: FieldRule;
  /** A field-specific check. It replaces the built-in format checks (not the required check). */
  validator?: (value: string) => string | null;
}

/** "Full name * (Required)" -> "Full name". */
export function cleanFieldLabel(label: string | null | undefined): string {
  return (label ?? "")
    .replace(/\(Required\)/gi, "")
    .replace(/\*/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

export function validatePersonName(value: string, required = false, fieldLabel = "Name"): string | null {
  const trimmed = value.trim();
  if (!trimmed) return required ? validateRequired("", fieldLabel) : null;
  return PERSON_NAME.test(trimmed) ? null : "Use letters only (spaces, dots, apostrophes and hyphens are allowed).";
}

function asNumber(bound: number | string | undefined): number | null {
  if (bound === undefined || bound === null || bound === "") return null;
  const n = typeof bound === "number" ? bound : Number(bound);
  return Number.isFinite(n) ? n : null;
}

const DATE_KINDS = new Set(["date", "datetime-local", "month", "time"]);

function displayBound(type: string, bound: string): string {
  if (type === "date" || type === "datetime-local") {
    const match = /^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}:\d{2}))?/.exec(bound);
    if (match) return `${match[3]}-${match[2]}-${match[1]}${match[4] ? ` ${match[4]}` : ""}`;
  }
  if (type === "month") {
    const match = /^(\d{4})-(\d{2})/.exec(bound);
    if (match) return `${match[2]}-${match[1]}`;
  }
  return bound;
}

function compilePattern(pattern: string): RegExp | null {
  try {
    return new RegExp(`^(?:${pattern})$`, "u");
  } catch {
    return null;
  }
}

/**
 * Format problems only: an empty value is never a format problem (that is the required check's job).
 * Returns the first problem's message, or null.
 */
export function validateFormat(value: string, constraints: FieldConstraints): string | null {
  const text = value ?? "";
  if (!text.trim()) return null;
  if (constraints.validator) return constraints.validator(text);
  const type = constraints.type ?? "text";
  const trimmed = text.trim();

  if (constraints.rule === "personName") {
    const problem = validatePersonName(trimmed);
    if (problem) return problem;
  }
  if (constraints.rule === "digits" && !/^\d+$/.test(trimmed)) return "Use digits only.";
  if (type === "email" || constraints.rule === "email") {
    const problem = validateEmail(trimmed);
    if (problem) return problem;
  }
  if (type === "url") {
    try {
      new URL(trimmed);
    } catch {
      return "Enter a full web address, for example https://example.com.";
    }
  }
  if (type === "number" || type === "range") {
    const n = Number(trimmed);
    if (!Number.isFinite(n)) return "Enter a number.";
    const min = asNumber(constraints.min);
    const max = asNumber(constraints.max);
    if (min !== null && max !== null && (n < min || n > max)) return `Enter a number from ${min} to ${max}.`;
    if (min !== null && n < min) return `Enter ${min} or more.`;
    if (max !== null && n > max) return `Enter ${max} or less.`;
  }
  if (DATE_KINDS.has(type)) {
    const min = constraints.min !== undefined && constraints.min !== "" ? String(constraints.min) : null;
    const max = constraints.max !== undefined && constraints.max !== "" ? String(constraints.max) : null;
    // ISO dates, months and times sort as text.
    if (min && trimmed < min) return `Choose ${displayBound(type, min)} or later.`;
    if (max && trimmed > max) return `Choose ${displayBound(type, max)} or earlier.`;
  }
  // Length counts what is sent, and the API trims, so trimmed length is never stricter than the server.
  if (constraints.minLength && constraints.minLength > 0 && trimmed.length < constraints.minLength) {
    return `Enter at least ${constraints.minLength} characters.`;
  }
  if (constraints.maxLength && constraints.maxLength > 0 && trimmed.length > constraints.maxLength) {
    return `Use ${constraints.maxLength} characters or fewer.`;
  }
  if (constraints.pattern) {
    const regex = compilePattern(constraints.pattern);
    if (regex && !regex.test(trimmed)) return constraints.patternMessage || "Enter it in the format shown.";
  }
  return null;
}

/** Required + format: what a field shows after blur or a submit attempt. */
export function validateField(
  value: string,
  constraints: FieldConstraints,
  options: { required?: boolean; label?: string } = {},
): string | null {
  if (options.required && !(value ?? "").trim()) return validateRequired("", cleanFieldLabel(options.label));
  return validateFormat(value ?? "", constraints);
}
