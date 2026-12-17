import { Link, useNavigate } from "react-router-dom";
import { Button, EmptyState, PageHeader, Panel } from "../../../design-system/components";
import { Icon } from "../../../components/ui/Icon";
import { renderGreeting } from "../../../utils/greeting";
import { useAppSelector } from "../../../store/hooks";
import { selectPendingApprovalCount } from "../../notifications/hooks/useNotifications";

export interface GenericWorkspaceProps {
  name: string;
  userType: string;
  roleName?: string | null;
}

// Tenant user types that still have real work to do even when no role dashboard is mapped yet.
// A Principal, Accountant or teacher with a recognised role never reaches here (DashboardPage
// routes those to RoleWorkspace); this fallback catches a tenant user whose active role is not
// yet set, or is a custom role with no dashboard layout, so they still see approvals and the
// tasks any signed-in staff member can open - not a dead "workspace is ready" shell.
const TENANT_WORK_TYPES = new Set(["STAFF", "SYSTEM", "GOVERNANCE"]);

type Task = { label: string; href: string; description: string };

const COMMON_TASKS: Task[] = [
  { label: "Notices", href: "/notices", description: "Read institution notices and announcements" },
  { label: "Leave and requests", href: "/self-service", description: "Apply for leave and see your own requests" },
  { label: "My profile", href: "/profile", description: "Your account, photo and settings" },
];

export function GenericWorkspace({ name, userType, roleName }: GenericWorkspaceProps) {
  const navigate = useNavigate();
  const pendingApprovalCount = useAppSelector(selectPendingApprovalCount);
  const labels: Record<string, { title: string; description: string; scope: string }> = {
    STAFF: {
      title: "Your work, in one place.",
      description:
        "Your classes, responsibilities and institution updates will appear here as connected services become available.",
      scope: "Staff workspace",
    },
    GUARDIAN: {
      title: "A clearer view of learning.",
      description:
        "Linked student progress, attendance, notices and fee information will appear here when available to your account.",
      scope: "Family workspace",
    },
    APPLICANT: {
      title: "Your application journey.",
      description:
        "Start or continue your admission application, upload supporting documents and track scrutiny and fee status.",
      scope: "Applicant workspace",
    },
    GOVERNANCE: {
      title: "Governance at a glance.",
      description:
        "Items assigned to your governance role will appear here, within your authorised scope.",
      scope: "Governance workspace",
    },
    SYSTEM: {
      title: "Your workspace.",
      description:
        "Your assigned services and permitted actions will appear here when connected.",
      scope: "System workspace",
    },
  };
  const content = labels[userType] ?? {
    title: "Your workspace.",
    description:
      "Your assigned services and permitted actions will appear here as they become available.",
    scope: "Institution workspace",
  };

  const isTenantWorker = TENANT_WORK_TYPES.has(userType);
  const roleNote = roleName
    ? `You are signed in as ${roleName}. A tailored dashboard for this role is not set up yet, so your common tasks are below.`
    : "No active role is set for you yet. Ask your Admin to assign your role. You can still use the tasks below in the meantime.";

  if (isTenantWorker) {
    return (
      <div className="app-dashboard app-page">
        <PageHeader title={renderGreeting(name)} description={roleNote} />

        {pendingApprovalCount > 0 && (
          <Panel title="Needs your attention" description="Items waiting for your decision">
            <div className="app-panel__body">
              <div className="app-action-grid">
                <Link to="/approvals" className="app-action-tile">
                  <span className="app-action-tile__label">
                    <Icon name="file-text" size={16} /> Approval inbox
                  </span>
                  <span className="app-action-tile__desc">
                    {pendingApprovalCount === 1
                      ? "1 request is waiting for your decision"
                      : `${pendingApprovalCount} requests are waiting for your decision`}
                  </span>
                </Link>
              </div>
            </div>
          </Panel>
        )}

        <Panel title="Common tasks" description="Start the work any staff member can do.">
          <div className="app-action-grid">
            {COMMON_TASKS.map((task) => (
              <Link key={task.href} to={task.href} className="app-action-tile">
                <span className="app-action-tile__label">{task.label}</span>
                <span className="app-action-tile__desc">{task.description}</span>
              </Link>
            ))}
          </div>
        </Panel>
      </div>
    );
  }

  return (
    <div className="app-dashboard app-page">
      <PageHeader title={renderGreeting(name)} description="This is your home page. The services and actions you can use depend on your assigned role." />
      <EmptyState
        variant="page"
        icon="home"
        title="Your workspace is ready"
        description={`${content.description} What you can do depends on your role and permissions.`}
        action={userType === "APPLICANT" ? <Button onClick={() => navigate("/admissions/apply")}>Open applicant portal</Button> : undefined}
      />
    </div>
  );
}
