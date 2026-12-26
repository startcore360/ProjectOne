import type { Design, DesignField, DesignItem, DesignKind } from "../designTypes";
import { addItem } from "../designModel";
import { hex, mm, pictureItem, type Imported } from "./imported";

/**
 * Makes a similar design from a picture of a finished card or certificate.
 *
 * Everything here runs on the person's own computer. The picture shows a sample person, so it is never saved as it is:
 * words, faces and codes become live places, colour areas become shapes, and only pieces the person marks as artwork
 * are kept as pictures.
 */
export type Point = { x: number; y: number };
export type Area = { x: number; y: number; w: number; h: number };
/** One thing found in the picture. `as`: "words" stays as it is, "picture" is cut out, "leave" is not used, or the name of a detail or picture place. */
export type Found = Area & { id: string; text: string; as: string; upright?: boolean; sure: boolean };
export type Flat = { canvas: HTMLCanvasElement; paper: { width: number; height: number } };

type NewItem = Pick<DesignItem, "type" | "name" | "x" | "y" | "w" | "h"> & Record<string, unknown>;
const MOST_SHAPES = 16;

const pen = (canvas: HTMLCanvasElement) => canvas.getContext("2d", { willReadFrequently: true })!;
export function makeCanvas(width: number, height: number): HTMLCanvasElement {
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(width)); canvas.height = Math.max(1, Math.round(height));
  return canvas;
}

/** Opens the picture, at most 2600 dots on its long side. */
export async function openPicture(file: File): Promise<HTMLCanvasElement> {
  const bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
  const shrink = Math.min(1, 2600 / Math.max(bitmap.width, bitmap.height));
  const canvas = makeCanvas(bitmap.width * shrink, bitmap.height * shrink);
  pen(canvas).drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  return canvas;
}

/** The numbers that map the paper (0..1, 0..1) onto the four marked corners, as seen by a camera. */
export function cornerMap(corners: Point[]): (u: number, v: number) => Point {
  const [p0, p1, p2, p3] = corners; // top left, top right, bottom right, bottom left
  const dx1 = p1.x - p2.x, dx2 = p3.x - p2.x, dx3 = p0.x - p1.x + p2.x - p3.x;
  const dy1 = p1.y - p2.y, dy2 = p3.y - p2.y, dy3 = p0.y - p1.y + p2.y - p3.y;
  const under = dx1 * dy2 - dx2 * dy1 || 1e-9;
  const g = (dx3 * dy2 - dx2 * dy3) / under, h = (dx1 * dy3 - dx3 * dy1) / under;
  const a = p1.x - p0.x + g * p1.x, b = p3.x - p0.x + h * p3.x, d = p1.y - p0.y + g * p1.y, e = p3.y - p0.y + h * p3.y;
  return (u, v) => { const w = g * u + h * v + 1; return { x: (a * u + b * v + p0.x) / w, y: (d * u + e * v + p0.y) / w }; };
}

/** Cuts the marked card out and makes it straight. */
export function flatten(source: HTMLCanvasElement, corners: Point[], paper: { width: number; height: number }): Flat {
  const long = Math.max(Math.hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y), Math.hypot(corners[3].x - corners[0].x, corners[3].y - corners[0].y));
  const scale = Math.max(1100, Math.min(1700, long)) / Math.max(paper.width, paper.height);
  const canvas = makeCanvas(paper.width * scale, paper.height * scale), map = cornerMap(corners);
  const from = pen(source).getImageData(0, 0, source.width, source.height), to = pen(canvas).createImageData(canvas.width, canvas.height);
  for (let y = 0; y < canvas.height; y++) {
    for (let x = 0; x < canvas.width; x++) {
      const p = map((x + 0.5) / canvas.width, (y + 0.5) / canvas.height);
      const sx = Math.max(0, Math.min(source.width - 1.001, p.x - 0.5)), sy = Math.max(0, Math.min(source.height - 1.001, p.y - 0.5));
      const x0 = Math.floor(sx), y0 = Math.floor(sy), fx = sx - x0, fy = sy - y0, at = (y0 * source.width + x0) * 4, down = source.width * 4, out = (y * canvas.width + x) * 4;
      for (let c = 0; c < 3; c++) {
        to.data[out + c] = (from.data[at + c] * (1 - fx) + from.data[at + 4 + c] * fx) * (1 - fy) + (from.data[at + down + c] * (1 - fx) + from.data[at + down + 4 + c] * fx) * fy;
      }
      to.data[out + 3] = 255;
    }
  }
  pen(canvas).putImageData(to, 0, 0);
  return { canvas, paper };
}

// ---- Words ----

type Word = { text: string; box: Area; sure: number };
export type Line = { words: Word[] };

const LABELS: [RegExp, string][] = [
  [/^(class|grade|std\.?|standard)( ?(&|and|\/|-) ?(sec(tion)?|div(ision)?)\.?)?$/i, "classSection"], [/^roll( ?(no|number|num))?\.?$/i, "rollNumber"],
  [/^(d\.? ?o\.? ?b\.?|date of birth|birth date|born)$/i, "dateOfBirth"], [/^blood( ?(group|grp|type))?\.?$/i, "bloodGroup"],
  [/^(adm(ission|n)?)\.? ?(no|number|id)?\.?$/i, "admissionNumber"], [/^((student|staff|emp(loyee)?|profile|sis)\.? ?)?(id|code)( ?(no|number|card))?\.?$/i, "profileCode"],
  [/^(card|serial|s\.?) ?(no|number)\.?$/i, "cardNumber"], [/^(academic|school)? ?(year|session)$/i, "academicYear"], [/^(valid|expir|exp\b)[a-z ]*(date|on|until|till|upto|up to|thru)?\.?$/i, "expiryDate"],
  [/^(date of issue|issued?( date| on)?|date)\.?$/i, "issueDate"], [/^(course|program(me)?|branch|stream)$/i, "program"], [/^dep(t|artment)\.?$/i, "department"],
  [/^(designation|post|position)$/i, "designation"], [/^(gender|sex)$/i, "gender"], [/^(e-?mail)( id)?$/i, "email"], [/^(phone|mobile|contact|ph|mob|tel)\.? ?(no|number)?\.?$/i, "phone"],
  [/^((father|mother|parent|guardian)('?s)?)( name)?$/i, "guardianName"], [/^emergency( contact)?( no| number)?$/i, "emergencyContact"], [/^(home |res(idential)?\.? )?address$/i, "address"],
  [/^((full|student|staff|employee|teacher)('?s)? )?name$/i, "fullName"], [/^(certificate|cert\.?) ?(no|number)\.?$/i, "certificateNumber"], [/^no\.?$/i, "certificateNumber"],
];
export function labelDetail(words: string): string | null {
  const plain = words.replace(/[:;|.\-–—\s]+$/, "").replace(/\s+/g, " ").trim();
  // The reader often takes the letter O for a zero, as in "D.0.B".
  const letterO = plain.replace(/0/g, "O");
  return LABELS.find(([pattern]) => pattern.test(plain) || pattern.test(letterO) || pattern.test(`${plain}.`))?.[1] ?? null;
}
const PLACE_WORDS = /\b(school|college|academy|university|vidyalaya?|institute|institution|vidya|mandir|convent|polytechnic|gurukul)\b/i;

const around = (boxes: Area[]): Area => {
  const x = Math.min(...boxes.map((box) => box.x)), y = Math.min(...boxes.map((box) => box.y));
  return { x, y, w: Math.max(...boxes.map((box) => box.x + box.w)) - x, h: Math.max(...boxes.map((box) => box.y + box.h)) - y };
};
const join = (words: Word[]) => words.map((word) => word.text).join(" ").replace(/\s+/g, " ").trim();
const letters = (text: string) => text.replace(/[^\p{L}]/gu, "");

/**
 * Decides what each piece of text is. Labels such as "Class" stay as words; what follows them becomes the live detail.
 * Anything that is only a guess is marked, and the person checks the whole list before it is used.
 */
export function understand(lines: Line[], kind: DesignKind, fields: DesignField[]): Found[] {
  const known = new Set(fields.map((field) => field.key));
  const found: Omit<Found, "id">[] = [];
  const add = (words: Word[], as: string, sure = true) => { if (words.length && join(words)) found.push({ ...around(words.map((word) => word.box)), text: join(words), as, sure }); };
  for (const line of lines) {
    // A wide gap means two separate pieces on one line, such as two columns.
    const groups: Word[][] = [];
    for (const word of line.words) {
      const last = groups.at(-1)?.at(-1);
      if (last && word.box.x - (last.box.x + last.box.w) < Math.max(word.box.h, last.box.h) * 1.6) groups.at(-1)!.push(word); else groups.push([word]);
    }
    for (let index = 0; index < groups.length; index++) {
      let words = groups[index];
      // "Class" ... ": IX - B": the label and its value were split by the gap.
      let label = 0, detail: string | null = null;
      for (let size = Math.min(4, words.length); size > 0 && !detail; size--) {
        detail = labelDetail(join(words.slice(0, size)));
        if (detail) label = size;
      }
      const next = groups[index + 1];
      if (detail && label === words.length && next) { words = [...words, ...next]; index++; }
      if (detail && words[label] && /^[:;|\-–.]+$/.test(words[label].text)) label++;
      const value = words.slice(label);
      if (detail && value.length && known.has(detail)) {
        // A bare "ID" or "Name" inside a longer sentence is not a label.
        add(words.slice(0, label), "words"); add(value, detail);
      } else add(words, "words", true);
    }
  }
  const height = (item: { h: number }) => item.h;
  // The school name: every big line near a word like "School".
  const school = found.find((item) => item.as === "words" && PLACE_WORDS.test(item.text) && item.text.split(" ").length <= 8);
  if (school && known.has("institutionName")) {
    const above = found.find((item) => item !== school && item.as === "words" && item.y < school.y && school.y - (item.y + item.h) < school.h * 1.2 && item.h > school.h * 0.8
      && item.x < school.x + school.w && item.x + item.w > school.x && letters(item.text).length > 2);
    const all = above ? [above, school] : [school];
    Object.assign(school, around(all), { text: all.map((item) => item.text).join(" "), as: "institutionName" });
    if (above) found.splice(found.indexOf(above), 1);
  }
  const date = /\b(19|20)\d\d(?: ?[-–/] ?| )((19|20)?\d\d)\b/;
  for (const item of found) {
    if (item.as !== "words") continue;
    if (/@\w+\./.test(item.text) || /\bwww\.|https?:/i.test(item.text)) continue; // the school's own address stays
    if (date.test(item.text) && item.text.replace(date, "").trim().length < 3 && known.has("academicYear")) item.as = "academicYear";
    else if (/\b\d{6}\b/.test(item.text) && /[,-]/.test(item.text) && item.text.length > 18 && known.has("institutionAddress")) { item.as = "institutionAddress"; item.sure = false; }
    else if (/^no\.? ?[A-Z]{2,}[-/ ]?\d/i.test(item.text) && kind === "CERTIFICATE") item.as = "certificateNumber";
  }
  // The person's name: big letters, two to five words, no digits, and not a title such as "Student identity card".
  if (!found.some((item) => item.as === "fullName")) {
    const title = /\b(card|identity|certificate|student|staff|principal|director|teacher|signature|year|session|valid|this|that|certify|learn|grow|issued|authori[sz]ed)\b/i;
    const names = found.filter((item) => item.as === "words" && !/\d/.test(item.text) && !title.test(item.text) && !PLACE_WORDS.test(item.text)
      && /^[\p{L}.' ]+$/u.test(item.text) && item.text.split(" ").length <= 5 && letters(item.text).length >= 4 && (!school || item.y > school.y + school.h));
    const best = names.sort((a, b) => height(b) - height(a))[0];
    if (best) { best.as = "fullName"; best.sure = false; }
  }
  return found.map((item, index) => ({ ...item, id: `f${index + 1}` }));
}

/** Reads the words with a program that runs here, in the browser. Its files come from our own server. */
export async function readWords(flat: HTMLCanvasElement, signal: AbortSignal, onProgress: (part: number) => void): Promise<Line[]> {
  const [{ createWorker, PSM }, worker, core, data] = await Promise.all([
    import("tesseract.js"), import("tesseract.js/dist/worker.min.js?url"), import("tesseract.js-core/tesseract-core-simd-lstm.wasm.js?url"),
    import("@tesseract.js-data/eng/4.0.0_best_int/eng.traineddata.gz?url")]);
  let half = 0;
  const at = (address: string) => new URL(address, location.href).href;
  // The reader adds "/eng.traineddata.gz" to the address it is given. After "?" that has no effect, so it gets our own file.
  const reader = await createWorker("eng", 1, {
    langPath: `${at(data.default)}?file=`,
    workerPath: at(worker.default), corePath: at(core.default), workerBlobURL: false, cacheMethod: "none", gzip: true,
    logger: (step) => { if (step.status === "recognizing text") onProgress((half + step.progress) / 2); },
  });
  const stop = () => void reader.terminate();
  signal.addEventListener("abort", stop);
  try {
    // Letters of 20 dots and more are read best, so a small card is made bigger first.
    const grow = Math.min(2, 2600 / Math.max(flat.width, flat.height)), big = makeCanvas(flat.width * grow, flat.height * grow);
    pen(big).drawImage(flat, 0, 0, big.width, big.height);
    await reader.setParameters({ tessedit_pageseg_mode: PSM.SPARSE_TEXT });
    const read = async (page: HTMLCanvasElement): Promise<Word[]> => ((await reader.recognize(page, {}, { blocks: true, text: false })).data.blocks ?? [])
      .flatMap((block) => block.paragraphs).flatMap((part) => part.lines).flatMap((line) => line.words)
      .map((word) => ({ text: word.text.trim(), sure: word.confidence, box: { x: word.bbox.x0 / grow, y: word.bbox.y0 / grow, w: (word.bbox.x1 - word.bbox.x0) / grow, h: (word.bbox.y1 - word.bbox.y0) / grow } }))
      .filter((word) => word.sure > 40 && /[\p{L}\p{N}:+]/u.test(word.text) && word.box.h > 4);
    // Read twice: as it is, and with every word dark on white. The second time finds light words on a dark band.
    const work = (async () => {
      const first = await read(big);
      half = 1;
      const second = (await read(darkWords(big))).filter((word) => word.sure > 65 && !first.some((other) => other.sure >= word.sure - 25 && overlap(other.box, word.box) > 0.3));
      const image = pen(flat).getImageData(0, 0, flat.width, flat.height);
      return [...first.filter((word) => !second.some((other) => overlap(other.box, word.box) > 0.3)), ...second].map((word) => ({ ...word, box: snug(image, word.box) }));
    })();
    const late = new Promise<never>((_, fail) => {
      window.setTimeout(() => fail(new Error("late")), 60_000);
      signal.addEventListener("abort", () => fail(new DOMException("Stopped", "AbortError")));
    });
    return toLines(await Promise.race([work, late]));
  } finally { signal.removeEventListener("abort", stop); await reader.terminate(); }
}

/** Cuts the box of a word down to its letters. On a colour band the reader often takes the edge of the band as part of the word. */
function snug(image: ImageData, box: Area): Area {
  const { data: d, width, height } = image, x0 = Math.max(0, Math.floor(box.x)), x1 = Math.min(width, Math.ceil(box.x + box.w)), y0 = Math.max(0, Math.floor(box.y) - 2), y1 = Math.min(height, Math.ceil(box.y + box.h) + 2);
  const parts: number[][] = [[], [], []];
  for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x += 2) for (let c = 0; c < 3; c++) parts[c].push(d[(y * width + x) * 4 + c]);
  if (parts[0].length < 20) return box;
  const ground = parts.map((values) => values.sort((a, b) => a - b)[Math.floor(values.length / 2)]);
  let best = [0, 0], from = -1;
  const full: boolean[] = [];
  for (let y = y0; y <= y1; y++) {
    let marks = 0;
    if (y < y1) for (let x = x0; x < x1; x++) { const at = (y * width + x) * 4; if (far(ground, [d[at], d[at + 1], d[at + 2]]) > 60) marks++; }
    if (y < y1) full.push(marks > (x1 - x0) * 0.9);
    const letters = y < y1 && marks > 0 && !full.at(-1);
    if (letters && from < 0) from = y;
    if (!letters && from >= 0) { if (y - from > best[1] - best[0]) best = [from, y]; from = -1; }
  }
  // Only when another colour runs along the whole top or bottom.
  if (!full.slice(0, 3).every(Boolean) && !full.slice(-3).every(Boolean)) return box;
  const h = best[1] - best[0];
  return h > box.h * 0.3 && h < box.h ? { ...box, y: best[0], h } : box;
}

/** Every letter dark on white, whatever its colours were: each dot is compared with the average around it. */
function darkWords(canvas: HTMLCanvasElement): HTMLCanvasElement {
  const { width, height } = canvas, next = makeCanvas(width, height), image = pen(canvas).getImageData(0, 0, width, height), d = image.data;
  const sums = new Float64Array((width + 1) * (height + 1)), light = new Float32Array(width * height), reach = Math.round(Math.max(width, height) / 45);
  for (let y = 0; y < height; y++) { let row = 0; for (let x = 0; x < width; x++) {
    const at = y * width + x; light[at] = d[at * 4] * 0.3 + d[at * 4 + 1] * 0.59 + d[at * 4 + 2] * 0.11;
    row += light[at]; sums[(y + 1) * (width + 1) + x + 1] = sums[y * (width + 1) + x + 1] + row;
  } }
  for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
    const x0 = Math.max(0, x - reach), x1 = Math.min(width, x + reach + 1), y0 = Math.max(0, y - reach), y1 = Math.min(height, y + reach + 1), at = y * width + x;
    const middle = (sums[y1 * (width + 1) + x1] - sums[y0 * (width + 1) + x1] - sums[y1 * (width + 1) + x0] + sums[y0 * (width + 1) + x0]) / ((x1 - x0) * (y1 - y0));
    const off = middle < 150 ? light[at] - middle : middle - light[at], value = Math.max(0, 255 - Math.max(0, off) * 2.2);
    d[at * 4] = d[at * 4 + 1] = d[at * 4 + 2] = value; d[at * 4 + 3] = 255;
  }
  pen(next).putImageData(image, 0, 0);
  return next;
}

/** Words at the same height make a line, read from left to right. */
export function toLines(words: Word[]): Line[] {
  const lines: { middle: number; h: number; words: Word[] }[] = [];
  for (const word of [...words].sort((a, b) => b.box.h - a.box.h)) {
    const middle = word.box.y + word.box.h / 2;
    const line = lines.find((entry) => Math.abs(entry.middle - middle) < entry.h * 0.45 && (word.box.h > entry.h * 0.45 || /^[:;.\-–+]+$/.test(word.text)));
    if (line) line.words.push(word); else lines.push({ middle, h: word.box.h, words: [word] });
  }
  // A mark above or below can stretch the box of one word; the others on the line show the right height.
  for (const line of lines) {
    const heights = line.words.map((word) => word.box.h).sort((a, b) => a - b), usual = heights[Math.floor((heights.length - 1) / 2)];
    const good = line.words.find((word) => word.box.h === usual)!;
    // Capital letters are all equally high; small letters are not.
    const most = line.words.every((word) => word.text === word.text.toUpperCase()) ? 1.25 : 1.8;
    line.words = line.words.map((word) => (word.box.h > usual * most && letters(word.text).length > 1 && word !== good ? { ...word, box: { ...word.box, y: good.box.y, h: usual } } : word));
  }
  // Two pieces of one word, such as "STU" and "DENT", are put together again.
  const whole = (words: Word[]) => words.sort((a, b) => a.box.x - b.box.x).reduce<Word[]>((done, word) => {
    const last = done.at(-1), gap = last ? word.box.x - (last.box.x + last.box.w) : Infinity;
    if (last && gap < Math.min(last.box.h, word.box.h) * 0.28 && letters(last.text).length > 1 && letters(word.text).length > 1) done[done.length - 1] = { text: last.text + word.text, sure: Math.min(last.sure, word.sure), box: around([last.box, word.box]) };
    else done.push(word);
    return done;
  }, []);
  return lines.map((line) => ({ words: whole(line.words) })).sort((a, b) => around(a.words.map((w) => w.box)).y - around(b.words.map((w) => w.box)).y);
}

// ---- Photo and codes ----

/** Guesses where the face photo and the QR code or barcode are. Works on small squares: photos have many colours, codes have many black and white steps. */
export function findPictures(flat: HTMLCanvasElement, lines: Line[]): Omit<Found, "id">[] {
  const { width, height } = flat, cell = Math.max(6, Math.round(Math.max(width, height) / 130)), columns = Math.floor(width / cell), rows = Math.floor(height / cell);
  const image = pen(flat).getImageData(0, 0, width, height).data;
  const words = lines.flatMap((line) => line.words).filter((word) => letters(word.text).length > 2 && word.sure > 75);
  const photo = new Uint8Array(columns * rows), code = new Uint8Array(columns * rows);
  for (let row = 0; row < rows; row++) for (let column = 0; column < columns; column++) {
    const seen = new Set<number>();
    let steps = 0, stepsDown = 0, grey = 0;
    for (let y = 0; y < cell; y++) for (let x = 0; x < cell; x++) {
      const at = ((row * cell + y) * width + column * cell + x) * 4, r = image[at], g = image[at + 1], b = image[at + 2];
      seen.add((r >> 4) << 8 | (g >> 4) << 4 | b >> 4);
      if (Math.max(r, g, b) - Math.min(r, g, b) < 40) grey++;
      if (x && Math.abs(g - image[at - 3]) > 70) steps++;
      if (y && Math.abs(g - image[at - width * 4 + 1]) > 70) stepsDown++;
    }
    const index = row * columns + column, cx = (column + 0.5) * cell, cy = (row + 0.5) * cell;
    if (words.some(({ box }) => cx > box.x - 2 && cx < box.x + box.w + 2 && cy > box.y - 2 && cy < box.y + box.h + 2)) continue;
    if (grey > cell * cell * 0.9 && Math.max(steps, stepsDown) > cell * 0.9) code[index] = 1;
    else if (seen.size > cell * 0.8) photo[index] = 1;
  }
  const page = width * height, result: Omit<Found, "id">[] = [];
  const codes = groups(spread(code, columns, rows, 1), columns, rows).map((group) => ({ ...scaled(group.box, cell), share: group.count / ((group.box.w * group.box.h) || 1) }))
    .filter((box) => box.w * box.h > page * 0.008 && box.w * box.h < page * 0.3 && box.share > 0.6).sort((a, b) => b.w * b.h - a.w * a.h)[0];
  if (codes) {
    const shape = codes.w / codes.h;
    const square = shape > 0.75 && shape < 1.35;
    if (square || shape > 2 || shape < 0.5) result.push({ x: codes.x, y: codes.y, w: codes.w, h: codes.h, text: "", as: square ? "qrCode" : "barcode", sure: false });
  }
  const free = (box: Area) => !result.some((other) => overlap(box, other) > 0.3);
  // A face first: a studio photo has a plain background, so only the face itself is sure to stand out.
  const bare = new Uint8Array(columns * rows);
  for (let row = 0; row < rows; row++) for (let column = 0; column < columns; column++)
    if (skin(image, width, { x: column * cell, y: row * cell, w: cell, h: cell }) > 0.6) bare[row * columns + column] = 1;
  const face = groups(spread(bare, columns, rows, 1), columns, rows).filter((group) => group.count > group.box.w * group.box.h * 0.35).map((group) => scaled(group.box, cell))
    .filter((box) => box.w * box.h > page * 0.006 && box.w * box.h < page * 0.2 && box.h / box.w > 0.8 && box.h / box.w < 2.4 && free(box)).sort((a, b) => b.w * b.h - a.w * a.h)[0];
  const busy = groups(spread(photo, columns, rows, 2), columns, rows).map((group) => ({ ...scaled(group.box, cell), share: group.count / ((group.box.w * group.box.h) || 1) }))
    .filter((box) => box.w / box.h > 0.5 && box.w / box.h < 1.6 && box.share > 0.4 && free(box));
  if (face) result.unshift({ ...aroundFace(image, width, height, face), text: "", as: "photo", sure: false });
  else {
    const large = busy.filter((box) => box.w * box.h > page * 0.03 && box.w * box.h < page * 0.4).sort((a, b) => b.w * b.h - a.w * a.h)[0];
    if (large) result.unshift({ ...tighten(image, width, height, large), text: "", as: "photo", sure: false });
  }
  const logo = logoAt(image, width, height, cell, lines).find(free);
  if (logo) result.push({ x: logo.x, y: logo.y, w: logo.w, h: logo.h, text: "", as: "logo", sure: false });
  return result;
}

const scaled = (box: Area, by: number): Area => ({ x: box.x * by, y: box.y * by, w: box.w * by, h: box.h * by });
function overlap(a: Area, b: Area): number {
  const w = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x), h = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
  return w > 0 && h > 0 ? (w * h) / Math.min(a.w * a.h, b.w * b.h) : 0;
}
/** How much of an area has the colours of a face, in any skin tone. Used only to tell a photo from a logo. */
function skin(image: Uint8ClampedArray, width: number, box: Area): number {
  let hits = 0, all = 0;
  for (let y = box.y; y < box.y + box.h; y += 3) for (let x = box.x; x < box.x + box.w; x += 3) {
    const at = (Math.round(y) * width + Math.round(x)) * 4, r = image[at], g = image[at + 1], b = image[at + 2], most = Math.max(r, g, b), least = Math.min(r, g, b);
    all++;
    if (r === most && b === least && most - least > 18 && most - least < 130 && g > r * 0.5 && g < r * 0.9 && most > 50) hits++;
  }
  return all ? hits / all : 0;
}
/** Places that may be a logo: something drawn in the upper part, about as wide as high, and not a word. */
function logoAt(image: Uint8ClampedArray, width: number, height: number, cell: number, lines: Line[]): Area[] {
  const columns = Math.floor(width / cell), rows = Math.floor((height * 0.45) / cell), count = new Map<number, number>();
  const key = (at: number) => (image[at] >> 4) << 8 | (image[at + 1] >> 4) << 4 | image[at + 2] >> 4;
  for (let y = 0; y < rows * cell; y += 3) for (let x = 0; x < width; x += 3) { const colour = key((y * width + x) * 4); count.set(colour, (count.get(colour) ?? 0) + 1); }
  const paper = [...count].sort((a, b) => b[1] - a[1])[0][0], ground = [(paper >> 8) * 16 + 8, (paper >> 4 & 15) * 16 + 8, (paper & 15) * 16 + 8];
  // Only lines that are clearly words are left out; a few letters inside a logo belong to it.
  const words = lines.map((line) => line.words.filter((word) => word.sure > 75 && letters(word.text).length > 2)).flat().map((word) => word.box);
  const drawn = new Uint8Array(columns * rows);
  for (let row = 0; row < rows; row++) for (let column = 0; column < columns; column++) {
    let marks = 0, all = 0;
    for (let y = 0; y < cell; y += 2) for (let x = 0; x < cell; x += 2) { const at = ((row * cell + y) * width + column * cell + x) * 4; all++; if (far(ground, [image[at], image[at + 1], image[at + 2]]) > 45) marks++; }
    const cx = (column + 0.5) * cell, cy = (row + 0.5) * cell;
    if (marks > all * 0.12 && !words.some((box) => cx > box.x - cell && cx < box.x + box.w + cell && cy > box.y - cell * 0.6 && cy < box.y + box.h + cell * 0.6)) drawn[row * columns + column] = 1;
  }
  return groups(drawn, columns, rows).map((group) => ({ ...scaled(group.box, cell), share: group.count / (group.box.w * group.box.h) }))
    .filter((box) => box.w * box.h > width * height * 0.005 && box.w * box.h < width * height * 0.13 && box.w / box.h > 0.55 && box.w / box.h < 1.8 && box.share > 0.35)
    .sort((a, b) => b.w * b.h - a.w * a.h).map(({ x, y, w, h }) => ({ x, y, w, h }));
}

/** The photo around a face: goes out from the face to the straight edges of the photo. Without a clear edge it takes the usual shape of a photo. */
function aroundFace(image: Uint8ClampedArray, width: number, height: number, face: Area): Area {
  const at = (x: number, y: number) => (Math.max(0, Math.min(height - 1, Math.round(y))) * width + Math.max(0, Math.min(width - 1, Math.round(x)))) * 4;
  // How much of a line is an edge. A photo's side is an edge along nearly its whole length; hair or a collar is not.
  const straight = (upright: boolean, position: number, from: number, to: number) => {
    let hits = 0, all = 0;
    for (let along = from; along < to; along += 2) {
      const a = upright ? at(position - 2, along) : at(along, position - 2), b = upright ? at(position + 2, along) : at(along, position + 2);
      if (Math.abs(image[a] - image[b]) + Math.abs(image[a + 1] - image[b + 1]) + Math.abs(image[a + 2] - image[b + 2]) > 36) hits++;
      all++;
    }
    return all ? hits / all : 0;
  };
  const find = (upright: boolean, start: number, step: 1 | -1, reach: number, from: number, to: number): number | null => {
    let best: number | null = null, most = 0.7;
    for (let off = 0; off < reach; off++) {
      const position = start + step * off;
      if (position < 2 || position > (upright ? width : height) - 3) break;
      const share = straight(upright, position, from, to);
      if (share > most) { most = share; best = position + step; }
    }
    return best;
  };
  const middle = face.x + face.w / 2, eyes = [face.y, face.y + face.h * 0.6] as const;
  let left = find(true, Math.round(face.x), -1, face.w * 1.6, ...eyes), right = find(true, Math.round(face.x + face.w), 1, face.w * 1.6, ...eyes);
  if (left === null && right !== null) left = 2 * middle - right;
  if (right === null && left !== null) right = 2 * middle - left;
  if (left === null || right === null) { left = middle - face.w; right = middle + face.w; }
  const w = right - left, sides = [left + w * 0.06, right - w * 0.06] as const;
  const top = find(false, Math.round(face.y), -1, face.h * 1.2, ...sides) ?? face.y - face.h * 0.45;
  const bottom = find(false, Math.round(face.y + face.h * 0.9), 1, Math.min(face.h * 1.5, w * 1.5), ...sides) ?? Math.max(face.y + face.h * 1.1, top + w * 1.12);
  const x = Math.max(0, left), y = Math.max(0, top);
  return { x, y, w: Math.min(width, right) - x, h: Math.min(height, bottom) - y };
}

/** Words that belong to a picture: letters inside a logo, or the number printed beside a barcode. They are taken away with it. */
export function tidy(pictures: Found[], words: Found[]): Found[] {
  const kept: Found[] = [], places = pictures.map((place) => ({ ...place }));
  for (const word of words) {
    const place = places.find((entry) => {
      const near = entry.as === "barcode" ? Math.min(entry.w, entry.h) * 0.5 : 2;
      return overlap(word, { x: entry.x - near, y: entry.y, w: entry.w + 2 * near, h: entry.h }) > 0.5;
    });
    if (!place) kept.push(word); else if (place.as === "barcode") Object.assign(place, around([place, word]));
  }
  return [...places, ...kept];
}

/** Grows a photo box until its border meets a clear edge, because plain photo backgrounds are not found as "photo". */
function tighten(image: Uint8ClampedArray, width: number, height: number, start: Area): Area {
  const box = { left: Math.round(start.x), top: Math.round(start.y), right: Math.round(start.x + start.w), bottom: Math.round(start.y + start.h) };
  const reach = Math.round(Math.max(start.w, start.h) * 0.25);
  const at = (x: number, y: number) => (Math.max(0, Math.min(height - 1, y)) * width + Math.max(0, Math.min(width - 1, x))) * 4;
  const edge = (upright: boolean, position: number) => {
    let total = 0, count = 0;
    const from = upright ? box.top : box.left, to = upright ? box.bottom : box.right;
    for (let along = from + (to - from) * 0.15; along < to - (to - from) * 0.15; along += 3) {
      const a = upright ? at(position - 1, Math.round(along)) : at(Math.round(along), position - 1), b = upright ? at(position + 1, Math.round(along)) : at(Math.round(along), position + 1);
      total += Math.min(120, Math.abs(image[a] - image[b]) + Math.abs(image[a + 1] - image[b + 1]) + Math.abs(image[a + 2] - image[b + 2])); count++;
    }
    return count ? total / count : 0;
  };
  const find = (upright: boolean, middle: number, low: number, high: number) => {
    let best = middle, most = 25;
    for (let position = Math.max(1, middle - low); position <= Math.min((upright ? width : height) - 2, middle + high); position++) {
      const strength = edge(upright, position);
      if (strength > most) { most = strength; best = position; }
    }
    return best;
  };
  const left = find(true, box.left, reach, 12), right = find(true, box.right, 12, reach), top = find(false, box.top, reach, 12), bottom = find(false, box.bottom, 12, reach);
  return { x: left, y: top, w: right - left, h: bottom - top };
}
function spread(map: Uint8Array, columns: number, rows: number, by: number): Uint8Array {
  const next = new Uint8Array(map.length);
  for (let y = 0; y < rows; y++) for (let x = 0; x < columns; x++) {
    if (!map[y * columns + x]) continue;
    for (let dy = -by; dy <= by; dy++) for (let dx = -by; dx <= by; dx++) if (y + dy >= 0 && y + dy < rows && x + dx >= 0 && x + dx < columns) next[(y + dy) * columns + x + dx] = 1;
  }
  // Take the added rim away again, so only gaps are closed.
  const back = new Uint8Array(map.length);
  for (let y = 0; y < rows; y++) for (let x = 0; x < columns; x++) {
    let all = 1;
    for (let dy = -by; dy <= by && all; dy++) for (let dx = -by; dx <= by; dx++) if (y + dy >= 0 && y + dy < rows && x + dx >= 0 && x + dx < columns && !next[(y + dy) * columns + x + dx]) { all = 0; break; }
    back[y * columns + x] = all;
  }
  return back;
}
type Group = { value: number; count: number; box: Area; cells: number[] };
/** Touching cells with the same value. Zero is skipped unless `all`. */
function groups(map: ArrayLike<number>, columns: number, rows: number, all = false): Group[] {
  const seen = new Uint8Array(columns * rows), result: Group[] = [], queue = new Int32Array(columns * rows);
  for (let start = 0; start < seen.length; start++) {
    if (seen[start] || (!map[start] && !all)) continue;
    let head = 0, tail = 0, left = columns, right = 0, top = rows, bottom = 0;
    const value = map[start];
    queue[tail++] = start; seen[start] = 1;
    while (head < tail) {
      const at = queue[head++], x = at % columns, y = (at - x) / columns;
      if (x < left) left = x; if (x > right) right = x; if (y < top) top = y; if (y > bottom) bottom = y;
      if (x > 0 && !seen[at - 1] && map[at - 1] === value) { seen[at - 1] = 1; queue[tail++] = at - 1; }
      if (x < columns - 1 && !seen[at + 1] && map[at + 1] === value) { seen[at + 1] = 1; queue[tail++] = at + 1; }
      if (y > 0 && !seen[at - columns] && map[at - columns] === value) { seen[at - columns] = 1; queue[tail++] = at - columns; }
      if (y < rows - 1 && !seen[at + columns] && map[at + columns] === value) { seen[at + columns] = 1; queue[tail++] = at + columns; }
    }
    result.push({ value, count: tail, box: { x: left, y: top, w: right - left + 1, h: bottom - top + 1 }, cells: Array.from(queue.subarray(0, tail)) });
  }
  return result;
}

// ---- Colours and shapes ----

/** Paints over an area with the colours at its edges, so no sample word or face is left. */
export function wipe(canvas: HTMLCanvasElement, areas: Area[], room = 0.12) {
  const context = pen(canvas);
  // An edge must not take its colour from other words close by; that would leave streaks.
  const inOther = (area: Area, x: number, y: number) => areas.some((other) => other !== area && x >= other.x - 2 && x <= other.x + other.w + 2 && y >= other.y - 2 && y <= other.y + other.h + 2);
  for (const area of areas) {
    const grow = Math.max(3, Math.min(area.w, area.h) * room);
    const x = Math.max(0, Math.floor(area.x - grow)), y = Math.max(0, Math.floor(area.y - grow));
    const w = Math.min(canvas.width, Math.ceil(area.x + area.w + grow)) - x, h = Math.min(canvas.height, Math.ceil(area.y + area.h + grow)) - y;
    if (w < 2 || h < 2) continue;
    const image = context.getImageData(x, y, w, h), d = image.data, wide = w >= h;
    // Specks on an edge, such as a dot between two words, are taken out: each place gets the middle colour of its surroundings.
    const reach = Math.max(4, Math.round(Math.min(w, h) * 0.6)), count = wide ? w : h;
    const edge = (at: (along: number) => number, bad: (along: number) => boolean) => {
      const usable = Array.from({ length: count }, (_, along) => !bad(along));
      return usable.map((_, along) => {
        const near: number[] = [];
        for (let other = Math.max(0, along - reach); other <= Math.min(count - 1, along + reach); other++) if (usable[other]) near.push(at(other));
        if (!near.length) return null;
        return [0, 1, 2].map((c) => near.map((place) => d[place + c]).sort((one, two) => one - two)[near.length >> 1]);
      });
    };
    const firsts = edge((along) => (wide ? along : along * w) * 4, (along) => (wide ? inOther(area, x + along, y) : inOther(area, x, y + along)));
    const lasts = edge((along) => (wide ? (h - 1) * w + along : along * w + w - 1) * 4, (along) => (wide ? inOther(area, x + along, y + h - 1) : inOther(area, x + w - 1, y + along)));
    // Blend along the short way: from the top edge to the bottom edge of a line of words.
    for (let along = 0; along < (wide ? w : h); along++) {
      const first = (wide ? along : along * w) * 4, last = (wide ? (h - 1) * w + along : along * w + w - 1) * 4, steps = (wide ? h : w) - 1;
      const a = firsts[along] ?? lasts[along] ?? [d[first], d[first + 1], d[first + 2]], b = lasts[along] ?? firsts[along] ?? [d[last], d[last + 1], d[last + 2]];
      for (let step = 1; step < steps; step++) {
        const at = (wide ? step * w + along : along * w + step) * 4, part = step / steps;
        for (let c = 0; c < 3; c++) d[at + c] = a[c] * (1 - part) + b[c] * part;
      }
    }
    context.putImageData(image, x, y);
  }
}

/** The large colour areas as shapes, biggest first. Words, photo and codes must be wiped before. */
export function findShapes(wiped: HTMLCanvasElement, holes: Area[], paper: { width: number; height: number }): { fill: string; shapes: NewItem[]; dropped: number; small: number } {
  const shrink = 500 / Math.max(wiped.width, wiped.height), small = makeCanvas(wiped.width * shrink, wiped.height * shrink);
  const context = pen(small);
  context.imageSmoothingQuality = "high";
  context.filter = "blur(0.8px)";
  context.drawImage(wiped, 0, 0, small.width, small.height);
  const { width, height } = small, d = context.getImageData(0, 0, width, height).data, total = width * height;
  const hidden = new Uint8Array(total);
  for (const hole of holes) for (let y = Math.max(0, Math.floor(hole.y * shrink)); y < Math.min(height, (hole.y + hole.h) * shrink); y++)
    for (let x = Math.max(0, Math.floor(hole.x * shrink)); x < Math.min(width, (hole.x + hole.w) * shrink); x++) hidden[y * width + x] = 1;
  const palette = mainColours(d, hidden);
  let map: Int16Array = new Int16Array(total);
  for (let i = 0; i < total; i++) map[i] = hidden[i] ? -1 : nearest(palette, d[i * 4], d[i * 4 + 1], d[i * 4 + 2]);
  for (let round = 0; round < 3; round++) map = commonest(map, width, height, palette.length);
  // Small specks, thin edges between two colours and hidden places take the colour next to them.
  const least = total * 0.0022;
  for (const group of groups(map, width, height, true)) {
    const thin = group.count / (group.box.w + group.box.h) < 1.6;
    if (group.value === -1 || group.count < least || (thin && group.count < total * 0.02)) for (const cell of group.cells) map[cell] = -1;
  }
  fillIn(map, width, height);
  // Light and shadow in a photo split one plain colour in two. Areas that hardly differ from what they touch are one area.
  for (const group of groups(map, width, height, true).filter((entry) => entry.count < total * 0.08).sort((a, b) => a.count - b.count)) {
    const beside = new Map<number, number>();
    for (const cell of group.cells) for (const to of [cell - 1, cell + 1, cell - width, cell + width]) if (to >= 0 && to < total && map[to] !== group.value) beside.set(map[to], (beside.get(map[to]) ?? 0) + 1);
    const [next] = [...beside].filter(([value]) => value >= 0 && far(palette[value], palette[group.value]) < 80).sort((a, b) => b[1] - a[1]);
    if (next) for (const cell of group.cells) map[cell] = next[0];
  }
  // Icons and signatures would become blots. They are left out, and the person can keep one as a picture by marking it.
  const blots = groups(map, width, height, true).filter((group) => group.count < total * 0.006 && group.box.w < width * 0.3 && group.box.h < height * 0.3);
  if (blots.length) { for (const group of blots) for (const cell of group.cells) map[cell] = -1; fillIn(map, width, height); }
  const all = groups(map, width, height, true).sort((a, b) => b.count - a.count);
  const trueColour = (group: Group): string => {
    const sample = group.cells.filter((cell) => !hidden[cell]), use = sample.length > 20 ? sample : group.cells, step = Math.max(1, Math.floor(use.length / 4000));
    const parts: number[][] = [[], [], []];
    for (let i = 0; i < use.length; i += step) for (let c = 0; c < 3; c++) parts[c].push(d[use[i] * 4 + c]);
    const [r, g, b] = parts.map((values) => values.sort((a, z) => a - z)[Math.floor(values.length / 2)]);
    // Paper in a photo looks light grey; it was white.
    return Math.min(r, g, b) > (Math.max(r, g, b) - Math.min(r, g, b) < 12 ? 226 : 243) ? "#FFFFFF" : hex(r, g, b);
  };
  if (!all.length) return { fill: "#FFFFFF", shapes: [], dropped: 0, small: 0 };
  // The whole page is one plain colour first; every other area is drawn on it, larger before smaller.
  const base = all[0], fill = trueColour(base);
  const rest = all.slice(1).map((group) => ({ group, colour: trueColour(group) })).filter(({ colour, group }) => colour !== fill || inside(group, base));
  const drawn = rest.slice(0, MOST_SHAPES).sort((a, b) => b.group.box.w * b.group.box.h - a.group.box.w * a.group.box.h);
  const shapes = drawn.map(({ group, colour }, index) => shapeOf(group, colour, width, height, paper, index)).filter((shape): shape is NewItem => Boolean(shape));
  return { fill, shapes, dropped: rest.length - drawn.length, small: blots.length };
}
const inside = (group: Group, base: Group) => group !== base;

function mainColours(d: Uint8ClampedArray, hidden: Uint8Array): number[][] {
  const count = new Map<number, number>();
  for (let i = 0; i < hidden.length; i++) if (!hidden[i]) { const key = (d[i * 4] >> 4) << 8 | (d[i * 4 + 1] >> 4) << 4 | d[i * 4 + 2] >> 4; count.set(key, (count.get(key) ?? 0) + 1); }
  const result: number[][] = [];
  for (const [key, times] of [...count].sort((a, b) => b[1] - a[1])) {
    if (times < hidden.length * 0.0015 || result.length >= 12) break;
    const colour = [(key >> 8) * 16 + 8, (key >> 4 & 15) * 16 + 8, (key & 15) * 16 + 8];
    if (result.every((other) => far(other, colour) > 44)) result.push(colour);
  }
  return result.length ? result : [[255, 255, 255]];
}
const far = (a: number[], b: number[]) => { const red = (a[0] + b[0]) / 2, r = a[0] - b[0], g = a[1] - b[1], z = a[2] - b[2]; return Math.sqrt((2 + red / 256) * r * r + 4 * g * g + (2 + (255 - red) / 256) * z * z) / 1.7; };
function nearest(palette: number[][], r: number, g: number, b: number): number {
  let best = 0, least = Infinity;
  for (let i = 0; i < palette.length; i++) { const off = far(palette[i], [r, g, b]); if (off < least) { least = off; best = i; } }
  return best;
}
/** Each dot takes the most common colour around it, which makes edges smooth. */
function commonest(map: Int16Array, width: number, height: number, colours: number): Int16Array {
  const next = new Int16Array(map), votes = new Uint8Array(colours);
  for (let y = 1; y < height - 1; y++) for (let x = 1; x < width - 1; x++) {
    const at = y * width + x;
    if (map[at] < 0) continue;
    votes.fill(0);
    for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) { const value = map[at + dy * width + dx]; if (value >= 0) votes[value]++; }
    let best = map[at];
    for (let i = 0; i < colours; i++) if (votes[i] > votes[best]) best = i;
    next[at] = best;
  }
  return next;
}
function fillIn(map: Int16Array, width: number, height: number) {
  let edge: number[] = [];
  for (let i = 0; i < map.length; i++) if (map[i] >= 0) edge.push(i);
  if (!edge.length) { map.fill(0); return; }
  while (edge.length) {
    const next: number[] = [];
    for (const at of edge) {
      const x = at % width;
      for (const [to, ok] of [[at - 1, x > 0], [at + 1, x < width - 1], [at - width, at >= width], [at + width, at < width * (height - 1)]] as const) if (ok && map[to] < 0) { map[to] = map[at]; next.push(to); }
    }
    edge = next;
  }
}

function shapeOf(group: Group, colour: string, width: number, height: number, paper: { width: number; height: number }, index: number): NewItem | null {
  const { box } = group, sx = paper.width / width, sy = paper.height / height;
  // Edges that touch the page edge go a little over it, so no white line is printed there.
  const left = box.x <= 1 ? -1 : box.x * sx, top = box.y <= 1 ? -1 : box.y * sy;
  const right = box.x + box.w >= width - 1 ? paper.width + 1 : (box.x + box.w) * sx, bottom = box.y + box.h >= height - 1 ? paper.height + 1 : (box.y + box.h) * sy;
  const place = { x: mm(left), y: mm(top), w: mm(right - left), h: mm(bottom - top) };
  const share = group.count / (box.w * box.h), name = `Colour area ${index + 1}`;
  if (place.w < 0.6 || place.h < 0.3) return null;
  if (share > 0.95) return { type: "SHAPE", name, ...place, shape: "RECT", fill: colour };
  if (Math.abs(share - Math.PI / 4) < 0.02 && box.x > 1 && box.y > 1 && box.x + box.w < width - 1 && box.y + box.h < height - 1) return { type: "SHAPE", name, ...place, shape: "ELLIPSE", fill: colour };
  const outline = simplify(trace(group, width, height), 0.7);
  if (outline.length < 3) return null;
  const path = outline.flatMap(([x, y]) => [
    Math.round(((Math.max(left, Math.min(right, x <= 1 ? left : x >= width - 1 ? right : x * sx)) - left) / (right - left)) * 1000),
    Math.round(((Math.max(top, Math.min(bottom, y <= 1 ? top : y >= height - 1 ? bottom : y * sy)) - top) / (bottom - top)) * 1000)]);
  return { type: "SHAPE", name, ...place, shape: "PATH", path: [path], fill: colour };
}

/** Walks around the outside of a group, along the edges of its dots. */
function trace(group: Group, width: number, height: number): [number, number][] {
  const own = new Uint8Array(width * height);
  group.cells.forEach((cell) => { own[cell] = 1; });
  const is = (x: number, y: number) => x >= 0 && y >= 0 && x < width && y < height && own[y * width + x] === 1;
  const first = group.cells.reduce((best, cell) => Math.min(best, cell), Infinity);
  const start: [number, number] = [first % width, Math.floor(first / width)];
  const points: [number, number][] = [];
  let [x, y] = start, way = 0; // 0 right, 1 down, 2 left, 3 up; the group stays on the right hand
  for (let guard = 0; guard < 8 * width * height; guard++) {
    points.push([x, y]);
    const ahead = [[x, y - 1, x, y], [x, y, x - 1, y], [x - 1, y, x - 1, y - 1], [x - 1, y - 1, x, y - 1]][way];
    const leftIn = is(ahead[0], ahead[1]), rightIn = is(ahead[2], ahead[3]);
    if (leftIn) way = (way + 3) % 4; else if (!rightIn) { way = (way + 1) % 4; points.pop(); if (points.length > 1 && x === start[0] && y === start[1]) break; continue; }
    x += [1, 0, -1, 0][way]; y += [0, 1, 0, -1][way];
    if (x === start[0] && y === start[1]) break;
  }
  // Steps of single dots become a soft line; real corners at the page edge stay.
  const at = (index: number) => points[(index + points.length) % points.length];
  return points.map(([px, py], index) => {
    if (px <= 0 || py <= 0 || px >= width || py >= height) return [px, py];
    let ax = 0, ay = 0;
    for (let k = -4; k <= 4; k++) { ax += at(index + k)[0]; ay += at(index + k)[1]; }
    return [ax / 9, ay / 9];
  });
}

/** Leaves out points that lie almost on a straight line. */
export function simplify(points: [number, number][], slack: number): [number, number][] {
  if (points.length < 4) return points;
  const keep = new Uint8Array(points.length);
  let farthest = 0, most = 0;
  points.forEach(([x, y], index) => { const off = Math.hypot(x - points[0][0], y - points[0][1]); if (off > most) { most = off; farthest = index; } });
  keep[0] = keep[farthest] = 1;
  const work: [number, number][] = [[0, farthest], [farthest, points.length]];
  while (work.length) {
    const [from, to] = work.pop()!, a = points[from], b = points[to % points.length], long = Math.hypot(b[0] - a[0], b[1] - a[1]) || 1;
    let best = -1, off = slack;
    for (let i = from + 1; i < to; i++) {
      const away = Math.abs((b[0] - a[0]) * (a[1] - points[i][1]) - (a[0] - points[i][0]) * (b[1] - a[1])) / long;
      if (away > off) { off = away; best = i; }
    }
    if (best > 0) { keep[best] = 1; work.push([from, best], [best, to]); }
  }
  return points.filter((_, index) => keep[index]);
}

// ---- The design ----

const toFile = (canvas: HTMLCanvasElement, name: string) => new Promise<File>((done, fail) => canvas.toBlob((blob) => (blob ? done(new File([blob], name, { type: "image/png" })) : fail(new Error("picture"))), "image/png"));

/** Colour of the letters and how thick they are, from the dots that differ from the background. */
function letterLook(image: ImageData): { colour: string; ink: number } {
  const { data: d, width, height } = image, edge: number[][] = [[], [], []];
  for (let x = 0; x < width; x++) for (const y of [0, height - 1]) for (let c = 0; c < 3; c++) edge[c].push(d[(y * width + x) * 4 + c]);
  const ground = edge.map((values) => values.sort((a, b) => a - b)[Math.floor(values.length / 2)] ?? 255);
  const dots: { off: number; at: number }[] = [];
  let ink = 0;
  for (let at = 0; at < d.length; at += 4) {
    const off = far(ground, [d[at], d[at + 1], d[at + 2]]);
    if (off > 60) ink++;
    if (off > 40) dots.push({ off, at });
  }
  const strong = dots.sort((a, b) => b.off - a.off).slice(0, Math.max(8, Math.floor(dots.length * 0.3)));
  if (!strong.length) return { colour: "#0F172A", ink: 0 };
  const [r, g, b] = [0, 1, 2].map((c) => strong.map((dot) => d[dot.at + c]).sort((x, y) => x - y)[Math.floor(strong.length / 2)]);
  return { colour: hex(r, g, b), ink: ink / (width * height) };
}

export type PictureStyle = "SHAPES" | "BACKGROUND";

/**
 * Builds the design from what the person confirmed. SHAPES: colour areas that can be changed one by one.
 * BACKGROUND: the picture itself with all sample details painted over, for complicated artwork.
 */
export async function buildDesign(flat: Flat, found: Found[], kind: DesignKind, style: PictureStyle, schoolHasLogo: boolean): Promise<Imported> {
  const { canvas, paper } = flat, scale = paper.width / canvas.width, notes: string[] = [];
  const used = found.filter((item) => item.as !== "leave");
  const wiped = makeCanvas(canvas.width, canvas.height);
  pen(wiped).drawImage(canvas, 0, 0);
  // Everything that was found is taken out of the picture, also what the person does not want.
  const isWords = (item: Found) => !["photo", "logo", "qrCode", "barcode", "signature", "picture"].includes(item.as);
  wipe(wiped, found.filter((item) => isWords(item)), 0.25);
  wipe(wiped, found.filter((item) => !isWords(item)), 0.04);
  let design: Design = { version: 2, kind, page: { ...paper, radius: kind === "ID_CARD" ? 3 : 0 }, front: { fill: "#FFFFFF", elements: [] }, back: null };
  const pictures: Imported["pictures"] = [];
  const add = (item: NewItem) => { const next = addItem(design, "front", item); design = next.design; return next.id; };
  if (style === "BACKGROUND") pictures.push({ side: "front", id: null, file: await toFile(wiped, "background.png") });
  else {
    const { fill, shapes, dropped, small } = findShapes(wiped, found, paper);
    design = { ...design, front: { ...design.front, fill } };
    shapes.forEach(add);
    if (small > 0) notes.push("Small drawings, such as icons or a signature, were left out. To keep one, go back, draw a box around it and choose “Keep as a picture”.");
    if (dropped > 0) notes.push("The picture has many small colour areas, and some were left out. If the design looks too plain, go back and choose “Keep my picture behind”.");
  }
  const page = { width: paper.width, height: paper.height };
  const texts: NewItem[] = [];
  const inPaper = (item: Area) => ({ x: item.x * scale, y: item.y * scale, w: item.w * scale, h: item.h * scale });
  // Codes first: they may have grown, and the words must stay clear of their new size.
  const places = new Map(found.map((item) => [item.id, inPaper(item)] as const));
  for (const item of [...used].sort((a, b) => Number(isWords(a)) - Number(isWords(b)))) {
    const box = inPaper(item);
    if (item.as === "picture" || ((item.as === "logo" && !schoolHasLogo) || item.as === "signature")) {
      const piece = makeCanvas(item.w, item.h);
      pen(piece).drawImage(canvas, item.x, item.y, item.w, item.h, 0, 0, piece.width, piece.height);
      if (item.as !== "signature") clearPaper(piece);
      const id = add({ type: "IMAGE", name: item.as === "logo" ? "Logo" : item.as === "signature" ? "Signature" : "Picture", x: mm(box.x), y: mm(box.y), w: mm(box.w), h: mm(box.h), fit: "contain" });
      pictures.push({ side: "front", id, file: await toFile(piece, "piece.png") });
      if (item.as === "logo") notes.push("Your school has no logo in EDU 360, so the logo in the picture is used. You can change it.");
      continue;
    }
    if (item.as === "photo" || item.as === "logo" || item.as === "qrCode" || item.as === "barcode") {
      const { item: made, grown } = pictureItem(item.as, box, kind, page) as { item: NewItem; grown: boolean };
      if (item.as === "photo") made.radius = 1.5;
      if (item.as === "barcode" && grown) freePlace(made, item, canvas, page);
      add(made);
      const turned = Math.abs(Number(made.rotation ?? 0)) % 180 === 90;
      places.set(item.id, turned ? { x: made.x + made.w / 2 - made.h / 2, y: made.y + made.h / 2 - made.w / 2, w: made.h, h: made.w } : { x: made.x, y: made.y, w: made.w, h: made.h });
      if (grown) notes.push(`The ${item.as === "qrCode" ? "QR code" : "barcode"} was too small for a scanner, so it is bigger now. Check that it does not cover anything.`);
      continue;
    }
    texts.push(wordsItem(item, canvas, box, page, [...places].filter(([id]) => id !== item.id).map(([, place]) => place)));
  }
  sameSizes(texts).forEach(add);
  design = fewColours(design);
  return { design, pictures, notes };
}

/** A barcode that had to grow slides along its own line to where it covers the least of the design. */
function freePlace(made: NewItem, was: Area, canvas: HTMLCanvasElement, page: { width: number; height: number }) {
  const upright = was.h > was.w, scale = canvas.width / page.width, long = made.w * scale, thick = made.h * scale, most = upright ? canvas.height : canvas.width;
  const image = pen(canvas).getImageData(0, 0, canvas.width, canvas.height).data, across = (upright ? was.x + was.w / 2 : was.y + was.h / 2) - thick / 2;
  const at = (along: number, side: number) => (Math.round(upright ? along : side) * canvas.width + Math.round(upright ? side : along)) * 4;
  const from = upright ? was.y : was.x, to = from + (upright ? was.h : was.w), first = at(Math.max(0, from - 8), across + thick / 2), ground = [image[first], image[first + 1], image[first + 2]];
  let best = -1, least = Infinity;
  for (let start = Math.max(scale, to - long); start <= Math.min(from, most - long - scale); start += Math.max(1, long / 40)) {
    let covered = Math.abs(start + long / 2 - (from + to) / 2) / long;
    for (let along = start; along < start + long; along += 4) for (let side = Math.max(0, across); side < across + thick; side += 4) {
      if (along > from - 4 && along < to + 4) continue;
      const dot = at(Math.min(most - 1, along), Math.min((upright ? canvas.width : canvas.height) - 1, side));
      if (far(ground, [image[dot], image[dot + 1], image[dot + 2]]) > 45) covered++;
    }
    if (covered < least) { least = covered; best = start; }
  }
  if (best < 0) return;
  const middle = (best + long / 2) / scale;
  if (upright) made.y = mm(middle - made.h / 2); else made.x = mm(best / scale);
}

/** Light in a photo gives every word a slightly other colour. Colours that look the same become one, so the person changes one colour and not five. */
function fewColours(design: Design): Design {
  const kept: string[] = [];
  const parts = (colour: string) => { const value = parseInt(colour.slice(1), 16); return [value >> 16, value >> 8 & 255, value & 255]; };
  const same = (colour: unknown) => {
    if (typeof colour !== "string" || !/^#[0-9a-f]{6}$/i.test(colour)) return colour;
    const near = kept.find((other) => far(parts(other), parts(colour)) < 42);
    if (!near) kept.push(colour);
    return near ?? colour;
  };
  // Shapes first: a large area shows its true colour best.
  const elements = design.front.elements.map((item) => (item.fill ? { ...item, fill: same(item.fill) } : item)).map((item) => (item.type === "TEXT" ? { ...item, color: same(item.color) } : item));
  return { ...design, front: { ...design.front, elements } };
}

/** The paper around a logo becomes clear, so no grey box is printed behind it. Only paper that touches the edge; white inside the logo stays. */
function clearPaper(piece: HTMLCanvasElement) {
  const { width, height } = piece, image = pen(piece).getImageData(0, 0, width, height), d = image.data, edge: number[] = [];
  for (let x = 0; x < width; x++) edge.push(x, (height - 1) * width + x);
  for (let y = 0; y < height; y++) edge.push(y * width, y * width + width - 1);
  const ground = [0, 1, 2].map((c) => edge.map((at) => d[at * 4 + c]).sort((a, b) => a - b)[Math.floor(edge.length / 2)]);
  const off = (at: number) => far(ground, [d[at * 4], d[at * 4 + 1], d[at * 4 + 2]]);
  // Artwork that fills the box to its edges has no paper around it.
  if (edge.filter((at) => off(at) < 34).length < edge.length * 0.6) return;
  const seen = new Uint8Array(width * height), queue = edge.filter((at) => off(at) < 34);
  queue.forEach((at) => { seen[at] = 1; });
  while (queue.length) {
    const at = queue.pop()!, x = at % width;
    d[at * 4 + 3] = 0;
    for (const [to, ok] of [[at - 1, x > 0], [at + 1, x < width - 1], [at - width, at >= width], [at + width, at < width * (height - 1)]] as const) {
      if (!ok || seen[to]) continue;
      const away = off(to);
      if (away < 34) { seen[to] = 1; queue.push(to); } else if (away < 90) { seen[to] = 1; d[to * 4 + 3] = Math.round((away / 90) * 255); }
    }
  }
  pen(piece).putImageData(image, 0, 0);
}

/** Rows of a list were printed in one size. Reading them one by one gives small differences, which would look careless. */
function sameSizes(texts: NewItem[]): NewItem[] {
  const done = new Set<number>(), next = texts.map((text) => ({ ...text }));
  next.forEach((text, index) => {
    if (done.has(index) || text.rotation) return;
    const near = next.map((other, at) => ({ other, at })).filter(({ other, at }) => !done.has(at) && !other.rotation && other.color && Math.abs(Number(other.size) / Number(text.size) - 1) < 0.35
      && Math.abs(other.y - text.y) < oneList(text) && lightness(other.color) === lightness(text.color!));
    if (near.length < 3) return;
    const sizes = near.map(({ other }) => Number(other.size)).sort((a, b) => a - b), size = sizes[Math.floor(sizes.length / 2)];
    near.forEach(({ other, at }) => { other.size = size; done.add(at); });
  });
  return next;
}
/** Rows further apart than this do not belong to one list. */
const oneList = (text: NewItem) => text.h * 6;
const lightness = (colour: unknown) => { const value = parseInt(String(colour).slice(1), 16); return ((value >> 16) + (value >> 8 & 255) + (value & 255)) / 3 > 128; };

function wordsItem(item: Found, canvas: HTMLCanvasElement, box: Area, page: { width: number; height: number }, others: Area[]): NewItem {
  const pad = Math.max(2, item.h * 0.12);
  const x = Math.max(0, item.x - pad), y = Math.max(0, item.y - pad);
  const look = letterLook(pen(canvas).getImageData(x, y, Math.max(1, Math.min(canvas.width - x, item.w + 2 * pad)), Math.max(1, Math.min(canvas.height - y, item.h + 2 * pad))));
  const upright = item.upright ?? item.h > item.w * 2.2, lines = item.as === "institutionName" && !upright && box.h > page.height * 0.075 ? 2 : 1;
  const tall = (upright ? box.w : box.h) / lines;
  // Capital letters fill about 72% of the letter size; small letters with tails about 92%.
  const capitals = item.text === item.text.toUpperCase(), size = (tall / (capitals ? 0.72 : /[gjpqy,]/.test(item.text) ? 0.92 : 0.76)) * (72 / 25.4) * (lines === 2 ? 0.8 : 1);
  const live = item.as !== "words", middle = box.x + box.w / 2, room = page.width * 0.04;
  const base = { type: "TEXT" as const, name: live ? item.as.replace(/([A-Z])/g, " $1").replace(/^./, (first) => first.toUpperCase()) : item.text.slice(0, 40),
    text: live ? `{{${item.as}}}` : item.text, font: "CLEAN", weight: look.ink > (capitals ? 0.27 : 0.2) ? "BOLD" : "MEDIUM", size: mm(Math.max(3, Math.min(150, size))), color: look.colour,
    valign: "middle", uppercase: (live && capitals && /^(fullName|institutionName)$/.test(item.as)) || undefined };
  if (upright) {
    const long = box.h * 1.15, thick = tall * 1.5;
    return clean({ ...base, x: mm(middle - long / 2), y: mm(box.y + box.h / 2 - thick / 2), w: mm(long), h: mm(thick), rotation: 270, align: "center" });
  }
  const high = lines === 2 ? box.h * 1.1 : tall * 1.55, top = box.y + box.h / 2 - high / 2;
  // Room for longer names: up to the next thing on the same line, or to the page edge.
  const beside = others.filter((other) => other.y < box.y + box.h && other.y + other.h > box.y && other.w > 0);
  const right = Math.min(page.width - room, ...beside.filter((other) => other.x >= box.x + box.w - 0.5).map((other) => other.x - 0.8));
  const left = Math.max(room, ...beside.filter((other) => other.x + other.w <= box.x + 0.5).map((other) => other.x + other.w + 0.8));
  // A value that follows a label on the same line starts where it started, also when that is near the middle.
  const follows = beside.some((other) => other.x + other.w <= box.x + 0.5 && other.h < box.h * 2 && other.h > box.h * 0.4);
  const centred = (!follows && Math.abs(middle - page.width / 2) < page.width * 0.035) || (item.as === "institutionName" && middle > page.width * 0.3);
  if (centred) {
    const half = Math.max(box.w / 2 + 0.6, live ? Math.min(middle - left, right - middle) : box.w * 0.56);
    return clean({ ...base, x: mm(middle - half), y: mm(top), w: mm(half * 2), h: mm(high), align: "center" });
  }
  return clean({ ...base, x: mm(box.x), y: mm(top), w: mm(live ? Math.max(box.w * 1.1, right - box.x) : box.w * 1.12), h: mm(high), align: "left" });
}
function clean(item: NewItem): NewItem {
  const next = { ...item } as Record<string, unknown>;
  for (const key of Object.keys(next)) if (next[key] === undefined) delete next[key];
  return next as NewItem;
}

/** Words that will be printed the same for everyone although they look like somebody's own: codes, dates, phone numbers, web addresses. Shown before continuing. */
export function leftovers(found: Found[]): Found[] {
  return found.filter((item) => item.as === "words" && (/\bwww\.|@\w|\d{4,}[- ]?\d{5,}/i.test(item.text) || /\d{2}[-/.]\d{2}[-/.]\d{4}/.test(item.text) || /[A-Z]{2,}[/-]\d{2,}/.test(item.text) || /\b[A-Z]{1,3}[-/]?\d{3,}\b/.test(item.text)));
}
