import { Badge } from "../../../design-system/components";
import { statusPresentation } from "../lib/checkInPresentation";

export function CheckInStatusBadge({ status }: { status: string }) {
  const view = statusPresentation(status);
  return <Badge tone={view.tone}>{view.label}</Badge>;
}
