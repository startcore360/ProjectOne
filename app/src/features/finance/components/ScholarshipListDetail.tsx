import { useCallback, useEffect, useState } from "react";
import {
  Badge, Button, DataTable, ErrorState, Notice, Panel, PermissionDeniedState, SkeletonCard,
} from "../../../design-system/components";
import { getStatusTone } from "../../../design-system/components/StatusBadge";
import { useConfirm } from "../../../hooks/useConfirm";
import { getApiErrorMessage, getPermissionDenialDetails } from "../../../lib/apiErrors";
import { scholarshipService, type AwardListDetail } from "../api/scholarshipService";
import { money } from "../lib/feeText";
import { listStatus, unusedText } from "../lib/scholarshipText";
import { PickStudentsModal } from "./PickStudentsModal";

type Props = { tenantId: string; listId: string; onBack: () => void };

export function ScholarshipListDetail({ tenantId, listId, onBack }: Props) {
  const [list, setList] = useState<AwardListDetail | null>(null);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [changing, setChanging] = useState(false);
  const [sending, setSending] = useState(false);
  const [sendError, setSendError] = useState("");
  const [sentTo, setSentTo] = useState("");
  const { confirm, dialog } = useConfirm();

  const load = useCallback(
    () => scholarshipService.list(tenantId, listId).then((data) => { setList(data); setLoadError(null); }).catch(setLoadError),
    [tenantId, listId],
  );
  useEffect(() => { void load(); }, [load]);

  const back = <Button variant="secondary" onClick={onBack}>Back to scholarships</Button>;
  if (loadError) {
    const denied = getPermissionDenialDetails(loadError);
    return denied ? <PermissionDeniedState details={denied} /> : (
      <ErrorState title="Could not load the list" message={getApiErrorMessage(loadError)}
        action={<div className="app-inline-actions"><Button onClick={() => void load()}>Try again</Button>{back}</div>} />
    );
  }
  if (!list) return <div role="status" aria-label="Loading the list"><SkeletonCard /></div>;

  const open = list.status === "DRAFT" || list.status === "REJECTED";
  const approved = list.status === "APPROVED";
  const editable = open && list.canManage && list.schemeStatus === "ACTIVE";

  async function send() {
    if (!list || !(await confirm({
      title: "Send this list for approval?",
      message: `${list.students} ${list.students === 1 ? "student" : "students"}, ${money(list.totalAmount)}. You cannot change the list while it waits.`,
      confirmLabel: "Send for approval", confirmTone: "primary",
    }))) return;
    setSending(true);
    setSendError("");
    try {
      const { approvers } = await scholarshipService.submit(tenantId, listId);
      setSentTo(approvers);
    } catch (cause) {
      setSendError(getApiErrorMessage(cause));
    } finally {
      setSending(false);
      await load();
    }
  }

  return (
    <>
      {dialog}
      <Panel title={list.schemeName} description={list.academicYearName ?? undefined} action={back}>
        <div className="app-panel__body">
          <p><Badge tone={getStatusTone(list.status)}>{listStatus(list)}</Badge></p>
          <p>
            {list.students} {list.students === 1 ? "student" : "students"} · Scholarship <strong>{money(list.totalAmount)}</strong> ·{" "}
            {approved ? "Taken off the fees" : "Can be used today"} <strong>{money(list.usableAmount)}</strong> · Not used{" "}
            <strong>{money(list.unusedAmount)}</strong>
          </p>
          {sentTo && <Notice tone="info">Sent for approval to {sentTo}.</Notice>}
          {sendError && <Notice tone="danger" inline>{sendError}</Notice>}
          {list.status === "REJECTED" && list.requestStatus !== "CANCELLED" && (
            <Notice tone="warning" title="This list was sent back">
              {list.decisionNote || "No reason was written."}{list.canManage ? " Correct it, then send it again." : ""}
            </Notice>
          )}
          {open && list.canManage && list.schemeStatus === "RETIRED" && (
            <Notice tone="warning">This scheme is closed, so the list cannot be changed or sent.</Notice>
          )}
          {!approved && (
            <p className="eds-field__hint">
              The approved amount is split evenly over the unpaid instalments. The amount that can be used may change until then,
              for example when a parent pays.
            </p>
          )}
          {editable && (
            <div className="app-inline-actions">
              <Button onClick={() => void send()} busy={sending} disabled={list.students === 0}>Send for approval</Button>
              <Button variant="secondary" disabled={sending} onClick={() => setChanging(true)}>Change students</Button>
            </div>
          )}
        </div>
        <DataTable headers={["Student", "Class", "Reason", "Scholarship", approved ? "Taken off" : "Can be used", "Not used"]}
          ariaLabel="Students in the list" empty={list.awards.length === 0} emptyMessage="No students in this list.">
          {list.awards.map((award) => (
            <tr key={award.awardId}>
              <td><strong>{award.studentName}</strong><span className="app-cell-sub">{award.studentCode}</span></td>
              <td>{award.className ?? "-"}</td>
              <td>{award.reason ?? "-"}</td>
              <td>{money(award.amount)}</td>
              <td>{money(award.usable)}</td>
              <td>{money(award.unused)}{award.unusedReason && <span className="app-cell-sub">{unusedText(award.unusedReason)}</span>}</td>
            </tr>
          ))}
        </DataTable>
      </Panel>
      {changing && (
        <PickStudentsModal tenantId={tenantId} schemeId={list.scholarshipSchemeId} schemeName={list.schemeName}
          initial={list.awards.map((award) => ({ ...award, reason: award.reason ?? "" }))}
          onClose={() => setChanging(false)}
          onSave={async (students) => {
            await scholarshipService.replaceStudents(tenantId, listId, students);
            setChanging(false);
            await load();
          }} />
      )}
    </>
  );
}
