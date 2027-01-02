import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { institutionService } from "../api/institutionService";
import { roleAssignmentService, type RoleDefinitionItem } from "../api/roleAssignmentService";
import { RoleSelect } from "./RoleSelect";

const role = (roleCode: string, roleName: string, roleLevel: RoleDefinitionItem["roleLevel"]) =>
  ({
    roleDefinitionId: null,
    tenantId: "t",
    roleCode,
    roleName,
    roleLevel,
    roleOrigin: "STANDARD",
    sensitiveRole: false,
    status: "ACTIVE",
  }) as RoleDefinitionItem;

describe("RoleSelect", () => {
  afterEach(() => vi.restoreAllMocks());

  it("offers roles by name for this kind of tenant and reports the chosen role code", async () => {
    vi.spyOn(roleAssignmentService, "listRoles").mockResolvedValue([
      role("CLASS_TEACHER", "Class Teacher", "SCHOOL"),
      role("PRINCIPAL_COLLEGE", "Principal (College)", "COLLEGE"),
    ]);
    vi.spyOn(institutionService, "getHierarchy").mockResolvedValue({
      tenantId: "t",
      tenantName: "S",
      tenantType: "STANDALONE_SCHOOL",
      institutions: [],
    } as never);
    const onChange = vi.fn();
    render(<RoleSelect id="r" label="Role (optional)" tenantId="t" value="" onChange={onChange} />);

    const select = await screen.findByLabelText(/Role \(optional\)/i);
    await waitFor(() => expect(select).toBeEnabled());
    expect(screen.getByRole("option", { name: "Class Teacher" })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: /Principal \(College\)/ })).not.toBeInTheDocument();
    fireEvent.change(select, { target: { value: "CLASS_TEACHER" } });
    expect(onChange).toHaveBeenCalledWith("CLASS_TEACHER");
  });

  it("falls back to 'no role yet' with a plain message when roles cannot be loaded", async () => {
    vi.spyOn(roleAssignmentService, "listRoles").mockRejectedValue(new Error("down"));
    vi.spyOn(institutionService, "getHierarchy").mockRejectedValue(new Error("down"));
    render(<RoleSelect id="r" label="Role" tenantId="t" value="" onChange={vi.fn()} />);

    expect(await screen.findByText(/Roles could not be loaded/i)).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "No role yet (assign later)" })).toBeInTheDocument();
  });
});
