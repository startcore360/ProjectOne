import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { formatDay } from "../../institution-admin/lib/formatDate";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { useConfirm, useFeedback, useInstitutions } from "../../../hooks";
import AdmissionEnquiryPanel from "../components/AdmissionEnquiryPanel";
import {
  Form,
  Panel,
  Button,
  TextField,
  SelectField,
  DateField,
  Notice,
  DataTable,
  PageHeader,
  StatusBadge,
} from "../../../design-system/components";
import {
  institutionService,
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
  const toast = useFeedback();
  const { institutions } = useInstitutions(tenantId);
  const [loading, setLoading] = useState(true);
  const loadRef = useRef(0);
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
  const [refused, setRefused] = useState(false);
  const { confirm, dialog } = useConfirm();
  // Roles limited to one school are refused a list with no school named, so name it when there is only one.
  const onlyInstitutionId = institutions.length === 1 ? institutions[0].institutionId : "";

  // A school admits by class, a college by program.
  const isSchool =
    institutions.find((i) => i.institutionId === institutionId)?.institutionType === "SCHOOL";
  const target = isSchool ? "class" : "program";
  const seatKind = isSchool ? "reserved" : "quota";
  const targetId = isSchool ? classId : programId;
  const hasTargets = (isSchool ? classes.length : programs.length) > 0;
  const classRows = rows.filter((row) => row.class_id).length;
  const targetHeader =
    classRows === 0 ? "Program" : classRows === rows.length ? "Class" : "Class / Program";

  const quotaTotal = Number(general) + Number(merit) + Number(sports) + Number(management);
  const disabledReason = !institutionId
    ? "Choose an institution first."
    : !academicYearId
      ? "Choose an academic session."
      : !targetId
        ? `Choose a ${target}.`
        : !name.trim()
          ? "Enter a cycle name."
          : !start || !end
            ? "Enter when applications open and close."
            : end < start
              ? "Applications must close on or after the day they open."
              : !seats
                ? "Enter the total seats."
                : [general, merit, sports, management].some((v) => Number(v) < 0)
                  ? `${isSchool ? "Reserved seats" : "Quota seats"} cannot be negative.`
                  : quotaTotal > Number(seats)
                    ? `${isSchool ? "Reserved" : "Quota"} seats add up to ${quotaTotal}, which is more than the ${seats} total seats.`
                    : "";

  async function changeCycleStatus(row: Cycle, status: "OPEN" | "CLOSED") {
    if (!tenantId) return;
    if (status === "CLOSED" && !(await confirm({
      title: `Close applications for ${row.cycle_name}?`,
      message: "Nobody can apply after this, and this screen cannot open the cycle again.",
      confirmLabel: "Yes, close applications",
    }))) return;
    try {
      await api.put(`/tenants/${tenantId}/admissions/cycles/${row.id}`, { status });
      toast.success(status === "OPEN" ? "Applications are now open for this cycle." : "Applications are closed for this cycle.");
      await load();
    } catch (error) {
      toast.error(error, { title: status === "OPEN" ? "Could not open the cycle" : "Could not close the cycle" });
    }
  }

  const load = useCallback(async () => {
    if (!tenantId) return;
    const requestId = ++loadRef.current;
    setLoading(true);
    try {
      const r = await api.get(`/tenants/${tenantId}/admissions/cycles`,
        onlyInstitutionId ? { params: { institutionId: onlyInstitutionId } } : undefined);
      if (requestId === loadRef.current) {
        setRows(r.data);
        setRefused(false);
        setError("");
      }
    } catch (e) {
      if (requestId !== loadRef.current) return;
      if ((e as { response?: { status?: number } })?.response?.status === 403) setRefused(true);
      else setError(getApiErrorMessage(e));
    } finally {
      if (requestId === loadRef.current) setLoading(false);
    }
  }, [tenantId, onlyInstitutionId]);

  useEffect(() => {
    void load();
  }, [load]);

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
          if (active)
            setClasses((Array.isArray(res) ? res : []).filter((c) => c.status === "ACTIVE"));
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
      toast.success("Admission cycle created.");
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
      {error && (
        <Notice tone="danger" onDismiss={() => setError("")}>
          {error}
        </Notice>
      )}
      {dialog}
      {refused ? (
        <Notice tone="warning" inline>
          Your role cannot see the list of admission cycles. Ask your Admin for admission access.
        </Notice>
      ) : (
        <Panel title="Configured cycles">
          {
            <DataTable
              headers={["Cycle", targetHeader, "Opens", "Closes", "Seats", "Status", "Action"]}
              loading={loading}
              loadingLabel="Loading admission cycles"
              empty={rows.length === 0}
              emptyMessage="No admission cycles yet. Create a cycle to begin applicant intake."
            >
              {rows.map((row) => (
                <tr key={row.id}>
                  <td>{row.cycle_name}</td>
                  <td>{row.class_name ?? row.program_name ?? "-"}</td>
                  <td>{formatDay(String(row.start_date ?? ""))}</td>
                  <td>{formatDay(String(row.end_date ?? ""))}</td>
                  <td>{row.total_seats}</td>
                  <td>
                    <StatusBadge status={row.status} />
                  </td>
                  <td>
                    {row.status === "DRAFT" && (
                      <Button size="sm" onClick={() => void changeCycleStatus(row, "OPEN")}>Open applications</Button>
                    )}
                    {row.status === "OPEN" && (
                      <Button size="sm" variant="secondary" onClick={() => void changeCycleStatus(row, "CLOSED")}>Close applications</Button>
                    )}
                  </td>
                </tr>
              ))}
            </DataTable>
          }
        </Panel>
      )}
      <Panel title="Create admission cycle">
        <Form onSubmit={submit} className="app-form-grid">
          <SelectField
            autoSingle
            id="admission-institution"
            label="Institution"
            required
            value={institutionId}
            onChange={(e) => setInstitutionId(e.target.value)}
            options={[
              { value: "", label: "Choose an institution" },
              ...institutions.map((i) => ({
                value: i.institutionId,
                label: i.institutionName || i.institutionCode,
              })),
            ]}
          />
          <SelectField
            id="admission-year"
            label="Academic session"
            required
            disabled={!institutionId}
            value={academicYearId}
            onChange={(e) => setAcademicYearId(e.target.value)}
            options={[
              {
                value: "",
                label: institutionId ? "Choose an academic session" : "Choose an institution first",
              },
              ...sessions.map((s) => ({
                value: s.academicSessionId,
                label: s.sessionLabel,
              })),
            ]}
          />
          <SelectField
            id={`admission-${target}`}
            label={isSchool ? "Class" : "Program"}
            required
            disabled={!institutionId || targetsLoading}
            value={targetId}
            onChange={(e) => (isSchool ? setClassId : setProgramId)(e.target.value)}
            options={[
              {
                value: "",
                label: !institutionId
                  ? "Choose an institution first"
                  : targetsLoading
                    ? "Loading…"
                    : `Choose a ${target}`,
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
              No {isSchool ? "classes" : "programs"} yet. Add them in Institution setup, then create
              the cycle.
            </Notice>
          )}
          <TextField
            id="admission-cycle-name"
            label="Cycle name"
            required
            minLength={2}
            maxLength={120}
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
            min={start || undefined}
            value={end}
            onChange={(e) => setEnd(e.target.value)}
          />
          <TextField
            id="admission-seats"
            label="Total seats"
            type="number"
            required
            min={1}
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
            min={0}
            value={fee}
            onChange={(e) => setFee(e.target.value)}
          />
          <TextField
            id="admission-quota-general"
            label={`General ${seatKind} seats`}
            type="number"
            min={0}
            value={general}
            onChange={(e) => setGeneral(e.target.value)}
          />
          <TextField
            id="admission-quota-merit"
            label={`Merit ${seatKind} seats`}
            type="number"
            min={0}
            value={merit}
            onChange={(e) => setMerit(e.target.value)}
          />
          <TextField
            id="admission-quota-sports"
            label={`Sports ${seatKind} seats`}
            type="number"
            min={0}
            value={sports}
            onChange={(e) => setSports(e.target.value)}
          />
          <TextField
            id="admission-quota-management"
            label={`Management ${seatKind} seats`}
            type="number"
            min={0}
            value={management}
            onChange={(e) => setManagement(e.target.value)}
          />
          <p className="app-hint">
            {isSchool ? "Reserved seats" : "Quota allocations"} must be non-negative and total no
            more than the overall seat capacity.
          </p>
          <div className="app-inline-actions">
            {disabledReason && (
              <span className="app-hint" role="status">
                {disabledReason}
              </span>
            )}
            <Button type="submit" busy={busy} disabled={busy || Boolean(disabledReason)}>
              Create cycle
            </Button>
          </div>
        </Form>
      </Panel>
      {institutionId && tenantId && (
        <AdmissionEnquiryPanel
          tenantId={tenantId}
          institutionId={institutionId}
          isSchool={isSchool}
        />
      )}
    </div>
  );
}
