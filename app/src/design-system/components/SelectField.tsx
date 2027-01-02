import { createPortal } from "react-dom";
import { Children, isValidElement, useEffect, useRef, useState, type ChangeEvent, type KeyboardEvent, type ReactElement } from "react";
import type { ReactNode, SelectHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import { useFloatingPlacement } from "./useFloatingPlacement";
import { useFieldValidation } from "./useFieldValidation";
import { announceEdit } from "./useUnsavedGuard";

export type SelectOption = {
  value: string | number;
  label: string;
  disabled?: boolean;
};

export type SelectFieldProps = SelectHTMLAttributes<HTMLSelectElement> & {
  label: string;
  id: string;
  hint?: string;
  error?: string;
  fieldName?: string;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
  options?: SelectOption[];
  /** When there is only one real choice, select it and hide the field (for example, the only school). */
  autoSingle?: boolean;
  children?: ReactNode;
};

type Choice = { value: string; label: string; disabled?: boolean };

/** Phones and touch screens: the system list pops up at the screen bottom and cannot be styled, so we draw our own. */
function useCompactScreen(): boolean {
  const query = "(max-width: 640px), (pointer: coarse)";
  const read = () => typeof window !== "undefined" && typeof window.matchMedia === "function" && window.matchMedia(query).matches;
  const [compact, setCompact] = useState(read);
  useEffect(() => {
    if (typeof window === "undefined" || typeof window.matchMedia !== "function") return;
    const list = window.matchMedia(query);
    const update = () => setCompact(list.matches);
    list.addEventListener?.("change", update);
    return () => list.removeEventListener?.("change", update);
  }, []);
  return compact;
}

function readChoices(options: SelectOption[] | undefined, children: ReactNode): Choice[] | null {
  if (options) return options.map((o) => ({ value: String(o.value), label: o.label, disabled: o.disabled }));
  const out: Choice[] = [];
  for (const child of Children.toArray(children)) {
    if (!isValidElement(child) || child.type !== "option") return null;
    const props = child.props as { value?: unknown; disabled?: boolean; children?: ReactNode };
    const label = Children.toArray(props.children).join("");
    out.push({ value: String(props.value ?? label), label, disabled: props.disabled });
  }
  return out;
}

/** A button plus a list that opens right under the field, like the app's other menus. The real <select> stays for forms. */
function MenuSelect({ id, choices, value, disabled, onChange, describedBy, invalid }: {
  id: string; choices: Choice[]; value: string; disabled?: boolean;
  onChange?: (e: ChangeEvent<HTMLSelectElement>) => void; describedBy?: string; invalid: boolean;
}) {
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);
  const box = useRef<HTMLDivElement>(null);
  const listRef = useRef<HTMLUListElement>(null);
  // The list is drawn on top of the page, placed from the button's position; it flips up when there is no room below.
  const place = useFloatingPlacement(box, open);
  const selected = choices.find((c) => c.value === value);
  useEffect(() => {
    if (!open) return;
    const away = (e: PointerEvent) => {
      const t = e.target as Node;
      if (!box.current?.contains(t) && !listRef.current?.contains(t)) setOpen(false);
    };
    document.addEventListener("pointerdown", away);
    return () => document.removeEventListener("pointerdown", away);
  }, [open]);
  useEffect(() => {
    if (open && place) listRef.current?.querySelector<HTMLElement>('[aria-selected="true"]')?.scrollIntoView?.({ block: "nearest" });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, place === null]);
  const pick = (choice: Choice) => {
    if (choice.disabled) return;
    setOpen(false);
    onChange?.({ target: { value: choice.value }, currentTarget: { value: choice.value } } as unknown as ChangeEvent<HTMLSelectElement>);
    // The hidden <select> beside the button carries the value.
    announceEdit(box.current?.parentElement?.querySelector("select"));
  };
  const keys = (e: KeyboardEvent) => {
    // With the list open, Escape closes the list only, not the dialog around it.
    if (e.key === "Escape") { if (open) { e.preventDefault(); e.stopPropagation(); setOpen(false); } return; }
    if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      e.preventDefault();
      if (!open) { setActive(Math.max(0, choices.findIndex((c) => c.value === value))); setOpen(true); return; }
      setActive((i) => Math.min(choices.length - 1, Math.max(0, i + (e.key === "ArrowDown" ? 1 : -1))));
    } else if (e.key === "Enter" && open) {
      e.preventDefault();
      if (choices[active]) pick(choices[active]);
    }
  };
  return (
    <div className="eds-menuselect" ref={box} onKeyDown={keys}>
      <button type="button" id={id} className="eds-menuselect__button" disabled={disabled} aria-haspopup="listbox"
        aria-expanded={open} aria-describedby={describedBy} aria-invalid={invalid}
        onClick={() => { setActive(Math.max(0, choices.findIndex((c) => c.value === value))); setOpen((v) => !v); }}>
        <span>{selected?.label ?? ""}</span>
        <Icon name="chevron-down" size={18} />
      </button>
      {open && place && createPortal(
        <ul ref={listRef} className="eds-menuselect__list" role="listbox" aria-labelledby={id}
          style={{ left: place.left, width: place.width, top: place.top, bottom: place.bottom, maxHeight: place.maxHeight }}>
          {choices.map((c, i) => (
            <li key={c.value} role="option" aria-selected={c.value === value} aria-disabled={c.disabled || undefined}
              data-active={i === active || undefined} onClick={() => pick(c)} onMouseEnter={() => setActive(i)}>
              {c.label}
            </li>
          ))}
        </ul>,
        document.body,
      )}
    </div>
  );
}

export default function SelectField({
  label,
  id,
  required,
  hint,
  error,
  options,
  children,
  autoSingle,
  fieldName,
  setFieldError,
  clearFieldError,
  onBlur: callerOnBlur,
  onInvalid: callerOnInvalid,
  "aria-describedby": callerDescribedBy,
  "aria-invalid": callerInvalid,
  ...props
}: SelectFieldProps) {
  const { wrapRef, shownError, onValueChange, onValueBlur, onInvalid: handleInvalid } = useFieldValidation({
    id,
    targetField: fieldName || props.name || id,
    label,
    required,
    value: props.value,
    error,
    setFieldError,
    clearFieldError,
    constraints: {},
  });
  const callerOnChange = props.onChange;
  const rest: SelectHTMLAttributes<HTMLSelectElement> = {
    ...props,
    onChange: (e: ChangeEvent<HTMLSelectElement>) => {
      onValueChange(e.target.value);
      callerOnChange?.(e);
    },
    onBlur: (e) => {
      onValueBlur(typeof props.value === "string" ? props.value : e.target.value);
      callerOnBlur?.(e);
    },
    onInvalid: (e) => {
      handleInvalid(e);
      callerOnInvalid?.(e);
    },
  };
  const choices = autoSingle
    ? (options ? options.map((o) => ({ value: String(o.value), disabled: o.disabled }))
        : Children.toArray(children).filter((c): c is ReactElement<{ value?: unknown; disabled?: boolean }> => isValidElement(c))
            .map((c) => ({ value: String(c.props.value ?? ""), disabled: c.props.disabled })))
      .filter((choice) => choice.value !== "" && !choice.disabled)
    : [];
  const only = choices.length === 1 ? choices[0].value : null;
  const { value } = props;
  const onChange = callerOnChange;
  useEffect(() => {
    if (only !== null && String(value ?? "") !== only) {
      onChange?.({ target: { value: only }, currentTarget: { value: only } } as unknown as ChangeEvent<HTMLSelectElement>);
    }
    // The change handler is often recreated on every render; only the choice and value matter here.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [only, value]);
  const hasAsterisk = label.includes("*");
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = shownError ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  const compact = useCompactScreen();
  const menuChoices = compact ? readChoices(options, children) : null;
  return (
    <div className="eds-field" ref={wrapRef} hidden={only !== null}>
      <label htmlFor={id}>
        {label} {required && !hasAsterisk && <span>(Required)</span>}
      </label>
      {menuChoices && (
        <MenuSelect id={id} choices={menuChoices} value={String(rest.value ?? rest.defaultValue ?? menuChoices[0]?.value ?? "")}
          disabled={rest.disabled} onChange={rest.onChange} describedBy={describedBy} invalid={Boolean(shownError) || Boolean(callerInvalid)} />
      )}
      <select
        id={menuChoices ? undefined : id}
        required={required}
        hidden={Boolean(menuChoices)}
        {...rest}
        aria-describedby={describedBy}
        aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
      >
        {options
          ? options.map((opt) => (
              <option key={String(opt.value)} value={opt.value} disabled={opt.disabled}>
                {opt.label}
              </option>
            ))
          : children}
      </select>
      {hint && (
        <p id={hintId} className="eds-field__hint">
          <Icon name="info" size={14} /> {hint}
        </p>
      )}
      {shownError ? (
        <p id={errorId} className="eds-field__error" role="alert">{shownError}</p>
      ) : (
        <p className="eds-field__error-placeholder" aria-hidden="true">&nbsp;</p>
      )}
    </div>
  );
}
