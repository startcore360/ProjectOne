import { useCallback, useEffect, useRef, useState } from "react";
import { Button, EmptyState, ErrorState, Panel, SkeletonText } from "../../../design-system/components";
import { sharedGet } from "../api/sharedGet";

type Leader = { name?: string | null; institution?: string | null; department?: string | null };
type LeadershipResponse = { principals?: Leader[]; heads?: Leader[] };

/**
 * PDF-ST-1c: shows a staff member who their Principal is, and the Head of each department they
 * belong to, so they know who to go to. Read-only; the server scopes it to the staff member's own
 * institution and departments.
 */
export function SchoolLeadershipPanel({ tenantId }: { tenantId: string }) {
  const [data, setData] = useState<LeadershipResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const requestVersion = useRef(0);

  const load = useCallback(async () => {
    if (!tenantId) return;
    const version = ++requestVersion.current;
    setLoading(true);
    setError(null);
    try {
      const response = await sharedGet<LeadershipResponse>(`/api/tenants/${tenantId}/portal/teacher/leadership`);
      if (version === requestVersion.current) setData(response.data ?? {});
    } catch {
      if (version === requestVersion.current) setError("Couldn't load your school leadership. Check your connection and try again.");
    } finally {
      if (version === requestVersion.current) setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void load();
    return () => { requestVersion.current += 1; };
  }, [load]);

  const principals = data?.principals ?? [];
  const heads = data?.heads ?? [];
  const isEmpty = principals.length === 0 && heads.length === 0;

  return (
    <Panel title="Your school leadership" description="Who to go to for approvals and decisions.">
      {loading && (
        <div role="status" aria-busy="true" className="app-dashboard__data-status">
          <span className="sr-only">Loading your school leadership…</span>
          <SkeletonText lines={2} />
        </div>
      )}
      {!loading && error && (
        <ErrorState
          title="Could not load this"
          message={error}
          action={<Button size="sm" variant="secondary" onClick={() => void load()}>Retry</Button>}
        />
      )}
      {!loading && !error && isEmpty && (
        <EmptyState
          title="No leadership listed yet"
          description="Your Principal and department head will appear here once they are assigned."
          icon="users"
        />
      )}
      {!loading && !error && !isEmpty && (
        <ul className="app-dashboard__feed-list">
          {principals.map((person, index) => (
            <li key={`p-${index}`}>
              <strong>{person.name || "—"}</strong>
              <span>Principal{person.institution ? ` · ${person.institution}` : ""}</span>
            </li>
          ))}
          {heads.map((person, index) => (
            <li key={`h-${index}`}>
              <strong>{person.name || "—"}</strong>
              <span>Head of Department{person.department ? ` · ${person.department}` : ""}</span>
            </li>
          ))}
        </ul>
      )}
    </Panel>
  );
}
