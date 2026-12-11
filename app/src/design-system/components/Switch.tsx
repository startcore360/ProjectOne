import type { ReactNode } from "react";
import { cn } from "../../lib/utils";

export interface SwitchProps {
  id: string;
  label: ReactNode;
  checked: boolean;
  onChange: (checked: boolean) => void;
  hint?: ReactNode;
  disabled?: boolean;
  /** Shows the switch as working (for a save in progress) and blocks clicks. */
  busy?: boolean;
  className?: string;
}

/** An on/off switch for a setting that takes effect immediately. Use CheckboxField inside forms. */
export function Switch({ id, label, checked, onChange, hint, disabled = false, busy = false, className }: SwitchProps) {
  const hintId = hint ? `${id}-hint` : undefined;
  const labelId = `${id}-label`;
  return (
    <div className={cn("eds-switch", (disabled || busy) && "eds-switch--disabled", className)}>
      <button
        id={id}
        type="button"
        role="switch"
        aria-checked={checked}
        aria-labelledby={labelId}
        aria-describedby={hintId}
        aria-busy={busy || undefined}
        disabled={disabled || busy}
        className={cn("eds-switch__track", checked && "eds-switch__track--on")}
        onClick={() => onChange(!checked)}
      >
        <span className="eds-switch__thumb" aria-hidden="true" />
      </button>
      <span className="eds-switch__text">
        <label id={labelId} htmlFor={id} className="eds-switch__label">
          {label}
        </label>
        {hint ? (
          <span id={hintId} className="eds-field__hint">
            {hint}
          </span>
        ) : null}
      </span>
    </div>
  );
}

export default Switch;
