import { useNavigate } from "react-router-dom";
import { Button, EmptyState, PageHeader } from "../../../design-system/components";
import { renderGreeting } from "../../../utils/greeting";

export interface GenericWorkspaceProps {
  name: string;
  userType: string;
}

export function GenericWorkspace({ name, userType }: GenericWorkspaceProps) {
  const navigate = useNavigate();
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
