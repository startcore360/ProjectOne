import { useNavigate } from "react-router-dom";
import { Button, EmptyState, PageHeader } from "../../../design-system/components";
import { renderGreeting } from "../../../utils/greeting";
import { useAppSelector } from "../../../store/hooks";
import { StaffWorkspace } from "./RoleWorkspace";

export interface GenericWorkspaceProps {
  name: string;
  userType: string;
  roleName?: string | null;
}

// Tenant user types that still have real work to do even when no role dashboard is mapped yet.
// A Principal, Accountant or teacher with a recognised role never reaches here (DashboardPage
// routes those to RoleWorkspace); this fallback catches a tenant user whose active role is not
// yet set, or is a custom role with no dashboard layout, so they still get four
// cards about their own work and the pages they can open - not a dead "workspace is ready" shell.
const TENANT_WORK_TYPES = new Set(["STAFF", "SYSTEM", "GOVERNANCE"]);

export function GenericWorkspace({ name, userType, roleName }: GenericWorkspaceProps) {
  const navigate = useNavigate();
  const roleCode = useAppSelector((s) => s.auth?.user?.roleCode) ?? "";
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
    ? `You are signed in as ${roleName}. This page shows your own work and the pages you can open.`
    : "No active role is set for you yet. Ask your Admin to assign your role. You can still use the pages below.";

  if (isTenantWorker) {
    return <StaffWorkspace name={name} roleCode={roleCode} roleName={roleName ?? content.scope} note={roleNote} />;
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
