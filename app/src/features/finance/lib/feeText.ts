/** Plain-word text helpers shared by the fee screens. */

export const money = (n: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 }).format(Number(n || 0));

/** A fee structure status in plain words. */
export function plainStatus(status: string) {
  switch (status) {
    case "DRAFT": return "Not sent";
    case "PENDING_APPROVAL": return "Waiting for approval";
    case "LIVE": return "Approved";
    case "REJECTED": return "Sent back";
    case "SUPERSEDED": return "Replaced by a newer version";
    default: return status.charAt(0) + status.slice(1).toLowerCase().replace(/_/g, " ");
  }
}
