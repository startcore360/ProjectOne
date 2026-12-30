import api from "../../../services/axios";

export type MeetingApp = "ZOOM" | "GOOGLE_MEET" | "MS_TEAMS";
export const MEETING_APPS: Array<{ value: MeetingApp; label: string }> = [
  { value: "ZOOM", label: "Zoom" },
  { value: "GOOGLE_MEET", label: "Google Meet" },
  { value: "MS_TEAMS", label: "Microsoft Teams" },
];

export type OnlinePeriod = {
  online: boolean;
  /** A meeting app is connected, so a meeting can be made for you. */
  connected: boolean;
  /** Next day this class is held; null when it is over. */
  nextDate: string | null;
  /** Links for today and later. */
  links: Array<{ date: string; provider: MeetingApp }>;
};

/** The code is shown once: students type it to open the link. */
export type SavedMeeting = { accessToken: string };

const slot = (tenantId: string, slotId: string) =>
  `/api/tenants/${tenantId}/academic/timetable/slots/${slotId}`;

/** The end of the class day, on this device's clock: until then the code of the students works. */
export const endOfDay = (day: string) => new Date(`${day}T23:59:59`).toISOString();

export const onlinePeriodsApi = {
  get: async (tenantId: string, slotId: string) =>
    (await api.get<OnlinePeriod>(`${slot(tenantId, slotId)}/online`)).data,
  set: async (tenantId: string, slotId: string, online: boolean) =>
    (
      await api.put<{ online: boolean; problem?: string; meeting?: SavedMeeting & { date: string } }>(
        `${slot(tenantId, slotId)}/online`,
        { online },
      )
    ).data,
  createMeeting: async (tenantId: string, slotId: string, occurrenceDate: string) =>
    (await api.post<SavedMeeting>(`${slot(tenantId, slotId)}/meetings`, { occurrenceDate })).data,
  saveLink: async (
    tenantId: string,
    slotId: string,
    body: { institutionId: string; occurrenceDate: string; provider: MeetingApp; joinUrl: string },
  ) =>
    (
      await api.post<SavedMeeting>(
        `/api/tenants/${tenantId}/timetable/slots/${slotId}/meeting-link`,
        { ...body, externalMeetingId: null, tokenExpiresAt: endOfDay(body.occurrenceDate) },
      )
    ).data,
  join: async (tenantId: string, slotId: string) =>
    (await api.post<{ meetingUrl: string }>(`${slot(tenantId, slotId)}/join`)).data.meetingUrl,
  joinWithCode: async (tenantId: string, accessToken: string) =>
    (
      await api.post<{ meetingUrl: string }>(
        `/api/tenants/${tenantId}/timetable/meeting-link-access`,
        { accessToken },
      )
    ).data.meetingUrl,
};
