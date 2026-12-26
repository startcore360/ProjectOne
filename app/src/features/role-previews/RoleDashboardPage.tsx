import { useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Icon } from "../../components/ui/Icon";
import { EmptyState, Panel } from "../../design-system/components";
import { DashboardShell, KpiRow, WorkList, type DashCard } from "../dashboard/components/kit";
import {
  roleDashboardCatalog,
  roleDashboardByCode,
  familyCopy,
  familyMetrics,
  roleOverrides,
  NO_HERO_ROLES,
} from "./roleDashboardCatalog";
import { StudentDashboard } from "../dashboard/pages/DashboardPage";
import { RoleCard, RoleHero, RoleDirectoryTools } from "./components";

/** Every dashboard shows four cards, so a preview with fewer labels is topped up with the standard extra ones. */
function previewCards(role: { code: string; family: string }, labels: string[]): DashCard[] {
  const fillers = role.family === "family"
    ? ["Homework due", "Next exam", "Unread notifications", "Approvals waiting"]
    : ["Approvals waiting", "Unread notifications", "My leave balance", "My leave requests pending", "Upcoming calendar dates"];
  // The governing body approver sees no school data: only their own approvals and notifications.
  const own = role.code === "GOVERNING_BODY_APPROVER" ? ["Approvals waiting", "Unread notifications", "My decisions due", "My approval history"] : labels;
  return [...new Set([...own, ...fillers])].slice(0, 4).map((label) => ({
    key: label, label, value: "—", context: "Preview only, no figures", icon: "chart",
  }));
}

export default function RoleDashboardPage() {
  const { roleCode } = useParams();
  const [query, setQuery] = useState("");
  const [level, setLevel] = useState("All");
  const role = roleDashboardByCode(roleCode);
  const filtered = useMemo(() => {
    const search = query.trim().toLowerCase();
    return roleDashboardCatalog.filter(
      (item) =>
        (level === "All" || item.level === level) &&
        (item.name.toLowerCase().includes(search) || item.code.toLowerCase().includes(search))
    );
  }, [query, level]);

  if (roleCode && !role) {
    return (
      <DashboardShell title="Role not found" subtitle="This role dashboard does not exist">
        <EmptyState
          variant="page"
          title="We could not find that role"
          description="The link may be old or mistyped. Browse the full list to find the role you need."
          action={<Link to="/role-previews" className="app-text-link">Browse all role dashboards</Link>}
        />
      </DashboardShell>
    );
  }

  if (!role) {
    return (
      <DashboardShell title="Dashboard experiences for every role" subtitle="Design preview of 71 roles">
        <p className="app-muted">
          71 source-defined roles, organised into consistent dashboard families. Each role has its own purpose and work context.
        </p>
        <RoleDirectoryTools
          query={query}
          onQueryChange={setQuery}
          level={level}
          onLevelChange={setLevel}
        />
        <div className="role-directory-grid">
          {filtered.map((item) => (
            <RoleCard key={item.code} role={item} />
          ))}
        </div>
        {filtered.length === 0 && <EmptyState title="No matching roles" description="Try a different name or choose another level." />}
        <p className="role-preview-footnote">
          Design preview only. Standard-role templates are not active assignments and do not grant access. Live
          permissions remain enforced by the server for the signed-in role, scope and record state.
        </p>
      </DashboardShell>
    );
  }

  if (role.family === "student") {
    return (
      <section className="role-preview-page">
        <div className="role-preview-student-head">
          <span className="role-preview-tag">Design preview · {role.name}</span>
          <Link to="/role-previews" className="app-text-link">
            All roles <Icon name="more" size={15} />
          </Link>
        </div>
        <StudentDashboard name="Student" tenantId="" />
      </section>
    );
  }

  const content =
    roleOverrides[role.code] ?? {
      ...familyCopy[role.family],
      title: `${role.name} dashboard`,
      focus: role.purpose,
      metrics: familyMetrics[role.family],
    };
  const showHero = !NO_HERO_ROLES.has(role.code);

  return (
    <DashboardShell
      title={`${role.name} dashboard`}
      subtitle={`Design preview · ${role.level} role`}
      actions={
        <>
          <span className="role-preview-tag">Design preview</span>
          <Link to="/role-previews" className="app-text-link">
            All roles <Icon name="more" size={15} />
          </Link>
        </>
      }
    >
      {showHero ? (
        <RoleHero level={role.level} code={role.code} name={role.name} focus={content.focus} />
      ) : (
        <p className="app-muted">{role.purpose}</p>
      )}
      <KpiRow cards={previewCards(role, content.metrics)} />
      <div id="role-queue">
        <WorkList
          title="Work queue"
          description="Your assigned work"
          items={[]}
          emptyTitle="Your assigned work will appear here"
          emptyText={"Only tasks assigned to " + role.name + " within its authorised scope will be shown. No sample tasks are presented as live records."}
        />
      </div>
      <div className="role-preview-panels">
        {content.panels.map(([title, eyebrow, description], i) => (
          <Panel key={title} title={title} description={eyebrow}>
            <EmptyState
              title={`${title} will appear here`}
              description={description + ". Live records will be shown when the relevant module and role-scoped API are connected."}
              icon={i === 1 ? "clock" : i === 2 ? "chart" : "home"}
            />
          </Panel>
        ))}
      </div>
      <div className="role-preview-note">
        <Icon name="shield" size={17} />
        <p>
          This is a visual dashboard specification preview based on the role catalogue. It does not activate
          this role, switch the signed-in session, or bypass action-level permissions, tenant scope, approval
          chains or record-state rules.
        </p>
      </div>
    </DashboardShell>
  );
}
