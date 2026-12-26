import api from "../../../services/axios";

export type StaffProfile = {
  /** Names of the roles this person holds now; only on the staff list. */
  roleNames?: string[] | null;
  id: string;
  userAccountId: string | null;
  staffCode: string;
  fullName: string;
  dateOfBirth?: string | null;
  personalEmail?: string | null;
  personalMobile?: string | null;
  nationalIdLast4?: string | null;
  photoFileId?: string | null;
  employmentStatus: "ACTIVE" | "INACTIVE" | "LEFT" | string;
  employmentType?: "PERMANENT" | "CONTRACT" | "PART_TIME" | "VISITING" | string | null;
  staffCategory?: "TEACHING" | "NON_TEACHING" | "CONTRACT" | string | null;
  qualification?: string | null;
  experienceYears?: number | null;
  joinedOn?: string | null;
  leftOn?: string | null;
  version: number;
};

export type StaffAssignment = {
  id: string;
  staffProfileId: string;
  institutionId: string | null;
  departmentId: string | null;
  designation: string;
  effectiveFrom: string;
  effectiveTo?: string | null;
  status: "ACTIVE" | "ENDED" | string;
  version: number;
};

export type StaffDocument = {
  id: string;
  staffProfileId: string;
  documentType: "DEGREE" | "ID_PROOF" | "OTHER" | string;
  fileId: string;
  verificationStatus: "UPLOADED" | "VERIFIED" | "REJECTED" | string;
  qualificationTitle?: string | null;
  awardingInstitution?: string | null;
  qualificationLevel?: string | null;
  awardedOn?: string | null;
  verifiedBy?: string | null;
  verifiedAt?: string | null;
  createdAt: string;
  createdBy: string;
  version: number;
};

export type StaffServiceRecord = {
  id: string;
  staffProfileId: string;
  eventType: string;
  effectiveOn: string;
  details: string;
  staffAssignmentId?: string | null;
  documentFileId?: string | null;
  createdAt: string;
};

export type StaffProfilePayload = {
  staffCode?: string;
  fullName: string;
  officialEmail?: string;
  initialRoleCode?: string;
  /** Institution the new staff member belongs to; needed when the signed-in admin is tenant-wide. */
  institutionId?: string;
  dateOfBirth?: string;
  personalEmail?: string;
  personalMobile?: string;
  nationalIdLast4?: string;
  employmentStatus?: string;
  staffCategory?: "TEACHING" | "NON_TEACHING" | "CONTRACT" | "";
  joinedOn?: string;
  leftOn?: string;
  employmentType?: "PERMANENT" | "CONTRACT" | "PART_TIME" | "VISITING" | "";
  qualification?: string;
  /** Years, 0 to 60. A string while the person is typing. */
  experienceYears?: number | string | null;
};

export type StaffProfileUpdate = Partial<StaffProfilePayload>;

export type StaffRoleSummary = { code: string; name: string; scope: string };
export type StaffSubjectSummary = { subject: string; class: string | null };
export type StaffProfileSummary = {
  roles: StaffRoleSummary[];
  subjects: StaffSubjectSummary[];
};

export type StaffAssignmentPayload = {
  institutionId?: string;
  departmentId?: string;
  designation: string;
  effectiveFrom: string;
  effectiveTo?: string;
};

export type StaffServiceRecordPayload = {
  eventType:
    | "JOINED"
    | "DESIGNATION_CHANGE"
    | "TRANSFER"
    | "CONFIRMATION"
    | "LEAVE_OF_ABSENCE"
    | "LEFT"
    | "OTHER";
  effectiveOn: string;
  details: string;
  staffAssignmentId?: string;
  documentFileId?: string;
};

export type StaffOnboardingResponse = {
  staff: StaffProfile;
  login: {
    userAccountId: string;
    email: string;
    status: string;
    temporaryPassword: string;
    initialRole: string | null;
  };
  personalEmailVerificationRequired: boolean;
};

export type TeacherLookupItem = {
  staffProfileId: string;
  staffAssignmentId: string;
  staffCode: string;
  fullName: string;
  designation: string;
  departmentId: string | null;
  departmentName: string | null;
  userAccountId?: string | null;
};

export type StaffListResponse = {
  items: StaffProfile[];
  page: { limit: number; nextCursor: string | null; hasMore: boolean; totalCount: number | null };
};

export type StaffOnboardingChecklistItem = {
  itemId: string;
  itemCode: string;
  label: string;
  owner: "ADMIN" | "HR" | "STAFF";
  dueDate: string | null;
  status: "PENDING" | "DONE" | "WAIVED";
  waivedReason: string | null;
  completedBy: string | null;
  completedAt: string | null;
  displayStatus: string;
};

export type StaffOnboardingChecklistTemplate = {
  itemCode: string;
  label: string;
  owner: "ADMIN" | "HR" | "STAFF";
  dueDate: string | null;
  enabled: boolean;
};

export type StaffFileUpload = {
  fileId: string;
  originalFilename: string;
  scanStatus: string;
  status: string;
};

export const staffService = {
  async list(tenantId: string, query = "") {
    const response = await api.get<StaffListResponse>(`/api/tenants/${tenantId}/staff`, {
      params: { q: query || undefined, limit: 100 },
    });
    return response.data;
  },

  async teacherLookup(
    tenantId: string,
    institutionId: string,
    purpose: "SUBJECT_ALLOCATE" | "HOD_ASSIGN" | "MENTOR_ASSIGN" | "CLASS_TEACHER_ASSIGN" | "EXAMINER",
    departmentId?: string,
  ) {
    const response = await api.get<{ items: TeacherLookupItem[]; page: StaffListResponse["page"] }>(
      `/api/tenants/${tenantId}/staff`,
      { params: { role: "TEACHING", institutionId, departmentId, purpose, limit: 100 } },
    );
    return response.data.items;
  },

  async get(tenantId: string, id: string) {
    const response = await api.get<StaffProfile>(`/api/tenants/${tenantId}/staff/${id}`);
    return { data: response.data, etag: response.headers.etag as string | undefined };
  },

  async create(tenantId: string, payload: StaffProfilePayload) {
    const response = await api.post<StaffOnboardingResponse>(
      `/api/tenants/${tenantId}/staff`,
      payload,
    );
    return response.data;
  },

  async update(tenantId: string, id: string, etag: string, payload: StaffProfileUpdate) {
    const response = await api.patch<StaffProfile>(
      `/api/tenants/${tenantId}/staff/${id}`,
      payload,
      {
        headers: { "If-Match": etag },
      },
    );
    return { data: response.data, etag: response.headers.etag as string | undefined };
  },

  async listAssignments(tenantId: string, staffId: string) {
    const response = await api.get<StaffAssignment[]>(
      `/api/tenants/${tenantId}/staff/${staffId}/assignments`,
    );
    return response.data;
  },

  async profileSummary(tenantId: string, staffId: string) {
    const response = await api.get<StaffProfileSummary>(
      `/api/tenants/${tenantId}/staff/${staffId}/profile-summary`,
    );
    return response.data;
  },

  async addAssignment(tenantId: string, staffId: string, payload: StaffAssignmentPayload) {
    const response = await api.post<StaffAssignment>(
      `/api/tenants/${tenantId}/staff/${staffId}/assignments`,
      payload,
    );
    return response.data;
  },

  async endAssignment(
    tenantId: string,
    staffId: string,
    assignmentId: string,
    etag: string,
    effectiveTo: string,
  ) {
    const response = await api.patch<StaffAssignment>(
      `/api/tenants/${tenantId}/staff/${staffId}/assignments/${assignmentId}`,
      { effectiveTo },
      { headers: { "If-Match": etag } },
    );
    return response.data;
  },

  async listDocuments(tenantId: string, staffId: string) {
    const response = await api.get<StaffDocument[]>(
      `/api/tenants/${tenantId}/staff/${staffId}/documents`,
    );
    return response.data;
  },

  async attachDocument(
    tenantId: string,
    staffId: string,
    payload: {
      documentType: string;
      fileId: string;
      qualificationTitle?: string;
      awardingInstitution?: string;
      qualificationLevel?: string;
      awardedOn?: string;
    },
  ) {
    const response = await api.post<StaffDocument>(
      `/api/tenants/${tenantId}/staff/${staffId}/documents`,
      payload,
    );
    return response.data;
  },

  async verifyDocument(
    tenantId: string,
    documentId: string,
    payload: { verificationStatus: "VERIFIED" | "REJECTED"; remark?: string },
  ) {
    const response = await api.post<StaffDocument>(
      `/api/tenants/${tenantId}/staff-documents/${documentId}/verification`,
      payload,
    );
    return response.data;
  },

  async listServiceRecords(tenantId: string, staffId: string) {
    const response = await api.get<StaffServiceRecord[]>(
      `/api/tenants/${tenantId}/staff/${staffId}/service-records`,
    );
    return response.data;
  },

  async addServiceRecord(tenantId: string, staffId: string, payload: StaffServiceRecordPayload) {
    const response = await api.post<StaffServiceRecord>(
      `/api/tenants/${tenantId}/staff/${staffId}/service-records`,
      payload,
    );
    return response.data;
  },

  async getOnboardingChecklist(tenantId: string, institutionId: string, staffId: string) {
    const response = await api.get<StaffOnboardingChecklistItem[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff/${staffId}/onboarding-checklist`,
    );
    return response.data;
  },

  async updateOnboardingChecklistItem(
    tenantId: string,
    institutionId: string,
    staffId: string,
    itemId: string,
    payload: { status: "PENDING" | "DONE" | "WAIVED"; waivedReason?: string },
  ) {
    const response = await api.patch<StaffOnboardingChecklistItem>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff/${staffId}/onboarding-checklist/${itemId}`,
      payload,
    );
    return response.data;
  },

  async getOnboardingChecklistTemplates(tenantId: string, institutionId: string) {
    const response = await api.get<StaffOnboardingChecklistTemplate[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-onboarding-checklist/templates`,
    );
    return response.data;
  },

  async saveOnboardingChecklistTemplates(
    tenantId: string,
    institutionId: string,
    items: StaffOnboardingChecklistTemplate[],
  ) {
    const response = await api.put<StaffOnboardingChecklistTemplate[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-onboarding-checklist/templates`,
      items,
    );
    return response.data;
  },

  async uploadDocument(tenantId: string, file: File, institutionId?: string) {
    const form = new FormData();
    form.append("file", file);
    form.append("purpose", "STAFF_DOCUMENT");
    if (institutionId) form.append("institutionId", institutionId);
    const response = await api.post<StaffFileUpload>(`/api/tenants/${tenantId}/files`, form);
    return response.data;
  },
};
