import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import authReducer, { setUser } from "../../../store/slices/authSlice";
import api from "../../../services/axios";
import { institutionService, type InstitutionItem } from "../../institution-admin/api/institutionService";
import ApplicantPortalPage from "./ApplicantPortalPage";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn() },
}));

vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listInstitutions: vi.fn() },
}));

const institutions: InstitutionItem[] = [
  {
    tenantId: "tenant-1",
    institutionId: "school-1",
    institutionType: "SCHOOL",
    institutionCode: "SCH-01",
    institutionName: "Northbridge School",
    status: "ACTIVE",
    externalUniversityMode: false,
    underUniversity: false,
    city: "Bengaluru",
    stateName: "Karnataka",
    createdAt: "2026-11-01T00:00:00Z",
    updatedAt: "2026-11-01T00:00:00Z",
    rowVersion: 1,
  },
  {
    tenantId: "tenant-1",
    institutionId: "college-1",
    institutionType: "COLLEGE",
    institutionCode: "COL-01",
    institutionName: "Northbridge College",
    status: "ACTIVE",
    externalUniversityMode: false,
    underUniversity: false,
    city: "Bengaluru",
    stateName: "Karnataka",
    createdAt: "2026-11-01T00:00:00Z",
    updatedAt: "2026-11-01T00:00:00Z",
    rowVersion: 1,
  },
];

function renderPage() {
  const store = configureStore({ reducer: { auth: authReducer } });
  store.dispatch(setUser({
    id: "applicant-1",
    displayName: "Applicant",
    tenantId: "tenant-1",
    userType: "APPLICANT",
    platformRole: null,
    roleCode: "APPLICANT",
    roleName: "Applicant",
    photoUrl: null,
    mustChangePassword: false,
  }));
  return render(
    <MemoryRouter>
      <Provider store={store}>
        <ApplicantPortalPage />
      </Provider>
    </MemoryRouter>,
  );
}

describe("ApplicantPortalPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(institutionService.listInstitutions).mockResolvedValue({
      items: institutions,
      total: institutions.length,
    });
    vi.mocked(api.get).mockResolvedValue({ data: [] });
  });

  it("renders the page header and labels school and college choices", async () => {
    renderPage();

    expect(screen.getByRole("heading", { name: "Applicant portal" })).toBeInTheDocument();
    expect(screen.getByText(/Apply for admission online/)).toBeInTheDocument();
    expect(await screen.findByRole("option", { name: /Northbridge School \(School · SCH-01\)/ })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /Northbridge College \(College · COL-01\)/ })).toBeInTheDocument();
  });

  it("shows an actionable empty state when the application has no seat offers", async () => {
    vi.mocked(api.get)
      .mockResolvedValueOnce({ data: [{
        id: "application-1",
        application_number: "APP-001",
        status: "SUBMITTED",
        verification_status: "PENDING",
        fee_status: "PENDING",
      }] })
      .mockResolvedValueOnce({ data: [] });

    renderPage();

    expect(await screen.findByRole("heading", { name: "No seat offers yet" })).toBeInTheDocument();
    expect(screen.getByText(/There is no seat offer to review yet/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Refresh status" })).toBeInTheDocument();
    expect(screen.getByText(/contact the admissions office or EDU 360 support/)).toBeInTheDocument();
  });
});
