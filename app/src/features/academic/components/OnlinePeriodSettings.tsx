import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  Button,
  DateField,
  ErrorState,
  Form,
  Notice,
  SelectField,
  SkeletonText,
  Switch,
  TextField,
} from "../../../design-system/components";
import { useConfirm, useFormErrors } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { formatDay } from "../../../utils/dateUtils";
import {
  MEETING_APPS,
  onlinePeriodsApi,
  type MeetingApp,
  type OnlinePeriod,
} from "../api/onlinePeriodsApi";

/** The online part of one period (ONLINE_PERIOD_SET): on or off, and the meeting link of each class. */
export function OnlinePeriodSettings({
  tenantId,
  institutionId,
  slotId,
  onChanged,
}: {
  tenantId: string;
  institutionId: string;
  slotId: string;
  onChanged: () => void;
}) {
  const { confirm, dialog } = useConfirm();
  const [period, setPeriod] = useState<OnlinePeriod | null>(null);
  const [loadError, setLoadError] = useState("");
  const [switching, setSwitching] = useState(false);
  const [saving, setSaving] = useState<"" | "link" | "meeting">("");
  const [day, setDay] = useState("");
  const [app, setApp] = useState<MeetingApp>("ZOOM");
  const [url, setUrl] = useState("");
  const [saved, setSaved] = useState<{ day: string; code: string } | null>(null);
  const errors = useFormErrors();

  const load = useCallback(async () => {
    try {
      const answer = await onlinePeriodsApi.get(tenantId, slotId);
      setPeriod(answer);
      setDay((value) => value || answer.nextDate || "");
      setLoadError("");
    } catch (cause) {
      setLoadError(getApiErrorMessage(cause));
    }
  }, [tenantId, slotId]);
  useEffect(() => {
    void load();
  }, [load]);

  async function turn(online: boolean) {
    if (!online && period?.links.length) {
      const ok = await confirm({
        title: "Back to the classroom?",
        message: "The meeting links that are still to come are cancelled. Students can no longer open them.",
        confirmLabel: "Turn off online",
        cancelLabel: "Keep it online",
      });
      if (!ok) return;
    }
    setSwitching(true);
    setSaved(null);
    errors.clearAll();
    try {
      const answer = await onlinePeriodsApi.set(tenantId, slotId, online);
      if (answer.meeting) setSaved({ day: answer.meeting.date, code: answer.meeting.accessToken });
      if (answer.problem) errors.setFormError(answer.problem);
      onChanged();
      await load();
    } catch (cause) {
      errors.handleApiError(cause);
    }
    setSwitching(false);
  }

  async function save(kind: "link" | "meeting") {
    errors.clearAll();
    if (kind === "link" && !/^https:\/\/\S+\.\S+/i.test(url.trim())) {
      errors.setFieldError("joinUrl", "Paste the full link. It starts with https://");
      return;
    }
    setSaving(kind);
    setSaved(null);
    try {
      const answer =
        kind === "link"
          ? await onlinePeriodsApi.saveLink(tenantId, slotId, {
              institutionId,
              occurrenceDate: day,
              provider: app,
              joinUrl: url.trim(),
            })
          : await onlinePeriodsApi.createMeeting(tenantId, slotId, day);
      setSaved({ day, code: answer.accessToken });
      setUrl("");
      await load();
    } catch (cause) {
      errors.handleApiError(cause);
    }
    setSaving("");
  }

  if (loadError) {
    return (
      <ErrorState
        title="We could not load the online settings"
        message={loadError}
        action={
          <Button type="button" size="sm" variant="secondary" onClick={() => void load()}>
            Try again
          </Button>
        }
      />
    );
  }
  if (!period) return <SkeletonText lines={3} />;
  const replaces = period.links.some((link) => link.date === day);

  return (
    <section className="app-stack" aria-label="Online class">
      <Switch
        id={`online-${slotId}`}
        label="Online class"
        hint={
          period.online
            ? "This class is held online every week."
            : "Turn this on when the class is held online."
        }
        checked={period.online}
        busy={switching}
        onChange={(value) => void turn(value)}
      />
      {errors.formError && (
        <Notice tone="warning" inline>
          {errors.formError}
        </Notice>
      )}
      {saved && (
        <Notice tone="success" title={`The link for ${formatDay(saved.day)} is saved`}>
          Give the students this code. It is shown only now, and works until the end of that day.
          <br />
          <code style={{ overflowWrap: "anywhere" }}>{saved.code}</code>
        </Notice>
      )}
      {period.online && (
        <>
          <p className="app-hint">
            {period.links.length === 0
              ? "No meeting link yet. Each class needs its own link."
              : `Links are ready for: ${period.links.map((link) => formatDay(link.date)).join(", ")}.`}
          </p>
          {!period.nextDate ? (
            <Notice tone="info" inline>
              This class is no longer held, so no link can be added.
            </Notice>
          ) : (
            <Form
              className="app-stack"
              onSubmit={(event: FormEvent) => {
                event.preventDefault();
                void save("link");
              }}
            >
              {!period.connected && (
                <Notice tone="info" inline>
                  No meeting app is connected yet. Make the meeting in your own app and paste its
                  link here.
                </Notice>
              )}
              <DateField
                id={`online-day-${slotId}`}
                label="Class date"
                required
                min={period.nextDate}
                value={day}
                hint={replaces ? "This day has a link. Saving replaces it and its code." : undefined}
                error={errors.fieldErrors.occurrenceDate}
                onChange={(e) => {
                  setDay(e.target.value);
                  errors.clearAll();
                }}
              />
              {period.connected && (
                <div className="app-inline-actions">
                  <Button
                    type="button"
                    busy={saving === "meeting"}
                    disabled={Boolean(saving) || !day}
                    onClick={() => void save("meeting")}
                  >
                    Create the meeting
                  </Button>
                </div>
              )}
              <SelectField
                id={`online-app-${slotId}`}
                label="Meeting app"
                value={app}
                onChange={(e) => setApp(e.target.value as MeetingApp)}
                options={MEETING_APPS}
              />
              <TextField
                id={`online-url-${slotId}`}
                label="Meeting link"
                type="url"
                required
                placeholder="https://"
                value={url}
                error={errors.fieldErrors.joinUrl}
                onChange={(e) => {
                  setUrl(e.target.value);
                  errors.clearFieldError("joinUrl");
                }}
              />
              <div className="app-inline-actions">
                <Button
                  type="submit"
                  variant={period.connected ? "secondary" : "primary"}
                  busy={saving === "link"}
                  disabled={Boolean(saving) || !day}
                >
                  Save the link
                </Button>
              </div>
            </Form>
          )}
        </>
      )}
      {dialog}
    </section>
  );
}
