import { useCallback, useEffect, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Link } from "react-router-dom";
import { Badge, Button, DataTable, EmptyState, ErrorState, Notice, PageHeader, Panel, SelectField, SkeletonCard, SkeletonText, Tabs, TextField, humanizeStatus } from "../../../design-system/components";
import { API_ERROR_TEXT, getApiErrorMessage } from "../../../lib/apiErrors";
import { useConfirm } from "../../../hooks";
import { CurrentLateFeeRule } from "../components/CurrentLateFeeRule";
import { FeeHandoverPanel } from "../components/FeeHandoverPanel";
import { FeeSetupWizard, type WizardResult } from "../components/FeeSetupWizard";
import { money, plainStatus } from "../lib/feeText";
import { formatDay } from "../../../utils/dateUtils";

type Choice = { id: string; name: string; programId?: string; programName?: string; programYearName?: string; versionNo?: number; effectiveFrom?: string; startDate?: string; penaltyPolicyNote?: string };
type Institution = { institutionId: string; name: string; institutionType: "SCHOOL" | "COLLEGE" };
type PolicyRule = { feePolicyId: string; feeHeadId: string; feeHeadName: string; minAmount: number | string; maxAmount: number | string; prorationMode: string };
type Setup = { institution: { name: string; institutionType: "SCHOOL" | "COLLEGE" }; academicYears: Choice[]; classes?: Choice[]; programs?: Choice[]; programYears?: Choice[]; semesters?: Choice[]; feeHeads: Choice[]; feePolicies: Choice[]; feeHeadRules?: PolicyRule[] };
type Structure = { feeStructureId: string; className?: string; programName?: string; programYearName?: string; semesterName?: string; academicYearName?: string; feePolicyName?: string; versionNo: number; status: string; totalAmount: number; installmentCount: number };

type Preview = { eligibleStudents: number; totalPerStudent: number; installmentCount: number };

const errorMessage = (e: unknown, fallback: string) => {
  const message = getApiErrorMessage(e);
  // A generic or catch-all message says nothing useful; our own sentence for this step does.
  return message === API_ERROR_TEXT.generic || /business rule constraint/i.test(message) ? fallback : message;
};
const labelOf = (item: Structure) => item.className || [item.programName, item.semesterName || item.programYearName].filter(Boolean).join(" · ") || "Academic scope";

export default function FeeStructureManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<Institution[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [setup, setSetup] = useState<Setup | null>(null);
  const [structures, setStructures] = useState<Structure[]>([]);
  const [policyId, setPolicyId] = useState("");
  const [policyName, setPolicyName] = useState("");
  const [policyNote, setPolicyNote] = useState("");
  const [editPolicyName, setEditPolicyName] = useState("");
  const [editPolicyNote, setEditPolicyNote] = useState("");
  const [policyRules, setPolicyRules] = useState<PolicyRule[]>([]);
  const [showNewPolicy, setShowNewPolicy] = useState(false);
  const [assignmentPreviews, setAssignmentPreviews] = useState<Record<string, Preview>>({});
  const [report, setReport] = useState<Array<Record<string, unknown>>>([]);
  const [dues, setDues] = useState<Array<Record<string, unknown>>>([]);
  const [reportsLoaded, setReportsLoaded] = useState({ daily: false, dues: false });
  const [reportsTried, setReportsTried] = useState(false);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [loading, setLoading] = useState(Boolean(tenantId));
  const [institutionsFailed, setInstitutionsFailed] = useState(false);
  const [institutionsTry, setInstitutionsTry] = useState(0);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [approvalBlocked, setApprovalBlocked] = useState("");
  const [busyAssignment, setBusyAssignment] = useState("");
  const [tab, setTab] = useState("structures");
  const [creating, setCreating] = useState(false);
  const { confirm, dialog: confirmDialog } = useConfirm();

  const selectedPolicy = setup?.feePolicies.find((p) => p.id === policyId);

  const loadOptions = useCallback(async (id: string, resetSelection = false, preferredPolicyId?: string) => {
    if (!tenantId || !id) return;
    const response = await api.get<Setup>("/tenants/" + tenantId + "/fee-setup/options", { params: { institutionId: id } });
    setSetup(response.data);
    if (resetSelection) {
      const nextPolicyId = preferredPolicyId && response.data.feePolicies.some((p) => p.id === preferredPolicyId)
        ? preferredPolicyId : response.data.feePolicies[0]?.id || "";
      setPolicyId(nextPolicyId);
    } else if (preferredPolicyId && response.data.feePolicies.some((p) => p.id === preferredPolicyId)) {
      setPolicyId(preferredPolicyId);
    }
  }, [tenantId]);

  const loadStructures = useCallback(async (id: string) => {
    if (!tenantId || !id) return;
    const response = await api.get<Structure[]>("/tenants/" + tenantId + "/fee-structures", { params: { institutionId: id } });
    setStructures(response.data);
    // For every approved structure, find out at once how many students still need invoices,
    // so the list can say "Create invoices for 42 students" without an extra click.
    const live = response.data.filter((item) => item.status === "LIVE");
    const previews = await Promise.all(live.map((item) =>
      api.get<Preview>("/tenants/" + tenantId + "/fee-structures/" + item.feeStructureId + "/assignment-preview")
        .then((r) => [item.feeStructureId, r.data] as const).catch(() => null)));
    setAssignmentPreviews(Object.fromEntries(previews.filter((p): p is readonly [string, Preview] => Boolean(p?.[1]))));
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    setLoading(true);
    setInstitutionsFailed(false);
    void api.get<Institution[]>("/tenants/" + tenantId + "/fee-setup/institutions")
      .then(async ({ data }) => {
        if (!active) return;
        setInstitutions(data);
        if (data.length) {
          setInstitutionId(data[0].institutionId);
          await Promise.all([loadOptions(data[0].institutionId, true), loadStructures(data[0].institutionId)]);
        }
      })
      .catch((e) => { if (active) { setInstitutionsFailed(true); setError(errorMessage(e, "We could not load your institutions. Check your finance access or contact your administrator.")); } })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, loadOptions, loadStructures, institutionsTry]);

  useEffect(() => {
    const p = setup?.feePolicies.find((item) => item.id === policyId);
    setEditPolicyName(p?.name || "");
    setEditPolicyNote(p?.penaltyPolicyNote || "");
    setPolicyRules((setup?.feeHeadRules || []).filter((rule) => rule.feePolicyId === policyId)
      .map((rule) => ({ ...rule, minAmount: String(rule.minAmount), maxAmount: String(rule.maxAmount) })));
  }, [policyId, setup]);

  async function changeInstitution(id: string) {
    setInstitutionId(id); setSetup(null); setStructures([]); setLoading(true); setError(""); setNotice("");
    try { await Promise.all([loadOptions(id, true), loadStructures(id)]); }
    catch (e) { setError(errorMessage(e, "This institution's fee options are unavailable for your role. Contact your institution administrator.")); }
    finally { setLoading(false); }
  }

  async function createStandardPolicy() {
    if (!tenantId || !institutionId) return;
    setSaving(true); setError(""); setNotice("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-policies/standard", { institutionId, effectiveFrom: null });
      await loadOptions(institutionId, false, result.data.id);
      setPolicyId(result.data.id);
      setNotice(result.data.created
        ? "Standard fee policy created with Tuition, Development, Library and Examination fee heads. You can edit its name and note below."
        : "An existing standard fee policy is available. You can select and edit it below.");
    } catch (e) { setError(errorMessage(e, "The standard policy was not created. Nothing was changed; check your access or contact your institution administrator.")); }
    finally { setSaving(false); }
  }

  async function createPolicy() {
    if (!tenantId || !institutionId || !policyName.trim()) return;
    setSaving(true); setError(""); setNotice("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-policies", {
        institutionId, name: policyName.trim(), effectiveFrom: null, penaltyPolicyNote: policyNote || null,
      });
      await loadOptions(institutionId, false, result.data.id); setPolicyId(result.data.id); setShowNewPolicy(false); setPolicyName("");
      setNotice("Fee policy created. Select it from the policy list for your next draft; contact your finance administrator if its default ranges need changing.");
    } catch (e) { setError(errorMessage(e, "Policy was not created. Check the name and your permissions; contact your finance administrator if it continues.")); }
    finally { setSaving(false); }
  }

  async function savePolicy() {
    if (!tenantId || !institutionId || !policyId || !editPolicyName.trim()) return;
    if (policyRules.some((rule) => !Number.isFinite(Number(rule.minAmount)) || !Number.isFinite(Number(rule.maxAmount))
      || Number(rule.minAmount) < 0 || Number(rule.maxAmount) < Number(rule.minAmount))) {
      setError("Each fee head needs a valid minimum and a maximum not lower than the minimum. Nothing was saved; correct the amounts and contact your finance administrator if the issue continues.");
      return;
    }
    setSaving(true); setError(""); setNotice("");
    try {
      await api.put("/tenants/" + tenantId + "/fee-policies/" + policyId, {
        institutionId, name: editPolicyName.trim(), effectiveFrom: selectedPolicy?.effectiveFrom || null,
        penaltyPolicyNote: editPolicyNote || null,
        headRules: policyRules.map((rule) => ({
          feeHeadId: rule.feeHeadId, minAmount: Number(rule.minAmount), maxAmount: Number(rule.maxAmount),
          prorationMode: rule.prorationMode,
        })),
      });
      await loadOptions(institutionId, false, policyId);
      setNotice("Fee policy updated. Submitted fee structures remain frozen; the updated ranges apply to future drafts. Contact your finance administrator if a policy exception is needed.");
    } catch (e) { setError(errorMessage(e, "Policy could not be updated. Check your access and contact your administrator if needed.")); }
    finally { setSaving(false); }
  }

  async function submit(id: string) {
    if (!tenantId || saving) return;
    setSaving(true); setError(""); setNotice(""); setApprovalBlocked("");
    try {
      const ready = await api.get("/tenants/" + tenantId + "/fee-structures/" + id + "/approval-readiness");
      if (!ready.data.canSubmit) {
        setApprovalBlocked("Fees need a second person to approve. Add your Principal or Management under Users, then come back and press Send for approval.");
        return;
      }
      const go = await confirm({
        title: "Send these fees for approval?",
        message: "Once sent, they cannot be changed. To change them you set up a new version.",
        confirmLabel: "Yes, send it",
        confirmTone: "primary",
      });
      if (!go) return;
      await api.post("/tenants/" + tenantId + "/fee-structures/" + id + "/submit");
      setNotice("Sent for approval. A second person checks it in Approvals; you cannot approve your own request. "
        + (ready.data.approverPendingSignIn ? ready.data.message : "Contact your Principal or Management if approval is delayed."));
      await loadStructures(institutionId);
    } catch (e) { setError(errorMessage(e, "The structure was not submitted. Check its status and your permissions, then contact your institution administrator.")); }
    finally { setSaving(false); }
  }

  async function previewAssignment(id: string) {
    if (!tenantId) return;
    setBusyAssignment(id);
    try {
      const result = await api.get("/tenants/" + tenantId + "/fee-structures/" + id + "/assignment-preview");
      setAssignmentPreviews((old) => ({ ...old, [id]: result.data }));
    } catch (e) { setError(errorMessage(e, "Student count could not be loaded. No assignments were created; check access and retry, then contact your Accountant if it continues.")); }
    finally { setBusyAssignment(""); }
  }

  async function assignAll(id: string) {
    if (!tenantId || !assignmentPreviews[id]) return;
    const students = assignmentPreviews[id].eligibleStudents;
    const go = await confirm({
      title: "Create invoices for these students?",
      message: `This creates invoices for ${students} eligible ${students === 1 ? "student" : "students"}. Repeating it never creates duplicates.`,
      confirmLabel: "Create invoices",
      confirmTone: "primary",
    });
    if (!go) return;
    setBusyAssignment(id); setError(""); setNotice("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-structures/" + id + "/assign-all");
      setNotice("Assignment complete: " + result.data.enrollmentsAssigned + " new student assignments and " +
        result.data.invoicesCreated + (Number(result.data.invoicesCreated) === 1 ? " invoice" : " invoices") + " created. Repeating this action creates no duplicates.");
      setAssignmentPreviews((old) => ({ ...old, [id]: { ...old[id], eligibleStudents: 0 } }));
    } catch (e) { setError(errorMessage(e, "Assignments were not completed. Existing records remain unchanged; refresh the preview and contact your Accountant if this continues.")); }
    finally { setBusyAssignment(""); }
  }

  /** Create invoices for every approved structure that still has students without them. */
  async function assignAllApproved() {
    if (!tenantId) return;
    const ready = structures.filter((s) => s.status === "LIVE" && (assignmentPreviews[s.feeStructureId]?.eligibleStudents || 0) > 0);
    const students = ready.reduce((sum, s) => sum + assignmentPreviews[s.feeStructureId].eligibleStudents, 0);
    if (!ready.length) return;
    const go = await confirm({
      title: "Create invoices for all approved fees?",
      message: `This creates invoices for ${students} ${students === 1 ? "student" : "students"} in ${ready.length} ${ready.length === 1 ? "class" : "classes"}. Repeating it never creates duplicates.`,
      confirmLabel: "Create invoices",
      confirmTone: "primary",
    });
    if (!go) return;
    setBusyAssignment("ALL"); setError(""); setNotice("");
    let invoices = 0;
    const failed: string[] = [];
    for (const item of ready) {
      try {
        const result = await api.post("/tenants/" + tenantId + "/fee-structures/" + item.feeStructureId + "/assign-all");
        invoices += Number(result.data.invoicesCreated) || 0;
        setAssignmentPreviews((old) => ({ ...old, [item.feeStructureId]: { ...old[item.feeStructureId], eligibleStudents: 0 } }));
      } catch { failed.push(labelOf(item)); }
    }
    setBusyAssignment("");
    if (invoices || !failed.length) setNotice(`${invoices} ${invoices === 1 ? "invoice" : "invoices"} created. Students and parents can now see and pay them.`);
    if (failed.length) setError(`Invoices were not created for ${failed.join(", ")}. Try again from that row.`);
  }

  function wizardDone(result: WizardResult) {
    setCreating(false); setError(""); setApprovalBlocked("");
    if (result.approvalBlocked) {
      setApprovalBlocked(`${result.saved} saved but not sent: fees need a second person to approve.`);
    } else {
      setNotice(`${result.sent} sent for approval. A second person checks them in Approvals; after that you can create the invoices here.`
        + (result.signInMessage ? " " + result.signInMessage : ""));
    }
    void loadStructures(institutionId);
  }

  async function loadReports() {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError(""); setReportsLoaded({ daily: false, dues: false }); setReportsTried(true);
    // FN-50: each report loads on its own. A report that fails shows its error, never a false "nothing due".
    const params = { institutionId, from: from || undefined, to: to || undefined };
    const [r, d] = await Promise.allSettled([
      api.get("/tenants/" + tenantId + "/fee-reports/daily", { params }),
      api.get("/tenants/" + tenantId + "/fee-reports/dues", { params: { institutionId } }),
    ]);
    if (r.status === "fulfilled") setReport(r.value.data); else setReport([]);
    if (d.status === "fulfilled") setDues(d.value.data); else setDues([]);
    setReportsLoaded({ daily: r.status === "fulfilled", dues: d.status === "fulfilled" });
    const failed = r.status === "rejected" ? r.reason : d.status === "rejected" ? d.reason : null;
    if (failed) setError(errorMessage(failed, "Reports could not be loaded. Check ledger-report access and contact your finance administrator."));
    setLoading(false);
  }

  async function exportCsv() {
    if (!tenantId || !institutionId) return;
    try {
      const result = await api.get("/tenants/" + tenantId + "/fee-reports/daily.csv", {
        params: { institutionId, from: from || undefined, to: to || undefined }, responseType: "blob",
      });
      const url = URL.createObjectURL(result.data);
      const link = document.createElement("a"); link.href = url; link.download = "fee-collection.csv"; link.click();
      URL.revokeObjectURL(url);
    } catch (e) { setError(errorMessage(e, "CSV export failed. Refresh the report and retry; contact your finance administrator if the problem continues.")); }
  }

  const policyReady = Boolean(setup);
  const readyToInvoice = structures.filter((s) => s.status === "LIVE" && (assignmentPreviews[s.feeStructureId]?.eligibleStudents || 0) > 0);
  const readyStudents = readyToInvoice.reduce((sum, s) => sum + assignmentPreviews[s.feeStructureId].eligibleStudents, 0);
  return (
    <div className="app-page">
      <PageHeader title="Fees"
        description="Three steps: type the fees for each class, a second person approves them, then create the invoices for students."
        actions={<Button onClick={() => setCreating(true)} disabled={!policyReady}>Set up fees</Button>} />
      {!policyReady && !loading && institutions.length > 0 && <p className="eds-field__hint">Choose an institution to set up fees.</p>}
      {institutions.length > 0 && (
        <div className="app-fee-toolbar">
          <SelectField autoSingle id="fee-institution" label="Institution" required value={institutionId} onChange={(e) => void changeInstitution(e.target.value)}>
            <option value="">Choose an institution</option>
            {institutions.map((i) => <option key={i.institutionId} value={i.institutionId}>{i.name} · {i.institutionType === "SCHOOL" ? "School" : "College"}</option>)}
          </SelectField>
        </div>
      )}
      {loading && tab !== "structures" && !error && (
        <div role="status" aria-label="Loading institutions and fee setup">
          <SkeletonCard><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={3} height="0.875rem" /></SkeletonCard>
        </div>
      )}
      {!loading && institutionsFailed && !institutions.length && (
        <ErrorState title="Institutions did not load" message="We could not reach the server to load your institutions. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={() => { setError(""); setInstitutionsTry((n) => n + 1); }}>Retry</Button>} />
      )}
      {!loading && !(institutionsFailed && !institutions.length) && !institutions.length && <Notice tone="info">No institutions are available for fee setup. Check your institution assignment or contact your administrator.</Notice>}
      {error && <Notice tone="danger">{error}</Notice>}
      {notice && <Notice tone="success">{notice}</Notice>}
      {approvalBlocked && <Notice tone="warning">{approvalBlocked} <Link to="/admin/users" className="underline font-semibold">Open Users</Link>, add a Principal or Management approver, then return here and press Send for approval.</Notice>}

      <Tabs ariaLabel="Fee sections" activeId={tab} onChange={setTab} items={[
        { id: "structures", label: "Class fees", count: structures.length },
        { id: "policy", label: "Fee limits (optional)" },
        { id: "handover", label: "Who handles fees" },
        { id: "reports", label: "Reports" },
      ]} />

      {tab === "structures" && (
        <Panel title="Class fees" description="Once sent for approval, fees cannot be changed. To change them, set up fees again; that makes a new version."
          action={readyToInvoice.length > 0 ? <Button busy={busyAssignment === "ALL"} disabled={Boolean(busyAssignment)} onClick={() => void assignAllApproved()}>
            Create invoices for all approved ({readyStudents} {readyStudents === 1 ? "student" : "students"})</Button> : undefined}>
          {!loading && !structures.length ? (
            <EmptyState title="No fees set up yet" description="Type what each class pays and when, all in one table. It takes a few minutes."
              action={policyReady ? <Button onClick={() => setCreating(true)}>Set up fees</Button> : undefined} />
          ) : (
            <DataTable pagination={false} ariaLabel="Class fees" loading={loading && !structures.length}
              headers={["Class / programme", "Academic year", "Total", "Instalments", "Status", "What to do next"]}>
              {structures.map((item) => {
                const preview = assignmentPreviews[item.feeStructureId];
                const busy = busyAssignment === item.feeStructureId;
                return <tr key={item.feeStructureId}>
                  <td><strong>{labelOf(item)}</strong>{item.versionNo > 1 && <span className="eds-field__hint"> · version {item.versionNo}</span>}</td>
                  <td>{item.academicYearName || "Academic year"}</td>
                  <td>{money(item.totalAmount)}</td>
                  <td>{item.installmentCount}</td>
                  <td><Badge tone={item.status === "LIVE" ? "success" : item.status === "REJECTED" ? "danger" : item.status === "PENDING_APPROVAL" ? "warning" : "neutral"}>{plainStatus(item.status)}</Badge></td>
                  <td>
                    {item.status === "DRAFT" && <Button size="sm" disabled={saving} onClick={() => void submit(item.feeStructureId)}>Send for approval</Button>}
                    {item.status === "PENDING_APPROVAL" && <span className="eds-field__hint">A second person checks it in Approvals.</span>}
                    {item.status === "LIVE" && (!preview
                      ? <Button size="sm" variant="secondary" busy={busy} onClick={() => void previewAssignment(item.feeStructureId)}>Count students</Button>
                      : preview.eligibleStudents > 0
                        ? <Button size="sm" busy={busy} disabled={Boolean(busyAssignment)} onClick={() => void assignAll(item.feeStructureId)}>
                          Create invoices for {preview.eligibleStudents} {preview.eligibleStudents === 1 ? "student" : "students"}</Button>
                        : <span className="eds-field__hint">All students have invoices.</span>)}
                    {item.status === "REJECTED" && <span className="eds-field__hint">Sent back. Set up fees again for this class.</span>}
                    {item.status === "SUPERSEDED" && <span className="eds-field__hint">Nothing to do.</span>}
                  </td>
                </tr>;
              })}
            </DataTable>
          )}
        </Panel>
      )}

      {tab === "policy" && setup && (
        <Panel title="Fee limits (optional)" description="Most schools can skip this. Use it only if Management wants a lowest or highest amount for a fee item; amounts outside the limit are then refused. The standard limits allow any amount.">
          <div className="app-fee-toolbar">
            <SelectField id="fee-policy" label="Fee policy" required value={policyId} onChange={(e) => setPolicyId(e.target.value)}>
              <option value="">Choose a policy</option>
              {setup.feePolicies.map((p) => <option key={p.id} value={p.id}>{p.name} · v{p.versionNo}</option>)}
            </SelectField>
            {setup.feePolicies.length === 0
              ? <Button type="button" busy={saving} onClick={() => void createStandardPolicy()}>Create the standard policy</Button>
              : <Button type="button" variant="secondary" onClick={() => setShowNewPolicy((v) => !v)}>Create a policy by name</Button>}
          </div>
          {showNewPolicy && <div className="app-fee-toolbar">
            <TextField id="new-policy-name" label="New policy name" required minLength={2} maxLength={100} value={policyName} onChange={(e) => setPolicyName(e.target.value)} />
            <TextField id="new-policy-note" label="Policy note (optional)" maxLength={2000} value={policyNote} onChange={(e) => setPolicyNote(e.target.value)} />
            <Button type="button" busy={saving} disabled={!policyName.trim()} onClick={() => void createPolicy()}>Create policy</Button>
          </div>}
          {tenantId && institutionId && <CurrentLateFeeRule tenantId={tenantId} institutionId={institutionId} />}
          {selectedPolicy && <>
            <div className="app-fee-toolbar">
              <TextField id="edit-policy-name" label="Policy name" required minLength={2} maxLength={100} value={editPolicyName} onChange={(e) => setEditPolicyName(e.target.value)} />
              <TextField id="edit-policy-note" label="Policy note" maxLength={2000} value={editPolicyNote} onChange={(e) => setEditPolicyNote(e.target.value)} />
            </div>
            <h3 className="app-fee-heading">Allowed amount for each fee head</h3>
            {!policyRules.length && <EmptyState icon="file-text" title="No fee heads in this policy yet" description="Add a fee head when you create a structure. It will be included here." />}
            {policyRules.length > 0 && <div className="app-fee-rows">
              <div className="app-fee-row app-fee-row--rule app-fee-row--head" aria-hidden="true"><span>Fee head</span><span>Lowest amount (₹)</span><span>Highest amount (₹)</span><span>Proration</span></div>
              {policyRules.map((rule, i) => <div key={rule.feeHeadId} className="app-fee-row app-fee-row--rule">
                <strong>{rule.feeHeadName}</strong>
                <TextField id={"policy-min-" + i} label="Minimum amount" type="number" required min={0} value={String(rule.minAmount)}
                  onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, minAmount: e.target.value } : item))} />
                <TextField id={"policy-max-" + i} label="Maximum amount" type="number" required min={Number(rule.minAmount) || 0} value={String(rule.maxAmount)}
                  onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, maxAmount: e.target.value } : item))} />
                <SelectField id={"policy-proration-" + i} label="Proration" value={rule.prorationMode}
                  onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, prorationMode: e.target.value } : item))}>
                  <option value="FULL">Full</option><option value="PRO_RATA">Pro-rata</option>
                </SelectField>
              </div>)}
            </div>}
            <div className="app-fee-actions"><Button type="button" busy={saving} onClick={() => void savePolicy()}>Save policy changes</Button></div>
          </>}
        </Panel>
      )}

      {tab === "handover" && tenantId && <FeeHandoverPanel tenantId={tenantId} />}

      {tab === "reports" && (
        <Panel title="Collection and dues reports" description="Collections are grouped by day, payment method and class or programme. Dues are ordered overdue first.">
          <div className="app-fee-toolbar">
            <TextField id="report-from" label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
            <TextField id="report-to" label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
            <p className="eds-field__hint">Leave both dates blank for this month so far.</p>
            <div className="app-fee-actions"><Button type="button" busy={loading} onClick={() => void loadReports()}>Load reports</Button>
              <Button type="button" variant="secondary" onClick={() => void exportCsv()}>Export CSV</Button></div>
          </div>
          <h3 className="app-fee-heading">Daily collections</h3>
          {!reportsLoaded.daily ? <p className="eds-field__hint">{reportsTried ? "This report could not be loaded." : "Choose the dates and select Load reports."}</p> : !report.length ? <EmptyState icon="file-text" title="No collections in this date range" description="Change the dates and load the reports again." /> : (
            <DataTable ariaLabel="Daily collections" pageSize={10} showPageSize={false} headers={["Day", "Method", "Class / programme", "Collected"]}>
              {report.map((r, i) => <tr key={`${String(r.day)}-${String(r.method)}-${String(r.classOrProgram)}-${i}`}><td>{String(r.day)}</td><td>{String(r.method)}</td><td>{String(r.classOrProgram || "—")}</td><td>{money(Number(r.amount))}</td></tr>)}
            </DataTable>
          )}
          <h3 className="app-fee-heading">Dues (overdue first)</h3>
          {!reportsLoaded.dues ? <p className="eds-field__hint">{reportsTried ? "This report could not be loaded." : "Select Load reports to see the dues."}</p> : !dues.length ? <EmptyState icon="file-text" title="No outstanding dues" description="Nothing is overdue or pending for this institution." /> : (
            <DataTable ariaLabel="Outstanding dues" pageSize={10} showPageSize={false} headers={["Student", "Class / programme", "Installment", "Due date", "Outstanding", "Status"]}>
              {dues.map((r, i) => <tr key={`${String(r.studentName)}-${String(r.installmentNumber)}-${i}`}><td>{String(r.studentName)}</td><td>{String(r.classOrProgram || "—")}</td><td>{String(r.installmentNumber)}</td><td>{formatDay(String(r.dueDate))}</td><td>{money(Number(r.outstandingAmount))}</td><td>{humanizeStatus(String(r.status))}</td></tr>)}
            </DataTable>
          )}
        </Panel>
      )}

      {setup && creating && tenantId && (
        <FeeSetupWizard tenantId={tenantId} institutionId={institutionId} setup={setup}
          existing={structures.map((item) => ({ label: labelOf(item), academicYearName: item.academicYearName, status: item.status }))}
          onClose={() => { setCreating(false); void loadStructures(institutionId); }}
          onSetupChanged={() => loadOptions(institutionId, false, policyId)}
          onDone={wizardDone} />
      )}
      {confirmDialog}
    </div>
  );
}
