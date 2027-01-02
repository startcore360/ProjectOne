import { useCallback, useEffect, useState } from "react";
import {
  Notice,
  ErrorState,
  SelectField,
  Button,
} from "../../../design-system/components";
import { DashboardShell, KpiRow, type DashCard } from "../../dashboard/components/kit";
import type { IconName } from "../../../components/ui/Icon";
import { useAppSelector } from "../../../store/hooks";
import { feedback, useInstitutions } from "../../../hooks";
import "./campusOperations.css";
import { campusOperationsApi } from "../api/campusOperationsApi";
import { useActiveInstitutionId } from "../../institution-admin/hooks/useActiveInstitutionId";

type DashboardResult = { key: string; data: Record<string, unknown> };
type DashboardFailure = { key: string; message: string };
type Indicator = { metric: string; label: string; context: string; icon: IconName; money?: boolean };

const rupees = (value: number) =>
  new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 0 }).format(value);

const ROWS: { title: string; items: Indicator[] }[] = [
  {
    title: "People and transport",
    items: [
      { metric: "activeStudents", label: "Students", context: "Active and enrolled", icon: "users" },
      { metric: "activeStaff", label: "Staff and faculty", context: "Active now", icon: "users" },
      { metric: "transportAllocations", label: "Transport seats", context: "Allocated now", icon: "calendar" },
    ],
  },
  {
    title: "Library and messages",
    items: [
      { metric: "openLibraryCirculations", label: "Books on loan", context: "Not yet returned", icon: "book" },
      { metric: "libraryOutstandingFines", label: "Library fines", context: "Still to be paid", icon: "wallet", money: true },
      { metric: "smsSent", label: "SMS sent", context: "In the last 30 days", icon: "bell" },
    ],
  },
];

export default function ExecutiveDashboardPage() {
  const tenant = useAppSelector((s) => s.auth.user?.tenantId ?? "");
  const activeInstitution = useActiveInstitutionId();

  const { institutions, error: institutionsError, reload: reloadInstitutions } = useInstitutions(tenant);
  const [selectedInstitution, setSelectedInstitution] = useState(activeInstitution);
  const [result, setResult] = useState<DashboardResult | null>(null);
  const [failure, setFailure] = useState<DashboardFailure | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);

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
        setUpdatedAt(new Date());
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

  const cardsFor = (items: Indicator[]): DashCard[] => items.map((item) => {
    const raw = data[item.metric];
    const value = raw == null ? "—" : item.money ? rupees(Number(raw)) : Number(raw).toLocaleString("en-IN");
    return { key: item.metric, label: item.label, context: item.context, icon: item.icon, value, status: loading ? "loading" : "ready" };
  });

  return (
    <DashboardShell
      title="Reports"
      subtitle="Key figures for your institution, view only"
      updatedAt={result?.key === key ? updatedAt : null}
      onRefresh={effectiveInstitution ? () => void loadMetrics(true) : undefined}
      refreshing={loading || refreshing}
      actions={institutions.length > 0 ? (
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
      ) : undefined}
    >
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

      {!error && effectiveInstitution && ROWS.map((row) => (
        <section key={row.title} aria-label={row.title}>
          <h2 className="app-section-title">{row.title}</h2>
          <KpiRow cards={cardsFor(row.items)} />
        </section>
      ))}
    </DashboardShell>
  );
}
