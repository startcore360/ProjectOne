import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

vi.mock("../../../services/axios", () => ({
  default: { get: vi.fn(), post: vi.fn(), patch: vi.fn() },
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: () => Promise.resolve(true), dialog: null }),
}));

import { ExamPatternsPanel } from "../components/ExamPatternsPanel";
import { ExamRulesPanel } from "../components/ExamRulesPanel";

const rule = (over: Record<string, unknown> = {}) => ({
  id: "r1", institutionId: null, ruleName: "Main rule", internalMinPercent: 20, internalMaxPercent: 40,
  gradingSchemeVersionId: "g1", gradingSchemeName: "Ten point v1", versionNo: 1, effectiveFrom: "2026-06-01",
  status: "ACTIVE", version: 2, ...over,
});
const rules = (over: Record<string, unknown> = {}) => ({
  items: [rule()], canSet: true, wholeUniversity: false,
  gradingSchemes: [{ id: "g1", name: "Ten point v1", status: "ACTIVE" }], ...over,
});
const patterns = (over: Record<string, unknown> = {}) => ({
  items: [{
    id: "p1", institutionId: "i1", patternName: "Theory", versionNo: 1, status: "ACTIVE", version: 1, paperCount: 2,
    components: [
      { componentId: "a", name: "Test", isInternal: true, maxMarks: 30, passMarks: 10 },
      { componentId: "b", name: "Written", isInternal: false, maxMarks: 70, passMarks: 25 },
    ],
  }],
  canSet: true,
  activeRule: { id: "r1", name: "Main rule", internalMinPercent: 20, internalMaxPercent: 40 },
  ...over,
});
const get = (data: unknown) => vi.mocked(api.get).mockResolvedValue({ data });
const refusal = { isAxiosError: true, response: { status: 403, data: { status: 403, error: "No access" } } };

describe("exam rules and patterns", () => {
  beforeEach(() => vi.clearAllMocks());

  it("makes a new version of the active rule and keeps its name", async () => {
    get(rules());
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    render(<ExamRulesPanel tenantId="t1" institutionId="i1" />);
    expect(await screen.findByText("20% to 40%")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "New version of Main rule" }));
    expect(screen.getByLabelText(/Rule name/)).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/Highest internal share/), { target: { value: "10" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await screen.findByText("The highest percentage cannot be below the lowest.")).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/Highest internal share/), { target: { value: "" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/exam-rules", expect.objectContaining({
      ruleName: "Main rule", internalMinPercent: 20, internalMaxPercent: null, gradingSchemeVersionId: "g1",
    })));
  });

  it("makes a draft rule active with its version", async () => {
    get(rules({ items: [rule({ status: "DRAFT" })] }));
    vi.mocked(api.post).mockResolvedValue({ data: {} });
    render(<ExamRulesPanel tenantId="t1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Make Main rule active" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/exam-rules/r1/activation", null, { headers: { "If-Match": '"2"' } }));
  });

  it("shows no buttons to someone who may only read, and says when access is refused", async () => {
    get(rules({ canSet: false, gradingSchemes: [] }));
    const view = render(<ExamRulesPanel tenantId="t1" />);
    expect(await screen.findByText("Main rule")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /rule/i })).not.toBeInTheDocument();
    view.unmount();
    vi.mocked(api.get).mockRejectedValue(refusal);
    render(<ExamPatternsPanel tenantId="t1" institutionId="i1" />);
    await waitFor(() => expect(document.querySelector(".eds-skeleton")).toBeNull());
    expect(screen.queryByRole("button", { name: "New pattern" })).not.toBeInTheDocument();
  });

  it("shows the totals and the internal share while a new version is made", async () => {
    get(patterns());
    vi.mocked(api.post).mockResolvedValue({ data: { patternName: "Theory" } });
    render(<ExamPatternsPanel tenantId="t1" institutionId="i1" />);
    fireEvent.click(await screen.findByRole("button", { name: "New version of Theory" }));
    expect(screen.getByText(/Total 100, pass 35. Internal share 30%/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Maximum marks, part 1/), { target: { value: "5" } });
    fireEvent.click(screen.getByRole("button", { name: "Save new version" }));
    expect(await screen.findByText(/The pass marks of "Test" cannot be more/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Maximum marks, part 1/), { target: { value: "25" } });
    fireEvent.click(screen.getByRole("button", { name: "Save new version" }));
    await waitFor(() => expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/exam-patterns/p1/versions", {
      components: [
        { componentName: "Test", isInternal: true, maxMarks: 25, passMarks: 10 },
        { componentName: "Written", isInternal: false, maxMarks: 70, passMarks: 25 },
      ],
    }, { headers: { "If-Match": '"1"' } }));
  });

  it("asks for an active rule before a pattern is made", async () => {
    get(patterns({ items: [], activeRule: null }));
    render(<ExamPatternsPanel tenantId="t1" institutionId="i1" />);
    expect(await screen.findByText(/There is no active exam rule yet/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "New pattern" })).not.toBeInTheDocument();
  });
});
