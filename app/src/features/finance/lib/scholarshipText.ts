import type { AwardListRow, Scheme } from "../api/scholarshipService";
import { money } from "./feeText";

const SCHEME_STATUS: Record<string, string> = { DRAFT: "Draft", ACTIVE: "In use", RETIRED: "Closed" };
export const schemeStatus = (status: string) => SCHEME_STATUS[status] ?? status;

export function listStatus(list: Pick<AwardListRow, "status" | "requestStatus">) {
  switch (list.status) {
    case "DRAFT": return "Not sent";
    case "PENDING_APPROVAL": return "Waiting for approval";
    case "APPROVED": return "Approved";
    default: return list.requestStatus === "CANCELLED" ? "Taken back" : "Sent back";
  }
}

export const benefit = (scheme: Pick<Scheme, "benefitType" | "benefitValue">) =>
  scheme.benefitType === "PERCENT" ? `${Number(scheme.benefitValue)}% of the fees` : money(scheme.benefitValue);

const UNUSED: Record<string, string> = {
  STUDENT_LEFT: "The student has left",
  ACCOUNT_CLOSED: "The fee account is closed",
  NO_FEES: "No fees yet for this scheme",
  ALL_PAID: "All instalments are paid",
  ONLINE_PAYMENT_OPEN: "An online payment is in progress",
  DUES_TOO_SMALL: "More than the unpaid fees",
};
export const unusedText = (reason: string | null) => (reason ? UNUSED[reason] ?? "Cannot be used" : "");
