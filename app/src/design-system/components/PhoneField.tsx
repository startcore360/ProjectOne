import { useCallback, useEffect, useState, type ChangeEvent, type FocusEvent, type InputHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import { PHONE_COUNTRIES, countryByIso, joinPhone, splitPhone, validatePhoneNumber, DEFAULT_COUNTRY } from "./phoneUtils";

export interface PhoneFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  id: string;
  name?: string;
  label?: string;
  hint?: string;
  error?: string;
  required?: boolean;
  fieldName?: string;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
}

/**
 * Mobile number with a country-code picker beside it. The value stays one text such as "+919876543210",
 * so callers and the API do not change. The number is checked for the chosen country.
 */
export default function PhoneField({
  id,
  name,
  label = "Mobile number",
  hint,
  placeholder,
  error,
  required,
  fieldName,
  setFieldError,
  clearFieldError,
  value,
  onChange,
  onBlur,
  disabled,
  "aria-describedby": callerDescribedBy,
  "aria-invalid": callerInvalid,
  ...rest
}: PhoneFieldProps) {
  const targetField = fieldName || name || id;
  const text = typeof value === "string" ? value : "";
  const parsed = splitPhone(text);
  const [iso, setIso] = useState(parsed.iso);
  // A value that arrives from outside (for example a loaded record) decides the country.
  useEffect(() => {
    if (text.trim().startsWith("+") && parsed.known) setIso(parsed.iso);
  }, [text, parsed.iso, parsed.known]);

  const country = countryByIso(iso);
  const national = text.trim().startsWith("+") && parsed.known ? parsed.national : text.replace(/\D/g, "");
  const shownHint = hint ?? `Choose the country, then type the number, for example ${country.example}.`;
  const hasAsterisk = label.includes("*");
  const hintId = shownHint ? `${id}-hint` : undefined;
  const errorId = error ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  const emit = useCallback(
    (nextIso: string, nextNational: string, source: ChangeEvent<HTMLInputElement> | null) => {
      clearFieldError?.(targetField);
      if (!onChange) return;
      const next = joinPhone(nextIso, nextNational);
      const target = { ...(source?.target ?? {}), id, name, value: next } as unknown as EventTarget & HTMLInputElement;
      onChange({ ...(source ?? {}), target, currentTarget: target } as ChangeEvent<HTMLInputElement>);
    },
    [clearFieldError, id, name, onChange, targetField],
  );

  const handleBlur = useCallback(
    (e: FocusEvent<HTMLInputElement>) => {
      if (setFieldError) {
        const problem = validatePhoneNumber(joinPhone(iso, e.target.value), required, iso);
        if (problem) setFieldError(targetField, problem);
        else clearFieldError?.(targetField);
      }
      onBlur?.(e);
    },
    [clearFieldError, iso, onBlur, required, setFieldError, targetField],
  );

  return (
    <div className="eds-field">
      <label htmlFor={id}>
        {label} {required && !hasAsterisk && <span>(Required)</span>}
      </label>
      <div className="eds-phone">
        <select
          className="eds-phone__country"
          aria-label={`${label.replace(/\s*\*.*$/, "")} country code`}
          value={iso}
          disabled={disabled}
          onChange={(e) => {
            setIso(e.target.value);
            emit(e.target.value, national, null);
          }}
        >
          {PHONE_COUNTRIES.map((item) => (
            <option key={item.iso} value={item.iso}>
              {item.iso} +{item.dial}
            </option>
          ))}
        </select>
        <input
          id={id}
          name={name}
          type="tel"
          inputMode="tel"
          autoComplete="tel-national"
          placeholder={placeholder ?? country.example}
          required={required}
          disabled={disabled}
          value={national}
          onChange={(e) => emit(iso, e.target.value, e)}
          onBlur={handleBlur}
          aria-describedby={describedBy}
          aria-invalid={Boolean(error) || Boolean(callerInvalid)}
          {...rest}
        />
      </div>
      {shownHint && (
        <p id={hintId} className="eds-field__hint">
          <Icon name="info" size={14} /> {shownHint}
        </p>
      )}
      {error ? (
        <p id={errorId} className="eds-field__error" role="alert">
          {error}
        </p>
      ) : (
        <p className="eds-field__error-placeholder" aria-hidden="true">
          &nbsp;
        </p>
      )}
    </div>
  );
}

export { DEFAULT_COUNTRY };
