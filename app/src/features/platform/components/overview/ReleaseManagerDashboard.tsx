import { usePlatformAccess } from "../../platformAccess";
import { platformOpsService, type ReleaseItem } from "../../api/platformOpsService";
import { formatDateTime, formatDay } from "../../../../utils/dateUtils";
import { DashboardHero, DashboardShell, KpiRow, ShortcutGrid, WorkList, type DashboardHeroProps, type WorkItem } from "../../../dashboard/components/kit";
import { asList, plural, sourceCard, useRefresh, useSource } from "./platformDash";
import { useFourCards } from "./platformFillers";

const STATUS: Record<ReleaseItem["status"], { text: string; tone: WorkItem["tone"] }> = {
  UPLOADED: { text: "Waiting for staging test", tone: "warning" },
  STAGING_TESTED: { text: "Ready to deploy", tone: "info" },
  DEPLOYED: { text: "Deployed", tone: "good" },
  ROLLED_BACK: { text: "Rolled back", tone: "urgent" },
};

export function ReleaseManagerDashboard() {
  const { can } = usePlatformAccess();
  const { refreshKey, updatedAt, refresh } = useRefresh();
  const releaseRead = can("RELEASE_MANAGE");
  const releases = useSource<ReleaseItem[]>(releaseRead, refreshKey, async () => asList(await platformOpsService.listReleases()));

  const rows = [...(releases.data ?? [])].sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt)));
  const uploaded = rows.filter((release) => release.status === "UPLOADED");
  const tested = rows.filter((release) => release.status === "STAGING_TESTED");
  const scheduled = tested.filter((release) => release.scheduledAt);
  const last = rows.filter((release) => release.deployedAt).sort((a, b) => String(b.deployedAt).localeCompare(String(a.deployedAt)))[0];
  const urgentFix = [...tested, ...uploaded].find((release) => release.isHotfix);

  const deployed = rows.filter((release) => release.status === "DEPLOYED");
  const rolledBack = rows.filter((release) => release.status === "ROLLED_BACK");

  const { cards, loading } = useFourCards([
    sourceCard(releases, { key: "uploaded", label: "Waiting for staging test", icon: "clock", to: "/platform/releases" }, () => ({
      value: uploaded.length, context: uploaded.length ? "Test these next" : "Nothing to test", tone: uploaded.length ? "warning" : "good",
    })),
    sourceCard(releases, { key: "tested", label: "Ready to deploy", icon: "package", to: "/platform/releases" }, () => ({
      value: tested.length, context: scheduled.length ? `${scheduled.length} with a planned time` : "No time planned", tone: tested.length ? "info" : "neutral",
    })),
    sourceCard(releases, { key: "deployed", label: "Deployed releases", icon: "check-circle", to: "/platform/releases" }, () => ({
      value: deployed.length, context: last ? `Last: ${last.versionLabel} on ${formatDay(last.deployedAt)}` : "Nothing deployed yet", tone: "good",
    })),
    sourceCard(releases, { key: "rolled", label: "Rolled back", icon: "alert", to: "/platform/releases" }, () => ({
      value: rolledBack.length, context: rolledBack.length ? `Latest: ${rolledBack[0].versionLabel}` : "No release rolled back", tone: rolledBack.length ? "urgent" : "good",
    })),
  ], refreshKey);

  const items: WorkItem[] = rows.slice(0, 6).map((release) => ({
    key: release.releaseId, icon: "package", tone: STATUS[release.status]?.tone ?? "neutral",
    title: release.isHotfix ? `${release.versionLabel} (urgent fix)` : release.versionLabel,
    detail: `${STATUS[release.status]?.text ?? release.status} · added ${formatDay(release.createdAt)}${release.status === "STAGING_TESTED" && release.scheduledAt ? ` · planned ${formatDateTime(release.scheduledAt)}` : ""}`,
    to: "/platform/releases", action: "Open releases",
  }));

  const link = { to: "/platform/releases", action: "Open releases" };
  const hero: DashboardHeroProps = releases.status === "loading"
    ? { kicker: "Today", title: "Checking releases…", text: "Reading the release list." }
    : releases.status === "error"
      ? { kicker: "Today", title: "Releases could not load", text: "Use Try again on a release card." }
      : releases.status === "denied"
        ? { kicker: "Today", title: "Your release workspace", text: "Release work is not part of your role." }
        : urgentFix
          ? { kicker: "Needs you first", title: `Urgent fix ${urgentFix.versionLabel} is waiting`, text: STATUS[urgentFix.status].text, ...link }
          : tested.length
            ? { kicker: "Next step", title: `${plural(tested.length, "release is", "releases are")} ready to deploy`, text: "Deploy at the planned time.", ...link }
            : uploaded.length
              ? { kicker: "Next step", title: `${plural(uploaded.length, "release needs", "releases need")} a staging test`, text: "A release must be tested before it can be deployed.", ...link }
              : { kicker: "Today", title: "No release is waiting", text: "Every release has been deployed or rolled back.", ...link };

  return (
    <DashboardShell title="Release Manager dashboard" subtitle="Platform versions and deployment" onRefresh={refresh} refreshing={releases.busy} updatedAt={updatedAt}>
      <DashboardHero {...hero} />
      <KpiRow cards={cards} loading={loading} />
      {releaseRead && (
        <WorkList title="Recent releases" description="Newest first" items={items}
          loading={releases.status === "loading"} error={releases.status === "error" ? "Releases could not be loaded." : null} onRetry={releases.retry}
          emptyTitle="No releases yet" emptyText="New versions will appear here." />
      )}
      <ShortcutGrid items={releaseRead ? [{ label: "Releases", description: "Add, test and deploy versions", to: "/platform/releases" }] : []} />
    </DashboardShell>
  );
}
