import { describe, expect, it } from "vitest";
import { addBack, addItem, changeItem, codeChoice, codeIsCovered, coloursOf, emptyPage, freePlace, itemAt, makeItem, matchChoice, moveInFront, removeItem, removeWrongDetails, setCodes, showsName, snap, staleWords, swapColour, wrongDetails } from "./designModel";
import type { Design, DesignField, DesignItem, DesignLibrary } from "./designTypes";

const item = (id: string, x: number, y: number, w: number, h: number, more: object = {}): DesignItem => ({ id, type: "TEXT", name: id, x, y, w, h, ...more });
const design: Design = {
  version: 2, kind: "ID_CARD", page: { width: 54, height: 85.6 }, back: null, kept: "yes",
  front: { fill: "#FFFFFF", gradient: ["#102a56", "#0B7285"], elements: [item("e1", 0, 0, 54, 30, { fill: "#102A56" }), item("e2", 10, 10, 20, 5, { color: "#102A56", unknown: 7 })] },
};

describe("designModel", () => {
  it("changes one item and keeps every other setting, without touching the old design", () => {
    const next = changeItem(design, "front", "e2", { x: 12.3456, color: undefined });
    expect(next.front.elements[1]).toEqual({ id: "e2", type: "TEXT", name: "e2", x: 12.35, y: 10, w: 20, h: 5, unknown: 7 });
    expect(next.kept).toBe("yes");
    expect(design.front.elements[1].x).toBe(10);
  });

  it("picks the small thing on top of a big shape", () => {
    expect(itemAt(design.front.elements, 15, 12)?.id).toBe("e2");
    expect(itemAt(design.front.elements, 50, 28)?.id).toBe("e1");
    expect(itemAt(design.front.elements, 5, 80)).toBeUndefined();
  });

  it("does not pick a hidden thing", () => {
    expect(itemAt(changeItem(design, "front", "e2", { visible: false }).front.elements, 15, 12)?.id).toBe("e1");
  });

  it("pulls a dragged item to the page middle, and leaves it alone when it is far", () => {
    const pulled = snap(design, "front", design.front.elements[1], 16.6, 60, 1);
    expect(pulled.x).toBeCloseTo(17);
    expect(pulled.guides.x).toBeCloseTo(27);
    expect(pulled.y).toBe(60);
  });

  it("changes a colour everywhere, whatever its letter case", () => {
    expect(coloursOf(design)[0]).toBe("#102A56");
    const next = swapColour(design, "#102A56", "#7A1F3D");
    expect(next.front.gradient).toEqual(["#7A1F3D", "#0B7285"]);
    expect(next.front.elements[0].fill).toBe("#7A1F3D");
    expect(next.front.elements[1].color).toBe("#7A1F3D");
  });

  it("gives new items their own id on both sides, and keeps them on the page", () => {
    const two = addBack(design);
    const first = addItem(two, "back", makeItem("qr", two));
    const second = addItem(first.design, "front", makeItem("seal", two));
    expect(new Set([first.id, second.id, "e1", "e2"]).size).toBe(4);
    const qr = first.design.back!.elements[0];
    expect(qr.x + qr.w).toBeLessThanOrEqual(54);
    expect(qr.w).toBeGreaterThanOrEqual(12);
  });

  it("keeps the corner items of an empty page on a smaller paper", () => {
    const base: Design = { ...design, kind: "CERTIFICATE", page: { width: 297, height: 210 }, front: { elements: [item("qr", 255, 160, 28, 28)] } };
    const qr = emptyPage(base, 148, 210).front.elements[0];
    expect([qr.x, qr.y]).toEqual([106, 160]);
  });

  it("orders and removes items", () => {
    expect(moveInFront(design, "front", "e1", "front").front.elements.map((entry) => entry.id)).toEqual(["e2", "e1"]);
    expect(removeItem(design, "front", "e1").front.elements).toHaveLength(1);
  });
});

describe("the right details for the right person", () => {
  const page = (...elements: DesignItem[]): Design => ({ version: 2, kind: "ID_CARD", page: { width: 54, height: 85.6 }, back: null, front: { fill: "#FFFFFF", elements } });
  const words = (id: string, text: string, x: number, y: number, w = 20, more: object = {}) => item(id, x, y, w, 5, { text, ...more });
  const field = (key: string, label: string) => ({ key, label, sample: "", personal: false }) as unknown as DesignField;
  const library = (...fields: DesignField[]) => ({ designs: [], fields }) as unknown as DesignLibrary;
  const student = library(field("fullName", "Full name"), field("classSection", "Class and section"), field("rollNumber", "Roll number"));
  const staff = library(field("fullName", "Full name"), field("designation", "Designation"), field("department", "Department"));
  const texts = (design: Design) => design.front.elements.map((entry) => entry.text);

  it("needs the name on the front, visible and inside the page", () => {
    const name = words("n", "{{fullName}}", 5, 40, 44);
    expect(showsName(page(name))).toBe(true);
    expect(showsName(page(words("n", "Arav Sharma", 5, 40)))).toBe(false);
    expect(showsName(page({ ...name, visible: false }))).toBe(false);
    expect(showsName(page({ ...name, opacity: 0.1 }))).toBe(false);
    expect(showsName(page({ ...name, x: 40 }))).toBe(false);
    expect(showsName({ ...page(), back: { fill: "#FFFFFF", elements: [name] } })).toBe(false);
  });

  it("shows the QR code, the barcode, both or none, and remembers their place", () => {
    const start = page(item("q", 3, 60, 16, 16, { type: "QR" }));
    const all = setCodes(start, "BOTH");
    expect(codeChoice(all)).toBe("BOTH");
    expect(codeIsCovered(all)).toBe(false);
    const none = setCodes(all, "NONE");
    expect(codeChoice(none)).toBe("NONE");
    const back = setCodes(none, "QR");
    expect(codeChoice(back)).toBe("QR");
    expect(back.front.elements.find((entry) => entry.type === "QR")).toMatchObject({ x: 3, y: 60, w: 16 });
  });

  it("sees a code that lies on words, also when it stands upright", () => {
    expect(codeIsCovered(page(item("q", 3, 60, 16, 16, { type: "QR" }), words("t", "Words", 5, 64)))).toBe(true);
    const upright = item("b", 20, 40, 40, 8, { type: "BARCODE", rotation: 90 });
    expect(codeIsCovered(page(upright, words("t", "Words", 20, 41, 10)))).toBe(false);
    expect(codeIsCovered(page(upright, words("t", "Words", 30, 25, 20)))).toBe(true);
  });

  it("keeps off the name when the card is full", () => {
    const full = page(words("n", "{{fullName}}", 2, 5, 50), ...Array.from({ length: 13 }, (_, row) => words(`t${row}`, "Words", 2, 12 + row * 5.5, 50)));
    const place = freePlace(full, "front", makeItem("barcode", full)) as DesignItem;
    expect(place.y).toBeGreaterThanOrEqual(10);
    expect(place.x + place.w).toBeLessThanOrEqual(54);
  });

  it("turns a student card into a staff card, and back", () => {
    const card = page(words("t", "STUDENT IDENTITY CARD", 5, 5, 44), words("n", "{{fullName}}", 5, 20, 44), words("l", "Class :", 5, 30), words("c", "{{classSection}}", 28, 30), words("m", "Our own motto", 5, 70, 40));
    const changed = matchChoice(card, student, staff);
    expect(texts(changed)).toEqual(["STAFF IDENTITY CARD", "{{fullName}}", "Designation :", "{{designation}}", "Our own motto"]);
    expect(wrongDetails(changed, staff.fields)).toEqual([]);
    expect(texts(matchChoice(changed, staff, student))[3]).toBe("{{classSection}}");
    expect(matchChoice(page(words("m", "Our own motto", 5, 5)), student, staff).front.elements[0].text).toBe("Our own motto");
  });

  it("finds and removes details the other kind of person does not have, with their label", () => {
    const card = page(words("n", "{{fullName}}", 5, 20, 44), words("l", "Roll No.", 5, 30), words("r", "{{rollNumber}}", 28, 30), words("m", "Motto", 5, 70));
    expect(wrongDetails(card, staff.fields)).toEqual(["rollNumber"]);
    expect(texts(removeWrongDetails(card, staff.fields))).toEqual(["{{fullName}}", "Motto"]);
  });

  it("points at titles of the other kind", () => {
    expect(staleWords(page(words("t", "Student card", 5, 5)), "STAFF")).toEqual(["Student card"]);
    expect(staleWords(page(words("t", "Student card", 5, 5)), "STUDENT")).toEqual([]);
    expect(staleWords(page(words("t", "Bonafide certificate", 5, 5)), "DEGREE")).toEqual(["Bonafide certificate"]);
  });
});
