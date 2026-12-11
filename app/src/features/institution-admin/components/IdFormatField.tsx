import { useState } from "react";
import { SelectField, TextField } from "../../../design-system/components";
import { ID_FORMAT_PRESETS, previewIdFormat, type IdFormatKind } from "../lib/idFormat";

const CUSTOM = "__custom__";

export interface IdFormatFieldProps {
  id: string;
  kind: IdFormatKind;
  label: string;
  value: string;
  onChange: (pattern: string) => void;
  institutionCode: string;
  required?: boolean;
  disabled?: boolean;
  error?: string;
  /** Shown under the choice, for example why it is locked. */
  hint?: string;
}

/**
 * How student and staff IDs look, chosen from readable examples ("Short code, year and number" ->
 * NBC-2026-0001). The raw token pattern ({INST}-{YYYY}-{SEQ:4}) is still available under "Custom pattern"
 * for people who need something else, but nobody has to learn it to get going.
 */
export function IdFormatField({
  id,
  kind,
  label,
  value,
  onChange,
  institutionCode,
  required,
  disabled,
  error,
  hint,
}: IdFormatFieldProps) {
  const presets = ID_FORMAT_PRESETS[kind];
  const matchesPreset = presets.some((preset) => preset.value === value);
  const [customChosen, setCustomChosen] = useState(false);
  const showingCustom = customChosen || !matchesPreset;
  const example = value ? previewIdFormat(value, institutionCode) : "";

  return (
    <div className="app-id-format">
      <SelectField
        id={id}
        label={label}
        required={required}
        disabled={disabled}
        value={showingCustom ? CUSTOM : value}
        error={error}
        hint={hint}
        onChange={(event) => {
          const next = event.target.value;
          if (next === CUSTOM) {
            setCustomChosen(true);
            return;
          }
          setCustomChosen(false);
          onChange(next);
        }}
      >
        {presets.map((preset) => (
          <option key={preset.value || "none"} value={preset.value}>
            {preset.label}
            {preset.value ? ` (${previewIdFormat(preset.value, institutionCode)})` : ""}
          </option>
        ))}
        <option value={CUSTOM}>Custom pattern…</option>
      </SelectField>

      {showingCustom && (
        <TextField
          id={`${id}-custom`}
          label="Custom pattern"
          disabled={disabled}
          value={value}
          onChange={(event) => onChange(event.target.value.toUpperCase())}
          placeholder="{INST}-{YYYY}-{SEQ:4}"
          hint="Advanced. {INST} is the short code, {YYYY} the year, {YY} the short year, and exactly one {SEQ:n} is the running number (n from 3 to 10). Other characters: A–Z, 0–9, _ and -."
        />
      )}

      <p className="app-note" aria-live="polite">
        {example ? (
          <>
            Example: <strong>{example}</strong>
          </>
        ) : kind === "staff" ? (
          "HR will type a unique code for each staff member."
        ) : (
          "Choose how student IDs should look."
        )}
      </p>
    </div>
  );
}
