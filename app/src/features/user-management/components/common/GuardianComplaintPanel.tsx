import { useCallback, useEffect, useState } from "react";
import {
  Button,
  DataTable,
  Notice,
  Panel,
  SelectField,
  StatusBadge,
  TextAreaField,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { governanceApi, type MyGrievance } from "../../../governance/api/governanceApi";

const CATEGORIES: Array<{ value: string; label: string }> = [
  { value: "GENERAL", label: "General concern" },
  { value: "HARASSMENT", label: "Harassment" },
  { value: "DISCRIMINATION", label: "Discrimination" },
  { value: "ACADEMIC_MISCONDUCT", label: "Academic misconduct" },
];

const CATEGORY_LABEL = new Map(CATEGORIES.map((c) => [c.value, c.label]));

/**
 * PDF-AG-3: a guardian raises a complaint about staff and sees the status of the complaints they have
 * filed. The full case record stays confidential to the grievance officers — the guardian sees only their
 * own case number, category and status, never other people's cases or the investigation details.
 */
export function GuardianComplaintPanel({
  tenantId,
  institutionId,
}: {
  tenantId: string;
  institutionId: string;
}) {
  const [mine, setMine] = useState<MyGrievance[]>([]);
  const [category, setCategory] = useState("GENERAL");
  const [details, setDetails] = useState("");
  const [busy, setBusy] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [formError, setFormError] = useState("");
  const [success, setSuccess] = useState("");

  const load = useCallback(() => {
    if (!tenantId || !institutionId) return;
    governanceApi
      .myGrievances(tenantId, institutionId)
      .then(setMine)
      .catch((e: unknown) => setLoadError(getApiErrorMessage(e)));
  }, [tenantId, institutionId]);

  useEffect(() => {
    load();
  }, [load]);

  const submit = async () => {
    if (!details.trim()) {
      setFormError("Describe your concern before sending it.");
      return;
    }
    setBusy(true);
    setFormError("");
    setSuccess("");
    try {
      const receipt = await governanceApi.submitGrievance(tenantId, {
        institutionId,
        category,
        details: details.trim(),
        anonymous: false,
      });
      setSuccess(
        `Your complaint was received (reference ${receipt.caseNumber}). The school will review it confidentially. You can track its status below.`,
      );
      setDetails("");
      setCategory("GENERAL");
      load();
    } catch (e) {
      setFormError(getApiErrorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Panel
      title="Staff complaint"
      description="Raise a concern about a staff member. Only the school's grievance officers can see the details; you can see the status of the complaints you have filed."
    >
      {success && (
        <Notice tone="success" onDismiss={() => setSuccess("")}>
          {success}
        </Notice>
      )}
      {formError && (
        <Notice tone="danger" onDismiss={() => setFormError("")}>
          {formError}
        </Notice>
      )}
      <div className="app-form">
        <SelectField
          id="guardian-complaint-category"
          label="Type of concern"
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          options={CATEGORIES}
        />
        <TextAreaField
          id="guardian-complaint-details"
          label="What happened?"
          value={details}
          maxLength={10000}
          rows={4}
          onChange={(e) => setDetails(e.target.value)}
          hint="Include the staff member's name and what happened. Up to 10,000 characters."
        />
        <div className="app-inline-actions">
          <Button onClick={() => void submit()} busy={busy} disabled={busy}>
            Send complaint
          </Button>
        </div>
      </div>

      <h3 className="app-section-title">Complaints you have filed</h3>
      {loadError ? (
        <Notice tone="warning" inline>
          {loadError}
        </Notice>
      ) : (
        <DataTable
          headers={["Reference", "Type", "Status", "Submitted"]}
          empty={mine.length === 0}
          emptyMessage="You have not filed any complaints yet."
          pagination={false}
          ariaLabel="Complaints you have filed"
        >
          {mine.map((row) => (
            <tr key={row.caseNumber}>
              <td>{row.caseNumber}</td>
              <td>{CATEGORY_LABEL.get(row.category) ?? row.category}</td>
              <td>
                <StatusBadge status={row.status} />
              </td>
              <td>{row.submittedAt ? new Date(row.submittedAt).toLocaleDateString() : "—"}</td>
            </tr>
          ))}
        </DataTable>
      )}
    </Panel>
  );
}
