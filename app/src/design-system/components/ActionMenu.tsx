import { useEffect, useId, useRef, useState } from "react";
import Button from "./Button";
import { Icon } from "../../components/ui/Icon";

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
 */
export function ActionMenu({ label, items, align = "end" }: { label: string; items: ActionMenuItem[]; align?: "start" | "end" }) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);
  const listId = useId();

  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (event: MouseEvent) => { if (!rootRef.current?.contains(event.target as Node)) setOpen(false); };
    document.addEventListener("mousedown", onPointer);
    return () => document.removeEventListener("mousedown", onPointer);
  }, [open]);

  const visible = items.filter(Boolean);
  if (visible.length === 0) return null;

  const onKeyDown = (event: React.KeyboardEvent) => {
    if (event.key === "Escape") { setOpen(false); rootRef.current?.querySelector<HTMLElement>("[aria-haspopup]")?.focus(); return; }
    if (event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    const buttons = Array.from(rootRef.current?.querySelectorAll<HTMLButtonElement>("[role=menuitem]:not(:disabled)") ?? []);
    if (buttons.length === 0) return;
    event.preventDefault();
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const next = event.key === "ArrowDown" ? (index + 1) % buttons.length : (index - 1 + buttons.length) % buttons.length;
    buttons[next].focus();
  };

  return (
    <div className="app-action-menu" ref={rootRef} onKeyDown={onKeyDown}>
      <Button variant="secondary" aria-haspopup="menu" aria-expanded={open} aria-controls={listId} onClick={() => setOpen((value) => !value)}>
        {label}<Icon name="chevron-down" size={14} />
      </Button>
      {open && (
        <div id={listId} role="menu" className={"app-action-menu__list" + (align === "start" ? " app-action-menu__list--start" : "")}>
          {visible.map((item) => (
            <button key={item.label} type="button" role="menuitem" disabled={item.disabled}
              className={"app-action-menu__item" + (item.separated ? " has-separator" : "")}
              onClick={() => { setOpen(false); item.onSelect(); }}>
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

export default ActionMenu;
