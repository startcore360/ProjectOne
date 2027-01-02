import { describe, expect, it } from "vitest";
import { checkPaper } from "./examPaperRules";

const ok = { startTime: "09:00", endTime: "10:00", maxMarks: "50", passMarks: "18" };

describe("checkPaper (EX-06)", () => {
  it("accepts a correct paper", () => expect(checkPaper(ok)).toBeNull());
  it.each([
    [{ endTime: "08:00" }, "endTime"],
    [{ endTime: "09:00" }, "endTime"],
    [{ maxMarks: "0" }, "maxMarks"],
    [{ passMarks: "" }, "passMarks"],
    [{ passMarks: "51" }, "passMarks"],
  ])("points at the wrong field for %o", (over, field) =>
    expect(checkPaper({ ...ok, ...over })?.field).toBe(field));
});
