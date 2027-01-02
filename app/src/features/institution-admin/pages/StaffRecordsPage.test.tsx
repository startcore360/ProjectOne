import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import { staffService, type StaffProfile } from "../api/staffService";
import { userManagementService } from "../../user-management/api/userManagementService";
import { downloadCsv } from "../../../components/common/exportList";
import StaffRecordsPage from "./StaffRecordsPage";

vi.mock("../../../components/common/exportList", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../components/common/exportList")>()),
  downloadCsv: vi.fn(),
}));

vi.mock("../api/staffService", () => ({
  staffService: {
    list: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    listAssignments: vi.fn(),
    addAssignment: vi.fn(),
    endAssignment: vi.fn(),
    listDocuments: vi.fn(),
    attachDocument: vi.fn(),
    verifyDocument: vi.fn(),
    listServiceRecords: vi.fn(),
    addServiceRecord: vi.fn(),
    uploadDocument: vi.fn(),
    profileSummary: vi.fn(),
  },
}));

const staffMember: StaffProfile = {
  id: "staff-1",
  userAccountId: null,
  staffCode: "ST-004",
  fullName: "Taylor Reed",
  employmentStatus: "ACTIVE",
  version: 1,
};

function renderWithActions(allowedActions: string[] = ["STAFF_RECORD_VIEW"], path = "/admin/staff") {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "u-1",
      displayName: "HR Manager",
      tenantId: "tenant-1",
      userType: "STAFF",
      platformRole: null,
      roleCode: "HR_MANAGER",
      roleName: "HR Manager",
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  store.dispatch(
    setTenantPermissions({
      tenantId: "tenant-1",
      userAccountId: "u-1",
      activeRoleCode: "HR_MANAGER",
      activeRoleName: "HR Manager",
      allowedActions,
    }),
  );
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Provider store={store}>
        <Routes>
          <Route path="/admin/staff" element={<StaffRecordsPage />} />
          <Route path="/admin/staff/:staffId" element={<StaffRecordsPage />} />
        </Routes>
      </Provider>
    </MemoryRouter>,
  );
}

describe("StaffRecordsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("Cancel clears the Add staff member form", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [staffMember],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 1 },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    fireEvent.click((await screen.findAllByRole("button", { name: "Add staff member" }))[0]);
    fireEvent.change(screen.getByLabelText(/^Full name/), { target: { value: "Old Person" } });
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    expect(screen.getByLabelText(/^Full name/)).toHaveValue("");
  });

  it("loads staff records and renders the scoped directory", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [staffMember],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 1 },
    });

    renderWithActions();

    expect(await screen.findByText("Taylor Reed")).toBeInTheDocument();
    const directoryButton = screen.getByRole("button", { name: /Taylor Reed/ }).closest("tr");
    expect(directoryButton).toHaveTextContent("ST-004");
    expect(directoryButton).toHaveTextContent("Active");
    expect(screen.queryByText("No staff records found")).not.toBeInTheDocument();
  });

  it("shows the saved mobile, personal email, birth date and ID on the Profile tab to staff managers (QA bug 5)", async () => {
    const full = {
      ...staffMember,
      personalMobile: "+919876543210",
      personalEmail: "taylor@gmail.com",
      dateOfBirth: "1990-04-02",
      nationalIdLast4: "1234",
    };
    vi.mocked(staffService.list).mockResolvedValue({
      items: [full],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 1 },
    });
    vi.mocked(staffService.get).mockResolvedValue({ data: full, etag: "\"1\"" } as never);
    vi.mocked(staffService.listAssignments).mockResolvedValue([] as never);
    vi.mocked(staffService.listDocuments).mockResolvedValue([] as never);
    vi.mocked(staffService.listServiceRecords).mockResolvedValue([] as never);
    vi.mocked(staffService.profileSummary).mockResolvedValue({ roles: [], subjects: [] } as never);
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"], "/admin/staff/staff-1");

    fireEvent.click(await screen.findByRole("tab", { name: "Profile" }));

    expect(await screen.findByText("+919876543210")).toBeInTheDocument();
    expect(screen.getByText("taylor@gmail.com")).toBeInTheDocument();
    expect(screen.getByText("1990-04-02")).toBeInTheDocument();
    expect(screen.getByText("National ID (last 4)")).toBeInTheDocument();
  });

  it("searches as you type after a short pause, and shows everyone again when cleared (QA S6)", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    renderWithActions();
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    vi.mocked(staffService.list).mockClear();

    fireEvent.change(screen.getByPlaceholderText("Search staff name or code"), { target: { value: "tay" } });
    await waitFor(() => expect(staffService.list).toHaveBeenCalledWith("tenant-1", "tay"));

    vi.mocked(staffService.list).mockClear();
    fireEvent.change(screen.getByPlaceholderText("Search staff name or code"), { target: { value: "" } });
    await waitFor(() => expect(staffService.list).toHaveBeenCalledWith("tenant-1", ""));
  });

  it("shows a retryable error rather than a misleading empty directory when loading fails", async () => {
    vi.mocked(staffService.list).mockRejectedValue(new Error("Directory unavailable"));

    renderWithActions();

    expect(await screen.findByText("Could not load staff")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Retry" })).toBeInTheDocument();
    expect(screen.queryByText("No staff records found")).not.toBeInTheDocument();
  });

  it("shows profile creation only to a role with staff-management permission", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });

    const { rerender } = renderWithActions(["STAFF_RECORD_VIEW"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    expect(screen.queryByRole("button", { name: "Add staff member" })).not.toBeInTheDocument();

    // The same route can expose management actions when the server supplies the management grant.
    const store = configureStore({
      reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
    });
    store.dispatch(
      setUser({
        id: "u-1",
        displayName: "HR Manager",
        tenantId: "tenant-1",
        userType: "STAFF",
        platformRole: null,
        roleCode: "HR_MANAGER",
        roleName: "HR Manager",
        photoUrl: null,
        mustChangePassword: false,
      }),
    );
    store.dispatch(
      setTenantPermissions({
        tenantId: "tenant-1",
        userAccountId: "u-1",
        activeRoleCode: "HR_MANAGER",
        activeRoleName: "HR Manager",
        allowedActions: ["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"],
      }),
    );
    rerender(
      <MemoryRouter initialEntries={["/admin/staff"]}>
        <Provider store={store}>
          <StaffRecordsPage />
        </Provider>
      </MemoryRouter>,
    );
    expect(screen.getAllByRole("button", { name: "Add staff member" }).length).toBeGreaterThan(0);
  });
  it("paginates a long staff directory and reports the visible page", async () => {
    const staffRows = Array.from({ length: 12 }, (_, index) => ({
      ...staffMember,
      id: `staff-${index + 1}`,
      staffCode: `ST-${String(index + 1).padStart(3, "0")}`,
      fullName: `Staff Member ${index + 1}`,
    }));
    vi.mocked(staffService.list).mockResolvedValue({
      items: staffRows,
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: staffRows.length },
    });

    renderWithActions();

    expect(await screen.findByText("Staff Member 1")).toBeInTheDocument();
    expect(screen.getByText("Page 1 of 2")).toBeInTheDocument();
    expect(screen.queryByText("Staff Member 11")).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Next" }));

    expect(screen.getByText("Page 2 of 2")).toBeInTheDocument();
    expect(screen.getByText("Staff Member 11")).toBeInTheDocument();
    expect(screen.queryByText("Staff Member 1")).not.toBeInTheDocument();
  });

  it("lets Admin explicitly set staff leave category when creating a profile", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    const category = within(modal).getByLabelText(/^Staff category/);
    expect(category).toBeInTheDocument();
    expect(
      within(category).getByRole("option", { name: "Not set yet" }),
    ).toBeInTheDocument();
    fireEvent.change(category, { target: { value: "TEACHING" } });
    expect(category).toHaveValue("TEACHING");
  });

  it("lets Admin enter employment type, qualification and experience when adding staff, and sends them", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    vi.mocked(staffService.create).mockResolvedValue({
      staff: staffMember,
      login: { userAccountId: "u9", email: "a@b.c" },
    } as never);
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    fireEvent.change(within(modal).getByLabelText(/^Full name/), { target: { value: "Asha Rao" } });
    fireEvent.change(within(modal).getByLabelText(/^Official email/), {
      target: { value: "asha@school.test" },
    });
    fireEvent.change(within(modal).getByLabelText("Employment type"), {
      target: { value: "PART_TIME" },
    });
    fireEvent.change(within(modal).getByLabelText("Highest qualification"), {
      target: { value: "MSc Mathematics" },
    });
    fireEvent.change(within(modal).getByLabelText("Experience (years)"), {
      target: { value: "8.5" },
    });
    fireEvent.submit(modal.querySelector("form") as HTMLFormElement);
    await waitFor(() => expect(staffService.create).toHaveBeenCalled());
    expect(vi.mocked(staffService.create).mock.calls[0][1]).toMatchObject({
      employmentType: "PART_TIME",
      qualification: "MSc Mathematics",
      experienceYears: 8.5,
    });
  });

  it("marks each wrong field in the add staff form and says what is wrong", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");

    fireEvent.change(within(modal).getByLabelText(/Full name/), { target: { value: "Lily" } });
    fireEvent.change(within(modal).getByLabelText(/Official email/), { target: { value: "lily@school.edu" } });
    // Past years are fine now (QA S4a); only dates before 1950 or in the future are refused.
    fireEvent.change(within(modal).getByLabelText(/^Joined on/), { target: { value: "1949-06-01" } });
    fireEvent.click(within(modal).getByText("More details (optional)"));
    fireEvent.change(within(modal).getByLabelText("Emergency contact relationship"), { target: { value: "12345" } });
    fireEvent.click(within(modal).getByRole("button", { name: "Create staff account and profile" }));

    expect(await within(modal).findByText("Check the joining date: it is before 1950.")).toBeInTheDocument();
    expect(within(modal).getByText("Use letters only, for example Spouse or Father.")).toBeInTheDocument();
    // The summary names every field to fix (D9), and no toast promises red fields that are not there.
    // Joined on, the relationship, and the emergency name and mobile a relationship now needs
    // (an emergency contact is a name and a mobile together, the same rule as the server).
    expect(within(modal).getByText("Fix 4 details before saving:")).toBeInTheDocument();
    expect(within(modal).getByRole("link", { name: "Joined on" })).toBeInTheDocument();
    expect(within(modal).getByRole("link", { name: "Emergency contact relationship" })).toBeInTheDocument();
    expect(within(modal).getByRole("link", { name: "Emergency contact name" })).toBeInTheDocument();
    expect(within(modal).getByRole("link", { name: "Emergency contact mobile" })).toBeInTheDocument();
    expect(staffService.create).not.toHaveBeenCalled();
  });

  it("shows the server's message under the Staff ID field when that ID is already used", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    vi.mocked(staffService.create).mockRejectedValue({
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          code: "DUPLICATE_RESOURCE",
          message: "Staff code is invalid or already used in this tenant.",
          fieldErrors: { staffCode: "Staff code is invalid or already used in this tenant." },
        },
      },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    fireEvent.change(within(modal).getByLabelText(/Full name/), { target: { value: "Rani" } });
    fireEvent.change(within(modal).getByLabelText(/Official email/), { target: { value: "rani@school.edu" } });
    fireEvent.change(within(modal).getByLabelText(/Staff ID/), { target: { value: "9900" } });
    fireEvent.click(within(modal).getByRole("button", { name: "Create staff account and profile" }));

    await waitFor(() => expect(staffService.create).toHaveBeenCalled());
    expect(await within(modal).findByText("Staff code is invalid or already used in this tenant.", { selector: "p" })).toBeInTheDocument();
    expect(within(modal).getByLabelText(/Staff ID/)).toHaveAttribute("aria-invalid", "true");
  });

  it("marks Official email red when the server says the login email is already used (QA bug 4)", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    vi.mocked(staffService.create).mockRejectedValue({
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          code: "DUPLICATE_RESOURCE",
          message: "A user with email 'raju@edu.com' already exists in this tenant.",
          // The account layer names the field "email"; the form calls it officialEmail.
          fieldErrors: { email: "A user with email 'raju@edu.com' already exists in this tenant." },
        },
      },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    fireEvent.change(within(modal).getByLabelText(/Full name/), { target: { value: "raju" } });
    fireEvent.change(within(modal).getByLabelText(/Official email/), { target: { value: "raju@edu.com" } });
    fireEvent.click(within(modal).getByRole("button", { name: "Create staff account and profile" }));

    await waitFor(() => expect(staffService.create).toHaveBeenCalled());
    await waitFor(() => expect(within(modal).getByLabelText(/Official email/)).toHaveAttribute("aria-invalid", "true"));
    expect(within(modal).getByText("Fix 1 detail before saving:")).toBeInTheDocument();
    expect(within(modal).getByRole("link", { name: "Official email (login)" })).toBeInTheDocument();
    expect(within(modal).queryByText(/marked in red/)).not.toBeInTheDocument();
  });

  it("shows the server's own message when its error names no field on this form", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    vi.mocked(staffService.create).mockRejectedValue({
      isAxiosError: true,
      response: {
        status: 422,
        data: {
          code: "BUSINESS_RULE",
          message: "Employment status cannot be LEFT for a new staff member.",
          fieldErrors: { employmentStatus: "Employment status cannot be LEFT for a new staff member." },
        },
      },
    });
    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    fireEvent.change(within(modal).getByLabelText(/Full name/), { target: { value: "Rani" } });
    fireEvent.change(within(modal).getByLabelText(/Official email/), { target: { value: "rani@school.edu" } });
    fireEvent.click(within(modal).getByRole("button", { name: "Create staff account and profile" }));

    expect(await within(modal).findByText("Employment status cannot be LEFT for a new staff member.")).toBeInTheDocument();
    expect(within(modal).queryByText(/before saving/)).not.toBeInTheDocument();
  });

  it("fires blur-triggered format validation on mobile field in add staff modal", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });

    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());

    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    const mobileInput = within(modal).getByRole("textbox", { name: /^Mobile number/ });
    // Letters are dropped as they are typed; a number that is too short for the chosen country is flagged.
    fireEvent.change(mobileInput, { target: { value: "98765" } });
    fireEvent.blur(mobileInput);

    await waitFor(() => {
      expect(mobileInput).toHaveAttribute("aria-invalid", "true");
      expect(within(modal).getByRole("alert")).toHaveTextContent(
        "A mobile number for India has 10 digits, for example 9876543210.",
      );
    });
  });

  it("fires blur-triggered validation on full name and official email in add staff modal", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });

    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());

    fireEvent.click(screen.getAllByRole("button", { name: "Add staff member" })[0]);
    const modal = screen.getByRole("dialog");
    const nameInput = within(modal).getByLabelText("Full name (Required)");
    fireEvent.focus(nameInput);
    fireEvent.blur(nameInput);

    await waitFor(() => {
      expect(nameInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("new-staff-full-name-error")).toHaveTextContent(
        "Full name is required.",
      );
    });

    const emailInput = within(modal).getByLabelText("Official email (login) (Required)");
    fireEvent.change(emailInput, { target: { value: "invalid-email" } });
    fireEvent.blur(emailInput);

    await waitFor(() => {
      expect(emailInput).toHaveAttribute("aria-invalid", "true");
      expect(document.getElementById("new-staff-official-email-error")).toHaveTextContent(
        "Enter a valid email address.",
      );
    });
  });

  it("lets a staff manager add a management user from the Staff page, and nobody else", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });

    const { unmount } = renderWithActions(["STAFF_RECORD_VIEW"]);
    await waitFor(() => expect(staffService.list).toHaveBeenCalled());
    expect(screen.queryByRole("button", { name: /^More/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add management user" })).not.toBeInTheDocument();
    unmount();

    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    fireEvent.click(await screen.findByRole("button", { name: /^More/ }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Add management user" }));
    expect(
      screen.getByRole("dialog", { name: /Create governance or top user/i }),
    ).toBeInTheDocument();
  });

  it("makes the header follow the Governance tab: its own add button and its own export (QA S8)", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [staffMember],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 1 },
    });
    const governance = [
      { userAccountId: "g1", displayName: "Meera Rao", email: "meera@school.edu", mobile: "+919876543210", roleCode: "MANAGEMENT", roleName: "Management", status: "ACTIVE" as const },
    ];
    const listTopUsers = vi.spyOn(userManagementService, "listTopUsers").mockResolvedValue({ data: governance } as never);

    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE", "TENANT_TOP_USERS_CREATE"]);
    expect(await screen.findByText("Taylor Reed")).toBeInTheDocument();
    // Staff tab: staff button, staff export, staff More menu.
    expect(screen.getByRole("button", { name: "Add staff member" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add governance member" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Export/ }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Download for Excel" }));
    expect(downloadCsv).toHaveBeenLastCalledWith(
      "staff",
      expect.arrayContaining([expect.arrayContaining(["Staff ID"])]),
      [staffMember],
    );

    fireEvent.click(screen.getByRole("tab", { name: "Governance" }));
    expect(await screen.findByText("Meera Rao")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add governance member" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add staff member" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^More/ })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /^Export/ }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Download for Excel" }));
    const [fileName, columns, rows] = vi.mocked(downloadCsv).mock.lastCall as unknown as [
      string,
      [(row: unknown) => unknown, string][],
      unknown[],
    ];
    expect(fileName).toBe("governance");
    expect(columns.map(([, header]) => header)).toEqual(["Name", "Role", "Email", "Mobile", "Status"]);
    expect(columns.map(([read]) => read(governance[0]))).toEqual([
      "Meera Rao",
      "Management",
      "meera@school.edu",
      "+919876543210",
      "Active",
    ]);
    expect(rows).toEqual(governance);

    fireEvent.click(screen.getByRole("button", { name: "Add governance member" }));
    expect(screen.getByRole("dialog", { name: /Create governance or top user/i })).toBeInTheDocument();
    listTopUsers.mockRestore();
  });

  it("hides Add governance member from a role without TENANT_TOP_USERS_CREATE", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 0 },
    });
    const listTopUsers = vi.spyOn(userManagementService, "listTopUsers").mockResolvedValue({ data: [] } as never);

    renderWithActions(["STAFF_RECORD_VIEW", "STAFF_RECORD_MANAGE"]);
    fireEvent.click(await screen.findByRole("tab", { name: "Governance" }));
    expect(await screen.findByText("No governance users yet")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add governance member" })).not.toBeInTheDocument();
    listTopUsers.mockRestore();
  });

  it("BC-10: filters the staff list by role", async () => {
    vi.mocked(staffService.list).mockResolvedValue({
      items: [
        { ...staffMember, roleNames: ["Class Teacher"] },
        { ...staffMember, id: "staff-2", staffCode: "ST-005", fullName: "Morgan Lee", roleNames: [] },
      ],
      page: { limit: 100, nextCursor: null, hasMore: false, totalCount: 2 },
    });
    renderWithActions();
    await screen.findByText("Taylor Reed");
    fireEvent.change(screen.getByLabelText("Role"), { target: { value: "Class Teacher" } });
    expect(screen.queryByText("Morgan Lee")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Role"), { target: { value: "NONE" } });
    expect(screen.getByText("Morgan Lee")).toBeInTheDocument();
    expect(screen.queryByText("Taylor Reed")).not.toBeInTheDocument();
  });
});
