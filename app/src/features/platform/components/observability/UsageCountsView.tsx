import { useEffect, useState } from "react";
import { PageHeader } from "../../../../components/layout/PageHeader";
import { Button, MetricCard, SkeletonMetricCard } from "../../../../design-system/components";
import { ErrorState } from "../../../../components/feedback/ErrorState";
import {
  readErrorMessage,
  type FetchStatus,
  type UsageCounts,
  USAGE_METRIC_LABELS,
} from "../common/types";
import api from "../../../../services/axios";

export function UsageCountsView() {
  const [status, setStatus] = useState<FetchStatus>("loading");
  const [data, setData] = useState<UsageCounts | null>(null);
  const [errorMessage, setErrorMessage] = useState("");
  const [retryCount, setRetryCount] = useState(0);

  useEffect(() => {
    let active = true;
    // "loading" is set by the initial state and by the Retry handler, not here.
    api
      .get("/platform/usage-counts")
      .then((res) => {
        if (!active) return;
        setData(res.data);
        setStatus("success");
      })
      .catch((err) => {
        if (!active) return;
        setErrorMessage(readErrorMessage(err, "Could not load usage counts."));
        setStatus("error");
      });
    return () => {
      active = false;
    };
  }, [retryCount]);

  return (
    <div className="app-page">
      <PageHeader
        title="Usage & metrics"
        description="See combined usage numbers for the whole platform, updated every night. To protect privacy, figures for individual institutions or users are not shown."
      />
      {status === "error" && (
        <ErrorState
          message={`Could not load usage counts: ${errorMessage}`}
          action={<Button variant="secondary" onClick={() => { setStatus("loading"); setRetryCount((c) => c + 1); }}>Retry</Button>}
        />
      )}

      {status === "loading" ? (
        <div className="kpi-grid" role="status" aria-busy="true" aria-label="Loading usage counts">
          <span className="sr-only">Loading usage counts...</span>
          {Array.from({ length: 5 }, (_, index) => <SkeletonMetricCard key={index} />)}
        </div>
      ) : (
        data && (
          <>
            <div className="kpi-grid">
              <MetricCard label="Tenants" value={data.totalTenantCount} note="Across the platform" mark="book" />
              {data.metrics.map((m) => (
                <MetricCard
                  key={m.metricCode}
                  label={USAGE_METRIC_LABELS[m.metricCode] ?? humanizeCode(m.metricCode)}
                  value={m.value ?? "Not available"}
                  note={m.asOfDate ? `As of ${m.asOfDate}` : "No value computed yet"}
                  mark="clock"
                />
              ))}
            </div>


          </>
        )
      )}
    </div>
  );
}

// Turns an internal code such as "ACTIVE_USER_COUNT" into "Active user count" for display.
function humanizeCode(code: string): string {
  const words = code.replace(/[_\s]+/g, " ").trim().toLowerCase();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : "Metric";
}

// Export alias
export const UsageCountsPage = UsageCountsView;
