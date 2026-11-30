import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import api from "../../../services/axios";
import { institutionService } from "../../institution-admin/api/institutionService";
import {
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
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}>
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
    await waitFor(() => expect(screen.getByText("No attendance rows yet")).toBeInTheDocument());
    expect(screen.getByText("Not yet in")).toBeInTheDocument();
    expect(screen.getByText("4")).toBeInTheDocument();
  });

  it("shows a permission-denied state when the register API returns 403", async () => {
    vi.mocked(api.get).mockRejectedValue({
      isAxiosError: true, response: { status: 403, data: { message: "Access denied" } },
    });
    renderAt("/institution-1/register", <StaffAttendanceRegisterPage />);
    await waitFor(() => expect(screen.getByText("You can't do this")).toBeInTheDocument());
  });

  it("shows a recoverable error state for monthly report failures", async () => {
    vi.mocked(api.get).mockRejectedValue(new Error("Network unavailable"));
    renderAt("/institutions/:institutionId/report", <StaffAttendanceMonthlyReportPage />);
    await waitFor(() => expect(screen.getByText("Network unavailable")).toBeInTheDocument());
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
    await screen.findByDisplayValue("Asia/Kolkata");
    fireEvent.click(screen.getByRole("button", { name: "Save attendance rules" }));
    await waitFor(() => expect(api.put).toHaveBeenCalled());
    expect(await screen.findByText("Attendance rules saved.")).toBeInTheDocument();
  });
});
