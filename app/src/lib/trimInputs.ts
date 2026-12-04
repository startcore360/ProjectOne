/**
 * Removes spaces at the start and end of what a person typed or pasted, in every text box in the app.
 *
 * One handler for the whole page instead of a fix in every form:
 *  - when a box loses focus (clicking a button, tabbing away, clicking elsewhere), and
 *  - when Enter is pressed in a single-line box (the form is submitted straight after).
 * The value is set through the browser's own setter and an `input` event is sent, so React-controlled
 * boxes update their state with the trimmed value exactly as if the person had typed it.
 *
 * Password boxes are trimmed too, so a password typed or pasted with a stray space at either end is the same
 * password everywhere. Left alone: numbers, dates, files and checkboxes (nothing to trim), disabled or read-only
 * boxes, and anything marked data-no-trim. Spaces inside the text are never touched.
 */
const TRIMMED_TYPES = new Set(["", "text", "email", "tel", "url", "search", "password"]);

function isTrimmable(target: EventTarget | null): target is HTMLInputElement | HTMLTextAreaElement {
  if (target instanceof HTMLTextAreaElement) {
    return !target.readOnly && !target.disabled && !target.hasAttribute("data-no-trim");
  }
  if (target instanceof HTMLInputElement) {
    return (
      TRIMMED_TYPES.has(target.type) &&
      !target.readOnly &&
      !target.disabled &&
      !target.hasAttribute("data-no-trim")
    );
  }
  return false;
}

export function trimField(field: HTMLInputElement | HTMLTextAreaElement): boolean {
  const current = field.value;
  const trimmed = current.trim();
  if (trimmed === current) return false;
  const proto = field instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
  const setter = Object.getOwnPropertyDescriptor(proto, "value")?.set;
  if (setter) setter.call(field, trimmed);
  else field.value = trimmed;
  field.dispatchEvent(new Event("input", { bubbles: true }));
  return true;
}

export function installTrimOnBlur(root: Document = document): () => void {
  const onFocusOut = (event: FocusEvent) => {
    if (isTrimmable(event.target)) trimField(event.target);
  };
  const onKeyDown = (event: KeyboardEvent) => {
    // Enter submits a form straight away, before the box loses focus, so trim first.
    if (event.key !== "Enter" || event.target instanceof HTMLTextAreaElement) return;
    if (isTrimmable(event.target)) trimField(event.target);
  };
  root.addEventListener("focusout", onFocusOut, true);
  root.addEventListener("keydown", onKeyDown, true);
  return () => {
    root.removeEventListener("focusout", onFocusOut, true);
    root.removeEventListener("keydown", onKeyDown, true);
  };
}
