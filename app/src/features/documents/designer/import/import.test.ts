import { describe, expect, it } from "vitest";
import type { DesignField } from "../designTypes";
import { nearestDetail, paperFor, pictureItem } from "./imported";
import { cleanHtml } from "./readHtml";
import { labelDetail, leftovers, tidy, toLines, understand, type Found } from "./readPicture";
import { starterHtml } from "./starterHtml";

const fields: DesignField[] = ["fullName", "classSection", "rollNumber", "dateOfBirth", "bloodGroup", "profileCode", "institutionName", "institutionAddress", "academicYear"]
  .map((key) => ({ key, label: key.replace(/([A-Z])/g, " $1"), personal: key === "dateOfBirth" }));
const words = (x: number, y: number, text: string, h = 20) => text.split(" ").map((part, index, all) => ({ text: part, sure: 95,
  box: { x: x + all.slice(0, index).join(" ").length * h * 0.6 + (index ? h * 0.6 : 0), y, w: part.length * h * 0.55, h } }));

describe("own HTML files", () => {
  const dangerous = [
    `<script>top.stolen=1</script><p>Card</p>`, `<p onclick="steal()" onmouseover=steal()>Card</p>`, `<img src=x onerror="steal()"><p>Card</p>`,
    `<iframe src="https://bad.example"></iframe><p>Card</p>`, `<form action="https://bad.example"><input name=a><button>go</button></form><p>Card</p>`,
    `<meta http-equiv="refresh" content="0;url=https://bad.example"><p>Card</p>`, `<base href="https://bad.example/"><p>Card</p>`,
    `<link rel=stylesheet href="https://bad.example/a.css"><p>Card</p>`, `<style>@import "https://bad.example/a.css"; p{background:url(https://bad.example/x.png)}</style><p>Card</p>`,
    `<p style="background:url('https://bad.example/x.png')">Card</p>`, `<svg><script>steal()</script><a xlink:href="javascript:steal()"><text>Card</text></a></svg>`,
    `<svg><foreignObject><iframe srcdoc="<script>steal()</script>"></iframe></foreignObject></svg><p>Card</p>`, `<a href="javascript:steal()">Card</a>`,
    `<object data="https://bad.example"></object><embed src="https://bad.example"><p>Card</p>`, `<img srcset="https://bad.example/x.png 2x"><p>Card</p>`,
    `<template><script>steal()</script></template><p>Card</p>`, `<p>Card</p><style></style><style>p{}</sty</style>`, `<body background="https://bad.example/x.png"><p>Card</p>`,
  ];
  it.each(dangerous)("takes out everything that could run or load: %s", (source) => {
    const { html } = cleanHtml(source, fields);
    const page = new DOMParser().parseFromString(html, "text/html");
    expect(page.querySelectorAll("script,iframe,object,embed,form[action],input,button,base,link,template,foreignObject")).toHaveLength(0);
    expect(page.querySelectorAll("meta")).toHaveLength(1);
    expect([...page.querySelectorAll("*")].flatMap((element) => [...element.attributes].map(({ name }) => name)).filter((name) => /^on/i.test(name))).toEqual([]);
    expect(html).not.toMatch(/bad\.example(?!\))|javascript:|steal/);
    expect(page.querySelector("meta")!.getAttribute("content")).toContain("default-src 'none'");
    expect(page.body.textContent).toContain("Card");
  });

  it("explains a file that only draws itself with a script", () => {
    expect(() => cleanHtml(`<div id="app"></div><script>draw()</script>`, fields)).toThrow(/draws itself with a script/);
    expect(() => cleanHtml("", fields)).toThrow(/empty/);
  });

  it("helps with a misspelled name and says what it does not know", () => {
    const { html, notes } = cleanHtml("<p>{{ fullname }} {{rolNumber}} {{favouriteColour}}</p>", fields);
    expect(html).toContain("{{fullName}} {{rollNumber}} favouriteColour");
    expect(notes.join(" ")).toMatch(/\{\{rolNumber\}\}.*\{\{rollNumber\}\}/);
    expect(notes.join(" ")).toContain("{{favouriteColour}}");
  });

  it.each([["ID_CARD", "STUDENT"], ["ID_CARD", "STAFF"], ["CERTIFICATE", "STUDENT"]] as const)("gives a starter file that needs no cleaning: %s %s", (kind, holder) => {
    const source = starterHtml(kind, holder);
    expect(source).toContain("{{fullName}}");
    expect(source).toContain("{{qrCode}}");
    expect(source.replace(/<!--[\s\S]*?-->/g, "")).not.toMatch(/<script|https?:/);
  });
});

describe("own pictures", () => {
  const card = [...words(200, 40, "SUNRISE", 50), ...words(200, 100, "INTERNATIONAL SCHOOL", 26), ...words(150, 250, "STUDENT IDENTITY CARD"), ...words(150, 620, "ARAV SHARMA", 34),
    ...words(150, 680, "Class"), ...words(330, 680, "IX - B"), ...words(150, 720, "Roll No."), ...words(330, 720, "23"), ...words(150, 760, "D.0.B"), ...words(330, 760, "15-05-2010"),
    ...words(150, 800, "Blood Group :"), ...words(420, 800, "B+"), ...words(150, 840, "ID No."), ...words(330, 840, "SIS/2024/0231"), ...words(100, 1000, "www.sunrise.edu.in")];
  const found = understand(toLines(card), "ID_CARD", fields);
  const as = (key: string) => found.filter((item) => item.as === key).map((item) => item.text);

  it("finds the live details behind their labels, so no sample detail stays", () => {
    expect(as("fullName")).toEqual(["ARAV SHARMA"]);
    expect(as("classSection")).toEqual(["IX - B"]);
    expect(as("rollNumber")).toEqual(["23"]);
    expect(as("dateOfBirth")).toEqual(["15-05-2010"]);
    expect(as("bloodGroup")).toEqual(["B+"]);
    expect(as("profileCode")).toEqual(["SIS/2024/0231"]);
    expect(as("institutionName")).toEqual(["SUNRISE INTERNATIONAL SCHOOL"]);
    expect(as("words")).toEqual(expect.arrayContaining(["STUDENT IDENTITY CARD", "Class", "ID No."]));
  });
  it("warns about words that look like somebody's own", () => {
    const item = (text: string): Found => ({ id: text, text, as: "words", x: 0, y: 0, w: 1, h: 1, sure: true });
    expect(leftovers(["SIS/2024/0231", "15-05-2010", "0120-1234567", "www.a.in", "LEARN", "Class"].map(item)).map(({ text }) => text)).toEqual(["SIS/2024/0231", "15-05-2010", "0120-1234567", "www.a.in"]);
  });
  it("knows labels, also with an O read as zero", () => {
    expect([labelDetail("D.0.B :"), labelDetail("Roll No."), labelDetail("Class & Section"), labelDetail("Learn")]).toEqual(["dateOfBirth", "rollNumber", "classSection", null]);
  });
  it("takes letters inside a logo and the number beside a barcode away with the picture", () => {
    const at = (id: string, as: string, x: number, y: number, w: number, h: number): Found => ({ id, as, x, y, w, h, text: id, sure: true });
    const kept = tidy([at("logo", "logo", 0, 0, 100, 100), at("code", "barcode", 500, 300, 40, 200)], [at("TY", "words", 40, 40, 10, 10), at("0231", "words", 545, 380, 12, 40), at("Class", "words", 150, 400, 50, 20)]);
    expect(kept.map((item) => item.id)).toEqual(["logo", "code", "Class"]);
    expect(kept[1].x + kept[1].w).toBeGreaterThanOrEqual(557);
  });
});

describe("imported sizes and codes", () => {
  it("chooses the nearest paper and keeps codes readable", () => {
    expect(paperFor("ID_CARD", 540, 856)).toEqual({ width: 54, height: 85.6 });
    expect(paperFor("CERTIFICATE", 1188, 840)).toEqual({ width: 297, height: 210 });
    const page = { width: 54, height: 85.6 }, upright = pictureItem("barcode", { x: 44, y: 26, w: 7, h: 22 }, "ID_CARD", page);
    expect(upright.grown).toBe(true);
    expect(upright.item).toMatchObject({ type: "BARCODE", w: 36, rotation: 90 });
    expect(pictureItem("qrCode", { x: 1, y: 1, w: 5, h: 5 }, "ID_CARD", page).item.w).toBeGreaterThanOrEqual(12);
    expect(nearestDetail("favouriteColour", fields)).toBeNull();
  });
});
