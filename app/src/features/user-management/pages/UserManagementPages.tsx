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
import { MfaResetDialog } from "../../auth/components/MfaResetDialog";
import { serverMessage } from "../../auth/serverMessage";
import { UserLimitBanner } from "../components/users/UserLimitBanner";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import { getApiErrorMessage, type ApiError } from "../../../services/apiHelper";
import {
  userManagementService,
  type ActingScope,
  type CreateUserResponse,
  type StudentProfileResponse,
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
  const [showCreateStudentModal, setShowCreateStudentModal] = useState(false);
  const [showBulkModal, setShowBulkModal] = useState(false);
  const [showStudentFamilyImport, setShowStudentFamilyImport] = useState(false);
  const [showGovernanceModal, setShowGovernanceModal] = useState(false);
  const [createdUser, setCreatedUser] = useState<CreateUserResponse | TopUserResponse | null>(null);
  const [createdStudent, setCreatedStudent] = useState<StudentProfileResponse | null>(null);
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
  );

  return (
    <div className="app-page">
      <PageHeader
        title="Users & roles"
        description="View and manage tenant user accounts within your permitted scope."
        actions={
          <div style={{ display: "flex", gap: "var(--space-2)", alignItems: "center" }}>
            <MoreActionsMenu
              items={[
                { label: "Check if I can create a user", onClick: () => setShowCreateCheck(true) },
                { label: "Create student profile", onClick: () => setShowCreateStudentModal(true) },
                { label: "Add students from a file", onClick: () => setShowStudentFamilyImport(true) },
                { label: "Bulk import user accounts", onClick: () => setShowBulkModal(true) },
                { label: "Create governance user", onClick: () => setShowGovernanceModal(true) },
              ]}
            />
            <Button variant="primary" onClick={() => setShowCreateModal(true)}>
              Create user
            </Button>
          </div>
        }
      />

      <UserLimitBanner tenantId={tenantId} />

      <Panel
        title="Choose a scope"
        description="State the scope your own role assignment is acting in, then load the register."
      >
        <form
          className="app-toolbar"
          style={{ flexDirection: "column", alignItems: "stretch" }}
          onSubmit={(e) => {
            e.preventDefault();
            void load();
          }}
        >
          <ScopeFields
            tenantId={tenantId}
            scope={scope}
            onChange={(next) => {
              setScopeTouched(true);
              setScope(next);
            }}
            idPrefix="list"
          />
          <div>
            <Button type="submit" busy={state === "loading"}>
              Load users
            </Button>
          </div>
        </form>
      </Panel>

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
          title="User register"
          description={`${filtered.length} of ${users.length} user${users.length === 1 ? "" : "s"} in this scope`}
        >
          <div className="app-toolbar">
            <SearchBox
              value={query}
              onChange={setQuery}
              placeholder="Search name or email"
            />
          </div>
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
                <tr key={u.userAccountId}>
                  <td>
                    <strong>{u.displayName}</strong>
                  </td>
                  <td>{u.email}</td>
                  <td>{u.mobile}</td>
                  <td>{u.userType}</td>
                  <td>
                    <StatusBadge status={u.status} />
                  </td>
                  <td>
                    <Link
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
          description="Choose a scope above and select Load users to view the register."
        />
      )}

      <CreateUserCheckModal
        tenantId={tenantId}
        isOpen={showCreateCheck}
        onClose={() => setShowCreateCheck(false)}
      />

      <StudentFamilyImportModal
        tenantId={tenantId}
        isOpen={showStudentFamilyImport}
        onClose={() => setShowStudentFamilyImport(false)}
        onImportComplete={() => { void load(); }}
      />

      <BulkUploadModal
        tenantId={tenantId}
        isOpen={showBulkModal}
        onClose={() => setShowBulkModal(false)}
        onImportComplete={() => {
          void load();
        }}
      />

      <CreateTopUserModal
        tenantId={tenantId}
        isOpen={showGovernanceModal}
        onClose={() => setShowGovernanceModal(false)}
        onCreated={(topUser) => {
          setShowGovernanceModal(false);
          setCreatedUser(topUser);
          void load();
        }}
      />

      <CreateStudentModal
        tenantId={tenantId}
        isOpen={showCreateStudentModal}
        onClose={() => setShowCreateStudentModal(false)}
        onCreated={(student) => {
          setShowCreateStudentModal(false);
          setCreatedStudent(student);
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

      {createdStudent && (
        <CreatedCredentialsModal
          user={{
            displayName: createdStudent.fullName,
            identifier: { label: "Student code", value: createdStudent.studentCode },
            temporaryPassword: createdStudent.temporaryPassword ?? undefined,
            message: "Student profile and enrolment were created. Login provisioning follows the institution and class settings.",
          }}
          isOpen={true}
          onClose={() => setCreatedStudent(null)}
          title="Student profile created successfully"
          kicker="STUDENT PROFILE"
          description="Share any issued temporary password securely. It is shown only in this confirmation."
        />
      )}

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
          <Button variant="secondary" onClick={() => navigate("/tenants/users")}>
            Back to register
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
            description={`${user.userType} · ${user.email}`}
            action={<StatusBadge status={user.status} />}
          >
            <form
              className="app-form-grid"
              style={{ padding: "0 var(--space-5) var(--space-5)" }}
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
                <div className="app-note" style={{ gridColumn: "1 / -1" }}>
                  This account is deactivated. Deactivation is permanent in this system (no
                  reactivate), so it can no longer be edited.
                </div>
              ) : (
                <div style={{ gridColumn: "1 / -1" }}>
                  <Button type="submit" busy={saving}>
                    Save changes
                  </Button>
                </div>
              )}
              {saveBanner && (
                <div style={{ gridColumn: "1 / -1" }}>
                  <Notice tone={saveBanner.tone === "success" ? "success" : "danger"}>
                    {saveBanner.message}
                  </Notice>
                </div>
              )}
            </form>
          </Panel>

          <Panel
            title="Institution-scoped actions"
            description="Account deactivation and password recovery are always checked against your own institution scope."
          >
            <div style={{ padding: "0 var(--space-5) var(--space-5)" }}>
              <SelectField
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
              <div
                style={{
                  display: "flex",
                  gap: "var(--space-2)",
                  flexWrap: "wrap",
                  marginTop: "var(--space-4)",
                }}
              >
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
                <div style={{ marginTop: "var(--space-3)" }}>
                  <Notice tone={actionBanner.tone === "danger" ? "danger" : "success"}>
                    {actionBanner.message}
                  </Notice>
                </div>
              )}
            </div>
          </Panel>

          {user.userType === "STUDENT" && (
            <>
              <StudentStatusPanel tenantId={tenantId} studentId={userId!} />
              <GuardianManagementPanel
                tenantId={tenantId}
                studentId={userId!}
                institutionId={actionInstitutionId}
              />
            </>
          )}
        </>
      )}

      {confirming === "deactivate" && (
        <ConfirmDialog
          titleId="confirm-deactivate-title"
          title="Deactivate this user?"
          description="This is a permanent soft delete - the account cannot be reactivated afterwards. It never removes the underlying record."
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
          description="A new temporary password will be generated in Keycloak and shown to you once. The user's current password stops working immediately."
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
          description="This restores the user's ability to sign in via a fresh credential reset. See the on-screen note after unlocking for a known limitation."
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
        kicker="ONE-TIME DISPLAY"
        title="Copy this password now"
        titleId="temp-password-title"
        description="This temporary password will not be shown again after you close this dialog. It is not stored anywhere in this browser."
        size="sm"
        footer={
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", width: "100%" }}>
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
        <div className="eds-field">
          <label htmlFor="temp-password-value">Temporary password</label>
          <input
            id="temp-password-value"
            readOnly
            value={temporaryPassword ?? ""}
            onFocus={(e) => e.target.select()}
            style={{
              fontFamily: "monospace",
              fontSize: "1.1rem",
              padding: "var(--space-2)",
              borderRadius: "var(--radius-sm)",
              border: "1px solid var(--color-border-divider)",
              backgroundColor: "var(--color-bg-surface)",
              color: "var(--color-text)",
              width: "100%",
            }}
          />
        </div>
        {copyNotice && <p className="app-empty-inline" style={{ marginTop: "var(--space-2)" }}>{copyNotice}</p>}
      </Modal>
    </div>
  );
}

export default UserListPage;
