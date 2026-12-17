import { useCallback, useEffect, useRef, useState } from "react";
import { Button, DataTable, ErrorState, Panel } from "../../../design-system/components";
import { sharedGet } from "../api/sharedGet";

type Contact = {
  student_name?: string | null;
  student_code?: string | null;
  section_name?: string | null;
  class_name?: string | null;
  guardian_name?: string | null;
  relationship?: string | null;
  is_primary?: boolean | null;
  mobile?: string | null;
  email?: string | null;
};

const RELATIONSHIP_LABEL: Record<string, string> = {
  FATHER: "Father",
  MOTHER: "Mother",
  LEGAL_GUARDIAN: "Legal guardian",
  OTHER: "Guardian",
};

/**
 * PDF-ST-1b: the parent/guardian contact list for the class teacher's own class(es). Shows nothing
 * for staff who are not a class teacher of any section (the server returns an empty list), so a
 * subject teacher does not see an empty panel.
 */
export function ClassParentContactsPanel({ tenantId }: { tenantId: string }) {
  const [rows, setRows] = useState<Contact[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const requestVersion = useRef(0);

  const load = useCallback(async () => {
    if (!tenantId) return;
    const version = ++requestVersion.current;
    setLoading(true);
    setError(null);
    try {
      const response = await sharedGet<Contact[]>(`/api/tenants/${tenantId}/portal/teacher/class-guardians`);
      if (version === requestVersion.current) setRows(Array.isArray(response.data) ? response.data : []);
    } catch {
      if (version === requestVersion.current) setError("Couldn't load your class parent contacts. Check your connection and try again.");
    } finally {
      if (version === requestVersion.current) setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void load();
    return () => { requestVersion.current += 1; };
  }, [load]);

  // A staff member who is not a class teacher gets an empty list; show nothing rather than an empty panel.
  if (!loading && !error && rows.length === 0) return null;

  return (
    <Panel title="Your class — parent contacts" description="Parents and guardians of the students in the class you are the class teacher of.">
      {error ? (
        <ErrorState
          title="Could not load this"
          message={error}
          action={<Button size="sm" variant="secondary" onClick={() => void load()}>Retry</Button>}
        />
      ) : (
        <DataTable
          headers={["Student", "Class", "Guardian", "Relationship", "Mobile"]}
          ariaLabel="Parent and guardian contacts for your class"
          loading={loading}
          loadingRows={5}
          pageSize={10}
        >
          {rows.map((row, index) => (
            <tr key={`${row.student_code ?? row.student_name ?? index}-${row.mobile ?? index}`}>
              <td>{row.student_name || "—"}{row.student_code ? ` (${row.student_code})` : ""}</td>
              <td>{[row.class_name, row.section_name].filter(Boolean).join(" · ") || "—"}</td>
              <td>{row.guardian_name || "—"}{row.is_primary ? " · primary" : ""}</td>
              <td>{RELATIONSHIP_LABEL[row.relationship ?? "OTHER"] ?? "Guardian"}</td>
              <td>{row.mobile || "—"}</td>
            </tr>
          ))}
        </DataTable>
      )}
    </Panel>
  );
}
