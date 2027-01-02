import { formatDateTime, formatDay } from "../../../utils/dateUtils";
import { paymentMethodText } from "../lib/feeAccount";
import "./PrintableFeeReceipt.css";

export type FeeReceiptDetails = {
  receiptLabel: string;
  paymentId: string;
  studentName: string;
  studentCode?: string | null;
  institutionName: string;
  paidAt: string;
  paymentMethod: string;
  amount: number;
  currency?: string;
  allocations: Array<{ installmentNumber: number; dueDate: string; amount: number; libraryFine?: boolean }>;
};

type Props = { receipt: FeeReceiptDetails };

/**
 * A printable document, not an on-screen control. It deliberately keeps fixed colours so the
 * paper copy looks the same in light and dark theme and on any printer; do not convert these to
 * theme tokens. ReceiptDialog has the print and save buttons.
 */
export default function PrintableFeeReceipt({ receipt }: Props) {
  const currency = receipt.currency || "INR";
  const money = (value: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency }).format(Number(value || 0));

  return (
    <article className="fee-receipt-sheet relative mx-auto w-full max-w-3xl overflow-hidden rounded-xl border border-[var(--color-print-border)] bg-[var(--color-print-paper)] p-4 text-[var(--color-print-ink)] sm:p-6 shadow-sm print:max-w-none print:rounded-none print:border-0 print:shadow-none">
      <div aria-hidden="true" className="pointer-events-none absolute inset-0 flex items-center justify-center overflow-hidden">
        <span className="rotate-[-28deg] select-none text-6xl font-black tracking-widest text-[var(--color-print-rule)] opacity-10">EDU 360</span>
      </div>
      <div className="relative">
        <header className="flex flex-col justify-between gap-4 border-b border-[var(--color-print-border)] pb-5 sm:flex-row">
          <div className="min-w-0"><p className="text-xs font-semibold uppercase tracking-[0.2em] text-[var(--p-green-700)]">Official fee receipt</p><h3 className="mt-2 break-words text-2xl font-bold text-[var(--color-print-ink)]">{receipt.institutionName}</h3><p className="mt-1 text-sm text-[var(--color-print-muted)]">Student finance and accounts</p></div>
          <div className="sm:text-right"><p className="text-xs uppercase text-[var(--color-print-muted)]">Receipt number</p><p className="mt-1 text-lg font-semibold text-[var(--color-print-ink)]">{receipt.receiptLabel}</p></div>
        </header>
        <dl className="grid gap-4 py-5 text-sm sm:grid-cols-2">
          <div className="min-w-0"><dt className="text-[var(--color-print-muted)]">Received from</dt><dd className="mt-1 break-words font-semibold text-[var(--color-print-ink)]">{receipt.studentName}{receipt.studentCode ? ` (${receipt.studentCode})` : ""}</dd></div>
          <div><dt className="text-[var(--color-print-muted)]">Payment date</dt><dd className="mt-1 font-semibold text-[var(--color-print-ink)]">{formatDateTime(receipt.paidAt)}</dd></div>
          <div><dt className="text-[var(--color-print-muted)]">Payment method</dt><dd className="mt-1 font-semibold text-[var(--color-print-ink)]">{paymentMethodText(receipt.paymentMethod)}</dd></div>
          <div><dt className="text-[var(--color-print-muted)]">Amount received</dt><dd className="mt-1 text-xl font-bold text-[var(--color-print-ink)]">{money(receipt.amount)}</dd></div>
        </dl>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-y border-[var(--color-print-border)] text-xs uppercase text-[var(--color-print-muted)]"><tr><th className="px-3 py-3">Paid for</th><th className="px-3 py-3">Due date</th><th className="px-3 py-3 text-right">Amount</th></tr></thead>
            <tbody className="divide-y divide-[var(--color-print-border)]">{receipt.allocations.map((item, index) => <tr key={index}><td className="px-3 py-3">{item.libraryFine ? "Library fine" : `Instalment ${item.installmentNumber}`}</td><td className="px-3 py-3">{formatDay(item.dueDate)}</td><td className="px-3 py-3 text-right tabular-nums">{money(item.amount)}</td></tr>)}</tbody>
            <tfoot><tr><td colSpan={2} className="px-3 py-4 text-right font-semibold text-[var(--color-print-ink)]">Total received</td><td className="px-3 py-4 text-right font-bold tabular-nums text-[var(--color-print-ink)]">{money(receipt.amount)}</td></tr></tfoot>
          </table>
        </div>
        <footer className="mt-8 border-t border-dashed border-[var(--color-print-rule)] pt-4 text-xs leading-5 text-[var(--color-print-muted)]">
          <p>This receipt was made by computer and needs no signature. Check the receipt number with the institution before you rely on a printed copy.</p>
        </footer>
      </div>
    </article>
  );
}
