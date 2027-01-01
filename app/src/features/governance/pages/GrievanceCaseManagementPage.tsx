import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { useLocation, useSearchParams } from "react-router-dom";
import {
  Form,
  Button,
  CheckboxField,
  DateTimeField,
  EmptyState,
  ErrorState,
  FileInput,
  Notice,
  PageHeader,
  Panel,
  SearchBox,
  SelectField,
  SkeletonText,
  TextAreaField,
  TextField,
  useConfirm,
  useReasonDialog,
} from "../../../design-system/components";
import { useFeedback, useInstitutions } from "../../../hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { useAppSelector } from "../../../store/hooks";
import HearingMinutesModal from "../components/HearingMinutesModal";
import { governanceApi, type Evidence, type GovernanceAction, type GrievanceCase, type GrievanceHearing, type GrievanceReceipt } from "../api/governanceApi";
import api from "../../../services/axios";
import { StaffPicker } from "../../institution-admin/components/StaffPicker";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { userManagementService, type UserSummary } from "../../user-management/api/userManagementService";

type Props = { mode: "submit" | "review" };

/** Words shown next to a name so staff, students and guardians with the same name can be told apart. */
const PERSON_KIND: Record<string, string> = { STAFF: "Staff", STUDENT: "Student", GUARDIAN: "Guardian", GOVERNANCE: "Management", APPLICANT: "Applicant", SYSTEM: "System" };

const CATEGORY_OPTIONS = [
  { value: "GENERAL", label: "General concern" },
  { value: "HARASSMENT", label: "Harassment" },
  { value: "DISCRIMINATION", label: "Discrimination" },
  { value: "ACADEMIC_MISCONDUCT", label: "Academic misconduct" },
];

export default function GrievanceCaseManagementPage({ mode }: Props) {
  const tenantId = useAppSelector((s) => s.auth.user?.tenantId);
  const { can } = useTenantAccess();
  const notify = useFeedback();
  const { ask, dialog } = useReasonDialog();
  const { confirm, dialog: confirmDialog } = useConfirm();
  const { institutions } = useInstitutions(tenantId);

  const canAssign = can("GRIEVANCE_CASE_ASSIGN");
  const canHearing = can("GRIEVANCE_HEARING_MANAGE");
  const canSubmit = can("GRIEVANCE_CASE_SUBMIT");
  const canView = can("GRIEVANCE_CASE_VIEW");
  const canResolve = can("GRIEVANCE_CASE_RESOLVE");
  const canUpload = can("GRIEVANCE_EVIDENCE_UPLOAD");
  const canViewEvidence = can("GRIEVANCE_EVIDENCE_VIEW");

  const [institutionId, setInstitutionId] = useState("");
  const [institutionUsers, setInstitutionUsers] = useState<UserSummary[]>([]);
  const [category, setCategory] = useState("GENERAL");
  const [details, setDetails] = useState("");
  const [accused, setAccused] = useState("");
  const [anonymous, setAnonymous] = useState(false);
  const [receipt, setReceipt] = useState<GrievanceReceipt | null>(null);
  const [cases, setCases] = useState<GrievanceCase[]>([]);
  const [selected, setSelected] = useState<GrievanceCase | null>(null);
  const [evidence, setEvidence] = useState<Evidence[]>([]);
  const [actions, setActions] = useState<GovernanceAction[]>([]);
  const [hearings, setHearings] = useState<GrievanceHearing[]>([]);
  const [investigator, setInvestigator] = useState("");
  const [hearingAt, setHearingAt] = useState("");
  const [notes, setNotes] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [minutesOpen, setMinutesOpen] = useState(false);
  const [listState, setListState] = useState<"idle" | "loading" | "ready" | "error">("idle");
  const [listError, setListError] = useState("");
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const [personQuery, setPersonQuery] = useState("");

  const isCollege = institutions.find((item) => item.institutionId === institutionId)?.institutionType === "COLLEGE";
  const authorityLabel = isCollege ? "Dean or HOD" : "Principal";
  const noInstitution = !institutionId.trim();
  const closed = selected?.status === "RESOLVED" || selected?.status === "DISMISSED";
  const personName = (userId: string) =>
    institutionUsers.find((person) => person.userAccountId === userId)?.displayName ?? "Recorded (your role cannot see the name)";
  const accusedChoices = institutionUsers.filter(
    (person) => person.userAccountId === accused || person.displayName.toLowerCase().includes(personQuery.trim().toLowerCase()),
  );

  useEffect(() => {
    if (!tenantId || !institutionId) return;
    let active = true;
    userManagementService
      .listUsers(tenantId, { scopeType: "INSTITUTION", institutionId })
      .then((r) => {
        if (active) setInstitutionUsers(r.data?.users ?? []);
      })
      .catch(() => {
        if (active) setInstitutionUsers([]);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId.trim() || mode !== "review" || !canView) return;
    setListState("loading");
    setListError("");
    try {
      setCases((await governanceApi.grievances(tenantId, institutionId)) ?? []);
      setListState("ready");
    } catch (e) {
      setListError(notify.formError(e, "The cases could not be loaded. Check your connection and try again."));
      setListState("error");
    }
  }, [tenantId, institutionId, mode, canView, notify]);

  useEffect(() => {
    setCases([]);
    // Keep a case opened from a notification: it is what chose this institution.
    setSelected((current) => (current && current.institutionId === institutionId ? current : null));
    setListState("idle");
  }, [institutionId]);

  // The queue shows as soon as the institution is chosen; the button only refreshes it.
  useEffect(() => {
    void load();
  }, [load]);

  /** Runs one write. Clears the old error first and shows a failure inline above the forms. */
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

  async function escalateOverdue() {
    if (!institutionId) return;
    const ok = await confirm({
      title: "Escalate overdue cases?",
      message: "Every overdue case in this institution moves up to the next authority. This cannot be undone.",
      confirmLabel: "Escalate cases",
    });
    if (!ok) return;
    await run(async () => {
      const result = await governanceApi.escalateOverdueGrievances(tenantId!, institutionId);
      notify.success(result.message);
      await load();
    }, "The overdue cases could not be escalated. Ask your Admin to check your access, then try again.");
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    await run(async () => {
      setReceipt(await governanceApi.submitGrievance(tenantId!, { institutionId, category, details, accusedUserId: accused || null, anonymous }));
      setDetails("");
      notify.success("Your grievance was received.");
    }, "The grievance could not be submitted. Check the institution and details, then try again.");
  }

  const openCase = useCallback(async (caseId: string): Promise<GrievanceCase | null> => {
    if (!tenantId) return null;
    setBusy(true);
    setFormError("");
    try {
      const [d, history, hearingRows, files] = await Promise.all([
        governanceApi.grievance(tenantId, caseId),
        governanceApi.grievanceActions(tenantId, caseId),
        governanceApi.grievanceHearings(tenantId, caseId),
        canViewEvidence ? governanceApi.grievanceEvidence(tenantId, caseId) : Promise.resolve([]),
      ]);
      setSelected(d);
      setActions(history);
      setHearings(hearingRows);
      setEvidence(files);
      requestAnimationFrame(() => casePanel.current?.scrollIntoView?.({ block: "start", behavior: "smooth" }));
      return d;
    } catch (e) {
      setSelected(null);
      setFormError(notify.formError(e, "This case is not available to your role. Only authorised committee members can open confidential cases."));
      return null;
    } finally {
      setBusy(false);
    }
  }, [tenantId, canViewEvidence, notify]);

  // A notification links here with ?case=<id>. The server still decides whether this person may read it.
  const linkedCaseId = useSearchParams()[0].get("case") ?? "";
  const { key: locationKey } = useLocation();
  const casePanel = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!linkedCaseId || mode !== "review" || !canView) return;
    let active = true;
    void openCase(linkedCaseId).then((opened) => {
      if (!active || !opened) return;
      setInstitutionId(opened.institutionId);
      casePanel.current?.scrollIntoView?.({ block: "start" });
      casePanel.current?.focus({ preventScroll: true });
    });
    return () => {
      active = false;
    };
  }, [linkedCaseId, locationKey, mode, canView, openCase]);

  async function assign() {
    if (!selected) return;
    await run(async () => {
      setSelected(await governanceApi.assignGrievance(tenantId!, selected.grievanceCaseId, { investigatorUserId: investigator, notes }));
      notify.success("The investigator was assigned.");
      await openCase(selected.grievanceCaseId);
      await load();
    }, "The investigator could not be assigned. Check the chosen staff member and try again.");
  }

  async function hearing() {
    if (!selected) return;
    await run(async () => {
      setSelected(
        await governanceApi.scheduleHearing(tenantId!, selected.grievanceCaseId, {
          hearingAt: new Date(hearingAt).toISOString(),
          notes,
          noticeFileId: null,
        }),
      );
      notify.success("The hearing was scheduled. Tell the people who need to attend.");
      await openCase(selected.grievanceCaseId);
      await load();
    }, "The hearing could not be scheduled. Check the date and try again.");
  }

  async function minutes(value: string) {
    if (!selected) return;
    await run(async () => {
      await governanceApi.recordMinutes(tenantId!, selected.grievanceCaseId, { notes: value, minutesFileId: null });
      setActions(await governanceApi.grievanceActions(tenantId!, selected.grievanceCaseId));
      setHearings(await governanceApi.grievanceHearings(tenantId!, selected.grievanceCaseId));
      notify.success("The hearing minutes were saved.");
      setMinutesOpen(false);
    }, "The hearing minutes were not saved. Check the notes and try again.");
  }

  async function upload() {
    if (!selected || !file) return;
    await run(async () => {
      await governanceApi.uploadGrievanceEvidence(tenantId!, selected.grievanceCaseId, file);
      setEvidence(await governanceApi.grievanceEvidence(tenantId!, selected.grievanceCaseId));
      setActions(await governanceApi.grievanceActions(tenantId!, selected.grievanceCaseId));
      setFile(null);
      notify.success("The evidence was uploaded. Wait for the safety scan before you rely on it.");
    }, "The evidence was not uploaded. Check the file type and size, then try again.");
  }

  async function download(fileId: string) {
    await run(async () => {
      const r = await api.get<Blob>(`/tenants/${tenantId}/files/${fileId}/download`, { responseType: "blob" });
      const u = URL.createObjectURL(r.data);
      const a = document.createElement("a");
      a.href = u;
      a.download = `grievance-evidence${fileExtension(r.data.type)}`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(u), 1000);
    }, "You cannot download this evidence. Ask your Admin to check your committee role.");
  }

  async function resolve(outcome: "RESOLVED" | "DISMISSED") {
    if (!selected) return;
    const reason = await ask(
      outcome === "RESOLVED"
        ? { title: "Resolve this case", description: "Say how it was resolved. The outcome is recorded in the case history.", label: "How it was resolved", confirmLabel: "Resolve case" }
        : { title: "Dismiss this case", description: "Say why it is being dismissed. The reason is recorded in the case history.", label: "Reason for dismissing", confirmLabel: "Dismiss case", confirmTone: "danger" },
    );
    if (!reason) return;
    await run(async () => {
      setSelected(await governanceApi.resolveGrievance(tenantId!, selected.grievanceCaseId, { outcome, notes: reason.trim() }));
      notify.success(outcome === "RESOLVED" ? "The case was resolved." : "The case was dismissed.");
      await openCase(selected.grievanceCaseId);
      await load();
    }, "The case was not closed. Check the reason and try again.");
  }

  async function penalty() {
    if (!selected) return;
    const p = await ask({ title: "Issue a penalty", description: "Describe the penalty or corrective action. You will add the decision notes next.", label: "Penalty or corrective action", confirmLabel: "Next" });
    if (!p) return;
    const n = await ask({ title: "Add the decision notes", description: "Explain how this decision was reached. It is kept in the confidential case record.", label: "Decision notes", confirmLabel: "Issue penalty", confirmTone: "danger" });
    if (!n) return;
    await run(async () => {
      await governanceApi.issuePenalty(tenantId!, selected.grievanceCaseId, { penalty: p.trim(), notes: n.trim() });
      setActions(await governanceApi.grievanceActions(tenantId!, selected.grievanceCaseId));
      notify.success("The penalty was recorded in the case history.");
    }, "The penalty was not recorded. Check the details and try again.");
  }

  if (!tenantId) {
    return (
      <div className="app-page">
        <SkeletonText lines={3} />
      </div>
    );
  }

  if (mode === "submit") {
    const blockReason = !canSubmit
      ? "You do not have permission to submit a grievance."
      : noInstitution
        ? "Choose an institution first."
        : !details.trim()
          ? "Describe your concern first."
          : "";
    return (
      <div className="app-page">
        {dialog}
        <PageHeader
          title="Raise a grievance"
          description="Raise a complaint in confidence, with your name or anonymously. You will receive a receipt as proof of submission. To protect privacy, only the authorised committee can see the case."
        />
        {!canSubmit && <Notice tone="warning">You do not have permission to submit a grievance. Ask your Admin for access.</Notice>}
        {formError && <Notice tone="danger">{formError}</Notice>}
        <Panel title="Submit grievance">
          <Form className="space-y-3" onSubmit={submit}>
            <InstitutionPicker id="grievance-submit-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
            <SelectField id="grievance-category" label="Category" value={category} onChange={(e) => setCategory(e.target.value)} options={CATEGORY_OPTIONS} />
            {institutionUsers.length > 10 && (
              <SearchBox value={personQuery} onChange={setPersonQuery} label="Find the accused person" placeholder="Type part of a name" />
            )}
            <SelectField
              id="grievance-accused"
              label="Accused person (optional)"
              value={accused}
              onChange={(e) => setAccused(e.target.value)}
              options={[{ value: "", label: "Not recorded" }, ...accusedChoices.map((person) => ({ value: person.userAccountId, label: `${person.displayName} (${PERSON_KIND[person.userType] ?? "Other"})` }))]}
            />
            <CheckboxField id="grievance-anonymous" label="Submit anonymously" checked={anonymous} onChange={(e) => setAnonymous(e.target.checked)} />
            <TextAreaField id="grievance-details" label="Details" required maxLength={10000} value={details} onChange={(e) => setDetails(e.target.value)} />
            <div className="flex flex-wrap items-center gap-3">
              <Button type="submit" busy={busy} disabled={Boolean(blockReason)}>
                Submit confidential grievance
              </Button>
              {blockReason && <span className="text-sm text-[var(--color-text-muted)]">{blockReason}</span>}
            </div>
          </Form>
        </Panel>
        {receipt && (
          <Panel title="Submission receipt">
            <div className="flex flex-wrap items-center gap-3">
              <p className="font-semibold">{receipt.caseNumber}</p>
              <Button
                size="sm"
                variant="secondary"
                onClick={() => {
                  void navigator.clipboard?.writeText(receipt.caseNumber).then(() => notify.success("Receipt number copied."));
                }}
              >
                Copy receipt number
              </Button>
            </div>
            <p className="text-sm">
              {statusLabel(receipt.status)} · {formatReceiptTime(receipt.submittedAt)}
            </p>
            <p className="mt-2 text-sm text-[var(--color-text-muted)]">
              Keep this receipt number for follow-up. It does not grant access to case details. If you need help, contact EDU 360 support from the Support page.
            </p>
          </Panel>
        )}
      </div>
    );
  }

  return (
    <div className="app-page">
      {dialog}
      {confirmDialog}
      <PageHeader
        title="Grievance cases"
        description={`Manage confidential grievance cases. Review each case, assign it, schedule hearings, keep the evidence and record the final decision. Only authorised members of the complaints committee can open these cases. Late cases go to the ${authorityLabel}.`}
      />
      {!canView && (
        <Notice tone="warning">
          You do not have permission to view confidential grievance cases. Ask your Admin to grant the committee role you need.
        </Notice>
      )}
      {formError && <Notice tone="danger">{formError}</Notice>}

      <Panel title="Institution case queue">
        <div className="flex flex-wrap items-end gap-2">
          <div className="min-w-0 flex-1 basis-60">
            <InstitutionPicker id="grievance-review-institution" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
          </div>
          <Button variant="secondary" onClick={() => void load()} busy={listState === "loading"} disabled={noInstitution}>
            Refresh cases
          </Button>
          {canAssign && (
            <Button variant="secondary" onClick={() => void escalateOverdue()} busy={busy} disabled={noInstitution}>
              Escalate overdue cases
            </Button>
          )}
        </div>
        {noInstitution && <p className="mt-2 text-sm text-[var(--color-text-muted)]">Choose an institution to load its cases.</p>}
        <div className="mt-3">
          {listState === "loading" && <SkeletonText lines={4} />}
          {listState === "error" && <ErrorState message={listError} action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />}
          {listState === "ready" && cases.length === 0 && (
            <EmptyState title="No cases in this queue" description="Check that the right institution is selected and that your committee role is active." />
          )}
          {listState === "ready" && cases.length > 0 && (
            <ul className="space-y-2">
              {cases.map((c) => (
                <li key={c.grievanceCaseId}>
                  <button
                    type="button"
                    onClick={() => void openCase(c.grievanceCaseId)}
                    aria-current={selected?.grievanceCaseId === c.grievanceCaseId ? "true" : undefined}
                    className="block w-full rounded-lg border border-[var(--color-border)] aria-[current=true]:border-[var(--color-focus)] aria-[current=true]:bg-[var(--color-bg-subtle)] p-3 text-left hover:bg-[var(--color-bg-subtle)] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[var(--color-focus)]"
                  >
                    <b>{c.caseNumber}</b>
                    <span className="ml-3 text-xs">{statusLabel(c.status)}</span>
                    <p className="text-sm text-[var(--color-text-muted)]">
                      {categoryLabel(c.category)} · {formatReceiptTime(c.submittedAt)}
                    </p>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      </Panel>

      <div ref={casePanel} tabIndex={-1} className="focus:outline-none">
      {selected && (
        <Panel title={`Case ${selected.caseNumber}`} description="Case details are shown only to authorised committee members.">
          {closed && (
            <p className="mb-3 text-sm text-[var(--color-text-muted)]">This case is closed, so it cannot be changed.</p>
          )}
          <div className="grid gap-2 text-sm md:grid-cols-2">
            <p>Category: {categoryLabel(selected.category)}</p>
            <p>Status: {statusLabel(selected.status)}</p>
            <p>Accused: {selected.accusedUserId ? personName(selected.accusedUserId) : "Not recorded"}</p>
            <p>Assigned to: {selected.assignedToUserId ? personName(selected.assignedToUserId) : "Nobody yet"}</p>
            <p>Next hearing: {selected.nextHearingAt ? formatReceiptTime(selected.nextHearingAt) : "Not scheduled"}</p>
          </div>
          <p className="mt-3 whitespace-pre-wrap break-words rounded bg-[var(--color-bg-subtle)] p-3 text-sm">{selected.details}</p>

          <section className="mt-4 border-t border-[var(--color-border)] pt-3">
            <h3 className="font-semibold">Confidential case history</h3>
            <ol className="mt-2 space-y-2">
              {actions.map((a) => (
                <li key={a.actionId} className="rounded border border-[var(--color-border)] p-3 text-sm">
                  <div className="flex flex-wrap justify-between gap-2">
                    <b>{actionLabel(a.actionType)}</b>
                    <time className="text-xs text-[var(--color-text-muted)]">{new Date(a.actionAt).toLocaleString()}</time>
                  </div>
                  <p className="mt-1 whitespace-pre-wrap break-words">{a.actionNotes}</p>
                  {a.penalty && <p className="mt-1 font-medium">Penalty: {a.penalty}</p>}
                </li>
              ))}
              {actions.length === 0 && <li className="text-sm text-[var(--color-text-muted)]">No actions have been recorded yet. The committee can add the next step.</li>}
            </ol>
          </section>

          <section className="mt-4 border-t border-[var(--color-border)] pt-3">
            <h3 className="font-semibold">Hearing schedule and minutes</h3>
            <ol className="mt-2 space-y-2">
              {hearings.map((h) => (
                <li key={h.hearingId} className="rounded border border-[var(--color-border)] p-3 text-sm">
                  <div className="flex flex-wrap justify-between gap-2">
                    <b>{hearingStatusLabel(h.status)}</b>
                    <time className="text-xs text-[var(--color-text-muted)]">{new Date(h.hearingAt).toLocaleString()}</time>
                  </div>
                  <p className="mt-1 whitespace-pre-wrap break-words">{h.hearingNotes}</p>
                  {h.minutesNotes && (
                    <div className="mt-2 rounded bg-[var(--color-bg-subtle)] p-2">
                      <b>Minutes</b>
                      <p className="whitespace-pre-wrap break-words">{h.minutesNotes}</p>
                    </div>
                  )}
                </li>
              ))}
              {hearings.length === 0 && <li className="text-sm text-[var(--color-text-muted)]">No hearing is scheduled yet. An authorised committee member can schedule one.</li>}
            </ol>
          </section>

          {canAssign && !closed && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Assign investigator</h3>
              <StaffPicker id="grievance-investigator" label="Investigator" valueKind="user" tenantId={tenantId} required value={investigator} onChange={(id) => setInvestigator(id)} />
              <TextField id="grievance-assign-notes" label="Assignment notes" value={notes} onChange={(e) => setNotes(e.target.value)} />
              <div className="flex flex-wrap items-center gap-3">
                <Button size="sm" onClick={() => void assign()} busy={busy} disabled={!investigator.trim()}>
                  Assign
                </Button>
                {!investigator.trim() && <span className="text-sm text-[var(--color-text-muted)]">Choose an investigator first.</span>}
              </div>
            </section>
          )}
          {canHearing && !closed && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Hearing</h3>
              <DateTimeField id="grievance-hearing-at" label="Hearing date and time" value={hearingAt} onChange={(e) => setHearingAt(e.target.value)} />
              <TextField id="grievance-hearing-notes" label="Hearing notice or notes" value={notes} onChange={(e) => setNotes(e.target.value)} />
              <div className="flex flex-wrap items-center gap-2">
                <Button size="sm" onClick={() => void hearing()} busy={busy} disabled={!hearingAt || !notes.trim()}>
                  Schedule
                </Button>
                <Button size="sm" variant="secondary" onClick={() => setMinutesOpen(true)}>
                  Record minutes
                </Button>
                {(!hearingAt || !notes.trim()) && <span className="text-sm text-[var(--color-text-muted)]">Add a date and notes to schedule.</span>}
              </div>
            </section>
          )}
          {canUpload && !closed && (
            <section className="mt-4 space-y-2 border-t border-[var(--color-border)] pt-3">
              <h3 className="font-semibold">Evidence</h3>
              <FileInput id="grievance-evidence-file" label="Evidence file" accept=".pdf,.png,.jpg,.jpeg" hint="PDF, PNG or JPG." onChange={(files) => setFile(files[0] ?? null)} />
              <div className="flex flex-wrap items-center gap-3">
                <Button size="sm" onClick={() => void upload()} busy={busy} disabled={!file}>
                  Upload evidence
                </Button>
                {!file && <span className="text-sm text-[var(--color-text-muted)]">Choose a file first.</span>}
              </div>
            </section>
          )}
          {canViewEvidence && (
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
          {canResolve && !closed && (
            <section className="mt-4 flex flex-wrap gap-2 border-t border-[var(--color-border)] pt-3">
              <Button size="sm" variant="secondary" onClick={() => void penalty()} busy={busy}>
                Record penalty
              </Button>
              <Button size="sm" onClick={() => void resolve("RESOLVED")} busy={busy}>
                Resolve
              </Button>
              <Button size="sm" variant="danger" onClick={() => void resolve("DISMISSED")} busy={busy}>
                Dismiss
              </Button>
            </section>
          )}
        </Panel>
      )}
      </div>
      <HearingMinutesModal isOpen={minutesOpen} onClose={() => setMinutesOpen(false)} onSave={(n) => void minutes(n)} busy={busy} />
    </div>
  );
}

function categoryLabel(value: string): string {
  const labels: Record<string, string> = { GENERAL: "General concern", HARASSMENT: "Harassment", DISCRIMINATION: "Discrimination", ACADEMIC_MISCONDUCT: "Academic misconduct" };
  return labels[value] ?? "Other concern";
}
/** A readable local date and time, such as "2 Dec 2026, 10:30 am", instead of a raw ISO timestamp. */
function formatReceiptTime(value: string): string {
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? value : parsed.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}
function statusLabel(value: string): string {
  const labels: Record<string, string> = { SUBMITTED: "Submitted", UNDER_REVIEW: "Under review", UNDER_INVESTIGATION: "Under investigation", HEARING_SCHEDULED: "Hearing scheduled", ESCALATED: "Escalated", RESOLVED: "Resolved", DISMISSED: "Dismissed" };
  return labels[value] ?? "Case update";
}
function hearingStatusLabel(value: string): string {
  const labels: Record<string, string> = { SCHEDULED: "Scheduled", COMPLETED: "Completed", CANCELLED: "Cancelled", PENDING: "Pending" };
  return labels[value] ?? "Hearing update";
}
function actionLabel(value: string): string {
  const labels: Record<string, string> = {
    ASSIGNED: "Investigator assigned",
    INVESTIGATION_STARTED: "Investigation started",
    HEARING_SCHEDULED: "Hearing scheduled",
    NOTICE_ISSUED: "Notice issued",
    MINUTES_RECORDED: "Hearing minutes recorded",
    PENALTY_ISSUED: "Penalty issued",
    RESOLVED: "Case resolved",
    DISMISSED: "Case dismissed",
    ESCALATED: "Escalated for overdue review",
  };
  return labels[value] ?? "Case update";
}
/** The server does not let the browser read the file name, so give the download the right ending. */
function fileExtension(type: string): string {
  return ({ "application/pdf": ".pdf", "image/png": ".png", "image/jpeg": ".jpg" } as Record<string, string>)[type] ?? "";
}
