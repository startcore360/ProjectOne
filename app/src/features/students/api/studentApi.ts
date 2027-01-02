import api from "../../../services/axios";

export type StudentRow = {
  studentProfileId: string;
  studentCode: string;
  admissionId?: string;
  fullName: string;
  preferredName?: string;
  status: string;
  institutionId: string;
  departmentId?: string;
  programId?: string;
  batchId?: string;
  sectionId?: string;
  /** Class and section, or program, semester and section; sent by the server with the student. */
  classLabel?: string | null;
  rollNumber?: string;
  photoFileId?: string;
};
export type StudentNote = {
  student_note_id: string;
  note_type: string;
  body: string;
  created_at: string;
  added_by_user_id: string;
  delete_after?: string;
};
export type GuardianLink = {
  studentGuardianLinkId: string;
  guardianProfileId: string;
  guardianName: string;
  guardianMobile: string;
  guardianEmail?: string;
  relationship: string;
  isPrimary: boolean;
  status: string;
  contactAuthorized?: boolean;
  emergencyContact?: boolean;
  /** Only the main guardian has a sign-in; the others are contacts. */
  guardianUserAccountId?: string | null;
  hasLogin?: boolean;
};
export type LegalHold = {
  legalHoldId: string;
  reason: string;
  placedAt: string;
  releasedAt?: string;
  active: boolean;
};
export type StudentPage = { items: StudentRow[]; nextCursor?: string; hasMore: boolean };
export type CreateStudentBody = {
  institutionId: string;
  fullName: string;
  sectionId: string;
  academicSessionId: string;
  dateOfBirth?: string;
  admissionDate?: string;
  rollNumber?: string;
  admissionNumber?: string;
};
export type StudentAttendance = {
  summary: { held: number; present: number; absent: number; on_leave: number };
  entries: { attendance_date: string; session_kind: string; status: string }[];
  months?: { month: string; held: number; present: number }[];
};
export type StudentResults = {
  results: {
    exam_id: string;
    exam_name: string;
    total_marks?: number;
    max_total_marks?: number;
    percentage?: number;
    overall_outcome?: string;
    grade_letter?: string | null;
  }[];
  reportCards: { report_card_id: string; session_label: string; grade_letter?: string }[];
};
/** A sign-in made just now. The password is shown once, so the screen must show it before closing. */
export type NewLogin = { name: string; role: string; signInName: string; temporaryPassword: string };

/** Whether an existing student can be given a sign-in account yet, and if not, why. */
export type SignInEligibility = { hasAccount: boolean; eligible: boolean; reason: string | null };

export type CreatedStudent = {
  id: string;
  studentCode: string;
  fullName: string;
  /** The student's own temporary password (plain student endpoint). */
  temporaryPassword?: string | null;
  /** Present from the with-guardian endpoint: the student and any new guardian. */
  newLogins?: NewLogin[];
};

export const studentApi = {
  attendance: (tenantId: string, id: string) =>
    api.get<StudentAttendance>(`/tenants/${tenantId}/students/${id}/attendance`),
  results: (tenantId: string, id: string) =>
    api.get<StudentResults>(`/tenants/${tenantId}/students/${id}/results`),
  reportCardPdf: (tenantId: string, reportCardId: string) =>
    api.get<Blob>(`/tenants/${tenantId}/academic/report-cards/${reportCardId}/pdf`, {
      responseType: "blob",
    }),
  createWithGuardian: (
    tenantId: string,
    student: CreateStudentBody,
    guardian: { fullName: string; relationship: string; mobile: string; email?: string },
  ) =>
    api.post<CreatedStudent>(
      `/tenants/${tenantId}/students/with-guardian`,
      { student, guardian },
    ),
  create: (tenantId: string, body: CreateStudentBody) =>
    api.post<CreatedStudent>(
      `/tenants/${tenantId}/students`,
      body,
    ),
  list: (tenantId: string, params: Record<string, string>) =>
    api.get<StudentPage>(`/tenants/${tenantId}/students`, { params }),
  get: (tenantId: string, id: string) =>
    api.get<Record<string, unknown>>(`/tenants/${tenantId}/students/${id}/profile`),
  update: (tenantId: string, id: string, body: Record<string, unknown>) =>
    api.patch(`/tenants/${tenantId}/students/${id}/profile`, body),
  updateRollNumber: (tenantId: string, id: string, rollNumber: string) =>
    api.put<{ rollNumber: string }>(`/tenants/${tenantId}/students/${id}/roll-number`, { rollNumber }),
  changeStatus: (tenantId: string, id: string, body: { status: string; reason: string }) =>
    api.post(`/tenants/${tenantId}/students/${id}/status-changes`, body),
  linkGuardian: (
    tenantId: string,
    id: string,
    body: {
      fullName: string;
      mobile: string;
      email?: string;
      relationship: string;
      isPrimary: boolean;
    },
  ) =>
    api.post<{
      studentGuardianLinkId: string;
      hasLogin?: boolean;
      temporaryPassword?: string | null;
    }>(`/tenants/${tenantId}/students/${id}/guardian-links`, body),
  guardians: (tenantId: string, id: string) =>
    api.get<GuardianLink[]>(`/tenants/${tenantId}/students/${id}/guardian-links`),
  signInEligibility: (tenantId: string, id: string) =>
    api.get<SignInEligibility>(`/tenants/${tenantId}/students/${id}/sign-in-account`),
  createSignInAccount: (tenantId: string, id: string) =>
    api.post<NewLogin>(`/tenants/${tenantId}/students/${id}/sign-in-account`),
  notes: (tenantId: string, id: string) =>
    api.get<StudentNote[]>(`/tenants/${tenantId}/students/${id}/notes`),
  addNote: (
    tenantId: string,
    id: string,
    body: { category: string; body: string; correctsNoteId?: string; deleteAfter?: string },
  ) => api.post(`/tenants/${tenantId}/students/${id}/notes`, body),
  holds: (tenantId: string, id: string) =>
    api.get<LegalHold[]>(`/tenants/${tenantId}/students/${id}/legal-holds`),
  guardianPreferencesList: (tenantId: string, studentId: string) =>
    api.get<
      Array<{
        studentGuardianLinkId: string;
        contactAuthorized: boolean;
        emergencyContact: boolean;
        primary: boolean;
      }>
    >(`/tenants/${tenantId}/students/${studentId}/guardian-preferences`),
  guardianPreferences: (
    tenantId: string,
    studentId: string,
    linkId: string,
    body: { contactAuthorized: boolean; emergencyContact: boolean; primary: boolean },
  ) =>
    api.patch(
      `/tenants/${tenantId}/students/${studentId}/guardian-links/${linkId}/preferences`,
      body,
    ),
};
