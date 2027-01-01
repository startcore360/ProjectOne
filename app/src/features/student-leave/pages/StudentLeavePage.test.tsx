import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";
import StudentLeavePage from "./StudentLeavePage";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn() } }));
const user = vi.hoisted(() => ({ tenantId: "t-1", userType: "STUDENT" }));
vi.mock("../../../store/hooks", () => ({
  useAppSelector: (fn: (s: unknown) => unknown) => fn({ auth: { user } }),
}));

const get = vi.mocked(api.get);
const post = vi.mocked(api.post);

const applicant = (type: "COLLEGE" | "SCHOOL", name = "Asha Rao", id = "e-1") => ({
  studentId: `s-${id}`, enrollmentId: id, studentName: name, sectionLabel: "Section A",
  institutionId: "i-1", institutionType: type,
});

const leave = (over: Record<string, unknown> = {}) => ({
  leaveRequestId: "l-1", studentId: "s-e-1", studentName: "Asha Rao", sectionLabel: "Section A",
  fromDate: "2099-03-02", toDate: "2099-03-03", unit: "FULL_DAY", days: 2, reason: "Family function",
  status: "PENDING", currentStepLabel: "With the mentor", decisionRemark: null, createdAt: "2099-03-01T10:00:00Z",
  ...over,
});

function serve(applicants: unknown[], leaves: unknown[]) {
  get.mockImplementation((url: string) =>
    Promise.resolve({ data: url.endsWith("/applicants") ? applicants : leaves }),
  );
}

async function openDialog() {
  fireEvent.click(await screen.findByRole("button", { name: "Apply for leave" }));
  return screen.getByRole("dialog");
}

const type = (dialog: HTMLElement, label: RegExp, value: string) =>
  fireEvent.change(within(dialog).getByLabelText(label), { target: { value } });

describe("StudentLeavePage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    user.userType = "STUDENT";
  });

  it("shows the college hint and sends a half-day request", async () => {
    serve([applicant("COLLEGE")], []);
    post.mockResolvedValue({ data: leave() });
    render(<StudentLeavePage />);
    expect(await screen.findByText("No leave requests yet")).toBeInTheDocument();
    expect(screen.getByText(/still counts as absent/)).toBeInTheDocument();
    const dialog = await openDialog();
    expect(within(dialog).getByText(/your mentor decides/)).toBeInTheDocument();
    expect(within(dialog).queryByRole("radio")).not.toBeInTheDocument();
    type(dialog, /From date/, "2099-03-02");
    type(dialog, /To date/, "2099-03-02");
    fireEvent.click(within(dialog).getByRole("radio", { name: "Half day" }));
    type(dialog, /Reason/, "  Doctor visit  ");
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/tenants/t-1/student-leave", {
      enrollmentId: "e-1", fromDate: "2099-03-02", toDate: "2099-03-02", unit: "HALF_DAY", reason: "Doctor visit",
    }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("shows the school hint to a parent", async () => {
    user.userType = "GUARDIAN";
    serve([applicant("SCHOOL")], []);
    render(<StudentLeavePage />);
    const dialog = await openDialog();
    expect(within(dialog).getByText(/the class teacher decides/)).toBeInTheDocument();
    expect(within(dialog).getByText(/Longer: the class teacher first, then the Principal\./)).toBeInTheDocument();
    expect(within(dialog).queryByText(/mentor/)).not.toBeInTheDocument();
  });

  it("does not let a school student apply", async () => {
    serve([applicant("SCHOOL")], []);
    render(<StudentLeavePage />);
    expect(await screen.findByText("Leave cannot be applied from this account")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Apply for leave" })).not.toBeInTheDocument();
  });

  it("blocks a past date, an end before the start and a short reason", async () => {
    serve([applicant("COLLEGE")], []);
    render(<StudentLeavePage />);
    const dialog = await openDialog();
    type(dialog, /From date/, "2020-01-05");
    type(dialog, /To date/, "2020-01-02");
    type(dialog, /Reason/, "ill");
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    await waitFor(() => expect(within(dialog).getAllByRole("alert").length).toBeGreaterThan(0));
    expect(post).not.toHaveBeenCalled();
  });

  it("shows the server's message and keeps the dialog open", async () => {
    serve([applicant("COLLEGE")], []);
    post.mockRejectedValue({ isAxiosError: true, response: { status: 409, data: { error: "You already have leave for these dates." } } });
    render(<StudentLeavePage />);
    const dialog = await openDialog();
    type(dialog, /From date/, "2099-03-02");
    type(dialog, /To date/, "2099-03-04");
    type(dialog, /Reason/, "Family function");
    fireEvent.click(within(dialog).getByRole("button", { name: "Send request" }));
    expect(await within(dialog).findByText(/already have leave/)).toBeInTheDocument();
  });

  it("lists requests and cancels only a pending one, with a reason", async () => {
    serve([applicant("COLLEGE")], [
      leave(),
      leave({ leaveRequestId: "l-2", status: "APPROVED", currentStepLabel: null, decisionRemark: "Get well soon" }),
    ]);
    post.mockResolvedValue({ data: leave({ status: "CANCELLED" }) });
    render(<StudentLeavePage />);
    expect(await screen.findByText("With the mentor")).toBeInTheDocument();
    expect(screen.getByText("Get well soon")).toBeInTheDocument();
    expect(screen.getAllByText("2 Mar 2099 to 3 Mar 2099")).toHaveLength(2);
    const cancels = screen.getAllByRole("button", { name: "Cancel request" });
    expect(cancels).toHaveLength(1);
    fireEvent.click(cancels[0]);
    const dialog = screen.getByRole("dialog");
    type(dialog, /Reason for cancelling/, "Plans changed");
    fireEvent.click(within(dialog).getByRole("button", { name: "Cancel request" }));
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/tenants/t-1/student-leave/l-1/cancel", { reason: "Plans changed" }));
  });

  it("shows an error with a retry", async () => {
    get.mockRejectedValue(new Error("Network is down."));
    render(<StudentLeavePage />);
    expect(await screen.findByText("Leave requests could not be loaded")).toBeInTheDocument();
    serve([applicant("COLLEGE")], []);
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(await screen.findByText("No leave requests yet")).toBeInTheDocument();
  });
});
