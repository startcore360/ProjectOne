import { humanizeCode } from "../../components/common/humanize";

/**
 * One place that turns stored codes (ACTIVE, LEAVE_OF_ABSENCE, LEGAL_GUARDIAN ...) into plain
 * sentence-case words for the screen. Replaces the several local copies that used to live in
 * the user pages and panels.
 */

export { humanizeCode };

const STUDENT_STATUS_LABELS: Record<string, string> = {
  ACTIVE: "Active",
  LEAVE_OF_ABSENCE: "Leave of absence",
  SUSPENDED: "Suspended",
  EXPELLED: "Expelled",
  WITHDRAWN: "Withdrawn",
  TRANSFERRED: "Transferred",
  GRADUATED: "Graduated",
};

export function studentStatusLabel(value: string): string {
  return STUDENT_STATUS_LABELS[value] ?? humanizeCode(value);
}

const RELATIONSHIP_LABELS: Record<string, string> = {
  FATHER: "Father",
  MOTHER: "Mother",
  LEGAL_GUARDIAN: "Legal guardian",
  OTHER: "Other",
};

export function relationshipLabel(value: string): string {
  return RELATIONSHIP_LABELS[value] ?? humanizeCode(value);
}

const DOCUMENT_STATUS_LABELS: Record<string, string> = {
  PENDING: "Not checked yet",
  SUBMITTED: "Waiting for check",
  VERIFIED: "Verified",
  REJECTED: "Rejected",
};

export function documentStatusLabel(value: string): string {
  return DOCUMENT_STATUS_LABELS[value] ?? humanizeCode(value);
}

const SCAN_STATUS_LABELS: Record<string, string> = {
  CLEAN: "Clean",
  PENDING: "Waiting",
  INFECTED: "Problem found",
};

export function scanStatusLabel(value: string): string {
  return SCAN_STATUS_LABELS[value] ?? humanizeCode(value);
}
