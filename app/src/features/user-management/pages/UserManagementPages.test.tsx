import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Provider } from "react-redux";
import { configureStore } from "@reduxjs/toolkit";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { userManagementService } from "../api/userManagementService";
import { GuardianManagementPanel, StudentStatusPanel, UserDetailPage, UserListPage } from "./UserManagementPages";
import { academicService } from "../../institution-admin/api/academicService";
import { guardianService } from "../api/guardianService";
import { institutionService } from "../../institution-admin/api/institutionService";
import { clearInstitutionsCache } from "../../../hooks";
import { feedback } from "../../../hooks/useFeedback";

vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listInstitutions: vi.fn(),
    listDepartments: vi.fn(),
  },
}));

vi.mock("../../institution-admin/api/academicService", () => ({
  academicService: {
    changeStudentStatus: vi.fn(),
    getStudentStatus: vi.fn(),
  },
}));

vi.mock("../api/guardianService", () => ({
  guardianService: {
    listGuardianLinks: vi.fn(),
    linkGuardian: vi.fn(),
    requestGuardianChange: vi.fn(),
    decideGuardianChange: vi.fn(),
  },
}));

vi.mock("../api/userManagementService", () => ({
  userManagementService: {
    listUsers: vi.fn(),
    getUser: vi.fn(),
    updateUser: vi.fn(),
    deactivateUser: vi.fn(),
    resetPassword: vi.fn(),
    unlockUser: vi.fn(),
    // The temporary-password card asks the server; here nobody is waiting.
    showTemporaryPassword: vi.fn(() => Promise.reject(new Error("none"))),
    // E1-S5: the Users page reads the user limit for its banner; no limit means no banner.
    getUserLimit: vi.fn(() => Promise.resolve({ data: { limit: null, active: 0, percent: 0 } })),
    requestUpgrade: vi.fn(),
    checkCreateUserAuthorization: vi.fn(),
    createUser: vi.fn(),
    getImportTemplate: vi.fn(),
    createUserImport: vi.fn(),
    getImportJob: vi.fn(),
    listImportErrors: vi.fn(),
    startImport: vi.fn(),
    createTopUser: vi.fn(),
  },
}));

function storeWithTenantUser(tenantId: string | null = "tenant-1") {
  const store = configureStore({ reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer } });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Jordan Lee",
      tenantId,
      userType: "STAFF",
      platformRole: null,
      roleCode: null,
      roleName: null,
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  return store;
}

const ALL_USER_ACTIONS = ["USER_VIEW", "USER_CREATE", "USER_BULK_UPLOAD", "STAFF_RECORD_MANAGE"];

function renderList(tenantId: string | null = "tenant-1", allowedActions?: string[]) {
  const store = storeWithTenantUser(tenantId);
  if (tenantId && allowedActions) {
    // An institution role with no institution yet: the page waits instead of loading by itself.
    store.dispatch(setTenantPermissions({
      tenantId, userAccountId: "u1", activeRoleCode: "SCHOOL_ADMIN", activeRoleName: "Admin",
      scopeType: "INSTITUTION", allowedActions,
    }));
  }
  return render(
    <Provider store={store}>
      <MemoryRouter>
        <UserListPage />
      </MemoryRouter>
    </Provider>,
  );
}

function renderDetail(initialPath: string, tenantId: string | null = "tenant-1") {
  return render(
    <Provider store={storeWithTenantUser(tenantId)}>
      <MemoryRouter initialEntries={[initialPath]}>
        <Routes>
          <Route path="/admin/users/:userId" element={<UserDetailPage />} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

const sampleUser = {
  userAccountId: "ua-1",
  userType: "STAFF" as const,
  displayName: "Avery Admin",
  email: "avery@example.edu",
  mobile: "+15550001111",
  status: "ACTIVE" as const,
};

describe("UserListPage", () => {
  beforeEach(() => {
    clearInstitutionsCache();
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({ items: [] } as never);
    vi.spyOn(feedback, "success").mockReturnValue("t");
    vi.spyOn(feedback, "info").mockReturnValue("t");
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  it("shows a not-available state for a non-tenant (platform) account", () => {
    renderList(null);
    expect(screen.getByText(/This screen is for school or college accounts/i)).toBeInTheDocument();
  });

  it("shows an empty prompt before any scope has been loaded", () => {
    renderList();
    expect(screen.getByText(/No users loaded yet/i)).toBeInTheDocument();
  });

  it("loads and shows users for the tenant scope", async () => {
    vi.mocked(userManagementService.listUsers).mockResolvedValueOnce({
      data: { users: [sampleUser] },
    } as never);
    renderList();

    fireEvent.click(screen.getByRole("button", { name: /^Search$/i }));

    await waitFor(() => expect(screen.getByText("Avery Admin")).toBeInTheDocument());
    expect(userManagementService.listUsers).toHaveBeenCalledWith("tenant-1", { scopeType: "TENANT" });
  });

  it("shows a permission-denied state on a 403", async () => {
    vi.mocked(userManagementService.listUsers).mockRejectedValueOnce({
      isAxiosError: true,
      response: { status: 403, data: {} },
    });
    renderList();

    fireEvent.click(screen.getByRole("button", { name: /^Search$/i }));

    await waitFor(() => expect(screen.getByText("Permission denied")).toBeInTheDocument());
  });

  it("never shows the reserved SYSTEM account as a row or offers System as a Type filter", async () => {
    vi.mocked(userManagementService.listUsers).mockResolvedValueOnce({
      data: {
        users: [
          sampleUser,
          { ...sampleUser, userAccountId: "sys-1", userType: "SYSTEM", displayName: "EDU 360 System", email: null },
        ],
      },
    } as never);
    renderList();

    fireEvent.click(screen.getByRole("button", { name: /^Search$/i }));

    await waitFor(() => expect(screen.getByText("Avery Admin")).toBeInTheDocument());
    expect(screen.queryByText("EDU 360 System")).not.toBeInTheDocument();
    const typeFilter = screen.getByLabelText("Type") as HTMLSelectElement;
    const optionValues = Array.from(typeFilter.options).map((option) => option.value);
    expect(optionValues).not.toContain("SYSTEM");
    expect(optionValues).toContain("STAFF");
  });

  it("hides every create option from a view-only role such as the Accountant", () => {
    renderList("tenant-1", ["USER_VIEW"]);
    expect(screen.queryByRole("button", { name: /^Create user$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /More/i })).not.toBeInTheDocument();
    expect(screen.getByText("See the sign-in accounts of your institution.")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /^Search$/i })).toBeInTheDocument();
  });

  it("shows a Vice Principal only the options that role holds", () => {
    renderList("tenant-1", ["USER_VIEW", "USER_CREATE"]);
    expect(screen.getByRole("button", { name: /^Create user$/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /More/i }));
    expect(screen.getByRole("menuitem", { name: "Add a student" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: /Bulk import/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Add staff" })).not.toBeInTheDocument();
  });

  // Secondary user actions live in the page's "More" menu.
  const openMoreAction = (name: RegExp) => {
    fireEvent.click(screen.getByRole("button", { name: /More/i }));
    fireEvent.click(screen.getByRole("menuitem", { name }));
  };

  it("opens the create-user authorization check dialog without claiming to create an account", async () => {
    vi.mocked(userManagementService.checkCreateUserAuthorization).mockResolvedValueOnce({
      data: { actionCode: "USER_CREATE", reasonCode: "ALLOWED", message: "Authorized to create a user in this scope." },
    } as never);
    renderList("tenant-1", ALL_USER_ACTIONS);

    openMoreAction(/Check if I can create a user/i);
    expect(screen.getByText(/does not create an account/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Check authorization/i }));
    await waitFor(() => expect(screen.getByText(/Authorized to create a user/i)).toBeInTheDocument());
  });

  it("opens create user modal, collects info with DPDP notice, provisions user, and shows temporary password", async () => {
    vi.mocked(userManagementService.createUser).mockResolvedValueOnce({
      data: {
        userAccountId: "new-user-1",
        displayName: "Dr. Anita Sharma",
        email: "anita.sharma@northbridge.edu.in",
        mobile: "+919876543210",
        userType: "STAFF",
        status: "PENDING_ACTIVATION",
        temporaryPassword: "temp-pwd-secure-123",
        initialRoleCode: "TEACHER",
        message: "User created and Keycloak account provisioned successfully.",
      },
    } as never);

    renderList("tenant-1", ALL_USER_ACTIONS);

    fireEvent.click(screen.getByRole("button", { name: /^Create user$/i }));
    expect(screen.getByRole("heading", { name: "Create user account" })).toBeInTheDocument();
    expect(screen.getByText(/DPDP Act 2023 & UIDAI Guidelines/i)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Full name/i), { target: { value: "Dr. Anita Sharma" } });
    fireEvent.change(screen.getByLabelText(/Email address/i), { target: { value: "anita.sharma@northbridge.edu.in" } });
    fireEvent.change(screen.getByRole("textbox", { name: /Mobile number/i }), { target: { value: "9876543210" } });
    fireEvent.change(screen.getByLabelText(/Aadhaar or national ID/i), { target: { value: "5678" } });

    const modal = screen.getByRole("dialog", { name: "Create user account" });
    fireEvent.click(within(modal).getByRole("button", { name: /^Create user$/i }));

    await waitFor(() => expect(screen.getByRole("heading", { name: "User created successfully" })).toBeInTheDocument());
    expect(screen.getByDisplayValue("temp-pwd-secure-123")).toBeInTheDocument();
    expect(userManagementService.createUser).toHaveBeenCalledWith("tenant-1", expect.objectContaining({
      displayName: "Dr. Anita Sharma",
      email: "anita.sharma@northbridge.edu.in",
      mobile: "+919876543210",
      nationalIdLast4: "5678",
      scopeType: "TENANT",
    }));

    fireEvent.click(screen.getByRole("button", { name: /I've copied it, close/i }));
    expect(screen.queryByRole("heading", { name: "User created successfully" })).not.toBeInTheDocument();
  });

  it("opens bulk upload modal, downloads template, pre-validates CSV with errors, and allows good rows import (Story #10: USER_BULK_UPLOAD)", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({ items: [], total: 0 });

    vi.mocked(userManagementService.getImportTemplate).mockResolvedValueOnce({
      data: {
        importKind: "USERS",
        filename: "template.csv",
        headers: ["email", "fullName"],
        sampleRows: [],
        csvTemplate: "email,fullName,userType\ntest@test.com,Test,STAFF\n",
      },
    } as never);

    vi.mocked(userManagementService.createUserImport).mockResolvedValueOnce({
      data: {
        importJobId: "job-1",
        status: "VALIDATED",
        importKind: "USERS",
        totalRows: 2,
        validRows: 1,
        errorRows: 1,
        createdAt: "2026-11-06T00:00:00Z",
      },
    } as never);

    vi.mocked(userManagementService.listImportErrors).mockResolvedValueOnce({
      data: [
        {
          id: "err-1",
          rowNumber: 2,
          fieldName: "nationalIdLast4",
          errorCode: "UIDAI_MASKED_LAST4_REQUIRED",
          errorMessage: "Unmasked 12-digit Aadhaar",
          rowData: "{}",
        },
      ],
    } as never);

    vi.mocked(userManagementService.startImport).mockResolvedValueOnce({
      data: {
        importJobId: "job-1",
        status: "COMPLETED",
        importKind: "USERS",
        totalRows: 2,
        validRows: 1,
        errorRows: 1,
        importMode: "GOOD_ROWS_ONLY",
        createdAt: "2026-11-06T00:00:00Z",
      },
    } as never);

    renderList("tenant-1", ALL_USER_ACTIONS);

    // Click Bulk import users
    openMoreAction(/Bulk import user accounts/i);
    expect(screen.getByRole("heading", { name: "Add many user accounts" })).toBeInTheDocument();
    expect(screen.getByText(/This does not create student profiles or enrolments/i)).toBeInTheDocument();

    // Download template
    fireEvent.click(screen.getByRole("button", { name: /Download CSV Template/i }));
    expect(userManagementService.getImportTemplate).toHaveBeenCalledWith("tenant-1", "USERS");

    // Enter CSV text
    const textarea = screen.getByLabelText(/Or paste CSV text directly:/i);
    fireEvent.change(textarea, {
      target: {
        value: "email,fullName,userType,nationalIdLast4\nclean@test.com,Clean,STAFF,1234\nbad@test.com,Bad,STAFF,123456789012\n",
      },
    });

    // Submit for pre-validation
    fireEvent.click(screen.getByRole("button", { name: /Check the file/i }));

    await waitFor(() => {
      expect(userManagementService.createUserImport).toHaveBeenCalledWith(
        "tenant-1",
        expect.stringContaining("clean@test.com"),
        undefined
      );
      expect(screen.getByText("Check results")).toBeInTheDocument();
      expect(screen.getAllByText(/Unmasked 12-digit Aadhaar/i).length).toBeGreaterThanOrEqual(1);
    });

    // Verify "Import clean only" is disabled because errorRows > 0
    const cleanOnlyBtn = screen.getByRole("button", { name: /Import clean only/i });
    expect(cleanOnlyBtn).toBeDisabled();

    // Click "Import 1 good row"
    const goodRowsBtn = screen.getByRole("button", { name: /Import 1 good row/i });
    expect(goodRowsBtn).not.toBeDisabled();
    fireEvent.click(goodRowsBtn);

    await waitFor(() => {
      expect(userManagementService.startImport).toHaveBeenCalledWith("tenant-1", "job-1", "GOOD_ROWS_ONLY");
      expect(screen.getByText(/Import finished. The rows that were ready were added/i)).toBeInTheDocument();
    });
  });

  it("no longer offers governance users here: they are added from the Staff page", async () => {
    renderList("tenant-1", ALL_USER_ACTIONS);
    openMoreAction(/Bulk import user accounts/i);
    expect(screen.queryByText(/Create governance user/i)).not.toBeInTheDocument();
  });
});

describe("UserDetailPage", () => {
  beforeEach(() => {
    clearInstitutionsCache();
    vi.spyOn(feedback, "success").mockReturnValue("t");
    vi.spyOn(feedback, "info").mockReturnValue("t");
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({ items: [{
      institutionId: "inst-1",
      institutionName: "Northbridge College",
      institutionCode: "NBC",
    }] } as never);
  });

  afterEach(() => {
    vi.clearAllMocks();
  });

  it("loads a user immediately when the scope is already supplied via the URL", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({ data: sampleUser } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");

    await waitFor(() => expect(screen.getByRole("heading", { name: "Avery Admin" })).toBeInTheDocument());
    expect(userManagementService.getUser).toHaveBeenCalledWith("tenant-1", "ua-1", { scopeType: "TENANT", institutionId: "", departmentId: "" });
  });

  it("asks for a scope first when none was supplied in the URL", () => {
    renderDetail("/admin/users/ua-1");
    expect(screen.getByText(/Where is this user/i)).toBeInTheDocument();
    expect(userManagementService.getUser).not.toHaveBeenCalled();
  });

  it("shows the permission-denied state, not a crash, when the server refuses a reserved account (403)", async () => {
    vi.mocked(userManagementService.getUser).mockRejectedValueOnce({
      isAxiosError: true,
      response: { status: 403, data: { error: "This is a reserved system account and cannot be changed." } },
    });
    renderDetail("/admin/users/sys-1?scopeType=TENANT");

    await waitFor(() => expect(screen.getByText("Permission denied")).toBeInTheDocument());
    expect(screen.queryByLabelText(/Display name/i)).not.toBeInTheDocument();
  });

  it("disables editing and the deactivate action for an already-deactivated user", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({
      data: { ...sampleUser, status: "DEACTIVATED" },
    } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");

    await waitFor(() => expect(screen.getByText(/no longer be edited/i)).toBeInTheDocument());
    expect(screen.getByLabelText(/Display name/i)).toBeDisabled();
  });

  it("fires blur-triggered format validation when an invalid mobile number is entered and blurred", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({ data: sampleUser } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");

    await waitFor(() => expect(screen.getByRole("heading", { name: "Avery Admin" })).toBeInTheDocument());

    const mobileInput = screen.getByRole("textbox", { name: /Mobile number/i });
    fireEvent.change(mobileInput, { target: { value: "12345" } });
    fireEvent.blur(mobileInput);

    await waitFor(() => {
      expect(mobileInput).toHaveAttribute("aria-invalid", "true");
      expect(screen.getByText("A mobile number for United States / Canada has 10 digits, for example 4155552671.")).toBeInTheDocument();
    });
  });

  it("shows the one-time temporary password dialog after a successful reset, then clears it", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({ data: sampleUser } as never);
    vi.mocked(userManagementService.resetPassword).mockResolvedValueOnce({
      data: { actionCode: "USER_PASSWORD_RESET_UNLOCK", reasonCode: "ALLOWED", message: "Password reset.", temporaryPassword: "one-time-secret" },
    } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");
    await waitFor(() => expect(screen.getByRole("heading", { name: "Avery Admin" })).toBeInTheDocument());
    await waitFor(() => expect(screen.getByRole("option", { name: "Northbridge College · NBC", hidden: true })).toBeInTheDocument());

    fireEvent.change(screen.getByLabelText(/Institution/i), { target: { value: "inst-1" } });
    fireEvent.click(screen.getByRole("button", { name: /^Reset password$/i }));

    const confirmDialog = screen.getByRole("dialog", { name: /Reset this user's password\?/i });
    fireEvent.click(within(confirmDialog).getByRole("button", { name: /^Reset password$/i }));

    await waitFor(() => expect(screen.getByDisplayValue("one-time-secret")).toBeInTheDocument());
    expect(userManagementService.resetPassword).toHaveBeenCalledWith("tenant-1", "ua-1", "inst-1");

    fireEvent.click(screen.getByRole("button", { name: /I've copied it, close/i }));
    expect(screen.queryByDisplayValue("one-time-secret")).not.toBeInTheDocument();
  });

  it("confirms and deactivates a user, updating status to DEACTIVATED (Story #12: USER_DEACTIVATE)", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({ data: sampleUser } as never);
    vi.mocked(userManagementService.deactivateUser).mockResolvedValueOnce({
      data: { actionCode: "USER_DEACTIVATE", reasonCode: "ALLOWED", message: "User deactivated (soft delete; the row was never removed)." },
    } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");
    await waitFor(() => expect(screen.getByRole("heading", { name: "Avery Admin" })).toBeInTheDocument());
    await waitFor(() => expect(screen.getByRole("option", { name: "Northbridge College · NBC", hidden: true })).toBeInTheDocument());

    fireEvent.change(screen.getByLabelText(/Institution/i), { target: { value: "inst-1" } });
    fireEvent.click(screen.getByRole("button", { name: /^Deactivate user$/i }));

    const confirmDialog = screen.getByRole("dialog", { name: /Deactivate this user\?/i });
    expect(confirmDialog).toBeInTheDocument();
    fireEvent.click(within(confirmDialog).getByRole("button", { name: /^Deactivate$/i }));

    await waitFor(() => {
      expect(userManagementService.deactivateUser).toHaveBeenCalledWith("tenant-1", "ua-1", "inst-1");
      expect(feedback.success).toHaveBeenCalledWith("User deactivated (soft delete; the row was never removed).");
    });
    expect(screen.getByText(/^Deactivated$/)).toBeInTheDocument();
  });

  it("confirms and unlocks a locked account (Story #13: USER_PASSWORD_RESET_UNLOCK)", async () => {
    vi.mocked(userManagementService.getUser).mockResolvedValueOnce({ data: sampleUser } as never);
    vi.mocked(userManagementService.unlockUser).mockResolvedValueOnce({
      data: { actionCode: "USER_PASSWORD_RESET_UNLOCK", reasonCode: "ALLOWED", message: "User unlocked: Keycloak credential reset and brute-force lockout cleared." },
    } as never);
    renderDetail("/admin/users/ua-1?scopeType=TENANT");
    await waitFor(() => expect(screen.getByRole("heading", { name: "Avery Admin" })).toBeInTheDocument());
    await waitFor(() => expect(screen.getByRole("option", { name: "Northbridge College · NBC", hidden: true })).toBeInTheDocument());

    fireEvent.change(screen.getByLabelText(/Institution/i), { target: { value: "inst-1" } });
    fireEvent.click(screen.getByRole("button", { name: /^Unlock account$/i }));

    const confirmDialog = screen.getByRole("dialog", { name: /Unlock this user's account\?/i });
    expect(confirmDialog).toBeInTheDocument();
    fireEvent.click(within(confirmDialog).getByRole("button", { name: /^Unlock$/i }));

    await waitFor(() => {
      expect(userManagementService.unlockUser).toHaveBeenCalledWith("tenant-1", "ua-1", "inst-1");
      expect(feedback.success).toHaveBeenCalledWith("User unlocked: Keycloak credential reset and brute-force lockout cleared.");
    });
  });

  it("links guardian to student via modal (Story #17: GUARDIAN_LINK / Rules WF-21, WF-22, WF-24)", async () => {
    vi.mocked(guardianService.listGuardianLinks).mockResolvedValue([]);
    vi.mocked(guardianService.linkGuardian).mockResolvedValue({
      studentGuardianLinkId: "link-1",
      tenantId: "tenant-1",
      studentProfileId: "student-1",
      guardianProfileId: "prof-1",
      guardianName: "Ramesh Kumar",
      guardianMobile: "+919876543210",
      relationship: "FATHER",
      isPrimary: true,
      status: "PENDING_ACTIVATION",
      createdAt: "2026-11-06T00:00:00Z",
      rowVersion: 1,
    });

    const store = storeWithTenantUser("tenant-1");
    render(
      <Provider store={store}>
        <GuardianManagementPanel tenantId="tenant-1" studentId="student-1" institutionId="inst-1" />
      </Provider>
    );

    const openBtn = screen.getByRole("button", { name: /Link a guardian/i });
    fireEvent.click(openBtn);

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /Link a parent or guardian/i })).toBeInTheDocument();
    });

    const nameInput = screen.getByLabelText(/Full name/i);
    const mobileInput = screen.getByRole("textbox", { name: /Mobile Number/i });

    fireEvent.change(nameInput, { target: { value: "Ramesh Kumar" } });
    fireEvent.change(mobileInput, { target: { value: "9876543210" } });

    const submitBtn = screen.getByRole("button", { name: /^Link Guardian$/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(guardianService.linkGuardian).toHaveBeenCalledWith(
        "tenant-1",
        "student-1",
        expect.objectContaining({
          fullName: "Ramesh Kumar",
          mobile: "+919876543210",
          relationship: "FATHER",
          isPrimary: true,
        }),
        "inst-1"
      );
      expect(feedback.success).toHaveBeenCalledWith("Guardian linked.");
    });
  });

  it("requests guardian change with reason via modal (Story #18: GUARDIAN_CHANGE_REQUEST / Rule WF-23)", async () => {
    vi.mocked(guardianService.listGuardianLinks).mockResolvedValue([
      {
        studentGuardianLinkId: "link-1",
        tenantId: "tenant-1",
        studentProfileId: "student-1",
        guardianProfileId: "prof-1",
        guardianName: "Ramesh Kumar",
        guardianMobile: "+919876543210",
        relationship: "FATHER",
        isPrimary: true,
        status: "ACTIVE",
        createdAt: "2026-11-06T00:00:00Z",
        rowVersion: 1,
      },
    ]);

    vi.mocked(guardianService.requestGuardianChange).mockResolvedValue({
      studentGuardianLinkId: "link-1",
      tenantId: "tenant-1",
      studentProfileId: "student-1",
      guardianProfileId: "prof-1",
      guardianName: "Ramesh Kumar",
      guardianMobile: "+919876543210",
      relationship: "FATHER",
      isPrimary: true,
      status: "ACTIVE",
      changeApprovalRequestId: "appr-1",
      blockReason: "Court custody order updated",
      createdAt: "2026-11-06T00:00:00Z",
      rowVersion: 2,
    });

    const store = storeWithTenantUser("tenant-1");
    render(
      <Provider store={store}>
        <GuardianManagementPanel tenantId="tenant-1" studentId="student-1" institutionId="inst-1" />
      </Provider>
    );

    await waitFor(() => {
      expect(screen.getByText("Ramesh Kumar")).toBeInTheDocument();
    });

    const reqBtn = screen.getByRole("button", { name: /Request Change/i });
    fireEvent.click(reqBtn);

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /Request a change or block/i })).toBeInTheDocument();
    });

    const reasonInput = screen.getByLabelText(/Reason for the change or block/i);
    fireEvent.change(reasonInput, { target: { value: "Court custody order updated" } });

    const submitBtn = screen.getByRole("button", { name: /Send to Principal/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(guardianService.requestGuardianChange).toHaveBeenCalledWith(
        "tenant-1",
        "link-1",
        { reason: "Court custody order updated" },
        "inst-1"
      );
      expect(feedback.success).toHaveBeenCalledWith(expect.stringMatching(/Change request sent to the Principal/));
    });
  });

  it("reviews guardian change decision and approves block (Story #19: GUARDIAN_CHANGE_APPROVE / Rule WF-25)", async () => {
    vi.mocked(guardianService.listGuardianLinks).mockResolvedValue([
      {
        studentGuardianLinkId: "link-1",
        tenantId: "tenant-1",
        studentProfileId: "student-1",
        guardianProfileId: "prof-1",
        guardianName: "Ramesh Kumar",
        guardianMobile: "+919876543210",
        relationship: "FATHER",
        isPrimary: true,
        status: "ACTIVE",
        changeApprovalRequestId: "appr-1",
        blockReason: "Court custody order updated",
        createdAt: "2026-11-06T00:00:00Z",
        rowVersion: 2,
      },
    ]);

    vi.mocked(guardianService.decideGuardianChange).mockResolvedValue({
      studentGuardianLinkId: "link-1",
      tenantId: "tenant-1",
      studentProfileId: "student-1",
      guardianProfileId: "prof-1",
      guardianName: "Ramesh Kumar",
      guardianMobile: "+919876543210",
      relationship: "FATHER",
      isPrimary: false,
      status: "BLOCKED",
      blockedAt: "2026-11-07T00:00:00Z",
      createdAt: "2026-11-06T00:00:00Z",
      rowVersion: 3,
    });

    const store = storeWithTenantUser("tenant-1");
    render(
      <Provider store={store}>
        <GuardianManagementPanel tenantId="tenant-1" studentId="student-1" institutionId="inst-1" />
      </Provider>
    );

    await waitFor(() => {
      expect(screen.getByText("Change pending")).toBeInTheDocument();
    });

    const reviewBtn = screen.getByRole("button", { name: /Review change/i });
    fireEvent.click(reviewBtn);

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /Review a guardian change/i })).toBeInTheDocument();
    });

    const approveBtn = screen.getByRole("button", { name: /Approve and block$/i });
    fireEvent.click(approveBtn);

    await waitFor(() => {
      expect(guardianService.decideGuardianChange).toHaveBeenCalledWith(
        "tenant-1",
        "link-1",
        { approved: true },
        "inst-1"
      );
      expect(feedback.success).toHaveBeenCalledWith(expect.stringMatching(/Change approved\. The previous guardian/));
    });
  });
  it("changes student academic status with statutory reason (Story #41: STUDENT_STATUS_CHANGE / Rule AT-08)", async () => {
    (academicService.changeStudentStatus as ReturnType<typeof vi.fn>).mockResolvedValueOnce({
      studentId: "student-1",
      status: "LEAVE_OF_ABSENCE",
      statusReason: "Medical leave approved by Board",
      statusChangedAt: "2026-11-07T00:00:00Z",
    });

    // The panel now reads the student's current status before offering a change.
    (academicService.getStudentStatus as ReturnType<typeof vi.fn>).mockResolvedValueOnce({
      studentProfileId: "student-1",
      institutionId: "inst-1",
      studentCode: "STU-001",
      status: "ACTIVE",
      statusReason: null,
      statusChangedAt: null,
    });

    const store = storeWithTenantUser("tenant-1");
    render(
      <Provider store={store}>
        <StudentStatusPanel tenantId="tenant-1" studentId="student-1" />
      </Provider>
    );

    await waitFor(() => {
      expect(academicService.getStudentStatus).toHaveBeenCalledWith("tenant-1", "student-1");
    });

    const changeBtn = screen.getByRole("button", { name: /Change status/i });
    fireEvent.click(changeBtn);

    await waitFor(() => {
      expect(screen.getByRole("heading", { name: /Change the student.s status/i })).toBeInTheDocument();
    });

    const reasonInput = screen.getByLabelText(/Reason for the change/i);
    fireEvent.change(reasonInput, { target: { value: "Medical leave approved by Board" } });

    const updateBtn = screen.getByRole("button", { name: /Update status/i });
    fireEvent.click(updateBtn);

    await waitFor(() => {
      expect(academicService.changeStudentStatus).toHaveBeenCalledWith(
        "tenant-1",
        "student-1",
        {
          status: "LEAVE_OF_ABSENCE",
          reason: "Medical leave approved by Board",
        }
      );
      expect(feedback.success).toHaveBeenCalledWith("Student status changed to leave of absence.");
      expect(screen.getByText("Leave of absence")).toBeInTheDocument();
    });
  });
});

describe("BC-9: roles in the users list", () => {
  it("shows each person's roles and filters by role", async () => {
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({ items: [] } as never);
    vi.mocked(userManagementService.listUsers).mockResolvedValue({ data: { users: [
      { ...sampleUser, roleNames: ["Class Teacher", "Librarian"] },
      { ...sampleUser, userAccountId: "ua-2", displayName: "No Role Person", roleNames: [] },
    ] } } as never);
    renderList();
    fireEvent.click(screen.getByRole("button", { name: /^Search$/i }));
    expect(await screen.findByRole("cell", { name: "Class Teacher, Librarian" })).toBeInTheDocument();
    expect(screen.getByRole("cell", { name: "No role" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Role"), { target: { value: "Librarian" } });
    expect(screen.queryByText("No Role Person")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Role"), { target: { value: "__none__" } });
    expect(screen.getByText("No Role Person")).toBeInTheDocument();
    expect(screen.queryByText("Avery Admin")).not.toBeInTheDocument();
  });
});
