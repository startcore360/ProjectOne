import { useCallback, useState } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, Notice, Panel, PermissionDeniedState, SkeletonTable } from "../../../design-system/components";
import { useConfirm, useFeedback } from "../../../hooks";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { formatDay } from "../../../utils/dateUtils";
import { useLoad } from "../../leave/hooks/useLoad";
import { lateFeeService, type LateFeeRule } from "../api/lateFeeService";
import { PHASE_LABEL, ruleExample, ruleSentence } from "../lib/lateFeeText";
import { LateFeeRuleDialog } from "./LateFeeRuleDialog";

const TONE = { CURRENT: "success", PLANNED: "info", PAST: "neutral", STOPPED: "neutral", CANCELLED: "neutral" } as const;

function appliesTo(rule: LateFeeRule): string {
  if (rule.phase === "CANCELLED") return "Never used";
  return rule.appliesUntil ? `${formatDay(rule.effectiveFrom)} to ${formatDay(rule.appliesUntil)}` : `From ${formatDay(rule.effectiveFrom)}`;
}

export function LateFeeRulesPanel({ tenantId, institutionId, canEdit }: { tenantId: string; institutionId: string; canEdit: boolean }) {
  const { confirm, dialog } = useConfirm();
  const toast = useFeedback();
  const [adding, setAdding] = useState(false);
  const [stopping, setStopping] = useState("");
  const [actionError, setActionError] = useState("");
  const load = useCallback(() => lateFeeService.rules(tenantId, institutionId), [tenantId, institutionId]);
  const { data, loading, denied, error, reload } = useLoad(load);

  async function stop(rule: LateFeeRule) {
    const ok = await confirm({
      title: "Stop this late fee rule?",
      message: rule.phase === "PLANNED"
        ? "The rule has not started, so it will never be used. You cannot start it again."
        : "No new late fee is added for the fees under this rule. Late fees already charged stay. You cannot start it again.",
      confirmLabel: "Stop rule",
    });
    if (!ok) return;
    setActionError("");
    setStopping(rule.id);
    try {
      await lateFeeService.stopRule(tenantId, rule.id);
      toast.success("The late fee rule is stopped.");
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      setStopping("");
      reload();
    }
  }

  if (denied) return <PermissionDeniedState details={denied} />;
  if (error) return <ErrorState title="The rules could not be loaded" message={error} action={<Button variant="secondary" onClick={reload}>Try again</Button>} />;
  const current = data?.items.find((rule) => rule.phase === "CURRENT");
  const headers = ["Rule", "For fees due", "Status", ...(canEdit ? ["Actions"] : [])];

  return (
    <Panel
      title="Late fee rules"
      description="A fee keeps the rule that was in use on its due date. To change the late fee, add a rule with a new start date."
      action={canEdit && data ? <Button onClick={() => setAdding(true)}>Add a rule</Button> : undefined}
    >
      {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      {current && <Notice tone="info" title={`In use now: ${ruleSentence(current)}`}>{ruleExample(current)}</Notice>}
      {!data || (loading && data.items.length === 0) ? <SkeletonTable columns={headers.length} rows={3} />
        : data.items.length === 0 ? <EmptyState icon="wallet" title="No late fee rule yet" description="Until there is a rule, late fees are not charged." />
        : <DataTable headers={headers} ariaLabel="Late fee rules">
            {data.items.map((rule) => <tr key={rule.id}>
              <td><strong>{ruleSentence(rule)}</strong></td>
              <td>{appliesTo(rule)}</td>
              <td>
                <Badge tone={TONE[rule.phase]}>{PHASE_LABEL[rule.phase]}</Badge>
                {rule.retiredOn && <p className="app-card__meta">{formatDay(rule.retiredOn)}</p>}
              </td>
              {canEdit && <td>{rule.status === "ACTIVE"
                ? <Button size="sm" variant="secondary" busy={stopping === rule.id} disabled={Boolean(stopping)}
                    aria-label={`Stop the rule from ${formatDay(rule.effectiveFrom)}`} onClick={() => void stop(rule)}>Stop</Button>
                : "-"}</td>}
            </tr>)}
          </DataTable>}
      {adding && data && <LateFeeRuleDialog tenantId={tenantId} institutionId={institutionId} today={data.today}
        onClose={() => setAdding(false)} onSaved={() => { setAdding(false); reload(); }} />}
      {dialog}
    </Panel>
  );
}
