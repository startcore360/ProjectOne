import type { ReactNode } from "react";
import { Icon } from "../../components/ui/Icon";
import { cn } from "../../lib/utils";

/** Wiring a FormField hands to its control so label, hint and error are announced together. */
export interface FormFieldControlProps {
  id: string;
  "aria-describedby"?: string;
  "aria-invalid": boolean;
  required?: boolean;
}

export interface FormFieldProps {
  id: string;
  label: ReactNode;
  hint?: ReactNode;
  error?: string | null;
  required?: boolean;
  className?: string;
  /**
   * The control. Pass a render function to receive the id / aria wiring:
   *   <FormField id="x" label="Name" error={err}>{(p) => <input {...p} />}</FormField>
   */
  children: ReactNode | ((control: FormFieldControlProps) => ReactNode);
}

/**
 * The standard label + control + hint + error wrapper, with the same markup and classes as
 * TextField, so any custom control (a picker, a native select, a FileInput) lines up with
 * the rest of the form.
 */
export function FormField({ id, label, hint, error, required, className, children }: FormFieldProps) {
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = error ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId].filter(Boolean).join(" ") || undefined;
  const control: FormFieldControlProps = {
    id,
    "aria-describedby": describedBy,
    "aria-invalid": Boolean(error),
    required,
  };

  return (
    <div className={cn("eds-field", className)}>
      <label htmlFor={id}>
        {label} {required ? <span>(Required)</span> : null}
      </label>
      {typeof children === "function" ? children(control) : children}
      {hint ? (
        <p id={hintId} className="eds-field__hint">
          <Icon name="info" size={14} /> {hint}
        </p>
      ) : null}
      {error ? (
        <p id={errorId} className="eds-field__error" role="alert">
          {error}
        </p>
      ) : (
        <p className="eds-field__error-placeholder" aria-hidden="true">&nbsp;</p>
      )}
    </div>
  );
}

export default FormField;
