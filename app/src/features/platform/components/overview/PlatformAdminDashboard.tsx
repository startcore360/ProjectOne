import { PLATFORM_PAGE_ACTIONS, usePlatformAccess } from "../../platformAccess";
import { platformOpsService, type SupportTicketItem } from "../../api/platformOpsService";
import { platformTenantService, type TenantItem } from "../../api/platformTenantService";
import { formatDay } from "../../../../utils/dateUtils";
import { DashboardHero, DashboardShell, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "../../../dashboard/components/kit";
import {
  asList, getAllTenants, isEscalated, isOpenTicket, listState, oldestFirst, plural,
  sourceCard, useRefresh, useSource,
} from "./platformDash";
import { useFourCards } from "./platformFillers";

type TenantWork = { tenants: TenantItem[]; failed: TenantItem[] };
type BackupRow = { tenantId: string; stale?: boolean };

export function PlatformAdminDashboard() {
  const { can, canAny } = usePlatformAccess();
  const { refreshKey, updatedAt, refresh } = useRefresh();
  const tenantRead = canAny(PLATFORM_PAGE_ACTIONS.tenants);
  const setupRead = canAny(["TENANT_CREATE", "TENANT_SETTINGS"]);
  const ticketRead = can("SUPPORT_TICKET_MANAGE");
  const backupRead = can("BACKUP_STATUS_VIEW");

  const tenants = useSource<TenantWork>(tenantRead, refreshKey, async () => {
    const all = await getAllTenants();
    // Only a tenant whose setup never finished (still CREATED) can have a failed setup.
    const created = setupRead ? all.filter((tenant) => tenant.state === "CREATED") : [];
    const checked = await Promise.all(created.map(async (tenant) => {
      const response = await platformTenantService.getProvisioning(tenant.tenantId);
      return response.data.overallStatus === "FAILED" ? tenant : null;
    }));
    return { tenants: all, failed: checked.filter((tenant): tenant is TenantItem => tenant !== null) };
  });
  const tickets = useSource<SupportTicketItem[]>(ticketRead, refreshKey, async () => asList(await platformOpsService.listSupportTickets()));
  const backups = useSource<BackupRow[] | null>(backupRead, refreshKey, async () => {
    const rows = (await platformOpsService.getPlatformBackupStatus()).tenants as BackupRow[] | undefined;
    // Without the server's own "stale" flag there is nothing to count.
    return Array.isArray(rows) && rows.length > 0 && rows.every((row) => typeof row.stale === "boolean") ? rows : null;
  });

  const trials = tenants.data?.tenants.filter((tenant) => tenant.state === "TRIAL") ?? [];
  const failed = tenants.data?.failed ?? [];
  const open = oldestFirst((tickets.data ?? []).filter(isOpenTicket));
  const escalated = open.filter(isEscalated);
  const stale = (backups.data ?? []).filter((row) => row.stale === true);
  const backupsNotMeasured = backups.status === "ready" && backups.data === null;
  const nameOf = (tenantId: string) => tenants.data?.tenants.find((tenant) => tenant.tenantId === tenantId)?.tenantName ?? "An institution";

  const { cards, loading } = useFourCards([
    sourceCard(tenants, {
      key: "activation", label: "Tenants pending activation", icon: "clock", to: "/platform/tenants",
    }, () => ({ value: trials.length, context: "On trial, not yet activated", tone: trials.length ? "warning" : "good" })),
    setupRead ? sourceCard(tenants, {
      key: "setups", label: "Failed setups", icon: "alert", to: "/platform/tenants",
    }, () => ({ value: failed.length, context: failed.length ? "Retry setup from the institution" : "No setup has failed", tone: failed.length ? "urgent" : "good" })) : null,
    sourceCard(tickets, {
      key: "tickets", label: "Open tickets", icon: "users", to: "/platform/tickets",
    }, () => ({ value: open.length, context: escalated.length ? `${escalated.length} escalated` : "None escalated", tone: escalated.length ? "warning" : "neutral" })),
    backupsNotMeasured ? null : sourceCard(backups, {
      key: "backups", label: "Backup alerts", icon: "archive", to: "/platform/backup-status",
    }, () => ({ value: stale.length, context: stale.length ? "Backups out of date" : "Backups are up to date", tone: stale.length ? "urgent" : "good" })),
    // Stand-ins, used only when a figure above is not allowed or not measured.
    sourceCard(tenants, { key: "active", label: "Active institutions", icon: "check-circle", to: "/platform/tenants" }, (data) => ({
      value: data.tenants.filter((tenant) => tenant.state === "ACTIVE").length, context: "Live on the platform",
    })),
    sourceCard(tickets, { key: "escalated", label: "Escalated tickets", icon: "bell", to: "/platform/tickets" }, () => ({
      value: escalated.length, context: "Need a senior reply",
    })),
    sourceCard(tenants, { key: "all", label: "All institutions", icon: "building", to: "/platform/tenants" }, (data) => ({
      value: data.tenants.length, context: "In every state",
    })),
  ], refreshKey);

  const items: WorkItem[] = [
    ...failed.map((tenant): WorkItem => ({
      key: `failed-${tenant.tenantId}`, icon: "alert", tone: "urgent", title: `${tenant.tenantName}: setup failed`,
      detail: `${tenant.subdomain} · ${tenant.planName}`, to: `/platform/tenants/${tenant.tenantId}`, action: "Retry setup",
    })),
    ...stale.map((row): WorkItem => ({
      key: `backup-${row.tenantId}`, icon: "archive", tone: "urgent", title: `${nameOf(row.tenantId)}: backup out of date`,
      to: can("BACKUP_STATUS_VIEW") ? "/platform/backup-status" : undefined, action: "Check backup",
    })),
    ...oldestFirst(trials).map((tenant): WorkItem => ({
      key: `trial-${tenant.tenantId}`, icon: "clock", tone: "warning", title: `${tenant.tenantName ?? "An institution"}: waiting for activation`,
      detail: tenant.trialEndsAt ? `Trial ends ${formatDay(tenant.trialEndsAt)}` : "No trial end date set",
      to: `/platform/tenants/${tenant.tenantId}`, action: "Open",
    })),
    ...[...escalated, ...open.filter((ticket) => !isEscalated(ticket))].map((ticket): WorkItem => ({
      key: `ticket-${ticket.supportTicketId}`, icon: "users", tone: isEscalated(ticket) ? "warning" : "neutral", title: ticket.subject,
      detail: `${ticket.ticketNumber} · raised ${formatDay(ticket.createdAt)}${isEscalated(ticket) ? " · escalated" : ""}`,
      to: `/platform/tickets/${ticket.supportTicketId}`, action: "Open ticket",
    })),
  ];
  const shown = items.slice(0, 6);
  const list = listState([tenants, tickets, backups], items.length);

  const hero: DashboardHeroProps = failed.length
    ? { kicker: "Needs you first", title: `${plural(failed.length, "institution setup", "institution setups")} failed`, text: "The institution cannot sign in until setup is retried.", to: "/platform/tenants", action: "Retry setup" }
    : stale.length
      ? { kicker: "Needs you first", title: `${plural(stale.length, "backup is", "backups are")} out of date`, text: "No successful backup in the expected time.", to: "/platform/backup-status", action: "Check backups" }
      : escalated.length
        ? { kicker: "Needs you first", title: `${plural(escalated.length, "ticket is", "tickets are")} escalated`, text: "These need a senior reply.", to: "/platform/tickets", action: "Open tickets" }
        : trials.length
          ? { kicker: "Next step", title: `${plural(trials.length, "institution is", "institutions are")} waiting for activation`, text: "Check payment, then ask for activation before the trial ends.", to: "/platform/tenants", action: "Open institutions" }
          : open.length
            ? { kicker: "Next step", title: `${plural(open.length, "ticket is", "tickets are")} open`, text: "Start with the oldest one.", to: "/platform/tickets", action: "Open tickets" }
            : list.loading
              ? { kicker: "Today", title: "Checking what needs you…", text: "Reading institutions, tickets and backups." }
              : list.failed
                ? { kicker: "Today", title: "Some checks could not load", text: "Use Try again on the card that failed." }
                : { kicker: "Today", title: "Nothing urgent right now", text: "No failed setups, overdue backups or open tickets." };

  return (
    <DashboardShell
      title="Platform Admin dashboard"
      subtitle="Institution setup, support and daily running"
      onRefresh={refresh}
      refreshing={tenants.busy || tickets.busy || backups.busy}
      updatedAt={updatedAt}
    >
      <DashboardHero {...hero} />
      <KpiRow cards={cards} loading={loading} />
      <p className="po-not-measured">Not measured yet: failed background jobs{backupsNotMeasured ? " · backups" : ""}.</p>
      <WorkList
        title="Work to follow up"
        description={items.length > shown.length ? `Showing ${shown.length} of ${items.length}, most urgent first` : "Most urgent first"}
        items={shown}
        loading={list.loading}
        error={list.error}
        onRetry={list.onRetry}
        link={tenantRead ? { label: "All institutions", to: "/platform/tenants" } : undefined}
      />
      <ShortcutGrid items={[
        ...(tenantRead ? [{ label: "Institutions", description: "Set up and follow institutions", to: "/platform/tenants" }] : []),
        ...(ticketRead ? [{ label: "Support tickets", description: "Assign and answer requests", to: "/platform/tickets" }] : []),
        ...(backupRead ? [{ label: "Backup status", description: "Last backup of each institution", to: "/platform/backup-status" }] : []),
        ...(can("RELEASE_MANAGE") ? [{ label: "Releases", description: "Versions and database updates", to: "/platform/releases" }] : []),
      ]} />
    </DashboardShell>
  );
}
