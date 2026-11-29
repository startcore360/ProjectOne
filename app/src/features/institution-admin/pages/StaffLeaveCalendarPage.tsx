import { useCallback, useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { institutionService } from "../api/institutionService";
import { staffLeaveCalendarService, type StaffAwayItem } from "../api/staffLeaveCalendarService";
import { Button, DataTable, DateField, EmptyState, Notice, PageHeader, SkeletonTable } from "../../../design-system/components";

function localDate(date: Date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return year + "-" + month + "-" + day;
}

export default function StaffLeaveCalendarPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const { institutionId = "" } = useParams<{ institutionId: string }>();
  const [institutionType, setInstitutionType] = useState("");
  const [from, setFrom] = useState(localDate(new Date()));
  const [through, setThrough] = useState(localDate(new Date(Date.now() + 30 * 86400000)));
  const [items, setItems] = useState<StaffAwayItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [denied, setDenied] = useState(false);
  const [error, setError] = useState("");
  const [loaded, setLoaded] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId || !from || !through || through < from) {
      setError("Choose a valid institution and date range. Return to the institution page or contact your Admin.");
      setLoading(false);
      return;
    }
    setLoading(true); setError(""); setDenied(false);
    try {
      const result = await staffLeaveCalendarService.list(tenantId, institutionId, from, through);
      setItems(result.data);
      setLoaded(true);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "You do not have access to view staff absences. Ask your Admin to review your access, or contact EDU 360 support."
        : "Approved leave could not be loaded. Check the date range and retry; contact your Admin or EDU 360 support if the problem continues.");
    } finally { setLoading(false); }
  }, [tenantId, institutionId, from, through]);

  useEffect(() => {
    if (!tenantId || !institutionId) return;
    let active = true;
    institutionService.listInstitutions(tenantId).then((result) => {
      if (!active) return;
      const institution = result.items.find((item) => item.institutionId === institutionId);
      setInstitutionType(institution?.institutionType ?? "");
    }).catch(() => { if (active) setInstitutionType(""); });
    return () => { active = false; };
  }, [tenantId, institutionId]);

  useEffect(() => { void load(); }, [load]);

  const isSchool = institutionType.toUpperCase().includes("SCHOOL");
  const isCollege = institutionType.toUpperCase().includes("COLLEGE");
  const title = isSchool ? "Teachers and staff away"
    : isCollege ? "Faculty and staff away" : "Staff away calendar";

  return (
    <div className="app-page">
      <PageHeader title={title}
        description={isSchool
          ? "See approved teacher and staff absences for the selected dates. Use this view to plan class and section cover."
          : isCollege
            ? "See approved faculty and staff absences for the selected dates. Use this view to plan program and semester cover."
            : "See approved staff absences for the selected dates. Ask your Admin to confirm the institution type if this wording is unexpected."} />
      <div className="app-inline-form">
        <DateField id="away-from" label="From" value={from} onChange={(event) => setFrom(event.target.value)} />
        <DateField id="away-through" label="Through" value={through} onChange={(event) => setThrough(event.target.value)} />
        <Button variant="secondary" onClick={() => void load()} disabled={loading}>{loading ? "Loading…" : "Refresh calendar"}</Button>
      </div>
      {denied && <Notice tone="danger" inline>{error}</Notice>}
      {!denied && error && <Notice tone="danger" inline>{error}</Notice>}
      {loading ? <SkeletonTable rows={5} columns={3} /> : !error && (
        items.length === 0 ? (
          <EmptyState title="No approved leave in this date range."
            description="There are no approved staff absences for the selected dates. If an absence is missing, ask the approver to check its status or contact your Admin." />
        ) : (
          <>
            {loaded && <Notice tone="success" inline>The approved staff absence list loaded for these dates. If an expected absence is missing, ask the approver to check its status or contact your Admin.</Notice>}
            <DataTable headers={["Staff member", "Role / designation", "Away dates"]} empty={false}>
              {items.map((item, index) => (
                <tr key={item.staffName + item.startDate + index}>
                  <td>{item.staffName}</td>
                  <td>{item.designation}</td>
                  <td>{item.startDate} to {item.endDate}</td>
                </tr>
              ))}
            </DataTable>
          </>
        )
      )}
    </div>
  );
}
