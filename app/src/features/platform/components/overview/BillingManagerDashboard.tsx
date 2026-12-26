import { PLATFORM_PAGE_ACTIONS, usePlatformAccess } from "../../platformAccess";
import { platformOpsService, type InvoiceItem, type PlatformReportItem } from "../../api/platformOpsService";
import type { TenantItem } from "../../api/platformTenantService";
import { formatDay } from "../../../../utils/dateUtils";
import { DashColumns, DashboardHero, DashboardShell, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "../../../dashboard/components/kit";
import {
  DAY_MS, asList, getAllTenants, money, plural, sourceCard, useRefresh, useSource,
} from "./platformDash";
import { useFourCards } from "./platformFillers";

const total = (rows: InvoiceItem[]) => money(rows.reduce((sum, row) => sum + Number(row.totalAmount || 0), 0), rows[0]?.currencyCode);
const byDueDate = (rows: InvoiceItem[]) => [...rows].sort((a, b) => String(a.dueAt ?? "9999").localeCompare(String(b.dueAt ?? "9999")));
const daysLate = (dueAt: string) => Math.max(0, Math.floor((Date.now() - new Date(`${dueAt.slice(0, 10)}T00:00:00`).getTime()) / DAY_MS));

export function BillingManagerDashboard() {
  const { can, canAny } = usePlatformAccess();
  const { refreshKey, updatedAt, refresh } = useRefresh();
  const invoiceRead = can("INVOICE_MANAGE");

  const invoices = useSource<InvoiceItem[]>(invoiceRead, refreshKey, async () => asList(await platformOpsService.listInvoices()));
  const overdue = useSource<InvoiceItem[]>(invoiceRead, refreshKey, async () => asList(await platformOpsService.listOverdueInvoices()));
  const report = useSource<PlatformReportItem>(can("PLATFORM_REPORTS_VIEW"), refreshKey, () => platformOpsService.getReport("REVENUE"));

  const late = byDueDate(overdue.data ?? []);
  const lateIds = new Set(late.map((invoice) => invoice.invoiceId));
  const due = byDueDate((invoices.data ?? []).filter((invoice) => invoice.status === "SENT" && !invoice.overdue && !lateIds.has(invoice.invoiceId)));
  // Institution names are only needed once there is an invoice to list.
  const tenants = useSource<TenantItem[]>(canAny(PLATFORM_PAGE_ACTIONS.tenants) && late.length + due.length > 0, refreshKey, getAllTenants);
  const nameOf = (invoice: InvoiceItem) =>
    tenants.data?.find((tenant) => tenant.tenantId === invoice.tenantId)?.tenantName ?? `Invoice ${invoice.invoiceNumber}`;

  const collections = report.data?.metrics?.totalCollectionsThisMonth;
  const renewals = report.data?.metrics?.renewalsDueIn60Days;
  const revenueNotMeasured = report.status === "ready" && (collections == null || !Number.isFinite(Number(collections)));
  const renewalsNotMeasured = report.status === "ready" && typeof renewals !== "number";

  const { cards, loading } = useFourCards([
    sourceCard(overdue, { key: "overdue", label: "Overdue invoices", icon: "alert", to: "/platform/invoices" }, () => ({
      value: late.length, context: late.length ? `${total(late)} past due` : "Nothing past due", tone: late.length ? "urgent" : "good",
    })),
    sourceCard(invoices, { key: "due", label: "Invoices due", icon: "file-text", to: "/platform/invoices" }, () => ({
      value: due.length, context: due.length ? `${total(due)} awaiting payment` : "No payment awaited",
    })),
    revenueNotMeasured ? null : sourceCard(report, {
      key: "revenue", label: "Revenue this month", icon: "wallet", to: "/platform/reports",
    }, (data) => ({ value: money(Number(data.metrics.totalCollectionsThisMonth), data.currency || "INR"), context: "Payments recorded", tone: "good" })),
    renewalsNotMeasured ? null : sourceCard(report, {
      key: "renewals", label: "Renewals due in 60 days", icon: "clock", to: "/platform/reports",
    }, () => ({ value: renewals as number, context: "Subscriptions to renew" })),
    // Stand-ins, used only when a figure above is not allowed or not measured.
    sourceCard(invoices, { key: "paid", label: "Invoices paid", icon: "check-circle", to: "/platform/invoices" }, (rows) => ({
      value: rows.filter((invoice) => invoice.status === "PAID").length, context: "Payment recorded",
    })),
    sourceCard(invoices, { key: "draft", label: "Draft invoices", icon: "clock", to: "/platform/invoices" }, (rows) => ({
      value: rows.filter((invoice) => invoice.status === "DRAFT").length, context: "Not yet approved",
    })),
  ], refreshKey);

  const row = (invoice: InvoiceItem, detail: string, tone: WorkItem["tone"]): WorkItem => ({
    key: invoice.invoiceId, icon: "wallet", tone, title: nameOf(invoice),
    detail: `${money(invoice.totalAmount, invoice.currencyCode)} · ${detail}`,
    to: `/platform/invoices/${invoice.invoiceId}`, action: "Open invoice",
  });
  const lateRows = late.slice(0, 5).map((invoice) => row(invoice, invoice.dueAt
    ? `${plural(daysLate(invoice.dueAt), "day", "days")} late · ${invoice.invoiceNumber}` : invoice.invoiceNumber, "urgent"));
  const dueRows = due.slice(0, 5).map((invoice) => row(invoice, invoice.dueAt
    ? `due ${formatDay(invoice.dueAt)} · ${invoice.invoiceNumber}` : invoice.invoiceNumber, "neutral"));

  const hero: DashboardHeroProps = late.length
    ? { kicker: "Needs you first", title: `${plural(late.length, "invoice is", "invoices are")} overdue`, text: `${total(late)} is past the due date. Follow up or record the payment.`, to: "/platform/invoices", action: "Open invoices" }
    : due.length
      ? { kicker: "Next step", title: `${plural(due.length, "invoice is", "invoices are")} awaiting payment`, text: due[0].dueAt ? `The next one is due ${formatDay(due[0].dueAt)}.` : "Record payments as they arrive.", to: "/platform/invoices", action: "Open invoices" }
      : [invoices, overdue].some((source) => source.status === "loading")
        ? { kicker: "Today", title: "Checking invoices…", text: "Reading what is due and overdue." }
        : [invoices, overdue].some((source) => source.status === "error")
          ? { kicker: "Today", title: "Invoices could not load", text: "Use Try again on the card that failed." }
          : { kicker: "Today", title: "No payment is waiting", text: "There are no overdue or unpaid sent invoices." };

  const notMeasured = [revenueNotMeasured && "revenue this month", renewalsNotMeasured && "renewals"].filter(Boolean);

  return (
    <DashboardShell
      title="Billing Manager dashboard"
      subtitle="Invoices, payments and renewals"
      onRefresh={refresh}
      refreshing={invoices.busy || overdue.busy || report.busy}
      updatedAt={updatedAt}
    >
      <DashboardHero {...hero} />
      <KpiRow cards={cards} loading={loading} />
      {notMeasured.length > 0 && <p className="po-not-measured">Not measured yet: {notMeasured.join(" · ")}.</p>}
      {invoiceRead && (
        <DashColumns>
          <WorkList title="Overdue invoices" description="Longest overdue first" items={lateRows}
            loading={overdue.status === "loading"} error={overdue.status === "error" ? "Overdue invoices could not be loaded." : null}
            onRetry={overdue.retry} emptyTitle="Nothing overdue" emptyText="Invoices past their due date will appear here."
            link={{ label: "All invoices", to: "/platform/invoices" }} />
          <WorkList title="Due next" description="Sent invoices by due date" items={dueRows}
            loading={invoices.status === "loading"} error={invoices.status === "error" ? "Invoices could not be loaded." : null}
            onRetry={invoices.retry} emptyTitle="No invoices due" emptyText="Sent invoices awaiting payment will appear here." />
        </DashColumns>
      )}
      <ShortcutGrid items={[
        ...(canAny(PLATFORM_PAGE_ACTIONS.invoices) ? [{ label: "Invoices", description: "Drafts, sent invoices and payments", to: "/platform/invoices" }] : []),
        ...(canAny(PLATFORM_PAGE_ACTIONS.plans) ? [{ label: "Subscription plans", description: "Plans and prices", to: "/platform/plans" }] : []),
        ...(can("PLATFORM_REPORTS_VIEW") ? [{ label: "Reports", description: "Revenue and renewals", to: "/platform/reports" }] : []),
      ]} />
    </DashboardShell>
  );
}
