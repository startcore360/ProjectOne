import { useCallback, useEffect, useState, type FormEvent } from "react";
import {
  ActionMenu,
  Badge,
  Button,
  ConfirmDialog,
  DataTable,
  EmptyState,
  ErrorState,
  FormModal,
  Notice,
  PhoneField,
  SkeletonCard,
  SkeletonText,
  TextField,
  validatePhoneNumber,
} from "../../../../design-system/components";
import { useFeedback, useFormErrors } from "../../../../hooks";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import { userManagementService, type TopUserListItem } from "../../../user-management/api/userManagementService";
import { CreatedCredentialsModal } from "../../../user-management/components/users/CreatedCredentialsModal";
import { governanceRoleLabel, governanceStatusLabel } from "./governanceLabels";

/**
 * The governance / top users of the tenant. They sign in and hold a top role but are not staff records,
 * so they are kept off the Staff list and shown here instead.
 *
 * QA S8: each row offers "Reset password" (USER_PASSWORD_RESET_UNLOCK) and "Edit details" (USER_EDIT).
 * These accounts hold only TENANT-scope roles, so both calls are made at TENANT scope. Each action is
 * hidden when the signed-in role lacks it; the server still decides.
 */
export function GovernanceUsersPanel({
  tenantId,
  canAdd,
  onAdd,
  reloadKey,
  onLoaded,
  canResetPassword = false,
  canEditDetails = false,
  canDeactivate = false,
  currentUserId,
}: {
  tenantId: string;
  canAdd: boolean;
  onAdd: () => void;
  reloadKey: number;
  /** Receives the loaded rows (an empty list on failure), so the page can export them. */
  onLoaded?: (items: TopUserListItem[]) => void;
  canResetPassword?: boolean;
  canEditDetails?: boolean;
  /** Only the owner Admin of the tenant (TPA-24). */
  canDeactivate?: boolean;
  /** The signed-in user: their own row offers no reset (they change it from their profile). */
  currentUserId?: string;
}) {
  const notify = useFeedback();
  const [items, setItems] = useState<TopUserListItem[] | null>(null);
  const [error, setError] = useState("");
  const [denied, setDenied] = useState(false);
  const [actionError, setActionError] = useState("");
  const [resetTarget, setResetTarget] = useState<TopUserListItem | null>(null);
  const [resetting, setResetting] = useState(false);
  const [deactivateTarget, setDeactivateTarget] = useState<TopUserListItem | null>(null);
  const [deactivating, setDeactivating] = useState(false);
  const [newPassword, setNewPassword] = useState<{ person: TopUserListItem; password: string } | null>(null);
  const [editTarget, setEditTarget] = useState<TopUserListItem | null>(null);
  const [editFields, setEditFields] = useState({ displayName: "", mobile: "" });
  const { fieldErrors, formError, setFieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();

  const load = useCallback(async () => {
    setError("");
    setDenied(false);
    try {
      const rows = (await userManagementService.listTopUsers(tenantId)).data;
      setItems(rows);
      onLoaded?.(rows);
    } catch (cause) {
      const status = (cause as { response?: { status?: number } })?.response?.status;
      setItems(null);
      onLoaded?.([]);
      if (status === 403) setDenied(true);
      else setError(getApiErrorMessage(cause));
    }
  }, [tenantId, onLoaded]);

  useEffect(() => {
    void load();
  }, [load, reloadKey]);

  const runReset = async () => {
    if (!resetTarget) return;
    setResetting(true);
    setActionError("");
    try {
      // No institution: these accounts are tenant-wide, so the reset is checked at TENANT scope.
      const { data } = await userManagementService.resetPassword(tenantId, resetTarget.userAccountId, null);
      setNewPassword({ person: resetTarget, password: data.temporaryPassword });
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      setResetting(false);
      setResetTarget(null);
    }
  };

  const runDeactivate = async () => {
    if (!deactivateTarget) return;
    setDeactivating(true);
    setActionError("");
    try {
      await userManagementService.deactivateUser(tenantId, deactivateTarget.userAccountId, null);
      notify.success(`${deactivateTarget.displayName} is deactivated.`);
      void load();
    } catch (cause) {
      setActionError(getApiErrorMessage(cause));
    } finally {
      setDeactivating(false);
      setDeactivateTarget(null);
    }
  };

  const openEdit = (person: TopUserListItem) => {
    clearAll();
    setActionError("");
    setEditFields({ displayName: person.displayName, mobile: person.mobile ?? "" });
    setEditTarget(person);
  };

  const saveEdit = async (event: FormEvent) => {
    event.preventDefault();
    if (!editTarget) return;
    clearAll();
    const problems: Record<string, string> = {};
    if (!editFields.displayName.trim()) problems.displayName = "Enter the full name.";
    const mobile = validatePhoneNumber(editFields.mobile, false);
    if (mobile) problems.mobile = mobile;
    if (Object.keys(problems).length > 0) {
      setFieldErrors(problems);
      return;
    }
    try {
      // Email is the sign-in name and is never sent: changing it here would not reach the sign-in service.
      // An empty mobile is sent only to clear a saved one (an omitted field is left as it was).
      const mobileValue = editFields.mobile.trim();
      await userManagementService.updateUser(tenantId, editTarget.userAccountId, { scopeType: "TENANT" }, {
        displayName: editFields.displayName.trim(),
        mobile: (mobileValue || editTarget.mobile) ? mobileValue : undefined,
      });
      setEditTarget(null);
      notify.success("Details saved.");
      void load();
    } catch (cause) {
      handleApiError(cause);
    }
  };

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
        action={canAdd ? <Button onClick={onAdd}>Add governance member</Button> : undefined}
      />
    );
  }

  const rowActions = (person: TopUserListItem) => {
    if (person.status === "DEACTIVATED") return [];
    return [
      ...(canResetPassword && person.userAccountId !== currentUserId
        ? [{ label: "Reset password", onSelect: () => { setActionError(""); setResetTarget(person); } }]
        : []),
      ...(canEditDetails ? [{ label: "Edit details", onSelect: () => openEdit(person) }] : []),
      ...(canDeactivate && person.userAccountId !== currentUserId
        ? [{ label: "Deactivate", onSelect: () => { setActionError(""); setDeactivateTarget(person); } }]
        : []),
    ];
  };
  const showActions = canResetPassword || canEditDetails || canDeactivate;

  return (
    <>
      {actionError && <Notice tone="danger" inline>{actionError}</Notice>}
      <DataTable
        headers={showActions ? ["Name", "Role", "Email", "Mobile", "Status", ""] : ["Name", "Role", "Email", "Mobile", "Status"]}
        ariaLabel="Governance users"
      >
        {items.map((person) => (
          <tr key={`${person.userAccountId}-${person.roleCode}`}>
            <td>
              <strong>{person.displayName}</strong>
            </td>
            <td>{governanceRoleLabel(person)}</td>
            <td>{person.email || "—"}</td>
            <td>{person.mobile || "—"}</td>
            <td>
              <Badge tone={person.status === "ACTIVE" ? "success" : "neutral"}>{governanceStatusLabel(person)}</Badge>
            </td>
            {showActions && (
              <td>
                {rowActions(person).length > 0 && <ActionMenu label="Actions" items={rowActions(person)} />}
              </td>
            )}
          </tr>
        ))}
      </DataTable>

      <ConfirmDialog
        isOpen={!!resetTarget}
        title="Reset this person's password?"
        message={
          <>
            A new temporary password is created for <strong>{resetTarget?.displayName}</strong> and shown to you once.
            Their current password stops working immediately.
          </>
        }
        confirmLabel="Reset password"
        confirmTone="primary"
        busy={resetting}
        onConfirm={() => void runReset()}
        onClose={() => setResetTarget(null)}
      />
      <ConfirmDialog
        isOpen={!!deactivateTarget}
        title="Deactivate this governance member?"
        message={
          <>
            <strong>{deactivateTarget?.displayName}</strong> is signed out and can no longer sign in. This cannot be
            undone. Their name and past decisions stay in the records. Approvals waiting for them need another person
            in the same role.
          </>
        }
        confirmLabel="Deactivate"
        confirmTone="danger"
        busy={deactivating}
        onConfirm={() => void runDeactivate()}
        onClose={() => setDeactivateTarget(null)}
      />
      <CreatedCredentialsModal
        isOpen={!!newPassword}
        onClose={() => setNewPassword(null)}
        user={{
          displayName: newPassword?.person.displayName ?? "",
          email: newPassword?.person.email ?? undefined,
          temporaryPassword: newPassword?.password,
        }}
        title="Copy this password now"
        kicker="Password reset"
        description="This temporary password will not be shown again after you close this dialog. It is not stored anywhere in this browser."
        summary={<>New temporary password for <strong>{newPassword?.person.displayName}</strong>.</>}
      />
      <FormModal
        isOpen={!!editTarget}
        onClose={() => setEditTarget(null)}
        title="Edit details"
        description="Change the name and mobile number shown for this governance member."
        submitLabel="Save changes"
        error={formError}
        onSubmit={saveEdit}
      >
        <TextField
          id="governance-edit-name"
          label="Full name"
          required
          value={editFields.displayName}
          error={fieldErrors.displayName}
          onChange={(e) => {
            setEditFields({ ...editFields, displayName: e.target.value });
            clearFieldError("displayName");
          }}
        />
        <TextField
          id="governance-edit-email"
          label="Email (sign-in name)"
          value={editTarget?.email ?? ""}
          readOnly
          hint="The email is how this person signs in, so it cannot be changed here."
        />
        <PhoneField
          id="governance-edit-mobile"
          label="Mobile number"
          value={editFields.mobile}
          fieldName="mobile"
          error={fieldErrors.mobile}
          setFieldError={setFieldError}
          clearFieldError={clearFieldError}
          onChange={(e) => {
            setEditFields({ ...editFields, mobile: e.target.value });
            clearFieldError("mobile");
          }}
        />
      </FormModal>
    </>
  );
}
