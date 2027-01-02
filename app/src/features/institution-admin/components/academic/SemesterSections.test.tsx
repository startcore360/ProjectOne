import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import authReducer from "../../../../store/slices/authSlice";
import tenantPermissionsReducer from "../../../../store/slices/tenantPermissionsSlice";
import { institutionService, type SectionItem } from "../../api/institutionService";
import { staffService } from "../../api/staffService";
import { SemesterSections } from "./SemesterSections";

const semester = {
  semesterId: "sem-1",
  institutionId: "i-1",
  programYearId: "py-1",
  semesterNumber: 1,
  label: "Semester 1",
  startDate: null,
  endDate: null,
};

const section = (over: Partial<SectionItem>): SectionItem => ({
  sectionId: "sec-a",
  institutionId: "i-1",
  academicSessionId: "ses-1",
  semesterId: "sem-1",
  classId: null,
  sectionName: "A",
  status: "ACTIVE",
  capacity: 60,
  rowVersion: 3,
  ...over,
});

function renderSections() {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  render(
    <MemoryRouter>
      <Provider store={store}>
        <SemesterSections
          tenantId="t-1"
          institutionId="i-1"
          departmentId="d-1"
          semesters={[semester]}
          readOnly={false}
        />
      </Provider>
    </MemoryRouter>,
  );
}

describe("SemesterSections", () => {
  beforeEach(() => {
    vi.spyOn(institutionService, "listAcademicSessions").mockResolvedValue([
      { academicSessionId: "ses-1", status: "ACTIVE" },
    ] as unknown as Awaited<ReturnType<typeof institutionService.listAcademicSessions>>);
    vi.spyOn(institutionService, "listSections").mockResolvedValue([]);
  });
  afterEach(() => vi.restoreAllMocks());

  it("adds a section to the semester in the current year", async () => {
    const create = vi
      .spyOn(institutionService, "createSection")
      .mockResolvedValue(section({ sectionName: "B" }));
    renderSections();
    const add = await screen.findByRole("button", { name: "Add section to Semester 1" });
    fireEvent.click(add);
    fireEvent.change(screen.getByLabelText(/Section name/), { target: { value: "B" } });
    fireEvent.change(screen.getByLabelText(/Capacity/), { target: { value: "40" } });
    fireEvent.click(screen.getByRole("button", { name: "Save section" }));
    await waitFor(() =>
      expect(create).toHaveBeenCalledWith("t-1", "i-1", {
        academicSessionId: "ses-1",
        semesterId: "sem-1",
        sectionName: "B",
        capacity: 40,
      }),
    );
  });

  it("shows the mentor name, or that there is none", async () => {
    vi.spyOn(institutionService, "listSections").mockResolvedValue([
      section({ mentorName: "Dr. Ada", mentorStaffAssignmentId: "sa-1" }),
      section({ sectionId: "sec-b", sectionName: "B" }),
    ]);
    renderSections();
    expect(await screen.findByText("Dr. Ada")).toBeInTheDocument();
    expect(screen.getByText("No mentor yet")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Change mentor" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Assign mentor" })).toBeInTheDocument();
  });

  it("explains an empty faculty list and links to the staff page", async () => {
    vi.spyOn(institutionService, "listSections").mockResolvedValue([section({})]);
    const lookup = vi.spyOn(staffService, "teacherLookup").mockResolvedValue([]);
    renderSections();
    fireEvent.click(await screen.findByRole("button", { name: "Assign mentor" }));
    expect(
      await screen.findByText(/No faculty are posted to this department yet/),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /staff page/i })).toHaveAttribute("href", "/admin/staff");
    expect(screen.queryByRole("combobox")).not.toBeInTheDocument();
    expect(lookup).toHaveBeenCalledWith("t-1", "i-1", "MENTOR_ASSIGN", "d-1");
  });

  it("shows an error state and retries", async () => {
    const list = vi
      .spyOn(institutionService, "listSections")
      .mockRejectedValueOnce(new Error("boom"))
      .mockResolvedValue([]);
    renderSections();
    expect(await screen.findByText("Sections could not be loaded")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("No sections yet")).toBeInTheDocument();
    expect(list).toHaveBeenCalledTimes(2);
  });
});
