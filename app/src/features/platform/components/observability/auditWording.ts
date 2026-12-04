/** Plain-English wording for audit events, so people never read raw codes or table names. */

const ACTION_WORDS: Record<string, string> = {
  TENANT_CREATED: "Created school",
  TENANT_ACTIVATE: "Activated school",
  TENANT_ACTIVATED: "Activated school",
  TENANT_SUSPENDED: "Suspended school",
  PLATFORM_TENANT_SUSPEND: "Suspended school",
  TENANT_ARCHIVED: "Archived school",
  TENANT_REACTIVATED: "Reactivated school",
  TENANT_SUSPEND_ARCHIVE: "Suspended or archived school",
  TENANT_CREATE: "Created school",
  TENANT_SETTINGS: "Changed school settings",
  TENANT_PROVISIONING_RETRIED: "Retried school set-up",
  FIRST_ADMIN_PASSWORD_RESET: "Reset first admin password",
  SECURITY_INCIDENT_REPORTED: "Logged security incident",
  SECURITY_INCIDENT_UPDATED: "Updated security incident",
  SECURITY_POLICY_SET: "Changed security rules",
  PLATFORM_AUDIT_VIEW: "Viewed audit log",
  PLATFORM_AUDIT_EXPORTED: "Exported audit log",
  PLATFORM_AUDIT_EXPORT_REJECTED: "Audit export refused",
  CONFIG_CHANGE: "Changed a setting",
  RELEASE_CREATED: "Created release",
  RELEASE_UPDATED: "Updated release",
  SUPPORT_TICKET_UPDATED: "Updated support ticket",
  SUPPORT_TICKET_ESCALATED: "Escalated support ticket",
  INVOICE_APPROVED: "Approved invoice",
  INVOICE_SENT: "Sent invoice",
  INVOICE_PAID: "Marked invoice paid",
  INVOICE_LINE_ADDED: "Added invoice line",
  INVOICE_LINE_REMOVED: "Removed invoice line",
  OVERDUE_FLAGGED: "Flagged invoice overdue",
  COMMERCIAL_ITEM_CREATED: "Created plan item",
  COMMERCIAL_ITEM_UPDATED: "Updated plan item",
  PLAN_COMPONENTS_UPDATED: "Updated plan contents",
  INTEGRATION_TYPE_CREATED: "Created integration type",
  INTEGRATION_TYPE_UPDATED: "Updated integration type",
};

const ENTITY_WORDS: Record<string, string> = {
  TENANT: "School",
  INVOICE: "Invoice",
  INVOICE_LINE: "Invoice line",
  PLAN: "Plan",
  PLATFORM_RELEASE: "Release",
  SUPPORT_TICKET: "Support ticket",
  SECURITY_INCIDENT: "Security incident",
  SETTING_VALUE: "Security rules",
  INTEGRATION_TYPE: "Integration type",
  COMMERCIAL_CATALOG_ITEM: "Plan item",
  LANDING_PAGE_CONFIG: "Landing page",
  LANDING_TESTIMONIAL: "Landing page testimonial",
  LANDING_ENQUIRY: "Landing page enquiry",
  LANDING_MEDIA: "Landing page picture",
  AUDIT_LOG_EXPORT: "Audit log export",
  PLATFORM_STEP_IN: "Support step-in",
  PLATFORM_ROLE: "Platform role",
};

function sentence(code: string): string {
  const words = code.replaceAll("_", " ").replaceAll(".", " ").trim().toLowerCase().replace(/\btenant\b/g, "school");
  return words.charAt(0).toUpperCase() + words.slice(1);
}

/** Raw table names such as platform.audit_outbox are internal and are never shown. */
export function isInternalTableName(value: string | null | undefined): boolean {
  if (!value) return false;
  return value.includes(".") || /^[a-z0-9]+(_[a-z0-9]+)+$/.test(value);
}

export function entityLabel(entityType: string | null | undefined): string | null {
  if (!entityType) return null;
  const known = ENTITY_WORDS[entityType.toUpperCase()];
  if (known) return known;
  if (isInternalTableName(entityType)) return null;
  return sentence(entityType);
}

/**
 * The main label is the event (what happened), e.g. TENANT_REACTIVATED -> "Reactivated school".
 * The stored operation is only a coarse CREATE/UPDATE-style bucket, so it is a fallback.
 * The permission code (action_code, e.g. TENANT_SUSPEND_ARCHIVE) is never used as the label;
 * show it separately with plainPermission().
 */
export function describeAudit(
  eventType: string | null | undefined,
  operation: string | null | undefined,
  entityType: string | null | undefined,
): string {
  const event = eventType?.toUpperCase() ?? "";
  if (ACTION_WORDS[event]) return ACTION_WORDS[event];
  const op = operation?.toUpperCase() ?? "";
  if (ACTION_WORDS[op]) return ACTION_WORDS[op];
  const entity = entityType ? ENTITY_WORDS[entityType.toUpperCase()] ?? null : null;
  const verbs: Record<string, string> = { CREATE: "Created", UPDATE: "Updated", DELETE: "Deleted" };
  if (verbs[op] && entity) return `${verbs[op]} ${entity.toLowerCase()}`;
  const raw = eventType || operation;
  return raw ? sentence(raw) : "—";
}

/** Permission code in plain words, for a secondary "Permission" line. */
export function plainPermission(actionCode: string | null | undefined): string {
  return actionCode ? sentence(actionCode) : "—";
}
