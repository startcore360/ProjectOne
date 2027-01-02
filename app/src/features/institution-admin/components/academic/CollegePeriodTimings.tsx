import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link } from "react-router-dom";
import {
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  ErrorState,
  FormModal,
  Notice,
  Panel,
  PermissionDeniedState,
  RadioGroup,
  SelectField,
  TextField,
} from "../../../../design-system/components";
import { feedback, useConfirm } from "../../../../hooks";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../../services/apiHelper";
import { useTenantAccess } from "../../../profile/hooks/useTenantAccess";
import {
  institutionService,
  type AcademicSessionItem,
  type PeriodStructureItem,
  type PeriodStructurePayload,
  type PeriodStructureSlot,
  type ProgramItem,
  type ProgramYearItem,
  type SemesterItem,
} from "../../api/institutionService";
import "./CollegePeriodTimings.css";

const DAYS = [
  { value: 1, label: "Mon" },
  { value: 2, label: "Tue" },
  { value: 3, label: "Wed" },
  { value: 4, label: "Thu" },
  { value: 5, label: "Fri" },
  { value: 6, label: "Sat" },
  { value: 7, label: "Sun" },
];
const MAX_SLOTS = 40;
const MAX_PERIODS = 20;

type Scope = "ALL" | "YEAR" | "SEMESTER";
type Row = { id: number; start: string; end: string; isBreak: boolean; breakLabel: string };
type Draft = {
  editing: PeriodStructureItem | null;
  programId: string;
  scope: Scope;
  yearId: string;
  semesterId: string;
  days: number[];
  rows: Row[];
};
type Catalog = { years: ProgramYearItem[]; semesters: SemesterItem[]; error?: string };
type Errors = { program?: string; year?: string; semester?: string; days?: string; slots?: string; rows: Record<number, { start?: string; end?: string }> };

const NO_ERRORS: Errors = { rows: {} };
const clock = (value: string) => value.slice(0, 5);
const isScopeOverride = (item: PeriodStructureItem) => Boolean(item.programYearId || item.semesterId);

const dayText = (days: number[]) => {
  const sorted = [...days].sort((a, b) => a - b);
  const run = sorted.every((day, index) => day === sorted[0] + index);
  const label = (day: number) => DAYS.find((item) => item.value === day)?.label ?? "";
  if (run && sorted.length > 2) return `${label(sorted[0])} to ${label(sorted[sorted.length - 1])}`;
  return sorted.map(label).join(", ");
};

const validate = (draft: Draft): Errors => {
  const errors: Errors = { rows: {} };
  if (!draft.programId) errors.program = "Choose a program.";
  if (draft.scope === "YEAR" && !draft.yearId) errors.year = "Choose a year.";
  if (draft.scope === "SEMESTER" && !draft.semesterId) errors.semester = "Choose a semester.";
  if (draft.days.length === 0) errors.days = "Choose at least one working day.";
  let previousEnd = "";
  for (const row of draft.rows) {
    const problem: { start?: string; end?: string } = {};
    if (!row.start) problem.start = "Enter a start time.";
    else if (previousEnd && row.start < previousEnd) problem.start = `Overlaps or is out of order. Start at ${previousEnd} or later.`;
    if (!row.end) problem.end = "Enter an end time.";
    else if (row.start && row.end <= row.start) problem.end = "End time must be after the start time.";
    if (problem.start || problem.end) errors.rows[row.id] = problem;
    if (row.end) previousEnd = row.end;
  }
  const periods = draft.rows.filter((row) => !row.isBreak).length;
  if (periods === 0) errors.slots = "Add at least one teaching period.";
  else if (periods > MAX_PERIODS) errors.slots = `Use at most ${MAX_PERIODS} teaching periods.`;
  return errors;
};

const hasErrors = (errors: Errors) =>
  Boolean(errors.program || errors.year || errors.semester || errors.days || errors.slots) || Object.keys(errors.rows).length > 0;

const toSlots = (rows: Row[]): PeriodStructureSlot[] => {
  let period = 0;
  return rows.map((row, index) => ({
    slotOrder: index + 1,
    periodNo: row.isBreak ? null : ++period,
    startTime: row.start,
    endTime: row.end,
    isBreak: row.isBreak,
    breakLabel: row.isBreak ? row.breakLabel.trim() || "Break" : null,
  }));
};

type Props = { tenantId: string; institutionId: string; programs: ProgramItem[]; readOnly?: boolean };

/**
 * College only: the daily period timings of each program, with an optional override for one year or one semester.
 * The server allows one set of timings per program, year or semester in each academic year.
 */
export function CollegePeriodTimings({ tenantId, institutionId, programs, readOnly: forcedReadOnly = false }: Props) {
  const { can, permissions } = useTenantAccess();
  // Hidden only when the permissions are known and do not include it; the server enforces either way.
  const readOnly = forcedReadOnly || Boolean(permissions && !can("STRUCTURE_MANAGE"));
  const { confirm, dialog: confirmDialog } = useConfirm();

  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [structures, setStructures] = useState<PeriodStructureItem[]>([]);
  const [chosenSessionId, setChosenSessionId] = useState("");
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);

  const [draft, setDraft] = useState<Draft | null>(null);
  const [errors, setErrors] = useState<Errors>(NO_ERRORS);
  const [saveError, setSaveError] = useState("");
  const [templateBusy, setTemplateBusy] = useState(false);
  const [copyBusy, setCopyBusy] = useState(false);
  const [copyError, setCopyError] = useState("");
  const [copyResult, setCopyResult] = useState("");
  const nextRowId = useRef(1);

  const [catalog, setCatalog] = useState<Record<string, Catalog>>({});
  const requested = useRef(new Set<string>());

  const load = useCallback(async () => {
    try {
      const [sessionRows, structureRows] = await Promise.all([
        institutionService.listAcademicSessions(tenantId, institutionId),
        institutionService.listPeriodStructures(tenantId, institutionId),
      ]);
      setSessions(sessionRows);
      setStructures(structureRows);
      setLoadError(null);
    } catch (cause) {
      setLoadError(cause);
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    void (async () => {
      await load();
    })();
  }, [load]);

  const current = sessions.find((item) => item.status === "ACTIVE");
  const sessionId = chosenSessionId || current?.academicSessionId || "";
  const mine = useMemo(
    () => structures.filter((item) => item.academicSessionId === sessionId && item.programId),
    [structures, sessionId],
  );

  const loadCatalog = useCallback(
    async (programId: string) => {
      requested.current.add(programId);
      try {
        const years = await institutionService.listProgramYears(tenantId, institutionId, programId);
        const semesters = (
          await Promise.all(years.map((year) => institutionService.listSemesters(tenantId, institutionId, year.programYearId)))
        ).flat();
        setCatalog((all) => ({ ...all, [programId]: { years, semesters } }));
      } catch (cause) {
        requested.current.delete(programId);
        setCatalog((all) => ({ ...all, [programId]: { years: [], semesters: [], error: getApiErrorMessage(cause) } }));
      }
    },
    [tenantId, institutionId],
  );

  // Years and semesters are needed for the list's "Applies to" text and for the dialog's choices.
  const draftProgramId = draft?.programId ?? "";
  useEffect(() => {
    const wanted = [...mine.filter(isScopeOverride).map((item) => item.programId as string), draftProgramId];
    for (const id of new Set(wanted)) {
      if (id && !requested.current.has(id)) void loadCatalog(id);
    }
  }, [mine, draftProgramId, loadCatalog]);

  const appliesTo = (item: PeriodStructureItem) => {
    const known = catalog[item.programId ?? ""];
    if (item.programYearId) {
      return known?.years.find((year) => year.programYearId === item.programYearId)?.label ?? "One year";
    }
    if (item.semesterId) {
      return known?.semesters.find((semester) => semester.semesterId === item.semesterId)?.label ?? "One semester";
    }
    return "All years";
  };

  const toRows = (slots: PeriodStructureSlot[]): Row[] =>
    [...slots]
      .sort((a, b) => a.slotOrder - b.slotOrder)
      .map((slot) => ({
        id: nextRowId.current++,
        start: clock(slot.startTime),
        end: clock(slot.endTime),
        isBreak: slot.isBreak,
        breakLabel: slot.breakLabel ?? "",
      }));

  const openDraft = (editing: PeriodStructureItem | null) => {
    setErrors(NO_ERRORS);
    setSaveError("");
    setCopyResult("");
    setDraft({
      editing,
      programId: editing?.programId ?? "",
      scope: editing?.semesterId ? "SEMESTER" : editing?.programYearId ? "YEAR" : "ALL",
      yearId: editing?.programYearId ?? "",
      semesterId: editing?.semesterId ?? "",
      days: editing?.workingDays ?? [1, 2, 3, 4, 5, 6],
      rows: editing
        ? toRows(editing.slots)
        : [{ id: nextRowId.current++, start: "", end: "", isBreak: false, breakLabel: "" }],
    });
  };

  const change = (patch: Partial<Draft>) => setDraft((value) => (value ? { ...value, ...patch } : value));
  const changeRow = (id: number, patch: Partial<Row>) =>
    setDraft((value) =>
      value ? { ...value, rows: value.rows.map((row) => (row.id === id ? { ...row, ...patch } : row)) } : value,
    );
  const addRow = () =>
    setDraft((value) =>
      value
        ? {
            ...value,
            rows: [
              ...value.rows,
              { id: nextRowId.current++, start: value.rows[value.rows.length - 1]?.end ?? "", end: "", isBreak: false, breakLabel: "" },
            ],
          }
        : value,
    );

  const applyTemplate = async () => {
    setTemplateBusy(true);
    setSaveError("");
    try {
      const slots = await institutionService.getPeriodTemplate(tenantId, institutionId, "COLLEGE_STANDARD");
      change({ rows: toRows(slots) });
      setErrors(NO_ERRORS);
    } catch (cause) {
      setSaveError(getApiErrorMessage(cause));
    } finally {
      setTemplateBusy(false);
    }
  };

  const save = async () => {
    if (!draft) return;
    const problems = validate(draft);
    setErrors(problems);
    setSaveError("");
    if (hasErrors(problems)) return;
    const { editing } = draft;
    const programName = programs.find((program) => program.programId === draft.programId)?.programName ?? "Program";
    const known = catalog[draft.programId];
    const scopeName =
      draft.scope === "YEAR"
        ? known?.years.find((year) => year.programYearId === draft.yearId)?.label
        : draft.scope === "SEMESTER"
          ? known?.semesters.find((semester) => semester.semesterId === draft.semesterId)?.label
          : "All years";
    const payload: PeriodStructurePayload = {
      academicSessionId: editing?.academicSessionId ?? sessionId,
      name: editing?.name ?? `${programName} - ${scopeName}`.slice(0, 100),
      workingDays: [...draft.days].sort((a, b) => a - b),
      programId: draft.programId,
      programYearId: draft.scope === "YEAR" ? draft.yearId : null,
      semesterId: draft.scope === "SEMESTER" ? draft.semesterId : null,
      slots: toSlots(draft.rows),
    };
    try {
      if (editing) {
        await institutionService.updatePeriodStructure(tenantId, institutionId, editing.periodStructureId, payload);
      } else {
        await institutionService.createPeriodStructure(tenantId, institutionId, payload);
      }
      setDraft(null);
      feedback.success("Period timings saved.");
      await load();
    } catch (cause) {
      setSaveError(getApiErrorMessage(cause));
    }
  };

  const copyLastYear = async () => {
    setCopyBusy(true);
    setCopyError("");
    setCopyResult("");
    try {
      const plan = await institutionService.previewPeriodStructureCopy(tenantId, institutionId, sessionId);
      const skipped = plan.skipped.length > 0 ? `Skipped: ${plan.skipped.join(", ")}.` : "";
      if (plan.copied.length === 0) {
        setCopyResult(`Nothing to copy. ${skipped}`.trim());
        return;
      }
      const ok = await confirm({
        title: "Copy last year's timings?",
        message: `Will be copied: ${plan.copied.join(", ")}. ${skipped}`.trim(),
        confirmLabel: "Copy now",
        confirmTone: "primary",
      });
      if (!ok) return;
      const result = await institutionService.copyPreviousYearPeriodStructures(tenantId, institutionId, sessionId);
      setCopyResult(
        `Copied ${result.copied.length} from last year.${result.skipped.length > 0 ? ` Skipped: ${result.skipped.join(", ")}.` : ""}`,
      );
      await load();
    } catch (cause) {
      setCopyError(getApiErrorMessage(cause));
    } finally {
      setCopyBusy(false);
    }
  };

  if (loading) {
    return (
      <Panel title="Period timings">
        <DataTable headers={["Program", "Applies to", "Working days", "Periods", "Day"]} loading loadingLabel="Loading period timings" />
      </Panel>
    );
  }
  if (loadError) {
    const denied = getPermissionDenialDetails(loadError);
    if (denied) return <PermissionDeniedState details={denied} />;
    return (
      <ErrorState
        title="Period timings could not be loaded"
        message={getApiErrorMessage(loadError)}
        action={
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              setLoading(true);
              void load();
            }}
          >
            Retry
          </Button>
        }
      />
    );
  }
  if (!current) {
    return (
      <Notice tone="warning">
        There is no current academic year. Period timings belong to a year, so <Link to="/calendar?tab=years">start the academic year</Link> first.
      </Notice>
    );
  }

  const known = draft ? catalog[draft.programId] : undefined;
  const choicesLoading = Boolean(draft?.programId) && !known;
  const activePrograms = programs.filter(
    (program) => program.status !== "ARCHIVED" || program.programId === draft?.programId,
  );
  const headers = ["Program", "Applies to", "Working days", "Periods", "Day", ...(readOnly ? [] : ["Actions"])];

  return (
    <div className="cpt">
      <Panel title="Period timings" description="The daily periods and breaks of each program. A year or semester can have its own.">
        <div className="cpt__body">
          {sessions.length > 1 && (
            <SelectField
              id="cpt-session"
              label="Academic year"
              value={sessionId}
              onChange={(event) => {
                setChosenSessionId(event.target.value);
                setCopyResult("");
                setCopyError("");
              }}
              options={sessions.map((item) => ({ value: item.academicSessionId, label: item.sessionLabel }))}
            />
          )}
          {!readOnly && (
            <div className="cpt__toolbar">
              <Button type="button" onClick={() => openDraft(null)} disabled={programs.length === 0}>
                Add period timings
              </Button>
              <Button type="button" variant="secondary" busy={copyBusy} onClick={() => void copyLastYear()}>
                Copy last year&apos;s timings
              </Button>
            </div>
          )}
          {!readOnly && programs.length === 0 && <Notice tone="info">Add a program first. Timings are set for each program.</Notice>}
          {copyResult && <Notice tone="success">{copyResult}</Notice>}
          {copyError && (
            <Notice tone="danger" onDismiss={() => setCopyError("")}>
              {copyError}
            </Notice>
          )}
          {mine.length === 0 ? (
            <EmptyState
              title="No period timings yet"
              description={readOnly ? "Nothing has been set for this academic year." : "Add the timings for a program, or copy last year's."}
            />
          ) : (
            <DataTable headers={headers} ariaLabel="Period timings">
              {mine.map((item) => {
                const slots = [...item.slots].sort((a, b) => a.slotOrder - b.slotOrder);
                const breaks = slots.filter((slot) => slot.isBreak).length;
                const periods = slots.length - breaks;
                return (
                  <tr key={item.periodStructureId}>
                    <td>{item.programName ?? "Program"}</td>
                    <td>{appliesTo(item)}</td>
                    <td>{dayText(item.workingDays)}</td>
                    <td>
                      {periods} {periods === 1 ? "period" : "periods"} + {breaks} {breaks === 1 ? "break" : "breaks"}
                    </td>
                    <td>{slots.length > 0 ? `${clock(slots[0].startTime)} – ${clock(slots[slots.length - 1].endTime)}` : "—"}</td>
                    {!readOnly && (
                      <td>
                        <Button
                          type="button"
                          size="sm"
                          variant="secondary"
                          aria-label={`Edit ${item.programName ?? "program"}, ${appliesTo(item)}`}
                          onClick={() => openDraft(item)}
                        >
                          Edit
                        </Button>
                      </td>
                    )}
                  </tr>
                );
              })}
            </DataTable>
          )}
        </div>
      </Panel>

      {draft && !readOnly && (
        <FormModal
          isOpen
          size="lg"
          title={draft.editing ? "Edit period timings" : "Add period timings"}
          description="Saving sets the daily periods and breaks used to plan this program's timetable."
          onClose={() => setDraft(null)}
          onSubmit={save}
          submitLabel="Save timings"
          error={saveError}
        >
          <SelectField
            id="cpt-program"
            label="Program"
            value={draft.programId}
            disabled={Boolean(draft.editing)}
            error={errors.program}
            onChange={(event) => change({ programId: event.target.value, yearId: "", semesterId: "" })}
            options={[
              { value: "", label: "Select a program" },
              ...activePrograms.map((program) => ({ value: program.programId, label: program.programName })),
            ]}
          />
          <RadioGroup
            name="cpt-scope"
            label="Applies to"
            orientation="horizontal"
            disabled={Boolean(draft.editing)}
            hint={draft.editing ? "The program and who it applies to cannot be changed. Add new timings instead." : undefined}
            value={draft.scope}
            onChange={(scope) => change({ scope: scope as Scope, yearId: "", semesterId: "" })}
            options={[
              { value: "ALL", label: "All years" },
              { value: "YEAR", label: "One year" },
              { value: "SEMESTER", label: "One semester" },
            ]}
          />
          {draft.scope !== "ALL" && known?.error && (
            <Notice tone="danger" inline>
              {known.error}{" "}
              <Button type="button" size="sm" variant="secondary" onClick={() => void loadCatalog(draft.programId)}>
                Retry
              </Button>
            </Notice>
          )}
          {draft.scope === "YEAR" && (
            <SelectField
              id="cpt-year"
              label="Year"
              value={draft.yearId}
              disabled={Boolean(draft.editing) || choicesLoading}
              error={errors.year}
              onChange={(event) => change({ yearId: event.target.value })}
              options={[
                { value: "", label: choicesLoading ? "Loading years…" : "Select a year" },
                ...(known?.years ?? []).map((year) => ({ value: year.programYearId, label: year.label })),
              ]}
            />
          )}
          {draft.scope === "SEMESTER" && (
            <SelectField
              id="cpt-semester"
              label="Semester"
              value={draft.semesterId}
              disabled={Boolean(draft.editing) || choicesLoading}
              error={errors.semester}
              onChange={(event) => change({ semesterId: event.target.value })}
              options={[
                { value: "", label: choicesLoading ? "Loading semesters…" : "Select a semester" },
                ...(known?.semesters ?? []).map((semester) => ({ value: semester.semesterId, label: semester.label })),
              ]}
            />
          )}

          <fieldset className="cpt__days">
            <legend>Working days</legend>
            <div className="cpt__inline">
              {DAYS.map((day) => (
                <CheckboxField
                  key={day.value}
                  id={`cpt-day-${day.value}`}
                  label={day.label}
                  checked={draft.days.includes(day.value)}
                  onChange={(event) =>
                    change({
                      days: event.target.checked ? [...draft.days, day.value] : draft.days.filter((d) => d !== day.value),
                    })
                  }
                />
              ))}
            </div>
            {errors.days && (
              <p className="eds-field__error" role="alert">
                {errors.days}
              </p>
            )}
          </fieldset>

          <div className="cpt__inline">
            <Button type="button" variant="secondary" busy={templateBusy} onClick={() => void applyTemplate()}>
              Start from College standard
            </Button>
          </div>
          <ol className="cpt__slots">
            {draft.rows.map((row, index) => (
              <li key={row.id} className="cpt__slot" aria-label={`Row ${index + 1}`}>
                <TextField
                  id={`cpt-start-${row.id}`}
                  label={`Start ${index + 1}`}
                  type="time"
                  value={row.start}
                  error={errors.rows[row.id]?.start}
                  onChange={(event) => changeRow(row.id, { start: event.target.value })}
                />
                <TextField
                  id={`cpt-end-${row.id}`}
                  label={`End ${index + 1}`}
                  type="time"
                  value={row.end}
                  error={errors.rows[row.id]?.end}
                  onChange={(event) => changeRow(row.id, { end: event.target.value })}
                />
                <CheckboxField
                  id={`cpt-break-${row.id}`}
                  label={`Row ${index + 1} is a break`}
                  checked={row.isBreak}
                  onChange={(event) => changeRow(row.id, { isBreak: event.target.checked })}
                />
                {row.isBreak && (
                  <TextField
                    id={`cpt-name-${row.id}`}
                    label={`Break name ${index + 1}`}
                    maxLength={80}
                    placeholder="Break"
                    value={row.breakLabel}
                    onChange={(event) => changeRow(row.id, { breakLabel: event.target.value })}
                  />
                )}
                <Button
                  type="button"
                  size="sm"
                  variant="secondary"
                  aria-label={`Remove row ${index + 1}`}
                  disabled={draft.rows.length === 1}
                  onClick={() => change({ rows: draft.rows.filter((item) => item.id !== row.id) })}
                >
                  Remove
                </Button>
              </li>
            ))}
          </ol>
          {errors.slots && (
            <p className="eds-field__error" role="alert">
              {errors.slots}
            </p>
          )}
          <div className="cpt__inline">
            <Button type="button" variant="secondary" onClick={addRow} disabled={draft.rows.length >= MAX_SLOTS}>
              Add row
            </Button>
          </div>
        </FormModal>
      )}
      {confirmDialog}
    </div>
  );
}
