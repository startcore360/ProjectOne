import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { documentsApi, type CertificateRequest } from "../api/documentsApi";
import CertificateRequestPage from "./CertificateRequestPage";

// NEW-05 (flow report 22 Dec): an issued certificate still listed the fee blocker and never said that a
// Principal had recorded a No-Dues override, so the tester read it as "issued despite dues".

vi.mock("../../../store/hooks", () => ({
  useAppSelector: (selector: (state: unknown) => unknown) =>
    selector({ auth: { user: { tenantId: "t1", id: "u1" } } }),
}));
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({
    can: (action: string) => ["CERTIFICATE_APPROVE", "NO_DUES_OVERRIDE"].includes(action),
    canAny: () => true,
    loading: false,
    error: null,
    permissions: null,
  }),
}));
vi.mock("../../../hooks", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../../hooks")>()),
  useInstitutions: () => ({
    institutions: [{ institutionId: "i1", institutionName: "Main School", institutionType: "SCHOOL" }],
    loading: false,
    error: null,
    reload: vi.fn(),
  }),
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: { listDepartments: vi.fn().mockResolvedValue([]) },
}));
vi.mock("../api/documentsApi", () => ({
  documentsApi: {
    requestableStudents: vi.fn().mockResolvedValue([]),
    certificateTemplates: vi.fn().mockResolvedValue([]),
    certificateRequests: vi.fn(),
    certificateIssuances: vi.fn().mockResolvedValue([]),
  },
}));

const request = (over: Partial<CertificateRequest>): CertificateRequest => ({
  certificateRequestId: "r1",
  institutionId: "i1",
  studentId: "s1",
  templateId: "tpl",
  reason: "QA test: bonafide for bank account opening",
  status: "ISSUED",
  duesJson: JSON.stringify([
    { source: "FEES", code: "OUTSTANDING_FEE_INVOICE", description: "Outstanding fee installments" },
  ]),
  createdAt: "2026-12-15T11:06:28Z",
  rejectionReason: null,
  ...over,
});

describe("CertificateRequestPage No-Dues override", () => {
  beforeEach(() => vi.mocked(documentsApi.certificateRequests).mockReset());

  it("says when and why the No-Dues check was overridden", async () => {
    vi.mocked(documentsApi.certificateRequests).mockResolvedValue([
      request({
        noDuesOverrideAt: "2026-12-15T11:06:58Z",
        noDuesOverrideReason: "Principal override - fee collection not yet possible",
      }),
    ]);
    render(<CertificateRequestPage />);
    expect(
      await screen.findByText(
        /No-Dues overridden on 15 Dec 2026\. Reason: Principal override - fee collection not yet possible\. The dues listed below were still open then\./,
      ),
    ).toBeInTheDocument();
  });

  it("shows no override line when none was recorded", async () => {
    vi.mocked(documentsApi.certificateRequests).mockResolvedValue([
      request({ status: "NO_DUES_PENDING", noDuesOverrideAt: null }),
    ]);
    render(<CertificateRequestPage />);
    expect(await screen.findByText(/Outstanding fee installments/)).toBeInTheDocument();
    expect(screen.queryByText(/No-Dues overridden/)).not.toBeInTheDocument();
  });

  it("shows the student name and class on the request and in the approve dialog", async () => {
    vi.mocked(documentsApi.certificateRequests).mockResolvedValue([
      request({ status: "REQUESTED", duesJson: "[]", studentName: "Asha Rao", classLabel: "Class 8 / B" }),
    ]);
    render(<CertificateRequestPage />);
    expect(await screen.findByText(/Student: Asha Rao \(Class 8 \/ B\)/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Approve" }));
    expect(await screen.findByText(/Certificate for Asha Rao \(Class 8 \/ B\)/)).toBeInTheDocument();
  });
});
