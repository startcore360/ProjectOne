import { useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Form,
  Button,
  EmptyState,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonCard,
  TextAreaField,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useInstitutions } from "../../../hooks";
import {
  institutionService,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";

import { getApiErrorMessage } from "../../../lib/apiErrors";
type SubjectGroup = {
  subject_group_id: string;
  group_name: string;
  program_name?: string | null;
  semester_label?: string | null;
};
type RegisterRow = {
  attendance_session_id: string;
  attendance_entry_id: string | null;
  enrollment_id: string | null;
  full_name: string | null;
  student_code: string | null;
  attendance_status: string | null;
  submitted_at: string | null;
  session_kind: string;
  session_label: string;
};

function attendanceStatusLabel(status: string) {
  return (
    (
      {
        PRESENT: "Present",
        ABSENT: "Absent",
        ON_APPROVED_LEAVE: "On approved leave",
        NOT_HELD: "Not held",
      } as Record<string, string>
    )[status] ?? "Not recorded"
  );
}

export default function AttendanceCorrectionRequestPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [groups, setGroups] = useState<SubjectGroup[]>([]);
  const [registerType, setRegisterType] = useState("SECTION");
  const [institutionId, setInstitutionId] = useState("");
  const [sectionId, setSectionId] = useState("");
  const [groupId, setGroupId] = useState("");
  const [date, setDate] = useState(() => {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  });
  const [rows, setRows] = useState<RegisterRow[]>([]);
  const [entryKey, setEntryKey] = useState("");
  const [newStatus, setNewStatus] = useState("PRESENT");
  const [reason, setReason] = useState("");
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  // FN-22: cancelling a whole session that should not have been held (wrong date, holiday).
  const [cancelSessionId, setCancelSessionId] = useState("");
  const [cancelReason, setCancelReason] = useState("");
  const { confirm, dialog } = useConfirm();

  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSections([]);
      setSectionId("");
      setGroups([]);
      setGroupId("");
      return;
    }
    let active = true;
    institutionService
      .listSections(tenantId, institutionId)
      .then((result) => {
        // UX-29: archived sections are not offered.
        if (active) setSections((result ?? []).filter((item) => item.status === "ACTIVE"));
      })
      .catch(() => {
        if (active)
          setError(
            "Classes or sections could not be loaded. Contact your institution administrator.",
          );
      });
    institutionService
      .listSchoolClasses(tenantId, institutionId)
      .then((result) => {
        if (active) setClasses(result ?? []);
      })
      .catch(() => {
        if (active) setClasses([]);
      });
    api
      .get<SubjectGroup[]>(`/api/tenants/${tenantId}/academic/attendance/subject-groups`, {
        params: { institutionId },
      })
      .then((response) => {
        if (active) setGroups(response.data ?? []);
      })
      .catch(() => {
        if (active) setGroups([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  useEffect(() => {
    const scopeId = registerType === "SECTION" ? sectionId : groupId;
    if (!tenantId || !institutionId || !scopeId || !date) {
      setRows([]);
      return;
    }
    let active = true;
    setLoading(true);
    setError("");
    setNotice("");
    const endpoint =
      registerType === "SECTION"
        ? `/api/tenants/${tenantId}/academic/attendance/register`
        : `/api/tenants/${tenantId}/academic/attendance/subject-groups/${groupId}/register`;
    api
      .get<RegisterRow[]>(endpoint, {
        params: { institutionId, ...(registerType === "SECTION" ? { sectionId } : {}), date },
      })
      .then((response) => {
        if (active) setRows(response.data ?? []);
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
  }, [tenantId, institutionId, sectionId, groupId, registerType, date]);

  const submittedEntries = useMemo(
    () => rows.filter((row) => row.attendance_entry_id && row.submitted_at),
    [rows],
  );
  const selected = submittedEntries.find((row) => row.attendance_entry_id === entryKey);
  // UX-29: "Grade 1 – A", not a bare "A" that looks the same for every class.
  const sectionLabel = (item: SectionItem) => {
    const className = classes.find((cls) => cls.classId === item.classId)?.className;
    return className ? `${className} – ${item.sectionName}` : item.sectionName;
  };
  const sessions = useMemo(() => {
    const seen = new Map<string, { id: string; label: string; students: number }>();
    for (const row of submittedEntries) {
      const current = seen.get(row.attendance_session_id);
      if (current) current.students += 1;
      else seen.set(row.attendance_session_id, { id: row.attendance_session_id, label: row.session_label || "Whole day", students: 1 });
    }
    return [...seen.values()];
  }, [submittedEntries]);
  const cancelTarget = sessions.length === 1 ? sessions[0] : sessions.find((item) => item.id === cancelSessionId);

  async function requestCancel() {
    if (!tenantId || !cancelTarget || !cancelReason.trim()) return;
    const ok = await confirm({
      title: "Ask to cancel this session?",
      message: `${cancelTarget.label} on ${date} for ${cancelTarget.students} student${cancelTarget.students === 1 ? "" : "s"} will be marked "Not held" once the approver agrees, and it will no longer count in attendance percentages. Until then nothing changes.`,
      confirmLabel: "Send for approval",
      confirmTone: "primary",
    });
    if (!ok) return;
    setSaving(true);
    setError("");
    setNotice("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/attendance/corrections/session-cancellations`, {
        institutionId,
        attendanceSessionId: cancelTarget.id,
        reason: cancelReason.trim(),
      });
      setNotice("Your request to cancel this session was sent for approval. The attendance stays as it is until it is approved.");
      setCancelReason("");
      setCancelSessionId("");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!tenantId || !selected?.attendance_entry_id || !reason.trim()) return;
    setSaving(true);
    setError("");
    setNotice("");
    try {
      await api.post(`/api/tenants/${tenantId}/academic/attendance/corrections`, {
        institutionId,
        attendanceSessionId: selected.attendance_session_id,
        attendanceEntryId: selected.attendance_entry_id,
        newStatus,
        reason: reason.trim(),
      });
      setNotice(
        "Your correction request has been sent for independent approval. The submitted attendance remains unchanged until it is approved.",
      );
      setReason("");
      setEntryKey("");
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Request an attendance correction"
        description="Choose a submitted attendance entry, explain the correction, and send it to the designated approver. You cannot approve your own request."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {notice && <Notice tone="success">{notice}</Notice>}
      <Panel
        title="Find submitted attendance"
        description="Select a school class/section or a college subject group and period date."
      >
        <div className="app-form-grid">
          <SelectField
            autoSingle
            id="correction-institution"
            label="School or college"
            required
            value={institutionId}
            onChange={(event) => {
              setInstitutionId(event.target.value);
              setSectionId("");
              setGroupId("");
              setRows([]);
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
            id="correction-register-type"
            label="Attendance register"
            value={registerType}
            onChange={(event) => {
              setRegisterType(event.target.value);
              setSectionId("");
              setGroupId("");
              setRows([]);
            }}
            disabled={!institutionId}
          >
            <option value="SECTION">School class or section</option>
            <option value="SUBJECT_GROUP" disabled={groups.length === 0}>
              College subject group / period
            </option>
          </SelectField>
          {registerType === "SECTION" ? (
            <SelectField
              id="correction-section"
              label="Class and section"
              required
              value={sectionId}
              onChange={(event) => setSectionId(event.target.value)}
              disabled={!institutionId}
            >
              <option value="">Choose a class or section</option>
              {sections.map((item) => (
                <option key={item.sectionId} value={item.sectionId}>
                  {sectionLabel(item)}
                </option>
              ))}
            </SelectField>
          ) : (
            <SelectField
              id="correction-subject-group"
              label="Program, semester and subject group"
              required
              value={groupId}
              onChange={(event) => setGroupId(event.target.value)}
              disabled={!institutionId}
            >
              <option value="">Choose a subject group</option>
              {groups.map((item) => (
                <option key={item.subject_group_id} value={item.subject_group_id}>
                  {[item.program_name, item.semester_label, item.group_name]
                    .filter(Boolean)
                    .join(" · ")}
                </option>
              ))}
            </SelectField>
          )}
          <TextField
            id="correction-date"
            label="Attendance date"
            type="date"
            required
            value={date}
            onChange={(event) => setDate(event.target.value)}
          />
        </div>
      </Panel>
      <Panel
        title="Correction details"
        description="The request is routed to the existing school or college approval inbox."
      >
        {loading ? (
          <SkeletonCard />
        ) : submittedEntries.length === 0 ? (
          <EmptyState
            title="No submitted entries found"
            description="Choose another date or class. Attendance can only be corrected after the register has been submitted."
          />
        ) : (
          <Form className="app-form" onSubmit={submit}>
            <SelectField
              id="correction-entry"
              label="Student and submitted status"
              required
              value={entryKey}
              onChange={(event) => setEntryKey(event.target.value)}
            >
              <option value="">Choose a student</option>
              {submittedEntries.map((row) => (
                <option key={row.attendance_entry_id ?? ""} value={row.attendance_entry_id ?? ""}>
                  {[row.session_label, row.full_name ?? "Student", attendanceStatusLabel(row.attendance_status ?? "")]
                    .filter(Boolean)
                    .join(" · ")}
                </option>
              ))}
            </SelectField>
            <SelectField
              id="correction-status"
              label="Correct status"
              required
              value={newStatus}
              onChange={(event) => setNewStatus(event.target.value)}
            >
              <option value="PRESENT">Present</option>
              <option value="ABSENT">Absent</option>
              <option value="ON_APPROVED_LEAVE">On approved leave</option>
            </SelectField>
            <TextAreaField
              id="correction-reason"
              label="Reason for correction"
              required
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              rows={3}
            />
            <div className="app-inline-actions">
              <Button type="submit" busy={saving} disabled={saving || !selected || !reason.trim()}>
                Send for approval
              </Button>
            </div>
          </Form>
        )}
      </Panel>
      {submittedEntries.length > 0 && !loading && (
        <Panel
          title="Cancel the whole session"
          description="Use this when the session should never have counted, for example a holiday or a wrong date. Every student's entry becomes Not held after approval."
        >
          <Form className="app-form" onSubmit={(event) => { event.preventDefault(); void requestCancel(); }}>
            {sessions.length > 1 && (
              <SelectField
                id="cancel-session"
                label="Session to cancel"
                required
                value={cancelSessionId}
                onChange={(event) => setCancelSessionId(event.target.value)}
              >
                <option value="">Choose a session</option>
                {sessions.map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.label} · {item.students} student{item.students === 1 ? "" : "s"}
                  </option>
                ))}
              </SelectField>
            )}
            <TextAreaField
              id="cancel-reason"
              label="Why should this session not count?"
              required
              rows={2}
              value={cancelReason}
              onChange={(event) => setCancelReason(event.target.value)}
            />
            <div className="app-inline-actions">
              <Button type="submit" variant="secondary" busy={saving} disabled={saving || !cancelTarget || !cancelReason.trim()}>
                Cancel this session
              </Button>
            </div>
          </Form>
        </Panel>
      )}
      {dialog}
    </div>
  );
}
