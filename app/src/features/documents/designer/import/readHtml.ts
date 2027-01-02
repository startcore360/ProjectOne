import type { Design, DesignField, DesignItem, DesignKind, DesignSide } from "../designTypes";
import { hex, mm, nearestDetail, paperFor, pictureItem, type Imported, type PictureName, PICTURE_NAMES } from "./imported";

/**
 * Turns a person's own HTML card or certificate into a normal design.
 *
 * SAFETY: the file is cleaned first (no scripts, forms, frames, links, event code or outside addresses). Then it is
 * laid out in a hidden frame where scripts are switched off and nothing may be loaded from anywhere. Only positions,
 * colours and words are read from that frame. The HTML itself is never saved.
 */
export class HtmlProblem extends Error {}

const DANGER = "script,noscript,iframe,frame,frameset,object,embed,applet,portal,link,base,meta,form>button,input,select,textarea,button,audio,video,source,track,template,foreignObject,animate,set,animateTransform,animateMotion,use";
const POLICY = "default-src 'none'; style-src 'unsafe-inline'; img-src data:; font-src data:";
const CLEAR_DOT = "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7";
const PLACE = /\{\{\s*([^{}]{1,40}?)\s*\}\}/g;
const MOST_ITEMS = 60, MOST_PARTS = 3000, WAIT_MS = 8000;
const isPicture = (key: string): key is PictureName => PICTURE_NAMES.some((entry) => entry.key === key);

export type CleanHtml = { html: string; notes: string[] };

/** Removes everything that could run, load or send. Never throws away words. */
export function cleanHtml(source: string, fields: DesignField[]): CleanHtml {
  const page = new DOMParser().parseFromString(source, "text/html");
  const notes: string[] = [];
  const scripts = page.querySelectorAll("script").length;
  page.querySelectorAll(DANGER).forEach((element) => element.remove());
  if (!page.body.textContent?.trim() && !page.body.querySelector("img,svg")) {
    throw new HtmlProblem(scripts ? "This file draws itself with a script. Scripts never run here, so nothing can be read. Use the starter file, or save the finished page as plain HTML."
      : "This file is empty. Upload an HTML file with your design in it.");
  }
  const outside = new Set<string>();
  const css = (text: string) => text.replace(/@import[^;]*;?/gi, () => { outside.add("a style file"); return ""; })
    .replace(/url\(\s*(['"]?)([\s\S]*?)\1\s*\)/gi, (all, _quote, address: string) => {
      if (/^\s*(data:(image|font)\/|data:application\/(font|x-font)|#)/i.test(address)) return all;
      outside.add(address.split("/").pop()?.slice(0, 40) || "a picture");
      return "none";
    }).replace(/expression\s*\(|-moz-binding|behavior\s*:/gi, "");
  page.querySelectorAll("style").forEach((style) => { style.textContent = css(style.textContent ?? "").replace(/<\/style/gi, ""); });

  const unknown = new Set<string>(), guessed = new Map<string, string>();
  const known = (word: string): string | null => {
    const found = nearestDetail(word, fields);
    if (!found) { unknown.add(word); return null; }
    if (!found.exact) guessed.set(word, found.key);
    return found.key;
  };
  for (const element of [page.documentElement, ...page.documentElement.querySelectorAll("*")]) {
    for (const { name, value } of [...element.attributes]) {
      const key = name.toLowerCase();
      if (key === "style") element.setAttribute("style", css(value));
      else if (key === "src" && element.tagName === "IMG") {
        const asked = [...decodeURIComponentSafe(value).matchAll(PLACE)][0];
        const picture = asked && known(asked[1]);
        if (picture && isPicture(picture)) { element.setAttribute("data-edu-picture", picture); element.setAttribute("src", CLEAR_DOT); }
        else if (!/^data:image\/(png|jpe?g|webp|gif|svg\+xml)[;,]/i.test(value)) {
          outside.add(value.split("/").pop()?.slice(0, 40) || "a picture");
          element.setAttribute("src", CLEAR_DOT); element.setAttribute("data-edu-missing", "");
        }
      } else if (/^on|^srcset$|^src$|^href$|^xlink:href$|^action$|^formaction$|^srcdoc$|^poster$|^background$|^ping$|^data$|^http-equiv$/.test(key)) {
        if (!(key.endsWith("href") && value.startsWith("#"))) element.removeAttribute(name);
      }
    }
  }
  const words = page.createTreeWalker(page.body, NodeFilter.SHOW_TEXT);
  for (let node = words.nextNode(); node; node = words.nextNode()) {
    if (node.nodeValue?.includes("{{")) node.nodeValue = node.nodeValue.replace(PLACE, (_all, word: string) => { const key = known(word); return key ? `{{${key}}}` : word; });
  }
  guessed.forEach((key, word) => notes.push(`{{${word}}} is not a detail we know. We used {{${key}}} instead. Check that it is right.`));
  if (unknown.size) notes.push(`We do not know ${[...unknown].map((word) => `{{${word}}}`).join(", ")}, so it became plain words. Pick names from the list of details.`);
  if (outside.size) notes.push(`Files from other places are never loaded: ${[...outside].slice(0, 6).join(", ")}. Add pictures yourself with the Picture button.`);
  if (scripts) notes.push("The file had a script. Scripts never run here, so anything the script draws is missing.");
  return { html: `<!DOCTYPE html><html${attributes(page.documentElement)}><head><meta http-equiv="Content-Security-Policy" content="${POLICY}">${page.head.innerHTML}</head>${page.body.outerHTML}</html>`, notes };
}

const attributes = (element: Element) => [...element.attributes].filter(({ name }) => /^(class|style|lang|dir|id)$/.test(name))
  .map(({ name, value }) => ` ${name}="${value.replace(/&/g, "&amp;").replace(/"/g, "&quot;")}"`).join("");
function decodeURIComponentSafe(value: string): string { try { return decodeURIComponent(value); } catch { return value; } }

/** Reads the finished layout. `fields` gives the sample words, so boxes get the size of real names. */
export async function readHtml(source: string, kind: DesignKind, fields: DesignField[]): Promise<Imported> {
  const clean = cleanHtml(source, fields);
  const frame = document.createElement("iframe");
  // No "allow-scripts": the browser itself refuses to run anything inside. "allow-same-origin" only lets us read the layout.
  frame.setAttribute("sandbox", "allow-same-origin");
  frame.setAttribute("aria-hidden", "true");
  frame.tabIndex = -1;
  frame.style.cssText = "position:fixed;left:-5000px;top:0;width:1400px;height:1400px;border:0;visibility:hidden;pointer-events:none";
  try {
    await new Promise<void>((done, fail) => {
      const late = window.setTimeout(() => fail(new HtmlProblem("This file took too long to open. Make it simpler and try again.")), WAIT_MS);
      frame.onload = () => { window.clearTimeout(late); done(); };
      frame.srcdoc = clean.html;
      document.body.appendChild(frame);
    });
    const page = frame.contentDocument, view = frame.contentWindow;
    if (!page || !view) throw new HtmlProblem("This file could not be opened. Try again, or use the starter file.");
    return await new Reader(page, view, kind, fields, clean.notes).read();
  } finally { frame.remove(); }
}

type Box = { x: number; y: number; w: number; h: number };
type Colour = { hex: string; alpha: number };

class Reader {
  private readonly samples: Map<string, string>;
  private readonly notes: Set<string>;
  private readonly pictures: Imported["pictures"] = [];
  private scale = 1;
  private origin = { x: 0, y: 0 };
  private paper = { width: 54, height: 85.6 };
  private items: { item: DesignItem; layer: number }[] = [];
  private side: "front" | "back" = "front";
  private count = 0;

  private readonly page: Document;
  private readonly view: Window;
  private readonly kind: DesignKind;

  constructor(page: Document, view: Window, kind: DesignKind, fields: DesignField[], notes: string[]) {
    this.page = page; this.view = view; this.kind = kind;
    this.samples = new Map(fields.map((field) => [field.key, field.sample || field.label]));
    this.notes = new Set(notes);
  }

  async read(): Promise<Imported> {
    if (this.page.querySelectorAll("*").length > MOST_PARTS) throw new HtmlProblem("This file has too many parts for one card. Keep only the design in the file.");
    this.realPseudo();
    this.fillSamples();
    this.view.document.documentElement.getBoundingClientRect();
    const [front, back] = this.sides();
    const rect = front.getBoundingClientRect();
    if (rect.width < 40 || rect.height < 40) throw new HtmlProblem("We could not find the card in this file. Give the card a width and a height, as in the starter file.");
    this.paper = paperFor(this.kind, rect.width, rect.height);
    const read = async (root: HTMLElement, side: "front" | "back"): Promise<DesignSide> => {
      const area = root.getBoundingClientRect();
      this.side = side; this.items = []; this.origin = { x: area.left, y: area.top }; this.scale = this.paper.width / area.width;
      const base = await this.background(root);
      await this.walk(root, 1, 0, true);
      const elements = this.items.map((entry, order) => ({ ...entry, order })).sort((a, b) => a.layer - b.layer || a.order - b.order).map((entry) => entry.item);
      if (elements.length > MOST_ITEMS) throw new HtmlProblem(`The ${side} has ${elements.length} parts. A design can have ${MOST_ITEMS}. Make it simpler, for example one picture in place of many small shapes.`);
      return { ...base, elements };
    };
    const radius = parseFloat(this.style(front).borderTopLeftRadius) * (this.paper.width / rect.width);
    const design: Design = { version: 2, kind: this.kind, page: { ...this.paper, radius: this.kind === "ID_CARD" ? mm(Math.min(10, radius || 0)) : 0 },
      front: await read(front, "front"), back: back ? await read(back, "back") : null };
    if (!design.front.elements.length) throw new HtmlProblem("We found no words or pictures in this file. Use the starter file to see how a design is written.");
    return { design, pictures: this.pictures, notes: [...this.notes] };
  }

  private style(element: Element, pseudo?: string) { return this.view.getComputedStyle(element, pseudo); }

  /** Shapes drawn with ::before and ::after become real parts, so they can be measured. */
  private realPseudo() {
    const made: { host: Element; part: HTMLElement; before: boolean }[] = [];
    this.page.body.querySelectorAll("*").forEach((host) => {
      for (const which of ["::before", "::after"]) {
        const style = this.style(host, which);
        if (!style.content || style.content === "none" || style.content === "normal" || style.display === "none") continue;
        const part = this.page.createElement("span");
        for (const name of style) part.style.setProperty(name, style.getPropertyValue(name));
        const words = /^"([\s\S]*)"$/.exec(style.content)?.[1] ?? "";
        part.textContent = words.replace(/\\(.)/g, "$1");
        made.push({ host, part, before: which === "::before" });
      }
    });
    if (!made.length) return;
    const off = this.page.createElement("style");
    off.textContent = "*::before,*::after{content:none!important}";
    this.page.head.appendChild(off);
    made.forEach(({ host, part, before }) => (before ? host.prepend(part) : host.append(part)));
  }

  /** Puts sample words in the places, and remembers what the words were. A place alone in a box can also be a picture. */
  private readonly source = new Map<Node, string>();
  private fillSamples() {
    const words = this.page.createTreeWalker(this.page.body, NodeFilter.SHOW_TEXT);
    const nodes: Text[] = [];
    for (let node = words.nextNode(); node; node = words.nextNode()) nodes.push(node as Text);
    for (const node of nodes) {
      const text = node.nodeValue ?? "";
      if (!text.includes("{{")) continue;
      const alone = /^\s*\{\{(\w+)\}\}\s*$/.exec(text);
      const parent = node.parentElement!;
      if (alone && isPicture(alone[1])) {
        const holder = parent.childNodes.length === 1 && parent !== this.page.body ? parent : parent.insertBefore(this.page.createElement("span"), node);
        holder.setAttribute("data-edu-picture", alone[1]);
        if (holder !== parent) holder.style.display = "inline-block";
        node.nodeValue = "";
        if (holder !== parent) node.remove();
        continue;
      }
      const plain = text.replace(/\{\{(\w+)\}\}/g, (all, key: string) => { if (!isPicture(key)) return all; this.notes.add(`Put {{${key}}} alone in its own box, not between words.`); return ""; });
      this.source.set(node, plain);
      node.nodeValue = plain.replace(/\{\{(\w+)\}\}/g, (_all, key: string) => this.samples.get(key) ?? key);
    }
  }

  private seen(element: Element): boolean {
    const style = this.style(element), rect = element.getBoundingClientRect();
    return style.display !== "none" && style.visibility !== "hidden" && Number(style.opacity) > 0.02 && (rect.width > 0 || rect.height > 0 || element.children.length > 0);
  }

  /** The card itself: marked with data-side, or the innermost box that holds everything. Two equal boxes are front and back. */
  private sides(): [HTMLElement, HTMLElement | null] {
    const marked = (name: string) => this.page.querySelector<HTMLElement>(`[data-side="${name}"]`);
    if (marked("front")) return [marked("front")!, marked("back")];
    let node: HTMLElement = this.page.body;
    for (;;) {
      const parts = [...node.children].filter((child): child is HTMLElement => child instanceof (this.view as unknown as typeof globalThis).HTMLElement && this.seen(child) && child.getBoundingClientRect().height > 4);
      const words = [...node.childNodes].some((child) => child.nodeType === 3 && child.nodeValue?.trim());
      if (parts.length === 2 && !words) {
        const [a, b] = parts.map((part) => part.getBoundingClientRect());
        if (a.width > 60 && Math.abs(a.width - b.width) < 3 && Math.abs(a.height - b.height) < 3 && a.height > a.width * 0.45) return [parts[0], parts[1]];
      }
      if (parts.length !== 1 || words) return [node, null];
      const style = this.style(node);
      const drawn = node !== this.page.body && (this.colour(style.backgroundColor) || style.backgroundImage !== "none" || parseFloat(style.borderTopWidth) > 0);
      if (drawn) return [node, null];
      node = parts[0];
    }
  }

  private colour(value: string): Colour | null {
    const parts = value.match(/[\d.]+/g)?.map(Number);
    if (!parts || parts.length < 3 || !value.startsWith("rgb")) return null;
    const alpha = parts[3] ?? 1;
    return alpha < 0.02 ? null : { hex: hex(parts[0], parts[1], parts[2]), alpha };
  }

  /** linear-gradient(135deg, rgb(..) 0%, ...) as a blend. Other blends use their first colour. */
  private blend(value: string): { gradient: string[]; gradientAngle: number } | null {
    const start = value.indexOf("gradient(");
    if (start < 0) return null;
    const colours = [...value.slice(start).matchAll(/rgba?\([^)]*\)/g)].map((match) => this.colour(match[0])).filter((colour): colour is Colour => Boolean(colour));
    if (colours.length < 2) return null;
    if (!value.includes("linear-gradient")) this.notes.add("A round colour blend became a straight one.");
    const angle = /gradient\(\s*(-?[\d.]+)deg/.exec(value), toward = /gradient\(\s*to ([a-z ]+)/.exec(value)?.[1];
    const named: Record<string, number> = { top: 0, "top right": 45, right: 90, "bottom right": 135, bottom: 180, "bottom left": 225, left: 270, "top left": 315 };
    return { gradient: colours.slice(0, 5).map((colour) => colour.hex), gradientAngle: angle ? ((Number(angle[1]) % 360) + 360) % 360 : named[toward ?? "bottom"] ?? 180 };
  }

  private async background(root: HTMLElement): Promise<Omit<DesignSide, "elements">> {
    const style = this.style(root), blend = this.blend(style.backgroundImage);
    const picture = await this.dataPicture(style.backgroundImage);
    if (picture) this.pictures.push({ side: this.side, id: null, file: picture });
    return { fill: this.colour(style.backgroundColor)?.hex ?? "#FFFFFF", ...(blend ?? {}) };
  }

  private box(element: Element): Box & { turn: number } {
    const rect = element.getBoundingClientRect();
    let turn = 0;
    for (let node: Element | null = element; node; node = node.parentElement) {
      const matrix = /matrix\(([^)]+)\)/.exec(this.style(node).transform)?.[1].split(",").map(Number);
      if (matrix) turn += (Math.atan2(matrix[1], matrix[0]) * 180) / Math.PI;
    }
    let { width: w, height: h } = rect;
    if (Math.abs(turn) > 0.5 && element instanceof (this.view as unknown as typeof globalThis).HTMLElement) { w = element.offsetWidth; h = element.offsetHeight; }
    return { turn: Math.abs(turn) > 0.5 ? mm(turn) : 0, ...this.place({ x: rect.left + rect.width / 2 - w / 2, y: rect.top + rect.height / 2 - h / 2, w, h }) };
  }
  private place(box: Box): Box {
    return { x: (box.x - this.origin.x) * this.scale, y: (box.y - this.origin.y) * this.scale, w: box.w * this.scale, h: box.h * this.scale };
  }

  private add(item: Omit<DesignItem, "id">, layer: number): string {
    const id = `h${++this.count}`;
    const next = { ...item, id, name: String(item.name).slice(0, 60) } as DesignItem;
    for (const key of ["x", "y", "w", "h"] as const) next[key] = mm(next[key]);
    next.w = Math.max(0.5, next.w); next.h = Math.max(0.1, next.h);
    for (const key of Object.keys(next)) if (next[key] === undefined) delete next[key];
    this.items.push({ item: next, layer });
    return id;
  }

  private async walk(element: HTMLElement, strength: number, layer: number, root = false): Promise<void> {
    if (root) await this.shape(element, this.style(element), strength, -1, true);
    else {
      if (!this.seen(element)) return;
      const style = this.style(element);
      strength *= Number(style.opacity);
      if (style.zIndex !== "auto") layer = layer * 100 + Number(style.zIndex);
      const asked = element.getAttribute("data-edu-picture");
      if (asked && isPicture(asked)) { this.namedPicture(element, asked, layer); return; }
      if (element.tagName === "IMG") { await this.image(element as HTMLImageElement, strength, layer); return; }
      if (element.tagName.toLowerCase() === "svg") { await this.drawing(element, strength, layer); return; }
      if (element.tagName === "BR" || element.tagName === "STYLE") return;
      if (element.tagName === "HR" || element.tagName === "CANVAS") { if (element.tagName === "CANVAS") return; }
      await this.shape(element, style, strength, layer);
    }
    if (this.onlyWords(element)) { this.words(element, strength, layer); return; }
    for (const child of [...element.childNodes]) {
      if (child.nodeType === 3 && child.nodeValue?.trim()) this.run([child as Text], element, strength, layer, true);
      else if (child.nodeType === 1) await this.walk(child as HTMLElement, strength, layer);
    }
  }

  private namedPicture(element: HTMLElement, name: PictureName, layer: number) {
    const { turn, ...found } = this.box(element);
    const big = this.kind === "CERTIFICATE" ? 2 : 1;
    let box = found;
    if (found.w < 2 || found.h < 2) {
      const usual: Record<PictureName, [number, number]> = { photo: [20, 24], logo: [9, 9], qrCode: [16, 16], barcode: [40, 9], signature: [24, 7] };
      box = { ...found, w: usual[name][0] * big, h: usual[name][1] * big };
      this.notes.add(`{{${name}}} had no size, so we used a normal one. Give it a width and a height in your file.`);
    }
    const { item, grown } = pictureItem(name, box, this.kind, this.paper);
    if (grown) this.notes.add(`The ${name === "qrCode" ? "QR code" : "barcode"} was too small for a scanner, so we made it bigger. Check that it does not cover anything.`);
    const style = this.style(element), radius = parseFloat(style.borderTopLeftRadius) || 0, border = parseFloat(style.borderTopWidth) || 0;
    const round = style.borderTopLeftRadius.includes("%") ? parseFloat(style.borderTopLeftRadius) >= 45 : radius * this.scale >= Math.min(box.w, box.h) * 0.45;
    if (name === "photo" || name === "qrCode") {
      if (round && name === "photo") item.shape = "ELLIPSE"; else if (radius) item.radius = mm(style.borderTopLeftRadius.includes("%") ? (radius / 100) * box.w : radius * this.scale);
      if (border) { item.borderWidth = mm(border * this.scale); item.borderColor = this.colour(style.borderTopColor)?.hex; }
    }
    // The shield that stands in for a school without a logo is drawn in the text colour of its box, so it shows on a dark band.
    if (name === "logo") item.color = this.colour(style.color)?.hex ?? item.color;
    if (turn && item.rotation === undefined) item.rotation = turn;
    this.add(item, layer);
  }

  private async image(element: HTMLImageElement, strength: number, layer: number) {
    if (element.hasAttribute("data-edu-missing")) {
      const { turn: _turn, ...box } = this.box(element); void _turn;
      if (box.w > 2 && box.h > 2) this.add({ type: "IMAGE", name: "Picture to add", ...box, fit: "contain" }, layer);
      return;
    }
    const file = await toPng(element.src, element.naturalWidth, element.naturalHeight);
    if (!file) return;
    const { turn, ...box } = this.box(element), style = this.style(element);
    const id = this.add({ type: "IMAGE", name: element.alt || "Picture", ...box, rotation: turn || undefined, opacity: strength < 1 ? mm(strength) : undefined,
      fit: style.objectFit === "contain" ? "contain" : "cover", radius: mm((parseFloat(style.borderTopLeftRadius) || 0) * this.scale) || undefined }, layer);
    this.pictures.push({ side: this.side, id, file });
  }

  /** A drawing inside the file is turned into a picture; a drawing used as a picture can never run code. */
  private async drawing(element: Element, strength: number, layer: number) {
    const rect = element.getBoundingClientRect();
    const copy = element.cloneNode(true) as Element;
    copy.setAttribute("xmlns", "http://www.w3.org/2000/svg");
    copy.setAttribute("width", String(rect.width)); copy.setAttribute("height", String(rect.height));
    copy.setAttribute("color", this.style(element).color);
    const address = `data:image/svg+xml;charset=utf-8,${encodeURIComponent(new XMLSerializer().serializeToString(copy))}`;
    const file = await toPng(address, rect.width * 4, rect.height * 4);
    if (!file) { this.notes.add("A small drawing could not be read. Add it as a picture."); return; }
    const { turn: _turn, ...box } = this.box(element); void _turn;
    const id = this.add({ type: "IMAGE", name: "Drawing", ...box, fit: "contain", opacity: strength < 1 ? mm(strength) : undefined }, layer);
    this.pictures.push({ side: this.side, id, file });
  }

  private async dataPicture(value: string): Promise<File | null> {
    const address = /url\("?(data:image\/[^")]+)"?\)/.exec(value)?.[1];
    return address ? toPng(address, 0, 0) : null;
  }

  /** Background, border and shadow of a box. For the card itself only the border: its background is already the page. */
  private async shape(element: HTMLElement, style: CSSStyleDeclaration, strength: number, layer: number, page = false) {
    const fill = page ? null : this.colour(style.backgroundColor), blend = page ? null : this.blend(style.backgroundImage);
    const picture = page ? null : await this.dataPicture(style.backgroundImage);
    const { turn, ...box } = this.box(element);
    if (box.w < 0.1 || box.h < 0.05) return;
    const round = style.borderTopLeftRadius.includes("%") ? parseFloat(style.borderTopLeftRadius) >= 45 : parseFloat(style.borderTopLeftRadius) * this.scale >= Math.max(box.w, box.h) * 0.49;
    const radius = mm((style.borderTopLeftRadius.includes("%") ? (parseFloat(style.borderTopLeftRadius) / 100) * element.offsetWidth : parseFloat(style.borderTopLeftRadius) || 0) * this.scale);
    const sides = (["Top", "Right", "Bottom", "Left"] as const).map((side) => {
      const drawn = style[`border${side}Style`] !== "none" && style[`border${side}Style`] !== "hidden";
      return { width: drawn ? parseFloat(style[`border${side}Width`]) || 0 : 0, colour: this.colour(style[`border${side}Color`]) };
    });
    const even = sides.every((side) => side.width === sides[0].width && side.colour?.hex === sides[0].colour?.hex);
    const border = even && sides[0].width > 0 && sides[0].colour ? { borderWidth: mm(sides[0].width * this.scale), borderColor: sides[0].colour.hex, doubleBorder: style.borderTopStyle === "double" || undefined } : {};
    const name = page ? "Page border" : this.nameOf(element, "Box");
    const cut = /^polygon\((?:(?:evenodd|nonzero),)?([^)]+)\)$/.exec(style.clipPath)?.[1];
    const path = cut?.split(",").flatMap((pair) => pair.trim().split(/\s+/).map((value, index) => {
      const size = index === 0 ? element.offsetWidth : element.offsetHeight;
      return Math.round(Math.max(0, Math.min(1000, value.endsWith("%") ? parseFloat(value) * 10 : (parseFloat(value) / size) * 1000)));
    }));
    if (style.clipPath !== "none" && !path) this.notes.add("A cut shape became a plain box. Change it on the screen if needed.");
    if (fill || blend || Object.keys(border).length) {
      this.add({ type: "SHAPE", name, ...box, shape: path ? "PATH" : round ? "ELLIPSE" : "RECT", ...(path ? { path: [path] } : {}), radius: round || path ? undefined : radius || undefined,
        rotation: turn || undefined, fill: fill?.hex, ...(blend ?? {}), ...border, shadow: (!page && style.boxShadow !== "none") || undefined,
        opacity: strength * (blend ? 1 : fill?.alpha ?? 1) < 0.99 ? mm(strength * (blend ? 1 : fill?.alpha ?? 1)) : undefined }, layer);
    }
    if (!even) {
      const at: Box[] = [{ ...box, h: sides[0].width * this.scale }, { ...box, x: box.x + box.w - sides[1].width * this.scale, w: sides[1].width * this.scale },
        { ...box, y: box.y + box.h - sides[2].width * this.scale, h: sides[2].width * this.scale }, { ...box, w: sides[3].width * this.scale }];
      sides.forEach((side, index) => {
        if (side.width && side.colour) this.add({ type: "SHAPE", name: "Line", ...at[index], w: Math.max(0.5, at[index].w), shape: "RECT", fill: side.colour.hex }, layer);
      });
    }
    if (picture) { const id = this.add({ type: "IMAGE", name: "Picture", ...box, fit: style.backgroundSize === "contain" ? "contain" : "cover", radius: radius || undefined }, layer); this.pictures.push({ side: this.side, id, file: picture }); }
  }

  private nameOf(element: Element, fallback: string): string {
    const name = (element.getAttribute("aria-label") || String(element.getAttribute("class") ?? "").split(/\s+/)[0] || "").replace(/[-_]+/g, " ").trim();
    return name ? name.charAt(0).toUpperCase() + name.slice(1) : fallback;
  }

  private onlyWords(element: Element): boolean {
    if (!element.textContent?.trim()) return false;
    return [...element.querySelectorAll("*")].every((child) => {
      const style = this.style(child);
      return child.tagName === "BR" || (style.display === "inline" && !child.matches("img,svg,[data-edu-picture]") && !this.colour(style.backgroundColor) && style.position !== "absolute");
    });
  }

  private words(element: HTMLElement, strength: number, layer: number) {
    const walker = this.page.createTreeWalker(element, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
    const look = (node: Text) => { const s = this.style(node.parentElement!); return [s.color, s.fontSize, s.fontWeight, s.fontFamily, s.textTransform, s.letterSpacing].join("|"); };
    const runs: (Text | "break")[][] = [];
    let last = "";
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      if (node.nodeType === 1) { if ((node as Element).tagName === "BR" && runs.length) runs.at(-1)!.push("break"); continue; }
      const text = node as Text;
      if (!text.nodeValue?.trim()) continue;
      if (look(text) !== last) runs.push([]);
      last = look(text);
      runs.at(-1)!.push(text);
    }
    if (runs.length === 1) this.run(runs[0], element, strength, layer, false);
    else runs.forEach((run) => this.run(run, element, strength, layer, true));
  }

  /** One text item. `part`: only a piece of the line, so it keeps its own place; the last piece may grow to the edge. */
  private run(parts: (Text | "break")[], holder: HTMLElement, strength: number, layer: number, part: boolean) {
    const nodes = parts.filter((entry): entry is Text => entry !== "break");
    if (!nodes.length) return;
    const style = this.style(nodes[0].parentElement!), block = this.style(holder);
    const pre = /pre/.test(style.whiteSpace);
    const text = parts.map((entry) => {
      if (entry === "break") return "\n";
      const value = this.source.get(entry) ?? entry.nodeValue ?? "";
      return pre ? value : value.replace(/\s+/g, " ");
    }).join("").replace(/ *\n */g, "\n").trim().slice(0, 2000);
    if (!text) return;
    const range = this.page.createRange();
    range.setStartBefore(nodes[0]); range.setEndAfter(nodes.at(-1)!);
    const seen = range.getBoundingClientRect(), outer = holder.getBoundingClientRect(), { turn } = this.box(holder);
    if (seen.width < 0.5) return;
    const edge = (name: "Left" | "Right" | "Top" | "Bottom") => (parseFloat(block[`padding${name}`]) || 0) + (parseFloat(block[`border${name}Width`]) || 0);
    const size = parseFloat(style.fontSize), gap = parseFloat(style.lineHeight) / size;
    const flex = /flex|grid/.test(block.display), column = block.flexDirection.startsWith("column");
    const across = flex ? (column ? block.alignItems : block.justifyContent) : style.textAlign, down = flex ? (column ? block.justifyContent : block.alignItems) : "";
    let align = /center/.test(across) ? "center" : /right|end/.test(across) ? "right" : "left";
    let area: Box;
    if (turn) area = { x: outer.left + outer.width / 2 - holder.offsetWidth / 2, y: outer.top + outer.height / 2 - holder.offsetHeight / 2, w: holder.offsetWidth, h: holder.offsetHeight };
    else {
      const left = outer.left + edge("Left"), right = Math.max(outer.right - edge("Right"), seen.right);
      if (part) {
        align = "left";
        const lastOne = this.lastOnLine(range, holder);
        area = { x: seen.left, y: seen.top, w: (lastOne ? right : seen.right) - seen.left, h: seen.height };
      } else area = { x: Math.min(left, seen.left), y: seen.top, w: right - Math.min(left, seen.left), h: seen.height };
      // Our letters can be a little wider than those in the file, so a tight box gets some room.
      const need = seen.width * 1.12;
      if (area.w < need) { const more = need - area.w; area.w = need; if (align === "center") area.x -= more / 2; else if (align === "right") area.x -= more; }
    }
    const tall = Number.isFinite(gap) && gap > 0 ? gap : 1.2, lines = Math.max(1, Math.round(seen.height / (size * tall)));
    const height = Math.max(area.h, lines * size * Math.min(3, Math.max(1.15, tall)));
    area.y -= (height - area.h) / 2; area.h = height;
    const colour = this.colour(style.color), box = this.place(area), strongest = strength * (colour?.alpha ?? 1);
    const weight = Number(style.fontWeight) || 400, spacing = parseFloat(style.letterSpacing);
    this.add({ type: "TEXT", name: this.titleOf(text, holder), ...box, rotation: turn || undefined, text, font: fontFor(style.fontFamily), weight: weight >= 600 ? "BOLD" : weight >= 500 ? "MEDIUM" : "NORMAL",
      size: mm(Math.max(2, Math.min(200, ((size * this.scale) / 25.4) * 72))), color: colour?.hex ?? "#0F172A", align, valign: turn && /center/.test(down) ? "middle" : lines === 1 ? "middle" : "top",
      lineHeight: lines === 1 ? undefined : mm(Math.min(3, Math.max(0.8, tall))), letterSpacing: Number.isFinite(spacing) && spacing > 0 ? mm(((spacing * this.scale) / 25.4) * 72) : undefined,
      uppercase: style.textTransform === "uppercase" || undefined, opacity: strongest < 0.99 ? mm(strongest) : undefined }, layer);
  }

  private lastOnLine(range: Range, holder: HTMLElement): boolean {
    const rest = this.page.createRange();
    rest.setStart(range.endContainer, range.endOffset); rest.setEndAfter(holder.lastChild!);
    if (!rest.toString().trim()) return true;
    return rest.getBoundingClientRect().top >= range.getBoundingClientRect().bottom - 2;
  }

  private titleOf(text: string, holder: Element): string {
    const key = /\{\{(\w+)\}\}/.exec(text)?.[1];
    if (key) return key.replace(/([A-Z])/g, " $1").replace(/^./, (first) => first.toUpperCase());
    return this.nameOf(holder, text.slice(0, 30));
  }
}

function fontFor(family: string): string {
  const name = family.toLowerCase();
  if (/script|cursive|vibes|handwrit|dancing|pacifico|brush/.test(name)) return "SCRIPT";
  if (/playfair|garamond|didot|bodoni|cinzel|cormorant/.test(name)) return "ELEGANT";
  if (/georgia|times|lora|merriweather|cambria|palatino|(^|[ ,"])serif/.test(name) && !/sans-serif/.test(name.split(",")[0])) return /sans/.test(name) ? "CLEAN" : "CLASSIC";
  return /manrope|poppins|montserrat|inter|nunito|outfit|raleway/.test(name) ? "MODERN" : "CLEAN";
}

/** Draws any picture address again as a clean PNG. Null when it cannot be read. */
async function toPng(address: string, width: number, height: number): Promise<File | null> {
  try {
    const picture = new Image();
    picture.src = address;
    await picture.decode();
    let w = width || picture.naturalWidth, h = height || picture.naturalHeight;
    const shrink = Math.min(1, 3500 / Math.max(w, h));
    w = Math.max(1, Math.round(w * shrink)); h = Math.max(1, Math.round(h * shrink));
    const canvas = document.createElement("canvas");
    canvas.width = w; canvas.height = h;
    canvas.getContext("2d")!.drawImage(picture, 0, 0, w, h);
    const blob = await new Promise<Blob | null>((done) => canvas.toBlob(done, "image/png"));
    return blob && new File([blob], "picture.png", { type: "image/png" });
  } catch { return null; }
}
