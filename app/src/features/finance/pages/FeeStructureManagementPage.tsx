import { useCallback, useEffect, useMemo, useState } from "react";
import api from "../../../services/axios";
import { useAppSelector } from "../../../store/hooks";
import { Badge, Button, Notice, PageHeader, Panel, SelectField, TextField } from "../../../design-system/components";
import { FeeHandoverPanel } from "../components/FeeHandoverPanel";

type Choice = { id: string; name: string; programId?: string; programYearName?: string; versionNo?: number; effectiveFrom?: string; penaltyPolicyNote?: string };
type Institution = { institutionId: string; name: string; institutionType: "SCHOOL" | "COLLEGE" };
type PolicyRule = { feePolicyId: string; feeHeadId: string; feeHeadName: string; minAmount: number | string; maxAmount: number | string; prorationMode: string };
type Setup = { institution: { name: string; institutionType: "SCHOOL" | "COLLEGE" }; academicYears: Choice[]; classes?: Choice[]; programs?: Choice[]; programYears?: Choice[]; semesters?: Choice[]; feeHeads: Choice[]; feePolicies: Choice[]; feeHeadRules?: PolicyRule[] };
type Structure = { feeStructureId: string; className?: string; programName?: string; programYearName?: string; semesterName?: string; academicYearName?: string; feePolicyName?: string; versionNo: number; status: string; totalAmount: number; installmentCount: number };
type Line = { feeHeadId: string; amount: string };
type Installment = { dueDate: string; amount: string };
type Preview = { eligibleStudents: number; totalPerStudent: number; installmentCount: number };

const money = (n: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(Number(n || 0));
const errorMessage = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message || fallback;

export default function FeeStructureManagementPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const [institutions, setInstitutions] = useState<Institution[]>([]);
  const [institutionId, setInstitutionId] = useState("");
  const [setup, setSetup] = useState<Setup | null>(null);
  const [structures, setStructures] = useState<Structure[]>([]);
  const [yearId, setYearId] = useState("");
  const [classId, setClassId] = useState("");
  const [programId, setProgramId] = useState("");
  const [programYearId, setProgramYearId] = useState("");
  const [semesterId, setSemesterId] = useState("");
  const [policyId, setPolicyId] = useState("");
  const [effectiveFrom, setEffectiveFrom] = useState("");
  const [lines, setLines] = useState<Line[]>([{ feeHeadId: "", amount: "" }]);
  const [installments, setInstallments] = useState<Installment[]>([{ dueDate: "", amount: "" }]);
  const [headName, setHeadName] = useState("");
  const [policyName, setPolicyName] = useState("");
  const [policyNote, setPolicyNote] = useState("");
  const [editPolicyName, setEditPolicyName] = useState("");
  const [editPolicyNote, setEditPolicyNote] = useState("");
  const [policyRules, setPolicyRules] = useState<PolicyRule[]>([]);
  const [showNewPolicy, setShowNewPolicy] = useState(false);
  const [preview, setPreview] = useState(false);
  const [assignmentPreviews, setAssignmentPreviews] = useState<Record<string, Preview>>({});
  const [report, setReport] = useState<Array<Record<string, unknown>>>([]);
  const [dues, setDues] = useState<Array<Record<string, unknown>>>([]);
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [loading, setLoading] = useState(Boolean(tenantId));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [approvalBlocked, setApprovalBlocked] = useState("");
  const [busyAssignment, setBusyAssignment] = useState("");

  const isSchool = setup?.institution.institutionType === "SCHOOL";
  const selectedPolicy = setup?.feePolicies.find((p) => p.id === policyId);
  const years = (setup?.programYears || []).filter((p) => !programId || p.programId === programId);
  const semesters = (setup?.semesters || []).filter((p) => !programId || p.programId === programId);
  const feeTotal = useMemo(() => lines.reduce((s, l) => s + Math.round((Number(l.amount) || 0) * 100), 0) / 100, [lines]);
  const installmentTotal = useMemo(() => installments.reduce((s, i) => s + Math.round((Number(i.amount) || 0) * 100), 0) / 100, [installments]);
  const totalsMatch = feeTotal > 0 && Math.round(feeTotal * 100) === Math.round(installmentTotal * 100);

  const loadOptions = useCallback(async (id: string, resetSelection = false, preferredPolicyId?: string) => {
    if (!tenantId || !id) return;
    const response = await api.get<Setup>("/tenants/" + tenantId + "/fee-setup/options", { params: { institutionId: id } });
    setSetup(response.data);
    if (resetSelection) {
      setYearId(response.data.academicYears[0]?.id || "");
      setClassId(""); setProgramId(""); setProgramYearId(""); setSemesterId("");
      const nextPolicyId = preferredPolicyId && response.data.feePolicies.some((p) => p.id === preferredPolicyId)
        ? preferredPolicyId : response.data.feePolicies[0]?.id || "";
      setPolicyId(nextPolicyId);
      setLines([{ feeHeadId: response.data.feeHeads[0]?.id || "", amount: "" }]);
      setInstallments([{ dueDate: "", amount: "" }]);
    } else if (preferredPolicyId && response.data.feePolicies.some((p) => p.id === preferredPolicyId)) {
      setPolicyId(preferredPolicyId);
    }
  }, [tenantId]);

  const loadStructures = useCallback(async (id: string) => {
    if (!tenantId || !id) return;
    const response = await api.get<Structure[]>("/tenants/" + tenantId + "/fee-structures", { params: { institutionId: id } });
    setStructures(response.data);
  }, [tenantId]);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    setLoading(true);
    void api.get<Institution[]>("/tenants/" + tenantId + "/fee-setup/institutions")
      .then(async ({ data }) => {
        if (!active) return;
        setInstitutions(data);
        if (data.length) {
          setInstitutionId(data[0].institutionId);
          await Promise.all([loadOptions(data[0].institutionId, true), loadStructures(data[0].institutionId)]);
        }
      })
      .catch((e) => { if (active) setError(errorMessage(e, "We could not load your institutions. Check your finance access or contact your administrator.")); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, loadOptions, loadStructures]);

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

  async function createHead() {
    if (!tenantId || !institutionId || !headName.trim()) return;
    setSaving(true); setError(""); setNotice("");
    try {
      await api.post("/tenants/" + tenantId + "/fee-heads", { institutionId, name: headName.trim(), category: "ACADEMIC" });
      await loadOptions(institutionId, false, policyId); setHeadName("");
      setNotice("Fee head created. It is now available in the fee-head list; select it for this draft or contact your institution administrator if it is not visible.");
    } catch (e) { setError(errorMessage(e, "Fee head was not created. Check its name and access, then contact your institution administrator if this continues.")); }
    finally { setSaving(false); }
  }

  async function createStandardPolicy() {
    if (!tenantId || !institutionId) return;
    setSaving(true); setError(""); setNotice("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-policies/standard", { institutionId, effectiveFrom: effectiveFrom || null });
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
        institutionId, name: policyName.trim(), effectiveFrom: effectiveFrom || null, penaltyPolicyNote: policyNote || null,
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
        institutionId, name: editPolicyName.trim(), effectiveFrom: effectiveFrom || selectedPolicy?.effectiveFrom || null,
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

  function changeLine(index: number, key: keyof Line, value: string) {
    setLines((old) => old.map((line, i) => i === index ? { ...line, [key]: value } : line));
  }
  function changeInstallment(index: number, key: keyof Installment, value: string) {
    setInstallments((old) => old.map((item, i) => i === index ? { ...item, [key]: value } : item));
  }

  async function createStructure(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!tenantId || !institutionId || !setup || saving) return;
    setError(""); setNotice(""); setApprovalBlocked("");
    if (!yearId || !policyId) { setError("Choose an academic year and fee policy."); return; }
    if ((isSchool && !classId) || (!isSchool && (!programId || Boolean(programYearId) === Boolean(semesterId)))) {
      setError(isSchool ? "Choose a class." : "Choose a programme and either a program year or a semester."); return;
    }
    if (!lines.length || lines.some((l) => !l.feeHeadId || !Number.isFinite(Number(l.amount)) || Number(l.amount) < 0)) {
      setError("Choose a fee head and enter a valid non-negative amount for every fee line."); return;
    }
    if (!installments.length || installments.some((i) => !i.dueDate || !Number.isFinite(Number(i.amount)) || Number(i.amount) <= 0)) {
      setError("Add installment rows with a due date and a positive amount."); return;
    }
    if (!totalsMatch) { setError("Installments must add up to the total. Adjust the installment amounts to match the fee-head total."); return; }
    setSaving(true);
    try {
      await api.post("/tenants/" + tenantId + "/fee-structures", {
        institutionId, academicSessionId: yearId, classId: isSchool ? classId : null,
        programYearId: !isSchool && programYearId ? programYearId : null,
        semesterId: !isSchool && semesterId ? semesterId : null,
        feePolicyId: policyId, appliesFromDate: effectiveFrom || null,
        lines: lines.map((l) => ({ feeHeadId: l.feeHeadId, amount: Number(l.amount) })),
        installments: installments.map((i, index) => ({ installmentNo: index + 1, dueDate: i.dueDate, amount: Number(i.amount) })),
      });
      setNotice("Draft fee structure created. It remains editable until independent approval; review the fee heads and installment schedule, then submit it. Contact your Accountant if the totals look wrong.");
      await loadStructures(institutionId);
    } catch (e) { setError(errorMessage(e, "Draft was not saved. Check the selected academic year, class or programme, policy ranges and installment total; contact your Accountant if it continues.")); }
    finally { setSaving(false); }
  }

  async function submit(id: string) {
    if (!tenantId || saving) return;
    setSaving(true); setError(""); setNotice(""); setApprovalBlocked("");
    try {
      const ready = await api.get("/tenants/" + tenantId + "/fee-structures/" + id + "/approval-readiness");
      if (!ready.data.canSubmit) {
        setApprovalBlocked("Fees need a second person to approve. Add your Principal or Management under Users, then come back and press Submit.");
        return;
      }
      await api.post("/tenants/" + tenantId + "/fee-structures/" + id + "/submit");
      setNotice("Fee structure submitted for approval. A second person will review it in Approvals; you cannot approve your own request. Contact your Principal or Management if approval is delayed.");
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
    setBusyAssignment(id); setError(""); setNotice("");
    try {
      const result = await api.post("/tenants/" + tenantId + "/fee-structures/" + id + "/assign-all");
      setNotice("Assignment complete: " + result.data.enrollmentsAssigned + " new student assignments and " +
        result.data.invoicesCreated + " invoices created. Repeating this action creates no duplicates.");
      setAssignmentPreviews((old) => ({ ...old, [id]: { ...old[id], eligibleStudents: 0 } }));
    } catch (e) { setError(errorMessage(e, "Assignments were not completed. Existing records remain unchanged; refresh the preview and contact your Accountant if this continues.")); }
    finally { setBusyAssignment(""); }
  }

  async function loadReports() {
    if (!tenantId || !institutionId) return;
    setLoading(true); setError("");
    try {
      const params = { institutionId, from: from || undefined, to: to || undefined };
      const [r, d] = await Promise.all([
        api.get("/tenants/" + tenantId + "/fee-reports/daily", { params }),
        api.get("/tenants/" + tenantId + "/fee-reports/dues", { params: { institutionId } }),
      ]);
      setReport(r.data); setDues(d.data);
    } catch (e) { setError(errorMessage(e, "Reports could not be loaded. Check ledger-report access and contact your finance administrator.")); }
    finally { setLoading(false); }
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

  return (
    <main className="app-page">
      <PageHeader title="Fees" description="Set up what each class or programme pays, request a second-person approval, then assign it to students and raise their first invoices." />
      {tenantId && <FeeHandoverPanel tenantId={tenantId} />}
      {error && <Notice tone="danger">{error}</Notice>}
      {notice && <Notice tone="success">{notice}</Notice>}
      {approvalBlocked && <Notice tone="warning">{approvalBlocked} <a href="/tenants/users" className="underline font-semibold">Open Users</a>, add an active Principal or Management approver, then return here and submit. If you cannot add users, contact your institution administrator.</Notice>}

      <Panel title="Choose the institution" description="Only institutions available to your active role are listed.">
        {loading && <p role="status">Loading institutions and fee setup…</p>}
        <SelectField id="fee-institution" label="Institution" required value={institutionId} onChange={(e) => void changeInstitution(e.target.value)}>
          <option value="">Choose an institution</option>
          {institutions.map((i) => <option key={i.institutionId} value={i.institutionId}>{i.name} · {i.institutionType === "SCHOOL" ? "School" : "College"}</option>)}
        </SelectField>
        {!loading && !institutions.length && <Notice tone="info">No institutions are available for fee setup. Check your institution assignment or contact your administrator.</Notice>}
      </Panel>

      {setup && <>
        <Panel title="Fee policy" description="A policy sets permitted fee ranges. If you are new to fees, create the standard policy and use its defaults.">
          <div className="app-form-grid">
            <SelectField id="fee-policy" label="Fee policy" required value={policyId} onChange={(e) => setPolicyId(e.target.value)}>
              <option value="">Choose a policy</option>
              {setup.feePolicies.map((p) => <option key={p.id} value={p.id}>{p.name} · v{p.versionNo}</option>)}
            </SelectField>
            {setup.feePolicies.length === 0
              ? <Button type="button" busy={saving} onClick={() => void createStandardPolicy()}>Create the standard policy</Button>
              : <Button type="button" variant="secondary" onClick={() => setShowNewPolicy((v) => !v)}>Create a policy by name</Button>}
          </div>
          {showNewPolicy && <div className="app-form-grid">
            <TextField id="new-policy-name" label="New policy name" value={policyName} onChange={(e) => setPolicyName(e.target.value)} />
            <TextField id="new-policy-note" label="Policy note (optional)" value={policyNote} onChange={(e) => setPolicyNote(e.target.value)} />
            <Button type="button" busy={saving} disabled={!policyName.trim()} onClick={() => void createPolicy()}>Create policy</Button>
          </div>}
          {selectedPolicy && <>
            <div className="app-form-grid">
              <TextField id="edit-policy-name" label="Policy name" value={editPolicyName} onChange={(e) => setEditPolicyName(e.target.value)} />
              <TextField id="edit-policy-note" label="Policy note" value={editPolicyNote} onChange={(e) => setEditPolicyNote(e.target.value)} />
            </div>
            <h3>Fee head rules</h3>
            {!policyRules.length && <p>This policy has no fee heads yet. Add a fee head above; it will be included in published policies.</p>}
            {policyRules.length > 0 && <div className="app-table-wrap">
              <table className="app-table">
                <thead><tr><th>Fee head</th><th>Minimum amount</th><th>Maximum amount</th><th>Proration</th></tr></thead>
                <tbody>{policyRules.map((rule, i) => <tr key={rule.feeHeadId}>
                  <td>{rule.feeHeadName}</td>
                  <td><TextField id={"policy-min-" + i} label="Minimum amount" type="number" value={String(rule.minAmount)}
                    onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, minAmount: e.target.value } : item))} /></td>
                  <td><TextField id={"policy-max-" + i} label="Maximum amount" type="number" value={String(rule.maxAmount)}
                    onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, maxAmount: e.target.value } : item))} /></td>
                  <td><SelectField id={"policy-proration-" + i} label="Proration" value={rule.prorationMode}
                    onChange={(e) => setPolicyRules((old) => old.map((item, n) => n === i ? { ...item, prorationMode: e.target.value } : item))}>
                    <option value="FULL">Full</option><option value="PRO_RATA">Pro-rata</option>
                  </SelectField></td>
                </tr>)}</tbody>
              </table>
            </div>}
            <Button type="button" variant="secondary" busy={saving} onClick={() => void savePolicy()}>Save policy changes</Button>
          </>}
        </Panel>

        <Panel title="Prepare a fee structure" description="Choose the academic year and school class, or college programme and program year/semester. Installments are entered as rows.">
          <form className="app-form-grid" onSubmit={createStructure}>
            <SelectField id="fee-year" label="Academic year" required value={yearId} onChange={(e) => setYearId(e.target.value)}>
              <option value="">Choose an academic year</option>
              {setup.academicYears.map((y) => <option key={y.id} value={y.id}>{y.name}</option>)}
            </SelectField>
            {isSchool ? <SelectField id="fee-class" label="Class" required value={classId} onChange={(e) => setClassId(e.target.value)}>
              <option value="">Choose a class</option>{(setup.classes || []).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </SelectField> : <>
              <SelectField id="fee-program" label="Programme" required value={programId} onChange={(e) => { setProgramId(e.target.value); setProgramYearId(""); setSemesterId(""); }}>
                <option value="">Choose a programme</option>{(setup.programs || []).map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
              </SelectField>
              <SelectField id="fee-program-year" label="Program year (or choose a semester)" value={programYearId} onChange={(e) => { setProgramYearId(e.target.value); setSemesterId(""); }}>
                <option value="">Choose a program year</option>{years.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
              </SelectField>
              <SelectField id="fee-semester" label="Semester (alternative to program year)" value={semesterId} onChange={(e) => { setSemesterId(e.target.value); setProgramYearId(""); }}>
                <option value="">Choose a semester</option>{semesters.map((p) => <option key={p.id} value={p.id}>{p.programYearName} · {p.name}</option>)}
              </SelectField>
            </>}
            <TextField id="fee-effective-from" label="Effective from (optional)" type="date" value={effectiveFrom} onChange={(e) => setEffectiveFrom(e.target.value)} />
            <div className="app-form-grid">
              <TextField id="new-fee-head" label="Create a fee head by name" value={headName} onChange={(e) => setHeadName(e.target.value)} placeholder="e.g. Laboratory" />
              <Button type="button" variant="secondary" busy={saving} disabled={!headName.trim()} onClick={() => void createHead()}>Add fee head</Button>
            </div>
            <div className="app-table-wrap">
              <table className="app-table"><thead><tr><th>Fee head</th><th>Amount (INR)</th><th>Action</th></tr></thead><tbody>
                {lines.map((line, i) => <tr key={i}>
                  <td><SelectField id={"fee-head-" + i} label="Fee head" value={line.feeHeadId} onChange={(e) => changeLine(i, "feeHeadId", e.target.value)}>
                    <option value="">Choose a fee head</option>{setup.feeHeads.map((h) => <option key={h.id} value={h.id}>{h.name}</option>)}
                  </SelectField></td>
                  <td><TextField id={"fee-line-amount-" + i} label="Amount" type="number" value={line.amount} onChange={(e) => changeLine(i, "amount", e.target.value)} /></td>
                  <td><Button type="button" size="sm" variant="secondary" disabled={lines.length === 1} onClick={() => setLines((old) => old.filter((_, n) => n !== i))}>Remove</Button></td>
                </tr>)}
              </tbody></table>
              <Button type="button" variant="secondary" onClick={() => setLines((old) => [...old, { feeHeadId: "", amount: "" }])}>Add fee line</Button>
            </div>
            <div className="app-table-wrap">
              <table className="app-table"><thead><tr><th>Installment number</th><th>Due date</th><th>Amount (INR)</th><th>Running total</th><th>Action</th></tr></thead><tbody>
                {installments.map((item, i) => <tr key={i}>
                  <td>{i + 1}</td>
                  <td><TextField id={"installment-date-" + i} label="Due date" type="date" value={item.dueDate} onChange={(e) => changeInstallment(i, "dueDate", e.target.value)} /></td>
                  <td><TextField id={"installment-amount-" + i} label="Amount" type="number" value={item.amount} onChange={(e) => changeInstallment(i, "amount", e.target.value)} /></td>
                  <td>{money(installments.slice(0, i + 1).reduce((sum, row) => sum + (Number(row.amount) || 0), 0))}</td>
                  <td><Button type="button" size="sm" variant="secondary" disabled={installments.length === 1} onClick={() => setInstallments((old) => old.filter((_, n) => n !== i))}>Remove</Button></td>
                </tr>)}
              </tbody></table>
              <Button type="button" variant="secondary" onClick={() => setInstallments((old) => [...old, { dueDate: "", amount: "" }])}>Add installment</Button>
            </div>
            <div aria-live="polite" className="app-inline-actions">
              <strong>Fee total: {money(feeTotal)}</strong><strong>Installment total: {money(installmentTotal)}</strong>
              {!totalsMatch && <Notice tone="warning" inline>Installments must add up to the total.</Notice>}
              {totalsMatch && <Badge tone="success">Totals match</Badge>}
            </div>
            <div className="app-inline-actions">
              <Button type="button" variant="secondary" onClick={() => setPreview((v) => !v)}>Preview what a student in this {isSchool ? "class" : "programme"} pays</Button>
              <Button type="submit" busy={saving} disabled={saving || !totalsMatch}>Save draft structure</Button>
            </div>
            {preview && <Notice tone="info">
              A student in the selected {isSchool ? "class" : "programme"} pays {money(feeTotal)} across {installments.length} installments.
              {installments.map((i, n) => " #" + (n + 1) + ": " + money(Number(i.amount) || 0) + " due " + (i.dueDate || "date to be set") + ";")}
            </Notice>}
          </form>
        </Panel>
      </>}

      <Panel title="Existing fee structures" description="After submission, a structure is frozen. Changes require a new version and a new approval.">
        {loading && <p role="status">Loading fee structures…</p>}
        {!loading && !structures.length && <p>No fee structures yet. Create a draft above to get started.</p>}
        {!loading && structures.length > 0 && <div className="app-table-wrap"><table className="app-table">
          <thead><tr><th>Class / programme</th><th>Academic year</th><th>Policy</th><th>Version</th><th>Total</th><th>Status</th><th>Next step</th></tr></thead>
          <tbody>{structures.map((item) => <tr key={item.feeStructureId}>
            <td>{item.className || [item.programName, item.semesterName || item.programYearName].filter(Boolean).join(" · ") || "Academic scope"}</td>
            <td>{item.academicYearName || "Academic year"}</td><td>{item.feePolicyName || "Fee policy"}</td>
            <td>v{item.versionNo}</td><td>{money(item.totalAmount)}</td>
            <td><Badge tone={item.status === "LIVE" ? "success" : item.status === "REJECTED" ? "danger" : "neutral"}>{item.status}</Badge></td>
            <td>
              {item.status === "DRAFT" && <Button size="sm" disabled={saving} onClick={() => void submit(item.feeStructureId)}>Submit</Button>}
              {item.status === "LIVE" && <>
                <Button size="sm" variant="secondary" busy={busyAssignment === item.feeStructureId} onClick={() => void previewAssignment(item.feeStructureId)}>Preview students</Button>
                {assignmentPreviews[item.feeStructureId] && <>
                  <p>{assignmentPreviews[item.feeStructureId].eligibleStudents} eligible students</p>
                  <Button size="sm" disabled={busyAssignment === item.feeStructureId || assignmentPreviews[item.feeStructureId].eligibleStudents === 0}
                    busy={busyAssignment === item.feeStructureId} onClick={() => void assignAll(item.feeStructureId)}>Assign and create invoices</Button>
                </>}
              </>}
              {item.status !== "DRAFT" && item.status !== "LIVE" && <span>Read only</span>}
            </td>
          </tr>)}</tbody>
        </table></div>}
      </Panel>

      <Panel title="Collection and dues reports" description="Collections are grouped by day, payment method and class or programme. Dues are ordered overdue first.">
        <div className="app-form-grid">
          <TextField id="report-from" label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
          <TextField id="report-to" label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
          <div className="app-inline-actions"><Button type="button" busy={loading} onClick={() => void loadReports()}>Load reports</Button>
            <Button type="button" variant="secondary" onClick={() => void exportCsv()}>Export CSV</Button></div>
        </div>
        <h3>Daily collections</h3>
        {!report.length ? <p>No collections were recorded in this date range. Change the dates and refresh; contact your finance administrator if expected payments are missing.</p> : <div className="app-table-wrap"><table className="app-table">
          <thead><tr><th>Day</th><th>Method</th><th>Class / programme</th><th>Collected</th></tr></thead>
          <tbody>{report.map((r, i) => <tr key={i}><td>{String(r.day)}</td><td>{String(r.method)}</td><td>{String(r.classOrProgram || "—")}</td><td>{money(Number(r.amount))}</td></tr>)}</tbody>
        </table></div>}
        <h3>Dues (overdue first)</h3>
        {!dues.length ? <p>No outstanding dues were returned for this institution.</p> : <div className="app-table-wrap"><table className="app-table">
          <thead><tr><th>Student</th><th>Class / programme</th><th>Installment</th><th>Due date</th><th>Outstanding</th><th>Status</th></tr></thead>
          <tbody>{dues.map((r, i) => <tr key={i}><td>{String(r.studentName)}</td><td>{String(r.classOrProgram || "—")}</td><td>{String(r.installmentNumber)}</td><td>{String(r.dueDate)}</td><td>{money(Number(r.outstandingAmount))}</td><td>{String(r.status)}</td></tr>)}</tbody>
        </table></div>}
      </Panel>
    </main>
  );
}
