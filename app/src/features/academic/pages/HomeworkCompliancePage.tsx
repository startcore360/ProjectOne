import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";

type ComplianceRow = {
  class_or_program: string;
  section_or_semester: string;
  teacher_name: string;
  week_start: string;
  assignments: number;
  expected_submissions: number;
  submitted_submissions: number;
  graded_submissions: number;
  outstanding_submissions: number;
  compliance_percentage: number;
};

export default function HomeworkCompliancePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [fromDate, setFromDate] = useState("");
  const [toDate, setToDate] = useState("");
  const [rows, setRows] = useState<ComplianceRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId)
      .then((response) => setInstitutions(response?.items ?? []))
      .catch(() => setError("Institutions could not be loaded. Contact your institution administrator."));
  }, [tenantId]);

  async function load() {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(""); setMessage("");
    try {
      const response = await api.get<ComplianceRow[]>(`/api/tenants/${tenantId}/academic/assignments/compliance`, {
        params: { institutionId, ...(fromDate ? { fromDate } : {}), ...(toDate ? { toDate } : {}) },
      });
      setRows(response.data ?? []);
      setMessage(`Compliance summary loaded for ${response.data?.length ?? 0} class/program, teacher and week groups.`);
    } catch (cause) {
      setRows([]);
      setError(cause instanceof Error ? cause.message : "Homework compliance could not be loaded. Check your access or contact the Principal.");
    } finally { setLoading(false); }
  }

  return <main className="app-page">
    <PageHeader title="Homework compliance" description="Review expected, submitted and graded homework by class or program, assigned teacher and due week. Compliance is based on active enrolled students and published assignments." />
    {error && <Notice tone="danger">{error}</Notice>}
    {message && <Notice tone="info">{message}</Notice>}
    <Panel title="Report scope" description="Choose an institution and optional due-date range.">
      <div className="app-form-grid">
        <SelectField autoSingle id="homework-compliance-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setRows([]); }}>
          <option value="">Choose an institution</option>
          {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
        </SelectField>
        <TextField id="homework-compliance-from" label="Due from" type="date" value={fromDate} onChange={(event) => setFromDate(event.target.value)} />
        <TextField id="homework-compliance-to" label="Due to" type="date" value={toDate} onChange={(event) => setToDate(event.target.value)} />
      </div>
      <Button type="button" disabled={!institutionId || loading} busy={loading} onClick={() => void load()}>Load compliance report</Button>
    </Panel>
    <Panel title="Weekly compliance by class and teacher" description="A group is one class/program, one assigned teacher and one due week.">
      {loading ? <p role="status">Loading homework compliance…</p> : rows.length === 0 ? <EmptyState title="No compliance rows to show" description="Load a report scope. Only published or closed assignments in the selected period are included." /> :
        <div className="attendance-oversight__table-wrap"><table className="eds-table">
          <thead><tr><th>Class / Program</th><th>Section / Semester</th><th>Teacher</th><th>Week of</th><th>Assignments</th><th>Expected</th><th>Submitted</th><th>Graded</th><th>Outstanding</th><th>Compliance</th></tr></thead>
          <tbody>{rows.map((row, index) => <tr key={index}>
            <td>{row.class_or_program}</td><td>{row.section_or_semester}</td><td>{row.teacher_name}</td>
            <td>{row.week_start}</td><td>{row.assignments}</td><td>{row.expected_submissions}</td>
            <td>{row.submitted_submissions}</td><td>{row.graded_submissions}</td>
            <td>{row.outstanding_submissions}</td><td>{Number(row.compliance_percentage).toFixed(1)}%</td>
          </tr>)}</tbody>
        </table></div>}
    </Panel>
  </main>;
}
