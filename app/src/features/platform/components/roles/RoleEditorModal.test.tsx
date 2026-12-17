import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { ActionCatalogItem, RoleTemplateItem } from "../../api/platformRoleService";
import { RoleEditorModal } from "./RoleEditorModal";

const templates: RoleTemplateItem[] = [{
  platformRoleTemplateId: "template-1",
  templateName: "Billing starter",
  description: "A starting role for billing work",
  basePlatformRole: "BILLING_MANAGER",
  standard: false,
  locked: false,
  status: "ACTIVE",
  actionCodes: ["DISCOUNT_APPLY"],
}];

const catalog: ActionCatalogItem[] = [{
  actionCode: "DISCOUNT_APPLY",
  description: "Apply discounts",
  moduleName: "Billing",
  sensitive: false,
  lockedReason: null,
}];

describe("RoleEditorModal", () => {
  it("uses labelled design-system selectors and keeps template update disabled until a template is selected", () => {
    render(
      <RoleEditorModal
        role={null}
        catalog={catalog}
        templates={templates}
        onClose={vi.fn()}
        onSaved={vi.fn()}
      />,
    );

    const templateSelect = screen.getByRole("combobox", { name: "Start from template" });
    const baseSelect = screen.getByRole("combobox", { name: "Based on" });
    const updateTemplate = screen.getByRole("checkbox", {
      name: "Also update this template for future roles (existing roles won't change)",
    });

    expect(templateSelect).toHaveValue("");
    expect(baseSelect).toHaveValue("PLATFORM_ADMIN");
    expect(updateTemplate).toBeDisabled();

    fireEvent.change(templateSelect, { target: { value: "template-1" } });

    expect(baseSelect).toHaveValue("BILLING_MANAGER");
    expect(updateTemplate).toBeEnabled();
    fireEvent.click(updateTemplate);
    expect(updateTemplate).toBeChecked();
  });
});
