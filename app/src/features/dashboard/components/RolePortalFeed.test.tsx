import { beforeEach, describe, expect, it, vi } from "vitest";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { clearSharedGet } from "../api/sharedGet";
import api from "../../../services/axios";
import { RolePortalFeed } from "./RolePortalFeed";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

describe("RolePortalFeed", () => {
  beforeEach(() => { vi.clearAllMocks(); clearSharedGet(); });

  it("renders loading, success and a clear empty state independently", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({ data: [{ title: "Math homework", dueAt: "2026-11-30T10:00:00Z" }] } as never);
    render(<RolePortalFeed title="Homework due" endpoint="/one" emptyTitle="No homework due today" emptyMessage="Contact your Class Teacher." description="HOMEWORK" />);
    expect(screen.getByRole("status")).toHaveTextContent(/Loading homework due/i);
    expect(await screen.findByText("Math homework")).toBeInTheDocument();

    vi.mocked(api.get).mockResolvedValueOnce({ data: [] } as never);
    render(<RolePortalFeed title="Another feed" endpoint="/two" emptyTitle="No homework due today" emptyMessage="Contact your Class Teacher." description="HOMEWORK" />);
    expect(await screen.findByText("No homework due today")).toBeInTheDocument();
  });

  it("isolates a failing tile and retries only that endpoint", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 503 } })
      .mockResolvedValueOnce({ data: [{ title: "Published result" }] } as never)
      .mockResolvedValueOnce({ data: [] } as never);
    render(<>
      <RolePortalFeed title="Homework due" endpoint="/homework" emptyTitle="No homework due today" emptyMessage="None." description="HOMEWORK" />
      <RolePortalFeed title="Results" endpoint="/results" emptyTitle="No published results" emptyMessage="None." description="RESULTS" />
    </>);
    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn.t load/i);
    expect(await screen.findByText("Published result")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(await screen.findByText("No homework due today")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith("/homework");
    expect(api.get).toHaveBeenCalledWith("/results");
  });

  it("shows denied state without retry and never renders internal IDs", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 403 } });
    render(<RolePortalFeed title="Fees due" endpoint="/fees" emptyTitle="No fees due" emptyMessage="None." description="FEES" />);
    expect(await screen.findByRole("alert")).toHaveTextContent(/don.t have access/i);
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();

    vi.mocked(api.get).mockResolvedValueOnce({ data: [{ item_key: "secret-uuid", title: "Installment", student_profile_id: "secret-student" }] } as never);
    render(<RolePortalFeed title="Receipts" endpoint="/receipts" emptyTitle="No receipts" emptyMessage="None." description="RECEIPTS" />);
    expect(await screen.findByText("Installment")).toBeInTheDocument();
    expect(screen.queryByText("secret-uuid")).not.toBeInTheDocument();
    expect(screen.queryByText("secret-student")).not.toBeInTheDocument();
  });
  it("does not let a slow response for a previously selected child replace the current child's data", async () => {
    let resolveOld: ((value: unknown) => void) | undefined;
    const oldResponse = new Promise((resolve) => { resolveOld = resolve; });
    vi.mocked(api.get).mockReturnValueOnce(oldResponse as never)
      .mockResolvedValueOnce({ data: [{ title: "Current child result" }] } as never);
    const view = render(<RolePortalFeed title="Results" endpoint="/guardian/children/old/results" emptyTitle="No results" emptyMessage="None." description="RESULTS" />);
    view.rerender(<RolePortalFeed title="Results" endpoint="/guardian/children/current/results" emptyTitle="No results" emptyMessage="None." description="RESULTS" />);
    expect(await screen.findByText("Current child result")).toBeInTheDocument();
    await act(async () => { resolveOld?.({ data: [{ title: "Previous child result" }] }); });
    expect(screen.getByText("Current child result")).toBeInTheDocument();
    expect(screen.queryByText("Previous child result")).not.toBeInTheDocument();
  });

  it("UX-32: shows timetable times and weekdays for people, not raw values", async () => {
    vi.mocked(api.get).mockResolvedValueOnce({
      data: [{ subject_name: "Mathematics", day_of_week: 2, period_no: 3, start_time: "09:00:00", end_time: "10:00:00" }],
    } as never);
    render(<RolePortalFeed title="Today's timetable" endpoint="/tt" emptyTitle="None" emptyMessage="None." description="Today" />);
    expect(await screen.findByText("Mathematics")).toBeInTheDocument();
    expect(screen.getByText(/Day: Tuesday/)).toBeInTheDocument();
    expect(screen.getByText(/Starts: 9:00 am/)).toBeInTheDocument();
    expect(screen.queryByText(/09:00:00/)).not.toBeInTheDocument();
    expect(screen.queryByText(/Day: 2/)).not.toBeInTheDocument();
  });

});

describe("RolePortalFeed when nothing is assigned", () => {
  it("explains a 404 as 'not assigned yet' and offers no Retry", async () => {
    vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 404 } });
    render(<RolePortalFeed title="Today’s timetable" endpoint="/tt" emptyTitle="None" emptyMessage="None." description="Today" notAssignedMessage="You have no classes yet." />);
    expect(await screen.findByRole("alert")).toHaveTextContent("You have no classes yet.");
    expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
  });
});
