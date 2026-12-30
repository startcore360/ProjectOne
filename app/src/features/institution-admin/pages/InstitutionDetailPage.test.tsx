import { configureStore } from "@reduxjs/toolkit";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { Provider } from "react-redux";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import tenantPermissionsReducer, {
  setTenantPermissions,
} from "../../../store/slices/tenantPermissionsSlice";
import InstitutionDetailPage from "./InstitutionDetailPage";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), put: vi.fn() } }));

const college = {
  tenantId: "t1",
  institutionId: "c1",
  institutionType: "COLLEGE",
  institutionCode: "NBC",
  institutionName: "Northbridge College",
  status: "ACTIVE",
  externalUniversityMode: false,
  underUniversity: true,
  resultPublisher: "COLLEGE_ADMIN",
  rowVersion: 4,
};
const PUT_URL = "/api/tenants/t1/institutions/c1/result-publisher";

function open({
  record = {},
  tenantType = "UNIVERSITY_GROUP",
  scopeType = "TENANT",
  actions = ["INSTITUTION_CREATE_DRAFT"],
}: {
  record?: object;
  tenantType?: string;
  scopeType?: "TENANT" | "INSTITUTION";
  actions?: string[];
} = {}) {
  vi.mocked(api.get).mockImplementation((url: string) =>
    Promise.resolve({
      data: url.endsWith("/hierarchy")
        ? { tenantId: "t1", tenantName: "T", tenantType, institutions: [] }
        : { ...college, ...record },
    }),
  );
  const store = configureStore({
    reducer: { auth: authReducer, tenantPermissions: tenantPermissionsReducer },
  });
  store.dispatch(
    setUser({
      id: "u1",
      displayName: "Admin",
      tenantId: "t1",
      userType: "STAFF",
      platformRole: null,
      roleCode: null,
      roleName: null,
      photoUrl: null,
      mustChangePassword: false,
    }),
  );
  store.dispatch(
    setTenantPermissions({
      tenantId: "t1",
      userAccountId: "u1",
      activeRoleCode: "UNIVERSITY_ADMIN",
      activeRoleName: "University Admin",
      scopeType,
      allowedActions: actions,
    }),
  );
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={["/admin/institutions/c1"]}>
        <Routes>
          <Route path="/admin/institutions/:institutionId" element={<InstitutionDetailPage />} />
        </Routes>
      </MemoryRouter>
    </Provider>,
  );
}

const save = () => screen.getByRole("button", { name: "Save choice" });

describe("Who publishes results (NB-16)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("shows the present choice and has nothing to save until it changes", async () => {
    open();
    expect(await screen.findByRole("radio", { name: /College Admin/ })).toBeChecked();
    expect(screen.getByRole("radio", { name: /Controller of Examinations/ })).not.toBeChecked();
    expect(save()).toBeDisabled();
  });

  it("saves the choice, then uses the new version for the next change", async () => {
    open();
    vi.mocked(api.put)
      .mockResolvedValueOnce({ data: { ...college, resultPublisher: "CONTROLLER", rowVersion: 5 } })
      .mockResolvedValueOnce({ data: { ...college, rowVersion: 6 } });
    fireEvent.click(await screen.findByRole("radio", { name: /Controller of Examinations/ }));
    fireEvent.click(save());
    expect(
      await screen.findByText(/The Controller of Examinations now publishes the results/),
    ).toBeInTheDocument();
    expect(api.put).toHaveBeenCalledWith(
      PUT_URL,
      { resultPublisher: "CONTROLLER" },
      { headers: { "If-Match": '"4"' } },
    );
    expect(save()).toBeDisabled();

    fireEvent.click(screen.getByRole("radio", { name: /College Admin/ }));
    fireEvent.click(save());
    await waitFor(() =>
      expect(api.put).toHaveBeenLastCalledWith(
        PUT_URL,
        { resultPublisher: "COLLEGE_ADMIN" },
        { headers: { "If-Match": '"5"' } },
      ),
    );
  });

  it("shows why the server refused, keeps the choice and can reload", async () => {
    open();
    vi.mocked(api.put).mockRejectedValue({
      isAxiosError: true,
      response: { status: 409, data: { error: "Nobody is Controller of Examinations yet." } },
    });
    fireEvent.click(await screen.findByRole("radio", { name: /Controller of Examinations/ }));
    fireEvent.click(save());
    expect(await screen.findByText(/Nobody is Controller of Examinations yet/)).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /Controller of Examinations/ })).toBeChecked();
    expect(save()).toBeEnabled();
    // Meanwhile someone else changed this college: the reload must bring in their version.
    const fresh = { ...college, rowVersion: 9 };
    vi.mocked(api.get).mockImplementation(
      (url: string) =>
        new Promise((resolve) =>
          setTimeout(
            () =>
              resolve({
                data: url.endsWith("/hierarchy") ? { tenantType: "UNIVERSITY_GROUP" } : fresh,
              }),
            10,
          ),
        ),
    );
    fireEvent.click(screen.getByRole("button", { name: "Reload this page" }));
    await waitFor(() => expect(screen.getByRole("radio", { name: /College Admin/ })).toBeChecked());
    fireEvent.click(screen.getByRole("radio", { name: /Controller of Examinations/ }));
    fireEvent.click(save());
    await waitFor(() =>
      expect(api.put).toHaveBeenLastCalledWith(
        PUT_URL,
        { resultPublisher: "CONTROLLER" },
        { headers: { "If-Match": '"9"' } },
      ),
    );
  });

  it("offers no choice for a college that follows an outside university", async () => {
    open({ record: { externalUniversityMode: true } });
    expect(await screen.findByText(/follows an outside university/)).toBeInTheDocument();
    expect(screen.queryByRole("radio")).not.toBeInTheDocument();
  });

  it.each([
    ["a college-level admin", { scopeType: "INSTITUTION" as const }],
    ["a person without the right", { actions: [] }],
    ["a standalone college", { tenantType: "STANDALONE_COLLEGE" }],
  ])("only tells %s who publishes", async (_who, options) => {
    open({ ...options, record: { resultPublisher: "CONTROLLER" } });
    expect(
      await screen.findByText(/The Controller of Examinations publishes the results/),
    ).toBeInTheDocument();
    expect(screen.queryByRole("radio")).not.toBeInTheDocument();
  });

  it("shows nothing about it for a school", async () => {
    open({ record: { institutionType: "SCHOOL" } });
    expect(await screen.findByText("Northbridge College")).toBeInTheDocument();
    expect(screen.queryByText("Who publishes results")).not.toBeInTheDocument();
  });

  it("offers Try again when the page cannot be read", async () => {
    open();
    vi.mocked(api.get).mockRejectedValue(new Error("offline"));
    expect(await screen.findByRole("button", { name: "Try again" })).toBeInTheDocument();
  });
});
