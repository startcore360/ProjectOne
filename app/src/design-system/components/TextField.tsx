import { useCallback, type ChangeEvent, type FocusEvent, type FormEvent, type InputHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import type { FieldRule } from "./formValidation";
import PickerInput from "./PickerInput";
import { PICKER_KINDS, type PickerKind } from "./dateTimeUtils";
import { useFieldValidation } from "./useFieldValidation";

export type TextFieldProps = InputHTMLAttributes<HTMLInputElement> & {
  label: string;
  id: string;
  hint?: string;
  error?: string;
  fieldName?: string;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
  /** A field-specific format check; replaces the built-in ones (required is still checked). */
  validator?: (value: string) => string | null;
  /** A named rule the API also enforces, for example "personName" (letters only). */
  rule?: FieldRule;
  /** Message when `pattern` does not match; defaults to the `title`, then a generic message. */
  patternMessage?: string;
};

export default function TextField({
  label,
  id,
  name,
  type = "text",
  required,
  hint,
  error,
  fieldName,
  setFieldError,
  clearFieldError,
  validator,
  rule,
  patternMessage,
  onChange,
  onBlur,
  onInvalid,
  "aria-describedby": callerDescribedBy,
  "aria-invalid": callerInvalid,
  ...rest
}: TextFieldProps) {
  const targetField = fieldName || name || id;
  const hasAsterisk = label.includes("*");
  const { wrapRef, shownError, onValueChange, onValueBlur, onInvalid: handleInvalid } = useFieldValidation({
    id,
    targetField,
    label,
    required,
    value: rest.value,
    error,
    setFieldError,
    clearFieldError,
    constraints: {
      type,
      min: rest.min,
      max: rest.max,
      minLength: rest.minLength,
      maxLength: rest.maxLength,
      pattern: rest.pattern,
      patternMessage: patternMessage ?? rest.title,
      rule,
      validator,
    },
  });
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = shownError ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  const handleBlur = useCallback(
    (e: FocusEvent<HTMLInputElement>) => {
      // A picker's text box shows a display format; the stored value is what the rules check.
      onValueBlur(typeof rest.value === "string" || typeof rest.value === "number" ? String(rest.value) : e.target.value);
      onBlur?.(e);
    },
    [onBlur, onValueBlur, rest.value]
  );

  const handleChange = useCallback(
    (e: ChangeEvent<HTMLInputElement>) => {
      onValueChange(e.target.value);
      onChange?.(e);
    },
    [onChange, onValueChange]
  );

  const invalidHandler = (e: FormEvent<HTMLInputElement>) => {
    handleInvalid(e);
    onInvalid?.(e);
  };

  return (
    <div className="eds-field" ref={wrapRef}>
      <label htmlFor={id}>
        {label} {required && !hasAsterisk && <span>(Required)</span>}
      </label>
      {PICKER_KINDS.includes(type) ? (
        <PickerInput
          kind={type as PickerKind}
          id={id}
          name={name}
          required={required}
          onChange={handleChange}
          onBlur={handleBlur}
          onInvalid={invalidHandler}
          {...rest}
          aria-describedby={describedBy}
          aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
        />
      ) : (
        <input
          id={id}
          name={name}
          type={type}
          required={required}
          onChange={handleChange}
          onBlur={handleBlur}
          onInvalid={invalidHandler}
          {...rest}
          aria-describedby={describedBy}
          aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
        />
      )}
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
