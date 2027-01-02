import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import api from "../../../services/axios";
import { HomeworkList } from "./HomeworkList";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));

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

const college = {
  assignment_id: "c1", title: "Lab report", due_at: "2099-01-01T10:00:00Z", max_marks: 10, online_submission: true,
  assignment_status: "PUBLISHED", institution_id: "i1", student_profile_id: "s1",
};
const give = (row: object) => vi.mocked(api.get).mockResolvedValue({ data: [row] } as never);
const student = <HomeworkList endpoint="/homework" tenantId="t1" canHandIn />;

describe("HomeworkList status and hand in", () => {
  beforeEach(() => vi.resetAllMocks());

  it("shows the school status and teacher remark, with no hand in", async () => {
    give({ assignment_id: "s", title: "Sums", due_at: "2099-01-01T10:00:00Z", homework_status: "NOT_SUBMITTED", teacher_remark: "Bring it tomorrow" });
    render(student);
    expect(await screen.findByText("Not submitted")).toBeInTheDocument();
    expect(screen.getByText(/Bring it tomorrow/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /hand in/i })).not.toBeInTheDocument();
  });

  it("shows marks, penalty and feedback", async () => {
    give({ ...college, submitted_at: "2098-12-30T10:00:00Z", is_late: true, final_marks: 8, late_penalty_marks: 1, feedback: "Neat work" });
    render(student);
    expect(await screen.findByText("Marks: 8 of 10")).toBeInTheDocument();
    expect(screen.getByText("Late penalty: 1 marks taken off")).toBeInTheDocument();
    expect(screen.getByText(/Neat work/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /hand in/i })).not.toBeInTheDocument();
  });

  it.each([
    ["a parent", {}, false],
    ["closed work", { assignment_status: "CLOSED" }, true],
    ["late work that is not allowed", { due_at: "2020-01-01T10:00:00Z" }, true],
  ])("has no Hand in for %s", async (_name, change, canHandIn) => {
    give({ ...college, ...change });
    render(<HomeworkList endpoint="/homework" tenantId="t1" canHandIn={canHandIn} />);
    expect(await screen.findByText("Not handed in")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /hand in/i })).not.toBeInTheDocument();
  });

  it("shows the late rule when late work is allowed", async () => {
    give({ ...college, due_at: "2020-01-01T10:00:00Z", allow_late_submission: true, late_penalty_percent_per_day: 5 });
    render(student);
    expect(await screen.findByText(/loses 5% of the maximum marks/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Hand in Lab report" })).toBeInTheDocument();
  });

  async function openHandIn() {
    give(college);
    render(student);
    fireEvent.click(await screen.findByRole("button", { name: "Hand in Lab report" }));
  }
  const choose = () => fireEvent.change(screen.getByLabelText(/Your file/), { target: { files: [new File(["x"], "report.pdf", { type: "application/pdf" })] } });

  it("needs a file", async () => {
    await openHandIn();
    fireEvent.click(screen.getByRole("button", { name: "Hand in file" }));
    expect(await screen.findByText("Choose a file to hand in.")).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();
  });

  it("hands in the file and reloads", async () => {
    await openHandIn();
    choose();
    vi.mocked(api.post).mockResolvedValueOnce({ data: {} } as never);
    fireEvent.click(screen.getByRole("button", { name: "Hand in file" }));
    await waitFor(() => expect(api.get).toHaveBeenCalledTimes(2));
    expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/academic/assignments/c1/submissions", expect.any(FormData),
      expect.objectContaining({ params: { studentProfileId: "s1", institutionId: "i1" } }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  });

  it("keeps the form open when the server refuses", async () => {
    await openHandIn();
    choose();
    vi.mocked(api.post).mockRejectedValueOnce({ isAxiosError: true, response: { status: 422, data: { error: "You have already handed in this work." } } });
    fireEvent.click(screen.getByRole("button", { name: "Hand in file" }));
    expect((await screen.findAllByText(/already handed in/)).length).toBeGreaterThan(0);
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });
});
