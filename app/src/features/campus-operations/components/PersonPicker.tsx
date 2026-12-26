import { useEffect, useState } from "react";
import { SelectField, TextField } from "../../../design-system/components";
import type { UserSummary } from "../../user-management/api/userManagementService";
import { campusOperationsApi, type StudentChoice } from "../api/campusOperationsApi";

/**
 * One picker for Library, Transport and Messages (migration 148). Students are listed from their student record,
 * so a student without a sign-in account can be chosen. Other people (staff, or for Messages anyone with an
 * account) come from the users list. The value is "student:<studentProfileId>" or "user:<userAccountId>".
 */
export type PersonPickerProps = {
  id: string;
  label: string;
  tenant: string;
  institution: string;
  /** People with a sign-in account shown under the students, for example staff. */
  people: UserSummary[];
  /** Word shown after each person, for example "Staff". */
  peopleWord: (person: UserSummary) => string;
  value: string;
  onChange: (value: string) => void;
  error?: string;
  required?: boolean;
  /** Messages only: students with no sign-in, email or mobile of their own or of a guardian cannot be reached, so they are shown but cannot be chosen. */
  requireContact?: boolean;
};

export function PersonPicker({ id, label, tenant, institution, people, peopleWord, value, onChange, error, required, requireContact }: PersonPickerProps) {
  const [query, setQuery] = useState("");
  const [students, setStudents] = useState<StudentChoice[]>([]);
  const [loadError, setLoadError] = useState("");
  // Keeps the chosen student's name when a new search no longer lists them.
  const [chosen, setChosen] = useState<StudentChoice | null>(null);

  useEffect(() => {
    if (!tenant || !institution) return;
    let active = true;
    const timer = window.setTimeout(() => {
      campusOperationsApi.studentChoices(tenant, institution, query.trim())
        .then((rows) => { if (active) { setStudents(rows); setLoadError(""); } })
        .catch(() => { if (active) { setStudents([]); setLoadError("Students could not be loaded. Reload the page, or ask your Admin."); } });
    }, 250);
    return () => { active = false; window.clearTimeout(timer); };
  }, [tenant, institution, query]);

  const words = query.trim().toLowerCase();
  const shownPeople = people.filter((person) => !words || person.displayName.toLowerCase().includes(words) || (person.email ?? "").toLowerCase().includes(words));
  const studentList = chosen && !students.some((s) => s.studentProfileId === chosen.studentProfileId) ? [chosen, ...students] : students;
  const options = [
    { value: "", label: "Select a person" },
    ...studentList.map((s) => ({
      value: `student:${s.studentProfileId}`,
      label: `${s.fullName} · Student${s.classLabel ? ` · ${s.classLabel}` : ""} · ${s.studentCode}${requireContact && !s.reachable ? " · no contact on record" : requireContact && s.viaGuardian ? " · goes to the guardian" : ""}`,
      disabled: Boolean(requireContact && !s.reachable),
    })),
    ...shownPeople.map((person) => ({ value: `user:${person.userAccountId}`, label: `${person.displayName} · ${peopleWord(person)}` })),
  ];

  return (
    <>
      <TextField id={`${id}-search`} label={`Find ${label.toLowerCase()}`} value={query} onChange={(e) => setQuery(e.target.value)}
        hint="Type a name or student code. Students without a sign-in account are listed too." />
      <SelectField id={id} label={label} required={required} value={value} error={error || loadError || undefined}
        options={options}
        onChange={(e) => {
          const next = e.target.value;
          setChosen(next.startsWith("student:") ? students.find((s) => `student:${s.studentProfileId}` === next) ?? null : null);
          onChange(next);
        }} />
    </>
  );
}
