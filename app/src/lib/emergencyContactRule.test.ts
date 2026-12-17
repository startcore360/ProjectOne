import { describe, expect, it } from "vitest";
import { emergencyContactProblems } from "./emergencyContactRule";

describe("emergencyContactProblems", () => {
  it("accepts an empty contact, including a phone field holding only the country code", () => {
    expect(emergencyContactProblems({ name: "", relationship: "", mobile: "+91" })).toEqual({});
  });

  it("accepts a name and mobile without a relationship", () => {
    expect(emergencyContactProblems({ name: "Asha Rao", relationship: "", mobile: "+919876543210" })).toEqual({});
  });

  it("asks for the name when only a mobile is given", () => {
    expect(emergencyContactProblems({ name: "", relationship: "", mobile: "+919876543210" })).toEqual({
      name: "Enter the emergency contact's name.",
    });
  });

  it("asks for the mobile when a name or relationship is given without one", () => {
    expect(emergencyContactProblems({ name: "Asha Rao", relationship: "", mobile: "" }).mobile).toBe(
      "Enter the emergency contact's mobile number.",
    );
    expect(emergencyContactProblems({ name: "", relationship: "Spouse", mobile: "" })).toEqual({
      name: "Enter the emergency contact's name.",
      mobile: "Enter the emergency contact's mobile number.",
    });
  });

  it("reports a badly formed mobile", () => {
    expect(emergencyContactProblems({ name: "Asha Rao", mobile: "+9112" }).mobile).toBeTruthy();
  });
});
