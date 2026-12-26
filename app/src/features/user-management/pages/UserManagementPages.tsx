import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  ActionMenu,
  Button,
  DataTable,
  EmptyState,
  ErrorState,
  PageHeader,
  Panel,
  SearchBox,
  SelectField,
  SkeletonTable,
  StatusBadge,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import type { TenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { UserLimitBanner } from "../components/users/UserLimitBanner";
import { getApiErrorMessage, type ApiError } from "../../../services/apiHelper";
import {
  userManagementService,
  type ActingScope,
  type CreateUserResponse,
  type TopUserResponse,
  type UserSummary,
} from "../api/userManagementService";
import {
  ScopeFields,
  CreateUserCheckModal,
  CreateUserModal,
  CreateTopUserModal,
  CreatedCredentialsModal,
  BulkUploadModal,
  StudentStatusPanel,
  GuardianManagementPanel,
} from "../components";
import { humanizeCode } from "../labels";
import "../userManagement.css";

// The detail page lives in its own file; it is re-exported here so existing imports keep working.
export { UserDetailPage } from "./UserDetailPage";
export { StudentStatusPanel, GuardianManagementPanel };

type LoadState = "idle" | "loading" | "loaded" | "denied" | "error";

function isForbidden(error: unknown): boolean {
  return !!(
    error &&
    typeof error === "object" &&
    "isAxiosError" in error &&
    (error as ApiError).response?.status === 403
  );
}

/** The owner of a standalone school or college always works across the whole institution: nothing to choose. */
const ownsStandalone = (permissions: TenantPermissions | null) =>
  Boolean(permissions && permissions.scopeType === "TENANT" && ["SCHOOL_ADMIN", "COLLEGE_ADMIN"].includes(permissions.activeRoleCode ?? ""));

/** The caller's own active-role scope is the default "Acting scope". Scope matching is exact on the server,
 *  so a School/College/Department-scoped role must not default to the whole organisation. Falls back to
 *  TENANT only for genuinely organisation-wide roles or before /me/permissions has loaded. */
function defaultScopeFrom(permissions: TenantPermissions | null): ActingScope {
  if (!permissions || !permissions.scopeType || permissions.scopeType === "TENANT") {
    return { scopeType: "TENANT" };
  }
  return {
    scopeType: permissions.scopeType,
    institutionId: permissions.institutionId ?? undefined,
    departmentId: permissions.departmentId ?? undefined,
  };
}

const NO_ROLE = "__none__";

export function UserListPage() {
  const { can, canAny, permissions: access } = useTenantAccess();
  // Only the tenant admin may create top users; the server enforces it, this just hides the menu item.
  const canAddTopUser = canAny(["TENANT_TOP_USERS_CREATE"]);
  // The same rules as the Students and Staff pages these items open; the server still decides.
  const canCreateUser = can("USER_CREATE");
  const canBulkUpload = can("USER_BULK_UPLOAD");
  const canAddStaff =
    can("STAFF_RECORD_MANAGE") ||
    ["COLLEGE_ADMIN", "UNIVERSITY_ADMIN", "TENANT_ADMIN"].includes(access?.activeRoleCode ?? "");
  const navigate = useNavigate();
  const [typeFilter, setTypeFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
  const [roleFilter, setRoleFilter] = useState("");
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  const activePermissions = useAppSelector((state) => state.tenantPermissions.current);
  const [scope, setScope] = useState<ActingScope>(() => defaultScopeFrom(activePermissions));
  const [scopeTouched, setScopeTouched] = useState(false);
  const [state, setState] = useState<LoadState>("idle");
  const [users, setUsers] = useState<UserSummary[]>([]);
  const [errorMessage, setErrorMessage] = useState("");
  const [query, setQuery] = useState("");
  const [showCreateCheck, setShowCreateCheck] = useState(false);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [showBulkModal, setShowBulkModal] = useState(false);
  const [showTopUserModal, setShowTopUserModal] = useState(false);
  const [createdUser, setCreatedUser] = useState<CreateUserResponse | TopUserResponse | null>(null);
  const autoLoadedRef = useRef(false);

  const load = useCallback(async () => {
    if (!tenantId) return;
    if (scope.scopeType !== "TENANT" && !scope.institutionId) {
      setState("error");
      setErrorMessage("Choose an institution for this scope before loading users.");
      return;
    }
    if (scope.scopeType === "DEPARTMENT" && !scope.departmentId) {
      setState("error");
      setErrorMessage("Choose a department for this scope before loading users.");
      return;
    }
    setState("loading");
    setErrorMessage("");
    try {
      const { data } = await userManagementService.listUsers(tenantId, scope);
      // The server already leaves out the reserved SYSTEM job account; this is only a safety net,
      // so it can never appear as a row or as a "System" Type filter option.
      setUsers(data.users.filter((u) => u.userType !== "SYSTEM"));
      setState("loaded");
    } catch (error) {
      setUsers([]);
      setState(isForbidden(error) ? "denied" : "error");
      setErrorMessage(getApiErrorMessage(error));
    }
  }, [tenantId, scope]);

  // /me/permissions can resolve after this page's first render; keep the scope in step with it
  // until the person picks a scope themselves (ScopeFields' onChange below sets scopeTouched).
  // Adjusted while rendering rather than in an effect, so no frame shows the stale scope.
  const [seenPermissions, setSeenPermissions] = useState(activePermissions);
  if (activePermissions !== seenPermissions) {
    setSeenPermissions(activePermissions);
    if (!scopeTouched) setScope(defaultScopeFrom(activePermissions));
  }

  // Load once as soon as the real scope is known, so a role limited to one institution sees its
  // users straight away instead of an empty or denied state and a second press of "Load users".
  useEffect(() => {
    if (autoLoadedRef.current || scopeTouched) return;
    if (!activePermissions) return;
    if (scope.scopeType !== "TENANT" && !scope.institutionId) return;
    autoLoadedRef.current = true;
    // Started just after this effect, so the "loading" state is set by the load itself, not by the effect.
    void Promise.resolve().then(load);
  }, [activePermissions, scope, scopeTouched, load]);

  const filtered = useMemo(() => {
    const needle = query.toLowerCase();
    return users.filter((u) =>
      (u.displayName + " " + u.email).toLowerCase().includes(needle)
      && (!typeFilter || u.userType === typeFilter)
      && (!statusFilter || u.status === statusFilter)
      && (!roleFilter || (roleFilter === NO_ROLE ? !u.roleNames?.length : Boolean(u.roleNames?.includes(roleFilter)))),
    );
  }, [users, query, typeFilter, statusFilter, roleFilter]);
  const roles = useMemo(() => Array.from(new Set(users.flatMap((u) => u.roleNames ?? []))).sort(), [users]);
  const types = useMemo(() => Array.from(new Set(users.map((u) => u.userType))).sort(), [users]);
  const statuses = useMemo(() => Array.from(new Set(users.map((u) => u.status))).sort(), [users]);

  if (!tenantId) {
    return (
      <div className="app-page">
        <PageHeader title="Users and roles" description="Manage the user accounts of your institution. You can see only the users within your access." />
        <ErrorState
          title="Not available"
          message="This screen is for school or college accounts. Your sign-in is not linked to one."
        />
      </div>
    );
  }

  const moreItems = [
    ...(canCreateUser
      ? [
          { label: "Check if I can create a user", onSelect: () => setShowCreateCheck(true) },
          { label: "Add a student", onSelect: () => navigate("/admin/students?add=1") },
        ]
      : []),
    ...(canBulkUpload
      ? [
          { label: "Add students from a file", onSelect: () => navigate("/admin/students?import=1") },
          { label: "Bulk import user accounts", onSelect: () => setShowBulkModal(true) },
        ]
      : []),
    ...(canAddStaff ? [{ label: "Add staff", onSelect: () => navigate("/admin/staff?add=1") }] : []),
    ...(canAddTopUser
      ? [{ label: "Add management or governance user", onSelect: () => setShowTopUserModal(true) }]
      : []),
  ];

  const detailPath = (id: string) =>
    `/admin/users/${id}?scopeType=${scope.scopeType}${scope.institutionId ? `&institutionId=${scope.institutionId}` : ""}${scope.departmentId ? `&departmentId=${scope.departmentId}` : ""}`;

  return (
    <div className="app-page">
      <PageHeader
        title="Users and roles"
        description={
          canCreateUser
            ? "Create sign-in accounts and give people their roles."
            : "See the sign-in accounts of your institution."
        }
        actions={
          <div className="um-header-actions">
            {moreItems.length > 0 && <ActionMenu label="More" items={moreItems} />}
            {canCreateUser && (
              <Button variant="primary" onClick={() => setShowCreateModal(true)}>
                Create user
              </Button>
            )}
          </div>
        }
      />

      <UserLimitBanner tenantId={tenantId} />

      <section className="app-panel" aria-label="Choose a scope">
        <form
          className="app-filter-bar"
          onSubmit={(e) => {
            e.preventDefault();
            void load();
          }}
        >
          {!ownsStandalone(activePermissions) && (
            <ScopeFields
              tenantId={tenantId}
              scope={scope}
              onChange={(next) => {
                setScopeTouched(true);
                setScope(next);
              }}
              idPrefix="list"
            />
          )}
          <SearchBox label="Search" value={query} onChange={setQuery} placeholder="Search name or email" />
          <SelectField id="user-type-filter" label="Type" value={typeFilter} onChange={(e) => setTypeFilter(e.target.value)}>
            <option value="">All types</option>
            {types.map((type) => <option key={type} value={type}>{humanizeCode(type)}</option>)}
          </SelectField>
          <SelectField id="user-role-filter" label="Role" value={roleFilter} onChange={(e) => setRoleFilter(e.target.value)}>
            <option value="">All roles</option>
            {roles.map((role) => <option key={role} value={role}>{role}</option>)}
            <option value={NO_ROLE}>No role</option>
          </SelectField>
          <SelectField id="user-status-filter" label="Status" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">All</option>
            {statuses.map((status) => <option key={status} value={status}>{humanizeCode(status)}</option>)}
          </SelectField>
          <Button type="submit" busy={state === "loading"}>
            Search
          </Button>
        </form>
      </section>

      {state === "denied" && (
        <ErrorState
          title="Permission denied"
          message={errorMessage || "You do not have permission to view users in this scope."}
        />
      )}
      {state === "error" && (
        <ErrorState
          title="Could not load users"
          message={errorMessage}
          action={
            <Button variant="secondary" onClick={() => void load()}>
              Try again
            </Button>
          }
        />
      )}
      {state === "loading" && <Panel title="Users"><SkeletonTable rows={5} columns={6} /></Panel>}

      {state === "loaded" && (
        <Panel
          title="Users"
          description={`${filtered.length} of ${users.length} user${users.length === 1 ? "" : "s"}`}
        >
          {filtered.length === 0 ? (
            <EmptyState
              title="No users match"
              description="No user accounts were found for this scope or search."
            />
          ) : (
            <DataTable headers={["Name", "Role", "Email", "Mobile", "Type", "Status"]}>
              {filtered.map((u) => (
                <tr key={u.userAccountId}>
                  <td>
                    <Link className="um-table-link" to={detailPath(u.userAccountId)}>{u.displayName}</Link>
                  </td>
                  <td>{u.roleNames?.length ? u.roleNames.join(", ") : "No role"}</td>
                  <td>{u.email}</td>
                  <td>{u.mobile}</td>
                  <td>{humanizeCode(u.userType)}</td>
                  <td>
                    <StatusBadge status={u.status} />
                  </td>
                </tr>
              ))}
            </DataTable>
          )}
        </Panel>
      )}

      {state === "idle" && (
        <EmptyState
          title="No users loaded yet"
          description="Select Search to see the list."
        />
      )}

      <CreateUserCheckModal
        tenantId={tenantId}
        isOpen={showCreateCheck}
        onClose={() => setShowCreateCheck(false)}
      />

      <BulkUploadModal
        tenantId={tenantId}
        isOpen={showBulkModal}
        onClose={() => setShowBulkModal(false)}
        onImportComplete={() => {
          void load();
        }}
      />

      <CreateUserModal
        tenantId={tenantId}
        isOpen={showCreateModal}
        onClose={() => setShowCreateModal(false)}
        onCreated={(newUsr) => {
          setShowCreateModal(false);
          setCreatedUser(newUsr);
          void load();
        }}
      />

      <CreateTopUserModal
        tenantId={tenantId}
        isOpen={showTopUserModal}
        onClose={() => setShowTopUserModal(false)}
        onCreated={(topUser) => {
          setShowTopUserModal(false);
          setCreatedUser(topUser);
          void load();
        }}
      />

      {createdUser && (
        <CreatedCredentialsModal
          user={createdUser}
          isOpen={true}
          onClose={() => setCreatedUser(null)}
        />
      )}
    </div>
  );
}

export default UserListPage;
