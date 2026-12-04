import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";

type Cycle = { exam_cycle_id: string; cycle_name: string; cycle_type: string; start_date: string; end_date: string; status: string };
type Ticket = { hall_ticket_id: string; ticket_number: string; is_eligible: boolean; ineligible_reason: string; ineligible_reason_label: string; issued_at: string | null; full_name: string; student_code: string; admission_id: string };

export default function HallTicketManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [cycles, setCycles] = useState<Cycle[]>([]);
  const [cycleId, setCycleId] = useState("");
  const [tickets, setTickets] = useState<Ticket[]>([]);
  const [attendanceEnabled, setAttendanceEnabled] = useState("true");
  const [feesEnabled, setFeesEnabled] = useState("true");
  const [selectedTicketId, setSelectedTicketId] = useState("");
  const [reason, setReason] = useState("");
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId)
      .then((result) => setInstitutions(result?.items ?? []))
      .catch(() => setError("Institutions could not be loaded. Contact your institution administrator."));
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId || !institutionId) { setCycles([]); setCycleId(""); setTickets([]); return; }
    let active = true;
    setLoading(true); setError("");
    Promise.all([
      api.get<Cycle[]>(`/api/tenants/${tenantId}/academic/exams/cycles`, { params: { institutionId } }),
      api.get(`/api/tenants/${tenantId}/academic/exams/hall-ticket-checks`, { params: { institutionId } }),
    ]).then(([cycleResponse, policyResponse]) => {
      if (!active) return;
      setCycles(cycleResponse.data ?? []);
      setAttendanceEnabled(String(policyResponse.data.attendance_check_enabled));
      setFeesEnabled(String(policyResponse.data.fee_check_enabled));
    }).catch((cause) => { if (active) setError(cause instanceof Error ? cause.message : "Exam cycles or hall-ticket checks could not be loaded. Check your access."); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, institutionId]);

  async function loadTickets(selectedCycle = cycleId) {
    if (!tenantId || !selectedCycle) return;
    setLoading(true); setError("");
    try {
      const response = await api.get<Ticket[]>(`/api/tenants/${tenantId}/academic/exams/cycles/${selectedCycle}/hall-tickets`);
      setTickets(response.data ?? []);
      setSelectedTicketId("");
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Hall tickets could not be loaded. Contact your examination office."); }
    finally { setLoading(false); }
  }

  async function savePolicy() {
    if (!tenantId || !institutionId) return;
    setBusy(true); setError(""); setMessage("");
    try {
      await api.put(`/api/tenants/${tenantId}/academic/exams/hall-ticket-checks`, {
        institutionId, attendanceCheckEnabled: attendanceEnabled === "true", feeCheckEnabled: feesEnabled === "true",
      });
      setMessage("Hall-ticket checks saved. New tickets will use these settings; withheld tickets remain withheld until an authorized override.");
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Hall-ticket checks were not saved. Contact your institution administrator."); }
    finally { setBusy(false); }
  }

  async function generate() {
    if (!tenantId || !cycleId) return;
    setBusy(true); setError(""); setMessage("");
    try {
      const response = await api.post(`/api/tenants/${tenantId}/academic/exams/cycles/${cycleId}/hall-tickets/generate`);
      setMessage(`Generation complete: ${response.data.issued} issued and ${response.data.withheld} withheld. Withheld tickets need an authorized decision.`);
      await loadTickets();
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Hall tickets could not be generated. Contact your examination office."); }
    finally { setBusy(false); }
  }

  async function override() {
    if (!tenantId || !selectedTicketId || !reason.trim()) return;
    setBusy(true); setError(""); setMessage("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/exams/hall-tickets/${selectedTicketId}/override`, { reason: reason.trim() });
      setReason(""); setSelectedTicketId("");
      setMessage("The withheld hall ticket has been released and the reason recorded in the override audit.");
      await loadTickets();
    } catch (cause) { setError(cause instanceof Error ? cause.message : "The hall ticket was not released. Check your authority and contact the Principal or examination office."); }
    finally { setBusy(false); }
  }

  const withheld = tickets.filter((ticket) => !ticket.is_eligible);
  return <main className="app-page">
    <PageHeader title="Hall tickets" description="Generate hall tickets for an exam cycle, review eligibility and release an individual withheld ticket only with an authorized role and a recorded reason." />
    {error && <Notice tone="danger">{error}</Notice>}
    {message && <Notice tone="info">{message}</Notice>}
    <Panel title="Institution and eligibility checks" description="Both checks default to enabled. Missing attendance or fee-balance data fails closed and withholds the ticket.">
      <div className="app-form-grid">
        <SelectField autoSingle id="hall-ticket-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setCycleId(""); setTickets([]); }}>
          <option value="">Choose an institution</option>
          {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
        </SelectField>
        <SelectField id="hall-ticket-attendance-check" label="Attendance check" value={attendanceEnabled} onChange={(event) => setAttendanceEnabled(event.target.value)}>
          <option value="true">Enabled</option><option value="false">Disabled</option>
        </SelectField>
        <SelectField id="hall-ticket-fee-check" label="Fee-balance check" value={feesEnabled} onChange={(event) => setFeesEnabled(event.target.value)}>
          <option value="true">Enabled</option><option value="false">Disabled</option>
        </SelectField>
      </div>
      <Button type="button" variant="secondary" disabled={!institutionId || busy} busy={busy} onClick={() => void savePolicy()}>Save check settings</Button>
    </Panel>
    <Panel title="Generate for an exam cycle" description="Choose a cycle to generate a ticket for each active student enrolled in its academic session and semester.">
      <div className="app-form-grid">
        <SelectField id="hall-ticket-cycle" label="Exam cycle" value={cycleId} onChange={(event) => { setCycleId(event.target.value); setTickets([]); }}>
          <option value="">Choose an exam cycle</option>
          {cycles.map((cycle) => <option key={cycle.exam_cycle_id} value={cycle.exam_cycle_id}>{cycle.cycle_name} · {cycle.cycle_type} · {cycle.start_date}</option>)}
        </SelectField>
      </div>
      <div className="app-inline-actions">
        <Button type="button" disabled={!cycleId || busy || loading} busy={busy} onClick={() => void generate()}>Generate hall tickets</Button>
        <Button type="button" variant="secondary" disabled={!cycleId || loading} busy={loading} onClick={() => void loadTickets()}>Refresh tickets</Button>
      </div>
    </Panel>
    <Panel title="Ticket register" description="Student names and eligibility reasons are shown; internal record IDs are not displayed.">
      {loading ? <p role="status">Loading hall tickets…</p> : tickets.length === 0 ? <EmptyState title="No hall tickets loaded" description="Choose an exam cycle and generate or refresh its tickets." /> :
        <div className="attendance-oversight__table-wrap"><table className="eds-table">
          <thead><tr><th>Student</th><th>Admission number</th><th>Ticket</th><th>Eligibility</th><th>Reason</th></tr></thead>
          <tbody>{tickets.map((ticket) => <tr key={ticket.hall_ticket_id}><td>{ticket.full_name}</td><td>{ticket.admission_id || ticket.student_code}</td><td>{ticket.ticket_number}</td><td>{ticket.is_eligible ? "Issued" : "Withheld"}</td><td>{ticket.ineligible_reason_label}</td></tr>)}</tbody>
        </table></div>}
    </Panel>
    <Panel title="Release a withheld ticket" description="Only the Principal or other role with HALL_TICKET_OVERRIDE can release a withheld ticket. A reason is mandatory.">
      {withheld.length === 0 ? <EmptyState title="No withheld tickets" description="There are no withheld tickets in the currently loaded cycle." /> : <>
        <SelectField id="hall-ticket-override-student" label="Student" value={selectedTicketId} onChange={(event) => setSelectedTicketId(event.target.value)}>
          <option value="">Choose a withheld student</option>
          {withheld.map((ticket) => <option key={ticket.hall_ticket_id} value={ticket.hall_ticket_id}>{ticket.full_name} · {ticket.ineligible_reason_label}</option>)}
        </SelectField>
        <TextField id="hall-ticket-override-reason" label="Reason for release" required value={reason} onChange={(event) => setReason(event.target.value)} />
        <Button type="button" disabled={!selectedTicketId || !reason.trim() || busy} busy={busy} onClick={() => void override()}>Release ticket</Button>
      </>}
    </Panel>
  </main>;
}
