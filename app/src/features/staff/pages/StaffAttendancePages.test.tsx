import { beforeEach, describe, expect, it, vi } from "vitest";
import { API_ERROR_TEXT } from "../../../lib/apiErrors";
import type { ReactNode } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import api from "../../../services/axios";
import { institutionService } from "../../institution-admin/api/institutionService";
import {
  StaffAttendanceCheckInPage,
  StaffAttendanceRegisterPage,
  StaffAttendanceMonthlyReportPage,
  StaffAttendanceRulesPage,
} from "./StaffAttendancePages";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));

function renderAt(path: string, page: ReactNode) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "staff-user", displayName: "Staff", roleCode: "STAFF", roleName: "Staff",
    tenantId: "tenant-1", userType: "STAFF", platformRole: null, photoUrl: null, mustChangePassword: false,
  }));
  return render(<Provider store={store}><MemoryRouter initialEntries={[path.replace(":institutionId", "institution-1")]}>
    <Routes><Route path={path} element={page} /></Routes>
  </MemoryRouter></Provider>);
}

const institutionPage = {
  items: [{ institutionId: "institution-1", institutionType: "SCHOOL", institutionName: "North School" }],
  total: 1,
};

describe("C13 staff attendance screens", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(institutionService.listInstitutions).mockResolvedValue(institutionPage as never);
  });

  it("shows register counts and an empty state when no rows exist", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: {
      date: "2026-11-30", counts: { late: 1, absent: 0, onLeave: 2, notYetIn: 4 }, rows: [],
    } } as never);
    renderAt("/institutions/:institutionId/register", <StaffAttendanceRegisterPage />);
    expect(screen.getByText(/Loading attendance register/)).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText(/No attendance rows yet/)).toBeInTheDocument());
    expect(screen.getByText("Not yet in")).toBeInTheDocument();
    expect(screen.getByText("4")).toBeInTheDocument();
  });

  it("uses Staff and Class wording for a school register", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: {
      date: "2026-11-30", counts: { late: 0, absent: 0, onLeave: 0, notYetIn: 0 },
      rows: [{ staffName: "A Staff Member", departmentOrClass: "Class 5", status: "PRESENT",
        checkInAt: null, checkOutAt: null, workedMinutes: 0 }],
    } } as never);
    renderAt("/institutions/:institutionId/register", <StaffAttendanceRegisterPage />);
    await screen.findByText("A Staff Member");
    expect(screen.getByText("Today's staff register")).toBeInTheDocument();
    expect(screen.getByText("Class")).toBeInTheDocument();
    expect(screen.getByLabelText("School day")).toBeInTheDocument();
  });

  it("uses Faculty and Department wording for a college register", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: [{ institutionId: "institution-1", institutionType: "COLLEGE", institutionName: "City College" }],
      total: 1,
    } as never);
    vi.mocked(api.get).mockResolvedValue({ data: {
      date: "2026-11-30", counts: { late: 0, absent: 0, onLeave: 0, notYetIn: 0 },
      rows: [{ staffName: "A Faculty Member", departmentOrClass: "Science", status: "PRESENT",
        checkInAt: null, checkOutAt: null, workedMinutes: 0 }],
    } } as never);
    renderAt("/institutions/:institutionId/register", <StaffAttendanceRegisterPage />);
    await screen.findByText("A Faculty Member");
    expect(screen.getByText("Today's faculty register")).toBeInTheDocument();
    expect(screen.getByText("Department")).toBeInTheDocument();
  });

  it("submits a staff attendance correction request with the entered reason", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { correctionRequestId: "internal-only" } } as never);
    renderAt("/institutions/:institutionId/check-in", <StaffAttendanceCheckInPage />);
    fireEvent.change(screen.getByLabelText("Correct check-in time"), { target: { value: "08:15" } });
    fireEvent.change(screen.getByLabelText(/Reason for correction/), { target: { value: "The mobile network was unavailable during check-in." } });
    fireEvent.click(screen.getByRole("button", { name: "Submit correction request" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(
      "/api/tenants/tenant-1/me/attendance-corrections",
      expect.objectContaining({ institutionId: "institution-1", attendanceDate: expect.any(String), reason: "The mobile network was unavailable during check-in." }),
    ));
    expect(await screen.findByText("Attendance correction request submitted to the approval inbox.")).toBeInTheDocument();
  });

  it("shows a permission-denied state when the register API returns 403", async () => {
    vi.mocked(api.get).mockRejectedValue({
      isAxiosError: true, response: { status: 403, data: { message: "Access denied" } },
    });
    renderAt("/institutions/:institutionId/register", <StaffAttendanceRegisterPage />);
    await waitFor(() => expect(screen.getByText("You can't do this")).toBeInTheDocument());
  });

  it("shows a recoverable error state for monthly report failures", async () => {
    vi.mocked(api.get).mockRejectedValue(new Error("Network unavailable"));
    renderAt("/institutions/:institutionId/report", <StaffAttendanceMonthlyReportPage />);
    // Raw Error text is never shown; the shared helper gives a plain sentence instead.
    await waitFor(() => expect(screen.getByText(API_ERROR_TEXT.generic)).toBeInTheDocument());
    expect(screen.queryByText("Network unavailable")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("loads and saves the institution attendance rules", async () => {
    vi.mocked(api.get).mockResolvedValue({ data: {
      graceMinutes: 5, lateAfterMinutes: 10, halfDayMinutes: 180, minimumFullDayMinutes: 360,
      weeklyOffDays: [7], alternateSaturdayOff: false, alternateSaturdayAnchor: null,
      shiftStart: "08:00", shiftEnd: "16:00", timezone: "Asia/Kolkata",
    } } as never);
    vi.mocked(api.put).mockResolvedValue({ data: {
      graceMinutes: 5, lateAfterMinutes: 10, halfDayMinutes: 180, minimumFullDayMinutes: 360,
      weeklyOffDays: [7], alternateSaturdayOff: false, alternateSaturdayAnchor: null,
      shiftStart: "08:00", shiftEnd: "16:00", timezone: "Asia/Kolkata",
    } } as never);
    renderAt("/institutions/:institutionId/rules", <StaffAttendanceRulesPage />);
    expect((await screen.findAllByDisplayValue("Asia/Kolkata")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("button", { name: "Save attendance rules" }));
    await waitFor(() => expect(api.put).toHaveBeenCalled());
    expect(await screen.findByText("Attendance rules saved.")).toBeInTheDocument();
  });
});
