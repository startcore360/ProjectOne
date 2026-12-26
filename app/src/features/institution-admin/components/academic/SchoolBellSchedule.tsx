import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import {
  Button,
  CheckboxField,
  EmptyState,
  LinkButton,
  Notice,
  Panel,
  SelectField,
  TextField,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  institutionService,
  type AcademicSessionItem,
  type InstitutionItem,
  type PeriodStructureItem,
  type SchoolClassItem,
  type WeeklyOffRuleItem,
} from "../../api/institutionService";
import {
  DEFAULT_ANSWERS,
  DEFAULT_START,
  MAX_BREAKS,
  MAX_PERIODS,
  addRow,
  answersFromRows,
  buildRows,
  computeSlots,
  defaultBreak,
  moveRow,
  removeRow,
  rowsFromSlots,
  summarize,
  summarizeSlots,
  updateRow,
  validateAnswers,
  validateDay,
  periodCount,
  type BellAnswers,
  type BellRow,
} from "./bellSchedule";
import "./SchoolBellSchedule.css";

const DAYS = [
  { value: 1, label: "Mon" },
  { value: 2, label: "Tue" },
  { value: 3, label: "Wed" },
  { value: 4, label: "Thu" },
  { value: 5, label: "Fri" },
  { value: 6, label: "Sat" },
  { value: 7, label: "Sun" },
];

type Props = {
  tenantId: string;
  institution: InstitutionItem;
  schoolClasses: SchoolClassItem[];
  sessions: AcademicSessionItem[];
  sessionId: string;
  onSessionChange: (id: string) => void;
  structures: PeriodStructureItem[];
  readOnly?: boolean;
  onChanged: () => Promise<void>;
  onAdvanced: () => void;
  onAddClasses?: () => void;
};

const dayText = (days: number[]) => {
  const sorted = [...days].sort((a, b) => a - b);
  if (sorted.length === 5 && sorted[0] === 1 && sorted[4] === 5) return "Mon to Fri";
  if (sorted.length === 6 && sorted[0] === 1 && sorted[5] === 6) return "Mon to Sat";
  return sorted.map((d) => DAYS.find((x) => x.value === d)?.label).join(", ");
};

/** A plain error keeps its own sentence; server errors go through the shared reader. */
const reason = (cause: unknown, fallback: string) =>
  (cause instanceof Error && !("response" in cause) ? cause.message : getApiErrorMessage(cause)) || fallback;
const num = (value: string) => (value.trim() === "" ? Number.NaN : Number(value));
const show = (n: number) => (Number.isNaN(n) ? "" : String(n));

/**
 * WHAT: the simple way to set a school's daily bell schedule.
 * HOW: a few plain questions build the whole day, a live list shows it, and any one row can be adjusted.
 * Later rows move by themselves, so there are never gaps or overlaps. The full editor stays one click away.
 * WHY: the long form asked for every period by hand; most schools only need start time, length and breaks.
 */
export function SchoolBellSchedule({
  tenantId,
  institution,
  schoolClasses,
  sessions,
  sessionId,
  onSessionChange,
  structures,
  readOnly = false,
  onChanged,
  onAdvanced,
  onAddClasses,
}: Props) {
  const mine = useMemo(() => structures.filter((item) => item.academicSessionId === sessionId), [structures, sessionId]);
  const activeClasses = useMemo(() => schoolClasses.filter((item) => item.status === "ACTIVE"), [schoolClasses]);
  const covered = useMemo(() => new Set(mine.flatMap((item) => item.classIds ?? [])), [mine]);
  const uncovered = useMemo(() => activeClasses.filter((item) => !covered.has(item.classId)), [activeClasses, covered]);
  const className = (id: string) => schoolClasses.find((item) => item.classId === id)?.className ?? "Class";

  const [weekly, setWeekly] = useState<WeeklyOffRuleItem[]>([]);
  useEffect(() => {
    let active = true;
    institutionService
      .listWeeklyOff(tenantId, institution.institutionId)
      .then((rules) => active && setWeekly(rules))
      .catch(() => active && setWeekly([]));
    return () => {
      active = false;
    };
  }, [tenantId, institution.institutionId]);
  const saturdayHalf = weekly.find((rule) => rule.dayOfWeek === 6 && rule.occurrence === "ALL" && rule.dayType === "HALF_DAY");
  const [editing, setEditing] = useState<PeriodStructureItem | null>(null);
  const [start, setStart] = useState(DEFAULT_START);
  const [answers, setAnswers] = useState<BellAnswers>(DEFAULT_ANSWERS);
  // The answers the list was last built from (or loaded with). Different from `answers` = not in the list yet.
  const [appliedAnswers, setAppliedAnswers] = useState<BellAnswers>(DEFAULT_ANSWERS);
  const [rows, setRows] = useState<BellRow[]>(() => buildRows(DEFAULT_ANSWERS));
  const [name, setName] = useState("School day");
  const [days, setDays] = useState<number[]>([1, 2, 3, 4, 5]);
  const [pickedClasses, setPickedClasses] = useState<string[] | null>(null);
  // True once someone changes the list by hand: answers then stop rebuilding it until "Rebuild" is pressed.
  const [customized, setCustomized] = useState(false);
  const [openRow, setOpenRow] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState("");
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [copyPlan, setCopyPlan] = useState<{ copied: string[]; skipped: string[] } | null>(null);

  const answersWaiting = JSON.stringify(answers) !== JSON.stringify(appliedAnswers);
  // Only changed answers are judged: a saved day may hold values the quick questions do not allow.
  const answerErrors = answersWaiting ? validateAnswers(answers) : {};
  const answersWrong = Object.keys(answerErrors).length > 0;
  const dayErrors = validateDay(start, rows);
  const slots = useMemo(() => computeSlots(start, rows), [start, rows]);
  const summary = summarize(start, rows);
  const classIds = editing ? (editing.classIds ?? []) : (pickedClasses ?? uncovered.map((item) => item.classId));
  const canEdit = !readOnly;
  const showEditor = canEdit && (editing !== null || uncovered.length > 0);

  /** Apply new answers. While the list is untouched it follows the answers live, as the preview always did. */
  const applyAnswers = (next: BellAnswers) => {
    setAnswers(next);
    if (!customized && Object.keys(validateAnswers(next)).length === 0) {
      setRows(buildRows(next));
      setAppliedAnswers(next);
      setOpenRow(null);
    }
  };
  const changeAnswers = (patch: Partial<BellAnswers>) => applyAnswers({ ...answers, ...patch });

  /** How many breaks: add sensible ones or drop the last ones. */
  const setBreakCount = (count: number) => {
    const wanted = Math.max(0, Math.min(Number.isNaN(count) ? 0 : count, MAX_BREAKS));
    const breaks = answers.breaks.slice(0, wanted);
    while (breaks.length < wanted) breaks.push(defaultBreak(breaks, answers.periods));
    applyAnswers({ ...answers, breaks });
  };
  const changeBreak = (index: number, patch: Partial<BellAnswers["breaks"][number]>) =>
    applyAnswers({ ...answers, breaks: answers.breaks.map((item, i) => (i === index ? { ...item, ...patch } : item)) });

  /** Any hand edit of the list. */
  const editRows = (next: BellRow[]) => {
    setRows(next);
    setCustomized(true);
  };

  const rebuild = () => {
    if (Object.keys(validateAnswers(answers)).length > 0) return;
    setRows(buildRows(answers));
    setAppliedAnswers(answers);
    setCustomized(false);
    setOpenRow(null);
    setFieldErrors({});
  };

  /** Forget the changed answers and leave the list as it is. */
  const keepList = () => {
    setAnswers(appliedAnswers);
    setFieldErrors({});
  };

  const resetEditor = () => {
    setEditing(null);
    setStart(DEFAULT_START);
    setAnswers(DEFAULT_ANSWERS);
    setAppliedAnswers(DEFAULT_ANSWERS);
    setRows(buildRows(DEFAULT_ANSWERS));
    setCustomized(false);
    setOpenRow(null);
    setName(mine.length === 0 ? "School day" : "Other classes");
    setDays([1, 2, 3, 4, 5]);
    setPickedClasses(null);
    setFieldErrors({});
  };

  const startEdit = (item: PeriodStructureItem) => {
    const loaded = rowsFromSlots(item.slots);
    setEditing(item);
    setStart(loaded.start);
    setRows(loaded.rows);
    const current = answersFromRows(loaded.rows);
    setAnswers(current);
    setAppliedAnswers(current);
    setCustomized(true);
    setOpenRow(null);
    setName(item.name);
    setDays(item.workingDays);
    setSaved("");
    setError("");
    setFieldErrors({});
  };

  const save = async () => {
    const problems: Record<string, string> = { ...dayErrors };
    if (answersWrong) problems.answers = "Not saved. Correct the answers marked in red first.";
    else if (answersWaiting)
      problems.answers = "Not saved. Your new answers are not in the list yet. Rebuild the list, or keep it as it is.";
    if (!name.trim() || name.trim().length < 2) problems.name = "Give this schedule a name, for example School day.";
    if (days.length === 0) problems.days = "Choose at least one school day.";
    if (!editing && classIds.length === 0) problems.classes = "Choose at least one class.";
    setFieldErrors(problems);
    if (Object.keys(problems).length > 0) return;
    setBusy(true);
    setError("");
    setSaved("");
    try {
      const base = { academicSessionId: sessionId, name: name.trim(), workingDays: days, slots };
      if (editing) {
        await institutionService.updatePeriodStructure(tenantId, institution.institutionId, editing.periodStructureId, {
          ...base,
          classGroupId: editing.classGroupId,
        });
      } else {
        await institutionService.createPeriodStructure(tenantId, institution.institutionId, {
          ...base,
          classGroupName: name.trim(),
          classIds,
        });
      }
      setSaved(`Saved. ${summary.periods} periods, ${summary.from} to ${summary.to}.`);
      resetEditor();
      await onChanged();
    } catch (cause: unknown) {
      setError(reason(cause, "The bell schedule could not be saved. Please try again."));
    } finally {
      setBusy(false);
    }
  };

  const previewCopy = async () => {
    setBusy(true);
    setError("");
    try {
      setCopyPlan(await institutionService.previewPeriodStructureCopy(tenantId, institution.institutionId, sessionId));
    } catch (cause: unknown) {
      setError(reason(cause, "Could not look at last year's schedule."));
    } finally {
      setBusy(false);
    }
  };

  const confirmCopy = async () => {
    setBusy(true);
    setError("");
    try {
      const result = await institutionService.copyPreviousYearPeriodStructures(tenantId, institution.institutionId, sessionId);
      setSaved(`Copied ${result.copied.length} schedule(s) from last year.`);
      setCopyPlan(null);
      await onChanged();
    } catch (cause: unknown) {
      setError(reason(cause, "Could not copy last year's schedule."));
    } finally {
      setBusy(false);
    }
  };

  const afterOptions = Array.from({ length: Math.max(answers.periods - 1, 0) }, (_, i) => ({
    value: i + 1,
    label: `After period ${i + 1}`,
  }));

  return (
    <div className="bell">
      {sessions.length > 1 && (
        <SelectField
          id="bell-session"
          label="Academic year"
          value={sessionId}
          onChange={(e) => {
            onSessionChange(e.target.value);
            resetEditor();
          }}
          options={sessions.map((item) => ({ value: item.academicSessionId, label: item.sessionLabel }))}
        />
      )}

      {saved && <Notice tone="success">{saved}</Notice>}
      {error && (
        <Notice tone="danger" onDismiss={() => setError("")}>
          {error}
        </Notice>
      )}

      {activeClasses.length === 0 ? (
        <EmptyState
          title="Add your classes first"
          description="A bell schedule applies to classes. Add them, then come back and set the school day."
          action={
            onAddClasses ? (
              <Button type="button" onClick={onAddClasses}>
                Add classes
              </Button>
            ) : undefined
          }
        />
      ) : (
        <>
          {mine.length > 0 && (
            <Panel title="Your bell schedules" description="Open one to change its times. Each class uses one schedule.">
              <ul className="bell__cards">
                {mine.map((item) => {
                  const cardSummary = summarizeSlots(item.slots);
                  const names = (item.classIds ?? []).map(className);
                  return (
                    <li key={item.periodStructureId} className="bell__card">
                      <div>
                        <h3>{item.name}</h3>
                        <p>
                          {cardSummary.periods} periods · {cardSummary.from} to {cardSummary.to} · {dayText(item.workingDays)}
                        </p>
                        <p className="bell__muted">
                          {names.length === activeClasses.length ? "All classes" : names.join(", ") || "No classes"}
                        </p>
                      </div>
                      {canEdit && (
                        <Button type="button" size="sm" variant="secondary" onClick={() => startEdit(item)}>
                          Change times
                        </Button>
                      )}
                    </li>
                  );
                })}
              </ul>
              {uncovered.length > 0 && (
                <Notice tone="warning">
                  {uncovered.map((item) => item.className).join(", ")} {uncovered.length === 1 ? "has" : "have"} no bell schedule yet.
                  Add one below.
                </Notice>
              )}
            </Panel>
          )}

          {mine.length === 0 && canEdit && (
            <div className="bell__copy">
              {copyPlan ? (
                <Notice tone="info">
                  <strong>Last year&apos;s schedule will be copied.</strong>{" "}
                  {copyPlan.copied.length > 0 ? `Copy: ${copyPlan.copied.join(", ")}. ` : "Nothing to copy. "}
                  {copyPlan.skipped.length > 0 ? `Skipped: ${copyPlan.skipped.join(", ")}.` : ""}
                  <div className="bell__row-actions">
                    <Button type="button" size="sm" busy={busy} disabled={copyPlan.copied.length === 0} onClick={() => void confirmCopy()}>
                      Copy now
                    </Button>
                    <Button type="button" size="sm" variant="secondary" onClick={() => setCopyPlan(null)}>
                      Cancel
                    </Button>
                  </div>
                </Notice>
              ) : (
                <Button type="button" variant="secondary" busy={busy} onClick={() => void previewCopy()}>
                  Copy last year&apos;s schedule
                </Button>
              )}
            </div>
          )}

          {showEditor && (
            <Panel
              title={editing ? `Change “${editing.name}”` : mine.length === 0 ? "Set the school day" : "Add a bell schedule"}
              description={
                editing
                  ? "Change the answers, or open a row on the right to change just that period."
                  : "Answer a few questions. The day is built for you on the right, and you can still change any row."
              }
            >
              <div className="bell__layout">
                <div className="bell__form">
                  <section className="bell__section" aria-label="School day questions">
                    <div className="bell__questions">
                      <TextField
                        id="bell-start"
                        label="School starts at"
                        type="time"
                        value={start}
                        onChange={(e) => setStart(e.target.value)}
                        error={fieldErrors.start}
                        required
                      />
                      <TextField
                        id="bell-length"
                        label="Each period (minutes)"
                        type="number"
                        min={10}
                        max={120}
                        value={show(answers.periodMinutes)}
                        onChange={(e) => changeAnswers({ periodMinutes: num(e.target.value) })}
                        error={answerErrors.periodMinutes}
                        required
                      />
                      <TextField
                        id="bell-periods"
                        label="Number of periods"
                        type="number"
                        min={1}
                        max={MAX_PERIODS}
                        value={show(answers.periods)}
                        onChange={(e) => changeAnswers({ periods: num(e.target.value) })}
                        error={answerErrors.periods}
                        required
                      />
                      <TextField
                        id="bell-break-count"
                        label="Number of breaks"
                        type="number"
                        min={0}
                        max={MAX_BREAKS}
                        value={String(answers.breaks.length)}
                        onChange={(e) => setBreakCount(num(e.target.value))}
                        hint="Short break, lunch and so on."
                      />
                    </div>

                    {answers.breaks.map((item, index) => (
                      <div key={index} className="bell__break" role="group" aria-label={`Break ${index + 1}`}>
                        <TextField
                          id={`bell-break-${index}-name`}
                          label={`Break ${index + 1} name`}
                          value={item.label}
                          onChange={(e) => changeBreak(index, { label: e.target.value })}
                        />
                        <SelectField
                          id={`bell-break-${index}-after`}
                          label="Comes"
                          value={item.after}
                          onChange={(e) => changeBreak(index, { after: Number(e.target.value) })}
                          options={afterOptions}
                          error={answerErrors[`break${index}After`]}
                        />
                        <TextField
                          id={`bell-break-${index}-minutes`}
                          label="Minutes"
                          type="number"
                          value={show(item.minutes)}
                          onChange={(e) => changeBreak(index, { minutes: num(e.target.value) })}
                          error={answerErrors[`break${index}Minutes`]}
                        />
                      </div>
                    ))}

                    <CheckboxField
                      id="bell-extra"
                      label="Add extra classes (optional)"
                      hint="For example remedial, activity or a zero period. They become ordinary numbered periods."
                      checked={answers.extraPeriods > 0}
                      onChange={(e) => changeAnswers({ extraPeriods: e.target.checked ? 1 : 0 })}
                    />
                    {answers.extraPeriods > 0 && (
                      <div className="bell__questions">
                        <TextField
                          id="bell-extra-count"
                          label="How many extra classes"
                          type="number"
                          min={1}
                          max={6}
                          value={show(answers.extraPeriods)}
                          onChange={(e) => changeAnswers({ extraPeriods: num(e.target.value) })}
                          error={answerErrors.extraPeriods}
                        />
                        <TextField
                          id="bell-extra-minutes"
                          label="Each lasts (minutes)"
                          type="number"
                          value={show(answers.extraMinutes)}
                          onChange={(e) => changeAnswers({ extraMinutes: num(e.target.value) })}
                          error={answerErrors.extraMinutes}
                        />
                        <SelectField
                          id="bell-extra-when"
                          label="When"
                          value={answers.extraWhen}
                          onChange={(e) => changeAnswers({ extraWhen: e.target.value as "before" | "after" })}
                          options={[
                            { value: "after", label: "After the school day" },
                            { value: "before", label: "Before the school day" },
                          ]}
                        />
                      </div>
                    )}

                  </section>

                  <section className="bell__section" aria-label="Days and classes">
                    <fieldset className="bell__days">
                      <legend>School days</legend>
                      <div className="bell__day-row">
                        {DAYS.map((day) => (
                          <CheckboxField
                            key={day.value}
                            id={`bell-day-${day.value}`}
                            label={day.label}
                            checked={days.includes(day.value)}
                            onChange={(e) =>
                              setDays((current) =>
                                e.target.checked ? [...current, day.value] : current.filter((d) => d !== day.value),
                              )
                            }
                          />
                        ))}
                      </div>
                      {fieldErrors.days && (
                        <p className="eds-field__error" role="alert">
                          {fieldErrors.days}
                        </p>
                      )}
                      <p className="bell__muted">
                        {saturdayHalf
                          ? `Saturday is a half day${saturdayHalf.halfDayPeriods ? `: only the first ${saturdayHalf.halfDayPeriods} periods run` : ""}. `
                          : days.includes(6)
                            ? "Is Saturday shorter? "
                            : "Does your school work on Saturday? "}
                        <Link to="/calendar?tab=weekly-off">Set Saturday as off, half day or full day</Link>
                      </p>
                    </fieldset>

                    {editing ? (
                      <p className="bell__muted">
                        Applies to: {(editing.classIds ?? []).map(className).join(", ") || "no classes"}.
                      </p>
                    ) : (
                      <fieldset className="bell__days">
                        <legend>Which classes?</legend>
                        <div className="bell__day-row">
                          {uncovered.map((item) => (
                            <CheckboxField
                              key={item.classId}
                              id={`bell-class-${item.classId}`}
                              label={item.className}
                              checked={classIds.includes(item.classId)}
                              onChange={(e) =>
                                setPickedClasses(
                                  e.target.checked
                                    ? [...classIds, item.classId]
                                    : classIds.filter((id) => id !== item.classId),
                                )
                              }
                            />
                          ))}
                        </div>
                        {fieldErrors.classes && (
                          <p className="eds-field__error" role="alert">
                            {fieldErrors.classes}
                          </p>
                        )}
                      </fieldset>
                    )}

                    <TextField
                      id="bell-name"
                      label="Schedule name"
                      value={name}
                      onChange={(e) => setName(e.target.value)}
                      error={fieldErrors.name}
                      hint="For example School day or Primary day."
                      required
                    />
                  </section>
                </div>

                <aside className="bell__preview" aria-label="Your school day">
                  <h3>
                    Your day{" "}
                    <span>
                      {summary.periods} periods · {summary.from} to {summary.to}
                    </span>
                  </h3>
                  {customized && (
                    <div className="bell__custom">
                      <span>
                        {answersWaiting
                          ? "Your new answers are not in the list yet."
                          : editing
                            ? "Changed answers reach the list only when you rebuild it."
                            : "You changed the list by hand."}
                      </span>
                      <button type="button" onClick={rebuild} disabled={answersWrong}>
                        Rebuild from the answers
                      </button>
                      {answersWaiting && (
                        <button type="button" onClick={keepList}>
                          Keep the list as it is
                        </button>
                      )}
                    </div>
                  )}
                  {(fieldErrors.rows ?? dayErrors.rows) && (
                    <p className="eds-field__error" role="alert">
                      {fieldErrors.rows ?? dayErrors.rows}
                    </p>
                  )}
                  <ol>
                    {rows.map((row, index) => {
                      const slot = slots[index];
                      const title = row.kind === "break" ? row.label || "Break" : `Period ${slot.periodNo}`;
                      return (
                        <li key={row.id} data-break={row.kind === "break" || undefined}>
                          <button
                            type="button"
                            className="bell__row"
                            aria-expanded={openRow === index}
                            onClick={() => setOpenRow(openRow === index ? null : index)}
                          >
                            <span className="bell__time">
                              {slot.startTime} – {slot.endTime}
                            </span>
                            <span className="bell__label">{title}</span>
                            <span className="bell__change" aria-hidden="true">
                              {openRow === index ? "Close" : "Change"}
                            </span>
                          </button>
                          {openRow === index && (
                            <div className="bell__row-editor">
                              <div className="bell__row-fields">
                                {row.kind === "break" && (
                                  <TextField
                                    id={`bell-row-name-${index}`}
                                    label="Name"
                                    value={row.label}
                                    onChange={(e) => editRows(updateRow(rows, index, { label: e.target.value }))}
                                  />
                                )}
                                <TextField
                                  id={`bell-row-minutes-${index}`}
                                  label="Length (minutes)"
                                  type="number"
                                  value={show(row.minutes)}
                                  onChange={(e) => editRows(updateRow(rows, index, { minutes: num(e.target.value) }))}
                                  hint="Later times follow by themselves."
                                />
                              </div>
                              <div className="bell__tools" role="group" aria-label={`Actions for ${title}`}>
                                <button type="button" disabled={index === 0} onClick={() => { editRows(moveRow(rows, index, -1)); setOpenRow(index - 1); }}>
                                  ↑ Move up
                                </button>
                                <button type="button" disabled={index === rows.length - 1} onClick={() => { editRows(moveRow(rows, index, 1)); setOpenRow(index + 1); }}>
                                  ↓ Move down
                                </button>
                                <button type="button" onClick={() => { editRows(addRow(rows, index, "period")); setOpenRow(index + 1); }}>
                                  + Period after
                                </button>
                                <button type="button" onClick={() => { editRows(addRow(rows, index, "break")); setOpenRow(index + 1); }}>
                                  + Break after
                                </button>
                                <button
                                  type="button"
                                  className="bell__delete"
                                  disabled={row.kind === "period" && periodCount(rows) <= 1}
                                  onClick={() => { editRows(removeRow(rows, index)); setOpenRow(null); }}
                                >
                                  Delete
                                </button>
                              </div>
                            </div>
                          )}
                        </li>
                      );
                    })}
                  </ol>
                  <div className="bell__row-actions">
                    <Button type="button" size="sm" variant="secondary" onClick={() => editRows(addRow(rows, -1, "break"))}>
                      + Add at the start
                    </Button>
                    <Button type="button" size="sm" variant="secondary" onClick={() => editRows(addRow(rows, rows.length - 1, "period"))}>
                      + Add a period at the end
                    </Button>
                  </div>
                </aside>
              </div>

              {fieldErrors.answers && answersWaiting && (
                <div className="bell__save-error">
                  <Notice tone="danger" inline>{fieldErrors.answers}</Notice>
                </div>
              )}
              <div className="bell__actions">
                {editing && (
                  <Button type="button" variant="secondary" onClick={resetEditor} disabled={busy}>
                    Cancel
                  </Button>
                )}
                <Button type="button" busy={busy} onClick={() => void save()}>
                  {editing ? "Save changes" : "Save bell schedule"}
                </Button>
              </div>
            </Panel>
          )}
        </>
      )}

      <p className="bell__advanced">
        Need rooms, a schedule for only some classes, or every setting? <LinkButton onClick={onAdvanced}>Open advanced settings</LinkButton>
      </p>
    </div>
  );
}
