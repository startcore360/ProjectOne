import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import api from "../../services/axios";
import { Badge, Button, ErrorState, MetricCard, Notice, PageHeader, Panel, SkeletonMetricCard, useConfirm } from "../../design-system/components";
import "./SupportSessionDashboard.css";
import type { SupportSessionState } from "./useSupportSession";

export interface SupportSessionDashboardProps {
  session: SupportSessionState | null;
  onEndSession: () => void;
}

interface DiagnosticSummary {
  classesCount: number | null;
  academicSessionsCount: number | null;
  departmentsCount: number | null;
  rolesCount: number | null;
  academicSessions: Array<{ academicSessionId: string; sessionLabel: string; isCurrent?: boolean }>;
}

export function SupportSessionDashboard({ session, onEndSession }: SupportSessionDashboardProps) {
  const navigate = useNavigate();
  const [loading, setLoading] = useState(true);
  const [data, setData] = useState<DiagnosticSummary>({
    classesCount: null,
    academicSessionsCount: null,
    departmentsCount: null,
    rolesCount: null,
    academicSessions: [],
  });
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const { confirm, dialog } = useConfirm();
  const [timeRemaining, setTimeRemaining] = useState<string>("");
  const [tenantName, setTenantName] = useState<string>("");

  const tenantId = session?.tenantId;
  const ticketNumber = session?.ticketNumber || "Active ticket";
  const expiresAt = session?.expiresAt;

  useEffect(() => {
    if (!expiresAt) return;
    const updateCountdown = () => {
      const diff = new Date(expiresAt).getTime() - Date.now();
      if (diff <= 0) {
        setTimeRemaining("Session expired");
        return;
      }
      const hours = Math.floor(diff / (1000 * 60 * 60));
      const mins = Math.floor((diff % (1000 * 60 * 60)) / (1000 * 60));
      const secs = Math.floor((diff % (1000 * 60)) / 1000);
      setTimeRemaining(`${hours}h ${mins}m ${secs}s`);
    };
    updateCountdown();
    const interval = setInterval(updateCountdown, 1000);
    return () => clearInterval(interval);
  }, [expiresAt]);

  useEffect(() => {
    if (!tenantId) {
      setLoading(false);
      return;
    }
    let isCurrent = true;
    api.get(`/platform/tenants/${tenantId}`)
      .then((res) => { if (isCurrent && res.data?.name) setTenantName(res.data.name); })
      .catch(() => {});
    const fetchDiagnostics = async () => {
      setLoading(true);
      try {
        const [sessionsRes, classesRes, deptsRes, rolesRes] = await Promise.allSettled([
          api.get(`/tenants/${tenantId}/academic-sessions`),
          api.get(`/tenants/${tenantId}/classes`),
          api.get(`/tenants/${tenantId}/departments`),
          api.get(`/tenants/${tenantId}/roles`),
        ]);

        if (!isCurrent) return;

        const listOf = (result: PromiseSettledResult<{ data: unknown }>): unknown[] | null =>
          result.status === "fulfilled" && Array.isArray(result.value.data) ? result.value.data : null;
        const sessions = listOf(sessionsRes);
        const classes = listOf(classesRes);
        const depts = listOf(deptsRes);
        const roles = listOf(rolesRes);

        setLoadFailed(sessions === null && classes === null && depts === null && roles === null);
        setData({
          academicSessionsCount: sessions?.length ?? null,
          classesCount: classes?.length ?? null,
          departmentsCount: depts?.length ?? null,
          rolesCount: roles?.length ?? null,
          academicSessions: ((sessions ?? []) as DiagnosticSummary["academicSessions"]).slice(0, 5),
        });
      } catch {
        if (isCurrent) setLoadFailed(true);
      } finally {
        if (isCurrent) setLoading(false);
      }
    };

    void fetchDiagnostics();
    return () => {
      isCurrent = false;
    };
  }, [tenantId, reloadKey]);

  async function endWithConfirm() {
    const ok = await confirm({
      title: "End this support session?",
      message: "The temporary access ends right away and you return to the Platform Console. To look again, you need a new support session.",
      confirmLabel: "End session",
    });
    if (ok) onEndSession();
  }

  const show = (value: number | null) => (value === null ? "Not available" : String(value));
  const links = [
    { title: "Academic structure", hint: "Inspect configured departments, programs, classes, sections and catalog.", to: "/admin/setup/structure", label: "Inspect" },
    { title: "Calendar and sessions", hint: "Review calendar events, exam schedules and session dates.", to: "/admin/setup/calendar-events", label: "Inspect" },
    { title: "Support session status", hint: "Review the ticket authorization terms and the read-only limits.", to: "/support", label: "Review" },
  ];

  return (
    <div className="app-page">
      {dialog}
      <PageHeader
        title="Support investigation overview"
        description={`You are in a view-only support session for ticket ${ticketNumber}. Use it to investigate the issue. Nothing can be changed.`}
        actions={
          <Button variant="secondary" onClick={() => void endWithConfirm()}>
            End support session
          </Button>
        }
      />

      <Notice tone="info" inline>
        <strong>Read-only mode is on.</strong> You are troubleshooting this tenant with the customer's permission. Nothing can be changed, and every read is recorded in the audit logs.
      </Notice>

      <div className="kpi-grid support-kpis">
        <MetricCard label="Ticket reference" value={ticketNumber} note="Customer authorization reference" />
        <MetricCard
          label="Time remaining"
          value={timeRemaining || "Active"}
          note={expiresAt ? `Expires at ${new Date(expiresAt).toLocaleTimeString()}` : "Session active"}
        />
        <MetricCard label="Access scope" value="Tenant read-only" note="Changes are blocked" />
        {tenantName || !loading ? (
          <MetricCard
            label="Tenant"
            value={tenantName || (tenantId ? `${tenantId.slice(0, 8)}…` : "Connected")}
            note={tenantName && tenantId ? `ID: ${tenantId.slice(0, 8)}…` : "Active institution workspace"}
          />
        ) : (
          <SkeletonMetricCard />
        )}
      </div>

      <div className="support-grid">
        <Panel title="Institution structure status" description="Current counts for this institution, shown to help with the investigation. This is view only.">
          {loading ? (
            <div className="support-counts" role="status" aria-busy="true" aria-label="Loading institution counts">
              {[0, 1, 2, 3].map((i) => (
                <SkeletonMetricCard key={i} />
              ))}
            </div>
          ) : loadFailed ? (
            <ErrorState
              title="We could not load the counts"
              message="The institution details could not be read. Check your connection and try again."
              action={<Button variant="secondary" onClick={() => setReloadKey((n) => n + 1)}>Try again</Button>}
            />
          ) : (
            <>
              <div className="support-counts">
                {[
                  ["Classes", data.classesCount],
                  ["Sessions", data.academicSessionsCount],
                  ["Departments", data.departmentsCount],
                  ["Roles", data.rolesCount],
                ].map(([label, value]) => (
                  <div key={label as string} className="support-count">
                    <div className="app-muted support-count__label">{label}</div>
                    <div className="support-count__value">{show(value as number | null)}</div>
                  </div>
                ))}
              </div>
              {data.academicSessions.length > 0 && (
                <div className="support-sessions">
                  <div className="app-muted support-sessions__title">Configured academic sessions</div>
                  <div className="support-sessions__list">
                    {data.academicSessions.map((s) => (
                      <Badge key={s.academicSessionId} tone={s.isCurrent ? "success" : "neutral"}>
                        {s.sessionLabel} {s.isCurrent ? "· Current" : ""}
                      </Badge>
                    ))}
                  </div>
                </div>
              )}
            </>
          )}
        </Panel>

        <Panel title="Where to look" description="Browse the customer's setup to investigate and reproduce the reported issue.">
          <div className="support-links">
            {links.map((link) => (
              <div key={link.to} className="support-link-row">
                <div className="support-link-row__text">
                  <strong>{link.title}</strong>
                  <p className="app-muted support-link-row__hint">{link.hint}</p>
                </div>
                <Button size="sm" variant="secondary" onClick={() => navigate(link.to)}>
                  {link.label}
                </Button>
              </div>
            ))}
          </div>
        </Panel>
      </div>

      <div className="support-footer">
        <div>
          <strong>Finished your investigation?</strong>
          <p className="app-muted support-link-row__hint">
            Ending this support session removes the temporary access and returns you to the Platform Console.
          </p>
        </div>
        <Button variant="secondary" onClick={() => void endWithConfirm()}>
          End session and return to console
        </Button>
      </div>
    </div>
  );
}
