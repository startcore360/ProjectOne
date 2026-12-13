import { isPhoneBlank, validatePhoneNumber } from "../design-system/components/phoneUtils";

export type EmergencyContactDraft = { name?: string | null; relationship?: string | null; mobile?: string | null };

/**
 * WHAT: the one rule for an emergency contact: a name and a mobile together, relationship optional.
 * Filling any field needs both; leaving all of them empty means "no emergency contact".
 * WHY: the server (EmergencyContactController.requireNameAndMobileTogether) refuses anything else, so
 * every form checks the same thing first and shows it beside the right field.
 */
export function emergencyContactProblems(contact: EmergencyContactDraft): { name?: string; mobile?: string } {
  const name = (contact.name ?? "").trim();
  const relationship = (contact.relationship ?? "").trim();
  const mobile = contact.mobile ?? "";
  const mobileBlank = isPhoneBlank(mobile);
  const problems: { name?: string; mobile?: string } = {};
  if (!mobileBlank) {
    const format = validatePhoneNumber(mobile, false);
    if (format) problems.mobile = format;
  }
  if (!name && !relationship && mobileBlank) return problems;
  if (!name) problems.name = "Enter the emergency contact's name.";
  if (mobileBlank) problems.mobile = "Enter the emergency contact's mobile number.";
  return problems;
}
