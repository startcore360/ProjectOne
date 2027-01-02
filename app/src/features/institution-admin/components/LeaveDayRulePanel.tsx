import { useCallback, useEffect, useState } from "react";
import { Button, CheckboxField, ErrorState, Notice, Panel, SkeletonText } from "../../../design-system/components";
import { useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { staffLeavePolicyService } from "../api/staffLeavePolicyService";

/** UD-53, UD-59: one switch per institution. When on, off days between two leave days of one request count as leave and, when unpaid, lose pay. */
export default function LeaveDayRulePanel({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const toast = useFeedback();
  const [saved, setSaved] = useState<boolean | null>(null);
  const [on, setOn] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loadError, setLoadError] = useState("");
  const [saveError, setSaveError] = useState("");
  const [version, setVersion] = useState(0);

  useEffect(() => {
    let active = true;
    staffLeavePolicyService
      .getLeaveRule(tenantId, institutionId)
      .then(({ data }) => {
        if (!active) return;
        setSaved(data.countDaysBetween);
        setOn(data.countDaysBetween);
        setLoadError("");
      })
      .catch((cause: unknown) => {
        if (active) setLoadError(getApiErrorMessage(cause));
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, version]);

  const save = useCallback(async () => {
    setSaving(true);
    setSaveError("");
    try {
      const { data } = await staffLeavePolicyService.saveLeaveRule(tenantId, institutionId, { countDaysBetween: on });
      setSaved(data.countDaysBetween);
      setOn(data.countDaysBetween);
      toast.success("The off-day rule was saved. It applies to new requests only.");
    } catch (cause) {
      setSaveError(getApiErrorMessage(cause));
    } finally {
      setSaving(false);
    }
  }, [tenantId, institutionId, on, toast]);

  return (
    <Panel
      title="Off days between leave days"
      description="Choose whether weekly off days and holidays in the middle of one leave request are counted. If the leave is unpaid, pay is cut for them too. This is for staff only."
    >
      {loadError ? (
        <ErrorState title="This rule could not be loaded" message={loadError} action={<Button variant="secondary" onClick={() => setVersion((v) => v + 1)}>Try again</Button>} />
      ) : saved === null ? (
        <div role="status" aria-label="Loading the off-day rule"><SkeletonText lines={2} /></div>
      ) : (
        <>
          <div className="app-policy__checks">
            <CheckboxField
              id="count-days-between"
              label="Count off days between two leave days"
              checked={on}
              disabled={saving}
              onChange={(event) => setOn(event.target.checked)}
            />
          </div>
          <p className="app-note">
            Example: leave from Friday to Monday, with Saturday and Sunday off, takes {on ? "4 days" : "2 days"}. If that leave is unpaid,
            payroll cuts {on ? "4 days" : "2 days"} of pay. Pay is never cut for more than the unpaid days of the leave. Off days at the
            start or end of a request are never counted by this rule. &ldquo;Count weekends&rdquo; and &ldquo;Count holidays&rdquo; in a
            leave rule still count every such day, but only this rule cuts pay for off days. Requests already sent do not change.
          </p>
          {saveError && <Notice tone="danger" inline>{saveError}</Notice>}
          <div className="app-policy__actions">
            <Button onClick={() => void save()} busy={saving} disabled={on === saved}>Save</Button>
          </div>
        </>
      )}
    </Panel>
  );
}
