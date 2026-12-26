import api from "../../../services/axios";

/**
 * Setup-screen calls that used to be written inline in InstitutionSetupPages. The URLs, bodies
 * and If-Match headers are exactly what the pages sent before; only their home moved. Each call
 * returns the axios response, because the pages' shared `useAction` helper reads `res.data`.
 */
type RowVersion = number | string | null | undefined;
/** The pages pass the signed-in tenant as-is; the URL text is the same as before the move. */
type TenantId = string | null | undefined;

const ifMatch = (rowVersion: RowVersion) => ({ headers: { "If-Match": `"${rowVersion}"` } });

export const setupService = {
  assignHod<T = unknown>(
    tenantId: TenantId,
    departmentId: string,
    staffAssignmentId: string,
    rowVersion: RowVersion,
  ) {
    return api.put<T>(
      `/tenants/${tenantId}/departments/${departmentId}/hod`,
      { staffAssignmentId },
      ifMatch(rowVersion),
    );
  },

  assignMentor<T = unknown>(
    tenantId: TenantId,
    sectionId: string,
    staffAssignmentId: string,
    rowVersion: RowVersion,
  ) {
    return api.put<T>(
      `/tenants/${tenantId}/sections/${sectionId}/mentor`,
      { staffAssignmentId },
      ifMatch(rowVersion),
    );
  },

  assignClassTeacher<T = unknown>(
    tenantId: TenantId,
    sectionId: string,
    staffAssignmentId: string,
    rowVersion: RowVersion,
  ) {
    return api.put<T>(
      `/tenants/${tenantId}/sections/${sectionId}/class-teacher`,
      { staffAssignmentId },
      ifMatch(rowVersion),
    );
  },

  removeClassTeacher(tenantId: TenantId, sectionId: string, rowVersion: RowVersion) {
    return api.delete<void>(`/tenants/${tenantId}/sections/${sectionId}/class-teacher`, ifMatch(rowVersion));
  },

  getClass<T = unknown>(tenantId: TenantId, classId: string) {
    return api.get<T>(`/tenants/${tenantId}/classes/${classId}`);
  },

  setStudentLogin<T = unknown>(
    tenantId: TenantId,
    classId: string,
    enabled: boolean,
    rowVersion: RowVersion,
  ) {
    return api.put<T>(
      `/tenants/${tenantId}/classes/${classId}/student-login`,
      { enabled },
      ifMatch(rowVersion),
    );
  },

  createClassSignIns<T = unknown>(tenantId: TenantId, classId: string) {
    return api.post<T>(`/tenants/${tenantId}/classes/${classId}/sign-in-accounts`, {});
  },

  listCalendarEvents<T = unknown>(tenantId: TenantId, institutionId: string) {
    return api.get<T[]>(`/tenants/${tenantId}/calendar-events`, {
      params: { institutionId },
    });
  },

  createCalendarEvent<T = unknown>(tenantId: TenantId, body: Record<string, unknown>) {
    return api.post<T>(`/tenants/${tenantId}/calendar-events`, body);
  },

  listWeeklyOffRules<T = unknown>(tenantId: TenantId, institutionId: string) {
    return api.get<T[]>(`/tenants/${tenantId}/weekly-off-rules`, {
      params: { institutionId },
    });
  },

  createWeeklyOffRule<T = unknown>(tenantId: TenantId, body: Record<string, unknown>) {
    return api.post<T>(`/tenants/${tenantId}/weekly-off-rules`, body);
  },
};
