import { useCallback, useEffect, useRef, useState } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import api from "../../../services/axios";
import { formatDateTime } from "../../../utils/dateUtils";
import { splitHomework } from "./studentDay";

export type HomeworkItem = {
  assignment_id: string;
  title: string;
  description?: string | null;
  due_at: string;
  max_marks?: number | string | null;
  subject_name?: string | null;
};

/**
 * FN-52 (decision 23 Dec 2026): a student's or parent's view-only homework list. School students may view
 * homework but not submit it online (D3), so there is no submit action here. The server returns only published
 * homework of the student's own current section, from two weeks ago onwards.
 */
export function HomeworkList({ endpoint, teacherLabel = "Class Teacher" }: { endpoint: string; teacherLabel?: string }) {
  const [rows, setRows] = useState<HomeworkItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const version = useRef(0);

  const load = useCallback(async () => {
    const current = ++version.current;
    setLoading(true);
    setError(null);
    try {
      const { data } = await api.get<HomeworkItem[]>(endpoint);
      if (current === version.current) setRows(Array.isArray(data) ? data : []);
    } catch (cause) {
      if (current !== version.current) return;
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setError(status === 401 || status === 403
        ? "You don't have access to homework. Ask your school admin if you need it."
        : "Homework could not be loaded. Check your connection and try again.");
    } finally {
      if (current === version.current) setLoading(false);
    }
  }, [endpoint]);

  useEffect(() => { void load(); return () => { version.current += 1; }; }, [load]);

  const { due, past } = splitHomework(rows);
  return (
    <Panel title="Homework" description="Set by your teachers, soonest due first. Homework from the last two weeks is shown after that.">
      {loading && (
        <div role="status" aria-busy="true" className="app-dashboard__data-status">
          <span className="sr-only">Loading homework…</span>
          <SkeletonText lines={3} />
        </div>
      )}
      {!loading && error && (
        <ErrorState title="Could not load homework" message={error}
          action={<Button size="sm" variant="secondary" onClick={() => void load()}>Retry</Button>} />
      )}
      {!loading && !error && rows.length === 0 && (
        <EmptyState icon="book" title="No homework right now"
          description={`Nothing has been set for the coming days. Ask the ${teacherLabel} if you expected homework.`} />
      )}
      {!loading && !error && rows.length > 0 && (
        <DataTable ariaLabel="Homework" headers={["Subject", "Homework", "Due"]} pageSize={10} showPageSize={false}>
          {[...due, ...past].map((row) => {
            const overdue = past.includes(row);
            return (
              <tr key={row.assignment_id}>
                <td>{row.subject_name || "—"}</td>
                <td>
                  <strong>{row.title}</strong>
                  {row.description && <p className="app-note">{row.description}</p>}
                </td>
                <td className="ss-nowrap">
                  {formatDateTime(row.due_at)}
                  {overdue && <> <Badge tone="neutral">Past due date</Badge></>}
                </td>
              </tr>
            );
          })}
        </DataTable>
      )}
    </Panel>
  );
}
