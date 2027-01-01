import { useCallback, useEffect, useState } from "react";
import { Button, ErrorState, Panel, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentSensitiveDetails } from "../../api/studentOnboardingService";
import { useLoadStatus } from "../../../../lib/useLoadStatus";

export function StudentSensitiveDetailsPanel({ tenantId, studentId }: { tenantId: string; studentId: string }) {
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);
  // Everything below belongs to one load (student + attempt), so a retry or another student never
  // shows the previous answer, error or "denied" for a moment.
  const loadKey = `${tenantId}/${studentId}#${attempt}`;
  const { loading, error, finish } = useLoadStatus(loadKey);
  const [loaded, setLoaded] = useState<{ key: string; details: StudentSensitiveDetails | null; denied: boolean } | null>(null);
  const current = !loading && loaded?.key === loadKey ? loaded : null;
  const details = current?.details ?? null;
  const denied = current?.denied ?? false;

  useEffect(() => {
    let active = true;
    studentOnboardingService.sensitiveDetails(tenantId, studentId)
      .then((result) => {
        if (!active) return;
        setLoaded({ key: loadKey, details: result.data, denied: false });
        finish(loadKey);
      })
      .catch((cause: unknown) => {
        if (!active) return;
        const status = (cause as { response?: { status?: number } })?.response?.status;
        setLoaded({ key: loadKey, details: null, denied: status === 403 });
        finish(loadKey, `${getApiErrorMessage(cause)} Ask your institution admin or EDU 360 support if this keeps happening.`);
      });
    return () => { active = false; };
  }, [tenantId, studentId, loadKey, finish]);

  const fields: [string, string | null | undefined][] = details ? [
    ["Gender", details.gender], ["Blood group", details.bloodGroup], ["Allergies", details.allergies],
    ["Medical notes", details.medicalNote], ["Category", details.category], ["Quota", details.quota],
    ["Previous institution", details.previousInstitution], ["Address", [details.addressLine1, details.addressLine2, details.city, details.stateRegion, details.postalCode, details.countryCode].filter(Boolean).join(", ")],
    ["Emergency contact", [details.emergencyContactName, details.emergencyContactMobile, details.emergencyContactRelationship].filter(Boolean).join(" · ")],
    ["Aadhaar (last 4 digits)", details.nationalIdLast4],
  ] : [];

  return (
    <Panel title="Sensitive student details" description="Private information. Every time someone views it, the view is recorded.">
      <div className="app-panel__body">
        {loading ? (
          <div role="status" aria-busy="true" aria-label="Loading sensitive student details">
            <SkeletonCard><SkeletonText lines={4} /></SkeletonCard>
          </div>
        ) : null}
        {!loading && error ? (
          <ErrorState
            title={denied ? "Permission denied" : "Could not load sensitive details"}
            message={denied ? "Your role does not let you see this student's private details. Ask your institution admin or a student records user for access." : error}
            action={denied ? undefined : <Button variant="secondary" onClick={retry}>Try again</Button>}
          />
        ) : null}
        {!loading && !error && details && (
          <dl className="app-approval-amounts">
            {fields.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value || "Not provided"}</dd></div>)}
          </dl>
        )}
      </div>
    </Panel>
  );
}
