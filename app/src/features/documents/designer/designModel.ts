import type { Design, DesignField, DesignItem, DesignKind, DesignLibrary, DesignSide, SideName } from "./designTypes";

/** Pure changes to a design. Every function returns a new design, so undo is a list of old ones. */

const round = (value: number) => Math.round(value * 100) / 100;

export function newId(design: Design): string {
  const used = new Set([...design.front.elements, ...(design.back?.elements ?? [])].map((item) => item.id));
  let next = used.size + 1;
  while (used.has(`e${next}`)) next += 1;
  return `e${next}`;
}

export function changeSide(design: Design, side: SideName, change: (current: DesignSide) => DesignSide): Design {
  const current = design[side];
  return current ? { ...design, [side]: change(current) } : design;
}

export function changeItem(design: Design, side: SideName, id: string, values: Record<string, unknown>): Design {
  return changeSide(design, side, (current) => ({
    ...current,
    elements: current.elements.map((item) => {
      if (item.id !== id) return item;
      const next: DesignItem = { ...item, ...values };
      for (const key of ["x", "y", "w", "h"] as const) next[key] = round(next[key]);
      // undefined means "take this setting away", so it is not sent.
      for (const key of Object.keys(next)) if (next[key] === undefined) delete next[key];
      return next;
    }),
  }));
}

export function removeItem(design: Design, side: SideName, id: string): Design {
  return changeSide(design, side, (current) => ({ ...current, elements: current.elements.filter((item) => item.id !== id) }));
}

export function moveInFront(design: Design, side: SideName, id: string, where: "front" | "back"): Design {
  return changeSide(design, side, (current) => {
    const item = current.elements.find((entry) => entry.id === id);
    if (!item) return current;
    const others = current.elements.filter((entry) => entry.id !== id);
    return { ...current, elements: where === "front" ? [...others, item] : [item, ...others] };
  });
}

export function addItem(design: Design, side: SideName, item: Omit<DesignItem, "id">): { design: Design; id: string } {
  const id = newId(design);
  return { id, design: changeSide(design, side, (current) => ({ ...current, elements: [...current.elements, { ...item, id } as DesignItem] })) };
}

/** The topmost small thing under the pointer. A big frame or background never hides the text on top of or below it. */
export function itemAt(items: DesignItem[], x: number, y: number): DesignItem | undefined {
  return items
    .filter((item) => item.visible !== false && x >= item.x && x <= item.x + item.w && y >= item.y && y <= item.y + item.h)
    .map((item, order) => ({ item, order }))
    .sort((a, b) => a.item.w * a.item.h - b.item.w * b.item.h || b.order - a.order)[0]?.item;
}

export type Snap = { x: number; y: number; guides: { x?: number; y?: number } };

/** Pulls a dragged item to the page middle and to the edges and middles of other items when it is close. */
export function snap(design: Design, side: SideName, moving: DesignItem, x: number, y: number, reach: number): Snap {
  const others = (design[side]?.elements ?? []).filter((item) => item.id !== moving.id && item.visible !== false);
  const pull = (value: number, size: number, targets: number[]) => {
    let best: { shift: number; at: number } | null = null;
    for (const target of targets) {
      for (const point of [value, value + size / 2, value + size]) {
        const shift = target - point;
        if (Math.abs(shift) <= reach && (!best || Math.abs(shift) < Math.abs(best.shift))) best = { shift, at: target };
      }
    }
    return best;
  };
  const across = pull(x, moving.w, [design.page.width / 2, ...others.flatMap((item) => [item.x, item.x + item.w / 2, item.x + item.w])]);
  const down = pull(y, moving.h, [design.page.height / 2, ...others.flatMap((item) => [item.y, item.y + item.h / 2, item.y + item.h])]);
  return { x: x + (across?.shift ?? 0), y: y + (down?.shift ?? 0), guides: { x: across?.at, y: down?.at } };
}

const COLOUR_KEYS = ["fill", "color", "labelColor", "borderColor"] as const;

/** Real colours, not white, black or grey. */
function lively(colour: string): boolean {
  const parts = [1, 3, 5].map((at) => parseInt(colour.slice(at, at + 2), 16));
  return Math.max(...parts) - Math.min(...parts) > 45;
}

/** The colours used in the whole design: real colours first, then whites and greys; most used first. */
export function coloursOf(design: Design): string[] {
  const count = new Map<string, number>();
  const see = (value: unknown) => {
    if (typeof value === "string" && /^#[0-9a-f]{6}$/i.test(value)) count.set(value.toUpperCase(), (count.get(value.toUpperCase()) ?? 0) + 1);
  };
  for (const side of [design.front, design.back]) {
    if (!side) continue;
    for (const owner of [side, ...side.elements.filter((item) => item.visible !== false)]) {
      for (const key of COLOUR_KEYS) see(owner[key]);
      if (Array.isArray(owner.gradient)) owner.gradient.forEach(see);
    }
  }
  return [...count.entries()].sort((a, b) => Number(lively(b[0])) - Number(lively(a[0])) || b[1] - a[1]).map(([colour]) => colour);
}

/** Changes one colour everywhere it is used. */
export function swapColour(design: Design, from: string, to: string): Design {
  const same = (value: unknown) => typeof value === "string" && value.toUpperCase() === from.toUpperCase();
  const paint = <T extends Record<string, unknown>>(owner: T): T => {
    const next: Record<string, unknown> = { ...owner };
    for (const key of COLOUR_KEYS) if (same(next[key])) next[key] = to;
    if (Array.isArray(next.gradient)) next.gradient = next.gradient.map((value) => (same(value) ? to : value));
    return next as T;
  };
  const side = (current: DesignSide): DesignSide => ({ ...paint(current), elements: current.elements.map(paint) });
  return { ...design, front: side(design.front), back: design.back ? side(design.back) : null };
}

export type NewItem = "name" | "institution" | "text" | "detail" | "photo" | "logo" | "picture" | "signature" | "seal" | "qr" | "barcode" | "box" | "circle" | "line";

/** What each new item is called on the Add buttons. */
export const NEW_ITEMS: { id: NewItem; label: string; only?: DesignKind }[] = [
  { id: "name", label: "Person's name" }, { id: "institution", label: "School or college name" },
  { id: "text", label: "Words" }, { id: "detail", label: "Class, number or other detail" }, { id: "photo", label: "Photo" },
  { id: "logo", label: "Logo" }, { id: "signature", label: "Signature" }, { id: "seal", label: "Seal" },
  { id: "picture", label: "Picture" }, { id: "qr", label: "QR code" }, { id: "barcode", label: "Barcode" },
  { id: "box", label: "Box" }, { id: "circle", label: "Circle" }, { id: "line", label: "Line" },
];

// Printed colours, saved with the design. Paper does not follow the light or dark theme of the app.
const INK = "#0F172A", SOFT = "#475569", PALE = "#DCE5F0";

/** A new item in the middle of the page, sized for a card or for a certificate. */
export function makeItem(kind: NewItem, design: Design): Omit<DesignItem, "id"> {
  const big = design.kind === "CERTIFICATE";
  const s = big ? 2.4 : 1;
  const at = (w: number, h: number) => ({ x: round((design.page.width - w) / 2), y: round((design.page.height - h) / 2), w: round(w), h: round(h) });
  const words = { font: big ? "CLASSIC" : "MODERN", weight: "NORMAL", color: INK, align: "left", valign: "middle" };
  switch (kind) {
    case "name": return { type: "TEXT", name: "Full name", ...at(44 * s, 7 * s), ...words, weight: "BOLD", align: "center", text: "{{fullName}}", size: big ? 24 : 11 };
    case "institution": return { type: "TEXT", name: "Institution name", ...at(44 * s, 7 * s), ...words, weight: "BOLD", align: "center", text: "{{institutionName}}", size: big ? 20 : 9 };
    case "text": return { type: "TEXT", name: "Words", ...at(36 * s, 6 * s), ...words, text: "Type your words", size: big ? 14 : 8 };
    case "detail": return { type: "DETAIL", name: "Detail", ...at(26 * s, 7 * s), ...words, weight: "BOLD", field: "profileCode", label: "PROFILE CODE", size: big ? 14 : 8, labelSize: big ? 8 : 4.2, labelColor: SOFT };
    case "photo": return { type: "PHOTO", name: "Photo", ...at(20 * s * (big ? 0.6 : 1), 24 * s * (big ? 0.6 : 1)), fit: "cover", radius: 2 };
    case "logo": return { type: "LOGO", name: "Logo", ...at(8 * s, 9 * s), logoStyle: "outlined", color: INK };
    case "signature": return { type: "IMAGE", name: "Signature", ...at(24 * s, 7 * s), fit: "contain" };
    case "seal": return { type: "IMAGE", name: "Seal", ...at(13 * s, 13 * s), fit: "contain" };
    case "picture": return { type: "IMAGE", name: "Picture", ...at(20 * s, 14 * s), fit: "contain" };
    case "qr": return { type: "QR", name: "QR code", ...at(big ? 28 : 16, big ? 28 : 16), padding: 0.6 };
    case "barcode": return { type: "BARCODE", name: "Barcode", ...at(big ? 70 : 44, big ? 16 : 9) };
    case "circle": return { type: "SHAPE", name: "Circle", ...at(14 * s, 14 * s), shape: "ELLIPSE", fill: PALE };
    case "line": return { type: "SHAPE", name: "Line", ...at(36 * s, 1), shape: "LINE", borderColor: INK, borderWidth: 0.3 };
    default: return { type: "SHAPE", name: "Box", ...at(30 * s, 14 * s), shape: "RECT", fill: PALE, radius: 1.5 };
  }
}

/** Moves a new item to the first free place in the middle column, so new items do not lie on top of each other. */
export function freePlace(design: Design, side: SideName, item: Omit<DesignItem, "id">): Omit<DesignItem, "id"> {
  const { x, w, h } = item as DesignItem;
  const page = design.page.width * design.page.height;
  // Backgrounds and frames are meant to lie under other things.
  const taken = (design[side]?.elements ?? []).filter((entry) => entry.visible !== false && entry.w * entry.h < page * 0.4);
  const margin = design.page.height * 0.05;
  for (let y = margin; y + h <= design.page.height - margin; y += 1) {
    const hit = taken.some((entry) => x < entry.x + entry.w && x + w > entry.x && y < entry.y + entry.h + 1 && y + h + 1 > entry.y);
    if (!hit) return { ...item, y: round(y) };
  }
  // No free line in the middle: the place anywhere on the page where it covers the least, and never the name if that can be avoided.
  let best = item, least = Infinity;
  for (let top = margin; top + h <= design.page.height - 1; top += 1) for (let left = 1; left + w <= design.page.width - 1; left += 1) {
    let covered = Math.abs(left + w / 2 - design.page.width / 2) * 0.001;
    for (const entry of taken) {
      const wide = Math.min(left + w, entry.x + entry.w) - Math.max(left, entry.x), high = Math.min(top + h, entry.y + entry.h) - Math.max(top, entry.y);
      if (wide > 0 && high > 0) covered += wide * high * (detailsIn(entry).includes("fullName") ? 20 : entry.type === "SHAPE" ? 0.3 : 1);
    }
    if (covered < least) { least = covered; best = { ...item, x: round(left), y: round(top) }; }
  }
  return best;
}

/** True when a shown code lies on words, a photo or another code, so a scanner or a person could not read it. */
export function codeIsCovered(design: Design): boolean {
  return [design.front, design.back].some((side) => {
    const shown = (side?.elements ?? []).filter((item) => item.visible !== false && item.type !== "SHAPE" && item.w * item.h < design.page.width * design.page.height * 0.4);
    const area = (item: DesignItem) => Math.abs((Number(item.rotation ?? 0) % 180)) === 90 ? { x: item.x + item.w / 2 - item.h / 2, y: item.y + item.h / 2 - item.w / 2, w: item.h, h: item.w } : item;
    return shown.filter((item) => item.type === "QR" || item.type === "BARCODE").some((code) => shown.some((other) => {
      if (other === code) return false;
      const a = area(code), b = area(other), wide = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x), high = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
      return wide > 0.5 && high > 0.5 && wide * high > a.w * a.h * 0.04;
    }));
  });
}

/** An own design: a ready-made empty page in the chosen paper size. Things in the bottom right corner stay there. */
export function emptyPage(base: Design, width: number, height: number): Design {
  const dx = width - base.page.width, dy = height - base.page.height;
  return { ...base, page: { ...base.page, width, height },
    front: { ...base.front, elements: base.front.elements.map((item) => ({ ...item, x: round(item.x + dx), y: round(item.y + dy) })) } };
}

/** The back starts empty, in the same background colour as the front. */
export function addBack(design: Design): Design {
  return { ...design, back: { fill: design.front.fill ?? "#FFFFFF", elements: [] } };
}

export const FONTS = [
  { value: "MODERN", label: "Modern" }, { value: "CLEAN", label: "Clean" }, { value: "CLASSIC", label: "Classic" },
  { value: "ELEGANT", label: "Elegant" }, { value: "SCRIPT", label: "Handwriting" },
];

export const PAGE_SIZES: Record<DesignKind, { id: string; label: string; width: number; height: number }[]> = {
  ID_CARD: [
    { id: "card", label: "Card, upright (54 × 85.6 mm)", width: 54, height: 85.6 },
    { id: "card-wide", label: "Card, wide (85.6 × 54 mm)", width: 85.6, height: 54 },
    { id: "badge", label: "Large badge (86 × 124 mm)", width: 86, height: 124 },
  ],
  CERTIFICATE: [
    { id: "a4-wide", label: "A4, wide", width: 297, height: 210 }, { id: "a4", label: "A4, upright", width: 210, height: 297 },
    { id: "a5-wide", label: "A5, wide", width: 210, height: 148 }, { id: "a5", label: "A5, upright", width: 148, height: 210 },
  ],
};

export const svgAddress = (svg: string) => `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;

const both = (design: Design) => [...design.front.elements, ...(design.back?.elements ?? [])];

/** The details an item prints, by key. */
export function detailsIn(item: DesignItem): string[] {
  if (item.type === "DETAIL") return [String(item.field ?? "")];
  return item.type === "TEXT" ? [...String(item.text ?? "").matchAll(/\{\{\s*(\w+)\s*\}\}/g)].map((match) => match[1]) : [];
}

/** True when the front shows the person's name inside the page. Same rule as the server, which refuses to save without it. */
export function showsName(design: Design): boolean {
  const { width, height } = design.page;
  return design.front.elements.some((item) => {
    if (item.visible === false || Number(item.opacity ?? 1) < 0.5 || !detailsIn(item).includes("fullName")) return false;
    const turn = (Number(item.rotation ?? 0) * Math.PI) / 180, sin = Math.abs(Math.sin(turn)), cos = Math.abs(Math.cos(turn));
    const w = (item.w * cos + item.h * sin) / 2, h = (item.w * sin + item.h * cos) / 2, x = item.x + item.w / 2, y = item.y + item.h / 2;
    return x - w >= -0.5 && y - h >= -0.5 && x + w <= width + 0.5 && y + h <= height + 0.5;
  });
}

export type CodeChoice = "QR" | "BARCODE" | "BOTH" | "NONE";

export function codeChoice(design: Design): CodeChoice {
  const shown = (type: string) => both(design).some((item) => item.type === type && item.visible !== false);
  const qr = shown("QR"), barcode = shown("BARCODE");
  return qr && barcode ? "BOTH" : qr ? "QR" : barcode ? "BARCODE" : "NONE";
}

/** Shows the chosen codes. A code that is already there keeps its place; hidden ones come back; a new one goes to a free place. */
export function setCodes(design: Design, choice: CodeChoice): Design {
  let next = design;
  for (const type of ["QR", "BARCODE"] as const) {
    const wanted = choice === "BOTH" || choice === type;
    const has = both(next).some((item) => item.type === type);
    if (has) {
      const change = (side: DesignSide): DesignSide => ({ ...side, elements: side.elements.map((item) => {
        if (item.type !== type) return item;
        const { visible: _visible, ...rest } = item; void _visible;
        return (wanted ? rest : { ...item, visible: false }) as DesignItem;
      }) });
      next = { ...next, front: change(next.front), back: next.back ? change(next.back) : null };
    } else if (wanted) next = addItem(next, "front", freePlace(next, "front", makeItem(type === "QR" ? "qr" : "barcode", next))).design;
  }
  return next;
}

/** What an item says, without where it is or how it looks. */
const saying = (item: DesignItem) => JSON.stringify([item.type, item.text ?? null, item.field ?? null, item.label ?? null]);

/**
 * Students to staff, or bonafide to degree: words that came from a ready design are changed to the words of the same
 * ready design for the new choice. Words the user wrote are not touched. Returns the same design when nothing fits.
 */
export function matchChoice(design: Design, before: DesignLibrary, after: DesignLibrary): Design {
  const swap = new Map<string, Record<string, unknown>>();
  for (const old of before.designs) {
    const next = after.designs.find((entry) => entry.key === old.key);
    if (!next) continue;
    const from = both(JSON.parse(old.designJson) as Design), to = both(JSON.parse(next.designJson) as Design);
    if (from.length !== to.length) continue;
    from.forEach((item, index) => {
      if (saying(item) === saying(to[index])) return;
      const { text, field, label, name } = to[index];
      swap.set(saying(item), { text, field, label, name });
    });
  }
  let changed = false;
  const labels = new Map(after.fields.map((field) => [field.key, field.label])), known = new Set(labels.keys());
  // A detail that only the other kind of person has becomes its partner: the class of a student, the job of a staff member.
  const partner = (key: string) => (known.has(key) ? undefined : [["classSection", "designation"], ["rollNumber", "department"]].map(([a, b]) => (key === a ? b : key === b ? a : "")).find((other) => other && known.has(other)));
  const renamed: DesignItem[] = [], relabel = new Map<string, string>();
  const partners = (current: DesignSide): DesignSide => ({ ...current, elements: current.elements.map((item) => {
    if (swap.has(saying(item))) { const to = detailsIn({ ...item, ...swap.get(saying(item)) } as DesignItem)[0]; if (to && to !== detailsIn(item)[0]) { renamed.push(item); relabel.set(item.id, to); } return item; }
    const [key] = detailsIn(item), other = key && detailsIn(item).length === 1 ? partner(key) : undefined;
    if (!other || both(design).some((entry) => detailsIn(entry).includes(other))) return item;
    changed = true; renamed.push(item); relabel.set(item.id, other);
    return { ...item, name: labels.get(other) ?? item.name, ...(item.type === "DETAIL" ? { field: other, label: (labels.get(other) ?? "").toUpperCase() } : { text: String(item.text).replace(key, other) }) };
  }) });
  // "Class" printed as its own words before the detail, and titles such as "Student identity card".
  const [from, to] = after.fields.some((field) => field.key === "designation") && !known.has("rollNumber") ? [/\bstudents?('s)?\b/gi, "staff"] : known.has("rollNumber") ? [/\b(staff|employee|teacher)\b/gi, "student"] : [null, ""];
  const likeBefore = (old: string, next: string) => (old === old.toUpperCase() ? next.toUpperCase() : /^\p{Lu}/u.test(old) ? next.charAt(0).toUpperCase() + next.slice(1) : next);
  const titles = (current: DesignSide): DesignSide => ({ ...current, elements: current.elements.map((item) => {
    const words = String(item.text ?? "");
    if (item.type !== "TEXT" || detailsIn(item).length || words.trim().split(/\s+/).length > 6) return item;
    const value = renamed.find((entry) => entry.x > item.x && entry.x < item.x + design.page.width * 0.6 && Math.abs(entry.y + entry.h / 2 - item.y - item.h / 2) < Math.max(entry.h, item.h) * 0.5
      && !both(design).some((other) => other !== item && other !== entry && other.type !== "SHAPE" && other.x > item.x && other.x < entry.x && Math.abs(other.y + other.h / 2 - item.y - item.h / 2) < item.h * 0.5));
    const label = value && words.trim().split(/\s+/).length <= 3 ? labels.get(relabel.get(value.id)!) : undefined;
    const next = label ? likeBefore(words.replace(/[^\p{L}]/gu, ""), label) + (/\s*[:.]\s*$/.exec(words)?.[0].replace(".", "") ?? "") : from ? words.replace(from, (old) => likeBefore(old, to)) : words;
    if (next === words) return item;
    changed = true;
    // A longer label gets the room up to its detail, so it is not printed smaller.
    return { ...item, text: next, name: next.slice(0, 40), ...(label && value ? { w: Math.max(item.w, round(value.x - item.x - 0.4)) } : {}) };
  }) });
  const side = (current: DesignSide): DesignSide => ({ ...current, elements: titles(partners(current)).elements.map((item) => {
    const values = swap.get(saying(item));
    if (!values) return item;
    changed = true;
    const next = { ...item, ...values } as DesignItem;
    for (const key of Object.keys(next)) if (next[key] === undefined) delete next[key];
    return next;
  }) });
  const next = { ...design, front: side(design.front), back: design.back ? side(design.back) : null };
  return changed ? next : design;
}

/** Details on the page that this kind of person does not have, such as a roll number on a staff card. They print empty. */
export function wrongDetails(design: Design, fields: DesignField[]): string[] {
  const known = new Set(fields.map((field) => field.key));
  return [...new Set(both(design).filter((item) => item.visible !== false).flatMap(detailsIn))].filter((key) => key && !known.has(key));
}

const CHOICE_WORDS: Record<string, RegExp> = {
  STUDENT: /\b(staff|employee|teacher)\b/i, STAFF: /\bstudents?\b|^(class|grade|roll)\b/i,
  BONAFIDE: /\b(transfer certificate|conduct certificate|degree)\b/i, TRANSFER_CERTIFICATE: /\b(bonafide|conduct certificate|degree)\b/i,
  CONDUCT: /\b(bonafide|transfer certificate|degree)\b/i, DEGREE: /\b(bonafide|transfer certificate|conduct certificate)\b/i,
};
/** Takes away details nobody of this kind has, together with their label on the same line. */
export function removeWrongDetails(design: Design, fields: DesignField[]): Design {
  const known = new Set(fields.map((field) => field.key));
  const clean = (side: DesignSide): DesignSide => {
    const wrong = side.elements.filter((item) => detailsIn(item).length > 0 && detailsIn(item).every((key) => key && !known.has(key)));
    const label = (item: DesignItem) => item.type === "TEXT" && !detailsIn(item).length && String(item.text ?? "").trim().split(/\s+/).length <= 3
      && wrong.some((entry) => entry.type === "TEXT" && ((entry.x > item.x && Math.abs(entry.y + entry.h / 2 - item.y - item.h / 2) < item.h * 0.5
        && !side.elements.some((other) => !wrong.includes(other) && detailsIn(other).length > 0 && other.x > item.x && Math.abs(other.y + other.h / 2 - item.y - item.h / 2) < item.h * 0.5))
        || (Math.abs(entry.x - item.x) < 1 && entry.y > item.y && entry.y - item.y < item.h * 1.6)));
    return { ...side, elements: side.elements.filter((item) => !wrong.includes(item) && !label(item)) };
  };
  return { ...design, front: clean(design.front), back: design.back ? clean(design.back) : null };
}

/** Titles that speak of the other kind of person or certificate, such as "Student identity card" on a staff card. */
export function staleWords(design: Design, choice: string): string[] {
  const other = CHOICE_WORDS[choice];
  if (!other) return [];
  return [...new Set(both(design).filter((item) => item.visible !== false).map((item) => String(item.type === "DETAIL" ? item.label ?? "" : item.type === "TEXT" ? item.text ?? "" : "").replace(/\{\{[^}]*\}\}/g, "").trim())
    .filter((words) => words && words.split(/\s+/).length <= 6 && other.test(words)))];
}

/** "rollNumber" reads as "roll number". */
export const plainKey = (key: string) => key.replace(/([A-Z])/g, " $1").toLowerCase();
