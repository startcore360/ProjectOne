import { useCallback, useEffect, useState, type FormEvent } from "react";
import api from "../../../services/axios";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { Form, Badge, Button, Modal, Notice, Panel, TextAreaField } from "../../../design-system/components";

type RoleOption = { roleDefinitionId: string; roleName: string; people: number; mode: "SHARED" | "HANDED_OVER" };
type GroupState = { group: string; label: string; ownerMustStepIn: boolean; stepInUntil: string | null; roles: RoleOption[] };

const clock = (iso: string) => new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });

/**
 * "Who handles fees?" The admin starts by doing fees. When an accountant joins, the admin hands fees
 * over, can still step in with a written reason, and can take them back. Hidden for anyone who is
 * not the admin: the server answers 403 and we simply show nothing (the server enforces this, not us).
 */
export function FeeHandoverPanel({ tenantId, onChanged }: { tenantId: string; onChanged?: () => void }) {
  const [state, setState] = useState<GroupState | null>(null);
  const [hidden, setHidden] = useState(false);
  const [error, setError] = useState("");
  const [busyRole, setBusyRole] = useState("");
  const [stepInOpen, setStepInOpen] = useState(false);
  const [reason, setReason] = useState("");
  const [stepInBusy, setStepInBusy] = useState(false);

  const load = useCallback(async () => {
    try {
      const { data } = await api.get<GroupState[]>(`/tenants/${tenantId}/handovers`);
      setState(data.find((g) => g.group === "fees") ?? null);
      setError("");
    } catch (cause) {
      const status = (cause as { response?: { status?: number } }).response?.status;
      if (status === 401 || status === 403) setHidden(true);
      else setError(`We could not load who handles fees. ${getApiErrorMessage(cause)} Refresh the page. If this stays, contact EDU 360 support from the Support page.`);
    }
  }, [tenantId]);

  useEffect(() => { void load(); }, [load]);

  if (hidden) return null;

  const change = async (role: RoleOption, mode: "SHARED" | "HANDED_OVER") => {
    setBusyRole(role.roleDefinitionId);
    setError("");
    try {
      const { data } = await api.post<GroupState>(`/tenants/${tenantId}/handovers/fees`, { roleDefinitionId: role.roleDefinitionId, mode });
      setState(data);
      onChanged?.();
    } catch (cause) {
      setError(`${getApiErrorMessage(cause)} Nothing was changed. Try again, or contact EDU 360 support from the Support page.`);
    } finally {
      setBusyRole("");
    }
  };

  const stepIn = async (event: FormEvent) => {
    event.preventDefault();
    setStepInBusy(true);
    setError("");
    try {
      await api.post(`/tenants/${tenantId}/handovers/step-ins`, { group: "fees", reason });
      setStepInOpen(false);
      setReason("");
      await load();
      onChanged?.();
    } catch (cause) {
      setError(`${getApiErrorMessage(cause)} You have not stepped in yet.`);
    } finally {
      setStepInBusy(false);
    }
  };

  const roles = state?.roles ?? [];
  return (
    <Panel
      title="Who handles fees?"
      description="You can do fees yourself, hand them to your accountant, step in when needed, and take them back at any time."
    >
      <div className="app-panel__body">
        {error && <Notice tone="danger">{error}</Notice>}

        {state?.stepInUntil && (
          <Notice tone="info" inline>
            You are stepping in on fees until {clock(state.stepInUntil)}. Everything you do is recorded with your reason.
          </Notice>
        )}
        {state?.ownerMustStepIn && (
          <Notice tone="warning" inline>
            Fees are with your accountant. To do something yourself, press <strong>Step in</strong> and write why.
          </Notice>
        )}

        {roles.length === 0 ? (
          <p style={{ margin: 0, color: "var(--color-text-muted)" }}>
            Right now <strong>you</strong> handle fees. When you add an Accountant (Users and roles), come back here to hand fees
            over. You will still be able to step in or take them back.
          </p>
        ) : (
          <ul style={{ listStyle: "none", margin: 0, padding: 0, display: "grid", gap: "var(--space-2)" }}>
            {roles.map((role) => (
              <li
                key={role.roleDefinitionId}
                style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: "var(--space-3)", flexWrap: "wrap",
                  padding: "var(--space-2) var(--space-3)", border: "1px solid var(--color-border-divider)", borderRadius: "var(--radius-sm)" }}
              >
                <div>
                  <strong>{role.roleName}</strong>{" "}
                  <Badge tone={role.mode === "HANDED_OVER" ? "info" : "neutral"}>
                    {role.mode === "HANDED_OVER" ? "Handles fees" : "Shares fees with you"}
                  </Badge>
                  <div style={{ fontSize: "0.8125rem", color: "var(--color-text-muted)" }}>
                    {role.people === 0
                      ? "Nobody holds this role yet, so you still handle fees."
                      : `${role.people} ${role.people === 1 ? "person" : "people"} in this role`}
                  </div>
                </div>
                <div style={{ display: "flex", gap: "var(--space-2)", flexWrap: "wrap" }}>
                  {role.mode === "HANDED_OVER" ? (
                    <Button type="button" variant="secondary" size="sm" busy={busyRole === role.roleDefinitionId} onClick={() => change(role, "SHARED")}>
                      Take back
                    </Button>
                  ) : (
                    <Button type="button" size="sm" busy={busyRole === role.roleDefinitionId} onClick={() => change(role, "HANDED_OVER")}>
                      Hand fees to {role.roleName}
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}

        {state?.ownerMustStepIn && (
          <div style={{ marginTop: "var(--space-3)" }}>
            <Button type="button" variant="secondary" onClick={() => setStepInOpen(true)}>Step in</Button>
          </div>
        )}
      </div>

      <Modal
        isOpen={stepInOpen}
        onClose={() => setStepInOpen(false)}
        kicker="FEES"
        title="Step in on fees"
        titleId="fee-step-in-title"
        description="You will be able to act on fees for about 30 minutes. Your reason is saved and your accountant can see it."
        size="sm"
      >
        <Form onSubmit={stepIn} className="app-form-grid">
          <TextAreaField
            id="fee-step-in-reason"
            label="Why are you stepping in?"
            rows={3}
            required
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="For example: Accountant is on leave and fees are due today."
          />
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)" }}>
            <Button type="button" variant="secondary" onClick={() => setStepInOpen(false)} disabled={stepInBusy}>Cancel</Button>
            <Button type="submit" busy={stepInBusy} disabled={reason.trim().length < 5}>Step in</Button>
          </div>
        </Form>
      </Modal>
    </Panel>
  );
}

export default FeeHandoverPanel;
