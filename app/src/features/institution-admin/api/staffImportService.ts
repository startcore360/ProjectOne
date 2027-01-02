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
  /** The Excel template: text columns, dropdowns and an instructions sheet. */
  templateXlsx: (tenantId: string, institutionId: string) =>
    api.get<Blob>(`/tenants/${tenantId}/staff-import-template.xlsx`, {
      params: { institutionId },
      responseType: "blob",
    }),
  /** Upload an .xlsx (or .csv) file as it is; the server reads and checks it. */
  checkFile: (tenantId: string, institutionId: string, file: File) => {
    const form = new FormData();
    form.append("file", file);
    return api.post<ImportJobResponse>(`/tenants/${tenantId}/staff-imports/check-file`, form, {
      params: { institutionId },
    });
  },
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
