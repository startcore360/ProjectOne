import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { useAppSelector } from "../../../store/hooks";
import { useInstitutions } from "../../../hooks";
import {
  Badge,
  Button,
  DataTable,
  ErrorState,
  Kpi,
  Notice,
  PageHeader,
  Panel,
  SkeletonTable,
} from "../../../design-system/components";
import { getApiErrorMessage } from "../../../services/apiHelper";
import "../institutionAdmin.css";
import { staffReadinessService, type StaffReadiness } from "../api/staffReadinessService";
import { useLoadStatus } from "../../../lib/useLoadStatus";

export function StaffPeopleReadinessPage({
  tenantId,
  institutionId,
  institutionType,
}: {
  tenantId: string;
  institutionId: string;
  institutionType: "SCHOOL" | "COLLEGE";
}) {
  const [data, setData] = useState<StaffReadiness | null>(null);
  const [attempt, setAttempt] = useState(0);
  const loadKey = `${tenantId}|${institutionId}#${attempt}`;
  const { loading, error, finish } = useLoadStatus(loadKey);
  // Which load (if any) was refused, so "access denied" is never shown for a later one.
  const [deniedKey, setDeniedKey] = useState<string | null>(null);
  const denied = !loading && deniedKey === loadKey;
  useEffect(() => {
    let live = true;
    staffReadinessService
      .get(tenantId, institutionId)
      .then((r) => {
        if (!live) return;
        setData(r.data);
        finish(loadKey);
      })
      .catch((e) => {
        if (!live) return;
        if ((e as { response?: { status?: number } })?.response?.status === 403) setDeniedKey(loadKey);
        finish(loadKey, getApiErrorMessage(e));
      });
    return () => {
      live = false;
    };
  }, [tenantId, institutionId, loadKey, finish]);
  const readableCode = (code: string) =>
    code
      .replaceAll("_", " ")
      .toLowerCase()
      .replace(/^./, (c) => c.toUpperCase());
  return (
    <div className="app-page">
      <PageHeader
        title="People readiness"
        description={
          institutionType === "COLLEGE"
            ? "What is still missing for staff, joining tasks and department heads."
            : "What is still missing for staff, joining tasks and class and subject cover."
        }
        actions={
          <div className="ia-row">
            <Link className="app-link" to="/admin/staff">
              Back to staff
            </Link>
            <Link className="app-link" to={`/admin/institutions/${institutionId}/leave-policy`}>
              Manage leave policy
            </Link>
            <Link className="app-link" to={`/admin/institutions/${institutionId}/leave-calendar`}>
              Staff away calendar
            </Link>
          </div>
        }
      />
      {loading ? (
        <div role="status" aria-label="Loading people readiness">
          <SkeletonTable rows={4} columns={3} />
        </div>
      ) : denied ? (
        <Notice tone="danger" inline>
          Access denied. Your role cannot view People readiness. Contact your Admin if you need
          access.
        </Notice>
      ) : error ? (
        <ErrorState
          title="People readiness could not load"
          message={error}
          action={
            <Button variant="secondary" onClick={() => setAttempt((value) => value + 1)}>
              Retry
            </Button>
          }
        />
      ) : !data ? (
        <Notice tone="info" inline>
          People readiness is not available yet. Refresh this page or contact your Admin.
        </Notice>
      ) : (
        <>
          <div className="kpi-grid">
            <Kpi label="Staff" value={data.staffCount} icon="users" showSparkline={false} />
            <Kpi
              label="Joining tasks pending"
              value={data.onboardingPending}
              icon="clock"
              showSparkline={false}
            />
            <Kpi label="Gaps to fix" value={data.gapCount} icon="alert" showSparkline={false} />
          </div>
          <Panel
            title="What to fix"
            description="Fix these one at a time. Each button opens the right screen."
          >
            {data.gaps.length === 0 ? (
              <Notice tone="success" inline>
                No People readiness gaps were found. Keep staff records and academic assignments up
                to date.
              </Notice>
            ) : (
              <DataTable
                headers={["Area", "What is missing", "Action"]}
                ariaLabel="People readiness gaps"
              >
                {data.gaps.map((gap, index) => (
                  <tr key={gap.code + "-" + index}>
                    <td>
                      <Badge tone="warning">{readableCode(gap.code)}</Badge>
                    </td>
                    <td>{gap.message}</td>
                    <td>
                      <Link className="app-link" to={gap.route}>
                        Fix this gap
                      </Link>
                    </td>
                  </tr>
                ))}
              </DataTable>
            )}
          </Panel>
        </>
      )}
    </div>
  );
}

export default function StaffPeopleReadinessRoutePage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const { institutionId = "" } = useParams<{ institutionId: string }>();
  const { institutions, loading, error, reload } = useInstitutions(tenantId, {
    enabled: Boolean(institutionId),
  });
  const institutionType =
    institutions.find((item) => item.institutionId === institutionId)?.institutionType ?? null;
  if (error)
    return (
      <ErrorState
        title="Institution details could not load"
        message="Refresh the page or contact your Admin."
        action={
          <Button variant="secondary" onClick={() => void reload()}>
            Retry
          </Button>
        }
      />
    );
  if (tenantId && institutionId && !loading && !institutionType)
    return (
      <ErrorState
        title="Institution not available"
        message="This institution is not available in your current access scope. Contact your Admin if this is unexpected."
      />
    );
  if (!tenantId || !institutionId || !institutionType)
    return (
      <div role="status" aria-label="Loading institution details">
        <SkeletonTable rows={4} columns={3} />
      </div>
    );
  return (
    <StaffPeopleReadinessPage
      tenantId={tenantId}
      institutionId={institutionId}
      institutionType={institutionType}
    />
  );
}
