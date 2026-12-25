import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Icon, type IconName } from "../../../components/ui/Icon";
import { Button, EmptyState, ErrorState, PageHeader, Kpi, Panel, SkeletonCard } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { selectPendingApprovalCount } from "../../notifications/hooks/useNotifications";
import { dashboardService, type DashboardMetricResult, type DashboardSummary } from "../api/dashboardService";
import { SetupGuideCard } from "./SetupGuideCard";
import { AdminOverview } from "./AdminOverview";
import {
  roleDashboardByCode,
  roleOverrides,
  familyCopy,
  familyMetrics,
  NO_HERO_ROLES,
} from "../../role-previews/roleDashboardCatalog";
import { greeting, renderGreeting } from "../../../utils/greeting";

/** Work-area cards that have a real page behind them (TC-19). The others are descriptions only. */
const WORK_AREA_LINKS: Record<string, string> = {
  "Approval desk": "/approvals",
  "Final approval desk": "/approvals",
};
import { RolePortalFeed } from "./RolePortalFeed";
import { SchoolLeadershipPanel } from "./SchoolLeadershipPanel";
import { ClassParentContactsPanel } from "./ClassParentContactsPanel";
import { EngagementFeatureSwitch, EngagementLeadershipPanel, EngagementTeacherPanel } from "./EngagementPanels";
import {
  ADMIN_ROLES,
  ATTENTION_KEYS,
  MONEY_KEYS,
  PRINCIPAL_ROLES,
  SCOPED_SUMMARY_ROLES,
  TEACHING_ROLES,
  buildQuickActions,
  formatMetric,
  metricSpecsFor,
  rupees,
  teacherFeeds,
} from "./roleWorkspaceConfig";

export interface RoleWorkspaceProps {
  name: string;
  roleCode: string;
}

type InstitutionSummary = { total: number; active: number };
type LiveMetric = { key: string; label: string; value: string; context: string; icon: IconName; href: string; status: DashboardMetricResult["status"]; trend?: Array<{ month?: string; amount?: number }> };

const LOAD_FAILED = "Could not load this. Try again, or contact your Admin.";
// Coming back to the tab only re-reads the figures if the last read is older than this.
const FOCUS_REFRESH_MS = 60_000;

const isZero = (value: string) => /^[^d]*0$/.test(value.trim());

type RoleInfo = NonNullable<ReturnType<typeof roleDashboardByCode>>;
type RoleContent = { title: string; focus: string; metrics: string[]; panels: Array<[string, string, string]> };

/** Turns the loaded summary into the cards the dashboard shows. Pure, so it can be memoised. */
function deriveMetrics(
  role: RoleInfo,
  summary: DashboardSummary | null,
  overrides: Record<string, DashboardMetricResult>,
  institutionSummary: InstitutionSummary | null,
) {
  const isLeadership = ADMIN_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code);
  const metricSpecs = metricSpecsFor(role.code);

  const liveMetrics: LiveMetric[] = role.code === "UNIVERSITY_ADMIN" && institutionSummary
    ? [
        { key: "all-colleges", label: "All colleges", value: String(institutionSummary.total), context: "Tenant-wide institution total", icon: "building", href: "/admin/institutions", status: "SUCCESS" },
        { key: "active-colleges", label: "Active colleges", value: String(institutionSummary.active), context: "Tenant-wide active college total", icon: "check-circle", href: "/admin/institutions", status: "SUCCESS" },
      ]
    : role.code === "UNIVERSITY_ADMIN" ? []
    : metricSpecs.length > 0 ? metricSpecs.flatMap((spec): LiveMetric[] => {
        const base: DashboardMetricResult | undefined = overrides[spec.key] ?? summary?.metrics?.[spec.key] ??
          (spec.key === "students" ? { status: summary?.totalStudents == null ? "ERROR" : "SUCCESS", value: summary?.totalStudents, message: LOAD_FAILED }
            : spec.key === "staff" ? { status: summary?.totalStaff == null ? "ERROR" : "SUCCESS", value: summary?.totalStaff, message: LOAD_FAILED }
              : undefined);
        const moneyMetric = MONEY_KEYS.includes(spec.key);
        if (base?.status === "DENIED" || (!base && moneyMetric)) return [];
        if (!base) return [{ ...spec, value: "—", context: LOAD_FAILED, status: "ERROR" }];
        if (base.status !== "SUCCESS") return [{ ...spec, value: "—", context: base.status === "LOADING" ? "Loading…" : base.message ?? LOAD_FAILED, status: base.status }];
        const formatted = formatMetric(spec.key, base.value, summary);
        const institutionId = summary?.institutionId;
        const scopedHref = institutionId && spec.key === "staffAttendanceToday"
          ? "/admin/institutions/" + institutionId + "/staff-attendance/register"
          : institutionId && spec.key === "staffOnLeave"
            ? "/admin/institutions/" + institutionId + "/leave-calendar"
            : institutionId && spec.key === "substitutesNeededToday"
              ? "/admin/institutions/" + institutionId + "/staff-attendance/register"
              : spec.href;
        return [{ ...spec, ...formatted, href: scopedHref, status: "SUCCESS" }];
      })
    // CI-018: roles with no live metric specs (for example the Accountant) must not show dead
    // placeholder cards that only link back to /dashboard. They lead with their role panels and
    // the working Common tasks instead. Live figures are added per role when the backend supports them.
    : [];

  // Money cards stay hidden until the first fee structure exists; before that they only show a confusing zero.
  const feesStepDone = summary?.setup?.find((step) => step.key === "fees")?.done;
  const hideMoney = Boolean(summary?.setup) && feesStepDone === false;
  const visibleMetrics = hideMoney ? liveMetrics.filter((metric) => !MONEY_KEYS.includes(metric.key)) : liveMetrics;
  const attentionMetrics = isLeadership
    ? visibleMetrics.filter((metric) => ATTENTION_KEYS.includes(metric.key) && metric.status === "SUCCESS" && !isZero(metric.value))
    : [];
  const gridMetrics = visibleMetrics.filter((metric) => !attentionMetrics.includes(metric));
  return { hideMoney, visibleMetrics, attentionMetrics, gridMetrics };
}

function MetricCards({ metrics, onRetry, showTrend = false }: { metrics: LiveMetric[]; onRetry?: (key: string) => void; showTrend?: boolean }) {
  return (
    <div className="kpi-grid">
      {metrics.map((metric) => (
        <article key={metric.key} className={"app-dashboard__metric" + (onRetry && metric.status === "ERROR" ? " app-dashboard__metric--retry" : "")}>
          <Link to={metric.href} className="app-dashboard__metric-link" aria-label={metric.label + ": " + metric.value + ". Open " + metric.label + " list"}>
            <Kpi label={metric.label} value={metric.value} context={metric.context} icon={metric.icon} showSparkline={false} />
            {showTrend && metric.trend && metric.trend.length > 0 && (
              <div className="app-dashboard__revenue-trend" role="img" aria-label={"Six-month revenue trend: " + metric.trend.map((point) => point.month + " " + rupees(Number(point.amount ?? 0))).join(", ")} style={{ display: "flex", alignItems: "end", gap: "var(--space-1)", height: "2.5rem", marginTop: "var(--space-2)" }}>
                {metric.trend.map((point) => {
                  const max = Math.max(1, ...metric.trend!.map((item) => Number(item.amount ?? 0)));
                  const height = Math.max(6, (Number(point.amount ?? 0) / max) * 100);
                  return <span key={point.month} title={String(point.month) + ": " + rupees(Number(point.amount ?? 0))} style={{ height: String(height) + "%", background: "var(--color-primary)", flex: 1, borderRadius: "var(--radius-sm)" }} />;
                })}
              </div>
            )}
          </Link>
          {/* Retest 22 Dec: retry and loading sit INSIDE the card (bottom-right corner), not as a button below it.
              The button is a sibling of the card link (a button inside a link is invalid) drawn over the card. */}
          {onRetry && metric.status === "ERROR" && (
            <button type="button" className="app-dashboard__metric-retry" onClick={() => onRetry(metric.key)}
              aria-label={"Try again: " + metric.label} title="Try again">
              <Icon name="refresh" size={16} />
            </button>
          )}
          {onRetry && metric.status === "LOADING" && <span className="app-dashboard__metric-status" role="status">Loading…</span>}
        </article>
      ))}
    </div>
  );
}

export function RoleWorkspace({ name, roleCode }: RoleWorkspaceProps) {
  const pendingApprovalCount = useAppSelector(selectPendingApprovalCount);
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const activeInstitutionId = useAppSelector((s) => s.tenantPermissions?.current?.institutionId ?? "");
  const communityActions = useAppSelector((s) => s.tenantPermissions?.current?.allowedActions ?? []);
  const canManageStructure = communityActions.includes("STRUCTURE_MANAGE");
  // The server applies the authenticated tenant and institution RLS scope to every metric.
  // Institution-scoped roles load only their own figures; tenant-wide counts are omitted for LIST scope.
  const [summary, setSummary] = useState<DashboardSummary | null>(null);
  const [summaryLoading, setSummaryLoading] = useState(false);
  const [summaryError, setSummaryError] = useState<string | null>(null);
  const [summaryDenied, setSummaryDenied] = useState(false);
  const [refreshVersion, setRefreshVersion] = useState(0);
  const [metricOverrides, setMetricOverrides] = useState<Record<string, DashboardMetricResult>>({});
  const lastLoadRef = useRef(0);

  const role = roleDashboardByCode(roleCode);
  const isUniversityAdmin = role?.code === "UNIVERSITY_ADMIN";
  const loadsSummary = Boolean(role && tenantId && (SCOPED_SUMMARY_ROLES.has(role.code) || role.code === "MANAGEMENT"));
  const metricContextRef = useRef({ tenantId, roleCode: role?.code, refreshVersion });
  metricContextRef.current = { tenantId, roleCode: role?.code, refreshVersion };

  // University Admin reads the shared, cached institution list instead of its own copy.
  const institutions = useInstitutions(tenantId, { enabled: isUniversityAdmin });
  const reloadInstitutions = institutions.reload;
  const institutionSummary = useMemo<InstitutionSummary | null>(() => {
    if (!isUniversityAdmin || institutions.loading || institutions.error) return null;
    return {
      total: institutions.institutions.length,
      active: institutions.institutions.filter((item) => item.status === "ACTIVE").length,
    };
  }, [isUniversityAdmin, institutions.loading, institutions.error, institutions.institutions]);

  const refresh = useCallback(() => {
    setRefreshVersion((version) => version + 1);
    if (isUniversityAdmin) void reloadInstitutions();
  }, [isUniversityAdmin, reloadInstitutions]);

  // A different person, role or tenant starts clean. A plain refresh does not clear anything, so
  // the figures on screen stay put while the new ones load (no flashing skeletons).
  useEffect(() => {
    setSummary(null);
    setMetricOverrides({});
    setSummaryError(null);
    setSummaryDenied(false);
  }, [role?.code, tenantId]);

  useEffect(() => {
    if (!loadsSummary || !tenantId) {
      setSummaryLoading(false);
      return undefined;
    }
    let active = true;
    lastLoadRef.current = Date.now();
    setSummaryLoading(true);
    setSummaryError(null);
    setSummaryDenied(false);
    const load = async () => {
      try {
        const response = await dashboardService.getSummary(tenantId);
        if (active) {
          setSummary(response.data);
          setMetricOverrides({});
        }
      } catch (error) {
        if (active) {
          const status = (error as { response?: { status?: number } })?.response?.status;
          setSummaryDenied(status === 403);
          setSummaryError(status === 403
            ? "You don't have access to these dashboard figures. Contact your Admin if you need access."
            : LOAD_FAILED);
        }
      } finally {
        if (active) setSummaryLoading(false);
      }
    };
    void load();
    return () => {
      active = false;
    };
  }, [loadsSummary, tenantId, role?.code, refreshVersion]);

  // Re-read the setup progress when the person comes back to this tab, so steps finished on
  // another screen are ticked without a manual reload. Quick tab switches do not refetch.
  useEffect(() => {
    if (!loadsSummary) return undefined;
    const onVisible = () => {
      if (document.visibilityState === "visible" && Date.now() - lastLoadRef.current > FOCUS_REFRESH_MS) refresh();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [loadsSummary, refresh]);

  const loading = summaryLoading || (isUniversityAdmin && institutions.loading);
  const institutionStatus = (institutions.error as { response?: { status?: number } } | null)?.response?.status;
  const loadError = summaryError ?? (isUniversityAdmin && institutions.error
    ? (institutionStatus === 403 ? "You don't have access to these dashboard figures. Contact your Admin if you need access." : LOAD_FAILED)
    : null);
  const loadDenied = summaryDenied || (isUniversityAdmin && institutionStatus === 403);

  const content = useMemo<RoleContent | null>(() => role
    ? (roleOverrides[role.code] as RoleContent | undefined) ?? {
        ...familyCopy[role.family],
        title: `${role.name} dashboard`,
        focus: role.purpose,
        metrics: familyMetrics[role.family],
      }
    : null, [role]);

  const dashboardQuickActions = useMemo(
    () => role
      ? buildQuickActions(role.code, role.family, { activeInstitutionId, pendingApprovalCount, grantedActions: communityActions })
      : [],
    [role, activeInstitutionId, pendingApprovalCount, communityActions],
  );

  const derived = useMemo(
    () => role && content ? deriveMetrics(role, summary, metricOverrides, institutionSummary) : null,
    [role, content, summary, metricOverrides, institutionSummary],
  );
  const feeds = useMemo(() => (tenantId ? teacherFeeds(tenantId) : []), [tenantId]);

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
          : LOAD_FAILED,
      } }));
    }
  };

  if (!role || !content || !derived) return null;
  const { hideMoney, visibleMetrics, attentionMetrics, gridMetrics } = derived;
  const isLeadershipDashboard = ADMIN_ROLES.has(role.code) || PRINCIPAL_ROLES.has(role.code);
  const isTeacher = TEACHING_ROLES.has(role.code);
  const showHero = !isTeacher && !NO_HERO_ROLES.has(role.code) && !isLeadershipDashboard;
  const isInstitutionAdmin = role.code === "SCHOOL_ADMIN" || role.code === "COLLEGE_ADMIN";
  const isEmptyInstitution = summary?.totalStudents === 0 && summary.totalStaff === 0;
  const institutionType = role.code === "COLLEGE_ADMIN" || role.code === "PRINCIPAL_COLLEGE" ? "COLLEGE" : "SCHOOL";
  // While a refresh runs, keep showing what is already on screen. Skeletons are for the first load only.
  const firstLoad = loading && !summary && !institutionSummary;
  const showFigures = !firstLoad && (!loadError || Boolean(summary) || Boolean(institutionSummary));

  const engagementSlot = tenantId && isLeadershipDashboard && (
    <div className="app-dashboard__extension-slot" data-feature-slot="C19">
      <EngagementLeadershipPanel tenantId={tenantId} />
      {activeInstitutionId && ADMIN_ROLES.has(role.code) && canManageStructure
        && <EngagementFeatureSwitch tenantId={tenantId} institutionId={activeInstitutionId} />}
    </div>
  );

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
        refreshKey={refreshVersion}
        onRefresh={refresh}
        onRetryMetric={(key) => void retryMetric(key)}
        extension={engagementSlot}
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

      {engagementSlot}

      {summary?.setup && summary.totalStudents === 0 && summary.totalStaff === 0 && (
        <SetupGuideCard steps={summary.setup} institutionType={institutionType} tenantId={tenantId} institutionId={summary.institutionId ?? activeInstitutionId} />
      )}

      {attentionMetrics.length > 0 && showFigures && (
        <Panel title="Needs your attention" description="Open items waiting for you">
          <div className="app-panel__body">
            <MetricCards metrics={attentionMetrics} />
          </div>
        </Panel>
      )}

      {!isTeacher && !(isLeadershipDashboard && isEmptyInstitution) && (loadsSummary || isUniversityAdmin || gridMetrics.length > 0) && (
      <Panel
        title={PRINCIPAL_ROLES.has(role.code) ? "Today" : content.title}
        description={isLeadershipDashboard ? "Select a card to open the list behind it." : "Key figures for your role"}
      >
        <div className="app-panel__body">
          {firstLoad && (
            <div className="kpi-grid" aria-label="Loading dashboard metrics">
              {Array.from({ length: 6 }, (_, index) => <SkeletonCard key={index} />)}
            </div>
          )}
          {loadError && !summary && !institutionSummary && (
            <ErrorState
              title={loadDenied ? "No access" : "Could not load the dashboard"}
              message={loadError}
              action={!loadDenied ? <Button size="sm" variant="secondary" onClick={refresh}>Try again</Button> : undefined}
            />
          )}
          {gridMetrics.length > 0 && showFigures && (
            <MetricCards metrics={gridMetrics} onRetry={(key) => void retryMetric(key)} showTrend />
          )}
          {hideMoney && isLeadershipDashboard && summary && (
            <p className="app-dashboard__data-status" role="note">
              <span>Fee figures appear after you create your first fee structure. <Link to="/finance/structures">Set up fees</Link></span>
            </p>
          )}
          {summary && visibleMetrics.length === 0 && !isUniversityAdmin && (
            <EmptyState title="No dashboard metrics available" description="Your role does not currently have access to dashboard figures. Contact your Admin if you need access." />
          )}
          {isUniversityAdmin && institutionSummary && (
            <p className="app-dashboard__data-status" role="note">
              These are tenant-wide totals for all colleges, not per-college figures. Per-college figures need institution scope.
            </p>
          )}
          {isLeadershipDashboard && summary && (
            <div className="app-dashboard__data-status" aria-live="polite">
              <Button variant="tertiary" size="sm" onClick={refresh} disabled={loading} busy={loading}>
                <Icon name="refresh" size={15} spin={loading} />
                {loading ? "Refreshing" : "Refresh all"}
              </Button>
            </div>
          )}
        </div>
      </Panel>
      )}

      {summary?.setup && !(summary.totalStudents === 0 && summary.totalStaff === 0) && (
        <SetupGuideCard steps={summary.setup} institutionType={institutionType} tenantId={tenantId} institutionId={summary.institutionId ?? activeInstitutionId} />
      )}

      {isTeacher && tenantId && (
        <>
          <div className="app-content-grid">
            {feeds.map((feed) => <RolePortalFeed key={feed.endpoint} {...feed} />)}
          </div>
          <SchoolLeadershipPanel tenantId={tenantId} />
          <ClassParentContactsPanel tenantId={tenantId} />
          <EngagementTeacherPanel tenantId={tenantId} endpoint={`/api/tenants/${tenantId}/engagement/teacher`} />
        </>
      )}

      {content.panels.length > 0 && !isTeacher && !isInstitutionAdmin && (
        <section className="app-role-insights" aria-label={`${role.name} work areas`}>
          <div className="app-role-insights__heading">
            <div>
              <p className="app-eyebrow">{isLeadershipDashboard ? "Leadership and operations" : "Role workspace"}</p>
              <h2>{PRINCIPAL_ROLES.has(role.code) ? "Institution oversight" : ADMIN_ROLES.has(role.code) ? "Administration work areas" : "Your work areas"}</h2>
            </div>
          </div>
          <div className="app-role-insight-grid">
            {content.panels.map(([title, eyebrow, description]) => {
              // TC-19: a card that looks like a tile must either open its page or read as information only.
              const href = WORK_AREA_LINKS[title];
              return href ? (
                <Link className="app-role-insight app-role-insight--link" to={href} key={title}>
                  <p className="app-eyebrow">{eyebrow}</p>
                  <h3>{title}</h3>
                  <p>{description}</p>
                  <span className="app-role-insight__open">Open <Icon name="chevron-right" size={14} aria-hidden="true" /></span>
                </Link>
              ) : (
                <article className="app-role-insight" key={title}>
                  <p className="app-eyebrow">{eyebrow}</p>
                  <h3>{title}</h3>
                  <p>{description}</p>
                </article>
              );
            })}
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
