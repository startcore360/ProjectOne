import { useEffect, useState } from "react";
import { SelectField, TextField } from "../../../design-system/components";
import { staffService, type StaffProfile } from "../api/staffService";

export interface StaffPickerProps {
  id: string;
  tenantId: string;
  /** The chosen value: the staff profile id, or the sign-in account id when valueKind is "user". "" = nobody. */
  value: string;
  onChange: (value: string, staff?: StaffProfile) => void;
  /** Which id the form needs behind the name. Defaults to the staff profile. */
  valueKind?: "profile" | "user";
  label?: string;
  required?: boolean;
}

/**
 * Find a staff member by typing a few letters of their name or staff ID, then choose them from the list.
 * The internal id is never shown or typed. Replaces boxes that asked for a "staff profile ID" or a "user UUID".
 */
export function StaffPicker({
  id,
  tenantId,
  value,
  onChange,
  valueKind = "profile",
  label = "Staff member",
  required,
}: StaffPickerProps) {
  const [query, setQuery] = useState("");
  const [rows, setRows] = useState<StaffProfile[]>([]);
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    const timer = setTimeout(
      () => {
        setLoading(true);
        setFailed(false);
        staffService
          .list(tenantId, query.trim())
          .then((res) => {
            if (active) setRows(res.items ?? []);
          })
          .catch(() => {
            if (active) {
              setRows([]);
              setFailed(true);
            }
          })
          .finally(() => {
            if (active) setLoading(false);
          });
      },
      query ? 300 : 0,
    );
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [tenantId, query]);

  const valueOf = (row: StaffProfile) => (valueKind === "user" ? row.userAccountId : row.id);
  const choices = rows.filter((row) => Boolean(valueOf(row)));
  const hint = failed
    ? "Staff could not be loaded. Try again."
    : loading
      ? "Searching…"
      : choices.length === 0
        ? "No staff member matches. Try part of the name or the staff ID."
        : "Pick the person from the list.";

  return (
    <div className="app-form">
      <TextField
        id={`${id}-search`}
        label={`Find ${label.toLowerCase()}`}
        value={query}
        onChange={(event) => setQuery(event.target.value)}
        placeholder="Name or staff ID"
      />
      <SelectField
        id={id}
        label={label}
        required={required}
        value={value}
        hint={hint}
        onChange={(event) =>
          onChange(
            event.target.value,
            rows.find((row) => valueOf(row) === event.target.value),
          )
        }
      >
        <option value="">Choose a person</option>
        {choices.map((row) => (
          <option key={row.id} value={valueOf(row) ?? ""}>
            {row.fullName} · {row.staffCode}
          </option>
        ))}
      </SelectField>
    </div>
  );
}
