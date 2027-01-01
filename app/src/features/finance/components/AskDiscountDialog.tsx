import { useState } from "react";
import api from "../../../services/axios";
import { FormModal, Modal, Notice, SelectField, SkeletonText, TextAreaField, TextField } from "../../../design-system/components";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { money } from "../lib/feeText";
import { useFeeData } from "../lib/useFeeData";
import LoadProblem from "./LoadProblem";

type Options = {
  netDue: number;
  waitingAmount: number;
  availableAmount: number;
  monthLocked: boolean;
  feeItems: Array<{ feeHeadId: string; name: string }>;
};

type Props = {
  tenantId: string;
  accountId: string;
  studentInstallmentId: string;
  installmentNumber: number;
  studentName: string;
  onClose: () => void;
  onSaved: () => void;
};

/** The problem with a typed discount amount, or null when it may be sent. */
export function amountProblem(text: string, largest: number): string | null {
  const value = text.trim();
  if (!/^\d+(\.\d{1,2})?$/.test(value)) return "Enter the amount in rupees, with at most 2 digits after the point.";
  const paise = Math.round(Number(value) * 100);
  if (paise <= 0) return "The discount must be more than zero.";
  if (paise > Math.round(Number(largest) * 100)) return `The discount can be at most ${money(largest)}.`;
  return null;
}

/** Ask for a discount on one unpaid instalment. Somebody else approves it; only then does the fee go down. */
export default function AskDiscountDialog({
  tenantId, accountId, studentInstallmentId, installmentNumber, studentName, onClose, onSaved,
}: Props) {
  const { data: options, loading, error, reload } = useFeeData<Options>(
    `/tenants/${tenantId}/student-installments/${studentInstallmentId}/concession-options`);
  const [feeHeadId, setFeeHeadId] = useState("");
  const [amount, setAmount] = useState("");
  const [reason, setReason] = useState("");
  const [saveError, setSaveError] = useState("");

  const title = "Ask for a discount";
  const description = `${studentName}, instalment ${installmentNumber}. The fee goes down only after the discount is approved.`;
  const largest = Number(options?.availableAmount ?? 0);
  const onlyItem = options?.feeItems.length === 1 ? options.feeItems[0].feeHeadId : "";
  const chosenItem = feeHeadId || onlyItem;

  if (!options || largest <= 0 || options.feeItems.length === 0) {
    return (
      <Modal isOpen onClose={onClose} title={title} description={description} size="md">
        {loading && <div role="status" aria-label="Loading the discount form"><SkeletonText lines={4} height="2rem" /></div>}
        {error ? <LoadProblem title="The form did not open" error={error} onRetry={reload} /> : null}
        {options && (
          <Notice tone="info">
            {options.feeItems.length === 0 && largest > 0
              ? "The fees of this student have no fee item, so a discount cannot be asked for."
              : Number(options.waitingAmount) > 0
                ? `Discounts of ${money(options.waitingAmount)} are already waiting for approval. They cover all that is still to pay on this instalment.`
                : "Nothing is left to pay on this instalment, so a discount is not needed."}
          </Notice>
        )}
      </Modal>
    );
  }

  async function save() {
    const problem = amountProblem(amount, largest);
    setSaveError(problem ?? "");
    if (problem) return;
    try {
      await api.post(`/tenants/${tenantId}/concessions`, {
        studentFeeAccountId: accountId, studentInstallmentId, feeHeadId: chosenItem, amount: Number(amount), reason: reason.trim(),
      });
    } catch (cause) {
      setSaveError(getApiErrorMessage(cause));
      // The room may have changed (paid, or another request): show the new limit.
      reload();
      return;
    }
    onSaved();
  }

  return (
    <FormModal isOpen onClose={onClose} title={title} description={description} submitLabel="Send for approval"
      onSubmit={save} error={saveError}>
      {options.monthLocked && (
        <Notice tone="warning">
          This month&apos;s accounts are locked. You can send the request now, but it can be approved only after the month is
          unlocked or when next month starts.
        </Notice>
      )}
      <SelectField id="discount-item" label="Fee item" required value={chosenItem} onChange={(e) => setFeeHeadId(e.target.value)}>
        <option value="">Choose a fee item</option>
        {options.feeItems.map((item) => <option key={item.feeHeadId} value={item.feeHeadId}>{item.name}</option>)}
      </SelectField>
      <TextField id="discount-amount" label="Discount amount (₹)" required inputMode="decimal" autoComplete="off" value={amount}
        onChange={(e) => setAmount(e.target.value)} validator={(value) => amountProblem(value, largest)}
        hint={`Still to pay: ${money(options.netDue)}.${Number(options.waitingAmount) > 0
          ? ` Already waiting for approval: ${money(options.waitingAmount)}.` : ""} You can ask for up to ${money(largest)}.`} />
      <TextAreaField id="discount-reason" label="Reason" required maxLength={1000} rows={3} value={reason}
        onChange={(e) => setReason(e.target.value)} hint="The person who approves reads this." />
    </FormModal>
  );
}
