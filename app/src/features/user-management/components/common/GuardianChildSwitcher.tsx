import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Badge, Button, EmptyState, ErrorState, MetricCard, Notice, Panel, SelectField, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import api from "../../../../services/axios";
import { RolePortalFeed } from "../../../dashboard/components/RolePortalFeed";
import { PublishedResultsFeed } from "../../../dashboard/components/PublishedResultsFeed";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { EngagementStudentPanel } from "../../../dashboard/components/EngagementPanels";
import { GuardianComplaintPanel } from "./GuardianComplaintPanel";
import { formatDay } from "../../../../utils/dateUtils";
import { HomeworkList } from "../../../dashboard/components/HomeworkList";

export type GuardianChild = {
  studentProfileId: string;
  institutionId: string;
  institutionType: "SCHOOL" | "COLLEGE";
  studentCode: string;
  fullName: string;
  status: string;
  primaryGuardian: boolean;
};

/** Parent menu sections (retest 22 Dec, D10 Parent "Family space"): ?view= on /guardian/portal. */
type ParentView = "overview" | "attendance" | "results" | "fees" | "homework";
const PARENT_VIEWS: ParentView[] = ["overview", "attendance", "results", "fees", "homework"];

type AttendanceSummary = { marked_sessions?: number; present_sessions?: number; attendance_percentage?: number | string | null };
type FeeDue = { billed_amount?: number | string; due_date?: string };

const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(Math.round(value));

/** The parent's headline figures for one child. Each figure loads on its own; one failing does not hide the others. */
function ParentKpis({ tenantId, childId, showFees }: { tenantId: string; childId: string; showFees: boolean }) {
  const [attendance, setAttendance] = useState<string>("…");
  const [attendanceNote, setAttendanceNote] = useState("");
  const [results, setResults] = useState<string>("…");
  const [fees, setFees] = useState<string>("…");
  const [feesNote, setFeesNote] = useState("");
  useEffect(() => {
    let current = true;
    const base = `/api/tenants/${tenantId}/portal/guardian/children/${childId}`;
    api.get<AttendanceSummary>(`${base}/attendance`).then(({ data }) => {
      if (!current) return;
      const pct = data?.attendance_percentage;
      setAttendance(pct == null ? "—" : `${Math.round(Number(pct))}%`);
      setAttendanceNote(data?.marked_sessions ? `${data.present_sessions ?? 0} of ${data.marked_sessions} days present` : "No attendance marked yet");
    }).catch(() => { if (current) { setAttendance("—"); setAttendanceNote("Could not load. Refresh the page to try again."); } });
    api.get<unknown[]>(`${base}/results`).then(({ data }) => {
      if (current) setResults(String(Array.isArray(data) ? data.length : 0));
    }).catch(() => { if (current) setResults("—"); });
    if (showFees) {
      api.get<FeeDue[]>(`${base}/fees`).then(({ data }) => {
        if (!current) return;
        const rows = Array.isArray(data) ? data : [];
        setFees(rupees(rows.reduce((sum, row) => sum + Number(row.billed_amount ?? 0), 0)));
        const next = rows[0]?.due_date;
        setFeesNote(next ? `Next due ${formatDay(next)}` : "Nothing due");
      }).catch(() => { if (current) { setFees("—"); setFeesNote("Could not load. Refresh the page to try again."); } });
    }
    return () => { current = false; };
  }, [tenantId, childId, showFees]);
  return (
    <div className="kpi-grid">
      <MetricCard label="Attendance this term" value={attendance} context={attendanceNote} icon="check-circle" showSparkline={false} />
      <MetricCard label="Published results" value={results} context="Results appear after the school publishes them" icon="chart" showSparkline={false} />
      {showFees && <MetricCard label="Fees due" value={fees} context={feesNote} icon="wallet" showSparkline={false} />}
    </div>
  );
}

type GuardianChildSwitcherProps = {
  value: string;
  onChange: (studentProfileId: string) => void;
  tenantId: string;
};

export function GuardianChildSwitcher({ value, onChange, tenantId }: GuardianChildSwitcherProps) {
  const [children, setChildren] = useState<GuardianChild[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);
  const { can, loading: permissionsLoading, error: permissionsError } = useTenantAccess();
  const [params] = useSearchParams();
  const requestedView = params.get("view") as ParentView | null;
  const view: ParentView = requestedView && PARENT_VIEWS.includes(requestedView) ? requestedView : "overview";

  const loadChildren = useCallback(async () => {
    setLoading(true);
    setError(null);
    setDenied(false);
    if (!tenantId) {
      setError("Your tenant session is unavailable. Sign in again, or contact your institution Admin if the problem continues.");
      setLoading(false);
      return;
    }
    try {
      const { data } = await api.get<GuardianChild[]>(`/api/tenants/${tenantId}/guardian/children`);
      const activeChildren = Array.isArray(data)
        ? data.filter((child) => child.status === "ACTIVE")
        : [];
      setChildren(activeChildren);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "This account is not authorised to view linked children. Contact your institution Admin to verify the guardian account."
        : "Linked children could not be loaded. Check your connection and try again, or contact your institution Admin if the problem continues.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void loadChildren();
  }, [loadChildren]);

  useEffect(() => {
    if (!loading && !error && children.length > 0 && !children.some((child) => child.studentProfileId === value)) {
      onChange(children[0].studentProfileId);
    }
  }, [children, error, loading, onChange, value]);

  if (loading && children.length === 0) return (
    <div>
      <Panel title="Linked children">
        <div role="status" aria-busy="true" aria-label="Loading linked children">
          <span className="sr-only">Loading linked children...</span>
          <SkeletonCard><SkeletonText height="1rem" width="40%" /><SkeletonText height="2.5rem" /></SkeletonCard>
        </div>
      </Panel>
      {/* No child is chosen while the list is loading, so the streaks panel is not shown yet. */}
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" />
    </div>
  );
  if (error) return (
    <div>
      <ErrorState
        title="Could not load linked children"
        message={error}
        action={!denied ? <Button variant="secondary" onClick={() => void loadChildren()}>Retry</Button> : undefined}
      />
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );
  if (children.length === 0) return (
    <div>
      <EmptyState
        title="No active linked children"
        description="When an institution links a student profile to your account, it will appear here."
        icon="users"
        variant="page"
      />
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );

  const selected = children.find((child) => child.studentProfileId === value);
  const selectedIsCollege = selected?.institutionType === "COLLEGE";
  const classLabel = selectedIsCollege ? "Program and Semester" : "Class and Section";
  const staffLabel = selectedIsCollege ? "Faculty" : "Class Teacher";
  const canSeeFees = Boolean(selected?.primaryGuardian) && !permissionsLoading && !permissionsError && can("FEE_VIEW_OWN");
  const canPay = !permissionsLoading && !permissionsError && can("FEE_PAY_ONLINE");
  const show = (section: ParentView) => view === "overview" || view === section;
  return (
    // Retest 22 Dec: full width like the other dashboards (was app-page--narrow, which left a blank band).
    <div className="app-guardian">
      <Panel title="Your children" description="Pick a child to see their attendance, results and fees.">
        <div className="app-list-toolbar">
          <SelectField
            id="guardian-child-select"
            label="Child"
            value={selected?.studentProfileId ?? ""}
            onChange={(event) => onChange(event.target.value)}
            options={children.map((child) => ({
              value: child.studentProfileId,
              label: child.fullName,
            }))}
          />
          <span className="app-list-toolbar__count">{children.length} {children.length === 1 ? "child" : "children"}</span>
        </div>
      </Panel>
      {selected && (
        <>
          {view === "overview" && <ParentKpis tenantId={tenantId} childId={selected.studentProfileId} showFees={canSeeFees} />}
          <Panel title={selected.fullName} description={selected.status === "ACTIVE" ? "Active student" : selected.status}
            action={<Badge tone="success">{selected.status === "ACTIVE" ? "Active" : selected.status}</Badge>}>
            <div className="app-content-grid">
              {show("attendance") && <RolePortalFeed title="Attendance" endpoint={`/api/tenants/${tenantId}/portal/guardian/children/${selected.studentProfileId}/attendance`} emptyTitle="No attendance recorded" emptyMessage={`No attendance has been marked for this child yet this term. Contact the ${staffLabel} if this seems wrong.`} description="THIS TERM" />}
              {show("results") && <PublishedResultsFeed endpoint={`/api/tenants/${tenantId}/portal/guardian/children/${selected.studentProfileId}/results`} emptyMessage={`Results appear here once the school publishes them. Contact the ${staffLabel} for an update.`} description="Approved and published marks, subject by subject" />}
              {view === "overview" && (
                <Panel title={selectedIsCollege ? "Program notices" : "Class notices"} description={`FOR THIS CHILD'S ${classLabel.toUpperCase()}`}>
                  <Notice tone="info">
                    For class news or anything urgent, contact the {staffLabel} or the school office.
                  </Notice>
                </Panel>
              )}
              {/* FN-52: view-only homework for the chosen child (its own menu item, not on the overview). */}
              {view === "homework" && !permissionsLoading && !permissionsError && can("ASSIGNMENT_VIEW_OWN") &&
                <HomeworkList endpoint={`/api/tenants/${tenantId}/portal/guardian/children/${selected.studentProfileId}/homework`} teacherLabel={staffLabel} />}
              {show("fees") && canSeeFees && <>
                <RolePortalFeed title="Fees due" endpoint={`/api/tenants/${tenantId}/portal/guardian/children/${selected.studentProfileId}/fees`} emptyTitle="No fees due" emptyMessage="Nothing is unpaid for this child. Contact the school office if you think this is wrong." description="UNPAID INSTALMENTS" actionHref={canPay ? "/guardian/payments" : undefined} actionLabel="Pay fees" />
                <RolePortalFeed title="Receipts" endpoint={`/api/tenants/${tenantId}/portal/guardian/children/${selected.studentProfileId}/receipts`} emptyTitle="No receipts yet" emptyMessage="Receipts appear here after a payment is recorded. Contact the school office for older payments." description="ISSUED RECEIPTS" actionHref={canPay ? "/guardian/payments" : undefined} actionHrefField="payment_key" actionQueryParam="paymentId" actionLabel="Open receipt" />
              </>}
              {view === "fees" && !canSeeFees && !permissionsLoading && (
                <Notice tone="info">Fees and receipts are shown to the child's main (primary) guardian. Contact the school office if that should be you.</Notice>
              )}
            </div>
            {view === "overview" && <GuardianComplaintPanel tenantId={tenantId} institutionId={selected.institutionId} />}
          </Panel>
        </>
      )}
      <div className="app-dashboard__extension-slot" data-feature-slot="C19">
        {selected && view === "overview" && <EngagementStudentPanel
          endpoint={`/api/tenants/${tenantId}/engagement/guardian/children/${selected.studentProfileId}`}
          title="Your child's streaks and badges"
        />}
      </div>
    </div>
  );
}
