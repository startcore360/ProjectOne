import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import {
  Form,
  Button,
  DateField,
  EmptyState,
  ErrorState,
  FileInput,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  SkeletonText,
  TextAreaField,
  TextField,
  useConfirm,
} from "../../../design-system/components";
import { useFeedback, useInstitutions } from "../../../hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import { governanceApi, type DisciplinaryIncident, type Evidence, type GovernanceAction } from "../api/governanceApi";
import api from "../../../services/axios";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { StudentPicker } from "../../students/components/StudentPicker";
import { formatDay } from "../../../utils/dateUtils";

const SEVERITY_OPTIONS = [
  { value: "LOW", label: "Low" },
  { value: "MEDIUM", label: "Medium" },
  { value: "HIGH", label: "High" },
  { value: "CRITICAL", label: "Critical" },
];
const STATUS_OPTIONS = [
  { value: "RECORDED", label: "Recorded" },
  { value: "UNDER_REVIEW", label: "Under review" },
  { value: "CLOSED", label: "Closed" },
];
const ACTION_OPTIONS = [
  { value: "HEARING_NOTICE", label: "Hearing notice" },
  { value: "MINUTES_RECORDED", label: "Minutes recorded" },
  { value: "PENALTY_ISSUED", label: "Penalty issued" },
  { value: "FOLLOW_UP", label: "Follow-up" },
  { value: "CLOSED", label: "Closed" },
];

const SAVE_UPDATE_FALLBACK = "The incident update was not saved. Check the details, or ask your Admin to check your access.";

export default function DisciplinaryIncidentManagementPage() {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const userType = useAppSelector((s) => s.auth.user?.userType);
  const { can } = useTenantAccess();
  const notify = useFeedback();
  const { confirm, dialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);

  const isGuardian = userType === "GUARDIAN";
  const canStaffView = can("DISCIPLINARY_INCIDENT_VIEW");
  const canView = canStaffView || isGuardian;
  const canManage = can("DISCIPLINARY_INCIDENT_MANAGE");

  const [institutionId, setInstitutionId] = useState("");
  const [studentId, setStudentId] = useState("");
  const [incidentDate, setIncidentDate] = useState("");
  const [severity, setSeverity] = useState("LOW");
  const [description, setDescription] = useState("");
  const [rows, setRows] = useState<DisciplinaryIncident[]>([]);
  const [selected, setSelected] = useState<DisciplinaryIncident | null>(null);
  const [status, setStatus] = useState("UNDER_REVIEW");
  const [actionTaken, setActionTaken] = useState("");
  const [notes, setNotes] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [evidence, setEvidence] = useState<Evidence[]>([]);
  const [actions, setActions] = useState<GovernanceAction[]>([]);
  const [actionType, setActionType] = useState("HEARING_NOTICE");
  const [penalty, setPenalty] = useState("");
  const [noticeFileId, setNoticeFileId] = useState("");
  const [minutesFileId, setMinutesFileId] = useState("");
  const [listState, setListState] = useState<"idle" | "loading" | "ready" | "error">("idle");
  const [listError, setListError] = useState("");
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);

  const noInstitution = !institutionId.trim();
  const incidentPanel = useRef<HTMLDivElement>(null);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId.trim() || !canView) return;
    setListState("loading");
    setListError("");
    try {
      setRows((await governanceApi.incidents(tenantId, institutionId)) ?? []);
      setSelected(null);
      setEvidence([]);
      setActions([]);
      setListState("ready");
    } catch (e) {
      setListError(notify.formError(e, "The incidents could not be loaded. Check your connection and try again."));
      setListState("error");
    }
  }, [tenantId, institutionId, canView, notify]);

  useEffect(() => {
    setRows([]);
    setSelected(null);
    setEvidence([]);
    setListState("idle");
  }, [institutionId]);

  /** Runs one write. Clears the old error first and reports a failure inline above the forms. */
  async function run(work: () => Promise<void>, fallback: string) {
    if (!tenantId) return;
    setBusy(true);
    setFormError("");
    try {
      await work();
    } catch (e) {
      setFormError(notify.formError(e, fallback));
    } finally {
      setBusy(false);
    }
  }

  async function create(e: FormEvent) {
    e.preventDefault();
    await run(async () => {
      await governanceApi.createIncident(tenantId!, { studentId, incidentDate, severity, description });
      notify.success("The incident was recorded and added to the register.");
      setStudentId("");
      setDescription("");
      await load();
    }, "The incident could not be recorded. Check the student, date, severity and description, then try again.");
  }

  async function open(row: DisciplinaryIncident) {
    await run(async () => {
      const x = await governanceApi.incident(tenantId!, row.incidentId);
      setSelected(x);
      setStatus(x.status);
      setActionTaken(x.actionTaken ?? "");
      requestAnimationFrame(() => incidentPanel.current?.scrollIntoView?.({ block: "start", behavior: "smooth" }));
      if (canStaffView) {
        const [history, files] = await Promise.all([
          governanceApi.incidentActions(tenantId!, row.incidentId),
          governanceApi.incidentEvidence(tenantId!, row.incidentId),
        ]);
        setActions(history);
        setEvidence(files);
      } else {
        setActions([]);
        setEvidence([]);
      }
    }, "This incident is not available to your role or linked children. Ask your Admin if you think this is wrong.");
  }

  async function save() {
    if (!selected) return;
    if (status === "CLOSED" && selected.status !== "CLOSED") {
      const ok = await confirm({
        title: "Close this incident?",
        message: "A closed incident is no longer followed up. The change is added to the incident history and cannot be removed.",
        confirmLabel: "Close incident",
      });
      if (!ok) return;
    }
    await run(async () => {
      const x = await governanceApi.updateIncident(tenantId!, selected.incidentId, { status, actionTaken, notes });
      setSelected(x);
      setActions(await governanceApi.incidentActions(tenantId!, selected.incidentId));
      notify.success("The incident update was saved.");
      await load();
    }, SAVE_UPDATE_FALLBACK);
  }

  async function upload() {
    if (!selected || !file) return;
    await run(async () => {
      await governanceApi.uploadIncidentEvidence(tenantId!, selected.incidentId, file);
      setEvidence(await governanceApi.incidentEvidence(tenantId!, selected.incidentId));
      setFile(null);
      notify.success("The evidence was uploaded. It can be downloaded once the safety scan finishes.");
    }, "The evidence was not uploaded. Check the file type and size, then try again.");
  }

  async function addAction() {
    if (!selected) return;
    if (actionType === "PENALTY_ISSUED" || actionType === "CLOSED") {
      const ok = await confirm({
        title: actionType === "PENALTY_ISSUED" ? "Record this penalty?" : "Record the closing action?",
        message: "Entries in the incident history cannot be edited or deleted. Check the details before you continue.",
        confirmLabel: "Record action",
        confirmTone: "primary",
      });
      if (!ok) return;
    }
    await run(async () => {
      await governanceApi.incidentAction(tenantId!, selected.incidentId, {
        type: actionType,
        notes,
        penalty: actionType === "PENALTY_ISSUED" ? penalty : null,
        noticeFileId: actionType === "HEARING_NOTICE" ? noticeFileId || null : null,
        minutesFileId: actionType === "MINUTES_RECORDED" ? minutesFileId || null : null,
      });
      setActions(await governanceApi.incidentActions(tenantId!, selected.incidentId));
      notify.success("The action was added to the incident history.");
    }, "The action was not recorded. Check the notes and details, then try again.");
  }

  async function download(id: string) {
    await run(async () => {
      const r = await api.get<Blob>(`/tenants/${tenantId}/files/${id}/download`, { responseType: "blob" });
      const url = URL.createObjectURL(r.data);
      const a = document.createElement("a");
      a.href = url;
      a.download = `disciplinary-evidence${fileExtension(r.data.type)}`;
      a.click();
      URL.revokeObjectURL(url);
    }, "You cannot download this evidence. Ask your Admin to check your access to disciplinary incidents.");
  }

  const evidenceOptions = useMemo(
    () => evidence.map((item, index) => ({ value: item.fileId, label: `Evidence file ${index + 1}` })),
    [evidence],
  );

  if (!tenantId) {
    return (
      <div className="app-page">
        <SkeletonText lines={3} />
      </div>
    );
  }

  const incidentReason = noInstitution ? "Choose an institution first." : "";

  return (
    <div className="app-page">
      {dialog}
      <PageHeader
        title="Disciplinary"
        description="Record disciplinary incidents and keep the supporting evidence. Send hearing notices, note the hearing minutes and penalties, and follow each case until it is closed."
      />
      {!canView && (
        <Notice tone="warning">You do not have permission to view disciplinary incidents. Ask your Admin to grant access.</Notice>
      )}
      {isGuardian && canView && (
        <Notice tone="info">
          Only incidents linked to your own child through an active verified guardian link are shown. Staff actions and confidential evidence stay private.
        </Notice>
      )}
      {formError && <Notice tone="danger">{formError}</Notice>}

      <Panel title="Institution">
        <div className="flex flex-wrap items-end gap-2">
          <div className="min-w-0 flex-1 basis-60">
            <InstitutionPicker id="discipline-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
          </div>
          <Button onClick={() => void load()} busy={listState === "loading"} disabled={noInstitution}>
            Load incidents
          </Button>
        </div>
        {noInstitution && <p className="mt-2 text-sm text-[var(--color-text-muted)]">Choose an institution to load its incidents.</p>}
      </Panel>

      {canManage && (
        <Panel title="Record incident">
          <Form className="grid gap-3 md:grid-cols-2" onSubmit={create}>
            <StudentPicker id="discipline-student" tenantId={tenantId} institutionId={institutionId || undefined} required value={studentId} onChange={setStudentId} />
            <DateField id="discipline-date" label="Incident date" required value={incidentDate} onChange={(e) => setIncidentDate(e.target.value)} />
            <SelectField id="discipline-severity" label="Severity" value={severity} onChange={(e) => setSeverity(e.target.value)} options={SEVERITY_OPTIONS} />
            <div className="md:col-span-2">
              <TextAreaField
                id="discipline-description"
                label="Description"
                required
                maxLength={5000}
                hint="Describe what happened. Up to 5,000 characters."
                value={description}
                onChange={(e) => setDescription(e.target.value)}
              />
            </div>
            <div className="flex flex-wrap items-center gap-3 md:col-span-2">
              <Button type="submit" busy={busy} disabled={noInstitution}>
                Record incident
              </Button>
              {incidentReason && <span className="text-sm text-[var(--color-text-muted)]">{incidentReason}</span>}
            </div>
          </Form>
        </Panel>
      )}

      {canView && (
        <Panel title={isGuardian ? "My child’s incidents" : "Incident register"}>
          {listState === "loading" && <SkeletonText lines={4} />}
          {listState === "error" && (
            <ErrorState message={listError} action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />
          )}
          {listState === "ready" && rows.length === 0 && (
            <EmptyState
              title="No incidents to show"
              description="Nothing has been recorded for this institution. Guardians only see incidents linked to their own child."
            />
          )}
          {listState === "idle" && <p className="text-sm text-[var(--color-text-muted)]">Load an institution to see its incidents.</p>}
          {listState === "ready" && rows.length > 0 && (
            <ul className="space-y-2">
              {rows.map((row) => (
                <li key={row.incidentId}>
                  <button
                    type="button"
                    onClick={() => void open(row)}
                    aria-current={selected?.incidentId === row.incidentId ? "true" : undefined}
                    className="block w-full rounded-lg border border-[var(--color-border)] aria-[current=true]:border-[var(--color-focus)] aria-[current=true]:bg-[var(--color-bg-subtle)] p-3 text-left hover:bg-[var(--color-bg-subtle)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--color-focus)]"
                  >
                    <b>{row.studentName}</b>
                    <span className="ml-3 text-xs">
                      {severityLabel(row.severity)} · {incidentStatusLabel(row.status)}
                    </span>
                    <p className="line-clamp-2 break-words text-sm text-[var(--color-text-muted)]">
                      {formatDay(row.incidentDate)} · {row.description}
                    </p>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Panel>
      )}

      <div ref={incidentPanel}>
      {selected && (
        <Panel title={`Incident · ${selected.studentName}`}>
          <p className="text-sm text-[var(--color-text-muted)]">
            {formatDay(selected.incidentDate)} · {severityLabel(selected.severity)}
          </p>
          <p className="mt-2 whitespace-pre-wrap break-words text-sm">{selected.description}</p>
          <section className="mt-4 border-t border-[var(--color-border)] pt-3">
            <h3 className="font-semibold">Hearing and disciplinary action history</h3>
            <ol className="mt-2 space-y-2">
              {actions.map((a) => (
                <li key={a.actionId} className="rounded border border-[var(--color-border)] p-3 text-sm">
                  <div className="flex flex-wrap justify-between gap-2">
                    <b>{incidentActionLabel(a.actionType)}</b>
                    <time className="text-xs text-[var(--color-text-muted)]">{new Date(a.actionAt).toLocaleString()}</time>
                  </div>
                  <p className="mt-1 whitespace-pre-wrap break-words">{a.actionNotes}</p>
                  {a.penalty && <p className="mt-1 font-medium">Penalty: {a.penalty}</p>}
                </li>
              ))}
              {actions.length === 0 && (
                <li className="text-sm text-[var(--color-text-muted)]">
                  No actions have been recorded yet. An authorised staff member can add the next action.
                </li>
              )}
            </ol>
          </section>

          {canManage && !isGuardian && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Update status and action taken</h3>
              <SelectField id="incident-status" label="Status" value={status} onChange={(e) => setStatus(e.target.value)} options={STATUS_OPTIONS} />
              <TextAreaField id="incident-action-taken" label="Action taken" value={actionTaken} onChange={(e) => setActionTaken(e.target.value)} />
              <Button size="sm" onClick={() => void save()} busy={busy}>
                Save update
              </Button>
            </section>
          )}
          {canManage && !isGuardian && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Evidence management</h3>
              <FileInput
                id="incident-evidence-file"
                label="Evidence file"
                accept=".pdf,.png,.jpg,.jpeg"
                hint="PDF, PNG or JPG."
                onChange={(files) => setFile(files[0] ?? null)}
              />
              <div className="flex flex-wrap items-center gap-3">
                <Button size="sm" onClick={() => void upload()} busy={busy} disabled={!file}>
                  Upload evidence
                </Button>
                {!file && <span className="text-sm text-[var(--color-text-muted)]">Choose a file first.</span>}
              </div>
            </section>
          )}
          {canStaffView && (
            <section className="mt-4 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Evidence files</h3>
              {evidence.length === 0 && <p className="mt-1 text-sm text-[var(--color-text-muted)]">No evidence has been uploaded.</p>}
              {evidence.map((e, index) => (
                <div key={e.fileId} className="flex flex-wrap items-center justify-between gap-2 py-1 text-sm">
                  <span>Confidential evidence file {index + 1}</span>
                  <Button size="sm" variant="secondary" onClick={() => void download(e.fileId)} busy={busy}>
                    Download
                  </Button>
                </div>
              ))}
            </section>
          )}
          {canManage && !isGuardian && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Hearing, minutes and penalty ledger</h3>
              <SelectField id="incident-action-type" label="Action" value={actionType} onChange={(e) => setActionType(e.target.value)} options={ACTION_OPTIONS} />
              {actionType === "HEARING_NOTICE" && (
                <SelectField
                  id="incident-notice-file"
                  label="Notice attachment"
                  value={noticeFileId}
                  onChange={(e) => setNoticeFileId(e.target.value)}
                  options={[{ value: "", label: "No notice attachment" }, ...evidenceOptions]}
                />
              )}
              {actionType === "MINUTES_RECORDED" && (
                <SelectField
                  id="incident-minutes-file"
                  label="Minutes attachment"
                  value={minutesFileId}
                  onChange={(e) => setMinutesFileId(e.target.value)}
                  options={[{ value: "", label: "No minutes attachment" }, ...evidenceOptions]}
                />
              )}
              {actionType === "PENALTY_ISSUED" && (
                <TextField id="incident-penalty" label="Penalty" value={penalty} onChange={(e) => setPenalty(e.target.value)} />
              )}
              <TextAreaField id="incident-action-notes" label="Action notes" value={notes} onChange={(e) => setNotes(e.target.value)} />
              <Button size="sm" onClick={() => void addAction()} busy={busy}>
                Record action
              </Button>
            </section>
          )}
        </Panel>
      )}
      </div>
    </div>
  );
}

function severityLabel(value: string): string {
  const labels: Record<string, string> = { LOW: "Low", MEDIUM: "Medium", HIGH: "High", CRITICAL: "Critical" };
  return labels[value] ?? "Not specified";
}
function incidentStatusLabel(value: string): string {
  const labels: Record<string, string> = {
    RECORDED: "Recorded",
    UNDER_REVIEW: "Under review",
    HEARING_SCHEDULED: "Hearing scheduled",
    CLOSED: "Closed",
    RESOLVED: "Resolved",
    DISMISSED: "Dismissed",
  };
  return labels[value] ?? "Status update";
}
function incidentActionLabel(value: string): string {
  const labels: Record<string, string> = {
    HEARING_NOTICE: "Hearing notice sent",
    MINUTES_RECORDED: "Hearing minutes recorded",
    PENALTY_ISSUED: "Penalty issued",
    STATUS_CHANGED: "Status updated",
    EVIDENCE_UPLOADED: "Evidence added",
  };
  return labels[value] ?? "Incident update";
}
function fileExtension(type: string): string {
  return ({ "application/pdf": ".pdf", "image/png": ".png", "image/jpeg": ".jpg" } as Record<string, string>)[type] ?? "";
}
