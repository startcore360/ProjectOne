import api from "../../../services/axios";

export type MarkingPattern = "TEACHER_CHOICE" | "FULL_DAY" | "TWICE_DAILY";

/** One minimum attendance. No department means it counts for the whole institution. */
export type AttendanceMinimum = {
  id: string;
  departmentId: string | null;
  departmentName: string | null;
  minimumPercent: number;
  from: string;
  to: string | null;
  planned: boolean;
};

export type AttendanceRules = {
  institutionId: string;
  institutionType: string;
  /** The server's date: a minimum starts today or later. */
  today: string;
  minimums: AttendanceMinimum[];
  departments: Array<{ id: string; name: string }>;
  /** Only for a school. */
  markingPattern: MarkingPattern | null;
};

const base = (tenantId: string) => `/api/tenants/${tenantId}/academic/attendance`;

export const attendanceRulesApi = {
  get: async (tenantId: string, institutionId: string) =>
    (await api.get<AttendanceRules>(`${base(tenantId)}/rules`, { params: { institutionId } })).data,
  setMinimum: async (
    tenantId: string,
    body: {
      institutionId: string;
      departmentId: string | null;
      minimumAttendancePercentage: number;
      effectiveFrom: string;
    },
  ) => {
    await api.put(`${base(tenantId)}/thresholds`, body);
  },
  removeMinimum: async (tenantId: string, institutionId: string, id: string) => {
    await api.delete(`${base(tenantId)}/thresholds/${id}`, { params: { institutionId } });
  },
  /** How the register of a school is taken; every teacher may read it. */
  pattern: async (tenantId: string, institutionId: string) =>
    (
      await api.get<{ markingPattern: MarkingPattern }>(`${base(tenantId)}/marking-pattern`, {
        params: { institutionId },
      })
    ).data.markingPattern,
  setPattern: async (tenantId: string, institutionId: string, markingPattern: MarkingPattern) => {
    await api.put(`${base(tenantId)}/marking-pattern`, { institutionId, markingPattern });
  },
};
