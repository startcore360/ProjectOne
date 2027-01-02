import type { ChangeEvent, FocusEvent, FormEvent, TextareaHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import { useFieldValidation } from "./useFieldValidation";

export type TextAreaFieldProps = TextareaHTMLAttributes<HTMLTextAreaElement> & {
  label: string;
  id: string;
  hint?: string;
  error?: string;
  fieldName?: string;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
  /** A field-specific format check; required and length are still checked. */
  validator?: (value: string) => string | null;
};

export default function TextAreaField({
  label,
  id,
  required,
  hint,
  error,
  rows = 3,
  fieldName,
  setFieldError,
  clearFieldError,
  validator,
  onChange,
  onBlur,
  onInvalid,
  "aria-describedby": callerDescribedBy,
  "aria-invalid": callerInvalid,
  ...rest
}: TextAreaFieldProps) {
  const hasAsterisk = label.includes("*");
  const { wrapRef, shownError, onValueChange, onValueBlur, onInvalid: handleInvalid } = useFieldValidation({
    id,
    targetField: fieldName || rest.name || id,
    label,
    required,
    value: rest.value,
    error,
    setFieldError,
    clearFieldError,
    constraints: { minLength: rest.minLength, maxLength: rest.maxLength, validator },
  });
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = shownError ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  return (
    <div className="eds-field" ref={wrapRef}>
      <label htmlFor={id}>
        {label} {required && !hasAsterisk && <span>(Required)</span>}
      </label>
      <textarea
        id={id}
        required={required}
        rows={rows}
        onChange={(e: ChangeEvent<HTMLTextAreaElement>) => {
          onValueChange(e.target.value);
          onChange?.(e);
        }}
        onBlur={(e: FocusEvent<HTMLTextAreaElement>) => {
          onValueBlur(typeof rest.value === "string" ? rest.value : e.target.value);
          onBlur?.(e);
        }}
        onInvalid={(e: FormEvent<HTMLTextAreaElement>) => {
          handleInvalid(e);
          onInvalid?.(e);
        }}
        {...rest}
        aria-describedby={describedBy}
        aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
      />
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
