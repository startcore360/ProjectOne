import { useCallback, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import {
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  StatusBadge,
  TextField,
  useReasonDialog,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import PublishGateBlockModal from "../components/PublishGateBlockModal";
import {
  institutionService,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";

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

/** One student of a class on the class report-card review (GET /report-cards/class). */
export type ClassCardRow = {
  student_profile_id: string;
  student_name: string;
  student_code: string;
  report_card_id: string | null;
  status: string | null;
  grade_letter: string | null;
  total_marks: number | null;
  max_total_marks: number | null;
  percentage: number | null;
  waiting_papers: number;
  fee_due: number | null;
};
type ClassOutcome = {
  student_profile_id: string;
  student_name: string;
  outcome: "PUBLISHED" | "HELD_FEES_DUE" | "WAITING_FOR_MARKS" | "BLOCKED";
  fee_due?: number | null;
  waiting_papers?: number | null;
  message?: string | null;
};
type PublishClassResult = {
  published: number;
  held_fees_due: number;
  waiting_for_marks: number;
  blocked: number;
  results: ClassOutcome[];
  students: ClassCardRow[];
};

const rupees = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" });

function outcomeText(item: ClassOutcome): string {
  switch (item.outcome) {
    case "PUBLISHED":
      return "Published";
    case "HELD_FEES_DUE":
      return `Held – fees due ${rupees.format(Number(item.fee_due ?? 0))}`;
    case "WAITING_FOR_MARKS":
      return `Waiting for marks (${item.waiting_papers ?? 0} subject${item.waiting_papers === 1 ? "" : "s"})`;
    default:
      return item.message || "Could not be published";
  }
}

function cardStatusLabel(row: ClassCardRow): string {
  if (!row.status) return "Not made yet";
  if (row.status === "PUBLISHED") return "Published";
  // UX-41: the hold comes from the data (fees due, marks waiting), so it is still shown after a reload.
  if (row.status === "DRAFT" && Number(row.fee_due ?? 0) > 0) return `Draft – held, fees due ${rupees.format(Number(row.fee_due))}`;
  if (row.status === "DRAFT" && row.waiting_papers > 0) return "Draft – waiting for marks";
  if (row.status === "DRAFT") return "Draft";
  return row.status;
}

// RT-04: onChanged lets the page reload its "Report card" list after drafts are made or a class is published.
function ClassReportCards({ tenantId, institutionId, onChanged }: { tenantId: string; institutionId: string; onChanged?: () => void }) {
  const { can } = useTenantAccess();
  const canPublish = can("RESULT_PUBLISH");
  const { confirm, dialog } = useConfirm();
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [sectionId, setSectionId] = useState("");
  const [rows, setRows] = useState<ClassCardRow[]>([]);
  const [outcomes, setOutcomes] = useState<ClassOutcome[]>([]);
  const [summary, setSummary] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState<"" | "generate" | "publish">("");

  useEffect(() => {
    let active = true;
    setSectionId("");
    setRows([]);
    Promise.all([
      institutionService.listSections(tenantId, institutionId).catch(() => [] as SectionItem[]),
      institutionService.listSchoolClasses(tenantId, institutionId).catch(() => [] as SchoolClassItem[]),
    ]).then(([sectionList, classList]) => {
      if (!active) return;
      setSections(sectionList.filter((item) => item.status === "ACTIVE"));
      setClasses(classList);
    });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  const sectionLabel = useCallback(
    (item: SectionItem) => {
      const className = classes.find((c) => c.classId === item.classId)?.className;
      return className ? `${className} – ${item.sectionName}` : item.sectionName;
    },
    [classes],
  );

  const loadClass = useCallback(
    async (wanted: string) => {
      if (!wanted) return;
      setLoading(true);
      setError("");
      try {
        const response = await api.get<ClassCardRow[]>(
          `/api/tenants/${tenantId}/academic/report-cards/class`,
          { params: { institutionId, sectionId: wanted } },
        );
        setRows(response.data ?? []);
      } catch (cause) {
        setRows([]);
        setError(getApiErrorMessage(cause));
      } finally {
        setLoading(false);
      }
    },
    [tenantId, institutionId],
  );

  async function generate() {
    if (!sectionId || busy) return;
    setBusy("generate");
    setError("");
    setSummary("");
    setOutcomes([]);
    try {
      const response = await api.post<ClassCardRow[]>(
        `/api/tenants/${tenantId}/academic/report-cards/generate`,
        { institutionId, sectionId },
      );
      setRows(response.data ?? []);
      setSummary("Draft report cards are ready. Check the marks below, then publish the class.");
      onChanged?.();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy("");
    }
  }

  async function publishClass() {
    if (!sectionId || busy) return;
    const ok = await confirm({
      title: "Publish report cards for this class?",
      message:
        "Each student's yearly report card is published on its own. Cards of students with fees due or marks still waiting are held back and listed after publishing.",
      confirmLabel: "Publish class",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy("publish");
    setError("");
    setSummary("");
    try {
      const response = await api.post<PublishClassResult>(
        `/api/tenants/${tenantId}/academic/report-cards/publish-class`,
        { institutionId, sectionId },
      );
      const data = response.data;
      setRows(data.students ?? []);
      setOutcomes(data.results ?? []);
      onChanged?.();
      setSummary(
        `${data.published} published, ${data.held_fees_due} held for fees, ${data.waiting_for_marks} waiting for marks` +
          (data.blocked ? `, ${data.blocked} could not be published` : "") +
          ".",
      );
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy("");
    }
  }

  const drafts = rows.filter((row) => row.status === "DRAFT").length;

  return (
    <Panel
      title="Class report cards"
      description="Make the yearly report card for every student of a class from their approved marks, review it, then publish the class."
    >
      <div className="app-panel__body">
        <SelectField
          id="report-card-class"
          label="Class"
          value={sectionId}
          onChange={(event) => {
            setSectionId(event.target.value);
            setOutcomes([]);
            setSummary("");
            setRows([]);
            if (event.target.value) void loadClass(event.target.value);
          }}
        >
          <option value="">{sections.length ? "Choose a class" : "No classes yet"}</option>
          {sections.map((item) => (
            <option key={item.sectionId} value={item.sectionId}>
              {sectionLabel(item)}
            </option>
          ))}
        </SelectField>
        {error && <Notice tone="danger">{error}</Notice>}
        {summary && <Notice tone="info">{summary}</Notice>}
        {sectionId && canPublish && (
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              disabled={Boolean(busy) || loading || rows.length === 0}
              busy={busy === "generate"}
              onClick={() => void generate()}
            >
              Make draft report cards
            </Button>
            <Button
              type="button"
              disabled={Boolean(busy) || loading || drafts === 0}
              busy={busy === "publish"}
              title={drafts === 0 ? "Make the draft report cards first." : undefined}
              onClick={() => void publishClass()}
            >
              Publish class
            </Button>
          </div>
        )}
        {loading && <SkeletonCard />}
        {sectionId && !loading && (
          <DataTable
            headers={["Student", "Marks", "Grade", "Subjects waiting", "Fees due", "Report card"]}
            pagination={false}
            empty={rows.length === 0}
            emptyMessage="No active students in this class."
          >
            {rows.map((row) => {
              const outcome = outcomes.find((item) => item.student_profile_id === row.student_profile_id);
              return (
                <tr key={row.student_profile_id}>
                  <td>
                    {row.student_name} ({row.student_code})
                  </td>
                  <td>
                    {row.max_total_marks
                      ? `${row.total_marks} / ${row.max_total_marks} (${row.percentage}%)`
                      : "—"}
                  </td>
                  <td>{row.grade_letter ?? "—"}</td>
                  <td>{row.waiting_papers > 0 ? row.waiting_papers : "None"}</td>
                  <td>{Number(row.fee_due ?? 0) > 0 ? rupees.format(Number(row.fee_due)) : "None"}</td>
                  <td>
                    {outcome ? (
                      <StatusBadge
                        label={outcomeText(outcome)}
                        status={outcome.outcome === "PUBLISHED" ? "PUBLISHED" : outcome.outcome === "BLOCKED" ? "REJECTED" : "PENDING"}
                      />
                    ) : (
                      <StatusBadge label={cardStatusLabel(row)} status={row.status === "DRAFT" && (Number(row.fee_due ?? 0) > 0 || row.waiting_papers > 0) ? "PENDING" : row.status ?? "DRAFT"} />
                    )}
                  </td>
                </tr>
              );
            })}
          </DataTable>
        )}
      </div>
      {dialog}
    </Panel>
  );
}

export default function ReportCardViewerPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const access = useTenantAccess();
  const canPublishResults = access.can("RESULT_PUBLISH");
  // FN-10: the School Principal (RESULT_WITHDRAW) may withdraw a published card to remake it.
  const canWithdrawResults = access.can("RESULT_WITHDRAW");
  const { ask, dialog: reasonDialog } = useReasonDialog();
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
  const [listVersion, setListVersion] = useState(0);
  const refreshList = useCallback(() => setListVersion((v) => v + 1), []);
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
  }, [tenantId, institutionId, listVersion]);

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

  async function withdrawCard() {
    if (!tenantId || !card) return;
    const why = await ask({
      title: "Withdraw this report card?",
      description: `${card.full_name} and their guardians will no longer see it. It goes back to Draft, so you can make it again (for example to add the grade) and publish it again.`,
      label: "Reason for withdrawing",
      confirmLabel: "Withdraw report card",
      confirmTone: "danger",
    });
    if (!why) return;
    setBusy(true);
    setError("");
    setFeedback("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/report-cards/${card.report_card_id}/withdraw`, { reason: why });
      setCard({ ...card, status: "DRAFT" });
      refreshList();
      setFeedback("The report card was withdrawn and is a draft again. Make the class drafts again to refresh its marks and grade, then publish it.");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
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
        description="Make and publish yearly report cards for a class, or open one student's report card to print it."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {feedback && <Notice tone="success">{feedback}</Notice>}
      {canPublishResults && (
        <Notice tone="info">
          Exam results are published class by class on the{" "}
          <Link to="/academic/results">Publish results</Link> page, once every mark is approved.
        </Notice>
      )}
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
      {tenantId && institutionId && (
        <ClassReportCards tenantId={tenantId} institutionId={institutionId} onChanged={refreshList} />
      )}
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
            {card.status === "PUBLISHED" && canWithdrawResults && (
              <Button type="button" variant="danger" disabled={busy} onClick={() => void withdrawCard()}>
                Withdraw report card
              </Button>
            )}
          </div>
        </Panel>
      )}
      <PublishGateBlockModal open={blocked} reason={reason} onClose={() => setBlocked(false)} />
      {dialog}
      {reasonDialog}
    </div>
  );
}
