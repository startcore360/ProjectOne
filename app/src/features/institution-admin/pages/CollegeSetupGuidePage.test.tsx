import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import CollegeSetupGuidePage from "./CollegeSetupGuidePage";
import { institutionService } from "../api/institutionService";

const hookState = vi.hoisted(() => ({
  institutions: [{ institutionId: "inst-1", institutionName: "Manoj College", institutionType: "COLLEGE" }] as { institutionId: string; institutionName: string; institutionType: string }[],
}));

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
    useInstitutions: () => ({ institutions: hookState.institutions, loading: false, error: null, reload: vi.fn() }),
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
        <CollegeSetupGuidePage />
      </MemoryRouter>
    </Provider>,
  );
}

const base = {
  academicSessionId: "s1", sessionLabel: "2026-27", sessions: 1, classes: 0, sections: 0, subjects: 0, classSubjects: 0,
  classesWithSubjects: 0, teacherSlotsNeeded: 0, teacherSlotsFilled: 0, classTeachersSet: 0, weeklyOffRules: 0, bellSchedules: 0, timetableSlots: 0,
};

describe("CollegeSetupGuidePage", () => {
  beforeEach(() => {
    vi.mocked(institutionService.getSetupStatus).mockReset();
    hookState.institutions = [{ institutionId: "inst-1", institutionName: "Manoj College", institutionType: "COLLEGE" }];
  });

  it("shows the title, progress and the next step", async () => {
    vi.mocked(institutionService.getSetupStatus).mockResolvedValue(base);
    renderPage();
    expect(screen.getByText("Set up your college")).toBeInTheDocument();
    expect(await screen.findByText("1 of 13 steps done")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add departments" })).toBeInTheDocument();
  });

  it("shows a plain error with a retry button", async () => {
    vi.mocked(institutionService.getSetupStatus).mockRejectedValue(new Error("boom"));
    renderPage();
    expect(await screen.findByRole("alert")).toBeInTheDocument();
    vi.mocked(institutionService.getSetupStatus).mockResolvedValue(base);
    screen.getByRole("button", { name: "Try again" }).click();
    await waitFor(() => expect(screen.getByText("1 of 13 steps done")).toBeInTheDocument());
  });

  it("shows an empty state when there is no college", () => {
    hookState.institutions = [];
    renderPage();
    expect(screen.getByText("No college to set up")).toBeInTheDocument();
  });
});
