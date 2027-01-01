import { useState } from "react";
import { DateField, FormModal, Notice, RadioGroup, TextField } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import { getApiErrorMessage, getApiFieldErrors } from "../../../services/apiHelper";
import { lateFeeService, type LateFeeMode, type LateFeeTerms } from "../api/lateFeeService";
import { ruleExample, ruleSentence } from "../lib/lateFeeText";

interface Props {
  tenantId: string;
  institutionId: string;
  /** Today at the school (from the server), the earliest start date. */
  today: string;
  onClose: () => void;
  onSaved: () => void;
}

const MODES: { value: LateFeeMode; label: string; hint: string }[] = [
  { value: "FLAT_DAILY", label: "An amount for each day", hint: "For example ₹10 a day." },
  { value: "PERCENTAGE_MONTHLY", label: "A percentage for each month", hint: "Counted on the fee after discounts." },
  { value: "NONE", label: "No late fee", hint: "Fees due from the start date are not fined." },
];

export function LateFeeRuleDialog({ tenantId, institutionId, today, onClose, onSaved }: Props) {
  const toast = useFeedback();
  const [mode, setMode] = useState<LateFeeMode>("FLAT_DAILY");
  const [graceDays, setGraceDays] = useState("0");
  const [amount, setAmount] = useState("");
  const [cap, setCap] = useState("");
  const [start, setStart] = useState(today);
  const [error, setError] = useState("");
  const [fields, setFields] = useState<Record<string, string>>({});

  const charged = mode !== "NONE";
  const percent = mode === "PERCENTAGE_MONTHLY";
  const terms: LateFeeTerms = {
    calculationMode: mode,
    graceDays: charged ? Number(graceDays || 0) : 0,
    amountOrPercent: charged ? Number(amount || 0) : 0,
    capAmount: charged && cap ? Number(cap) : null,
  };
  const ready = Boolean(start) && (!charged || terms.amountOrPercent > 0);

  async function save() {
    setError("");
    setFields({});
    try {
      await lateFeeService.addRule(tenantId, { ...terms, institutionId, effectiveFrom: start });
      toast.success("The late fee rule is saved.");
      onSaved();
    } catch (cause) {
      const found = getApiFieldErrors(cause);
      setFields(found);
      if (Object.keys(found).length === 0) setError(getApiErrorMessage(cause));
    }
  }

  return (
    <FormModal isOpen onClose={onClose} title="Add a late fee rule" submitLabel="Save rule" submitDisabled={!ready} error={error} onSubmit={save}
      description="It counts only for fees due on or after the start date. Fees due earlier keep the rule they have.">
      <RadioGroup name="late-fee-mode" label="Late fee" options={MODES} value={mode} onChange={(value) => setMode(value as LateFeeMode)} error={fields.calculationMode} />
      <div className="app-form-grid">
        {charged && <>
          <TextField id="late-fee-amount" label={percent ? "Percentage a month" : "Amount a day (₹)"} type="number" inputMode="decimal" required
            min={0.01} max={percent ? 100 : undefined} step="0.01" value={amount} error={fields.amountOrPercent} onChange={(event) => setAmount(event.target.value)} />
          <TextField id="late-fee-grace" label="Free days after the due date" type="number" inputMode="numeric" min={0} max={365} step="1"
            value={graceDays} error={fields.graceDays} onChange={(event) => setGraceDays(event.target.value)} />
          <TextField id="late-fee-cap" label="Maximum for one instalment (₹, optional)" type="number" inputMode="decimal" min={0.01} step="0.01"
            value={cap} error={fields.capAmount} onChange={(event) => setCap(event.target.value)} />
        </>}
        <DateField id="late-fee-start" label="Start date" required min={today} value={start} error={fields.effectiveFrom} onChange={(event) => setStart(event.target.value)} />
      </div>
      {ready && <Notice tone="info" title={ruleSentence(terms)}>{ruleExample(terms)}</Notice>}
      {ready && charged && !cap && <Notice tone="warning">Without a maximum the late fee keeps growing until the fee is paid.</Notice>}
    </FormModal>
  );
}
