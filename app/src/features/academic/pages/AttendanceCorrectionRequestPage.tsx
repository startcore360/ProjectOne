import { useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Button, EmptyState, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { institutionService, type InstitutionItem, type SectionItem } from "../../institution-admin/api/institutionService";

type RegisterRow = {
  attendance_session_id: string;
  attendance_entry_id: string | null;
  enrollment_id: string | null;
  full_name: string | null;
  student_code: string | null;
  attendance_status: string | null;
  submitted_at: string | null;
  session_kind: string;
};

function attendanceStatusLabel(status: string) {
  return ({ PRESENT: "Present", ABSENT: "Absent", ON_APPROVED_LEAVE: "On approved leave", NOT_HELD: "Not held" } as Record<string,string>)[status] ?? "Not recorded";
}

export default function AttendanceCorrectionRequestPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [rows, setRows] = useState<RegisterRow[]>([]);
  const [entryKey, setEntryKey] = useState("");
  const [newStatus, setNewStatus] = useState("PRESENT");
  const [reason, setReason] = useState("");
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    institutionService.listInstitutions(tenantId)
      .then((result) => { if (active) setInstitutions(result?.items ?? []); })
      .catch(() => { if (active) setError("Your institutions could not be loaded. Refresh, or contact your institution administrator."); });
    return () => { active = false; };
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId || !institutionId) { setSections([]); setSectionId(""); return; }
    let active = true;
    institutionService.listSections(tenantId, institutionId)
      .then((result) => { if (active) setSections(result ?? []); })
      .catch(() => { if (active) setError("Classes or sections could not be loaded. Contact your institution administrator."); });
    return () => { active = false; };
  }, [tenantId, institutionId]);

  useEffect(() => {
    if (!tenantId || !institutionId || !sectionId || !date) { setRows([]); return; }
    let active = true;
    setLoading(true); setError(""); setNotice("");
    api.get<RegisterRow[]>(`/api/tenants/${tenantId}/academic/attendance/register`, { params: { institutionId, sectionId, date } })
      .then((response) => { if (active) setRows(response.data ?? []); })
      .catch((cause) => { if (active) setError(cause instanceof Error ? cause.message : "Submitted attendance could not be loaded. Check your access or contact the school/college office."); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, institutionId, sectionId, date]);

  const submittedEntries = useMemo(() => rows.filter((row) => row.attendance_entry_id && row.submitted_at), [rows]);
  const selected = submittedEntries.find((row) => row.attendance_entry_id === entryKey);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || !selected?.attendance_entry_id || !reason.trim()) return;
    setSaving(true); setError(""); setNotice("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/attendance/corrections`, {
        institutionId, attendanceSessionId: selected.attendance_session_id,
        attendanceEntryId: selected.attendance_entry_id, newStatus, reason: reason.trim(),
      });
      setNotice("Your correction request has been sent for independent approval. The submitted attendance remains unchanged until it is approved.");
      setReason(""); setEntryKey("");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "The correction request was not submitted. Contact your school or college administrator if the problem continues.");
    } finally { setSaving(false); }
  }

  return <main className="app-page">
    <PageHeader title="Request an attendance correction"
      description="Choose a submitted attendance entry, explain the correction, and send it to the designated approver. You cannot approve your own request." />
    {error && <Notice tone="danger">{error}</Notice>}
    {notice && <Notice tone="success">{notice}</Notice>}
    <Panel title="Find submitted attendance" description="Select your institution, class or section, and attendance date.">
      <div className="app-form-grid">
        <SelectField id="correction-institution" label="School or college" required value={institutionId} onChange={(event) => { setInstitutionId(event.target.value); setSectionId(""); }}>
          <option value="">Choose an institution</option>
          {institutions.map((item) => <option key={item.institutionId} value={item.institutionId}>{item.institutionName}</option>)}
        </SelectField>
        <SelectField id="correction-section" label="Class and section" required value={sectionId} onChange={(event) => setSectionId(event.target.value)} disabled={!institutionId}>
          <option value="">Choose a class or section</option>
          {sections.map((item) => <option key={item.sectionId} value={item.sectionId}>{item.sectionName}</option>)}
        </SelectField>
        <TextField id="correction-date" label="Attendance date" type="date" required value={date} onChange={(event) => setDate(event.target.value)} />
      </div>
    </Panel>
    <Panel title="Correction details" description="The request is routed to the existing school or college approval inbox.">
      {loading ? <p role="status">Loading submitted attendance…</p> : submittedEntries.length === 0 ? (
        <EmptyState title="No submitted entries found" description="Choose another date or class. Attendance can only be corrected after the register has been submitted." />
      ) : (
        <form className="app-form" onSubmit={submit}>
          <SelectField id="correction-entry" label="Student and submitted status" required value={entryKey} onChange={(event) => setEntryKey(event.target.value)}>
            <option value="">Choose a student</option>
            {submittedEntries.map((row) => <option key={row.attendance_entry_id ?? ""} value={row.attendance_entry_id ?? ""}>{row.full_name ?? "Student"} · {attendanceStatusLabel(row.attendance_status ?? "")}</option>)}
          </SelectField>
          <SelectField id="correction-status" label="Correct status" required value={newStatus} onChange={(event) => setNewStatus(event.target.value)}>
            <option value="PRESENT">Present</option><option value="ABSENT">Absent</option>
            <option value="ON_APPROVED_LEAVE">On approved leave</option><option value="NOT_HELD">Not held</option>
          </SelectField>
          <TextField id="correction-reason" label="Reason for correction" required value={reason} onChange={(event) => setReason(event.target.value)} />
          <div className="app-inline-actions"><Button type="submit" busy={saving} disabled={saving || !selected || !reason.trim()}>Send for approval</Button></div>
        </form>
      )}
    </Panel>
  </main>;
}
