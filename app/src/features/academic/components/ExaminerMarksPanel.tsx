import { useCallback, useEffect, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useConfirm, useFeedback } from "../../../hooks";
import {
  Button,
  DataTable,
  Form,
  Notice,
  Panel,
  SelectField,
  TextAreaField,
  TextField,
} from "../../../design-system/components";

type WaitingMark = {
  exam_mark_id: string;
  marks_obtained: number | null;
  is_absent: boolean;
  max_marks: number;
  subject_name?: string | null;
  cycle_name?: string | null;
  student_name: string;
  student_code?: string | null;
};

/**
 * UD-47: new college marks no longer go to an external examiner. Marks that were already with one are finished here;
 * the panel is only shown to an examiner who still has some.
 */
export function ExaminerMarksPanel({
  tenantId,
  onDecided,
}: {
  tenantId: string;
  onDecided: () => void;
}) {
  const toast = useFeedback();
  const { confirm, dialog } = useConfirm();
  const [rows, setRows] = useState<WaitingMark[]>([]);
  const [current, setCurrent] = useState<WaitingMark | null>(null);
  const [marks, setMarks] = useState("");
  const [decision, setDecision] = useState("APPROVED");
  const [comment, setComment] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    api
      .get<WaitingMark[]>(`/api/tenants/${tenantId}/academic/exams/marks/waiting-for-my-check`)
      .then((response) => setRows(Array.isArray(response.data) ? response.data : []))
      .catch(() => setRows([]));
  }, [tenantId]);
  useEffect(() => load(), [load]);

  function open(row: WaitingMark) {
    setCurrent(row);
    setMarks(row.marks_obtained != null ? String(row.marks_obtained) : "");
    setDecision("APPROVED");
    setComment("");
    setError("");
  }

  const number = Number(marks);
  const needsMarks = decision === "APPROVED" && current !== null && !current.is_absent;
  const marksError =
    needsMarks &&
    (marks.trim() === "" ||
      Number.isNaN(number) ||
      number < 0 ||
      number > Number(current.max_marks))
      ? `Enter a number from 0 to ${Number(current.max_marks)}.`
      : "";

  async function save(event: FormEvent) {
    event.preventDefault();
    if (!current || marksError) return;
    if (decision === "REJECTED") {
      const ok = await confirm({
        title: "Send these marks back?",
        message: "The marks go back to the teacher for correction and are not final.",
        confirmLabel: "Send back",
      });
      if (!ok) return;
    }
    setBusy(true);
    setError("");
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/exams/marks/${current.exam_mark_id}/external-moderation`,
        {
          moderatedMarks: needsMarks ? number : null,
          decision,
          comment,
        },
      );
      toast.success(decision === "APPROVED" ? "Marks approved." : "Marks sent back.");
      setCurrent(null);
      load();
      onDecided();
    } catch (cause) {
      setError(toast.formError(cause, "Your decision could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  if (rows.length === 0) return null;
  return (
    <Panel
      title="Marks waiting for your check"
      description="These marks were sent to you as external examiner. Check each one to finish it."
    >
      <DataTable
        headers={["Student", "Subject", "Exam", "Marks", ""]}
        ariaLabel="Marks waiting for your check"
      >
        {rows.map((row) => (
          <tr key={row.exam_mark_id}>
            <td>{[row.student_name, row.student_code].filter(Boolean).join(" · ")}</td>
            <td>{row.subject_name ?? "—"}</td>
            <td>{row.cycle_name ?? "—"}</td>
            <td>
              {row.is_absent ? "Absent" : `${row.marks_obtained ?? "—"} / ${Number(row.max_marks)}`}
            </td>
            <td>
              <Button type="button" variant="secondary" disabled={busy} onClick={() => open(row)}>
                Check
              </Button>
            </td>
          </tr>
        ))}
      </DataTable>
      {current && (
        <Form onSubmit={save} className="app-form" noValidate>
          <p>
            Your check for <strong>{current.student_name}</strong>
          </p>
          {error && (
            <Notice tone="danger" onDismiss={() => setError("")}>
              {error}
            </Notice>
          )}
          <div className="app-form-grid">
            <SelectField
              id="examiner-decision"
              label="Decision"
              value={decision}
              onChange={(event) => setDecision(event.target.value)}
            >
              <option value="APPROVED">Approve</option>
              <option value="REJECTED">Send back</option>
            </SelectField>
            <TextField
              id="examiner-marks"
              label="Final marks"
              type="number"
              min="0"
              step="0.01"
              disabled={!needsMarks}
              value={marks}
              error={marksError || undefined}
              onChange={(event) => setMarks(event.target.value)}
            />
            <TextAreaField
              id="examiner-comment"
              label="Comment"
              value={comment}
              onChange={(event) => setComment(event.target.value)}
            />
          </div>
          <div className="app-inline-actions timetable-form-actions">
            <Button
              type="button"
              variant="secondary"
              disabled={busy}
              onClick={() => setCurrent(null)}
            >
              Close
            </Button>
            <Button type="submit" busy={busy} disabled={busy || Boolean(marksError)}>
              Save decision
            </Button>
          </div>
        </Form>
      )}
      {dialog}
    </Panel>
  );
}
