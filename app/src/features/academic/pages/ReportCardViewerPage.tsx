import { useEffect, useState } from "react";
import {
  Button,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import PublishGateBlockModal from "../components/PublishGateBlockModal";

import { getApiErrorMessage } from "../../../lib/apiErrors";
type Card = {
  report_card_id: string;
  full_name: string;
  student_code: string;
  academic_session_label: string;
  semester_label?: string | null;
  sgpa: number;
  cgpa: number;
  total_credits: number;
  grade_letter: string;
  status: string;
  verification_hash: string;
};

type CardRow = {
  report_card_id: string;
  full_name: string;
  student_code: string;
  academic_session_label: string;
  semester_label?: string | null;
  status: string;
};

export default function ReportCardViewerPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const [rows, setRows] = useState<CardRow[]>([]);
  const [reportCardId, setReportCardId] = useState("");
  const [card, setCard] = useState<Card | null>(null);
  const [blocked, setBlocked] = useState(false);
  const [reason, setReason] = useState("");
  const [feedback, setFeedback] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const { confirm, dialog } = useConfirm();

  useEffect(() => {
    if (!tenantId || !institutionId) return;
    let active = true;
    api
      .get<CardRow[]>(`/api/tenants/${tenantId}/academic/report-cards`, { params: { institutionId } })
      .then((response) => active && setRows(response.data))
      .catch(() => active && setRows([]));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  async function load(idOverride?: string) {
    const wanted = (idOverride ?? reportCardId).trim();
    if (!tenantId || !wanted) {
      setError("Enter the report card reference before loading.");
      return;
    }
    setLoading(true);
    setError("");
    setFeedback("");
    setCard(null);
    try {
      const response = await api.get<Card>(
        `/api/tenants/${tenantId}/academic/report-cards/${wanted}`,
      );
      setCard(response.data);
      setFeedback("Report card loaded. Review the details before printing or publishing.");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function publish() {
    if (!tenantId || !card) return;
    const ok = await confirm({
      title: "Publish this report card?",
      message: `${card.full_name} and their guardians will be able to see the result.`,
      confirmLabel: "Publish",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setFeedback("");
    try {
      const response = await api.post<Card>(
        `/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/publish`,
      );
      setCard(response.data);
      setFeedback("The report card has been published. Students can now view the result.");
    } catch (cause) {
      const message = getApiErrorMessage(cause);
      setReason(message);
      setBlocked(true);
      setError(message);
    } finally {
      setBusy(false);
    }
  }

  async function downloadPdf() {
    if (!tenantId || !card) return;
    setBusy(true);
    setError("");
    try {
      const response = await api.get(
        `/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/pdf`,
        { responseType: "blob" },
      );
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = "report-card.pdf";
      link.click();
      URL.revokeObjectURL(url);
      setFeedback("The report card PDF was created.");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Results"
        description="Review a student's published academic record, download the PDF report card and publish only after the existing result checks pass."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {feedback && <Notice tone="success">{feedback}</Notice>}
      <Panel
        title="Find report card"
        description="Choose a report card from the list. If you were given a reference, you can enter it instead."
      >
        <div className="app-panel__body">
          <InstitutionPicker
            id="report-card-institution"
            institutions={institutions}
            value={institutionId}
            onChange={(value) => {
              setInstitutionId(value);
              setRows([]);
            }}
          />
          <SelectField
            id="report-card-list"
            label="Report card"
            value={rows.some((row) => row.report_card_id === reportCardId) ? reportCardId : ""}
            onChange={(event) => {
              setReportCardId(event.target.value);
              if (event.target.value) void load(event.target.value);
            }}
          >
            <option value="">{rows.length ? "Choose a student" : "No report cards yet"}</option>
            {rows.map((row) => (
              <option key={row.report_card_id} value={row.report_card_id}>
                {row.full_name} ({row.student_code}) · {row.academic_session_label}
                {row.semester_label ? ` · ${row.semester_label}` : ""} · {row.status}
              </option>
            ))}
          </SelectField>
          <form
            className="app-form"
            onSubmit={(event) => {
              event.preventDefault();
              if (reportCardId.trim() && !loading) void load();
            }}
          >
            <TextField
              id="report-card-reference"
              label="Or enter a report card reference"
              value={reportCardId}
              onChange={(event) => setReportCardId(event.target.value)}
            />
            <Button type="submit" busy={loading} disabled={!reportCardId.trim() || loading}>
              Load report card
            </Button>
          </form>
        </div>
      </Panel>
      {loading && <SkeletonCard />}
      {!loading && !card && !error && (
        <EmptyState
          title="No report card loaded"
          description="Choose a report card from the list to view the official academic record."
        />
      )}
      {card && (
        <Panel
          title="Official academic record"
          description="College report cards show SGPA and CGPA; school grade bands appear on the marksheet screen."
        >
          <h3>{card.full_name}</h3>
          <p>Student code: {card.student_code}</p>
          <dl>
            <dt>Academic session</dt>
            <dd>{card.academic_session_label}</dd>
            {card.semester_label && (
              <>
                <dt>Semester</dt>
                <dd>{card.semester_label}</dd>
              </>
            )}
            <dt>SGPA</dt>
            <dd>{card.sgpa ?? "—"}</dd>
            <dt>CGPA</dt>
            <dd>{card.cgpa ?? "—"}</dd>
            <dt>Total credits</dt>
            <dd>{card.total_credits}</dd>
            <dt>Grade</dt>
            <dd>{card.grade_letter ?? "—"}</dd>
            <dt>Status</dt>
            <dd>
              <StatusBadge status={card.status} />
            </dd>
          </dl>
          <p>Verification reference: {card.verification_hash}</p>
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              disabled={busy}
              busy={busy}
              onClick={() => void downloadPdf()}
            >
              Download PDF
            </Button>
            {card.status !== "PUBLISHED" && (
              <Button type="button" disabled={busy} busy={busy} onClick={() => void publish()}>
                Publish report card
              </Button>
            )}
          </div>
        </Panel>
      )}
      <PublishGateBlockModal open={blocked} reason={reason} onClose={() => setBlocked(false)} />
      {dialog}
    </div>
  );
}
