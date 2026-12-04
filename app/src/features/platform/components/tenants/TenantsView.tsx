import { useEffect, useLayoutEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { createPortal } from "react-dom";
import { useLocation, useNavigate, useParams } from "react-router-dom";
import { TenantDetailBody } from "../../pages/PlatformDetailPages";
import {
  Button,
  ConfirmDialog,
  MetricCard,
  Panel,
  StatusBadge,
  DataTable,
  SearchBox,
  Modal,
  Notice,
  SkeletonCard,
  SkeletonText,
} from "../../../../design-system/components";
import { ErrorState } from "../../../../components/feedback/ErrorState";
import { PageHeader } from "../../../../components/layout/PageHeader";

/** E1-S7: whole days left in a trial (0 once it has ended), or null when no end date is known. */
function trialDaysLeft(trialEndsAt?: string): number | null {
  if (!trialEndsAt) return null;
  const ms = new Date(trialEndsAt).getTime() - Date.now();
  return ms <= 0 ? 0 : Math.ceil(ms / 86_400_000);
}

function RowMenu({ tenantName, children }: { tenantName?: string; children: React.ReactNode }) {
  const [open, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const [menuPosition, setMenuPosition] = useState<React.CSSProperties>({
    position: "fixed",
    top: 8,
    left: 8,
    visibility: "hidden",
  });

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

  useLayoutEffect(() => {
    if (!open) return;
    const updatePosition = () => {
      const trigger = triggerRef.current;
      const menu = menuRef.current;
      if (!trigger || !menu) return;
      const rect = trigger.getBoundingClientRect();
      const viewportPadding = 8;
      const below = Math.max(0, window.innerHeight - rect.bottom - viewportPadding);
      const above = Math.max(0, rect.top - viewportPadding);
      const openAbove = below < Math.min(menu.scrollHeight, 220) && above > below;
      const available = openAbove ? above : below;
      const maxHeight = Math.max(64, available);
      const height = Math.min(menu.scrollHeight, maxHeight);
      const width = Math.max(140, menu.offsetWidth);
      const top = openAbove
        ? Math.max(viewportPadding, rect.top - height - 4)
        : Math.min(rect.bottom + 4, window.innerHeight - height - viewportPadding);
      const left = Math.max(viewportPadding, Math.min(rect.right - width, window.innerWidth - width - viewportPadding));
      setMenuPosition({
        position: "fixed",
        top,
        left,
        maxHeight,
        maxWidth: "calc(100vw - 16px)",
        overflowY: "auto",
        zIndex: 10000,
        visibility: "visible",
      });
    };
    updatePosition();
    window.addEventListener("resize", updatePosition);
    window.addEventListener("scroll", updatePosition, true);
    return () => {
      window.removeEventListener("resize", updatePosition);
      window.removeEventListener("scroll", updatePosition, true);
    };
  }, [open]);

  useEffect(() => {
    if (open && menuRef.current) {
      const items = menuRef.current.querySelectorAll<HTMLButtonElement>('[role="menuitem"]');
      if (items.length > 0) items[0].focus();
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

    const items = menuRef.current
      ? Array.from(menuRef.current.querySelectorAll<HTMLButtonElement>('[role="menuitem"]'))
      : [];
    if (items.length === 0) return;
    const activeIndex = items.indexOf(document.activeElement as HTMLButtonElement);

    if (e.key === "ArrowDown") {
      e.preventDefault();
      const nextIndex = activeIndex < items.length - 1 ? activeIndex + 1 : 0;
      items[nextIndex]?.focus();
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      const prevIndex = activeIndex > 0 ? activeIndex - 1 : items.length - 1;
      items[prevIndex]?.focus();
    } else if (e.key === "Home") {
      e.preventDefault();
      items[0]?.focus();
    } else if (e.key === "End") {
      e.preventDefault();
      items[items.length - 1]?.focus();
    } else if (e.key === "Tab") {
      setOpen(false);
    }
  };

  const closeMenu = () => {
    setOpen(false);
    triggerRef.current?.focus();
  };

  return (
    <div onKeyDown={handleKeyDown} style={{ position: "relative", display: "inline-block" }}>
      <Button
        ref={triggerRef}
        type="button"
        variant="secondary"
        size="sm"
        onClick={() => setOpen((v) => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={tenantName ? `Tenant actions for ${tenantName}` : "Tenant actions"}
      >
        ⋯
      </Button>
      {open && typeof document !== "undefined" && createPortal(
        <div
          ref={menuRef}
          role="menu"
          className="app-row-menu__dropdown"
          aria-label={tenantName ? `Tenant actions for ${tenantName}` : "Tenant actions"}
          style={{
            ...menuPosition,
            background: "var(--color-bg-surface)",
            border: "1px solid var(--color-border-divider)",
            borderRadius: "var(--radius-md)",
            boxShadow: "var(--elevation-2)",
            minWidth: "140px",
            maxWidth: "calc(100vw - 32px)",
            padding: "var(--space-1) 0",
          }}
          onClick={closeMenu}
          onKeyDown={handleKeyDown}
        >
          {children}
        </div>,
        document.body,
      )}
    </div>
  );
}

function MenuAction({ onClick, children }: { onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      role="menuitem"
      onClick={onClick}
      style={{
        display: "block", width: "100%", textAlign: "left",
        padding: "var(--space-2) var(--space-3)", background: "none", border: "none", cursor: "pointer",
        fontSize: "var(--fs-body)", color: "var(--color-text)",
      }}
      onMouseEnter={(e) => { (e.currentTarget as HTMLButtonElement).style.background = "var(--color-bg-subtle)"; }}
      onMouseLeave={(e) => { (e.currentTarget as HTMLButtonElement).style.background = "none"; }}
    >
      {children}
    </button>
  );
}
import type { Tenant } from "../common/types";
import {
  platformTenantService,
  type PlanItem,
  type TenantType,
  type IsolationMode,
  type FirstUserRole,
  type TenantActivationPaymentOption,
  type TenantActivationReadiness,
} from "../../api/platformTenantService";
import { usePlatformAccess } from "../../platformAccess";
import { CreateTenantModal, planForType, type CreateTenantDraft } from "./CreateTenantModal";
import { TenantCredentialsNotice, type CreatedTenantCredentials } from "./TenantCredentialsNotice";
import { ActivateTenantModal } from "./ActivateTenantModal";
import { SuspendTenantModal, ArchiveTenantModal } from "./TenantLifecycleModals";
import { TenantSettingsModal, type TenantPlanLimits, type TenantSettingsDraft } from "./TenantSettingsModal";
import { TenantDataProtectionModal } from "./TenantDataProtectionModal";
import { TenantUsageModal } from "./TenantUsageModal";
import { TenantSetupModal } from "./TenantSetupModal";
import { TenantBrandingModal } from "./TenantBrandingModal";
import { EntitlementEditor } from "../entitlements/EntitlementEditor";
import { tenantLoginAddress } from "./tenantAddress";

export interface EnquiryPrefill {
  institutionName: string;
  institutionType?: string | null;
  contactName?: string;
  contactEmail?: string;
  contactPhone?: string | null;
}

function enquiryToDraft(e: EnquiryPrefill): Partial<CreateTenantDraft> {
  const kind = (e.institutionType ?? "").toLowerCase();
  const tenantType: TenantType = kind.includes("univ")
    ? "UNIVERSITY_GROUP"
    : kind.includes("college")
      ? "STANDALONE_COLLEGE"
      : "STANDALONE_SCHOOL";
  const subdomain = e.institutionName
    .toLowerCase()
    .replace(/[^a-z0-9]/g, "-")
    .replace(/-+/g, "-")
    .replace(/^-|-$/g, "");
  return {
    tenantName: e.institutionName,
    tenantType,
    subdomain,
    firstAdminName: e.contactName ?? "",
    firstAdminEmail: e.contactEmail ?? "",
    firstAdminMobile: e.contactPhone ?? "",
  };
}

export function TenantsView() {
  const { can, role: platformRole } = usePlatformAccess();
  const canViewUsage = can("USAGE_COUNTS_VIEW");
  const canViewCompliance = can("TENANT_EXPORT_REQUEST") || can("TENANT_SETTINGS");
  const canActivate = can("TENANT_ACTIVATE");
  const canManageLifecycle = can("TENANT_SUSPEND_ARCHIVE");
  const canEditSettings = can("TENANT_SETTINGS");
  const canCreate = can("TENANT_CREATE");
  const location = useLocation();
  const { tenantId: detailId } = useParams();
  const navigate = useNavigate();
  // E1-S3: going above the plan's limits is the Product Owner's decision only.
  const [settingsPlan, setSettingsPlan] = useState<TenantPlanLimits | null>(null);
  // E1-S2: the tenant whose setup steps are open.
  const [setupTarget, setSetupTarget] = useState<Tenant | null>(null);
  // E1-S4: the tenant whose branding is open.
  const [brandingTarget, setBrandingTarget] = useState<Tenant | null>(null);
  // E2-S2: the tenant whose module and feature switches are open.
  const [featuresTarget, setFeaturesTarget] = useState<Tenant | null>(null);
  const [tenants, setTenants] = useState<Tenant[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState("");
  const [plansError, setPlansError] = useState("");
  const [plans, setPlans] = useState<PlanItem[]>([]);
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState("All");
  const [showCreate, setShowCreate] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState("");
  const [message, setMessage] = useState("");
  const [createdCredentials, setCreatedCredentials] = useState<CreatedTenantCredentials | null>(null);

  const [showActivate, setShowActivate] = useState(false);
  const [selectedTenant, setSelectedTenant] = useState<Tenant | null>(null);
  const [activationReadiness, setActivationReadiness] = useState<TenantActivationReadiness | null>(null);
  const [activationReadinessLoading, setActivationReadinessLoading] = useState(false);
  const [activationReadinessError, setActivationReadinessError] = useState("");
  const [activationPayments, setActivationPayments] = useState<TenantActivationPaymentOption[]>([]);
  const [activationPaymentsLoading, setActivationPaymentsLoading] = useState(false);
  const [activationPaymentsError, setActivationPaymentsError] = useState("");
  const [selectedInvoiceId, setSelectedInvoiceId] = useState("");
  const [activateNote, setActivateNote] = useState("");
  const [activating, setActivating] = useState(false);
  const [activateError, setActivateError] = useState("");

  const [showSuspend, setShowSuspend] = useState(false);
  const [suspendReason, setSuspendReason] = useState("");
  const [suspending, setSuspending] = useState(false);
  const [suspendError, setSuspendError] = useState("");

  const [showArchive, setShowArchive] = useState(false);
  const [archiveReason, setArchiveReason] = useState("");
  const [archiving, setArchiving] = useState(false);

  const [showSettings, setShowSettings] = useState(false);
  const [showPlanChange, setShowPlanChange] = useState(false);
  const [planChangePlanId, setPlanChangePlanId] = useState("");
  const [planChangeEffective, setPlanChangeEffective] = useState<"NOW" | "RENEWAL">("RENEWAL");
  const [planChangeKey, setPlanChangeKey] = useState("");
  const [planChangeError, setPlanChangeError] = useState("");
  const [changingPlan, setChangingPlan] = useState(false);
  const [showDataProtection, setShowDataProtection] = useState(false);
  const [showUsage, setShowUsage] = useState(false);
  const [settingsDraft, setSettingsDraft] = useState<TenantSettingsDraft>({
    timeZone: "Asia/Kolkata",
    dataRegion: "IN",
    analyticsOptOut: false,
    customDomain: "",
    userLimit: 1000,
    storageLimitGb: 50,
  });
  const [loadingSettings, setLoadingSettings] = useState(false);
  const [savingSettings, setSavingSettings] = useState(false);
  const [settingsError, setSettingsError] = useState("");
  const [passwordResetTenant, setPasswordResetTenant] = useState<Tenant | null>(null);
  const [resettingPassword, setResettingPassword] = useState(false);
  const [resetPasswordError, setResetPasswordError] = useState("");

  const planChangeCurrentPlan = plans.find((plan) => plan.planId === selectedTenant?.planId);
  const planChangeTargetPlan = plans.find((plan) => plan.planId === planChangePlanId);
  const planChangeRequiresRenewal = planChangeCurrentPlan?.pricingEngineVersion === "V2"
    || planChangeTargetPlan?.pricingEngineVersion === "V2";

  const [draft, setDraft] = useState<CreateTenantDraft>({
    tenantName: "",
    tenantType: "STANDALONE_SCHOOL" as TenantType,
    planId: "",
    subdomain: "",
    isolationMode: "SHARED" as IsolationMode,
    firstUserRole: "ADMIN" as FirstUserRole,
    firstAdminName: "",
    firstAdminEmail: "",
    firstAdminMobile: "",
    firstAdminNationalIdLast4: "",
    retentionMonths: "",
    backupRetentionDays: "",
  });

  const loadTenants = async () => {
    setLoading(true);
    setLoadError("");
    try {
      const res = await platformTenantService.getTenants();
      const items = Array.isArray(res?.data?.items) ? res.data.items : [];
      setTenants(items.map((t) => ({
        id: t.tenantId,
        name: t.tenantName,
        type:
          t.tenantType === "STANDALONE_SCHOOL"
            ? "School"
            : t.tenantType === "STANDALONE_COLLEGE"
              ? "College"
              : "University",
        plan: t.planName,
        planId: t.planId,
        // E1-S2: CREATED means setup has not finished (it was wrongly shown as "Suspended").
        status: t.state === "ACTIVE" ? "Active" : t.state === "TRIAL" ? "Trial" : t.state === "ARCHIVED" ? "Archived"
          : t.state === "CREATED" ? "Setup failed" : "Suspended",
        subdomain: t.subdomain,
        trialEndsAt: t.trialEndsAt,
        gates: t.state === "TRIAL" ? 1 : 0,
        updated: t.createdAt ? new Date(t.createdAt).toLocaleDateString() : "Just now",
        suspendedAt: t.suspendedAt,
        archivedAt: t.archivedAt,
        rowVersion: t.rowVersion,
      })));
    } catch (err: unknown) {
      setLoadError(err instanceof Error ? err.message : "Unable to load tenants. Please retry.");
    } finally {
      setLoading(false);
    }
  };

  const loadPlans = async () => {
    setPlansError("");
    try {
      const res = await platformTenantService.getPlans();
      const availablePlans = Array.isArray(res?.data) ? res.data : [];
      setPlans(availablePlans);
      if (availablePlans.length > 0) {
        setDraft((prev) => ({ ...prev, planId: prev.planId || planForType(availablePlans, prev.tenantType)?.planId || availablePlans[0].planId }));
      }
    } catch (err: unknown) {
      setPlansError(err instanceof Error ? err.message : "Unable to load subscription plans. Please retry.");
    }
  };

  useEffect(() => {
    void loadTenants();
    void loadPlans();
  }, []);

  useEffect(() => {
    if (!showActivate || !selectedTenant) return;
    let cancelled = false;
    setActivationPayments([]);
    setActivationPaymentsLoading(true);
    setActivationPaymentsError("");
    platformTenantService.listActivationPayments(selectedTenant.id)
      .then((response) => {
        if (!cancelled) {
          setActivationPayments(Array.isArray(response.data) ? response.data : []);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setActivationPaymentsError("Unable to load verified paid invoices. Close and reopen this dialog to retry.");
        }
      })
      .finally(() => {
        if (!cancelled) setActivationPaymentsLoading(false);
      });
    setActivationReadiness(null);
    setActivationReadinessLoading(true);
    setActivationReadinessError("");
    platformTenantService.getActivationReadiness(selectedTenant.id)
      .then((response) => {
        if (!cancelled) setActivationReadiness(response.data);
      })
      .catch(() => {
        if (!cancelled) {
          setActivationReadinessError("Unable to check statutory go-live readiness. Close and reopen this dialog to retry.");
        }
      })
      .finally(() => {
        if (!cancelled) setActivationReadinessLoading(false);
      });
    return () => { cancelled = true; };
  }, [showActivate, selectedTenant?.id]);

  const handleNameChange = (name: string) => {
    const slug = name
      .toLowerCase()
      .replace(/[^a-z0-9]/g, "-")
      .replace(/-+/g, "-")
      .replace(/^-|-$/g, "");
    setDraft((prev) => ({
      ...prev,
      tenantName: name,
      subdomain:
        prev.subdomain === "" ||
        prev.subdomain ===
          prev.tenantName
            .toLowerCase()
            .replace(/[^a-z0-9]/g, "-")
            .replace(/-+/g, "-")
            .replace(/^-|-$/g, "")
          ? slug
          : prev.subdomain,
    }));
  };

  const buildEmptyDraft = (): CreateTenantDraft => ({
    tenantName: "",
    tenantType: "STANDALONE_SCHOOL",
    planId: planForType(plans, "STANDALONE_SCHOOL")?.planId ?? plans[0]?.planId ?? "",
    subdomain: "",
    isolationMode: "SHARED",
    firstUserRole: "ADMIN",
    firstAdminName: "",
    firstAdminEmail: "",
    firstAdminMobile: "",
    firstAdminNationalIdLast4: "",
    retentionMonths: "",
    backupRetentionDays: "",
  });

  const closeCreate = () => {
    setShowCreate(false);
    setCreateError("");
    setDraft(buildEmptyDraft());
  };

  // "Convert to tenant" from Landing & leads: the enquiry arrives in router state (never in the URL).
  // We only pre-fill the form and open it; the user still reviews and saves.
  useEffect(() => {
    const incoming = (location.state as { fromEnquiry?: EnquiryPrefill } | null)?.fromEnquiry;
    if (!incoming) return;
    navigate(location.pathname, { replace: true, state: null });
    if (!canCreate) return;
    setMessage("");
    setCreateError("");
    const prefill = { ...buildEmptyDraft(), ...enquiryToDraft(incoming) };
    setDraft({ ...prefill, planId: planForType(plans, prefill.tenantType)?.planId ?? prefill.planId });
    setShowCreate(true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [location.state]);

  // Ref (not state) so a double-click cannot start a second request before the first re-render.
  const createInFlight = useRef(false);

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (createInFlight.current) return;
    setCreateError("");
    setMessage("");
    const subdomainValue = draft.subdomain.trim();
    if (draft.tenantName.trim().length < 2 || draft.tenantName.trim().length > 200) {
      setCreateError("Institution name: enter between 2 and 200 characters.");
      return;
    }
    if (!/^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$/.test(subdomainValue)) {
      setCreateError("Assigned subdomain: use 2 to 63 lowercase letters, numbers or hyphens. It cannot start or end with a hyphen.");
      return;
    }
    if (draft.retentionMonths === "" || draft.retentionMonths < 1 || draft.retentionMonths > 240) {
      setCreateError("Enter data retention between 1 and 240 months.");
      return;
    }
    if (draft.backupRetentionDays === "" || draft.backupRetentionDays < 7 || draft.backupRetentionDays > 3650) {
      setCreateError("Enter backup retention between 7 and 3650 days.");
      return;
    }
    const selectedPlanId = draft.planId || plans[0]?.planId;
    if (!selectedPlanId) {
      setCreateError("No subscription plan is available. Create or enable a plan before creating a tenant.");
      return;
    }
    createInFlight.current = true;
    setCreating(true);

    try {
      const response = await platformTenantService.createTenant({
        tenantName: draft.tenantName,
        tenantType: draft.tenantType,
        planId: selectedPlanId,
        subdomain: draft.subdomain,
        isolationMode: draft.isolationMode,
        firstUserRole: draft.firstUserRole,
        firstAdminName: draft.firstAdminName,
        firstAdminEmail: draft.firstAdminEmail,
        firstAdminMobile: draft.firstAdminMobile ? draft.firstAdminMobile : undefined,
        firstAdminNationalIdLast4: draft.firstAdminNationalIdLast4 ? draft.firstAdminNationalIdLast4 : undefined,
        retentionMonths: draft.retentionMonths,
        backupRetentionDays: draft.backupRetentionDays,
      });

      const newTenant = response.data;
      const loginAddress = tenantLoginAddress(newTenant.subdomain, window.location);
      setMessage(`Tenant "${newTenant.tenantName}" created successfully in TRIAL state.`);
      setCreatedCredentials(
        newTenant.firstAdminTemporaryPassword
          ? {
              tenantName: newTenant.tenantName,
              adminEmail: newTenant.firstAdminEmail ?? draft.firstAdminEmail,
              loginAddress,
              temporaryPassword: newTenant.firstAdminTemporaryPassword,
            }
          : null,
      );
      closeCreate();
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { response?: { data?: { error?: string; fieldErrors?: Record<string, string> } }; message?: string };
      // Bean-validation failures arrive as a generic "Validation failed" plus per-field messages; show those instead.
      const fieldMessages = Object.values(e.response?.data?.fieldErrors ?? {}).filter(Boolean);
      const errDetail = fieldMessages.length > 0
        ? fieldMessages.join(" ")
        : e.response?.data?.error || e.message || "Failed to create tenant";
      setCreateError(errDetail);
    } finally {
      createInFlight.current = false;
      setCreating(false);
    }
  };

  const handleOpenActivate = (tenant: Tenant) => {
    setSelectedTenant(tenant);
    setSelectedInvoiceId("");
    setActivationReadiness(null);
    setActivationReadinessError("");
    setActivationPayments([]);
    setActivationPaymentsError("");
    setActivateNote("");
    setActivateError("");
    setShowActivate(true);
  };

  const handleConfirmActivate = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!selectedTenant) return;
    if (!activationReadiness?.ready) {
      setActivateError("Resolve all listed activation blockers and refresh readiness before continuing.");
      return;
    }
    if (!selectedInvoiceId) {
      setActivateError("Select a verified paid invoice before activating this tenant.");
      return;
    }
    setActivating(true);
    setActivateError("");
    try {
      await platformTenantService.activateTenant(selectedTenant.id, {
        invoiceId: selectedInvoiceId,
        note: activateNote.trim() || undefined,
      }, selectedTenant.rowVersion);
      setMessage(`Tenant "${selectedTenant.name}" activated successfully.`);
      setShowActivate(false);
      setTenants((prev) =>
        prev.map((t) => (t.id === selectedTenant.id ? { ...t, status: "Active" as const, gates: 0 } : t))
      );
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { response?: { data?: { code?: string } } };
      const code = e.response?.data?.code;
      const messages: Record<string, string> = {
        PAYMENT_REQUIRED: "Select a verified paid invoice before activating this tenant.",
        PAYMENT_NOT_ELIGIBLE: "The selected invoice is no longer eligible for activation. Refresh the payment list and select a current paid invoice.",
        GO_LIVE_BLOCKED: "Activation is blocked by statutory go-live requirements. Review the blocker details and complete the required institution setup before retrying.",
      };
      setActivateError((code && messages[code]) || "Unable to activate this tenant. Refresh the payment list and try again.");
    } finally {
      setActivating(false);
    }
  };

  const handleOpenSuspend = (tenant: Tenant) => {
    setSelectedTenant(tenant);
    setSuspendReason("");
    setSuspendError("");
    setShowSuspend(true);
  };

  const handleConfirmSuspend = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!selectedTenant) return;
    const reason = suspendReason.trim();
    if (!reason) {
      setSuspendError("Enter a reason for suspending this tenant. Spaces alone are not a reason.");
      return;
    }
    setSuspendError("");
    setSuspending(true);
    try {
      await platformTenantService.suspendTenant(selectedTenant.id, reason, selectedTenant.rowVersion);
      setMessage(`Tenant "${selectedTenant.name}" has been SUSPENDED.`);
      setShowSuspend(false);
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { response?: { data?: { error?: string } }; message?: string };
      // Shown inside the suspend dialog so the user sees why nothing happened.
      setSuspendError(e.response?.data?.error || e.message || "Unable to suspend this tenant. Please try again.");
    } finally {
      setSuspending(false);
    }
  };

  const handleOpenArchive = (tenant: Tenant) => {
    setSelectedTenant(tenant);
    setArchiveReason("");
    setShowArchive(true);
  };

  const handleConfirmArchive = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!selectedTenant) return;
    setArchiving(true);
    try {
      await platformTenantService.archiveTenant(selectedTenant.id, archiveReason.trim() || undefined, selectedTenant.rowVersion);
      setMessage(`Tenant "${selectedTenant.name}" has been ARCHIVED.`);
      setShowArchive(false);
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { response?: { data?: { error?: string } }; message?: string };
      setCreateError(e.response?.data?.error || e.message || "Failed to archive tenant");
    } finally {
      setArchiving(false);
    }
  };

  const [reactivateTarget, setReactivateTarget] = useState<Tenant | null>(null);
  const [reactivating, setReactivating] = useState(false);

  const handleConfirmReactivate = async () => {
    if (!reactivateTarget) return;
    setReactivating(true);
    try {
      await platformTenantService.reactivateTenant(reactivateTarget.id);
      setMessage(`Tenant "${reactivateTarget.name}" reactivated to ACTIVE state.`);
      setReactivateTarget(null);
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { message?: string };
      setMessage(`Failed to reactivate tenant: ${e.message}`);
    } finally {
      setReactivating(false);
    }
  };

  const handleOpenPlanChange = (tenant: Tenant) => {
    setSelectedTenant(tenant);
    setPlanChangePlanId(plans.find((plan) => plan.status === "ACTIVE" && plan.planId !== tenant.planId)?.planId ?? "");
    setPlanChangeEffective("RENEWAL");
    setPlanChangeKey(crypto.randomUUID());
    setPlanChangeError("");
    setShowPlanChange(true);
  };

  const handlePlanChangeSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!selectedTenant || !planChangePlanId) return;
    setChangingPlan(true);
    setPlanChangeError("");
    try {
      const result = await platformTenantService.changeTenantPlan(selectedTenant.id, {
        planId: planChangePlanId,
        effective: planChangeEffective,
      }, planChangeKey);
      setMessage(result.data.prorationInvoice
        ? `Plan upgraded for ${selectedTenant.name}; pro-rata draft invoice ${result.data.prorationInvoice.invoiceNumber} created.`
        : `Plan change for ${selectedTenant.name} scheduled for renewal.`);
      setShowPlanChange(false);
      void loadTenants();
    } catch (err: unknown) {
      setPlanChangeError(err instanceof Error ? err.message : "Unable to change tenant plan.");
    } finally {
      setChangingPlan(false);
    }
  };

  const handleOpenSettings = async (tenant: Tenant) => {
    setSelectedTenant(tenant);
    setShowSettings(true);
    setLoadingSettings(true);
    setSettingsError("");
    try {
      const res = await platformTenantService.getTenantSettings(tenant.id);
      if (res?.data) {
        setSettingsDraft({
          timeZone: res.data.timeZone || "Asia/Kolkata",
          dataRegion: res.data.dataRegion || "IN",
          analyticsOptOut: Boolean(res.data.analyticsOptOut),
          customDomain: res.data.customDomain || "",
          userLimit: res.data.userLimit || 1000,
          storageLimitGb: res.data.storageLimitGb || 50,
          smsLimit: res.data.smsLimit,
          apiLimit: res.data.apiLimit,
        });
        setSettingsPlan({
          userLimit: res.data.planUserLimit ?? null,
          storageLimitGb: res.data.planStorageLimitGb ?? null,
          customDomainAllowed: Boolean(res.data.customDomainAllowed),
          currentUserLimit: res.data.userLimit ?? null,
          currentStorageLimitGb: res.data.storageLimitGb ?? null,
          currentCustomDomain: res.data.customDomain ?? "",
        });
      }
    } catch {
      setSettingsError("Could not load current settings.");
    } finally {
      setLoadingSettings(false);
    }
  };

  const handleSaveSettings = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!selectedTenant) return;
    setSavingSettings(true);
    setSettingsError("");
    try {
      await platformTenantService.updateTenantSettings(selectedTenant.id, {
        timeZone: settingsDraft.timeZone,
        dataRegion: settingsDraft.dataRegion,
        analyticsOptOut: settingsDraft.analyticsOptOut,
        customDomain: settingsDraft.customDomain.trim() || undefined,
        userLimit: Number(settingsDraft.userLimit),
        storageLimitGb: Number(settingsDraft.storageLimitGb),
        smsLimit: settingsDraft.smsLimit,
        apiLimit: settingsDraft.apiLimit,
      });
      setMessage(`Settings updated for tenant "${selectedTenant.name}".`);
      setShowSettings(false);
      void loadTenants();
    } catch (err: unknown) {
      const e = err as { response?: { data?: { error?: string } }; message?: string };
      setSettingsError(e.response?.data?.error || e.message || "Failed to update tenant settings");
    } finally {
      setSavingSettings(false);
    }
  };

  const handleConfirmResetPassword = async () => {
    if (!passwordResetTenant) return;
    setResettingPassword(true);
    setResetPasswordError("");
    try {
      const res = await platformTenantService.resetFirstAdminPassword(passwordResetTenant.id);
      const target = passwordResetTenant;
      setPasswordResetTenant(null);
      setMessage(`New temporary password generated for ${target.name}. The administrator account is also unlocked.`);
      setCreatedCredentials({
        tenantName: target.name,
        adminEmail: res.data.adminEmail,
        loginAddress: tenantLoginAddress(target.subdomain || "", window.location),
        temporaryPassword: res.data.temporaryPassword,
      });
    } catch (err: unknown) {
      const e = err as { response?: { data?: { message?: string; error?: string } }; message?: string };
      setResetPasswordError(e.response?.data?.message || e.response?.data?.error || e.message || "Failed to reset administrator password.");
    } finally {
      setResettingPassword(false);
    }
  };

  const detail = detailId ? tenants.find((item) => item.id === detailId) : undefined;
  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return tenants.filter(
      (t) =>
        (status === "All" || t.status === status) &&
        (needle === "" ||
          [t.name, t.id, t.type, t.subdomain ?? ""].some((field) => field.toLowerCase().includes(needle)))
    );
  }, [tenants, status, query]);

  const renderActions = (tenant: Tenant, asButtons = false) => {
    const Act = asButtons
      ? ({ onClick, children }: { onClick: () => void; children: React.ReactNode }) => <Button size="sm" variant="secondary" onClick={onClick}>{children}</Button>
      : MenuAction;
    const items = (
      <>
        {canEditSettings && tenant.status === "Active" && (
          <Act onClick={() => handleOpenPlanChange(tenant)}>Change plan</Act>
        )}
        {canEditSettings && (
          <Act onClick={() => handleOpenSettings(tenant)}>Settings</Act>
        )}
        {canEditSettings && (
          <Act onClick={() => setBrandingTarget(tenant)}>Branding</Act>
        )}
        {can("FEATURE_TOGGLE") && (
          <Act onClick={() => setFeaturesTarget(tenant)}>Features</Act>
        )}
        {canViewUsage && <Act onClick={() => { setSelectedTenant(tenant); setShowUsage(true); }}>Usage</Act>}
        {canViewCompliance && <Act onClick={() => { setSelectedTenant(tenant); setShowDataProtection(true); }}>Compliance</Act>}
        {canEditSettings && tenant.status !== "Archived" && (
          <Act onClick={() => { setPasswordResetTenant(tenant); setResetPasswordError(""); }}>
            Reset admin password
          </Act>
        )}
        </>
    );
    return (
    <div style={{ display: "flex", flexWrap: "wrap", gap: "var(--space-1)", alignItems: "center", minWidth: 0 }}>
      {tenant.status === "Setup failed" && (canCreate || canEditSettings) && (
        <Button size="sm" variant="secondary" onClick={() => setSetupTarget(tenant)}>Setup</Button>
      )}
      {canActivate && tenant.status === "Trial" && (
        <Button size="sm" variant="secondary" onClick={() => handleOpenActivate(tenant)}>Activate</Button>
      )}
      {canManageLifecycle && tenant.status === "Active" && (
        <Button size="sm" variant="secondary" onClick={() => handleOpenSuspend(tenant)}>Suspend</Button>
      )}
      {canManageLifecycle && (tenant.status === "Suspended" || tenant.status === "Archived") && (
        <>
          <Button size="sm" variant="secondary" onClick={() => setReactivateTarget(tenant)}>Reactivate</Button>
          {tenant.status === "Suspended" && <Button size="sm" variant="secondary" onClick={() => handleOpenArchive(tenant)}>Archive</Button>}
        </>
      )}
      {!asButtons && <RowMenu tenantName={tenant.name}>{items}</RowMenu>}
    </div>
    );
  };

  return (
    <div className="app-page">
      <PageHeader
        title={detail ? detail.name : "Tenants"}
        description={detail ? `${detail.type} · ${detail.subdomain ?? ""}` : "Create and manage the institutions on the platform. Follow each one through the steps needed before it goes live."}
        actions={detail ? <>{renderActions(detail, true)}<Button variant="secondary" onClick={() => navigate("/platform/tenants")}>Back to institutions</Button></> :
          <Button
            onClick={() => {
              setMessage("");
              setCreateError("");
              setShowCreate(true);
            }}
          >
            Create trial tenant
          </Button>
        }
      />
      {createdCredentials && (
        <TenantCredentialsNotice credentials={createdCredentials} onDismiss={() => setCreatedCredentials(null)} />
      )}
      {loadError && (
        <ErrorState
          message={loadError}
          action={<Button variant="secondary" onClick={() => void loadTenants()}>Retry tenant list</Button>}
        />
      )}
      {plansError && (
        <ErrorState
          message={plansError}
          action={<Button variant="secondary" onClick={() => void loadPlans()}>Retry plans</Button>}
        />
      )}
      {message && (
        <Notice popup tone="success" onDismiss={() => setMessage("")}>
          {message}
        </Notice>
      )}
      {detail && detailId ? <TenantDetailBody tenantId={detailId} reloadKey={tenants} slots={{
        overview: <div className="app-inline-actions">
          {canEditSettings && detail.status === "Active" && <Button variant="secondary" onClick={() => handleOpenPlanChange(detail)}>Change plan</Button>}
          {canEditSettings && <Button variant="secondary" onClick={() => handleOpenSettings(detail)}>Edit settings</Button>}
        </div>,
        address: canEditSettings ? <Button variant="secondary" onClick={() => handleOpenSettings(detail)}>Edit address and region</Button> : undefined,
        limits: canEditSettings ? <Button variant="secondary" onClick={() => handleOpenSettings(detail)}>Edit limits</Button> : undefined,
        admin: canEditSettings && detail.status !== "Archived" ? <Button variant="secondary" onClick={() => { setPasswordResetTenant(detail); setResetPasswordError(""); }}>Reset admin password</Button> : undefined,
        branding: canEditSettings ? <Button variant="secondary" onClick={() => setBrandingTarget(detail)}>Edit branding</Button> : undefined,
        features: can("FEATURE_TOGGLE") ? <Button variant="secondary" onClick={() => setFeaturesTarget(detail)}>Edit features</Button> : undefined,
        usage: canViewUsage ? <Button variant="secondary" onClick={() => { setSelectedTenant(detail); setShowUsage(true); }}>Usage history</Button> : undefined,
        compliance: canViewCompliance ? <Button variant="secondary" onClick={() => { setSelectedTenant(detail); setShowDataProtection(true); }}>Open compliance</Button> : undefined,
      }} /> : detailId ? <SkeletonCard><SkeletonText lines={4} /></SkeletonCard> : (
      <>
      <div className="kpi-grid">
        <MetricCard label="All tenants" value={tenants.length} note="Live and trial directory" mark="book" />
        <MetricCard
          label="Active"
          value={tenants.filter((t) => t.status === "Active").length}
          note="Live tenants"
          mark="check-circle"
        />
        <MetricCard
          label="In trial"
          value={tenants.filter((t) => t.status === "Trial").length}
          note="Activation gated"
          mark="clock"
        />
      </div>
      <Notice tone="info" style={{ marginBottom: "var(--space-4)" }}>
        <strong>How a new school goes live:</strong> 1. Create the school (it starts as a 30-day trial). 2. Record the plan payment and invoice. 3. The school's admin signs in and assigns the Principal's leave approver in Institutions. 4. Activate the school here.
      </Notice>
      <Panel
        title="Tenant register"
        description="List of all schools and colleges. Their academic records are not shown here."
      >
        <div style={{ display: "flex", gap: "var(--space-3)", flexWrap: "wrap", alignItems: "center", marginBottom: "var(--space-4)" }}>
          <div className="app-filter-tabs" role="tablist" aria-label="Filter tenants by status">
            {(["All", "Active", "Trial", "Suspended", "Archived"] as const).map((st) => {
              const count = st === "All" ? tenants.length : tenants.filter((t) => t.status === st).length;
              return (
                <button
                  key={st}
                  type="button"
                  role="tab"
                  aria-selected={status === st}
                  className={`app-filter-tab ${status === st ? "app-filter-tab--active" : ""}`}
                  onClick={() => setStatus(st)}
                >
                  {st} ({count})
                </button>
              );
            })}
          </div>
        </div>
        <div className="app-toolbar">
          <SearchBox value={query} onChange={setQuery} placeholder="Search by institution, subdomain or ID" />
          <label className="app-select-label" style={{ display: "none" }}>
            Status{" "}
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option>All</option>
              <option>Active</option>
              <option>Trial</option>
              <option>Suspended</option>
              <option>Archived</option>
            </select>
          </label>
        </div>
        {loadError && tenants.length === 0 ? (
          <p className="app-empty-inline">Tenant data is unavailable until the request succeeds.</p>
        ) : (
          <DataTable
            headers={["Institution", "Type", "Plan", "Status", "Open gates", "Last updated", "Suspended at", "Archived at", "Action"]}
            loading={loading && tenants.length === 0}
            loadingLabel="Loading tenants"
            empty={!loading && !filtered.length}
          >
            {filtered.map((tenant) => (
              <tr key={tenant.id} tabIndex={0} aria-label={`Open ${tenant.name}`} style={{ cursor: "pointer" }}
                onClick={(event) => { if (!(event.target as HTMLElement).closest("a,button,summary,input,select,details")) navigate(`/platform/tenants/${tenant.id}`); }}
                onKeyDown={(event) => { if (event.key === "Enter" && event.target === event.currentTarget) navigate(`/platform/tenants/${tenant.id}`); }}>
                <td>
                  <strong>{tenant.name}</strong>
                  <small className="app-cell-sub">{tenant.id}</small>
                </td>
                <td>{tenant.type}</td>
                <td>{tenant.plan}</td>
                <td>
                  {/* E1-S7: a trial past its end date is read-only for its users. */}
                  <StatusBadge value={tenant.status === "Trial" && trialDaysLeft(tenant.trialEndsAt) === 0 ? "Trial ended" : tenant.status} />
                  {tenant.status === "Trial" && (trialDaysLeft(tenant.trialEndsAt) ?? 0) > 0 && (
                    <small className="app-cell-sub">{trialDaysLeft(tenant.trialEndsAt)} days left</small>
                  )}
                </td>
                <td>
                  {tenant.gates ? (
                    <StatusBadge value={`${tenant.gates} pending`} />
                  ) : (
                    <StatusBadge value="Complete" />
                  )}
                </td>
                <td>{tenant.updated}</td>
                <td>{tenant.suspendedAt ? new Date(tenant.suspendedAt).toLocaleString() : "—"}</td>
                <td>{tenant.archivedAt ? new Date(tenant.archivedAt).toLocaleString() : "—"}</td>
                <td>
                  {renderActions(tenant)}
                </td>
              </tr>
            ))}
          </DataTable>
        )}
      </Panel>
      </>
      )}

      <CreateTenantModal
        isOpen={showCreate}
        onClose={closeCreate}
        onSubmit={submit}
        draft={draft}
        setDraft={setDraft}
        plans={plans}
        creating={creating}
        createError={createError}
        onNameChange={handleNameChange}
      />

      <ActivateTenantModal
        isOpen={showActivate}
        onClose={() => setShowActivate(false)}
        onSubmit={handleConfirmActivate}
        tenant={selectedTenant}
        activationReadiness={activationReadiness}
        activationReadinessLoading={activationReadinessLoading}
        activationReadinessError={activationReadinessError}
        paymentOptions={activationPayments}
        paymentOptionsLoading={activationPaymentsLoading}
        paymentOptionsError={activationPaymentsError}
        selectedInvoiceId={selectedInvoiceId}
        setSelectedInvoiceId={setSelectedInvoiceId}
        activateNote={activateNote}
        setActivateNote={setActivateNote}
        activating={activating}
        activateError={activateError}
      />

      <SuspendTenantModal
        isOpen={showSuspend}
        onClose={() => setShowSuspend(false)}
        onSubmit={handleConfirmSuspend}
        tenant={selectedTenant}
        suspendReason={suspendReason}
        setSuspendReason={setSuspendReason}
        suspending={suspending}
        error={suspendError}
      />

      <ArchiveTenantModal
        isOpen={showArchive}
        onClose={() => setShowArchive(false)}
        onSubmit={handleConfirmArchive}
        tenant={selectedTenant}
        archiveReason={archiveReason}
        setArchiveReason={setArchiveReason}
        archiving={archiving}
      />

      <Modal isOpen={showPlanChange} onClose={() => setShowPlanChange(false)} kicker="SUBSCRIPTION"
        title={`Change plan · ${selectedTenant?.name ?? "Tenant"}`}
        titleId="tenant-plan-change-title"
        description={planChangeRequiresRenewal
          ? "V2 subscription changes are scheduled for renewal so the new pricing and active-enrolment snapshot apply to the full term."
          : "Immediate legacy upgrades create a pro-rata draft invoice. Downgrades should be scheduled for renewal."}
        size="md">
        <form onSubmit={handlePlanChangeSubmit} style={{ display: "flex", flexDirection: "column", gap: "var(--space-4)" }}>
          <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: "var(--space-3)", padding: "var(--space-3)", background: "var(--color-bg-subtle)", borderRadius: "var(--radius-md)", border: "1px solid var(--color-border-divider)" }}>
            <div>
              <span style={{ fontSize: "11px", textTransform: "uppercase", letterSpacing: "0.04em", color: "var(--color-text-muted)" }}>Current Plan</span>
              <strong style={{ display: "block", fontSize: "var(--fs-body)", color: "var(--color-text)", marginTop: "var(--space-1)" }}>{selectedTenant?.plan ?? "—"}</strong>
            </div>
            <div>
              <span style={{ fontSize: "11px", textTransform: "uppercase", letterSpacing: "0.04em", color: "var(--color-text-muted)" }}>Target Plan</span>
              <strong style={{ display: "block", fontSize: "var(--fs-body)", color: planChangePlanId ? "var(--color-action-primary)" : "var(--color-text-muted)", marginTop: "var(--space-1)" }}>
                {plans.find((p) => p.planId === planChangePlanId)?.planName ?? "Select below"}
              </strong>
            </div>
          </div>

          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <div className="eds-form-field">
              <label htmlFor="tenant-plan-change-plan" className="eds-label" style={{ fontWeight: "var(--fw-medium)", display: "block", marginBottom: "var(--space-1)" }}>
                New plan
              </label>
              <select id="tenant-plan-change-plan" value={planChangePlanId} onChange={(e) => {
                const nextPlanId = e.target.value;
                setPlanChangePlanId(nextPlanId);
                if (planChangeCurrentPlan?.pricingEngineVersion === "V2"
                  || plans.some((plan) => plan.planId === nextPlanId && plan.pricingEngineVersion === "V2")) {
                  setPlanChangeEffective("RENEWAL");
                }
              }} required
                style={{ width: "100%", padding: "var(--space-2) var(--space-3)", borderRadius: "var(--radius-md)", border: "1px solid var(--color-border-divider)", background: "var(--color-bg-surface)", color: "var(--color-text)", fontSize: "var(--fs-body-sm)" }}>
                <option value="">Select a plan</option>
                {plans.filter((plan) => plan.status === "ACTIVE" && plan.planId !== selectedTenant?.planId).map((plan) => (
                  <option key={plan.planId} value={plan.planId}>{plan.planName} · {plan.currencyCode} {plan.priceAmount.toLocaleString("en-IN")} · {plan.billingCycleMonths} months</option>
                ))}
              </select>
            </div>

            <div className="eds-form-field">
              <label htmlFor="tenant-plan-change-effective" className="eds-label" style={{ fontWeight: "var(--fw-medium)", display: "block", marginBottom: "var(--space-1)" }}>
                Effective schedule
              </label>
              <select id="tenant-plan-change-effective" value={planChangeEffective} onChange={(e) => setPlanChangeEffective(e.target.value as "NOW" | "RENEWAL")}
                style={{ width: "100%", padding: "var(--space-2) var(--space-3)", borderRadius: "var(--radius-md)", border: "1px solid var(--color-border-divider)", background: "var(--color-bg-surface)", color: "var(--color-text)", fontSize: "var(--fs-body-sm)" }}>
                <option value="RENEWAL">At next renewal (recommended for downgrades)</option>
                <option value="NOW" disabled={planChangeRequiresRenewal}>
                  Immediately (legacy upgrades only · creates pro-rata invoice)
                </option>
              </select>
            </div>
          </div>

          {planChangeRequiresRenewal && (
            <Notice tone="info">
              This plan uses V2 pricing. Immediate price changes are disabled to avoid an inaccurate pro-rata amount. The existing plan remains active until renewal; the next invoice uses the selected plan’s pricing.
            </Notice>
          )}

          {planChangeEffective === "NOW" && !planChangeRequiresRenewal && (
            <Notice tone="info">
              An immediate upgrade will generate a pro-rata draft invoice for the remaining term in the current billing cycle.
            </Notice>
          )}

          {planChangeError && <Notice tone="danger">{planChangeError}</Notice>}

          <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", marginTop: "var(--space-2)" }}>
            <Button variant="secondary" type="button" onClick={() => setShowPlanChange(false)}>Cancel</Button>
            <Button type="submit" busy={changingPlan} disabled={!planChangePlanId}>Save plan change</Button>
          </div>
        </form>
      </Modal>

      <TenantSettingsModal
        isOpen={showSettings}
        onClose={() => setShowSettings(false)}
        onSubmit={handleSaveSettings}
        tenant={selectedTenant}
        settingsDraft={settingsDraft}
        setSettingsDraft={setSettingsDraft}
        loadingSettings={loadingSettings}
        savingSettings={savingSettings}
        settingsError={settingsError}
        plan={settingsPlan}
        isProductOwner={platformRole === "PRODUCT_OWNER"}
      />

      <TenantDataProtectionModal
        isOpen={showDataProtection}
        onClose={() => setShowDataProtection(false)}
        tenant={selectedTenant}
      />

      {featuresTarget && (
        <EntitlementEditor
          isOpen
          target="tenant"
          targetId={featuresTarget.id}
          targetName={featuresTarget.name}
          isProductOwner={platformRole === "PRODUCT_OWNER"}
          onClose={() => setFeaturesTarget(null)}
          onSaved={(saved) => {
            setFeaturesTarget(null);
            setMessage(saved);
          }}
        />
      )}
      {brandingTarget && (
        <TenantBrandingModal
          isOpen
          tenantId={brandingTarget.id}
          tenantName={brandingTarget.name}
          onClose={() => setBrandingTarget(null)}
          onSaved={(saved) => {
            setBrandingTarget(null);
            setMessage(saved);
          }}
        />
      )}
      {setupTarget && (
        <TenantSetupModal
          isOpen
          tenantId={setupTarget.id}
          tenantName={setupTarget.name}
          canRetry={canCreate}
          onClose={() => setSetupTarget(null)}
          onRetried={(tenant) => {
            setSetupTarget(null);
            setMessage(`Setup of "${tenant.tenantName}" finished. It is now in TRIAL.`);
            setCreatedCredentials(
              tenant.firstAdminTemporaryPassword
                ? {
                    tenantName: tenant.tenantName,
                    adminEmail: tenant.firstAdminEmail ?? "",
                    loginAddress: tenantLoginAddress(tenant.subdomain, window.location),
                    temporaryPassword: tenant.firstAdminTemporaryPassword,
                  }
                : null,
            );
            void loadTenants();
          }}
        />
      )}
      <TenantUsageModal
        isOpen={showUsage}
        onClose={() => setShowUsage(false)}
        tenant={selectedTenant}
      />

      {passwordResetTenant && (
        <Modal
          isOpen
          onClose={() => { setPasswordResetTenant(null); setResetPasswordError(""); }}
          kicker="CREDENTIAL RE-ISSUE"
          title={`Reset admin password: ${passwordResetTenant.name}`}
          description="Makes a new temporary password for the school's main admin. The old password stops working straight away."
          size="sm"
          footer={
            <div style={{ display: "flex", justifyContent: "flex-end", gap: "var(--space-2)", width: "100%" }}>
              <Button
                variant="secondary"
                type="button"
                onClick={() => { setPasswordResetTenant(null); setResetPasswordError(""); }}
                disabled={resettingPassword}
              >
                Cancel
              </Button>
              <Button
                variant="primary"
                type="button"
                busy={resettingPassword}
                onClick={() => void handleConfirmResetPassword()}
              >
                {resettingPassword ? "Generating…" : "Generate new password"}
              </Button>
            </div>
          }
        >
          <div style={{ display: "grid", gap: "var(--space-3)" }}>
            <p style={{ margin: 0 }}>
              This will generate a new temporary password for <strong>{passwordResetTenant.name}</strong>’s administrator.
            </p>
            <Notice tone="warning" inline>
              Any previous temporary password will become invalid immediately. The administrator must set a permanent password upon first signing in.
            </Notice>
            {resetPasswordError && <Notice tone="danger" inline>{resetPasswordError}</Notice>}
          </div>
        </Modal>
      )}

      <ConfirmDialog
        isOpen={!!reactivateTarget}
        onClose={() => setReactivateTarget(null)}
        onConfirm={() => void handleConfirmReactivate()}
        title={`Reactivate ${reactivateTarget?.name ?? "tenant"}?`}
        message="This restores login access for all users of this institution immediately."
        confirmLabel="Reactivate"
        confirmTone="primary"
        busy={reactivating}
      />
    </div>
  );
}

// Export with page name alias
export const TenantsPage = TenantsView;
