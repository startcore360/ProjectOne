import { PLATFORM_PAGE_ACTIONS, usePlatformAccess } from "../../platformAccess";
import { platformOpsService, type SupportAccessGrantItem, type SupportTicketItem } from "../../api/platformOpsService";
import { formatDay } from "../../../../utils/dateUtils";
import { DashColumns, DashboardHero, DashboardShell, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "../../../dashboard/components/kit";
import {
  asList, isEscalated, isOpenTicket, oldestFirst, plural, sourceCard, useRefresh, useSource,
} from "./platformDash";
import { useFourCards } from "./platformFillers";

const row = (ticket: SupportTicketItem, tone: WorkItem["tone"]): WorkItem => ({
  key: ticket.supportTicketId, icon: "users", tone, title: ticket.subject,
  detail: `${ticket.ticketNumber} · ${ticket.priority.toLowerCase()} priority · raised ${formatDay(ticket.createdAt)}${ticket.assignedTo ? "" : " · unassigned"}`,
  to: `/platform/tickets/${ticket.supportTicketId}`, action: "Open ticket",
});

export function SupportManagerDashboard() {
  const { can, canAny } = usePlatformAccess();
  const { refreshKey, updatedAt, refresh } = useRefresh();
  const ticketRead = can("SUPPORT_TICKET_MANAGE");
  const accessRead = can("SUPPORT_ACCESS_USE");

  const tickets = useSource<SupportTicketItem[]>(ticketRead, refreshKey, async () => asList(await platformOpsService.listSupportTickets()));
  const grants = useSource<SupportAccessGrantItem[]>(accessRead, refreshKey, async () => asList(await platformOpsService.listActiveGrants()));

  const open = oldestFirst((tickets.data ?? []).filter(isOpenTicket));
  const escalated = open.filter(isEscalated);
  const unassigned = open.filter((ticket) => !ticket.assignedTo);

  const { cards, loading } = useFourCards([
    sourceCard(tickets, { key: "escalated", label: "Escalated tickets", icon: "alert", to: "/platform/tickets" }, () => ({
      value: escalated.length, context: escalated.length ? "Need a senior reply" : "None escalated", tone: escalated.length ? "urgent" : "good",
    })),
    sourceCard(tickets, { key: "open", label: "Open tickets", icon: "file-text", to: "/platform/tickets" }, () => ({
      value: open.length, context: open.length ? `Oldest raised ${formatDay(open[0].createdAt)}` : "No ticket is open",
    })),
    sourceCard(tickets, { key: "unassigned", label: "Unassigned tickets", icon: "users", to: "/platform/tickets" }, () => ({
      value: unassigned.length, context: unassigned.length ? "Waiting for an owner" : "Every ticket has an owner", tone: unassigned.length ? "warning" : "good",
    })),
    sourceCard(grants, { key: "access", label: "Active support access", icon: "shield", to: "/platform/support" }, (rows) => ({
      value: rows.length, context: "Allowed by institutions, not yet ended", tone: "info",
    })),
    // Stand-in, used when support access is not allowed.
    sourceCard(tickets, { key: "resolved", label: "Resolved tickets", icon: "check-circle", to: "/platform/tickets" }, (rows) => ({
      value: rows.filter((ticket) => !isOpenTicket(ticket)).length, context: "Resolved or closed",
    })),
  ], refreshKey);

  const hero: DashboardHeroProps = escalated.length
    ? { kicker: "Needs you first", title: `${plural(escalated.length, "ticket is", "tickets are")} escalated`, text: `Oldest: ${escalated[0].subject}`, to: `/platform/tickets/${escalated[0].supportTicketId}`, action: "Open ticket" }
    : unassigned.length
      ? { kicker: "Next step", title: `${plural(unassigned.length, "ticket has", "tickets have")} no owner`, text: "Assign each one so it gets an answer.", to: "/platform/tickets", action: "Assign tickets" }
      : open.length
        ? { kicker: "Next step", title: `${plural(open.length, "ticket is", "tickets are")} open`, text: `Oldest: ${open[0].subject}`, to: `/platform/tickets/${open[0].supportTicketId}`, action: "Open ticket" }
        : tickets.status === "loading"
          ? { kicker: "Today", title: "Checking tickets…", text: "Reading the support queue." }
          : tickets.status === "error"
            ? { kicker: "Today", title: "Tickets could not load", text: "Use Try again on a ticket card." }
            : tickets.status === "denied"
              ? { kicker: "Today", title: "Your support workspace", text: "Ticket work is not part of your role." }
              : { kicker: "Today", title: "The support queue is clear", text: "No ticket is open." };

  const listProps = {
    loading: tickets.status === "loading",
    error: tickets.status === "error" ? "Tickets could not be loaded." : null,
    onRetry: tickets.retry,
  };

  return (
    <DashboardShell
      title="Support Manager dashboard"
      subtitle="Support queue and access"
      onRefresh={refresh}
      refreshing={tickets.busy || grants.busy}
      updatedAt={updatedAt}
    >
      <DashboardHero {...hero} />
      <KpiRow cards={cards} loading={loading} />
      {ticketRead && (
        <DashColumns>
          <WorkList {...listProps} title="Escalated tickets" description="Oldest first" items={escalated.slice(0, 5).map((ticket) => row(ticket, "urgent"))}
            emptyTitle="Nothing escalated" emptyText="Escalated tickets will appear here." />
          <WorkList {...listProps} title="Oldest open tickets" description="Not escalated, oldest first"
            items={open.filter((ticket) => !isEscalated(ticket)).slice(0, 5).map((ticket) => row(ticket, ticket.assignedTo ? "neutral" : "warning"))}
            emptyTitle="No other open tickets" emptyText="New requests will appear here."
            link={{ label: "All tickets", to: "/platform/tickets" }} />
        </DashColumns>
      )}
      <ShortcutGrid items={[
        ...(canAny(PLATFORM_PAGE_ACTIONS.tickets) ? [{ label: "Support tickets", description: "Assign and answer requests", to: "/platform/tickets" }] : []),
        ...(canAny(PLATFORM_PAGE_ACTIONS.support) ? [{ label: "Support access", description: "Open a read-only session", to: "/platform/support" }] : []),
        ...(can("PLATFORM_REPORTS_VIEW") ? [{ label: "Reports", description: "Support figures", to: "/platform/reports" }] : []),
      ]} />
    </DashboardShell>
  );
}
