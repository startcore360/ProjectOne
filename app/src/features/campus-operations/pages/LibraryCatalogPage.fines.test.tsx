import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { campusOperationsApi, type LibraryFine } from "../api/campusOperationsApi";
import LibraryCatalogPage from "./LibraryCatalogPage";

const state = vi.hoisted(() => ({
  auth: { user: { tenantId: "tenant-1" } },
  tenantPermissions: { current: { institutionId: "inst-1", allowedActions: ["FINE_COLLECT", "CONCESSION_REQUEST"] } },
}));
vi.mock("../../../store/hooks", () => ({ useAppSelector: (fn: (value: typeof state) => unknown) => fn(state) }));
vi.mock("../../user-management/api/userManagementService", () => ({
  userManagementService: { listUsers: vi.fn().mockResolvedValue({ data: { users: [] } }) },
}));
vi.mock("../api/campusOperationsApi", () => ({
  campusOperationsApi: { fines: vi.fn(), fineWaivers: vi.fn().mockResolvedValue([]), payFine: vi.fn().mockResolvedValue({}) },
}));

const service = vi.mocked(campusOperationsApi);
const fine = (id: string, status: LibraryFine["fee_installment_status"]): LibraryFine => ({
  id, circulation_id: `c-${id}`, amount: 50, amount_paid: 0, outstanding: 50, status: "OUTSTANDING",
  assessed_at: "2026-12-01T00:00:00Z", borrower_user_id: null, title: `Book ${id}`, borrower_name: `Reader ${id}`,
  fee_installment_status: status,
});
const row = async (id: string) => within((await screen.findByText(`Book ${id}`)).closest("tr") as HTMLElement);

async function openFines(...fines: LibraryFine[]) {
  service.fines.mockResolvedValue(fines);
  render(<LibraryCatalogPage />);
  const tab = screen.queryByRole("tab", { name: /fines/i });
  if (tab) fireEvent.click(tab);
}

describe("LibraryCatalogPage fines on the fee account", () => {
  beforeEach(() => { service.payFine.mockClear(); });

  it("tells the librarian who collects a student fine and offers no collect button for it", async () => {
    await openFines(fine("student", "UNPAID"), fine("staff", null), fine("cancelled", "CANCELLED"));
    const student = await row("student");
    expect(student.getByText(/Ask the Accountant or School Admin to collect it on the Collect fees page/)).toBeInTheDocument();
    expect(student.queryByRole("button", { name: "Collect full fine" })).not.toBeInTheDocument();
    expect(student.getByRole("button", { name: "Request waiver approval" })).toBeInTheDocument();
    for (const id of ["staff", "cancelled"]) {
      expect((await row(id)).getByRole("button", { name: "Collect full fine" })).toBeEnabled();
    }
  });

  it("closes a fine that was already paid under Fees with a clear warning not to collect again", async () => {
    await openFines(fine("paid", "PAID"));
    const paid = await row("paid");
    expect(paid.queryByRole("button", { name: "Collect full fine" })).not.toBeInTheDocument();
    fireEvent.click(paid.getByRole("button", { name: "Mark as paid" }));
    const dialog = within(await screen.findByRole("dialog"));
    expect(dialog.getByText(/Do not collect money again/)).toBeInTheDocument();
    fireEvent.click(dialog.getByRole("button", { name: "Mark as paid" }));
    await waitFor(() => expect(service.payFine).toHaveBeenCalledWith("tenant-1", "inst-1", "paid"));
  });
});
