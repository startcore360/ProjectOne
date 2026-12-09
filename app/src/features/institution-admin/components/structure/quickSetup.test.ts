import { describe, expect, it } from "vitest";
import type { CourseOfferingItem, SchoolClassItem, SectionItem, SubjectItem } from "../../api/institutionService";
import {
  existingOfferingKeys,
  classNames,
  makeSubjectCode,
  offeringKey,
  planClassesAndSections,
  planSubjects,
  planTotals,
  sectionNames,
  nextClassOrder,
  autoSectionNames,
  sortClasses,
  swapOrders,
  MAX_BULK_SECTIONS,
} from "./quickSetup";

const cls = (classId: string, className: string, displayOrder: number, status = "ACTIVE") =>
  ({ classId, className, displayOrder, status }) as SchoolClassItem;

describe("classNames", () => {
  it("builds Class 1 to Class 10 and puts extra names first", () => {
    const { names, problem } = classNames({ prefix: "Class ", from: 1, to: 10, extras: "Nursery, LKG, UKG" });
    expect(problem).toBeNull();
    expect(names.slice(0, 4)).toEqual(["Nursery", "LKG", "UKG", "Class 1"]);
    expect(names).toHaveLength(13);
  });
  it("explains a wrong range or too many classes in plain words", () => {
    expect(classNames({ prefix: "Class ", from: 5, to: 2, extras: "" }).problem).toMatch(/same as or higher/);
    expect(classNames({ prefix: "Class ", from: 1, to: 40, extras: "" }).problem).toMatch(/at most 20/);
    expect(classNames({ prefix: "Class ", from: Number.NaN, to: Number.NaN, extras: "" }).problem).toMatch(/first and last class number/);
    expect(classNames({ prefix: "", from: Number.NaN, to: Number.NaN, extras: "Nursery" }).names).toEqual(["Nursery"]);
  });
});

describe("sectionNames", () => {
  it("accepts a list, or a letter range", () => {
    expect(sectionNames("A, B, c").names).toEqual(["A", "B", "c"]);
    expect(sectionNames("A-D").names).toEqual(["A", "B", "C", "D"]);
    expect(sectionNames("").names).toEqual([]);
    expect(sectionNames("D-A").problem).toMatch(/second letter/);
  });
});

describe("planClassesAndSections", () => {
  it("skips classes and sections that already exist and numbers new ones after the last", () => {
    const classes = [cls("c1", "Class 1", 0), cls("c2", "Old", 5, "ARCHIVED")];
    const sections = [{ sectionId: "s1", classId: "c1", sectionName: "A", status: "ACTIVE", academicSessionId: "y1" }] as SectionItem[];
    const plan = planClassesAndSections(["class 1", "Class 2"], ["A", "B"], classes, sections, "y1");
    expect(plan[0]).toMatchObject({ exists: true, classId: "c1" });
    expect(plan[0].sections).toEqual([{ name: "A", exists: true }, { name: "B", exists: false }]);
    expect(plan[1]).toMatchObject({ exists: false, displayOrder: 1 });
    expect(planTotals(plan)).toEqual({ newClasses: 1, existingClasses: 1, newSections: 3, existingSections: 1 });
  });
  it("treats the same section name in another academic year as new", () => {
    const sections = [{ sectionId: "s1", classId: "c1", sectionName: "A", status: "ACTIVE", academicSessionId: "other" }] as SectionItem[];
    const plan = planClassesAndSections(["Class 1"], ["A"], [cls("c1", "Class 1", 0)], sections, "y1");
    expect(plan[0].sections[0].exists).toBe(false);
  });
});

describe("subjects", () => {
  it("makes short unique codes", () => {
    const taken = new Set<string>(["MATH"]);
    expect(makeSubjectCode("Mathematics", taken)).toBe("MATH2");
    expect(makeSubjectCode("Moral Science", new Set())).toBe("MS");
    expect(makeSubjectCode("Drawing", new Set())).toBe("DRAW");
    expect(makeSubjectCode("7", new Set()).length).toBeGreaterThanOrEqual(2);
  });
  it("plans ticked and typed subjects and skips ones that already exist", () => {
    const existing = [{ subjectId: "x", subjectCode: "ENG", subjectName: "English", status: "ACTIVE" }] as SubjectItem[];
    const { toCreate, skipped } = planSubjects(["English", "Mathematics"], "Drawing, mathematics", existing);
    expect(skipped).toEqual(["English"]);
    expect(toCreate.map((s) => s.name)).toEqual(["Mathematics", "Drawing"]);
    expect(new Set(toCreate.map((s) => s.code)).size).toBe(2);
  });
  it("finds the class and subject pairs that already exist for a year", () => {
    const offerings = [
      { courseOfferingId: "o1", subjectId: "s1", classId: "c1", academicSessionId: "y1" },
      { courseOfferingId: "o2", subjectId: "s2", classId: "c1", academicSessionId: "y2" },
    ] as CourseOfferingItem[];
    const keys = existingOfferingKeys(offerings, "y1");
    expect(keys.has(offeringKey("c1", "s1"))).toBe(true);
    expect(keys.has(offeringKey("c1", "s2"))).toBe(false);
  });
});

describe("class order helpers", () => {
  it("puts a new class at the end", () => {
    expect(nextClassOrder([])).toBe(0);
    expect(nextClassOrder([cls("a", "LKG", 0), cls("b", "Grade 1", 5)])).toBe(6);
  });
  it("names sections as letters or numbers", () => {
    expect(autoSectionNames(3, "letters")).toEqual(["A", "B", "C"]);
    expect(autoSectionNames(3, "numbers")).toEqual(["1", "2", "3"]);
    expect(autoSectionNames(0, "letters")).toEqual([]);
    expect(autoSectionNames(99, "letters")).toHaveLength(MAX_BULK_SECTIONS);
  });
  it("sorts by position, then name", () => {
    const list = sortClasses([cls("a", "Grade 2", 2), cls("b", "LKG", 0), cls("c", "Grade 1", 2)]);
    expect(list.map((c) => c.className)).toEqual(["LKG", "Grade 1", "Grade 2"]);
  });
  it("swaps two positions, even equal ones", () => {
    expect(swapOrders(cls("a", "A", 1), cls("b", "B", 4))).toEqual({ upper: 4, lower: 1 });
    expect(swapOrders(cls("a", "A", 2), cls("b", "B", 2))).toEqual({ upper: 3, lower: 2 });
  });
});
