import { useCallback, useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Icon, type IconName } from "../../../components/ui/Icon";
import { Button, EmptyState, PageHeader, Kpi, Panel, SkeletonCard } from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { selectPendingApprovalCount } from "../../notifications/hooks/useNotifications";
import { dashboardService, type DashboardMetricResult, type DashboardSummary } from "../api/dashboardService";
import { SetupGuideCard } from "./SetupGuideCard";
import { AdminOverview } from "./AdminOverview";
import { institutionService } from "../../institution-admin/api/institutionService";
import {
  roleDashboardByCode,
  roleOverrides,
  familyCopy,
  familyMetrics,
  familyQuickActions,
  NO_HERO_ROLES,
} from "../../role-previews/roleDashboardCatalog";
import { greeting, renderGreeting } from "../../../utils/greeting";
import { RolePortalFeed } from "./RolePortalFeed";
import { EngagementFeatureSwitch, EngagementLeadershipPanel, EngagementTeacherPanel } from "./EngagementPanels";

export interface RoleWorkspaceProps {
  name: string;
  roleCode: string;
}

type InstitutionSummary = { total: number; active: number };
type LiveMetric = { key: string; label: string; value: string; context: string; icon: IconName; href: string; status: DashboardMetricResult["status"]; trend?: Array<{ month?: string; amount?: number }> };

// Summary metrics are evaluated under the authenticated tenant and active institution scope.
const SCOPED_SUMMARY_ROLES = new Set([
  "SCHOOL_ADMIN",
  "COLLEGE_ADMIN",
  "SCHOOL_PRINCIPAL",
  "PRINCIPAL_COLLEGE",
]);

const ADMIN_ROLES = new Set(["UNIVERSITY_ADMIN", "COLLEGE_ADMIN", "SCHOOL_ADMIN", "MANAGEMENT"]);
const PRINCIPAL_ROLES = new Set(["PRINCIPAL_COLLEGE", "SCHOOL_PRINCIPAL"]);
const TEACHING_ROLES = new Set(["CLASS_TEACHER", "SUBJECT_TEACHER", "PROFESSOR", "ASSOCIATE_PROFESSOR", "ASSISTANT_PROFESSOR"]);

const rupees = (value: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(value);

export function RoleWorkspace({ name, roleCode }: RoleWorkspaceProps) {
  const pendingApprovalCount = useAppSelector(selectPendingApprovalCount);
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const activeInstitutionId = useAppSelector((s) => s.tenantPermissions?.current?.institutionId ?? "");
  const communityActions = useAppSelector((s) => s.tenantPermissions?.current?.allowedActions ?? []);
  const canManageStructure = communityActions.includes("STRUCTURE_MANAGE");
  // The server applies the authenticated tenant and institution RLS scope to every metric.
  // Institution-scoped roles load only their own figures; tenant-wide counts are omitted for LIST scope.
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [institutionSummary, setInstitutionSummary] = useState<InstitutionSummary | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [loadDenied, setLoadDenied] = useState(false);
  const [refreshVersion, setRefreshVersion] = useState(0);
  const [metricOverrides, setMetricOverrides] = useState<Record<string, DashboardMetricResult>>({});

  const role = roleDashboardByCode(roleCode);
  const metricContextRef = useRef({ tenantId, roleCode: role?.code, refreshVersion });
  metricContextRef.current = { tenantId, roleCode: role?.code, refreshVersion };

  const refresh = useCallback(() => setRefreshVersion((version) => version + 1), []);

  useEffect(() => {
    if (!role || !tenantId) {
      setSummary(null); setInstitutionSummary(null); setMetricOverrides({}); setLoadError(null); setLoadDenied(false); setLoading(false);
      return undefined;
    }
    const shouldLoadTenantSummary = SCOPED_SUMMARY_ROLES.has(role.code)
        || role.code === "MANAGEMENT";
    const shouldLoadInstitutions = role.code === "UNIVERSITY_ADMIN";
    if (!shouldLoadTenantSummary && !shouldLoadInstitutions) {
      setSummary(null); setInstitutionSummary(null); setMetricOverrides({}); setLoadError(null); setLoadDenied(false); setLoading(false);
      return undefined;
    }

    let active = true;
    setLoading(true);
    setLoadError(null);
    setLoadDenied(false);
    setSummary(null);
    setInstitutionSummary(null);
    setMetricOverrides({});

    const load = async () => {
      try {
        if (shouldLoadTenantSummary) {
          const response = await dashboardService.getSummary(tenantId);
          if (active) {
            setSummary(response.data);
            setInstitutionSummary(null);
          }
        } else {
          const response = await institutionService.listInstitutions(tenantId);
          if (active) {
            const items = Array.isArray(response.items) ? response.items : [];
            setInstitutionSummary({
              total: Number.isFinite(response.total) ? response.total : items.length,
              active: items.filter((item) => item.status === "ACTIVE").length,
            });
            setSummary(null);
          }
        }
      } catch (error) {
        if (active) {
          const status = (error as { response?: { status?: number } })?.response?.status;
          setLoadDenied(status === 403);
          setLoadError(status === 403
            ? "You don't have access to these dashboard figures. Contact your Admin if you need access."
            : "Could not load this. Try again, or contact your Admin.");
          setSummary(null);
          setInstitutionSummary(null);
        }
      } finally {
        if (active) setLoading(false);
      }
    };

    void load();
    return () => {
      active = false;
    };
  }, [role?.code, tenantId, refreshVersion]);

  // Re-read the setup progress when the person comes back to this tab, so steps finished on
  // another screen are ticked without a manual reload.
  useEffect(() => {
    const onVisible = () => { if (document.visibilityState === "visible") refresh(); };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [refresh]);

  if (!role) return null;
  const content = roleOverrides[role.code] ?? {
    ...familyCopy[role.family],
    title: `${role.name} dashboard`,
    focus: role.purpose,
    metrics: familyMetrics[role.family],
  };
  const quickActions = PRINCIPAL_ROLES.has(role.code)
    ? [
        { label: "Attendance", href: "/academic/attendance", description: "Review attendance registers and exceptions" },
        { label: "Results", href: "/academic/results", description: "Review results and publication readiness" },
        { label: "Notices", href: "/notices", description: "Institution-wide announcements and notices" },
      ]
    : TEACHING_ROLES.has(role.code)
      ? [
          { label: "Leave and requests", href: "/self-service", description: "Apply for leave and see your requests" },
          ...(activeInstitutionId ? [{ label: "My check-in", href: "/university/institutions/" + activeInstitutionId + "/staff-attendance/check-in", description: "Check in and out for your own work day (separate from student attendance)" }] : []),
        ]
    : role.code === "SCHOOL_ADMIN"
      ? [
          { label: "Classes & sections", href: "/university/setup/structure", description: "School academic structure and sections" },
          { label: "Users & roles", href: "/university/users", description: "Manage school identities and access" },
          { label: "Staff directory", href: "/university/staff", description: "Staff records and assignments" },
          { label: "Admissions", href: "/admissions/scrutiny", description: "Review applications and documents" },
          { label: "Timetable", href: "/academic/timetable", description: "Plan classes and teaching periods" },
          { label: "Fee structure", href: "/finance/structures", description: "Set up fees and invoices" },
          { label: "Notices", href: "/notices", description: "Publish a notice to staff, students and parents" },
        ]
      : role.code === "COLLEGE_ADMIN"
        ? [
            { label: "Academic setup", href: "/university/setup/structure", description: "Departments, programmes and academic structure" },
            { label: "Users & roles", href: "/university/users", description: "Manage college identities and access" },
            { label: "Staff directory", href: "/university/staff", description: "Faculty and staff records" },
            { label: "Admissions", href: "/admissions/scrutiny", description: "Review applications and documents" },
            { label: "Timetable", href: "/academic/timetable", description: "Plan classes and teaching periods" },
            { label: "Fee structure", href: "/finance/structures", description: "Set up fees and invoices" },
            { label: "Notices", href: "/notices", description: "Publish a notice to staff, students and parents" },
          ]
        : familyQuickActions[role.family] ?? [];
  const workspaceQuickActions = pendingApprovalCount > 0
    ? [...quickActions, { label: "Approval inbox", href: "/approvals", description: "Review approval requests assigned to your active role" }]
    : quickActions;
  // C18: show the small entry point only to roles granted at least one existing Community action.
  const canOpenCommunity = communityActions.some((action) => [
    "COMMUNITY_LIKE_COMMENT", "COMMUNITY_POST_DIRECT", "COMMUNITY_POST_SUBMIT",
    "COMMUNITY_POST_APPROVE", "COMMUNITY_COMMENT_HIDE", "EVENT_PROPOSE", "EVENT_APPROVE", "EVENT_RSVP",
  ].includes(action));
  const dashboardQuickActions = canOpenCommunity ? [...workspaceQuickActions, {
    label: "Upcoming events",
    href: "/community?view=events",
    description: "See approved events for your permitted audiences and open the academic calendar",
  }] : workspaceQuickActions;
  const isLeadershipDashboardRole = ADMIN_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code);
  const showHero = !TEACHING_ROLES.has(role.code) && !NO_HERO_ROLES.has(role.code) && !ADMIN_ROLES.has(role.code) && !PRINCIPAL_ROLES.has(role.code);

  const metricSpecs = role.code === "UNIVERSITY_ADMIN" ? [] :
    PRINCIPAL_ROLES.has(role.code) || role.code === "MANAGEMENT" ? [
      { key: "studentAttendanceToday", label: "Attendance today", icon: "users" as IconName, href: "/academic/attendance" },
      { key: "resultsAwaitingApproval", label: "Results awaiting approval", icon: "file-text" as IconName, href: "/academic/results" },
      { key: "overdueFees", label: "Overdue fees", icon: "clock" as IconName, href: "/finance/invoices" },
      { key: "staffOnLeave", label: "Staff on leave", icon: "users" as IconName, href: "/university/institutions" },
      { key: "pendingApprovals", label: "Pending approvals", icon: "file-text" as IconName, href: "/approvals" },
      { key: "substitutesNeededToday", label: "Substitutes needed today", icon: "calendar" as IconName, href: "/academic/timetable" },
    ] : ADMIN_ROLES.has(role.code) ? [
      { key: "students", label: "Students", icon: "users" as IconName, href: "/tenants/students" },
      { key: "staff", label: role.code === "COLLEGE_ADMIN" ? "Faculty and staff" : "Staff", icon: "users" as IconName, href: "/university/staff" },
      { key: "pendingAdmissions", label: "Pending admissions", icon: "file-text" as IconName, href: "/admissions/scrutiny" },
      { key: "documentsPending", label: "Documents pending", icon: "file-text" as IconName, href: "/admissions/scrutiny" },
      { key: "staffAttendanceToday", label: "Staff attendance today", icon: "calendar" as IconName, href: "/university/institutions" },
      { key: "studentAttendanceToday", label: "Student attendance today", icon: "users" as IconName, href: "/academic/attendance" },
      { key: "feesCollectedThisMonth", label: "Fees collected this month", icon: "chart" as IconName, href: "/finance/invoices" },
      { key: "feesDueToday", label: "Fees due today", icon: "clock" as IconName, href: "/finance/invoices" },
      { key: "overdueFees", label: "Overdue fees", icon: "clock" as IconName, href: "/finance/invoices" },
      { key: "pendingApprovals", label: "Pending approvals", icon: "file-text" as IconName, href: "/approvals" },
      { key: "revenueTrend", label: "Six-month revenue", icon: "chart" as IconName, href: "/finance/invoices" },
    ] : [];

  const formatMetric = (key: string, value: unknown): { value: string; context: string; trend?: Array<{ month?: string; amount?: number }> } => {
    if (key === "staffAttendanceToday" || key === "studentAttendanceToday") {
      const v = (value ?? {}) as Record<string, number>;
      const present = Number(v.present ?? 0);
      const absent = Number(v.absent ?? 0);
      const onLeave = Number(v.onLeave ?? 0);
      const extra = key === "staffAttendanceToday"
        ? Number(v.late ?? 0) + " late · " + Number(v.notYetIn ?? 0) + " not yet in"
        : Number(v.marked ?? 0) + " attendance marks";
      return { value: String(present) + " present", context: String(absent) + " absent · " + String(onLeave) + " on leave · " + extra };
    }
    if (key === "feesDueToday" || key === "overdueFees") {
      const v = (value ?? {}) as { amount?: number; invoices?: number };
      return { value: rupees(Number(v.amount ?? 0)), context: String(v.invoices ?? 0) + " invoices" };
    }
    if (key === "revenueTrend" && Array.isArray(value)) {
      const rows = value as Array<{ month?: string; amount?: number }>;
      const total = rows.reduce((sum, item) => sum + Number(item.amount ?? 0), 0);
      const latest = rows[rows.length - 1];
      return { value: rupees(total), context: "Six months · latest " + (latest?.month ?? "month") + ": " + rupees(Number(latest?.amount ?? 0)), trend: rows };
    }
    if (key === "feesCollectedThisMonth") return { value: rupees(Number(value ?? 0)), context: "Collected in the current month" };
    return { value: String(value ?? 0), context: summary?.institutionId ? "Current institution total" : summary?.institutionScope === "ALL" ? "All colleges total" : summary?.institutionScope === "LIST" ? "Assigned institutions total" : "Institution scope unavailable" };
  };

  const liveMetrics: LiveMetric[] = role.code === "UNIVERSITY_ADMIN" && institutionSummary
    ? [
        { key: "all-colleges", label: "All colleges", value: String(institutionSummary.total), context: "Tenant-wide institution total", icon: "building", href: "/university/institutions", status: "SUCCESS" },
        { key: "active-colleges", label: "Active colleges", value: String(institutionSummary.active), context: "Tenant-wide active college total", icon: "check-circle", href: "/university/institutions", status: "SUCCESS" },
      ]
    : role.code === "UNIVERSITY_ADMIN" ? []
    : metricSpecs.length > 0 ? metricSpecs.flatMap((spec): LiveMetric[] => {
        const base: DashboardMetricResult | undefined = metricOverrides[spec.key] ?? summary?.metrics?.[spec.key] ??
          (spec.key === "students" ? { status: summary?.totalStudents == null ? "ERROR" : "SUCCESS", value: summary?.totalStudents, message: "Could not load this. Try again, or contact your Admin." }
            : spec.key === "staff" ? { status: summary?.totalStaff == null ? "ERROR" : "SUCCESS", value: summary?.totalStaff, message: "Could not load this. Try again, or contact your Admin." }
              : undefined);
        const moneyMetric = ["feesCollectedThisMonth", "feesDueToday", "overdueFees", "revenueTrend"].includes(spec.key);
        if (base?.status === "DENIED" || (!base && moneyMetric)) return [];
        if (!base) return [{ ...spec, value: "—", context: "Could not load this. Try again, or contact your Admin.", status: "ERROR" }];
        if (base.status !== "SUCCESS") return [{ ...spec, value: "—", context: base.status === "LOADING" ? "Loading…" : base.message ?? "Could not load this. Try again, or contact your Admin.", status: base.status }];
        const formatted = formatMetric(spec.key, base.value);
        const institutionId = summary?.institutionId;
        const scopedHref = institutionId && spec.key === "staffAttendanceToday"
          ? "/university/institutions/" + institutionId + "/staff-attendance/register"
          : institutionId && spec.key === "staffOnLeave"
            ? "/university/institutions/" + institutionId + "/leave-calendar"
            : institutionId && spec.key === "substitutesNeededToday"
              ? "/university/institutions/" + institutionId + "/staff-attendance/register"
              : spec.href;
        return [{ ...spec, ...formatted, href: scopedHref, status: "SUCCESS" }];
      })
    : content.metrics.map((label, index) => ({
        key: "placeholder-" + index,
        label,
        value: "—",
        context: "Live data not connected for this metric",
        icon: index === 1 ? "clock" as IconName : index === 2 ? "chart" as IconName : "home" as IconName,
        href: "/dashboard",
        status: "ERROR" as const,
      }));

  // Money cards stay hidden until the first fee structure exists; before that they only show a confusing zero.
  const feesStepDone = summary?.setup?.find((step) => step.key === "fees")?.done;
  const hideMoney = Boolean(summary?.setup) && feesStepDone === false;
  const MONEY_KEYS = ["feesCollectedThisMonth", "feesDueToday", "overdueFees", "revenueTrend"];
  const ATTENTION_KEYS = ["pendingApprovals", "pendingAdmissions", "documentsPending", "overdueFees"];
  const visibleMetrics = hideMoney ? liveMetrics.filter((metric) => !MONEY_KEYS.includes(metric.key)) : liveMetrics;
  const isZero = (value: string) => /^[^d]*0$/.test(value.trim());
  const attentionMetrics = isLeadershipDashboardRole
    ? visibleMetrics.filter((metric) => ATTENTION_KEYS.includes(metric.key) && metric.status === "SUCCESS" && !isZero(metric.value))
    : [];
  const gridMetrics = visibleMetrics.filter((metric) => !attentionMetrics.includes(metric));

  const retryMetric = async (key: string) => {
    if (!tenantId) return;
    const requestContext = { tenantId, roleCode: role?.code, refreshVersion };
    const isCurrentContext = () => metricContextRef.current.tenantId === requestContext.tenantId
      && metricContextRef.current.roleCode === requestContext.roleCode
      && metricContextRef.current.refreshVersion === requestContext.refreshVersion;
    setMetricOverrides((current) => ({ ...current, [key]: { status: "LOADING" } }));
    try {
      const response = await dashboardService.getMetric(tenantId, key);
      if (isCurrentContext()) setMetricOverrides((current) => ({ ...current, [key]: response.data }));
    } catch (error) {
      if (!isCurrentContext()) return;
      const status = (error as { response?: { status?: number } })?.response?.status;
      setMetricOverrides((current) => ({ ...current, [key]: {
        status: status === 403 ? "DENIED" : "ERROR",
        message: status === 403
          ? "You don't have access to this information. Contact your Admin if you need access."
          : "Could not load this. Try again, or contact your Admin.",
      } }));
    }
  };

  const isLeadershipDashboard = isLeadershipDashboardRole;
  const isInstitutionAdmin = role.code === "SCHOOL_ADMIN" || role.code === "COLLEGE_ADMIN";
  const isEmptyInstitution = summary?.totalStudents === 0 && summary.totalStaff === 0;

  if (isInstitutionAdmin && tenantId) {
    return (
      <AdminOverview
        name={name}
        college={role.code === "COLLEGE_ADMIN"}
        tenantId={tenantId}
        institutionId={summary?.institutionId ?? activeInstitutionId}
        summary={summary}
        overrides={metricOverrides}
        loading={loading}
        loadError={loadError}
        loadDenied={loadDenied}
        onRefresh={refresh}
        onRetryMetric={(key) => void retryMetric(key)}
        extension={
          <div className="app-dashboard__extension-slot" data-feature-slot="C19">
            <EngagementLeadershipPanel tenantId={tenantId} />
            {activeInstitutionId && canManageStructure && <EngagementFeatureSwitch tenantId={tenantId} institutionId={activeInstitutionId} />}
          </div>
        }
      />
    );
  }

  return (
    <div className="app-dashboard app-page">
      {showHero ? (
        <section className="hero" aria-labelledby="workspace-hero-title">
          <div>
            <p className="kicker">{role.name}</p>
            <h2 className="hero__title" id="workspace-hero-title">
              {greeting()},{" "}
              <span className="app-greeting__name">{name}</span>.
            </h2>
            <p>{content.focus}</p>
            <a className="hero__cta" href="#workspace-actions">
              Quick navigation
              <Icon name="send" size={16} />
            </a>
          </div>
          <div className="hero__art" aria-hidden="true">
            <span className="halo" />
            <span className="leaf" />
            <span className="star" />
          </div>
        </section>
      ) : (
        <PageHeader title={renderGreeting(name)} description={`${role.name} · ${content.focus}`} />
      )}

      {tenantId && (ADMIN_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code)) && (
        <div className="app-dashboard__extension-slot" data-feature-slot="C19">
          {(ADMIN_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code)) && <EngagementLeadershipPanel tenantId={tenantId} />}
          {activeInstitutionId && ADMIN_ROLES.has(role.code) && canManageStructure
            && <EngagementFeatureSwitch tenantId={tenantId} institutionId={activeInstitutionId} />}
        </div>
      )}

      {summary?.setup && summary.totalStudents === 0 && summary.totalStaff === 0 && (
        <SetupGuideCard steps={summary.setup} institutionType={role.code === "COLLEGE_ADMIN" || role.code === "PRINCIPAL_COLLEGE" ? "COLLEGE" : "SCHOOL"} />
      )}

      {attentionMetrics.length > 0 && !loading && !loadError && (
        <Panel title="Needs your attention" description="Open items waiting for you">
          <div className="app-panel__body">
            <div className="kpi-grid">
              {attentionMetrics.map((metric) => (
                <article key={metric.key} className="app-dashboard__metric">
                  <Link to={metric.href} className="app-dashboard__metric-link" aria-label={metric.label + ": " + metric.value + ". Open " + metric.label + " list"}>
                    <Kpi label={metric.label} value={metric.value} context={metric.context} icon={metric.icon} showSparkline={false} />
                  </Link>
                </article>
              ))}
            </div>
          </div>
        </Panel>
      )}

      {!TEACHING_ROLES.has(role.code) && !(isLeadershipDashboard && isEmptyInstitution) && (
      <Panel
        title={TEACHING_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code) || role.code === "SCHOOL_ADMIN" || role.code === "COLLEGE_ADMIN" ? "Today" : content.title}
        description={isLeadershipDashboard ? "Select a card to open the list behind it." : "Key figures for your role"}
      >
        <div className="app-panel__body">
          {loading && !summary && (
            <div className="kpi-grid" aria-label="Loading dashboard metrics">
              {Array.from({ length: 6 }, (_, index) => <SkeletonCard key={index} />)}
            </div>
          )}
          {loadError && !summary && (
            <div className="app-dashboard__data-status" role="alert">
              <span>{loadError}</span>
              {!loadDenied && <Button size="sm" variant="secondary" onClick={refresh}>Try again</Button>}
            </div>
          )}
          {gridMetrics.length > 0 && !loading && !loadError && (
            <div className="kpi-grid">
              {gridMetrics.map((metric) => (
                <article key={metric.key} className="app-dashboard__metric">
                  <Link to={metric.href} className="app-dashboard__metric-link" aria-label={metric.label + ": " + metric.value + ". Open " + metric.label + " list"}>
                    <Kpi label={metric.label} value={metric.value} context={metric.context} icon={metric.icon} showSparkline={false} />
                    {metric.trend && metric.trend.length > 0 && (
                      <div className="app-dashboard__revenue-trend" role="img" aria-label={"Six-month revenue trend: " + metric.trend.map((point) => point.month + " " + rupees(Number(point.amount ?? 0))).join(", ")} style={{ display: "flex", alignItems: "end", gap: "var(--space-1)", height: "2.5rem", marginTop: "var(--space-2)" }}>
                        {metric.trend.map((point) => {
                          const max = Math.max(1, ...metric.trend!.map((item) => Number(item.amount ?? 0)));
                          const height = Math.max(6, (Number(point.amount ?? 0) / max) * 100);
                          return <span key={point.month} title={String(point.month) + ": " + rupees(Number(point.amount ?? 0))} style={{ height: String(height) + "%", background: "var(--color-primary)", flex: 1, borderRadius: "var(--radius-sm)" }} />;
                        })}
                      </div>
                    )}
                  </Link>
                  {metric.status === "ERROR" && <Button size="sm" variant="secondary" onClick={() => void retryMetric(metric.key)}>Try again</Button>}
                  {metric.status === "LOADING" && <span className="app-dashboard__data-status">Loading…</span>}
                </article>
              ))}
            </div>
          )}
          {hideMoney && isLeadershipDashboard && summary && (
            <p className="app-dashboard__data-status" role="note">
              <span>Fee figures appear after you create your first fee structure. <Link to="/finance/structures">Set up fees</Link></span>
            </p>
          )}
          {summary && visibleMetrics.length === 0 && role.code !== "UNIVERSITY_ADMIN" && (
            <EmptyState title="No dashboard metrics available" description="Your role does not currently have access to dashboard figures. Contact your Admin if you need access." />
          )}
          {role.code === "UNIVERSITY_ADMIN" && institutionSummary && (
            <p className="app-dashboard__data-status" role="note">
              These are tenant-wide totals for all colleges, not per-college figures. Per-college figures need institution scope.
            </p>
          )}
          {isLeadershipDashboard && summary && (
            <div className="app-dashboard__data-status" aria-live="polite">
              
              <button type="button" className="app-dashboard__refresh" onClick={refresh} disabled={loading}>
                <Icon name="refresh" size={15} />
                {loading ? "Refreshing" : "Refresh all"}
              </button>
            </div>
          )}
        </div>
      </Panel>
      )}


      {summary?.setup && !(summary.totalStudents === 0 && summary.totalStaff === 0) && (
        <SetupGuideCard steps={summary.setup} institutionType={role.code === "COLLEGE_ADMIN" || role.code === "PRINCIPAL_COLLEGE" ? "COLLEGE" : "SCHOOL"} />
      )}

      {TEACHING_ROLES.has(role.code) && (
        <>
          {tenantId && <div className="app-content-grid">
            <RolePortalFeed title="Today’s timetable" endpoint={`/api/tenants/${tenantId}/portal/teacher/timetable`} emptyTitle="No published periods today" emptyMessage="No published slots are assigned to you today. Contact your Academic Admin if you expected a class." description="Your classes today, including any you are covering" notAssignedMessage="You have no classes yet. Your school admin assigns classes and subjects under Academic structure." actionHref="/academic/timetable" actionLabel="Open timetable" />
            <RolePortalFeed title="Classes needing attendance" endpoint={`/api/tenants/${tenantId}/portal/teacher/attendance-to-mark`} emptyTitle="All attendance marked" emptyMessage="There are no scheduled classes awaiting your attendance marking today." description="Your classes still waiting for today's attendance" notAssignedMessage="No classes are assigned to you yet, so there is no attendance to mark." actionHref="/academic/attendance" actionLabel="Open marking screen" />
            <RolePortalFeed title="Homework to check" endpoint={`/api/tenants/${tenantId}/portal/teacher/homework-to-check`} emptyTitle="No homework to check" emptyMessage="There are no submitted homework items awaiting your review." description="Submitted homework waiting for you" notAssignedMessage="No subjects are assigned to you yet, so there is no homework to check." actionHref="/academic/assignments/review" actionLabel="Open submissions to check" />
            <RolePortalFeed title="Marks due" endpoint={`/api/tenants/${tenantId}/portal/teacher/marks-due`} emptyTitle="No marks due" emptyMessage="There are no draft or returned marks submissions awaiting your entry." description="Marks you still need to enter" notAssignedMessage="No subjects are assigned to you yet, so no marks are due." actionHref="/academic/marks" actionLabel="Open marks entry" />
            <RolePortalFeed title="My leave balance" endpoint={`/api/tenants/${tenantId}/me/leave-balances`} emptyTitle="No leave balance yet" emptyMessage="Your leave balance isn't set up for this year. Ask HR or your school admin." description="Your own staff leave" />
          </div>}
          {tenantId && <EngagementTeacherPanel tenantId={tenantId} endpoint={`/api/tenants/${tenantId}/engagement/teacher`} />}
        </>
      )}

      {content.panels.length > 0 && !TEACHING_ROLES.has(role.code) && role.code !== "SCHOOL_ADMIN" && role.code !== "COLLEGE_ADMIN" && (
        <section className="app-role-insights" aria-label={`${role.name} work areas`}>
          <div className="app-role-insights__heading">
            <div>
              <p className="app-eyebrow">{isLeadershipDashboard ? "LEADERSHIP & OPERATIONS" : "ROLE WORKSPACE"}</p>
              <h2>{TEACHING_ROLES.has(role.code) ? "Today" : PRINCIPAL_ROLES.has(role.code) ? "Institution oversight" : ADMIN_ROLES.has(role.code) ? "Administration work areas" : "Your work areas"}</h2>
            </div>
          </div>
          <div className="app-role-insight-grid">
            {content.panels.map(([title, eyebrow, description]) => (
              <article className="app-role-insight" key={title}>
                <p className="app-eyebrow">{eyebrow}</p>
                <h3>{title}</h3>
                <p>{description}</p>
              </article>
            ))}
          </div>
        </section>
      )}

      <Panel
        id="workspace-actions"
        title="Common tasks"
        description="Start the work you do most often."
      >
        <div className="app-action-grid">
          {dashboardQuickActions.map((action) => (
            <Link key={action.href} to={action.href} className="app-action-tile">
              <span className="app-action-tile__label">{action.label}</span>
              <span className="app-action-tile__desc">{action.description}</span>
            </Link>
          ))}
        </div>
      </Panel>
    </div>
  );
}
