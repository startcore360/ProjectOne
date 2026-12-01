import { useState } from "react";
import { Button, EmptyState, Notice, PageHeader, Panel, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import PublishGateBlockModal from "../components/PublishGateBlockModal";

type Card = { report_card_id: string; full_name: string; student_code: string; sgpa: number; cgpa: number; total_credits: number; grade_letter: string; status: string; verification_hash: string };

export default function ReportCardViewerPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [reportCardId, setReportCardId] = useState("");
  const [card, setCard] = useState<Card | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [reason, setReason] = useState("");
  const [feedback, setFeedback] = useState("");
  const [feedbackTone, setFeedbackTone] = useState<"success" | "warning">("warning");

  async function load() {
    if (!tenantId || !reportCardId.trim()) return;
    try {
      const response = await api.get<Card>(`/api/tenants/${tenantId}/academic/report-cards/${reportCardId.trim()}`);
      setCard(response.data); setFeedback("");
    } catch (error) {
      setCard(null);
      setFeedbackTone("warning");
      setFeedback(error instanceof Error ? error.message : "Unable to load report card.");
    }
  }
  async function publish() {
    if (!tenantId || !card) return;
    try {
      const response = await api.post<Card>(`/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/publish`);
      setCard(response.data); setFeedbackTone("success"); setFeedback("Report card published.");
    } catch (error) {
      const message = error instanceof Error ? error.message : "Publication blocked by a required gate.";
      setReason(message); setBlocked(true); setFeedbackTone("warning"); setFeedback("Report card was not published.");
    }
  }

  return (
    <div className="app-page">
      <PageHeader title="Report card & official transcript" description="See academic results and print the official transcript." />
      <Panel title="Find a report card" description="Paste the report card ID you were given, then load it.">
        <form className="app-form" onSubmit={(e) => { e.preventDefault(); void load(); }}>
          <TextField id="report-card-id" label="Report card ID" required value={reportCardId} onChange={(e) => setReportCardId(e.target.value)} placeholder="Paste the report card ID" />
          <div className="app-inline-actions">
            <Button type="submit" disabled={!reportCardId.trim()}>Load report card</Button>
          </div>
        </form>
      </Panel>
      {feedback && <Notice tone={feedbackTone}>{feedback}</Notice>}
      {!card && !feedback && (
        <EmptyState title="No report card loaded" description="Enter a report card ID above to see its results." />
      )}
      {card && (
        <Panel title="EDU 360 — Official Academic Transcript" description={`Student: ${card.full_name} (${card.student_code})`}>
          <article className="report-card-print">
            <dl><dt>SGPA</dt><dd>{card.sgpa}</dd><dt>CGPA</dt><dd>{card.cgpa}</dd><dt>Total credits</dt><dd>{card.total_credits}</dd><dt>Grade</dt><dd>{card.grade_letter}</dd><dt>Status</dt><dd>{card.status}</dd></dl>
            <p>Verification reference: {card.verification_hash}</p>
            <div className="app-inline-actions">
              <Button type="button" variant="secondary" onClick={() => window.print()}>Print transcript</Button>
              {card.status !== "PUBLISHED" && <Button type="button" onClick={publish}>Publish report card</Button>}
            </div>
          </article>
        </Panel>
      )}
      <PublishGateBlockModal open={blocked} reason={reason} onClose={() => setBlocked(false)} />
    </div>
  );
}
