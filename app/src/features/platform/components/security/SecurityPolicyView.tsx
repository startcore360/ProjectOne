import { useCallback, useEffect, useState, type FormEvent } from "react";
import { readErrorMessage } from "../common/types";
import { Form, PageHeader, ErrorState,
  Button,
  CheckboxField,
  ConfirmDialog,
  DataTable,
  MetricCard,
  Modal,
  Notice,
  Panel,
  SelectField,
  SkeletonCard,
  SkeletonText,
  StatusBadge,
  TextField,
  useReasonDialog,
} from "../../../../design-system/components";
import { formatDay } from "../../../../utils/dateUtils";
import {
  platformOpsService,
  type SecurityPolicyItem,
  type SecurityIncidentItem,
} from "../../api/platformOpsService";
import { usePlatformAccess } from "../../platformAccess";

export function SecurityPolicyView() {
  const { can } = usePlatformAccess();
  const canEditPolicy = can("SECURITY_POLICY_SET");

  const { ask, dialog: reasonDialog } = useReasonDialog();

  const [policy, setPolicy] = useState<SecurityPolicyItem | null>(null);
  const [incidents, setIncidents] = useState<SecurityIncidentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [savingPolicy, setSavingPolicy] = useState(false);
  const [realmPreview, setRealmPreview] = useState<import("../../api/platformOpsService").RealmSyncPreviewItem | null>(null);
  const [realmSyncRun, setRealmSyncRun] = useState<import("../../api/platformOpsService").RealmSyncRunItem | null>(null);
  const [previewingRealms, setPreviewingRealms] = useState(false);
  const [applyingRealms, setApplyingRealms] = useState(false);
  const [retryingRealms, setRetryingRealms] = useState(false);
  const [message, setMessage] = useState("");
  const [policyError, setPolicyError] = useState("");
  const [incidentError, setIncidentError] = useState("");
  const [actionError, setActionError] = useState("");

  // Edit policy state
  const [minPasswordLength, setMinPasswordLength] = useState(12);
  const [requireSpecialChar, setRequireSpecialChar] = useState(true);
  const [requireDigit, setRequireDigit] = useState(true);
  const [maxFailedLogins, setMaxFailedLogins] = useState(5);
  const [lockoutMinutes, setLockoutMinutes] = useState(15);
  const [idleSessionTimeoutMinutes, setIdleSessionTimeoutMinutes] = useState(30);
  const [mfaRequiredForPrivileged, setMfaRequiredForPrivileged] = useState(true);
  const [defaultBackupRetentionDays, setDefaultBackupRetentionDays] = useState(90);

  const [confirmTwoStepOff, setConfirmTwoStepOff] = useState(false);

  // New incident modal
  const [showIncidentModal, setShowIncidentModal] = useState(false);
  const [incidentTitle, setIncidentTitle] = useState("");
  const [incidentSeverity, setIncidentSeverity] = useState("MEDIUM");
  const [incidentExternalNotify, setIncidentExternalNotify] = useState(false);
  const [submittingIncident, setSubmittingIncident] = useState(false);
  const [incidentModalError, setIncidentModalError] = useState("");

  const loadPolicy = useCallback(async () => {
    setPolicyError("");
    try {
      const pol = await platformOpsService.getSecurityPolicy();
      setPolicy(pol);
      setMinPasswordLength(pol.minPasswordLength);
      // FE-SECURITY-007: these two are shown as "always on", so the form must hold true, never a different stored value.
      setRequireSpecialChar(true);
      setRequireDigit(true);
      setMaxFailedLogins(pol.maxFailedLogins);
      setLockoutMinutes(pol.lockoutMinutes);
      setIdleSessionTimeoutMinutes(pol.idleSessionTimeoutMinutes);
      setMfaRequiredForPrivileged(pol.mfaRequiredForPrivileged);
      setDefaultBackupRetentionDays(pol.defaultBackupRetentionDays);
    } catch (err: unknown) {
      setPolicy(null);
      setPolicyError(readErrorMessage(err, "Failed to load security policy configuration"));
    }
  }, []);

  const loadIncidents = useCallback(async () => {
    setIncidentError("");
    try {
      const incs = await platformOpsService.listSecurityIncidents();
      setIncidents(incs);
    } catch (err: unknown) {
      setIncidentError(readErrorMessage(err, "Failed to load incident history"));
    }
  }, []);

  const loadData = useCallback(async () => {
    setLoading(true);
    setActionError("");
    await Promise.all([loadPolicy(), loadIncidents()]);
    setLoading(false);
  }, [loadPolicy, loadIncidents]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const handleSavePolicy = (e: FormEvent) => {
    e.preventDefault();
    // Turning two-step login off affects every sign-in, so it is confirmed first.
    if (policy?.mfaRequiredForPrivileged && !mfaRequiredForPrivileged) {
      setConfirmTwoStepOff(true);
      return;
    }
    void savePolicy();
  };

  const savePolicy = async () => {
    setSavingPolicy(true);
    setActionError("");
    setMessage("");
    try {
      const updated = await platformOpsService.updateSecurityPolicy({
        minPasswordLength,
        requireSpecialChar,
        requireDigit,
        maxFailedLogins,
        lockoutMinutes,
        idleSessionTimeoutMinutes,
        mfaRequiredForPrivileged,
        defaultBackupRetentionDays,
      });
      setPolicy(updated);
      // Show what is really stored, not our own request echoed back: read it again from the server.
      // The server may have raised a value to the platform minimum, and the form must show that.
      await loadPolicy();
      const failedRealms = (updated.realmSync ?? []).filter((r) => !r.applied).map((r) => r.realm);
      if (failedRealms.length > 0) {
        // Saved, but some sign-in realms still run the old rules. Never call that a success.
        setActionError(
          `Saved, but ${failedRealms.length} sign-in ${failedRealms.length === 1 ? "area" : "areas"} did not accept the new rules and still use the old ones: ${failedRealms.join(", ")}. Use "Preview Realm Sync" and then "Apply to Previewed Realms" in the section below to try again.`,
        );
      } else {
        setMessage("Security policy saved. It is now being applied to every school's sign-in in the background.");
      }
    } catch (err: unknown) {
      setActionError(readErrorMessage(err, "Failed to save security policy"));
    } finally {
      setSavingPolicy(false);
      setConfirmTwoStepOff(false);
    }
  };

  const handlePreviewRealmSync = async () => {
    setPreviewingRealms(true);
    setActionError("");
    setRealmSyncRun(null);
    try {
      setRealmPreview(await platformOpsService.previewSecurityPolicyRealmSync());
    } catch (err: unknown) {
      setActionError(readErrorMessage(err, "Failed to preview realm security sync"));
    } finally {
      setPreviewingRealms(false);
    }
  };

  const handleApplyRealmSync = async () => {
    if (!realmPreview) return;
    setApplyingRealms(true);
    setActionError("");
    try {
      setRealmSyncRun(await platformOpsService.applySecurityPolicyRealmSync(realmPreview.previewId));
      setMessage("Security rules applied. See the results below.");
    } catch (err: unknown) {
      setActionError(readErrorMessage(err, "Failed to apply realm security policy"));
    } finally {
      setApplyingRealms(false);
    }
  };

  const handleRetryFailedRealms = async () => {
    if (!realmSyncRun) return;
    setRetryingRealms(true);
    setActionError("");
    try {
      setRealmSyncRun(await platformOpsService.retryFailedSecurityPolicyRealms(realmSyncRun.runId));
    } catch (err: unknown) {
      setActionError(readErrorMessage(err, "Failed to retry failed realms"));
    } finally {
      setRetryingRealms(false);
    }
  };

  const failedRealmCount = realmSyncRun?.results.filter((result) => !result.applied).length ?? 0;

  const closeIncidentModal = () => {
    setShowIncidentModal(false);
    setIncidentTitle("");
    setIncidentSeverity("MEDIUM");
    setIncidentExternalNotify(false);
    setIncidentModalError("");
  };

  const handleCreateIncident = async (e: FormEvent) => {
    e.preventDefault();
    setSubmittingIncident(true);
    setIncidentModalError("");
    try {
      await platformOpsService.createSecurityIncident({
        title: incidentTitle.trim(),
        severity: incidentSeverity,
        externalNotificationRequired: incidentExternalNotify,
      });
      setMessage("Security incident logged.");
      setShowIncidentModal(false);
      setIncidentTitle("");
      setIncidentSeverity("MEDIUM");
      setIncidentExternalNotify(false);
      void loadIncidents();
    } catch (err: unknown) {
      setIncidentModalError(readErrorMessage(err, "Failed to log security incident"));
    } finally {
      setSubmittingIncident(false);
    }
  };

  const handleUpdateIncidentStatus = async (id: string, newStatus: string) => {
    let closureNote: string | undefined;
    if (newStatus === "CLOSED") {
      const note = await ask({
        title: "Close this incident?",
        description: "A closed incident cannot be worked on again. Your note is saved with it.",
        label: "Closing note",
        confirmLabel: "Close incident",
        confirmTone: "danger",
      });
      if (!note) return;
      closureNote = note;
    }
    setActionError("");
    try {
      await platformOpsService.updateSecurityIncident(id, {
        status: newStatus,
        closureNote,
      });
      setMessage(`Incident marked as ${newStatus.toLowerCase()}.`);
      void loadIncidents();
    } catch (err: unknown) {
      setActionError(readErrorMessage(err, "Failed to update incident status"));
    }
  };

  return (
    <div className="app-page">
      <PageHeader
        title="Security Policy & Incidents"
        description="Set the sign-in rules for the whole platform, including password requirements and session time limits. You can also log and follow security incidents here."
        actions={
          canEditPolicy && (
            <Button onClick={() => {
              setIncidentModalError("");
              setShowIncidentModal(true);
            }}>
              Log Security Incident
            </Button>
          )
        }
      />

      {reasonDialog}
      {message && <Notice tone="success" onDismiss={() => setMessage("")}>{message}</Notice>}
      {actionError && <Notice tone="danger" onDismiss={() => setActionError("")}>{actionError}</Notice>}

      <div className="kpi-grid">
        <MetricCard
          label="Two-step login"
          value={policy ? (policy.mfaRequiredForPrivileged ? "On" : "Off") : "—"}
          note={policy && !policy.mfaRequiredForPrivileged ? "Everyone signs in with only a password" : "Platform, admin, finance and HR roles"}
          mark="shield"
        />
        <MetricCard
          label="Lockout Threshold"
          value={policy ? `${policy.maxFailedLogins} attempts` : "—"}
          note={policy ? `Lockout for ${policy.lockoutMinutes} mins` : "Pending policy load"}
          mark="lock"
        />
        <MetricCard
          label="Session Timeout"
          value={policy ? `${policy.idleSessionTimeoutMinutes} mins` : "—"}
          note="Idle automatic sign-out"
          mark="clock"
        />
        <MetricCard
          label="Active Incidents"
          value={incidents.filter((i) => i.status !== "CLOSED").length}
          note="Detected or contained"
          mark="alert"
        />
      </div>

      {canEditPolicy && (
        <Panel
          title="Apply security rules to all schools"
          description="Preview target realms and policy values before making changes. Credentials and client secrets are never displayed."
        >
          <div style={{ display: "flex", gap: "var(--space-2)", flexWrap: "wrap", marginBottom: "var(--space-3)" }}>
            <Button variant="secondary" onClick={() => void handlePreviewRealmSync()} disabled={previewingRealms || applyingRealms || retryingRealms}>
              {previewingRealms ? "Loading Preview..." : "Preview Realm Sync"}
            </Button>
            {realmPreview && (
              <Button onClick={() => void handleApplyRealmSync()} disabled={applyingRealms || retryingRealms || realmPreview.realms.length === 0}>
                {applyingRealms ? "Applying..." : "Apply to Previewed Realms"}
              </Button>
            )}
            {failedRealmCount > 0 && realmSyncRun && (
              <Button variant="secondary" onClick={() => void handleRetryFailedRealms()} disabled={retryingRealms || applyingRealms}>
                {retryingRealms ? "Retrying Failed..." : "Retry Failed Realms (" + failedRealmCount + ")"}
              </Button>
            )}
          </div>
          {realmPreview && (
            <div style={{ marginBottom: "var(--space-4)" }}>
              <p><strong>Read-only preview</strong> · {realmPreview.realms.length} realm(s) targeted</p>
              <p>
                Password length: {realmPreview.settings.minPasswordLength}; digits: {realmPreview.settings.requireDigit ? "required" : "not required"}; special character: {realmPreview.settings.requireSpecialChar ? "required" : "not required"}; lockout: {realmPreview.settings.maxFailedLogins} failures / {realmPreview.settings.lockoutMinutes} min; idle timeout: {realmPreview.settings.idleSessionTimeoutMinutes} min.
              </p>
              <DataTable headers={["Target realm", "Action"]}>
                {realmPreview.realms.map((realm) => (
                  <tr key={realm}><td>{realm}</td><td>Apply current security baseline</td></tr>
                ))}
              </DataTable>
            </div>
          )}
          {realmSyncRun && (
            <div>
              <p><strong>Execution results</strong> · {realmSyncRun.results.length - failedRealmCount} applied · {failedRealmCount} failed</p>
              <DataTable headers={["Realm", "Result", "Safe error code"]}>
                {realmSyncRun.results.map((result) => (
                  <tr key={result.realm} style={!result.applied ? { background: "var(--color-status-danger-bg)" } : undefined}>
                    <td>{result.realm}</td>
                    <td><StatusBadge value={result.applied ? "APPLIED" : "FAILED"} /></td>
                    <td>{result.error ?? "—"}</td>
                  </tr>
                ))}
              </DataTable>
              {failedRealmCount > 0 && <Notice tone="warning">Failed realms are highlighted. Retry targets only the failed realms from this run.</Notice>}
            </div>
          )}
        </Panel>
      )}

      <div style={{ display: "grid", gridTemplateColumns: "minmax(0, 1fr)", gap: "var(--space-4)" }}>
        {/* Policy Configuration Form */}
        <Panel title="Platform Security Rules" description="Set security baseline enforced across realms">
          {loading && !policy ? (
            <SkeletonCard>
              <SkeletonText height="1rem" width="45%" />
              <SkeletonText lines={5} height="1.25rem" />
            </SkeletonCard>
          ) : policyError && !policy ? (
            <ErrorState
              message={policyError}
              action={
                <Button variant="secondary" onClick={() => void loadPolicy()}>
                  Retry Policy Load
                </Button>
              }
            />
          ) : (
            <Form onSubmit={handleSavePolicy}>
              <div style={{ display: "grid", gap: "var(--space-3)" }}>
                <TextField
                  id="sec-min-pwd-len"
                  label="Minimum Password Length"
                  type="number"
                  value={minPasswordLength}
                  onChange={(e) => setMinPasswordLength(Number(e.target.value))}
                  min={12}
                  max={64}
                  hint="At least 12. This is the platform minimum and cannot be lowered."
                  disabled={!canEditPolicy}
                  required
                />

                <div className="app-form-grid">
                  <TextField
                    id="sec-max-failed-logins"
                    label="Max Failed Logins"
                    type="number"
                    value={maxFailedLogins}
                    onChange={(e) => setMaxFailedLogins(Number(e.target.value))}
                    min={5}
                    max={10}
                    hint="5 to 10 attempts. Users are locked after this many wrong attempts."
                    disabled={!canEditPolicy}
                    required
                  />
                  <TextField
                    id="sec-lockout-minutes"
                    label="Lockout Duration (mins)"
                    type="number"
                    value={lockoutMinutes}
                    onChange={(e) => setLockoutMinutes(Number(e.target.value))}
                    min={30}
                    hint="At least 30 minutes."
                    disabled={!canEditPolicy}
                    required
                  />
                </div>

                <div className="app-form-grid">
                  <TextField
                    id="sec-idle-timeout"
                    label="Idle Session Timeout (mins)"
                    type="number"
                    value={idleSessionTimeoutMinutes}
                    onChange={(e) => setIdleSessionTimeoutMinutes(Number(e.target.value))}
                    min={5}
                    disabled={!canEditPolicy}
                    required
                  />
                  <TextField
                    id="sec-backup-retention"
                    label="Backup Retention (days)"
                    type="number"
                    value={defaultBackupRetentionDays}
                    onChange={(e) => setDefaultBackupRetentionDays(Number(e.target.value))}
                    min={30}
                    disabled={!canEditPolicy}
                    required
                  />
                </div>

                <div style={{ display: "grid", gap: "var(--space-2)", marginTop: "var(--space-1)" }}>
                  <CheckboxField
                    id="sec-require-special"
                    label="Require at least one special character (always on)"
                    checked={true}
                    onChange={() => setRequireSpecialChar(true)}
                    disabled
                  />
                  <CheckboxField
                    id="sec-require-digit"
                    label="Require at least one numerical digit (always on)"
                    checked={true}
                    onChange={() => setRequireDigit(true)}
                    disabled
                  />
                  <CheckboxField
                    id="sec-mfa-privileged"
                    label="Require two-step login (whole application)"
                    hint="Applies to the platform and every school and college. When off, everyone signs in with only a password."
                    checked={mfaRequiredForPrivileged}
                    onChange={(e) => setMfaRequiredForPrivileged(e.target.checked)}
                    disabled={!canEditPolicy}
                  />
                </div>
              </div>

              {canEditPolicy && (
                <div style={{ marginTop: "var(--space-5)", display: "flex", justifyContent: "flex-end" }}>
                  <Button type="submit" disabled={savingPolicy}>
                    {savingPolicy ? "Saving Policy..." : "Update Security Policy"}
                  </Button>
                </div>
              )}
            </Form>
          )}
        </Panel>

        {/* Incidents Panel */}
        <Panel title="Security Incidents" description="Active threat reports and containment log">
          {incidentError ? (
            <ErrorState
              message={incidentError}
              action={
                <Button variant="secondary" onClick={() => void loadIncidents()}>
                  Retry Incident Load
                </Button>
              }
            />
          ) : (
            <DataTable
              headers={["Title", "Severity", "Status", "Actions"]}
              loading={loading && incidents.length === 0}
              loadingLabel="Loading incidents"
              empty={!loading && incidents.length === 0}
              emptyMessage="No security incidents logged."
            >
              {incidents.map((inc) => (
                <tr key={inc.securityIncidentId}>
                  <td>
                    <strong>{inc.title}</strong>
                    <small className="app-cell-sub">
                      Detected {formatDay(inc.detectedAt)}
                    </small>
                  </td>
                  <td>
                    <span style={{ fontWeight: "bold", color: inc.severity === "CRITICAL" ? "var(--color-status-danger-fg)" : "inherit" }}>
                      {inc.severity}
                    </span>
                  </td>
                  <td>
                    <StatusBadge value={inc.status} />
                  </td>
                  <td>
                    <div style={{ display: "flex", gap: "var(--space-1)" }}>
                      {inc.status === "DETECTED" && canEditPolicy && (
                        <Button size="sm" variant="secondary" onClick={() => handleUpdateIncidentStatus(inc.securityIncidentId, "CONTAINED")}>
                          Contain
                        </Button>
                      )}
                      {inc.status === "CONTAINED" && canEditPolicy && (
                        <Button size="sm" variant="secondary" onClick={() => handleUpdateIncidentStatus(inc.securityIncidentId, "RECOVERED")}>
                          Recover
                        </Button>
                      )}
                      {inc.status !== "CLOSED" && canEditPolicy && (
                        <Button size="sm" variant="secondary" onClick={() => handleUpdateIncidentStatus(inc.securityIncidentId, "CLOSED")}>
                          Close
                        </Button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </DataTable>
          )}
        </Panel>
      </div>

      <ConfirmDialog
        isOpen={confirmTwoStepOff}
        onClose={() => setConfirmTwoStepOff(false)}
        onConfirm={() => void savePolicy()}
        kicker="SECURITY"
        title="Turn off two-step login?"
        message="Everyone on the platform and in every school and college will sign in with only a password. A stolen password will be enough to get in. You can turn it on again here at any time."
        confirmLabel="Turn off two-step login"
        busy={savingPolicy}
      />

      {/* New Incident Modal */}
      <Modal
        isOpen={showIncidentModal}
        onClose={closeIncidentModal}
        kicker="SECURITY"
        title="Log Security Incident"
        titleId="log-incident-title"
        description="Report an anomaly, breach attempt, or suspicious platform activity."
        size="sm"
      >
        <Form onSubmit={handleCreateIncident}>
          {incidentModalError && (
            <div style={{ marginBottom: "var(--space-3)" }}>
              <Notice tone="danger">{incidentModalError}</Notice>
            </div>
          )}
          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <TextField
              id="incident-title"
              label="Incident Summary / Title"
              value={incidentTitle}
              onChange={(e) => setIncidentTitle(e.target.value)}
              placeholder="e.g. Unusual brute-force attempt on admin auth"
              required
            />
            <SelectField
              id="incident-severity"
              label="Severity Level"
              value={incidentSeverity}
              onChange={(e) => setIncidentSeverity(e.target.value)}
              options={[
                { value: "LOW", label: "Low" },
                { value: "MEDIUM", label: "Medium" },
                { value: "HIGH", label: "High" },
                { value: "CRITICAL", label: "Critical" },
              ]}
            />
            <CheckboxField
              id="incident-external-notify"
              label="CERT-In / External authority notification required"
              checked={incidentExternalNotify}
              onChange={(e) => setIncidentExternalNotify(e.target.checked)}
            />
          </div>
          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", marginTop: "var(--space-5)" }}>
            <Button variant="secondary" onClick={closeIncidentModal} type="button">
              Cancel
            </Button>
            <Button type="submit" busy={submittingIncident}>
              Submit Incident Report
            </Button>
          </div>
        </Form>
      </Modal>
    </div>
  );
}

export const SecurityPolicyPage = SecurityPolicyView;
