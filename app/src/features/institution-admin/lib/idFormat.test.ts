import { describe, expect, it } from "vitest";
import {
  ID_FORMAT_PRESETS,
  previewIdFormat,
  suggestInstitutionCode,
  suggestShortCode,
} from "./idFormat";

const NOW = new Date("2026-11-29T10:00:00Z");

describe("suggestInstitutionCode", () => {
  it("makes a short code from the first letters of the name, skipping filler words", () => {
    expect(suggestInstitutionCode("Northbridge College of Engineering")).toBe("NCE-01");
    expect(suggestInstitutionCode("Greenwood Public School")).toBe("GPS-01");
  });

  it("uses the start of a one-word name", () => {
    expect(suggestInstitutionCode("Lakeside")).toBe("LAKE-01");
  });

  it("suggests nothing until there is something to work from", () => {
    expect(suggestInstitutionCode("")).toBe("");
    expect(suggestInstitutionCode("  ")).toBe("");
  });

  it("only ever returns characters the server accepts (A-Z, 0-9, - and _; 2 to 20 long)", () => {
    for (const name of ["St. Mary's (Girls) High", "Delhi Public School, R.K. Puram", "École #1"]) {
      const code = suggestInstitutionCode(name);
      if (code) expect(code).toMatch(/^[A-Z0-9_-]{2,20}$/);
    }
  });
});

describe("previewIdFormat", () => {
  it("turns a pattern into a real-looking first ID", () => {
    expect(previewIdFormat("{INST}-{YYYY}-{SEQ:4}", "NBC-01", NOW)).toBe("NBC-01-2026-0001");
    expect(previewIdFormat("{INST}-ST-{YY}-{SEQ:5}", "NBC", NOW)).toBe("NBC-ST-26-00001");
  });

  it("uses a placeholder when no code is chosen yet", () => {
    expect(previewIdFormat("{INST}-{SEQ:3}", "", NOW)).toBe("CODE-001");
  });
});

describe("ID format presets", () => {
  it("are all valid for the server: exactly one {SEQ:n} with n from 3 to 10 (staff may be blank for HR)", () => {
    for (const preset of [...ID_FORMAT_PRESETS.student, ...ID_FORMAT_PRESETS.staff]) {
      if (preset.value === "") continue;
      const seq = preset.value.match(/\{SEQ:(\d+)\}/g) ?? [];
      expect(seq, preset.label).toHaveLength(1);
      const width = Number(/\d+/.exec(seq[0] ?? "")?.[0]);
      expect(width).toBeGreaterThanOrEqual(3);
      expect(width).toBeLessThanOrEqual(10);
    }
  });

  it("never offers a blank student pattern (every student needs an ID)", () => {
    expect(ID_FORMAT_PRESETS.student.some((preset) => preset.value === "")).toBe(false);
  });
});

describe("suggestShortCode", () => {
  it("builds a short code from the main words", () => {
    expect(suggestShortCode("Computer Science and Engineering")).toBe("CSE");
    expect(suggestShortCode("Bachelor of Technology in Computer Science")).toBe("BTCS");
  });

  it("uses the start of a one-word name and respects the length limit", () => {
    expect(suggestShortCode("Mathematics")).toBe("MATH");
    expect(suggestShortCode("A B C D E F G H I J", 4)).toBe("ABCD");
  });

  it("gives nothing for an empty name", () => {
    expect(suggestShortCode("")).toBe("");
  });
});
