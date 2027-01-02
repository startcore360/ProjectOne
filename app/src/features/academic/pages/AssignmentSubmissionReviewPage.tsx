import { useEffect, useMemo, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";

import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDateTime } from "../../../utils/dateUtils";
type Assignment = {
  assignment_id: string;
  title: string;
  max_marks: number;
  due_at: string;
  status: string;
};
type Criterion = { criterion: string; weight: number };
type Submission = {
  submission_id: string;
  file_id: string;
  submitted_at: string;
  is_late: boolean;
  late_penalty_marks: number;
  status: string;
  marks_awarded: number | null;
  final_marks: number | null;
  feedback: string | null;
  full_name: string;
  student_code: string;
  admission_id: string;
  original_filename: string;
};

function assignmentStatusLabel(status: string) {
  return (
    ({ DRAFT: "Draft", PUBLISHED: "Published", CLOSED: "Closed" } as Record<string, string>)[
      status
    ] ?? status
  );
}
function submissionStatusLabel(status: string) {
  return (
    ({ SUBMITTED: "Submitted", GRADED: "Graded", RETURNED: "Returned" } as Record<string, string>)[
      status
    ] ?? status
  );
}

export default function AssignmentSubmissionReviewPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const { confirm, dialog } = useConfirm();
  const [institutionId, setInstitutionId] = useState("");
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [assignmentId, setAssignmentId] = useState("");
  const [rubric, setRubric] = useState<Criterion[]>([]);
  const [maxMarks, setMaxMarks] = useState(0);
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [submissionId, setSubmissionId] = useState("");
  const [scores, setScores] = useState<Record<string, string>>({});
  const [feedback, setFeedback] = useState("");
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId || !institutionId) {
      setAssignments([]);
      setAssignmentId("");
      setSubmissions([]);
      return;
    }
    let active = true;
    setLoading(true);
    setError("");
    api
      .get<Assignment[]>(`/api/tenants/${tenantId}/academic/assignments`, {
        params: { institutionId },
      })
      .then((response) => {
        if (active) setAssignments(response.data ?? []);
      })
      .catch((cause) => {
        if (active) setError(getApiErrorMessage(cause));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (!tenantId || !assignmentId) {
      setSubmissions([]);
      setRubric([]);
      setSubmissionId("");
      return;
    }
    let active = true;
    setLoading(true);
    setError("");
    setMessage("");
    Promise.all([
      api.get(`/api/tenants/${tenantId}/academic/assignments/${assignmentId}`),
      api.get<Submission[]>(
        `/api/tenants/${tenantId}/academic/assignments/${assignmentId}/submissions`,
      ),
    ])
      .then(([assignmentResponse, submissionResponse]) => {
        if (!active) return;
        setMaxMarks(Number(assignmentResponse.data.maxMarks));
        let parsed: Criterion[] = [];
        try {
          parsed = JSON.parse(assignmentResponse.data.rubric || "[]");
        } catch {
          parsed = [];
        }
        setRubric(parsed.length ? parsed : [{ criterion: "Overall", weight: 100 }]);
        setSubmissions(submissionResponse.data ?? []);
        setSubmissionId("");
      })
      .catch((cause) => {
        if (active) setError(getApiErrorMessage(cause));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, assignmentId]);

  const selectedSubmission = useMemo(
    () => submissions.find((item) => item.submission_id === submissionId),
    [submissions, submissionId],
  );
  const totalScore = rubric.reduce((sum, item) => sum + Number(scores[item.criterion] || 0), 0);

  async function downloadSubmissionFile() {
    if (!tenantId || !selectedSubmission?.file_id) return;
    setError("");
    try {
      const response = await api.get(
        `/api/tenants/${tenantId}/files/${selectedSubmission.file_id}/download`,
        { responseType: "blob" },
      );
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = selectedSubmission.original_filename || "student-submission";
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
  }

  async function grade() {
    if (!tenantId || !submissionId || !rubric.length) return;
    if (totalScore < 0 || totalScore > maxMarks) {
      setError("The total rubric score must be within the assignment maximum.");
      return;
    }
    const ok = await confirm({
      title: "Save this grade?",
      message: `${selectedSubmission?.full_name ?? "The student"} will see ${totalScore.toFixed(2)} out of ${maxMarks} and your feedback.`,
      confirmLabel: "Save grade",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const rubricMarks = rubric.map((item) => ({
        criterion: item.criterion,
        marksAwarded: Number(scores[item.criterion] || 0),
        comments: "",
      }));
      await api.post(
        `/api/tenants/${tenantId}/academic/assignments/submissions/${submissionId}/grade`,
        {
          marksAwarded: totalScore,
          feedback,
          rubricMarks,
        },
      );
      setMessage("Submission graded and feedback saved. The student's status is now updated.");
      setFeedback("");
      setSubmissionId("");
      // FE-ERROR-001: the grade is saved; if only the list refresh fails, say so instead of "not graded".
      try {
        const response = await api.get<Submission[]>(
          `/api/tenants/${tenantId}/academic/assignments/${assignmentId}/submissions`,
        );
        setSubmissions(response.data ?? []);
      } catch {
        setMessage(
          "Submission graded and feedback saved, but the list could not be refreshed. Reload the page to see the latest status.",
        );
      }
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Teacher submission review"
        description="Review student submissions for your assigned homework and grade each weighted rubric criterion. Only the assigned teacher can submit marks."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="success">{message}</Notice>}
      <Panel title="Choose assignment" description="Select the institution and assignment title.">
        <div className="app-form-grid">
          <SelectField
            autoSingle
            id="submission-review-institution"
            label="School or college"
            required
            value={institutionId}
            onChange={(event) => {
              setInstitutionId(event.target.value);
              setAssignmentId("");
            }}
          >
            <option value="">Choose an institution</option>
            {institutions.map((item) => (
              <option key={item.institutionId} value={item.institutionId}>
                {item.institutionName}
              </option>
            ))}
          </SelectField>
          <SelectField
            id="submission-review-assignment"
            label="Assignment or homework"
            required
            value={assignmentId}
            disabled={!institutionId}
            onChange={(event) => setAssignmentId(event.target.value)}
          >
            <option value="">Choose an assignment</option>
            {assignments.map((item) => (
              <option key={item.assignment_id} value={item.assignment_id}>
                {item.title} · {assignmentStatusLabel(item.status)}
              </option>
            ))}
          </SelectField>
        </div>
      </Panel>
      <Panel
        title="Submitted work"
        description="Student names, admission numbers, submission time and late status are shown for review."
      >
        {loading ? (
          <SkeletonCard />
        ) : submissions.length === 0 ? (
          <EmptyState
            title="No submissions found"
            description="Choose an assignment with student submissions, or check again later."
          />
        ) : (
          <>
            <SelectField
              id="submission-review-student"
              label="Student submission"
              value={submissionId}
              onChange={(event) => {
                setSubmissionId(event.target.value);
                setFeedback("");
                setScores(Object.fromEntries(rubric.map((item) => [item.criterion, "0"])));
              }}
            >
              <option value="">Choose a submitted student</option>
              {submissions.map((item) => (
                <option key={item.submission_id} value={item.submission_id}>
                  {item.full_name} · {item.admission_id || item.student_code} ·{" "}
                  {submissionStatusLabel(item.status)}
                </option>
              ))}
            </SelectField>
            {selectedSubmission && (
              <div className="app-panel__body">
                <p>
                  <strong>{selectedSubmission.full_name}</strong> ·{" "}
                  {selectedSubmission.original_filename}
                </p>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => void downloadSubmissionFile()}
                >
                  Download submitted work
                </Button>
                <p>
                  Submitted: {formatDateTime(selectedSubmission.submitted_at)} ·{" "}
                  {selectedSubmission.is_late
                    ? `Late · penalty ${selectedSubmission.late_penalty_marks}`
                    : "On time"}
                </p>
                <p>
                  Current status:{" "}
                  <StatusBadge
                    label={submissionStatusLabel(selectedSubmission.status)}
                    status={selectedSubmission.status}
                  />{" "}
                  · Final marks: {selectedSubmission.final_marks ?? "Not graded"}
                </p>
                {selectedSubmission.status !== "GRADED" && (
                  <>
                    <h3>Rubric scoring (maximum {maxMarks})</h3>
                    {rubric.map((item) => (
                      <TextField
                        key={item.criterion}
                        id={`rubric-${item.criterion}`}
                        label={`${item.criterion} (weight ${item.weight}%)`}
                        type="number"
                        value={scores[item.criterion] ?? "0"}
                        onChange={(event) =>
                          setScores((current) => ({
                            ...current,
                            [item.criterion]: event.target.value,
                          }))
                        }
                      />
                    ))}
                    <p>
                      Total awarded: {totalScore.toFixed(2)} / {maxMarks}
                    </p>
                    <TextAreaField
                      id="submission-feedback"
                      label="Feedback for student"
                      value={feedback}
                      onChange={(event) => setFeedback(event.target.value)}
                      rows={4}
                    />
                    <Button
                      type="button"
                      disabled={busy || totalScore > maxMarks}
                      busy={busy}
                      onClick={() => void grade()}
                    >
                      Save grade and feedback
                    </Button>
                  </>
                )}
              </div>
            )}
          </>
        )}
      </Panel>
      {dialog}
    </div>
  );
}
