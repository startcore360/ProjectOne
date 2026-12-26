import api from "../../../services/axios";
import type { DesignKind, DesignLibrary, DesignPreview, DesignRequest } from "./designTypes";

const root = (tenantId: string) => `/tenants/${tenantId}/documents/designs`;

export const designApi = {
  library: (tenantId: string, params: { institutionId: string; kind: DesignKind; holderType?: string; certificateType?: string }) =>
    api.get<DesignLibrary>(`${root(tenantId)}/library`, { params }).then((r) => r.data),
  preview: (tenantId: string, body: DesignRequest) =>
    api.post<DesignPreview>(`${root(tenantId)}/preview`, body).then((r) => r.data),
  samplePdf: (tenantId: string, body: DesignRequest) =>
    api.post<Blob>(`${root(tenantId)}/preview.pdf`, body, { responseType: "blob" }).then((r) => r.data),
  /** Is this file safe? The server scans it and forgets it. Rejects when it is not safe or cannot be checked. */
  checkFile: (tenantId: string, institutionId: string, kind: DesignKind, file: File) => {
    const form = new FormData();
    form.append("file", file);
    return api.post<{ kind: "HTML" | "PICTURE" }>(`${root(tenantId)}/check-file`, form, { params: { institutionId, kind } }).then((r) => r.data.kind);
  },
  /** A logo, signature, seal or background for a design. PNG or JPG only. */
  uploadPicture: (tenantId: string, institutionId: string, file: File) => {
    const form = new FormData();
    form.append("file", file);
    form.append("purpose", "BRANDING");
    form.append("institutionId", institutionId);
    return api.post<{ fileId: string; scanStatus: string }>(`/tenants/${tenantId}/files`, form).then(({ data }) => {
      // The server keeps a refused file locked away and says so here. It is not "still being checked".
      if (["INFECTED", "SCAN_FAILED"].includes(data.scanStatus)) throw new Error("This picture did not pass the safety check, so it was not used.");
      return data;
    });
  },
};
