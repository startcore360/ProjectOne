import { useState } from "react";
import { Button, Drawer, SelectField, TextField } from "../../../../design-system/components";

export type EventDraft = {
  eventId?: string;
  eventType: "LOCAL_HOLIDAY" | "LOCAL_EVENT";
  title: string;
  startDate: string;
  endDate: string;
};

type Props = {
  initial: EventDraft;
  busy: boolean;
  onClose: () => void;
  onSave: (draft: EventDraft) => void;
  onDelete?: () => void;
};

/** One holiday or school event: add, change, or (when editing) remove. Plain fields, checked before saving. */
export function EventDrawer({ initial, busy, onClose, onSave, onDelete }: Props) {
  const [draft, setDraft] = useState<EventDraft>(initial);
  const [tried, setTried] = useState(false);
  const titleProblem = !draft.title.trim() ? "Give it a name, for example Sports Day." : "";
  const startProblem = !draft.startDate ? "Choose a date." : "";
  const endProblem = draft.endDate && draft.startDate && draft.endDate < draft.startDate ? "The last day cannot be before the first day." : "";
  const editing = Boolean(initial.eventId);

  return (
    <Drawer
      isOpen
      onClose={onClose}
      title={editing ? "Change this entry" : "Add to the calendar"}
      description="A holiday closes the school. An event is something happening, like Sports Day."
      size="sm"
      footer={
        <div className="cal-drawer__footer">
          {onDelete && (
            <Button type="button" variant="danger" disabled={busy} onClick={onDelete}>
              Delete
            </Button>
          )}
          <Button type="button" variant="secondary" disabled={busy} onClick={onClose}>
            Cancel
          </Button>
          <Button
            type="button"
            busy={busy}
            onClick={() => {
              setTried(true);
              if (titleProblem || startProblem || endProblem) return;
              onSave({ ...draft, title: draft.title.trim(), endDate: draft.endDate || draft.startDate });
            }}
          >
            {editing ? "Save" : "Add"}
          </Button>
        </div>
      }
    >
      <div className="cal-form">
        <SelectField
          id="cal-event-type"
          label="Kind"
          value={draft.eventType}
          onChange={(e) => setDraft({ ...draft, eventType: e.target.value as EventDraft["eventType"] })}
          options={[
            { value: "LOCAL_HOLIDAY", label: "Holiday (school is closed)" },
            { value: "LOCAL_EVENT", label: "School event" },
          ]}
        />
        <TextField
          id="cal-event-title"
          label="Name"
          value={draft.title}
          maxLength={200}
          onChange={(e) => setDraft({ ...draft, title: e.target.value })}
          error={tried ? titleProblem || undefined : undefined}
        />
        <div className="cal-form__dates">
          <TextField
            id="cal-event-start"
            label="First day"
            type="date"
            value={draft.startDate}
            onChange={(e) => setDraft({ ...draft, startDate: e.target.value, endDate: draft.endDate && draft.endDate >= e.target.value ? draft.endDate : "" })}
            error={tried ? startProblem || undefined : undefined}
          />
          <TextField
            id="cal-event-end"
            label="Last day (optional)"
            type="date"
            value={draft.endDate}
            onChange={(e) => setDraft({ ...draft, endDate: e.target.value })}
            hint="Leave empty for one day."
            error={tried ? endProblem || undefined : undefined}
          />
        </div>
      </div>
    </Drawer>
  );
}
