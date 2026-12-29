import {
  Badge,
  Button,
  EmptyState,
  ErrorState,
  Panel,
  SkeletonText,
  type BadgeTone,
} from "../../../design-system/components";
import { formatDay, formatTime } from "../../../utils/dateUtils";

/** One coming paper, as the student and parent exam lists return it. Older timetable papers have no hall ticket fields. */
export type ExamListPaper = {
  item_key?: string | null;
  exam_name?: string | null;
  subject_name?: string | null;
  exam_date?: string | null;
  start_time?: string | null;
  exam_cycle_id?: string | null;
  hall_ticket_status?: "READY" | "HELD" | "RELEASED" | "NOT_MADE" | null;
  hall_ticket_note?: string | null;
};

const TICKET: Record<string, { label: string; tone: BadgeTone }> = {
  READY: { label: "Hall ticket ready", tone: "success" },
  RELEASED: { label: "Hall ticket released by the Principal", tone: "success" },
  HELD: { label: "Hall ticket held", tone: "warning" },
  NOT_MADE: { label: "Hall ticket not made yet", tone: "neutral" },
};

/** Coming exams, one block per exam, each with how the hall ticket stands. */
export function ExamHallTicketPanel({
  status,
  papers,
  onRetry,
}: {
  status: "loading" | "ready" | "error";
  papers: ExamListPaper[];
  onRetry: () => void;
}) {
  const exams = new Map<string, ExamListPaper[]>();
  for (const paper of papers) {
    const key = paper.exam_cycle_id ?? paper.exam_name ?? "";
    exams.set(key, [...(exams.get(key) ?? []), paper]);
  }
  return (
    <Panel title="Coming exams" description="Exam dates and hall tickets">
      {status === "loading" && (
        <div role="status" aria-busy="true">
          <span className="sr-only">Loading exams…</span>
          <SkeletonText lines={3} />
        </div>
      )}
      {status === "error" && (
        <ErrorState
          title="Could not load this"
          message="The exam list could not be loaded."
          action={
            <Button size="sm" variant="secondary" onClick={onRetry}>
              Retry
            </Button>
          }
        />
      )}
      {status === "ready" && exams.size === 0 && (
        <EmptyState
          title="No exams coming up"
          description="Exam dates appear here once the timetable is approved."
          icon="calendar"
        />
      )}
      {status === "ready" && exams.size > 0 && (
        <ul className="app-dashboard__feed-list">
          {[...exams].map(([key, list]) => {
            const ticket = TICKET[list[0].hall_ticket_status ?? ""];
            return (
              <li key={key}>
                <strong>{list[0].exam_name ?? "Exam"}</strong>
                {ticket && (
                  <div>
                    <Badge tone={ticket.tone}>{ticket.label}</Badge>
                  </div>
                )}
                {list[0].hall_ticket_status === "HELD" && list[0].hall_ticket_note && (
                  <span>{list[0].hall_ticket_note}</span>
                )}
                {list.map((paper, index) => (
                  <span key={paper.item_key ?? index}>
                    {[
                      paper.subject_name,
                      paper.exam_date ? formatDay(paper.exam_date) : null,
                      paper.start_time ? formatTime(paper.start_time) : null,
                    ]
                      .filter(Boolean)
                      .join(" · ")}
                  </span>
                ))}
              </li>
            );
          })}
        </ul>
      )}
    </Panel>
  );
}
