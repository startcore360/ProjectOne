import { useCallback, useEffect, useState } from "react";
import { Badge, Button, ConfirmDialog, DataTable, EmptyState, Notice, Panel } from "../../design-system/components";
import { useAppSelector } from "../../store/hooks";
import { institutionService, type InstitutionItem } from "../../features/institution-admin/api/institutionService";
import { roleAssignmentService, type UserRoleAssignmentItem } from "../../features/institution-admin/api/roleAssignmentService";
import { RoleSelect } from "../../features/institution-admin/components/RoleSelect";
import { InstitutionPicker } from "../../features/institution-admin/components/InstitutionPicker";
import { getApiErrorMessage } from "../../services/apiHelper";

/** The roles one person holds: see them, give another, end one. Same card on staff and student records. */
export function PersonRolesCard({ userAccountId }: { userAccountId: string | null | undefined }) {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const [items, setItems] = useState<UserRoleAssignmentItem[]>([]);
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [roleCode, setRoleCode] = useState("");
  const [institutionId, setInstitutionId] = useState("");
  const [ending, setEnding] = useState<UserRoleAssignmentItem | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState("");

  const load = useCallback(async () => {
    if (!tenantId || !userAccountId) return;
    try { setItems(await roleAssignmentService.listUserRoleAssignments(tenantId, userAccountId)); setError(""); }
    catch (cause) { setError(getApiErrorMessage(cause)); }
  }, [tenantId, userAccountId]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => {
    if (!tenantId) return;
    institutionService.listInstitutions(tenantId).then((response) => setInstitutions(response.items ?? [])).catch(() => undefined);
  }, [tenantId]);

  if (!userAccountId) return null;
  const active = items.filter((item) => item.status === "ACTIVE");
  const nameOf = (id?: string) => institutions.find((item) => item.institutionId === id)?.institutionName ?? "Whole institution";

  const add = async () => {
    setBusy(true); setError(""); setDone("");
    try {
      await roleAssignmentService.assignRole(tenantId, userAccountId, { roleCode, scopeType: "INSTITUTION", institutionId });
      setRoleCode(""); setDone("Role given."); await load();
    } catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { setBusy(false); }
  };
  const end = async () => {
    if (!ending) return;
    setBusy(true); setError(""); setDone("");
    try { await roleAssignmentService.endRoleAssignment(tenantId, ending.userRoleAssignmentId); setDone("Role ended."); await load(); }
    catch (cause) { setError(getApiErrorMessage(cause)); }
    finally { setBusy(false); setEnding(null); }
  };

  return (
    <Panel title="Roles" description="What this person can do comes from their roles.">
      {error && <Notice tone="danger">{error}</Notice>}
      {done && <Notice tone="success">{done}</Notice>}
      {active.length === 0
        ? <EmptyState title="No role yet" description="Give a role below so this person can do their work." />
        : (
          <DataTable headers={["Role", "Where", "Since", ""]} ariaLabel="Roles of this person">
            {active.map((item) => (
              <tr key={item.userRoleAssignmentId}>
                <td><strong>{item.roleName ?? item.roleCode}</strong></td>
                <td>{item.scopeType === "TENANT" ? <Badge tone="info">Whole school</Badge> : nameOf(item.institutionId)}</td>
                <td>{item.effectiveFrom?.slice(0, 10)}</td>
                <td><Button variant="tertiary" size="sm" onClick={() => setEnding(item)}>End role</Button></td>
              </tr>
            ))}
          </DataTable>
        )}
      <div className="app-filter-bar">
        <RoleSelect id="person-role" label="Give another role" tenantId={tenantId} value={roleCode} onChange={setRoleCode} emptyLabel="Choose a role" />
        <InstitutionPicker id="person-role-institution" label="Where" institutions={institutions} value={institutionId} onChange={setInstitutionId} />
        <Button onClick={() => void add()} busy={busy} disabled={!roleCode || !institutionId}>Give role</Button>
      </div>
      <ConfirmDialog isOpen={Boolean(ending)} onClose={() => setEnding(null)} onConfirm={() => void end()} busy={busy}
        title="End this role?" message={`${ending?.roleName ?? "This role"} stops working for this person straight away.`} confirmLabel="End role" />
    </Panel>
  );
}
