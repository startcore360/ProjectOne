import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AcademicYearStatusModal } from "./AcademicYearStatusModal";
import { yearStatusAction } from "./academicYearStatus";
import { institutionService, type AcademicSessionItem } from "../../api/institutionService";

vi.mock("../../api/institutionService", () => ({
  institutionService: { changeAcademicSessionStatus: vi.fn() },
}));

const year = (id: string, label: string, status: string): AcademicSessionItem => ({
  academicSessionId: id,
  tenantId: "t1",
  institutionId: "i1",
  sessionLabel: label,
  startDate: "2026-06-01",
  endDate: "2027-03-31",
  academicYear: 2026,
  status,
  rowVersion: 1,
});

describe("AcademicYearStatusModal", () => {
  beforeEach(() => vi.mocked(institutionService.changeAcademicSessionStatus).mockReset());

  it("maps each status to its next step", () => {
    expect(yearStatusAction("PLANNED")).toBe("start");
    expect(yearStatusAction("ACTIVE")).toBe("close");
    expect(yearStatusAction("CLOSED")).toBe("reopen");
  });

  it("starting a planned year names the active year it will close", async () => {
    const planned = year("y2", "2026-27", "PLANNED");
    const active = year("y1", "2025-26", "ACTIVE");
    vi.mocked(institutionService.changeAcademicSessionStatus).mockResolvedValue({ ...planned, status: "ACTIVE" });
    const onChanged = vi.fn();
    render(
      <AcademicYearStatusModal tenantId="t1" year={planned} allYears={[active, planned]} onClose={vi.fn()} onChanged={onChanged} />,
    );

    expect(screen.getByText(/2025-26 is active now and will be closed/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Start year" }));

    await waitFor(() =>
      expect(institutionService.changeAcademicSessionStatus).toHaveBeenCalledWith("t1", "y2", "ACTIVE", undefined),
    );
    expect(onChanged).toHaveBeenCalledWith("2026-27 is now the active year; 2025-26 closed.");
  });

  it("reopening asks for a reason before calling the server", async () => {
    const closed = year("y1", "2025-26", "CLOSED");
    vi.mocked(institutionService.changeAcademicSessionStatus).mockResolvedValue({ ...closed, status: "ACTIVE" });
    render(<AcademicYearStatusModal tenantId="t1" year={closed} allYears={[closed]} onClose={vi.fn()} onChanged={vi.fn()} />);

    fireEvent.click(screen.getByRole("button", { name: "Reopen year" }));
    // The empty reason is caught before anything is sent.
    await waitFor(() => expect(screen.getByLabelText(/Why reopen this year/)).toHaveAttribute("aria-invalid", "true"));
    expect(institutionService.changeAcademicSessionStatus).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/Why reopen this year/), { target: { value: "Marks were entered late" } });
    fireEvent.click(screen.getByRole("button", { name: "Reopen year" }));
    await waitFor(() =>
      expect(institutionService.changeAcademicSessionStatus).toHaveBeenCalledWith(
        "t1",
        "y1",
        "ACTIVE",
        "Marks were entered late",
      ),
    );
  });
});
