import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import SchoolSetupGuidePage from "./SchoolSetupGuidePage";
import { institutionService } from "../api/institutionService";

vi.mock("../api/institutionService", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../api/institutionService")>();
  return {
    ...actual,
    institutionService: { ...actual.institutionService, getSetupStatus: vi.fn(), listInstitutions: vi.fn() },
  };
});
vi.mock("../../../hooks", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../../../hooks")>();
  return {
    ...actual,
    useInstitutions: () => ({
      institutions: [{ institutionId: "inst-1", institutionName: "Manoj School", institutionType: "SCHOOL" }],
      loading: false,
      error: null,
      reload: vi.fn(),
    }),
  };
});
vi.mock("../hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "inst-1" }));

function renderPage() {
  const store = configureStore({
    reducer: { auth: () => ({ user: { tenantId: "t-1" } }), tenantPermissions: () => ({ current: null }) },
  });
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <SchoolSetupGuidePage />
      </MemoryRouter>
    </Provider>,
  );
}

const base = {
  academicSessionId: "s1", sessionLabel: "2026-27", sessions: 1, classes: 0, sections: 0, subjects: 0, classSubjects: 0,
  classesWithSubjects: 0, teacherSlotsNeeded: 0, teacherSlotsFilled: 0, classTeachersSet: 0, weeklyOffRules: 0, bellSchedules: 0, timetableSlots: 0,
};

describe("SchoolSetupGuidePage", () => {
  beforeEach(() => vi.mocked(institutionService.getSetupStatus).mockReset());

  it("shows progress, marks the year done and offers the next step", async () => {
    vi.mocked(institutionService.getSetupStatus).mockResolvedValue(base);
    renderPage();
    expect(await screen.findByText("1 of 9 steps done")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add classes" })).toBeInTheDocument();
    expect(screen.getByText("Current year: 2026-27")).toBeInTheDocument();
  });

  it("shows a plain error with a retry button when the progress cannot be loaded", async () => {
    vi.mocked(institutionService.getSetupStatus).mockRejectedValue(new Error("boom"));
    renderPage();
    expect(await screen.findByRole("alert")).toBeInTheDocument();
    vi.mocked(institutionService.getSetupStatus).mockResolvedValue(base);
    screen.getByRole("button", { name: "Try again" }).click();
    await waitFor(() => expect(screen.getByText("1 of 9 steps done")).toBeInTheDocument());
  });
});
