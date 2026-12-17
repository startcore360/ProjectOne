import { useEffect, useMemo, useState } from "react";
import "./AuditLogView.css";
import { PageHeader, ErrorState,
  Button,
  Modal,
  Notice,
  Panel,
  Pagination,
  StatusBadge,
  DataTable,
  SearchBox,
  SelectField,
  TextField,
  DateTimeField,
} from "../../../../design-system/components";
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
  // Names for the table, so people see "Asha Rao" instead of a long ID. Every actor list that
  // arrives adds to this map, so one request serves both the dropdown and the table.
  const [actorNames, setActorNames] = useState<Record<string, string>>({});

  // Load the actor list up front (and again when the institution changes) so the dropdown is never empty.
  const draftTenantId = draftFilters.tenantId;
  useEffect(() => {
    let active = true; // only the newest request may write (FE-UX-016)
    setActors([]);
    setActorsLoading(true);
    api.get<AuditActor[]>("/platform/audit-logs/actors", { params: draftTenantId ? { tenantId: draftTenantId } : {} })
      ?.then((res) => {
        if (!active) return;
        const list = Array.isArray(res?.data) ? res.data : [];
        setActors(list);
        setActorNames((current) => ({
          ...current,
          ...Object.fromEntries(list.map((a) => [a.actorUserId, a.displayName || a.email || ""])),
        }));
      })
      ?.catch(() => { if (active) setActors([]); })
      ?.finally(() => { if (active) setActorsLoading(false); });
    return () => { active = false; };
  }, [draftTenantId]);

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
        setErrorMessage(readErrorMessage(err, "Check your connection and try again."));
        setStatus("error");
      });
    return () => { active = false; };
  }, [retryCount, page, params]);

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
        : readErrorMessage(error, "The audit events could not be exported. Try again."));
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
            title="Audit events could not be loaded"
            message={errorMessage}
            action={<Button variant="secondary" onClick={() => { setStatus("loading"); setRetryCount((c) => c + 1); }}>Try again</Button>}
          />
        )}
        <div className="audit-log-filter-grid" aria-label="Audit log filters">
          <SearchBox className="audit-log-filter-search" value={query} onChange={setQuery} placeholder="Search this page" />
          <SelectField
            id="audit-filter-tenant"
            label="Institution"
            value={draftFilters.tenantId}
            onChange={(e) => {
              updateDraft("tenantId", e.target.value);
              updateDraft("actorUserId", "");
            }}
            options={[
              { value: "", label: "All institutions and platform-wide" },
              ...tenants.map((t) => ({ value: t.tenantId, label: `${t.tenantName} (${t.subdomain})` })),
            ]}
          />
          <SelectField
            id="audit-filter-actor"
            label="Person"
            value={draftFilters.actorUserId}
            onChange={(e) => updateDraft("actorUserId", e.target.value)}
            options={[
              { value: "", label: actorsLoading ? "Loading people…" : "Everyone" },
              ...actors.map((a) => ({ value: a.actorUserId, label: `${a.displayName} (${a.email || plainAction(a.actorKind)})` })),
            ]}
          />
          <TextField
            id="audit-filter-action"
            label="Action"
            hint="Part of an action name, for example tenant activate."
            value={draftFilters.actionCode}
            onChange={(e) => updateDraft("actionCode", e.target.value)}
          />
          <SelectField
            id="audit-filter-outcome"
            label="Outcome"
            value={draftFilters.outcome}
            onChange={(e) => updateDraft("outcome", e.target.value)}
            options={[
              { value: "All", label: "All" },
              { value: "SUCCESS", label: "Success" },
              { value: "DENIED", label: "Denied" },
              { value: "FAILED", label: "Failed" },
            ]}
          />
          <DateTimeField id="audit-filter-from" label="From" value={draftFilters.from} onChange={(e) => updateDraft("from", e.target.value)} />
          <DateTimeField id="audit-filter-to" label="To" value={draftFilters.to} onChange={(e) => updateDraft("to", e.target.value)} />
          <div className="audit-log-filter-actions">
            <Button variant="primary" onClick={applyFilters}>Search</Button>
            <Button variant="secondary" onClick={exportCsv} busy={exporting} disabled={exporting}>Export CSV</Button>
          </div>
        </div>
        {exportError && (
          <div className="audit-log-export-error">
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
          <pre className="audit-log-payload">
            {selectedEvent.payload ? JSON.stringify(selectedEvent.payload, null, 2) : "No payload recorded."}
          </pre>
        </Modal>
      )}
    </div>
  );
}

export const AuditLogPage = AuditLogView;
