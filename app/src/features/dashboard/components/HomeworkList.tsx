import { useCallback, useEffect, useRef, useState } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import api from "../../../services/axios";
import { formatDateTime } from "../../../utils/dateUtils";
import { HandInModal } from "./HandInModal";
import { splitHomework } from "./studentDay";

export type HomeworkItem = {
  assignment_id: string;
  title: string;
  description?: string | null;
  due_at: string;
  max_marks?: number | string | null;
  subject_name?: string | null;
  assignment_status?: string | null;
  institution_id?: string | null;
  student_profile_id?: string | null;
  allow_late_submission?: boolean | null;
  late_penalty_percent_per_day?: number | string | null;
  /** True for college work, which is handed in online. */
  online_submission?: boolean | null;
  homework_status?: "COMPLETED" | "PENDING" | "NOT_SUBMITTED" | null;
  teacher_remark?: string | null;
  submitted_at?: string | null;
  is_late?: boolean | null;
  submission_status?: string | null;
  feedback?: string | null;
  final_marks?: number | string | null;
  late_penalty_marks?: number | string | null;
};

const SCHOOL_STATUS = {
  COMPLETED: { label: "Completed", tone: "success" },
  PENDING: { label: "Pending", tone: "warning" },
  NOT_SUBMITTED: { label: "Not submitted", tone: "neutral" },
} as const;

function HomeworkState({ row, canHandIn, onHandIn }: { row: HomeworkItem; canHandIn: boolean; onHandIn: () => void }) {
  const [now] = useState(() => Date.now());
  if (!row.online_submission) {
    const status = row.homework_status ? SCHOOL_STATUS[row.homework_status] : null;
    return (
      <>
        {status ? <Badge tone={status.tone}>{status.label}</Badge> : <span className="app-hint">Not marked yet</span>}
        {row.teacher_remark && <p className="app-hint">Teacher&apos;s remark: {row.teacher_remark}</p>}
      </>
    );
  }
  if (row.submitted_at) {
    const penalty = Number(row.late_penalty_marks ?? 0);
    return (
      <>
        <Badge tone="success">{row.final_marks != null ? "Marked" : "Handed in"}</Badge>
        {row.is_late && <> <Badge tone="neutral">Late</Badge></>}
        <p className="app-hint">Handed in on {formatDateTime(row.submitted_at)}</p>
        {row.final_marks != null && (
          <p><strong>Marks: {Number(row.final_marks)}{row.max_marks != null && ` of ${Number(row.max_marks)}`}</strong></p>
        )}
        {penalty > 0 && <p className="app-hint">Late penalty: {penalty} marks taken off</p>}
        {row.feedback && <p className="app-hint">Feedback: {row.feedback}</p>}
      </>
    );
  }
  const closed = row.assignment_status !== "PUBLISHED";
  const overdue = new Date(row.due_at).getTime() < now;
  const lateAllowed = Boolean(row.allow_late_submission);
  const percent = Number(row.late_penalty_percent_per_day ?? 0);
  const open = !closed && (!overdue || lateAllowed);
  return (
    <>
      <Badge tone="neutral">Not handed in</Badge>
      {closed && <p className="app-hint">This homework is closed.</p>}
      {!closed && overdue && !lateAllowed && <p className="app-hint">The due time has passed. Late work is not accepted.</p>}
      {open && lateAllowed && (
        <p className="app-hint">
          {percent > 0 ? `Late work loses ${percent}% of the maximum marks for each day.` : "Late work is accepted."}
        </p>
      )}
      {open && canHandIn && (
        <p><Button size="sm" variant="secondary" onClick={onHandIn} aria-label={`Hand in ${row.title}`}>Hand in</Button></p>
      )}
    </>
  );
}

/**
 * FN-52: a student's or parent's homework list. School rows show the teacher's status and remark. College rows show
 * the student's own submission, and only the student (canHandIn) may hand work in.
 */
export function HomeworkList({ endpoint, teacherLabel = "Class Teacher", tenantId, canHandIn = false }: {
  endpoint: string;
  teacherLabel?: string;
  /** Needed with canHandIn. */
  tenantId?: string;
  canHandIn?: boolean;
}) {
  const [handIn, setHandIn] = useState<HomeworkItem | null>(null);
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
        <DataTable ariaLabel="Homework" headers={["Subject", "Homework", "Due", "Status"]} pageSize={10} showPageSize={false}>
          {[...due, ...past].map((row) => {
            const overdue = past.includes(row);
            return (
              <tr key={row.assignment_id}>
                <td>{row.subject_name || "—"}</td>
                <td>
                  <strong>{row.title}</strong>
                  {row.description && <p className="app-hint">{row.description}</p>}
                </td>
                <td className="ss-nowrap">
                  {formatDateTime(row.due_at)}
                  {overdue && <> <Badge tone="neutral">Past due date</Badge></>}
                </td>
                <td>
                  <HomeworkState row={row} canHandIn={canHandIn && Boolean(tenantId)} onHandIn={() => setHandIn(row)} />
                </td>
              </tr>
            );
          })}
        </DataTable>
      )}
      {handIn && tenantId && (
        <HandInModal tenantId={tenantId} row={handIn} onClose={() => setHandIn(null)}
          onDone={() => { setHandIn(null); void load(); }} />
      )}
    </Panel>
  );
}
