import { useState } from "react";
import { Button, EmptyState, Notice, PageHeader, Panel, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import PublishGateBlockModal from "../components/PublishGateBlockModal";

type Card = { report_card_id: string; full_name: string; student_code: string; academic_session_label: string; semester_label?: string | null; sgpa: number; cgpa: number; total_credits: number; grade_letter: string; status: string; verification_hash: string };

export default function ReportCardViewerPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [reportCardId, setReportCardId] = useState("");
  const [card, setCard] = useState<Card | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [reason, setReason] = useState("");
  const [feedback, setFeedback] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);

  async function load() {
    if (!tenantId || !reportCardId.trim()) { setError("Enter the report card reference before loading."); return; }
    setLoading(true); setError(""); setFeedback(""); setCard(null);
    try {
      const response = await api.get<Card>(`/api/tenants/${tenantId}/academic/report-cards/${reportCardId.trim()}`);
      setCard(response.data); setFeedback("Report card loaded. Review the details before printing or publishing.");
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The report card could not be loaded. Check the reference or contact the examination office."); }
    finally { setLoading(false); }
  }

  async function publish() {
    if (!tenantId || !card) return;
    setBusy(true); setError(""); setFeedback("");
    try {
      const response = await api.post<Card>(`/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/publish`);
      setCard(response.data); setFeedback("The report card has been published. Students can now view the result.");
    } catch (cause) {
      const message = cause instanceof Error ? cause.message : "The result was not published. Ask the examination office to check marks approval and fee records.";
      setReason(message); setBlocked(true); setError(message);
    } finally { setBusy(false); }
  }

  async function downloadPdf() {
    if (!tenantId || !card) return;
    setBusy(true); setError("");
    try {
      const response = await api.get(`/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/pdf`, { responseType: "blob" });
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a"); link.href = url; link.download = "report-card.pdf"; link.click();
      URL.revokeObjectURL(url);
      setFeedback("The report card PDF was created.");
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The PDF could not be created. Contact the examination office."); }
    finally { setBusy(false); }
  }

  return <main className="app-page">
    <PageHeader title="Results" description="Review a student's published academic record, download the PDF report card and publish only after the existing result checks pass." />
    {error && <Notice tone="danger">{error}</Notice>}
    {feedback && <Notice tone="success">{feedback}</Notice>}
    <Panel title="Find report card" description="Enter the report card reference supplied by the examination office.">
      <div className="app-panel__body">
        <form className="app-form" style={{ maxWidth: "36rem" }} onSubmit={(event) => { event.preventDefault(); if (reportCardId.trim() && !loading) void load(); }}>
          <TextField id="report-card-reference" label="Report card reference" value={reportCardId} onChange={(event) => setReportCardId(event.target.value)} />
          <Button type="submit" busy={loading} disabled={!reportCardId.trim() || loading}>Load report card</Button>
        </form>
      </div>
    </Panel>
    {loading && <p role="status">Loading report card…</p>}
    {!loading && !card && !error && <EmptyState title="No report card loaded" description="Enter a report card reference to view the official academic record." />}
    {card && <Panel title="Official academic record" description="College report cards show SGPA and CGPA; school grade bands appear on the marksheet screen.">
      <h3>{card.full_name}</h3><p>Student code: {card.student_code}</p>
      <dl><dt>Academic session</dt><dd>{card.academic_session_label}</dd>{card.semester_label && <><dt>Semester</dt><dd>{card.semester_label}</dd></>}<dt>SGPA</dt><dd>{card.sgpa ?? "—"}</dd><dt>CGPA</dt><dd>{card.cgpa ?? "—"}</dd><dt>Total credits</dt><dd>{card.total_credits}</dd><dt>Grade</dt><dd>{card.grade_letter ?? "—"}</dd><dt>Status</dt><dd>{card.status}</dd></dl>
      <p>Verification reference: {card.verification_hash}</p>
      <div className="app-inline-actions">
        <Button type="button" variant="secondary" disabled={busy} busy={busy} onClick={() => void downloadPdf()}>Download PDF</Button>
        {card.status !== "PUBLISHED" && <Button type="button" disabled={busy} busy={busy} onClick={() => void publish()}>Publish report card</Button>}
      </div>
    </Panel>}
    <PublishGateBlockModal open={blocked} reason={reason} onClose={() => setBlocked(false)} />
  </main>;
}
