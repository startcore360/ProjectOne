import api from "../../../services/axios";

/**
 * Staff self-attendance check-in. Mirrors api/.../attendance/staffcheckin/dto exactly; the server
 * enforces every rule (geofence, GPS accuracy, one per day, who may review, who may see a selfie).
 * BigDecimal fields arrive as JSON numbers.
 */

export type CheckInStatus = "PRESENT" | "PROVISIONAL" | "CHECK_IN_ONLY" | "REJECTED";

/** CheckInStatusResponse */
export type CheckInStatusResponse = {
  staffAttendanceCheckinId: string;
  institutionId: string;
  capturedAt: string;
  distanceFromInstitutionM: number | null;
  gpsAccuracyMeters: number | null;
  livenessConfidence: number | null;
  status: CheckInStatus | string;
  approvalRequestId: string | null;
  reviewedAt: string | null;
  reviewNote: string | null;
  /** Institution-local day the check-in counts for (YYYY-MM-DD). */
  attendanceDate: string | null;
  /** True when attendanceDate is today in the institution's timezone (decided by the server). */
  today: boolean;
  /** True once the retention job deleted the selfie. */
  photoPurged: boolean;
};

/** Staff details shown to a reviewer; any of them may be null when the staff profile lacks it. */
type StaffDetails = {
  staffDisplayName: string | null;
  staffCode: string | null;
  designation: string | null;
  departmentName: string | null;
};

/** CheckInInboxItemResponse */
export type CheckInInboxItem = StaffDetails & {
  staffAttendanceCheckinId: string;
  approvalRequestId: string;
  staffUserId: string;
  institutionId: string;
  capturedAt: string;
  distanceFromInstitutionM: number | null;
  gpsAccuracyMeters: number | null;
  livenessConfidence: number | null;
  status: CheckInStatus | string;
  photoFileId: string | null;
  deviceType: string | null;
  attendanceDate: string | null;
  latitude: number | null;
  longitude: number | null;
};

/** CheckInReviewedItemResponse: a decided check-in the caller decided or may see. */
export type CheckInReviewedItem = StaffDetails & {
  staffAttendanceCheckinId: string;
  approvalRequestId: string;
  staffUserId: string;
  institutionId: string;
  capturedAt: string;
  attendanceDate: string | null;
  distanceFromInstitutionM: number | null;
  gpsAccuracyMeters: number | null;
  livenessConfidence: number | null;
  status: CheckInStatus | string;
  photoFileId: string | null;
  photoPurged: boolean;
  deviceType: string | null;
  reviewedAt: string | null;
  reviewedByUserId: string | null;
  reviewedByDisplayName: string | null;
  reviewedByMe: boolean;
  reviewNote: string | null;
  decidedAfterDayEnd: boolean;
};

/** CheckInReviewHistoryResponse; pass nextBefore back to load older decisions (null = no more). */
export type CheckInReviewHistory = {
  items: CheckInReviewedItem[];
  nextBefore: string | null;
};

/** CheckInConsentResponse */
export type CheckInConsentResponse = {
  consentTextVersion: string;
  consented: boolean;
  consentedAt: string | null;
  institutionId: string;
  /** Null when check-in is not set up at the institution yet. */
  retentionDays: number | null;
  timezone: string | null;
  localDate: string | null;
};

/** CheckInSubmitRequest. livenessFrames are base64 JPEG/PNG strings (Jackson byte[]), 2-5 frames, max 2 MiB each. */
export type CheckInSubmitRequest = {
  photoFileId: string;
  latitude: number;
  longitude: number;
  gpsAccuracyMeters: number;
  deviceType: string;
  livenessFrames: string[];
};

/** LocationConfigRequest */
export type LocationConfigRequest = {
  latitude: number;
  longitude: number;
  radiusMeters: number;
  gpsAccuracyThresholdMeters: number;
  timezone: string;
  retentionDays: number;
  approverForPrincipalRole: string | null;
  expectedRowVersion: number | null;
  /** Readable place name or address; display only. */
  addressText?: string | null;
};

/** LocationConfigResponse */
export type LocationConfigResponse = {
  institutionAttendanceLocationId: string;
  institutionId: string;
  latitude: number;
  longitude: number;
  radiusMeters: number;
  gpsAccuracyThresholdMeters: number;
  timezone: string;
  retentionDays: number;
  approverForPrincipalRole: string | null;
  rowVersion: number;
  /** Check-ins whose review is BLOCKED because no approver is set for the Principal. */
  blockedReviewCount: number;
  /** Readable place name or address of the point; display only. */
  addressText?: string | null;
};

/** FileUploadResponse (files feature). */
export type SelfieUploadResponse = {
  fileId: string;
  contentType: string;
  sizeBytes: number;
  scanStatus: string;
  status: string;
  createdAt: string;
};

/** Server limits, kept in one place so the forms validate exactly like the backend. */
export const CHECKIN_LIMITS = {
  maxRadiusMeters: 5000,
  maxAccuracyThresholdMeters: 1000,
  maxRemarkLength: 1000,
  maxSelfieBytes: 5 * 1024 * 1024,
  maxFrameBytes: 2 * 1024 * 1024,
} as const;

export const staffCheckInApi = {
  async listOwn(tenantId: string): Promise<CheckInStatusResponse[]> {
    const res = await api.get<CheckInStatusResponse[]>(`/api/tenants/${tenantId}/me/attendance-checkins`);
    return res.data ?? [];
  },

  async getConsent(tenantId: string): Promise<CheckInConsentResponse> {
    const res = await api.get<CheckInConsentResponse>(`/api/tenants/${tenantId}/me/attendance-checkins/consent`);
    return res.data;
  },

  /** Records consent for the version the person was shown (the server refuses a stale one). */
  async recordConsent(tenantId: string, consentTextVersion: string): Promise<CheckInConsentResponse> {
    const res = await api.post<CheckInConsentResponse>(`/api/tenants/${tenantId}/me/attendance-checkins/consent`, {
      consentTextVersion,
    });
    return res.data;
  },

  async listReviewed(tenantId: string, before?: string | null): Promise<CheckInReviewHistory> {
    const res = await api.get<CheckInReviewHistory>(`/api/tenants/${tenantId}/attendance-checkins/reviewed`, {
      params: before ? { before } : undefined,
    });
    return res.data ?? { items: [], nextBefore: null };
  },

  async uploadSelfie(tenantId: string, photo: Blob): Promise<SelfieUploadResponse> {
    const form = new FormData();
    const type = photo.type === "image/png" ? "image/png" : "image/jpeg";
    form.append("file", new File([photo], type === "image/png" ? "checkin-selfie.png" : "checkin-selfie.jpg", { type }));
    form.append("purpose", "STAFF_ATTENDANCE_SELFIE");
    const res = await api.post<SelfieUploadResponse>(`/api/tenants/${tenantId}/files`, form);
    return res.data;
  },

  async submit(tenantId: string, request: CheckInSubmitRequest): Promise<CheckInStatusResponse> {
    const res = await api.post<CheckInStatusResponse>(`/api/tenants/${tenantId}/me/attendance-checkins`, request);
    return res.data;
  },

  async listPendingReviews(tenantId: string): Promise<CheckInInboxItem[]> {
    const res = await api.get<CheckInInboxItem[]>(`/api/tenants/${tenantId}/attendance-checkins/pending`);
    return res.data ?? [];
  },

  async approve(tenantId: string, checkinId: string, remark?: string): Promise<CheckInStatusResponse> {
    const res = await api.post<CheckInStatusResponse>(
      `/api/tenants/${tenantId}/attendance-checkins/${checkinId}/approve`,
      { reason: remark?.trim() ? remark.trim() : null },
    );
    return res.data;
  },

  async reject(tenantId: string, checkinId: string, reason: string): Promise<CheckInStatusResponse> {
    const res = await api.post<CheckInStatusResponse>(
      `/api/tenants/${tenantId}/attendance-checkins/${checkinId}/reject`,
      { reason: reason.trim() },
    );
    return res.data;
  },

  /** The server decides who may view a selfie (owner, or the routed reviewer); a 403/404 means "not you". */
  async downloadSelfie(tenantId: string, fileId: string): Promise<Blob> {
    const res = await api.get<Blob>(`/api/tenants/${tenantId}/files/${fileId}/download`, { responseType: "blob" });
    return res.data;
  },

  async getLocationConfig(tenantId: string, institutionId: string): Promise<LocationConfigResponse> {
    const res = await api.get<LocationConfigResponse>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/attendance-checkin-location`,
    );
    return res.data;
  },

  async saveLocationConfig(tenantId: string, institutionId: string, request: LocationConfigRequest): Promise<LocationConfigResponse> {
    const res = await api.put<LocationConfigResponse>(
      `/api/tenants/${tenantId}/institutions/${institutionId}/attendance-checkin-location`,
      request,
    );
    return res.data;
  },
};
