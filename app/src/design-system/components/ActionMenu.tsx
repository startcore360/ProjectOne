import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import Button from "./Button";
import { Icon } from "../../components/ui/Icon";
import { useFloatingPlacement } from "./useFloatingPlacement";

export type ActionMenuItem = {
  label: string;
  onSelect: () => void;
  disabled?: boolean;
  /** Draw a thin line above this item, to start a new group. */
  separated?: boolean;
};

/**
 * One button that opens a short list of actions: use it to keep a page header to one main button plus a few menus.
 * Closes on a choice, on Esc and when you click elsewhere. Arrow keys move between items.
 * The list is drawn on top of the page (useFloatingPlacement), so a table or modal never cuts it off; it opens
 * towards the side with room and flips up near the bottom of the screen.
 */
export function ActionMenu({ label, items, align = "end" }: { label: string; items: ActionMenuItem[]; align?: "start" | "end" }) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const listId = useId();
  const listRef = useRef<HTMLDivElement>(null);
  const place = useFloatingPlacement(rootRef, open, { minWidth: 224, align, maxHeight: 360 });

  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (event: PointerEvent) => {
      const target = event.target as Node;
      if (!rootRef.current?.contains(target) && !listRef.current?.contains(target)) setOpen(false);
    };
    // Capture phase: a page element that stops the click from bubbling must not keep the list open.
    document.addEventListener("pointerdown", onPointer, true);
    return () => document.removeEventListener("pointerdown", onPointer, true);
  }, [open]);

  const visible = items.filter(Boolean);
  if (visible.length === 0) return null;

  const onKeyDown = (event: React.KeyboardEvent) => {
    if (event.key === "Escape") {
      if (!open) return;
      // The list only, not the dialog around it.
      event.preventDefault(); event.stopPropagation(); setOpen(false); rootRef.current?.querySelector<HTMLElement>("[aria-haspopup]")?.focus(); return; }
    if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    const buttons = Array.from(listRef.current?.querySelectorAll<HTMLButtonElement>("[role=menuitem]:not(:disabled)") ?? []);
    if (buttons.length === 0) return;
    event.preventDefault();
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const next = event.key === "ArrowDown" ? (index + 1) % buttons.length : (index - 1 + buttons.length) % buttons.length;
    buttons[next].focus();
  };

  return (
    <div className="app-action-menu" ref={rootRef} onKeyDown={onKeyDown}
      onBlur={(event) => {
        const next = event.relatedTarget as Node | null;
        if (!rootRef.current?.contains(next) && !listRef.current?.contains(next)) setOpen(false);
      }}>
      <Button variant="secondary" aria-haspopup="menu" aria-expanded={open} aria-controls={listId} onClick={() => setOpen((value) => !value)}>
        {label}<Icon name="chevron-down" size={14} />
      </Button>
      {open && place && createPortal(
        <div id={listId} ref={listRef} role="menu" className="app-action-menu__list"
          style={{ left: place.left, width: place.width, top: place.top, bottom: place.bottom, maxHeight: place.maxHeight }}>
          {visible.map((item) => (
            <button key={item.label} type="button" role="menuitem" disabled={item.disabled}
              className={"app-action-menu__item" + (item.separated ? " has-separator" : "")}
              onClick={() => { setOpen(false); item.onSelect(); }}>
              {item.label}
            </button>
          ))}
        </div>,
        document.body,
      )}
    </div>
  );
}

export default ActionMenu;
