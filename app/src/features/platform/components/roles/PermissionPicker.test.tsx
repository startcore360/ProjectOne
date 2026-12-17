import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { ActionCatalogItem } from "../../api/platformRoleService";
import { PermissionPicker } from "./PermissionPicker";

const catalog: ActionCatalogItem[] = [
  {
    actionCode: "TENANT_READ",
    description: "View institutions",
    moduleName: "Tenant access",
    sensitive: false,
    lockedReason: null,
  },
  {
    actionCode: "TENANT_WRITE",
    description: "Manage institutions",
    moduleName: "Tenant access",
    sensitive: false,
    lockedReason: null,
  },
  {
    actionCode: "SUPPORT_ACCESS_USE",
    description: "Use tenant support access",
    moduleName: "Support",
    sensitive: true,
    lockedReason: null,
  },
];

describe("PermissionPicker", () => {
  it("uses labelled design-system controls and preserves permission changes", () => {
    const onChange = vi.fn();
    render(
      <PermissionPicker
        catalog={catalog}
        base="PLATFORM_ADMIN"
        selected={{ TENANT_READ: "SHARED" }}
        onChange={onChange}
      />,
    );

    expect(screen.getByRole("checkbox", { name: /View institutions/ })).toBeChecked();
    const accessMode = screen.getByRole("combobox", { name: "Who does View institutions" });
    fireEvent.change(accessMode, { target: { value: "HANDED_OVER" } });
    expect(onChange).toHaveBeenCalledWith({ TENANT_READ: "HANDED_OVER" });

    fireEvent.click(screen.getByRole("checkbox", { name: /Manage institutions/ }));
    expect(onChange).toHaveBeenCalledWith({ TENANT_READ: "SHARED", TENANT_WRITE: "SHARED" });
  });

  it("keeps locked permissions disabled and explains why", () => {
    render(
      <PermissionPicker
        catalog={catalog}
        base="PLATFORM_ADMIN"
        selected={{}}
        onChange={vi.fn()}
      />,
    );

    expect(screen.getByRole("checkbox", { name: /Use tenant support access/ })).toBeDisabled();
    expect(screen.getByText("Only support roles can use tenant-granted access.")).toBeInTheDocument();
  });
});
