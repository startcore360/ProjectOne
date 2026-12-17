import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import {
  Button,
  Notice,
  EmptyState,
  Kicker,
  Panel,
  StatusBadge as StateBadge,
  Badge,
  PageHeader,
  SkeletonTable,
  DataTable,
  SearchBox,
  SelectField,
  ErrorState,
} from "../../../design-system/components";
import { Icon } from "../../../components/ui/Icon";
import { useConfirm } from "../../../hooks";
import "../institutionAdmin.css";
import { useAppSelector } from "../../../store/hooks";
import { useTenantAccess } from "../../profile/hooks/useTenantAccess";
import { StepInHistoryPanel } from "../components/roles/StepInHistoryPanel";
import { RolePermissionsModal } from "../components/roles/RolePermissionsModal";
import { InstitutionIdFormatsModal } from "../components/institutions/InstitutionIdFormatsModal";
import { getApiErrorMessage } from "../../../services/apiHelper";
import { institutionService, type InstitutionItem } from "../api/institutionService";
import { roleAssignmentService, type RoleDefinitionItem } from "../api/roleAssignmentService";
import { leaveApproverService, type GoLiveCheckResponse } from "../api/leaveApproverService";
import {
  rolldownService,
  type RolldownMapEntry,
  type RolldownOverride,
} from "../api/rolldownService";
import {
  CreateInstitutionModal,
  BlockRequestModal,
  GovernanceDecisionModal,
  PrincipalLeaveApproverModal,
  ViceChancellorModal,
  CreateCustomRoleModal,
  RetireCustomRoleModal,
  RolldownOverrideModal,
} from "../components";

function formatCodeLabel(value: string): string {
  const known: Record<string, string> = {
    VICE_CHANCELLOR: "Vice Chancellor",
    GOVERNING_BODY_APPROVER: "Governing Body Approver",
    DATA_PROTECTION_CONTACT: "Data Protection Contact",
    DATA_PROTECTION_OFFICER: "Data Protection Officer",
    UNIVERSITY_WIDE: "University-wide",
  };
  return (
    known[value] ??
    value
      .replaceAll("_", " ")
      .toLowerCase()
      .replace(/\b\w/g, (letter) => letter.toUpperCase())
  );
}

function TenantContextNotice() {
  return (
    <ErrorState
      title="Institution context unavailable"
      message="This page requires a signed-in account linked to a tenant. No tenant-scoped request has been sent."
    />
  );
}

export function InstitutionsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);
  const roleName = useAppSelector((state) => state.auth.user?.roleName);
  const { can } = useTenantAccess();
  const [institutions, setInstitutions] = useState<InstitutionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<string>("All");
  const [modalOpen, setModalOpen] = useState(false);
  const [activatingId, setActivatingId] = useState<string | null>(null);
  const [blockModalItem, setBlockModalItem] = useState<InstitutionItem | null>(null);
  const [idFormatsModalItem, setIdFormatsModalItem] = useState<InstitutionItem | null>(null);
  const [decideModalItem, setDecideModalItem] = useState<InstitutionItem | null>(null);
  const [feedback, setFeedback] = useState<{
    tone: "success" | "danger" | "info";
    message: string;
  } | null>(null);

  const isNonAdminRole =
    roleCode === "SCHOOL_ADMIN" ||
    roleCode === "COLLEGE_ADMIN" ||
    roleCode === "STUDENT_COLLEGE" ||
    roleCode === "STUDENT_SCHOOL" ||
    roleCode === "PARENT_COLLEGE" ||
    roleCode === "PARENT_SCHOOL" ||
    roleCode === "CLASS_TEACHER" ||
    roleCode === "SUBJECT_TEACHER";
  const canManageInstitutions =
    can("INSTITUTION_CREATE_DRAFT") ||
    can("INSTITUTION_ACTIVATE") ||
    (!isNonAdminRole && (!roleCode || roleCode === "UNIVERSITY_ADMIN"));

  const canSetVcApprover =
    can("VC_LEAVE_APPROVER_SET") ||
    (!isNonAdminRole && (roleCode === "UNIVERSITY_ADMIN" || !roleCode));

  // Leave Approver state (Stories #45 & #46)
  const [goLiveCheck, setGoLiveCheck] = useState<GoLiveCheckResponse | null>(null);
  const [goLiveCheckError, setGoLiveCheckError] = useState("");
  const [approverModalItem, setApproverModalItem] = useState<InstitutionItem | null>(null);
  const [vcModalOpen, setVcModalOpen] = useState(false);
  const { confirm, dialog: confirmDialog } = useConfirm();

  const fetchInstitutions = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    setError(null);
    try {
      const data = await institutionService.listInstitutions(tenantId);
      setInstitutions(data.items);
      setGoLiveCheckError("");
      setGoLiveCheck(null);
      try {
        const check = await leaveApproverService.getGoLiveCheck(tenantId);
        setGoLiveCheck(check);
      } catch {
        setGoLiveCheckError(
          "Go-live readiness could not be verified. Institution activation remains subject to server-side checks.",
        );
      }
    } catch (err) {
      setError(getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    if (tenantId) void fetchInstitutions();
  }, [fetchInstitutions, tenantId]);

  const handleActivate = async (item: InstitutionItem) => {
    if (!tenantId) return;
    const ok = await confirm({
      title: `Activate ${item.institutionName}?`,
      message:
        "The institution goes live for staff and students. Make sure its leave approver and ID formats are set first.",
      confirmLabel: "Activate institution",
      confirmTone: "primary",
    });
    if (!ok) return;
    setActivatingId(item.institutionId);
    setFeedback(null);
    try {
      const updated = await institutionService.activateInstitution(tenantId, item.institutionId);
      setInstitutions((prev) =>
        prev.map((inst) => (inst.institutionId === updated.institutionId ? updated : inst)),
      );
      setFeedback({
        tone: "success",
        message: `Institution '${updated.institutionName}' activated successfully!`,
      });
    } catch (err: unknown) {
      const e = err as {
        response?: { data?: { errorCode?: string; error?: string; message?: string } };
      };
      const errorCode = e?.response?.data?.errorCode;
      const errorMsg =
        e?.response?.data?.error || e?.response?.data?.message || getApiErrorMessage(err);
      if (
        errorCode === "GO_LIVE_BLOCKED" ||
        errorMsg.includes("GO_LIVE_BLOCKED") ||
        errorMsg.includes("[C7]")
      ) {
        setFeedback({
          tone: "danger",
          message: `Activation blocked: a Principal's leave approver is not configured for '${item.institutionName}'. Configure the leave approver before going live.`,
        });
      } else {
        setFeedback({
          tone: "danger",
          message: `Failed to activate institution: ${errorMsg}`,
        });
      }
    } finally {
      setActivatingId(null);
    }
  };

  const filtered = useMemo(() => {
    return institutions.filter((item) => {
      const matchesQuery =
        !query ||
        item.institutionName.toLowerCase().includes(query.toLowerCase()) ||
        item.institutionCode.toLowerCase().includes(query.toLowerCase()) ||
        (item.city && item.city.toLowerCase().includes(query.toLowerCase()));
      const matchesStatus = statusFilter === "All" || item.status === statusFilter;
      return matchesQuery && matchesStatus;
    });
  }, [institutions, query, statusFilter]);

  if (!tenantId) return <TenantContextNotice />;

  // A school or college that stands alone is not part of a university, so it never sees university wording.
  const standaloneAdmin = roleCode === "SCHOOL_ADMIN" || roleCode === "COLLEGE_ADMIN";
  return (
    <div className="app-page">
      <PageHeader
        title={standaloneAdmin ? "Your institution" : "Institutions"}
        description={
          standaloneAdmin
            ? "Your school or college. Open it to see its details and set the Principal's leave approver."
            : "Register colleges and schools within this tenant. New institutions begin as drafts and require executive approval before going live."
        }
        actions={
          canManageInstitutions ? (
            <div className="ia-row">
              <Link className="app-link" to="/admin/setup/hierarchy">
                View hierarchy
              </Link>
              {canSetVcApprover && (
                <Button
                  variant="secondary"
                  onClick={() => setVcModalOpen(true)}
                  title="Configure the Vice-Chancellor leave approver"
                >
                  Set VC approver
                </Button>
              )}
              <Button onClick={() => setModalOpen(true)}>
                <span aria-hidden="true">+ </span>Register institution (Draft)
              </Button>
            </div>
          ) : (
            <>
              <Link className="app-link" to="/admin/setup/hierarchy">
                View hierarchy
              </Link>
              <Badge tone="neutral">Read-only view</Badge>
            </>
          )
        }
      />

      {/* UX-20: the go-live readiness check resolves a moment after the page first paints, and its
          warning banner used to drop in above the table and shove everything down (layout shift).
          loading stays true until that check finishes, so gating every load-time banner on !loading
          makes them all appear together with the content in one pass instead of jumping. */}
      {!loading && !canManageInstitutions && (
        <Notice tone="info">
          {standaloneAdmin ? (
            <>
              Your institution is listed below
              {can("PRINCIPAL_LEAVE_APPROVER_SET")
                ? ". Use the Approver button to choose who approves the Principal's leave"
                : ""}
              .
            </>
          ) : (
            <>
              <strong>Read-only institution register:</strong> Registering and activating
              institutions is limited to University Administrators. As a{" "}
              {roleName || "College or School Administrator"}, your institutions are listed below
              {can("PRINCIPAL_LEAVE_APPROVER_SET")
                ? ", and you can set the Principal's leave approver with the Approver button"
                : ""}
              .
            </>
          )}
        </Notice>
      )}

      {!loading && goLiveCheckError && (
        <Notice tone="danger">
          {goLiveCheckError}{" "}
          <Button variant="secondary" size="sm" onClick={() => void fetchInstitutions()}>
            Retry readiness check
          </Button>
        </Notice>
      )}

      {!loading && goLiveCheck && !goLiveCheck.ready && (
        <Notice tone="warning" title="Go-live readiness warning.">
          These leave approver settings must be set before institutions can go live:
          <ul>
            {goLiveCheck.blockers.map((b, idx) => (
              <li key={idx}>
                {b.blocker === "VC_LEAVE_APPROVER_MISSING"
                  ? "Vice-Chancellor leave approver has not been configured for this university."
                  : `Principal leave approver has not been configured for ${institutions.find((item) => item.institutionId === b.institutionId)?.institutionName ?? "one institution"}.`}
              </li>
            ))}
          </ul>
        </Notice>
      )}

      {feedback && (
        <Notice tone={feedback.tone} onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      {error && (
        <ErrorState
          title="Unable to load institutions"
          message={error}
          action={
            <Button variant="secondary" onClick={() => void fetchInstitutions()}>
              Retry
            </Button>
          }
        />
      )}

      <Panel
        title={standaloneAdmin ? "Institution" : "Institution register"}
        description={
          standaloneAdmin
            ? "Your institution and its details."
            : "All institutions in your university. The number you can add depends on your plan."
        }
      >
        <div className="app-filter-bar">
          <SearchBox
            label="Search"
            value={query}
            onChange={setQuery}
            placeholder="Search code, name or city"
          />
          <SelectField
            id="institution-status-filter"
            label="Status"
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            options={[
              { value: "All", label: "All statuses" },
              { value: "DRAFT", label: "Draft" },
              { value: "ACTIVE", label: "Active" },
              { value: "BLOCKED", label: "Blocked" },
              { value: "ARCHIVED", label: "Archived" },
            ]}
          />
        </div>

        {error ? null : !loading && filtered.length === 0 ? (
          <EmptyState
            icon="shield"
            title={
              query || statusFilter !== "All"
                ? "No institutions match the filter criteria."
                : "No institutions registered yet in this tenant."
            }
            description={
              query || statusFilter !== "All"
                ? "Clear the search or pick another status."
                : canManageInstitutions
                  ? "Choose “Register institution (draft)” to add your first college or school."
                  : undefined
            }
            action={
              query || statusFilter !== "All" ? (
                <Button
                  variant="secondary"
                  onClick={() => {
                    setQuery("");
                    setStatusFilter("All");
                  }}
                >
                  Clear filters
                </Button>
              ) : undefined
            }
          />
        ) : (
          <DataTable
            headers={["Code", "Institution", "Kind", "City / State", "Status", "Action"]}
            ariaLabel="Institutions"
            loading={loading && institutions.length === 0}
            loadingLabel="Loading institutions"
          >
            {filtered.map((institution) => (
              <tr key={institution.institutionId || institution.institutionCode}>
                <td>
                  <code>{institution.institutionCode}</code>
                </td>
                <td>
                  <strong>
                    <Link to={`/admin/institutions/${institution.institutionId}`}>
                      {institution.institutionName}
                    </Link>
                  </strong>
                  {institution.externalUniversityMode && (
                    <span className="app-cell-sub ia-muted">External university mode</span>
                  )}
                </td>
                <td>{institution.institutionType === "COLLEGE" ? "College" : "School"}</td>
                <td>
                  {institution.city ? `${institution.city}, ${institution.stateName || ""}` : "—"}
                </td>
                <td>
                  <StateBadge status={institution.status} />
                </td>
                <td>
                  {!canManageInstitutions ? (
                    <div className="ia-row">
                      {can("PRINCIPAL_LEAVE_APPROVER_SET") ? (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => setApproverModalItem(institution)}
                          title="Configure Principal's leave approver"
                        >
                          Approver
                        </Button>
                      ) : (
                        <span className="ia-muted">No actions</span>
                      )}
                    </div>
                  ) : (
                    <div className="ia-row">
                      {institution.status === "DRAFT" && (
                        <Button
                          size="sm"
                          onClick={() => void handleActivate(institution)}
                          busy={activatingId === institution.institutionId}
                          disabled={activatingId === institution.institutionId}
                          title="Vice Chancellor approval required to activate"
                        >
                          Activate
                        </Button>
                      )}
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => setIdFormatsModalItem(institution)}
                        title="Configure institution student and staff ID formats"
                      >
                        ID formats
                      </Button>
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => setApproverModalItem(institution)}
                        title="Configure Principal's leave approver"
                      >
                        Approver
                      </Button>
                      {institution.status === "ACTIVE" && (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => setBlockModalItem(institution)}
                          title="Ask to block this institution's access"
                        >
                          Block
                        </Button>
                      )}
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => setDecideModalItem(institution)}
                        title="Executive review of institution block"
                      >
                        Review block decision
                      </Button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>

      <InstitutionIdFormatsModal
        tenantId={tenantId}
        institution={idFormatsModalItem}
        onClose={() => setIdFormatsModalItem(null)}
        onSaved={() =>
          setFeedback({
            tone: "success",
            message:
              "Institution ID formats saved. Student formats lock after the first generated student code; staff formats lock after the first generated staff code.",
          })
        }
      />

      {/* Creation Modal */}
      <CreateInstitutionModal
        tenantId={tenantId}
        isOpen={modalOpen}
        onClose={() => setModalOpen(false)}
        onCreated={(newInst) => {
          setInstitutions((prev) => [newInst, ...prev]);
          setFeedback({
            tone: "success",
            message: `Draft institution '${newInst.institutionName}' (${newInst.institutionCode}) created successfully [WF-16]!`,
          });
        }}
      />

      {/* Block Request Modal */}
      <BlockRequestModal
        tenantId={tenantId}
        institution={blockModalItem}
        onClose={() => setBlockModalItem(null)}
        onSubmitted={(message) => {
          setFeedback({
            tone: "info",
            message,
          });
          void fetchInstitutions();
        }}
      />

      {/* Block Decision Modal (Story #28: INSTITUTION_BLOCK_APPROVE) */}
      <GovernanceDecisionModal
        tenantId={tenantId}
        institution={decideModalItem}
        onClose={() => setDecideModalItem(null)}
        onDecided={(message) => {
          setFeedback({
            tone: "success",
            message,
          });
          void fetchInstitutions();
        }}
      />

      {/* Principal Leave Approver Modal (Story #45: PRINCIPAL_LEAVE_APPROVER_SET) */}
      <PrincipalLeaveApproverModal
        tenantId={tenantId}
        institution={approverModalItem}
        onClose={() => setApproverModalItem(null)}
        onSaved={(message) => {
          setFeedback({
            tone: "success",
            message,
          });
          void fetchInstitutions();
        }}
      />

      {/* VC Leave Approver Modal (Story #46: VC_LEAVE_APPROVER_SET) */}
      <ViceChancellorModal
        tenantId={tenantId}
        isOpen={vcModalOpen}
        onClose={() => setVcModalOpen(false)}
        onSaved={(message) => {
          setFeedback({
            tone: "success",
            message,
          });
          void fetchInstitutions();
        }}
      />
      {confirmDialog}
    </div>
  );
}

export function InstitutionUsersPage() {
  return (
    <div className="app-page">
      <PageHeader
        title="Users & roles"
        description="Create user profiles, assign roles and link guardians to students. Creating a profile and assigning a role are two separate steps."
      />
      <ErrorState
        title="Not yet available"
        message="University-scope user management is not connected in this version. Use the tenant-wide Users & Roles screen to manage user accounts."
      />
    </div>
  );
}

const ROLE_LEVEL_LABEL: Record<string, string> = {
  TENANT: "All institutions",
  UNIVERSITY: "University",
  COLLEGE: "College",
  SCHOOL: "School",
  DEPARTMENT: "Department",
  GOVERNANCE: "Governance",
  EXTERNAL: "External",
};

const ROLE_STATUS_LABEL: Record<string, string> = {
  ACTIVE: "Active",
  DRAFT: "Draft",
  INACTIVE: "Inactive",
  RETIRED: "Retired",
  ARCHIVED: "Archived",
};

export function RolesPermissionsPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId ?? "");
  const roleCode = useAppSelector((state) => state.auth.user?.roleCode);
  const { can } = useTenantAccess();
  const canManageCustomRole =
    can("ROLE_CUSTOM_MANAGE") || !roleCode || roleCode === "UNIVERSITY_ADMIN";
  const [query, setQuery] = useState("");
  const [levelFilter, setLevelFilter] = useState("");
  const [schoolOnly, setSchoolOnly] = useState(false);
  const [roles, setRoles] = useState<RoleDefinitionItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );

  // Custom role creation state (Story #16: ROLE_CUSTOM_MANAGE)
  const [createModalOpen, setCreateModalOpen] = useState(false);

  // Custom role retirement state (Story #16: ROLE_CUSTOM_MANAGE)
  const [retireModalItem, setRetireModalItem] = useState<RoleDefinitionItem | null>(null);
  const [permissionRole, setPermissionRole] = useState<RoleDefinitionItem | null>(null);
  const [copiedActions, setCopiedActions] = useState<string[] | undefined>(undefined);

  const fetchRoles = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    setLoadError("");
    try {
      const [data, hierarchy] = await Promise.all([
        roleAssignmentService.listRoles(tenantId),
        // A failed lookup only means no level filter; the list still loads.
        institutionService.getHierarchy(tenantId).catch(() => null),
      ]);
      const list = Array.isArray(data) ? data : [];
      setSchoolOnly(hierarchy?.tenantType === "STANDALONE_SCHOOL");
      // A standalone school does not use university or college roles, so they are not shown.
      const hiddenLevels =
        hierarchy?.tenantType === "STANDALONE_SCHOOL" ? ["UNIVERSITY", "COLLEGE"] : [];
      setRoles(list.filter((r) => !hiddenLevels.includes(r.roleLevel as string)));
    } catch (err) {
      setRoles([]);
      setLoadError(getApiErrorMessage(err));
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    if (tenantId) void fetchRoles();
  }, [fetchRoles, tenantId]);

  const displayRows = useMemo(
    () =>
      roles.map((r) => ({
        id: r.roleDefinitionId ?? r.roleCode,
        raw: r,
        name: r.roleName,
        code: r.roleCode,
        level: r.roleLevel,
        type: r.roleOrigin === "STANDARD" ? "Standard" : "Custom",
        sensitive: r.sensitiveRole,
        status: r.status || "ACTIVE",
      })),
    [roles],
  );

  const filtered = useMemo(
    () =>
      displayRows.filter(
        (role) =>
          (role.name + role.level + (role.code || ""))
            .toLowerCase()
            .includes(query.toLowerCase()) &&
          (!levelFilter || role.level === levelFilter),
      ),
    [displayRows, query, levelFilter],
  );
  const levels = Array.from(new Set(displayRows.map((role) => role.level))).sort();

  if (!tenantId) return <TenantContextNotice />;

  return (
    <div className="app-page">
      <PageHeader
        title="Roles & permissions"
        description="Standard roles are ready to use. You can change what a standard role may do (except your own role), or add your own roles."
        actions={
          canManageCustomRole ? (
            <Button
              onClick={() => {
                setCopiedActions(undefined);
                setCreateModalOpen(true);
              }}
            >
              Create role
            </Button>
          ) : null
        }
      />

      {feedback && (
        <Notice tone={feedback.tone} onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}
      {loadError && !loading && (
        <ErrorState
          title="Roles could not load"
          message={loadError}
          action={
            <Button variant="secondary" onClick={() => void fetchRoles()}>
              Retry
            </Button>
          }
        />
      )}

      <section className="app-panel" aria-label="Find roles">
        <div className="app-filter-bar">
          <SearchBox
            label="Search"
            value={query}
            onChange={setQuery}
            placeholder="Search role or level"
          />
          <SelectField
            id="role-level-filter"
            label="Level"
            value={levelFilter}
            onChange={(e) => setLevelFilter(e.target.value)}
          >
            <option value="">All levels</option>
            {levels.map((level) => (
              <option key={level} value={level}>
                {ROLE_LEVEL_LABEL[level] ?? level}
              </option>
            ))}
          </SelectField>
        </div>
      </section>

      <Panel title="Roles" description="Who can be given each role is shown in the last column.">
        {loading && (
          <>
            <p className="sr-only" role="status">
              Loading roles…
            </p>
            <SkeletonTable rows={5} columns={5} />
          </>
        )}
        {!loading && !loadError && roles.length === 0 && (
          <EmptyState
            title="No roles yet"
            description="Roles for your school appear here. Contact EDU 360 support if none are listed."
          />
        )}
        {!loading && !loadError && roles.length > 0 && (
          <DataTable
            headers={["Role", "Level", "Type", "Status", "Who can assign it", "Actions"]}
            empty={!filtered.length}
            emptyMessage="No roles match your search."
          >
            {filtered.map((role) => (
              <tr key={role.code || role.name}>
                <td>
                  <strong>{role.name}</strong>
                </td>
                <td>{ROLE_LEVEL_LABEL[role.level] ?? role.level}</td>
                <td>{role.type}</td>
                <td>
                  <Badge tone={role.status === "ACTIVE" ? "success" : "neutral"}>
                    {ROLE_STATUS_LABEL[role.status] ?? role.status}
                  </Badge>
                </td>
                <td>{role.sensitive ? "Admin only" : "Admin or IT support"}</td>
                <td>
                  <div className="app-inline-actions">
                    {role.raw &&
                    (role.raw.roleDefinitionId ||
                      (canManageCustomRole && role.raw.roleOrigin === "STANDARD")) ? (
                      <Button
                        variant="secondary"
                        size="sm"
                        onClick={() => setPermissionRole(role.raw)}
                      >
                        Permissions
                      </Button>
                    ) : (
                      "—"
                    )}
                    {role.type === "Custom" && role.status === "ACTIVE" && role.raw && (
                      <Button
                        variant="tertiary"
                        size="sm"
                        onClick={() => setRetireModalItem(role.raw!)}
                      >
                        Retire
                      </Button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>

      <StepInHistoryPanel tenantId={tenantId} />

      {/* Create Custom Role Modal (Story #16: ROLE_CUSTOM_MANAGE) */}
      <CreateCustomRoleModal
        tenantId={tenantId}
        schoolOnly={schoolOnly}
        initialActions={copiedActions}
        templates={roles.filter((r) => r.roleOrigin === "STANDARD" && r.roleDefinitionId)}
        isOpen={createModalOpen}
        onClose={() => setCreateModalOpen(false)}
        onCreated={(newRole, inputCode) => {
          setRoles((prev) => [newRole, ...prev]);
          setFeedback({
            tone: "success",
            message: `Role "${newRole.roleName || inputCode}" created.`,
          });
          fetchRoles();
        }}
      />
      <RolePermissionsModal
        tenantId={tenantId}
        role={permissionRole}
        canManage={canManageCustomRole}
        onClose={() => setPermissionRole(null)}
        onSaved={(roleName) => {
          setPermissionRole(null);
          setFeedback({ tone: "success", message: `Permissions saved for "${roleName}".` });
          void fetchRoles();
        }}
        onCopy={(actions) => {
          setPermissionRole(null);
          setCopiedActions(actions);
          setCreateModalOpen(true);
        }}
      />

      {/* Retire Custom Role Modal (Story #16: ROLE_CUSTOM_MANAGE) */}
      <RetireCustomRoleModal
        tenantId={tenantId}
        role={retireModalItem}
        onClose={() => setRetireModalItem(null)}
        onRetired={(retired) => {
          setRoles((prev) =>
            prev.map((r) => (r.roleDefinitionId === retired.roleDefinitionId ? retired : r)),
          );
          setFeedback({
            tone: "success",
            message: `Custom role ${retired.roleName} retired. Existing assignments are retained for historical reference.`,
          });
          fetchRoles();
        }}
      />
    </div>
  );
}

export function MissingRolesPage() {
  const tenantId = useAppSelector((state) => state.auth.user?.tenantId) ?? "";
  const { can: canTenantAction } = useTenantAccess();
  const canSetOverride = canTenantAction("ROLLDOWN_OVERRIDE_SET");

  const [entries, setEntries] = useState<RolldownMapEntry[]>([]);
  const [overrides, setOverrides] = useState<RolldownOverride[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [feedback, setFeedback] = useState<{ tone: "success" | "danger"; message: string } | null>(
    null,
  );
  const [modalOpen, setModalOpen] = useState(false);
  const [overrideTarget, setOverrideTarget] = useState<{
    missingRoleCode: string;
    permissionKind: string;
  } | null>(null);
  const { confirm, dialog: confirmDialog } = useConfirm();

  const fetchRolldown = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    setLoadError("");
    try {
      const [mapData, overrideData, hierarchy] = await Promise.all([
        rolldownService.getRolldownMap(tenantId),
        rolldownService.getOverrides(tenantId),
        // A failed lookup only means no filter; the full list still shows.
        institutionService.getHierarchy(tenantId).catch(() => null),
      ]);
      const all = Array.isArray(mapData) ? mapData : [];
      // A standalone school sees only its own rules, not university or college ones (QA-014).
      const tenantType = hierarchy?.tenantType ?? "";
      const own = all.filter((entry) => entry.context === tenantType);
      setEntries(own.length > 0 ? own : all);
      setOverrides(Array.isArray(overrideData) ? overrideData : []);
    } catch {
      setLoadError(
        "We could not load the role coverage rules. Check your connection and try again.",
      );
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  useEffect(() => {
    if (tenantId) void fetchRolldown();
  }, [fetchRolldown, tenantId]);

  const handleRevokeOverride = async (overrideId: string) => {
    if (!tenantId) return;
    const ok = await confirm({
      title: "Remove this override?",
      message: "The default role coverage order applies again straight away.",
      confirmLabel: "Remove override",
    });
    if (!ok) return;
    try {
      await rolldownService.revokeOverride(tenantId, overrideId);
      await fetchRolldown();
      setFeedback({
        tone: "success",
        message: "Override removed. The default role coverage order is now active.",
      });
    } catch {
      setFeedback({
        tone: "danger",
        message: "The override could not be removed. Please try again.",
      });
    }
  };

  if (!tenantId) return <TenantContextNotice />;

  return (
    <div className="app-page">
      <PageHeader
        title="Role coverage"
        description="See who takes over a role’s duties when nobody currently holds that role in an institution."
        actions={
          canSetOverride ? (
            <Button onClick={() => setModalOpen(true)}>Set role coverage override</Button>
          ) : null
        }
      />

      {feedback && (
        <Notice tone={feedback.tone} onDismiss={() => setFeedback(null)}>
          {feedback.message}
        </Notice>
      )}

      <div className="app-callout">
        <span aria-hidden="true">
          <Icon name="info" size={15} />
        </span>
        <div>
          <strong>How role coverage works</strong>
          <p>
            Approval work moves to the leader at the next level down. Other operational work moves
            to that level's administrator. Approval rights cannot be withheld. Authorized
            administrators can change eligible operational assignments with a documented reason.
          </p>
        </div>
      </div>

      {loadError && (
        <ErrorState
          title="Role coverage could not load"
          message={loadError}
          action={
            <Button variant="secondary" onClick={() => void fetchRolldown()}>
              Retry
            </Button>
          }
        />
      )}

      <Panel
        title="Role coverage by institution level"
        description="Default stand-in roles used when a role has no active holder."
      >
        {loading && (
          <>
            <p className="app-empty-note sr-only" role="status">
              Loading role coverage rules…
            </p>
            <SkeletonTable rows={5} columns={6} />
          </>
        )}
        {!loading && !loadError && entries.length === 0 && (
          <EmptyState
            icon="shield"
            title="No default role coverage rules returned"
            description="No role rules were found for this institution. Please contact the platform support team to set them up."
          />
        )}
        {!loading && !loadError && entries.length > 0 && (
          <DataTable
            headers={["Missing role", "Where", "Kind of work", "Who covers", "Now", "Action"]}
          >
            {entries.map((entry, index) => {
              const override = overrides.find(
                (item) =>
                  item.missingRoleCode === entry.missingRoleCode &&
                  item.permissionKind === entry.permissionKind,
              );
              return (
                <tr key={`${entry.missingRoleCode}-${entry.permissionKind}-${index}`}>
                  <td>
                    <strong>{formatCodeLabel(entry.missingRoleCode)}</strong>
                  </td>
                  <td>{formatCodeLabel(entry.context)}</td>
                  <td>
                    <Badge tone={entry.permissionKind === "APPROVE" ? "warning" : "neutral"}>
                      {entry.permissionKind === "APPROVE"
                        ? "Approval"
                        : formatCodeLabel(entry.permissionKind)}
                    </Badge>
                  </td>
                  <td>
                    {formatCodeLabel(entry.standInRoleCode)}{" "}
                    <span className="app-cell-sub">Choice {entry.preference}</span>
                  </td>
                  <td>
                    {entry.hasOverride ? (
                      <Badge tone="warning">
                        {entry.overrideMode === "WITHHOLD"
                          ? "Work paused"
                          : `Given to ${formatCodeLabel(entry.overrideTargetRoleCode ?? "")}`}
                      </Badge>
                    ) : (
                      <Badge tone="success">Default order</Badge>
                    )}
                  </td>
                  <td>
                    {canSetOverride ? (
                      entry.hasOverride ? (
                        <Button
                          variant="secondary"
                          size="sm"
                          disabled={!override}
                          onClick={() =>
                            override && void handleRevokeOverride(override.roleRolldownOverrideId)
                          }
                        >
                          Remove override
                        </Button>
                      ) : (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => {
                            setOverrideTarget({
                              missingRoleCode: entry.missingRoleCode,
                              permissionKind: entry.permissionKind,
                            });
                            setModalOpen(true);
                          }}
                        >
                          Set override
                        </Button>
                      )
                    ) : (
                      "View only"
                    )}
                  </td>
                </tr>
              );
            })}
          </DataTable>
        )}
      </Panel>

      <RolldownOverrideModal
        tenantId={tenantId}
        isOpen={modalOpen}
        initialMissingRoleCode={overrideTarget?.missingRoleCode}
        initialPermissionKind={overrideTarget?.permissionKind}
        onClose={() => {
          setModalOpen(false);
          setOverrideTarget(null);
        }}
        onCreated={async (override) => {
          setModalOpen(false);
          setOverrideTarget(null);
          await fetchRolldown();
          setFeedback({
            tone: "success",
            message: `Role coverage override saved for ${formatCodeLabel(override.missingRoleCode)}.`,
          });
        }}
      />

      <Panel
        title="Default role coverage rules"
        description="Policy summary. Live role-holder assignments are not included in this view."
      >
        <div className="app-roll-grid">
          <article>
            <Kicker>APPROVALS</Kicker>
            <h3>Next-level leader</h3>
            <p>
              Approval work moves to the head of the next level down. Approval rights cannot be
              withheld.
            </p>
          </article>
          <article>
            <Kicker>OTHER WORK</Kicker>
            <h3>Next-level administrator</h3>
            <p>
              Other work moves to the next level's administrator. Where permitted, it may be
              withheld until the role is filled.
            </p>
          </article>
        </div>
      </Panel>
      <Panel title="Rules that cannot be overridden">
        <ul className="app-rule-list">
          <li>Nobody approves their own request.</li>
          <li>A preparer never approves their own work.</li>
          <li>
            Students, parents, applicants and platform staff never act for an institution role.
          </li>
          <li>
            Every action taken through role coverage must show “Acting for…” and be recorded in the
            audit log.
          </li>
        </ul>
      </Panel>
      {confirmDialog}
    </div>
  );
}
