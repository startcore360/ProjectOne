import { useCallback, useEffect, useState } from "react";
import {
  PageHeader,
  MetricCard,
  Notice,
  ErrorState,
  Panel,
  SkeletonMetricCard,
  SelectField,
  Button,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import { feedback, useInstitutions } from "../../../hooks";
import "./campusOperations.css";
import { campusOperationsApi } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";

type DashboardResult = { key: string; data: Record<string, unknown> };
type DashboardFailure = { key: string; message: string };

export default function ExecutiveDashboardPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const activeInstitution = useActiveInstitutionId();

  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenant);
  const [selectedInstitution, setSelectedInstitution] = useState(activeInstitution);
  const [result, setResult] = useState<DashboardResult | null>(null);
  const [failure, setFailure] = useState<DashboardFailure | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  // Until the person picks one: their own institution, else the first one in the list.
  const effectiveInstitution = selectedInstitution || activeInstitution || institutions[0]?.institutionId || "";
  const key = `${tenant}:${effectiveInstitution}`;
  const data = result?.key === key ? result.data : {};
  const error = failure?.key === key ? failure.message : "";
  const loading =
    Boolean(tenant && effectiveInstitution) &&
    result?.key !== key &&
    failure?.key !== key;

  const loadMetrics = useCallback(
    async (force = false) => {
      if (!tenant || !effectiveInstitution) return;
      if (force) setRefreshing(true);
      try {
        const metrics = await campusOperationsApi.dashboard(tenant, effectiveInstitution);
        setResult({ key, data: metrics });
        setFailure(null);
      } catch (err: unknown) {
        setFailure({ key, message: feedback.formError(err, "The indicators are not available right now. Try again in a moment, or contact your administrator if this keeps happening.") });
      } finally {
        setRefreshing(false);
      }
    },
    [tenant, effectiveInstitution, key]
  );

  useEffect(() => {
    void loadMetrics();
  }, [loadMetrics]);

  const labels: Record<string, { label: string; unit?: string }> = {
    activeStudents: { label: "Active enrolled students", unit: "students" },
    activeStaff: { label: "Active staff & faculty", unit: "members" },
    libraryOutstandingFines: { label: "Outstanding library fines", unit: "INR" },
    openLibraryCirculations: { label: "Open book circulations", unit: "books" },
    transportAllocations: { label: "Active transport allocations", unit: "seats" },
    smsSent: { label: "SMS broadcasts sent", unit: "messages" },
  };

  return (
    <main className="app-page">
      <PageHeader
        title="Reports"
        description="See the key indicators and governance figures for your institution. This page is for viewing only."
        actions={
          <Button
            variant="secondary"
            size="sm"
            onClick={() => void loadMetrics(true)}
            disabled={loading || refreshing || !effectiveInstitution}
            busy={refreshing}
          >
            Refresh indicators
          </Button>
        }
      />

      <Panel
        title="Institution"
        description="Select the institution branch to review real-time executive indicators."
      >
        <div className="exec-scope">
          {institutions.length > 0 ? (
            <SelectField autoSingle
              id="exec-inst-select"
              label="Institution"
              value={effectiveInstitution}
              onChange={(e) => setSelectedInstitution(e.target.value)}
              options={institutions.map((i) => ({
                value: i.institutionId,
                label: i.institutionName,
              }))}
            />
          ) : (
            <p className="exec-scope__note">
              Your institution is selected automatically.
            </p>
          )}
        </div>
      </Panel>

      {!effectiveInstitution && (
        <Notice tone="info">
          No active institution scope is linked to your current role. Select an institution above to view executive indicators.
        </Notice>
      )}

      {Boolean(institutionsError) && (
        <ErrorState title="Institutions did not load" message="We could not load your institutions. Check your connection and try again."
          action={<Button variant="secondary" size="sm" onClick={() => void reloadInstitutions()}>Try again</Button>} />
      )}

      {error && (
        <ErrorState
          title="Indicators did not load"
          message={error}
          action={<Button variant="secondary" size="sm" onClick={() => void loadMetrics(true)} busy={refreshing}>Try again</Button>}
        />
      )}

      <Panel
        title="Institutional indicators"
        description="Key performance metrics updated in near real-time from active registrations."
      >
        <div className="kpi-grid" role={loading ? "status" : undefined} aria-busy={loading || undefined} aria-label={loading ? "Loading indicators" : undefined}>
          {Object.entries(labels).map(([metric, config]) => (
            loading ? <SkeletonMetricCard key={metric} /> : (
              <MetricCard
                key={metric}
                label={config.label}
                value={data[metric] === undefined ? "—" : String(data[metric])}
                unit={data[metric] !== undefined ? config.unit : undefined}
              />
            )
          ))}
        </div>
      </Panel>
    </main>
  );
}
