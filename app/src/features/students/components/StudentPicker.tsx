import { useEffect, useState } from "react";
import { SelectField, TextField } from "../../../design-system/components";
import { studentApi, type StudentRow } from "../api/studentApi";

export interface StudentPickerProps {
  id: string;
  tenantId: string;
  /** The chosen student's profile id, "" when nobody is chosen. */
  value: string;
  onChange: (studentProfileId: string, student?: StudentRow) => void;
  institutionId?: string;
  label?: string;
  required?: boolean;
}

/**
 * Find a student by typing a few letters of their name, student ID or mobile number, then choose them from the
 * list. The internal profile ID is never shown or typed. Used wherever a form used to ask for a "Student profile ID".
 */
export function StudentPicker({
  id,
  tenantId,
  value,
  onChange,
  institutionId,
  label = "Student",
  required,
}: StudentPickerProps) {
  const [query, setQuery] = useState("");
  const [rows, setRows] = useState<StudentRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!tenantId) return undefined;
    let active = true;
    const timer = setTimeout(
      () => {
        setLoading(true);
        setFailed(false);
        const params: Record<string, string> = { limit: "25" };
        if (query.trim()) params.q = query.trim();
        if (institutionId) params.institutionId = institutionId;
        studentApi
          .list(tenantId, params)
          .then((res) => {
            if (active) setRows(res.data.items ?? []);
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
  }, [tenantId, institutionId, query]);

  const hint = failed
    ? "Students could not be loaded. Try again."
    : loading
      ? "Searching…"
      : rows.length === 0
        ? "No student matches. Try part of the name, the student ID or the mobile number."
        : rows.length >= 25
          ? "Showing the first 25. Type more of the name or ID to narrow the list."
          : "Pick the student from the list.";

  return (
    <div className="app-form">
      <TextField
        id={`${id}-search`}
        label={`Find ${label.toLowerCase()}`}
        value={query}
        onChange={(event) => setQuery(event.target.value)}
        placeholder="Name, student ID or mobile"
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
            rows.find((row) => row.studentProfileId === event.target.value),
          )
        }
      >
        <option value="">Choose a student</option>
        {rows.map((row) => (
          <option key={row.studentProfileId} value={row.studentProfileId}>
            {row.fullName} · {row.studentCode}
          </option>
        ))}
      </SelectField>
    </div>
  );
}
