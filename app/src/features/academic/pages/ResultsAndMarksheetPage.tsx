import { useCallback, useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";

import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay } from "../../../utils/dateUtils";
type Exam = {
  exam_id: string;
  exam_name: string;
  exam_type: string;
  start_date: string;
  status: string;
};
/** One exam cycle for one class section, with how many marks are ready (GET /results/exam-cycles). */
export type ExamCycleReadiness = {
  exam_cycle_id: string;
  cycle_name: string;
  cycle_status: string;
  section_id: string;
  class_name: string;
  section_name: string;
  students: number;
  papers: number;
  expected_marks: number;
  approved_marks: number;
  pending_marks: number;
  missing_marks: number;
  publication_id: string | null;
  published_at: string | null;
  /** EX-14: results open on the day of the last paper; false means that day has not come yet. */
  last_exam_date?: string | null;
  exams_held?: boolean;
};
type Publication = {
  result_publication_id: string;
  exam_id: string | null;
  exam_name: string;
  section_id: string | null;
  section_name: string | null;
  class_name?: string | null;
  status: string;
  published_at: string;
  withdrawn_at: string | null;
  publisher_basis: string;
};
type Marksheet = {
  full_name: string;
  admission_id: string;
  student_code: string;
  exam_name: string;
  total_marks: number;
  max_total_marks: number;
  percentage: number;
  overall_outcome: string;
  semester_gpa: number | null;
  cgpa: number | null;
  status: string;
  scheme_name: string;
  lines: Array<{
    subject_name: string;
    marks_obtained: number | null;
    /** UX-43: the paper's maximum; absent on legacy result lines. */
    max_marks?: number | null;
    grade_label: string | null;
    grade_points: number | null;
    credits: number | null;
    is_pass: boolean | null;
    special_code: string | null;
  }>;
};

/** "Grade 1 A" for a section publication, "Whole exam" when it covers every class (FN-42). */
function publicationScope(item: { class_name?: string | null; section_name: string | null }) {
  if (!item.section_name) return "Whole exam";
  return `${item.class_name ?? ""} ${item.section_name}`.trim();
}

function publicationStatusLabel(status: string) {
  return (
    (
      {
        PUBLISHED: "Published",
        WITHDRAWN: "Withdrawn",
        REQUESTED: "Awaiting approval",
        APPROVED: "Approved",
        CALCULATED: "Calculated",
      } as Record<string, string>
    )[status] ?? "Status unavailable"
  );
}
function outcomeLabel(outcome: string) {
  return (
    (
      { PASS: "Pass", FAIL: "Not passed", WITHHELD: "Withheld", ABSENT: "Absent" } as Record<
        string,
        string
      >
    )[outcome] ?? "Outcome unavailable"
  );
}
function examTypeLabel(type: string) {
  return (
    (
      {
        TERM: "Term examination",
        SEMESTER: "Semester examination",
        MIDTERM: "Mid-term examination",
        FINAL: "Final examination",
        INTERNAL: "Internal assessment",
        MID_TERM: "Mid-term examination",
        FINAL_SEMESTER: "Final examination",
      } as Record<string, string>
    )[type] ?? "Examination"
  );
}
function specialCodeLabel(code: string | null) {
  return (
    (
      {
        AB: "Absent",
        MP: "Malpractice review",
        WH: "Withheld",
        MEDICAL_ABSENT: "Medical absence",
      } as Record<string, string>
    )[code ?? ""] ?? "—"
  );
}

export default function ResultsAndMarksheetPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId);
  const { confirm, dialog } = useConfirm();
  const [institutionId, setInstitutionId] = useState("");
  const [exams, setExams] = useState<Exam[]>([]);
  const [examId, setExamId] = useState("");
  const [admissionNumber, setAdmissionNumber] = useState("");
  const [marksheet, setMarksheet] = useState<Marksheet | null>(null);
  const [publications, setPublications] = useState<Publication[]>([]);
  const [publicationId, setPublicationId] = useState("");
  const [withdrawReason, setWithdrawReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  // TC-20: a failed class-readiness list must say so, not look like "no exams yet".
  const [cyclesError, setCyclesError] = useState("");
  const [message, setMessage] = useState("");
  const [cycles, setCycles] = useState<ExamCycleReadiness[]>([]);
  const [publishingKey, setPublishingKey] = useState("");
  const { can } = useTenantAccess();
  const canPublish = can("RESULT_PUBLISH");
  // Only one school to choose from: choose it.
  useEffect(() => {
    if (!institutionId && institutions.length === 1) setInstitutionId(institutions[0].institutionId);
  }, [institutions, institutionId]);
  const adminTitle =
    institutions.find((item) => item.institutionId === institutionId)?.institutionType === "SCHOOL"
      ? "School Admin"
      : "College Admin";

  const loadInstitutionData = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    setCyclesError("");
    try {
      const [examResponse, publicationResponse, cycleResponse] = await Promise.all([
        api.get<Exam[]>(`/api/tenants/${tenantId}/academic/results/exams`, {
          params: { institutionId },
        }),
        api.get<Publication[]>(`/api/tenants/${tenantId}/academic/results/publications`, {
          params: { institutionId },
        }),
        api
          .get<ExamCycleReadiness[]>(`/api/tenants/${tenantId}/academic/results/exam-cycles`, {
            params: { institutionId },
          })
          .catch((cause) => {
            setCyclesError(getApiErrorMessage(cause));
            return { data: [] as ExamCycleReadiness[] };
          }),
      ]);
      setExams(examResponse.data ?? []);
      setPublications(publicationResponse.data ?? []);
      setCycles(cycleResponse.data ?? []);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (institutionId) void loadInstitutionData();
    else {
      setExams([]);
      setPublications([]);
      setCycles([]);
      setMarksheet(null);
    }
  }, [institutionId, loadInstitutionData]);

  async function findMarksheet() {
    if (!tenantId || !institutionId || !examId || !admissionNumber.trim()) return;
    setLoading(true);
    setError("");
    setMessage("");
    setMarksheet(null);
    try {
      const response = await api.get<Marksheet>(
        `/api/tenants/${tenantId}/academic/results/marksheet`,
        {
          params: { institutionId, examId, admissionNumber: admissionNumber.trim() },
        },
      );
      setMarksheet(response.data);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function downloadMarksheetPdf() {
    if (!tenantId || !institutionId || !examId || !admissionNumber.trim()) return;
    try {
      const response = await api.get(`/api/tenants/${tenantId}/academic/results/marksheet/pdf`, {
        params: { institutionId, examId, admissionNumber: admissionNumber.trim() },
        responseType: "blob",
      });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = "marksheet.pdf";
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
  }

  async function publishCycle(row: ExamCycleReadiness) {
    if (!tenantId || !institutionId || publishingKey) return;
    const classLabel = `${row.class_name} ${row.section_name}`.trim();
    const ok = await confirm({
      title: `Publish ${row.cycle_name} for ${classLabel}?`,
      message:
        "Students and guardians of this class will see their marks for every subject in this exam. To change them later, the result must be withdrawn first.",
      confirmLabel: "Publish results",
      confirmTone: "primary",
    });
    if (!ok) return;
    const key = `${row.exam_cycle_id}:${row.section_id}`;
    setPublishingKey(key);
    setError("");
    setMessage("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/results/publications`, {
        institutionId,
        examCycleId: row.exam_cycle_id,
        sectionId: row.section_id,
      });
      setMessage(`${row.cycle_name} results for ${classLabel} are published.`);
      await loadInstitutionData();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setPublishingKey("");
    }
  }

  async function withdraw() {
    if (!tenantId || !publicationId || !withdrawReason.trim()) return;
    const target = publications.find((item) => item.result_publication_id === publicationId);
    const ok = await confirm({
      title: target
        ? `Withdraw ${target.exam_name} for ${publicationScope(target)}?`
        : "Withdraw this published result?",
      message:
        "Students and guardians will no longer see this exam result until a new version is published. A published report card is not changed: withdraw the report card too if it must be hidden.",
      confirmLabel: "Withdraw result",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const response = await api.post(
        `/api/tenants/${tenantId}/academic/results/publications/${publicationId}/withdraw`,
        { reason: withdrawReason.trim() },
      );
      setMessage(
        response.data.status === "EXECUTED"
          ? "The result has been withdrawn. You can publish a new version after the marks and approvals are ready."
          : "The withdrawal request was sent for approval. The result remains published until approval is complete.",
      );
      setWithdrawReason("");
      await loadInstitutionData();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function republish() {
    if (!tenantId || !publicationId) return;
    const ok = await confirm({
      title: "Publish a new version?",
      message: "The result becomes visible to students and guardians again.",
      confirmLabel: "Publish",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/results/publications/${publicationId}/republish`,
      );
      setMessage(
        "A new result publication was created. The existing marks and exam checks passed before publication.",
      );
      await loadInstitutionData();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  const selectedPublication = publications.find(
    (item) => item.result_publication_id === publicationId,
  );
  // EX-19: grade columns only when the school has grade bands; blank columns helped nobody.
  const hasGrades = Boolean(
    marksheet?.lines.some((line) => line.grade_label != null || line.grade_points != null),
  );
  return (
    <div className="app-page">
      <PageHeader
        title="Publish results"
        description="Publish each exam's results class by class, look up a student's marksheet, and withdraw or re-publish a result."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="info">{message}</Notice>}
      {/* EX-20: with one school there is nothing to choose, so the card is not shown. */}
      <Panel
        className={institutions.length === 1 ? "sr-only" : ""}
        title="Institution"
        description="Choose a school or college to load its exams and result publications."
      >
        <SelectField
          autoSingle
          id="results-institution"
          label="School or college"
          required
          value={institutionId}
          onChange={(event) => {
            setInstitutionId(event.target.value);
            setMarksheet(null);
            setExamId("");
            setPublicationId("");
          }}
        >
          <option value="">
            {institutionsLoading ? "Loading…" : "Choose an institution"}
          </option>
          {institutions.map((item) => (
            <option key={item.institutionId} value={item.institutionId}>
              {item.institutionName}
            </option>
          ))}
        </SelectField>
      </Panel>
      <Panel
        title="Publish exam results by class"
        description="A class can be published when every student has an approved mark for every subject in that exam. Absent students need an absent mark."
      >
        {cyclesError && (
          <Notice tone="danger">
            The class list could not be loaded: {cyclesError}{" "}
            <Button size="sm" variant="secondary" onClick={() => void loadInstitutionData()}>
              Try again
            </Button>
          </Notice>
        )}
        {cycles.some((row) => row.exams_held === false && !row.publication_id) && (
          <Notice tone="warning">
            Some exams are not finished yet. Their results can be published from the day of the last
            paper.
          </Notice>
        )}
        {(loading || institutionsLoading) && cycles.length === 0 ? (
          <SkeletonCard />
        ) : !institutionId ? (
          <EmptyState
            title="Choose an institution"
            description="The exams and their class readiness appear here."
          />
        ) : (
          <DataTable
            headers={["Exam", "Class", "Students", "Marks approved", "Still needed", "Status", ""]}
            pagination={false}
            empty={cycles.length === 0}
            emptyMessage="No exams with timetabled papers yet. Schedule papers for a class to see it here."
          >
            {cycles.map((row) => {
              const key = `${row.exam_cycle_id}:${row.section_id}`;
              const stillNeeded = Number(row.missing_marks) + Number(row.pending_marks);
              const published = Boolean(row.publication_id);
              const notHeld = row.exams_held === false;
              return (
                <tr key={key}>
                  <td>{row.cycle_name}</td>
                  <td>{`${row.class_name} ${row.section_name}`.trim()}</td>
                  <td>{row.students}</td>
                  <td>
                    {row.approved_marks} of {row.expected_marks}
                  </td>
                  <td>
                    {stillNeeded === 0
                      ? "None"
                      : [
                          Number(row.missing_marks) > 0 ? `${row.missing_marks} not entered` : "",
                          Number(row.pending_marks) > 0 ? `${row.pending_marks} not approved` : "",
                        ]
                          .filter(Boolean)
                          .join(", ")}
                  </td>
                  <td>
                    {published ? (
                      <StatusBadge label="Published" status="PUBLISHED" />
                    ) : notHeld ? (
                      <>
                        <StatusBadge label="Exam not finished" status="PENDING" />
                        <p className="app-hint">Opens on {formatDay(row.last_exam_date)}</p>
                      </>
                    ) : stillNeeded === 0 ? (
                      <StatusBadge label="Ready to publish" status="APPROVED" />
                    ) : (
                      <StatusBadge label="Waiting for marks" status="PENDING" />
                    )}
                  </td>
                  <td>
                    {canPublish && !published && (
                      <Button
                        type="button"
                        size="sm"
                        disabled={stillNeeded > 0 || notHeld || Boolean(publishingKey)}
                        busy={publishingKey === key}
                        title={
                          notHeld
                            ? `The last paper is on ${formatDay(row.last_exam_date)}. Results can be published from that day.`
                            : stillNeeded > 0
                            ? "Every student needs an approved mark for every subject first."
                            : undefined
                        }
                        onClick={() => void publishCycle(row)}
                      >
                        Publish results
                      </Button>
                    )}
                  </td>
                </tr>
              );
            })}
          </DataTable>
        )}
      </Panel>
      <Panel
        title="Find a student's marksheet"
        description="Use the admission number printed on the student's admission record."
      >
        <div className="app-form-grid">
          <SelectField
            id="marksheet-exam"
            label="Exam"
            required
            value={examId}
            onChange={(event) => setExamId(event.target.value)}
            disabled={!institutionId}
          >
            <option value="">Choose an exam</option>
            {exams.map((exam) => (
              <option key={exam.exam_id} value={exam.exam_id}>
                {exam.exam_name} · {examTypeLabel(exam.exam_type)}
              </option>
            ))}
          </SelectField>
          <TextField
            id="marksheet-admission"
            label="Student admission number"
            required
            value={admissionNumber}
            onChange={(event) => setAdmissionNumber(event.target.value)}
          />
        </div>
        <Button
          type="button"
          disabled={!institutionId || !examId || !admissionNumber.trim() || loading}
          busy={loading}
          onClick={() => void findMarksheet()}
        >
          Find marksheet
        </Button>
        {marksheet && (
          <div className="app-panel__body">
            <h3>{marksheet.full_name}</h3>
            <p>
              Admission number: {marksheet.admission_id || marksheet.student_code} · Exam:{" "}
              {marksheet.exam_name}
            </p>
            <p>
              Outcome: {outcomeLabel(marksheet.overall_outcome)} · {marksheet.percentage ?? "—"}% ·
              Status:{" "}
              <StatusBadge
                label={publicationStatusLabel(marksheet.status)}
                status={marksheet.status}
              />
            </p>
            {marksheet.semester_gpa !== null && (
              <p>
                SGPA: {marksheet.semester_gpa} · CGPA: {marksheet.cgpa ?? "—"}
              </p>
            )}
            {marksheet.semester_gpa === null && !hasGrades && (
              <p className="app-hint">
                No grade bands are set up for this school, so only marks are shown. Set them under
                Academic governance.
              </p>
            )}
            <Button type="button" variant="secondary" onClick={() => void downloadMarksheetPdf()}>
              Download PDF marksheet
            </Button>
            <DataTable
              headers={[
                "Subject",
                "Marks",
                ...(hasGrades ? ["Grade band", "Grade points"] : []),
                "Result",
              ]}
              pagination={false}
              empty={marksheet.lines.length === 0}
              emptyMessage="No subject lines on this marksheet."
            >
              {marksheet.lines.map((line, index) => (
                <tr key={index}>
                  <td>{line.subject_name}</td>
                  <td>{line.marks_obtained == null ? specialCodeLabel(line.special_code) : line.max_marks != null ? `${line.marks_obtained} / ${line.max_marks}` : line.marks_obtained}</td>
                  {hasGrades && (
                    <>
                      <td>{line.grade_label ?? "—"}</td>
                      <td>{line.grade_points ?? "—"}</td>
                    </>
                  )}
                  <td>
                    {line.is_pass === null ? "Pending" : line.is_pass ? "Pass" : "Not passed"}
                  </td>
                </tr>
              ))}
            </DataTable>
          </div>
        )}
      </Panel>
      <Panel
        title="Published results"
        description={`A withdrawal needs a reason. When a ${adminTitle} asks for it, the Principal must approve, or the person who approves when there is no Principal. The School Principal and the Controller of Examinations withdraw directly.`}
      >
        {loading && publications.length === 0 ? (
          <SkeletonCard />
        ) : publications.length === 0 ? (
          <EmptyState
            title="No result publications"
            description="There are no result publications in this institution yet."
          />
        ) : (
          <>
            <SelectField
              id="result-publication"
              label="Exam and publication"
              value={publicationId}
              onChange={(event) => setPublicationId(event.target.value)}
            >
              <option value="">Choose a publication</option>
              {publications.map((item) => (
                <option key={item.result_publication_id} value={item.result_publication_id}>
                  {item.exam_name} · {publicationScope(item)} · {publicationStatusLabel(item.status)}
                </option>
              ))}
            </SelectField>
            {selectedPublication?.status === "PUBLISHED" && (
              <>
                <TextField
                  id="withdraw-reason"
                  label="Reason for withdrawal"
                  required
                  value={withdrawReason}
                  onChange={(event) => setWithdrawReason(event.target.value)}
                />
                <Button
                  type="button"
                  variant="danger"
                  disabled={busy || !withdrawReason.trim()}
                  busy={busy}
                  onClick={() => void withdraw()}
                >
                  Withdraw published result
                </Button>
              </>
            )}
            {selectedPublication?.status === "WITHDRAWN" && (
              <Button type="button" disabled={busy} busy={busy} onClick={() => void republish()}>
                Publish a new version
              </Button>
            )}
          </>
        )}
      </Panel>
      {dialog}
    </div>
  );
}
