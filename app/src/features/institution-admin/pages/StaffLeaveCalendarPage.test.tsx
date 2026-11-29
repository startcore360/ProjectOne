import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import { institutionService } from "../api/institutionService";
import { staffLeaveCalendarService } from "../api/staffLeaveCalendarService";
import StaffLeaveCalendarPage from "./StaffLeaveCalendarPage";

vi.mock("../api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));
vi.mock("../api/staffLeaveCalendarService", () => ({
  staffLeaveCalendarService: { list: vi.fn() },
}));

function renderCalendar(institutionType: "SCHOOL" | "COLLEGE") {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "user-1", displayName: "Admin", roleCode: "ADMIN", roleName: "Admin",
    tenantId: "tenant-1", userType: "STAFF", platformRole: null, photoUrl: null,
    mustChangePassword: false,
  }));
  vi.mocked(institutionService.listInstitutions).mockResolvedValue({
    items: [{ institutionId: "institution-1", institutionType }],
  } as never);
  vi.mocked(staffLeaveCalendarService.list).mockResolvedValue({ data: [] } as never);
  return render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/university/institutions/institution-1/leave-calendar"]}>
        <Routes>
          <Route path="/university/institutions/:institutionId/leave-calendar" element={<StaffLeaveCalendarPage />} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

describe("StaffLeaveCalendarPage school and college language", () => {
  beforeEach(() => vi.clearAllMocks());

  it("uses teacher, class and section wording for a school", async () => {
    renderCalendar("SCHOOL");
    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Teachers and staff away" })).toBeInTheDocument();
      expect(screen.getByText(/class and section cover/i)).toBeInTheDocument();
    });
  });

  it("uses faculty, program and semester wording for a college", async () => {
    renderCalendar("COLLEGE");
    await waitFor(() => {
      expect(screen.getByRole("heading", { name: "Faculty and staff away" })).toBeInTheDocument();
      expect(screen.getByText(/program and semester cover/i)).toBeInTheDocument();
    });
  });
});
