import { describe, it, expect, vi } from "vitest";
import { render, screen, fireEvent } from "@testing-library/react";
import { PersonRolesCard } from "./PersonRolesCard";

const mocks = vi.hoisted(() => ({
  list: vi.fn().mockResolvedValue([
    { userRoleAssignmentId: "a1", roleCode: "CLASS_TEACHER", roleName: "Class Teacher", scopeType: "INSTITUTION", institutionId: "inst-1", status: "ACTIVE", effectiveFrom: "2026-12-01T00:00:00Z" },
  ]),
}));
vi.mock("../../store/hooks", () => ({ useAppSelector: (fn: (s: unknown) => unknown) => fn({ auth: { user: { tenantId: "t1" } } }) }));
vi.mock("../../hooks", () => ({
  useFeedback: () => ({ success: vi.fn() }),
  useInstitutions: () => ({ institutions: [{ institutionId: "inst-1", institutionName: "Main School", institutionType: "SCHOOL" }] }),
}));
vi.mock("../../features/institution-admin/api/roleAssignmentService", () => ({
  roleAssignmentService: { listUserRoleAssignments: mocks.list, assignRole: vi.fn(), endRoleAssignment: vi.fn() },
}));
vi.mock("../../features/institution-admin/components/RoleSelect", () => ({
  RoleSelect: ({ label, onChange }: { label: string; onChange: (v: string) => void }) => (
    <label>{label}<select aria-label={label} onChange={(e) => onChange(e.target.value)}><option value="">-</option><option value="ACCOUNTANT">Accountant</option></select></label>
  ),
}));
vi.mock("../../features/institution-admin/components/InstitutionPicker", () => ({
  InstitutionPicker: ({ onChange }: { onChange: (v: string) => void }) => <button onClick={() => onChange("inst-1")}>pick place</button>,
}));

describe("PersonRolesCard", () => {
  it("warns that a new role at the same place replaces the old one", async () => {
    render(<PersonRolesCard userAccountId="u1" />);
    expect(await screen.findByText("Class Teacher")).toBeInTheDocument();
    expect(screen.queryByText("This replaces the current role here")).not.toBeInTheDocument();
    fireEvent.click(screen.getByText("pick place"));
    fireEvent.change(screen.getByLabelText("Give or change a role"), { target: { value: "ACCOUNTANT" } });
    expect(screen.getByText("This replaces the current role here")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Change role" })).toBeInTheDocument();
  });
});
