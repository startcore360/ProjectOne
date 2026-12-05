import { useCallback, useEffect, useState } from "react";
import { Button, ErrorState, Panel, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentSensitiveDetails } from "../../api/studentOnboardingService";

export function StudentSensitiveDetailsPanel({ tenantId, studentId }: { tenantId: string; studentId: string }) {
  const [details, setDetails] = useState<StudentSensitiveDetails | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [denied, setDenied] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  useEffect(() => {
    let active = true;
    setLoading(true); setError(""); setDenied(false); setDetails(null);
    studentOnboardingService.sensitiveDetails(tenantId, studentId)
      .then((result) => { if (active) setDetails(result.data); })
      .catch((cause: unknown) => {
        if (!active) return;
        const status = (cause as { response?: { status?: number } })?.response?.status;
        setDenied(status === 403);
        setError(`${getApiErrorMessage(cause)} Ask your institution admin or EDU 360 support if this keeps happening.`);
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, studentId, attempt]);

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
          <dl className="app-definition-list">
            {fields.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value || "Not provided"}</dd></div>)}
          </dl>
        )}
      </div>
    </Panel>
  );
}
