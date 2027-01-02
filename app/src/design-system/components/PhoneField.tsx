import { useCallback, useState, type ChangeEvent, type FocusEvent, type FormEvent, type InputHTMLAttributes } from "react";
import { Icon } from "../../components/ui/Icon";
import { PHONE_COUNTRIES, countryByIso, joinPhone, splitPhone, validatePhoneNumber, DEFAULT_COUNTRY } from "./phoneUtils";
import { useFieldValidation } from "./useFieldValidation";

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
  onInvalid,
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
  // Adjusted while rendering (not in an effect) so the field never shows the old country for a frame.
  const [seenText, setSeenText] = useState(text);
  if (text !== seenText) {
    setSeenText(text);
    if (text.trim().startsWith("+") && parsed.known && parsed.iso !== iso) setIso(parsed.iso);
  }

  const country = countryByIso(iso);
  const national = text.trim().startsWith("+") && parsed.known ? parsed.national : text.replace(/\D/g, "");
  const shownHint = hint ?? `Choose the country, then type the number, for example ${country.example}.`;
  const hasAsterisk = label.includes("*");
  // Required is checked by validatePhoneNumber itself, with its own wording.
  const { wrapRef, shownError, onValueChange, onValueBlur, onInvalid: handleInvalid } = useFieldValidation({
    id,
    targetField,
    label,
    required,
    value: text,
    error,
    setFieldError,
    clearFieldError,
    constraints: { validator: (v) => validatePhoneNumber(v, false, iso) },
  });
  const hintId = shownHint ? `${id}-hint` : undefined;
  const errorId = shownError ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId, callerDescribedBy].filter(Boolean).join(" ") || undefined;

  const emit = useCallback(
    (nextIso: string, nextNational: string, source: ChangeEvent<HTMLInputElement> | null) => {
      const next = joinPhone(nextIso, nextNational);
      onValueChange(next);
      if (!onChange) return;
      const target = { ...(source?.target ?? {}), id, name, value: next } as unknown as EventTarget & HTMLInputElement;
      onChange({ ...(source ?? {}), target, currentTarget: target } as ChangeEvent<HTMLInputElement>);
    },
    [id, name, onChange, onValueChange],
  );

  const handleBlur = useCallback(
    (e: FocusEvent<HTMLInputElement>) => {
      onValueBlur(joinPhone(iso, e.target.value));
      onBlur?.(e);
    },
    [iso, onBlur, onValueBlur],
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
          onInvalid={invalidHandler}
          aria-describedby={describedBy}
          aria-invalid={Boolean(shownError) || Boolean(callerInvalid)}
          {...rest}
        />
      </div>
      {shownHint && (
        <p id={hintId} className="eds-field__hint">
          <Icon name="info" size={14} /> {shownHint}
        </p>
      )}
      {shownError ? (
        <p id={errorId} className="eds-field__error" role="alert">
          {shownError}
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
