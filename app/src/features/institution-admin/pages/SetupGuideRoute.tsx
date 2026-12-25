import { lazy, Suspense } from "react";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";

const SchoolSetupGuidePage = lazy(() => import("./SchoolSetupGuidePage"));
const CollegeSetupGuidePage = lazy(() => import("./CollegeSetupGuidePage"));

/** Shows the college guide when the selected institution is a college, otherwise the school guide. */
export default function SetupGuideRoute() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const activeId = useActiveInstitutionId();
  const { institutions } = useInstitutions(tenantId);
  const active = institutions.find((item) => item.institutionId === activeId);
  const hasSchool = institutions.some((item) => item.institutionType === "SCHOOL");
  const hasCollege = institutions.some((item) => item.institutionType === "COLLEGE");
  const isCollege = active ? active.institutionType === "COLLEGE" : hasCollege && !hasSchool;
  return <Suspense fallback={null}>{isCollege ? <CollegeSetupGuidePage /> : <SchoolSetupGuidePage />}</Suspense>;
}
