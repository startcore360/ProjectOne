import { useState } from "react";
import { FormModal, SelectField, TextField } from "../../../design-system/components";
import { useFormErrors } from "../../../hooks/useFormErrors";
import { scholarshipService, type Scheme, type SchemeOptions } from "../api/scholarshipService";

type Props = {
  tenantId: string;
  institutionId: string;
  options: SchemeOptions;
  /** A draft to change, or null for a new scheme. */
  scheme: Scheme | null;
  onClose: () => void;
  onSaved: () => void;
};

const only = (choices: { id: string }[]) => (choices.length === 1 ? choices[0].id : "");

export function SchemeFormModal({ tenantId, institutionId, options, scheme, onClose, onSaved }: Props) {
  const [name, setName] = useState(scheme?.schemeName ?? "");
  const [year, setYear] = useState(scheme?.academicSessionId ?? only(options.academicYears));
  const [policy, setPolicy] = useState(scheme?.feePolicyId ?? only(options.feePolicies));
  const [type, setType] = useState<Scheme["benefitType"]>(scheme?.benefitType ?? "PERCENT");
  const [value, setValue] = useState(scheme ? String(scheme.benefitValue) : "");
  const [item, setItem] = useState(scheme?.feeHeadId ?? "");
  const [status, setStatus] = useState<"DRAFT" | "ACTIVE">("ACTIVE");
  // The same key for every try of this form, so a repeat after a lost answer does not make a second scheme.
  const [attempt, setAttempt] = useState(() => ({ key: crypto.randomUUID(), body: "" }));
  const { fieldErrors, formError, handleApiError, clearFieldError, clearAll } = useFormErrors();

  async function save() {
    clearAll();
    const input = {
      institutionId, academicSessionId: year, feePolicyId: policy, schemeName: name.trim(), benefitType: type,
      benefitValue: Number(value), feeHeadId: item || null, status,
    };
    try {
      if (scheme) await scholarshipService.updateScheme(tenantId, scheme, input);
      else {
        const body = JSON.stringify(input);
        const key = attempt.body && attempt.body !== body ? crypto.randomUUID() : attempt.key;
        setAttempt({ key, body });
        await scholarshipService.createScheme(tenantId, input, key);
      }
      onSaved();
    } catch (cause) {
      handleApiError(cause);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      onSubmit={save}
      title={scheme ? "Change the scheme" : "New scholarship scheme"}
      description="Say how much the scholarship is. You pick the students after this."
      submitLabel={scheme ? "Save scheme" : "Create scheme"}
      error={formError}
      size="lg"
    >
      <div className="app-form-grid">
        <TextField id="scheme-name" label="Name" required minLength={2} maxLength={150} value={name} error={fieldErrors.schemeName}
          onChange={(e) => { setName(e.target.value); clearFieldError("schemeName"); }} />
        <SelectField id="scheme-year" label="Academic year" required value={year} error={fieldErrors.academicSessionId}
          onChange={(e) => { setYear(e.target.value); clearFieldError("academicSessionId"); }}>
          <option value="">Choose a year</option>
          {options.academicYears.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
        </SelectField>
        <SelectField id="scheme-type" label="Type" required value={type}
          onChange={(e) => setType(e.target.value as Scheme["benefitType"])}>
          <option value="PERCENT">Percentage of the fees</option>
          <option value="FIXED">Fixed amount</option>
        </SelectField>
        <TextField id="scheme-value" label={type === "PERCENT" ? "Percentage" : "Amount for each student (₹)"} type="number"
          inputMode="decimal" required min="0.01" max={type === "PERCENT" ? "100" : undefined} step="0.01" value={value}
          error={fieldErrors.benefitValue}
          onChange={(e) => { setValue(e.target.value); clearFieldError("benefitValue"); }} />
        <SelectField id="scheme-item" label="Fee item" value={item} error={fieldErrors.feeHeadId}
          hint="Which part of the fees it reduces."
          onChange={(e) => { setItem(e.target.value); clearFieldError("feeHeadId"); }}>
          <option value="">All fee items</option>
          {options.feeHeads.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
        </SelectField>
        <SelectField id="scheme-policy" label="Fee policy" required value={policy} error={fieldErrors.feePolicyId}
          onChange={(e) => { setPolicy(e.target.value); clearFieldError("feePolicyId"); }}>
          <option value="">{options.feePolicies.length ? "Choose a policy" : "No published fee policy yet"}</option>
          {options.feePolicies.map((o) => <option key={o.id} value={o.id}>{o.name}</option>)}
        </SelectField>
        <SelectField id="scheme-status" label="Start using it" value={status}
          hint="After you start using a scheme, its amount cannot change."
          onChange={(e) => setStatus(e.target.value as "DRAFT" | "ACTIVE")}>
          <option value="ACTIVE">Now</option>
          <option value="DRAFT">Later (keep as draft)</option>
        </SelectField>
      </div>
    </FormModal>
  );
}
