import { useEffect, useMemo, useRef, useState } from "react";
import "./AuditLogView.css";
import { PageHeader } from "../../../../components/layout/PageHeader";
import {
  Button,
  Modal,
  Notice,
  Panel,
  Pagination,
  StatusBadge,
  DataTable,
  SearchBox,
} from "../../../../design-system/components";
import { ErrorState } from "../../../../components/feedback/ErrorState";
import { formatTimestamp, titleCaseOutcome, readErrorMessage, type FetchStatus } from "../common/types";
import api from "../../../../services/axios";
import { describeAudit, entityLabel, plainPermission } from "./auditWording";
import { platformTenantService, type TenantItem } from "../../api/platformTenantService";

/** "TENANT_ACTIVATE" -> "Tenant activate": plain words instead of an uppercase code. */
function plainAction(code: string | null | undefined): string {
  if (!code) return "—";
  const words = code.replaceAll("_", " ").toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export type AuditActor = {
  actorUserId: string;
  displayName: string;
  email: string;
  actorKind: string;
};

export type AuditLogItem = {
  auditOutboxId: string;
  tenantId: string | null;
  occurredAt: string;
  actorKind: string;
  actorUserId: string | null;
  operation: string;
  actionCode: string | null;
  entityType: string | null;
  entityId: string | null;
  outcome: string;
  correlationId: string | null;
  eventType?: string | null;
  payload?: Record<string, unknown> | null;
};

type AuditFilters = {
  tenantId: string;
  actorUserId: string;
  actionCode: string;
  outcome: string;
  from: string;
  to: string;
};

const EMPTY_FILTERS: AuditFilters = {
  tenantId: "",
  actorUserId: "",
  actionCode: "",
  outcome: "All",
  from: "",
  to: "",
};
const PAGE_SIZE = 25;

function requestFilters(filters: AuditFilters) {
  return {
    ...(filters.tenantId.trim() ? { tenantId: filters.tenantId.trim() } : {}),
    ...(filters.actorUserId.trim() ? { actorUserId: filters.actorUserId.trim() } : {}),
    ...(filters.actionCode.trim() ? { actionCode: filters.actionCode.trim() } : {}),
    ...(filters.outcome !== "All" ? { outcome: filters.outcome.toUpperCase() } : {}),
    ...(filters.from ? { from: new Date(filters.from).toISOString() } : {}),
    ...(filters.to ? { to: new Date(filters.to).toISOString() } : {}),
  };
}

export function AuditLogView() {
  const [status, setStatus] = useState<FetchStatus>("loading");
  const [events, setEvents] = useState<AuditLogItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [page, setPage] = useState(0);
  const [errorMessage, setErrorMessage] = useState("");
  const [query, setQuery] = useState("");
  const [draftFilters, setDraftFilters] = useState<AuditFilters>(EMPTY_FILTERS);
  const [filters, setFilters] = useState<AuditFilters>(EMPTY_FILTERS);
  const [tenants, setTenants] = useState<TenantItem[]>([]);
  const [actors, setActors] = useState<AuditActor[]>([]);
  const [retryCount, setRetryCount] = useState(0);
  const [selectedEvent, setSelectedEvent] = useState<AuditLogItem | null>(null);
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState("");

  useEffect(() => {
    let active = true;
    platformTenantService.getTenants(0, 100)
      ?.then((res) => { if (active) setTenants(res?.data?.items ?? []); })
      ?.catch(() => { if (active) setTenants([]); });
    return () => { active = false; };
  }, []);

  const [actorsLoading, setActorsLoading] = useState(false);
  const actorsRequestRef = useRef(0);
  const loadActors = () => {
    const requestId = ++actorsRequestRef.current; // FE-UX-016: only the newest request may write
    setActorsLoading(true);
    api.get<AuditActor[]>("/platform/audit-logs/actors", {
      params: draftFilters.tenantId ? { tenantId: draftFilters.tenantId } : {},
    })
      ?.then((res) => { if (requestId === actorsRequestRef.current) setActors(Array.isArray(res?.data) ? res.data : []); })
      ?.catch(() => { if (requestId === actorsRequestRef.current) setActors([]); })
      ?.finally(() => { if (requestId === actorsRequestRef.current) setActorsLoading(false); });
  };

  // Load the actor list up front (and again when the school changes) so the dropdown is never empty.
  useEffect(() => {
    setActors([]);
    loadActors();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [draftFilters.tenantId]);

  const params = useMemo(() => requestFilters(filters), [filters]);

  useEffect(() => {
    let active = true;
    api
      .get("/platform/audit-logs", { params: { page, size: PAGE_SIZE, ...params } })
      .then((res) => {
        if (!active) return;
        const items: AuditLogItem[] = res.data?.items ?? [];
        const total = Number(res.data?.totalElements ?? items.length);
        setEvents(items);
        setTotalElements(total);
        setTotalPages(Number(res.data?.totalPages ?? Math.ceil(total / PAGE_SIZE)));
        setStatus("success");
      })
      .catch((err) => {
        if (!active) return;
        setErrorMessage(readErrorMessage(err, "Could not load audit events."));
        setStatus("error");
      });
    return () => { active = false; };
  }, [retryCount, page, params]);

  // Names for the table, so people see "Asha Rao" and a school name instead of long IDs.
  const [actorNames, setActorNames] = useState<Record<string, string>>({});
  useEffect(() => {
    let active = true;
    api.get<AuditActor[]>("/platform/audit-logs/actors")
      ?.then((res) => {
        if (!active || !Array.isArray(res?.data)) return;
        setActorNames(Object.fromEntries(res.data.map((a) => [a.actorUserId, a.displayName || a.email || ""])));
      })
      ?.catch(() => { /* names are a nicety; IDs still show */ });
    return () => { active = false; };
  }, []);
  const tenantNames = useMemo(
    () => Object.fromEntries(tenants.map((t) => [t.tenantId, t.tenantName])),
    [tenants],
  );

  const filtered = useMemo(
    () => events.filter((event) =>
      [event.actorKind, event.actorUserId, event.operation, event.actionCode, event.entityType,
        event.entityId, event.eventType, event.auditOutboxId]
        .filter(Boolean).join(" ").toLowerCase().includes(query.toLowerCase())),
    [events, query],
  );

  const updateDraft = (field: keyof AuditFilters, value: string) => {
    setDraftFilters((current) => ({ ...current, [field]: value }));
  };

  const applyFilters = () => {
    setStatus("loading");
    setPage(0);
    setFilters({ ...draftFilters });
  };

  const exportCsv = async () => {
    setExporting(true);
    setExportError("");
    try {
      const response = await api.get("/platform/audit-logs/export", {
        params,
        responseType: "blob",
      });
      const blob = new Blob([response.data], { type: "text/csv;charset=utf-8" });
      const url = window.URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = "platform-audit-logs.csv";
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
    } catch (error) {
      const statusCode = (error as { response?: { status?: number } })?.response?.status;
      setExportError(statusCode === 413
        ? "More than 50,000 events match. Narrow the filters before exporting."
        : readErrorMessage(error, "Could not export audit events."));
    } finally {
      setExporting(false);
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Audit log"
        description="Review the actions taken on the platform. Narrow the list by institution, user, action, result or time period."
      />
      <Panel title="Platform audit events" description="Platform actions only. Each school's own audit log stays private to that school.">
        {status === "error" && (
          <ErrorState
            message={`Could not load audit events: ${errorMessage}`}
            action={<Button variant="secondary" onClick={() => { setStatus("loading"); setRetryCount((c) => c + 1); }}>Retry</Button>}
          />
        )}
        <div className="audit-log-filter-grid" aria-label="Audit log filters">
          <SearchBox className="audit-log-filter-search" value={query} onChange={setQuery} placeholder="Search this page" />
          <label className="audit-log-filter-field">
            Tenant ID
            <select
              className="app-input"
              aria-label="Tenant ID"
              value={draftFilters.tenantId}
              onChange={(e) => {
                updateDraft("tenantId", e.target.value);
                updateDraft("actorUserId", "");
              }}
            >
              <option value="">All tenants / Platform-wide</option>
              {tenants.map((t) => (
                <option key={t.tenantId} value={t.tenantId}>
                  {t.tenantName} ({t.subdomain})
                </option>
              ))}
            </select>
          </label>
          <label className="audit-log-filter-field">
            Actor user ID
            <select
              className="app-input"
              aria-label="Actor user ID"
              value={draftFilters.actorUserId}
              onChange={(e) => updateDraft("actorUserId", e.target.value)}
            >
              <option value="">{actorsLoading ? "Loading actors…" : "All actors"}</option>
              {actors.map((a) => (
                <option key={a.actorUserId} value={a.actorUserId}>
                  {a.displayName} ({a.email || a.actorKind})
                </option>
              ))}
            </select>
          </label>
          <label className="audit-log-filter-field">
            Action code
            <input className="app-input" aria-label="Action code" value={draftFilters.actionCode} onChange={(e) => updateDraft("actionCode", e.target.value)} />
          </label>
          <label className="audit-log-filter-field">
            Outcome
            <select className="app-input" aria-label="Outcome" value={draftFilters.outcome} onChange={(e) => updateDraft("outcome", e.target.value)}>
              <option>All</option>
              <option value="SUCCESS">Success</option>
              <option value="DENIED">Denied</option>
              <option value="FAILED">Failed</option>
            </select>
          </label>
          <label className="audit-log-filter-field">
            From
            <input className="app-input" aria-label="From" type="datetime-local" value={draftFilters.from} onChange={(e) => updateDraft("from", e.target.value)} />
          </label>
          <label className="audit-log-filter-field">
            To
            <input className="app-input" aria-label="To" type="datetime-local" value={draftFilters.to} onChange={(e) => updateDraft("to", e.target.value)} />
          </label>
          <div className="audit-log-filter-actions">
            <Button variant="primary" onClick={applyFilters}>Apply filters</Button>
            <Button variant="secondary" onClick={exportCsv} busy={exporting} disabled={exporting}>Export CSV</Button>
          </div>
        </div>
        {exportError && (
          <div style={{ padding: "0 var(--space-5) var(--space-3)" }}>
            <Notice tone="danger">{exportError}</Notice>
          </div>
        )}
        <DataTable
          headers={["When", "Actor", "Action", "Target", "Outcome", "Details"]}
          ariaLabel="Platform audit events"
          pagination={false}
          pageSize={PAGE_SIZE}
          loading={status === "loading" && events.length === 0}
          loadingLabel="Loading audit events"
          empty={status !== "loading" && !filtered.length}
          emptyMessage={status === "error" ? "Audit events could not be loaded." : "No platform audit events recorded yet."}
        >
              {filtered.map((event) => (
                <tr key={event.auditOutboxId}>
                  <td>{formatTimestamp(event.occurredAt)}</td>
                  <td>
                    <strong>{(event.actorUserId && actorNames[event.actorUserId]) || plainAction(event.actorKind)}</strong>
                    <small className="app-cell-sub">{plainAction(event.actorKind)}</small>
                  </td>
                  <td>
                    <strong>{describeAudit(event.eventType, event.operation, event.entityType)}</strong>
                  </td>
                  <td>
                    {(event.entityType === "TENANT" && event.entityId && tenantNames[event.entityId]) || entityLabel(event.entityType) || "—"}
                    {entityLabel(event.entityType) && <small className="app-cell-sub">{entityLabel(event.entityType)}</small>}
                  </td>
                  <td><StatusBadge value={titleCaseOutcome(event.outcome)} /></td>
                  <td><Button variant="secondary" size="sm" onClick={() => setSelectedEvent(event)}>Details</Button></td>
                </tr>
              ))}
        </DataTable>
        {status !== "loading" && totalPages > 1 && (
          <Pagination
            ariaLabel="Audit log pagination"
            currentPage={page + 1}
            totalPages={totalPages}
            totalItems={totalElements}
            pageSize={PAGE_SIZE}
            currentItemsCount={events.length}
            onPageChange={(p) => {
              setStatus("loading");
              setPage(p - 1);
            }}
          />
        )}
      </Panel>

      {selectedEvent && (
        <Modal isOpen onClose={() => setSelectedEvent(null)} title="Audit event details" description="The full record of one action: who did it, when, and what it changed." kicker="Platform audit" size="lg">
          <dl className="app-detail-list">
            <div><dt>Action</dt><dd>{describeAudit(selectedEvent.eventType, selectedEvent.operation, selectedEvent.entityType)}</dd></div>
            <div><dt>Permission used</dt><dd>{plainPermission(selectedEvent.actionCode)}</dd></div>
            <div><dt>Audit ID</dt><dd>{selectedEvent.auditOutboxId}</dd></div>
            <div><dt>Correlation ID</dt><dd>{selectedEvent.correlationId ?? "—"}</dd></div>
            <div><dt>School</dt><dd>{(selectedEvent.tenantId && tenantNames[selectedEvent.tenantId]) || "—"}</dd></div>
            <div><dt>Tenant ID</dt><dd>{selectedEvent.tenantId ?? "—"}</dd></div>
            <div><dt>Actor</dt><dd>{(selectedEvent.actorUserId && actorNames[selectedEvent.actorUserId]) || selectedEvent.actorUserId || selectedEvent.actorKind}</dd></div>
          </dl>
          <h3>Payload</h3>
          <pre style={{ maxHeight: "22rem", overflow: "auto", whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>
            {selectedEvent.payload ? JSON.stringify(selectedEvent.payload, null, 2) : "No payload recorded."}
          </pre>
        </Modal>
      )}
    </div>
  );
}

export const AuditLogPage = AuditLogView;
