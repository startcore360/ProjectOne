import { useCallback, useEffect, useMemo, useState } from "react";
import { EmptyState, SkeletonCard, toast } from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { useAppSelector } from "../../../store/hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import SchoolCalendar from "../components/calendar/SchoolCalendar";
import { WeeklyPatternPanel } from "../components/calendar/WeeklyPatternPanel";
import { institutionService, type WeeklyOffRuleItem } from "../api/institutionService";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";
import { CalendarEventsPage, WeeklyOffRulesPage } from "./InstitutionSetupPages";

/** Schools get the simple calendar; colleges and universities keep the full calendar screen. */
function useIsSchoolOnly(): { ready: boolean; school: boolean; institutionId: string } {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);
  const roleInstitutionId = useActiveInstitutionId();
  const { institutions, loading } = useInstitutions(tenantId);
  const allSchools = institutions.length > 0 && institutions.every((item) => item.institutionType === "SCHOOL");
  return {
    ready: !loading || institutions.length > 0,
    // A school role is enough: people who cannot list institutions (a principal) must still get the school calendar.
    school: allSchools || /SCHOOL/.test(roleCode ?? ""),
    institutionId: roleInstitutionId || (institutions.length === 1 ? institutions[0].institutionId : ""),
  };
}

export function CalendarTab() {
  const { ready, school } = useIsSchoolOnly();
  if (!ready) return <SkeletonCard />;
  return school ? <SchoolCalendar /> : <CalendarEventsPage />;
}

function SchoolWeeklyOff({ institutionId }: { institutionId: string }) {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const [rules, setRules] = useState<WeeklyOffRuleItem[] | null>(null);
  const load = useCallback(
    () =>
      institutionService
        .listWeeklyOff(tenantId, institutionId)
        .then((items) => setRules(items))
        .catch((cause: unknown) => {
          toast.error("Could not load the weekly pattern", getApiErrorMessage(cause));
          setRules([]);
        }),
    [tenantId, institutionId],
  );
  useEffect(() => {
    void load();
  }, [load]);
  const from = useMemo(() => `${new Date().getFullYear()}-01-01`, []);
  if (rules === null) return <SkeletonCard />;
  return (
    <div className="app-page">
      <WeeklyPatternPanel tenantId={tenantId} institutionId={institutionId} rules={rules} effectiveFrom={from} canEdit onSaved={load} />
    </div>
  );
}

export function WeeklyOffTab() {
  const { ready, school, institutionId } = useIsSchoolOnly();
  if (!ready) return <SkeletonCard />;
  if (!school) return <WeeklyOffRulesPage />;
  if (!institutionId) return <EmptyState title="Choose a school on the calendar page" description="Open the Calendar tab and pick your school first." />;
  return <SchoolWeeklyOff institutionId={institutionId} />;
}

/** Academic years on their own tab, so the calendar page stays short. */
export function AcademicYearsTab() {
  return <CalendarEventsPage yearsOnly />;
}
