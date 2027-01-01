import { Notice, SelectField, SkeletonText } from "../../../design-system/components";
import type { MyFeeAccount } from "../lib/feeAccount";
import LoadProblem from "./LoadProblem";

type Props = {
  id: string;
  accounts: MyFeeAccount[] | undefined;
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  value: string;
  onChange: (accountId: string) => void;
};

/** Students and parents: choose whose fees to see. */
export default function MyAccountPicker({ id, accounts, loading, error, onRetry, value, onChange }: Props) {
  if (loading) return <div role="status" aria-label="Loading your fee accounts"><SkeletonText height="2.5rem" width="60%" /></div>;
  if (error) return <LoadProblem title="Your fee accounts did not load" error={error} onRetry={onRetry} />;
  if (!accounts?.length) {
    return (
      <Notice tone="info">
        No fee account is linked to you yet. The school creates it when fees are given to the student, and only the student
        or the main parent sees it here. Please ask the school office.
      </Notice>
    );
  }
  return (
    <SelectField id={id} label="Student" value={value} onChange={(event) => onChange(event.target.value)}>
      <option value="">Choose a student</option>
      {accounts.map((account) => (
        <option key={account.accountId} value={account.accountId}>{account.studentName} · {account.institutionName}</option>
      ))}
    </SelectField>
  );
}
