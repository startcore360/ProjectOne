import type { CourseOfferingItem, SchoolClassItem, SectionItem, SubjectItem } from "../../api/institutionService";

/** Pure helpers for adding classes, sections and subjects in bulk. No network, so everything here is easy to test. */

export const STANDARD_SUBJECTS: ReadonlyArray<{ name: string; code: string }> = [
  { name: "English", code: "ENG" },
  { name: "Mathematics", code: "MATH" },
  { name: "Science", code: "SCI" },
  { name: "Social Studies", code: "SST" },
  { name: "Hindi", code: "HIN" },
  { name: "Kannada", code: "KAN" },
  { name: "Sanskrit", code: "SAN" },
  { name: "Computer Science", code: "CS" },
  { name: "Environmental Studies", code: "EVS" },
  { name: "General Knowledge", code: "GK" },
  { name: "Physics", code: "PHY" },
  { name: "Chemistry", code: "CHEM" },
  { name: "Biology", code: "BIO" },
  { name: "History", code: "HIST" },
  { name: "Geography", code: "GEO" },
  { name: "Art", code: "ART" },
  { name: "Music", code: "MUS" },
  { name: "Physical Education", code: "PE" },
];

export const MAX_BULK_CLASSES = 20;
export const MAX_BULK_SECTIONS = 12;
const CLASS_NAME_MAX = 30;
const SECTION_NAME_MAX = 20;

const splitList = (text: string) =>
  text
    .split(/[\n,;]+/)
    .map((part) => part.trim())
    .filter(Boolean);

const unique = (values: string[]) => {
  const seen = new Set<string>();
  return values.filter((value) => {
    const key = value.toLowerCase();
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
};

export type ClassInput = { prefix: string; from: number; to: number; extras: string };

/** "Class 1" to "Class 10", with optional extra names (Nursery, LKG...) first. Returns problems in plain words. */
export function classNames(input: ClassInput): { names: string[]; problem: string | null } {
  const extras = unique(splitList(input.extras));
  const hasRange = Number.isInteger(input.from) && Number.isInteger(input.to);
  let numbered: string[] = [];
  if (hasRange) {
    if (input.to < input.from) return { names: [], problem: "“To” must be the same as or higher than “From”." };
    if (input.from < 0 || input.to > 99) return { names: [], problem: "Use class numbers from 0 to 99." };
    numbered = Array.from({ length: input.to - input.from + 1 }, (_, i) => `${input.prefix}${input.from + i}`.trim());
  } else if (extras.length === 0) {
    return { names: [], problem: "Enter the first and last class number, or list the classes by name." };
  }
  const names = unique([...extras, ...numbered]);
  if (names.length > MAX_BULK_CLASSES) return { names, problem: `Add at most ${MAX_BULK_CLASSES} classes at a time.` };
  const tooLong = names.find((name) => name.length > CLASS_NAME_MAX);
  if (tooLong) return { names, problem: `“${tooLong}” is too long. A class name can have up to ${CLASS_NAME_MAX} letters.` };
  return { names, problem: null };
}

/** "A, B, C" or "A-D" (single letters) into section names. */
export function sectionNames(text: string): { names: string[]; problem: string | null } {
  const trimmed = text.trim();
  if (!trimmed) return { names: [], problem: null };
  const range = /^([A-Za-z])\s*-\s*([A-Za-z])$/.exec(trimmed);
  let names: string[];
  if (range) {
    const a = range[1].toUpperCase().charCodeAt(0);
    const b = range[2].toUpperCase().charCodeAt(0);
    if (b < a) return { names: [], problem: "In a range such as A-D, the second letter must come after the first." };
    names = Array.from({ length: b - a + 1 }, (_, i) => String.fromCharCode(a + i));
  } else {
    names = unique(splitList(trimmed));
  }
  if (names.length > MAX_BULK_SECTIONS) return { names, problem: `Add at most ${MAX_BULK_SECTIONS} sections per class.` };
  const tooLong = names.find((name) => name.length > SECTION_NAME_MAX);
  if (tooLong) return { names, problem: `“${tooLong}” is too long. A section name can have up to ${SECTION_NAME_MAX} letters.` };
  return { names, problem: null };
}

export type ClassPlanItem = { name: string; exists: boolean; classId?: string; displayOrder: number; sections: { name: string; exists: boolean }[] };

const same = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** What will be created and what is already there. Existing names are skipped, never changed. */
export function planClassesAndSections(
  classNameList: string[],
  sectionNameList: string[],
  existingClasses: SchoolClassItem[],
  existingSections: SectionItem[],
  sessionId: string,
): ClassPlanItem[] {
  const active = existingClasses.filter((item) => item.status === "ACTIVE");
  let nextOrder = active.reduce((max, item) => Math.max(max, item.displayOrder), -1) + 1;
  return classNameList.map((name) => {
    const found = active.find((item) => same(item.className, name));
    const order = found ? found.displayOrder : nextOrder++;
    const sections = sectionNameList.map((sectionName) => ({
      name: sectionName,
      exists:
        Boolean(found) &&
        existingSections.some(
          (s) => s.status === "ACTIVE" && s.classId === found!.classId && s.academicSessionId === sessionId && same(s.sectionName, sectionName),
        ),
    }));
    return { name, exists: Boolean(found), classId: found?.classId, displayOrder: order, sections };
  });
}

export function planTotals(plan: ClassPlanItem[]) {
  return {
    newClasses: plan.filter((item) => !item.exists).length,
    existingClasses: plan.filter((item) => item.exists).length,
    newSections: plan.reduce((sum, item) => sum + item.sections.filter((s) => !s.exists).length, 0),
    existingSections: plan.reduce((sum, item) => sum + item.sections.filter((s) => s.exists).length, 0),
  };
}

/** A short unique code (2 to 20 capital letters or digits) from a subject name. */
export function makeSubjectCode(name: string, taken: Set<string>): string {
  const standard = STANDARD_SUBJECTS.find((item) => same(item.name, name));
  const words = name.toUpperCase().replace(/[^A-Z0-9 ]/g, " ").split(/\s+/).filter(Boolean);
  let base = standard?.code ?? (words.length > 1 ? words.map((w) => w[0]).join("") : (words[0] ?? "SUB").slice(0, 4));
  if (base.length < 2) base = (words.join("") + "SUB").slice(0, 3);
  base = base.slice(0, 16);
  let code = base;
  let n = 2;
  while (taken.has(code)) code = `${base}${n++}`;
  return code;
}

export type SubjectPlanItem = { name: string; code: string };

/** Subjects to create from the ticked standard ones and the typed ones, skipping names that already exist. */
export function planSubjects(ticked: string[], custom: string, existing: SubjectItem[]): { toCreate: SubjectPlanItem[]; skipped: string[] } {
  const taken = new Set(existing.map((item) => item.subjectCode.toUpperCase()));
  const wanted = unique([...ticked, ...splitList(custom)]);
  const toCreate: SubjectPlanItem[] = [];
  const skipped: string[] = [];
  for (const name of wanted) {
    if (existing.some((item) => item.status === "ACTIVE" && same(item.subjectName, name))) {
      skipped.push(name);
      continue;
    }
    const code = makeSubjectCode(name, taken);
    taken.add(code);
    toCreate.push({ name, code });
  }
  return { toCreate, skipped };
}

export const offeringKey = (classId: string, subjectId: string) => `${classId}|${subjectId}`;

/** Which class and subject pairs already have an offering in this academic year. */
export function existingOfferingKeys(offerings: CourseOfferingItem[], sessionId: string): Set<string> {
  return new Set(
    offerings
      .filter((item) => item.academicSessionId === sessionId && item.classId)
      .map((item) => offeringKey(item.classId as string, item.subjectId)),
  );
}

/** The next free position, so a new class always goes to the end of the list. */
export function nextClassOrder(classes: SchoolClassItem[]): number {
  return classes.reduce((max, item) => Math.max(max, item.displayOrder), -1) + 1;
}

export type SectionStyle = "letters" | "numbers";

/** 3 sections as letters gives A, B, C; as numbers gives 1, 2, 3. */
export function autoSectionNames(count: number, style: SectionStyle): string[] {
  if (!Number.isInteger(count) || count < 1) return [];
  const n = Math.min(count, MAX_BULK_SECTIONS);
  return Array.from({ length: n }, (_, i) => (style === "letters" ? String.fromCharCode(65 + i) : String(i + 1)));
}

/** Classes sorted the way the school sees them: by position, then by name. */
export function sortClasses(classes: SchoolClassItem[]): SchoolClassItem[] {
  return [...classes].sort((a, b) => a.displayOrder - b.displayOrder || a.className.localeCompare(b.className));
}

/** New positions for two neighbours that swap places. Keeps them different even if they were equal. */
export function swapOrders(upper: SchoolClassItem, lower: SchoolClassItem): { upper: number; lower: number } {
  if (upper.displayOrder === lower.displayOrder) return { upper: upper.displayOrder + 1, lower: lower.displayOrder };
  return { upper: lower.displayOrder, lower: upper.displayOrder };
}
