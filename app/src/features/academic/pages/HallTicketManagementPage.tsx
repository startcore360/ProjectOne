import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  DataTable,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
  humanizeStatus,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";

import { getApiErrorMessage } from "../../../lib/apiErrors";
import { formatDay } from "../../../utils/dateUtils";
type Cycle = {
  exam_cycle_id: string;
  cycle_name: string;
  cycle_type: string;
  start_date: string;
  end_date: string;
  status: string;
};
type Ticket = {
  hall_ticket_id: string;
  ticket_number: string;
  is_eligible: boolean;
  ineligible_reason: string;
  ineligible_reason_label: string;
  issued_at: string | null;
  full_name: string;
  student_code: string;
  admission_id: string;
};

export default function HallTicketManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const { confirm, dialog } = useConfirm();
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
    if (!tenantId || !institutionId) {
      setCycles([]);
      setCycleId("");
      setTickets([]);
      return;
    }
    let active = true;
    setLoading(true);
    setError("");
    Promise.all([
      api.get<Cycle[]>(`/api/tenants/${tenantId}/academic/exams/cycles`, {
        params: { institutionId },
      }),
      api.get(`/api/tenants/${tenantId}/academic/exams/hall-ticket-checks`, {
        params: { institutionId },
      }),
    ])
      .then(([cycleResponse, policyResponse]) => {
        if (!active) return;
        setCycles(cycleResponse.data ?? []);
        setAttendanceEnabled(String(policyResponse.data.attendance_check_enabled));
        setFeesEnabled(String(policyResponse.data.fee_check_enabled));
      })
      .catch((cause) => {
        if (active) setError(getApiErrorMessage(cause));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  async function loadTickets(selectedCycle = cycleId) {
    if (!tenantId || !selectedCycle) return;
    setLoading(true);
    setError("");
    try {
      const response = await api.get<Ticket[]>(
        `/api/tenants/${tenantId}/academic/exams/cycles/${selectedCycle}/hall-tickets`,
      );
      setTickets(response.data ?? []);
      setSelectedTicketId("");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function savePolicy() {
    if (!tenantId || !institutionId) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.put(`/api/tenants/${tenantId}/academic/exams/hall-ticket-checks`, {
        institutionId,
        attendanceCheckEnabled: attendanceEnabled === "true",
        feeCheckEnabled: feesEnabled === "true",
      });
      setMessage(
        "Hall-ticket checks saved. Generate hall tickets again to apply these settings to new and withheld tickets.",
      );
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function generate() {
    if (!tenantId || !cycleId) return;
    const ok = await confirm({
      title: "Generate hall tickets?",
      message:
        "A ticket is created for every active student who does not have one. Withheld tickets are checked again and released if the student now passes. Students who fail the checks stay withheld.",
      confirmLabel: "Generate tickets",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      const response = await api.post(
        `/api/tenants/${tenantId}/academic/exams/cycles/${cycleId}/hall-tickets/generate`,
      );
      const { issued, withheld, released = 0, stillWithheld = 0 } = response.data;
      setMessage(
        `Generation complete. New tickets: ${issued} issued, ${withheld} withheld. Earlier withheld tickets: ${released} released, ${stillWithheld} still withheld.`,
      );
      await loadTickets();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function override() {
    if (!tenantId || !selectedTicketId || !reason.trim()) return;
    const student = tickets.find((ticket) => ticket.hall_ticket_id === selectedTicketId)?.full_name ?? "this student";
    const ok = await confirm({
      title: "Release this hall ticket?",
      message: `${student} failed a check. The ticket is released anyway and your reason is recorded.`,
      confirmLabel: "Release ticket",
      confirmTone: "primary",
    });
    if (!ok) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await api.post(
        `/api/tenants/${tenantId}/academic/exams/hall-tickets/${selectedTicketId}/override`,
        { reason: reason.trim() },
      );
      setReason("");
      setSelectedTicketId("");
      setMessage(
        "The withheld hall ticket has been released and the reason recorded in the override audit.",
      );
      await loadTickets();
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  const withheld = tickets.filter((ticket) => !ticket.is_eligible);
  return (
    <div className="app-page">
      <PageHeader
        title="Hall tickets"
        description="Generate hall tickets for an exam cycle, review eligibility and release an individual withheld ticket only with an authorized role and a recorded reason."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="info">{message}</Notice>}
      <Panel
        title="Institution and eligibility checks"
        description="Both checks are on unless you turn them off. If attendance or fee details are missing, the ticket is withheld."
      >
        <div className="app-panel__body app-stack">
          <div className="app-form-grid">
            <SelectField
              autoSingle
              id="hall-ticket-institution"
              label="School or college"
              required
              value={institutionId}
              onChange={(event) => {
                setInstitutionId(event.target.value);
                setCycleId("");
                setTickets([]);
              }}
            >
              <option value="">Choose an institution</option>
              {institutions.map((item) => (
                <option key={item.institutionId} value={item.institutionId}>
                  {item.institutionName}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="hall-ticket-attendance-check"
              label="Attendance check"
              value={attendanceEnabled}
              onChange={(event) => setAttendanceEnabled(event.target.value)}
            >
              <option value="true">Enabled</option>
              <option value="false">Disabled</option>
            </SelectField>
            <SelectField
              id="hall-ticket-fee-check"
              label="Fee-balance check"
              value={feesEnabled}
              onChange={(event) => setFeesEnabled(event.target.value)}
            >
              <option value="true">Enabled</option>
              <option value="false">Disabled</option>
            </SelectField>
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              variant="secondary"
              disabled={!institutionId || busy}
              busy={busy}
              onClick={() => void savePolicy()}
            >
              Save check settings
            </Button>
          </div>
        </div>
      </Panel>
      <Panel
        title="Generate for an exam cycle"
        description="Choose a cycle to generate a ticket for each active student enrolled in its academic session and semester. Generate again after fees or attendance are cleared: withheld tickets that now pass are released."
      >
        <div className="app-panel__body app-stack">
          <div className="app-form-grid">
            <SelectField
              id="hall-ticket-cycle"
              label="Exam cycle"
              value={cycleId}
              onChange={(event) => {
                setCycleId(event.target.value);
                setTickets([]);
              }}
            >
              <option value="">Choose an exam cycle</option>
              {cycles.map((cycle) => (
                <option key={cycle.exam_cycle_id} value={cycle.exam_cycle_id}>
                  {cycle.cycle_name} · {humanizeStatus(cycle.cycle_type)} ·{" "}
                  {formatDay(cycle.start_date)}
                </option>
              ))}
            </SelectField>
          </div>
          <div className="app-inline-actions">
            <Button
              type="button"
              disabled={!cycleId || busy || loading}
              busy={busy}
              onClick={() => void generate()}
            >
              Generate hall tickets
            </Button>
            <Button
              type="button"
              variant="secondary"
              disabled={!cycleId || loading}
              busy={loading}
              onClick={() => void loadTickets()}
            >
              Refresh tickets
            </Button>
          </div>
        </div>
      </Panel>
      <Panel
        title="Ticket register"
        description="Every ticket in the chosen exam cycle, and why it is withheld."
      >
        <DataTable
          headers={["Student", "Admission number", "Ticket", "Eligibility", "Reason"]}
          loading={loading}
          loadingLabel="Loading hall tickets"
          empty={tickets.length === 0}
          emptyMessage="No hall tickets loaded. Choose an exam cycle and generate or refresh its tickets."
        >
          {tickets.map((ticket) => (
            <tr key={ticket.hall_ticket_id}>
              <td>{ticket.full_name}</td>
              <td>{ticket.admission_id || ticket.student_code}</td>
              <td>{ticket.ticket_number}</td>
              <td>
                <StatusBadge status={ticket.is_eligible ? "Issued" : "Withheld"} />
              </td>
              <td>{ticket.ineligible_reason_label}</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
      <Panel
        title="Release a withheld ticket"
        description="For a student who still fails a check, only the Principal or another authorized role can release the ticket, and a reason is mandatory. If the cause is cleared, generate hall tickets again instead."
      >
        {withheld.length === 0 ? (
          <EmptyState
            title="No withheld tickets"
            description="There are no withheld tickets in the currently loaded cycle."
          />
        ) : (
          <div className="app-panel__body app-stack">
            <SelectField
              id="hall-ticket-override-student"
              label="Student"
              value={selectedTicketId}
              onChange={(event) => setSelectedTicketId(event.target.value)}
            >
              <option value="">Choose a withheld student</option>
              {withheld.map((ticket) => (
                <option key={ticket.hall_ticket_id} value={ticket.hall_ticket_id}>
                  {ticket.full_name} · {ticket.ineligible_reason_label}
                </option>
              ))}
            </SelectField>
            <TextField
              id="hall-ticket-override-reason"
              label="Reason for release"
              required
              value={reason}
              onChange={(event) => setReason(event.target.value)}
            />
            <div className="app-inline-actions">
              <Button
                type="button"
                disabled={!selectedTicketId || !reason.trim() || busy}
                busy={busy}
                onClick={() => void override()}
              >
                Release ticket
              </Button>
            </div>
          </div>
        )}
      </Panel>
      {dialog}
    </div>
  );
}
