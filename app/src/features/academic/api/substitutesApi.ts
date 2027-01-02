import api from "../../../services/axios";

/** One substitute: for a subject of a class, or for the daily register of a class teacher. */
export type Substitute = {
  id: string;
  kind: "SUBJECT" | "REGISTER";
  subjectName: string | null;
  className: string;
  originalTeacher: string | null;
  substituteTeacher: string;
  startDate: string;
  endDate: string;
  forLeave: boolean;
  state: "ACTIVE" | "UPCOMING" | "FINISHED" | "ENDED";
  endedBy: string | null;
};

export type SubstituteTarget = {
  id: string;
  subjectName: string | null;
  className: string;
  teacherName: string | null;
};

export type SubstituteTargets = {
  /** The server's date: a substitute starts today or later. */
  today: string;
  subjects: SubstituteTarget[];
  registers: SubstituteTarget[];
};

export type SubstituteTeacher = {
  staffAssignmentId: string;
  name: string;
  designation: string | null;
  sameSubject: boolean;
  free: boolean;
  reason: string | null;
};

/** Send one of the two: the subject, or the class for its daily register. */
export type Covered = { subjectAllocationId: string } | { sectionId: string };

const base = (tenantId: string) => `/api/tenants/${tenantId}/academic/timetable/substitutes`;

export const substitutesApi = {
  list: async (tenantId: string, institutionId: string, past: boolean) =>
    (await api.get<Substitute[]>(base(tenantId), { params: { institutionId, past } })).data,
  targets: async (tenantId: string, institutionId: string) =>
    (await api.get<SubstituteTargets>(`${base(tenantId)}/targets`, { params: { institutionId } }))
      .data,
  teachers: async (
    tenantId: string,
    institutionId: string,
    covered: Covered,
    startDate: string,
    endDate: string,
  ) =>
    (
      await api.get<SubstituteTeacher[]>(`${base(tenantId)}/teachers`, {
        params: { institutionId, ...covered, startDate, endDate },
      })
    ).data,
  assign: async (
    tenantId: string,
    body: Covered & {
      institutionId: string;
      staffAssignmentId: string;
      startDate: string;
      endDate: string;
    },
  ) => {
    await api.post(base(tenantId), body);
  },
  end: async (tenantId: string, id: string) => {
    await api.post(`${base(tenantId)}/${id}/end`);
  },
};
