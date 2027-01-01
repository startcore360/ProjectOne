import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import { useFloatingPlacement } from "./useFloatingPlacement";
import { announceEdit } from "./useUnsavedGuard";

export type MultiSelectOption = { value: string; label: string };

/** Chips shown while the field is at rest; the rest fold into "+N more". All show while it is in use. */
const RESTING_CHIPS = 3;

/**
 * A field for picking several items, such as subjects or classes (WAI-ARIA combobox with a multi-select listbox).
 * Chosen items show as chips inside the field and stay in the list with a tick, so clicking an item ticks or unticks it
 * and the list stays open. Type in the field to search.
 * Keys: Up/Down move through the list (wrapping), Home/End jump to the ends, Enter (or Space while the search is empty)
 * ticks or unticks the highlighted item, Esc closes the list, Tab closes it and moves on, Backspace in an empty field
 * removes the last chip.
 * At rest (not focused, list closed) only the first 3 chips show, then "+N more"; in use, all chips show and wrap.
 * `max` caps how many can be chosen: the list closes when the cap is reached, other items are disabled while full,
 * and trying to add more turns the field red with "Only N allowed". The arrow opens and closes the list.
 * The list is drawn on top of the page (useFloatingPlacement), so a modal or table never cuts it off.
 */
export default function MultiSelectField({
  id,
  label,
  options,
  selected,
  onChange,
  placeholder = "Type to search",
  emptyText = "Nothing to choose yet.",
  required,
  disabled,
  hint,
  max,
  className,
}: {
  id: string;
  label: string;
  options: MultiSelectOption[];
  selected: string[];
  onChange: (next: string[]) => void;
  placeholder?: string;
  emptyText?: string;
  required?: boolean;
  disabled?: boolean;
  hint?: string;
  /** Most items that may be chosen. */
  max?: number;
  /** Extra class on the outer field, e.g. `app-form-grid__full` to take a whole form-grid row. */
  className?: string;
}) {
  const [open, setOpen] = useState(false);
  // True while focus is anywhere in the field or its list: all chips show.
  const [inUse, setInUse] = useState(false);
  // Set when the person tries to add past `max`; cleared once they remove one.
  const [overLimit, setOverLimit] = useState(false);
  const full = max !== undefined && selected.length >= max;
  const limitError = overLimit && full ? `Only ${max} allowed. Remove one to add another.` : "";
  const [query, setQuery] = useState("");
  // The highlighted option (keyboard), by value so it survives filtering.
  const [activeValue, setActiveValue] = useState<string | null>(null);
  const box = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const control = useRef<HTMLDivElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  const place = useFloatingPlacement(control, open && !disabled, { maxHeight: 320 });
  const chosen = useMemo(() => new Set(selected), [selected]);
  const needle = query.trim().toLowerCase();
  const shown = options.filter((o) => o.label.toLowerCase().includes(needle));
  const chips = options.filter((o) => chosen.has(o.value));
  const collapsed = !open && !inUse && chips.length > RESTING_CHIPS;
  const visibleChips = collapsed ? chips.slice(0, RESTING_CHIPS) : chips;
  const hiddenCount = chips.length - visibleChips.length;
  const listId = `${id}-list`;
  const optionId = (value: string) => `${id}-opt-${options.findIndex((o) => o.value === value)}`;
  const activeIndex = shown.findIndex((o) => o.value === activeValue);
  const activeId = open && activeIndex >= 0 ? optionId(shown[activeIndex].value) : undefined;
  const unchosenShown = shown.filter((o) => !chosen.has(o.value));
  const fullNote = full && !limitError ? `${max} of ${max} chosen, the most allowed.` : "";
  const hintText = limitError || hint || fullNote;
  const hintId = hintText ? `${id}-hint` : undefined;

  const change = (next: string[]) => {
    announceEdit(box.current);
    onChange(next);
  };

  // Adds values, but never past `max`: refused additions show the red limit message instead.
  // Returns true while there is still room for more.
  const add = (values: string[]): boolean => {
    const next = [...new Set([...selected, ...values])];
    if (max !== undefined && next.length > max) {
      setOverLimit(true);
      setOpen(false);
      if (selected.length < max) change(next.slice(0, max));
      return false;
    }
    change(next);
    if (max !== undefined && next.length >= max) {
      setOpen(false);
      return false;
    }
    return true;
  };
  const remove = (next: string[]) => {
    setOverLimit(false);
    change(next);
  };
  // Opening a full field does not show the list; it explains the limit.
  const openList = () => {
    if (full) {
      setOverLimit(true);
      return false;
    }
    setOpen(true);
    return true;
  };

  useEffect(() => {
    if (!open) return undefined;
    const onPointer = (event: PointerEvent) => {
      const target = event.target as Node;
      if (!box.current?.contains(target) && !panel.current?.contains(target)) setOpen(false);
    };
    // Capture phase: a page element that stops the click from bubbling must not keep the list open.
    document.addEventListener("pointerdown", onPointer, true);
    return () => document.removeEventListener("pointerdown", onPointer, true);
  }, [open]);

  // Keep the highlighted option in view while moving with the keys.
  useEffect(() => {
    if (!activeId) return;
    document.getElementById(activeId)?.scrollIntoView?.({ block: "nearest" });
  }, [activeId]);

  const toggle = (value: string) =>
    chosen.has(value) ? remove(selected.filter((v) => v !== value)) : add([value]);

  // Ticks or unticks an option from the list. An unticked option cannot be added while the field is full.
  // Returns true while the list stays open (false once the cap is reached).
  const pick = (value: string): boolean => {
    if (!chosen.has(value) && full) {
      setOverLimit(true);
      return false;
    }
    setQuery("");
    setActiveValue(value);
    if (chosen.has(value)) {
      remove(selected.filter((v) => v !== value));
      return true;
    }
    return add([value]);
  };

  // Moves the highlight by `step` (wrapping), or to an end with "first"/"last". Opens the list if closed.
  const moveActive = (to: number | "first" | "last") => {
    if (!open) {
      if (!openList()) return;
    }
    if (shown.length === 0) return;
    let next: number;
    if (to === "first") next = 0;
    else if (to === "last") next = shown.length - 1;
    else if (!open || activeIndex < 0) next = to > 0 ? 0 : shown.length - 1;
    else next = (activeIndex + to + shown.length) % shown.length;
    setActiveValue(shown[next].value);
  };

  return (
    <div className={className ? `eds-field ${className}` : "eds-field"}>
      <label htmlFor={id}>
        {label} {required && <span>(Required)</span>}
      </label>
      <div
        className="eds-multiselect"
        data-edit-value={selected.join(",")}
        ref={box}
        onFocus={() => setInUse(true)}
        onBlur={(event) => {
          const next = event.relatedTarget as Node | null;
          if (!box.current?.contains(next) && !panel.current?.contains(next)) {
            setOpen(false);
            setInUse(false);
          }
        }}
      >
        <div
          ref={control}
          className="eds-multiselect__control"
          data-open={open || undefined}
          data-disabled={disabled || undefined}
          data-invalid={limitError ? true : undefined}
          onClick={(event) => {
            if (disabled) return;
            // The arrow toggles; anywhere else in the field opens.
            if ((event.target as Element).closest(".eds-multiselect__toggle") && open) {
              setOpen(false);
              return;
            }
            input.current?.focus();
            openList();
          }}
        >
          {visibleChips.map((chip) => (
            <span key={chip.value} className="eds-multiselect__chip">
              {chip.label}
              <button
                type="button"
                className="eds-multiselect__chip-remove"
                aria-label={`Remove ${chip.label}`}
                disabled={disabled}
                onClick={(event) => {
                  event.stopPropagation();
                  toggle(chip.value);
                }}
              >
                <Icon name="x" size={12} />
              </button>
            </span>
          ))}
          {hiddenCount > 0 && (
            <span className="eds-multiselect__chip eds-multiselect__more">
              <span aria-hidden="true">+{hiddenCount} more</span>
              <span className="visually-hidden">and {hiddenCount} more selected</span>
            </span>
          )}
          <input
            ref={input}
            id={id}
            className="eds-multiselect__input"
            role="combobox"
            aria-expanded={open}
            aria-controls={listId}
            aria-autocomplete="list"
            aria-activedescendant={activeId}
            aria-describedby={hintId}
            aria-invalid={limitError ? true : undefined}
            autoComplete="off"
            disabled={disabled}
            placeholder={chips.length === 0 ? placeholder : ""}
            value={query}
            onFocus={() => !full && setOpen(true)}
            onChange={(event) => {
              const value = event.target.value;
              setQuery(value);
              // Typing highlights the first match, so Enter picks it.
              const first = options.find((o) => o.label.toLowerCase().includes(value.trim().toLowerCase()));
              setActiveValue(first ? first.value : null);
              openList();
            }}
            onKeyDown={(event) => {
              const key = event.key;
              if (key === "ArrowDown" || key === "ArrowUp") {
                event.preventDefault();
                moveActive(key === "ArrowDown" ? 1 : -1);
              } else if ((key === "Home" || key === "End") && open) {
                event.preventDefault();
                moveActive(key === "Home" ? "first" : "last");
              } else if (key === "Escape") {
                // With the list open, Escape closes the list only, not the dialog around it.
                if (open) {
                  event.preventDefault();
                  event.stopPropagation();
                }
                setOpen(false);
              } else if (key === "Tab") {
                setOpen(false);
              } else if (key === "Enter" || (key === " " && query === "" && open)) {
                event.preventDefault();
                if (!open) {
                  openList();
                  return;
                }
                const target = activeIndex >= 0 ? shown[activeIndex] : query.trim() ? shown[0] : undefined;
                if (target) pick(target.value);
              } else if (key === "Backspace" && query === "" && selected.length > 0) {
                remove(selected.slice(0, -1));
              }
            }}
          />
          <span className="eds-multiselect__toggle" aria-hidden="true">
            <Icon name="chevron-down" size={18} className="eds-multiselect__chevron" />
          </span>
        </div>
        {open && !disabled && place && createPortal(
          <div
            ref={panel}
            className="eds-multiselect__panel"
            style={{ left: place.left, width: place.width, top: place.top, bottom: place.bottom, maxHeight: place.maxHeight }}
          >
            <div className="eds-multiselect__actions">
              <button
                type="button"
                onClick={() => add(unchosenShown.map((o) => o.value))}
                disabled={unchosenShown.length === 0 || full}
              >
                {needle ? "Select shown" : "Select all"}
              </button>
              <button type="button" onClick={() => remove([])} disabled={selected.length === 0}>
                Clear all
              </button>
              <span>{max !== undefined ? `${selected.length} of ${max} chosen` : `${selected.length} chosen`}</span>
            </div>
            <ul className="eds-multiselect__list" id={listId} role="listbox" aria-multiselectable="true" aria-label={label}>
              {options.length === 0 && <li className="eds-multiselect__empty">{emptyText}</li>}
              {options.length > 0 && shown.length === 0 && (
                <li className="eds-multiselect__empty">{`No match for “${query}”.`}</li>
              )}
              {shown.map((o) => {
                const isChosen = chosen.has(o.value);
                const blocked = full && !isChosen;
                return (
                  <li
                    key={o.value}
                    id={optionId(o.value)}
                    role="option"
                    aria-selected={isChosen}
                    aria-disabled={blocked || undefined}
                    data-active={o.value === activeValue || undefined}
                    onMouseDown={(event) => event.preventDefault()}
                    onClick={() => {
                      // Back to typing only while the list stays open; at the limit it stays closed.
                      if (!blocked && pick(o.value)) input.current?.focus();
                    }}
                  >
                    <span className="eds-multiselect__tick" aria-hidden="true" />
                    <span className="eds-multiselect__option-label">{o.label}</span>
                  </li>
                );
              })}
            </ul>
          </div>,
          document.body,
        )}
      </div>
      {hintText && (
        <span id={hintId} className={limitError ? "eds-field__error" : "eds-field__hint"} role={limitError ? "alert" : undefined}>
          {hintText}
        </span>
      )}
    </div>
  );
}
