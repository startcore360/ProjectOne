import { useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Icon } from "../../components/ui/Icon";
import { EmptyState, PageHeader, Panel } from "../../design-system/components";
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
      <section className="role-preview-page">
        <PageHeader title="Role not found" description="This role dashboard does not exist." />
        <EmptyState
          variant="page"
          title="We could not find that role"
          description="The link may be old or mistyped. Browse the full list to find the role you need."
          action={<Link to="/role-previews" className="app-text-link">Browse all role dashboards</Link>}
        />
      </section>
    );
  }

  if (!role) {
    return (
      <section className="role-preview-page">
        <header className="role-preview-heading">
          <div>
            <p className="app-eyebrow">All EDU 360 roles</p>
            <h1>Dashboard experiences for every role.</h1>
            <p>
              71 source-defined roles, organised into consistent dashboard families. Each role has its own
              purpose and work context.
            </p>
          </div>
          <span className="role-preview-count">
            71 <small>roles</small>
          </span>
        </header>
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
      </section>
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
    <section className="role-preview-page">
      {showHero ? (
        <RoleHero
          level={role.level}
          code={role.code}
          name={role.name}
          focus={content.focus}
        />
      ) : (
        <div className="role-preview-banner">
          <div>
            <p className="app-eyebrow">
              {role.level} · {role.code}
            </p>
            <h1>{role.name}</h1>
            <p>{role.purpose}</p>
          </div>
          <span className="role-preview-tag">Design preview</span>
        </div>
      )}
      <div className="role-preview-intro">
        <div>
          <p className="app-eyebrow">Role dashboard</p>
          <h2>{content.title}</h2>
          <p>{content.focus}</p>
        </div>
        <Link to="/role-previews" className="app-text-link">
          All roles <Icon name="more" size={15} />
        </Link>
      </div>
      <Panel
        id="role-queue"
        className="role-preview-queue"
        title="Work queue"
        description="Your assigned work"
        action={<span className="role-preview-tag">Role and scope aware</span>}
      >
        <EmptyState
          title="Your assigned work will appear here"
          description={"Only tasks assigned to " + role.name + " within its authorised scope will be shown. No sample tasks are presented as live records."}
          icon="book"
        />
      </Panel>
      <div className="role-preview-metrics">
        {content.metrics.map((label, i) => (
          <article className="role-preview-metric" key={label}>
            <span>{label}</span>
            <strong>—</strong>
            <small>{i === 0 ? "Awaiting connected data" : "No live records loaded"}</small>
          </article>
        ))}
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
    </section>
  );
}
