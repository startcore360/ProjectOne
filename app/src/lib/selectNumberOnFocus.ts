/**
 * Selects the whole value when a person clicks or tabs into a number box, so typing replaces a
 * prefilled "0" or "100" instead of adding to it (no more 10050 or 0800).
 *
 * One handler for the whole page. Left alone: disabled or read-only boxes, boxes marked
 * data-no-select, and empty boxes. The browser does not allow a selection range on number inputs,
 * so select() is used, after the click finishes so the mouse does not cancel it.
 */
export function installSelectNumberOnFocus(): void {
  document.addEventListener("focusin", (event) => {
    const target = event.target;
    if (
      target instanceof HTMLInputElement &&
      target.type === "number" &&
      !target.readOnly &&
      !target.disabled &&
      !target.hasAttribute("data-no-select") &&
      target.value !== ""
    ) {
      window.setTimeout(() => {
        if (document.activeElement === target) target.select();
      }, 0);
    }
  });
}
