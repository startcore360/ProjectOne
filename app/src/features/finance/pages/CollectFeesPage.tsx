import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router-dom";
import api from "../../../services/axios";
import {
  Badge,
  Button,
  CheckboxField,
  DataTable,
  Form,
  Modal,
  Notice,
  PageHeader,
  Panel,
  SelectField,
  StatusBadge,
  TextField,
  useConfirm,
} from "../../../design-system/components";
import { TENANT_ROUTE_ACTIONS } from "../../../routes/tenantRouteActions";
import { useAppSelector } from "../../../store/hooks";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../lib/apiErrors";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import { formatDay } from "../../../utils/dateUtils";
import PaymentHistory from "../components/PaymentHistory";
import PrintableFeeReceipt, { type FeeReceiptDetails } from "../components/PrintableFeeReceipt";

type Invoice = {
  invoiceId: string;
  studentFeeAccountId: string;
  studentName: string;
  studentCode: string;
  installmentNumber: number;
  dueDate: string;
  netDue: number;
  paidAmount: number;
  outstandingAmount: number;
  status: string;
  /** True when this row is a late book fine and not a part of the school fees. */
  libraryFine?: boolean;
};

const money = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(Number(value || 0));

// A student's unpaid instalment can still be collected; paid/cancelled ones cannot.
const payable = (invoice: Invoice) =>
  (invoice.status === "ISSUED" || invoice.status === "OVERDUE") && Number(invoice.outstandingAmount) > 0;

/**
 * BLK-04: the counter screen for an accountant to collect a fee. Find the student, pick the whole
 * instalments being paid, record a cash or cheque payment, and print the receipt. Partial payment is
 * not offered: the backend accepts only the exact total of the chosen full instalments.
 */
export default function CollectFeesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const canOpenFeeStructures = useAppSelector((state) =>
    TENANT_ROUTE_ACTIONS.financeConfiguration.some((action) =>
      state.tenantPermissions?.current?.allowedActions.includes(action),
    ),
  );
  const activeInstitutionId = useActiveInstitutionId();
  const [chosenInstitutionId, setChosenInstitutionId] = useState("");
  const institutionId = chosenInstitutionId || activeInstitutionId;
  const { institutions } = useInstitutions(tenantId, { enabled: !activeInstitutionId });

  // A "Collect fee" link on a student record arrives with that student's code.
  const [linkedStudent] = useState(() => new URLSearchParams(window.location.search).get("student") ?? "");
  const [search, setSearch] = useState(linkedStudent);
  const [rows, setRows] = useState<Invoice[]>([]);
  const [loading, setLoading] = useState(false);
  const [searched, setSearched] = useState(false);
  const [loadError, setLoadError] = useState("");

  const [accountId, setAccountId] = useState("");
  const [selected, setSelected] = useState<Record<string, boolean>>({});
  const [method, setMethod] = useState("CASH");
  const [chequeNumber, setChequeNumber] = useState("");
  const [chequeDate, setChequeDate] = useState("");
  const [chequeBank, setChequeBank] = useState("");

  const [busy, setBusy] = useState(false);
  const [payError, setPayError] = useState("");
  const [receipt, setReceipt] = useState<FeeReceiptDetails | null>(null);

  const search_ = useCallback(
    async (event?: FormEvent) => {
      event?.preventDefault();
      if (!tenantId || !institutionId) return;
      setLoading(true);
      setLoadError("");
      setAccountId("");
      setSelected({});
      try {
        const response = await api.get<Invoice[]>(`/tenants/${tenantId}/fee-invoices`, {
          params: { institutionId, q: search.trim() || undefined },
        });
        setRows(response.data);
        setSearched(true);
        // Only one student matched: there is nothing to choose.
        const found = new Set(response.data.map((row) => row.studentFeeAccountId));
        if (found.size === 1) setAccountId(response.data[0].studentFeeAccountId);
      } catch (cause) {
        setRows([]);
        setLoadError(getApiErrorMessage(cause));
      } finally {
        setLoading(false);
      }
    },
    [tenantId, institutionId, search],
  );

  const linkedSearchRef = useRef(false);
  useEffect(() => {
    if (!linkedStudent || !institutionId || linkedSearchRef.current) return;
    linkedSearchRef.current = true;
    void search_();
  }, [linkedStudent, institutionId, search_]);

  // The students in the result, each shown once, so the accountant can pick whose fee to collect.
  const students = useMemo(() => {
    const byAccount = new Map<string, { accountId: string; label: string; due: number }>();
    for (const row of rows) {
      const current = byAccount.get(row.studentFeeAccountId) ?? {
        accountId: row.studentFeeAccountId,
        label: `${row.studentName} · ${row.studentCode}`,
        due: 0,
      };
      if (payable(row)) current.due += Number(row.outstandingAmount);
      byAccount.set(row.studentFeeAccountId, current);
    }
    return [...byAccount.values()].sort((a, b) => a.label.localeCompare(b.label));
  }, [rows]);

  const studentRows = useMemo(
    () => rows.filter((row) => row.studentFeeAccountId === accountId).sort((a, b) => a.installmentNumber - b.installmentNumber),
    [rows, accountId],
  );
  const selectedRows = studentRows.filter((row) => selected[row.invoiceId] && payable(row));
  const total = selectedRows.reduce((sum, row) => sum + Number(row.netDue), 0);

  // Changing the student clears the chosen instalments so a total never crosses students.
  useEffect(() => setSelected({}), [accountId]);

  const chequeReady = method !== "CHEQUE" || (chequeNumber.trim() && chequeDate && chequeBank.trim());
  const canRecord = Boolean(selectedRows.length) && total > 0 && chequeReady && !busy;
  const blocker = !selectedRows.length ? "Tick at least one instalment first." : !chequeReady ? "Fill in the cheque number, date and bank." : "";

  const { confirm, dialog: confirmDialog } = useConfirm();
  const recordingRef = useRef(false);
  // The same payment tried again keeps the same key, so the server never records it twice.
  const attemptRef = useRef<{ fingerprint: string; requestKey: string } | null>(null);
  const [payments, setPayments] = useState(0);

  async function record() {
    if (!canRecord || recordingRef.current) return;
    const student = students.find((item) => item.accountId === accountId)?.label ?? "this student";
    const sure = await confirm({
      title: `Record ${money(total)} received?`,
      message: `${method === "CHEQUE" ? "Cheque" : "Cash"} payment from ${student} for ${selectedRows.length} instalment${selectedRows.length === 1 ? "" : "s"}. A recorded payment cannot be edited.`,
      confirmLabel: "Yes, record it",
      confirmTone: "primary",
    });
    if (!sure || recordingRef.current) return;
    recordingRef.current = true;
    setBusy(true);
    setPayError("");
    let recorded = false;
    try {
      const body: Record<string, unknown> = {
        studentFeeAccountId: accountId,
        installmentIds: selectedRows.map((row) => row.invoiceId),
        amount: total,
        method,
      };
      if (method === "CHEQUE") {
        body.chequeNumber = chequeNumber.trim();
        body.chequeDate = chequeDate;
        body.chequeBank = chequeBank.trim();
      }
      const fingerprint = JSON.stringify(body);
      if (attemptRef.current?.fingerprint !== fingerprint) attemptRef.current = { fingerprint, requestKey: crypto.randomUUID() };
      body.requestKey = attemptRef.current.requestKey;
      const { data } = await api.post<{ paymentId: string }>(`/tenants/${tenantId}/payments/offline`, body);
      recorded = true;
      attemptRef.current = null;
      setSelected({});
      setPayments((n) => n + 1);
      const receiptResponse = await api.get<FeeReceiptDetails>(
        `/tenants/${tenantId}/payments/${data.paymentId}/receipt`,
      );
      setReceipt(receiptResponse.data);
      // Refresh so the paid instalments drop out of the list.
      const refreshed = await api.get<Invoice[]>(`/tenants/${tenantId}/fee-invoices`, {
        params: { institutionId, q: search.trim() || undefined },
      });
      setRows(refreshed.data);
      setSelected({});
      setChequeNumber("");
      setChequeDate("");
      setChequeBank("");
    } catch (cause) {
      setPayError(recorded
        ? "The payment was recorded. Do not record it again. Press Search, then open its receipt under Payments made."
        : getApiErrorMessage(cause));
    } finally {
      recordingRef.current = false;
      setBusy(false);
    }
  }

  return (
    <div className="app-page">
      <PageHeader
        title="Collect fees"
        description="Find a student, choose the instalments being paid, and record a cash or cheque payment. A receipt is made for every payment."
      />

      <Panel title="Find the student" description="Search by name or admission number in the chosen school.">
        <Form className="app-filter-bar" onSubmit={search_}>
          {!activeInstitutionId && (
            <InstitutionPicker
              id="collect-institution"
              institutions={institutions}
              value={chosenInstitutionId}
              onChange={setChosenInstitutionId}
            />
          )}
          <TextField
            id="collect-search"
            label="Student name or admission number"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
          <Button type="submit" busy={loading} disabled={!institutionId || loading}>
            Search
          </Button>
          {!institutionId && <p className="eds-field__hint">Choose a school to search.</p>}
        </Form>
        {loadError && <Notice tone="danger" inline>{loadError}</Notice>}
        {searched && !loadError && students.length > 0 && (
          <SelectField
            id="collect-student"
            label="Student"
            value={accountId}
            onChange={(e) => setAccountId(e.target.value)}
          >
            <option value="">Choose a student</option>
            {students.map((student) => (
              <option key={student.accountId} value={student.accountId}>
                {student.label}
                {student.due > 0 ? ` — ${money(student.due)} due` : " — nothing due"}
              </option>
            ))}
          </SelectField>
        )}
        {searched && !loadError && students.length === 0 && (
          <Notice tone="info" inline>
            {search.trim()
              ? "No student with this name or number has a fee invoice yet. Check the spelling first."
              : "No student has a fee invoice yet."}{" "}
            A student appears here only after three steps: the fees of their class are typed, a second person approves
            them, and the invoices are created on the Fee structures page.
            {canOpenFeeStructures && (
              <>
                {" "}
                <Link className="app-link" to="/finance/structures">Open Fee structures</Link>
              </>
            )}
          </Notice>
        )}
      </Panel>

      {accountId && (
        <Panel title="Instalments to pay" description="Tick the whole instalments the student is paying now.">
          <DataTable
            headers={["Pay", "Instalment", "Due date", "Amount", "Still to pay", "Status"]}
            ariaLabel="Instalments"
            empty={studentRows.length === 0}
            emptyMessage="This student has no instalments."
          >
            {studentRows.map((row) => (
              <tr key={row.invoiceId}>
                <td>
                  <CheckboxField
                    id={`pay-${row.invoiceId}`}
                    label=""
                    aria-label={`Pay instalment ${row.installmentNumber}${row.libraryFine ? ", library fine" : ""}`}
                    checked={Boolean(selected[row.invoiceId])}
                    disabled={!payable(row)}
                    onChange={(e) =>
                      setSelected((current) => ({ ...current, [row.invoiceId]: e.target.checked }))
                    }
                  />
                </td>
                <td>
                  #{row.installmentNumber} {row.libraryFine && <Badge tone="info">Library fine</Badge>}
                </td>
                <td>{formatDay(row.dueDate)}</td>
                <td>{money(row.netDue)}</td>
                <td>
                  <strong>{money(row.outstandingAmount)}</strong>
                </td>
                <td>
                  <StatusBadge value={row.status} />
                </td>
              </tr>
            ))}
          </DataTable>

          <div className="app-form" style={{ marginTop: "var(--space-4)" }}>
            <SelectField
              id="collect-method"
              label="How was it paid?"
              value={method}
              onChange={(e) => setMethod(e.target.value)}
            >
              <option value="CASH">Cash</option>
              <option value="CHEQUE">Cheque</option>
            </SelectField>
            {method === "CHEQUE" && (
              <div className="app-form-grid">
                <TextField
                  id="cheque-number"
                  label="Cheque number"
                  required
                  value={chequeNumber}
                  onChange={(e) => setChequeNumber(e.target.value)}
                />
                <TextField
                  id="cheque-date"
                  label="Cheque date"
                  type="date"
                  required
                  value={chequeDate}
                  onChange={(e) => setChequeDate(e.target.value)}
                />
                <TextField
                  id="cheque-bank"
                  label="Bank"
                  required
                  value={chequeBank}
                  onChange={(e) => setChequeBank(e.target.value)}
                />
              </div>
            )}
            {payError && <Notice tone="danger" inline>{payError}</Notice>}
            <Notice tone="info" inline>
              Total to collect: <strong>{money(total)}</strong> for {selectedRows.length} instalment
              {selectedRows.length === 1 ? "" : "s"}. A payment must cover each chosen instalment in full.
            </Notice>
            <div className="app-inline-actions">
              <Button onClick={() => void record()} busy={busy} disabled={!canRecord}>
                Record payment
              </Button>
              {blocker && <p className="eds-field__hint">{blocker}</p>}
            </div>
          </div>
        </Panel>
      )}

      {accountId && <PaymentHistory tenantId={tenantId} accountId={accountId} version={payments} />}
      {confirmDialog}

      {receipt && (
        <Modal
          isOpen
          onClose={() => setReceipt(null)}
          kicker="PAYMENT RECORDED"
          title="Payment recorded"
          titleId="collect-receipt-title"
          description="The payment is saved and the receipt is ready. Print or save it for the student."
          size="lg"
        >
          <div className="app-form">
            <PrintableFeeReceipt receipt={receipt} />
            <footer className="app-modal__footer">
              <Button onClick={() => setReceipt(null)}>Done</Button>
            </footer>
          </div>
        </Modal>
      )}
    </div>
  );
}
