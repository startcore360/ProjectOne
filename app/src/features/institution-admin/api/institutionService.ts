import api from "../../../services/axios";

/** One dated thing on the school calendar: a holiday or event, an exam, or an assignment due date. */
export type CalendarFeedItem = {
  kind: "HOLIDAY" | "EVENT" | "TERM" | "EXAM" | "TASK";
  title: string;
  startDate: string;
  endDate: string;
  sourceId: string;
  /** True only for the school's own holidays and events: the rows this screen may change. */
  editable: boolean;
  eventType: string;
  detail: string | null;
};

/** What the calendar screen draws, and what the signed-in person may change on it. */
export type CalendarFeed = {
  canEditEvents: boolean;
  canEditWeek: boolean;
  items: CalendarFeedItem[];
  weeklyOff: WeeklyOffRuleItem[];
};

export type LocalCalendarEventPayload = {
  institutionId: string;
  academicSessionId: string;
  eventType: "LOCAL_HOLIDAY" | "LOCAL_EVENT";
  title: string;
  startDate: string;
  endDate: string;
};

export type WeeklyOffRuleItem = {
  weeklyOffRuleId: string;
  institutionId: string;
  dayOfWeek: number;
  occurrence: "ALL" | "ODD" | "EVEN";
  /** OFF = not worked. HALF_DAY = worked with a shorter schedule. */
  dayType: "OFF" | "HALF_DAY";
  /** For a half day: how many periods are held. */
  halfDayPeriods?: number | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
  /** Existing draft/published timetable periods this rule rules out (kept, not deleted). */
  periodsAffected?: number;
};

export type WeeklyOffRulePayload = {
  institutionId: string;
  dayOfWeek: number;
  occurrence: "ALL" | "ODD" | "EVEN";
  dayType: "OFF" | "HALF_DAY";
  halfDayPeriods?: number | null;
  effectiveFrom: string;
  effectiveTo?: string | null;
};

export type InstitutionType = "COLLEGE" | "SCHOOL";
export type InstitutionStatus = "DRAFT" | "ACTIVE" | "BLOCKED" | "ARCHIVED";

/** Who publishes the results of a college (NB-16). A school does not use it. */
export type ResultPublisher = "COLLEGE_ADMIN" | "CONTROLLER";

export type InstitutionItem = {
  tenantId: string;
  institutionId: string;
  institutionType: InstitutionType;
  institutionCode: string;
  institutionName: string;
  status: InstitutionStatus;
  externalUniversityMode: boolean;
  underUniversity: boolean;
  resultPublisher: ResultPublisher;
  addressLine?: string;
  city?: string;
  stateName?: string;
  postalCode?: string;
  principalInviteEmail?: string;
  activatedAt?: string;
  createdAt: string;
  updatedAt: string;
  rowVersion: number;
};

export type InstitutionIdFormats = {
  studentIdFormat: string;
  staffIdFormat: string | null;
  studentFormatLocked: boolean;
  staffFormatLocked: boolean;
};

export type InstitutionHierarchyNode = {
  institution: InstitutionItem;
  departments: DepartmentItem[];
};

export type InstitutionHierarchyResponse = {
  tenantId: string;
  tenantName: string;
  tenantType: string;
  institutions: InstitutionHierarchyNode[];
};

export type InstitutionPageResponse = {
  items: InstitutionItem[];
  total: number;
};

export type UpdateInstitutionPayload = {
  institutionName: string;
  addressLine?: string | null;
  city?: string | null;
  stateName?: string | null;
  postalCode?: string | null;
  principalInviteEmail?: string | null;
  externalUniversityMode?: boolean;
};

export type CreateInstitutionRequest = {
  institutionType: InstitutionType;
  institutionCode: string;
  institutionName: string;
  externalUniversityMode?: boolean;
  addressLine?: string;
  city?: string;
  stateName?: string;
  postalCode?: string;
  principalInviteEmail?: string;
  studentIdFormat: string;
  staffIdFormat?: string;
};

export type DepartmentItem = {
  departmentId: string;
  institutionId: string;
  departmentCode: string;
  departmentName: string;
  hodStaffAssignmentId?: string;
  hodName?: string | null;
  status: string;
  facultyCount?: number;
  studentCount?: number;
  rowVersion?: number;
};

export type CreateDepartmentPayload = {
  departmentCode: string;
  departmentName: string;
};

export type ProgramItem = {
  programId: string;
  institutionId: string;
  departmentId: string;
  programCode: string;
  programName: string;
  durationYears: number;
  semestersPerYear: number;
  status: string;
  rowVersion?: number;
};

export type CreateProgramPayload = {
  departmentId: string;
  programCode: string;
  programName: string;
  durationYears: number;
  semestersPerYear?: number;
};

export type CurrentClassTeacherItem = {
  sectionId: string;
  staffAssignmentId: string;
  teacherName: string;
  since: string;
};

export type SchoolClassItem = {
  classId: string;
  institutionId: string;
  className: string;
  displayOrder: number;
  studentLoginEnabled: boolean;
  status: string;
  rowVersion?: number;
};

export type SectionItem = {
  sectionId: string;
  institutionId: string;
  academicSessionId: string;
  semesterId: string | null;
  classId: string | null;
  sectionName: string;
  status: string;
  capacity?: number | null;
  mentorStaffAssignmentId?: string | null;
  mentorName?: string | null;
  rowVersion?: number;
};

export type SubjectItem = {
  subjectId: string;
  institutionId: string;
  subjectCode: string;
  subjectName: string;
  credits: number;
  isElective: boolean;
  category: "COMPULSORY" | "OPTIONAL" | "LANGUAGE";
  status: string;
  /** app.subject.row_version; sent back as If-Match to edit, archive or restore. */
  rowVersion?: number;
};

export type SubjectPayload = {
  subjectCode: string;
  subjectName: string;
  credits?: number;
  isElective?: boolean;
  category?: SubjectItem["category"];
};

export type CourseOfferingItem = {
  courseOfferingId: string;
  institutionId: string;
  subjectId: string;
  academicSessionId: string;
  semesterId: string | null;
  classId: string | null;
  rowVersion?: number;
};

export type CreateSchoolClassPayload = { className: string; displayOrder: number };
export type CreateSectionPayload = {
  academicSessionId: string;
  classId?: string | null;
  semesterId?: string | null;
  sectionName: string;
  capacity?: number;
};

export type PeriodStructureSlot = {
  slotOrder: number;
  periodNo: number | null;
  startTime: string;
  endTime: string;
  isBreak: boolean;
  breakLabel: string | null;
};
/** What is already set up for one school (read-only counts behind the setup guide). */
export type SetupStatus = {
  academicSessionId: string | null;
  sessionLabel: string | null;
  sessions: number;
  classes: number;
  sections: number;
  subjects: number;
  classSubjects: number;
  classesWithSubjects: number;
  teacherSlotsNeeded: number;
  teacherSlotsFilled: number;
  classTeachersSet: number;
  /** Weekly off and half-day rules in force today or later (not tied to an academic year). */
  weeklyOffRules: number;
  bellSchedules: number;
  timetableSlots: number;
  // College-only counts; 0 (or missing) for schools.
  departments?: number;
  departmentsWithHod?: number;
  programs?: number;
  programYears?: number;
  semesters?: number;
  semesterSections?: number;
  semesterCourses?: number;
  semestersWithCourses?: number;
  facultySlotsNeeded?: number;
  facultySlotsFilled?: number;
  mentorsSet?: number;
};

export type PeriodStructureItem = {
  periodStructureId: string;
  name: string;
  institutionType: InstitutionType;
  academicSessionId: string;
  classGroupId: string | null;
  groupName: string | null;
  classIds: string[];
  programName: string | null;
  programId: string | null;
  programYearId: string | null;
  semesterId: string | null;
  workingDays: number[];
  slots: PeriodStructureSlot[];
};
export type PeriodStructurePayload = {
  academicSessionId: string;
  name: string;
  workingDays: number[];
  classGroupId?: string | null;
  classGroupName?: string | null;
  classIds?: string[];
  programId?: string | null;
  programYearId?: string | null;
  semesterId?: string | null;
  slots: PeriodStructureSlot[];
};
export type PeriodStructureCopyPlan = { copied: string[]; skipped: string[] };
export type RoomItem = {
  room_id: string;
  name: string;
  kind: "CLASSROOM" | "LAB" | "GROUND" | "HALL" | "OTHER";
  capacity: number | null;
  status: "ACTIVE" | "INACTIVE";
  /** app.room.row_version; sent back as If-Match to edit the room or change its status. */
  row_version?: number;
};

export type CurriculumVersionItem = {
  programCurriculumVersionId: string;
  institutionId: string;
  programId: string;
  versionNumber: number;
  curriculumJson: Record<string, unknown>;
  effectiveFrom: string;
  effectiveTo: string | null;
  createdAt: string | null;
  createdBy: string;
};

export type CreateCurriculumVersionPayload = {
  curriculumJson: Record<string, unknown>;
  effectiveFrom: string;
  effectiveTo?: string | null;
};

export type ProgramYearItem = {
  programYearId: string;
  institutionId: string;
  programId: string;
  yearNumber: number;
  label: string;
};

export type CreateProgramYearPayload = { yearNumber: number; label: string };

export type SemesterItem = {
  semesterId: string;
  institutionId: string;
  programYearId: string;
  semesterNumber: number;
  label: string;
  startDate: string | null;
  endDate: string | null;
};

export type CreateSemesterPayload = {
  semesterNumber: number;
  label: string;
  startDate: string;
  endDate: string;
};

export type AcademicSessionItem = {
  academicSessionId: string;
  tenantId: string;
  institutionId?: string | null;
  sessionLabel: string;
  startDate: string;
  endDate: string;
  academicYear: number;
  status: string;
  rowVersion: number;
};

export type CreateAcademicSessionPayload = {
  institutionId?: string | null;
  sessionLabel: string;
  startDate: string;
  endDate: string;
  academicYear: number;
  status?: string;
};

export type MasterCalendarEventItem = {
  academicCalendarEventId: string;
  tenantId: string;
  academicSessionId: string;
  institutionId?: string | null;
  sourceLevel: string;
  eventType: string;
  title: string;
  startDate: string;
  endDate: string;
  rowVersion: number;
};

export type CreateMasterCalendarEventPayload = {
  academicSessionId: string;
  eventType: string;
  title: string;
  startDate: string;
  endDate: string;
};

export type TeachingLookup = {
  sections: SectionItem[];
  classes: SchoolClassItem[];
  subjects: SubjectItem[];
  courseOfferings: CourseOfferingItem[];
};

/**
 * Teachers may not call the admin structure lists (403). For them the same lists come from the read-only
 * "my teaching" endpoint, limited to their own classes (QA-055/058/060). Any other error is passed on.
 */
async function listOrTeachingFallback<T>(
  tenantId: string,
  institutionId: string,
  adminCall: () => Promise<T[]>,
  pick: (lookup: TeachingLookup) => T[],
): Promise<T[]> {
  try {
    return await adminCall();
  } catch (error) {
    if ((error as { response?: { status?: number } })?.response?.status !== 403) throw error;
    const res = await api.get<TeachingLookup>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/my-teaching`,
    );
    return pick(res.data);
  }
}

export const institutionService = {
  async listInstitutions(tenantId: string): Promise<InstitutionPageResponse> {
    const res = await api.get<InstitutionPageResponse>(`/api/tenants/${tenantId}/institutions`);
    return res.data;
  },

  async updateInstitution(
    tenantId: string,
    institutionId: string,
    rowVersion: number,
    payload: UpdateInstitutionPayload,
  ): Promise<InstitutionItem> {
    const res = await api.put<InstitutionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async setResultPublisher(
    tenantId: string,
    institutionId: string,
    rowVersion: number,
    resultPublisher: ResultPublisher,
  ): Promise<InstitutionItem> {
    const res = await api.put<InstitutionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/result-publisher`,
      { resultPublisher },
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async getHierarchy(tenantId: string): Promise<InstitutionHierarchyResponse> {
    const res = await api.get<InstitutionHierarchyResponse>(
      `/api/tenants/${tenantId}/institutions/hierarchy`,
    );
    return res.data;
  },

  async createDraftInstitution(
    tenantId: string,
    request: CreateInstitutionRequest,
  ): Promise<InstitutionItem> {
    const res = await api.post<InstitutionItem>(`/api/tenants/${tenantId}/institutions`, request);
    return res.data;
  },

  async getIdFormats(tenantId: string, institutionId: string): Promise<InstitutionIdFormats> {
    const res = await api.get<InstitutionIdFormats>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/id-formats`,
    );
    return res.data;
  },

  /** Staff ID style only, for the admin who manages staff records. */
  async getStaffIdFormat(tenantId: string, institutionId: string): Promise<InstitutionIdFormats> {
    const res = await api.get<InstitutionIdFormats>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/id-formats/staff`,
    );
    return res.data;
  },

  async setStaffIdFormat(
    tenantId: string,
    institutionId: string,
    staffIdFormat: string,
  ): Promise<InstitutionIdFormats> {
    const res = await api.put<InstitutionIdFormats>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/id-formats/staff`,
      { staffIdFormat },
    );
    return res.data;
  },

  async setIdFormats(
    tenantId: string,
    institutionId: string,
    payload: {
      studentIdFormat: string;
      staffIdFormat?: string;
    },
  ): Promise<InstitutionIdFormats> {
    const res = await api.put<InstitutionIdFormats>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/id-formats`,
      payload,
    );
    return res.data;
  },

  async activateInstitution(tenantId: string, institutionId: string): Promise<InstitutionItem> {
    const res = await api.post<InstitutionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/activation`,
    );
    return res.data;
  },

  async requestBlock(
    tenantId: string,
    institutionId: string,
    reason: string,
  ): Promise<{
    institutionId: string;
    message: string;
    status: InstitutionStatus | "REQUESTED" | string;
  }> {
    const res = await api.post<{
      institutionId: string;
      message: string;
      status: InstitutionStatus | "REQUESTED" | string;
    }>(`/api/tenants/${tenantId}/institutions/${institutionId}/block-requests`, { reason });
    return res.data;
  },

  async decideBlock(
    tenantId: string,
    institutionId: string,
    approved: boolean,
    decisionNotes?: string,
  ): Promise<{
    institutionId: string;
    message: string;
    status: InstitutionStatus | "REQUESTED" | string;
  }> {
    const res = await api.post<{
      institutionId: string;
      message: string;
      status: InstitutionStatus | "REQUESTED" | string;
    }>(`/api/tenants/${tenantId}/institutions/${institutionId}/block-decisions`, {
      approved,
      decisionNotes,
    });
    return res.data;
  },

  async updateDepartment(
    tenantId: string,
    institutionId: string,
    departmentId: string,
    rowVersion: number,
    payload: CreateDepartmentPayload,
  ): Promise<DepartmentItem> {
    const res = await api.put<DepartmentItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/departments/${departmentId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async archiveDepartment(
    tenantId: string,
    institutionId: string,
    departmentId: string,
    rowVersion: number,
  ): Promise<void> {
    await api.delete(
      `/api/tenants/${tenantId}/institutions/${institutionId}/departments/${departmentId}`,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
  },

  async listDepartments(tenantId: string, institutionId: string): Promise<DepartmentItem[]> {
    const res = await api.get<DepartmentItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/departments`,
    );
    return res.data;
  },

  async createDepartment(
    tenantId: string,
    institutionId: string,
    payload: CreateDepartmentPayload,
  ): Promise<DepartmentItem> {
    const res = await api.post<DepartmentItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/departments`,
      payload,
    );
    return res.data;
  },

  async updateProgram(
    tenantId: string,
    institutionId: string,
    programId: string,
    rowVersion: number,
    payload: CreateProgramPayload,
  ): Promise<ProgramItem> {
    const res = await api.put<ProgramItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async archiveProgram(
    tenantId: string,
    institutionId: string,
    programId: string,
    rowVersion: number,
  ): Promise<void> {
    await api.delete(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}`,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
  },

  async listPrograms(tenantId: string, institutionId: string): Promise<ProgramItem[]> {
    const res = await api.get<ProgramItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs`,
    );
    return res.data;
  },

  async createProgram(
    tenantId: string,
    institutionId: string,
    payload: CreateProgramPayload,
  ): Promise<ProgramItem> {
    const res = await api.post<ProgramItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs`,
      payload,
    );
    return res.data;
  },

  async listCurriculumVersions(
    tenantId: string,
    institutionId: string,
    programId: string,
  ): Promise<CurriculumVersionItem[]> {
    const res = await api.get<CurriculumVersionItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}/curriculum-versions`,
    );
    return res.data;
  },

  async createCurriculumVersion(
    tenantId: string,
    institutionId: string,
    programId: string,
    payload: CreateCurriculumVersionPayload,
  ): Promise<CurriculumVersionItem> {
    const res = await api.post<CurriculumVersionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}/curriculum-versions`,
      payload,
    );
    return res.data;
  },

  async listProgramYears(
    tenantId: string,
    institutionId: string,
    programId: string,
  ): Promise<ProgramYearItem[]> {
    const res = await api.get<ProgramYearItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}/years`,
    );
    return res.data;
  },

  async createProgramYear(
    tenantId: string,
    institutionId: string,
    programId: string,
    payload: CreateProgramYearPayload,
  ): Promise<ProgramYearItem> {
    const res = await api.post<ProgramYearItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/programs/${programId}/years`,
      payload,
    );
    return res.data;
  },

  async listSemesters(
    tenantId: string,
    institutionId: string,
    programYearId: string,
  ): Promise<SemesterItem[]> {
    const res = await api.get<SemesterItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/program-years/${programYearId}/semesters`,
    );
    return res.data;
  },

  async createSemester(
    tenantId: string,
    institutionId: string,
    programYearId: string,
    payload: CreateSemesterPayload,
  ): Promise<SemesterItem> {
    const res = await api.post<SemesterItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/program-years/${programYearId}/semesters`,
      payload,
    );
    return res.data;
  },

  async updateSchoolClass(
    tenantId: string,
    institutionId: string,
    classId: string,
    rowVersion: number,
    payload: CreateSchoolClassPayload,
  ): Promise<SchoolClassItem> {
    const res = await api.put<SchoolClassItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/classes/${classId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async archiveSchoolClass(
    tenantId: string,
    institutionId: string,
    classId: string,
    rowVersion: number,
  ): Promise<void> {
    await api.delete(`/api/tenants/${tenantId}/institutions/${institutionId}/classes/${classId}`, {
      headers: { "If-Match": `"${rowVersion}"` },
    });
  },

  /** Who is class teacher of each section today (one row per section that has one). */
  async listClassTeachers(tenantId: string, institutionId: string): Promise<CurrentClassTeacherItem[]> {
    const res = await api.get<CurrentClassTeacherItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/class-teachers`,
    );
    return res.data;
  },

  async listSchoolClasses(tenantId: string, institutionId: string): Promise<SchoolClassItem[]> {
    return listOrTeachingFallback(
      tenantId,
      institutionId,
      async () =>
        (
          await api.get<SchoolClassItem[]>(
            `/api/tenants/${tenantId}/institutions/${institutionId}/classes`,
          )
        ).data,
      (lookup) => lookup.classes,
    );
  },

  async createSchoolClass(
    tenantId: string,
    institutionId: string,
    payload: CreateSchoolClassPayload,
  ): Promise<SchoolClassItem> {
    const res = await api.post<SchoolClassItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/classes`,
      payload,
    );
    return res.data;
  },

  async updateSection(
    tenantId: string,
    institutionId: string,
    sectionId: string,
    rowVersion: number,
    payload: CreateSectionPayload & { semesterId?: string | null },
  ): Promise<SectionItem> {
    const res = await api.put<SectionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/sections/${sectionId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async archiveSection(
    tenantId: string,
    institutionId: string,
    sectionId: string,
    rowVersion: number,
  ): Promise<void> {
    await api.delete(
      `/api/tenants/${tenantId}/institutions/${institutionId}/sections/${sectionId}`,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
  },

  async listSubjects(tenantId: string, institutionId: string): Promise<SubjectItem[]> {
    return listOrTeachingFallback(
      tenantId,
      institutionId,
      async () =>
        (
          await api.get<SubjectItem[]>(
            `/api/tenants/${tenantId}/institutions/${institutionId}/subjects`,
          )
        ).data,
      (lookup) => lookup.subjects,
    );
  },

  async createSubject(
    tenantId: string,
    institutionId: string,
    payload: { subjectCode: string; subjectName: string; credits?: number; isElective?: boolean },
  ): Promise<SubjectItem> {
    const res = await api.post<SubjectItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/subjects`,
      payload,
    );
    return res.data;
  },

  /** Edit a subject. 409 DUPLICATE_SUBJECT_CODE / DUPLICATE_SUBJECT_NAME (keyed to the field) or VERSION_CONFLICT. */
  async updateSubject(
    tenantId: string,
    institutionId: string,
    subjectId: string,
    rowVersion: number,
    payload: SubjectPayload,
  ): Promise<SubjectItem> {
    const res = await api.put<SubjectItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/subjects/${subjectId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  /** Archive (never delete). 409 SUBJECT_IN_USE while a class still teaches it this year. */
  async archiveSubject(
    tenantId: string,
    institutionId: string,
    subjectId: string,
    rowVersion: number,
  ): Promise<SubjectItem> {
    const res = await api.post<SubjectItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/subjects/${subjectId}/archive`,
      null,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async restoreSubject(
    tenantId: string,
    institutionId: string,
    subjectId: string,
    rowVersion: number,
  ): Promise<SubjectItem> {
    const res = await api.post<SubjectItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/subjects/${subjectId}/restore`,
      null,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },

  async createCourseOffering(
    tenantId: string,
    institutionId: string,
    payload: {
      subjectId: string;
      academicSessionId: string;
      classId?: string;
      semesterId?: string;
    },
  ): Promise<CourseOfferingItem> {
    const res = await api.post<CourseOfferingItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/course-offerings`,
      payload,
    );
    return res.data;
  },

  /** Takes a subject out of a class. 409 OFFERING_IN_USE once exams, marks or teachers use it. */
  async removeCourseOffering(tenantId: string, institutionId: string, courseOfferingId: string, rowVersion: number): Promise<void> {
    await api.delete(`/api/tenants/${tenantId}/institutions/${institutionId}/course-offerings/${courseOfferingId}`, {
      headers: { "If-Match": `"${rowVersion}"` },
    });
  },

  async listCourseOfferings(
    tenantId: string,
    institutionId: string,
    academicSessionId?: string,
  ): Promise<CourseOfferingItem[]> {
    return listOrTeachingFallback(
      tenantId,
      institutionId,
      async () =>
        (
          await api.get<CourseOfferingItem[]>(
            `/api/tenants/${tenantId}/institutions/${institutionId}/course-offerings`,
            { params: academicSessionId ? { academicSessionId } : {} },
          )
        ).data,
      (lookup) => lookup.courseOfferings,
    );
  },

  /**
   * Names only, for labelling every period on the Timetable (QA-055). Returns null when the caller may not see
   * the timetable or the call fails, so the page keeps its normal lists.
   */
  async timetableLabels(tenantId: string, institutionId: string): Promise<TeachingLookup | null> {
    try {
      const res = await api.get<TeachingLookup>(
        `/api/tenants/${tenantId}/institutions/${institutionId}/timetable-labels`,
      );
      return res.data;
    } catch {
      return null;
    }
  },

  async listSections(tenantId: string, institutionId: string): Promise<SectionItem[]> {
    return listOrTeachingFallback(
      tenantId,
      institutionId,
      async () =>
        (
          await api.get<SectionItem[]>(
            `/api/tenants/${tenantId}/institutions/${institutionId}/sections`,
          )
        ).data,
      (lookup) => lookup.sections,
    );
  },

  async createSection(
    tenantId: string,
    institutionId: string,
    payload: CreateSectionPayload,
  ): Promise<SectionItem> {
    const res = await api.post<SectionItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/sections`,
      payload,
    );
    return res.data;
  },

  async listAcademicSessions(
    tenantId: string,
    institutionId?: string,
  ): Promise<AcademicSessionItem[]> {
    const res = await api.get<AcademicSessionItem[]>(`/api/tenants/${tenantId}/academic-sessions`, {
      params: institutionId ? { institutionId } : {},
    });
    return res.data;
  },

  /** Start (PLANNED -> ACTIVE), close (ACTIVE -> CLOSED) or reopen (CLOSED -> ACTIVE, reason required) a year. */
  async changeAcademicSessionStatus(
    tenantId: string,
    academicSessionId: string,
    status: "ACTIVE" | "CLOSED",
    reason?: string,
  ): Promise<AcademicSessionItem> {
    const res = await api.post<AcademicSessionItem>(
      `/api/tenants/${tenantId}/academic-sessions/${encodeURIComponent(academicSessionId)}/status`,
      { status, reason: reason?.trim() || undefined },
    );
    return res.data;
  },

  async createAcademicSession(
    tenantId: string,
    payload: CreateAcademicSessionPayload,
  ): Promise<AcademicSessionItem> {
    const res = await api.post<AcademicSessionItem>(
      `/api/tenants/${tenantId}/academic-sessions`,
      payload,
    );
    return res.data;
  },

  async listMasterCalendarEvents(
    tenantId: string,
    academicSessionId?: string,
  ): Promise<MasterCalendarEventItem[]> {
    const res = await api.get<MasterCalendarEventItem[]>(
      `/api/tenants/${tenantId}/master-calendar-events`,
      { params: academicSessionId ? { academicSessionId } : {} },
    );
    return res.data;
  },

  async createMasterCalendarEvent(
    tenantId: string,
    payload: CreateMasterCalendarEventPayload,
  ): Promise<MasterCalendarEventItem> {
    const res = await api.post<MasterCalendarEventItem>(
      `/api/tenants/${tenantId}/master-calendar-events`,
      payload,
    );
    return res.data;
  },

  async getCalendarFeed(tenantId: string, institutionId: string, from: string, to: string): Promise<CalendarFeed> {
    const res = await api.get<CalendarFeed>(`/api/tenants/${tenantId}/calendar-feed`, {
      params: { institutionId, from, to },
    });
    return res.data;
  },

  async addCalendarEvent(tenantId: string, payload: LocalCalendarEventPayload) {
    const res = await api.post(`/api/tenants/${tenantId}/calendar-events`, payload);
    return res.data;
  },

  async updateCalendarEvent(tenantId: string, eventId: string, payload: LocalCalendarEventPayload) {
    const res = await api.put(`/api/tenants/${tenantId}/calendar-events/${eventId}`, payload);
    return res.data;
  },

  async deleteCalendarEvent(tenantId: string, eventId: string): Promise<void> {
    await api.delete(`/api/tenants/${tenantId}/calendar-events/${eventId}`);
  },

  async listWeeklyOff(tenantId: string, institutionId: string): Promise<WeeklyOffRuleItem[]> {
    const res = await api.get<WeeklyOffRuleItem[]>(`/api/tenants/${tenantId}/weekly-off-rules`, {
      params: { institutionId },
    });
    return res.data;
  },

  async addWeeklyOff(tenantId: string, payload: WeeklyOffRulePayload): Promise<WeeklyOffRuleItem> {
    const res = await api.post<WeeklyOffRuleItem>(`/api/tenants/${tenantId}/weekly-off-rules`, payload);
    return res.data;
  },

  async updateWeeklyOff(tenantId: string, ruleId: string, payload: WeeklyOffRulePayload): Promise<WeeklyOffRuleItem> {
    const res = await api.put<WeeklyOffRuleItem>(`/api/tenants/${tenantId}/weekly-off-rules/${ruleId}`, payload);
    return res.data;
  },

  async deleteWeeklyOff(tenantId: string, ruleId: string): Promise<void> {
    await api.delete(`/api/tenants/${tenantId}/weekly-off-rules/${ruleId}`);
  },

  async getSetupStatus(tenantId: string, institutionId: string): Promise<SetupStatus> {
    const res = await api.get<SetupStatus>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/setup-status`,
    );
    return res.data;
  },

  async listPeriodStructures(
    tenantId: string,
    institutionId: string,
  ): Promise<PeriodStructureItem[]> {
    const res = await api.get<PeriodStructureItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures`,
    );
    return res.data;
  },
  async createPeriodStructure(
    tenantId: string,
    institutionId: string,
    payload: PeriodStructurePayload,
  ): Promise<PeriodStructureItem> {
    const res = await api.post<PeriodStructureItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures`,
      payload,
    );
    return res.data;
  },
  async updatePeriodStructure(
    tenantId: string,
    institutionId: string,
    structureId: string,
    payload: PeriodStructurePayload,
  ): Promise<PeriodStructureItem> {
    const res = await api.put<PeriodStructureItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures/${structureId}`,
      payload,
    );
    return res.data;
  },
  async getPeriodTemplate(
    tenantId: string,
    institutionId: string,
    template: string,
  ): Promise<PeriodStructureSlot[]> {
    const res = await api.get<PeriodStructureSlot[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures/templates/${template}`,
    );
    return res.data;
  },
  async previewPeriodStructureCopy(
    tenantId: string,
    institutionId: string,
    targetAcademicSessionId: string,
  ): Promise<PeriodStructureCopyPlan> {
    const res = await api.get<PeriodStructureCopyPlan>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures/copy-preview`,
      { params: { targetAcademicSessionId } },
    );
    return res.data;
  },
  async copyPreviousYearPeriodStructures(
    tenantId: string,
    institutionId: string,
    targetAcademicSessionId: string,
  ): Promise<PeriodStructureCopyPlan> {
    const res = await api.post<PeriodStructureCopyPlan>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/period-structures/copy`,
      null,
      { params: { targetAcademicSessionId } },
    );
    return res.data;
  },
  async listRooms(tenantId: string, institutionId: string): Promise<RoomItem[]> {
    const res = await api.get<RoomItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/rooms`,
    );
    return res.data;
  },
  async createRoom(
    tenantId: string,
    institutionId: string,
    payload: { name: string; kind: RoomItem["kind"]; capacity?: number | null },
  ): Promise<RoomItem> {
    const res = await api.post<RoomItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/rooms`,
      payload,
    );
    return res.data;
  },
  /** Many rooms in one call: all are saved, or none (the error lists each room to fix). */
  async createRoomsBulk(
    tenantId: string,
    institutionId: string,
    rooms: { name: string; kind: RoomItem["kind"]; capacity: number | null }[],
  ): Promise<RoomItem[]> {
    const res = await api.post<RoomItem[]>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/rooms/bulk`,
      { rooms },
    );
    return res.data;
  },
  async setRoomStatus(
    tenantId: string,
    institutionId: string,
    roomId: string,
    status: RoomItem["status"],
    rowVersion?: number,
  ): Promise<void> {
    await api.patch(
      `/api/tenants/${tenantId}/institutions/${institutionId}/rooms/${roomId}/status`,
      { status },
      rowVersion ? { headers: { "If-Match": `"${rowVersion}"` } } : undefined,
    );
  },
  /** Edit a room. 409 DUPLICATE_ROOM_NAME (keyed to "name") or VERSION_CONFLICT. */
  async updateRoom(
    tenantId: string,
    institutionId: string,
    roomId: string,
    rowVersion: number,
    payload: { name: string; kind: RoomItem["kind"]; capacity: number | null },
  ): Promise<RoomItem> {
    const res = await api.put<RoomItem>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/rooms/${roomId}`,
      payload,
      { headers: { "If-Match": `"${rowVersion}"` } },
    );
    return res.data;
  },
};
