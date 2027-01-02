import { PLATFORM_PAGE_ACTIONS } from "../../platformAccess";

/** The page a platform notification opens, or null when it has no page or this person may not open it. */
export function routeForPlatformNotification(
  target: { entityType?: string | null; entityId?: string | null },
  canAny: (actions: string[]) => boolean,
): string | null {
  const id = target.entityId ? `/${encodeURIComponent(target.entityId)}` : "";
  switch (target.entityType) {
    case "SUPPORT_TICKET":
      return canAny(PLATFORM_PAGE_ACTIONS.tickets) ? `/platform/tickets${id}` : null;
    case "TENANT":
      return canAny(PLATFORM_PAGE_ACTIONS.tenants) ? `/platform/tenants${id}` : null;
    case "EXPORT_REQUEST":
    case "DELETION_REQUEST":
      return canAny(PLATFORM_PAGE_ACTIONS.dataProtection) ? "/platform/data-protection" : null;
    case "PLATFORM_USER":
      // Only sent to a person about their own account (two-step login reset).
      return "/profile";
    default:
      return null;
  }
}
