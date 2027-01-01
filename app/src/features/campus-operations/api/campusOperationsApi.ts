import api from "../../../services/axios";

export type Notice = {
  notice_id: string; title: string; body: string; is_urgent: boolean;
  requires_acknowledgment: boolean; published_at: string | null; expires_at: string | null;
  status: "DRAFT" | "PENDING_APPROVAL" | "PUBLISHED" | "ARCHIVED" | "REJECTED";
  audience_kind: string; audience_label?: string | null; created_by: string; read_receipt_count: number; acknowledged: boolean;
  /** Only on notices waiting for approval: false when this person may not approve it (for example Management on a teacher's notice). */
  can_approve?: boolean;
  /** The author asked for a second person's approval before it is published. */
  approval_required?: boolean;
  /** Only on a rejected notice (TC-23): the approver's reason and when it was rejected. */
  rejected_reason?: string | null;
  rejected_at?: string | null;
};
/** A student for the Library, Transport and Messages pickers, by student record (148). */
export type StudentChoice = {
  studentProfileId: string; fullName: string; studentCode: string; classLabel: string | null;
  hasSignIn: boolean; reachable: boolean;
  /** The student has no contact of their own, so a message goes to the guardian. */
  viaGuardian?: boolean;
};
export type CatalogBook = {
  id: string; isbn: string | null; title: string; author: string | null;
  category: string | null; total_copies: number; available_copies: number;
};
export type BookCopy = { id: string; accession_number: string; status: string };
export type Circulation = {
  id: string; book_id: string; title: string; copy_id: string; accession_number: string;
  borrower_user_id: string | null; borrower_role: string; issued_at: string; due_date: string;
  returned_at: string | null; status: string; current_fine: number;
  borrower_student_profile_id?: string | null; borrower_name?: string | null;
};
export type LibraryFine = {
  id: string; circulation_id: string; amount: number; amount_paid: number;
  outstanding: number; status: string; assessed_at: string; borrower_user_id: string | null; title: string;
  /** Set when the fine is on the student's fee account: the status of that fee installment. */
  fee_installment_status?: "UNPAID" | "PAID" | "CANCELLED" | null;
  borrower_student_profile_id?: string | null; borrower_name?: string | null;
};
export type LibraryReservation = {
  id: string; book_id: string; title: string; borrower_user_id: string | null;
  queue_position: number; status: string; created_at: string;
  borrower_student_profile_id?: string | null; borrower_name?: string | null;
};
export type FinePolicy = {
  grace_period_days: number; calculation_mode: "FLAT_DAILY_AMOUNT";
  daily_amount: number; day_basis: "CALENDAR_DAYS" | "WORKING_DAYS";
  fine_cap: number; working_days: number[] | string; is_placeholder_default: boolean;
};
export type TransportRoute = {
  id: string; route_name: string; vehicle_number: string; driver_name: string;
  driver_phone: string | null; total_capacity: number; allocated_seats: number;
  transport_fee_code: string | null; active: boolean;
};
export type RouteStop = {
  id: string; route_id: string; stop_name: string; pickup_time: string | null;
  drop_time: string | null; fee_amount: number; stop_order: number; fee_structure_reference?: string | null;
};
export type TransportAllocation = {
  id: string; route_id: string; route_name: string; stop_id: string; stop_name: string;
  pickup_stop_id?: string; drop_stop_id?: string; passenger_user_id: string | null; status: string; allocated_at: string;
  fee_amount: number; transport_fee_code: string | null;
  passenger_student_profile_id?: string | null; passenger_name?: string | null;
};
export const campusOperationsApi = {
  notices: async (tenant: string, institution: string) =>
    (await api.get<Notice[]>(`/tenants/${tenant}/notice-bulletins`, { params: { institutionId: institution } })).data,
  noticeAudiences: async (tenant: string, institution: string, kind: string) =>
    (await api.get<Array<{ value: string; label: string }>>(`/tenants/${tenant}/notice-bulletins/audiences`, { params: { institutionId: institution, kind } })).data,
  saveNoticeDraft: async (tenant: string, body: unknown) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/drafts`, body)).data,
  publishNotice: async (tenant: string, body: unknown) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins`, body)).data,
  publishNoticeDraft: async (tenant: string, institution: string, id: string) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/${id}/publish`, null, { params: { institutionId: institution } })).data,
  approveNotice: async (tenant: string, institution: string, id: string, reason: string) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/${id}/approve`, { reason }, { params: { institutionId: institution } })).data,
  /** TC-23: the approver rejects a waiting notice with a reason. The rejection is final. */
  rejectNotice: async (tenant: string, institution: string, id: string, reason: string) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/${id}/reject`, { reason }, { params: { institutionId: institution } })).data,
  /** TC-23: the author takes a waiting notice back to their drafts. */
  withdrawNotice: async (tenant: string, institution: string, id: string) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/${id}/withdraw`, null, { params: { institutionId: institution } })).data,
  /** FN-45: the author corrects a draft's title, message and read acknowledgement. */
  updateNoticeDraft: async (tenant: string, institution: string, id: string, draft: { title: string; body: string; requiresAcknowledgment: boolean }) =>
    (await api.put(`/tenants/${tenant}/notice-bulletins/${id}`, { institutionId: institution, ...draft })).data,
  /** FN-45: the author discards a draft; the server archives it (no permanent delete). */
  discardNoticeDraft: async (tenant: string, institution: string, id: string) =>
    (await api.post(`/tenants/${tenant}/notice-bulletins/${id}/discard`, null, { params: { institutionId: institution } })).data,
  acknowledge: async (tenant: string, institution: string, id: string) =>
    api.post(`/tenants/${tenant}/notice-bulletins/${id}/acknowledgment`, null, { params: { institutionId: institution } }),
  catalog: async (tenant: string, institution: string, q = "") =>
    (await api.get<CatalogBook[]>(`/tenants/${tenant}/library/catalog`, { params: { institutionId: institution, q } })).data,
  addBook: async (tenant: string, body: { institutionId: string; isbn?: string; title: string; author: string; category: string; copies: number }) =>
    (await api.post(`/tenants/${tenant}/library/catalog`, body)).data,
  addCopy: async (tenant: string, bookId: string, body: { institutionId: string; accessionNumber: string }) =>
    (await api.post(`/tenants/${tenant}/library/catalog/${bookId}/copies`, body)).data,
  withdrawCopy: async (tenant: string, institution: string, copyId: string) =>
    (await api.post(`/tenants/${tenant}/library/copies/${copyId}/withdraw`, null, { params: { institutionId: institution } })).data,
  copies: async (tenant: string, institution: string, bookId: string) =>
    (await api.get<BookCopy[]>(`/tenants/${tenant}/library/catalog/${bookId}/copies`, { params: { institutionId: institution } })).data,
  circulations: async (tenant: string, institution: string) =>
    (await api.get<Circulation[]>(`/tenants/${tenant}/library/circulations`, { params: { institutionId: institution } })).data,
  overdue: async (tenant: string, institution: string) =>
    (await api.get<Array<{ circulation_id: string; title: string; borrower_user_id: string; borrower_role: string; due_date: string; calendar_days_overdue: number; accrued_fine: number }>>(`/tenants/${tenant}/library/overdue`, { params: { institutionId: institution } })).data,
  renewBook: async (tenant: string, institution: string, circulationId: string, dueDate: string) =>
    (await api.post(`/tenants/${tenant}/library/circulations/${circulationId}/renew`, { dueDate }, { params: { institutionId: institution } })).data,
  studentChoices: async (tenant: string, institution: string, q: string) =>
    (await api.get<StudentChoice[]>(`/tenants/${tenant}/campus/students`, { params: { institutionId: institution, q: q || undefined } })).data,
  issueBook: async (tenant: string, body: { institutionId: string; bookId: string; copyId: string; borrowerUserId?: string; borrowerStudentId?: string; dueDate: string }) =>
    (await api.post(`/tenants/${tenant}/library/circulations`, body)).data,
  returnBook: async (tenant: string, institution: string, circulationId: string) =>
    (await api.post(`/tenants/${tenant}/library/circulations/${circulationId}/return`, null, { params: { institutionId: institution } })).data,
  reservations: async (tenant: string, institution: string) =>
    (await api.get<LibraryReservation[]>(`/tenants/${tenant}/library/reservations`, { params: { institutionId: institution } })).data,
  reserveBook: async (tenant: string, body: { institutionId: string; bookId: string; borrowerUserId?: string; borrowerStudentId?: string }) =>
    (await api.post(`/tenants/${tenant}/library/reservations`, body)).data,
  fines: async (tenant: string, institution: string) =>
    (await api.get<LibraryFine[]>(`/tenants/${tenant}/library/fines`, { params: { institutionId: institution } })).data,
  payFine: async (tenant: string, institution: string, fineId: string) =>
    (await api.post(`/tenants/${tenant}/library/fines/${fineId}/pay`, null, { params: { institutionId: institution } })).data,
  fineWaivers: async (tenant: string, institution: string) =>
    (await api.get<Array<{ reason: string; status: string; requested_at: string; decided_at: string | null; title: string; borrower_role: string; amount: number; amount_paid: number; waived_amount: number; outstanding_balance: number }>>(`/tenants/${tenant}/library/fine-waivers`, { params: { institutionId: institution } })).data,
  requestFineWaiver: async (tenant: string, institution: string, fineId: string, reason: string) =>
    (await api.post(`/tenants/${tenant}/library/fines/${fineId}/waiver`, { institutionId: institution, reason })).data,
  finePolicy: async (tenant: string, institution: string) =>
    (await api.get<FinePolicy>(`/tenants/${tenant}/library/fine-policy`, { params: { institutionId: institution } })).data,
  updateFinePolicy: async (tenant: string, body: {
    institutionId: string; gracePeriodDays: number; calculationMode: "FLAT_DAILY_AMOUNT";
    dailyAmount: number; dayBasis: "CALENDAR_DAYS" | "WORKING_DAYS"; fineCap: number; workingDays: number[];
  }) => (await api.put<FinePolicy>(`/tenants/${tenant}/library/fine-policy`, body)).data,
  memberFinePolicies: async (tenant: string, institution: string) =>
    (await api.get<Array<{ member_type: "STUDENT" | "STAFF"; grace_period_days: number; daily_amount: number; maximum_amount: number; max_renewals: number }>>(`/tenants/${tenant}/library/fine-policy/member`, { params: { institutionId: institution } })).data,
  updateMemberFinePolicy: async (tenant: string, body: { institutionId: string; memberType: "STUDENT" | "STAFF"; gracePeriodDays: number; dailyAmount: number; maximumAmount: number; maxRenewals: number }) =>
    (await api.put(`/tenants/${tenant}/library/fine-policy/member`, body)).data,
  dispatch: async (tenant: string, body: unknown) => (await api.post(`/tenants/${tenant}/communications/dispatch`, body)).data,
  dispatchGroup: async (tenant: string, body: { institutionId: string; groupType: "PARENT" | "STAFF"; audienceKind: "CLASS" | "SECTION" | "DEPARTMENT" | "PROGRAM" | "SEMESTER"; audienceId: string; templateId: string; channels: string[] }) =>
    (await api.post(`/tenants/${tenant}/communications/dispatch/groups`, body)).data,
  messageTemplates: async (tenant: string, institution: string) =>
    (await api.get<Array<{ id: string; template_code: string; channel: string; subject: string | null; body: string }>>(`/tenants/${tenant}/communications/templates`, { params: { institutionId: institution } })).data,
  messageAudiences: async (tenant: string, institution: string, kind: string) =>
    (await api.get<Array<{ value: string; label: string }>>(`/tenants/${tenant}/communications/group-audiences`, { params: { institutionId: institution, kind } })).data,
  saveMessageTemplate: async (tenant: string, body: { institutionId: string; templateCode: string; channel: string; subject?: string; body: string }) =>
    (await api.post(`/tenants/${tenant}/communications/templates`, body)).data,
  dispatchHistory: async (tenant: string, institution: string) =>
    (await api.get<Array<{ id: string; channel: string; status: string; dispatched_by: string; recipient: string; message_body: string; failure_reason: string | null; sent_at: string | null; delivered_at: string | null; created_at: string }>>(`/tenants/${tenant}/communications/dispatch`, { params: { institutionId: institution } })).data,
  /** The caller's own sent messages (MESSAGE_SEND is enough), for the "My sent messages" panel. */
  myDispatches: async (tenant: string, institution: string) =>
    (await api.get<Array<{ id: string; channel: string; status: string; recipient: string; message_body: string; failure_reason: string | null; sent_at: string | null; delivered_at: string | null; created_at: string }>>(`/tenants/${tenant}/communications/dispatch/mine`, { params: { institutionId: institution } })).data,
  routes: async (tenant: string, institution: string) =>
    (await api.get<TransportRoute[]>(`/tenants/${tenant}/transport/routes`, { params: { institutionId: institution } })).data,
  routeStops: async (tenant: string, institution: string, routeId: string) =>
    (await api.get<RouteStop[]>(`/tenants/${tenant}/transport/routes/${routeId}/stops`, { params: { institutionId: institution } })).data,
  routeManifest: async (tenant: string, institution: string, routeId: string) =>
    (await api.get<Array<{ route_name: string; vehicle_number: string; driver_name: string; driver_phone: string | null; total_capacity: number; allocated_seats: number; stop_id: string; stop_order: number; stop_name: string; pickup_time: string | null; drop_time: string | null; passenger_user_id: string | null; student_name: string | null; passenger_name?: string | null; passenger_student_profile_id?: string | null; parent_phone: string | null; pickup_stop_id: string | null; drop_stop_id: string | null }>>(`/tenants/${tenant}/transport/routes/${routeId}/manifest`, { params: { institutionId: institution } })).data,
  createRoute: async (tenant: string, body: {
    institutionId: string; routeName: string; vehicleNumber: string; driverName: string; driverPhone: string;
    capacity: number; transportFeeCode: string; stops: { name: string; pickupTime: string; dropTime: string; feeAmount: number; order: number; feeStructureReference?: string }[];
  }) => (await api.post(`/tenants/${tenant}/transport/routes`, body)).data,
  cancelRoute: async (tenant: string, institution: string, routeId: string) =>
    (await api.post(`/tenants/${tenant}/transport/routes/${routeId}/cancel`, null, { params: { institutionId: institution } })).data,
  allocations: async (tenant: string, institution: string) =>
    (await api.get<TransportAllocation[]>(`/tenants/${tenant}/transport/allocations`, { params: { institutionId: institution } })).data,
  allocate: async (tenant: string, body: { institutionId: string; routeId: string; stopId: string; pickupStopId?: string; dropStopId?: string; passengerUserId?: string; passengerStudentId?: string }) =>
    (await api.post(`/tenants/${tenant}/transport/allocations`, body)).data,
  cancelAllocation: async (tenant: string, institution: string, id: string) =>
    (await api.post(`/tenants/${tenant}/transport/allocations/${id}/cancel`, null, { params: { institutionId: institution } })).data,
  dashboard: async (tenant: string, institution: string) =>
    (await api.get<Record<string, number | string | object>>(`/tenants/${tenant}/institutional-reports/executive-dashboard`, { params: { institutionId: institution } })).data,
};
