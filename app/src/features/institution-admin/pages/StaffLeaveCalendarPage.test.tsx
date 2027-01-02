import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearInstitutionsCache } from "../../../hooks";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { institutionService } from "../api/institutionService";
import { staffLeaveCalendarService } from "../api/staffLeaveCalendarService";
import StaffLeaveCalendarPage from "./StaffLeaveCalendarPage";
import { leaveService } from "../../leave/api/leaveService";

vi.mock("../../leave/api/leaveService", () => ({
  leaveService: { downloadPaper: vi.fn().mockResolvedValue(undefined) },
}));
vi.mock("../api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn(), listDepartments: vi.fn() },
}));
vi.mock("../api/staffLeaveCalendarService", () => ({
  staffLeaveCalendarService: { list: vi.fn() },
}));

function renderCalendar(institutionType: "SCHOOL" | "COLLEGE", data: unknown[] = []) {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(
    setUser({
      id: "user-1",
      displayName: "Admin",
      roleCode: "ADMIN",
      roleName: "Admin",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  vi.mocked(institutionService.listDepartments).mockResolvedValue([
    {
      departmentId: "department-1",
      institutionId: "institution-1",
      departmentCode: "SCI",
      departmentName: "Science",
      status: "ACTIVE",
    },
  ] as never);
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({
    items: [{ institutionId: "institution-1", institutionType }],
  } as never);
  vi.mocked(staffLeaveCalendarService.list).mockResolvedValue({ data } as never);
  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/admin/institutions/institution-1/leave-calendar"]}>
        <Routes>
          <Route
            path="/admin/institutions/:institutionId/leave-calendar"
            element={<StaffLeaveCalendarPage />}
          />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

describe("StaffLeaveCalendarPage school and college language", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache();
  });

  it("shows the day count and opens staff names from the month grid", async () => {
    renderCalendar("SCHOOL", [
      {
        staffProfileId: "staff-1",
        staffName: "Asha Rao",
        designation: "Teacher",
        startDate: "2026-11-05",
        endDate: "2026-11-06",
        documentFileId: null,
        documentScanStatus: null,
      },
    ]);
    fireEvent.change(screen.getByLabelText("Month"), { target: { value: "2026-11" } });
    const day = await screen.findByRole("button", { name: "5 Nov 2026: 1 staff away" });
    fireEvent.click(day);
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Staff away on 5 Nov 2026" })).toBeInTheDocument();
  });

  it("offers a list view alongside the month grid", async () => {
    renderCalendar("SCHOOL", [
      {
        staffProfileId: "staff-2",
        staffName: "Ravi Das",
        designation: "Teacher",
        startDate: "2026-11-08",
        endDate: "2026-11-08",
        documentFileId: null,
        documentScanStatus: null,
      },
    ]);
    fireEvent.change(screen.getByLabelText("Month"), { target: { value: "2026-11" } });
    fireEvent.click(await screen.findByRole("button", { name: "List view" }));
    expect(await screen.findByRole("columnheader", { name: "Away dates" })).toBeInTheDocument();
    expect(screen.getByText("Ravi Das")).toBeInTheDocument();
  });

  it("downloads a supporting document with the sign-in, not through a plain link", async () => {
    renderCalendar("SCHOOL", [
      {
        staffProfileId: "staff-3",
        staffName: "Meena K",
        designation: "Teacher",
        startDate: "2026-11-08",
        endDate: "2026-11-08",
        documentFileId: "file-9",
        documentScanStatus: "CLEAN",
      },
    ]);
    fireEvent.change(screen.getByLabelText("Month"), { target: { value: "2026-11" } });
    fireEvent.click(await screen.findByRole("button", { name: "List view" }));
    expect(screen.queryByRole("link", { name: "Download document" })).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "Download document" }));
    await waitFor(() =>
      expect(leaveService.downloadPaper).toHaveBeenCalledWith("tenant-1", "file-9", "supporting-document"),
    );
  });

  it("filters college absences by department", async () => {
    renderCalendar("COLLEGE");
    const department = await screen.findByLabelText("Department");
    await screen.findByRole("option", { name: /Science/ });
    fireEvent.change(department, { target: { value: "department-1" } });
    await waitFor(() =>
      expect(staffLeaveCalendarService.list).toHaveBeenLastCalledWith(
        "tenant-1",
        "institution-1",
        expect.any(String),
        expect.any(String),
        { departmentId: "department-1" },
      ),
    );
  });

  it("filters school absences to class teachers", async () => {
    renderCalendar("SCHOOL");
    fireEvent.click(await screen.findByLabelText("Class teachers only"));
    await waitFor(() =>
      expect(staffLeaveCalendarService.list).toHaveBeenLastCalledWith(
        "tenant-1",
        "institution-1",
        expect.any(String),
        expect.any(String),
        { classTeachersOnly: true },
      ),
    );
  });

  it("uses teacher, class and section wording for a school", async () => {
    renderCalendar("SCHOOL");
    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Staff away" })).toBeInTheDocument();
      expect(screen.getByText(/check cover needs/i)).toBeInTheDocument();
    });
  });

  it("uses faculty, program and semester wording for a college", async () => {
    renderCalendar("COLLEGE");
    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Faculty away" })).toBeInTheDocument();
      expect(screen.getByText(/filter the list by department/i)).toBeInTheDocument();
    });
  });
});
