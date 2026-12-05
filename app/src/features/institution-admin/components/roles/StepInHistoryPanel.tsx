import { useEffect, useState } from "react";
import api from "../../../../services/axios";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { DataTable, Notice, Panel } from "../../../../design-system/components";

type StepInEntry = {
  who: string;
  area: string;
  reason: string;
  startedAt: string | null;
  expiresAt: string | null;
};

const when = (iso: string | null) =>
  iso
    ? new Date(iso).toLocaleString([], {
        day: "numeric",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
      })
    : "—";

/**
 * Who stepped in on handed-over work, and why. Same idea as the platform's "Step-in history".
 * Only the school owner may read it: the server answers 403 for anyone else and we show nothing
 * (the server enforces this, not the screen). `refreshKey` reloads it after a new step-in.
 */
export function StepInHistoryPanel({
  tenantId,
  refreshKey = 0,
}: {
  tenantId: string;
  refreshKey?: number;
}) {
  const [rows, setRows] = useState<StepInEntry[] | null>(null);
  const [error, setError] = useState("");
  const [hidden, setHidden] = useState(false);

  useEffect(() => {
    let active = true;
    api
      .get<StepInEntry[]>(`/tenants/${tenantId}/handovers/step-ins`)
      .then((res) => {
        if (active) {
          setRows(res.data);
          setError("");
        }
      })
      .catch((cause) => {
        if (!active) return;
        if ((cause as { response?: { status?: number } })?.response?.status === 403)
          setHidden(true);
        else setError(getApiErrorMessage(cause));
      });
    return () => {
      active = false;
    };
  }, [tenantId, refreshKey]);

  if (hidden) return null;
  return (
    <Panel
      title="Step-in history"
      description="The latest 50 times the school admin stepped in on handed-over work. These records can't be changed."
    >
      {error && <Notice tone="danger">{error}</Notice>}
      {!error && (
        <DataTable
          headers={["Who", "Work", "Reason", "Started", "Ended"]}
          ariaLabel="Step-in history"
          loading={rows === null}
          empty={rows !== null && rows.length === 0}
          emptyMessage="Nobody has stepped in yet."
        >
          {(rows ?? []).map((row, index) => (
            <tr key={`${row.startedAt}-${index}`}>
              <td>
                <strong>{row.who}</strong>
              </td>
              <td>{row.area}</td>
              <td>{row.reason}</td>
              <td>{when(row.startedAt)}</td>
              <td>{when(row.expiresAt)}</td>
            </tr>
          ))}
        </DataTable>
      )}
    </Panel>
  );
}

export default StepInHistoryPanel;
