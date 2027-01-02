import type { BadgeTone } from "../../../design-system/components/Badge";

/** Shapes and plain words for the student account, the receipts and the discount requests. */

export type FeeAccountFound = { accountId: string; studentName: string; studentCode: string; stillToPay: number };
export type MyFeeAccount = { accountId: string; studentName: string; institutionName: string };

export type LedgerLine = {
  ledgerEntryId: string;
  postingDate: string;
  entryType: string;
  direction: "DEBIT" | "CREDIT";
  amount: number;
  paymentId?: string | null;
  feeItemName?: string | null;
  installmentNumber?: number | null;
  receiptLabel?: string | null;
  receiptStatus?: string | null;
  reversedEntryType?: string | null;
  libraryFine?: boolean;
  runningBalance: number;
};

export type LibraryFineLine = {
  fineId: string;
  bookTitle?: string | null;
  bookDueDate: string;
  amount: number;
  paidAmount: number;
  waivedAmount: number;
  stillToPay: number;
  onFeeAccount: boolean;
};

export type StudentAccount = {
  account: {
    accountId: string;
    institutionId: string;
    status: string;
    studentName: string;
    studentCode: string;
    institutionName?: string | null;
  };
  balance: { creditBalance: number; stillToPay: number; overdue: number; olderFeesNotListed: boolean };
  entries: LedgerLine[];
  libraryFines: LibraryFineLine[];
};

export type AccountInvoice = {
  invoiceId: string;
  installmentNumber: number;
  dueDate: string;
  baseAmount: number;
  concessionAmount: number;
  scholarshipAmount: number;
  lateFeeAmount: number;
  lateFeeWaiverAmount?: number;
  paidAmount: number;
  outstandingAmount: number;
  status: string;
  libraryFine?: boolean;
  receiptPaymentId?: string | null;
};

export type ReceiptRow = {
  paymentId: string;
  receiptLabel: string;
  status: string;
  amount: number;
  financialYear: string;
  paidAt: string;
  paymentMethod: string;
  studentName: string;
  studentCode: string;
};

export type DiscountRequest = {
  concessionId: string;
  requestedAt: string;
  amount: number;
  reason: string;
  status: string;
  studentFeeAccountId: string;
  studentName: string;
  studentCode: string;
  installmentNumber?: number | null;
  dueDate?: string | null;
  installmentStatus?: string | null;
  feeItemName?: string | null;
  requestedByName?: string | null;
  waitingFor?: string | null;
  decidedByName?: string | null;
  decidedAt?: string | null;
  rejectReason?: string | null;
};

const WHAT: Record<string, string> = {
  CHARGE: "Fee",
  LATE_FEE: "Late payment fine",
  CONCESSION: "Discount",
  SCHOLARSHIP: "Scholarship",
  LATE_FEE_WAIVER: "Late payment fine waived",
  PAYMENT: "Payment",
  CREDIT_ADDED: "Extra money kept on the account",
  CREDIT_APPLIED: "Paid from the extra money",
  CREDIT_CONSUMED: "Extra money used",
};

/** One account line in plain words, for example "Tuition, instalment 1". */
export function lineText(line: LedgerLine): string {
  const reversed = line.entryType === "REVERSAL";
  const type = reversed ? line.reversedEntryType ?? "" : line.entryType;
  let text = WHAT[type] ?? "Correction";
  if (type === "CHARGE") text = line.libraryFine ? "Library fine" : line.feeItemName || "Fee";
  else if ((type === "CONCESSION" || type === "SCHOLARSHIP") && line.feeItemName) text += ` on ${line.feeItemName}`;
  if (line.installmentNumber != null) text += `, instalment ${line.installmentNumber}`;
  return reversed ? `Cancelled: ${text}` : text;
}

/** How a payment was made, in plain words. */
export function paymentMethodText(method: string): string {
  switch (method) {
    case "CASH": return "Cash";
    case "CHEQUE": return "Cheque";
    case "RAZORPAY": return "Online (Razorpay)";
    case "STRIPE": return "Online (Stripe)";
    case "GATEWAY": return "Online";
    default: return method;
  }
}

export function invoiceState(invoice: AccountInvoice): { text: string; tone: BadgeTone } {
  if (invoice.status === "CANCELLED") return { text: "Cancelled", tone: "neutral" };
  if (invoice.status === "PAID") return { text: "Paid", tone: "success" };
  if (Number(invoice.outstandingAmount) <= 0) return { text: "Nothing to pay", tone: "success" };
  return invoice.status === "OVERDUE" ? { text: "Overdue", tone: "warning" } : { text: "Not paid", tone: "neutral" };
}

/** The late fine that still counts: charged minus waived. */
export const lateFineOf = (row: AccountInvoice) => Number(row.lateFeeAmount) - Number(row.lateFeeWaiverAmount ?? 0);

export const isOpenInvoice = (invoice: AccountInvoice) =>
  invoice.status !== "PAID" && invoice.status !== "CANCELLED" && Number(invoice.outstandingAmount) > 0;

export function requestState(status: string): { text: string; tone: BadgeTone } {
  switch (status) {
    case "REQUESTED": return { text: "Waiting for approval", tone: "warning" };
    case "APPLIED": return { text: "Approved", tone: "success" };
    case "REJECTED": return { text: "Rejected", tone: "danger" };
    case "CANCELLED": return { text: "Cancelled", tone: "neutral" };
    default: return { text: status, tone: "neutral" };
  }
}
