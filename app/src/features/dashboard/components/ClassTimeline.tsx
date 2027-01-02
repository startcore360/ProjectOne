import { Button, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { formatTime } from "../../../utils/dateUtils";
import { JoinClassButton } from "../../academic/components/JoinClassButton";
import type { FeedStatus } from "../hooks/useStudentFeed";
import type { ClassState, TimedClass } from "./studentDay";

const STATE_LABEL: Record<ClassState, string> = { done: "Done", now: "Now", next: "Next up", later: "Later" };

/** Today's classes in time order. Each one says Done, Now, Next up or Later in words, so colour is only a hint. */
export function ClassTimeline({ classes, status, onRetry, emptyText, missingText, tenantId }: {
  classes: TimedClass[]; status: FeedStatus; onRetry: () => void; emptyText: string; missingText: string; tenantId?: string;
}) {
  return (
    <Panel title="Today’s classes" description="From your published timetable">
      <div className="app-panel__body">
        {status === "loading" && (
          <div role="status" aria-busy="true"><span className="sr-only">Loading today’s classes</span><SkeletonText lines={4} /></div>
        )}
        {status === "error" && (
          <ErrorState title="Could not load your classes" message="Check your connection and try again."
            action={<Button size="sm" variant="secondary" onClick={onRetry}>Try again</Button>} />
        )}
        {status === "missing" && <EmptyState title="No timetable yet" description={missingText} icon="calendar" />}
        {status === "ready" && classes.length === 0 && <EmptyState title="No classes today" description={emptyText} icon="sun" />}
        {status === "ready" && classes.length > 0 && (
          <ol className="student-timeline">
            {classes.map((slot, index) => {
              const place = slot.is_online ? "Online" : slot.room_label ? `Room ${slot.room_label.replace(/^room\s+/i, "")}` : null;
              const detail = [
                slot.end_time ? `Until ${formatTime(slot.end_time)}` : null,
                place,
                slot.substituted ? "Another teacher is taking this class" : null,
              ].filter(Boolean).join(" · ");
              return (
                <li key={slot.slot_key ?? `${slot.start_time}-${index}`} className="student-timeline__item" data-state={slot.state}
                  aria-current={slot.state === "now" ? "time" : undefined}>
                  <span className="student-timeline__time">{formatTime(slot.start_time)}</span>
                  <span className="student-timeline__body">
                    <strong>{slot.subject_name ?? "Class"}</strong>
                    {detail && <small>{detail}</small>}
                    {tenantId && slot.is_online && slot.slot_key && slot.state !== "done" && (
                      <span><JoinClassButton tenantId={tenantId} slotId={slot.slot_key} title={`${slot.subject_name ?? "Class"}, today at ${formatTime(slot.start_time)}`} /></span>
                    )}
                  </span>
                  <span className="student-chip">{STATE_LABEL[slot.state]}</span>
                </li>
              );
            })}
          </ol>
        )}
      </div>
    </Panel>
  );
}
