import { useCallback, useState, type FormEvent } from "react";
import {
  Button,
  EmptyState,
  ErrorState,
  Form,
  Notice,
  PageHeader,
  Panel,
  PermissionDeniedState,
  SkeletonText,
  TextField,
} from "../../../design-system/components";
import { useFeedback, useInstitutions } from "../../../hooks";
import { getApiFieldErrors } from "../../../lib/apiErrors";
import { useAppSelector } from "../../../store/hooks";
import { InstitutionPicker } from "../../institution-admin/components/InstitutionPicker";
import { useInstitutionList } from "../../learning/api/useInstitutionList";
import { riskApi, type RiskLimits } from "../api/riskApi";
import "../risk.css";

type Field = keyof RiskLimits;
const FIELDS: { name: Field; label: string; hint: string; min: number; max: number }[] = [
  { name: "warningPercent", label: "Warning below (%)", hint: "Attendance below this is Warning.", min: 1, max: 100 },
  { name: "criticalPercent", label: "Critical below (%)", hint: "Must be lower than Warning.", min: 0, max: 99 },
  { name: "absentDays", label: "Absent days in a row", hint: "Holidays and weekly off days are not counted.", min: 1, max: 30 },
  { name: "missedAssignments", label: "Missed assignments in 30 days", hint: "This many or more is a risk.", min: 1, max: 30 },
];

export default function RiskLimitsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const toast = useFeedback();
  const institutionList = useInstitutions(tenantId);
  const [institutionId, setInstitutionId] = useState("");
  const load = useCallback(() => riskApi.limits(tenantId, institutionId), [tenantId, institutionId]);
  const limits = useInstitutionList(tenantId && institutionId ? `${tenantId}|${institutionId}` : "", load);

  return (
    <div className="app-page">
      <PageHeader title="Risk limits" description="Decide when a student is shown as at risk." />
      <InstitutionPicker
        id="risk-limits-institution"
        institutions={institutionList.institutions}
        loading={institutionList.loading}
        value={institutionId}
        onChange={setInstitutionId}
      />
      {institutionList.error ? (
        <ErrorState
          title="Institutions could not be loaded"
          message={toast.message(institutionList.error)}
          action={
            <Button variant="secondary" onClick={() => void institutionList.reload()}>
              Try again
            </Button>
          }
        />
      ) : limits.denied ? (
        <PermissionDeniedState details={limits.denied} />
      ) : limits.error ? (
        <ErrorState
          title="Risk limits could not be loaded"
          message={limits.error}
          action={
            <Button variant="secondary" onClick={() => void limits.reload()}>
              Try again
            </Button>
          }
        />
      ) : !institutionId && !institutionList.loading ? (
        <EmptyState title="Choose an institution" description="Choose an institution to see its risk limits." />
      ) : (
        <Panel title="Limits" description="Marks below the subject's pass mark are always a risk.">
          <div className="risk-panel-body">
            {limits.data ? (
              <LimitsForm
                key={institutionId}
                saved={limits.data}
                save={(next) => riskApi.saveLimits(tenantId, institutionId, next)}
                onSaved={() => void limits.reload()}
              />
            ) : (
              <div role="status" aria-busy="true">
                <span className="sr-only">Loading risk limits</span>
                <SkeletonText lines={4} />
              </div>
            )}
          </div>
        </Panel>
      )}
    </div>
  );
}

function LimitsForm({
  saved,
  save,
  onSaved,
}: {
  saved: RiskLimits;
  save: (next: RiskLimits) => Promise<RiskLimits>;
  onSaved: () => void;
}) {
  const toast = useFeedback();
  const asText = (limits: RiskLimits) =>
    Object.fromEntries(FIELDS.map(({ name }) => [name, String(limits[name])])) as Record<Field, string>;
  const [values, setValues] = useState(() => asText(saved));
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({});
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const changed = FIELDS.some(({ name }) => values[name].trim() !== String(saved[name]));

  async function submit(event: FormEvent) {
    event.preventDefault();
    const problems: Partial<Record<Field, string>> = {};
    for (const { name, min, max } of FIELDS) {
      const text = values[name].trim();
      if (!/^\d+$/.test(text) || Number(text) < min || Number(text) > max) {
        problems[name] = `Enter a whole number from ${min} to ${max}.`;
      }
    }
    if (!problems.warningPercent && !problems.criticalPercent && Number(values.criticalPercent) >= Number(values.warningPercent)) {
      problems.criticalPercent = "Critical must be lower than Warning.";
    }
    setErrors(problems);
    setFormError("");
    if (Object.keys(problems).length > 0) return;
    setBusy(true);
    try {
      const next = await save(
        Object.fromEntries(FIELDS.map(({ name }) => [name, Number(values[name])])) as RiskLimits,
      );
      setValues(asText(next));
      toast.success("Risk limits saved. The list updates in a few minutes.");
      onSaved();
    } catch (error) {
      const fields = getApiFieldErrors(error) as Partial<Record<Field, string>>;
      if (Object.keys(fields).length > 0) setErrors(fields);
      else setFormError(toast.formError(error, "The risk limits could not be saved."));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Form onSubmit={submit} className="app-form" noValidate>
      {formError && (
        <Notice tone="danger" inline>
          {formError}
        </Notice>
      )}
      <Notice tone="info">
        New limits can change the level of many students at once. Their parents and teachers are told when the level changes.
      </Notice>
      <div className="app-form-grid">
        {FIELDS.map(({ name, label, hint, min, max }) => (
          <TextField
            key={name}
            id={`risk-${name}`}
            label={label}
            hint={hint}
            type="number"
            inputMode="numeric"
            min={min}
            max={max}
            step={1}
            required
            value={values[name]}
            error={errors[name]}
            onChange={(event) => {
              setValues((old) => ({ ...old, [name]: event.target.value }));
              // Critical is compared with Warning, so a change of either makes the old message out of date.
              setErrors((old) => ({ ...old, [name]: undefined, criticalPercent: undefined }));
            }}
          />
        ))}
      </div>
      <div>
        <Button type="submit" busy={busy} disabled={busy || !changed}>
          Save limits
        </Button>
      </div>
    </Form>
  );
}
