import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { configureStore } from "@reduxjs/toolkit";
import { Provider } from "react-redux";
import { MemoryRouter } from "react-router-dom";
import tenantPermissionsReducer, { setTenantPermissions } from "../../../store/slices/tenantPermissionsSlice";
import api from "../../../services/axios";
import { clearSharedGet } from "../api/sharedGet";
import { StudentDashboard } from "./StudentDashboard";

vi.mock("../../../services/axios", () => ({ default: { get: vi.fn() } }));

const BASE = "/api/tenants/tenant-1/portal/student";

/** Answers each address that contains the given text ({ fail } = that HTTP error); everything else is an empty list. */
function serve(replies: Record<string, unknown> = {}) {
  vi.mocked(api.get).mockImplementation((async (url: string) => {
    const match = Object.entries(replies).find(([part]) => url.includes(part));
    const reply = match?.[1];
    if (reply && typeof reply === "object" && "fail" in reply) throw { response: { status: reply.fail } };
    return { status: 200, data: match ? reply : [] };
  }) as never);
}

function renderStudent(roleCode = "STUDENT_SCHOOL", allowedActions: string[] = [], path = "/dashboard") {
  const store = configureStore({ reducer: { tenantPermissions: tenantPermissionsReducer } });
  store.dispatch(setTenantPermissions({
    tenantId: "tenant-1", userAccountId: "student-1", activeRoleCode: roleCode, activeRoleName: roleCode,
    scopeType: "INSTITUTION", institutionId: "institution-1", departmentId: null, allowedActions,
  }));
  return render(<Provider store={store}><MemoryRouter initialEntries={[path]}><StudentDashboard name="Asha" tenantId="tenant-1" roleCode={roleCode} /></MemoryRouter></Provider>);
}

const card = async (label: string) => (await screen.findByText(label, { selector: ".kpi__label" })).closest("article")!;
const cardLabels = () => [...document.querySelectorAll(".kpi__label")].map((item) => item.textContent);
const panel = async (title: string) => (await screen.findByRole("heading", { name: title, level: 2 })).closest("section")!;
const slot = (subject: string, start: string, end: string) => ({ slot_key: subject, subject_name: subject, start_time: `${start}:00`, end_time: `${end}:00` });

describe("StudentDashboard", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    clearSharedGet();
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date(2026, 11, 28, 10, 30));
    serve();
  });
  afterEach(() => { vi.useRealTimers(); });

  it("loads own timetable, homework, attendance, exams and published results independently", async () => {
    renderStudent();
    expect((await screen.findAllByText("No classes today")).length).toBeGreaterThan(0);
    expect(await screen.findByText("No homework is due right now.")).toBeInTheDocument();
    expect(await screen.findByText("No published results yet")).toBeInTheDocument();
    expect(await screen.findByText("No notices yet")).toBeInTheDocument();
    expect(within(await card("Attendance")).getByText("Not marked yet")).toBeInTheDocument();
    for (const feed of ["timetable", "homework/list", "attendance", "exams", "results"]) expect(api.get).toHaveBeenCalledWith(`${BASE}/${feed}`);
  });

  it("says all caught up on an empty day", async () => {
    renderStudent();
    const hero = await screen.findByRole("region", { name: "Today" });
    await waitFor(() => expect(hero).toHaveTextContent("You’re all caught up"));
    expect(hero).toHaveTextContent("No classes today and no homework is due.");
  });

  it.each(["STUDENT_SCHOOL", "STUDENT_COLLEGE"])("shows exactly four cards when everything is allowed (%s)", async (role) => {
    renderStudent(role, ["FEE_VIEW_OWN"]);
    await waitFor(() => expect(cardLabels()).toEqual(["Homework due", "Attendance", "Next exam", "Fees due"]));
  });

  it.each(["STUDENT_SCHOOL", "STUDENT_COLLEGE"])("shows exactly four cards when exams and fees are both denied (%s)", async (role) => {
    serve({ "/exams": { fail: 403 } });
    renderStudent(role);
    await waitFor(() => expect(cardLabels()).toEqual(["Homework due", "Attendance", "Latest result", "Classes today"]));
  });

  it("still shows four real cards when every school record is denied", async () => {
    serve({
      "/portal/student/": { fail: 403 }, "/notifications/summary": { unreadCount: 3 },
      "/calendar-feed": { items: [{ kind: "HOLIDAY", title: "New Year", startDate: "2027-01-01", endDate: "2027-01-01" }] },
    });
    renderStudent();
    await waitFor(() => expect(cardLabels()).toEqual(["Unread notifications", "Notices for you", "Holidays coming up", "Events coming up"]));
    await waitFor(async () => expect(await card("Holidays coming up")).toHaveTextContent("New Year, in 4 days"));
    expect(await card("Unread notifications")).toHaveTextContent("3");
    expect(screen.queryByText(/all caught up/i)).not.toBeInTheDocument();
  });

  it("hides the fee card and never asks for fees without FEE_VIEW_OWN", async () => {
    renderStudent();
    expect(await card("Latest result")).toBeInTheDocument();
    expect(screen.queryByText("Fees due")).not.toBeInTheDocument();
    expect(screen.queryByText("My leave balance")).not.toBeInTheDocument();
    expect(api.get).not.toHaveBeenCalledWith(`${BASE}/fees`);
  });

  it("shows fees only when FEE_VIEW_OWN is present", async () => {
    renderStudent("STUDENT_COLLEGE", ["FEE_VIEW_OWN"]);
    await waitFor(async () => expect(await card("Fees due")).toHaveTextContent("No fees due"));
    expect(api.get).toHaveBeenCalledWith(`${BASE}/fees`);
  });

  it("links the fee card to payment only when FEE_PAY_ONLINE is also granted", async () => {
    serve({ "/fees": [{ item_key: "fee-1", billed_amount: 500, due_date: "2027-01-05" }, { item_key: "fee-2", billed_amount: 250, due_date: "2027-02-05" }] });
    const view = renderStudent("STUDENT_COLLEGE", ["FEE_VIEW_OWN", "FEE_PAY_ONLINE"]);
    expect(await screen.findByRole("link", { name: "Fees due: ₹750. Open" })).toHaveAttribute("href", "/student/payments?instalment=fee-1");
    view.unmount();
    clearSharedGet();
    renderStudent("STUDENT_COLLEGE", ["FEE_VIEW_OWN"]);
    expect(await screen.findByText("₹750")).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /^Fees due/ })).not.toBeInTheDocument();
  });

  it("says in words which class is done, on now, next and later", async () => {
    serve({ "/timetable": [slot("Hindi", "09:00", "10:00"), slot("Maths", "10:00", "11:00"), slot("Science", "11:00", "12:00"), slot("Art", "12:00", "13:00")] });
    renderStudent();
    const list = within(await panel("Today’s classes"));
    await waitFor(() => expect(list.getAllByRole("listitem")).toHaveLength(4));
    expect(list.getAllByRole("listitem").map((row) => row.querySelector(".student-chip")?.textContent)).toEqual(["Done", "Now", "Next up", "Later"]);
    const hero = screen.getByRole("region", { name: "Happening now" });
    expect(hero).toHaveTextContent("Maths is on now");
    expect(hero).toHaveTextContent("Until 11:00 am. Science is next.");
  });

  it("counts homework due today or later and labels older homework neutrally, with nothing to submit", async () => {
    const due = (day: number, hour = 9) => new Date(2026, 11, day, hour).toISOString();
    serve({ "/homework/list": [
      { assignment_id: "old", title: "Old essay", due_at: due(20) },
      { assignment_id: "today", title: "Read chapter 3", due_at: due(28), subject_name: "English" },
      { assignment_id: "soon", title: "Sums", due_at: due(30) },
    ] });
    renderStudent("STUDENT_SCHOOL", ["ASSIGNMENT_VIEW_OWN"]);
    await waitFor(async () => expect(await card("Homework due")).toHaveTextContent("1 thing due today"));
    expect(within(await card("Homework due")).getByText("2")).toBeInTheDocument();
    const list = within(await panel("Homework"));
    expect(list.getAllByRole("listitem").map((row) => row.querySelector("strong")?.textContent)).toEqual(["Read chapter 3", "Sums", "Old essay"]);
    expect(list.getByText("Past due date (20 Dec 2026)")).toBeInTheDocument();
    expect(screen.queryByText(/submit/i)).not.toBeInTheDocument();
  });

  it("keeps the rest working when one feed fails, does not claim all caught up, and can retry", async () => {
    const attendance = { present_sessions: 18, attendance_percentage: "90.00" };
    serve({ "/homework/list": { fail: 503 }, "/attendance": attendance });
    renderStudent();
    expect(await screen.findByText("Homework could not be loaded. Check your connection and try again.")).toBeInTheDocument();
    expect(await screen.findByText("90%")).toBeInTheDocument();
    expect(await screen.findByText("Part of your day did not load")).toBeInTheDocument();
    expect(screen.queryByText("You’re all caught up")).not.toBeInTheDocument();
    expect(cardLabels()).toHaveLength(4);

    serve({ "/attendance": attendance });
    await userEvent.click(screen.getByRole("button", { name: "Try again: Homework due" }));
    expect(await screen.findByText("No homework is due right now.")).toBeInTheDocument();
  });

  it("shows the next exam, and stays quiet when exam dates are not available", async () => {
    serve({ "/exams": [{ item_key: "e1", exam_name: "Unit Test 2", subject_name: "Maths", exam_date: "2026-12-29", start_time: "09:00:00" }] });
    const view = renderStudent();
    await waitFor(async () => expect(await card("Next exam")).toHaveTextContent("Tomorrow"));
    expect(await card("Next exam")).toHaveTextContent("Maths · 29 Dec 2026 · 9:00 am");
    view.unmount();
    clearSharedGet();
    serve({ "/exams": { fail: 404 } });
    renderStudent();
    await waitFor(async () => expect(await card("Next exam")).toHaveTextContent("No exam dates yet"));
  });

  it("says the exam dates could not load, instead of claiming there are none", async () => {
    serve({ "/exams": { fail: 500 } });
    renderStudent();
    await waitFor(async () => expect(await card("Next exam")).toHaveTextContent("Could not load this"));
    expect(screen.getByRole("button", { name: "Try again: Next exam" })).toBeInTheDocument();
  });

  it("lists notices of the student's own institution and links to the page only when it may be opened", async () => {
    serve({ "/notices": [
      { noticeId: "n1", title: "Sports day", publishedAt: "2026-12-20T08:00:00Z", institutionId: "institution-1" },
      { noticeId: "n2", title: "Other school", publishedAt: "2026-12-21T08:00:00Z", institutionId: "institution-2" },
    ] });
    const view = renderStudent();
    expect(await screen.findByText("Sports day")).toBeInTheDocument();
    expect(screen.queryByText("Other school")).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "All notices" })).not.toBeInTheDocument();
    view.unmount();
    renderStudent("STUDENT_SCHOOL", ["SELF_SERVICE_VIEW"]);
    expect(await screen.findByRole("link", { name: "All notices" })).toHaveAttribute("href", "/notices");
  });

  it("keeps the C19 engagement slot empty when engagement is disabled for the institution", async () => {
    renderStudent();
    expect(document.querySelector('[data-feature-slot="C19"]')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText(/streaks and badges/i)).not.toBeInTheDocument());
    expect(screen.queryByText(/streak/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/badge/i)).not.toBeInTheDocument();
  });

  it("uses program and semester wording for a college student", async () => {
    renderStudent("STUDENT_COLLEGE");
    await screen.findByText(/Nothing is on the timetable for your program and semester/);
    expect(screen.queryByText(/class and section/i)).not.toBeInTheDocument();
  });

  it("opens the homework page on the same shell", async () => {
    renderStudent("STUDENT_SCHOOL", ["ASSIGNMENT_VIEW_OWN"], "/student/portal?view=homework");
    expect(await screen.findByRole("heading", { name: "Homework", level: 1 })).toBeInTheDocument();
    expect(await screen.findByText("No homework right now")).toBeInTheDocument();
    expect(document.querySelector(".dash--student")).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledTimes(1);
  });

  it("EX-27: ?view=results opens the student's own results page", async () => {
    serve({ "/results": [] });
    renderStudent("STUDENT_SCHOOL", ["RESULT_VIEW_OWN"], "/student/portal?view=results");
    expect(await screen.findByRole("heading", { name: "Results", level: 1 })).toBeInTheDocument();
    expect(await screen.findByText(/Your results will show here once they are published/)).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith(`${BASE}/results`);
  });

  it("EX-27: the results page does not ask for marks without the right to see them", async () => {
    renderStudent("STUDENT_SCHOOL", [], "/student/portal?view=results");
    expect(await screen.findByText(/Results are not available for your account/)).toBeInTheDocument();
    expect(api.get).not.toHaveBeenCalledWith(`${BASE}/results`);
  });

  it("?view=support shows a college student the own progress, and asks nothing for a school student", async () => {
    serve({ "/risk/me": { ready: true, attendancePercent: 60, level: "CRITICAL", reasons: ["LOW_ATTENDANCE"], remarks: [] } });
    const { unmount } = renderStudent("STUDENT_COLLEGE", ["RISK_VIEW_OWN"], "/student/portal?view=support");
    expect(await screen.findByText("Needs support")).toBeInTheDocument();
    unmount();
    vi.mocked(api.get).mockClear();
    renderStudent("STUDENT_SCHOOL", [], "/student/portal?view=support");
    expect(await screen.findByText(/This page is not available for your account/)).toBeInTheDocument();
    expect(vi.mocked(api.get).mock.calls.some(([url]) => String(url).includes("/risk"))).toBe(false);
  });

  it("EX-27: each published result has its own PDF download", async () => {
    serve({ "/results": [{ item_key: "r-1", exam_name: "Mid-term", kind: "EXAM", published_at: "2026-12-20T09:00:00Z", total_marks: 43, max_total_marks: 50, lines: [] }] });
    const createUrl = vi.fn(() => "blob:x");
    vi.stubGlobal("URL", Object.assign(URL, { createObjectURL: createUrl, revokeObjectURL: vi.fn() }));
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    renderStudent("STUDENT_SCHOOL", ["RESULT_VIEW_OWN"], "/student/portal?view=results");
    (await screen.findByRole("button", { name: "Download PDF of Mid-term" })).click();
    await waitFor(() => expect(api.get).toHaveBeenCalledWith(`${BASE}/results/r-1/pdf`, { responseType: "blob" }));
    await waitFor(() => expect(click).toHaveBeenCalled());
    click.mockRestore();
    vi.unstubAllGlobals();
  });
});
