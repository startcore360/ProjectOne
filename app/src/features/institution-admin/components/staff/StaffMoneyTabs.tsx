import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useInRouterContext } from "react-router-dom";
import api from "../../../../services/axios";
import {
  Form,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  Kpi,
  Modal,
  Notice,
  Panel,
  SelectField,
  SkeletonTable,
  TextAreaField,
  TextField,
} from "../../../../design-system/components";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import { getApiErrorMessage } from "../../../../services/apiHelper";

type Salary = {
  revisionId: string;
  effectiveFrom: string;
  basicAmount: number;
  approvalStatus: string;
  changeReason?: string;
};
type BankAccount = {
  staffProfileId: string;
  accountHolderName?: string;
  bankName?: string;
  maskedAccountNumber?: string;
  ifscCode?: string;
  effectiveFrom?: string;
};
type Balance = {
  leaveBalanceId: string;
  leaveTypeId: string;
  leaveYear: number;
  creditedDays: number;
  usedDays: number;
  availableDays: number;
};
type LeaveType = {
  leaveTypeId: string;
  leaveName: string;
  tracksBalance?: boolean;
  isLossOfPay?: boolean;
  status?: string;
};

const rupees = (value: unknown) =>
  new Intl.NumberFormat("en-IN", {
    style: "currency",
    currency: "INR",
    maximumFractionDigits: 0,
  }).format(Number(value ?? 0));
const readable = (code: string) =>
  code
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/^./, (c) => c.toUpperCase());
const showDate = (value: string) =>
  new Date(`${value.slice(0, 10)}T00:00:00`).toLocaleDateString("en-GB", {
    day: "numeric",
    month: "short",
    year: "numeric",
  });

// FE-STAFF-003: results are stored together with the address they came from, and only shown
// for the address now on screen, so another person's rows never appear under this person.
function useRows<T>(url: string) {
  const [state, setState] = useState<{ url: string; rows: T[] | null; error: string }>({
    url,
    rows: null,
    error: "",
  });
  const latestUrl = useRef(url);
  // Fetches without clearing: a new url already reads as "loading" because state.url no longer matches.
  const fetchRows = useCallback(() => {
    latestUrl.current = url;
    api
      .get<T[]>(url)
      .then((response) => {
        if (latestUrl.current === url)
          setState({ url, rows: Array.isArray(response.data) ? response.data : [], error: "" });
      })
      .catch((cause) => {
        if (latestUrl.current === url)
          setState({ url, rows: null, error: getApiErrorMessage(cause) });
      });
  }, [url]);
  // A retry clears the old error first so the loading state shows while it runs.
  const load = useCallback(() => {
    setState({ url, rows: null, error: "" });
    fetchRows();
  }, [url, fetchRows]);
  useEffect(() => {
    fetchRows();
  }, [fetchRows]);
  const current = state.url === url;
  return { rows: current ? state.rows : null, error: current ? state.error : "", load };
}

/** The bank account on record, with only the last four digits of the number. */
function StaffBankPanel({
  tenantId,
  institutionId,
  staffId,
}: {
  tenantId: string;
  institutionId: string;
  staffId: string;
}) {
  const { rows, error, load } = useRows<BankAccount>(
    `/tenants/${tenantId}/institutions/${institutionId}/payroll/bank-accounts?staffProfileId=${staffId}`,
  );
  const account = rows?.find((row) => row.staffProfileId === staffId);
  return (
    <Panel title="Bank account" description="Only the last four digits are shown.">
      {error ? (
        <ErrorState
          title="Bank details could not be loaded"
          message={error}
          action={
            <Button variant="secondary" onClick={load}>
              Try again
            </Button>
          }
        />
      ) : !rows ? (
        <SkeletonTable rows={2} />
      ) : !account?.bankName ? (
        <EmptyState
          title="No bank account yet"
          description="The staff member adds it under My payslips."
        />
      ) : (
        <dl className="app-definition-grid app-form">
          <div>
            <dt>Account holder</dt>
            <dd>{account.accountHolderName || "—"}</dd>
          </div>
          <div>
            <dt>Bank</dt>
            <dd>{account.bankName}</dd>
          </div>
          <div>
            <dt>Account number</dt>
            <dd>{account.maskedAccountNumber || "—"}</dd>
          </div>
          <div>
            <dt>IFSC</dt>
            <dd>{account.ifscCode || "—"}</dd>
          </div>
        </dl>
      )}
    </Panel>
  );
}

/** Shown only to roles that may see individual salaries; the server checks again and records the view. */
export function StaffPayTab({
  tenantId,
  institutionId,
  staffId,
}: {
  tenantId: string;
  institutionId: string;
  staffId: string;
}) {
  const { rows, error, load } = useRows<Salary>(
    `/tenants/${tenantId}/institutions/${institutionId}/payroll/salary-assignments/${staffId}`,
  );
  if (error)
    return (
      <ErrorState
        title="Salary could not be loaded"
        message={error}
        action={
          <Button variant="secondary" onClick={load}>
            Try again
          </Button>
        }
      />
    );
  if (!rows) return <SkeletonTable rows={3} />;
  if (!rows.length)
    return (
      <Panel title="Salary">
        <EmptyState title="No salary set yet" description="Set it under Salary & payroll." />
      </Panel>
    );
  const approved = [...rows]
    .filter((row) => row.approvalStatus === "APPROVED")
    .sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom))[0];
  return (
    <>
      <div className="kpi-grid">
        <Kpi
          label="Monthly basic salary"
          value={approved ? rupees(approved.basicAmount) : "—"}
          context={approved ? `From ${showDate(approved.effectiveFrom)}` : "Waiting for approval"}
          icon="chart"
          showSparkline={false}
        />
      </div>
      <StaffBankPanel tenantId={tenantId} institutionId={institutionId} staffId={staffId} />
      <Panel title="Salary history" description="Every change, with its approval.">
        <DataTable headers={["From", "Basic salary", "Approval", "Reason"]}>
          {rows.map((row) => (
            <tr key={row.revisionId}>
              <td>{showDate(row.effectiveFrom)}</td>
              <td>{rupees(row.basicAmount)}</td>
              <td>{readable(row.approvalStatus)}</td>
              <td>{row.changeReason || "—"}</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
    </>
  );
}

/** Give a person extra leave days of one type (for example Compensatory off). The reason is kept in the audit log. */
function CreditLeaveDialog({
  tenantId,
  staffId,
  types,
  defaultYear,
  onClose,
  onDone,
}: {
  tenantId: string;
  staffId: string;
  types: LeaveType[];
  defaultYear: number;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [leaveTypeId, setLeaveTypeId] = useState("");
  const [year, setYear] = useState(String(defaultYear));
  const [days, setDays] = useState("");
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const amount = Number(days);
    if (!leaveTypeId) {
      setError("Choose the kind of leave.");
      return;
    }
    if (!Number.isFinite(amount) || amount <= 0 || !Number.isInteger(amount * 2)) {
      setError("Enter a number of days above zero, in whole or half days (for example 1 or 0.5).");
      return;
    }
    if (!/^\d{4}$/.test(year)) {
      setError("Enter the leave year as four digits, for example 2026.");
      return;
    }
    if (!reason.trim()) {
      setError('Write a short reason, for example "Worked on Sunday 30 Nov".');
      return;
    }
    setBusy(true);
    setError("");
    try {
      await api.post(`/tenants/${tenantId}/staff/${staffId}/leave-balances`, {
        leaveTypeId,
        leaveYear: Number(year),
        days: amount,
        reason: reason.trim(),
      });
      const name = types.find((type) => type.leaveTypeId === leaveTypeId)?.leaveName ?? "leave";
      onDone(`${amount} ${amount === 1 ? "day" : "days"} of ${name.toLowerCase()} added.`);
    } catch (cause) {
      setError(getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      isOpen
      onClose={onClose}
      title="Credit leave"
      description="Give this person extra leave days. Everything you enter here is recorded."
      size="md"
    >
      <Form className="app-form" onSubmit={(event) => void submit(event)} noValidate>
        {error && (
          <Notice tone="danger" inline>
            {error}
          </Notice>
        )}
        <SelectField
          id="credit-leave-type"
          label="Kind of leave"
          value={leaveTypeId}
          onChange={(event) => setLeaveTypeId(event.target.value)}
          options={[
            { value: "", label: "Choose a kind of leave" },
            ...types.map((type) => ({ value: type.leaveTypeId, label: type.leaveName })),
          ]}
        />
        <div className="app-form-grid">
          <TextField
            id="credit-leave-days"
            label="Days to add"
            type="number"
            min="0.5"
            step="0.5"
            value={days}
            onChange={(event) => setDays(event.target.value)}
          />
          <TextField
            id="credit-leave-year"
            label="Leave year"
            inputMode="numeric"
            value={year}
            onChange={(event) => setYear(event.target.value)}
            hint="The year these days belong to."
          />
        </div>
        <TextAreaField
          id="credit-leave-reason"
          label="Reason"
          rows={3}
          maxLength={500}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
          hint="Shown in the audit record."
        />
        <footer className="app-modal__footer">
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button type="submit" busy={busy}>
            Add leave days
          </Button>
        </footer>
      </Form>
    </Modal>
  );
}

export function StaffLeaveTab({
  tenantId,
  institutionId,
  staffId,
}: {
  tenantId: string;
  institutionId: string;
  staffId: string;
}) {
  const { rows, error, load } = useRows<Balance>(
    `/tenants/${tenantId}/staff/${staffId}/leave-balances`,
  );
  const { can } = useTenantAccess();
  // Leave types of the last finished lookup, keyed by its address, so a failure is never shown for another one.
  const typesUrl = institutionId ? `/tenants/${tenantId}/institutions/${institutionId}/leave-types` : null;
  const [typesState, setTypesState] = useState<{ url: string; types: LeaveType[]; failed: boolean } | null>(null);
  const typesCurrent = typesState !== null && typesState.url === typesUrl;
  const types = typesCurrent ? typesState.types : [];
  const typesFailed = typesCurrent && typesState.failed;
  const [crediting, setCrediting] = useState(false);
  const [done, setDone] = useState("");
  const [noTypeHint, setNoTypeHint] = useState(false);
  const inRouter = useInRouterContext();
  useEffect(() => {
    if (!typesUrl) return undefined;
    let active = true;
    api
      .get<LeaveType[]>(typesUrl)
      .then((response) => {
        if (active) setTypesState({ url: typesUrl, types: Array.isArray(response.data) ? response.data : [], failed: false });
      })
      .catch(() => {
        if (active) setTypesState({ url: typesUrl, types: [], failed: true });
      });
    return () => {
      active = false;
    };
  }, [typesUrl]);
  if (error)
    return (
      <ErrorState
        title="Leave could not be loaded"
        message={error}
        action={
          <Button variant="secondary" onClick={load}>
            Try again
          </Button>
        }
      />
    );
  if (!rows) return <SkeletonTable rows={3} />;
  const creditable = types.filter(
    (type) => type.status === "ACTIVE" && type.tracksBalance !== false && !type.isLossOfPay,
  );
  const defaultYear = rows.reduce(
    (latest, row) => Math.max(latest, row.leaveYear),
    new Date().getFullYear(),
  );
  return (
    <Panel
      title="Leave balances"
      description="Days given, used and left."
      action={
        can("LEAVE_BALANCE_CREDIT") ? (
          <Button
            onClick={() => {
              setDone("");
              if (creditable.length === 0) {
                setNoTypeHint(true);
                return;
              }
              setNoTypeHint(false);
              setCrediting(true);
            }}
          >
            Credit leave
          </Button>
        ) : undefined
      }
    >
      {done && (
        <Notice tone="success" inline>
          {done}
        </Notice>
      )}
      {noTypeHint && creditable.length === 0 && (
        <Notice tone="warning" inline>
          {typesFailed
            ? "The kinds of leave could not be loaded, so days cannot be added right now. Refresh the page and try again, or ask your Admin."
            : "There is no kind of leave that can hold days yet. Add a leave type and its rule under Leave policy, then come back to credit leave."}{" "}
          {inRouter && institutionId && !typesFailed && (
            <Link to={`/admin/institutions/${institutionId}/leave-policy`}>Open Leave policy</Link>
          )}
        </Notice>
      )}
      {rows.length === 0 ? (
        <EmptyState
          title="No leave given yet"
          description="Leave days are added automatically from the leave rules on the 1st of each month. To give days now, use Credit leave."
        />
      ) : (
        <DataTable headers={["Leave type", "Year", "Given", "Used", "Left"]}>
          {rows.map((row) => (
            <tr key={row.leaveBalanceId}>
              <td>
                {types.find((type) => type.leaveTypeId === row.leaveTypeId)?.leaveName ?? "Leave"}
              </td>
              <td>{row.leaveYear}</td>
              <td>{row.creditedDays}</td>
              <td>{row.usedDays}</td>
              <td>{row.availableDays}</td>
            </tr>
          ))}
        </DataTable>
      )}
      {crediting && (
        <CreditLeaveDialog
          tenantId={tenantId}
          staffId={staffId}
          types={creditable}
          defaultYear={defaultYear}
          onClose={() => setCrediting(false)}
          onDone={(message) => {
            setCrediting(false);
            setDone(message);
            load();
          }}
        />
      )}
    </Panel>
  );
}
