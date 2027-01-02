import api from "./axios";

export type PhotoOf = "students" | "staff";
const root = (tenantId: string, person: PhotoOf, profileId: string) => `/tenants/${tenantId}/photos/${person}/${profileId}`;

export const personPhotoApi = {
  /** The photo, or null when this person has none. */
  get: (tenantId: string, person: PhotoOf, profileId: string) =>
    api.get<Blob>(root(tenantId, person, profileId), { responseType: "blob" }).then((r) => (r.status === 204 || !r.data?.size ? null : r.data)),
  save: (tenantId: string, person: PhotoOf, profileId: string, file: Blob, name = "photo.jpg") => {
    const form = new FormData();
    form.append("file", file, name);
    return api.post<{ width: number; height: number }>(root(tenantId, person, profileId), form).then((r) => r.data);
  },
  remove: (tenantId: string, person: PhotoOf, profileId: string) => api.delete(root(tenantId, person, profileId)),
};

/** Phone photos are large. A card needs far less, so the picture is made smaller here first. Any problem: the file goes as it is. */
export async function smallerPhoto(file: File, longSide = 1200): Promise<Blob> {
  try {
    const picture = await createImageBitmap(file, { imageOrientation: "from-image" });
    const shrink = Math.min(1, longSide / Math.max(picture.width, picture.height));
    if (shrink === 1 && file.size < 1_000_000) { picture.close(); return file; }
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(picture.width * shrink); canvas.height = Math.round(picture.height * shrink);
    canvas.getContext("2d")!.drawImage(picture, 0, 0, canvas.width, canvas.height);
    picture.close();
    return await new Promise<Blob>((done) => canvas.toBlob((blob) => done(blob ?? file), "image/jpeg", 0.9));
  } catch { return file; }
}
