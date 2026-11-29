import { useEffect, useState } from "react";
import { ErrorState, Panel, Spinner } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { studentOnboardingService, type StudentSensitiveDetails } from "../../api/studentOnboardingService";

export function StudentSensitiveDetailsPanel({ tenantId, studentId }: { tenantId: string; studentId: string }) {
  const [details, setDetails] = useState<StudentSensitiveDetails | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [denied, setDenied] = useState(false);

  useEffect(() => {
    let active = true;
    setLoading(true); setError(""); setDenied(false); setDetails(null);
    studentOnboardingService.sensitiveDetails(tenantId, studentId)
      .then((result) => { if (active) setDetails(result.data); })
      .catch((cause: unknown) => {
        if (!active) return;
        const status = (cause as { response?: { status?: number } })?.response?.status;
        setDenied(status === 403);
        setError(`${getApiErrorMessage(cause)} Contact your Institution Admin or EDU 360 support if the problem continues.`);
      })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [tenantId, studentId]);

  const fields: [string, string | null | undefined][] = details ? [
    ["Gender", details.gender], ["Blood group", details.bloodGroup], ["Allergies", details.allergies],
    ["Medical notes", details.medicalNote], ["Category", details.category], ["Quota", details.quota],
    ["Previous institution", details.previousInstitution], ["Address", [details.addressLine1, details.addressLine2, details.city, details.stateRegion, details.postalCode, details.countryCode].filter(Boolean).join(", ")],
    ["Emergency contact", [details.emergencyContactName, details.emergencyContactMobile, details.emergencyContactRelationship].filter(Boolean).join(" · ")],
    ["Aadhaar last four", details.nationalIdLast4],
  ] : [];

  return (
    <Panel title="Sensitive student details" description="Restricted information. Every successful view is recorded in the audit trail.">
      <div className="app-panel__body">
        {loading ? <div role="status" aria-busy="true"><Spinner /> Loading sensitive student details…</div> : null}
        {!loading && error ? <ErrorState title={denied ? "Permission denied" : "Could not load sensitive details"}
          message={denied ? "Your active role does not have STUDENT_SEARCH for this student record. Ask an authorised Student Records user or your Institution Admin for access." : error} /> : null}
        {!loading && !error && details && (
          <dl className="app-definition-list">
            {fields.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value || "Not provided"}</dd></div>)}
          </dl>
        )}
      </div>
    </Panel>
  );
}
