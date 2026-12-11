import { useMemo, useState } from "react";
import { Button, CheckboxField, Drawer, TextAreaField } from "../../../../design-system/components";
import type { CalendarFeedItem } from "../../api/institutionService";
import { STANDARD_HOLIDAYS, planHolidays, type HolidayPlanItem } from "./calendarLogic";
import { formatDay } from "../../../../utils/dateUtils";

type Props = {
  year: number;
  existing: Pick<CalendarFeedItem, "title" | "startDate" | "endDate">[];
  busy: boolean;
  onClose: () => void;
  onCreate: (items: HolidayPlanItem[]) => void;
};

const plural = (n: number, one: string) => `${n} ${one}${n === 1 ? "" : "s"}`;

/**
 * WHAT: add many holidays at once: tick the usual ones, or type your own (one per line).
 * HOW: a preview shows what is new and what already exists; only new ones are created.
 */
export function HolidaysDrawer({ year, existing, busy, onClose, onCreate }: Props) {
  const [ticked, setTicked] = useState<string[]>([]);
  const [custom, setCustom] = useState("");
  const plan = useMemo(() => planHolidays(year, ticked, custom, existing), [year, ticked, custom, existing]);
  const fresh = plan.items.filter((item) => !item.exists);

  return (
    <Drawer
      isOpen
      onClose={onClose}
      title="Add holidays"
      description="Tick the usual holidays, and type any others. Holidays that already exist are skipped."
      size="md"
      footer={
        <div className="cal-drawer__footer">
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
            Cancel
          </Button>
          <Button type="button" busy={busy} disabled={fresh.length === 0 || plan.problems.length > 0} onClick={() => onCreate(fresh)}>
            {`Add ${plural(fresh.length, "holiday")}`}
          </Button>
        </div>
      }
    >
      <div className="cal-form">
        <fieldset className="cal-fieldset" disabled={busy}>
          <legend>Usual holidays in {year}</legend>
          <div className="cal-checks">
            {STANDARD_HOLIDAYS.map((holiday) => (
              <CheckboxField
                key={holiday.id}
                id={`cal-holiday-${holiday.id}`}
                label={`${holiday.name} (${holiday.day}/${holiday.month})`}
                checked={ticked.includes(holiday.id)}
                onChange={(e) => setTicked((current) => (e.target.checked ? [...current, holiday.id] : current.filter((id) => id !== holiday.id)))}
              />
            ))}
          </div>
        </fieldset>
        <TextAreaField
          id="cal-holiday-custom"
          label="Your own holidays (optional)"
          rows={4}
          value={custom}
          disabled={busy}
          onChange={(e) => setCustom(e.target.value)}
          hint="One per line, name then date: Diwali, 2026-11-08. For a break: Summer break, 2027-05-01 to 2027-05-31."
          error={plan.problems.length ? plan.problems.join(" ") : undefined}
        />
        {plan.items.length > 0 && (
          <section className="cal-preview" aria-label="Preview">
            <h3>
              Preview <span>{plural(fresh.length, "new holiday")}</span>
            </h3>
            <ul>
              {plan.items.map((item) => (
                <li key={`${item.name}-${item.startDate}`} data-exists={item.exists || undefined}>
                  <strong>{item.name}</strong>
                  <span>{item.startDate === item.endDate ? formatDay(item.startDate) : `${formatDay(item.startDate)} to ${formatDay(item.endDate)}`}</span>
                  {item.exists && <em>already added</em>}
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </Drawer>
  );
}
