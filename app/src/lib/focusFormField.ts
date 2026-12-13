/**
 * Brings a form field to the user: opens the collapsed <details> section it sits in, scrolls it to the
 * middle of the view (a modal body scrolls too) and puts the cursor in it. D9 validation pattern:
 * "focus the first invalid field".
 */
export function focusFormField(id: string): void {
  const element = document.getElementById(id);
  if (!element) return;
  element.closest("details")?.setAttribute("open", "");
  element.scrollIntoView?.({ block: "center", behavior: "smooth" });
  element.focus({ preventScroll: true });
}
