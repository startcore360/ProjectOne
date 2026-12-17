import { useCallback, useEffect, useLayoutEffect, useRef, useState, type SyntheticEvent } from "react";
import { validateField, validateFormat, type FieldConstraints } from "./formValidation";

/** How long a format problem waits while the person is still typing before it is shown. */
export const LIVE_VALIDATION_DELAY_MS = 350;

export interface FieldValidationOptions {
  /** The control's element id. */
  id: string;
  /** The key used with setFieldError / clearFieldError (fieldName, else name, else id). */
  targetField: string;
  label: string;
  required?: boolean;
  constraints: FieldConstraints;
  /** The value the form holds, when the field is controlled. The DOM value is read otherwise. */
  value?: unknown;
  /** An error the form passes in (its own check, or the server's). It wins over the field's own. */
  error?: string | null;
  setFieldError?: (field: string, message: string) => void;
  clearFieldError?: (field: string) => void;
}

type Control = HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement;

/**
 * Live validation for one design-system field (D9 form-validation pattern):
 *  - while typing, a format problem (email, phone, number range, date range, pattern, length) shows after a
 *    short pause, never on the first keystroke;
 *  - as soon as the value is valid again the error clears, with no pause;
 *  - "required" shows only after the field loses focus or the form is submitted, never while it is untouched;
 *  - the same message is set as the control's custom validity, so the Form / FormModal submit guard can list it
 *    in the error summary and refuse the submit.
 * With setFieldError the message goes to the form's own error state; otherwise the field keeps it itself.
 */
export function useFieldValidation({
  id,
  targetField,
  label,
  required,
  constraints,
  value,
  error,
  setFieldError,
  clearFieldError,
}: FieldValidationOptions) {
  const [ownError, setOwnError] = useState<string | null>(null);
  const timer = useRef<number | null>(null);
  const wrapRef = useRef<HTMLDivElement>(null);
  const latest = useRef({ label, required, constraints, setFieldError, clearFieldError, targetField });
  useLayoutEffect(() => {
    latest.current = { label, required, constraints, setFieldError, clearFieldError, targetField };
  });

  const cancel = () => {
    if (timer.current !== null) {
      window.clearTimeout(timer.current);
      timer.current = null;
    }
  };
  useEffect(() => cancel, []);

  /** True while the message on show is the "required" one, which typing must take away at once. */
  const showingRequired = useRef(false);

  const report = useCallback((message: string | null, isRequired = false) => {
    const { setFieldError: set, clearFieldError: clear, targetField: field } = latest.current;
    showingRequired.current = Boolean(message) && isRequired;
    if (message) {
      if (set) set(field, message);
      else setOwnError(message);
    } else {
      setOwnError(null);
      clear?.(field);
    }
  }, []);

  const full = useCallback((text: string) => {
    const { label: l, required: r, constraints: c } = latest.current;
    return validateField(text, c, { required: r, label: l });
  }, []);

  /** Shows the full check (required + format) for a value. */
  const reportFull = useCallback(
    (text: string) => {
      const message = full(text);
      report(message, Boolean(message) && !text.trim());
    },
    [full, report],
  );

  /** Call with the new value on every change. */
  const onValueChange = useCallback(
    (text: string) => {
      cancel();
      const problem = validateFormat(text, latest.current.constraints);
      if (!problem || showingRequired.current) report(null);
      if (!problem) return;
      timer.current = window.setTimeout(() => {
        timer.current = null;
        report(problem);
      }, LIVE_VALIDATION_DELAY_MS);
    },
    [report],
  );

  /** Call with the value when the field loses focus. */
  const onValueBlur = useCallback(
    (text: string) => {
      cancel();
      reportFull(text);
    },
    [reportFull],
  );

  const findControl = useCallback((): Control | null => {
    const wrap = wrapRef.current;
    if (!wrap) return null;
    const controls = Array.from(wrap.querySelectorAll<Control>("input, textarea, select"));
    // A compact SelectField hides its native select without the id; a lone control is still this field's.
    return controls.find((el) => el.id === id) ?? (controls.length === 1 ? controls[0] : null);
  }, [id]);

  const currentText = (control: Control | null): string => {
    if (typeof value === "string") return value;
    if (typeof value === "number") return Number.isFinite(value) ? String(value) : "";
    if (value === null) return "";
    return control?.value ?? "";
  };

  /** The submit guard dispatches `invalid`; show the full message and keep the browser's bubble away. */
  const onInvalid = useCallback(
    (event: SyntheticEvent<Control>) => {
      event.preventDefault();
      cancel();
      reportFull(currentText(event.currentTarget));
    },
    // currentText reads `value`, which is fine to capture per render.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [reportFull, value],
  );

  // Keep the control's custom validity in step with the value, so the submit guard sees the same message.
  useEffect(() => {
    const control = findControl();
    if (!control) return;
    control.setCustomValidity(full(currentText(control)) ?? "");
  });

  return {
    wrapRef,
    shownError: error || ownError || undefined,
    onValueChange,
    onValueBlur,
    onInvalid,
  };
}
