import type { InputHTMLAttributes, ReactNode } from "react";
import { cn } from "../../lib/utils";

export type RadioProps = Omit<InputHTMLAttributes<HTMLInputElement>, "type"> & {
  id: string;
  label: ReactNode;
  hint?: ReactNode;
};

/** One radio button with its label (and optional hint), styled like CheckboxField. */
export function Radio({ id, label, hint, className, "aria-describedby": callerDescribedBy, ...rest }: RadioProps) {
  const hintId = hint ? `${id}-hint` : undefined;
  const describedBy = [hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;
  return (
    <div className={cn("eds-radio", className)}>
      <input id={id} type="radio" {...rest} aria-describedby={describedBy} />
      <label htmlFor={id}>
        <span>{label}</span>
        {hint ? (
          <span id={hintId} className="eds-field__hint">
            {hint}
          </span>
        ) : null}
      </label>
    </div>
  );
}

export interface RadioOption {
  value: string;
  label: ReactNode;
  hint?: ReactNode;
  disabled?: boolean;
}

export interface RadioGroupProps {
  /** Shared `name` for the inputs; also the base of their ids. */
  name: string;
  label: ReactNode;
  options: RadioOption[];
  value: string | null | undefined;
  onChange: (value: string) => void;
  hint?: ReactNode;
  error?: string | null;
  required?: boolean;
  disabled?: boolean;
  orientation?: "vertical" | "horizontal";
  className?: string;
}

/** A labelled set of radio buttons (fieldset + legend) with hint and error, like other fields. */
export function RadioGroup({
  name,
  label,
  options,
  value,
  onChange,
  hint,
  error,
  required,
  disabled,
  orientation = "vertical",
  className,
}: RadioGroupProps) {
  const hintId = hint ? `${name}-hint` : undefined;
  const errorId = error ? `${name}-error` : undefined;
  const describedBy = [errorId, hintId].filter(Boolean).join(" ") || undefined;

  return (
    <fieldset
      role="radiogroup"
      className={cn("eds-radio-group", className)}
      aria-describedby={describedBy}
      aria-invalid={Boolean(error) || undefined}
      aria-required={required || undefined}
      disabled={disabled}
    >
      <legend className="eds-radio-group__legend">
        {label} {required ? <span>(Required)</span> : null}
      </legend>
      <div className={cn("eds-radio-group__options", orientation === "horizontal" && "eds-radio-group__options--horizontal")}>
        {options.map((option) => (
          <Radio
            key={option.value}
            id={`${name}-${option.value}`}
            name={name}
            value={option.value}
            label={option.label}
            hint={option.hint}
            checked={value === option.value}
            disabled={option.disabled}
            required={required}
            onChange={() => onChange(option.value)}
          />
        ))}
      </div>
      {hint ? (
        <p id={hintId} className="eds-field__hint">
          {hint}
        </p>
      ) : null}
      {error ? (
        <p id={errorId} className="eds-field__error" role="alert">
          {error}
        </p>
      ) : (
        <p className="eds-field__error-placeholder" aria-hidden="true">&nbsp;</p>
      )}
    </fieldset>
  );
}

export default RadioGroup;
