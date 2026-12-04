import { Children, isValidElement, useEffect, type ChangeEvent, type ReactElement } from "react";
import type { ReactNode, SelectHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";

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
  options?: SelectOption[];
  /** When there is only one real choice, select it and hide the field (for example, the only school). */
  autoSingle?: boolean;
  children?: ReactNode;
};

export default function SelectField({
  label,
  id,
  required,
  hint,
  error,
  options,
  children,
  autoSingle,
  "aria-describedby": callerDescribedBy,
  "aria-invalid": callerInvalid,
  ...rest
}: SelectFieldProps) {
  const choices = autoSingle
    ? (options ? options.map((o) => ({ value: String(o.value), disabled: o.disabled }))
        : Children.toArray(children).filter((c): c is ReactElement<{ value?: unknown; disabled?: boolean }> => isValidElement(c))
            .map((c) => ({ value: String(c.props.value ?? ""), disabled: c.props.disabled })))
      .filter((choice) => choice.value !== "" && !choice.disabled)
    : [];
  const only = choices.length === 1 ? choices[0].value : null;
  const { value, onChange } = rest;
  useEffect(() => {
    if (only !== null && String(value ?? "") !== only) {
      onChange?.({ target: { value: only }, currentTarget: { value: only } } as unknown as ChangeEvent<HTMLSelectElement>);
    }
    // The change handler is often recreated on every render; only the choice and value matter here.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [only, value]);
  const hasAsterisk = label.includes("*");
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = error ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  return (
    <div className="eds-field" hidden={only !== null}>
      <label htmlFor={id}>
        {label} {required && !hasAsterisk && <span>(Required)</span>}
      </label>
      <select
        id={id}
        required={required}
        {...rest}
        aria-describedby={describedBy}
        aria-invalid={Boolean(error) || Boolean(callerInvalid)}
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
      {error ? (
        <p id={errorId} className="eds-field__error" role="alert">{error}</p>
      ) : (
        <p className="eds-field__error-placeholder" aria-hidden="true">&nbsp;</p>
      )}
    </div>
  );
}
