import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../../services/axios";

const answer = vi.hoisted(() => ({ yes: true }));
vi.mock("../../../services/axios", () => ({ default: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }));
vi.mock("../../../hooks", async (original) => ({
  ...(await original<typeof import("../../../hooks")>()),
  useConfirm: () => ({ confirm: () => Promise.resolve(answer.yes), dialog: null }),
}));

import { JoinClassButton } from "../components/JoinClassButton";
import { OnlinePeriodSettings } from "../components/OnlinePeriodSettings";
import { nextWeekday } from "../components/timetableDates";

const SLOT = "/api/tenants/t1/academic/timetable/slots/s1";
const refuse = (code: string, message: string, more: object = {}) => ({
  isAxiosError: true, response: { status: 422, data: { code, error: message, message, ...more } },
});
let period: Record<string, unknown>;
const settings = (onChanged = () => {}) =>
  render(<OnlinePeriodSettings tenantId="t1" institutionId="i1" slotId="s1" onChanged={onChanged} />);

describe("online periods", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    answer.yes = true;
    period = { online: false, connected: false, nextDate: "2027-01-04", links: [] };
    vi.mocked(api.get).mockImplementation(() => Promise.resolve({ data: { ...period } }));
  });

  it("switches a period online and saves a typed link while no meeting app is connected", async () => {
    vi.mocked(api.put).mockImplementation(() => {
      period.online = true;
      return Promise.resolve({ data: { online: true } });
    });
    const changed = vi.fn();
    settings(changed);
    fireEvent.click(await screen.findByRole("switch", { name: "Online class" }));
    expect(await screen.findByText(/No meeting app is connected yet/)).toBeInTheDocument();
    expect(api.put).toHaveBeenCalledWith(`${SLOT}/online`, { online: true });
    expect(changed).toHaveBeenCalled();
    expect(screen.queryByRole("button", { name: "Create the meeting" })).not.toBeInTheDocument();
    vi.mocked(api.post).mockResolvedValue({ data: { accessToken: "code-1" } });
    fireEvent.change(screen.getByLabelText(/Meeting link/), { target: { value: "https://meet.example.test/room" } });
    fireEvent.click(screen.getByRole("button", { name: "Save the link" }));
    expect(await screen.findByText("code-1")).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith("/api/tenants/t1/timetable/slots/s1/meeting-link", expect.objectContaining({
      institutionId: "i1", occurrenceDate: "2027-01-04", provider: "ZOOM", joinUrl: "https://meet.example.test/room" }));
  });

  it("shows a refused date next to the date", async () => {
    period.online = true;
    settings();
    vi.mocked(api.post).mockRejectedValue(refuse("MEETING_DATE_WRONG_DAY", "Choose a Monday.", { fieldErrors: { occurrenceDate: "Choose a Monday." } }));
    fireEvent.change(await screen.findByLabelText(/Meeting link/), { target: { value: "https://meet.example.test/room" } });
    fireEvent.click(screen.getByRole("button", { name: "Save the link" }));
    await waitFor(() => expect(screen.getByLabelText(/Class date/)).toBeInvalid());
  });

  it("creates the meeting when an app is connected", async () => {
    Object.assign(period, { online: true, connected: true });
    vi.mocked(api.post).mockResolvedValue({ data: { accessToken: "code-2" } });
    settings();
    fireEvent.click(await screen.findByRole("button", { name: "Create the meeting" }));
    expect(await screen.findByText("code-2")).toBeInTheDocument();
    expect(api.post).toHaveBeenCalledWith(`${SLOT}/meetings`, { occurrenceDate: "2027-01-04" });
  });

  it("asks before it cancels links, and says when loading fails", async () => {
    Object.assign(period, { online: true, links: [{ date: "2027-01-04", provider: "ZOOM" }] });
    answer.yes = false;
    const { unmount } = settings();
    fireEvent.click(await screen.findByRole("switch", { name: "Online class" }));
    await Promise.resolve();
    expect(api.put).not.toHaveBeenCalled();
    unmount();
    vi.mocked(api.get).mockRejectedValueOnce({ isAxiosError: true, response: { status: 500, data: {} } });
    settings();
    fireEvent.click(await screen.findByRole("button", { name: "Try again" }));
    expect(await screen.findByRole("switch", { name: "Online class" })).toBeInTheDocument();
  });

  it("gives a teacher the link, a student after the code, and says why there is none", async () => {
    vi.mocked(api.post).mockResolvedValueOnce({ data: { meetingUrl: "https://meet.example.test/room" } });
    render(<JoinClassButton tenantId="t1" slotId="s1" title="Maths" />);
    const join = screen.getByRole("button", { name: "Join: Maths" });
    fireEvent.click(join);
    expect(await screen.findByRole("link", { name: "Open the meeting" })).toHaveAttribute("href", "https://meet.example.test/room");
    expect(api.post).toHaveBeenCalledWith(`${SLOT}/join`);

    vi.mocked(api.post).mockRejectedValueOnce(refuse("MEETING_LINK_MISSING", "The link for today's class is not added yet."));
    fireEvent.click(join);
    expect(await screen.findByText(/not added yet/)).toBeInTheDocument();
    expect(screen.queryByRole("link")).not.toBeInTheDocument();

    vi.mocked(api.post).mockRejectedValueOnce(refuse("MEETING_CODE_NEEDED", "Enter the code."))
      .mockResolvedValueOnce({ data: { meetingUrl: "https://meet.example.test/two" } });
    fireEvent.click(join);
    fireEvent.change(await screen.findByLabelText(/Class code/), { target: { value: " abc " } });
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(await screen.findByRole("link", { name: "Open the meeting" })).toHaveAttribute("href", "https://meet.example.test/two");
    expect(api.post).toHaveBeenLastCalledWith("/api/tenants/t1/timetable/meeting-link-access", { accessToken: "abc" });
  });

  it("finds the first class day on or after a date", () => {
    expect(nextWeekday(1, "2026-12-30")).toBe("2027-01-04");
    expect(nextWeekday(3, "2026-12-30")).toBe("2026-12-30");
    expect(nextWeekday(7, "2026-12-30")).toBe("2027-01-03");
  });
});
