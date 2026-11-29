import { useCallback, useEffect, useState } from "react";
import { Badge, Button, ErrorState, Notice, Panel, Spinner, TextField } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentDocumentItem } from "../../api/studentOnboardingService";

export interface StudentDocumentsPanelProps { tenantId: string; studentId: string; }

export function StudentDocumentsPanel({ tenantId, studentId }: StudentDocumentsPanelProps) {
  const [items, setItems] = useState<StudentDocumentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [savingId, setSavingId] = useState("");
  const [readOnly, setReadOnly] = useState(false);
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(null);
  const [reasons, setReasons] = useState<Record<string, string>>({});

  const refresh = useCallback(async () => {
    setLoading(true); setLoadError("");
    try { const result = await studentOnboardingService.listDocuments(tenantId, studentId); setItems(result.data ?? []); }
    catch (cause) {
      const denied = (cause as { response?: { status?: number } })?.response?.status === 403;
      if (denied) setReadOnly(true);
      setLoadError(denied ? "Your role does not have STUDENT_SEARCH for this student record. Ask an authorised Student Records user or your Institution Admin." : getApiErrorMessage(cause));
    }
    finally { setLoading(false); }
  }, [tenantId, studentId]);

  useEffect(() => { void refresh(); }, [refresh]);
  const pendingCount = items.filter((item) => item.status !== "VERIFIED").length;

  const upload = async (item: StudentDocumentItem, file?: File) => {
    if (!file) return;
    setSavingId(item.id); setFeedback(null);
    try {
      await studentOnboardingService.uploadDocument(tenantId, studentId, item.documentTypeId, file);
      setFeedback({ tone: "success", message: "The file was uploaded and is waiting for a security check. It cannot be verified until the scanner reports CLEAN. Contact EDU 360 support if the check remains pending." });
      await refresh();
    } catch (cause) {
      const denied = (cause as { response?: { status?: number } })?.response?.status === 403;
      if (denied) setReadOnly(true);
      setFeedback({ tone: "danger", message: denied ? "This is read-only access. Your role can view student records but cannot change documents. Ask your Institution Admin to grant the appropriate existing action." : getApiErrorMessage(cause) });
    }
    finally { setSavingId(""); }
  };

  const runAction = async (item: StudentDocumentItem, action: "seen" | "verify" | "reject") => {
    setSavingId(item.id); setFeedback(null);
    try {
      if (action === "seen") await studentOnboardingService.markSeenInPerson(tenantId, studentId, item.id);
      if (action === "verify") await studentOnboardingService.verify(tenantId, studentId, item.id);
      if (action === "reject") await studentOnboardingService.reject(tenantId, studentId, item.id, reasons[item.id] ?? "");
      setFeedback({ tone: "success", message: action === "reject" ? "The document was rejected with the reason recorded." : "The document status was updated." });
      await refresh();
    } catch (cause) {
      const denied = (cause as { response?: { status?: number } })?.response?.status === 403;
      if (denied) setReadOnly(true);
      setFeedback({ tone: "danger", message: denied ? "This is read-only access. Your role can view student records but cannot change documents. Ask your Institution Admin to grant the appropriate existing action." : getApiErrorMessage(cause) });
    }
    finally { setSavingId(""); }
  };

  return (
    <Panel title="Student documents" description="Institution checklist, submitted files and verification status."
      action={<Badge tone={pendingCount > 0 ? "warning" : "success"}>{pendingCount} pending</Badge>}>
      <div className="app-panel__body app-stack">
        {readOnly && <Notice tone="info">Read-only access: document changes are disabled for this role. Contact your Institution Admin if you need document-management access.</Notice>}
        {feedback && <Notice tone={feedback.tone}>{feedback.message}</Notice>}
        {!loading && loadError ? <ErrorState title="Could not load student documents" message={loadError}
          action={<Button variant="secondary" onClick={() => void refresh()}>Retry</Button>} /> : null}
        {loading ? <div role="status" aria-busy="true"><Spinner /> Loading student documents…</div> : null}
        {!loading && !loadError && items.length === 0 ? <p className="app-empty-inline">No document checklist items are configured for this institution. Ask your Institution Admin to configure the checklist.</p> : null}
        {!loading && !loadError && items.map((item) => (
          <article key={item.id} className="app-card app-stack--sm">
            <div className="app-row app-row--between">
              <div><strong>{item.documentTypeName}</strong>{item.required && <span className="app-muted"> · Required</span>}</div>
              <Badge tone={item.status === "VERIFIED" ? "success" : item.status === "REJECTED" ? "danger" : "warning"}>{item.status}</Badge>
            </div>
            {item.rejectionReason && <Notice tone="danger" inline>Reason: {item.rejectionReason}</Notice>}
            {item.fileId && <p className="app-muted">Security scan: {item.scanStatus}</p>}
            {item.fileId && item.scanStatus !== "CLEAN" && <Notice tone="info" inline>The file is waiting for a security check. It cannot be verified yet. This is normal until the scanner is switched on. Contact EDU 360 support if it stays like this.</Notice>}
            {item.seenInPerson && <p className="app-muted">Seen in person by {item.seenByName ?? "an administrator"} on {item.seenAt ? new Date(item.seenAt).toLocaleDateString() : "recorded date unavailable"}.</p>}
            <div className="app-row app-row--wrap">
              <label className="eds-field"><span>Upload file</span><input type="file" accept=".pdf,image/jpeg,image/png,application/pdf" disabled={readOnly || savingId === item.id || item.status === "VERIFIED"} onChange={(event) => void upload(item, event.target.files?.[0])} /></label>
              {!item.fileId && <Button size="sm" variant="secondary" disabled={readOnly || savingId === item.id || item.status === "VERIFIED"} onClick={() => void runAction(item, "seen")}>Seen in person</Button>}
              <Button size="sm" disabled={readOnly || savingId === item.id || item.status === "VERIFIED" || (!item.seenInPerson && (!item.fileId || item.scanStatus !== "CLEAN"))} onClick={() => void runAction(item, "verify")}>Verify</Button>
            </div>
            {item.status !== "VERIFIED" && <div className="app-row app-row--wrap">
              <TextField id={`reject-${item.id}`} label="Rejection reason" value={reasons[item.id] ?? ""} onChange={(event) => setReasons((prev) => ({ ...prev, [item.id]: event.target.value }))} />
              <Button size="sm" variant="danger" disabled={readOnly || savingId === item.id || !(reasons[item.id] ?? "").trim()} onClick={() => void runAction(item, "reject")}>Reject</Button>
            </div>}
          </article>
        ))}
      </div>
    </Panel>
  );
}
