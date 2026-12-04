import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";

type Exam = { exam_id: string; exam_name: string; exam_type: string; start_date: string; status: string };
type Publication = { result_publication_id: string; exam_id: string; exam_name: string; section_id: string | null; section_name: string | null; status: string; published_at: string; withdrawn_at: string | null; publisher_basis: string };
type Marksheet = { full_name: string; admission_id: string; student_code: string; exam_name: string; total_marks: number; max_total_marks: number; percentage: number; overall_outcome: string; semester_gpa: number | null; cgpa: number | null; status: string; scheme_name: string; lines: Array<{ subject_name: string; marks_obtained: number | null; grade_label: string | null; grade_points: number | null; credits: number | null; is_pass: boolean | null; special_code: string | null }> };

function publicationStatusLabel(status: string) {
  return ({ PUBLISHED: "Published", WITHDRAWN: "Withdrawn", REQUESTED: "Awaiting approval", APPROVED: "Approved", CALCULATED: "Calculated" } as Record<string,string>)[status] ?? "Status unavailable";
}
function outcomeLabel(outcome: string) {
  return ({ PASS: "Pass", FAIL: "Not passed", WITHHELD: "Withheld", ABSENT: "Absent" } as Record<string,string>)[outcome] ?? "Outcome unavailable";
}
function examTypeLabel(type: string) {
  return ({ TERM: "Term examination", SEMESTER: "Semester examination", MIDTERM: "Mid-term examination", FINAL: "Final examination", INTERNAL: "Internal assessment" } as Record<string,string>)[type] ?? "Examination";
}
function specialCodeLabel(code: string | null) {
  return ({ AB: "Absent", MP: "Malpractice review", WH: "Withheld", MEDICAL_ABSENT: "Medical absence" } as Record<string,string>)[code ?? ""] ?? "—";
}

export default function ResultsAndMarksheetPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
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
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId)
      .then((result) => setInstitutions(result?.items ?? []))
      .catch(() => setError("Institutions could not be loaded. Contact your institution administrator."));
  }, [tenantId]);

  async function loadInstitutionData() {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError("");
    try {
      const [examResponse, publicationResponse] = await Promise.all([
        api.get<Exam[]>(`/api/tenants/${tenantId}/academic/results/exams`, { params: { institutionId } }),
        api.get<Publication[]>(`/api/tenants/${tenantId}/academic/results/publications`, { params: { institutionId } }),
      ]);
      setExams(examResponse.data ?? []); setPublications(publicationResponse.data ?? []);
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Results could not be loaded. Check your access or contact the examination office."); }
    finally { setLoading(false); }
  }

  useEffect(() => {
    if (institutionId) void loadInstitutionData();
    else { setExams([]); setPublications([]); setMarksheet(null); }
  // loadInstitutionData follows the selected institution.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tenantId, institutionId]);

  async function findMarksheet() {
    if (!tenantId || !institutionId || !examId || !admissionNumber.trim()) return;
    setLoading(true); setError(""); setMessage(""); setMarksheet(null);
    try {
      const response = await api.get<Marksheet>(`/api/tenants/${tenantId}/academic/results/marksheet`, {
        params: { institutionId, examId, admissionNumber: admissionNumber.trim() },
      });
      setMarksheet(response.data);
    } catch (cause) { setError(cause instanceof Error ? cause.message : "No marksheet was found. Check the admission number and exam, or contact the examination office."); }
    finally { setLoading(false); }
  }

  async function downloadMarksheetPdf() {
    if (!tenantId || !institutionId || !examId || !admissionNumber.trim()) return;
    try {
      const response = await api.get(`/api/tenants/${tenantId}/academic/results/marksheet/pdf`, {
        params: { institutionId, examId, admissionNumber: admissionNumber.trim() }, responseType: "blob",
      });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a"); link.href = url; link.download = "marksheet.pdf"; link.click();
      URL.revokeObjectURL(url);
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The marksheet PDF could not be created. Contact the examination office."); }
  }

  async function withdraw() {
    if (!tenantId || !publicationId || !withdrawReason.trim()) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/results/publications/${publicationId}/withdraw`, { reason: withdrawReason.trim() });
      setMessage(response.data.status === "EXECUTED"
        ? "The result has been withdrawn. You can publish a new version after the marks and approvals are ready."
        : "The withdrawal request was sent to the Principal for approval. The result remains published until approval is complete.");
      setWithdrawReason(""); await loadInstitutionData();
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The result was not withdrawn. Contact the Controller of Examinations or School Principal."); }
    finally { setBusy(false); }
  }

  async function republish() {
    if (!tenantId || !publicationId) return;
    setBusy(true); setError(""); setMessage("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/results/publications/${publicationId}/republish`);
      setMessage("A new result publication was created. The existing marks and exam checks passed before publication.");
      await loadInstitutionData();
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The result was not republished. Complete marks approval and contact the examination office if the issue continues."); }
    finally { setBusy(false); }
  }

  const selectedPublication = publications.find((item) => item.result_publication_id === publicationId);
  return <main className="app-page">
    <PageHeader title="Results and marksheets" description="View school subject grade bands or college SGPA and CGPA. Manage result withdrawal and re-publication through the existing publication gate." />
    {error && <Notice tone="danger">{error}</Notice>}
    {message && <Notice tone="info">{message}</Notice>}
    <Panel title="Institution" description="Choose a school or college to load its exams and result publications.">
      <SelectField autoSingle id="results-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setMarksheet(null); setExamId(""); setPublicationId(""); }}>
        <option value="">Choose an institution</option>
        {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
      </SelectField>
    </Panel>
    <Panel title="Find a student's marksheet" description="Use the admission number printed on the student's admission record.">
      <div className="app-form-grid">
        <SelectField id="marksheet-exam" label="Exam" required value={examId} onChange={(event) => setExamId(event.target.value)} disabled={!institutionId}>
          <option value="">Choose an exam</option>
          {exams.map((exam) => <option key={exam.exam_id} value={exam.exam_id}>{exam.exam_name} · {examTypeLabel(exam.exam_type)}</option>)}
        </SelectField>
        <TextField id="marksheet-admission" label="Student admission number" required value={admissionNumber} onChange={(event) => setAdmissionNumber(event.target.value)} />
      </div>
      <Button type="button" disabled={!institutionId || !examId || !admissionNumber.trim() || loading} busy={loading} onClick={() => void findMarksheet()}>Find marksheet</Button>
      {marksheet && <div className="app-panel__body">
        <h3>{marksheet.full_name}</h3><p>Admission number: {marksheet.admission_id || marksheet.student_code} · Exam: {marksheet.exam_name}</p>
        <p>Outcome: {outcomeLabel(marksheet.overall_outcome)} · {marksheet.percentage ?? "—"}% · Status: {publicationStatusLabel(marksheet.status)}</p>
        {marksheet.semester_gpa !== null && <p>SGPA: {marksheet.semester_gpa} · CGPA: {marksheet.cgpa ?? "—"}</p>}
        {marksheet.semester_gpa === null && <p>School grade bands are shown against each subject below.</p>}
        <Button type="button" variant="secondary" onClick={() => void downloadMarksheetPdf()}>Download PDF marksheet</Button>
        <div className="attendance-oversight__table-wrap"><table className="eds-table">
          <thead><tr><th>Subject</th><th>Marks</th><th>Grade band</th><th>Grade points</th><th>Result</th></tr></thead>
          <tbody>{marksheet.lines.map((line, index) => <tr key={index}><td>{line.subject_name}</td><td>{line.marks_obtained ?? specialCodeLabel(line.special_code)}</td><td>{line.grade_label ?? "—"}</td><td>{line.grade_points ?? "—"}</td><td>{line.is_pass === null ? "Pending" : line.is_pass ? "Pass" : "Not passed"}</td></tr>)}</tbody>
        </table></div>
      </div>}
    </Panel>
    <Panel title="Published results" description="Withdrawals require a reason. Standalone or external-university College Admin requests go to the Principal; other designated publishers act directly.">
      {loading ? <p role="status">Loading result publications…</p> : publications.length === 0 ? <EmptyState title="No result publications" description="There are no result publications in this institution yet." /> : <>
        <SelectField id="result-publication" label="Exam and publication" value={publicationId} onChange={(event) => setPublicationId(event.target.value)}>
          <option value="">Choose a publication</option>
          {publications.map((item) => <option key={item.result_publication_id} value={item.result_publication_id}>{item.exam_name}{item.section_name ? ` · ${item.section_name}` : " · Whole exam"} · {publicationStatusLabel(item.status)}</option>)}
        </SelectField>
        {selectedPublication?.status === "PUBLISHED" && <>
          <TextField id="withdraw-reason" label="Reason for withdrawal" required value={withdrawReason} onChange={(event) => setWithdrawReason(event.target.value)} />
          <Button type="button" disabled={busy || !withdrawReason.trim()} busy={busy} onClick={() => void withdraw()}>Withdraw published result</Button>
        </>}
        {selectedPublication?.status === "WITHDRAWN" && <Button type="button" disabled={busy} busy={busy} onClick={() => void republish()}>Publish a new version</Button>}
      </>}
    </Panel>
  </main>;
}
