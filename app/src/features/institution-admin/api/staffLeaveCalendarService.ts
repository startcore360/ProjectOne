import api from "../../../services/axios";

export type StaffAwayItem = {
  staffName: string;
  designation: string;
  startDate: string;
  endDate: string;
};

export const staffLeaveCalendarService = {
  list: (tenantId: string, institutionId: string, from: string, through: string) =>
    api.get<StaffAwayItem[]>(
      `/tenants/${tenantId}/institutions/${institutionId}/staff-leave/away`,
      { params: { from, through } },
    ),
};
