import { humanizeCode } from "../../../components/common/humanize";
import type { ProfileResponse } from "../api/profileService";

export function initialsFor(name: string): string {
  return name.split(/\s+/).filter(Boolean).slice(0, 2).map((part) => part[0]?.toUpperCase()).join("") || "?";
}

// A tenant user's assigned RBAC role (e.g. "School admin") says more than their account type
// ("Staff"), so it wins when present; the account type is only the fallback before a role is assigned.
export function roleLabel(profile: ProfileResponse, activeRoleName?: string | null): string {
  if (!profile.platformRole && activeRoleName?.trim()) return activeRoleName.trim();
  const raw = profile.platformRole ?? profile.userType ?? "";
  if (!raw) return "No role yet";
  return humanizeCode(raw);
}
