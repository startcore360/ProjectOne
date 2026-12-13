import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import { configure, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import { ToastHost } from "../../../design-system/components";
import { institutionService } from "../api/institutionService";
import { clearInstitutionsCache } from "../../../hooks";
import authReducer from "../../../store/slices/authSlice";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import { AcademicStructurePage } from "./InstitutionSetupPages";

configure({ asyncUtilTimeout: 5000 });
vi.setConfig({ testTimeout: 20000, hookTimeout: 20000 });

vi.mock("../../../services/axios", () => ({
  SUPPORT_SESSION_TOKEN_KEY: "test.support.token",
  SUPPORT_SESSION_EXPIRY_KEY: "test.support.expiry",
  SUPPORT_SESSION_TICKET_KEY: "test.support.ticket",
  SUPPORT_SESSION_PLATFORM_ORIGIN_KEY: "test.support.origin",
  default: { put: vi.fn(), get: vi.fn(), post: vi.fn(), delete: vi.fn() },
}));

const TENANT_ID = "11111111-1111-1111-1111-111111111111";
const INST_ID = "55555555-5555-5555-5555-555555555555";
const BASE = `/api/tenants/${TENANT_ID}/institutions/${INST_ID}`;

const MATHS = {
  subjectId: "sub-math",
  institutionId: INST_ID,
  subjectCode: "MATH",
  subjectName: "Mathematics",
  credits: 0,
  isElective: false,
  category: "COMPULSORY",
  status: "ACTIVE",
  rowVersion: 3,
};
const LATIN = { ...MATHS, subjectId: "sub-latin", subjectCode: "LAT", subjectName: "Latin", status: "ARCHIVED", rowVersion: 7 };

function renderPage() {
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
    preloadedState: {
      auth: {
        user: {
          id: "u-1",
          displayName: "Test Admin",
          tenantId: TENANT_ID,
          userType: "STAFF" as const,
          platformRole: null,
          roleCode: "SCHOOL_ADMIN",
          roleName: "School Admin",
          photoUrl: null,
          mustChangePassword: false,
        },
        isAuthenticated: true,
        loading: false,
      },
    },
  });
  store.dispatch(
    setTenantPermissions({
      tenantId: TENANT_ID,
      userAccountId: "u-1",
      activeRoleCode: "SCHOOL_ADMIN",
      activeRoleName: "School Admin",
      scopeType: "INSTITUTION",
      institutionId: INST_ID,
      departmentId: null,
      allowedActions: ["STRUCTURE_MANAGE"],
    }),
  );
  return render(
    <MemoryRouter>
      <Provider store={store}>
        <AcademicStructurePage />
      </Provider>
      <ToastHost />
    </MemoryRouter>,
  );
}

async function openSubjects() {
  renderPage();
  fireEvent.change(screen.getByLabelText(/Institution|registered institutions/i), { target: { value: INST_ID } });
  fireEvent.click(screen.getByRole("button", { name: /load structure/i }));
  fireEvent.click(await screen.findByRole("tab", { name: /^Subjects/ }));
  await screen.findByRole("region", { name: "Subjects" });
}

describe("School subjects: edit, archive and restore", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  beforeEach(() => {
    vi.clearAllMocks();
    clearInstitutionsCache();
    (api.get as ReturnType<typeof vi.fn>).mockReset();
    (api.post as ReturnType<typeof vi.fn>).mockReset();
    (api.put as ReturnType<typeof vi.fn>).mockReset();
    vi.spyOn(institutionService, "listInstitutions").mockResolvedValue({
      items: [{ institutionId: INST_ID, institutionName: "Manoj School", institutionCode: "MNS", institutionType: "SCHOOL" }],
      total: 1,
    } as unknown as Awaited<ReturnType<typeof institutionService.listInstitutions>>);
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/subjects")) return Promise.resolve({ data: [MATHS, LATIN] });
      return Promise.resolve({ data: [] });
    });
  });

  it("shows Archived status, Edit and Archive for active subjects and Restore for archived ones", async () => {
    await openSubjects();
    const table = screen.getByRole("region", { name: "Subjects" });
    expect(within(table).getByText("Archived")).toBeInTheDocument();
    expect(within(table).getByRole("button", { name: "Edit Mathematics" })).toBeEnabled();
    expect(within(table).getByRole("button", { name: "Archive Mathematics" })).toBeEnabled();
    expect(within(table).getByRole("button", { name: "Restore Latin" })).toBeEnabled();
    expect(within(table).queryByRole("button", { name: "Edit Latin" })).not.toBeInTheDocument();
  });

  it("does not offer archived subjects in 'Teach a subject in a class'", async () => {
    await openSubjects();
    fireEvent.focus(screen.getByRole("combobox", { name: /Subjects/ }));
    const list = await screen.findByRole("listbox", { name: "Subjects" });
    expect(within(list).getByRole("option", { name: /Mathematics/ })).toBeInTheDocument();
    expect(within(list).queryByRole("option", { name: /Latin/ })).not.toBeInTheDocument();
  });

  it("edits a subject with If-Match and shows a duplicate code under the code field", async () => {
    (api.put as ReturnType<typeof vi.fn>).mockRejectedValueOnce({
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          code: "DUPLICATE_SUBJECT_CODE",
          error: "Subject code 'SCI' already exists in this institution.",
          message: "Subject code 'SCI' already exists in this institution.",
          fieldErrors: { subjectCode: "Subject code 'SCI' already exists in this institution." },
        },
      },
    });
    await openSubjects();
    fireEvent.click(screen.getByRole("button", { name: "Edit Mathematics" }));
    const dialog = await screen.findByRole("dialog", { name: /Edit Mathematics/ });
    fireEvent.change(within(dialog).getByLabelText(/Subject name/), { target: { value: "Maths" } });
    fireEvent.change(within(dialog).getByLabelText(/Short code/), { target: { value: "sci" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));

    await waitFor(() =>
      expect(api.put).toHaveBeenCalledWith(
        `${BASE}/subjects/sub-math`,
        { subjectName: "Maths", subjectCode: "SCI", category: "COMPULSORY", isElective: false, credits: 0 },
        { headers: { "If-Match": '"3"' } },
      ),
    );
    expect(await within(dialog).findByText(/already exists in this institution/)).toBeInTheDocument();
  });

  it("refuses a name another active subject uses before calling the API", async () => {
    (api.get as ReturnType<typeof vi.fn>).mockImplementation((url: string) => {
      if (url.endsWith("/subjects"))
        return Promise.resolve({
          data: [MATHS, { ...MATHS, subjectId: "sub-sci", subjectCode: "SCI", subjectName: "Science" }],
        });
      return Promise.resolve({ data: [] });
    });
    await openSubjects();
    fireEvent.click(screen.getByRole("button", { name: "Edit Mathematics" }));
    const dialog = await screen.findByRole("dialog", { name: /Edit Mathematics/ });
    fireEvent.change(within(dialog).getByLabelText(/Subject name/), { target: { value: "science" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save changes" }));
    expect(await within(dialog).findByText(/A subject named "science" already exists/)).toBeInTheDocument();
    expect(api.put).not.toHaveBeenCalled();
  });

  it("archives after confirming, and shows the server's 'still taught' reason when refused", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockImplementation((url: string) =>
      url.endsWith("/archive") ? Promise.reject(inUse) : Promise.resolve({ data: [] }),
    );
    const inUse = {
      isAxiosError: true,
      response: {
        status: 409,
        data: {
          code: "SUBJECT_IN_USE",
          error: "This subject is still taught this year in: Class 5. Remove it from those classes first, then archive it.",
          message: "This subject is still taught this year in: Class 5. Remove it from those classes first, then archive it.",
        },
      },
    };
    await openSubjects();
    fireEvent.click(screen.getByRole("button", { name: "Archive Mathematics" }));
    const dialog = await screen.findByRole("dialog", { name: "Archive subject?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Archive subject" }));

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(`${BASE}/subjects/sub-math/archive`, null, {
        headers: { "If-Match": '"3"' },
      }),
    );
    // A danger Notice pops up as a toast (same as the class archive dialog); the dialog stays open.
    expect(await screen.findByText(/Remove it from those classes first/)).toBeInTheDocument();
    expect(screen.getByRole("dialog", { name: "Archive subject?" })).toBeInTheDocument();
  });

  it("restores an archived subject with its row version and reloads the list", async () => {
    (api.post as ReturnType<typeof vi.fn>).mockResolvedValueOnce({ data: { ...LATIN, status: "ACTIVE", rowVersion: 8 } });
    await openSubjects();
    const loadsBefore = (api.get as ReturnType<typeof vi.fn>).mock.calls.filter(([url]) => String(url).endsWith("/subjects")).length;
    fireEvent.click(screen.getByRole("button", { name: "Restore Latin" }));
    const dialog = await screen.findByRole("dialog", { name: "Restore subject?" });
    fireEvent.click(within(dialog).getByRole("button", { name: "Restore subject" }));

    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith(`${BASE}/subjects/sub-latin/restore`, null, {
        headers: { "If-Match": '"7"' },
      }),
    );
    await waitFor(() =>
      expect(
        (api.get as ReturnType<typeof vi.fn>).mock.calls.filter(([url]) => String(url).endsWith("/subjects")).length,
      ).toBeGreaterThan(loadsBefore),
    );
    await waitFor(() => expect(screen.queryByRole("dialog", { name: "Restore subject?" })).not.toBeInTheDocument());
  });
});
