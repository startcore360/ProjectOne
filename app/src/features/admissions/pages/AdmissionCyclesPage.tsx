import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { PageHeader } from "../../../components/layout/PageHeader";
import AdmissionEnquiryPanel from "../components/AdmissionEnquiryPanel";
import {
  Panel,
  Button,
  TextField,
  SelectField,
  DateField,
  Notice,
  DataTable,
  EmptyState,
} from "../../../design-system/components";
import {
  institutionService,
  type InstitutionItem,
  type AcademicSessionItem,
  type ProgramItem,
  type SchoolClassItem,
} from "../../institution-admin/api/institutionService";

type Cycle = {
  id: string;
  cycle_name: string;
  status: string;
  start_date: string;
  end_date: string;
  total_seats: number;
  application_fee: number;
  class_id?: string | null;
  class_name?: string | null;
  program_name?: string | null;
};

export default function AdmissionCyclesPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const [rows, setRows] = useState<Cycle[]>([]);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [programs, setPrograms] = useState<ProgramItem[]>([]);

  const [institutionId, setInstitutionId] = useState("");
  const [academicYearId, setAcademicYearId] = useState("");
  const [programId, setProgramId] = useState("");
  const [classes, setClasses] = useState<SchoolClassItem[]>([]);
  const [classId, setClassId] = useState("");
  const [targetsLoading, setTargetsLoading] = useState(false);
  const [targetsError, setTargetsError] = useState("");
  const [name, setName] = useState("");
  const [start, setStart] = useState("");
  const [end, setEnd] = useState("");
  const [seats, setSeats] = useState("");
  const [fee, setFee] = useState("0");
  const [general, setGeneral] = useState("0");
  const [merit, setMerit] = useState("0");
  const [sports, setSports] = useState("0");
  const [management, setManagement] = useState("0");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  // A school admits by class, a college by program.
  const isSchool = institutions.find((i) => i.institutionId === institutionId)?.institutionType === "SCHOOL";
  const target = isSchool ? "class" : "program";
  const seatKind = isSchool ? "reserved" : "quota";
  const targetId = isSchool ? classId : programId;
  const hasTargets = (isSchool ? classes.length : programs.length) > 0;
  const classRows = rows.filter((row) => row.class_id).length;
  const targetHeader = classRows === 0 ? "Program" : classRows === rows.length ? "Class" : "Class / Program";

  const load = useCallback(async () => {
    if (!tenantId) return;
    try {
      const r = await api.get(`/tenants/${tenantId}/admissions/cycles`);
      setRows(r.data);
    } catch (e) {
      setError(getApiErrorMessage(e));
    }
  }, [tenantId]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    if (!tenantId) return;
    institutionService
      .listInstitutions(tenantId)
      .then((res) => setInstitutions(res.items ?? []))
      .catch(() => setInstitutions([]));
  }, [tenantId]);

  useEffect(() => {
    setSessions([]);
    setPrograms([]);
    setClasses([]);
    setAcademicYearId("");
    setProgramId("");
    setClassId("");
    setTargetsError("");
    setTargetsLoading(false);
    if (!tenantId || !institutionId) return;
    let active = true;
    institutionService
      .listAcademicSessions(tenantId, institutionId)
      .then((res) => active && setSessions(Array.isArray(res) ? res : []))
      .catch(() => active && setSessions([]));
    setTargetsLoading(true);
    const request = isSchool
      ? institutionService.listSchoolClasses(tenantId, institutionId).then((res) => {
          if (active) setClasses((Array.isArray(res) ? res : []).filter((c) => c.status === "ACTIVE"));
        })
      : institutionService.listPrograms(tenantId, institutionId).then((res) => {
          if (active) setPrograms(Array.isArray(res) ? res : []);
        });
    request
      .catch((e) => active && setTargetsError(getApiErrorMessage(e)))
      .finally(() => active && setTargetsLoading(false));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, isSchool]);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    setSuccess("");
    try {
      await api.post(`/tenants/${tenantId}/admissions/cycles`, {
        institutionId,
        academicYearId,
        ...(isSchool ? { classId } : { programId }),
        cycleName: name,
        startDate: start,
        endDate: end,
        totalSeats: Number(seats),
        applicationFee: Number(fee),
        quotaCapacity: {
          GENERAL: Number(general),
          MERIT: Number(merit),
          SPORTS: Number(sports),
          MANAGEMENT: Number(management),
        },
      });
      setSuccess("Admission cycle created.");
      setName("");
      await load();
    } catch (e) {
      setError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Admission cycles"
        description={`Set up an admission cycle for each ${isSchool ? "class" : "programme"}. Decide when applications open and close, the application fee, and the number of seats available.`}
      />
      {error && <Notice tone="danger">{error}</Notice>}
      {success && <Notice tone="success">{success}</Notice>}
      <Panel title="Create admission cycle">
        <form onSubmit={submit} className="app-form-grid">
          <SelectField
            id="admission-institution"
            label="Institution *"
            required
            value={institutionId}
            onChange={(e) => setInstitutionId(e.target.value)}
            options={[
              { value: "", label: "-- Select institution --" },
              ...institutions.map((i) => ({
                value: i.institutionId,
                label: i.institutionName || i.institutionCode,
              })),
            ]}
          />
          <SelectField
            id="admission-year"
            label="Academic session *"
            required
            disabled={!institutionId}
            value={academicYearId}
            onChange={(e) => setAcademicYearId(e.target.value)}
            options={[
              {
                value: "",
                label: institutionId ? "-- Select academic session --" : "-- Choose institution first --",
              },
              ...sessions.map((s) => ({
                value: s.academicSessionId,
                label: s.sessionLabel,
              })),
            ]}
          />
          <SelectField
            id={`admission-${target}`}
            label={isSchool ? "Class *" : "Program *"}
            required
            disabled={!institutionId || targetsLoading}
            value={targetId}
            onChange={(e) => (isSchool ? setClassId : setProgramId)(e.target.value)}
            options={[
              {
                value: "",
                label: !institutionId
                  ? "-- Choose institution first --"
                  : targetsLoading
                    ? "Loading..."
                    : `-- Select ${target} --`,
              },
              ...(isSchool
                ? classes.map((c) => ({ value: c.classId, label: c.className }))
                : programs.map((p) => ({
                    value: p.programId,
                    label: `${p.programName} (${p.programCode})`,
                  }))),
            ]}
          />
          {targetsError && <Notice tone="danger">{targetsError}</Notice>}
          {institutionId && !targetsLoading && !targetsError && !hasTargets && (
            <Notice tone="warning">
              No {isSchool ? "classes" : "programs"} yet. Add them in Institution setup, then create the cycle.
            </Notice>
          )}
          <TextField
            id="admission-cycle-name"
            label="Cycle name"
            required
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
          <DateField
            id="admission-start"
            label="Application opens"
            required
            value={start}
            onChange={(e) => setStart(e.target.value)}
          />
          <DateField
            id="admission-end"
            label="Application closes"
            required
            value={end}
            onChange={(e) => setEnd(e.target.value)}
          />
          <TextField
            id="admission-seats"
            label="Total seats"
            type="number"
            required
            value={seats}
            onChange={(e) => {
              setSeats(e.target.value);
              if (Number(general) + Number(merit) + Number(sports) + Number(management) === 0) {
                setGeneral(e.target.value);
              }
            }}
          />
          <TextField
            id="admission-fee"
            label="Application fee"
            type="number"
            value={fee}
            onChange={(e) => setFee(e.target.value)}
          />
          <TextField
            id="admission-quota-general"
            label={`General ${seatKind} seats`}
            type="number"
            value={general}
            onChange={(e) => setGeneral(e.target.value)}
          />
          <TextField
            id="admission-quota-merit"
            label={`Merit ${seatKind} seats`}
            type="number"
            value={merit}
            onChange={(e) => setMerit(e.target.value)}
          />
          <TextField
            id="admission-quota-sports"
            label={`Sports ${seatKind} seats`}
            type="number"
            value={sports}
            onChange={(e) => setSports(e.target.value)}
          />
          <TextField
            id="admission-quota-management"
            label={`Management ${seatKind} seats`}
            type="number"
            value={management}
            onChange={(e) => setManagement(e.target.value)}
          />
          <p>
            {isSchool ? "Reserved seats" : "Quota allocations"} must be non-negative and total no more than the overall
            seat capacity.
          </p>
          <Button
            type="submit"
            busy={busy}
            disabled={
              !institutionId ||
              !academicYearId ||
              !targetId ||
              !name ||
              !start ||
              !end ||
              !seats ||
              [general, merit, sports, management].some((v) => Number(v) < 0) ||
              Number(general) + Number(merit) + Number(sports) + Number(management) > Number(seats)
            }
          >
            Create cycle
          </Button>
        </form>
      </Panel>
      <Panel title="Configured cycles">
        {rows.length === 0 ? (
          <EmptyState title="No admission cycles" description="Create a cycle to begin applicant intake." />
        ) : (
          <DataTable headers={["Cycle", targetHeader, "Opens", "Closes", "Seats", "Status"]}>
            {rows.map((row) => (
              <tr key={row.id}>
                <td>{row.cycle_name}</td>
                <td>{row.class_name ?? row.program_name ?? "-"}</td>
                <td>{row.start_date}</td>
                <td>{row.end_date}</td>
                <td>{row.total_seats}</td>
                <td>{row.status}</td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      {institutionId && tenantId && <AdmissionEnquiryPanel tenantId={tenantId} institutionId={institutionId} isSchool={isSchool} />}
    </div>
  );
}
