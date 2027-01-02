import api from "../../../services/axios";
import { institutionService } from "../../institution-admin/api/institutionService";

/** Mirrors SubjectGroupController / SubjectGroupService (students of several sections who take one subject together). */
export interface SubjectGroupItem {
  id: string;
  institutionId: string;
  courseOfferingId: string;
  groupName: string;
  status: "ACTIVE" | "ARCHIVED";
  version: number;
  subjectName: string;
  className: string | null;
  academicSessionName: string;
  memberCount: number;
  teachers: string | null;
}

export interface SubjectGroupStudent {
  enrollmentId: string;
  studentName: string;
  studentCode: string;
  sectionName: string;
}

export interface SubjectGroupMembers {
  members: (SubjectGroupStudent & { memberId: string })[];
  candidates: SubjectGroupStudent[];
}

/** One subject that a new group can be made for. */
export interface SubjectChoice {
  id: string;
  label: string;
}

const base = (tenantId: string) => `/api/tenants/${tenantId}/subject-groups`;

export const subjectGroupsApi = {
  list: async (tenantId: string, institutionId: string) =>
    (await api.get<SubjectGroupItem[]>(base(tenantId), { params: { institutionId } })).data,
  create: async (
    tenantId: string,
    body: { institutionId: string; courseOfferingId: string; groupName: string },
  ) => (await api.post<SubjectGroupItem>(base(tenantId), body)).data,
  update: async (
    tenantId: string,
    group: Pick<SubjectGroupItem, "id" | "version">,
    body: { groupName?: string; status?: SubjectGroupItem["status"] },
  ) =>
    (
      await api.put<SubjectGroupItem>(`${base(tenantId)}/${group.id}`, body, {
        headers: { "If-Match": `"${group.version}"` },
      })
    ).data,
  members: async (tenantId: string, groupId: string) =>
    (await api.get<SubjectGroupMembers>(`${base(tenantId)}/${groupId}/members`)).data,
  addMembers: async (tenantId: string, groupId: string, enrollmentIds: string[]) =>
    (await api.post<SubjectGroupMembers>(`${base(tenantId)}/${groupId}/members`, { enrollmentIds }))
      .data,
  removeMember: async (tenantId: string, groupId: string, memberId: string) =>
    (await api.delete<SubjectGroupMembers>(`${base(tenantId)}/${groupId}/members/${memberId}`))
      .data,
};

/** Semester id -> "Programme - Semester", the same words the group list uses. */
async function semesterNames(tenantId: string, institutionId: string) {
  const programs = await institutionService.listPrograms(tenantId, institutionId);
  const names = new Map<string, string>();
  await Promise.all(
    programs.map(async (program) => {
      const years = await institutionService.listProgramYears(
        tenantId,
        institutionId,
        program.programId,
      );
      await Promise.all(
        years.map(async (year) => {
          const semesters = await institutionService.listSemesters(
            tenantId,
            institutionId,
            year.programYearId,
          );
          semesters.forEach((item) =>
            names.set(item.semesterId, `${program.programName} - ${item.label}`),
          );
        }),
      );
    }),
  );
  return names;
}

/** Subjects taught in a year that is not closed, named with their class or semester and year. */
export async function loadSubjectChoices(
  tenantId: string,
  institutionId: string,
): Promise<SubjectChoice[]> {
  const [sessions, subjects, offerings] = await Promise.all([
    institutionService.listAcademicSessions(tenantId, institutionId),
    institutionService.listSubjects(tenantId, institutionId),
    institutionService.listCourseOfferings(tenantId, institutionId),
  ]);
  const years = new Map(
    sessions
      .filter((item) => item.status !== "CLOSED")
      .map((item) => [item.academicSessionId, item.sessionLabel]),
  );
  const open = offerings.filter(
    (item) => years.has(item.academicSessionId) && (item.classId || item.semesterId),
  );
  const [classes, semesters] = await Promise.all([
    open.some((item) => item.classId)
      ? institutionService.listSchoolClasses(tenantId, institutionId)
      : [],
    open.some((item) => item.semesterId)
      ? semesterNames(tenantId, institutionId)
      : new Map<string, string>(),
  ]);
  const classNames = new Map(classes.map((item) => [item.classId, item.className]));
  const subjectNames = new Map(
    subjects
      .filter((item) => item.status !== "ARCHIVED")
      .map((item) => [item.subjectId, item.subjectName]),
  );
  return open
    .filter((item) => subjectNames.has(item.subjectId))
    .map((item) => {
      const taughtTo = item.classId
        ? (classNames.get(item.classId) ?? "Class")
        : (semesters.get(item.semesterId ?? "") ?? "Semester");
      return {
        id: item.courseOfferingId,
        label: `${subjectNames.get(item.subjectId)} — ${taughtTo} — ${years.get(item.academicSessionId)}`,
      };
    })
    .sort((a, b) => a.label.localeCompare(b.label, undefined, { numeric: true }));
}
