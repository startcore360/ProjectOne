import { useCallback, useEffect, useRef, useState } from "react";
import { Badge, Button, EmptyState, ErrorState, FileInput, Notice, Panel, SkeletonCard, SkeletonText, StatusBadge, TextField } from "../../../../design-system/components";
import { useConfirm, useFeedback } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentDocumentItem } from "../../api/studentOnboardingService";
import { documentStatusLabel, scanStatusLabel } from "../../labels";
import "../../userManagement.css";

export interface StudentDocumentsPanelProps { tenantId: string; studentId: string; }

const READ_ONLY_MESSAGE = "You can view student records but not change documents. Ask your institution admin for document access.";

export function StudentDocumentsPanel({ tenantId, studentId }: StudentDocumentsPanelProps) {
  const notify = useFeedback();
  const { confirm, dialog } = useConfirm();
  const [items, setItems] = useState<StudentDocumentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [savingId, setSavingId] = useState("");
  const [readOnly, setReadOnly] = useState(false);
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);

  const refresh = useCallback(async () => {
    setLoading(true); setLoadError("");
    try {
      const result = await studentOnboardingService.listDocuments(tenantId, studentId);
      if (mounted.current) setItems(result.data ?? []);
    } catch (cause) {
      if (!mounted.current) return;
      const denied = (cause as { response?: { status?: number } })?.response?.status === 403;
      if (denied) setReadOnly(true);
      setLoadError(denied ? "You do not have permission to see this student's documents. Ask your institution admin or a student records user." : getApiErrorMessage(cause));
    } finally {
      if (mounted.current) setLoading(false);
    }
  }, [tenantId, studentId]);

  useEffect(() => { void refresh(); }, [refresh]);
  const pendingCount = items.filter((item) => item.status !== "VERIFIED").length;

  const reportFailure = (cause: unknown) => {
    const denied = (cause as { response?: { status?: number } })?.response?.status === 403;
    if (denied) setReadOnly(true);
    notify.error(denied ? READ_ONLY_MESSAGE : cause, { title: "Could not update the document" });
  };

  const upload = async (item: StudentDocumentItem, file?: File) => {
    if (!file) return;
    setSavingId(item.id);
    try {
      await studentOnboardingService.uploadDocument(tenantId, studentId, item.documentTypeId, file);
      notify.success("File uploaded. It cannot be verified until the security check finishes.");
      await refresh();
    } catch (cause) {
      reportFailure(cause);
    } finally {
      if (mounted.current) setSavingId("");
    }
  };

  const runAction = async (item: StudentDocumentItem, action: "seen" | "verify" | "reject") => {
    if (action === "reject") {
      const ok = await confirm({
        title: "Reject this document?",
        message: `The student will be asked to submit "${item.documentTypeName}" again. The reason you typed is kept in the record.`,
        confirmLabel: "Reject document",
      });
      if (!ok) return;
    }
    setSavingId(item.id);
    try {
      if (action === "seen") await studentOnboardingService.markSeenInPerson(tenantId, studentId, item.id);
      if (action === "verify") await studentOnboardingService.verify(tenantId, studentId, item.id);
      if (action === "reject") await studentOnboardingService.reject(tenantId, studentId, item.id, reasons[item.id] ?? "");
      notify.success(action === "reject" ? "Document rejected. The reason was recorded." : "Document updated.");
      await refresh();
    } catch (cause) {
      reportFailure(cause);
    } finally {
      if (mounted.current) setSavingId("");
    }
  };

  return (
    <Panel title="Student documents" description="Institution checklist, submitted files and verification status."
      action={<Badge tone={pendingCount > 0 ? "warning" : "success"}>{pendingCount} pending</Badge>}>
      <div className="um-panel-body">
        {readOnly && <Notice tone="info" inline>View only: you cannot change documents with your role. Ask your institution admin if you need document access.</Notice>}
        {!loading && loadError ? <ErrorState title="Could not load student documents" message={loadError}
          action={<Button variant="secondary" onClick={() => void refresh()}>Try again</Button>} /> : null}
        {loading ? (
          <div role="status" aria-busy="true" aria-label="Loading student documents">
            <SkeletonCard><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={2} /></SkeletonCard>
          </div>
        ) : null}
        {!loading && !loadError && items.length === 0 ? (
          <EmptyState title="No documents to collect" description="No document checklist items are configured for this institution. Ask your institution admin to set up the checklist." icon="file-text" />
        ) : null}
        {!loading && !loadError && items.map((item) => {
          const busy = readOnly || savingId === item.id || item.status === "VERIFIED";
          const cannotVerify = !item.seenInPerson && (!item.fileId || item.scanStatus !== "CLEAN");
          return (
            <article key={item.id} className="app-card um-document">
              <div className="um-document__head">
                <div><strong>{item.documentTypeName}</strong>{item.required && <span className="um-meta"> · Required</span>}</div>
                <StatusBadge status={item.status} label={documentStatusLabel(item.status)} />
              </div>
              {item.rejectionReason && <Notice tone="danger" inline>Reason: {item.rejectionReason}</Notice>}
              {item.fileId && <p className="um-meta">Security check: {scanStatusLabel(item.scanStatus)}</p>}
              {item.fileId && item.scanStatus !== "CLEAN" && <Notice tone="info" inline>The file is waiting for a security check, so it cannot be verified yet. If it stays like this, contact EDU 360 support.</Notice>}
              {item.seenInPerson && <p className="um-meta">Seen in person by {item.seenByName ?? "an administrator"} on {item.seenAt ? new Date(item.seenAt).toLocaleDateString() : "a date that was not recorded"}.</p>}
              <div className="um-document__actions">
                <FileInput id={`upload-${item.id}`} label="Upload file" accept=".pdf,image/jpeg,image/png,application/pdf"
                  disabled={busy} onChange={(files) => void upload(item, files[0])} />
                {!item.fileId && <Button size="sm" variant="secondary" disabled={busy} onClick={() => void runAction(item, "seen")}>Seen in person</Button>}
                <Button size="sm" disabled={busy || cannotVerify} onClick={() => void runAction(item, "verify")}>Verify</Button>
              </div>
              {!busy && cannotVerify && <p className="um-meta">Verify turns on once the file passes the security check, or once you mark it as seen in person.</p>}
              {item.status !== "VERIFIED" && <div className="um-document__actions">
                <TextField id={`reject-${item.id}`} label="Rejection reason" value={reasons[item.id] ?? ""} onChange={(event) => setReasons((prev) => ({ ...prev, [item.id]: event.target.value }))} />
                <Button size="sm" variant="danger" disabled={readOnly || savingId === item.id || !(reasons[item.id] ?? "").trim()} onClick={() => void runAction(item, "reject")}>Reject</Button>
              </div>}
              {item.status !== "VERIFIED" && !(reasons[item.id] ?? "").trim() && <p className="um-meta">Type a reason to turn on Reject.</p>}
            </article>
          );
        })}
      </div>
      {dialog}
    </Panel>
  );
}
