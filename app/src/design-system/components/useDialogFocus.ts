import { useEffect, useLayoutEffect, useRef, type RefObject } from "react";

export const FOCUSABLE_SELECTOR =
  'a[href], button:not([disabled]), textarea:not([disabled]), input:not([disabled]), select:not([disabled]), summary, [tabindex]:not([tabindex="-1"])';

/** Open dialogs, oldest first. Only the last one listens to the keyboard. */
const openDialogs: symbol[] = [];

/** False for anything the Tab key skips: hidden parts, closed "More details", and the unchosen options of a radio group. */
function canTabTo(el: HTMLElement): boolean {
  if (el.closest("[hidden], [inert]")) return false;
  const closed = el.closest("details:not([open])");
  if (closed && !(el.tagName === "SUMMARY" && el.parentElement === closed && !closed.parentElement?.closest("details:not([open])"))) return false;
  // Not every environment has it (the test browser does not); without it the checks above are enough.
  if (typeof el.checkVisibility === "function" && !el.checkVisibility({ visibilityProperty: true })) return false;
  if (el instanceof HTMLInputElement && el.type === "radio" && el.name && !el.checked) {
    const group = (el.form ?? el.ownerDocument).querySelectorAll<HTMLInputElement>('input[type="radio"]');
    if (Array.from(group).some((other) => other.name === el.name && other.checked && other.form === el.form)) return false;
  }
  return true;
}

function tabStops(container: HTMLElement): HTMLElement[] {
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)).filter(canTabTo);
}

const BODY = ".app-modal__body, .eds-drawer__body";
const FIRST_FIELD = 'input:not([disabled]):not([readonly]), textarea:not([disabled]):not([readonly]), select:not([disabled]), button.eds-menuselect__button:not([disabled])';

/**
 * Where the cursor goes when a dialog opens: the first field; with no field, the first footer button (Cancel, the
 * safe one); otherwise the dialog itself. Touch screens keep it on the dialog, so the keyboard does not jump up.
 */
function firstFocus(container: HTMLElement): HTMLElement {
  const touch = typeof window.matchMedia === "function" && window.matchMedia("(pointer: coarse)")?.matches;
  const body = container.querySelector<HTMLElement>(BODY);
  const field = body ? Array.from(body.querySelectorAll<HTMLElement>(FIRST_FIELD)).find(canTabTo) : undefined;
  if (field) {
    // A multi-select opens its list when focused, which would cover the form.
    return touch || field.closest(".eds-multiselect") ? container : field;
  }
  const footer = container.querySelectorAll<HTMLElement>(
    ".app-modal__footer button:not([disabled]), .eds-drawer__footer button:not([disabled])",
  );
  return Array.from(footer).find(canTabTo) ?? (body ? container : (tabStops(container)[0] ?? container));
}

/**
 * Shared focus handling for every dialog-like surface (Modal, Drawer):
 * - Escape calls `onClose`, for the top dialog only, and not when a list or calendar inside it used the key;
 * - Tab / Shift+Tab stay inside the container;
 * - focus moves to the first field when it opens and returns to the previously focused element when it closes.
 */
export function useDialogFocus(
  containerRef: RefObject<HTMLElement | null>,
  isOpen: boolean,
  onClose: () => void,
) {
  // Kept in a ref: a new onClose on every render must not move this dialog to the top again.
  const closeRef = useRef(onClose);
  useLayoutEffect(() => {
    closeRef.current = onClose;
  });

  useEffect(() => {
    if (!isOpen) return;
    const me = Symbol("dialog");
    openDialogs.push(me);

    const handleKeyDown = (e: KeyboardEvent) => {
      if (openDialogs[openDialogs.length - 1] !== me) return;
      if (e.key === "Escape") {
        if (e.defaultPrevented) return;
        // Handled: a menu or a dialog behind this one must not act on the same key press.
        e.preventDefault();
        closeRef.current();
        return;
      }
      const container = containerRef.current;
      if (e.key !== "Tab" || !container) return;

      const focusable = tabStops(container);
      if (focusable.length === 0) {
        e.preventDefault();
        container.focus();
        return;
      }

      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const active = document.activeElement as HTMLElement | null;
      const inside = Boolean(active && container.contains(active));

      if (e.shiftKey && (!inside || active === first || active === container)) {
        e.preventDefault();
        last.focus();
      } else if (!e.shiftKey && (!inside || active === last)) {
        e.preventDefault();
        first.focus();
      }
    };

    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("keydown", handleKeyDown);
      openDialogs.splice(openDialogs.indexOf(me), 1);
    };
  }, [containerRef, isOpen]);

  useEffect(() => {
    if (!isOpen) return;
    const container = containerRef.current;
    const active = document.activeElement as HTMLElement | null;
    // A field with autoFocus already has the cursor: leave it there.
    if (container && !container.contains(active)) firstFocus(container).focus({ preventScroll: true });

    return () => {
      active?.focus();
    };
  }, [containerRef, isOpen]);
}
