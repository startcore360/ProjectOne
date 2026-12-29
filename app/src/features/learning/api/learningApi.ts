import api from "../../../services/axios";

/** Mirrors StudyMaterialService and SyllabusService on the server. */
export type StudyMaterial = {
  id: string;
  title: string;
  description: string | null;
  fileId: string;
  fileName: string;
  fileReady: boolean;
  /** The file failed the security check and can never be opened. */
  fileRefused?: boolean;
  subjectName: string;
  audience: string;
  uploadedBy: string;
  uploadedByName: string | null;
  createdAt: string;
  version: number;
};

export type StudyMaterialList = { items: StudyMaterial[]; canUpload: boolean; canOpen: boolean };

export type MaterialChoice = {
  courseOfferingId: string;
  sectionId: string | null;
  subjectGroupId: string | null;
  subjectName: string;
  audience: string;
};

export type Syllabus = {
  id: string;
  subjectId: string;
  subjectName: string;
  subjectCode: string | null;
  academicSessionId: string | null;
  academicSessionName: string | null;
  versionNo: number;
  contentText: string | null;
  fileId: string | null;
  fileName: string | null;
  fileReady: boolean | null;
  fileRefused?: boolean | null;
  status: "DRAFT" | "PUBLISHED" | "SUPERSEDED";
  updatedAt: string;
  version: number;
};

export type SyllabusSubject = {
  subjectId: string;
  subjectName: string;
  subjectCode: string | null;
};

export type SyllabusList = {
  items: Syllabus[];
  canManage: boolean;
  canOpen: boolean;
  subjects: SyllabusSubject[];
  /** Open academic years in which this institution teaches. */
  years?: { academicSessionId: string; sessionLabel: string }[];
};

export const MAX_FILE_BYTES = 10 * 1024 * 1024;
export const ACCEPTED_FILES = ".pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.jpg,.jpeg,.png,.txt";

const base = (tenantId: string) => `/api/tenants/${tenantId}`;
const ifMatch = (version: number) => ({ headers: { "If-Match": `"${version}"` } });

async function uploadFile(
  tenantId: string,
  institutionId: string,
  purpose: "STUDY_MATERIAL" | "SYLLABUS",
  file: File,
) {
  const form = new FormData();
  form.append("file", file);
  form.append("purpose", purpose);
  form.append("institutionId", institutionId);
  const { data } = await api.post<{ fileId: string }>(`${base(tenantId)}/files`, form);
  return data.fileId;
}

async function saveFile(tenantId: string, fileId: string, fileName: string) {
  const { data } = await api.get<Blob>(`${base(tenantId)}/files/${fileId}/download`, {
    responseType: "blob",
  });
  const url = URL.createObjectURL(data);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
}

export const learningApi = {
  uploadFile,
  saveFile,
  listMaterials: (tenantId: string, institutionId: string) =>
    api
      .get<StudyMaterialList>(`${base(tenantId)}/study-materials`, { params: { institutionId } })
      .then((r) => r.data),
  materialChoices: (tenantId: string, institutionId: string) =>
    api
      .get<MaterialChoice[]>(`${base(tenantId)}/study-materials/choices`, {
        params: { institutionId },
      })
      .then((r) => r.data),
  createMaterial: (
    tenantId: string,
    body: {
      institutionId: string;
      courseOfferingId: string;
      sectionId: string | null;
      subjectGroupId: string | null;
      title: string;
      description: string;
      fileId: string;
    },
  ) => api.post(`${base(tenantId)}/study-materials`, body),
  archiveMaterial: (tenantId: string, id: string, version: number) =>
    api.post(`${base(tenantId)}/study-materials/${id}/archive`, undefined, ifMatch(version)),
  listSyllabi: (tenantId: string, institutionId: string) =>
    api
      .get<SyllabusList>(`${base(tenantId)}/syllabi`, { params: { institutionId } })
      .then((r) => r.data),
  createSyllabus: (
    tenantId: string,
    body: {
      institutionId: string;
      subjectId: string;
      academicSessionId: string | null;
      contentText: string;
      fileId: string | null;
    },
  ) => api.post(`${base(tenantId)}/syllabi`, body),
  updateSyllabus: (
    tenantId: string,
    id: string,
    version: number,
    body: { contentText: string; fileId: string | null },
  ) => api.put(`${base(tenantId)}/syllabi/${id}`, body, ifMatch(version)),
  publishSyllabus: (tenantId: string, id: string, version: number) =>
    api.post(`${base(tenantId)}/syllabi/${id}/publication`, undefined, ifMatch(version)),
};
