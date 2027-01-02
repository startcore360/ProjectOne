import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { DataTable, MetricCard, PageHeader, Panel, StatusBadge, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";
import { errorState, useInstitutionType } from "./staffAttendanceShared";
import "./StaffAttendancePages.css";

type RegisterPayload = {
  date: string;
  counts: { late: number; absent: number; onLeave: number; notYetIn: number };
  rows: { staffName: string; departmentOrClass: string; status: string; checkInAt: string | null; checkOutAt: string | null; workedMinutes: number }[];
};

export function StaffAttendanceRegisterPage() {
  const { tenantId: tenantFromRoute, institutionId } = useParams<{ tenantId: string; institutionId: string }>();
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId) ?? tenantFromRoute;
  const isCollege = useInstitutionType(tenantId, institutionId) === "COLLEGE";
  const staffLabel = isCollege ? "Faculty" : "Staff";
  const [date, setDate] = useState(getLocalDateString());
  const [data, setData] = useState<RegisterPayload | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(null);
    try { const res = await api.get<RegisterPayload>(`/api/tenants/${tenantId}/institutions/${institutionId}/staff-attendance/register`, { params: { date } }); setData(res.data); }
    catch (e) { setError(e); } finally { setLoading(false); }
  }, [tenantId,institutionId,date]);
  useEffect(() => { void load(); }, [load]);
  return (
    <div className="page-container staff-attendance-page">
      <PageHeader title={date === getLocalDateString() ? `Today's ${staffLabel.toLowerCase()} register` : `${staffLabel} register for ${formatDay(date)}`} description={`Daily attendance register for ${staffLabel.toLowerCase()} at this institution.`} />
      <TextField id="attendance-date" label={isCollege ? "College day" : "School day"} type="date" value={date} onChange={(e) => setDate(e.target.value)} />
      {Boolean(error) && errorState(error, () => void load())}
      {loading ? <DataTable headers={[staffLabel, isCollege ? "Department" : "Class", "Status", "Check in", "Check out", "Worked minutes"]} loading loadingLabel="Loading attendance register" pagination={false} /> : data ? <>
        <div className="staff-attendance-metrics">
          <MetricCard label="Late" value={data.counts.late} showSparkline={false} />
          <MetricCard label="Absent" value={data.counts.absent} showSparkline={false} />
          <MetricCard label="On leave" value={data.counts.onLeave} showSparkline={false} />
          <MetricCard label="Not yet in" value={data.counts.notYetIn} showSparkline={false} />
        </div>
        <Panel title={`${staffLabel} attendance`}>
          <DataTable
            headers={[staffLabel, isCollege ? "Department" : "Class", "Status", "Check in", "Check out", "Worked minutes"]}
            empty={data.rows.length === 0}
            emptyMessage="No attendance rows yet. The register will show daily results after check-in or the end-of-day calculation."
            ariaLabel={`${staffLabel} attendance`}
          >
            {data.rows.map((row) => (
              <tr key={`${row.staffName}-${row.departmentOrClass}`}>
                <td>{row.staffName}</td><td>{row.departmentOrClass || "—"}</td><td><StatusBadge value={row.status} /></td>
                <td>{row.checkInAt ? new Date(row.checkInAt).toLocaleTimeString() : "—"}</td>
                <td>{row.checkOutAt ? new Date(row.checkOutAt).toLocaleTimeString() : "—"}</td><td>{row.workedMinutes}</td>
              </tr>
            ))}
          </DataTable>
        </Panel>
      </> : null}
    </div>
  );
}
