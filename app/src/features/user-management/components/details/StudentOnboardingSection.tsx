import { useCallback, useEffect, useState } from "react";
import { Button, ErrorState, Panel, SkeletonCard, SkeletonText, StatusBadge } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentReference } from "../../api/studentOnboardingService";
import { studentStatusLabel } from "../../labels";
import { StudentDocumentsPanel } from "./StudentDocumentsPanel";
import { StudentSensitiveDetailsPanel } from "./StudentSensitiveDetailsPanel";
import { StudentStatusPanel } from "./StudentStatusPanel";
import { GuardianManagementPanel } from "./GuardianManagementPanel";
import { useLoadStatus } from "../../../../lib/useLoadStatus";

export function StudentOnboardingSection({ tenantId, userAccountId }: { tenantId: string; userAccountId: string }) {
  const [student, setStudent] = useState<StudentReference | null>(null);
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);
  const loadKey = `${tenantId}/${userAccountId}#${attempt}`;
  const { loading, error, finish } = useLoadStatus(loadKey);

  useEffect(() => {
    let active = true;
    studentOnboardingService.studentReference(tenantId, userAccountId)
      .then((result) => {
        if (!active) return;
        setStudent(result.data);
        finish(loadKey);
      })
      .catch((cause: unknown) => { if (active) finish(loadKey, `${getApiErrorMessage(cause)} Ask your institution admin or EDU 360 support if this keeps happening.`); });
    return () => { active = false; };
  }, [tenantId, userAccountId, loadKey, finish]);

  if (loading) {
    return (
      <Panel title="Student record">
        <div role="status" aria-busy="true" aria-label="Loading student record">
          <SkeletonCard><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={2} /></SkeletonCard>
        </div>
      </Panel>
    );
  }
  if (error || !student) {
    return (
      <ErrorState
        title="Could not load student record"
        message={error || "This user account is not linked to a student profile. Ask your institution admin to fix the link."}
        action={error ? <Button variant="secondary" onClick={retry}>Try again</Button> : undefined}
      />
    );
  }

  return (
    <>
      <Panel title="Student profile" description={`Admission number: ${student.admissionNumber}`}
        action={<StatusBadge status={student.status} label={studentStatusLabel(student.status)} />}>
        <div className="app-panel__body"><strong>{student.name}</strong></div>
      </Panel>
      <StudentStatusPanel tenantId={tenantId} studentId={student.id} />
      <StudentDocumentsPanel tenantId={tenantId} studentId={student.id} />
      <StudentSensitiveDetailsPanel tenantId={tenantId} studentId={student.id} />
      <GuardianManagementPanel tenantId={tenantId} studentId={student.id} institutionId={student.institutionId ?? undefined} />
    </>
  );
}
