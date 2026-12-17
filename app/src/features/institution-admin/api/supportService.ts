import api from "../../../services/axios";

/**
 * Tenant-side support calls (tickets and time-boxed read-only access grants). The URLs and
 * bodies are exactly what TenantSupportPage sent inline before; only their home moved.
 */
export const supportService = {
  listTickets<T>(tenantId: string | null) {
    return api.get<T[]>(`/tenants/${tenantId}/support-tickets`);
  },
  listGrants<T>(tenantId: string | null) {
    return api.get<T[]>(`/tenants/${tenantId}/support-access-grants`);
  },
  raiseTicket<T>(tenantId: string | null, body: { subject: string; description: string; priority: string }) {
    return api.post<T>(`/tenants/${tenantId}/support-tickets`, body);
  },
  grantAccess(
    tenantId: string | null,
    body: { ticketId: string; durationHours: number; institutionId?: string },
  ) {
    return api.post(`/tenants/${tenantId}/support-access-grants`, body);
  },
  withdrawGrant(tenantId: string | null, grantId: string) {
    return api.post(`/tenants/${tenantId}/support-access-grants/${grantId}/withdrawal`);
  },
};
