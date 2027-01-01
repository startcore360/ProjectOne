import { useCallback, useEffect, useRef, useState } from "react";
import { PageHeader, ErrorState, Button, Panel, SkeletonMetricCard, Tabs } from "../../../../design-system/components";
import { Icon } from "../../../../components/ui/Icon";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  platformOpsService,
  type PlatformReportItem,
  type InvoiceItem,
  type SupportTicketItem,
} from "../../api/platformOpsService";
import { platformTenantService, type TenantItem } from "../../api/platformTenantService";
import { usePlatformAccess } from "../../platformAccess";
import { generateReportCsv, generateReportPdfBlob } from "./reportExportUtils";
import { BillingReport, OverviewReport, SupportReport } from "./ReportSections";
import "./ReportsView.css";
import { formatDateTime } from "../../../../utils/dateUtils";

export function ReportsView() {
  const { role } = usePlatformAccess();
  const [reportCode, setReportCode] = useState<string>(
    role === "BILLING_MANAGER" ? "BILLING_REVENUE" : role === "SUPPORT_MANAGER" ? "SUPPORT_SLA" : "PLATFORM_OVERVIEW"
  );
  const [report, setReport] = useState<PlatformReportItem | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [tenantsError, setTenantsError] = useState("");
  const [invoicesError, setInvoicesError] = useState("");
  const [ticketsError, setTicketsError] = useState("");

  // Detailed dataset states for rich interactive tables
  const [tenants, setTenants] = useState<TenantItem[]>([]);
  const [invoices, setInvoices] = useState<InvoiceItem[]>([]);
  const [tickets, setTickets] = useState<SupportTicketItem[]>([]);

  const reportRequestRef = useRef(0);
  const loadReport = useCallback(async (code: string) => {
    const requestId = ++reportRequestRef.current; // FE-UX-015: only the newest request may write
    setLoading(true);
    setError("");
    setTenantsError("");
    setInvoicesError("");
    setTicketsError("");
    setReport(null);

    try {
      const [reportResult, tenantsResult, invoicesResult, ticketsResult] = await Promise.allSettled([
        platformOpsService.getReport(code),
        platformTenantService.getTenants(0, 100),
        platformOpsService.listInvoices(),
        platformOpsService.listSupportTickets(),
      ]);
      if (requestId !== reportRequestRef.current) return;

      if (reportResult.status === "fulfilled") {
        setReport(reportResult.value);
      } else {
        setError(getApiErrorMessage(reportResult.reason));
      }

      if (tenantsResult.status === "fulfilled") {
        const res = tenantsResult.value;
        const items = Array.isArray(res?.data?.items) ? res.data.items : Array.isArray(res?.data) ? res.data : [];
        setTenants(items);
      } else {
        setTenants([]);
        setTenantsError(getApiErrorMessage(tenantsResult.reason));
      }

      if (invoicesResult.status === "fulfilled") {
        const invList = invoicesResult.value;
        setInvoices(Array.isArray(invList) ? invList : []);
      } else {
        setInvoices([]);
        setInvoicesError(getApiErrorMessage(invoicesResult.reason));
      }

      if (ticketsResult.status === "fulfilled") {
        const tkList = ticketsResult.value;
        setTickets(Array.isArray(tkList) ? tkList : []);
      } else {
        setTickets([]);
        setTicketsError(getApiErrorMessage(ticketsResult.reason));
      }
    } finally {
      if (requestId === reportRequestRef.current) setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadReport(reportCode);
  }, [reportCode, loadReport]);

  const reportTabs = [
    { code: "PLATFORM_OVERVIEW", label: "Platform overview" },
    { code: "BILLING_REVENUE", label: "Billing and revenue" },
    { code: "SUPPORT_SLA", label: "Support and SLA" },
  ];

  const handleExportCsv = () => {
    if (!report) return;
    const csvContent = generateReportCsv({
      report,
      reportCode,
      tenants,
      invoices,
      tickets,
    });
    const blob = new Blob([csvContent], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.setAttribute("download", `${report.reportCode.toLowerCase()}-${new Date().toISOString().split("T")[0]}.csv`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const handleExportPdf = () => {
    if (!report) return;
    const blob = generateReportPdfBlob({
      report,
      reportCode,
      tenants,
      invoices,
      tickets,
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.setAttribute("download", `${report.reportCode.toLowerCase()}-${new Date().toISOString().split("T")[0]}.pdf`);
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const sectionProps = report && {
    report,
    tenants,
    invoices,
    tickets,
    tenantsError,
    invoicesError,
    ticketsError,
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Platform reports"
        description="See platform-wide reports on revenue, collections, system activity and how quickly support requests are handled."
      />

      {error && (
        <ErrorState
          title="The report could not be loaded"
          message={error}
          action={<Button variant="secondary" onClick={() => void loadReport(reportCode)}>Try again</Button>}
        />
      )}

      <div className="reports-toolbar">
        <Tabs
          ariaLabel="Platform report categories"
          activeId={reportCode}
          onChange={setReportCode}
          items={reportTabs.map((tab) => ({ id: tab.code, label: tab.label }))}
        />
        <div className="reports-toolbar__actions">
          <Button type="button" variant="secondary" size="sm" onClick={handleExportCsv} disabled={!report || loading}>
            <Icon name="download" size={14} />
            <span>Export CSV</span>
          </Button>
          <Button type="button" variant="secondary" size="sm" onClick={handleExportPdf} disabled={!report || loading}>
            <Icon name="printer" size={14} />
            <span>Download PDF</span>
          </Button>
          <Button type="button" variant="secondary" size="sm" onClick={() => void loadReport(reportCode)} disabled={loading}>
            <Icon name="refresh" size={14} spin={loading} />
            <span>Refresh</span>
          </Button>
        </div>
      </div>

      {loading ? (
        <div className="kpi-grid" role="status" aria-busy="true" aria-label="Loading platform report">
          <span className="sr-only">Loading platform report...</span>
          {Array.from({ length: 4 }, (_, index) => <SkeletonMetricCard key={index} />)}
        </div>
      ) : sectionProps ? (
        <>
          {reportCode === "PLATFORM_OVERVIEW" && <OverviewReport {...sectionProps} />}
          {(reportCode === "BILLING_REVENUE" || reportCode === "REVENUE") && <BillingReport {...sectionProps} />}
          {reportCode === "SUPPORT_SLA" && <SupportReport {...sectionProps} />}
          <div className="reports-section">
            <Panel title={sectionProps.report.reportName} description={`Generated at ${formatDateTime(sectionProps.report.generatedAt)}`}>
              <div className="app-panel__body">
                <p className="reports-note">
                  This report brings together platform telemetry, financial transactions and operational logs across all customer institutions.
                  Currency: <strong>{sectionProps.report.currency}</strong>.
                </p>
              </div>
            </Panel>
          </div>
        </>
      ) : null}
    </div>
  );
}

export const ReportsPage = ReportsView;
