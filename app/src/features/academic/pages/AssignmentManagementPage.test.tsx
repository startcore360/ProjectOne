import { fireEvent, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AssignmentManagementPage from "./AssignmentManagementPage";

const mocks = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), choices: {} as unknown }));
vi.mock("../../../services/axios", () => ({ default: { get: mocks.get, post: mocks.post } }));
vi.mock("../../../store/hooks", () => ({ useAppSelector: () => "t1" }));
vi.mock("../../institution-admin/hooks/useActiveInstitutionId", () => ({ useActiveInstitutionId: () => "i1" }));
vi.mock("../../institution-admin/components/InstitutionPicker", () => ({
  InstitutionPicker: ({ onChange }: { onChange: (id: string) => void }) => (
    <button type="button" onClick={() => onChange("i1")}>Pick school</button>
  ),
}));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useInstitutions: () => ({ institutions: [{ institutionId: "i1", institutionName: "School" }] }),
}));
vi.mock("../hooks/useAcademicLookups", () => ({
  useAcademicLookups: () => ({
    loading: false, error: "", sectionOptions: [{ id: "all", label: "Every section", classId: "c" }],
    offeringOptions: [{ id: "o-all", label: "Every subject", classId: "c" }],
    sectionNameById: new Map(), offeringNameById: new Map(),
  }),
}));

async function open(choices: unknown) {
  mocks.get.mockImplementation((url: string) =>
    url.endsWith("/choices") ? (choices instanceof Error ? Promise.reject(choices) : Promise.resolve({ data: choices })) : Promise.resolve({ data: [] }));
  render(<MemoryRouter><AssignmentManagementPage /></MemoryRouter>);
  const pick = screen.queryAllByRole("button", { name: "Pick school" })[0];
  if (pick) fireEvent.click(pick);
}

describe("AssignmentManagementPage (TPA-27)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("offers a teacher only the sections and subjects they teach", async () => {
    await open({ ownOnly: true, items: [
      { sectionId: "s1", sectionName: "LKG - A", courseOfferingId: "o1", subjectName: "Maths" },
      { sectionId: "s2", sectionName: "LKG - B", courseOfferingId: "o2", subjectName: "English" },
    ] });
    fireEvent.change((await screen.findByRole("option", { name: "LKG - A" })).closest("select") as HTMLSelectElement, { target: { value: "s1" } });
    expect(await screen.findByRole("option", { name: "Maths" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "English" })).not.toBeInTheDocument();
    expect(screen.queryByRole("option", { name: "Every section" })).not.toBeInTheDocument();
  });

  it("tells a teacher with no subject what to do", async () => {
    await open({ ownOnly: true, items: [] });
    expect(await screen.findByText(/You do not teach a subject yet/)).toBeInTheDocument();
  });

  it("shows an error and keeps save disabled for a due date in the past", async () => {
    await open({ ownOnly: false, items: [] });
    fireEvent.change(await screen.findByLabelText("Due date and time", { exact: false, selector: "input" }), { target: { value: "2020-01-01T09:00" } });
    expect(screen.getByText("This time has already passed. Choose a later date and time.")).toBeInTheDocument();
    expect(screen.getByLabelText("Due date and time", { exact: false, selector: "input" })).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByRole("button", { name: /create|save/i })).toBeDisabled();
    expect(mocks.post).not.toHaveBeenCalled();
  });

  it("keeps the full lists for other roles, and when the server has no such list yet", async () => {
    await open(new Error("404"));
    expect(await screen.findByRole("option", { name: "Every section" })).toBeInTheDocument();
  });
});
