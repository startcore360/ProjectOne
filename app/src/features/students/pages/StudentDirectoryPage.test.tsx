import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import { StudentDetailPage, StudentDirectoryPage } from "./StudentDirectoryPage";
import { studentApi } from "../api/studentApi";

// Charts are drawn by the library into the DOM; the test checks the figures, not the drawing.

vi.mock("../api/studentApi", () => ({
  studentApi: {
    list: vi.fn(),
    get: vi.fn(),
    update: vi.fn(),
    changeStatus: vi.fn(),
    guardians: vi.fn(),
    guardianPreferencesList: vi.fn(),
    guardianPreferences: vi.fn(),
    linkGuardian: vi.fn(),
    notes: vi.fn(),
    holds: vi.fn(),
    addNote: vi.fn(),
    attendance: vi.fn(),
    results: vi.fn(),
    reportCardPdf: vi.fn(),
    signInEligibility: vi.fn(),
    createSignInAccount: vi.fn(),
  },
}));

const store = configureStore({
  reducer: {
    auth: (state = { user: { tenantId: "tenant-1" } }) => state,
    tenantPermissions: (
      state = {
        current: { allowedActions: ["USER_BULK_UPLOAD", "STUDENT_RECORD_EDIT", "STUDENT_STATUS_CHANGE", "GUARDIAN_LINK"] },
        loading: false,
        error: null,
      },
    ) => state,
  },
});

describe("StudentDirectoryPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(studentApi.list).mockResolvedValue({
      data: {
        items: [
          {
            studentProfileId: "student-1",
            studentCode: "S-001",
            fullName: "Asha Rao",
            status: "ACTIVE",
            institutionId: "inst-1",
          },
        ],
        hasMore: false,
      },
    } as never);
    vi.mocked(studentApi.get).mockResolvedValue({
      data: { full_name: "Asha Rao", student_code: "S-001", status: "ACTIVE" },
    } as never);
    vi.mocked(studentApi.guardians).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.guardianPreferencesList).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.notes).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.holds).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.update).mockResolvedValue({ data: {} } as never);
    vi.mocked(studentApi.linkGuardian).mockResolvedValue({
      data: { studentGuardianLinkId: "link-1" },
    } as never);
    vi.mocked(studentApi.guardianPreferences).mockResolvedValue({ data: {} } as never);
    vi.mocked(studentApi.signInEligibility).mockResolvedValue({
      data: { hasAccount: false, eligible: true, reason: null },
    } as never);
    vi.mocked(studentApi.createSignInAccount).mockResolvedValue({
      data: { name: "Asha Rao", role: "STUDENT", signInName: "S-001", temporaryPassword: "Temp-1" },
    } as never);
  });

  it("BUG-04: shows the class sent with the student to a role that may not read the class list", async () => {
    vi.mocked(studentApi.list).mockResolvedValue({
      data: {
        items: [{ studentProfileId: "student-1", studentCode: "S-001", fullName: "Asha Rao", status: "ACTIVE",
          institutionId: "inst-1", sectionId: "sec-1", classLabel: "Grade 1 - A" }],
        hasMore: false,
      },
    } as never);
    render(
      <Provider store={store}>
        <MemoryRouter>
          <StudentDirectoryPage />
        </MemoryRouter>
      </Provider>,
    );
    expect(await screen.findByText("Grade 1 - A")).toBeInTheDocument();
  });

  it("creates a sign-in account for a student who has none and shows the one-time password", async () => {
    const user = userEvent.setup();
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("tab", { name: "Sign-in & roles" }));
    const button = await screen.findByRole("button", { name: "Create sign-in account" });
    await waitFor(() => expect(button).not.toBeDisabled());
    await user.click(button);
    await waitFor(() =>
      expect(studentApi.createSignInAccount).toHaveBeenCalledWith("tenant-1", "student-1"),
    );
    expect(await screen.findByDisplayValue("Temp-1")).toBeTruthy();
  });

  it("disables the create button and shows the reason when sign-in is not allowed yet", async () => {
    const user = userEvent.setup();
    vi.mocked(studentApi.signInEligibility).mockResolvedValue({
      data: {
        hasAccount: false,
        eligible: false,
        reason: "Student sign-in is turned off for this class. Turn it on first in Setup, Student login.",
      },
    } as never);
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("tab", { name: "Sign-in & roles" }));
    expect(await screen.findByText(/turned off for this class/i)).toBeTruthy();
    expect(screen.getByRole("button", { name: "Create sign-in account" })).toBeDisabled();
    expect(studentApi.createSignInAccount).not.toHaveBeenCalled();
  });

  it("renders the directory and navigates from a student row", async () => {
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students"]}>
          <Routes>
            <Route path="/admin/students" element={<StudentDirectoryPage />} />
            <Route path="/admin/students/:id" element={<div>Student detail route</div>} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    expect(await screen.findByText("Asha Rao")).toBeTruthy();
    fireEvent.click(screen.getByRole("link", { name: /open asha rao/i }));
    expect(await screen.findByText("Student detail route")).toBeTruthy();
  });

  it("sends the selected status filter to the directory API", async () => {
    render(
      <Provider store={store}>
        <MemoryRouter>
          <StudentDirectoryPage />
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByText("Asha Rao");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "SUSPENDED" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() =>
      expect(studentApi.list).toHaveBeenLastCalledWith(
        "tenant-1",
        expect.objectContaining({ status: "SUSPENDED" }),
      ),
    );
  });

  it("edits and saves a student profile through the profile API", async () => {
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    expect(await screen.findByRole("heading", { name: "Asha Rao" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Edit profile" }));
    fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Asha R." } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() =>
      expect(studentApi.update).toHaveBeenCalledWith(
        "tenant-1",
        "student-1",
        expect.objectContaining({ fullName: "Asha R." }),
      ),
    );
  });

  it("UX-23: hides Edit profile and Change status for a role that lacks those actions", async () => {
    const readOnlyStore = configureStore({
      reducer: {
        auth: (state = { user: { tenantId: "tenant-1" } }) => state,
        tenantPermissions: (
          // No STUDENT_RECORD_EDIT / STUDENT_STATUS_CHANGE, and nothing that opens the overview tab,
          // so the detail page lands on the plain Profile tab with the action buttons hidden.
          state = { current: { allowedActions: ["USER_BULK_UPLOAD"] }, loading: false, error: null },
        ) => state,
      },
    });
    render(
      <Provider store={readOnlyStore}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    expect(await screen.findByRole("heading", { name: "Asha Rao" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Edit profile" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Change status" })).toBeNull();
  });

  it("opens student details, adds a guardian, saves preferences and refreshes the guardian list", async () => {
    const user = userEvent.setup();
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("tab", { name: /Guardians/ }));
    await user.click(screen.getByRole("button", { name: "Add guardian" }));
    await user.type(screen.getByLabelText("Full name (Required)"), "Meera Rao");
    await user.type(screen.getByRole("textbox", { name: /Mobile.*\(Required\)/i }), "9876543210");
    await user.type(screen.getByLabelText("Email"), "meera@example.com");
    await user.selectOptions(screen.getByLabelText("Relationship"), "MOTHER");
    await user.click(screen.getByLabelText("Emergency contact"));
    await user.click(screen.getByRole("button", { name: "Save guardian" }));

    await waitFor(() =>
      expect(studentApi.linkGuardian).toHaveBeenCalledWith("tenant-1", "student-1", {
        fullName: "Meera Rao",
        mobile: "+919876543210",
        email: "meera@example.com",
        relationship: "MOTHER",
        isPrimary: true,
      }),
    );
    expect(studentApi.guardianPreferences).toHaveBeenCalledWith("tenant-1", "student-1", "link-1", {
      contactAuthorized: true,
      emergencyContact: true,
      primary: true,
    });
    await waitFor(() => expect(studentApi.guardians).toHaveBeenCalledTimes(2));
    expect(screen.queryByRole("dialog")).toBeNull();
  });
});

describe("StudentDetailPage notes access", () => {
  it("hides notes and does not call the notes API for a role without note actions", async () => {
    vi.clearAllMocks();
    vi.mocked(studentApi.get).mockResolvedValue({
      data: { full_name: "Asha Rao", student_code: "S-001", status: "ACTIVE" },
    } as never);
    vi.mocked(studentApi.guardians).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.guardianPreferencesList).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.holds).mockResolvedValue({ data: [] } as never);
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    expect(screen.queryByText("Immutable notes")).toBeNull();
    expect(screen.getByRole("tab", { name: "Legal holds" })).toBeTruthy();
    expect(studentApi.notes).not.toHaveBeenCalled();
  });
});

describe("StudentDetailPage attendance and results", () => {
  it("shows both tabs only to roles that may view them, with the student's figures", async () => {
    vi.clearAllMocks();
    vi.mocked(studentApi.get).mockResolvedValue({
      data: { full_name: "Asha Rao", student_code: "S-001", status: "ACTIVE" },
    } as never);
    vi.mocked(studentApi.guardians).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.guardianPreferencesList).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.holds).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.attendance).mockResolvedValue({
      data: { summary: { held: 10, present: 8, absent: 2, on_leave: 0 }, entries: [] },
    } as never);
    vi.mocked(studentApi.results).mockResolvedValue({
      data: { results: [], reportCards: [] },
    } as never);
    const viewer = configureStore({
      reducer: {
        auth: (state = { user: { tenantId: "tenant-1" } }) => state,
        tenantPermissions: (
          state = {
            current: { allowedActions: ["ATTENDANCE_VIEW", "RESULT_VIEW"] },
            loading: false,
          },
        ) => state,
      },
    });
    render(
      <Provider store={viewer}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    expect(screen.getByRole("tab", { name: "Results" })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Overview" })).toHaveAttribute("aria-selected", "true");
    expect((await screen.findAllByText("80%")).length).toBeGreaterThan(0);
    fireEvent.click(screen.getByRole("tab", { name: "Attendance" }));
    expect(await screen.findByText("8 of 10")).toBeTruthy();
    expect(studentApi.attendance).toHaveBeenCalledWith("tenant-1", "student-1");
  });
});

describe("StudentDetailPage guardians access (CT-04)", () => {
  const storeWith = (allowedActions: string[]) =>
    configureStore({
      reducer: {
        auth: (state = { user: { tenantId: "tenant-1" } }) => state,
        tenantPermissions: (state = { current: { allowedActions }, loading: false, error: null }) => state,
      },
    });
  const guardian = (id: string, hasLogin: boolean) => ({
    studentGuardianLinkId: id, guardianName: `Guardian ${id}`, relationship: "MOTHER", mobile: "+919876543210",
    status: "ACTIVE", hasLogin, guardianUserAccountId: hasLogin ? "u-9" : null,
  });
  async function openTab(allowedActions: string[], tab: RegExp | string) {
    const user = userEvent.setup();
    render(
      <Provider store={storeWith(allowedActions)}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    await screen.findByRole("heading", { name: "Asha Rao" });
    await user.click(screen.getByRole("tab", { name: tab }));
    return user;
  }

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(studentApi.get).mockResolvedValue({
      data: { full_name: "Asha Rao", student_code: "S-001", status: "ACTIVE" },
    } as never);
    vi.mocked(studentApi.guardians).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.guardianPreferencesList).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.holds).mockResolvedValue({ data: [] } as never);
    vi.mocked(studentApi.signInEligibility).mockResolvedValue({
      data: { hasAccount: false, eligible: true, reason: null },
    } as never);
  });

  it("shows an error, not 'No guardian yet', when the guardians are refused", async () => {
    vi.mocked(studentApi.guardians).mockRejectedValue({ response: { status: 403, data: { error: "Not allowed." } } });
    await openTab(["GUARDIAN_LINK"], /Guardians/);
    expect(await screen.findByText("Guardians could not be shown")).toBeInTheDocument();
    expect(screen.queryByText("No guardian yet")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add guardian" })).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("offers no Add guardian button without GUARDIAN_LINK", async () => {
    await openTab([], /Guardians/);
    expect(await screen.findByText("No guardian yet")).toBeInTheDocument();
    expect(screen.getByText("The School or College Admin can add a parent or guardian.")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add guardian" })).not.toBeInTheDocument();
  });

  it.each([[["GUARDIAN_LINK"], true], [[], false]])("shows guardian sign-in tools for %j: %s", async (actions, shown) => {
    vi.mocked(studentApi.guardians).mockResolvedValue({ data: [guardian("g1", true), guardian("g2", false)] } as never);
    await openTab(actions, "Sign-in & roles");
    await waitFor(() => expect(studentApi.guardians).toHaveBeenCalled());
    await screen.findByRole("button", { name: "Create sign-in account" });
    if (shown) {
      expect(await screen.findByText("Other guardians (contacts)")).toBeInTheDocument();
      expect(screen.getAllByText(/Guardian g1/).length).toBeGreaterThan(0);
    } else {
      expect(screen.queryByText("Other guardians (contacts)")).not.toBeInTheDocument();
      expect(screen.queryByText(/Guardian g1/)).not.toBeInTheDocument();
    }
  });

  it("saves a cleared optional field as empty, so the old value does not come back", async () => {
    vi.mocked(studentApi.get).mockResolvedValue({
      data: { full_name: "Asha Rao", student_code: "S-001", status: "ACTIVE", email: "old@example.com" },
    } as never);
    render(
      <Provider store={store}>
        <MemoryRouter initialEntries={["/admin/students/student-1"]}>
          <Routes>
            <Route path="/admin/students/:studentId" element={<StudentDetailPage />} />
          </Routes>
        </MemoryRouter>
      </Provider>,
    );
    fireEvent.click(await screen.findByRole("button", { name: "Edit profile" }));
    fireEvent.change(screen.getByLabelText("Email"), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() =>
      expect(studentApi.update).toHaveBeenCalledWith("tenant-1", "student-1", expect.objectContaining({ email: "" })),
    );
  });
});
