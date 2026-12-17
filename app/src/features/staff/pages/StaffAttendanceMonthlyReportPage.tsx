import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { Button, DataTable, EmptyState, Notice, PageHeader, Panel, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { errorState, useInstitutionType } from "./staffAttendanceShared";
import "./StaffAttendancePages.css";

type MonthlyRow = { staffName: string; presentDays: number; halfDays: number; leaveDays: number; absentDays: number };

export function StaffAttendanceMonthlyReportPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const isCollege = useInstitutionType(tenantId, institutionId) === "COLLEGE";
  const staffWord = isCollege ? "Faculty" : "Staff";
  const [month, setMonth] = useState(new Date().toISOString().slice(0,7));
  const [rows, setRows] = useState<MonthlyRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [feedback, setFeedback] = useState("");
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(null);
    try { const res = await api.get<MonthlyRow[]>(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/report`, { params: { month } }); setRows(res.data ?? []); }
    catch (e) { setError(e); } finally { setLoading(false); }
  }, [tenantId,institutionId,month]);
  useEffect(() => { void load(); }, [load]);
  const exportCsv = async () => {
    if (!tenantId || !institutionId) return;
    try {
      const response = await api.get(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/report.csv`, { params: { month }, responseType: "blob" });
      const url = URL.createObjectURL(response.data); const anchor = document.createElement("a");
      anchor.href = url; anchor.download = `staff-attendance-${month}.csv`; anchor.click(); URL.revokeObjectURL(url);
      setFeedback("CSV export prepared.");
    } catch (e) { setError(e); }
  };
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title="Monthly attendance report" description={`Monthly attendance summary for ${isCollege ? "Faculty" : "Staff"}.`} />
      <div className="staff-attendance-toolbar"><TextField id="attendance-month" label="Month" type="month" value={month} onChange={(e) => setMonth(e.target.value)} />
        <Button variant="secondary" onClick={() => void exportCsv()} disabled={loading}>Export CSV</Button></div>
      {feedback && <Notice tone="success" inline>{feedback}</Notice>}
      {Boolean(error) && errorState(error, () => void load())}
      {loading ? <DataTable headers={[staffWord, "Present days", "Half days", "Approved leave", "Absent without leave"]} loading loadingLabel="Loading monthly report" pagination={false} /> : rows.length === 0 ? <EmptyState title="No monthly attendance yet" description="Attendance totals will appear when daily records are available." /> :
        <Panel title="Monthly totals">
          <DataTable headers={[staffWord, "Present days", "Half days", "Approved leave", "Absent without leave"]} ariaLabel="Monthly attendance totals">
            {rows.map((row) => <tr key={row.staffName}><td>{row.staffName}</td><td>{row.presentDays}</td><td>{row.halfDays}</td><td>{row.leaveDays}</td><td>{row.absentDays}</td></tr>)}
          </DataTable>
        </Panel>}
    </div>
  );
}
