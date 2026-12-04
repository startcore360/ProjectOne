import api from "../../../services/axios";

export type PlatformRole =
  | "PRODUCT_OWNER"
  | "PLATFORM_ADMIN"
  | "BILLING_MANAGER"
  | "SUPPORT_MANAGER"
  | "RELEASE_MANAGER"
  | "DATA_PROTECTION_OFFICER";

export type PlatformUserItem = {
  platformUserId: string;
  fullName: string;
  email: string;
  platformRole: PlatformRole;
  platformRoleId?: string | null;
  customRoleName?: string | null;
  status: "ACTIVE" | "INACTIVE";
  mfaRequired: boolean;
  lastLoginAt?: string;
  createdAt: string;
  tempPassword?: string;
};

// A standard role or a custom one, never both.
export type PlatformRoleChoice = { platformRole?: PlatformRole; platformRoleId?: string };

// Role pickers hold "std:<role>" or "custom:<id>" as one select value.
export function roleChoicePayload(choice: string): PlatformRoleChoice {
  return choice.startsWith("custom:")
    ? { platformRoleId: choice.slice("custom:".length) }
    : { platformRole: choice.slice("std:".length) as PlatformRole };
}

export type PlatformUserCreateRequest = PlatformRoleChoice & {
  fullName: string;
  email: string;
};

export type PlatformUserUpdateRequest = PlatformRoleChoice & {
  fullName?: string;
  status?: "ACTIVE" | "INACTIVE";
};

export const platformUserService = {
  getPlatformUsers: () => api.get<PlatformUserItem[]>("/platform/platform-users"),
  createPlatformUser: (data: PlatformUserCreateRequest) =>
    api.post<PlatformUserItem>("/platform/platform-users", data),
  updatePlatformUser: (id: string, data: PlatformUserUpdateRequest) =>
    api.patch<PlatformUserItem>(`/platform/platform-users/${id}`, data),
  temporaryPasswordPending: (id: string) => api.get<{ pending: boolean }>(`/platform/platform-users/${id}/temporary-password`),
  showTemporaryPassword: (id: string) => api.post<{ temporaryPassword: string }>(`/platform/platform-users/${id}/temporary-password`),
  unlockPlatformUser: (id: string) =>
    api.post<void>(`/platform/platform-users/${id}/unlock`),
  resetPassword: (id: string) =>
    api.post<PlatformUserItem>(`/platform/platform-users/${id}/password-reset`),
  // MFA-01 / E8-S4: Product Owner resets a staff member's two-step login (PLATFORM_USER_MANAGE).
  resetMfa: (id: string, reason: string) =>
    api.post<{ actionCode: string; status: string; message: string }>(
      `/platform/platform-users/${id}/mfa-reset`,
      { reason },
    ),
};
