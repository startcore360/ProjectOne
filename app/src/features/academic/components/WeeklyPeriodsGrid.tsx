import { useCallback, useEffect, useMemo, useState } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { Icon } from "../../../components/ui/Icon";
import {
  Button,
  CheckboxField,
  DataTable,
  EmptyState,
  ErrorState,
  Modal,
  Notice,
  Panel,
  SelectField,
  TextField,
} from "../../../design-system/components";
import {
  DEFAULT_SETTINGS,
  MAX_PERIODS,
  NO_CLASS,
  cellKeyOf,
  classKeyOf,
  evenSplit,
  parseTotal,
  rowKeyOf,
  settingsKeyOf,
  totalProblem,
  type GridAllocation,
  type SubjectSettings,
} from "./weeklyPeriods";
import "./WeeklyPeriodsGrid.css";

type Props = {
  tenantId: string;
  institutionId: string;
  academicSessionId: string;
  /** Called after a save, so the rest of the timetable wizard reloads. */
  onSaved?: () => void;
  /** Told when there are typed but unsaved numbers, so the page can ask before leaving. */
  onDirtyChange?: (dirty: boolean) => void;
};

const apiPath = (tenantId: string) => `/api/tenants/${tenantId}/academic/timetable/generation`;
const GUIDE_KEY = "edu360.weeklyPeriods.guide";
const plural = (n: number, one: string, many = `${one}s`) => `${n} ${n === 1 ? one : many}`;

/** What the grid holds while the admin edits it. */
type Draft = {
  totals: Record<string, string>;
  /** A teacher split the admin set by hand, per cell. Without one, the total is shared evenly. */
  custom: Record<string, Record<string, number>>;
  leftOut: Set<string>;
  settings: Record<string, SubjectSettings>;
};

/** The grid's starting values from what is saved. */
function draftFrom(rows: GridAllocation[]): Draft {
  const draft: Draft = { totals: {}, custom: {}, leftOut: new Set(), settings: {} };
  for (const row of rows) {
    const cell = cellKeyOf(row);
    const key = settingsKeyOf(row);
    if (row.periods_per_week != null) {
      draft.totals[cell] = String((Number(draft.totals[cell]) || 0) + row.periods_per_week);
      draft.custom[cell] = {
        ...(draft.custom[cell] ?? {}),
        [row.subject_allocation_id]: row.periods_per_week,
      };
      if (row.periods_per_week === 0) draft.leftOut.add(row.subject_allocation_id);
      if (!draft.settings[key])
        draft.settings[key] = {
          maxPerDay: row.max_per_day == null ? "" : String(row.max_per_day),
          preferred: (["MORNING", "AFTERNOON"].includes(row.preferred_part_of_day)
            ? row.preferred_part_of_day
            : "ANY") as SubjectSettings["preferred"],
          roomKind: row.required_room_kind ?? "",
          double: row.needs_double_period,
        };
    }
  }
  // A cell saved with only some of its teachers: those without a row are shared out evenly again.
  for (const [cell, split] of Object.entries(draft.custom)) {
    const ids = rows.filter((r) => cellKeyOf(r) === cell).map((r) => r.subject_allocation_id);
    if (ids.some((id) => !(id in split))) delete draft.custom[cell];
  }
  return draft;
}

/**
 * WHAT: weekly periods for every subject in every section, as one grid (rows: sections, columns: subjects).
 * HOW: pick a class, type the periods a week in each cell. When a subject has more than one teacher, the periods are
 * shared evenly; "Split" changes the share or leaves a teacher out (0 periods: they keep the subject, the generator
 * gives them none). "How taught" sets max per day, morning/afternoon, room and double periods for the whole class.
 * "Save all" sends everything in one call and one transaction.
 * WHY: the old form listed every subject + section + teacher in one dropdown and saved one at a time.
 */
export function WeeklyPeriodsGrid({ tenantId, institutionId, academicSessionId, onSaved, onDirtyChange }: Props) {
  const [rows, setRows] = useState<GridAllocation[] | null>(null);
  const [loadError, setLoadError] = useState("");
  const [retry, setRetry] = useState(0);
  const [draft, setDraft] = useState<Draft>({
    totals: {},
    custom: {},
    leftOut: new Set(),
    settings: {},
  });
  const [pickedClass, setPickedClass] = useState("");
  const [dirty, setDirty] = useState(false);
  useEffect(() => {
    onDirtyChange?.(dirty);
  }, [dirty, onDirtyChange]);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [splitCell, setSplitCell] = useState<string | null>(null);
  const [settingsFor, setSettingsFor] = useState<string | null>(null);
  // The guide can be closed; that is remembered on this browser. "How to fill this in" opens it again.
  const [guideOpen, setGuideOpen] = useState(() => {
    try {
      return window.localStorage.getItem(GUIDE_KEY) !== "closed";
    } catch {
      return true;
    }
  });
  const showGuide = (open: boolean) => {
    setGuideOpen(open);
    try {
      window.localStorage.setItem(GUIDE_KEY, open ? "open" : "closed");
    } catch {
      /* storage blocked: only this visit */
    }
  };

  const load = useCallback(() => {
    let active = true;
    api
      .get<GridAllocation[]>(`${apiPath(tenantId)}/requirements/grid`, {
        params: { institutionId, academicSessionId },
      })
      .then(({ data }) => {
        if (!active) return;
        const list = Array.isArray(data) ? data : [];
        setRows(list);
        setDraft(draftFrom(list));
        setDirty(false);
        setLoadError("");
      })
      .catch((cause: unknown) => active && setLoadError(getApiErrorMessage(cause)));
    return () => {
      active = false;
    };
  }, [tenantId, institutionId, academicSessionId]);
  useEffect(() => load(), [load, retry]);

  // Classes in school order; elective groups (no class) last.
  const classes = useMemo(() => {
    const seen = new Map<string, string>();
    for (const row of rows ?? [])
      if (!seen.has(classKeyOf(row)))
        seen.set(classKeyOf(row), row.class_name ?? "Elective groups");
    return [...seen.entries()].map(([value, label]) => ({ value, label }));
  }, [rows]);
  const classKey = classes.some((c) => c.value === pickedClass)
    ? pickedClass
    : (classes[0]?.value ?? "");
  const inClass = (rows ?? []).filter((row) => classKeyOf(row) === classKey);
  const sections = [...new Map(inClass.map((row) => [rowKeyOf(row), row.section_name])).entries()];
  const weekOf = (rowKey: string) =>
    inClass.find((row) => rowKeyOf(row) === rowKey)?.periods_in_week ?? null;
  const subjects = [
    ...new Map(inClass.map((row) => [row.subject_id, row.subject_name])).entries(),
  ].sort((a, b) => a[1].localeCompare(b[1]));
  const teachersOf = (cell: string) => (rows ?? []).filter((row) => cellKeyOf(row) === cell);

  /** Each teacher's periods in a cell, or null when the cell has no total yet. */
  const periodsIn = (cell: string): Record<string, number> | null => {
    const total = parseTotal(draft.totals[cell]);
    if (total == null) return null;
    const ids = teachersOf(cell).map((row) => row.subject_allocation_id);
    return draft.custom[cell] ?? evenSplit(total, ids, draft.leftOut);
  };

  // Every cell of every class: which still need periods, which are typed wrong.
  const allCells = [...new Set((rows ?? []).map(cellKeyOf))];
  const missing = allCells.filter(
    (cell) => draft.totals[cell] == null || draft.totals[cell].trim() === "",
  );
  const invalid = allCells.filter((cell) => totalProblem(draft.totals[cell]));
  const ready = allCells.filter((cell) => parseTotal(draft.totals[cell]) != null);
  // Sections (in any class) whose subjects need more periods than their week has: the generator could never fit them.
  const overfull = [...new Map((rows ?? []).map((row) => [rowKeyOf(row), row])).values()].filter(
    (row) => {
      if (row.periods_in_week == null) return false;
      const used = [
        ...new Set((rows ?? []).filter((r) => rowKeyOf(r) === rowKeyOf(row)).map(cellKeyOf)),
      ].reduce((sum, cell) => sum + (parseTotal(draft.totals[cell]) ?? 0), 0);
      return used > row.periods_in_week;
    },
  );

  const setTotal = (cell: string, value: string) => {
    setDraft((d) => {
      const custom = { ...d.custom };
      delete custom[cell]; // a new total is shared evenly again
      return { ...d, totals: { ...d.totals, [cell]: value }, custom };
    });
    setDirty(true);
    setMessage(null);
  };

  const copyFirstSection = () => {
    const [first, ...others] = sections;
    if (!first) return;
    setDraft((d) => {
      const totals = { ...d.totals };
      const custom = { ...d.custom };
      for (const [subjectId] of subjects) {
        const value = d.totals[`${first[0]}|${subjectId}`];
        if (value == null || value.trim() === "") continue;
        for (const [rowKey] of others) {
          const cell = `${rowKey}|${subjectId}`;
          if (!inClass.some((row) => cellKeyOf(row) === cell)) continue;
          totals[cell] = value;
          delete custom[cell];
        }
      }
      return { ...d, totals, custom };
    });
    setDirty(true);
  };

  const save = async () => {
    const items = (rows ?? []).flatMap((row) => {
      const split = periodsIn(cellKeyOf(row));
      if (!split) return [];
      const s = draft.settings[settingsKeyOf(row)] ?? DEFAULT_SETTINGS;
      return [
        {
          subjectAllocationId: row.subject_allocation_id,
          periodsPerWeek: split[row.subject_allocation_id] ?? 0,
          maxPerDay: s.maxPerDay.trim() ? Number(s.maxPerDay) : null,
          needsDoublePeriod: s.double,
          preferredPartOfDay: s.preferred,
          requiredRoomKind: s.roomKind || null,
        },
      ];
    });
    setSaving(true);
    setMessage(null);
    try {
      await api.put(`${apiPath(tenantId)}/requirements/bulk`, {
        institutionId,
        academicSessionId,
        items,
      });
      setMessage({
        tone: "success",
        text: `Saved weekly periods for ${plural(ready.length, "subject")} (${plural(items.length, "teacher")}).`,
      });
      load();
      onSaved?.();
    } catch (cause: unknown) {
      setMessage({ tone: "danger", text: `Nothing was saved. ${getApiErrorMessage(cause)}` });
    } finally {
      setSaving(false);
    }
  };

  if (loadError)
    return (
      <ErrorState
        title="Could not load the weekly periods"
        message={loadError}
        action={
          <Button variant="secondary" onClick={() => setRetry((n) => n + 1)}>
            Try again
          </Button>
        }
      />
    );

  const loading = rows == null;
  if (!loading && rows.length === 0)
    return (
      <Panel title="1. Weekly periods">
        <EmptyState
          title="No subject teachers yet"
          description="Give each subject a teacher in Subject allocations first. Every subject in every section then shows here."
          icon="book"
        />
      </Panel>
    );

  const firstSection = sections[0]?.[1];

  return (
    <Panel
      title="1. Weekly periods"
      description="Type how many periods a week each subject gets. After you save, the timetable can be made, with no teacher, class or room booked twice."
      action={
        <Button
          type="button"
          busy={saving}
          disabled={
            loading || saving || invalid.length > 0 || overfull.length > 0 || ready.length === 0
          }
          onClick={() => void save()}
        >
          {saving ? `Saving ${plural(ready.length, "subject")}…` : "Save all"}
        </Button>
      }
    >
      <div className="app-stack">
        {message && <Notice tone={message.tone}>{message.text}</Notice>}
        {guideOpen && (
          <div className="wp__guide-box">
            <Notice tone="info">
              <strong>How to fill this in</strong>
              <ol className="wp__guide">
                <li>Choose a class.</li>
                <li>
                  In each box, type how many periods a week that subject gets in that section. For
                  example, 6 under Maths for section A.
                </li>
                <li>
                  The last column shows the periods used and how many are left in the week. Stop
                  when it says 0 left, or leave a few free.
                </li>
                <li>
                  Same for every section? Fill {firstSection ?? "the first section"}, then press{" "}
                  <em>Copy {firstSection ?? "it"} to all sections</em>.
                </li>
                <li>
                  A subject with two or three teachers shares its periods between them (the names
                  under the box). Click the names to change the share or leave a teacher out.
                </li>
                <li>
                  Press <em>Save all</em> before you move on.
                </li>
              </ol>
            </Notice>
            <button
              type="button"
              className="app-icon-button wp__guide-close"
              aria-label="Close the guide"
              onClick={() => showGuide(false)}
            >
              <Icon name="x" size={16} />
            </button>
          </div>
        )}
        <div className="wp__toolbar">
          {classes.length > 1 && (
            <SelectField
              id="wp-class"
              label="Class"
              value={classKey}
              onChange={(e) => setPickedClass(e.target.value)}
              options={classes}
            />
          )}
          {sections.length > 1 && (
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={copyFirstSection}
              disabled={loading || saving}
            >
              Copy {firstSection} to all sections
            </Button>
          )}
          {!guideOpen && (
            <button type="button" className="wp__help" onClick={() => showGuide(true)}>
              How to fill this in
            </button>
          )}
          <p className="wp__status" aria-live="polite">
            {loading
              ? "Loading…"
              : missing.length === 0
                ? "Every subject has weekly periods."
                : `${plural(missing.length, "subject")} still ${missing.length === 1 ? "needs" : "need"} weekly periods.`}
            {dirty && !loading ? " Unsaved changes." : ""}
          </p>
        </div>

        <DataTable
          headers={[
            classKey === NO_CLASS ? "Group" : "Section",
            ...subjects.map(([, name]) => name),
            "Periods used",
          ]}
          ariaLabel="Weekly periods for each subject"
          loading={loading}
          pagination={false}
          mobileCards={false}
          tableClassName="wp__table"
        >
          <tr data-no-mobile-card className="wp__settings-row">
            <td>How taught</td>
            {subjects.map(([subjectId, name]) => {
              const key = `${classKey}|${subjectId}`;
              const s = draft.settings[key] ?? DEFAULT_SETTINGS;
              return (
                <td key={subjectId}>
                  <button
                    type="button"
                    className="wp__settings"
                    onClick={() => setSettingsFor(key)}
                    aria-label={`How ${name} is taught`}
                    title="Max per day, morning or afternoon, room, double periods"
                  >
                    ⚙{" "}
                    {s.preferred === "ANY"
                      ? "Any time"
                      : s.preferred === "MORNING"
                        ? "Morning"
                        : "Afternoon"}
                    {s.double ? " · double" : ""}
                  </button>
                </td>
              );
            })}
            <td />
          </tr>
          {sections.map(([rowKey, sectionName]) => {
            let rowTotal = 0;
            return (
              <tr key={rowKey}>
                <th scope="row">{sectionName}</th>
                {subjects.map(([subjectId, subjectName]) => {
                  const cell = `${rowKey}|${subjectId}`;
                  const teachers = teachersOf(cell);
                  if (teachers.length === 0)
                    return (
                      <td key={subjectId}>
                        <span className="wp__none" title="This section does not learn this subject">
                          —
                        </span>
                      </td>
                    );
                  const split = periodsIn(cell);
                  rowTotal += parseTotal(draft.totals[cell]) ?? 0;
                  const problem = totalProblem(draft.totals[cell]);
                  const empty = !draft.totals[cell]?.trim();
                  return (
                    <td key={subjectId}>
                      <div className="wp__cell" data-empty={empty || undefined}>
                        <input
                          className="wp__input"
                          type="number"
                          inputMode="numeric"
                          min={1}
                          max={MAX_PERIODS}
                          value={draft.totals[cell] ?? ""}
                          placeholder="–"
                          aria-label={`Periods a week of ${subjectName} in ${sectionName}`}
                          aria-invalid={problem ? true : undefined}
                          title={problem || undefined}
                          disabled={saving}
                          onChange={(e) => setTotal(cell, e.target.value)}
                        />
                        {teachers.length > 1 && (
                          <button
                            type="button"
                            className="wp__split"
                            onClick={() => setSplitCell(cell)}
                            disabled={saving || !split}
                            aria-label={`Share ${subjectName} in ${sectionName} between its teachers`}
                          >
                            {split
                              ? teachers
                                  .map(
                                    (t) =>
                                      `${t.teacher_name.split(" ")[0]} ${split[t.subject_allocation_id] === 0 ? "out" : split[t.subject_allocation_id]}`,
                                  )
                                  .join(" · ")
                              : `${teachers.length} teachers`}
                          </button>
                        )}
                      </div>
                    </td>
                  );
                })}
                <td className="wp__total">
                  <WeekUse used={rowTotal} week={weekOf(rowKey)} />
                </td>
              </tr>
            );
          })}
        </DataTable>
        {overfull.length > 0 && (
          <p className="eds-field__error" role="alert">
            {overfull
              .map((row) => `${row.class_name ? `${row.class_name} ` : ""}${row.section_name}`)
              .join(", ")}{" "}
            {overfull.length === 1 ? "has" : "have"} more periods than the week holds. Lower some
            subjects to save.
          </p>
        )}
        {invalid.length > 0 && (
          <p className="eds-field__error" role="alert">
            {plural(invalid.length, "cell")} {invalid.length === 1 ? "has" : "have"} a number that
            is not 1 to {MAX_PERIODS}. Fix {invalid.length === 1 ? "it" : "them"} to save.
          </p>
        )}
      </div>

      {splitCell && (
        <SplitModal
          title={(() => {
            const t = teachersOf(splitCell)[0];
            return t ? `${t.subject_name} in ${t.section_name}` : "";
          })()}
          teachers={teachersOf(splitCell)}
          split={periodsIn(splitCell) ?? {}}
          onClose={() => setSplitCell(null)}
          onSave={(next) => {
            const ids = teachersOf(splitCell).map((t) => t.subject_allocation_id);
            setDraft((d) => {
              const leftOut = new Set(d.leftOut);
              for (const id of ids) {
                if (next[id] === 0) leftOut.add(id);
                else leftOut.delete(id);
              }
              const sum = ids.reduce((acc, id) => acc + (next[id] ?? 0), 0);
              return {
                ...d,
                leftOut,
                custom: { ...d.custom, [splitCell]: next },
                totals: { ...d.totals, [splitCell]: String(sum) },
              };
            });
            setDirty(true);
            setSplitCell(null);
          }}
        />
      )}
      {settingsFor && (
        <SettingsModal
          subjectName={
            subjects.find(([id]) => settingsFor.endsWith(`|${id}`))?.[1] ?? "this subject"
          }
          className={classes.find((c) => c.value === classKey)?.label ?? ""}
          value={draft.settings[settingsFor] ?? DEFAULT_SETTINGS}
          onClose={() => setSettingsFor(null)}
          onSave={(next) => {
            setDraft((d) => ({ ...d, settings: { ...d.settings, [settingsFor]: next } }));
            setDirty(true);
            setSettingsFor(null);
          }}
        />
      )}
    </Panel>
  );
}

/** "19 of 40 · 21 left" for a section; red when the subjects need more periods than the week has. */
function WeekUse({ used, week }: { used: number; week: number | null }) {
  if (week == null)
    return (
      <span title="Set a bell schedule for this class to see how many periods its week has">
        {used || "–"}
      </span>
    );
  const left = week - used;
  return (
    <span className="wp__use" data-over={left < 0 || undefined}>
      <strong>
        {used}/{week} used
      </strong>
      <span>{left < 0 ? `${-left} too many` : `${left} left`}</span>
    </span>
  );
}

/** Share one subject's periods between its teachers, or leave a teacher out (0 periods). */
function SplitModal({
  title,
  teachers,
  split,
  onClose,
  onSave,
}: {
  title: string;
  teachers: GridAllocation[];
  split: Record<string, number>;
  onClose: () => void;
  onSave: (next: Record<string, number>) => void;
}) {
  const [values, setValues] = useState<Record<string, string>>(() =>
    Object.fromEntries(
      teachers.map((t) => [t.subject_allocation_id, String(split[t.subject_allocation_id] ?? 0)]),
    ),
  );
  const numbers = Object.fromEntries(Object.entries(values).map(([id, v]) => [id, Number(v)]));
  const bad = Object.values(values).some(
    (v) =>
      v.trim() === "" || !Number.isInteger(Number(v)) || Number(v) < 0 || Number(v) > MAX_PERIODS,
  );
  const sum = Object.values(numbers).reduce((a, b) => a + (Number.isFinite(b) ? b : 0), 0);
  const problem = bad
    ? `Each teacher needs a whole number from 0 to ${MAX_PERIODS}.`
    : sum === 0
      ? "At least one teacher must teach. Give someone 1 period or more."
      : sum > MAX_PERIODS
        ? `That is ${sum} periods a week; the most is ${MAX_PERIODS}.`
        : "";
  return (
    <Modal
      isOpen
      onClose={onClose}
      title="Share between teachers"
      description={`${title}. A teacher with 0 is left out of the timetable but keeps the subject.`}
      size="sm"
      footer={
        <div className="app-inline-actions">
          <Button type="button" variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="button" disabled={Boolean(problem)} onClick={() => onSave(numbers)}>
            Use {sum} {sum === 1 ? "period" : "periods"} a week
          </Button>
        </div>
      }
    >
      <div className="app-stack">
        {teachers.map((t) => {
          const id = t.subject_allocation_id;
          const out = values[id] === "0";
          return (
            <div key={id} className="wp__split-row" data-out={out || undefined}>
              <TextField
                id={`wp-split-${id}`}
                label={t.teacher_name}
                type="number"
                min={0}
                max={MAX_PERIODS}
                value={values[id]}
                onChange={(e) => setValues((v) => ({ ...v, [id]: e.target.value }))}
              />
              <Button
                type="button"
                size="sm"
                variant="secondary"
                onClick={() => setValues((v) => ({ ...v, [id]: out ? "1" : "0" }))}
              >
                {out ? "Include again" : "Leave out"}
              </Button>
            </div>
          );
        })}
        {problem && (
          <p className="eds-field__error" role="alert">
            {problem}
          </p>
        )}
      </div>
    </Modal>
  );
}

/** How one subject is taught in the whole class. */
function SettingsModal({
  subjectName,
  className,
  value,
  onClose,
  onSave,
}: {
  subjectName: string;
  className: string;
  value: SubjectSettings;
  onClose: () => void;
  onSave: (next: SubjectSettings) => void;
}) {
  const [s, setS] = useState<SubjectSettings>(value);
  const maxProblem =
    s.maxPerDay.trim() &&
    (!Number.isInteger(Number(s.maxPerDay)) || Number(s.maxPerDay) < 1 || Number(s.maxPerDay) > 20)
      ? "Use a whole number from 1 to 20, or leave it empty for no limit."
      : "";
  return (
    <Modal
      isOpen
      onClose={onClose}
      title={`How ${subjectName} is taught`}
      description={`Applies to every section of ${className || "this class"}.`}
      size="sm"
      footer={
        <div className="app-inline-actions">
          <Button type="button" variant="secondary" onClick={onClose}>
            Cancel
          </Button>
          <Button type="button" disabled={Boolean(maxProblem)} onClick={() => onSave(s)}>
            Apply
          </Button>
        </div>
      }
    >
      <div className="app-stack">
        <TextField
          id="wp-max-day"
          label="Most periods in one day (optional)"
          type="number"
          min={1}
          max={20}
          value={s.maxPerDay}
          error={maxProblem || undefined}
          onChange={(e) => setS({ ...s, maxPerDay: e.target.value })}
        />
        <SelectField
          id="wp-preferred"
          label="Best time"
          value={s.preferred}
          onChange={(e) =>
            setS({ ...s, preferred: e.target.value as SubjectSettings["preferred"] })
          }
          options={[
            { value: "ANY", label: "Any time" },
            { value: "MORNING", label: "Morning" },
            { value: "AFTERNOON", label: "Afternoon" },
          ]}
        />
        <SelectField
          id="wp-room"
          label="Room it needs"
          value={s.roomKind}
          onChange={(e) => setS({ ...s, roomKind: e.target.value })}
          options={[
            { value: "", label: "Its own classroom" },
            { value: "LAB", label: "Lab" },
            { value: "GROUND", label: "Ground" },
            { value: "HALL", label: "Hall" },
            { value: "OTHER", label: "Other" },
          ]}
        />
        <CheckboxField
          id="wp-double"
          label="Keep periods together as double periods where possible"
          checked={s.double}
          onChange={(e) => setS({ ...s, double: e.target.checked })}
        />
      </div>
    </Modal>
  );
}
