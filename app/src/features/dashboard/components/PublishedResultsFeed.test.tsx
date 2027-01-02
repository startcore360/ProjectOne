import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, within } from "@testing-library/react";
import { clearSharedGet } from "../api/sharedGet";
import api from "../../../services/axios";
import { PublishedResultsFeed } from "./PublishedResultsFeed";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

const examResult = {
  item_key: "pub-1", exam_name: "Unit Test 2 - Dec 2026", kind: "EXAM", published_at: "2026-12-22T12:30:00Z",
  total_marks: 43, max_total_marks: 100, percentage: 43, overall_outcome: "FAIL",
  lines: [
    { subject_name: "English", marks_obtained: 42, max_marks: 50, is_absent: false, is_pass: true },
    { subject_name: "Mathematics", marks_obtained: 1, max_marks: 50, is_absent: false, is_pass: false },
  ],
};

describe("PublishedResultsFeed (RT-03)", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

  it("shows every subject with marks, out of and result, then the total and percentage", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [examResult] } as never);
    render(<PublishedResultsFeed endpoint="/results" description="Published" emptyMessage="None yet." />);

    const result = await screen.findByRole("region", { name: "Unit Test 2 - Dec 2026" });
    const table = within(result).getByRole("table");
    const english = within(table).getByText("English").closest("tr")!;
    expect(english).toHaveTextContent("42");
    expect(english).toHaveTextContent("50");
    expect(english).toHaveTextContent("Pass");
    expect(within(table).getByText("Mathematics").closest("tr")).toHaveTextContent("Fail");
    expect(screen.getByText(/Total/)).toHaveTextContent("Total 43 / 100 (43%)");
    expect(screen.getByText(/Published 22 Dec 2026/)).toBeInTheDocument();
    expect(screen.queryByText(/Kind/)).not.toBeInTheDocument();
  });

  it("shows the grade and the exam column on a report card", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{
      ...examResult, item_key: "rc-1", kind: "REPORT_CARD", exam_name: "Report card 2026-27", grade_letter: "C1",
      lines: examResult.lines.map((l) => ({ ...l, exam_name: "Unit Test 2 - Dec 2026" })),
    }] } as never);
    render(<PublishedResultsFeed endpoint="/rc" description="Published" emptyMessage="None yet." />);

    expect(await screen.findByRole("columnheader", { name: "Exam" })).toBeInTheDocument();
    expect(screen.getByText(/Grade/)).toHaveTextContent("Grade C1");
  });

  it("shows a Grade column only when the subjects have grades (FN-10)", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{
      ...examResult, item_key: "pub-g", grade_letter: "D",
      lines: [
        { ...examResult.lines[0], grade_label: "A1" },
        { ...examResult.lines[1], grade_label: "E" },
      ],
    }] } as never);
    render(<PublishedResultsFeed endpoint="/graded" description="Published" emptyMessage="None yet." />);

    expect(await screen.findByRole("columnheader", { name: "Grade" })).toBeInTheDocument();
    expect(screen.getByText("English").closest("tr")).toHaveTextContent("A1");
    expect(screen.getByText("Mathematics").closest("tr")).toHaveTextContent("E");
  });

  it("shows the empty state, and a retry when loading fails", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    render(<PublishedResultsFeed endpoint="/empty" description="Published" emptyMessage="Results appear here once published." />);
    expect(await screen.findByText("No published results yet")).toBeInTheDocument();

    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 503 } }).mockResolvedValueOnce({ data: [examResult] } as never);
    render(<PublishedResultsFeed endpoint="/fails" description="Published" emptyMessage="None." />);
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));
    const result = await screen.findByRole("region", { name: "Unit Test 2 - Dec 2026" });
    expect(within(result).getByRole("table")).toBeInTheDocument();
  });
});
