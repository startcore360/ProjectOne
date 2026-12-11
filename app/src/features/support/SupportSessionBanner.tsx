import { useSupportSession } from "./useSupportSession";
import { Button } from "../../design-system/components";
import "./SupportSessionDashboard.css";

export function SupportSessionBanner() {
  const { session, isSupportSession, endSupportSession } = useSupportSession();
  if (!isSupportSession || !session) return null;

  return (
    <div role="alert" className="support-banner">
      <div>
        <strong>READ-ONLY SUPPORT SESSION</strong>
        <div className="support-banner__detail">
          Ticket {session.ticketNumber ?? "support"} · Ends {session.expiresAt ? new Date(session.expiresAt).toLocaleString() : "within one hour"}
        </div>
      </div>
      <Button type="button" variant="secondary" onClick={endSupportSession}>
        End session
      </Button>
    </div>
  );
}
