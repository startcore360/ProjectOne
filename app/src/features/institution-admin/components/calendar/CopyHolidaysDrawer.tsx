import { Button, Drawer, EmptyState } from "../../../../design-system/components";
import type { HolidayPlanItem } from "./calendarLogic";
import { formatDay } from "../../../../utils/dateUtils";

type Props = {
  fromYear: number;
  toYear: number;
  plan: HolidayPlanItem[];
  busy: boolean;
  onClose: () => void;
  onCreate: (items: HolidayPlanItem[]) => void;
};

/** Preview of last year's holidays moved one year ahead. Only the ones not already added are created. */
export function CopyHolidaysDrawer({ fromYear, toYear, plan, busy, onClose, onCreate }: Props) {
  const fresh = plan.filter((item) => !item.exists);
  return (
    <Drawer
      isOpen
      onClose={onClose}
      title={`Copy holidays from ${fromYear}`}
      description={`The same holidays, moved to ${toYear}. Check the dates: festivals that move each year need changing afterwards.`}
      size="md"
      footer={
        <div className="cal-drawer__footer">
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
            Cancel
          </Button>
          <Button type="button" busy={busy} disabled={fresh.length === 0} onClick={() => onCreate(fresh)}>
            {`Copy ${fresh.length} ${fresh.length === 1 ? "holiday" : "holidays"}`}
          </Button>
        </div>
      }
    >
      {plan.length === 0 ? (
        <EmptyState title={`No holidays in ${fromYear}`} description="There is nothing to copy. Add holidays with the button above instead." />
      ) : (
        <section className="cal-preview" aria-label="Preview">
          <ul>
            {plan.map((item) => (
              <li key={`${item.name}-${item.startDate}`} data-exists={item.exists || undefined}>
                <strong>{item.name}</strong>
                <span>{item.startDate === item.endDate ? formatDay(item.startDate) : `${formatDay(item.startDate)} to ${formatDay(item.endDate)}`}</span>
                {item.exists && <em>already added</em>}
              </li>
            ))}
          </ul>
        </section>
      )}
    </Drawer>
  );
}
