import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen } from "@testing-library/react";
import api from "../../../services/axios";
import { HomeworkList } from "./HomeworkList";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

describe("HomeworkList (FN-52)", () => {
  beforeEach(() => vi.clearAllMocks());

  it("lists subject, title, details and due date, view-only", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{
      assignment_id: "a1", title: "QA TEST R4 English homework", description: "Read chapter 3",
      due_at: "2099-12-28T11:30:00Z", subject_name: "English",
    }] } as never);
    render(<HomeworkList endpoint="/homework" />);
    const row = (await screen.findByText("QA TEST R4 English homework")).closest("tr")!;
    expect(row).toHaveTextContent("English");
    expect(row).toHaveTextContent("Read chapter 3");
    expect(row).toHaveTextContent("28 Dec 2099");
    expect(screen.queryByRole("button", { name: /submit/i })).toBeNull();
  });

  it("marks homework whose due date has passed", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{ assignment_id: "a2", title: "Old", due_at: "2020-01-01T10:00:00Z" }] } as never);
    render(<HomeworkList endpoint="/homework" />);
    expect(await screen.findByText("Past due date")).toBeInTheDocument();
  });

  it("shows an empty state and an error with retry", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    const { unmount } = render(<HomeworkList endpoint="/homework" />);
    expect(await screen.findByText("No homework right now")).toBeInTheDocument();
    unmount();

    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 500 } });
    render(<HomeworkList endpoint="/homework" />);
    expect(await screen.findByText("Could not load homework")).toBeInTheDocument();
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("No homework right now")).toBeInTheDocument();
  });
});
