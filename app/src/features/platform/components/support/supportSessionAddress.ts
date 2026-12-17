import { tenantLoginAddress } from "../tenants/tenantAddress";

// The server answers with the tenant address it was configured with, which can point at a
// different host than the one the platform console is open on (for example localhost:5273).
// Keep only the tenant's name from it and build the address on the current domain, the same
// way the console builds sign-in addresses for new schools.
export function tenantOriginOnCurrentDomain(
  serverAddress: string,
  location: Pick<Location, "protocol" | "hostname" | "port"> = window.location,
): string {
  const serverHost = new URL(serverAddress).hostname;
  const subdomain = serverHost.split(".")[0];
  if (!subdomain) return new URL(serverAddress).origin;
  return new URL(tenantLoginAddress(subdomain, location)).origin;
}

export function supportSessionUrl(
  tenantOrigin: string,
  session: { token: string; expiresAt: string },
  ticketNumber: string,
): string {
  const fragment = new URLSearchParams({
    support_session: session.token,
    expires_at: session.expiresAt,
    ticket_number: ticketNumber,
    platform_origin: window.location.origin,
  });
  return `${tenantOrigin}/support#${fragment.toString()}`;
}
