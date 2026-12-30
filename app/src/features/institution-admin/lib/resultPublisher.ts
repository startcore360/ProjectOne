import type { InstitutionItem, ResultPublisher } from "../api/institutionService";

export const RESULT_PUBLISHER_LABEL: Record<ResultPublisher, string> = {
  COLLEGE_ADMIN: "College Admin",
  CONTROLLER: "Controller of Examinations",
};

/** Who really publishes: with an outside university it is always the College Admin (same rule as the server). */
export const effectivePublisher = (
  college: Pick<InstitutionItem, "externalUniversityMode" | "resultPublisher">,
): string =>
  RESULT_PUBLISHER_LABEL[
    college.resultPublisher === "CONTROLLER" && !college.externalUniversityMode
      ? "CONTROLLER"
      : "COLLEGE_ADMIN"
  ];
