import { useCallback, useEffect, useState } from "react";
import { Badge, Button, EmptyState, ErrorState, Notice, Panel, SelectField, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import api from "../../../../services/axios";

export type GuardianChild = {
  studentProfileId: string;
  institutionId: string;
  studentCode: string;
  fullName: string;
  status: string;
};

type GuardianChildSwitcherProps = {
  value: string;
  onChange: (studentProfileId: string) => void;
  tenantId: string;
};

export function GuardianChildSwitcher({ value, onChange, tenantId }: GuardianChildSwitcherProps) {
  const [children, setChildren] = useState<GuardianChild[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [denied, setDenied] = useState(false);

  const loadChildren = useCallback(async () => {
    setLoading(true);
    setError(null);
    setDenied(false);
    if (!tenantId) {
      setError("Your tenant session is unavailable. Sign in again, or contact your institution Admin if the problem continues.");
      setLoading(false);
      return;
    }
    try {
      const { data } = await api.get<GuardianChild[]>(`/api/tenants/${tenantId}/guardian/children`);
      const activeChildren = Array.isArray(data)
        ? data.filter((child) => child.status === "ACTIVE")
        : [];
      setChildren(activeChildren);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setDenied(status === 403);
      setError(status === 403
        ? "This account is not authorised to view linked children. Contact your institution Admin to verify the guardian account."
        : "Linked children could not be loaded. Check your connection and try again, or contact your institution Admin if the problem continues.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    void loadChildren();
  }, [loadChildren]);

  useEffect(() => {
    if (!loading && !error && children.length > 0 && !children.some((child) => child.studentProfileId === value)) {
      onChange(children[0].studentProfileId);
    }
  }, [children, error, loading, onChange, value]);

  if (loading && children.length === 0) return (
    <div>
      <Panel title="Linked children">
        <div role="status" aria-busy="true" aria-label="Loading linked children">
          <span className="sr-only">Loading linked children...</span>
          <SkeletonCard><SkeletonText height="1rem" width="40%" /><SkeletonText height="2.5rem" /></SkeletonCard>
        </div>
      </Panel>
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );
  if (error) return (
    <div>
      <ErrorState
        title="Could not load linked children"
        message={error}
        action={!denied ? <Button variant="secondary" onClick={() => void loadChildren()}>Retry</Button> : undefined}
      />
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );
  if (children.length === 0) return (
    <div>
      <EmptyState
        title="No active linked children"
        description="When an institution links a student profile to your account, it will appear here."
        icon="users"
        variant="page"
      />
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );

  const selected = children.find((child) => child.studentProfileId === value);
  return (
    <div className="app-page app-page--narrow">
      <Panel title="Today · Your children" description="Choose a child from the active guardian links verified by the institution.">
        <div className="app-list-toolbar">
          <SelectField
            id="guardian-child-select"
            label="Child"
            value={selected?.studentProfileId ?? ""}
            onChange={(event) => onChange(event.target.value)}
            options={children.map((child) => ({
              value: child.studentProfileId,
              label: child.fullName,
            }))}
          />
          <span className="app-list-toolbar__count">{children.length} active {children.length === 1 ? "child" : "children"}</span>
        </div>
      </Panel>
      {selected && (
        <Panel title="Selected child" description="Read-only profile information available to your guardian account.">
          <div className="app-child-card">
            <div className="app-child-card__avatar" aria-hidden="true">{selected.fullName.slice(0, 1).toUpperCase()}</div>
            <div className="app-child-card__identity">
              <span className="app-child-card__eyebrow">STUDENT PROFILE</span>
              <h2>{selected.fullName}</h2>
              <p>Linked child</p>
            </div>
            <Badge tone="success">{selected.status === "ACTIVE" ? "Active" : selected.status}</Badge>
          </div>
          <Notice tone="info">
            This child is linked to your guardian account. Attendance, published results, class notices and fee details will appear when the guardian-scoped read services are available. No child details are loaded from a browser-supplied student reference.
          </Notice>
        </Panel>
      )}
      <div className="app-dashboard__extension-slot" data-feature-slot="C19" aria-hidden="true" />
    </div>
  );
}
