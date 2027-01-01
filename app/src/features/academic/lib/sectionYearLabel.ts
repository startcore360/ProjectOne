import type { SchoolClassItem, SectionItem } from "../../institution-admin/api/institutionService";
import { sectionDisplayLabel } from "../../institution-admin/lib/sectionLabel";

/** "Class 5 - A", with the school year added only when another section would otherwise read the same. */
export function sectionYearLabel(
  section: SectionItem,
  sections: readonly SectionItem[],
  classes: readonly SchoolClassItem[],
  years: readonly { academicSessionId: string; sessionLabel: string }[],
): string {
  const label = sectionDisplayLabel(section, classes);
  const repeated = sections.some(
    (other) => other.sectionId !== section.sectionId && sectionDisplayLabel(other, classes) === label,
  );
  const year = years.find((item) => item.academicSessionId === section.academicSessionId)?.sessionLabel;
  return repeated && year ? `${label} (${year})` : label;
}
