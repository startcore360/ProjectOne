import { useEffect } from "react";
import { SelectField } from "../../../design-system/components";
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
  /** The list is still on its way: say so instead of "No institutions yet" (EX-07). */
  loading?: boolean;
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
 * noise: with one choice this selects it for the page and shows nothing on screen.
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
  loading = false,
  required = true,
  emptyLabel = "Choose an institution",
  kinds,
}: InstitutionPickerProps) {
  const options = kinds
    ? institutions.filter((item) => kinds.includes(item.institutionType))
    : institutions;
  const only = options.length === 1 ? options[0] : null;

  useEffect(() => {
    if (only && value !== only.institutionId) onChange(only.institutionId);
  }, [only, value, onChange]);

  // One school or college: nothing to choose or show. Screen readers still hear which one is in use.
  if (only)
    return (
      <span className="sr-only">
        {label}: <strong>{only.institutionName}</strong>
      </span>
    );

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
      <option value="">{options.length > 0 ? emptyLabel : loading ? "Loading…" : "No institutions yet"}</option>
      {options.map((item) => (
        <option key={item.institutionId} value={item.institutionId}>
          {item.institutionName} ({KIND_LABEL[item.institutionType] ?? item.institutionType})
        </option>
      ))}
    </SelectField>
  );
}
