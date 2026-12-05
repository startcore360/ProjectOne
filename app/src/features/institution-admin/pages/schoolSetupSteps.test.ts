import { describe, expect, it } from "vitest";
import type { SetupStatus } from "../api/institutionService";
import { buildSchoolSetupSteps } from "./schoolSetupSteps";

const empty: SetupStatus = {
  academicSessionId: null,
  sessionLabel: null,
  sessions: 0,
  classes: 0,
  sections: 0,
  subjects: 0,
  classSubjects: 0,
  classesWithSubjects: 0,
  teacherSlotsNeeded: 0,
  teacherSlotsFilled: 0,
  classTeachersSet: 0,
  bellSchedules: 0,
  timetableSlots: 0,
};

describe("buildSchoolSetupSteps", () => {
  it("starts with nothing done on a new school and points the classes step at the classes tab", () => {
    const steps = buildSchoolSetupSteps(empty, "inst-1");
    expect(steps.map((s) => s.id)).toEqual(["year", "classes", "subjects", "class-subjects", "teachers", "class-teachers", "bell", "timetable"]);
    expect(steps.some((s) => s.done)).toBe(false);
    expect(steps[1].to).toContain("tab=classes");
    expect(steps[0].to).toBe("/admin/institutions/inst-1");
  });

  it("marks steps done from real counts and uses plain wording", () => {
    const steps = buildSchoolSetupSteps(
      { ...empty, sessions: 1, sessionLabel: "2026-27", classes: 10, sections: 40, subjects: 8, classesWithSubjects: 10, teacherSlotsNeeded: 320, teacherSlotsFilled: 120 },
      "inst-1",
    );
    const byId = Object.fromEntries(steps.map((s) => [s.id, s]));
    expect(byId.year.done).toBe(true);
    expect(byId.classes.done).toBe(true);
    expect(byId.classes.detail).toBe("10 classes, 40 sections");
    expect(byId.classes.to).toContain("tab=sections");
    expect(byId["class-subjects"].done).toBe(true);
    expect(byId.teachers.done).toBe(false);
    expect(byId.teachers.detail).toBe("120 of 320 filled");
    expect(byId["class-teachers"].done).toBe(false);
  });

  it("does not call teachers done when nothing needs a teacher yet", () => {
    const steps = buildSchoolSetupSteps({ ...empty, teacherSlotsNeeded: 0, teacherSlotsFilled: 0 }, "i");
    expect(steps.find((s) => s.id === "teachers")?.done).toBe(false);
  });
});
