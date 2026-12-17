import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import { clearSharedGet } from "../api/sharedGet";
import api from "../../../services/axios";
import { ClassParentContactsPanel } from "./ClassParentContactsPanel";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

describe("ClassParentContactsPanel", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

  it("lists the class parents for a class teacher", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [
      { student_name: "Aarav", student_code: "S-1", class_name: "Grade 8", section_name: "A",
        guardian_name: "Mr. Sharma", relationship: "FATHER", is_primary: true, mobile: "+919876543210" },
    ] } as never);
    render(<ClassParentContactsPanel tenantId="t1" />);
    expect(await screen.findByText(/Aarav/)).toBeInTheDocument();
    expect(screen.getByText(/Mr\. Sharma · primary/)).toBeInTheDocument();
    expect(screen.getByText("Father")).toBeInTheDocument();
    expect(screen.getByText("+919876543210")).toBeInTheDocument();
  });

  it("renders nothing for a teacher who is not a class teacher (empty list)", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    const { container } = render(<ClassParentContactsPanel tenantId="t1" />);
    // Wait a tick for the fetch to resolve, then the panel should be absent.
    await new Promise((r) => setTimeout(r, 0));
    expect(container.querySelector(".app-panel, [class*='panel']")).toBeNull();
    expect(screen.queryByText(/parent contacts/i)).not.toBeInTheDocument();
  });

  it("offers a Retry on failure", async () => {
    vi.mocked(api.get)
      .mockRejectedValueOnce({ response: { status: 503 } })
      .mockResolvedValueOnce({ data: [{ student_name: "Aarav", guardian_name: "Mr. Sharma", relationship: "FATHER", mobile: "+911" }] } as never);
    render(<ClassParentContactsPanel tenantId="t1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    expect(await screen.findByText(/Aarav/)).toBeInTheDocument();
  });
});
