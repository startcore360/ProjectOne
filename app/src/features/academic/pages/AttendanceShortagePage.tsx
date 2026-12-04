import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField } from "../../../design-system/components";
import { institutionService, type InstitutionItem, type ProgramItem, type SchoolClassItem } from "../../institution-admin/api/institutionService";

type ShortageRow = {
  full_name: string;
  student_code: string;
  admission_id: string;
  class_name: string | null;
  program_name: string | null;
  section_name: string;
  semester_label: string | null;
  attendance_percentage: number;
  threshold_percentage: number;
};

export default function AttendanceShortagePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [programs, setPrograms] = useState<ProgramItem[]>([]);
  const [classId, setClassId] = useState("");
  const [programId, setProgramId] = useState("");
  const [rows, setRows] = useState<ShortageRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId)
      .then((result) => setInstitutions(result?.items ?? []))
      .catch(() => setError("Institutions could not be loaded. Contact your institution administrator."));
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId || !institutionId) { setClasses([]); setPrograms([]); return; }
    Promise.allSettled([
      institutionService.listSchoolClasses(tenantId, institutionId),
      institutionService.listPrograms(tenantId, institutionId),
    ]).then(([classResult, programResult]) => {
      setClasses(classResult.status === "fulfilled" ? classResult.value : []);
      setPrograms(programResult.status === "fulfilled" ? programResult.value : []);
    });
  }, [tenantId, institutionId]);

  async function load() {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(""); setMessage("");
    try {
      const response = await api.get<ShortageRow[]>(`/api/tenants/${tenantId}/academic/attendance/shortage`, {
        params: { institutionId, ...(classId ? { classId } : {}), ...(programId ? { programId } : {}) },
      });
      setRows(response.data ?? []);
      setMessage(`${response.data?.length ?? 0} students are below the attendance threshold for the selected scope.`);
    } catch (cause) {
      setRows([]);
      setError(cause instanceof Error ? cause.message : "The shortage list could not be loaded. Check your access or contact your institution administrator.");
    } finally { setLoading(false); }
  }

  async function exportCsv() {
    if (!tenantId || !institutionId) return;
    setError("");
    try {
      const response = await api.get(`/api/tenants/${tenantId}/academic/attendance/shortage/export`, {
        params: { institutionId, ...(classId ? { classId } : {}), ...(programId ? { programId } : {}) },
        responseType: "blob",
      });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a"); link.href = url; link.download = "attendance-shortage.csv"; link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The CSV export could not be created. Contact your institution administrator.");
    }
  }

  return <main className="app-page">
    <PageHeader title="Attendance shortage list" description="Find students below their institution or department attendance threshold. The default threshold is 75%; configured class/program policies are applied automatically." />
    {error && <Notice tone="danger">{error}</Notice>}
    {message && <Notice tone="info">{message}</Notice>}
    <Panel title="Shortage scope" description="Choose a school class or a college program. Leave both filters empty to view the full institution.">
      <div className="app-form-grid">
        <SelectField autoSingle id="shortage-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setClassId(""); setProgramId(""); setRows([]); }}>
          <option value="">Choose an institution</option>
          {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
        </SelectField>
        <SelectField id="shortage-class" label="Class (school)" value={classId} disabled={!institutionId || classes.length === 0}
          onChange={(event) => { setClassId(event.target.value); setProgramId(""); }}>
          <option value="">All classes</option>
          {classes.map((item) => <option key={item.classId} value={item.classId}>{item.className}</option>)}
        </SelectField>
        <SelectField id="shortage-program" label="Program (college)" value={programId} disabled={!institutionId || programs.length === 0}
          onChange={(event) => { setProgramId(event.target.value); setClassId(""); }}>
          <option value="">All programs</option>
          {programs.map((item) => <option key={item.programId} value={item.programId}>{item.programName}</option>)}
        </SelectField>
      </div>
      <div className="app-inline-actions">
        <Button type="button" busy={loading} disabled={!institutionId || loading} onClick={() => void load()}>Load shortage list</Button>
        <Button type="button" variant="secondary" disabled={!institutionId || rows.length === 0} onClick={() => void exportCsv()}>Export CSV</Button>
      </div>
    </Panel>
    <Panel title="Students below threshold" description="Medical exemptions already approved are included in the adjusted percentage.">
      {loading ? <p role="status">Loading attendance shortage data…</p> : rows.length === 0 ? (
        <EmptyState title="No shortage records to show" description="Load a scope to see students below the applicable attendance threshold." />
      ) : <div className="attendance-oversight__table-wrap"><table className="eds-table">
        <thead><tr><th>Student</th><th>Admission number</th><th>Class / Program</th><th>Section / Semester</th><th>Attendance</th><th>Required</th></tr></thead>
        <tbody>{rows.map((row, index) => <tr key={row.admission_id || row.student_code || index}>
          <td>{row.full_name}</td><td>{row.admission_id || row.student_code}</td>
          <td>{row.class_name || row.program_name}</td><td>{row.section_name || row.semester_label}</td>
          <td>{Number(row.attendance_percentage).toFixed(2)}%</td><td>{Number(row.threshold_percentage).toFixed(2)}%</td>
        </tr>)}</tbody>
      </table></div>}
    </Panel>
  </main>;
}
