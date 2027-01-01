import { useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import {
  Button,
  DataTable,
  Notice,
  PageHeader,
  Panel,
  SelectField,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import {
  institutionService,
  type ProgramItem,
  type SchoolClassItem,
} from "../../institution-admin/api/institutionService";

import { getApiErrorMessage } from "../../../lib/apiErrors";
type ShortageRow = {
  full_name: string;
  student_code: string;
  admission_id: string;
  class_name: string | null;
  program_name: string | null;
  section_name: string;
  semester_label: string | null;
  attendance_percentage: number;
  threshold_percentage: number;
};

export default function AttendanceShortagePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const { institutions } = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  // A school has classes and a college has programs; only the one that applies is shown.
  const institutionType = institutions.find((item) => item.institutionId === institutionId)?.institutionType;
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [programs, setPrograms] = useState<ProgramItem[]>([]);
  const [classId, setClassId] = useState("");
  const [programId, setProgramId] = useState("");
  const [rows, setRows] = useState<ShortageRow[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => {
    if (!tenantId || !institutionId) {
      setClasses([]);
      setPrograms([]);
      return;
    }
    let active = true;
    Promise.allSettled([
      institutionService.listSchoolClasses(tenantId, institutionId),
      institutionService.listPrograms(tenantId, institutionId),
    ]).then(([classResult, programResult]) => {
      if (!active) return;
      setClasses(classResult.status === "fulfilled" ? classResult.value : []);
      setPrograms(programResult.status === "fulfilled" ? programResult.value : []);
    });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  async function load() {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    setMessage("");
    try {
      const response = await api.get<ShortageRow[]>(
        `/api/tenants/${tenantId}/academic/attendance/shortage`,
        {
          params: {
            institutionId,
            ...(classId ? { classId } : {}),
            ...(programId ? { programId } : {}),
          },
        },
      );
      setRows(response.data ?? []);
      setMessage(
        `${response.data?.length ?? 0} students are below the attendance threshold for the selected scope.`,
      );
    } catch (cause) {
      setRows([]);
      setError(getApiErrorMessage(cause));
    } finally {
      setLoading(false);
    }
  }

  async function exportCsv() {
    if (!tenantId || !institutionId) return;
    setError("");
    try {
      const response = await api.get(
        `/api/tenants/${tenantId}/academic/attendance/shortage/export`,
        {
          params: {
            institutionId,
            ...(classId ? { classId } : {}),
            ...(programId ? { programId } : {}),
          },
          responseType: "blob",
        },
      );
      const url = URL.createObjectURL(response.data);
      const link = document.createElement("a");
      link.href = url;
      link.download = "attendance-shortage.csv";
      link.click();
      URL.revokeObjectURL(url);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Attendance shortage list"
        description="Find students below their institution or department attendance threshold. The minimum is set under Attendance rules. Students with no attendance yet are not listed."
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {message && <Notice tone="info">{message}</Notice>}
      <Panel
        title="Shortage scope"
        description="Choose a school class or a college program. Leave both filters empty to view the full institution."
      >
        <div className="app-form-grid">
          <SelectField
            autoSingle
            id="shortage-institution"
            label="School or college"
            required
            value={institutionId}
            onChange={(event) => {
              setInstitutionId(event.target.value);
              setClassId("");
              setProgramId("");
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
          {institutionType !== "COLLEGE" && (
            <SelectField
              id="shortage-class"
              label="Class (school)"
              value={classId}
              disabled={!institutionId || classes.length === 0}
              onChange={(event) => {
                setClassId(event.target.value);
                setProgramId("");
              }}
            >
              <option value="">All classes</option>
              {classes.map((item) => (
                <option key={item.classId} value={item.classId}>
                  {item.className}
                </option>
              ))}
            </SelectField>
          )}
          {institutionType !== "SCHOOL" && (
            <SelectField
              id="shortage-program"
              label="Program (college)"
              value={programId}
              disabled={!institutionId || programs.length === 0}
              onChange={(event) => {
                setProgramId(event.target.value);
                setClassId("");
              }}
            >
              <option value="">All programs</option>
              {programs.map((item) => (
                <option key={item.programId} value={item.programId}>
                  {item.programName}
                </option>
              ))}
            </SelectField>
          )}
        </div>
        <div className="app-inline-actions">
          <Button
            type="button"
            busy={loading}
            disabled={!institutionId || loading}
            onClick={() => void load()}
          >
            Load shortage list
          </Button>
          <Button
            type="button"
            variant="secondary"
            disabled={!institutionId || rows.length === 0}
            onClick={() => void exportCsv()}
          >
            Export CSV
          </Button>
        </div>
      </Panel>
      <Panel
        title="Students below threshold"
        description="Medical exemptions already approved are included in the adjusted percentage."
      >
        <DataTable
          headers={[
            "Student",
            "Admission number",
            "Class / Program",
            "Section / Semester",
            "Attendance",
            "Required",
          ]}
          loading={loading}
          loadingLabel="Loading attendance shortage data"
          empty={rows.length === 0}
          emptyMessage="No shortage records to show. Load a scope to see students below the applicable attendance threshold."
        >
          {rows.map((row, index) => (
            <tr key={row.admission_id || row.student_code || index}>
              <td>{row.full_name}</td>
              <td>{row.admission_id || row.student_code}</td>
              <td>{row.class_name || row.program_name}</td>
              <td>{row.section_name || row.semester_label}</td>
              <td>{Number(row.attendance_percentage).toFixed(2)}%</td>
              <td>{Number(row.threshold_percentage).toFixed(2)}%</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
    </div>
  );
}
