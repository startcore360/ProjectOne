import { useCallback, useEffect, useState } from "react";
import { Badge, Button, ConfirmDialog, DataTable, EmptyState, Notice, Panel } from "../../design-system/components";
import { humanizeStatus } from "../../design-system/components/StatusBadge";
import { formatDay } from "../../utils/dateUtils";
import { useAppSelector } from "../../store/hooks";
import { useFeedback, useInstitutions } from "../../hooks";
import { roleAssignmentService, type UserRoleAssignmentItem } from "../../features/institution-admin/api/roleAssignmentService";
import { RoleSelect } from "../../features/institution-admin/components/RoleSelect";
import { InstitutionPicker } from "../../features/institution-admin/components/InstitutionPicker";
import { getApiErrorMessage } from "../../services/apiHelper";

/** The roles one person holds: see them, give a role, change the role at a place, end one. Same card on staff and student records. */
export function PersonRolesCard({ userAccountId }: { userAccountId: string | null | undefined }) {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const [items, setItems] = useState<UserRoleAssignmentItem[]>([]);
  const { institutions } = useInstitutions(tenantId);
  const notify = useFeedback();
  const [roleCode, setRoleCode] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [ending, setEnding] = useState<UserRoleAssignmentItem | null>(null);
  const [confirmingChange, setConfirmingChange] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    if (!tenantId || !userAccountId) return;
    try { setItems(await roleAssignmentService.listUserRoleAssignments(tenantId, userAccountId)); setError(""); }
    catch (cause) { setError(getApiErrorMessage(cause)); }
  }, [tenantId, userAccountId]);

  useEffect(() => { void load(); }, [load]);

  if (!userAccountId) return null;
  const active = items.filter((item) => item.status === "ACTIVE");
  // One role per place: giving a role where this person already has one replaces it. Roles at other places stay (Addendum rule 10).
  const replacing = roleCode
    ? active.find((item) => item.scopeType === "INSTITUTION" && !item.departmentId && item.institutionId === institutionId && item.roleCode !== roleCode)
    : undefined;
  const nameOf = (id?: string) => institutions.find((item) => item.institutionId === id)?.institutionName ?? "Whole institution";

  const add = async () => {
    setBusy(true); setError("");
    try {
      await roleAssignmentService.assignRole(tenantId, userAccountId, { roleCode, scopeType: "INSTITUTION", institutionId });
      setRoleCode(""); notify.success("Role given."); await load();
    } catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { setBusy(false); setConfirmingChange(false); }
  };
  const end = async () => {
    if (!ending) return;
    setBusy(true); setError("");
    try { await roleAssignmentService.endRoleAssignment(tenantId, ending.userRoleAssignmentId); notify.success("Role ended."); await load(); }
    catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { setBusy(false); setEnding(null); }
  };

  return (
    <Panel title="Roles" description="What this person can do comes from their roles.">
      {error && <Notice tone="danger" inline>{error}</Notice>}
      {active.length === 0
        ? <EmptyState title="No role yet" description="Give a role below so this person can do their work." />
        : (
          <DataTable headers={["Role", "Where", "Since", ""]} ariaLabel="Roles of this person">
            {active.map((item) => (
              <tr key={item.userRoleAssignmentId}>
                <td><strong>{item.roleName ?? item.roleCode}</strong></td>
                <td>{item.scopeType === "TENANT" ? <Badge tone="info">Whole school</Badge> : nameOf(item.institutionId)}</td>
                <td>{formatDay(item.effectiveFrom)}</td>
                <td><Button variant="tertiary" size="sm" onClick={() => setEnding(item)}>End role</Button></td>
              </tr>
            ))}
          </DataTable>
        )}
      <div className="app-filter-bar">
        <RoleSelect id="person-role" label={active.length > 0 ? "Give or change a role" : "Give a role"} tenantId={tenantId} value={roleCode} onChange={setRoleCode} emptyLabel="Choose a role" />
        <InstitutionPicker id="person-role-institution" label="Where" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
        <Button onClick={() => (replacing ? setConfirmingChange(true) : void add())} busy={busy} disabled={!roleCode || !institutionId}>{replacing ? "Change role" : "Give role"}</Button>
      </div>
      {replacing && (
        <Notice tone="warning" inline title="This replaces the current role here">
          {replacing.roleName ?? replacing.roleCode} ends at {nameOf(replacing.institutionId)} and the new role starts. Roles at other places stay as they are.
        </Notice>
      )}
      <ConfirmDialog isOpen={confirmingChange && Boolean(replacing)} onClose={() => setConfirmingChange(false)} onConfirm={() => void add()} busy={busy}
        title="Change this role?" message={`${replacing?.roleName ?? "The current role"} will be replaced by ${humanizeStatus(roleCode)} at ${nameOf(replacing?.institutionId)}. This happens straight away.`} confirmLabel="Change role" />
      <ConfirmDialog isOpen={Boolean(ending)} onClose={() => setEnding(null)} onConfirm={() => void end()} busy={busy}
        title="End this role?" message={`${ending?.roleName ?? "This role"} stops working for this person straight away.`} confirmLabel="End role" />
    </Panel>
  );
}
