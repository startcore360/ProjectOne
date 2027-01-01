import { describe, expect, it } from "vitest";
import type { LateFeeTerms } from "../api/lateFeeService";
import { ruleExample, ruleSentence } from "./lateFeeText";

const rule = (over: Partial<LateFeeTerms>): LateFeeTerms => ({ calculationMode: "FLAT_DAILY", graceDays: 0, amountOrPercent: 10, capAmount: null, ...over });

describe("late fee rule in words", () => {
  it("shows a day rule with its sum", () => {
    expect(ruleSentence(rule({}))).toBe("₹10.00 for each day late, with no maximum.");
    expect(ruleExample(rule({}))).toBe("Example: 10 days late = 10 × ₹10.00 = ₹100.00.");
  });

  it("counts free days first and stops at the maximum", () => {
    const terms = rule({ graceDays: 1, capAmount: 60 });
    expect(ruleSentence(terms)).toBe("₹10.00 for each day late, after 1 day free, up to ₹60.00.");
    expect(ruleExample(terms)).toBe("Example: 11 days late (1 day free, 10 charged) = 10 × ₹10.00 = ₹100.00, but it stops at the maximum of ₹60.00.");
  });

  it("shows a month rule and no late fee", () => {
    const month = rule({ calculationMode: "PERCENTAGE_MONTHLY", amountOrPercent: 2 });
    expect(ruleSentence(month)).toBe("2% of the fee for each month late, with no maximum.");
    expect(ruleExample(month)).toContain("3 months late = 3 × ₹200.00 = ₹600.00.");
    expect(ruleSentence(rule({ calculationMode: "NONE" }))).toBe("No late fee.");
  });
});
