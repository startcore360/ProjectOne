import { useEffect, useState } from "react";
import { Badge, ErrorState, Panel, Spinner } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentReference } from "../../api/studentOnboardingService";
import { StudentDocumentsPanel } from "./StudentDocumentsPanel";
import { StudentSensitiveDetailsPanel } from "./StudentSensitiveDetailsPanel";
import { StudentStatusPanel } from "./StudentStatusPanel";
import { GuardianManagementPanel } from "./GuardianManagementPanel";

export function StudentOnboardingSection({ tenantId, userAccountId }: { tenantId: string; userAccountId: string }) {
  const [student, setStudent] = useState<StudentReference | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [pendingCount, setPendingCount] = useState<number | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true); setError("");
    studentOnboardingService.studentReference(tenantId, userAccountId)
      .then((result) => {
        if (!active) return;
        setStudent(result.data);
        if (result.data.institutionId) {
          studentOnboardingService.pendingCount(tenantId, result.data.institutionId)
            .then((count) => { if (active) setPendingCount(count.data.pendingCount); })
            .catch(() => { if (active) setPendingCount(null); });
        }
      })
      .catch((cause: unknown) => { if (active) setError(`${getApiErrorMessage(cause)} Contact your Institution Admin or EDU 360 support if the problem continues.`); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, userAccountId]);

  if (loading) return <Panel title="Student record"><div role="status" aria-busy="true"><Spinner /> Loading student record…</div></Panel>;
  if (error || !student) return <ErrorState title="Could not load student record" message={error || "The student profile is not linked to this user account. Contact your Institution Admin to correct the link."} />;

  return (
    <>
      <Panel title="Student profile" description={`Admission number: ${student.admissionNumber}`}
        action={pendingCount !== null ? <Badge tone={pendingCount > 0 ? "warning" : "success"}>{pendingCount} pending</Badge> : undefined}>
        <div className="app-panel__body"><strong>{student.name}</strong><span className="app-muted"> · {student.status}</span></div>
      </Panel>
      <StudentStatusPanel tenantId={tenantId} studentId={student.id} />
      <StudentDocumentsPanel tenantId={tenantId} studentId={student.id} />
      <StudentSensitiveDetailsPanel tenantId={tenantId} studentId={student.id} />
      <GuardianManagementPanel tenantId={tenantId} studentId={student.id} institutionId={student.institutionId ?? undefined} />
    </>
  );
}
