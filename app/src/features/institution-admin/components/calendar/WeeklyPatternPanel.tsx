import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { Button, Notice, Panel, SelectField, toast } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { institutionService, type WeeklyOffRuleItem } from "../../api/institutionService";
import {
  DEFAULT_HALF_DAY_PERIODS,
  PATTERN_LABEL,
  WEEKDAY_NAMES,
  choiceForWeekday,
  halfPeriodsFor,
  planPattern,
  type PatternChoice,
} from "./calendarLogic";
import { TextField } from "../../../../design-system/components";
import "./SchoolCalendar.css";

type Props = {
  tenantId: string;
  institutionId: string;
  rules: WeeklyOffRuleItem[];
  /** The date new rules start from (the start of the academic year, or today). */
  effectiveFrom: string;
  canEdit: boolean;
  onSaved: () => Promise<void> | void;
};

const choicesFor = (weekday: number): PatternChoice[] =>
  weekday === 6 ? ["WORKING", "HALF_DAY", "OFF", "ODD_OFF", "EVEN_OFF"] : ["WORKING", "HALF_DAY", "OFF"];

/**
 * WHAT: the week at a glance. One line per weekday: a full working day, a half day, or off.
 * HOW: pick a choice per day, press Save. Only the days you changed are written, one rule per day.
 * Saturday also offers alternate weeks off (1st, 3rd, 5th or 2nd and 4th).
 */
export function WeeklyPatternPanel({ tenantId, institutionId, rules, effectiveFrom, canEdit, onSaved }: Props) {
  const saved = useMemo(
    () => Object.fromEntries([1, 2, 3, 4, 5, 6, 7].map((day) => [day, choiceForWeekday(rules, day)])) as Record<number, PatternChoice>,
    [rules],
  );
  const savedHalf = useMemo(
    () => Object.fromEntries([1, 2, 3, 4, 5, 6, 7].map((day) => [day, halfPeriodsFor(rules, day) ?? DEFAULT_HALF_DAY_PERIODS])) as Record<number, number>,
    [rules],
  );
  const [wanted, setWanted] = useState<Record<number, PatternChoice>>(saved);
  const [wantedHalf, setWantedHalf] = useState<Record<number, number>>(savedHalf);
  const [busy, setBusy] = useState(false);
  useEffect(() => setWanted(saved), [saved]);
  useEffect(() => setWantedHalf(savedHalf), [savedHalf]);
  const halfProblem = (weekday: number) => {
    const n = wantedHalf[weekday];
    return wanted[weekday] === "HALF_DAY" && (!Number.isInteger(n) || n < 1 || n > 20) ? "Use a whole number from 1 to 20." : "";
  };
  const anyProblem = [1, 2, 3, 4, 5, 6, 7].some((day) => halfProblem(day));

  const changes = planPattern(wanted, rules, institutionId, effectiveFrom, wantedHalf).filter(
    (change): change is Exclude<typeof change, { action: "none" }> => change.action !== "none",
  );

  const save = async () => {
    setBusy(true);
    let failed = "";
    try {
      for (const change of changes) {
        try {
          for (const id of change.deleteIds) {
            await institutionService.deleteWeeklyOff(tenantId, id);
          }
          if (change.action === "save") await institutionService.addWeeklyOff(tenantId, change.rule);
        } catch (cause: unknown) {
          failed = `${WEEKDAY_NAMES[change.weekday - 1]}: ${getApiErrorMessage(cause)}`;
          break;
        }
      }
      await onSaved();
      if (failed) toast.error("Some changes were not saved", failed);
      else toast.success("Weekly pattern saved");
    } finally {
      setBusy(false);
    }
  };

  return (
    <Panel
      title="Your week"
      description="Which days are worked, which are a half day, and which are off. Holidays are added separately."
    >
      {/* Saved rules that now rule out timetable periods: they are kept, so say where to fix them. */}
      {rules.filter((rule) => (rule.periodsAffected ?? 0) > 0).map((rule) => (
        <Notice key={rule.weeklyOffRuleId} tone="warning">
          {rule.periodsAffected === 1 ? "1 timetable period falls" : `${rule.periodsAffected} timetable periods fall`}{" "}
          {rule.dayType === "HALF_DAY"
            ? `on ${WEEKDAY_NAMES[rule.dayOfWeek - 1]} after period ${rule.halfDayPeriods}`
            : `on ${WEEKDAY_NAMES[rule.dayOfWeek - 1]}, which is now off`}
          . They are kept. <Link to="/academic/timetable">Move or remove them in the timetable</Link>.
        </Notice>
      ))}
      <div className="cal-week">
        {WEEKDAY_NAMES.map((name, index) => {
          const weekday = index + 1;
          return (
            <div className="cal-week__day" key={name}>
              <SelectField
                id={`cal-week-${weekday}`}
                label={name}
                value={wanted[weekday] ?? "WORKING"}
                disabled={!canEdit || busy}
                onChange={(e) => setWanted((current) => ({ ...current, [weekday]: e.target.value as PatternChoice }))}
                options={choicesFor(weekday).map((choice) => ({ value: choice, label: PATTERN_LABEL[choice] }))}
              />
              {wanted[weekday] === "HALF_DAY" && (
                <TextField
                  id={`cal-week-periods-${weekday}`}
                  label="Periods that day"
                  type="number"
                  min={1}
                  max={20}
                  value={String(wantedHalf[weekday] ?? DEFAULT_HALF_DAY_PERIODS)}
                  disabled={!canEdit || busy}
                  onChange={(e) => setWantedHalf((current) => ({ ...current, [weekday]: Number(e.target.value) }))}
                  hint="The timetable keeps only the first periods of your bell schedule."
                  error={halfProblem(weekday) || undefined}
                />
              )}
            </div>
          );
        })}
      </div>
      {canEdit && (
        <div className="cal-week__actions">
          <Button type="button" busy={busy} disabled={changes.length === 0 || anyProblem} onClick={() => void save()}>
            {changes.length === 0 ? "No changes" : `Save ${changes.length} ${changes.length === 1 ? "change" : "changes"}`}
          </Button>
          {changes.length > 0 && (
            <Button type="button" variant="secondary" disabled={busy} onClick={() => { setWanted(saved); setWantedHalf(savedHalf); }}>
              Undo
            </Button>
          )}
        </div>
      )}
    </Panel>
  );
}
