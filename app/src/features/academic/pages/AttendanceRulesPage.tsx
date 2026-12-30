import { useCallback, useEffect, useRef, useState } from "react";
import {
  Badge,
  Button,
  DataTable,
  DateField,
  EmptyState,
  ErrorState,
  FormModal,
  PageHeader,
  Panel,
  PermissionDeniedState,
  RadioGroup,
  SelectField,
  SkeletonCard,
  TextField,
} from "../../../design-system/components";
import { feedback, useConfirm, useFormErrors, useInstitutions } from "../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { formatDay } from "../../../utils/dateUtils";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";
import {
  attendanceRulesApi,
  type AttendanceMinimum,
  type AttendanceRules,
  type MarkingPattern,
} from "../api/attendanceRulesApi";

const PATTERNS: Array<{ value: MarkingPattern; label: string; hint: string }> = [
  {
    value: "TEACHER_CHOICE",
    label: "The teacher chooses",
    hint: "Full day, first half or second half, each time.",
  },
  { value: "FULL_DAY", label: "Once a day", hint: "One register for the full day." },
  {
    value: "TWICE_DAILY",
    label: "Twice a day",
    hint: "One register for the first half and one for the second half.",
  },
];

/** Attendance rules (ATTENDANCE_RULES_SET): the minimum attendance and how a school takes its register. */
export default function AttendanceRulesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const activeInstitutionId = useActiveInstitutionId();
  const { institutions } = useInstitutions(tenantId);
  const [chosen, setChosen] = useState("");
  const institutionId =
    chosen ||
    activeInstitutionId ||
    (institutions.length === 1 ? institutions[0].institutionId : "");

  return (
    <div className="app-page">
      <PageHeader
        title="Attendance rules"
        description="Set the least attendance a student needs for a hall ticket. A school also sets how the register is taken."
      />
      {institutions.length > 1 && (
        <section className="app-panel" aria-label="Choose an institution">
          <SelectField
            id="attendance-rules-institution"
            label="Institution"
            value={institutionId}
            onChange={(e) => setChosen(e.target.value)}
            options={[
              { value: "", label: "Choose an institution" },
              ...institutions.map((item) => ({
                value: item.institutionId,
                label: item.institutionName || item.institutionCode,
              })),
            ]}
          />
        </section>
      )}
      {tenantId && institutionId ? (
        <Rules key={institutionId} tenantId={tenantId} institutionId={institutionId} />
      ) : (
        <EmptyState
          title="Choose an institution"
          description="Its attendance rules are shown here."
        />
      )}
    </div>
  );
}

function Rules({ tenantId, institutionId }: { tenantId: string; institutionId: string }) {
  const { confirm, dialog } = useConfirm();
  const [rules, setRules] = useState<AttendanceRules | null>(null);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [form, setForm] = useState<{ departmentId: string } | null>(null);
  const [busyId, setBusyId] = useState("");
  const alive = useRef(true);
  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);

  const load = useCallback(async () => {
    try {
      const answer = await attendanceRulesApi.get(tenantId, institutionId);
      if (!alive.current) return;
      setRules(answer);
      setLoadError("");
      setDenied(null);
    } catch (cause) {
      if (!alive.current) return;
      setDenied(getPermissionDenialDetails(cause));
      setLoadError(getApiErrorMessage(cause));
    }
  }, [tenantId, institutionId]);
  useEffect(() => {
    void load();
  }, [load]);

  if (denied) return <PermissionDeniedState details={denied} />;
  if (loadError) {
    return (
      <ErrorState
        title="We could not load the attendance rules"
        message={loadError}
        action={
          <Button type="button" variant="secondary" onClick={() => void load()}>
            Try again
          </Button>
        }
      />
    );
  }
  if (!rules) return <SkeletonCard />;

  async function remove(row: AttendanceMinimum) {
    const who = row.departmentName ?? "the whole institution";
    const ok = await confirm({
      title: row.planned ? "Cancel this planned change?" : `Remove the minimum of ${who}?`,
      message: row.planned
        ? `The minimum of ${Number(row.minimumPercent)}% for ${who} will not start on ${formatDay(row.from)}. What counts today stays.`
        : `From today ${who} follows the minimum of the institution.`,
      confirmLabel: row.planned ? "Cancel the change" : "Remove",
      cancelLabel: "Keep it",
    });
    if (!ok) return;
    setBusyId(row.id);
    try {
      await attendanceRulesApi.removeMinimum(tenantId, institutionId, row.id);
      feedback.success(
        row.planned ? "The planned change is cancelled." : "The minimum is removed.",
      );
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    if (alive.current) setBusyId("");
  }

  return (
    <>
      <Panel
        title="Minimum attendance"
        description="A student below this does not get a hall ticket, unless it is given by hand with a reason. A student with no attendance yet is not held back."
        action={
          <Button type="button" size="sm" onClick={() => setForm({ departmentId: "" })}>
            Set a minimum
          </Button>
        }
      >
        <DataTable
          headers={["For", "Minimum", "From", "Until", "Status", "Actions"]}
          ariaLabel="Minimum attendance"
          empty={rules.minimums.length === 0}
          emptyMessage="No minimum attendance is set. Use Set a minimum: hall tickets cannot be checked without one."
        >
          {rules.minimums.map((row) => {
            const who = row.departmentName ?? "Whole institution";
            return (
              <tr key={row.id}>
                <td>{who}</td>
                <td>{Number(row.minimumPercent)}%</td>
                <td>{formatDay(row.from)}</td>
                <td>{row.to ? formatDay(row.to) : "No end date"}</td>
                <td>
                  <Badge tone={row.planned ? "info" : "success"}>
                    {row.planned ? "Starts later" : "In use"}
                  </Badge>
                </td>
                <td>
                  <div className="app-inline-actions">
                    {!row.planned && (
                      <Button
                        type="button"
                        size="sm"
                        variant="secondary"
                        aria-label={`Change the minimum of ${who}`}
                        onClick={() => setForm({ departmentId: row.departmentId ?? "" })}
                      >
                        Change
                      </Button>
                    )}
                    {(row.planned || row.departmentId) && (
                      <Button
                        type="button"
                        size="sm"
                        variant="tertiary"
                        busy={busyId === row.id}
                        aria-label={
                          row.planned
                            ? `Cancel the planned minimum of ${who}`
                            : `Remove the minimum of ${who}`
                        }
                        onClick={() => void remove(row)}
                      >
                        {row.planned ? "Cancel" : "Remove"}
                      </Button>
                    )}
                  </div>
                </td>
              </tr>
            );
          })}
        </DataTable>
      </Panel>
      {rules.markingPattern && (
        <PatternPanel
          key={rules.markingPattern}
          tenantId={tenantId}
          institutionId={institutionId}
          saved={rules.markingPattern}
          onSaved={load}
        />
      )}
      {dialog}
      {form && (
        <MinimumForm
          tenantId={tenantId}
          rules={rules}
          departmentId={form.departmentId}
          onClose={() => setForm(null)}
          onSaved={() => {
            setForm(null);
            feedback.success("The minimum attendance is saved.");
            void load();
          }}
        />
      )}
    </>
  );
}

function PatternPanel({
  tenantId,
  institutionId,
  saved,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  saved: MarkingPattern;
  onSaved: () => Promise<void>;
}) {
  const [pattern, setPattern] = useState<MarkingPattern>(saved);
  const [saving, setSaving] = useState(false);

  async function save() {
    setSaving(true);
    try {
      await attendanceRulesApi.setPattern(tenantId, institutionId, pattern);
      feedback.success("Saved. The attendance register now follows this choice.");
      await onSaved();
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    setSaving(false);
  }

  return (
    <Panel
      title="How the register is taken"
      description="This is what class teachers can choose on the attendance page. Registers already taken do not change."
    >
      <div className="app-panel__body app-stack">
        <RadioGroup
          name="marking-pattern"
          label="Daily register"
          options={PATTERNS}
          value={pattern}
          onChange={(value) => setPattern(value as MarkingPattern)}
          hint="Each register counts as one class held, so twice a day counts as two."
        />
        <Button
          type="button"
          disabled={pattern === saved}
          busy={saving}
          onClick={() => void save()}
        >
          Save
        </Button>
      </div>
    </Panel>
  );
}

function MinimumForm({
  tenantId,
  rules,
  departmentId: startDepartment,
  onClose,
  onSaved,
}: {
  tenantId: string;
  rules: AttendanceRules;
  departmentId: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const inUse = (department: string) =>
    rules.minimums.find((row) => !row.planned && (row.departmentId ?? "") === department);
  const [departmentId, setDepartmentId] = useState(startDepartment);
  const [percent, setPercent] = useState(() => {
    const current = inUse(startDepartment);
    return current ? String(Number(current.minimumPercent)) : "";
  });
  const [from, setFrom] = useState(rules.today);
  const errors = useFormErrors();

  async function save() {
    errors.clearAll();
    const value = Number(percent);
    if (percent.trim() === "" || Number.isNaN(value) || value < 0 || value > 100) {
      errors.setFieldError("minimumAttendancePercentage", "Enter a number from 0 to 100.");
      return;
    }
    if (from < rules.today) {
      errors.setFieldError("effectiveFrom", "Choose today or a later date.");
      return;
    }
    try {
      await attendanceRulesApi.setMinimum(tenantId, {
        institutionId: rules.institutionId,
        departmentId: departmentId || null,
        minimumAttendancePercentage: value,
        effectiveFrom: from,
      });
      onSaved();
    } catch (cause) {
      errors.handleApiError(cause);
    }
  }

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title="Set the minimum attendance"
      description="The minimum that counts now keeps counting until the day before the start date."
      submitLabel="Save"
      error={errors.formError}
      onSubmit={save}
    >
      {rules.departments.length > 0 && (
        <SelectField
          id="minimum-department"
          label="For"
          value={departmentId}
          hint="A department without its own minimum follows the institution."
          onChange={(e) => setDepartmentId(e.target.value)}
          options={[
            { value: "", label: "Whole institution" },
            ...rules.departments.map((item) => ({ value: item.id, label: item.name })),
          ]}
        />
      )}
      <div className="app-form-grid">
        <TextField
          id="minimum-percent"
          label="Minimum attendance (%)"
          type="number"
          required
          min="0"
          max="100"
          step="0.01"
          value={percent}
          error={errors.fieldErrors.minimumAttendancePercentage}
          onChange={(e) => {
            setPercent(e.target.value);
            errors.clearFieldError("minimumAttendancePercentage");
          }}
        />
        <DateField
          id="minimum-from"
          label="Starts on"
          required
          min={rules.today}
          value={from}
          error={errors.fieldErrors.effectiveFrom}
          onChange={(e) => {
            setFrom(e.target.value);
            errors.clearFieldError("effectiveFrom");
          }}
        />
      </div>
    </FormModal>
  );
}
