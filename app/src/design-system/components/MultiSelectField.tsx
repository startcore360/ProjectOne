import { useEffect, useMemo, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Icon } from "../../components/ui/Icon";
import { useFloatingPlacement } from "./useFloatingPlacement";

export type MultiSelectOption = { value: string; label: string };

/**
 * A field for picking several items, such as subjects or classes.
 * Chosen items show as chips inside the field and leave the list, so the list only shows what is left.
 * Type in the field to search.
 * Enter ticks the first match, Backspace in an empty field removes the last chip, Esc closes the list.
 * `max` caps how many can be chosen: the list closes when the cap is reached, and trying to add more turns the
 * field red with "Only N allowed". The arrow opens and closes the list.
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
}) {
  const [open, setOpen] = useState(false);
  // Set when the person tries to add past `max`; cleared once they remove one.
  const [overLimit, setOverLimit] = useState(false);
  const full = max !== undefined && selected.length >= max;
  const limitError = overLimit && full ? `Only ${max} allowed. Remove one to add another.` : "";
  const [query, setQuery] = useState("");
  const box = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const control = useRef<HTMLDivElement>(null);
  const panel = useRef<HTMLDivElement>(null);
  const place = useFloatingPlacement(control, open && !disabled, { maxHeight: 320 });
  const chosen = useMemo(() => new Set(selected), [selected]);
  const shown = options.filter((o) => !chosen.has(o.value) && o.label.toLowerCase().includes(query.trim().toLowerCase()));
  const chips = options.filter((o) => chosen.has(o.value));
  const listId = `${id}-list`;
  const fullNote = full && !limitError ? `${max} of ${max} chosen, the most allowed.` : "";
  const hintText = limitError || hint || fullNote;
  const hintId = hintText ? `${id}-hint` : undefined;

  // Adds values, but never past `max`: refused additions show the red limit message instead.
  // Returns true while there is still room for more.
  const add = (values: string[]): boolean => {
    const next = [...new Set([...selected, ...values])];
    if (max !== undefined && next.length > max) {
      setOverLimit(true);
      setOpen(false);
      if (selected.length < max) onChange(next.slice(0, max));
      return false;
    }
    onChange(next);
    if (max !== undefined && next.length >= max) {
      setOpen(false);
      return false;
    }
    return true;
  };
  const remove = (next: string[]) => {
    setOverLimit(false);
    onChange(next);
  };
  // Opening a full field does not show the list; it explains the limit.
  const openList = () => {
    if (full) {
      setOverLimit(true);
      return;
    }
    setOpen(true);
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

  const toggle = (value: string) =>
    chosen.has(value) ? remove(selected.filter((v) => v !== value)) : add([value]);

  return (
    <div className="eds-field">
      <label htmlFor={id}>
        {label} {required && <span>(Required)</span>}
      </label>
      <div
        className="eds-multiselect"
        ref={box}
        onBlur={(event) => {
          const next = event.relatedTarget as Node | null;
          if (!box.current?.contains(next) && !panel.current?.contains(next)) setOpen(false);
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
          {chips.map((chip) => (
            <span key={chip.value} className="eds-multiselect__chip">
              {chip.label}
              <button
                type="button"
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
          <input
            ref={input}
            id={id}
            className="eds-multiselect__input"
            role="combobox"
            aria-expanded={open}
            aria-controls={listId}
            aria-autocomplete="list"
            aria-describedby={hintId}
            aria-invalid={limitError ? true : undefined}
            autoComplete="off"
            disabled={disabled}
            placeholder={chips.length === 0 ? placeholder : ""}
            value={query}
            onFocus={() => !full && setOpen(true)}
            onChange={(event) => {
              setQuery(event.target.value);
              openList();
            }}
            onKeyDown={(event) => {
              if (event.key === "Escape") {
                setOpen(false);
              } else if (event.key === "Enter") {
                event.preventDefault();
                if (shown[0]) {
                  add([shown[0].value]);
                  setQuery("");
                }
              } else if (event.key === "Backspace" && query === "" && selected.length > 0) {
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
                onClick={() => add(shown.map((o) => o.value))}
                disabled={shown.length === 0}
              >
                {query.trim() ? "Select shown" : "Select all"}
              </button>
              <button type="button" onClick={() => remove([])} disabled={selected.length === 0}>
                Clear
              </button>
              <span>{max !== undefined ? `${selected.length} of ${max} chosen` : `${selected.length} chosen`}</span>
            </div>
            <ul className="eds-multiselect__list" id={listId} role="listbox" aria-multiselectable="true" aria-label={label}>
              {options.length === 0 && <li className="eds-multiselect__empty">{emptyText}</li>}
              {options.length > 0 && shown.length === 0 && (
                <li className="eds-multiselect__empty">
                  {query.trim() ? `No match for “${query}”.` : "Everything is chosen."}
                </li>
              )}
              {shown.map((o) => (
                <li
                  key={o.value}
                  role="option"
                  aria-selected={false}
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => {
                    setQuery("");
                    // Back to typing only while more can be added; at the limit the list stays closed.
                    if (add([o.value])) input.current?.focus();
                  }}
                >
                  {o.label}
                </li>
              ))}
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
