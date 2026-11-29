import { useEffect } from "react";
import { SelectField } from "../../../design-system/components";
import { Icon } from "../../../components/ui/Icon";
import type { InstitutionItem } from "../api/institutionService";

export interface InstitutionPickerProps {
  id: string;
  institutions: readonly InstitutionItem[];
  /** Selected institutionId, "" when nothing is chosen yet. */
  value: string;
  onChange: (institutionId: string) => void;
  label?: string;
  error?: string;
  disabled?: boolean;
  /** A filter is not required. Default true (a form field). */
  required?: boolean;
  /** Text of the empty choice when there are several institutions. */
  emptyLabel?: string;
  /** Offer only these kinds (for example a school-only page). */
  kinds?: ReadonlyArray<InstitutionItem["institutionType"]>;
}

const KIND_LABEL: Record<string, string> = { SCHOOL: "School", COLLEGE: "College" };

/**
 * Pick the institution a page works on, by NAME, never by typing its internal ID.
 *
 * A standalone school or college has exactly one institution, so asking "which institution?" is just
 * noise: with one choice this shows a quiet "Institution: My school" line and selects it for the page.
 * With several (a university group) it is a normal dropdown of names. Pages keep their own
 * institutionId state; this component only chooses it.
 */
export function InstitutionPicker({
  id,
  institutions,
  value,
  onChange,
  label = "Institution",
  error,
  disabled,
  required = true,
  emptyLabel = "Choose an institution",
  kinds,
}: InstitutionPickerProps) {
  const options = kinds ? institutions.filter((item) => kinds.includes(item.institutionType)) : institutions;
  const only = options.length === 1 ? options[0] : null;

  useEffect(() => {
    if (only && value !== only.institutionId) onChange(only.institutionId);
  }, [only, value, onChange]);

  if (only) {
    return (
      <div className="app-context-note" role="note">
        <Icon name="building" size={16} />
        <span>
          {label}: <strong>{only.institutionName}</strong>
        </span>
      </div>
    );
  }

  return (
    <SelectField
      id={id}
      label={label}
      required={required}
      value={value}
      error={error}
      disabled={disabled || options.length === 0}
      onChange={(event) => onChange(event.target.value)}
    >
      <option value="">{options.length === 0 ? "No institutions yet" : emptyLabel}</option>
      {options.map((item) => (
        <option key={item.institutionId} value={item.institutionId}>
          {item.institutionName} ({KIND_LABEL[item.institutionType] ?? item.institutionType})
        </option>
      ))}
    </SelectField>
  );
}
