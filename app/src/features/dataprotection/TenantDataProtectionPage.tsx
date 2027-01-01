import { useCallback, useEffect, useState } from "react";
import { getApiErrorMessage } from "../../services/apiHelper";
import { useAppSelector } from "../../store/hooks";
import { useTenantAccess } from "../profile/hooks/useTenantAccess";
import { Button, ConfirmDialog, DataTable, ErrorState, Notice, PageHeader, StatusBadge } from "../../design-system/components";
import {
  tenantDataProtectionService,
  type TenantDeletionRequest,
  type TenantExportRequest,
} from "./tenantDataProtectionService";
import "./TenantDataProtectionPage.css";

const OPEN_DELETION_STATUSES = ["REQUESTED", "PO_CONFIRMED", "EXPORT_DONE", "PENDING_DPO", "APPROVED"];

function formatDate(value?: string | null) {
  return value ? new Date(value).toLocaleString() : "—";
}

function effectiveExportStatus(item: TenantExportRequest) {
  if (item.status === "READY" && item.downloadExpiresAt
    && new Date(item.downloadExpiresAt).getTime() <= Date.now()) return "EXPIRED";
  return item.status;
}

/** A long id is hard to read and quote: show its first part, with the whole id on hover. */
const shortReference = (id: string) => (id.length > 20 ? id.slice(0, 8) : id);

export default function TenantDataProtectionPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { can } = useTenantAccess();
  const canRequestExport = can("TENANT_EXPORT_REQUEST");
  const canRequestDeletion = can("TENANT_DELETION_REQUEST");
  const [exports, setExports] = useState<TenantExportRequest[]>([]);
  const [deletions, setDeletions] = useState<TenantDeletionRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  // loadError: the page data could not be read (retry). actionError: a request or download failed.
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const refresh = useCallback(async () => {
    if (!tenantId) {
      setLoading(false);
      setLoadError("A tenant sign-in is required to view data protection requests.");
      return;
    }
    setLoading(true);
    setLoadError("");
    try {
      const [exportResponse, deletionResponse] = await Promise.all([
        tenantDataProtectionService.listExports(tenantId),
        tenantDataProtectionService.listDeletions(tenantId),
      ]);
      setExports(exportResponse.data ?? []);
      setDeletions(deletionResponse.data ?? []);
    } catch (err) {
      setLoadError(getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => { void refresh(); }, [refresh]);

  const requestExport = async () => {
    if (!tenantId || !canRequestExport || submitting) return;
    setSubmitting(true);
    setError("");
    setNotice("");
    try {
      await tenantDataProtectionService.requestExport(tenantId);
      setNotice("The tenant export request was submitted for Data Protection Officer review.");
      await refresh();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  const [confirmingDeletion, setConfirmingDeletion] = useState(false);
  const requestDeletion = async () => {
    if (!tenantId || !canRequestDeletion || submitting) return;
    setConfirmingDeletion(false);
    setSubmitting(true);
    setError("");
    setNotice("");
    try {
      await tenantDataProtectionService.requestDeletion(tenantId);
      setNotice("The tenant deletion request was submitted. The Product Owner must confirm and the Data Protection Officer must approve.");
      await refresh();
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  const downloadExport = async (requestId: string) => {
    if (!tenantId || !canRequestExport || downloadingId) return;
    setDownloadingId(requestId);
    setError("");
    try {
      const response = await tenantDataProtectionService.downloadExport(tenantId, requestId);
      const objectUrl = URL.createObjectURL(response.data);
      const anchor = document.createElement("a");
      anchor.href = objectUrl;
      anchor.download = `tenant-export-${requestId}.zip`;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(objectUrl);
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setDownloadingId(null);
    }
  };

  const openDeletionExists = deletions.some((item) => OPEN_DELETION_STATUSES.includes(item.status));
  const tenantDeleted = deletions.some((item) => item.status === "DELETED" || item.deletedAt);
  const canSubmitDeletion = canRequestDeletion && !openDeletionExists && !tenantDeleted;

  return (
    <div className="app-page tenant-data-protection">
      <ConfirmDialog isOpen={confirmingDeletion} onClose={() => setConfirmingDeletion(false)} onConfirm={() => void requestDeletion()}
        title="Submit a deletion request?" message="This starts the approval workflow. It does not delete any data straight away." confirmLabel="Submit request" />
      <PageHeader
        title="Data protection"
        description="Request a copy of all your institution’s data, or start the process to have it deleted. Both requests need approval. You can follow their progress in the history below."
        actions={<Button type="button" variant="secondary" onClick={() => void refresh()} disabled={loading}>Refresh</Button>}
      />

      {notice && <Notice tone="success">{notice}</Notice>}
      {error && <Notice tone="danger">{error}</Notice>}
      {loadError && <ErrorState title="Data protection requests unavailable" message={loadError} action={<Button variant="secondary" onClick={() => void refresh()} disabled={loading}>Try again</Button>} />}

      <section className="tenant-data-protection__request-grid" aria-label="Data protection requests">
        {canRequestExport && (
          <article className="tenant-data-protection__request-card">
            <h2>Export all data</h2>
            <p>Request a complete tenant export. The Data Protection Officer must approve it before generation begins. A ready download link is available for 24 hours.</p>
            <Button type="button" onClick={() => void requestExport()} busy={submitting} disabled={submitting || loading}>Request data export</Button>
          </article>
        )}
        {canRequestDeletion && (
          <article className="tenant-data-protection__request-card">
            <h2>Delete all data</h2>
            <p>Start the tenant deletion workflow. Product Owner confirmation, completion of the required export, the retention period and Data Protection Officer approval remain mandatory.</p>
            {openDeletionExists && <p className="tenant-data-protection__hint">An open deletion request already exists. A second request cannot be submitted.</p>}
            {tenantDeleted && <p className="tenant-data-protection__hint">This tenant has already been deleted.</p>}
            <Button type="button" variant="secondary" onClick={() => setConfirmingDeletion(true)} busy={submitting} disabled={!canSubmitDeletion || submitting || loading}>Request tenant deletion</Button>
          </article>
        )}
      </section>

      <section className="tenant-data-protection__history" aria-labelledby="tenant-export-history-heading">
        <div className="tenant-data-protection__section-heading">
          <div>
            <h2 id="tenant-export-history-heading">Export request history</h2>
            <p>Downloads are available only while a request is ready and within its original 24-hour window.</p>
          </div>
        </div>
        <DataTable
          headers={["Reference", "Status", "Requested", "Download expires", "Download"]}
          ariaLabel="Export request history"
          loading={loading}
          loadingRows={3}
          empty={exports.length === 0}
          emptyMessage="No export requests have been submitted yet."
          pagination={false}
        >
          {exports.map((item) => {
            const status = effectiveExportStatus(item);
            const downloadable = canRequestExport && status === "READY";
            return (
              <tr key={item.exportRequestId}>
                <td><code title={item.exportRequestId}>{shortReference(item.exportRequestId)}</code></td>
                <td><StatusBadge value={status} status={status} /></td>
                <td>{formatDate(item.createdAt)}</td>
                <td>{formatDate(item.downloadExpiresAt)}</td>
                <td>{downloadable ? (
                  <Button type="button" size="sm" variant="secondary" disabled={Boolean(downloadingId)} busy={downloadingId === item.exportRequestId} onClick={() => void downloadExport(item.exportRequestId)}>Download ZIP</Button>
                ) : "—"}</td>
              </tr>
            );
          })}
        </DataTable>
      </section>

      <section className="tenant-data-protection__history" aria-labelledby="tenant-deletion-history-heading">
        <div className="tenant-data-protection__section-heading">
          <div>
            <h2 id="tenant-deletion-history-heading">Deletion request history</h2>
            <p>Deletion is not immediate. The Product Owner and Data Protection Officer complete their separate approval steps.</p>
          </div>
        </div>
        <DataTable
          headers={["Reference", "Status", "Requested", "Owner confirmed", "Retention ends", "Officer decision"]}
          ariaLabel="Deletion request history"
          loading={loading}
          loadingRows={3}
          empty={deletions.length === 0}
          emptyMessage="No deletion requests have been submitted yet."
          pagination={false}
        >
          {deletions.map((item) => (
            <tr key={item.deletionRequestId}>
              <td><code title={item.deletionRequestId}>{shortReference(item.deletionRequestId)}</code></td>
              <td><StatusBadge value={item.status} status={item.status} /></td>
              <td>{formatDate(item.createdAt)}</td>
              <td>{formatDate(item.poConfirmedAt)}</td>
              <td>{item.retentionEndsAt ? new Date(item.retentionEndsAt).toLocaleDateString() : "Not set"}</td>
              <td>{formatDate(item.dpoDecidedAt)}</td>
            </tr>
          ))}
        </DataTable>
      </section>
    </div>
  );
}
