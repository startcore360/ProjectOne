import { describe, expect, it } from "vitest";
import { buildAllCollegeSetupSteps, buildCollegeSetupSteps } from "./collegeSetupSteps";
import type { SetupStatus } from "../api/institutionService";

const empty: SetupStatus = {
  academicSessionId: null, sessionLabel: null, sessions: 0, classes: 0, sections: 0, subjects: 0, classSubjects: 0,
  classesWithSubjects: 0, teacherSlotsNeeded: 0, teacherSlotsFilled: 0, classTeachersSet: 0, weeklyOffRules: 0,
  bellSchedules: 0, timetableSlots: 0,
};

describe("collegeSetupSteps", () => {
  it("treats missing college counts as 0 and lists steps in order", () => {
    const steps = buildCollegeSetupSteps(empty);
    expect(steps.map((s) => s.id)).toEqual([
      "year", "departments", "hod", "programs", "semesters", "sections", "courses", "semester-courses",
      "faculty", "mentors", "weekly-off", "periods", "timetable",
    ]);
    expect(steps.every((s) => !s.done)).toBe(true);
    expect(steps.find((s) => s.id === "periods")?.to).toBe("/admin/setup/structure?tab=periods");
  });

  it("marks steps done from the counts", () => {
    const steps = buildCollegeSetupSteps({
      ...empty, sessions: 1, departments: 2, departmentsWithHod: 1, programs: 1, programYears: 3, semesters: 6,
      semesterSections: 6, subjects: 10, semestersWithCourses: 6, facultySlotsNeeded: 4, facultySlotsFilled: 4, mentorsSet: 2,
    });
    const done = Object.fromEntries(steps.map((s) => [s.id, s.done]));
    expect(done).toMatchObject({ year: true, departments: true, hod: false, programs: true, semesters: true, sections: true, courses: true, "semester-courses": true, faculty: true, mentors: true });
    expect(steps.find((s) => s.id === "hod")?.detail).toBe("1 of 2 departments have a HOD");
  });

  it("merges the other steps in the college order", () => {
    const all = buildAllCollegeSetupSteps(empty, [
      { key: "notice", label: "n", done: false, path: "/notices", hint: "h" },
      { key: "staff", label: "s", done: false, path: "/university/staff", hint: "h" },
      { key: "program", label: "p", done: false, path: "/x", hint: "h" },
    ]);
    const ids = all.map((s) => s.id);
    expect(ids).toContain("staff");
    expect(ids).not.toContain("program");
    expect(ids.indexOf("staff")).toBeGreaterThan(ids.indexOf("semester-courses"));
    expect(ids.indexOf("staff")).toBeLessThan(ids.indexOf("faculty"));
    expect(ids[ids.length - 1]).toBe("notice");
    expect(all.find((s) => s.id === "staff")?.to).toBe("/admin/staff");
  });
});
