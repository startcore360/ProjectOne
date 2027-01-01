import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import { useParams } from "react-router-dom";
import { Form, Button, DataTable, EmptyState, Notice, PageHeader, Panel, SelectField, StatusBadge, TextAreaField, humanizeStatus, TextField } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm } from "../../../hooks";
import { formatDay } from "../../../utils/dateUtils";
import { staffService } from "../../institution-admin/api/staffService";
import "./StaffAppraisalPage.css";
import { institutionService, type AcademicSessionItem } from "../../institution-admin/api/institutionService";

type Cycle = { id: string; institution_id: string; academic_year_id: string; name: string; start_date: string; end_date: string; status: string; row_version: number };
type Submission = { id: string; staff_id: string; self_score: number | null; hod_score: number | null; principal_score: number | null; final_rating: number | null; status: string; comments_json?: Record<string, unknown> };
type Kpi = { label: string; score: number; weight: number };

const INITIAL_KPIS: Kpi[] = [
  { label: "KPI 1", score: 50, weight: 25 },
  { label: "KPI 2", score: 50, weight: 25 },
  { label: "KPI 3", score: 50, weight: 25 },
  { label: "KPI 4", score: 50, weight: 25 },
];

export default function StaffAppraisalPage() {
  const { institutionId } = useParams<{ institutionId: string }>();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [cycles, setCycles] = useState<Cycle[]>([]);
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");
  const [draft, setDraft] = useState({ academicYearId: "", name: "", startDate: "", endDate: "" });
  const [selectedCycle, setSelectedCycle] = useState("");
  const [selfScore, setSelfScore] = useState("50");
  const [submissions, setSubmissions] = useState<Submission[]>([]);
  const [selectedSubmission, setSelectedSubmission] = useState("");
  const [peerFeedback, setPeerFeedback] = useState("");
  const [hodScore, setHodScore] = useState("50");
  const [hodComments, setHodComments] = useState("");
  const [principalScore, setPrincipalScore] = useState("50");
  const [principalComments, setPrincipalComments] = useState("");
  const [promotionReadiness, setPromotionReadiness] = useState("NOT_ASSESSED");
  const [kpis, setKpis] = useState<Kpi[]>(INITIAL_KPIS);
  const [staffNames, setStaffNames] = useState<Record<string, string>>({});
  const { confirm, dialog: confirmDialog } = useConfirm();
  // Each form is shown only to a role the server lets use it.
  const actions = useAppSelector((state) => state.tenantPermissions.current?.allowedActions);
  const can = (action: string) => Boolean(actions?.includes(action));
  const canManageCycle = can("STAFF_APPRAISAL_CYCLE_MANAGE");
  const canSelf = can("STAFF_APPRAISAL_SELF_SUBMIT");
  const canPeer = can("STAFF_APPRAISAL_PEER_REVIEW");
  const canHod = can("STAFF_APPRAISAL_HOD_SCORE");
  const canPrincipal = can("STAFF_APPRAISAL_PRINCIPAL_REVIEW");

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError("");
    try {
      const response = await api.get<Cycle[]>(`/api/tenants/${tenantId}/institutions/${institutionId}/appraisals/cycles`);
      setCycles(response.data ?? []);
    } catch (e) { setError(getApiErrorMessage(e)); }
    finally { setLoading(false); }
  }, [tenantId, institutionId]);

  const loadSubmissions = useCallback(async () => {
    if (!tenantId || !selectedCycle) { setSubmissions([]); return; }
    try {
      const response = await api.get<Submission[]>(`/api/tenants/${tenantId}/appraisals/cycles/${selectedCycle}/submissions`);
      setSubmissions(response.data ?? []);
    } catch (e) { setError(getApiErrorMessage(e)); }
  }, [tenantId, selectedCycle]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => { void loadSubmissions(); }, [loadSubmissions]);
  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    institutionService.listAcademicSessions(tenantId, institutionId)
      .then((res) => { if (active) setSessions(Array.isArray(res) ? res : []); })
      .catch(() => { if (active) setSessions([]); });
    return () => { active = false; };
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    // Names for the submission rows. If staff records cannot be read, a short reference is shown.
    Promise.resolve(staffService.list(tenantId))
      .then((page) => {
        if (active) setStaffNames(Object.fromEntries((page?.items ?? []).map((person) => [person.id, `${person.fullName} (${person.staffCode})`])));
      })
      .catch(() => undefined);
    return () => { active = false; };
  }, [tenantId]);
  const staffName = (id: string) => staffNames[id] ?? `Staff member …${id.slice(-6)}`;

  const sessionLabel = (id: string) => {
    const match = sessions.find((session) => session.academicSessionId === id);
    return match ? `${match.sessionLabel} (${match.academicYear})` : "—";
  };

  const weightedKpiScore = useMemo(() => {
    const totalWeight = kpis.reduce((sum, item) => sum + item.weight, 0);
    return totalWeight === 0 ? 0 : kpis.reduce((sum, item) => sum + item.score * item.weight, 0) / totalWeight;
  }, [kpis]);
  const totalWeight = kpis.reduce((sum, item) => sum + item.weight, 0);

  const mutate = async (action: () => Promise<unknown>, success: string, after?: () => Promise<void>) => {
    setSaving(true); setError(""); setFeedback("");
    try { await action(); setFeedback(success); if (after) await after(); }
    catch (e) { setError(getApiErrorMessage(e)); }
    finally { setSaving(false); }
  };

  const createCycle = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !institutionId) return;
    await mutate(() => api.post(`/api/tenants/${tenantId}/institutions/${institutionId}/appraisals/cycles`, {
      academicYearId: draft.academicYearId, name: draft.name, startDate: draft.startDate, endDate: draft.endDate,
    }), "Appraisal cycle created in Draft status.", async () => {
      setDraft({ academicYearId: "", name: "", startDate: "", endDate: "" }); await load();
    });
  };

  const setCycleStatus = async (cycleId: string, status: "OPEN" | "CLOSED") => {
    if (!tenantId) return;
    const opening = status === "OPEN";
    if (!(await confirm({
      title: opening ? "Open this appraisal cycle?" : "Close this appraisal cycle?",
      message: opening ? "Staff can then send their self-evaluation. An open cycle cannot go back to draft." : "No more self-evaluations can be sent. A closed cycle cannot be opened again.",
      confirmLabel: opening ? "Open cycle" : "Close cycle",
      confirmTone: opening ? "primary" : "danger",
    }))) return;
    await mutate(() => api.patch(`/api/tenants/${tenantId}/appraisals/cycles/${cycleId}/status`, { status }),
      `Cycle ${status.toLowerCase()}.`, load);
  };

  const submitSelfEvaluation = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selectedCycle) return;
    await mutate(() => api.post(`/api/tenants/${tenantId}/appraisals/cycles/${selectedCycle}/self-evaluation`, {
      score: Number(selfScore), commentsJson: JSON.stringify({ source: "staff-self-evaluation", provisionalKpiScore: weightedKpiScore, provisionalKpiWeights: kpis }),
    }), "Self-evaluation submitted.", loadSubmissions);
  };

  const submitPeerFeedback = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selectedSubmission) return;
    await mutate(() => api.post(`/api/tenants/${tenantId}/appraisals/submissions/${selectedSubmission}/peer-reviews`, { feedback: peerFeedback }),
      "Qualitative peer feedback submitted.", async () => { setPeerFeedback(""); await loadSubmissions(); });
  };

  const confirmScore = (kind: string, score: string) => {
    const row = submissions.find((item) => item.id === selectedSubmission);
    return confirm({
      title: `Save this ${kind} review?`,
      message: `${row ? staffName(row.staff_id) : "The chosen staff member"}, score ${score}.`,
      confirmLabel: "Save review",
      confirmTone: "primary",
    });
  };

  const submitHodScore = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selectedSubmission) return;
    if (!(await confirmScore("HOD", hodScore))) return;
    await mutate(() => api.post(`/api/tenants/${tenantId}/appraisals/submissions/${selectedSubmission}/hod-score`, {
      score: Number(hodScore), commentsJson: JSON.stringify({ reviewComments: hodComments, provisionalKpiScore: weightedKpiScore, provisionalKpiWeights: kpis }),
    }), "HOD score saved.", loadSubmissions);
  };

  const submitPrincipalReview = async (event: FormEvent) => {
    event.preventDefault();
    if (!tenantId || !selectedSubmission) return;
    if (!(await confirmScore("principal", principalScore))) return;
    await mutate(() => api.post(`/api/tenants/${tenantId}/appraisals/submissions/${selectedSubmission}/principal-review`, {
      score: Number(principalScore), commentsJson: JSON.stringify({ reviewComments: principalComments, provisionalKpiScore: weightedKpiScore, provisionalKpiWeights: kpis }),
      promotionReadiness,
    }), "Principal review saved.", loadSubmissions);
  };

  const updateKpi = (index: number, field: "score" | "weight" | "label", value: string) => {
    setKpis((current) => current.map((item, i) => i === index ? { ...item, [field]: field === "label" ? value : Number(value) } : item));
  };

  return (
    <div className="app-page">
      <PageHeader title="Staff Performance & Appraisals" description="Follow the yearly appraisal process. Complete your self-evaluation, give peer feedback and track each review through to completion." />
      {error && <Notice tone="danger">{error}</Notice>}
      {feedback && <Notice tone="success">{feedback}</Notice>}

      <Panel title="Appraisal cycles" description="Manage the annual appraisal window.">
        <DataTable
          headers={["Cycle", "Academic year", "Dates", "Status", ...(canManageCycle ? ["Actions"] : [])]}
          loading={loading}
          loadingLabel="Loading appraisal cycles"
          empty={cycles.length === 0}
          emptyMessage="No appraisal cycles are set up for this institution yet."
          ariaLabel="Appraisal cycles"
          pagination={false}
        >
          {cycles.map((cycle) => <tr key={cycle.id}>
            <td>{cycle.name}</td>
            <td>{sessionLabel(cycle.academic_year_id)}</td>
            <td>{formatDay(cycle.start_date)} – {formatDay(cycle.end_date)}</td>
            <td><StatusBadge status={cycle.status} /></td>
            {canManageCycle && <td>{cycle.status === "DRAFT" && <Button size="sm" busy={saving} onClick={() => void setCycleStatus(cycle.id, "OPEN")}>Open</Button>}
              {cycle.status === "OPEN" && <Button size="sm" variant="secondary" busy={saving} onClick={() => void setCycleStatus(cycle.id, "CLOSED")}>Close</Button>}</td>}
          </tr>)}
        </DataTable>
      </Panel>

      {canManageCycle && <Panel title="Create annual cycle">
        <Form onSubmit={(event) => void createCycle(event)} className="app-panel__body app-form-grid">
          <SelectField
            id="academicYearId"
            label="Academic year"
            value={draft.academicYearId}
            onChange={(event) => setDraft((v) => ({ ...v, academicYearId: event.target.value }))}
            required
          >
            <option value="">Select an academic year</option>
            {sessions.map((session) => (
              <option key={session.academicSessionId} value={session.academicSessionId}>
                {session.sessionLabel} ({session.academicYear})
              </option>
            ))}
          </SelectField>
          <TextField id="cycleName" label="Cycle name" value={draft.name} onChange={(event) => setDraft((v) => ({ ...v, name: event.target.value }))} required />
          <TextField id="cycleStartDate" label="Start date" type="date" value={draft.startDate} onChange={(event) => setDraft((v) => ({ ...v, startDate: event.target.value }))} required />
          <TextField id="cycleEndDate" label="End date" type="date" value={draft.endDate} onChange={(event) => setDraft((v) => ({ ...v, endDate: event.target.value }))} required />
          <Button type="submit" disabled={saving}>{saving ? "Saving…" : "Create cycle"}</Button>
        </Form>
      </Panel>}

      {(canSelf || canHod || canPrincipal) && <Panel title="KPI scorecard" description="Provisional, editable score dimensions. Replace KPI 1–4 with institution-approved measures when defined.">
        <div className="app-panel__body app-stack">
          {kpis.map((item, index) => <div className="appraisal-kpi" key={`kpi-${index}`}>
            <TextField id={`kpi-label-${index}`} label={`KPI ${index + 1} label`} value={item.label} onChange={(event) => updateKpi(index, "label", event.target.value)} />
            <label>Score: <strong>{item.score}</strong>/100
              <input aria-label={`${item.label} score`} type="range" min="0" max="100" step="1" value={item.score} onChange={(event) => updateKpi(index, "score", event.target.value)} />
            </label>
            <label>Weight: <strong>{item.weight}%</strong>
              <input aria-label={`${item.label} weight`} type="range" min="0" max="100" step="1" value={item.weight} onChange={(event) => updateKpi(index, "weight", event.target.value)} />
            </label>
          </div>)}
        </div>
        <p><strong>Provisional weighted KPI score:</strong> {weightedKpiScore.toFixed(2)} / 100 · <strong>Weight total:</strong> {totalWeight}%</p>
        <Notice tone="warning">KPI labels and weights are placeholders, not an approved institutional framework. The score is normalized against the entered weight total and is stored as review context; it does not replace the provisional 20/50/30 final-rating formula.</Notice>
      </Panel>}

      <Panel title="Appraisal submissions" description={canSelf ? "Choose a cycle to see its submissions and send your self-evaluation." : "Choose a cycle to see its submissions."}>
        <Form onSubmit={(event) => void submitSelfEvaluation(event)} className="app-panel__body app-form-grid">
          <SelectField id="selfCycle" label="Open cycle" value={selectedCycle} onChange={(event) => setSelectedCycle(event.target.value)} required>
            <option value="">Select a cycle</option>{cycles.filter((cycle) => cycle.status === "OPEN").map((cycle) => <option key={cycle.id} value={cycle.id}>{cycle.name}</option>)}
          </SelectField>
          {canSelf && <><TextField id="selfScore" label="Self score (0–100)" type="number" min="0" max="100" value={selfScore} onChange={(event) => setSelfScore(event.target.value)} required />
          <Button type="submit" disabled={saving || !selectedCycle}>{saving ? "Submitting…" : "Submit self-evaluation"}</Button></>}
        </Form>
        <div className="app-panel__body app-stack">
        <SelectField id="submissionPick" label="Submission" value={selectedSubmission} onChange={(event) => setSelectedSubmission(event.target.value)}>
          <option value="">Select a submission</option>{submissions.map((item) => <option key={item.id} value={item.id}>{staffName(item.staff_id)} · {humanizeStatus(item.status)}</option>)}
        </SelectField>
        {submissions.length === 0 ? <EmptyState title="No submissions yet" description="Pick an open cycle above. Submissions appear here once staff send their self-evaluation." /> : (
          <DataTable headers={["Staff", "Self", "HOD", "Principal", "Final", "Status"]} ariaLabel="Appraisal submissions" pagination={false}>
            {submissions.map((item) => <tr key={item.id}><td>{staffName(item.staff_id)}</td><td>{item.self_score ?? "—"}</td><td>{item.hod_score ?? "—"}</td><td>{item.principal_score ?? "—"}</td><td>{item.final_rating ?? "—"}</td><td><StatusBadge status={item.status} /></td></tr>)}
          </DataTable>
        )}
        </div>
      </Panel>

      {canPeer && <Panel title="Peer feedback">
        <Form onSubmit={(event) => void submitPeerFeedback(event)} className="app-panel__body app-stack">
          <TextAreaField id="peerFeedback" label="Qualitative peer feedback" value={peerFeedback} onChange={(event) => setPeerFeedback(event.target.value)} rows={4} required />
          <Button type="submit" disabled={saving || !selectedSubmission || !peerFeedback.trim()}>Submit peer feedback</Button>
        </Form>
        <p className="app-panel__body">Peer feedback is qualitative and does not change the numeric final rating.</p>
      </Panel>}

      {canHod && <Panel title="HOD KPI review">
        <Form onSubmit={(event) => void submitHodScore(event)} className="app-panel__body app-stack">
          <TextField id="hodScore" label="HOD score (0–100)" type="number" min="0" max="100" value={hodScore} onChange={(event) => setHodScore(event.target.value)} required />
          <TextAreaField id="hodComments" label="Qualitative HOD review" value={hodComments} onChange={(event) => setHodComments(event.target.value)} rows={3} />
          <Button type="submit" disabled={saving || !selectedSubmission}>Save HOD review</Button>
        </Form>
      </Panel>}

      {canPrincipal && <Panel title="Principal review and promotion readiness">
        <Form onSubmit={(event) => void submitPrincipalReview(event)} className="app-panel__body app-stack">
          <TextField id="principalScore" label="Principal score (0–100)" type="number" min="0" max="100" value={principalScore} onChange={(event) => setPrincipalScore(event.target.value)} required />
          <SelectField id="promotionReadiness" label="Promotion readiness" value={promotionReadiness} onChange={(event) => setPromotionReadiness(event.target.value)}>
            <option value="NOT_ASSESSED">Not assessed</option><option value="READY_FOR_REVIEW">Ready for review</option><option value="NOT_READY">Not ready</option>
          </SelectField>
          <TextAreaField id="principalComments" label="Principal qualitative review" value={principalComments} onChange={(event) => setPrincipalComments(event.target.value)} rows={3} />
          <Button type="submit" disabled={saving || !selectedSubmission}>Save principal review</Button>
        </Form>
        <Notice tone="warning">Promotion readiness is an explicit reviewer judgement. No numeric promotion threshold is implemented because none has been approved.</Notice>
      </Panel>}

      <Panel title="Appraisal report">
        <div className="app-panel__body app-stack">
          <p>Print this page, or save it as a PDF from the print window.</p>
          <div><Button variant="secondary" onClick={() => window.print()}>Export / Print to PDF</Button></div>
        </div>
      </Panel>
      <p className="app-hint">Provisional final-rating formula: 20% self-evaluation + 50% HOD + 30% principal. This is a documented placeholder pending business-rule approval.</p>
      {confirmDialog}
    </div>
  );
}
