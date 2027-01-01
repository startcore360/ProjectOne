import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  Badge,
  Button,
  DataTable,
  DateField,
  MetricCard,
  Notice,
  PageHeader,
  Panel,
  SelectField,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import {
  institutionService,
  type SchoolClassItem,
  type SectionItem,
} from "../../institution-admin/api/institutionService";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";

import { getApiErrorMessage } from "../../../lib/apiErrors";
type AttendanceRow = {
  attendance_session_id: string;
  session_kind: string;
  attendance_date: string;
  held_status: "HELD" | "NOT_HELD";
  submitted_at?: string | null;
  enrollment_id: string | null;
  student_code: string | null;
  full_name: string | null;
  attendance_status: "PRESENT" | "ABSENT" | "ON_APPROVED_LEAVE" | "NOT_HELD" | null;
};

const todayLocal = () => {
  const now = new Date();
  return [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, "0"),
    String(now.getDate()).padStart(2, "0"),
  ].join("-");
};

const sessionKindLabel: Record<string, string> = {
  PERIOD: "Period",
  DAILY: "Full day",
  SCHOOL_FIRST_HALF: "First half",
  SCHOOL_SECOND_HALF: "Second half",
};

const statusLabel: Record<string, string> = {
  PRESENT: "Present",
  ABSENT: "Absent",
  ON_APPROVED_LEAVE: "On approved leave",
  NOT_HELD: "Not held",
};

export default function AttendanceOversightPage() {
  const tenantId = useAppSelector((s) => s.auth?.user?.tenantId);
  const activeInstitutionId = useActiveInstitutionId();
  const { institutions } = useInstitutions(tenantId);
  const [sections, setSections] = useState<SectionItem[]>([]);
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [institutionId, setInstitutionId] = useState(activeInstitutionId);
  const [sectionId, setSectionId] = useState("");
  const [date, setDate] = useState(todayLocal());
  const [rows, setRows] = useState<AttendanceRow[]>([]);
  const [selectedSessionId, setSelectedSessionId] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!institutionId && institutions[0]) setInstitutionId(institutions[0].institutionId);
  }, [institutions, institutionId]);

  useEffect(() => {
    if (!tenantId || !institutionId) {
      setSections([]);
      return;
    }
    void institutionService
      .listSections(tenantId, institutionId)
      .then((items) =>
        setSections(Array.isArray(items) ? items.filter((item) => item?.sectionId) : []),
      )
      .catch(() => setSections([]));
    void Promise.resolve(institutionService.listSchoolClasses?.(tenantId, institutionId))
      .then((items) => setClasses(Array.isArray(items) ? items : []))
      .catch(() => setClasses([]));
  }, [tenantId, institutionId]);

  const loadReview = useCallback(async () => {
    if (!tenantId || !institutionId || !sectionId) return;
    setLoading(true);
    setError("");
    try {
      const response = await api.get<AttendanceRow[]>(
        `/api/tenants/${tenantId}/academic/attendance/register`,
        { params: { institutionId, sectionId, date } },
      );
      const result = Array.isArray(response.data) ? response.data : [];
      setRows(result);
      const sessionIds = Array.from(
        new Set(result.map((row) => row.attendance_session_id).filter(Boolean)),
      );
      setSelectedSessionId((current) =>
        sessionIds.includes(current) ? current : (sessionIds[0] ?? ""),
      );
    } catch (cause) {
      setRows([]);
      setSelectedSessionId("");
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId, sectionId, date]);

  useEffect(() => {
    if (sectionId) void loadReview();
    else {
      setRows([]);
      setSelectedSessionId("");
    }
  }, [sectionId, loadReview]);

  const sessions = useMemo(() => {
    const unique = new Map<string, AttendanceRow>();
    rows.forEach((row) => {
      if (row.attendance_session_id && !unique.has(row.attendance_session_id))
        unique.set(row.attendance_session_id, row);
    });
    return Array.from(unique.values());
  }, [rows]);

  const selectedRows = useMemo(
    () =>
      rows.filter((row) => row.attendance_session_id === selectedSessionId && row.enrollment_id),
    [rows, selectedSessionId],
  );
  const counts = useMemo(
    () => ({
      present: selectedRows.filter((row) => row.attendance_status === "PRESENT").length,
      absent: selectedRows.filter((row) => row.attendance_status === "ABSENT").length,
      leave: selectedRows.filter((row) => row.attendance_status === "ON_APPROVED_LEAVE").length,
      notHeld: selectedRows.filter((row) => row.attendance_status === "NOT_HELD").length,
      total: selectedRows.length,
    }),
    [selectedRows],
  );
  const heldCount = counts.present + counts.absent;
  const attendanceRate = heldCount ? Math.round((counts.present / heldCount) * 1000) / 10 : null;
  const activeSession = sessions.find((item) => item.attendance_session_id === selectedSessionId);

  return (
    <div className="app-page attendance-oversight">
      <PageHeader
        title="Department attendance review"
        description="Review the attendance that teachers have submitted for a class section in your department. Choose a section and a date to see each student’s status. You can view the records here, but only teachers mark attendance."
        actions={
          <Link className="eds-button eds-button--secondary" to="/academic/attendance">
            Open teacher register
          </Link>
        }
      />

      <Panel
        title="Review scope"
        description="Choose an institution, section and date. You will see only the departments you have access to."
      >
        <div className="app-panel__body">
          <div className="app-form-grid">
            <SelectField
              autoSingle
              id="hod-att-institution"
              label="Institution"
              value={institutionId}
              onChange={(event) => {
                setInstitutionId(event.target.value);
                setSectionId("");
                setRows([]);
              }}
              options={[
                { value: "", label: "Choose institution" },
                ...institutions.map((item) => ({
                  value: item.institutionId,
                  label: item.institutionName,
                })),
              ]}
            />
            <SelectField
              id="hod-att-section"
              label="Class / section"
              value={sectionId}
              onChange={(event) => setSectionId(event.target.value)}
              options={[
                { value: "", label: "Choose section" },
                ...sections.map((item) => ({ value: item.sectionId, label: sectionDisplayLabel(item, classes) })),
              ]}
            />
            <DateField
              id="hod-att-date"
              label="Attendance date"
              value={date}
              onChange={(event) => setDate(event.target.value)}
            />
          </div>
          <div className="attendance-oversight__toolbar">
            <span className="eds-caption">
              Data shown is limited by the active role and department scope.
            </span>
            <Button
              type="button"
              variant="secondary"
              busy={loading}
              disabled={!sectionId || loading}
              onClick={() => void loadReview()}
            >
              Refresh review
            </Button>
          </div>
        </div>
      </Panel>

      {error && <Notice tone="danger">{error}</Notice>}

      {sectionId && !loading && !error && rows.length === 0 && (
        <Notice tone="info">
          No attendance sessions are recorded for this section on the selected date.
        </Notice>
      )}

      {sessions.length > 0 && (
        <>
          <Panel
            title="Session overview"
            description="Select a session to review its submitted register."
          >
            <div className="app-panel__body">
              <div className="app-form-grid">
                <SelectField
                  id="hod-att-session"
                  label="Attendance session"
                  value={selectedSessionId}
                  onChange={(event) => setSelectedSessionId(event.target.value)}
                  options={sessions.map((item) => ({
                    value: item.attendance_session_id,
                    label: `${sessionKindLabel[item.session_kind] ?? "Session"} · ${item.held_status === "NOT_HELD" ? "Not held" : "Held"}`,
                  }))}
                />
              </div>
              {activeSession && (
                <div className="attendance-oversight__session-meta">
                  <Badge tone={activeSession.submitted_at ? "success" : "warning"}>
                    {activeSession.submitted_at ? "Submitted" : "Not submitted"}
                  </Badge>
                  <span>{sessionKindLabel[activeSession.session_kind] ?? "Session"}</span>
                  <span>
                    {activeSession.held_status === "NOT_HELD"
                      ? "Session not held"
                      : "Teaching session"}
                  </span>
                </div>
              )}
            </div>
          </Panel>

          <div className="kpi-grid">
            <MetricCard label="Present" value={counts.present} />
            <MetricCard label="Absent" value={counts.absent} />
            <MetricCard label="Approved leave" value={counts.leave} />
            <MetricCard
              label="Attendance rate"
              value={attendanceRate === null ? "—" : `${attendanceRate}%`}
            />
          </div>

          <Panel
            title="Student register"
            description="Read-only review. Corrections must follow the approved correction workflow; this screen does not edit teacher entries."
          >
            <div className="app-panel__body">
              <DataTable
                headers={["Roll / student ID", "Student", "Recorded status"]}
                loading={loading}
                loadingLabel="Loading attendance register"
                empty={selectedRows.length === 0}
                emptyMessage="No student records in this session."
              >
                {selectedRows.map((row) => (
                  <tr key={row.enrollment_id ?? row.student_code}>
                    <td>{row.student_code || "—"}</td>
                    <td>{row.full_name || "Student record"}</td>
                    <td>
                      <Badge
                        tone={
                          row.attendance_status === "PRESENT"
                            ? "success"
                            : row.attendance_status === "ABSENT"
                              ? "danger"
                              : "neutral"
                        }
                      >
                        {statusLabel[row.attendance_status ?? ""] ?? "Not recorded"}
                      </Badge>
                    </td>
                  </tr>
                ))}
              </DataTable>
              <p className="eds-caption attendance-oversight__footnote">
                {counts.total} student records · {counts.notHeld} not-held entries excluded from
                attendance rate.
                {activeSession?.submitted_at
                  ? " This session is submitted."
                  : " This session is not submitted yet."}
              </p>
            </div>
          </Panel>
        </>
      )}

      <Panel
        title="Attendance corrections"
        description="To change a submitted register, raise a correction request. It is checked in the approval inbox."
      >
        <div className="app-panel__body">
          <Link to="/academic/attendance/corrections">Open attendance corrections</Link>
        </div>
      </Panel>
    </div>
  );
}
