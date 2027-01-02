import { useEffect, useState, type FormEvent } from "react";
import axios from "axios";
import { Form, PageHeader, ErrorState,
  Button,
  CheckboxField,
  DataTable,
  DateTimeField,
  MetricCard,
  Modal,
  Notice,
  Panel,
  SearchBox,
  SelectField,
  StatusBadge,
  TextAreaField,
  TextField,
} from "../../../../design-system/components";
import { getApiErrorMessage } from "../../../../services/apiHelper";
import {
  platformOpsService,
  type ReleaseItem,
  type CreateReleasePayload,
} from "../../api/platformOpsService";
import { usePlatformAccess } from "../../platformAccess";
import { useConfirm } from "../../../../hooks/useConfirm";
import { formatDay, formatDateTime } from "../../../../utils/dateUtils";

const EMPTY_DRAFT: CreateReleasePayload = {
  versionLabel: "",
  releaseNotes: "",
  isHotfix: false,
  schemaVersion: "",
};

const STATUS_LABELS: Record<ReleaseItem["status"], string> = {
  UPLOADED: "Uploaded",
  STAGING_TESTED: "Staging tested",
  DEPLOYED: "Deployed",
  ROLLED_BACK: "Rolled back",
};

type FieldErrors = Partial<Record<"versionLabel" | "schemaVersion" | "releaseNotes", string>>;

// Spaces-only counts as empty: the browser's "required" check lets "   " through.
function requiredErrors(values: { versionLabel?: string; schemaVersion: string; releaseNotes: string }): FieldErrors {
  const errors: FieldErrors = {};
  if (values.versionLabel !== undefined && !values.versionLabel.trim()) errors.versionLabel = "Enter a version label.";
  if (!values.schemaVersion.trim()) errors.schemaVersion = "Enter the database update name.";
  if (!values.releaseNotes.trim()) errors.releaseNotes = "Enter the release notes.";
  return errors;
}

// The release API answers rule failures with short codes; turn them into plain sentences.
function releaseErrorMessage(err: unknown, fallback: string): string {
  if (axios.isAxiosError<{ message?: string; error?: string; code?: string }>(err)) {
    const data = err.response?.data;
    const text = `${data?.code ?? ""} ${data?.message ?? ""} ${data?.error ?? ""}`;
    if (text.includes("DEPLOYMENT_REQUIRES_DUE_SCHEDULE_OR_PRODUCT_OWNER_REASON")) {
      return "This release can't be deployed yet. Plan a deployment time, or ask the Product Owner to deploy it now with a reason.";
    }
    if (text.includes("NOT_STAGING_TESTED")) return "Only a release that has passed staging can be deployed or scheduled.";
    if (text.includes("SCHEDULE_TIME_MUST_BE_FUTURE")) return "Choose a deployment time in the future.";
    if (err.response?.status === 409) return fallback;
  }
  return getApiErrorMessage(err) || fallback;
}

function isScheduleDue(release: ReleaseItem): boolean {
  return !!release.scheduledAt && new Date(release.scheduledAt).getTime() <= Date.now();
}

type DeployMode = "schedule" | "now";

export function ReleasesView() {
  const { can, role } = usePlatformAccess();
  const canManageRelease = can("RELEASE_MANAGE");
  const isProductOwner = role === "PRODUCT_OWNER";
  const { confirm, dialog: confirmDialog } = useConfirm();

  const [releases, setReleases] = useState<ReleaseItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [query, setQuery] = useState("");
  const [message, setMessage] = useState("");
  const [loadError, setLoadError] = useState("");
  const [actionError, setActionError] = useState("");

  // Create Release Modal
  const [showCreate, setShowCreate] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState("");
  const [createDraft, setCreateDraft] = useState<CreateReleasePayload>(EMPTY_DRAFT);
  const [createFieldErrors, setCreateFieldErrors] = useState<FieldErrors>({});

  // Edit Release Modal
  const [editingRelease, setEditingRelease] = useState<ReleaseItem | null>(null);
  const [editNotes, setEditNotes] = useState("");
  const [editHotfix, setEditHotfix] = useState(false);
  const [editSchema, setEditSchema] = useState("");
  const [savingEdit, setSavingEdit] = useState(false);
  const [editError, setEditError] = useState("");
  const [editFieldErrors, setEditFieldErrors] = useState<FieldErrors>({});

  // Deploy Modal
  const [deploying, setDeploying] = useState<ReleaseItem | null>(null);
  const [deployMode, setDeployMode] = useState<DeployMode>("schedule");
  const [deployAt, setDeployAt] = useState("");
  const [deployReason, setDeployReason] = useState("");
  const [deployFieldError, setDeployFieldError] = useState("");
  const [deployError, setDeployError] = useState("");
  const [deployBusy, setDeployBusy] = useState(false);

  const loadReleases = async () => {
    setLoading(true);
    setLoadError("");
    try {
      const data = await platformOpsService.listReleases();
      setReleases(data);
    } catch (err: unknown) {
      setLoadError(getApiErrorMessage(err) || "Releases could not be loaded.");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadReleases();
  }, []);

  const closeCreate = () => {
    setShowCreate(false);
    setCreateDraft(EMPTY_DRAFT);
    setCreateFieldErrors({});
    setCreateError("");
  };

  const handleCreate = async (e: FormEvent) => {
    e.preventDefault();
    const errors = requiredErrors(createDraft);
    setCreateFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;
    setCreating(true);
    setCreateError("");
    const payload: CreateReleasePayload = {
      ...createDraft,
      versionLabel: createDraft.versionLabel.trim(),
      schemaVersion: createDraft.schemaVersion.trim(),
      releaseNotes: createDraft.releaseNotes.trim(),
    };
    try {
      await platformOpsService.createRelease(payload);
      setMessage(`Release ${payload.versionLabel} created.`);
      closeCreate();
      void loadReleases();
    } catch (err: unknown) {
      setCreateError(releaseErrorMessage(err, "The release could not be created. Please try again."));
    } finally {
      setCreating(false);
    }
  };

  const handleTransition = async (releaseId: string, versionLabel: string, targetStatus: ReleaseItem["status"]) => {
    const rollback = targetStatus === "ROLLED_BACK";
    if (!(await confirm({
      title: rollback ? `Roll back release ${versionLabel}?` : `Mark ${versionLabel} as passed in staging?`,
      message: rollback
        ? "This records the live release as rolled back."
        : "Do this only after it has been tested in staging. It can then be deployed.",
      confirmLabel: rollback ? "Roll back release" : "Mark as passed",
      confirmTone: rollback ? "danger" : "primary",
    }))) return;
    setActionError("");
    try {
      await platformOpsService.transitionRelease(releaseId, targetStatus);
      setMessage(`Release ${versionLabel} is now ${STATUS_LABELS[targetStatus].toLowerCase()}.`);
      void loadReleases();
    } catch (err: unknown) {
      setActionError(releaseErrorMessage(err, "The release status could not be changed. Refresh and try again."));
    }
  };

  const openDeploy = (r: ReleaseItem) => {
    setDeploying(r);
    setDeployMode(isScheduleDue(r) || isProductOwner ? "now" : "schedule");
    setDeployAt("");
    setDeployReason("");
    setDeployFieldError("");
    setDeployError("");
  };

  const closeDeploy = () => {
    setDeploying(null);
    setDeployError("");
    setDeployFieldError("");
  };

  const handleDeploy = async (e: FormEvent) => {
    e.preventDefault();
    if (!deploying) return;
    const due = isScheduleDue(deploying);
    setDeployError("");

    if (deployMode === "schedule") {
      if (!deployAt) {
        setDeployFieldError("Choose the date and time to deploy.");
        return;
      }
      const at = new Date(deployAt);
      if (Number.isNaN(at.getTime()) || at.getTime() <= Date.now()) {
        setDeployFieldError("Choose a date and time in the future.");
        return;
      }
      setDeployBusy(true);
      try {
        await platformOpsService.scheduleRelease(deploying.releaseId, at.toISOString());
        setMessage(`Release ${deploying.versionLabel} is planned for ${formatDateTime(at.toISOString())}.`);
        closeDeploy();
        void loadReleases();
      } catch (err: unknown) {
        setDeployError(releaseErrorMessage(err, "The deployment could not be scheduled. Please try again."));
      } finally {
        setDeployBusy(false);
      }
      return;
    }

    const reason = deployReason.trim();
    if (!due && !reason) {
      setDeployFieldError("Enter why this release must be deployed now.");
      return;
    }
    setDeployBusy(true);
    try {
      await platformOpsService.transitionRelease(deploying.releaseId, "DEPLOYED", due ? undefined : reason);
      setMessage(`Release ${deploying.versionLabel} deployed.`);
      closeDeploy();
      void loadReleases();
    } catch (err: unknown) {
      setDeployError(releaseErrorMessage(err, "The release could not be deployed. Please try again."));
    } finally {
      setDeployBusy(false);
    }
  };

  const openEdit = (r: ReleaseItem) => {
    setEditingRelease(r);
    setEditNotes(r.releaseNotes);
    setEditHotfix(r.isHotfix);
    setEditSchema(r.schemaVersion);
    setEditError("");
    setEditFieldErrors({});
  };

  const closeEdit = () => {
    setEditingRelease(null);
    setEditFieldErrors({});
    setEditError("");
  };

  const handleSaveEdit = async (e: FormEvent) => {
    e.preventDefault();
    if (!editingRelease) return;
    const errors = requiredErrors({ schemaVersion: editSchema, releaseNotes: editNotes });
    setEditFieldErrors(errors);
    if (Object.keys(errors).length > 0) return;
    setSavingEdit(true);
    setEditError("");
    try {
      await platformOpsService.updateRelease(editingRelease.releaseId, {
        releaseNotes: editNotes.trim(),
        isHotfix: editHotfix,
        schemaVersion: editSchema.trim(),
      });
      setMessage(`Release ${editingRelease.versionLabel} updated.`);
      closeEdit();
      void loadReleases();
    } catch (err: unknown) {
      setEditError(releaseErrorMessage(err, "The release could not be updated. Refresh and try again."));
    } finally {
      setSavingEdit(false);
    }
  };

  const needle = query.trim().toLowerCase();
  const filteredReleases = needle
    ? releases.filter((r) =>
        r.versionLabel.toLowerCase().includes(needle) ||
        r.schemaVersion.toLowerCase().includes(needle) ||
        r.releaseNotes.toLowerCase().includes(needle)
      )
    : releases;

  const deployed = releases.find((r) => r.status === "DEPLOYED");
  const hotfixCount = releases.filter((r) => r.isHotfix).length;
  const stagingCount = releases.filter((r) => r.status === "STAGING_TESTED").length;

  const deployDue = deploying ? isScheduleDue(deploying) : false;
  const deployOptions = [
    { value: "schedule", label: "Plan a deployment time" },
    ...(deployDue || isProductOwner
      ? [{ value: "now", label: deployDue ? "Deploy now (planned time has arrived)" : "Deploy now (Product Owner)" }]
      : []),
  ];

  return (
    <div className="app-page">
      <PageHeader
        title="Releases & Deployments"
        description="Manage new versions of the platform. Plan a release, upgrade the database, test it in staging, roll it out, and tag urgent fixes."
        actions={
          canManageRelease && (
            <Button onClick={() => setShowCreate(true)}>Create New Release</Button>
          )
        }
      />

      {confirmDialog}
      {message && <Notice tone="success" onDismiss={() => setMessage("")}>{message}</Notice>}
      {actionError && <Notice tone="danger" onDismiss={() => setActionError("")}>{actionError}</Notice>}
      {loadError && <ErrorState message={loadError} action={<Button variant="secondary" onClick={() => void loadReleases()}>Retry</Button>} />}

      <div className="kpi-grid">
        <MetricCard
          label="Active Version"
          value={deployed?.versionLabel ?? "None"}
          note={deployed?.deployedAt ? `Deployed ${formatDay(deployed.deployedAt)}` : "No live deployment"}
          mark="check-circle"
        />
        <MetricCard label="Total Releases" value={releases.length} note="Catalogue history" mark="book" />
        <MetricCard label="Staging Tested" value={stagingCount} note="Ready for rollout" mark="clock" />
        <MetricCard label="Hotfixes" value={hotfixCount} note="Emergency patches" mark="alert" />
      </div>

      <Panel title="Platform Releases" description="All tracked application and database versions">
        <div className="app-toolbar" style={{ marginBottom: "var(--space-4)" }}>
          <SearchBox
            value={query}
            onChange={(val) => setQuery(val)}
            placeholder="Search version, database update or notes..."
          />
        </div>

        <DataTable
          headers={["Version", "Database update", "Notes", "Status", "Actions"]}
          loading={loading && releases.length === 0}
          loadingLabel="Loading releases"
          empty={!loading && filteredReleases.length === 0}
          emptyMessage={needle ? "No releases match your search." : "No releases recorded yet."}
        >
            {filteredReleases.map((r) => (
              <tr key={r.releaseId}>
                <td>
                  <strong>{r.versionLabel}</strong>
                  {r.isHotfix && (
                    <span style={{ marginLeft: "var(--space-2)", color: "var(--color-status-danger-fg)", fontWeight: "bold", fontSize: "var(--fs-caption)" }}>
                      [HOTFIX]
                    </span>
                  )}
                  <small className="app-cell-sub">
                    Created {formatDay(r.createdAt)}
                  </small>
                </td>
                <td>
                  <code>{r.schemaVersion}</code>
                </td>
                <td>
                  <p className="line-clamp-3" title={r.releaseNotes} style={{ margin: 0, maxWidth: "20rem", fontSize: "var(--fs-body-sm)", whiteSpace: "normal", overflowWrap: "anywhere" }}>
                    {r.releaseNotes}
                  </p>
                </td>
                <td>
                  <StatusBadge value={r.status} />
                  {r.status === "STAGING_TESTED" && r.scheduledAt && (
                    <small className="app-cell-sub">
                      Planned for {formatDateTime(r.scheduledAt)}
                    </small>
                  )}
                </td>
                <td>
                  <div style={{ display: "flex", gap: "var(--space-1)", flexWrap: "wrap" }}>
                    {canManageRelease && (
                      <Button size="sm" variant="secondary" onClick={() => openEdit(r)}>
                        Edit
                      </Button>
                    )}
                    {r.status === "UPLOADED" && canManageRelease && (
                      <Button size="sm" variant="secondary" onClick={() => handleTransition(r.releaseId, r.versionLabel, "STAGING_TESTED")}>
                        Pass Staging
                      </Button>
                    )}
                    {r.status === "STAGING_TESTED" && canManageRelease && (
                      <Button size="sm" variant="primary" onClick={() => openDeploy(r)}>
                        Deploy
                      </Button>
                    )}
                    {r.status === "DEPLOYED" && canManageRelease && (
                      <Button size="sm" variant="secondary" onClick={() => handleTransition(r.releaseId, r.versionLabel, "ROLLED_BACK")}>
                        Rollback
                      </Button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
        </DataTable>
      </Panel>

      {/* Create Release Modal */}
      <Modal
        isOpen={showCreate}
        onClose={closeCreate}
        kicker="RELEASE MANAGEMENT"
        title="Create Platform Release"
        titleId="create-release-title"
        description="Register a new version and the database update it brings."
        size="sm"
      >
        <Form onSubmit={handleCreate} noValidate>
          {createError && (
            <div style={{ marginBottom: "var(--space-3)" }}>
              <Notice tone="danger">{createError}</Notice>
            </div>
          )}
          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <TextField
              id="release-version-label"
              label="Version Label"
              placeholder="For example v4.1.0"
              value={createDraft.versionLabel}
              error={createFieldErrors.versionLabel}
              onChange={(e) => setCreateDraft({ ...createDraft, versionLabel: e.target.value })}
              required
            />
            <TextField
              id="release-schema-version"
              label="Database update"
              placeholder="For example V41__platform_updates"
              value={createDraft.schemaVersion}
              error={createFieldErrors.schemaVersion}
              onChange={(e) => setCreateDraft({ ...createDraft, schemaVersion: e.target.value })}
              required
            />
            <TextAreaField
              id="release-notes"
              label="Release Notes"
              rows={4}
              value={createDraft.releaseNotes}
              error={createFieldErrors.releaseNotes}
              onChange={(e) => setCreateDraft({ ...createDraft, releaseNotes: e.target.value })}
              required
            />
            <CheckboxField
              id="release-is-hotfix"
              label="Mark as Emergency Hotfix"
              checked={!!createDraft.isHotfix}
              onChange={(e) => setCreateDraft({ ...createDraft, isHotfix: e.target.checked })}
            />
          </div>
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", marginTop: "var(--space-5)" }}>
            <Button variant="secondary" onClick={closeCreate} type="button">
              Cancel
            </Button>
            <Button type="submit" busy={creating}>
              Save Release
            </Button>
          </div>
        </Form>
      </Modal>

      {/* Edit Release Modal */}
      <Modal
        isOpen={!!editingRelease}
        onClose={closeEdit}
        kicker="RELEASE MANAGEMENT"
        title={`Edit Release · ${editingRelease?.versionLabel ?? ""}`}
        titleId="edit-release-title"
        description="Update the release notes, database update, or hotfix flag."
        size="sm"
      >
        <Form onSubmit={handleSaveEdit} noValidate>
          {editError && (
            <div style={{ marginBottom: "var(--space-3)" }}>
              <Notice tone="danger">{editError}</Notice>
            </div>
          )}
          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <TextField
              id="edit-release-schema"
              label="Database update"
              value={editSchema}
              error={editFieldErrors.schemaVersion}
              onChange={(e) => setEditSchema(e.target.value)}
              required
            />
            <TextAreaField
              id="edit-release-notes"
              label="Release Notes"
              rows={4}
              value={editNotes}
              error={editFieldErrors.releaseNotes}
              onChange={(e) => setEditNotes(e.target.value)}
              required
            />
            <CheckboxField
              id="edit-release-hotfix"
              label="Emergency Hotfix"
              checked={editHotfix}
              onChange={(e) => setEditHotfix(e.target.checked)}
            />
          </div>
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", marginTop: "var(--space-5)" }}>
            <Button variant="secondary" onClick={closeEdit} type="button">
              Cancel
            </Button>
            <Button type="submit" busy={savingEdit}>
              Update Release
            </Button>
          </div>
        </Form>
      </Modal>

      {/* Deploy Release Modal */}
      <Modal
        isOpen={!!deploying}
        onClose={closeDeploy}
        kicker="RELEASE MANAGEMENT"
        title={`Deploy Release · ${deploying?.versionLabel ?? ""}`}
        titleId="deploy-release-title"
        description={
          deployDue
            ? "The planned deployment time has arrived. You can deploy this release now."
            : "A release goes live at its planned time. Only the Product Owner can deploy earlier, and must give a reason."
        }
        size="sm"
      >
        <Form onSubmit={handleDeploy} noValidate>
          {deployError && (
            <div style={{ marginBottom: "var(--space-3)" }}>
              <Notice tone="danger">{deployError}</Notice>
            </div>
          )}
          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <SelectField
              id="deploy-mode"
              label="What do you want to do?"
              value={deployMode}
              options={deployOptions}
              onChange={(e) => {
                setDeployMode(e.target.value as DeployMode);
                setDeployFieldError("");
              }}
            />
            {deploying?.scheduledAt && (
              <p className="app-cell-sub" style={{ margin: 0 }}>
                Currently planned for {formatDateTime(deploying.scheduledAt)}.
              </p>
            )}
            {deployMode === "schedule" && (
              <DateTimeField
                id="deploy-at"
                label="Deployment date and time"
                value={deployAt}
                error={deployFieldError}
                hint="The release can be deployed once this time arrives."
                onChange={(e) => {
                  setDeployAt(e.target.value);
                  setDeployFieldError("");
                }}
                required
              />
            )}
            {deployMode === "now" && !deployDue && (
              <TextAreaField
                id="deploy-reason"
                label="Reason for deploying now"
                rows={3}
                value={deployReason}
                error={deployFieldError}
                hint="This reason is saved in the audit log."
                onChange={(e) => {
                  setDeployReason(e.target.value);
                  setDeployFieldError("");
                }}
                required
              />
            )}
            {!isProductOwner && !deployDue && (
              <Notice tone="info">Only the Product Owner can deploy before the planned time.</Notice>
            )}
          </div>
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", marginTop: "var(--space-5)" }}>
            <Button variant="secondary" onClick={closeDeploy} type="button">
              Cancel
            </Button>
            <Button type="submit" busy={deployBusy}>
              {deployMode === "schedule" ? "Save schedule" : "Deploy now"}
            </Button>
          </div>
        </Form>
      </Modal>
    </div>
  );
}

export const ReleasesPage = ReleasesView;
