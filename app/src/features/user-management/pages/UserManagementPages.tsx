import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import {
  Button,
  ConfirmDialog as DsConfirmDialog,
  DataTable,
  EmptyState,
  ErrorState,
  Modal,
  Notice,
  PageHeader,
  Panel,
  PhoneField,
  SearchBox,
  SelectField,
  ShareMenu,
  SkeletonCard,
  SkeletonTable,
  SkeletonText,
  StatusBadge,
  TextField,
} from "../../../design-system/components";
import { useAppSelector } from "../../../store/hooks";
import type { TenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { useFormErrors } from "../../../hooks";
import { PersonRolesCard } from "../../../components/common/PersonRolesCard";
import { SignInAccountCard } from "../../../components/common/SignInAccountCard";
import { MfaResetDialog } from "../../auth/components/MfaResetDialog";
import { serverMessage } from "../../auth/serverMessage";
import { UserLimitBanner } from "../components/users/UserLimitBanner";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { getApiErrorMessage, type ApiError } from "../../../services/apiHelper";
import {
  userManagementService,
  type ActingScope,
  type CreateUserResponse,
  type ScopeType,
  type TopUserResponse,
  type UserSummary,
} from "../api/userManagementService";
import {
  ScopeFields,
  CreateUserCheckModal,
  CreateUserModal,
  CreateStudentModal,
  CreatedCredentialsModal,
  CreateTopUserModal,
  BulkUploadModal,
  StudentStatusPanel,
  GuardianManagementPanel,
  StudentFamilyImportModal,
  StudentOnboardingSection,
} from "../components";

export {
  ScopeFields,
  CreateUserCheckModal,
  CreateUserModal,
  CreateStudentModal,
  CreatedCredentialsModal,
  CreateTopUserModal,
  BulkUploadModal,
  StudentStatusPanel,
  GuardianManagementPanel,
  StudentFamilyImportModal,
  StudentOnboardingSection,
};

type LoadState = "idle" | "loading" | "loaded" | "denied" | "error";

function isForbidden(error: unknown): boolean {
  return !!(
    error &&
    typeof error === "object" &&
    "isAxiosError" in error &&
    (error as ApiError).response?.status === 403
  );
}

// Re-export aliases for tests and backward compatibility
export const CreateUserCheckDialog = CreateUserCheckModal;
export const CreateUserDialog = CreateUserModal;
export const CreateGovernanceUserDialog = CreateTopUserModal;
export const BulkUploadUsersDialog = BulkUploadModal;
export const OneTimePasswordModal = CreatedCredentialsModal;

export function ConfirmDialog({
  title,
  description,
  confirmLabel,
  danger,
  busy,
  onConfirm,
  onCancel,
}: {
  titleId?: string;
  title: string;
  description: string;
  confirmLabel: string;
  danger?: boolean;
  busy: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <DsConfirmDialog
      isOpen={true}
      title={title}
      message={description}
      confirmLabel={confirmLabel}
      confirmTone={danger ? "danger" : "primary"}
      busy={busy}
      onConfirm={onConfirm}
      onClose={onCancel}
    />
  );
}

function MoreActionsMenu({ items }: { items: { label: string; onClick: () => void }[] }) {
  const [open, setOpen] = useState(false);
  const [alignLeft, setAlignLeft] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const handleOutside = (e: MouseEvent) => {
      if (
        menuRef.current &&
        !menuRef.current.contains(e.target as Node) &&
        !triggerRef.current?.contains(e.target as Node)
      ) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", handleOutside);
    return () => document.removeEventListener("mousedown", handleOutside);
  }, [open]);

  useEffect(() => {
    if (!open || !triggerRef.current) return;
    const rect = triggerRef.current.getBoundingClientRect();
    // DOM geometry is only available after the menu opens; this measurement is intentionally effect-driven.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setAlignLeft(rect.left < 220 || rect.right - 220 < 16);
  }, [open]);

  useEffect(() => {
    if (open && menuRef.current) {
      const menuItems = menuRef.current.querySelectorAll<HTMLButtonElement>('[role="menuitem"]');
      if (menuItems.length > 0) menuItems[0].focus();
    }
  }, [open]);

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (!open) {
      if (e.key === "ArrowDown" || e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        setOpen(true);
      }
      return;
    }

    if (e.key === "Escape") {
      e.preventDefault();
      setOpen(false);
      triggerRef.current?.focus();
      return;
    }

    const menuItems = menuRef.current
      ? Array.from(menuRef.current.querySelectorAll<HTMLButtonElement>('[role="menuitem"]'))
      : [];
    if (menuItems.length === 0) return;
    const activeIndex = menuItems.indexOf(document.activeElement as HTMLButtonElement);

    if (e.key === "ArrowDown") {
      e.preventDefault();
      const nextIndex = activeIndex < menuItems.length - 1 ? activeIndex + 1 : 0;
      menuItems[nextIndex]?.focus();
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      const prevIndex = activeIndex > 0 ? activeIndex - 1 : menuItems.length - 1;
      menuItems[prevIndex]?.focus();
    } else if (e.key === "Home") {
      e.preventDefault();
      menuItems[0]?.focus();
    } else if (e.key === "End") {
      e.preventDefault();
      menuItems[menuItems.length - 1]?.focus();
    } else if (e.key === "Tab") {
      setOpen(false);
    }
  };

  const closeMenu = () => {
    setOpen(false);
    triggerRef.current?.focus();
  };

  return (
    <div onKeyDown={handleKeyDown} style={{ position: "relative" }}>
      <button
        ref={triggerRef}
        type="button"
        className="eds-button eds-button--secondary"
        onClick={() => setOpen((v) => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label="More user actions"
      >
        More ▾
      </button>
      {open && (
        <div
          ref={menuRef}
          role="menu"
          className="app-row-menu__dropdown"
          aria-label="More user actions"
          style={{
            position: "absolute",
            left: alignLeft ? 0 : "auto",
            right: alignLeft ? "auto" : 0,
            top: "calc(100% + 4px)",
            zIndex: 50,
            background: "var(--color-bg-surface)",
            border: "1px solid var(--color-border-divider)",
            borderRadius: "var(--radius-md)",
            boxShadow: "var(--elevation-2)",
            minWidth: "220px",
            maxWidth: "calc(100vw - 32px)",
            padding: "var(--space-1) 0",
          }}
          onClick={closeMenu}
        >
          {items.map((item) => (
            <button
              key={item.label}
              role="menuitem"
              onClick={item.onClick}
              style={{
                display: "block",
                width: "100%",
                textAlign: "left",
                padding: "var(--space-2) var(--space-4)",
                background: "none",
                border: "none",
                cursor: "pointer",
                fontSize: "0.875rem",
                color: "var(--color-text)",
              }}
              onMouseEnter={(e) => { (e.currentTarget as HTMLButtonElement).style.background = "var(--color-bg-subtle)"; }}
              onMouseLeave={(e) => { (e.currentTarget as HTMLButtonElement).style.background = "none"; }}
            >
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

/** The caller's own active-role scope, as the default "Acting scope" - scope matching is exact
 *  (see PermissionEvaluatorService), so a School/College/Department-scoped role defaulting to
 *  "Tenant (university-wide)" got USER_VIEW denied on every "Load users" until they manually
 *  switched the dropdown. Falls back to TENANT only for the genuinely tenant-wide roles
 *  (Management, University Admin, ...) or before /me/permissions has loaded. */
const readableType = (code: unknown) => String(code ?? "").toLowerCase().replace(/_/g, " ").replace(/^./, (c) => c.toUpperCase());
/** The owner of a standalone school or college always works across the whole institution: nothing to choose. */
const ownsStandalone = (permissions: TenantPermissions | null) =>
  Boolean(permissions && permissions.scopeType === "TENANT" && ["SCHOOL_ADMIN", "COLLEGE_ADMIN"].includes(permissions.activeRoleCode ?? ""));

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

export function UserListPage() {
  const navigate = useNavigate();
  const [typeFilter, setTypeFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");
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
  const [createdUser, setCreatedUser] = useState<CreateUserResponse | TopUserResponse | null>(null);
  const autoLoadedRef = useRef(false);

  const load = async () => {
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
      setUsers(data.users);
      setState("loaded");
    } catch (error) {
      setUsers([]);
      if (isForbidden(error)) {
        setState("denied");
      } else {
        setState("error");
      }
      setErrorMessage(getApiErrorMessage(error));
    }
  };

  // /me/permissions can resolve after this page's first render; keep the scope in step with it
  // until the person picks a scope themselves (ScopeFields' onChange below sets scopeTouched).
  useEffect(() => {
    if (scopeTouched) return;
    setScope(defaultScopeFrom(activePermissions));
  }, [activePermissions, scopeTouched]);

  // Auto-load once the real scope is known, so a non-tenant-wide role sees their register
  // immediately instead of first hitting an empty/denied state at the old hardcoded TENANT
  // default and having to notice the dropdown and press "Load users" a second time.
  useEffect(() => {
    if (autoLoadedRef.current || scopeTouched) return;
    if (!activePermissions) return;
    if (scope.scopeType !== "TENANT" && !scope.institutionId) return;
    autoLoadedRef.current = true;
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activePermissions, scope, scopeTouched]);

  if (!tenantId) {
    return (
      <div className="app-page">
        <PageHeader title="Users & roles" description="Manage the user accounts of your institution. You can see only the users within your access." />
        <ErrorState
          title="Not available"
          message="This screen is for tenant accounts. No tenant is associated with your sign-in."
        />
      </div>
    );
  }

  const filtered = users.filter((u) =>
    (u.displayName + " " + u.email).toLowerCase().includes(query.toLowerCase())
    && (!typeFilter || u.userType === typeFilter)
    && (!statusFilter || u.status === statusFilter)
  );
  const types = Array.from(new Set(users.map((u) => u.userType))).sort();
  const statuses = Array.from(new Set(users.map((u) => u.status))).sort();
  const openUser = (id: string) => navigate(`/tenants/users/${id}?scopeType=${scope.scopeType}${scope.institutionId ? `&institutionId=${scope.institutionId}` : ""}${scope.departmentId ? `&departmentId=${scope.departmentId}` : ""}`);

  return (
    <div className="app-page">
      <PageHeader
        title="Users & roles"
        description="Create sign-in accounts and give people their roles."
        actions={
          <div style={{ display: "flex", gap: "var(--space-2)", alignItems: "center" }}>
            <MoreActionsMenu
              items={[
                { label: "Check if I can create a user", onClick: () => setShowCreateCheck(true) },
                { label: "Add a student", onClick: () => navigate("/tenants/students?add=1") },
                { label: "Add students from a file", onClick: () => navigate("/tenants/students?import=1") },
                { label: "Bulk import user accounts", onClick: () => setShowBulkModal(true) },
                { label: "Add staff", onClick: () => navigate("/university/staff?add=1") },
              ]}
            />
            <Button variant="primary" onClick={() => setShowCreateModal(true)}>
              Create user
            </Button>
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
            {types.map((type) => <option key={type} value={type}>{readableType(type)}</option>)}
          </SelectField>
          <SelectField id="user-status-filter" label="Status" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">All</option>
            {statuses.map((status) => <option key={status} value={status}>{readableType(status)}</option>)}
          </SelectField>
          <Button type="submit" busy={state === "loading"}>
            Load users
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
      {state === "loading" && <Panel title="User register"><SkeletonTable rows={5} columns={6} /></Panel>}

      {state === "loaded" && (
        <Panel
          title="User list"
          description={`${filtered.length} of ${users.length} user${users.length === 1 ? "" : "s"}`}
        >
          {filtered.length === 0 ? (
            <EmptyState
              title="No users match"
              description="No user accounts were found for this scope or search."
            />
          ) : (
            <DataTable
              headers={["Name", "Email", "Mobile", "Type", "Status", "Action"]}
            >
              {filtered.map((u) => (
                <tr key={u.userAccountId} style={{ cursor: "pointer" }} onClick={() => openUser(u.userAccountId)}>
                  <td>
                    <strong>{u.displayName}</strong>
                  </td>
                  <td>{u.email}</td>
                  <td>{u.mobile}</td>
                  <td>{readableType(u.userType)}</td>
                  <td>
                    <StatusBadge status={u.status} />
                  </td>
                  <td>
                    <Link
                      onClick={(e) => e.stopPropagation()}
                      className="eds-link-button"
                      to={`/tenants/users/${u.userAccountId}?scopeType=${scope.scopeType}${
                        scope.institutionId ? `&institutionId=${scope.institutionId}` : ""
                      }${scope.departmentId ? `&departmentId=${scope.departmentId}` : ""}`}
                    >
                      View
                    </Link>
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
          description="Select Load users to see the list."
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

type ActionBanner = { tone: "success" | "info" | "danger"; message: string } | null;

export function UserDetailPage() {
  const { userId } = useParams<{ userId: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId);
  // MFA-01: nobody resets their own two-step login (the server refuses it too).
  const currentUserId = useAppSelector((state) => state.auth.user?.id);

  const initialScopeType = searchParams.get("scopeType") as ScopeType | null;
  const [scope, setScope] = useState<ActingScope>({
    scopeType: initialScopeType ?? "TENANT",
    institutionId: searchParams.get("institutionId") ?? "",
    departmentId: searchParams.get("departmentId") ?? "",
  });
  const [needsScope, setNeedsScope] = useState(!initialScopeType);

  const [state, setState] = useState<LoadState>(initialScopeType ? "loading" : "idle");
  const [user, setUser] = useState<UserSummary | null>(null);
  const [errorMessage, setErrorMessage] = useState("");

  const [fields, setFields] = useState({ displayName: "", email: "", mobile: "" });
  const [saving, setSaving] = useState(false);
  const [saveBanner, setSaveBanner] = useState<ActionBanner>(null);

  const [actionInstitutionId, setActionInstitutionId] = useState(scope.institutionId ?? "");
  const [actionInstitutions, setActionInstitutions] = useState<InstitutionItem[]>([]);
  const [actionInstitutionsLoading, setActionInstitutionsLoading] = useState(false);
  const [actionInstitutionsError, setActionInstitutionsError] = useState("");
  const [confirming, setConfirming] = useState<"deactivate" | "reset" | "unlock" | "mfa" | null>(null);
  const [mfaError, setMfaError] = useState("");
  const [actionBusy, setActionBusy] = useState(false);
  const [actionBanner, setActionBanner] = useState<ActionBanner>(null);
  const [temporaryPassword, setTemporaryPassword] = useState<string | null>(null);
  const [copyNotice, setCopyNotice] = useState("");
  const { fieldErrors, setFieldError, clearFieldError, clearAll, handleApiError } = useFormErrors();
  const latestUserIdRef = useRef<string | undefined>(userId);
  latestUserIdRef.current = userId;

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    setActionInstitutionsLoading(true);
    setActionInstitutionsError("");
    institutionService.listInstitutions(tenantId)
      .then((response) => {
        if (active) setActionInstitutions(response.items ?? []);
      })
      .catch((error) => {
        if (active) {
          setActionInstitutions([]);
          setActionInstitutionsError(getApiErrorMessage(error));
        }
      })
      .finally(() => {
        if (active) setActionInstitutionsLoading(false);
      });
    return () => { active = false; };
  }, [tenantId]);

  const load = async (scopeToUse: ActingScope, targetUserId = userId) => {
    if (!tenantId || !targetUserId) return;
    setState("loading");
    setErrorMessage("");
    try {
      const { data } = await userManagementService.getUser(tenantId, targetUserId, scopeToUse);
      if (latestUserIdRef.current !== targetUserId) return;
      setUser(data);
      setFields({ displayName: data.displayName, email: data.email, mobile: data.mobile });
      setState("loaded");
    } catch (error) {
      if (latestUserIdRef.current !== targetUserId) return;
      setUser(null);
      setState(isForbidden(error) ? "denied" : "error");
      setErrorMessage(getApiErrorMessage(error));
    }
  };

  useEffect(() => {
    setSaveBanner(null);
    setActionBanner(null);
    setTemporaryPassword(null);
    setCopyNotice("");
    if ((initialScopeType || !needsScope) && userId) {
      void load(scope, userId);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userId, initialScopeType, needsScope]);

  useEffect(() => {
    if (actionInstitutions.length === 1 && !actionInstitutionId) setActionInstitutionId(actionInstitutions[0].institutionId);
  }, [actionInstitutions, actionInstitutionId]);

  if (!tenantId || !userId) {
    return (
      <div className="app-page">
        <PageHeader title="User detail" description="View and update a user’s account and profile details." />
        <ErrorState
          title="Not available"
          message="This screen is for tenant accounts with a valid user ID."
        />
      </div>
    );
  }

  const submitScope = (event: FormEvent) => {
    event.preventDefault();
    setNeedsScope(false);
    void load(scope);
  };

  const saveEdit = async (event: FormEvent) => {
    event.preventDefault();
    setSaving(true);
    setSaveBanner(null);
    clearAll();
    try {
      const { data } = await userManagementService.updateUser(tenantId, userId, scope, fields);
      setUser(data);
      setSaveBanner({ tone: "success", message: "Changes saved." });
    } catch (error) {
      handleApiError(error);
      setSaveBanner({
        tone: isForbidden(error) ? "danger" : "danger",
        message: getApiErrorMessage(error),
      });
    } finally {
      setSaving(false);
    }
  };

  const runDeactivate = async () => {
    setActionBusy(true);
    setActionBanner(null);
    try {
      const { data } = await userManagementService.deactivateUser(
        tenantId,
        userId,
        actionInstitutionId
      );
      if (data.reasonCode === "ALREADY_DEACTIVATED") {
        setActionBanner({ tone: "info", message: data.message });
      } else {
        setActionBanner({ tone: "success", message: data.message });
        setUser((prev) => (prev ? { ...prev, status: "DEACTIVATED" } : prev));
      }
      setConfirming(null);
    } catch (error) {
      setActionBanner({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setActionBusy(false);
    }
  };

  const runResetPassword = async () => {
    setActionBusy(true);
    setActionBanner(null);
    try {
      const { data } = await userManagementService.resetPassword(
        tenantId,
        userId,
        actionInstitutionId
      );
      setTemporaryPassword(data.temporaryPassword);
      setConfirming(null);
    } catch (error) {
      setActionBanner({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setActionBusy(false);
    }
  };

  const runUnlock = async () => {
    setActionBusy(true);
    setActionBanner(null);
    try {
      const { data } = await userManagementService.unlockUser(
        tenantId,
        userId,
        actionInstitutionId
      );
      setActionBanner({ tone: "success", message: data.message });
      setConfirming(null);
    } catch (error) {
      setActionBanner({ tone: "danger", message: getApiErrorMessage(error) });
    } finally {
      setActionBusy(false);
    }
  };

  const runMfaReset = async (reason: string) => {
    setActionBusy(true);
    setActionBanner(null);
    setMfaError("");
    try {
      const { data } = await userManagementService.resetMfa(tenantId, userId, actionInstitutionId, reason);
      setActionBanner({ tone: "success", message: data.message });
      setConfirming(null);
    } catch (error) {
      setMfaError(serverMessage(error));
    } finally {
      setActionBusy(false);
    }
  };

  const copyTempPassword = async () => {
    if (!temporaryPassword) return;
    try {
      await navigator.clipboard.writeText(temporaryPassword);
      setCopyNotice("Copied to clipboard.");
    } catch {
      setCopyNotice("Could not copy automatically - select and copy the password manually.");
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="User detail"
        description="View, edit and manage one user’s account. Some changes depend on your role and the institution you manage."
        actions={
          <Button variant="secondary" onClick={() => navigate("/university/users")}>
            Back to users
          </Button>
        }
      />

      {needsScope && (
        <Panel
          title="Choose a scope"
          description="State the scope your own role assignment is acting in, then load this user."
        >
          <form
            className="app-toolbar"
            style={{ flexDirection: "column", alignItems: "stretch" }}
            onSubmit={submitScope}
          >
            <ScopeFields tenantId={tenantId} scope={scope} onChange={setScope} idPrefix="detail" />
            <div>
              <Button type="submit">Load user</Button>
            </div>
          </form>
        </Panel>
      )}

      {!needsScope && state === "loading" && <SkeletonCard><SkeletonText height="1.25rem" width="50%" /><SkeletonText lines={5} /></SkeletonCard>}
      {!needsScope && state === "denied" && (
        <ErrorState
          title="Permission denied"
          message={errorMessage || "You do not have permission to view this user in this scope."}
        />
      )}
      {!needsScope && state === "error" && (
        <ErrorState
          title="Could not load user"
          message={errorMessage}
          action={
            <Button variant="secondary" onClick={() => void load(scope)}>
              Try again
            </Button>
          }
        />
      )}

      {!needsScope && state === "loaded" && user && (
        <>
          <Panel
            title={user.displayName}
            description={`${readableType(user.userType)} · ${user.email}`}
            action={<StatusBadge status={user.status} />}
          >
            <form
              className="app-form app-form-grid"
              onSubmit={saveEdit}
            >
              <TextField
                id="edit-display-name"
                label="Display name"
                value={fields.displayName}
                disabled={user.status === "DEACTIVATED"}
                onChange={(e) => setFields({ ...fields, displayName: e.target.value })}
              />
              <TextField
                id="edit-email"
                label="Email"
                type="email"
                value={fields.email}
                disabled={user.status === "DEACTIVATED"}
                onChange={(e) => setFields({ ...fields, email: e.target.value })}
              />
              <PhoneField
                id="edit-mobile"
                label="Mobile number"
                value={fields.mobile}
                disabled={user.status === "DEACTIVATED"}
                onChange={(e) => {
                  setFields({ ...fields, mobile: e.target.value });
                  clearFieldError("mobile");
                }}
                fieldName="mobile"
                error={fieldErrors.mobile}
                setFieldError={setFieldError}
                clearFieldError={clearFieldError}
              />
              {user.status === "DEACTIVATED" ? (
                <div className="app-note app-form-grid__full">
                  This account is deactivated. Deactivation is permanent in this system (no
                  reactivate), so it can no longer be edited.
                </div>
              ) : (
                <div className="app-form-grid__full">
                  <Button type="submit" busy={saving}>
                    Save changes
                  </Button>
                </div>
              )}
              {saveBanner && (
                <div className="app-form-grid__full">
                  <Notice tone={saveBanner.tone === "success" ? "success" : "danger"}>
                    {saveBanner.message}
                  </Notice>
                </div>
              )}
            </form>
          </Panel>

          <Panel
            title="Sign-in and security"
            description="Reset a password, unlock the account, reset two-step login or deactivate."
          >
            <div className="app-form app-stack">
              <SelectField autoSingle
                id="action-institution"
                label="Institution"
                required
                value={actionInstitutionId}
                disabled={actionInstitutionsLoading || actionInstitutions.length === 0}
                onChange={(e) => setActionInstitutionId(e.target.value)}
              >
                <option value="">{actionInstitutionsLoading ? "Loading institutions…" : "Choose an institution"}</option>
                {actionInstitutions.map((institution) => (
                  <option key={institution.institutionId} value={institution.institutionId}>
                    {institution.institutionName} · {institution.institutionCode}
                  </option>
                ))}
              </SelectField>
              {actionInstitutionsError && <p className="app-note" role="alert">{actionInstitutionsError}</p>}
              <div className="app-inline-actions">
                <Button
                  variant="danger"
                  disabled={!actionInstitutionId || user.status === "DEACTIVATED"}
                  onClick={() => setConfirming("deactivate")}
                >
                  Deactivate user
                </Button>
                <Button
                  variant="secondary"
                  disabled={!actionInstitutionId}
                  onClick={() => setConfirming("reset")}
                >
                  Reset password
                </Button>
                <Button
                  variant="secondary"
                  disabled={!actionInstitutionId}
                  onClick={() => setConfirming("unlock")}
                >
                  Unlock account
                </Button>
                <Button
                  variant="secondary"
                  disabled={!actionInstitutionId || user.status === "DEACTIVATED" || userId === currentUserId}
                  title={userId === currentUserId ? "You cannot reset your own two-step login" : undefined}
                  onClick={() => { setMfaError(""); setConfirming("mfa"); }}
                >
                  Reset two-step login
                </Button>
              </div>
              {user.status === "DEACTIVATED" && (
                <p className="app-empty-inline">This user is already deactivated.</p>
              )}
              {actionBanner && (
                <div>
                  <Notice tone={actionBanner.tone === "danger" ? "danger" : "success"}>
                    {actionBanner.message}
                  </Notice>
                </div>
              )}
            </div>
          </Panel>

          {user.userType === "STUDENT" && (
            <StudentOnboardingSection tenantId={tenantId} userAccountId={userId!} />
          )}
          <PersonRolesCard userAccountId={userId} />
          <SignInAccountCard userAccountId={userId} noAccountText="This user has no sign-in account yet." buttons={false} />
        </>
      )}

      {confirming === "deactivate" && (
        <ConfirmDialog
          titleId="confirm-deactivate-title"
          title="Deactivate this user?"
          description="This is permanent: the account cannot be switched on again. Their records are kept."
          confirmLabel="Deactivate"
          danger
          busy={actionBusy}
          onConfirm={() => void runDeactivate()}
          onCancel={() => setConfirming(null)}
        />
      )}
      {confirming === "reset" && (
        <ConfirmDialog
          titleId="confirm-reset-title"
          title="Reset this user's password?"
          description="A new temporary password is created and shown to you once. The user's current password stops working immediately."
          confirmLabel="Reset password"
          busy={actionBusy}
          onConfirm={() => void runResetPassword()}
          onCancel={() => setConfirming(null)}
        />
      )}
      <MfaResetDialog
        isOpen={confirming === "mfa"}
        personName={user?.displayName ?? "this user"}
        busy={actionBusy}
        error={mfaError}
        onConfirm={(reason) => void runMfaReset(reason)}
        onCancel={() => setConfirming(null)}
      />
      {confirming === "unlock" && (
        <ConfirmDialog
          titleId="confirm-unlock-title"
          title="Unlock this user's account?"
          description="This lets the person sign in again with a fresh password."
          confirmLabel="Unlock"
          busy={actionBusy}
          onConfirm={() => void runUnlock()}
          onCancel={() => setConfirming(null)}
        />
      )}

      <Modal
        isOpen={!!temporaryPassword}
        onClose={() => {
          setActionBanner({
            tone: "success",
            message:
              "Password reset for this user. The temporary password was shown once and is no longer available.",
          });
          setTemporaryPassword(null);
          setCopyNotice("");
        }}
        title="Copy this password now"
        titleId="temp-password-title"
        description="This temporary password will not be shown again after you close this dialog. It is not stored anywhere in this browser."
        size="sm"
        footer={
          <div className="app-inline-actions">
            <Button variant="secondary" onClick={() => void copyTempPassword()}>
              Copy to clipboard
            </Button>
            <ShareMenu
              text={`Your temporary password for EDU360 is:\n${temporaryPassword ?? ""}\n\nPlease sign in and set a new password.`}
              title="Temporary Password"
              label="Share temporary password"
              asButton
              buttonText="Share"
              buttonVariant="secondary"
            />
            <Button
              onClick={() => {
                setActionBanner({
                  tone: "success",
                  message:
                    "Password reset for this user. The temporary password was shown once and is no longer available.",
                });
                setTemporaryPassword(null);
                setCopyNotice("");
              }}
            >
              I've copied it, close
            </Button>
          </div>
        }
      >
        <TextField id="temp-password-value" label="Temporary password" readOnly value={temporaryPassword ?? ""} onFocus={(e) => e.target.select()} />
        {copyNotice && <p className="app-empty-inline">{copyNotice}</p>}
      </Modal>
    </div>
  );
}

export default UserListPage;
