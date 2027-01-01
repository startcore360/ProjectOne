import { useAppSelector } from "../../../../store/hooks";
import { renderGreeting } from "../../../../utils/greeting";
import { formatDay } from "../../../../utils/dateUtils";
import { usePlatformAccess } from "../../platformAccess";
import { platformDataProtectionService, type RetentionChangeRequestDto } from "../../api/platformDataProtectionService";
import type { DeletionRequestDto, ExportRequestDto } from "../../api/platformTenantService";
import { DashboardHero, DashboardShell, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "../../../dashboard/components/kit";
import { asList, listState, plural, sourceCard, useRefresh, useSource } from "./platformDash";
import { useFourCards } from "./platformFillers";

const QUEUE = "/platform/data-protection";

export function DataProtectionOfficerDashboard() {
  const displayName = useAppSelector((state) => state.auth.user?.displayName);
  const { can, canAny } = usePlatformAccess();
  const { refreshKey, updatedAt, refresh } = useRefresh();

  const exports = useSource<ExportRequestDto[]>(can("TENANT_EXPORT_APPROVE"), refreshKey,
    async () => asList((await platformDataProtectionService.listExports()).data));
  const deletions = useSource<DeletionRequestDto[]>(can("TENANT_DELETION_APPROVE"), refreshKey,
    async () => asList((await platformDataProtectionService.listDeletions()).data));
  const retention = useSource<RetentionChangeRequestDto[]>(canAny(["RETENTION_CHANGE_APPROVE", "TENANT_SETTINGS"]), refreshKey,
    async () => asList((await platformDataProtectionService.listRetentionChanges()).data));

  const waiting = <T extends { status: string }>(rows?: T[]) => (rows ?? []).filter((row) => row.status === "REQUESTED");
  const pendingExports = waiting(exports.data);
  // A deletion reaches the DPO at PENDING_DPO (earlier steps belong to the Product Owner).
  const pendingDeletions = (deletions.data ?? []).filter((row) => row.status === "PENDING_DPO");
  const pendingRetention = waiting(retention.data);
  const pending = pendingExports.length + pendingDeletions.length + pendingRetention.length;

  const rows = [
    ...pendingExports.map((row) => ({ id: row.exportRequestId, type: "Export", tenant: row.tenantName, created: row.createdAt })),
    ...pendingDeletions.map((row) => ({ id: row.deletionRequestId, type: "Deletion", tenant: row.tenantName, created: row.createdAt })),
    ...pendingRetention.map((row) => ({ id: row.retentionChangeRequestId, type: "Retention", tenant: row.tenantName, created: row.createdAt })),
  ].sort((a, b) => String(b.created ?? "").localeCompare(String(a.created ?? "")));

  const sources = [exports, deletions, retention];
  const list = listState(sources, rows.length);
  const allowed = sources.filter((source) => source.status !== "denied");
  // A total with a queue missing would be wrong, so it fails with that queue.
  const combined = {
    status: allowed.length === 0 ? "denied" as const : list.failed ? "error" as const : list.loading ? "loading" as const : "ready" as const,
    busy: sources.some((source) => source.busy),
    retry: list.onRetry,
  };

  const decided = <T extends { status: string }>(rows: T[]) => rows.filter((row) => row.status !== "REQUESTED").length;
  const { cards, loading } = useFourCards([
    sourceCard(combined, { key: "pending", label: "Pending Approvals", icon: "shield", to: QUEUE }, () => ({
      value: pending, context: "Awaiting your decision", tone: pending ? "warning" : "good",
    })),
    sourceCard(exports, { key: "exports", label: "Export Requests", icon: "book", to: QUEUE }, (data) => ({
      value: data.length, context: `${pendingExports.length} pending review`,
    })),
    sourceCard(deletions, { key: "deletions", label: "Deletion Requests", icon: "alert", to: QUEUE }, (data) => ({
      value: data.length, context: `${pendingDeletions.length} pending authorization`, tone: pendingDeletions.length ? "urgent" : "neutral",
    })),
    sourceCard(retention, { key: "retention", label: "Retention Changes", icon: "clock", to: QUEUE }, (data) => ({
      value: data.length, context: `${pendingRetention.length} awaiting policy review`,
    })),
    // Stand-ins, used only when a queue above is not allowed.
    sourceCard(exports, { key: "exports-done", label: "Exports decided", icon: "check-circle", to: QUEUE }, (data) => ({ value: decided(data), context: "No longer waiting" })),
    sourceCard(deletions, { key: "deletions-done", label: "Deletions decided", icon: "check-circle", to: QUEUE }, (data) => ({ value: data.filter((row) => ["APPROVED", "REJECTED", "DELETED"].includes(row.status)).length, context: "Decided by the DPO" })),
    sourceCard(retention, { key: "retention-done", label: "Retention changes decided", icon: "check-circle", to: QUEUE }, (data) => ({ value: decided(data), context: "No longer waiting" })),
  ], refreshKey);

  const items: WorkItem[] = rows.slice(0, 5).map((row) => ({
    key: row.id, icon: "shield", tone: row.type === "Deletion" ? "urgent" : "warning", title: row.tenant,
    detail: `${row.type} request${row.created ? ` · ${formatDay(row.created)}` : ""}`, to: QUEUE, action: "Review",
  }));

  const hero: DashboardHeroProps = pending
    ? {
      kicker: "Needs you first",
      title: `${plural(pending, "request needs", "requests need")} your authorization`,
      text: `${pendingExports.length} export, ${pendingDeletions.length} erasure and ${pendingRetention.length} retention. Review them under DPDP and GDPR.`,
      to: QUEUE, action: "Open approval queue",
    }
    : list.loading
      ? { kicker: "Today", title: "Checking privacy requests…", text: "Reading the approval queues." }
      : list.failed
        ? { kicker: "Today", title: "Some queues could not load", text: "The counts are incomplete. Use Try again on the card that failed." }
        : { kicker: "Today", title: "All clear — no privacy requests waiting for action", text: "New export, deletion and retention requests will appear here." };

  return (
    <DashboardShell title={renderGreeting(displayName)} subtitle="Data protection workspace" onRefresh={refresh} refreshing={combined.busy} updatedAt={updatedAt}>
      <DashboardHero {...hero} />
      <KpiRow cards={cards} loading={loading} />
      <WorkList title="Urgent Privacy Requests" description="Newest requests awaiting your decision" items={items}
        loading={list.loading} error={list.error} onRetry={list.onRetry}
        emptyTitle="No pending requests" emptyText="Requests from institutions will appear here."
        link={{ label: "Open workspace", to: QUEUE }} />
      <ShortcutGrid items={[
        { label: "Data protection", description: can("APPROVAL_DELEGATE") ? "Decide requests and delegate approval" : "Decide requests", to: QUEUE },
      ]} />
    </DashboardShell>
  );
}

export default DataProtectionOfficerDashboard;
