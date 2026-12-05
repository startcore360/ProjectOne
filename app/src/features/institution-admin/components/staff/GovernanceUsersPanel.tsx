import { useCallback, useEffect, useState } from "react";
import { Badge, Button, DataTable, EmptyState, ErrorState, SkeletonCard, SkeletonText } from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { userManagementService, type TopUserListItem } from "../../../user-management/api/userManagementService";

const ROLE_TEXT: Record<string, string> = {
  MANAGEMENT: "Management",
  DATA_PROTECTION_CONTACT: "Data protection contact",
  VICE_CHANCELLOR: "Vice Chancellor",
  GOVERNING_BODY_APPROVER: "Governing body approver",
};

/**
 * The governance / top users of the tenant. They sign in and hold a top role but are not staff records,
 * so they are kept off the Staff list and shown here instead.
 */
export function GovernanceUsersPanel({
  tenantId,
  canAdd,
  onAdd,
  reloadKey,
}: {
  tenantId: string;
  canAdd: boolean;
  onAdd: () => void;
  reloadKey: number;
}) {
  const [items, setItems] = useState<TopUserListItem[] | null>(null);
  const [error, setError] = useState("");
  const [denied, setDenied] = useState(false);

  const load = useCallback(async () => {
    setError("");
    setDenied(false);
    try {
      setItems((await userManagementService.listTopUsers(tenantId)).data);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setItems(null);
      if (status === 403) setDenied(true);
      else setError(getApiErrorMessage(cause));
    }
  }, [tenantId]);

  useEffect(() => {
    void load();
  }, [load, reloadKey]);

  if (denied) {
    return (
      <EmptyState
        title="Governance users are not available to your role"
        description="Ask the person who manages governance accounts if you need to see this list."
        icon="users"
      />
    );
  }
  if (error) {
    return (
      <ErrorState
        title="Could not load governance users"
        message={error}
        action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>}
      />
    );
  }
  if (!items) {
    return (
      <SkeletonCard>
        <SkeletonText lines={4} />
      </SkeletonCard>
    );
  }
  if (items.length === 0) {
    return (
      <EmptyState
        title="No governance users yet"
        description="Management, Vice Chancellor, governing body approver and data protection contact accounts appear here."
        icon="users"
        action={canAdd ? <Button onClick={onAdd}>Add governance user</Button> : undefined}
      />
    );
  }
  return (
    <DataTable headers={["Name", "Role", "Email", "Mobile", "Status"]} ariaLabel="Governance users">
      {items.map((person) => (
        <tr key={`${person.userAccountId}-${person.roleCode}`}>
          <td>
            <strong>{person.displayName}</strong>
          </td>
          <td>{ROLE_TEXT[person.roleCode] ?? person.roleName ?? person.roleCode}</td>
          <td>{person.email || "—"}</td>
          <td>{person.mobile || "—"}</td>
          <td>
            <Badge tone={person.status === "ACTIVE" ? "success" : "neutral"}>
              {person.status === "PENDING_ACTIVATION" ? "Not signed in yet" : person.status === "ACTIVE" ? "Active" : "Deactivated"}
            </Badge>
          </td>
        </tr>
      ))}
    </DataTable>
  );
}
