import api from "../../../services/axios";

export type StudentDocumentItem = {
  id: string; documentTypeId: string; documentTypeName: string; required: boolean; fileId: string | null; status: "PENDING" | "SUBMITTED" | "VERIFIED" | "REJECTED";
  rejectionReason: string | null; scanStatus: string; seenInPerson: boolean; seenByName: string | null; seenAt: string | null; verifiedAt: string | null;
};
export type StudentDocumentTypeItem = { id: string; code: string; name: string; required: boolean; active: boolean; displayOrder: number };
export type StudentReference = { id: string; institutionId: string | null; admissionNumber: string; name: string; status: string };
export type StudentSensitiveDetails = {
  id: string; gender: string | null; bloodGroup: string | null; allergies: string | null; medicalNote: string | null;
  category: string | null; quota: string | null; previousInstitution: string | null; addressLine1: string | null;
  addressLine2: string | null; city: string | null; stateRegion: string | null; postalCode: string | null;
  countryCode: string | null; emergencyContactName: string | null; emergencyContactMobile: string | null;
  emergencyContactRelationship: string | null; nationalIdLast4: string | null;
};

export const studentOnboardingService = {
  studentReference: (tenantId: string, userAccountId: string) =>
    api.get<StudentReference>(`/tenants/${tenantId}/students/by-user/${userAccountId}`),
  checklist: (tenantId: string, institutionId: string) =>
    api.get<StudentDocumentTypeItem[]>(`/tenants/${tenantId}/institutions/${institutionId}/student-document-checklist`),
  listDocuments: (tenantId: string, studentId: string) =>
    api.get<StudentDocumentItem[]>(`/tenants/${tenantId}/students/${studentId}/documents`),
  uploadDocument: (tenantId: string, studentId: string, documentTypeId: string, file: File) => {
    const body = new FormData(); body.append("documentTypeId", documentTypeId); body.append("file", file);
    return api.post<StudentDocumentItem>(`/tenants/${tenantId}/students/${studentId}/documents`, body);
  },
  markSeenInPerson: (tenantId: string, studentId: string, documentId: string) =>
    api.post<StudentDocumentItem>(`/tenants/${tenantId}/students/${studentId}/documents/${documentId}/seen-in-person`),
  verify: (tenantId: string, studentId: string, documentId: string) =>
    api.post<StudentDocumentItem>(`/tenants/${tenantId}/students/${studentId}/documents/${documentId}/verify`),
  reject: (tenantId: string, studentId: string, documentId: string, reason: string) =>
    api.post<StudentDocumentItem>(`/tenants/${tenantId}/students/${studentId}/documents/${documentId}/reject`, { reason }),
  sensitiveDetails: (tenantId: string, studentId: string) =>
    api.get<StudentSensitiveDetails>(`/tenants/${tenantId}/students/${studentId}/sensitive-details`),
  pendingCount: (tenantId: string, institutionId: string) =>
    api.get<{ pendingCount: number }>(`/tenants/${tenantId}/institutions/${institutionId}/student-documents/pending-count`),
};
