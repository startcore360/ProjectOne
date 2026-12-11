import api from "../../../services/axios";

export type StaffAwayItem = {
  staffProfileId: string;
  staffName: string;
  designation: string | null;
  startDate: string;
  endDate: string;
  documentFileId: string | null;
  documentScanStatus: string | null;
};

export const staffLeaveCalendarService = {
  list: (
    tenantId: string,
    institutionId: string,
    from: string,
    through: string,
    filters: { departmentId?: string; classTeachersOnly?: boolean } = {},
  ) =>
    api.get<StaffAwayItem[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave/away`,
      { params: { from, through, ...filters } },
    ),
};
