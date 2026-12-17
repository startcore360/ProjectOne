import api from "../../../services/axios";

export interface OpenAcademicYearRequest {
  institutionId: string;
  fromSessionId: string;
  sessionLabel: string;
  startDate: string;
  endDate: string;
  academicYear: number;
}
export interface AcademicYearRolloverResult {
  rolloverId: string | null;
  academicSessionId: string | null;
  preview: boolean;
  copied: Record<string, number>;
  skipped: Record<string, number>;
  message: string;
}
export const academicYearRolloverService = {
  preview: async (tenantId: string, request: OpenAcademicYearRequest) => {
    const response = await api.post<AcademicYearRolloverResult>(
      `/v1/tenants/${tenantId}/academic-year-rollovers/preview`,
      request,
    );
    return response.data;
  },
  openNextYear: async (tenantId: string, request: OpenAcademicYearRequest) => {
    const response = await api.post<AcademicYearRolloverResult>(
      `/v1/tenants/${tenantId}/academic-year-rollovers`,
      request,
    );
    return response.data;
  },
};
