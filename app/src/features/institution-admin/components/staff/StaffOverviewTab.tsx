import { useEffect, useState } from "react";
import api from "../../../../services/axios";
import {
  EmptyState,
  Kpi,
  Notice,
  Panel,
  SkeletonTable,
} from "../../../../design-system/components";
import { PercentBars } from "../../../../components/common/PercentBars";
import { useLoadStatus } from "../../../../lib/useLoadStatus";

type Month = {
  month: string;
  working: number;
  present: number;
  late: number;
  half_day: number;
  on_leave: number;
  absent: number;
};
type Balance = { leaveYear: number; creditedDays: number; usedDays: number; availableDays: number };

const percent = (part: number, whole: number) => (whole ? Math.round((part / whole) * 100) : 0);
const monthLabel = (month: string) =>
  new Date(`${month}-01T00:00:00`).toLocaleDateString("en-GB", { month: "short" });
const sum = <T,>(rows: T[], pick: (row: T) => number) =>
  rows.reduce((total, row) => total + Number(pick(row) ?? 0), 0);

export function StaffOverviewTab({ tenantId, staffId }: { tenantId: string; staffId: string }) {
  const [months, setMonths] = useState<Month[] | null>(null);
  const [balances, setBalances] = useState<Balance[] | null>(null);
  const loadKey = `${tenantId}/${staffId}`;
  const { loading, error: loadError, finish } = useLoadStatus(loadKey);
  const failed = loadError !== "";

  useEffect(() => {
    let active = true;
    // Either part may fail on its own; the other is still shown, with a note that some data is missing.
    let anyFailed = false;
    const fail = () => {
      anyFailed = true;
      return null;
    };
    void Promise.all([
      api
        .get<{ months: Month[] }>(`/tenants/${tenantId}/staff/${staffId}/attendance-history`)
        .then((r) => r.data.months ?? [])
        .catch(fail),
      api
        .get<Balance[]>(`/tenants/${tenantId}/staff/${staffId}/leave-balances`)
        .then((r) => (Array.isArray(r.data) ? r.data : []))
        .catch(fail),
    ]).then(([attendance, leave]) => {
      if (!active) return;
      setMonths(attendance);
      setBalances(leave);
      finish(loadKey, anyFailed ? "failed" : "");
    });
    return () => {
      active = false;
    };
  }, [tenantId, staffId, loadKey, finish]);

  if (loading) return <SkeletonTable rows={4} />;

  const rows = months ?? [];
  const working = sum(rows, (m) => m.working);
  const present = sum(rows, (m) => m.present);
  const absent = sum(rows, (m) => m.absent);
  const onLeave = sum(rows, (m) => m.on_leave);
  const year = Math.max(0, ...(balances ?? []).map((b) => b.leaveYear));
  const current = (balances ?? []).filter((b) => b.leaveYear === year);
  const monthly = rows.map((m) => ({
    label: monthLabel(m.month),
    value: percent(m.present, m.working),
  }));
  const split = working
    ? [
        { label: "Present", value: percent(present, working) },
        {
          label: "Half day",
          value: percent(
            sum(rows, (m) => m.half_day),
            working,
          ),
        },
        { label: "Leave", value: percent(onLeave, working) },
        { label: "Absent", value: percent(absent, working) },
      ]
    : [];

  return (
    <>
      {failed && (
        <Notice tone="warning">
          Some figures could not be shown. Your role may not include them.
        </Notice>
      )}
      <div className="kpi-grid">
        <Kpi
          label="Check-in rate"
          value={working ? `${percent(present, working)}%` : "—"}
          context={working ? `${present} of ${working} days` : "No check-ins yet"}
          icon="check-circle"
          showSparkline={false}
          progress={working ? [present, working, "Share of days checked in"] : undefined}
        />
        <Kpi
          label="Days late"
          value={working ? String(sum(rows, (m) => m.late)) : "—"}
          context="Last 12 months"
          icon="clock"
          showSparkline={false}
        />
        <Kpi
          label="Days absent"
          value={working ? String(absent) : "—"}
          context={working ? `${onLeave} on leave` : "No check-ins yet"}
          icon="alert"
          showSparkline={false}
        />
        <Kpi
          label="Leave left"
          value={current.length ? String(sum(current, (b) => b.availableDays)) : "—"}
          context={
            current.length
              ? `${sum(current, (b) => b.usedDays)} used in ${year}`
              : "No leave set up"
          }
          icon="calendar"
          showSparkline={false}
        />
      </div>
      <div className="app-two-col">
        <Panel title="Check-ins by month" description="Share of working days checked in">
          {monthly.length ? (
            <PercentBars title="Check-ins by month" items={monthly} />
          ) : (
            <EmptyState title="No data yet" description="This fills in as the person checks in." />
          )}
        </Panel>
        <Panel title="Where the days went" description="Last 12 months">
          {split.length ? (
            <PercentBars title="Check-in split" items={split} />
          ) : (
            <EmptyState
              title="No data yet"
              description="Present, leave and absent days appear here."
            />
          )}
        </Panel>
      </div>
    </>
  );
}
