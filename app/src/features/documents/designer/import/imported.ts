import type { Design, DesignField, DesignItem, DesignKind } from "../designTypes";
import { PAGE_SIZES } from "../designModel";

/** A design made from an uploaded file. Pictures inside it are not saved yet: `pictures` says which item gets which file. */
export type Imported = {
  design: Design;
  pictures: { side: "front" | "back"; id: string | null; file: File }[];
  /** What the person should check, in plain words. */
  notes: string[];
};

/** Pictures a design can ask for by name, next to the details of the person. */
export const PICTURE_NAMES = [
  { key: "photo", label: "Photo of the person" }, { key: "logo", label: "School logo" }, { key: "qrCode", label: "QR code" },
  { key: "barcode", label: "Barcode" }, { key: "signature", label: "Signature" },
] as const;
export type PictureName = (typeof PICTURE_NAMES)[number]["key"];

export const mm = (value: number) => Math.round(value * 100) / 100;
export const hex = (r: number, g: number, b: number) => `#${[r, g, b].map((part) => Math.round(Math.max(0, Math.min(255, part))).toString(16).padStart(2, "0")).join("").toUpperCase()}`;

/** The paper whose shape is closest; an unusual shape keeps its own proportions. */
export function paperFor(kind: DesignKind, width: number, height: number): { width: number; height: number } {
  const shape = width / height;
  const off = (paper: { width: number; height: number }) => Math.abs(Math.log(paper.width / paper.height / shape));
  const best = [...PAGE_SIZES[kind]].sort((a, b) => off(a) - off(b))[0];
  if (off(best) < 0.06) return { width: best.width, height: best.height };
  const long = kind === "ID_CARD" ? 85.6 : 297;
  const size = shape > 1 ? { width: long, height: long / shape } : { width: long * shape, height: long };
  return { width: mm(Math.max(30, size.width)), height: mm(Math.max(30, size.height)) };
}

/** The item for a picture name. Codes get the smallest size a scanner can read. */
export function pictureItem(name: PictureName, box: { x: number; y: number; w: number; h: number }, kind: DesignKind, page: { width: number; height: number }): { item: Omit<DesignItem, "id">; grown: boolean } {
  const place = { x: mm(box.x), y: mm(box.y), w: mm(Math.max(1, box.w)), h: mm(Math.max(1, box.h)) };
  if (name === "photo") return { item: { type: "PHOTO", name: "Photo", ...place, fit: "cover" }, grown: false };
  if (name === "logo") return { item: { type: "LOGO", name: "Logo", ...place, logoStyle: "outlined", color: "#0F172A" }, grown: false };
  if (name === "signature") return { item: { type: "IMAGE", name: "Signature", ...place, fit: "contain" }, grown: false };
  const middle = { x: box.x + box.w / 2, y: box.y + box.h / 2 };
  if (name === "qrCode") {
    const side = Math.max(12, Math.min(box.w, box.h));
    return { item: { type: "QR", name: "QR code", ...keepInside(middle, side, side, page), padding: 0.6 }, grown: side > Math.min(box.w, box.h) + 0.5 };
  }
  const upright = box.h > box.w, least = kind === "CERTIFICATE" ? 66 : 36;
  const long = Math.max(least, box.w, box.h), thick = Math.max(6, Math.min(box.w, box.h));
  const seen = keepInside(middle, upright ? thick : long, upright ? long : thick, page);
  // An upright barcode is a lying one, turned around its middle.
  const item = upright ? { x: mm(seen.x + seen.w / 2 - long / 2), y: mm(seen.y + seen.h / 2 - thick / 2), w: mm(long), h: mm(thick), rotation: 90 } : seen;
  return { item: { type: "BARCODE", name: "Barcode", ...item }, grown: long > Math.max(box.w, box.h) + 0.5 };
}

function keepInside(middle: { x: number; y: number }, w: number, h: number, page: { width: number; height: number }) {
  const at = (value: number, size: number, room: number) => mm(Math.max(1, Math.min(value - size / 2, room - size - 1)));
  return { x: at(middle.x, w, page.width), y: at(middle.y, h, page.height), w: mm(w), h: mm(h) };
}

/** How many letters must change to turn one word into the other. */
function distance(a: string, b: string): number {
  let row = Array.from({ length: b.length + 1 }, (_, index) => index);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) next[j] = Math.min(row[j] + 1, next[j - 1] + 1, row[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    row = next;
  }
  return row[b.length];
}

/** The detail a word stands for: exact, or the nearest one when it is only misspelled. */
export function nearestDetail(word: string, fields: DesignField[]): { key: string; exact: boolean } | null {
  const plain = (value: string) => value.toLowerCase().replace(/[^a-z]/g, "");
  const names = [...fields.map((field) => ({ key: field.key, word: plain(field.key) })), ...fields.map((field) => ({ key: field.key, word: plain(field.label) })),
    ...PICTURE_NAMES.map((entry) => ({ key: entry.key as string, word: plain(entry.key) })), { key: "qrCode", word: "qr" }, { key: "fullName", word: "name" },
    { key: "institutionName", word: "schoolname" }, { key: "institutionName", word: "collegename" }, { key: "classSection", word: "class" }, { key: "rollNumber", word: "rollno" }, { key: "dateOfBirth", word: "dob" }, { key: "expiryDate", word: "validtill" }];
  const exact = names.find((entry) => entry.key === word);
  if (exact) return { key: exact.key, exact: true };
  const asked = plain(word);
  if (!asked) return null;
  const best = names.map((entry) => ({ key: entry.key, off: distance(asked, entry.word) })).sort((a, b) => a.off - b.off)[0];
  return best && best.off <= Math.min(3, Math.floor(asked.length / 3)) ? { key: best.key, exact: false } : null;
}
