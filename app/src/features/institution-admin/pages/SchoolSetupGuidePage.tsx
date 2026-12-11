import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  Button,
  EmptyState,
  ErrorState,
  PageHeader,
  SetupChecklist,
  SkeletonCard,
  type SetupChecklistStep,
} from "../../../design-system/components";
import { useInstitutions } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { useAppSelector } from "../../../store/hooks";
import { institutionService, type SetupStatus } from "../api/institutionService";
import { buildAllSchoolSetupSteps } from "./schoolSetupSteps";
import { dashboardService, type DashboardSetupStep } from "../../dashboard/api/dashboardService";
import { InstitutionPicker } from "../components/InstitutionPicker";
import { useActiveInstitutionId } from "../hooks/useActiveInstitutionId";

export default function SchoolSetupGuidePage() {
  const navigate = useNavigate();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const roleInstitutionId = useActiveInstitutionId();
  const { institutions, loading: institutionsLoading } = useInstitutions(tenantId);
  const [picked, setPicked] = useState("");
  const institutionId = picked || roleInstitutionId;
  const schools = useMemo(() => institutions.filter((item) => item.institutionType === "SCHOOL"), [institutions]);

  const [status, setStatus] = useState<SetupStatus | null>(null);
  const [other, setOther] = useState<DashboardSetupStep[]>([]);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  const load = useCallback(async () => {
    if (!tenantId || !institutionId) return;
    setLoading(true);
    setError("");
    try {
      // Staff, fees, students and the rest come from the dashboard summary; a failure there only hides those steps.
      const [academic, summary] = await Promise.all([
        institutionService.getSetupStatus(tenantId, institutionId),
        dashboardService.getSummary(tenantId).then((res) => res.data.setup ?? []).catch(() => [] as DashboardSetupStep[]),
      ]);
      setStatus(academic);
      setOther(summary);
    } catch (cause: unknown) {
      setStatus(null);
      setError(getApiErrorMessage(cause) || "Could not load the setup progress.");
    } finally {
      setLoading(false);
    }
  }, [tenantId, institutionId]);

  useEffect(() => {
    void load();
  }, [load]);

  const steps = useMemo<SetupChecklistStep[]>(() => {
    if (!status || !institutionId) return [];
    const defs = buildAllSchoolSetupSteps(status, other);
    const nextId = defs.find((def) => !def.done)?.id;
    return defs.map((def) => {
      const isNext = def.id === nextId;
      return {
        id: def.id,
        title: def.title,
        description: def.description,
        detail: def.detail,
        status: def.done ? "done" : isNext ? "next" : "waiting",
        action: (
          <Button type="button" size="sm" variant={isNext ? "primary" : "secondary"} onClick={() => navigate(def.to)}>
            {def.done ? "Open" : isNext ? def.doLabel : "Open"}
          </Button>
        ),
      };
    });
  }, [status, other, institutionId, navigate]);

  const noSchool = !institutionsLoading && schools.length === 0;

  return (
    <div className="app-page">
      <PageHeader
        title="Set up your school"
        description="Everything your school needs, in one list. Each step opens its own screen; come back here to see what is left."
      />
      {schools.length > 1 && (
        <InstitutionPicker
          id="setup-guide-institution"
          institutions={schools}
          kinds={["SCHOOL"]}
          value={institutionId}
          onChange={setPicked}
          label="School"
        />
      )}
      {noSchool ? (
        <EmptyState
          title="No school to set up"
          description="This guide is for schools. Colleges use Academic structure in the menu."
        />
      ) : !institutionId || (loading && !status) ? (
        <SkeletonCard />
      ) : error ? (
        <ErrorState
          title="Could not load the setup progress"
          message={error}
          action={
            <Button type="button" variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      ) : (
        <SetupChecklist ariaLabel="School setup steps" steps={steps} />
      )}
    </div>
  );
}
