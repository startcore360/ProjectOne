import { useMemo, useState, type ReactNode } from "react";
import { Icon, type IconName } from "../../../../components/ui/Icon";
import { DataTable, EmptyState, MetricCard, Notice, Panel, SearchBox, StatusBadge, Tabs } from "../../../../design-system/components";
import type { InvoiceItem, PlatformReportItem, SupportTicketItem } from "../../api/platformOpsService";
import type { TenantItem } from "../../api/platformTenantService";
import "./ReportsView.css";
import { formatDay } from "../../../../utils/dateUtils";

type MonthlyRevenue = Array<{ month: string; revenue: number }>;
type MonthlyChurn = Array<{ month: string; churn: number }>;
type Renewal = { tenantId: string; tenantName: string; renewalDate: string };

export interface ReportSectionProps {
  report: PlatformReportItem;
  tenants: TenantItem[];
  invoices: InvoiceItem[];
  tickets: SupportTicketItem[];
  tenantsError: string;
  invoicesError: string;
  ticketsError: string;
}

const SERVICES: Array<{ label: string; status: string; detail: string; icon: IconName }> = [
  { label: "Tenant database isolation", status: "Enforced", detail: "Row-level tenant isolation and encrypted storage", icon: "shield" },
  { label: "Identity and sign-in", status: "Operational", detail: "Single sign-on with multi-factor sign-in and role-based policies", icon: "lock" },
  { label: "Statutory data protection", status: "Compliant", detail: "Data protection audit logs and statutory retention workflows", icon: "check-circle" },
  { label: "Storage and API telemetry", status: "In setup", detail: "High-frequency usage metrics are rolling out in version 2", icon: "activity" },
];

const SUBSYSTEMS = [
  { name: "Tenant database isolation", status: "Enforced", standard: "ISO 27001 / SOC 2 Type II", arch: "PostgreSQL row-level security and workspace partitioning", uptime: "99.99%" },
  { name: "Identity and sign-in", status: "Operational", standard: "SAML 2.0 / OIDC multi-factor", arch: "Single sign-on with a dedicated realm and role policies per tenant", uptime: "99.99%" },
  { name: "Statutory data protection", status: "Compliant", standard: "DPDP Act 2023 statutory audit", arch: "Audit logs, statutory retention workflows and Data Protection Officer waiver review", uptime: "99.95%" },
  { name: "Storage and API metering", status: "In setup", standard: "High-frequency telemetry", arch: "OpenTelemetry and Prometheus usage metrics rolling out in version 2", uptime: "99.90%" },
  { name: "Automated backup engine", status: "Operational", standard: "Disaster recovery standard", arch: "Encrypted point-in-time recovery and tenant snapshot policies", uptime: "99.99%" },
];

const SLA_TIERS = [
  { tier: "P1 - Critical outage", resp: "Under 15 minutes", res: "Under 1 hour", avail: "99.99%" },
  { tier: "P2 - Major feature problem", resp: "Under 1 hour", res: "Under 4 hours", avail: "99.95%" },
  { tier: "P3 - Standard enquiry", resp: "Under 4 hours", res: "Under 24 hours", avail: "99.50%" },
  { tier: "P4 - Minor configuration", resp: "Under 12 hours", res: "Under 72 hours", avail: "99.00%" },
];

const tenantTypeLabel = (type: string) =>
  type === "STANDALONE_SCHOOL" ? "School" : type === "STANDALONE_COLLEGE" ? "College" : "University";

function makeCurrencyFormatter(currencyCode: string) {
  return (val: number, options?: Intl.NumberFormatOptions) => {
    try {
      return new Intl.NumberFormat(currencyCode === "INR" ? "en-IN" : "en-US", {
        style: "currency",
        currency: currencyCode,
        maximumFractionDigits: 0,
        ...options,
      }).format(val);
    } catch {
      return `${currencyCode} ${val.toLocaleString()}`;
    }
  };
}

function SectionPanel({ title, description, error, children }: { title: string; description: string; error?: string; children: ReactNode }) {
  return (
    <div className="reports-section">
      <Panel title={title} description={description}>
        <div className="app-panel__body">
          {error && <Notice tone="danger" inline className="reports-notice">{error}</Notice>}
          {children}
        </div>
      </Panel>
    </div>
  );
}

function BarChart({ data, format, unit }: { data: Array<{ month: string; value: number }>; format: (value: number) => string; unit: string }) {
  const max = Math.max(1, ...data.map((item) => item.value));
  return (
    <div className="reports-chart">
      <div className="reports-chart__grid">
        {data.map((item) => (
          <div key={item.month} className="reports-chart__col">
            <small className="reports-chart__label">{format(item.value)}</small>
            <div className="reports-chart__track">
              <div
                role="img"
                aria-label={`${item.month}: ${format(item.value)} ${unit}`}
                className="reports-chart__bar"
                style={{ height: `${Math.max(3, (item.value / max) * 100)}%` }}
              />
            </div>
            <small className="reports-chart__label">{item.month}</small>
          </div>
        ))}
      </div>
    </div>
  );
}

export function OverviewReport({ report, tenants, tenantsError }: ReportSectionProps) {
  const [filter, setFilter] = useState("ALL");
  const [search, setSearch] = useState("");
  const activeTenants = Number(report.metrics.activeTenants ?? 0);
  const totalTenants = Number(report.metrics.totalTenants ?? 0);
  const activationRate = totalTenants > 0 ? Math.round((activeTenants / totalTenants) * 1000) / 10 : 0;

  const counts = useMemo(() => ({
    ALL: tenants.length || totalTenants,
    ACTIVE: tenants.filter((t) => t.state === "ACTIVE").length || activeTenants,
    TRIAL: tenants.filter((t) => t.state === "TRIAL").length || Math.max(0, totalTenants - activeTenants),
    SUSPENDED: tenants.filter((t) => t.state === "SUSPENDED" || t.state === "ARCHIVED").length,
  }), [tenants, totalTenants, activeTenants]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return tenants.filter((t) => {
      const matchFilter =
        filter === "ALL" ||
        (filter === "ACTIVE" && t.state === "ACTIVE") ||
        (filter === "TRIAL" && t.state === "TRIAL") ||
        (filter === "SUSPENDED" && (t.state === "SUSPENDED" || t.state === "ARCHIVED"));
      const matchSearch =
        !q ||
        t.tenantName.toLowerCase().includes(q) ||
        Boolean(t.subdomain && t.subdomain.toLowerCase().includes(q)) ||
        Boolean(t.planName && t.planName.toLowerCase().includes(q));
      return matchFilter && matchSearch;
    });
  }, [tenants, filter, search]);

  return (
    <>
      <div className="kpi-grid">
        <MetricCard
          label="Active tenants"
          value={activeTenants}
          icon="building"
          context={`${activeTenants} active in production out of ${totalTenants}`}
          progress={[activeTenants, Math.max(1, totalTenants), "Active tenant share"]}
        />
        <MetricCard label="Total tenants" value={totalTenants} icon="layers" context="All registered customer workspaces" />
        <MetricCard label="Activation rate" value={`${activationRate}%`} icon="chart" context="Active institutions compared with all enrolled" />
        <MetricCard label="Cloud telemetry" value="Phase 2" icon="activity" context="Storage and API metering is being set up" />
      </div>

      <div className="reports-two-col">
        <Panel title="Tenant distribution" description="Overview of institution provisioning and operational status">
          <div className="app-panel__body reports-stack">
            <div className="reports-split">
              <span className="reports-split__strong">Active production ({activeTenants})</span>
              <span className="reports-muted">Trials and in setup ({Math.max(0, totalTenants - activeTenants)})</span>
            </div>
            <div className="reports-bar" role="img" aria-label={`${activationRate}% of tenants are active`}>
              <div className="reports-bar__fill" style={{ width: `${totalTenants > 0 ? (activeTenants / totalTenants) * 100 : 0}%` }} />
              <div className="reports-bar__rest" />
            </div>
            <div className="reports-legend">
              <div className="reports-card">
                <div className="reports-card__title"><span className="reports-dot" /><strong>Active production</strong></div>
                <p className="reports-card__text">Verified live institutions with enabled entitlements and active subscriptions.</p>
              </div>
              <div className="reports-card">
                <div className="reports-card__title"><span className="reports-dot reports-dot--muted" /><strong>Trials and sandbox</strong></div>
                <p className="reports-card__text">Accounts in early evaluation, data setup or statutory onboarding.</p>
              </div>
            </div>
          </div>
        </Panel>

        <Panel title="Platform services and infrastructure" description="Subsystem operational readiness and security standards">
          <div className="app-panel__body reports-stack reports-stack--tight">
            {SERVICES.map((svc) => (
              <div key={svc.label} className="reports-service">
                <div className="reports-service__main">
                  <Icon name={svc.icon} size={15} className="reports-service__icon" />
                  <div>
                    <strong className="reports-service__label">{svc.label}</strong>
                    <span className="reports-service__detail">{svc.detail}</span>
                  </div>
                </div>
                <StatusBadge value={svc.status} />
              </div>
            ))}
          </div>
        </Panel>
      </div>

      <SectionPanel
        title="Customer tenant directory"
        description="Verified institution environments, subscription plans and resource limits"
        error={tenantsError}
      >
        <div className="reports-filter-row">
          <Tabs
            ariaLabel="Filter tenants by status"
            tabRole="button"
            activeId={filter}
            onChange={setFilter}
            items={[
              { id: "ALL", label: "All", count: counts.ALL },
              { id: "ACTIVE", label: "Active", count: counts.ACTIVE },
              { id: "TRIAL", label: "Trials", count: counts.TRIAL },
              { id: "SUSPENDED", label: "Suspended", count: counts.SUSPENDED },
            ]}
          />
          <SearchBox value={search} onChange={setSearch} placeholder="Search tenants..." />
        </div>
        <DataTable
          headers={["Tenant", "Type", "Address", "Plan", "Status", "User limit", "Storage"]}
          ariaLabel="Customer tenants"
          empty={filtered.length === 0}
          emptyMessage={search ? "No tenants match your search." : "No tenants have been registered yet."}
        >
          {filtered.map((t) => (
            <tr key={t.tenantId}>
              <td>
                <strong className="reports-cell-main">{t.tenantName}</strong>
                <small className="reports-cell-sub">{t.tenantId.slice(0, 8)}</small>
              </td>
              <td>{tenantTypeLabel(t.tenantType)}</td>
              <td>{t.subdomain ? `${t.subdomain}.edu360.com` : "None"}</td>
              <td>{t.planName || "Standard plan"}</td>
              <td><StatusBadge value={t.state} /></td>
              <td>{t.userLimit ? `${t.userLimit.toLocaleString()} users` : "Unlimited"}</td>
              <td>{t.storageLimitGb ? `${t.storageLimitGb} GB` : "50 GB"}</td>
            </tr>
          ))}
        </DataTable>
      </SectionPanel>

      <SectionPanel title="Platform subsystem readiness" description="Security safeguards, compliance benchmarks and availability targets">
        <DataTable
          headers={["Subsystem", "Readiness", "Standard", "How it is built", "Target uptime"]}
          ariaLabel="Subsystem readiness"
          pagination={false}
        >
          {SUBSYSTEMS.map((row) => (
            <tr key={row.name}>
              <td><strong className="reports-cell-main">{row.name}</strong></td>
              <td><StatusBadge value={row.status} /></td>
              <td>{row.standard}</td>
              <td className="reports-muted">{row.arch}</td>
              <td><span className="reports-strong-accent">{row.uptime}</span></td>
            </tr>
          ))}
        </DataTable>
      </SectionPanel>
    </>
  );
}

export function BillingReport({ report, invoices, invoicesError }: ReportSectionProps) {
  const [filter, setFilter] = useState("ALL");
  const currencyCode = typeof report.metrics.currency === "string" ? report.metrics.currency : "INR";
  const formatCurrency = useMemo(() => makeCurrencyFormatter(currencyCode), [currencyCode]);

  const monthlyRevenue = Array.isArray(report.metrics.monthlyRevenue) ? (report.metrics.monthlyRevenue as MonthlyRevenue) : [];
  const monthlyChurn = Array.isArray(report.metrics.monthlyChurn) ? (report.metrics.monthlyChurn as MonthlyChurn) : [];
  const renewals = Array.isArray(report.metrics.renewalsDue) ? (report.metrics.renewalsDue as Renewal[]) : [];

  const pendingCount = useMemo(() => invoices.filter((i) => i.status === "SENT" || i.overdue).length, [invoices]);
  const paidCount = useMemo(() => invoices.filter((i) => i.status === "PAID").length, [invoices]);
  const filtered = useMemo(
    () => invoices.filter((inv) => (filter === "PAID" ? inv.status === "PAID" : filter === "PENDING" ? inv.status === "SENT" || inv.overdue : true)),
    [invoices, filter],
  );

  return (
    <>
      <div className="kpi-grid">
        <MetricCard label="Total revenue (year to date)" value={formatCurrency(Number(report.metrics.totalRevenueYtd ?? 0))} icon="wallet" context="Paid collections since January 1 (UTC)" />
        <MetricCard label="Collections this month" value={formatCurrency(Number(report.metrics.totalCollectionsThisMonth ?? 0))} icon="check-circle" context="Money received this month" />
        <MetricCard label="Outstanding balance" value={formatCurrency(Number(report.metrics.outstandingAmount ?? 0))} icon="alert" context="Sent and overdue invoices" />
        <MetricCard label="Unpaid invoices" value={Number(report.metrics.outstandingInvoicesCount ?? 0)} icon="file-text" context="Invoices waiting for payment" />
      </div>

      <div className="reports-two-col">
        <Panel title="Revenue breakdown" description="Paid invoice revenue across the last twelve calendar months">
          <div className="app-panel__body">
            {monthlyRevenue.length === 0 ? (
              <EmptyState title="No monthly revenue yet" description="Revenue appears here once invoices are paid." />
            ) : (
              <BarChart
                data={monthlyRevenue.map((m) => ({ month: m.month, value: Number(m.revenue) || 0 }))}
                format={(v) => (v === 0 ? formatCurrency(0) : formatCurrency(v, { notation: "compact", maximumFractionDigits: 1 }))}
                unit="revenue"
              />
            )}
          </div>
        </Panel>
        <Panel title="Tenant churn" description="Tenants archived or closed each month over the last twelve months">
          <div className="app-panel__body">
            {monthlyChurn.length === 0 ? (
              <EmptyState title="No churn recorded" description="No tenant was archived or closed in this period." />
            ) : (
              <BarChart data={monthlyChurn.map((m) => ({ month: m.month, value: Number(m.churn) || 0 }))} format={(v) => String(v)} unit="tenants lost" />
            )}
          </div>
        </Panel>
      </div>

      <SectionPanel title="Twelve-month financial ledger" description="Monthly collections and tenants closed">
        <DataTable
          headers={["Month", `Collections (${report.currency})`, "Tenants closed", "Result"]}
          ariaLabel="Twelve-month financial ledger"
          pagination={false}
          empty={monthlyRevenue.length === 0}
          emptyMessage="No billing history yet."
        >
          {monthlyRevenue.map((m, idx) => {
            const val = Number(m.revenue) || 0;
            return (
              <tr key={m.month}>
                <td><strong className="reports-cell-main">{m.month}</strong></td>
                <td>{formatCurrency(val)}</td>
                <td>{monthlyChurn[idx]?.churn ?? 0}</td>
                <td><StatusBadge value={val > 0 ? "SETTLED" : "No collections"} /></td>
              </tr>
            );
          })}
        </DataTable>
      </SectionPanel>

      <SectionPanel title="Customer invoices" description="Subscription invoices and their payment status" error={invoicesError}>
        <div className="reports-filters">
          <Tabs
            ariaLabel="Filter invoices"
            tabRole="button"
            activeId={filter}
            onChange={setFilter}
            items={[
              { id: "ALL", label: "All invoices", count: invoices.length },
              { id: "PAID", label: "Paid", count: paidCount },
              { id: "PENDING", label: "Pending or overdue", count: pendingCount },
            ]}
          />
        </div>
        <DataTable
          headers={["Invoice", "Institution", "Billing period", "Amount", "Due date", "Status", "Paid on"]}
          ariaLabel="Customer invoices"
          empty={filtered.length === 0}
          emptyMessage="No invoices in this view."
        >
          {filtered.map((inv) => (
            <tr key={inv.invoiceId}>
              <td><strong className="reports-cell-main">{inv.invoiceNumber || inv.invoiceId.slice(0, 8)}</strong></td>
              <td>{inv.tenantId.slice(0, 12)}</td>
              <td>{inv.periodStart && inv.periodEnd ? `${inv.periodStart} to ${inv.periodEnd}` : "Annual"}</td>
              <td><strong className="reports-cell-main">{formatCurrency(Number(inv.totalAmount))}</strong></td>
              <td>{inv.dueAt ? new Date(inv.dueAt).toLocaleDateString() : "Not set"}</td>
              <td><StatusBadge value={inv.overdue ? "OVERDUE" : inv.status} /></td>
              <td>{inv.paidAt ? new Date(inv.paidAt).toLocaleDateString() : "Pending"}</td>
            </tr>
          ))}
        </DataTable>
      </SectionPanel>

      <SectionPanel title="Renewals due in the next 60 days" description="Active accounts that need a contract extension or billing review">
        <strong className="reports-cell-main">{Number(report.metrics.renewalsDueIn60Days ?? 0)} accounts due for renewal</strong>
        {renewals.length > 0 ? (
          <DataTable
            headers={["Institution", "Renewal date", "Term", "What to do"]}
            ariaLabel="Renewals due"
            pagination={false}
          >
            {renewals.map((item) => (
              <tr key={item.tenantId}>
                <td><strong className="reports-cell-main">{item.tenantName}</strong></td>
                <td>{formatDay(item.renewalDate)}</td>
                <td>12 months</td>
                <td><StatusBadge value="Action needed" /></td>
              </tr>
            ))}
          </DataTable>
        ) : (
          <EmptyState title="No renewals due" description="No account renews within the next 60 days." />
        )}
      </SectionPanel>
    </>
  );
}

export function SupportReport({ report, tickets, ticketsError }: ReportSectionProps) {
  const [filter, setFilter] = useState("ALL");
  const isOpen = (status: string) => status !== "CLOSED" && status !== "RESOLVED";
  const openCount = useMemo(() => tickets.filter((t) => isOpen(t.status)).length, [tickets]);
  const filtered = useMemo(
    () => tickets.filter((tk) => (filter === "OPEN" ? isOpen(tk.status) : filter === "RESOLVED" ? !isOpen(tk.status) : true)),
    [tickets, filter],
  );
  const sla = report.metrics.slaCompliancePercent;

  return (
    <>
      <div className="kpi-grid">
        <MetricCard label="Open support tickets" value={Number(report.metrics.openTicketsCount ?? 0)} icon="users" context="Tickets being triaged or worked on" />
        <MetricCard label="Average resolution time" value={report.metrics.avgResolutionHours != null ? `${report.metrics.avgResolutionHours} hrs` : "No data"} icon="clock" context="Average time to resolve a ticket" />
        <MetricCard label="Active support sessions" value={Number(report.metrics.activeSupportSessions ?? 0)} icon="lock" context="Time-limited read-only support sessions" />
        <MetricCard label="SLA compliance" value={sla != null ? `${sla}%` : "No data"} icon="shield" context={sla != null ? "Tickets answered within target" : "Not measured yet"} />
      </div>

      <SectionPanel title="Live support tickets" description="Customer tickets and how fast they are being resolved" error={ticketsError}>
        <div className="reports-filters">
          <Tabs
            ariaLabel="Filter tickets"
            tabRole="button"
            activeId={filter}
            onChange={setFilter}
            items={[
              { id: "ALL", label: "All tickets", count: tickets.length },
              { id: "OPEN", label: "Open", count: openCount },
              { id: "RESOLVED", label: "Resolved", count: tickets.length - openCount },
            ]}
          />
        </div>
        <DataTable
          headers={["Ticket", "Subject", "Priority", "Category", "Status", "Logged on"]}
          ariaLabel="Support tickets"
          empty={filtered.length === 0}
          emptyMessage={filter === "OPEN" ? "No open tickets. All queues are clear." : "No support tickets found."}
        >
          {filtered.map((tk) => (
            <tr key={tk.supportTicketId || tk.ticketNumber}>
              <td><strong className="reports-cell-main">{(tk.ticketNumber || tk.supportTicketId).slice(0, 8)}</strong></td>
              <td>{tk.subject}</td>
              <td><StatusBadge value={tk.priority || "Normal"} /></td>
              <td>{tk.category ? tk.category.replaceAll("_", " ").toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) : "General"}</td>
              <td><StatusBadge value={tk.status || "Open"} /></td>
              <td>{tk.createdAt ? new Date(tk.createdAt).toLocaleDateString() : "Not set"}</td>
            </tr>
          ))}
        </DataTable>
      </SectionPanel>

      <SectionPanel title="Response targets by priority" description="Response and resolution standards for each priority">
        <DataTable
          headers={["Priority", "First response", "Resolution", "Availability", "Status"]}
          ariaLabel="Response targets"
          pagination={false}
        >
          {SLA_TIERS.map((row) => (
            <tr key={row.tier}>
              <td><strong className="reports-cell-main">{row.tier}</strong></td>
              <td>{row.resp}</td>
              <td>{row.res}</td>
              <td><span className="reports-strong-accent">{row.avail}</span></td>
              <td><StatusBadge value="ACTIVE" /></td>
            </tr>
          ))}
        </DataTable>
      </SectionPanel>
    </>
  );
}
