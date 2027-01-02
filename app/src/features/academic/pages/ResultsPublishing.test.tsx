import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import ResultsAndMarksheetPage from "./ResultsAndMarksheetPage";
import ReportCardViewerPage from "./ReportCardViewerPage";
import api from "../../../services/axios";

const access = vi.hoisted(() => ({ actions: ["RESULT_PUBLISH", "RESULT_VIEW"] }));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (fn: (s: unknown) => unknown) => fn({ auth: { user: { tenantId: "t-1" } } }),
}));
vi.mock("../../profile/hooks/useTenantAccess", () => ({
  useTenantAccess: () => ({
    can: (a: string) => access.actions.includes(a),
    canAny: (list: string[]) => list.some((a) => access.actions.includes(a)),
    loading: false,
    error: null,
  }),
}));
vi.mock("../../../hooks", async (orig) => ({
  ...(await orig<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [{ institutionId: "inst-1", institutionName: "QA School", institutionType: "SCHOOL" }] }),
  useConfirm: () => ({ confirm: () => Promise.resolve(true), dialog: null }),
}));
vi.mock("../../institution-admin/components/InstitutionPicker", () => ({
  InstitutionPicker: ({ onChange }: { onChange: (v: string) => void }) => (
    <button type="button" onClick={() => onChange("inst-1")}>Pick school</button>
  ),
}));
vi.mock("../../institution-admin/api/institutionService", () => ({
  institutionService: {
    listSections: vi.fn().mockResolvedValue([
      { sectionId: "sec-1", institutionId: "inst-1", academicSessionId: "s", semesterId: null, classId: "c-1", sectionName: "A", status: "ACTIVE" },
      { sectionId: "sec-old", institutionId: "inst-1", academicSessionId: "s", semesterId: null, classId: "c-1", sectionName: "Z", status: "ARCHIVED" },
    ]),
    listSchoolClasses: vi.fn().mockResolvedValue([{ classId: "c-1", institutionId: "inst-1", className: "Grade 1", displayOrder: 1, studentLoginEnabled: true, status: "ACTIVE" }]),
  },
}));

// Report card ids are UUIDs; the page refuses anything else.
const CARD_ID = "9a1b2c3d-0000-4000-8000-000000000009";

const cycle = (over: Record<string, unknown>) => ({
  exam_cycle_id: "cy-1", cycle_name: "Unit Test 2", cycle_status: "SCHEDULED", section_id: "sec-1",
  class_name: "Grade 1", section_name: "A", students: 2, papers: 2, expected_marks: 4,
  approved_marks: 4, pending_marks: 0, missing_marks: 0, publication_id: null, published_at: null, ...over,
});

describe("Publish exam results by class (BLK-09)", () => {
  beforeEach(() => {
    vi.mocked(api.get).mockReset();
    vi.mocked(api.post).mockReset();
    access.actions = ["RESULT_PUBLISH", "RESULT_VIEW"];
  });

  function mockGets(cycles: unknown[]) {
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/results/exam-cycles")) return { data: cycles };
      return { data: [] };
    });
  }

  it("publishes a ready class and sends exam and class to the server", async () => {
    mockGets([cycle({})]);
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    const row = (await screen.findByText("Unit Test 2")).closest("tr")!;
    expect(within(row).getByText("Ready to publish")).toBeInTheDocument();
    fireEvent.click(within(row).getByRole("button", { name: "Publish results" }));
    await waitFor(() =>
      expect(api.post).toHaveBeenCalledWith("/api/tenants/t-1/academic/results/publications", {
        institutionId: "inst-1", examCycleId: "cy-1", sectionId: "sec-1",
      }),
    );
  });

  it("TC-20: says the class list failed instead of showing 'No exams' when the server call fails", async () => {
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/results/exam-cycles")) throw new Error("Network Error");
      return { data: [] };
    });
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    expect(await screen.findByText(/The class list could not be loaded/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Try again" })).toBeInTheDocument();
  });

  it("EX-14: a class cannot be published before the last paper's day", async () => {
    mockGets([cycle({ exams_held: false, last_exam_date: "2099-01-06" })]);
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    const row = (await screen.findByText("Unit Test 2")).closest("tr")!;
    expect(within(row).getByText("Opens on 6 Jan 2099")).toBeInTheDocument();
    expect(within(row).getByRole("button", { name: "Publish results" })).toBeDisabled();
    expect(screen.getByText(/Some exams are not finished yet/)).toBeInTheDocument();
  });

  it("keeps Publish disabled and says what is missing while marks are waiting", async () => {
    mockGets([cycle({ approved_marks: 2, missing_marks: 1, pending_marks: 1 })]);
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    const row = (await screen.findByText("Unit Test 2")).closest("tr")!;
    expect(within(row).getByText("1 not entered, 1 not approved")).toBeInTheDocument();
    expect(within(row).getByRole("button", { name: "Publish results" })).toBeDisabled();
  });

  it("FN-41/42: lists published exam cycles for the marksheet and names the class in the withdraw list", async () => {
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/results/exams")) return { data: [{ exam_id: "cy-1", exam_name: "Unit Test 2", exam_type: "INTERNAL", status: "PUBLISHED" }] };
      if (url.endsWith("/results/publications")) return { data: [
        { result_publication_id: "p-1", exam_id: null, exam_name: "Unit Test 2", section_id: "sec-1", section_name: "A", class_name: "Grade 1", status: "PUBLISHED", published_at: "2026-12-22", withdrawn_at: null, publisher_basis: "P" },
        { result_publication_id: "p-2", exam_id: null, exam_name: "Unit Test 2", section_id: "sec-2", section_name: "A", class_name: "Grade 2", status: "PUBLISHED", published_at: "2026-12-23", withdrawn_at: null, publisher_basis: "P" },
      ] };
      return { data: [] };
    });
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    expect(await screen.findByRole("option", { name: "Unit Test 2 · Internal assessment" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Unit Test 2 · Grade 1 A · Published" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "Unit Test 2 · Grade 2 A · Published" })).toBeInTheDocument();
  });

  it("hides the Publish button from a viewer without RESULT_PUBLISH", async () => {
    access.actions = ["RESULT_VIEW"];
    mockGets([cycle({})]);
    render(<MemoryRouter><ResultsAndMarksheetPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText(/School or college/), { target: { value: "inst-1" } });
    await screen.findByText("Unit Test 2");
    expect(screen.queryByRole("button", { name: "Publish results" })).not.toBeInTheDocument();
  });
});

describe("Class report cards (yearly card)", () => {
  beforeEach(() => {
    vi.mocked(api.get).mockReset();
    vi.mocked(api.post).mockReset();
    access.actions = ["RESULT_PUBLISH", "RESULT_VIEW"];
  });

  const student = (over: Record<string, unknown>) => ({
    student_profile_id: "st-1", student_name: "Aarav", student_code: "QA-ADM-001", report_card_id: "rc-1",
    status: "DRAFT", grade_letter: null, total_marks: 43, max_total_marks: 100, percentage: 43,
    waiting_papers: 0, fee_due: 25333.34, ...over,
  });

  it("lists only active classes and shows each student's outcome after publishing the class", async () => {
    vi.mocked(api.get).mockImplementation(async (url: string) =>
      url.endsWith("/report-cards/class") ? { data: [student({})] } : { data: [] },
    );
    vi.mocked(api.post).mockResolvedValue({
      data: {
        published: 0, held_fees_due: 1, waiting_for_marks: 0, blocked: 0,
        results: [{ student_profile_id: "st-1", student_name: "Aarav", outcome: "HELD_FEES_DUE", fee_due: 25333.34 }],
        students: [student({})],
      },
    });
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    const classPicker = await screen.findByLabelText("Class");
    await screen.findByRole("option", { name: "Grade 1 – A" });
    expect(screen.queryByRole("option", { name: "Grade 1 – Z" })).not.toBeInTheDocument();
    fireEvent.change(classPicker, { target: { value: "sec-1" } });
    await screen.findByText("Aarav (QA-ADM-001)");
    fireEvent.click(screen.getByRole("button", { name: "Publish class" }));
    expect(await screen.findByText(/Held – fees due/)).toBeInTheDocument();
    expect(screen.getByText(/0 published, 1 held for fees, 0 waiting for marks\./)).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith("/api/tenants/t-1/academic/report-cards/publish-class", {
      institutionId: "inst-1", sectionId: "sec-1",
    });
  });
  it("RT-04: refreshes the report card list after drafts are made, without reloading the page", async () => {
    let made = false;
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/report-cards/class")) return { data: [student({ status: null, report_card_id: null })] };
      if (url.endsWith("/report-cards")) return { data: made ? [{ report_card_id: "rc-1", full_name: "Aarav", status: "DRAFT" }] : [] };
      return { data: [] };
    });
    vi.mocked(api.post).mockImplementation(async () => { made = true; return { data: [student({})] }; });
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    await screen.findByRole("option", { name: "Grade 1 – A" });
    fireEvent.change(await screen.findByLabelText("Class"), { target: { value: "sec-1" } });
    await screen.findByText("Aarav (QA-ADM-001)");
    expect(screen.getByRole("option", { name: "No report cards yet" })).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Make draft report cards" }));
    await waitFor(() => expect(screen.queryByRole("option", { name: "No report cards yet" })).not.toBeInTheDocument());
    expect(screen.getByRole("option", { name: "Choose a student" })).toBeInTheDocument();
  });

  it("FN-10: the Principal withdraws a published card with a reason; others see no button", async () => {
    const card = { report_card_id: CARD_ID, institution_id: "inst-1", student_profile_id: "st-1", full_name: "Aarav", student_code: "QA-ADM-001",
      academic_session_label: "2026-27", semester_label: null, sgpa: null, cgpa: null, total_credits: 0, grade_letter: null,
      verification_hash: "h", status: "PUBLISHED", published_at: "2026-12-22", lines: [] };
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/report-cards")) return { data: [{ ...card }] };
      if (url.endsWith(`/report-cards/${CARD_ID}`)) return { data: card };
      return { data: [] };
    });
    vi.mocked(api.post).mockResolvedValue({ data: { report_card_id: CARD_ID, status: "DRAFT" } });
    access.actions = ["RESULT_PUBLISH", "RESULT_VIEW"];
    const { unmount } = render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    fireEvent.change(await screen.findByLabelText("Report card"), { target: { value: CARD_ID } });
    await screen.findByRole("button", { name: "Download PDF" });
    expect(screen.queryByRole("button", { name: "Withdraw report card" })).not.toBeInTheDocument();
    unmount();

    access.actions = ["RESULT_PUBLISH", "RESULT_VIEW", "RESULT_WITHDRAW"];
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    fireEvent.change(await screen.findByLabelText("Report card"), { target: { value: CARD_ID } });
    fireEvent.click(await screen.findByRole("button", { name: "Withdraw report card" }));
    fireEvent.change(await screen.findByLabelText(/Reason for withdrawing/), { target: { value: "Grade was missing" } });
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Withdraw report card" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith(`/api/tenants/t-1/academic/report-cards/${CARD_ID}/withdraw`, { reason: "Grade was missing" }));
    expect(await screen.findByText(/withdrawn and is a draft again/)).toBeInTheDocument();
  });

  it.each([["SCHOOL", false], ["COLLEGE", true]])("EX-18: a %s card shows its class and marks, credits only for colleges", async (type, credits) => {
    const card = { report_card_id: CARD_ID, full_name: "Aarav", student_code: "QA-ADM-001", admission_id: "ADM-7", institution_name: "QA School",
      institution_type: type, class_section: "Grade 1 – A", academic_session_label: "2026-27", semester_label: null, sgpa: null, cgpa: null,
      total_credits: 0, grade_letter: null, verification_hash: "h", status: "PUBLISHED", total_marks: 43, max_total_marks: 50, percentage: 86,
      overall_outcome: "PASS", lines: [{ exam_name: "Mid-term", subject_name: "English", marks_obtained: 43, max_marks: 50, pass_marks: 20, is_absent: false, is_pass: true, grade_label: null }] };
    vi.mocked(api.get).mockImplementation(async (url: string) => {
      if (url.endsWith("/report-cards")) return { data: [card] };
      if (url.endsWith(`/report-cards/${CARD_ID}`)) return { data: card };
      return { data: [] };
    });
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Pick school" }));
    fireEvent.change(await screen.findByLabelText("Report card"), { target: { value: CARD_ID } });
    expect(await screen.findByText("ADM-7")).toBeInTheDocument();
    expect(screen.getByText("Grade 1 – A", { selector: "dd" })).toBeInTheDocument();
    expect(screen.getByText(/43 \/ 50 \(86%\)/)).toBeInTheDocument();
    expect(within(screen.getByRole("region", { name: "Marks by subject" })).getByText("English")).toBeInTheDocument();
    expect(screen.queryAllByText(/^(SGPA|CGPA|Total credits)$/)).toHaveLength(credits ? 3 : 0);
  });
});

describe("Find a report card", () => {
  beforeEach(() => {
    vi.mocked(api.get).mockReset().mockResolvedValue({ data: [] });
    access.actions = ["RESULT_PUBLISH", "RESULT_VIEW"];
  });

  it("refuses something that is not a reference without calling the server", () => {
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Or enter a report card reference"), { target: { value: "../class" } });
    fireEvent.click(screen.getByRole("button", { name: "Load report card" }));
    expect(screen.getByText(/This is not a report card reference/)).toBeInTheDocument();
    expect(api.get).not.toHaveBeenCalled();
  });

  it("asks the server for a full reference", async () => {
    const id = "123e4567-e89b-12d3-a456-426614174000";
    vi.mocked(api.get).mockRejectedValue(new Error("not found"));
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    fireEvent.change(screen.getByLabelText("Or enter a report card reference"), { target: { value: ` ${id} ` } });
    fireEvent.click(screen.getByRole("button", { name: "Load report card" }));
    await waitFor(() => expect(api.get).toHaveBeenCalledWith(`/api/tenants/t-1/academic/report-cards/${id}`));
  });

  it("describes the page to a viewer without offering to publish", () => {
    access.actions = ["RESULT_VIEW"];
    render(<MemoryRouter><ReportCardViewerPage /></MemoryRouter>);
    expect(screen.getByText("See the results of a class, or open one student's report card to print it.")).toBeInTheDocument();
    expect(screen.queryByText(/Make and publish/)).not.toBeInTheDocument();
  });
});
