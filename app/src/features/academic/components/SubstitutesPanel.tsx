import { useCallback, useEffect, useRef, useState } from "react";
import {
  Badge,
  Button,
  DataTable,
  DateField,
  ErrorState,
  FormModal,
  Notice,
  Panel,
  PermissionDeniedState,
  RadioGroup,
  SelectField,
  SkeletonCard,
} from "../../../design-system/components";
import { feedback, useConfirm, useFormErrors } from "../../../hooks";
import {
  getApiErrorMessage,
  getPermissionDenialDetails,
  type PermissionDenialDetails,
} from "../../../services/apiHelper";
import { formatDay } from "../../../utils/dateUtils";
import {
  substitutesApi,
  type Covered,
  type Substitute,
  type SubstituteTarget,
  type SubstituteTargets,
  type SubstituteTeacher,
} from "../api/substitutesApi";

const STATES: Record<Substitute["state"], { label: string; tone: "success" | "info" | "neutral" }> =
  {
    ACTIVE: { label: "Now", tone: "success" },
    UPCOMING: { label: "Starts later", tone: "info" },
    FINISHED: { label: "Finished", tone: "neutral" },
    ENDED: { label: "Ended early", tone: "neutral" },
  };
const days = (row: Pick<Substitute, "startDate" | "endDate">) =>
  row.startDate === row.endDate
    ? formatDay(row.startDate)
    : `${formatDay(row.startDate)} to ${formatDay(row.endDate)}`;
const what = (row: Pick<Substitute, "kind" | "subjectName">) =>
  row.kind === "REGISTER" ? "Daily register" : (row.subjectName ?? "Subject");

/** Substitute teachers of one institution (SUBSTITUTE_ASSIGN): who covers what, set a new one, end one. */
export function SubstitutesPanel({
  tenantId,
  institutionId,
}: {
  tenantId: string;
  institutionId: string;
}) {
  const { confirm, dialog } = useConfirm();
  const [past, setPast] = useState(false);
  const [rows, setRows] = useState<Substitute[] | null>(null);
  const [loadError, setLoadError] = useState("");
  const [denied, setDenied] = useState<PermissionDenialDetails | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [busyId, setBusyId] = useState("");
  // Only the newest answer counts, so a slow one never replaces the list chosen after it.
  const asked = useRef(0);

  const load = useCallback(async () => {
    const mine = ++asked.current;
    try {
      const answer = await substitutesApi.list(tenantId, institutionId, past);
      if (mine !== asked.current) return;
      setRows(answer);
      setLoadError("");
      setDenied(null);
    } catch (cause) {
      if (mine !== asked.current) return;
      setDenied(getPermissionDenialDetails(cause));
      setLoadError(getApiErrorMessage(cause));
    }
  }, [tenantId, institutionId, past]);
  useEffect(() => {
    setRows(null);
    void load();
    return () => {
      asked.current++;
    };
  }, [load]);

  async function end(row: Substitute) {
    const ok = await confirm({
      title: "End this substitute?",
      message: `${row.substituteTeacher} will no longer take ${what(row).toLowerCase()} of ${row.className}. ${row.originalTeacher ?? "The usual teacher"} takes it again. Both are told.`,
      confirmLabel: "End substitute",
      cancelLabel: "Keep it",
    });
    if (!ok) return;
    setBusyId(row.id);
    try {
      await substitutesApi.end(tenantId, row.id);
      feedback.success("The substitute is ended.");
    } catch (cause) {
      feedback.error(getApiErrorMessage(cause));
    }
    await load();
    setBusyId("");
  }

  if (denied) return <PermissionDeniedState details={denied} />;
  return (
    <>
      <Panel
        title="Substitute teachers"
        description="A substitute takes a class for another teacher on the days you choose. On those days the substitute can mark the attendance."
        action={
          <Button type="button" size="sm" onClick={() => setFormOpen(true)}>
            Assign a substitute
          </Button>
        }
      >
        <div className="app-inline-actions">
          <Button
            type="button"
            size="sm"
            variant={past ? "tertiary" : "secondary"}
            aria-pressed={!past}
            onClick={() => setPast(false)}
          >
            Now and coming
          </Button>
          <Button
            type="button"
            size="sm"
            variant={past ? "secondary" : "tertiary"}
            aria-pressed={past}
            onClick={() => setPast(true)}
          >
            Last 90 days
          </Button>
        </div>
        {loadError ? (
          <ErrorState
            title="We could not load the substitutes"
            message={loadError}
            action={
              <Button type="button" variant="secondary" onClick={() => void load()}>
                Try again
              </Button>
            }
          />
        ) : !rows ? (
          <SkeletonCard />
        ) : (
          <DataTable
            headers={["Class", "Covers", "Usual teacher", "Substitute", "Days", "Status", "Actions"]}
            ariaLabel="Substitute teachers"
            empty={rows.length === 0}
            emptyMessage={
              past
                ? "No substitute finished in the last 90 days."
                : "No substitute is set. Use Assign a substitute when a teacher is away."
            }
          >
            {rows.map((row) => (
              <tr key={row.id}>
                <td>{row.className}</td>
                <td>{what(row)}</td>
                <td>{row.originalTeacher ?? "Not set"}</td>
                <td>{row.substituteTeacher}</td>
                <td>{days(row)}</td>
                <td>
                  <span className="app-inline-actions">
                    <Badge tone={STATES[row.state].tone}>{STATES[row.state].label}</Badge>
                    {row.forLeave && <Badge tone="neutral">For leave</Badge>}
                  </span>
                </td>
                <td>
                  {(row.state === "ACTIVE" || row.state === "UPCOMING") && (
                    <Button
                      type="button"
                      size="sm"
                      variant="secondary"
                      busy={busyId === row.id}
                      aria-label={`End ${row.substituteTeacher} for ${what(row)}, ${row.className}`}
                      onClick={() => void end(row)}
                    >
                      End
                    </Button>
                  )}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      {dialog}
      {formOpen && (
        <AssignSubstituteForm
          tenantId={tenantId}
          institutionId={institutionId}
          onClose={() => setFormOpen(false)}
          onSaved={() => {
            setFormOpen(false);
            if (past) setPast(false);
            else void load();
          }}
        />
      )}
    </>
  );
}

/** Start values when the form is opened from a found teacher. */
export type SubstituteStart = {
  subjectAllocationId: string;
  staffAssignmentId: string;
  date: string;
};

export function AssignSubstituteForm({
  tenantId,
  institutionId,
  start,
  onClose,
  onSaved,
}: {
  tenantId: string;
  institutionId: string;
  start?: SubstituteStart;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [targets, setTargets] = useState<SubstituteTargets | null>(null);
  const [kind, setKind] = useState<Substitute["kind"]>("SUBJECT");
  const [targetId, setTargetId] = useState(start?.subjectAllocationId ?? "");
  const [from, setFrom] = useState(start?.date ?? "");
  const [to, setTo] = useState(start?.date ?? "");
  const [teacherId, setTeacherId] = useState(start?.staffAssignmentId ?? "");
  const [teachers, setTeachers] = useState<SubstituteTeacher[] | null>(null);
  const [searching, setSearching] = useState(false);
  const errors = useFormErrors();
  const { handleApiError, clearAll } = errors;

  useEffect(() => {
    let active = true;
    substitutesApi
      .targets(tenantId, institutionId)
      .then((answer) => {
        if (!active) return;
        setTargets(answer);
        // A subject without a published period cannot be covered, so it is not offered.
        setTargetId((value) => (answer.subjects.some((item) => item.id === value) ? value : ""));
        setFrom((value) => value || answer.today);
        setTo((value) => value || answer.today);
      })
      .catch((cause) => {
        if (active) handleApiError(cause);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, handleApiError]);

  // Who is free depends on the class and the days, so ask again when one of them changes.
  useEffect(() => {
    setTeachers(null);
    setSearching(false);
    if (!targetId || !from || !to || to < from) return;
    let active = true;
    setSearching(true);
    substitutesApi
      .teachers(tenantId, institutionId, covered(kind, targetId), from, to)
      .then((answer) => {
        if (!active) return;
        setTeachers(answer);
        setTeacherId((value) =>
          answer.some((item) => item.free && item.staffAssignmentId === value) ? value : "",
        );
      })
      .catch((cause) => {
        if (active) handleApiError(cause);
      })
      .finally(() => {
        if (active) setSearching(false);
      });
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, kind, targetId, from, to, handleApiError]);

  async function save() {
    clearAll();
    if (!targetId) {
      errors.setFieldError("target", "Choose what the substitute takes.");
      return;
    }
    if (to < from) {
      errors.setFieldError("endDate", "The last day cannot be before the first day.");
      return;
    }
    if (!teacherId) {
      errors.setFieldError("staffAssignmentId", "Choose a teacher who is free.");
      return;
    }
    try {
      await substitutesApi.assign(tenantId, {
        institutionId,
        ...covered(kind, targetId),
        staffAssignmentId: teacherId,
        startDate: from,
        endDate: to,
      });
      feedback.success("The substitute is set. Both teachers are told.");
      onSaved();
    } catch (cause) {
      handleApiError(cause);
    }
  }

  const list = targets ? (kind === "SUBJECT" ? targets.subjects : targets.registers) : [];
  const chosen = list.find((item) => item.id === targetId);
  const free = teachers?.filter((item) => item.free) ?? [];
  const option = (item: SubstituteTeacher) => (
    <option key={item.staffAssignmentId} value={item.staffAssignmentId} disabled={!item.free}>
      {item.name}
      {item.designation ? ` · ${item.designation}` : ""}
      {item.free || !item.reason ? "" : ` · ${item.reason}`}
    </option>
  );
  const group = (label: string, items: SubstituteTeacher[]) =>
    items.length > 0 && <optgroup label={label}>{items.map(option)}</optgroup>;

  return (
    <FormModal
      isOpen
      onClose={onClose}
      title="Assign a substitute"
      description="Choose the class, the days and a teacher who is free. One day is enough."
      submitLabel="Assign"
      submitDisabled={!targets}
      error={errors.formError}
      onSubmit={save}
    >
      <RadioGroup
        name="substitute-kind"
        label="What does the substitute take?"
        options={[
          { value: "SUBJECT", label: "One subject of a class" },
          {
            value: "REGISTER",
            label: "The daily register",
            hint: "In place of the class teacher.",
          },
        ]}
        value={kind}
        onChange={(value) => {
          setKind(value as Substitute["kind"]);
          setTargetId("");
          setTeacherId("");
          clearAll();
        }}
      />
      <SelectField
        id="substitute-target"
        label={kind === "SUBJECT" ? "Class and subject" : "Class"}
        required
        value={targetId}
        error={errors.fieldErrors.target}
        hint={
          chosen
            ? `Usual teacher: ${chosen.teacherName ?? "not set"}`
            : targets && list.length === 0
              ? kind === "SUBJECT"
                ? "No subject has a period in the published timetable yet."
                : "No class has a class teacher yet."
              : undefined
        }
        onChange={(e) => {
          setTargetId(e.target.value);
          clearAll();
        }}
      >
        <option value="">{targets ? "Choose" : "Loading"}</option>
        {list.map((item) => (
          <option key={item.id} value={item.id}>
            {name(item)}
          </option>
        ))}
      </SelectField>
      <div className="app-form-grid">
        <DateField
          id="substitute-from"
          label="First day"
          required
          min={targets?.today}
          value={from}
          error={errors.fieldErrors.startDate}
          onChange={(e) => {
            const day = e.target.value;
            setFrom(day);
            if (to < day) setTo(day);
            clearAll();
          }}
        />
        <DateField
          id="substitute-to"
          label="Last day"
          required
          min={from}
          value={to}
          error={errors.fieldErrors.endDate}
          onChange={(e) => {
            setTo(e.target.value);
            clearAll();
          }}
        />
      </div>
      <SelectField
        id="substitute-teacher"
        label="Substitute"
        required
        disabled={!teachers}
        value={teacherId}
        error={errors.fieldErrors.staffAssignmentId}
        hint={
          kind === "REGISTER" && teachers
            ? "The daily register has no fixed period, so check that this teacher has the time."
            : undefined
        }
        onChange={(e) => {
          setTeacherId(e.target.value);
          errors.clearFieldError("staffAssignmentId");
        }}
      >
        <option value="">{searching ? "Loading" : "Choose"}</option>
        {group(
          "Teaches this subject",
          free.filter((item) => item.sameSubject),
        )}
        {group(
          "Other free teachers",
          free.filter((item) => !item.sameSubject),
        )}
        {group("Not free", teachers?.filter((item) => !item.free) ?? [])}
      </SelectField>
      {teachers && free.length === 0 && (
        <Notice tone="warning" inline>
          No teacher is free on these days. Choose fewer days, or set one substitute per day.
        </Notice>
      )}
    </FormModal>
  );
}

const covered = (kind: Substitute["kind"], id: string): Covered =>
  kind === "SUBJECT" ? { subjectAllocationId: id } : { sectionId: id };
const name = (item: SubstituteTarget) =>
  item.subjectName ? `${item.className} · ${item.subjectName}` : item.className;
