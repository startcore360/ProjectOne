import { useCallback, useEffect, useRef, useState, type RefObject } from "react";
import { toastRegistry } from "./toastRegistry";

/** Sent by our own pickers (date box, list button, multi-select), which change a value without a browser event. */
export const EDIT_EVENT = "eds:edit";

/** Tells the dialog around `element` that the person just changed this field. */
export function announceEdit(element: Element | null | undefined) {
  element?.dispatchEvent(new Event(EDIT_EVENT, { bubbles: true }));
}

const FIELD = 'input, textarea, select, [role="switch"], [contenteditable="true"], [data-edit-value]';
// Searching or turning a page inside a dialog is not work that can be lost.
const IGNORED = 'input[type="search"], input[type="hidden"], .app-search__input, .eds-multiselect__input, .app-pagination *, [data-no-edit-track], [data-no-edit-track] *';

function readField(el: Element): string {
  const listed = el.getAttribute("data-edit-value");
  if (listed !== null) return listed;
  if (el instanceof HTMLInputElement) {
    if (el.type === "checkbox" || el.type === "radio") return String(el.checked);
    if (el.type === "file") return Array.from(el.files ?? []).map((file) => `${file.name}:${file.size}`).join("|");
    return el.value;
  }
  if (el instanceof HTMLTextAreaElement || el instanceof HTMLSelectElement) return el.value;
  if (el.getAttribute("role") === "switch") return el.getAttribute("aria-checked") ?? "false";
  return el.textContent ?? "";
}

/** The dialog's own fields, without search boxes and without fields of a pop-up drawn inside it (the calendar). */
function isOwnField(el: Element, root: HTMLElement) {
  return el.closest('[role="dialog"]') === root && !el.matches(IGNORED);
}

function isLocked(el: Element) {
  return (el as HTMLInputElement).disabled === true || (el as HTMLInputElement).readOnly === true;
}

/**
 * Asks before a dialog is closed with typed text still in it, for every Modal and Drawer, with no work for the
 * caller. It compares each field the person changed with the value it had before they touched it, so these never ask:
 * an untouched form, a value typed and then put back, values the page filled in by itself, a form that was just saved
 * (a success message clears it), and the result screen after a save (it has no fields left).
 *
 * `override` lets a caller that knows better say yes or no itself.
 */
export function useUnsavedGuard(rootRef: RefObject<HTMLElement | null>, isOpen: boolean, onClose: () => void, override?: boolean) {
  const [asking, setAsking] = useState(false);
  const before = useRef(new Map<Element, string>());
  const edited = useRef(new Set<Element>());

  useEffect(() => {
    const root = rootRef.current;
    if (!isOpen || !root) return undefined;
    const start = before.current;
    const touched = edited.current;
    start.clear();
    touched.clear();

    // The "before" value of every field not changed yet. Taken again on each click or key press, so a value
    // that the page loaded after opening counts as the starting value.
    const remember = (event?: Event) => {
      for (const el of root.querySelectorAll(FIELD)) {
        // A field put back to its first value is untouched again, so a later value from the page does not count as typing.
        // Not on focus: our own pickers move the focus before their new value is drawn.
        if (event?.type !== "focusin" && touched.has(el) && readField(el) === (start.get(el) ?? "")) touched.delete(el);
        if (!touched.has(el) && isOwnField(el, root)) start.set(el, readField(el));
      }
    };
    const onEdit = (event: Event) => {
      const el = (event.target as Element | null)?.closest?.(FIELD);
      if (!el || !isOwnField(el, root)) return;
      if (!start.has(el)) start.set(el, "");
      touched.add(el);
    };
    const onClick = (event: Event) => {
      if ((event.target as Element | null)?.closest?.('[role="switch"]')) onEdit(event);
    };

    remember();
    const early = ["pointerdown", "keydown", "beforeinput", "focusin"];
    const edits = ["input", "change", EDIT_EVENT];
    early.forEach((name) => root.addEventListener(name, remember, true));
    edits.forEach((name) => root.addEventListener(name, onEdit, true));
    root.addEventListener("click", onClick, true);

    let seen = new Set(toastRegistry.get().map((item) => item.id));
    const stop = toastRegistry.subscribe((items) => {
      const saved = items.some((item) => item.variant === "success" && !seen.has(item.id));
      seen = new Set(items.map((item) => item.id));
      if (!saved) return;
      touched.clear();
      start.clear();
      remember();
    });
    return () => {
      early.forEach((name) => root.removeEventListener(name, remember, true));
      edits.forEach((name) => root.removeEventListener(name, onEdit, true));
      root.removeEventListener("click", onClick, true);
      stop();
      setAsking(false);
    };
  }, [isOpen, rootRef]);

  const hasUnsaved = useCallback(() => {
    if (override !== undefined) return override;
    const root = rootRef.current;
    if (!root) return false;
    const changed = Array.from(edited.current).filter((el) => readField(el) !== (before.current.get(el) ?? ""));
    if (changed.some((el) => root.contains(el) && !isLocked(el))) return true;
    // A later step hides the earlier fields but their text is still at risk. A result screen has no fields.
    const moreToFill = Array.from(root.querySelectorAll(FIELD)).some((el) => isOwnField(el, root) && !isLocked(el));
    return moreToFill && changed.some((el) => !root.contains(el));
  }, [override, rootRef]);

  /** Use for the X button, Escape and a click outside. */
  const requestClose = useCallback(() => {
    if (hasUnsaved()) setAsking(true);
    else onClose();
  }, [hasUnsaved, onClose]);
  const keepEditing = useCallback(() => setAsking(false), []);
  const discard = useCallback(() => {
    setAsking(false);
    onClose();
  }, [onClose]);

  return { asking, requestClose, keepEditing, discard };
}
