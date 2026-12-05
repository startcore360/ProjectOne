import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { StaffImportModal } from "./StaffImportModal";

vi.mock("../../api/staffImportService", () => ({
  staffImportService: {
    template: vi.fn(),
    check: vi.fn(),
    start: vi.fn(),
    errors: vi.fn(),
    signInSheet: vi.fn(),
  },
}));

describe("StaffImportModal", () => {
  it("shows the institution CSV workflow and the required staff fields", () => {
    render(
      <StaffImportModal
        tenantId="tenant"
        institutionId="institution"
        isOpen
        onClose={() => {}}
        onComplete={() => {}}
      />,
    );
    expect(screen.getByText(/Use the institution-specific template/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Check staff file" })).toBeInTheDocument();
    expect(screen.getByText(/employment type/)).toBeInTheDocument();
  });
});
