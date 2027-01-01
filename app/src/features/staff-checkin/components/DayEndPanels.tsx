import { useState, type FormEvent } from "react";
import { Button, Form, Notice, Panel, TextAreaField, TextField } from "../../../design-system/components";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { formatDay, getLocalDateString } from "../../../utils/dateUtils";

type Props = {
  tenantId: string;
  /** From the consent notice or a past check-in; a correction cannot be sent without it. */
  institutionId: string;
  /** True while today's check-in has not been approved yet. */
  waitingForApproval: boolean;
};

/** Check-out and attendance correction, on the same page as check-in. */
export function DayEndPanels({ tenantId, institutionId, waitingForApproval }: Props) {
  const [busy, setBusy] = useState<"out" | "correction" | "">("");
  const [outDone, setOutDone] = useState("");
  const [outError, setOutError] = useState("");
  const [date, setDate] = useState(getLocalDateString);
  const [timeIn, setTimeIn] = useState("");
  const [timeOut, setTimeOut] = useState("");
  const [reason, setReason] = useState("");
  const [sent, setSent] = useState("");
  const [sendError, setSendError] = useState("");

  const checkOut = async () => {
    if (busy) return;
    setBusy("out");
    setOutDone("");
    setOutError("");
    try {
      const response = await api.post<{ workedMinutes: number; status: string }>(`/api/tenants/${tenantId}/me/attendance-checkouts`);
      setOutDone(`Check-out recorded. Worked time: ${response.data.workedMinutes} minutes.`);
    } catch (error) {
      setOutError(getApiErrorMessage(error));
    } finally {
      setBusy("");
    }
  };

  const blocker = !timeIn ? "Enter the correct check-in time." : reason.trim().length < 10 ? "Write a reason of at least 10 characters." : "";

  const requestCorrection = async (event: FormEvent) => {
    event.preventDefault();
    if (busy || blocker) return;
    setBusy("correction");
    setSent("");
    setSendError("");
    try {
      await api.post(`/api/tenants/${tenantId}/me/attendance-corrections`, {
        institutionId,
        attendanceDate: date,
        checkInAt: new Date(`${date}T${timeIn}`).toISOString(),
        checkOutAt: timeOut ? new Date(`${date}T${timeOut}`).toISOString() : null,
        reason: reason.trim(),
      });
      setSent(`Your correction for ${formatDay(date)} was sent for approval.`);
      setTimeIn("");
      setTimeOut("");
      setReason("");
    } catch (error) {
      setSendError(getApiErrorMessage(error));
    } finally {
      setBusy("");
    }
  };

  return (
    <>
      <Panel title="Check out" description="Check out once, at the end of your day.">
        <div className="app-panel__body app-stack">
          {waitingForApproval && (
            <Notice tone="info" inline>Your check-in is still waiting for approval. Check-out opens after it is approved.</Notice>
          )}
          {outError && <Notice tone="danger" inline>{outError}</Notice>}
          {outDone && <Notice tone="success" inline>{outDone}</Notice>}
          <div className="checkin-actions">
            <Button variant="secondary" busy={busy === "out"} disabled={Boolean(busy)} onClick={() => void checkOut()}>Check out</Button>
          </div>
        </div>
      </Panel>
      <Panel title="Request an attendance correction" description="Use this if a check-in or check-out is missing or wrong. It goes to your approver.">
        <Form className="app-panel__body app-stack" noValidate onSubmit={(event) => void requestCorrection(event)}>
          <div className="app-form-grid">
            <TextField id="correction-date" label="Attendance date" type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
            <TextField id="correction-in" label="Correct check-in time" type="time" required value={timeIn} onChange={(e) => setTimeIn(e.target.value)} />
            <TextField id="correction-out" label="Correct check-out time" type="time" value={timeOut} onChange={(e) => setTimeOut(e.target.value)} />
          </div>
          <TextAreaField id="correction-reason" label="Reason for correction" rows={3} required value={reason} onChange={(e) => setReason(e.target.value)} />
          {sendError && <Notice tone="danger" inline>{sendError}</Notice>}
          {sent && <Notice tone="success" inline>{sent}</Notice>}
          <div className="checkin-actions">
            <Button type="submit" busy={busy === "correction"} disabled={Boolean(busy) || Boolean(blocker)}>Send correction</Button>
            {blocker && <span className="eds-field__hint">{blocker}</span>}
          </div>
        </Form>
      </Panel>
    </>
  );
}
