import api from "../../../services/axios";

export type Audience = { institutionId: string; kind: string; targetId: string | null };
export type CommunityPost = {
  community_post_id: string; author_user_id: string; post_text: string; status: string; attachments?: Array<{file_id:string;original_filename:string;content_type:string}>;
  audience_kind: string; audience_target_id: string | null; published_at: string | null;
  created_at: string; is_pinned: boolean; likes: number; comments: number;
};
export type StudentTagCandidate = {
  student_profile_id: string; first_name: string; class_name: string; photo_consent: boolean;
};
export type CommunityEvent = {
  community_event_id: string; proposed_by_user_id: string; title: string; description: string; starts_at: string; ends_at: string;
  place: string; audience_kind: string; audience_target_id: string | null; capacity: number | null; status: string;
  fee_amount: number | null; calendar_event_id: string | null; confirmed_rsvp_count: number; waitlist_count: number; my_rsvp_status?: string | null;
};

const base = (tenant: string) => `/tenants/${tenant}/community`;
export const communityApi = {
  photoConsents: async (tenant: string, institution: string) =>
    (await api.get<Array<{student_profile_id:string;full_name:string;community_consent:boolean;event_gallery_consent:boolean}>>(`${base(tenant)}/photo-consents`,{params:{institutionId:institution}})).data,
  recordPhotoConsent: async (tenant: string, institution: string, studentProfileId: string, scope: "COMMUNITY"|"EVENT_GALLERY", status: "GRANTED"|"WITHDRAWN", reason?: string) =>
    api.post(`${base(tenant)}/photo-consents`,{studentProfileId,scope,status,reason},{params:{institutionId:institution}}),
  audiences: async (tenant: string, institution: string) =>
    (await api.get<Audience[]>(`${base(tenant)}/audiences`, { params: { institutionId: institution } })).data,
  feed: async (tenant: string, institution: string) =>
    (await api.get<CommunityPost[]>(`${base(tenant)}/feed`, { params: { institutionId: institution } })).data,
  studentTagCandidates: async (tenant: string, institution: string, audienceKind: string, audienceTargetId: string | null) =>
    (await api.get<StudentTagCandidate[]>(`${base(tenant)}/student-tag-candidates`, { params: { institutionId: institution, audienceKind, audienceTargetId } })).data,
  upload: async (tenant: string, institution: string, file: File) => {
    const data = new FormData(); data.append("file", file);
    return (await api.post(`${base(tenant)}/files`, data, {
      params: { institutionId: institution }, headers: { "Content-Type": "multipart/form-data" },
    })).data as { fileId?: string; file_id?: string; scanStatus?: string; scan_status?: string };
  },
  download: async (tenant: string, fileId: string) =>
    (await api.get(`/tenants/${tenant}/files/${fileId}/download`,{responseType:"blob"})).data as Blob,
  createPost: async (tenant: string, body: {
    institutionId: string; text: string; audienceKind: string; audienceTargetId: string | null;
    fileIds: string[]; studentTags: string[]; direct: boolean; photoConsentDeclaration: boolean;
  }) => (await api.post(`${base(tenant)}/posts`, body)).data,
  comments: async (tenant: string, institution: string, post: string) =>
    (await api.get<Array<{ community_comment_id: string; comment_text: string; created_at: string }>>(`${base(tenant)}/posts/${post}/comments`, { params: { institutionId: institution } })).data,
  like: async (tenant: string, institution: string, post: string) =>
    api.post(`${base(tenant)}/posts/${post}/like`, null, { params: { institutionId: institution } }),
  comment: async (tenant: string, institution: string, post: string, text: string) =>
    (await api.post(`${base(tenant)}/posts/${post}/comments`, { text }, { params: { institutionId: institution } })).data,
  report: async (tenant: string, institution: string, post: string, reason: string) =>
    api.post(`${base(tenant)}/posts/${post}/reports`, { reason }, { params: { institutionId: institution } }),
  reportComment: async (tenant: string, institution: string, comment: string, reason: string) =>
    api.post(`${base(tenant)}/comments/${comment}/reports`, { reason }, { params: { institutionId: institution } }),
  pin: async (tenant: string, institution: string, post: string, pinned: boolean, reason: string) =>
    api.post(`${base(tenant)}/posts/${post}/pin`, { pinned, reason }, { params: { institutionId: institution } }),
  moderation: async (tenant: string, institution: string) =>
    (await api.get<Array<{ object_type: string; object_id: string; flag_reason: string; status: string; created_at: string }>>(
      `${base(tenant)}/moderation`, { params: { institutionId: institution } })).data,
  hiddenComments: async (tenant: string, institution: string) =>
    (await api.get<Array<{community_comment_id:string;comment_text:string;hidden_at:string;hide_reason:string}>>(`${base(tenant)}/moderation/hidden-comments`,{params:{institutionId:institution}})).data,
  hideComment: async (tenant: string, institution: string, comment: string, reason: string, hidden = true) =>
    api.post(`${base(tenant)}/comments/${comment}/visibility`, { reason }, { params: { institutionId: institution, hidden } }),
  resolveReport: async (tenant: string, institution: string, report: string, decision: "ACTIONED" | "DISMISSED", reason: string) =>
    api.put(`${base(tenant)}/moderation/reports/${report}`, { reason }, { params: { institutionId: institution, decision } }),
  rejectPost: async (tenant: string, institution: string, post: string, reason: string) =>
    api.put(`${base(tenant)}/moderation/posts/${post}/reject`, { reason }, { params: { institutionId: institution } }),
  setWordFilter: async (tenant: string, institution: string, word: string, active: boolean) =>
    api.put(`${base(tenant)}/moderation/word-filter`, { word, active }, { params: { institutionId: institution } }),
  events: async (tenant: string, institution: string) =>
    (await api.get<CommunityEvent[]>(`${base(tenant)}/events`, { params: { institutionId: institution } })).data,
  proposeEvent: async (tenant: string, body: {
    institutionId: string; title: string; description: string; startsAt: string; endsAt: string;
    place: string; audienceKind: string; audienceTargetId: string | null; capacity: number | null;
    feeAmount: number | null; registrationForm: Record<string, unknown> | null;
  }) => (await api.post(`${base(tenant)}/events`, body)).data,
  rsvp: async (tenant: string, institution: string, event: string) =>
    (await api.post<{ status: string }>(`${base(tenant)}/events/${event}/rsvp`, null, { params: { institutionId: institution } })).data,
  cancelRsvp: async (tenant: string, institution: string, event: string) =>
    api.delete(`${base(tenant)}/events/${event}/rsvp`, { params: { institutionId: institution } }),
  sendReminder: async (tenant: string, institution: string, event: string) =>
    api.post(`${base(tenant)}/events/${event}/reminders`,null,{params:{institutionId:institution}}),
  eventStudentTagCandidates: async (tenant: string, institution: string, event: string) =>
    (await api.get<StudentTagCandidate[]>(`${base(tenant)}/events/${event}/student-tag-candidates`,{params:{institutionId:institution}})).data,
  attendees: async (tenant: string, institution: string, event: string) =>
    (await api.get<Array<{user_account_id:string;display_name:string;status:string}>>(`${base(tenant)}/events/${event}/attendees`,{params:{institutionId:institution}})).data,
  markAttendance: async (tenant: string, institution: string, event: string, attendeeUserId: string, status: "PRESENT"|"ABSENT"|"EXCUSED") =>
    api.post(`${base(tenant)}/events/${event}/attendance`,{attendeeUserId,status},{params:{institutionId:institution}}),
  completeEvent: async (tenant: string, institution: string, event: string) =>
    api.post(`${base(tenant)}/events/${event}/complete`,null,{params:{institutionId:institution}}),
  gallery: async (tenant: string, institution: string, event: string) =>
    (await api.get<Array<{gallery_item_id:string;file_id:string;caption:string;original_filename:string;content_type:string}>>(`${base(tenant)}/events/${event}/gallery`,{params:{institutionId:institution}})).data,
  addGalleryItem: async (tenant: string, institution: string, event: string, fileId: string, caption: string, photoConsentDeclaration: boolean) =>
    (await api.post<{galleryItemId:string}>(`${base(tenant)}/events/${event}/gallery`,{fileId,caption,photoConsentDeclaration},{params:{institutionId:institution}})).data,
  tagGalleryStudent: async (tenant: string, institution: string, galleryItem: string, studentProfileId: string) =>
    api.post(`${base(tenant)}/gallery/${galleryItem}/students`,{studentProfileId},{params:{institutionId:institution}}),
};
