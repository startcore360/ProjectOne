import type { ErrorSummaryItem } from "./ErrorSummary";
import { cleanFieldLabel, validateEmail, validateRequired } from "./formValidation";

type Control = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;

function isControl(el: Element): el is Control {
  return el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement || el instanceof HTMLSelectElement;
}

/** The visible label of a control, for the error summary. */
function labelOf(form: HTMLFormElement, el: Control): string {
  const byFor = el.id ? Array.from(form.querySelectorAll("label")).find((l) => l.htmlFor === el.id) : undefined;
  const fieldLabel = byFor ?? el.closest(".eds-field")?.querySelector("label") ?? el.closest("label");
  const text = cleanFieldLabel(fieldLabel?.textContent) || cleanFieldLabel(el.getAttribute("aria-label")) || el.name;
  return text || "This field";
}

/**
 * The message for a control that the browser holds invalid, or null. Design-system fields set their own
 * message as custom validity; plain inputs get a plain-language message for the native problem. A step
 * mismatch is ignored on purpose: the browser's default step of 1 would reject amounts the API accepts.
 */
const SKIPPED_TYPES = new Set(["hidden", "submit", "button", "reset", "image"]);

/**
 * True when the person cannot see or use the control, so it must not block the submit: disabled or read-only,
 * a hidden/button type, or inside an ancestor that is hidden or display:none. The control itself may be hidden
 * on purpose (a compact SelectField draws its own list over a hidden native select), so only ancestors count.
 */
export function isSkippedControl(el: Control): boolean {
  if (el.disabled || !el.willValidate) return true;
  if (el instanceof HTMLInputElement && (SKIPPED_TYPES.has(el.type) || el.readOnly)) return true;
  if (el instanceof HTMLTextAreaElement && el.readOnly) return true;
  for (let node = el.parentElement; node; node = node.parentElement) {
    if (node.hidden || node.getAttribute("aria-hidden") === "true") return true;
    if (node.style?.display === "none" || node.style?.visibility === "hidden") return true;
    if (typeof window !== "undefined" && window.getComputedStyle?.(node).display === "none") return true;
    if (node.tagName === "FORM") break;
  }
  return false;
}

export function controlProblem(el: Control, label: string): string | null {
  if (isSkippedControl(el)) return null;
  const v = el.validity;
  if (v.customError) return el.validationMessage || null;
  if (v.valueMissing) return validateRequired("", label);
  if (v.typeMismatch) {
    if (el.type === "email") return validateEmail(el.value) ?? "Enter a valid email address.";
    if (el.type === "url") return "Enter a full web address, for example https://example.com.";
    return "Enter a valid value.";
  }
  if (v.badInput) return el instanceof HTMLInputElement && el.type === "number" ? "Enter a number." : "Enter a valid value.";
  if (v.rangeUnderflow && el instanceof HTMLInputElement) return `Enter ${el.min} or more.`;
  if (v.rangeOverflow && el instanceof HTMLInputElement) return `Enter ${el.max} or less.`;
  if (v.tooShort && "minLength" in el) return `Enter at least ${el.minLength} characters.`;
  if (v.tooLong && "maxLength" in el) return `Use ${el.maxLength} characters or fewer.`;
  if (v.patternMismatch) return el.title || "Enter it in the format shown.";
  return null;
}

/**
 * Checks every control in a form before it is submitted (D9: "Validate on submit; focus the first invalid
 * field; show inline errors and a persistent summary notice"). Each invalid control gets an `invalid` event,
 * so design-system fields show their inline message; the returned items feed the ErrorSummary.
 * With `announce: false` nothing is dispatched (used to keep an open summary in step while the person fixes).
 */
export interface FormCheckOptions {
  /** Dispatch `invalid` to each bad control so it shows its inline message (default true). */
  announce?: boolean;
  /**
   * The form checks required fields itself, with its own wording (it was written with `noValidate`). Empty
   * fields are then left to it, so a submit that used to reach its handler still does; format problems in
   * filled-in fields are still blocked.
   */
  requiredHandledByForm?: boolean;
}

function isEmpty(el: Control): boolean {
  if (el instanceof HTMLInputElement && (el.type === "checkbox" || el.type === "radio")) return !el.checked;
  return !el.value.trim();
}

export function validateFormElement(form: HTMLFormElement, options: FormCheckOptions = {}): ErrorSummaryItem[] {
  const announce = options.announce ?? true;
  const items: ErrorSummaryItem[] = [];
  const seenGroups = new Set<string>();
  for (const el of Array.from(form.elements)) {
    if (!isControl(el)) continue;
    if (el instanceof HTMLInputElement && (el.type === "radio" || el.type === "checkbox") && el.name) {
      const key = `${el.type}:${el.name}`;
      if (el.type === "radio" && seenGroups.has(key)) continue;
      seenGroups.add(key);
    }
    if (options.requiredHandledByForm && isEmpty(el)) continue;
    const label = labelOf(form, el);
    const message = controlProblem(el, label);
    if (!message) continue;
    if (announce) el.dispatchEvent(new Event("invalid", { cancelable: true }));
    const fieldId = el.id || el.closest(".eds-field")?.querySelector("label")?.htmlFor || el.name;
    items.push({ fieldId, label, message });
  }
  return items;
}

export function sameSummary(a: ErrorSummaryItem[], b: ErrorSummaryItem[]): boolean {
  return a.length === b.length && a.every((item, i) => item.fieldId === b[i].fieldId && item.message === b[i].message);
}
