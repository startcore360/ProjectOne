import { useCallback, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useAppSelector } from "../../../../store/hooks";
import { useConfirm, useInstitutions } from "../../../../hooks";
import {
  Button,
  EmptyState,
  ErrorState,
  PageHeader,
  Panel,
  SkeletonCard,
  toast,
} from "../../../../design-system/components";
import { Icon } from "../../../../components/ui/Icon";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  institutionService,
  type AcademicSessionItem,
  type CalendarFeedItem,
  type WeeklyOffRuleItem,
} from "../../api/institutionService";
import { useActiveInstitutionId } from "../../hooks/useActiveInstitutionId";
import { InstitutionPicker } from "../InstitutionPicker";
import { CopyHolidaysDrawer } from "./CopyHolidaysDrawer";
import { EventDrawer, type EventDraft } from "./EventDrawer";
import { HolidaysDrawer } from "./HolidaysDrawer";
import {
  MONTH_NAMES,
  dayKind,
  isoOf,
  halfPeriodsFor,
  isoWeekday,
  itemsOnDay,
  monthGrid,
  monthRange,
  planCopyLastYear,
  type HolidayPlanItem,
} from "./calendarLogic";
import "./SchoolCalendar.css";
import { formatDay } from "../../../../utils/dateUtils";

const KIND_LABEL: Record<CalendarFeedItem["kind"], string> = {
  HOLIDAY: "Holiday",
  EVENT: "Event",
  TERM: "Term",
  EXAM: "Exam",
  TASK: "Due",
};
const WEEKDAY_HEADS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];
const long = (dayIso: string) =>
  new Date(`${dayIso}T00:00:00`).toLocaleDateString(undefined, { weekday: "long", day: "numeric", month: "long", year: "numeric" });

/** The session an event on this date belongs to: the one that contains it, else the active one, else the newest. */
function sessionFor(sessions: AcademicSessionItem[], dayIso: string): AcademicSessionItem | undefined {
  return (
    sessions.find((s) => s.startDate <= dayIso && s.endDate >= dayIso) ??
    sessions.find((s) => s.status === "ACTIVE") ??
    [...sessions].sort((a, b) => b.startDate.localeCompare(a.startDate))[0]
  );
}

/**
 * WHAT: the school calendar as one month view. Holidays and events you add, exams, and assignment due dates all show
 * on it, together with the weekly pattern (half days and days off).
 * HOW: the school and academic year are chosen for you. Click a day to see what is on it and to add something.
 * Exams and assignments are read from their own screens, so nothing is entered twice; only holidays and events
 * can be added, changed or deleted here.
 */
export default function SchoolCalendar() {
  // Weekly pattern and academic years are their own tabs at the top of the page.
  const [, setSearchParams] = useSearchParams();
  const openTab = (id: string) => setSearchParams({ tab: id }, { replace: true });
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const roleInstitutionId = useActiveInstitutionId();
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId);
  const schools = useMemo(() => institutions.filter((item) => item.institutionType === "SCHOOL"), [institutions]);
  const [picked, setPicked] = useState("");
  const institutionId = picked || roleInstitutionId || (schools.length === 1 ? schools[0].institutionId : "");

  const today = isoOf(new Date());
  const [view, setView] = useState(() => ({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) }));
  const [selected, setSelected] = useState(today);

  const [sessions, setSessions] = useState<AcademicSessionItem[]>([]);
  const [items, setItems] = useState<CalendarFeedItem[]>([]);
  const [rules, setRules] = useState<WeeklyOffRuleItem[]>([]);
  // Everyone may look; the server says who may change things.
  const [access, setAccess] = useState({ events: false, week: false });
  const canEdit = access.events;
  /** False when the academic years could not be read; then the page must not say that there are none (CT-13). */
  const [yearsKnown, setYearsKnown] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const [eventDraft, setEventDraft] = useState<EventDraft | null>(null);
  const [holidaysOpen, setHolidaysOpen] = useState(false);
  const [copy, setCopy] = useState<{ plan: HolidayPlanItem[] } | null>(null);
  const [busy, setBusy] = useState(false);
  const { confirm, dialog } = useConfirm();

  const grid = useMemo(() => monthGrid(view.year, view.month), [view]);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    try {
      const range = monthRange(view.year, view.month);
      const [feed, years] = await Promise.all([
        institutionService.getCalendarFeed(tenantId, institutionId, range.from, range.to),
        // Asked for this school: a teacher may read its years, but not the list of the whole tenant.
        institutionService.listAcademicSessions(tenantId, institutionId).catch(() => null),
      ]);
      setItems(feed.items);
      setRules(feed.weeklyOff);
      setAccess({ events: feed.canEditEvents, week: feed.canEditWeek });
      setYearsKnown(years !== null);
      setSessions((years ?? []).filter((s) => !s.institutionId || s.institutionId === institutionId));
    } catch (cause: unknown) {
      setError(getApiErrorMessage(cause) || "Could not load the calendar.");
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId, view]);

  useEffect(() => {
    void load();
  }, [load]);

  const move = (delta: number) =>
    setView((current) => {
      const total = current.year * 12 + (current.month - 1) + delta;
      return { year: Math.floor(total / 12), month: (total % 12) + 1 };
    });
  const goToday = () => {
    setView({ year: Number(today.slice(0, 4)), month: Number(today.slice(5, 7)) });
    setSelected(today);
  };

  const dayItems = itemsOnDay(items, selected);
  const needsYear = !loading && yearsKnown && sessions.length === 0;

  const startAdd = (dayIso: string, eventType: EventDraft["eventType"] = "LOCAL_EVENT") =>
    setEventDraft({ eventType, title: "", startDate: dayIso, endDate: "" });

  const payloadFor = (draft: { eventType: EventDraft["eventType"]; title: string; startDate: string; endDate: string }) => {
    const session = sessionFor(sessions, draft.startDate);
    if (!session) throw new Error("Create the academic year first, then add holidays and events.");
    return {
      institutionId,
      academicSessionId: session.academicSessionId,
      eventType: draft.eventType,
      title: draft.title,
      startDate: draft.startDate,
      endDate: draft.endDate || draft.startDate,
    };
  };

  const saveEvent = async (draft: EventDraft) => {
    setBusy(true);
    try {
      const payload = payloadFor(draft);
      if (draft.eventId) await institutionService.updateCalendarEvent(tenantId, draft.eventId, payload);
      else await institutionService.addCalendarEvent(tenantId, payload);
      setEventDraft(null);
      toast.success(draft.eventId ? "Entry changed" : "Added to the calendar");
      await load();
    } catch (cause: unknown) {
      toast.error("Could not save", getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  const removeEvent = async (draft: EventDraft) => {
    if (!draft.eventId) return;
    const ok = await confirm({ title: `Delete “${draft.title}”?`, message: "It disappears from the calendar. This cannot be undone.", confirmLabel: "Delete" });
    if (!ok) return;
    setBusy(true);
    try {
      await institutionService.deleteCalendarEvent(tenantId, draft.eventId);
      setEventDraft(null);
      toast.success("Deleted");
      await load();
    } catch (cause: unknown) {
      toast.error("Could not delete", getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  const createHolidays = async (list: HolidayPlanItem[], close: () => void) => {
    setBusy(true);
    const failed: string[] = [];
    let made = 0;
    try {
      for (const item of list) {
        try {
          await institutionService.addCalendarEvent(
            tenantId,
            payloadFor({ eventType: "LOCAL_HOLIDAY", title: item.name, startDate: item.startDate, endDate: item.endDate }),
          );
          made += 1;
        } catch (cause: unknown) {
          failed.push(`${item.name}: ${getApiErrorMessage(cause) || (cause as Error).message}`);
        }
      }
      close();
      await load();
      if (failed.length) toast.error(`Added ${made}, could not add ${failed.length}`, failed.slice(0, 3).join(" · "));
      else toast.success(`Added ${made} ${made === 1 ? "holiday" : "holidays"}`);
    } finally {
      setBusy(false);
    }
  };

  const openCopy = async () => {
    setBusy(true);
    try {
      const last = await institutionService.getCalendarFeed(tenantId, institutionId, `${view.year - 1}-01-01`, `${view.year - 1}-12-31`);
      const thisYear = await institutionService.getCalendarFeed(tenantId, institutionId, `${view.year}-01-01`, `${view.year}-12-31`);
      const holidays = last.items.filter((item) => item.kind === "HOLIDAY" && item.editable);
      setCopy({ plan: planCopyLastYear(holidays, thisYear.items) });
    } catch (cause: unknown) {
      toast.error("Could not read last year's holidays", getApiErrorMessage(cause));
    } finally {
      setBusy(false);
    }
  };

  const editItem = (item: CalendarFeedItem) =>
    setEventDraft({
      eventId: item.sourceId,
      eventType: item.eventType === "LOCAL_HOLIDAY" ? "LOCAL_HOLIDAY" : "LOCAL_EVENT",
      title: item.title,
      startDate: item.startDate,
      endDate: item.endDate === item.startDate ? "" : item.endDate,
    });

  const noSchool = !institutionsLoading && schools.length === 0 && !institutionId;

  return (
    <div className="app-page cal">
      <PageHeader
        title="School calendar"
        description="Holidays, events, exams and assignment due dates in one place. Click a day to see what is on it."
      />
      {schools.length > 1 && (
        <InstitutionPicker id="cal-institution" institutions={schools} kinds={["SCHOOL"]} value={institutionId} onChange={setPicked} label="School" />
      )}

      {noSchool ? (
        <EmptyState title="No school found" description="The calendar needs a school. Ask your administrator to add one." />
      ) : !institutionId || (loading && items.length === 0 && sessions.length === 0) ? (
        <SkeletonCard />
      ) : error ? (
        <ErrorState title="The calendar could not be loaded" message={error} action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />
      ) : (
        <>
          {needsYear && canEdit && (
            <Panel title="Create your academic year first" description="Holidays and events belong to an academic year, for example 2026-27.">
              <div className="cal-note">
                <Button type="button" size="sm" onClick={() => openTab("years")}>
                  Create the academic year
                </Button>
              </div>
            </Panel>
          )}

          <Panel title={`${MONTH_NAMES[view.month - 1]} ${view.year}`}>
            <div className="cal-bar">
              <div className="cal-bar__nav">
                <Button type="button" variant="secondary" size="sm" aria-label="Previous month" onClick={() => move(-1)}>
                  <Icon name="chevron-left" size={16} />
                </Button>
                <Button type="button" variant="secondary" size="sm" onClick={goToday}>
                  Today
                </Button>
                <Button type="button" variant="secondary" size="sm" aria-label="Next month" onClick={() => move(1)}>
                  <Icon name="chevron-right" size={16} />
                </Button>
              </div>
              {canEdit && (
                <div className="cal-bar__actions">
                  <Button type="button" size="sm" onClick={() => startAdd(selected)} disabled={needsYear}>
                    Add event
                  </Button>
                  <Button type="button" size="sm" variant="secondary" onClick={() => setHolidaysOpen(true)} disabled={needsYear}>
                    Add holidays
                  </Button>
                  <Button type="button" size="sm" variant="secondary" onClick={() => void openCopy()} busy={busy} disabled={needsYear}>
                    Copy last year
                  </Button>
                </div>
              )}
            </div>

            <div className="cal-grid" role="grid" aria-label={`${MONTH_NAMES[view.month - 1]} ${view.year}`} aria-busy={loading}>
              <div className="cal-grid__head" role="row">
                {WEEKDAY_HEADS.map((name) => (
                  <span key={name} role="columnheader">
                    {name}
                  </span>
                ))}
              </div>
              <div className="cal-grid__body">
                {grid.map((cell) => {
                  const here = itemsOnDay(items, cell.iso);
                  const kind = dayKind(rules, cell.iso);
                  return (
                    <button
                      key={cell.iso}
                      type="button"
                      role="gridcell"
                      className="cal-day"
                      data-out={!cell.inMonth || undefined}
                      data-today={cell.iso === today || undefined}
                      data-selected={cell.iso === selected || undefined}
                      data-kind={kind}
                      aria-selected={cell.iso === selected}
                      aria-label={`${long(cell.iso)}${kind === "OFF" ? ", day off" : kind === "HALF_DAY" ? ", half day" : ""}${here.length ? `, ${here.length} ${here.length === 1 ? "item" : "items"}` : ""}`}
                      onClick={() => setSelected(cell.iso)}
                    >
                      <span className="cal-day__num">{cell.day}</span>
                      {kind !== "WORKING" && cell.inMonth && <span className="cal-day__kind">{kind === "OFF" ? "Off" : "Half day"}</span>}
                      <span className="cal-day__items">
                        {here.slice(0, 3).map((item) => (
                          <span key={`${item.kind}-${item.sourceId}`} className="cal-chip" data-kind={item.kind}>
                            {item.title}
                          </span>
                        ))}
                        {here.length > 3 && <span className="cal-more">+{here.length - 3} more</span>}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
            <ul className="cal-legend" aria-label="Colour key">
              {(["HOLIDAY", "EVENT", "EXAM", "TASK"] as const).map((kind) => (
                <li key={kind}>
                  <span className="cal-chip" data-kind={kind} aria-hidden="true" />
                  {kind === "TASK" ? "Assignment due" : KIND_LABEL[kind]}
                </li>
              ))}
            </ul>
          </Panel>

          {/* Phones show only coloured bars in the grid, so every item of the month is listed here by name. */}
          <section className="cal-monthlist" aria-label="This month">
            <h3>This month</h3>
            {items.length === 0 ? (
              <p>Nothing is planned this month.</p>
            ) : (
              <ul>
                {items.map((item) => {
                  const monthStart = `${view.year}-${String(view.month).padStart(2, "0")}-01`;
                  const day = item.startDate < monthStart ? monthStart : item.startDate;
                  return (
                    <li key={`${item.kind}-${item.sourceId}`}>
                      <button type="button" onClick={() => setSelected(day)}>
                        <span className="cal-chip" data-kind={item.kind}>{KIND_LABEL[item.kind]}</span>
                        <strong>{item.title}</strong>
                        <small>{item.startDate === item.endDate ? formatDay(item.startDate) : `${formatDay(item.startDate)} to ${formatDay(item.endDate)}`}</small>
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>

          <Panel
            title={long(selected)}
            description={
              dayKind(rules, selected) === "OFF"
                ? "A day off in your weekly pattern."
                : dayKind(rules, selected) === "HALF_DAY"
                  ? `A half day in your weekly pattern${halfPeriodsFor(rules, isoWeekday(selected)) ? `: the first ${halfPeriodsFor(rules, isoWeekday(selected))} periods run` : ""}.`
                  : undefined
            }
          >
            {dayItems.length === 0 ? (
              <div className="cal-note">
                <p>Nothing is planned for this day.</p>
                {canEdit && !needsYear && (
                  <Button type="button" size="sm" onClick={() => startAdd(selected)}>
                    Add something on this day
                  </Button>
                )}
              </div>
            ) : (
              <ul className="cal-list">
                {dayItems.map((item) => (
                  <li key={`${item.kind}-${item.sourceId}`}>
                    <span className="cal-chip" data-kind={item.kind}>
                      {KIND_LABEL[item.kind]}
                    </span>
                    <div>
                      <strong>{item.title}</strong>
                      <small>
                        {item.startDate === item.endDate ? formatDay(item.startDate) : `${formatDay(item.startDate)} to ${formatDay(item.endDate)}`}
                        {item.detail ? ` · ${item.detail}` : ""}
                      </small>
                    </div>
                    {canEdit && item.editable && (
                      <Button type="button" size="sm" variant="secondary" onClick={() => editItem(item)}>
                        Change
                      </Button>
                    )}
                  </li>
                ))}
              </ul>
            )}
          </Panel>

        </>
      )}

      {eventDraft && (
        <EventDrawer
          key={eventDraft.eventId ?? "new"}
          initial={eventDraft}
          busy={busy}
          onClose={() => setEventDraft(null)}
          onSave={(draft) => void saveEvent(draft)}
          onDelete={eventDraft.eventId ? () => void removeEvent(eventDraft) : undefined}
        />
      )}
      {holidaysOpen && (
        <HolidaysDrawer
          year={view.year}
          existing={items}
          busy={busy}
          onClose={() => setHolidaysOpen(false)}
          onCreate={(list) => void createHolidays(list, () => setHolidaysOpen(false))}
        />
      )}
      {copy && (
        <CopyHolidaysDrawer
          fromYear={view.year - 1}
          toYear={view.year}
          plan={copy.plan}
          busy={busy}
          onClose={() => setCopy(null)}
          onCreate={(list) => void createHolidays(list, () => setCopy(null))}
        />
      )}
      {dialog}
    </div>
  );
}
