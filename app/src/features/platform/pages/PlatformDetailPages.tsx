import { useCallback, useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { PageHeader, Button, ConfirmDialog, Modal, DataTable, EmptyState, ErrorState, Notice, Panel, SkeletonCard, SkeletonText, StatusBadge } from "../../../design-system/components";
import { readErrorMessage, PLATFORM_ROLE_LABELS } from "../components/common/types";
import api from "../../../services/axios";
import { Badge, Tabs } from "../../../design-system/components";
import { platformTenantService, type ProvisioningStatus, type TenantItem, type TenantUsageMonthlyDto } from "../api/platformTenantService";
import { platformUserService, roleChoicePayload, type PlatformUserItem } from "../api/platformUserService";
import { platformRoleService, type PlatformRoleItem } from "../api/platformRoleService";
import { RoleOptions } from "../components/users/CreatePlatformUserModal";
import { MfaResetDialog } from "../../auth/components/MfaResetDialog";
import { PendingCredentials } from "../../../components/common/PendingCredentials";
import { usePlatformAccess } from "../platformAccess";

const day = (value?: string | null) => value ? new Date(value).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" }) : "—";
const words = (value?: string | null) => value ? value.replace(/_/g, " ").toLowerCase().replace(/^./, (letter) => letter.toUpperCase()) : "—";
const TYPE: Record<string, string> = { UNIVERSITY_GROUP: "University group", STANDALONE_COLLEGE: "Standalone college", STANDALONE_SCHOOL: "Standalone school" };

function Facts({ rows }: { rows: [string, React.ReactNode][] }) {
  return <dl className="app-definition-grid app-form">{rows.map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value || "—"}</dd></div>)}</dl>;
}

function Frame({ title, description, back, backTo, status, children }: { title: string; description: string; back: string; backTo: string; status?: React.ReactNode; children: React.ReactNode }) {
  const navigate = useNavigate();
  return (
    <div className="app-page">
      <PageHeader title={title} description={description} actions={<>{status}<Button variant="secondary" onClick={() => navigate(backTo)}>{back}</Button></>} />
      {children}
    </div>
  );
}

type BrandingInfo = { hasLogo: boolean; primary: string | null; accent: string | null; colorsAllowed: boolean };
type FeatureModule = { moduleCode: string; moduleName: string; enabled: boolean; planEnabled: boolean; features: { featureCode: string; description: string; enabled: boolean }[] };

/** The look and the switched-on modules of one institution, as read-only panels (changed with the buttons at the top). */
function BrandingAndFeatures({ tenantId, slots }: { tenantId: string; slots: TenantSlots }) {
  const [branding, setBranding] = useState<BrandingInfo | null>(null);
  const [logo, setLogo] = useState("");
  const [modules, setModules] = useState<FeatureModule[] | null>(null);
  useEffect(() => {
    let active = true; let url = "";
    api.get<BrandingInfo>(`/platform/tenants/${tenantId}/branding`).then(async (r) => {
      if (!active) return; setBranding(r.data);
      if (r.data.hasLogo) { const blob = await api.get<Blob>(`/platform/tenants/${tenantId}/branding/logo`, { responseType: "blob" }); url = URL.createObjectURL(blob.data); if (active) setLogo(url); }
    }).catch(() => { if (active) setBranding(null); });
    api.get<{ modules: FeatureModule[] }>(`/platform/tenants/${tenantId}/entitlement-editor`).then((r) => { if (active) setModules(r.data.modules); }).catch(() => { if (active) setModules([]); });
    return () => { active = false; if (url) URL.revokeObjectURL(url); };
  }, [tenantId]);
  const swatch = (value: string | null) => value ? <span className="app-inline-actions"><span aria-hidden="true" style={{ width: "1.25rem", height: "1.25rem", borderRadius: "var(--radius-sm)", background: value, border: "1px solid var(--color-border-divider)" }} />{value}</span> : "Default";
  return (
    <>
      <Panel title="Branding" description="Logo and colours its users see." action={<div className="app-inline-actions">{logo && <img src={logo} alt="Institution logo" style={{ height: "3rem", maxWidth: "8rem", objectFit: "contain", borderRadius: "var(--radius-sm)" }} />}{slots.branding}</div>}>
        {!branding ? <EmptyState title="No branding set" description="This institution uses the standard look." /> : (
          <>
            {!logo && <p className="app-note">No logo uploaded.</p>}
            <Facts rows={[["Main colour", swatch(branding.primary)], ["Accent colour", swatch(branding.accent)], ["Own colours allowed", branding.colorsAllowed ? "Yes" : "No, set by plan"]]} />
          </>
        )}
      </Panel>
      <Panel title="Modules and features" description="What is switched on for this institution." action={slots.features}>
        {modules === null ? <SkeletonText lines={4} /> : modules.length === 0 ? <EmptyState title="Nothing to show" description="Module list could not be loaded." /> : (
          <DataTable headers={["Module", "State"]} pagination={false}>
            {modules.map((m) => <tr key={m.moduleCode}><td><strong>{m.moduleName}</strong><small className="app-cell-sub">{m.features.filter((f) => f.enabled).length} of {m.features.length} features on</small></td><td><Badge tone={m.enabled ? "success" : "neutral"}>{m.enabled ? "On" : m.planEnabled ? "Off here" : "Not in plan"}</Badge></td></tr>)}
          </DataTable>
        )}
      </Panel>
    </>
  );
}

/** The panels of one institution: where it stands, first admin, limits, setup progress and usage. */
export type TenantSlots = Partial<Record<"overview" | "admin" | "address" | "limits" | "branding" | "features" | "usage" | "compliance", React.ReactNode>>;

export function TenantDetailBody({ tenantId, slots = {}, reloadKey }: { tenantId: string; slots?: TenantSlots; reloadKey?: unknown }) {
  const [tab, setTab] = useState("overview");
  const [tenant, setTenant] = useState<TenantItem | null | undefined>(undefined);
  const [setup, setSetup] = useState<ProvisioningStatus | null>(null);
  const [usage, setUsage] = useState<TenantUsageMonthlyDto[]>([]);
  const [error, setError] = useState("");
  const [admin, setAdmin] = useState<{ name?: string; email?: string; mobile?: string } | null>(null);

  // Fetches without clearing first, so a background reload keeps the page on screen; a retry clears it (below).
  const fetchAll = useCallback(() => {
    api.get<{ name?: string; email?: string; mobile?: string }>(`/platform/tenants/${tenantId}/first-admin`).then((r) => setAdmin(r.data)).catch(() => setAdmin(null));
    return platformTenantService.getTenants(0, 200)
      .then((page) => {
        setTenant(page.data.items.find((item) => item.tenantId === tenantId) ?? null);
        setError("");
        platformTenantService.getProvisioning(tenantId).then((r) => setSetup(r.data)).catch(() => setSetup(null));
        platformTenantService.getTenantUsage(tenantId).then((r) => setUsage(r.data)).catch(() => setUsage([]));
      })
      .catch((cause) => { setError(readErrorMessage(cause, "Something went wrong. Try again.")); });
  }, [tenantId]);
  const load = useCallback(() => { setError(""); setTenant(undefined); void fetchAll(); }, [fetchAll]);
  useEffect(() => { void fetchAll(); }, [fetchAll, reloadKey]);

  if (error) return <ErrorState title="Could not load this institution" message={error} action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />;
  if (tenant === undefined) return <SkeletonCard><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={5} /></SkeletonCard>;
  if (tenant === null) return <EmptyState title="Institution not found" description="It may have been removed. Go back to the list." />;

  const months = Array.from(new Set(usage.map((row) => row.usageMonth))).sort().reverse().slice(0, 1);
  return (
    <>
      <Tabs ariaLabel="Institution sections" activeId={tab} onChange={setTab} items={[
        { id: "overview", label: "Overview" },
        { id: "look", label: "Branding and modules" },
        { id: "setup", label: "Setup and usage" },
      ]} />
      {tab === "overview" && (
        <>
          <Panel title="Overview" description="Where this institution stands." action={slots.overview}>
            <Facts rows={[["Type", TYPE[tenant.tenantType] ?? words(tenant.tenantType)], ["Plan", tenant.planName], ["Status", words(tenant.state)], ["Created", day(tenant.createdAt)], ["Trial ends", day(tenant.trialEndsAt)], ["Suspended on", day(tenant.suspendedAt)], ["Archived on", day(tenant.archivedAt)]]} />
          </Panel>
          <Panel title="First admin" description="The person who runs this institution." action={slots.admin}>
            <Facts rows={[["Name", admin?.name], ["Email", admin?.email || tenant.firstAdminEmail], ["Mobile", admin?.mobile || tenant.firstAdminMobile], ["ID number (last 4)", tenant.firstAdminNationalIdLast4]]} />
            <PendingCredentials name={admin?.name || tenant.tenantName + " admin"} email={admin?.email || tenant.firstAdminEmail}
              load={async () => (await platformTenantService.showFirstAdminPassword(tenant.tenantId)).data.temporaryPassword} />
          </Panel>
          <Panel title="Address and region" description="Where it is hosted." action={slots.address}>
            <Facts rows={[["Web address", tenant.subdomain], ["Own domain", tenant.customDomain], ["Sign-in realm", tenant.keycloakRealm], ["Data region", tenant.dataRegion], ["Time zone", tenant.timeZone], ["Data setup", words(tenant.isolationMode)]]} />
          </Panel>
          <Panel title="Limits" description="What the plan allows." action={slots.limits}>
            <Facts rows={[["Users", tenant.userLimit], ["Storage (GB)", tenant.storageLimitGb], ["SMS", tenant.smsLimit], ["API calls", tenant.apiLimit]]} />
          </Panel>
          {slots.compliance && <Panel title="Data protection" description="Exports, deletion and retention for this institution." action={slots.compliance}><p className="app-note">Open this to see or raise a request.</p></Panel>}
        </>
      )}
      {tab === "look" && <BrandingAndFeatures tenantId={tenant.tenantId} slots={slots} />}
      {tab === "setup" && (
        <>
          <Panel title="Setup progress" description="The steps run when this institution was created.">
            {!setup ? <EmptyState title="No setup record" description="This institution has no setup steps on file." /> : (
              <DataTable headers={["Step", "Result"]} pagination={false}>
                {setup.steps.map((step) => <tr key={step.executionOrder}><td>{words((step as { stepCode?: string }).stepCode ?? String(step.executionOrder))}</td><td><StatusBadge value={words((step as { status?: string }).status)} /></td></tr>)}
              </DataTable>
            )}
          </Panel>
          <Panel title="Usage this month" description={months[0] ? `Measured for ${months[0]}.` : "Nothing measured yet."} action={slots.usage}>
            {months.length === 0 ? <EmptyState title="No usage yet" description="Figures appear after the first month of use." /> : (
              <DataTable headers={["What", "Amount"]} pagination={false}>
                {usage.filter((row) => row.usageMonth === months[0]).map((row) => <tr key={row.tenantUsageMonthlyId}><td>{words(row.metricCode)}</td><td>{row.quantity}</td></tr>)}
              </DataTable>
            )}
          </Panel>
        </>
      )}
    </>
  );
}

/** One platform team member: role, status, sign-in help. */
export function PlatformUserDetailPage() {
  const { userId = "" } = useParams();
  const access = usePlatformAccess();
  const [user, setUser] = useState<PlatformUserItem | null | undefined>(undefined);
  const [error, setError] = useState("");
  const [confirming, setConfirming] = useState<"unlock" | "reset" | "status" | null>(null);
  const [roles, setRoles] = useState<PlatformRoleItem[]>([]);
  const [editingRole, setEditingRole] = useState(false);
  const [roleChoice, setRoleChoice] = useState("");
  const [mfaOpen, setMfaOpen] = useState(false);
  const [mfaError, setMfaError] = useState("");
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [password, setPassword] = useState("");

  const load = useCallback(async () => {
    setError(""); setUser(undefined);
    try { setUser((await platformUserService.getPlatformUsers()).data.find((item) => item.platformUserId === userId) ?? null); }
    catch (cause) { setError(readErrorMessage(cause, "Something went wrong. Try again.")); }
  }, [userId]);
  useEffect(() => { void load(); }, [load]);
  useEffect(() => { platformRoleService.getRoles().then((res) => setRoles(res.data)).catch(() => setRoles([])); }, []);

  const frame = (children: React.ReactNode, title = "Platform user") => <Frame title={title} description="A member of the EDU 360 platform team." back="Back to platform users" backTo="/platform/users">{children}</Frame>;
  if (error) return frame(<ErrorState title="Could not load this person" message={error} action={<Button variant="secondary" onClick={() => void load()}>Try again</Button>} />);
  if (user === undefined) return frame(<SkeletonCard><SkeletonText height="1.25rem" width="40%" /><SkeletonText lines={4} /></SkeletonCard>);
  if (user === null) return frame(<EmptyState title="Person not found" description="They may have been removed. Go back to the list." />);

  const canManage = (access as { can?: (action: string) => boolean }).can?.("PLATFORM_USER_MANAGE") ?? false; // FE-SECURITY-006: fail closed when the checker is missing
  const run = async () => {
    setBusy(true); setNotice(null);
    try {
      if (confirming === "status") { await platformUserService.updatePlatformUser(user.platformUserId, { status: user.status === "ACTIVE" ? "INACTIVE" : "ACTIVE" }); setNotice({ tone: "success", text: user.status === "ACTIVE" ? "Account deactivated and signed out." : "Account is active again." }); void load(); }
      else if (confirming === "unlock") { await platformUserService.unlockPlatformUser(user.platformUserId); setNotice({ tone: "success", text: "Account unlocked." }); }
      else { const { data } = await platformUserService.resetPassword(user.platformUserId); setPassword(data.tempPassword ?? ""); }
      setConfirming(null);
    } catch (cause) { setNotice({ tone: "danger", text: readErrorMessage(cause, "Something went wrong. Try again.") }); setConfirming(null); }
    finally { setBusy(false); }
  };

  return (
    <Frame title={user.fullName} description={user.email} back="Back to platform users" backTo="/platform/users">
      {notice && <Notice tone={notice.tone}>{notice.text}</Notice>}
      <Panel title="Account" description="Who they are and what they can do." action={<div className="app-inline-actions"><StatusBadge value={user.status === "ACTIVE" ? "Active" : "Inactive"} />{canManage && <Button variant="secondary" onClick={() => { setRoleChoice(user.platformRoleId ? `custom:${user.platformRoleId}` : `std:${user.platformRole}`); setEditingRole(true); }}>Change role</Button>}{canManage && <Button variant="secondary" onClick={() => setConfirming("status")}>{user.status === "ACTIVE" ? "Deactivate" : "Reactivate"}</Button>}</div>}>
        <Facts rows={[["Name", user.fullName], ["Email", user.email], ["Role", user.customRoleName ?? PLATFORM_ROLE_LABELS[user.platformRole] ?? user.platformRole], ["Two-step sign-in", user.mfaRequired ? "Required" : "Not required"], ["Last signed in", day(user.lastLoginAt)], ["Added", day(user.createdAt)]]} />
      </Panel>
      <Panel title="Sign-in account" description="Use these if the person cannot sign in."
        action={canManage ? <div className="app-inline-actions"><Button variant="secondary" onClick={() => setConfirming("unlock")}>Unlock account</Button><Button variant="secondary" onClick={() => setConfirming("reset")}>Reset password</Button><Button variant="secondary" onClick={() => { setMfaError(""); setMfaOpen(true); }}>Reset two-step login</Button></div> : undefined}>
        {password
          ? null
          : <p className="app-note">Reset gives a new temporary password and stops the old one at once. Unlock lets someone who entered a wrong password too many times try again.</p>}
      </Panel>
      <PendingCredentials name={user.fullName} email={user.email} reloadKey={password}
        load={async () => (await platformUserService.showTemporaryPassword(user.platformUserId)).data.temporaryPassword} />
      <Modal isOpen={editingRole} onClose={() => setEditingRole(false)} title={`Change role: ${user.fullName}`} description="What they can do changes right away, without signing in again.">
        <div className="app-form">
          <label className="app-form-field">Platform role
            <select value={roleChoice} onChange={(e) => setRoleChoice(e.target.value)}><RoleOptions customRoles={roles} /></select>
          </label>
        </div>
        <footer className="app-modal__footer">
          <Button variant="secondary" onClick={() => setEditingRole(false)} disabled={busy}>Cancel</Button>
          <Button busy={busy} onClick={() => { setBusy(true); platformUserService.updatePlatformUser(user.platformUserId, roleChoicePayload(roleChoice)).then(() => { setEditingRole(false); setNotice({ tone: "success", text: "Role changed. It applies right away." }); void load(); }).catch((cause) => setNotice({ tone: "danger", text: readErrorMessage(cause, "Something went wrong. Try again.") })).finally(() => setBusy(false)); }}>Save role</Button>
        </footer>
      </Modal>
      <MfaResetDialog isOpen={mfaOpen} personName={user.fullName} busy={busy} error={mfaError}
        onConfirm={(reason) => { setBusy(true); platformUserService.resetMfa(user.platformUserId, reason).then(() => { setMfaOpen(false); setNotice({ tone: "success", text: "Two-step login reset. They set it up again at next sign-in." }); }).catch((cause) => setMfaError(readErrorMessage(cause, "Something went wrong. Try again."))).finally(() => setBusy(false)); }}
        onCancel={() => setMfaOpen(false)} />
      <ConfirmDialog isOpen={confirming === "status"} onClose={() => setConfirming(null)} onConfirm={() => void run()} busy={busy} title={user.status === "ACTIVE" ? "Deactivate this account?" : "Reactivate this account?"} message={user.status === "ACTIVE" ? "They are signed out and cannot sign in until reactivated." : "They can sign in again."} confirmLabel={user.status === "ACTIVE" ? "Deactivate" : "Reactivate"} confirmTone="primary" />
      <ConfirmDialog isOpen={confirming === "unlock"} onClose={() => setConfirming(null)} onConfirm={() => void run()} busy={busy} title="Unlock this account?" message="The person can try to sign in again." confirmLabel="Unlock" confirmTone="primary" />
      <ConfirmDialog isOpen={confirming === "reset"} onClose={() => setConfirming(null)} onConfirm={() => void run()} busy={busy} title="Reset this password?" message="A new temporary password is made. The current password stops working now." confirmLabel="Reset password" confirmTone="primary" />
    </Frame>
  );
}
