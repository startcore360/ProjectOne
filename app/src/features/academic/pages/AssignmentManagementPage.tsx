import { useCallback, useEffect, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { useAppSelector } from "../../../store/hooks";

type Assignment = { assignment_id: string; title: string; max_marks: number; due_at: string; status: string; section_id: string };

export default function AssignmentManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [rows, setRows] = useState<Assignment[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const schoolTenant = useAppSelector((state) => state.auth.user?.tenantId);
  useEffect(() => {
    if (!schoolTenant) return;
    let active = true;
    institutionService.listInstitutions(schoolTenant).then((response) => { if (active) setInstitutions(response.items ?? []); }).catch(() => undefined);
    return () => { active = false; };
  }, [schoolTenant]);
  const [sectionId, setSectionId] = useState("");
  const [courseOfferingId, setCourseOfferingId] = useState("");
  const [title, setTitle] = useState("");
  const [maxMarks, setMaxMarks] = useState("100");
  const [dueAt, setDueAt] = useState("");
  const [allowLate, setAllowLate] = useState(false);
  const [penalty, setPenalty] = useState("0");
  const [feedback, setFeedback] = useState("");
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId) return;
    try {
      const response = await api.get<Assignment[]>(`/api/tenants/${tenantId}/academic/assignments`);
      setRows(response.data);
    } catch (error) {
      setFeedback(error instanceof Error ? error.message : "Unable to load assignments.");
    }
  }, [tenantId]);
  useEffect(() => { void load(); }, [load]);

  async function create(event: FormEvent) {
    event.preventDefault();
    if (!tenantId) return;
    setBusy(true); setFeedback("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/assignments`, {
        institutionId, sectionId, courseOfferingId, title, maxMarks: Number(maxMarks),
        dueAt: new Date(dueAt).toISOString(), allowLateSubmission: allowLate,
        latePenaltyPercentPerDay: Number(penalty), rubricJson: JSON.stringify([{ criterion: "Overall", weight: 100 }]),
      });
      setTitle(""); await load(); setFeedback("Assignment saved as draft. Publish it when ready.");
    } catch (error) {
      setFeedback(error instanceof Error ? error.message : "Unable to create assignment.");
    } finally { setBusy(false); }
  }

  return <main className="app-page">
    <header><h1>Assignments &amp; Homework</h1><p>Create assignments and homework for your classes, keep track of due dates, and review what students have submitted.</p></header>
    <form onSubmit={create} className="form-grid">
      <InstitutionPicker id="academic-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
      <label>Section ID<input required value={sectionId} onChange={(e) => setSectionId(e.target.value)} /></label>
      <label>Course offering ID<input required value={courseOfferingId} onChange={(e) => setCourseOfferingId(e.target.value)} /></label>
      <label>Assignment title<input required maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} /></label>
      <label>Maximum marks<input required type="number" min="0.01" step="0.01" value={maxMarks} onChange={(e) => setMaxMarks(e.target.value)} /></label>
      <label>Due date and time<input required type="datetime-local" value={dueAt} onChange={(e) => setDueAt(e.target.value)} /></label>
      <label><input type="checkbox" checked={allowLate} onChange={(e) => setAllowLate(e.target.checked)} /> Allow late submissions</label>
      <label>Late penalty (% of maximum marks per day)<input type="number" min="0" max="100" step="0.01" value={penalty} onChange={(e) => setPenalty(e.target.value)} /></label>
      <button type="submit" disabled={busy}>{busy ? "Saving…" : "Save assignment draft"}</button>
    </form>
    {feedback && <p role="status">{feedback}</p>}
    <h2>Published assignments</h2>
    <table><thead><tr><th>Title</th><th>Section</th><th>Maximum</th><th>Due</th><th>Status</th><th>Actions</th></tr></thead>
      <tbody>{rows.map((row) => <tr key={row.assignment_id}><td>{row.title}</td><td>{row.section_id}</td><td>{row.max_marks}</td><td>{new Date(row.due_at).toLocaleString()}</td><td>{row.status}</td><td>{row.status === "DRAFT" && <button type="button" onClick={async () => { if (!tenantId) return; try { await api.post(`/api/tenants/${tenantId}/academic/assignments/${row.assignment_id}/publication`); await load(); setFeedback("Assignment published."); } catch (error) { setFeedback(error instanceof Error ? error.message : "Unable to publish assignment."); } }}>Publish</button>}{row.status === "PUBLISHED" && <button type="button" onClick={async () => { if (!tenantId) return; try { await api.post(`/api/tenants/${tenantId}/academic/assignments/${row.assignment_id}/closure`); await load(); setFeedback("Assignment closed; submissions are no longer accepted."); } catch (error) { setFeedback(error instanceof Error ? error.message : "Unable to close assignment."); } }}>Close</button>}</td></tr>)}</tbody>
    </table>
  </main>;
}
