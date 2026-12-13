import { useState, type InputHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import { useFieldValidation } from "./useFieldValidation";
// The one place that renders the .eds-field + .auth-password pattern: a labeled password
// input with a show/hide toggle. Used by every password field in the app (login, change
// password) instead of re-implementing the toggle state per page.
export type PasswordFieldProps = InputHTMLAttributes<HTMLInputElement> & {
  label: string;
  id: string;
  hint?: string;
  error?: string;
  fieldName?: string;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
  /** A password-policy check; only required and minLength are checked otherwise. */
  validator?: (value: string) => string | null;
};

export default function PasswordField({
  label,
  id,
  required,
  hint,
  error,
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
}: PasswordFieldProps) {
  const [visible, setVisible] = useState(false);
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
      <div className="auth-password">
        <input
          id={id}
          type={visible ? "text" : "password"}
          required={required}
          onChange={(e) => {
            onValueChange(e.target.value);
            onChange?.(e);
          }}
          onBlur={(e) => {
            onValueBlur(typeof rest.value === "string" ? rest.value : e.target.value);
            onBlur?.(e);
          }}
          onInvalid={(e) => {
            handleInvalid(e);
            onInvalid?.(e);
          }}
          {...rest}
          aria-describedby={describedBy}
          aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
        />
        <button
          className="auth-password__toggle"
          type="button"
          onClick={() => setVisible((v) => !v)}
          aria-pressed={visible}
          aria-controls={id}
        >
          {visible ? "Hide" : "Show"}
        </button>
      </div>
      {hint && (
        <p id={hintId} className="eds-field__hint">
          <Icon name="info" size={14} /> {hint}
        </p>
      )}
      {shownError ? (
        <p id={errorId} className="eds-field__error" role="alert">
          {shownError}
        </p>
      ) : null}
    </div>
  );
}
