import api from "../../../services/axios";
import type {
  ImportJobResponse,
  ImportRowErrorResponse,
  ImportTemplateResponse,
} from "../../user-management/api/userManagementService";

export const staffImportService = {
  template: (tenantId: string, institutionId: string) =>
    api.get<ImportTemplateResponse>(`/tenants/${tenantId}/staff-import-template`, {
      params: { institutionId },
    }),
  check: (tenantId: string, institutionId: string, csvContent: string) =>
    api.post<ImportJobResponse>(
      `/tenants/${tenantId}/staff-imports/check`,
      { csvContent },
      { params: { institutionId } },
    ),
  start: (tenantId: string, jobId: string, importMode: "CLEAN_ONLY" | "GOOD_ROWS_ONLY") =>
    api.post<ImportJobResponse>(`/tenants/${tenantId}/staff-imports/${jobId}/start`, {
      importMode,
    }),
  errors: (tenantId: string, jobId: string) =>
    api.get<ImportRowErrorResponse[]>(`/tenants/${tenantId}/staff-imports/${jobId}/errors`),
  signInSheet: (tenantId: string, jobId: string) =>
    api.get<Blob>(`/tenants/${tenantId}/imports/${jobId}/sign-in-sheet`, { responseType: "blob" }),
};
