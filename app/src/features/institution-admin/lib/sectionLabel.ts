import type { SchoolClassItem, SectionItem } from "../api/institutionService";

/**
 * The text a person sees for a section in a dropdown.
 *
 * Section letters alone ("A", "A", "B") do not say which class they belong to.
 * When the class is known this returns "Grade 1 - A". Otherwise it returns the section name.
 */
export function sectionDisplayLabel(
  section: SectionItem,
  classes: readonly SchoolClassItem[],
): string {
  const schoolClass = section.classId
    ? classes.find((item) => item.classId === section.classId)
    : undefined;
  return schoolClass ? `${schoolClass.className} - ${section.sectionName}` : section.sectionName;
}
